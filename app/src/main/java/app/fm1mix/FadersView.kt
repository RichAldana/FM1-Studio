package app.fm1mix

import android.content.Context
import android.graphics.*
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

/**
 * The faders panel (Faders.kt): eight faders, each its CC. Moving one sends its value; a finger held still on one for
 * 1.5 s asks to give it a CC ([onAssign]); a double tap puts it back to its origin. Faders.list is what it shows.
 */
class FadersView(ctx: Context) : View(ctx) {
    /** a fader was moved (by this panel): its number and value */
    var onMove: ((Int, Int) -> Unit)? = null
    /** the profile last loaded or saved (shown in the strip at the top; empty: none) */
    var profile = ""
    /** the strip at the top was tapped: the profiles */
    var onProfiles: (() -> Unit)? = null
    /** a finger held still on fader [i] */
    var onAssign: ((Int) -> Unit)? = null

    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val amber = 0xFFF29B38.toInt()
    private var active = -1
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var held = false
    private var lastTapAt = 0L
    private var lastTapFader = -1
    private val hold = Runnable {
        if (active >= 0 && !moved) { held = true; performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onAssign?.invoke(active) }
    }

    private fun headH() = 26f * d
    private fun labelH() = headH() + 20f * d
    private fun footH() = 22f * d
    private fun slot(i: Int) = width.toFloat() / Faders.N * i
    private fun trackTop() = labelH() + 4f * d
    private fun trackBottom() = height - footH() - 4f * d

    override fun onDraw(c: Canvas) {
        c.drawColor(0xFF2B2D31.toInt())
        // the strip: the profile, a tap opens the profiles
        r.set(8f * d, 3f * d, width - 8f * d, headH() - 3f * d)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0xFF4A4C52.toInt()
        c.drawRoundRect(r, 9f * d, 9f * d, p)
        p.style = Paint.Style.FILL; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 11f * d; p.textAlign = Paint.Align.LEFT
        p.color = if (profile.isEmpty()) 0xFF9A978F.toInt() else amber
        c.drawText((if (profile.isEmpty()) tr("Profils de faders", "Faders profiles") else profile) + "  ▾", 18f * d, headH() / 2f + 4f * d, p)
        val w = width.toFloat() / Faders.N
        for (i in 0 until Faders.N) {
            val f = Faders.list[i]
            val cx = slot(i) + w / 2f
            p.textAlign = Paint.Align.CENTER
            p.style = Paint.Style.FILL
            p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 11f * d
            p.color = if (f.assigned) 0xFFD9D6CE.toInt() else 0xFF6A6C72.toInt()
            val title = f.title()
            val room = w - 4f * d
            val wide = p.measureText(title)
            if (wide > room) p.textSize = p.textSize * room / wide      // a name never runs into the next fader's
            c.drawText(title, cx, labelH() - 4f * d, p)
            p.textSize = 11f * d
            // the groove, and what is filled
            val top = trackTop(); val bot = trackBottom()
            r.set(cx - 3f * d, top, cx + 3f * d, bot)
            p.color = 0xFF1C1D21.toInt(); c.drawRoundRect(r, 3f * d, 3f * d, p)
            val y = bot - (bot - top) * f.value / 127f
            r.set(cx - 3f * d, y, cx + 3f * d, bot)
            p.color = if (f.assigned) amber else 0xFF55575C.toInt(); c.drawRoundRect(r, 3f * d, 3f * d, p)
            // the origin's tick
            val oy = bot - (bot - top) * f.origin / 127f
            p.color = 0xFF8E8C87.toInt(); c.drawRect(cx - 9f * d, oy - 0.8f * d, cx - 5f * d, oy + 0.8f * d, p)
            // the cap
            r.set(cx - 15f * d, y - 9f * d, cx + 15f * d, y + 9f * d)
            p.color = if (i == active && !held) 0xFFE9E6DE.toInt() else 0xFFC9C6BE.toInt(); c.drawRoundRect(r, 5f * d, 5f * d, p)
            p.color = 0xFF2B2D31.toInt(); c.drawRect(cx - 12f * d, y - 0.8f * d, cx + 12f * d, y + 0.8f * d, p)
            // the value and the channel
            p.typeface = Typeface.DEFAULT; p.textSize = 10f * d; p.color = 0xFF9A978F.toInt()
            c.drawText(if (f.assigned) "${f.value} · ${f.ch}" else tr("tiens 1,5 s", "hold 1.5 s"), cx, height - 6f * d, p)
        }
    }

    private fun inStrip(y: Float) = y < headH()

    private fun fader(x: Float) = (x / (width.toFloat() / Faders.N)).toInt().coerceIn(0, Faders.N - 1)

    private fun valueAt(y: Float): Int {
        val top = trackTop(); val bot = trackBottom()
        return Math.round(((bot - y) / (bot - top)).coerceIn(0f, 1f) * 127f)
    }

    /** sets fader [i] to [v] and tells (onMove) */
    private fun setTo(i: Int, v: Int) {
        val f = Faders.list[i]
        if (v == f.value) return
        f.value = v
        onMove?.invoke(i, v)
        invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (inStrip(e.y)) { onProfiles?.invoke(); return true }
                parent?.requestDisallowInterceptTouchEvent(true)
                active = fader(e.x); downX = e.x; downY = e.y; moved = false; held = false
                val now = System.currentTimeMillis()
                if (lastTapFader == active && now - lastTapAt < 320) {
                    // a double tap: back to its origin
                    lastTapFader = -1
                    setTo(active, Faders.list[active].origin)
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    moved = true      // (no long press, no jump to the finger)
                } else postDelayed(hold, Faders.HOLD_MS)
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> if (active >= 0 && !held) {
                if (!moved && (Math.abs(e.x - downX) > slop || Math.abs(e.y - downY) > slop)) {
                    moved = true; removeCallbacks(hold)
                }
                // the cap follows the finger up and down, from the first move (a tap does not jump it)
                if (moved && Math.abs(e.y - downY) > slop / 2f) setTo(active, valueAt(e.y))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(hold)
                if (e.actionMasked == MotionEvent.ACTION_UP && !moved && !held && active >= 0) { lastTapFader = active; lastTapAt = System.currentTimeMillis() }
                active = -1; held = false
                invalidate()
            }
        }
        return true
    }
}
