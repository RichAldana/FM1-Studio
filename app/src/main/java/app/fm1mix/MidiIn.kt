package app.fm1mix

import android.content.Context
import android.media.midi.*
import android.os.Handler

/**
 * Forwards every byte sent by every MIDI device plugged into the phone (the FM-1 over USB, a
 * controller...) to the native engine, which decides what to do with it (see Native.setMidiMode).
 * It only counts the MIDI clock ticks, to show whether a clock arrives.
 */
class MidiIn(ctx: Context) {
    @Volatile var lastClockMs = 0L
    @Volatile var clockCount = 0L
    /** OCT- (-1) or OCT+ (+1) pressed on a plugged FM-1 lending its panel (PANEL MIDI: note 0 / 1 on channel 15) */
    var onPanelOct: ((Int) -> Unit)? = null
    /** while the firmware manager talks to the FM-1 (a flash, a backup): what it sends is not the emulated one's */
    @Volatile var paused = false
    /** a MIDI device was opened: the names it goes by (name, product, manufacturer), from the main thread's handler */
    var onDevice: ((List<String>) -> Unit)? = null
    /** teaching a controller: the next note or CC heard goes here (set to null once taken) */
    @Volatile var learner: ((MidiProfiles.Heard) -> Unit)? = null
    /** a plugged controller's CC that belongs to a fader of the faders panel: (fader, value) */
    @Volatile var faders: ((Int, Int) -> Unit)? = null
    /**
     * Several FM-1s (beta, step 2): whose clock, Start and Stop are heard ([clockFrom] false: taken out of its bytes),
     * and where the leading FM-1's go ([relay], to the other FM-1s). null (the default): every device as always, the
     * ports listened to as before. Read when a device is opened: [connect] again after a change.
     */
    @Volatile var clockFrom: ((MidiDeviceInfo) -> Boolean)? = null
    @Volatile var relay: ((Byte, Long) -> Unit)? = null
    private val rxOf = HashMap<MidiOutputPort, MidiReceiver>()

    /** a device's bytes with its clock taken out (not the leader), or relayed (the leader), then as any device's */
    private inner class Strip(private val leads: Boolean) : MidiReceiver() {
        private val tmp = ByteArray(1024)
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            var n = 0
            for (i in offset until offset + minOf(count, tmp.size)) {
                val b = msg[i]
                val u = b.toInt() and 0xFF
                if (u == 0xF8 || u == 0xFA || u == 0xFB || u == 0xFC) {
                    if (!leads) continue
                    relay?.invoke(b, timestamp)
                }
                tmp[n++] = b
            }
            if (n > 0) receiver.send(tmp, 0, n, timestamp)
        }
    }

    /** the names of the devices plugged now, one list each */
    private val known = mutableListOf<List<String>>()
    fun deviceNames(): List<List<String>> = synchronized(known) { known.toList() }

    private val mm = ctx.getSystemService(Context.MIDI_SERVICE) as MidiManager
    private val devices = mutableListOf<MidiDevice>()
    private val ports = mutableListOf<MidiOutputPort>()
    /** counts each connect(): a device that opens after a close() (or a newer connect()) is closed, not listened to */
    @Volatile private var gen = 0
    private var callback: MidiManager.DeviceCallback? = null

    private val receiver = object : MidiReceiver() {
        private val tmp = ByteArray(1024)
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            if (paused) return
            val n = minOf(count, tmp.size)
            System.arraycopy(msg, offset, tmp, 0, n)
            for (i in 0 until n) {
                if (tmp[i] == 0xF8.toByte()) { clockCount++; lastClockMs = System.currentTimeMillis() }
                else if (tmp[i] == 0x9E.toByte() && i + 2 < n && tmp[i + 2] > 0 && (tmp[i + 1] == 0.toByte() || tmp[i + 1] == 1.toByte()))
                    onPanelOct?.invoke(if (tmp[i + 1] == 0.toByte()) -1 else 1)
            }
            // (teaching: the control touched is taken by the screen, it does not play the panel)
            learner?.let { l -> MidiProfiles.hear(tmp, n)?.let { h -> learner = null; l(h); return } }
            // the faders panel's CCs: they move the screen's faders and reach the firmware from there
            var len = n
            faders?.let { f -> len = Faders.takeOut(tmp, n, f); if (len == 0) return }
            Native.midiAt(tmp, len, timestamp)     // (when it came: the clock is evened out from there)
        }
    }

    @Suppress("DEPRECATION")
    fun connect(handler: Handler) {
        close()   // (never twice: a second listener on the same port doubles every tick of the clock)
        val g = ++gen
        mm.devices.forEach { open(it, handler, g) }
        val cb = object : MidiManager.DeviceCallback() {
            override fun onDeviceAdded(info: MidiDeviceInfo) = open(info, handler, g)
            override fun onDeviceRemoved(info: MidiDeviceInfo) {
                val n = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME)
                synchronized(known) { known.removeAll { it.firstOrNull() == n } }
            }
        }
        callback = cb
        mm.registerDeviceCallback(cb, handler)
    }

    private fun open(info: MidiDeviceInfo, handler: Handler, g: Int) {
        if (info.outputPortCount == 0) return   // nothing sends to us
        val pr = info.properties
        val names = listOf(MidiDeviceInfo.PROPERTY_NAME, MidiDeviceInfo.PROPERTY_PRODUCT, MidiDeviceInfo.PROPERTY_MANUFACTURER)
            .mapNotNull { pr.getString(it)?.takeIf { s -> s.isNotBlank() } }.distinct()
        synchronized(known) { known.add(names) }
        handler.post { onDevice?.invoke(names) }
        mm.openDevice(info, { dev ->
            if (dev != null) {
                synchronized(devices) {
                    if (g != gen) { runCatching { dev.close() }; return@openDevice }
                    // (the same device twice: one listener only)
                    if (devices.any { it.info.id == dev.info.id }) { runCatching { dev.close() }; return@openDevice }
                    val cf = clockFrom
                    val rx = if (cf == null) receiver else Strip(cf(info))
                    dev.openOutputPort(0)?.let { it.connect(rx); ports += it; if (rx !== receiver) rxOf[it] = rx }
                    devices += dev
                }
            }
        }, handler)
    }

    fun close() {
        gen++
        callback?.let { mm.unregisterDeviceCallback(it) }
        callback = null
        synchronized(devices) {
            ports.forEach { runCatching { it.disconnect(rxOf[it] ?: receiver) }; runCatching { it.close() } }; ports.clear(); rxOf.clear()
            devices.forEach { runCatching { it.close() } }; devices.clear()
        }
        synchronized(known) { known.clear() }
    }
}
