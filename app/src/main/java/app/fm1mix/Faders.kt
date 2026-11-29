package app.fm1mix

/**
 * The faders panel (bottom of the screen): [N] faders, each sending one CC to the emulated firmware's MIDI IN. A fader
 * is given its CC and channel by holding the finger still on it for 1.5 s (or by moving a fader of a plugged
 * controller), and a double tap puts it back to its origin. A plugged controller's fader with the same CC and channel
 * moves it too. No Android in here.
 */
object Faders {
    const val N = 8
    /** how long a finger held still on a fader asks to give it a CC (ms) */
    const val HOLD_MS = 1500L

    /** the longest name a fader's label can take (eight faders across a phone: six capitals fit, bold, without shrinking) */
    const val LABEL_MAX = 6

    /** a label as the panel keeps it: capitals, digits, a space and - . / + only, at most [LABEL_MAX] */
    fun cleanLabel(s: String?): String =
        (s ?: "").uppercase().filter { it in 'A'..'Z' || it in '0'..'9' || it == ' ' || it == '-' || it == '.' || it == '/' || it == '+' }
            .trim().take(LABEL_MAX).trim()

    class Fader(var cc: Int = -1, var ch: Int = 1, var origin: Int = 0, var value: Int = 0, var label: String = "") {
        val assigned get() = cc in 0..127
        fun copy() = Fader(cc, ch, origin, value, label)
        /** what is written over the fader: its own name, or "CC 74" */
        fun title(): String = if (label.isNotEmpty()) label else if (assigned) "CC $cc" else "—"
    }

    val list = Array(N) { Fader() }

    /** the message that sets fader [i] to [v] (0..127), or null when it has no CC */
    fun message(f: Fader, v: Int): ByteArray? =
        if (!f.assigned) null else byteArrayOf((0xB0 or ((f.ch - 1) and 0x0F)).toByte(), f.cc.toByte(), v.coerceIn(0, 127).toByte())

    /** the fader a controller's CC [cc] on channel [ch] (1-16) belongs to, or -1 */
    fun forCc(ch: Int, cc: Int): Int = list.indexOfFirst { it.assigned && it.cc == cc && it.ch == ch }

    /**
     * The messages of [b] (first [n] bytes) that move a fader of the panel are taken out, in place: [onFader] gets each
     * (fader, value) and the rest stays, in order. Returns the new length. Only whole 3-byte controller changes with
     * their own status byte are looked at; anything else is left as it is.
     */
    fun takeOut(b: ByteArray, n: Int, onFader: (Int, Int) -> Unit): Int {
        var r = 0; var w = 0
        while (r < n) {
            val st = b[r].toInt() and 0xFF
            if (st and 0xF0 == 0xB0 && r + 2 < n && b[r + 1].toInt() in 0..127 && b[r + 2].toInt() in 0..127) {
                val i = forCc((st and 0x0F) + 1, b[r + 1].toInt())
                if (i >= 0) { onFader(i, b[r + 2].toInt()); r += 3; continue }
                b[w++] = b[r++]; b[w++] = b[r++]; b[w++] = b[r++]
            } else b[w++] = b[r++]
        }
        return w
    }

    /** a profile as a text file: a first line, the name, then the panel's line (see [encode]) */
    fun profileText(name: String, line: String = encode()) = "fm1mix-faders 1\n${name.replace('\n', ' ')}\n$line\n"

    /** a profile read back: (name, line), or null when the file is not one */
    fun parseProfile(text: String): Pair<String, String>? {
        val l = text.replace("\r", "").split("\n")
        if (l.size < 3 || !l[0].startsWith("fm1mix-faders")) return null
        val name = l[1].trim()
        if (name.isEmpty() || l[2].split("|").size != N) return null
        return Pair(name, l[2].trim())
    }

    /** a panel line without its names: "cc:ch:origin:value|…" (to tell a profile as shipped from one the user changed) */
    fun stripLabels(line: String): String = line.split("|").joinToString("|") { it.split(":").take(4).joinToString(":") }

    /** the names of a panel line */
    fun hasLabels(line: String): Boolean = line.split("|").any { it.split(":").size > 4 }

    /** a file name from a profile's name: letters and digits, the rest dashes */
    fun fileName(name: String) = name.trim().map { if (it.isLetterOrDigit()) it else '-' }.joinToString("").trim('-').ifEmpty { "faders" } + ".txt"

    /** the panel as one line: "cc:ch:origin:value[:NAME]|…" (what the app and the projects keep; the name only when there is one) */
    fun encode(): String = list.joinToString("|") { "${it.cc}:${it.ch}:${it.origin}:${it.value}" + (if (it.label.isNotEmpty()) ":${it.label}" else "") }

    fun decode(s: String?) {
        for (f in list) { f.cc = -1; f.ch = 1; f.origin = 0; f.value = 0; f.label = "" }
        if (s.isNullOrBlank()) return
        for ((i, part) in s.split("|").withIndex()) {
            if (i >= N) break
            val parts = part.split(":")
            val p = parts.take(4).map { it.trim().toIntOrNull() }
            val f = list[i]
            f.cc = (p.getOrNull(0) ?: -1).let { if (it in 0..127) it else -1 }
            f.ch = (p.getOrNull(1) ?: 1).coerceIn(1, 16)
            f.origin = (p.getOrNull(2) ?: 0).coerceIn(0, 127)
            f.value = (p.getOrNull(3) ?: 0).coerceIn(0, 127)
            f.label = cleanLabel(parts.getOrNull(4))
        }
    }
}
