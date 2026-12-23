package app.fm1mix

import android.content.Context
import android.graphics.*
import android.util.SparseArray
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import java.nio.ShortBuffer
import app.fm1mix.PanelLayout as L

/*
 * The emulated FM-1, drawn for a phone held upright and played by touch: screen, MASTER and 7 encoders (drag a knob up
 * or right to turn it), 14 buttons whose lights follow the firmware, and a two-tier keyboard of 27 keys (the height of
 * the touch is the velocity; a finger sliding across keys plays them in turn; several fingers at once).
 * The layout is PanelLayout, rebuilt for whatever size the view gets.
 */
class PanelView(ctx: Context, private val part: Int = PART_ALL) : View(ctx) {
    companion object {
        /** the whole panel; the screen, encoders and buttons; the keyboard (each part in its own swipe zone) */
        const val PART_ALL = 0
        const val PART_TOP = 1
        const val PART_KEYS = 2
        const val NOTES_NONE = 0
        const val NOTES_C = 1
        const val NOTES_ALL = 2
        private val NOTE = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        /** the note a key plays at [octave]: key ids 14..40 are F3..G5 at octave 0 */
        fun noteOf(id: Int, octave: Int) = 53 + (id - 14) + 12 * octave
        fun noteName(n: Int) = NOTE[Math.floorMod(n, 12)] + (Math.floorDiv(n, 12) - 1)
    }

    private val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.RGB_565)
    private val leds = FloatArray(41)
    private val down = BooleanArray(41)          // by matrix id: held by a finger
    private val farDown = BooleanArray(41)       // by matrix id: held on the plugged FM-1's panel (PANEL MIDI)
    private val farEnc = IntArray(8)             // by encoder id: its detents turned there so far, as last shown
    private var farSeen = false
    private val glow = FloatArray(8)             // 0.63.0: how lit each knob's ticks still are after a turn (encoders, then MASTER)
    private var glowAt = 0L
    private val encTurn = FloatArray(7)          // by index in layout.encs: where the knob points, in degrees
    /** MASTER, 0..1023 (set by the activity: each firmware's own) */
    var potValue = 1023
        set(v) { field = v.coerceIn(0, 1023); invalidate() }
    /** MASTER turned on the screen (kept per firmware by the activity) */
    var onPot: ((Int) -> Unit)? = null
    /**
     * 0.55: MASTER held 1.5 s without moving: a knob floats on the right of the finger with these steps (the knobs'
     * speed: ¼× ½× 1× 2×), on [potHoldAt]'s; the finger going up or down picks one, at once ([onPotHoldPick]); it stays on
     * release. MASTER's level does not move meanwhile. Empty: no such gesture.
     */
    var potHoldLabels: List<String> = emptyList()
    var potHoldAt: () -> Int = { 0 }
    var potHoldTitle = ""
    var onPotHoldPick: ((Int) -> Unit)? = null
    private val holdKnob = FloatKnob(ctx.resources.displayMetrics.density)
    /** the finger on MASTER: its pointer, where it landed (screen px), whether it moved past the slop, held long enough */
    private var potId = -1
    private var potX0 = 0f
    private var potY0 = 0f
    private var potMoved = false
    private var potHeld = false
    private val potHold = Runnable {
        if (potId < 0 || potMoved || potHoldLabels.isEmpty()) return@Runnable
        potHeld = true
        holdKnob.labels = potHoldLabels; holdKnob.title = potHoldTitle
        holdKnob.show(potX0, potY0, potHoldAt(), true, width.toFloat(), height.toFloat(), resources.displayMetrics.xdpi / 2.54f)   // 0.66.0: 1 cm further right: the finger hid it
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        parent?.requestDisallowInterceptTouchEvent(true)
        invalidate()
    }
    /** an encoder turned on the screen: its id and clicks (the motions record it) */
    var onEnc: ((Int, Int) -> Unit)? = null
    /** OCT- (-1) or OCT+ (+1) pressed on the screen (the activity follows the octave) */
    var onOct: ((Int) -> Unit)? = null
    /** the keyboard's octave as the activity follows it (0: the lower C is C4) */
    var octave = 0
        set(v) { if (v != field) { field = v; invalidate() } }
    /** the notes written on the keys: [NOTES_NONE], [NOTES_C] (the Cs, with their octave), [NOTES_ALL] */
    var noteNames = NOTES_C
        set(v) { if (v != field) { field = v; invalidate() } }
    /** Shown dimmed, untouchable, when the machine is off. */
    var powered = false
        set(v) { field = v; invalidate() }

    private var layout: L.Layout = L.build(1080f, 2000f)

    // colours: a dark grey unit with amber lights, as on the screenshot the user picked
    private val bg = 0xFF3A3C41.toInt()
    private val body = 0xFF45474C.toInt()
    private val ink = 0xFFD9D6CE.toInt()
    private val dim = 0xFF8E8C87.toInt()
    private val amber = 0xFFF29B38.toInt()
    private val green = 0xFF62D36E.toInt()
    private val btnFace = 0xFF2E3034.toInt()
    private val btnEdge = 0xFF26272A.toInt()
    private val knobFace = 0xFF1E1F22.toInt()
    private val knobRim = 0xFF2C2D31.toInt()
    private val whiteKey = 0xFFF3E9DA.toInt()
    private val whiteKeyLow = 0xFFE6D6C0.toInt()
    private val blackKey = 0xFF1C1C1E.toInt()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); letterSpacing = 0.12f
    }
    private val lcdPaint = Paint().apply { isFilterBitmap = false }
    private val r = RectF()

    private class Touch(val kind: Int, var index: Int, var lastX: Float, var lastY: Float) { var acc = 0f }
    private val touches = SparseArray<Touch>()

    /**
     * 0.99: called 30 times a second, but drawn only when something moved. The panel around the screen (knobs, buttons,
     * keys) is kept in [still], drawn again only when it changes; the firmware's screen goes over it.
     */
    private val still = android.graphics.RenderNode("fm1panel")
    private var stale = true
    private var lastPx = ShortArray(0)

    /** anything but the firmware's screen changed: the kept drawing is made again */
    override fun invalidate() { stale = true; super.invalidate() }

    fun update(px: ShortArray, ledValues: FloatArray) {
        var lit = false
        for (k in 0 until minOf(leds.size, ledValues.size)) if (Math.abs(leds[k] - ledValues[k]) > 0.01f) { lit = true; break }
        if (lit) System.arraycopy(ledValues, 0, leds, 0, minOf(leds.size, ledValues.size))
        var screen = false
        if (part != PART_KEYS && !java.util.Arrays.equals(px, lastPx)) {
            if (lastPx.size == px.size) System.arraycopy(px, 0, lastPx, 0, px.size) else lastPx = px.copyOf()
            bmp.copyPixelsFromBuffer(ShortBuffer.wrap(px))
            screen = true
        }
        if (lit) invalidate() else if (screen) super.invalidate()
    }

    /**
     * What the plugged FM-1's panel presses and turns (Native.panelIn: [held ids 0..31, 32..63, detents by encoder
     * id]): its buttons and keys shown pressed, its encoders turning, as if touched here (the emulated FM-1 already
     * got them). Called with each refresh; drawn again when something moved.
     */
    fun far(v: IntArray) {
        val held = (v[0].toLong() and 0xFFFFFFFFL) or (v[1].toLong() shl 32)
        var moved = false
        for (id in 0 until 41) { val on = (held shr id) and 1L != 0L; if (farDown[id] != on) { farDown[id] = on; moved = true } }
        for (e in 0 until 8) {
            val d = v[2 + e] - farEnc[e]
            farEnc[e] = v[2 + e]
            if (d == 0 || !farSeen) continue
            val i = layout.encs.indexOfFirst { it.id == e }
            if (i >= 0) { encTurn[i] = (encTurn[i] + d * 15f) % 360f; moved = true }
        }
        farSeen = true
        if (moved) invalidate()
    }

    private fun held(id: Int) = down[id] || farDown[id]

    fun clearScreen() {
        bmp.eraseColor(Color.BLACK)
        lastPx = ShortArray(0)
        leds.fill(0f)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        layout = when (part) {
            // 0.94: a wide, low view (the phone on its side): the FM-1 laid out wide, the keys on one row
            PART_TOP -> if (w > 2.2f * h) L.buildTopWide(w.toFloat(), h.toFloat()) else L.buildTop(w.toFloat(), h.toFloat())
            PART_KEYS -> if (w > 3f * h) L.buildKeysWide(w.toFloat(), h.toFloat()) else L.buildKeys(w.toFloat(), h.toFloat())
            else -> L.build(w.toFloat(), h.toFloat())
        }
        stale = true
    }

    // ------------------------------------------------------------------ drawing

    private fun mix(a: Int, b: Int, t0: Float): Int {
        val t = t0.coerceIn(0f, 1f)
        fun ch(s: Int): Int {
            val x = (a shr s) and 255
            val y = (b shr s) and 255
            return (x + (y - x) * t).toInt()
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun round(c: Canvas, x: Float, y: Float, w: Float, h: Float, rad: Float, color: Int) {
        fill.shader = null
        fill.color = color
        r.set(x, y, x + w, y + h)
        c.drawRoundRect(r, rad, rad, fill)
    }

    private fun label(c: Canvas, s: String, cx: Float, y: Float, size: Float, color: Int) {
        text.textSize = size
        text.color = color
        c.drawText(s, cx, y, text)
    }

    override fun onDraw(c: Canvas) {
        val l = layout
        run {
            val now = android.os.SystemClock.uptimeMillis(); val dt = if (glowAt == 0L) 0L else (now - glowAt).coerceAtMost(100L); glowAt = now
            var any = false
            for (k in glow.indices) if (glow[k] > 0f) { glow[k] = (glow[k] - dt / 900f).coerceAtLeast(0f); if (glow[k] > 0f) any = true }
            if (any) { stale = true; postInvalidateOnAnimation() } else glowAt = 0L
        }
        if (c.isHardwareAccelerated && width > 0 && height > 0) {
            if (stale || !still.hasDisplayList()) {
                still.setPosition(0, 0, width, height)
                val rc = still.beginRecording(width, height)
                try { drawStill(rc, l) } finally { still.endRecording() }
                stale = false
            }
            c.drawRenderNode(still)
        } else drawStill(c, l)
        if (part != PART_KEYS && powered) {            // the firmware's screen, over its bezel
            c.save()
            c.translate(l.ox, l.oy)
            c.scale(l.scale, l.scale)
            r.set(l.lcdX, l.lcdY, l.lcdX + l.lcdSize, l.lcdY + l.lcdSize)
            c.drawBitmap(bmp, null, r, lcdPaint)
            c.restore()
        }
        if (potHeld) holdKnob.draw(c)                  // (in the screen's pixels, over the panel)
    }

    /** all but the firmware's screen */
    private fun drawStill(c: Canvas, l: L.Layout) {
        c.drawColor(bg)
        c.save()
        c.translate(l.ox, l.oy)
        c.scale(l.scale, l.scale)

        if (part != PART_KEYS) drawUpper(c, l)
        if (part != PART_TOP) drawKeys(c, l)
        if (!powered) {
            fill.shader = null
            fill.color = 0x66000000
            c.drawRect(-2000f, -4000f, L.REF_W + 2000f, 6000f, fill)
        }
        c.restore()
    }

    private fun drawUpper(c: Canvas, l: L.Layout) {
        // the screen in its bezel
        round(c, l.bezelX, l.bezelY, l.bezelSize, l.bezelSize, 34f, 0xFF111214.toInt())
        if (!powered) {
            round(c, l.lcdX, l.lcdY, l.lcdSize, l.lcdSize, 6f, 0xFF050506.toInt())
            label(c, "OFF", l.lcdX + l.lcdSize / 2f, l.lcdY + l.lcdSize / 2f + 14f, 40f, 0xFF3A3B3F.toInt())
        }

        // knobs
        drawKnob(c, l.pot, -135f + 270f * potValue / 1023f, true, 7)
        for (i in l.encs.indices) drawKnob(c, l.encs[i], encTurn[i], false, i)

        // buttons: the light tints the frame and the label
        for (b in l.buttons) {
            val led = if (powered) leds[b.id].coerceIn(0f, 1f) else 0f
            val tint = if (b.id == 12) green else amber
            val sink = if (held(b.id)) 4f else 0f
            round(c, b.x, b.y + 5f, b.w, b.h, 18f, btnEdge)
            if (held(b.id)) round(c, b.x, b.y + sink, b.w, b.h, 18f, 0xFF27292C.toInt())
            else {                                           // 0.63.0: a soft gradient face
                fill.color = 0xFFFFFFFF.toInt()
                fill.shader = LinearGradient(0f, b.y, 0f, b.y + b.h, 0xFF35373C.toInt(), btnFace, Shader.TileMode.CLAMP)
                r.set(b.x, b.y, b.x + b.w, b.y + b.h); c.drawRoundRect(r, 18f, 18f, fill); fill.shader = null
            }
            // 0.60.0: a top light edge, and the button's small LED (dark when off, lit when the firmware lights it)
            fill.shader = null; fill.color = 0x24FFFFFF
            round(c, b.x + 14f, b.y + sink + 3f, b.w - 28f, 3f, 1.5f, 0x24FFFFFF)
            if (led > 0.05f) {
                line.color = mix(btnFace, tint, led)
                line.strokeWidth = 4f
                r.set(b.x + 2f, b.y + sink + 2.5f, b.x + b.w - 2.5f, b.y + sink + b.h - 2.5f)
                c.drawRoundRect(r, 16f, 16f, line)
                fill.color = (tint and 0x00FFFFFF) or 0x55000000
                c.drawCircle(b.x + b.w / 2f, b.y + sink + 16f, 12f, fill)
            }
            fill.color = if (led > 0.05f) tint else 0xFF3A2C1C.toInt()
            c.drawCircle(b.x + b.w / 2f, b.y + sink + 16f, 6f, fill)
            val icon = b.h >= 110f
            val ink2 = if (led > 0.5f) tint else ink
            if (icon) drawIcon(c, b.name, b.x + b.w / 2f, b.y + sink + b.h * 0.40f, 21f, ink2)
            label(c, b.name, b.x + b.w / 2f, b.y + sink + (if (icon) b.h * 0.84f else b.h / 2f + 12f), if (b.h < 110f) 30f else 28f, ink2)
        }

    }

    /** the little icons on the panel's buttons (our own drawings; [s] is half their size) */
    private fun drawIcon(c: Canvas, name: String, cx: Float, cy: Float, s: Float, color: Int) {
        line.color = color; line.strokeWidth = 3.4f; line.style = Paint.Style.STROKE
        line.strokeJoin = Paint.Join.ROUND
        fill.shader = null; fill.color = color
        val pa = Path()
        when (name) {
            "FX" -> { pa.moveTo(cx, cy - s); pa.lineTo(cx + s * .87f, cy - s * .5f); pa.lineTo(cx + s * .87f, cy + s * .5f); pa.lineTo(cx, cy + s)
                      pa.lineTo(cx - s * .87f, cy + s * .5f); pa.lineTo(cx - s * .87f, cy - s * .5f); pa.close()
                      pa.moveTo(cx, cy); pa.lineTo(cx + s * .87f, cy - s * .5f); pa.moveTo(cx, cy); pa.lineTo(cx, cy + s); pa.moveTo(cx, cy); pa.lineTo(cx - s * .87f, cy - s * .5f) }
            "SCL" -> { pa.moveTo(cx, cy - s); pa.lineTo(cx + s, cy - s * .45f); pa.lineTo(cx, cy + s * .1f); pa.lineTo(cx - s, cy - s * .45f); pa.close()
                       pa.moveTo(cx - s, cy + s * .2f); pa.lineTo(cx, cy + s * .75f); pa.lineTo(cx + s, cy + s * .2f) }
            "ENV" -> { pa.moveTo(cx - s, cy + s * .8f); pa.lineTo(cx - s * .35f, cy - s * .8f); pa.lineTo(cx + s * .15f, cy + s * .1f); pa.lineTo(cx + s * .45f, cy - s * .2f); pa.lineTo(cx + s, cy + s * .8f) }
            "LFO" -> { pa.moveTo(cx - s, cy); pa.cubicTo(cx - s * .6f, cy - s * 1.5f, cx - s * .2f, cy - s * 1.5f, cx, cy); pa.cubicTo(cx + s * .2f, cy + s * 1.5f, cx + s * .6f, cy + s * 1.5f, cx + s, cy) }
            "EDIT" -> { pa.moveTo(cx - s * .8f, cy + s * .9f); pa.lineTo(cx - s * .65f, cy + s * .35f); pa.lineTo(cx + s * .55f, cy - s * .85f); pa.lineTo(cx + s * .95f, cy - s * .45f); pa.lineTo(cx - s * .25f, cy + s * .75f); pa.close() }
            "GLO" -> { c.drawCircle(cx, cy, s * .35f, line)
                       for (k in 0 until 8) { val a = Math.toRadians(k * 45.0); val ca = Math.cos(a).toFloat(); val sa = Math.sin(a).toFloat()
                           pa.moveTo(cx + ca * s * .65f, cy + sa * s * .65f); pa.lineTo(cx + ca * s, cy + sa * s) } }
            "HOME" -> { pa.moveTo(cx - s, cy); pa.lineTo(cx, cy - s * .85f); pa.lineTo(cx + s, cy); pa.moveTo(cx - s * .7f, cy - s * .1f); pa.lineTo(cx - s * .7f, cy + s * .85f); pa.lineTo(cx + s * .7f, cy + s * .85f); pa.lineTo(cx + s * .7f, cy - s * .1f) }
            "SAVE" -> { pa.moveTo(cx - s * .85f, cy - s * .85f); pa.lineTo(cx + s * .55f, cy - s * .85f); pa.lineTo(cx + s * .85f, cy - s * .55f); pa.lineTo(cx + s * .85f, cy + s * .85f); pa.lineTo(cx - s * .85f, cy + s * .85f); pa.close()
                        pa.moveTo(cx - s * .5f, cy - s * .85f); pa.lineTo(cx - s * .5f, cy - s * .3f); pa.lineTo(cx + s * .35f, cy - s * .3f); pa.lineTo(cx + s * .35f, cy - s * .85f)
                        pa.moveTo(cx - s * .5f, cy + s * .85f); pa.lineTo(cx - s * .5f, cy + s * .2f); pa.lineTo(cx + s * .5f, cy + s * .2f); pa.lineTo(cx + s * .5f, cy + s * .85f) }
            "ARP" -> for (k in 0 until 4) { pa.moveTo(cx - s * .85f + k * s * .57f, cy + s * .85f); pa.lineTo(cx - s * .85f + k * s * .57f, cy + s * .55f - k * s * .45f) }
            "SEQ" -> for (rr in -1..1) for (cc in -1..1) c.drawCircle(cx + cc * s * .7f, cy + rr * s * .7f, s * .17f, fill)
            "PLAY" -> { fill.style = Paint.Style.FILL; pa.moveTo(cx - s * .6f, cy - s * .85f); pa.lineTo(cx + s * .85f, cy); pa.lineTo(cx - s * .6f, cy + s * .85f); pa.close(); c.drawPath(pa, fill); pa.reset() }
            "REC" -> c.drawCircle(cx, cy, s * .7f, fill)
        }
        c.drawPath(pa, line)
        line.strokeJoin = Paint.Join.MITER
    }

    private fun drawKeys(c: Canvas, l: L.Layout) {
        round(c, l.kbX, l.kbY, l.kbW, l.kbH, 36f, 0xFF1A1B1D.toInt())
        for (pass in 0..1) for (k in l.keys) {
            if ((pass == 0) == k.black) continue
            val held = held(k.id)
            val led = if (powered) leds[k.id].coerceIn(0f, 1f) else 0f
            val gap = if (k.black) 0f else 4f
            if (!k.black) {
                fill.color = 0xFFFFFFFF.toInt()                 // (the paint's alpha scales a shader: an earlier faint colour left it nearly invisible)
                fill.shader = LinearGradient(0f, k.y, 0f, k.y + k.h,
                    if (held) mix(whiteKey, amber, 0.35f) else whiteKey,
                    if (held) mix(whiteKeyLow, amber, 0.45f) else whiteKeyLow, Shader.TileMode.CLAMP)
                r.set(k.x + gap, k.y, k.x + k.w - gap, k.y + k.h)
                c.drawRoundRect(r, 14f, 14f, fill)
                fill.shader = null
                round(c, k.x + gap + 10f, k.y + 3f, k.w - 2 * gap - 20f, 6f, 3f, 0xB3FFFFFF.toInt())          // 0.60.0: the lit top edge
                round(c, k.x + k.w - gap - 5f, k.y + 16f, 3f, k.h - 56f, 1.5f, 0x12000000)                  // a faint flank
            } else {
                round(c, k.x - 3f, k.y, k.w + 6f, k.h + 6f, 14f, 0xFF0E0E0F.toInt())
                round(c, k.x, k.y, k.w, k.h, 12f, if (held) mix(blackKey, amber, 0.4f) else blackKey)
                round(c, k.x + 8f, k.y + 5f, k.w - 16f, 6f, 3f, 0x2EFFFFFF)
                round(c, k.x + 8f, k.y + k.h - 40f, k.w - 16f, 26f, 8f, 0x59000000)
            }
            // the key's light: a bar at its foot
            if (led > 0.05f || held) {
                fill.color = mix(if (k.black) blackKey else whiteKeyLow, amber, if (held) 1f else led)
                val bw = minOf(k.w * 0.5f, 60f)
                round(c, k.x + k.w / 2f - bw / 2f, k.y + k.h - 24f, bw, 9f, 4.5f, fill.color)
            }
            keyName(c, k)
        }
    }

    /** the key's note, as [noteNames] asks: the Cs with their octave, or every note (black keys smaller) */
    private fun keyName(c: Canvas, k: L.Key) {
        if (noteNames == NOTES_NONE) return
        val n = noteOf(k.id, octave)
        val isC = Math.floorMod(n, 12) == 0
        if (noteNames == NOTES_C && !isC) return
        val nm = if (isC) noteName(n) else NOTE[Math.floorMod(n, 12)]
        if (k.black) label(c, nm, k.x + k.w / 2f, k.y + k.h - 34f, 20f, 0xFF77746E.toInt())
        else {                                       // 0.60.0: moulded in the key and painted black (a light lip under the paint)
            val y = k.y + k.h - 46f
            val sz = if (isC) 28f else 24f
            label(c, nm, k.x + k.w / 2f, y + 2f, sz, 0x8CFFFFFF.toInt())
            label(c, nm, k.x + k.w / 2f, y, sz, if (isC) 0xFF241A12.toInt() else 0xFF3B3128.toInt())
        }
    }

    /**
     * 0.63.0: three kinds. MASTER ([isPot]): smooth dark face, ivory pointer, amber arc. KNOB1-4 ([Enc.accent]): a ribbed rim,
     * an amber pointer. The infinite encoders (SELECT, PRST, ALGO): the same dark face, smooth, an ivory dot, no light.
     * The ticks are dim; while the knob is being turned ([glow]) they light a little, the one under the pointer more.
     */
    private fun drawKnob(c: Canvas, e: L.Enc, degrees: Float, isPot: Boolean, gi: Int) {
        val g = glow[gi]
        val base = if (e.accent) 0xFF8A5A22.toInt() else 0xFF6B6D72.toInt()
        val lit = if (e.accent) amber else 0xFFB9B5AC.toInt()
        val under = Math.round((((degrees + 135f) % 360f + 360f) % 360f) / 27f)    // the tick nearest to the pointer
        line.strokeWidth = 4f
        for (t in 0..10) {
            val a = Math.toRadians((-135.0 + t * 27.0) - 90.0)
            val k = if (t == under && under <= 10) g else g * 0.35f
            line.color = mix(base, lit, k)
            val r0 = e.r + 16f
            val r1 = e.r + 28f
            c.drawLine(e.cx + (r0 * Math.cos(a)).toFloat(), e.cy + (r0 * Math.sin(a)).toFloat(),
                e.cx + (r1 * Math.cos(a)).toFloat(), e.cy + (r1 * Math.sin(a)).toFloat(), line)
        }
        if (isPot) {                                  // MASTER: an amber arc up to its position
            line.strokeWidth = 7f
            line.color = 0xFF2A2B2E.toInt()
            r.set(e.cx - e.r - 22f, e.cy - e.r - 22f, e.cx + e.r + 22f, e.cy + e.r + 22f)
            c.drawArc(r, 135f, 270f, false, line)
            line.color = amber
            c.drawArc(r, 135f, 270f * potValue / 1023f, false, line)
        }
        fill.shader = null
        fill.color = 0xFF151618.toInt()
        c.drawCircle(e.cx + 2f, e.cy + 6f, e.r + 6f, fill)
        fill.color = knobRim
        c.drawCircle(e.cx, e.cy, e.r + 6f, fill)
        if (e.accent) {                               // the ribbed rim
            line.color = 0xFF4A4C52.toInt(); line.strokeWidth = 7f; line.strokeCap = Paint.Cap.BUTT
            line.pathEffect = android.graphics.DashPathEffect(floatArrayOf(3f, 5f), 0f)
            c.drawCircle(e.cx, e.cy, e.r + 2.5f, line)
            line.pathEffect = null; line.strokeCap = Paint.Cap.ROUND
        }
        fill.color = 0xFFFFFFFF.toInt()
        fill.shader = RadialGradient(e.cx - e.r * 0.3f, e.cy - e.r * 0.35f, e.r * 1.3f, 0xFF2D2F34.toInt(), knobFace, Shader.TileMode.CLAMP)
        c.drawCircle(e.cx, e.cy, e.r - 4f, fill)
        fill.shader = null
        line.color = 0x1FFFFFFF; line.strokeWidth = 2.5f
        c.drawCircle(e.cx, e.cy, e.r - 10f, line)     // the bevel
        c.save()
        c.rotate(degrees, e.cx, e.cy)
        if (isPot || e.accent) {
            line.strokeWidth = 8f
            line.color = if (e.accent) amber else 0xFFEDE9E0.toInt()
            c.drawLine(e.cx, e.cy - e.r * 0.25f, e.cx, e.cy - e.r * 0.85f, line)
        } else {                                      // infinite encoders: a dot
            fill.color = 0xFFEDE9E0.toInt()
            c.drawCircle(e.cx, e.cy - e.r * 0.62f, 8f, fill)
        }
        c.restore()
        label(c, e.name, e.cx, e.cy + e.r + 70f, 32f, ink)
    }

    // ------------------------------------------------------------------ touch

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!powered) return true
        val l = layout
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                press(e.getPointerId(i), l.toRefX(e.getX(i)), l.toRefY(e.getY(i)))
                if (potId < 0 && touches.get(e.getPointerId(i))?.kind == L.HIT_POT) {
                    // MASTER: held still 1.5 s, the knobs' speed knob (the level does not move until the finger travels)
                    potId = e.getPointerId(i); potX0 = e.getX(i); potY0 = e.getY(i); potMoved = false; potHeld = false
                    if (potHoldLabels.isNotEmpty()) postDelayed(potHold, 1500)
                }
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) {
                val id = e.getPointerId(i)
                if (id == potId) {
                    if (potHeld) {
                        if (holdKnob.move(e.getY(i))) { performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); onPotHoldPick?.invoke(holdKnob.index); invalidate() }
                        continue
                    }
                    if (!potMoved) {
                        val slop = 12f * resources.displayMetrics.density
                        if (Math.hypot((e.getX(i) - potX0).toDouble(), (e.getY(i) - potY0).toDouble()) < slop) {
                            // (still: the level waits, so a hold does not nudge it)
                            touches.get(id)?.let { it.lastX = l.toRefX(e.getX(i)); it.lastY = l.toRefY(e.getY(i)) }
                            continue
                        }
                        potMoved = true; removeCallbacks(potHold)
                    }
                }
                move(id, l.toRefX(e.getX(i)), l.toRefY(e.getY(i)))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                if (id == potId) endPotHold()
                release(id)
            }
            MotionEvent.ACTION_CANCEL -> { endPotHold(); for (n in touches.size() - 1 downTo 0) release(touches.keyAt(n)) }
        }
        return true
    }

    /** the finger leaves MASTER: the speed knob, if shown, goes (its value was taken at each step) */
    private fun endPotHold() {
        removeCallbacks(potHold)
        if (potHeld) { potHeld = false; holdKnob.hide(); invalidate() }
        potId = -1
    }

    /** Let go of everything held (power off, app in the background). */
    fun releaseAll() {
        endPotHold()
        for (n in touches.size() - 1 downTo 0) release(touches.keyAt(n))
    }

    private fun press(id: Int, x: Float, y: Float) {
        val l = layout
        val h = l.hit(x, y) ?: return
        if (part == PART_TOP && h.kind == L.HIT_KEY || part == PART_KEYS && h.kind != L.HIT_KEY) return
        touches.put(id, Touch(h.kind, h.index, x, y))
        when (h.kind) {
            L.HIT_BTN -> {
                val b = l.buttons[h.index]
                down[b.id] = true
                Native.key(b.id, true)
                if (b.id == 0) onOct?.invoke(-1) else if (b.id == 1) onOct?.invoke(1)
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            L.HIT_KEY -> {
                val k = l.keys[h.index]
                down[k.id] = true
                Native.keyVel(k.id, L.keyVelocity(k, y))
            }
        }
        invalidate()
    }

    private fun move(id: Int, x: Float, y: Float) {
        val l = layout
        val t = touches.get(id) ?: return
        val drag = (x - t.lastX) - (y - t.lastY)      // right or up turns clockwise
        t.lastX = x
        t.lastY = y
        when (t.kind) {
            L.HIT_ENC -> {
                t.acc += drag / 22f                    // 22 reference units a click
                val clicks = t.acc.toInt()
                if (clicks != 0) {
                    t.acc -= clicks
                    encTurn[t.index] = (encTurn[t.index] + clicks * 15f) % 360f
                    glow[t.index] = 1f
                    Native.enc(l.encs[t.index].id, clicks)
                    onEnc?.invoke(l.encs[t.index].id, clicks)
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    invalidate()
                }
            }
            L.HIT_POT -> {
                val v = (potValue + drag * 2.5f).toInt().coerceIn(0, 1023)
                if (v != potValue) {
                    potValue = v
                    glow[7] = 1f
                    Native.pot(v)
                    onPot?.invoke(v)
                    invalidate()
                }
            }
            L.HIT_KEY -> {                              // the finger slid onto another key: let go, play that one
                val h = l.hit(x, y)
                if (h != null && h.kind == L.HIT_KEY && h.index != t.index) {
                    val old = l.keys[t.index]
                    val nk = l.keys[h.index]
                    down[old.id] = false
                    Native.key(old.id, false)
                    down[nk.id] = true
                    Native.keyVel(nk.id, L.keyVelocity(nk, y))
                    t.index = h.index
                    invalidate()
                }
            }
        }
    }

    private fun release(id: Int) {
        val l = layout
        val t = touches.get(id) ?: return
        touches.remove(id)
        when (t.kind) {
            L.HIT_BTN -> { val b = l.buttons[t.index]; down[b.id] = false; Native.key(b.id, false) }
            L.HIT_KEY -> { val k = l.keys[t.index]; down[k.id] = false; Native.key(k.id, false) }
        }
        invalidate()
    }
}
