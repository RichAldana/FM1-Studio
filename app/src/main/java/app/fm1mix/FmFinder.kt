// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix: RichAldana
package app.fm1mix

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler

/**
 * Multi-sources, step 1b (beta): telling the plugged FM-1s apart by their MIDI. All FM-1s share one USB identity
 * (1209:0001), so the user presses a key on the one to recognise; the MIDI port it comes from is linked to its USB
 * device (PROPERTY_USB_DEVICE), which gives the identity to keep ([Sources.Ident]).
 *
 * It listens only while the assistant is on screen (and for [LISTEN_MS] at most), through receivers of its own: the
 * app's normal MIDI path ([MidiIn]) is not touched, so with one FM-1 nothing changes.
 */
class FmFinder(private val ctx: Context) {
    /** a key (any note, CC, program... except the clock) was pressed on this USB device */
    var onHeard: ((Sources.Ident) -> Unit)? = null
    private val mm = ctx.getSystemService(Context.MIDI_SERVICE) as MidiManager
    private val um = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
    private val devices = mutableListOf<MidiDevice>()
    private val ports = mutableListOf<Pair<MidiOutputPort, MidiReceiver>>()
    @Volatile private var gen = 0
    @Volatile var running = false
        private set
    private var stopper: Runnable? = null
    private var handler: Handler? = null

    fun identOf(d: UsbDevice): Sources.Ident {
        val serial = if (um.hasPermission(d)) runCatching { d.serialNumber ?: "" }.getOrDefault("") else ""
        return Sources.Ident(d.vendorId, d.productId, runCatching { d.productName ?: "" }.getOrDefault(""),
            runCatching { d.manufacturerName ?: "" }.getOrDefault(""), serial, d.deviceName)
    }

    fun start(h: Handler) {
        stop()
        running = true
        handler = h
        val g = ++gen
        for (info in mm.devices) {
            if (info.type != MidiDeviceInfo.TYPE_USB || info.outputPortCount == 0) continue
            val usb = usbOf(info) ?: continue
            if (!Fm1Id.looksLikeFm1(usb.vendorId, usb.productId, runCatching { usb.productName ?: "" }.getOrDefault(""), true)) continue
            mm.openDevice(info, { dev ->
                if (dev == null) return@openDevice
                synchronized(devices) {
                    if (g != gen) { runCatching { dev.close() }; return@openDevice }
                    val port = dev.openOutputPort(0)
                    if (port == null) { runCatching { dev.close() }; return@openDevice }
                    val rx = object : MidiReceiver() {
                        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
                            if (g != gen || !heardKey(msg, offset, count)) return
                            val id = identOf(usb)
                            h.post { if (g == gen) onHeard?.invoke(id) }
                        }
                    }
                    port.connect(rx)
                    ports += port to rx
                    devices += dev
                }
            }, h)
        }
        val s = Runnable { stop() }
        stopper = s
        h.postDelayed(s, LISTEN_MS)
    }

    fun stop() {
        gen++
        running = false
        stopper?.let { handler?.removeCallbacks(it) }
        stopper = null
        synchronized(devices) {
            ports.forEach { (p, r) -> runCatching { p.disconnect(r) }; runCatching { p.close() } }; ports.clear()
            devices.forEach { runCatching { it.close() } }; devices.clear()
        }
    }

    companion object {
        const val LISTEN_MS = 90_000L

        /** the USB device a MIDI port belongs to (null: not USB, or Android does not say) */
        @Suppress("DEPRECATION")
        fun usbOf(info: MidiDeviceInfo): UsbDevice? = runCatching { info.properties.getParcelable<UsbDevice>(MidiDeviceInfo.PROPERTY_USB_DEVICE) }.getOrNull()

        /** is there a channel message (note, CC, program, bend...) in these bytes: not the clock, not active sensing */
        fun heardKey(msg: ByteArray, offset: Int, count: Int): Boolean {
            for (i in offset until offset + count) {
                val b = msg[i].toInt() and 0xFF
                if (b in 0x80..0xEF) {
                    // (a note on with velocity 0 is a note off: not a key pressed)
                    if (b in 0x90..0x9F && i + 2 < offset + count && (msg[i + 2].toInt() and 0xFF) == 0) continue
                    return true
                }
            }
            return false
        }
    }
}
