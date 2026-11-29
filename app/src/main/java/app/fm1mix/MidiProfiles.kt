package app.fm1mix

/**
 * Controller profiles (fm1-map's JSON, assets/profiles and the app's own "profiles" folder): finding the one made for
 * a keyboard that was just plugged in, and writing one the user taught (MIDI learn). No Android in here.
 *
 * A profile says which device it is for in its "device" field (part of the MIDI device's name, case and spaces do not
 * matter) and, beside it, "match": other spellings of that name.
 */
object MidiProfiles {
    /** the panel's buttons, then its knobs, as a profile names them */
    val BUTTONS = listOf("FX", "SCL", "ENV", "LFO", "EDIT", "GLO", "HOME", "SAVE", "ARP", "SEQ", "PLAY", "REC", "OCT-", "OCT+")
    val KNOBS = listOf("KNOB1", "KNOB2", "KNOB3", "KNOB4", "SELECT", "PRESETS", "ALGORITHM", "MASTER")

    /** how a knob's CC is read: absolute, or endless in one of the three ways controllers send them */
    val KNOB_MODES = listOf("absolute", "relative", "relative-64", "relative-signed")

    /** a profile as far as finding it goes */
    class Known(val file: String, val device: String, val match: List<String> = emptyList())

    /** a device's name for comparing: letters and digits, lower case ("MPK mini 3" = "mpkmini3") */
    fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    /**
     * The profile for a device that goes by [names] (its name, its product, its manufacturer), or null. The longest
     * matching name wins, so "MPK mini 3" beats "MPK". A name under 3 letters is not taken.
     */
    fun find(known: List<Known>, names: List<String>): Known? {
        val ns = names.map { norm(it) }.filter { it.isNotEmpty() }
        var best: Known? = null
        var bestLen = 0
        for (k in known) {
            for (d in listOf(k.device) + k.match) {
                val nd = norm(d)
                if (nd.length < 3 || nd.length <= bestLen) continue
                if (ns.any { it.contains(nd) }) { best = k; bestLen = nd.length }
            }
        }
        return best
    }

    /** one thing taught: [to] (a button, a knob, "keys"), from channel [ch] (1-16), a note or a CC [num] */
    class Bind(val to: String, val ch: Int, val note: Boolean, val num: Int)

    private fun esc(s: String) = buildString {
        for (c in s) when {
            c == '"' -> append("\\\""); c == '\\' -> append("\\\\"); c == '\n' -> append("\\n"); c < ' ' -> append(' ')
            else -> append(c)
        }
    }

    /**
     * The profile taught, as fm1-map reads it. Keys: every note plays the panel's keys. [knobMode] is one of
     * [KNOB_MODES], for the knobs only. What is not taught goes to the firmware's MIDI IN.
     */
    fun json(name: String, device: String, binds: List<Bind>, knobMode: String = "absolute"): String {
        val sb = StringBuilder()
        sb.append("{\n  \"name\": \"").append(esc(name)).append("\",\n")
        if (device.isNotBlank()) sb.append("  \"device\": \"").append(esc(device)).append("\",\n")
        sb.append("  \"pass_unmapped\": true,\n  \"keys_mode\": \"panel\",\n  \"bindings\": [\n")
        val items = ArrayList<String>()
        for (b in binds) {
            val src = (if (b.ch in 1..16) "\"ch\": ${b.ch}, " else "") + (if (b.note) "\"note\": ${b.num}" else "\"cc\": ${b.num}")
            val mode = if (!b.note && b.to in KNOBS && knobMode != "absolute") ", \"mode\": \"$knobMode\"" else ""
            val toggle = ""
            items.add("    { \"src\": { $src }, \"to\": \"${esc(b.to)}\"$mode$toggle, \"label\": \"${esc(b.to)}\" }")
        }
        items.add("    { \"src\": { \"notes\": [0, 127] }, \"to\": \"keys\" }")
        sb.append(items.joinToString(",\n")).append("\n  ]\n}\n")
        return sb.toString()
    }

    /** the file a taught profile is kept in: letters and digits only */
    fun fileFor(device: String) = "appris-" + (norm(device).ifEmpty { "clavier" }) + ".json"

    /** a message heard, for teaching: what it is and where. null for anything else (clock, bend, a note off) */
    class Heard(val ch: Int, val note: Boolean, val num: Int)

    /** the first note-on or CC in [b] (running status is not taken: controllers send full messages) */
    fun hear(b: ByteArray, n: Int): Heard? {
        var i = 0
        while (i + 2 < n) {
            val st = b[i].toInt() and 0xFF
            val hi = st and 0xF0
            if (hi == 0x90 || hi == 0xB0) {
                val a = b[i + 1].toInt(); val v = b[i + 2].toInt()
                if (a in 0..127 && v in 0..127) {
                    if (hi == 0xB0) return Heard((st and 0x0F) + 1, false, a)
                    if (v > 0) return Heard((st and 0x0F) + 1, true, a)
                }
                i += 3
            } else i++
        }
        return null
    }
}
