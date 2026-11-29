//! The phone's own output (speaker, headphones, Bluetooth) through AAudio, at the phone's own rate (48 kHz on most):
//! the engine's 44.1 kHz mix resampled here by the windowed sinc (recorder::Resampler), in AAudio's callback, so
//! Android neither resamples it nor takes its slower path (docs/AUDIT-son-latence.md §4.2: Google measured 160 ms for
//! a 44.1 kHz stream against 23 ms for one at the device's rate). Low-latency mode, exclusive (MMAP) when the phone
//! gives it, two bursts of buffer, one more burst each time the stream runs dry (up to 8).
//!
//! The FM-1 is never played through here: it takes 44.1 kHz only, and keeps AudioIo.kt's AudioTrack at 44.1 kHz.
//!
//! libaaudio is looked up at run time (as hint.rs does libandroid), so the library builds and tests on a computer,
//! where [start] says there is no AAudio.

use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};
#[cfg(target_os = "android")]
use std::sync::Mutex;

/// the volumes the callback mixes with (f32 bits): the emulated FM-1, the real one (heard), the real one recorded
pub static G_EMU: AtomicU32 = AtomicU32::new(0x3F80_0000);
pub static G_EXT: AtomicU32 = AtomicU32::new(0x3F80_0000);
pub static G_EXT_REC: AtomicU32 = AtomicU32::new(0x3F80_0000);
/// the stream died (unplugged, taken by another app): the app opens it again
pub static DEAD: AtomicBool = AtomicBool::new(false);
/// frames waiting in the callback's own queue (between the engine's blocks and AAudio's), for the latency
static QUEUED: AtomicU32 = AtomicU32::new(0);
/// frames the engine made for this output, for the screen
pub static MADE: AtomicU64 = AtomicU64::new(0);

/// The mix of one block: `out` stereo 16-bit at 44.1 kHz with the three volumes; false when nothing runs (silence).
pub type MixFn = fn(&mut [i16], f32, f32, f32) -> bool;

/// What the callback owns (it alone touches it while the stream runs).
#[cfg_attr(not(target_os = "android"), allow(dead_code))]
struct Cb {
    mix: MixFn,
    rs: Option<crate::recorder::Resampler>,
    /// 44.1 kHz frames -> output frames
    ratio: f64,
    fifo: VecDeque<f32>,
    blk: Vec<i16>,
    tmp: Vec<f32>,
    res: Vec<f32>,
}

#[cfg_attr(not(target_os = "android"), allow(dead_code))]
impl Cb {
    fn new(mix: MixFn, rate: u32) -> Cb {
        let rs = if rate == 44_100 { None } else { Some(crate::recorder::Resampler::new(2, 44_100, rate)) };
        Cb { mix, rs, ratio: rate as f64 / 44_100.0, fifo: VecDeque::with_capacity(8192), blk: Vec::new(), tmp: Vec::new(), res: Vec::new() }
    }

    /// `n` frames of float stereo for the output (full scale 1)
    fn fill(&mut self, out: &mut [f32], n: usize) {
        let ge = f32::from_bits(G_EMU.load(Ordering::Relaxed));
        let gx = f32::from_bits(G_EXT.load(Ordering::Relaxed));
        let gr = f32::from_bits(G_EXT_REC.load(Ordering::Relaxed));
        let mut guard = 0;
        while self.fifo.len() < 2 * n && guard < 8 {
            guard += 1;
            // just what is missing, at the engine's rate (a frame more for the resampler's rounding)
            let missing = n - self.fifo.len() / 2;
            let want = ((missing as f64 / self.ratio).ceil() as usize + 1).max(16);
            self.blk.clear();
            self.blk.resize(2 * want, 0);
            if !(self.mix)(&mut self.blk, ge, gx, gr) { self.blk.iter_mut().for_each(|v| *v = 0); }
            MADE.fetch_add(want as u64, Ordering::Relaxed);
            self.tmp.clear();
            self.tmp.extend(self.blk.iter().map(|&v| v as f32));
            match self.rs.as_mut() {
                Some(rs) => {
                    self.res.clear();
                    rs.process(&self.tmp, &mut self.res);
                    self.fifo.extend(self.res.iter().copied());
                }
                None => self.fifo.extend(self.tmp.iter().copied()),
            }
        }
        let have = (self.fifo.len() / 2).min(n);
        for (i, v) in self.fifo.drain(..2 * have).enumerate() { out[i] = v * (1.0 / 32768.0); }
        for v in &mut out[2 * have..2 * n] { *v = 0.0; }
        QUEUED.store((self.fifo.len() / 2) as u32, Ordering::Relaxed);
    }
}

#[cfg(target_os = "android")]
mod sys {
    use std::ffi::{c_void, CStr};

    pub type Builder = c_void;
    pub type Stream = c_void;
    pub type DataCb = extern "C" fn(*mut Stream, *mut c_void, *mut c_void, i32) -> i32;
    pub type ErrCb = extern "C" fn(*mut Stream, *mut c_void, i32);

    pub const DIRECTION_OUTPUT: i32 = 0;
    pub const FORMAT_FLOAT: i32 = 2;
    pub const SHARING_EXCLUSIVE: i32 = 0;
    pub const PERF_LOW_LATENCY: i32 = 12;
    pub const USAGE_MEDIA: i32 = 1;
    pub const CONTENT_MUSIC: i32 = 2;
    pub const CLOCK_MONOTONIC: i32 = 1;

    pub struct Api {
        pub create_builder: unsafe extern "C" fn(*mut *mut Builder) -> i32,
        pub set_device: unsafe extern "C" fn(*mut Builder, i32),
        pub set_direction: unsafe extern "C" fn(*mut Builder, i32),
        pub set_channels: unsafe extern "C" fn(*mut Builder, i32),
        pub set_format: unsafe extern "C" fn(*mut Builder, i32),
        pub set_sharing: unsafe extern "C" fn(*mut Builder, i32),
        pub set_perf: unsafe extern "C" fn(*mut Builder, i32),
        pub set_usage: unsafe extern "C" fn(*mut Builder, i32),
        pub set_content: unsafe extern "C" fn(*mut Builder, i32),
        pub set_data_cb: unsafe extern "C" fn(*mut Builder, DataCb, *mut c_void),
        pub set_err_cb: unsafe extern "C" fn(*mut Builder, ErrCb, *mut c_void),
        pub open: unsafe extern "C" fn(*mut Builder, *mut *mut Stream) -> i32,
        pub delete_builder: unsafe extern "C" fn(*mut Builder) -> i32,
        pub start: unsafe extern "C" fn(*mut Stream) -> i32,
        pub stop: unsafe extern "C" fn(*mut Stream) -> i32,
        pub close: unsafe extern "C" fn(*mut Stream) -> i32,
        pub burst: unsafe extern "C" fn(*mut Stream) -> i32,
        pub set_buffer: unsafe extern "C" fn(*mut Stream, i32) -> i32,
        pub get_buffer: unsafe extern "C" fn(*mut Stream) -> i32,
        pub capacity: unsafe extern "C" fn(*mut Stream) -> i32,
        pub rate: unsafe extern "C" fn(*mut Stream) -> i32,
        pub device: unsafe extern "C" fn(*mut Stream) -> i32,
        pub sharing: unsafe extern "C" fn(*mut Stream) -> i32,
        pub perf: unsafe extern "C" fn(*mut Stream) -> i32,
        pub written: unsafe extern "C" fn(*mut Stream) -> i64,
        pub timestamp: unsafe extern "C" fn(*mut Stream, i32, *mut i64, *mut i64) -> i32,
        pub xruns: unsafe extern "C" fn(*mut Stream) -> i32,
        pub to_text: unsafe extern "C" fn(i32) -> *const std::ffi::c_char,
    }

    unsafe fn sym<T>(lib: *mut c_void, name: &CStr) -> Option<T> {
        let p = libc::dlsym(lib, name.as_ptr());
        // SAFETY: T is the C signature `name` has in the NDK's aaudio/AAudio.h
        (!p.is_null()).then(|| std::mem::transmute_copy(&p))
    }

    pub fn load() -> Option<Api> {
        // SAFETY: dlopen / dlsym on the system's libaaudio (API 26 and up; FM1 Mix starts at 31)
        unsafe {
            let lib = libc::dlopen(c"libaaudio.so".as_ptr(), libc::RTLD_NOW);
            if lib.is_null() { return None; }
            Some(Api {
                create_builder: sym(lib, c"AAudio_createStreamBuilder")?,
                set_device: sym(lib, c"AAudioStreamBuilder_setDeviceId")?,
                set_direction: sym(lib, c"AAudioStreamBuilder_setDirection")?,
                set_channels: sym(lib, c"AAudioStreamBuilder_setChannelCount")?,
                set_format: sym(lib, c"AAudioStreamBuilder_setFormat")?,
                set_sharing: sym(lib, c"AAudioStreamBuilder_setSharingMode")?,
                set_perf: sym(lib, c"AAudioStreamBuilder_setPerformanceMode")?,
                set_usage: sym(lib, c"AAudioStreamBuilder_setUsage")?,
                set_content: sym(lib, c"AAudioStreamBuilder_setContentType")?,
                set_data_cb: sym(lib, c"AAudioStreamBuilder_setDataCallback")?,
                set_err_cb: sym(lib, c"AAudioStreamBuilder_setErrorCallback")?,
                open: sym(lib, c"AAudioStreamBuilder_openStream")?,
                delete_builder: sym(lib, c"AAudioStreamBuilder_delete")?,
                start: sym(lib, c"AAudioStream_requestStart")?,
                stop: sym(lib, c"AAudioStream_requestStop")?,
                close: sym(lib, c"AAudioStream_close")?,
                burst: sym(lib, c"AAudioStream_getFramesPerBurst")?,
                set_buffer: sym(lib, c"AAudioStream_setBufferSizeInFrames")?,
                get_buffer: sym(lib, c"AAudioStream_getBufferSizeInFrames")?,
                capacity: sym(lib, c"AAudioStream_getBufferCapacityInFrames")?,
                rate: sym(lib, c"AAudioStream_getSampleRate")?,
                device: sym(lib, c"AAudioStream_getDeviceId")?,
                sharing: sym(lib, c"AAudioStream_getSharingMode")?,
                perf: sym(lib, c"AAudioStream_getPerformanceMode")?,
                written: sym(lib, c"AAudioStream_getFramesWritten")?,
                timestamp: sym(lib, c"AAudioStream_getTimestamp")?,
                xruns: sym(lib, c"AAudioStream_getXRunCount")?,
                to_text: sym(lib, c"AAudio_convertResultToText")?,
            })
        }
    }
}

/// An open output, as the app knows it.
#[cfg(target_os = "android")]
struct Open {
    api: &'static sys::Api,
    stream: *mut std::ffi::c_void,
    cb: *mut Cb,
    rate: u32,
    burst: i32,
    xruns_seen: i32,
}
#[cfg(target_os = "android")]
// SAFETY: the stream and the callback's state are only touched under OUT's lock (and by AAudio's own thread, which
// stops before they are freed)
unsafe impl Send for Open {}

#[cfg(target_os = "android")]
static OUT: Mutex<Option<Open>> = Mutex::new(None);
#[cfg(target_os = "android")]
static API: std::sync::OnceLock<Option<sys::Api>> = std::sync::OnceLock::new();

#[cfg(target_os = "android")]
extern "C" fn data_cb(_s: *mut std::ffi::c_void, user: *mut std::ffi::c_void, data: *mut std::ffi::c_void, frames: i32) -> i32 {
    let n = frames.max(0) as usize;
    // SAFETY: `user` is the Cb this stream was opened with, alive until after the stream is closed; `data` holds
    // `frames` float stereo frames (the format asked for)
    let (cb, out) = unsafe { (&mut *(user as *mut Cb), std::slice::from_raw_parts_mut(data as *mut f32, 2 * n)) };
    cb.fill(out, n);
    0 // AAUDIO_CALLBACK_RESULT_CONTINUE
}

#[cfg(target_os = "android")]
extern "C" fn err_cb(_s: *mut std::ffi::c_void, _u: *mut std::ffi::c_void, _e: i32) {
    DEAD.store(true, Ordering::Relaxed);
}

/// What the open stream is: (rate, frames a burst, buffer frames, exclusive (MMAP), low latency, device id).
pub struct Info {
    pub rate: u32,
    pub burst: i32,
    pub buffer: i32,
    pub exclusive: bool,
    pub low_latency: bool,
    pub device: i32,
}

/// Open the phone's output on `device` (Android's AudioDeviceInfo id; 0: Android's choice) at its own rate, mixing
/// with `mix`; stops one that was open. Err: the reason (no AAudio, the phone refused).
#[cfg(target_os = "android")]
pub fn start(device: i32, mix: MixFn) -> Result<Info, String> {
    stop();
    let api = API.get_or_init(sys::load).as_ref().ok_or("AAudio is not on this phone")?;
    DEAD.store(false, Ordering::Relaxed);
    // SAFETY: AAudio's C API, used as its header says: a builder made, set, opened, deleted; the stream kept
    unsafe {
        let mut b = std::ptr::null_mut();
        let r = (api.create_builder)(&mut b);
        if r != 0 || b.is_null() { return Err(format!("AAudio builder: {r}")); }
        if device > 0 { (api.set_device)(b, device); }
        (api.set_direction)(b, sys::DIRECTION_OUTPUT);
        (api.set_channels)(b, 2);
        (api.set_format)(b, sys::FORMAT_FLOAT);
        (api.set_sharing)(b, sys::SHARING_EXCLUSIVE);   // (MMAP when the phone gives it; shared otherwise)
        (api.set_perf)(b, sys::PERF_LOW_LATENCY);
        (api.set_usage)(b, sys::USAGE_MEDIA);
        (api.set_content)(b, sys::CONTENT_MUSIC);
        // the rate is left to the phone (its own: no resampling by Android); the callback's state is made once it is known
        let cb = Box::into_raw(Box::new(Cb::new(mix, 44_100)));
        (api.set_data_cb)(b, data_cb, cb as *mut _);
        (api.set_err_cb)(b, err_cb, std::ptr::null_mut());
        let mut s = std::ptr::null_mut();
        let r = (api.open)(b, &mut s);
        (api.delete_builder)(b);
        if r != 0 || s.is_null() {
            drop(Box::from_raw(cb));
            let why = std::ffi::CStr::from_ptr((api.to_text)(r)).to_string_lossy().into_owned();
            return Err(format!("AAudio: {why}"));
        }
        let rate = (api.rate)(s).max(8000) as u32;
        *cb = Cb::new(mix, rate);                          // (the stream is not started: the callback is not running)
        let burst = (api.burst)(s).max(16);
        (api.set_buffer)(s, 2 * burst);
        let r = (api.start)(s);
        if r != 0 {
            (api.close)(s);
            drop(Box::from_raw(cb));
            let why = std::ffi::CStr::from_ptr((api.to_text)(r)).to_string_lossy().into_owned();
            return Err(format!("AAudio start: {why}"));
        }
        let info = Info { rate, burst, buffer: (api.get_buffer)(s), exclusive: (api.sharing)(s) == sys::SHARING_EXCLUSIVE,
                          low_latency: (api.perf)(s) == sys::PERF_LOW_LATENCY, device: (api.device)(s) };
        *OUT.lock().unwrap_or_else(|p| p.into_inner()) = Some(Open { api, stream: s, cb, rate, burst, xruns_seen: (api.xruns)(s).max(0) });
        Ok(info)
    }
}

#[cfg(not(target_os = "android"))]
pub fn start(_device: i32, _mix: MixFn) -> Result<Info, String> { Err("AAudio is Android's".into()) }

/// Close the output, if one is open.
pub fn stop() {
    #[cfg(target_os = "android")]
    {
        let o = OUT.lock().unwrap_or_else(|p| p.into_inner()).take();
        if let Some(o) = o {
            // SAFETY: the stream is ours; once closed, AAudio calls the callback no more, and its state can go
            unsafe {
                (o.api.stop)(o.stream);
                (o.api.close)(o.stream);
                drop(Box::from_raw(o.cb));
            }
        }
    }
    QUEUED.store(0, Ordering::Relaxed);
}

/// Looked at by the app twice a second: a stream that ran dry gets a burst more of buffer (up to 8). Returns
/// [open (1/0), dead (1/0), buffer frames, xruns, rate, frames a burst].
pub fn tune() -> [i32; 6] {
    #[cfg(target_os = "android")]
    {
        let mut g = OUT.lock().unwrap_or_else(|p| p.into_inner());
        if let Some(o) = g.as_mut() {
            // SAFETY: the open stream, under the lock
            unsafe {
                let x = (o.api.xruns)(o.stream);
                let mut buf = (o.api.get_buffer)(o.stream);
                if x > o.xruns_seen {
                    o.xruns_seen = x;
                    let cap = (o.api.capacity)(o.stream);
                    let want = (buf + o.burst).min(8 * o.burst).min(cap.max(buf));
                    if want > buf { (o.api.set_buffer)(o.stream, want); buf = (o.api.get_buffer)(o.stream); }
                }
                return [1, DEAD.load(Ordering::Relaxed) as i32, buf, x, o.rate as i32, o.burst];
            }
        }
    }
    [0, DEAD.load(Ordering::Relaxed) as i32, 0, 0, 0, 0]
}

/// How long a frame handed to the output now takes to be heard (ms), from AAudio's timestamp: the frames written and
/// not yet played, and the callback's own queue. None when the stream gives no timestamp yet.
pub fn latency_ms() -> Option<f64> {
    #[cfg(target_os = "android")]
    {
        let g = OUT.lock().unwrap_or_else(|p| p.into_inner());
        let o = g.as_ref()?;
        // SAFETY: the open stream, under the lock
        unsafe {
            let (mut pos, mut t) = (0i64, 0i64);
            if (o.api.timestamp)(o.stream, sys::CLOCK_MONOTONIC, &mut pos, &mut t) != 0 { return None; }
            let mut now = libc::timespec { tv_sec: 0, tv_nsec: 0 };
            libc::clock_gettime(libc::CLOCK_MONOTONIC, &mut now);
            let now = now.tv_sec as i64 * 1_000_000_000 + now.tv_nsec as i64;
            let played = pos as f64 + (now - t) as f64 * o.rate as f64 / 1e9;
            let ms = ((o.api.written)(o.stream) as f64 - played) / o.rate as f64 * 1000.0
                + QUEUED.load(Ordering::Relaxed) as f64 / o.rate as f64 * 1000.0;
            return (0.0..2000.0).contains(&ms).then_some(ms);
        }
    }
    #[allow(unreachable_code)]
    None
}

pub fn set_gains(emu: f32, ext: f32, ext_rec: f32) {
    G_EMU.store(emu.to_bits(), Ordering::Relaxed);
    G_EXT.store(ext.to_bits(), Ordering::Relaxed);
    G_EXT_REC.store(ext_rec.to_bits(), Ordering::Relaxed);
}

#[cfg(test)]
mod tests {
    use super::*;

    fn tone(out: &mut [i16], _: f32, _: f32, _: f32) -> bool {
        // a 1 kHz sine at 44.1 kHz, its phase kept across calls
        static PH: AtomicU64 = AtomicU64::new(0);
        for f in out.chunks_exact_mut(2) {
            let p = PH.fetch_add(1, Ordering::Relaxed) as f64;
            let v = ((2.0 * std::f64::consts::PI * 1000.0 * p / 44_100.0).sin() * 10_000.0).round() as i16;
            f[0] = v; f[1] = v;
        }
        true
    }

    #[test]
    fn the_callback_gives_what_aaudio_asks_at_48_khz_with_little_waiting() {
        let mut cb = Cb::new(tone, 48_000);
        let mut out = vec![0f32; 2 * 192];
        let mut all = Vec::new();
        for k in 0..500 {
            let n = if k % 3 == 0 { 96 } else { 192 };     // (bursts of varying size, as some phones give)
            cb.fill(&mut out[..2 * n], n);
            all.extend(out[..2 * n].iter().step_by(2).copied());
            assert!(cb.fifo.len() / 2 < 64, "the queue between the engine and AAudio stays tiny: {}", cb.fifo.len() / 2);
        }
        // still 1 kHz at 48 kHz, at the same level, nothing missing (every call filled)
        let x = &all[2000..];
        let crossings = x.windows(2).filter(|w| (w[0] < 0.0) != (w[1] < 0.0)).count() as f64;
        let want = 2.0 * 1000.0 * x.len() as f64 / 48_000.0;
        assert!((crossings - want).abs() <= 3.0, "{crossings} vs {want}");
        let peak = x.iter().fold(0f32, |m, v| m.max(v.abs()));
        assert!((peak - 10_000.0 / 32768.0).abs() < 0.003, "{peak}");
    }

    #[test]
    fn at_44_1_khz_nothing_is_resampled() {
        let mut cb = Cb::new(tone, 44_100);
        assert!(cb.rs.is_none());
        let mut out = vec![0f32; 2 * 128];
        cb.fill(&mut out, 128);
        assert!(cb.fifo.len() / 2 <= 17);
    }
}
