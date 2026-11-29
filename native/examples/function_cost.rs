//! What each function costs the two machines' delay (docs/AUDIT-son-latence.md §10): a real firmware booted headless,
//! read as the phone's output reads it (small blocks at their pace), with one function turned on at a time, and the
//! process held to the cores it is given (run it under `taskset -c 0,1` to leave it two, like a busy phone). For each
//! case: the audio thread's share of a core, the emulator's, what both queues learned, the dropouts.
//! Also the delay each effect puts on the sound that goes through it (an impulse, how late its first big answer is).
//!   FM1_TEST_FWSC=/path/firmware.fwsc taskset -c 0,1 cargo run --release --example function_cost [-- low] [-- OUT.tsv]
//! Author: RichAldana, GPL-3.0-only.
use fm1mix::{dsp, engine::Engine, fx, loops, perf, radio, recorder};
use std::time::{Duration, Instant};

struct Case { name: &'static str, ext: bool, loops: bool, fx: &'static [(usize, &'static str)], rec: u8, radio: bool, limiter: bool }

const NONE: &[(usize, &str)] = &[];
fn base(name: &'static str) -> Case { Case { name, ext: false, loops: false, fx: NONE, rec: 0, radio: false, limiter: true } }

fn cases() -> Vec<Case> {
    vec![
        base("base: emulated alone"),
        Case { ext: true, ..base("FM-1 plugged") },
        Case { limiter: false, ..base("limiter off") },
        Case { loops: true, ..base("4 loops playing") },
        Case { fx: &[(0, "faust.moog")], ..base("effect on ALL: filter") },
        Case { fx: &[(0, "faust.zita")], ..base("effect on ALL: big reverb") },
        Case { fx: &[(0, "faust.greyhole")], ..base("effect on ALL: greyhole") },
        Case { fx: &[(0, "faust.pitch")], ..base("effect on ALL: pitch") },
        Case { fx: &[(0, "mi.texture")], ..base("effect on ALL: texture") },
        Case { fx: &[(1, "faust.zita")], ..base("effect on EMU: big reverb") },
        Case { ext: true, fx: &[(2, "faust.zita")], ..base("effect on FM-1: big reverb") },
        Case { loops: true, fx: &[(3, "faust.zita"), (4, "faust.zita"), (5, "faust.zita"), (6, "faust.zita")], ..base("4 effects on the 4 loops") },
        Case { rec: 1, ..base("recording: the mix") },
        Case { ext: true, loops: true, rec: 4, ..base("recording: 4 files") },
        Case { radio: true, ..base("web radio") },
        Case { ext: true, loops: true, fx: &[(0, "faust.zita"), (1, "faust.moog"), (2, "faust.moog")], rec: 4, radio: true, ..base("everything on") },
    ]
}

fn fx_index(id: &str) -> i32 {
    let g = fx::ENGINE.lock().unwrap();
    g.as_ref().unwrap().list().iter().position(|p| p.id == id).unwrap_or_else(|| panic!("no effect {id}")) as i32
}

struct Result { case: &'static str, block: f32, emu: f32, emu_ms: f32, ext_ms: f32, under: u64 }

fn run(pkg: &[u8], c: &Case, low: bool, secs: u64) -> Result {
    dsp::LIMIT.store(c.limiter, std::sync::atomic::Ordering::Relaxed);
    let e = Engine::start(pkg, None, 240, false).expect("boot");
    e.set_latency(low, 0);
    // the function
    for i in 0..loops::SLOTS { loops::clear(i); }
    loops::stop_all();
    if c.loops {
        let data: Vec<f32> = (0..44100 * 20 * 2).map(|k| ((k as f32) * 0.002).sin() * 0.4).collect();
        for i in 0..loops::SLOTS {
            loops::load(i, &data, 2, 44100).unwrap();
            loops::set(i, loops::Settings { trig: loops::TRIG_TOUCH, dir: if i % 2 == 0 { loops::DIR_FORWARD } else { loops::DIR_PINGPONG }, ..Default::default() });
            loops::tap(i);
        }
    }
    for t in 0..fx::TRACKS { fx::choose(t, -1); fx::touch_on(t, 0.5, 0.5, false); }
    for &(t, id) in c.fx { fx::choose(t, fx_index(id)); fx::touch_on(t, 0.6, 0.8, true); }
    let dir = std::env::temp_dir().join(format!("fm1mix-fcost-{}", std::process::id()));
    std::fs::create_dir_all(&dir).unwrap();
    if c.rec > 0 {
        use recorder::Source::*;
        let all = [Mix, Emu, Ext, Loops];
        let files = (0..c.rec as usize).map(|k| (std::fs::File::create(dir.join(format!("r{k}.wav"))).unwrap(), all[k % 4])).collect();
        *recorder::REC.lock().unwrap() = Some(recorder::Recorder::start(files, recorder::Quality { bits: 24, rate: 48_000, channels: 2 }).unwrap());
    }
    radio::set_on(c.radio);
    // the pace
    let t0 = Instant::now();
    let (block, mut phase, mut fed, mut rfed, mut next) = (96usize, 0f32, 0u64, 0u64, Instant::now());
    let mut under0 = 0u64;
    let mut blk = Vec::new();
    let mut emu = Vec::new();
    let mut took = [0f32; perf::STAGES + 3];
    while t0.elapsed() < Duration::from_secs(secs) {
        let due = (t0.elapsed().as_secs_f64() * 44_100.0) as u64;
        if c.ext {
            while fed + 88 <= due {
                let mut p = vec![0i16; 176];
                for f in 0..88 { let v = (phase.sin() * 6000.0) as i16; phase += 0.0627; p[2 * f] = v; p[2 * f + 1] = v; }
                e.push_capture(&p);
                fed += 88;
            }
        }
        if c.radio {
            while rfed + 1152 <= due {
                let pcm: Vec<i16> = (0..2304).map(|k| (((k / 2) as f32 * 0.05).sin() * 5000.0) as i16).collect();
                radio::push_at(&pcm, 44_100, 2);
                rfed += 1152;
            }
        }
        let mut out = vec![0i16; 2 * block];
        e.read_mixed_rec(&mut out, 1.0, 1.0, 1.0);
        let el = t0.elapsed();
        if el > Duration::from_secs(2) && under0 == 0 { under0 = 1 + under_count(&e); perf::take(&mut took); }
        if el > Duration::from_secs(secs - 5) && (el.as_millis() % 1000) < 8 {
            // (once a second, the stages since the last take)
            perf::take(&mut took);
            if took[perf::BLOCK] > 0.0 { blk.push(took[perf::BLOCK]); emu.push(took[perf::STAGES]); }
        }
        next += Duration::from_secs_f64(block as f64 / 44_100.0);
        if let Some(w) = next.checked_duration_since(Instant::now()) { std::thread::sleep(w); }
    }
    let under = under_count(&e).saturating_sub(under0.saturating_sub(1));
    let (em, ex) = (e.emu_learned_ms(), e.ext_learned_ms());
    *recorder::REC.lock().unwrap() = None;
    radio::set_on(false);
    for t in 0..fx::TRACKS { fx::touch_on(t, 0.5, 0.5, false); fx::choose(t, -1); }
    loops::stop_all();
    drop(e.stop());
    let avg = |v: &Vec<f32>| if v.is_empty() { 0.0 } else { v.iter().sum::<f32>() / v.len() as f32 };
    Result { case: c.name, block: avg(&blk), emu: avg(&emu), emu_ms: em, ext_ms: ex, under }
}

fn under_count(e: &Engine) -> u64 {
    e.status().split("out underruns ").nth(1).and_then(|r| r.split(' ').next()).and_then(|v| v.parse().ok()).unwrap_or(0)
}

/// the delay a function adds on the sound that goes through it: an impulse in, where the biggest answer comes out
fn effect_delays() {
    println!("\ndelay an effect puts on the sound going through it (impulse, effect touched, ms; 0 = in step with the dry sound)");
    let json = std::fs::read_to_string(concat!(env!("CARGO_MANIFEST_DIR"), "/../app/src/main/assets/fx_profiles.json")).unwrap();
    let mut e = fx::FxEngine::load(&json).unwrap();
    let ids: Vec<String> = e.list().iter().map(|p| p.id.clone()).collect();
    for (i, id) in ids.iter().enumerate() {
        fx::select(i as i32);
        fx::touch(0.5, 0.5, true);
        for _ in 0..30 { let mut b = vec![0f32; 512]; e.process(&mut b); }   // (the attack, the smoothing)
        let mut first = None;
        let mut peak = (0usize, 0f32);
        let mut pos = 0usize;
        for k in 0..64 {
            let mut b = vec![0f32; 512];
            if k == 0 { b[0] = 20000.0; b[1] = 20000.0; }
            e.process(&mut b);
            for (j, f) in b.chunks(2).enumerate() {
                let v = f[0].abs();
                if v > 600.0 && first.is_none() { first = Some(pos + j); }
                if v > peak.1 { peak = (pos + j, v); }
            }
            pos += 256;
        }
        fx::touch(0.5, 0.5, false);
        fx::select(-1);
        for _ in 0..80 { let mut b = vec![0f32; 512]; e.process(&mut b); }
        let ms = |f: Option<usize>| f.map(|v| format!("{:.1}", v as f64 / 44.1)).unwrap_or("-".into());
        println!("{id:16} first {:>6}  biggest {:>6}", ms(first), ms(Some(peak.0)));
    }
}

fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let low = args.iter().any(|a| a == "low");
    let out = args.iter().find(|a| a.ends_with(".tsv")).cloned();
    // only=text: the cases whose name holds the text; rep=N: each N times (the queue a run learns is noisy: average several)
    let only: Vec<String> = args.iter().filter_map(|a| a.strip_prefix("only=")).map(String::from).collect();
    let rep: usize = args.iter().find_map(|a| a.strip_prefix("rep=")).and_then(|v| v.parse().ok()).unwrap_or(1);
    let no_fx_table = args.iter().any(|a| a == "nofx");
    let Ok(path) = std::env::var("FM1_TEST_FWSC") else { eprintln!("FM1_TEST_FWSC not set"); return };
    let pkg = std::fs::read(path).unwrap();
    let json = std::fs::read_to_string(concat!(env!("CARGO_MANIFEST_DIR"), "/../app/src/main/assets/fx_profiles.json")).unwrap();
    *fx::ENGINE.lock().unwrap() = Some(fx::FxBank::load(&json).unwrap());
    let secs = 18;
    println!("mode: {} · {} s a case · cores for this process: {}", if low { "low latency" } else { "normal" }, secs,
        std::thread::available_parallelism().map(|n| n.get()).unwrap_or(0));
    println!("{:34} {:>7} {:>7} {:>9} {:>8} {:>6}", "case", "audio%", "emu%", "emu q ms", "ext q ms", "drops");
    let mut tsv = String::from("case\taudio_pct\temu_pct\temu_queue_ms\text_queue_ms\tdropouts\n");
    for c in cases().into_iter().filter(|c| only.is_empty() || only.iter().any(|o| c.name.contains(o.as_str()))) {
        for _ in 0..rep {
            let r = run(&pkg, &c, low, secs);
            println!("{:34} {:7.1} {:7.1} {:9.1} {:8.1} {:6}", r.case, r.block, r.emu, r.emu_ms, r.ext_ms, r.under);
            tsv += &format!("{}\t{:.2}\t{:.2}\t{:.1}\t{:.1}\t{}\n", r.case, r.block, r.emu, r.emu_ms, r.ext_ms, r.under);
        }
    }
    if let Some(p) = out { std::fs::write(p, tsv).unwrap(); }
    if !no_fx_table { effect_delays(); }
}
