/*
 * FM1 Mix: the bank pads and their pattern (0.89), what SeqView shows and native/src/pads.rs plays. Sixteen pads,
 * each a sound of the bank (or any WAV), its volume, pan, pitch, reversed, gate, choke group; the pattern (16, 32 or
 * 64 steps, a velocity per pad and step) and its swing. Kept in the settings ("bankPads"), the sounds read again at
 * the next opening.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class BankPads(private val ctx: Context, private val prefs: SharedPreferences) {
    companion object {
        const val PADS = 16
        /** the effect track of pad 0 (fx.rs PAD_FIRST): pad i's is FIRST + i */
        const val FIRST = 7
        const val MAX_STEPS = 64
        val STEPS = intArrayOf(16, 32, 64)
        /** swing, in % of a sixteenth */
        val SWINGS = intArrayOf(0, 10, 20, 33, 50)
        const val VEL = 100
        const val ACCENT = 127
    }

    class Pad {
        var uri: String? = null
        var name = ""
        /** its bank family's folder (its colour), "" none */
        var family = ""
        var seconds = 0f
        var volPct = 100
        var pan = 0              // -100..100
        var semi = 0             // -24..24
        /** 0.91: 0 forward, 1 backward, 2 there and back; looped: again and again as long as held (or until its next step) */
        var dir = 0
        var looped = false
        /** its envelope */
        var atkMs = 1
        var decMs = 0
        var susPct = 100
        var relMs = 5
        /** 0.93: the part of its sound it plays (% of its length) */
        var startPct = 0
        var endPct = 100
        /** 0.92: its own effect (an effect's id, null none), on or off, its gesture over the pattern (SeqGesture) */
        var fx: String? = null
        var fxOn = true
        /** 0.96: muted (kept) */
        var muted = false
        var gesture: String? = null
        /** its sound's shape (48 peaks, 0..1), for its square; read with the sound, not kept */
        var wave: FloatArray? = null
        var gate = false
        var choke = 0            // 0 none, 1..4
        var busy = false
        var missing = false
        fun empty() = uri == null
    }

    val pads = Array(PADS) { Pad() }
    var steps = 16
        private set
    var swing = 0
        private set
    /** the pattern: step × PADS + pad, velocity (0 none) */
    val cells = ByteArray(MAX_STEPS * PADS)
    var onChange: (() -> Unit)? = null

    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())

    fun cell(step: Int, pad: Int) = cells[step * PADS + pad].toInt() and 0xff

    // ------------------------------------------------------------------ keeping

    fun save() = prefs.edit().putString("bankPads", toJson().toString()).apply()

    /** everything but the sounds themselves (their uris): the settings, a project */
    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("steps", steps); o.put("swing", swing)
        o.put("cells", android.util.Base64.encodeToString(cells, android.util.Base64.NO_WRAP))
        o.put("pads", JSONArray().apply {
            for (p in pads) put(JSONObject().apply {
                put("uri", p.uri ?: ""); put("name", p.name); put("family", p.family); put("sec", p.seconds.toDouble())
                put("vol", p.volPct); put("pan", p.pan); put("semi", p.semi); put("dir", p.dir); put("loop", p.looped); put("atk", p.atkMs); put("dec", p.decMs); put("sus", p.susPct); put("rel", p.relMs); put("st", p.startPct); put("en", p.endPct); put("fx", p.fx ?: ""); put("fxOn", p.fxOn); put("mu", p.muted); put("gest", p.gesture ?: ""); put("gate", p.gate); put("choke", p.choke)
            })
        })
        return o
    }

    /** a project's pads ([toJson]): [files] the sounds it carried (pad i), else each pad's uri as it was */
    fun fromJson(o: JSONObject, files: Map<Int, java.io.File>) {
        for (i in 0 until PADS) { Native.padClear(i); pads[i] = Pad() }
        decode(o)
        for (i in 0 until PADS) files[i]?.let { pads[i].uri = Uri.fromFile(it).toString() }
        save()
        if (on) push()
        onChange?.invoke()
    }

    /** the uris the pads read (a project's files still in use) */
    fun uris(): List<String> = pads.mapNotNull { it.uri }

    /** at the opening: the settings, the pattern, then the sounds read again (quietly) */
    fun restore() {
        runCatching { decode(JSONObject(prefs.getString("bankPads", null) ?: return@runCatching)) }
        if (on) push()
    }

    /** 0.90.3: the sequencer's ⏻. Asleep: its sounds let go, nothing done in the sound; the settings and the pattern
     *  stay (kept). Awake: the sounds read again. Asleep at the opening unless it was left on. */
    var on = prefs.getBoolean("padsOn", false)
        private set

    /** pad [i]'s effect to the engine: its track (7 + i) plays it held (no finger needed), its gesture, on or off */
    fun applyFx(i: Int) {
        val p = pads[i]
        val idx = p.fx?.let { id -> FxState.catalog?.all?.firstOrNull { it.id == id }?.index } ?: -1
        if (!on || idx < 0) { Native.padFx(i, false); Native.fxSelect(FIRST + i, -1); Native.padGesture(i, FloatArray(0)); return }
        Native.fxSelect(FIRST + i, idx)
        Native.fxHold(FIRST + i, true)
        Native.padGesture(i, SeqGesture.floats(SeqGesture.decode(p.gesture)))
        Native.padFx(i, p.fxOn)
    }

    fun applyAllFx() { for (i in 0 until PADS) applyFx(i) }

    fun power(v: Boolean) {
        if (v == on) return
        on = v
        prefs.edit().putBoolean("padsOn", v).apply()
        Native.padEnable(v)
        if (v) push()
        else for (i in 0 until PADS) { Native.padClear(i); pads[i].busy = false }
        applyAllFx()
        onChange?.invoke()
    }

    private fun decode(o: JSONObject) {
        runCatching {
            steps = o.optInt("steps", 16).let { if (it in STEPS) it else 16 }
            swing = o.optInt("swing", 0).coerceIn(0, 75)
            cells.fill(0)
            o.optString("cells").takeIf { it.isNotEmpty() }?.let { s ->
                val b = android.util.Base64.decode(s, android.util.Base64.NO_WRAP)
                b.copyInto(cells, 0, 0, minOf(b.size, cells.size))
            }
            val a = o.optJSONArray("pads")
            for (i in 0 until PADS) {
                val j = a?.optJSONObject(i) ?: continue
                val p = pads[i]
                p.uri = j.optString("uri").ifEmpty { null }; p.name = j.optString("name"); p.family = j.optString("family")
                p.seconds = j.optDouble("sec", 0.0).toFloat()
                p.volPct = j.optInt("vol", 100).coerceIn(0, 200); p.pan = j.optInt("pan", 0).coerceIn(-100, 100)
                p.semi = j.optInt("semi", 0).coerceIn(-24, 24); p.dir = j.optInt("dir", if (j.optBoolean("rev")) 1 else 0).coerceIn(0, 2); p.looped = j.optBoolean("loop")
                p.atkMs = j.optInt("atk", 1).coerceIn(1, 10000); p.decMs = j.optInt("dec", 0).coerceIn(0, 10000)
                p.susPct = j.optInt("sus", 100).coerceIn(0, 100); p.relMs = j.optInt("rel", 5).coerceIn(1, 10000)
                p.startPct = j.optInt("st", 0).coerceIn(0, 99); p.endPct = j.optInt("en", 100).coerceIn(p.startPct + 1, 100)
                p.fx = j.optString("fx").ifEmpty { null }; p.fxOn = j.optBoolean("fxOn", true); p.muted = j.optBoolean("mu"); p.gesture = j.optString("gest").ifEmpty { null }; p.gate = j.optBoolean("gate")
                p.choke = j.optInt("choke", 0).coerceIn(0, 4)
            }
        }
    }

    /** the pattern, the settings and the sounds to the engine (the sounds read quietly) */
    private fun push() {
        Native.padPattern(steps, cells)
        Native.padSwing(swing / 100f)
        applyAllFx()
        for (i in 0 until PADS) {
            apply(i)
            pads[i].uri?.let { u -> read(i, Uri.parse(u), pads[i].name, pads[i].family, quiet = true) { } }
        }
    }

    // ------------------------------------------------------------------ the pads

    fun apply(i: Int) {
        val p = pads[i]
        Native.padSet(i, p.volPct / 100f, p.pan / 100f, p.semi.toFloat(), p.dir, p.looped, p.gate, p.choke,
            p.atkMs.toFloat(), p.decMs.toFloat(), p.susPct / 100f, p.relMs.toFloat(), p.startPct / 100f, p.endPct / 100f)
        Native.padMute(i, p.muted)
    }

    /** 0.96: pad [i] muted or back */
    fun toggleMute(i: Int) {
        val p = pads[i]
        if (p.empty()) return
        p.muted = !p.muted
        Native.padMute(i, p.muted)
        save()
    }

    fun displayName(uri: Uri): String {
        val n = runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment ?: "?"
        return n.substringAfterLast('/').removeSuffix(".wav").removeSuffix(".WAV")
    }

    /** a sound into pad [i] (read off the screen's thread); [done] gets "" or the error */
    fun load(i: Int, uri: Uri, name: String? = null, family: String = "", done: (String) -> Unit) =
        read(i, uri, name, family, quiet = false, done = done)

    private fun read(i: Int, uri: Uri, name: String?, family: String, quiet: Boolean, done: (String) -> Unit) {
        val p = pads[i]
        p.busy = true
        onChange?.invoke()
        io.execute {
            val err = runCatching {
                val w = WavStream.open(ctx, uri)
                val count = minOf(w.frames, (30.0 * w.rate).toLong())
                val data = w.readAll(0, count)
                val sec = Native.padLoad(i, data, w.channels, w.rate)
                // its shape: 48 peaks
                val ch = maxOf(1, w.channels); val fr = data.size / ch
                val peaks = FloatArray(48) { k ->
                    val a = (k.toLong() * fr / 48).toInt(); val z = minOf(fr, ((k + 1).toLong() * fr / 48).toInt())
                    var m = 0f; var f = a; val st = maxOf(1, (z - a) / 64)
                    while (f < z) { val v = Math.abs(data[f * ch]); if (v > m) m = v; f += st }
                    m
                }
                val top = (peaks.maxOrNull() ?: 0f).coerceAtLeast(1e-4f)
                for (k in peaks.indices) peaks[k] = (peaks[k] / top).coerceIn(0f, 1f)
                if (sec < 0f) throw IllegalStateException(tr("son refusé", "sound refused"))
                val nm = name ?: displayName(uri)
                if (!quiet) runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                ui.post {
                    p.uri = uri.toString(); p.name = nm; p.family = family; p.seconds = sec; p.missing = false; p.wave = peaks
                    apply(i)
                    if (!quiet) save()
                }
                ""
            }.fold({ it }, { e ->
                if (quiet) ui.post { p.missing = true; onChange?.invoke() }
                tr("Pad ${i + 1} : ", "Pad ${i + 1}: ") + (e.message ?: e.toString())
            })
            ui.post { p.busy = false; onChange?.invoke(); done(err) }
        }
    }

    /** pad [i] emptied: its sound, its settings and its steps */
    fun clear(i: Int) {
        Native.padClear(i)
        if (pads[i].fx != null) { pads[i].fx = null; applyFx(i) }
        pads[i] = Pad()
        apply(i)
        for (s in 0 until MAX_STEPS) setCell(s, i, 0, keep = false)
        save()
        onChange?.invoke()
    }

    // ------------------------------------------------------------------ the pattern

    fun setCell(step: Int, pad: Int, vel: Int, keep: Boolean = true) {
        cells[step * PADS + pad] = vel.coerceIn(0, 127).toByte()
        Native.padCell(step, pad, vel)
        if (keep) save()
    }

    /** the pattern as the recording left it */
    fun pull() {
        Native.padCells(cells)
        save()
        onChange?.invoke()
    }

    fun nextSteps() {
        steps = STEPS[(STEPS.indexOf(steps) + 1).mod(STEPS.size)]
        Native.padSteps(steps)
        save()
        onChange?.invoke()
    }

    fun nextSwing() {
        swing = SWINGS[(SWINGS.indexOf(swing) + 1).mod(SWINGS.size)]
        Native.padSwing(swing / 100f)
        save()
        onChange?.invoke()
    }

    /** the steps of pad [pad] (or all, -1) cleared */
    fun clearSteps(pad: Int) {
        for (s in 0 until MAX_STEPS) for (p in 0 until PADS) if (pad < 0 || p == pad) cells[s * PADS + p] = 0
        Native.padPattern(steps, cells)
        save()
        onChange?.invoke()
    }

    /** the first [steps] steps copied over the rest (a bar written, the others follow it) */
    fun fillFromFirstBar() {
        for (s in 16 until MAX_STEPS) for (p in 0 until PADS) cells[s * PADS + p] = cells[(s % 16) * PADS + p]
        Native.padPattern(steps, cells)
        save()
        onChange?.invoke()
    }
}
