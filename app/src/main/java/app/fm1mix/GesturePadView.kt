/*
 * FM1 Mix: the pad over a scene (0.76): a part's effect played with a finger while the scene plays, the gesture kept
 * (ScenesActivity records it, the scene player plays it back at each pass). Its two axes are the effect's (FxCatalog).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

class GesturePadView(ctx: Context) : View(ctx) {
    var xLabel = ""
    var yLabel = ""
    /** what was recorded (drawn as a trace) */
    var trace: List<Scenes.Pt> = emptyList()
        set(v) { field = v; invalidate() }
    /** the last take kept (drawn faint under the one being played) */
    var ghost: List<Scenes.Pt> = emptyList()
        set(v) { field = v; invalidate() }
    /** the loop being recorded: where the part starts in it (0..1), where it plays now (0..1, -1: not playing) */
    var regionStart = 0f
    var regionPos = -1f
        set(v) { field = v; invalidate() }
    /** the part's progress 0..1 while it records, -1 outside it */
    var progress = -1f
        set(v) { field = v; invalidate() }
    var recording = false
        set(v) { field = v; invalidate() }
    /** the finger: x, y in 0..1 (y from the bottom), down or lifted */
    var onFinger: ((x: Float, y: Float, down: Boolean) -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pad = RectF()
    private var fx = -1f; private var fy = -1f

    override fun onMeasure(w: Int, h: Int) {
        val size = MeasureSpec.getSize(w)
        setMeasuredDimension(size, (size * 0.9f).toInt())
    }

    override fun onDraw(c: Canvas) {
        pad.set(8f * d, 8f * d, width - 8f * d, height - 30f * d)
        p.style = Paint.Style.FILL; p.color = 0xFF1D2026.toInt()
        c.drawRoundRect(pad, 14f * d, 14f * d, p)
        p.color = 0xFF272B33.toInt(); p.strokeWidth = 1f * d
        for (k in 1 until 4) {
            val x = pad.left + pad.width() * k / 4f; val y = pad.top + pad.height() * k / 4f
            c.drawLine(x, pad.top, x, pad.bottom, p); c.drawLine(pad.left, y, pad.right, y, p)
        }
        // the last take (faint), then the one being played
        fun stroke(pts: List<Scenes.Pt>, color: Int, width: Float) {
            if (pts.isEmpty()) return
            val path = Path(); var on = false
            for (q in pts) {
                val x = pad.left + q.x * pad.width(); val y = pad.bottom - q.y * pad.height()
                if (q.down) { if (on) path.lineTo(x, y) else path.moveTo(x, y); on = true } else on = false
            }
            p.style = Paint.Style.STROKE; p.strokeWidth = width * d; p.strokeJoin = Paint.Join.ROUND; p.color = color
            c.drawPath(path, p); p.style = Paint.Style.FILL
        }
        stroke(ghost, 0x8CF2A93B.toInt(), 2.5f)
        stroke(trace, if (recording) 0xFFE5617D.toInt() else 0xCCF2A93B.toInt(), 3f)
        // the finger
        if (fx >= 0f) {
            p.color = if (recording && progress >= 0f) 0xFFE5617D.toInt() else 0xFFF2A93B.toInt()
            c.drawCircle(pad.left + fx * pad.width(), pad.bottom - fy * pad.height(), 16f * d, p)
        }
        // the axes' names, the part's progress
        p.color = 0xFF9AA0AA.toInt(); p.textSize = 12f * d
        c.drawText(xLabel, pad.left + 6f * d, height - 12f * d, p)
        c.save(); c.rotate(-90f, pad.left + 18f * d, pad.bottom - 8f * d); c.drawText(yLabel, pad.left + 18f * d, pad.bottom - 8f * d, p); c.restore()
        if (regionPos >= 0f) {
            // the loop: the bar before the part (grey), the part (dark red, filled red as it plays), where it is
            val t0 = pad.top - 7f * d; val t1 = pad.top - 2f * d
            val xs = pad.left + pad.width() * regionStart
            p.color = 0xFF333944.toInt(); c.drawRect(pad.left, t0, xs, t1, p)
            p.color = 0xFF4A2A33.toInt(); c.drawRect(xs, t0, pad.right, t1, p)
            val xp = pad.left + pad.width() * regionPos.coerceIn(0f, 1f)
            if (xp > xs) { p.color = 0xFFE5617D.toInt(); c.drawRect(xs, t0, xp, t1, p) }
            p.color = 0xFFE9E6DF.toInt(); c.drawRect(xp - 1f * d, t0 - 3f * d, xp + 1f * d, t1 + 3f * d, p)
        } else if (progress >= 0f) {
            p.color = 0xFF333944.toInt(); c.drawRect(pad.left, pad.top - 6f * d, pad.right, pad.top - 2f * d, p)
            p.color = 0xFFE5617D.toInt(); c.drawRect(pad.left, pad.top - 6f * d, pad.left + pad.width() * progress.coerceIn(0f, 1f), pad.top - 2f * d, p)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (pad.isEmpty) return true
        val x = ((e.x - pad.left) / pad.width()).coerceIn(0f, 1f)
        val y = ((pad.bottom - e.y) / pad.height()).coerceIn(0f, 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> { parent?.requestDisallowInterceptTouchEvent(true); fx = x; fy = y; onFinger?.invoke(x, y, true) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { fx = -1f; onFinger?.invoke(x, y, false) }
        }
        invalidate()
        return true
    }
}
