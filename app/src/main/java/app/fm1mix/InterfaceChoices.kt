package app.fm1mix

/*
 * FM1 Mix, "Mon interface": which functions the person keeps, and what each costs (no Android in here, so it is
 * checked on a computer). Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

/**
 * The person composes the app: each function of the sound (the pad's effects, the loops, the recorder, the web radio,
 * the motions, the limiter) is kept or turned off, with the low-delay mode and the emulator's clock. Each function has
 * a weight, measured by `native/examples/function_cost.rs` (docs/AUDIT-son-latence.md §10): the share of a core the audio
 * thread spends on it when it works (stable from one run to the next), and the delay it puts on the sound itself (none:
 * under 1 ms in every run). What a function does to the QUEUES the app learns (the delay between the two machines) did
 * not show above the noise of the runs on a computer, so no figure is made up: the delay shown is the ceiling the mode
 * allows (known), and the load tells the risk of that queue growing. Up to [MAX] compositions of the person's own are
 * kept, with three made by the app.
 *
 * The weights are of a computer held to two cores, so they are an average to compare functions, not a promise for one
 * phone: the load is scaled to the phone from its last measure ("Mesurer"), and says "computer" until there is one.
 */
object InterfaceChoices {
    const val MAX = 3
    const val AUTO = 0

    /**
     * One function that can be turned off. [cpu]: its share of a core, the audio thread's, at most (computer, two
     * cores, the heaviest case measured); [typical]: what a typical use takes; [page]: it has a page of its own, which
     * goes at the next opening of the app.
     */
    class Fn(val id: String, val fr: String, val en: String, val helpFr: String, val helpEn: String,
             val cpu: Float, val typical: Float, val page: Boolean)

    /** what the audio thread always takes (the mixer, the EQs, the meters, the plugged FM-1's reader): measured, computer */
    const val ALWAYS = 0.9f

    // the weights: docs/AUDIT-son-latence.md §10 (function_cost.rs, two cores, normal and low-delay runs)
    val FUNCTIONS: List<Fn> = listOf(
        Fn("fx", "Effets du pad", "Pad effects", "Sur le tout, l'émulé, le FM-1 et chaque boucle", "On everything, the emulated FM-1, the plugged one and each loop",
            7.0f, 1.5f, true),
        Fn("loops", "Boucles", "Loops", "Le lecteur de boucles, quatre emplacements", "The loop player, four slots",
            0.3f, 0.3f, true),
        Fn("motion", "Motion", "Motion", "Le panneau de gestion des motions (inactif par défaut). Les motions du pad d'effets restent jouables et enregistrables sans lui", "The motions' management panel (off by default). The effects pad's motions still play and record without it",
            0.0f, 0.0f, true),
        Fn("seq", "Séquenceur", "Sequencer", "Seize pads de la banque de sons et leur séquenceur, sur l'horloge des boucles", "Sixteen pads of the sound bank and their sequencer, on the loops' clock",
            0.3f, 0.1f, true),
        Fn("rec", "Enregistreur", "Recorder", "L'enregistrement en fichiers, sources au choix", "Recording to files, sources of your choice",
            0.7f, 0.3f, true),
        Fn("radio", "Radio web", "Web radio", "Une radio du monde comme source", "A radio from anywhere as a source",
            0.2f, 0.2f, false),
        Fn("limiter", "Limiteur", "Limiter", "Le mix ne sature pas quand les sons sont forts", "The mix does not clip when the sounds are loud",
            0.1f, 0.1f, false),
    )

    fun fn(id: String): Fn? = FUNCTIONS.firstOrNull { it.id == id }

    /**
     * A composition: the functions turned off ([off]; one that is not there is on, so a function added later starts
     * on), the low-delay mode, the emulator's clock ([mhz], [AUTO] or 80..240) and how many files the recorder
     * writes ([recFiles]: 1 the mix, 4 every source).
     */
    class Choice(val name: String, val off: Set<String>, val lowLatency: Boolean, val mhz: Int, val recFiles: Int, val builtIn: Boolean = false) {
        fun on(id: String) = id !in off
        fun with(id: String, on: Boolean) = Choice(name, if (on) off - id else off + id, lowLatency, mhz, recFiles, builtIn)
        fun withLow(v: Boolean) = Choice(name, off, v, mhz, recFiles, builtIn)
        fun withMhz(v: Int) = Choice(name, off, lowLatency, v, recFiles, builtIn)
        fun withRec(v: Int) = Choice(name, off, lowLatency, mhz, v, builtIn)
        fun renamed(n: String) = Choice(n, off, lowLatency, mhz, recFiles, false)
        fun same(o: Choice) = off == o.off && lowLatency == o.lowLatency && mhz == o.mhz && recFiles == o.recFiles
    }

    /** the three made by the app */
    fun builtIn(): List<Choice> = listOf(
        Choice(tr("Jeu minimal · le moins de retard", "Minimal · the least delay"), setOf("fx", "loops", "motion", "rec", "radio", "seq"), true, AUTO, 1, true),
        Choice(tr("Jeu avec boucles et effets", "Play with loops and effects"), setOf("motion", "radio"), true, AUTO, 1, true),
        Choice(tr("Toutes les fonctions, sauf Motion", "Every function but Motion"), setOf("motion"), false, AUTO, 4, true),
    )

    /** a function's weight at most, the recorder's by the files it writes (one file: about 70 % of four: the mix itself is most of the work) */
    private fun cpuOf(f: Fn, c: Choice) = if (f.id == "rec") f.cpu * (0.7f + 0.3f * (c.recFiles.coerceIn(1, 4) - 1) / 3f) else f.cpu

    /**
     * What a composition asks. [emuMax] and [extMax]: the most the sound waits (ms) between the machine and the
     * speaker, the emulated FM-1's and the plugged one's: the ceilings of the mode, which the app learns to stay under.
     * [audioCpu]: the audio thread's share of a core at most, on the phone's scale.
     */
    class Estimate(val emuMax: Int, val extMax: Int, val audioCpu: Float, val emuCpu: Float?)

    /**
     * The estimate for [c]. [scale]: how much slower the phone is than the computer the weights come from (its
     * emulator's cost per MHz over the computer's; 1 when never measured); [perMhz]: the phone's emulator cost per MHz
     * (null: never measured), [clock]: the clock [c]'s setting gives (MHz).
     */
    fun estimate(c: Choice, scale: Float, perMhz: Float?, clock: Int): Estimate {
        val d = SessionProfiles.delays(c.lowLatency)
        var cpu = ALWAYS
        for (f in FUNCTIONS) if (c.on(f.id)) cpu += cpuOf(f, c)
        return Estimate(d.first, d.second, cpu * scale, Feasibility.atMhz(perMhz, clock))
    }

    /** how much slower the phone is than the computer the weights come from; 1 when the phone was never measured */
    fun scale(perMhzPhone: Float?): Float = perMhzPhone?.takeIf { it > 0f }?.let { (it / COMPUTER_PER_MHZ).coerceIn(1f, 20f) } ?: 1f

    /** the emulator's cost per MHz on the computer of the measure (percent of a core a MHz) */
    const val COMPUTER_PER_MHZ = 0.048f

    /** under a toggle: what the function weighs when it works (at most), and that it puts no delay on the sound itself */
    fun weightText(f: Fn, scale: Float, measured: Boolean, c: Choice? = null): String {
        val cpu = (if (c != null) cpuOf(f, c) else f.cpu) * scale
        val pct = if (cpu < 0.05f) tr("charge négligeable", "negligible load") else
            tr("jusqu'à ", "up to ") + (if (cpu < 10f) "%.1f %%".format(cpu) else "%.0f %%".format(cpu)) + tr(" d'un cœur", " of a core") + if (!measured) tr(" (ordinateur)", " (computer)") else ""
        return pct + tr(" · aucun retard ajouté au son", " · no delay added to the sound")
    }

    // ------------------------------------------------------------------ as text (the app's file)

    fun encode(l: List<Choice>): String = buildString {
        append("[")
        for ((i, c) in l.filter { !it.builtIn }.take(MAX).withIndex()) {
            if (i > 0) append(",")
            append("{\"name\":").append(Json.quote(c.name)).append(",\"off\":[")
            append(c.off.sorted().joinToString(",") { Json.quote(it) })
            append("],\"low\":").append(c.lowLatency).append(",\"mhz\":").append(c.mhz).append(",\"rec\":").append(c.recFiles).append("}")
        }
        append("]")
    }

    /** the person's own; what is not a list gives none, at most [MAX], a composition without a name is left out */
    fun decode(s: String?): List<Choice> {
        if (s.isNullOrBlank()) return emptyList()
        val arr = Json.arr(runCatching { Json.parse(s) }.getOrNull()) ?: return emptyList()
        return arr.mapNotNull { v ->
            val o = Json.obj(v) ?: return@mapNotNull null
            val name = Json.str(o, "name")?.trim()?.take(40)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val off = Json.arr(o["off"])?.mapNotNull { it as? String }?.filter { fn(it) != null }?.toSet() ?: emptySet()
            Choice(name, off, Json.bool(o, "low"), (Json.num(o, "mhz") ?: 0.0).toInt(), (Json.num(o, "rec") ?: 1.0).toInt().coerceIn(1, 4))
        }.take(MAX)
    }

    /** the functions turned off now, kept as a word list ("fx,loops") */
    fun offOf(s: String?): Set<String> = (s ?: "").split(',').map { it.trim() }.filter { fn(it) != null }.toSet()
    fun offText(off: Set<String>): String = off.filter { fn(it) != null }.sorted().joinToString(",")
}
