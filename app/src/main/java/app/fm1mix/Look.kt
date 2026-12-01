package app.fm1mix

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader

/**
 * 0.60.0: the shared strokes of the panels' new look (purely aesthetic: what each panel shows, where, and its
 * colours do not change). Ticks around a knob, a column of lights (faders, EQ meters), a ribbed fader cap, and
 * a graduation beside a groove. All sizes are in the caller's units (dp * density, or the panel's reference units).
 */
object Look {
    private val rr = RectF()

    /** [n] ticks over [sweep] degrees starting at [from] (the knob's usual -135..135, drawn from the top) */
    fun ticks(c: Canvas, p: Paint, cx: Float, cy: Float, r0: Float, r1: Float, n: Int, color: Int, width: Float,
              from: Float = -135f, sweep: Float = 270f) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = width; p.color = color
        for (t in 0 until n) {
            val a = Math.toRadians((from + sweep * t / (n - 1).coerceAtLeast(1)).toDouble() - 90.0)
            val ca = Math.cos(a).toFloat(); val sa = Math.sin(a).toFloat()
            c.drawLine(cx + r0 * ca, cy + r0 * sa, cx + r1 * ca, cy + r1 * sa, p)
        }
    }

    /**
     * A column of [segs] small lights from [bot] up to [top]; the first [frac] of them lit. [on] is the lit colour;
     * [hot] (0 = none) the colour of the segments past [hotFrom] (0..1 of the column).
     */
    fun ledColumn(c: Canvas, p: Paint, cx: Float, top: Float, bot: Float, w: Float, segs: Int, frac: Float,
                  on: Int, off: Int, hot: Int = 0, hotFrom: Float = 1f, warm: Int = 0, warmFrom: Float = 1f) {
        p.style = Paint.Style.FILL
        val h = (bot - top) / segs
        for (k in 0 until segs) {
            val y1 = bot - k * h
            val mid = (k + 0.5f) / segs
            p.color = if (mid <= frac) (if (hot != 0 && mid > hotFrom) hot else if (warm != 0 && mid > warmFrom) warm else on) else off
            rr.set(cx - w / 2f, y1 - h + h * 0.18f, cx + w / 2f, y1 - h * 0.18f)
            c.drawRoundRect(rr, w * 0.22f, w * 0.22f, p)
        }
    }

    /** a fader cap: gradient body, a light top edge, three ribs, a bright centre line */
    fun cap(c: Canvas, p: Paint, cx: Float, cy: Float, w: Float, h: Float, d: Float, accent: Int = 0) {
        p.style = Paint.Style.FILL
        p.color = 0x66000000
        rr.set(cx - w / 2f, cy - h / 2f + 2f * d, cx + w / 2f, cy + h / 2f + 2f * d); c.drawRoundRect(rr, 4f * d, 4f * d, p)
        p.color = 0xFFFFFFFF.toInt()                  // (a paint's alpha scales its shader: the shadow's faint colour would leave the cap faint)
        p.shader = LinearGradient(0f, cy - h / 2f, 0f, cy + h / 2f, 0xFF6A6C72.toInt(), 0xFF3E4046.toInt(), Shader.TileMode.CLAMP)
        rr.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f); c.drawRoundRect(rr, 4f * d, 4f * d, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0xFF1A1B1E.toInt()
        c.drawRoundRect(rr, 4f * d, 4f * d, p)
        p.strokeCap = Paint.Cap.ROUND
        p.color = 0x55FFFFFF; p.strokeWidth = 1f * d
        c.drawLine(cx - w / 2f + 4f * d, cy - h / 2f + 1.5f * d, cx + w / 2f - 4f * d, cy - h / 2f + 1.5f * d, p)
        p.color = 0xFF202124.toInt(); p.strokeWidth = 1.1f * d
        for (o in intArrayOf(-4, 0, 4)) if (o != 0) c.drawLine(cx - w / 2f + 5f * d, cy + o * d * h / 18f / d, cx + w / 2f - 5f * d, cy + o * d * h / 18f / d, p)
        p.color = if (accent != 0) accent else 0xFFEDE9E0.toInt(); p.strokeWidth = 1.6f * d
        c.drawLine(cx - w / 2f + 5f * d, cy, cx + w / 2f - 5f * d, cy, p)
        p.style = Paint.Style.FILL
    }

    /** graduation to the right of a groove: [n]+1 marks, longer every fifth */
    fun graduation(c: Canvas, p: Paint, x: Float, top: Float, bot: Float, n: Int, d: Float) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.BUTT
        for (t in 0..n) {
            val y = top + (bot - top) * t / n
            val big = t % 5 == 0
            p.color = if (big) 0xFF8A8C92.toInt() else 0xFF5A5C62.toInt()
            p.strokeWidth = (if (big) 1.4f else 1f) * d
            c.drawLine(x, y, x + (if (big) 6f else 3.5f) * d, y, p)
        }
        p.style = Paint.Style.FILL
    }
}
