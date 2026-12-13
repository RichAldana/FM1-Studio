/*
 * FM1 Mix: a finished sound in a lighter file (0.86.0). A copy of a WAV of the bank as FLAC (without loss), AAC (.m4a)
 * or Opus (.ogg), next to the original, which is left as it is (a loop that plays it keeps playing it).
 * AAC and Opus are Android's own encoders (MediaCodec, MediaMuxer); FLAC is the engine's (the one the projects use).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.nio.ByteOrder

object AudioExport {
    /** one choice offered: [kind] flac | aac | opus, [kbps] 0 for FLAC */
    class Option(val kind: String, val kbps: Int) {
        val ext get() = when (kind) { "flac" -> "flac"; "aac" -> "m4a"; else -> "ogg" }
        val mime get() = when (kind) { "flac" -> "audio/flac"; "aac" -> "audio/mp4"; else -> "audio/ogg" }
        val title get() = when (kind) { "flac" -> "FLAC"; "aac" -> "AAC (.m4a) · $kbps kb/s"; else -> "Opus (.ogg) · $kbps kb/s" }
        /** about how many bytes it will weigh, for a sound of [ms] and [wavSize] bytes */
        fun about(ms: Long, wavSize: Long): Long = if (kind == "flac") wavSize * 55 / 100 else kbps * 125L * ms / 1000
    }

    val OPTIONS = listOf(Option("flac", 0), Option("aac", 256), Option("aac", 192), Option("aac", 128),
        Option("opus", 160), Option("opus", 128), Option("opus", 96))

    /** the sound at [src] written as [opt] into the folder [rel] (MediaStore's RELATIVE_PATH) as [stem].ext. Blocking. Returns the file's name and size. */
    fun export(ctx: Context, src: Uri, rel: String, stem: String, opt: Option): Pair<String, Long> {
        val bytes = ctx.contentResolver.openInputStream(src)?.use { it.readBytes() }
            ?: throw IllegalStateException(tr("Son illisible", "Unreadable sound"))
        val snd = WavIO.read(bytes)
        val ch = snd.channels.coerceIn(1, 2)
        // (more than two channels: the first two)
        val pcm = ShortArray(snd.frames * ch)
        for (f in 0 until snd.frames) for (c in 0 until ch) {
            val v = snd.data[f * snd.channels + c]
            pcm[f * ch + c] = (v * 32767f).coerceIn(-32768f, 32767f).toInt().toShort()
        }
        val tmp = File(ctx.cacheDir, "export-${System.nanoTime()}.${opt.ext}")
        try {
            when (opt.kind) {
                "flac" -> tmp.writeBytes(Native.flacEncode(pcm, ch, snd.rate) ?: throw IllegalStateException(tr("FLAC impossible", "FLAC failed")))
                "aac" -> encode(pcm, ch, snd.rate, MediaFormat.MIMETYPE_AUDIO_AAC, opt.kbps, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, tmp)
                else -> {
                    // (Android's Opus encoder takes 8, 12, 16, 24 or 48 kHz: 48 kHz for everything above)
                    val r48 = if (snd.rate == 48000) pcm else resample(pcm, ch, snd.rate, 48000)
                    encode(r48, ch, 48000, MediaFormat.MIMETYPE_AUDIO_OPUS, opt.kbps, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG, tmp)
                }
            }
            val v = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "$stem.${opt.ext}")
                put(MediaStore.Audio.Media.MIME_TYPE, opt.mime)
                put(MediaStore.Audio.Media.RELATIVE_PATH, rel)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val coll = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = ctx.contentResolver.insert(coll, v) ?: throw IllegalStateException(tr("Dossier inaccessible", "Folder not reachable"))
            try {
                ctx.contentResolver.openOutputStream(uri)!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) { runCatching { ctx.contentResolver.delete(uri, null, null) }; throw e }
            var name = "$stem.${opt.ext}"
            ctx.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) name = it.getString(0) }
            return name to tmp.length()
        } finally { tmp.delete() }
    }

    /** linear resampling of interleaved 16-bit [pcm] from [from] to [to] Hz */
    fun resample(pcm: ShortArray, ch: Int, from: Int, to: Int): ShortArray {
        val frames = pcm.size / ch
        val n = (frames.toLong() * to / from).toInt()
        val out = ShortArray(n * ch)
        for (i in 0 until n) {
            val p = i.toDouble() * from / to
            val a = p.toInt().coerceAtMost(frames - 1)
            val b = (a + 1).coerceAtMost(frames - 1)
            val t = (p - a).toFloat()
            for (c in 0 until ch) out[i * ch + c] = (pcm[a * ch + c] * (1 - t) + pcm[b * ch + c] * t).toInt().toShort()
        }
        return out
    }

    private fun encode(pcm: ShortArray, ch: Int, rate: Int, mime: String, kbps: Int, container: Int, out: File) {
        val fmt = MediaFormat.createAudioFormat(mime, rate, ch).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, kbps * 1000)
            if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
        }
        val codec = MediaCodec.createEncoderByType(mime)
        var muxer: MediaMuxer? = null
        var started = false
        try {
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(out.path, container)
            var track = -1
            var pos = 0
            var eos = false
            var done = false
            val info = MediaCodec.BufferInfo()
            fun pts(p: Int) = p / ch * 1_000_000L / rate
            while (!done) {
                if (!eos) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val b = codec.getInputBuffer(i)!!
                        b.clear()
                        val n = minOf(pcm.size - pos, b.capacity() / 2 / ch * ch)
                        if (n <= 0) { codec.queueInputBuffer(i, 0, 0, pts(pos), MediaCodec.BUFFER_FLAG_END_OF_STREAM); eos = true }
                        else {
                            b.order(ByteOrder.nativeOrder()).asShortBuffer().put(pcm, pos, n)
                            codec.queueInputBuffer(i, 0, n * 2, pts(pos), 0)
                            pos += n
                        }
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> { track = muxer.addTrack(codec.outputFormat); muxer.start(); started = true }
                    o >= 0 -> {
                        val ob = codec.getOutputBuffer(o)!!
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (info.size > 0 && started) { ob.position(info.offset); ob.limit(info.offset + info.size); muxer.writeSampleData(track, ob, info) }
                        codec.releaseOutputBuffer(o, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }; runCatching { codec.release() }
            if (started) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }

    /** the exports' folder, beside the families: Music/FM1 Mix/Export/ */
    /** 0.89: [pcm] (interleaved 16-bit stereo, 44.1 kHz) as "[stem].wav" in [rel] (a folder of Music/FM1 Mix): its uri and its name */
    fun saveWav(ctx: Context, stem: String, pcm: ShortArray, rel: String): Pair<android.net.Uri, String> {
        val v = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$stem.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, rel)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val coll = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = ctx.contentResolver.insert(coll, v) ?: throw IllegalStateException(tr("Dossier inaccessible", "Folder not reachable"))
        try {
            ctx.contentResolver.openOutputStream(uri)!!.use { o -> o.write(WavIO.write(FloatArray(pcm.size) { pcm[it] / 32768f }, 2, 44100, 16)) }
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) { runCatching { ctx.contentResolver.delete(uri, null, null) }; throw e }
        var name = "$stem.wav"
        ctx.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) name = it.getString(0) }
        return uri to name
    }

    const val EXPORT = "Export"
    fun exportRel() = Environment.DIRECTORY_MUSIC + "/" + Recorder.FOLDER + "/" + EXPORT + "/"
}
