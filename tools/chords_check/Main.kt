import app.fm1mix.*

fun check(c: Boolean, m: String) { if (!c) { println("FAIL: $m"); kotlin.system.exitProcess(1) } }
fun main() {
    val st = ChordState()
    fun nm(d: Int, dir: Int) = Chords.build(st, d, dir).name
    // the seven buttons in C major
    check((0..6).map { nm(it, -1) } == listOf("C", "Dm", "Em", "F", "G", "Am", "Bdim"), "diatonic C")
    // the manual's example on C major: up Cm, up-right C7, right Cmaj7, down Csus4, left Cdim
    check(nm(0, Chords.N) == "Cm" && nm(0, Chords.NE) == "C7" && nm(0, Chords.E) == "Cmaj7" && nm(0, Chords.S) == "Csus4" && nm(0, Chords.W) == "Cdim", "C examples")
    check(Chords.build(st, 0, Chords.NW).notes.toList() == listOf(48, 52, 56), "aug notes")
    // borrow set (3): button 5 NW -> Db7, button 2 N -> D7, button 1 NE -> Bb7, button 7 W -> Bb, button 4 E -> F#dim7, button 4 SW -> Fm7
    st.joySet = 3
    check(nm(4, Chords.NW) == "Db7", "tritone ${nm(4, Chords.NW)}")
    check(nm(1, Chords.N) == "D7", "secondary")
    check(nm(0, Chords.NE) == "Bb7", "backdoor")
    check(nm(6, Chords.W) == "Bb", "flat side 7")
    check(nm(3, Chords.E) == "F#dim7" || nm(3, Chords.E) == "Fdim7".replace("F", "F#"), "passing dim ${nm(3, Chords.E)}")
    check(nm(3, Chords.SW) == "Fm7", "borrowed 7th")
    check(nm(3, Chords.S) == "Fm", "parallel")
    // key and octave
    st.joySet = 0; st.key = 7                                   // G major
    check((0..6).map { nm(it, -1) } == listOf("G", "Am", "Bm", "C", "D", "Em", "Bdim".replace("B", "F#")), "G major ${(0..6).map { nm(it, -1) }}")
    st.key = 0; st.oct = 1
    check(Chords.build(st, 0, -1).notes.toList() == listOf(60, 64, 67), "octave up")
    // minor scale: i iv v
    st.oct = 0; st.scale = 1; st.key = 9                        // A minor
    check((0..6).map { nm(it, -1) } == listOf("Am", "Bdim", "C", "Dm", "Em", "F", "G"), "A minor ${(0..6).map { nm(it, -1) }}")
    check(Chords.roman(1, 0) == "i" && Chords.roman(1, 1) == "ii°" && Chords.roman(1, 2) == "III", "roman minor")
    // harmonic minor in A: Am Bdim Caug Dm E F G#dim ; phrygian dominant in C ; the chord sets
    st.scale = 7; st.key = 9
    check((0..6).map { nm(it, -1) } == listOf("Am", "Bdim", "Caug", "Dm", "E", "F", "Abdim"), "harmonic ${(0..6).map { nm(it, -1) }}")
    check(nm(2, Chords.N) == "Cm" && nm(2, Chords.NE) == "C7", "aug changed like a major")
    st.scale = 9; st.key = 0
    check((0..6).map { nm(it, -1) } == listOf("C", "Db", "Edim", "Fm", "Gdim", "Abaug", "Bbm"), "phrygian dominant ${(0..6).map { nm(it, -1) }}")
    st.scale = 10; st.key = 9
    check((0..6).map { nm(it, -1) } == listOf("Am", "Bdim", "C", "Dm", "E", "F", "G"), "minor with major V ${(0..6).map { nm(it, -1) }}")
    st.scale = 11; st.key = 0
    check((0..6).map { nm(it, -1) } == listOf("C", "Dm", "Eb", "F", "G", "Ab", "Bb"), "borrowed ${(0..6).map { nm(it, -1) }}")
    st.scale = 12
    check((0..6).map { nm(it, -1) } == listOf("C", "Eb", "Ab", "E", "A", "Fm", "Bb"), "mediants ${(0..6).map { nm(it, -1) }}")
    check(Chords.roman(8, 2) == "III+" && Chords.roman(12, 1) == "bIII", "roman")
    st.scale = 0
    // lead mode: one note
    st.scale = 0; st.key = 0; st.mode = 2
    check(Chords.build(st, 0, -1).notes.toList() == listOf(48) && Chords.build(st, 0, Chords.N).notes.toList() == listOf(60) && Chords.build(st, 0, Chords.E).notes.toList() == listOf(49), "lead")
    // directions
    check(Chords.direction(10f, 0f, 3f) == Chords.E && Chords.direction(0f, -10f, 3f) == Chords.N && Chords.direction(-7f, -7f, 3f) == Chords.NW
        && Chords.direction(0f, 10f, 3f) == Chords.S && Chords.direction(7f, 7f, 3f) == Chords.SE && Chords.direction(1f, 1f, 3f) == -1, "direction")
    // every set, every direction, every quality gives notes in range
    st.mode = 0
    for (s in 0..3) { st.joySet = s; for (d in 0..6) for (dir in 0..7) { val b = Chords.build(st, d, dir); check(b.notes.isNotEmpty() && b.notes.all { it in 0..127 }, "range $s $d $dir") } }
    // progression guide
    st.prog = Chords.PROGS.indexOfFirst { it.en.startsWith("Pop") }; st.step = 0; st.scale = 0
    check(Chords.expected(st) == 0 && Chords.stepsOf(st, 4) == listOf(2), "guide")
    check(Chords.PROGS.all { p -> p.degrees.all { it in 1..7 } && (p.dirs.isEmpty() || p.dirs.size == p.degrees.size) }, "progs")
    println("OK")
    // 0.82, as on the reference: ↗ is the dominant 7th, on a minor chord too (bluesy); a diminished one stays half-diminished
    st.scale = 0; st.key = 0; st.joySet = 0; st.mode = 0
    check(Chords.build(st, 1, Chords.NE).name == "D7" && Chords.build(st, 6, Chords.NE).name == "Bm7b5", "↗ dominant 7th on ii, half-dim on vii")
    check(Chords.DIR_NAMES[0].map { it.first } == listOf("Rêveur", "Maj/Min", "Bluesy", "Sombre", "Jazzy", "Doux", "Ouvrir", "Luxuriant"), "the reference's names")
    println("OK 0.82")
}
