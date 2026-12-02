package app.fm1mix

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.os.Handler
import android.os.Looper

/**
 * The emulated FM-1's clock, Start and Stop out to the plugged FM-1, so it follows (0.31: the emulated one the
 * master, "the plugged FM-1 follows"). The engine says what to send and when (native/src/clock.rs: each byte timed for
 * when the emulated sound of it is heard, less the plugged one's lateness in the mix); Android delivers each byte at
 * its time (the timestamp of MidiInputPort.send).
 *
 * The FM-1's MIDI port is taken by one sender at a time: when the app already talks to it (PanelRemote: PANEL MIDI,
 * LEDs), the bytes go that way; else this opens the port itself, and gives it back once the clock is off.
 */
class ClockOut(private val ctx: Context, private val panel: PanelRemote) {
    @Volatile var enabled = false
    @Volatile private var quit = false
    private var thread: Thread? = null
    private var device: MidiDevice? = null
    private var port: MidiInputPort? = null
    private var lastTry = 0L
    private val main = Handler(Looper.getMainLooper())

    /**
     * Several FM-1s (beta, step 2): the FM-1s that get the clock (all but the leading one, and but the one lending its
     * panel: that one through [panel], when [panelIsTarget]); the emulated one's when [enabled], the leading FM-1's
     * through [relay]. null (the default, one FM-1): as always.
     */
    @Volatile var targets: ((MidiDeviceInfo) -> Boolean)? = null
    @Volatile var panelIsTarget = false
    private val relayQ = java.util.concurrent.ArrayBlockingQueue<Pair<Byte, Long>>(512)
    private val many = mutableListOf<Pair<MidiDevice, MidiInputPort>>()
    private val manyIds = HashSet<Int>()
    private var manyAt = 0L

    /** a byte of the leading FM-1's clock, to the others */
    fun relay(b: Byte, atNs: Long) { if (targets != null) relayQ.offer(Pair(b, atNs)) }

    fun start() {
        if (thread != null) return
        quit = false
        thread = Thread({ loop() }, "clock-out").apply { isDaemon = true; start() }
    }

    fun stop() {
        quit = true
        thread = null
    }

    private fun loop() {
        val buf = LongArray(256)
        val one = ByteArray(1)
        val msg = ByteArray(8)
        while (!quit) {
            val t = targets
            if (t != null) { stepMany(t, buf, one); continue }
            if (many.isNotEmpty()) closeMany()
            if (!enabled) { close(); Native.extOutTake(buf); nap(50); continue }
            val n = Native.extOutTake(buf)
            if (n == 0) { nap(3); continue }
            var k = 0
            while (k < n) {
                // (the bytes made at one time go as one message: a note is three bytes)
                val at = buf[2 * k]
                var e = k + 1
                while (e < n && e - k < msg.size && buf[2 * e] == at) e++
                for (i in k until e) msg[i - k] = buf[2 * i + 1].toByte()
                val len = e - k
                val bytes = if (len == 1) one.also { it[0] = msg[0] } else msg.copyOf(len)
                if (!panel.sendAt(bytes, at)) {
                    val p = port ?: open()
                    if (p != null && runCatching { p.send(bytes, 0, len, at) }.isFailure) close()
                }
                k = e
            }
        }
        close()
        closeMany()
    }

    private fun stepMany(t: (MidiDeviceInfo) -> Boolean, buf: LongArray, one: ByteArray) {
        if (port != null) close()
        val now = System.currentTimeMillis()
        if (now - manyAt > 1000) { manyAt = now; refreshMany(t) }
        var busy = false
        val n = Native.extOutTake(buf)
        if (enabled) {
            var k = 0
            while (k < n) {
                val at = buf[2 * k]
                var e = k + 1
                while (e < n && e - k < 8 && buf[2 * e] == at) e++
                sendAll(ByteArray(e - k) { buf[2 * (k + it) + 1].toByte() }, at)
                busy = true
                k = e
            }
        }
        var r = relayQ.poll()
        while (r != null) { one[0] = r.first; sendAll(one, r.second); busy = true; r = relayQ.poll() }
        if (!busy) nap(if (enabled) 3 else 5)
    }

    private fun sendAll(one: ByteArray, at: Long) {
        if (panelIsTarget) panel.sendAt(one, at)
        for ((_, p) in many) runCatching { p.send(one, 0, 1, at) }
    }

    /** the targets' ports: the new ones opened, the ones gone (or no longer targets) closed */
    @Suppress("DEPRECATION")
    private fun refreshMany(t: (MidiDeviceInfo) -> Boolean) {
        val mm = ctx.getSystemService(Context.MIDI_SERVICE) as MidiManager
        val want = mm.devices.filter { it.type == MidiDeviceInfo.TYPE_USB && it.inputPortCount > 0 && t(it) }
        val ids = want.map { it.id }.toSet()
        val it = many.iterator()
        while (it.hasNext()) {
            val (d, p) = it.next()
            if (d.info.id !in ids) { runCatching { p.close() }; runCatching { d.close() }; manyIds -= d.info.id; it.remove() }
        }
        for (info in want) {
            if (info.id in manyIds) continue
            val got = java.util.concurrent.LinkedBlockingQueue<Pair<MidiDevice?, Unit>>(1)
            mm.openDevice(info, { d -> got.offer(Pair(d, Unit)) }, main)
            val d = got.poll(1000, java.util.concurrent.TimeUnit.MILLISECONDS)?.first ?: continue
            val p = d.openInputPort(0)
            if (p == null) { runCatching { d.close() }; continue }
            many += d to p
            manyIds += info.id
        }
    }

    private fun closeMany() {
        many.forEach { (d, p) -> runCatching { p.close() }; runCatching { d.close() } }
        many.clear(); manyIds.clear(); relayQ.clear()
    }

    /** the plugged FM-1's MIDI port, opened by this (a second's wait between tries) */
    @Suppress("DEPRECATION")
    private fun open(): MidiInputPort? {
        val now = System.currentTimeMillis()
        if (now - lastTry < 1000) return null
        lastTry = now
        val mm = ctx.getSystemService(Context.MIDI_SERVICE) as MidiManager
        val info = mm.devices.firstOrNull { it.type == MidiDeviceInfo.TYPE_USB && it.inputPortCount > 0 } ?: return null
        val got = java.util.concurrent.LinkedBlockingQueue<Pair<MidiDevice?, Unit>>(1)
        mm.openDevice(info, { d -> got.offer(Pair(d, Unit)) }, main)
        val d = got.poll(1000, java.util.concurrent.TimeUnit.MILLISECONDS)?.first ?: return null
        val p = d.openInputPort(0)
        if (p == null) { runCatching { d.close() }; return null }
        device = d
        port = p
        return p
    }

    private fun close() {
        port?.let { runCatching { it.close() } }
        device?.let { runCatching { it.close() } }
        port = null
        device = null
    }

    private fun nap(ms: Long) = try { Thread.sleep(ms) } catch (e: InterruptedException) { }
}
