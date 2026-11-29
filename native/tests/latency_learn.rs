//! The queues learn how little they need (engine.rs EMU_LEARN, dsp.rs read_adaptive): a real firmware booted
//! headless, read the way the phone's output does (small blocks, at their pace), with a fake real FM-1 coming in by
//! 2 ms packets; after the learning, both queues hold well under their settings, without a dropout.
//! FM1_TEST_FWSC=/path/to/firmware.fwsc cargo test --release --test latency_learn -- --nocapture
use fm1mix::engine::Engine;
use std::time::{Duration, Instant};

#[test]
fn both_queues_learn_a_short_target() { run(false, 50.0, 60.0) }

#[test]
fn both_queues_learn_a_short_target_in_low_latency() { run(true, 20.0, 25.0) }

fn run(low: bool, emu_cap: f32, ext_cap: f32) {
    let Ok(path) = std::env::var("FM1_TEST_FWSC") else {
        eprintln!("FM1_TEST_FWSC not set: skipped");
        return;
    };
    let pkg = std::fs::read(path).unwrap();
    let e = Engine::start(&pkg, None, 240, false).expect("boot");
    e.set_latency(low, 0);                                    // normal: 50 ms emulated, 60 ms captured; low: 20 and 25
    let t0 = Instant::now();
    let (block, mut phase, mut made, mut fed) = (96usize, 0f32, 0u64, 0u64);
    let mut next = Instant::now();
    let mut queued = Vec::new();
    while t0.elapsed() < Duration::from_secs(16) {
        // the real FM-1: whatever 2 ms packets are due by now
        let due = (t0.elapsed().as_secs_f64() * 44_100.0) as u64;
        while fed + 88 <= due {
            let mut p = vec![0i16; 176];
            for f in 0..88 { let v = (phase.sin() * 6000.0) as i16; phase += 0.0627; p[2 * f] = v; p[2 * f + 1] = v; }
            e.push_capture(&p);
            fed += 88;
        }
        let mut out = vec![0i16; 2 * block];
        e.read_mixed(&mut out, 1.0, 1.0);
        made += block as u64;
        if t0.elapsed() > Duration::from_secs(14) {
            let st = e.status();
            if let Some(q) = st.split("queued ").nth(1).and_then(|r| r.split(' ').next()).and_then(|v| v.parse::<f64>().ok()) { queued.push(q); }
        }
        next += Duration::from_secs_f64(block as f64 / 44_100.0);
        if let Some(w) = next.checked_duration_since(Instant::now()) { std::thread::sleep(w); }
    }
    let st = e.status();
    let (emu, ext) = (e.emu_learned_ms(), e.ext_learned_ms());
    let q = queued.iter().sum::<f64>() / queued.len().max(1) as f64;
    eprintln!("{}: learned: emulated {emu:.1} ms (queue {q:.0} ms), captured {ext:.1} ms; {made} frames; {st}", if low { "low" } else { "normal" });
    assert!(emu > 0.0 && emu <= emu_cap, "the emulated queue learned, at most its {emu_cap} ms: {emu}");
    assert!(ext > 0.0 && ext < ext_cap, "the captured queue learned under its {ext_cap} ms: {ext}");
    let under = st.split("out underruns ").nth(1).and_then(|r| r.split(' ').next()).and_then(|v| v.parse::<u64>().ok()).unwrap_or(99);
    assert!(under <= 1, "no dropout (one at the very start is the boot): {st}");
    drop(e.stop());
}
