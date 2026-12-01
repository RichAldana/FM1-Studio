package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/**
 * The loop player's page (the middle zone): four lanes, one a slot (Loops.kt, native/src/loops.rs). Each lane:
 *  - its button, by colour: black empty (a tap: choose a file), dark with a green edge loaded and stopped, red armed
 *    (waiting for its start), green playing; a tap plays, arms, disarms or stops it;
 *  - its name and length, its wave with where it plays;
 *  - how it plays (0.55, one chip each): its direction (→ forward, ← backward, ↔ ping-pong, RND random slices, GLT
 *    glitch: a tap, the next), its repeat (↻ over and over, dim; 1× once, amber: a tap, the other), its transposition
 *    ♯ (held: a knob floats beside the finger, a step a semitone, each step at once; the value stays on release);
 *  - its button shows its number, or the name given it in its settings (an option);
 *  - its clock step (it starts on the next beat, bar, 2 or 4 bars): a tap, the next one;
 *  - a tap on its name or wave: its settings.
 * Above: the tempo (the FM-1's MIDI clock, else TAP's: a tap is a TAP), CALER (0.55: every loop follows the tempo,
 * each one's fit shown by a badge on its name line: green fine, amber stretched too far: a tap on it, ×2 / ÷2) and
 * STOP (everything, at once).
 */
class LoopsView(ctx: Context, private val bank: LoopBank) : View(ctx) {
    /** a tap on an empty slot's button or name: choose a file */
    var onPick: ((Int) -> Unit)? = null
    /** a slot's settings */
    var onSettings: ((Int) -> Unit)? = null
    /** a slot's passage screen (which part of its file it plays) */
    var onPassage: ((Int) -> Unit)? = null
    /** the emulated FM-1 is the master on the app's tempo: ▶ / ■ start and stop it (and TAP sets it) */
    var appClock = false
    var onTransport: (() -> Unit)? = null
    private var appRunning = false
    /** CALER (the loops fitted to the tempo): on, and a tap on it; a tap on a slot's amber badge (×2 / ÷2) */
    var caler = false
    var onCaler: (() -> Unit)? = null
    var onBadge: ((Int) -> Unit)? = null
    /** the transposition knob: the slot held (-1 none) */
    private var knobSlot = -1
    private val knob = FloatKnob(ctx.resources.displayMetrics.density).apply {
        labels = (-12..12).map { if (it > 0) "+$it" else if (it < 0) "−${-it}" else "±0" }
        title = tr("demi-tons", "semitones")
    }

    private val info = FloatArray(16)
    private val tempo = FloatArray(3)
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val cond = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val dash = DashPathEffect(floatArrayOf(6f * d, 4f * d), 0f)
    /** what a touch takes: its place, whether it acts as the finger lands (the slots' buttons: on time) or lifts */
    private class Hit(val rect: RectF, val onDown: Boolean, val onLong: (() -> Unit)?, val knob: Int, val f: () -> Unit)
    private val hits = mutableListOf<Hit>()
    private var downAt: Hit? = null

    private val green = 0xFF62D36E.toInt()
    private val red = 0xFFE5534B.toInt()
    private val amber = 0xFFF29B38.toInt()
    private val ink = 0xFFD9D6CE.toInt()
    private val dim = 0xFF8E8C87.toInt()

    init { contentDescription = tr("Boucles", "Loops") }

    /** from the screen's refresh: the slots as they play */
    fun update() {
        if (!isShown) return
        Native.loopInfo(info)
        Native.fxInfo(tempo)
        appRunning = appClock && Native.appRunning()
        invalidate()
    }

    private fun hit(rect: RectF, onDown: Boolean = false, onLong: (() -> Unit)? = null, knob: Int = -1, f: () -> Unit) { hits.add(Hit(RectF(rect), onDown, onLong, knob, f)) }

    /** a long press on a loop's number (0.41): its start: the trigger sheet */
    var onTrigger: ((Int) -> Unit)? = null
    private val longPress = Runnable { downAt?.onLong?.let { f -> longFired = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); f() } }
    private var longFired = false

    override fun onDraw(c: Canvas) {
        hits.clear()
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawColor(0xFF2B2D31.toInt())
        val pad = 10f * d
        // the header: BOUCLES, the tempo, STOP
        val hh = 34f * d
        p.typeface = cond; p.textSize = 17f * d; p.textAlign = Paint.Align.LEFT; p.color = ink; p.letterSpacing = 0.08f
        c.drawText(tr("BOUCLES", "LOOPS"), pad + 2f * d, pad + hh / 2f + 6f * d, p)
        p.letterSpacing = 0f
        p.textSize = 13f * d; p.textAlign = Paint.Align.CENTER
        val stopW = p.measureText("STOP") + 22f * d
        r.set(w - pad - stopW, pad + 2f * d, w - pad, pad + hh - 2f * d)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = red
        c.drawRoundRect(r, 8f * d, 8f * d, p)
        p.style = Paint.Style.FILL; p.color = 0xFFF3A39E.toInt()
        c.drawText("STOP", r.centerX(), r.centerY() + 4.5f * d, p)
        hit(r) { Native.loopStopAll(); update() }
        // CALER: amber edge when on (filled), a tap turns it on or off
        val calW = p.measureText(tr("CALER", "FIT")) + 22f * d
        r.set(r.left - 8f * d - calW, r.top, r.left - 8f * d, r.bottom)
        p.style = if (caler) Paint.Style.FILL else Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = amber
        c.drawRoundRect(r, 8f * d, 8f * d, p)
        p.style = Paint.Style.FILL; p.color = if (caler) 0xFF1E1F22.toInt() else 0xFFF7C489.toInt()
        c.drawText(tr("CALER", "FIT"), r.centerX(), r.centerY() + 4.5f * d, p)
        hit(r) { onCaler?.invoke(); invalidate() }
        val midi = tempo[2] > 0.5f
        val who = when { tempo[2] > 1.5f -> tr("ÉMULÉ", "EMULATED"); midi -> "FM-1"; else -> "TAP" }
        val tTxt = if (w < 380f * d) "%.0f · %s".format(tempo[0], who) else "%.0f BPM · %s".format(tempo[0], who)
        val tW = p.measureText(tTxt) + 30f * d
        r.set(r.left - 8f * d - tW, r.top, r.left - 8f * d, r.bottom)
        p.color = 0xFF1B1C1F.toInt(); c.drawRoundRect(r, 8f * d, 8f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0xFF3A3C41.toInt(); c.drawRoundRect(r, 8f * d, 8f * d, p)
        p.style = Paint.Style.FILL
        // the beat's light: lit on each beat
        val onBeat = (tempo[1] - Math.floor(tempo[1].toDouble())).toFloat() < 0.2f
        p.color = if (onBeat) (if (midi) green else amber) else 0xFF3E4045.toInt()
        c.drawCircle(r.left + 12f * d, r.centerY(), 3.5f * d, p)
        p.color = ink; c.drawText(tTxt, r.centerX() + 6f * d, r.centerY() + 4.5f * d, p)
        if (!midi || appClock) hit(RectF(r)) { Native.fxTap(); update() }
        // the app's transport, when the emulated FM-1 is the master on the app's tempo
        if (appClock) {
            val bw = 40f * d
            r.set(r.left - 8f * d - bw, r.top, r.left - 8f * d, r.bottom)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = if (appRunning) green else 0xFF5A5C62.toInt()
            c.drawRoundRect(r, 8f * d, 8f * d, p)
            p.style = Paint.Style.FILL; p.color = if (appRunning) green else ink
            val cx = r.centerX(); val cy = r.centerY(); val q = 6f * d
            if (appRunning) c.drawRect(cx - q, cy - q, cx + q, cy + q, p)
            else {
                val tri = android.graphics.Path()
                tri.moveTo(cx - q * 0.8f, cy - q); tri.lineTo(cx + q, cy); tri.lineTo(cx - q * 0.8f, cy + q); tri.close()
                c.drawPath(tri, p)
            }
            hit(RectF(r), onDown = true) { onTransport?.invoke(); update() }
        }

        // the lanes
        val top = pad + hh + 6f * d
        val gap = 7f * d
        val lh = (h - top - pad - 3 * gap) / 4f
        for (i in 0 until 4) drawLane(c, i, pad, top + i * (lh + gap), w - pad, lh)
        // the transposition knob, over everything, beside the finger
        if (knobSlot >= 0) {
            p.color = 0x99101113.toInt(); c.drawRect(0f, 0f, w, h, p)
            knob.draw(c)
        }
    }

    private fun drawLane(c: Canvas, i: Int, x0: Float, y0: Float, x1: Float, lh: Float) {
        val s = bank.slots[i]
        val state = info[4 * i].toInt()
        val at = info[4 * i + 1]
        r.set(x0, y0, x1, y0 + lh)
        p.style = Paint.Style.FILL; p.color = 0xFF1B1C1F.toInt()
        c.drawRoundRect(r, 12f * d, 12f * d, p)
        val inset = 7f * d
        // the button
        val bw = minOf(64f * d, lh - 2 * inset + 8f * d)
        val b = RectF(x0 + inset, y0 + inset, x0 + inset + bw, y0 + lh - inset)
        val (fill, edge, txt, label) = when {
            s.busy -> Quad(0xFF26272B.toInt(), 0xFF5A5C62.toInt(), dim, "…")
            state == 3 -> Quad(green, green, 0xFF10210F.toInt(), tr("JOUE", "PLAYS"))
            state == 4 -> Quad(green, green, 0xFF10210F.toInt(), tr("FIN…", "ENDS…"))
            state == 2 -> Quad(red, red, 0xFF1A0706.toInt(), tr("ATTEND", "WAITS"))
            state == 1 -> Quad(0xFF1A1F1B.toInt(), 0xFF3E7A46.toInt(), 0xFF9FD8A6.toInt(), tr("PRÊTE", "READY"))
            else -> Quad(0xFF0E0F11.toInt(), 0xFF3A3C41.toInt(), dim, tr("VIDE", "EMPTY"))
        }
        p.style = Paint.Style.FILL; p.color = fill
        c.drawRoundRect(b, 10f * d, 10f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = edge
        if (state == 0 && !s.busy) p.pathEffect = dash
        c.drawRoundRect(b, 10f * d, 10f * d, p)
        p.pathEffect = null; p.style = Paint.Style.FILL
        p.typeface = cond; p.textAlign = Paint.Align.CENTER; p.color = txt
        if (s.short.isEmpty()) { p.textSize = 21f * d; c.drawText("${i + 1}", b.centerX(), b.centerY() + 2f * d, p) }
        else {                                       // its own name, as large as it fits
            p.textSize = 15f * d
            while (p.textSize > 10f * d && p.measureText(s.short) > b.width() - 8f * d) p.textSize -= 0.5f * d
            c.drawText(ellipsize(s.short, b.width() - 6f * d), b.centerX(), b.centerY() + 1f * d, p)
        }
        p.textSize = 10.5f * d; c.drawText(label, b.centerX(), b.centerY() + 16f * d, p)
        if (state == 0 && !s.busy) hit(b) { onPick?.invoke(i) }
        else if (!s.busy) {
            // idle (ready, or armed): the tap acts on release, so that a long press can open the start sheet without
            // arming it; a loop that plays stops on the touch itself, and a loop started by touch starts on it
            if ((state == 1 || state == 2) && s.trig != 1) hit(b, onLong = { onTrigger?.invoke(i) }) { Native.loopTap(i); update() }
            else hit(b, onDown = true) { Native.loopTap(i); update() }
        }

        // the rest: name, wave, modes, trigger
        val lx = b.right + 10f * d
        val rx = x1 - inset
        val nameY = y0 + inset + 13f * d
        p.textAlign = Paint.Align.LEFT; p.textSize = 15f * d; p.typeface = cond
        val empty = state == 0 && !s.busy
        val name = when {
            s.missing -> s.name + tr(" (fichier introuvable)", " (file not found)")
            empty -> tr("+ Charger un son (Musique/FM1 Mix)", "+ Load a sound (Music/FM1 Mix)")
            else -> s.name
        }
        p.textSize = 11f * d; p.typeface = Typeface.DEFAULT
        val len = if (!empty && s.seconds > 0f) "%.1f s".format(s.seconds) + (if (Native.loopRendering(i)) tr(" · calcul…", " · working…") else "") else ""
        // the passage button: [ ] at the right of the name row, for a slot that has a file
        var lenRight = rx
        if (!empty && s.uri != null && !s.busy) {
            val pb = RectF(rx - 34f * d, nameY - 16f * d, rx, nameY + 6f * d)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = amber
            c.drawRoundRect(pb, 6f * d, 6f * d, p)
            // two brackets around a short bar: the part of the file
            val cx = pb.centerX(); val cy = pb.centerY()
            p.strokeWidth = 1.6f * d
            c.drawLine(cx - 9f * d, cy - 5f * d, cx - 9f * d, cy + 5f * d, p)
            c.drawLine(cx - 9f * d, cy - 5f * d, cx - 6f * d, cy - 5f * d, p); c.drawLine(cx - 9f * d, cy + 5f * d, cx - 6f * d, cy + 5f * d, p)
            c.drawLine(cx + 9f * d, cy - 5f * d, cx + 9f * d, cy + 5f * d, p)
            c.drawLine(cx + 9f * d, cy - 5f * d, cx + 6f * d, cy - 5f * d, p); c.drawLine(cx + 9f * d, cy + 5f * d, cx + 6f * d, cy + 5f * d, p)
            p.style = Paint.Style.FILL
            c.drawRect(cx - 4f * d, cy - 1f * d, cx + 4f * d, cy + 1f * d, p)
            hit(RectF(pb.left - 4f * d, pb.top - 4f * d, pb.right + 2f * d, pb.bottom + 4f * d)) { onPassage?.invoke(i) }
            lenRight = pb.left - 6f * d
        }
        // its fit to the tempo (it follows it): ≈120 ×1,0, green when it sounds fine, amber stretched too far (a tap: ×2 / ÷2)
        val badge = if (!empty) bank.badge(i) else null
        if (badge != null) {
            p.textSize = 11f * d; p.typeface = Typeface.DEFAULT_BOLD
            val bw2 = p.measureText(badge.first) + 12f * d
            val br = RectF(lenRight - bw2, nameY - 13f * d, lenRight, nameY + 4f * d)
            p.color = if (badge.second) 0xFF1D3321.toInt() else 0xFF3B2A14.toInt(); c.drawRoundRect(br, 6f * d, 6f * d, p)
            p.color = if (badge.second) green else amber; p.textAlign = Paint.Align.CENTER
            c.drawText(badge.first, br.centerX(), nameY, p)
            if (!badge.second) hit(RectF(br.left - 4f * d, br.top - 6f * d, br.right + 4f * d, br.bottom + 6f * d)) { onBadge?.invoke(i) }
            lenRight = br.left - 5f * d
            p.typeface = Typeface.DEFAULT
        }
        val lenW = p.measureText(len) + (rx - lenRight)
        p.color = dim; p.textAlign = Paint.Align.RIGHT; c.drawText(len, lenRight, nameY, p)
        p.textAlign = Paint.Align.LEFT; p.textSize = 15f * d; p.typeface = cond
        p.color = if (empty || s.missing) dim else ink
        c.drawText(ellipsize(name, rx - lx - lenW - 8f * d), lx, nameY, p)
        // the modes and the trigger, at the bottom
        val ch = 22f * d
        val cy = y0 + lh - inset - ch
        var x = lx
        // its direction (a tap: the next), its repeat (a tap: the other), its transposition (held: the knob)
        p.textSize = 12.5f * d; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
        fun chip(label: String, on: Boolean, dashed: Boolean = false, minW: Float = 30f): RectF {
            val mw = maxOf(minW * d, p.measureText(label) + 12f * d)
            r.set(x, cy, x + mw, cy + ch)
            if (dashed && !on) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.pathEffect = dash; p.color = 0xFF5A5C62.toInt()
                c.drawRoundRect(r, 6f * d, 6f * d, p); p.pathEffect = null; p.style = Paint.Style.FILL
            } else {
                p.color = if (on && !empty) 0xFF4A3620.toInt() else 0xFF2A2B30.toInt()
                c.drawRoundRect(r, 6f * d, 6f * d, p)
                if (on && !empty) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = amber; c.drawRoundRect(r, 6f * d, 6f * d, p); p.style = Paint.Style.FILL }
            }
            p.color = if (on && !empty) 0xFFF7C489.toInt() else 0xFFB8B5AE.toInt()
            c.drawText(label, r.centerX(), r.centerY() + 4.5f * d, p)
            val got = RectF(r)
            x = r.right + 3.5f * d
            return got
        }
        // 0.62.0: one chip each again: forward, backward, ping-pong, then the random / glitch chip (a tap: RND, GLT, back to forward)
        for ((k, g) in listOf("→", "←", "↔").withIndex()) {
            val cr = chip(g, s.dir == k, minW = 25f)
            if (!empty) hit(RectF(cr.left - 1f * d, cr.top - 6f * d, cr.right + 1f * d, cr.bottom + 4f * d)) { setDir(i, k) }
        }
        val rnd = s.dir == 3 || s.dir == 4
        val xr = chip(if (s.dir == 3) "RND" else if (s.dir == 4) "GLT" else "✦", rnd, dashed = true, minW = 28f)
        if (!empty) hit(RectF(xr.left - 1f * d, xr.top - 6f * d, xr.right + 1f * d, xr.bottom + 4f * d)) { setDir(i, if (s.dir == 3) 4 else if (s.dir == 4) 0 else 3) }
        val rr = chip(if (s.once) "1×" else "↻", s.once, minW = 26f)
        if (!empty) hit(RectF(rr.left, rr.top - 6f * d, rr.right, rr.bottom + 4f * d)) { mode(i, 1) }
        val semTxt = "♯ " + when { s.semi > 0 -> "+${s.semi}"; s.semi < 0 -> "−${-s.semi}"; else -> "±0" }
        val tr2 = chip(semTxt, s.semi != 0, dashed = true)
        if (!empty && !s.busy) hit(RectF(tr2.left - 2f * d, tr2.top - 6f * d, tr2.right + 2f * d, tr2.bottom + 4f * d), knob = i) {}
        // the red cross after the modes: empties the slot at once (no question: one tap, as asked)
        val delW = 28f * d
        val delR = RectF(x, cy, x + delW, cy + ch)
        if (!empty && !s.busy) {
            p.style = Paint.Style.FILL; p.color = 0xFF3A1A1A.toInt()
            c.drawRoundRect(delR, 6f * d, 6f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.strokeCap = Paint.Cap.ROUND; p.color = 0xFFE5534B.toInt()
            val q = 5.5f * d
            c.drawLine(delR.centerX() - q, delR.centerY() - q, delR.centerX() + q, delR.centerY() + q, p)
            c.drawLine(delR.centerX() - q, delR.centerY() + q, delR.centerX() + q, delR.centerY() - q, p)
            p.strokeCap = Paint.Cap.BUTT; p.style = Paint.Style.FILL
            hit(RectF(delR.left, delR.top - 6f * d, delR.right, delR.bottom + 4f * d)) { bank.clear(i); invalidate() }
            x = delR.right + 6f * d
        }
        var tTxt = if (empty) "—" else LoopBank.trigShort(s)
        p.typeface = cond; p.textSize = 11.5f * d
        if (!empty && s.trig == 0 && p.measureText(tTxt) + 14f * d > rx - x - 4f * d) tTxt = LoopBank.quantName(s.quant).uppercase()   // (short of room: just the step)
        val clock = s.trig == 0
        val tw = minOf(p.measureText(tTxt) + 14f * d, rx - x - 4f * d)
        if (tw > 30f * d) {
            r.set(rx - tw, cy, rx, cy + ch)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d
            p.color = if (clock) 0xFF4E7FB8.toInt() else 0xFF8A6FB0.toInt()
            c.drawRoundRect(r, 6f * d, 6f * d, p)
            p.style = Paint.Style.FILL; p.color = if (clock) 0xFF9CC0EA.toInt() else 0xFFC9B3EA.toInt()
            c.drawText(ellipsize(tTxt, tw - 10f * d), r.centerX(), r.centerY() + 4f * d, p)
            if (!empty) hit(r) { if (s.trig == 0) { bank.nextQuant(i); invalidate() } else onSettings?.invoke(i) }    // (a tap: the next step; another start: its settings)
        }
        // the wave, between
        val wt = nameY + 6f * d
        val wb = cy - 5f * d
        if (wb - wt > 6f * d) {
            val wr = RectF(lx, wt, rx, wb)
            val n = s.wave.size
            val col = when (state) { 3, 4 -> green; 2 -> red; 1 -> 0xFF62D36E.toInt(); else -> 0xFF3A3C41.toInt() }
            if (n > 0 && !empty) {
                val bwid = wr.width() / n
                for (k in 0 until n) {
                    val v = maxOf(0.04f, s.wave[k])
                    val hh = v * wr.height()
                    val played = (k + 0.5f) / n <= at && state >= 3
                    p.color = col; p.alpha = if (played || state == 1) 255 else 120
                    if (state == 1) p.alpha = 150
                    c.drawRect(wr.left + k * bwid + 0.5f, wr.centerY() - hh / 2f, wr.left + (k + 1) * bwid - 0.5f, wr.centerY() + hh / 2f, p)
                }
                p.alpha = 255
                if (state >= 3) {
                    p.color = 0xFFFFFFFF.toInt()
                    val px = wr.left + at * wr.width()
                    c.drawRect(px - 1f * d, wr.top, px + 1f * d, wr.bottom, p)
                }
            } else {
                p.color = 0xFF2A2B30.toInt(); c.drawRect(wr.left, wr.centerY() - 1f * d, wr.right, wr.centerY() + 1f * d, p)
            }
            if (empty) hit(RectF(lx, y0, rx, cy)) { onPick?.invoke(i) } else hit(RectF(lx, y0, rx, cy)) { onSettings?.invoke(i) }
        }
    }

    private data class Quad(val a: Int, val b: Int, val c: Int, val d: String)

    private fun setDir(i: Int, d: Int) {
        val s = bank.slots[i]
        if (s.dir != d) { s.dir = d; bank.apply(i); invalidate() }
    }

    /** 0: the next direction (kept for the others); 1: round and round (↻) or once (1×) */
    private fun mode(i: Int, k: Int) {
        val s = bank.slots[i]
        if (k == 0) s.dir = (s.dir + 1) % 5 else s.once = !s.once
        bank.apply(i)
        invalidate()
    }

    private fun ellipsize(t: String, maxW: Float): String {
        if (p.measureText(t) <= maxW) return t
        var n = t.length
        while (n > 1 && p.measureText(t.substring(0, n) + "…") > maxW) n--
        return t.substring(0, n) + "…"
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // (the first that holds the point: the chips are listed before the lane's body)
                val h = hits.firstOrNull { it.rect.contains(e.x, e.y) }
                if (h != null && h.knob >= 0) {
                    // ♯ held: the knob beside the finger (on its left: the hand does not hide it), its neighbours made ahead
                    knobSlot = h.knob
                    val sem = bank.slots[knobSlot].semi
                    knob.show(e.x, e.y, sem + 12, false, width.toFloat(), height.toFloat())
                    Native.loopPrerender(knobSlot, LoopTempo.semis(sem, bank.slots[knobSlot].cents), 3)
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    downAt = null
                    invalidate()
                    return true
                }
                longFired = false
                if (h != null && h.onDown) { performClick(); h.f(); downAt = null } else downAt = h
                if (h?.onLong != null) postDelayed(longPress, 500)
                return true
            }
            MotionEvent.ACTION_UP -> if (knobSlot >= 0) {
                // let go: the value stays (kept with the slot's settings), the knob goes
                val i = knobSlot
                knobSlot = -1; knob.hide()
                bank.slots[i].semi = knob.index - 12
                bank.apply(i)
                invalidate()
            } else {
                removeCallbacks(longPress)
                val h = hits.firstOrNull { it.rect.contains(e.x, e.y) }
                if (!longFired && h != null && h.rect == downAt?.rect) { performClick(); h.f() }   // (redrawn meanwhile: the same place)
                downAt = null; longFired = false
            }
            MotionEvent.ACTION_MOVE -> if (knobSlot >= 0) {
                if (knob.move(e.y)) {
                    // a step: heard at once (made ahead), felt, and its neighbours made in turn
                    val s = bank.slots[knobSlot]
                    val sem = knob.index - 12
                    Native.loopRender(knobSlot, bank.factor(knobSlot), LoopTempo.semis(sem, s.cents))
                    Native.loopPrerender(knobSlot, LoopTempo.semis(sem, s.cents), 3)
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    invalidate()
                }
            } else if (downAt?.onLong != null && !downAt!!.rect.contains(e.x, e.y)) removeCallbacks(longPress)
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress); downAt = null
                if (knobSlot >= 0) { val i = knobSlot; knobSlot = -1; knob.hide(); bank.slots[i].semi = knob.index - 12; bank.apply(i); invalidate() }
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
