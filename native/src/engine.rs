//! Host for the emulated FM-1: a machine thread that keeps a ring of 44.1 kHz stereo frames
//! filled, plus a mixer that sums that ring with audio captured from a real FM-1 (USB audio).
//!
//! Adapted from the host loop of fm1-live (MIT, joakimeriksson/fm1-emu): same boot sequence,
//! same pacing idea (run the machine while the ring holds less than a target).

use fm1_core::{Bus, Cpu};
use fm1_map::{Mapper, Out, Profile};
use fm1_soc::{machine, Action, Board, FlashPart, Soc};
use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicI32, AtomicU32, AtomicU64, Ordering};
use std::sync::{mpsc, Arc, Mutex};
use std::thread::JoinHandle;
use std::time::{Duration, Instant};

const RAM_BASE: u32 = 0x01c0_0000;
const RAM_SIZE: usize = 1 << 20;
/// After underruns, the emulated FM-1's queue grows (4 ms each, 40 ms at most); it is given back 1 ms every CALM_STEP
/// without one.
const CALM_STEP: Duration = Duration::from_secs(10);
/// How long the emulated FM-1's queue is watched, once the sound has started, before its target is set: the setting
/// is the most it keeps; under it, how low it really fell plus a margin (4 ms in low latency, at least 8; 10 ms
/// otherwise, at least 20). An underrun puts 2 ms back for good.
const EMU_LEARN: Duration = Duration::from_secs(8);
/// Machine time kept ahead of the wall clock while no audio has started yet.
const LEAD_MS: f64 = 60.0;
/// the transport bytes reach the firmware this much after the audio queue's length (clocksync.rs): the queue is a
/// little over its target at times (the emulator runs 20 000 instructions at a time)
const SYNC_MARGIN_MS: f64 = 3.0;
/// Frames are stereo i16 at 44.1 kHz: samples per millisecond (both channels).
const SAMPLES_PER_MS: f64 = 88.2;
/// Emulator ring: never hold more than this (ms) of sound.
const EMU_CAP_MS: f64 = 250.0;
/// Captured (external) queue: never more than this (ms); the drift reader keeps it near its target (dsp.rs).
const EXT_CAP_MS: f64 = 2000.0;
/// The two latency settings: what the emulated FM-1 keeps queued, and what the captured one does (ms).
pub const EMU_MS_NORMAL: u32 = 50;
pub const EMU_MS_LOW: u32 = 20;
pub const EXT_MS_NORMAL: u32 = 60;
pub const EXT_MS_LOW: u32 = 25;

struct Machine {
    cpu: Cpu,
    cpu1: Option<Cpu>,
    soc: Soc,
    pending_tick: bool,
    /// the flash as the package left it: what is saved is what differs from it (state.rs)
    pristine: Vec<u8>,
}

impl Machine {
    fn new(pkg: &[u8], flash: Option<&[u8]>, mhz: u64, new_chip: bool) -> Result<Self, String> {
        let st = fm1_soc::stock_from_package(pkg, None)?;
        let mut soc = Soc::new(RAM_SIZE, st.xip.clone());
        // (before the boot: the board sets the flash chip's id from it)
        soc.set_flash_part(if new_chip { FlashPart::Uc25hq80 } else { FlashPart::P25q80 });
        soc.periph.cycle_ticks = 1;
        soc.periph.hz = mhz * 1_000_000;
        soc.strict_align = false;
        soc.lcd_timed = fm1_soc::lcd_timed_from_env();
        soc.periph.skip_idle = true;
        soc.cpu1_survives = false;
        let mut cpu = Cpu::new(st.entry);
        cpu.jit_on = true;
        cpu.cost_model = false;
        // the SPL hands cpu0 over in user mode
        cpu.user = true;
        let params = RAM_BASE + 0x7fc00;
        soc.write32(params, params + 0x40);
        cpu.regs[0] = fm1_soc::stock_boot(&mut soc, &st.flash, params, st.board);
        soc.sfc_boot(st.key, st.app_end);
        let pristine = soc.flash.mem.clone();
        if let Some(f) = flash {
            if crate::state::is_sectors(f) {
                // what the firmware wrote, over this package (its own code stays: a newer version keeps its data)
                for (at, d) in crate::state::decode(f, fm1_soc::FLASH_SIZE)? {
                    soc.restore_sector(at, d);
                }
            } else if f.len() == fm1_soc::FLASH_SIZE {
                soc.restore_flash(f); // (a whole image, as the app kept them before 0.15: the same package only)
            }
        }
        Ok(Machine { cpu, cpu1: None, soc, pending_tick: false, pristine })
    }

    fn run(&mut self, n: u32) -> Result<(), String> {
        let jit = self.cpu.jit_on;
        let Machine { cpu, cpu1, soc, pending_tick, .. } = self;
        let r = machine::run_dual(cpu1, soc, n, RAM_SIZE, jit, |soc, k| {
            let t = crate::perf::slice_begin();
            let r = machine::run_blocks(cpu, soc, k, pending_tick);
            crate::perf::slice_end(t);
            r
        });
        if let Some(c1) = cpu1.as_ref() { crate::perf::core1_at(c1.pc); }
        r
    }
}


/// What a controller on the phone's MIDI port does to the emulated FM-1.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum MidiMode {
    /// Only clock, start, continue and stop reach the firmware (a hardware FM-1 running its own
    /// firmware, such as LOOM-8, as the clock master).
    ClockOnly = 0,
    /// Every message goes to the emulated MIDI IN jack as it is.
    Thru = 1,
    /// A profile (fm1-map) turns notes and CCs into the panel's keys, buttons, encoders and
    /// MASTER; what it does not take goes to MIDI IN if the profile says so.
    Panel = 2,
}

impl MidiMode {
    pub fn from_i32(v: i32) -> MidiMode {
        match v {
            1 => MidiMode::Thru,
            2 => MidiMode::Panel,
            _ => MidiMode::ClockOnly,
        }
    }
}

/// a note on or off on channels 1 to 14 (the panel lent by an FM-1 uses 15 and 16)
fn is_seq_note(msg: &[u8]) -> bool {
    msg.len() == 3 && matches!(msg[0] & 0xf0, 0x80 | 0x90) && (msg[0] & 0x0f) < 14
}

enum Cmd {
    Act(Action),
    Midi(Vec<u8>),
    /// MIDI bytes and when they arrived (ms, CLOCK_MONOTONIC: Android's timestamp): the transport bytes are evened out
    MidiAt(Vec<u8>, f64),
    /// bytes straight to the firmware's MIDI IN, whatever the mode (the screen's faders)
    MidiIn(Vec<u8>),
    Mode(MidiMode, Option<Box<Profile>>),
    /// a message to the emulated FM-1 over its USB-MIDI (EMU_USB)
    Usb(Vec<u8>),
}

/// The emulated FM-1 with its USB cable in (fm1-soc usb.rs: a host enumerates it, then MIDI both ways), from the
/// next start: what the firmware manager uses to give a backup to the emulated firmware, by the same protocol as to a
/// real FM-1 (Fm1Backup.kt). Off otherwise: the firmware's USB code costs CPU.
pub static EMU_USB: AtomicBool = AtomicBool::new(false);

/// Splits a MIDI byte stream (as the USB port delivers it) into whole messages: running status,
/// real-time bytes in the middle of a message, SysEx skipped.
#[derive(Default)]
pub struct MidiParser {
    status: u8,
    data: [u8; 2],
    n: usize,
    sysex: bool,
}

fn data_len(status: u8) -> usize {
    match status {
        0x80..=0xbf | 0xe0..=0xef | 0xf2 => 2,
        0xc0..=0xdf | 0xf1 | 0xf3 => 1,
        _ => 0,
    }
}

impl MidiParser {
    pub fn push(&mut self, b: u8, emit: &mut dyn FnMut(&[u8])) {
        if b >= 0xf8 {
            emit(&[b]); // real time: may sit inside another message
            return;
        }
        if b >= 0x80 {
            self.n = 0;
            match b {
                0xf0 => { self.sysex = true; self.status = 0; }
                0xf7 => { self.sysex = false; self.status = 0; }
                0xf6 => { self.sysex = false; self.status = 0; emit(&[b]); }
                _ => { self.sysex = false; self.status = if data_len(b) > 0 { b } else { 0 }; }
            }
            return;
        }
        if self.sysex || self.status == 0 {
            return;
        }
        self.data[self.n] = b;
        self.n += 1;
        let need = data_len(self.status);
        if self.n == need {
            let msg = [self.status, self.data[0], self.data[1]];
            emit(&msg[..need + 1]);
            self.n = 0;
            if self.status >= 0xf0 {
                self.status = 0; // system common has no running status
            }
        }
    }
}

/// Encoder detents (from MIDI, or the screen) are queued and played one at a time, ENC_MIN_MS apart at least: the
/// emulator turns a detent in 8 ms (four contact changes, 2 ms each), and detents handed over together (a few in one
/// message: LOOM-8's PANEL MIDI sends what it read since its last look; or messages bunched by USB and Android) were
/// played back to back, the next one's contacts starting before the last had settled. Chordism then counted 32 to 38
/// for 30 detents: jumps (its knobs also move 3 steps a detent when it reads more than 2 at once). Queued, every way
/// of sending 30 detents counts 30, a fast turn too (30 in 150 ms), and none is dropped: a turn faster than 110
/// detents a second plays a little late (tests/enc_bursts.rs). (0.13 spaced them 20 ms and dropped past 40 waiting:
/// a fast turn lagged and lost travel.)
const ENC_MIN_MS: u64 = 9;
/// Detents handed over together are played at the pace they were turned: spread over the time since the encoder's
/// previous ones (up to ENC_MAX_MS a detent), not back to back at ENC_MIN_MS. A firmware that speeds up when the
/// detents come fast (its acceleration) took a slow turn bunched by USB and Android (4 detents in a packet every
/// 80 ms) for a turn at 111 a second: jumps. After ENC_IDLE_MS without a detent the turn starts afresh (its pace
/// unknown: ENC_MIN_MS); past ENC_BACKLOG waiting, it catches up at ENC_MIN_MS (no lag piling up).
const ENC_MAX_MS: u64 = 40;
const ENC_IDLE_MS: u64 = 250;
const ENC_BACKLOG: i32 = 8;

struct Router {
    mode: MidiMode,
    /// 0.69.2: the profile is the plugged FM-1's panel: the notes it plays on its other channels (its sequencer) still play the firmware
    seq_notes: bool,
    mapper: Option<Mapper>,
    parser: MidiParser,
    outs: Vec<Out>,
    /// detents waiting per encoder (+ clockwise), and the machine cycle the next may go at
    enc_q: [i32; 8],
    enc_due: [u64; 8],
    /// when each encoder's last detents came (machine cycles), and the gap its waiting ones are played at
    enc_seen: [u64; 8],
    enc_gap: [u64; 8],
    /// the machine's time and rate, as of the last tick
    now: u64,
    hz: u64,
    /// the knob speed's leftovers per encoder, in quarter detents (|x| < 4)
    enc_frac: [i32; 8],
    /// the transport bytes (clock, Start, Continue, Stop), scheduled to reach the firmware evenly (clocksync.rs)
    sync: crate::clocksync::ClockSync,
    /// when the bytes being read arrived (ms, CLOCK_MONOTONIC)
    t_arr: f64,
    /// MASTER's top 7 bits from the panel profile's CC (CC 7 on channel 15), for its low 7 bits (CC 39): 14 bits
    pot_msb: Option<(u8, u8)>,
    pot_hi: u8,
    /// 0.69.3 pickup: the panel's MASTER is heard only once it has reached the emulated pot (no jump when the panel is lent)
    pot_armed: bool,
}

/// The knobs' speed, in quarter detents per detent turned: 1 (¼×), 2 (½×), 4 (1×), 8 (2×). It scales KNOB 1-4
/// (matrix encoders 2..5), from the screen and from the FM-1's panel alike; SELECT, ALGORITHM and PRESETS too when
/// [KNOB_SPEED_ALL] is set. A slow speed keeps what is left over: two half turns make a detent.
pub static KNOB_SPEED_Q: AtomicU32 = AtomicU32::new(4);
pub static KNOB_SPEED_ALL: AtomicBool = AtomicBool::new(false);

/// The gap (machine cycles) to play an encoder's waiting detents at: `n` new ones came at `now`, its previous ones at
/// `seen`, `waiting` in all. The time they took to turn, spread over them; at ENC_MIN_MS for a fresh turn or a
/// backlog; ENC_MAX_MS at most.
fn enc_pace(now: u64, seen: u64, n: i32, waiting: i32, hz: u64) -> u64 {
    let ms = hz / 1000;
    let (min, max) = (ms * ENC_MIN_MS, ms * ENC_MAX_MS);
    let since = now.saturating_sub(seen);
    if hz == 0 || seen == 0 || since >= ms * ENC_IDLE_MS || waiting > ENC_BACKLOG || n <= 0 {
        return min;
    }
    (since / n as u64).clamp(min, max)
}

/// `clicks` detents turned at speed `q` (quarters), with `frac` the encoder's leftover: the detents to play.
fn scale_detents(clicks: i32, q: i32, frac: &mut i32) -> i32 {
    if q == 4 {
        return clicks;
    }
    let t = *frac + clicks * q;
    let whole = t / 4;          // (toward zero: what is left keeps the turn's sign)
    *frac = t - whole * 4;
    whole
}

impl Router {
    fn new() -> Self {
        Router { mode: MidiMode::ClockOnly, seq_notes: false, mapper: None, parser: MidiParser::default(), outs: Vec::new(), enc_q: [0; 8], enc_due: [0; 8], enc_seen: [0; 8], enc_gap: [0; 8], now: 0, hz: 0, enc_frac: [0; 8],
                 sync: Default::default(), t_arr: 0.0, pot_msb: None, pot_hi: 0, pot_armed: false }
    }

    fn set_mode(&mut self, m: &mut Machine, mode: MidiMode, profile: Option<Box<Profile>>) {
        // let go of what the old profile holds down
        if let Some(mp) = self.mapper.as_mut() {
            mp.release_all(&mut |o| self.outs.push(o));
        }
        self.flush(m);
        self.enc_q = [0; 8];
        self.enc_gap = [0; 8];
        self.enc_frac = [0; 8];
        self.seq_notes = profile.as_ref().map_or(false, |p| p.name.starts_with("RemoteFM1 panel"));
        self.mapper = profile.map(|p| Mapper::new(*p));
        self.mode = mode;
        self.pot_armed = false;
        self.parser = MidiParser::default();
    }

    fn flush(&mut self, m: &mut Machine) {
        for o in std::mem::take(&mut self.outs) {
            match o {
                Out::Key { id, down, vel } => {
                    if down && id >= fm1_map::KEY0 {
                        m.soc.periph.apply(&Action::KeyVel { vel: vel.clamp(1, 127) });
                    }
                    m.soc.periph.apply(&Action::Key { id, down });
                }
                Out::Enc { enc, clicks } => self.enc(enc, clicks),
                Out::Adc { ch, value } => m.soc.periph.apply(&Action::Adc { ch, value }),
                Out::Midi { bytes, len } => {
                    for &b in &bytes[..len as usize] {
                        m.soc.periph.apply(&Action::Midi { b });
                    }
                }
                _ => {} // Record, Labels, KeysMode, Learned: front-end matters
            }
        }
    }

    fn enc(&mut self, enc: u8, clicks: i32) {
        let i = enc as usize;
        if i >= 8 {
            return;
        }
        let scaled = (2..=5).contains(&i) || KNOB_SPEED_ALL.load(Ordering::Relaxed);
        let n = if scaled { scale_detents(clicks, KNOB_SPEED_Q.load(Ordering::Relaxed) as i32, &mut self.enc_frac[i]) } else { clicks };
        if n == 0 {
            return;
        }
        self.enc_q[i] = (self.enc_q[i] + n).clamp(-1000, 1000);
        self.enc_gap[i] = enc_pace(self.now, self.enc_seen[i], n.abs(), self.enc_q[i].abs(), self.hz);
        self.enc_seen[i] = self.now;
    }

    /// The detents due now, one per encoder (called at each turn of the machine loop).
    fn tick(&mut self, m: &mut Machine) {
        let now = m.soc.periph.cycles;
        self.now = now;
        self.hz = m.soc.periph.hz;
        let min_gap = self.hz / 1000 * ENC_MIN_MS;
        for i in 0..8 {
            let q = self.enc_q[i];
            if q != 0 && now >= self.enc_due[i] {
                m.soc.periph.apply(&Action::Enc { enc: i as u8, clicks: q.signum() });
                self.enc_q[i] -= q.signum();
                self.enc_due[i] = now + self.enc_gap[i].max(min_gap);
            }
        }
    }

    fn bytes(&mut self, m: &mut Machine, sh: &Shared, data: &[u8]) {
        let mut msgs: Vec<([u8; 3], usize)> = Vec::new();
        for &b in data {
            self.parser.push(b, &mut |msg| {
                let mut a = [0u8; 3];
                a[..msg.len()].copy_from_slice(msg);
                msgs.push((a, msg.len()));
            });
        }
        for (a, n) in msgs {
            self.message(m, sh, &a[..n]);
        }
        self.flush(m);
    }

    fn message(&mut self, m: &mut Machine, sh: &Shared, msg: &[u8]) {
        let st = msg[0];
        // transport and clock always reach the firmware (active sensing and reset do not); the pad's clock hears them
        if st == 0xf8 { crate::fx::clock_tick() }
        if st == 0xfa { crate::fx::clock_start(); crate::loops::midi_start(); }
        if st == 0xfb { crate::loops::midi_continue(); }
        if st == 0xfc { crate::loops::midi_stop(); }
        if (0xf8..=0xfc).contains(&st) {
            // to the firmware evenly spaced, a fixed time after they came (clocksync.rs; the machine loop plays them);
            // not when the emulated FM-1 is the master (clock.rs: it keeps its own time, or the app's)
            if !crate::clock::master_emu() { self.sync.push(st, self.t_arr); }
            return;
        }
        if st >= 0xf8 {
            return;
        }
        // for the screen of the app: how many messages came, and the last one
        sh.midi_count.fetch_add(1, Ordering::Relaxed);
        let last = ((st as u32) << 16) | ((*msg.get(1).unwrap_or(&0) as u32) << 8) | (*msg.get(2).unwrap_or(&0) as u32);
        sh.midi_last.store(last, Ordering::Relaxed);
        // a note-on: the loop player's note trigger hears it (it still goes on as before)
        if st & 0xf0 == 0x90 && msg.len() == 3 && msg[2] > 0 { crate::loops::note_on(msg[1]) }

        let panel = self.mode == MidiMode::Panel && m.soc.board == Board::Fm1 && self.mapper.is_some();
        match self.mode {
            MidiMode::ClockOnly => {}
            MidiMode::Panel if panel => {
                let before = self.outs.len();
                let outs = &mut self.outs;
                self.mapper.as_mut().unwrap().feed(msg, &mut |o| outs.push(o));
                // the FM-1's sequencer notes (not the panel's own channels 15 and 16): they play the firmware as in Thru
                if self.seq_notes && self.outs.len() == before && is_seq_note(msg) {
                    for &b in msg { m.soc.periph.apply(&Action::Midi { b }); }
                }
                // pickup: the panel's MASTER pot is dropped until it comes within reach of the emulated pot's value
                if !self.pot_armed {
                    let cur = sh.pot_cur.load(Ordering::Relaxed) as i32;
                    let mut i = before;
                    while i < self.outs.len() {
                        if let Out::Adc { ch, value } = self.outs[i] {
                            if ch == fm1_map::POT_ADC {
                                if (value as i32 - cur).abs() <= 32 { self.pot_armed = true; i += 1; }
                                else { self.outs.remove(i); }
                                continue;
                            }
                        }
                        i += 1;
                    }
                }
                // MASTER: what the panel sets is the screen's pot too (Native.potIn), and a CC 39 after the CC 7 that
                // set it gives its low bits (LOOM-8's PANEL MIDI sends MASTER as CC 7 then CC 39, 14 bits)
                let mut set = None;
                for o in &self.outs[before..] {
                    if let Out::Adc { ch, value } = o { if *ch == fm1_map::POT_ADC { set = Some(*value); } }
                }
                // what the panel presses and turns, for the screen's panel to show it (Native.panelIn)
                for o in &self.outs[before..] {
                    match *o {
                        Out::Key { id, down, .. } if (id as u32) < 64 => {
                            if down { sh.panel_held.fetch_or(1 << id, Ordering::Relaxed); }
                            else { sh.panel_held.fetch_and(!(1u64 << id), Ordering::Relaxed); }
                        }
                        Out::Enc { enc, clicks } if (enc as usize) < 8 => { sh.panel_enc[enc as usize].fetch_add(clicks, Ordering::Relaxed); }
                        _ => {}
                    }
                }
                if let Some(v) = set {
                    self.pot_msb = if st & 0xf0 == 0xb0 && msg.len() == 3 && msg[1] < 32 { Some((st, msg[1])) } else { None };
                    if self.pot_msb.is_some() { self.pot_hi = msg[2]; }
                    sh.pot_in.store(v as u32 | 1 << 16, Ordering::Relaxed);
                    sh.pot_cur.store(v as u32, Ordering::Relaxed);
                } else if let (Some((s7, c7)), true) = (self.pot_msb, msg.len() == 3) {
                    if st == s7 && msg[1] == c7 + 32 {
                        let v = (((self.pot_hi as u32) << 7 | msg[2] as u32) >> 4).min(1023) as u16;
                        let cur = sh.pot_cur.load(Ordering::Relaxed) as i32;
                        if !self.pot_armed && (v as i32 - cur).abs() <= 32 { self.pot_armed = true; }
                        if self.pot_armed {
                            self.outs.push(Out::Adc { ch: fm1_map::POT_ADC, value: v });
                            sh.pot_in.store(v as u32 | 1 << 16, Ordering::Relaxed);
                        }
                    }
                }
            }
            // Thru, or Panel on a board that has no panel to drive (SMK-37): as it comes
            _ => {
                for &b in msg {
                    m.soc.periph.apply(&Action::Midi { b });
                }
            }
        }
    }
}

/// State shared between the machine thread, the audio threads and the UI (through JNI).
/// The mixer's working buffers: sized at the first block and kept (their capacity stays), so a block allocates
/// nothing while no recording is running.
#[derive(Default)]
struct Scratch {
    emu: Vec<i16>, ext: Vec<i16>, extf: Vec<f32>, f2: Vec<f32>, ef: Vec<f32>, xf: Vec<f32>, parts: Vec<f32>, padbus: Vec<f32>,
    eb: Vec<f32>, xb: Vec<f32>, lp: Vec<f32>, rd: Vec<f32>, mix: Vec<f32>, lrec: Vec<f32>, rec: Vec<f32>,
}

/// `v` made `n` zeros long, its capacity kept
fn fit<T: Copy + Default>(v: &mut Vec<T>, n: usize) {
    v.clear();
    v.resize(n, T::default());
}

pub struct Shared {
    /// what the emulated FM-1 sent over its USB-MIDI (EMU_USB), and its product once enumerated
    usb_in: Mutex<VecDeque<Vec<u8>>>,
    usb_product: Mutex<Option<String>>,
    /// MASTER as the panel profile last set it (bit 16: new since the screen read it), for the screen's pot
    pot_in: AtomicU32,
    /// the emulated MASTER pot as it stands (screen or panel), for the pickup
    pot_cur: AtomicU32,
    /// the panel profile's keys and buttons held (bit = matrix id), and each encoder's detents turned (all told)
    panel_held: AtomicU64,
    panel_enc: [AtomicI32; 8],
    /// the clock to the firmware: [spread as it came, as played (ms), how late the trend is put, the delay (ms)]
    clock_info: Mutex<[f32; 4]>,
    emu: Mutex<VecDeque<i16>>,
    ext: Mutex<VecDeque<i16>>,
    lcd: Mutex<Vec<u16>>,
    leds: Mutex<[f32; 41]>,
    status: Mutex<String>,
    quit: AtomicBool,
    /// the engine thread has a performance hint session (ADPF)
    pub hint: AtomicBool,
    started: AtomicBool,
    underruns: AtomicU64,
    ext_underruns: AtomicU64,
    ext_drops: AtomicU64,
    /// several FM-1s (beta, step 1c): the second plugged FM-1, read on its own clock like the first, in its own
    /// queue; off (the default) the mix does not look at it at all
    ext2_on: AtomicBool,
    ext2: Mutex<VecDeque<i16>>,
    ext2_reader: Mutex<crate::dsp::DriftReader>,
    ext2_gain: AtomicU32,
    ext2_underruns: AtomicU64,
    ext2_drops: AtomicU64,
    /// peaks since the last `take_meters`, as i16 magnitudes
    peak_emu: AtomicU32,
    peak_ext: AtomicU32,
    midi_count: AtomicU64,
    midi_last: AtomicU32,
    /// share of the wall time the machine thread spends emulating, in percent
    load: AtomicU32,
    halted: AtomicBool,
    /// what the emulated FM-1 keeps queued at least, and the captured one's target (ms): the latency settings
    /// the emulated FM-1's queue: its setting (the most), the alignment delay on top, low latency, learn again; and
    /// the fewest frames left in it after a read since the learning started (machine_loop learns how little it needs)
    emu_cap_ms: AtomicU32,
    emu_align_ms: AtomicU32,
    emu_low: AtomicBool,
    emu_relearn: AtomicBool,
    emu_min_left: AtomicU64,
    /// what it learned (f32 bits, ms; 0 while learning), for the screen
    emu_learned_ms: AtomicU32,
    /// the captured FM-1's queue: the most it keeps (the setting), the alignment delay on top, low latency (1/0); the
    /// drift reader learns how little it needs under the cap (dsp.rs read_adaptive)
    ext_target_ms: AtomicU32,
    ext_extra_ms: AtomicU32,
    ext_low: AtomicBool,
    ext_relearn: AtomicBool,
    ext_reader: Mutex<crate::dsp::DriftReader>,
    limiter: Mutex<crate::dsp::Limiter>,
    /// for the screen (f32 bits): the captured FM-1's queue (ms), its clock (ppm), the limiter's reduction (dB), the
    /// queue target learned (ms)
    info: [AtomicU32; 4],
    /// the mixer's working buffers, kept from block to block (0.72, step A: no allocation in the audio thread)
    scratch: Mutex<Scratch>,
    /// the EQs: the emulated FM-1, the real one, the master of what plays, the master of what is recorded, the loops
    eq: Mutex<[crate::dsp::Eq3; 10]>,
    /// peaks of what plays (before the limiter) and of what is recorded, as the other peaks
    peak_out: AtomicU32,
    peak_rec: AtomicU32,
    /// the loop player's strip, as the other peaks
    peak_loop: AtomicU32,
    peak_radio: AtomicU32,
    /// the firmware's saved state (state.rs) and its generation, published when the flash settles after a change
    saved: Mutex<Option<(u64, Vec<u8>)>>,
    /// the output's dither noise (dsp::to_i16_dithered): xorshift32's state
    dither: AtomicU32,
}

impl Shared {
    fn new() -> Self {
        Shared {
            usb_in: Mutex::new(VecDeque::new()),
            usb_product: Mutex::new(None),
            pot_in: AtomicU32::new(0),
            pot_cur: AtomicU32::new(1023),
            panel_held: AtomicU64::new(0),
            panel_enc: [const { AtomicI32::new(0) }; 8],
            clock_info: Mutex::new([0.0; 4]),
            emu: Mutex::new(VecDeque::new()),
            ext: Mutex::new(VecDeque::new()),
            lcd: Mutex::new(vec![0u16; 240 * 240]),
            leds: Mutex::new([0.0; 41]),
            status: Mutex::new(String::from("booting")),
            quit: AtomicBool::new(false),
            started: AtomicBool::new(false),
            underruns: AtomicU64::new(0),
            ext_underruns: AtomicU64::new(0),
            ext2_on: AtomicBool::new(false),
            ext2: Mutex::new(VecDeque::new()),
            ext2_reader: Mutex::new(crate::dsp::DriftReader::default()),
            ext2_gain: AtomicU32::new(1f32.to_bits()),
            ext2_underruns: AtomicU64::new(0),
            ext2_drops: AtomicU64::new(0),
            ext_drops: AtomicU64::new(0),
            peak_emu: AtomicU32::new(0),
            peak_ext: AtomicU32::new(0),
            midi_count: AtomicU64::new(0),
            midi_last: AtomicU32::new(0),
            load: AtomicU32::new(0),
            hint: AtomicBool::new(false),
            halted: AtomicBool::new(false),
            emu_cap_ms: AtomicU32::new(EMU_MS_NORMAL),
            emu_align_ms: AtomicU32::new(0),
            emu_low: AtomicBool::new(false),
            emu_relearn: AtomicBool::new(false),
            emu_min_left: AtomicU64::new(u64::MAX),
            emu_learned_ms: AtomicU32::new(0),
            ext_target_ms: AtomicU32::new(EXT_MS_NORMAL),
            ext_extra_ms: AtomicU32::new(0),
            ext_low: AtomicBool::new(false),
            ext_relearn: AtomicBool::new(false),
            ext_reader: Mutex::new(crate::dsp::DriftReader::default()),
            limiter: Mutex::new(crate::dsp::Limiter::default()),
            info: [const { AtomicU32::new(0) }; 4],
            scratch: Mutex::new(Scratch::default()),
            eq: Mutex::new([crate::dsp::Eq3::default(); 10]),
            peak_out: AtomicU32::new(0),
            peak_rec: AtomicU32::new(0),
            peak_loop: AtomicU32::new(0),
            peak_radio: AtomicU32::new(0),
            saved: Mutex::new(None),
            dither: AtomicU32::new(0x9E37_79B9),
        }
    }
}

pub struct Engine {
    shared: Arc<Shared>,
    tx: mpsc::Sender<Cmd>,
    thread: Option<JoinHandle<Vec<u8>>>,
}

fn clamp16(v: f32) -> i16 {
    v.round().clamp(-32768.0, 32767.0) as i16
}

impl Engine {
    /// Boot a firmware package (.fwsc). `flash`: what an earlier run saved (`stop`, `saved_if_changed`: state.rs).
    pub fn start(pkg: &[u8], flash: Option<&[u8]>, mhz: u64, new_chip: bool) -> Result<Engine, String> {
        let mut m = Machine::new(pkg, flash, mhz, new_chip)?;
        crate::clock::reset();
        if EMU_USB.load(Ordering::Relaxed) {
            m.soc.usb_plug(); // (the cable, and the host's frame every millisecond)
        }
        let shared = Arc::new(Shared::new());
        let (tx, rx) = mpsc::channel::<Cmd>();
        let sh = shared.clone();
        let thread = std::thread::Builder::new()
            .name("fm1-machine".into())
            .spawn(move || machine_loop(&mut m, &sh, rx))
            .map_err(|e| e.to_string())?;
        Ok(Engine { shared, tx, thread: Some(thread) })
    }

    /// Stop the machine and return what its firmware saved (state.rs: the sectors it wrote).
    pub fn stop(mut self) -> Vec<u8> {
        self.shared.quit.store(true, Ordering::Relaxed);
        self.thread.take().and_then(|t| t.join().ok()).unwrap_or_default()
    }

    /// What the firmware saved, when it changed since generation `since` (its new generation with it): published
    /// by the machine once the flash has been quiet for a second, so a save is never taken half written.
    pub fn saved_if_changed(&self, since: u64) -> Option<(u64, Vec<u8>)> {
        let g = self.shared.saved.lock().unwrap();
        match g.as_ref() {
            Some((gen, data)) if *gen != since => Some((*gen, data.clone())),
            _ => None,
        }
    }

    pub fn key(&self, id: u8, down: bool) {
        let _ = self.tx.send(Cmd::Act(Action::Key { id, down }));
    }
    /// A note key pressed with a velocity (1..=127), as the panel's touch gives it by the height of the touch.
    pub fn key_vel(&self, id: u8, vel: u8) {
        let _ = self.tx.send(Cmd::Act(Action::KeyVel { vel: vel.clamp(1, 127) }));
        let _ = self.tx.send(Cmd::Act(Action::Key { id, down: true }));
    }
    pub fn enc(&self, enc: u8, clicks: i32) {
        let _ = self.tx.send(Cmd::Act(Action::Enc { enc, clicks }));
    }
    /// The MASTER pot (SARADC channel 4), 0..=1023.
    pub fn pot(&self, value: u16) {
        self.shared.pot_cur.store(value.min(1023) as u32, Ordering::Relaxed);
        let _ = self.tx.send(Cmd::Act(Action::Adc { ch: 4, value: value.min(1023) }));
    }
    /// Raw bytes from the phone's MIDI port (any number of messages, running status allowed).
    /// What reaches the firmware depends on the mode (see [`MidiMode`]).
    pub fn midi(&self, bytes: &[u8]) {
        let _ = self.tx.send(Cmd::Midi(bytes.to_vec()));
    }
    /// Bytes to the firmware's MIDI IN as they are, whatever the mode: what the screen's faders send.
    pub fn midi_in(&self, bytes: &[u8]) {
        let _ = self.tx.send(Cmd::MidiIn(bytes.to_vec()));
    }
    /// The same, with when they arrived (ms, CLOCK_MONOTONIC): the clock is evened out from there.
    pub fn midi_at(&self, bytes: &[u8], t_ms: f64) {
        let _ = self.tx.send(Cmd::MidiAt(bytes.to_vec(), t_ms));
    }
    /// MASTER as the panel last set it (0..1023), once (None when it has not changed since).
    pub fn pot_in(&self) -> Option<u16> {
        let v = self.shared.pot_in.swap(0, Ordering::Relaxed);
        if v >> 16 != 0 { Some((v & 0xffff) as u16) } else { None }
    }
    /// What the panel profile holds (bit = matrix id) and each encoder's detents turned so far.
    pub fn panel_in(&self) -> (u64, [i32; 8]) {
        (self.shared.panel_held.load(Ordering::Relaxed), std::array::from_fn(|i| self.shared.panel_enc[i].load(Ordering::Relaxed)))
    }
    /// [the clock's spread as it came, as played to the firmware (ms), how late the trend is put, the delay (ms)]
    pub fn clock_info(&self) -> [f32; 4] { *self.shared.clock_info.lock().unwrap() }

    /// A whole MIDI message (SysEx included) to the emulated FM-1 over its USB cable (EMU_USB at its start).
    pub fn usb_send(&self, msg: &[u8]) {
        let _ = self.tx.send(Cmd::Usb(msg.to_vec()));
    }
    /// The next whole message the emulated FM-1 sent over USB, if any.
    pub fn usb_take(&self) -> Option<Vec<u8>> {
        self.shared.usb_in.lock().unwrap().pop_front()
    }
    /// The emulated FM-1's USB product string once a host has enumerated it (EMU_USB), else None.
    pub fn usb_product(&self) -> Option<String> {
        self.shared.usb_product.lock().unwrap().clone()
    }

    /// Choose what the MIDI port does. `profile_json` (fm1-map format) is needed for `Panel`.
    pub fn set_midi_mode(&self, mode: MidiMode, profile_json: Option<&str>) -> Result<(), String> {
        let profile = match (mode, profile_json) {
            (MidiMode::Panel, Some(j)) => Some(Box::new(Profile::from_json(j)?)),
            (MidiMode::Panel, None) => return Err("panel mode needs a profile".into()),
            _ => None,
        };
        let _ = self.tx.send(Cmd::Mode(mode, profile));
        Ok(())
    }

    /// (messages received, the last one as 0xSSD1D2), not counting clock and transport.
    pub fn midi_info(&self) -> (u64, u32) {
        (self.shared.midi_count.load(Ordering::Relaxed), self.shared.midi_last.load(Ordering::Relaxed))
    }

    /// Audio captured from the real FM-1 (stereo i16 interleaved, 44.1 kHz).
    pub fn push_capture(&self, samples: &[i16]) {
        let mut q = self.shared.ext.lock().unwrap();
        q.extend(samples.iter().copied());
        // (the drift reader keeps it near its target; this only bounds a queue nobody reads)
        let max = (EXT_CAP_MS * SAMPLES_PER_MS) as usize;
        if q.len() > max {
            let extra = (q.len() - max) & !1;
            q.drain(..extra);
            self.shared.ext_drops.fetch_add(1, Ordering::Relaxed);
        }
    }

    /// Audio of the second plugged FM-1 (beta): as [`push_capture`](Self::push_capture), in its own queue.
    pub fn push_capture2(&self, samples: &[i16]) {
        let mut q = self.shared.ext2.lock().unwrap();
        q.extend(samples.iter().copied());
        let max = (EXT_CAP_MS * SAMPLES_PER_MS) as usize;
        if q.len() > max {
            let extra = (q.len() - max) & !1;
            q.drain(..extra);
            self.shared.ext2_drops.fetch_add(1, Ordering::Relaxed);
        }
    }

    /// The second FM-1 heard or not (beta). Off: its queue and its reader are emptied, the mix is as with one FM-1.
    pub fn set_ext2(&self, on: bool) {
        let sh = &self.shared;
        if !on || !sh.ext2_on.load(Ordering::Relaxed) {
            sh.ext2.lock().unwrap().clear();
            *sh.ext2_reader.lock().unwrap() = crate::dsp::DriftReader::default();
        }
        sh.ext2_on.store(on, Ordering::Relaxed);
    }

    /// The second FM-1's level in the FM-1's strip (0..2), until it has a strip of its own (step 4).
    pub fn set_ext2_gain(&self, g: f32) { self.shared.ext2_gain.store(g.clamp(0.0, 2.0).to_bits(), Ordering::Relaxed); }

    /// The second FM-1: [dry queues, queue trimmed, queued ms, learned ms]
    pub fn ext2_stats(&self) -> [f64; 4] {
        let sh = &self.shared;
        let q = sh.ext2.lock().unwrap().len();
        let r = sh.ext2_reader.lock().unwrap();
        [sh.ext2_underruns.load(Ordering::Relaxed) as f64, sh.ext2_drops.load(Ordering::Relaxed) as f64,
         q as f64 / SAMPLES_PER_MS as f64, r.learned / 44.1]
    }

    /// The latency: [low] small queues (less delay, more risk of crackles); [offset_ms] > 0 delays the real FM-1,
    /// < 0 the emulated one, to line the two up.
    pub fn set_latency(&self, low: bool, offset_ms: i32) {
        let (e, x) = if low { (EMU_MS_LOW, EXT_MS_LOW) } else { (EMU_MS_NORMAL, EXT_MS_NORMAL) };
        let sh = &self.shared;
        let emu_changed = sh.emu_cap_ms.swap(e, Ordering::Relaxed) != e || sh.emu_low.swap(low, Ordering::Relaxed) != low;
        sh.emu_align_ms.store((-offset_ms).max(0) as u32, Ordering::Relaxed);
        if emu_changed { sh.emu_relearn.store(true, Ordering::Relaxed); }
        let changed = sh.ext_target_ms.swap(x, Ordering::Relaxed) != x || sh.ext_low.swap(low, Ordering::Relaxed) != low;
        sh.ext_extra_ms.store(offset_ms.max(0) as u32, Ordering::Relaxed);
        if changed { sh.ext_relearn.store(true, Ordering::Relaxed); }
    }

    /// Fill `out` (stereo i16 interleaved) with the emulated FM-1 and the captured audio, each
    /// with its gain. A source that has nothing queued contributes silence.
    pub fn read_mixed(&self, out: &mut [i16], g_emu: f32, g_ext: f32) {
        self.read_mixed_rec(out, g_emu, g_ext, g_ext)
    }

    /// As [`read_mixed`](Self::read_mixed), with the real FM-1 at `g_ext` in what plays and at `g_ext_rec` in what
    /// is recorded (sent to the FM-1 itself, the output leaves it out; a recording keeps it).
    pub fn read_mixed_rec(&self, out: &mut [i16], g_emu: f32, g_ext: f32, g_ext_rec: f32) {
        let t_start = std::time::Instant::now();
        let mut laps = crate::perf::Laps::new();
        let sh = &self.shared;
        let n = out.len();
        let mut scratch = sh.scratch.lock().unwrap_or_else(|p| p.into_inner());
        let Scratch { emu, ext, extf, f2, ef, xf, parts, padbus, eb, xb, lp, rd, mix, lrec, rec } = &mut *scratch;
        fit(emu, n);
        fit(ext, n);
        {
            let mut q = sh.emu.lock().unwrap();
            let take = q.len().min(n);
            for (i, s) in q.drain(..take).enumerate() {
                emu[i] = s;
            }
            if sh.started.load(Ordering::Relaxed) { sh.emu_min_left.fetch_min((q.len() / 2) as u64, Ordering::Relaxed); }
            // the frame heard now, and the emulated clock there (clock.rs)
            let f0 = crate::clock::EMU_HEAD.fetch_add((take / 2) as u64, Ordering::Relaxed);
            crate::clock::grid(f0, n / 2);
            if take < n && sh.started.load(Ordering::Relaxed) {
                sh.underruns.fetch_add(1, Ordering::Relaxed);
            }
        }
        let ext_late;
        {
            // the real FM-1, read at the phone's clock however its own drifts (dsp.rs): no cut, no repeat
            fit(extf, n & !1);
            // its queue: the setting is the most it keeps; under it, what the USB's unevenness needs (learned in the
            // first seconds), the alignment delay on top
            let fpm = SAMPLES_PER_MS / 2.0;
            let cap = (sh.ext_target_ms.load(Ordering::Relaxed) as f64 * fpm) as usize;
            let extra = (sh.ext_extra_ms.load(Ordering::Relaxed) as f64 * fpm) as usize;
            let low = sh.ext_low.load(Ordering::Relaxed);
            let (margin, floor) = if low { (2.0 * fpm, 4.0 * fpm) } else { (6.0 * fpm, 8.0 * fpm) };
            let mut q = sh.ext.lock().unwrap();
            let mut r = sh.ext_reader.lock().unwrap();
            let relearn = sh.ext_relearn.swap(false, Ordering::Relaxed);
            if relearn { r.relearn(); }
            let was = r.underruns;
            r.read_adaptive(&mut q, &mut extf[..], cap, extra, margin as usize, floor as usize);
            ext_late = r.latency_frames(&q);
            crate::clock::EXT_LATE.store(ext_late.to_bits(), Ordering::Relaxed);
            for (k, v) in [(0, ext_late / 44.1), (1, (r.speed - 1.0) * 1e6), (3, r.learned / 44.1)] {
                sh.info[k].store((v as f32).to_bits(), Ordering::Relaxed);
            }
            if r.underruns != was {
                sh.ext_underruns.fetch_add(1, Ordering::Relaxed);
            }
            drop(r);
            drop(q);
            // (several FM-1s, beta: the second one, on its own clock, joins the first's strip; off, never looked at)
            if sh.ext2_on.load(Ordering::Relaxed) {
                fit(f2, extf.len());
                let mut q2 = sh.ext2.lock().unwrap();
                let mut r2 = sh.ext2_reader.lock().unwrap();
                if relearn { r2.relearn(); }
                let was2 = r2.underruns;
                r2.read_adaptive(&mut q2, &mut f2[..], cap, extra, margin as usize, floor as usize);
                if r2.underruns != was2 { sh.ext2_underruns.fetch_add(1, Ordering::Relaxed); }
                let g2 = f32::from_bits(sh.ext2_gain.load(Ordering::Relaxed));
                for i in 0..extf.len() { extf[i] += f2[i] * g2; }
            }
            for i in 0..extf.len() {
                ext[i] = clamp16(extf[i]);
            }
        }
        // the mixer: each source through its EQ, at its volume and balance; the sum at the master, through its EQ
        use crate::dsp::{eq_db, get_f, lr, BAL_EMU, BAL_EXT, EQ_EMU, EQ_EXT, EQ_LOOP, EQ_MASTER, MASTER};
        let (be, bx, gm) = (get_f(&BAL_EMU), get_f(&BAL_EXT), get_f(&MASTER));
        let ge = lr(g_emu, be, gm);
        let gx = lr(g_ext, bx, gm);
        let gxr = lr(g_ext_rec, bx, gm);
        fit(ef, n);
        fit(xf, n);
        for i in 0..n { ef[i] = emu[i] as f32; xf[i] = ext[i] as f32; }
        let mut eq = sh.eq.lock().unwrap();
        let m_db = eq_db(EQ_MASTER);
        eq[0].set(eq_db(EQ_EMU));
        eq[1].set(eq_db(EQ_EXT));
        eq[2].set(m_db);
        eq[3].set(m_db);
        // the loop player (loops.rs): a part per slot (each its track's effect), and the passage screen's preview
        let n2 = n & !1;
        fit(parts, crate::loops::PARTS * n2);
        laps.skip();
        crate::loops::process_split(&mut parts[..], n2, &xf[..], ext_late);
        crate::scene::process(&mut parts[..], n2);           // the scene player (scene.rs): into the same parts
        // the bank pads (pads.rs): dry into the loops' strip; those with their effect on into their part of padbus
        fit(padbus, crate::pads::PADS * n2);
        crate::pads::process(&mut parts[crate::loops::SLOTS * n2..(crate::loops::SLOTS + 1) * n2], n2, &mut padbus[..]);
        laps.lap(crate::perf::LOOPS);
        eq[0].process(&mut ef[..]);
        eq[1].process(&mut xf[..]);
        // the tracks (fx.rs), each through its effect: the emulated FM-1 (1), the real one (2: only when it plays from
        // the phone; played on the FM-1, its sound does not pass here and the recording keeps it dry), the loops
        // (3-6); then the whole mix (0, "TOUT")
        let phone = gx == gxr;
        let (mut pe, mut px, mut pl) = (0u32, 0u32, 0u32);
        fit(eb, n);
        fit(xb, n);
        for i in 0..n {
            eb[i] = ef[i] * ge[i & 1];
            xb[i] = xf[i] * gx[i & 1];
            pe = pe.max(eb[i].abs() as u32);
            px = px.max(xb[i].abs() as u32);
        }
        // (while the screen changes an effect: a few tries, some microseconds, then this block goes dry rather than late)
        let mut fxb = crate::lock_soon(&crate::fx::ENGINE);
        if let Some(bank) = fxb.as_mut().and_then(|g| g.as_mut()) {
            laps.skip();
            bank.process(1, &mut eb[..]);
            laps.lap(crate::perf::FX0 + 1);
            if phone { bank.process(2, &mut xb[..]); }
            laps.lap(crate::perf::FX0 + 2);
            for k in 0..crate::loops::SLOTS { bank.process(3 + k, &mut parts[k * n2..(k + 1) * n2]); laps.lap(crate::perf::FX0 + 3 + k); }
            // each pad with an effect, through it (its tail rings on after it is turned off)
            for p in 0..crate::pads::PADS {
                if crate::fx::selected(crate::fx::PAD_FIRST + p) >= 0 { bank.process(crate::fx::PAD_FIRST + p, &mut padbus[p * n2..(p + 1) * n2]); }
            }
        }
        // the pads' effects' sound into the loops' strip (dry, when this block had no effect bank)
        if crate::pads::ENABLED.load(Ordering::Relaxed) {
            let dry = &mut parts[crate::loops::SLOTS * n2..(crate::loops::SLOTS + 1) * n2];
            for p in 0..crate::pads::PADS { for k in 0..n2 { dry[k] += padbus[p * n2 + k]; } }
        }
        // each loop's own EQ (off while its three gains are 0), then the loops' strip: their sum through its EQ, at its
        // volume and the master's
        for k in 0..crate::loops::SLOTS {
            eq[5 + k].set(eq_db(crate::dsp::EQ_SLOT0 + k));
            eq[5 + k].process(&mut parts[k * n2..(k + 1) * n2]);
        }
        fit(lp, n2);
        for p in 0..crate::loops::PARTS {
            for k in 0..n2 { lp[k] += parts[p * n2 + k]; }
        }
        eq[4].set(eq_db(EQ_LOOP));
        eq[4].process(&mut lp[..]);
        let lg = f32::from_bits(crate::loops::GAIN.load(Ordering::Relaxed));
        let gl = lr(lg, get_f(&crate::dsp::BAL_LOOP), gm);
        crate::radio::pull_into(rd, n);                      // the web radio's strip (empty when off)
        eq[9].set(eq_db(crate::dsp::EQ_RADIO));             // its EQ (off while flat)
        if !rd.is_empty() { eq[9].process(&mut rd[..]); }
        let pr = rd.iter().fold(0f32, |m, v| m.max(v.abs())) as u32;
        fit(mix, n);
        fit(lrec, n);                                       // the loops' strip as it plays: a file of its own for the recorder
        for i in 0..n {
            let l = if i < n2 { lp[i] * gl[i & 1] } else { 0.0 };
            pl = pl.max(l.abs() as u32);
            lrec[i] = l;
            mix[i] = eb[i] + xb[i] + l + rd.get(i).copied().unwrap_or(0.0);
        }
        if let Some(bank) = fxb.as_mut().and_then(|g| g.as_mut()) { laps.skip(); bank.process(0, &mut mix[..]); laps.lap(crate::perf::FX0); }
        drop(fxb);
        fit(rec, n);
        for i in 0..n {
            // what is recorded: what plays, and the real FM-1 when it plays on the FM-1 itself (not in `mix` then)
            rec[i] = mix[i] + xf[i] * (gxr[i & 1] - gx[i & 1]);
        }
        eq[2].process(&mut mix[..]);
        eq[3].process(&mut rec[..]);
        drop(eq);
        sh.peak_out.fetch_max(mix.iter().fold(0f32, |m, v| m.max(v.abs())) as u32, Ordering::Relaxed);
        sh.peak_rec.fetch_max(rec.iter().fold(0f32, |m, v| m.max(v.abs())) as u32, Ordering::Relaxed);
        if crate::dsp::LIMIT.load(Ordering::Relaxed) {
            laps.skip();
            let mut l = sh.limiter.lock().unwrap();
            l.process(&mut mix[..]);
            sh.info[2].store(l.reduction_db().to_bits(), Ordering::Relaxed);
            drop(l);
            laps.lap(crate::perf::LIMITER);
        } else {
            sh.limiter.lock().unwrap().clear();
        }
        {
            // to 16 bits, dithered where a sample falls between two steps (dsp.rs)
            let mut rng = sh.dither.load(Ordering::Relaxed);
            for i in 0..n {
                out[i] = crate::dsp::to_i16_dithered(mix[i], &mut rng);
            }
            sh.dither.store(rng, Ordering::Relaxed);
        }
        sh.peak_emu.fetch_max(pe, Ordering::Relaxed);
        sh.peak_ext.fetch_max(px, Ordering::Relaxed);
        sh.peak_loop.fetch_max(pl, Ordering::Relaxed);
        sh.peak_radio.fetch_max(pr, Ordering::Relaxed);
        laps.skip();
        // (the recorder's writer takes its own copy: allocated only while a recording runs)
        if crate::recorder::active() {
            crate::recorder::feed_mix_lr(&emu[..], &ext[..], lrec.clone(), rd.clone(), rec.clone());
        }
        drop(scratch);
        laps.lap(crate::perf::RECORDER);
        // the audio thread's load: this block's work against its length (the peak, falling 2 % a block)
        let spent = t_start.elapsed().as_secs_f64();
        crate::perf::add(crate::perf::BLOCK, (spent * 1e9) as u64);
        crate::perf::frames((n / 2) as u64);
        crate::perf::EXT_QUEUE_US.store((ext_late / 44.1 * 1000.0).max(0.0) as u64, Ordering::Relaxed);
        let pct = (spent / ((n / 2).max(1) as f64 / 44100.0) * 100.0) as f32;
        let old = f32::from_bits(crate::fx::AUDIO_LOAD.load(Ordering::Relaxed));
        crate::fx::AUDIO_LOAD.store(pct.max(old * 0.98).to_bits(), Ordering::Relaxed);
    }

    pub fn lcd(&self, out: &mut [u16]) {
        let l = self.shared.lcd.lock().unwrap();
        let n = out.len().min(l.len());
        out[..n].copy_from_slice(&l[..n]);
    }
    pub fn leds(&self) -> [f32; 41] {
        *self.shared.leds.lock().unwrap()
    }
    /// (the captured FM-1's queue in ms, its clock against the phone's in ppm, the limiter's reduction in dB)
    /// (0.99: as the audio thread last wrote them; the screen used to take its locks to read them)
    pub fn audio_info(&self) -> (f64, f64, f32) {
        let v = |k: usize| f32::from_bits(self.shared.info[k].load(Ordering::Relaxed));
        (v(0) as f64, v(1) as f64, v(2))
    }

    /// The emulated FM-1's queue target learned (ms), 0 while it is still learning.
    pub fn emu_learned_ms(&self) -> f32 { f32::from_bits(self.shared.emu_learned_ms.load(Ordering::Relaxed)) }
    /// The captured FM-1's queue target learned (ms, the alignment delay not counted), 0 while it is still learning.
    pub fn ext_learned_ms(&self) -> f32 { f32::from_bits(self.shared.info[3].load(Ordering::Relaxed)) }

    pub fn status(&self) -> String {
        let s = self.shared.status.lock().unwrap().clone();
        format!(
            "{s} | out underruns {} | ext underruns {} drops {}",
            self.shared.underruns.load(Ordering::Relaxed),
            self.shared.ext_underruns.load(Ordering::Relaxed),
            self.shared.ext_drops.load(Ordering::Relaxed)
        )
    }
    /// Share of the time spent emulating, in percent (over 100: the phone cannot keep up).
    pub fn load(&self) -> u32 {
        self.shared.load.load(Ordering::Relaxed)
    }
    /// The machine stopped on an error (see `status`).
    pub fn halted(&self) -> bool {
        self.shared.halted.load(Ordering::Relaxed)
    }
    /// (emulator peak, external peak) in 0..1 since the last call.
    pub fn take_meters(&self) -> (f32, f32) {
        let m = self.take_meters4();
        (m[0].min(1.0), m[1].min(1.0))
    }

    /// As take_meters4, and the loop player's strip fifth.
    pub fn take_meters5(&self) -> [f32; 5] {
        let m = self.take_meters4();
        [m[0], m[1], m[2], m[3], self.shared.peak_loop.swap(0, Ordering::Relaxed) as f32 / 32768.0]
    }

    /// As take_meters5, and the web radio's strip sixth.
    pub fn take_meters6(&self) -> [f32; 6] {
        let m = self.take_meters5();
        [m[0], m[1], m[2], m[3], m[4], self.shared.peak_radio.swap(0, Ordering::Relaxed) as f32 / 32768.0]
    }

    /// The peaks since the last call, 1 = full scale and above it when it would clip: the emulated FM-1, the real
    /// one (each at its volume), what plays (before the limiter), what is recorded.
    pub fn take_meters4(&self) -> [f32; 4] {
        let sh = &self.shared;
        [sh.peak_emu.swap(0, Ordering::Relaxed), sh.peak_ext.swap(0, Ordering::Relaxed),
         sh.peak_out.swap(0, Ordering::Relaxed), sh.peak_rec.swap(0, Ordering::Relaxed)]
            .map(|p| p as f32 / 32768.0)
    }
}

fn machine_loop(m: &mut Machine, sh: &Shared, rx: mpsc::Receiver<Cmd>) -> Vec<u8> {
    let mut router = Router::new();
    let start = Instant::now();
    let mut offset_ms = 0.0f64;
    let mut extra_ms = 0.0f64;      // added after underruns, up to 40 ms; given back a millisecond every CALM_STEP after
    let mut calm_since = Instant::now();
    // the queue's target, learned from how low it falls in the first seconds (0: learning; EMU_LEARN)
    let (mut learned_ms, mut learn_from, mut warm_from) = (0.0f64, None::<Instant>, None::<Instant>);
    let mut underruns_seen = 0u64;
    let mut last_ui = Instant::now();
    let mut last_stat = Instant::now();
    let (mut stat_emu, mut stat_wall) = (0u64, Instant::now());
    let (mut stat_skip, mut stat_starved) = (m.soc.periph.skipped, m.soc.refill.starved);
    let mut stat_prof = [[0u64; 4]; 2];   // 0.64.0: each core's counters at the last stat (`perf::profile`)
    // the flash: looked at twice a second; a change is published once it has stayed the same for a second
    let (mut last_look, mut looked, mut published) = (Instant::now(), m.soc.flash.mem.clone(), m.soc.flash.mem.clone());
    let (mut moved_at, mut gen) = (Instant::now(), 0u64);
    let mut busy = Duration::ZERO;
    // the clock's scheduling (clocksync.rs): the emulated time heard against the phone's clock, smoothed
    let (mut sync_d, mut sync_wall, mut last_sync_info) = (f64::NAN, crate::clocksync::now_ms(), Instant::now());
    let mut sync_since: Option<Instant> = None;
    // the performance hint (ADPF): how long each window's worth of audio took to make
    let mut hint = crate::hint::Hint::for_this_thread();
    sh.hint.store(hint.is_some(), Ordering::Relaxed);
    let (mut hint_busy, mut hint_wall, mut hint_cycles) = (Duration::ZERO, Instant::now(), m.soc.periph.cycles);
    while !sh.quit.load(Ordering::Relaxed) {
        while let Ok(c) = rx.try_recv() {
            match c {
                // (the screen's encoders too: a drag sends several detents at once)
                Cmd::Act(Action::Enc { enc, clicks }) => router.enc(enc, clicks),
                Cmd::Act(a) => m.soc.periph.apply(&a),
                Cmd::Midi(b) => { router.t_arr = crate::clocksync::now_ms(); router.bytes(m, sh, &b) }
                Cmd::MidiAt(b, t) => { router.t_arr = t; router.bytes(m, sh, &b) }
                Cmd::MidiIn(b) => { for &x in &b { m.soc.periph.apply(&Action::Midi { b: x }) } }
                Cmd::Mode(mode, p) => { router.set_mode(m, mode, p); sh.panel_held.store(0, Ordering::Relaxed) }
                Cmd::Usb(b) => m.soc.usb.midi_send(&b),
            }
        }
        if m.soc.usb.cable {
            for ev in m.soc.usb.events.drain(..) {
                let mut p = sh.usb_product.lock().unwrap();
                match ev {
                    fm1_soc::usb::UsbEvent::Configured { product, .. } => *p = Some(product),
                    _ => *p = None,
                }
            }
            let got = m.soc.usb.midi_take();
            if !got.is_empty() && crate::clock::FWD_MIDI.load(Ordering::Relaxed) && !crate::clock::fw_clock() {
                let p = { let q = sh.emu.lock().unwrap(); crate::clock::EMU_HEAD.load(Ordering::Relaxed) + (q.len() / 2) as u64 };
                let wall = crate::clocksync::now_ms();
                for msg in &got { crate::clock::midi_to_ext(p, msg, wall); }
            }
            if !got.is_empty() && crate::clock::fw_clock() {
                // the clock the emulated firmware sends (clock.rs), at the frame it makes now
                // (the queue's length and the head are read together under its lock: the audio thread moves both inside it, and a head
                // read before it took the lock was a block behind when it had just taken one: a tick stamped a few ms early)
                let p = { let q = sh.emu.lock().unwrap(); crate::clock::EMU_HEAD.load(Ordering::Relaxed) + (q.len() / 2) as u64 };
                let wall = crate::clocksync::now_ms();
                for msg in &got { crate::clock::from_emu(p, msg, wall); crate::clock::midi_to_ext(p, msg, wall); }
            }
            if !got.is_empty() {
                let mut q = sh.usb_in.lock().unwrap();
                q.extend(got);
                while q.len() > 4096 { q.pop_front(); }
            }
        }
        router.tick(m);
        let real = start.elapsed().as_secs_f64() * 1000.0 - offset_ms;
        let emu_ms = m.soc.periph.cycles as f64 * 1000.0 / m.soc.periph.hz as f64;
        if real - emu_ms > 250.0 {
            offset_ms += real - emu_ms - LEAD_MS; // too far behind: resync, do not race
        }
        // the queue's target learned (EMU_LEARN after the sound starts): how low it fell under its setting, plus a margin
        if sh.emu_relearn.swap(false, Ordering::Relaxed) { learned_ms = 0.0; learn_from = None; warm_from = None; }
        if learned_ms == 0.0 && sh.started.load(Ordering::Relaxed) {
            // (the first 2 s are the queue filling up and the firmware starting: not watched)
            let warm = *warm_from.get_or_insert_with(Instant::now);
            match learn_from {
                None if warm.elapsed() >= Duration::from_secs(2) => { learn_from = Some(Instant::now()); sh.emu_min_left.store(u64::MAX, Ordering::Relaxed); }
                None => {}
                Some(t) if t.elapsed() >= EMU_LEARN => {
                    let cap = sh.emu_cap_ms.load(Ordering::Relaxed) as f64;
                    let held = cap + sh.emu_align_ms.load(Ordering::Relaxed) as f64 + extra_ms;
                    let left = sh.emu_min_left.load(Ordering::Relaxed);
                    let left_ms = if left == u64::MAX { held } else { left as f64 / 44.1 };
                    let (margin, floor) = if sh.emu_low.load(Ordering::Relaxed) { (4.0, 8.0) } else { (10.0, 20.0) };
                    learned_ms = ((held - left_ms).max(0.0) + margin).clamp(floor, cap);
                    sh.emu_learned_ms.store((learned_ms as f32).to_bits(), Ordering::Relaxed);
                }
                _ => {}
            }
        }
        let u = sh.underruns.load(Ordering::Relaxed);
        if u > underruns_seen {
            extra_ms = (extra_ms + 4.0).min(40.0); // an underrun: queue a little more
            calm_since = Instant::now();
            // and for good, under the setting: 2 ms more than learned (or the setting, when it was still learning)
            let cap = sh.emu_cap_ms.load(Ordering::Relaxed) as f64;
            learned_ms = if learned_ms == 0.0 { cap } else { (learned_ms + 2.0).min(cap) };
            sh.emu_learned_ms.store((learned_ms as f32).to_bits(), Ordering::Relaxed);
        } else if extra_ms > 0.0 && calm_since.elapsed() >= CALM_STEP {
            // ten seconds without one: a millisecond back (it only grew until 0.48: the latency chosen came back
            // only with a new start)
            extra_ms = (extra_ms - 1.0).max(0.0);
            calm_since = Instant::now();
        }
        underruns_seen = u;
        let cap_ms = sh.emu_cap_ms.load(Ordering::Relaxed) as f64;
        let base_ms = if learned_ms > 0.0 { learned_ms.min(cap_ms) } else { cap_ms };
        let target_ms = base_ms + sh.emu_align_ms.load(Ordering::Relaxed) as f64 + extra_ms;
        let queued = sh.emu.lock().unwrap().len();
        let buffered = queued as f64 / SAMPLES_PER_MS;
        // the app's tempo into the emulated firmware (clock.rs), at the frame it makes next
        if crate::clock::app_clock() || crate::clock::app_running() {
            let p = crate::clock::EMU_HEAD.load(Ordering::Relaxed) + (queued / 2) as u64;
            crate::clock::machine(p, crate::fx::bpm_internal(), crate::clocksync::now_ms(), &mut |b| m.soc.periph.apply(&Action::Midi { b }));
        }
        let behind = if m.soc.periph.audio_halves > 0 { buffered < target_ms } else { emu_ms < real + LEAD_MS };
        // the transport bytes due (clocksync.rs): the emulated time heard now is at the head of the audio queue; a
        // byte that came at phone time t is played at emulated time t + (heard - phone) + the queue's length and a
        // little more, so it is always still ahead of the emulator when it is scheduled: the same delay for all
        if m.soc.periph.audio_halves > 0 {
            let wall = crate::clocksync::now_ms();
            let d = emu_ms - buffered - wall;
            let dt = wall - sync_wall;
            sync_wall = wall;
            let since = *sync_since.get_or_insert_with(Instant::now);
            if sync_d.is_nan() || (d - sync_d).abs() > 80.0 { sync_d = d; sync_since = Some(Instant::now()); }
            else if since.elapsed() < Duration::from_secs(6) {
                // (the queue still filling: caught up fast)
                sync_d += (d - sync_d) * (dt / 500.0).min(1.0);
            } else {
                // settled: the offset moves slowly and by at most 0.02 % of the time (0.2 ms a second): it is what the
                // firmware sees as its tempo, a faster catch-up of a few ms made it read 120 as 122 and back
                sync_d += ((d - sync_d) * (dt / 5000.0).min(1.0)).clamp(-dt * 0.0002, dt * 0.0002);
            }
            let k = target_ms + SYNC_MARGIN_MS;
            router.sync.due(emu_ms - sync_d - k, |b| m.soc.periph.apply(&Action::Midi { b }));
            if last_sync_info.elapsed() >= Duration::from_millis(500) {
                last_sync_info = Instant::now();
                let i = router.sync.info();
                *sh.clock_info.lock().unwrap() = [i[0], i[1], i[2], k as f32];
            }
        } else {
            router.sync.flush(|b| m.soc.periph.apply(&Action::Midi { b }));
        }
        if behind {
            let t = Instant::now();
            // a panic in the emulator must not take the app down: it stops the machine, with its reason
            let r = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| m.run(20_000)));
            let took = t.elapsed();
            busy += took;
            hint_busy += took;
            let err = match r {
                Ok(Ok(())) => None,
                Ok(Err(e)) => Some(e),
                Err(p) => Some(p.downcast_ref::<&str>().map(|s| s.to_string())
                    .or_else(|| p.downcast_ref::<String>().cloned()).unwrap_or_else(|| "panic".into())),
            };
            if let Some(e) = err {
                if let Ok(mut st) = sh.status.lock() {
                    *st = format!("halted: {e}");
                }
                sh.halted.store(true, Ordering::Relaxed);
                break;
            }
        } else {
            std::thread::sleep(Duration::from_millis(1));
        }
        if !m.soc.periph.audio.is_empty() {
            let mut q = sh.emu.lock().unwrap();
            q.extend(m.soc.periph.audio.drain(..));
            sh.started.store(true, Ordering::Relaxed);
            let cap = (EMU_CAP_MS * SAMPLES_PER_MS) as usize;
            if q.len() > cap {
                let extra = (q.len() - cap) & !1;
                q.drain(..extra);
                crate::clock::EMU_HEAD.fetch_add((extra / 2) as u64, Ordering::Relaxed);
            }
        }
        if let Some(h) = hint.as_mut() {
            if hint_wall.elapsed() >= crate::hint::WINDOW {
                let made = (m.soc.periph.cycles - hint_cycles) as f64 / m.soc.periph.hz as f64;
                h.report(hint_busy, Duration::from_secs_f64(made));
                hint_busy = Duration::ZERO;
                hint_wall = Instant::now();
                hint_cycles = m.soc.periph.cycles;
            }
        }
        if last_ui.elapsed() >= Duration::from_millis(16) {
            sh.lcd.lock().unwrap().copy_from_slice(&m.soc.lcd.fb);
            *sh.leds.lock().unwrap() = m.soc.periph.led_shown();
            last_ui = Instant::now();
        }
        if last_look.elapsed() >= Duration::from_millis(500) {
            last_look = Instant::now();
            if m.soc.flash.mem != looked {
                looked.copy_from_slice(&m.soc.flash.mem);
                moved_at = Instant::now();
            } else if looked != published && moved_at.elapsed() >= Duration::from_millis(1000) && !m.soc.flash.busy() {
                published.copy_from_slice(&looked);
                gen += 1;
                *sh.saved.lock().unwrap() = Some((gen, crate::state::encode(&m.pristine, &published)));
            }
        }
        if last_stat.elapsed() >= Duration::from_millis(500) {
            let e = m.soc.periph.ms();
            let wall = stat_wall.elapsed();
            let speed = (e - stat_emu) as f64 / wall.as_secs_f64() / 1000.0;
            sh.load.store((busy.as_secs_f64() / wall.as_secs_f64() * 100.0).round() as u32, Ordering::Relaxed);
            crate::perf::emu(busy.as_nanos() as u64, wall.as_nanos() as u64);
            {                                           // 0.63.1: speed, skipped waiting, the firmware's missed refills
                let (sk, sv, hz) = (m.soc.periph.skipped, m.soc.refill.starved, m.soc.periph.hz.max(1));
                crate::perf::speed(e.saturating_sub(stat_emu) * 1000, wall.as_micros() as u64,
                    sk.saturating_sub(stat_skip).saturating_mul(1_000_000) / hz, sv.saturating_sub(stat_starved));
                stat_skip = sk; stat_starved = sv;
            }
            {
                // 0.64.0: the engine's counters while a measure runs. `Cpu::profile` counts the calls into compiled
                // code; switched on only once the core has run a while (its compiled code is made then: made with
                // `profile` on, it would count every helper call by name, slowly, for the machine's whole life).
                let on = crate::perf::profiling();
                let Machine { cpu, cpu1, .. } = &mut *m;
                for (k, c) in [Some(cpu), cpu1.as_mut()].into_iter().enumerate() {
                    let Some(c) = c else { stat_prof[k] = [0; 4]; continue };
                    c.profile = on && c.insn_count > 50_000_000;
                    let now = [c.insn_count, c.jit_insns, c.jit_entries, c.route_hist.iter().sum::<u64>()];
                    if c.profile {
                        let d: Vec<u64> = (0..4).map(|i| now[i].saturating_sub(stat_prof[k][i])).collect();
                        if now[0] >= stat_prof[k][0] { crate::perf::profile(k, d[0], d[1], d[2], d[3]); }
                    }
                    stat_prof[k] = now;
                }
            }
            crate::perf::EMU_QUEUE_US.store((buffered * 1000.0) as u64, Ordering::Relaxed);
            busy = Duration::ZERO;
            *sh.status.lock().unwrap() =
                format!("{:.2}x real time | {} MHz | queued {:.0} ms{}", speed, m.soc.periph.hz / 1_000_000, buffered,
                    if hint.is_some() { " | ADPF" } else { "" });
            stat_emu = e;
            stat_wall = Instant::now();
            last_stat = Instant::now();
        }
    }
    crate::state::encode(&m.pristine, &m.soc.flash.mem)
}

#[cfg(test)]
mod tests {
    /// the panel profile takes the panel's own messages and passes nothing else by itself (a stray CC of the FM-1's knobs must not
    /// reach the firmware's volume); the sequencer's notes are let through by the router (is_seq_note)
    #[test]
    fn the_panel_profile_drops_what_is_not_the_panel() {
        let j = include_str!("../../app/src/main/assets/profiles/remotefm1-panel.json");
        let mut m = Mapper::new(Profile::from_json(j).unwrap());
        let mut run = |msg: &[u8]| { let mut v = Vec::new(); m.feed(msg, &mut |o| v.push(o)); v };
        assert!(!run(&[0xb0, 74, 90]).iter().any(|o| matches!(o, Out::Midi { .. })), "an unmapped CC");
        assert!(!run(&[0x9e, 8, 127]).iter().any(|o| matches!(o, Out::Midi { .. })), "HOME on channel 15");
    }

    use super::MidiParser;
    use fm1_map::{Mapper, Out, Profile};

    #[test]
    fn only_notes_on_the_first_fourteen_channels_are_the_sequencers() {
        use super::is_seq_note;
        assert!(is_seq_note(&[0x90, 60, 100]) && is_seq_note(&[0x8d, 60, 0]));
        assert!(!is_seq_note(&[0x9e, 8, 127]) && !is_seq_note(&[0x9f, 60, 100]), "the panel's channels");
        assert!(!is_seq_note(&[0xb0, 74, 90]) && !is_seq_note(&[0xe0, 0, 64]), "no CC, no bend");
    }

    #[test]
    fn detents_keep_the_pace_they_were_turned_at() {
        use super::enc_pace;
        let hz = 1_000_000;                                     // 1000 cycles a ms
        let ms = |v: u64| v * 1000;
        // 4 detents 80 ms after the last ones: 20 ms apart, as turned
        assert_eq!(enc_pace(ms(1080), ms(1000), 4, 4, hz), ms(20));
        // one detent 30 ms after the last: 30 ms
        assert_eq!(enc_pace(ms(1030), ms(1000), 1, 1, hz), ms(30));
        // a fast turn (3 in 16 ms): no slower than it can play, 9 ms
        assert_eq!(enc_pace(ms(1016), ms(1000), 3, 3, hz), ms(9));
        // slow (one every 200 ms): 40 ms at most, it does not lag
        assert_eq!(enc_pace(ms(1200), ms(1000), 1, 1, hz), ms(40));
        // a fresh turn (nothing for a while), or a backlog: at once
        assert_eq!(enc_pace(ms(2000), ms(1000), 4, 4, hz), ms(9));
        assert_eq!(enc_pace(ms(1080), ms(1000), 4, 12, hz), ms(9));
        assert_eq!(enc_pace(ms(1080), 0, 4, 4, hz), ms(9));
    }

    #[test]
    fn knob_speed_keeps_what_is_left() {
        use super::scale_detents;
        let turn = |q: i32, steps: &[i32]| { let mut f = 0; steps.iter().map(|&c| scale_detents(c, q, &mut f)).sum::<i32>() };
        assert_eq!(turn(4, &[1, 1, 3, -2]), 3);           // 1x: as turned
        assert_eq!(turn(2, &[1; 10]), 5);                 // 1/2x: one detent every two
        assert_eq!(turn(1, &[1; 10]), 2);                 // 1/4x: every four
        assert_eq!(turn(8, &[1, 2, -1]), 4);              // 2x: twice
        assert_eq!(turn(2, &[-1; 6]), -3);                // counter-clockwise alike
        assert_eq!(turn(2, &[1, -1, 1, -1, 1]), 0);       // back and forth on the spot: nothing
        let mut f = 0;
        assert_eq!(scale_detents(1, 2, &mut f), 0);
        assert_eq!(scale_detents(1, 2, &mut f), 1);       // the second half makes it
    }

    fn run(bytes: &[u8]) -> Vec<Vec<u8>> {
        let mut p = MidiParser::default();
        let mut out = Vec::new();
        for &b in bytes {
            p.push(b, &mut |m| out.push(m.to_vec()));
        }
        out
    }

    #[test]
    fn splits_messages_and_keeps_running_status() {
        assert_eq!(run(&[0x9f, 53, 100, 54, 90, 0x8f, 53, 0]), vec![vec![0x9f, 53, 100], vec![0x9f, 54, 90], vec![0x8f, 53, 0]]);
    }

    #[test]
    fn realtime_inside_a_message_and_sysex_skipped() {
        assert_eq!(run(&[0xb0, 7, 0xf8, 100]), vec![vec![0xf8], vec![0xb0, 7, 100]]);
        assert_eq!(run(&[0xf0, 0x7d, 1, 2, 0xf7, 0xc0, 5]), vec![vec![0xc0, 5]]);
    }

    #[test]
    fn data_without_status_is_dropped() {
        assert!(run(&[1, 2, 3]).is_empty());
    }
}
