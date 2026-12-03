//! The phone's microphone, as a source of the recorder (0.55; RichAldana).
//!
//! The app reads the microphone (MicIn.kt: an AudioRecord at 44.1 kHz, unprocessed when the phone allows it) and
//! pushes what it reads here; the recorder takes, for every block the mixer makes, as many frames as the block has.
//! The microphone is recorded only: it is not in the mix nor in the mixer (no feedback without headphones).
//! The queue is kept short ([CAP] frames): the microphone's clock and the output's drift apart a little, and a block
//! that finds too little is filled with silence; one that finds too much leaves the oldest behind.

use std::collections::VecDeque;
#[cfg(not(test))]
use std::sync::atomic::AtomicBool;
use std::sync::atomic::{AtomicU32, Ordering::Relaxed};
use std::sync::Mutex;

/// frames kept at most (stereo): 0.25 s
pub const CAP: usize = 11_025;

/// how much of the microphone goes into the recorded mix (f32 bits; 0 = none, the default): the voice on the mix's
/// file only, never in what is heard (so no feedback)
static MIX_GAIN: AtomicU32 = AtomicU32::new(0);
pub fn set_mix_gain(g: f32) { MIX_GAIN.store(g.clamp(0.0, 16.0).to_bits(), Relaxed) }
pub fn mix_gain() -> f32 { f32::from_bits(MIX_GAIN.load(Relaxed)) }

/// its level since the last look (peak, 0..1, f32 bits), for the app's meter
static PEAK: AtomicU32 = AtomicU32::new(0);

// the queue and whether it runs: one for the app; in the tests one a thread (they run side by side)
#[cfg(not(test))]
static ON: AtomicBool = AtomicBool::new(false);
#[cfg(not(test))]
static QUEUE: Mutex<VecDeque<i16>> = Mutex::new(VecDeque::new());
#[cfg(not(test))]
fn on() -> bool { ON.load(Relaxed) }
#[cfg(not(test))]
fn put_on(v: bool) { ON.store(v, Relaxed) }
#[cfg(not(test))]
fn with_q<R>(f: impl FnOnce(&mut VecDeque<i16>) -> R) -> R { f(&mut QUEUE.lock().unwrap_or_else(|p| p.into_inner())) }

#[cfg(test)]
thread_local! {
    static T_ON: std::cell::Cell<bool> = const { std::cell::Cell::new(false) };
    static T_Q: std::cell::RefCell<VecDeque<i16>> = const { std::cell::RefCell::new(VecDeque::new()) };
}
#[cfg(test)]
fn on() -> bool { T_ON.with(|c| c.get()) }
#[cfg(test)]
fn put_on(v: bool) { T_ON.with(|c| c.set(v)) }
#[cfg(test)]
fn with_q<R>(f: impl FnOnce(&mut VecDeque<i16>) -> R) -> R { T_Q.with(|q| f(&mut q.borrow_mut())) }

/// What the microphone gave: `channels` 1 (copied to both sides) or 2 (interleaved).
pub fn push(samples: &[i16], channels: usize) {
    if !on() { return; }
    let mut peak = 0i32;
    with_q(|q| {
        if channels == 1 {
            for &s in samples { q.push_back(s); q.push_back(s); peak = peak.max((s as i32).abs()); }
        } else {
            for &s in samples { q.push_back(s); peak = peak.max((s as i32).abs()); }
            if q.len() % 2 == 1 { q.pop_back(); }
        }
        while q.len() > 2 * CAP { q.pop_front(); q.pop_front(); }
    });
    let p = (peak as f32 / 32768.0).max(f32::from_bits(PEAK.load(Relaxed)));
    PEAK.store(p.to_bits(), Relaxed);
}

/// `n` samples (stereo, interleaved) for a block: what came, then silence. Empty when the microphone is off.
pub fn take(n: usize) -> Vec<i16> {
    if !on() { return Vec::new(); }
    let mut out: Vec<i16> = with_q(|q| { let k = n.min(q.len()); q.drain(..k).collect() });
    out.resize(n, 0);
    out
}

/// Start or stop taking from the microphone (the queue starts empty).
pub fn set_on(on: bool) {
    with_q(|q| q.clear());
    PEAK.store(0, Relaxed);
    put_on(on);
}

/// The peak since the last call (0..1).
pub fn peak() -> f32 { f32::from_bits(PEAK.swap(0, Relaxed)) }

#[cfg(test)]
pub(crate) static TEST_LOCK: Mutex<()> = Mutex::new(());   // (the peak is shared)

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_mono_microphone_comes_out_stereo_and_padded_with_silence() {
        let _g = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        set_on(true);
        push(&[100, -200, 300], 1);
        let b = take(8);
        assert_eq!(b, vec![100, 100, -200, -200, 300, 300, 0, 0]);
        assert!((peak() - 300.0 / 32768.0).abs() < 1e-6);
        assert_eq!(take(4), vec![0, 0, 0, 0]);
        set_on(false);
        assert!(take(4).is_empty());
    }

    #[test]
    fn the_queue_stays_short_keeping_the_newest() {
        let _g = TEST_LOCK.lock().unwrap_or_else(|p| p.into_inner());
        set_on(true);
        let a: Vec<i16> = (0..(CAP as i32 + 100)).map(|i| (i % 30000) as i16).collect();
        push(&a, 1);
        let b = take(2);
        assert_eq!(b[0], 100, "the 100 oldest frames were left behind");
        set_on(false);
    }
}
