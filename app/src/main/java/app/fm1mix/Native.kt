package app.fm1mix

/** JNI to libfm1mix.so (native/src/jni_api.rs). */
object Native {
    /** why libfm1mix.so didn't load (then nothing below may be called), or null */
    var loadError: String? = null
        private set

    init {
        try { System.loadLibrary("fm1mix") } catch (e: Throwable) { loadError = e.toString() }
    }

    /** Boots a .fwsc package. [flash] is an image saved by [stop] (or null). Returns "" or an error. */
    external fun start(pkg: ByteArray, flash: ByteArray?, mhz: Int, newChip: Boolean): String

    /** Stops the machine; returns the flash image (patches and settings) to keep, or null. */
    external fun stop(): ByteArray?

    external fun key(id: Int, down: Boolean)
    /** A note key (matrix id 14..40) pressed with a velocity 1..127. */
    external fun keyVel(id: Int, vel: Int)
    external fun enc(enc: Int, clicks: Int)
    external fun pot(value: Int)
    external fun midi(bytes: ByteArray, len: Int)
    /** The same with when they arrived ([tNanos]: Android's MIDI timestamp, System.nanoTime's clock): the clock,
     *  Start and Stop reach the emulated firmware evenly spaced (native/src/clocksync.rs). */
    /** bytes straight to the firmware's MIDI IN, whatever the MIDI mode (the screen's faders) */
    external fun midiIn(bytes: ByteArray, len: Int)
    external fun midiAt(bytes: ByteArray, len: Int, tNanos: Long)
    /** MASTER as the plugged FM-1's panel last set it (0..1023), or -1 when unchanged since the last call */
    external fun potIn(): Int
    /** out = [the clock's spread as it came, as played to the emulated firmware (ms), how late its trend is put, the delay (ms)] */
    external fun clockInfo(out: FloatArray)
    /** out (10) = [held matrix ids 0..31, 32..63 (bits), each encoder's detents turned so far (8)]: what the plugged
     *  FM-1's panel presses and turns (PANEL MIDI, through the panel profile), for the screen's panel to show */
    external fun panelIn(out: IntArray)
    /** the loops follow the clock master's Start, Continue and Stop (native/src/loops.rs) */
    external fun loopFollow(on: Boolean)

    /** 0 = clock/transport only, 1 = everything to MIDI IN, 2 = panel (needs a fm1-map JSON profile). "" or error. */
    external fun setMidiMode(mode: Int, profileJson: String?): String
    /** out = [messages received, last message as 0xSSD1D2] (clock and transport not counted). */
    external fun midiInfo(out: IntArray)

    /** Fills [out] (stereo interleaved, 44.1 kHz) with emulator + captured audio. */
    /** [gExt]: the real FM-1 in what plays; [gExtRec]: in what is recorded (both the same unless it plays on the FM-1). */
    external fun readMixed(out: ShortArray, gEmu: Float, gExt: Float, gExtRec: Float): Int
    external fun pushCapture(buf: ShortArray, n: Int)

    external fun lcd(out: ShortArray)        // 240*240 RGB565
    external fun leds(out: FloatArray)       // 41
    external fun meters(out: FloatArray)     // [emulated, real] (0..1), or with 4: [.., what plays, what is recorded] (above 1: it would clip)
    external fun status(): String
    /** Share of the time spent emulating, in percent; -1 stopped, -2 halted on an error (see status()). */
    external fun load(): Int
    /** [low]: small queues; [offsetMs] > 0 delays the real FM-1, < 0 the emulated one */
    external fun setLatency(low: Boolean, offsetMs: Int)
    external fun setLimiter(on: Boolean)
    /** What the firmware saved (its flash sectors), when it changed since the last call, else null. */
    external fun savedIfChanged(): ByteArray?
    /** The mixer: each source's balance (-1 left .. 1 right) and the master volume (1: as is). */
    external fun setMix(balEmu: Float, balExt: Float, master: Float)
    /** the knobs' speed: quarter detents per detent turned (1 = ¼×, 2 = ½×, 4 = 1×, 8 = 2×); [all]: SELECT,
     *  ALGORITHM and PRESETS too, not only KNOB 1-4 */
    external fun setKnobSpeed(quarters: Int, all: Boolean)
    /** the Android performance hint session (ADPF) for the engine thread, from the next start */
    external fun setHint(on: Boolean)
    /** 0.65.0 (bêta): core 1's probe gives up on a busy loop after a few rounds (patches/fm1-emu-core1-busy-loop.patch) */
    external fun setCore1Busy(on: Boolean)
    /** the emulated FM-1's USB cable in (from the next start): its USB-MIDI, for the firmware manager's backups */
    external fun setEmuUsb(on: Boolean)
    /** a whole MIDI message to the emulated FM-1 over its USB */
    external fun emuUsbSend(msg: ByteArray)
    /** the next whole message the emulated FM-1 sent over USB, or null */
    external fun emuUsbTake(): ByteArray?
    /** the emulated FM-1's USB name once enumerated, else "" */
    external fun emuUsbProduct(): String
    /** An EQ's bands in dB (-12 .. 12): [source] 0 the emulated FM-1, 1 the real one, 2 the master. */
    external fun setEq(source: Int, low: Float, mid: Float, high: Float)
    /** The pad's effects (native/src/fx.rs): the profiles (assets/fx_profiles.json) loaded and every effect made; "" or the error. */
    external fun fxLoad(profilesJson: String): String
    /** the effects there are, in order: "id\tlabel\ttype" a line each */
    external fun fxList(): String
    /**
     * [track]'s effect (0 the whole mix "TOUT", 1 the emulated FM-1, 2 the real one, 3-6 the loops): its index in
     * fxList, -1 none. Its instance is made then (a few ms: not on the audio thread).
     */
    external fun fxSelect(track: Int, index: Int)
    /** the finger on [track]'s pad: x, y 0..1 (y = 0 at the bottom) */
    external fun fxTouch(track: Int, x: Float, y: Float, down: Boolean)
    external fun fxHold(track: Int, on: Boolean)
    /** the audio thread's load in percent (its peak, falling slowly): what the effects cost */
    external fun fxAudioLoad(): Float
    /** what each part of the sound cost since the last call (native/src/perf.rs): 12 stages in percent, the emulator
     *  in percent, the emulated sound's queue and the real FM-1's (ms); [out] holds 15 */
    external fun perfTake(out: FloatArray)
    /** 0.64.0: the engine's own counters on while a measure runs (native/src/perf.rs `set_profiling`) */
    external fun perfProfile(on: Boolean)
    /** every effect alone for [secs] of sound: "id<TAB>percent" lines (slow: not on the screen's thread) */
    external fun fxBench(profiles: String, secs: Float): String
    /** the beat now (the MIDI clock's since its Start, else the internal clock's), full precision */
    external fun fxBeat(): Double
    external fun fxSetBpm(bpm: Float)
    external fun fxReturnMode(mode: Int)
    /** a tap of TAP: the internal tempo from the taps */
    external fun fxTap(): Float
    /** [tempo, beat, 1 when it is the MIDI clock's] */
    external fun fxInfo(out: FloatArray)
    /** out = [the captured FM-1's queue (ms), its clock against the phone's (ppm), the limiter's reduction (dB)] */
    external fun audioInfo(out: FloatArray)

    // the FM-1's sound read straight from USB (native/src/usbin.rs, UsbAudioIn.kt)
    /** [interface, alt, endpoint, max packet, channels, bytes a sample, bits, rate] of the stream to the phone, or null. */
    external fun usbParse(raw: ByteArray): IntArray?
    /** Read the stream on [fd] (interface claimed, streaming setting selected) into the capture. "" or an error. */
    external fun usbStart(fd: Int, raw: ByteArray): String
    external fun usbStop()
    /** out = [samples, packets, bad packets, errno that stopped it, 1 while reading] */
    external fun usbStats(out: LongArray)
    // the second plugged FM-1 (beta, multi-sources step 1c): its own reader and queue, beside the first's
    external fun usbStart2(fd: Int, raw: ByteArray): String
    external fun usbStop2()
    external fun usbStats2(out: LongArray)
    /** its level in the FM-1's strip, 0..2 (until it has its own strip) */
    external fun ext2Gain(g: Float)
    /** out = [dry queues, queue trimmed, queued ms, learned ms] */
    external fun ext2Info(out: FloatArray)

    // recording to WAV (native/src/recorder.rs, Recorder.kt)
    /** Record into [fdA] (the mix, or the emulated FM-1 when [fdB] >= 0) and [fdB] (the real FM-1). "" or an error. */
    external fun recTrigger(mode: Int)
    /** the microphone for the recorder (native/src/mic.rs): what MicIn read; the recorder takes from it or not; its peak */
    external fun micPush(pcm: ShortArray, len: Int, channels: Int)
    external fun micOn(on: Boolean)
    /** the voice's share in the recorded mix (0 = none); the mix file only, never what is heard */
    external fun micMixGain(g: Float)
    external fun micPeak(): Float
    external fun recStart(fds: IntArray, sources: IntArray, bits: Int, rate: Int, channels: Int, arm: Int, bars: Int): String
    /** "" or an error */
    external fun recStop(): String
    /** out = [frames at 44.1 kHz, blocks dropped, 1 while recording] */
    external fun recStats(out: LongArray)

    // the phone's own output (native/src/out.rs: AAudio at the phone's rate; the FM-1 keeps the AudioTrack at 44.1 kHz)
    /** "rate burst buffer exclusive lowLatency device", or "!" and why it could not open */
    external fun outStart(device: Int): String
    external fun outStop()
    /** the volumes it mixes with (as readMixed's) */
    external fun outGains(gEmu: Float, gExt: Float, gExtRec: Float)
    /** out = [open, dead, buffer frames, xruns, rate, frames a burst]; a burst more of buffer after an xrun */
    external fun outTune(out: IntArray)
    /** how long a frame takes to be heard (ms), -1 when not known */
    external fun outLatencyMs(): Float
    /** out = [the emulated FM-1's queue target learned (ms), the plugged one's]: 0 while learning */
    external fun queuesLearned(out: FloatArray)

    // the web radio's strip (native/src/radio.rs, RadioPlayer.kt)
    /** the radio plays into the mix (and the recording) or not; its volume in % */
    external fun radioSet(on: Boolean, pct: Int)
    /** interleaved stereo 44.1 kHz 16-bit samples, [n] of them */
    external fun radioPush(pcm: ShortArray, n: Int)
    /** what the decoder gave: [n] samples interleaved by [ch] (1 or 2) at [rate] Hz, resampled to 44.1 kHz natively */
    external fun radioPushAt(pcm: ShortArray, n: Int, rate: Int, ch: Int)
    /** milliseconds of stream waiting */
    external fun radioQueuedMs(): Int

    // the bank pads and their sequencer (native/src/pads.rs, SeqView.kt, 0.89)
    /** A sound into [pad] (0..15): [data] interleaved by [channels] at [rate], cut at 30 s. Its length (s), or -1. */
    external fun padLoad(pad: Int, data: FloatArray, channels: Int, rate: Int): Float
    external fun padClear(pad: Int)
    /** volume (1: as is), pan (-1..1), pitch (semitones), dir (0 → 1 ← 2 ↔), looped, gate (as long as held), choke group (0 none),
     *  attack, decay (ms), sustain (0..1), release (ms), start, end (0..1: the part of its sound played) */
    external fun padSet(pad: Int, gain: Float, pan: Float, semis: Float, dir: Int, looped: Boolean, gate: Boolean, choke: Int,
                        atk: Float, dec: Float, sus: Float, rel: Float, start: Float, end: Float)
    /** a touch (velocity 1..127); [record]: written into the pattern at the nearest step while it plays */
    external fun padHit(pad: Int, vel: Int, record: Boolean)
    external fun padRelease(pad: Int)
    /** one cell of the pattern: velocity (0: none) */
    external fun padCell(step: Int, pad: Int, vel: Int)
    /** the whole pattern: [cells] 64 steps × 16 pads */
    external fun padPattern(steps: Int, cells: ByteArray)
    /** the pattern as it is now (recording changes it), 64 × 16 */
    external fun padCells(out: ByteArray)
    external fun padSteps(steps: Int)
    /** how late every second sixteenth comes, in sixteenths (0..0.75) */
    external fun padSwing(swing: Float)
    external fun padPlay(on: Boolean)
    external fun padGain(g: Float)
    /** [playing, step (float, -1 none), steps], the 16 pads' lights (0..1), then where each pad is in its sound (0..1, -1 none): 35 values */
    external fun padInfo(out: FloatArray)
    /** the sequencer's ⏻ (asleep: the audio thread skips it) */
    external fun padEnable(on: Boolean)
    /** 0.92: pad [pad] through its own effect (fx track 7 + pad) or dry */
    external fun padFx(pad: Int, on: Boolean)
    /** 0.96: pad [pad] muted (its steps and touches silent) or not */
    external fun padMute(pad: Int, on: Boolean)
    /** pad [pad]'s gesture on its effect: (beat in the pattern, x, y, down 0/1) one after the other */
    external fun padGesture(pad: Int, pts: FloatArray)
    /** pad [pad]'s sound as it holds it (44.1 kHz stereo 16-bit), for a project; null when empty */
    external fun padPcm(pad: Int): ShortArray?
    /** the pattern played [repeats] times at [bpm] (44.1 kHz stereo 16-bit, with what still rings); null when nothing plays */
    external fun padBounce(bpm: Float, repeats: Int): ShortArray?

    // the loop player (native/src/loops.rs, LoopsView.kt)
    /** A sound into [slot]: [data] interleaved by [channels] at [rate], cut at 30 s. Its length (s), or -1. */
    external fun loopLoad(slot: Int, data: FloatArray, channels: Int, rate: Int): Float
    external fun loopClear(slot: Int)
    /** dir 0 forward 1 reverse 2 ping-pong; trig 0 clock 1 touch 2 note 3 Start 4 after a slot 5 level 6 together with a slot; stop 0 now 1 bar 2 end */
    external fun loopSet(slot: Int, dir: Int, once: Boolean, trig: Int, quant: Int, note: Int, after: Int, levelDb: Float, stop: Int, gain: Float,
                         afterMin: Int, afterMax: Int, atkMs: Float, decMs: Float, sus: Float, relMs: Float, sync: Int, pan: Float)
    /** who keeps time (native/src/clock.rs): master 0 auto, 1 the plugged FM-1, 2 the emulated one; emuMode 0 the app's
     *  tempo into it, 1 its firmware's own clock (its USB cable, from the next start); sendExt: that clock to the plugged FM-1 */
    external fun setMaster(master: Int, emuMode: Int, sendExt: Boolean)
    /** the app's transport (the emulated FM-1 master on the app's tempo): Start or Stop */
    external fun appTransport(play: Boolean)
    external fun appRunning(): Boolean
    /** what is due out to the plugged FM-1: pairs [ns, byte] into out; how many pairs */
    external fun extOutTake(out: LongArray): Int
    /** 0.67 (beta): the emulated firmware's notes and controllers (its USB cable) go to the plugged FM-1 too */
    external fun setFwdMidi(on: Boolean)
    /** 0.68.4 (beta): 64-bit multiply-accumulates and pair shifts compiled inline (restart needed) */
    external fun setInlinePair(on: Boolean)
    /** 0.68.3 (beta): 64-bit add/subtract sequences that read the flags stay in the compiled code (restart needed) */
    external fun setKeepFlags(on: Boolean)
    /** 0.67.1 (beta): the emulated FM-1's core 1 on a thread of its own */
    external fun setCore1Thread(on: Boolean)
    /** the loops' strip balance (-1 .. 1) */
    external fun setLoopBal(bal: Float)
    /** the slot's button: plays, arms, disarms or stops */
    external fun loopTap(slot: Int)
    /** the slot plays [factor] times as long as loaded (a tempo followed) and [semis] semitones higher (its length kept): made off the audio thread */
    external fun loopRender(slot: Int, factor: Double, semis: Double)
    /** a render is being made for the slot */
    external fun loopRendering(slot: Int): Boolean
    /** the transposition knob: the renders [span] semitones around [semis] made ahead (each step then instant) */
    external fun loopPrerender(slot: Int, semis: Double, span: Int)
    /** the leading clock gone quiet: the app keeps its tempo (true) or goes back to its own */
    external fun holdTempo(on: Boolean)
    external fun loopStopAll()
    /** Réglages › Mon interface: the pad's effects and the loop player may play or not (off: no cost at all) */
    external fun fxAllow(on: Boolean)
    external fun loopsAllow(on: Boolean)

    // the scene player (native/src/scene.rs, 0.74)
    /** sound [index]: [data] interleaved by [channels] at [rate], fitted to [target] frames at 44.1 kHz (0: as it is); its frames, 0 refused */
    external fun sceneSound(index: Int, data: FloatArray, channels: Int, rate: Int, target: Int, semis: Float, speed: Float, mode: Int, steps: Int, seed: Int,
                                  eqLow: Float, eqMid: Float, eqHz: Float, eqHigh: Float): Int
    external fun sceneClearSounds()
    /** a scene: [ints] 7 a part (sound, lane, start bar, bars, repeats, effect index or -1, borrowed track 0-3 or -1), [floats] 2 a part (gain, pan), [gest] each part's pad gesture (count, then beat, x, y, down per point); [whenCode] 0 now, 1 next bar, 2 scene's end */
    external fun sceneQueue(ints: IntArray, floats: FloatArray, gest: FloatArray, total: Int, passes: Int, bpm: Double, tag: Int, whenCode: Int, from: Int, to: Int, at: Double)
    external fun sceneStop()
    /** out (4) = [engine calls, calls too short, calls that found the player busy, sounds loaded] (diagnosis) */
    external fun sceneDebug(out: FloatArray)
    /** out (4) = [state (0 stopped, 1 playing, 2 ended), bar, pass, scene number] */
    external fun sceneInfo(out: FloatArray)
    /** effect [index] made ready on [track] without choosing it */
    external fun fxPrepare(track: Int, index: Int)
    /** the next note heard becomes [slot]'s (-1: stop listening) */
    external fun loopLearn(slot: Int)
    /** out (16) = per slot [state (0 empty 1 ready 2 armed 3 playing 4 stopping), where it plays 0..1, length s, note] */
    external fun loopInfo(out: FloatArray)
    /** the loops strip's volume (1 as is, 0 off) */
    external fun loopGain(g: Float)

    // the passage screen (PassageView.kt): a whole file at its own rate, its preview, the passage into a slot
    external fun loopSrcBegin(rate: Int, frames: Int)
    /** the first [n] values of [data], interleaved by [channels]; the frames so far */
    external fun loopSrcAppend(data: FloatArray, n: Int, channels: Int): Int
    external fun loopSrcEnd(): Int
    external fun loopSrcFree()
    /** the loudest of each part of frames from..to, as many parts as [out] holds */
    external fun loopSrcPeaks(from: Int, to: Int, out: FloatArray)
    external fun loopSrcOnsets(): IntArray?
    external fun loopSrcZero(at: Int, radius: Int): Int
    external fun loopSrcPreview(a: Int, b: Int, on: Boolean)
    /** frames a..b into [slot]: its length (s), or -1 */
    external fun loopSrcCommit(slot: Int, a: Int, b: Int): Float
    /** a slot's sound (stereo 16-bit at 44.1 kHz), null when empty: for a project */
    external fun loopPcm(slot: Int): ShortArray?

    /** A sound (16-bit, interleaved) as a FLAC file (native/src/flac.rs): the projects' sounds, compressed without loss. */
    external fun flacEncode(pcm: ShortArray, channels: Int, rate: Int): ByteArray?
    /** A FLAC file back as a WAV file, or null when unreadable. */
    external fun flacToWav(flac: ByteArray): ByteArray?
}
