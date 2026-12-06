/*
 * FM1 Mix: the scene's planning (0.73). One row per lane (8), one column per bar; each clip a block of its family's
 * colour, its effect and link written on it. Drawn from Scenes.kt: a block's place is worked out from its link, so
 * moving one moves those linked to it.
 *  - a touch on an empty cell: a sound of the bank put there ([onAdd]);
 *  - a touch on a block: chosen (the card under the grid says what it is); again: its sheet ([onOpen]);
 *  - a block dragged: moved (bar and row), its link kept; its right edge dragged: longer or shorter;
 *  - the empty grid dragged sideways: the bars scroll.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

class PlanningView(ctx: Context) : View(ctx) {
    var scene: Scenes.Scene = Scenes.Scene("")
        set(v) { field = v; selected = -1; scrollBars = 0f; invalidate() }
    var sceneNames: List<String> = emptyList()
    var sceneIndex = 0
    var bpm = 120f
    /** the player's bar (-1: not playing) */
    var playBar = -1f
        set(v) { field = v; invalidate() }
    var playing = false

    var onBack: (() -> Unit)? = null
    var onSceneMenu: (() -> Unit)? = null
    var onPickScene: ((Int) -> Unit)? = null
    var onNewScene: (() -> Unit)? = null
    var onTab: ((Int) -> Unit)? = null
    var onAdd: ((lane: Int, bar: Int) -> Unit)? = null
    var onOpen: ((id: Int) -> Unit)? = null
    var onLink: ((id: Int) -> Unit)? = null
    var onDelete: ((id: Int) -> Unit)? = null
    var onPlay: (() -> Unit)? = null
    /** the icons of the card of the loop chosen: its effect, its volume, its passes and length (small panels) */
    var onFx: ((id: Int) -> Unit)? = null
    var onVolume: ((id: Int) -> Unit)? = null
    var onLength: ((id: Int) -> Unit)? = null
    /** the icons under the title: 0 repeat, 1 after the scene, 2 passing to the next, 3 tempo */
    var onSceneIcon: ((Int) -> Unit)? = null
    var onChanged: (() -> Unit)? = null
    /** the flow chart: a card dragged onto another ([from] waits for [to]) */
    var onLinkDrop: ((from: Int, to: Int) -> Unit)? = null
    /** the flow chart's "+": a loop added after the card chosen (-1: none chosen) */
    var onAddAfter: ((after: Int) -> Unit)? = null

    /** 0 the planning, 1 the flow chart: two drawings of the same scene */
    var mode = 0
        set(v) { field = v; invalidate() }

    var selected = -1
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

    private val BG = 0xFF14161A.toInt()
    private val PANEL = 0xFF1D2026.toInt()
    private val LINE = 0xFF272B33.toInt()
    private val EDGE = 0xFF333944.toInt()
    private val TEXT = 0xFFE9E6DF.toInt()
    private val MUTED = 0xFF9AA0AA.toInt()
    private val ACCENT = 0xFFF2A93B.toInt()

    // layout (px), set in onSizeChanged
    private var topH = 0f; private var chipsY = 0f; private var tabsY = 0f; private var gridTop = 0f; private var gridBot = 0f
    private var cardTop = 0f; private var transTop = 0f
    private val labelW get() = 58f * d
    private val barW get() = 40f * d
    private val rulerH get() = 24f * d
    private var laneH = 44f * d
    private var scrollBars = 0f

    private val backR = RectF(); private val menuR = RectF(); private val newR = RectF()
    private val chipR = ArrayList<RectF>()
    private val tabR = Array(3) { RectF() }
    private val linkR = RectF(); private val openR = RectF(); private val delR = RectF(); private val playR = RectF()
    private val fxR = RectF(); private val volR = RectF(); private val lenR = RectF()
    private val iconR = Array(4) { RectF() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { layoutAll() }

    private fun layoutAll() {
        val pl = paddingLeft.toFloat(); val pr = width - paddingRight.toFloat(); val pt = paddingTop.toFloat(); val pb = height - paddingBottom.toFloat()
        val g = 16f * d
        topH = pt + 52f * d
        backR.set(pl + g, pt + 6f * d, pl + g + 44f * d, pt + 46f * d)
        menuR.set(pr - g - 44f * d, pt + 6f * d, pr - g, pt + 46f * d)
        chipsY = topH
        tabsY = chipsY + 46f * d
        for (i in 0 until 3) {
            val tw = (pr - pl - 2 * g) / 3f
            tabR[i].set(pl + g + i * tw + 2f * d, tabsY + 3f * d, pl + g + (i + 1) * tw - 2f * d, tabsY + 37f * d)
        }
        gridTop = tabsY + 50f * d
        transTop = pb - 68f * d
        cardTop = transTop - 118f * d
        gridBot = cardTop - 10f * d
        laneH = ((gridBot - gridTop - rulerH) / Scenes.LANES).coerceIn(30f * d, 60f * d)
        gridBot = gridTop + rulerH + laneH * Scenes.LANES
        // the card's icons: link, effect, volume, length, sheet, remove
        val ix0 = pl + g + 12f * d; val gap = 6f * d
        val bw = ((pr - g - 12f * d) - ix0 - 5 * gap) / 6f
        val bt = cardTop + 66f * d; val bb = cardTop + 106f * d
        val cardIcons = arrayOf(linkR, fxR, volR, lenR, openR, delR)
        for ((k, rr) in cardIcons.withIndex()) rr.set(ix0 + k * (bw + gap), bt, ix0 + k * (bw + gap) + bw, bb)
        // the scene's icons, left of its menu
        for (k in 0 until 4) { val x1 = menuR.left - 4f * d - (3 - k) * 40f * d; iconR[k].set(x1 - 36f * d, pt + 8f * d, x1, pt + 44f * d) }
        playR.set(pl + g, transTop + 6f * d, pl + g + 56f * d, transTop + 62f * d)
    }

    private val gridLeft get() = paddingLeft + 16f * d + labelW
    private val gridRight get() = width - paddingRight - 16f * d
    private fun xOfBar(b: Float) = gridLeft + (b - scrollBars) * barW
    private fun barOfX(x: Float) = (x - gridLeft) / barW + scrollBars
    private fun laneTop(l: Int) = gridTop + rulerH + l * laneH
    private fun laneOfY(y: Float) = floor((y - gridTop - rulerH) / laneH).toInt()

    private fun colorOf(c: Scenes.Clip) = SoundBank.byFolder(c.family)?.color ?: 0xFFC7C2B8.toInt()

    // ------------------------------------------------------------------ drawing

    override fun onDraw(cv: Canvas) {
        if (backR.isEmpty) layoutAll()
        cv.drawColor(BG)
        val pl = paddingLeft.toFloat(); val pr = width - paddingRight.toFloat()
        val g = 16f * d
        val st = Scenes.starts(scene)
        // the top: back, the scene's name, its settings
        button(cv, backR, "back", 22f)
        text(cv, scene.name, backR.right + 12f * d, backR.centerY() + 7f * d, 17f, TEXT, true, iconR[0].left - backR.right - 16f * d)
        for ((k, g4) in listOf("repeat", "after", "switch", "tempo").withIndex()) button(cv, iconR[k], g4, 16f, MUTED)
        button(cv, menuR, "more", 20f)
        // the scenes, then "+"
        chipR.clear()
        var x = pl + g
        p.textSize = 13f * d
        for ((i, n) in sceneNames.withIndex()) {
            val w = p.measureText(n) + 28f * d
            val rr = RectF(x, chipsY + 4f * d, x + w, chipsY + 40f * d)
            if (rr.right > pr - g - 52f * d) break
            chipR += rr
            p.style = Paint.Style.FILL; p.color = if (i == sceneIndex) ACCENT else PANEL
            cv.drawRoundRect(rr, 18f * d, 18f * d, p)
            text(cv, n, rr.left + 14f * d, rr.centerY() + 5f * d, 13f, if (i == sceneIndex) BG else MUTED, i == sceneIndex)
            x = rr.right + 8f * d
        }
        newR.set(x, chipsY + 4f * d, x + 44f * d, chipsY + 40f * d)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0xFF4A5160.toInt()
        cv.drawRoundRect(newR, 18f * d, 18f * d, p); p.style = Paint.Style.FILL
        center(cv, "+", newR, 18f, MUTED)
        // the views: planning (here), flow chart, loops
        r.set(pl + g, tabsY, pr - g, tabsY + 40f * d)
        p.color = PANEL; cv.drawRoundRect(r, 12f * d, 12f * d, p)
        val tabs = listOf(tr("Planning", "Planning"), tr("Logigramme", "Flow chart"), tr("Boucles", "Loops"))
        for (i in 0 until 3) {
            if (i == mode) { p.color = TEXT; cv.drawRoundRect(tabR[i], 9f * d, 9f * d, p) }
            center(cv, tabs[i], tabR[i], 13f, if (i == mode) BG else MUTED, i == mode)
        }
        if (mode == 1) drawFlow(cv, st) else drawGrid(cv, st)
        drawCard(cv, st)
        // the transport
        p.color = if (scene.clips.isEmpty()) PANEL else ACCENT
        cv.drawOval(playR, p)
        p.color = BG
        if (playing) { r.set(playR.centerX() - 7f * d, playR.centerY() - 7f * d, playR.centerX() + 7f * d, playR.centerY() + 7f * d); cv.drawRect(r, p) }
        else { val path = android.graphics.Path(); path.moveTo(playR.centerX() - 6f * d, playR.centerY() - 9f * d); path.lineTo(playR.centerX() + 10f * d, playR.centerY()); path.lineTo(playR.centerX() - 6f * d, playR.centerY() + 9f * d); path.close(); cv.drawPath(path, p) }
        val len = Scenes.length(scene, st)
        text(cv, "%.0f BPM".format(if (scene.bpm > 0f) scene.bpm else bpm), playR.right + 12f * d, playR.centerY() - 2f * d, 16f, TEXT, true)
        text(cv, tr("$len mesure(s)", "$len bar(s)") + " · " + repeatText(), playR.right + 12f * d, playR.centerY() + 16f * d, 12f, MUTED)
    }

    private fun repeatText() = when (scene.repeat) {
        Scenes.Repeat.ONCE -> tr("une fois", "once")
        Scenes.Repeat.LOOP -> tr("en boucle", "looping")
        Scenes.Repeat.TIMES -> tr("${scene.times} fois", "${scene.times} times")
    }

    private fun drawGrid(cv: Canvas, st: Map<Int, Int>) {
        val left = gridLeft; val right = gridRight
        // the rows' names
        for (l in 0 until Scenes.LANES) {
            val y = laneTop(l)
            text(cv, "${l + 1}", paddingLeft + 16f * d, y + laneH / 2f + 5f * d, 12f, MUTED, true)
        }
        // the ground and the bar lines
        r.set(left, gridTop + rulerH, right, gridBot)
        p.color = 0xFF1A1D22.toInt(); cv.drawRoundRect(r, 8f * d, 8f * d, p)
        cv.save(); cv.clipRect(left, gridTop, right, gridBot)
        val first = floor(scrollBars).toInt()
        var b = first
        while (xOfBar(b.toFloat()) < right) {
            val bx = xOfBar(b.toFloat())
            p.color = if (b % 4 == 0) EDGE else LINE; p.strokeWidth = 1f * d
            cv.drawLine(bx, gridTop + rulerH, bx, gridBot, p)
            if (b >= 0) text(cv, "${b + 1}", bx + barW / 2f - 4f * d, gridTop + 16f * d, 11f, if (b % 4 == 0) TEXT else MUTED)
            b++
        }
        for (l in 1 until Scenes.LANES) { p.color = 0xFF20232A.toInt(); cv.drawLine(left, laneTop(l), right, laneTop(l), p) }
        // the scene's end
        val len = Scenes.length(scene, st)
        if (len > 0) { p.color = 0x66F2A93B; val ex = xOfBar(len.toFloat()); cv.drawRect(ex - 1f * d, gridTop + rulerH, ex + 1f * d, gridBot, p) }
        // the blocks
        for (c in scene.clips) {
            val s0 = st[c.id] ?: 0
            val bx = xOfBar(s0.toFloat()) + 2f * d
            val ex = xOfBar((s0 + c.length).toFloat()) - 2f * d
            val y = laneTop(c.lane) + 3f * d
            r.set(bx, y, ex, y + laneH - 6f * d)
            val whole = RectF(r)
            // its suite: each part in its family's colour, its name and effect on it; the passes marked
            val ps = c.partStarts()
            cv.save(); cv.clipRect(whole)
            for ((k, part) in c.parts.withIndex()) {
                val px0 = xOfBar((s0 + ps[k]).toFloat()) + (if (k == 0) 2f * d else 0f)
                val px1 = xOfBar((s0 + ps[k] + part.length).toFloat()) - (if (k == c.parts.size - 1) 2f * d else 0f)
                r.set(px0, whole.top, px1, whole.bottom)
                p.color = SoundBank.byFolder(part.family)?.color ?: 0xFFC7C2B8.toInt()
                cv.drawRoundRect(r, 8f * d, 8f * d, p)
                if (k > 0) { p.color = BG; cv.drawRect(px0 - 1f * d, whole.top, px0 + 1f * d, whole.bottom, p) }
                if (part.repeats > 1) for (n in 1 until part.repeats) {
                    val qx = xOfBar((s0 + ps[k] + n * part.bars).toFloat()); p.color = 0x55000000
                    cv.drawRect(qx - 0.75f * d, whole.top + 6f * d, qx + 0.75f * d, whole.bottom - 6f * d, p)
                }
                val avail = r.width() - 12f * d
                val title = if (c.parts.size == 1) c.name else part.name
                if (avail > 10f * d) {
                    text(cv, title, r.left + 6f * d, r.centerY() + (if (laneH > 40f * d) -2f else 4f) * d, 12f, BG, true, avail)
                    if (laneH > 40f * d) {
                        val sub = listOfNotNull(part.fx, if (k == 0 && c.link.anchor != Scenes.Anchor.SCENE) "⟵ " + (scene.clip(c.link.to)?.name ?: "") else null).joinToString(" · ")
                        if (sub.isNotEmpty()) text(cv, sub, r.left + 6f * d, r.centerY() + 13f * d, 10f, 0xCC14161A.toInt(), false, avail)
                    }
                }
            }
            cv.restore()
            r.set(whole)
            if (c.id == selected) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = TEXT
                cv.drawRoundRect(r, 8f * d, 8f * d, p); p.style = Paint.Style.FILL
                // the handle to make it longer
                p.color = TEXT; r.set(ex - 5f * d, y + laneH * 0.3f, ex - 2f * d, y + laneH * 0.7f - 6f * d); cv.drawRoundRect(r, 2f * d, 2f * d, p)
            }
        }
        // the player's place
        if (playBar >= 0f) { p.color = ACCENT; val px = xOfBar(playBar); cv.drawRect(px - 1f * d, gridTop, px + 1f * d, gridBot, p) }
        cv.restore()
        if (scene.clips.isEmpty()) {
            r.set(left, laneTop(0) + 3f * d, right, laneTop(1) - 3f * d)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0xFF4A5160.toInt()
            cv.drawRoundRect(r, 8f * d, 8f * d, p); p.style = Paint.Style.FILL
            center(cv, tr("Toucher une case pour poser une boucle", "Touch a cell to put a loop there"), r, 12f, MUTED)
        }
    }

    private fun drawCard(cv: Canvas, st: Map<Int, Int>) {
        val pl = paddingLeft.toFloat(); val pr = width - paddingRight.toFloat(); val g = 16f * d
        r.set(pl + g, cardTop, pr - g, cardTop + 114f * d)
        p.color = PANEL; cv.drawRoundRect(r, 14f * d, 14f * d, p)
        val c = scene.clip(selected)
        if (c == null) {
            text(cv, tr("Aucune boucle choisie", "No loop chosen"), r.left + 14f * d, r.top + 28f * d, 14f, TEXT, true)
            if (mode == 1) {
                text(cv, tr("Touche une carte pour la choisir ; tire-la sur une autre", "Touch a card to choose it; drag it onto another"), r.left + 14f * d, r.top + 54f * d, 12f, MUTED)
                text(cv, tr("pour la lier (elle démarrera avec elle ou à sa fin).", "to link them (it starts with it or when it ends)."), r.left + 14f * d, r.top + 72f * d, 12f, MUTED)
            } else {
                text(cv, tr("Touche un bloc pour le choisir, glisse-le pour le déplacer,", "Touch a block to choose it, drag it to move it,"), r.left + 14f * d, r.top + 54f * d, 12f, MUTED)
                text(cv, tr("tire son bord droit pour changer sa durée.", "pull its right edge to change its length."), r.left + 14f * d, r.top + 72f * d, 12f, MUTED)
            }
            return
        }
        p.color = colorOf(c); r.set(pl + g + 14f * d, cardTop + 16f * d, pl + g + 26f * d, cardTop + 28f * d); cv.drawRoundRect(r, 3f * d, 3f * d, p)
        val s0 = st[c.id] ?: 0
        val head = c.name + " · " + if (c.length == 1) tr("mesure ${s0 + 1}", "bar ${s0 + 1}") else tr("mesures ${s0 + 1} à ${s0 + c.length}", "bars ${s0 + 1} to ${s0 + c.length}")
        text(cv, head, pl + g + 34f * d, cardTop + 27f * d, 14f, TEXT, true, pr - pl - 2 * g - 48f * d)
        val fxs = c.parts.mapNotNull { it.fx }.distinct()
        val sub = Scenes.label(scene, c) + (if (c.parts.size > 1) " · " + tr("${c.parts.size} morceaux", "${c.parts.size} parts") else "") +
            (if (fxs.isNotEmpty()) " · " + fxs.joinToString(", ") else "")
        text(cv, sub, pl + g + 14f * d, cardTop + 50f * d, 12f, MUTED, false, pr - pl - 2 * g - 28f * d)
        button(cv, linkR, "link", 18f)
        button(cv, fxR, "fx", 18f)
        button(cv, volR, "volume", 18f)
        button(cv, lenR, "length", 18f)
        button(cv, openR, "sheet", 18f)
        button(cv, delR, "trash", 18f, 0xFFE5617D.toInt())
    }

    private fun button(cv: Canvas, rr: RectF, t: String, size: Float, color: Int = TEXT) {
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = EDGE
        cv.drawRoundRect(rr, 10f * d, 10f * d, p); p.style = Paint.Style.FILL
        if (t in ICONS) icon(cv, rr, t, color) else center(cv, t, rr, size, color)
    }

    private val ICONS = setOf("back", "repeat", "after", "switch", "tempo", "more", "link", "fx", "volume", "length", "sheet", "trash")

    /** a drawn icon (24-unit grid, 20 dp) in the middle of [rr] */
    private fun icon(cv: Canvas, rr: RectF, name: String, color: Int) {
        val u = 20f * d / 24f
        cv.save(); cv.translate(rr.centerX() - 12f * u, rr.centerY() - 12f * u); cv.scale(u, u)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.color = color
        fun line(vararg v: Float) { val q = Path(); q.moveTo(v[0], v[1]); var i = 2; while (i < v.size) { q.lineTo(v[i], v[i + 1]); i += 2 }; cv.drawPath(q, p) }
        fun shut(vararg v: Float) { val q = Path(); q.moveTo(v[0], v[1]); var i = 2; while (i < v.size) { q.lineTo(v[i], v[i + 1]); i += 2 }; q.close(); cv.drawPath(q, p) }
        when (name) {
            "back" -> line(15f, 5f, 8f, 12f, 15f, 19f)
            "repeat" -> {
                line(17f, 2f, 21f, 6f, 17f, 10f); val a = Path(); a.moveTo(3f, 11f); a.lineTo(3f, 10f); a.quadTo(3f, 6f, 7f, 6f); a.lineTo(21f, 6f); cv.drawPath(a, p)
                line(7f, 22f, 3f, 18f, 7f, 14f); val b = Path(); b.moveTo(21f, 13f); b.lineTo(21f, 14f); b.quadTo(21f, 18f, 17f, 18f); b.lineTo(3f, 18f); cv.drawPath(b, p)
            }
            "after" -> { shut(5f, 4f, 15f, 12f, 5f, 20f); line(19f, 5f, 19f, 19f) }
            "switch" -> { line(16f, 3f, 20f, 7f, 16f, 11f); line(20f, 7f, 4f, 7f); line(8f, 21f, 4f, 17f, 8f, 13f); line(4f, 17f, 20f, 17f) }
            "tempo" -> { shut(12f, 2f, 5f, 22f, 19f, 22f); line(12f, 17f, 16f, 8f) }
            "more" -> { p.style = Paint.Style.FILL; for (x in floatArrayOf(5f, 12f, 19f)) cv.drawCircle(x, 12f, 1.8f, p) }
            "link" -> {
                cv.save(); cv.rotate(-45f, 12f, 12f)
                cv.drawRoundRect(RectF(1f, 8.5f, 13f, 15.5f), 3.5f, 3.5f, p); cv.drawRoundRect(RectF(11f, 8.5f, 23f, 15.5f), 3.5f, 3.5f, p)
                cv.restore()
            }
            "fx" -> {
                line(4f, 21f, 4f, 14f); line(4f, 10f, 4f, 3f); line(12f, 21f, 12f, 12f); line(12f, 8f, 12f, 3f); line(20f, 21f, 20f, 16f); line(20f, 12f, 20f, 3f)
                line(1f, 14f, 7f, 14f); line(9f, 8f, 15f, 8f); line(17f, 16f, 23f, 16f)
            }
            "volume" -> {
                shut(11f, 5f, 6f, 9f, 2f, 9f, 2f, 15f, 6f, 15f, 11f, 19f)
                cv.drawArc(RectF(6f, 7f, 18f, 17f), -50f, 100f, false, p); cv.drawArc(RectF(2f, 3f, 22f, 21f), -50f, 100f, false, p)
            }
            "length" -> { cv.drawCircle(12f, 13f, 8f, p); line(12f, 9f, 12f, 13f, 14f, 15f); line(9f, 2f, 15f, 2f) }
            "sheet" -> {
                val a = Path(); a.moveTo(14f, 2f); a.lineTo(6f, 2f); a.quadTo(4f, 2f, 4f, 4f); a.lineTo(4f, 20f); a.quadTo(4f, 22f, 6f, 22f)
                a.lineTo(18f, 22f); a.quadTo(20f, 22f, 20f, 20f); a.lineTo(20f, 8f); a.close(); cv.drawPath(a, p); line(14f, 2f, 14f, 8f, 20f, 8f)
            }
            "trash" -> {
                line(3f, 6f, 21f, 6f)
                val a = Path(); a.moveTo(19f, 6f); a.lineTo(18f, 20f); a.quadTo(18f, 22f, 16f, 22f); a.lineTo(8f, 22f); a.quadTo(6f, 22f, 6f, 20f); a.lineTo(5f, 6f); cv.drawPath(a, p)
                line(10f, 11f, 10f, 17f); line(14f, 11f, 14f, 17f)
            }
        }
        cv.restore(); p.style = Paint.Style.FILL; p.strokeCap = Paint.Cap.BUTT; p.strokeJoin = Paint.Join.MITER; p.strokeWidth = 1f * d
    }

    private fun center(cv: Canvas, t: String, rr: RectF, size: Float, color: Int, b: Boolean = false) {
        p.textSize = size * d; p.typeface = if (b) bold else Typeface.DEFAULT; p.color = color; p.textAlign = Paint.Align.CENTER
        cv.drawText(t, rr.centerX(), rr.centerY() + size * d * 0.35f, p)
        p.textAlign = Paint.Align.LEFT
    }

    private fun text(cv: Canvas, t: String, x: Float, y: Float, size: Float, color: Int, b: Boolean = false, max: Float = 0f) {
        p.textSize = size * d; p.typeface = if (b) bold else Typeface.DEFAULT; p.color = color; p.textAlign = Paint.Align.LEFT
        var s = t
        if (max > 0f && p.measureText(s) > max) {
            while (s.isNotEmpty() && p.measureText("$s…") > max) s = s.dropLast(1)
            s = if (s.isEmpty()) "" else "$s…"
        }
        cv.drawText(s, x, y, p)
    }

    // ------------------------------------------------------------------ the flow chart (Scenes.graph: the same links)

    private val cards = HashMap<Int, RectF>()
    private val startR = RectF()
    private val plusR = RectF()
    private var flowX = 0f; private var flowY = 0f       // its scroll (px)
    private var linkFrom = -1; private var linkX = 0f; private var linkY = 0f
    private val cardW get() = 150f * d
    private val cardH get() = 64f * d
    private val rowGap get() = 52f * d

    private fun layoutFlow() {
        cards.clear()
        val (nodes, _) = Scenes.graph(scene)
        val left = paddingLeft + 16f * d; val right = width - paddingRight - 16f * d
        val cx = (left + right) / 2f
        startR.set(cx - 50f * d - flowX, gridTop + 8f * d - flowY, cx + 50f * d - flowX, gridTop + 40f * d - flowY)
        val byLevel = nodes.groupBy { it.level }
        var bottom = startR.bottom
        for ((lv, ns) in byLevel) {
            val y = startR.bottom + rowGap + lv * (cardH + rowGap)
            val wAll = ns.size * cardW + (ns.size - 1) * 14f * d
            var x = cx - wAll / 2f - flowX
            for (nd in ns.sortedBy { it.column }) {
                cards[nd.id] = RectF(x, y, x + cardW, y + cardH)
                x += cardW + 14f * d
                bottom = maxOf(bottom, y + cardH)
            }
        }
        plusR.set(cx - 70f * d - flowX, bottom + 24f * d, cx + 70f * d - flowX, bottom + 60f * d)
    }

    private fun drawFlow(cv: Canvas, st: Map<Int, Int>) {
        layoutFlow()
        val left = paddingLeft + 16f * d; val right = width - paddingRight - 16f * d
        cv.save(); cv.clipRect(left, gridTop, right, gridBot)
        // the scene's start
        p.color = TEXT; cv.drawRoundRect(startR, 16f * d, 16f * d, p)
        center(cv, tr("Début", "Start"), startR, 13f, BG, true)
        // the arrows, their words on them
        val (_, edges) = Scenes.graph(scene)
        p.strokeWidth = 2f * d
        for (e in edges) {
            val to = cards[e.to] ?: continue
            val from = if (e.from < 0) startR else cards[e.from] ?: continue
            val c = scene.clip(e.to) ?: continue
            val end = c.link.anchor == Scenes.Anchor.END
            val x0 = from.centerX(); val y0 = from.bottom
            val x1 = to.centerX(); val y1 = to.top
            val my = y1 - rowGap / 2f
            p.color = 0xFF4A5160.toInt(); p.style = Paint.Style.STROKE
            val path = android.graphics.Path()
            path.moveTo(x0, y0); path.lineTo(x0, my); path.lineTo(x1, my); path.lineTo(x1, y1 - 6f * d)
            if (!end && e.from >= 0) p.pathEffect = android.graphics.DashPathEffect(floatArrayOf(6f * d, 5f * d), 0f)
            cv.drawPath(path, p)
            p.pathEffect = null; p.style = Paint.Style.FILL; p.color = MUTED
            val head = android.graphics.Path(); head.moveTo(x1 - 5f * d, y1 - 8f * d); head.lineTo(x1 + 5f * d, y1 - 8f * d); head.lineTo(x1, y1); head.close()
            cv.drawPath(head, p)
            // the words, on a pill over the arrow
            p.textSize = 11f * d; p.typeface = Typeface.DEFAULT
            val w = p.measureText(e.label) + 14f * d
            r.set(x1 - w / 2f, my - 10f * d, x1 + w / 2f, my + 10f * d)
            p.color = BG; cv.drawRoundRect(r, 10f * d, 10f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = if (e.from < 0) EDGE else ACCENT
            cv.drawRoundRect(r, 10f * d, 10f * d, p); p.style = Paint.Style.FILL
            center(cv, e.label, r, 11f, if (e.from < 0) MUTED else ACCENT)
        }
        // the cards
        for (c in scene.clips) {
            val cr = cards[c.id] ?: continue
            p.color = PANEL; cv.drawRoundRect(cr, 12f * d, 12f * d, p)
            // its suite, as small coloured bars along the top
            val ps = c.partStarts()
            for ((k, part) in c.parts.withIndex()) {
                val a = cr.left + 10f * d + (cr.width() - 20f * d) * ps[k] / c.length
                val b = cr.left + 10f * d + (cr.width() - 20f * d) * (ps[k] + part.length) / c.length
                p.color = SoundBank.byFolder(part.family)?.color ?: 0xFFC7C2B8.toInt()
                r.set(a + 1f * d, cr.top + 8f * d, b - 1f * d, cr.top + 13f * d); cv.drawRoundRect(r, 2f * d, 2f * d, p)
            }
            text(cv, c.name, cr.left + 10f * d, cr.top + 32f * d, 13f, TEXT, true, cr.width() - 20f * d)
            val s0 = st[c.id] ?: 0
            val fxs = c.parts.mapNotNull { it.fx }.distinct()
            val sub = tr("mes. ${s0 + 1} · ${c.length} mes.", "bar ${s0 + 1} · ${c.length} bars") + if (fxs.isNotEmpty()) " · " + fxs.joinToString(", ") else ""
            text(cv, sub, cr.left + 10f * d, cr.top + 50f * d, 11f, MUTED, false, cr.width() - 20f * d)
            val live = playBar >= 0f && playBar >= s0 && playBar < s0 + c.length
            if (c.id == selected || live) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.color = if (c.id == selected) TEXT else ACCENT
                cv.drawRoundRect(cr, 12f * d, 12f * d, p); p.style = Paint.Style.FILL
            }
        }
        // a link being drawn
        if (linkFrom >= 0) cards[linkFrom]?.let { a ->
            p.color = ACCENT; p.strokeWidth = 2.5f * d
            cv.drawLine(a.centerX(), a.centerY(), linkX, linkY, p)
            cv.drawCircle(linkX, linkY, 6f * d, p)
        }
        // "+": a loop added (after the card chosen)
        p.style = Paint.Style.STROKE; p.strokeWidth = 1f * d; p.color = 0xFF4A5160.toInt()
        cv.drawRoundRect(plusR, 18f * d, 18f * d, p); p.style = Paint.Style.FILL
        center(cv, if (selected >= 0) tr("+ Boucle après", "+ Loop after") else tr("+ Ajouter une boucle", "+ Add a loop"), plusR, 12f, MUTED)
        cv.restore()
    }

    private fun cardAt(x: Float, y: Float): Int {
        if (y < gridTop || y > gridBot) return -1
        return cards.entries.firstOrNull { it.value.contains(x, y) }?.key ?: -1
    }

    // ------------------------------------------------------------------ touch

    private enum class Drag { NONE, PENDING, MOVE, RESIZE, SCROLL, LINK, FLOWSCROLL }
    private var flow0X = 0f; private var flow0Y = 0f
    private var drag = Drag.NONE
    private var downX = 0f; private var downY = 0f
    private var grabId = -1
    private var grabBars = 0f            // where on the block the finger took it (bars from its start)
    private var scroll0 = 0f
    private var moved = false

    private fun clipAt(x: Float, y: Float): Scenes.Clip? {
        if (y < gridTop + rulerH || y > gridBot || x < gridLeft || x > gridRight) return null
        val lane = laneOfY(y); val bar = barOfX(x)
        val st = Scenes.starts(scene)
        return scene.clips.lastOrNull { it.lane == lane && bar >= (st[it.id] ?: 0) && bar < (st[it.id] ?: 0) + it.length }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x; val y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; moved = false
                drag = Drag.NONE
                if (mode == 1) {
                    val id = cardAt(x, y)
                    if (id >= 0) { grabId = id; drag = Drag.LINK }
                    else if (y >= gridTop && y <= gridBot && !plusR.contains(x, y)) { drag = Drag.FLOWSCROLL; flow0X = flowX; flow0Y = flowY }
                    return true
                }
                val c = clipAt(x, y)
                if (c != null) {
                    val st = Scenes.starts(scene)
                    val ex = xOfBar(((st[c.id] ?: 0) + c.length).toFloat())
                    grabId = c.id
                    grabBars = barOfX(x) - (st[c.id] ?: 0)
                    drag = if (c.id == selected && x > ex - 18f * d) Drag.RESIZE else Drag.PENDING
                } else if (y >= gridTop && y <= gridBot && x >= gridLeft) {
                    drag = Drag.SCROLL; scroll0 = scrollBars; grabId = -1
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(x - downX) > 8f * d || abs(y - downY) > 8f * d) moved = true
                if (!moved) return true
                when (drag) {
                    Drag.PENDING -> { drag = Drag.MOVE; selected = grabId; parent?.requestDisallowInterceptTouchEvent(true) }
                    Drag.MOVE -> {
                        val bar = (barOfX(x) - grabBars).roundToInt().coerceAtLeast(0)
                        val lane = laneOfY(y).coerceIn(0, Scenes.LANES - 1)
                        Scenes.moveTo(scene, grabId, bar, lane)
                        invalidate()
                    }
                    Drag.RESIZE -> {
                        val c = scene.clip(grabId) ?: return true
                        val s0 = Scenes.starts(scene)[c.id] ?: 0
                        val len = (barOfX(x) - s0).roundToInt().coerceAtLeast(1)
                        Scenes.resize(scene, c.id, len)
                        invalidate()
                    }
                    Drag.SCROLL -> { scrollBars = (scroll0 - (x - downX) / barW).coerceIn(0f, 512f); invalidate() }
                    Drag.LINK -> { linkFrom = grabId; linkX = x; linkY = y; parent?.requestDisallowInterceptTouchEvent(true); invalidate() }
                    Drag.FLOWSCROLL -> { flowX = (flow0X - (x - downX)).coerceIn(-2000f * d, 2000f * d); flowY = (flow0Y - (y - downY)).coerceIn(0f, 4000f * d); invalidate() }
                    else -> {}
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val wasDrag = drag
                drag = Drag.NONE
                if (wasDrag == Drag.LINK && linkFrom >= 0) {
                    val from = linkFrom; linkFrom = -1; invalidate()
                    val to = cardAt(x, y)
                    if (moved && to >= 0 && to != from) { selected = from; onLinkDrop?.invoke(from, to) }
                    if (moved) return true
                }
                linkFrom = -1
                if (moved) { if (wasDrag == Drag.MOVE || wasDrag == Drag.RESIZE) onChanged?.invoke(); return true }
                tap(x, y)
                return true
            }
            MotionEvent.ACTION_CANCEL -> { drag = Drag.NONE; linkFrom = -1; invalidate(); if (moved) onChanged?.invoke(); return true }
        }
        return true
    }

    private fun tap(x: Float, y: Float) {
        when {
            backR.contains(x, y) -> onBack?.invoke()
            menuR.contains(x, y) -> onSceneMenu?.invoke()
            y < topH && iconR.any { it.contains(x, y) } -> onSceneIcon?.invoke(iconR.indexOfFirst { it.contains(x, y) })
            newR.contains(x, y) -> onNewScene?.invoke()
            playR.contains(x, y) -> onPlay?.invoke()
            y >= tabsY && y <= tabsY + 40f * d -> (0 until 3).firstOrNull { tabR[it].contains(x, y) }?.let { if (it == 2) onTab?.invoke(it) else mode = it }
            y >= cardTop && y < transTop -> {
                val id = selected
                if (id < 0) return
                when {
                    linkR.contains(x, y) -> onLink?.invoke(id)
                    fxR.contains(x, y) -> onFx?.invoke(id)
                    volR.contains(x, y) -> onVolume?.invoke(id)
                    lenR.contains(x, y) -> onLength?.invoke(id)
                    openR.contains(x, y) -> onOpen?.invoke(id)
                    delR.contains(x, y) -> onDelete?.invoke(id)
                }
            }
            else -> {
                chipR.indexOfFirst { it.contains(x, y) }.takeIf { it >= 0 }?.let { onPickScene?.invoke(it); return }
                if (mode == 1) {
                    if (plusR.contains(x, y) && y < gridBot) { onAddAfter?.invoke(selected); return }
                    val id = cardAt(x, y)
                    if (id >= 0) { if (id == selected) onOpen?.invoke(id) else selected = id }
                    else if (y > gridTop && y < gridBot) selected = -1
                    return
                }
                val c = clipAt(x, y)
                if (c != null) { if (c.id == selected) onOpen?.invoke(c.id) else selected = c.id; return }
                if (y > gridTop + rulerH && y < gridBot && x > gridLeft && x < gridRight) {
                    selected = -1
                    onAdd?.invoke(laneOfY(y).coerceIn(0, Scenes.LANES - 1), floor(barOfX(x)).toInt().coerceAtLeast(0))
                }
            }
        }
    }
}
