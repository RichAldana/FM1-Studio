//! The bank pads and their sequencer (0.89): sixteen pads, each a sound of the bank, played by a touch or by a
//! pattern of steps that loops on the loops' clock.
//! Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
//!
//! - A pad holds one sound (44.1 kHz stereo, 16 bits, up to 30 s), resampled once when it is loaded (off the audio
//!   thread). It plays from its start (or its end, reversed), at its pitch (the speed changes with it, as on a
//!   sampler), its volume and pan; once to its end, or as long as the finger holds it (gate); a pad of a choke group
//!   cuts the others of its group (the open and closed hi-hat). A pad played again cuts itself (a short fade).
//! - The pattern: 16, 32 or 64 steps (sixteenths: one, two or four bars), a velocity per pad and step (0: none). It
//!   follows the loops' grid (loops.rs GRID_*: the FM-1's MIDI clock, the emulated one's, or the app's tempo), so it
//!   stays with the loops; swing pushes every second sixteenth later.
//! - PLAY starts it at the next bar when something already moves on the grid (the loops, the MIDI clock), else at
//!   once, from step 1.
//! - Recording: a pad played while the pattern plays with REC on is written at the nearest step; when that step is
//!   still to come, its next pass is skipped once (the touch has just played it).
//! The output goes into the loops' strip, dry (its volume, its EQ, the whole mix's effect, the recorder's loops file).
//! Nothing here allocates in the audio thread.

use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU8, Ordering::Relaxed};
use std::sync::{Arc, Mutex};

pub const PADS: usize = 16;
pub const MAX_STEPS: usize = 64;
const SR: f64 = crate::loops::SR;
const MAX_SECONDS: f64 = 30.0;
const VOICES: usize = 24;
/// frames of a voice cut (a pad played again, a choke, a gate let go)
const FADE_OUT: u32 = 220;

#[derive(Clone)]
struct Pad {
    buf: Option<Arc<Vec<i16>>>,
    frames: usize,
    gain: f32,
    pan: f32,
    rate: f64,
    /// 0.91: 0 forward, 1 backward, 2 there and back
    dir: u8,
    /// played again from its start (or back and forth) as long as it is held / until its next step
    looped: bool,
    gate: bool,
    choke: u8,
    /// its envelope: attack, decay, release in seconds, sustain 0..1
    atk: f32,
    dec: f32,
    sus: f32,
    rel: f32,
    /// 0.93: the part of its sound it plays, from `start` to `end` (0..1 of its length)
    start: f32,
    end: f32,
}

impl Pad {
    const EMPTY: Pad = Pad { buf: None, frames: 0, gain: 1.0, pan: 0.0, rate: 1.0, dir: 0, looped: false, gate: false, choke: 0,
        atk: 0.001, dec: 0.0, sus: 1.0, rel: 0.005, start: 0.0, end: 1.0 };
}

#[derive(Clone)]
struct Voice {
    pad: usize,
    buf: Option<Arc<Vec<i16>>>,
    frames: usize,
    pos: f64,
    rate: f64,
    /// +1 forward, -1 backward (there and back: it turns at the ends)
    sign: f64,
    ping: bool,
    looped: bool,
    gl: f32,
    gr: f32,
    /// the envelope: its stage (0 attack, 1 decay, 2 sustain, 3 release), level, steps a frame
    stage: u8,
    env: f32,
    a_inc: f32,
    d_dec: f32,
    sus: f32,
    rel_frames: f32,
    r_dec: f32,
    /// the part it plays (frames)
    lo: f64,
    hi: f64,
    /// frames left of its fade out (0: none)
    out: u32,
    /// at its start: frames to wait in this block (a step falls inside the block)
    wait: usize,
}

struct State {
    pads: Vec<Pad>,
    voices: Vec<Voice>,
    /// 0.99: the sounds of finished voices, let go by the screen's thread: freeing one that its pad no longer has
    /// (replaced or emptied while it played) took the audio thread's time
    gone: Vec<Arc<Vec<i16>>>,
    steps: usize,
    cells: [[u8; PADS]; MAX_STEPS],
    skip: [[bool; PADS]; MAX_STEPS],
    swing: f32,
    playing: bool,
    /// the pattern's step 0 is this sixteenth of the grid (asked: -1, set at the next block)
    origin: i64,
    /// the next sixteenth of the grid to play
    next: i64,
    /// the grid at the last block (the screen's playhead)
    last_b0: f64,
    last_bpf: f64,
    /// the beat kept here when the loops are off (their grid not made)
    own_beat: f64,
    levels: [f32; PADS],
    /// 0.92: each pad's gesture on its effect's pad, over the pattern (beat in the pattern, x, y, finger down)
    gestures: Vec<Vec<(f32, f32, f32, bool)>>,
    touching: [bool; PADS],
}

static STATE: Mutex<Option<State>> = Mutex::new(None);
/// a touch: velocity + 1 (0: none), and whether it records
static HIT: [AtomicU8; PADS] = [const { AtomicU8::new(0) }; PADS];
static HIT_REC: [AtomicBool; PADS] = [const { AtomicBool::new(false) }; PADS];
static RELEASE: [AtomicBool; PADS] = [const { AtomicBool::new(false) }; PADS];
static PLAY_ASK: AtomicU8 = AtomicU8::new(0);          // 1 start, 2 stop
/// 0.90.3: the sequencer's ⏻ (asleep: nothing is done in the audio thread)
pub static ENABLED: AtomicBool = AtomicBool::new(false);
/// 0.92: each pad through its own effect (fx.rs track PAD_FIRST + pad) or dry
pub static FX_ON: [AtomicBool; PADS] = [const { AtomicBool::new(false) }; PADS];
/// 0.96: pads muted: their steps and touches are silent, what they were playing fades (release)
pub static MUTED: [AtomicBool; PADS] = [const { AtomicBool::new(false) }; PADS];
pub static GAIN: AtomicU32 = AtomicU32::new(0x3f80_0000); // 1.0
/// the screen's view: playing, the step (float, -1 none), the steps
static INFO: [AtomicU32; 3] = [const { AtomicU32::new(0) }; 3];
static LEVEL: [AtomicU32; PADS] = [const { AtomicU32::new(0) }; PADS];
/// 0.91: where each pad's newest voice is in its sound (0..1; -1: none), for the screen
static PROG: [AtomicU32; PADS] = [const { AtomicU32::new(0xbf80_0000) }; PADS];

fn new_state() -> State {
    State {
        pads: vec![Pad::EMPTY; PADS],
        voices: Vec::with_capacity(VOICES),
        gone: Vec::with_capacity(GONE),
        steps: 16,
        cells: [[0; PADS]; MAX_STEPS],
        skip: [[false; PADS]; MAX_STEPS],
        swing: 0.0,
        playing: false,
        origin: -1,
        next: 0,
        last_b0: 0.0,
        last_bpf: 0.0,
        own_beat: 0.0,
        levels: [0.0; PADS],
        gestures: vec![Vec::new(); PADS],
        touching: [false; PADS],
    }
}

const GONE: usize = 64;
/// a voice is over: its sound kept aside only if nothing else holds it (else nothing is freed)
fn retire(gone: &mut Vec<Arc<Vec<i16>>>, v: Voice) {
    if let Some(b) = v.buf { if Arc::strong_count(&b) == 1 && gone.len() < GONE { gone.push(b); } }
}

/// the finished sounds let go, off the audio thread (called with the screen's refresh)
pub fn sweep() {
    let mut old: [Option<Arc<Vec<i16>>>; 8] = Default::default();
    if let Ok(mut g) = STATE.try_lock() {
        if let Some(s) = g.as_mut() { for o in old.iter_mut() { *o = s.gone.pop(); } }
    }
    drop(old);
}

fn with<R>(f: impl FnOnce(&mut State) -> R) -> R {
    let mut g = STATE.lock().unwrap_or_else(|p| p.into_inner());
    f(g.get_or_insert_with(new_state))
}

/// 0.98: the filters that read a transposed pad: one for down and as it is, then one each three semitones up (what
/// would go over the top is taken out). Made with the first pad's sound, off the audio thread.
const K: usize = crate::dsp::SINC_K;
fn tables() -> &'static [crate::dsp::SincTable] {
    static T: std::sync::OnceLock<Vec<crate::dsp::SincTable>> = std::sync::OnceLock::new();
    T.get_or_init(|| (0..=8).map(|k| crate::dsp::SincTable::new(0.95 * 2f64.powf(-k as f64 / 4.0))).collect())
}
fn cutoff(rate: f64) -> usize { if rate <= 1.0 { 0 } else { ((rate.log2() * 4.0 - 1e-6).ceil() as usize).min(8) } }

// ------------------------------------------------------------------ from the app

/// A sound into pad `i`: `data` interleaved by `channels` at `rate`, full scale 1.0. Returns its length in seconds.
pub fn load(i: usize, data: &[f32], channels: usize, rate: u32) -> Result<f64, String> {
    if i >= PADS { return Err("pad".into()); }
    if channels == 0 || rate < 4000 || data.len() < channels { return Err("empty sound".into()); }
    let _ = tables();
    let frames_in = (data.len() / channels).min((MAX_SECONDS * rate as f64).ceil() as usize);
    let mut st = vec![0f32; frames_in * 2];
    for f in 0..frames_in {
        let l = data[f * channels];
        st[2 * f] = l;
        st[2 * f + 1] = if channels > 1 { data[f * channels + 1] } else { l };
    }
    let st = if rate == SR as u32 { st } else { crate::loops::resample(&st, rate as f64, SR) };
    let frames = (st.len() / 2).min((MAX_SECONDS * SR) as usize);
    if frames < 2 { return Err("too short".into()); }
    let pcm: Vec<i16> = st[..frames * 2].iter().map(|&v| (v * 32767.0).round().clamp(-32768.0, 32767.0) as i16).collect();
    let pcm = Arc::new(pcm);
    let old = with(|s| {
        let p = &mut s.pads[i];
        p.frames = frames;
        p.buf.replace(pcm)
    });
    drop(old);
    Ok(frames as f64 / SR)
}

pub fn clear(i: usize) {
    if i >= PADS { return; }
    let old = with(|s| { s.pads[i].frames = 0; s.pads[i].buf.take() });
    drop(old);
}

/// A pad's settings: volume (1.0: as it is), pan (-1..1), pitch in semitones, reversed, gate, choke group (0 none)
pub fn set(i: usize, gain: f32, pan: f32, semis: f32, dir: u8, looped: bool, gate: bool, choke: u8, atk_ms: f32, dec_ms: f32, sus: f32, rel_ms: f32, start: f32, end: f32) {
    if i >= PADS { return; }
    with(|s| {
        let p = &mut s.pads[i];
        p.gain = gain.clamp(0.0, 4.0);
        p.pan = pan.clamp(-1.0, 1.0);
        p.rate = 2f64.powf(semis.clamp(-24.0, 24.0) as f64 / 12.0);
        p.dir = dir.min(2);
        p.looped = looped;
        p.gate = gate;
        p.atk = (atk_ms / 1000.0).clamp(0.0005, 10.0);
        p.dec = (dec_ms / 1000.0).clamp(0.0, 10.0);
        p.sus = sus.clamp(0.0, 1.0);
        p.rel = (rel_ms / 1000.0).clamp(0.001, 10.0);
        p.start = start.clamp(0.0, 0.99);
        p.end = end.clamp(p.start + 0.01, 1.0);
        p.choke = choke;
    });
}

/// A touch on pad `i` (velocity 1..127); `record`: written into the pattern when it plays
pub fn hit(i: usize, vel: u8, record: bool) {
    if i >= PADS { return; }
    HIT_REC[i].store(record, Relaxed);
    HIT[i].store(vel.clamp(1, 127) + 1, Relaxed);
}

/// The finger lifted from pad `i` (a gate pad stops)
pub fn release(i: usize) { if i < PADS { RELEASE[i].store(true, Relaxed); } }

pub fn set_cell(step: usize, pad: usize, vel: u8) {
    if step >= MAX_STEPS || pad >= PADS { return; }
    with(|s| { s.cells[step][pad] = vel.min(127); s.skip[step][pad] = false; });
}

/// The whole pattern: `steps` (16, 32 or 64), `cells` step by step, PADS each (velocity, 0 none)
pub fn set_pattern(steps: usize, cells: &[u8]) {
    with(|s| {
        s.steps = steps.clamp(1, MAX_STEPS);
        for st in 0..MAX_STEPS { for p in 0..PADS { s.cells[st][p] = cells.get(st * PADS + p).copied().unwrap_or(0).min(127); s.skip[st][p] = false; } }
    });
}

/// Pad `i`'s gesture on its effect, over the pattern: (beat from the pattern's start, x, y, finger down), sorted
pub fn set_gesture(i: usize, pts: Vec<(f32, f32, f32, bool)>) {
    if i >= PADS { return; }
    let old = with(|s| std::mem::replace(&mut s.gestures[i], pts));
    drop(old);
}

pub fn set_steps(steps: usize) { with(|s| s.steps = steps.clamp(1, MAX_STEPS)); }
pub fn set_swing(sw: f32) { with(|s| s.swing = sw.clamp(0.0, 0.75)); }

/// The pattern as it is (it changes as it records): MAX_STEPS × PADS velocities
pub fn cells() -> Vec<u8> {
    with(|s| { let mut v = vec![0u8; MAX_STEPS * PADS]; for st in 0..MAX_STEPS { v[st * PADS..(st + 1) * PADS].copy_from_slice(&s.cells[st]); } v })
}

pub fn play(on: bool) { PLAY_ASK.store(if on { 1 } else { 2 }, Relaxed); }

/// [playing, step (float, -1: none), steps] then each pad's level (0..1, for its light)
pub fn info(out: &mut [f32]) {
    for k in 0..3 { if k < out.len() { out[k] = f32::from_bits(INFO[k].load(Relaxed)); } }
    for p in 0..PADS { if 3 + p < out.len() { out[3 + p] = f32::from_bits(LEVEL[p].load(Relaxed)); } }
    for p in 0..PADS { if 3 + PADS + p < out.len() { out[3 + PADS + p] = f32::from_bits(PROG[p].load(Relaxed)); } }
}

// ------------------------------------------------------------------ the audio thread

#[cfg(not(test))]
fn grid(n: usize, s: &mut State) -> (f64, f64, bool) {
    use std::sync::atomic::Ordering;
    if crate::loops::ALLOWED.load(Ordering::Relaxed) {
        let b0 = f64::from_bits(crate::loops::GRID_B0.load(Ordering::Relaxed));
        let bpf = f64::from_bits(crate::loops::GRID_BPF.load(Ordering::Relaxed));
        if bpf > 0.0 { return (b0, bpf, crate::loops::MOVING.load(Ordering::Relaxed)); }
    }
    let (bpm, beat, midi) = crate::fx::clock();
    let bpf = bpm / 60.0 / SR;
    let b0 = if midi { beat } else { let b = s.own_beat; s.own_beat += bpf * n as f64; b };
    (b0, bpf, midi)
}
#[cfg(test)]
pub(crate) static TEST_GRID: Mutex<(f64, f64, bool)> = Mutex::new((0.0, 120.0 / 60.0 / 44100.0, false));
#[cfg(test)]
fn grid(n: usize, _s: &mut State) -> (f64, f64, bool) {
    let mut g = TEST_GRID.lock().unwrap_or_else(|p| p.into_inner());
    let r = *g;
    g.0 += g.1 * n as f64;
    r
}

/// a voice of pad `pad` at velocity `vel`, `wait` frames into the block
fn start(s: &mut State, pad: usize, vel: u8, wait: usize) {
    let p = s.pads[pad].clone();
    let Some(buf) = p.buf.clone() else { return };
    // the same pad, and its choke group: cut
    for v in s.voices.iter_mut() {
        if v.out == 0 && (v.pad == pad || (p.choke != 0 && s.pads[v.pad].choke == p.choke)) { v.out = FADE_OUT; }
    }
    if s.voices.len() >= VOICES {
        // the oldest gives way (no allocation: the vector keeps its room)
        let v = s.voices.remove(0);
        retire(&mut s.gone, v);
    }
    let g = p.gain * (vel as f32 / 127.0);
    let a = (p.pan.clamp(-1.0, 1.0) + 1.0) * std::f32::consts::FRAC_PI_4;
    let back = p.dir == 1;
    let last = p.frames.saturating_sub(1) as f64;
    let (lo, hi) = ((p.start as f64 * last).floor(), (p.end as f64 * last).ceil().min(last));
    s.voices.push(Voice {
        lo, hi, pad, frames: p.frames, pos: if back { hi } else { lo }, rate: p.rate, sign: if back { -1.0 } else { 1.0 },
        ping: p.dir == 2, looped: p.looped,
        gl: g * a.cos() * std::f32::consts::SQRT_2, gr: g * a.sin() * std::f32::consts::SQRT_2,
        stage: 0, env: 0.0, a_inc: 1.0 / (p.atk * SR as f32).max(1.0),
        d_dec: if p.dec > 0.0 { (1.0 - p.sus) / (p.dec * SR as f32) } else { 1.0 }, sus: p.sus,
        rel_frames: (p.rel * SR as f32).max(1.0), r_dec: 0.0,
        out: 0, wait, buf: Some(buf),
    });
    s.levels[pad] = 1.0;
}

/// pad `pad`'s voices go into their release (a finger lifted, the pattern stopped)
fn release_pad(s: &mut State, pad: usize) {
    for v in s.voices.iter_mut() {
        if v.pad == pad && v.out == 0 && v.stage != 3 { v.stage = 3; v.r_dec = v.env.max(1e-4) / v.rel_frames; }
    }
}

/// One block: `out` (stereo interleaved, the 16-bit scale) gets the pads added
pub fn process(out: &mut [f32], n2: usize, fxbus: &mut [f32]) {
    let n = n2 / 2;
    if n == 0 || out.len() < n2 || !ENABLED.load(Relaxed) { return; }
    let Some(mut g) = crate::lock_soon(&STATE) else { return };
    let Some(s) = g.as_mut() else {
        // (nothing loaded yet: nothing to play; touches are dropped)
        for h in HIT.iter() { h.store(0, Relaxed); }
        return;
    };
    let (b0, bpf, moving) = grid(n, s);
    s.last_b0 = b0;
    s.last_bpf = bpf;
    let six = |b: f64| b * 4.0;           // sixteenths of the grid at beat b
    match PLAY_ASK.swap(0, Relaxed) {
        1 if !s.playing => {
            s.playing = true;
            // from the next bar when the grid moves (the loops, a clock), else from now
            let here = six(b0).ceil() as i64;
            s.origin = if moving { ((here + 15).div_euclid(16)) * 16 } else { here };
            s.next = s.origin;
            for row in s.skip.iter_mut() { *row = [false; PADS]; }
        }
        2 => {
            s.playing = false;
            for p in 0..PADS { if s.pads[p].gate || s.pads[p].looped { release_pad(s, p); } }
        }
        _ => {}
    }
    let steps = s.steps.clamp(1, MAX_STEPS) as i64;
    // the touches first: a step of this block they record is then skipped
    for p in 0..PADS {
        if RELEASE[p].swap(false, Relaxed) && (s.pads[p].gate || s.pads[p].looped) { release_pad(s, p); }
        let h = HIT[p].swap(0, Relaxed);
        if MUTED[p].load(Relaxed) { release_pad(s, p); continue; }
        if h == 0 { continue; }
        let vel = h - 1;
        start(s, p, vel, 0);
        if HIT_REC[p].load(Relaxed) && s.playing && bpf > 0.0 && s.origin >= 0 {
            // the nearest step; one still to come is skipped once (the touch has played it)
            let pos = six(b0) - s.origin as f64;
            if pos >= -0.5 {
                let near = pos.round() as i64;
                let st = near.rem_euclid(steps) as usize;
                s.cells[st][p] = vel;
                if (near + s.origin) >= s.next { s.skip[st][p] = true; }
            }
        }
    }
    let gain = f32::from_bits(GAIN.load(Relaxed));
    render(s, out, Some(fxbus), n2, n, b0, bpf, steps, gain);
    // each pad's gesture moves its effect's pad, where the pattern is
    let (fx_first, beats) = (crate::fx::PAD_FIRST, steps as f64 / 4.0);
    for p in 0..PADS {
        let pts = &s.gestures[p];
        let on = FX_ON[p].load(Relaxed) && s.playing && !pts.is_empty() && bpf > 0.0 && six(b0) >= s.origin as f64;
        if on {
            let beat = ((six(b0) - s.origin as f64) / 4.0).rem_euclid(beats) as f32;
            let at = pts.partition_point(|q| q.0 <= beat);
            if at == 0 { if s.touching[p] { crate::fx::touch_on(fx_first + p, pts[0].1, pts[0].2, false); } }
            else { let q = pts[at - 1]; crate::fx::touch_on(fx_first + p, q.1, q.2, q.3); }
            s.touching[p] = true;
        } else if s.touching[p] {
            let q = pts.last().copied().unwrap_or((0.0, 0.5, 0.5, false));
            crate::fx::touch_on(fx_first + p, q.1, q.2, false);
            s.touching[p] = false;
        }
    }
    // the lights: each pad's voices, and fading
    for p in 0..PADS { s.levels[p] *= 0.82; }
    for v in s.voices.iter() { if s.levels[v.pad] < 0.35 { s.levels[v.pad] = 0.35; } }
    INFO[0].store((if s.playing { 1.0f32 } else { 0.0 }).to_bits(), Relaxed);
    let pos = if s.playing && b0 * 4.0 >= s.origin as f64 { ((six(b0) - s.origin as f64).rem_euclid(steps as f64)) as f32 } else { -1.0 };
    INFO[1].store(pos.to_bits(), Relaxed);
    INFO[2].store((steps as f32).to_bits(), Relaxed);
    for p in 0..PADS { LEVEL[p].store(s.levels[p].to_bits(), Relaxed); }
    let mut prog = [-1f32; PADS];
    for v in s.voices.iter() { if v.out == 0 && v.frames > 1 { prog[v.pad] = (v.pos / (v.frames - 1) as f64).clamp(0.0, 1.0) as f32; } }
    for p in 0..PADS { PROG[p].store(prog[p].to_bits(), Relaxed); }
}

/** the steps of the pattern that fall in this block (from [b0], [bpf] beats a frame), then the voices, into [out] */
fn render(s: &mut State, out: &mut [f32], mut fxbus: Option<&mut [f32]>, n2: usize, n: usize, b0: f64, bpf: f64, steps: i64, gain: f32) {
    let six = |b: f64| b * 4.0;
    // the pattern's steps that fall in this block
    if s.playing && bpf > 0.0 {
        let end = b0 + bpf * n as f64;
        // a jump of the grid (Start, a clock set back or far ahead): it goes on from here
        if (s.next as f64) < six(b0) - 8.0 || (s.next as f64) > six(end) + 64.0 {
            s.next = six(b0).ceil() as i64;
        }
        loop {
            let k = s.next;
            let swing = if (k - s.origin).rem_euclid(2) == 1 { s.swing as f64 } else { 0.0 };    // (in sixteenths)
            let at_beat = (k as f64 + swing) / 4.0;
            if at_beat >= end - 1e-9 { break; }   // (a step right at the block's end belongs to the next)
            s.next += 1;
            if k < s.origin { continue; }
            let off = ((at_beat - b0) / bpf).max(0.0).round() as usize;
            let st = (k - s.origin).rem_euclid(steps) as usize;
            for p in 0..PADS {
                let v = s.cells[st][p];
                if v == 0 { continue; }
                if s.skip[st][p] { s.skip[st][p] = false; continue; }
                if MUTED[p].load(Relaxed) { continue; }
                start(s, p, v, off.min(n - 1));
            }
        }
    }
    // the voices
    let tables = tables();
    let mut w = [0f32; 2 * K];
    let mut i = 0;
    while i < s.voices.len() {
        let v = &mut s.voices[i];
        let mut alive = true;
        // (a pad with its effect on: into its own part of the bus, the engine puts it through the effect)
        let into: &mut [f32] = match fxbus.as_deref_mut() {
            Some(b) if FX_ON[v.pad].load(Relaxed) && b.len() >= (v.pad + 1) * n2 => &mut b[v.pad * n2..(v.pad + 1) * n2],
            _ => &mut *out,
        };
        if let Some(buf) = v.buf.as_ref() {
            let (lo, hi) = (v.lo, v.hi.max(v.lo + 1.0));
            let mut k = v.wait;
            v.wait = 0;
            let table = &tables[cutoff(v.rate)];
            while k < n {
                if v.pos < lo || v.pos > hi {
                    // an end of its part: there and back turns; looped starts again; else it is over
                    if v.ping && (v.sign > 0.0 || v.looped) {
                        v.sign = -v.sign;
                        v.pos = if v.pos > hi { hi - (v.pos - hi) } else { lo + (lo - v.pos) };
                        v.pos = v.pos.clamp(lo, hi);
                    } else if v.looped {
                        v.pos = if v.sign > 0.0 { lo + (v.pos - hi) } else { hi - (lo - v.pos) };
                        v.pos = v.pos.clamp(lo, hi);
                    } else { alive = false; break; }
                }
                let f = v.pos.floor();
                let fi = f as usize;
                let t = (v.pos - f) as f32;
                let (l, r) = if t == 0.0 {
                    (buf[2 * fi] as f32, buf[2 * fi + 1] as f32)
                } else if fi + 1 >= K && fi + K < v.frames {
                    // 0.98: between two frames, the 32 around it (a straight line dulled the highs and added false ones)
                    table.read(t, buf[2 * (fi + 1 - K)..2 * (fi + 1 + K)].try_into().unwrap())
                } else {
                    // (at the very ends of the sound: the same, silence beyond)
                    table.weights(t as f64, &mut w);
                    let (mut l, mut r) = (0f32, 0f32);
                    for (j, c) in w.iter().enumerate() {
                        let g = (fi + 1 + j) as i64 - K as i64;
                        if g >= 0 && (g as usize) < v.frames { l += c * buf[2 * g as usize] as f32; r += c * buf[2 * g as usize + 1] as f32; }
                    }
                    (l, r)
                };
                match v.stage {
                    0 => { v.env += v.a_inc; if v.env >= 1.0 { v.env = 1.0; v.stage = 1; } }
                    1 => { v.env -= v.d_dec; if v.env <= v.sus { v.env = v.sus; v.stage = 2; } }
                    3 => { v.env -= v.r_dec; if v.env <= 0.0 { v.env = 0.0; alive = false; } }
                    _ => {}
                }
                let mut e = v.env;
                if v.out > 0 {
                    e *= v.out as f32 / FADE_OUT as f32;
                    v.out -= 1;
                    if v.out == 0 { alive = false; }
                }
                into[2 * k] += l * v.gl * e * gain;
                into[2 * k + 1] += r * v.gr * e * gain;
                if !alive { break; }
                v.pos += v.rate * v.sign;
                k += 1;
            }
        } else { alive = false; }
        if alive { i += 1 } else { let v = s.voices.remove(i); retire(&mut s.gone, v); }
    }
}

/**
 * The pattern played [repeats] times at [bpm], off the audio thread, as a sound (44.1 kHz stereo, 16 bits): what the
 * pads play, from step 1, with what still rings after the last step (2 s at most, cut where it falls silent).
 * None: no pad has a sound, or no step.
 */
pub fn bounce(bpm: f64, repeats: usize) -> Option<Vec<i16>> {
    let mut s = {
        let g = STATE.lock().unwrap_or_else(|p| p.into_inner());
        let src = g.as_ref()?;
        let mut s = new_state();
        s.pads = src.pads.clone();
        s.steps = src.steps;
        s.cells = src.cells;
        s.swing = src.swing;
        s
    };
    if s.pads.iter().all(|p| p.buf.is_none()) { return None; }
    if (0..s.steps).all(|st| s.cells[st].iter().all(|&v| v == 0)) { return None; }
    let bpm = bpm.clamp(20.0, 400.0);
    let bpf = bpm / 60.0 / SR;
    let steps = s.steps as i64;
    let beats = steps as f64 / 4.0 * repeats.max(1) as f64;
    let frames = (beats / bpf).round() as usize;
    let tail = (2.0 * SR) as usize;
    s.playing = true; s.origin = 0; s.next = 0;
    let gain = f32::from_bits(GAIN.load(Relaxed));
    let mut out = Vec::with_capacity((frames + tail) * 2);
    let mut block = vec![0f32; 512];
    let mut b0 = 0.0;
    let mut done = 0;
    while done < frames + tail {
        let n = if done < frames { 256.min(frames - done) } else { 256.min(frames + tail - done) };   // (the last step of the pattern stops at its end)
        for x in block.iter_mut() { *x = 0.0; }
        if done >= frames { s.playing = false; }
        render(&mut s, &mut block, None, 2 * n, n, b0, bpf, steps, gain);
        out.extend_from_slice(&block[..2 * n]);
        b0 += bpf * n as f64;
        done += n;
        if done >= frames && s.voices.is_empty() { break; }
    }
    // the tail cut where it is silent
    let mut end = out.len() / 2;
    while end > frames && out[2 * end - 1].abs() < 2.0 && out[2 * end - 2].abs() < 2.0 { end -= 1; }
    Some(out[..2 * end].iter().map(|&v| v.round().clamp(-32768.0, 32767.0) as i16).collect())
}

/** pad [i]'s sound as it holds it (44.1 kHz stereo, 16 bits): a project keeps it */
pub fn pcm(i: usize) -> Option<Vec<i16>> {
    // (0.97: only its reference taken under the lock, the copy made after: copied under it, saving a project made the
    // audio thread skip blocks)
    let (buf, frames) = {
        let g = STATE.lock().unwrap_or_else(|p| p.into_inner());
        let p = g.as_ref()?.pads.get(i)?;
        (p.buf.clone()?, p.frames)
    };
    Some(buf[..frames * 2].to_vec())
}

#[cfg(test)]
mod tests {
    use super::*;

    // (the state is shared: the tests run one after the other)
    static ONE: Mutex<()> = Mutex::new(());

    fn reset() {
        *STATE.lock().unwrap_or_else(|p| p.into_inner()) = None;
        *TEST_GRID.lock().unwrap() = (0.0, 120.0 / 60.0 / SR, false);
        PLAY_ASK.store(0, Relaxed);
        ENABLED.store(true, Relaxed);
        for p in 0..PADS { HIT[p].store(0, Relaxed); RELEASE[p].store(false, Relaxed); }
    }

    /// a click: one frame at full scale, then silence (where it starts is easy to find)
    fn click() -> Vec<f32> { let mut v = vec![0f32; 2000]; v[0] = 1.0; v }

    /// the frames where something starts, over `blocks` blocks of 256
    fn onsets(blocks: usize) -> Vec<usize> {
        let mut at = Vec::new();
        for b in 0..blocks {
            let mut out = vec![0f32; 512];
            process(&mut out, 512, &mut []);
            for k in 0..256 { if out[2 * k].abs() > 100.0 { at.push(b * 256 + k); } }
        }
        at
    }

    #[test]
    fn a_touch_plays_at_once() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        load(0, &click(), 1, 44100).unwrap();
        hit(0, 127, false);
        assert_eq!(onsets(2), vec![0]);
    }

    #[test]
    fn the_pattern_plays_its_steps_on_the_grid() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        load(3, &click(), 1, 44100).unwrap();
        set_steps(16);
        set_cell(0, 3, 100);
        set_cell(4, 3, 100);
        play(true);
        // 120 BPM: a sixteenth is 5512.5 frames; nothing moves on the grid: step 1 at once
        let at = onsets(400);
        assert!(at.len() >= 3, "{at:?}");
        assert_eq!(at[0], 0);
        assert!((at[1] as i64 - 4 * 5512).abs() <= 2, "{at:?}");
        // the pattern again after 16 steps
        assert!((at[2] as i64 - (16.0 * 5512.5) as i64).abs() <= 2, "{at:?}");
    }

    #[test]
    fn a_moving_grid_starts_at_the_next_bar() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        *TEST_GRID.lock().unwrap() = (1.5, 120.0 / 60.0 / SR, true);
        load(0, &click(), 1, 44100).unwrap();
        set_cell(0, 0, 100);
        play(true);
        let at = onsets(400);
        // beat 1.5 → the bar at beat 4: 2.5 beats later
        assert!((at[0] as i64 - (2.5 * 22050.0) as i64).abs() <= 2, "{at:?}");
    }

    #[test]
    fn recording_writes_the_nearest_step_and_does_not_play_it_twice() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        load(1, &click(), 1, 44100).unwrap();
        set_steps(16);
        play(true);
        onsets(1);                                    // started (step 0 at frame 0)
        // just before step 4 (4 × 5512.5 frames): a touch, recorded
        let mut frames = 256;
        while frames + 256 < 4 * 5512 - 300 { onsets(1); frames += 256; }
        hit(1, 90, true);
        let at = onsets(30);
        assert_eq!(cells()[4 * PADS + 1], 90);
        // played once by the touch, not again by step 4 right after
        let near: Vec<_> = at.iter().filter(|&&f| f < 600).collect();
        assert_eq!(near.len(), 1, "{at:?}");
    }

    #[test]
    fn a_choke_cuts_the_other_pad() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        let long = vec![0.5f32; 44100];
        load(0, &long, 1, 44100).unwrap();
        load(1, &long, 1, 44100).unwrap();
        set(0, 1.0, 0.0, 0.0, 0, false, false, 1, 1.0, 0.0, 1.0, 5.0, 0.0, 1.0);
        set(1, 1.0, 0.0, 0.0, 0, false, false, 1, 1.0, 0.0, 1.0, 5.0, 0.0, 1.0);
        hit(0, 127, false);
        onsets(4);
        hit(1, 127, false);
        onsets(4);
        // the first one has faded out: one voice left
        assert_eq!(with(|s| s.voices.len()), 1);
    }

    #[test]
    fn the_pattern_bounces_to_a_sound() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        load(0, &click(), 1, 44100).unwrap();
        set_steps(16);
        set_cell(0, 0, 127);
        set_cell(8, 0, 127);
        let pcm = bounce(120.0, 2).unwrap();
        // two bars at 120 BPM: 4 s; the clicks at 0, 1 s, 2 s, 3 s
        let hits: Vec<usize> = (0..pcm.len() / 2).filter(|&f| pcm[2 * f].abs() > 100).collect();
        assert_eq!(hits.len(), 4, "{hits:?}");
        assert!((hits[3] as i64 - 3 * 44100).abs() <= 2, "{hits:?}");
        assert!(pcm.len() / 2 >= 4 * 44100 - 2);
        // nothing playing: none
        set_cell(0, 0, 0); set_cell(8, 0, 0);
        assert!(bounce(120.0, 1).is_none());
    }

    #[test]
    fn a_looped_pad_goes_on_until_let_go_then_releases() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        load(0, &vec![0.5f32; 1000], 1, 44100).unwrap();
        set(0, 1.0, 0.0, 0.0, 0, true, false, 0, 1.0, 0.0, 1.0, 50.0, 0.0, 1.0);
        hit(0, 127, false);
        onsets(20);
        assert_eq!(with(|s| s.voices.len()), 1);
        release(0);
        onsets(4);
        assert_eq!(with(|s| s.voices.len()), 1);
        onsets(12);
        assert_eq!(with(|s| s.voices.len()), 0);
    }

    #[test]
    fn the_envelope_attacks_and_falls_to_its_sustain() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        load(0, &vec![0.5f32; 44100], 1, 44100).unwrap();
        set(0, 1.0, 0.0, 0.0, 0, false, false, 0, 10.0, 10.0, 0.5, 5.0, 0.0, 1.0);
        hit(0, 127, false);
        let mut out = vec![0f32; 2 * 2048];
        process(&mut out, 2 * 2048, &mut []);
        let at = |f: usize| out[2 * f] / (0.5 * 32767.0);
        assert!(at(10) < 0.1, "{}", at(10));
        assert!((at(441) - 1.0).abs() < 0.05, "{}", at(441));
        assert!((at(1500) - 0.5).abs() < 0.05, "{}", at(1500));
    }

    #[test]
    fn a_pad_with_its_effect_on_goes_to_its_part_of_the_bus() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        load(2, &vec![0.5f32; 4000], 1, 44100).unwrap();
        FX_ON[2].store(true, Relaxed);
        hit(2, 127, false);
        let mut out = vec![0f32; 512];
        let mut bus = vec![0f32; PADS * 512];
        process(&mut out, 512, &mut bus);
        FX_ON[2].store(false, Relaxed);
        assert!(out.iter().all(|v| v.abs() < 1e-3), "nothing dry");
        assert!(bus[2 * 512 + 100].abs() > 1000.0, "its part of the bus");
        assert!(bus[..2 * 512].iter().all(|v| v.abs() < 1e-3), "the others' parts quiet");
    }

    #[test]
    fn its_start_and_end_cut_its_sound() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        // a ramp 0..1 over 10 000 frames: where it starts and ends tells the part
        let ramp: Vec<f32> = (0..10_000).map(|k| k as f32 / 10_000.0).collect();
        load(0, &ramp, 1, 44100).unwrap();
        set(0, 1.0, 0.0, 0.0, 0, false, false, 0, 0.5, 0.0, 1.0, 5.0, 0.5, 0.75);
        hit(0, 127, false);
        let mut all = Vec::new();
        for _ in 0..40 { let mut o = vec![0f32; 512]; process(&mut o, 512, &mut []); for k in 0..256 { all.push(o[2 * k] / 32767.0); } }
        let first = all.iter().position(|v| v.abs() > 1e-3).unwrap();
        let played = all.iter().filter(|v| v.abs() > 1e-3).count();
        assert!((all[first + 40] - 0.504).abs() < 0.01, "starts at half: {}", all[first + 40]);
        assert!((played as i64 - 2500).abs() < 30, "a quarter of it: {played}");
    }

    #[test]
    fn swing_delays_every_second_step() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        load(2, &click(), 1, 44100).unwrap();
        set_cell(0, 2, 100);
        set_cell(1, 2, 100);
        set_swing(0.5);
        play(true);
        let at = onsets(40);
        // the second step: half a sixteenth later than straight
        assert!((at[1] as i64 - (1.5 * 5512.5) as i64).abs() <= 2, "{at:?}");
    }

    #[test]
    fn a_muted_pad_is_silent() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        load(5, &vec![0.5f32; 20_000], 1, 44100).unwrap();
        set(5, 1.0, 0.0, 0.0, 0, false, false, 0, 0.0, 0.0, 1.0, 5.0, 0.0, 1.0);
        let run = || { let mut m = 0f32; for _ in 0..6 { let mut o = vec![0f32; 512]; process(&mut o, 512, &mut []); for x in o { m = m.max(x.abs()); } } m };
        MUTED[5].store(true, Relaxed);
        hit(5, 127, false);
        assert!(run() < 1e-3, "muted: nothing");
        MUTED[5].store(false, Relaxed);
        hit(5, 127, false);
        assert!(run() > 100.0, "unmuted: it sounds");
        // muted while it plays: it fades out
        MUTED[5].store(true, Relaxed);
        let _ = run();
        assert!(run() < 1e-3, "muted while playing: gone");
        MUTED[5].store(false, Relaxed);
    }

    #[test]
    fn a_transposed_pad_stays_clean() {
        let _o = ONE.lock().unwrap_or_else(|p| p.into_inner());
        reset();
        // 5 kHz, down five semitones: nothing else within 55 dB (a straight line between frames left -34 dB)
        let x: Vec<f32> = (0..88200).map(|k| (2.0 * std::f64::consts::PI * 5000.0 * k as f64 / 44100.0).sin() as f32 * 0.5).collect();
        load(0, &x, 1, 44100).unwrap();
        set(0, 1.0, 0.0, -5.0, 0, false, false, 0, 0.5, 0.0, 1.0, 5.0, 0.0, 1.0);
        hit(0, 127, false);
        let mut y: Vec<f64> = Vec::new();
        for _ in 0..200 { let mut o = vec![0f32; 512]; process(&mut o, 512, &mut []); y.extend(o.chunks_exact(2).map(|f| f[0] as f64)); }
        let y = &y[8192..8192 + 32768];
        let w = 2.0 * std::f64::consts::PI * 5000.0 * 2f64.powf(-5.0 / 12.0) / 44100.0;
        let k = 2.0 / y.len() as f64;
        let a: f64 = k * y.iter().enumerate().map(|(i, v)| v * (i as f64 * w).sin()).sum::<f64>();
        let b: f64 = k * y.iter().enumerate().map(|(i, v)| v * (i as f64 * w).cos()).sum::<f64>();
        let e: f64 = y.iter().enumerate().map(|(i, v)| (v - a * (i as f64 * w).sin() - b * (i as f64 * w).cos()).powi(2)).sum();
        let db = 10.0 * (e / y.iter().map(|v| v * v).sum::<f64>()).log10();
        assert!(db < -55.0, "{db} dB");
    }
}
