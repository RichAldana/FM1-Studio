//! fm1mix: the emulated FM-1 (fm1-emu) plus a USB-audio mixer, for Android through JNI.
pub mod engine;
pub mod usbin;
pub mod recorder;
pub mod dsp;
pub mod state;
pub mod fx;
pub mod loops;
pub mod scene;
pub mod pads;
pub mod radio;
pub mod hint;
pub mod flac;
pub mod clocksync;
pub mod mic;
pub mod clock;
pub mod perf;
pub mod out;
mod jni_api;

/// The lock `m` for the audio thread: tried again when the screen holds it, never waited for longer than about half a
/// millisecond (0.97: at the first refusal the block was lost, a small click). A few short naps after the first tries
/// (0.99): on a busy phone the thread that holds it may be waiting for this very core.
pub(crate) fn lock_soon<T>(m: &std::sync::Mutex<T>) -> Option<std::sync::MutexGuard<'_, T>> {
    for k in 0..40 {
        match m.try_lock() {
            Ok(g) => return Some(g),
            Err(std::sync::TryLockError::Poisoned(p)) => return Some(p.into_inner()),
            Err(std::sync::TryLockError::WouldBlock) if k < 32 => for _ in 0..16 { std::hint::spin_loop() },
            Err(std::sync::TryLockError::WouldBlock) => std::thread::sleep(std::time::Duration::from_micros(40)),
        }
    }
    None
}
