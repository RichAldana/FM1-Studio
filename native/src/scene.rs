//! The scene player (0.74): the second player, apart from the jam's 4 loops (loops.rs).
//! Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
//!
//! The app (Scenes.kt) resolves a scene into PLAYS: each part of each clip, at its bar, for its passes, on its clip's
//! row (lane). This plays them at the scene's tempo (4/4), from its own clock:
//!  - the sounds are loaded first, off the audio thread, each already fitted to its pass's length (stretched when the
//!    tempo asks between half and twice its length; otherwise played as it is, cut or followed by silence);
//!  - each lane whose parts have effects borrows one of the jam loops' effect tracks (3-6: the jam player is held while
//!    a scene plays), its effects made ready beforehand (fx::prepare); here only the choice changes, at each part;
//!    the other lanes go dry into the loops' strip (the preview's part);
//!  - at the scene's end: again (passes), or the scene queued next, or the end;
//!  - a scene queued while one plays starts at the next bar, at the scene's end, or at once.
//! Nothing here allocates in the audio thread: the plays and sounds are made by the app's calls.

use std::sync::atomic::{AtomicI32, AtomicU32, AtomicU8, Ordering::Relaxed};
use std::sync::{Arc, Mutex};

pub const LANES: usize = 8;
const SR: f64 = crate::loops::SR;
const FADE: usize = 96;                 // frames faded at each pass's two ends (no click)
/// the jam loops' tracks a lane may borrow for its effects (fx.rs: 3-6)
pub const FX_TRACKS: usize = crate::loops::SLOTS;

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Play {
    pub sound: usize,
    pub lane: usize,
    pub start: u32,        // bars from the scene's start
    pub bars: u32,         // a pass
    pub repeats: u32,
    pub fx: i32,           // the effect's index (fx list), -1 none
    pub track: i32,        // the borrowed track (0..FX_TRACKS), -1: dry
    pub gain: f32,
    pub pan: f32,
    pub mode: u8,          // MODE_*: the sound repeats over the pass (all but ONCE)
    pub env: Env,
}

/// A part's envelope (ADSR), times in frames: over the whole part, or again at each pass (`retrig`). The release
/// sounds after the part's end (the sound goes on, fading), over what follows on the row.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Env {
    pub a: f32,
    pub d: f32,
    pub s: f32,            // 0..1
    pub r: f32,
    pub retrig: bool,
}

impl Env {
    pub const FLAT: Env = Env { a: 0.0, d: 0.0, s: 1.0, r: 0.0, retrig: false };
    fn flat(&self) -> bool { self.a < 1.0 && self.d < 1.0 && self.s >= 0.999 && self.r < 1.0 }
    /// attack, decay, sustain at `t` frames from the note's start
    fn ads(&self, t: f64) -> f32 {
        let t = t as f32;
        if t < self.a { t / self.a } else if t < self.a + self.d { 1.0 - (1.0 - self.s) * (t - self.a) / self.d } else { self.s }
    }
    /// the gain at `t` frames from the part's start, the part `len` frames long, its passes `pass` long
    fn at(&self, t: f64, pass: f64, len: f64) -> f32 {
        // the note: the part, or (retrig) the pass it is in; after the part's end, its last pass
        let (t, l) = if self.retrig { (if t < len { t % pass } else { t - (len - pass) }, pass) } else { (t, len) };
        if t < l { return self.ads(t); }
        if self.r < 1.0 { return 0.0; }
        let x = ((t - l) as f32 / self.r).min(1.0);
        self.ads(l) * (1.0 - x) * (1.0 - x)
    }
}

#[derive(Clone, Debug, Default)]
pub struct Sched {
    pub plays: Vec<Play>,
    pub total: u32,        // bars
    pub passes: u32,       // 0: for ever
    pub bpm: f64,
    pub tag: i32,          // the app's scene number
    /// per play (same order), the pad gesture recorded over its part: (beat from the part's start, x, y, finger down),
    /// in time order; empty: the effect at rest
    pub gestures: Vec<Vec<(f32, f32, f32, bool)>>,
    /// bars (from, to) played again and again (recording a gesture: a bar before the part, then the part); none: the scene
    pub region: Option<(u32, u32)>,
    /** the bar it starts from (a change heard at once: the scene queued again where it was); 0 its start */
    pub at: f64,
}

impl Sched {
    fn fpb(&self) -> f64 { 4.0 * 60.0 / self.bpm.clamp(30.0, 300.0) * SR }
}

pub const MODE_LOOP: u8 = 0;
pub const MODE_ONCE: u8 = 1;
pub const MODE_REVERSE: u8 = 2;
pub const MODE_RANDOM: u8 = 3;
pub const MODE_GLITCH: u8 = 4;

pub const WHEN_NOW: u8 = 0;
pub const WHEN_BAR: u8 = 1;
pub const WHEN_END: u8 = 2;

struct Player {
    sounds: Vec<Option<Arc<Vec<i16>>>>,
    cur: Option<Sched>,
    next: Option<(Sched, u8)>,
    pos: f64,              // frames into the scene's pass
    pass: u32,
    playing: bool,
    chosen: [i32; FX_TRACKS],   // what each borrowed track plays now (-2: not set yet)
    touching: [bool; FX_TRACKS], // a gesture moves the track's pad
    retired: Option<Sched>,     // a scene the audio thread let go: freed by the app's next call
}

static P: Mutex<Player> = Mutex::new(Player {
    sounds: Vec::new(), cur: None, next: None, pos: 0.0, pass: 0, playing: false, chosen: [-2; FX_TRACKS], touching: [false; FX_TRACKS], retired: None,
});

/// 0 stopped, 1 playing, 2 ended by itself (the app then does what "after the scene" says, if it queued nothing)
pub static STATE: AtomicU8 = AtomicU8::new(0);
static BAR: AtomicU32 = AtomicU32::new(0);         // f32 bits: where it plays, in bars from the scene's start
static PASS: AtomicU32 = AtomicU32::new(0);
pub static TAG: AtomicI32 = AtomicI32::new(-1);    // the scene playing

fn lock() -> std::sync::MutexGuard<'static, Player> { P.lock().unwrap_or_else(|p| p.into_inner()) }

/// Sound `i` (interleaved by `channels` at `rate`, full scale 1.0), fitted to `target` frames at 44.1 kHz (0: as it
/// is). Off the audio thread (resampling and stretching take a while). Its length in frames, or 0 when refused.
pub fn set_sound(i: usize, data: &[f32], channels: usize, rate: u32, target: usize, semis: f32, speed: f32, mode: u8, steps: usize, seed: u32, eq: [f32; 4]) -> usize {
    if channels == 0 || rate < 4000 || data.len() < channels * 2 || i > 4096 { return 0; }
    let frames_in = (data.len() / channels).min(rate as usize * 120);
    let mut st = vec![0f32; frames_in * 2];
    for f in 0..frames_in {
        let l = data[f * channels];
        st[2 * f] = l;
        st[2 * f + 1] = if channels > 1 { data[f * channels + 1] } else { l };
    }
    let st = if rate == SR as u32 { st } else { crate::loops::resample(&st, rate as f64, SR) };
    let pcm: Vec<i16> = st.iter().map(|&v| (v * 32767.0).round().clamp(-32768.0, 32767.0) as i16).collect();
    let pcm = shape(pcm, target, semis, speed, mode, steps, seed, eq);
    let n = pcm.len() / 2;
    let a = Arc::new(pcm);
    let old = {
        let mut g = lock();
        if g.sounds.len() <= i { g.sounds.resize(i + 1, None); }
        g.sounds[i].replace(a)
    };
    drop(old);       // (freed out of the lock)
    n
}

/// `pcm` made `factor` times as long, by steps the stretcher accepts; `semis` (semitones) on the first
fn stretch_any(mut pcm: Vec<i16>, factor: f64, semis: f64) -> Vec<i16> {
    let mut f = factor;
    let mut sm = semis;
    for _ in 0..4 {
        let step = f.clamp(crate::loops::FACTOR_MIN, crate::loops::FACTOR_MAX);
        if (step - 1.0).abs() > 0.002 || sm != 0.0 {
            if let Some(o) = crate::loops::stretch_pcm(&pcm, step, sm) { pcm = o; }
        }
        sm = 0.0;
        f /= step;
        if (f - 1.0).abs() < 0.002 { break; }
    }
    pcm
}

fn rng(s: &mut u32) -> u32 { *s ^= *s << 13; *s ^= *s >> 17; *s ^= *s << 5; *s }

/// `len` frames of `src` from frame `from` into `dst` at frame `at` (the two ends faded a little: no click)
fn put(dst: &mut [i16], at: usize, src: &[i16], from: usize, len: usize, backwards: bool) {
    let fade = 48usize.min(len / 2).max(1);
    for j in 0..len {
        let d = at + j;
        if 2 * d + 1 >= dst.len() { break; }
        let sj = if backwards { len - 1 - j } else { j };
        let sf = from + sj;
        if 2 * sf + 1 >= src.len() { break; }
        let k = if j < fade { j as f32 / fade as f32 } else if len - j <= fade { (len - j) as f32 / fade as f32 } else { 1.0 };
        dst[2 * d] = (src[2 * sf] as f32 * k) as i16;
        dst[2 * d + 1] = (src[2 * sf + 1] as f32 * k) as i16;
    }
}

/// The sound as a part plays it: fitted to its pass (when the tempo asks between half and twice its length),
/// moved by `semis` and played `speed` times as fast, then by `mode`: reversed, its `steps` slices in another
/// order (random) or played with stutters, repeats, reversed and muted slices (glitch). `seed` makes the draw.
/// ONCE is not fitted: it keeps its own length (a hit).
fn shape(pcm: Vec<i16>, target: usize, semis: f32, speed: f32, mode: u8, steps: usize, seed: u32, eq: [f32; 4]) -> Vec<i16> {
    let frames = pcm.len() / 2;
    if frames < 2 { return pcm; }
    let speed = (speed as f64).clamp(0.25, 4.0);
    let semis = (semis as f64).clamp(-24.0, 24.0);
    let mut fit = 1.0;
    if mode != MODE_ONCE && target > 64 && frames > 64 {
        let f = target as f64 / frames as f64;
        if (f - 1.0).abs() > 0.002 && (crate::loops::FACTOR_MIN..=crate::loops::FACTOR_MAX).contains(&f) { fit = f; }
    }
    let mut out = if frames > 64 { stretch_any(pcm, fit / speed, semis) } else { pcm };
    let n = out.len() / 2;
    match mode {
        MODE_REVERSE => {
            let mut r = vec![0i16; out.len()];
            for f in 0..n { r[2 * f] = out[2 * (n - 1 - f)]; r[2 * f + 1] = out[2 * (n - 1 - f) + 1]; }
            out = r;
        }
        MODE_RANDOM | MODE_GLITCH if n >= 256 => {
            let steps = steps.clamp(2, 256).min(n / 16).max(2);
            let edge = |k: usize| k * n / steps;
            let mut rg = seed | 1;
            let mut r = vec![0i16; out.len()];
            if mode == MODE_RANDOM {
                let mut order: Vec<usize> = (0..steps).collect();
                for k in (1..steps).rev() { let j = (rng(&mut rg) as usize) % (k + 1); order.swap(k, j); }
                if order.iter().enumerate().all(|(k, &v)| k == v) { order.swap(0, steps - 1); }
                for k in 0..steps { let o = order[k]; put(&mut r, edge(k), &out, edge(o), edge(o + 1) - edge(o), false); }
            } else {
                for k in 0..steps {
                    let (a, len) = (edge(k), edge(k + 1) - edge(k));
                    let pick = rng(&mut rg) % 100;
                    match pick {
                        0..=49 => put(&mut r, a, &out, a, len, false),
                        50..=64 => { let q = if k > 0 { k - 1 } else { k }; put(&mut r, a, &out, edge(q), len.min(edge(q + 1) - edge(q)), false) }
                        65..=76 => { let h = (len / 2).max(1); put(&mut r, a, &out, a, h, false); put(&mut r, a + h, &out, a, len - h, false) }
                        77..=86 => put(&mut r, a, &out, a, len, true),
                        87..=92 => {}
                        _ => { let o = (rng(&mut rg) as usize) % steps; put(&mut r, a, &out, edge(o), len.min(edge(o + 1) - edge(o)), false) }
                    }
                }
            }
            out = r;
        }
        _ => {}
    }
    equalize(&mut out, eq, mode != MODE_ONCE);
    out
}

/// One biquad (RBJ), its two states per channel
#[derive(Clone, Copy)]
struct Biquad { b0: f32, b1: f32, b2: f32, a1: f32, a2: f32 }

impl Biquad {
    /// kind 0 low shelf, 1 peak, 2 high shelf; `db` gain at `hz`
    fn new(kind: u8, hz: f32, db: f32, q: f32) -> Biquad {
        let a = 10f32.powf(db / 40.0);
        let w = 2.0 * std::f32::consts::PI * (hz / SR as f32).min(0.45);
        let (cw, sw) = (w.cos(), w.sin());
        let (b0, b1, b2, a0, a1, a2) = match kind {
            1 => {
                let al = sw / (2.0 * q);
                (1.0 + al * a, -2.0 * cw, 1.0 - al * a, 1.0 + al / a, -2.0 * cw, 1.0 - al / a)
            }
            _ => {
                let al = sw / 2.0 * std::f32::consts::SQRT_2;      // shelf slope 1
                let sa = 2.0 * a.sqrt() * al;
                if kind == 0 {
                    (a * ((a + 1.0) - (a - 1.0) * cw + sa), 2.0 * a * ((a - 1.0) - (a + 1.0) * cw), a * ((a + 1.0) - (a - 1.0) * cw - sa),
                     (a + 1.0) + (a - 1.0) * cw + sa, -2.0 * ((a - 1.0) + (a + 1.0) * cw), (a + 1.0) + (a - 1.0) * cw - sa)
                } else {
                    (a * ((a + 1.0) + (a - 1.0) * cw + sa), -2.0 * a * ((a - 1.0) + (a + 1.0) * cw), a * ((a + 1.0) + (a - 1.0) * cw - sa),
                     (a + 1.0) - (a - 1.0) * cw + sa, 2.0 * ((a - 1.0) - (a + 1.0) * cw), (a + 1.0) - (a - 1.0) * cw - sa)
                }
            }
        };
        Biquad { b0: b0 / a0, b1: b1 / a0, b2: b2 / a0, a1: a1 / a0, a2: a2 / a0 }
    }
}

/// The part's equaliser on its sound: bass (shelf, 200 Hz), middle (`eq[2]` Hz) and treble (shelf, 4 kHz), in dB.
/// A sound that repeats is run twice and the second run kept: its start then follows its end (no click at the seam).
fn equalize(pcm: &mut [i16], eq: [f32; 4], looped: bool) {
    let [lo, mid, hz, hi] = eq;
    let bands: Vec<Biquad> = [(0u8, 200.0, lo, 0.7), (1, hz.clamp(80.0, 12000.0), mid, 0.9), (2, 4000.0, hi, 0.7)].iter()
        .filter(|b| b.2.abs() >= 0.05).map(|&(k, f, db, q)| Biquad::new(k, f, db.clamp(-24.0, 24.0), q)).collect();
    if bands.is_empty() { return; }
    let n = pcm.len() / 2;
    let mut z = vec![[0f32; 4]; bands.len() * 2];         // per band and channel: x1, x2, y1, y2
    for run in 0..(if looped { 2 } else { 1 }) {
        let keep = !looped || run == 1;
        for f in 0..n {
            for ch in 0..2 {
                let mut x = pcm[2 * f + ch] as f32;
                for (b, q) in bands.iter().enumerate() {
                    let st = &mut z[2 * b + ch];
                    let y = q.b0 * x + q.b1 * st[0] + q.b2 * st[1] - q.a1 * st[2] - q.a2 * st[3];
                    st[1] = st[0]; st[0] = x; st[3] = st[2]; st[2] = y;
                    x = y;
                }
                if keep { pcm[2 * f + ch] = x.round().clamp(-32768.0, 32767.0) as i16; }
            }
        }
    }
}

/// The sounds let go (none may play: call it stopped)
pub fn clear_sounds() {
    let old = { let mut g = lock(); if g.playing { return; } std::mem::take(&mut g.sounds) };
    drop(old);
}

/// Scene `s` to play: at once when nothing plays (or `when` is now), else at the next bar or at the scene's end.
pub fn queue(s: Sched, when: u8) {
    let old = {
        let mut g = lock();
        drop(g.retired.take());
        if !g.playing || when == WHEN_NOW || g.cur.is_none() {
            let old = g.cur.replace(s);
            g.next = None;
            g.pos = g.cur.as_ref().map_or(0.0, |c| {
                let fpb = c.fpb();
                match c.region.filter(|r| r.0 < r.1) {
                    Some(r) => { let (lo, hi) = (r.0 as f64 * fpb, r.1 as f64 * fpb); (c.at * fpb).clamp(lo, (hi - 1.0).max(lo)) }
                    None => (c.at.max(0.0) * fpb).min((c.total.max(1) as f64 * fpb - 1.0).max(0.0)),
                }
            });
            g.pass = 0;
            g.playing = true;
            g.chosen = [-2; FX_TRACKS];
            g.touching = [false; FX_TRACKS];
            if let Some(c) = g.cur.as_ref() { TAG.store(c.tag, Relaxed); }
            STATE.store(1, Relaxed);
            (old, None)
        } else {
            (None, g.next.replace((s, when)).map(|n| n.0))
        }
    };
    drop(old);
}

/// Stop at once (the borrowed tracks' effects are let go by the app)
pub fn stop() {
    let old = {
        let mut g = lock();
        g.playing = false;
        g.pos = 0.0;
        drop(g.retired.take());
        (g.cur.take(), g.next.take())
    };
    STATE.store(0, Relaxed);
    BAR.store(0f32.to_bits(), Relaxed);
    drop(old);
}

/// the engine's calls of `process`, those too short for the parts, those that found the player busy (diagnosis)
static CALLS: AtomicU32 = AtomicU32::new(0);
static SHORT: AtomicU32 = AtomicU32::new(0);
static BUSY: AtomicU32 = AtomicU32::new(0);
static PLAYED: AtomicU32 = AtomicU32::new(0);
static POS: AtomicU32 = AtomicU32::new(0);
/// the loudest sample the scene wrote (before the effects and the loops' strip), since it was last read
static PEAK: AtomicU32 = AtomicU32::new(0);

/// [calls, short, busy, sounds loaded, calls that played, frames played since the start (thousands), the scene's
/// peak since the last read (0..1, before the effects)]
pub fn debug() -> [f32; 7] {
    let sounds = lock().sounds.iter().filter(|s| s.is_some()).count();
    [CALLS.load(Relaxed) as f32, SHORT.load(Relaxed) as f32, BUSY.load(Relaxed) as f32, sounds as f32,
     PLAYED.load(Relaxed) as f32, f32::from_bits(POS.load(Relaxed)) / 1000.0, PEAK.swap(0, Relaxed) as f32 / 32767.0]
}

/// [state, bar, pass, tag]
pub fn info() -> [f32; 4] {
    [STATE.load(Relaxed) as f32, f32::from_bits(BAR.load(Relaxed)), PASS.load(Relaxed) as f32, TAG.load(Relaxed) as f32]
}

/// One block: each lane's parts added to `parts` (the loops' part per borrowed track, `SLOTS` the dry one), `n2`
/// values a part (stereo interleaved, the 16-bit scale).
pub fn process(parts: &mut [f32], n2: usize) {
    CALLS.fetch_add(1, Relaxed);
    let n = n2 / 2;
    if n == 0 || parts.len() < (FX_TRACKS + 1) * n2 { SHORT.fetch_add(1, Relaxed); return; }
    // (never waits: a block of silence while the app loads; a lock poisoned by an old panic is taken as it is)
    let mut g = match P.try_lock() {
        Ok(g) => g,
        Err(std::sync::TryLockError::Poisoned(p)) => p.into_inner(),
        Err(std::sync::TryLockError::WouldBlock) => { BUSY.fetch_add(1, Relaxed); return }
    };
    if !g.playing { return; }
    PLAYED.fetch_add(1, Relaxed);
    let mut k = 0usize;
    while k < n && g.playing {
        let Some(cur) = g.cur.as_ref() else { break };
        let fpb = cur.fpb();
        let total = (cur.total.max(1) as f64) * fpb;
        // a region played again and again (recording a gesture), valid when it lies inside the scene
        let region = cur.region.filter(|r| r.0 < r.1).map(|r| (r.0 as f64 * fpb, (r.1 as f64 * fpb).min(total))).filter(|r| r.0 < r.1);
        // up to the scene's end, or to the next bar when a scene waits for it
        let boundary = match (region, g.next.as_ref().map(|x| x.1)) {
            (Some((_, hi)), _) => hi,
            (None, Some(WHEN_BAR)) => (((g.pos / fpb) + 1e-9).floor() + 1.0).mul_add(fpb, 0.0).min(total),
            _ => total,
        };
        let room = ((boundary - g.pos).ceil().max(0.0) as usize).min(n - k);
        if room > 0 {
            render(&mut g, parts, n2, k, room);
            g.pos += room as f64;
            k += room;
        }
        if g.pos + 0.5 < boundary { continue; }
        if let Some((lo, _)) = region { g.pos = lo; continue; }          // the region again
        // (a scene queued for "the end" waits for this one's last pass; one that plays for ever ends each pass)
        let passes = g.cur.as_ref().map_or(1, |c| c.passes);
        let last_pass = passes == 0 || g.pass + 1 >= passes;
        let take = match g.next.as_ref().map(|x| x.1) { Some(WHEN_END) => last_pass, Some(_) => true, None => false };
        if take {
            let (s, _) = g.next.take().unwrap();
            // the scene queued takes over (from its start), here; the old one is freed by the app's next call
            TAG.store(s.tag, Relaxed);
            let old = g.cur.replace(s);
            g.retired = old;
            g.pos = 0.0; g.pass = 0; g.chosen = [-2; FX_TRACKS];
        } else {
            g.pass += 1;
            if passes == 0 || g.pass < passes { g.pos = 0.0; } else { g.playing = false; STATE.store(2, Relaxed); }
        }
    }
    if let Some(c) = g.cur.as_ref() {
        BAR.store(((g.pos / c.fpb()) as f32).to_bits(), Relaxed);
    }
    POS.store((g.pos as f32).to_bits(), Relaxed);
    PEAK.fetch_max(parts.iter().fold(0f32, |m, v| m.max(v.abs())).min(1e9) as u32, Relaxed);
    PASS.store(g.pass, Relaxed);
}

/// frames `[k, k+m)` of the block from the scene's place `g.pos`
fn render(g: &mut Player, parts: &mut [f32], n2: usize, k: usize, m: usize) {
    let Some(cur) = g.cur.as_ref() else { return };
    let fpb = cur.fpb();
    let p0 = g.pos;
    // each borrowed track: the effect of the part playing on its lane now
    let mut want = [-1i32; FX_TRACKS];
    for pl in &cur.plays {
        if pl.track < 0 || pl.fx < 0 { continue; }
        let s = pl.start as f64 * fpb;
        let e = s + (pl.bars.max(1) * pl.repeats.max(1)) as f64 * fpb;
        if p0 >= s && p0 < e { want[pl.track as usize] = pl.fx; }
    }
    for t in 0..FX_TRACKS {
        if want[t] != g.chosen[t] {
            crate::fx::select_on(3 + t, want[t]);
            g.chosen[t] = want[t];
        }
    }
    // each borrowed track: the gesture of the part playing on it, where it is now (the finger lifted after it)
    let mut moved = [false; FX_TRACKS];
    for (i, pl) in cur.plays.iter().enumerate() {
        if pl.track < 0 || pl.fx < 0 { continue; }
        let Some(pts) = cur.gestures.get(i) else { continue };
        if pts.is_empty() { continue; }
        let s = pl.start as f64 * fpb;
        let e = s + (pl.bars.max(1) * pl.repeats.max(1)) as f64 * fpb;
        if p0 < s || p0 >= e { continue; }
        let beat = ((p0 - s) / fpb * 4.0) as f32;
        let at = pts.partition_point(|q| q.0 <= beat);
        let t = pl.track as usize;
        if at == 0 {
            if g.touching[t] { crate::fx::touch_on(3 + t, pts[0].1, pts[0].2, false); }
        } else {
            let q = pts[at - 1];
            crate::fx::touch_on(3 + t, q.1, q.2, q.3);
        }
        moved[t] = true;
    }
    for t in 0..FX_TRACKS {
        if g.touching[t] && !moved[t] { crate::fx::touch_on(3 + t, 0.5, 0.5, false); }
        g.touching[t] = moved[t];
    }
    for pl in &cur.plays {
        let Some(Some(snd)) = g.sounds.get(pl.sound) else { continue };
        let frames = snd.len() / 2;
        if frames == 0 { continue; }
        let s = pl.start as f64 * fpb;
        let pass = (pl.bars.max(1) as f64) * fpb;
        let reps = pl.repeats.max(1) as f64;
        let len = pass * reps;
        let e = s + len;
        let rel = if pl.env.r >= 1.0 { pl.env.r as f64 } else { 0.0 };
        if p0 + m as f64 <= s || p0 >= e + rel { continue; }
        let part = if pl.track >= 0 { pl.track as usize } else { FX_TRACKS };
        let out = &mut parts[part * n2..(part + 1) * n2];
        let (gl, gr) = (pl.gain * (1.0 - pl.pan).min(1.0), pl.gain * (1.0 + pl.pan).min(1.0));
        let pass_n = pass.round() as usize;
        let flat = pl.env.flat();
        let once = pl.mode == MODE_ONCE;
        for j in 0..m {
            let at = p0 + j as f64;
            if at < s || at >= e + rel { continue; }
            let t = at - s;
            let tail = at >= e;
            // where it is in its pass (after the end: going on from the last pass)
            let off = if tail { (t - (len - pass)).floor() as usize } else { (t % pass).floor() as usize };
            let last = tail || t >= len - pass;
            let idx = if once { off } else { off % frames };
            if idx >= frames { continue; }
            // (fades: at a pass's start; at its end, unless the release follows; at a sound's end when it does not repeat)
            let mut f = if !tail && off < FADE { off as f32 / FADE as f32 } else { 1.0 };
            if !tail && !(last && rel > 0.0) && pass_n > off && pass_n - off < FADE { f = f.min((pass_n - off) as f32 / FADE as f32); }
            if once && frames - idx < FADE { f = f.min((frames - idx) as f32 / FADE as f32); }
            if !flat { f *= pl.env.at(t, pass, len); }
            if f <= 0.0 { continue; }
            let o = 2 * (k + j);
            out[o] += snd[2 * idx] as f32 * gl * f;
            out[o + 1] += snd[2 * idx + 1] as f32 * gr * f;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    // the player is one for the process: the tests take turns
    static ONE: Mutex<()> = Mutex::new(());

    fn tone(frames: usize, v: f32) -> Vec<f32> { vec![v; frames * 2] }

    fn run(blocks: usize, n: usize) -> Vec<Vec<f32>> {
        let n2 = 2 * n;
        let mut out = Vec::new();
        for _ in 0..blocks {
            let mut parts = vec![0f32; (FX_TRACKS + 1) * n2];
            process(&mut parts, n2);
            out.push(parts);
        }
        out
    }

    #[test]
    fn plays_parts_at_their_bars_then_ends() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        // 240 BPM: a bar is 1 s = 44100 frames; two sounds of one bar
        let bar = 44100usize;
        assert_eq!(set_sound(0, &tone(bar, 0.5), 2, 44100, bar, 0.0, 1.0, 0, 0, 0, [0.0; 4]), bar);
        assert_eq!(set_sound(1, &tone(bar, 0.25), 2, 44100, bar, 0.0, 1.0, 0, 0, 0, [0.0; 4]), bar);
        let plays = vec![
            Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: 0, env: Env::FLAT },
            Play { sound: 1, lane: 1, start: 1, bars: 1, repeats: 1, fx: -1, track: 0, gain: 1.0, pan: 0.0, mode: 0, env: Env::FLAT },
        ];
        queue(Sched { plays, total: 2, passes: 1, bpm: 240.0, tag: 7, gestures: vec![], region: None, at: 0.0 }, WHEN_NOW);
        assert_eq!(info()[3], 7.0);
        let n = 4410;
        let b = run(25, n);              // 2.5 s
        let n2 = 2 * n;
        let dry = |blk: &Vec<f32>, i: usize| blk[FX_TRACKS * n2 + 2 * i];
        let tr0 = |blk: &Vec<f32>, i: usize| blk[0 * n2 + 2 * i];
        assert!((dry(&b[2], 100) - 0.5 * 32767.0).abs() < 2.0, "the first sound, dry, in the first bar");
        assert_eq!(tr0(&b[2], 100), 0.0, "nothing on the borrowed track yet");
        assert!((tr0(&b[12], 100) - 0.25 * 32767.0).abs() < 2.0, "the second sound in bar 2, on its borrowed track");
        assert_eq!(dry(&b[12], 100), 0.0, "the first one is over");
        assert!(b[22].iter().all(|&v| v == 0.0), "after the scene: silence");
        assert_eq!(info()[0], 2.0, "ended by itself");
        stop();
    }

    #[test]
    fn repeats_passes_and_fades() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        let bar = 44100usize;
        set_sound(0, &tone(bar, 0.5), 2, 44100, 0, 0.0, 1.0, 0, 0, 0, [0.0; 4]);
        let plays = vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 2, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: 0, env: Env::FLAT }];
        queue(Sched { plays, total: 2, passes: 2, bpm: 240.0, tag: 1, gestures: vec![], region: None, at: 0.0 }, WHEN_NOW);
        let n = 441;
        let b = run(401, n);             // 4 s: two passes of 2 bars, then a block more
        let n2 = 2 * n;
        let dry = |blk: &Vec<f32>, i: usize| blk[FX_TRACKS * n2 + 2 * i];
        assert_eq!(dry(&b[0], 0), 0.0, "faded in");
        assert!(dry(&b[0], 200) > 16000.0);
        assert!(dry(&b[100], 0) < 1.0 && dry(&b[100], 200) > 16000.0, "the second pass of the part starts again faded");
        assert!(dry(&b[300], 200) > 16000.0, "the scene's second pass");
        assert!(b[400].iter().all(|&v| v == 0.0) && info()[0] == 2.0, "then the end");
        stop();
    }

    #[test]
    fn queued_scene_takes_over_at_the_bar_or_the_end() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        let bar = 44100usize;
        set_sound(0, &tone(bar, 0.5), 2, 44100, 0, 0.0, 1.0, 0, 0, 0, [0.0; 4]);
        set_sound(1, &tone(bar, 0.25), 2, 44100, 0, 0.0, 1.0, 0, 0, 0, [0.0; 4]);
        let a = Sched { plays: vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 4, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: 0, env: Env::FLAT }], total: 4, passes: 0, bpm: 240.0, tag: 1, gestures: vec![], region: None, at: 0.0 };
        let b = Sched { plays: vec![Play { sound: 1, lane: 0, start: 0, bars: 1, repeats: 4, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: 0, env: Env::FLAT }], total: 4, passes: 0, bpm: 240.0, tag: 2, gestures: vec![], region: None, at: 0.0 };
        queue(a.clone(), WHEN_NOW);
        let n = 4410;
        run(3, n);                       // 0.3 s in
        queue(b.clone(), WHEN_BAR);
        assert_eq!(info()[3], 1.0, "not yet");
        run(8, n);                       // 1.1 s: past the bar
        assert_eq!(info()[3], 2.0, "the next scene took over at bar 2");
        assert!(info()[1] < 0.2, "from its start");
        queue(a.clone(), WHEN_END);
        run(20, n);                      // 2 s more: not at the end of 4 bars yet
        assert_eq!(info()[3], 2.0);
        run(25, n);
        assert_eq!(info()[3], 1.0, "at the scene's end");
        queue(b, WHEN_NOW);
        assert_eq!(info()[3], 2.0, "at once");
        stop();
        assert_eq!(info()[0], 0.0);
    }

    #[test]
    fn the_next_scene_waits_for_the_last_pass() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        set_sound(0, &tone(44100, 0.5), 2, 44100, 0, 0.0, 1.0, 0, 0, 0, [0.0; 4]);
        let one = |tag, passes| Sched { plays: vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: 0, env: Env::FLAT }], total: 1, passes, bpm: 240.0, tag, gestures: vec![], region: None, at: 0.0 };
        queue(one(1, 3), WHEN_NOW);      // 3 passes of 1 s
        queue(one(2, 1), WHEN_END);
        let n = 4410;
        run(25, n);                      // 2.5 s: still the first
        assert_eq!(info()[3], 1.0);
        run(10, n);                      // 3.5 s: the next one
        assert_eq!(info()[3], 2.0);
        stop();
    }

    #[test]
    fn a_gesture_moves_the_pad_over_its_part() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        set_sound(0, &tone(44100, 0.5), 2, 44100, 0, 0.0, 1.0, 0, 0, 0, [0.0; 4]);
        // one bar (4 beats, 1 s), effect 0 on borrowed track 1 (fx track 4); finger down at beat 1 at (0.2, 0.8), up at beat 3
        let plays = vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: 0, track: 1, gain: 1.0, pan: 0.0, mode: 0, env: Env::FLAT }];
        let gestures = vec![vec![(1.0, 0.2, 0.8, true), (3.0, 0.2, 0.8, false)]];
        queue(Sched { plays, total: 2, passes: 1, bpm: 240.0, tag: 3, gestures, region: None, at: 0.0 }, WHEN_NOW);
        let n = 441;
        run(10, n);                       // beat 0.4
        assert!(!crate::fx::down_on(4), "not yet");
        run(20, n);                       // beat 1.2
        assert!(crate::fx::down_on(4) && (crate::fx::x_on(4) - 0.2).abs() < 1e-6, "the finger down where it was");
        run(50, n);                       // beat 3.2
        assert!(!crate::fx::down_on(4), "lifted");
        run(30, n);                       // bar 2: the part is over
        assert!(!crate::fx::down_on(4));
        stop();
    }

    #[test]
    fn a_sound_is_fitted_to_its_pass() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        // 1.8 s of sound for a 2 s pass: stretched to 2 s; 1 s for 3 s: too far, kept as it is
        assert_eq!(set_sound(3, &tone(79380, 0.1), 2, 44100, 88200, 0.0, 1.0, 0, 0, 0, [0.0; 4]), 88200);
        assert_eq!(set_sound(4, &tone(44100, 0.1), 2, 44100, 132300, 0.0, 1.0, 0, 0, 0, [0.0; 4]), 44100);
        assert_eq!(set_sound(5, &vec![0.1f32; 22050], 1, 22050, 0, 0.0, 1.0, 0, 0, 0, [0.0; 4]), 44100, "a mono second at 22 kHz: made stereo at 44.1 kHz");
        clear_sounds();
    }

    #[test]
    fn the_bar_moves_with_the_blocks_of_the_real_engine() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        set_sound(0, &tone(100, 0.5), 2, 44100, 88200, 0.0, 1.0, MODE_LOOP, 0, 0, [0.0; 4]);
        let plays = vec![Play { sound: 0, lane: 1, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: 0, env: Env::FLAT }];
        queue(Sched { plays, total: 9, passes: 0, bpm: 120.0, tag: 0, gestures: vec![vec![]], region: None, at: 0.0 }, WHEN_NOW);
        run(300, 192);                                   // 300 blocks of 192 frames: 1.3 s
        let i = info();
        assert_eq!(i[0], 1.0);
        assert!(i[1] > 0.5 && i[1] < 0.8, "bar {} after 1.3 s at 120 BPM", i[1]);
        stop();
    }

    fn ramp(frames: usize) -> Vec<f32> { (0..frames).flat_map(|f| { let v = f as f32 / frames as f32 * 0.8; [v, v] }).collect() }
    fn load(mode: u8, speed: f32, semis: f32, seed: u32) -> Vec<i16> {
        set_sound(9, &ramp(44100), 2, 44100, 44100, semis, speed, mode, 8, seed, [0.0; 4]);
        let g = lock();
        g.sounds[9].as_ref().unwrap().to_vec()
    }

    #[test]
    fn a_part_is_shaped_by_its_speed_pitch_and_mode() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        let a = load(MODE_LOOP, 1.0, 0.0, 0);
        assert_eq!(a.len() / 2, 44100, "as it is: the pass's length");
        let r = load(MODE_REVERSE, 1.0, 0.0, 0);
        assert!(r[0] > r[r.len() - 2] && a[0] < a[a.len() - 2], "reversed: from its end to its start");
        let fast = load(MODE_LOOP, 2.0, 0.0, 0);
        assert!((fast.len() as i64 / 2 - 22050).abs() < 400, "twice as fast: half as long (it repeats over the pass), {}", fast.len() / 2);
        let once = load(MODE_ONCE, 1.0, 0.0, 0);
        assert_eq!(once.len() / 2, 44100, "once: its own length");
        let up = load(MODE_LOOP, 1.0, 7.0, 0);
        assert!((up.len() as i64 / 2 - 44100).abs() < 400, "a fifth up: the same length");
        let r1 = load(MODE_RANDOM, 1.0, 0.0, 5);
        let r2 = load(MODE_RANDOM, 1.0, 0.0, 5);
        let r3 = load(MODE_RANDOM, 1.0, 0.0, 6);
        assert_eq!(r1.len(), a.len());
        assert!(r1 == r2 && r1 != r3 && r1 != a, "random: another order, the same for a seed, another for another seed");
        let g1 = load(MODE_GLITCH, 1.0, 0.0, 3);
        assert!(g1.len() == a.len() && g1 != a, "glitch: the same length, not the same sound");
    }

    #[test]
    fn a_short_sound_repeats_over_its_pass_unless_once() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        set_sound(0, &tone(1000, 0.5), 2, 44100, 0, 0.0, 1.0, MODE_LOOP, 0, 0, [0.0; 4]);
        set_sound(1, &tone(1000, 0.5), 2, 44100, 0, 0.0, 1.0, MODE_ONCE, 0, 0, [0.0; 4]);
        let plays = vec![
            Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: MODE_LOOP, env: Env::FLAT },
            Play { sound: 1, lane: 1, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: MODE_ONCE, env: Env::FLAT },
        ];
        queue(Sched { plays, total: 1, passes: 1, bpm: 240.0, tag: 0, gestures: vec![vec![], vec![]], region: None, at: 0.0 }, WHEN_NOW);
        let b = run(1, 5000);
        let dry = &b[0][4 * 10000..5 * 10000];                       // the dry part: both rows
        assert!(dry[2 * 500] > 1.9 * dry[2 * 3000] && dry[2 * 3000] > 1000.0, "at 500 both sound, at 3000 only the loop (once has ended)");
    }

    #[test]
    fn a_region_plays_again_and_again() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        set_sound(0, &tone(100, 0.5), 2, 44100, 0, 0.0, 1.0, MODE_LOOP, 0, 0, [0.0; 4]);
        let plays = vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: MODE_LOOP, env: Env::FLAT }];
        queue(Sched { plays, total: 8, passes: 1, bpm: 240.0, tag: 0, gestures: vec![vec![]], region: Some((3, 5)), at: 0.0 }, WHEN_NOW);
        run(1, 192);
        assert!((info()[1] - 3.0).abs() < 0.01, "it starts at the region, bar {}", info()[1]);
        run(200, 192);                                                 // 0.87 s: 3.5 bars at 240 BPM
        let i = info();
        assert!(i[0] == 1.0 && i[1] >= 3.0 && i[1] < 5.0, "still inside the region, bar {}", i[1]);
        run(400, 192);                                                 // far past the region's end: no end of scene
        assert!(info()[0] == 1.0 && info()[1] >= 3.0 && info()[1] < 5.0, "never beyond it, never ended");
        stop();
    }

    fn sine(hz: f32, frames: usize) -> Vec<f32> { (0..frames).flat_map(|f| { let v = 0.5 * (2.0 * std::f32::consts::PI * hz * f as f32 / 44100.0).sin(); [v, v] }).collect() }
    fn peak(x: &[i16]) -> i16 { x.iter().map(|v| v.saturating_abs()).max().unwrap_or(0) }

    #[test]
    fn the_equaliser_cuts_and_lifts_its_bands() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        let get = |hz: f32, eq: [f32; 4]| { set_sound(9, &sine(hz, 44100), 2, 44100, 0, 0.0, 1.0, MODE_ONCE, 0, 0, eq); let g = lock(); peak(&g.sounds[9].as_ref().unwrap()[20000..]) };
        let flat = get(60.0, [0.0, 0.0, 1000.0, 0.0]);
        assert!(get(60.0, [-18.0, 0.0, 1000.0, 0.0]) < flat / 5, "the bass cut");
        assert!((get(8000.0, [-18.0, 0.0, 1000.0, 0.0]) as f32 / get(8000.0, [0.0, 0.0, 1000.0, 0.0]) as f32 - 1.0).abs() < 0.1, "the treble untouched by it");
        let m = get(1000.0, [0.0, 0.0, 1000.0, 0.0]);
        assert!(get(1000.0, [0.0, 6.0, 1000.0, 0.0]) as f32 > 1.8 * m as f32, "the middle lifted 6 dB at its frequency");
        assert!((get(8000.0, [0.0, 0.0, 1000.0, -12.0]) as f32) < 0.35 * get(8000.0, [0.0, 0.0, 1000.0, 0.0]) as f32, "the treble cut");
    }

    #[test]
    fn the_envelope_rises_holds_and_releases_after_the_part() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        set_sound(0, &tone(100, 0.5), 2, 44100, 0, 0.0, 1.0, MODE_LOOP, 0, 0, [0.0; 4]);
        // 1 bar at 240 BPM = 44100 frames; attack 0.1 s, sustain 0.5 after a 0.1 s decay, release 0.5 s
        let env = Env { a: 4410.0, d: 4410.0, s: 0.5, r: 22050.0, retrig: false };
        let plays = vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: MODE_LOOP, env }];
        queue(Sched { plays, total: 3, passes: 1, bpm: 240.0, tag: 0, gestures: vec![vec![]], region: None, at: 0.0 }, WHEN_NOW);
        let b: Vec<f32> = run(100, 1000).iter().flat_map(|p| p[4 * 2000..5 * 2000].to_vec()).collect();
        let v = |f: usize| b[2 * f];
        let full = 0.5 * 32767.0;
        assert!((v(2205) / full - 0.5).abs() < 0.05, "half way up the attack");
        assert!((v(20000) / full - 0.5).abs() < 0.02, "then the sustain");
        assert!(v(44100 + 5000) > 0.2 * full && v(44100 + 5000) < 0.5 * full, "after the part's end: the release, still sounding");
        assert!(v(44100 + 23000).abs() < 1.0, "then silence");
        stop();
    }

    #[test]
    fn a_scene_queued_again_starts_where_it_was() {
        let _one = ONE.lock().unwrap_or_else(|p| p.into_inner());
        stop();
        set_sound(0, &tone(100, 0.5), 2, 44100, 0, 0.0, 1.0, MODE_LOOP, 0, 0, [0.0; 4]);
        let plays = vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0, mode: MODE_LOOP, env: Env::FLAT }];
        queue(Sched { plays: plays.clone(), total: 8, passes: 0, bpm: 240.0, tag: 0, gestures: vec![vec![]], region: None, at: 5.5 }, WHEN_NOW);
        run(1, 64);
        assert!((info()[1] - 5.5).abs() < 0.01, "from bar 5.5, {}", info()[1]);
        queue(Sched { plays, total: 8, passes: 0, bpm: 240.0, tag: 0, gestures: vec![vec![]], region: None, at: 99.0 }, WHEN_NOW);
        run(1, 64);
        assert!(info()[1] < 8.0, "never past the scene's end");
        stop();
    }
}
