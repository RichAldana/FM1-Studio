package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject

/**
 * The effects the engine has (native/src/fx.rs: the brief's XY engine). The engine's list (Native.fxList) gives the
 * order and what this build has; the profiles (assets/fx_profiles.json) give the screen its names and the axes'.
 */
class FxCatalog(json: String, list: String) {
    /** a stepped axis' cells, low to high: their labels (steps, or the notes of a scale) */
    class Grid(val labels: List<String>)
    class Fx(val index: Int, val id: String, val label: String, val type: String, val xLabel: String, val yLabel: String,
             val xGrid: Grid?, val yGrid: Grid?)

    val all: List<Fx>
    val types: List<String>
    /** the profiles' French names (label, category) -> their English ones */
    private val en = HashMap<String, String>()

    /** the first stepped mapping of an axis (an object or a list of them), as cells */
    private fun grid(axis: Any?): Grid? {
        val maps = when (axis) { is JSONArray -> (0 until axis.length()).map { axis.getJSONObject(it) }; is JSONObject -> listOf(axis); else -> emptyList() }
        val m = maps.firstOrNull { it.optString("curve") == "steps" || it.optString("curve") == "scale" } ?: return null
        if (m.optString("curve") == "steps") {
            val named = m.optJSONArray(if (Lang.fr) "stepLabels" else "stepLabelsEn") ?: m.optJSONArray("stepLabels")
            val steps = named ?: m.optJSONArray("steps") ?: return null
            return Grid((0 until steps.length()).map { steps.getString(it) })
        }
        val sc = m.optJSONArray("scale")
        val keep = if (sc == null) null else (0 until sc.length()).map { sc.getInt(it) }.toSet()
        val lo = Math.round(m.optDouble("min", 0.0)).toInt()
        val hi = Math.round(m.optDouble("max", 12.0)).toInt()
        val notes = (lo..hi).filter { keep == null || keep.isEmpty() || Math.floorMod(it, 12) in keep }
        val isNote = m.optString("param") == "note"
        return Grid(notes.map { if (isNote) PanelView.noteName(it) else if (it > 0) "+$it" else "$it" })
    }

    init {
        val prof = HashMap<String, JSONObject>()
        runCatching {
            val a = JSONArray(json)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                prof[o.getString("id")] = o
                for ((k, ke) in listOf("label" to "labelEn", "category" to "categoryEn"))
                    if (o.has(ke)) en[o.getString(k)] = o.getString(ke)
            }
        }
        all = list.lines().filter { it.isNotBlank() }.mapIndexed { i, line ->
            val p = line.split('\t')
            val o = prof[p[0]]
            fun label(k: String) = o?.optString(if (Lang.fr) k else k + "En", o.optString(k)) ?: ""
            Fx(i, p[0], p.getOrElse(1) { p[0] }, p.getOrElse(2) { "" }, label("xLabel"), label("yLabel"),
                runCatching { grid(o?.opt("x")) }.getOrNull(), runCatching { grid(o?.opt("y")) }.getOrNull())
        }
        types = all.map { it.type }.distinct()
    }

    fun ofType(t: String) = all.filter { it.type == t }

    /** a profile's name or category as shown: in English when the phone is not in French */
    fun shown(s: String) = if (Lang.fr) s else en[s] ?: s
}

/**
 * The pad's choices, per track (native/src/fx.rs: an engine per track): 0 TOUT (the whole mix), 1 ÉMU, 2 FM-1, 3-6
 * the four loops. Each track its effect, its type shown, its HOLD. As many at once as [maxActive] says (a
 * further one is refused), and when the phone cannot keep up the last one added is cut (MainActivity watches, unless told not to).
 */
object FxState {
    const val TRACKS = 7
    /** how many tracks may play an effect at once (Ma session › Effets : 3, 5 or 7); 7 = every track */
    var maxActive = 7
    var catalog: FxCatalog? = null
    /** the track the pad shows and plays */
    var track = 1
    val selected = IntArray(TRACKS) { -1 }
    val type = Array(TRACKS) { "" }
    val hold = BooleanArray(TRACKS)
    /** when each track's effect was chosen: the last one added is cut first */
    val addedAt = LongArray(TRACKS)
    /** the real FM-1 is played by the FM-1 itself (output on the FM-1): its track's effect cannot take it then */
    var fm1Out = false
    /** the loops' names on their buttons (LoopBank): tracks 3-6 */
    var loopLabel: (Int) -> String = { "B${it + 1}" }
    val views = mutableListOf<View>()
    var onChange: (() -> Unit)? = null
    /** a fourth effect refused: the message to show */
    var onRefused: ((String) -> Unit)? = null
    /** the finger on a track's pad (Motion.kt hears it) */
    var onPad: ((track: Int, x: Float, y: Float, down: Boolean) -> Unit)? = null
    /** a pattern's menu (a long press on it) */
    var onPatternMenu: ((track: Int, pattern: Int) -> Unit)? = null

    fun name(t: Int) = when (t) {
        0 -> tr("TOUT", "ALL"); 1 -> tr("ÉMU", "EMU"); 2 -> "FM-1"
        else -> loopLabel(t - 3).ifEmpty { "B${t - 2}" }
    }

    fun active() = (0 until TRACKS).count { selected[it] >= 0 }

    /** Track [t] plays effect [idx] (-1 none). False when refused: three already play. */
    fun pick(t: Int, idx: Int): Boolean {
        if (idx >= 0 && selected[t] < 0 && active() >= maxActive) {
            val who = (0 until TRACKS).filter { selected[it] >= 0 }.joinToString(", ") { name(it) }
            onRefused?.invoke(tr("$maxActive effets jouent déjà ($who) : coupe-en un d'abord (ou monte la limite dans Ma session › Effets).", "$maxActive effects already play ($who): turn one off first (or raise the limit in My session › Effects)."))
            return false
        }
        if (idx >= 0 && selected[t] != idx) addedAt[t] = System.currentTimeMillis()
        selected[t] = idx
        send(t)
        onChange?.invoke()
        return true
    }

    /** the track whose effect came last (-1 none) */
    fun lastAdded(): Int = (0 until TRACKS).filter { selected[it] >= 0 }.maxByOrNull { addedAt[it] } ?: -1

    fun send(t: Int) {
        Native.fxSelect(t, selected[t])
        Native.fxHold(t, hold[t])
        views.forEach { it.invalidate() }
    }

    fun sendAll() { for (t in 0 until TRACKS) send(t) }
}

/**
 * The effects page (the middle zone): the pad of one track, after the Kaoss Pad: the effect plays while a finger is on
 * it (HOLD keeps it, and so does a second finger, which toggles HOLD), and where the finger is sets it, after the live
 * convention: X = what (left dark, slow, long, low; right bright, fast, short, high), Y = how much. Its axes are
 * written on its edges; a stepped axis (tempo divisions, notes, shapes) shows its cells, named, the one under the
 * finger lit.
 *  - at the top, the tracks: TOUT (the whole mix), ÉMU, FM-1, the four loops; a dot: an effect on it (amber), a
 *    pattern playing (green);
 *  - under the pad, its motions (Motion.kt): REC, the length of the next recording, the patterns A B C D (a tap: it
 *    plays from the next bar; an empty one: REC writes there; a long press: its menu), HOLD;
 *  - then one row: on the left the scope (the pad's curve drawing itself as it plays: Y amber, X faint; green when a
 *    pattern plays it; a tap: draw a curve, CurveDrawView.kt), two pastilles TYPE and EFFET (0.55: a tap opens a light
 *    window over the pad, above the pastille: the types, or the type's effects; it stays open to try several, and
 *    shuts on a touch outside it or Back; a type chosen plays its first effect and shows its effects), and the tempo
 *    (the MIDI clock's, else TAP's: a tap taps).
 * CHAÎNE (in the strip) writes a chain of patterns (Motion.kt): the patterns touched then are its steps, written on
 * the pad's top as they come, each with its times and its way; nothing plays until LANCER. A chain playing is shown
 * there too, its step lit.
 * A pattern playing shows its finger on the pad, green.
 */
class FxPadView(ctx: Context) : View(ctx) {
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val pad = RectF()
    private val amber = 0xFFF29B38.toInt()
    private val green = 0xFF62D36E.toInt()
    private val red = 0xFFE5534B.toInt()
    private val chips = ArrayList<Pair<RectF, () -> Unit>>()
    /** the pattern buttons: their place, track and pattern (a long press opens the menu) */
    private val patRects = ArrayList<Pair<RectF, Int>>()
    private var finger = -1
    private var fx = 0.5f
    private var fy = 0.5f
    private var down = false
    private val info = FloatArray(3)
    // the rows of choices scroll sideways when they are longer than the screen: 0 types, 1 effects, 2 tracks
    private val scroll = FloatArray(3)
    private val rowRect = Array(3) { RectF() }
    private var dragRow = -1
    private var dragX = 0f
    private var dragMoved = false
    private var pressPat = -1
    private var pressLong = false
    /** the chain being written: its place on the pad (touches there are its buttons), the step chosen */
    private val band = RectF()
    private var chainSel = -1
    /** the scope's history: when (ms), x, y, and 0 off / 1 the hand / 2 a pattern */
    private val hT = LongArray(400)
    private val hX = FloatArray(400)
    private val hY = FloatArray(400)
    private val hS = IntArray(400)
    private var hN = 0
    private var hTrack = -1
    private val scope = RectF()
    private val longPress = Runnable {
        if (pressPat >= 0) {
            pressLong = true
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            FxState.onPatternMenu?.invoke(FxState.track, pressPat)
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); FxState.views.add(this) }
    override fun onDetachedFromWindow() { FxState.views.remove(this); super.onDetachedFromWindow() }

    /** a pill with [label]; [lead]: room left of the text (a track's dot) */
    private fun chip(c: Canvas, x: Float, y: Float, h: Float, label: String, on: Boolean, enabled: Boolean, size: Float = 12.5f,
                     lead: Float = 0f, act: () -> Unit): Float {
        p.textSize = size * d; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
        val w = p.measureText(label) + (if (size < 12f) 18f else 24f) * d + lead
        r.set(x, y, x + w, y + h)
        p.style = if (on) Paint.Style.FILL else Paint.Style.STROKE
        p.strokeWidth = 1.5f * d
        p.color = when { on -> amber; enabled -> 0xFF5A5C62.toInt(); else -> 0xFF3A3B40.toInt() }
        c.drawRoundRect(r, h / 2f, h / 2f, p)
        p.style = Paint.Style.FILL
        p.color = when { on -> 0xFF1E1F22.toInt(); enabled -> 0xFFD9D6CE.toInt(); else -> 0xFF5A5C62.toInt() }
        c.drawText(label, x + lead + (w - lead) / 2f, y + h / 2f + size * 0.36f * d, p)
        if (enabled) chips.add(Pair(RectF(r), act))
        return x + w + 6f * d
    }

    // the layout, top to bottom: the tracks, the pad, the motions, then one row: the scope, TYPE, EFFET, the tempo
    private fun trackTop() = 4f * d
    private fun trackH() = 32f * d
    private fun selH() = 56f * d
    private fun stripH() = 52f * d
    private fun selTop() = height - selH() - 4f * d
    private fun stripTop() = selTop() - stripH() - 6f * d
    private fun scopeW() = 80f * d

    /** the two pastilles (TYPE, EFFET) and the tempo's button: their places, set when drawn */
    private val typeRect = RectF()
    private val fxRect = RectF()
    private val tapRect = RectF()
    // 0.87: the BPM pastille. Held 0.7 s: a knob (as the loops' transposition); a double tap: back to the initial BPM
    private val bpmKnob = FloatKnob(d).apply { labels = (40..240).map { it.toString() }; title = "BPM" }
    private var bpmPress = false
    private var bpmKnobOn = false
    private var bpmLastTap = 0L
    private var initBpm = 0f
    private var bpmX = 0f
    private var bpmY = 0f
    private val bpmHold = Runnable {
        if (bpmPress) {
            bpmKnobOn = true
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            bpmKnob.show(bpmX, bpmY, (info[0].toInt() - 40).coerceIn(0, 200), false, width.toFloat(), height.toFloat())
            invalidate()
        }
    }
    private fun setBpm(v: Float) {
        Native.fxSetBpm(v)
        context.getSharedPreferences("fm1mix", Context.MODE_PRIVATE).edit().putInt("appBpm", v.toInt()).apply()
    }
    /** the light window: 0 shut, 1 the types, 2 the effects of the track's type */
    private var menu = 0
    private val menuBox = RectF()
    private val menuItems = ArrayList<Pair<RectF, () -> Unit>>()
    private var menuScroll = 0f
    private var menuMax = 0f
    private var menuY = 0f
    private var menuDrag = false
    /** Back shuts the light window (registered while it is open) */
    private val back = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() { shut() }
    }
    private var backAdded = false

    private fun open(m: Int) {
        menu = m; menuScroll = 0f
        if (!backAdded) (context as? androidx.activity.ComponentActivity)?.let { it.onBackPressedDispatcher.addCallback(back); backAdded = true }
        back.isEnabled = true
        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        invalidate()
    }

    private fun shut() { menu = 0; back.isEnabled = false; invalidate() }

    /** a pastille: its title small, its value large, ▾ at the right; amber edge when its window is open */
    private fun pastille(c: Canvas, rr: RectF, title: String, value: String, open: Boolean, dim: Boolean) {
        p.style = Paint.Style.FILL; p.color = if (dim) 0xFF2A2B2F.toInt() else 0xFF34363B.toInt()
        c.drawRoundRect(rr, 12f * d, 12f * d, p)
        if (open) { p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = amber; c.drawRoundRect(rr, 12f * d, 12f * d, p); p.style = Paint.Style.FILL }
        p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.LEFT
        p.textSize = 9f * d; p.color = 0xFF9A9892.toInt(); p.letterSpacing = 0.1f
        c.drawText(title, rr.left + 12f * d, rr.top + 17f * d, p)
        p.letterSpacing = 0f
        p.textSize = 15f * d; p.color = if (value.isEmpty()) 0xFF6E6F74.toInt() else 0xFFF3E9DA.toInt()
        val room = rr.width() - 34f * d
        var v = value.ifEmpty { "—" }
        if (p.measureText(v) > room) { while (v.length > 1 && p.measureText("$v…") > room) v = v.dropLast(1); v = "$v…" }
        c.drawText(v, rr.left + 12f * d, rr.bottom - 13f * d, p)
        p.textSize = 11f * d; p.color = 0xFF9A9892.toInt(); p.textAlign = Paint.Align.RIGHT
        c.drawText("▾", rr.right - 10f * d, rr.bottom - 14f * d, p)
    }

    /** the light window over the pad, above its pastille: the types, or the effects of the track's type */
    private fun drawMenu(c: Canvas, w: Float, t: Int) {
        val cat = FxState.catalog ?: return
        val s = FxState
        menuItems.clear()
        // the rest dimmed, the open pastille lit again
        p.style = Paint.Style.FILL; p.color = 0xB3101113.toInt()
        c.drawRect(0f, 0f, w, height.toFloat(), p)
        val anchor = if (menu == 1) typeRect else fxRect
        val cur = cat.all.getOrNull(s.selected[t])
        if (menu == 1) pastille(c, typeRect, tr("TYPE", "TYPE"), cat.shown(s.type[t]), true, false)
        else pastille(c, fxRect, tr("EFFET", "EFFECT"), cur?.let { cat.shown(it.label) } ?: "", true, false)
        val items: List<Triple<String, Boolean, () -> Unit>> = if (menu == 1) cat.types.map { ty ->
            Triple(cat.shown(ty), ty == s.type[t], {
                // a type: its first effect plays, and the window shows its effects
                if (s.type[t] != ty) { s.type[t] = ty; cat.ofType(ty).firstOrNull()?.let { s.pick(t, it.index) } }
                s.onChange?.invoke(); open(2)
            })
        } else cat.ofType(s.type[t]).map { e ->
            Triple(cat.shown(e.label), e.index == s.selected[t], { s.pick(t, if (s.selected[t] == e.index) -1 else e.index); shut() })  // (a second tap: no effect; 0.68.6: the choice shuts the window)
        }
        p.typeface = Typeface.DEFAULT; p.textSize = 15f * d
        val widest = items.maxOfOrNull { p.measureText(it.first) } ?: 0f
        val bw = (widest + 60f * d).coerceIn(170f * d, w - 24f * d)
        val itemH = 40f * d
        val headH = 30f * d
        val bottom = selTop() - 10f * d
        val topLimit = trackTop() + trackH() + 8f * d
        val full = headH + items.size * itemH + 8f * d
        val bh = minOf(full, bottom - topLimit)
        menuMax = maxOf(0f, full - bh)
        menuScroll = menuScroll.coerceIn(0f, menuMax)
        val left = (anchor.centerX() - bw / 2f).coerceIn(12f * d, w - 12f * d - bw)
        menuBox.set(left, bottom - bh, left + bw, bottom)
        p.color = 0xFF2A2B2F.toInt(); c.drawRoundRect(menuBox, 14f * d, 14f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0xFF4A4C52.toInt(); c.drawRoundRect(menuBox, 14f * d, 14f * d, p)
        p.style = Paint.Style.FILL
        // its point toward the pastille
        val tx = anchor.centerX().coerceIn(menuBox.left + 18f * d, menuBox.right - 18f * d)
        val path = android.graphics.Path().apply { moveTo(tx - 9f * d, bottom - 1f); lineTo(tx + 9f * d, bottom - 1f); lineTo(tx, bottom + 8f * d); close() }
        p.color = 0xFF2A2B2F.toInt(); c.drawPath(path, p)
        // the title
        p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 10f * d; p.color = 0xFF9A9892.toInt(); p.textAlign = Paint.Align.LEFT; p.letterSpacing = 0.1f
        c.drawText(if (menu == 1) tr("TYPE", "TYPE") else tr("EFFET · ", "EFFECT · ") + cat.shown(s.type[t]), menuBox.left + 14f * d, menuBox.top + 20f * d, p)
        p.letterSpacing = 0f
        // the items (they scroll when they are many)
        c.save(); c.clipRect(menuBox.left, menuBox.top + headH, menuBox.right, menuBox.bottom - 4f * d)
        var y = menuBox.top + headH - menuScroll
        for ((name, on, act) in items) {
            val rr = RectF(menuBox.left + 6f * d, y, menuBox.right - 6f * d, y + itemH - 2f * d)
            if (on) { p.color = 0xFF4A3620.toInt(); c.drawRoundRect(rr, 9f * d, 9f * d, p) }
            p.typeface = Typeface.DEFAULT; p.textSize = 15f * d; p.textAlign = Paint.Align.LEFT
            p.color = if (on) 0xFFF7C489.toInt() else 0xFFF3E9DA.toInt()
            c.drawText(name, rr.left + 12f * d, rr.centerY() + 5f * d, p)
            if (on) { p.color = amber; c.drawCircle(rr.right - 14f * d, rr.centerY(), 3f * d, p) }
            if (rr.bottom > menuBox.top + headH && rr.top < menuBox.bottom) menuItems.add(Pair(rr, act))
            y += itemH
        }
        c.restore()
    }

    /** a touch while the light window is open: an item, the other pastille, or outside (shut) */
    private fun menuTouch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { menuY = e.y; menuDrag = false }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - menuY
                if (kotlin.math.abs(dy) > 8f * d) menuDrag = true
                if (menuDrag) { menuScroll = (menuScroll - dy).coerceIn(0f, menuMax); menuY = e.y; invalidate() }
            }
            MotionEvent.ACTION_UP -> if (!menuDrag) {
                when {
                    menuBox.contains(e.x, e.y) -> menuItems.firstOrNull { it.first.contains(e.x, e.y) }?.let { it.second(); invalidate() }
                    menu == 1 && fxRect.contains(e.x, e.y) -> open(2)
                    menu == 2 && typeRect.contains(e.x, e.y) -> open(1)
                    else -> shut()
                }
            }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        c.drawColor(0xFF2B2D31.toInt())
        chips.clear()
        patRects.clear()
        val s = FxState
        val t = s.track
        val cat = s.catalog
        // ---- the tracks
        val th = trackH()
        rowRect[2].set(0f, trackTop(), w, trackTop() + th)
        c.save(); c.clipRect(rowRect[2])
        var x = 12f * d - scroll[2]
        for (k in 0 until FxState.TRACKS) {
            val x0 = x
            // its dot: a pattern playing (green), an effect on it (amber); room is made for it before the name
            val dot = when { Motion.isPlaying(k) -> green; s.selected[k] >= 0 -> if (k == t) 0xFF1E1F22.toInt() else amber; else -> 0 }
            x = chip(c, x, trackTop(), th, s.name(k), k == t, true, 11.5f, if (dot != 0) 8f * d else 0f) { selectTrack(k) }
            if (dot != 0) { p.color = dot; c.drawCircle(x0 + 10f * d, trackTop() + th / 2f, 2.8f * d, p) }
        }
        c.restore()
        // ---- the pad
        pad.set(12f * d, trackTop() + th + 8f * d, w - 12f * d, stripTop() - 6f * d)
        p.shader = LinearGradient(pad.left, pad.bottom, pad.right, pad.top, 0xFF1C1D21.toInt(), 0xFF30262A.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(pad, 16f * d, 16f * d, p)
        p.shader = null
        val cur = cat?.all?.getOrNull(s.selected[t])
        drawCells(c, cur?.xGrid, true)
        drawCells(c, cur?.yGrid, false)
        p.typeface = Typeface.DEFAULT; p.textSize = 11f * d; p.color = 0xFF8E8C87.toInt()
        if (cur != null) {
            p.textAlign = Paint.Align.CENTER
            c.drawText(cur.xLabel, pad.centerX(), pad.bottom - 8f * d, p)
            c.save(); c.rotate(-90f, pad.left + 14f * d, pad.centerY())
            c.drawText(cur.yLabel, pad.left + 14f * d, pad.centerY(), p)
            c.restore()
            p.textSize = 13f * d; p.typeface = Typeface.DEFAULT_BOLD; p.color = 0xFFB8B5AE.toInt(); p.textAlign = Paint.Align.LEFT
            c.drawText((cat?.shown(cur.label) ?: cur.label) + " · " + s.name(t), pad.left + 14f * d, pad.top + 22f * d, p)
        } else {
            p.textAlign = Paint.Align.CENTER; p.textSize = 13f * d
            c.drawText(tr("${s.name(t)} : choisis un effet (EFFET, en bas)", "${s.name(t)}: pick an effect (EFFECT, below)"), pad.centerX(), pad.centerY(), p)
        }
        // the pattern's finger (green), then the hand's (amber)
        val mt = Motion.tracks[t]
        if (Motion.isPlaying(t) && !down && mt.pdown) {
            val gx = pad.left + mt.px * pad.width()
            val gy = pad.bottom - mt.py * pad.height()
            p.shader = RadialGradient(gx, gy, 50f * d, 0x6662D36E, 0x0062D36E, Shader.TileMode.CLAMP)
            c.drawCircle(gx, gy, 50f * d, p)
            p.shader = null
            p.color = green; c.drawCircle(gx, gy, 8f * d, p)
        }
        val px = pad.left + fx * pad.width()
        val py = pad.bottom - fy * pad.height()
        val lit = down || (s.hold[t] && cur != null && fx >= 0f)
        if (down || s.hold[t]) {
            p.shader = RadialGradient(px, py, 64f * d, if (down) 0x99F29B38.toInt() else 0x55F29B38, 0x00F29B38, Shader.TileMode.CLAMP)
            c.drawCircle(px, py, 64f * d, p)
            p.shader = null
        }
        p.style = if (lit) Paint.Style.FILL else Paint.Style.STROKE; p.strokeWidth = 1.5f * d
        p.color = if (lit) amber else 0xFF55575C.toInt()
        c.drawCircle(px, py, 10f * d, p)
        p.style = Paint.Style.FILL
        // ---- the chain: being written (its buttons), or playing (shown)
        band.setEmpty()
        if (Motion.chainEditing(t)) drawChainEditor(c, t)
        else if (Motion.hasChain(t) && (Motion.chainPlaying(t) || Motion.chainWaiting(t))) drawChainLine(c, t)
        // ---- the motions: REC, the length, CHAÎNE, A B C D, HOLD
        drawStrip(c, w, t)
        // ---- the scope, left of the two rows
        drawScope(c, t, cur != null)
        // ---- TYPE and EFFET, two pastilles (a tap: the light window), then the tempo (TAP)
        Native.fxInfo(info)
        val top = selTop()
        tapRect.set(w - 12f * d - 56f * d, top, w - 12f * d, top + selH())
        p.style = Paint.Style.FILL; p.color = 0xFF34363B.toInt(); c.drawRoundRect(tapRect, 12f * d, 12f * d, p)
        p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 14f * d
        p.color = if (info[2] > 0.5f) amber else 0xFFF3E9DA.toInt()
        c.drawText("%.0f".format(info[0]), tapRect.centerX(), tapRect.top + 22f * d, p)
        p.typeface = Typeface.DEFAULT; p.textSize = 9f * d; p.color = 0xFF9A9892.toInt()
        c.drawText(if (info[2] > 0.5f) tr("MIDI", "MIDI") else "TAP", tapRect.centerX(), tapRect.top + 36f * d, p)
        p.textSize = 8f * d
        c.drawText("BPM", tapRect.centerX(), tapRect.top + 48f * d, p)
        if (initBpm <= 0f && info[0] > 0f) initBpm = info[0]
        val x0 = scope.right + 8f * d
        val pw = (tapRect.left - 8f * d - x0 - 6f * d) / 2f
        typeRect.set(x0, top, x0 + pw, top + selH())
        fxRect.set(typeRect.right + 6f * d, top, typeRect.right + 6f * d + pw, top + selH())
        if (cat != null) {
            pastille(c, typeRect, tr("TYPE", "TYPE"), cat.shown(s.type[t]), false, false)
            pastille(c, fxRect, tr("EFFET", "EFFECT"), cur?.let { cat.shown(it.label) } ?: "", false, false)
            chips.add(Pair(RectF(typeRect), { open(1) }))
            chips.add(Pair(RectF(fxRect), { open(2) }))
        }
        if (menu != 0) drawMenu(c, w, t)
        if (bpmKnobOn) bpmKnob.draw(c)
        val busy = Motion.recState(t) != Motion.EMPTY || Motion.isPlaying(t) || s.hold[t]
        postInvalidateDelayed(if (down || busy) 33 else 250)
    }

    /**
     * The scope: the last two bars (at the tempo; 4 s without one) of the pad's position on track [t], drawn as it
     * comes: Y in amber, X faint; a pattern's in green. A tap opens the drawing of a curve (CurveDrawView).
     */
    private fun drawScope(c: Canvas, t: Int, hasFx: Boolean) {
        scope.set(12f * d, selTop(), 12f * d + scopeW(), selTop() + selH())
        // (sample now: the hand, else a pattern playing, else nothing)
        if (hTrack != t) { hN = 0; hTrack = t }
        val mt = Motion.tracks[t]
        val src = when { down || (FxState.hold[t] && hasFx) -> 1; Motion.isPlaying(t) && mt.pdown -> 2; else -> 0 }
        val now = System.currentTimeMillis()
        if (hN == hT.size) { System.arraycopy(hT, 1, hT, 0, hN - 1); System.arraycopy(hX, 1, hX, 0, hN - 1); System.arraycopy(hY, 1, hY, 0, hN - 1); System.arraycopy(hS, 1, hS, 0, hN - 1); hN-- }
        hT[hN] = now; hX[hN] = if (src == 2) mt.px else fx; hY[hN] = if (src == 2) mt.py else fy; hS[hN] = src; hN++
        p.style = Paint.Style.FILL; p.color = 0xFF16171A.toInt()
        c.drawRoundRect(scope, 10f * d, 10f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0xFF3A3C41.toInt()
        c.drawRoundRect(scope, 10f * d, 10f * d, p)
        p.style = Paint.Style.FILL
        val bpm = info[0].takeIf { it > 20f } ?: 0f
        val spanMs = if (bpm > 0f) (8 * 60000f / bpm).toLong() else 4000L
        val inner = RectF(scope.left + 4f * d, scope.top + 14f * d, scope.right - 4f * d, scope.bottom - 4f * d)
        // a line a beat
        if (bpm > 0f) for (k in 1 until 8) { val x = inner.left + inner.width() * k / 8f; p.color = if (k == 4) 0xFF34363B.toInt() else 0xFF222428.toInt(); c.drawRect(x, inner.top, x + 0.8f * d, inner.bottom, p) }
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        for (lane in 0..1) {
            var px0 = Float.NaN; var py0 = 0f
            for (i in 0 until hN) {
                val age = now - hT[i]
                if (age > spanMs) continue
                val x = inner.right - inner.width() * age / spanMs
                if (hS[i] == 0) { px0 = Float.NaN; continue }
                val v = if (lane == 0) hX[i] else hY[i]
                val yy = inner.bottom - v * inner.height()
                if (!px0.isNaN()) {
                    p.strokeWidth = (if (lane == 1) 2f else 1.2f) * d
                    p.color = if (hS[i] == 2) (if (lane == 1) green else 0x8862D36E.toInt()) else (if (lane == 1) amber else 0x88A9C7E8.toInt())
                    c.drawLine(px0, py0, x, yy, p)
                }
                px0 = x; py0 = yy
            }
        }
        p.style = Paint.Style.FILL
        p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 8.5f * d; p.textAlign = Paint.Align.LEFT; p.color = 0xFF8E8C87.toInt()
        c.drawText(if (src == 0) "LIVE" else if (src == 2) tr("PATTERN", "PATTERN") else "LIVE ●", scope.left + 7f * d, scope.top + 11f * d, p)
        p.textAlign = Paint.Align.RIGHT; p.color = amber
        c.drawText(tr("✎ dessiner", "✎ draw"), scope.right - 7f * d, scope.top + 11f * d, p)
        chips.add(Pair(RectF(scope), { CurveDrawView.open(context, t) }))
    }

    /** REC, the length of the next recording, the patterns, HOLD: [t]'s */
    private fun drawStrip(c: Canvas, w: Float, t: Int) {
        val top = stripTop()
        val h = stripH()
        r.set(12f * d, top, w - 12f * d, top + h)
        p.color = 0xFF1E1F22.toInt(); c.drawRoundRect(r, 12f * d, 12f * d, p)
        val inner = h - 12f * d
        val cy = top + h / 2f
        // REC: a ring, red when it records, blinking when it waits for its bar
        val rs = Motion.recState(t)
        val blink = (System.currentTimeMillis() / 300) % 2 == 0L
        val rx = 18f * d + inner / 2f
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = red
        c.drawCircle(rx, cy, inner / 2f, p)
        p.style = Paint.Style.FILL
        p.color = if (rs == Motion.RECORDING || (rs == Motion.ARMED && blink)) red else 0x66E5534B
        c.drawCircle(rx, cy, if (rs == Motion.RECORDING) inner / 2f - 4f * d else inner / 5f, p)
        if (rs == Motion.RECORDING) {
            p.color = 0xFF1A0706.toInt(); p.textSize = 10f * d; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
            c.drawText("REC", rx, cy + 3.5f * d, p)
        }
        chips.add(Pair(RectF(rx - inner / 2f, top, rx + inner / 2f, top + h), { Motion.tapRec(t) }))
        // the length of the next recording
        var x = rx + inner / 2f + 8f * d
        val bars = Motion.tracks[t].bars
        r.set(x, top + 6f * d, x + 40f * d, top + h - 6f * d)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = 0xFF3A3C41.toInt(); c.drawRoundRect(r, 9f * d, 9f * d, p)
        p.style = Paint.Style.FILL; p.color = 0xFFD9D6CE.toInt(); p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 13f * d; p.textAlign = Paint.Align.CENTER
        c.drawText("$bars", r.centerX(), r.centerY() - 1f * d, p)
        p.typeface = Typeface.DEFAULT; p.textSize = 9f * d; p.color = 0xFF8E8C87.toInt()
        c.drawText(tr("mes.", "bars"), r.centerX(), r.centerY() + 11f * d, p)
        chips.add(Pair(RectF(r), { Motion.cycleBars(t) }))
        x = r.right + 6f * d
        // CHAÎNE: writing (amber), playing (green), waiting for its bar (blinking)
        r.set(x, top + 6f * d, x + 50f * d, top + h - 6f * d)
        val editing = Motion.chainEditing(t)
        val chOn = Motion.chainPlaying(t)
        val chWait = Motion.chainWaiting(t)
        p.style = if (editing) Paint.Style.FILL else Paint.Style.STROKE; p.strokeWidth = 1.4f * d
        p.color = when { editing -> amber; chOn -> green; chWait -> if (blink) amber else 0xFF3A3C41.toInt(); else -> 0xFF3A3C41.toInt() }
        c.drawRoundRect(r, 9f * d, 9f * d, p)
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 9.5f * d
        p.color = if (editing) 0xFF1E1F22.toInt() else if (chOn) green else 0xFFD9D6CE.toInt()
        c.drawText(tr("CHAÎNE", "CHAIN"), r.centerX(), r.centerY() - 1f * d, p)
        p.typeface = Typeface.DEFAULT; p.textSize = 8.5f * d
        p.color = if (editing) 0xFF1E1F22.toInt() else 0xFF8E8C87.toInt()
        c.drawText(when { editing -> tr("ÉCRIRE", "WRITING"); chOn -> tr("JOUE", "PLAYS"); chWait -> tr("ATTEND", "WAITS"); Motion.hasChain(t) -> "${Motion.chainShown(t).first.size} " + tr("pas", "steps"); else -> "" },
            r.centerX(), r.centerY() + 11f * d, p)
        chips.add(Pair(RectF(r), {
            Motion.chainEdit(t)
            chainSel = if (Motion.chainEditing(t)) Motion.chainShown(t).first.size - 1 else -1
        }))
        x = r.right + 6f * d
        // HOLD at the right
        p.textSize = 12f * d; p.typeface = Typeface.DEFAULT_BOLD
        val holdW = p.measureText("HOLD") + 22f * d
        val hold = FxState.hold[t]
        r.set(w - 18f * d - holdW, top + 8f * d, w - 18f * d, top + h - 8f * d)
        p.style = if (hold) Paint.Style.FILL else Paint.Style.STROKE; p.strokeWidth = 1.5f * d
        p.color = if (hold) amber else 0xFF5A5C62.toInt()
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, p)
        p.style = Paint.Style.FILL; p.color = if (hold) 0xFF1E1F22.toInt() else 0xFFD9D6CE.toInt(); p.textAlign = Paint.Align.CENTER
        c.drawText("HOLD", r.centerX(), r.centerY() + 4.3f * d, p)
        chips.add(Pair(RectF(r), { FxState.hold[t] = !FxState.hold[t]; FxState.send(t); FxState.onChange?.invoke() }))
        // the patterns between
        val right = r.left - 8f * d
        val pw = (right - x - 3 * 5f * d) / 4f
        val target = Motion.tracks[t].target
        for (k in 0 until Motion.PATTERNS) {
            r.set(x + k * (pw + 5f * d), top + 6f * d, x + k * (pw + 5f * d) + pw, top + h - 6f * d)
            val st = Motion.state(t, k)
            val (fill, edge, ink) = when (st) {
                Motion.PLAYING -> Triple(green, green, 0xFF10210F.toInt())
                Motion.RECORDING -> Triple(red, red, 0xFF1A0706.toInt())
                Motion.ARMED -> Triple(if (blink) 0xFF3A1A18.toInt() else 0xFF0E0F11.toInt(), red, 0xFFF3A39E.toInt())
                Motion.NEXT -> Triple(0xFF3B2F20.toInt(), amber, 0xFFF7C489.toInt())
                Motion.READY -> Triple(0xFF1A1F1B.toInt(), 0xFF3E7A46.toInt(), 0xFF9FD8A6.toInt())
                else -> Triple(0xFF0E0F11.toInt(), if (k == target) 0xFF8E8C87.toInt() else 0xFF34363B.toInt(), 0xFF8E8C87.toInt())
            }
            p.style = Paint.Style.FILL; p.color = fill; c.drawRoundRect(r, 9f * d, 9f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = (if (k == target && st == Motion.EMPTY) 1.8f else 1.4f) * d; p.color = edge
            c.drawRoundRect(r, 9f * d, 9f * d, p)
            p.style = Paint.Style.FILL; p.color = ink; p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 15f * d; p.textAlign = Paint.Align.CENTER
            c.drawText("ABCD"[k].toString(), r.centerX(), r.centerY() + 1f * d, p)
            p.typeface = Typeface.DEFAULT; p.textSize = 8.5f * d
            val word = when (st) {
                Motion.PLAYING -> tr("JOUE", "PLAYS"); Motion.RECORDING -> "REC"; Motion.ARMED -> tr("ATTEND", "WAITS")
                Motion.NEXT -> tr("ENSUITE", "NEXT"); Motion.READY -> "${Motion.tracks[t].pats[k].bars} " + tr("mes.", "bars")
                else -> if (k == target) tr("ICI", "HERE") else ""
            }
            c.drawText(word, r.centerX(), r.centerY() + 13f * d, p)
            patRects.add(Pair(RectF(r), k))
        }
    }

    /** a step of the chain: "A", "A ×2", "B ←", "C ↔"; [lit]: the one playing (green) or chosen (amber) */
    private fun stepLabel(st: Motion.Step) = "ABCD"[st.pat].toString() +
        (if (st.times > 1) " ×${st.times}" else "") + when (st.dir) { Motion.DIR_REV -> " ←"; Motion.DIR_PING -> " ↔"; else -> "" }

    private fun stepChip(c: Canvas, x: Float, y: Float, h: Float, label: String, playing: Boolean, chosen: Boolean, act: (() -> Unit)?): Float {
        p.textSize = 12f * d; p.typeface = Typeface.DEFAULT_BOLD; p.textAlign = Paint.Align.CENTER
        val cw = p.measureText(label) + 16f * d
        r.set(x, y, x + cw, y + h)
        p.style = Paint.Style.FILL
        p.color = when { playing -> green; chosen -> amber; else -> 0xFF2E3035.toInt() }
        c.drawRoundRect(r, 8f * d, 8f * d, p)
        p.color = if (playing || chosen) 0xFF1E1F22.toInt() else 0xFFD9D6CE.toInt()
        c.drawText(label, r.centerX(), r.centerY() + 4.2f * d, p)
        if (act != null) chips.add(Pair(RectF(r), act))
        return x + cw + 4f * d
    }

    private fun loopsLabel(n: Int) = if (n == 0) tr("∞ boucle", "∞ loop") else tr("$n fois", "$n times")

    /** the chain playing: one line on the pad's top, its step lit (the pad stays the pad) */
    private fun drawChainLine(c: Canvas, t: Int) {
        val (steps, loops, cur) = Motion.chainShown(t)
        val h = 24f * d
        val y = pad.top + 32f * d
        p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 10f * d; p.textAlign = Paint.Align.LEFT
        p.color = if (Motion.chainPlaying(t)) green else amber
        val round = if (loops > 0 && Motion.chainPlaying(t)) " ${minOf(Motion.chainRoundShown(t) + 1, loops)}/$loops" else if (loops == 0) " ∞" else ""
        val head = tr("CHAÎNE", "CHAIN") + round
        c.drawText(head, pad.left + 14f * d, y + h / 2f + 3.5f * d, p)
        var x = pad.left + 20f * d + p.measureText(head)
        c.save(); c.clipRect(x, y, pad.right - 10f * d, y + h)
        for ((k, st) in steps.withIndex()) {
            if (k > 0) { p.color = 0xFF6A6C72.toInt(); p.textSize = 11f * d; p.textAlign = Paint.Align.CENTER; c.drawText("→", x + 5f * d, y + h / 2f + 4f * d, p); x += 12f * d }
            x = stepChip(c, x, y, h, stepLabel(st), k == cur, false, null)
        }
        c.restore()
    }

    /** writing the chain: its steps (a tap: that one chosen), the chosen one's times and way, then how it plays and LANCER */
    private fun drawChainEditor(c: Canvas, t: Int) {
        val (steps, loops, cur) = Motion.chainShown(t)
        if (chainSel >= steps.size) chainSel = steps.size - 1
        val rowH = 30f * d
        val gap = 6f * d
        band.set(pad.left + 6f * d, pad.top + 30f * d, pad.right - 6f * d, pad.top + 30f * d + 3 * rowH + 4 * gap)
        p.style = Paint.Style.FILL; p.color = 0xEE16171A.toInt()
        c.drawRoundRect(band, 12f * d, 12f * d, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = amber
        c.drawRoundRect(band, 12f * d, 12f * d, p)
        p.style = Paint.Style.FILL
        val left = band.left + 10f * d
        val right = band.right - 10f * d
        // ---- row 1: the steps as they are written (the last ones in view when they are many)
        var y = band.top + gap
        if (steps.isEmpty()) {
            p.typeface = Typeface.DEFAULT; p.textSize = 11.5f * d; p.textAlign = Paint.Align.LEFT; p.color = 0xFFB8B5AE.toInt()
            c.drawText(tr("Touche les patterns dans l'ordre (A B C D en bas)", "Touch the patterns in order (A B C D below)"), left, y + rowH / 2f + 4f * d, p)
        } else {
            p.textSize = 12f * d; p.typeface = Typeface.DEFAULT_BOLD
            var total = 0f
            for ((k, st) in steps.withIndex()) total += p.measureText(stepLabel(st)) + 20f * d + (if (k > 0) 12f * d else 0f)
            var x = if (total > right - left) right - total else left
            c.save(); c.clipRect(left, y, right, y + rowH)
            for ((k, st) in steps.withIndex()) {
                if (k > 0) { p.color = 0xFF6A6C72.toInt(); p.textSize = 11f * d; p.textAlign = Paint.Align.CENTER; c.drawText("→", x + 5f * d, y + rowH / 2f + 4f * d, p); x += 12f * d }
                x = stepChip(c, x, y, rowH, stepLabel(st), k == cur, k == chainSel) { chainSel = k }
            }
            c.restore()
        }
        // ---- row 2: the chosen step: its times, its way; the last one off
        y += rowH + gap
        var x = left
        val sel = steps.getOrNull(chainSel)
        p.typeface = Typeface.DEFAULT; p.textSize = 10.5f * d; p.textAlign = Paint.Align.LEFT; p.color = 0xFF8E8C87.toInt()
        if (sel != null) {
            val name = tr("Pas ${chainSel + 1} :", "Step ${chainSel + 1}:")
            c.drawText(name, x, y + rowH / 2f + 4f * d, p)
            x += p.measureText(name) + 6f * d
            x = chip(c, x, y, rowH, "−", false, sel.times > 1, 13f) { Motion.chainTimes(t, chainSel, -1) }
            p.typeface = Typeface.DEFAULT_BOLD; p.textSize = 12f * d; p.textAlign = Paint.Align.CENTER; p.color = 0xFFD9D6CE.toInt()
            c.drawText("×${sel.times}", x + 12f * d, y + rowH / 2f + 4f * d, p)
            x += 30f * d
            x = chip(c, x, y, rowH, "+", false, sel.times < Motion.MAX_TIMES, 13f) { Motion.chainTimes(t, chainSel, 1) }
            val way = when (sel.dir) { Motion.DIR_REV -> tr("← envers", "← backward"); Motion.DIR_PING -> tr("↔ ping-pong", "↔ ping-pong"); else -> tr("→ endroit", "→ forward") }
            x = chip(c, x, y, rowH, way, false, true, 11.5f) { Motion.chainCycleDir(t, chainSel) }
        }
        chip(c, maxOf(x, right - 44f * d), y, rowH, "⌫", false, steps.isNotEmpty(), 13f) {
            Motion.chainBack(t); chainSel = Motion.chainShown(t).first.size - 1 }
        // ---- row 3: how it plays; empty it, give up, LANCER
        y += rowH + gap
        x = chip(c, left, y, rowH, loopsLabel(loops), false, true, 11.5f) { Motion.chainCycleLoops(t) }
        x = chip(c, x, y, rowH, tr("Vider", "Clear"), false, steps.isNotEmpty(), 11.5f) { Motion.chainClear(t); chainSel = -1 }
        x = chip(c, x, y, rowH, tr("Annuler", "Cancel"), false, true, 11.5f) { Motion.chainEdit(t); chainSel = -1 }
        val go = when { steps.isEmpty() && Motion.chainPlaying(t) -> tr("ARRÊTER", "STOP"); Motion.chainPlaying(t) -> tr("APPLIQUER", "APPLY"); else -> tr("LANCER", "LAUNCH") }
        p.textSize = 12f * d; p.typeface = Typeface.DEFAULT_BOLD
        val gw = p.measureText(go) + 24f * d
        r.set(maxOf(x, right - gw), y, maxOf(x, right - gw) + gw, y + rowH)
        val can = steps.isNotEmpty() || Motion.chainPlaying(t)
        p.style = Paint.Style.FILL; p.color = if (can) green else 0xFF3A3B40.toInt()
        c.drawRoundRect(r, rowH / 2f, rowH / 2f, p)
        p.color = if (can) 0xFF10210F.toInt() else 0xFF5A5C62.toInt(); p.textAlign = Paint.Align.CENTER
        c.drawText(go, r.centerX(), r.centerY() + 4.3f * d, p)
        if (can) chips.add(Pair(RectF(r), { Motion.chainLaunch(t); chainSel = -1 }))
    }

    private fun selectTrack(k: Int) {
        if (FxState.track == k) return
        // (the finger leaves the track it was on)
        if (down) { Native.fxTouch(FxState.track, fx, fy, false); FxState.onPad?.invoke(FxState.track, fx, fy, false); down = false; finger = -1 }
        FxState.track = k
        if (menu != 0) shut()
        chainSel = if (Motion.chainEditing(k)) Motion.chainShown(k).first.size - 1 else -1
        val cat = FxState.catalog
        if (FxState.type[k].isEmpty() && cat != null)
            FxState.type[k] = cat.all.getOrNull(FxState.selected[k])?.type ?: cat.types.firstOrNull() ?: ""
        scroll[0] = 0f; scroll[1] = 0f
        FxState.onChange?.invoke()
        invalidate()
    }

    /** an axis' lines: a stepped axis' cells (named, the finger's lit), else quarters, faint */
    private fun drawCells(c: Canvas, g: FxCatalog.Grid?, isX: Boolean) {
        val len = if (isX) pad.width() else pad.height()
        val n = g?.labels?.size ?: 4
        val at = if (isX) fx else fy
        p.strokeWidth = 1f * d
        if (g != null && (down || FxState.hold[FxState.track])) {
            // the cell under the finger (the engine keeps it a little past its edges)
            val k = (at * n).toInt().coerceIn(0, n - 1)
            p.color = 0x22F29B38
            if (isX) c.drawRect(pad.left + len * k / n, pad.top, pad.left + len * (k + 1) / n, pad.bottom, p)
            else c.drawRect(pad.left, pad.bottom - len * (k + 1) / n, pad.right, pad.bottom - len * k / n, p)
        }
        p.color = if (g != null) 0xFF4A4C52.toInt() else 0xFF3A3C41.toInt()
        for (k in 1 until n) {
            val v = len * k / n
            if (isX) c.drawLine(pad.left + v, pad.top + 6f * d, pad.left + v, pad.bottom - 6f * d, p)
            else c.drawLine(pad.left + 6f * d, pad.bottom - v, pad.right - 6f * d, pad.bottom - v, p)
        }
        if (g == null) return
        // the names, as many as fit
        p.textSize = 10f * d; p.typeface = Typeface.DEFAULT; p.textAlign = Paint.Align.CENTER; p.color = 0xFF9A978F.toInt()
        val cell = len / n
        val widest = g.labels.maxOf { p.measureText(it) } + 6f * d
        val every = if (isX) maxOf(1, Math.ceil((widest / cell).toDouble()).toInt()) else maxOf(1, Math.ceil((14f * d / cell).toDouble()).toInt())
        for (k in g.labels.indices step every) {
            val mid = cell * (k + 0.5f)
            if (isX) c.drawText(g.labels[k], pad.left + mid, pad.bottom - 22f * d, p)
            else { p.textAlign = Paint.Align.RIGHT; c.drawText(g.labels[k], pad.right - 8f * d, pad.bottom - mid + 4f * d, p) }
        }
    }

    private fun setFrom(ex: Float, ey: Float) {
        fx = ((ex - pad.left) / pad.width()).coerceIn(0f, 1f)
        fy = ((pad.bottom - ey) / pad.height()).coerceIn(0f, 1f)
    }

    private fun touchPad(down: Boolean) {
        val t = FxState.track
        Native.fxTouch(t, fx, fy, down)
        FxState.onPad?.invoke(t, fx, fy, down)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (menu != 0) return menuTouch(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // the pad (its very edges are the zone's swipe), a pattern (a long press: its menu), else the rows
                val edge = 36f * d
                pressPat = -1; pressLong = false
                val pat = patRects.firstOrNull { it.first.contains(e.x, e.y) }
                if (tapRect.contains(e.x, e.y) && info[2] < 0.5f) {
                    bpmPress = true; bpmKnobOn = false; bpmX = e.x; bpmY = e.y
                    postDelayed(bpmHold, 700)
                } else if (pad.contains(e.x, e.y) && !band.contains(e.x, e.y) && e.x > edge && e.x < width - edge) {
                    finger = e.getPointerId(0)
                    setFrom(e.x, e.y)
                    down = true
                    touchPad(true)
                    invalidate()
                } else if (pat != null) {
                    pressPat = pat.second
                    postDelayed(longPress, 450)
                } else {
                    dragRow = rowRect.indexOfFirst { it.contains(e.x, e.y) }
                    dragX = e.x
                    dragMoved = false
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> if (finger >= 0 && FxState.catalog != null) {
                // a second finger on the pad while one plays: HOLD on or off
                val i = e.actionIndex
                if (pad.contains(e.getX(i), e.getY(i)) && !band.contains(e.getX(i), e.getY(i))) {
                    val t = FxState.track
                    FxState.hold[t] = !FxState.hold[t]
                    FxState.onChange?.invoke(); FxState.send(t)
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                }
            }
            MotionEvent.ACTION_MOVE -> if (bpmPress) {
                if (bpmKnobOn) {
                    if (bpmKnob.move(e.y)) {
                        setBpm((bpmKnob.index + 40).toFloat())
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    }
                    invalidate()
                } else if (kotlin.math.abs(e.x - bpmX) > 24f * d || kotlin.math.abs(e.y - bpmY) > 24f * d) {
                    removeCallbacks(bpmHold); bpmPress = false
                }
            } else if (finger >= 0) {
                val i = e.findPointerIndex(finger)
                if (i >= 0) { setFrom(e.getX(i), e.getY(i)); touchPad(true) }
            } else if (dragRow >= 0) {
                val dx = e.x - dragX
                if (kotlin.math.abs(dx) > 8f * d) dragMoved = true
                if (dragMoved) { scroll[dragRow] = (scroll[dragRow] - dx).coerceIn(0f, 2000f * d); dragX = e.x; invalidate() }
            }
            MotionEvent.ACTION_POINTER_UP -> if (finger >= 0 && e.getPointerId(e.actionIndex) == finger) {
                // the first finger lifts while the second stays: the second takes the pad over
                val j = (0 until e.pointerCount).firstOrNull { e.getPointerId(it) != finger }
                if (j != null) { finger = e.getPointerId(j); setFrom(e.getX(j), e.getY(j)); touchPad(true) }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress); removeCallbacks(bpmHold)
                if (bpmPress) {
                    bpmPress = false
                    if (bpmKnobOn) { bpmKnobOn = false; bpmKnob.hide() }
                    else {
                        val now = System.currentTimeMillis()
                        if (now - bpmLastTap < 350 && initBpm > 0f) { setBpm(initBpm); bpmLastTap = 0L }
                        else { Native.fxTap(); bpmLastTap = now }
                    }
                    invalidate()
                } else if (finger >= 0) {
                    finger = -1
                    down = false
                    touchPad(false)
                    invalidate()
                } else if (pressPat >= 0) {
                    val pat = patRects.firstOrNull { it.first.contains(e.x, e.y) }
                    if (!pressLong && pat != null && pat.second == pressPat) {
                        val t = FxState.track
                        if (Motion.chainEditing(t)) {
                            // writing the chain: the pattern is its next step (an empty one is not taken)
                            if (Motion.chainAdd(t, pressPat)) chainSel = Motion.chainShown(t).first.size - 1
                            else if (Motion.tracks[t].pats[pressPat].isEmpty())
                                FxState.onRefused?.invoke(tr("Le pattern ${"ABCD"[pressPat]} est vide : enregistre-le d'abord.", "Pattern ${"ABCD"[pressPat]} is empty: record it first."))
                        } else Motion.tapPattern(t, pressPat)
                        invalidate()
                    }
                } else if (!dragMoved) {
                    for ((rect, act) in chips) if (rect.contains(e.x, e.y)) { act(); invalidate(); break }
                }
                dragRow = -1; pressPat = -1
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress); removeCallbacks(bpmHold)
                bpmPress = false; bpmKnobOn = false; bpmKnob.hide()
                if (finger >= 0) { finger = -1; down = false; touchPad(false) }
                dragRow = -1; pressPat = -1
                invalidate()
            }
        }
        return true
    }
}
