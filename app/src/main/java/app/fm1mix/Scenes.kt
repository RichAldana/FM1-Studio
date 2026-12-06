/*
 * FM1 Mix: scenes (0.73, the model). A scene is one list of clips; the planning and the flow chart are two drawings of
 * it, so what is entered in one is in the other at once.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 *
 * A clip: one row of the planning, a SUITE of parts played one after the other (a full beat, a break, a fill, the
 * beat again; voice loops one after the other to make a phrase). A part: a sound of the bank, `bars` bars, `repeats`
 * times, its volume, and at most one captured pad effect played over the whole part (a clip plays on one track, so one
 * effect at a time: it changes at each part, the last one ringing out). A clip's length is its parts' sum.
 * Where it starts is not stored as a number when it is linked: it is worked out from its LINK:
 *  - from the scene's start, `offset` bars in ("à la mesure N"),
 *  - from another clip's start, `offset` bars after it ("avec" when 0, "après N mesures" else),
 *  - from another clip's end, `offset` bars after it ("à la fin de" when 0).
 * Moving a block in the planning changes its link's offset (its kind and its clip stay); a clip linked to it follows.
 * A link that would make a loop (a clip waiting for itself) is refused. Removing a clip keeps those linked to it
 * where they were, linked to the scene's start from then on.
 * Pure Kotlin (no Android): tools/scene_check runs it on the JVM.
 */
package app.fm1mix

object Scenes {
    const val LANES = 8                      // the planning's rows

    enum class Anchor(val code: String) { SCENE("scene"), START("start"), END("end") }

    /** where a clip starts: [offset] bars after [anchor] of clip [to] (the scene itself for SCENE) */
    data class Link(val anchor: Anchor = Anchor.SCENE, val to: Int = -1, val offset: Int = 0)

    /** how a part's sound is played over its pass */
    enum class Mode(val code: String, val engine: Int) {
        LOOP("loop", 0), ONCE("once", 1), REVERSE("reverse", 2), RANDOM("random", 3), GLITCH("glitch", 4);
        companion object { fun of(c: String?) = values().firstOrNull { it.code == c } ?: LOOP }
    }

    /** one sound of a clip's suite */
    data class Part(
        var sound: String,                   // the sound's address (a bank file); it may be in several parts and clips
        var name: String,
        var bars: Int = 4,                   // a pass's length
        var repeats: Int = 1,                // passes
        var gain: Float = 1f,
        var fx: String? = null,              // a captured pad effect (its id), played over the whole part
        var transpose: Int = 0,              // semitones, the speed unchanged
        var family: String = "",             // the bank family's folder, for its colour ("" : to sort)
        var gesture: String? = null,         // the pad gesture recorded over the part (encodeGesture), null: at rest
        var pan: Float = 0f,                 // -1 left .. 1 right
        var speed: Float = 1f,               // 0.25 .. 4, the pitch unchanged
        var mode: Mode = Mode.LOOP,
        var seed: Int = 1,                   // the draw of the random and glitch modes
        // the envelope (seconds; sustain 0..1): over the whole part, or again at each pass; the release after its end
        var attack: Float = 0f,
        var decay: Float = 0f,
        var sustain: Float = 1f,
        var release: Float = 0f,
        var retrig: Boolean = false,
        // the equaliser: bass (200 Hz), middle (at eqHz), treble (4 kHz), in dB
        var eqLow: Float = 0f,
        var eqMid: Float = 0f,
        var eqHz: Float = 1000f,
        var eqHigh: Float = 0f,
    ) {
        val length get() = bars.coerceAtLeast(1) * repeats.coerceAtLeast(1)
    }

    /** a pad gesture: (beat from the part's start, x 0..1, y 0..1 from the bottom, finger down), in time order */
    data class Pt(val beat: Float, val x: Float, val y: Float, val down: Boolean)

    fun encodeGesture(pts: List<Pt>): String? = if (pts.isEmpty()) null else
        pts.joinToString(";") { "%.3f,%.3f,%.3f,%d".format(java.util.Locale.ROOT, it.beat, it.x, it.y, if (it.down) 1 else 0) }

    fun decodeGesture(s: String?): List<Pt> = s?.split(';')?.mapNotNull { q ->
        val v = q.split(',')
        if (v.size < 4) null else runCatching { Pt(v[0].toFloat(), v[1].toFloat().coerceIn(0f, 1f), v[2].toFloat().coerceIn(0f, 1f), v[3].trim() == "1") }.getOrNull()
    }?.sortedBy { it.beat } ?: emptyList()

    class Clip(
        val id: Int,
        var name: String,
        val parts: MutableList<Part> = mutableListOf(),
        var link: Link = Link(),
        var lane: Int = 0,                   // its row in the planning
        var gain: Float = 1f,                // the whole clip's volume (times each part's)
        var pan: Float = 0f,
    ) {
        val length get() = parts.sumOf { it.length }.coerceAtLeast(1)
        /** the family shown for the clip: its first part's */
        val family get() = parts.firstOrNull()?.family ?: ""
        /** where each part starts, in bars from the clip's start */
        fun partStarts(): IntArray { var at = 0; return IntArray(parts.size) { k -> at.also { at += parts[k].length } } }
    }

    enum class Repeat(val code: String) { ONCE("once"), LOOP("loop"), TIMES("times") }
    enum class After(val code: String) { STOP("stop"), RESTART("restart"), NEXT("next"), GOTO("goto") }
    enum class Switch(val code: String) { BAR("bar"), SCENE_END("end"), NOW("now") }

    class Scene(
        var name: String,
        val clips: MutableList<Clip> = mutableListOf(),
        var bpm: Float = 0f,                 // 0: the app's tempo
        var lengthBars: Int = 0,             // 0: up to the last clip's end
        var repeat: Repeat = Repeat.ONCE,
        var times: Int = 2,                  // for TIMES
        var after: After = After.STOP,
        var gotoScene: Int = -1,             // for GOTO: the scene's index
        var switch: Switch = Switch.BAR,
    ) {
        private var nextId = (clips.maxOfOrNull { it.id } ?: -1) + 1
        fun newId(): Int {
            while (clips.any { it.id == nextId }) nextId++
            return nextId++
        }
        fun clip(id: Int) = clips.firstOrNull { it.id == id }
    }

    // ------------------------------------------------------------------ where each clip is

    /** each clip's first bar (0 = the scene's first), every clip being reachable (links that loop are refused) */
    fun starts(s: Scene): Map<Int, Int> {
        val out = HashMap<Int, Int>()
        val busy = HashSet<Int>()
        fun at(c: Clip): Int {
            out[c.id]?.let { return it }
            if (!busy.add(c.id)) return c.link.offset        // (a loop that slipped in: cut there)
            val l = c.link
            val base = when (l.anchor) {
                Anchor.SCENE -> 0
                Anchor.START -> s.clip(l.to)?.let { at(it) } ?: 0
                Anchor.END -> s.clip(l.to)?.let { at(it) + it.length } ?: 0
            }
            busy.remove(c.id)
            return (base + l.offset.coerceAtLeast(0)).also { out[c.id] = it }
        }
        for (c in s.clips) at(c)
        return out
    }

    /** the bar [c]'s link counts from (where it would start with an offset of 0) */
    fun anchorBar(s: Scene, c: Clip, st: Map<Int, Int> = starts(s)): Int = when (c.link.anchor) {
        Anchor.SCENE -> 0
        Anchor.START -> st[c.link.to] ?: 0
        Anchor.END -> s.clip(c.link.to)?.let { (st[it.id] ?: 0) + it.length } ?: 0
    }

    /** the scene's length in bars: set, or up to the last clip's end */
    fun length(s: Scene, st: Map<Int, Int> = starts(s)): Int =
        if (s.lengthBars > 0) s.lengthBars else s.clips.maxOfOrNull { (st[it.id] ?: 0) + it.length } ?: 0

    /** does [a] wait for [b], directly or through others (so linking [b] to [a] would make a loop)? */
    fun dependsOn(s: Scene, a: Int, b: Int): Boolean {
        var cur = s.clip(a)
        val seen = HashSet<Int>()
        while (cur != null && cur.link.anchor != Anchor.SCENE && seen.add(cur.id)) {
            if (cur.link.to == b) return true
            cur = s.clip(cur.link.to)
        }
        return false
    }

    // ------------------------------------------------------------------ what the screens do

    /** a new clip of one part at bar [bar] of the scene, in the first free row there */
    fun add(s: Scene, sound: String, name: String, bars: Int, bar: Int = 0, family: String = ""): Clip {
        val c = Clip(s.newId(), name, mutableListOf(Part(sound, name, bars.coerceAtLeast(1), family = family)), link = Link(Anchor.SCENE, -1, bar.coerceAtLeast(0)))
        c.lane = freeLane(s, bar.coerceAtLeast(0), c.length, -1)
        s.clips += c
        return c
    }

    /** [id] linked to [to]'s start or end, [offset] bars after it; false (nothing changed) when it would loop */
    fun link(s: Scene, id: Int, anchor: Anchor, to: Int, offset: Int = 0): Boolean {
        val c = s.clip(id) ?: return false
        if (anchor == Anchor.SCENE) { c.link = Link(Anchor.SCENE, -1, offset.coerceAtLeast(0)); settle(s); return true }
        if (to == id || s.clip(to) == null || dependsOn(s, to, id)) return false
        c.link = Link(anchor, to, offset.coerceAtLeast(0))
        settle(s)
        return true
    }

    /** [id] unlinked: it stays where it is, counted from the scene's start */
    fun unlink(s: Scene, id: Int) {
        val c = s.clip(id) ?: return
        c.link = Link(Anchor.SCENE, -1, starts(s)[id] ?: 0)
    }

    /** the planning moves [id]'s block to bar [bar]: its link keeps its kind and clip, its offset changes (not before
     *  what it waits for); the clips linked to it follow. Returns where it is now. */
    fun moveTo(s: Scene, id: Int, bar: Int, lane: Int = -1): Int {
        val c = s.clip(id) ?: return 0
        val st = starts(s)
        val base = anchorBar(s, c, st)
        c.link = c.link.copy(offset = (bar - base).coerceAtLeast(0))
        if (lane in 0 until LANES) c.lane = lane
        settle(s, keep = id)
        return base + c.link.offset
    }

    /** a clip made about [total] bars long by its last part's pass (the clips after its end slide with it) */
    fun resize(s: Scene, id: Int, total: Int) {
        val c = s.clip(id) ?: return
        val last = c.parts.lastOrNull() ?: return
        val before = c.length - last.length
        last.bars = ((total - before) / last.repeats.coerceAtLeast(1)).coerceIn(1, 256)
        settle(s, keep = id)
    }

    // ------------------------------------------------------------------ a clip's suite

    /** [p] added at the end of [id]'s suite (or at [at]) */
    fun addPart(s: Scene, id: Int, p: Part, at: Int = -1) {
        val c = s.clip(id) ?: return
        if (at in 0..c.parts.size) c.parts.add(at, p) else c.parts += p
        settle(s, keep = id)
    }

    /** part [k] of [id] moved [by] places (-1: earlier, +1: later) */
    fun movePart(s: Scene, id: Int, k: Int, by: Int): Boolean {
        val c = s.clip(id) ?: return false
        val to = k + by
        if (k !in c.parts.indices || to !in c.parts.indices) return false
        c.parts.add(to, c.parts.removeAt(k))
        return true
    }

    /** part [k] of [id] once more, right after it */
    fun duplicatePart(s: Scene, id: Int, k: Int) {
        val c = s.clip(id) ?: return
        c.parts.getOrNull(k)?.let { addPart(s, id, it.copy(), k + 1) }
    }

    /** part [k] of [id] removed (a clip keeps its last one: remove the clip instead) */
    fun removePart(s: Scene, id: Int, k: Int): Boolean {
        val c = s.clip(id) ?: return false
        if (c.parts.size <= 1 || k !in c.parts.indices) return false
        c.parts.removeAt(k)
        settle(s, keep = id)
        return true
    }

    /** the same effect on every part of [id] (null: none) */
    fun sameFx(s: Scene, id: Int, fx: String?) { s.clip(id)?.parts?.forEach { it.fx = fx } }

    /** [id] removed; the clips that waited for it keep their place, counted from the scene's start */
    fun remove(s: Scene, id: Int) {
        val st = starts(s)
        for (c in s.clips) if (c.link.anchor != Anchor.SCENE && c.link.to == id) c.link = Link(Anchor.SCENE, -1, st[c.id] ?: 0)
        s.clips.removeAll { it.id == id }
    }

    /** the first row where bars [start, start+len) are free (the clip [except] not counted); the last row when none */
    fun freeLane(s: Scene, start: Int, len: Int, except: Int, st: Map<Int, Int> = starts(s)): Int {
        for (lane in 0 until LANES) {
            val busy = s.clips.any { it.id != except && it.lane == lane && overlap(st[it.id] ?: 0, it.length, start, len) }
            if (!busy) return lane
        }
        return LANES - 1
    }

    /** after a change: a clip over another on its row goes to a free row ([keep], the one just moved, stays, the
     *  others make way for it) */
    fun settle(s: Scene, keep: Int = -1) {
        val st = starts(s)
        val order = s.clips.sortedWith(compareBy({ if (it.id == keep) 0 else 1 }, { st[it.id] ?: 0 }, { it.id }))
        val placed = ArrayList<Clip>()
        for (c in order) {
            val busy = placed.any { it.lane == c.lane && overlap(st[it.id] ?: 0, it.length, st[c.id] ?: 0, c.length) }
            if (busy) {
                c.lane = (0 until LANES).firstOrNull { l -> placed.none { it.lane == l && overlap(st[it.id] ?: 0, it.length, st[c.id] ?: 0, c.length) } } ?: c.lane
            }
            placed += c
        }
    }

    private fun overlap(a: Int, la: Int, b: Int, lb: Int) = a < b + lb && b < a + la

    /** clips sharing a row over the same bars (the planning shows them; the screen offers to move one) */
    fun clashes(s: Scene, st: Map<Int, Int> = starts(s)): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        for (i in s.clips.indices) for (j in i + 1 until s.clips.size) {
            val a = s.clips[i]; val b = s.clips[j]
            if (a.lane == b.lane && overlap(st[a.id] ?: 0, a.length, st[b.id] ?: 0, b.length)) out += a.id to b.id
        }
        return out
    }

    // ------------------------------------------------------------------ the flow chart's drawing

    /** a card of the flow chart: its level (0 = starts with the scene, then one more per link) and its column */
    data class Node(val id: Int, val level: Int, val column: Int)
    data class Edge(val from: Int, val to: Int, val label: String)   // from -1: the scene's start

    /** the cards and arrows of the flow chart, from the same links the planning places blocks by */
    fun graph(s: Scene): Pair<List<Node>, List<Edge>> {
        val level = HashMap<Int, Int>()
        fun lv(c: Clip, depth: Int = 0): Int = level[c.id] ?: run {
            val l = if (c.link.anchor == Anchor.SCENE || depth > s.clips.size) 0 else s.clip(c.link.to)?.let { lv(it, depth + 1) + 1 } ?: 0
            level[c.id] = l; l
        }
        s.clips.forEach { lv(it) }
        val st = starts(s)
        val nodes = s.clips.groupBy { level[it.id] ?: 0 }.flatMap { (l, cs) ->
            cs.sortedWith(compareBy({ st[it.id] ?: 0 }, { it.lane })).mapIndexed { k, c -> Node(c.id, l, k) }
        }.sortedWith(compareBy({ it.level }, { it.column }))
        val edges = s.clips.map { c -> Edge(if (c.link.anchor == Anchor.SCENE) -1 else c.link.to, c.id, label(s, c)) }
        return nodes to edges
    }

    /** a link in words, as the flow chart's arrow and the clip's sheet say it */
    fun label(s: Scene, c: Clip): String {
        val l = c.link
        val other = s.clip(l.to)?.name ?: ""
        val n = l.offset
        return when (l.anchor) {
            Anchor.SCENE -> if (n == 0) tr("au début", "at the start") else tr("à la mesure ${n + 1}", "at bar ${n + 1}")
            Anchor.START -> if (n == 0) tr("avec $other", "with $other") else tr("$n mes. après le début de $other", "$n bars after $other starts")
            Anchor.END -> if (n == 0) tr("à la fin de $other", "when $other ends") else tr("$n mes. après la fin de $other", "$n bars after $other ends")
        }
    }

    // ------------------------------------------------------------------ what the player gets

    /** one part as the player plays it: clip [id]'s part [part], from bar [start], [bars] a pass, [repeats] passes,
     *  on the clip's row [lane] (its track: one effect at a time) */
    data class Play(val id: Int, val part: Int, val lane: Int, val sound: String, val start: Int, val bars: Int, val repeats: Int,
                    val fx: String?, val gain: Float, val pan: Float, val transpose: Int, val gesture: String? = null,
                    val speed: Float = 1f, val mode: Mode = Mode.LOOP, val seed: Int = 1,
                    val env: FloatArray = floatArrayOf(0f, 0f, 1f, 0f), val retrig: Boolean = false, val eq: FloatArray = floatArrayOf(0f, 0f, 1000f, 0f))

    /** the scene, resolved: every part of every clip in the order they start, and the scene's length */
    fun schedule(s: Scene): Pair<List<Play>, Int> {
        val st = starts(s)
        val plays = s.clips.flatMap { c ->
            val ps = c.partStarts()
            c.parts.mapIndexed { k, p ->
                Play(c.id, k, c.lane, p.sound, (st[c.id] ?: 0) + ps[k], p.bars.coerceAtLeast(1), p.repeats.coerceAtLeast(1), p.fx, c.gain * p.gain, (c.pan + p.pan).coerceIn(-1f, 1f), p.transpose, p.gesture, p.speed, p.mode, p.seed,
                    floatArrayOf(p.attack, p.decay, p.sustain, p.release), p.retrig, floatArrayOf(p.eqLow, p.eqMid, p.eqHz, p.eqHigh))
            }
        }.sortedWith(compareBy({ it.start }, { it.id }, { it.part }))
        return plays to length(s, st)
    }

    /** how many times the scene plays before [Scene.after] (0: for ever) */
    fun passes(s: Scene) = when (s.repeat) { Repeat.ONCE -> 1; Repeat.LOOP -> 0; Repeat.TIMES -> s.times.coerceAtLeast(1) }

    // ------------------------------------------------------------------ in the project

    fun toJson(scenes: List<Scene>): String = scenes.joinToString(",", "[", "]") { s ->
        val clips = s.clips.joinToString(",", "[", "]") { c ->
            val parts = c.parts.joinToString(",", "[", "]") { p ->
                "{\"sound\":${Json.quote(p.sound)},\"name\":${Json.quote(p.name)},\"bars\":${p.bars},\"repeats\":${p.repeats},\"gain\":${p.gain}," +
                    (p.fx?.let { "\"fx\":${Json.quote(it)}," } ?: "") + (p.gesture?.let { "\"gesture\":${Json.quote(it)}," } ?: "") +
                    "\"transpose\":${p.transpose},\"pan\":${p.pan},\"speed\":${p.speed},\"mode\":\"${p.mode.code}\",\"seed\":${p.seed},\"env\":[${p.attack},${p.decay},${p.sustain},${p.release}],\"retrig\":${p.retrig},\"eq\":[${p.eqLow},${p.eqMid},${p.eqHz},${p.eqHigh}],\"family\":${Json.quote(p.family)}}"
            }
            "{\"id\":${c.id},\"name\":${Json.quote(c.name)},\"anchor\":\"${c.link.anchor.code}\",\"to\":${c.link.to},\"offset\":${c.link.offset}," +
                "\"lane\":${c.lane},\"gain\":${c.gain},\"pan\":${c.pan},\"parts\":$parts}"
        }
        "{\"name\":${Json.quote(s.name)},\"bpm\":${s.bpm},\"length\":${s.lengthBars},\"repeat\":\"${s.repeat.code}\",\"times\":${s.times}," +
            "\"after\":\"${s.after.code}\",\"goto\":${s.gotoScene},\"switch\":\"${s.switch.code}\",\"clips\":$clips}"
    }

    /** the scenes of a project (an empty list when none or unreadable: an older project) */
    fun fromJson(text: String?): MutableList<Scene> {
        if (text.isNullOrBlank()) return mutableListOf()
        val arr = runCatching { Json.arr(Json.parse(text)) }.getOrNull() ?: return mutableListOf()
        return arr.mapNotNull { Json.obj(it) }.map { m ->
            fun part(p: Map<String, Any?>) = Part(
                sound = Json.str(p, "sound") ?: "",
                name = Json.str(p, "name") ?: "",
                bars = (Json.num(p, "bars")?.toInt() ?: 4).coerceAtLeast(1),
                repeats = (Json.num(p, "repeats")?.toInt() ?: 1).coerceAtLeast(1),
                gain = Json.num(p, "gain")?.toFloat() ?: 1f,
                fx = Json.str(p, "fx"),
                transpose = Json.num(p, "transpose")?.toInt() ?: 0,
                family = Json.str(p, "family") ?: "",
                gesture = Json.str(p, "gesture"),
                pan = (Json.num(p, "pan")?.toFloat() ?: 0f).coerceIn(-1f, 1f),
                speed = (Json.num(p, "speed")?.toFloat() ?: 1f).coerceIn(0.25f, 4f),
                mode = Mode.of(Json.str(p, "mode")),
                seed = Json.num(p, "seed")?.toInt() ?: 1,
            ).also { q ->
                val e = Json.arr(p["env"])?.mapNotNull { (it as? Number)?.toFloat() }
                if (e != null && e.size == 4) { q.attack = e[0].coerceIn(0f, 30f); q.decay = e[1].coerceIn(0f, 30f); q.sustain = e[2].coerceIn(0f, 1f); q.release = e[3].coerceIn(0f, 60f) }
                q.retrig = p["retrig"] == true
                val k = Json.arr(p["eq"])?.mapNotNull { (it as? Number)?.toFloat() }
                if (k != null && k.size == 4) { q.eqLow = k[0].coerceIn(-24f, 24f); q.eqMid = k[1].coerceIn(-24f, 24f); q.eqHz = k[2].coerceIn(80f, 12000f); q.eqHigh = k[3].coerceIn(-24f, 24f) }
            }
            val clips = (Json.arr(m["clips"]) ?: emptyList()).mapNotNull { Json.obj(it) }.map { c ->
                val list = Json.arr(c["parts"])?.mapNotNull { Json.obj(it) }?.map { part(it) }?.toMutableList()
                    // (0.73.0 wrote one sound per clip, its fields on the clip: one part)
                    ?: mutableListOf(part(c).also { it.gain = 1f })
                Clip(
                    id = Json.num(c, "id")?.toInt() ?: 0,
                    name = Json.str(c, "name") ?: "",
                    parts = if (list.isEmpty()) mutableListOf(Part("", "")) else list,
                    link = Link(Anchor.values().firstOrNull { it.code == Json.str(c, "anchor") } ?: Anchor.SCENE,
                        Json.num(c, "to")?.toInt() ?: -1, (Json.num(c, "offset")?.toInt() ?: 0).coerceAtLeast(0)),
                    lane = (Json.num(c, "lane")?.toInt() ?: 0).coerceIn(0, LANES - 1),
                    gain = Json.num(c, "gain")?.toFloat() ?: 1f,
                    pan = Json.num(c, "pan")?.toFloat() ?: 0f,
                )
            }.toMutableList()
            Scene(
                name = Json.str(m, "name") ?: "",
                clips = clips,
                bpm = Json.num(m, "bpm")?.toFloat() ?: 0f,
                lengthBars = Json.num(m, "length")?.toInt() ?: 0,
                repeat = Repeat.values().firstOrNull { it.code == Json.str(m, "repeat") } ?: Repeat.ONCE,
                times = Json.num(m, "times")?.toInt() ?: 2,
                after = After.values().firstOrNull { it.code == Json.str(m, "after") } ?: After.STOP,
                gotoScene = Json.num(m, "goto")?.toInt() ?: -1,
                switch = Switch.values().firstOrNull { it.code == Json.str(m, "switch") } ?: Switch.BAR,
            ).also { sc -> sanitize(sc) }
        }.toMutableList()
    }

    /** links to clips that are gone, or that loop, go back to the scene's start (where they were) */
    private fun sanitize(s: Scene) {
        val ids = s.clips.map { it.id }.toSet()
        for (c in s.clips) if (c.link.anchor != Anchor.SCENE && (c.link.to !in ids || c.link.to == c.id)) c.link = Link(Anchor.SCENE, -1, c.link.offset)
        for (c in s.clips) if (c.link.anchor != Anchor.SCENE && dependsOn(s, c.link.to, c.id)) c.link = Link(Anchor.SCENE, -1, 0)
    }
}
