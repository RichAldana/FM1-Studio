package app.fm1mix

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Recording the app's sound to WAV in Music/FM1 Mix (Android's standard place for audio: any music, file or DAW app
 * finds it there; no storage permission needed). The files stay hidden ("pending") while they are written, and get
 * their final name when the recording stops. The writing itself is native (native/src/recorder.rs).
 */
class Recorder(private val ctx: Context) {
    companion object {
        const val FOLDER = "FM1 Mix"
        /** the sources a recording can hold, a bit each (one file per source): the mix as heard, the emulated FM-1 and the
         *  real one as they come (before the faders), the loops' strip */
        const val SRC_MIX = 1
        const val SRC_EMU = 2
        const val SRC_EXT = 4
        const val SRC_LOOPS = 8
        const val SRC_RADIO = 16
        /** the phone's microphone (0.55, MicIn.kt): recorded only, not in the mix */
        const val SRC_MIC = 32
        /** in file order; the number is what the engine takes (Native.recStart: 0 mix, 1 emulated, 2 real, 3 loops, 4 radio, 5 microphone) */
        val SOURCES = intArrayOf(SRC_MIX, SRC_EMU, SRC_EXT, SRC_LOOPS, SRC_RADIO, SRC_MIC)
        fun engineCode(src: Int) = when (src) { SRC_EMU -> 1; SRC_EXT -> 2; SRC_LOOPS -> 3; SRC_RADIO -> 4; SRC_MIC -> 5; else -> 0 }
        fun sourceName(src: Int) = when (src) {
            SRC_MIX -> tr("mix", "mix"); SRC_EMU -> tr("émulé", "emulated"); SRC_EXT -> "FM-1"; SRC_RADIO -> tr("radio", "radio")
            SRC_MIC -> micName; else -> tr("boucles", "loops")
        }
        /** the microphone's name in the files and on the screen: which one is set (the activity keeps it) */
        var micName = tr("micro du téléphone", "phone mic")

        /** the sources [bits] holds, in file order; the mix alone when it holds none */
        fun listOf(bits: Int): List<Int> = SOURCES.filter { bits and it != 0 }.ifEmpty { kotlin.collections.listOf(SRC_MIX) }
        val BITS = intArrayOf(16, 24, 32)
        val RATES = intArrayOf(44100, 48000)
        val CHANNELS = intArrayOf(2, 1)

        /** A name a file can have: no path separators or characters Android's storage refuses. */
        fun clean(name: String): String =
            name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(100)
                .ifEmpty { "FM1 Mix" }
    }

    /** What to record, and how (set from the settings, read when a recording starts). */
    var sources = SRC_MIX
    var bits = 16
    var rate = 44100
    var channels = 2
    /** the bars to record (0: no limit: it goes on until stopped), and whether the start waits for the bar or the first note */
    var bars = 0
    var armed = true
    /** the microphone, read while a recording that takes it (a source, or the armed start's trigger) is on */
    val mic = MicIn()
    /** the armed start waits for the microphone (set by the activity from the trigger chosen) */
    var micTrigger = false
    /** which microphone: the phone's own (false) or a plugged one (true); the FM-1's USB input, never taken as one */
    var micExternal = false
    /** the voice in the mix's file: its gain (0 = off); the microphone then runs for the whole recording */
    var voiceGain = 0f
    var fm1InputId: () -> Int? = { null }
    /** what the microphone said when it would not start ("" when fine) */
    var micError = ""
        private set

    /** A file of the recording in progress: its entry, and the end of its name ("" for the mix). */
    private class Part(val uri: Uri, val suffix: String)
    private var parts: List<Part> = emptyList()
    var defaultName = ""
        private set
    /** Writing now (after [stop], the files wait for [keep] or [discard]). */
    var recording = false
        private set
    private val stats = LongArray(3)

    private val cr get() = ctx.contentResolver
    private val collection: Uri get() = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    private fun newEntry(display: String): Uri? {
        val v = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, display)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/" + FOLDER)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        return cr.insert(collection, v)
    }

    /** Start recording now. "" or an error. */
    fun start(): String {
        if (recording) return ""
        if (parts.isNotEmpty()) keep(defaultName)      // (a previous one never named: kept as it was)
        defaultName = "FM1 Mix " + SimpleDateFormat("yyyy-MM-dd HH-mm-ss", Locale.ROOT).format(Date())
        val srcs = listOf(sources)
        val suffixes = if (srcs == kotlin.collections.listOf(SRC_MIX)) kotlin.collections.listOf("") else srcs.map { " - " + sourceName(it) }
        val made = ArrayList<Part>()
        val fds = ArrayList<Int>()
        try {
            for (s in suffixes) {
                val uri = newEntry("$defaultName$s.wav") ?: throw IllegalStateException(tr("Musique/$FOLDER inaccessible", "Music/$FOLDER not reachable"))
                made += Part(uri, s)
                val pfd = cr.openFileDescriptor(uri, "rw") ?: throw IllegalStateException(tr("fichier inaccessible", "file not reachable"))
                fds += pfd.detachFd()                      // the native writer owns and closes it
            }
        } catch (e: Exception) {
            fds.forEach { runCatching { android.os.ParcelFileDescriptor.adoptFd(it).close() } }
            made.forEach { runCatching { cr.delete(it.uri, null, null) } }
            return e.message ?: tr("erreur", "error")
        }
        val voice = voiceGain > 0f && sources and SRC_MIX != 0
        Native.micMixGain(if (voice) voiceGain else 0f)
        // 0.87: one microphone choice, made here: a plugged one (headset, USB, Bluetooth) when there is one, else the phone's
        micExternal = MicIn.pick(ctx, true, fm1InputId()) != null
        micName = if (micExternal) tr("micro branché", "plugged mic") else tr("micro du téléphone", "phone mic")
        micError = if (sources and SRC_MIC != 0 || voice || (armed && micTrigger)) mic.start(ctx, micExternal, fm1InputId()) else ""
        val err = Native.recStart(fds.toIntArray(), srcs.map { engineCode(it) }.toIntArray(), bits, rate, channels, if (armed) 1 else 0, bars)
        if (err.isNotEmpty()) {
            mic.stop()
            made.forEach { runCatching { cr.delete(it.uri, null, null) } }
            return err
        }
        parts = made
        recording = true
        return ""
    }

    /**
     * Where the recording is: 0 not recording, 1 waiting (armed: the next bar if something moves, else the first note),
     * 2 recording, 3 its length reached (the app stops it).
     */
    fun phase(): Int {
        if (!recording) return 0
        Native.recStats(stats)
        return stats[2].toInt().coerceIn(1, 3).let { if (it == 1) 2 else if (it == 2) 1 else 3 }
    }

    /** Seconds recorded so far. */
    fun seconds(): Long {
        if (!recording) return 0
        Native.recStats(stats)
        return stats[0] / 44100
    }

    /** Blocks lost because the storage was too slow (should stay 0). */
    fun dropped(): Long {
        if (!recording) return 0
        Native.recStats(stats)
        return stats[1]
    }

    /** Stop writing. The files stay hidden until [keep] or [discard]. "" or an error. */
    fun stop(): String {
        if (!recording) return ""
        recording = false
        val r = Native.recStop()
        mic.stop()
        return r
    }

    /** The files of the last recording kept (the mix, or the two tracks). */
    var lastKept: List<Uri> = emptyList()
        private set

    /**
     * Give the files their name ([name] for the mix; "[name] - émulé", "[name] - FM-1" for two tracks) and show them, in
     * [family]'s folder of the sound bank (null: loose in Music/FM1 Mix, as before 0.71).
     */
    fun keep(name: String, family: SoundBank.Family? = null, only: Set<Int>? = null): String {
        val base = clean(name)
        // 0.87.2: [only]: the tracks to keep (their numbers in [trackLabels]); the others are deleted. One track kept
        // takes the name as typed, with no " - micro" after it; several need it to tell them apart.
        val all = parts
        val kept = all.withIndex().filter { only == null || it.index in only }.map { it.value }
        all.withIndex().filter { only != null && it.index !in only }.forEach { runCatching { cr.delete(it.value.uri, null, null) } }
        for (p in kept) {
            val v = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$base${if (kept.size > 1) p.suffix else ""}.wav")
                if (family != null) put(MediaStore.Audio.Media.RELATIVE_PATH, SoundBank.relPath(family))
                put(MediaStore.Audio.Media.IS_PENDING, 0)
            }
            runCatching { cr.update(p.uri, v, null, null) }
        }
        lastKept = kept.map { it.uri }
        val n = kept.size
        parts = emptyList()
        return "Musique/$FOLDER/" + (family?.let { it.folder + "/" } ?: "") + base + if (n > 1) tr(" ($n pistes)", " ($n tracks)") else ".wav"
    }

    /** 0.87.2: the tracks of the take waiting to be kept ("Mix", "émulé", "FM-1", "micro"…), to tick which ones to keep */
    val trackLabels: List<String> get() = parts.map { it.suffix.removePrefix(" - ").ifEmpty { "Mix" } }

    fun discard() {
        parts.forEach { runCatching { cr.delete(it.uri, null, null) } }
        parts = emptyList()
    }
}
