package app.fm1mix

import android.content.Context
import android.media.*
import android.os.Handler
import android.os.Looper

/**
 * Output, where [target] says:
 *  - OUT_PHONE (since 0.49): the native AAudio stream (native/src/out.rs) at the phone's own rate (48 kHz on
 *    most), its callback mixing and resampling: Android neither resamples it nor takes its slower path. If AAudio
 *    refuses to open, the AudioTrack below plays on the phone instead.
 *  - OUT_FM1: one AudioTrack (44.1 kHz stereo, the only rate the FM-1 takes) fed by Native.readMixed.
 * Only one of the two reads the engine at a time. The AudioTrack's targets:
 *  - OUT_FM1: to the FM-1 over USB. Android picks it by itself as soon as a USB audio device is plugged in, and
 *    fm1-base (LOOM-8) plays what the phone sends on its speaker and headphones, mixed with its own sound. The FM-1's
 *    own sound is then NOT sent back to it (it would play twice, the second copy late).
 *  - OUT_PHONE: to the phone (Bluetooth headphones if connected, else wired headphones, else the speaker), with the
 *    emulated FM-1 and the captured real one mixed.
 * Input: an AudioRecord on the FM-1's USB audio device: channels 1 and 2 (the master, also with LOOM-8's 10 channels),
 * into Native.pushCapture; opened again when the FM-1 is plugged in after the start. When the phone offers no USB input
 * at all (a Pixel 8a), the FM-1 is read straight from USB instead (UsbAudioIn, native/src/usbin.rs).
 */
class AudioIo(private val ctx: Context) {
    companion object {
        const val OUT_FM1 = 0
        const val OUT_PHONE = 1
    }

    @Volatile var gEmu = 1f
        set(v) { field = v; pushGains() }
    @Volatile var gExt = 1f
        set(v) { field = v; pushGains() }
    /** the phone's output mixes the real FM-1 at its volume, heard and recorded alike */
    private fun pushGains() = Native.outGains(gEmu, gExt, gExt)
    /** the phone's output is the native AAudio stream (out.rs), on [nativeDevice]; its "rate burst buffer exclusive
     *  lowLatency device" in [nativeInfo] */
    @Volatile private var nativeOut = false
    private var nativeDevice = -1
    @Volatile private var nativeInfo = ""
    /** why AAudio was not used last time ("" when it was) */
    @Volatile var nativeError = ""
        private set
    private var watch: Thread? = null
    /** Where the sound goes (OUT_FM1 / OUT_PHONE); set [target] then call [route] to apply it while running. */
    @Volatile var target = OUT_FM1
    @Volatile private var running = false
    @Volatile private var track: AudioTrack? = null
    @Volatile private var rec: AudioRecord? = null
    private var outThread: Thread? = null
    private var inThread: Thread? = null
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    /** The FM-1 read straight from USB (UsbAudioIn): when Android offers no USB input, or [ownDriver]. */
    private val usbIn = UsbAudioIn(ctx)
    /** several FM-1s (beta, step 1c): the second FM-1's own reader; idle unless [setSecond] names one */
    private val usbIn2 = UsbAudioIn(ctx, second = true)
    @Volatile private var secondOf: ((android.hardware.usb.UsbDevice) -> Boolean)? = null

    /**
     * Several FM-1s (beta): [isB] tells the second FM-1 among the plugged ones; it is read by its own reader, and the
     * first reader leaves it alone. null (one FM-1, the default): the second reader stops, the first takes any FM-1,
     * as always. Called now and then: (re)starts the second reader while the sound runs.
     */
    fun setSecond(isB: ((android.hardware.usb.UsbDevice) -> Boolean)?) {
        if (isB == null) {
            if (secondOf != null) { secondOf = null; usbIn.pick = null; usbIn2.pick = null; usbIn2.stop() }
            return
        }
        secondOf = isB
        usbIn.pick = { !isB(it) }
        usbIn2.pick = isB
        if (running && !usbIn2.active && !usbIn2.waiting && usbIn2.candidate() != null) usbIn2.start()
        else if (usbIn2.active) usbIn2.status()       // (cleans a reader that stopped: unplugged)
    }

    val secondActive get() = usbIn2.active
    fun secondStatus(): String = usbIn2.status()
    /**
     * The FM-1 is read by the app's own driver even when Android offers it as an input: a Pixel 8a offers it since
     * Android 16, and its capture comes out crackling, metallic and muffled (the app's driver, used on that phone
     * before, was clean). Since 0.29 whatever the output: played on the FM-1 too. Taking the FM-1's audio input from
     * Android may take its USB output away with it on some phones: then [ownBreaksOutput], and Android's input again.
     */
    @Volatile var ownDriver = true
    /** reading the FM-1 ourselves took Android's USB output to it away (seen once): played on the FM-1, Android's
     *  input is used again, until the app starts again */
    @Volatile private var ownBreaksOutput = false

    /** The capture again (the output changed: the driver to use may change with it). */
    fun restartCapture() { if (running) Thread { stopCapture(); startCapture() }.start() }
    private val main = Handler(Looper.getMainLooper())

    private val rate = 44100
    private val frames = 256

    /** Re-route when a device comes or goes (the FM-1 plugged in, Bluetooth headphones connected...). */
    private val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
            route()
            if (added.any { isUsb(it) }) Thread { startCapture() }.start()
        }
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
            // our driver holds the FM-1's input, and Android's output to it went with it: give the input back
            if (target == OUT_FM1 && usbIn.active && usbIn.candidate() != null && removed.any { isUsb(it) && it.isSink }) {
                ownBreaksOutput = true
                Thread { stopCapture(); startCapture() }.start()
                main.post { captureState = tr("le pilote de l'app retirait la sortie vers le FM-1 : capture rendue à Android (si le son ne revient pas sur le FM-1, rebranche le câble)",
                    "the app's driver took the output to the FM-1 away: capture given back to Android (if the sound does not come back on the FM-1, replug the cable)") }
            }
            route()
            if (removed.any { isUsb(it) }) {
                // the FM-1 really gone; claiming its audio interface must not stop what reads it
                if (usbIn.candidate() == null) { stopCapture(); captureState = tr("FM-1 débranché", "FM-1 unplugged") }
                else if (rec != null && removed.any { isUsb(it) && it.isSource }) { stopCapture(); captureState = tr("entrée USB retirée par Android", "USB input removed by Android") }
            }
        }
    }

    private fun isUsb(d: AudioDeviceInfo) =
        d.type == AudioDeviceInfo.TYPE_USB_DEVICE || d.type == AudioDeviceInfo.TYPE_USB_HEADSET

    /** the names of the plugged USB devices that are FM-1s (Fm1Id: identity, name, a MIDI interface) */
    private fun fm1Names(): List<String> {
        val um = ctx.getSystemService(Context.USB_SERVICE) as android.hardware.usb.UsbManager
        return um.deviceList.values.filter { d ->
            val midi = (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == 1 && d.getInterface(it).interfaceSubclass == 3 }
            val name = runCatching { d.productName ?: "" }.getOrDefault("")
            Fm1Id.looksLikeFm1(d.vendorId, d.productId, name, midi)
        }.mapNotNull { d -> runCatching { d.productName }.getOrNull() }
    }

    /** a USB audio device that is the FM-1 (not a headset or a USB-C headphone output) */
    private fun isFm1(d: AudioDeviceInfo): Boolean = isUsb(d) && Fm1Id.isOneOf(d.productName?.toString() ?: "", fm1Names())

    /** The FM-1's USB audio input, if one is plugged in (a USB headset's microphone is never taken). */
    fun usbInput(): AudioDeviceInfo? = am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { isFm1(it) }

    /**
     * Several FM-1s (beta, step 1d): which of the FM-1 outputs Android offers is the target; null (the default, one
     * FM-1): the first one, as always.
     */
    @Volatile var outPick: ((List<AudioDeviceInfo>) -> AudioDeviceInfo?)? = null

    /** the FM-1 outputs Android offers now */
    fun fm1Outputs(): List<AudioDeviceInfo> = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { isFm1(it) }

    /** the output the sound goes to now (its id), -1 none */
    fun currentOutputId(): Int = outputFor(target)?.id ?: -1

    /** The output for [t]: the FM-1's USB device, or the phone's best (Bluetooth, wired, then the speaker). */
    private fun outputFor(t: Int): AudioDeviceInfo? {
        val outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        if (t == OUT_FM1) {
            outPick?.let { p -> p(outs.filter { isFm1(it) })?.let { return it } }
            return outs.firstOrNull { isFm1(it) }
        }
        // on the phone: what is plugged in first (a USB headphone output, then wired: the least delay), then Bluetooth
        // (LE Audio before classic), then the speaker
        outs.firstOrNull { isUsb(it) && !isFm1(it) }?.let { return it }
        val order = intArrayOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        )
        for (type in order) outs.firstOrNull { it.type == type }?.let { return it }
        return null
    }

    /** Apply [target] to the running output (the device it plays on may have changed too). */
    fun route() = applyOutput()

    /** the phone's output as opened: "AAudio 48 kHz · MMAP · 2×96" ("" when it is not AAudio) */
    fun nativeSummary(): String {
        if (!nativeOut) return ""
        val p = nativeInfo.split(" ").mapNotNull { it.toIntOrNull() }
        if (p.size < 6) return "AAudio"
        val v = IntArray(6); Native.outTune(v)
        val buf = if (v[0] == 1) v[2] else p[2]
        return "AAudio ${p[0] / 1000.0} kHz · " + (if (p[3] == 1) "MMAP" else tr("partagé", "shared")) +
            " · ${buf / p[1].coerceAtLeast(1)}×${p[1]}" + (if (v[3] > 0) tr(" · ${v[3]} coupure(s)", " · ${v[3]} dropout(s)") else "")
    }

    /** What Android sees of the FM-1 over USB, for a diagnosis: each USB audio device, its direction, channels, rates. */
    fun usbReport(): String {
        val lines = ArrayList<String>()
        for ((flag, dir) in listOf(AudioManager.GET_DEVICES_INPUTS to tr("entrée", "input"), AudioManager.GET_DEVICES_OUTPUTS to tr("sortie", "output"))) {
            for (d in am.getDevices(flag)) {
                if (!isUsb(d)) continue
                val ch = d.channelCounts.joinToString(",").ifEmpty { "?" }
                val sr = d.sampleRates.joinToString(",").ifEmpty { "?" }
                lines += tr("$dir USB « ${d.productName} » : canaux $ch, fréquences $sr", "$dir USB \"${d.productName}\": channels $ch, rates $sr")
            }
        }
        if (lines.isEmpty()) lines += tr("Android ne voit aucun appareil audio USB.", "Android sees no USB audio device.")
        if (lines.none { it.startsWith(tr("sortie", "output")) }) lines += tr("Pas de sortie USB : le FM-1 ne peut pas jouer le son du téléphone.", "No USB output: the FM-1 cannot play the phone's sound.")
        if (lines.none { it.startsWith(tr("entrée", "input")) }) lines += tr("Android ne propose pas d'entrée USB : l'appli lit le FM-1 avec son pilote intégré.", "Android offers no USB input: the app reads the FM-1 with its built-in driver.")
        lines += tr("Sortie actuelle : ${outputName()}", "Current output: ${outputName()}")
        return lines.joinToString("\n")
    }

    /** What the sound plays on now, for the screen. */
    fun outputName(): String {
        val d = (if (nativeOut) am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == nativeDevice } else track?.routedDevice)
            ?: return if (nativeOut) tr("téléphone", "phone") else "–"
        return when (d.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> tr("haut-parleur du téléphone", "phone speaker")
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth ${d.productName}"
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE ${d.productName}"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> tr("casque filaire", "wired headphones")
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET ->
                if (isFm1(d)) "FM-1 (USB)" else tr("casque USB ${Fm1Id.bare(d.productName?.toString() ?: "")}", "USB headset ${Fm1Id.bare(d.productName?.toString() ?: "")}")
            else -> d.productName.toString()
        }
    }

    /** Raw audio when the phone offers it (no gain control, no noise reduction on the FM-1's sound), else
     *  VOICE_RECOGNITION: Android requires that one flat, without gain control or noise reduction. (MIC, before 0.28,
     *  let some phones treat the FM-1 as a voice: crackling, metallic, muffled.) */
    private fun captureSource(): Int =
        if (am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true")
            MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION

    private fun sourceName(s: Int) = if (s == MediaRecorder.AudioSource.UNPROCESSED) "UNPROCESSED" else "VOICE_RECOGNITION"

    /** what the phone may still put on the capture (noise suppression, gain control, echo cancelling): switched off,
     *  kept until the capture stops */
    private val plainFx = ArrayList<android.media.audiofx.AudioEffect>()
    private fun plainCapture(session: Int) {
        plainFx.forEach { runCatching { it.release() } }      // (a format tried before this one)
        plainFx.clear()
        runCatching { if (android.media.audiofx.NoiseSuppressor.isAvailable()) android.media.audiofx.NoiseSuppressor.create(session)?.let { it.enabled = false; plainFx += it } }
        runCatching { if (android.media.audiofx.AutomaticGainControl.isAvailable()) android.media.audiofx.AutomaticGainControl.create(session)?.let { it.enabled = false; plainFx += it } }
        runCatching { if (android.media.audiofx.AcousticEchoCanceler.isAvailable()) android.media.audiofx.AcousticEchoCanceler.create(session)?.let { it.enabled = false; plainFx += it } }
    }

    fun start(allowCapture: Boolean): String {
        if (running) return "already running"
        running = true
        pushGains()
        applyOutput()
        am.registerAudioDeviceCallback(devices, main)
        // the native output, looked at twice a second: a burst more of buffer after it ran dry (out.rs), opened again
        // when it died (headphones pulled, another app took the output)
        watch = Thread({
            val v = IntArray(6)
            while (running) {
                try { Thread.sleep(500) } catch (e: InterruptedException) { break }
                if (!nativeOut) continue
                Native.outTune(v)
                if (v[0] == 0 || v[1] == 1) main.post { applyOutput(true) }
            }
        }, "fm1-out-watch").also { it.start() }

        captureAllowed = allowCapture
        captureState = tr("capture : recherche du FM-1…", "capture: looking for the FM-1…")
        Thread { startCapture() }.start()            // (it may wait on Android's routing: not on the screen's thread)
        return captureState
    }

    /**
     * The output for [target]: on the phone, the native AAudio stream on the phone's best output (opened again when
     * that changes, or when [force]); on the FM-1, the AudioTrack at 44.1 kHz. One stops before the other starts.
     */
    @Synchronized
    private fun applyOutput(force: Boolean = false) {
        if (!running) return
        if (target == OUT_PHONE) {
            val id = outputFor(OUT_PHONE)?.id ?: 0
            if (nativeOut && id == nativeDevice && !force) return
            stopTrack()
            val r = Native.outStart(id)
            if (!r.startsWith("!")) {
                nativeOut = true; nativeDevice = id; nativeInfo = r; nativeError = ""
                return
            }
            nativeOut = false; nativeError = r.drop(1)       // AAudio refused: the AudioTrack plays on the phone
        } else if (nativeOut) {
            Native.outStop(); nativeOut = false
        }
        if (track == null) startTrack()
        track?.setPreferredDevice(outputFor(target))
    }

    /** the AudioTrack at 44.1 kHz and the thread that fills it */
    private fun startTrack() {
        val minOut = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            )
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            // (room for 2048 frames, 2 blocks used at first: it grows by a block each time the output runs dry, as the
            //  phone's AAudio stream does, instead of staying at two blocks whatever the phone's scheduling)
            .setBufferSizeInBytes(maxOf(minOut, frames * 4 * 8))
            .build()
        runCatching { t.bufferSizeInFrames = maxOf(minOut / 4, frames * 2) }
        track = t
        written = 0
        trackUnderruns = 0
        trackBufferFrames = t.bufferSizeInFrames
        t.setPreferredDevice(outputFor(target))
        t.play()
        outThread = Thread({
            // (the audio thread of the system's own level: a Java priority alone leaves it behind the decoder and the network)
            runCatching { android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO) }
            val buf = ShortArray(frames * 2)
            var blocks = 0
            var seen = 0
            while (running && track === t) {
                if (++blocks % 128 == 0) {                       // (about every 0.75 s)
                    val u = runCatching { t.underrunCount }.getOrDefault(seen)
                    if (u > seen) {
                        seen = u; trackUnderruns = u
                        // it ran dry: one more block of room, up to what was made (no going back down: a hiccup is worse than 6 ms)
                        runCatching { t.bufferSizeInFrames = minOf(t.bufferSizeInFrames + frames, t.bufferCapacityInFrames) }
                        trackBufferFrames = t.bufferSizeInFrames
                    }
                }
                // to the FM-1: only the emulated one (the FM-1 already plays its own sound)
                val gx = if (target == OUT_FM1) 0f else gExt
                Native.readMixed(buf, gEmu, gx, gExt)   // (a recording keeps the real FM-1)
                if (track !== t) break
                t.write(buf, 0, buf.size)   // blocking: paces the loop
                written += frames
            }
        }, "fm1-out").also { it.priority = Thread.MAX_PRIORITY; it.start() }
    }

    private fun stopTrack() {
        val t = track ?: return
        track = null                                 // the filling thread ends on its next turn
        runCatching { t.pause(); t.flush() }         // (and a blocked write returns)
        runCatching { outThread?.join(500) }
        runCatching { t.stop(); t.release() }
        outThread = null
    }

    /** frames handed to the output since its start (for its latency) */
    @Volatile private var written = 0L
    /** the AudioTrack's runs dry since it started, and its buffer now (frames): for Mesurer (0.57.2) */
    @Volatile var trackUnderruns = 0
        private set
    @Volatile var trackBufferFrames = 0
        private set

    /**
     * How long a frame written now takes to be heard (ms), from the output's timestamp: what is still in Android's
     * buffers and the device's own delay as Android knows it (a Bluetooth speaker adds more than it says). Null when
     * the output gives no timestamp yet.
     */
    fun outLatencyMs(): Float? {
        if (nativeOut) return Native.outLatencyMs().takeIf { it >= 0f }
        val t = track ?: return null
        val ts = android.media.AudioTimestamp()
        if (!runCatching { t.getTimestamp(ts) }.getOrDefault(false)) return null
        val now = System.nanoTime()
        val played = ts.framePosition + (now - ts.nanoTime) * rate / 1_000_000_000.0
        val ms = ((written - played) / rate * 1000.0).toFloat()
        return if (ms in 0f..2000f) ms else null
    }

    @Volatile private var captureAllowed = false
    /** Samples (stereo, so 2 a frame) taken from the FM-1 since the start: the screen turns it into a rate. */
    @Volatile private var androidSamples = 0L
    val capturedSamples: Long get() = androidSamples + usbIn.samples()
    /** What the capture is doing, for the screen (the built-in driver's own state while it is the one reading). */
    fun captureStatus(): String = if (usbIn.active) usbIn.status() else captureState

    /** What the capture was last told (see captureStatus). */
    @Volatile var captureState = ""
        private set

    /** Open the FM-1's USB input with the first format that works (CaptureFormat.tries), and read it. */
    @Synchronized
    fun startCapture(): String {
        if (!running || rec != null || usbIn.active) return captureStatus()
        if (!captureAllowed) { captureState = tr("capture non autorisée", "capture not allowed"); return captureState }
        val own = ownDriver && (target == OUT_PHONE || !ownBreaksOutput) && usbIn.candidate() != null
        val dev = usbInput()
        if (dev == null || own) {                     // read the FM-1 ourselves (Android offers no USB input, or [ownDriver])
            captureState = usbIn.start()
            // (ours failed, and Android has an input: Android's, below)
            if (usbIn.active || usbIn.waiting || dev == null) return captureState
        }
        val errors = ArrayList<String>()
        for (t in CaptureFormat.tries(dev.channelCounts)) {
            val fmt = AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            if (t.indexMask) fmt.setChannelIndexMask(CaptureFormat.indexMask(t.channels))
            else fmt.setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            val r = try {
                AudioRecord.Builder()
                    .setAudioSource(captureSource())
                    .setAudioFormat(fmt.build())
                    .setBufferSizeInBytes(frames * 2 * t.channels * 8)
                    .build()
            } catch (e: Exception) {
                errors += tr("$t : ${e.message}", "$t: ${e.message}")
                continue
            }
            if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); errors += tr("$t : refusé", "$t: refused"); continue }
            r.setPreferredDevice(dev)
            plainCapture(r.audioSessionId)
            try { r.startRecording() } catch (e: Exception) { r.release(); errors += tr("$t : ${e.message}", "$t: ${e.message}"); continue }
            if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) { r.release(); errors += tr("$t : ne démarre pas", "$t: does not start"); continue }
            // Android may fall back on the phone's microphone when the USB driver refuses a format: then try the next
            var routed = r.routedDevice
            var waited = 0
            while (routed == null && waited < 400) { Thread.sleep(20); waited += 20; routed = r.routedDevice }
            if (routed != null && !isUsb(routed)) {
                runCatching { r.stop() }; r.release()
                errors += tr("$t : pris sur ${routed.productName}", "$t: taken from ${routed.productName}")
                continue
            }
            rec = r
            val n = t.channels
            inThread = Thread({
                val raw = ShortArray(frames * n)
                val st = ShortArray(frames * 2)
                while (running && rec === r) {
                    val got = r.read(raw, 0, raw.size)   // blocking
                    if (got < 0) { captureState = tr("capture : erreur de lecture $got", "capture: read error $got"); break }
                    val m = CaptureFormat.firstTwo(raw, got, n, st)
                    if (m > 0) { Native.pushCapture(st, m); androidSamples += m }
                }
            }, "fm1-in").also { it.priority = Thread.MAX_PRIORITY; it.start() }
            captureState = "capture $t · " + sourceName(captureSource())
            return captureState
        }
        captureState = tr("capture impossible (", "capture failed (") + errors.joinToString(" ; ") + ")"
        return captureState
    }

    @Synchronized
    private fun stopCapture() {
        usbIn.stop()
        val r = rec ?: return
        rec = null                                   // the reading thread ends on its next turn
        runCatching { r.stop() }                     // (and a blocked read returns)
        runCatching { inThread?.join(500) }
        runCatching { r.release() }
        plainFx.forEach { runCatching { it.release() } }
        plainFx.clear()
        inThread = null
    }

    fun stop() {
        running = false
        runCatching { am.unregisterAudioDeviceCallback(devices) }
        runCatching { watch?.interrupt() }
        watch = null
        if (nativeOut) { Native.outStop(); nativeOut = false }
        nativeDevice = -1
        stopTrack()
        stopCapture()
        usbIn2.stop()
    }
}
