/*
 * FM1 Mix: the bank pads' page (0.89), in the middle zone. Sixteen pads, each a sound of the bank (BankPads.kt), and
 * their sequencer (native/src/pads.rs), on the loops' clock.
 *  - Above: ▶ / ■ (the pattern; it starts at the next bar when the loops or a clock already run), ● REC (a pad played
 *    while it plays is written at the nearest step), PADS / PAS (what the 16 squares are), the steps (16, 32, 64: one,
 *    two, four bars), the swing, ⋮ (the pattern's menu).
 *  - Under it, the steps of the pattern, the one playing lit; in PAS, a tap on it: that bar.
 *  - PADS: a touch plays the pad at once (several fingers at a time); an empty pad: choose its sound; held 0.7 s:
 *    its settings (sound, volume, pan, pitch, reversed, gate, choke group, its steps).
 *  - PAS: the 16 squares are 16 steps of the pad chosen (◂ ▸ above, or the last pad touched): a tap, on or off; held
 *    0.7 s, an accent.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

class SeqView(ctx: Context, private val bank: BankPads) : View(ctx) {
    /** an empty pad touched: choose its sound */
    var onPick: ((Int) -> Unit)? = null
    /** a pad held: its settings */
    var onPadMenu: ((Int) -> Unit)? = null
    /** ⋮: the pattern's menu */
    var onMenu: (() -> Unit)? = null

    /** 0: the 16 squares are the pads; 1: steps of the pad chosen */
    var mode = 0
    /** the pad chosen (the steps' page, the last touched) */
    var cur = 0
    private var page = 0
    var rec = false

    private val info = FloatArray(3 + BankPads.PADS)
    private val d = ctx.resources.displayMetrics.density
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val cond = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val dash = DashPathEffect(floatArrayOf(5f * d, 4f * d), 0f)

    private val green = 0xFF62D36E.toInt()
    private val red = 0xFFE5534B.toInt()
    private val amber = 0xFFF29B38.toInt()
    private val ink = 0xFFD9D6CE.toInt()
    private val dim = 0xFF8E8C87.toInt()
    private val grey = 0xFF6B6F78.toInt()

    /** the header's and the strip's places (acted on as the finger lifts; [onLong]: held 0.7 s) */
    private class Hit(val rect: RectF, val onLong: (() -> Unit)?, val f: () -> Unit)
    private val hits = mutableListOf<Hit>()
    private val cellRects = Array(16) { RectF() }
    private var stripRect = RectF()

    init { contentDescription = tr("Pads de banque", "Bank pads") }

    /** from the screen's refresh */
    fun update() { if (isShown) invalidate() }

    private fun hit(rect: RectF, onLong: (() -> Unit)? = null, f: () -> Unit) { hits.add(Hit(RectF(rect), onLong, f)) }

    private fun colorOf(i: Int): Int = SoundBank.byFolder(bank.pads[i].family)?.color ?: grey

    private fun mix(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        fun ch(s: Int) = (((a shr s) and 0xff) * (1 - u) + ((b shr s) and 0xff) * u).toInt() and 0xff
        return (0xff shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** a chip of the header: outlined, or filled when [on] */
    private fun chip(c: Canvas, x: Float, y0: Float, y1: Float, text: String, col: Int, on: Boolean, minW: Float = 0f): Float {
        p.typeface = cond; p.textSize = 13f * d; p.textAlign = Paint.Align.CENTER
        val w = maxOf(minW, p.measureText(text) + 20f * d)
        r.set(x, y0, x + w, y1)
        p.style = if (on) Paint.Style.FILL else Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = col
        c.drawRoundRect(r, 8f * d, 8f * d, p)
        p.style = Paint.Style.FILL; p.color = if (on) 0xFF1E1F22.toInt() else ink
        c.drawText(text, r.centerX(), r.centerY() + 4.5f * d, p)
        return w
    }

    override fun onDraw(c: Canvas) {
        hits.clear()
        if (!bank.on) { drawAsleep(c); return }
        Native.padInfo(info)
        val playing = info[0] > 0.5f
        val pos = info[1]
        val steps = bank.steps
        if (page * 16 >= steps) page = 0
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawColor(0xFF2B2D31.toInt())
        val pad = 10f * d
        val hh = 34f * d
        val y0 = pad + 2f * d
        val y1 = pad + hh - 2f * d
        val gap = 6f * d

        // the header, left to right: ⏻ ▶ ● PAS 16 SW ⋮; then, in what is left, the title or the pad chosen
        var x = pad
        x += chip(c, x, y0, y1, "⏻", green, true, 34f * d)
        hit(r) { bank.power(false); rec = false; invalidate() }
        x += gap
        x += chip(c, x, y0, y1, if (playing) "■" else "▶", green, playing, 40f * d)
        hit(r) { Native.padPlay(!playing); if (playing) rec = false; invalidate() }
        x += gap
        x += chip(c, x, y0, y1, "● REC", red, rec)
        hit(r) { rec = !rec; invalidate() }
        x += gap
        x += chip(c, x, y0, y1, tr("PAS", "STEPS"), amber, mode == 1)
        hit(r) { mode = 1 - mode; page = 0; invalidate() }
        x += gap
        x += chip(c, x, y0, y1, "$steps", 0xFF5A5C62.toInt(), false, 36f * d)
        hit(r) { bank.nextSteps(); invalidate() }
        x += gap
        x += chip(c, x, y0, y1, "SW ${bank.swing}%", 0xFF5A5C62.toInt(), false)
        hit(r) { bank.nextSwing(); invalidate() }
        x += gap
        val menuW = 30f * d
        r.set(w - pad - menuW, y0, w - pad, y1)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = 0xFF5A5C62.toInt(); c.drawRoundRect(r, 8f * d, 8f * d, p)
        p.style = Paint.Style.FILL; p.color = ink; p.textSize = 16f * d; p.textAlign = Paint.Align.CENTER
        c.drawText("⋮", r.centerX(), r.centerY() + 5.5f * d, p)
        hit(r) { onMenu?.invoke() }
        val freeL = x
        val freeR = w - pad - menuW - gap
        if (mode == 1 && freeR - freeL > 70f * d) {
            // ◂ the pad chosen ▸
            val aw = 24f * d
            r.set(freeL, y0, freeL + aw, y1); p.textSize = 15f * d; p.color = ink; c.drawText("◂", r.centerX(), r.centerY() + 5f * d, p)
            hit(r) { cur = (cur + 15) % 16; invalidate() }
            r.set(freeR - aw, y0, freeR, y1); c.drawText("▸", r.centerX(), r.centerY() + 5f * d, p)
            hit(r) { cur = (cur + 1) % 16; invalidate() }
            // its number, and its name when there is room for some of it
            val room = freeR - freeL - 2 * aw
            p.textSize = 13f * d; p.color = colorOf(cur)
            val full = "${cur + 1} · " + bank.pads[cur].name.ifEmpty { tr("vide", "empty") }
            val nm = if (p.measureText("${cur + 1} · ABC…") <= room) ellipsize(full, room) else "${cur + 1}"
            p.textSize = if (nm == "${cur + 1}") 17f * d else 13f * d
            c.drawText(nm, (freeL + freeR) / 2f, (y0 + y1) / 2f + 5f * d, p)
        } else if (mode == 0 && freeR - freeL > 60f * d) {
            p.typeface = cond; p.textSize = 15f * d; p.color = dim; p.letterSpacing = 0.08f; p.textAlign = Paint.Align.CENTER
            c.drawText("PADS", (freeL + freeR) / 2f, (y0 + y1) / 2f + 5f * d, p)
            p.letterSpacing = 0f
        }

        // the steps of the pattern: the pad chosen's, the one playing lit, (PAS) the bar shown
        val sTop = pad + hh + 6f * d
        val sH = 12f * d
        stripRect.set(pad, sTop, w - pad, sTop + sH)
        val sw = (w - 2 * pad) / steps
        val playStep = if (playing && pos >= 0f) pos.toInt() else -1
        for (s in 0 until steps) {
            val l = pad + s * sw
            r.set(l + 0.75f * d, sTop, l + sw - 0.75f * d, sTop + sH)
            val v = bank.cell(s, cur)
            val shown = mode == 1 && s / 16 == page
            p.style = Paint.Style.FILL
            p.color = when {
                v > 0 -> if (v >= BankPads.ACCENT) mix(colorOf(cur), 0xFFFFFFFF.toInt(), 0.35f) else colorOf(cur)
                s == playStep -> 0xFF8A8C92.toInt()
                shown -> 0xFF4A4C52.toInt()
                s % 4 == 0 -> 0xFF3A3C41.toInt()
                else -> 0xFF333539.toInt()
            }
            c.drawRoundRect(r, 2f * d, 2f * d, p)
            if (s == playStep) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = 0xFFFFFFFF.toInt()
                c.drawRoundRect(r, 2f * d, 2f * d, p); p.style = Paint.Style.FILL
            }
        }
        if (mode == 1) hit(RectF(stripRect)) { }

        // the 16 squares
        val top = sTop + sH + 8f * d
        val g = 6f * d
        val side = minOf((w - 2 * pad - 3 * g) / 4f, (h - top - pad - 3 * g) / 4f)
        val gx = (w - (4 * side + 3 * g)) / 2f
        for (k in 0 until 16) {
            val rr = cellRects[k]
            rr.set(gx + (k % 4) * (side + g), top + (k / 4) * (side + g), gx + (k % 4) * (side + g) + side, top + (k / 4) * (side + g) + side)
            if (mode == 0) drawPad(c, k, rr) else drawStep(c, page * 16 + k, rr, playStep)
        }
        // (it moves: drawn again at the next frame)
        if (playing || (0 until 16).any { info[3 + it] > 0.02f }) postInvalidateOnAnimation()
    }

    /** asleep: the page says so, and ⏻ wakes it */
    private fun drawAsleep(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(0xFF232427.toInt())
        val pad = 10f * d
        chip(c, pad, pad + 2f * d, pad + 32f * d, "⏻", 0xFF5A5C62.toInt(), false, 34f * d)
        hit(RectF(r)) { bank.power(true); invalidate() }
        p.typeface = cond; p.textAlign = Paint.Align.CENTER
        p.textSize = 20f * d; p.color = ink
        c.drawText(tr("Séquenceur éteint", "Sequencer off"), w / 2f, h / 2f - 18f * d, p)
        p.textSize = 13f * d; p.color = dim; p.typeface = Typeface.DEFAULT
        c.drawText(tr("Il ne charge rien et ne calcule rien.", "It loads nothing and computes nothing."), w / 2f, h / 2f + 6f * d, p)
        c.drawText(tr("Ses pads et son motif sont gardés.", "Its pads and pattern are kept."), w / 2f, h / 2f + 24f * d, p)
        // a big ⏻ in the middle, too
        r.set(w / 2f - 60f * d, h / 2f + 44f * d, w / 2f + 60f * d, h / 2f + 84f * d)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = green; c.drawRoundRect(r, 10f * d, 10f * d, p)
        p.style = Paint.Style.FILL; p.typeface = cond; p.textSize = 15f * d; p.color = green
        c.drawText(tr("⏻ Allumer", "⏻ Turn on"), r.centerX(), r.centerY() + 5f * d, p)
        hit(RectF(r)) { bank.power(true); invalidate() }
    }

    private fun ellipsize(t: String, wMax: Float): String {
        if (p.measureText(t) <= wMax) return t
        var s = t
        while (s.length > 1 && p.measureText("$s…") > wMax) s = s.dropLast(1)
        return "$s…"
    }

    private fun drawPad(c: Canvas, i: Int, rr: RectF) {
        val pd = bank.pads[i]
        val col = colorOf(i)
        val lvl = info[3 + i]
        p.textAlign = Paint.Align.LEFT; p.typeface = cond
        if (pd.empty()) {
            p.style = Paint.Style.FILL; p.color = 0xFF1E1F22.toInt(); c.drawRoundRect(rr, 8f * d, 8f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0xFF4A4C52.toInt(); p.pathEffect = dash
            c.drawRoundRect(rr, 8f * d, 8f * d, p); p.pathEffect = null; p.style = Paint.Style.FILL
            p.color = dim; p.textSize = 11f * d; c.drawText("${i + 1}", rr.left + 6f * d, rr.top + 14f * d, p)
            p.textAlign = Paint.Align.CENTER; p.textSize = 22f * d; p.color = 0xFF5A5C62.toInt()
            c.drawText(if (pd.busy) "…" else "+", rr.centerX(), rr.centerY() + 8f * d, p)
            return
        }
        p.style = Paint.Style.FILL
        p.color = mix(0xFF1E1F22.toInt(), col, 0.22f + 0.6f * lvl)
        c.drawRoundRect(rr, 8f * d, 8f * d, p)
        if (i == cur) { p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = col; c.drawRoundRect(rr, 8f * d, 8f * d, p); p.style = Paint.Style.FILL }
        p.color = if (lvl > 0.5f) 0xFF1E1F22.toInt() else ink
        p.textSize = 11f * d; c.drawText("${i + 1}", rr.left + 6f * d, rr.top + 14f * d, p)
        // its marks: pitch, reversed, gate, choke
        val marks = listOfNotNull(if (pd.semi != 0) (if (pd.semi > 0) "+${pd.semi}" else "${pd.semi}") else null,
            if (pd.reverse) "◂" else null, if (pd.gate) "G" else null, if (pd.choke > 0) "C${pd.choke}" else null).joinToString(" ")
        if (marks.isNotEmpty()) { p.textAlign = Paint.Align.RIGHT; c.drawText(marks, rr.right - 6f * d, rr.top + 14f * d, p) }
        // its name, on two lines at most
        p.textAlign = Paint.Align.CENTER; p.textSize = 12f * d
        p.color = if (pd.missing) red else if (lvl > 0.5f) 0xFF1E1F22.toInt() else ink
        val name = if (pd.missing) tr("manquant", "missing") else if (pd.busy) "…" else pd.name
        val maxW = rr.width() - 8f * d
        val words = name.split(' ', '_', '-').filter { it.isNotEmpty() }
        var l1 = ""; var l2 = ""
        for (wd in words) {
            if (l2.isEmpty() && p.measureText(if (l1.isEmpty()) wd else "$l1 $wd") <= maxW) l1 = if (l1.isEmpty()) wd else "$l1 $wd"
            else l2 = if (l2.isEmpty()) wd else "$l2 $wd"
        }
        if (l1.isEmpty()) l1 = name
        val cy = rr.bottom - 10f * d
        if (l2.isNotEmpty()) {
            c.drawText(ellipsize(l1, maxW), rr.centerX(), cy - 14f * d, p)
            c.drawText(ellipsize(l2, maxW), rr.centerX(), cy, p)
        } else c.drawText(ellipsize(l1, maxW), rr.centerX(), cy, p)
    }

    private fun drawStep(c: Canvas, s: Int, rr: RectF, playStep: Int) {
        val col = colorOf(cur)
        p.style = Paint.Style.FILL
        if (s >= bank.steps) { p.color = 0xFF232427.toInt(); c.drawRoundRect(rr, 8f * d, 8f * d, p); return }
        val v = bank.cell(s, cur)
        p.color = when {
            v >= BankPads.ACCENT -> mix(col, 0xFFFFFFFF.toInt(), 0.35f)
            v > 0 -> col
            s == playStep -> 0xFF55575D.toInt()
            s % 4 == 0 -> 0xFF3A3C41.toInt()
            else -> 0xFF303236.toInt()
        }
        c.drawRoundRect(rr, 8f * d, 8f * d, p)
        if (s == playStep) { p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = 0xFFFFFFFF.toInt(); c.drawRoundRect(rr, 8f * d, 8f * d, p); p.style = Paint.Style.FILL }
        p.textAlign = Paint.Align.LEFT; p.typeface = cond; p.textSize = 11f * d
        p.color = if (v > 0) 0xFF1E1F22.toInt() else dim
        c.drawText("${s + 1}", rr.left + 6f * d, rr.top + 14f * d, p)
        if (v >= BankPads.ACCENT) { p.textAlign = Paint.Align.CENTER; p.textSize = 13f * d; c.drawText(">", rr.centerX(), rr.centerY() + 5f * d, p) }
    }

    // ------------------------------------------------------------------ touch

    /** which pad each finger holds (PADS) */
    private val held = HashMap<Int, Int>()
    private var downHit: Hit? = null
    private var downX = 0f
    private var downY = 0f
    /** what a held finger does at 0.7 s (a pad's settings, a step's accent), -1 none */
    private var longPad = -1
    private var longStep = -1
    private var longFired = false
    private val longPress = Runnable {
        longFired = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        when {
            downHit?.onLong != null -> downHit?.onLong?.invoke()
            longPad >= 0 -> { val i = longPad; Native.padRelease(i); held.values.remove(i); onPadMenu?.invoke(i) }
            longStep >= 0 -> {
                val s = longStep
                bank.setCell(s, cur, if (bank.cell(s, cur) >= BankPads.ACCENT) BankPads.VEL else BankPads.ACCENT)
                invalidate()
            }
        }
    }
    private val pullLater = Runnable { bank.pull() }

    private fun cellAt(x: Float, y: Float) = cellRects.indexOfFirst { it.contains(x, y) }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = e.getX(i); val y = e.getY(i)
                val first = e.actionMasked == MotionEvent.ACTION_DOWN
                if (first) { downHit = null; longPad = -1; longStep = -1; longFired = false; downX = x; downY = y }
                // the strip (PAS): the bar shown
                if (bank.on && mode == 1 && stripRect.contains(x, y)) {
                    val s = ((x - stripRect.left) / stripRect.width() * bank.steps).toInt().coerceIn(0, bank.steps - 1)
                    page = s / 16; invalidate(); return true
                }
                val k = if (bank.on) cellAt(x, y) else -1
                if (k >= 0) {
                    if (mode == 0) {
                        val pd = bank.pads[k]
                        if (pd.empty()) { if (first) { longPad = -1; downHit = Hit(RectF(cellRects[k]), null) { onPick?.invoke(k) } } }
                        else {
                            val recording = rec && info[0] > 0.5f
                            Native.padHit(k, BankPads.VEL, recording)
                            if (recording) { removeCallbacks(pullLater); postDelayed(pullLater, 150) }
                            held[e.getPointerId(i)] = k
                            cur = k
                            if (first) { longPad = k; postDelayed(longPress, 700) }
                            invalidate()
                        }
                    } else {
                        val s = page * 16 + k
                        if (s < bank.steps && first) {
                            bank.setCell(s, cur, if (bank.cell(s, cur) > 0) 0 else BankPads.VEL)
                            longStep = s; postDelayed(longPress, 700)
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            invalidate()
                        }
                    }
                    return true
                }
                if (first) {
                    downHit = hits.lastOrNull { it.rect.contains(x, y) }
                    if (downHit?.onLong != null) postDelayed(longPress, 700)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (Math.abs(e.x - downX) > slop * 2 || Math.abs(e.y - downY) > slop * 2) {
                    removeCallbacks(longPress)
                    if (longStep >= 0) longStep = -1
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                held.remove(e.getPointerId(i))?.let { Native.padRelease(it) }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                held.remove(e.getPointerId(i))?.let { Native.padRelease(it) }
                held.values.forEach { Native.padRelease(it) }; held.clear()
                val h = downHit
                if (h != null && !longFired && h.rect.contains(e.x, e.y)) h.f()
                downHit = null; longPad = -1; longStep = -1
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                held.values.forEach { Native.padRelease(it) }; held.clear()
                downHit = null; longPad = -1; longStep = -1
            }
        }
        return true
    }
}
