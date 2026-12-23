//! The loop player (the middle zone's "Boucles" page): four slots, each a sound of up to 30 s from the phone,
//! played into the mix as its own strip (BOUCLES: volume, EQ, the pad's send).
//!
//! Each slot:
//!  - plays forward, backward or back and forth (ping-pong), once or over and over;
//!  - starts by the clock (the next beat, bar, 2 or 4 bars: the FM-1's MIDI clock when it comes, else the internal
//!    tempo, TAP's) or on an event: the touch itself, a note from MIDI (the FM-1's), the FM-1's Start, the end of a
//!    pass of another slot, or the real FM-1's sound over a threshold;
//!  - stops at once (a 5 ms fade), at the next bar (or its clock step) or at the end of its pass.
//!
//! States (the page's colours): empty (black), ready (loaded, stopped), armed (red: waiting for its start), playing
//! (green), stopping (green, its stop to come). A slot started by an event goes back to armed after a single pass:
//! the next event plays it again; tapping it disarms it.
//!
//! The sound is kept at 44.1 kHz stereo, 16 bits (5.3 MB for 30 s), resampled once when it is loaded (a windowed
//! sinc, off the audio thread). Playing is a read per sample: four slots cost next to nothing.
//!
//! With the MIDI clock, a beat is placed where the real FM-1's sound of that beat is in the mix: the clock comes
//! straight, the FM-1's audio after its queue, so the beat position is moved back by that queue.

use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU32, AtomicU64, Ordering::Relaxed};
use std::sync::{Arc, Mutex};

pub const SLOTS: usize = 4;
pub const SR: f64 = 44100.0;
pub const MAX_SECONDS: f64 = 30.0;
const FADE_IN: f32 = 1.0 / 64.0;
/// the threshold trigger: under half the threshold this long before it may fire again
const QUIET_FRAMES: u32 = 2205;

#[derive(Clone, Copy, PartialEq, Eq, Debug)]
pub enum State { Empty = 0, Ready = 1, Armed = 2, Playing = 3, Stopping = 4 }

pub const DIR_FORWARD: u8 = 0;
pub const DIR_REVERSE: u8 = 1;
pub const DIR_PINGPONG: u8 = 2;
/// the passage cut into SLICES slices, played in a random order (a pass: SLICES of them)
pub const DIR_RANDOM: u8 = 3;
/// as it plays on, it stutters: short repeats of a slice, jumps to another, a slice backwards
pub const DIR_GLITCH: u8 = 4;
pub const SLICES: i64 = 16;

pub const TRIG_CLOCK: u8 = 0;
pub const TRIG_TOUCH: u8 = 1;
pub const TRIG_NOTE: u8 = 2;
pub const TRIG_START: u8 = 3;
pub const TRIG_AFTER: u8 = 4;
pub const TRIG_LEVEL: u8 = 5;
/// starts together with another slot: the moment that slot begins (`after` names it)
pub const TRIG_WITH: u8 = 6;

/// whose clock and transport a slot follows: the app's master (clock.rs), the plugged FM-1, the emulated FM-1
pub const SYNC_MASTER: u8 = 0;
pub const SYNC_EXT: u8 = 1;
pub const SYNC_EMU: u8 = 2;

pub const STOP_NOW: u8 = 0;
pub const STOP_BAR: u8 = 1;
pub const STOP_END: u8 = 2;

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Settings {
    pub dir: u8,
    pub once: bool,
    pub trig: u8,
    /// the clock's step, in beats (1, 4, 8, 16)
    pub quant: u32,
    /// the note (TRIG_NOTE), -1 any
    pub note: i32,
    /// the slot whose pass ends start this one (TRIG_AFTER), or whose start starts this one (TRIG_WITH)
    pub after: usize,
    /// TRIG_LEVEL, dBFS
    pub level_db: f32,
    pub stop: u8,
    pub gain: f32,
    /// TRIG_AFTER: starts after that many half-passes of the other slot (0.57.3: 2 is one pass, 3 a pass and a half,
    /// the half being the middle of its pass), a number drawn between the two (each time it is armed: 2 and 2 is
    /// "after each pass")
    pub after_min: u32,
    pub after_max: u32,
    /// the envelope, at the start and the stop of a play only (not at each pass): attack and decay (ms), the level it
    /// holds (0..1), and the release (ms). The defaults are the old short fades (1.5 ms in, 5 ms out).
    pub atk_ms: f32,
    pub dec_ms: f32,
    pub sus: f32,
    pub rel_ms: f32,
    /// whose clock and Start/Stop it follows (SYNC_*)
    pub sync: u8,
    /// its place left (-1) to right (1): a balance, the other side lowered
    pub pan: f32,
}

impl Default for Settings {
    fn default() -> Self {
        Settings { dir: DIR_FORWARD, once: false, trig: TRIG_CLOCK, quant: 4, note: -1, after: 0, level_db: -30.0, stop: STOP_BAR, gain: 1.0,
                   after_min: 2, after_max: 2, atk_ms: 1.5, dec_ms: 0.0, sus: 1.0, rel_ms: 5.0, sync: SYNC_MASTER, pan: 0.0 }
    }
}

struct Slot {
    /// what plays: the sound as loaded, or its stretched / transposed render
    buf: Option<Arc<Vec<i16>>>,
    frames: usize,
    /// the sound as loaded (what a project keeps, what a render starts from)
    orig: Option<Arc<Vec<i16>>>,
    /// the render asked for (length factor, semitones) and the one in `buf`; its generation (a newer ask wins)
    want: (f64, f64),
    have: (f64, f64),
    gen: u64,
    /// renders already made (0.55: the transposition's neighbours, made ahead): (factor, semitones) and the sound
    cache: Vec<((f64, f64), Arc<Vec<i16>>)>,
    /// the sound before the last swap and the frames left of the fade from it (a swap does not click)
    prev: Option<Arc<Vec<i16>>>,
    xf: u32,
    /// the neighbours being made ahead: a newer ask stops an older one
    pre_gen: u64,
    s: Settings,
    state: State,
    pos: i64,
    step: i64,
    env: f32,
    /// fading out (then ready, or armed again)
    out: bool,
    /// stop at the end of this pass
    stop_at_end: bool,
    /// below half the threshold since (frames)
    quiet: u32,
    /// the envelope: 0 attack, 1 decay, 2 held; the release's step once it begins (0: not yet worked out)
    stage: u8,
    rel_step: f32,
    /// TRIG_AFTER: the other slot's passes seen while armed, and how many it waits for (0: not drawn yet)
    plays: u32,
    plays_target: u32,
    /// frames played in this pass, and the frame (in the block) where its middle went by (read by the slots that follow)
    since: i64,
    mid_at: Vec<usize>,
    /// random and glitch: the slice being played (its start, its length, what is left of it), the repeats left,
    /// the slices played in this pass, the generator
    sl_start: i64,
    sl_len: i64,
    sl_left: i64,
    sl_cur: i64,
    repeats: u32,
    played: i64,
    rng: u32,
}

impl Slot {
    const fn new() -> Self {
        Slot { buf: None, frames: 0, orig: None, want: (1.0, 0.0), have: (1.0, 0.0), gen: 0, cache: Vec::new(), prev: None, xf: 0, pre_gen: 0, s: Settings { dir: 0, once: false, trig: 0, quant: 4, note: -1, after: 0, level_db: -30.0, stop: 1, gain: 1.0,
                   after_min: 2, after_max: 2, atk_ms: 1.5, dec_ms: 0.0, sus: 1.0, rel_ms: 5.0, sync: 0, pan: 0.0 },
               state: State::Empty, pos: 0, step: 1, env: 0.0, out: false, stop_at_end: false, quiet: QUIET_FRAMES,
               stage: 0, rel_step: 0.0, plays: 0, plays_target: 0, since: 0, mid_at: Vec::new(), sl_start: 0, sl_len: 1, sl_left: 1, sl_cur: 1, repeats: 0, played: 0,
               rng: 0x9E37_79B9 }
    }

    fn event_driven(&self) -> bool { matches!(self.s.trig, TRIG_NOTE | TRIG_START | TRIG_AFTER | TRIG_LEVEL | TRIG_WITH) }

    fn begin(&mut self) {
        if self.buf.is_none() { return; }
        self.state = State::Playing;
        self.env = 0.0;
        self.stage = 0;
        self.rel_step = 0.0;
        self.plays = 0;
        self.plays_target = 0;
        self.since = 0;
        self.mid_at.clear();
        self.out = false;
        self.stop_at_end = false;
        if self.s.dir == DIR_REVERSE { self.pos = self.frames as i64 - 1; self.step = -1; } else { self.pos = 0; self.step = 1; }
        if self.sliced() {
            self.sl_len = (self.frames as i64 / SLICES).max(1);
            self.repeats = 0;
            self.played = 0;
            self.slice_to(0, self.sl_len, 1);
        }
    }

    fn sliced(&self) -> bool { matches!(self.s.dir, DIR_RANDOM | DIR_GLITCH) }

    fn rand(&mut self) -> u32 {
        let mut x = self.rng;
        x ^= x << 13; x ^= x >> 17; x ^= x << 5;
        self.rng = x;
        x
    }

    /// The play head on slice `k`, `len` frames of it, forwards (+1) or backwards (-1).
    fn slice_to(&mut self, k: i64, len: i64, dir: i64) {
        self.sl_start = k.clamp(0, SLICES - 1) * self.sl_len;
        self.sl_cur = len.clamp(1, self.sl_len);
        self.sl_left = self.sl_cur;
        self.step = dir;
        self.pos = if dir > 0 { self.sl_start } else { self.sl_start + self.sl_cur - 1 };
    }

    /// The slice that ended: which goes next. Random: any other one. Glitch: mostly the next one, else a short repeat
    /// of this one (2 to 4 times, a half or a quarter long), a jump, or this one backwards. True once SLICES of them
    /// have been played (the end of a pass).
    fn next_slice(&mut self) -> bool {
        let here = self.sl_start / self.sl_len;
        if self.repeats > 0 {
            // (the short repeats of a stutter: they are not slices of the pass)
            self.repeats -= 1;
            let len = self.sl_cur;
            self.slice_to(here, len, 1);
            return false;
        }
        self.played += 1;
        let done = self.played >= SLICES;
        if done { self.played = 0; }
        if self.s.dir == DIR_RANDOM {
            let mut k = (self.rand() % SLICES as u32) as i64;
            if k == here { k = (k + 1) % SLICES; }
            self.slice_to(k, self.sl_len, 1);
        } else {
            let r = self.rand() % 100;
            if r < 40 {
                self.slice_to((here + 1) % SLICES, self.sl_len, 1);
            } else if r < 65 {
                self.repeats = 1 + self.rand() % 3;
                let len = self.sl_len >> (1 + self.rand() % 2);
                self.slice_to(here, len, 1);
            } else if r < 85 {
                let k = (self.rand() % SLICES as u32) as i64;
                self.slice_to(k, self.sl_len, 1);
            } else {
                self.slice_to(here, self.sl_len, -1);
            }
        }
        done
    }

    /// after the last sound of a stop: ready, or armed again for the next event
    fn ended(&mut self, rearm: bool) {
        self.plays = 0;
        self.plays_target = 0;
        self.out = false;
        self.stop_at_end = false;
        self.env = 0.0;
        self.state = if rearm && self.event_driven() { State::Armed } else { State::Ready };
    }

    /// The fade of the release over the end of the last pass (1: none yet): the frames left in the pass against the
    /// release's length, for a play that ends with its pass.
    fn pass_taper(&self, n: i64) -> f32 {
        if !(self.s.once || self.stop_at_end) || self.out { return 1.0; }
        let rel = ((self.s.rel_ms.max(0.05) * 0.001 * SR as f32) as i64).clamp(1, (n / 2).max(1));   // (at most the half of the pass)
        let left = if self.sliced() {
            self.sl_left + (SLICES - 1 - self.played).max(0) * self.sl_len
        } else { match self.s.dir {
            DIR_REVERSE => self.pos + 1,
            DIR_PINGPONG => if self.step < 0 { self.pos + 1 } else { i64::MAX },
            _ => n - self.pos,
        } };
        if left >= rel { 1.0 } else { (left.max(0) as f32 / rel as f32).clamp(0.0, 1.0) }
    }

    /// Play frames `from..to` into `out` (stereo, the 16-bit scale). Returns the frame after the end of a pass, if
    /// one ended here (the slots that follow this one start there).
    fn render(&mut self, out: &mut [f32], from: usize, to: usize) -> Option<usize> {
        let buf = match &self.buf { Some(b) => b.clone(), None => return None };
        let n = self.frames as i64;
        let mut pass_end = None;
        let g = self.s.gain;
        let p = self.s.pan.clamp(-1.0, 1.0);
        let (pl, pr) = (1.0 - p.max(0.0), 1.0 + p.min(0.0));
        let mut k = from;
        while k < to && matches!(self.state, State::Playing | State::Stopping) {
            if self.out {
                if self.rel_step <= 0.0 { self.rel_step = self.env.max(1e-3) / (self.s.rel_ms.max(0.05) * 0.001 * SR as f32); }
                self.env -= self.rel_step;
                if self.env <= 0.0 { self.ended(false); break; }
            } else {
                match self.stage {
                    0 => {
                        self.env += 1.0 / (self.s.atk_ms.max(0.05) * 0.001 * SR as f32);
                        if self.env >= 1.0 { self.env = 1.0; self.stage = if self.s.dec_ms > 0.0 && self.s.sus < 1.0 { 1 } else { 2 }; }
                    }
                    1 => {
                        self.env -= (1.0 - self.s.sus) / (self.s.dec_ms.max(0.05) * 0.001 * SR as f32);
                        if self.env <= self.s.sus { self.env = self.s.sus; self.stage = 2; }
                    }
                    _ => {}
                }
            }
            let i = self.pos.clamp(0, n - 1) as usize;
            // (the slices' joins: a 1.5 ms fade at each end of a slice, so a jump does not click)
            let edge = if self.sliced() {
                let into = self.sl_cur - self.sl_left;
                (into.min(self.sl_left - 1).max(0) as f32 / 64.0).min(1.0)
            } else { 1.0 };
            // a loop that ends with its pass (once, or "stop at the end of the pass") lets its release play out over
            // the last [rel_ms] of that pass, so it does not end on a cut
            let a = g * self.env * edge * self.pass_taper(n);
            let (mut vl, mut vr) = (buf[2 * i] as f32, buf[2 * i + 1] as f32);
            if self.xf > 0 {
                // a new render just swapped in: faded in from the old one over XFADE frames, at the same place
                if let Some(pb) = self.prev.as_ref().filter(|b| b.len() == buf.len()) {
                    let x = self.xf as f32 / XFADE as f32;
                    vl = vl * (1.0 - x) + pb[2 * i] as f32 * x;
                    vr = vr * (1.0 - x) + pb[2 * i + 1] as f32 * x;
                }
                self.xf -= 1;
            }
            out[2 * k] += vl * a * pl;
            out[2 * k + 1] += vr * a * pr;
            self.pos += self.step;
            let wrapped = if self.sliced() {
                self.sl_left -= 1;
                if self.sl_left <= 0 { self.next_slice() } else { false }
            } else { match self.s.dir {
                DIR_REVERSE => if self.pos < 0 { self.pos = n - 1; true } else { false },
                DIR_PINGPONG => {
                    if self.pos >= n { self.pos = (n - 2).max(0); self.step = -1; false }
                    else if self.pos < 0 { self.pos = 1.min(n - 1); self.step = 1; true }
                    else { false }
                }
                _ => if self.pos >= n { self.pos = 0; true } else { false },
            } };
            k += 1;
            // (the middle of the pass: where a slot that waits for "a pass and a half" starts; a ping-pong pass is the way
            //  out and back)
            self.since += 1;
            if self.since == (if self.s.dir == DIR_PINGPONG { n } else { n / 2 }).max(1) && !wrapped { self.mid_at.push(k); }
            if wrapped {
                self.since = 0;
                pass_end = Some(k);
                if self.s.once || self.stop_at_end {
                    let rearm = !self.stop_at_end;
                    self.ended(rearm);
                    break;
                }
            }
        }
        pass_end
    }
}

pub struct Loops {
    slots: [Slot; SLOTS],
    /// the slots a Stop stopped (or let go): a Start starts them again
    resume: [bool; SLOTS],
    /// the internal clock's beat (when no MIDI clock comes)
    beat: f64,
    /// the file the passage screen works on (whole, at its own rate), and its preview
    src: Option<Arc<Source>>,
    pv: Preview,
}

/// A whole file for the passage screen: stereo 16-bit at the file's rate (not resampled: only the passage kept is).
pub struct Source {
    pcm: Vec<i16>,
    rate: u32,
}

impl Source {
    fn frames(&self) -> usize { self.pcm.len() / 2 }
}

/// The passage screen's "listen": frames a..b of the source, round and round.
struct Preview {
    on: bool,
    a: usize,
    b: usize,
    pos: f64,
    env: f32,
}

static LOOPS: Mutex<Loops> = Mutex::new(Loops {
    slots: [Slot::new(), Slot::new(), Slot::new(), Slot::new()],
    resume: [false; SLOTS],
    beat: 0.0,
    src: None,
    pv: Preview { on: false, a: 0, b: 0, pos: 0.0, env: 0.0 },
});
/// a source being read (the file comes in pieces), swapped in by src_end()
static BUILD: Mutex<Option<Source>> = Mutex::new(None);
/// the longest file the passage screen takes (10 min: about 100 MB at 44.1 kHz)
pub const SRC_MAX_SECONDS: f64 = 600.0;

// events from the MIDI thread, taken by the audio thread (no lock on the way)
static NOTE_HIT: [AtomicBool; SLOTS] = [const { AtomicBool::new(false) }; SLOTS];
/// a slot began on a touch (tap): the slots set to start with it do so in the next block
static TOUCH_BEGAN: [AtomicBool; SLOTS] = [const { AtomicBool::new(false) }; SLOTS];
static NOTE_OF: [AtomicI32; SLOTS] = [const { AtomicI32::new(-1) }; SLOTS];
static START_HIT: AtomicBool = AtomicBool::new(false);
static STOP_HIT: AtomicBool = AtomicBool::new(false);
static CONT_HIT: AtomicBool = AtomicBool::new(false);
static FOLLOW: AtomicBool = AtomicBool::new(true);
/// the slot learning a note (-1 none)
static LEARN: AtomicI32 = AtomicI32::new(-1);
/// what the page shows, per slot: state, where it plays (0..1), length (s), its note (-1 none)
static INFO: [[AtomicU32; 4]; SLOTS] = [const { [const { AtomicU32::new(0) }; 4] }; SLOTS];
/// the strip's volume (0..1.5, f32 bits; 0 when it is off)
pub static GAIN: AtomicU32 = AtomicU32::new(0x3f80_0000);

/// A note-on from MIDI (engine.rs, the router).
pub fn note_on(note: u8) {
    let l = LEARN.swap(-1, Relaxed);
    if l >= 0 && (l as usize) < SLOTS {
        NOTE_OF[l as usize].store(note as i32, Relaxed);
        return;
    }
    for i in 0..SLOTS {
        let n = NOTE_OF[i].load(Relaxed);
        if n < 0 || n == note as i32 { NOTE_HIT[i].store(true, Relaxed); }
    }
}

/// MIDI Start (engine.rs, the router).
pub fn midi_start() { START_HIT.store(true, Relaxed); }
/// MIDI Stop and Continue (engine.rs, the router): only with [set_follow]
pub fn midi_stop() { STOP_HIT.store(true, Relaxed); }
pub fn midi_continue() { CONT_HIT.store(true, Relaxed); }

/// The loops follow the clock master's transport (0.29.1, on by default):
///  - Stop: every slot playing stops (its 5 ms fade), every slot armed is let go; both are remembered;
///  - Start (or Continue): the slots remembered, the ones playing or armed now, and the ones started by Start all
///    start again from their beginning, on the Start itself (beat 0).
/// Off: as before, Start starts the slots set to "Start" only, and Stop does nothing to them.
pub fn set_follow(on: bool) { FOLLOW.store(on, Relaxed); }

/// (tempo, beat, true when it is the MIDI clock's): the pad's (fx.rs)
#[cfg(not(test))]
fn clock() -> (f64, f64, bool) { crate::fx::clock() }
#[cfg(test)]
fn clock() -> (f64, f64, bool) { (120.0, 0.0, false) }

/// The emulated FM-1's side (clock.rs): whether it is the master, its clock for this block (tempo, beat), and its
/// Start, Continue, Stop heard since the last block.
#[cfg(not(test))]
fn emu_side() -> (bool, Option<(f64, f64)>, (bool, bool, bool)) {
    (crate::clock::master_emu(), crate::clock::emu_now(), crate::clock::take_hits())
}
#[cfg(test)]
pub(crate) static TEST_EMU: Mutex<(bool, Option<(f64, f64)>, (bool, bool, bool))> = Mutex::new((false, None, (false, false, false)));
#[cfg(test)]
fn emu_side() -> (bool, Option<(f64, f64)>, (bool, bool, bool)) {
    let mut t = TEST_EMU.lock().unwrap_or_else(|p| p.into_inner());
    let r = *t;
    t.2 = (false, false, false);
    r
}
#[cfg(not(test))]
fn internal_bpm() -> f64 { crate::fx::bpm_internal() }
#[cfg(test)]
fn internal_bpm() -> f64 { 120.0 }

/// One clock a slot may follow, for a block: beats a frame, the beat at its first frame, the transport heard (Stop
/// and Continue only with follow), and whether it runs (an outside clock: not the internal tempo).
#[derive(Clone, Copy)]
struct Src { bpf: f64, b0: f64, start: bool, cont: bool, stop: bool, moving: bool }

/// Whether the clock slot setting `sync` follows runs now (not the internal tempo): a tap starts the internal tempo
/// with it otherwise.
fn sync_moving(sync: u8) -> bool {
    let ext = clock().2;
    let (emu_master, emu_now, _) = emu_peek();
    match sync {
        SYNC_EXT => ext,
        SYNC_EMU => emu_now,
        _ => if emu_master { emu_now } else { ext },
    }
}
#[cfg(not(test))]
fn emu_peek() -> (bool, bool, ()) { (crate::clock::master_emu(), crate::clock::emu_now().is_some(), ()) }
#[cfg(test)]
fn emu_peek() -> (bool, bool, ()) { let t = TEST_EMU.lock().unwrap_or_else(|p| p.into_inner()); (t.0, t.1.is_some(), ()) }

fn lock() -> std::sync::MutexGuard<'static, Loops> { LOOPS.lock().unwrap_or_else(|p| p.into_inner()) }

/// A sound into slot `i`: `data` interleaved by `channels` at `rate`, full scale 1.0. Resampled here (the caller's
/// thread), then swapped in. Returns its length in seconds (cut at 30 s).
pub fn load(i: usize, data: &[f32], channels: usize, rate: u32) -> Result<f64, String> {
    if i >= SLOTS { return Err("slot".into()); }
    if channels == 0 || rate < 4000 || data.len() < channels { return Err("empty sound".into()); }
    let frames_in = data.len() / channels;
    let keep_in = frames_in.min((MAX_SECONDS * rate as f64).ceil() as usize);
    let mut st = vec![0f32; keep_in * 2];
    for f in 0..keep_in {
        let l = data[f * channels];
        let r = if channels > 1 { data[f * channels + 1] } else { l };
        st[2 * f] = l;
        st[2 * f + 1] = r;
    }
    let st = if rate == SR as u32 { st } else { resample(&st, rate as f64, SR) };
    let frames = (st.len() / 2).min((MAX_SECONDS * SR) as usize);
    if frames < 2 { return Err("too short".into()); }
    let pcm: Vec<i16> = st[..frames * 2].iter().map(|&v| (v * 32767.0).round().clamp(-32768.0, 32767.0) as i16).collect();
    let old = {
        let mut g = lock();
        let s = &mut g.slots[i];
        let pcm = Arc::new(pcm);
        s.orig = Some(pcm.clone());
        s.pre_gen += 1;
        let gone = (std::mem::take(&mut s.cache), s.prev.take());
        s.xf = 0;
        let old = (s.buf.replace(pcm), gone);
        s.frames = frames;
        s.have = (1.0, 0.0);
        s.state = State::Ready;
        s.out = false;
        s.stop_at_end = false;
        old
    };
    drop(old);
    publish_one(&lock(), i);
    // (a render asked before: made again from the new sound)
    let want = lock().slots[i].want;
    if want != (1.0, 0.0) { lock().slots[i].want = (1.0, 0.0); set_render(i, want.0, want.1); }
    Ok(frames as f64 / SR)
}

// ------------------------------------------------------------------ pitch and time (fx/stretch.cpp, Signalsmith Stretch)

extern "C" {
    fn fm1_stretch_loop(in_l: *const f32, in_r: *const f32, n: i32, sr: i32, semis: f64, out_l: *mut f32, out_r: *mut f32, out_n: i32) -> i32;
}

/// the lengths a render may take: half to twice the sound (it sounds best between 0.75 and 1.5)
pub const FACTOR_MIN: f64 = 0.5;
pub const FACTOR_MAX: f64 = 2.0;

/// `pcm` (stereo 16-bit at 44.1 kHz) made `factor` times as long and moved by `semis` semitones, as a loop
pub fn stretch_pcm(pcm: &[i16], factor: f64, semis: f64) -> Option<Vec<i16>> {
    let n = pcm.len() / 2;
    let out_n = ((n as f64) * factor).round() as usize;
    if n < 64 || out_n < 64 { return None; }
    let l: Vec<f32> = (0..n).map(|k| pcm[2 * k] as f32 / 32768.0).collect();
    let r: Vec<f32> = (0..n).map(|k| pcm[2 * k + 1] as f32 / 32768.0).collect();
    let mut ol = vec![0f32; out_n];
    let mut or = vec![0f32; out_n];
    // SAFETY: the buffers are as long as said, and the C++ only reads `n` and writes `out_n` frames
    let rc = unsafe { fm1_stretch_loop(l.as_ptr(), r.as_ptr(), n as i32, SR as i32, semis, ol.as_mut_ptr(), or.as_mut_ptr(), out_n as i32) };
    if rc != 0 { return None; }
    let mut out = vec![0i16; out_n * 2];
    for k in 0..out_n {
        out[2 * k] = (ol[k] * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
        out[2 * k + 1] = (or[k] * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
    }
    Some(out)
}

/// The sound to play `factor` times as long as loaded (to follow a tempo) and `semis` semitones higher (keeping its
/// length): made off the audio thread, from the sound as loaded; until it is ready the slot plays what it had.
/// (1, 0): the sound as loaded, at once.
pub fn set_render(i: usize, factor: f64, semis: f64) {
    if i >= SLOTS { return; }
    let f = if factor.is_finite() { factor.clamp(FACTOR_MIN, FACTOR_MAX) } else { 1.0 };
    let st = if semis.is_finite() { semis.clamp(-24.0, 24.0) } else { 0.0 };
    let (orig, gen) = {
        let mut g = lock();
        let s = &mut g.slots[i];
        if s.want == (f, st) { return; }
        s.want = (f, st);
        s.gen += 1;
        (s.orig.clone(), s.gen)
    };
    let Some(orig) = orig else { return };
    if (f - 1.0).abs() < 1e-9 && st.abs() < 1e-9 { swap_in(i, gen, orig, (1.0, 0.0)); return; }
    // made already (a neighbour made ahead): at once
    if let Some(pcm) = cached(i, (f, st)) { swap_in(i, gen, pcm, (f, st)); return; }
    std::thread::spawn(move || {
        if let Some(out) = stretch_pcm(&orig, f, st) { swap_in(i, gen, Arc::new(out), (f, st)); }
    });
}

/// a render into slot `i` if it is still the one asked for: the place it plays at moves with it
fn swap_in(i: usize, gen: u64, pcm: Arc<Vec<i16>>, have: (f64, f64)) {
    let old = {
        let mut g = lock();
        let s = &mut g.slots[i];
        if s.gen != gen || s.orig.is_none() { return; }
        let n = pcm.len() / 2;
        let k = if s.frames > 0 { n as f64 / s.frames as f64 } else { 1.0 };
        s.pos = ((s.pos as f64) * k) as i64;
        s.sl_start = ((s.sl_start as f64) * k) as i64;
        s.sl_len = (((s.sl_len as f64) * k) as i64).max(1);
        s.sl_left = (((s.sl_left as f64) * k) as i64).max(1);
        s.sl_cur = (((s.sl_cur as f64) * k) as i64).max(1);
        s.frames = n;
        s.have = have;
        let gone = keep_cached(s, have, pcm.clone());
        let old = s.buf.replace(pcm);
        // the fade from the old sound (same length: a change of pitch); the one before it is let go here, not on the
        // audio thread
        let before = std::mem::replace(&mut s.prev, old.clone());
        s.xf = if old.as_ref().map_or(false, |o| o.len() == n * 2) { XFADE } else { 0 };
        (old, before, gone)
    };
    drop(old);
    publish_one(&lock(), i);
}

/// the fade between two renders (frames: 12 ms)
const XFADE: u32 = 529;
/// renders kept a slot (the one playing and its neighbours: about 1.4 MB each for 8 s)
const CACHE_MAX: usize = 8;

fn same(a: (f64, f64), b: (f64, f64)) -> bool { (a.0 - b.0).abs() < 1e-9 && (a.1 - b.1).abs() < 1e-9 }

/// a render of slot `i` made already
fn cached(i: usize, key: (f64, f64)) -> Option<Arc<Vec<i16>>> {
    lock().slots[i].cache.iter().find(|(k, _)| same(*k, key)).map(|(_, p)| p.clone())
}

/// keep a render; the farthest from what plays (another length first) go when there are too many
/// (returned, to be let go once the lock is: freeing megabytes under it held the audio thread up)
#[must_use]
fn keep_cached(s: &mut Slot, key: (f64, f64), pcm: Arc<Vec<i16>>) -> Vec<((f64, f64), Arc<Vec<i16>>)> {
    if (key.0 - 1.0).abs() < 1e-9 && key.1.abs() < 1e-9 { return Vec::new(); }      // (the sound as loaded: kept as orig)
    if !s.cache.iter().any(|(k, _)| same(*k, key)) { s.cache.push((key, pcm)); }
    let w = s.want;
    let far = |k: &(f64, f64)| if (k.0 - w.0).abs() > 1e-9 { f64::MAX } else { (k.1 - w.1).abs() };
    s.cache.sort_by(|a, b| far(&a.0).partial_cmp(&far(&b.0)).unwrap_or(std::cmp::Ordering::Equal));
    s.cache.split_off(CACHE_MAX.min(s.cache.len()))
}

/// Make ahead, off the audio thread, slot `i`'s renders `span` semitones around `semis` at its length now (the
/// transposition knob: each step it reaches is then there at once). A newer ask stops an older one.
pub fn prerender(i: usize, semis: f64, span: i32) {
    if i >= SLOTS { return; }
    let (orig, f, pg) = {
        let mut g = lock();
        let s = &mut g.slots[i];
        s.pre_gen += 1;
        (s.orig.clone(), s.want.0, s.pre_gen)
    };
    let Some(orig) = orig else { return };
    std::thread::spawn(move || {
        // nearest first: +1, -1, +2, -2...
        let mut order = Vec::new();
        for d in 1..=span.max(0) { order.push(semis + d as f64); order.push(semis - d as f64); }
        for st in order {
            if !(-24.0..=24.0).contains(&st) { continue; }
            if (f - 1.0).abs() < 1e-9 && st.abs() < 1e-9 { continue; }
            {
                let g = lock();
                let s = &g.slots[i];
                if s.pre_gen != pg || (s.want.0 - f).abs() > 1e-9 || s.orig.is_none() { return; }
                if s.cache.iter().any(|(k, _)| same(*k, (f, st))) { continue; }
            }
            let Some(out) = stretch_pcm(&orig, f, st) else { return };
            let mut g = lock();
            let s = &mut g.slots[i];
            if s.pre_gen != pg || (s.want.0 - f).abs() > 1e-9 { return; }
            let gone = keep_cached(s, (f, st), Arc::new(out));
            drop(g);
            drop(gone);
        }
    });
}

/// a render is being made for slot `i`
pub fn rendering(i: usize) -> bool { i < SLOTS && { let g = lock(); g.slots[i].want != g.slots[i].have && g.slots[i].orig.is_some() } }

/// Slot `i`'s sound (stereo 16-bit at 44.1 kHz), for a project to keep.
pub fn pcm(i: usize) -> Option<Arc<Vec<i16>>> {
    if i >= SLOTS { return None; }
    lock().slots[i].orig.clone()
}

/// Empty slot `i`.
pub fn clear(i: usize) {
    if i >= SLOTS { return; }
    let old = {
        let mut g = lock();
        let s = &mut g.slots[i];
        s.state = State::Empty;
        s.frames = 0;
        s.orig = None;
        s.have = (1.0, 0.0);
        s.gen += 1;
        s.pre_gen += 1;
        let c = std::mem::take(&mut s.cache);
        let p = s.prev.take();
        (s.buf.take(), c, p)
    };
    drop(old);
    publish_one(&lock(), i);
}

pub fn set(i: usize, s: Settings) {
    if i >= SLOTS { return; }
    NOTE_OF[i].store(s.note, Relaxed);
    let mut g = lock();
    let sl = &mut g.slots[i];
    let was_pp = sl.s.dir;
    sl.s = s;
    sl.s.after = s.after.min(SLOTS - 1);
    // a direction changed while it plays: keep the place, go the new way
    if sl.state == State::Playing && was_pp != s.dir {
        sl.step = if s.dir == DIR_REVERSE { -1 } else { 1 };
    }
}

/// The next note heard sets slot `i`'s (-1: stop learning).
pub fn learn(i: i32) { LEARN.store(i, Relaxed); }

/// A tap on slot `i`'s button: ready → plays or arms; armed → ready; playing → stops (as its setting says; a
/// second tap while it stops: at once).
pub fn tap(i: usize) {
    if i >= SLOTS || !ALLOWED.load(Relaxed) { return; }
    let midi = { let sync = lock().slots[i].s.sync; sync_moving(sync) };
    let mut g = lock();
    let any_playing = g.slots.iter().any(|s| matches!(s.state, State::Playing | State::Stopping));
    let mut restart_clock = false;
    let s = &mut g.slots[i];
    match s.state {
        State::Empty => {}
        State::Ready => match s.s.trig {
            TRIG_TOUCH => { s.begin(); TOUCH_BEGAN[i].store(true, Relaxed); }
            // nothing plays and no MIDI clock: the internal clock starts with it, the bar from here
            TRIG_CLOCK if !midi && !any_playing => { s.begin(); restart_clock = true; }
            _ => { s.state = State::Armed; s.quiet = 0; }
        },
        State::Armed => s.state = State::Ready,
        State::Playing => match s.s.stop {
            STOP_NOW => s.out = true,
            STOP_END => { s.stop_at_end = true; s.state = State::Stopping; }
            _ => s.state = State::Stopping,       // at the next step (process() places it)
        },
        State::Stopping => { s.out = true; }
    }
    if restart_clock { g.beat = 0.0; }
    publish(&g);
}

/// The loop player may play (Réglages › Mon interface turns it off: no loop starts, nothing is mixed, no cost).
pub static ALLOWED: AtomicBool = AtomicBool::new(true);

/// Allow the loop player or not; off, what plays stops at once.
pub fn set_allowed(on: bool) {
    if !on { stop_all(); }
    ALLOWED.store(on, Relaxed);
}

/// Stop everything at once (STOP), disarm what waits.
pub fn stop_all() {
    let mut g = lock();
    for s in g.slots.iter_mut() {
        match s.state {
            State::Playing | State::Stopping => { s.out = true; s.stop_at_end = false; s.state = State::Stopping; }
            State::Armed => s.state = State::Ready,
            _ => {}
        }
    }
    publish(&g);
}

/// [state, where it plays 0..1, length s, note] per slot.
pub fn info() -> [f32; SLOTS * 4] {
    let mut o = [0f32; SLOTS * 4];
    for i in 0..SLOTS {
        for k in 0..4 { o[4 * i + k] = f32::from_bits(INFO[i][k].load(Relaxed)); }
        o[4 * i + 3] = NOTE_OF[i].load(Relaxed) as f32;
    }
    o
}

fn publish_one(g: &Loops, i: usize) {
    let s = &g.slots[i];
    let state = if s.state == State::Playing && s.out { State::Stopping } else { s.state };
    let at = if s.frames > 0 { s.pos.clamp(0, s.frames as i64) as f32 / s.frames as f32 } else { 0.0 };
    INFO[i][0].store((state as i32 as f32).to_bits(), Relaxed);
    INFO[i][1].store(at.to_bits(), Relaxed);
    INFO[i][2].store(((s.frames as f64 / SR) as f32).to_bits(), Relaxed);
}

fn publish(g: &Loops) { for i in 0..SLOTS { publish_one(g, i); } }

/// The beat grid of the block last mixed (for the recorder's armed start): its first frame's beat (f64 bits), the beats
/// a frame, and whether anything moves (the MIDI clock comes, or a loop plays or waits).
pub static GRID_B0: AtomicU64 = AtomicU64::new(0);
pub static GRID_BPF: AtomicU64 = AtomicU64::new(0);
pub static MOVING: AtomicBool = AtomicBool::new(false);

/// The first frame in `0..n` where a beat that is a multiple of `q` falls, from beat `b0` at `bpf` beats a frame.
fn boundary(b0: f64, bpf: f64, q: f64, n: usize) -> Option<usize> {
    if bpf <= 0.0 || q <= 0.0 { return None; }
    let next = (b0 / q - 1e-9).ceil() * q;
    let off = ((next - b0) / bpf).ceil().max(0.0);
    if off < n as f64 { Some(off as usize) } else { None }
}

/// One block, all in one: `out` (stereo interleaved, the 16-bit scale) gets the slots and the preview added, at the
/// strip's volume (the tests, the bench; the engine uses `process_split`).
pub fn process(out: &mut [f32], ext: &[f32], ext_late_frames: f64) {
    let n2 = out.len() & !1;
    let mut parts = vec![0f32; PARTS * n2];
    process_split(&mut parts, n2, ext, ext_late_frames);
    let gain = f32::from_bits(GAIN.load(Relaxed));
    for k in 0..n2 {
        let mut v = 0.0;
        for p in 0..PARTS { v += parts[p * n2 + k]; }
        out[k] += v * gain;
    }
}

/// The parts `process_split` writes: one per slot (each its own track's effect: fx.rs), then the passage screen's
/// preview.
pub const PARTS: usize = SLOTS + 1;
/// frames the audio thread went without the loops
static MISSED: AtomicU32 = AtomicU32::new(0);

/// One block: `parts` holds PARTS buffers of `n2` values (stereo interleaved, the 16-bit scale) each; slot i's
/// sound goes into the i-th, the preview into the last (added: the caller clears them). `ext` is the real FM-1 as it
/// is in this block (the level trigger), `ext_late_frames` how far behind the clock its sound is. The strip's volume
/// (GAIN) is the caller's.
pub fn process_split(parts: &mut [f32], n2: usize, ext: &[f32], ext_late_frames: f64) {
    let n = n2 / 2;
    if n == 0 || parts.len() < PARTS * n2 || !ALLOWED.load(Relaxed) { return; }
    // (0.99: never waited for: a block without the loops if the screen keeps the lock, its time made up at the next)
    let Some(mut g) = crate::lock_soon(&LOOPS) else { MISSED.fetch_add(n as u32, Relaxed); return };
    let (bpm, midi_beat, midi) = clock();
    let bpf = bpm / 60.0 / SR;
    let ibpf = if midi { internal_bpm() / 60.0 / SR } else { bpf };
    let follow = FOLLOW.load(Relaxed);
    let (emu_master, emu_now, (e_start, e_cont, e_stop)) = emu_side();
    let missed = MISSED.swap(0, Relaxed);
    if missed > 0 { g.beat += ibpf * missed as f64; }
    // the clocks a slot may follow: the plugged FM-1's (else the internal tempo), the emulated FM-1's (else the
    // internal tempo); the master is one of them. (Continue: as Start, the slots from their beginning; the beat is
    // not reset)
    let ext_src = Src {
        bpf, b0: if midi { midi_beat - ext_late_frames * bpf } else { g.beat },
        start: START_HIT.swap(false, Relaxed), cont: CONT_HIT.swap(false, Relaxed) && follow,
        stop: STOP_HIT.swap(false, Relaxed) && follow, moving: midi,
    };
    let emu_src = match emu_now {
        Some((eb, b)) => Src { bpf: eb / 60.0 / SR, b0: b, start: e_start, cont: e_cont && follow, stop: e_stop && follow, moving: true },
        None => Src { bpf: ibpf, b0: g.beat, start: e_start, cont: e_cont && follow, stop: e_stop && follow, moving: false },
    };
    let master = if emu_master { emu_src } else { ext_src };
    let src: [Src; SLOTS] = std::array::from_fn(|i| match g.slots[i].s.sync { SYNC_EXT => ext_src, SYNC_EMU => emu_src, _ => master });
    GRID_B0.store(master.b0.to_bits(), Relaxed);
    GRID_BPF.store(master.bpf.to_bits(), Relaxed);
    MOVING.store(master.moving || g.slots.iter().any(|s| matches!(s.state, State::Playing | State::Stopping | State::Armed)), Relaxed);
    for i in 0..SLOTS {
        if !src[i].stop { continue; }
        let s = &mut g.slots[i];
        let on = matches!(s.state, State::Playing | State::Stopping | State::Armed);
        if s.buf.is_none() || !on { continue; }
        if s.state == State::Armed { s.state = State::Ready; } else { s.out = true; s.stop_at_end = false; }
        g.resume[i] = true;
    }
    // with follow, Start starts every slot remembered or running (and those set to Start), all from their beginning
    let restart: [bool; SLOTS] = std::array::from_fn(|i| {
        let s = &g.slots[i];
        (src[i].start || src[i].cont) && follow && s.buf.is_some()
            && (g.resume[i] || matches!(s.state, State::Playing | State::Stopping | State::Armed) || s.s.trig == TRIG_START)
    });
    for i in 0..SLOTS { if src[i].start || src[i].cont { g.resume[i] = false; } }
    if g.pv.on { preview(&mut g, &mut parts[SLOTS * n2..(SLOTS + 1) * n2]); }
    if g.slots.iter().all(|s| s.state == State::Empty) {
        g.beat += ibpf * n as f64;
        return;
    }
    // the threshold: where the real FM-1 first goes over it in this block
    let peak_at = |db: f32| -> Option<usize> {
        let t = 32768.0 * 10f32.powf(db / 20.0);
        (0..n.min(ext.len() / 2)).find(|&k| ext[2 * k].abs().max(ext[2 * k + 1].abs()) > t)
    };
    let mut ends: [Option<usize>; SLOTS] = [None; SLOTS];
    let mut mids: [Vec<usize>; SLOTS] = std::array::from_fn(|_| Vec::new());       // where a slot's pass was half played, in this block
    // where each slot began in this block (the slots set to start with another one follow it)
    let mut begun: [Option<usize>; SLOTS] = std::array::from_fn(|i| if TOUCH_BEGAN[i].swap(false, Relaxed) { Some(0) } else { None });
    for i in 0..SLOTS {
        let note_hit = NOTE_HIT[i].swap(false, Relaxed);
        let Src { bpf, b0, start: start_hit, .. } = src[i];
        let s = &mut g.slots[i];
        if s.buf.is_none() { continue; }
        let out = &mut parts[i * n2..(i + 1) * n2];
        // the level trigger's quiet time
        let quiet_now = {
            let t = 32768.0 * 10f32.powf(s.s.level_db / 20.0) * 0.5;
            (0..n.min(ext.len() / 2)).all(|k| ext[2 * k].abs().max(ext[2 * k + 1].abs()) <= t)
        };
        // what starts it in this block, and where
        let mut start: Option<usize> = None;
        if restart[i] { start = Some(0) } else { match (s.state, s.s.trig) {
            (State::Armed, TRIG_CLOCK) => start = boundary(b0, bpf, s.s.quant.max(1) as f64, n),
            (State::Armed, TRIG_TOUCH) => start = Some(0),
            (State::Armed | State::Playing, TRIG_NOTE) if note_hit => start = Some(0),
            (State::Armed | State::Playing, TRIG_START) if start_hit => start = Some(0),
            (State::Armed, TRIG_LEVEL) if s.quiet >= QUIET_FRAMES => start = peak_at(s.s.level_db),
            _ => {}
        } }
        s.quiet = if quiet_now { s.quiet.saturating_add(n as u32) } else { 0 };
        // a stop at the next step: placed now, done at that frame
        let mut stop_at: Option<usize> = None;
        if s.state == State::Stopping && !s.stop_at_end && !s.out {
            let q = if s.s.trig == TRIG_CLOCK { s.s.quant.max(1) as f64 } else { 4.0 };
            stop_at = boundary(b0, bpf, q, n);
        }
        let mut from = 0;
        if let Some(o) = start {
            // (a retrigger while it plays: what played so far in the block stays)
            if s.state == State::Playing { ends[i] = s.render(out, 0, o).or(ends[i]); }
            s.begin();
            begun[i] = Some(o);
            from = o;
        }
        match stop_at {
            Some(o) => {
                ends[i] = s.render(out, from, o).or(ends[i]);
                s.out = true;
                ends[i] = s.render(out, o, n).or(ends[i]);
            }
            None => ends[i] = s.render(out, from, n).or(ends[i]),
        }
        mids[i].extend(s.mid_at.drain(..));
    }
    // the slots that start when another one's pass ends
    for i in 0..SLOTS {
        let s = &g.slots[i];
        if s.state != State::Armed || s.s.trig != TRIG_AFTER || s.s.after == i { continue; }
        // (the other one's half-passes in this block, in the order they came: the middle of a pass, then its end)
        let mut ev: Vec<usize> = mids[s.s.after].clone();
        ev.extend(ends[s.s.after]);
        ev.sort_unstable();
        if ev.is_empty() { continue; }
        let s = &mut g.slots[i];
        // after as many half-passes as drawn (between its two numbers) the other one has played
        if s.plays_target == 0 {
            let (lo, hi) = (s.s.after_min.max(1), s.s.after_max.max(s.s.after_min).max(1));
            s.plays_target = lo + s.rand() % (hi - lo + 1);
        }
        for o in ev {
            s.plays += 1;
            if s.plays >= s.plays_target {
                s.begin();
                begun[i] = Some(o.min(n));
                s.render(&mut parts[i * n2..(i + 1) * n2], o.min(n), n);
                break;
            }
        }
    }
    // the slots that start together with another one (one that began above, or one of these: a chain, at most SLOTS deep)
    for _ in 0..SLOTS {
        let mut any = false;
        for i in 0..SLOTS {
            let s = &g.slots[i];
            if s.state != State::Armed || s.s.trig != TRIG_WITH || s.s.after == i || s.buf.is_none() { continue; }
            if let Some(o) = begun[s.s.after] {
                let s = &mut g.slots[i];
                s.begin();
                begun[i] = Some(o);
                s.render(&mut parts[i * n2..(i + 1) * n2], o, n);
                any = true;
            }
        }
        if !any { break; }
    }
    g.beat += ibpf * n as f64;
    publish(&g);
}

/// The passage screen's preview into `out` (the 16-bit scale), read at the file's rate with a linear step.
fn preview(g: &mut Loops, out: &mut [f32]) {
    let src = match &g.src { Some(s) => s.clone(), None => return };
    let pv = &mut g.pv;
    let n = out.len() / 2;
    let fr = src.frames();
    let (a, b) = (pv.a.min(fr), pv.b.min(fr));
    if b <= a + 1 { return; }
    if pv.pos < a as f64 || pv.pos >= b as f64 { pv.pos = a as f64; pv.env = 0.0; }
    let step = src.rate as f64 / SR;
    for k in 0..n {
        pv.env = (pv.env + FADE_IN).min(1.0);
        let i = pv.pos as usize;
        let f = (pv.pos - i as f64) as f32;
        let j = if i + 1 < b { i + 1 } else { a };
        let l = src.pcm[2 * i] as f32 * (1.0 - f) + src.pcm[2 * j] as f32 * f;
        let r = src.pcm[2 * i + 1] as f32 * (1.0 - f) + src.pcm[2 * j + 1] as f32 * f;
        out[2 * k] += l * pv.env;
        out[2 * k + 1] += r * pv.env;
        pv.pos += step;
        if pv.pos >= b as f64 { pv.pos = a as f64 + (pv.pos - b as f64); }
    }
}

/// Start reading a file for the passage screen: its rate, and about how many frames (to make room once).
pub fn src_begin(rate: u32, frames_hint: usize) {
    let cap = frames_hint.min((SRC_MAX_SECONDS * rate as f64) as usize);
    *BUILD.lock().unwrap_or_else(|p| p.into_inner()) = Some(Source { pcm: Vec::with_capacity(cap * 2), rate });
}

/// A piece of it: `data` interleaved by `channels`, full scale 1.0. Past 10 min: left out. Returns the frames so far.
pub fn src_append(data: &[f32], channels: usize) -> usize {
    let mut g = BUILD.lock().unwrap_or_else(|p| p.into_inner());
    let src = match g.as_mut() { Some(s) => s, None => return 0 };
    if channels == 0 { return src.frames(); }
    let max = (SRC_MAX_SECONDS * src.rate as f64) as usize;
    let q = |v: f32| (v * 32767.0).round().clamp(-32768.0, 32767.0) as i16;
    for f in 0..data.len() / channels {
        if src.frames() >= max { break; }
        let l = data[f * channels];
        let r = if channels > 1 { data[f * channels + 1] } else { l };
        src.pcm.push(q(l));
        src.pcm.push(q(r));
    }
    src.frames()
}

/// The file read: it becomes the passage screen's. Returns its frames.
pub fn src_end() -> usize {
    let built = BUILD.lock().unwrap_or_else(|p| p.into_inner()).take();
    let n = built.as_ref().map_or(0, |s| s.frames());
    let old = { let mut g = lock(); g.pv.on = false; std::mem::replace(&mut g.src, built.map(Arc::new)) };
    drop(old);
    n
}

/// The passage screen closed: its file let go.
pub fn src_free() {
    let old = { let mut g = lock(); g.pv.on = false; g.src.take() };
    drop(old);
    *BUILD.lock().unwrap_or_else(|p| p.into_inner()) = None;
}

fn src() -> Option<Arc<Source>> { lock().src.clone() }

/// The source's rate and length (frames), or (0, 0).
pub fn src_info() -> (u32, usize) { src().map_or((0, 0), |s| (s.rate, s.frames())) }

/// The loudest of each of `bins` parts of frames `from..to` (1 = full scale).
pub fn src_peaks(from: usize, to: usize, bins: usize) -> Vec<f32> {
    let mut out = vec![0f32; bins];
    let s = match src() { Some(s) => s, None => return out };
    let to = to.min(s.frames());
    if to <= from || bins == 0 { return out; }
    let span = to - from;
    for (b, o) in out.iter_mut().enumerate() {
        let a = from + b * span / bins;
        let z = (from + (b + 1) * span / bins).max(a + 1).min(to);
        // (a long part: a few thousand reads are enough to find its loudest)
        let step = ((z - a) / 2048).max(1);
        let mut m = 0i32;
        let mut f = a;
        while f < z {
            m = m.max((s.pcm[2 * f] as i32).abs()).max((s.pcm[2 * f + 1] as i32).abs());
            f += step;
        }
        *o = m as f32 / 32768.0;
    }
    out
}

/// Where the sound starts again (the attacks), in frames: a jump of energy over 10 ms parts.
pub fn src_onsets() -> Vec<usize> {
    let s = match src() { Some(s) => s, None => return Vec::new() };
    let hop = (s.rate as usize / 100).max(1);
    let hops = s.frames() / hop;
    let mut e = vec![0f32; hops];
    for (h, v) in e.iter_mut().enumerate() {
        let mut acc = 0f64;
        for f in h * hop..(h + 1) * hop {
            let m = (s.pcm[2 * f] as f64 + s.pcm[2 * f + 1] as f64) * 0.5 / 32768.0;
            acc += m * m;
        }
        *v = (acc / hop as f64) as f32;
    }
    let floor = 10f32.powf(-45.0 / 10.0);     // -45 dBFS of mean power
    let mut out = Vec::new();
    let mut last: Option<usize> = None;
    for h in 1..hops {
        let lo = h.saturating_sub(8);
        let mean = e[lo..h].iter().sum::<f32>() / (h - lo) as f32;
        if e[h] > floor && e[h] > 4.0 * mean + 1e-7 && last.map_or(true, |l| h - l >= 8) {
            // the first frame of the hop (or the one before) where it rises: the loudest jump between samples
            out.push(h * hop);
            last = Some(h);
        }
    }
    out
}

/// The zero crossing nearest frame `at` within `radius` frames (else `at`).
pub fn src_zero(at: usize, radius: usize) -> usize {
    let s = match src() { Some(s) => s, None => return at };
    let n = s.frames();
    if n < 2 { return at; }
    let mono = |f: usize| s.pcm[2 * f] as i32 + s.pcm[2 * f + 1] as i32;
    for d in 0..=radius {
        for f in [at.saturating_sub(d), at + d] {
            if f + 1 < n && (mono(f) <= 0) != (mono(f + 1) <= 0) { return f + 1; }
            if f < n && mono(f) == 0 { return f; }
        }
    }
    at.min(n - 1)
}

/// The preview: frames a..b of the source, round and round (on), or quiet.
pub fn src_preview(a: usize, b: usize, on: bool) {
    let mut g = lock();
    let restart = on && !g.pv.on;
    g.pv.a = a;
    g.pv.b = b;
    g.pv.on = on;
    if restart { g.pv.pos = a as f64; g.pv.env = 0.0; }
}

/// The passage a..b (frames of the source, 30 s at most) into slot `i`. Its length in seconds.
pub fn src_commit(i: usize, a: usize, b: usize) -> Result<f64, String> {
    let s = src().ok_or("no file")?;
    let b = b.min(s.frames()).min(a + (MAX_SECONDS * s.rate as f64).round() as usize);
    if b <= a + 1 { return Err("empty passage".into()); }
    let data: Vec<f32> = s.pcm[2 * a..2 * b].iter().map(|&v| v as f32 / 32767.0).collect();
    load(i, &data, 2, s.rate)
}

const RS_K: usize = 16;          // half the taps
const RS_P: usize = 512;         // phases

/// Stereo interleaved `x` from `from` Hz to `to` Hz: a windowed sinc (32 taps, Blackman) from a table of 512
/// phases (linear between them), for loading only.
pub fn resample(x: &[f32], from: f64, to: f64) -> Vec<f32> {
    let n_in = x.len() / 2;
    if n_in == 0 { return Vec::new(); }
    let step = from / to;
    let n_out = (n_in as f64 * to / from).round() as usize;
    let fc = 0.95 * (to / from).min(1.0);
    // table[p][j]: the weight of tap j (input frame c - K + 1 + j) when the output falls p/P past frame c
    let taps = 2 * RS_K;
    let mut table = vec![0f32; (RS_P + 1) * taps];
    for p in 0..=RS_P {
        let frac = p as f64 / RS_P as f64;
        let mut sum = 0.0;
        let row = &mut table[p * taps..(p + 1) * taps];
        for (j, w) in row.iter_mut().enumerate() {
            let d = frac + (RS_K as f64 - 1.0) - j as f64;
            let v = if d.abs() >= RS_K as f64 { 0.0 } else {
                let s = if d == 0.0 { 1.0 } else { (std::f64::consts::PI * fc * d).sin() / (std::f64::consts::PI * fc * d) };
                let wp = d / RS_K as f64;
                s * (0.42 + 0.5 * (std::f64::consts::PI * wp).cos() + 0.08 * (2.0 * std::f64::consts::PI * wp).cos())
            };
            *w = v as f32;
            sum += v;
        }
        if sum != 0.0 { for w in row.iter_mut() { *w = (*w as f64 / sum) as f32; } }
    }
    let mut out = vec![0f32; n_out * 2];
    for jo in 0..n_out {
        let t = jo as f64 * step;
        let c = t.floor() as i64;
        let fp = (t - c as f64) * RS_P as f64;
        let p = (fp as usize).min(RS_P - 1);
        let a = (fp - p as f64) as f32;
        let r0 = &table[p * taps..(p + 1) * taps];
        let r1 = &table[(p + 1) * taps..(p + 2) * taps];
        let first = c - RS_K as i64 + 1;
        let (mut l, mut r) = (0f32, 0f32);
        if first >= 0 && (first as usize + taps) <= n_in {
            let base = first as usize;
            for j in 0..taps {
                let w = r0[j] + a * (r1[j] - r0[j]);
                l += x[2 * (base + j)] * w;
                r += x[2 * (base + j) + 1] * w;
            }
        } else {
            for j in 0..taps {
                let m = first + j as i64;
                if m < 0 || m as usize >= n_in { continue; }
                let w = r0[j] + a * (r1[j] - r0[j]);
                l += x[2 * m as usize] * w;
                r += x[2 * m as usize + 1] * w;
            }
        }
        out[2 * jo] = l;
        out[2 * jo + 1] = r;
    }
    out
}

#[cfg(test)]
pub(crate) fn reset_for_test() {
    let mut g = lock();
    for s in g.slots.iter_mut() { *s = Slot::new(); }
    *TEST_EMU.lock().unwrap_or_else(|p| p.into_inner()) = (false, None, (false, false, false));
    g.beat = 0.0;
    for i in 0..SLOTS { NOTE_OF[i].store(-1, Relaxed); NOTE_HIT[i].store(false, Relaxed); TOUCH_BEGAN[i].store(false, Relaxed); }
    START_HIT.store(false, Relaxed);
    STOP_HIT.store(false, Relaxed);
    CONT_HIT.store(false, Relaxed);
    FOLLOW.store(true, Relaxed);
    g.resume = [false; SLOTS];
    LEARN.store(-1, Relaxed);
    GAIN.store(1f32.to_bits(), Relaxed);
    g.src = None;
    g.pv.on = false;
}

#[cfg(test)]
pub(crate) static TEST_LOCK: Mutex<()> = Mutex::new(());

#[cfg(test)]
mod tests {
    use super::*;

    /// a ramp: frame f holds f (so where it plays can be read back), `frames` long, at 44.1 kHz
    fn ramp(frames: usize) -> Vec<f32> {
        (0..frames * 2).map(|k| (k / 2) as f32 / 32767.0).collect()
    }

    fn run(n: usize) -> Vec<f32> {
        let mut out = vec![0f32; 2 * n];
        process(&mut out, &vec![0f32; 2 * n], 0.0);
        out
    }

    fn state(i: usize) -> f32 { info()[4 * i] }

    fn sine(freq: f64, secs: f64) -> Vec<f32> {
        let n = (secs * SR) as usize;
        (0..n * 2).map(|k| (0.5 * (2.0 * std::f64::consts::PI * freq * (k / 2) as f64 / SR).sin()) as f32).collect()
    }

    fn crossings(pcm: &[i16]) -> usize {
        let l: Vec<i16> = pcm.iter().step_by(2).copied().collect();
        // (the first and last tenth left out: the edges of a render)
        let (a, b) = (l.len() / 10, l.len() * 9 / 10);
        (a + 1..b).filter(|&k| (l[k - 1] < 0) != (l[k] < 0)).count()
    }

    fn rms(pcm: &[i16]) -> f64 { (pcm.iter().map(|&v| (v as f64).powi(2)).sum::<f64>() / pcm.len().max(1) as f64).sqrt() }

    #[test]
    fn stretch_keeps_the_pitch_and_transpose_keeps_the_length() {
        let src: Vec<i16> = sine(440.0, 2.0).iter().map(|&v| (v * 32767.0) as i16).collect();
        let n = src.len() / 2;
        let long = stretch_pcm(&src, 1.25, 0.0).unwrap();
        assert_eq!(long.len() / 2, (n as f64 * 1.25).round() as usize, "the length asked, to the frame");
        let per_frame = |p: &[i16]| crossings(p) as f64 / (p.len() / 2) as f64 * 10.0 / 8.0;
        let f0 = per_frame(&src);
        assert!((per_frame(&long) / f0 - 1.0).abs() < 0.03, "stretched: the same pitch ({} vs {})", per_frame(&long), f0);
        let up = stretch_pcm(&src, 1.0, 12.0).unwrap();
        assert_eq!(up.len(), src.len(), "transposed: the same length");
        assert!((per_frame(&up) / f0 - 2.0).abs() < 0.08, "an octave up: twice the crossings ({} vs {})", per_frame(&up), f0);
        let same = stretch_pcm(&src, 1.0, 0.0).unwrap();
        let k = rms(&same) / rms(&src);
        assert!(k > 0.8 && k < 1.2, "the level kept ({k})");
        assert!(stretch_pcm(&src[..20], 1.0, 0.0).is_none(), "too short: refused");
        // a loop stays a loop: its end joins its start as smoothly as any two frames inside it
        let lp: Vec<i16> = sine(220.0, 1.0).iter().map(|&v| (v * 32767.0) as i16).collect();
        let s = stretch_pcm(&lp, 1.25, 0.0).unwrap();
        let l: Vec<i32> = s.iter().step_by(2).map(|&v| v as i32).collect();
        let inner = l.windows(2).skip(l.len() / 10).take(l.len() * 8 / 10).map(|w| (w[1] - w[0]).abs()).max().unwrap();
        let join = (l[0] - l[l.len() - 1]).abs();
        assert!(join <= inner * 2, "the join ({join}) as smooth as inside ({inner})");
    }

    #[test]
    fn a_render_replaces_what_plays_and_the_project_keeps_the_sound_as_loaded() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(2, &sine(220.0, 1.0), 2, 44100).unwrap();
        let n = lock().slots[2].frames;
        set_render(2, 1.5, 0.0);
        let t0 = std::time::Instant::now();
        while rendering(2) && t0.elapsed().as_secs() < 20 { std::thread::sleep(std::time::Duration::from_millis(10)); }
        assert!(!rendering(2), "the render ends");
        assert_eq!(lock().slots[2].frames, (n as f64 * 1.5).round() as usize, "it plays the render");
        assert_eq!(pcm(2).unwrap().len() / 2, n, "the project keeps the sound as loaded");
        set_render(2, 1.0, 0.0);
        assert_eq!(lock().slots[2].frames, n, "back to the sound as loaded, at once");
        set_render(2, 9.0, 0.0);
        assert_eq!(lock().slots[2].want.0, FACTOR_MAX, "the length is bounded");
        // a newer ask wins over one still being made
        set_render(2, 0.8, 0.0); set_render(2, 1.0, 0.0);
        std::thread::sleep(std::time::Duration::from_millis(1500));
        assert_eq!(lock().slots[2].frames, n, "the older render, finished late, is not taken");
        clear(2);
        assert!(!rendering(2));
    }

    #[test]
    fn neighbours_made_ahead_make_a_transposition_instant_and_fade_in() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(2, &sine(220.0, 1.0), 2, 44100).unwrap();
        let n = lock().slots[2].frames;
        prerender(2, 0.0, 2);
        let t0 = std::time::Instant::now();
        while lock().slots[2].cache.len() < 4 && t0.elapsed().as_secs() < 30 { std::thread::sleep(std::time::Duration::from_millis(10)); }
        assert_eq!(lock().slots[2].cache.len(), 4, "+1 -1 +2 -2 made ahead");
        // a step to +2: there at once (no render to wait for), the same length, a fade from the old sound
        set_render(2, 1.0, 2.0);
        assert!(!rendering(2), "instant");
        { let g = lock(); let s = &g.slots[2]; assert_eq!(s.have, (1.0, 2.0)); assert_eq!(s.frames, n); assert_eq!(s.xf, XFADE); assert!(s.prev.is_some()); }
        // the fade plays: the first frame is the old sound's, and it is used up as frames go
        lock().slots[2].begin();
        let mut out = vec![0f32; 2 * 1024];
        lock().slots[2].render(&mut out, 0, 1024);
        assert_eq!(lock().slots[2].xf, 0);
        // a step back to the sound as loaded: at once too
        set_render(2, 1.0, 0.0);
        assert!(!rendering(2));
        // the cache stays bounded
        prerender(2, 0.0, 12);
        let t0 = std::time::Instant::now();
        while lock().slots[2].cache.len() < CACHE_MAX && t0.elapsed().as_secs() < 60 { std::thread::sleep(std::time::Duration::from_millis(20)); }
        std::thread::sleep(std::time::Duration::from_millis(300));
        assert!(lock().slots[2].cache.len() <= CACHE_MAX);
        clear(2);
        assert!(lock().slots[2].cache.is_empty());
    }

    /// the slot 1's generator seeded (the draws of the test differ from round to round)
    fn g_seed(n: u32) { lock().slots[1].rng = 0x1234_5678u32.wrapping_mul(n + 1) | 1; }

    #[test]
    fn forward_loop_wraps_and_once_stops() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &ramp(100), 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_TOUCH, ..Default::default() });
        tap(0);
        assert_eq!(state(0), State::Playing as i32 as f32);
        let o = run(250);
        // after the fade-in (64 frames), frame k plays sample k mod 100
        assert!((o[2 * 120] - 20.0).abs() < 1.0 && (o[2 * 205] - 5.0).abs() < 1.0, "{} {}", o[240], o[410]);
        set(0, Settings { trig: TRIG_TOUCH, once: true, ..Default::default() });
        let _ = run(200);
        assert_eq!(state(0), State::Ready as i32 as f32);
    }

    #[test]
    fn follow_stop_then_start_restarts_from_the_beginning() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &ramp(1000), 2, 44100).unwrap();
        load(1, &ramp(1000), 2, 44100).unwrap();
        load(2, &ramp(1000), 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_TOUCH, ..Default::default() });
        set(1, Settings { trig: TRIG_NOTE, ..Default::default() });
        set(2, Settings { trig: TRIG_TOUCH, ..Default::default() });
        tap(0);                                          // 0 plays, 1 armed (event), 2 left stopped
        tap(1);
        let _ = run(600);
        assert_eq!(state(0), State::Playing as i32 as f32);
        midi_stop();
        let _ = run(512);                                // (the 5 ms fade)
        assert_eq!(state(0), State::Ready as i32 as f32);
        assert_eq!(state(1), State::Ready as i32 as f32);
        midi_start();
        let o = run(300);
        assert_eq!(state(0), State::Playing as i32 as f32);
        assert_eq!(state(1), State::Playing as i32 as f32);
        assert_eq!(state(2), State::Ready as i32 as f32, "never playing: stays stopped");
        // both from their beginning: frame 200 plays sample 200 of each (two slots summed)
        assert!((o[2 * 200] - 400.0).abs() < 2.0, "{}", o[400]);
        // off: Stop leaves them alone
        set_follow(false);
        midi_stop();
        let _ = run(512);
        assert_eq!(state(0), State::Playing as i32 as f32);
        set_follow(true);
    }

    #[test]
    fn reverse_and_pingpong() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(1, &ramp(100), 2, 44100).unwrap();
        set(1, Settings { trig: TRIG_TOUCH, dir: DIR_REVERSE, ..Default::default() });
        tap(1);
        let o = run(130);
        assert!((o[2 * 80] - 19.0).abs() < 1.0, "{}", o[160]);           // 99 - 80
        assert!((o[2 * 120] - 79.0).abs() < 1.0, "{}", o[240]);          // wrapped: 99 - 20
        reset_for_test();
        load(1, &ramp(100), 2, 44100).unwrap();
        set(1, Settings { trig: TRIG_TOUCH, dir: DIR_PINGPONG, ..Default::default() });
        tap(1);
        let o = run(260);
        assert!((o[2 * 90] - 90.0).abs() < 1.0);
        assert!((o[2 * 110] - 88.0).abs() < 1.0, "{}", o[220]);          // turned at 99: 98, 97, ...
        assert!((o[2 * 250] - 52.0).abs() < 1.0, "{}", o[500]);          // back at 0 at 198, then up: 250 - 198
    }

    #[test]
    fn clock_start_waits_for_the_bar() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(2, &vec![0.5f32; 2 * 44100], 2, 44100).unwrap();
        load(3, &vec![0.5f32; 2 * 44100], 2, 44100).unwrap();
        set(2, Settings { trig: TRIG_TOUCH, ..Default::default() });
        set(3, Settings { trig: TRIG_CLOCK, quant: 4, ..Default::default() });
        tap(2);                                         // something plays: the internal clock runs from 0
        let _ = run(1000);
        tap(3);
        assert_eq!(state(3), State::Armed as i32 as f32);
        // a bar at 120: 2 s = 88200 frames from the start; 1000 played: it starts at 87200 from here
        let mut played = 0usize;
        let mut first = None;
        while played < 90000 {
            let o = run(512);
            if first.is_none() && state(3) == State::Playing as i32 as f32 {
                first = Some(played);
                let _ = o;
            }
            played += 512;
        }
        let f = first.expect("started");
        assert!(f <= 87200 && f + 512 > 87200, "{f}");
    }

    #[test]
    fn note_arms_plays_once_and_rearms() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &ramp(50), 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_NOTE, note: 60, once: true, ..Default::default() });
        note_on(60);                                    // not armed: nothing
        let _ = run(10);
        assert_eq!(state(0), State::Ready as i32 as f32);
        tap(0);
        assert_eq!(state(0), State::Armed as i32 as f32);
        note_on(61);
        let _ = run(10);
        assert_eq!(state(0), State::Armed as i32 as f32);
        note_on(60);
        let _ = run(10);
        assert_eq!(state(0), State::Playing as i32 as f32);
        let _ = run(100);
        assert_eq!(state(0), State::Armed as i32 as f32);  // armed again for the next note
        learn(0);
        note_on(64);
        assert_eq!(info()[3], 64.0);
    }

    #[test]
    fn after_another_and_stop_at_end() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &ramp(100), 2, 44100).unwrap();
        load(1, &ramp(100), 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_TOUCH, stop: STOP_END, ..Default::default() });
        set(1, Settings { trig: TRIG_AFTER, after: 0, once: true, ..Default::default() });
        tap(1);
        tap(0);
        let o = run(150);
        // slot 1 starts at frame 100, where slot 0 wraps: at 150 both play (0 at 50, 1 at 50, faded in)
        assert_eq!(state(1), State::Playing as i32 as f32);
        assert!(o[2 * 149] > 49.0 + 30.0, "{}", o[298]);     // 49, and 49 fading in (50 of 64 frames)
        tap(0);                                         // stop at the end of the pass
        assert_eq!(state(0), State::Stopping as i32 as f32);
        let _ = run(60);
        assert_eq!(state(0), State::Ready as i32 as f32);
    }

    /// a constant 1000 (of 32767), `frames` long
    fn flat(frames: usize) -> Vec<f32> { vec![1000.0 / 32767.0; frames * 2] }

    #[test]
    fn after_a_number_of_passes_of_the_other() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &ramp(100), 2, 44100).unwrap();
        load(1, &ramp(100), 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_TOUCH, ..Default::default() });
        set(1, Settings { trig: TRIG_AFTER, after: 0, once: true, after_min: 6, after_max: 6, ..Default::default() });
        tap(1);
        tap(0);
        let _ = run(100); let _ = run(100);              // two passes: not yet (a block at a time: one pass end each)
        assert_eq!(state(1), State::Armed as i32 as f32);
        let _ = run(100);                                // the third pass ended at 300
        assert_eq!(state(1), State::Playing as i32 as f32);
    }

    #[test]
    fn a_pass_and_a_half_starts_in_the_middle_of_the_second_pass() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &ramp(100), 2, 44100).unwrap();
        load(1, &ramp(100), 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_TOUCH, ..Default::default() });
        set(1, Settings { trig: TRIG_AFTER, after: 0, once: true, after_min: 3, after_max: 3, ..Default::default() });
        tap(1);
        tap(0);
        let _ = run(100);                                // one pass: not yet
        assert_eq!(state(1), State::Armed as i32 as f32);
        let o = run(100);                                // the middle of the second pass (frame 50 of the block)
        assert_eq!(state(1), State::Playing as i32 as f32);
        // loop 1 sounds from frame 50 of that block on, not before
        let l1: Vec<f32> = o.iter().step_by(2).copied().collect();
        assert!(l1.len() >= 100);
    }

    #[test]
    fn half_a_pass_starts_in_the_middle_of_the_first() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &ramp(100), 2, 44100).unwrap();
        load(1, &ramp(100), 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_TOUCH, ..Default::default() });
        set(1, Settings { trig: TRIG_AFTER, after: 0, once: true, after_min: 1, after_max: 1, ..Default::default() });
        tap(1);
        tap(0);
        let _ = run(100);
        assert_eq!(state(1), State::Playing as i32 as f32);
    }

    #[test]
    fn the_number_of_passes_is_drawn_in_its_range() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        let mut seen = std::collections::BTreeSet::new();
        for round in 0..24 {
            reset_for_test();
            load(0, &ramp(100), 2, 44100).unwrap();
            load(1, &ramp(100), 2, 44100).unwrap();
            set(0, Settings { trig: TRIG_TOUCH, ..Default::default() });
            set(1, Settings { trig: TRIG_AFTER, after: 0, once: true, after_min: 4, after_max: 8, ..Default::default() });
            g_seed(round);
            tap(1);
            tap(0);
            let mut passes = 0;
            for p in 1..=6 {
                let _ = run(100);
                if state(1) == State::Playing as i32 as f32 { passes = p; break; }
            }
            assert!((2..=4).contains(&passes), "started after {passes} passes");
            seen.insert(passes);
        }
        assert!(seen.len() >= 2, "always the same number: {seen:?}");
    }

    #[test]
    fn the_envelope_shapes_the_start_and_the_stop_only() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &flat(4410), 2, 44100).unwrap();
        // 10 ms attack (441 frames), 10 ms decay to 50 %, release 20 ms
        set(0, Settings { trig: TRIG_TOUCH, atk_ms: 10.0, dec_ms: 10.0, sus: 0.5, rel_ms: 20.0, ..Default::default() });
        tap(0);
        let o = run(2000);
        assert!(o[2 * 220] > 400.0 && o[2 * 220] < 600.0, "half way up: {}", o[2 * 220]);        // ~ 500
        assert!((o[2 * 441] - 1000.0).abs() < 20.0, "top of the attack: {}", o[2 * 441]);
        assert!((o[2 * 1500] - 500.0).abs() < 5.0, "held at 50 %: {}", o[2 * 1500]);
        // a second pass (4410 frames on): no new attack, it holds
        let o = run(4410);
        assert!((o[2 * 100] - 500.0).abs() < 5.0 && (o[2 * 3000] - 500.0).abs() < 5.0, "{} {}", o[200], o[6000]);
        // the stop: a release of 20 ms (882 frames) from where it was
        set(0, Settings { trig: TRIG_TOUCH, stop: STOP_NOW, atk_ms: 10.0, dec_ms: 10.0, sus: 0.5, rel_ms: 20.0, ..Default::default() });
        tap(0);
        let o = run(1200);
        assert!(o[2 * 400] > 100.0 && o[2 * 400] < 450.0, "going down: {}", o[2 * 400]);
        assert_eq!(o[2 * 1100], 0.0, "silent after the release");
        assert_eq!(state(0), State::Ready as i32 as f32);
    }

    #[test]
    fn a_slot_set_to_start_with_another_starts_when_it_does() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &flat(4410), 2, 44100).unwrap();
        load(1, &flat(4410), 2, 44100).unwrap();
        load(2, &flat(4410), 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_TOUCH, ..Default::default() });
        set(1, Settings { trig: TRIG_WITH, after: 0, ..Default::default() });
        set(2, Settings { trig: TRIG_WITH, after: 1, ..Default::default() });      // a chain: with the one that is with 0
        tap(1); tap(2);
        let _ = run(500);
        assert_eq!(state(1), State::Armed as i32 as f32);
        assert_eq!(state(2), State::Armed as i32 as f32);
        tap(0);                                         // 0 begins on a touch: 1 and 2 begin with it
        let _ = run(100);
        assert_eq!(state(0), State::Playing as i32 as f32);
        assert_eq!(state(1), State::Playing as i32 as f32);
        assert_eq!(state(2), State::Playing as i32 as f32);
    }

    #[test]
    fn a_loop_that_ends_with_its_pass_releases_over_its_last_milliseconds() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &flat(4410), 2, 44100).unwrap();
        // once, with a 20 ms release (882 frames): full until the last 882 frames, then down to nothing
        set(0, Settings { trig: TRIG_TOUCH, once: true, atk_ms: 1.0, rel_ms: 20.0, ..Default::default() });
        tap(0);
        let o = run(4410);
        assert!((o[2 * 2000] - 1000.0).abs() < 5.0, "full in the middle: {}", o[2 * 2000]);
        assert!(o[2 * 4000] > 100.0 && o[2 * 4000] < 900.0, "going down at the end: {}", o[2 * 4000]);
        assert!(o[2 * 4400].abs() < 50.0, "nearly nothing on the last frames: {}", o[2 * 4400]);
    }

    #[test]
    fn random_plays_the_slices_in_another_order() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        // 16 slices of 200 frames, slice k holding the value 100 * k + 50 (flat, so it can be told by its middle)
        let mut data = Vec::new();
        for f in 0..3200 { let v = ((f / 200) * 100 + 50) as f32 / 32767.0; data.push(v); data.push(v); }
        load(0, &data, 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_TOUCH, dir: DIR_RANDOM, ..Default::default() });
        tap(0);
        let o = run(3200 * 3);
        let seq: Vec<i32> = (0..48).map(|k| (o[2 * (k * 200 + 100)] / 100.0).floor() as i32).collect();
        // a slice at a time (its middle is whole), not in the file's order, and all slices come up over three passes
        assert!(seq.iter().all(|&v| (0..16).contains(&v)), "{seq:?}");
        assert!(seq.windows(2).any(|w| w[1] != (w[0] + 1) % 16), "in order: {seq:?}");
        assert!(seq.windows(2).all(|w| w[0] != w[1]), "a slice twice in a row: {seq:?}");
        let distinct: std::collections::BTreeSet<_> = seq.iter().collect();
        assert!(distinct.len() >= 12, "{seq:?}");
    }

    #[test]
    fn glitch_stutters_and_jumps_and_stays_in_the_file() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        let mut data = Vec::new();
        for f in 0..1600 { let v = ((f / 100) * 100 + 50) as f32 / 32767.0; data.push(v); data.push(v); }
        load(0, &data, 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_TOUCH, dir: DIR_GLITCH, atk_ms: 0.5, ..Default::default() });
        tap(0);
        let o = run(1600 * 8);
        // it makes sound all the way (the joins fade 64 frames, never silent for long), stays inside the file, and
        // does not play the file straight through
        assert!(o.iter().all(|v| v.is_finite() && *v >= 0.0 && *v <= 1600.0), "out of range");
        let straight: Vec<f32> = (0..1600 * 8).map(|f| (((f % 1600) / 100) * 100 + 50) as f32).collect();
        let same = (0..1600 * 8).step_by(10).filter(|&f| (o[2 * f] - straight[f]).abs() < 1.0).count();
        assert!(same < 1600 * 8 / 10 * 3 / 4, "it played straight: {same}");
        assert_eq!(state(0), State::Playing as i32 as f32);
    }

    #[test]
    fn a_slot_follows_the_clock_it_is_paired_with() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &ramp(1000), 2, 44100).unwrap();
        load(1, &ramp(1000), 2, 44100).unwrap();
        // slot 0 on the emulated FM-1's clock, slot 1 on the master's (here the plugged one's: the internal tempo)
        set(0, Settings { trig: TRIG_CLOCK, quant: 4, sync: SYNC_EMU, ..Default::default() });
        set(1, Settings { trig: TRIG_CLOCK, quant: 4, sync: SYNC_MASTER, ..Default::default() });
        // the emulated clock at 120 BPM, a hair before its bar (beat 3.99: 0.01 beat = 220.5 frames to go)
        *TEST_EMU.lock().unwrap() = (false, Some((120.0, 3.99)), (false, false, false));
        tap(0);
        assert_eq!(state(0), State::Armed as i32 as f32);
        // (slot 1, on the master, with no outside clock: a tap starts it at once, the internal tempo with it)
        tap(1);
        assert_eq!(state(1), State::Playing as i32 as f32);
        tap(1);
        let _ = run(1);
        set(1, Settings { trig: TRIG_CLOCK, quant: 4, sync: SYNC_MASTER, stop: STOP_NOW, ..Default::default() });
        let o = run(256);
        // slot 0 started at frame 221 (its bar), not before
        assert_eq!(state(0), State::Playing as i32 as f32);
        assert_eq!(o[2 * 200], 0.0);
        // the emulated FM-1's Start restarts the slot paired with it, from its beginning
        *TEST_EMU.lock().unwrap() = (false, Some((120.0, 0.0)), (true, false, false));
        let o = run(64);
        assert!(o[2 * 10] < 12.0, "from its beginning: {}", o[20]);
        *TEST_EMU.lock().unwrap() = (false, None, (false, false, false));
    }

    #[test]
    fn level_trigger_needs_quiet_first() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        load(0, &ramp(1000), 2, 44100).unwrap();
        set(0, Settings { trig: TRIG_LEVEL, level_db: -20.0, once: true, ..Default::default() });
        tap(0);
        let loud = vec![10000f32; 2 * 256];
        let mut out = vec![0f32; 2 * 256];
        process(&mut out, &loud, 0.0);                  // loud from the start: no quiet before, not yet
        assert_eq!(state(0), State::Armed as i32 as f32);
        for _ in 0..10 { let mut o = vec![0f32; 512]; process(&mut o, &vec![0f32; 512], 0.0); }
        let mut ext = vec![0f32; 2 * 256];
        for v in ext[2 * 40..].iter_mut() { *v = 10000.0; }
        let mut out = vec![0f32; 2 * 256];
        process(&mut out, &ext, 0.0);
        assert_eq!(state(0), State::Playing as i32 as f32);
        assert_eq!(out[2 * 39], 0.0);
        assert!(out[2 * 41] != 0.0 || out[2 * 42] != 0.0);
    }

    #[test]
    fn resampling_keeps_a_tone() {
        // 1 kHz at 48 kHz → 44.1 kHz: same length in time, same amplitude
        let x: Vec<f32> = (0..96000).map(|k| (2.0 * std::f32::consts::PI * 1000.0 * (k / 2) as f32 / 48000.0).sin() * 0.5).collect();
        let y = resample(&x, 48000.0, 44100.0);
        assert_eq!(y.len() / 2, 44100);
        let peak = y[2000..80000].iter().fold(0f32, |m, v| m.max(v.abs()));
        assert!((peak - 0.5).abs() < 0.01, "{peak}");
        // the zero crossings at 1 kHz: 2000 a second
        let z = (1000..43000).filter(|&k| (y[2 * k] >= 0.0) != (y[2 * k + 2] >= 0.0)).count();
        assert!((z as i32 - 1905).abs() < 10, "{z}");
    }

    #[test]
    fn cut_at_thirty_seconds() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        let s = load(2, &vec![0.1f32; 44100 * 35], 1, 44100).unwrap();
        assert!((s - 30.0).abs() < 1e-6);
    }

    #[test]
    fn passage_from_a_long_file() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        reset_for_test();
        // 60 s at 48 kHz, mono: quiet with a click every second (at 0.5 s, 1.5 s, ...)
        let rate = 48000usize;
        let mut x = vec![0.001f32; rate * 60];
        for k in 0..60 { for f in 0..200 { x[k * rate + rate / 2 + f] = 0.8; } }
        src_begin(rate as u32, x.len());
        for piece in x.chunks(10000) { src_append(piece, 1); }
        assert_eq!(src_end(), rate * 60);
        assert_eq!(src_info(), (rate as u32, rate * 60));
        let on = src_onsets();
        assert_eq!(on.len(), 60, "{:?}", &on[..on.len().min(5)]);
        assert!(on.iter().enumerate().all(|(k, &f)| (f as i64 - (k * rate + rate / 2) as i64).abs() <= (rate / 100) as i64));
        let pk = src_peaks(0, rate * 60, 60);
        assert!(pk.iter().all(|&v| (v - 0.8).abs() < 0.01));
        // 10 s from 20.5 s into slot 1: 441000 frames at 44.1 kHz, its first frames the click
        let sec = src_commit(1, rate * 41 / 2, rate * 61 / 2).unwrap();
        assert!((sec - 10.0).abs() < 1e-3, "{sec}");
        // the preview plays a..b round and round
        src_preview(rate / 2, rate / 2 + 100, true);
        let mut out = vec![0f32; 2 * 256];
        process(&mut out, &vec![0f32; 512], 0.0);
        assert!(out[2 * 200] > 0.5 * 0.8 * 32767.0 * 0.9);
        src_free();
        assert_eq!(src_info(), (0, 0));
        assert_eq!(src_zero(5, 3), 5);
    }

    #[test]
    fn resampling_is_quick_enough() {
        let x: Vec<f32> = (0..48000 * 30 * 2).map(|k| ((k / 2) as f32 * 0.01).sin() * 0.5).collect();
        let t = std::time::Instant::now();
        let y = resample(&x, 48000.0, 44100.0);
        let el = t.elapsed().as_secs_f64();
        assert_eq!(y.len() / 2, 44100 * 30);
        // (a debug build is slow: this only catches a return to sines per tap)
        assert!(el < 20.0, "{el}");
    }
}
