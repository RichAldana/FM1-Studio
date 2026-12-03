package app.fm1mix

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 0.68.5: the test journal. While it is on ("Journal de test"), what a test session needs is written to a file as it
 * happens, one dated line each: the start of the app and of the machine with every option, the live windows
 * (speed, emulator and core-1 load, which phone core, heat, dropouts) every half minute, each "Mesurer" in full, the
 * steps of a measure (the last one says where a crash stopped), and what Android says about the last run's end (a
 * crash of the engine leaves no trace Java can catch). The user copies it once at the end of the sequence.
 * Written at once, line by line: a crash loses nothing. About 300 KB at most (the oldest part goes first).
 * Author: RichAldana, 2026.
 */
object TestLog {
    private var file: File? = null
    private var on = false
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)
    private const val MAX = 300_000
    private const val KEEP = 200_000

    fun init(dir: File, enabled: Boolean) { file = File(dir, "test-log.txt"); on = enabled }
    fun enabled() = on
    fun setEnabled(v: Boolean) { on = v }

    @Synchronized
    fun add(line: String) {
        if (!on) return
        runCatching {
            val f = file ?: return
            if (f.exists() && f.length() > MAX) f.writeText("…\n" + f.readText().takeLast(KEEP).substringAfter('\n'))
            f.appendText("${clock.format(Date())} $line\n")
        }
    }

    /** a block of lines under one time stamp (a full report) */
    fun block(title: String, body: String) = add("$title\n" + body.trimEnd().lines().joinToString("\n") { "    $it" })

    @Synchronized
    fun text(): String = runCatching { file?.takeIf { it.exists() }?.readText() }.getOrNull().orEmpty()

    @Synchronized
    fun clear() { runCatching { file?.delete() } }

    fun size(): Int = runCatching { file?.takeIf { it.exists() }?.length()?.toInt() }.getOrNull() ?: 0

    /** what Android recorded of the app's last ends (API 30+): a native crash shows here as a signal */
    fun exitReasons(ctx: android.content.Context, since: Long): List<String> = runCatching {
        val am = ctx.getSystemService(android.content.Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        am.getHistoricalProcessExitReasons(ctx.packageName, 0, 6).filter { it.timestamp > since }.map { r ->
            val why = when (r.reason) {
                android.app.ApplicationExitInfo.REASON_CRASH -> "CRASH (Java)"
                android.app.ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH NATIF (le moteur)"
                android.app.ApplicationExitInfo.REASON_ANR -> "ANR (l'app ne répondait plus)"
                android.app.ApplicationExitInfo.REASON_LOW_MEMORY -> "manque de mémoire"
                android.app.ApplicationExitInfo.REASON_EXIT_SELF -> "fin normale"
                android.app.ApplicationExitInfo.REASON_USER_REQUESTED -> "fermée par l'utilisateur"
                android.app.ApplicationExitInfo.REASON_SIGNALED -> "signal ${r.status}"
                else -> "raison ${r.reason}"
            }
            "${SimpleDateFormat("dd/MM HH:mm:ss", Locale.US).format(Date(r.timestamp))} $why · ${r.description.orEmpty()}"
        }
    }.getOrDefault(emptyList())
}
