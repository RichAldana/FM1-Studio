/*
 * FM1 Mix: a part's equaliser drawn as its curve (0.80): bass (200 Hz), middle (its frequency), treble (4 kHz),
 * each a point dragged with a finger (up and down: its gain; the middle also sideways: its frequency). The curve is
 * the filters' own response (the same as the engine's, scene.rs).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

class EqView(ctx: Context) : View(ctx) {
    companion object {
        const val DB = 18f
        val COLORS = intArrayOf(0xFF5BB6A8.toInt(), 0xFFF29B38.toInt(), 0xFF8B9CF0.toInt())
        private const val SR = 44100.0

        /** the gain in dB at [hz] of one band (kind 0 low shelf, 1 peak, 2 high shelf), as scene.rs makes it */
        fun bandDb(kind: Int, f0: Double, db: Double, q: Double, hz: Double): Double {
            if (kotlin.math.abs(db) < 0.05) return 0.0
            val a = 10.0.pow(db / 40.0)
            val w = 2 * PI * minOf(f0 / SR, 0.45)
            val cw = cos(w); val sw = sin(w)
            val c: DoubleArray = if (kind == 1) {
                val al = sw / (2 * q)
                doubleArrayOf(1 + al * a, -2 * cw, 1 - al * a, 1 + al / a, -2 * cw, 1 - al / a)
            } else {
                val al = sw / 2 * sqrt(2.0); val sa = 2 * sqrt(a) * al
                if (kind == 0) doubleArrayOf(a * ((a + 1) - (a - 1) * cw + sa), 2 * a * ((a - 1) - (a + 1) * cw), a * ((a + 1) - (a - 1) * cw - sa),
                    (a + 1) + (a - 1) * cw + sa, -2 * ((a - 1) + (a + 1) * cw), (a + 1) + (a - 1) * cw - sa)
                else doubleArrayOf(a * ((a + 1) + (a - 1) * cw + sa), -2 * a * ((a - 1) + (a + 1) * cw), a * ((a + 1) + (a - 1) * cw - sa),
                    (a + 1) - (a - 1) * cw + sa, 2 * ((a - 1) - (a + 1) * cw), (a + 1) - (a - 1) * cw - sa)
            }
            val om = 2 * PI * hz / SR
            fun mag(b0: Double, b1: Double, b2: Double): Double {
                val re = b0 + b1 * cos(om) + b2 * cos(2 * om); val im = -(b1 * sin(om) + b2 * sin(2 * om))
                return sqrt(re * re + im * im)
            }
            return 20 * log10(mag(c[0], c[1], c[2]) / mag(c[3], c[4], c[5]))
        }
    }

    var low = 0f; var mid = 0f; var hz = 1000f; var high = 0f
    /** the band shown below (0 bass, 1 middle, 2 treble) */
    var selected = 1
    var onChange: (() -> Unit)? = null
    var onDone: (() -> Unit)? = null

    private val dn = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var drag = -1

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (140 * dn).toInt())

    private val left get() = 10f * dn
    private val w get() = width - 20f * dn
    private val top get() = 12f * dn
    private val bottom get() = height - 22f * dn
    private fun x(f: Double) = left + (log10(f / 20.0) / 3.0).toFloat() * w
    private fun f(x: Float) = 20.0 * 10.0.pow(((x - left) / w).coerceIn(0f, 1f) * 3.0)
    private fun y(db: Float) = (top + bottom) / 2f - db / DB * (bottom - top) / 2f
    private fun db(y: Float) = (((top + bottom) / 2f - y) / ((bottom - top) / 2f) * DB).coerceIn(-DB, DB)
    private fun total(f: Double) = (bandDb(0, 200.0, low.toDouble(), 0.7, f) + bandDb(1, hz.toDouble(), mid.toDouble(), 0.9, f) + bandDb(2, 4000.0, high.toDouble(), 0.7, f)).toFloat()
    private fun pts() = listOf(x(200.0) to y(total(200.0)), x(hz.toDouble()) to y(total(hz.toDouble())), x(4000.0) to y(total(4000.0)))

    override fun onDraw(c: Canvas) {
        p.style = Paint.Style.FILL; p.color = 0xFF14161A.toInt()
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 12f * dn, 12f * dn, p)
        p.strokeWidth = 1f * dn
        p.color = 0xFF272B33.toInt()
        for (g in doubleArrayOf(100.0, 1000.0, 10000.0)) c.drawLine(x(g), top, x(g), bottom, p)
        p.color = 0xFF3A3B40.toInt(); c.drawLine(left, y(0f), left + w, y(0f), p)
        p.color = 0xFF9A9892.toInt(); p.textSize = 10f * dn; p.textAlign = Paint.Align.CENTER
        c.drawText("100 Hz", x(100.0), height - 6f * dn, p); c.drawText("1 kHz", x(1000.0), height - 6f * dn, p); c.drawText("10 kHz", x(10000.0), height - 6f * dn, p)
        p.textAlign = Paint.Align.RIGHT
        c.drawText("+18", left + w, top + 10f * dn, p); c.drawText("−18", left + w, bottom - 2f * dn, p)
        p.textAlign = Paint.Align.LEFT
        // the response
        val path = Path()
        for (k in 0..120) {
            val xx = left + w * k / 120f
            val yy = y(total(f(xx)).coerceIn(-DB, DB))
            if (k == 0) path.moveTo(xx, yy) else path.lineTo(xx, yy)
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * dn; p.color = 0xFFF29B38.toInt(); c.drawPath(path, p)
        p.style = Paint.Style.FILL
        for ((k, q) in pts().withIndex()) {
            p.color = COLORS[k]
            c.drawCircle(q.first, q.second.coerceIn(top, bottom), (if (k == drag || k == selected) 9f else 7f) * dn, p)
            if (k == selected) { p.style = Paint.Style.STROKE; p.strokeWidth = 2f * dn; p.color = 0xFFE9E6DF.toInt(); c.drawCircle(q.first, q.second.coerceIn(top, bottom), 12f * dn, p); p.style = Paint.Style.FILL }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val near = pts().withIndex().minByOrNull { hypot(it.value.first - e.x, it.value.second - e.y) }
                drag = if (near != null && hypot(near.value.first - e.x, near.value.second - e.y) < 48f * dn) near.index else -1
                if (drag >= 0) { selected = drag; parent?.requestDisallowInterceptTouchEvent(true) }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (drag >= 0) {
                val g = db(e.y)
                when (drag) {
                    0 -> low = g
                    1 -> { mid = g; hz = f(e.x).toFloat().coerceIn(150f, 6000f) }
                    2 -> high = g
                }
                invalidate(); onChange?.invoke()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (drag >= 0) { drag = -1; invalidate(); onDone?.invoke() } }
        }
        return true
    }
}
