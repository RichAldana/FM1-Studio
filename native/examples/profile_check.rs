//! Reads fm1-map profiles the way the engine does: `cargo run --release --example profile_check -- file.json ...`
fn main() {
    let mut bad = 0;
    for p in std::env::args().skip(1) {
        let txt = std::fs::read_to_string(&p).expect("a readable file");
        match fm1_map::Profile::from_json(&txt) {
            Ok(pr) => println!("ok: {p}: \"{}\", device {:?}, {} bindings", pr.name, pr.device, pr.bindings.len()),
            Err(e) => { bad += 1; println!("FAIL: {p}: {e}") }
        }
    }
    if bad > 0 { std::process::exit(1) }
}
