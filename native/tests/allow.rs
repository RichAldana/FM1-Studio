//! Réglages › Mon interface: a function turned off is not made by the engine (no sound, no work); turned on again it
//! plays as before. Its own file: the loop player and the effects are global, so no other test shares this process.
use fm1mix::{fx, loops};

fn loud(n: usize) -> Vec<f32> { (0..n * 2).map(|k| ((k / 2) as f32 * 0.05).sin() * 0.5).collect() }

fn peak_of_a_block() -> f32 {
    let mut out = vec![0f32; 512];
    let ext = vec![0f32; 512];
    loops::process(&mut out, &ext, 0.0);
    out.iter().fold(0f32, |m, v| m.max(v.abs()))
}

#[test]
fn the_loop_player_turned_off_is_silent_and_back_on_it_plays() {
    loops::load(0, &loud(44100), 2, 44100).unwrap();
    loops::set(0, loops::Settings { trig: loops::TRIG_TOUCH, ..Default::default() });
    loops::tap(0);
    assert!(peak_of_a_block() > 100.0, "it plays at first");
    loops::set_allowed(false);
    assert!(!loops::ALLOWED.load(std::sync::atomic::Ordering::Relaxed));
    assert_eq!(peak_of_a_block(), 0.0, "turned off: nothing is mixed");
    loops::tap(0);                                  // (a tap does nothing while off)
    assert_eq!(peak_of_a_block(), 0.0);
    loops::set_allowed(true);
    loops::tap(0);
    assert!(peak_of_a_block() > 100.0, "turned on again: it plays");
}

#[test]
fn the_effects_turned_off_are_not_chosen_and_the_ones_playing_go() {
    let json = std::fs::read_to_string(concat!(env!("CARGO_MANIFEST_DIR"), "/../app/src/main/assets/fx_profiles.json")).unwrap();
    *fx::ENGINE.lock().unwrap() = Some(fx::FxBank::load(&json).unwrap());
    let sel = |t: usize| fx::selected(t);
    fx::choose(1, 0);
    assert_eq!(sel(1), 0, "chosen while allowed");
    fx::set_allowed(false);
    assert_eq!(sel(1), -1, "turned off: the track's effect goes at once");
    fx::choose(1, 0);
    assert_eq!(sel(1), -1, "and none can be chosen");
    fx::set_allowed(true);
    fx::choose(1, 0);
    assert_eq!(sel(1), 0, "turned on again: it can");
    fx::choose(1, -1);
}
