package app.fm1mix

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.floor

/**
 * Motion recording: the gestures of a pass, played back round and round with the sound.
 *
 * Each track (FxState: 0 TOUT, 1 ÉMU, 2 FM-1, 3-6 the loops) has four patterns, A B C D. A pattern holds lanes, each
 * the moves of one thing over 1, 2, 4 or 8 bars (a bar: 4 beats, 16 steps; kept 6 points a step, 96 a bar, so a
 * gesture stays smooth):
 *  - "x", "y", "down": the finger on the track's pad (its effect);
 *  - "vol0".."vol3": the mixer's faders (emulated, real, master, loops), "eq0".."eq14": its EQ knobs (9-11 the loops' strip, 12-14 the web radio);
 *  - "pot": the emulated FM-1's MASTER; "enc0".."enc5": its encoders (turns: played as turns, and turned back at the
 *    end of each pass, so every pass starts where the first did).
 *
 * REC arms (red): the recording starts on the next bar, lasts the pattern's length, then the pattern plays (green).
 * Recording writes over the pattern ("écraser"), or over only what is moved during the pass ("ajouter par-dessus").
 * A tap on a pattern: it takes over on the next bar (a tap on the one playing: it stops there). While a pattern
 * plays, a finger on the pad or a fader moved takes the hand from it (an option), and lets it go when it lifts.
 *
 * A chain (CHAÎNE): a list of steps, each a pattern played a number of times, forward, backward or back and forth
 * (ping-pong: forward then backward, one repeat). It starts on a bar, each step on the bar its previous one ends, and
 * it goes round for ever or a number of times. It is written first (a draft, shown on the pad) and only plays once
 * launched; a draft written while the chain plays takes over from its next step.
 *
 * The player is a thread of its own (every 5 ms): the finger's lanes go straight to the effects (Native.fxTouch), the
 * rest through [Host] (the mixer, the panel).
 */
object Motion {
    const val TRACKS = 7
    const val PATTERNS = 4
    /** points a beat: 6 a step, 96 a bar */
    const val TPB = 24
    const val TICKS_PER_BAR = 4 * TPB
    val BARS = intArrayOf(1, 2, 4, 8)
    private const val NONE = -2

    interface Host {
        /** the beat now (Native.fxBeat) */
        fun beat(): Double
        /** a lane that is not the pad's (a fader, a knob, MASTER): to apply (from the player's thread) */
        fun apply(id: String, v: Float)
        /** an encoder's turns (from the player's thread) */
        fun encoder(e: Int, clicks: Int)
        /** the patterns changed (to draw again, to keep) */
        fun changed()
    }

    class Lane {
        var t = IntArray(32)
        var v = FloatArray(32)
        var n = 0

        /** a point (ticks kept in order; one tick holds one value, an encoder's turns add up) */
        fun add(tick: Int, value: Float, sum: Boolean) {
            var i = n
            while (i > 0 && t[i - 1] > tick) i--
            if (i > 0 && t[i - 1] == tick) { v[i - 1] = if (sum) v[i - 1] + value else value; return }
            if (n == t.size) { t = t.copyOf(n * 2); v = v.copyOf(n * 2) }
            System.arraycopy(t, i, t, i + 1, n - i)
            System.arraycopy(v, i, v, i + 1, n - i)
            t[i] = tick; v[i] = value; n++
        }

        /** a fader's value at [pos] (ticks): between its points, in a line; before the first, the first */
        fun at(pos: Float): Float {
            if (n == 0) return 0f
            if (pos <= t[0]) return v[0]
            if (pos >= t[n - 1]) return v[n - 1]
            var i = 1
            while (t[i] < pos) i++
            val a = t[i - 1].toFloat(); val b = t[i].toFloat()
            return v[i - 1] + (v[i] - v[i - 1]) * (pos - a) / (b - a)
        }

        /** a switch's value at [pos]: the last point at or before it (before the first: the last one, from the pass before) */
        fun stepAt(pos: Float): Float {
            if (n == 0) return 0f
            var r = v[n - 1]
            for (i in 0 until n) { if (t[i] <= pos) r = v[i] else break }
            return r
        }

        /** the turns of the points in (a, b] */
        fun sumBetween(a: Float, b: Float): Float {
            var s = 0f
            for (i in 0 until n) if (t[i] > a && t[i] <= b) s += v[i]
            return s
        }

        fun total(): Float { var s = 0f; for (i in 0 until n) s += v[i]; return s }

        fun copy(): Lane = Lane().also { it.t = t.copyOf(); it.v = v.copyOf(); it.n = n }

        /** the points up to [ticks] (a pattern made shorter) */
        fun cut(ticks: Int) { while (n > 0 && t[n - 1] >= ticks) n-- }
    }

    class Pattern {
        var bars = 2
        val lanes = LinkedHashMap<String, Lane>()
        fun isEmpty() = lanes.values.all { it.n == 0 }
        fun ticks() = bars * TICKS_PER_BAR
        fun copy() = Pattern().also { p -> p.bars = bars; for ((k, l) in lanes) p.lanes[k] = l.copy() }
    }

    /** a chain's step: pattern [pat], played [times] times, [dir] DIR_* */
    class Step(var pat: Int, var times: Int = 1, var dir: Int = DIR_FWD) {
        fun copy() = Step(pat, times, dir)
    }

    class Track {
        val pats = Array(PATTERNS) { Pattern() }
        // the chain: its steps, how many rounds (0 for ever), playing or waiting for its bar
        val chain = ArrayList<Step>()
        var chainLoops = 0
        var chainOn = false
        var chainQueued = false
        var chainIdx = -1
        var chainRound = 0
        // the step playing, as it was when it started (a draft changes the next ones)
        var stepDir = DIR_FWD
        var stepEnd = 0.0
        /** the chain being written (null: not writing) */
        var draft: ArrayList<Step>? = null
        var draftLoops = 0
        var playing = -1
        var queued = NONE
        /** the beat its pattern started on (a bar) */
        var start = 0.0
        /** the pattern REC writes into, and the length of the next recording */
        var target = 0
        var bars = 2
        var armed = false
        var overdub = false
        var recording = false
        var recStart = 0.0
        val touched = HashSet<String>()
        /** the finger's last state written in this pass (-1 none yet) */
        var recDown = -1
        // the player's
        var lastBeat = Double.NaN
        var lastPos = -1f
        val sent = HashMap<String, Float>()
        var padSent = false
        // the finger on this track's pad now (it takes the hand), and where
        var padHeld = false
        var fingerDown = false
        var fx = 0.5f
        var fy = 0.5f
        // where the pattern's finger is, for the pad to draw it
        @Volatile var px = 0.5f
        @Volatile var py = 0.5f
        @Volatile var pdown = false
    }

    val tracks = Array(TRACKS) { Track() }
    /** a finger (or a fader) takes the hand from a pattern playing */
    @Volatile var takeOver = true
    var host: Host? = null
    private val heldUntil = HashMap<String, Long>()
    private var thread: Thread? = null
    @Volatile private var running = false

    // ------------------------------------------------------------------ states, for the screen

    const val EMPTY = 0
    const val READY = 1
    const val PLAYING = 2
    const val NEXT = 3
    const val RECORDING = 4
    const val ARMED = 5

    const val DIR_FWD = 0
    const val DIR_REV = 1
    const val DIR_PING = 2
    const val MAX_TIMES = 16
    /** a chain's rounds, as CHAÎNE's button cycles them (0: for ever) */
    val LOOPS = intArrayOf(0, 1, 2, 3, 4, 8)

    @Synchronized fun state(t: Int, p: Int): Int {
        val tr = tracks[t]
        return when {
            tr.recording && tr.target == p -> RECORDING
            tr.armed && tr.target == p -> ARMED
            tr.queued == p -> NEXT
            tr.playing == p -> PLAYING
            !tr.pats[p].isEmpty() -> READY
            else -> EMPTY
        }
    }

    /** the track is recording, or waits for its bar to */
    @Synchronized fun recState(t: Int): Int = tracks[t].let { if (it.recording) RECORDING else if (it.armed) ARMED else EMPTY }
    @Synchronized fun hasAny(t: Int) = tracks[t].pats.any { !it.isEmpty() }
    @Synchronized fun isPlaying(t: Int) = tracks[t].playing >= 0
    /** a pattern's moves on the pad's x (or its first lane), as [n] points 0..1, for a small picture */
    @Synchronized fun curve(t: Int, p: Int, n: Int): FloatArray? {
        val pat = tracks[t].pats[p]
        if (pat.isEmpty()) return null
        val l = pat.lanes["x"]?.takeIf { it.n > 0 } ?: pat.lanes.values.firstOrNull { it.n > 0 } ?: return null
        val lo = (0 until l.n).minOf { l.v[it] }; val hi = (0 until l.n).maxOf { l.v[it] }
        val span = if (hi - lo < 1e-6f) 1f else hi - lo
        return FloatArray(n) { k -> ((l.at(k * pat.ticks() / (n - 1f)) - lo) / span).coerceIn(0f, 1f) }
    }

    // ------------------------------------------------------------------ the buttons

    /** a pattern touched: an empty one becomes where REC writes; one with moves plays on the next bar (stops, if it plays) */
    @Synchronized fun tapPattern(t: Int, p: Int) {
        val tr = tracks[t]
        if (tr.recording) return
        if (tr.pats[p].isEmpty()) { tr.target = p; tr.armed = false }
        else { tr.queued = if (tr.playing == p && tr.queued == NONE) -1 else p; tr.chainQueued = false }
        host?.changed()
    }

    /** REC: arms (records from the next bar, into the track's chosen pattern); again: disarms, or stops a recording there */
    @Synchronized fun tapRec(t: Int, overdub: Boolean = false) {
        val tr = tracks[t]
        when {
            tr.recording -> finishRecording(tr, tr.recStart + tr.pats[tr.target].bars * 4.0)
            tr.armed -> tr.armed = false
            else -> { tr.armed = true; tr.overdub = overdub && !tr.pats[tr.target].isEmpty() }
        }
        host?.changed()
    }

    /** REC into pattern [p]: over it ([overdub] false) or over only what moves */
    @Synchronized fun recordInto(t: Int, p: Int, overdub: Boolean) {
        val tr = tracks[t]
        if (tr.recording) return
        tr.target = p
        if (!overdub) tr.bars = tr.pats[p].bars.takeIf { !tr.pats[p].isEmpty() } ?: tr.bars
        tr.armed = true
        tr.overdub = overdub && !tr.pats[p].isEmpty()
        host?.changed()
    }

    @Synchronized fun cycleBars(t: Int) {
        val tr = tracks[t]
        tr.bars = BARS[(BARS.indexOf(tr.bars) + 1).mod(BARS.size)]
        host?.changed()
    }

    @Synchronized fun setLength(t: Int, p: Int, bars: Int) {
        val pat = tracks[t].pats[p]
        pat.bars = bars
        for (l in pat.lanes.values) l.cut(pat.ticks())
        if (pat.isEmpty() || tracks[t].target == p) tracks[t].bars = bars
        host?.changed()
    }

    @Synchronized fun stop(t: Int) { val tr = tracks[t]; if (tr.playing >= 0) tr.queued = -1; host?.changed() }

    @Synchronized fun stopAll() {
        for (tr in tracks) { if (tr.playing >= 0) tr.queued = -1; tr.armed = false; tr.chainQueued = false }
        host?.changed()
    }

    @Synchronized fun erase(t: Int, p: Int) {
        val tr = tracks[t]
        if (tr.recording && tr.target == p) return
        if (tr.playing == p) { releasePad(t, tr); tr.playing = -1; tr.queued = NONE; tr.chainOn = false }
        tr.pats[p] = Pattern().also { it.bars = tr.pats[p].bars }
        host?.changed()
    }

    @Synchronized fun copy(fromT: Int, fromP: Int, toT: Int, toP: Int) {
        if (fromT == toT && fromP == toP) return
        val dst = tracks[toT]
        if (dst.recording && dst.target == toP) return
        val c = tracks[fromT].pats[fromP].copy()
        // (the pad's lanes go with it: they drive the other track's effect there)
        dst.pats[toP] = c
        host?.changed()
    }

    // ------------------------------------------------------------------ a drawn curve (DrawnCurve.kt, CurveDrawView.kt)

    /**
     * Pattern [p] of track [t] becomes a drawn curve: over [bars] bars, the pad's [axis] ("x" or "y") follows the points
     * ([ticks], [vals]: in lines between them), the other axis stays at [other], and the finger is down all along (the
     * effect plays the whole pass). Refused while REC writes there. It plays, and chains, as a recorded gesture does.
     */
    @Synchronized fun setDrawn(t: Int, p: Int, bars: Int, axis: String, ticks: IntArray, vals: FloatArray, other: Float): Boolean {
        val tr = tracks[t]
        if (tr.recording && tr.target == p) return false
        val pat = Pattern().also { it.bars = bars.coerceIn(1, 8) }
        val main = Lane()
        for (i in ticks.indices) if (ticks[i] in 0 until pat.ticks()) main.add(ticks[i], vals[i].coerceIn(0f, 1f), false)
        val o = Lane().also { it.add(0, other.coerceIn(0f, 1f), false) }
        val dn = Lane().also { it.add(0, 1f, false) }
        pat.lanes[if (axis == "x") "x" else "y"] = main
        pat.lanes[if (axis == "x") "y" else "x"] = o
        pat.lanes["down"] = dn
        tr.pats[p] = pat
        if (tr.playing == p) { tr.lastPos = -1f; tr.sent.clear() }
        host?.changed()
        return true
    }

    /** pattern [p]'s lane [axis] as one value a tick, and its bars (null: empty, or no such lane) */
    @Synchronized fun laneTicks(t: Int, p: Int, axis: String): Pair<Int, FloatArray>? {
        val pat = tracks[t].pats[p]
        val l = pat.lanes[axis]?.takeIf { it.n > 0 } ?: return null
        return Pair(pat.bars, FloatArray(pat.ticks()) { l.at(it.toFloat()) })
    }

    // ------------------------------------------------------------------ the chain (CHAÎNE)

    @Synchronized fun chainEditing(t: Int) = tracks[t].draft != null
    @Synchronized fun chainPlaying(t: Int) = tracks[t].chainOn
    @Synchronized fun chainWaiting(t: Int) = tracks[t].chainQueued
    @Synchronized fun hasChain(t: Int) = tracks[t].chain.isNotEmpty()
    /** what to show: the draft while writing, else the chain; and the step playing (-1 none) */
    @Synchronized fun chainShown(t: Int): Triple<List<Step>, Int, Int> {
        val tr = tracks[t]
        val d = tr.draft
        return if (d != null) Triple(d.map { it.copy() }, tr.draftLoops, if (tr.chainOn) tr.chainIdx else -1)
        else Triple(tr.chain.map { it.copy() }, tr.chainLoops, if (tr.chainOn) tr.chainIdx else -1)
    }
    @Synchronized fun chainRoundShown(t: Int) = tracks[t].chainRound

    /** CHAÎNE: writing starts (from the chain there is); again: the draft is dropped */
    @Synchronized fun chainEdit(t: Int) {
        val tr = tracks[t]
        if (tr.draft != null) tr.draft = null
        else { tr.draft = ArrayList(tr.chain.map { it.copy() }); tr.draftLoops = tr.chainLoops }
        host?.changed()
    }

    /** writing: a pattern touched is a step (the same one again: one more time); an empty pattern is not taken */
    @Synchronized fun chainAdd(t: Int, p: Int): Boolean {
        val tr = tracks[t]
        val d = tr.draft ?: return false
        if (tr.pats[p].isEmpty()) return false
        val last = d.lastOrNull()
        if (last != null && last.pat == p) { if (last.times >= MAX_TIMES) return false; last.times++ }
        else d.add(Step(p))
        host?.changed()
        return true
    }

    /** writing: the last step one time less (gone at none) */
    @Synchronized fun chainBack(t: Int) {
        val d = tracks[t].draft ?: return
        val last = d.lastOrNull() ?: return
        if (last.times > 1) last.times-- else d.removeAt(d.size - 1)
        host?.changed()
    }

    @Synchronized fun chainClear(t: Int) { tracks[t].draft?.clear(); host?.changed() }

    /** writing: step [i]'s way: forward, backward, ping-pong */
    @Synchronized fun chainCycleDir(t: Int, i: Int) {
        val s = tracks[t].draft?.getOrNull(i) ?: return
        s.dir = (s.dir + 1) % 3
        host?.changed()
    }

    /** writing: step [i]'s times, [delta] more or less (1 to MAX_TIMES) */
    @Synchronized fun chainTimes(t: Int, i: Int, delta: Int) {
        val s = tracks[t].draft?.getOrNull(i) ?: return
        s.times = (s.times + delta).coerceIn(1, MAX_TIMES)
        host?.changed()
    }

    /** writing: for ever, once, twice… */
    @Synchronized fun chainCycleLoops(t: Int) {
        val tr = tracks[t]
        if (tr.draft == null) return
        tr.draftLoops = LOOPS[(LOOPS.indexOf(tr.draftLoops) + 1).mod(LOOPS.size)]
        host?.changed()
    }

    /** LANCER: the draft becomes the chain; it plays from the next bar (playing already: from its next step) */
    @Synchronized fun chainLaunch(t: Int) {
        val tr = tracks[t]
        val d = tr.draft ?: return
        tr.chain.clear(); tr.chain.addAll(d)
        tr.chainLoops = tr.draftLoops
        tr.draft = null
        if (tr.chain.isEmpty()) { if (tr.chainOn && tr.playing >= 0) tr.queued = -1; tr.chainQueued = false }
        else if (!tr.chainOn) { tr.chainQueued = true; tr.queued = NONE }
        else if (tr.chainIdx >= tr.chain.size) tr.chainIdx = tr.chain.size - 1
        host?.changed()
    }

    /** the chain stops at the next bar */
    @Synchronized fun chainStop(t: Int) {
        val tr = tracks[t]
        tr.chainQueued = false
        if (tr.chainOn && tr.playing >= 0) tr.queued = -1
        host?.changed()
    }

    // ------------------------------------------------------------------ what the hands do (from the screen)

    /** the finger on track [t]'s pad: recorded when the track records, and it takes the hand from a pattern playing */
    @Synchronized fun pad(t: Int, x: Float, y: Float, down: Boolean) {
        val tr = tracks[t]
        tr.fingerDown = down
        tr.padHeld = down && takeOver
        tr.fx = x; tr.fy = y
        if (!tr.recording) return
        val tick = tickNow(tr) ?: return
        if (down) { put(tr, "x", tick, x, false); put(tr, "y", tick, y, false) }
        val dv = if (down) 1 else 0
        if (dv != tr.recDown) { put(tr, "down", tick, dv.toFloat(), false); tr.recDown = dv }
    }

    /** a fader, a knob or MASTER moved (absolute), or an encoder turned ([id] "enc…": [v] the turns) */
    @Synchronized fun input(id: String, v: Float) {
        if (takeOver) heldUntil[id] = System.currentTimeMillis() + 400
        val tr = tracks.firstOrNull { it.recording } ?: return
        val tick = tickNow(tr) ?: return
        put(tr, id, tick, v, id.startsWith("enc"))
    }

    private fun tickNow(tr: Track): Int? {
        val h = host ?: return null
        val pat = tr.pats[tr.target]
        val pos = ((h.beat() - tr.recStart) * TPB).toInt()
        return if (pos in 0 until pat.ticks()) pos else null
    }

    private fun put(tr: Track, id: String, tick: Int, v: Float, sum: Boolean) {
        val pat = tr.pats[tr.target]
        if (tr.touched.add(id)) {
            // the first move of this lane in the pass: it starts again (over what was there)
            val l = Lane()
            pat.lanes[id] = l
            // (a fader starts the pass where it was: no jump at the pass' start)
            if (!sum && id != "down" && tick > 0) l.add(0, v, false)
        }
        pat.lanes.getOrPut(id) { Lane() }.add(tick, v, sum)
    }

    // ------------------------------------------------------------------ the player

    fun start(h: Host) {
        host = h
        if (running) return
        running = true
        thread = Thread({
            while (running) {
                runCatching { step() }
                try { Thread.sleep(5) } catch (_: InterruptedException) { break }
            }
        }, "motion").apply { priority = Thread.MAX_PRIORITY - 1; isDaemon = true; start() }
    }

    fun stopPlayer() {
        running = false
        thread?.interrupt()
        thread = null
    }

    private fun releasePad(t: Int, tr: Track) {
        if (tr.padSent) { Native.fxTouch(t, tr.px, tr.py, false); tr.padSent = false }
        tr.pdown = false
    }

    private fun finishRecording(tr: Track, end: Double) {
        tr.recording = false
        val pat = tr.pats[tr.target]
        if (!pat.isEmpty()) {
            tr.chainOn = false; tr.chainQueued = false
            tr.playing = tr.target
            tr.start = end
            tr.queued = NONE
            tr.lastPos = -1f
        }
        tr.touched.clear()
    }

    /** the chain's next step, from beat [at] (a bar); past its last, the next round, or the end */
    private fun nextStep(t: Int, tr: Track, at: Double) {
        var i = tr.chainIdx + 1
        var tries = 0
        while (true) {
            if (i >= tr.chain.size) {
                tr.chainRound++
                if (tr.chain.isEmpty() || (tr.chainLoops > 0 && tr.chainRound >= tr.chainLoops)) { endChain(t, tr); return }
                i = 0
            }
            if (!tr.pats[tr.chain[i].pat].isEmpty()) break
            // (an empty pattern is passed over; all of them empty: the end)
            if (++tries > tr.chain.size) { endChain(t, tr); return }
            i++
        }
        val s = tr.chain[i]
        val pat = tr.pats[s.pat]
        releasePad(t, tr)
        tr.chainIdx = i
        tr.stepDir = s.dir
        tr.stepEnd = at + pat.bars * 4.0 * s.times * (if (s.dir == DIR_PING) 2 else 1)
        tr.playing = s.pat
        tr.start = at
        tr.lastPos = -1f
        tr.sent.clear()
    }

    private fun endChain(t: Int, tr: Track) {
        releasePad(t, tr)
        tr.chainOn = false
        tr.playing = -1
        tr.chainIdx = -1
    }

    /** where a pattern of [len] ticks is, [e] ticks after its start, played [dir] */
    private fun posOf(e: Double, len: Float, dir: Int): Float = when (dir) {
        DIR_REV -> { val r = (e % len).toFloat().let { if (it < 0) it + len else it }; len - r }
        DIR_PING -> { val r = (e % (2.0 * len)).toFloat().let { if (it < 0) it + 2 * len else it }; if (r < len) r else 2 * len - r }
        else -> (e % len).toFloat().let { if (it < 0) it + len else it }
    }

    @Synchronized private fun step() {
        val h = host ?: return
        val beat = h.beat()
        val now = System.currentTimeMillis()
        var changed = false
        for (t in 0 until TRACKS) {
            val tr = tracks[t]
            val last = tr.lastBeat
            tr.lastBeat = beat
            if (last.isNaN()) continue
            if (beat < last - 0.5) {
                // the clock started again (the FM-1's Start): the patterns from its first bar
                tr.start = 0.0; tr.lastPos = -1f
                if (tr.recording) tr.recStart = 0.0
                if (tr.chainOn) { tr.chainIdx = -1; tr.chainRound = 0; nextStep(t, tr, 0.0) }
                continue
            }
            val bar = floor(beat / 4.0)
            val crossed = bar > floor(last / 4.0)
            if (tr.armed && crossed) {
                tr.armed = false
                tr.recording = true
                tr.recStart = bar * 4.0
                val pat = tr.pats[tr.target]
                if (!tr.overdub) { pat.lanes.clear(); pat.bars = tr.bars }
                tr.touched.clear()
                tr.recDown = -1
                if (tr.playing == tr.target && !tr.overdub) releasePad(t, tr)
                // a finger already on the pad: it is in the pass from its first point
                if (tr.fingerDown) { put(tr, "x", 0, tr.fx, false); put(tr, "y", 0, tr.fy, false); put(tr, "down", 0, 1f, false); tr.recDown = 1 }
                changed = true
            }
            if (tr.recording) {
                val end = tr.recStart + tr.pats[tr.target].bars * 4.0
                if (beat >= end) { finishRecording(tr, end); changed = true }
            }
            if (tr.queued != NONE && crossed) {
                releasePad(t, tr)
                tr.playing = tr.queued
                tr.queued = NONE
                tr.chainOn = false
                tr.start = bar * 4.0
                tr.lastPos = -1f
                tr.sent.clear()
                changed = true
            }
            if (tr.chainQueued && crossed) {
                tr.chainQueued = false
                tr.chainOn = true
                tr.chainIdx = -1
                tr.chainRound = 0
                nextStep(t, tr, bar * 4.0)
                changed = true
            }
            // (each step ends on a bar: the next takes over there; a jump of the clock may pass several)
            var guard = 0
            while (tr.chainOn && beat >= tr.stepEnd && guard++ < 64) { nextStep(t, tr, tr.stepEnd); changed = true }
            if (tr.playing < 0) continue
            if (tr.recording && tr.target == tr.playing && !tr.overdub) continue
            val pat = tr.pats[tr.playing]
            val len = pat.ticks().toFloat()
            val pos = posOf((beat - tr.start) * TPB, len, if (tr.chainOn) tr.stepDir else DIR_FWD)
            var hasPad = false
            var x = tr.px; var y = tr.py; var down = tr.pdown
            for ((id, lane) in pat.lanes) {
                if (lane.n == 0) continue
                // (while recording over it, what is being written is not played)
                if (tr.recording && tr.target == tr.playing && tr.touched.contains(id)) continue
                when {
                    id == "x" -> { hasPad = true; x = lane.at(pos) }
                    id == "y" -> { hasPad = true; y = lane.at(pos) }
                    id == "down" -> { hasPad = true; down = lane.stepAt(pos) > 0.5f }
                    id.startsWith("enc") -> {
                        if (tr.lastPos < 0f || (heldUntil[id] ?: 0) > now) continue
                        // (forward: its turns; backward, or round to the start: turned back)
                        val d = if (pos >= tr.lastPos) lane.sumBetween(tr.lastPos, pos) else -lane.sumBetween(pos, tr.lastPos)
                        val clicks = Math.round(d)
                        if (clicks != 0) h.encoder(id.removePrefix("enc").toIntOrNull() ?: continue, clicks)
                    }
                    else -> {
                        if ((heldUntil[id] ?: 0) > now) continue
                        val v = lane.at(pos)
                        if (tr.sent[id] != v) { tr.sent[id] = v; h.apply(id, v) }
                    }
                }
            }
            tr.px = x; tr.py = y; tr.pdown = down
            if (hasPad && !tr.padHeld) {
                Native.fxTouch(t, x, y, down)
                tr.padSent = down
            }
            tr.lastPos = pos
        }
        if (changed) h.changed()
    }

    // ------------------------------------------------------------------ kept (the app's file, the projects)

    @Synchronized fun toJson(): JSONObject {
        val o = JSONObject().put("version", 1).put("takeOver", takeOver)
        val ts = JSONArray()
        for (tr in tracks) {
            val pats = JSONArray()
            for (p in tr.pats) {
                val lanes = JSONObject()
                for ((id, l) in p.lanes) {
                    if (l.n == 0) continue
                    val a = JSONArray()
                    for (i in 0 until l.n) { a.put(l.t[i]); a.put(Math.round(l.v[i] * 10000) / 10000.0) }
                    lanes.put(id, a)
                }
                pats.put(JSONObject().put("bars", p.bars).put("lanes", lanes))
            }
            val ch = JSONArray()
            for (st in tr.chain) ch.put(JSONArray().put(st.pat).put(st.times).put(st.dir))
            ts.put(JSONObject().put("patterns", pats).put("playing", if (tr.chainOn) -1 else tr.playing).put("bars", tr.bars).put("target", tr.target)
                .put("chain", ch).put("chainLoops", tr.chainLoops).put("chainOn", tr.chainOn || tr.chainQueued))
        }
        return o.put("tracks", ts)
    }

    @Synchronized fun fromJson(o: JSONObject?) {
        for ((t, tr) in tracks.withIndex()) {
            releasePad(t, tr)
            tr.playing = -1; tr.queued = NONE; tr.armed = false; tr.recording = false; tr.lastPos = -1f; tr.sent.clear()
            tr.chain.clear(); tr.chainLoops = 0; tr.chainOn = false; tr.chainQueued = false; tr.chainIdx = -1; tr.draft = null
            for (p in 0 until PATTERNS) tr.pats[p] = Pattern()
        }
        if (o == null) { host?.changed(); return }
        takeOver = o.optBoolean("takeOver", true)
        val ts = o.optJSONArray("tracks") ?: return
        for (t in 0 until minOf(TRACKS, ts.length())) {
            val to = ts.optJSONObject(t) ?: continue
            val tr = tracks[t]
            tr.bars = to.optInt("bars", 2).takeIf { it in BARS } ?: 2
            tr.target = to.optInt("target", 0).coerceIn(0, PATTERNS - 1)
            val pats = to.optJSONArray("patterns") ?: continue
            for (p in 0 until minOf(PATTERNS, pats.length())) {
                val po = pats.optJSONObject(p) ?: continue
                val pat = Pattern().also { it.bars = po.optInt("bars", 2).takeIf { b -> b in BARS } ?: 2 }
                val lanes = po.optJSONObject("lanes")
                lanes?.keys()?.forEach { id ->
                    val a = lanes.optJSONArray(id) ?: return@forEach
                    val l = Lane()
                    var i = 0
                    while (i + 1 < a.length()) { l.add(a.optInt(i), a.optDouble(i + 1).toFloat(), id.startsWith("enc")); i += 2 }
                    pat.lanes[id] = l
                }
                tr.pats[p] = pat
            }
            // the chain
            to.optJSONArray("chain")?.let { a ->
                for (k in 0 until a.length()) {
                    val st = a.optJSONArray(k) ?: continue
                    val pp = st.optInt(0, -1)
                    if (pp in 0 until PATTERNS) tr.chain.add(Step(pp, st.optInt(1, 1).coerceIn(1, MAX_TIMES), st.optInt(2, DIR_FWD).coerceIn(0, 2)))
                }
            }
            tr.chainLoops = to.optInt("chainLoops", 0).takeIf { it in LOOPS } ?: 0
            // (a pattern, or the chain, that played plays again: from the next bar)
            val pl = to.optInt("playing", -1)
            if (to.optBoolean("chainOn", false) && tr.chain.isNotEmpty()) tr.chainQueued = true
            else if (pl in 0 until PATTERNS && !tr.pats[pl].isEmpty()) tr.queued = pl
        }
        host?.changed()
    }
}
