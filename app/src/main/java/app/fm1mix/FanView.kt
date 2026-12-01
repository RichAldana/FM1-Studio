// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix: RichAldana
package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View

/**
 * Several FM-1s (beta, step 2b): the fan that opens under the top bar's output switch when it is held. The sources
 * sit on an arc under the switch; the finger slides to one ([track]) and lets go on it ([at]). Drawn over the whole
 * screen, it takes no touch itself: the switch passes the finger on.
 */
class FanView(ctx: Context, private val ax: Float, private val ay: Float, val items: List<Item>) : View(ctx) {
    class Item(val id: String, val name: String, val usable: Boolean)

    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val at = IntArray(2)
    private var sel = -1
    private val rad = 31f * d

    /** the centre of item [i] on the screen */
    private fun centre(i: Int): Pair<Float, Float> {
        val n = items.size
        val span = Math.toRadians(if (n <= 2) 70.0 else 120.0)
        val a = if (n == 1) Math.PI / 2 else Math.PI / 2 + span / 2 - span * i / (n - 1)
        val dist = 92f * d
        var x = ax + (Math.cos(a) * dist).toFloat()
        val y = ay + 18f * d + (Math.sin(a) * dist).toFloat()
        val sw = resources.displayMetrics.widthPixels
        x = x.coerceIn(rad + 4f * d, sw - rad - 4f * d)
        return x to y
    }

    /** the item under the screen's point, or -1 */
    fun at(rx: Float, ry: Float): Int {
        for (i in items.indices) {
            val (x, y) = centre(i)
            if (Math.hypot((rx - x).toDouble(), (ry - y).toDouble()) < rad * 1.25f && items[i].usable) return i
        }
        return -1
    }

    fun track(rx: Float, ry: Float) {
        val k = at(rx, ry)
        if (k != sel) { sel = k; if (k >= 0) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); invalidate() }
    }

    override fun onDraw(c: Canvas) {
        getLocationOnScreen(at)
        c.translate(-at[0].toFloat(), -at[1].toFloat())
        p.style = Paint.Style.FILL; p.color = 0x66000000; c.drawRect(at[0].toFloat(), at[1].toFloat(), at[0] + width.toFloat(), at[1] + height.toFloat(), p)
        for (i in items.indices) {
            val (x, y) = centre(i)
            val it = items[i]
            p.style = Paint.Style.FILL
            p.color = if (i == sel) 0xFF3A2A16.toInt() else 0xFF2A2B2F.toInt()
            c.drawCircle(x, y, rad, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d
            p.color = if (i == sel) 0xFFF29B38.toInt() else 0xFF3A3B40.toInt()
            c.drawCircle(x, y, rad, p)
            p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT
            p.textSize = 12f * d
            p.color = if (!it.usable) 0xFF6A6C72.toInt() else if (i == sel) 0xFFF7C489.toInt() else 0xFFF3E9DA.toInt()
            c.drawText(it.name, x, y + 4f * d, p)
            if (!it.usable) { p.textSize = 9f * d; c.drawText(tr("absent", "absent"), x, y + 17f * d, p) }
        }
        // the beta pill, under the fan
        val label = tr("bêta", "beta")
        p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 10f * d
        val w = p.measureText(label) + 12f * d
        val bx = ax; val by = ay + 18f * d + 92f * d + rad + 16f * d
        p.color = 0xFFF29B38.toInt()
        c.drawRoundRect(bx - w / 2, by - 8f * d, bx + w / 2, by + 8f * d, 8f * d, 8f * d, p)
        p.color = 0xFF1E1F22.toInt(); c.drawText(label, bx, by + 3.5f * d, p)
        p.typeface = Typeface.DEFAULT
    }
}
