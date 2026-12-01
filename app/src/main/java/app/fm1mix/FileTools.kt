// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix: RichAldana
package app.fm1mix

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import java.io.File

/**
 * The files the app keeps on the phone (0.56): taking back the ones of an earlier installation, and the audio files'
 * manager.
 *
 * After a reinstallation Android no longer lets the app see what the old one wrote: the recordings (Music/FM1 Mix)
 * come back with the permission to read the audio files, the rest (Documents/FM1 Mix: projects, firmwares, set-ups)
 * only through a folder the user chooses. [importTree] then *moves* each file of that folder into the app's own (the
 * original is removed, so nothing is doubled), as the app would have written it.
 */
object FileTools {
    /** the permission that shows the audio files of other installations (Android 13: READ_MEDIA_AUDIO, before: storage) */
    val AUDIO_PERMISSION: String get() =
        if (Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_AUDIO else android.Manifest.permission.READ_EXTERNAL_STORAGE

    fun audioGranted(ctx: Context) =
        androidx.core.content.ContextCompat.checkSelfPermission(ctx, AUDIO_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** the folder the system's picker opens in to choose the old files */
    fun oldFolderUri(): Uri = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents",
        "primary:" + Environment.DIRECTORY_DOCUMENTS + "/" + FirmwareBank.ROOT)

    // ------------------------------------------------------------------ taking back the old files

    /** what [importTree] did: files moved into the app, left alone (already there), kept as copies, not done */
    class Result(var moved: Int = 0, var already: Int = 0, var copied: Int = 0, var failed: Int = 0, var seen: Int = 0)

    private class Entry(val id: String, val parent: String, val name: String, val mime: String)

    private fun accepted(path: String) =
        path.startsWith(Environment.DIRECTORY_DOCUMENTS + "/" + FirmwareBank.ROOT + "/") ||
            path.startsWith(Environment.DIRECTORY_DOCUMENTS + "/" + Project.OLD_FOLDER + "/")

    private fun mimeOf(name: String) = when {
        name.endsWith(".json", true) -> "application/json"
        name.endsWith(".fm1setup", true) -> "text/plain"
        else -> "application/octet-stream"
    }

    /** every file under [tree] (the folder picked): those in Documents/FM1 Mix, wherever the folder picked is above it */
    private fun walk(ctx: Context, tree: Uri): List<Entry> {
        val out = ArrayList<Entry>()
        val todo = ArrayDeque<String>()
        todo.add(DocumentsContract.getTreeDocumentId(tree))
        var guard = 0
        while (todo.isNotEmpty() && guard++ < 4000) {
            val dir = todo.removeFirst()
            val kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dir)
            runCatching {
                ctx.contentResolver.query(kids, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) todo.add(id)
                        else out += Entry(id, dir, name, c.getString(2) ?: "")
                    }
                }
            }
        }
        return out
    }

    private val files get() = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /** is a file of that name already in that folder, and visible to the app (its own) */
    private fun visible(ctx: Context, rel: String, name: String): Boolean {
        var found = false
        runCatching {
            ctx.contentResolver.query(files, arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?", arrayOf(rel, name), null)?.use { found = it.moveToFirst() }
        }
        return found
    }

    /**
     * Takes back what the folder [tree] holds of Documents/FM1 Mix. Blocking (the caller runs it off the screen's
     * thread); [progress] says how many are done.
     */
    fun importTree(ctx: Context, tree: Uri, progress: (Int, Int) -> Unit = { _, _ -> }): Result {
        val r = Result()
        val cr = ctx.contentResolver
        val todo = walk(ctx, tree).filter { e ->
            val path = e.id.substringAfter(':', "")
            accepted(path)
        }
        r.seen = todo.size
        val tmp = File(ctx.cacheDir, "recover.tmp")
        for ((n, e) in todo.withIndex()) {
            progress(n, todo.size)
            val path = e.id.substringAfter(':')
            val rel = path.substringBeforeLast('/') + "/"
            val src = DocumentsContract.buildDocumentUriUsingTree(tree, e.id)
            if (visible(ctx, rel, e.name)) { r.already++; continue }
            val ok = runCatching {
                // (the file, read whole into a temporary file: the original goes only once it is safe)
                cr.openInputStream(src)!!.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                val gone = runCatching { DocumentsContract.deleteDocument(cr, src) }.getOrDefault(false)
                val mime = mimeOf(e.name)
                val put = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, e.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, mime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                var made: Uri? = null
                try {
                    made = cr.insert(files, put) ?: throw IllegalStateException("insert")
                    cr.openOutputStream(made)!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                    cr.update(made, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
                } catch (x: Exception) {
                    made?.let { runCatching { cr.delete(it, null, null) } }
                    // (the original already removed: put it back where it was)
                    if (gone) {
                        val back = DocumentsContract.createDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, e.parent), e.mime.ifEmpty { mime }, e.name)
                        if (back != null) cr.openOutputStream(back)?.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                    }
                    throw x
                }
                if (gone) r.moved++ else r.copied++
            }.isSuccess
            if (!ok) r.failed++
            tmp.delete()
        }
        progress(todo.size, todo.size)
        return r
    }

    // ------------------------------------------------------------------ the audio files' manager

    /** an audio file of the app: Music/FM1 Mix (recordings), its sub-folders (slices) */
    class Audio(val name: String, val uri: Uri, val folder: String, val size: Long, val ms: Long, val at: Long)

    private val music get() = Environment.DIRECTORY_MUSIC + "/" + Recorder.FOLDER

    /** the audio files in Music/FM1 Mix, newest first (the ones the app can see: with the permission, every one) */
    fun audio(ctx: Context): List<Audio> {
        val out = ArrayList<Audio>()
        val coll = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        runCatching {
            ctx.contentResolver.query(coll, arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.RELATIVE_PATH,
                    MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.DATE_ADDED),
                "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?", arrayOf("$music%"), "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext() && out.size < 1000) {
                    val n = c.getString(1) ?: continue
                    val rel = (c.getString(2) ?: "").trimEnd('/')
                    out += Audio(n, ContentUris.withAppendedId(coll, c.getLong(0)), rel.removePrefix(music).trim('/'), c.getLong(3), c.getLong(4), c.getLong(5) * 1000)
                }
            }
        }
        return out
    }

    /** the files deleted at once, and those that need the user's agreement (another installation's: the system asks) */
    class Deleted(val done: Int, val ask: List<Uri>)

    fun delete(ctx: Context, uris: Collection<Uri>): Deleted {
        var n = 0
        val ask = ArrayList<Uri>()
        for (u in uris) {
            try { if (ctx.contentResolver.delete(u, null, null) > 0) n++ else ask += u } catch (e: SecurityException) { ask += u } catch (e: Exception) { }
        }
        return Deleted(n, ask)
    }

    /** the system's own question for [uris] ("delete these files?") */
    fun deleteRequest(ctx: Context, uris: List<Uri>): android.content.IntentSender =
        MediaStore.createDeleteRequest(ctx.contentResolver, uris).intentSender
}
