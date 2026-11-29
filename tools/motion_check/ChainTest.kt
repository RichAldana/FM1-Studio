package app.fm1mix
// (Motion.kt alone, run on the JVM: the chain of patterns; tools/motion_check/check.sh)

var beatNow = 0.0
val applied = HashMap<String, Float>()
val turns = IntArray(6)

fun tick() { val m = Motion::class.java.getDeclaredMethod("step"); m.isAccessible = true; m.invoke(Motion) }
fun go(to: Double) { while (beatNow < to - 1e-9) { beatNow = minOf(to, beatNow + 0.01); tick() } }
fun check(c: Boolean, msg: String) { if (!c) { println("FAIL: $msg"); System.exit(1) } else println("ok: $msg") }

fun lane(vararg pts: Pair<Int, Float>) = Motion.Lane().also { l -> for ((t, v) in pts) l.add(t, v, false) }

fun main() {
    Motion.host = object : Motion.Host {
        override fun beat() = beatNow
        override fun apply(id: String, v: Float) { applied[id] = v }
        override fun encoder(e: Int, clicks: Int) { turns[e] += clicks }
        override fun changed() {}
    }
    val tr = Motion.tracks[1]
    // A: 1 bar, "vol0" goes 0 -> 1 across it (its value tells where the playhead is); B: 1 bar, "vol1" the same
    tr.pats[0].bars = 1; tr.pats[0].lanes["vol0"] = lane(0 to 0f, 96 to 1f)
    tr.pats[1].bars = 1; tr.pats[1].lanes["vol1"] = lane(0 to 0f, 96 to 1f)
    tr.pats[2].bars = 1   // C empty
    beatNow = 0.5; tick()
    // write: A, A (x2), C (empty: refused), B, B's way: backward; once
    Motion.chainEdit(1)
    Motion.chainAdd(1, 0); Motion.chainAdd(1, 0)
    check(!Motion.chainAdd(1, 2), "an empty pattern is not taken")
    Motion.chainAdd(1, 1); Motion.chainCycleDir(1, 1)
    Motion.chainCycleLoops(1)   // 0 -> 1
    val shown = Motion.chainShown(1)
    check(shown.first.size == 2 && shown.first[0].times == 2 && shown.first[1].dir == Motion.DIR_REV && shown.second == 1, "the draft: A×2, B backward, once")
    check(!Motion.chainPlaying(1) && tr.playing < 0, "nothing plays before LANCER")
    Motion.chainLaunch(1)
    check(Motion.chainWaiting(1) && !Motion.chainEditing(1), "launched: waits for its bar")
    go(3.9); check(tr.playing < 0, "still waiting before the bar")
    go(4.0 + 0.5 * 4 + 0.001)   // half way into A's first pass
    check(Motion.chainPlaying(1) && tr.playing == 0, "A plays from bar 1")
    check(kotlin.math.abs(applied["vol0"]!! - 0.5f) < 0.03f, "A forward, half way: ${applied["vol0"]}")
    go(8.0 + 2.0); check(tr.playing == 0 && kotlin.math.abs(applied["vol0"]!! - 0.5f) < 0.03f, "A's second pass")
    go(12.0 + 1.0)   // a quarter into B, backward
    check(tr.playing == 1, "B after A×2")
    check(kotlin.math.abs(applied["vol1"]!! - 0.75f) < 0.03f, "B backward: a quarter in, at 0.75: ${applied["vol1"]}")
    go(16.5); check(!Motion.chainPlaying(1) && tr.playing < 0, "once: it ends after B")
    // ping-pong, for ever; then a draft written while it plays takes over at the next step
    Motion.chainEdit(1); Motion.chainClear(1)
    Motion.chainAdd(1, 0); Motion.chainCycleDir(1, 0); Motion.chainCycleDir(1, 0)   // A ping-pong
    while (Motion.chainShown(1).second != 0) Motion.chainCycleLoops(1)          // for ever
    Motion.chainLaunch(1)
    go(20.0 + 1.0); check(tr.playing == 0 && kotlin.math.abs(applied["vol0"]!! - 0.25f) < 0.03f, "ping-pong: going forward")
    go(24.0 + 1.0); check(tr.playing == 0 && kotlin.math.abs(applied["vol0"]!! - 0.75f) < 0.03f, "ping-pong: coming back")
    Motion.chainEdit(1); Motion.chainClear(1); Motion.chainAdd(1, 1); Motion.chainLaunch(1)
    go(26.0); check(tr.playing == 0, "the new chain waits for the step's end")
    go(28.0 + 1.0); check(tr.playing == 1, "then takes over: B")
    go(40.0); check(tr.playing == 1 && Motion.chainPlaying(1), "for ever")
    Motion.chainStop(1); go(44.5); check(!Motion.chainPlaying(1) && tr.playing < 0, "stopped at the bar")
    // encoders backward: turned back, so each pass ends where it started
    tr.pats[3].bars = 1; tr.pats[3].lanes["enc2"] = Motion.Lane().also { it.add(10, 3f, true); it.add(50, 2f, true) }
    Motion.chainEdit(1); Motion.chainClear(1); Motion.chainAdd(1, 3); Motion.chainCycleDir(1, 0); Motion.chainCycleDir(1, 0); Motion.chainLaunch(1)
    go(48.0 + 0.01); val t0 = turns[2]
    go(48.0 + 3.0); val mid = turns[2]
    go(52.0 + 3.99); val end = turns[2]
    println("encoder: start $t0, after the forward pass $mid, after the way back $end")
    check(mid - t0 == 5 && end == t0, "ping-pong turns forward then back")
    println("ALL OK")
}
