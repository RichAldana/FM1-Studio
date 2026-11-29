package app.fm1mix

/*
 * FM1 Mix, a loop's tempo and pitch: what to ask the stretch (no Android in here, so it is checked on a computer).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

import kotlin.math.abs

/**
 * A loop follows the tempo by being made longer or shorter (its pitch kept), and is transposed keeping its length
 * (native/src/loops.rs set_render, Signalsmith Stretch). Its own tempo comes from its length and its bars (guessed:
 * the number of bars that puts it nearest 120 BPM, between 70 and 180), or is typed in.
 */
object LoopTempo {
    val BARS = intArrayOf(1, 2, 4, 8, 16)
    /** the lengths the engine takes, and those where the stretch sounds best (its author's advice) */
    const val MIN = 0.5
    const val MAX = 2.0
    const val GOOD_MIN = 0.75
    const val GOOD_MAX = 1.5
    /** a tempo change smaller than this does not make the loop again */
    const val STEP_BPM = 0.5f

    fun bpmOf(seconds: Float, bars: Int): Float = if (seconds <= 0f || bars <= 0) 0f else 240f * bars / seconds

    /** the bars of a loop of [seconds]: the count that puts it between 70 and 180 BPM, nearest 120 */
    fun autoBars(seconds: Float): Int {
        if (seconds <= 0f) return 1
        val fit = BARS.filter { bpmOf(seconds, it) in 70f..180f }
        return (fit.ifEmpty { BARS.toList() }).minByOrNull { abs(bpmOf(seconds, it) - 120f) } ?: 1
    }

    /** the loop's own tempo: typed ([manual] > 0), else from its bars ([bars] 0: guessed) */
    fun origin(seconds: Float, bars: Int, manual: Float): Float =
        if (manual > 0f) manual else bpmOf(seconds, if (bars > 0) bars else autoBars(seconds))

    /** how many times as long it plays at [tempo] (the length the engine is asked), within what it takes */
    fun factor(origin: Float, tempo: Float): Double =
        if (origin <= 0f || tempo <= 0f) 1.0 else (origin.toDouble() / tempo).coerceIn(MIN, MAX)

    fun good(f: Double) = f in GOOD_MIN..GOOD_MAX

    fun semis(semi: Int, cents: Int): Double = semi + cents / 100.0

    /** the tempo moved enough since the loop was last made for [last] (0: never) */
    fun moved(last: Float, now: Float) = now > 0f && (last <= 0f || abs(now - last) >= STEP_BPM)

    /** the tag on the loop's row: "+3", "−2,25", "≈128" (empty: as loaded) */
    fun tag(semi: Int, cents: Int, follow: Boolean, tempo: Float): String {
        val parts = ArrayList<String>()
        if (semi != 0 || cents != 0) {
            val v = semis(semi, cents)
            parts += (if (v > 0) "+" else "−") + (if (cents == 0) "${abs(semi)}" else "%.2f".format(java.util.Locale.ROOT, abs(v)).replace('.', ','))
        }
        if (follow && tempo > 0f) parts += "≈%.0f".format(java.util.Locale.ROOT, tempo)
        return parts.joinToString(" · ")
    }
}
