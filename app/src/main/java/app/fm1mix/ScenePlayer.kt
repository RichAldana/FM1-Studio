/*
 * FM1 Mix: the scene player's app side (0.74). Loads a scene's sounds into the engine (native/src/scene.rs), each
 * fitted to its pass at the scene's tempo; gives the rows with effects the jam loops' effect tracks; holds the jam's
 * loop player while a scene plays and gives everything back when it stops.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

object ScenePlayer {
    const val WHEN_NOW = 0
    const val WHEN_BAR = 1
    const val WHEN_END = 2
    private const val FIRST_TRACK = 3            // fx.rs: the loops' tracks 3-6

    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    // each part has its own place in the engine ("scene|clip|part" → its number), holding what it was loaded as (its
    // key): a change of its settings loads it again in the same place, nothing piles up while one tries settings
    private val slots = HashMap<String, Int>()
    private val loaded = HashMap<Int, String>()
    @Volatile var held = false                    // the jam's loops held (a scene plays)
        private set
    /** rows that wanted an effect but found no track free (only 4): they played dry */
    @Volatile var dryLanes = 0
        private set
    private val out = FloatArray(4)

    class Info(val state: Int, val bar: Float, val pass: Int, val tag: Int)

    fun info(): Info { Native.sceneInfo(out); return Info(out[0].toInt(), out[1], out[2].toInt(), out[3].toInt()) }

    fun bpmOf(s: Scenes.Scene, appBpm: Float) = if (s.bpm > 0f) s.bpm else appBpm.takeIf { it in 30f..300f } ?: 120f

    private fun fxIndex(id: String?): Int = id?.let { i -> FxState.catalog?.all?.firstOrNull { it.id == i }?.index } ?: -1

    /**
     * Scene [index] to play [whenCode] (at once when nothing plays). Its sounds are read and fitted off the screen's
     * thread first; [done] gets null, or what went wrong (on the screen's thread).
     */
    /** the borrowed track (0-3) of each row with effects, as the last scene queued gave them */
    @Volatile var tracks: Map<Int, Int> = emptyMap()
        private set

    /** the pad of row [lane]'s borrowed track (a gesture being recorded): false when the row has none */
    fun touch(lane: Int, x: Float, y: Float, down: Boolean): Boolean {
        val t = tracks[lane] ?: return false
        Native.fxTouch(FIRST_TRACK + t, x, y, down)
        return true
    }

    /** [skip]: the part (clip id, part number) whose recorded gesture is left out (one being recorded again) */
    fun play(ctx: Context, index: Int, appBpm: Float, whenCode: Int, skip: Pair<Int, Int>? = null, region: Pair<Int, Int>? = null,
             only: Set<Int>? = null, at: Float = 0f, done: (String?) -> Unit) {
        val scene = SceneStore.scenes.getOrNull(index) ?: return done(tr("Scène introuvable.", "No such scene."))
        playScene(ctx, scene, index, appBpm, whenCode, skip, region, only, at, done)
    }

    /** a scene of its own (a part or a clip listened to alone: [tag] < 0); [only]: the clips heard (the others
     *  silent, in their places), null all; [at]: the bar it starts from */
    fun playScene(ctx: Context, scene: Scenes.Scene, index: Int, appBpm: Float, whenCode: Int, skip: Pair<Int, Int>? = null,
                  region: Pair<Int, Int>? = null, only: Set<Int>? = null, at: Float = 0f, done: (String?) -> Unit) {
        val (all, total) = Scenes.schedule(scene)
        val plays = if (only.isNullOrEmpty()) all else all.filter { it.id in only }
        if (plays.isEmpty()) return done(if (all.isEmpty()) tr("La scène est vide : pose d'abord une boucle.", "The scene is empty: put a loop first.") else tr("Aucun clip isolé ici.", "No clip isolated here."))
        val bpm = bpmOf(scene, appBpm)
        val fpb = 4.0 * 60.0 / bpm * 44100.0
        // the rows with effects borrow the jam loops' tracks (4): in row order
        val fxLanes = plays.filter { it.fx != null && fxIndex(it.fx) >= 0 }.map { it.lane }.distinct().sorted()
        val trackOf = HashMap<Int, Int>()
        for ((k, lane) in fxLanes.withIndex()) if (k < 4) trackOf[lane] = k
        dryLanes = (fxLanes.size - 4).coerceAtLeast(0)
        tracks = HashMap(trackOf)
        io.execute {
            val err = runCatching {
                val ints = IntArray(plays.size * 9)
                val floats = FloatArray(plays.size * 6)
                for ((k, p) in plays.withIndex()) {
                    val target = (p.bars * fpb).toInt()
                    val steps = (p.bars * if (p.mode == Scenes.Mode.GLITCH) 16 else 8).coerceIn(4, 128)
                    val key = "${p.sound}|$target|${p.transpose}|${p.speed}|${p.mode.code}|${p.seed}|$steps|${p.eq.joinToString(",")}"
                    val snd = slots.getOrPut("$index|${p.id}|${p.part}") { slots.size }
                    if (loaded[snd] != key) {
                        val w = WavStream.open(ctx, Uri.parse(p.sound))
                        val data = w.readAll(0, minOf(w.frames, w.rate.toLong() * 120))
                        if (Native.sceneSound(snd, data, w.channels, w.rate, target, p.transpose.toFloat(), p.speed, p.mode.engine, steps, p.seed, p.eq[0], p.eq[1], p.eq[2], p.eq[3]) <= 0) throw IllegalStateException(tr("son refusé : ", "sound refused: ") + p.sound)
                        loaded[snd] = key
                    }
                    val track = trackOf[p.lane] ?: -1
                    val fx = if (track >= 0) fxIndex(p.fx) else -1
                    val o = 9 * k
                    ints[o] = snd; ints[o + 1] = p.lane; ints[o + 2] = p.start; ints[o + 3] = p.bars; ints[o + 4] = p.repeats
                    ints[o + 5] = fx; ints[o + 6] = track; ints[o + 7] = p.mode.engine; ints[o + 8] = if (p.retrig) 1 else 0
                    val f = 6 * k
                    floats[f] = p.gain; floats[f + 1] = p.pan
                    floats[f + 2] = p.env[0]; floats[f + 3] = p.env[1]; floats[f + 4] = p.env[2]; floats[f + 5] = p.env[3]
                }
                // each part's gesture (none for the one being recorded again)
                val gest = ArrayList<Float>()
                for (p in plays) {
                    val pts = if (skip != null && skip.first == p.id && skip.second == p.part) emptyList() else Scenes.decodeGesture(p.gesture)
                    gest += pts.size.toFloat()
                    for (q in pts) { gest += q.beat; gest += q.x; gest += q.y; gest += if (q.down) 1f else 0f }
                }
                // the effects made ready on their tracks, held on (they play without a finger on the pad)
                for ((lane, t) in trackOf) {
                    for (p in plays.filter { it.lane == lane }) fxIndex(p.fx).takeIf { it >= 0 }?.let { Native.fxPrepare(FIRST_TRACK + t, it) }
                    Native.fxHold(FIRST_TRACK + t, true)
                }
                hold(ctx, true)
                // "after the scene": again for ever, or N times (then the end or the next scene, queued by the screen)
                val passes = if (scene.after == Scenes.After.RESTART) 0 else Scenes.passes(scene)
                Native.sceneQueue(ints, floats, gest.toFloatArray(), total.coerceAtLeast(1), passes, bpm.toDouble(), index, whenCode, region?.first ?: 0, region?.second ?: 0, at.toDouble())
            }.exceptionOrNull()?.let { it.message ?: it.toString() }
            ui.post { done(err) }
        }
    }

    /** Stop at once, give the jam back its loops and its effects */
    fun stop(ctx: Context) {
        Native.sceneStop()
        hold(ctx, false)
    }

    /** The jam's loop player held (a scene plays: its loops stop, their effect tracks are lent) or given back */
    private fun hold(ctx: Context, on: Boolean) {
        if (on == held) return
        held = on
        if (on) {
            Native.loopsAllow(false)
        } else {
            val off = InterfaceChoices.offOf(ctx.getSharedPreferences("fm1mix", Context.MODE_PRIVATE).getString("ifOff", null))
            Native.loopsAllow("loops" !in off)
            for (t in FIRST_TRACK until FIRST_TRACK + 4) if (t < FxState.TRACKS) FxState.send(t)
        }
    }

    /** the sounds let go (a new tempo, or leaving the screen) */
    fun forget() {
        if (held) return
        io.execute { slots.clear(); loaded.clear(); Native.sceneClearSounds() }
    }
}
