package app.fm1mix

fun checkLoopTempo() {
    check(LoopTempo.bpmOf(8f, 4) == 120f && LoopTempo.bpmOf(0f, 4) == 0f, "4 bars in 8 s: 120 BPM")
    check(LoopTempo.autoBars(8f) == 4 && LoopTempo.autoBars(2f) == 1 && LoopTempo.autoBars(16f) == 8, "the bars guessed: nearest 120 BPM")
    check(LoopTempo.autoBars(30f) == 16, "a long loop: 16 bars (128 BPM)")
    check(LoopTempo.origin(8f, 2, 0f) == 60f && LoopTempo.origin(8f, 0, 0f) == 120f && LoopTempo.origin(8f, 4, 97f) == 97f, "the bars set, guessed, or the tempo typed")
    check(LoopTempo.factor(120f, 96f) == 1.25 && LoopTempo.factor(120f, 160f) == 0.75, "slower: longer; faster: shorter")
    check(LoopTempo.factor(120f, 20f) == LoopTempo.MAX && LoopTempo.factor(120f, 999f) == LoopTempo.MIN && LoopTempo.factor(0f, 120f) == 1.0, "bounded, and as loaded without a tempo")
    check(LoopTempo.good(1.25) && !LoopTempo.good(1.8), "where it sounds best")
    check(LoopTempo.semis(-2, -25) == -2.25, "semitones and cents")
    check(LoopTempo.moved(0f, 120f) && !LoopTempo.moved(120f, 120.3f) && LoopTempo.moved(120f, 121f) && !LoopTempo.moved(120f, 0f), "made again when the tempo moves half a BPM")
    check(LoopTempo.tag(3, 0, false, 0f) == "+3" && LoopTempo.tag(-2, -25, true, 128.4f) == "−2,25 · ≈128" && LoopTempo.tag(0, 0, false, 120f) == "", "the row's tag")
}
