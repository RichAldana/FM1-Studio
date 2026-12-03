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

/// 0.63.1: the emulated time made against the wall time (its speed), the lowest half-second's speed, the emulated time the
/// firmware's waiting was skipped over (costs nothing), and the firmware's own sound refills missed (it breaks up at any speed).
pub const EXTRA: usize = 4 + 8 + 6 + 4 + 13 + 17 + 3;
/// 0.64.0: the engine's own counters while a measure runs (`profiling`): per core, instructions, of which in
/// compiled code, the calls into compiled code, the instructions on the slow path.
static PROFILING: std::sync::atomic::AtomicBool = std::sync::atomic::AtomicBool::new(false);
static PROF: [AtomicU64; 8] = [const { AtomicU64::new(0) }; 8];
static SAMPLES: [AtomicU64; 6] = [const { AtomicU64::new(0) }; 6];
/// 0.66.2: where core 1 is after each run (64-byte zones): a core that waits stays in one zone, one that works moves through many
static C1_ZONES: std::sync::Mutex<Option<std::collections::HashMap<u32, u64>>> = std::sync::Mutex::new(None);
pub fn core1_at(pc: u32) {
    if !PROFILING.load(Relaxed) { return; }
    if let Ok(mut g) = C1_ZONES.try_lock() { *g.get_or_insert_with(Default::default).entry(pc >> 6).or_insert(0) += 1; }
}
static SAMPLER_GEN: AtomicU64 = AtomicU64::new(0);
pub fn set_profiling(on: bool) {
    PROFILING.store(on, Relaxed);
    // 0.66.1: a sampler reads where the emulator's thread is (fm1-core's PHASE: patches/fm1-emu-phase-sampler.patch) every
    // ~0.25 ms while a measure runs: compiled code or the engine's own loop, of each core
    let gen = SAMPLER_GEN.fetch_add(1, Relaxed) + 1;
    fm1_core::PHASES_ON.store(on, Relaxed);
    if on {
        fm1_core::PHASE.store(0, Relaxed);
        for a in SAMPLES.iter() { a.store(0, Relaxed); }
        let _ = std::thread::Builder::new().name("fm1-sampler".into()).spawn(move || {
            while SAMPLER_GEN.load(Relaxed) == gen {
                let ph = fm1_core::PHASE.load(Relaxed) as usize;
                SAMPLES[ph.min(4)].fetch_add(1, Relaxed);
                std::thread::sleep(std::time::Duration::from_micros(250));
            }
        });
    }
}
pub fn profiling() -> bool { PROFILING.load(Relaxed) }
/// one stat period's counts of core [k]: instructions, in compiled code, calls into it, on the slow path
pub fn profile(k: usize, insns: u64, jit: u64, entries: u64, slow: u64) {
    for (i, v) in [insns, jit, entries, slow].into_iter().enumerate() { PROF[k * 4 + i].fetch_add(v, Relaxed); }
}
static SPD_EMU_US: AtomicU64 = AtomicU64::new(0);
static SPD_WALL_US: AtomicU64 = AtomicU64::new(0);
static SPD_MIN: AtomicU64 = AtomicU64::new(u64::MAX);   // speed × 1000
static IDLE_US: AtomicU64 = AtomicU64::new(0);
static STARVED: AtomicU64 = AtomicU64::new(0);
/// one stat period of the emulator: emulated and wall time (µs), of which skipped waiting (µs), refills missed
pub fn speed(emu_us: u64, wall_us: u64, idle_us: u64, starved: u64) {
    SPD_EMU_US.fetch_add(emu_us, Relaxed); SPD_WALL_US.fetch_add(wall_us, Relaxed);
    if wall_us > 0 { SPD_MIN.fetch_min(emu_us * 1000 / wall_us, Relaxed); }
    IDLE_US.fetch_add(idle_us.min(emu_us), Relaxed); STARVED.fetch_add(starved, Relaxed);
}

pub fn add(stage: usize, ns: u64) { if stage < STAGES { NS[stage].fetch_add(ns, Relaxed); } }
pub fn frames(n: u64) { FRAMES.fetch_add(n, Relaxed); }
/// 0.67.1 (beta): core 1 on a thread of its own (the patch's `CORE1_THREAD`): its busy time, and the phone core it is on
static W_BUSY: AtomicU64 = AtomicU64::new(0);
static W_HOST: [AtomicU64; CORES] = [const { AtomicU64::new(0) }; CORES];
/// after each job of core 1's thread (fm1-soc's `CORE1_THREAD_JOB`)
pub fn worker_job(ns: u64) {
    W_BUSY.fetch_add(ns, Relaxed);
    let c = unsafe { libc::sched_getcpu() };
    if c >= 0 { W_HOST[(c as usize).min(CORES - 1)].fetch_add(1, Relaxed); }
}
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
    let x = STAGES + 4 + CORES;
    let (eu, wu, mn) = (SPD_EMU_US.swap(0, Relaxed), SPD_WALL_US.swap(0, Relaxed), SPD_MIN.swap(u64::MAX, Relaxed));
    let (iu, st) = (IDLE_US.swap(0, Relaxed), STARVED.swap(0, Relaxed));
    if out.len() >= x + EXTRA {
        out[x] = if wu > 0 { (eu as f64 / wu as f64) as f32 } else { 0.0 };            // speed (× real time)
        out[x + 1] = if mn == u64::MAX { 0.0 } else { mn as f32 / 1000.0 };              // lowest half-second
        out[x + 2] = if eu > 0 { (iu as f64 / eu as f64 * 100.0) as f32 } else { 0.0 };  // waiting skipped (% emulated time)
        out[x + 3] = st as f32;                                                          // refills missed
    }
    if out.len() >= x + EXTRA {
        let z = C1_ZONES.lock().ok().and_then(|mut g| g.take());
        if let Some(z) = z {
            let mut v: Vec<(u32, u64)> = z.into_iter().collect();
            v.sort_by_key(|e| std::cmp::Reverse(e.1));
            let tot: u64 = v.iter().map(|e| e.1).sum();
            if tot > 0 {
                out[x + 18] = (v[0].1 as f64 / tot as f64 * 100.0) as f32;
                out[x + 19] = v[0].0 as f32;
                out[x + 20] = (v.iter().take(3).map(|e| e.1).sum::<u64>() as f64 / tot as f64 * 100.0) as f32;
                out[x + 21] = tot as f32;
            }
        }
    }
    if out.len() >= x + EXTRA {
        use fm1_core::{EXIT, EXIT_PCS};
        let all: Vec<u64> = EXIT.iter().map(|a| a.swap(0, Relaxed)).collect();
        for (core, base) in [(1usize, x + 22), (0usize, x + 55)] {
            let e = &all[8 * core..8 * core + 8];
            let tot: u64 = e[0..5].iter().sum();
            let mut pcs: Vec<(u32, u64)> = EXIT_PCS[32 * core..32 * core + 32].iter().map(|(p, c)| (p.load(Relaxed), c.swap(0, Relaxed))).filter(|e| e.1 > 0).collect();
            pcs.sort_by_key(|e| std::cmp::Reverse(e.1));
            if tot > 0 {
                let pc = |n: u64| (n as f64 / tot as f64 * 100.0) as f32;
                out[base] = pc(e[0]); out[base + 1] = pc(e[1]); out[base + 2] = pc(e[2]); out[base + 3] = pc(e[3] + e[4]);
                out[base + 4] = e[5] as f32; out[base + 5] = e[6] as f32; out[base + 6] = tot as f32;
                for (i, (p, c)) in pcs.iter().take(2).enumerate() {
                    out[base + 7 + 3 * i] = (*p >> 16) as f32; out[base + 8 + 3 * i] = (*p & 0xffff) as f32; out[base + 9 + 3 * i] = pc(*c);
                }
            }
        }
    }
    if out.len() >= x + EXTRA {
        let wb = W_BUSY.swap(0, Relaxed);
        let wh: Vec<u64> = (0..CORES).map(|k| W_HOST[k].swap(0, Relaxed)).collect();
        let all: u64 = wh.iter().sum();
        let st: Vec<u64> = fm1_soc::machine::CORE1_THREAD_STATS.iter().map(|a| a.swap(0, Relaxed)).collect();
        if all > 0 {
            out[x + 52] = if w > 0 { (st[0] as f64 / w as f64 * 100.0) as f32 } else { 0.0 };
            out[x + 53] = st[1] as f32; out[x + 54] = st[2] as f32;
            out[x + 35] = if w > 0 { (wb as f64 / w as f64 * 100.0) as f32 } else { 0.0 };
            for k in 0..CORES { out[x + 36 + k] = (wh[k] as f64 / all as f64 * 100.0) as f32; }
        }
    }
    let sm: Vec<u64> = SAMPLES.iter().map(|a| a.swap(0, Relaxed)).collect();
    let tot: u64 = sm.iter().sum();
    if out.len() >= x + EXTRA && tot > 0 {
        for k in 0..5 { out[x + 12 + k] = (sm[k] as f64 / tot as f64 * 100.0) as f32; }
        out[x + 17] = tot as f32;
    }
    let p: Vec<u64> = PROF.iter().map(|a| a.swap(0, Relaxed)).collect();
    if out.len() >= x + EXTRA {
        for k in 0..2 {
            let (n, j, e, sl) = (p[k * 4], p[k * 4 + 1], p[k * 4 + 2], p[k * 4 + 3]);
            let o = x + 4 + k * 4;
            out[o] = if eu > 0 { n as f32 / eu as f32 } else { 0.0 };                     // M instructions per emulated s
            out[o + 1] = if n > 0 { (j as f64 / n as f64 * 100.0) as f32 } else { 0.0 };  // % in compiled code
            out[o + 2] = if e > 0 { j as f32 / e as f32 } else { 0.0 };                    // instructions per call
            out[o + 3] = if n > 0 { (sl as f64 / n as f64 * 100.0) as f32 } else { 0.0 }; // % on the slow path
        }
    }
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

    #[test]
    fn phase_sampler_counts_where_the_thread_is() {
        let mut o = vec![0f32; STAGES + 4 + CORES + EXTRA];
        let x = STAGES + 4 + CORES;
        take(&mut o);
        set_profiling(true);
        fm1_core::PHASE.store(4, Relaxed);               // core 1, in compiled code
        std::thread::sleep(std::time::Duration::from_millis(60));
        set_profiling(false);
        take(&mut o);
        assert!(o[x + 17] > 20.0 && o[x + 16] > 95.0, "{:?}", &o[x + 12..x + 18]);
        assert!(fm1_core::PHASES_ON.load(Relaxed) == false);
    }

    #[test]
    fn core1_thread_counters() {
        let mut o = vec![0f32; STAGES + 4 + CORES + EXTRA];
        let x = STAGES + 4 + CORES;
        take(&mut o);
        emu(1_000_000, 4_000_000);
        worker_job(2_000_000);
        take(&mut o);
        assert!((o[x + 35] - 50.0).abs() < 0.01, "{}", o[x + 35]);
        assert!((o[x + 36..x + 52].iter().sum::<f32>() - 100.0).abs() < 0.1);
    }

    #[test]
    fn core1_exits() {
        let mut o = vec![0f32; STAGES + 4 + CORES + EXTRA];
        let x = STAGES + 4 + CORES;
        take(&mut o);
        use std::sync::atomic::Ordering::Relaxed;
        fm1_core::EXIT[8].fetch_add(6, Relaxed);
        fm1_core::EXIT[10].fetch_add(4, Relaxed);
        fm1_core::EXIT_PCS[32 + ((0x01c00fc2u32 >> 1) as usize & 31)].0.store(0x01c00fc2, Relaxed);
        fm1_core::EXIT_PCS[32 + ((0x01c00fc2u32 >> 1) as usize & 31)].1.store(4, Relaxed);
        take(&mut o);
        assert!((o[x + 22] - 60.0).abs() < 0.01 && (o[x + 24] - 40.0).abs() < 0.01 && o[x + 28] == 10.0, "{:?}", &o[x + 22..x + 35]);
        assert_eq!(((o[x + 29] as u32) << 16) | o[x + 30] as u32, 0x01c00fc2);
        assert!((o[x + 31] - 40.0).abs() < 0.01);
    }

    #[test]
    fn core1_zones() {
        let mut o = vec![0f32; STAGES + 4 + CORES + EXTRA];
        let x = STAGES + 4 + CORES;
        take(&mut o);
        set_profiling(true);
        for _ in 0..8 { core1_at(0x01c00f60); }
        core1_at(0x01c00fa0); core1_at(0x02000000);
        set_profiling(false);
        take(&mut o);
        assert!((o[x + 18] - 80.0).abs() < 0.01 && o[x + 19] == (0x01c00f60u32 >> 6) as f32, "{:?}", &o[x + 18..x + 22]);
        assert!((o[x + 20] - 100.0).abs() < 0.01 && o[x + 21] == 10.0);
    }

    #[test]
    fn speed_idle_and_misses() {
        let mut o = vec![0f32; STAGES + 4 + CORES + EXTRA];
        take(&mut o);
        speed(500_000, 500_000, 100_000, 0);     // a half-second at 1.00x, a fifth of it skipped
        speed(400_000, 500_000, 0, 2);           // one at 0.80x, two refills missed
        take(&mut o);
        let x = STAGES + 4 + CORES;
        assert!((o[x] - 0.9).abs() < 0.001 && (o[x + 1] - 0.8).abs() < 0.001, "{:?}", &o[x..]);
        assert!((o[x + 2] - 100.0 / 9.0).abs() < 0.01 && o[x + 3] == 2.0, "{:?}", &o[x..]);
        take(&mut o);
        assert_eq!(o[x + 1], 0.0, "no period: no lowest speed");
        speed(1_000_000, 1_000_000, 0, 0);       // a second, cpu0 120 M instructions, 90 M compiled in 9 M calls
        profile(0, 120_000_000, 90_000_000, 9_000_000, 1_200_000);
        take(&mut o);
        assert!((o[x + 4] - 120.0).abs() < 0.01 && (o[x + 5] - 75.0).abs() < 0.01, "{:?}", &o[x..]);
        assert!((o[x + 6] - 10.0).abs() < 0.01 && (o[x + 7] - 1.0).abs() < 0.01 && o[x + 8] == 0.0, "{:?}", &o[x..]);
    }
}
