package app.fm1mix

/*
 * FM1 Mix, a curve drawn with a finger for an effect to play (no Android in here, so it is checked on a computer).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * What the effect's pad does over [bars] bars, as one value (0..1) a tick: Motion's ticks (24 a beat, 96 a bar), so a
 * drawn curve becomes a pattern like a recorded gesture (Motion.setDrawn). It is drawn with a finger, or starts from a
 * shape (sine, triangle, ramps, square, random), and can be held on a step grid (each step one value).
 */
class DrawnCurve(bars: Int = 2) {
    companion object {
        const val TICKS_PER_BAR = 96
        val BARS = intArrayOf(1, 2, 4, 8)
        const val SINE = 0
        const val TRIANGLE = 1
        const val RAMP_UP = 2
        const val RAMP_DOWN = 3
        const val SQUARE = 4
        const val RANDOM = 5
        const val FLAT = 6
        /** steps a grid can hold to (ticks): free, 1/16, 1/8, 1/4 */
        val STEPS = intArrayOf(0, 6, 12, 24)
    }

    var bars = bars.coerceIn(1, 8)
        private set
    var v = FloatArray(this.bars * TICKS_PER_BAR) { 0.5f }
        private set
    /** the grid it is held to while drawing (ticks a step, 0: free) */
    var step = 0

    fun ticks() = v.size

    /** another length: the curve stretched or squeezed onto it (the grid follows the bars) */
    fun resize(newBars: Int) {
        val nb = newBars.coerceIn(1, 8)
        if (nb == bars) return
        val old = v
        val n = nb * TICKS_PER_BAR
        v = FloatArray(n) { i -> old[minOf(old.size - 1, (i.toLong() * old.size / n).toInt())] }
        bars = nb
    }

    /** the finger went from tick [t0] at [v0] to tick [t1] at [v1]: every tick between takes the line (or its step's value) */
    fun paint(t0: Int, v0: Float, t1: Int, v1: Float) {
        val a = t0.coerceIn(0, v.size - 1); val b = t1.coerceIn(0, v.size - 1)
        val (lo, hi) = if (a <= b) Pair(a, b) else Pair(b, a)
        for (t in lo..hi) {
            val f = if (b == a) 1f else (t - a).toFloat() / (b - a)
            set(t, if (t == b) v1 else if (t == a) v0 else v0 + (v1 - v0) * f)
        }
    }

    private fun set(t: Int, value: Float) {
        val x = value.coerceIn(0f, 1f)
        if (step <= 0) { v[t] = x; return }
        val s = t / step * step
        for (k in s until minOf(v.size, s + step)) v[k] = x
    }

    /** a shape, [cycles] times over each bar; random: one value a step (1/16 when free) from [seed] */
    fun shape(kind: Int, cycles: Int = 1, seed: Long = 1L) {
        val per = TICKS_PER_BAR.toDouble() / maxOf(1, cycles)
        var r = seed xor 0x5DEECE66DL
        val st = if (step > 0) step else 6
        var held = 0.5f
        for (t in v.indices) {
            val ph = (t % per) / per                       // 0..1 in a cycle
            v[t] = when (kind) {
                SINE -> (0.5 + 0.5 * sin(2 * PI * ph - PI / 2)).toFloat()
                TRIANGLE -> (if (ph < 0.5) ph * 2 else 2 - ph * 2).toFloat()
                RAMP_UP -> ph.toFloat()
                RAMP_DOWN -> (1 - ph).toFloat()
                SQUARE -> if (ph < 0.5) 1f else 0f
                RANDOM -> {
                    if (t % st == 0) { r = (r * 0x5DEECE66DL + 0xBL) and ((1L shl 48) - 1); held = ((r ushr 17) % 1000).toFloat() / 999f }
                    held
                }
                else -> 0.5f
            }
        }
        if (step > 0 && kind != RANDOM) holdToGrid()
    }

    /** each step one value (the one at its start), for a stepped grid */
    fun holdToGrid() {
        if (step <= 0) return
        for (s in v.indices step step) { val x = v[s]; for (k in s until minOf(v.size, s + step)) v[k] = x }
    }

    /** from a pattern's lane: its values, one a tick, over [b] bars */
    fun load(b: Int, values: FloatArray) {
        bars = b.coerceIn(1, 8)
        val n = bars * TICKS_PER_BAR
        v = FloatArray(n) { i -> values.getOrElse(minOf(values.size - 1, (i.toLong() * values.size / n).toInt())) { 0.5f }.coerceIn(0f, 1f) }
    }

    /**
     * The fewest points that give the curve back, read in lines between them as a pattern's lane reads them: the first,
     * the last, and every tick where the line bends (a step is two points: its old value, then its new).
     */
    fun points(eps: Float = 1e-4f): Pair<IntArray, FloatArray> {
        val ts = ArrayList<Int>(); val vs = ArrayList<Float>()
        val n = v.size
        for (i in 0 until n) {
            val keep = i == 0 || i == n - 1 || abs(v[i - 1] + v[i + 1] - 2 * v[i]) > eps
            if (keep) { ts.add(i); vs.add(v[i]) }
        }
        return Pair(ts.toIntArray(), vs.toFloatArray())
    }
}
