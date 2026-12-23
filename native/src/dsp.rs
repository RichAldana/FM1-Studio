//! The mixer's two helpers:
//!  - [`DriftReader`]: the real FM-1's sound, captured on its own clock, read at the phone's. Instead of dropping or
//!    repeating blocks when the two clocks drift apart (clicks), it resamples continuously (a windowed sinc,
//!    [`SincTable`]; a cubic until 0.48, which blurred the highs: docs/AUDIT-son-latence.md) at a speed steered
//!    by how full its queue is, so the queue stays near a target (the latency) and nothing is ever cut; a queue that
//!    runs dry fades out, and fades back in once it is full enough again.
//!  - [`Limiter`]: a stereo-linked limiter at -1 dBFS (1.5 ms of look-ahead since 0.98) with a soft clip after it, so
//!    two loud sources summed never clip hard.

use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};

/// The limiter on the output and on the recorded mix (the settings' switch).
pub static LIMIT: AtomicBool = AtomicBool::new(true);

/// The mixer's balances (-1 left .. 1 right, 0 centre) and master (1: as is), f32 bits (the settings' Mixer page);
/// the sources' volumes come with each read (AudioIo).
pub static BAL_EMU: AtomicU32 = AtomicU32::new(0);
pub static BAL_EXT: AtomicU32 = AtomicU32::new(0);
/// the loops' strip (0.31)
pub static BAL_LOOP: AtomicU32 = AtomicU32::new(0);
pub static MASTER: AtomicU32 = AtomicU32::new(0x3f80_0000);

pub fn set_f(a: &AtomicU32, v: f32) {
    a.store(v.to_bits(), Ordering::Relaxed);
}
pub fn get_f(a: &AtomicU32) -> f32 {
    f32::from_bits(a.load(Ordering::Relaxed))
}

/// The EQs' gains in dB (-12 .. 12, f32 bits): source k (EQ_EMU, EQ_EXT, EQ_MASTER), band b (0 low, 1 mid, 2 high)
/// at EQ_DB[3 * k + b]. All 0: the EQ is off (not computed, nothing changed).
pub const EQ_EMU: usize = 0;
pub const EQ_EXT: usize = 1;
pub const EQ_MASTER: usize = 2;
/// the loop player's strip (loops.rs)
pub const EQ_LOOP: usize = 3;
/// each loop slot's own EQ: sources EQ_SLOT0 .. EQ_SLOT0 + 3 (before the slots are summed into the loops' strip)
pub const EQ_SLOT0: usize = 4;
/// the web radio's strip (radio.rs)
pub const EQ_RADIO: usize = 8;
pub static EQ_DB: [AtomicU32; 27] = [const { AtomicU32::new(0) }; 27];
/// the bands: a low shelf, a bell, a high shelf (Hz), and the bell's Q
pub const EQ_FREQ: [f32; 3] = [150.0, 1000.0, 6000.0];
const EQ_Q: f32 = 0.7;
const FS: f32 = 44100.0;

pub fn eq_db(source: usize) -> [f32; 3] {
    [get_f(&EQ_DB[3 * source]), get_f(&EQ_DB[3 * source + 1]), get_f(&EQ_DB[3 * source + 2])]
}

/// One biquad (RBJ's cookbook), stereo, transposed direct form II.
#[derive(Clone, Copy, Default)]
struct Biquad {
    b0: f32,
    b1: f32,
    b2: f32,
    a1: f32,
    a2: f32,
    z: [[f32; 2]; 2],
}

impl Biquad {
    /// kind 0 low shelf, 1 bell, 2 high shelf; the state is kept (a gain moved while it plays: no click)
    fn set(&mut self, kind: usize, f0: f32, db: f32) {
        let a = 10f32.powf(db / 40.0);
        let w = 2.0 * std::f32::consts::PI * f0 / FS;
        let (sn, cs) = w.sin_cos();
        let (b0, b1, b2, a0, a1, a2);
        if kind == 1 {
            let al = sn / (2.0 * EQ_Q);
            b0 = 1.0 + al * a;
            b1 = -2.0 * cs;
            b2 = 1.0 - al * a;
            a0 = 1.0 + al / a;
            a1 = -2.0 * cs;
            a2 = 1.0 - al / a;
        } else {
            let al = sn / 2.0 * std::f32::consts::SQRT_2; // shelf slope 1
            let k = 2.0 * a.sqrt() * al;
            let s = if kind == 0 { 1.0 } else { -1.0 };
            b0 = a * ((a + 1.0) - s * (a - 1.0) * cs + k);
            b1 = s * 2.0 * a * ((a - 1.0) - s * (a + 1.0) * cs);
            b2 = a * ((a + 1.0) - s * (a - 1.0) * cs - k);
            a0 = (a + 1.0) + s * (a - 1.0) * cs + k;
            a1 = -s * 2.0 * ((a - 1.0) + s * (a + 1.0) * cs);
            a2 = (a + 1.0) + s * (a - 1.0) * cs - k;
        }
        self.b0 = b0 / a0;
        self.b1 = b1 / a0;
        self.b2 = b2 / a0;
        self.a1 = a1 / a0;
        self.a2 = a2 / a0;
    }

    #[inline]
    fn run(&mut self, x: f32, c: usize) -> f32 {
        let y = self.b0 * x + self.z[c][0];
        self.z[c][0] = self.b1 * x - self.a1 * y + self.z[c][1];
        self.z[c][1] = self.b2 * x - self.a2 * y;
        y
    }
}

/// Three bands on a stereo signal (interleaved): low shelf, bell, high shelf.
#[derive(Clone, Copy, Default)]
pub struct Eq3 {
    b: [Biquad; 3],
    db: [f32; 3],
    on: bool,
}

impl Eq3 {
    pub fn set(&mut self, db: [f32; 3]) {
        if db == self.db {
            return;
        }
        let was = self.on;
        self.db = db;
        self.on = db.iter().any(|g| g.abs() > 0.01);
        for k in 0..3 {
            self.b[k].set(k, EQ_FREQ[k], db[k].clamp(-12.0, 12.0));
            if !was {
                self.b[k].z = [[0.0; 2]; 2];
            }
        }
    }

    pub fn process(&mut self, x: &mut [f32]) {
        if !self.on {
            return;
        }
        for (i, v) in x.iter_mut().enumerate() {
            let c = i & 1;
            let y = self.b[0].run(*v, c);
            let y = self.b[1].run(y, c);
            *v = self.b[2].run(y, c);
        }
    }
}

/// A stereo source's gains, left and right: its volume [g], its balance [bal] (centre: both at g; to one side, the
/// other channel down, to silence at the end: a balance, not a pan, so a stereo source keeps its own picture) and
/// [master].
pub fn lr(g: f32, bal: f32, master: f32) -> [f32; 2] {
    let b = bal.clamp(-1.0, 1.0);
    [g * master * (1.0 - b.max(0.0)), g * master * (1.0 + b.min(0.0))]
}

/// half the taps of the streaming resamplers' windowed sinc (32 taps): the frames needed before and after a position
pub const SINC_K: usize = 16;
const SINC_P: usize = 512;

/// A windowed sinc (32 taps, Blackman) for resampling a stream at any ratio, from a table of 512 phases (linear
/// between them): what loops::resample does at loading, here one output frame at a time. Built once (off the audio
/// thread); [`weights`](Self::weights) gives the 32 weights for a position `frac` (0..1) past a frame `c`: tap j is
/// frame c - SINC_K + 1 + j. Measured on a computer (docs/AUDIT-son-latence.md): under -80 dB up to 18 kHz.
pub struct SincTable {
    t: Vec<f32>,
}

impl SincTable {
    /// [fc]: the cutoff against the input's Nyquist (0.95 for the same rate; times out/in when going down)
    pub fn new(fc: f64) -> SincTable {
        let taps = 2 * SINC_K;
        let mut t = vec![0f32; (SINC_P + 1) * taps];
        for p in 0..=SINC_P {
            let frac = p as f64 / SINC_P as f64;
            let row = &mut t[p * taps..(p + 1) * taps];
            let mut sum = 0.0;
            let mut v = [0f64; 2 * SINC_K];
            for (j, w) in v.iter_mut().enumerate() {
                let d = frac + (SINC_K as f64 - 1.0) - j as f64;
                *w = if d.abs() >= SINC_K as f64 { 0.0 } else {
                    let s = if d == 0.0 { 1.0 } else { (std::f64::consts::PI * fc * d).sin() / (std::f64::consts::PI * fc * d) };
                    let wp = d / SINC_K as f64;
                    s * (0.42 + 0.5 * (std::f64::consts::PI * wp).cos() + 0.08 * (2.0 * std::f64::consts::PI * wp).cos())
                };
                sum += *w;
            }
            for (j, w) in row.iter_mut().enumerate() { *w = if sum != 0.0 { (v[j] / sum) as f32 } else { 0.0 }; }
        }
        SincTable { t }
    }

    #[inline]
    pub fn weights(&self, frac: f64, w: &mut [f32; 2 * SINC_K]) {
        let taps = 2 * SINC_K;
        let fp = frac.clamp(0.0, 1.0) * SINC_P as f64;
        let p = (fp as usize).min(SINC_P - 1);
        let a = (fp - p as f64) as f32;
        let r0 = &self.t[p * taps..(p + 1) * taps];
        let r1 = &self.t[(p + 1) * taps..(p + 2) * taps];
        for j in 0..taps { w[j] = r0[j] + a * (r1[j] - r0[j]); }
    }

    /// The stereo frame at `frac` (0..1) past the 16th of the 32 frames `x`: weights and sums in one go, eight at a
    /// time (fixed sizes: the processor does each eight together).
    #[inline]
    pub fn read(&self, frac: f32, x: &[i16; 4 * SINC_K]) -> (f32, f32) {
        const T: usize = 2 * SINC_K;
        let fp = frac.clamp(0.0, 1.0) * SINC_P as f32;
        let p = (fp as usize).min(SINC_P - 1);
        let a = fp - p as f32;
        let r: &[f32; 2 * T] = self.t[p * T..(p + 2) * T].try_into().unwrap();
        let (mut l, mut q) = ([0f32; 8], [0f32; 8]);
        for g in 0..T / 8 {
            for j in 0..8 {
                let k = 8 * g + j;
                let w = r[k] + a * (r[T + k] - r[k]);
                l[j] += w * x[2 * k] as f32;
                q[j] += w * x[2 * k + 1] as f32;
            }
        }
        (l.iter().sum(), q.iter().sum())
    }
}

/// how far the reading speed may move from 1 (0.3 %: 5 cents, beyond any crystal's drift; transients only)
const MAX_DEV: f64 = 0.003;
/// frames of fade when the queue runs dry or starts again
const FADE: usize = 128;

pub struct DriftReader {
    /// frames still to read, interleaved stereo, with SINC_K - 1 frames of history before `pos`
    buf: Vec<f32>,
    sinc: SincTable,
    pos: f64,
    /// the queue's fill, smoothed (frames)
    fill: f64,
    /// the slow part of the speed correction: the clocks' own drift once settled
    pub integ: f64,
    /// playing (else waiting for the queue to fill up to the target)
    primed: bool,
    /// the fade-in's progress (FADE: done)
    fade_in: usize,
    last: [f32; 2],
    /// the speed used for the last block (for the screen)
    pub speed: f64,
    pub underruns: u64,
    pub skips: u64,
    /// the queue's target learned from the USB's own unevenness ([`read_adaptive`](Self::read_adaptive)), in frames:
    /// 0 while learning; then held (it only grows, after a dry queue)
    pub learned: f64,
    /// while learning: frames read since it started, and the fewest frames left after a read (above the extra delay)
    learn_frames: u64,
    learn_min: f64,
    /// the queue is to go down to its new target at once (learning just ended), and the crossfade that hides the jump:
    /// from `hold` (the last frame played before it) to the queue's sound, over FADE frames
    drop_pending: bool,
    xfade: usize,
    hold: [f32; 2],
    /// frames waited, dry, for the queue to fill: past a second it is a new start (the FM-1 unplugged and back, the
    /// capture opened again), learned afresh
    waited: u64,
}

/// How long the queue is watched before its target is set (frames: 6 s).
const LEARN_FRAMES: u64 = 6 * 44_100;
/// What a dry queue adds to the learned target (frames: 3 ms).
const DRY_STEP: f64 = 132.0;

impl Default for DriftReader {
    fn default() -> Self {
        DriftReader { buf: vec![0.0; 2 * (SINC_K - 1)], pos: (SINC_K - 1) as f64, sinc: SincTable::new(0.95), fill: 0.0, integ: 0.0, primed: false, fade_in: FADE, last: [0.0; 2], speed: 1.0, underruns: 0, skips: 0,
                      learned: 0.0, learn_frames: 0, learn_min: f64::MAX, drop_pending: false, xfade: FADE, hold: [0.0; 2], waited: 0 }
    }
}

impl DriftReader {
    fn frames_ready(&self) -> f64 {
        (self.buf.len() / 2) as f64 - self.pos
    }

    /// Fill `out` (stereo interleaved) from `q` (the capture queue: stereo i16 at the same nominal rate), keeping
    /// about `target` frames queued. Returns the frames that came from the queue (the rest: silence or a fade).
    pub fn read(&mut self, q: &mut VecDeque<i16>, out: &mut [f32], target: usize) -> usize {
        let n = out.len() / 2;
        let target = target.max(32) as f64;
        let have = (q.len() / 2) as f64 + self.frames_ready();
        self.fill = if self.fill == 0.0 { have } else { self.fill * 0.98 + have * 0.02 };   // (~0.3 s: USB comes in bursts)

        if !self.primed {
            if have < target {
                out.iter_mut().for_each(|v| *v = 0.0);
                self.waited += n as u64;
                return 0;
            }
            if self.waited > 44_100 { self.relearn(); }
            self.waited = 0;
            // start: drop what is beyond the target (an old backlog), then fade in
            let extra = (have - target) as usize;
            let drop = extra.min(q.len() / 2);
            q.drain(..drop * 2);
            self.buf = vec![0.0; 2 * (SINC_K - 1)];
            self.pos = (SINC_K - 1) as f64;
            self.fill = target;
            self.integ = 0.0;
            self.primed = true;
            self.fade_in = 0;
        } else if have > target * 4.0 + 4410.0 {
            // far too much (the app was stalled): back to the target in one go, faded in
            let drop = ((have - target) as usize).min(q.len() / 2);
            q.drain(..drop * 2);
            self.fill = target;
            self.integ = 0.0;
            self.fade_in = 0;
            self.skips += 1;
        }

        if self.drop_pending {
            // the learned target is shorter: the extra goes at once (steered down, it would take seconds a few cents
            // sharp), the jump hidden by a short crossfade from the last frame played
            self.drop_pending = false;
            let extra = have - target;
            if extra > 64.0 {
                let drop = (extra as usize).min(q.len() / 2);
                q.drain(..drop * 2);
                self.fill = target;
                self.xfade = 0;
                self.hold = self.last;
            }
        }

        // the speed: proportional to how far the smoothed fill is from the target, plus a slow integral
        // (P: 0.2 % for a queue twice its target; I: settles the clocks' drift over ~10 s, at most 0.1 %)
        let err = (self.fill - target) / target;
        self.integ = (self.integ + err * 0.002 / 1700.0).clamp(-0.001, 0.001);
        let step = 1.0 + (err * 0.002 + self.integ).clamp(-MAX_DEV, MAX_DEV);
        self.speed = step;

        let mut got = 0;
        let mut w = [0f32; 2 * SINC_K];
        for f in 0..n {
            // frames floor(pos) - SINC_K + 1 .. floor(pos) + SINC_K needed
            while (self.pos as usize) + SINC_K >= self.buf.len() / 2 {
                if q.len() < 2 {
                    break;
                }
                let l = q.pop_front().unwrap() as f32;
                let r = q.pop_front().unwrap() as f32;
                self.buf.push(l);
                self.buf.push(r);
            }
            if (self.pos as usize) + SINC_K >= self.buf.len() / 2 {
                // dry: fade the last value out over the rest of the block, then wait to be full again
                let left = n - f;
                for k in 0..left {
                    let g = 1.0 - (k as f32 + 1.0) / (left.min(FADE) as f32).max(1.0);
                    let g = g.max(0.0);
                    out[2 * (f + k)] = self.last[0] * g;
                    out[2 * (f + k) + 1] = self.last[1] * g;
                }
                self.last = [0.0; 2];
                self.primed = false;
                self.underruns += 1;
                break;
            }
            let i = self.pos as usize;
            self.sinc.weights(self.pos - i as f64, &mut w);
            let mut g = 1.0f32;
            if self.fade_in < FADE {
                g = self.fade_in as f32 / FADE as f32;
                self.fade_in += 1;
            }
            let base = (i + 1 - SINC_K) * 2;
            let (mut l, mut r) = (0f32, 0f32);
            for j in 0..2 * SINC_K {
                l += self.buf[base + 2 * j] * w[j];
                r += self.buf[base + 2 * j + 1] * w[j];
            }
            let (mut l, mut r) = (l, r);
            if self.xfade < FADE {
                let k = self.xfade as f32 / FADE as f32;
                l = l * k + self.hold[0] * (1.0 - k);
                r = r * k + self.hold[1] * (1.0 - k);
                self.xfade += 1;
            }
            for (c, v) in [l * g, r * g].into_iter().enumerate() {
                out[2 * f + c] = v;
                self.last[c] = v;
            }
            self.pos += step;
            got += 1;
        }
        // keep SINC_K - 1 frames of history before pos
        let keep_from = (self.pos as usize).saturating_sub(SINC_K - 1);
        if keep_from > 0 {
            self.buf.drain(..keep_from * 2);
            self.pos -= keep_from as f64;
        }
        got
    }

    /// As [`read`](Self::read), with a target it learns: for its first 6 s it keeps `cap` frames queued (the latency
    /// setting) and watches how low the queue falls between two arrivals from USB; then it keeps only that fall plus
    /// `margin` (at least `floor`, at most `cap`), and holds it. A dry queue puts 3 ms back for good. `extra` (the
    /// alignment of the two FM-1s) is added on top and never learned away.
    pub fn read_adaptive(&mut self, q: &mut VecDeque<i16>, out: &mut [f32], cap: usize, extra: usize, margin: usize, floor: usize) -> usize {
        let n = out.len() / 2;
        let cap = cap.max(floor) as f64;
        let target = if self.learned > 0.0 { self.learned.min(cap) } else { cap };
        let dry = self.underruns;
        let got = self.read(q, out, (target + extra as f64) as usize);
        if self.underruns != dry {
            // ran dry: more room from now on (and learning, if it was, ends here with what it has)
            self.learned = (if self.learned > 0.0 { self.learned } else { cap }) + DRY_STEP;
            self.learn_frames = LEARN_FRAMES;
            return got;
        }
        if self.learned == 0.0 && self.primed {
            let left = self.latency_frames(q) - extra as f64;
            self.learn_min = self.learn_min.min(left);
            self.learn_frames += n as u64;
            if self.learn_frames >= LEARN_FRAMES {
                // what was never needed of the cap: the fall below it is how uneven the USB is
                let fall = (cap - self.learn_min).max(0.0);
                self.learned = (fall + margin as f64).clamp(floor as f64, cap);
                self.drop_pending = true;
            }
        }
        got
    }

    /// The target in use (frames, without the extra delay): learned, or the cap while learning.
    pub fn target_now(&self, cap: usize) -> f64 { if self.learned > 0.0 { self.learned.min(cap as f64) } else { cap as f64 } }

    /// Learn again from the start (the latency setting changed, a new FM-1).
    pub fn relearn(&mut self) { self.learned = 0.0; self.learn_frames = 0; self.learn_min = f64::MAX; }

    /// queued and buffered frames (for the screen)
    pub fn latency_frames(&self, q: &VecDeque<i16>) -> f64 {
        (q.len() / 2) as f64 + self.frames_ready()
    }
}

/// A sample at the 16-bit scale made a 16-bit one, with TPDF dither (two uniform noises of one step each, summed) when
/// it falls between two steps: the quietest sounds (a reverb's tail, a fade) then keep no distortion, only a constant
/// hiss far under hearing (docs/AUDIT-son-latence.md). A sample already on a step (a source played as it comes, or
/// silence, or within a sixteenth of a step: a computation's rounding) is kept as it is. `rng`: the caller's state (xorshift32, never 0).
#[inline]
pub fn to_i16_dithered(v: f32, rng: &mut u32) -> i16 {
    // (on a step, or a computation's rounding away from it: a constant through a resampler)
    let r = v.round();
    if (v - r).abs() < 0.0625 { return r.clamp(-32768.0, 32767.0) as i16; }
    let mut s = *rng;
    s ^= s << 13; s ^= s >> 17; s ^= s << 5;
    *rng = s;
    let a = (s & 0xffff) as f32 * (1.0 / 65536.0);
    let b = (s >> 16) as f32 * (1.0 / 65536.0);
    (v + a - b).round().clamp(-32768.0, 32767.0) as i16
}

/// A stereo-linked limiter at -1 dBFS, then a soft clip over the last 10 %: samples at the 16-bit scale (full scale
/// 32768). 0.98: it hears each peak [`LOOK`] frames (1.5 ms) before it plays, comes down smoothly to it, and stays down
/// 15 ms after it: the gain no longer follows a bass's own wave (which bent it: -24 dB of distortion at 50 Hz).
pub struct Limiter {
    gain: f32,
    /// the sound waiting, stereo
    wait: Vec<f32>,
    at: usize,
    /// the lowest gain asked over the last LOOK + HOLD frames: a queue of (frame, gain), gains going up
    asked: std::collections::VecDeque<(u64, f32)>,
    n: u64,
    /// that gain with its slow way up, and its mean over LOOK frames (the smooth way down)
    env: f32,
    past: Vec<f32>,
    sum: f64,
}

/// the limiter's delay, in frames
pub const LOOK: usize = 64;
const HOLD: usize = 662;
/// the way back up: 80 ms
const RISE: f32 = 1.0 / (0.08 * 44_100.0);

impl Default for Limiter {
    fn default() -> Self {
        Limiter { gain: 1.0, wait: vec![0.0; 2 * LOOK], at: 0, asked: std::collections::VecDeque::with_capacity(LOOK + HOLD + 2), n: 0,
            env: 1.0, past: vec![1.0; LOOK], sum: LOOK as f64 }
    }
}

const FULL: f32 = 32768.0;
const THRESH: f32 = 0.891 * FULL; // -1 dBFS
const KNEE: f32 = 0.9 * FULL;

pub fn soft_clip(x: f32) -> f32 {
    let a = x.abs();
    if a <= KNEE {
        return x;
    }
    let room = FULL - KNEE;
    let y = KNEE + room * ((a - KNEE) / room).tanh();
    y.copysign(x)
}

impl Limiter {
    /// in place, stereo interleaved
    pub fn process(&mut self, s: &mut [f32]) {
        for f in s.chunks_exact_mut(2) {
            let peak = f[0].abs().max(f[1].abs());
            let want = if peak > THRESH { THRESH / peak } else { 1.0 };
            while self.asked.back().is_some_and(|b| b.1 >= want) { self.asked.pop_back(); }
            self.asked.push_back((self.n, want));
            while self.asked.front().is_some_and(|b| b.0 + (LOOK + HOLD) as u64 <= self.n) { self.asked.pop_front(); }
            self.n += 1;
            let low = self.asked.front().map_or(1.0, |b| b.1);
            self.env = if low < self.env { low } else { self.env + (low - self.env) * RISE };
            if low >= 1.0 && self.env > 0.9999 { self.env = 1.0; }
            // the mean of the last LOOK values: each is at most what the frame coming out needs
            self.sum += self.env as f64 - self.past[self.at] as f64;
            self.past[self.at] = self.env;
            self.gain = (self.sum / LOOK as f64) as f32;
            let k = 2 * self.at;
            let (l, r) = (self.wait[k], self.wait[k + 1]);
            self.wait[k] = f[0];
            self.wait[k + 1] = f[1];
            self.at = (self.at + 1) % LOOK;
            f[0] = soft_clip(l * self.gain);
            f[1] = soft_clip(r * self.gain);
        }
    }

    /// nothing waiting, no reduction (the switch turned off: what waited must not come out when it is turned on again)
    pub fn clear(&mut self) {
        if self.n == 0 { return; }
        self.wait.fill(0.0);
        self.past.fill(1.0);
        self.asked.clear();
        (self.n, self.at, self.env, self.gain, self.sum) = (0, 0, 1.0, 1.0, LOOK as f64);
    }

    pub fn reduction_db(&self) -> f32 {
        20.0 * self.gain.log10()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// the gain (dB) a stereo sine at [f] Hz comes out with
    fn gain_at(eq: &mut Eq3, f: f32) -> f32 {
        let n = 44100;
        let mut x: Vec<f32> = (0..2 * n).map(|i| (2.0 * std::f32::consts::PI * f * (i / 2) as f32 / 44100.0).sin()).collect();
        eq.process(&mut x);
        let tail = &x[n..];   // past the start
        let peak = tail.iter().fold(0f32, |m, v| m.max(v.abs()));
        20.0 * peak.log10()
    }

    #[test]
    fn eq_bands_lift_their_own_range() {
        let mut eq = Eq3::default();
        eq.set([0.0, 0.0, 0.0]);
        assert!(gain_at(&mut eq, 1000.0).abs() < 0.01, "flat: as is");
        let mut eq = Eq3::default();
        eq.set([12.0, 0.0, 0.0]);
        let (lo, hi) = (gain_at(&mut eq, 40.0), gain_at(&mut eq, 8000.0));
        assert!((lo - 12.0).abs() < 0.5 && hi.abs() < 0.3, "low shelf: {lo} dB at 40 Hz, {hi} at 8 kHz");
        let mut eq = Eq3::default();
        eq.set([0.0, -12.0, 0.0]);
        let (mid, lo) = (gain_at(&mut eq, 1000.0), gain_at(&mut eq, 50.0));
        assert!((mid + 12.0).abs() < 0.3 && lo.abs() < 0.5, "bell: {mid} dB at 1 kHz, {lo} at 50 Hz");
        let mut eq = Eq3::default();
        eq.set([0.0, 0.0, 6.0]);
        let (hi, lo) = (gain_at(&mut eq, 16000.0), gain_at(&mut eq, 100.0));
        assert!((hi - 6.0).abs() < 0.5 && lo.abs() < 0.2, "high shelf: {hi} dB at 16 kHz, {lo} at 100 Hz");
    }

    #[test]
    fn dither_keeps_exact_samples_and_breaks_up_the_quiet_ones() {
        let mut r = 0x1234_5678u32;
        assert_eq!(to_i16_dithered(5000.0, &mut r), 5000);
        assert_eq!(to_i16_dithered(0.0, &mut r), 0);
        assert_eq!(to_i16_dithered(1e9, &mut r), 32767);
        // a sample a quarter step above 10: 10 or 11 (or 9), 10.25 on average
        let n = 100_000;
        let mut sum = 0i64;
        for _ in 0..n {
            let v = to_i16_dithered(10.25, &mut r);
            assert!((9..=11).contains(&v));
            sum += v as i64;
        }
        let avg = sum as f64 / n as f64;
        assert!((avg - 10.25).abs() < 0.01, "on average where it was: {avg}");
    }

    #[test]
    fn balance_keeps_the_centre_and_fades_one_side() {
        assert_eq!(lr(0.8, 0.0, 1.0), [0.8, 0.8]);
        assert_eq!(lr(1.0, 0.5, 1.0), [0.5, 1.0]);
        assert_eq!(lr(1.0, -1.0, 0.5), [0.5, 0.0]);
        assert_eq!(lr(1.0, 3.0, 1.0), [0.0, 1.0]);
    }

    /// a 44.1 kHz producer at `ppm` off the consumer's clock, delivering in bursts of `burst` frames
    fn run(ppm: f64, burst: usize, target: usize, seconds: f64) -> (DriftReader, Vec<f32>, VecDeque<i16>, f64) { run_f(ppm, burst, target, seconds, 440.0) }

    fn run_f(ppm: f64, burst: usize, target: usize, seconds: f64, tone: f64) -> (DriftReader, Vec<f32>, VecDeque<i16>, f64) {
        let mut q: VecDeque<i16> = VecDeque::new();
        let mut d = DriftReader::default();
        let mut all = Vec::new();
        let block = 256;
        let mut produced = 0.0f64;
        let mut phase = 0u64;
        let blocks = (seconds * 44100.0 / block as f64) as usize;
        let (mut sum, mut cnt) = (0.0, 0);
        for b in 0..blocks {
            produced += block as f64 * (1.0 + ppm * 1e-6);
            while produced >= burst as f64 {
                for _ in 0..burst {
                    let v = ((phase as f64 * 2.0 * std::f64::consts::PI * tone / 44100.0).sin() * 10000.0).round() as i16;
                    q.push_back(v);
                    q.push_back(v);
                    phase += 1;
                }
                produced -= burst as f64;
            }
            let mut out = vec![0f32; block * 2];
            d.read(&mut q, &mut out, target);
            if b > blocks / 2 { sum += d.speed; cnt += 1; }
            all.extend_from_slice(&out);
        }
        (d, all, q, sum / cnt as f64)
    }

    /// Non-regression of the single plugged FM-1 (multi-sources, step 1a): a simulated FM-1 stream (bursts of an uneven
    /// size, a slightly fast clock) read the way the engine reads `ext_reader` (read_adaptive, normal and low latency).
    /// The output's fingerprint is pinned: whatever multi-sources adds, with one FM-1 these bits must not change.
    /// (If this fails on purpose, because the single-FM-1 path was changed on purpose, say so and re-pin.)
    #[test]
    fn single_fm1_stream_is_bit_identical() {
        fn fingerprint(low: bool) -> u64 {
            let mut q: VecDeque<i16> = VecDeque::new();
            let mut d = DriftReader::default();
            let (cap, extra) = (2646usize, 0usize);
            let (margin, floor) = if low { (88usize, 176usize) } else { (264, 352) };
            let mut h: u64 = 0xcbf29ce484222325;
            let mut phase = 0u64;
            let mut produced = 0.0f64;
            for b in 0..1500 {
                produced += 256.0 * (1.0 + 120e-6);
                let burst = 88 + (b % 3) * 44;
                while produced >= burst as f64 {
                    for _ in 0..burst {
                        let v = ((phase as f64 * 2.0 * std::f64::consts::PI * 440.0 / 44100.0).sin() * 10000.0).round() as i16;
                        q.push_back(v); q.push_back(v.wrapping_neg() / 2); phase += 1;
                    }
                    produced -= burst as f64;
                }
                let mut out = vec![0f32; 512];
                d.read_adaptive(&mut q, &mut out, cap, extra, margin, floor);
                for v in out { h = (h ^ v.to_bits() as u64).wrapping_mul(0x100000001b3); }
            }
            h ^ d.underruns as u64
        }
        eprintln!("fingerprints: {:#x} {:#x}", fingerprint(false), fingerprint(true));
        assert_eq!(fingerprint(false), 0x800b5210c692cdd7, "normal latency");
        assert_eq!(fingerprint(true), 0xf61b27ca79ebfed, "low latency");
    }

    #[test]
    fn follows_a_faster_producer_without_clicks() {
        // the FM-1's clock 300 ppm fast (far beyond a real crystal), USB bursts of 8 ms
        let (d, out, q, avg) = run(300.0, 353, 1100, 60.0);
        assert_eq!(d.underruns, 0, "no dry queue");
        assert_eq!(d.skips, 0, "no jump");
        let lat = q.len() / 2;
        assert!((lat as i64 - 1100).abs() < 500, "the queue held near its target: {lat} frames");
        assert!((avg - 1.0003).abs() < 0.0001, "reading 300 ppm faster on average: {avg}");
        // no click: after the start, the 440 Hz sine never jumps more than a sine's step (+ margin)
        let max_step = 2.0 * std::f32::consts::PI * 440.0 / 44100.0 * 10000.0 * 1.3;
        let mut worst = 0f32;
        for i in (2 * 44100)..(out.len() / 2 - 1) {
            worst = worst.max((out[2 * i + 2] - out[2 * i]).abs());
        }
        assert!(worst < max_step, "largest step {worst} (a sine's: {max_step})");
    }

    #[test]
    fn follows_a_slower_producer() {
        let (d, _, q, avg) = run(-300.0, 353, 1100, 60.0);
        assert_eq!(d.underruns, 0);
        assert!((avg - 0.9997).abs() < 0.0001, "reading 300 ppm slower on average: {avg}");
        assert!(((q.len() / 2) as i64 - 1100).abs() < 500);
    }

    #[test]
    fn learns_a_short_target_from_steady_usb_and_keeps_the_alignment_on_top() {
        // 2 ms packets, arriving evenly; 60 ms cap (the normal setting), 10 ms of alignment on top
        let mut q: VecDeque<i16> = VecDeque::new();
        let mut d = DriftReader::default();
        let (block, burst) = (128usize, 88usize);
        let mut produced = 0.0f64;
        let (mut phase, mut lat) = (0u64, Vec::new());
        for b in 0..(20 * 44_100 / block) {
            produced += block as f64;
            while produced >= burst as f64 {
                for _ in 0..burst { let v = ((phase as f64 * 0.06).sin() * 8000.0) as i16; q.push_back(v); q.push_back(v); phase += 1; }
                produced -= burst as f64;
            }
            let mut out = vec![0f32; 2 * block];
            d.read_adaptive(&mut q, &mut out, 2646, 441, 88, 176);
            if b > 18 * 44_100 / block { lat.push(d.latency_frames(&q)); }
        }
        assert_eq!(d.underruns, 0);
        eprintln!("learned {:.0} frames ({:.1} ms)", d.learned, d.learned / 44.1);
        assert!(d.learned > 0.0 && d.learned < 800.0, "learned well under the 60 ms cap: {} frames", d.learned);
        let avg = lat.iter().sum::<f64>() / lat.len() as f64;
        assert!((avg - (d.learned + 441.0)).abs() < 300.0, "the queue went to it, the alignment on top: {avg} vs {}", d.learned + 441.0);
    }

    #[test]
    fn a_dry_queue_after_learning_gives_room_back() {
        let mut d = DriftReader::default();
        d.learned = 300.0;
        d.learn_frames = LEARN_FRAMES;
        let mut q: VecDeque<i16> = (0..2000).flat_map(|_| [1000i16, 1000]).collect();
        let mut out = vec![0f32; 512];
        for _ in 0..30 { d.read_adaptive(&mut q, &mut out, 2646, 0, 88, 176); }
        assert!(d.underruns >= 1);
        assert!((d.learned - 432.0).abs() < 1.0, "3 ms more: {}", d.learned);
    }

    #[test]
    fn a_dry_queue_fades_out_then_back_in() {
        let mut d = DriftReader::default();
        let mut q: VecDeque<i16> = (0..2000).flat_map(|_| [8000i16, 8000]).collect();
        let mut out = vec![0f32; 512];
        // primes (2000 >= 1000), plays
        assert_eq!(d.read(&mut q, &mut out, 1000), 256);
        assert!(out[0] == 0.0 && out[510] > 7000.0, "faded in from 0");
        // runs dry in the middle of a block: the end fades to 0
        let mut n = 0;
        while d.underruns == 0 && n < 20 {
            d.read(&mut q, &mut out, 1000);
            n += 1;
        }
        assert_eq!(d.underruns, 1);
        assert_eq!(out[510], 0.0, "the block ends silent");
        // waits for the target, silent, then plays again
        q.extend((0..500).flat_map(|_| [8000i16, 8000]));
        assert_eq!(d.read(&mut q, &mut out, 1000), 0);
        assert!(out.iter().all(|&v| v == 0.0));
        q.extend((0..1000).flat_map(|_| [8000i16, 8000]));
        assert_eq!(d.read(&mut q, &mut out, 1000), 256);
    }

    #[test]
    fn a_backlog_is_dropped_at_the_start() {
        let mut d = DriftReader::default();
        let mut q: VecDeque<i16> = (0..44100).flat_map(|_| [1i16, 1]).collect();
        let mut out = vec![0f32; 512];
        d.read(&mut q, &mut out, 1000);
        assert!((q.len() / 2) < 1100, "a second of backlog cut to the target: {}", q.len() / 2);
    }

    #[test]
    fn the_limiter_does_not_bend_a_bass() {
        // 50 Hz at 6 dB over: once settled, a plain sine again (its harmonics under -45 dB)
        let mut l = Limiter::default();
        let w = 2.0 * std::f64::consts::PI * 50.0 / 44100.0;
        let mut x: Vec<f32> = (0..88_200).map(|i| ((i / 2) as f64 * w).sin() as f32 * 65_000.0).collect();
        l.process(&mut x);
        let y: Vec<f64> = x.chunks_exact(2).skip(44_100 - 8820).map(|f| f[0] as f64).collect();
        let (mut a, mut b) = (0.0, 0.0);
        for (i, v) in y.iter().enumerate() { a += v * (i as f64 * w).sin(); b += v * (i as f64 * w).cos(); }
        let k = 2.0 / y.len() as f64;
        let (a, b) = (a * k, b * k);
        let e: f64 = y.iter().enumerate().map(|(i, v)| (v - a * (i as f64 * w).sin() - b * (i as f64 * w).cos()).powi(2)).sum();
        let t: f64 = y.iter().map(|v| v * v).sum();
        let db = 10.0 * (e / t).log10();
        assert!(db < -45.0, "{db} dB");
    }

    #[test]
    fn limiter_keeps_peaks_under_full_scale_and_quiet_sound_untouched() {
        let mut l = Limiter::default();
        let mut quiet: Vec<f32> = (0..1000).map(|i| ((i as f32) * 0.1).sin() * 10000.0).collect();
        let copy = quiet.clone();
        l.process(&mut quiet);
        assert_eq!(quiet[2 * LOOK..], copy[..1000 - 2 * LOOK], "under the threshold: untouched, only {LOOK} frames later");
        // two full-scale sources summed: 2x full scale
        let mut loud: Vec<f32> = (0..20000).map(|i| ((i as f32) * 0.05).sin() * 65000.0).collect();
        l.process(&mut loud);
        let peak = loud.iter().fold(0f32, |m, v| m.max(v.abs()));
        assert!(peak <= THRESH + 1.0, "peak {peak} at most -1 dBFS");
        assert!(l.reduction_db() < -5.0);
        // back to quiet: the gain recovers within ~0.3 s
        let mut after: Vec<f32> = (0..30000).map(|i| ((i as f32) * 0.1).sin() * 10000.0).collect();
        l.process(&mut after);
        assert!(l.reduction_db() > -0.2, "recovered: {} dB", l.reduction_db());
        assert!(soft_clip(1e9) <= FULL && soft_clip(-1e9) >= -FULL && soft_clip(1000.0) == 1000.0);
    }
}
