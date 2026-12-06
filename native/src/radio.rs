//! The web radio's strip: the app decodes a stream (Kotlin) and pushes it here at its own rate ([`push_at`]: turned
//! into 44.1 kHz stereo by the recorder's windowed sinc; RadioPlayer.kt did it by straight lines until 0.48, which
//! blurred and folded the highs: docs/AUDIT-son-latence.md); the mixer pulls a block
//! for every block it makes, adds it to what plays, and hands it to the recorder as a source of its own.
//! Underrun: silence (the stream is late); overrun: the oldest is dropped (the stream is ahead).
use std::collections::VecDeque;
use std::sync::atomic::{AtomicBool, AtomicU32, Ordering};
use std::sync::Mutex;

/// The most kept (3 s of stereo at 44.1 kHz).
const MAX: usize = 44100 * 2 * 3;

static Q: Mutex<VecDeque<f32>> = Mutex::new(VecDeque::new());
/// the stream's resampler, and the rate it was made for (a stream at another rate makes a new one)
static RS: Mutex<Option<(u32, crate::recorder::Resampler)>> = Mutex::new(None);
pub static ON: AtomicBool = AtomicBool::new(false);
/// the volume, a float's bits (1.0 = as it comes)
pub static GAIN: AtomicU32 = AtomicU32::new(0x3F80_0000);
/// blocks that found nothing (the stream late)
pub static UNDERRUNS: AtomicU32 = AtomicU32::new(0);

pub fn set_on(on: bool) {
    ON.store(on, Ordering::Relaxed);
    if !on { clear(); }
}

pub fn set_gain(g: f32) { GAIN.store(g.clamp(0.0, 2.0).to_bits(), Ordering::Relaxed); }

pub fn clear() {
    if let Ok(mut q) = Q.lock() { q.clear(); }
    if let Ok(mut r) = RS.lock() { *r = None; }
}

/// What the decoder gave: `pcm` interleaved by `ch` (1 or 2) at `rate` Hz, 16-bit; into 44.1 kHz stereo, then [push].
pub fn push_at(pcm: &[i16], rate: u32, ch: usize) {
    if !ON.load(Ordering::Relaxed) || !(8000..=192_000).contains(&rate) { return; }
    let ch = ch.clamp(1, 2);
    let frames = pcm.len() / ch;
    let st: Vec<f32> = (0..frames).flat_map(|k| [pcm[k * ch] as f32, pcm[k * ch + ch - 1] as f32]).collect();
    if rate == 44_100 { push(&st); return; }
    let mut out = Vec::with_capacity(st.len() * 44_100 / rate as usize + 64);
    if let Ok(mut g) = RS.lock() {
        if g.as_ref().map(|(r, _)| *r != rate).unwrap_or(true) { *g = Some((rate, crate::recorder::Resampler::new(2, rate, 44_100))); }
        if let Some((_, rs)) = g.as_mut() { rs.process(&st, &mut out); }
    }
    push(&out);
}

/// Interleaved stereo samples in the 16-bit scale (as f32).
pub fn push(s: &[f32]) {
    if !ON.load(Ordering::Relaxed) { return; }
    if let Ok(mut q) = Q.lock() {
        q.extend(s.iter().copied());
        let over = q.len().saturating_sub(MAX);
        if over > 0 { q.drain(..over & !1); }
    }
}

/// Seconds waiting (for the screen).
pub fn queued_ms() -> u32 { Q.lock().map(|q| (q.len() / 2 * 1000 / 44100) as u32).unwrap_or(0) }

/// `n` samples (stereo interleaved) at the volume, silence where the stream is late; never waits for the lock.
/// Nothing (empty) when the radio is off.
/// As [pull], into `out` (emptied when off; else made `n` long, its capacity kept: no allocation once sized)
pub fn pull_into(out: &mut Vec<f32>, n: usize) {
    out.clear();
    if !ON.load(Ordering::Relaxed) { return; }
    let g = f32::from_bits(GAIN.load(Ordering::Relaxed));
    out.resize(n, 0.0);
    if let Ok(mut q) = Q.try_lock() {
        let take = q.len().min(n);
        for (i, v) in q.drain(..take).enumerate() { out[i] = v * g; }
        if take < n { UNDERRUNS.fetch_add(1, Ordering::Relaxed); }
    }
}

pub fn pull(n: usize) -> Vec<f32> {
    if !ON.load(Ordering::Relaxed) { return Vec::new(); }
    let g = f32::from_bits(GAIN.load(Ordering::Relaxed));
    let mut out = vec![0f32; n];
    if let Ok(mut q) = Q.try_lock() {
        let take = q.len().min(n);
        for (i, v) in q.drain(..take).enumerate() { out[i] = v * g; }
        if take < n { UNDERRUNS.fetch_add(1, Ordering::Relaxed); }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Mutex as M;
    static LOCK: M<()> = M::new(());

    #[test]
    fn off_gives_nothing_and_on_gives_what_was_pushed_then_silence() {
        let _l = LOCK.lock().unwrap();
        set_on(false);
        push(&[1.0, 2.0]);
        assert!(pull(4).is_empty());
        set_on(true); set_gain(1.0);
        push(&[10.0, 20.0, 30.0, 40.0]);
        assert_eq!(pull(6), vec![10.0, 20.0, 30.0, 40.0, 0.0, 0.0]);
        set_on(false);
    }

    #[test]
    fn a_48_khz_stream_comes_out_at_44_1_khz_with_its_pitch() {
        let _l = LOCK.lock().unwrap();
        set_on(true); set_gain(1.0); clear();
        // 1 s of a 1 kHz mono sine at 48 kHz, in decoder-sized pieces
        let x: Vec<i16> = (0..48_000).map(|i| ((2.0 * std::f64::consts::PI * 1000.0 * i as f64 / 48_000.0).sin() * 10_000.0) as i16).collect();
        for c in x.chunks(1152) { push_at(c, 48_000, 1); }
        let n = (queued_ms() as usize) * 441 / 10;
        assert!((n as i64 - 44_100).abs() < 100, "about a second at 44.1 kHz: {n} frames");
        let y = pull(2 * 44_000);
        let l: Vec<f32> = y.iter().step_by(2).copied().collect();
        let crossings = l[200..44_000].windows(2).filter(|w| (w[0] < 0.0) != (w[1] < 0.0)).count();
        assert!((crossings as i64 - 2 * 43_800 * 1000 / 44_100).abs() <= 4, "still 1 kHz: {crossings}");
        let peak = l[200..].iter().fold(0f32, |m, v| m.max(v.abs()));
        assert!((peak - 10_000.0).abs() < 60.0, "same level: {peak}");
        set_on(false);
    }

    #[test]
    fn volume_applies_and_the_queue_is_bounded() {
        let _l = LOCK.lock().unwrap();
        set_on(true); set_gain(0.5); clear();
        push(&[100.0, -100.0]);
        assert_eq!(pull(2), vec![50.0, -50.0]);
        set_gain(1.0);
        push(&vec![1.0; MAX + 1000]);
        assert!(queued_ms() <= 3000);
        set_on(false);
    }
}
