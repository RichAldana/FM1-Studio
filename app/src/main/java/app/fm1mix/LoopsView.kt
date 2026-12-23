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
 * 0.90 (option A): ▾ at the end of a lane opens its drawer under it (one at a time; the other lanes go thin): four
 * tabs, JEU (direction, repeat, volume, pan), SON (♯, cents, A D S R, the EQ's three bands), TEMPS (follows the tempo,
 * its own tempo, the clock followed, the passage), DÉPART (its start's step and kind, its stop, all its settings).
 * A knob: pressed then turned (the finger up or down), as the transposition; a double tap: back to its default.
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
    /** 0.90: the slot whose drawer is open (-1 none), its tab; its own tempo's page */
    var open = -1
    private var tab = 0
    var onOrigin: ((Int) -> Unit)? = null

    /** a knob of the drawer: its name, the values it steps through (shown), where it is, its default, what a step does
     *  ([live]: while turning; else only when let go), and once let go */
    private class Ctrl(val name: String, val labels: List<String>, val index: () -> Int, val def: Int, val set: (Int) -> Unit, val done: () -> Unit = {})
    private val ctrls = mutableListOf<Ctrl>()
    /** the drawer's knob held (-1 none), when it was pressed, whether it turned; the last tap (a double tap: its default) */
    private var ctrlHeld = -1
    private var ctrlAt = 0L
    private var ctrlTurned = false
    private var lastTapCtrl = -1
    private var lastTapAt = 0L
    private val mini = FloatKnob(ctx.resources.displayMetrics.density)

    /** the transposition knob: the slot held (-1 none) */
    private var knobSlot = -1
    private val knob = FloatKnob(ctx.resources.displayMetrics.density).apply {
        labels = (-12..12).map { if (it > 0) "+$it" else if (it < 0) "−${-it}" else "±0" }
        title = tr("demi-tons", "semitones")
    }

    private val info = FloatArray(16)
    private val tempo = FloatArray(3)
    private val tempoRect = RectF()
    private var tempoLive = false
    private val bpmGesture = BpmHold(this, ctx.resources.displayMetrics.density) { tempo[0] }
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val cond = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val dash = DashPathEffect(floatArrayOf(6f * d, 4f * d), 0f)
    /** what a touch takes: its place, whether it acts as the finger lands (the slots' buttons: on time) or lifts */
    private class Hit(val rect: RectF, val onDown: Boolean, val onLong: (() -> Unit)?, val knob: Int, val f: () -> Unit, val ctrl: Int = -1)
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
        System.arraycopy(info, 0, was, 0, info.size)
        val bpm = tempo[0]; val who = tempo[2]; val lit = beatLit(); val ran = appRunning
        Native.loopInfo(info)
        Native.fxInfo(tempo)
        appRunning = appClock && Native.appRunning()
        // 0.99: drawn when something it shows moved; else 4 times a second (a sound being read, a render being made)
        if (++idle >= 8 || !was.contentEquals(info) || tempo[0] != bpm || tempo[2] != who || beatLit() != lit || appRunning != ran) { idle = 0; invalidate() }
    }
    private val was = FloatArray(info.size)
    private var idle = 0
    /** the beat's light: on for the first fifth of each beat */
    private fun beatLit() = (tempo[1] - Math.floor(tempo[1].toDouble())).toFloat() < 0.2f

    private fun hit(rect: RectF, onDown: Boolean = false, onLong: (() -> Unit)? = null, knob: Int = -1, ctrl: Int = -1, f: () -> Unit) { hits.add(Hit(RectF(rect), onDown, onLong, knob, f, ctrl)) }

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
        val onBeat = beatLit()
        p.color = if (onBeat) (if (midi) green else amber) else 0xFF3E4045.toInt()
        c.drawCircle(r.left + 12f * d, r.centerY(), 3.5f * d, p)
        p.color = ink; c.drawText(tTxt, r.centerX() + 6f * d, r.centerY() + 4.5f * d, p)
        // 0.89: a tap TAP, held a knob, held and let go unturned the starting BPM (BpmHold.kt, as on the effects panel)
        tempoRect.set(r); tempoLive = !midi || appClock
        Bpm.note(tempo[0])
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
        if (open !in 0..3 || bank.slots[open].uri == null) { open = -1 }
        ctrls.clear()
        if (open < 0) for (i in 0 until 4) drawLane(c, i, pad, top + i * (lh + gap), w - pad, lh)
        else {
            // the open lane as it is, its drawer under it, the others thin
            val thin = 38f * d
            val big = maxOf(lh, 84f * d)
            val drawerH = h - top - pad - big - 3 * thin - 4 * gap
            var y = top
            for (i in 0 until 4) {
                if (i == open) {
                    drawLane(c, i, pad, y, w - pad, big); y += big + gap
                    drawDrawer(c, i, pad, y, w - pad, drawerH); y += drawerH + gap
                } else { drawThin(c, i, pad, y, w - pad, thin); y += thin + gap }
            }
        }
        // the transposition knob, over everything, beside the finger
        if (knobSlot >= 0) {
            p.color = 0x99101113.toInt(); c.drawRect(0f, 0f, w, h, p)
            knob.draw(c)
        }
        if (ctrlHeld >= 0) {
            p.color = 0x99101113.toInt(); c.drawRect(0f, 0f, w, h, p)
            mini.draw(c)
        }
        bpmGesture.draw(c)
    }

    /** a lane, thin (another one's drawer is open): its button (it plays as usual), its name, ▾ */
    private fun drawThin(c: Canvas, i: Int, x0: Float, y0: Float, x1: Float, th: Float) {
        val s = bank.slots[i]
        val state = info[4 * i].toInt()
        r.set(x0, y0, x1, y0 + th)
        p.style = Paint.Style.FILL; p.color = 0xFF1B1C1F.toInt(); c.drawRoundRect(r, 10f * d, 10f * d, p)
        val b = RectF(x0 + 5f * d, y0 + 4f * d, x0 + 5f * d + 64f * d, y0 + th - 4f * d)
        val (fill, txt) = when (state) { 3, 4 -> green to 0xFF10210F.toInt(); 2 -> red to 0xFF1A0706.toInt(); 1 -> 0xFF1A1F1B.toInt() to 0xFF9FD8A6.toInt(); else -> 0xFF0E0F11.toInt() to dim }
        p.color = fill; c.drawRoundRect(b, 8f * d, 8f * d, p)
        p.typeface = cond; p.textAlign = Paint.Align.CENTER; p.textSize = 14f * d; p.color = txt
        c.drawText(s.short.ifEmpty { "${i + 1}" }, b.centerX(), b.centerY() + 5f * d, p)
        val empty = state == 0 && !s.busy
        if (empty) hit(b) { onPick?.invoke(i) }
        else if (!s.busy) hit(b, onDown = true) { Native.loopTap(i); update() }
        p.textAlign = Paint.Align.LEFT; p.textSize = 14f * d; p.color = if (empty) dim else ink
        val ax = x1 - 34f * d
        c.drawText(ellipsize(if (empty) tr("+ Charger un son", "+ Load a sound") else s.name, ax - b.right - 16f * d), b.right + 10f * d, b.centerY() + 5f * d, p)
        if (empty) { hit(RectF(b.right, y0, x1, y0 + th)) { onPick?.invoke(i) }; return }
        r.set(ax, y0 + 6f * d, x1 - 5f * d, y0 + th - 6f * d)
        p.color = 0xFF2A2B30.toInt(); c.drawRoundRect(r, 6f * d, 6f * d, p)
        p.textAlign = Paint.Align.CENTER; p.color = amber; p.textSize = 13f * d; c.drawText("▾", r.centerX(), r.centerY() + 4.5f * d, p)
        hit(RectF(b.right, y0, x1, y0 + th)) { open = i; invalidate() }
    }

    private val tabNames get() = listOf(tr("JEU", "PLAY"), tr("SON", "SOUND"), tr("TEMPS", "TIME"), tr("DÉPART", "START"))

    /** a lane's drawer: its tabs, then the tab's chips and knobs */
    private fun drawDrawer(c: Canvas, i: Int, x0: Float, y0: Float, x1: Float, dh: Float) {
        val s = bank.slots[i]
        r.set(x0, y0, x1, y0 + dh)
        p.style = Paint.Style.FILL; p.color = 0xFF222327.toInt(); c.drawRoundRect(r, 12f * d, 12f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0xFF4E4330.toInt(); c.drawRoundRect(r, 12f * d, 12f * d, p)
        p.style = Paint.Style.FILL
        val pad = 7f * d
        // the tabs
        val tabH = 26f * d
        val tw = (x1 - x0 - 2 * pad - 3 * 5f * d) / 4f
        for ((k, n) in tabNames.withIndex()) {
            r.set(x0 + pad + k * (tw + 5f * d), y0 + pad, x0 + pad + k * (tw + 5f * d) + tw, y0 + pad + tabH)
            p.color = if (k == tab) amber else 0xFF34363B.toInt(); c.drawRoundRect(r, 7f * d, 7f * d, p)
            p.typeface = cond; p.textSize = 12.5f * d; p.textAlign = Paint.Align.CENTER; p.color = if (k == tab) 0xFF1E1F22.toInt() else ink
            c.drawText(n, r.centerX(), r.centerY() + 4.5f * d, p)
            hit(RectF(r)) { tab = k; invalidate() }
        }
        val top = y0 + pad + tabH + 8f * d
        val area = RectF(x0 + pad, top, x1 - pad, y0 + dh - pad)
        val chips = ArrayList<Triple<String, Boolean, () -> Unit>>()
        val knobs = ArrayList<Ctrl>()
        fun pct(v: Int) = "$v %"
        fun dbs(v: Int) = if (v > 0) "+$v" else "$v"
        fun ms(v: Int) = if (v >= 1000) "%.1f s".format(v / 1000f).replace(".0 s", " s") else "$v ms"
        fun near(list: List<Int>, v: Int) = list.indices.minByOrNull { Math.abs(list[it] - v) } ?: 0
        val eq = (-12..12).toList()
        when (tab) {
            0 -> {
                for ((k, g) in listOf("→", "←", "↔", "RND", "GLT").withIndex()) chips += Triple(g, s.dir == k) { setDir(i, k) }
                chips += Triple(if (s.once) tr("1× une fois", "1× once") else tr("↻ en boucle", "↻ looped"), s.once) { mode(i, 1) }
                val vols = (0..150 step 5).toList()
                knobs += Ctrl(tr("VOLUME", "VOLUME"), vols.map { pct(it) }, { near(vols, s.volPct) }, vols.indexOf(100), { k -> s.volPct = vols[k]; bank.applySound(i) })
                val pans = (-100..100 step 5).toList()
                knobs += Ctrl("PAN", pans.map { if (it == 0) "C" else if (it < 0) "G ${-it}" else "D $it" }, { near(pans, s.panPct) }, pans.indexOf(0), { k -> s.panPct = pans[k]; bank.applySound(i) })
            }
            1 -> {
                val sems = (-12..12).toList()
                knobs += Ctrl("♯", sems.map { if (it > 0) "+$it" else if (it < 0) "−${-it}" else "±0" }, { s.semi + 12 }, 12,
                    { k -> Native.loopRender(i, bank.factor(i), LoopTempo.semis(k - 12, s.cents)); Native.loopPrerender(i, LoopTempo.semis(k - 12, s.cents), 3); s.semi = k - 12 },
                    { bank.apply(i) })
                val cents = (-50..50).toList()
                knobs += Ctrl("CENTS", cents.map { dbs(it) }, { s.cents + 50 }, 50, { k -> s.cents = k - 50 }, { bank.apply(i) })
                val atk = listOf(1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000)
                knobs += Ctrl("ATT", atk.map { ms(it) }, { near(atk, s.atkMs) }, atk.indexOf(2), { k -> s.atkMs = atk[k]; bank.applySound(i) })
                val dec = listOf(0, 10, 20, 50, 100, 200, 500, 1000, 2000)
                knobs += Ctrl("DÉC", dec.map { if (it == 0) "—" else ms(it) }, { near(dec, s.decMs) }, 0, { k -> s.decMs = dec[k]; bank.applySound(i) })
                val sus = (0..100 step 5).toList()
                knobs += Ctrl("SUS", sus.map { pct(it) }, { near(sus, s.susPct) }, sus.indexOf(100), { k -> s.susPct = sus[k]; bank.applySound(i) })
                val rel = listOf(1, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 4000)
                knobs += Ctrl("REL", rel.map { ms(it) }, { near(rel, s.relMs) }, rel.indexOf(5), { k -> s.relMs = rel[k]; bank.applySound(i) })
                knobs += Ctrl(tr("GRAVE", "LOW"), eq.map { dbs(it) + " dB" }, { s.eqLo + 12 }, 12, { k -> s.eqLo = k - 12; bank.applyEq(i) })
                knobs += Ctrl(tr("MÉD", "MID"), eq.map { dbs(it) + " dB" }, { s.eqMid + 12 }, 12, { k -> s.eqMid = k - 12; bank.applyEq(i) })
                knobs += Ctrl(tr("AIGU", "HIGH"), eq.map { dbs(it) + " dB" }, { s.eqHi + 12 }, 12, { k -> s.eqHi = k - 12; bank.applyEq(i) })
            }
            2 -> {
                chips += Triple(if (s.follow) tr("✓ Suit le tempo", "✓ Follows the tempo") else tr("Suit le tempo", "Follows the tempo"), s.follow) { s.follow = !s.follow; bank.apply(i); invalidate() }
                chips += Triple(tr("Son tempo : %.0f BPM", "Its tempo: %.0f BPM").format(bank.origin(i)), false) { onOrigin?.invoke(i) }
                chips += Triple(tr("Horloge : ", "Clock: ") + when (s.sync) { 1 -> "FM-1"; 2 -> tr("émulé", "emulated"); else -> "master" }, s.sync != 0) {
                    s.sync = (s.sync + 1) % 3; bank.apply(i); invalidate() }
                chips += Triple(tr("[ ] Passage %.1f → %.1f s", "[ ] Passage %.1f → %.1f s").format(s.from, s.to), false) { onPassage?.invoke(i) }
            }
            else -> {
                chips += Triple(LoopBank.trigShort(s), s.trig == 0) { if (s.trig == 0) { bank.nextQuant(i); invalidate() } else onTrigger?.invoke(i) }
                chips += Triple(tr("Mode de départ…", "Kind of start…"), false) { onTrigger?.invoke(i) }
                chips += Triple(tr("Arrêt : ", "Stop: ") + when (s.stop) { 0 -> tr("tout de suite", "at once"); 2 -> tr("fin du passage", "end of pass"); else -> tr("même pas", "same step") }, s.stop != 1) {
                    s.stop = when (s.stop) { 1 -> 0; 0 -> 2; else -> 1 }; bank.apply(i); invalidate() }
                chips += Triple(tr("Tous ses réglages…", "All its settings…"), false) { onSettings?.invoke(i) }
            }
        }
        // the chips, in rows
        var cx = area.left
        var cy = area.top
        val chH = 28f * d
        p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 12.5f * d; p.textAlign = Paint.Align.CENTER
        for ((label, on, f) in chips) {
            val cw = maxOf(34f * d, p.measureText(label) + 16f * d)
            if (cx + cw > area.right && cx > area.left) { cx = area.left; cy += chH + 6f * d }
            r.set(cx, cy, minOf(cx + cw, area.right), cy + chH)
            p.color = if (on) 0xFF4A3620.toInt() else 0xFF2E2F34.toInt(); c.drawRoundRect(r, 7f * d, 7f * d, p)
            if (on) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = amber; c.drawRoundRect(r, 7f * d, 7f * d, p); p.style = Paint.Style.FILL }
            p.color = if (on) 0xFFF7C489.toInt() else ink
            c.drawText(ellipsize(label, r.width() - 10f * d), r.centerX(), r.centerY() + 4.5f * d, p)
            hit(RectF(r)) { f(); invalidate() }
            cx = r.right + 6f * d
        }
        if (chips.isNotEmpty()) cy += chH + 10f * d
        // the knobs, in a grid (up to 5 a row)
        if (knobs.isEmpty()) return
        val perRow = minOf(5, maxOf(3, (area.width() / (64f * d)).toInt()))
        val rows = (knobs.size + perRow - 1) / perRow
        val cellW = area.width() / perRow
        val cellH = minOf(92f * d, (area.bottom - cy) / rows)
        if (cellH < 34f * d) return
        // its name and value on one line under it (two when there is room)
        val two = cellH >= 70f * d
        val under = if (two) 30f * d else 17f * d
        val rad = minOf(cellW * 0.32f, (cellH - under - 4f * d) / 2f).coerceAtLeast(8f * d)
        for ((k, ct) in knobs.withIndex()) {
            val col = k % perRow; val row = k / perRow
            val kx = area.left + cellW * (col + 0.5f)
            val ky = cy + row * cellH + rad + 2f * d
            val n = ct.labels.size
            val idx = ct.index().coerceIn(0, n - 1)
            val frac = if (n > 1) idx / (n - 1f) else 0f
            p.style = Paint.Style.FILL; p.color = 0xFF2A2B30.toInt(); c.drawCircle(kx, ky, rad, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0xFF46484E.toInt(); c.drawCircle(kx, ky, rad, p)
            p.strokeWidth = 3.5f * d; p.strokeCap = Paint.Cap.ROUND
            val changed = idx != ct.def
            p.color = if (changed) amber else 0xFF6B6D73.toInt()
            r.set(kx - rad + 4f * d, ky - rad + 4f * d, kx + rad - 4f * d, ky + rad - 4f * d)
            c.drawArc(r, 135f, 270f * frac, false, p)
            val a = Math.toRadians(135.0 + 270.0 * frac)
            p.strokeWidth = 2f * d; p.color = ink
            c.drawLine(kx, ky, kx + Math.cos(a).toFloat() * (rad - 6f * d), ky + Math.sin(a).toFloat() * (rad - 6f * d), p)
            p.strokeCap = Paint.Cap.BUTT; p.style = Paint.Style.FILL
            p.typeface = cond; p.textAlign = Paint.Align.CENTER
            if (two) {
                p.textSize = 10.5f * d; p.color = dim; c.drawText(ct.name, kx, ky + rad + 12f * d, p)
                p.textSize = 12f * d; p.color = if (changed) 0xFFF7C489.toInt() else ink; c.drawText(ct.labels[idx], kx, ky + rad + 25f * d, p)
            } else {
                p.textSize = 11.5f * d; p.color = if (changed) 0xFFF7C489.toInt() else ink
                c.drawText(ellipsize(ct.name + " " + ct.labels[idx], cellW - 4f * d), kx, ky + rad + 14f * d, p)
            }
            ctrls += ct
            hit(RectF(area.left + cellW * col, cy + row * cellH, area.left + cellW * (col + 1), cy + (row + 1) * cellH), ctrl = ctrls.size - 1) {}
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
        // 0.90: ▾ its drawer (▴ open), at the very right
        var rxT = rx
        if (!empty && !s.busy) {
            val ar = RectF(rx - 30f * d, cy, rx, cy + ch)
            p.style = Paint.Style.FILL; p.color = if (open == i) 0xFF4A3620.toInt() else 0xFF2A2B30.toInt(); c.drawRoundRect(ar, 6f * d, 6f * d, p)
            if (open == i) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = amber; c.drawRoundRect(ar, 6f * d, 6f * d, p); p.style = Paint.Style.FILL }
            p.color = amber; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 13f * d
            c.drawText(if (open == i) "▴" else "▾", ar.centerX(), ar.centerY() + 4.5f * d, p)
            hit(RectF(ar.left - 2f * d, ar.top - 6f * d, ar.right + 2f * d, ar.bottom + 4f * d)) { open = if (open == i) -1 else i; invalidate() }
            rxT = ar.left - 5f * d
        }
        var tTxt = if (empty) "—" else LoopBank.trigShort(s)
        p.typeface = cond; p.textSize = 11.5f * d
        if (!empty && s.trig == 0 && p.measureText(tTxt) + 14f * d > rxT - x - 4f * d) tTxt = LoopBank.quantName(s.quant).uppercase()   // (short of room: just the step)
        val clock = s.trig == 0
        val tw = minOf(p.measureText(tTxt) + 14f * d, rxT - x - 4f * d)
        if (tw > 30f * d) {
            r.set(rxT - tw, cy, rxT, cy + ch)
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
                if (tempoLive && tempoRect.contains(e.x, e.y)) { bpmGesture.down(e.x, e.y); return true }
                // (the first that holds the point: the chips are listed before the lane's body)
                val h = hits.firstOrNull { it.rect.contains(e.x, e.y) }
                if (h != null && h.ctrl >= 0 && h.ctrl < ctrls.size) {
                    // a drawer's knob: pressed, it floats beside the finger; turned by going up or down
                    ctrlHeld = h.ctrl; ctrlAt = System.currentTimeMillis(); ctrlTurned = false
                    val ct = ctrls[ctrlHeld]
                    mini.labels = ct.labels; mini.title = ct.name
                    mini.stepDp = if (ct.labels.size > 40) 6f else if (ct.labels.size > 20) 10f else 16f
                    mini.show(e.x, e.y, ct.index().coerceIn(0, ct.labels.size - 1), false, width.toFloat(), height.toFloat())
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    downAt = null
                    invalidate()
                    return true
                }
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
            MotionEvent.ACTION_UP -> if (bpmGesture.up()) {
                update()
            } else if (ctrlHeld >= 0) {
                val k = ctrlHeld
                ctrlHeld = -1; mini.hide()
                val ct = ctrls.getOrNull(k)
                if (ct != null) {
                    if (ctrlTurned) ct.done()
                    else if (System.currentTimeMillis() - ctrlAt < 300) {
                        // a tap; two: back to its default
                        val now = System.currentTimeMillis()
                        if (lastTapCtrl == k && now - lastTapAt < 450) {
                            ct.set(ct.def); ct.done(); lastTapCtrl = -1
                            performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                        } else { lastTapCtrl = k; lastTapAt = now }
                    }
                }
                invalidate()
            } else if (knobSlot >= 0) {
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
            MotionEvent.ACTION_MOVE -> if (bpmGesture.active) {
                bpmGesture.move(e.x, e.y)
            } else if (ctrlHeld >= 0) {
                if (mini.move(e.y)) {
                    ctrls.getOrNull(ctrlHeld)?.set(mini.index)
                    ctrlTurned = true
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    invalidate()
                }
            } else if (knobSlot >= 0) {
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
                bpmGesture.cancel()
                if (ctrlHeld >= 0) { ctrls.getOrNull(ctrlHeld)?.let { if (ctrlTurned) it.done() }; ctrlHeld = -1; mini.hide() }
                removeCallbacks(longPress); downAt = null
                if (knobSlot >= 0) { val i = knobSlot; knobSlot = -1; knob.hide(); bank.slots[i].semi = knob.index - 12; bank.apply(i); invalidate() }
            }
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }
}
