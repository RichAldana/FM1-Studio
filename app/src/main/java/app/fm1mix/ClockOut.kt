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
        while (!quit) {
            if (!enabled) { close(); Native.extOutTake(buf); nap(50); continue }
            val n = Native.extOutTake(buf)
            if (n == 0) { nap(3); continue }
            for (k in 0 until n) {
                one[0] = buf[2 * k + 1].toByte()
                val at = buf[2 * k]
                if (!panel.sendAt(one, at)) {
                    val p = port ?: open()
                    if (p != null && runCatching { p.send(one, 0, 1, at) }.isFailure) close()
                }
            }
        }
        close()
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
