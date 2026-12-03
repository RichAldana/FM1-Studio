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
    const val CORE1 = STAGES + 3             // core 1's share of the emulator's time (percent)
    const val HOST = STAGES + 4              // then, per phone core number (16), the share of the thread's time spent on it
    const val SPEED = STAGES + 4 + 16        // 0.63.1: speed (× real time), its lowest half-second, waiting skipped (%), refills missed
    const val PROF = SPEED + 4                // 0.64.0: per core: M instructions per emulated s, % compiled, instructions per call, % slow path
    const val PHASE = PROF + 8                // 0.66.1: where the emulator's thread is (%): outside, core 0 loop, core 0 compiled, core 1 loop, core 1 compiled; then the samples
    const val PC = PHASE + 6                  // 0.66.2: core 1's busiest 64-byte zone: its share (%), the zone's address / 64, the busiest three's share (%), samples
    const val EXIT = PC + 4                   // 0.66.4: why core 1's compiled code left: % budget spent, % unlinked chain exit, % other, % other kinds, interpreted blocks, their instructions, exits, then 2 × (pc high, pc low, share %)
    const val WORKER = EXIT + 13              // 0.67.1: core 1's own thread: its busy share (% of the emulator's wall time), then per phone core (16) the share it was on
    const val JOINS = WORKER + 17             // 0.68.1: the emulator's thread waiting for core 1's (% of its time), times core 1's thread went to sleep, its jobs
    const val EXIT0 = JOINS + 3               // 0.68.2: the same as EXIT, for core 0
    const val SIZE = EXIT0 + 13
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

    /** each core's top speed by its number (MHz), when the phone tells */
    fun freqById(): Map<Int, Long> = (0 until Runtime.getRuntime().availableProcessors()).mapNotNull { i ->
        runCatching { i to File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong() / 1000 }.getOrNull()
    }.toMap()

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
        if (v.size > HOST) {
            append("  ").append(tr("Cœur 1 du FM-1 émulé", "Emulated FM-1's core 1")).append(" : ").append(pct(v[CORE1])).append(tr(" du temps de l'émulateur\n", " of the emulator's time\n"))
            val f = freqById()
            val where = (0 until 16).filter { v[HOST + it] >= 0.5f }.sortedByDescending { v[HOST + it] }
            if (where.isNotEmpty()) append("  ").append(tr("L'émulateur tourne sur", "The emulator runs on")).append(" : ")
                .append(where.joinToString(", ") { "${pct(v[HOST + it])} " + tr("cœur $it", "core $it") + (f[it]?.let { m -> " ($m MHz)" } ?: "") }).append('\n')
        }
        if (v.size >= SIZE && v[SPEED] > 0f) {
            fun x(f: Float) = "%.2f×".format(f).replace('.', ',')
            append("  ").append(tr("Vitesse", "Speed")).append(" : ").append(x(v[SPEED])).append(tr(" le temps réel", " real time"))
                .append(tr(" (${x(v[SPEED + 1])} au plus bas)\n", " (${x(v[SPEED + 1])} at the lowest)\n"))
            append("  ").append(tr("Attente du firmware sautée", "Firmware's waiting skipped")).append(" : ").append(pct(v[SPEED + 2]))
                .append(tr(" du temps émulé\n", " of the emulated time\n"))
            append("  ").append(tr("Son du firmware non rempli à temps", "Firmware's sound not refilled in time")).append(" : ")
                .append(v[SPEED + 3].toInt()).append(tr(" fois\n", " times\n"))
        }
        if (v.size >= SIZE && v[PHASE + 5] > 0f) {
            fun q(f: Float) = "%.0f %%".format(f)
            append(tr("Où est le fil de l'émulateur (", "Where the emulator's thread is (")).append(v[PHASE + 5].toInt()).append(tr(" relevés)\n", " samples)\n"))
            append("  ").append(tr("Cœur 0 : code compilé ", "Core 0: compiled code ")).append(q(v[PHASE + 2]))
                .append(tr(", boucle du moteur ", ", the engine's loop ")).append(q(v[PHASE + 1])).append('\n')
            append("  ").append(tr("Cœur 1 : code compilé ", "Core 1: compiled code ")).append(q(v[PHASE + 4]))
                .append(tr(", boucle du moteur ", ", the engine's loop ")).append(q(v[PHASE + 3])).append('\n')
            append("  ").append(tr("Hors des cœurs (attente, périphériques entre deux créneaux) : ", "Outside the cores (waiting, peripherals between slices): ")).append(q(v[PHASE])).append('\n')
        }
        if (v.size >= SIZE && v[PC + 3] > 0f) {
            append(tr("Cœur 1 : où il est (", "Core 1: where it is (")).append(v[PC + 3].toInt()).append(tr(" relevés)\n", " samples)\n"))
            append("  ").append(tr("Même zone de 64 octets à ", "The same 64-byte zone at ")).append("%.0f %%".format(v[PC]))
                .append(" (0x").append(java.lang.Long.toHexString(v[PC + 1].toLong() shl 6)).append(")")
                .append(tr(", les trois zones les plus visitées : ", ", the three busiest zones: ")).append("%.0f %%".format(v[PC + 2])).append('\n')
        }
        for ((base, name) in listOf(EXIT0 to tr("Cœur 0", "Core 0"), EXIT to tr("Cœur 1", "Core 1"))) {
            if (v.size >= SIZE && v[base + 6] > 0f) {
                append(name).append(tr(" : pourquoi son code compilé ressort (", ": why its compiled code leaves (")).append(v[base + 6].toInt()).append(tr(" sorties)\n", " exits)\n"))
                append("  ").append(tr("appel épuisé ", "call spent ")).append(pct(v[base])).append(tr(", sortie non chaînée ", ", unlinked chain exit ")).append(pct(v[base + 1]))
                    .append(tr(", autre ", ", other ")).append(pct(v[base + 2])).append(tr(", interruption ou rien exécuté ", ", interrupt or nothing run ")).append(pct(v[base + 3])).append('\n')
                append("  ").append(tr("blocs exécutés sans code compilé : ", "blocks run without compiled code: ")).append(v[base + 4].toInt())
                    .append(" (").append(v[base + 5].toInt()).append(tr(" instructions)\n", " instructions)\n"))
                for (i in 0..1) if (v[base + 9 + 3 * i] > 0f)
                    append("  ").append(tr("sorties à 0x", "exits at 0x")).append(java.lang.Long.toHexString((v[base + 7 + 3 * i].toLong() shl 16) or v[base + 8 + 3 * i].toLong()))
                        .append(" : ").append(pct(v[base + 9 + 3 * i])).append('\n')
            }
        }
        if (v.size >= SIZE && (WORKER + 1 until WORKER + 17).any { v[it] > 0f }) {
            val f = freqById()
            val on = (0 until 16).filter { v[WORKER + 1 + it] >= 0.5f }.sortedByDescending { v[WORKER + 1 + it] }
            append(tr("Cœur 1 sur son propre fil : occupé ", "Core 1 on its own thread: busy ")).append(pct(v[WORKER])).append(tr(" du temps\n", " of the time\n"))
            append("  ").append(tr("tourne sur", "runs on")).append(" : ")
                .append(on.joinToString(", ") { "${pct(v[WORKER + 1 + it])} " + tr("cœur $it", "core $it") + (f[it]?.let { m -> " ($m MHz)" } ?: "") }).append('\n')
            append("  ").append(tr("le fil de l'émulateur attend celui du cœur 1 : ", "the emulator's thread waits for core 1's: ")).append(pct(v[JOINS])).append(tr(" du temps ; ce fil s'est endormi ", " of the time; that thread went to sleep "))
                .append(v[JOINS + 1].toInt()).append(tr(" fois pour ", " times for ")).append(v[JOINS + 2].toInt()).append(tr(" tâches\n", " jobs\n"))
        }
        if (v.size >= SIZE && v[PROF] > 0f) {
            append(tr("Profil du moteur\n", "Engine profile\n"))
            for (k in 0..1) {
                val o = PROF + k * 4
                if (v[o] <= 0f) continue
                fun n1(f: Float) = "%.1f".format(f).replace('.', ',')
                append("  ").append(tr("Cœur $k du FM-1 émulé", "Emulated FM-1's core $k")).append(" : ")
                    .append("%.0f".format(v[o])).append(tr(" M instructions par seconde émulée, ", " M instructions per emulated second, "))
                    .append(pct(v[o + 1])).append(tr(" en code compilé, ", " in compiled code, "))
                    .append(n1(v[o + 2])).append(tr(" instructions par entrée, ", " instructions per entry, "))
                    .append(n1(v[o + 3])).append(tr(" % en chemin lent\n", " % on the slow path\n"))
            }
        }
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
