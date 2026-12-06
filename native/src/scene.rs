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
}

impl Sched {
    fn fpb(&self) -> f64 { 4.0 * 60.0 / self.bpm.clamp(30.0, 300.0) * SR }
}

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
pub fn set_sound(i: usize, data: &[f32], channels: usize, rate: u32, target: usize) -> usize {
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
    let frames = pcm.len() / 2;
    let pcm = if target > 64 && frames > 64 {
        let factor = target as f64 / frames as f64;
        if (factor - 1.0).abs() > 0.002 && (crate::loops::FACTOR_MIN..=crate::loops::FACTOR_MAX).contains(&factor) {
            crate::loops::stretch_pcm(&pcm, factor, 0.0).unwrap_or(pcm)
        } else { pcm }
    } else { pcm };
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
            g.pos = 0.0;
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

/// [calls, short, busy, sounds loaded]
pub fn debug() -> [f32; 4] {
    let sounds = lock().sounds.iter().filter(|s| s.is_some()).count();
    [CALLS.load(Relaxed) as f32, SHORT.load(Relaxed) as f32, BUSY.load(Relaxed) as f32, sounds as f32]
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
    let mut k = 0usize;
    while k < n && g.playing {
        let Some(cur) = g.cur.as_ref() else { break };
        let fpb = cur.fpb();
        let total = (cur.total.max(1) as f64) * fpb;
        // up to the scene's end, or to the next bar when a scene waits for it
        let boundary = match g.next.as_ref().map(|x| x.1) {
            Some(WHEN_BAR) => (((g.pos / fpb) + 1e-9).floor() + 1.0).mul_add(fpb, 0.0).min(total),
            _ => total,
        };
        let room = ((boundary - g.pos).ceil().max(0.0) as usize).min(n - k);
        if room > 0 {
            render(&mut g, parts, n2, k, room);
            g.pos += room as f64;
            k += room;
        }
        if g.pos + 0.5 < boundary { continue; }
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
        let e = s + pass * pl.repeats.max(1) as f64;
        if p0 + m as f64 <= s || p0 >= e { continue; }
        let part = if pl.track >= 0 { pl.track as usize } else { FX_TRACKS };
        let out = &mut parts[part * n2..(part + 1) * n2];
        let (gl, gr) = (pl.gain * (1.0 - pl.pan).min(1.0), pl.gain * (1.0 + pl.pan).min(1.0));
        let pass_n = pass.round() as usize;
        for j in 0..m {
            let at = p0 + j as f64;
            if at < s || at >= e { continue; }
            let off = ((at - s) % pass).floor() as usize;
            if off >= frames || off >= pass_n { continue; }
            // (fades at the pass's start and end, and at the sound's end when it is shorter)
            let end = frames.min(pass_n);
            let f = if off < FADE { off as f32 / FADE as f32 } else if end - off < FADE { (end - off) as f32 / FADE as f32 } else { 1.0 };
            let o = 2 * (k + j);
            out[o] += snd[2 * off] as f32 * gl * f;
            out[o + 1] += snd[2 * off + 1] as f32 * gr * f;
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
        assert_eq!(set_sound(0, &tone(bar, 0.5), 2, 44100, bar), bar);
        assert_eq!(set_sound(1, &tone(bar, 0.25), 2, 44100, bar), bar);
        let plays = vec![
            Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0 },
            Play { sound: 1, lane: 1, start: 1, bars: 1, repeats: 1, fx: -1, track: 0, gain: 1.0, pan: 0.0 },
        ];
        queue(Sched { plays, total: 2, passes: 1, bpm: 240.0, tag: 7, gestures: vec![] }, WHEN_NOW);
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
        set_sound(0, &tone(bar, 0.5), 2, 44100, 0);
        let plays = vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 2, fx: -1, track: -1, gain: 1.0, pan: 0.0 }];
        queue(Sched { plays, total: 2, passes: 2, bpm: 240.0, tag: 1, gestures: vec![] }, WHEN_NOW);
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
        set_sound(0, &tone(bar, 0.5), 2, 44100, 0);
        set_sound(1, &tone(bar, 0.25), 2, 44100, 0);
        let a = Sched { plays: vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 4, fx: -1, track: -1, gain: 1.0, pan: 0.0 }], total: 4, passes: 0, bpm: 240.0, tag: 1, gestures: vec![] };
        let b = Sched { plays: vec![Play { sound: 1, lane: 0, start: 0, bars: 1, repeats: 4, fx: -1, track: -1, gain: 1.0, pan: 0.0 }], total: 4, passes: 0, bpm: 240.0, tag: 2, gestures: vec![] };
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
        set_sound(0, &tone(44100, 0.5), 2, 44100, 0);
        let one = |tag, passes| Sched { plays: vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: -1, track: -1, gain: 1.0, pan: 0.0 }], total: 1, passes, bpm: 240.0, tag, gestures: vec![] };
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
        set_sound(0, &tone(44100, 0.5), 2, 44100, 0);
        // one bar (4 beats, 1 s), effect 0 on borrowed track 1 (fx track 4); finger down at beat 1 at (0.2, 0.8), up at beat 3
        let plays = vec![Play { sound: 0, lane: 0, start: 0, bars: 1, repeats: 1, fx: 0, track: 1, gain: 1.0, pan: 0.0 }];
        let gestures = vec![vec![(1.0, 0.2, 0.8, true), (3.0, 0.2, 0.8, false)]];
        queue(Sched { plays, total: 2, passes: 1, bpm: 240.0, tag: 3, gestures }, WHEN_NOW);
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
        assert_eq!(set_sound(3, &tone(79380, 0.1), 2, 44100, 88200), 88200);
        assert_eq!(set_sound(4, &tone(44100, 0.1), 2, 44100, 132300), 44100);
        assert_eq!(set_sound(5, &vec![0.1f32; 22050], 1, 22050, 0), 44100, "a mono second at 22 kHz: made stereo at 44.1 kHz");
        clear_sounds();
    }
}
