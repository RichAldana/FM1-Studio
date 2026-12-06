/*
 * FM1 Mix: a part's envelope drawn as a curve (0.80): attack, decay, sustain, release, its points dragged with a
 * finger. The part's end is a dashed line: the release goes on past it. Times on a square scale (fine when short).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.sqrt

class EnvelopeView(ctx: Context) : View(ctx) {
    companion object { const val A_MAX = 10f; const val D_MAX = 10f; const val R_MAX = 30f }
    var a = 0f; var d = 0f; var s = 1f; var r = 0f
    /** while a point moves, and when the finger lifts */
    var onChange: (() -> Unit)? = null
    var onDone: (() -> Unit)? = null

    private val dn = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var drag = -1

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (140 * dn).toInt())

    private val left get() = 10f * dn
    private val w get() = width - 20f * dn
    private val top get() = 16f * dn
    private val bottom get() = height - 20f * dn
    private fun y(level: Float) = bottom - level * (bottom - top)
    private fun level(y: Float) = ((bottom - y) / (bottom - top)).coerceIn(0f, 1f)
    private val xA get() = left + sqrt(a / A_MAX) * 0.25f * w
    private val xD get() = xA + sqrt(d / D_MAX) * 0.22f * w
    private val xS get() = left + 0.68f * w
    private val xR get() = xS + sqrt(r / R_MAX) * 0.30f * w
    private fun pts() = listOf(xA to y(1f), xD to y(s), xS to y(s), xR to bottom)

    override fun onDraw(c: Canvas) {
        p.style = Paint.Style.FILL; p.color = 0xFF14161A.toInt()
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 12f * dn, 12f * dn, p)
        p.color = 0xFF3A3B40.toInt(); p.strokeWidth = 1f * dn
        c.drawLine(left, bottom, left + w, bottom, p)
        // the part's end
        p.style = Paint.Style.STROKE; p.color = 0xFF9A9892.toInt(); p.pathEffect = DashPathEffect(floatArrayOf(3f * dn, 4f * dn), 0f)
        c.drawLine(xS, top - 8f * dn, xS, bottom, p); p.pathEffect = null
        p.style = Paint.Style.FILL; p.textSize = 10f * dn
        c.drawText(tr("fin du morceau", "part's end"), xS + 4f * dn, top, p)
        // the curve: the release as a soft bend
        val path = Path(); path.moveTo(left, bottom); path.lineTo(xA, y(1f)); path.lineTo(xD, y(s)); path.lineTo(xS, y(s))
        path.quadTo(xS + (xR - xS) * 0.25f, bottom - (bottom - y(s)) * 0.1f, xR, bottom)
        val fill = Path(path); fill.close()
        p.color = 0x29F29B38; c.drawPath(fill, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * dn; p.color = 0xFFF29B38.toInt(); p.strokeJoin = Paint.Join.ROUND
        c.drawPath(path, p)
        p.style = Paint.Style.FILL
        for ((k, q) in pts().withIndex()) {
            p.color = if (k == drag) 0xFFFFFFFF.toInt() else if (k == 3) 0xFFE9E6DF.toInt() else 0xFFF29B38.toInt()
            c.drawCircle(q.first, q.second, (if (k == drag) 9f else 7f) * dn, p)
        }
        p.color = 0xFF9A9892.toInt(); p.textAlign = Paint.Align.CENTER
        val ly = height - 5f * dn
        c.drawText("A", (left + xA) / 2f, ly, p); c.drawText("D", (xA + xD) / 2f, ly, p); c.drawText("S", (xD + xS) / 2f, ly, p); c.drawText("R", (xS + maxOf(xR, xS + 12f * dn)) / 2f, ly, p)
        p.textAlign = Paint.Align.LEFT
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val near = pts().withIndex().minByOrNull { hypot(it.value.first - e.x, it.value.second - e.y) }
                drag = if (near != null && hypot(near.value.first - e.x, near.value.second - e.y) < 44f * dn) near.index else -1
                if (drag >= 0) parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (drag >= 0) {
                fun sq(x: Float, span: Float) = ((x / span).coerceIn(0f, 1f)).let { it * it }
                when (drag) {
                    0 -> a = sq(e.x - left, 0.25f * w) * A_MAX
                    1 -> { d = sq(e.x - xA, 0.22f * w) * D_MAX; s = level(e.y) }
                    2 -> s = level(e.y)
                    3 -> r = sq(e.x - xS, 0.30f * w) * R_MAX
                }
                invalidate(); onChange?.invoke()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (drag >= 0) { drag = -1; invalidate(); onDone?.invoke() } }
        }
        return true
    }
}
