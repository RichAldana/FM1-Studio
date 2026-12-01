//! What each part of the sound costs, measured as it plays (Native.perfTake): the time the audio thread spends in
//! each stage of a block, and the emulator's thread, against the time the sound they make lasts. Plus a bench of
//! every effect on its own (fx::bench). Read by the app's "Mesurer" page, which turns it into a report.
use std::sync::atomic::{AtomicU64, Ordering::Relaxed};

/// the audio thread's stages, in the order of `read_mixed_rec`
pub const MIXER: usize = 0;       // the queues, the EQs, the sums, the meters (the rest of the block)
pub const LOOPS: usize = 1;       // the loop player
pub const FX0: usize = 2;         // the effects, by track: 2 TOUT, 3 ÉMU, 4 FM-1, 5-8 the loops
pub const LIMITER: usize = 9;
pub const RECORDER: usize = 10;
pub const BLOCK: usize = 11;      // the whole block
pub const STAGES: usize = 12;

static NS: [AtomicU64; STAGES] = [const { AtomicU64::new(0) }; STAGES];
/// the frames the audio thread made since the last take
static FRAMES: AtomicU64 = AtomicU64::new(0);
/// the emulator's thread: its time running, and the wall time it ran in (ns)
static EMU_BUSY: AtomicU64 = AtomicU64::new(0);
static EMU_WALL: AtomicU64 = AtomicU64::new(0);
/// the latest queues: the emulated sound waiting to be played, the real FM-1's (µs)
pub static EMU_QUEUE_US: AtomicU64 = AtomicU64::new(0);
pub static EXT_QUEUE_US: AtomicU64 = AtomicU64::new(0);

/// 0.61.0: the emulator's two cores, and where it runs on the phone. One slice of core 0 in 16 is timed, with the gap after
/// it (what core 1 took); the host core the thread is on is noted at the same moments.
pub const CORES: usize = 16;
static C0_NS: AtomicU64 = AtomicU64::new(0);
static C1_NS: AtomicU64 = AtomicU64::new(0);
static HOST: [AtomicU64; CORES] = [const { AtomicU64::new(0) }; CORES];
thread_local! {
    static TICK: std::cell::Cell<u32> = const { std::cell::Cell::new(0) };
    static LAST: std::cell::Cell<Option<std::time::Instant>> = const { std::cell::Cell::new(None) };
}
/// before a slice of core 0: returns the start to give `slice_end` when this slice is the timed one
pub fn slice_begin() -> Option<std::time::Instant> {
    let n = TICK.with(|t| { let v = t.get().wrapping_add(1); t.set(v); v });
    let now_ = if n % 16 == 0 || LAST.with(|l| l.get().is_some()) { Some(std::time::Instant::now()) } else { None };
    if let (Some(now), Some(prev)) = (now_, LAST.with(|l| l.take())) { C1_NS.fetch_add((now - prev).as_nanos() as u64, Relaxed); }
    if n % 16 == 0 {
        #[cfg(target_os = "android")]
        { let c = unsafe { libc::sched_getcpu() }; if c >= 0 { HOST[(c as usize).min(CORES - 1)].fetch_add(1, Relaxed); } }
        now_
    } else { None }
}
/// after the timed slice of core 0
pub fn slice_end(start: Option<std::time::Instant>) {
    if let Some(t0) = start {
        let now = std::time::Instant::now();
        C0_NS.fetch_add((now - t0).as_nanos() as u64, Relaxed);
        LAST.with(|l| l.set(Some(now)));
    }
}

pub fn add(stage: usize, ns: u64) { if stage < STAGES { NS[stage].fetch_add(ns, Relaxed); } }
pub fn frames(n: u64) { FRAMES.fetch_add(n, Relaxed); }
pub fn emu(busy_ns: u64, wall_ns: u64) { EMU_BUSY.fetch_add(busy_ns, Relaxed); EMU_WALL.fetch_add(wall_ns, Relaxed); }

/// Since the last take: each stage in percent of the time its sound lasts (`STAGES` values; the mixer is the block's
/// time not in another stage), the emulator in percent of its wall time, the queues (ms). Out: STAGES + 3 values.
pub fn take(out: &mut [f32]) {
    let frames = FRAMES.swap(0, Relaxed);
    let secs = frames as f64 / 44100.0;
    let mut ns = [0u64; STAGES];
    for k in 0..STAGES { ns[k] = NS[k].swap(0, Relaxed); }
    let other: u64 = (1..BLOCK).map(|k| ns[k]).sum();
    ns[MIXER] = ns[BLOCK].saturating_sub(other);
    for k in 0..STAGES.min(out.len()) {
        out[k] = if secs > 0.0 { (ns[k] as f64 / 1e9 / secs * 100.0) as f32 } else { 0.0 };
    }
    let (b, w) = (EMU_BUSY.swap(0, Relaxed), EMU_WALL.swap(0, Relaxed));
    if out.len() > STAGES { out[STAGES] = if w > 0 { (b as f64 / w as f64 * 100.0) as f32 } else { 0.0 }; }
    if out.len() > STAGES + 1 { out[STAGES + 1] = EMU_QUEUE_US.load(Relaxed) as f32 / 1000.0; }
    if out.len() > STAGES + 2 { out[STAGES + 2] = EXT_QUEUE_US.load(Relaxed) as f32 / 1000.0; }
    let (c0, c1) = (C0_NS.swap(0, Relaxed), C1_NS.swap(0, Relaxed));
    if out.len() > STAGES + 3 { out[STAGES + 3] = if c0 + c1 > 0 { (c1 as f64 / (c0 + c1) as f64 * 100.0) as f32 } else { 0.0 }; }
    let host: Vec<u64> = (0..CORES).map(|k| HOST[k].swap(0, Relaxed)).collect();
    let all: u64 = host.iter().sum();
    for k in 0..CORES { if out.len() > STAGES + 4 + k { out[STAGES + 4 + k] = if all > 0 { (host[k] as f64 / all as f64 * 100.0) as f32 } else { 0.0 }; } }
}

/// A stopwatch for the stages: `lap(stage)` adds the time since the last lap to that stage.
pub struct Laps { t: std::time::Instant }
impl Laps {
    pub fn new() -> Laps { Laps { t: std::time::Instant::now() } }
    pub fn lap(&mut self, stage: usize) {
        let now = std::time::Instant::now();
        add(stage, (now - self.t).as_nanos() as u64);
        self.t = now;
    }
    /// the time since the last lap goes nowhere (it is the mixer's, counted from the whole block)
    pub fn skip(&mut self) { self.t = std::time::Instant::now(); }
}

#[cfg(test)]
mod tests {
    use super::*;
    #[test]
    fn stages_add_up_to_the_block() {
        let mut o = [0f32; STAGES + 3];
        take(&mut o);                         // (reset)
        frames(44100);                        // one second of sound
        add(BLOCK, 100_000_000);              // 100 ms of work in all: 10 %
        add(LOOPS, 20_000_000);               // 2 %
        add(FX0 + 1, 30_000_000);             // 3 %
        emu(250_000_000, 1_000_000_000);      // the emulator: 25 %
        take(&mut o);
        assert!((o[BLOCK] - 10.0).abs() < 0.01 && (o[LOOPS] - 2.0).abs() < 0.01 && (o[FX0 + 1] - 3.0).abs() < 0.01, "{o:?}");
        assert!((o[MIXER] - 5.0).abs() < 0.01, "the mixer is the rest: {}", o[MIXER]);
        assert!((o[STAGES] - 25.0).abs() < 0.01);
        take(&mut o);
        assert_eq!(o[BLOCK], 0.0, "a take starts again from nothing");
    }
}
