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
    /** 0.92: a pad's FX (its band): choose its effect, then play and record its gesture */
    var onFx: ((Int) -> Unit)? = null
    /** an effect's pastille, deleted from its switch */
    var onFxDelete: ((Int) -> Unit)? = null
    /** 0.93: its band's 🗑 (empty the pad, asked first) and ✂ (its sound in the slicer) */
    var onDelete: ((Int) -> Unit)? = null
    var onSlice: ((Int) -> Unit)? = null

    /** the column of the effects (a pastille per pad with one): its places; the switch held (pad, -1 none) */
    private val fxRects = HashMap<Int, RectF>()
    private var switchPad = -1
    private var switchTurned = false
    private val switchKnob = FloatKnob(ctx.resources.displayMetrics.density)

    /** 0: the 16 squares are the pads; 1: steps of the pad chosen */
    var mode = 0
    /** the pad chosen (the steps' page, the last touched) */
    var cur = 0
    private var page = 0
    var rec = false

    private val info = FloatArray(3 + 2 * BankPads.PADS)

    /** 0.91: the pad whose band is open (its •••), -1 none: its playing, pitch, volume, pan, envelope */
    var band = -1
    /** 0.96: a touch on a pad mutes it or brings it back */
    var muteMode = false
    /** a knob of the band: its name, its values, where it is, its default, what a step does */
    private class Ctrl(val name: String, val labels: List<String>, val index: () -> Int, val def: Int, val set: (Int) -> Unit)
    private val ctrls = mutableListOf<Ctrl>()
    private var ctrlHeld = -1
    private var ctrlAt = 0L
    private var ctrlTurned = false
    private var lastTapCtrl = -1
    private var lastTapAt = 0L
    private val mini = FloatKnob(ctx.resources.displayMetrics.density)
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
    private class Hit(val rect: RectF, val onLong: (() -> Unit)?, val f: () -> Unit, val ctrl: Int = -1)
    private val hits = mutableListOf<Hit>()
    private val cellRects = Array(16) { RectF() }
    /** each pad's ••• (its band) */
    private val dotRects = Array(16) { RectF() }
    private var stripRect = RectF()

    init { contentDescription = tr("Pads de banque", "Bank pads") }

    /** from the screen's refresh */
    fun update() { if (isShown) invalidate() }

    private fun hit(rect: RectF, onLong: (() -> Unit)? = null, ctrl: Int = -1, f: () -> Unit) { hits.add(Hit(RectF(rect), onLong, f, ctrl)) }

    private fun colorOf(i: Int): Int = SoundBank.byFolder(bank.pads[i].family)?.color ?: grey

    private fun mix(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        fun ch(s: Int) = (((a shr s) and 0xff) * (1 - u) + ((b shr s) and 0xff) * u).toInt() and 0xff
        return (0xff shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** a chip of the header: outlined, or filled when [on] */
    private fun chip(c: Canvas, x: Float, y0: Float, y1: Float, text: String, col: Int, on: Boolean, minW: Float = 0f): Float {
        p.typeface = cond; p.textSize = 13f * d; p.textAlign = Paint.Align.CENTER
        val icon = text == POWER || text == MUTE
        val w = maxOf(minW, if (icon) 0f else p.measureText(text) + 20f * d)
        r.set(x, y0, x + w, y1)
        p.style = if (on) Paint.Style.FILL else Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = col
        c.drawRoundRect(r, 8f * d, 8f * d, p)
        p.style = Paint.Style.FILL; p.color = if (on) 0xFF1E1F22.toInt() else ink
        if (icon) drawIcon(c, text, r.centerX(), r.centerY(), p.color) else c.drawText(text, r.centerX(), r.centerY() + 4.5f * d, p)
        return w
    }

    /** 0.96: ⏻ and the muted speaker drawn (the ⏻ sign is missing from some phones' fonts: it showed broken) */
    private fun drawIcon(c: Canvas, which: String, cx: Float, cy: Float, col: Int) {
        p.color = col; p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f * d; p.strokeCap = Paint.Cap.ROUND
        if (which == POWER) {
            val rad = 6.5f * d
            c.drawArc(RectF(cx - rad, cy - rad + 1f * d, cx + rad, cy + rad + 1f * d), -55f, 290f, false, p)
            c.drawLine(cx, cy - 8f * d, cx, cy - 1f * d, p)
        } else {
            p.style = Paint.Style.FILL
            val sp = android.graphics.Path().apply {
                moveTo(cx - 8f * d, cy - 3f * d); lineTo(cx - 5f * d, cy - 3f * d); lineTo(cx - 1f * d, cy - 7f * d)
                lineTo(cx - 1f * d, cy + 7f * d); lineTo(cx - 5f * d, cy + 3f * d); lineTo(cx - 8f * d, cy + 3f * d); close()
            }
            c.drawPath(sp, p)
            p.style = Paint.Style.STROKE
            c.drawLine(cx + 2.5f * d, cy - 3.5f * d, cx + 8.5f * d, cy + 3.5f * d, p)
            c.drawLine(cx + 8.5f * d, cy - 3.5f * d, cx + 2.5f * d, cy + 3.5f * d, p)
        }
        p.strokeCap = Paint.Cap.BUTT; p.style = Paint.Style.FILL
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
        x += chip(c, x, y0, y1, POWER, green, true, 34f * d)
        hit(r) { bank.power(false); rec = false; invalidate() }
        x += gap
        x += chip(c, x, y0, y1, if (playing) "■" else "▶", green, playing, 40f * d)
        hit(r) { Native.padPlay(!playing); if (playing) rec = false; invalidate() }
        x += gap
        x += chip(c, x, y0, y1, "● REC", red, rec)
        hit(r) { rec = !rec; invalidate() }
        x += gap
        x += chip(c, x, y0, y1, tr("PAS", "STEPS"), amber, mode == 1)
        hit(r) { mode = 1 - mode; page = 0; muteMode = false; invalidate() }
        x += gap
        x += chip(c, x, y0, y1, "$steps", 0xFF5A5C62.toInt(), false, 36f * d)
        hit(r) { bank.nextSteps(); invalidate() }
        x += gap
        x += chip(c, x, y0, y1, "SW ${bank.swing}%", 0xFF5A5C62.toInt(), false)
        hit(r) { bank.nextSwing(); invalidate() }
        x += gap
        // 0.96: the mute mode: while it is lit, a touch on a pad mutes it or brings it back (the mutes stay after)
        x += chip(c, x, y0, y1, MUTE, red, muteMode, 32f * d)
        hit(r) { muteMode = !muteMode; if (muteMode) mode = 0; invalidate() }
        x += gap
        val menuW = 30f * d
        r.set(w - pad - menuW, y0, w - pad, y1)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = 0xFF5A5C62.toInt(); c.drawRoundRect(r, 8f * d, 8f * d, p)
        p.style = Paint.Style.FILL; p.color = ink; p.textSize = 16f * d; p.textAlign = Paint.Align.CENTER
        c.drawText("⋮", r.centerX(), r.centerY() + 5.5f * d, p)
        hit(r) { onMenu?.invoke() }
        val freeL = x
        val freeR = w - pad - menuW - gap
        // 0.94: a wide, low page (the phone on its side): the steps go in the header's row, the 16 pads on one row
        val wide = w > 2.6f * h
        val selW = if (wide && mode == 1) 96f * d else 0f
        val selR = if (wide) freeL + selW else freeR
        if (mode == 1 && selR - freeL > 70f * d) {
            // ◂ the pad chosen ▸
            val aw = 24f * d
            r.set(freeL, y0, freeL + aw, y1); p.textSize = 15f * d; p.color = ink; c.drawText("◂", r.centerX(), r.centerY() + 5f * d, p)
            hit(r) { cur = (cur + 15) % 16; invalidate() }
            r.set(selR - aw, y0, selR, y1); c.drawText("▸", r.centerX(), r.centerY() + 5f * d, p)
            hit(r) { cur = (cur + 1) % 16; invalidate() }
            // its number, and its name when there is room for some of it
            val room = selR - freeL - 2 * aw
            p.textSize = 13f * d; p.color = colorOf(cur)
            val full = "${cur + 1} · " + bank.pads[cur].name.ifEmpty { tr("vide", "empty") }
            val nm = if (p.measureText("${cur + 1} · ABC…") <= room) ellipsize(full, room) else "${cur + 1}"
            p.textSize = if (nm == "${cur + 1}") 17f * d else 13f * d
            c.drawText(nm, (freeL + selR) / 2f, (y0 + y1) / 2f + 5f * d, p)
        } else if (!wide && mode == 0 && freeR - freeL > 60f * d) {
            p.typeface = cond; p.textSize = 15f * d; p.color = dim; p.letterSpacing = 0.08f; p.textAlign = Paint.Align.CENTER
            c.drawText("PADS", (freeL + freeR) / 2f, (y0 + y1) / 2f + 5f * d, p)
            p.letterSpacing = 0f
        }

        // the steps of the pattern: the pad chosen's, the one playing lit, (PAS) the bar shown
        val sH = if (wide) 16f * d else 12f * d
        val sTop = if (wide) (y0 + y1) / 2f - sH / 2f else pad + hh + 6f * d
        val sL = if (wide) (if (mode == 1) selR + gap else freeL) else pad
        val sR = if (wide) freeR else w - pad
        stripRect.set(sL, sTop, sR, sTop + sH)
        val sw = (sR - sL) / steps
        val playStep = if (playing && pos >= 0f) pos.toInt() else -1
        for (s in 0 until steps) {
            val l = sL + s * sw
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

        // the band of a pad (its •••), between the strip and the squares
        ctrls.clear()
        var top = if (wide) pad + hh + 6f * d else sTop + sH + 8f * d
        if (band in 0 until 16 && bank.pads[band].empty()) band = -1
        if (band >= 0) { val bh = if (wide) h - top - pad else 100f * d; drawBand(c, band, pad, top, w - pad, bh); top += bh + 6f * d }
        val padsShown = !(wide && band >= 0)              // (on its side, an open band takes the pads' row)
        val g = 6f * d
        // 0.92: the effects' column at the right (a pastille per pad with its effect: green on, red off)
        val withFx = (0 until 16).filter { bank.pads[it].fx != null && !bank.pads[it].empty() }
        val colW = if (withFx.isEmpty() || mode != 0 || !padsShown) 0f else 38f * d
        fxRects.clear()
        if (colW > 0f) {
            val cx0 = w - pad - colW + 4f * d
            val ph = minOf(34f * d, (h - top - pad) / maxOf(1, withFx.size) - 4f * d)
            for ((k, pi) in withFx.withIndex()) {
                val pd = bank.pads[pi]
                val rr = RectF(cx0, top + k * (ph + 4f * d), w - pad, top + k * (ph + 4f * d) + ph)
                p.style = Paint.Style.FILL; p.color = if (pd.fxOn) green else red; c.drawRoundRect(rr, 9f * d, 9f * d, p)
                if (pi == switchPad) { p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = 0xFFFFFFFF.toInt(); c.drawRoundRect(rr, 9f * d, 9f * d, p); p.style = Paint.Style.FILL }
                p.color = 0xFF14161A.toInt(); p.typeface = cond; p.textAlign = Paint.Align.CENTER; p.textSize = 12f * d
                c.drawText("${pi + 1}", rr.centerX(), rr.centerY() - (if (ph > 26f * d) 1f * d else -4f * d), p)
                if (ph > 26f * d) {
                    p.textSize = 8.5f * d
                    val nm = FxState.catalog?.all?.firstOrNull { it.id == pd.fx }?.label ?: "FX"
                    c.drawText(ellipsize(nm, rr.width() - 4f * d), rr.centerX(), rr.centerY() + 10f * d, p)
                }
                fxRects[pi] = rr
            }
        }
        if (!padsShown) for (rr in cellRects) rr.setEmpty()
        else if (wide) {
            val gw = 4f * d
            val cw = (w - 2 * pad - colW - 15 * gw) / 16f
            for (k in 0 until 16) {
                val rr = cellRects[k]
                rr.set(pad + k * (cw + gw), top, pad + k * (cw + gw) + cw, h - pad)
                if (mode == 0) drawPad(c, k, rr) else drawStep(c, page * 16 + k, rr, playStep)
            }
        } else {
        val side = minOf((w - 2 * pad - colW - 3 * g) / 4f, (h - top - pad - 3 * g) / 4f)
        val gx = (w - colW - (4 * side + 3 * g)) / 2f
        for (k in 0 until 16) {
            val rr = cellRects[k]
            rr.set(gx + (k % 4) * (side + g), top + (k / 4) * (side + g), gx + (k % 4) * (side + g) + side, top + (k / 4) * (side + g) + side)
            if (mode == 0) drawPad(c, k, rr) else drawStep(c, page * 16 + k, rr, playStep)
        }
        }
        // (it moves: drawn again at the next frame)
        if (playing || (0 until 16).any { info[3 + it] > 0.02f || info[3 + 16 + it] >= 0f }) postInvalidateOnAnimation()
        if (ctrlHeld >= 0) { p.style = Paint.Style.FILL; p.color = 0x99101113.toInt(); c.drawRect(0f, 0f, w, h, p); mini.draw(c) }
        if (switchPad >= 0 && switchKnob.shown) { p.style = Paint.Style.FILL; p.color = 0x99101113.toInt(); c.drawRect(0f, 0f, w, h, p); switchKnob.draw(c) }
    }

    /** pad [i]'s band: its name, how it plays (→ ← ↔, ↻, gate), FX, ✂ 🗑, then knobs ♯ VOL PAN DÉB FIN ATT DÉC SUS REL; ✕ closes it */
    private fun drawBand(c: Canvas, i: Int, x0: Float, y0: Float, x1: Float, bh: Float) {
        val pd = bank.pads[i]
        val col = colorOf(i)
        r.set(x0, y0, x1, y0 + bh)
        p.style = Paint.Style.FILL; p.color = 0xFF222327.toInt(); c.drawRoundRect(r, 10f * d, 10f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = col; c.drawRoundRect(r, 10f * d, 10f * d, p)
        p.style = Paint.Style.FILL
        val pad = 6f * d
        val rowH = 26f * d
        // ✕
        val xw = 28f * d
        r.set(x1 - pad - xw, y0 + pad, x1 - pad, y0 + pad + rowH)
        p.color = 0xFF34363B.toInt(); c.drawRoundRect(r, 7f * d, 7f * d, p)
        p.color = ink; p.textAlign = Paint.Align.CENTER; p.typeface = cond; p.textSize = 14f * d
        c.drawText("✕", r.centerX(), r.centerY() + 5f * d, p)
        hit(RectF(r)) { band = -1; invalidate() }
        // how it plays
        var x = x1 - pad - xw - 6f * d
        // 0.93: 🗑 (empty it) and ✂ (slice its sound), beside ✕
        for ((t, isDel) in listOf("🗑" to true, "✂" to false)) {
            val cw = 30f * d
            r.set(x - cw, y0 + pad, x, y0 + pad + rowH)
            p.color = if (isDel) 0xFF3A1F1F.toInt() else 0xFF2E2F34.toInt(); c.drawRoundRect(r, 7f * d, 7f * d, p)
            if (isDel) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = red; c.drawRoundRect(r, 7f * d, 7f * d, p); p.style = Paint.Style.FILL }
            p.color = ink; p.textAlign = Paint.Align.CENTER; p.textSize = 13f * d
            if (isDel) {
                // a bin, drawn (the emoji is not in every font)
                val cx = r.centerX(); val cy = r.centerY()
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.strokeCap = Paint.Cap.ROUND
                c.drawLine(cx - 6f * d, cy - 4.5f * d, cx + 6f * d, cy - 4.5f * d, p)
                c.drawLine(cx - 2f * d, cy - 6.5f * d, cx + 2f * d, cy - 6.5f * d, p)
                val bin = android.graphics.Path().apply { moveTo(cx - 4.5f * d, cy - 2.5f * d); lineTo(cx - 3.5f * d, cy + 6.5f * d); lineTo(cx + 3.5f * d, cy + 6.5f * d); lineTo(cx + 4.5f * d, cy - 2.5f * d) }
                c.drawPath(bin, p)
                c.drawLine(cx, cy - 0.5f * d, cx, cy + 4.5f * d, p)
                p.strokeCap = Paint.Cap.BUTT; p.style = Paint.Style.FILL
            } else c.drawText(t, r.centerX(), r.centerY() + 4.5f * d, p)
            hit(RectF(r)) { if (isDel) onDelete?.invoke(i) else onSlice?.invoke(i) }
            x = r.left - 4f * d
        }
        x -= 4f * d
        // FX: its effect (its window: the effect, its gesture)
        run {
            val cw = 40f * d
            r.set(x - cw, y0 + pad, x, y0 + pad + rowH)
            val has = pd.fx != null
            p.color = if (has) (if (pd.fxOn) 0xFF1F3A24.toInt() else 0xFF3A1F1F.toInt()) else 0xFF2E2F34.toInt(); c.drawRoundRect(r, 7f * d, 7f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = if (has) (if (pd.fxOn) green else red) else amber
            c.drawRoundRect(r, 7f * d, 7f * d, p); p.style = Paint.Style.FILL
            p.color = ink; p.textSize = 12.5f * d; p.textAlign = Paint.Align.CENTER
            c.drawText("FX", r.centerX(), r.centerY() + 4.5f * d, p)
            hit(RectF(r)) { onFx?.invoke(i) }
            x = r.left - 4f * d
        }
        val chips = listOf(Triple(tr("G", "G"), pd.gate) { pd.gate = !pd.gate }, Triple("↻", pd.looped) { pd.looped = !pd.looped },
            Triple("↔", pd.dir == 2) { pd.dir = if (pd.dir == 2) 0 else 2 }, Triple("←", pd.dir == 1) { pd.dir = if (pd.dir == 1) 0 else 1 },
            Triple("→", pd.dir == 0) { pd.dir = 0 })
        for ((t, on, f) in chips) {
            val cw = 30f * d
            r.set(x - cw, y0 + pad, x, y0 + pad + rowH)
            p.color = if (on) 0xFF4A3620.toInt() else 0xFF2E2F34.toInt(); c.drawRoundRect(r, 7f * d, 7f * d, p)
            if (on) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = amber; c.drawRoundRect(r, 7f * d, 7f * d, p); p.style = Paint.Style.FILL }
            p.color = if (on) 0xFFF7C489.toInt() else ink; p.textSize = 14f * d
            c.drawText(t, r.centerX(), r.centerY() + 5f * d, p)
            hit(RectF(r)) { f(); bank.apply(i); bank.save(); invalidate() }
            x = r.left - 4f * d
        }
        // its name, in what is left
        p.textAlign = Paint.Align.LEFT; p.textSize = 13f * d; p.color = col
        c.drawText(ellipsize("${i + 1} · ${pd.name}", x - x0 - 2 * pad), x0 + pad + 2f * d, y0 + pad + rowH / 2f + 4.5f * d, p)
        // the knobs
        fun ms(v: Int) = if (v >= 1000) "%.1f s".format(v / 1000f).replace(".0 s", " s") else "$v ms"
        fun near(l: List<Int>, v: Int) = l.indices.minByOrNull { Math.abs(l[it] - v) } ?: 0
        val sems = (-24..24).toList()
        val vols = (0..200 step 5).toList()
        val pans = (-100..100 step 5).toList()
        val atk = listOf(1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000)
        val dec = listOf(0, 10, 20, 50, 100, 200, 500, 1000, 2000)
        val sus = (0..100 step 5).toList()
        val rel = listOf(5, 10, 20, 50, 100, 200, 500, 1000, 2000, 4000)
        val ks = listOf(
            Ctrl("♯", sems.map { if (it > 0) "+$it" else if (it < 0) "−${-it}" else "±0" }, { pd.semi + 24 }, 24) { k -> pd.semi = k - 24 },
            Ctrl("VOL", vols.map { "$it %" }, { near(vols, pd.volPct) }, vols.indexOf(100)) { k -> pd.volPct = vols[k] },
            Ctrl("PAN", pans.map { if (it == 0) "C" else if (it < 0) "G ${-it}" else "D $it" }, { near(pans, pd.pan) }, pans.indexOf(0)) { k -> pd.pan = pans[k] },
            Ctrl(tr("DÉB", "START"), (0..99).map { "$it %" }, { pd.startPct }, 0) { k -> pd.startPct = k; if (pd.endPct <= k) pd.endPct = k + 1 },
            Ctrl("FIN", (1..100).map { "$it %" }, { pd.endPct - 1 }, 99) { k -> pd.endPct = k + 1; if (pd.startPct >= k + 1) pd.startPct = k },
            Ctrl("ATT", atk.map { ms(it) }, { near(atk, pd.atkMs) }, 0) { k -> pd.atkMs = atk[k] },
            Ctrl(tr("DÉC", "DEC"), dec.map { if (it == 0) "—" else ms(it) }, { near(dec, pd.decMs) }, 0) { k -> pd.decMs = dec[k] },
            Ctrl("SUS", sus.map { "$it %" }, { near(sus, pd.susPct) }, sus.indexOf(100)) { k -> pd.susPct = sus[k] },
            Ctrl("REL", rel.map { ms(it) }, { near(rel, pd.relMs) }, 0) { k -> pd.relMs = rel[k] })
        val kt = y0 + pad + rowH + 4f * d
        val cellW = (x1 - x0 - 2 * pad) / ks.size
        val kh = y0 + bh - pad - kt
        val rad = minOf(cellW * 0.3f, (kh - 18f * d) / 2f).coerceAtLeast(8f * d)
        for ((k, ct) in ks.withIndex()) {
            val kx = x0 + pad + cellW * (k + 0.5f)
            val ky = kt + rad + 2f * d
            val n = ct.labels.size
            val idx = ct.index().coerceIn(0, n - 1)
            val frac = if (n > 1) idx / (n - 1f) else 0f
            p.style = Paint.Style.FILL; p.color = 0xFF2A2B30.toInt(); c.drawCircle(kx, ky, rad, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f * d; p.strokeCap = Paint.Cap.ROUND
            val changed = idx != ct.def
            p.color = if (changed) amber else 0xFF6B6D73.toInt()
            r.set(kx - rad + 3f * d, ky - rad + 3f * d, kx + rad - 3f * d, ky + rad - 3f * d)
            c.drawArc(r, 135f, 270f * frac, false, p)
            val a = Math.toRadians(135.0 + 270.0 * frac)
            p.strokeWidth = 2f * d; p.color = ink
            c.drawLine(kx, ky, kx + Math.cos(a).toFloat() * (rad - 5f * d), ky + Math.sin(a).toFloat() * (rad - 5f * d), p)
            p.strokeCap = Paint.Cap.BUTT; p.style = Paint.Style.FILL
            p.textAlign = Paint.Align.CENTER; p.typeface = cond; p.textSize = (if (ks.size > 7) 9.8f else 10.5f) * d
            p.color = if (changed) 0xFFF7C489.toInt() else ink
            c.drawText(ellipsize(ct.name + " " + ct.labels[idx], cellW - 2f * d), kx, ky + rad + 13f * d, p)
            ctrls += ct
            hit(RectF(x0 + pad + cellW * k, kt, x0 + pad + cellW * (k + 1), y0 + bh), ctrl = ctrls.size - 1) { }
        }
    }

    /** asleep: the page says so, and ⏻ wakes it */
    private fun drawAsleep(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        c.drawColor(0xFF232427.toInt())
        val pad = 10f * d
        chip(c, pad, pad + 2f * d, pad + 32f * d, POWER, 0xFF5A5C62.toInt(), false, 34f * d)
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
        c.drawText(tr("Allumer", "Turn on"), r.centerX() + 11f * d, r.centerY() + 5f * d, p)
        drawIcon(c, POWER, r.centerX() - 34f * d, r.centerY(), p.color)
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
        p.color = mix(0xFF1E1F22.toInt(), col, 0.16f + 0.25f * lvl)
        c.drawRoundRect(rr, 8f * d, 8f * d, p)
        if (i == cur || i == band) { p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = col; c.drawRoundRect(rr, 8f * d, 8f * d, p); p.style = Paint.Style.FILL }
        // its shape, and where it is playing: what has played in its colour (inverted), a line where it is
        val prog = info[3 + 16 + i]
        val wv = pd.wave
        val wTop = rr.top + 20f * d
        val wBot = rr.bottom - 20f * d
        if (wv != null && wBot - wTop > 8f * d) {
            val n = wv.size
            val bw = (rr.width() - 10f * d) / n
            val mid = (wTop + wBot) / 2f
            val half = (wBot - wTop) / 2f
            for (k in 0 until n) {
                val bx = rr.left + 5f * d + k * bw
                val played = prog >= 0f && (if (pd.dir == 1) (k + 0.5f) / n >= prog else (k + 0.5f) / n <= prog)
                val inPart = (k + 0.5f) / n >= pd.startPct / 100f && (k + 0.5f) / n <= pd.endPct / 100f
                p.color = if (!inPart) mix(0xFF1E1F22.toInt(), col, 0.18f) else if (played) col else mix(0xFF1E1F22.toInt(), col, 0.55f)
                val hh = maxOf(0.8f * d, wv[k] * half)
                c.drawRect(bx, mid - hh, bx + maxOf(1f, bw - 1f * d), mid + hh, p)
            }
            if (prog >= 0f) {
                val px = rr.left + 5f * d + prog * (rr.width() - 10f * d)
                p.color = 0xFFFFFFFF.toInt(); c.drawRect(px - 0.75f * d, wTop - 2f * d, px + 0.75f * d, wBot + 2f * d, p)
            }
        }
        p.color = ink
        p.textSize = 11f * d; p.textAlign = Paint.Align.LEFT; c.drawText("${i + 1}", rr.left + 6f * d, rr.top + 14f * d, p)
        // its ••• (its band), top right
        val dot = RectF(rr.right - 26f * d, rr.top + 3f * d, rr.right - 3f * d, rr.top + 19f * d)
        p.color = if (i == band) amber else 0xFF3A3C41.toInt(); c.drawRoundRect(dot, 8f * d, 8f * d, p)
        p.color = if (i == band) 0xFF1E1F22.toInt() else ink; p.textAlign = Paint.Align.CENTER; p.textSize = 11f * d
        c.drawText("•••", dot.centerX(), dot.centerY() + 3.5f * d, p)
        dotRects[i].set(dot.left - 4f * d, dot.top - 3f * d, dot.right + 3f * d, dot.bottom + 4f * d)
        // its marks: how it plays, pitch, gate, choke
        val marks = listOfNotNull(when (pd.dir) { 1 -> "←"; 2 -> "↔"; else -> null }, if (pd.looped) "↻" else null,
            if (pd.semi != 0) (if (pd.semi > 0) "+${pd.semi}" else "${pd.semi}") else null,
            if (pd.gate) "G" else null, if (pd.choke > 0) "C${pd.choke}" else null).joinToString(" ")
        if (marks.isNotEmpty()) {
            // after its number, as far as its •••
            p.textSize = 11f * d; val nx = rr.left + 6f * d + p.measureText("${i + 1}") + 6f * d
            p.textAlign = Paint.Align.LEFT; p.textSize = 10.5f * d; p.color = 0xFFF7C489.toInt()
            if (dot.left - 3f * d - nx > 14f * d) c.drawText(ellipsize(marks, dot.left - 3f * d - nx), nx, rr.top + 14f * d, p)
        }
        // its name, one line at the bottom
        p.textAlign = Paint.Align.CENTER; p.textSize = 11.5f * d
        p.color = if (pd.missing) red else ink
        val name = if (pd.missing) tr("manquant", "missing") else if (pd.busy) "…" else pd.name
        c.drawText(ellipsize(name, rr.width() - 8f * d), rr.centerX(), rr.bottom - 6f * d, p)
        // 0.96: muted: darkened, a red speaker crossed out; in the mute mode, a red frame on every pad that can be
        if (pd.muted) {
            p.color = 0xAA15161A.toInt(); c.drawRoundRect(rr, 8f * d, 8f * d, p)
            drawIcon(c, MUTE, rr.centerX(), rr.centerY(), red)
        }
        if (muteMode) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = if (pd.muted) red else 0x66E5484D
            c.drawRoundRect(rr, 8f * d, 8f * d, p); p.style = Paint.Style.FILL
        }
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
    private val switchHold = Runnable {
        val pi = switchPad
        if (pi < 0) return@Runnable
        longFired = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        switchKnob.labels = listOf(tr("Marche", "On"), tr("Arrêt", "Off"), tr("Supprimer", "Delete"))
        switchKnob.title = tr("Effet du pad ${pi + 1}", "Pad ${pi + 1}'s effect")
        switchKnob.stepDp = 28f
        val r0 = fxRects[pi] ?: RectF(downX, downY, downX, downY)
        switchKnob.show(r0.left, r0.centerY(), if (bank.pads[pi].fxOn) 0 else 1, false, width.toFloat(), height.toFloat())
        parent?.requestDisallowInterceptTouchEvent(true)
        invalidate()
    }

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
                // a knob of the band: pressed, turned by going up or down
                if (first) hits.firstOrNull { it.ctrl >= 0 && it.rect.contains(x, y) }?.let { hk ->
                    val ct = ctrls.getOrNull(hk.ctrl) ?: return true
                    ctrlHeld = hk.ctrl; ctrlAt = System.currentTimeMillis(); ctrlTurned = false
                    mini.labels = ct.labels; mini.title = ct.name
                    mini.stepDp = if (ct.labels.size > 80) 3.5f else if (ct.labels.size > 40) 6f else if (ct.labels.size > 20) 10f else 16f
                    mini.show(x, y, ct.index().coerceIn(0, ct.labels.size - 1), false, width.toFloat(), height.toFloat())
                    parent?.requestDisallowInterceptTouchEvent(true)
                    invalidate()
                    return true
                }
                // an effect's pastille: a tap on/off; held 0.7 s, its switch (Marche, Arrêt, Supprimer: the finger slides)
                if (bank.on && first) fxRects.entries.firstOrNull { it.value.contains(x, y) }?.let { (pi, rr) ->
                    switchPad = pi; switchTurned = false
                    postDelayed(switchHold, 700)
                    downHit = Hit(RectF(rr), null, {
                        val pd = bank.pads[pi]; pd.fxOn = !pd.fxOn; bank.applyFx(pi); bank.save()
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); invalidate()
                    })
                    return true
                }
                // a pad's •••: its band
                if (bank.on && mode == 0 && first) {
                    val dk = (0 until 16).firstOrNull { !bank.pads[it].empty() && dotRects[it].contains(x, y) }
                    if (dk != null) { downHit = Hit(RectF(dotRects[dk]), null, { band = if (band == dk) -1 else dk; invalidate() }); return true }
                }
                val k = if (bank.on) cellAt(x, y) else -1
                if (k >= 0) {
                    if (mode == 0 && muteMode) {
                        if (!bank.pads[k].empty()) { bank.toggleMute(k); performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); invalidate() }
                    } else if (mode == 0) {
                        val pd = bank.pads[k]
                        if (pd.empty()) { if (first) { longPad = -1; downHit = Hit(RectF(cellRects[k]), null, { onPick?.invoke(k) }) } }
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
            MotionEvent.ACTION_MOVE -> if (switchPad >= 0 && switchKnob.shown) {
                if (switchKnob.move(e.y)) { switchTurned = true; performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); invalidate() }
            } else if (ctrlHeld >= 0) {
                if (mini.move(e.y)) {
                    val bi = band
                    ctrls.getOrNull(ctrlHeld)?.set(mini.index)
                    if (bi >= 0) bank.apply(bi)
                    ctrlTurned = true
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    invalidate()
                }
            } else {
                if (Math.abs(e.x - downX) > slop * 2 || Math.abs(e.y - downY) > slop * 2) {
                    removeCallbacks(longPress); removeCallbacks(switchHold)
                    if (longStep >= 0) longStep = -1
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                held.remove(e.getPointerId(i))?.let { Native.padRelease(it) }
            }
            MotionEvent.ACTION_UP -> if (switchPad >= 0 && switchKnob.shown) {
                // the switch: what the finger is on when it lifts
                removeCallbacks(switchHold)
                val pi = switchPad; switchPad = -1
                val choice = switchKnob.index
                switchKnob.hide(); downHit = null; longFired = false
                val pd = bank.pads[pi]
                when (choice) {
                    0 -> { pd.fxOn = true; bank.applyFx(pi); bank.save() }
                    1 -> { pd.fxOn = false; bank.applyFx(pi); bank.save() }
                    else -> onFxDelete?.invoke(pi)
                }
                invalidate()
            } else if (ctrlHeld >= 0) {
                val k = ctrlHeld
                ctrlHeld = -1; mini.hide()
                val ct = ctrls.getOrNull(k)
                if (ct != null && band >= 0) {
                    if (!ctrlTurned && System.currentTimeMillis() - ctrlAt < 300) {
                        val now = System.currentTimeMillis()
                        if (lastTapCtrl == k && now - lastTapAt < 450) { ct.set(ct.def); bank.apply(band); lastTapCtrl = -1; performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
                        else { lastTapCtrl = k; lastTapAt = now }
                    }
                    bank.save()
                }
                invalidate()
            } else {
                removeCallbacks(longPress); removeCallbacks(switchHold); switchPad = -1
                held.remove(e.getPointerId(i))?.let { Native.padRelease(it) }
                held.values.forEach { Native.padRelease(it) }; held.clear()
                val h = downHit
                if (h != null && !longFired && h.rect.contains(e.x, e.y)) h.f()
                downHit = null; longPad = -1; longStep = -1
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(switchHold); switchPad = -1; switchKnob.hide()
                if (ctrlHeld >= 0) { ctrlHeld = -1; mini.hide(); bank.save() }
                removeCallbacks(longPress)
                held.values.forEach { Native.padRelease(it) }; held.clear()
                downHit = null; longPad = -1; longStep = -1
            }
        }
        return true
    }

    companion object {
        /** drawn, not written (see drawIcon) */
        const val POWER = "⏻"
        const val MUTE = "MUTE"
    }
}
