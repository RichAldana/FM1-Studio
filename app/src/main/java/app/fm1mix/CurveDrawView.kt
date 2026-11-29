package app.fm1mix

/*
 * FM1 Mix, drawing the curve an effect plays (instead of the pad), in the style of the passage screen.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

import android.app.AlertDialog
import android.app.Dialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * The curve of a track's effect, drawn with a finger on a grid that follows the bars chosen (1, 2, 4, 8: the grid
 * stretches or tightens with them), or started from a shape or from a pattern there is. It sets one axis of the pad
 * (Y, how much, or X, what); the other stays where its slider is. "Envoyer sur" A B C D makes it that pattern
 * (Motion.setDrawn): it plays from the next bar, and goes into a chain (CHAÎNE) as any pattern, with its way.
 */
class CurveDrawView(ctx: Context, private val track: Int, private val onClose: () -> Unit) : View(ctx) {
    companion object {
        /** each track's curve, kept while the app runs (a curve half drawn is still there when the screen comes back) */
        private val kept = HashMap<Int, Triple<DrawnCurve, String, Float>>()

        /** the drawing screen for [track], full screen */
        fun open(ctx: Context, track: Int) {
            val dlg = Dialog(ctx, android.R.style.Theme_Material_NoActionBar_Fullscreen)
            val v = CurveDrawView(ctx, track) { dlg.dismiss() }
            ViewCompat.setOnApplyWindowInsetsListener(v) { view, insets ->
                val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                view.setPadding(b.left, b.top, b.right, b.bottom); insets
            }
            dlg.setContentView(v)
            dlg.setOnDismissListener { v.keep() }
            dlg.show()
        }
    }

    private val curve: DrawnCurve
    /** the axis the curve sets ("y" or "x"), and where the other one stays (0..1) */
    private var axis: String
    private var other: Float
    private var message = ""

    init {
        val k = kept[track]
        curve = k?.first ?: DrawnCurve(Motion.tracks[track].bars.coerceIn(1, 8)).also { it.shape(DrawnCurve.SINE) }
        axis = k?.second ?: "y"
        other = k?.third ?: 0.5f
        contentDescription = tr("Dessiner une courbe", "Draw a curve")
    }

    fun keep() { kept[track] = Triple(curve, axis, other) }

    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val cond = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val amber = 0xFFF29B38.toInt()
    private val ink = 0xFFD9D6CE.toInt()
    private val dim = 0xFF8E8C87.toInt()
    private val green = 0xFF62D36E.toInt()
    private val area = RectF()
    private val slider = RectF()
    private class Hit(val rect: RectF, val f: () -> Unit)
    private val hits = mutableListOf<Hit>()

    private fun fx() = FxState.catalog?.all?.getOrNull(FxState.selected[track])
    private fun axisLabel(a: String): String {
        val e = fx() ?: return if (a == "y") tr("combien", "how much") else tr("quoi", "what")
        return (if (a == "y") e.yLabel else e.xLabel).ifEmpty { if (a == "y") tr("combien", "how much") else tr("quoi", "what") }
    }

    override fun onDraw(c: Canvas) {
        hits.clear()
        c.drawColor(0xFF1E1F22.toInt())
        c.translate(paddingLeft.toFloat(), paddingTop.toFloat())
        val w = (width - paddingLeft - paddingRight).toFloat()
        val h = (height - paddingTop - paddingBottom).toFloat()
        val pad = 14f * d
        var y = pad
        // the header: back, the title
        r.set(pad, y, pad + 40f * d, y + 40f * d)
        box(c, r, 0xFF26272B.toInt(), 0xFF3A3C41.toInt(), 10f)
        p.color = ink; p.style = Paint.Style.STROKE; p.strokeWidth = 2.2f * d; p.strokeCap = Paint.Cap.ROUND
        c.drawLine(r.centerX() + 4f * d, r.centerY() - 7f * d, r.centerX() - 4f * d, r.centerY(), p)
        c.drawLine(r.centerX() - 4f * d, r.centerY(), r.centerX() + 4f * d, r.centerY() + 7f * d, p)
        p.style = Paint.Style.FILL
        hits.add(Hit(RectF(r)) { onClose() })
        p.typeface = cond; p.textSize = 17f * d; p.color = ink; p.textAlign = Paint.Align.LEFT
        c.drawText(tr("Dessiner une courbe", "Draw a curve"), pad + 52f * d, y + 18f * d, p)
        p.typeface = Typeface.DEFAULT; p.textSize = 11f * d; p.color = dim
        val cat = FxState.catalog
        val e = fx()
        c.drawText((e?.let { (cat?.shown(it.label) ?: it.label) } ?: tr("aucun effet choisi", "no effect chosen")) + " · " + FxState.name(track), pad + 52f * d, y + 35f * d, p)
        y += 52f * d

        // the curve on its grid
        label(c, tr("LA COURBE · ${curve.bars} mes. · dessine au doigt", "THE CURVE · ${curve.bars} bar(s) · draw with a finger"), pad, y + 10f * d); y += 18f * d
        val below = (6 * 40 + 58 + 14 + 22) * d
        area.set(pad + 18f * d, y, w - pad, maxOf(y + 140f * d, h - pad - below))
        box(c, area, 0xFF141517.toInt(), 0, 10f)
        val n = curve.ticks()
        fun tx(t: Float) = area.left + area.width() * t / n
        // bars, beats, steps (the step lines only while they are far enough apart)
        val stepPx = area.width() / (curve.bars * 16)
        for (k in 0..curve.bars * 16) {
            val x = tx(k * 6f)
            val isBar = k % 16 == 0; val isBeat = k % 4 == 0
            if (!isBar && !isBeat && stepPx < 5f * d) continue
            p.color = when { isBar -> 0xFF5A5C62.toInt(); isBeat -> 0xFF34363B.toInt(); else -> 0xFF25272B.toInt() }
            c.drawRect(x, area.top, x + (if (isBar) 1.4f else 0.8f) * d, area.bottom, p)
            if (isBar && k < curve.bars * 16) { p.textAlign = Paint.Align.LEFT; p.textSize = 10f * d; p.color = dim; c.drawText("${k / 16 + 1}", x + 4f * d, area.top + 13f * d, p) }
        }
        for (q in 1..3) { p.color = 0xFF26282C.toInt(); val yy = area.bottom - area.height() * q / 4f; c.drawRect(area.left, yy, area.right, yy + 0.8f * d, p) }
        // the curve: a line, and the area under it
        val path = Path(); val fill = Path()
        fill.moveTo(area.left, area.bottom)
        for (t in 0 until n) {
            val x = tx(t + 0.5f); val yy = area.bottom - curve.v[t] * area.height()
            if (t == 0) path.moveTo(x, yy) else path.lineTo(x, yy)
            fill.lineTo(x, yy)
        }
        fill.lineTo(area.right, area.bottom); fill.close()
        p.color = 0x33F29B38; c.drawPath(fill, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.4f * d; p.color = amber; c.drawPath(path, p); p.style = Paint.Style.FILL
        // the axis' name, along the left
        c.save(); c.rotate(-90f, pad + 8f * d, area.centerY())
        p.textAlign = Paint.Align.CENTER; p.textSize = 10.5f * d; p.color = dim
        c.drawText((if (axis == "y") "Y · " else "X · ") + axisLabel(axis), pad + 8f * d, area.centerY(), p)
        c.restore()
        y = area.bottom + 10f * d

        // the rows: a name, then its chips
        y = row(c, w, pad, y, tr("MESURES", "BARS"), DrawnCurve.BARS.map { "$it" }, DrawnCurve.BARS.indexOf(curve.bars)) { k -> curve.resize(DrawnCurve.BARS[k]) }
        y = row(c, w, pad, y, tr("GRILLE", "GRID"), listOf(tr("Libre", "Free"), "1/16", "1/8", "1/4"), DrawnCurve.STEPS.indexOf(curve.step)) { k ->
            curve.step = DrawnCurve.STEPS[k]; curve.holdToGrid() }
        y = row(c, w, pad, y, tr("FORMES", "SHAPES"), listOf("∿", "△", "↗", "↘", "⊓", "⁂", "—"), -1) { k ->
            curve.shape(intArrayOf(DrawnCurve.SINE, DrawnCurve.TRIANGLE, DrawnCurve.RAMP_UP, DrawnCurve.RAMP_DOWN, DrawnCurve.SQUARE, DrawnCurve.RANDOM, DrawnCurve.FLAT)[k], 1, System.nanoTime())
        }
        y = row(c, w, pad, y, tr("ELLE RÈGLE", "IT SETS"), listOf("Y · " + axisLabel("y"), "X · " + axisLabel("x")), if (axis == "y") 0 else 1) { k -> axis = if (k == 0) "y" else "x" }
        // the other axis: where it stays
        val oa = if (axis == "y") "x" else "y"
        label(c, (if (oa == "y") "Y" else "X") + tr(" FIXE", " FIXED"), pad, y + 24f * d)
        slider.set(pad + 78f * d, y + 12f * d, w - pad - 52f * d, y + 28f * d)
        box(c, slider, 0xFF2A2B30.toInt(), 0, 8f)
        r.set(slider.left, slider.top, slider.left + slider.width() * other, slider.bottom); box(c, r, 0xFF5C4524.toInt(), 0, 8f)
        p.color = amber; c.drawCircle(slider.left + slider.width() * other, slider.centerY(), 9f * d, p)
        p.typeface = cond; p.textSize = 12.5f * d; p.color = ink; p.textAlign = Paint.Align.RIGHT
        c.drawText("${Math.round(other * 100)} %", w - pad, y + 24f * d, p)
        y += 40f * d
        // start from a pattern there is
        val from = (0 until Motion.PATTERNS).map { k -> Motion.laneTicks(track, k, axis) != null }
        y = row(c, w, pad, y, tr("PARTIR DE", "START FROM"), listOf("A", "B", "C", "D"), -1, from) { k ->
            Motion.laneTicks(track, k, axis)?.let { (b, vals) -> curve.load(b, vals); message = tr("Repris du pattern ${"ABCD"[k]}", "Taken from pattern ${"ABCD"[k]}") }
        }

        // send it: A B C D (it plays from the next bar)
        label(c, tr("ENVOYER SUR · joue à la prochaine mesure", "SEND TO · plays from the next bar") + if (message.isNotEmpty()) "  ·  $message" else "", pad, y + 10f * d)
        y += 16f * d
        val bw = (w - 2 * pad - 3 * 8f * d) / 4f
        for (k in 0 until Motion.PATTERNS) {
            r.set(pad + k * (bw + 8f * d), y, pad + k * (bw + 8f * d) + bw, y + 46f * d)
            val st = Motion.state(track, k)
            val full = st != Motion.EMPTY
            box(c, r, if (st == Motion.PLAYING) 0xFF1A2A1C.toInt() else 0xFF26272B.toInt(), if (st == Motion.PLAYING) green else if (full) amber else 0xFF3A3C41.toInt(), 12f)
            p.typeface = cond; p.textSize = 18f * d; p.textAlign = Paint.Align.CENTER; p.color = ink
            c.drawText("ABCD"[k].toString(), r.centerX(), r.centerY() + 2f * d, p)
            p.typeface = Typeface.DEFAULT; p.textSize = 9.5f * d; p.color = dim
            c.drawText(when (st) { Motion.PLAYING -> tr("joue · remplace", "plays · replace"); Motion.EMPTY -> tr("vide", "empty"); else -> tr("remplace", "replace") }, r.centerX(), r.centerY() + 15f * d, p)
            hits.add(Hit(RectF(r)) { send(k, full) })
        }
        postInvalidateDelayed(250)                         // (the patterns' states move with the music)
    }

    private fun send(k: Int, full: Boolean) {
        fun go() {
            val (ts, vs) = curve.points()
            if (!Motion.setDrawn(track, k, curve.bars, axis, ts, vs, other)) {
                message = tr("${"ABCD"[k]} s'enregistre : attends la fin", "${"ABCD"[k]} is recording: wait for the end"); invalidate(); return
            }
            if (!Motion.isPlaying(track) || Motion.tracks[track].playing != k) Motion.tapPattern(track, k)
            message = tr("envoyé sur ${"ABCD"[k]}", "sent to ${"ABCD"[k]}")
            if (FxState.selected[track] < 0) message += tr(" (choisis un effet pour l'entendre)", " (pick an effect to hear it)")
            performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            invalidate()
        }
        if (!full) { go(); return }
        AlertDialog.Builder(context).setMessage(tr("Remplacer le pattern ${"ABCD"[k]} par cette courbe ?", "Replace pattern ${"ABCD"[k]} with this curve?"))
            .setPositiveButton(tr("Remplacer", "Replace")) { _, _ -> go() }.setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    /** a row: its name on the left, then equal chips; [lit] the one on (-1 none); [ok] which ones can be touched */
    private fun row(c: Canvas, w: Float, pad: Float, y: Float, name: String, names: List<String>, lit: Int, ok: List<Boolean>? = null, f: (Int) -> Unit): Float {
        label(c, name, pad, y + 24f * d)
        val x0 = pad + 78f * d
        val nn = names.size
        val gw = (w - pad - x0 - (nn - 1) * 4f * d) / nn
        for ((k, t) in names.withIndex()) {
            r.set(x0 + k * (gw + 4f * d), y + 6f * d, x0 + k * (gw + 4f * d) + gw, y + 34f * d)
            val on = k == lit
            val can = ok?.getOrNull(k) ?: true
            box(c, r, if (on) amber else 0xFF2A2B30.toInt(), 0, 7f)
            p.typeface = cond; p.textSize = 13f * d; p.textAlign = Paint.Align.CENTER
            p.color = when { on -> 0xFF1E1F22.toInt(); can -> 0xFFB8B5AE.toInt(); else -> 0xFF4A4C52.toInt() }
            c.drawText(ellipsize(t, gw - 6f * d), r.centerX(), r.centerY() + 4.5f * d, p)
            if (can) hits.add(Hit(RectF(r)) { f(k) })
        }
        return y + 40f * d
    }

    // ------------------------------------------------------------------ touch

    private var mode = 0                 // 1 drawing, 2 the slider, 3 a button
    private var lastT = 0
    private var lastV = 0f
    private var downHit: Hit? = null

    private fun tickAt(x: Float) = ((x - area.left) / area.width() * curve.ticks()).toInt().coerceIn(0, curve.ticks() - 1)
    private fun valueAt(y: Float) = ((area.bottom - y) / area.height()).coerceIn(0f, 1f)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        e.offsetLocation(-paddingLeft.toFloat(), -paddingTop.toFloat())
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val big = RectF(area).apply { inset(0f, -12f * d) }
                val sl = RectF(slider).apply { inset(-12f * d, -14f * d) }
                when {
                    big.contains(e.x, e.y) -> { mode = 1; lastT = tickAt(e.x); lastV = valueAt(e.y); curve.paint(lastT, lastV, lastT, lastV); message = "" }
                    sl.contains(e.x, e.y) -> { mode = 2; other = ((e.x - slider.left) / slider.width()).coerceIn(0f, 1f) }
                    else -> { mode = 3; downHit = hits.firstOrNull { it.rect.contains(e.x, e.y) } }
                }
                parent?.requestDisallowInterceptTouchEvent(true)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                when (mode) {
                    1 -> { val t = tickAt(e.x); val v = valueAt(e.y); curve.paint(lastT, lastV, t, v); lastT = t; lastV = v }
                    2 -> other = ((e.x - slider.left) / slider.width()).coerceIn(0f, 1f)
                }
                invalidate()
            }
            MotionEvent.ACTION_UP -> {
                if (mode == 3) { val h = hits.firstOrNull { it.rect.contains(e.x, e.y) }; if (h != null && h.rect == downHit?.rect) h.f() }
                mode = 0; downHit = null
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { mode = 0; downHit = null }
        }
        return true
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

    private fun ellipsize(t: String, maxW: Float): String {
        if (maxW <= 0f || p.measureText(t) <= maxW) return t
        var n = t.length
        while (n > 1 && p.measureText(t.substring(0, n) + "…") > maxW) n--
        return t.substring(0, n) + "…"
    }
}
