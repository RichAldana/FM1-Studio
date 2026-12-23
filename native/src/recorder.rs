//! Recording to WAV: the mix as heard (each source at its fader, summed) or the two sources apart (the emulated FM-1
//! and the real one, each as it comes, before its fader).
//!
//! Quality: 16-bit or 24-bit PCM, or 32-bit float; 44.1 kHz (the sources' own rate) or 48 kHz (resampled, for a
//! video or a DAW project at 48 kHz); stereo or mono. The sources are 16-bit at 44.1 kHz: 24-bit and float add no
//! detail to them, but they keep the summed mix and the resampled samples exact, with room above full scale (float).
//!
//! The audio thread (read_mixed) hands each block over as it comes, without waiting (a bounded queue: a block that
//! finds it full is counted as dropped); a writer thread mixes, resamples, encodes and writes. The WAV header is
//! written again with the right sizes when the recording stops. The files are Android's (MediaStore, opened "rw").

use std::fs::File;
use std::io::{BufWriter, Seek, SeekFrom, Write};
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::mpsc::{sync_channel, SyncSender, TrySendError};
use std::sync::{Arc, Mutex};
use std::thread::JoinHandle;

/// The sources' rate.
pub const SRC_RATE: u32 = 44_100;

/// What a file is written as.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub struct Quality {
    /// 16 or 24 (PCM), 32 (float)
    pub bits: u16,
    /// 44100 or 48000
    pub rate: u32,
    /// 1 or 2
    pub channels: u16,
}

impl Quality {
    pub const CD: Quality = Quality { bits: 16, rate: 44_100, channels: 2 };

    pub fn check(&self) -> Result<(), String> {
        if !matches!(self.bits, 16 | 24 | 32) {
            return Err(format!("{} bits: 16, 24 or 32", self.bits));
        }
        if !matches!(self.rate, 44_100 | 48_000) {
            return Err(format!("{} Hz: 44100 or 48000", self.rate));
        }
        if !matches!(self.channels, 1 | 2) {
            return Err(format!("{} channels: 1 or 2", self.channels));
        }
        Ok(())
    }
    fn float(&self) -> bool {
        self.bits == 32
    }
    fn frame_bytes(&self) -> u32 {
        self.channels as u32 * self.bits as u32 / 8
    }
}

/// The header of a WAV file of `frames` frames (`data_bytes` of samples) in quality `q`: 44 bytes for PCM; 58 for
/// float (its "fmt " chunk with an empty extension, and the "fact" chunk float files carry).
pub fn wav_header(q: &Quality, data_bytes: u32, frames: u32) -> Vec<u8> {
    let mut h = Vec::with_capacity(58);
    let fmt_len: u32 = if q.float() { 18 } else { 16 };
    let extra: u32 = if q.float() { 12 } else { 0 }; // the fact chunk
    h.extend(b"RIFF");
    h.extend((4 + 8 + fmt_len + extra + 8).saturating_add(data_bytes).to_le_bytes());
    h.extend(b"WAVEfmt ");
    h.extend(fmt_len.to_le_bytes());
    h.extend((if q.float() { 3u16 } else { 1u16 }).to_le_bytes()); // IEEE float / PCM
    h.extend(q.channels.to_le_bytes());
    h.extend(q.rate.to_le_bytes());
    h.extend((q.rate * q.frame_bytes()).to_le_bytes());
    h.extend((q.frame_bytes() as u16).to_le_bytes());
    h.extend(q.bits.to_le_bytes());
    if q.float() {
        h.extend(0u16.to_le_bytes()); // cbSize
        h.extend(b"fact");
        h.extend(4u32.to_le_bytes());
        h.extend(frames.to_le_bytes());
    }
    h.extend(b"data");
    h.extend(data_bytes.to_le_bytes());
    h
}

/// A WAV file being written: a provisional header first, the real one on [`Wav::finish`]. Samples come as f32 at
/// the 16-bit scale (full scale = 32768), interleaved by the file's channels.
pub struct Wav {
    f: BufWriter<File>,
    q: Quality,
    data_bytes: u64,
    bytes: Vec<u8>,
    /// the 16-bit files' dither (dsp::to_i16_dithered)
    rng: u32,
}

/// What one WAV file can hold (its sizes are 32-bit).
const MAX_DATA: u64 = u32::MAX as u64 - 64;

impl Wav {
    pub fn new(f: File, q: Quality) -> std::io::Result<Wav> {
        let mut f = BufWriter::with_capacity(1 << 16, f);
        f.write_all(&wav_header(&q, 0, 0))?;
        Ok(Wav { f, q, data_bytes: 0, bytes: Vec::new(), rng: 0x2545_F491 })
    }

    pub fn write(&mut self, s: &[f32]) -> std::io::Result<()> {
        let fb = self.q.frame_bytes() as u64;
        let room = ((MAX_DATA - self.data_bytes) / fb) as usize * self.q.channels as usize;
        let s = &s[..s.len().min(room)];
        self.bytes.clear();
        match self.q.bits {
            16 => {
                for &v in s {
                    self.bytes.extend(crate::dsp::to_i16_dithered(v, &mut self.rng).to_le_bytes());
                }
            }
            24 => {
                for &v in s {
                    let x = (v * 256.0).round().clamp(-8_388_608.0, 8_388_607.0) as i32;
                    self.bytes.extend(&x.to_le_bytes()[..3]);
                }
            }
            _ => {
                for &v in s {
                    self.bytes.extend((v / 32768.0).to_le_bytes());
                }
            }
        }
        self.f.write_all(&self.bytes)?;
        self.data_bytes += self.bytes.len() as u64;
        Ok(())
    }

    /// Write the real header and flush to the disk. Returns the frames written.
    pub fn finish(self) -> std::io::Result<u64> {
        let frames = self.data_bytes / self.q.frame_bytes() as u64;
        let q = self.q;
        let mut f = self.f.into_inner().map_err(|e| e.into_error())?;
        f.seek(SeekFrom::Start(0))?;
        f.write_all(&wav_header(&q, self.data_bytes as u32, frames as u32))?;
        f.sync_all()?;
        Ok(frames)
    }
}

/// A streaming resampler, for 44.1 kHz to 48 kHz (the recorder) and for the web radio's streams into 44.1 kHz: the
/// windowed sinc of dsp::SincTable (32 taps). A cubic until 0.48: its images came back as false tones in the highs
/// (docs/AUDIT-son-latence.md). The first output is the first input frame; the last SINC_K input frames wait for more.
pub struct Resampler {
    ch: usize,
    step: f64,
    pos: f64,
    buf: Vec<f32>,
    sinc: crate::dsp::SincTable,
}

impl Resampler {
    pub fn new(ch: usize, from: u32, to: u32) -> Resampler {
        use crate::dsp::SINC_K;
        let fc = 0.95 * (to as f64 / from as f64).min(1.0);
        // SINC_K - 1 silent frames of history before the first sample
        Resampler { ch, step: from as f64 / to as f64, pos: (SINC_K - 1) as f64, buf: vec![0.0; ch * (SINC_K - 1)], sinc: crate::dsp::SincTable::new(fc) }
    }

    pub fn process(&mut self, input: &[f32], out: &mut Vec<f32>) {
        use crate::dsp::SINC_K;
        let ch = self.ch;
        self.buf.extend_from_slice(&input[..input.len() / ch * ch]);
        let frames = self.buf.len() / ch;
        let mut w = [0f32; 2 * SINC_K];
        while (self.pos as usize) + SINC_K < frames {
            let i = self.pos as usize;
            self.sinc.weights(self.pos - i as f64, &mut w);
            let base = (i + 1 - SINC_K) * ch;
            for c in 0..ch {
                let mut acc = 0f32;
                for j in 0..2 * SINC_K { acc += self.buf[base + j * ch + c] * w[j]; }
                out.push(acc);
            }
            self.pos += self.step;
        }
        // keep the history the next position needs
        let keep_from = (self.pos as usize).saturating_sub(SINC_K - 1);
        self.buf.drain(..keep_from * ch);
        self.pos -= keep_from as f64;
    }
}

/// What a file holds.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Source {
    /// the mix, each source at its fader
    Mix,
    /// the emulated FM-1, as it comes
    Emu,
    /// the real FM-1, as it comes
    Ext,
    /// the loops' strip, as it plays (their sum through the strip's EQ, volume and balance)
    Loops,
    /// the web radio's strip, as it comes (radio.rs)
    Radio,
    /// the phone's microphone (mic.rs), recorded only
    Mic,
}

/// One file: its source, and what turns 44.1 kHz stereo into its quality.
struct Track {
    src: Source,
    wav: Wav,
    rs: Option<Resampler>,
    mono: bool,
    /// the mix as heard: limited like the output when the limiter is on (not in float: it keeps everything)
    lim: Option<crate::dsp::Limiter>,
    /// its delay still to leave out at the start (0.98): the mix stays lined up with the other files
    late: usize,
    tmp: Vec<f32>,
    res: Vec<f32>,
}

impl Track {
    fn new(f: File, src: Source, q: Quality, limit: bool) -> std::io::Result<Track> {
        Ok(Track {
            src,
            wav: Wav::new(f, q)?,
            rs: if q.rate != SRC_RATE { Some(Resampler::new(q.channels as usize, SRC_RATE, q.rate)) } else { None },
            mono: q.channels == 1,
            lim: if src == Source::Mix && q.bits != 32 && limit { Some(crate::dsp::Limiter::default()) } else { None },
            late: if src == Source::Mix && q.bits != 32 && limit { crate::dsp::LOOK } else { 0 },
            tmp: Vec::new(),
            res: Vec::new(),
        })
    }

    fn push(&mut self, emu: &[i16], ext: &[i16], loops: &[f32], radio: &[f32], mic: &[i16], mix: &[f32]) -> std::io::Result<()> {
        let n = emu.len().min(ext.len()) & !1;
        let mg = if self.src == Source::Mix && !mic.is_empty() { crate::mic::mix_gain() } else { 0.0 };
        self.tmp.clear();
        for i in 0..n {
            let v = match self.src {
                Source::Mix => if mg > 0.0 { mix[i] + mg * mic.get(i).copied().unwrap_or(0) as f32 } else { mix[i] },
                Source::Emu => emu[i] as f32,
                Source::Ext => ext[i] as f32,
                Source::Loops => loops.get(i).copied().unwrap_or(0.0),
                Source::Radio => radio.get(i).copied().unwrap_or(0.0),
                Source::Mic => mic.get(i).copied().unwrap_or(0) as f32,
            };
            self.tmp.push(v);
        }
        self.write()
    }

    /// what still waits in the limiter, at the end
    fn flush(&mut self) -> std::io::Result<()> {
        if self.lim.is_none() { return Ok(()); }
        self.tmp.clear();
        self.tmp.resize(2 * crate::dsp::LOOK, 0.0);
        self.write()
    }

    fn write(&mut self) -> std::io::Result<()> {
        if let Some(l) = self.lim.as_mut() {
            l.process(&mut self.tmp);
            let k = self.late.min(self.tmp.len() / 2);
            self.tmp.drain(..2 * k);
            self.late -= k;
        }
        if self.mono {
            let m: Vec<f32> = self.tmp.chunks_exact(2).map(|f| 0.5 * (f[0] + f[1])).collect();
            self.tmp = m;
        }
        match self.rs.as_mut() {
            Some(rs) => {
                self.res.clear();
                rs.process(&self.tmp, &mut self.res);
                self.wav.write(&self.res)
            }
            None => self.wav.write(&self.tmp),
        }
    }
}

struct Block {
    emu: Vec<i16>,
    ext: Vec<i16>,
    /// the loops' strip as it plays (empty when the mixer gave none: silence)
    loops: Vec<f32>,
    /// the web radio's strip (empty when off: silence)
    radio: Vec<f32>,
    /// the microphone (empty when off: silence)
    mic: Vec<i16>,
    /// the mix as it is recorded (the mixer's: volumes, balances, EQs), not yet limited
    mix: Vec<f32>,
}

#[derive(Default)]
pub struct Stats {
    /// frames (at 44.1 kHz) handed to the writer
    pub frames: AtomicU64,
    /// blocks lost because the writer was behind
    pub dropped: AtomicU64,
}

/// Where an armed recording is. Armed, it waits for the next bar when something moves (the clock comes, a loop plays),
/// else for the first note (the mix going over [NOTE_DB]); then it records, and ends on the bar `bars` after its start
/// (0: it goes on until it is stopped).
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Gate {
    /// writing (a recording not armed starts here)
    Running { end_beat: f64, max_frames: u64 },
    Waiting { bars: u32 },
    /// its length is reached: nothing more is taken, the app stops it
    Done,
}

/// The first note: the mix over this (dB of full scale) after a stretch of quiet.
pub const NOTE_DB: f32 = -50.0;

/// What triggers an armed recording (`Recorder::trigger`): the bar when something moves, else the mix's first note
/// (as it always was), only the bar, or the first note of one source.
pub const TRIG_AUTO: u8 = 0;
pub const TRIG_BAR: u8 = 1;
pub const TRIG_MIX: u8 = 2;
pub const TRIG_EMU: u8 = 3;
pub const TRIG_EXT: u8 = 4;
pub const TRIG_LOOPS: u8 = 5;
pub const TRIG_RADIO: u8 = 6;
pub const TRIG_MIC: u8 = 7;
/// the trigger the next recording takes (set by the app before it starts one)
pub static ARM_TRIGGER: std::sync::atomic::AtomicU8 = std::sync::atomic::AtomicU8::new(0);

pub struct Recorder {
    tx: Option<SyncSender<Block>>,
    thread: Option<JoinHandle<Result<u64, String>>>,
    pub stats: Arc<Stats>,
    gate: std::cell::Cell<Gate>,
    /// frames taken since the start
    taken: std::cell::Cell<u64>,
    /// what ends the wait of an armed recording (TRIG_*)
    trig: std::cell::Cell<u8>,
}

impl Recorder {
    /// Record `files`: each a file and what it holds, all in quality `q`; the mix limited as the output is.
    pub fn start(files: Vec<(File, Source)>, q: Quality) -> Result<Recorder, String> {
        Self::start_with(files, q, crate::dsp::LIMIT.load(Ordering::Relaxed))
    }

    /// As [`start`](Self::start), [limit]: the mix (16/24-bit) through the limiter.
    pub fn start_with(files: Vec<(File, Source)>, q: Quality, limit: bool) -> Result<Recorder, String> {
        q.check()?;
        let mut tracks = Vec::new();
        for (f, s) in files {
            tracks.push(Track::new(f, s, q, limit).map_err(|e| format!("file: {e}"))?);
        }
        if tracks.is_empty() {
            return Err("no file to record into".into());
        }
        // 256 blocks of ~6 ms: about 1.5 s of slack for a slow storage write
        let (tx, rx) = sync_channel::<Block>(256);
        let thread = std::thread::Builder::new()
            .name("fm1-rec".into())
            .spawn(move || -> Result<u64, String> {
                let mut err: Option<String> = None;
                for b in rx {
                    if err.is_some() {
                        continue; // drain, then report
                    }
                    for t in tracks.iter_mut() {
                        if let Err(e) = t.push(&b.emu, &b.ext, &b.loops, &b.radio, &b.mic, &b.mix) {
                            err = Some(format!("write: {e}"));
                            break;
                        }
                    }
                }
                let mut frames = 0;
                for (k, mut t) in tracks.into_iter().enumerate() {
                    t.flush().map_err(|e| format!("write: {e}"))?;
                    let n = t.wav.finish().map_err(|e| format!("finish: {e}"))?;
                    if k == 0 {
                        frames = n;
                    }
                }
                match err {
                    Some(e) => Err(e),
                    None => Ok(frames),
                }
            })
            .map_err(|e| e.to_string())?;
        Ok(Recorder { tx: Some(tx), thread: Some(thread), stats: Arc::new(Stats::default()),
            gate: std::cell::Cell::new(Gate::Running { end_beat: f64::INFINITY, max_frames: u64::MAX }), taken: std::cell::Cell::new(0),
            trig: std::cell::Cell::new(TRIG_AUTO) })
    }

    /// Armed (`arm`) and for `bars` bars (0: no limit), or running from the first block.
    pub fn arm(self, arm: bool, bars: u32) -> Recorder {
        if arm || bars > 0 {
            self.gate.set(if arm { Gate::Waiting { bars } } else {
                // not armed, but a length: from now to the bar `bars` after the next one's... as armed would, at once
                let (b0, bpf) = grid();
                Gate::Running { end_beat: end_of(b0, bpf, bars, true), max_frames: max_frames(bpf, bars) }
            });
        }
        self
    }

    /// What ends the wait of an armed recording (TRIG_*).
    pub fn trigger(self, t: u8) -> Recorder { self.trig.set(t); self }

    /// 0 recording, 1 armed and waiting, 2 its length reached
    pub fn phase(&self) -> i64 {
        match self.gate.get() { Gate::Running { .. } => 0, Gate::Waiting { .. } => 1, Gate::Done => 2 }
    }

    /// One block from the mixer (`emu` and `ext` stereo interleaved, same length), never waiting.
    pub fn feed(&self, emu: &[i16], ext: &[i16], g_emu: [f32; 2], g_ext: [f32; 2]) {
        let n = emu.len().min(ext.len()) & !1;
        let mix: Vec<f32> = (0..n).map(|i| emu[i] as f32 * g_emu[i & 1] + ext[i] as f32 * g_ext[i & 1]).collect();
        self.feed_mix(emu, ext, mix)
    }

    /// The two sources as they came, and the mix the mixer made of them.
    pub fn feed_mix(&self, emu: &[i16], ext: &[i16], mix: Vec<f32>) {
        self.feed_gated(emu, ext, mix, grid(), MOVING.load(Ordering::Relaxed))
    }

    /// As [`feed_mix`](Self::feed_mix), and the loops' strip as it plays.
    pub fn feed_mix_l(&self, emu: &[i16], ext: &[i16], loops: Vec<f32>, mix: Vec<f32>) {
        self.feed_gated_l(emu, ext, loops, Vec::new(), mix, grid(), MOVING.load(Ordering::Relaxed))
    }

    /// As [`feed_mix_l`](Self::feed_mix_l), and the web radio's strip.
    pub fn feed_mix_lr(&self, emu: &[i16], ext: &[i16], loops: Vec<f32>, radio: Vec<f32>, mix: Vec<f32>) {
        self.feed_gated_l(emu, ext, loops, radio, mix, grid(), MOVING.load(Ordering::Relaxed))
    }

    /// As [`feed_mix`](Self::feed_mix) with the beat grid of this block (its first frame's beat, beats a frame) and
    /// whether anything moves, given.
    pub fn feed_gated(&self, emu: &[i16], ext: &[i16], mix: Vec<f32>, grid: (f64, f64), moving: bool) {
        self.feed_gated_l(emu, ext, Vec::new(), Vec::new(), mix, grid, moving)
    }

    /// As [`feed_gated`](Self::feed_gated) with the loops' strip as it plays (same length as `mix`, or empty).
    pub fn feed_gated_l(&self, emu: &[i16], ext: &[i16], mut loops: Vec<f32>, mut radio: Vec<f32>, mut mix: Vec<f32>, (b0, bpf): (f64, f64), moving: bool) {
        let Some(tx) = self.tx.as_ref() else { return };
        let mut n = emu.len().min(ext.len()).min(mix.len()) & !1;
        // the microphone's share of this block (taken even while waiting: its queue stays in time)
        let mut mic = crate::mic::take(n);
        // the gate: where in this block the recording starts and ends
        let mut from = 0;
        match self.gate.get() {
            Gate::Done => return,
            Gate::Waiting { bars } => {
                let nf = n / 2;
                let t = 32768.0 * 10f32.powf(NOTE_DB / 20.0);
                let over = |v: &[f32], k: usize| v.get(2 * k).map_or(false, |x| x.abs() > t) || v.get(2 * k + 1).map_or(false, |x| x.abs() > t);
                let start = match self.trig.get() {
                    TRIG_BAR => if moving && bpf > 0.0 { bar_start(b0, bpf, nf) } else { None },
                    TRIG_MIX => (0..nf).find(|&k| over(&mix, k)),
                    TRIG_EMU => (0..nf).find(|&k| emu[2 * k].abs() as f32 > t || emu[2 * k + 1].abs() as f32 > t),
                    TRIG_EXT => (0..nf).find(|&k| ext[2 * k].abs() as f32 > t || ext[2 * k + 1].abs() as f32 > t),
                    TRIG_LOOPS => (0..nf).find(|&k| over(&loops, k)),
                    TRIG_RADIO => (0..nf).find(|&k| over(&radio, k)),
                    TRIG_MIC => (0..nf).find(|&k| mic.get(2 * k).map_or(false, |&x| x.abs() as f32 > t) || mic.get(2 * k + 1).map_or(false, |&x| x.abs() as f32 > t)),
                    _ => if moving && bpf > 0.0 { bar_start(b0, bpf, nf) } else { (0..nf).find(|&k| over(&mix, k)) },
                };
                let Some(o) = start else { return };
                from = o * 2;
                self.gate.set(Gate::Running { end_beat: end_of(b0 + o as f64 * bpf, bpf, bars, false), max_frames: max_frames(bpf, bars) });
            }
            Gate::Running { .. } => {}
        }
        if let Gate::Running { end_beat, max_frames } = self.gate.get() {
            // its end: the frame where the bar's beat falls, or (the clock restarted under it) twice its length
            let nf = (n - from) / 2;
            let by_beat = if bpf > 0.0 && end_beat.is_finite() {
                let off = ((end_beat - (b0 + (from / 2) as f64 * bpf)) / bpf).ceil();
                if off >= 0.0 && off < nf as f64 { Some(off as usize) } else { None }
            } else { None };
            let by_len = if max_frames < u64::MAX && self.taken.get() + nf as u64 >= max_frames {
                Some((max_frames - self.taken.get()) as usize)
            } else { None };
            if let Some(e) = [by_beat, by_len].into_iter().flatten().min() {
                n = from + e * 2;
                self.gate.set(Gate::Done);
            }
        }
        if n <= from { return; }
        self.taken.set(self.taken.get() + ((n - from) / 2) as u64);
        let (emu, ext) = (&emu[from..n], &ext[from..n]);
        mix.drain(..from);
        mix.truncate(n - from);
        if !radio.is_empty() {
            radio.drain(..from.min(radio.len()));
            radio.truncate(n - from);
        }
        if !loops.is_empty() {
            loops.drain(..from.min(loops.len()));
            loops.truncate(n - from);
        }
        if !mic.is_empty() {
            mic.drain(..from.min(mic.len()));
            mic.truncate(n - from);
        }
        let n = n - from;
        let b = Block { emu: emu.to_vec(), ext: ext.to_vec(), loops, radio, mic, mix };
        match tx.try_send(b) {
            Ok(()) => {
                self.stats.frames.fetch_add((n / 2) as u64, Ordering::Relaxed);
            }
            Err(TrySendError::Full(_)) | Err(TrySendError::Disconnected(_)) => {
                self.stats.dropped.fetch_add(1, Ordering::Relaxed);
            }
        }
    }

    /// Stop: what is queued is written, the headers are completed. Returns the frames in the first file.
    pub fn stop(mut self) -> Result<u64, String> {
        drop(self.tx.take());
        match self.thread.take() {
            Some(t) => t.join().map_err(|_| "the writer panicked".to_string())?,
            None => Ok(0),
        }
    }
}

/// The loops' beat grid for the block being mixed: (its first frame's beat, beats a frame).
fn grid() -> (f64, f64) {
    use crate::loops::{GRID_B0, GRID_BPF};
    (f64::from_bits(GRID_B0.load(Ordering::Relaxed)), f64::from_bits(GRID_BPF.load(Ordering::Relaxed)))
}
use crate::loops::MOVING;

/// The first frame in `0..nf` where a bar (4 beats) begins.
fn bar_start(b0: f64, bpf: f64, nf: usize) -> Option<usize> {
    let next = (b0 / 4.0 - 1e-9).ceil() * 4.0;
    let off = ((next - b0) / bpf).ceil().max(0.0);
    if off < nf as f64 { Some(off as usize) } else { None }
}

/// The beat the recording ends on: `bars` bars after the beat it starts at (on a bar when something moves, so it ends
/// on a bar too; on the first note else).
fn end_of(start: f64, _bpf: f64, bars: u32, _now: bool) -> f64 {
    if bars == 0 { f64::INFINITY } else { start + 4.0 * bars as f64 }
}

/// A backstop for the end by the beat: twice the bars' length at the tempo it began at.
fn max_frames(bpf: f64, bars: u32) -> u64 {
    if bars == 0 || bpf <= 0.0 { return u64::MAX; }
    (2.0 * 4.0 * bars as f64 / bpf) as u64
}

/// The recording in progress, fed by the mixer.
pub static REC: Mutex<Option<Recorder>> = Mutex::new(None);

/// Called by the mixer for every block: hands it to the recording if there is one (never waits for the lock).
/// The gains are per channel (left, right): the mixer's volume, balance and master.
pub fn feed(emu: &[i16], ext: &[i16], g_emu: [f32; 2], g_ext: [f32; 2]) {
    if let Ok(g) = REC.try_lock() {
        if let Some(r) = g.as_ref() {
            r.feed(emu, ext, g_emu, g_ext);
        }
    }
}

/// A recording runs (or the lock is busy: then it may). The mixer copies its strips for the writer only then.
pub fn active() -> bool {
    crate::lock_soon(&REC).map_or(true, |g| g.is_some())
}

/// As [feed_mix], and the loops' strip as it plays (the mixer's).
pub fn feed_mix_l(emu: &[i16], ext: &[i16], loops: Vec<f32>, mix: Vec<f32>) {
    if let Ok(g) = REC.try_lock() {
        if let Some(r) = g.as_ref() {
            r.feed_mix_l(emu, ext, loops, mix);
        }
    }
}

/// As [feed_mix_l], and the web radio's strip (the mixer's).
pub fn feed_mix_lr(emu: &[i16], ext: &[i16], loops: Vec<f32>, radio: Vec<f32>, mix: Vec<f32>) {
    // (0.99: tried again while the screen reads the recorder's state: the block was left out of the file)
    if let Some(g) = crate::lock_soon(&REC) {
        if let Some(r) = g.as_ref() {
            r.feed_mix_lr(emu, ext, loops, radio, mix);
        }
    }
}

/// As [feed], with the mix made already (the mixer's).
pub fn feed_mix(emu: &[i16], ext: &[i16], mix: Vec<f32>) {
    if let Ok(g) = REC.try_lock() {
        if let Some(r) = g.as_ref() {
            r.feed_mix(emu, ext, mix);
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Read;

    fn tmp(name: &str) -> std::path::PathBuf {
        let d = std::env::temp_dir().join(format!("fm1mix-rec-{}", std::process::id()));
        std::fs::create_dir_all(&d).unwrap();
        d.join(name)
    }

    fn open_rw(p: &std::path::Path) -> File {
        std::fs::OpenOptions::new().read(true).write(true).create(true).truncate(true).open(p).unwrap()
    }

    fn bytes(p: &std::path::Path) -> Vec<u8> {
        let mut b = Vec::new();
        File::open(p).unwrap().read_to_end(&mut b).unwrap();
        b
    }

    fn u32_at(b: &[u8], i: usize) -> u32 {
        u32::from_le_bytes(b[i..i + 4].try_into().unwrap())
    }
    fn u16_at(b: &[u8], i: usize) -> u16 {
        u16::from_le_bytes([b[i], b[i + 1]])
    }

    fn i16s(b: &[u8]) -> Vec<i16> {
        b.chunks_exact(2).map(|c| i16::from_le_bytes([c[0], c[1]])).collect()
    }

    #[test]
    fn pcm_header_is_standard() {
        let h = wav_header(&Quality::CD, 4000, 1000);
        assert_eq!(h.len(), 44);
        assert_eq!(&h[0..4], b"RIFF");
        assert_eq!(u32_at(&h, 4), 36 + 4000);
        assert_eq!(&h[8..16], b"WAVEfmt ");
        assert_eq!(u32_at(&h, 16), 16);
        assert_eq!(u16_at(&h, 20), 1);
        assert_eq!(u16_at(&h, 22), 2);
        assert_eq!(u32_at(&h, 24), 44_100);
        assert_eq!(u32_at(&h, 28), 176_400);
        assert_eq!(u16_at(&h, 32), 4);
        assert_eq!(u16_at(&h, 34), 16);
        assert_eq!(&h[36..40], b"data");
        assert_eq!(u32_at(&h, 40), 4000);
        let h = wav_header(&Quality { bits: 24, rate: 48_000, channels: 1 }, 300, 100);
        assert_eq!((u32_at(&h, 28), u16_at(&h, 32), u16_at(&h, 34)), (144_000, 3, 24));
    }

    #[test]
    fn float_header_has_its_extension_and_fact_chunk() {
        let h = wav_header(&Quality { bits: 32, rate: 48_000, channels: 2 }, 8000, 1000);
        assert_eq!(h.len(), 58);
        assert_eq!(u32_at(&h, 4) as usize, h.len() - 8 + 8000);
        assert_eq!(u32_at(&h, 16), 18);
        assert_eq!(u16_at(&h, 20), 3);
        assert_eq!(u16_at(&h, 36), 0);
        assert_eq!(&h[38..42], b"fact");
        assert_eq!(u32_at(&h, 46), 1000);
        assert_eq!(&h[50..54], b"data");
        assert_eq!(u32_at(&h, 54), 8000);
    }

    #[test]
    fn bad_qualities_are_refused() {
        assert!(Quality { bits: 8, rate: 44_100, channels: 2 }.check().is_err());
        assert!(Quality { bits: 16, rate: 96_000, channels: 2 }.check().is_err());
        assert!(Quality { bits: 16, rate: 44_100, channels: 6 }.check().is_err());
        assert!(Recorder::start(vec![], Quality::CD).is_err());
    }

    #[test]
    fn records_the_mix_at_the_faders() {
        let p = tmp("mix.wav");
        let r = Recorder::start_with(vec![(open_rw(&p), Source::Mix)], Quality::CD, false).unwrap();
        let emu: Vec<i16> = (0..512).map(|i| (i * 10) as i16).collect();
        let ext: Vec<i16> = vec![1000; 512];
        for _ in 0..100 {
            r.feed(&emu, &ext, [0.5; 2], [2.0; 2]);
        }
        r.feed(&[30000, 30000], &[30000, 30000], [1.0; 2], [1.0; 2]); // clipped in 16-bit, not wrapped
        assert_eq!(r.stop().unwrap(), 100 * 256 + 1);
        let b = bytes(&p);
        assert_eq!(u32_at(&b, 40), (100 * 256 + 1) * 4);
        let s = i16s(&b[44..]);
        assert_eq!(s.len(), 100 * 512 + 2);
        assert_eq!(s[0], 2000); // 0 * 0.5 + 1000 * 2
        assert_eq!(s[3], 2015); // 30 * 0.5 + 2000
        assert_eq!(s[s.len() - 1], 32767);
    }

    #[test]
    fn two_tracks_apart_before_the_faders() {
        let (pa, pb) = (tmp("emu.wav"), tmp("fm1.wav"));
        let r = Recorder::start(vec![(open_rw(&pa), Source::Emu), (open_rw(&pb), Source::Ext)], Quality::CD).unwrap();
        for k in 0..50i16 {
            r.feed(&[k, -k, k, -k], &[100 + k, 200 + k, 100 + k, 200 + k], [0.0; 2], [0.0; 2]);
        }
        assert_eq!(r.stop().unwrap(), 100);
        let a = i16s(&bytes(&pa)[44..]);
        let b = i16s(&bytes(&pb)[44..]);
        assert_eq!((a.len(), b.len()), (200, 200));
        assert_eq!((a[4], a[5]), (1, -1)); // the faders at 0 do not touch the tracks
        assert_eq!((b[4], b[5]), (101, 201));
    }

    #[test]
    fn four_files_one_per_source_each_its_own_signal() {
        let ps = [tmp("s-mix.wav"), tmp("s-emu.wav"), tmp("s-ext.wav"), tmp("s-loops.wav")];
        let r = Recorder::start_with(vec![(open_rw(&ps[0]), Source::Mix), (open_rw(&ps[1]), Source::Emu),
            (open_rw(&ps[2]), Source::Ext), (open_rw(&ps[3]), Source::Loops)], Quality::CD, false).unwrap();
        for _ in 0..20 {
            // the mixer's blocks: emu 100, ext 200, loops 300, the mix of them (what is heard) 600
            r.feed_gated_l(&vec![100; 8], &vec![200; 8], vec![300.0; 8], vec![400.0; 8], vec![600.0; 8], (0.0, 0.0), false);
        }
        assert_eq!(r.stop().unwrap(), 80);
        let v: Vec<i16> = ps.iter().map(|p| i16s(&bytes(p)[44..])[10]).collect();
        assert_eq!(v, vec![600, 100, 200, 300]);
    }

    #[test]
    fn radio_file_holds_the_radios_strip_and_is_silent_without_it() {
        let (pa, pb) = (tmp("s-radio.wav"), tmp("s-noradio.wav"));
        let r = Recorder::start_with(vec![(open_rw(&pa), Source::Radio)], Quality::CD, false).unwrap();
        for _ in 0..20 { r.feed_gated_l(&vec![100; 8], &vec![200; 8], Vec::new(), vec![700.0; 8], vec![600.0; 8], (0.0, 0.0), false); }
        r.stop().unwrap();
        assert_eq!(i16s(&bytes(&pa)[44..])[10], 700);
        let r = Recorder::start_with(vec![(open_rw(&pb), Source::Radio)], Quality::CD, false).unwrap();
        r.feed_gated(&vec![100; 8], &vec![200; 8], vec![600.0; 8], (0.0, 0.0), false);
        r.stop().unwrap();
        assert!(i16s(&bytes(&pb)[44..]).iter().all(|&x| x == 0));
    }

    #[test]
    fn loops_file_is_silent_when_the_mixer_gave_none() {
        let p = tmp("s-noloops.wav");
        let r = Recorder::start_with(vec![(open_rw(&p), Source::Loops)], Quality::CD, false).unwrap();
        r.feed_gated(&vec![100; 8], &vec![200; 8], vec![600.0; 8], (0.0, 0.0), false);
        assert_eq!(r.stop().unwrap(), 4);
        assert!(i16s(&bytes(&p)[44..]).iter().all(|&x| x == 0));
    }

    #[test]
    fn mix_in_24_bit_mono_keeps_what_16_bit_would_clip() {
        let p = tmp("m24.wav");
        let q = Quality { bits: 24, rate: 44_100, channels: 1 };
        let r = Recorder::start_with(vec![(open_rw(&p), Source::Mix)], q, false).unwrap();
        r.feed(&[20000, 10000], &[0, 0], [1.0; 2], [0.0; 2]); // mono: (20000 + 10000) / 2 = 15000
        r.feed(&[30000, 30000], &[30000, 30000], [0.6; 2], [0.6; 2]); // 36000: past 16-bit, within 24-bit's scale
        assert_eq!(r.stop().unwrap(), 2);
        let b = bytes(&p);
        assert_eq!(u32_at(&b, 40), 6);
        let s24 = |i: usize| i32::from_le_bytes([0, b[44 + 3 * i], b[45 + 3 * i], b[46 + 3 * i]]) >> 8;
        assert_eq!(s24(0), 15000 * 256);
        assert_eq!(s24(1), 8_388_607); // 36000 * 256 = 9216000: clipped at 24-bit full scale
    }

    #[test]
    fn the_limited_mix_never_clips() {
        let p = tmp("lim.wav");
        let r = Recorder::start_with(vec![(open_rw(&p), Source::Mix)], Quality::CD, true).unwrap();
        let loud: Vec<i16> = (0..512).map(|i| ((i as f32 * 0.07).sin() * 30000.0) as i16).collect();
        for _ in 0..50 {
            r.feed(&loud, &loud, [1.0; 2], [1.0; 2]); // two near-full sources: twice full scale summed
        }
        r.stop().unwrap();
        let s = i16s(&bytes(&p)[44..]);
        let peak = s.iter().map(|v| (*v as i32).abs()).max().unwrap();
        assert!(peak <= 29_200, "limited at -1 dBFS: {peak}");
        assert!(peak > 28_000, "and still loud: {peak}");
    }

    #[test]
    fn float_keeps_values_above_full_scale() {
        let p = tmp("f32.wav");
        let q = Quality { bits: 32, rate: 44_100, channels: 2 };
        let r = Recorder::start_with(vec![(open_rw(&p), Source::Mix)], q, true).unwrap();   // (float: never limited)
        r.feed(&[32767, -16384], &[32767, 0], [1.0; 2], [1.0; 2]);
        assert_eq!(r.stop().unwrap(), 1);
        let b = bytes(&p);
        let f = |i: usize| f32::from_le_bytes(b[58 + 4 * i..62 + 4 * i].try_into().unwrap());
        assert!((f(0) - 65534.0 / 32768.0).abs() < 1e-6, "{}", f(0)); // ~2.0: not clipped
        assert_eq!(f(1), -0.5);
        assert_eq!(u32_at(&b, 46), 1); // fact: 1 frame
    }

    #[test]
    fn resampler_keeps_level_and_pitch() {
        let mut rs = Resampler::new(1, 44_100, 48_000);
        let mut out = Vec::new();
        // 1 s of a 1 kHz sine at 44.1 kHz, fed in odd-sized blocks
        let x: Vec<f32> = (0..44_100).map(|i| (2.0 * std::f32::consts::PI * 1000.0 * i as f32 / 44_100.0).sin() * 10_000.0).collect();
        for c in x.chunks(333) {
            rs.process(c, &mut out);
        }
        assert!((out.len() as i64 - 48_000).abs() <= 20, "{} samples (the last 16 input frames wait for more)", out.len());
        // still 1 kHz: about 2000 sign changes in 1 s
        let crossings = out.windows(2).filter(|w| (w[0] < 0.0) != (w[1] < 0.0)).count();
        assert!((crossings as i64 - 2000).abs() <= 4, "{crossings}");
        // still the same level (the first few samples ramp up from the silent history)
        let peak = out[100..].iter().fold(0f32, |m, v| m.max(v.abs()));
        assert!((peak - 10_000.0).abs() < 60.0, "{peak}");
    }

    /// the 4 bricks that read at another rate share this resampler: the real FM-1 at the phone's clock (dsp::DriftReader,
    /// the same table), the 48 kHz files, the web radio. A 10 kHz sine at a drift's ratio (300 ppm): what is not the
    /// sine, under -70 dB (the cubic until 0.48: -26 dB)
    #[test]
    fn the_sinc_keeps_the_highs_clean_at_a_drifts_ratio() {
        for (from, to) in [(44_100u32, 44_087u32), (44_100, 48_000), (48_000, 44_100)] {
            let mut rs = Resampler::new(1, from, to);
            let f = 10_000.0;
            let x: Vec<f32> = (0..from as usize).map(|i| ((2.0 * std::f64::consts::PI * f * i as f64 / from as f64).sin() * 10_000.0) as f32).collect();
            let mut y = Vec::new();
            for c in x.chunks(256) { rs.process(c, &mut y); }
            // against the ideal: the sine at the output's rate (the first output is the first input frame)
            let seg = &y[2000..y.len() - 2000];
            let err: f64 = seg.iter().enumerate().map(|(k, &v)| {
                let t = (k + 2000) as f64 / to as f64;
                (v as f64 - (2.0 * std::f64::consts::PI * f * t).sin() * 10_000.0).powi(2)
            }).sum::<f64>() / seg.len() as f64;
            let db = 10.0 * (err / (10_000.0f64.powi(2) / 2.0)).log10();
            assert!(db < -70.0, "{from} -> {to}: {db:.1} dB");
        }
    }

    #[test]
    fn records_at_48_khz() {
        let p = tmp("r48.wav");
        let q = Quality { bits: 16, rate: 48_000, channels: 2 };
        let r = Recorder::start(vec![(open_rw(&p), Source::Ext)], q).unwrap();
        let blk = vec![5000i16; 512];
        for _ in 0..(44_100 / 256) {
            r.feed(&blk, &blk, [1.0; 2], [1.0; 2]);
        }
        let frames = r.stop().unwrap();
        // 172 blocks of 256 frames at 44.1 kHz -> x 48/44.1
        let want = 172.0 * 256.0 * 48_000.0 / 44_100.0;
        // (less the last 16 input frames, which wait for what would come next: 17 at 48 kHz)
        assert!((frames as f64 - want).abs() < 24.0, "{frames} vs {want}");
        let b = bytes(&p);
        assert_eq!(u32_at(&b, 24), 48_000);
        let s = i16s(&b[44..]);
        assert!(s[100..].iter().all(|&v| v == 5000), "a constant stays constant");
    }

    #[test]
    fn an_empty_recording_is_a_valid_empty_wav() {
        let p = tmp("empty.wav");
        let r = Recorder::start(vec![(open_rw(&p), Source::Mix)], Quality::CD).unwrap();
        assert_eq!(r.stop().unwrap(), 0);
        assert_eq!(bytes(&p), wav_header(&Quality::CD, 0, 0));
    }

    /// 120 bpm: 2 beats a second, a bar (4 beats) is 2 s = 88200 frames; blocks of 4410 frames (100 ms)
    fn gated(moving: bool, bars: u32, loud_from_block: usize, blocks: usize, b_start: f64) -> u64 {
        let p = tmp(&format!("gate-{moving}-{bars}-{loud_from_block}.wav"));
        let r = Recorder::start_with(vec![(open_rw(&p), Source::Mix)], Quality::CD, false).unwrap().arm(true, bars);
        assert_eq!(r.phase(), 1);
        let bpf = 2.0 / 44_100.0;
        for k in 0..blocks {
            let v = if k >= loud_from_block { 8000.0 } else { 0.0 };
            let b0 = b_start + k as f64 * 4410.0 * bpf;
            r.feed_gated(&vec![0; 8820], &vec![0; 8820], vec![v; 8820], (b0, bpf), moving);
        }
        r.stop().unwrap()
    }

    #[test]
    fn armed_it_starts_on_the_bar_when_something_moves() {
        // from beat 3.0 (half a second to the bar at beat 4): 4 bars of 2 s from there; 100 blocks = 10 s
        let frames = gated(true, 2, 0, 100, 3.0);
        assert!((frames as i64 - 2 * 88_200).abs() <= 2, "{frames}");
        // no length: it goes on to the end of what is fed: 10 s less half a second
        let frames = gated(true, 0, 0, 100, 3.0);
        assert!((frames as i64 - (441_000 - 22_050)).abs() <= 2, "{frames}");
    }

    #[test]
    fn armed_and_still_it_starts_on_the_first_note() {
        // silence for 10 blocks (1 s), then the sound: it begins there, for 3 bars
        let frames = gated(false, 3, 10, 100, 0.5);
        assert!((frames as i64 - 3 * 88_200).abs() <= 2, "{frames}");
        let frames = gated(false, 0, 10, 100, 0.5);
        assert_eq!(frames, 90 * 4410);
    }

    #[test]
    fn armed_on_a_source_it_starts_on_that_sources_first_note_only() {
        let p = tmp("trig.wav");
        let r = Recorder::start(vec![(open_rw(&p), Source::Mix)], Quality::CD).unwrap().arm(true, 0).trigger(TRIG_RADIO);
        let bpf = 2.0 / 44_100.0;
        // the mix is loud but the radio is silent for 10 blocks, then loud
        for k in 0..30 {
            let radio = if k >= 10 { vec![8000.0; 8820] } else { vec![0.0; 8820] };
            r.feed_gated_l(&vec![0; 8820], &vec![0; 8820], Vec::new(), radio, vec![8000.0; 8820], (k as f64 * 4410.0 * bpf, bpf), false);
            if k < 10 { assert_eq!(r.phase(), 1, "block {k}"); }
        }
        assert_eq!(r.phase(), 0);
        assert_eq!(r.stop().unwrap(), 20 * 4410);
    }

    #[test]
    fn the_microphone_is_recorded_alone_and_can_start_an_armed_take() {
        let _g = crate::mic::TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        crate::mic::set_on(true);
        let p = tmp("mic.wav");
        let r = Recorder::start(vec![(open_rw(&p), Source::Mic)], Quality::CD).unwrap().arm(true, 0).trigger(TRIG_MIC);
        let bpf = 2.0 / 44_100.0;
        // the mix is loud, the microphone silent for 5 blocks, then it speaks (mono, 4410 frames a block)
        for k in 0..12 {
            let m = if k >= 5 { vec![9000i16; 4410] } else { vec![0i16; 4410] };
            crate::mic::push(&m, 1);
            r.feed_gated_l(&vec![0; 8820], &vec![0; 8820], Vec::new(), Vec::new(), vec![8000.0; 8820], (k as f64 * 4410.0 * bpf, bpf), false);
            if k < 5 { assert_eq!(r.phase(), 1, "block {k}"); }
        }
        assert_eq!(r.stop().unwrap(), 7 * 4410);
        crate::mic::set_on(false);
        // what the file holds is the microphone, not the mix
        let mut b = Vec::new();
        std::fs::File::open(&p).unwrap().read_to_end(&mut b).unwrap();
        let first = i16::from_le_bytes([b[44], b[45]]);
        assert_eq!(first, 9000);
    }

    #[test]
    fn the_voice_goes_into_the_mix_file_only_when_asked() {
        let _g = crate::mic::TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        let first = |gain: f32| {
            crate::mic::set_on(true);
            crate::mic::set_mix_gain(gain);
            let p = tmp("voice.wav");
            let r = Recorder::start_with(vec![(open_rw(&p), Source::Mix)], Quality::CD, false).unwrap();
            crate::mic::push(&vec![1000i16; 4410], 1);
            r.feed_gated_l(&vec![0; 8820], &vec![0; 8820], Vec::new(), Vec::new(), vec![2000.0; 8820], (0.0, 2.0 / 44_100.0), false);
            r.stop().unwrap();
            crate::mic::set_on(false);
            crate::mic::set_mix_gain(0.0);
            let mut b = Vec::new();
            std::fs::File::open(&p).unwrap().read_to_end(&mut b).unwrap();
            i16::from_le_bytes([b[44], b[45]])
        };
        assert_eq!(first(0.0), 2000);
        let v = first(2.0);
        assert!((v - 4000).abs() <= 2, "{v}");
    }

    #[test]
    fn armed_and_never_triggered_records_nothing() {
        assert_eq!(gated(false, 0, 10_000, 50, 0.0), 0);
    }

    #[test]
    fn the_mixer_feeds_the_recording_in_progress() {
        let p = tmp("global.wav");
        *REC.lock().unwrap() = Some(Recorder::start(vec![(open_rw(&p), Source::Mix)], Quality::CD).unwrap());
        feed(&[1, 2, 3, 4], &[0, 0, 0, 0], [1.0; 2], [1.0; 2]);
        let r = REC.lock().unwrap().take().unwrap();
        assert_eq!(r.stop().unwrap(), 2);
        feed(&[1, 2], &[0, 0], [1.0; 2], [1.0; 2]); // nothing recording: nothing happens
    }
}
