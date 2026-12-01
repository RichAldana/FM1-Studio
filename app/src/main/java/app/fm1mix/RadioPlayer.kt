package app.fm1mix

/*
 * FM1 Mix, the web radio: reads a stream, decodes it, hands 44.1 kHz stereo to the mixer's radio strip.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

import android.media.MediaCodec
import android.media.MediaFormat
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

/**
 * Plays a web radio into the mixer (native/src/radio.rs): the stream is read over HTTP, cut into frames
 * ([StreamFrames]), decoded by the phone's own decoder (MediaCodec, MP3 and AAC), brought to 44.1 kHz stereo and pushed.
 * From there it is heard with the rest and can be recorded as a source of its own. It reconnects a few times if the
 * stream is cut. One station at a time.
 */
class RadioPlayer(private val appVersion: String, private val onChange: () -> Unit) {
    companion object {
        const val STOPPED = 0
        const val CONNECTING = 1
        const val PLAYING = 2
        const val FAILED = 3
    }

    @Volatile var state = STOPPED
        private set
    @Volatile var message = ""
        private set
    @Volatile var station = ""
        private set
    @Volatile private var run = 0                       // which start is current (a stale thread ends itself)
    private var thread: Thread? = null

    fun start(name: String, url: String, volumePct: Int) {
        stop()
        val me = ++run
        station = name
        set(CONNECTING, "")
        Native.radioSet(true, if (mute) 0 else volumePct)
        thread = Thread({ loop(me, url) }, "radio").also { it.isDaemon = true; it.start() }
    }

    fun stop() {
        run++
        thread?.interrupt()
        thread = null
        Native.radioSet(false, 100)
        if (state != STOPPED) set(STOPPED, "")
    }

    /** the mixer's strip turned off: the radio plays on, silent */
    @Volatile var mute = false
    fun volume(pct: Int) { if (state != STOPPED) Native.radioSet(true, if (mute) 0 else pct) }

    private fun set(s: Int, m: String) { state = s; message = m; onChange() }

    private fun loop(me: Int, url0: String) {
        var tries = 0
        while (me == run) {
            try {
                play(me, url0)
                if (me != run) return
                throw java.io.IOException(tr("flux terminé", "stream ended"))
            } catch (e: InterruptedException) { return } catch (e: Exception) {
                if (me != run) return
                tries++
                if (tries > 3) { set(FAILED, e.message ?: e.toString()); return }
                set(CONNECTING, tr("reconnexion ($tries)…", "reconnecting ($tries)…"))
                try { Thread.sleep(2000) } catch (x: InterruptedException) { return }
            }
        }
    }

    private class Opened(val conn: HttpURLConnection, val stream: InputStream, val type: String?, val metaint: Int)

    /** the address, following the redirects by hand (http to https too, which the system does not follow) */
    private fun open(url0: String): Opened {
        var url = url0
        repeat(6) {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 10000; c.instanceFollowRedirects = false
            c.setRequestProperty("User-Agent", "FM1Mix/$appVersion")
            c.setRequestProperty("Icy-MetaData", "0")
            val code = c.responseCode
            if (code in 300..399) { url = URL(URL(url), c.getHeaderField("Location") ?: throw java.io.IOException("redirection sans adresse")).toString(); c.disconnect(); return@repeat }
            if (code !in 200..299) { c.disconnect(); throw java.io.IOException("HTTP $code") }
            return Opened(c, c.inputStream, c.contentType, c.getHeaderField("icy-metaint")?.toIntOrNull() ?: 0)
        }
        throw java.io.IOException(tr("trop de redirections", "too many redirects"))
    }

    /** the first address of a playlist (.m3u, .pls) */
    private fun fromPlaylist(text: String): String? =
        text.lineSequence().map { it.trim() }.mapNotNull { l ->
            when {
                l.startsWith("http://", true) || l.startsWith("https://", true) -> l
                l.startsWith("File1=", true) -> l.substringAfter('=').trim()
                else -> null
            }
        }.firstOrNull()

    private fun play(me: Int, url0: String) {
        var o = open(url0)
        var head = ByteArray(4096)
        var got = readFully(o.stream, head)
        var kind = StreamFrames.kindOf(o.type, head.copyOf(got))
        val t = (o.type ?: "").lowercase()
        if (kind == 0 && (t.contains("mpegurl") || t.contains("scpls") || url0.endsWith(".m3u", true) || url0.endsWith(".pls", true))) {
            val next = fromPlaylist(String(head, 0, got, Charsets.ISO_8859_1)) ?: throw java.io.IOException(tr("liste de lecture vide", "empty playlist"))
            o.conn.disconnect()
            o = open(next)
            head = ByteArray(4096); got = readFully(o.stream, head)
            kind = StreamFrames.kindOf(o.type, head.copyOf(got))
        }
        if (kind == 0) { o.conn.disconnect(); throw java.io.IOException(tr("format non pris en charge (MP3 ou AAC seulement)", "unsupported format (MP3 or AAC only)")) }
        val frames = StreamFrames(kind)
        val dec = Decoder(kind)
        try {
            var toMeta = o.metaint
            fun feed(b: ByteArray, n: Int) {
                for (f in frames.feed(b, n)) {
                    if (me != run) throw InterruptedException()
                    dec.decode(frames, f.data, me)
                }
            }
            feed(head, got)
            val buf = ByteArray(8192)
            while (me == run) {
                val n = o.stream.read(buf)
                if (n < 0) return
                if (o.metaint > 0) {                       // (metadata inside the audio, when the server sends it anyway)
                    var i = 0
                    while (i < n) {
                        if (toMeta == 0) {
                            val skip = (buf[i].toInt() and 0xFF) * 16 + 1
                            i += skip; toMeta = o.metaint; continue
                        }
                        val k = minOf(toMeta, n - i)
                        feed(buf.copyOfRange(i, i + k), k)
                        i += k; toMeta -= k
                    }
                } else feed(buf, n)
            }
        } finally {
            dec.release()
            runCatching { o.conn.disconnect() }
        }
    }

    private fun readFully(s: InputStream, b: ByteArray): Int {
        var n = 0
        while (n < b.size) { val r = s.read(b, n, b.size - n); if (r < 0) break; n += r; if (n >= 1024) break }
        return n
    }

    /** The decoder, and the way from what it gives to 44.1 kHz stereo. */
    private inner class Decoder(val kind: Int) {
        private var codec: MediaCodec? = null
        private val info = MediaCodec.BufferInfo()
        private var pts = 0L
        private var outRate = 0
        private var outCh = 2
        // (resampled to 44.1 kHz in the native code since 0.48: radio.rs, a windowed sinc)
        private var pre = ArrayList<Short>()               // the first moments, kept until there is a little ahead
        private var primed = false

        fun decode(sf: StreamFrames, data: ByteArray, me: Int) {
            var c = codec
            if (c == null) {
                val mime = if (kind == StreamFrames.MP3) MediaFormat.MIMETYPE_AUDIO_MPEG else MediaFormat.MIMETYPE_AUDIO_AAC
                val fmt = MediaFormat.createAudioFormat(mime, sf.rate.coerceAtLeast(8000), sf.channels.coerceIn(1, 2))
                sf.config?.let { fmt.setByteBuffer("csd-0", ByteBuffer.wrap(it)) }
                if (kind == StreamFrames.ADTS) fmt.setInteger(MediaFormat.KEY_AAC_PROFILE, 2)
                c = MediaCodec.createDecoderByType(mime)
                c.configure(fmt, null, null, 0)
                c.start()
                codec = c
                outRate = sf.rate
            }
            val i = c.dequeueInputBuffer(20000)
            if (i >= 0) {
                val ib = c.getInputBuffer(i)!!
                ib.clear(); ib.put(data)
                c.queueInputBuffer(i, 0, data.size, pts, 0)
                pts += 26000
            }
            while (true) {
                val o = c.dequeueOutputBuffer(info, 0)
                when {
                    o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val f = c.outputFormat
                        outRate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        outCh = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
                    }
                    o >= 0 -> {
                        val ob = c.getOutputBuffer(o)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val sh = ob.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer()
                        val pcm = ShortArray(sh.remaining()); sh.get(pcm)
                        c.releaseOutputBuffer(o, false)
                        push(pcm, me)
                    }
                    else -> break
                }
            }
        }

        private fun push(pcm: ShortArray, me: Int) {
            if (outRate <= 0 || pcm.isEmpty()) return
            if (!primed) {                                 // about 0.3 s ahead before the first sound, so it does not stutter at the start
                for (v in pcm) pre.add(v)
                if (pre.size < outRate / 3 * outCh) return
                primed = true
                val all = ShortArray(pre.size) { pre[it] }
                pre = ArrayList()
                send(all, all.size, me)
                set(PLAYING, "")
                return
            }
            send(pcm, pcm.size, me)
        }

        /** to the strip, at the decoder's own rate and channels (the native code makes it 44.1 kHz stereo) */
        private fun send(a: ShortArray, n: Int, me: Int) {
            while (me == run && Native.radioQueuedMs() > 1500) Thread.sleep(20)   // the stream runs ahead: wait
            if (me == run) Native.radioPushAt(a, n, outRate, outCh)
        }

        fun release() { runCatching { codec?.stop() }; runCatching { codec?.release() }; codec = null }
    }
}
