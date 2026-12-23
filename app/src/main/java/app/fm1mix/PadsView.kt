package app.fm1mix

/*
 * FM1 Mix, the pads' strip (a page of the bottom zone, next to the keyboard).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * The panel's 27 keys as drum-machine pads. Two rows of eight tall keys, numbered 1 to 16, are the 16 white keys of the
 * panel (F3 up to G5, in the keyboard's order), in four colours, one per group of four (red, orange, yellow, cream), as
 * the steps of a TR-808. Above them one band of eleven smaller grey keys, grouped 5 + 6, are the 11 black keys, each
 * with its note written on it. Each has a small LED (lit while the key is pressed, here or on the plugged FM-1) and a
 * rail under each band. A pad presses its key as a finger would on the keyboard, so on a firmware whose sequencer takes
 * its steps from the keys, the pads are the steps. The y position of the finger on a key gives the velocity (high:
 * soft, low: hard), as on the keys.
 */
class PadsView(ctx: Context) : View(ctx) {
    companion object {
        const val WHITE = 16
        const val BLACK = 11
        const val COUNT = WHITE + BLACK
        const val GROUP = 4
        const val PER_ROW = 8
        /** the matrix ids of the white keys (pads 1-16), then of the black keys, lowest first (14 = F3) */
        val WHITE_IDS = intArrayOf(14, 16, 18, 20, 21, 23, 25, 26, 28, 30, 32, 33, 35, 37, 38, 40)
        val BLACK_IDS = intArrayOf(15, 17, 19, 22, 24, 27, 29, 31, 34, 36, 39)
        /** the matrix id key [i] presses: 0..15 the white keys (pads 1-16), 16..26 the black ones */
        fun keyId(i: Int) = if (i < WHITE) WHITE_IDS[i] else BLACK_IDS[i - WHITE]
        /** the keys' colours by group of four: red, orange, yellow, cream (a TR-808's steps) */
        private val GROUP_COLOR = intArrayOf(0xFFD8392B.toInt(), 0xFFEE7A2A.toInt(), 0xFFF0C52E.toInt(), 0xFFF1E8D4.toInt())
        private const val BLACK_COLOR = 0xFF47484D.toInt()

        /** the key under (x, y) in a strip of [w] x [h] pixels, or -1; keys are laid out by [rect] */
        fun padAt(x: Float, y: Float, w: Float, h: Float, d: Float): Int {
            for (i in 0 until COUNT) {
                val r = rect(i, w, h, d)
                if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) return i
            }
            return -1
        }

        /** key [i]'s cell as (left, top, right, bottom): the band of black keys on top, then two rows of eight, a wider
         *  gap between the groups; the lower few dp of each white row hold its rail */
        fun perRow(w: Float, h: Float) = if (w > 2.6f * h) WHITE else PER_ROW

        fun rect(i: Int, w: Float, h: Float, d: Float): FloatArray {
            val side = 10f * d
            val gap = 5f * d
            val groupGap = 14f * d
            val top = 6f * d
            val blackH = minOf(34f * d, h * 0.22f)
            val bandGap = 8f * d
            if (i >= WHITE) {
                val j = i - WHITE
                val bg = 4f * d
                val bw = (w - 2 * side - bg * (BLACK - 2) - groupGap) / BLACK
                val g = if (j >= 5) 1 else 0
                val x = side + j * bw + (j - g) * bg + g * groupGap
                return floatArrayOf(x, top, x + bw, top + blackH)
            }
            val per = perRow(w, h)                     // 0.94: wide and low (on its side): the 16 on one row
            val col = i % per
            val row = i / per
            val inner = w - 2 * side - groupGap * (per / GROUP - 1) - gap * (per - (per / GROUP))
            val pw = inner / per
            val g = col / GROUP
            val x = side + col * pw + (col - g) * gap + g * groupGap
            val y0 = top + blackH + bandGap
            val ph = (h - y0 - 6f * d) / (WHITE / per)
            val y = y0 + row * ph
            return floatArrayOf(x, y, x + pw, y + ph)
        }
    }

    /** shown dimmed and untouchable when the machine is off */
    var powered = false
        set(v) { field = v; invalidate() }

    private val d = ctx.resources.displayMetrics.density
    private val held = BooleanArray(COUNT)
    private val touches = HashMap<Int, Int>()                // pointer id -> key
    private var far = 0L                                     // keys held on the plugged FM-1, by matrix id
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val r = RectF()

    /** what the plugged FM-1's panel holds (the same array as the panel's), to show its keys pressed on the pads too */
    fun far(v: IntArray) {
        val now = (v[0].toLong() and 0xFFFFFFFFL) or (v[1].toLong() shl 32)
        if (now != far) { far = now; invalidate() }
    }

    fun releaseAll() {
        for (p in touches.values.toList()) up(p)
        touches.clear()
        invalidate()
    }

    /** the panel's LEDs by matrix id (what the firmware lights: an active step stays lit, as on the keys) */
    private var leds = FloatArray(0)
    fun leds(l: FloatArray) {
        var changed = leds.size != l.size
        if (!changed) for (k in l.indices) if ((l[k] > 0.5f) != (leds[k] > 0.5f)) { changed = true; break }
        leds = l.copyOf()
        if (changed) postInvalidate()
    }

    private fun lit(i: Int) = held[i] || (far shr keyId(i)) and 1L != 0L
    private fun glow(i: Int) = leds.getOrElse(keyId(i)) { 0f } > 0.5f

    private fun shade(color: Int, f: Float): Int {
        val rr = (((color shr 16) and 255) * f).toInt().coerceIn(0, 255)
        val gg = (((color shr 8) and 255) * f).toInt().coerceIn(0, 255)
        val bb = ((color and 255) * f).toInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (rr shl 16) or (gg shl 8) or bb
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF2A2B2F.toInt())
        val w = width.toFloat(); val h = height.toFloat()
        val rail = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A3C41.toInt() }
        // a rail under the band of black keys; under each row of white keys, the grey strip with its numbers (0.60.0)
        val b0 = rect(WHITE, w, h, d); val b1 = rect(COUNT - 1, w, h, d)
        r.set(b0[0], b0[3] + 1f * d, b1[2], b0[3] + 4f * d); c.drawRect(r, rail)
        val stripH = 15f * d
        val stripPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val per = perRow(w, h)
        for (row in 0 until WHITE / per) {
            val q0 = rect(row * per, w, h, d); val q1 = rect(row * per + per - 1, w, h, d)
            val sy = q0[3] - stripH
            stripPaint.color = if (powered) 0xFF6B6E70.toInt() else 0xFF3A3C3E.toInt(); c.drawRect(q0[0] - 4f * d, sy, q1[2] + 4f * d, q0[3] - 1f * d, stripPaint)
            stripPaint.color = 0xFF8C8F91.toInt(); c.drawRect(q0[0] - 4f * d, sy, q1[2] + 4f * d, sy + 1.2f * d, stripPaint)
            stripPaint.color = 0xFF4C4E50.toInt(); c.drawRect(q0[0] - 4f * d, q0[3] - 2.2f * d, q1[2] + 4f * d, q0[3] - 1f * d, stripPaint)
        }
        for (i in 0 until COUNT) {
            val q = rect(i, w, h, d)
            val black = i >= WHITE
            val pressed = lit(i) && powered
            val on = pressed || (powered && glow(i))                // lit: pressed, or a step the firmware keeps on
            val col = if (black) BLACK_COLOR else GROUP_COLOR[(i / GROUP) % 4]
            val color = if (!powered) shade(col, 0.35f) else col
            val dy = if (pressed) 2f * d else 0f                  // the key goes down a little when pressed
            val top = q[1] + dy
            val bottom = (if (black) q[3] else q[3] - stripH - 3f * d) + dy
            // 808 style: square edges, flat colours, the LED's zone set back, the finger's zone raised
            fill.style = Paint.Style.FILL; fill.shader = null
            fill.color = 0xFF0A0A0B.toInt(); c.drawRect(q[0] - 1f * d, top - 1f * d, q[2] + 1f * d, bottom + 1.5f * d, fill)
            if (!pressed) { fill.color = 0x99000000.toInt(); c.drawRect(q[0] + 1f * d, top + 2.5f * d, q[2] + 1f * d, bottom + 3f * d, fill) }
            val ledH = (bottom - top) * (if (black) 0.40f else 0.26f)
            fill.color = shade(color, 0.70f); c.drawRect(q[0], top, q[2], bottom, fill)                       // the set-back body
            val fy = top + ledH
            fill.color = color; c.drawRect(q[0], fy, q[2], bottom, fill)                                      // the raised finger zone
            fill.color = shade(color, 1.45f); c.drawRect(q[0], fy, q[2], fy + 1.6f * d, fill)                // the lit step edge
            fill.color = shade(color, 0.65f); c.drawRect(q[0], fy + 1.6f * d, q[2], fy + 2.4f * d, fill)
            fill.color = shade(color, 0.60f); c.drawRect(q[0], bottom - 1.6f * d, q[2], bottom, fill)        // the bottom edge
            fill.color = shade(color, 1.18f); c.drawRect(q[0], fy, q[0] + 1.4f * d, bottom, fill)            // left flank
            fill.color = shade(color, 0.80f); c.drawRect(q[2] - 1.4f * d, fy, q[2], bottom, fill)            // right flank
            val cx = (q[0] + q[2]) / 2f; val cy = top + ledH / 2f                                              // the LED
            val rl = (if (black) 2.2f else 3.2f) * d
            if (on) { fill.color = 0x55FF4A3A; c.drawCircle(cx, cy, rl * 2f, fill) }
            fill.color = if (on) 0xFFFF4A3A.toInt() else 0xFF2B0F0D.toInt()
            c.drawCircle(cx, cy, rl, fill)
            // the number, on the grey strip under the row (white keys; the black keys carry no text)
            if (!black) {
                txt.textSize = 12f * d
                txt.color = if (powered) 0xFF16130F.toInt() else 0xFF2A2C2E.toInt()
                c.drawText((i + 1).toString(), cx, q[3] - 4.2f * d, txt)
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!powered) return true
        val w = width.toFloat(); val h = height.toFloat()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val k = e.actionIndex
                val pad = padAt(e.getX(k), e.getY(k), w, h, d)
                if (pad >= 0) down(e.getPointerId(k), pad, e.getY(k))
            }
            MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) {
                val id = e.getPointerId(k)
                val old = touches[id] ?: continue
                val pad = padAt(e.getX(k), e.getY(k), w, h, d)
                if (pad != old) {                            // the finger slid onto another key
                    up(old); touches.remove(id)
                    if (pad >= 0) down(id, pad, e.getY(k))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> touches.remove(e.getPointerId(e.actionIndex))?.let { up(it) }
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        invalidate()
        return true
    }

    private fun down(id: Int, pad: Int, y: Float) {
        touches[id] = pad
        held[pad] = true
        val q = rect(pad, width.toFloat(), height.toFloat(), d)
        val t = ((y - q[1]) / (q[3] - q[1])).coerceIn(0f, 1f)
        Native.keyVel(keyId(pad), Math.round(1f + 126f * t))
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun up(pad: Int) {
        held[pad] = false
        Native.key(keyId(pad), false)
    }
}
