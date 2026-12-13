// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix: RichAldana
package app.fm1mix

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface

/**
 * A knob that floats beside a finger held down (0.55), drawn by the view that holds the finger: the loops'
 * transposition (LoopsView, ♯) and the knobs' speed (PanelView, a long press on MASTER). It turns in steps: the finger
 * going up turns it toward the high end, going down toward the low end, one step every [STEP_DP]; each step is felt
 * (the host plays the haptic tick) and the value is written in its middle. On release the value stays and it goes.
 */
class FloatKnob(private val d: Float) {
    companion object {
        /** the finger's travel for one step (dp) */
        const val STEP_DP = 16f
    }

    /** the steps (low to high) and their labels */
    var labels: List<String> = emptyList()
    var title = ""
    /** the step shown */
    var index = 0
        private set
    var shown = false
        private set
    private var startY = 0f
    private var startIndex = 0
    var cx = 0f
        private set
    var cy = 0f
        private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    /**
     * Shown at the finger ([x], [y]) on step [at]; [right]: beside it on the right (else on the left), kept inside
     * [w] x [h].
     */
    fun show(x: Float, y: Float, at: Int, right: Boolean, w: Float, h: Float, shift: Float = 0f) {
        index = at.coerceIn(0, maxOf(0, labels.size - 1))
        startIndex = index
        startY = y
        val rad = radius()
        val off = rad + 34f * d + shift          // (shift: further from the finger, so it does not hide the knob)
        cx = (if (right) x + off else x - off).coerceIn(rad + 6f * d, maxOf(rad + 6f * d, w - rad - 6f * d))
        cy = (y - 8f * d).coerceIn(rad + 6f * d, maxOf(rad + 6f * d, h - rad - 22f * d))
        shown = true
    }

    /** the finger moved to [y]: the step it now gives; true when it changed (the host plays the tick, applies it) */
    /** how far the finger goes for one step (0.89: smaller for a knob of many values, the BPM's) */
    var stepDp = STEP_DP

    fun move(y: Float): Boolean {
        val steps = ((startY - y) / (stepDp * d)).toInt()
        val k = (startIndex + steps).coerceIn(0, maxOf(0, labels.size - 1))
        if (k == index) return false
        index = k
        return true
    }

    fun hide() { shown = false }

    fun radius() = 58f * d

    fun draw(c: Canvas) {
        if (!shown || labels.isEmpty()) return
        val rad = radius()
        // its card
        r.set(cx - rad - 12f * d, cy - rad - 12f * d, cx + rad + 12f * d, cy + rad + 28f * d)
        p.style = Paint.Style.FILL; p.color = 0xF22A2B2F.toInt()
        c.drawRoundRect(r, 18f * d, 18f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0xFF4A4C52.toInt()
        c.drawRoundRect(r, 18f * d, 18f * d, p)
        // the ticks of the steps around (270°, from bottom left to bottom right), the arc up to the step
        val n = labels.size
        val start = 135f
        val sweep = 270f
        val f = if (n > 1) index.toFloat() / (n - 1) else 0f
        val ticks = minOf(n, 25)
        for (k in 0 until ticks) {
            val a = Math.toRadians((start + sweep * k / maxOf(1, ticks - 1)).toDouble())
            val r0 = rad - 4f * d; val r1 = rad + 3f * d
            p.strokeWidth = 1.6f * d
            p.color = if (k.toFloat() / maxOf(1, ticks - 1) <= f + 1e-4f) 0xFFF29B38.toInt() else 0xFF5A5C62.toInt()
            c.drawLine(cx + (r0 * Math.cos(a)).toFloat(), cy + (r0 * Math.sin(a)).toFloat(),
                cx + (r1 * Math.cos(a)).toFloat(), cy + (r1 * Math.sin(a)).toFloat(), p)
        }
        r.set(cx - rad + 12f * d, cy - rad + 12f * d, cx + rad - 12f * d, cy + rad - 12f * d)
        p.strokeWidth = 5f * d; p.strokeCap = Paint.Cap.ROUND
        p.color = 0xFF3A3B40.toInt(); c.drawArc(r, start, sweep, false, p)
        p.color = 0xFFF29B38.toInt(); c.drawArc(r, start, sweep * f, false, p)
        // the knob itself and its pointer
        val kr = rad - 26f * d
        p.style = Paint.Style.FILL; p.color = 0xFF1E1F22.toInt(); c.drawCircle(cx, cy, kr, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = 0xFF5A5C62.toInt(); c.drawCircle(cx, cy, kr, p)
        val pa = Math.toRadians((start + sweep * f).toDouble())
        p.strokeWidth = 3.5f * d; p.color = 0xFFF29B38.toInt()
        c.drawLine(cx + (kr * 0.55f * Math.cos(pa)).toFloat(), cy + (kr * 0.55f * Math.sin(pa)).toFloat(),
            cx + (kr * 0.95f * Math.cos(pa)).toFloat(), cy + (kr * 0.95f * Math.sin(pa)).toFloat(), p)
        p.strokeCap = Paint.Cap.BUTT
        // the value, and what it is
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = 22f * d; p.color = 0xFFF7C489.toInt()
        c.drawText(labels[index], cx, cy + 8f * d, p)
        p.typeface = Typeface.DEFAULT; p.textSize = 11f * d; p.color = 0xFF9A9892.toInt()
        c.drawText(title, cx, cy + rad + 18f * d, p)
    }
}
