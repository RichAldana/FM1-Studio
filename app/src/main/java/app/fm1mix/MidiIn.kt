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
    /** the names of the devices plugged now, one list each */
    private val known = mutableListOf<List<String>>()
    fun deviceNames(): List<List<String>> = synchronized(known) { known.toList() }

    private val mm = ctx.getSystemService(Context.MIDI_SERVICE) as MidiManager
    private val devices = mutableListOf<MidiDevice>()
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
        mm.devices.forEach { open(it, handler) }
        val cb = object : MidiManager.DeviceCallback() {
            override fun onDeviceAdded(info: MidiDeviceInfo) = open(info, handler)
            override fun onDeviceRemoved(info: MidiDeviceInfo) {
                val n = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME)
                synchronized(known) { known.removeAll { it.firstOrNull() == n } }
            }
        }
        callback = cb
        mm.registerDeviceCallback(cb, handler)
    }

    private fun open(info: MidiDeviceInfo, handler: Handler) {
        if (info.outputPortCount == 0) return   // nothing sends to us
        val pr = info.properties
        val names = listOf(MidiDeviceInfo.PROPERTY_NAME, MidiDeviceInfo.PROPERTY_PRODUCT, MidiDeviceInfo.PROPERTY_MANUFACTURER)
            .mapNotNull { pr.getString(it)?.takeIf { s -> s.isNotBlank() } }.distinct()
        synchronized(known) { known.add(names) }
        handler.post { onDevice?.invoke(names) }
        mm.openDevice(info, { dev ->
            if (dev != null) {
                dev.openOutputPort(0)?.connect(receiver)
                synchronized(devices) { devices += dev }
            }
        }, handler)
    }

    fun close() {
        callback?.let { mm.unregisterDeviceCallback(it) }
        synchronized(devices) { devices.forEach { runCatching { it.close() } }; devices.clear() }
    }
}
