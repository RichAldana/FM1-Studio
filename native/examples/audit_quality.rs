//! Audit of the sound's quality (docs/AUDIT-son-latence.md): runs test tones through each of the app's audio bricks
//! as the app has them, and writes what comes out (mono f32, raw) with a manifest, for tools/audit/analyze.py.
//! cargo run --release --example audit_quality -- OUT_DIR
//!
//! Bricks: the loops' loader resampler (loops::resample), the recorder's 44.1 -> 48 kHz resampler and the same cubic
//! at a drift's ratio (the real FM-1 read at the phone's clock: dsp::DriftReader has the same windowed sinc since 0.48, the same cubic before), the web
//! radio's linear resampler (a copy of RadioPlayer.kt's), the limiter (dsp::Limiter), the pad's effects that shape
//! the sound hardest (FxEngine), and the loops' stretch (loops::stretch_pcm, Signalsmith Stretch).
use fm1mix::{dsp, fx, loops, recorder};
use std::f64::consts::PI;
use std::io::Write;

struct Out {
    dir: String,
    man: Vec<String>,
}

impl Out {
    /// `kind`: "sine" (the tone `fout` expected, at `amp` full scale), "alias" (nothing expected; `fout` is where the
    /// alias falls, `amp` the input's level), "harm" (a distortion: harmonics of `fout` expected, the rest is aliasing)
    fn put(&mut self, name: &str, kind: &str, fs: f64, fin: f64, fout: f64, amp: f64, x: &[f32]) {
        let path = format!("{}/{}.f32", self.dir, name);
        let mut f = std::fs::File::create(&path).unwrap();
        let mut b = Vec::with_capacity(x.len() * 4);
        for v in x { b.extend(v.to_le_bytes()); }
        f.write_all(&b).unwrap();
        self.man.push(format!("{{\"name\":\"{name}\",\"kind\":\"{kind}\",\"fs\":{fs},\"fin\":{fin},\"fout\":{fout},\"amp\":{amp}}}"));
    }
}

fn sine(f: f64, fs: f64, secs: f64, amp: f64) -> Vec<f64> {
    (0..(secs * fs) as usize).map(|i| amp * (2.0 * PI * f * i as f64 / fs).sin()).collect()
}
fn stereo(m: &[f64]) -> Vec<f32> { m.iter().flat_map(|&v| [v as f32, v as f32]).collect() }
fn left(s: &[f32]) -> Vec<f32> { s.iter().step_by(2).copied().collect() }

/// RadioPlayer.kt's push(): linear interpolation, the result truncated to a short (toInt), one stream in one go
fn radio_linear(pcm: &[i16], from: f64, to: f64) -> Vec<f32> {
    let step = from / to;
    let frames = pcm.len();
    let mut out = Vec::new();
    let mut p = 0.0f64;
    loop {
        let k = p as usize;
        if k + 1 >= frames { break; }
        let t = (p - k as f64) as f32;
        let l0 = pcm[k] as f32;
        let l1 = pcm[k + 1] as f32;
        out.push(((l0 + (l1 - l0) * t) as i32) as i16 as f32);
        p += step;
    }
    out
}

fn main() {
    let dir = std::env::args().nth(1).expect("OUT_DIR");
    std::fs::create_dir_all(&dir).unwrap();
    let mut o = Out { dir: dir.clone(), man: Vec::new() };

    // 1. the loops' loader: a 48 kHz file into 44.1 kHz
    for &f in &[1000.0, 10000.0, 18000.0, 20000.0, 21000.0] {
        let x = stereo(&sine(f, 48000.0, 2.0, 0.5));
        let y = left(&loops::resample(&x, 48000.0, 44100.0));
        o.put(&format!("loop_rs_{f}"), "sine", 44100.0, f, f, 0.5, &y);
    }
    for &f in &[22500.0, 23000.0, 23500.0] {
        let x = stereo(&sine(f, 48000.0, 2.0, 0.5));
        let y = left(&loops::resample(&x, 48000.0, 44100.0));
        o.put(&format!("loop_rs_alias_{f}"), "alias", 44100.0, f, 44100.0 - f, 0.5, &y);
    }

    // 2. the recorder at 48 kHz (cubic, Catmull-Rom), 3. the same cubic at a drift's ratio (300 ppm)
    for &f in &[1000.0, 5000.0, 10000.0, 15000.0, 20000.0] {
        let x: Vec<f32> = sine(f, 44100.0, 2.0, 0.5).iter().map(|&v| v as f32).collect();
        let mut rs = recorder::Resampler::new(1, 44_100, 48_000);
        let mut y = Vec::new();
        for c in x.chunks(256) { rs.process(c, &mut y); }
        o.put(&format!("rec48_{f}"), "sine", 48000.0, f, f, 0.5, &y);
        let mut rs = recorder::Resampler::new(1, 44_100, 44_087);
        let mut y = Vec::new();
        for c in x.chunks(256) { rs.process(c, &mut y); }
        o.put(&format!("drift_{f}"), "sine", 44087.0, f, f, 0.5, &y);
    }

    // 4. the web radio: a 48 kHz stream into 44.1 kHz, as RadioPlayer.kt does it
    for &f in &[1000.0, 5000.0, 10000.0, 15000.0, 20000.0] {
        let x: Vec<i16> = sine(f, 48000.0, 2.0, 0.5).iter().map(|&v| (v * 32767.0).round() as i16).collect();
        let y: Vec<f32> = radio_linear(&x, 48000.0, 44100.0).iter().map(|v| v / 32767.0).collect();
        o.put(&format!("radio_{f}"), "sine", 44100.0, f, f, 0.5, &y);
    }
    for &f in &[22500.0, 23000.0, 23500.0] {
        let x: Vec<i16> = sine(f, 48000.0, 2.0, 0.5).iter().map(|&v| (v * 32767.0).round() as i16).collect();
        let y: Vec<f32> = radio_linear(&x, 48000.0, 44100.0).iter().map(|v| v / 32767.0).collect();
        o.put(&format!("radio_alias_{f}"), "alias", 44100.0, f, 44100.0 - f, 0.5, &y);
    }

    // 4 bis. the web radio since 0.48: the decoder's samples resampled natively (radio::push_at: recorder::Resampler)
    for &f in &[1000.0, 5000.0, 10000.0, 15000.0, 20000.0, 22500.0, 23000.0, 23500.0] {
        let x: Vec<f32> = sine(f, 48000.0, 2.0, 0.5).iter().map(|&v| ((v * 32767.0).round()) as f32).collect();
        let mut rs = recorder::Resampler::new(1, 48_000, 44_100);
        let mut y = Vec::new();
        for c in x.chunks(1152) { rs.process(c, &mut y); }
        let y: Vec<f32> = y.iter().map(|v| v / 32767.0).collect();
        if f < 22050.0 { o.put(&format!("radio048_{f}"), "sine", 44100.0, f, f, 0.5, &y); }
        else { o.put(&format!("radio048_alias_{f}"), "alias", 44100.0, f, 44100.0 - f, 0.5, &y); }
    }

    // 5. the limiter: two full-scale sources summed (2x), and one at half scale (untouched)
    for &(f, a) in &[(50.0, 2.0), (100.0, 2.0), (1000.0, 2.0), (1000.0, 0.5)] {
        let mut x: Vec<f32> = stereo(&sine(f, 44100.0, 2.0, a * 32768.0));
        let mut l = dsp::Limiter::default();
        l.process(&mut x);
        let y: Vec<f32> = left(&x).iter().map(|v| v / 32768.0).collect();
        o.put(&format!("limiter_{f}_{a}"), "sine", 44100.0, f, f, a, &y);
    }

    // 6. the pad's effects that shape the sound hardest, touched at their strongest
    let json = std::fs::read_to_string(concat!(env!("CARGO_MANIFEST_DIR"), "/../app/src/main/assets/fx_profiles.json")).unwrap();
    let mut e = fx::FxEngine::load(&json).unwrap();
    let mut run_fx = |id: &str, x: f32, y: f32, f: f64, amp: f64| -> Vec<f32> {
        let i = e.list().iter().position(|p| p.id == id).expect("no such effect");
        fx::select(-1);
        let tone = stereo(&sine(f, 44100.0, 4.0, amp * 32768.0));
        let mut out = Vec::new();
        fx::select(i as i32);
        for (k, c) in tone.chunks(2048).enumerate() {
            if k == 10 { fx::touch(x, y, true); }
            let mut b = c.to_vec();
            e.process(&mut b);
            if k >= 40 { out.extend(left(&b).iter().map(|v| v / 32768.0)); }
        }
        fx::touch(x, y, false);
        for _ in 0..40 { let mut b = vec![0f32; 2048]; e.process(&mut b); }
        fx::select(-1);
        out
    };
    for &f in &[1000.0, 3500.0, 7000.0] {
        let y = run_fx("faust.drive", 1.0, 1.0, f, 0.5);
        o.put(&format!("fx_drive_{f}"), "harm", 44100.0, f, f, 0.5, &y);
        let y = run_fx("surge.shaper", 0.75, 1.0, f, 0.5);
        o.put(&format!("fx_shaper_hard_{f}"), "harm", 44100.0, f, f, 0.5, &y);
    }
    // the pad's Pitch at +7 semitones (x: -12..12 on 0..1), fully wet
    let up7 = 440.0 * 2f64.powf(7.0 / 12.0);
    let y = run_fx("faust.pitch", (7.0 + 12.0) / 24.0, 1.0, 440.0, 0.5);
    o.put("fx_pitch_+7_440", "sine", 44100.0, 440.0, up7, 0.5, &y);

    // 7. the loops' stretch (Signalsmith Stretch): 1.25x as long, and +7 semitones keeping the length
    let pcm: Vec<i16> = sine(440.0, 44100.0, 4.0, 0.5).iter().flat_map(|&v| { let s = (v * 32767.0).round() as i16; [s, s] }).collect();
    let y: Vec<f32> = left(&loops::stretch_pcm(&pcm, 1.25, 0.0).unwrap().iter().map(|&v| v as f32 / 32767.0).collect::<Vec<_>>());
    o.put("stretch_1.25_440", "sine", 44100.0, 440.0, 440.0, 0.5, &y);
    let y: Vec<f32> = left(&loops::stretch_pcm(&pcm, 1.0, 7.0).unwrap().iter().map(|&v| v as f32 / 32767.0).collect::<Vec<_>>());
    o.put("stretch_+7_440", "sine", 44100.0, 440.0, up7, 0.5, &y);
    let pcm: Vec<i16> = sine(3000.0, 44100.0, 4.0, 0.5).iter().flat_map(|&v| { let s = (v * 32767.0).round() as i16; [s, s] }).collect();
    let y: Vec<f32> = left(&loops::stretch_pcm(&pcm, 1.25, 0.0).unwrap().iter().map(|&v| v as f32 / 32767.0).collect::<Vec<_>>());
    o.put("stretch_1.25_3000", "sine", 44100.0, 3000.0, 3000.0, 0.5, &y);

    // what a better resampler would cost: 30 s of stereo through the windowed sinc (32 taps) and through the cubic
    let x = stereo(&sine(1000.0, 44100.0, 30.0, 0.5));
    let t = std::time::Instant::now();
    let y = loops::resample(&x, 44100.0, 44087.0);
    let sinc = t.elapsed().as_secs_f64();
    let t = std::time::Instant::now();
    let mut rs = recorder::Resampler::new(2, 44_100, 44_087);
    let mut z = Vec::new();
    for c in x.chunks(512) { rs.process(c, &mut z); }
    let cubic = t.elapsed().as_secs_f64();
    println!("cost for 30 s of stereo: windowed sinc 32 taps {:.1} ms ({:.2} % of one core), cubic {:.1} ms ({:.2} %) [{} {}]",
             sinc * 1000.0, sinc / 30.0 * 100.0, cubic * 1000.0, cubic / 30.0 * 100.0, y.len(), z.len());

    std::fs::write(format!("{dir}/manifest.json"), format!("[\n{}\n]\n", o.man.join(",\n"))).unwrap();
    println!("{} cases written to {dir}", o.man.len());
}
