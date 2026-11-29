package app.fm1mix

import java.io.File

/**
 * The cost of each part of the sound (native/src/perf.rs), turned into what the "Mesurer" page shows and the report
 * to copy: the audio thread's stages, the emulator's thread, the queues and the output's latency, the phone's cores.
 * The last measure is kept (prefs "perfLast", "perfFx") for the feasibility test of a second emulator.
 */
object Perf {
    const val STAGES = 12
    const val EMU = STAGES
    const val EMU_Q = STAGES + 1
    const val EXT_Q = STAGES + 2
    const val SIZE = STAGES + 3
    const val BLOCK = 11

    /** each stage's name, as perf.rs orders them */
    fun stageName(k: Int): String = when (k) {
        0 -> tr("Mixeur, EQ, compteurs", "Mixer, EQ, meters")
        1 -> tr("Lecteur de boucles", "Loop player")
        2 -> tr("Effet sur TOUT", "Effect on ALL")
        3 -> tr("Effet sur ÉMU", "Effect on EMU")
        4 -> tr("Effet sur FM-1", "Effect on FM-1")
        5, 6, 7, 8 -> tr("Effet sur la boucle ${k - 4}", "Effect on loop ${k - 4}")
        9 -> tr("Limiteur", "Limiter")
        10 -> tr("Enregistreur", "Recorder")
        else -> tr("Fil audio en tout", "Audio thread in all")
    }

    /** each core's top speed (MHz), as far as the phone tells */
    fun freqs(): List<Long> = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { i ->
        runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong() / 1000 }.getOrNull()
    }

    /** the phone's cores: how many at each top speed (MHz), fastest first ("4 × 2400 MHz, 4 × 1800 MHz") */
    fun cores(): String {
        val n = Runtime.getRuntime().availableProcessors()
        val f = freqs()
        if (f.isEmpty()) return tr("$n cœurs", "$n cores")
        return f.groupingBy { it }.eachCount().entries.sortedByDescending { it.key }.joinToString(", ") { "${it.value} × ${it.key} MHz" }
    }

    fun pct(v: Float) = if (v < 10f) "%.1f %%".format(v) else "%.0f %%".format(v)

    /** the measure as lines to read and to copy; [context]: what played during it */
    fun report(v: FloatArray, outMs: Float?, context: List<String>, device: String): String = buildString {
        append("FM1 Mix ").append(APP_VERSION).append(tr(" · mesure des fonctions\n", " · cost of the functions\n"))
        append(device).append('\n').append(cores()).append("\n\n")
        append(tr("Pendant la mesure : ", "During the measure: ")).append(context.joinToString(", ").ifEmpty { "—" }).append("\n\n")
        append(tr("Processeur (part d'un cœur)\n", "CPU (share of one core)\n"))
        append("  ").append(tr("Émulateur (son fil)", "Emulator (its thread)")).append(" : ").append(pct(v[EMU])).append('\n')
        append("  ").append(stageName(BLOCK)).append(" : ").append(pct(v[BLOCK])).append('\n')
        for (k in 0 until BLOCK) if (k == 0 || v[k] >= 0.05f) append("    ").append(stageName(k)).append(" : ").append(pct(v[k])).append('\n')
        append('\n').append(tr("Latence\n", "Latency\n"))
        append("  ").append(tr("Sortie du téléphone", "Phone's output")).append(" : ").append(outMs?.let { "%.0f ms".format(it) } ?: "?").append('\n')
        append("  ").append(tr("File du son émulé", "Emulated sound's queue")).append(" : ").append("%.0f ms".format(v[EMU_Q])).append('\n')
        append("  ").append(tr("File du FM-1 branché", "Plugged FM-1's queue")).append(" : ").append("%.0f ms".format(v[EXT_Q])).append('\n')
    }

    /** the bench's lines ("id<TAB>percent") as (id, percent), dearest first */
    fun parseBench(txt: String): List<Pair<String, Float>> = txt.lines().mapNotNull { l ->
        val p = l.split('\t'); if (p.size == 2) p[1].toFloatOrNull()?.let { Pair(p[0], it) } else null
    }.sortedByDescending { it.second }
}
