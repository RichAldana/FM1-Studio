// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix: RichAldana
package app.fm1mix

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

/**
 * The order of the panels (0.56, Ma session › Panneaux › Ordre des panneaux): a carousel of the panels as they look
 * (a small capture of each: [shots]), the one in the middle is the one chosen. Three ways:
 *  - slide a finger sideways: the carousel turns (which panel is chosen);
 *  - "Plus tôt" / "Plus tard": the chosen one goes one place earlier or later;
 *  - hold the chosen card, then slide: it is carried, and takes the place of each card it passes.
 * Every change goes to [onChange] (the new order of [ids]).
 */
class PanelOrderView(ctx: Context, private val ids: MutableList<String>, private val names: Map<String, String>,
                     private val shots: Map<String, Bitmap?>, private val onChange: (List<String>) -> Unit) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private var sel = 0
    private var frac = 0f            // the carousel being turned by a finger, in cards
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var moved = false
    private var carry = false
    private var pressing = false
    private val hold = Runnable {
        if (pressing && !moved && ids.size > 1) { carry = true; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); invalidate() }
    }
    private val btnL = RectF()
    private val btnR = RectF()
    private var bigW = 0f
    private var bigH = 0f
    private var slot = 0f

    /** a card is about 0.55 of the width; the carousel's height follows the panels' own proportion */
    private fun ratio(): Float = shots.values.firstOrNull { it != null }?.let { it.height.toFloat() / it.width } ?: 1.15f

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        val bw = minOf(w * 0.52f, 230f * d / ratio().coerceIn(0.2f, 1.6f) * 0.9f)
        val big = bw * ratio().coerceIn(0.2f, 1.6f)
        setMeasuredDimension(w, (big + 40f * d + 22f * d + 56f * d).toInt())
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val ar = ratio().coerceIn(0.2f, 1.6f)
        bigW = minOf(w * 0.52f, 230f * d / ar * 0.9f)
        bigH = bigW * ar
        slot = bigW * 0.74f
        val cy = 14f * d + bigH / 2f
        // the cards, the farthest first
        val order = ids.indices.sortedByDescending { Math.abs(it - sel - frac) }
        for (i in order) {
            val s = i - sel - frac
            if (Math.abs(s) > 2.2f) continue
            val sc = 1f - 0.34f * minOf(1f, Math.abs(s))
            val cx = w / 2f + s * slot
            val cw = bigW * sc
            val ch = bigH * sc
            val lift = if (carry && i == sel) -6f * d else 0f
            card(c, ids[i], i, cx, cy + lift, cw, ch, sc, i == sel && Math.abs(frac) < 0.5f)
        }
        // the dots
        val gap = 14f * d
        val dy = 14f * d + bigH + 28f * d
        p.style = Paint.Style.FILL
        for (i in ids.indices) {
            p.color = if (i == sel) 0xFFF29B38.toInt() else 0xFF5A5C62.toInt()
            c.drawCircle(w / 2f + (i - (ids.size - 1) / 2f) * gap, dy, if (i == sel) 3.6f * d else 2.8f * d, p)
        }
        // "Plus tôt" / "Plus tard"
        val by = dy + 10f * d
        val bw2 = (w - 36f * d) / 2f
        btnL.set(12f * d, by, 12f * d + bw2, by + 42f * d)
        btnR.set(24f * d + bw2, by, 24f * d + 2 * bw2, by + 42f * d)
        for ((rc, txt, on) in listOf(Triple(btnL, "◀  " + tr("Plus tôt", "Earlier"), sel > 0), Triple(btnR, tr("Plus tard", "Later") + "  ▶", sel < ids.size - 1))) {
            p.style = Paint.Style.FILL; p.color = if (on) 0xFF3A3B40.toInt() else 0xFF2F3034.toInt()
            c.drawRoundRect(rc, 14f * d, 14f * d, p)
            p.color = if (on) 0xFFF3E9DA.toInt() else 0xFF6A6C72.toInt(); p.textAlign = Paint.Align.CENTER; p.textSize = 14f * d; p.typeface = Typeface.DEFAULT
            c.drawText(txt, rc.centerX(), rc.centerY() + 5f * d, p)
        }
    }

    private fun card(c: Canvas, id: String, i: Int, cx: Float, cy: Float, cw: Float, ch: Float, sc: Float, chosen: Boolean) {
        r.set(cx - cw / 2f - 5f * d, cy - ch / 2f - 5f * d, cx + cw / 2f + 5f * d, cy + ch / 2f + 5f * d)
        p.style = Paint.Style.FILL; p.color = 0xFF1E1F22.toInt(); c.drawRoundRect(r, 12f * d, 12f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = if (chosen) 2.2f * d else 1.2f * d
        p.color = if (chosen) 0xFFF29B38.toInt() else 0xFF3A3B40.toInt(); c.drawRoundRect(r, 12f * d, 12f * d, p)
        val inner = RectF(cx - cw / 2f, cy - ch / 2f, cx + cw / 2f, cy + ch / 2f)
        val b = shots[id]
        c.save()
        val clip = android.graphics.Path().apply { addRoundRect(inner, 8f * d, 8f * d, android.graphics.Path.Direction.CW) }
        c.clipPath(clip)
        if (b != null) c.drawBitmap(b, null, inner, p.apply { style = Paint.Style.FILL; isFilterBitmap = true })
        else { p.style = Paint.Style.FILL; p.color = 0xFF1B1C1F.toInt(); c.drawRect(inner, p) }
        c.restore()
        // the badge: its place and its name
        val label = names[id] ?: id
        p.style = Paint.Style.FILL; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = (if (chosen) 14f else 11.5f) * d; p.textAlign = Paint.Align.CENTER
        val tw = p.measureText(label) + 34f * d * sc.coerceAtLeast(0.7f)
        val bh = (if (chosen) 26f else 20f) * d
        val by = cy + ch / 2f - bh / 2f
        r.set(cx - tw / 2f, by, cx + tw / 2f, by + bh)
        p.color = if (chosen) 0xFFF29B38.toInt() else 0xFF3A3B40.toInt(); c.drawRoundRect(r, bh / 2f, bh / 2f, p)
        p.color = 0xFF1E1F22.toInt(); c.drawCircle(r.left + bh / 2f, r.centerY(), bh * 0.36f, p)
        p.color = if (chosen) 0xFFF7C489.toInt() else 0xFFF29B38.toInt(); p.textSize = (if (chosen) 11f else 9.5f) * d
        c.drawText("${i + 1}", r.left + bh / 2f, r.centerY() + 4f * d, p)
        p.color = if (chosen) 0xFF1E1F22.toInt() else 0xFFF3E9DA.toInt(); p.textSize = (if (chosen) 14f else 11.5f) * d
        c.drawText(label, r.centerX() + bh * 0.4f, r.centerY() + 5f * d, p)
        p.typeface = Typeface.DEFAULT
    }

    /** the chosen card goes to place [to] (a neighbour's) */
    private fun move(to: Int) {
        if (to !in ids.indices || to == sel) return
        val id = ids.removeAt(sel); ids.add(to, id); sel = to
        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        onChange(ids.toList()); invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val slotPx = slot.coerceAtLeast(1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastX = e.x; moved = false; carry = false; pressing = true
                parent?.requestDisallowInterceptTouchEvent(true)
                postDelayed(hold, 450)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && (Math.abs(e.x - downX) > slop || Math.abs(e.y - downY) > slop)) { moved = true }
                if (carry) {
                    // (carried: each slot passed swaps it with that neighbour)
                    val dx = e.x - lastX
                    if (dx > slotPx * 0.6f) { move(sel + 1); lastX = e.x } else if (dx < -slotPx * 0.6f) { move(sel - 1); lastX = e.x }
                } else if (moved) {
                    removeCallbacks(hold)
                    frac = (-(e.x - downX) / slotPx).coerceIn(-(sel).toFloat(), (ids.size - 1 - sel).toFloat())
                    invalidate()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                pressing = false
                if (carry) { carry = false; invalidate() }
                else if (moved) {
                    sel = (sel + Math.round(frac)).coerceIn(0, ids.size - 1); frac = 0f; invalidate()
                } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                    when {
                        btnL.contains(e.x, e.y) -> move(sel - 1)
                        btnR.contains(e.x, e.y) -> move(sel + 1)
                        e.y < btnL.top -> {
                            val s = (e.x - width / 2f) / slotPx
                            val k = sel + Math.round(s)
                            if (k != sel && k in ids.indices) { sel = k; performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); invalidate() }
                        }
                    }
                }
            }
        }
        return true
    }
}
