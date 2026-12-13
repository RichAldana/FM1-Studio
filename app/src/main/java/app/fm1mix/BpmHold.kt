/*
 * FM1 Mix: the BPM pill's gesture (0.89), the same on the effects panel and the loops page.
 *  - a tap: TAP (the tempo from the taps, as before);
 *  - held 0.7 s: a knob beside the finger (40 to 240), turned by moving the finger up or down; let go: the tempo stays;
 *  - held then let go without turning it: back to the starting tempo (the one the app had when it opened).
 * (A double tap did that before: it fought with TAP, whose taps come quickly one after the other.)
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.view.HapticFeedbackConstants
import android.view.View

object Bpm {
    const val MIN = 40
    const val MAX = 240
    /** the tempo when the app opened (the first one seen) */
    var initial = 0f
        private set
    fun note(v: Float) { if (initial <= 0f && v >= MIN) initial = v }
    fun set(ctx: Context, v: Float) {
        Native.fxSetBpm(v)
        ctx.getSharedPreferences("fm1mix", Context.MODE_PRIVATE).edit().putInt("appBpm", v.toInt()).apply()
    }
}

class BpmHold(private val view: View, d: Float, private val current: () -> Float) {
    private val dd = d
    val knob = FloatKnob(d).apply { labels = (Bpm.MIN..Bpm.MAX).map { it.toString() }; title = "BPM"; stepDp = 5f }
    private var pressed = false
    private var on = false
    private var turned = false
    private var x = 0f
    private var y = 0f
    private val hold = Runnable {
        if (!pressed) return@Runnable
        on = true; turned = false
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        knob.title = if (Bpm.initial > 0f) "BPM ↺${Bpm.initial.toInt()}" else "BPM"
        knob.show(x, y, (current().toInt() - Bpm.MIN).coerceIn(0, Bpm.MAX - Bpm.MIN), false, view.width.toFloat(), view.height.toFloat())
        view.parent?.requestDisallowInterceptTouchEvent(true)
        view.invalidate()
    }

    val active get() = pressed

    fun down(x: Float, y: Float) {
        Bpm.note(current())
        pressed = true; on = false; this.x = x; this.y = y
        view.postDelayed(hold, 700)
    }

    /** true: the finger is this gesture's */
    fun move(x: Float, y: Float): Boolean {
        if (!pressed) return false
        if (on) {
            if (knob.move(y)) {
                turned = true
                Bpm.set(view.context, (knob.index + Bpm.MIN).toFloat())
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            view.invalidate()
        } else if (Math.abs(x - this.x) > 24f * dd || Math.abs(y - this.y) > 24f * dd) {
            view.removeCallbacks(hold); pressed = false
        }
        return true
    }

    /** the finger lifted; true: it was this gesture's */
    fun up(): Boolean {
        if (!pressed) return false
        view.removeCallbacks(hold)
        pressed = false
        if (on) {
            on = false; knob.hide()
            if (!turned && Bpm.initial > 0f) { Bpm.set(view.context, Bpm.initial); view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
        } else Native.fxTap()
        view.invalidate()
        return true
    }

    fun cancel() { view.removeCallbacks(hold); pressed = false; on = false; knob.hide() }

    fun draw(c: Canvas) { if (on) knob.draw(c) }
}
