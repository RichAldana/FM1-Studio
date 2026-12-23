//! JNI surface: Kotlin class `app.fm1mix.Native`.

use crate::engine::Engine;
use jni::objects::{JByteArray, JClass, JFloatArray, JIntArray, JShortArray, JString};
use jni::sys::{jboolean, jbyteArray, jdouble, jfloat, jint, jstring};
use jni::JNIEnv;
use std::sync::{Mutex, RwLock};

/// The engine. 0.72 (step A): a read-write lock, so the screen's many short calls and the audio callback read it
/// side by side; only a start or a stop takes it alone (and the callback never waits for those: it plays silence).
static ENGINE: RwLock<Option<Engine>> = RwLock::new(None);

fn with<R>(f: impl FnOnce(&Engine) -> R) -> Option<R> {
    let g = ENGINE.read().unwrap_or_else(|p| p.into_inner());
    g.as_ref().map(f)
}

/// As [with], never waiting: None while a start or a stop holds the engine (the audio callback's way)
fn with_now<R>(f: impl FnOnce(&Engine) -> R) -> Option<R> {
    let g = match ENGINE.try_read() {
        Ok(g) => g,
        Err(std::sync::TryLockError::Poisoned(p)) => p.into_inner(),
        Err(std::sync::TryLockError::WouldBlock) => return None,
    };
    g.as_ref().map(f)
}

fn jstr(env: &mut JNIEnv, s: &str) -> jstring {
    env.new_string(s).map(|j| j.into_raw()).unwrap_or(std::ptr::null_mut())
}

/// Boot a package. Returns "" on success, else the error.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_start(
    mut env: JNIEnv, _c: JClass, pkg: JByteArray, flash: JByteArray, mhz: jint, new_chip: jboolean,
) -> jstring {
    let pkg = match env.convert_byte_array(&pkg) {
        Ok(v) => v,
        Err(e) => return jstr(&mut env, &format!("package: {e}")),
    };
    let flash = if flash.is_null() { None } else { env.convert_byte_array(&flash).ok() };
    let mut g = ENGINE.write().unwrap_or_else(|p| p.into_inner());
    if let Some(old) = g.take() {
        old.stop();
    }
    SAVED_SEEN.store(0, std::sync::atomic::Ordering::Relaxed);
    let r = std::panic::catch_unwind(|| Engine::start(&pkg, flash.as_deref(), mhz.max(1) as u64, new_chip != 0))
        .unwrap_or_else(|_| Err("the emulator panicked while booting".into()));
    match r {
        Ok(e) => {
            *g = Some(e);
            drop(g);
            jstr(&mut env, "")
        }
        Err(e) => {
            drop(g);
            jstr(&mut env, &e)
        }
    }
}

/// Stop and return the flash image (null when nothing ran).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_stop(env: JNIEnv, _c: JClass) -> jbyteArray {
    let e = ENGINE.write().unwrap_or_else(|p| p.into_inner()).take();
    match e {
        Some(e) => {
            let flash = e.stop();
            env.byte_array_from_slice(&flash).map(|a| a.into_raw()).unwrap_or(std::ptr::null_mut())
        }
        None => std::ptr::null_mut(),
    }
}

/// the generation of the saved state the app has (savedIfChanged), back to 0 with each machine
static SAVED_SEEN: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);

/// What the firmware saved, when it changed since the last call (state.rs), else null: the app writes it to the
/// firmware's own file, so a crash or a killed app loses a second of it at most.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_savedIfChanged(env: JNIEnv, _c: JClass) -> jbyteArray {
    let since = SAVED_SEEN.load(std::sync::atomic::Ordering::Relaxed);
    match with(|e| e.saved_if_changed(since)).flatten() {
        Some((gen, data)) => {
            SAVED_SEEN.store(gen, std::sync::atomic::Ordering::Relaxed);
            env.byte_array_from_slice(&data).map(|a| a.into_raw()).unwrap_or(std::ptr::null_mut())
        }
        None => std::ptr::null_mut(),
    }
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_key(_e: JNIEnv, _c: JClass, id: jint, down: jboolean) {
    with(|e| e.key(id as u8, down != 0));
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_keyVel(_e: JNIEnv, _c: JClass, id: jint, vel: jint) {
    with(|e| e.key_vel(id as u8, vel.clamp(1, 127) as u8));
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_enc(_e: JNIEnv, _c: JClass, enc: jint, clicks: jint) {
    with(|e| e.enc(enc as u8, clicks));
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_pot(_e: JNIEnv, _c: JClass, value: jint) {
    with(|e| e.pot(value.clamp(0, 1023) as u16));
}

/// MIDI bytes straight to the firmware's MIDI IN, whatever the mode (the screen's faders).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_midiIn(env: JNIEnv, _c: JClass, bytes: JByteArray, len: jint) {
    let n = len.max(0) as usize;
    let mut buf = vec![0i8; n];
    if env.get_byte_array_region(&bytes, 0, &mut buf).is_ok() {
        let b: Vec<u8> = buf.iter().map(|&x| x as u8).collect();
        with(|e| e.midi_in(&b));
    }
}

/// MIDI bytes and when they arrived (Android's timestamp, System.nanoTime's clock): the transport is evened out.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_midiAt(env: JNIEnv, _c: JClass, bytes: JByteArray, len: jint, t_ns: jni::sys::jlong) {
    let n = len.max(0) as usize;
    let mut buf = vec![0i8; n];
    if env.get_byte_array_region(&bytes, 0, &mut buf).is_ok() {
        let b: Vec<u8> = buf.iter().map(|&x| x as u8).collect();
        let now = crate::clocksync::now_ms();
        let t = t_ns as f64 / 1e6;
        // (a timestamp of another clock, or none: now)
        let t = if t_ns > 0 && (t - now).abs() < 1000.0 { t } else { now };
        with(|e| e.midi_at(&b, t));
    }
}

/// MASTER as the panel profile last set it (0..1023), or -1 when it has not changed since the last call.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_potIn(_e: JNIEnv, _c: JClass) -> jint {
    with(|e| e.pot_in()).flatten().map_or(-1, |v| v as jint)
}

/// out = [the clock's spread as it came, as played to the firmware (ms), how late the trend is put, the delay (ms)]
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_clockInfo(env: JNIEnv, _c: JClass, out: JFloatArray) {
    if let Some(i) = with(|e| e.clock_info()) {
        let _ = env.set_float_array_region(&out, 0, &i);
    }
}

/// out (10) = [held ids 0..31, held ids 32..63 (bits), then each encoder's detents turned so far (8)]: what the
/// plugged FM-1's panel (PANEL MIDI, through the panel profile) presses and turns, for the screen's panel.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_panelIn(env: JNIEnv, _c: JClass, out: jni::objects::JIntArray) {
    if let Some((held, enc)) = with(|e| e.panel_in()) {
        let mut v = [0i32; 10];
        v[0] = held as u32 as i32;
        v[1] = (held >> 32) as u32 as i32;
        v[2..].copy_from_slice(&enc);
        let _ = env.set_int_array_region(&out, 0, &v);
    }
}

/// The loops follow the FM-1's Start, Continue and Stop (loops.rs).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopFollow(_e: JNIEnv, _c: JClass, on: jboolean) {
    crate::loops::set_follow(on != 0);
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_midi(env: JNIEnv, _c: JClass, bytes: JByteArray, len: jint) {
    let n = len.max(0) as usize;
    let mut buf = vec![0i8; n];
    if env.get_byte_array_region(&bytes, 0, &mut buf).is_ok() {
        let b: Vec<u8> = buf.iter().map(|&x| x as u8).collect();
        with(|e| e.midi(&b));
    }
}

/// Fill `out` (stereo interleaved) with the mix. Returns the number of samples written.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_readMixed(
    env: JNIEnv, _c: JClass, out: JShortArray, g_emu: jfloat, g_ext: jfloat, g_ext_rec: jfloat,
) -> jint {
    let n = env.get_array_length(&out).unwrap_or(0).max(0) as usize;
    let mut buf = vec![0i16; n];
    if with(|e| e.read_mixed_rec(&mut buf, g_emu, g_ext, g_ext_rec)).is_none() {
        // nothing running: silence (and the caller's thread must not spin)
        std::thread::sleep(std::time::Duration::from_millis(5));
    }
    let _ = env.set_short_array_region(&out, 0, &buf);
    n as jint
}

// ------------------------------------------------------------------ the phone's own output (out.rs: AAudio, its rate)

/// what out.rs's callback mixes with: the engine's block, or false when nothing runs
fn mix_out(buf: &mut [i16], ge: f32, gx: f32, gr: f32) -> bool {
    with_now(|e| e.read_mixed_rec(buf, ge, gx, gr)).is_some()
}

/// Open the phone's output on `device` (an AudioDeviceInfo id, 0: Android's choice) at its own rate. Returns
/// "rate burst buffer exclusive lowLatency device" (numbers, 1/0 for the flags), or "!" and the reason.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_outStart(mut env: JNIEnv, _c: JClass, device: jint) -> jstring {
    let s = match crate::out::start(device, mix_out) {
        Ok(i) => format!("{} {} {} {} {} {}", i.rate, i.burst, i.buffer, i.exclusive as i32, i.low_latency as i32, i.device),
        Err(e) => format!("!{e}"),
    };
    jstr(&mut env, &s)
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_outStop(_e: JNIEnv, _c: JClass) { crate::out::stop() }

/// The volumes the phone's output mixes with (as readMixed's).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_outGains(_e: JNIEnv, _c: JClass, g_emu: jfloat, g_ext: jfloat, g_ext_rec: jfloat) {
    crate::out::set_gains(g_emu, g_ext, g_ext_rec)
}

/// out = [open, dead, buffer frames, xruns, rate, frames a burst] (and a burst more of buffer after an xrun)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_outTune(env: JNIEnv, _c: JClass, out: jni::objects::JIntArray) {
    let _ = env.set_int_array_region(&out, 0, &crate::out::tune());
}

/// out = [the emulated FM-1's queue target learned (ms), the captured one's (ms)]: 0 while learning (engine.rs, dsp.rs)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_queuesLearned(env: JNIEnv, _c: JClass, out: JFloatArray) {
    let v = with(|e| [e.emu_learned_ms(), e.ext_learned_ms()]).unwrap_or([0.0, 0.0]);
    let _ = env.set_float_array_region(&out, 0, &v);
}

/// How long a frame takes to be heard on the phone's output (ms), or -1 when not known.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_outLatencyMs(_e: JNIEnv, _c: JClass) -> jfloat {
    crate::out::latency_ms().map(|v| v as f32).unwrap_or(-1.0)
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_pushCapture(env: JNIEnv, _c: JClass, buf: JShortArray, n: jint) {
    let n = n.max(0) as usize;
    let mut tmp = vec![0i16; n];
    if env.get_short_array_region(&buf, 0, &mut tmp).is_ok() {
        with(|e| e.push_capture(&tmp));
    }
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_lcd(env: JNIEnv, _c: JClass, out: JShortArray) {
    let n = env.get_array_length(&out).unwrap_or(0).max(0) as usize;
    let mut px = vec![0u16; n];
    if with(|e| e.lcd(&mut px)).is_some() {
        let s: Vec<i16> = px.iter().map(|&v| v as i16).collect();
        let _ = env.set_short_array_region(&out, 0, &s);
    }
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_leds(env: JNIEnv, _c: JClass, out: JFloatArray) {
    if let Some(l) = with(|e| e.leds()) {
        let _ = env.set_float_array_region(&out, 0, &l);
    }
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_meters(env: JNIEnv, _c: JClass, out: JFloatArray) {
    crate::pads::sweep();      // (asked for with each refresh of the screen: off the audio thread)
    // [emulated, real, what plays, what is recorded, the loops]: 2 values (0..1), 4 or 5 (above 1: it would clip)
    let n = env.get_array_length(&out).unwrap_or(2).clamp(0, 6) as usize;
    if n >= 6 {
        if let Some(m) = with(|e| e.take_meters6()) {
            let _ = env.set_float_array_region(&out, 0, &m);
        }
    } else if n >= 5 {
        if let Some(m) = with(|e| e.take_meters5()) {
            let _ = env.set_float_array_region(&out, 0, &m);
        }
    } else if n >= 4 {
        if let Some(m) = with(|e| e.take_meters4()) {
            let _ = env.set_float_array_region(&out, 0, &m);
        }
    } else if let Some((a, b)) = with(|e| e.take_meters()) {
        let _ = env.set_float_array_region(&out, 0, &[a, b]);
    }
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_status(mut env: JNIEnv, _c: JClass) -> jstring {
    let s = with(|e| e.status()).unwrap_or_else(|| "stopped".into());
    jstr(&mut env, &s)
}

/// Choose what the MIDI port does: 0 clock only, 1 thru, 2 panel (needs `profile`, fm1-map JSON).
/// Returns "" or an error message.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setMidiMode(
    mut env: JNIEnv, _c: JClass, mode: jint, profile: jni::objects::JString,
) -> jstring {
    let json: Option<String> = if profile.is_null() { None } else { env.get_string(&profile).ok().map(|s| s.into()) };
    let r = with(|e| e.set_midi_mode(crate::engine::MidiMode::from_i32(mode), json.as_deref()));
    let msg = match r {
        Some(Ok(())) => String::new(),
        Some(Err(e)) => e,
        None => "not running".to_string(),
    };
    jstr(&mut env, &msg)
}

/// out = [messages received (clipped to i32), last message as 0xSSD1D2].
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_midiInfo(env: JNIEnv, _c: JClass, out: jni::objects::JIntArray) {
    if let Some((n, last)) = with(|e| e.midi_info()) {
        let _ = env.set_int_array_region(&out, 0, &[n.min(i32::MAX as u64) as i32, last as i32]);
    }
}

/// Share of the time spent emulating, in percent; -1 when stopped, -2 when the machine halted on an error.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_load(_e: JNIEnv, _c: JClass) -> jint {
    with(|e| if e.halted() { -2 } else { e.load() as jint }).unwrap_or(-1)
}

// ------------------------------------------------------------------ the FM-1's sound read straight from USB (usbin.rs)

static USB_IN: Mutex<Option<crate::usbin::Reader>> = Mutex::new(None);

/// The isochronous IN stream in raw descriptors: [interface, alt, endpoint, max packet, channels, bytes a sample,
/// bits, rate], or null when there is none.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_usbParse(env: JNIEnv, _c: JClass, raw: JByteArray) -> jni::sys::jintArray {
    let Ok(raw) = env.convert_byte_array(&raw) else { return std::ptr::null_mut() };
    match crate::usbin::parse_in_stream(&raw) {
        Some(s) => {
            let v = [s.interface as i32, s.alt as i32, s.endpoint as i32, s.max_packet as i32, s.channels as i32,
                     s.subframe as i32, s.bits as i32, s.rate as i32];
            match env.new_int_array(v.len() as i32) {
                Ok(a) => {
                    let _ = env.set_int_array_region(&a, 0, &v);
                    a.into_raw()
                }
                Err(_) => std::ptr::null_mut(),
            }
        }
        None => std::ptr::null_mut(),
    }
}

/// Start reading the FM-1's sound on `fd` (Android's UsbDeviceConnection, the interface claimed and its streaming
/// alternate set), into the engine's capture. Returns "" or an error.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_usbStart(mut env: JNIEnv, _c: JClass, fd: jint, raw: JByteArray) -> jstring {
    let msg = (|| -> Result<(), String> {
        let raw = env.convert_byte_array(&raw).map_err(|e| e.to_string())?;
        let st = crate::usbin::parse_in_stream(&raw).ok_or("no audio stream towards the phone")?;
        let mut g = USB_IN.lock().unwrap_or_else(|p| p.into_inner());
        if let Some(old) = g.take() {
            old.stop();
        }
        let sink: Box<dyn FnMut(&[i16]) + Send> = Box::new(|s: &[i16]| {
            with(|e| e.push_capture(s));
        });
        *g = Some(crate::usbin::Reader::start(fd, st, sink)?);
        Ok(())
    })();
    jstr(&mut env, &msg.err().unwrap_or_default())
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_usbStop(_e: JNIEnv, _c: JClass) {
    let r = USB_IN.lock().unwrap_or_else(|p| p.into_inner()).take();
    if let Some(r) = r {
        r.stop();
    }
}

/// out = [samples handed over, packets, bad packets, errno that stopped it (0 none), 1 while reading]
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_usbStats(env: JNIEnv, _c: JClass, out: jni::objects::JLongArray) {
    use std::sync::atomic::Ordering::Relaxed;
    let g = USB_IN.lock().unwrap_or_else(|p| p.into_inner());
    let v = match g.as_ref() {
        Some(r) => [r.stats.samples.load(Relaxed) as i64, r.stats.packets.load(Relaxed) as i64,
                    r.stats.bad_packets.load(Relaxed) as i64, r.stats.error.load(Relaxed) as i64,
                    r.stats.running.load(Relaxed) as i64],
        None => [0, 0, 0, 0, 0],
    };
    let _ = env.set_long_array_region(&out, 0, &v);
}

// ------------------------------------------------------------------ the second plugged FM-1 (beta, multi-sources step 1c)
// (its own reader, beside USB_IN: the first FM-1's path is not touched)

static USB_IN2: Mutex<Option<crate::usbin::Reader>> = Mutex::new(None);

/// As `usbStart`, for the second FM-1: into its own queue (Engine::push_capture2). "" or an error.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_usbStart2(mut env: JNIEnv, _c: JClass, fd: jint, raw: JByteArray) -> jstring {
    let msg = (|| -> Result<(), String> {
        let raw = env.convert_byte_array(&raw).map_err(|e| e.to_string())?;
        let st = crate::usbin::parse_in_stream(&raw).ok_or("no audio stream towards the phone")?;
        let mut g = USB_IN2.lock().unwrap_or_else(|p| p.into_inner());
        if let Some(old) = g.take() {
            old.stop();
        }
        let sink: Box<dyn FnMut(&[i16]) + Send> = Box::new(|s: &[i16]| {
            with(|e| e.push_capture2(s));
        });
        *g = Some(crate::usbin::Reader::start(fd, st, sink)?);
        with(|e| e.set_ext2(true));
        Ok(())
    })();
    jstr(&mut env, &msg.err().unwrap_or_default())
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_usbStop2(_e: JNIEnv, _c: JClass) {
    with(|e| e.set_ext2(false));
    let r = USB_IN2.lock().unwrap_or_else(|p| p.into_inner()).take();
    if let Some(r) = r {
        r.stop();
    }
}

/// As `usbStats`, for the second FM-1.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_usbStats2(env: JNIEnv, _c: JClass, out: jni::objects::JLongArray) {
    use std::sync::atomic::Ordering::Relaxed;
    let g = USB_IN2.lock().unwrap_or_else(|p| p.into_inner());
    let v = match g.as_ref() {
        Some(r) => [r.stats.samples.load(Relaxed) as i64, r.stats.packets.load(Relaxed) as i64,
                    r.stats.bad_packets.load(Relaxed) as i64, r.stats.error.load(Relaxed) as i64,
                    r.stats.running.load(Relaxed) as i64],
        None => [0, 0, 0, 0, 0],
    };
    let _ = env.set_long_array_region(&out, 0, &v);
}

/// The second FM-1's level in the FM-1's strip (0..2).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_ext2Gain(_e: JNIEnv, _c: JClass, g: jni::sys::jfloat) {
    with(|e| e.set_ext2_gain(g));
}

/// out = [dry queues, queue trimmed, queued ms, learned ms] of the second FM-1
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_ext2Info(env: JNIEnv, _c: JClass, out: JFloatArray) {
    let v = with(|e| e.ext2_stats()).unwrap_or([0.0; 4]).map(|x| x as f32);
    let _ = env.set_float_array_region(&out, 0, &v);
}

// ------------------------------------------------------------------ recording (recorder.rs)

/// Record into the files `fds` (MediaStore files opened "rw", detached), one per source in `srcs` (0 the mix, 1 the
/// emulated FM-1, 2 the real FM-1, 3 the loops, 4 the web radio), as `bits` (16, 24, 32 float), `rate` (44100, 48000), `channels` (1, 2).
/// The descriptors are taken over and closed when the recording stops. "" or an error.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_recStart(
    mut env: JNIEnv, _c: JClass, fds: jni::objects::JIntArray, srcs: jni::objects::JIntArray, bits: jint, rate: jint, channels: jint,
    arm: jint, bars: jint,
) -> jstring {
    use crate::recorder::{Quality, Recorder, Source};
    use std::os::fd::FromRawFd;
    let n = env.get_array_length(&fds).unwrap_or(0).max(0) as usize;
    let mut f = vec![0i32; n];
    let mut s = vec![0i32; n];
    if n > 0 {
        let _ = env.get_int_array_region(&fds, 0, &mut f);
        let _ = env.get_int_array_region(&srcs, 0, &mut s);
    }
    // SAFETY: Java detached these descriptors for us: they are ours to own and close (on every path below)
    let files: Vec<(std::fs::File, Source)> = f.iter().zip(s.iter()).map(|(&fd, &sc)| {
        (unsafe { std::fs::File::from_raw_fd(fd) }, match sc { 1 => Source::Emu, 2 => Source::Ext, 3 => Source::Loops, 4 => Source::Radio, 5 => Source::Mic, _ => Source::Mix })
    }).collect();
    let msg = (|| -> Result<(), String> {
        let q = Quality { bits: bits as u16, rate: rate as u32, channels: channels as u16 };
        let mut g = crate::recorder::REC.lock().unwrap_or_else(|p| p.into_inner());
        if let Some(old) = g.take() {
            let _ = old.stop();
        }
        let trig = crate::recorder::ARM_TRIGGER.load(std::sync::atomic::Ordering::Relaxed);
        *g = Some(Recorder::start(files, q)?.arm(arm != 0, bars.max(0) as u32).trigger(trig));
        Ok(())
    })();
    jstr(&mut env, &msg.err().unwrap_or_default())
}

/// What triggers an armed recording from the next one on: 0 the bar if something moves, else the mix's first note;
/// 1 the bar; 2 the mix, 3 the emulated FM-1, 4 the real one, 5 the loops, 6 the radio (their first note).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_recTrigger(_e: JNIEnv, _c: JClass, mode: jint) {
    crate::recorder::ARM_TRIGGER.store(mode.clamp(0, 7) as u8, std::sync::atomic::Ordering::Relaxed);
}

/// Stop the recording: what is queued is written, the WAV headers completed. Returns "" or an error.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_recStop(mut env: JNIEnv, _c: JClass) -> jstring {
    let r = crate::recorder::REC.lock().unwrap_or_else(|p| p.into_inner()).take();
    let msg = match r {
        Some(r) => r.stop().err().unwrap_or_default(),
        None => String::new(),
    };
    jstr(&mut env, &msg)
}

/// out = [frames recorded, blocks dropped, 1 while recording (2 armed and waiting, 3 its length reached)]
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_recStats(env: JNIEnv, _c: JClass, out: jni::objects::JLongArray) {
    use std::sync::atomic::Ordering::Relaxed;
    let g = crate::recorder::REC.lock().unwrap_or_else(|p| p.into_inner());
    let v = match g.as_ref() {
        Some(r) => [r.stats.frames.load(Relaxed) as i64, r.stats.dropped.load(Relaxed) as i64, 1 + r.phase()],
        None => [0, 0, 0],
    };
    let _ = env.set_long_array_region(&out, 0, &v);
}

/// The latency (low: small queues) and the offset between the two FM-1s (ms, > 0: the real one later).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setLatency(_e: JNIEnv, _c: JClass, low: jboolean, offset_ms: jint) {
    with(|e| e.set_latency(low != 0, offset_ms.clamp(-200, 200)));
}

/// Réglages › Mon interface: the pad's effects and the loop player may play (true) or not (false: no cost at all).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxAllow(_e: JNIEnv, _c: JClass, on: jboolean) {
    let _ = std::panic::catch_unwind(|| crate::fx::set_allowed(on != 0));
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopsAllow(_e: JNIEnv, _c: JClass, on: jboolean) {
    crate::loops::set_allowed(on != 0);
}

/// The limiter on the output and the recorded mix.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setLimiter(_e: JNIEnv, _c: JClass, on: jboolean) {
    crate::dsp::LIMIT.store(on != 0, std::sync::atomic::Ordering::Relaxed);
}

/// An EQ's three bands in dB (-12 .. 12): source 0 the emulated FM-1, 1 the real one, 2 the master, 3 the loops' strip,
/// 4 to 7 each loop on its own.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setEq(_e: JNIEnv, _c: JClass, source: jint, low: jfloat, mid: jfloat, high: jfloat) {
    use crate::dsp::{set_f, EQ_DB};
    if (0..9).contains(&source) {
        let k = 3 * source as usize;
        set_f(&EQ_DB[k], low.clamp(-12.0, 12.0));
        set_f(&EQ_DB[k + 1], mid.clamp(-12.0, 12.0));
        set_f(&EQ_DB[k + 2], high.clamp(-12.0, 12.0));
    }
}

// ------------------------------------------------------------------ the pad's effects (fx.rs)

/// Load the effects' profiles (JSON) and make every effect this build has; "" or the error.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxLoad(mut env: JNIEnv, _c: JClass, json: JString) -> jstring {
    let json: String = match env.get_string(&json) { Ok(s) => s.into(), Err(e) => return jstr(&mut env, &e.to_string()) };
    let r = std::panic::catch_unwind(|| crate::fx::FxBank::load(&json)).unwrap_or_else(|_| Err("effects: panic".into()));
    match r {
        Ok(e) => { *crate::fx::ENGINE.lock().unwrap() = Some(e); jstr(&mut env, "") }
        Err(e) => jstr(&mut env, &e),
    }
}

/// The effects there are, in order: "id\tlabel\tcategory" a line each.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxList(mut env: JNIEnv, _c: JClass) -> jstring {
    let g = crate::fx::ENGINE.lock().unwrap();
    let s = g.as_ref().map(|e| e.list().iter().map(|p| format!("{}\t{}\t{}", p.id, p.label, p.category)).collect::<Vec<_>>().join("\n")).unwrap_or_default();
    drop(g);
    jstr(&mut env, &s)
}

/// Track `track`'s effect (0 the whole mix, 1 the emulated FM-1, 2 the real one, 3-6 the loops): its index in fxList,
/// or -1 for none. Its instance is made here when the track has none yet (a few ms: not on the audio thread).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxSelect(_e: JNIEnv, _c: JClass, track: jint, index: jint) {
    let _ = std::panic::catch_unwind(|| crate::fx::choose(track.max(0) as usize, index));
}

/// The finger on the pad: x, y in 0..1 (y = 0 at the bottom), down or lifted.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxTouch(_e: JNIEnv, _c: JClass, track: jint, x: jfloat, y: jfloat, down: jboolean) {
    crate::fx::touch_on(track.max(0) as usize, x, y, down != 0);
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxHold(_e: JNIEnv, _c: JClass, track: jint, on: jboolean) {
    crate::fx::hold_on(track.max(0) as usize, on != 0);
}

/// How a released effect comes back to rest: 0 as its profile says, 1 at once, 2 slowly.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxReturnMode(_e: JNIEnv, _c: JClass, mode: jint) { crate::fx::set_return_mode(mode.clamp(0, 2) as u8); }

/// What each part of the sound cost since the last call (perf.rs): `out` gets each stage in percent of the time its
/// sound lasts, then the emulator's thread in percent, then the emulated sound's queue and the real FM-1's (ms).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_perfTake(env: JNIEnv, _c: JClass, out: jni::objects::JFloatArray) {
    let mut v = [0f32; crate::perf::STAGES + 4 + crate::perf::CORES + crate::perf::EXTRA];
    crate::perf::take(&mut v);
    let _ = env.set_float_array_region(&out, 0, &v);
}

/// 0.64.0: the engine's counters on (a measure runs) or off (`perf::set_profiling`)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_perfProfile(_env: JNIEnv, _c: JClass, on: jni::sys::jboolean) {
    crate::perf::set_profiling(on != 0);
}

/// Every effect on its own for `secs` of sound (fx::bench): "id<TAB>percent" lines, or "error: …". Slow: off the
/// screen's thread.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxBench<'a>(mut env: JNIEnv<'a>, _c: JClass, profiles: JString, secs: jfloat) -> JString<'a> {
    let json: String = env.get_string(&profiles).map(|s| s.into()).unwrap_or_default();
    let txt = match crate::fx::bench(&json, secs) {
        Ok(r) => r.iter().map(|(id, p)| format!("{id}\t{p:.3}")).collect::<Vec<_>>().join("\n"),
        Err(e) => format!("error: {e}"),
    };
    env.new_string(txt).unwrap_or_else(|_| env.new_string("").unwrap())
}

/// The audio thread's load in percent (its peak, falling slowly): the effects' cost shows here.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxAudioLoad(_e: JNIEnv, _c: JClass) -> jfloat {
    f32::from_bits(crate::fx::AUDIO_LOAD.load(std::sync::atomic::Ordering::Relaxed))
}

/// The beat now (the MIDI clock's since its Start, else the internal clock's), in full precision: the motion player.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxBeat(_e: JNIEnv, _c: JClass) -> jni::sys::jdouble { crate::fx::beat_now() }

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxSetBpm(_e: JNIEnv, _c: JClass, bpm: jfloat) { crate::fx::set_bpm(bpm); }

/// A tap of TAP: the internal tempo from the taps; returns it.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxTap(_e: JNIEnv, _c: JClass) -> jfloat { crate::fx::tap() }

/// [tempo, beat, 1 when it is the MIDI clock's]
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxInfo(env: JNIEnv, _c: JClass, out: jni::objects::JFloatArray) {
    let _ = env.set_float_array_region(&out, 0, &crate::fx::info());
}

/// The mixer's balances (-1 .. 1) and master volume (1: as is); the volumes come with readMixed.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setMix(_e: JNIEnv, _c: JClass, bal_emu: jfloat, bal_ext: jfloat, master: jfloat) {
    use crate::dsp::{set_f, BAL_EMU, BAL_EXT, MASTER};
    set_f(&BAL_EMU, bal_emu);
    set_f(&BAL_EXT, bal_ext);
    set_f(&MASTER, master.clamp(0.0, 2.0));
}

/// The loops' strip balance (-1 .. 1).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setLoopBal(_e: JNIEnv, _c: JClass, bal: jfloat) {
    crate::dsp::set_f(&crate::dsp::BAL_LOOP, bal.clamp(-1.0, 1.0));
}

/// The performance hint session (hint.rs), from the next start of the engine.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setHint(_e: JNIEnv, _c: JClass, on: jboolean) {
    crate::hint::ON.store(on != 0, std::sync::atomic::Ordering::Relaxed);
}

/// 0.65.0 (beta): core 1's probe gives up on a busy loop after 4 rounds (patches/fm1-emu-core1-busy-loop.patch); off:
/// upstream's behaviour. The machine runs the same either way, bit for bit.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setCore1Busy(_e: JNIEnv, _c: JClass, on: jboolean) {
    fm1_soc::machine::CORE1_BUSY_ROUNDS.store(if on != 0 { 4 } else { 0 }, std::sync::atomic::Ordering::Relaxed);
    // 0.66.3: and its calls once the probe has given up: 4096 instructions (a slice's whole run) instead of 256
    fm1_soc::machine::CORE1_BUSY_CHUNK.store(if on != 0 { 4096 } else { 256 }, std::sync::atomic::Ordering::Relaxed);
}

/// The knobs' speed: quarter detents per detent turned (1, 2, 4, 8), and whether it scales SELECT, ALGORITHM and
/// PRESETS too (engine.rs KNOB_SPEED_Q).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setKnobSpeed(_e: JNIEnv, _c: JClass, quarters: jint, all: jboolean) {
    use std::sync::atomic::Ordering;
    crate::engine::KNOB_SPEED_Q.store(quarters.clamp(1, 16) as u32, Ordering::Relaxed);
    crate::engine::KNOB_SPEED_ALL.store(all != 0, Ordering::Relaxed);
}

/// out = [the captured FM-1's queue (ms), its clock against the phone's (ppm), the limiter's reduction (dB)]
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_audioInfo(env: JNIEnv, _c: JClass, out: jni::objects::JFloatArray) {
    if let Some((ms, ppm, db)) = with(|e| e.audio_info()) {
        let _ = env.set_float_array_region(&out, 0, &[ms as f32, ppm as f32, db]);
    }
}

// ------------------------------------------------------------------ the loop player (loops.rs)

/// A sound into a slot: `data` interleaved by `channels` at `rate` (full scale 1.0), cut at 30 s. Returns its length
/// in seconds, or -1 when it could not.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopLoad(env: JNIEnv, _c: JClass, slot: jint, data: JFloatArray, channels: jint, rate: jint) -> jfloat {
    let n = env.get_array_length(&data).unwrap_or(0).max(0) as usize;
    let mut buf = vec![0f32; n];
    if env.get_float_array_region(&data, 0, &mut buf).is_err() { return -1.0; }
    let r = std::panic::catch_unwind(|| crate::loops::load(slot.max(0) as usize, &buf, channels.max(0) as usize, rate.max(0) as u32));
    match r { Ok(Ok(s)) => s as jfloat, _ => -1.0 }
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopClear(_e: JNIEnv, _c: JClass, slot: jint) { crate::loops::clear(slot.max(0) as usize); }

/// A slot's settings (loops.rs Settings): direction, once, trigger, the clock's step in beats, the note (-1 any),
/// the slot it follows, the threshold (dBFS), how it stops, its volume (1: as is), the passes of the followed slot it
/// waits for (between the two numbers, drawn each time), and its envelope (attack ms, decay ms, held level 0..1, release ms).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSet(
    _e: JNIEnv, _c: JClass, slot: jint, dir: jint, once: jboolean, trig: jint, quant: jint, note: jint, after: jint,
    level_db: jfloat, stop: jint, gain: jfloat, after_min: jint, after_max: jint, atk_ms: jfloat, dec_ms: jfloat, sus: jfloat, rel_ms: jfloat, sync: jint, pan: jfloat,
) {
    crate::loops::set(slot.max(0) as usize, crate::loops::Settings {
        dir: dir.clamp(0, 4) as u8, once: once != 0, trig: trig.clamp(0, 6) as u8, quant: quant.clamp(1, 64) as u32,
        note: note.clamp(-1, 127), after: after.clamp(0, 3) as usize, level_db: level_db.clamp(-60.0, 0.0),
        stop: stop.clamp(0, 2) as u8, gain: gain.clamp(0.0, 2.0),
        after_min: after_min.clamp(1, 32) as u32, after_max: after_max.clamp(1, 32) as u32,
        atk_ms: atk_ms.clamp(0.5, 2000.0), dec_ms: dec_ms.clamp(0.0, 2000.0), sus: sus.clamp(0.0, 1.0), rel_ms: rel_ms.clamp(0.5, 4000.0),
        sync: sync.clamp(0, 2) as u8, pan: pan.clamp(-1.0, 1.0),
    });
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopTap(_e: JNIEnv, _c: JClass, slot: jint) { crate::loops::tap(slot.max(0) as usize); }

/// Slot `slot` plays `factor` times as long as loaded (following a tempo) and `semis` semitones higher, made off the
/// audio thread (loops::set_render); (1, 0): as loaded.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopRender(_e: JNIEnv, _c: JClass, slot: jint, factor: jdouble, semis: jdouble) {
    crate::loops::set_render(slot.max(0) as usize, factor, semis);
}

/// A render is being made for the slot.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopRendering(_e: JNIEnv, _c: JClass, slot: jint) -> jboolean {
    crate::loops::rendering(slot.max(0) as usize) as jboolean
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopStopAll(_e: JNIEnv, _c: JClass) { crate::loops::stop_all(); }

/// The next note heard becomes the slot's (-1: stop listening).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopLearn(_e: JNIEnv, _c: JClass, slot: jint) { crate::loops::learn(slot); }

/// [state, where it plays 0..1, length s, note] per slot (16 values). State: 0 empty, 1 ready, 2 armed, 3 playing,
/// 4 stopping.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopInfo(env: JNIEnv, _c: JClass, out: JFloatArray) {
    let _ = env.set_float_array_region(&out, 0, &crate::loops::info());
}

/// The loops' strip volume (1: as is; 0 when it is off).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopGain(_e: JNIEnv, _c: JClass, g: jfloat) {
    crate::loops::GAIN.store(g.clamp(0.0, 2.0).to_bits(), std::sync::atomic::Ordering::Relaxed);
}


// ------------------------------------------------------------------ the passage screen (loops.rs, the source)

/// Start reading a file for the passage screen: its rate, and about how many frames.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSrcBegin(_e: JNIEnv, _c: JClass, rate: jint, frames: jint) {
    crate::loops::src_begin(rate.max(1) as u32, frames.max(0) as usize);
}

/// A piece of it: the first `n` values of `data`, interleaved by `channels`. Returns the frames so far.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSrcAppend(env: JNIEnv, _c: JClass, data: JFloatArray, n: jint, channels: jint) -> jint {
    let n = n.max(0) as usize;
    let mut buf = vec![0f32; n];
    if env.get_float_array_region(&data, 0, &mut buf).is_err() { return -1; }
    crate::loops::src_append(&buf, channels.max(0) as usize) as jint
}

/// The file read: the passage screen's now. Its frames.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSrcEnd(_e: JNIEnv, _c: JClass) -> jint { crate::loops::src_end() as jint }

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSrcFree(_e: JNIEnv, _c: JClass) { crate::loops::src_free(); }

/// The loudest of each part of frames from..to, as many parts as `out` holds.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSrcPeaks(env: JNIEnv, _c: JClass, from: jint, to: jint, out: JFloatArray) {
    let bins = env.get_array_length(&out).unwrap_or(0).max(0) as usize;
    let p = crate::loops::src_peaks(from.max(0) as usize, to.max(0) as usize, bins);
    let _ = env.set_float_array_region(&out, 0, &p);
}

/// The attacks, in frames.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSrcOnsets(env: JNIEnv, _c: JClass) -> jni::sys::jintArray {
    let v: Vec<i32> = crate::loops::src_onsets().iter().map(|&f| f as i32).collect();
    match env.new_int_array(v.len() as i32) {
        Ok(a) => { let _ = env.set_int_array_region(&a, 0, &v); a.into_raw() }
        Err(_) => std::ptr::null_mut(),
    }
}

/// The zero crossing nearest `at` within `radius` frames.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSrcZero(_e: JNIEnv, _c: JClass, at: jint, radius: jint) -> jint {
    crate::loops::src_zero(at.max(0) as usize, radius.max(0) as usize) as jint
}

/// The preview: frames a..b round and round, or quiet.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSrcPreview(_e: JNIEnv, _c: JClass, a: jint, b: jint, on: jboolean) {
    crate::loops::src_preview(a.max(0) as usize, b.max(0) as usize, on != 0);
}

/// Frames a..b into slot `slot`: its length in seconds, or -1.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopSrcCommit(_e: JNIEnv, _c: JClass, slot: jint, a: jint, b: jint) -> jfloat {
    match crate::loops::src_commit(slot.max(0) as usize, a.max(0) as usize, b.max(0) as usize) { Ok(s) => s as jfloat, Err(_) => -1.0 }
}

/// A slot's sound (stereo 16-bit at 44.1 kHz, interleaved), or null when it is empty: a project keeps it.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopPcm(env: JNIEnv, _c: JClass, slot: jint) -> jni::sys::jshortArray {
    let Some(b) = crate::loops::pcm(slot.max(0) as usize) else { return std::ptr::null_mut() };
    match env.new_short_array(b.len() as i32) {
        Ok(a) => { let _ = env.set_short_array_region(&a, 0, &b); a.into_raw() }
        Err(_) => std::ptr::null_mut(),
    }
}

/// A sound (16-bit, interleaved by `channels`) as a FLAC file: a project's loops, compressed without loss (flac.rs).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_flacEncode(env: JNIEnv, _c: JClass, pcm: JShortArray, channels: jint, rate: jint) -> jbyteArray {
    let Ok(n) = env.get_array_length(&pcm) else { return std::ptr::null_mut() };
    let mut v = vec![0i16; n as usize];
    if env.get_short_array_region(&pcm, 0, &mut v).is_err() { return std::ptr::null_mut() }
    let f = crate::flac::encode(&v, channels.clamp(1, 2) as usize, rate.max(1) as u32);
    env.byte_array_from_slice(&f).map(|a| a.into_raw()).unwrap_or(std::ptr::null_mut())
}

/// A FLAC file back as a WAV file (16-bit), or null when it is not one we can read.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_flacToWav(env: JNIEnv, _c: JClass, flac: JByteArray) -> jbyteArray {
    let Ok(b) = env.convert_byte_array(&flac) else { return std::ptr::null_mut() };
    match crate::flac::decode(&b) {
        Ok((rate, ch, pcm)) => {
            let w = crate::flac::wav(&pcm, ch, rate);
            env.byte_array_from_slice(&w).map(|a| a.into_raw()).unwrap_or(std::ptr::null_mut())
        }
        Err(_) => std::ptr::null_mut(),
    }
}

/// Who keeps time (clock.rs): `master` 0 auto, 1 the plugged FM-1, 2 the emulated FM-1; `emu_mode` 0 the app's tempo
/// into it, 1 the clock its firmware sends (its USB cable: EMU_USB, from the next start); `send_ext`: that clock to
/// the plugged FM-1 too.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setMaster(_e: JNIEnv, _c: JClass, master: jint, emu_mode: jint, send_ext: jboolean) {
    use std::sync::atomic::Ordering::Relaxed;
    crate::clock::MASTER.store(master.clamp(0, 2) as u8, Relaxed);
    crate::clock::EMU_MODE.store(emu_mode.clamp(0, 1) as u8, Relaxed);
    crate::clock::SEND_EXT.store(send_ext != 0, Relaxed);
}

/// The app's transport (the emulated FM-1 master, the app's tempo): Start (true) or Stop.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_appTransport(_e: JNIEnv, _c: JClass, play: jboolean) { crate::clock::app_transport(play != 0); }

/// The app's clock runs.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_appRunning(_e: JNIEnv, _c: JClass) -> jboolean { crate::clock::app_running() as jboolean }

/// What is due out to the plugged FM-1 (the emulated one's clock): pairs [when (ns, CLOCK_MONOTONIC), byte] into
/// `out`; returns how many pairs.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_extOutTake(env: JNIEnv, _c: JClass, out: jni::objects::JLongArray) -> jint {
    let cap = env.get_array_length(&out).unwrap_or(0) as usize / 2;
    let v = crate::clock::ext_take(cap);
    let flat: Vec<i64> = v.iter().flat_map(|&(t, b)| [t, b as i64]).collect();
    if !flat.is_empty() { let _ = env.set_long_array_region(&out, 0, &flat); }
    v.len() as jint
}

/// The emulated FM-1's USB cable (engine.rs EMU_USB), from the next start: the firmware manager restores a backup to
/// the emulated firmware over it, as to a real FM-1.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setEmuUsb(_e: JNIEnv, _c: JClass, on: jboolean) {
    crate::engine::EMU_USB.store(on != 0, std::sync::atomic::Ordering::Relaxed);
}

/// 0.67.1 (beta): core 1 of the emulated FM-1 on a thread of its own (0: off).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setCore1Thread(_e: JNIEnv, _c: JClass, on: jboolean) {
    let _ = fm1_soc::machine::CORE1_THREAD_JOB.set(crate::perf::worker_job as fn(u64));
    fm1_soc::machine::CORE1_THREAD.store(if on != 0 { 32768 } else { 0 }, std::sync::atomic::Ordering::Relaxed);
}

/// 0.68.4 (beta): the JITs compile SHRUB-style 64-bit multiply-accumulates and pair shifts inline
/// (patches/fm1-emu-zzz-inline-pair.patch). Read when a block is compiled: the app restarts the emulator.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setInlinePair(_e: JNIEnv, _c: JClass, on: jboolean) {
    fm1_core::INLINE_PAIR.store(on != 0, std::sync::atomic::Ordering::Relaxed);
}

/// 0.68.3 (beta): the flag-reading 64-bit sequences (add/subtract, carry, `R = psr`) stay in the compiled code
/// (patches/fm1-emu-zz-keep-flags.patch). Read when an instruction is decoded: the app restarts the emulator.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setKeepFlags(_e: JNIEnv, _c: JClass, on: jboolean) {
    fm1_core::KEEP_FLAGS.store(on != 0, std::sync::atomic::Ordering::Relaxed);
}

/// The emulated firmware's notes and controllers (over its USB cable) go to the plugged FM-1 too (0.67, beta).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_setFwdMidi(_e: JNIEnv, _c: JClass, on: jboolean) {
    crate::clock::FWD_MIDI.store(on != 0, std::sync::atomic::Ordering::Relaxed);
}

/// A whole MIDI message (SysEx included) to the emulated FM-1 over its USB cable.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_emuUsbSend(env: JNIEnv, _c: JClass, msg: JByteArray) {
    if let Ok(b) = env.convert_byte_array(&msg) { with(|e| e.usb_send(&b)); }
}

/// The next whole message the emulated FM-1 sent over USB, or null.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_emuUsbTake(env: JNIEnv, _c: JClass) -> jbyteArray {
    match with(|e| e.usb_take()).flatten() {
        Some(m) => env.byte_array_from_slice(&m).map(|a| a.into_raw()).unwrap_or(std::ptr::null_mut()),
        None => std::ptr::null_mut(),
    }
}

/// The emulated FM-1's USB name once enumerated (its cable in and its firmware's USB up), else "".
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_emuUsbProduct(mut env: JNIEnv, _c: JClass) -> jstring {
    let s = with(|e| e.usb_product()).flatten().unwrap_or_default();
    jstr(&mut env, &s)
}

// ------------------------------------------------------------------ the web radio's strip (radio.rs)

/// The radio plays (its strip is in the mix and in the recording) or not; its volume (0 to 200 %).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_radioSet(_e: JNIEnv, _c: JClass, on: jboolean, pct: jint) {
    crate::radio::set_gain(pct as f32 / 100.0);
    crate::radio::set_on(on != 0);
}

/// Interleaved stereo 44.1 kHz, 16-bit samples decoded from the stream.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_radioPush(env: JNIEnv, _c: JClass, pcm: jni::objects::JShortArray, n: jint) {
    let n = n.max(0) as usize;
    let mut b = vec![0i16; n];
    if env.get_short_array_region(&pcm, 0, &mut b).is_ok() {
        let f: Vec<f32> = b.iter().map(|&v| v as f32).collect();
        crate::radio::push(&f);
    }
}

/// What the stream's decoder gave, at its own rate (`rate` Hz) and channels (`ch`): resampled here (radio.rs).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_radioPushAt(env: JNIEnv, _c: JClass, pcm: jni::objects::JShortArray, n: jint, rate: jint, ch: jint) {
    let n = n.max(0) as usize;
    let mut b = vec![0i16; n];
    if env.get_short_array_region(&pcm, 0, &mut b).is_ok() {
        crate::radio::push_at(&b, rate.max(0) as u32, ch.max(1) as usize);
    }
}

/// Milliseconds of stream waiting in the strip.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_radioQueuedMs(_e: JNIEnv, _c: JClass) -> jint { crate::radio::queued_ms() as jint }

/// The microphone, a source of the recorder (mic.rs): what MicIn read, `channels` 1 or 2.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_micPush(env: JNIEnv, _c: JClass, pcm: jni::objects::JShortArray, len: jint, channels: jint) {
    let n = len.max(0) as usize;
    let mut buf = vec![0i16; n];
    if n > 0 && env.get_short_array_region(&pcm, 0, &mut buf).is_ok() {
        crate::mic::push(&buf, if channels == 1 { 1 } else { 2 });
    }
}

/// The recorder takes from the microphone (true) or not.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_micMixGain(_e: JNIEnv, _c: JClass, g: jni::sys::jfloat) {
    crate::mic::set_mix_gain(g);
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_micOn(_e: JNIEnv, _c: JClass, on: jni::sys::jboolean) {
    crate::mic::set_on(on != 0);
}

/// The microphone's peak since the last call (0..1), for the meter.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_micPeak(_e: JNIEnv, _c: JClass) -> jni::sys::jfloat {
    crate::mic::peak()
}

/// The transposition knob (0.55): slot's renders `span` semitones around `semis` made ahead, so each step is instant.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_loopPrerender(_e: JNIEnv, _c: JClass, slot: jint, semis: jdouble, span: jint) {
    crate::loops::prerender(slot.max(0) as usize, semis, span);
}

/// When the leading clock goes quiet, the app keeps its tempo (true, the default) or goes back to its own.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_holdTempo(_e: JNIEnv, _c: JClass, on: jni::sys::jboolean) {
    crate::fx::HOLD_TEMPO.store(on != 0, std::sync::atomic::Ordering::Relaxed);
}


// ------------------------------------------------------------------ the scene player (scene.rs, 0.74)

/// Sound `index` of the scene player: `data` interleaved by `channels` at `rate`, fitted to `target` frames (0: as it
/// is). Off the audio thread. Its length in frames, 0 when refused.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_sceneSound(env: JNIEnv, _c: JClass, index: jint, data: JFloatArray, channels: jint, rate: jint, target: jint,
    semis: jfloat, speed: jfloat, mode: jint, steps: jint, seed: jint,
    eq_low: jfloat, eq_mid: jfloat, eq_hz: jfloat, eq_high: jfloat) -> jint {
    let n = env.get_array_length(&data).unwrap_or(0).max(0) as usize;
    let mut buf = vec![0f32; n];
    if env.get_float_array_region(&data, 0, &mut buf).is_err() { return 0; }
    std::panic::catch_unwind(|| crate::scene::set_sound(index.max(0) as usize, &buf, channels.max(0) as usize, rate.max(0) as u32, target.max(0) as usize,
        semis, speed, mode.clamp(0, 4) as u8, steps.max(0) as usize, seed as u32, [eq_low, eq_mid, eq_hz, eq_high]))
        .unwrap_or(0) as jint
}

/// The scene player's sounds let go (when stopped)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_sceneClearSounds(_e: JNIEnv, _c: JClass) { crate::scene::clear_sounds(); }

/// A scene to play: `ints` 9 a part (sound, lane, start bar, bars, repeats, effect index or -1, borrowed track or -1, mode,
/// envelope again at each pass 0/1), `floats` 6 a part (gain, pan, attack, decay in s, sustain 0..1, release in s),
/// `gest` each part's pad gesture (its count, then beat, x, y, down per point); `total` bars, `passes` (0: for ever), its tempo, its number; `when` 0 at once,
/// 1 at the next bar, 2 at the scene's end (when one plays).
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_sceneQueue(env: JNIEnv, _c: JClass, ints: JIntArray, floats: JFloatArray,
    gest: JFloatArray, total: jint, passes: jint, bpm: jdouble, tag: jint, when: jint, from: jint, to: jint, at_bar: jdouble) {
    let ni = env.get_array_length(&ints).unwrap_or(0).max(0) as usize;
    let nf = env.get_array_length(&floats).unwrap_or(0).max(0) as usize;
    let mut iv = vec![0i32; ni];
    let mut fv = vec![0f32; nf];
    if env.get_int_array_region(&ints, 0, &mut iv).is_err() || env.get_float_array_region(&floats, 0, &mut fv).is_err() { return; }
    let count = (ni / 9).min(nf / 6);
    let plays = (0..count).map(|k| {
        let i = &iv[9 * k..9 * k + 9];
        let fl = &fv[6 * k..6 * k + 6];
        let fr = |sec: f32| (sec.clamp(0.0, 60.0) * 44100.0) as f32;
        crate::scene::Play {
            sound: i[0].max(0) as usize, lane: i[1].clamp(0, crate::scene::LANES as i32 - 1) as usize,
            start: i[2].max(0) as u32, bars: i[3].max(1) as u32, repeats: i[4].max(1) as u32,
            fx: i[5], track: if (0..crate::scene::FX_TRACKS as i32).contains(&i[6]) { i[6] } else { -1 },
            gain: fl[0].clamp(0.0, 2.0), pan: fl[1].clamp(-1.0, 1.0), mode: i[7].clamp(0, 4) as u8,
            env: crate::scene::Env { a: fr(fl[2]), d: fr(fl[3]), s: fl[4].clamp(0.0, 1.0), r: fr(fl[5]), retrig: i[8] != 0 },
        }
    }).collect();
    // the gestures: per part, its count of points, then 4 values a point (beat, x, y, down 0/1)
    let ng = env.get_array_length(&gest).unwrap_or(0).max(0) as usize;
    let mut gv = vec![0f32; ng];
    let _ = env.get_float_array_region(&gest, 0, &mut gv);
    let mut gestures = Vec::with_capacity(count);
    let mut at = 0usize;
    for _ in 0..count {
        let c = gv.get(at).map_or(0, |&v| v.max(0.0) as usize);
        at += 1;
        let mut pts = Vec::with_capacity(c.min(4096));
        for _ in 0..c {
            if at + 4 > gv.len() { break; }
            pts.push((gv[at], gv[at + 1].clamp(0.0, 1.0), gv[at + 2].clamp(0.0, 1.0), gv[at + 3] > 0.5));
            at += 4;
        }
        pts.sort_by(|a, b| a.0.partial_cmp(&b.0).unwrap_or(std::cmp::Ordering::Equal));
        gestures.push(pts);
    }
    let s = crate::scene::Sched { plays, total: total.max(1) as u32, passes: passes.max(0) as u32, bpm: bpm.clamp(30.0, 300.0), tag, gestures,
        region: if to > from && from >= 0 { Some((from as u32, to as u32)) } else { None }, at: if at_bar.is_finite() { at_bar.max(0.0) } else { 0.0 } };
    let _ = std::panic::catch_unwind(move || crate::scene::queue(s, when.clamp(0, 2) as u8));
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_sceneStop(_e: JNIEnv, _c: JClass) { crate::scene::stop(); }

/// [engine calls, calls too short, calls that found the player busy, sounds loaded] (diagnosis)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_sceneDebug(env: JNIEnv, _c: JClass, out: JFloatArray) {
    let _ = env.set_float_array_region(&out, 0, &crate::scene::debug());
}

/// [state (0 stopped, 1 playing, 2 ended), bar, pass, scene number]
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_sceneInfo(env: JNIEnv, _c: JClass, out: JFloatArray) {
    let _ = env.set_float_array_region(&out, 0, &crate::scene::info());
}

/// Effect `index` made ready on track `track` without choosing it (the scene player picks it at its bar)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_fxPrepare(_e: JNIEnv, _c: JClass, track: jint, index: jint) {
    let _ = std::panic::catch_unwind(|| crate::fx::prepare(track.max(0) as usize, index));
}

// ------------------------------------------------------------------ the bank pads and their sequencer (pads.rs, 0.89)

/// A sound into pad `pad`: `data` interleaved by `channels` at `rate`, cut at 30 s. Its length (s), or -1.
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padLoad(env: JNIEnv, _c: JClass, pad: jint, data: JFloatArray, channels: jint, rate: jint) -> jfloat {
    let n = env.get_array_length(&data).unwrap_or(0).max(0) as usize;
    let mut buf = vec![0f32; n];
    if env.get_float_array_region(&data, 0, &mut buf).is_err() { return -1.0; }
    let r = std::panic::catch_unwind(|| crate::pads::load(pad.max(0) as usize, &buf, channels.max(0) as usize, rate.max(0) as u32));
    match r { Ok(Ok(s)) => s as jfloat, _ => -1.0 }
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padClear(_e: JNIEnv, _c: JClass, pad: jint) { crate::pads::clear(pad.max(0) as usize); }

/// A pad's settings: volume (1: as is), pan (-1..1), pitch (semitones), reversed, gate, choke group (0 none)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padSet(_e: JNIEnv, _c: JClass, pad: jint, gain: jfloat, pan: jfloat, semis: jfloat,
    dir: jint, looped: jni::sys::jboolean, gate: jni::sys::jboolean, choke: jint, atk: jfloat, dec: jfloat, sus: jfloat, rel: jfloat,
    start: jfloat, end: jfloat) {
    crate::pads::set(pad.max(0) as usize, gain, pan, semis, dir.clamp(0, 2) as u8, looped != 0, gate != 0, choke.clamp(0, 8) as u8, atk, dec, sus, rel, start, end);
}

/// A touch on a pad (velocity 1..127); `record`: written into the pattern while it plays
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padHit(_e: JNIEnv, _c: JClass, pad: jint, vel: jint, record: jni::sys::jboolean) {
    crate::pads::hit(pad.max(0) as usize, vel.clamp(1, 127) as u8, record != 0);
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padRelease(_e: JNIEnv, _c: JClass, pad: jint) { crate::pads::release(pad.max(0) as usize); }

/// One step of the pattern: pad `pad` at step `step`, velocity `vel` (0: none)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padCell(_e: JNIEnv, _c: JClass, step: jint, pad: jint, vel: jint) {
    crate::pads::set_cell(step.max(0) as usize, pad.max(0) as usize, vel.clamp(0, 127) as u8);
}

/// The whole pattern: `steps`, and `cells` (64 steps × 16 pads, velocities)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padPattern(env: JNIEnv, _c: JClass, steps: jint, cells: jni::objects::JByteArray) {
    let n = env.get_array_length(&cells).unwrap_or(0).max(0) as usize;
    let mut buf = vec![0i8; n];
    if env.get_byte_array_region(&cells, 0, &mut buf).is_err() { return; }
    let v: Vec<u8> = buf.iter().map(|&b| b as u8).collect();
    crate::pads::set_pattern(steps.max(1) as usize, &v);
}

/// The pattern as it is now (64 × 16 velocities: recording changes it)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padCells(env: JNIEnv, _c: JClass, out: jni::objects::JByteArray) {
    let v: Vec<i8> = crate::pads::cells().iter().map(|&b| b as i8).collect();
    let _ = env.set_byte_array_region(&out, 0, &v);
}

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padSteps(_e: JNIEnv, _c: JClass, steps: jint) { crate::pads::set_steps(steps.max(1) as usize); }

/// Swing: how late every second sixteenth comes, in sixteenths (0..0.75)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padSwing(_e: JNIEnv, _c: JClass, swing: jfloat) { crate::pads::set_swing(swing); }

#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padPlay(_e: JNIEnv, _c: JClass, on: jni::sys::jboolean) { crate::pads::play(on != 0); }

/// The pads' volume (1: as is)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padGain(_e: JNIEnv, _c: JClass, g: jfloat) {
    crate::pads::GAIN.store(g.clamp(0.0, 4.0).to_bits(), std::sync::atomic::Ordering::Relaxed);
}

/// [playing, step (float, -1 none), steps] then the 16 pads' lights (0..1)
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padInfo(env: JNIEnv, _c: JClass, out: JFloatArray) {
    let mut v = [0f32; 3 + 2 * crate::pads::PADS];
    crate::pads::info(&mut v);
    let _ = env.set_float_array_region(&out, 0, &v);
}

/// Pad `pad`'s sound as it holds it (44.1 kHz stereo 16-bit), for a project; null when empty
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padPcm(env: JNIEnv, _c: JClass, pad: jint) -> jni::sys::jshortArray {
    let Some(b) = crate::pads::pcm(pad.max(0) as usize) else { return std::ptr::null_mut() };
    match env.new_short_array(b.len() as i32) {
        Ok(a) => { let _ = env.set_short_array_region(&a, 0, &b); a.into_raw() }
        Err(_) => std::ptr::null_mut(),
    }
}

/// The pattern played `repeats` times at `bpm`, as a sound (44.1 kHz stereo 16-bit); null when nothing plays
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padBounce(env: JNIEnv, _c: JClass, bpm: jfloat, repeats: jint) -> jni::sys::jshortArray {
    let r = std::panic::catch_unwind(|| crate::pads::bounce(bpm as f64, repeats.clamp(1, 64) as usize));
    let Ok(Some(b)) = r else { return std::ptr::null_mut() };
    match env.new_short_array(b.len() as i32) {
        Ok(a) => { let _ = env.set_short_array_region(&a, 0, &b); a.into_raw() }
        Err(_) => std::ptr::null_mut(),
    }
}

/// The sequencer's ⏻: asleep, the audio thread skips it
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padEnable(_e: JNIEnv, _c: JClass, on: jni::sys::jboolean) {
    crate::pads::ENABLED.store(on != 0, std::sync::atomic::Ordering::Relaxed);
    if on == 0 { crate::pads::play(false); }
}

/// Pad `pad` through its own effect (fx.rs track 7 + pad) or dry
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padFx(_e: JNIEnv, _c: JClass, pad: jint, on: jni::sys::jboolean) {
    if (0..crate::pads::PADS as i32).contains(&pad) { crate::pads::FX_ON[pad as usize].store(on != 0, std::sync::atomic::Ordering::Relaxed); }
}

/// 0.96: pad `pad` muted or not
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padMute(_e: JNIEnv, _c: JClass, pad: jint, on: jni::sys::jboolean) {
    if (0..crate::pads::PADS as i32).contains(&pad) { crate::pads::MUTED[pad as usize].store(on != 0, std::sync::atomic::Ordering::Relaxed); }
}

/// Pad `pad`'s gesture on its effect: (beat in the pattern, x, y, down 0/1) one after the other
#[no_mangle]
pub extern "system" fn Java_app_fm1mix_Native_padGesture(env: JNIEnv, _c: JClass, pad: jint, pts: JFloatArray) {
    let n = env.get_array_length(&pts).unwrap_or(0).max(0) as usize;
    let mut v = vec![0f32; n];
    if env.get_float_array_region(&pts, 0, &mut v).is_err() { return; }
    let mut g: Vec<(f32, f32, f32, bool)> = v.chunks_exact(4).map(|c| (c[0], c[1].clamp(0.0, 1.0), c[2].clamp(0.0, 1.0), c[3] > 0.5)).collect();
    g.sort_by(|a, b| a.0.partial_cmp(&b.0).unwrap_or(std::cmp::Ordering::Equal));
    crate::pads::set_gesture(pad.max(0) as usize, g);
}
