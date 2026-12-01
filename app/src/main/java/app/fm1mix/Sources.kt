package app.fm1mix

/**
 * The sources of sound (lot 6, step 0): one list for everything that plays, and the set-up that keeps it. Today the
 * list has its three fixed entries: the emulated FM-1, the plugged FM-1, the loops; multi-sources (up to four FM-1)
 * will be the same list, longer. Whatever asks "which source?" reads it.
 *
 * The set-up is the sources (their names, how to find a plugged device again: its USB identity, its serial number
 * when it has one) and the roles (who keeps time, where the mix goes, which FM-1 lends its panel). Each source's
 * volume, EQ and balance stay with the mixer's settings (the app's and the projects' own), not here. The set-up is
 * kept in the app, in each project, and can be saved, loaded and forgotten (Documents/FM1 Mix/Set-ups).
 * No Android in here.
 */
object Sources {
    const val EMU = "emu"
    const val LOOPS = "loops"
    /** the plugged FM-1s: "fm1-a" today, "fm1-b".."fm1-d" with multi-sources */
    const val FM1_A = "fm1-a"

    const val KIND_EMU = 0
    const val KIND_USB = 1
    const val KIND_LOOPS = 2

    /** a USB device as it can be found again: what Android tells about it (the serial needs the device's permission) */
    class Ident(val vid: Int, val pid: Int, val product: String, val manufacturer: String = "", val serial: String = "", val port: String = "") {
        fun shown(): String = (product.ifEmpty { "?" }) + " · %04x:%04x".format(vid, pid) + (if (serial.isNotEmpty()) " · n° $serial" else "")
    }

    class Source(val id: String, val kind: Int, var name: String, var ident: Ident? = null)

    class Setup(
        val sources: MutableList<Source> = mutableListOf(),
        /** who keeps time: "auto", "fm1-a" (or another plugged one), "app", "emu-fw" (the emulated firmware's) */
        var clock: String = "auto",
        /** where the mix goes: "phone", or a plugged FM-1's id */
        var out: String = FM1_A,
        /** which plugged FM-1 lends its panel ("" none) */
        var panel: String = FM1_A,
    ) {
        fun byId(id: String) = sources.firstOrNull { it.id == id }
    }

    /** the set-up with nothing known yet: the three fixed sources */
    fun simple(emuName: String = "Émulé") = Setup(mutableListOf(
        Source(EMU, KIND_EMU, emuName), Source(FM1_A, KIND_USB, "FM-1"), Source(LOOPS, KIND_LOOPS, "Boucles")))

    /**
     * How well a device seen now fits one kept: 0 not at all; 3 the same serial number; 2 the same identity and
     * product name; 1 the same identity only (the FM-1s all share 1209:0001, so that alone says little).
     */
    fun fit(kept: Ident, seen: Ident): Int = when {
        kept.vid != seen.vid || kept.pid != seen.pid -> 0
        kept.serial.isNotEmpty() && seen.serial.isNotEmpty() -> if (kept.serial == seen.serial) 3 else 0
        kept.product.isNotEmpty() && kept.product.equals(seen.product, true) -> 2
        else -> 1
    }

    // ------------------------------------------------------------------ several plugged FM-1s (beta, step 1b)

    const val MAX_FM1 = 4
    private val FM1_IDS = listOf("fm1-a", "fm1-b", "fm1-c", "fm1-d")

    fun usbSources(s: Setup) = s.sources.filter { it.kind == KIND_USB }

    /** the same physical device: the same serial number, else the same USB path (the FM-1s have no serial, it seems) */
    fun sameDevice(a: Ident, b: Ident): Boolean = when {
        a.vid != b.vid || a.pid != b.pid -> false
        a.serial.isNotEmpty() && b.serial.isNotEmpty() -> a.serial == b.serial
        else -> a.port.isNotEmpty() && a.port == b.port
    }

    /** the source that [d] is, or null */
    fun known(s: Setup, d: Ident): Source? = usbSources(s).firstOrNull { it.ident?.let { k -> sameDevice(k, d) } == true }

    /** the id a new FM-1 would get ("fm1-b".."fm1-d"), or null when the four are there */
    fun nextFm1Id(s: Setup): String? = FM1_IDS.firstOrNull { s.byId(it) == null }

    /** a new FM-1 after the others (before the loops); null when there are already four */
    fun addFm1(s: Setup, name: String, ident: Ident): Source? {
        val id = nextFm1Id(s) ?: return null
        val src = Source(id, KIND_USB, name.ifBlank { "FM-1 " + id.last().uppercaseChar() }, ident)
        val at = s.sources.indexOfLast { it.kind == KIND_USB } + 1
        s.sources.add(at.coerceIn(0, s.sources.size), src)
        return src
    }

    /** forgets a plugged FM-1 other than the first; the roles that pointed to it go back to the first */
    fun removeFm1(s: Setup, id: String) {
        if (id == FM1_A) return
        val src = s.byId(id)?.takeIf { it.kind == KIND_USB } ?: return
        s.sources.remove(src)
        if (s.clock == id) s.clock = "auto"
        if (s.out == id) s.out = FM1_A
        if (s.panel == id) s.panel = FM1_A
    }

    // ------------------------------------------------------------------ as text (the app's file, the projects)

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unesc(s: String): String {
        val b = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) { b.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; else -> s[i + 1] }); i += 2 } else { b.append(c); i++ }
        }
        return b.toString()
    }

    fun encode(s: Setup): String = buildString {
        append("fm1mix-setup 1\n")
        append("clock\t").append(esc(s.clock)).append('\n')
        append("out\t").append(esc(s.out)).append('\n')
        append("panel\t").append(esc(s.panel)).append('\n')
        for (src in s.sources) {
            append("source\t").append(esc(src.id)).append('\t').append(src.kind).append('\t').append(esc(src.name))
            src.ident?.let { d ->
                append('\t').append(d.vid).append('\t').append(d.pid).append('\t').append(esc(d.product)).append('\t')
                    .append(esc(d.manufacturer)).append('\t').append(esc(d.serial)).append('\t').append(esc(d.port))
            }
            append('\n')
        }
    }

    /** a set-up read back, or null when the text is not one; sources missing from it are put back (the fixed three) */
    fun decode(text: String?): Setup? {
        if (text.isNullOrBlank()) return null
        val lines = text.replace("\r", "").split('\n')
        if (!lines[0].startsWith("fm1mix-setup")) return null
        val s = Setup()
        for (l in lines.drop(1)) {
            val p = l.split('\t').map { unesc(it) }
            when (p[0]) {
                "clock" -> s.clock = p.getOrNull(1) ?: "auto"
                "out" -> s.out = p.getOrNull(1) ?: FM1_A
                "panel" -> s.panel = p.getOrNull(1) ?: ""
                "source" -> {
                    val id = p.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: continue
                    if (s.byId(id) != null) continue
                    val kind = p.getOrNull(2)?.toIntOrNull() ?: continue
                    val ident = if (p.size >= 6) Ident(p[4].toIntOrNull() ?: 0, p[5].toIntOrNull() ?: 0, p.getOrElse(6) { "" },
                        p.getOrElse(7) { "" }, p.getOrElse(8) { "" }, p.getOrElse(9) { "" }) else null
                    s.sources.add(Source(id, kind, p.getOrElse(3) { id }, ident))
                }
            }
        }
        for (f in simple().sources) if (s.byId(f.id) == null) s.sources.add(f)
        return s
    }
}
