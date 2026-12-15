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
 * side: one step; hold 0.7 s: the menu), scale (the seven chords: modes, harmonic minor, chord sets), mode (full, strum down, strum up, flowing;
 * hold 0.7 s in any but full: its speed), output (emulated, FM-1 or both; hold 0.7 s: the MIDI channel), hold (the chord keeps sounding until the next). The notes go to the firmware as
 * MIDI notes ([send]). 0.82: plain square keys (the 808 look is the pads'), the chord's name small at the bottom, the
 * key played lit around its edge; the direction held named above the stick; colours from a palette ([PALETTES]).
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
    /** 0.87.2: the octave moved by this many steps from the chip (the emulated FM-1's OCT buttons follow) */
    var onOctMoved: (Int) -> Unit = {}
    var onPickScale: () -> Unit = {}
    var onPickStrum: () -> Unit = {}
    var onPickChan: () -> Unit = {}

    /** the colours: an index in [PALETTES] */
    var palette = 0
        set(v) { field = v.coerceIn(0, PALETTES.size - 1); invalidate() }

    /** a palette: the panel's ground, the keys, their text, the six chips (key, scale, octave, mode, hold, output),
     *  the chips' text, the light around what is played, the guide's light (the key the progression expects) */
    class Palette(val fr: String, val en: String, val ground: Int, val key: Int, val keyText: Int, val chips: IntArray, val chipText: Int, val lit: Int, val guide: Int)

    companion object {
        val PALETTES = listOf(
            Palette("Origine", "Original", 0xFF2A2B2F.toInt(), 0xFFEFE6D0.toInt(), 0xFF2A261D.toInt(),
                intArrayOf(0xFFB8B1A6.toInt(), 0xFFE6B52E.toInt(), 0xFF7E9FA8.toInt(), 0xFFD8392B.toInt(), 0xFFEE7A2A.toInt(), 0xFF5E9E7A.toInt()), 0xFF16130F.toInt(), 0xFFFF6A3D.toInt(), 0xFFE6A010.toInt()),
            Palette("Nuit", "Night", 0xFF17181B.toInt(), 0xFF33363D.toInt(), 0xFFE9E6DF.toInt(),
                intArrayOf(0xFF8C8F96.toInt(), 0xFFC9A24A.toInt(), 0xFF6F8C96.toInt(), 0xFFB5544A.toInt(), 0xFFC2763F.toInt(), 0xFF5F8A70.toInt()), 0xFF101114.toInt(), 0xFFF2A93B.toInt(), 0xFF8C7A4A.toInt()),
            Palette("Pastel", "Pastel", 0xFF26272B.toInt(), 0xFFF4F1EA.toInt(), 0xFF2B2B2B.toInt(),
                intArrayOf(0xFFA7C7E7.toInt(), 0xFFF6D186.toInt(), 0xFFB5E3D8.toInt(), 0xFFF4A6A6.toInt(), 0xFFFFC898.toInt(), 0xFFC3B1E1.toInt()), 0xFF23232A.toInt(), 0xFFFF7A70.toInt(), 0xFFF6D186.toInt()),
            Palette("Ambre", "Amber", 0xFF1E1F22.toInt(), 0xFF2C2E33.toInt(), 0xFFF2A93B.toInt(),
                intArrayOf(0xFFF2A93B.toInt(), 0xFFD98E2B.toInt(), 0xFF8A8F98.toInt(), 0xFF6B7079.toInt(), 0xFFB97A2A.toInt(), 0xFF4F545C.toInt()), 0xFF141518.toInt(), 0xFFFFD27A.toInt(), 0xFF7A5A26.toInt()),
            Palette("Tropical", "Tropical", 0xFF1F2A2E.toInt(), 0xFFE8F1EE.toInt(), 0xFF1F2A2E.toInt(),
                intArrayOf(0xFF2EC4B6.toInt(), 0xFFFFBF69.toInt(), 0xFF8AB0AB.toInt(), 0xFFFF6B6B.toInt(), 0xFFFF9F1C.toInt(), 0xFF3D9970.toInt()), 0xFF132024.toInt(), 0xFFFF9F1C.toInt(), 0xFF2EC4B6.toInt()),
        )
    }
    private val pal get() = PALETTES[palette]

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
    private val FLOW get() = st.mode == 3
    /** how long a chord of the flowing mode goes on after the finger left, for the next one to flow from it */
    private val FLOW_TAIL = 1000L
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
    private var jcx = 0f; private var jcy = 0f; private var jR = 0f; private var labelY = 0f

    /** the buttons: 2 4 6 on top, 1 3 5 7 below (degrees 1, 3, 5 on top; 0, 2, 4, 6 below) */
    private val TOP = intArrayOf(1, 3, 5)
    private val BOTTOM = intArrayOf(0, 2, 4, 6)

    private fun layout() {
        val w = width.toFloat(); val h = height.toFloat()
        val m = 8f * d
        val gap = 5f * d
        if (w > 2.6f * h) {
            // 0.94, on its side: the chips over the seven chords on one row (1 to 7), the stick on the right
            val lblH = 16f * d
            val jD = minOf(h - 2 * m - lblH, w * 0.22f)
            jR = jD / 2f; jcx = w - m - jR; jcy = (h + lblH) / 2f; labelY = jcy - jR - 4f * d
            val right = w - 2 * m - jD - 2 * gap
            val chipHw = minOf(30f * d, h * 0.22f)
            val cww = (right - m - 5 * gap) / 6f
            for (i in 0..5) chipRect[i].set(m + i * (cww + gap), m, m + i * (cww + gap) + cww, m + chipHw)
            val ky = m + chipHw + gap + 2f * d
            val kw = (right - m - 6 * gap) / 7f
            for (deg in 0..6) keyRect[deg].set(m + deg * (kw + gap), ky, m + deg * (kw + gap) + kw, h - m)
            return
        }
        val chipH = minOf(36f * d, h * 0.22f)
        val cw = (w - 2 * m - 5 * gap) / 6f
        for (i in 0..5) chipRect[i].set(m + i * (cw + gap), m, m + i * (cw + gap) + cw, m + chipH)
        val y0 = m + chipH + gap + 3f * d
        val ah = h - m - y0
        val lblH = 18f * d                                        // the direction's name, above the stick
        val rw = minOf(ah - lblH, w * 0.30f)
        val right = w - rw - 2 * m
        jR = rw / 2f; jcx = w - m - jR; jcy = y0 + lblH + (ah - lblH) / 2f; labelY = y0 + lblH * 0.72f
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
        if (FLOW) { flow(h, b.notes); return }
        val now = b.notes.toSet()
        for (n in h.notes) if (n !in now) noteOff(n)
        val keep = h.notes.filter { it in now }.toMutableList()
        val strum = first && (st.mode == 1 || st.mode == 2) && b.notes.size > 1
        val gapMs = if (strum) st.strumMs else 0
        val order = if (st.mode == 2) b.notes.sortedDescending() else b.notes.sorted()      // down: low to high; up: high to low
        for ((i, n) in order.withIndex()) {
            if (n in keep) continue
            if (gapMs == 0 || i == 0) { noteOn(n); keep.add(n) }
            else handler.postAtTime({ if (h.alive) { noteOn(n); h.notes = h.notes + n } }, h, SystemClock.uptimeMillis() + i.toLong() * gapMs)
        }
        h.notes = keep.toIntArray()
    }

    /**
     * 0.87.2, the flowing mode: the chord does not cut, it melts into the next. The notes both chords share keep
     * sounding; each new note comes in, one after the other ([ChordState.strumMs] apart), and the old note nearest to
     * it goes out a little later, so two notes overlap and every voice moves by the shortest way.
     */
    private fun flow(h: Held, target: IntArray) {
        val now = target.toSet()
        val old = h.notes.toList()
        val gone = old.filter { it !in now }.sorted().toMutableList()
        val add = target.filter { it !in old }.sorted()
        val step = st.strumMs.toLong()
        val over = step * 2 + 120L
        val t0 = SystemClock.uptimeMillis()
        for ((i, n) in add.withIndex()) {
            val partner = gone.minByOrNull { Math.abs(it - n) }?.also { gone.remove(it) }
            val at = if (old.isEmpty()) t0 else t0 + i * step           // nothing sounded before: the chord comes in at once
            if (at <= t0) { noteOn(n); h.notes = h.notes + n }
            else handler.postAtTime({ if (h.alive) { noteOn(n); h.notes = h.notes + n } }, h, at)
            if (partner != null) handler.postAtTime({ if (h.alive) { noteOff(partner); h.notes = h.notes.filter { it != partner }.toIntArray() } }, h, at + over)
        }
        // more notes before than after: the extra ones fade out after the others
        for (n in gone) handler.postAtTime({ if (h.alive) { noteOff(n); h.notes = h.notes.filter { it != n }.toIntArray() } }, h, t0 + add.size * step + over)
    }

    private fun stop(h: Held) {
        h.alive = false
        handler.removeCallbacksAndMessages(h)
        for (n in h.notes) noteOff(n)
        h.notes = IntArray(0)
        if (latched === h) latched = null
    }

    /** a finger leaves its button: the chord stops, or, with HOLD, stays until the next */
    private fun leave(h: Held) {
        if (st.hold) { latched?.let { if (it !== h) stop(it) }; latched = h }
        else if (FLOW && h.notes.isNotEmpty()) {          // flowing: the chord goes on a moment, for the next one to flow from it
            latched?.let { if (it !== h) stop(it) }; latched = h
            handler.postAtTime({ if (latched === h) stop(h) }, h, SystemClock.uptimeMillis() + FLOW_TAIL)
        } else stop(h)
    }

    private fun start(id: Int, deg: Int) {
        val prev = latched
        val h = Held(deg)
        if (FLOW && prev != null && prev.alive) {           // flowing: the new chord takes over the notes still sounding
            handler.removeCallbacksAndMessages(prev); prev.alive = false; h.notes = prev.notes; prev.notes = IntArray(0); latched = null
        } else prev?.let { stop(it) }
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
    private val MODES get() = if (Lang.fr) arrayOf("PLEIN", "STRUM ↓", "STRUM ↑", "FLUIDE") else arrayOf("FULL", "STRUM ↓", "STRUM ↑", "FLOW")

    private fun heldOf(deg: Int): Held? = (touches.values.firstOrNull { it is Held && it.degree == deg } as Held?) ?: latched?.takeIf { it.degree == deg }

    /** a plain square key: flat colour, a thin darker edge; played: its edge lit ([lit]) with a soft glow */
    private fun flatKey(q: RectF, color: Int, lit: Int?, dashed: Boolean = false) {
        val rad = 5f * d
        fill.style = Paint.Style.FILL; fill.shader = null
        fill.color = color; canvas?.drawRoundRect(q, rad, rad, fill)
        fill.style = Paint.Style.STROKE
        if (lit != null) {
            fill.color = (lit and 0x00FFFFFF) or 0x55000000; fill.strokeWidth = 6f * d
            if (!dashed) canvas?.drawRoundRect(q, rad, rad, fill)
            fill.color = if (dashed) (lit and 0x00FFFFFF) or 0xAA000000.toInt() else lit; fill.strokeWidth = if (dashed) 1.6f * d else 2.4f * d
            fill.pathEffect = if (dashed) android.graphics.DashPathEffect(floatArrayOf(5f * d, 4f * d), 0f) else null
            r.set(q.left + 1f * d, q.top + 1f * d, q.right - 1f * d, q.bottom - 1f * d); canvas?.drawRoundRect(r, rad, rad, fill)
            fill.pathEffect = null
        } else {
            fill.color = shade(color, 0.72f); fill.strokeWidth = 1f * d
            r.set(q.left + 0.5f * d, q.top + 0.5f * d, q.right - 0.5f * d, q.bottom - 0.5f * d); canvas?.drawRoundRect(r, rad, rad, fill)
        }
        fill.style = Paint.Style.FILL
    }

    private var canvas: Canvas? = null
    private fun fillRect(rr: RectF) { canvas?.drawRect(rr, fill) }

    override fun onDraw(c: Canvas) {
        canvas = c
        layout()
        c.drawColor(pal.ground)
        val dim = if (powered) 1f else 0.4f
        // the chips: flat, their colours; HOLD on: lit around
        val label = arrayOf(tr("TONALITÉ", "KEY"), tr("GAMME", "SCALE"), "OCTAVE", "MODE", "HOLD", tr("SORTIE", "OUT") + " c" + (st.channel + 1))
        val value = arrayOf(
            Chords.noteName(st.key),
            Chords.SCALES[st.scale].short,
            (if (st.oct > 0) "+" else "") + st.oct,
            MODES[st.mode],
            if (st.hold) "ON" else "OFF",
            arrayOf(tr("ÉMULÉ", "EMU"), "FM-1", tr("LES 2", "BOTH"))[st.out])
        for (i in 0..5) {
            val q = chipRect[i]
            val on = i == 4 && st.hold
            flatKey(q, shade(pal.chips[i], dim), if (on) pal.lit else null)
            txt.color = pal.chipText
            txt.textSize = 7f * d; c.drawText(label[i], q.centerX(), q.top + q.height() * 0.32f, txt)
            txt.textSize = minOf(11f * d, q.height() * 0.3f)
            c.drawText(value[i], q.centerX(), q.bottom - q.height() * 0.2f, txt)
            if (i == 0 || i == 2) {
                txt.textSize = 11f * d
                c.drawText("‹", q.left + 6f * d, q.bottom - q.height() * 0.2f, txt); c.drawText("›", q.right - 6f * d, q.bottom - q.height() * 0.2f, txt)
            }
        }
        // the seven keys: the chord's name only, small, at the bottom; played: lit around; the progression's next: a dashed light
        val want = Chords.expected(st)
        for (deg in 0..6) {
            val q = keyRect[deg]
            val hd = heldOf(deg)
            val pressed = hd != null && powered
            val dirNow = hd?.dir ?: joyDir
            val name = (if (hd != null) hd.name.ifEmpty { null } else null) ?: Chords.build(st, deg, dirNow).name
            val lit = if (pressed) pal.lit else if (powered && deg == want) pal.guide else null
            flatKey(q, shade(pal.key, if (pressed) 1.08f else dim), lit, dashed = !pressed && lit != null)
            txt.color = pal.keyText; txt.textSize = minOf(q.height() * 0.2f, 11.5f * d)
            c.drawText(name, q.centerX(), q.bottom - 8f * d, txt)
        }
        // the direction held, above the stick
        if (joyDir >= 0) {
            txt.color = pal.lit; txt.textSize = 11f * d
            c.drawText(ARROW[joyDir] + " " + dirName(joyDir), jcx, labelY, txt)
        }
        // the stick
        fill.style = Paint.Style.FILL; fill.shader = null
        fill.color = 0xFF0A0A0B.toInt(); c.drawCircle(jcx, jcy, jR + 1f * d, fill)
        fill.color = shade(0xFF3A3C41.toInt(), if (powered) 1f else 0.6f); c.drawCircle(jcx, jcy, jR, fill)
        fill.color = 0xFF121315.toInt(); c.drawCircle(jcx, jcy, jR * 0.84f, fill)
        for (k in 0..7) {
            val a = Math.toRadians(k * 45.0 - 90.0)
            val on = dirIndex(k) == joyDir
            fill.color = if (on) pal.lit else shade(pal.chips[5], 0.8f)
            c.drawCircle(jcx + (jR * 0.92f * Math.cos(a)).toFloat(), jcy + (jR * 0.92f * Math.sin(a)).toFloat(), if (on) 3.6f * d else 2.2f * d, fill)
        }
        val kr = jR * 0.36f
        fill.color = 0xFF000000.toInt(); c.drawCircle(jcx + joyDx, jcy + joyDy + 3f * d, kr, fill)
        fill.shader = LinearGradient(0f, jcy + joyDy - kr, 0f, jcy + joyDy + kr, shade(0xFFEFE9DC.toInt(), dim), shade(0xFFBDB59F.toInt(), dim), Shader.TileMode.CLAMP)
        c.drawCircle(jcx + joyDx, jcy + joyDy, kr, fill); fill.shader = null
        fill.color = shade(0xFFD9D1BE.toInt(), dim); c.drawCircle(jcx + joyDx, jcy + joyDy, kr * 0.62f, fill)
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
            2 -> { { onPickOct() } }
            3 -> if (st.mode != 0) { { onPickStrum() } } else null
            5 -> { { onPickChan() } }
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
            1 -> onPickScale()
            2 -> { val was = st.oct; st.oct = (st.oct + (if (left) -1 else 1)).coerceIn(-2, 2); onChange(); if (st.oct != was) onOctMoved(st.oct - was) }
            3 -> { st.mode = (st.mode + 1) % 4; onChange() }
            4 -> {
                st.hold = !st.hold
                if (!st.hold) { latched?.let { stop(it) }; if (joystickHeld) { joystickHeld = false; joyDx = 0f; joyDy = 0f; setJoy(-1) } }
                onChange()
            }
            5 -> { releaseAll(); st.out = (st.out + 1) % 3; onChange() }
        }
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }
}
