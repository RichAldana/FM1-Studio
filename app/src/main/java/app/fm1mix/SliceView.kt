package app.fm1mix

/*
 * FM1 Mix, the slicer's screen, drawn as the loop player's passage screen (PassageView.kt): the whole file with a
 * window to drag, the window in large with its markers as handles, start / length / end of the chosen slice, chips,
 * the magnet, and one big listen button. The slicing itself stays in SlicerModel.kt (SLOOP's CHOP panel).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

/**
 * What it shows is the [model]'s analysis (the sound in mono at Chop.RATE): every position here is in that domain.
 *  - the whole file at the top, the window on it: drag it along ("VUE" chips set how much the window holds);
 *  - the window in large: bar lines from the first marker at the tempo set, the attacks marked, the slices tinted
 *    (kept: amber, left out: dim, chosen: brighter); drag a marker's handle; touch a slice: choose and hear it; long
 *    press: keep it or leave it out;
 *  - start, length and end of the chosen slice, with ◀ ▶ (10 ms) on the start and the end;
 *  - chips to place markers (attacks, TAP while listening, grid, equal parts, clear), the magnet, listen.
 * The activity answers the buttons through the callbacks.
 */
class SliceView(ctx: Context) : View(ctx) {
    var onBack: (() -> Unit)? = null
    var onMenu: (() -> Unit)? = null
    var onPlay: ((all: Boolean) -> Unit)? = null
    var onStop: (() -> Unit)? = null
    var onTap: (() -> Unit)? = null
    var onAttacks: (() -> Unit)? = null
    var onGrid: (() -> Unit)? = null
    var onParts: (() -> Unit)? = null
    var onClear: (() -> Unit)? = null
    /** the markers or the chosen slice changed (the activity keeps its menu in step) */
    var onChanged: (() -> Unit)? = null
    /** a slice chosen by a touch: hear it */
    var onChosen: (() -> Unit)? = null

    var model: SlicerModel? = null
        set(v) { field = v; wa = 0; span = 0; peaksAll = FloatArray(0); onsets = IntArray(0); if (v != null) recompute(); invalidate() }
    var title = ""
    var subtitle = ""
    /** shown instead of the screen while the file is read or when it cannot be (null: the screen) */
    var message: String? = null
        set(v) { field = v; postInvalidate() }
    var playhead = -1
    var playing = false
    /** the tempo of the bar lines (BPM) */
    var bpm = 120.0
    /** the sensitivity the attacks are marked with (1..10) */
    var sens = 5
        set(v) { field = v; if (model != null) onsets = Chop.hits(model!!.x, model!!.nov, v); invalidate() }
    /** 0: markers let go land on the nearest attack, 1: where they are let go */
    var magnet = 0

    // the window: its first sample and its length (0: the whole file)
    private var wa = 0
    private var span = 0
    private var peaksAll = FloatArray(0)
    private var peaksWin = FloatArray(0)
    private var onsets = IntArray(0)
    private var loudest = 1e-9

    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val cond = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val amber = 0xFFF29B38.toInt()
    private val ink = 0xFFD9D6CE.toInt()
    private val dim = 0xFF8E8C87.toInt()
    private val green = 0xFF62D36E.toInt()
    private val red = 0xFFE5534B.toInt()

    private val ovRect = RectF()
    private val zoomRect = RectF()
    private class Hit(val rect: RectF, val f: () -> Unit)
    private val hits = mutableListOf<Hit>()

    init { contentDescription = tr("Découpeur", "Slicer") }

    private fun total() = model?.x?.size ?: 0
    private fun winLen() = if (span <= 0) total() else minOf(span, total())
    private fun winEnd() = wa + winLen()

    private fun recompute() {
        val m = model ?: return
        loudest = 1e-9
        for (v in m.x) loudest = maxOf(loudest, abs(v))
        peaksAll = peaks(m.x, 0, m.x.size, 300)
        onsets = Chop.hits(m.x, m.nov, sens)
        rezoom()
    }

    private fun rezoom() {
        val m = model ?: return
        val bins = maxOf(60, ((width - 28f * d) / (2f * d)).toInt())
        peaksWin = peaks(m.x, wa, winEnd(), bins)
    }

    private fun peaks(x: DoubleArray, a: Int, b: Int, n: Int): FloatArray {
        val out = FloatArray(n)
        val pk = loudest
        for (k in 0 until n) {
            val i0 = a + ((b - a).toLong() * k / n).toInt()
            val i1 = maxOf(i0 + 1, a + ((b - a).toLong() * (k + 1) / n).toInt())
            var v = 0.0
            for (i in i0 until minOf(i1, x.size)) v = maxOf(v, abs(x[i]))
            out[k] = (v / pk).toFloat()
        }
        return out
    }

    /** seconds of the window ([secs] 0: all) */
    private fun setSpan(secs: Int) {
        val t = total()
        span = if (secs <= 0 || secs * Chop.RATE >= t) 0 else secs * Chop.RATE
        wa = wa.coerceIn(0, maxOf(0, t - winLen()))
        rezoom(); invalidate()
    }

    private fun time(pos: Int): String {
        val s = pos.toDouble() / Chop.RATE
        val m = (s / 60).toInt()
        return "%d:%05.2f".format(m, s - m * 60).replace('.', ',')
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { if (model != null) rezoom() }

    override fun onDraw(c: Canvas) {
        hits.clear()
        c.drawColor(0xFF1E1F22.toInt())
        c.translate(paddingLeft.toFloat(), paddingTop.toFloat())
        val w = (width - paddingLeft - paddingRight).toFloat()
        val h = (height - paddingTop - paddingBottom).toFloat()
        val pad = 14f * d
        var y = pad
        // the header: back, the title, the menu
        r.set(pad, y, pad + 40f * d, y + 40f * d)
        box(c, r, 0xFF26272B.toInt(), 0xFF3A3C41.toInt(), 10f)
        p.color = ink; p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f * d; p.strokeCap = Paint.Cap.ROUND
        c.drawLine(r.centerX() + 4f * d, r.centerY() - 7f * d, r.centerX() - 4f * d, r.centerY(), p)
        c.drawLine(r.centerX() - 4f * d, r.centerY(), r.centerX() + 4f * d, r.centerY() + 7f * d, p)
        p.style = Paint.Style.FILL
        hits.add(Hit(RectF(r)) { onBack?.invoke() })
        p.typeface = cond; p.textSize = 17f * d
        val menuT = tr("Menu", "Menu")
        val mw = p.measureText(menuT) + 34f * d
        r.set(w - pad - mw, y, w - pad, y + 40f * d)
        box(c, r, amber, 0, 10f)
        p.color = 0xFF1E1F22.toInt(); p.textAlign = Paint.Align.CENTER
        c.drawText(menuT, r.centerX(), r.centerY() + 6f * d, p)
        hits.add(Hit(RectF(r)) { onMenu?.invoke() })
        p.textAlign = Paint.Align.LEFT; p.color = ink; p.textSize = 17f * d
        c.drawText(ellipsize(title.ifEmpty { tr("Découpeur", "Slicer") }, r.left - pad - 64f * d), pad + 52f * d, y + 18f * d, p)
        p.typeface = Typeface.DEFAULT; p.textSize = 11f * d; p.color = dim
        c.drawText(ellipsize(subtitle, r.left - pad - 64f * d), pad + 52f * d, y + 35f * d, p)
        y += 52f * d

        val m = model
        if (m == null || message != null) {
            p.textAlign = Paint.Align.CENTER; p.textSize = 15f * d; p.color = ink
            c.drawText(message ?: tr("Ouvre un enregistrement (Menu)", "Open a recording (Menu)"), w / 2f, h / 2f, p)
            return
        }

        // the whole file
        label(c, tr("TOUT LE FICHIER · glisse la fenêtre", "THE WHOLE FILE · drag the window"), pad, y + 10f * d); y += 18f * d
        ovRect.set(pad, y, w - pad, y + 64f * d)
        box(c, ovRect, 0xFF141517.toInt(), 0, 8f)
        val t = total()
        drawPeaks(c, peaksAll, ovRect, 0, t, 0xFF5A5B60.toInt(), amber, wa, winEnd())
        for (mk in m.marks) { p.color = 0x88F29B38.toInt(); val x = ovRect.left + ovRect.width() * mk / t; c.drawRect(x, ovRect.top, x + 1f * d, ovRect.bottom, p) }
        val wx0 = ovRect.left + ovRect.width() * wa / t
        val wx1 = maxOf(wx0 + 3f * d, ovRect.left + ovRect.width() * winEnd() / t)
        r.set(wx0, ovRect.top, wx1, ovRect.bottom)
        p.color = 0x24F29B38; c.drawRect(r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = amber; c.drawRoundRect(r, 4f * d, 4f * d, p); p.style = Paint.Style.FILL
        y += 64f * d
        p.textSize = 10f * d; p.color = dim
        for (k in 0..4) {
            p.textAlign = if (k == 0) Paint.Align.LEFT else if (k == 4) Paint.Align.RIGHT else Paint.Align.CENTER
            c.drawText(time(t * k / 4).substringBefore(','), ovRect.left + ovRect.width() * k / 4, y + 12f * d, p)
        }
        y += 22f * d

        // the window, large
        label(c, tr("LES MORCEAUX · touche pour écouter, appui long : garder ou écarter", "THE SLICES · touch to hear, long press: keep or leave out"), pad, y + 10f * d); y += 18f * d
        val fixedBelow = (10 + 86 + 10 + 18 + 34 + 18 + 34 + 44 + 52 + 14 + 6) * d
        zoomRect.set(pad, y, w - pad, maxOf(y + 100f * d, h - pad - fixedBelow))
        box(c, zoomRect, 0xFF141517.toInt(), 0, 10f)
        val a = wa
        val len = maxOf(1, winLen())
        fun zx(f: Int) = zoomRect.left + zoomRect.width() * (f - a).toFloat() / len
        val pieces = m.pieces()
        c.save(); c.clipRect(zoomRect)
        for (pc in pieces) {
            if (pc.end < a || pc.start > a + len) continue
            r.set(zx(pc.start), zoomRect.top, zx(pc.end), zoomRect.bottom)
            p.color = when { pc.i == m.sel -> 0x55F29B38; pc.off -> 0x22FFFFFF; else -> 0x22F29B38 }
            c.drawRect(r, p)
        }
        // bar and beat lines from the first marker (or the start)
        val beat = 60.0 / maxOf(30.0, bpm) * Chop.RATE
        val origin = if (m.marks.isEmpty()) 0 else m.marks[0]
        var k = maxOf(0, Math.floor((a - origin) / beat).toInt())
        while (k < 4000) {
            val f = origin + (k * beat).toInt()
            if (f > a + len) break
            if (f >= a) {
                val x = zx(f)
                val isBar = k % 4 == 0
                p.color = if (isBar) 0xFF5A5C62.toInt() else 0xFF2E3035.toInt()
                c.drawRect(x, zoomRect.top, x + (if (isBar) 1.2f else 0.8f) * d, zoomRect.bottom, p)
                if (isBar) { p.textAlign = Paint.Align.LEFT; p.textSize = 10f * d; p.color = dim; c.drawText("${k / 4 + 1}", x + 4f * d, zoomRect.top + 13f * d, p) }
            }
            k++
        }
        c.restore()
        val wave = RectF(zoomRect.left + 2f * d, zoomRect.top + 20f * d, zoomRect.right - 2f * d, zoomRect.bottom - 12f * d)
        drawPeaks(c, peaksWin, wave, a, a + len, 0xFF6B6D72.toInt(), ink, -1, -1, pieces)
        // the attacks
        p.color = 0xFF9CC0EA.toInt()
        val tri = Path()
        for (o in onsets) {
            if (o < a || o > a + len) continue
            val x = zx(o)
            tri.reset(); tri.moveTo(x - 4f * d, zoomRect.bottom - 2f * d); tri.lineTo(x + 4f * d, zoomRect.bottom - 2f * d); tri.lineTo(x, zoomRect.bottom - 8f * d); tri.close()
            c.drawPath(tri, p)
        }
        // the markers: a line, a number, a grip (as the passage's handles)
        p.textAlign = Paint.Align.CENTER
        for ((i, mk) in m.marks.withIndex()) {
            if (mk < a || mk > a + len) continue
            val x = zx(mk)
            val chosen = i == m.sel
            p.color = if (chosen) 0xFFFFC27A.toInt() else amber
            c.drawRect(x - 1.5f * d, zoomRect.top, x + 1.5f * d, zoomRect.bottom, p)
            r.set(x - 10f * d, zoomRect.bottom - 44f * d, x + 10f * d, zoomRect.bottom - 12f * d)
            c.drawRoundRect(r, 6f * d, 6f * d, p)
            p.color = 0xFF7A4A10.toInt()
            for (g in -1..1) c.drawRect(x - 4f * d, r.centerY() + g * 6f * d - 0.75f * d, x + 4f * d, r.centerY() + g * 6f * d + 0.75f * d, p)
            p.typeface = cond; p.textSize = 11f * d; p.color = if (chosen) 0xFFFFC27A.toInt() else amber
            c.drawText("${i + 1}", x, zoomRect.top + 13f * d, p)
        }
        p.textAlign = Paint.Align.LEFT
        if (playhead in a..(a + len)) { p.color = red; val x = zx(playhead); c.drawRect(x - 1f * d, zoomRect.top, x + 1f * d, zoomRect.bottom, p) }
        y = zoomRect.bottom + 10f * d

        // start, length, end of the chosen slice
        val cw = (w - 2 * pad - 16f * d) / 3f
        val ch = 86f * d
        val sel = m.sel
        val has = sel in pieces.indices
        for (kk in 0..2) {
            r.set(pad + kk * (cw + 8f * d), y, pad + kk * (cw + 8f * d) + cw, y + ch)
            box(c, r, 0xFF26272B.toInt(), if (kk == 1 && has && !pieces[sel].off) 0xFF5C4524.toInt() else 0, 10f)
            p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT; p.textSize = 10f * d; p.color = dim
            c.drawText(listOf(tr("DÉBUT", "START"), tr("MORCEAU", "SLICE"), tr("FIN", "END"))[kk], r.centerX(), r.top + 16f * d, p)
            p.typeface = cond; p.textSize = 17f * d; p.color = ink
            val v = when {
                !has -> "–"
                kk == 0 -> time(pieces[sel].start)
                kk == 1 -> "%.2f s".format((pieces[sel].end - pieces[sel].start).toDouble() / Chop.RATE).replace('.', ',')
                else -> time(pieces[sel].end)
            }
            c.drawText(v, r.centerX(), r.top + 38f * d, p)
            if (kk == 1) {
                p.typeface = Typeface.DEFAULT; p.textSize = 11f * d
                val t2 = when {
                    !has -> if (pieces.isEmpty()) tr("aucun repère", "no markers") else tr("${pieces.size} morceaux", "${pieces.size} slices")
                    pieces[sel].off -> tr("n° ${sel + 1} · écarté", "no. ${sel + 1} · left out")
                    else -> tr("n° ${sel + 1} · gardé", "no. ${sel + 1} · kept")
                }
                p.color = if (has && !pieces[sel].off) 0xFFF7C489.toInt() else dim
                c.drawText(t2, r.centerX(), r.top + 60f * d, p)
                if (has) hits.add(Hit(RectF(r)) { m.toggleKeep(sel); onChanged?.invoke(); invalidate() })
            } else if (has) {
                val bw = 44f * d
                val left = RectF(r.centerX() - bw - 3f * d, r.bottom - 38f * d, r.centerX() - 3f * d, r.bottom - 8f * d)
                val right = RectF(r.centerX() + 3f * d, r.bottom - 38f * d, r.centerX() + bw + 3f * d, r.bottom - 8f * d)
                for ((rr, sign) in listOf(left to -1, right to 1)) {
                    box(c, rr, 0xFF1E1F22.toInt(), 0xFF3A3C41.toInt(), 7f)
                    p.color = ink; p.textSize = 13f * d; p.typeface = Typeface.DEFAULT
                    c.drawText(if (sign < 0) "◀" else "▶", rr.centerX(), rr.centerY() + 4.5f * d, p)
                    val isStart = kk == 0
                    hits.add(Hit(RectF(rr)) { nudge(isStart, sign) })
                }
            }
        }
        y += ch + 10f * d

        // the view, and the markers' chips
        label(c, tr("VUE", "VIEW"), pad, y + 10f * d); y += 18f * d
        chips(c, w, pad, y, listOf(tr("Tout", "All"), "30 s", "10 s", "4 s", "1 s"), listOf(0, 30, 10, 4, 1).indexOfFirst { s -> (if (s == 0) 0 else s * Chop.RATE) == span }.coerceAtLeast(0)) { k2 ->
            setSpan(intArrayOf(0, 30, 10, 4, 1)[k2])
        }
        y += 34f * d
        label(c, tr("REPÈRES", "MARKERS"), pad, y + 10f * d); y += 18f * d
        chips(c, w, pad, y, listOf(tr("Attaques", "Attacks"), "TAP", tr("Grille", "Grid"), tr("Parts =", "Equal"), tr("Effacer", "Clear")), if (playing) 1 else -1) { k2 ->
            when (k2) { 0 -> onAttacks?.invoke(); 1 -> onTap?.invoke(); 2 -> onGrid?.invoke(); 3 -> onParts?.invoke(); else -> onClear?.invoke() }
        }
        y += 34f * d

        // the magnet
        label(c, tr("AIMANT", "MAGNET"), pad, y + 20f * d)
        var x = pad + 58f * d
        for ((kk, tx) in listOf(tr("aux attaques", "to attacks"), tr("non", "off")).withIndex()) {
            p.typeface = cond; p.textSize = 12.5f * d
            val tw = p.measureText(tx) + 20f * d
            r.set(x, y + 6f * d, x + tw, y + 32f * d)
            val on = magnet == kk
            box(c, r, if (on) 0xFF3B2F20.toInt() else 0xFF2A2B30.toInt(), if (on) amber else 0, 13f)
            p.color = if (on) 0xFFF7C489.toInt() else 0xFFB8B5AE.toInt(); p.textAlign = Paint.Align.CENTER
            c.drawText(tx, r.centerX(), r.centerY() + 4.5f * d, p)
            hits.add(Hit(RectF(r)) { magnet = kk; invalidate() })
            x += tw + 6f * d
        }

        // listen: all, or the chosen slice
        val by = h - pad - 52f * d
        val half = (w - 2 * pad - 8f * d) / 2f
        r.set(pad, by, pad + half, by + 52f * d)
        listenButton(c, r, playing, tr("▶  Tout écouter", "▶  Listen to all"), tr("■  Arrêter", "■  Stop"))
        hits.add(Hit(RectF(r)) { if (playing) onStop?.invoke() else onPlay?.invoke(true) })
        r.set(pad + half + 8f * d, by, w - pad, by + 52f * d)
        box(c, r, 0xFF1A1F1B.toInt(), if (has) green else 0xFF3A3C41.toInt(), 12f)
        p.typeface = cond; p.textSize = 16f * d; p.textAlign = Paint.Align.CENTER
        p.color = if (has) 0xFF9FD8A6.toInt() else 0xFF5A5C62.toInt()
        c.drawText(tr("▶  Le morceau", "▶  The slice"), r.centerX(), r.centerY() + 5.5f * d, p)
        if (has) hits.add(Hit(RectF(r)) { onPlay?.invoke(false) })
    }

    private fun listenButton(c: Canvas, rr: RectF, on: Boolean, off: String, onText: String) {
        box(c, rr, if (on) green else 0xFF1A1F1B.toInt(), green, 12f)
        p.typeface = cond; p.textSize = 16f * d; p.textAlign = Paint.Align.CENTER
        p.color = if (on) 0xFF10210F.toInt() else 0xFF9FD8A6.toInt()
        c.drawText(if (on) onText else off, rr.centerX(), rr.centerY() + 5.5f * d, p)
    }

    /** a row of equal chips, [on] the lit one (-1: none), a touch answers with its number */
    private fun chips(c: Canvas, w: Float, pad: Float, y: Float, names: List<String>, on: Int, f: (Int) -> Unit) {
        val n = names.size
        val gw = (w - 2 * pad - (n - 1) * 4f * d) / n
        for ((k, t) in names.withIndex()) {
            r.set(pad + k * (gw + 4f * d), y, pad + k * (gw + 4f * d) + gw, y + 30f * d)
            val lit = k == on
            box(c, r, if (lit) amber else 0xFF2A2B30.toInt(), 0, 7f)
            p.typeface = cond; p.textSize = 13f * d; p.textAlign = Paint.Align.CENTER
            p.color = if (lit) 0xFF1E1F22.toInt() else 0xFFB8B5AE.toInt()
            c.drawText(t, r.centerX(), r.centerY() + 4.5f * d, p)
            hits.add(Hit(RectF(r)) { f(k) })
        }
    }

    /** ◀ ▶: the chosen slice's start (its marker) or end (the next marker) by 10 ms */
    private fun nudge(start: Boolean, sign: Int) {
        val m = model ?: return
        val i = if (start) m.sel else m.sel + 1
        if (i !in m.marks.indices) return                  // the last slice ends with the file: nothing to move
        moveMarker(i, m.marks[i] + sign * Chop.RATE / 100)
        invalidate()
    }

    /** marker [i] to [pos]; the chosen slice stays the one it was; the new index */
    private fun moveMarker(i: Int, pos: Int): Int {
        val m = model ?: return i
        val keep = m.sel
        val ms = m.marks.copyOf()
        val os: List<Chop.Opt?> = m.opts.toList()
        ms[i] = pos.coerceIn(0, m.x.size - 1)
        val chosenPos = if (keep in m.marks.indices) m.marks[keep] else -1
        m.setMarks(ms, os)
        m.sel = if (chosenPos >= 0) m.marks.indexOf(if (keep == i) ms[i] else chosenPos) else -1
        onChanged?.invoke()
        return m.marks.indexOf(ms[i])
    }

    // ------------------------------------------------------------------ touch

    private var mode = 0                 // 1 the window on the file, 2 a marker's handle, 3 a button, 4 the slices (tap or long press)
    private var grab = 0
    private var grabIdx = -1
    private var downHit: Hit? = null
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private val longPress = Runnable {
        if (mode == 4 && !moved) {
            val m = model ?: return@Runnable
            val i = m.pieceAt(posOnZoom(downX))
            if (i >= 0) { m.sel = i; m.toggleKeep(i); performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onChanged?.invoke(); invalidate() }
            mode = 0
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        e.offsetLocation(-paddingLeft.toFloat(), -paddingTop.toFloat())
        val m = model
        if (m == null || message != null) {
            if (e.actionMasked == MotionEvent.ACTION_UP) hits.firstOrNull { it.rect.contains(e.x, e.y) }?.f?.invoke()
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mode = 0; moved = false; downX = e.x; downY = e.y
                val slop = 26f * d
                var near = -1
                var best = Float.MAX_VALUE
                for ((i, mk) in m.marks.withIndex()) {
                    val x = zoomRect.left + zoomRect.width() * (mk - wa).toFloat() / maxOf(1, winLen())
                    val dd = abs(e.x - x)
                    if (mk in wa..winEnd() && dd <= slop && dd < best) { best = dd; near = i }
                }
                when {
                    ovRect.contains(e.x, e.y) -> {
                        mode = 1
                        val f = frameOnFile(e.x)
                        grab = if (f in wa..winEnd()) f - wa else winLen() / 2
                        moveWindow(e.x)
                    }
                    zoomRect.contains(e.x, e.y) && near >= 0 -> { mode = 2; grabIdx = near; m.sel = near; onChanged?.invoke() }
                    zoomRect.contains(e.x, e.y) -> { mode = 4; postDelayed(longPress, 480) }
                    else -> { downHit = hits.firstOrNull { it.rect.contains(e.x, e.y) }; mode = 3 }
                }
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(e.x - downX) > 10f * d || abs(e.y - downY) > 10f * d) moved = true
                when (mode) {
                    1 -> moveWindow(e.x)
                    2 -> if (grabIdx in m.marks.indices) grabIdx = moveMarker(grabIdx, posOnZoom(e.x))
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                when (mode) {
                    2 -> if (grabIdx in m.marks.indices && magnet == 0) {
                        val snapped = Chop.snap(m.x, m.nov, m.marks[grabIdx].toDouble())
                        grabIdx = moveMarker(grabIdx, snapped)
                    }
                    3 -> { val h = hits.firstOrNull { it.rect.contains(e.x, e.y) }; if (h != null && h.rect == downHit?.rect) h.f() }
                    4 -> if (!moved) {
                        val i = m.pieceAt(posOnZoom(e.x))
                        m.sel = i; onChanged?.invoke()
                        if (i >= 0) onChosen?.invoke()
                    }
                }
                mode = 0; downHit = null; grabIdx = -1
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { removeCallbacks(longPress); mode = 0; downHit = null }
        }
        return true
    }

    private fun frameOnFile(x: Float) = ((x - ovRect.left) / ovRect.width() * total()).toInt().coerceIn(0, total())
    private fun posOnZoom(x: Float) = (wa + (x - zoomRect.left) / zoomRect.width() * winLen()).toInt().coerceIn(0, maxOf(0, total() - 1))

    private fun moveWindow(x: Float) {
        wa = (frameOnFile(x) - grab).coerceIn(0, maxOf(0, total() - winLen()))
        rezoom(); invalidate()
    }

    // ------------------------------------------------------------------ drawing

    private fun box(c: Canvas, rr: RectF, fill: Int, edge: Int, rad: Float) {
        p.style = Paint.Style.FILL; p.color = fill
        c.drawRoundRect(rr, rad * d, rad * d, p)
        if (edge != 0) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = edge; c.drawRoundRect(rr, rad * d, rad * d, p); p.style = Paint.Style.FILL }
    }

    private fun label(c: Canvas, t: String, x: Float, y: Float) {
        p.typeface = cond; p.textSize = 11f * d; p.color = dim; p.textAlign = Paint.Align.LEFT; p.letterSpacing = 0.06f
        c.drawText(t, x, y, p)
        p.letterSpacing = 0f
    }

    /** peaks as bars in [rr], samples f0..f1; inside [sa]..[sb] in [hot]; with [pieces], a kept slice's in [hot], a left out one's in [cold] */
    private fun drawPeaks(c: Canvas, pk: FloatArray, rr: RectF, f0: Int, f1: Int, cold: Int, hot: Int, sa: Int, sb: Int, pieces: List<Chop.Piece>? = null) {
        val n = pk.size
        if (n == 0) return
        val bw = rr.width() / n
        for (k in 0 until n) {
            val f = f0 + ((k + 0.5) * (f1 - f0) / n).toLong()
            p.color = when {
                pieces != null -> { val pc = pieces.firstOrNull { f >= it.start && f < it.end }; if (pc == null || pc.off) cold else hot }
                f in sa..sb -> hot
                else -> cold
            }
            val hh = maxOf(1.5f * d, pk[k] * rr.height())
            c.drawRect(rr.left + k * bw + 0.4f, rr.centerY() - hh / 2f, rr.left + (k + 1) * bw - 0.4f, rr.centerY() + hh / 2f, p)
        }
    }

    private fun ellipsize(t: String, maxW: Float): String {
        if (maxW <= 0f || p.measureText(t) <= maxW) return t
        var n = t.length
        while (n > 1 && p.measureText(t.substring(0, n) + "…") > maxW) n--
        return t.substring(0, n) + "…"
    }
}
