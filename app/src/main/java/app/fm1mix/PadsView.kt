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
 * keys, the pads are the steps. The first pad of each group is lit in amber, as the beats on a drum machine.
 * The y position of the finger on a pad gives the velocity (high on the pad: soft, low: hard), as on the keys.
 */
class PadsView(ctx: Context) : View(ctx) {
    companion object {
        const val COUNT = 16
        const val GROUP = 4
        const val PER_ROW = 8
        const val FIRST_KEY = 14
        const val LAST_KEY = 40

        /** the pad under (x, y) in a strip of [w] x [h] pixels, or -1; pads are laid out by [rect] */
        fun padAt(x: Float, y: Float, w: Float, h: Float, d: Float): Int {
            for (i in 0 until COUNT) {
                val r = rect(i, w, h, d)
                if (x >= r[0] && x < r[2] && y >= r[1] && y < r[3]) return i
            }
            return -1
        }

        /** pad [i]'s rectangle as (left, top, right, bottom): two rows of eight, a wider gap between the groups of four */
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

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF3A3C41.toInt())
        for (i in 0 until COUNT) {
            val q = rect(i, width.toFloat(), height.toFloat(), d)
            r.set(q[0], q[1], q[2], q[3])
            val beat = i % GROUP == 0
            val on = lit(i)
            val group = (i / GROUP) % 2
            val face = when {
                !powered -> 0xFF2A2B2F.toInt()
                on -> if (beat) 0xFFF8B35E.toInt() else 0xFFE7E1D4.toInt()
                group == 0 -> 0xFF2E3034.toInt()
                else -> 0xFF35373C.toInt()
            }
            fill.style = Paint.Style.FILL; fill.color = face
            c.drawRoundRect(r, 8f * d, 8f * d, fill)
            fill.style = Paint.Style.STROKE; fill.strokeWidth = 1.6f * d
            fill.color = if (beat && powered) 0xFFF29B38.toInt() else 0xFF4B4D53.toInt()
            c.drawRoundRect(r, 8f * d, 8f * d, fill)
            txt.textSize = minOf(r.height() * 0.42f, 20f * d)
            txt.color = when {
                on -> 0xFF1E1F22.toInt()
                beat && powered -> 0xFFF29B38.toInt()
                else -> 0xFF8E8C87.toInt()
            }
            c.drawText((i + 1).toString(), r.centerX(), r.centerY() + txt.textSize * 0.35f, txt)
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
        val t = ((y - q[1]) / (q[3] - q[1])).coerceIn(0f, 1f)
        Native.keyVel(base + pad, Math.round(1f + 126f * t))
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private fun up(pad: Int) {
        held[pad] = false
        Native.key(base + pad, false)
    }
}
