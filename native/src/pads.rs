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
const FADE_IN: f32 = 1.0 / 8.0;
/// frames of a voice cut (a pad played again, a choke, a gate let go)
const FADE_OUT: u32 = 220;

#[derive(Clone)]
struct Pad {
    buf: Option<Arc<Vec<i16>>>,
    frames: usize,
    gain: f32,
    pan: f32,
    rate: f64,
    reverse: bool,
    gate: bool,
    choke: u8,
}

impl Pad {
    const EMPTY: Pad = Pad { buf: None, frames: 0, gain: 1.0, pan: 0.0, rate: 1.0, reverse: false, gate: false, choke: 0 };
}

#[derive(Clone)]
struct Voice {
    pad: usize,
    buf: Option<Arc<Vec<i16>>>,
    frames: usize,
    pos: f64,
    rate: f64,
    reverse: bool,
    gl: f32,
    gr: f32,
    fade_in: f32,
    /// frames left of its fade out (0: none)
    out: u32,
    /// at its start: frames to wait in this block (a step falls inside the block)
    wait: usize,
}

struct State {
    pads: Vec<Pad>,
    voices: Vec<Voice>,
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
}

static STATE: Mutex<Option<State>> = Mutex::new(None);
/// a touch: velocity + 1 (0: none), and whether it records
static HIT: [AtomicU8; PADS] = [const { AtomicU8::new(0) }; PADS];
static HIT_REC: [AtomicBool; PADS] = [const { AtomicBool::new(false) }; PADS];
static RELEASE: [AtomicBool; PADS] = [const { AtomicBool::new(false) }; PADS];
static PLAY_ASK: AtomicU8 = AtomicU8::new(0);          // 1 start, 2 stop
/// 0.90.3: the sequencer's ⏻ (asleep: nothing is done in the audio thread)
pub static ENABLED: AtomicBool = AtomicBool::new(false);
pub static GAIN: AtomicU32 = AtomicU32::new(0x3f80_0000); // 1.0
/// the screen's view: playing, the step (float, -1 none), the steps
static INFO: [AtomicU32; 3] = [const { AtomicU32::new(0) }; 3];
static LEVEL: [AtomicU32; PADS] = [const { AtomicU32::new(0) }; PADS];

fn new_state() -> State {
    State {
        pads: vec![Pad::EMPTY; PADS],
        voices: Vec::with_capacity(VOICES),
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
    }
}

fn with<R>(f: impl FnOnce(&mut State) -> R) -> R {
    let mut g = STATE.lock().unwrap_or_else(|p| p.into_inner());
    f(g.get_or_insert_with(new_state))
}

// ------------------------------------------------------------------ from the app

/// A sound into pad `i`: `data` interleaved by `channels` at `rate`, full scale 1.0. Returns its length in seconds.
pub fn load(i: usize, data: &[f32], channels: usize, rate: u32) -> Result<f64, String> {
    if i >= PADS { return Err("pad".into()); }
    if channels == 0 || rate < 4000 || data.len() < channels { return Err("empty sound".into()); }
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
pub fn set(i: usize, gain: f32, pan: f32, semis: f32, reverse: bool, gate: bool, choke: u8) {
    if i >= PADS { return; }
    with(|s| {
        let p = &mut s.pads[i];
        p.gain = gain.clamp(0.0, 4.0);
        p.pan = pan.clamp(-1.0, 1.0);
        p.rate = 2f64.powf(semis.clamp(-24.0, 24.0) as f64 / 12.0);
        p.reverse = reverse;
        p.gate = gate;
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
        s.voices.remove(0);
    }
    let g = p.gain * (vel as f32 / 127.0);
    let a = (p.pan.clamp(-1.0, 1.0) + 1.0) * std::f32::consts::FRAC_PI_4;
    s.voices.push(Voice {
        pad, frames: p.frames, pos: if p.reverse { (p.frames - 1) as f64 } else { 0.0 }, rate: p.rate, reverse: p.reverse,
        gl: g * a.cos() * std::f32::consts::SQRT_2, gr: g * a.sin() * std::f32::consts::SQRT_2,
        fade_in: 0.0, out: 0, wait, buf: Some(buf),
    });
    s.levels[pad] = 1.0;
}

/// One block: `out` (stereo interleaved, the 16-bit scale) gets the pads added
pub fn process(out: &mut [f32], n2: usize) {
    let n = n2 / 2;
    if n == 0 || out.len() < n2 || !ENABLED.load(Relaxed) { return; }
    let mut g = match STATE.try_lock() { Ok(g) => g, Err(_) => return };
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
            for v in s.voices.iter_mut() { if s.pads[v.pad].gate && v.out == 0 { v.out = FADE_OUT; } }
        }
        _ => {}
    }
    let steps = s.steps.clamp(1, MAX_STEPS) as i64;
    // the touches first: a step of this block they record is then skipped
    for p in 0..PADS {
        if RELEASE[p].swap(false, Relaxed) && s.pads[p].gate {
            for v in s.voices.iter_mut() { if v.pad == p && v.out == 0 { v.out = FADE_OUT; } }
        }
        let h = HIT[p].swap(0, Relaxed);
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
    render(s, out, n, b0, bpf, steps, gain);
    // the lights: each pad's voices, and fading
    for p in 0..PADS { s.levels[p] *= 0.82; }
    for v in s.voices.iter() { if s.levels[v.pad] < 0.35 { s.levels[v.pad] = 0.35; } }
    INFO[0].store((if s.playing { 1.0f32 } else { 0.0 }).to_bits(), Relaxed);
    let pos = if s.playing && b0 * 4.0 >= s.origin as f64 { ((six(b0) - s.origin as f64).rem_euclid(steps as f64)) as f32 } else { -1.0 };
    INFO[1].store(pos.to_bits(), Relaxed);
    INFO[2].store((steps as f32).to_bits(), Relaxed);
    for p in 0..PADS { LEVEL[p].store(s.levels[p].to_bits(), Relaxed); }
}

/** the steps of the pattern that fall in this block (from [b0], [bpf] beats a frame), then the voices, into [out] */
fn render(s: &mut State, out: &mut [f32], n: usize, b0: f64, bpf: f64, steps: i64, gain: f32) {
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
                start(s, p, v, off.min(n - 1));
            }
        }
    }
    // the voices
    let mut i = 0;
    while i < s.voices.len() {
        let v = &mut s.voices[i];
        let mut alive = true;
        if let Some(buf) = v.buf.as_ref() {
            let last = v.frames.saturating_sub(1) as f64;
            let mut k = v.wait;
            v.wait = 0;
            while k < n {
                if v.pos < 0.0 || v.pos > last { alive = false; break; }
                let f = v.pos.floor();
                let fi = f as usize;
                let t = (v.pos - f) as f32;
                let j = (fi + 1).min(v.frames - 1);
                let l = buf[2 * fi] as f32 + (buf[2 * j] as f32 - buf[2 * fi] as f32) * t;
                let r = buf[2 * fi + 1] as f32 + (buf[2 * j + 1] as f32 - buf[2 * fi + 1] as f32) * t;
                let mut e = 1.0f32;
                if v.fade_in < 1.0 { v.fade_in = (v.fade_in + FADE_IN).min(1.0); e *= v.fade_in; }
                if v.out > 0 {
                    e *= v.out as f32 / FADE_OUT as f32;
                    v.out -= 1;
                    if v.out == 0 { alive = false; }
                }
                out[2 * k] += l * v.gl * e * gain;
                out[2 * k + 1] += r * v.gr * e * gain;
                if !alive { break; }
                if v.reverse { v.pos -= v.rate } else { v.pos += v.rate }
                k += 1;
            }
        } else { alive = false; }
        if alive { i += 1 } else { s.voices.remove(i); }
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
        render(&mut s, &mut block, n, b0, bpf, steps, gain);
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
    let g = STATE.lock().unwrap_or_else(|p| p.into_inner());
    let p = g.as_ref()?.pads.get(i)?;
    p.buf.as_ref().map(|b| b[..p.frames * 2].to_vec())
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
            process(&mut out, 512);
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
        set(0, 1.0, 0.0, 0.0, false, false, 1);
        set(1, 1.0, 0.0, 0.0, false, false, 1);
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
}
