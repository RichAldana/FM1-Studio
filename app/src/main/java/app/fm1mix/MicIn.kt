// SPDX-License-Identifier: GPL-3.0-only
// FM1 Mix: RichAldana
package app.fm1mix

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * A microphone for the recorder (0.55): the phone's own (built in), or one plugged in (a headset, a USB microphone; never
 * the FM-1's USB audio, which is a source of its own), read at 44.1 kHz mono, unprocessed when the phone allows it (no
 * automatic gain, no echo cancelling: otherwise the sound is spoilt), else the plain microphone, and handed to the engine
 * (native/src/mic.rs) as it comes. It runs only while a recording that takes it is armed or running. It is recorded
 * only: not in the mix, not in the mixer (no feedback without headphones).
 */
class MicIn {
    @Volatile private var rec: AudioRecord? = null
    @Volatile private var thread: Thread? = null
    @Volatile private var go = false
    /** which input it opened, for the screen ("" while off) */
    @Volatile var shown = ""
        private set

    companion object {
        /** the built-in microphones, and the ones that can be plugged in (wired headset, USB, Bluetooth headset) */
        private val BUILT_IN = setOf(AudioDeviceInfo.TYPE_BUILTIN_MIC)
        private val PLUGGED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_LINE_ANALOG)

        /** the microphone wanted: the phone's ([external] false) or a plugged one, the FM-1's input ([fm1Id]) left out */
        fun pick(ctx: Context, external: Boolean, fm1Id: Int?): AudioDeviceInfo? {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val ins = am.getDevices(AudioManager.GET_DEVICES_INPUTS).filter { it.id != fm1Id }
            return if (external) ins.firstOrNull { it.type in PLUGGED } else ins.firstOrNull { it.type in BUILT_IN }
        }

        /** its name for the screen */
        fun label(d: AudioDeviceInfo?, external: Boolean): String =
            if (!external) tr("micro du téléphone", "phone's microphone")
            else tr("micro branché", "plugged microphone") + (d?.productName?.toString()?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
    }

    /**
     * Start reading the phone's own microphone ([external] false) or a plugged one (the FM-1's input, [fm1Id], is never
     * taken). "" or why not (none plugged, refused by the phone).
     */
    @SuppressLint("MissingPermission")   // (checked by the caller: MainActivity asks for RECORD_AUDIO)
    fun start(ctx: Context, external: Boolean, fm1Id: Int?): String {
        if (rec != null) return ""
        val dev = pick(ctx, external, fm1Id)
        if (external && dev == null) return tr("aucun micro branché (casque, USB)", "no microphone plugged in (headset, USB)")
        val rate = 44100
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return tr("micro indisponible", "microphone unavailable")
        var why = ""
        for ((src, name) in listOf(MediaRecorder.AudioSource.UNPROCESSED to tr("micro (sans traitement)", "microphone (unprocessed)"),
                                   MediaRecorder.AudioSource.MIC to tr("micro", "microphone"))) {
            val r = runCatching { AudioRecord(src, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096) * 2) }.getOrNull()
            if (r == null || r.state != AudioRecord.STATE_INITIALIZED) { r?.release(); why = tr("refusé", "refused"); continue }
            // (the one wanted, not where Android would route it: a headset plugged in would otherwise take the phone's place)
            if (dev != null) r.setPreferredDevice(dev)
            runCatching { r.startRecording() }
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { r.release(); why = tr("ne démarre pas", "does not start"); continue }
            rec = r; shown = label(dev, external) + if (src == MediaRecorder.AudioSource.MIC) "" else tr(", sans traitement", ", unprocessed")
            break
        }
        val r = rec ?: return tr("micro : $why", "microphone: $why")
        Native.micOn(true)
        go = true
        thread = Thread({
            val buf = ShortArray(1024)
            while (go) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) Native.micPush(buf, n, 1) else if (n < 0) break
            }
        }, "mic").apply { priority = Thread.MAX_PRIORITY; start() }
        return ""
    }

    fun stop() {
        go = false
        Native.micOn(false)
        thread?.let { runCatching { it.join(300) } }
        thread = null
        rec?.let { runCatching { it.stop() }; it.release() }
        rec = null
        shown = ""
    }

    val running get() = rec != null
}
