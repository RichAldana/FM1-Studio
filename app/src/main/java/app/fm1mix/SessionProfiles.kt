package app.fm1mix

/*
 * FM1 Mix, session profiles (no Android in here, so it is checked on a computer).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

/**
 * A session profile is a set of the settings that trade delay and processor load against features: low latency, the
 * emulator's clock, the CPU help, the limiter, the live check of the load, what the recorder takes. Three are made
 * (live, balanced, studio) and the person keeps up to [MAX] of their own. Before loading one the app says what it
 * changes: the delay (known: the buffers' sizes), and the load and verdict (estimated from the last measure on this
 * phone; "not measured" when there is none, never a made-up figure).
 */
object SessionProfiles {
    const val MAX = 3
    /** the emulator's clock "Auto" */
    const val AUTO = 0

    class Profile(
        val name: String,
        val lowLatency: Boolean,
        val mhz: Int,
        val adpf: Boolean,
        val limiter: Boolean,
        val feasCheck: Boolean,
        val recSources: Int,
        /** made by the app (kept in the code) */
        val builtIn: Boolean = false,
    ) {
        fun renamed(n: String) = Profile(n, lowLatency, mhz, adpf, limiter, feasCheck, recSources, builtIn)
        fun same(o: Profile) = lowLatency == o.lowLatency && mhz == o.mhz && adpf == o.adpf && limiter == o.limiter && feasCheck == o.feasCheck && recSources == o.recSources
    }

    /** the three made by the app; [recAll] is every source of the recorder (the app's bits) */
    fun builtIn(recMix: Int, recAll: Int): List<Profile> = listOf(
        Profile(tr("Jeu en direct · latence minimale", "Live · lowest delay"), true, AUTO, false, true, false, recMix, true),
        Profile(tr("Équilibré", "Balanced"), false, AUTO, false, true, true, recMix, true),
        Profile(tr("Studio · toutes les fonctions", "Studio · every function"), false, 240, false, true, true, recAll, true),
    )

    /** the delay the sound has before it is heard (ms): the emulated FM-1's and the plugged one's (README v0.11) */
    fun delays(low: Boolean): Pair<Int, Int> = if (low) Pair(20, 25) else Pair(50, 60)

    /** the emulator's load (percent of a core) at [mhz], from the last measure's cost per MHz; null when never measured */
    fun emuLoad(perMhz: Float?, mhz: Int): Float? = Feasibility.atMhz(perMhz, mhz)

    // ------------------------------------------------------------------ as text (the app's file)

    fun encode(l: List<Profile>): String = buildString {
        append("[")
        for ((i, p) in l.filter { !it.builtIn }.take(MAX).withIndex()) {
            if (i > 0) append(",")
            append("{\"name\":").append(Json.quote(p.name))
            append(",\"low\":").append(p.lowLatency).append(",\"mhz\":").append(p.mhz).append(",\"adpf\":").append(p.adpf)
            append(",\"limiter\":").append(p.limiter).append(",\"feas\":").append(p.feasCheck).append(",\"rec\":").append(p.recSources).append("}")
        }
        append("]")
    }

    /** the person's own profiles; what is not a list gives none, at most [MAX], a profile without a name is left out */
    fun decode(s: String?): List<Profile> {
        if (s.isNullOrBlank()) return emptyList()
        val arr = Json.arr(runCatching { Json.parse(s) }.getOrNull()) ?: return emptyList()
        return arr.mapNotNull { v ->
            val o = Json.obj(v) ?: return@mapNotNull null
            val name = Json.str(o, "name")?.trim()?.take(40) ?: return@mapNotNull null
            Profile(name, Json.bool(o, "low"), (Json.num(o, "mhz") ?: 0.0).toInt(), Json.bool(o, "adpf"), o["limiter"] != false,
                o["feas"] != false, (Json.num(o, "rec") ?: 1.0).toInt().coerceAtLeast(1))
        }.take(MAX)
    }
}
