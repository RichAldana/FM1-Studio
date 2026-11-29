package app.fm1mix

private fun mp3Frame(br: Int = 9, sr: Int = 0, pad: Int = 0, fill: Int = 7): ByteArray {
    // MPEG1 layer III, 128 kbit/s, 44.1 kHz: 417 or 418 bytes
    val len = 144 * 128000 / 44100 + pad
    val f = ByteArray(len) { fill.toByte() }
    f[0] = 0xFF.toByte(); f[1] = 0xFB.toByte(); f[2] = ((br shl 4) or (sr shl 2) or (pad shl 1)).toByte(); f[3] = 0x00
    return f
}

private fun adtsFrame(payload: Int, crc: Boolean = false): ByteArray {
    val hlen = if (crc) 9 else 7
    val flen = hlen + payload
    val f = ByteArray(flen) { 5 }
    f[0] = 0xFF.toByte(); f[1] = (if (crc) 0xF0 else 0xF1).toByte()
    f[2] = ((1 shl 6) or (4 shl 2) or 0).toByte()         // AAC-LC, 44.1 kHz, channel config high bit 0
    f[3] = ((2 shl 6) or (flen shr 11)).toByte()           // 2 channels
    f[4] = ((flen shr 3) and 0xFF).toByte()
    f[5] = (((flen and 7) shl 5) or 0x1F).toByte(); f[6] = 0xFC.toByte()
    return f
}

fun checkStreamFrames() {
    check(StreamFrames.kindOf("audio/mpeg", ByteArray(0)) == StreamFrames.MP3, "audio/mpeg is MP3")
    check(StreamFrames.kindOf("audio/aacp", ByteArray(0)) == StreamFrames.ADTS, "audio/aacp is AAC")
    check(StreamFrames.kindOf("audio/ogg", ByteArray(0)) == 0 && StreamFrames.kindOf("application/vnd.apple.mpegurl", ByteArray(0)) == 0, "Ogg and HLS are refused")
    check(StreamFrames.kindOf(null, mp3Frame()) == StreamFrames.MP3 && StreamFrames.kindOf("", adtsFrame(100)) == StreamFrames.ADTS, "no type: the first bytes tell")

    // MP3: three frames in odd-sized pieces, with an ID3 tag in front and noise in the middle
    val id3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, 0, 0, 0, 0, 20) + ByteArray(20) { 1 }
    val frames = listOf(mp3Frame(), mp3Frame(pad = 1), mp3Frame(), mp3Frame())
    val stream = id3 + frames[0] + frames[1] + byteArrayOf(1, 2, 3) + frames[2] + frames[3]
    val sp = StreamFrames(StreamFrames.MP3)
    val got = ArrayList<StreamFrames.Frame>()
    var i = 0
    while (i < stream.size) { val n = minOf(333, stream.size - i); got += sp.feed(stream.copyOfRange(i, i + n), n); i += n }
    check(got.size == 2, "the frames come out; the one before the noise and the last (no next head yet) are held back: ${got.size}")
    check(got[0].data.size == 417 && StreamFrames(StreamFrames.MP3).feed(mp3Frame(pad = 1) + mp3Frame(), 835).first().data.size == 418, "lengths follow the padding bit")
    check(sp.rate == 44100 && sp.channels == 2, "rate and channels read from the head")

    // ADTS: the payload comes out without the head, the config is built
    val a = StreamFrames(StreamFrames.ADTS)
    val ad = adtsFrame(120) + adtsFrame(80, crc = true) + adtsFrame(100) + adtsFrame(100)
    val o = a.feed(ad, ad.size)
    check(o.size == 3 && o[0].data.size == 120 && o[1].data.size == 80 - 0, "AAC payloads without their heads: ${o.map { it.data.size }}")
    check(a.rate == 44100 && a.channels == 2, "AAC rate and channels")
    check(a.config!!.size == 2 && (a.config!![0].toInt() and 0xF8) shr 3 == 2, "the config says AAC-LC")
    // garbage never makes a frame
    check(StreamFrames(StreamFrames.MP3).feed(ByteArray(5000), 5000).isEmpty(), "silence bytes are skipped")
}
