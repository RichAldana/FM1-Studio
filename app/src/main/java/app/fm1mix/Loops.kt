package app.fm1mix

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * The loop player's four slots as the app keeps them (native/src/loops.rs plays them): the file each came from, how
 * it plays and starts, its volume, and a picture of its wave for the page. Kept in the app's settings and loaded again
 * at the next start (the file read again: the permission to read it is kept with it).
 *
 * WAV only for now (what the app records, and most others: WavStream). A slot holds 30 s at most: a passage of its
 * file ([Slot.from] to [Slot.to], chosen on the passage screen for a longer file).
 */
/** a number of half-passes as it is said: 2 -> "1", 3 -> "1,5", 1 -> "0,5" */
fun halves(h: Int): String = if (h % 2 == 0) "${h / 2}" else "${h / 2},5"

class LoopBank(private val ctx: Context) {
    class Slot {
        var uri: String? = null
        var name = ""
        var seconds = 0f
        var dir = 0            // 0 forward, 1 reverse, 2 ping-pong, 3 random slices, 4 glitch
        var once = false
        var trig = 0           // 0 clock, 1 touch, 2 note, 3 Start, 4 after another slot, 5 level
        var quant = 4          // the clock's step in beats: 1, 4, 8, 16
        var note = -1          // -1: any note
        var after = 0
        var levelDb = -30
        var stop = 1           // 0 at once, 1 at the clock's next step, 2 at the end of the pass
        var volPct = 100
        /** trig 4: starts after this many half-passes of the loop [after] (2 = one pass, 3 = a pass and a half: 0.57.3),
         *  drawn between the two each time it is armed */
        var afterMin = 2
        var afterMax = 2
        /** the envelope, at the start and the stop of a play: attack, decay (ms), the level held (%), release (ms) */
        var atkMs = 2
        var decMs = 0
        var susPct = 100
        var relMs = 5
        /** whose clock and Start/Stop it follows: 0 the app's master, 1 the plugged FM-1, 2 the emulated one */
        var sync = 0
        /** its place: -100 left .. 100 right */
        var panPct = 0
        var wave = FloatArray(0)
        /** the name on its button (an option: empty, its number) */
        var label = ""
        /** what the button shows of it: its first [BUTTON_MAX] characters */
        val short get() = label.take(LoopBank.BUTTON_MAX)
        /** the passage of the file it plays (s), and the file's length */
        var from = 0f
        var to = 0f
        var fileSec = 0f
        /** loading, or its file could not be read again */
        var busy = false
        var missing = false
        /** its pitch, its length kept: semitones (-12..12) and cents (-50..50) */
        var semi = 0
        var cents = 0
        /** it follows the tempo, stretched (its pitch kept); its own tempo from its bars (0: guessed) or typed (0: none) */
        var follow = false
        var originBars = 0
        var originBpm = 0f
        /** its own three-band EQ (dB, -12..12): low shelf 150 Hz, bell 1 kHz, high shelf 6 kHz */
        var eqLo = 0
        var eqMid = 0
        var eqHi = 0
    }

    val slots = Array(4) { Slot() }
    private val prefs = ctx.getSharedPreferences("loops", Context.MODE_PRIVATE)
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    var onChange: (() -> Unit)? = null
    /** the tempo the loops follow (the app's master: Native.fxInfo), and the one each was last made for */
    var tempo = 0f
        private set
    private val madeFor = FloatArray(4)

    init {
        for (i in slots.indices) {
            val s = slots[i]
            fun k(n: String) = "$i.$n"
            s.uri = prefs.getString(k("uri"), null)
            s.name = prefs.getString(k("name"), "") ?: ""
            s.seconds = prefs.getFloat(k("sec"), 0f)
            s.dir = prefs.getInt(k("dir"), 0)
            s.once = prefs.getBoolean(k("once"), false)
            s.trig = prefs.getInt(k("trig"), 0).coerceIn(0, 6)
            s.quant = prefs.getInt(k("quant"), 4)
            s.note = prefs.getInt(k("note"), -1)
            s.after = prefs.getInt(k("after"), (i + 3) % 4)
            s.levelDb = prefs.getInt(k("lvl"), -30)
            s.stop = prefs.getInt(k("stop"), 1)
            s.volPct = prefs.getInt(k("vol"), 100)
            s.afterMin = prefs.getInt(k("aMin2"), 2 * prefs.getInt(k("aMin"), 1)); s.afterMax = prefs.getInt(k("aMax2"), 2 * prefs.getInt(k("aMax"), 1))
            s.atkMs = prefs.getInt(k("atk"), 2); s.decMs = prefs.getInt(k("dec"), 0)
            s.susPct = prefs.getInt(k("sus"), 100); s.relMs = prefs.getInt(k("rel"), 5)
            s.sync = prefs.getInt(k("sync"), 0); s.panPct = prefs.getInt(k("pan"), 0)
            s.wave = prefs.getString(k("wave"), "")!!.split(',').mapNotNull { it.toFloatOrNull() }.toFloatArray()
            s.label = prefs.getString(k("label"), "") ?: ""
            s.from = prefs.getFloat(k("from"), 0f)
            s.to = prefs.getFloat(k("to"), 0f)
            s.fileSec = prefs.getFloat(k("file"), 0f)
            s.semi = prefs.getInt(k("semi"), 0).coerceIn(-12, 12); s.cents = prefs.getInt(k("cents"), 0).coerceIn(-50, 50)
            s.follow = prefs.getBoolean(k("follow"), false)
            s.originBars = prefs.getInt(k("oBars"), 0); s.originBpm = prefs.getFloat(k("oBpm"), 0f)
            s.eqLo = prefs.getInt(k("eqLo"), 0).coerceIn(-12, 12); s.eqMid = prefs.getInt(k("eqMid"), 0).coerceIn(-12, 12); s.eqHi = prefs.getInt(k("eqHi"), 0).coerceIn(-12, 12)
        }
    }

    /** the settings to the player, and the files read again (at the start) */
    fun restore() {
        for (i in slots.indices) {
            apply(i)
            val u = slots[i].uri ?: continue
            load(i, Uri.parse(u), slots[i].from, slots[i].to, quiet = true) {}
        }
    }

    fun save(i: Int) {
        val s = slots[i]
        fun k(n: String) = "$i.$n"
        prefs.edit()
            .putString(k("uri"), s.uri).putString(k("name"), s.name).putFloat(k("sec"), s.seconds)
            .putInt(k("dir"), s.dir).putBoolean(k("once"), s.once).putInt(k("trig"), s.trig).putInt(k("quant"), s.quant)
            .putInt(k("note"), s.note).putInt(k("after"), s.after).putInt(k("lvl"), s.levelDb).putInt(k("stop"), s.stop)
            .putString(k("label"), s.label).putFloat(k("from"), s.from).putFloat(k("to"), s.to).putFloat(k("file"), s.fileSec)
            .putInt(k("vol"), s.volPct).putInt(k("aMin2"), s.afterMin).putInt(k("aMax2"), s.afterMax)
            .putInt(k("atk"), s.atkMs).putInt(k("dec"), s.decMs).putInt(k("sus"), s.susPct).putInt(k("rel"), s.relMs)
            .putInt(k("sync"), s.sync).putInt(k("pan"), s.panPct)
            .putInt(k("semi"), s.semi).putInt(k("cents"), s.cents).putBoolean(k("follow"), s.follow)
            .putInt(k("oBars"), s.originBars).putFloat(k("oBpm"), s.originBpm)
            .putInt(k("eqLo"), s.eqLo).putInt(k("eqMid"), s.eqMid).putInt(k("eqHi"), s.eqHi)
            .putString(k("wave"), s.wave.joinToString(",") { "%.3f".format(java.util.Locale.ROOT, it) })
            .apply()
    }

    /** slot [i]'s settings to the player, and kept */
    fun apply(i: Int) {
        val s = slots[i]
        Native.loopSet(i, s.dir, s.once, s.trig, s.quant, s.note, s.after, s.levelDb.toFloat(), s.stop, s.volPct / 100f,
            s.afterMin, maxOf(s.afterMin, s.afterMax), s.atkMs.toFloat(), s.decMs.toFloat(), s.susPct / 100f, s.relMs.toFloat(), s.sync, s.panPct / 100f)
        applyEq(i)
        render(i)
        save(i)
        onChange?.invoke()
    }

    /** the slot's own EQ to the engine (its sources 4..7), kept; no new stretch */
    fun applyEq(i: Int) {
        val s = slots[i]
        Native.setEq(4 + i, s.eqLo.toFloat(), s.eqMid.toFloat(), s.eqHi.toFloat())
        save(i)
    }

    /** the envelope and the pan only (the passage screen, while a finger moves them): no new stretch, no waiting */
    fun applySound(i: Int) {
        val s = slots[i]
        Native.loopSet(i, s.dir, s.once, s.trig, s.quant, s.note, s.after, s.levelDb.toFloat(), s.stop, s.volPct / 100f,
            s.afterMin, maxOf(s.afterMin, s.afterMax), s.atkMs.toFloat(), s.decMs.toFloat(), s.susPct / 100f, s.relMs.toFloat(), s.sync, s.panPct / 100f)
        save(i)
    }

    /** slot [i]'s own tempo (BPM): typed, or from its length and bars */
    fun origin(i: Int): Float = slots[i].let { LoopTempo.origin(it.seconds, it.originBars, it.originBpm) }

    /** how many times as long slot [i] plays now (1: as loaded) */
    fun factor(i: Int): Double = slots[i].let { if (it.follow && tempo > 0f) LoopTempo.factor(origin(i), tempo) else 1.0 }

    /** the pitch and the length of slot [i] to the player (made off the audio thread when they change) */
    private fun render(i: Int) {
        val s = slots[i]
        madeFor[i] = tempo
        Native.loopRender(i, factor(i), LoopTempo.semis(s.semi, s.cents))
    }

    /** the tempo now (from the screen's refresh): a loop that follows it is made again when it has moved */
    fun followTempo(bpm: Float) {
        if (bpm <= 0f) return
        tempo = bpm
        for (i in slots.indices) {
            val s = slots[i]
            if (s.follow && s.uri != null && LoopTempo.moved(madeFor[i], bpm)) { render(i); onChange?.invoke() }
        }
    }

    /** CALER (0.55): every loop follows the tempo; set by the activity (Réglages: the loops panel's header) */
    var caler = false

    /**
     * CALER on: every loaded loop follows the tempo; what each one did before is given back as a bit mask (to turn
     * CALER off with). Off: [before]'s loops follow again, the others no more.
     */
    fun setCaler(on: Boolean, before: Int): Int {
        caler = on
        var was = 0
        for (i in slots.indices) {
            val s = slots[i]
            if (s.follow) was = was or (1 shl i)
            val f = if (on) true else (before shr i) and 1 == 1
            if (s.follow != f) { s.follow = f; if (s.uri != null) apply(i) else save(i) }
        }
        return was
    }

    /** its fit to the tempo, when it follows it: ("≈64 ×1,9", sounds fine) */
    fun badge(i: Int): Pair<String, Boolean>? {
        val s = slots[i]
        if (!s.follow || tempo <= 0f || s.uri == null) return null
        val f = factor(i)
        return Pair("≈%.0f".format(java.util.Locale.ROOT, origin(i)) + " ×" + "%.1f".format(java.util.Locale.ROOT, f).replace('.', ','), LoopTempo.good(f))
    }

    /** the row's tag: "+3 · ≈128", "calcul…" while it is being made */
    fun tag(i: Int): String = if (Native.loopRendering(i)) tr("calcul…", "working…") else slots[i].let { LoopTempo.tag(it.semi, it.cents, it.follow, tempo) }

    /** The file's length in seconds (its header), or an error: [done] on the screen's thread. */
    fun probe(uri: Uri, done: (Double?, String) -> Unit) {
        io.execute {
            val r = runCatching { WavStream.open(ctx, uri).seconds }
            ui.post { done(r.getOrNull(), r.exceptionOrNull()?.let { it.message ?: it.toString() } ?: "") }
        }
    }

    /**
     * A file into slot [i]: its passage [fromSec]..[toSec] (0: from the start, 30 s at most), read, decoded and
     * resampled off the screen's thread; [done] gets "" or the error.
     */
    fun load(i: Int, uri: Uri, fromSec: Float = 0f, toSec: Float = 0f, quiet: Boolean = false, done: (String) -> Unit) {
        val s = slots[i]
        s.busy = true
        onChange?.invoke()
        io.execute {
            val err = runCatching {
                val w = WavStream.open(ctx, uri)
                val from = (fromSec * w.rate).toLong().coerceIn(0, maxOf(0, w.frames - 1))
                val end = if (toSec > fromSec) (toSec * w.rate).toLong() else w.frames
                val count = minOf(end, w.frames, from + (30.0 * w.rate).toLong()) - from
                val data = w.readAll(from, count)
                val sec = Native.loopLoad(i, data, w.channels, w.rate)
                if (sec < 0f) throw IllegalStateException(tr("son refusé", "sound refused"))
                val wave = overview(data, w.channels)
                val name = displayName(uri)
                if (!quiet) runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                ui.post {
                    s.uri = uri.toString(); s.name = name; s.seconds = sec; s.wave = wave; s.missing = false
                    s.from = from.toFloat() / w.rate; s.to = s.from + sec; s.fileSec = w.seconds.toFloat()
                    if (caler && !quiet) s.follow = true          // (CALER: a new sound follows the tempo too)
                    apply(i)
                }
                if (!quiet && w.seconds - fromSec > 30.05 && toSec <= fromSec) tr("coupé à 30 s", "cut at 30 s") else ""
            }.fold({ it }, { e ->
                if (quiet) ui.post { s.missing = true; onChange?.invoke() }   // (its file is gone: shown so)
                tr("Boucle ${i + 1} : ", "Loop ${i + 1}: ") + (e.message ?: e.toString())
            })
            ui.post { s.busy = false; onChange?.invoke(); done(err) }
        }
    }

    /**
     * The passage screen's choice into slot [i]: frames [a]..[b] of the file it holds (native/src/loops.rs, the
     * source), at [rate]; [done] gets "" or the error once it is in.
     */
    fun commit(i: Int, uri: Uri, rate: Int, a: Int, b: Int, fileSec: Float, done: (String) -> Unit) {
        val s = slots[i]
        s.busy = true
        onChange?.invoke()
        io.execute {
            val sec = Native.loopSrcCommit(i, a, b)
            val wave = FloatArray(96).also { Native.loopSrcPeaks(a, b, it) }
            val name = displayName(uri)
            if (sec >= 0f) runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            ui.post {
                s.busy = false
                if (sec >= 0f) {
                    s.uri = uri.toString(); s.name = name; s.seconds = sec; s.wave = wave; s.missing = false
                    s.from = a.toFloat() / rate; s.to = b.toFloat() / rate; s.fileSec = fileSec
                    if (caler) s.follow = true
                    apply(i)
                    done("")
                } else { onChange?.invoke(); done(tr("Boucle ${i + 1} : passage refusé", "Loop ${i + 1}: passage refused")) }
            }
        }
    }

    /** Slot [i] as a project keeps it (Project.kt): its settings, name and where its sound came from. */
    fun toJson(i: Int): org.json.JSONObject {
        val s = slots[i]
        return org.json.JSONObject().put("name", s.name).put("label", s.label).put("seconds", s.seconds.toDouble())
            .put("dir", s.dir).put("once", s.once).put("quant", s.quant).put("stop", s.stop).put("vol", s.volPct)
            .put("trig", s.trig).put("note", s.note).put("lvl", s.levelDb).put("after", s.after).put("aMin2", s.afterMin).put("aMax2", s.afterMax)
            .put("atk", s.atkMs).put("dec", s.decMs).put("sus", s.susPct).put("rel", s.relMs)
            .put("sync", s.sync).put("pan", s.panPct)
            .put("semi", s.semi).put("cents", s.cents).put("follow", s.follow).put("oBars", s.originBars).put("oBpm", s.originBpm.toDouble())
            .put("eqLo", s.eqLo).put("eqMid", s.eqMid).put("eqHi", s.eqHi)
            .put("from", s.from.toDouble()).put("to", s.to.toDouble()).put("fileSec", s.fileSec.toDouble())
    }

    /** A project's slot [i]: its settings now, its sound from [file] (the passage it kept), or empty. */
    fun fromJson(i: Int, o: org.json.JSONObject?, file: java.io.File?) {
        val s = slots[i]
        if (o == null || o.optBoolean("empty")) { clear(i); s.label = o?.optString("label", "") ?: ""; save(i); return }
        s.dir = o.optInt("dir", 0); s.once = o.optBoolean("once", false); s.quant = o.optInt("quant", 4)
        s.stop = o.optInt("stop", 1); s.volPct = o.optInt("vol", 100); s.label = o.optString("label", "")
        s.trig = o.optInt("trig", 0).coerceIn(0, 6); s.after = o.optInt("after", (i + 3) % 4)
        s.note = o.optInt("note", -1); s.levelDb = o.optInt("lvl", -30)
        s.afterMin = o.optInt("aMin2", 2 * o.optInt("aMin", 1)); s.afterMax = o.optInt("aMax2", 2 * o.optInt("aMax", 1))
        s.atkMs = o.optInt("atk", 2); s.decMs = o.optInt("dec", 0); s.susPct = o.optInt("sus", 100); s.relMs = o.optInt("rel", 5)
        s.sync = o.optInt("sync", 0).coerceIn(0, 2); s.panPct = o.optInt("pan", 0).coerceIn(-100, 100)
        s.semi = o.optInt("semi", 0).coerceIn(-12, 12); s.cents = o.optInt("cents", 0).coerceIn(-50, 50)
        s.follow = o.optBoolean("follow", false); s.originBars = o.optInt("oBars", 0); s.originBpm = o.optDouble("oBpm", 0.0).toFloat()
        s.eqLo = o.optInt("eqLo", 0).coerceIn(-12, 12); s.eqMid = o.optInt("eqMid", 0).coerceIn(-12, 12); s.eqHi = o.optInt("eqHi", 0).coerceIn(-12, 12)
        // (a light project: the settings and the name, no sound)
        if (file == null) { clear(i); apply(i); save(i); return }
        apply(i)
        val name = o.optString("name", "")
        load(i, Uri.fromFile(file), quiet = true) { _ ->
            if (name.isNotEmpty()) { s.name = name; save(i); onChange?.invoke() }
        }
    }

    /** a long job off the screen's thread (the passage screen reading its file) */
    fun background(job: () -> Unit) = io.execute(job)

    fun clear(i: Int) {
        val s = slots[i]
        Native.loopClear(i)
        s.uri?.let { u -> runCatching { ctx.contentResolver.releasePersistableUriPermission(Uri.parse(u), Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        s.uri = null; s.name = ""; s.seconds = 0f; s.wave = FloatArray(0); s.missing = false
        // 0.87: an emptied slot is a new one: every setting back to what a new slot has
        s.dir = 0; s.once = false; s.trig = 0; s.quant = 4; s.note = -1; s.after = (i + 3) % 4; s.levelDb = -30; s.stop = 1
        s.volPct = 100; s.afterMin = 2; s.afterMax = 2
        s.atkMs = 2; s.decMs = 0; s.susPct = 100; s.relMs = 5
        s.sync = 0; s.panPct = 0; s.label = ""
        s.from = 0f; s.to = 0f; s.fileSec = 0f
        s.semi = 0; s.cents = 0; s.follow = false; s.originBars = 0; s.originBpm = 0f
        s.eqLo = 0; s.eqMid = 0; s.eqHi = 0
        Native.loopSet(i, s.dir, s.once, s.trig, s.quant, s.note, s.after, s.levelDb.toFloat(), s.stop, s.volPct / 100f,
            s.afterMin, s.afterMax, s.atkMs.toFloat(), s.decMs.toFloat(), s.susPct / 100f, s.relMs.toFloat(), s.sync, s.panPct / 100f)
        Native.setEq(4 + i, 0f, 0f, 0f)
        save(i)
        onChange?.invoke()
    }

    /** 96 peaks over what plays */
    private fun overview(data: FloatArray, channels: Int): FloatArray {
        val frames = maxOf(1, data.size / channels)
        val bins = 96
        val out = FloatArray(bins)
        for (b in 0 until bins) {
            val a = b.toLong() * frames / bins
            val z = maxOf(a + 1, (b + 1).toLong() * frames / bins)
            var m = 0f
            var f = a
            val stepF = maxOf(1L, (z - a) / 400)            // (a few hundred reads per bin are enough)
            while (f < z && f < frames) {
                for (c in 0 until channels) m = maxOf(m, kotlin.math.abs(data[(f * channels + c).toInt()]))
                f += stepF
            }
            out[b] = m.coerceAtMost(1f)
        }
        return out
    }

    fun displayName(uri: Uri): String {
        val n = runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "?"
        return n.substringAfterLast('/').removeSuffix(".wav").removeSuffix(".WAV")
    }

    /** the next clock step (beat, bar, 2 bars, 4 bars, round) */
    fun nextQuant(i: Int) {
        val s = slots[i]
        s.quant = QUANTS[(QUANTS.indexOf(s.quant) + 1).mod(QUANTS.size)]
        apply(i)
    }

    companion object {
        /** a loop's name (10 characters) and how much of it its button shows (5) */
        const val NAME_MAX = 10
        const val BUTTON_MAX = 5
        val QUANTS = intArrayOf(1, 4, 8, 16)
        fun quantName(q: Int) = when (q) {
            1 -> tr("temps", "beat"); 4 -> tr("mesure", "bar"); else -> tr("${q / 4} mesures", "${q / 4} bars")
        }
        /** the trigger, short, for the page */
        fun trigShort(s: Slot) = when (s.trig) {
            0 -> tr("CALÉ · ", "SYNC · ") + quantName(s.quant).uppercase()
            1 -> tr("TOUCHER", "TOUCH")
            2 -> "NOTE " + if (s.note < 0) tr("TOUTES", "ANY") else PanelView.noteName(s.note)
            3 -> "START FM-1"
            4 -> tr("APRÈS B", "AFTER L") + (s.after + 1) + if (s.afterMax > 2 || s.afterMin > 2 || s.afterMin % 2 == 1) " · " + (if (s.afterMin == s.afterMax) "${halves(s.afterMin)}×" else "${halves(s.afterMin)}-${halves(s.afterMax)}×") else ""
            6 -> tr("AVEC B", "WITH L") + (s.after + 1)
            else -> tr("SEUIL ", "LEVEL ") + s.levelDb + " dB"
        }
    }
}
