//! The emulated FM-1 as the master with the app's tempo (clock.rs): does the beat the app follows run at that tempo,
//! from the Start? cargo run --release --example master_probe -- firmware.fwsc
use fm1mix::{clock, engine::Engine, fx};
use std::sync::atomic::Ordering::Relaxed;
use std::time::{Duration, Instant};

fn main() {
    let a: Vec<String> = std::env::args().collect();
    let pkg = std::fs::read(&a[1]).unwrap();
    let e = Engine::start(&pkg, None, 240, false).expect("boot");
    let mut out = vec![0i16; 512];
    let t = Instant::now();
    while t.elapsed() < Duration::from_millis(2500) { e.read_mixed(&mut out, 1.0, 0.0); std::thread::sleep(Duration::from_micros(5805)); }
    clock::MASTER.store(clock::M_EMU, Relaxed);
    clock::EMU_MODE.store(clock::E_APP, Relaxed);
    fx::set_bpm(120.0);
    clock::app_transport(true);
    let t0 = Instant::now();
    let mut first: Option<(f64, f64)> = None;
    let mut last = (0.0, 0.0);
    let mut frames = 0u64;
    let mut f_first = 0u64;
    let mut f_last = 0u64;
    while t0.elapsed() < Duration::from_secs(4) {
        e.read_mixed(&mut out, 1.0, 0.0);
        frames += 256;
        let i = fx::info();
        let s = t0.elapsed().as_secs_f64();
        if i[2] > 1.5 { if first.is_none() { first = Some((s, i[1] as f64)); f_first = frames; } last = (s, i[1] as f64); f_last = frames; }
        std::thread::sleep(Duration::from_micros(5805));
    }
    let (s0, b0) = first.expect("the emulated clock never came");
    println!("first heard {:.3} s after the Start (beat {:.3}); then {:.2} beats in {:.2} s: {:.1} BPM",
        s0, b0, last.1 - b0, last.0 - s0, (last.1 - b0) / (last.0 - s0) * 60.0);
    println!("by the frames heard: {:.2} beats in {} frames: {:.2} BPM", last.1 - b0, f_last - f_first, (last.1 - b0) / ((f_last - f_first) as f64 / 44100.0) * 60.0);
    clock::app_transport(false);
    let t = Instant::now();
    while t.elapsed() < Duration::from_millis(300) { e.read_mixed(&mut out, 1.0, 0.0); std::thread::sleep(Duration::from_micros(5805)); }
    println!("after Stop: {:?}", fx::info());
    let _ = e.stop();
}
