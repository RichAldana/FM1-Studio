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
}

object Chords {
    class Scale(val fr: String, val en: String, val steps: IntArray)
    class Prog(val fr: String, val en: String, val degrees: IntArray, val scale: Int)
    class Built(val notes: IntArray, val name: String)

    // only the seven modes of the major scale: every triad is major, minor or diminished
    val SCALES = listOf(
        Scale("Majeure", "Major", intArrayOf(0, 2, 4, 5, 7, 9, 11)),
        Scale("Mineure naturelle", "Natural minor", intArrayOf(0, 2, 3, 5, 7, 8, 10)),
        Scale("Dorien", "Dorian", intArrayOf(0, 2, 3, 5, 7, 9, 10)),
        Scale("Phrygien", "Phrygian", intArrayOf(0, 1, 3, 5, 7, 8, 10)),
        Scale("Lydien", "Lydian", intArrayOf(0, 2, 4, 6, 7, 9, 11)),
        Scale("Mixolydien", "Mixolydian", intArrayOf(0, 2, 4, 5, 7, 9, 10)),
        Scale("Locrien", "Locrian", intArrayOf(0, 1, 3, 5, 6, 8, 10)),
    )

    /** the progressions shown as a guide on the seven buttons (degrees 1..7 of the scale) */
    val PROGS = listOf(
        Prog("Pop  I V vi IV", "Pop  I V vi IV", intArrayOf(1, 5, 6, 4), 0),
        Prog("Axis  vi IV I V", "Axis  vi IV I V", intArrayOf(6, 4, 1, 5), 0),
        Prog("Années 50  I vi IV V", "50s  I vi IV V", intArrayOf(1, 6, 4, 5), 0),
        Prog("Folk  I IV V I", "Folk  I IV V I", intArrayOf(1, 4, 5, 1), 0),
        Prog("Jazz  ii V I", "Jazz  ii V I", intArrayOf(2, 5, 1), 0),
        Prog("Retournement  I vi ii V", "Turnaround  I vi ii V", intArrayOf(1, 6, 2, 5), 0),
        Prog("Canon  I V vi iii IV I IV V", "Canon  I V vi iii IV I IV V", intArrayOf(1, 5, 6, 3, 4, 1, 4, 5), 0),
        Prog("Royal road  IV V iii vi", "Royal road  IV V iii vi", intArrayOf(4, 5, 3, 6), 0),
        Prog("Andalouse  i VII VI V", "Andalusian  i VII VI V", intArrayOf(1, 7, 6, 5), 1),
        Prog("Éolienne  i VI III VII", "Aeolian  i VI III VII", intArrayOf(1, 6, 3, 7), 1),
        Prog("Épique  i VI VII i", "Epic  i VI VII i", intArrayOf(1, 6, 7, 1), 1),
        Prog("Mineur  i iv v i", "Minor  i iv v i", intArrayOf(1, 4, 5, 1), 1),
        Prog("Dorien  i IV", "Dorian  i IV", intArrayOf(1, 4), 2),
    )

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
        val s = SCALES[scale].steps
        val third = (s[(degree + 2) % 7] - s[degree] + 12) % 12
        val fifth = (s[(degree + 4) % 7] - s[degree] + 12) % 12
        val r = arrayOf("I", "II", "III", "IV", "V", "VI", "VII")[degree]
        return when {
            third == 3 && fifth == 6 -> r.lowercase() + "°"
            third == 3 -> r.lowercase()
            else -> r
        }
    }

    /** the triad's quality at a degree: 0 major, 1 minor, 2 diminished */
    fun quality(scale: Int, degree: Int): Int {
        val s = SCALES[scale].steps
        val third = (s[(degree + 2) % 7] - s[degree] + 12) % 12
        val fifth = (s[(degree + 4) % 7] - s[degree] + 12) % 12
        return if (third == 3 && fifth == 6) 2 else if (third == 3) 1 else 0
    }

    private class Mod(val shift: Int, val suffix: String, val iv: IntArray)
    private fun m(shift: Int, suffix: String, vararg iv: Int) = Mod(shift, suffix, iv)

    private val BASE = arrayOf(intArrayOf(0, 4, 7), intArrayOf(0, 3, 7), intArrayOf(0, 3, 6))
    private val BASE_SUFFIX = arrayOf("", "m", "dim")

    /** what direction [dir] of set [set] does to a chord of quality [q] (0 major, 1 minor, 2 diminished) */
    private fun modifier(set: Int, dir: Int, q: Int): Mod {
        val b = BASE[q]; val bs = BASE_SUFFIX[q]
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
