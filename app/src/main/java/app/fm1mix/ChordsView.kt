package app.fm1mix

/*
 * FM1 Mix, the chords panel (a page of the bottom zone): seven chord buttons, an eight-way stick and five chips.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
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
 * The seven buttons are the seven chords of a scale (the engine is [Chords]); hold one with a finger and push the stick
 * with another to change the chord. A finger may slide from one button to the next. Chips above: key and octave (tap a
 * side: one step; hold 0.7 s: the menu), progression (a guide on the buttons; hold: clear it), mode (full, strum, lead;
 * hold 0.7 s in strum: its speed), hold (the chord keeps sounding until the next). The notes go to the firmware as
 * MIDI notes ([send]). Drawn like the pads (square keys, a set-back zone with an LED, a raised zone for the finger).
 */
class ChordsView(ctx: Context, private val st: ChordState) : View(ctx) {
    /** raw MIDI bytes toward the emulated firmware, and toward the plugged FM-1 (see [ChordState.out]) */
    var send: (ByteArray) -> Unit = {}
    var sendFm: (ByteArray) -> Unit = {}
    private fun out(b: ByteArray) { if (st.out != 1) send(b); if (st.out != 0) sendFm(b) }
    /** the state changed (the chips): the screen saves it */
    var onChange: () -> Unit = {}
    var onPickKey: () -> Unit = {}
    var onPickOct: () -> Unit = {}
    var onPickProg: () -> Unit = {}
    var onPickStrum: () -> Unit = {}

    var powered = false
        set(v) { field = v; if (!v) releaseAll(); invalidate() }

    private val d = ctx.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val counts = IntArray(128)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private val r = RectF()

    private class Held(val degree: Int) {
        var dir = -1
        var notes = IntArray(0)
        var name = ""
        var alive = true
    }
    private class JoyTouch
    private class ChipTouch(val i: Int, val x: Float, val longRun: Runnable?)

    private val touches = HashMap<Int, Any>()
    private var latched: Held? = null          // the chord HOLD keeps
    private var joyDir = -1
    private var joyDx = 0f
    private var joyDy = 0f
    private var joystickHeld = false           // HOLD: the stick stays where the finger left it
    private val LONG_MS = 700L

    // ------------------------------------------------------------------ layout

    private val chipRect = Array(6) { RectF() }
    private val keyRect = Array(7) { RectF() }
    private var jcx = 0f; private var jcy = 0f; private var jR = 0f

    /** the buttons: 2 4 6 on top, 1 3 5 7 below (degrees 1, 3, 5 on top; 0, 2, 4, 6 below) */
    private val TOP = intArrayOf(1, 3, 5)
    private val BOTTOM = intArrayOf(0, 2, 4, 6)

    private fun layout() {
        val w = width.toFloat(); val h = height.toFloat()
        val m = 8f * d
        val gap = 5f * d
        val chipH = minOf(36f * d, h * 0.22f)
        val cw = (w - 2 * m - 5 * gap) / 6f
        for (i in 0..5) chipRect[i].set(m + i * (cw + gap), m, m + i * (cw + gap) + cw, m + chipH)
        val y0 = m + chipH + gap + 3f * d
        val ah = h - m - y0
        val rw = minOf(ah, w * 0.30f)
        val right = w - rw - 2 * m
        jR = rw / 2f; jcx = w - m - jR; jcy = y0 + ah / 2f
        val topH = (ah - gap) * 0.38f
        val botH = ah - gap - topH
        val tw = (right - m - 2 * gap) / 3f
        for ((k, deg) in TOP.withIndex()) keyRect[deg].set(m + k * (tw + gap), y0, m + k * (tw + gap) + tw, y0 + topH)
        val bw = (right - m - 3 * gap) / 4f
        for ((k, deg) in BOTTOM.withIndex()) keyRect[deg].set(m + k * (bw + gap), y0 + topH + gap, m + k * (bw + gap) + bw, y0 + topH + gap + botH)
    }

    private fun keyAt(x: Float, y: Float): Int {
        for (deg in 0..6) { val q = keyRect[deg]; if (x >= q.left - 2f * d && x < q.right + 2f * d && y >= q.top && y < q.bottom + 3f * d) return deg }
        return -1
    }

    // ------------------------------------------------------------------ notes out

    private fun noteOn(n: Int) {
        if (counts[n]++ == 0) out(byteArrayOf((0x90 or st.channel).toByte(), n.toByte(), st.vel.coerceIn(1, 127).toByte()))
    }
    private fun noteOff(n: Int) {
        if (counts[n] > 0 && --counts[n] == 0) out(byteArrayOf((0x80 or st.channel).toByte(), n.toByte(), 0))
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

    private fun stop(h: Held) {
        h.alive = false
        handler.removeCallbacksAndMessages(h)
        for (n in h.notes) noteOff(n)
        h.notes = IntArray(0)
        if (latched === h) latched = null
    }

    /** a finger leaves its button: the chord stops, or, with HOLD, stays until the next */
    private fun leave(h: Held) { if (st.hold) { latched?.let { if (it !== h) stop(it) }; latched = h } else stop(h) }

    private fun start(id: Int, deg: Int) {
        latched?.let { stop(it) }
        val h = Held(deg)
        touches[id] = h
        h.dir = joyDir
        if (deg == Chords.expected(st)) { st.step++; onChange() }
        sound(h, true)
    }

    fun releaseAll() {
        for (t in touches.values.toList()) if (t is Held) stop(t) else if (t is ChipTouch) t.longRun?.let { handler.removeCallbacks(it) }
        latched?.let { stop(it) }
        touches.clear()
        joyDir = -1; joyDx = 0f; joyDy = 0f; joystickHeld = false
        for (n in 0..127) if (counts[n] > 0) { counts[n] = 0; out(byteArrayOf((0x80 or st.channel).toByte(), n.toByte(), 0)) }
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

    private fun dirName(dir: Int): String =
        if (dir < 0) "" else Chords.DIR_NAMES[st.joySet][dir].let { if (Lang.fr) it.first else it.second }

    private val ARROW = arrayOf("↖", "↑", "↗", "←", "→", "↙", "↓", "↘")
    private val MODES get() = if (Lang.fr) arrayOf("PLEIN", "STRUM", "LEAD") else arrayOf("FULL", "STRUM", "LEAD")

    private fun heldOf(deg: Int): Held? = (touches.values.firstOrNull { it is Held && it.degree == deg } as Held?) ?: latched?.takeIf { it.degree == deg }

    /** a pad-like block: set-back body, raised finger zone below [ledH], flat colour, lit edge, flanks (as the pads) */
    private fun block(q: RectF, color: Int, pressed: Boolean, ledH: Float) {
        val dy = if (pressed) 2f * d else 0f
        val top = q.top + dy; val bottom = q.bottom + dy
        fill.style = Paint.Style.FILL; fill.shader = null
        fill.color = 0xFF0A0A0B.toInt(); r.set(q.left - 1f * d, top - 1f * d, q.right + 1f * d, bottom + 1.5f * d); fill.style = Paint.Style.FILL; r.let { fillRect(it) }
        if (!pressed) { fill.color = 0x99000000.toInt(); r.set(q.left + 1f * d, top + 2.5f * d, q.right + 1f * d, bottom + 3f * d); fillRect(r) }
        fill.color = shade(color, 0.70f); r.set(q.left, top, q.right, bottom); fillRect(r)
        val fy = top + ledH
        fill.color = color; r.set(q.left, fy, q.right, bottom); fillRect(r)
        fill.color = shade(color, 1.45f); r.set(q.left, fy, q.right, fy + 1.6f * d); fillRect(r)
        fill.color = shade(color, 0.65f); r.set(q.left, fy + 1.6f * d, q.right, fy + 2.4f * d); fillRect(r)
        fill.color = shade(color, 0.60f); r.set(q.left, bottom - 1.6f * d, q.right, bottom); fillRect(r)
        fill.color = shade(color, 1.18f); r.set(q.left, fy, q.left + 1.4f * d, bottom); fillRect(r)
        fill.color = shade(color, 0.80f); r.set(q.right - 1.4f * d, fy, q.right, bottom); fillRect(r)
    }
    private var canvas: Canvas? = null
    private fun fillRect(rr: RectF) { canvas?.drawRect(rr, fill) }

    private fun led(cx: Float, cy: Float, rad: Float, on: Boolean, lit: Int) {
        if (on) { fill.color = (lit and 0x00FFFFFF) or 0x55000000; canvas?.drawCircle(cx, cy, rad * 2f, fill) }
        fill.color = if (on) lit else shade(lit, 0.18f)
        canvas?.drawCircle(cx, cy, rad, fill)
    }

    override fun onDraw(c: Canvas) {
        canvas = c
        layout()
        c.drawColor(0xFF2A2B2F.toInt())
        val dim = if (powered) 1f else 0.4f
        // the chips
        val chipColor = intArrayOf(0xFFB8B1A6.toInt(), 0xFFE6B52E.toInt(), 0xFF7E9FA8.toInt(), 0xFFD8392B.toInt(), 0xFFEE7A2A.toInt(), 0xFF5E9E7A.toInt())
        val label = arrayOf(tr("TONALITÉ", "KEY"), tr("PROGRESS.", "PROG."), "OCTAVE", "MODE", "HOLD", tr("SORTIE", "OUT"))
        val value = arrayOf(
            Chords.noteName(st.key) + " " + SHORT[st.scale],
            if (st.prog in Chords.PROGS.indices) Chords.PROGS[st.prog].let { (if (Lang.fr) it.fr else it.en).substringBefore("  ") } else tr("libre", "free"),
            (if (st.oct > 0) "+" else "") + st.oct,
            MODES[st.mode],
            if (st.hold) "ON" else "OFF",
            arrayOf(tr("ÉMULÉ", "EMU"), "FM-1", tr("LES 2", "BOTH"))[st.out])
        for (i in 0..5) {
            val q = chipRect[i]
            val on = i == 4 && st.hold
            block(q, shade(chipColor[i], dim), on, q.height() * 0.34f)
            val dy = if (on) 2f * d else 0f
            txt.color = 0xFF16130F.toInt()
            txt.textSize = 7f * d; c.drawText(label[i], q.centerX(), q.top + dy + q.height() * 0.27f, txt)
            txt.textSize = minOf(11f * d, q.height() * 0.3f)
            c.drawText(value[i], q.centerX(), q.bottom + dy - q.height() * 0.2f, txt)
            if (i == 0 || i == 2) {
                txt.textSize = 11f * d
                c.drawText("‹", q.left + 6f * d, q.bottom + dy - q.height() * 0.2f, txt); c.drawText("›", q.right - 6f * d, q.bottom + dy - q.height() * 0.2f, txt)
            }
        }
        // the seven buttons
        val want = Chords.expected(st)
        val hintDir = Chords.hint(st)
        for (deg in 0..6) {
            val q = keyRect[deg]
            val hd = heldOf(deg)
            val pressed = hd != null && powered
            val ledH = q.height() * 0.28f
            block(q, shade(0xFFEFE6D0.toInt(), if (pressed) 0.9f else dim), pressed, ledH)
            val dy = if (pressed) 2f * d else 0f
            val dirNow = hd?.dir ?: joyDir
            val name = (if (hd != null) hd.name.ifEmpty { null } else null) ?: Chords.build(st, deg, dirNow).name
            // the set-back zone: the number and the degree, the steps of the progression, the LED
            txt.color = 0xFF3D372C.toInt(); txt.textSize = 8f * d; txt.textAlign = Paint.Align.LEFT
            c.drawText((deg + 1).toString() + " " + Chords.roman(st.scale, deg), q.left + 5f * d, q.top + dy + ledH * 0.68f, txt)
            val steps = Chords.stepsOf(st, deg)
            if (steps.isNotEmpty()) { txt.color = 0xFF9A6408.toInt(); txt.textAlign = Paint.Align.RIGHT; c.drawText(steps.joinToString("·"), q.right - 16f * d, q.top + dy + ledH * 0.68f, txt) }
            txt.textAlign = Paint.Align.CENTER
            led(q.right - 8f * d, q.top + dy + ledH / 2f, 2.6f * d, powered && (pressed || deg == want), if (pressed) 0xFFFF4A3A.toInt() else 0xFFE6A010.toInt())
            // the finger zone: the chord's name, and the colour the progression suggests
            txt.color = 0xFF2A261D.toInt(); txt.textSize = minOf((q.height() - ledH) * 0.42f, 15f * d)
            c.drawText(name, q.centerX(), q.top + dy + ledH + (q.height() - ledH) * 0.58f, txt)
            if (hd != null && dirNow >= 0) {
                txt.color = 0xFF8F3126.toInt(); txt.textSize = 8f * d
                c.drawText(ARROW[dirNow] + " " + dirName(dirNow), q.centerX(), q.bottom + dy - 5f * d, txt)
            } else if (deg == want && hintDir >= 0) {
                txt.color = 0xFF9A6408.toInt(); txt.textSize = 8f * d
                c.drawText(ARROW[hintDir] + " " + dirName(hintDir), q.centerX(), q.bottom - 5f * d, txt)
            }
        }
        // the stick
        fill.style = Paint.Style.FILL; fill.shader = null
        fill.color = 0xFF0A0A0B.toInt(); c.drawCircle(jcx, jcy, jR + 1f * d, fill)
        fill.color = shade(0xFF3A3C41.toInt(), if (powered) 1f else 0.6f); c.drawCircle(jcx, jcy, jR, fill)
        fill.color = 0xFF121315.toInt(); c.drawCircle(jcx, jcy, jR * 0.84f, fill)
        for (k in 0..7) {
            val a = Math.toRadians(k * 45.0 - 90.0)
            val on = dirIndex(k) == joyDir
            fill.color = if (on) 0xFFE6B52E.toInt() else 0xFF3F7A5C.toInt()
            c.drawCircle(jcx + (jR * 0.92f * Math.cos(a)).toFloat(), jcy + (jR * 0.92f * Math.sin(a)).toFloat(), if (on) 3.6f * d else 2.2f * d, fill)
        }
        val kr = jR * 0.36f
        fill.color = 0xFF000000.toInt(); c.drawCircle(jcx + joyDx, jcy + joyDy + 3f * d, kr, fill)
        fill.shader = LinearGradient(0f, jcy + joyDy - kr, 0f, jcy + joyDy + kr, shade(0xFFEFE9DC.toInt(), dim), shade(0xFFBDB59F.toInt(), dim), Shader.TileMode.CLAMP)
        c.drawCircle(jcx + joyDx, jcy + joyDy, kr, fill); fill.shader = null
        fill.color = shade(0xFFD9D1BE.toInt(), dim); c.drawCircle(jcx + joyDx, jcy + joyDy, kr * 0.62f, fill)
        if (joyDir >= 0) {
            txt.color = 0xFFE6B52E.toInt(); txt.textSize = 9f * d
            c.drawText(dirName(joyDir), jcx, jcy + jR * 0.7f, txt)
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
        for (i in 0..5) if (chipRect[i].contains(x, y)) { chipDown(id, i, x); return }
        if ((x - jcx) * (x - jcx) + (y - jcy) * (y - jcy) <= jR * jR * 1.15f) {
            parent?.requestDisallowInterceptTouchEvent(true)
            joystickHeld = false
            touches[id] = JoyTouch(); joyMove(x, y); return
        }
        val deg = keyAt(x, y)
        if (deg >= 0 && powered) {
            parent?.requestDisallowInterceptTouchEvent(true)      // a slide on the buttons is the chord's, not a change of page
            start(id, deg)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    private fun move(id: Int, x: Float, y: Float) {
        when (val t = touches[id]) {
            is JoyTouch -> joyMove(x, y)
            is Held -> {                                         // the finger slid onto another button
                val deg = keyAt(x, y)
                if (deg >= 0 && deg != t.degree) {
                    touches.remove(id); leave(t)
                    start(id, deg)
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                }
            }
            is ChipTouch -> if (Math.abs(x - t.x) > 14f * d) t.longRun?.let { handler.removeCallbacks(it) }
        }
    }

    private fun up(id: Int) {
        when (val t = touches.remove(id)) {
            is Held -> leave(t)
            is JoyTouch -> if (st.hold && joyDir >= 0) joystickHeld = true else { joystickHeld = false; joyDx = 0f; joyDy = 0f; setJoy(-1) }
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

    /** a new direction on the stick: the buttons held (and the chord HOLD keeps) change */
    private fun setJoy(dir: Int) {
        if (dir == joyDir) return
        joyDir = dir
        for (t in touches.values.toList()) if (t is Held) { t.dir = dir; sound(t, false) }
        latched?.let { it.dir = dir; sound(it, false) }
        if (dir >= 0) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    // the chips: a tap, or a hold of 0.7 s
    private fun chipDown(id: Int, i: Int, x: Float) {
        val long: (() -> Unit)? = when (i) {
            0 -> { { onPickKey() } }
            1 -> { { st.prog = -1; st.step = 0; onChange() } }
            2 -> { { onPickOct() } }
            3 -> if (st.mode == 1) { { onPickStrum() } } else null
            else -> null
        }
        val run = long?.let { f -> Runnable { touches.remove(id); performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); f(); invalidate() } }
        run?.let { handler.postDelayed(it, LONG_MS) }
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
            4 -> {
                st.hold = !st.hold
                if (!st.hold) { latched?.let { stop(it) }; if (joystickHeld) { joystickHeld = false; joyDx = 0f; joyDy = 0f; setJoy(-1) } }
                onChange()
            }
            5 -> { releaseAll(); st.out = (st.out + 1) % 3; onChange() }
        }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    private companion object {
        val SHORT = listOf("maj", "min", "dor", "phr", "lyd", "mix", "loc")
    }
}
