package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * The mixer on a desk: a strip each for the emulated FM-1, the real one, the loops, the web radio (only when that function is on) and the master. Each has its three EQ knobs
 * (low, mid, high, ±12 dB: drag up or down, a double tap back to 0), a fader (0 to 150 %, a double tap back to
 * 100 %), and a meter with a clip light (red for a second and a half when it would clip; on the master, the
 * limiter's work). Moves go out at once through [onVol] and [onEq]; the activity keeps them per firmware. The strip's
 * name is its on/off button ([onMute]): off, the strip is silent and drawn dim, its fader and EQ kept.
 * The loops' strip (strip 3, drawn third, before the master) is a slim one: on/off, fader, meter and (0.58.6) its
 * own EQ, smaller knobs, a master of the loops after each loop's EQ (each loop has its volume in its settings).
 */
class MixerView(ctx: Context) : View(ctx) {
    var onVol: ((strip: Int, pct: Int) -> Unit)? = null
    var onEq: ((strip: Int, band: Int, db: Int) -> Unit)? = null
    var onMute: ((strip: Int, off: Boolean) -> Unit)? = null
    /** the strips turned off */
    val off = BooleanArray(5)
    val vol = intArrayOf(100, 100, 100, 100, 100)
    /** [strip * 3 + band], dB (strip 3: the loops) */
    val eq = IntArray(15)
    /** the limiter's reduction now, dB (≤ 0) */
    var limiterDb = 0f
        set(v) { if (v != field) { field = v; invalidate() } }

    private val names = arrayOf(tr("ÉMULÉ", "EMULATED"), "FM-1", "MASTER", tr("BOUCLES", "LOOPS"), tr("RADIO", "RADIO"))
    private val level = FloatArray(5)
    private val clipAt = LongArray(5)
    /** the web radio's strip is there (the function is on): drawn after the loops, slim like them */
    var radioOn = false
        set(v) { if (v != field) { field = v; invalidate() } }
    /** the strips left to right, and their widths (the loops' and the radio's slim) */
    private val order get() = if (radioOn) intArrayOf(0, 1, 3, 4, 2) else intArrayOf(0, 1, 3, 2)
    private val weight = floatArrayOf(1f, 1f, 1f, 0.7f, 0.7f)      // by strip
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val amber = 0xFFF29B38.toInt()

    private class Grab(val strip: Int, val band: Int, var y: Float, val start: Int)   // band -1: the fader
    private val grabs = SparseArray<Grab>()
    private val lastTap = LongArray(32)

    /** the peaks since the last refresh (1 = full scale; above, it would clip) */
    fun levels(emu: Float, ext: Float, out: Float, loops: Float, radio: Float = 0f) {
        val now = System.currentTimeMillis()
        val v = floatArrayOf(emu, ext, out, loops, radio)
        var moved = false
        for (i in 0 until 5) {
            var l = max(v[i], level[i] * 0.86f)
            if (l < 0.0005f) l = 0f
            if (l != level[i]) { level[i] = l; moved = true }
            if (v[i] >= 0.999f) { clipAt[i] = now; moved = true }
        }
        // (0.99: nothing drawn again while every meter is at rest, or the mixer not on the screen)
        if (moved && isShown) invalidate()
    }

    fun set(volumes: IntArray, eqDb: IntArray, muted: BooleanArray) {
        System.arraycopy(volumes, 0, vol, 0, minOf(5, volumes.size))
        System.arraycopy(muted, 0, off, 0, minOf(5, muted.size))
        System.arraycopy(eqDb, 0, eq, 0, minOf(15, eqDb.size))
        invalidate()
    }

    // geometry, per strip
    private fun unit() = width / order.sumOf { weight[it].toDouble() }.toFloat()
    private fun sw(s: Int) = unit() * weight[s]
    private fun x0(s: Int): Float { var x = 0f; for (o in order) { if (o == s) return x; x += sw(o) }; return x }
    private fun stripAt(x: Float): Int { var a = 0f; for (o in order) { a += sw(o); if (x < a) return o }; return order.last() }
    /** the slim strip: the loops (its fader and meter where they were; its EQ knobs smaller) */
    private fun slim(s: Int) = s == 3 || s == 4
    private fun hasEq(s: Int) = !slim(s)
    /** 0.94: wide and low (the phone on its side): in each strip the EQ knobs on one row on the left, the fader
     *  and the meter on the right, as tall as the strip */
    private fun wide() = width > 2.6f * height
    private fun knobY() = if (wide()) (30f * d + height - 22f * d) / 2f - 6f * d else 50f * d
    private fun knobR(s: Int = 0) = (if (wide()) min(min(sw(0) * 0.6f / 9f, 15f * d), (height - 70f * d) / 3f) else min(sw(0) / 9f, 15f * d)) * (if (slim(s)) 0.68f else 1f)
    private fun knobX(s: Int, b: Int) = x0(s) + sw(s) * (if (wide()) 0.12f + 0.19f * b else if (slim(s)) 0.19f + 0.31f * b else 0.2f + 0.3f * b)
    private fun faderTop() = if (wide()) 40f * d else knobY() + knobR() + 34f * d
    private fun faderBot() = height - 26f * d
    private fun faderX(s: Int) = x0(s) + sw(s) * (if (wide()) 0.7f else if (hasEq(s)) 0.40f else 0.36f)
    private fun meterX(s: Int) = x0(s) + sw(s) * (if (wide()) 0.88f else if (hasEq(s)) 0.64f else 0.78f)
    private fun volY(pct: Int) = faderBot() - (faderBot() - faderTop()) * pct / 150f

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF2B2D31.toInt())
        val now = System.currentTimeMillis()
        for (s in order) {
            val x0 = x0(s)
            val sw = sw(s)
            if (x0 > 0f) { p.color = 0xFF222327.toInt(); c.drawRect(x0 - 1f * d, 8f * d, x0 + 1f * d, height - 8f * d, p) }
            // the name: the strip's on/off button, a light on its left
            p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 12f * d
            if (p.measureText(names[s]) + 30f * d > sw - 4f * d) p.textSize = 10.5f * d
            val tw = p.measureText(names[s])
            val bw = minOf(tw + 30f * d, sw - 2f * d)
            val bx = x0 + sw / 2f - bw / 2f
            r.set(bx, 4f * d, bx + bw, 24f * d)
            p.style = Paint.Style.FILL
            p.color = if (off[s]) 0xFF4A2326.toInt() else 0xFF1F2023.toInt()
            c.drawRoundRect(r, 10f * d, 10f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d
            p.color = if (off[s]) 0xFFE5534B.toInt() else 0xFF45474D.toInt()
            c.drawRoundRect(r, 10f * d, 10f * d, p)
            p.style = Paint.Style.FILL
            p.color = if (off[s]) 0xFF6B3236.toInt() else 0xFF62D36E.toInt()
            c.drawCircle(bx + 10f * d, 14f * d, 3.5f * d, p)
            p.color = if (off[s]) 0xFFE5534B.toInt() else if (s == 2) amber else if (s == 3) 0xFF9FD8A6.toInt() else if (s == 4) 0xFF9FC4E8.toInt() else 0xFFD9D6CE.toInt()
            c.drawText(names[s], minOf(bx + 17f * d + tw / 2f, bx + bw - 6f * d - tw / 2f), 18.5f * d, p)
            // EQ knobs (the loops': smaller, in the same room)
            if (s != 4) for (b in 0 until 3) {                          // (0.62.2: the radio has no EQ)
                val cx = knobX(s, b)
                val cy = knobY()
                val kr = knobR(s)
                val ring = if (slim(s)) 3f * d else 4f * d
                val db = eq[s * 3 + b]
                if (!slim(s)) Look.ticks(c, p, cx, cy, kr + ring + 1f * d, kr + ring + 3.5f * d, 11, if (db != 0) amber else 0xFF6B6D72.toInt(), 1.2f * d)   // (0.62: closer, none on the slim strips: they overlapped)
                p.style = Paint.Style.FILL; p.color = 0x66000000
                c.drawCircle(cx + 0.8f * d, cy + 2f * d, kr + 1f * d, p)
                p.color = 0xFF2C2D31.toInt(); c.drawCircle(cx, cy, kr + 1.5f * d, p)
                p.color = 0xFF1A1B1E.toInt()
                c.drawCircle(cx, cy, kr, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 3f * d; p.strokeCap = Paint.Cap.ROUND
                r.set(cx - kr - ring, cy - kr - ring, cx + kr + ring, cy + kr + ring)
                p.color = 0xFF3E4045.toInt(); c.drawArc(r, 135f, 270f, false, p)
                if (db != 0) { p.color = amber; c.drawArc(r, 270f, 135f * db / 12f, false, p) }
                val a = Math.toRadians(-90.0 + 135.0 * db / 12.0)
                p.color = 0xFFEDE9E0.toInt()
                c.drawLine(cx, cy, cx + (kr * 0.8f * Math.cos(a)).toFloat(), cy + (kr * 0.8f * Math.sin(a)).toFloat(), p)
                p.style = Paint.Style.FILL; p.typeface = Typeface.DEFAULT; p.textSize = (if (slim(s)) 9f else 10f) * d
                p.color = if (db != 0) amber else 0xFF8E8C87.toInt()
                c.drawText(if (db == 0) tr("GMA", "LMH")[b].toString() else (if (db > 0) "+$db" else "$db"), cx, cy + kr + 16f * d, p)
            }
            // the fader
            val ft = faderTop()
            val fb = faderBot()
            val fx = faderX(s)
            p.color = 0xFF121316.toInt()                                   // (0.62: the groove of the Faders panel)
            r.set(fx - 4f * d, ft, fx + 4f * d, fb); c.drawRoundRect(r, 3f * d, 3f * d, p)
            val unity = volY(100)
            val ty = volY(vol[s])
            Look.ledColumn(c, p, fx, ft + 2f * d, fb - 2f * d, 4.4f * d, 28, (fb - ty) / (fb - ft), amber, 0xFF26272B.toInt(), hot = 0xFFE5534B.toInt(), hotFrom = 100f / 150f + 0.12f)
            Look.graduation(c, p, fx + 8f * d, ft, fb, 10, d)
            p.color = 0xFF8E8C87.toInt(); p.style = Paint.Style.FILL
            c.drawRect(fx - 14f * d, unity - 0.75f * d, fx - 8f * d, unity + 0.75f * d, p)
            Look.cap(c, p, fx, ty, 30f * d, 18f * d, d, 0)
            // the meter: -48 .. 0 dBFS, its clip light above it
            val mx = meterX(s)
            val lv = level[s]
            val db = if (lv <= 1e-5f) -96f else 20f * log10(lv)
            val f = ((db + 48f) / 48f).coerceIn(0f, 1f)
            Look.ledColumn(c, p, mx, ft, fb, 6f * d, 24, f, 0xFF62D36E.toInt(), 0xFF26272B.toInt(), warm = 0xFFE8C547.toInt(), warmFrom = 42f / 48f)
            val clip = now - clipAt[s] < 1500
            p.color = if (clip) 0xFFE5534B.toInt() else 0xFF3A2224.toInt()
            c.drawCircle(mx, ft - 9f * d, 4f * d, p)
            // the value, and on the master the limiter
            p.textSize = 11f * d; p.color = 0xFFB8B5AE.toInt()
            c.drawText("${vol[s]} %", x0 + sw / 2f, height - 8f * d, p)
            if (s == 2 && limiterDb < -0.5f) {
                p.color = amber; p.textAlign = Paint.Align.LEFT; p.textSize = 10f * d
                c.drawText("LIM %.0f".format(limiterDb), mx + 8f * d, ft - 5f * d, p)
            }
            if (off[s]) {                                   // off: the strip under a veil
                p.color = 0x992B2D31.toInt()
                c.drawRect(x0, 27f * d, x0 + sw, height.toFloat(), p)
            }
        }
        if (clipAt.any { now - it < 1500 }) postInvalidateDelayed(250)
    }

    /** what a touch at x, y takes: an EQ knob (strip, band) or the strip's fader (band -1) */
    private fun hit(x: Float, y: Float): Pair<Int, Int> {
        val s = stripAt(x)
        if (wide()) {
            if (s != 4 && x < x0(s) + sw(s) * 0.58f) return Pair(s, ((x - x0(s)) / (sw(s) * 0.58f) * 3f).toInt().coerceIn(0, 2))
            return Pair(s, -1)
        }
        if (s != 4 && y < faderTop() - 14f * d) {          // (the radio has no EQ knobs: all of its strip is its fader)
            val b = ((x - x0(s)) / sw(s) * 3f).toInt().coerceIn(0, 2)
            return Pair(s, b)
        }
        return Pair(s, -1)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                if (e.getY(i) < 27f * d) {                          // the name: on / off
                    val s = stripAt(e.getX(i))
                    off[s] = !off[s]
                    onMute?.invoke(s, off[s])
                    invalidate()
                    return true
                }
                val (s, b) = hit(e.getX(i), e.getY(i))
                val key = s * 4 + b + 1
                val now = System.currentTimeMillis()
                if (now - lastTap[key] < 300) {                     // a double tap: back to the middle
                    if (b < 0) { vol[s] = 100; onVol?.invoke(s, 100) } else { eq[s * 3 + b] = 0; onEq?.invoke(s, b, 0) }
                    invalidate()
                }
                lastTap[key] = now
                grabs.put(e.getPointerId(i), Grab(s, b, e.getY(i), if (b < 0) vol[s] else eq[s * 3 + b]))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) {
                val g = grabs.get(e.getPointerId(i)) ?: continue
                val dy = g.y - e.getY(i)
                if (g.band < 0) {
                    val v = (g.start + dy / (faderBot() - faderTop()) * 150f).toInt().coerceIn(0, 150)
                    if (v != vol[g.strip]) { vol[g.strip] = v; onVol?.invoke(g.strip, v); invalidate() }
                } else {
                    val v = (g.start + dy / (70f * d) * 12f).toInt().coerceIn(-12, 12)
                    val k = g.strip * 3 + g.band
                    if (v != eq[k]) { eq[k] = v; onEq?.invoke(g.strip, g.band, v); invalidate() }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> grabs.remove(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> grabs.clear()
        }
        return true
    }
}
