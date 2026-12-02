//! Who keeps time for the app (0.31): the master, and the emulated FM-1's clock.
//!
//! The master (MASTER) is what the effects and the loops follow by default:
//!  - AUTO (as before 0.31): the plugged FM-1 when its MIDI clock comes, else the app's own tempo (TAP);
//!  - EXT: the plugged FM-1 (the same, said outright);
//!  - EMU: the emulated FM-1. Its tempo comes either from the app (EMU_MODE = APP: the app's tempo is played into
//!    the emulated firmware as a MIDI clock, with Start and Stop from the app's transport), or from the emulated
//!    firmware itself (FW: the clock it sends over its USB, the emulator started with its cable in; only firmwares
//!    that send one, such as LOOM-8 with CLOCK = SEND). With EMU, the plugged FM-1's clock no longer reaches the
//!    emulated firmware, and it can be sent the emulated one's instead (SEND_EXT), to follow it.
//!
//! Timing. The emulated FM-1 runs ahead of what is heard by its audio queue. Its clock is kept in the frames of its
//! own sound: a tick played into it (APP) or sent by it (FW) is stamped with the frame the emulator is making then
//! ([machine], [from_emu]); the audio thread asks for the beat at the frame it is about to hear ([grid]). So the
//! beat the loops and the effects follow is where the emulated sound of that beat is in the mix, exactly.
//! What goes to the plugged FM-1 is timed to the phone's clock (CLOCK_MONOTONIC, Android's MIDI timestamps): when
//! that frame will be heard, less the plugged FM-1's own lateness in the mix.

use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicU64, AtomicU8, Ordering::Relaxed};
use std::sync::Mutex;

pub const SR: f64 = 44100.0;

pub const M_AUTO: u8 = 0;
pub const M_EXT: u8 = 1;
pub const M_EMU: u8 = 2;
pub const E_APP: u8 = 0;
pub const E_FW: u8 = 1;

pub static MASTER: AtomicU8 = AtomicU8::new(M_AUTO);
pub static EMU_MODE: AtomicU8 = AtomicU8::new(E_APP);
/// the emulated FM-1's clock, Start and Stop also to the plugged FM-1 (EMU master)
pub static SEND_EXT: AtomicBool = AtomicBool::new(false);
/// the app's transport (EMU master, APP tempo): 1 Start asked, 2 Stop asked (taken by the machine thread)
static APP_REQ: AtomicU8 = AtomicU8::new(0);

/// the frame of the emulated FM-1's sound at the head of its queue (the next one heard): kept by engine.rs
pub static EMU_HEAD: AtomicU64 = AtomicU64::new(0);
/// how late the plugged FM-1's sound is in the mix (frames, f64 bits): kept by engine.rs
pub static EXT_LATE: AtomicU64 = AtomicU64::new(0);

/// the emulated clock at the block the audio thread mixes now: available, tempo, its first frame's beat (f64 bits)
static NOW_AVAIL: AtomicBool = AtomicBool::new(false);
static NOW_BPM: AtomicU64 = AtomicU64::new(0);
static NOW_BEAT: AtomicU64 = AtomicU64::new(0);
/// the frames of the last block (a block that finds the clock busy moves the beat on by them)
static LAST_N: AtomicU64 = AtomicU64::new(0);
/// its Start, Continue and Stop heard in that block (taken by the loop player)
static HIT_START: AtomicBool = AtomicBool::new(false);
static HIT_CONT: AtomicBool = AtomicBool::new(false);
static HIT_STOP: AtomicBool = AtomicBool::new(false);

pub fn master_emu() -> bool { MASTER.load(Relaxed) == M_EMU }
/// the app plays its tempo into the emulated firmware
pub fn app_clock() -> bool { master_emu() && EMU_MODE.load(Relaxed) == E_APP }
/// the emulated firmware sends its own clock (its USB cable needed)
pub fn fw_clock() -> bool { master_emu() && EMU_MODE.load(Relaxed) == E_FW }

/// The app's transport (EMU master with the app's tempo): Start or Stop, played at the emulator's next frame.
pub fn app_transport(play: bool) { APP_REQ.store(if play { 1 } else { 2 }, Relaxed); }
/// The app's clock runs (Start given, not stopped).
pub fn app_running() -> bool { let c = lock(); c.running && c.app }

#[derive(Clone, Copy, Debug)]
struct Seg { frame: u64, beat: f64, bpf: f64 }

#[derive(Clone, Copy, Debug, PartialEq)]
enum Ev { Start, Cont, Stop }

struct Clock {
    /// what made it: the app's tempo (true) or the firmware's clock
    app: bool,
    running: bool,
    /// APP: the tempo's segments (each a frame, the beat there, beats a frame), the last few
    segs: VecDeque<Seg>,
    /// APP: the next tick to play (24 a beat from the Start)
    next_tick: u64,
    /// FW: the ticks it sent (frame, their number since the Start), the spacing (frames a tick, smoothed)
    ticks: VecDeque<(u64, u64)>,
    pulses: u64,
    period: f64,
    last_tick: u64,
    /// FW: the last tick came after a gap (a run starts)
    last_gap: bool,
    /// Start, Continue, Stop by frame, for the audio thread
    events: VecDeque<(u64, Ev)>,
}

static CLOCK: Mutex<Clock> = Mutex::new(Clock {
    app: true, running: false, segs: VecDeque::new(), next_tick: 0, ticks: VecDeque::new(), pulses: 0, period: 0.0,
    last_tick: 0, last_gap: false, events: VecDeque::new(),
});

fn lock() -> std::sync::MutexGuard<'static, Clock> { CLOCK.lock().unwrap_or_else(|p| p.into_inner()) }

/// What goes out to the plugged FM-1: (when, ns of CLOCK_MONOTONIC; the byte), taken by the app (Native.extOutTake).
pub static EXT_OUT: Mutex<VecDeque<(i64, u8)>> = Mutex::new(VecDeque::new());

/// A new machine (engine.rs, its start): from frame 0, stopped.
pub fn reset() {
    EMU_HEAD.store(0, Relaxed);
    let mut c = lock();
    c.running = false;
    c.segs.clear();
    c.ticks.clear();
    c.events.clear();
    c.next_tick = 0;
    c.pulses = 0;
    c.period = 0.0;
    c.last_tick = 0;
    c.last_gap = false;
    NOW_AVAIL.store(false, Relaxed);
    EXT_OUT.lock().unwrap_or_else(|p| p.into_inner()).clear();
}

/// `b`, made at the emulator's frame `p`, to the plugged FM-1 too when it follows: timed for when that frame is
/// heard (`wall_ms` now, the frame heard now EMU_HEAD), less its own lateness in the mix.
fn to_ext(p: u64, b: u8, wall_ms: f64) {
    if !SEND_EXT.load(Relaxed) { return; }
    push_ext(p, b, wall_ms);
}

/// 0.67: the emulated firmware's notes and controllers (what it sends over its USB cable) go to the plugged FM-1 too
/// (beta; needs the emulated cable in, at the machine's start)
pub static FWD_MIDI: AtomicBool = AtomicBool::new(false);

/// A channel message the emulated firmware sent over its USB, made at frame `p`, to the plugged FM-1 (not the clock,
/// not SysEx: those have their own ways), timed as the clock is.
pub fn midi_to_ext(p: u64, msg: &[u8], wall_ms: f64) {
    if !FWD_MIDI.load(Relaxed) || msg.is_empty() || !(0x80..0xF0).contains(&msg[0]) { return; }
    for &b in msg { push_ext(p, b, wall_ms); }
}

fn push_ext(p: u64, b: u8, wall_ms: f64) {
    let head = EMU_HEAD.load(Relaxed);
    let ahead_ms = (p as f64 - head as f64) / SR * 1000.0;
    let late_ms = f64::from_bits(EXT_LATE.load(Relaxed)) / SR * 1000.0;
    let at_ms = (wall_ms + ahead_ms - late_ms).max(wall_ms);
    let mut q = EXT_OUT.lock().unwrap_or_else(|e| e.into_inner());
    q.push_back(((at_ms * 1e6) as i64, b));
    while q.len() > 2048 { q.pop_front(); }
}

/// Machine thread, at each turn: `p` the frame the emulator makes next, `bpm` the app's tempo. With the app's
/// tempo (APP), plays the transport and the ticks due into the emulated firmware (`emu`).
pub fn machine(p: u64, bpm: f64, wall_ms: f64, emu: &mut dyn FnMut(u8)) {
    let req = APP_REQ.swap(0, Relaxed);
    let mut c = lock();
    if !app_clock() {
        // (left the app's tempo while it ran: stopped there)
        if c.app && c.running { c.running = false; c.events.push_back((p, Ev::Stop)); emu(0xFC); to_ext(p, 0xFC, wall_ms); }
        return;
    }
    if !c.app { c.app = true; c.running = false; c.ticks.clear(); }
    let bpf = bpm.clamp(20.0, 400.0) / 60.0 / SR;
    if req == 1 && !c.running {
        c.running = true;
        c.segs.clear();
        c.segs.push_back(Seg { frame: p, beat: 0.0, bpf });
        c.next_tick = 0;
        c.events.push_back((p, Ev::Start));
        emu(0xFA);
        to_ext(p, 0xFA, wall_ms);
    } else if req == 2 && c.running {
        c.running = false;
        c.events.push_back((p, Ev::Stop));
        emu(0xFC);
        to_ext(p, 0xFC, wall_ms);
    }
    if !c.running { return; }
    let last = *c.segs.back().expect("a segment while running");
    let beat = last.beat + (p.saturating_sub(last.frame)) as f64 * last.bpf;
    if (last.bpf - bpf).abs() > 1e-12 {
        c.segs.push_back(Seg { frame: p, beat, bpf });
        while c.segs.len() > 8 { c.segs.pop_front(); }
    }
    // the ticks due (a few at most at once: after a stall it catches up over the next turns)
    for _ in 0..4 {
        if (c.next_tick as f64) / 24.0 > beat + 1e-9 { break; }
        c.next_tick += 1;
        emu(0xF8);
        to_ext(p, 0xF8, wall_ms);
    }
    while c.events.len() > 64 { c.events.pop_front(); }
}

/// Machine thread: a message the emulated firmware sent over its USB, at the emulator's frame `p` (FW).
pub fn from_emu(p: u64, msg: &[u8], wall_ms: f64) {
    if !fw_clock() { return; }
    let mut c = lock();
    if c.app { c.app = false; c.running = false; c.segs.clear(); c.ticks.clear(); c.pulses = 0; c.period = 0.0; c.last_tick = 0; }
    for &b in msg {
        match b {
            0xFA => {
                c.running = true;
                c.pulses = 0;
                c.ticks.clear();
                c.events.push_back((p, Ev::Start));
            }
            0xFB => { c.running = true; c.events.push_back((p, Ev::Cont)); }
            0xFC => { c.running = false; c.events.push_back((p, Ev::Stop)); }
            0xF8 => {
                let first = c.last_tick == 0 || p < c.last_tick || p - c.last_tick >= SR as u64;
                let d = if first { 0.0 } else { (p - c.last_tick) as f64 };
                c.last_tick = p;
                let n = c.pulses;
                // (a clock that stopped a second: a new run, maybe at another tempo)
                if first && c.last_gap { c.ticks.clear(); }
                c.last_gap = first;
                c.ticks.push_back((p, n));
                c.pulses += 1;
                while c.ticks.len() > 400 { c.ticks.pop_front(); }
                let prev = c.period;
                c.period = fw_period(&mut c.ticks, prev, d);
            }
            _ => continue,
        }
        if matches!(b, 0xF8 | 0xFA | 0xFB | 0xFC) { to_ext(p, b, wall_ms); }
    }
    while c.events.len() > 64 { c.events.pop_front(); }
}

/// FW: ticks of the trend that give the tempo (four beats): a tick is stamped as the emulated USB hands it over (by the
/// millisecond, and the firmware's own timer jitters), so one gap, or ten smoothed, moved the tempo by a BPM or two.
const FW_WINDOW: usize = 96;
/// ticks (a beat) before the trend is trusted over the gaps
const FW_FIRST: usize = 24;

/// The least-squares slope of the ticks' frames against their numbers over the last `k` (frames a tick).
fn fw_slope(q: &VecDeque<(u64, u64)>, k: usize) -> f64 {
    let from = q.len() - k;
    let (n0, f0) = (q[from].1 as f64, q[from].0 as f64);
    let (mut sn, mut sf, mut snn, mut snf) = (0.0, 0.0, 0.0, 0.0);
    for &(f, n) in q.iter().skip(from) {
        let (x, y) = (n as f64 - n0, f as f64 - f0);
        sn += x; sf += y; snn += x * x; snf += x * y;
    }
    let kk = k as f64;
    let den = kk * snn - sn * sn;
    if den > 0.0 { (kk * snf - sn * sf) / den } else { 0.0 }
}

/// The period (frames a tick) after a tick: its gap `d` alone at first, then the trend of the last ticks; a tempo
/// that changed (the last beat off the window's by more than 8 %) restarts the window there.
fn fw_period(q: &mut VecDeque<(u64, u64)>, prev: f64, d: f64) -> f64 {
    let n = q.len();
    if n < FW_FIRST + 1 {
        if d <= 0.0 { return prev; }
        return if prev <= 0.0 { d } else { prev * 0.9 + d * 0.1 };
    }
    let k = n.min(FW_WINDOW);
    let avg = fw_slope(q, k);
    if avg <= 0.0 { return prev; }
    if k > FW_FIRST + 1 {
        let recent = fw_slope(q, FW_FIRST + 1);
        if recent > 0.0 && (recent / avg - 1.0).abs() > 0.08 {
            let keep = q.split_off(n - (FW_FIRST + 1));
            *q = keep;
            return recent;
        }
    }
    avg
}

/// The emulated clock at frame `f`: (tempo, beat), or None (no clock).
fn beat_at(c: &Clock, f: u64) -> Option<(f64, f64)> {
    if c.app {
        // the segment holding f; before the first: not started yet
        let s = c.segs.iter().rev().find(|s| s.frame <= f)?;
        Some((s.bpf * 60.0 * SR, s.beat + (f - s.frame) as f64 * s.bpf))
    } else {
        if c.period <= 0.0 { return None; }
        let &(tf, n) = c.ticks.iter().rev().find(|(tf, _)| *tf <= f)?;
        if (f - tf) as f64 > SR * 0.5 { return None; }      // (no tick for half a second: gone)
        let frac = ((f - tf) as f64 / c.period).min(1.0);
        Some((SR * 60.0 / (c.period * 24.0), (n as f64 + frac) / 24.0))
    }
}

/// Audio thread, once a block: the emulated clock at frame `f0` (the block's first frame heard), its `n` frames;
/// the transport heard in them noted for the loop player.
pub fn grid(f0: u64, n: usize) {
    let last_n = LAST_N.swap(n as u64, Relaxed);
    let mut c = match CLOCK.try_lock() {
        Ok(c) => c,
        Err(_) => {
            // (never waits: the last block's beat, moved on by that block's length, so no bar is missed)
            if NOW_AVAIL.load(Relaxed) {
                let bpm = f64::from_bits(NOW_BPM.load(Relaxed));
                let b = f64::from_bits(NOW_BEAT.load(Relaxed)) + last_n as f64 * bpm / 60.0 / SR;
                NOW_BEAT.store(b.to_bits(), Relaxed);
            }
            return;
        }
    };
    let end = f0 + n as u64;
    while let Some(&(f, e)) = c.events.front() {
        if f >= end { break; }
        c.events.pop_front();
        match e { Ev::Start => HIT_START.store(true, Relaxed), Ev::Cont => HIT_CONT.store(true, Relaxed), Ev::Stop => HIT_STOP.store(true, Relaxed) }
    }
    let now = if master_emu() && (c.running || !c.app) { beat_at(&c, f0) } else { None };
    // (the app's clock stopped: no beat to follow, as a plugged FM-1 that stopped sending)
    let now = if c.app && !c.running { None } else { now };
    match now {
        Some((bpm, b)) => {
            NOW_BPM.store(bpm.to_bits(), Relaxed);
            NOW_BEAT.store(b.to_bits(), Relaxed);
            NOW_AVAIL.store(true, Relaxed);
        }
        None => NOW_AVAIL.store(false, Relaxed),
    }
}

/// The emulated clock for the block being mixed: (tempo, beat at its first frame), or None.
pub fn emu_now() -> Option<(f64, f64)> {
    if !NOW_AVAIL.load(Relaxed) { return None; }
    Some((f64::from_bits(NOW_BPM.load(Relaxed)), f64::from_bits(NOW_BEAT.load(Relaxed))))
}

/// The emulated clock's Start, Continue and Stop heard since the last call: (start, continue, stop).
pub fn take_hits() -> (bool, bool, bool) {
    (HIT_START.swap(false, Relaxed), HIT_CONT.swap(false, Relaxed), HIT_STOP.swap(false, Relaxed))
}

/// What is due out to the plugged FM-1: up to `max` (ns, byte).
pub fn ext_take(max: usize) -> Vec<(i64, u8)> {
    let mut q = EXT_OUT.lock().unwrap_or_else(|p| p.into_inner());
    let k = q.len().min(max);
    q.drain(..k).collect()
}

#[cfg(test)]
pub(crate) static TEST_LOCK: Mutex<()> = Mutex::new(());

#[cfg(test)]
mod tests {
    use super::*;

    fn with_master(mode: u8) {
        MASTER.store(M_EMU, Relaxed);
        EMU_MODE.store(mode, Relaxed);
        SEND_EXT.store(false, Relaxed);
        reset();
    }

    #[test]
    fn the_apps_tempo_into_the_emulator_and_the_beat_heard() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        with_master(E_APP);
        let mut sent: Vec<(u64, u8)> = Vec::new();
        // 120 BPM: a beat is 22050 frames, a tick 918.75; the machine turns every 4 frames
        app_transport(true);
        let mut p = 1000u64;
        while p < 1000 + 44100 {
            machine(p, 120.0, 0.0, &mut |b| sent.push((p, b)));
            p += 4;
        }
        assert_eq!(sent[0], (1000, 0xFA));
        let ticks: Vec<u64> = sent.iter().filter(|(_, b)| *b == 0xF8).map(|(f, _)| *f).collect();
        assert_eq!(ticks.len(), 48, "two beats of ticks, 24 a beat");
        assert_eq!(ticks[0], 1000);
        // each tick within the machine's step of where it falls
        for (k, &f) in ticks.iter().enumerate() {
            let want = 1000.0 + k as f64 * 918.75;
            assert!((f as f64 - want) >= 0.0 && (f as f64 - want) < 4.0, "tick {k} at {f}, {want}");
        }
        // heard: the block starting a beat after the Start is at beat 1
        grid(1000 + 22050, 256);
        let (bpm, b) = emu_now().expect("the clock");
        assert!((bpm - 120.0).abs() < 1e-6 && (b - 1.0).abs() < 1e-9, "{bpm} {b}");
        // the Start was heard (the block it falls in has gone by)
        assert!(take_hits().0);
        // the Stop
        app_transport(false);
        machine(p, 120.0, 0.0, &mut |b| sent.push((p, b)));
        assert_eq!(sent.last().unwrap().1, 0xFC);
        grid(p + 10, 256);
        assert!(emu_now().is_none());
        assert!(take_hits().2);
        MASTER.store(M_AUTO, Relaxed);
    }

    #[test]
    fn a_tempo_change_keeps_the_beat_going() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        with_master(E_APP);
        app_transport(true);
        let mut p = 0u64;
        while p < 22050 { machine(p, 120.0, 0.0, &mut |_| {}); p += 4; }   // one beat at 120
        while p < 22050 + 11025 { machine(p, 240.0, 0.0, &mut |_| {}); p += 4; }   // then at 240
        grid(22052 + 11025, 64);
        let (bpm, b) = emu_now().unwrap();
        assert!((bpm - 240.0).abs() < 1e-6);
        assert!((b - 2.0).abs() < 0.01, "a beat at 120 then a beat at 240: {b}");
        MASTER.store(M_AUTO, Relaxed);
    }

    #[test]
    fn the_firmwares_own_clock_is_followed() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        with_master(E_FW);
        // 100 BPM: 1102.5 frames a tick, the ticks stamped as the USB hands them (by the millisecond)
        from_emu(500, &[0xFA], 0.0);
        for k in 0..96u64 {
            let f = 500 + (k as f64 * 1102.5) as u64 / 44 * 44;
            from_emu(f, &[0xF8], 0.0);
        }
        let f = 500 + (48.0 * 1102.5) as u64;     // the 48th tick: beat 2
        grid(f, 256);
        let (bpm, b) = emu_now().unwrap();
        assert!((bpm - 100.0).abs() < 1.5, "{bpm}");
        assert!((b - 2.0).abs() < 0.05, "{b}");
        assert!(take_hits().0);
        // no tick for a second: gone
        grid(f + 200_000, 256);
        assert!(emu_now().is_none());
        MASTER.store(M_AUTO, Relaxed);
    }

    #[test]
    fn the_firmwares_tempo_does_not_wander_with_the_stamps() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        with_master(E_FW);
        from_emu(500, &[0xFA], 0.0);
        // 120 BPM (918.75 frames a tick), stamps by the millisecond plus a jitter of the firmware's, and now and then a
        // tick stamped a block (256 frames) early, as when the head of the queue was read as the audio thread moved it
        let mut seed = 12345u64;
        let mut rnd = || { seed = seed.wrapping_mul(6364136223846793005).wrapping_add(1442695040888963407); ((seed >> 33) % 1000) as f64 / 1000.0 };
        let (mut lo, mut hi) = (f64::MAX, f64::MIN);
        for k in 0..400u64 {
            let t = 500.0 + k as f64 * 918.75 + (rnd() - 0.5) * 40.0;
            let mut f = (t / 44.0).floor() as u64 * 44;
            if k % 37 == 5 { f -= 256; }
            from_emu(f, &[0xF8], 0.0);
            if k > 60 {
                let g = 500 + (k as f64 * 918.75) as u64 + 50;
                grid(g, 64);
                let (bpm, _) = emu_now().unwrap();
                lo = lo.min(bpm); hi = hi.max(bpm);
            }
        }
        assert!(hi - lo < 0.8 && (lo + hi) / 2.0 - 120.0 < 0.5, "tempo from {lo:.2} to {hi:.2}");
        // a new tempo: 140 BPM from here, followed within a couple of beats
        let base = 500 + (400.0 * 918.75) as u64;
        for k in 0..60u64 {
            let f = base + (k as f64 * 787.5) as u64 / 44 * 44;
            from_emu(f, &[0xF8], 0.0);
        }
        grid(base + (59.0 * 787.5) as u64 + 50, 64);
        let (bpm, _) = emu_now().unwrap();
        assert!((bpm - 140.0).abs() < 2.0, "{bpm}");
        MASTER.store(M_AUTO, Relaxed);
    }

    #[test]
    fn what_goes_to_the_plugged_fm1_is_timed_for_when_it_is_heard() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        with_master(E_APP);
        SEND_EXT.store(true, Relaxed);
        EMU_HEAD.store(10_000, Relaxed);                       // heard now: frame 10000
        EXT_LATE.store((4410.0f64).to_bits(), Relaxed);         // the plugged one 100 ms late in the mix
        app_transport(true);
        machine(10_000 + 8820, 120.0, 5000.0, &mut |_| {});     // made 200 ms ahead of what is heard
        let out = ext_take(16);
        assert_eq!(out[0].1, 0xFA);
        // heard at 5000 + 200 ms, less its 100 ms: sent for 5100 ms
        assert!((out[0].0 as f64 / 1e6 - 5100.0).abs() < 0.01, "{}", out[0].0);
        SEND_EXT.store(false, Relaxed);
        MASTER.store(M_AUTO, Relaxed);
    }

    #[test]
    fn the_emulated_firmwares_notes_go_to_the_plugged_fm1_only_when_asked() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        ext_take(4096);
        EMU_HEAD.store(0, Relaxed);
        midi_to_ext(100, &[0x90, 60, 100], 0.0);
        assert!(ext_take(16).is_empty(), "off: nothing");
        FWD_MIDI.store(true, Relaxed);
        midi_to_ext(100, &[0x90, 60, 100], 0.0);
        midi_to_ext(100, &[0xF0, 1, 2, 0xF7], 0.0);          // (SysEx: not this way)
        midi_to_ext(100, &[0xF8], 0.0);                       // (nor the clock)
        let out = ext_take(16);
        assert_eq!(out.iter().map(|e| e.1).collect::<Vec<_>>(), vec![0x90, 60, 100]);
        assert!(out.iter().all(|e| e.0 == out[0].0), "one time for the message");
        FWD_MIDI.store(false, Relaxed);
    }

    #[test]
    fn not_the_master_nothing_is_played() {
        let _l = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        MASTER.store(M_AUTO, Relaxed);
        reset();
        app_transport(true);
        let mut n = 0;
        machine(100, 120.0, 0.0, &mut |_| n += 1);
        assert_eq!(n, 0);
        grid(100, 64);
        assert!(emu_now().is_none());
    }
}
