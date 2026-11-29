package app.fm1mix

import java.io.File

/**
 * Marks left on the disk, one line each, as the app starts (onCreate, the engine's start, the audio): when the app is
 * closed by a crash of the engine (Rust or the audio driver: nothing a Java handler can catch), the next opening
 * reads them and says where it stopped. A run that ends well last wrote "ready" or "idle".
 * Author: RichAldana, 2026.
 */
object Crumb {
    private var file: File? = null

    /** opens the marks of this run; returns what the last run left when it did not end well (null: it did, or none) */
    fun begin(dir: File): String? {
        val f = File(dir, "crumb.txt")
        file = f
        val before = runCatching { f.takeIf { it.exists() }?.readText() }.getOrNull()
        runCatching { f.writeText("") }
        if (before.isNullOrBlank()) return null
        val last = before.trim().lines().lastOrNull().orEmpty()
        return if (last.endsWith("ready") || last.endsWith("idle")) null else before.trim()
    }

    /** the last mark of a report: where the last run stopped */
    fun lastOf(report: String): String = report.trim().lines().lastOrNull()?.substringAfter(' ').orEmpty()

    fun mark(what: String) {
        runCatching { file?.appendText("${System.currentTimeMillis() % 100000000} $what\n") }
    }
}
