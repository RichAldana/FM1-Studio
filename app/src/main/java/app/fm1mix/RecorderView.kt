package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View

/**
 * The recorder, bare: a chrono, the wave of what is recorded drawing itself as it comes (the peaks of the recorded
 * mix, 30 a second, red where it would clip), and one big button. After a take: "Découper" opens it in the slicer.
 * Under the chrono, up to four pastilles (SOURCES, DÉPART, FICHIERS, RADIO): what is recorded, what starts an armed take, the files' format, the web radio;
 * a tap opens the activity's sheet for it ([onPastille]).
 */
class RecorderView(ctx: Context) : View(ctx) {
    /** the record button (the activity's toggleRecord: the same as the ● of the bar) */
    var onRec: (() -> Unit)? = null
    /** open the last take in the slicer */
    var onSlice: (() -> Unit)? = null
    /** open the slicer with its list of recordings (always on the page since 0.41: the top bar no longer has it) */
    var onSlicer: (() -> Unit)? = null
    /** open the audio files' manager (0.56: under the slicer) */
    var onFiles: (() -> Unit)? = null
    /** under the wave: what is recorded and how (Le mix · 24 bits · 44,1 kHz) */
    var info = ""
        set(v) { field = v; invalidate() }
    var recording = false
        private set
    /** armed: waiting for the bar (something moves) or the first note */
    var armed = false
    /** what an armed recording waits for, in words (set by the activity from the chosen trigger) */
    var waitText = ""
    /** the microphone's level (0..1) while it is read for the recording, else -1: a thin meter at the wave's right */
    var micLevel = -1f
    /** over the meter: MIC (the phone's) or EXT (a plugged one) */
    var micTag = "MIC"
        set(v) { field = v; invalidate() }
    /** the bars to record (0: until stopped), and the chip tapped */
    var bars = 0
        set(v) { field = v; invalidate() }
    var onBars: ((Int) -> Unit)? = null
    private val chips = ArrayList<Pair<RectF, Int>>()
    private val choices = intArrayOf(0, 1, 2, 4, 8, 16)
    /** a finished take is there to slice */
    var hasTake = false
        set(v) { field = v; invalidate() }

    /** a pastille under the chrono: [id] is what [onPastille] gets back; [on] draws its border in amber; [dot] a lit dot (0: none) */
    class Pastille(val id: Int, val title: String, val sub: String, val on: Boolean = false, val dot: Int = 0)
    var pastilles: List<Pastille> = emptyList()
        set(v) { field = v; invalidate() }
    var onPastille: ((Int) -> Unit)? = null
    private val pRects = ArrayList<Pair<RectF, Int>>()

    private var startMs = 0L
    private var stoppedSec = 0.0
    private var peaks = FloatArray(4096)
    private var n = 0
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val r = RectF()
    private var slice = RectF()
    private var slicer = RectF()
    private var files = RectF()
    private var btn = RectF()

    fun setRecording(on: Boolean) {
        if (on == recording) return
        recording = on
        if (on) { n = 0; startMs = System.currentTimeMillis(); hasTake = false }
        else stoppedSec = (System.currentTimeMillis() - startMs) / 1000.0
        invalidate()
    }

    /** one peak of the recorded mix (1 = full scale), from the screen's refresh */
    fun addPeak(v: Float) {
        if (!recording) return
        if (n == peaks.size) peaks = peaks.copyOf(n * 2)
        peaks[n++] = v
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        c.drawColor(0xFF2B2D31.toInt())
        val red = 0xFFE5534B.toInt()
        val amber = 0xFFF29B38.toInt()
        // the chrono
        val sec = if (recording) (System.currentTimeMillis() - startMs) / 1000.0 else stoppedSec
        val mm = (sec / 60).toInt()
        val ss = sec - mm * 60
        p.typeface = mono; p.textAlign = Paint.Align.CENTER
        p.textSize = minOf(h * 0.13f, 46f * d)
        p.color = if (recording) 0xFFFFFFFF.toInt() else 0xFFB8B5AE.toInt()
        c.drawText("%02d:%04.1f".format(mm, ss), w / 2f, h * 0.085f + p.textSize * 0.35f, p)
        // the pastilles: what is recorded, the files' format, the web radio
        pRects.clear()
        if (pastilles.isNotEmpty()) {
            val gap = 6f * d
            val pw = (w - 32f * d - gap * (pastilles.size - 1)) / pastilles.size
            val ph = 36f * d
            val pcy = h * 0.205f
            for ((k, ps) in pastilles.withIndex()) {
                val x0 = 16f * d + k * (pw + gap)
                r.set(x0, pcy - ph / 2f, x0 + pw, pcy + ph / 2f)
                p.style = Paint.Style.FILL; p.color = 0xFF222327.toInt(); c.drawRoundRect(r, 16f * d, 16f * d, p)
                p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = if (ps.on) amber else 0xFF4B4D53.toInt()
                c.drawRoundRect(r, 16f * d, 16f * d, p)
                p.style = Paint.Style.FILL; p.textAlign = Paint.Align.LEFT
                val tx = r.left + 10f * d
                var titleX = tx
                if (ps.dot != 0) { p.color = ps.dot; c.drawCircle(tx + 3.5f * d, r.top + 12f * d, 3.5f * d, p); titleX += 11f * d }
                p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 11f * d; p.color = 0xFFF3E9DA.toInt()
                c.drawText(ps.title, titleX, r.top + 15f * d, p)
                p.typeface = Typeface.DEFAULT; p.textSize = 10f * d; p.color = 0xFF9A978F.toInt()
                var sub = ps.sub
                val room = pw - 20f * d
                while (sub.length > 1 && p.measureText(sub) > room) sub = sub.dropLast(2) + "…"
                c.drawText(sub, tx, r.top + 28.5f * d, p)
                pRects.add(Pair(RectF(r), ps.id))
            }
        }
        // the wave
        val top = h * 0.285f
        val bot = h * 0.66f
        val mid = (top + bot) / 2f
        r.set(16f * d, top, w - 16f * d, bot)
        p.color = 0xFF222327.toInt()
        c.drawRoundRect(r, 12f * d, 12f * d, p)
        p.color = 0xFF3A3C41.toInt()
        c.drawLine(r.left + 8f * d, mid, r.right - 8f * d, mid, p)
        if (micLevel >= 0f) {
            // the microphone: a meter on the right (dB from -60), green, red near full scale
            val mx = r.right - 12f * d
            val top0 = r.top + 16f * d
            val bot0 = r.bottom - 8f * d
            p.color = 0xFF16171A.toInt(); c.drawRoundRect(mx - 3f * d, top0, mx + 3f * d, bot0, 3f * d, 3f * d, p)
            val db = if (micLevel > 0f) 20f * kotlin.math.log10(micLevel) else -60f
            val f = ((db + 60f) / 60f).coerceIn(0f, 1f)
            p.color = if (micLevel > 0.9f) 0xFFE5534B.toInt() else 0xFF5FCF80.toInt()
            c.drawRoundRect(mx - 3f * d, bot0 - (bot0 - top0) * f, mx + 3f * d, bot0, 3f * d, 3f * d, p)
            p.textSize = 8f * d; p.typeface = Typeface.DEFAULT_BOLD; p.color = 0xFF8E8C87.toInt(); p.textAlign = Paint.Align.CENTER
            c.drawText(micTag, mx, r.top + 11f * d, p)
            r.set(16f * d, top, w - 16f * d, bot)
        }
        if (n > 0) {
            val x0 = r.left + 8f * d
            val ww = r.width() - 16f * d
            val cols = minOf(n, ww.toInt() / 3).coerceAtLeast(1)
            val cw = ww / cols
            val half = (bot - top) / 2f - 6f * d
            for (k in 0 until cols) {
                val a = (k.toLong() * n / cols).toInt()
                val b = maxOf(a + 1, ((k + 1).toLong() * n / cols).toInt())
                var v = 0f
                for (i in a until b) v = maxOf(v, peaks[i])
                p.color = when { v >= 1f -> red; recording -> 0xFFF07A5C.toInt(); else -> amber }
                val hh = maxOf(1f * d, minOf(1f, v) * half)
                c.drawRect(x0 + k * cw, mid - hh, x0 + k * cw + maxOf(1f, cw - 1f), mid + hh, p)
            }
        } else {
            p.textSize = 13f * d; p.typeface = Typeface.DEFAULT; p.color = 0xFF6E6F74.toInt()
            c.drawText(if (recording) "…" else if (armed) waitText.ifEmpty { tr("Armé : j'attends la mesure ou la première note", "Armed: waiting for the bar or the first note") }
                else tr("Touche ● pour armer l'enregistrement", "Tap ● to arm the recording"), w / 2f, mid + 4f * d, p)
        }
        // the length: a number of bars, or until stopped
        chips.clear()
        p.typeface = Typeface.DEFAULT; p.textSize = 12f * d; p.textAlign = Paint.Align.LEFT; p.style = Paint.Style.FILL
        p.color = 0xFF8E8C87.toInt()
        val cy0 = h * 0.715f
        val label = tr("Mesures", "Bars")
        c.drawText(label, 18f * d, cy0 + 4f * d, p)
        var cx = 18f * d + p.measureText(label) + 12f * d
        val chipH = 26f * d
        for (b in choices) {
            val t = if (b == 0) "∞" else b.toString()
            val cw = maxOf(34f * d, p.measureText(t) + 20f * d)
            r.set(cx, cy0 - chipH / 2f, cx + cw, cy0 + chipH / 2f)
            val on = b == bars
            p.style = if (on) Paint.Style.FILL else Paint.Style.STROKE; p.strokeWidth = 1.5f * d
            p.color = if (on) amber else 0xFF5A5C62.toInt()
            c.drawRoundRect(r, chipH / 2f, chipH / 2f, p)
            p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER
            p.color = if (on) 0xFF1E1F22.toInt() else 0xFFD9D6CE.toInt()
            c.drawText(t, r.centerX(), r.centerY() + 4.3f * d, p)
            p.textAlign = Paint.Align.LEFT
            chips.add(Pair(RectF(r), b))
            cx += cw + 6f * d
        }
        // the button
        val br = minOf(h * 0.12f, 34f * d)
        val cy = h * 0.83f
        btn.set(w / 2f - br, cy - br, w / 2f + br, cy + br)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f * d; p.color = 0xFFD9D6CE.toInt()
        c.drawCircle(w / 2f, cy, br, p)
        p.style = Paint.Style.FILL; p.color = red
        if (recording) {
            val q = br * 0.42f
            r.set(w / 2f - q, cy - q, w / 2f + q, cy + q)
            c.drawRoundRect(r, 4f * d, 4f * d, p)
        } else c.drawCircle(w / 2f, cy, br * 0.72f, p)
        // what is recorded, and the way to the slicer: 0.62.3, the buttons as pastilles (the same places, the same taps)
        p.typeface = Typeface.DEFAULT; p.textSize = 12f * d; p.color = 0xFF8E8C87.toInt(); p.textAlign = Paint.Align.LEFT
        p.textAlign = Paint.Align.CENTER; p.textSize = 11f * d
        c.drawText(info, w / 2f, h - 6f * d, p)
        p.textAlign = Paint.Align.LEFT
        val ph = 32f * d
        if (hasTake && !recording) {                       // the take's slicer: the main one, amber
            p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 14f * d
            val t = tr("Découper ›", "Slice ›")
            val pw = p.measureText(t) + 28f * d
            slice.set(w - 16f * d - pw, cy - ph / 2f, w - 16f * d, cy + ph / 2f)
            p.style = Paint.Style.FILL; p.color = amber; c.drawRoundRect(slice, ph / 2f, ph / 2f, p)
            p.color = 0xFF1E1F22.toInt(); p.textAlign = Paint.Align.CENTER
            c.drawText(t, slice.centerX(), slice.centerY() + 5f * d, p)
        } else slice.setEmpty()
        val lw = 116f * d
        if (!recording) {                                  // the slicer, always one tap away (its list of recordings)
            slicer.set(16f * d, cy - ph - 3f * d, 16f * d + lw, cy - 3f * d)
            pastilleBox(c, slicer, ph)
            drawScissors(c, slicer.left + 20f * d, slicer.centerY(), 7f * d)
            p.style = Paint.Style.FILL; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 13f * d; p.textAlign = Paint.Align.LEFT; p.color = 0xFFF3E9DA.toInt()
            c.drawText(tr("Découpeur", "Slicer"), slicer.left + 36f * d, slicer.centerY() + 4.5f * d, p)
            // the audio files' manager, under the slicer
            val fy = minOf(cy + 3f * d + ph / 2f, h - 24f * d)
            files.set(16f * d, fy - ph / 2f, 16f * d + lw, fy + ph / 2f)
            pastilleBox(c, files, ph)
            drawFolder(c, files.left + 11f * d, files.centerY(), d)
            p.style = Paint.Style.FILL; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 13f * d; p.textAlign = Paint.Align.LEFT; p.color = 0xFFF3E9DA.toInt()
            c.drawText(tr("Fichiers", "Files"), files.left + 36f * d, files.centerY() + 4.5f * d, p)
        } else { slicer.setEmpty(); files.setEmpty() }
        if (recording) postInvalidateDelayed(100)
    }

    /** a pastille's body: dark, with its fine outline (as the pastilles above the wave) */
    private fun pastilleBox(c0: Canvas, rc: RectF, h: Float) {
        p.style = Paint.Style.FILL; p.color = 0xFF222327.toInt(); c0.drawRoundRect(rc, h / 2f, h / 2f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * d; p.color = 0xFF4B4D53.toInt(); c0.drawRoundRect(rc, h / 2f, h / 2f, p)
        p.style = Paint.Style.FILL
    }

    private fun drawScissors(c: Canvas, cx: Float, cy: Float, s: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.7f * d; p.color = 0xFFF29B38.toInt(); p.strokeCap = Paint.Cap.ROUND
        c.drawCircle(cx - s * 0.55f, cy + s * 0.75f, s * 0.38f, p); c.drawCircle(cx + s * 0.55f, cy + s * 0.75f, s * 0.38f, p)
        c.drawLine(cx - s * 0.4f, cy + s * 0.4f, cx + s * 0.75f, cy - s * 0.95f, p)
        c.drawLine(cx + s * 0.4f, cy + s * 0.4f, cx - s * 0.75f, cy - s * 0.95f, p)
        p.style = Paint.Style.FILL
    }

    private fun drawFolder(c: Canvas, x: Float, y: Float, d: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = 0xFFF29B38.toInt(); p.strokeJoin = Paint.Join.ROUND
        val fp = android.graphics.Path()
        fp.moveTo(x, y - 6f * d); fp.lineTo(x + 6f * d, y - 6f * d); fp.lineTo(x + 8.5f * d, y - 3.5f * d)
        fp.lineTo(x + 18f * d, y - 3.5f * d); fp.lineTo(x + 18f * d, y + 7f * d); fp.lineTo(x, y + 7f * d); fp.close()
        c.drawPath(fp, p)
        p.style = Paint.Style.FILL
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val pad = 12f * d
            if (e.x >= btn.left - pad && e.x <= btn.right + pad && e.y >= btn.top - pad && e.y <= btn.bottom + pad) {
                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                onRec?.invoke()
            } else if (pRects.firstOrNull { it.first.contains(e.x, e.y) } != null) {
                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                onPastille?.invoke(pRects.first { it.first.contains(e.x, e.y) }.second)
            } else if (slice.contains(e.x, e.y)) onSlice?.invoke()
            else if (slicer.contains(e.x, e.y)) onSlicer?.invoke()
            else if (files.contains(e.x, e.y)) onFiles?.invoke()
            else chips.firstOrNull { it.first.contains(e.x, e.y) }?.let {
                if (!recording && !armed) { performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onBars?.invoke(it.second) }
            }
        }
        return true
    }
}
