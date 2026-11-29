package app.fm1mix

/**
 * The feasibility test (lot 6, step 3): can this phone play the session, now or with one more emulator? From what
 * the app measures (Perf.kt: each emulator's thread, the audio thread, the underruns while measuring), the phone's
 * fast cores and its heat, a verdict in three degrees: green (fine), orange (at risk), red (very risky), with its
 * reasons. The user decides whether to load anyway, even in red. No Android in here.
 *
 * No threshold belongs to one phone: every figure is a share of what real time allows (a thread's share of one core
 * against its deadline, dropouts heard, Android's own thermal status and headroom), so the same limits judge any
 * phone. [Live] keeps judging while the app plays (a window every few seconds, with hysteresis so the verdict does
 * not flicker), and [recommendedMhz] says the clock a firmware can run at on the phone it is on.
 */
object Feasibility {
    const val GREEN = 0
    const val ORANGE = 1
    const val RED = 2
    const val UNKNOWN = -1

    /** a thread's share of one core: under this it is fine, over [THREAD_RED] the sound crackles soon */
    const val THREAD_ORANGE = 60f
    const val THREAD_RED = 85f
    /** Android's thermal status (PowerManager): from MODERATE (2) at risk, from SEVERE (3) very risky */
    const val HEAT_ORANGE = 2
    const val HEAT_RED = 3
    /** Android's thermal headroom forecast (1.0 = the point where it throttles) */
    const val HEADROOM_ORANGE = 0.9f
    const val HEADROOM_RED = 1.0f
    /** dropouts of the sound in the last minute: any is a warning, this many is very risky */
    const val DROPOUTS_RED = 5
    /** the clocks an emulated firmware can be set to, highest first (Réglages › Machine › Horloge) */
    val CLOCKS = intArrayOf(240, 200, 160, 120, 80)

    /**
     * What a session asks: [emus] each emulator's thread (percent of one core), [audio] the audio thread's, the
     * phone's [fastCores], the [underruns] heard while measuring, its [thermal] status (-1 not known).
     */
    class Input(val emus: List<Float>, val audio: Float, val fastCores: Int, val underruns: Int = 0, val thermal: Int = -1,
                /** Android's thermal headroom (1.0: throttling starts); under 0: not known */
                val headroom: Float = -1f)

    class Verdict(val level: Int, val reasons: List<String>)

    private fun pct(v: Float) = if (v < 10f) "%.1f %%".format(v) else "%.0f %%".format(v)

    fun judge(i: Input): Verdict {
        var level = GREEN
        val why = ArrayList<String>()
        fun up(l: Int, r: String) { if (l > level) level = l; why.add(r) }
        for ((k, e) in i.emus.withIndex()) {
            val who = if (i.emus.size > 1) tr("l'émulateur ${k + 1}", "emulator ${k + 1}") else tr("l'émulateur", "the emulator")
            if (e >= THREAD_RED) up(RED, tr("$who prend ${pct(e)} d'un cœur", "$who takes ${pct(e)} of a core"))
            else if (e >= THREAD_ORANGE) up(ORANGE, tr("$who prend ${pct(e)} d'un cœur", "$who takes ${pct(e)} of a core"))
        }
        if (i.audio >= THREAD_RED) up(RED, tr("le fil audio prend ${pct(i.audio)}", "the audio thread takes ${pct(i.audio)}"))
        else if (i.audio >= THREAD_ORANGE) up(ORANGE, tr("le fil audio prend ${pct(i.audio)}", "the audio thread takes ${pct(i.audio)}"))
        // each emulator and the audio thread want a fast core of their own
        val heavy = i.emus.size + 1
        if (i.fastCores in 1 until heavy) up(if (heavy - i.fastCores >= 2) RED else ORANGE,
            tr("$heavy fils lourds pour ${i.fastCores} cœurs rapides", "$heavy heavy threads for ${i.fastCores} fast cores"))
        if (i.underruns >= DROPOUTS_RED) up(RED, tr("${i.underruns} coupures du son récemment", "${i.underruns} sound dropouts lately"))
        else if (i.underruns > 0) up(ORANGE, tr("${i.underruns} coupure(s) du son pendant la mesure", "${i.underruns} sound dropout(s) while measuring"))
        if (i.thermal >= HEAT_RED) up(RED, tr("le téléphone est très chaud", "the phone is very hot"))
        else if (i.thermal >= HEAT_ORANGE) up(ORANGE, tr("le téléphone chauffe", "the phone is getting hot"))
        if (i.headroom >= HEADROOM_RED) up(RED, tr("le téléphone va ralentir (chaleur)", "the phone is about to slow down (heat)"))
        else if (i.headroom >= HEADROOM_ORANGE) up(ORANGE, tr("le téléphone approche de sa limite de chaleur", "the phone nears its heat limit"))
        return Verdict(level, why)
    }

    /** an emulator's cost at [mhz], from its cost per MHz measured before (null: never measured) */
    fun atMhz(perMhz: Float?, mhz: Int): Float? = perMhz?.takeIf { it > 0f }?.let { it * mhz }

    /** the fast cores among the top speeds of the cores (MHz): those at 70 % of the fastest or more */
    fun fastCores(freqs: List<Long>): Int {
        val top = freqs.maxOrNull() ?: return 0
        return freqs.count { it >= top * 7 / 10 }
    }

    fun word(level: Int) = when (level) {
        GREEN -> tr("VERT", "GREEN"); ORANGE -> tr("ORANGE", "ORANGE"); RED -> tr("ROUGE", "RED"); else -> tr("INCONNU", "UNKNOWN")
    }

    fun said(v: Verdict) = word(v.level) + when (v.level) {
        GREEN -> tr(" : jouable", ": playable")
        ORANGE -> tr(" : à risque", ": at risk")
        RED -> tr(" : très risqué", ": very risky")
        else -> ""
    } + (if (v.reasons.isNotEmpty()) " (" + v.reasons.joinToString(", ") + ")" else "")

    /** the number of underruns in the engine's status line ("… | out underruns 3 | …"), or 0 */
    fun underruns(status: String): Long = Regex("out underruns (\\d+)").find(status)?.groupValues?.get(1)?.toLongOrNull() ?: 0

    /**
     * The highest clock (MHz) from [CLOCKS] at which an emulator whose cost is [perMhz] (percent of a core a MHz)
     * stays under the orange threshold with a margin; the lowest clock when none does; null when never measured.
     */
    fun recommendedMhz(perMhz: Float?): Int? {
        if (perMhz == null || perMhz <= 0f) return null
        val limit = THREAD_ORANGE * 0.9f
        return CLOCKS.firstOrNull { perMhz * it <= limit } ?: CLOCKS.last()
    }

    /**
     * The verdict while the app plays: a window of measures every few seconds ([add]), the emulator's and the audio
     * thread's load held a while (a rise at once, a fall slowly), the dropouts of the last minute, the heat; the
     * verdict it hands back goes up after two windows (at once when the sound dropped) and down after six, so a
     * passing peak or a calm moment does not make it flicker.
     */
    class Live(private val windowSec: Float = 5f) {
        var emu = 0f; private set
        var audio = 0f; private set
        var level = UNKNOWN; private set
        var reasons: List<String> = emptyList(); private set
        private val drops = ArrayDeque<Int>()
        private var up = 0
        private var down = 0
        /** the verdict as it stands (null before the first window) */
        fun verdict(): Verdict? = if (level == UNKNOWN) null else Verdict(level, reasons)
        /** dropouts counted over the windows kept (about a minute) */
        fun dropouts() = drops.sum()

        /** one window: the emulator's and the audio thread's load (percent of a core), the dropouts in it, the heat */
        fun add(emuPct: Float, audioPct: Float, dropouts: Int, fastCores: Int, thermal: Int, headroom: Float): Verdict {
            emu = maxOf(emuPct, emu * 0.85f)
            audio = maxOf(audioPct, audio * 0.85f)
            drops.addLast(dropouts)
            while (drops.size > maxOf(1, (60f / windowSec).toInt())) drops.removeFirst()
            val raw = judge(Input(listOf(emu), audio, fastCores, drops.sum(), thermal, headroom))
            if (level == UNKNOWN) { level = raw.level; reasons = raw.reasons; return Verdict(level, reasons) }
            when {
                raw.level > level -> { down = 0; if (++up >= 2 || dropouts > 0) { level = raw.level; reasons = raw.reasons; up = 0 } }
                raw.level < level -> { up = 0; if (++down >= 6) { level = raw.level; reasons = raw.reasons; down = 0 } }
                else -> { up = 0; down = 0; reasons = raw.reasons }
            }
            return Verdict(level, reasons)
        }
    }
}
