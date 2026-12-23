//! The pad's effect engine (the brief "moteur d'effets XY"), around the effects of native/fx (C++: Faust's and the
//! app's own), which it reaches only through their C interface:
//!  - the XY layer: each effect's profile (JSON, loaded at start: no rebuild to change a setting) turns the finger's
//!    x and y (0..1, y = 0 at the bottom) into parameter values, after the live convention (the brief's section 4):
//!    X = what (left dark, slow, long, low; right bright, fast, short, high), Y = how much, as a macro of several
//!    parameters, each with its range, curve (lin, exp, pow, steps: tempo divisions, scale: semitones on a scale) and
//!    the height it comes in from (`from`); or, "corners" mode, four presets blended under the finger (bilinear, the
//!    discrete ones from the nearest corner). Steps and scales are cells with a 3 % hysteresis; the rest is smoothed
//!    (one pole, smoothMs). On release: back to rest, hold, or the effect's own action (freeze, capture, tape stop);
//!    the wet level rises in attackMs at the touch and falls in releaseMs after it (latch, or the pad's HOLD: it
//!    stays). "wet" on an axis or a corner is the slot's wet level;
//!  - two slots: the effect playing and at most one on its way out, crossfaded in 30 ms; an effect with a tail
//!    (reverbs, echoes: profile "tail", played as a send) keeps sounding after another is chosen, until it stays
//!    under -90 dB for 100 ms;
//!  - the clock: the MIDI clock coming in (LOOM-8's, through the engine's MIDI router) when there is one, else the
//!    internal tempo, which tap tempo sets; the tempo-synced steps and the beat repeat read it;
//!  - guards: an effect whose output is not finite is cut and cleared;
//!  - tracks (0.28): seven engines, one per track (0 the whole mix, "TOUT"; 1 the emulated FM-1; 2 the real one; 3-6
//!    the loops), each with its own choice, finger and HOLD, and its own instances of the effects, made when the
//!    track first picks one (`choose`, off the audio thread) and let go when it picks others (two kept: the one
//!    playing and the one on its way out).
//! Fixed 64-frame blocks; nothing allocated in `process`.

use serde::Deserialize;
use std::collections::HashMap;
use std::ffi::{CStr, CString};
use std::os::raw::{c_char, c_int};
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU32, AtomicU64, AtomicU8, Ordering::Relaxed};
use std::sync::Mutex;
use std::time::Instant;

#[repr(C)]
pub struct FxEffect {
    _p: [u8; 0],
}

extern "C" {
    fn fx_new(id: *const c_char) -> *mut FxEffect;
    fn fx_free(f: *mut FxEffect);
    fn fx_prepare(f: *mut FxEffect, sr: f64, block: c_int);
    fn fx_reset(f: *mut FxEffect);
    fn fx_num_params(f: *mut FxEffect) -> c_int;
    fn fx_param_name(f: *mut FxEffect, i: c_int) -> *const c_char;
    fn fx_set_param(f: *mut FxEffect, i: c_int, v: f32);
    fn fx_on_touch(f: *mut FxEffect, down: c_int);
    fn fx_process(f: *mut FxEffect, il: *const f32, ir: *const f32, ol: *mut f32, or: *mut f32, n: c_int, bpm: f64, beat: f64, running: c_int);
}

const SR: f32 = 44100.0;
const BLOCK: usize = 64;

// ------------------------------------------------------------------ profiles

fn d_lin() -> String { "lin".into() }
fn d_one() -> f32 { 1.0 }
fn d_smooth() -> f32 { 20.0 }
fn d_attack() -> f32 { 30.0 }
fn d_release() -> f32 { 150.0 }
fn d_axes() -> String { "axes".into() }
fn d_return() -> String { "return".into() }
fn d_sec() -> String { "s".into() }
fn d_hyst() -> f32 { 0.03 }

/// One parameter driven by one axis of the pad (the live convention: X = what, Y = how much, Y a macro of several).
#[derive(Deserialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct Map {
    /// the effect's parameter, "wet" (the slot's wet level), or "" (nothing)
    pub param: String,
    /// lin, exp (min > 0), pow (exponent `exp`), steps, scale
    #[serde(default = "d_lin")]
    pub curve: String,
    #[serde(default)]
    pub min: f32,
    #[serde(default = "d_one")]
    pub max: f32,
    /// pow's exponent
    #[serde(default = "d_one")]
    pub exp: f32,
    #[serde(default)]
    pub steps: Vec<String>,
    #[serde(default)]
    pub tempo_sync: bool,
    /// what a tempo step becomes: "s" seconds (a delay's time) or "beats" (the beat repeat's length)
    #[serde(default = "d_sec")]
    pub unit: String,
    /// for "scale": the intervals kept in the octave (0..11)
    #[serde(default)]
    pub scale: Vec<i32>,
    #[serde(default)]
    pub invert: bool,
    #[serde(default = "d_smooth")]
    pub smooth_ms: f32,
    /// with the "return" gesture: where the parameter glides back to (its own units)
    pub rest: Option<f32>,
    /// the axis' height (0..1) from which this parameter comes in: below, its min (the top keeps some intensity)
    #[serde(default)]
    pub from: f32,
    /// steps and scales: how far past a cell's edge the finger goes before the next cell is taken (share of the axis)
    #[serde(default = "d_hyst")]
    pub hysteresis: f32,
}

/// One mapping or several on an axis (both written the same way in the profiles).
#[derive(Deserialize, Clone, Debug)]
#[serde(untagged)]
pub enum Maps {
    One(Map),
    Many(Vec<Map>),
}
impl Default for Maps {
    fn default() -> Self { Maps::Many(Vec::new()) }
}
impl Maps {
    pub fn list(&self) -> Vec<Map> {
        match self { Maps::One(m) => vec![m.clone()], Maps::Many(v) => v.clone() }
    }
}

/// The four corners' parameter values ("corners" mode): bottom-left, bottom-right, top-left, top-right.
#[derive(Deserialize, Clone, Debug, Default)]
pub struct Corners {
    #[serde(default)]
    pub bl: HashMap<String, f32>,
    #[serde(default)]
    pub br: HashMap<String, f32>,
    #[serde(default)]
    pub tl: HashMap<String, f32>,
    #[serde(default)]
    pub tr: HashMap<String, f32>,
}

#[derive(Deserialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct Profile {
    pub id: String,
    pub label: String,
    pub category: String,
    /// "axes" (each axis drives its parameters) or "corners" (four presets, the finger between them)
    #[serde(default = "d_axes")]
    pub mode: String,
    /// the effect keeps sounding after the finger, and after another effect is chosen (reverbs, echoes)
    #[serde(default)]
    pub tail: bool,
    #[serde(default)]
    pub latch: bool,
    #[serde(default = "d_attack")]
    pub attack_ms: f32,
    #[serde(default = "d_release")]
    pub release_ms: f32,
    /// "send": the effect gets the sound at the touch's level and its output is added (its tail rings on);
    /// "insert": its output replaces the sound by the wet level. Unsaid: send with a tail, insert without.
    pub routing: Option<String>,
    /// the effect hears the sound all the time, touched or not (its buffer is full when the finger comes: Clouds'
    /// freeze, the beat repeat's slice); a send of this kind has its output faded by the touch instead of its input
    #[serde(default)]
    pub listen: bool,
    #[serde(default)]
    pub x: Maps,
    #[serde(default)]
    pub y: Maps,
    #[serde(default)]
    pub corners: Corners,
    /// corners mode: the parameters taking the nearest corner's value instead of a blend (switches, modes)
    #[serde(default)]
    pub discrete: Vec<String>,
    /// corners mode, "return" gesture: the pad's point the parameters glide back to
    pub rest_at: Option<[f32; 2]>,
    #[serde(default = "d_return")]
    pub gesture: String,
    /// "action" gesture: what drives the action (Clouds' freeze...): "touch" (the finger down, unsaid) or "hold"
    /// (HOLD on while the effect plays: the finger alone plays it live, HOLD freezes it)
    #[serde(default)]
    pub action_on: Option<String>,
    #[serde(default)]
    pub fixed: HashMap<String, f32>,
    /// 0.98: how much louder than the dry sound the effect's own output may be, in dB, by ear (K-weighted, averaged):
    /// over it, it is turned down, never up. Unsaid: 0 for a send (added to the dry: +3 dB in all at most), no limit
    /// for an insert.
    pub loudest: Option<f32>,
    /// 0.98: a gain on its output, in dB (the effects that came out too quiet)
    #[serde(default)]
    pub gain: f32,
}

impl Profile {
    pub fn send(&self) -> bool {
        self.routing.as_deref().map_or(self.tail, |r| r == "send")
    }
}

/// "1/8", "1/8.", "1/16" (a whole note's fraction, dotted ×1.5) in beats (quarter notes)
fn step_beats(s: &str) -> Option<f32> {
    let dotted = s.ends_with('.');
    let s = s.trim_end_matches('.');
    let (a, b) = s.split_once('/')?;
    let f = a.trim().parse::<f32>().ok()? / b.trim().parse::<f32>().ok()?;
    Some(4.0 * f * if dotted { 1.5 } else { 1.0 })
}

impl Map {
    /// the axis' v (0..1) as this parameter's position (0..1): inverted, and from its `from` up
    fn pos(&self, v: f32) -> f32 {
        let v = if self.invert { 1.0 - v } else { v }.clamp(0.0, 1.0);
        if self.from > 0.0 { ((v - self.from) / (1.0 - self.from).max(1e-6)).clamp(0.0, 1.0) } else { v }
    }

    /// The cells of a stepped map (steps, or the scale's notes), low to high.
    fn cells(&self) -> usize {
        match self.curve.as_str() {
            "steps" => self.steps.len().max(1),
            "scale" => self.notes().len().max(1),
            _ => 0,
        }
    }

    /// a scale's notes between min and max
    fn notes(&self) -> Vec<i32> {
        let (lo, hi) = (self.min.round() as i32, self.max.round() as i32);
        (lo..=hi).filter(|k| self.scale.is_empty() || self.scale.contains(&k.rem_euclid(12))).collect()
    }

    /// The cell under the finger at position p (0..1), kept while the finger stays within `hysteresis` of it.
    pub fn cell(&self, p: f32, last: i32) -> i32 {
        let n = self.cells() as f32;
        let raw = ((p * n) as i32).clamp(0, n as i32 - 1);
        if last < 0 || raw == last { return raw; }
        let (lo, hi) = (last as f32 / n - self.hysteresis, (last + 1) as f32 / n + self.hysteresis);
        if p >= lo && p <= hi { last } else { raw }
    }

    /// A cell's value, at tempo `bpm`.
    pub fn cell_value(&self, i: i32, bpm: f32) -> f32 {
        if self.curve == "scale" {
            let notes = self.notes();
            return notes.get(i.max(0) as usize).copied().unwrap_or(0) as f32;
        }
        let Some(s) = self.steps.get(i.max(0) as usize) else { return self.min };
        if self.tempo_sync {
            let beats = step_beats(s).unwrap_or(1.0);
            if self.unit == "beats" { beats } else { beats * 60.0 / bpm.max(20.0) }
        } else {
            s.parse::<f32>().unwrap_or(i as f32)
        }
    }

    /// The axis' v (0..1) as the parameter's value (continuous curves; steps and scales: the cell's, no memory).
    pub fn value(&self, v: f32, bpm: f32) -> f32 {
        let p = self.pos(v);
        match self.curve.as_str() {
            "exp" => {
                let mn = self.min.max(1e-6);
                mn * (self.max / mn).powf(p)
            }
            "pow" => self.min + p.powf(self.exp.max(1e-3)) * (self.max - self.min),
            "steps" | "scale" => self.cell_value(self.cell(p, -1), bpm),
            _ => self.min + p * (self.max - self.min),
        }
    }
    fn stepped(&self) -> bool { self.curve == "steps" || self.curve == "scale" }
}

// ------------------------------------------------------------------ the controls (UI thread -> audio)

/// the tracks: 0 the whole mix, 1 the emulated FM-1, 2 the real one, 3-6 the loops 1-4
/// 0..6: the whole mix, the emulated FM-1, the real one, the loops 1-4; 0.92: 7..22, the sequencer's 16 pads (pads.rs),
/// one each (a track without an effect costs nothing)
pub const TRACKS: usize = 7 + PAD_TRACKS;
pub const PAD_TRACKS: usize = 16;
pub const PAD_FIRST: usize = 7;
/// the controls: the tracks', then the bench's own (never one the app plays)
const CTRL: usize = TRACKS + 1;
const BENCH: usize = TRACKS;
static SELECT: [AtomicI32; CTRL] = [const { AtomicI32::new(-1) }; CTRL];
static TX: [AtomicU32; CTRL] = [const { AtomicU32::new(0x3f00_0000) }; CTRL];
static TY: [AtomicU32; CTRL] = [const { AtomicU32::new(0x3f00_0000) }; CTRL];
static DOWN: [AtomicBool; CTRL] = [const { AtomicBool::new(false) }; CTRL];
static TOUCHES: [AtomicU32; CTRL] = [const { AtomicU32::new(0) }; CTRL];   // touches down (a tap between two blocks is not lost)
static HOLD: [AtomicBool; CTRL] = [const { AtomicBool::new(false) }; CTRL];
/// how a released effect's parameters come back to rest: 0 as its profile says, 1 at once, 2 slowly (three times longer)
static RETURN_MODE: AtomicU8 = AtomicU8::new(0);
pub fn set_return_mode(m: u8) { RETURN_MODE.store(m.min(2), Relaxed); }
/// the audio thread's work against the time it has, in percent (engine.rs measures it; decays slowly)
pub static AUDIO_LOAD: AtomicU32 = AtomicU32::new(0);
static BPM_INTERNAL: AtomicU32 = AtomicU32::new(0x42f0_0000); // 120.0
// the MIDI clock, as the engine's router hears it
static CLOCK_PULSES: AtomicU64 = AtomicU64::new(0);
static CLOCK_LAST_NS: AtomicU64 = AtomicU64::new(0);
static CLOCK_PERIOD_NS: AtomicU64 = AtomicU64::new(0);
static T0: Mutex<Option<Instant>> = Mutex::new(None);
static TAPS: Mutex<Vec<u64>> = Mutex::new(Vec::new());

fn now_ns() -> u64 {
    let mut g = T0.lock().unwrap();
    let t0 = *g.get_or_insert_with(Instant::now);
    t0.elapsed().as_nanos() as u64
}
fn f(a: &AtomicU32) -> f32 { f32::from_bits(a.load(Relaxed)) }

/// Track `t`'s effect (index in the list, -1 none): its instance made first (`choose` does both for the app).
pub fn select_on(t: usize, index: i32) { if t < CTRL { SELECT[t].store(index, Relaxed); } }
pub fn touch_on(t: usize, x: f32, y: f32, down: bool) {
    if t >= CTRL { return; }
    TX[t].store(x.clamp(0.0, 1.0).to_bits(), Relaxed);
    TY[t].store(y.clamp(0.0, 1.0).to_bits(), Relaxed);
    if down && !DOWN[t].load(Relaxed) { TOUCHES[t].fetch_add(1, Relaxed); }
    DOWN[t].store(down, Relaxed);
}
/// the pad of track `t` as the engine sees it (tests)
pub fn down_on(t: usize) -> bool { t < CTRL && DOWN[t].load(Relaxed) }
pub fn x_on(t: usize) -> f32 { if t < CTRL { f(&TX[t]) } else { 0.0 } }
pub fn hold_on(t: usize, on: bool) { if t < CTRL { HOLD[t].store(on, Relaxed); } }
// (track 0's, for the tests and the bench)
pub fn select(index: i32) { select_on(0, index) }
/// The effect track `t` is set to play now (-1: none).
pub fn selected(t: usize) -> i32 { if t < CTRL { SELECT[t].load(Relaxed) } else { -1 } }
pub fn touch(x: f32, y: f32, down: bool) { touch_on(0, x, y, down) }
pub fn hold(on: bool) { hold_on(0, on) }
pub fn set_bpm(bpm: f32) { BPM_INTERNAL.store(bpm.clamp(30.0, 300.0).to_bits(), Relaxed); }
/// A tap: the internal tempo from the last taps (2 s apart at most); returns the tempo now.
pub fn tap() -> f32 {
    let t = now_ns();
    let mut taps = TAPS.lock().unwrap();
    if taps.last().map_or(false, |&l| t - l > 2_000_000_000) { taps.clear(); }
    taps.push(t);
    if taps.len() > 5 { taps.remove(0); }
    if taps.len() >= 2 {
        let span = (taps[taps.len() - 1] - taps[0]) as f64 / (taps.len() - 1) as f64;
        set_bpm((60e9 / span) as f32);
    }
    f(&BPM_INTERNAL)
}

/// The engine's MIDI router: a clock tick, a start (the beat back to 0).
pub fn clock_tick() { clock_tick_at(now_ns()) }

/// The clock's last ticks, as they arrived: the tempo is their trend (CLOCK_WINDOW ticks, 4 beats), never one gap.
/// Android hands USB MIDI over in bunches: several ticks within a millisecond, then a long gap. Measured tick to tick
/// (before 0.28.1) that made tens of thousands of BPM, jumping; over beats the bunches cancel out.
#[derive(Default)]
struct ClockEst { times: std::collections::VecDeque<u64>, last: u64 }
static CLOCK_EST: Mutex<Option<ClockEst>> = Mutex::new(None);
const CLOCK_WINDOW: usize = 96;
/// ticks enough for a first tempo (a beat), and the time they must span (bunches: a few ms each)
const CLOCK_FIRST: usize = 24;
const CLOCK_MIN_SPAN_NS: u64 = 120_000_000;

/// the least-squares slope of q[from..] against its index: ns a tick
fn slope(q: &std::collections::VecDeque<u64>, from: usize) -> f64 {
    let n = (q.len() - from) as f64;
    let t0 = q[from];
    let mi = (n - 1.0) / 2.0;
    let mt = q.iter().skip(from).map(|&t| (t - t0) as f64).sum::<f64>() / n;
    let (mut num, mut den) = (0.0, 0.0);
    for (i, &t) in q.iter().skip(from).enumerate() {
        let di = i as f64 - mi;
        num += di * ((t - t0) as f64 - mt);
        den += di * di;
    }
    if den > 0.0 { num / den } else { 0.0 }
}

impl ClockEst {
    /// a tick at `t` (ns): the period now (ns a tick), when there is one
    fn tick(&mut self, t: u64) -> Option<f64> {
        let last = std::mem::replace(&mut self.last, t);
        let q = &mut self.times;
        // the clock stopped a while (a second): a new run, maybe at another tempo
        if last == 0 || t < last || t - last > 1_000_000_000 { q.clear(); }
        q.push_back(t);
        while q.len() > CLOCK_WINDOW + 1 { q.pop_front(); }
        let n = q.len();
        if n < CLOCK_FIRST + 1 || q[n - 1] - q[0] < CLOCK_MIN_SPAN_NS { return None; }
        // the period: the slope of the arrival times against the ticks' numbers, over every tick of the window (a
        // bunch moves a few points a little; the first and the last alone would move the result by a whole bunch)
        let avg = slope(q, 0);
        // a new tempo: the last beat against the window, off by more than 8 %: the window starts again there
        if n > 25 {
            let recent = slope(q, n - 25);
            if (recent / avg - 1.0).abs() > 0.08 {
                let keep = q.split_off(n - 25);
                *q = keep;
                return Some(recent);
            }
        }
        // (30 to 400 BPM: anything else is not a tempo)
        let bpm = 60e9 / (avg * 24.0);
        if (30.0..=400.0).contains(&bpm) { Some(avg) } else { None }
    }
}

fn clock_tick_at(t: u64) {
    CLOCK_LAST_NS.store(t, Relaxed);
    CLOCK_PULSES.fetch_add(1, Relaxed);
    let mut g = CLOCK_EST.lock().unwrap_or_else(|p| p.into_inner());
    if let Some(p) = g.get_or_insert_with(ClockEst::default).tick(t) { CLOCK_PERIOD_NS.store(p as u64, Relaxed); }
}
pub fn clock_start() { CLOCK_PULSES.store(0, Relaxed); }

/// (tempo, beat position, true when it is an outside clock's): the master's (clock.rs). The emulated FM-1 as the master:
/// its clock, at the frame of its sound being mixed; else the plugged FM-1's MIDI clock when it comes, else the
/// internal tempo.
fn transport(internal_beat: f64) -> (f64, f64, bool) {
    #[cfg(not(test))]
    if crate::clock::master_emu() {
        return match crate::clock::emu_now() {
            Some((bpm, beat)) => { LAST_LEAD_BPM.store(bpm.to_bits(), Relaxed); (bpm, beat, true) }
            None => { hold_tempo(); (f(&BPM_INTERNAL) as f64, internal_beat, false) }
        };
    }
    transport_ext(internal_beat)
}

/// 0.55: when the clock that leads goes quiet, the app keeps its tempo (the internal one takes the last tempo heard)
/// instead of jumping back to its own; on by default (the Tempo page)
pub static HOLD_TEMPO: AtomicBool = AtomicBool::new(true);
/// the tempo of the clock that led, while it came (f64 bits, 0: none since it went quiet)
static LAST_LEAD_BPM: AtomicU64 = AtomicU64::new(0);

/// the tempo to keep when the leading clock has gone quiet: the last one heard, once (then the internal tempo is it)
fn fallback_bpm(last_bits: u64, hold: bool) -> Option<f32> {
    if !hold || last_bits == 0 { return None; }
    let b = f64::from_bits(last_bits);
    if (30.0..=300.0).contains(&b) { Some(b as f32) } else { None }
}

fn hold_tempo() {
    if let Some(b) = fallback_bpm(LAST_LEAD_BPM.swap(0, Relaxed), HOLD_TEMPO.load(Relaxed)) { set_bpm(b); }
}

/// (tempo, beat position, true when it is the MIDI clock's): the plugged FM-1's, else the internal tempo.
fn transport_ext(internal_beat: f64) -> (f64, f64, bool) {
    let last = CLOCK_LAST_NS.load(Relaxed);
    let p = CLOCK_PERIOD_NS.load(Relaxed);
    let now = now_ns();
    if last != 0 && p > 0 && now.saturating_sub(last) < 500_000_000 {
        let bpm = 60e9 / (p as f64 * 24.0);
        let frac = ((now - last) as f64 / p as f64).min(1.0);
        let beat = (CLOCK_PULSES.load(Relaxed) as f64 + frac) / 24.0;
        LAST_LEAD_BPM.store(bpm.to_bits(), Relaxed);
        (bpm, beat, true)
    } else {
        hold_tempo();
        (f(&BPM_INTERNAL) as f64, internal_beat, false)
    }
}

/// (tempo, beat position, true when it is the MIDI clock's), for the loop player (loops.rs): the master's
pub fn clock() -> (f64, f64, bool) { transport(*INTERNAL_BEAT.lock().unwrap()) }

/// As [clock], the plugged FM-1's (or the internal tempo), whoever the master is: the loops that follow it
pub fn clock_ext() -> (f64, f64, bool) { transport_ext(*INTERNAL_BEAT.lock().unwrap()) }

/// The internal tempo (TAP, or set)
pub fn bpm_internal() -> f64 { f(&BPM_INTERNAL) as f64 }

/// The beat position now, in full precision (the motion player: Motion.kt)
pub fn beat_now() -> f64 { clock().1 }

/// For the screen: [tempo, beat, 1 when it is the plugged FM-1's MIDI clock, 2 the emulated FM-1's (the master)]
pub fn info() -> [f32; 3] {
    let (bpm, beat, midi) = transport(*INTERNAL_BEAT.lock().unwrap());
    [bpm as f32, beat as f32, if midi { if crate::clock::master_emu() { 2.0 } else { 1.0 } } else { 0.0 }]
}
static INTERNAL_BEAT: Mutex<f64> = Mutex::new(0.0);

// ------------------------------------------------------------------ the engine

const WET: i32 = -2;

/// One parameter the pad drives: an axis' mapping ("axes") or a blend of the corners ("corners").
struct Drive {
    idx: i32,              // the effect's parameter, WET the slot's wet level
    axis: usize,           // axes: 0 x, 1 y
    map: Option<Map>,      // axes
    corner: [f32; 4],      // corners: bl, br, tl, tr
    discrete: bool,
}

impl Drive {
    fn smoothed(&self) -> bool { self.map.as_ref().map_or(!self.discrete, |m| !m.stepped()) }
    fn smooth_ms(&self) -> f32 { self.map.as_ref().map_or(20.0, |m| m.smooth_ms) }
}

pub struct Loaded {
    p: Profile,
    h: *mut FxEffect,
    drives: Vec<Drive>,
    fixed: Vec<(i32, f32)>,
}

unsafe impl Send for Loaded {}

impl Drop for Loaded {
    fn drop(&mut self) { unsafe { fx_free(self.h) } }
}

/// Effect `p` made and prepared, its drives found (all its allocation: never on the audio thread), or None when this
/// build does not have it.
fn make_loaded(p: Profile) -> Option<Loaded> {
    let id = CString::new(p.id.clone()).ok()?;
    let h = unsafe { fx_new(id.as_ptr()) };
    if h.is_null() { return None; }
    unsafe { fx_prepare(h, SR as f64, BLOCK as c_int) };
    let mut drives = Vec::new();
    if p.mode == "corners" {
        let c = &p.corners;
        let mut names: Vec<&String> = c.bl.keys().chain(c.br.keys()).chain(c.tl.keys()).chain(c.tr.keys()).collect();
        names.sort();
        names.dedup();
        for nm in names {
            let idx = param_index(h, nm);
            if idx == -1 { continue; }
            let g = |m: &HashMap<String, f32>| m.get(nm).copied().unwrap_or(0.0);
            drives.push(Drive { idx, axis: 0, map: None, corner: [g(&c.bl), g(&c.br), g(&c.tl), g(&c.tr)],
                discrete: p.discrete.iter().any(|d| d == nm) });
        }
    } else {
        for (axis, maps) in [(0, p.x.list()), (1, p.y.list())] {
            for m in maps {
                let idx = param_index(h, &m.param);
                if idx == -1 { continue; }
                drives.push(Drive { idx, axis, map: Some(m), corner: [0.0; 4], discrete: false });
            }
        }
    }
    let fixed = p.fixed.iter().map(|(k, v)| (param_index(h, k), *v)).filter(|(i, _)| *i >= 0).collect();
    Some(Loaded { p, h, drives, fixed })
}

/// 0.98: the effects' volumes evened out ([`Profile::loudest`]). It compares the loudness of the dry sound and of the
/// effect's, both over the same moments, and gives the gain that keeps the effect within its limit. It listens only
/// while the finger (or HOLD) plays the effect and the dry sound is there: a tail decays as it should.
struct Even {
    /// the K-weighting's two filters (a high shelf, a highpass), dry left and right, wet left and right
    z: [[f32; 2]; 4],
    dry: f64,
    wet: f64,
    /// blocks heard (the averages' window grows with them, to its full length)
    heard: f32,
    gain: f32,
}

impl Even {
    fn new() -> Even { Even { z: [[0.0; 2]; 4], dry: 0.0, wet: 0.0, heard: 0.0, gain: 1.0 } }

    fn power(z: &mut [f32; 2], x: &[f32]) -> f64 {
        // about BS.1770's curve: +4 dB over 1.5 kHz, nothing under 60 Hz (one pole each)
        let mut e = 0f64;
        for &v in x {
            z[0] += (v - z[0]) * 0.19;
            let s = v + 0.58 * (v - z[0]);
            z[1] += (s - z[1]) * 0.0085;
            let h = s - z[1];
            e += (h * h) as f64;
        }
        // (silence: no denormals left behind, slow to compute)
        for v in z.iter_mut() { if v.abs() < 1e-15 { *v = 0.0; } }
        e
    }

    /// a block heard; the gain moves to `limit` (a ratio) over the dry
    fn hear(&mut self, dl: &[f32], dr: &[f32], wl: &[f32], wr: &[f32], limit: f32, secs: f32) {
        let d = Self::power(&mut self.z[0], dl) + Self::power(&mut self.z[1], dr);
        let w = Self::power(&mut self.z[2], wl) + Self::power(&mut self.z[3], wr);
        // nothing dry, or only the end of a note: the effect rings alone, not to be judged
        if d < 1e-7 * dl.len() as f64 || d < 0.02 * self.dry { return; }
        self.heard = (self.heard + 1.0).min(secs * SR / BLOCK as f32);
        let a = 1.0 / self.heard as f64;
        self.dry += (d - self.dry) * a;
        self.wet += (w - self.wet) * a;
        let want = (limit as f64 * (self.dry / self.wet.max(1e-12)).sqrt()).min(1.0) as f32;
        // (down in ~15 ms, up in ~150)
        self.gain += (want - self.gain) * if want < self.gain { 0.1 } else { 0.01 };
    }
}

/// under one step of 16 bits (-90 dB)
const SILENT: f32 = 3.2e-5;
/// longer than any gap inside an effect (the longest echo: a half note, 4 s at 30 BPM)
const SLEEP_SECS: f32 = 4.5;

struct Slot {
    even: Even,
    played: f32,        // the gain its output had at the end of the last block
    fx: usize,
    env: f32,           // the touch's envelope (wet level of an insert, level sent to a send), 0..1
    vals: Vec<f32>,     // the parameters as last set (smoothed), one per drive
    cells: Vec<i32>,    // the stepped ones' cells (hysteresis), -1 none yet
    wet: f32,           // the slot's wet level ("wet" on an axis or a corner), 1 else
    leaving: bool,      // on its way out (its tail, or a 30 ms fade)
    quiet: usize,       // frames under -90 dB in a row
    still: usize,       // 0.99: frames in a row with nothing coming in and nothing coming out
    touching: bool,
    latched: bool,
    snap: bool,         // 0.68.6: applied at once where the pad last was (HOLD turned on, or another effect with HOLD on)
    hold_seen: bool,    // HOLD as the last block saw it
    slow: bool,         // HOLD just released: it goes back slowly
    acting: bool,       // the action ("action" gesture) on, as last told to the effect
}

pub struct FxEngine {
    /// its instances, by the list's index: made when this track first picks one (None until then)
    fx: Vec<Option<Loaded>>,
    /// its track (its controls), and whether it keeps the internal clock (track 0)
    track: usize,
    clock_owner: bool,
    active: Option<Slot>,
    tail: Option<Slot>,
    seen_touches: u32,
    beat: f64,
    // scratch
    il: [f32; BLOCK],
    ir: [f32; BLOCK],
    ol: [f32; BLOCK],
    or: [f32; BLOCK],
    tl: [f32; BLOCK],
    tr: [f32; BLOCK],
    dl: [f32; BLOCK],   // the dry sound, -1..1
    dr: [f32; BLOCK],
    targets: Vec<f32>,
}

unsafe impl Send for FxEngine {}

fn param_index(h: *mut FxEffect, name: &str) -> i32 {
    if name == "wet" || name == "mix" { return WET; }
    if name.is_empty() { return -1; }
    let n = unsafe { fx_num_params(h) };
    for i in 0..n {
        let s = unsafe { CStr::from_ptr(fx_param_name(h, i)) }.to_string_lossy();
        if s == name { return i; }
    }
    -1
}

/// The parameters' targets for the finger at x, y (slot `s`'s stepped cells move with it).
fn targets(l: &Loaded, cells: &mut [i32], x: f32, y: f32, bpm: f32, out: &mut Vec<f32>) {
    out.clear();
    let (x, y) = (x.clamp(0.0, 1.0), y.clamp(0.0, 1.0));
    for (k, d) in l.drives.iter().enumerate() {
        let v = if let Some(m) = &d.map {
            let a = if d.axis == 0 { x } else { y };
            if m.stepped() {
                let c = m.cell(m.pos(a), cells[k]);
                cells[k] = c;
                m.cell_value(c, bpm)
            } else {
                m.value(a, bpm)
            }
        } else if d.discrete {
            // the nearest corner
            let i = (if y >= 0.5 { 2 } else { 0 }) + if x >= 0.5 { 1 } else { 0 };
            d.corner[i]
        } else {
            let [bl, br, tl, tr] = d.corner;
            bl * (1.0 - x) * (1.0 - y) + br * x * (1.0 - y) + tl * (1.0 - x) * y + tr * x * y
        };
        out.push(v);
    }
}

impl FxEngine {
    /// Every effect of `json` (a list of profiles) this build has, made and prepared now (all the allocation): one
    /// engine on track 0 with all its instances (the tests, the bench).
    pub fn load(json: &str) -> Result<FxEngine, String> {
        let profiles: Vec<Profile> = serde_json::from_str(json).map_err(|e| format!("profiles: {e}"))?;
        let fx: Vec<Option<Loaded>> = profiles.into_iter().filter_map(make_loaded).map(Some).collect();
        Ok(Self::with(fx, 0, true))
    }

    fn with(fx: Vec<Option<Loaded>>, track: usize, clock_owner: bool) -> FxEngine {
        FxEngine { fx, track, clock_owner, active: None, tail: None, seen_touches: TOUCHES[track].load(Relaxed), beat: 0.0,
            il: [0.0; BLOCK], ir: [0.0; BLOCK], ol: [0.0; BLOCK], or: [0.0; BLOCK], tl: [0.0; BLOCK], tr: [0.0; BLOCK],
            dl: [0.0; BLOCK], dr: [0.0; BLOCK], targets: Vec::with_capacity(32) }
    }

    /// The effects there are (for the screen): their profiles, in order.
    pub fn list(&self) -> Vec<&Profile> { self.fx.iter().flatten().map(|l| &l.p).collect() }

    /// A fresh slot for effect i: its parameters where the finger is (or at rest), set at once.
    fn new_slot(&mut self, i: usize) -> Slot {
        let bpm = transport(self.beat).0 as f32;
        let l = self.fx[i].as_ref().expect("made before chosen");
        unsafe {
            fx_reset(l.h);
            for &(k, v) in &l.fixed { fx_set_param(l.h, k, v) }
        }
        let mut cells = vec![-1; l.drives.len()];
        let (x, y) = match l.p.rest_at { Some([x, y]) => (x, y), None => (f(&TX[self.track]), f(&TY[self.track])) };
        let mut t = std::mem::take(&mut self.targets);
        targets(l, &mut cells, x, y, bpm, &mut t);
        let vals: Vec<f32> = l.drives.iter().zip(&t).map(|(d, &v)| d.map.as_ref().and_then(|m| m.rest).unwrap_or(v)).collect();
        self.targets = t;
        let mut wet = 1.0;
        for (d, &v) in l.drives.iter().zip(&vals) {
            if d.idx == WET { wet = v.clamp(0.0, 1.0) } else if d.idx >= 0 { unsafe { fx_set_param(l.h, d.idx, v) } }
        }
        Slot { even: Even::new(), played: 1.0, fx: i, env: 0.0, vals, cells, wet, leaving: false, quiet: 0, still: 0, touching: false, latched: false, snap: false, hold_seen: false, slow: false, acting: false }
    }

    /// The bus (interleaved stereo, i16 scale) through the pad's effect, in place.
    pub fn process(&mut self, bus: &mut [f32]) {
        // (the tracks other than 0 follow its internal clock)
        if !self.clock_owner { self.beat = *INTERNAL_BEAT.lock().unwrap(); }
        let n = bus.len() / 2;
        let mut i = 0;
        while i < n {
            let m = (n - i).min(BLOCK);
            self.block(&mut bus[2 * i..2 * (i + m)], m);
            i += m;
        }
    }

    fn block(&mut self, bus: &mut [f32], m: usize) {
        let (bpm, beat, midi) = transport(self.beat);
        // the choice
        let t = self.track;
        let sel = SELECT[t].load(Relaxed);
        let want = if sel >= 0 && (sel as usize) < self.fx.len() && self.fx[sel as usize].is_some() { Some(sel as usize) } else { None };
        if self.active.as_ref().map(|s| s.fx) != want {
            // (an effect held on goes on being held when the next one takes over: it starts at once, where the pad is)
            let mut carry_latched = false;
            if let Some(mut old) = self.active.take() {
                carry_latched = old.latched;
                old.leaving = true;
                old.touching = false;
                old.acting = false;
                if let Some(l) = self.fx[old.fx].as_ref() { unsafe { fx_on_touch(l.h, 0) } }
                self.tail = Some(old); // (an older tail goes: two at most)
            }
            if let Some(w) = want {
                if self.tail.as_ref().map(|t| t.fx) == Some(w) {
                    // back to the one on its way out: it goes on from where it is
                    let mut t = self.tail.take().unwrap();
                    t.leaving = false;
                    self.active = Some(t);
                } else {
                    let mut s = self.new_slot(w);
                    s.latched = carry_latched;
                    if HOLD[t].load(Relaxed) { s.hold_seen = true; s.snap = true; s.latched = true; }   // (checked against the pad below)
                    self.active = Some(s);
                }
            }
        }
        // nothing on this track: the sound as it is (the clock runs on)
        if self.active.is_none() && self.tail.is_none() {
            self.beat += bpm / 60.0 * m as f64 / SR as f64;
            if !midi && self.clock_owner { *INTERNAL_BEAT.lock().unwrap() = self.beat; }
            return;
        }
        // the finger
        let down = DOWN[t].load(Relaxed);
        let touches = TOUCHES[t].load(Relaxed);
        let tapped = touches != self.seen_touches;
        self.seen_touches = touches;
        let (tx, ty) = (f(&TX[t]), f(&TY[t]));
        let hold = HOLD[t].load(Relaxed);
        // the effects work at -1..1 (Faust's libraries assume it: a drive's clipping, a compressor's threshold)
        for k in 0..m {
            self.dl[k] = bus[2 * k] * (1.0 / 32768.0);
            self.dr[k] = bus[2 * k + 1] * (1.0 / 32768.0);
        }
        self.il = self.dl;
        self.ir = self.dr;
        let mut out_l = self.dl;
        let mut out_r = self.dr;
        if let Some(s) = self.active.as_mut() {
            let l = self.fx[s.fx].as_ref().expect("kept while it plays");
            let p = &l.p;
            let pressed = down || tapped;
            if pressed != s.touching {
                if pressed { s.latched = p.latch || hold; }
                s.touching = pressed;
            }
            // HOLD turned on while the finger is down (a second finger) keeps it too when the finger lifts
            if s.touching && hold { s.latched = true; }
            if !hold && !p.latch { s.latched = false; }
            // 0.68.6: HOLD turned on (or another effect chosen with HOLD on) while the pad is away from its origin: the effect
            // applies at once, where the pad was; HOLD turned off: it goes back slowly
            if hold && !s.hold_seen && !s.touching { s.snap = true; s.latched = true; }
            if !hold && s.hold_seen && !p.latch { s.slow = true; }
            s.hold_seen = hold;
            if s.touching { s.slow = false; }
            if s.snap {
                s.snap = false;
                let [ox, oy] = p.rest_at.unwrap_or([0.5, 0.5]);
                if (tx - ox).abs() > 0.02 || (ty - oy).abs() > 0.02 {
                    targets(l, &mut s.cells, tx, ty, bpm as f32, &mut self.targets);
                    for k in 0..l.drives.len() { s.vals[k] = self.targets[k]; }
                    s.env = 1.0;
                } else if !s.touching { s.latched = hold || p.latch; }
            }
            if p.gesture == "action" {
                let act = if p.action_on.as_deref() == Some("hold") { (s.touching || s.latched) && hold } else { s.touching };
                if act != s.acting { unsafe { fx_on_touch(l.h, act as c_int) } s.acting = act; }
            }
            // the parameters: where the finger is; released, back to rest ("return") or where they were
            let dt = m as f32 * 1000.0 / SR;
            let glide = |cur: f32, target: f32, ms: f32| -> f32 {
                if ms <= 0.0 { target } else { target + (cur - target) * (-dt / ms).exp() }
            };
            let back = !s.touching && p.gesture == "return" && !s.latched;
            let slow = s.slow;
            let back_ms = |ms: f32| { let ms = if slow { ms.max(400.0) } else { ms }; match RETURN_MODE.load(Relaxed) { 1 if !slow => 0.0, 2 => ms * 3.0, _ => ms } };
            if s.touching || (back && p.rest_at.is_some()) {
                let (x, y) = if s.touching { (tx, ty) } else { let [x, y] = p.rest_at.unwrap(); (x, y) };
                targets(l, &mut s.cells, x, y, bpm as f32, &mut self.targets);
                for (k, d) in l.drives.iter().enumerate() {
                    let ms = if s.touching { d.smooth_ms() } else { back_ms(p.release_ms) };
                    s.vals[k] = if d.smoothed() { glide(s.vals[k], self.targets[k], ms) } else { self.targets[k] };
                }
            } else if back {
                for (k, d) in l.drives.iter().enumerate() {
                    if let Some(r) = d.map.as_ref().and_then(|m| m.rest) { s.vals[k] = glide(s.vals[k], r, back_ms(p.release_ms)) }
                }
            }
            s.wet = 1.0;
            for (d, &v) in l.drives.iter().zip(&s.vals) {
                if d.idx == WET { s.wet = v.clamp(0.0, 1.0) } else if d.idx >= 0 { unsafe { fx_set_param(l.h, d.idx, v) } }
            }
            let target = if s.touching || s.latched { 1.0 } else { 0.0 };
            let send = p.send();
            let rate_up = 1.0 / (p.attack_ms.max(1.0) * SR / 1000.0);
            let rate_down = 1.0 / (p.release_ms.max(if s.slow { 400.0 } else { 1.0 }) * SR / 1000.0);
            let listen = p.listen;
            let sleeping = s.env <= 0.0 && target == 0.0 && !send && !listen;
            if !sleeping {
                // the effect's input: the sound (insert), or the sound at the touch's level (send)
                let mut env = s.env;
                for k in 0..m {
                    env = if target > env { (env + rate_up).min(1.0) } else { (env - rate_down).max(0.0) };
                    self.tl[k] = env;
                    if send && !listen { self.il[k] *= env; self.ir[k] *= env; }
                }
                s.env = env;
                // 0.99: nothing in and nothing out for a while: the effect sleeps (most cost as much silent as playing).
                // It wakes in the very block where sound comes, from the same silence it was left in.
                let silent = |a: &[f32], b: &[f32]| a.iter().chain(b).all(|v| v.abs() < SILENT);
                let nothing = !s.acting && silent(&self.il[..m], &self.ir[..m]);
                let asleep = nothing && s.still as f32 >= SLEEP_SECS * SR;
                if asleep { self.ol[..m].fill(0.0); self.or[..m].fill(0.0); }
                else { unsafe { fx_process(l.h, self.il.as_ptr(), self.ir.as_ptr(), self.ol.as_mut_ptr(), self.or.as_mut_ptr(), m as c_int, bpm, beat, 1) }; }
                if !nothing || !silent(&self.ol[..m], &self.or[..m]) { s.still = 0 } else { s.still = s.still.saturating_add(m) }
                if !self.ol[..m].iter().chain(&self.or[..m]).all(|v| v.is_finite()) {
                    unsafe { fx_reset(l.h) };   // (it allocates nothing: done here)
                    s.env = 0.0;
                } else {
                    let limit = p.loudest.or(if send { Some(0.0) } else { None });
                    if let (Some(db), true) = (limit, target > 0.0) {
                        s.even.hear(&self.dl[..m], &self.dr[..m], &self.ol[..m], &self.or[..m], 10f32.powf(db / 20.0) / if send { s.wet.max(0.05) } else { 1.0 }, if send { 1.0 } else { 0.4 });
                    }
                    let to = s.even.gain * 10f32.powf(p.gain / 20.0);
                    let up = (to - s.played) / m as f32;
                    for k in 0..m {
                        s.played += up;
                        self.ol[k] *= s.played;
                        self.or[k] *= s.played;
                        let (dl, dr) = (self.dl[k], self.dr[k]);
                        if send {
                            let g = if listen { s.wet * self.tl[k] } else { s.wet };
                            out_l[k] = dl + self.ol[k] * g;
                            out_r[k] = dr + self.or[k] * g;
                        } else {
                            let w = self.tl[k] * s.wet;
                            out_l[k] = dl * (1.0 - w) + self.ol[k] * w;
                            out_r[k] = dr * (1.0 - w) + self.or[k] * w;
                        }
                    }
                }
            } else {
                s.env = 0.0;
            }
        }
        // the one on its way out: a send rings on with no input until quiet; an insert fades in 30 ms
        let mut drop_tail = false;
        if let Some(t) = self.tail.as_mut() {
            let l = self.fx[t.fx].as_ref().expect("kept while it rings");
            let send = l.p.send();
            let listen = l.p.listen;
            let fade = 1.0 / (0.03 * SR);
            let fade_out = 1.0 / (l.p.release_ms.max(30.0) * SR / 1000.0);
            if send && !listen {
                self.tl[..m].fill(0.0);
                unsafe { fx_process(l.h, self.tl.as_ptr(), self.tl.as_ptr(), self.ol.as_mut_ptr(), self.or.as_mut_ptr(), m as c_int, bpm, beat, 1) };
            } else {
                self.tl = self.dl;
                self.tr = self.dr;
                unsafe { fx_process(l.h, self.tl.as_ptr(), self.tr.as_ptr(), self.ol.as_mut_ptr(), self.or.as_mut_ptr(), m as c_int, bpm, beat, 1) };
            }
            let finite = self.ol[..m].iter().chain(&self.or[..m]).all(|v| v.is_finite());
            let mut peak = 0f32;
            for k in 0..m {
                if !finite { break; }
                self.ol[k] *= t.played;
                self.or[k] *= t.played;
                if send && listen {
                    // it hears the sound on: its output fades out instead, at its release
                    t.env = (t.env - fade_out).max(0.0);
                    out_l[k] += self.ol[k] * t.wet * t.env;
                    out_r[k] += self.or[k] * t.wet * t.env;
                } else if send {
                    out_l[k] += self.ol[k] * t.wet;
                    out_r[k] += self.or[k] * t.wet;
                    peak = peak.max(self.ol[k].abs()).max(self.or[k].abs());
                } else {
                    t.env = (t.env - fade).max(0.0);
                    let w = t.env * t.wet;
                    // (the outgoing insert's wet part crossfades out against the new one's sound)
                    out_l[k] += (self.ol[k] - self.dl[k]) * w;
                    out_r[k] += (self.or[k] - self.dr[k]) * w;
                }
            }
            if !finite {
                drop_tail = true;
            } else if send && listen {
                drop_tail = t.env <= 0.0;
            } else if send {
                // -90 dB of full scale for 100 ms: gone
                if peak < 3.16e-5 { t.quiet += m } else { t.quiet = 0 }
                // (0.99: as long as the longest gap between two echoes; 100 ms cut an echo short at its first pause)
                drop_tail = t.quiet as f32 >= SLEEP_SECS * SR;
            } else {
                drop_tail = t.env <= 0.0;
            }
        }
        if drop_tail { self.tail = None; }
        for k in 0..m {
            bus[2 * k] = out_l[k] * 32768.0;
            bus[2 * k + 1] = out_r[k] * 32768.0;
        }
        // the internal clock runs on with the sound
        self.beat += bpm / 60.0 * m as f64 / SR as f64;
        if !midi && self.clock_owner { *INTERNAL_BEAT.lock().unwrap() = self.beat; }
    }

    /// The effect playing (or ringing out) on this track, by the list's index.
    fn in_use(&self) -> [Option<usize>; 2] { [self.active.as_ref().map(|s| s.fx), self.tail.as_ref().map(|s| s.fx)] }
}

/// The effects of all the tracks: the profiles this build has, and an engine per track.
pub struct FxBank {
    profiles: Vec<Profile>,
    tracks: Vec<FxEngine>,
}

impl FxBank {
    /// The profiles of `json` this build has (each tried once, then let go: the tracks make their own).
    pub fn load(json: &str) -> Result<FxBank, String> {
        let all: Vec<Profile> = serde_json::from_str(json).map_err(|e| format!("profiles: {e}"))?;
        let profiles: Vec<Profile> = all.into_iter().filter(|p| {
            let Ok(id) = CString::new(p.id.clone()) else { return false };
            let h = unsafe { fx_new(id.as_ptr()) };
            if h.is_null() { return false; }
            unsafe { fx_free(h) };
            true
        }).collect();
        let n = profiles.len();
        let tracks = (0..TRACKS).map(|t| FxEngine::with((0..n).map(|_| None).collect(), t, t == 0)).collect();
        Ok(FxBank { profiles, tracks })
    }

    pub fn list(&self) -> Vec<&Profile> { self.profiles.iter().collect() }

    /// Track `t`'s sound (interleaved stereo, i16 scale) through its effect, in place.
    pub fn process(&mut self, t: usize, bus: &mut [f32]) {
        if let Some(e) = self.tracks.get_mut(t) { e.process(bus); }
    }

    /// The number of tracks with an effect playing or ringing out.
    pub fn busy(&self) -> usize { self.tracks.iter().filter(|e| e.active.is_some() || e.tail.is_some()).count() }
}

/// Every effect of `json` on its own, the finger at the middle of its pad: how long `secs` of sound takes through it,
/// in percent of those seconds (one core's share), with its id. Off the audio thread (it makes each effect, then
/// frees it): the app's "Mesurer" page. The bench has its own controls, so the effects playing are not touched.
pub fn bench(json: &str, secs: f32) -> Result<Vec<(String, f32)>, String> {
    let profiles: Vec<Profile> = serde_json::from_str(json).map_err(|e| format!("profiles: {e}"))?;
    let frames = (secs.max(0.1) * SR) as usize;
    // a steady, busy sound: two sines and a little noise
    let mut seed = 12345u32;
    let src: Vec<f32> = (0..2 * frames).map(|i| {
        seed = seed.wrapping_mul(1664525).wrapping_add(1013904223);
        let t = (i / 2) as f32 / SR;
        6000.0 * (2.0 * std::f32::consts::PI * 110.0 * t).sin() + 3000.0 * (2.0 * std::f32::consts::PI * 1760.0 * t).sin()
            + ((seed >> 16) as f32 / 65536.0 - 0.5) * 800.0
    }).collect();
    let mut out = Vec::new();
    for (i, p) in profiles.iter().enumerate() {
        let id = p.id.clone();
        let Some(l) = make_loaded(p.clone()) else { continue };
        let mut fx: Vec<Option<Loaded>> = (0..profiles.len()).map(|_| None).collect();
        fx[i] = Some(l);
        let mut e = FxEngine::with(fx, BENCH, false);
        select_on(BENCH, i as i32);
        hold_on(BENCH, false);
        touch_on(BENCH, 0.5, 0.6, true);
        // (a fifth of a second first: the effect fades in, its buffers fill)
        let warm = (frames / 5).max(BLOCK);
        let mut b = src[..2 * warm.min(frames)].to_vec();
        e.process(&mut b);
        let mut b = src.clone();
        let t = Instant::now();
        let mut k = 0;
        while k < frames {
            let m = (frames - k).min(256);
            e.process(&mut b[2 * k..2 * (k + m)]);
            k += m;
        }
        let pct = t.elapsed().as_secs_f64() / (frames as f64 / SR as f64) * 100.0;
        touch_on(BENCH, 0.5, 0.6, false);
        select_on(BENCH, -1);
        out.push((id, pct as f32));
    }
    Ok(out)
}

/// The engine, made once (Native.fxLoad), kept across firmwares.
pub static ENGINE: Mutex<Option<FxBank>> = Mutex::new(None);

fn bank() -> std::sync::MutexGuard<'static, Option<FxBank>> { ENGINE.lock().unwrap_or_else(|p| p.into_inner()) }

/// The effects may play (Réglages › Mon interface turns them off: nothing is made, nothing is heard, no cost).
pub static ALLOWED: AtomicBool = AtomicBool::new(true);

/// Allow the effects or not; off, every track's effect goes at once.
pub fn set_allowed(on: bool) {
    ALLOWED.store(on, Relaxed);
    if !on { for t in 0..TRACKS { choose(t, -1); } }
}

/// Track `t` plays effect `index` (-1: none). Its instance is made here, off the audio thread, if the track has none
/// yet; the track's others (not playing, not ringing out) are let go here too.
pub fn choose(t: usize, index: i32) {
    if t >= TRACKS { return; }
    // (the effects turned off in "Mon interface": none is made, none plays)
    let index = if ALLOWED.load(Relaxed) { index } else { -1 };
    prepare(t, index);
    select_on(t, index);
    // the others this track holds and no longer uses: out under the lock, freed after it
    let old: Vec<Loaded> = {
        let mut g = bank();
        let Some(b) = g.as_mut() else { return };
        let e = &mut b.tracks[t];
        let keep = e.in_use();
        (0..e.fx.len()).filter(|&k| Some(k) != keep[0] && Some(k) != keep[1] && k as i32 != index)
            .filter_map(|k| e.fx[k].take()).collect()
    };
    drop(old);
}

/// Effect `index` made ready on track `t` (its instance made off the audio thread when the track has none), nothing
/// chosen and nothing let go: the scene player (scene.rs) then picks it from the audio thread at the right bar.
pub fn prepare(t: usize, index: i32) {
    if t >= TRACKS || !ALLOWED.load(Relaxed) { return; }
    if index >= 0 {
        let i = index as usize;
        let profile = {
            let g = bank();
            let Some(b) = g.as_ref() else { return };
            if i >= b.profiles.len() { return; }
            if b.tracks[t].fx[i].is_some() { None } else { Some(b.profiles[i].clone()) }
        };
        if let Some(p) = profile {
            let made = make_loaded(p);
            let mut g = bank();
            if let Some(b) = g.as_mut() {
                if b.tracks[t].fx[i].is_none() { b.tracks[t].fx[i] = made; }
            }
        }
    }
}


#[cfg(test)]
mod tests {
    use super::*;

    const PROFILES: &str = include_str!("../../app/src/main/assets/fx_profiles.json");

    #[test]
    fn curves() {
        let a = |j: &str| serde_json::from_str::<Map>(j).unwrap();
        let e = a(r#"{"param":"cutoff","curve":"exp","min":40,"max":18000}"#);
        assert!((e.value(0.0, 120.0) - 40.0).abs() < 0.01 && (e.value(1.0, 120.0) - 18000.0).abs() < 1.0);
        let s = a(r#"{"param":"time","curve":"steps","steps":["1/2","1/4","1/8.","1/8","1/16"],"tempoSync":true}"#);
        assert!((s.value(0.0, 120.0) - 1.0).abs() < 1e-4);     // a half at 120: 1 s (long at the left)
        assert!((s.value(0.5, 120.0) - 0.375).abs() < 1e-4);   // a dotted eighth: 375 ms
        assert!((s.value(1.0, 120.0) - 0.125).abs() < 1e-4);   // a sixteenth: 125 ms
        let b = a(r#"{"param":"length","curve":"steps","steps":["1/4","1/64"],"tempoSync":true,"unit":"beats"}"#);
        assert!((b.value(0.0, 90.0) - 1.0).abs() < 1e-6 && (b.value(1.0, 90.0) - 0.0625).abs() < 1e-6);
        let c = a(r#"{"param":"shift","curve":"scale","min":-12,"max":12,"scale":[0,2,4,5,7,9,11]}"#);
        assert_eq!(c.value(0.5, 120.0), 0.0);
        assert!([0, 2, 4, 5, 7, 9, 11].contains(&(c.value(0.56, 120.0) as i32).rem_euclid(12)));
        let i = a(r#"{"param":"x","min":0,"max":10,"invert":true}"#);
        assert_eq!(i.value(0.0, 120.0), 10.0);
        // pow, and a parameter that only comes in from 0.6 up
        let p = a(r#"{"param":"wet","curve":"pow","exp":2,"min":0,"max":1}"#);
        assert!((p.value(0.5, 120.0) - 0.25).abs() < 1e-6);
        let f = a(r#"{"param":"loopDrive","min":0,"max":0.5,"from":0.6}"#);
        assert_eq!(f.value(0.3, 120.0), 0.0);
        assert_eq!(f.value(0.6, 120.0), 0.0);
        assert!((f.value(0.8, 120.0) - 0.25).abs() < 1e-6 && (f.value(1.0, 120.0) - 0.5).abs() < 1e-6);
        // a range that goes down (a long fall at the left)
        let d = a(r#"{"param":"fall","curve":"exp","min":2.0,"max":0.15}"#);
        assert!((d.value(0.0, 120.0) - 2.0).abs() < 1e-5 && (d.value(1.0, 120.0) - 0.15).abs() < 1e-5);
    }

    #[test]
    fn cells_hold_with_hysteresis() {
        let s = serde_json::from_str::<Map>(r#"{"param":"time","curve":"steps","steps":["a","b","c","d","e"],"hysteresis":0.03}"#).unwrap();
        // five cells of 0.2: from cell 1 (0.2..0.4), 0.41 and 0.19 still hold it, 0.44 and 0.16 do not
        assert_eq!(s.cell(0.3, -1), 1);
        assert_eq!(s.cell(0.41, 1), 1);
        assert_eq!(s.cell(0.19, 1), 1);
        assert_eq!(s.cell(0.44, 1), 2);
        assert_eq!(s.cell(0.16, 1), 0);
    }

    #[test]
    fn corners_blend() {
        let j = r#"[{"id":"x","label":"x","category":"x","mode":"corners","discrete":["sel"],
            "corners":{"bl":{"a":0,"sel":1},"br":{"a":1,"sel":2},"tl":{"a":2,"sel":3},"tr":{"a":3,"sel":4}}}]"#;
        let p: Vec<Profile> = serde_json::from_str(j).unwrap();
        let l = Loaded { p: p[0].clone(), h: std::ptr::null_mut(), drives: vec![
            Drive { idx: 0, axis: 0, map: None, corner: [0.0, 1.0, 2.0, 3.0], discrete: false },
            Drive { idx: 1, axis: 0, map: None, corner: [1.0, 2.0, 3.0, 4.0], discrete: true },
        ], fixed: vec![] };
        let mut cells = vec![-1; 2];
        let mut out = Vec::new();
        targets(&l, &mut cells, 0.5, 0.5, 120.0, &mut out);
        assert!((out[0] - 1.5).abs() < 1e-6);               // the middle: the four averaged
        targets(&l, &mut cells, 1.0, 0.0, 120.0, &mut out);
        assert_eq!(out, vec![1.0, 2.0]);                    // bottom right
        targets(&l, &mut cells, 0.3, 0.8, 120.0, &mut out);
        assert_eq!(out[1], 3.0);                            // a switch: the nearest corner's (top left)
        std::mem::forget(l);                                // (no effect behind it to free)
    }

    fn sine(f: f32, n: usize) -> Vec<f32> {
        (0..2 * n).map(|i| 8000.0 * (2.0 * std::f32::consts::PI * f * (i / 2) as f32 / SR).sin()).collect()
    }
    fn peak(x: &[f32]) -> f32 { x.iter().fold(0f32, |m, v| m.max(v.abs())) }

    // (the controls are process-wide: one test plays the whole story)
    #[test]
    fn the_pad_plays_every_effect() {
        let mut e = FxEngine::load(PROFILES).expect("profiles");
        let ids: Vec<String> = e.list().iter().map(|p| p.id.clone()).collect();
        eprintln!("effects: {ids:?}");
        assert_eq!(ids.len(), 27, "the 26 effects of the brief, and the stutter");
        let idx = |id: &str| ids.iter().position(|x| x == id).unwrap() as i32;
        // nothing chosen: as it is
        select(-1);
        let mut b = sine(440.0, 4096);
        let dry = b.clone();
        e.process(&mut b);
        assert_eq!(b, dry);
        // every effect, touched at the middle and the four corners of the pad: finite, not silent, bounded; released
        for (id, (x, y)) in ids.iter().flat_map(|id| [(0.5f32, 0.5f32), (0.0, 0.0), (1.0, 0.0), (0.0, 1.0), (1.0, 1.0)].map(|p| (id, p))) {
            select(idx(id));
            // half a second untouched first (what the listening ones hear before the finger)
            for _ in 0..11 {
                let mut b = sine(220.0, 1024);
                e.process(&mut b);
            }
            touch(x, y, true);
            let mut out = Vec::new();
            let mut changed = 0f32;
            for _ in 0..40 {
                let mut b = sine(220.0, 1024);
                let dry = b.clone();
                e.process(&mut b);
                changed = changed.max(b.iter().zip(&dry).fold(0f32, |m, (o, d)| m.max((o - d).abs())));
                out.extend_from_slice(&b);
            }
            // it does something to the sound (a hundredth of full scale at least), even at the bottom of the pad
            assert!(changed > 300.0, "{id} at {x},{y}: no change ({changed})");
            touch(x, y, false);
            for _ in 0..10 {
                let mut b = sine(220.0, 1024);
                e.process(&mut b);
                out.extend_from_slice(&b);
            }
            assert!(out.iter().all(|v| v.is_finite()), "{id} at {x},{y}: not finite");
            assert!(peak(&out) > 1000.0, "{id} at {x},{y}: silent");
            assert!(peak(&out) < 32768.0 * 3.0, "{id} at {x},{y}: runaway {}", peak(&out));
        }
        // the Moog filter closed (finger at the left, low): 5 kHz almost gone
        select(idx("faust.moog"));
        touch(0.0, 0.0, true);
        let mut b = sine(5000.0, 44100);
        e.process(&mut b);
        assert!(peak(&b[44100..]) < 1500.0, "moog: 5 kHz {}", peak(&b[44100..]));
        touch(0.0, 0.0, false);
        // the hall's tail rings on after another effect is chosen (spill-over), then stops
        select(idx("faust.zita"));
        touch(0.5, 1.0, true);
        let mut b = sine(300.0, 22050);
        e.process(&mut b);
        touch(0.5, 1.0, false);
        select(idx("faust.drive"));
        let mut silent = vec![0.0f32; 2 * 22050];
        e.process(&mut silent);
        assert!(peak(&silent) > 50.0, "the hall's tail stopped at the change");
        assert!(e.tail.is_some());
        // the beat repeat: touched, it repeats the slice before the next line (here at 120 bpm, a sixteenth)
        set_bpm(120.0);
        select(idx("cpp.beatrepeat"));
        touch(1.0, 0.0, true);
        let mut out = Vec::new();
        for k in 0..20 {
            // a click every 4410 frames, then nothing
            let mut b = vec![0.0f32; 2 * 2205];
            if k < 4 && k % 2 == 0 { b[0] = 20000.0; b[1] = 20000.0; }
            e.process(&mut b);
            out.extend_from_slice(&b);
        }
        touch(1.0, 0.0, false);
        let late = peak(&out[2 * 22050..]);
        eprintln!("beat repeat: after the clicks stopped, still {late}");
        // the granular texture: the finger alone follows the sound (silence in, silence out after its buffer);
        // HOLD freezes it (silence in, the grains go on)
        set_bpm(120.0);
        for held in [false, true] {
            select(-1);
            e.process(&mut vec![0.0f32; 2048]);
            select(idx("mi.texture"));
            hold(false);
            for _ in 0..43 { let mut b = sine(330.0, 1024); e.process(&mut b); }
            touch(0.5, 0.9, true);
            if held { hold(true); }
            for _ in 0..22 { let mut b = sine(330.0, 1024); e.process(&mut b); }
            let mut last = 0f32;
            for k in 0..130 {
                let mut b = vec![0.0f32; 2048];
                e.process(&mut b);
                if k >= 86 { last = last.max(peak(&b)); }
            }
            touch(0.5, 0.9, false);
            hold(false);
            eprintln!("texture, HOLD {held}: 2 to 3 s after the sound stopped, peak {last}");
            if held { assert!(last > 3000.0, "HOLD did not freeze the texture ({last})"); }
            else { assert!(last < 1000.0, "the texture did not follow the sound ({last})"); }
        }
        select(-1);
        // the stutter: touched, it plays the last slice again and again (a sine in, then silence in)
        set_bpm(120.0);
        select(idx("cpp.stutter"));
        for _ in 0..4 { let mut b = sine(300.0, 2205); e.process(&mut b); }
        touch(1.0, 0.2, true);
        let mut got = 0f32;
        for k in 0..30 {
            let mut b = if k < 2 { sine(300.0, 2205) } else { vec![0.0f32; 2 * 2205] };
            e.process(&mut b);
            if k >= 12 { got = got.max(peak(&b)); }
        }
        touch(1.0, 0.2, false);
        eprintln!("stutter: long after the clicks, still {got}");
        assert!(got > 5000.0, "the stutter did not repeat the slice ({got})");
        select(-1);
        // an effect held on (HOLD, finger lifted): the next one chosen takes over at once, where the pad is
        select(idx("faust.moog"));
        touch(0.1, 0.0, true);
        hold(true);
        for _ in 0..8 { let mut b = sine(300.0, 1024); e.process(&mut b); }
        touch(0.1, 0.0, false);
        select(idx("surge.filter"));
        let mut gap = 0f32;
        for _ in 0..40 {
            let mut b = sine(2000.0, 1024);
            let dry = b.clone();
            e.process(&mut b);
            gap = gap.max(b.iter().zip(&dry).fold(0f32, |m, (a, d)| m.max((a - d).abs())));
        }
        hold(false);
        eprintln!("held effect handed over: the next one changes the sound by up to {gap}");
        assert!(gap > 2000.0, "the next effect did not take over the held one ({gap})");
        select(-1);
        // the return to rest: at once puts the closed filter back open in the next block, "as the effect says" does not
        for (mode, fast) in [(0u8, false), (1u8, true)] {
            set_return_mode(mode);
            select(idx("faust.moog"));
            touch(0.0, 0.0, true);
            for _ in 0..30 { let mut b = sine(5000.0, 1024); e.process(&mut b); }
            touch(0.0, 0.0, false);
            let mut b = sine(5000.0, 1024);
            e.process(&mut b);
            let mut b = sine(5000.0, 1024);
            e.process(&mut b);
            let open = peak(&b[1024..]);
            eprintln!("return mode {mode}: 2 blocks after the finger lifts, a 5 kHz sine passes at {open}");
            if fast { assert!(open > 6000.0, "the return was not immediate ({open})"); }
            select(-1);
        }
        set_return_mode(0);
    }

    /// The ping-pong delay, alone through its C interface, on a steady tone: no click (a click is a jump far above what the
    /// tone itself does between two samples), with the time held, changed in one step, and slid.
    #[test]
    fn the_ping_pong_delay_does_not_click() {
        let id = CString::new("surge.delay").unwrap();
        let tone = |n: usize| 0.02 * (2.0 * std::f32::consts::PI * 220.0 * n as f32 / SR).sin();
        let run = |time_of: &dyn Fn(usize) -> f32, fb: f32, width: f32| -> f32 {
            unsafe {
                let f = fx_new(id.as_ptr());
                assert!(!f.is_null());
                fx_prepare(f, SR as f64, 64);
                fx_set_param(f, 1, fb);
                fx_set_param(f, 2, width);
                let (mut worst, mut p1, mut p2) = (0f32, 0f32, 0f32);
                let mut n = 0usize;
                for blk in 0..(SR as usize * 4 / 64) {
                    fx_set_param(f, 0, time_of(blk));
                    let il: Vec<f32> = (0..64).map(|k| tone(n + k)).collect();
                    let (mut ol, mut or) = (vec![0f32; 64], vec![0f32; 64]);
                    fx_process(f, il.as_ptr(), il.as_ptr(), ol.as_mut_ptr(), or.as_mut_ptr(), 64, 120.0, 0.0, 1);
                    for k in 0..64 {
                        let v = ol[k];
                        if n + k > SR as usize { worst = worst.max((v - 2.0 * p1 + p2).abs()); }
                        p2 = p1; p1 = v;
                    }
                    n += 64;
                }
                fx_free(f);
                worst
            }
        };
        let bound = 0.02 * (2.0 * std::f32::consts::PI * 220.0 / SR).powi(2);
        let held = run(&|_| 0.375, 0.9, 12.0);
        let stepped = run(&|b| if (b / 200) % 2 == 0 { 0.125 } else { 1.0 }, 0.9, 12.0);
        let slid = run(&|b| 0.2 + 0.4 * ((b as f32 * 0.02).sin() * 0.5 + 0.5), 0.9, 12.0);
        eprintln!("ping-pong: the tone's own second difference {bound:.5}; held {held:.5}, stepped {stepped:.5}, slid {slid:.5}");
        // the echoes pile up in resonance (up to 1/(1-0.9) = 10 times, so 100 in this measure) and a retime every 0.3 s
        // with this feedback crosses them: a click is orders of magnitude above (the previous delay, Surge's, did)
        assert!(held < bound * 150.0 && stepped < bound * 150.0 && slid < bound * 150.0);
    }

    #[test]
    fn the_bench_times_every_effect() {
        let r = bench(PROFILES, 0.3).expect("bench");
        for (id, pct) in &r { eprintln!("bench {id}: {pct:.2} %"); }
        assert_eq!(r.len(), 27);
        assert!(r.iter().all(|(_, p)| p.is_finite() && *p > 0.0 && *p < 1000.0));
    }

    /// Two tracks on the same effect: each its own instance, its own finger; a track with nothing passes as it is.
    #[test]
    fn tracks_have_their_own() {
        *ENGINE.lock().unwrap() = Some(FxBank::load(PROFILES).expect("profiles"));
        let ids: Vec<String> = bank().as_ref().unwrap().list().iter().map(|p| p.id.clone()).collect();
        let moog = ids.iter().position(|x| x == "faust.moog").unwrap() as i32;
        choose(1, moog);
        choose(3, moog);
        touch_on(1, 0.0, 0.0, true);          // track 1: the filter closed; track 3: not touched
        let (mut a, mut b, mut c) = (Vec::new(), Vec::new(), Vec::new());
        {
            let mut g = bank();
            let bk = g.as_mut().unwrap();
            for _ in 0..12 {
                a = sine(5000.0, 4410); bk.process(1, &mut a);
                b = sine(5000.0, 4410); bk.process(3, &mut b);
                c = sine(5000.0, 4410); bk.process(4, &mut c);
            }
            assert_eq!(bk.busy(), 2);
        }
        let dry = sine(5000.0, 4410);
        assert!(peak(&a) < 1500.0, "track 1 not filtered: {}", peak(&a));
        assert!(b.iter().zip(&dry).all(|(x, y)| (x - y).abs() < 1.0), "track 3 changed though untouched");
        assert_eq!(c, dry);
        touch_on(1, 0.0, 0.0, false);
        choose(1, -1);
        choose(3, -1);
        *ENGINE.lock().unwrap() = None;
    }

    #[test]
    fn a_quiet_leading_clock_leaves_its_tempo_to_the_app() {
        assert_eq!(fallback_bpm(132.5f64.to_bits(), true), Some(132.5));
        assert_eq!(fallback_bpm(132.5f64.to_bits(), false), None, "the setting off: the app's own tempo");
        assert_eq!(fallback_bpm(0, true), None, "nothing heard since");
        assert_eq!(fallback_bpm(900.0f64.to_bits(), true), None, "not a tempo");
    }

    #[test]
    fn tap_tempo() {
        // (taps 500 ms apart: 120 bpm) simulated through the internal store
        set_bpm(100.0);
        assert!((f(&BPM_INTERNAL) - 100.0).abs() < 1e-3);
    }
}

#[cfg(test)]
mod each_alone {
    use super::*;
    /// Each effect on its own through its C interface, at its parameters' defaults: finite for 3 s of a tone and
    /// 3 s of silence (a smoothed parameter starting from 0 once made the hall divide by zero).
    #[test]
    fn finite_alone() {
        let profiles: Vec<Profile> = serde_json::from_str(include_str!("../../app/src/main/assets/fx_profiles.json")).unwrap();
        for p in profiles {
            unsafe {
                let id = CString::new(p.id.clone()).unwrap();
                let h = fx_new(id.as_ptr());
                if h.is_null() { continue; }
                fx_prepare(h, 44100.0, 64);
                let mut il = [0f32; 64];
                let (mut ol, mut or) = ([0f32; 64], [0f32; 64]);
                for b in 0..4134 {
                    for k in 0..64 { il[k] = if b < 2067 { 0.3 * ((b * 64 + k) as f32 * 0.05).sin() } else { 0.0 }; }
                    fx_process(h, il.as_ptr(), il.as_ptr(), ol.as_mut_ptr(), or.as_mut_ptr(), 64, 120.0, b as f64 * 0.003, 1);
                    assert!(ol.iter().chain(&or).all(|v| v.is_finite() && v.abs() < 8.0), "{}: not finite or runaway at block {b}", p.id);
                }
                fx_free(h);
            }
        }
    }
}

#[cfg(test)]
mod clock_tests {
    use super::*;

    /// 120 BPM (24 ticks a beat: 20.833 ms each), handed over in bunches of 6 (as Android's USB MIDI): the tempo shown
    /// stays at 120, never jumps
    #[test]
    fn bunched_ticks_give_a_steady_tempo() {
        let mut c = ClockEst::default();
        let bpm = |p: Option<f64>| p.map(|p| 60e9 / (p * 24.0));
        let period = 60e9 / (120.0 * 24.0);
        let (mut early, mut settled) = (Vec::new(), Vec::new());
        let mut cur = None;
        for i in 0..24 * 16u64 {
            // ticks 0..5 all arrive at tick 5's time (+ a little jitter)
            let due = ((i / 6) * 6 + 5) as f64 * period + 1e9;
            if let Some(b) = bpm(c.tick(due as u64 + (i % 6) * 20_000)) { cur = Some(b) }
            if let Some(b) = cur { if i > 120 { settled.push(b) } else { early.push(b) } }
        }
        let range = |v: &Vec<f64>| v.iter().fold((f64::MAX, f64::MIN), |(a, b), &x| (a.min(x), b.max(x)));
        let (lo, hi) = range(&early);
        assert!(lo > 115.0 && hi < 125.0, "first beats: {lo} to {hi}");
        let (lo, hi) = range(&settled);
        assert!(lo > 119.0 && hi < 121.0, "then: {lo} to {hi}");
        // and a new tempo is followed within a couple of beats
        let p2 = 60e9 / (90.0 * 24.0);
        let t0 = 1e9 + 24.0 * 17.0 * period;
        for i in 0..24 * 4u64 { if let Some(b) = bpm(c.tick((t0 + i as f64 * p2) as u64)) { cur = Some(b) } }
        assert!((cur.unwrap() - 90.0).abs() < 1.0, "{cur:?}");
    }

    /// an effect alone, 120 BPM: `inp(k)` in (both sides), the finger down from `on` to `off` (frames)
    fn alone(id: &str, params: &[(&str, f32)], n: usize, on: usize, off: usize, inp: impl Fn(usize) -> f32) -> Vec<f32> {
        let c = CString::new(id).unwrap();
        let mut out = Vec::with_capacity(n);
        unsafe {
            let h = fx_new(c.as_ptr());
            assert!(!h.is_null());
            fx_prepare(h, 44100.0, 64);
            for (k, v) in params { fx_set_param(h, param_index(h, k), *v) }
            let mut k = 0;
            while k < n {
                if k == on { fx_on_touch(h, 1) }
                if k == off { fx_on_touch(h, 0) }
                let i: Vec<f32> = (k..k + 64).map(&inp).collect();
                let (mut l, mut r) = ([0f32; 64], [0f32; 64]);
                fx_process(h, i.as_ptr(), i.as_ptr(), l.as_mut_ptr(), r.as_mut_ptr(), 64, 120.0, k as f64 / 22050.0, 1);
                out.extend_from_slice(&l);
                k += 64;
            }
            fx_free(h);
        }
        out
    }
    fn rms(x: &[f32]) -> f32 { (x.iter().map(|v| v * v).sum::<f32>() / x.len() as f32).sqrt() }
    /// a sine whose pitch steps up each second (its zero crossings tell which second is heard)
    fn staircase(k: usize) -> f32 { let s = k / 44100; (2.0 * std::f32::consts::PI * (200 + 100 * s) as f32 * (k % 44100) as f32 / 44100.0).sin() * 0.5 }
    fn crossings(x: &[f32]) -> usize { x.windows(2).filter(|w| w[0] <= 0.0 && w[1] > 0.0).count() }

    #[test]
    fn a_held_repeat_stays_the_same() {
        for (id, p) in [("cpp.stutter", vec![("length", 0.25), ("gate", 1.0), ("ramp", 0.0)]), ("cpp.beatrepeat", vec![("length", 0.25), ("decay", 0.5), ("repeats", 4.0), ("filter", 0.0)])] {
            let on = 64 * 2067;            // 3 s
            let o = alone(id, &p, 64 * 13800, on, usize::MAX, staircase);
            let at = |s: usize| crossings(&o[s * 44100 + 11025..s * 44100 + 33075]);
            let first = at(4);
            for s in 5..19 { assert!((at(s) as i32 - first as i32).abs() <= 4, "{id}: second {s}: {} then {}", first, at(s)); }
            assert!(rms(&o[18 * 44100..19 * 44100]) > 0.09, "{id}: it goes on being heard");
        }
    }

    #[test]
    fn a_repeat_let_go_does_not_click() {
        let sine = |k: usize| (2.0 * std::f32::consts::PI * 100.0 * k as f32 / 44100.0).sin() * 0.5;
        for id in ["cpp.stutter", "cpp.beatrepeat"] {
            for off in 0..24 {
                let end = 64 * (2000 + off * 7);
                let o = alone(id, &[("length", 0.25)], end + 6400, 64 * 700, end, sine);
                let jump = o[44100..].windows(2).map(|w| (w[1] - w[0]).abs()).fold(0.0, f32::max);
                assert!(jump < 0.03, "{id} let go at {off}: a step of {jump}");
            }
        }
    }

    #[test]
    fn a_tape_held_slow_keeps_its_pitch() {
        let sine = |k: usize| (2.0 * std::f32::consts::PI * 800.0 * k as f32 / 44100.0).sin() * 0.5;
        let o = alone("cpp.tapestop", &[("fall", 0.3), ("depth", 0.4)], 64 * 13800, 64 * 690, usize::MAX, sine);
        let want = 800.0 * 2f32.powf(-0.4 * 4.3);
        for s in 3..19 { let f = crossings(&o[s * 44100..(s + 1) * 44100]) as f32; assert!((f - want).abs() < 6.0, "second {s}: {f} Hz, {want} asked"); }
        let jump = o[88200..].windows(2).map(|w| (w[1] - w[0]).abs()).fold(0.0, f32::max);
        assert!(jump < 0.03, "a step of {jump}");
        // stopped: silent, however long
        let o = alone("cpp.tapestop", &[("fall", 0.3), ("depth", 1.0)], 64 * 8300, 64 * 690, usize::MAX, sine);
        assert!(o[3 * 44100..].iter().all(|v| v.abs() < 1e-4));
    }

    #[test]
    fn the_compression_never_silences() {
        for speed in [0.1, 0.5, 0.9] { for comp in [0.2, 0.6, 1.0] {
            let o = alone("aw.bezicomp", &[("speed", speed), ("comp", comp), ("drywet", 1.0)], 44160, 0, usize::MAX, |k| (k as f32 * 0.03).sin() * 0.4);
            let r = rms(&o[22050..]);
            assert!(r > 0.08, "speed {speed} comp {comp}: {r}");
        } }
    }

    /// how much of `x` (after its first quarter) is not the sine `f`, in dB
    fn residue(x: &[f32], f: f64) -> f64 {
        let y: Vec<f64> = x[x.len() / 4..].iter().map(|v| *v as f64).collect();
        let w = 2.0 * std::f64::consts::PI * f / 44100.0;
        let k = 2.0 / y.len() as f64;
        let a: f64 = k * y.iter().enumerate().map(|(i, v)| v * (i as f64 * w).sin()).sum::<f64>();
        let b: f64 = k * y.iter().enumerate().map(|(i, v)| v * (i as f64 * w).cos()).sum::<f64>();
        let e: f64 = y.iter().enumerate().map(|(i, v)| (v - a * (i as f64 * w).sin() - b * (i as f64 * w).cos()).powi(2)).sum();
        10.0 * (e / y.iter().map(|v| v * v).sum::<f64>()).log10()
    }

    #[test]
    fn the_pitch_moves_a_note_and_nothing_else() {
        for semis in [-12.0f32, -5.0, 7.0, 12.0] {
            let sine = |k: usize| (2.0 * std::f64::consts::PI * 441.0 * k as f64 / 44100.0).sin() as f32 * 0.4;
            let o = alone("faust.pitch", &[("shift", semis)], 64 * 2000, usize::MAX, usize::MAX, sine);
            let db = residue(&o, 441.0 * 2f64.powf(semis as f64 / 12.0));
            assert!(db < -45.0, "{semis}: {db} dB");
        }
    }

    /// a loud chord-like sound through every distortion and resonator: about as loud as before
    #[test]
    fn no_effect_jumps_out() {
        let json = include_str!("../../app/src/main/assets/fx_profiles.json");
        let ids: Vec<String> = FxEngine::load(json).unwrap().list().iter().map(|p| p.id.clone()).collect();
        for id in ["faust.drive", "surge.shaper", "aw.derez2", "mi.crossmod", "mi.resonator", "surge.resonator", "faust.echo", "surge.delay"] {
            // (its own track's controls: the other tests use track 0)
            let i = ids.iter().position(|k| k == id).unwrap();
            let l = make_loaded(FxEngine::load(json).unwrap().list()[i].clone()).unwrap();
            let mut fx: Vec<Option<Loaded>> = (0..ids.len()).map(|_| None).collect();
            fx[i] = Some(l);
            let t = TRACKS - 1;
            let mut e = FxEngine::with(fx, t, false);
            select_on(t, i as i32);
            touch_on(t, 0.95, 0.95, true);
            let mut x: Vec<f32> = (0..6 * 44100).flat_map(|k| {
                let s = |f: f32| (2.0 * std::f32::consts::PI * f * (k as f32 / 44100.0)).sin();
                let v = (s(110.0) + s(220.0) + s(329.6) + 0.5 * s(1318.5)) * 2500.0;
                [v, v]
            }).collect();
            let p = |v: &[f32]| v.iter().map(|a| (*a as f64).powi(2)).sum::<f64>();
            let from = 4 * 88200;
            let dry = p(&x[from..]);
            for c in x.chunks_mut(512) { e.process(c); }
            let db = 10.0 * (p(&x[from..]) / dry).log10();
            touch_on(t, 0.5, 0.5, false);
            select_on(t, -1);
            assert!(db < 6.0, "{id}: +{db} dB");
        }
    }

    /// 0.99: a held effect sleeps after a long silence, and answers as before when the sound comes back
    #[test]
    fn a_silent_effect_sleeps_and_wakes() {
        let json = include_str!("../../app/src/main/assets/fx_profiles.json");
        let list: Vec<Profile> = FxEngine::load(json).unwrap().list().into_iter().cloned().collect();
        for id in ["faust.zita", "faust.echo", "surge.spring", "mi.resonator", "aw.kcosmos", "faust.moog"] {
            let i = list.iter().position(|p| p.id == id).unwrap();
            let t = TRACKS - 2;
            // two bursts, `gap` seconds apart: the second one's answer (as energy)
            let run = |gap: usize| {
                let mut fx: Vec<Option<Loaded>> = (0..list.len()).map(|_| None).collect();
                fx[i] = make_loaded(list[i].clone());
                let mut e = FxEngine::with(fx, t, false);
                select_on(t, i as i32);
                touch_on(t, 0.5, 0.3, true);
                let n = gap * 44100;
                let mut x = vec![0f32; 2 * (n + 44100)];
                for at in [0, n] { for k in 0..4000 {
                    let v = (2.0 * std::f32::consts::PI * 440.0 * k as f32 / 44100.0).sin() * 8000.0;
                    x[2 * (at + k)] = v; x[2 * (at + k) + 1] = v;
                } }
                let mut slept = 0;
                for c in x.chunks_mut(512) { e.process(c); slept = slept.max(e.active.as_ref().unwrap().still); }
                touch_on(t, 0.5, 0.5, false);
                select_on(t, -1);
                assert!(x.iter().all(|v| v.is_finite()));
                (x[2 * n..].iter().map(|v| (*v as f64).powi(2)).sum::<f64>().sqrt(), slept as f32 >= SLEEP_SECS * SR)
            };
            let (awake, s0) = run(3);
            let (woken, s1) = run(24);
            assert!(!s0 && s1, "{id}: slept {s0} {s1}");
            assert!((woken / awake - 1.0).abs() < 0.12, "{id}: {woken} against {awake}");
        }
    }
}
