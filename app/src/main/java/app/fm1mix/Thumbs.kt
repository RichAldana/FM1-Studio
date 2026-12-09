package app.fm1mix

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.widget.ImageView
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * 0.85: the Hub's little pictures (thefirmwarehub.com/img/w160/<name>.webp), shown at the start of the catalogue's rows.
 * Each one is read once, kept in [dir] (a few Ko), and a missing one is not asked again for a week. The pictures belong
 * to the firmwares' makers (the Hub's licence): the maker's name is on the row beside it.
 */
class Thumbs(private val dir: File) {
    private val pool = Executors.newFixedThreadPool(3)
    private val ui = Handler(Looper.getMainLooper())
    private val mem = object : android.util.LruCache<String, Bitmap>(80) {}

    init { dir.mkdirs() }

    private fun safe(k: String) = k.replace(Regex("[^A-Za-z0-9._-]"), "_")

    /** puts the picture of [key] in [v] (nothing when there is none); a view reused for another row is left alone */
    fun load(v: ImageView, key: String) {
        val k = safe(key)
        v.tag = k
        v.setImageDrawable(null)
        mem.get(k)?.let { v.setImageBitmap(it); return }
        pool.execute {
            val bmp = runCatching { read(k) }.getOrNull()
            if (bmp != null) { mem.put(k, bmp); ui.post { if (v.tag == k) v.setImageBitmap(bmp) } }
        }
    }

    private fun read(k: String): Bitmap? {
        val f = File(dir, "$k.webp")
        val none = File(dir, "$k.none")
        if (f.exists()) return BitmapFactory.decodeFile(f.path)
        if (none.exists() && System.currentTimeMillis() - none.lastModified() < WEEK_MS) return null
        var c: HttpURLConnection? = null
        try {
            c = URL("https://thefirmwarehub.com/img/w160/$k.webp").openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", "FM1Mix/$APP_VERSION"); c.connectTimeout = 6000; c.readTimeout = 8000
            if (c.responseCode != 200) { none.writeText(""); return null }
            val b = c.inputStream.use { it.readBytes() }
            if (b.size > 400_000) { none.writeText(""); return null }
            val bmp = BitmapFactory.decodeByteArray(b, 0, b.size)
            if (bmp == null) { none.writeText(""); return null }
            f.writeBytes(b)
            return bmp
        } catch (e: Exception) {
            return null                      // (offline: tried again next time)
        } finally { c?.disconnect() }
    }

    companion object { const val WEEK_MS = 7L * 24 * 3600 * 1000 }
}
