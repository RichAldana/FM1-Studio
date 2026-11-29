package app.fm1mix

/*
 * FM1 Mix, the web radio's stream cut into frames (no Android in here, so it is checked on a computer).
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */

/**
 * A radio stream (Icecast, Shoutcast) is a long run of audio frames with no file around it. The phone's decoder wants
 * one frame at a time, so this finds them: MP3 (layer III, MPEG 1, 2 and 2.5) or AAC in ADTS (what the "aac" and "aac+"
 * streams are). Bytes go in as they come; whole frames come out. A damaged stretch is skipped to the next frame.
 */
class StreamFrames(val kind: Int) {
    companion object {
        const val MP3 = 1
        const val ADTS = 2

        private val MP3_BITRATE_V1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
        private val MP3_BITRATE_V2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
        private val MP3_RATE = arrayOf(intArrayOf(44100, 48000, 32000, 0), intArrayOf(22050, 24000, 16000, 0), intArrayOf(11025, 12000, 8000, 0))
        val ADTS_RATE = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350, 0, 0, 0)

        /** the kind of stream, from the Content-Type the server gave or, failing that, the first bytes; 0 when unknown (Ogg, HLS...) */
        fun kindOf(contentType: String?, head: ByteArray): Int {
            val t = (contentType ?: "").lowercase()
            if (t.contains("ogg") || t.contains("opus") || t.contains("mpegurl") || t.contains("x-scpls")) return 0
            if (t.contains("mpeg") || t.contains("mp3")) return MP3
            if (t.contains("aac")) return ADTS
            // (no usable type: the first bytes tell; an ID3 tag in front means MP3)
            if (head.size >= 3 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte()) return MP3
            for (i in 0 until head.size - 1) {
                val b0 = head[i].toInt() and 0xFF
                val b1 = head[i + 1].toInt() and 0xFF
                if (b0 == 0xFF && (b1 and 0xE0) == 0xE0) return if ((b1 and 0x06) == 0) ADTS else if ((b1 and 0x06) == 0x02) MP3 else 0
            }
            return 0
        }
    }

    /** one frame as the decoder takes it: the whole MP3 frame, or the AAC payload without its ADTS header */
    class Frame(val data: ByteArray)

    var rate = 0
        private set
    var channels = 0
        private set
    /** AAC: the two bytes (AudioSpecificConfig) the decoder is started with; null until the first frame */
    var config: ByteArray? = null
        private set

    private var buf = ByteArray(8192)
    private var len = 0
    private var skipId3 = 0

    /** [n] bytes of [b] in; the whole frames now complete out */
    fun feed(b: ByteArray, n: Int): List<Frame> {
        if (len + n > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + n))
        System.arraycopy(b, 0, buf, len, n)
        len += n
        val out = ArrayList<Frame>()
        var pos = 0
        while (true) {
            if (skipId3 > 0) {                              // the rest of an ID3 tag
                val k = minOf(skipId3, len - pos)
                pos += k; skipId3 -= k
                if (skipId3 > 0) break
                continue
            }
            if (len - pos < 10) break
            if (kind == MP3 && buf[pos] == 'I'.code.toByte() && buf[pos + 1] == 'D'.code.toByte() && buf[pos + 2] == '3'.code.toByte()) {
                val size = ((buf[pos + 6].toInt() and 0x7F) shl 21) or ((buf[pos + 7].toInt() and 0x7F) shl 14) or
                    ((buf[pos + 8].toInt() and 0x7F) shl 7) or (buf[pos + 9].toInt() and 0x7F)
                skipId3 = 10 + size
                continue
            }
            val f = if (kind == MP3) mp3At(pos) else adtsAt(pos)
            if (f == null) { pos++; continue }               // not a frame head here: on
            val (flen, head) = f
            if (len - pos < flen + 2) break                  // wait for the whole frame and the next head
            // (the next head must follow, else it was a false start inside the audio)
            val next = if (kind == MP3) mp3At(pos + flen) else adtsAt(pos + flen)
            if (next == null) { pos++; continue }
            out.add(Frame(buf.copyOfRange(pos + head, pos + flen)))
            pos += flen
        }
        if (pos > 0) { System.arraycopy(buf, pos, buf, 0, len - pos); len -= pos }
        return out
    }

    /** (frame length, header length) of an MP3 frame head at [p], or null */
    private fun mp3At(p: Int): Pair<Int, Int>? {
        if (p + 4 > len) return null
        val b1 = buf[p + 1].toInt() and 0xFF
        val b2 = buf[p + 2].toInt() and 0xFF
        val b3 = buf[p + 3].toInt() and 0xFF
        if ((buf[p].toInt() and 0xFF) != 0xFF || (b1 and 0xE0) != 0xE0) return null
        val ver = (b1 shr 3) and 3                          // 3 MPEG1, 2 MPEG2, 0 MPEG2.5
        if (ver == 1 || ((b1 shr 1) and 3) != 1) return null   // layer III only
        val br = b2 shr 4
        val sr = (b2 shr 2) and 3
        if (br == 0 || br == 15 || sr == 3) return null
        val v1 = ver == 3
        val bitrate = (if (v1) MP3_BITRATE_V1 else MP3_BITRATE_V2)[br] * 1000
        val rate = MP3_RATE[if (v1) 0 else if (ver == 2) 1 else 2][sr]
        val pad = (b2 shr 1) and 1
        this.rate = rate
        this.channels = if (((b3 shr 6) and 3) == 3) 1 else 2
        return Pair((if (v1) 144 else 72) * bitrate / rate + pad, 0)
    }

    /** (frame length, header length) of an ADTS frame head at [p], or null; sets the decoder's config */
    private fun adtsAt(p: Int): Pair<Int, Int>? {
        if (p + 7 > len) return null
        val b1 = buf[p + 1].toInt() and 0xFF
        if ((buf[p].toInt() and 0xFF) != 0xFF || (b1 and 0xF6) != 0xF0) return null
        val b2 = buf[p + 2].toInt() and 0xFF
        val b3 = buf[p + 3].toInt() and 0xFF
        val b4 = buf[p + 4].toInt() and 0xFF
        val b5 = buf[p + 5].toInt() and 0xFF
        val profile = b2 shr 6
        val sfi = (b2 shr 2) and 0xF
        val ch = ((b2 and 1) shl 2) or (b3 shr 6)
        val flen = ((b3 and 3) shl 11) or (b4 shl 3) or (b5 shr 5)
        val hlen = if ((b1 and 1) == 0) 9 else 7             // a CRC follows the head when protection is on
        if (sfi > 12 || ch == 0 || flen < hlen + 1) return null
        rate = ADTS_RATE[sfi]
        channels = ch
        if (config == null) {
            val aot = profile + 1
            config = byteArrayOf(((aot shl 3) or (sfi shr 1)).toByte(), (((sfi and 1) shl 7) or (ch shl 3)).toByte())
        }
        return Pair(flen, hlen)
    }
}
