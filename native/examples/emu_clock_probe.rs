//! Does a firmware send its MIDI clock over the emulated FM-1's USB when it plays? (the emulator as the app's master)
//! cargo run --release --example emu_clock_probe -- firmware.fwsc [seconds]
use fm1mix::engine::{Engine, EMU_USB};
use std::time::{Duration, Instant};

fn main() {
    let a: Vec<String> = std::env::args().collect();
    let pkg = std::fs::read(&a[1]).unwrap();
    let secs: u64 = a.get(2).and_then(|s| s.parse().ok()).unwrap_or(6);
    EMU_USB.store(true, std::sync::atomic::Ordering::Relaxed);
    let e = Engine::start(&pkg, None, 240, false).expect("boot");
    let mut out = vec![0i16; 512];
    let pump = |e: &Engine, ms: u64, out: &mut Vec<i16>, log: &mut Vec<(f64, Vec<u8>)>, t0: Instant| {
        let t = Instant::now();
        while t.elapsed() < Duration::from_millis(ms) {
            e.read_mixed(out, 1.0, 0.0);
            while let Some(m) = e.usb_take() { log.push((t0.elapsed().as_secs_f64(), m)); }
            std::thread::sleep(Duration::from_millis(5));
        }
    };
    let t0 = Instant::now();
    let mut log = Vec::new();
    pump(&e, 3000, &mut out, &mut log, t0);
    println!("product: {:?}; before PLAY: {} messages", e.usb_product(), log.len());
    let before = log.len();
    e.key(12, true);
    pump(&e, 120, &mut out, &mut log, t0);
    e.key(12, false);
    pump(&e, secs * 1000, &mut out, &mut log, t0);
    let after = &log[before..];
    let count = |b: u8| after.iter().filter(|(_, m)| m.contains(&b)).count();
    println!("after PLAY: {} messages; F8 clock {}, FA start {}, FB cont {}, FC stop {}", after.len(), count(0xF8), count(0xFA), count(0xFB), count(0xFC));
    let ticks: Vec<f64> = after.iter().filter(|(_, m)| m.contains(&0xF8)).map(|(t, _)| *t).collect();
    if ticks.len() > 48 {
        let span = ticks[ticks.len() - 1] - ticks[24];
        println!("tempo about {:.1} BPM", (ticks.len() - 25) as f64 / 24.0 / span * 60.0);
    }
    for (t, m) in after.iter().filter(|(_, m)| !m.contains(&0xF8)).take(12) { println!("  {t:.3}s {m:02X?}"); }
    let _ = e.stop();
}
