/*
 * FM1 Mix: the sound bank (0.71.0). The families a sound is filed under, and the small index of what each one is.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 *
 * A sound's FAMILY is the folder it is in: Music/FM1 Mix/<Family>/name.wav. The folder is the truth: it survives a
 * reinstall, any file manager shows it, and no index is needed to know it. Sounds outside a family folder (the
 * recordings of before 0.71, the slicer's "Découpes") are "to sort".
 * What the folder cannot say (tempo, bars) is kept in a small index of the app (bank-index.json, key "folder/name");
 * lost with the app on an uninstall, the family and the sound stay.
 */
package app.fm1mix

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import org.json.JSONObject
import java.io.File

object SoundBank {
    /** the families, in the order they are shown; [folder] is the name of its folder (never changed once files are in it) */
    enum class Family(val folder: String, val fr: String, val en: String, val color: Int) {
        DRUM("Drum", "Drum", "Drum", 0xFFF2A93B.toInt()), BASS("Basse", "Basse", "Bass", 0xFF3FB8A5.toInt()),
        LEAD("Lead", "Lead", "Lead", 0xFFE8D35A.toInt()), ARP("Arpeggio", "Arpeggio", "Arpeggio", 0xFFE08FD0.toInt()), VOICE("Voix", "Voix", "Voice", 0xFFE5617D.toInt()),
        PAD("Pad", "Pad", "Pad", 0xFF5B8DEF.toInt()), DRONE("Drone", "Drone", "Drone", 0xFF8C9BD9.toInt()),
        FX("FX", "FX", "FX", 0xFFB48CF2.toInt()), SKETCH("Brouillon", "Brouillon", "Sketch", 0xFFA7ADB6.toInt()),
        JAM("Jam", "Jam", "Jam", 0xFFF08A5D.toInt()), SONG("Song", "Song", "Song", 0xFF6CC48A.toInt()),
        OTHER("Autre", "Autre", "Other", 0xFFC7C2B8.toInt());
        val label get() = tr(fr, en)
    }

    /** a family from its folder name (what the app keeps of the last choice), null when none */
    fun byFolder(name: String?): Family? = Family.values().firstOrNull { it.folder == name }

    private val root get() = Environment.DIRECTORY_MUSIC + "/" + Recorder.FOLDER

    /** the family a sound is filed under, from its folder under Music/FM1 Mix ("" or a folder that is not a family: null) */
    fun familyOf(folder: String): Family? {
        val first = folder.trim('/').substringBefore('/').trim()
        return Family.values().firstOrNull { it.folder.equals(first, ignoreCase = true) }
    }

    /** where a family's sounds are, as MediaStore's RELATIVE_PATH (null: the loose ones, at the root) */
    fun relPath(f: Family?) = if (f == null) "$root/" else "$root/${f.folder}/"

    /** the name without its extension */
    fun stem(name: String) = name.removeSuffix(".wav").removeSuffix(".WAV")

    // ------------------------------------------------------------------ what a sound is

    class Meta(val bpm: Float, val bars: Int)

    private var index: JSONObject? = null
    private fun file(ctx: Context) = File(ctx.filesDir, "bank-index.json")

    @Synchronized
    private fun idx(ctx: Context): JSONObject =
        index ?: (runCatching { JSONObject(file(ctx).readText()) }.getOrNull() ?: JSONObject()).also { index = it }

    @Synchronized
    private fun save(ctx: Context) { runCatching { file(ctx).writeText(idx(ctx).toString()) } }

    private fun key(folder: String, name: String) = folder.trim('/') + "/" + stem(name)

    @Synchronized
    fun metaOf(ctx: Context, folder: String, name: String): Meta? =
        idx(ctx).optJSONObject(key(folder, name))?.let { Meta(it.optDouble("bpm", 0.0).toFloat(), it.optInt("bars", 0)) }

    /** what a recording just kept is: its tempo and bars (0: not known) */
    @Synchronized
    fun remember(ctx: Context, folder: String, name: String, bpm: Float, bars: Int) {
        if (bpm <= 0f && bars <= 0) return
        idx(ctx).put(key(folder, name), JSONObject().put("bpm", bpm.toDouble()).put("bars", bars))
        save(ctx)
    }

    @Synchronized
    private fun rekey(ctx: Context, from: String, to: String) {
        val o = idx(ctx)
        if (from == to) return
        o.optJSONObject(from)?.let { o.remove(from); o.put(to, it); save(ctx) }
    }

    /** the name and folder (under Music/FM1 Mix) of a file of ours, or null */
    fun where(ctx: Context, uri: Uri): Pair<String, String>? = runCatching {
        ctx.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.RELATIVE_PATH), null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            val rel = (c.getString(1) ?: "").trimEnd('/')
            (c.getString(0) ?: return@use null) to rel.removePrefix(root).trim('/')
        }
    }.getOrNull()

    // ------------------------------------------------------------------ moving and renaming

    /** [uri] filed under [f] (null: back to the root). The file keeps its address, so a loop that plays it keeps playing it. */
    fun move(ctx: Context, uri: Uri, f: Family?): Boolean {
        val was = where(ctx, uri)
        val ok = try {
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.RELATIVE_PATH, relPath(f)) }, null, null) > 0
        } catch (e: Exception) { false }       // (a file of another installation: the system would have to agree)
        if (ok && was != null) rekey(ctx, key(was.second, was.first), key(f?.folder ?: "", was.first))
        return ok
    }

    /** [uri] renamed to [newName] (extension kept), false when it cannot be */
    fun rename(ctx: Context, uri: Uri, newName: String): Boolean {
        val was = where(ctx, uri) ?: return false
        val n = Recorder.clean(newName)
        val ok = try {
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.DISPLAY_NAME, "$n.wav") }, null, null) > 0
        } catch (e: Exception) { false }
        if (ok) rekey(ctx, key(was.second, was.first), key(was.second, n))
        return ok
    }
}
