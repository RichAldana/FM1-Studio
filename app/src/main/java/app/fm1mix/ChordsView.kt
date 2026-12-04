package app.fm1mix

/*
 * FM1 Mix, the chords panels (pages of the bottom zone): seven chord buttons, four chips, and the directions that
 * change the chord. Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

/**
 * Two ways to try the same idea (the engine is [Chords]):
 *  - [joystick] = true: the seven buttons on the left, an eight-way stick on the right; hold a button with one finger
 *    and push the stick with another.
 *  - [joystick] = false: no stick; slide the finger from where it touched the button, in one of eight directions.
 * Above the buttons, four chips: key (tap a side: a semitone; hold: the scale), progression (a guide on the buttons),
 * octave (tap a side), mode (full, strum, lead). The notes go to the firmware as MIDI notes ([send]).
 */
class ChordsView(ctx: Context, private val joystick: Boolean, private val st: ChordState) : View(ctx) {
    /** raw MIDI bytes toward the emulated firmware */
    var send: (ByteArray) -> Unit = {}
    /** the state changed (the chips): the screen saves it */
    var onChange: () -> Unit = {}
    var onPickScale: () -> Unit = {}
    var onPickProg: () -> Unit = {}

    var powered = false
        set(v) { field = v; if (!v) releaseAll(); invalidate() }

    private val d = ctx.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val counts = IntArray(128)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val r = RectF()

    private class Held(val degree: Int, val sx: Float, val sy: Float) {
        var dir = -1
        var notes = IntArray(0)
        var name = ""
        var alive = true
    }
    private class JoyTouch
    private class ChipTouch(val i: Int, val x: Float, val longRun: Runnable?)

    private val touches = HashMap<Int, Any>()
    private var joyDir = -1
    private var joyDx = 0f
    private var joyDy = 0f

    // ------------------------------------------------------------------ layout

    private val chipRect = Array(4) { RectF() }
    private val keyRect = Array(7) { RectF() }
    private var jcx = 0f; private var jcy = 0f; private var jR = 0f

    /** the buttons: 2 4 6 on top, 1 3 5 7 below (degrees 1, 3, 5 on top; 0, 2, 4, 6 below) */
    private val TOP = intArrayOf(1, 3, 5)
    private val BOTTOM = intArrayOf(0, 2, 4, 6)

    private fun layout() {
        val w = width.toFloat(); val h = height.toFloat()
        val m = 8f * d
        val gap = 6f * d
        val rw = if (joystick) minOf(h - 2 * m, w * 0.32f) else 0f
        val right = if (joystick) w - rw - 2 * m else w - m
        if (joystick) { jR = rw / 2f; jcx = w - m - jR; jcy = h / 2f }
        val chipH = minOf(42f * d, h * 0.24f)
        val cw = (right - m - 3 * gap) / 4f
        for (i in 0..3) chipRect[i].set(m + i * (cw + gap), m, m + i * (cw + gap) + cw, m + chipH)
        val y0 = m + chipH + gap
        val ah = h - m - y0
        val topH = (ah - gap) * 0.38f
        val botH = ah - gap - topH
        val tw = (right - m - 2 * gap) / 3f
        for ((k, deg) in TOP.withIndex()) keyRect[deg].set(m + k * (tw + gap), y0, m + k * (tw + gap) + tw, y0 + topH)
        val bw = (right - m - 3 * gap) / 4f
        for ((k, deg) in BOTTOM.withIndex()) keyRect[deg].set(m + k * (bw + gap), y0 + topH + gap, m + k * (bw + gap) + bw, y0 + topH + gap + botH)
    }

    // ------------------------------------------------------------------ notes out

    private fun noteOn(n: Int) {
        if (counts[n]++ == 0) send(byteArrayOf((0x90 or st.channel).toByte(), n.toByte(), st.vel.coerceIn(1, 127).toByte()))
    }
    private fun noteOff(n: Int) {
        if (counts[n] > 0 && --counts[n] == 0) send(byteArrayOf((0x80 or st.channel).toByte(), n.toByte(), 0))
    }

    /** the chord [h] sounds now: the notes that stop stop, the new ones start (in strum, the first time, one after the other) */
    private fun sound(h: Held, first: Boolean) {
        val b = Chords.build(st, h.degree, h.dir)
        h.name = b.name
        handler.removeCallbacksAndMessages(h)
        val now = b.notes.toSet()
        for (n in h.notes) if (n !in now) noteOff(n)
        val keep = h.notes.filter { it in now }.toMutableList()
        val gapMs = if (first && st.mode == 1 && b.notes.size > 1) st.strumMs else 0
        for ((i, n) in b.notes.withIndex()) {
            if (n in keep) continue
            if (gapMs == 0 || i == 0) { noteOn(n); keep.add(n) }
            else handler.postAtTime({ if (h.alive) { noteOn(n); h.notes = h.notes + n } }, h, SystemClock.uptimeMillis() + i.toLong() * gapMs)
        }
        h.notes = keep.toIntArray()
    }

    private fun release(h: Held) {
        h.alive = false
        handler.removeCallbacksAndMessages(h)
        for (n in h.notes) noteOff(n)
        h.notes = IntArray(0)
    }

    fun releaseAll() {
        for (t in touches.values.toList()) if (t is Held) release(t) else if (t is ChipTouch) t.longRun?.let { handler.removeCallbacks(it) }
        touches.clear()
        joyDir = -1; joyDx = 0f; joyDy = 0f
        for (n in 0..127) if (counts[n] > 0) { counts[n] = 0; send(byteArrayOf((0x80 or st.channel).toByte(), n.toByte(), 0)) }
        invalidate()
    }

    override fun onDetachedFromWindow() { releaseAll(); super.onDetachedFromWindow() }

    // ------------------------------------------------------------------ drawing

    private fun shade(color: Int, f: Float): Int {
        val rr = (((color shr 16) and 255) * f).toInt().coerceIn(0, 255)
        val gg = (((color shr 8) and 255) * f).toInt().coerceIn(0, 255)
        val bb = ((color and 255) * f).toInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (rr shl 16) or (gg shl 8) or bb
    }

    private fun dirName(set: Int, dir: Int): String =
        if (dir < 0) "" else Chords.DIR_NAMES[set][dir].let { if (Lang.fr) it.first else it.second }

    private val MODES get() = if (Lang.fr) arrayOf("PLEIN", "STRUM", "LEAD") else arrayOf("FULL", "STRUM", "LEAD")

    private fun held(deg: Int): Held? = touches.values.firstOrNull { it is Held && it.degree == deg } as Held?

    override fun onDraw(c: Canvas) {
        layout()
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(0xFF1C1C1C.toInt())
        val dim = if (powered) 1f else 0.4f
        // the chips
        val chipColor = intArrayOf(0xFFB8B1A6.toInt(), 0xFFE6B52E.toInt(), 0xFF7E9FA8.toInt(), 0xFFD8392B.toInt())
        val label = arrayOf(tr("TONALITÉ", "KEY"), tr("PROGRESSION", "PROGRESSION"), "OCTAVE", "MODE")
        val value = arrayOf(
            Chords.noteName(st.key) + " " + SHORT[st.scale].let { if (Lang.fr) it.first else it.second },
            if (st.prog in Chords.PROGS.indices) Chords.PROGS[st.prog].let { (if (Lang.fr) it.fr else it.en).substringBefore("  ") } else tr("libre", "free"),
            (if (st.oct > 0) "+" else "") + st.oct,
            MODES[st.mode])
        for (i in 0..3) {
            val q = chipRect[i]
            fill.style = Paint.Style.FILL; fill.shader = null
            fill.color = 0xFF000000.toInt(); r.set(q.left - 1f * d, q.top, q.right + 1f * d, q.bottom + 3f * d); c.drawRoundRect(r, 7f * d, 7f * d, fill)
            fill.color = shade(chipColor[i], dim); c.drawRoundRect(q, 6f * d, 6f * d, fill)
            txt.color = 0xFF1B1712.toInt(); txt.textSize = minOf(9f * d, q.height() * 0.2f); c.drawText(label[i], q.centerX(), q.top + q.height() * 0.3f, txt)
            txt.textSize = minOf(15f * d, q.height() * 0.38f); c.drawText(value[i], q.centerX(), q.bottom - q.height() * 0.2f, txt)
            if (i == 0 || i == 2) {
                txt.textSize = minOf(18f * d, q.height() * 0.45f)
                c.drawText("‹", q.left + 9f * d, q.centerY() + txt.textSize * 0.3f, txt); c.drawText("›", q.right - 9f * d, q.centerY() + txt.textSize * 0.3f, txt)
            }
        }
        // the seven buttons
        val want = Chords.expected(st)
        for (deg in 0..6) {
            val q = keyRect[deg]
            val hd = held(deg)
            val pressed = hd != null && powered
            val dy = if (pressed) 2f * d else 0f
            fill.style = Paint.Style.FILL
            fill.shader = null; fill.color = 0xFF000000.toInt(); r.set(q.left - 1f * d, q.top - 1f * d, q.right + 1f * d, q.bottom + 3f * d); c.drawRoundRect(r, 9f * d, 9f * d, fill)
            r.set(q.left, q.top + dy, q.right, q.bottom - (if (pressed) 0f else 2f * d) + dy)
            fill.shader = LinearGradient(0f, r.top, 0f, r.bottom, shade(0xFFF2EBD8.toInt(), if (pressed) 0.82f else dim), shade(0xFFD4CAB0.toInt(), if (pressed) 0.78f else dim), Shader.TileMode.CLAMP)
            c.drawRoundRect(r, 8f * d, 8f * d, fill); fill.shader = null
            if (deg == want && powered) {
                fill.style = Paint.Style.STROKE; fill.strokeWidth = 3f * d; fill.color = 0xFFE6B52E.toInt()
                c.drawRoundRect(r, 8f * d, 8f * d, fill); fill.style = Paint.Style.FILL
            }
            val dirNow = hd?.dir ?: (if (joystick) joyDir else -1)
            val name = hd?.name?.ifEmpty { null } ?: Chords.build(st, deg, dirNow).name
            txt.color = 0xFF4A4338.toInt()
            txt.textSize = minOf(q.height() * 0.42f, 26f * d); c.drawText(name, q.centerX(), r.centerY() + txt.textSize * 0.15f, txt)
            txt.textSize = minOf(q.height() * 0.18f, 12f * d)
            c.drawText((deg + 1).toString() + "  " + Chords.roman(st.scale, deg), q.centerX(), r.bottom - 6f * d, txt)
            val steps = Chords.stepsOf(st, deg)
            if (steps.isNotEmpty()) { txt.color = 0xFFB07A10.toInt(); c.drawText(steps.joinToString("·"), q.centerX(), r.top + txt.textSize + 4f * d, txt) }
            if (pressed && !joystick && hd!!.dir >= 0) {
                txt.color = 0xFF8F3126.toInt(); txt.textSize = minOf(q.height() * 0.17f, 12f * d)
                c.drawText(dirName(st.joySet, hd.dir), q.centerX(), r.top + txt.textSize + 4f * d, txt)
            }
        }
        // the stick
        if (joystick) {
            fill.style = Paint.Style.FILL; fill.shader = null
            fill.color = shade(0xFF2A2A2A.toInt(), if (powered) 1f else 0.6f); c.drawCircle(jcx, jcy, jR, fill)
            fill.color = 0xFF111111.toInt(); c.drawCircle(jcx, jcy, jR * 0.86f, fill)
            for (k in 0..7) {
                val a = Math.toRadians(k * 45.0 - 90.0)
                val on = dirIndex(k) == joyDir
                fill.color = if (on) 0xFFE6B52E.toInt() else 0xFF3F7A5C.toInt()
                c.drawCircle(jcx + (jR * 0.93f * Math.cos(a)).toFloat(), jcy + (jR * 0.93f * Math.sin(a)).toFloat(), if (on) 4f * d else 2.4f * d, fill)
            }
            val kr = jR * 0.38f
            fill.color = 0xFF000000.toInt(); c.drawCircle(jcx + joyDx, jcy + joyDy + 3f * d, kr, fill)
            fill.shader = LinearGradient(0f, jcy + joyDy - kr, 0f, jcy + joyDy + kr, shade(0xFFEFE9DC.toInt(), dim), shade(0xFFC9C1AE.toInt(), dim), Shader.TileMode.CLAMP)
            c.drawCircle(jcx + joyDx, jcy + joyDy, kr, fill); fill.shader = null
            if (joyDir >= 0) {
                txt.color = 0xFFE6B52E.toInt(); txt.textSize = 12f * d
                c.drawText(dirName(st.joySet, joyDir), jcx, jcy + jR + 0f, txt)
            }
        }
    }

    /** the compass dots run clockwise from the top: N, NE, E, SE, S, SW, W, NW */
    private fun dirIndex(k: Int) = intArrayOf(Chords.N, Chords.NE, Chords.E, Chords.SE, Chords.S, Chords.SW, Chords.W, Chords.NW)[k]

    // ------------------------------------------------------------------ touch

    override fun onTouchEvent(e: MotionEvent): Boolean {
        layout()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val k = e.actionIndex
                down(e.getPointerId(k), e.getX(k), e.getY(k))
            }
            MotionEvent.ACTION_MOVE -> for (k in 0 until e.pointerCount) move(e.getPointerId(k), e.getX(k), e.getY(k))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        invalidate()
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        for (i in 0..3) if (chipRect[i].contains(x, y)) { chipDown(id, i, x); return }
        if (joystick && (x - jcx) * (x - jcx) + (y - jcy) * (y - jcy) <= jR * jR * 1.15f) {
            parent?.requestDisallowInterceptTouchEvent(true)
            touches[id] = JoyTouch(); joyMove(x, y); return
        }
        for (deg in 0..6) if (keyRect[deg].contains(x, y)) {
            if (!powered) return
            parent?.requestDisallowInterceptTouchEvent(true)      // a slide on a button is the chord's, not a change of page
            val h = Held(deg, x, y)
            touches[id] = h
            h.dir = if (joystick) joyDir else -1
            if (deg == Chords.expected(st)) { st.step++; onChange() }
            sound(h, true)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            return
        }
    }

    private fun move(id: Int, x: Float, y: Float) {
        when (val t = touches[id]) {
            is JoyTouch -> joyMove(x, y)
            is Held -> if (!joystick) {
                val dir = Chords.direction(x - t.sx, y - t.sy, 22f * d)
                if (dir != t.dir) { t.dir = dir; sound(t, false); performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
            }
            is ChipTouch -> if (Math.abs(x - t.x) > 14f * d) t.longRun?.let { handler.removeCallbacks(it) }
        }
    }

    private fun up(id: Int) {
        when (val t = touches.remove(id)) {
            is Held -> release(t)
            is JoyTouch -> { joyDx = 0f; joyDy = 0f; setJoy(-1) }
            is ChipTouch -> chipUp(t)
        }
    }

    private fun joyMove(x: Float, y: Float) {
        var dx = x - jcx; var dy = y - jcy
        val len = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val max = jR * 0.55f
        if (len > max) { dx *= max / len; dy *= max / len }
        joyDx = dx; joyDy = dy
        setJoy(Chords.direction(x - jcx, y - jcy, jR * 0.3f))
    }

    /** a new direction on the stick: the buttons held change their chord */
    private fun setJoy(dir: Int) {
        if (dir == joyDir) return
        joyDir = dir
        for (t in touches.values.toList()) if (t is Held) { t.dir = dir; sound(t, false) }
        if (dir >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    // the chips
    private fun chipDown(id: Int, i: Int, x: Float) {
        val run = if (i == 0 || i == 1) Runnable { touches.remove(id); if (i == 0) onPickScale() else { st.prog = -1; st.step = 0; onChange() }; invalidate() } else null
        run?.let { handler.postDelayed(it, 550) }
        touches[id] = ChipTouch(i, x, run)
    }

    private fun chipUp(t: ChipTouch) {
        t.longRun?.let { handler.removeCallbacks(it) }
        val left = t.x < chipRect[t.i].centerX()
        when (t.i) {
            0 -> { st.key = Math.floorMod(st.key + (if (left) -1 else 1), 12); onChange() }
            1 -> onPickProg()
            2 -> { st.oct = (st.oct + (if (left) -1 else 1)).coerceIn(-2, 2); onChange() }
            3 -> { st.mode = (st.mode + 1) % 3; onChange() }
        }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private companion object {
        val SHORT = listOf("maj" to "maj", "min" to "min", "dor" to "dor", "phr" to "phr", "lyd" to "lyd", "mix" to "mix", "loc" to "loc")
    }
}
