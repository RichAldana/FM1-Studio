//! How loud an effect's own part is (the output minus the dry sound), against the dry sound, over the pad: a grid of
//! points, each touched for two seconds of plucked notes (a new pitch every eighth at 120 bpm), after a second of the
//! same untouched. Prints dB (0 = as loud as the dry sound; under about -25 dB it is hard to hear).
//! cargo run --release --example fx_wet -- mi.texture [mi.looper ...]
use fm1mix::fx;

fn notes(start: usize, n: usize) -> Vec<f32> {
    let freqs = [220.0f32, 330.0, 262.0, 392.0, 294.0, 440.0, 247.0, 349.0];
    (0..2 * n).map(|k| {
        let t = start + k / 2;
        let step = t / 11025;                       // an eighth at 120 bpm
        let ph = (t % 11025) as f32 / 44100.0;
        let f = freqs[step % freqs.len()];
        8000.0 * (-ph * 9.0).exp() * (2.0 * std::f32::consts::PI * f * ph).sin()
    }).collect()
}

fn main() {
    let ids: Vec<String> = std::env::args().skip(1).collect();
    let json = std::fs::read_to_string(concat!(env!("CARGO_MANIFEST_DIR"), "/../app/src/main/assets/fx_profiles.json")).unwrap();
    let mut e = fx::FxEngine::load(&json).unwrap();
    for id in ids {
        let i = e.list().iter().position(|p| p.id == id).expect("no such effect");
        println!("{id}  (rows: y from 1 to 0; columns: x from 0 to 1)");
        for yi in (0..5).rev() {
            let y = yi as f32 / 4.0;
            let mut row = String::new();
            for xi in 0..5 {
                let x = xi as f32 / 4.0;
                fx::select(-1);
                let mut b = notes(0, 1024);
                e.process(&mut b);
                fx::select(i as i32);
                let mut t = 0usize;
                for _ in 0..43 { let mut b = notes(t, 1024); e.process(&mut b); t += 1024; }
                fx::touch(x, y, true);
                let (mut w2, mut d2) = (0f64, 0f64);
                for _ in 0..86 {
                    let mut b = notes(t, 1024);
                    let dry = b.clone();
                    e.process(&mut b);
                    for (o, d) in b.iter().zip(&dry) { w2 += ((o - d) as f64).powi(2); d2 += (*d as f64).powi(2); }
                    t += 1024;
                }
                fx::touch(x, y, false);
                for _ in 0..30 { let mut b = notes(t, 1024); e.process(&mut b); t += 1024; }
                row += &format!("{:7.1}", 10.0 * (w2.max(1e-9) / d2).log10());
            }
            println!("  y={y:.2} {row}");
        }
    }
    fx::select(-1);
}
