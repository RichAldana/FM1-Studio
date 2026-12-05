package app.fm1mix

/*
 * FM1 Mix, the chords panels' engine: which MIDI notes a chord button plays.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 *
 * The seven buttons are the seven degrees of a scale (docs/ACCORDS-PADS.md); a direction (the joystick's, or a slide of
 * the finger on the key) changes the chord, in four sets of eight. Pure Kotlin (no Android here): checked by a small
 * program, see tools/chords_check.
 */

/** what the chords panels remember */
class ChordState {
    var key = 0            // tonic, 0 = C .. 11 = B
    var scale = 0          // index in [Chords.SCALES]
    var oct = 0            // -2..2
    var mode = 0           // 0 full, 1 strum, 2 lead
    var prog = -1          // index in [Chords.PROGS], -1 = free
    var step = 0           // where the progression guide is
    var joySet = 0         // index in [Chords.SETS]
    var strumMs = 80       // 40, 80 or 200 ms between two notes of a strum
    var channel = 0        // MIDI channel 0..15 (the firmware's)
    var vel = 100
    var out = 0            // where the notes go: 0 the emulated firmware, 1 the plugged FM-1 (its sequencer sends them back), 2 both
    var hold = false       // the chord keeps sounding after the finger leaves, until the next one
}

object Chords {
    /**
     * A set of seven chords. [steps] are the roots' semitones above the key. Without [quals] it is a scale (the chords
     * are built by stacking thirds on its degrees); with them it is a chord set, each root with its quality
     * (0 major, 1 minor, 2 diminished, 3 augmented) and its name in [labels].
     */
    class Scale(val fr: String, val en: String, val short: String, val hintFr: String, val hintEn: String, val steps: IntArray,
                val quals: IntArray? = null, val labels: Array<String>? = null)
    /** [dirs]: the direction (default set) that gives each step its colour (7th, dominant 7th…), -1 for none; may be empty */
    class Prog(val fr: String, val en: String, val degrees: IntArray, val scale: Int, val dirs: IntArray = IntArray(0))
    class Built(val notes: IntArray, val name: String)

    // the seven modes of the major scale, then the minor scales with an augmented chord, then three chord sets
    val SCALES = listOf(
        Scale("Majeure", "Major", "maj", "la gamme de base : tout s'accorde", "the base scale: everything fits", intArrayOf(0, 2, 4, 5, 7, 9, 11)),
        Scale("Mineure naturelle", "Natural minor", "min", "sombre, pour la plupart des morceaux mineurs", "dark, for most minor tracks", intArrayOf(0, 2, 3, 5, 7, 8, 10)),
        Scale("Dorien", "Dorian", "dor", "mineur lumineux (funk, house, deep)", "bright minor (funk, house, deep)", intArrayOf(0, 2, 3, 5, 7, 9, 10)),
        Scale("Phrygien", "Phrygian", "phr", "mineur tendu, demi-ton au-dessus (techno sombre, métal)", "tense minor, a semitone above (dark techno, metal)", intArrayOf(0, 1, 3, 5, 7, 8, 10)),
        Scale("Lydien", "Lydian", "lyd", "majeur rêveur (ambient, cinéma)", "dreamy major (ambient, film)", intArrayOf(0, 2, 4, 6, 7, 9, 11)),
        Scale("Mixolydien", "Mixolydian", "mix", "majeur « rock/funk » à 7e mineure", "rock/funk major with a flat 7th", intArrayOf(0, 2, 4, 5, 7, 9, 10)),
        Scale("Locrien", "Locrian", "loc", "instable, accord de départ diminué", "unstable, the first chord is diminished", intArrayOf(0, 1, 3, 5, 6, 8, 10)),
        Scale("Mineure harmonique", "Harmonic minor", "har", "mineur avec V majeur (cadence forte) et un accord augmenté", "minor with a major V (strong cadence) and an augmented chord", intArrayOf(0, 2, 3, 5, 7, 8, 11)),
        Scale("Mineure mélodique", "Melodic minor", "mél", "mineur jazz : IV et V majeurs, deux accords augmentés/diminués", "jazz minor: major IV and V, augmented and diminished chords", intArrayOf(0, 2, 3, 5, 7, 9, 11)),
        Scale("Phrygien dominant", "Phrygian dominant", "p.d.", "couleur flamenco / orientale : I et bII majeurs", "flamenco / eastern colour: major I and bII", intArrayOf(0, 1, 4, 5, 7, 8, 10)),
        Scale("Mineur avec V majeur", "Minor with major V", "m+V", "mineur naturel, mais V majeur : la tension qui résout", "natural minor with a major V: the tension that resolves",
            intArrayOf(0, 2, 3, 5, 7, 8, 10), intArrayOf(1, 2, 0, 1, 0, 0, 0), arrayOf("i", "ii°", "bIII", "iv", "V", "bVI", "bVII")),
        Scale("Majeur emprunté (rock)", "Borrowed major (rock)", "rock", "I, IV, V plus les accords bIII, bVI, bVII empruntés au mineur", "I, IV, V plus bIII, bVI, bVII borrowed from the minor",
            intArrayOf(0, 2, 3, 5, 7, 8, 10), intArrayOf(0, 1, 0, 0, 0, 0, 0), arrayOf("I", "ii", "bIII", "IV", "V", "bVI", "bVII")),
        Scale("Médiantes (cinéma)", "Mediants (film)", "ciné", "accords majeurs à une tierce d'écart : grand écran, trance épique", "major chords a third apart: big screen, epic trance",
            intArrayOf(0, 3, 8, 4, 9, 5, 10), intArrayOf(0, 0, 0, 0, 0, 1, 0), arrayOf("I", "bIII", "bVI", "III", "VI", "iv", "bVII")),
    )

    /** the progressions shown as a guide on the seven buttons (degrees 1..7 of the scale). Common patterns of each style,
     *  not rules; the little arrow says which direction of the stick gives the colour (E = 7th, NE = dominant 7th). */
    val PROGS = listOf(
        Prog("Techno  i VII", "Techno  i VII", intArrayOf(1, 7), 1),
        Prog("Techno sombre  i II", "Dark techno  i II", intArrayOf(1, 2), 3),
        Prog("Minimal  i iv", "Minimal  i iv", intArrayOf(1, 4), 1),
        Prog("Acid  i", "Acid  i", intArrayOf(1), 1),
        Prog("House  i VI III VII", "House  i VI III VII", intArrayOf(1, 6, 3, 7), 1),
        Prog("Deep house  ii7 V7 Imaj7 vi7", "Deep house  ii7 V7 Imaj7 vi7", intArrayOf(2, 5, 1, 6), 0, intArrayOf(4, 2, 4, 4)),
        Prog("Deep house mineur  i7 iv7 VII III", "Minor deep house  i7 iv7 VII III", intArrayOf(1, 4, 7, 3), 1, intArrayOf(4, 4, -1, -1)),
        Prog("UK garage  ii7 V7 Imaj7 IVmaj7", "UK garage  ii7 V7 Imaj7 IVmaj7", intArrayOf(2, 5, 1, 4), 0, intArrayOf(4, 2, 4, 4)),
        Prog("Nu disco  IVmaj7 V7 iii7 vi7", "Nu disco  IVmaj7 V7 iii7 vi7", intArrayOf(4, 5, 3, 6), 0, intArrayOf(4, 2, 4, 4)),
        Prog("Drum'n'bass  i VI III VII", "Drum'n'bass  i VI III VII", intArrayOf(1, 6, 3, 7), 1),
        Prog("Liquid  IVmaj7 iii7 vi7 ii7", "Liquid  IVmaj7 iii7 vi7 ii7", intArrayOf(4, 3, 6, 2), 0, intArrayOf(4, 4, 4, 4)),
        Prog("Neurofunk  i II", "Neurofunk  i II", intArrayOf(1, 2), 3),
        Prog("Jungle  i VII VI VII", "Jungle  i VII VI VII", intArrayOf(1, 7, 6, 7), 1),
        Prog("Trance  i VI iv v", "Trance  i VI iv v", intArrayOf(1, 6, 4, 5), 1),
        Prog("Dubstep  i VI VII i", "Dubstep  i VI VII i", intArrayOf(1, 6, 7, 1), 1),
        Prog("Synthwave  vi IV I V", "Synthwave  vi IV I V", intArrayOf(6, 4, 1, 5), 0),
        Prog("Eurodance  i VII VI V", "Eurodance  i VII VI V", intArrayOf(1, 7, 6, 5), 1),
        Prog("Lo-fi  iii7 vi7 ii7 V7", "Lo-fi  iii7 vi7 ii7 V7", intArrayOf(3, 6, 2, 5), 0, intArrayOf(4, 4, 4, 2)),
        Prog("Downtempo  Imaj7 vi7 ii7 V7", "Downtempo  Imaj7 vi7 ii7 V7", intArrayOf(1, 6, 2, 5), 0, intArrayOf(4, 4, 4, 2)),
        Prog("Ambient  Imaj7 IVmaj7", "Ambient  Imaj7 IVmaj7", intArrayOf(1, 4), 0, intArrayOf(4, 4)),
        Prog("Ambient  Imaj7 iii7 vi7 IVmaj7", "Ambient  Imaj7 iii7 vi7 IVmaj7", intArrayOf(1, 3, 6, 4), 0, intArrayOf(4, 4, 4, 4)),
        Prog("Drone  I", "Drone  I", intArrayOf(1), 0),
        Prog("Drone mineur  i", "Minor drone  i", intArrayOf(1), 1),
        Prog("Pop  I V vi IV", "Pop  I V vi IV", intArrayOf(1, 5, 6, 4), 0),
        Prog("Jazz  ii V I", "Jazz  ii V I", intArrayOf(2, 5, 1), 0, intArrayOf(4, 2, 4)),
        Prog("Canon  I V vi iii IV I IV V", "Canon  I V vi iii IV I IV V", intArrayOf(1, 5, 6, 3, 4, 1, 4, 5), 0),
        Prog("Andalouse  i VII VI V", "Andalusian  i VII VI V", intArrayOf(1, 7, 6, 5), 1),
    )

    /** the stick direction the progression suggests at the current step, or -1 */
    fun hint(st: ChordState): Int {
        if (st.prog !in PROGS.indices || st.joySet != 0) return -1
        val p = PROGS[st.prog]
        return if (p.dirs.isEmpty()) -1 else p.dirs[st.step % p.degrees.size]
    }

    /** the joystick's four sets of eight directions */
    val SETS = listOf(tr2("Par défaut", "Default"), tr2("Étendu", "Extended"), tr2("Chromatique", "Chromatic"), tr2("Emprunt", "Borrow"))
    private fun tr2(fr: String, en: String) = arrayOf(fr, en)

    /** directions, in the order of the 3x3 grid read left to right, top to bottom, the centre left out */
    const val NW = 0; const val N = 1; const val NE = 2; const val W = 3; const val E = 4; const val SW = 5; const val S = 6; const val SE = 7

    /** the names of the eight directions in each set: [set][dir] -> (fr, en) */
    val DIR_NAMES = listOf(
        listOf("Rêveur" to "Dreamy", "Inverser" to "Maj/Min", "Bluesy" to "Bluesy", "Sombre" to "Dark", "Jazzy" to "Jazzy", "Doux" to "Sweet", "Ouvert" to "Open", "Riche" to "Lush"),
        listOf("Demi-dim." to "Half-dim.", "Inverser" to "Maj/Min", "9" to "Dom9", "Sus4+7" to "Sus4+7", "Add11" to "Add11", "Add9" to "Add9", "7#9" to "7#9", "Min11" to "Min11"),
        listOf("7b9" to "7b9", "m(maj7)" to "m(maj7)", "7 altéré" to "7 alt", "−1 demi-ton" to "−1 semitone", "+1 demi-ton" to "+1 semitone", "6/9" to "6/9", "Maj13" to "Maj13", "Demi-dim." to "Half-dim."),
        listOf("Triton" to "Tritone", "Dominante" to "Dominant", "Porte dérobée" to "Backdoor", "Bémol" to "Flat side", "Dim 7" to "Dim 7", "7e empruntée" to "Borrowed 7th", "Parallèle" to "Parallel", "Demi-dim." to "Half-dim."),
    )

    private val NAMES = arrayOf("C", "Db", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
    fun noteName(pc: Int) = NAMES[((pc % 12) + 12) % 12]

    /** Roman-numeral label of a degree (0..6) in a scale */
    fun roman(scale: Int, degree: Int): String {
        val sc = SCALES[scale]
        sc.labels?.let { return it[degree] }
        val r = arrayOf("I", "II", "III", "IV", "V", "VI", "VII")[degree]
        return when (quality(scale, degree)) { 2 -> r.lowercase() + "°"; 1 -> r.lowercase(); 3 -> "$r+"; else -> r }
    }

    /** the triad's quality at a degree: 0 major, 1 minor, 2 diminished, 3 augmented */
    fun quality(scale: Int, degree: Int): Int {
        val sc = SCALES[scale]
        sc.quals?.let { return it[degree] }
        val s = sc.steps
        val third = (s[(degree + 2) % 7] - s[degree] + 12) % 12
        val fifth = (s[(degree + 4) % 7] - s[degree] + 12) % 12
        return if (third == 3 && fifth == 6) 2 else if (third == 3) 1 else if (fifth == 8) 3 else 0
    }

    private class Mod(val shift: Int, val suffix: String, val iv: IntArray)
    private fun m(shift: Int, suffix: String, vararg iv: Int) = Mod(shift, suffix, iv)

    private val BASE = arrayOf(intArrayOf(0, 4, 7), intArrayOf(0, 3, 7), intArrayOf(0, 3, 6), intArrayOf(0, 4, 8))
    private val BASE_SUFFIX = arrayOf("", "m", "dim", "aug")

    /** what direction [dir] of set [set] does to a chord of quality [q] (0 major, 1 minor, 2 diminished) */
    private fun modifier(set: Int, dir: Int, q0: Int): Mod {
        val b = BASE[q0]; val bs = BASE_SUFFIX[q0]
        val q = if (q0 == 3) 0 else q0        // an augmented chord is changed like a major one
        return when (set) {
            0 -> when (dir) {
                NW -> when (q) { 0 -> m(0, "aug", 0, 4, 8); 1 -> m(0, "m(#5)", 0, 3, 8); else -> m(0, "m", 0, 3, 7) }
                N -> if (q == 0) m(0, "m", 0, 3, 7) else m(0, "", 0, 4, 7)
                NE -> when (q) { 0 -> m(0, "7", 0, 4, 7, 10); 1 -> m(0, "m7", 0, 3, 7, 10); else -> m(0, "m7b5", 0, 3, 6, 10) }
                W -> if (q == 2) m(0, "m", 0, 3, 7) else m(0, "dim", 0, 3, 6)
                E -> when (q) { 0 -> m(0, "maj7", 0, 4, 7, 11); 1 -> m(0, "m7", 0, 3, 7, 10); else -> m(0, "m7b5", 0, 3, 6, 10) }
                SW -> when (q) { 0 -> m(0, "6", 0, 4, 7, 9); 1 -> m(0, "sus2", 0, 2, 7); else -> m(0, "sus2(b5)", 0, 2, 6) }
                S -> m(0, "sus4", 0, 5, 7)
                else -> when (q) { 0 -> m(0, "maj9", 0, 4, 7, 11, 14); 1 -> m(0, "m9", 0, 3, 7, 10, 14); else -> m(0, "m7b5", 0, 3, 6, 10) }
            }
            1 -> when (dir) {
                NW -> m(0, "m7b5", 0, 3, 6, 10)
                N -> if (q == 0) m(0, "m", 0, 3, 7) else m(0, "", 0, 4, 7)
                NE -> m(0, "9", 0, 4, 7, 10, 14)
                W -> m(0, "7sus4", 0, 5, 7, 10)
                E -> m(0, bs + "add11", *(b + 17))
                SW -> m(0, bs + "add9", *(b + 14))
                S -> m(0, "7#9", 0, 4, 7, 10, 15)
                else -> m(0, "m11", 0, 3, 7, 10, 14, 17)
            }
            2 -> when (dir) {
                NW -> m(0, "7b9", 0, 4, 7, 10, 13)
                N -> m(0, "m(maj7)", 0, 3, 7, 11)
                NE -> m(0, "7alt", 0, 4, 8, 10, 15)
                W -> m(-1, bs, *b)
                E -> m(1, bs, *b)
                SW -> m(0, "6/9", 0, 4, 7, 9, 14)
                S -> m(0, "maj13", 0, 4, 7, 11, 14, 21)
                else -> m(0, "m7b5", 0, 3, 6, 10)
            }
            else -> when (dir) {
                NW -> m(6, "7", 0, 4, 7, 10)
                N -> m(0, "7", 0, 4, 7, 10)
                NE -> m(-2, "7", 0, 4, 7, 10)
                W -> m(-1, "", 0, 4, 7)
                E -> m(1, "dim7", 0, 3, 6, 9)
                SW -> when (q) { 0 -> m(0, "m7", 0, 3, 7, 10); 1 -> m(0, "7", 0, 4, 7, 10); else -> m(0, "m7b5", 0, 3, 6, 10) }
                S -> if (q == 0) m(0, "m", 0, 3, 7) else if (q == 1) m(0, "", 0, 4, 7) else m(0, "m", 0, 3, 7)
                else -> m(0, "m7b5", 0, 3, 6, 10)
            }
        }
    }

    /** the lowest note a chord's root takes before the octave is added: C3 */
    const val BASE_NOTE = 48

    /**
     * The chord of button [degree] (0..6). [dir] is the direction held (0..7, see [NW]), or -1 for none.
     * In lead mode ([ChordState.mode] 2) one note comes out: the root, moved by the joystick (up/down: an octave,
     * left/right: a semitone).
     */
    fun build(st: ChordState, degree: Int, dir: Int): Built {
        val sc = SCALES[st.scale].steps
        val q = quality(st.scale, degree)
        val rootPc = st.key + sc[degree]
        if (st.mode == 2) {
            var n = BASE_NOTE + ((rootPc % 12) + 12) % 12 + 12 * st.oct
            when (dir) { N -> n += 12; S -> n -= 12; E -> n += 1; W -> n -= 1 }
            n = n.coerceIn(0, 127)
            return Built(intArrayOf(n), noteName(n))
        }
        val mod = if (dir in 0..7) modifier(st.joySet, dir, q) else Mod(0, BASE_SUFFIX[q], BASE[q])
        val rpc = (((rootPc + mod.shift) % 12) + 12) % 12
        val root = BASE_NOTE + rpc + 12 * st.oct
        val notes = mod.iv.map { root + it }.filter { it in 0..127 }.toIntArray()
        return Built(notes, noteName(rpc) + mod.suffix)
    }

    /** the guide: the degree (0..6) the progression expects next, or -1 when none is chosen */
    fun expected(st: ChordState): Int {
        if (st.prog !in PROGS.indices) return -1
        val d = PROGS[st.prog].degrees
        return d[st.step % d.size] - 1
    }

    /** the steps (1-based) of the progression that use [degree], for the little numbers on the buttons */
    fun stepsOf(st: ChordState, degree: Int): List<Int> {
        if (st.prog !in PROGS.indices) return emptyList()
        return PROGS[st.prog].degrees.withIndex().filter { it.value - 1 == degree }.map { it.index + 1 }
    }

    /** which of the eight directions a vector (dx right, dy down, in pixels) points to, or -1 inside the dead zone */
    fun direction(dx: Float, dy: Float, dead: Float): Int {
        if (dx * dx + dy * dy < dead * dead) return -1
        val a = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble()))   // 0 = right, 90 = down
        val sector = Math.floorMod(Math.round(a / 45.0).toInt(), 8)         // 0 E, 1 SE, 2 S, 3 SW, 4 W, 5 NW, 6 N, 7 NE
        return intArrayOf(E, SE, S, SW, W, NW, N, NE)[sector]
    }
}
