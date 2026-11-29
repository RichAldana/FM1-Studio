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
 * Sixteen drum-machine pads, numbered 1 to 16 in four groups of four (1-4, 5-8, 9-12, 13-16), in two rows of eight.
 * A pad presses one of the panel's keys as a finger would on the keyboard: pad n presses the key `base + n - 1`
 * (matrix ids, 14 = the lowest F3 key; [base] is a setting). So on a firmware whose sequencer takes its steps from the
 * keys, the pads are the steps. Drawn as the steps of a TR-808: tall keys in four colours, one per group of four (red,
 * orange, yellow, cream), a small LED on top (lit while the pad is pressed, here or on the plugged FM-1), the number
 * under each key and a rail under each row.
 * The y position of the finger on a pad gives the velocity (high on the pad: soft, low: hard), as on the keys.
 */
class PadsView(ctx: Context) : View(ctx) {
    companion object {
        const val COUNT = 16
        const val GROUP = 4
        const val PER_ROW = 8
        const val FIRST_KEY = 14
        const val LAST_KEY = 40
        /** under the key: its number, then the rail (dp) */
        const val LABEL_DP = 26f
        /** the label's height in a cell [cellH] pixels high: [LABEL_DP], less in a short strip so the key stays tall */
        fun labelOf(cellH: Float, d: Float) = minOf(LABEL_DP * d, cellH * 0.38f)
        /** the keys' colours by group of four: red, orange, yellow, cream (a TR-808's steps) */
        private val GROUP_COLOR = intArrayOf(0xFFD8392B.toInt(), 0xFFEE7A2A.toInt(), 0xFFF0C52E.toInt(), 0xFFF1E8D4.toInt())

        /** the pad under (x, y) in a strip of [w] x [h] pixels, or -1; pads are laid out by [rect] */
        fun padAt(x: Float, y: Float, w: Float, h: Float, d: Float): Int {
            for (i in 0 until COUNT) {
                val r = rect(i, w, h, d)
                if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) return i
            }
            return -1
        }

        /** pad [i]'s cell as (left, top, right, bottom): two rows of eight, a wider gap between the groups of four; the key is
         *  its upper part, the number and the rail the lower [LABEL_DP] */
        fun rect(i: Int, w: Float, h: Float, d: Float): FloatArray {
            val side = 10f * d
            val gap = 5f * d
            val groupGap = 14f * d
            val col = i % PER_ROW
            val row = i / PER_ROW
            val inner = w - 2 * side - groupGap * (PER_ROW / GROUP - 1) - gap * (PER_ROW - (PER_ROW / GROUP))
            val pw = inner / PER_ROW
            val g = col / GROUP
            val x = side + col * pw + (col - g) * gap + g * groupGap
            val top = 6f * d
            val ph = (h - top - 8f * d - gap) / 2f
            val y = top + row * (ph + gap)
            return floatArrayOf(x, y, x + pw, y + ph)
        }
    }

    /** the first matrix key id the pads press (a setting) */
    var base = FIRST_KEY
        set(v) { field = v.coerceIn(FIRST_KEY, LAST_KEY - COUNT + 1); invalidate() }
    /** shown dimmed and untouchable when the machine is off */
    var powered = false
        set(v) { field = v; invalidate() }

    private val d = ctx.resources.displayMetrics.density
    private val held = BooleanArray(COUNT)
    private val touches = HashMap<Int, Int>()                // pointer id -> pad
    private var far = 0L                                     // keys held on the plugged FM-1, by matrix id
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    private val r = RectF()

    /** what the plugged FM-1's panel holds (the same array as the panel's), to show its keys pressed on the pads too */
    fun far(v: IntArray) {
        far = (v[0].toLong() and 0xFFFFFFFFL) or (v[1].toLong() shl 32)
        invalidate()
    }

    fun releaseAll() {
        for (p in touches.values.toList()) up(p)
        touches.clear()
        invalidate()
    }

    private fun lit(i: Int) = held[i] || (far shr (base + i)) and 1L != 0L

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
        for (row in 0..1) {                                   // the rail under each row
            val q0 = rect(row * PER_ROW, w, h, d); val q1 = rect(row * PER_ROW + PER_ROW - 1, w, h, d)
            r.set(q0[0], q0[3] - 6f * d, q1[2], q0[3] - 2f * d)
            c.drawRoundRect(r, 2f * d, 2f * d, rail)
        }
        for (i in 0 until COUNT) {
            val q = rect(i, w, h, d)
            val labelH = labelOf(q[3] - q[1], d)
            val on = lit(i)
            val base = GROUP_COLOR[(i / GROUP) % 4]
            val color = if (!powered) shade(base, 0.35f) else base
            val dy = if (on && powered) 2f * d else 0f           // the key goes down a little when pressed
            val top = q[1] + dy; val bottom = q[3] - labelH + dy
            r.set(q[0], top, q[2], bottom)
            fill.style = Paint.Style.FILL
            if (!(on && powered)) { fill.shader = null; fill.color = 0xFF0B0B0C.toInt(); c.drawRoundRect(r.left, r.top + 3f * d, r.right, r.bottom + 3f * d, 3f * d, 3f * d, fill) }   // its edge, under it
            fill.shader = android.graphics.LinearGradient(0f, top, 0f, bottom, shade(color, if (on && powered) 1.18f else 1.08f), shade(color, 0.82f), android.graphics.Shader.TileMode.CLAMP)
            c.drawRoundRect(r, 3f * d, 3f * d, fill)
            fill.shader = null
            val cx = r.centerX(); val cy = r.top + 7f * d        // the LED
            if (on && powered) { fill.color = 0x55FF4A3A; c.drawCircle(cx, cy, 7f * d, fill) }
            fill.color = if (on && powered) 0xFFFF4A3A.toInt() else 0xFF3A1614.toInt()
            c.drawCircle(cx, cy, 3.5f * d, fill)
            txt.textSize = minOf(q[2] - q[0], 24f * d) * 0.55f
            txt.color = if (powered) 0xFFF3E9DA.toInt() else 0xFF6A6863.toInt()
            c.drawText((i + 1).toString(), (q[0] + q[2]) / 2f, q[3] - labelH * 0.32f, txt)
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
                if (pad != old) {                            // the finger slid onto another pad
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
        val t = ((y - q[1]) / (q[3] - labelOf(q[3] - q[1], d) - q[1])).coerceIn(0f, 1f)   // along the key, not its number
        Native.keyVel(base + pad, Math.round(1f + 126f * t))
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun up(pad: Int) {
        held[pad] = false
        Native.key(base + pad, false)
    }
}
