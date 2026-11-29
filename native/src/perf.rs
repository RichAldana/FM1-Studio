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
