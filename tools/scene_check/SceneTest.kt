package app.fm1mix

import java.util.Locale
import app.fm1mix.Scenes.Anchor

private var fails = 0
private fun ok(c: Boolean, what: String) { if (c) println("ok   $what") else { println("FAIL $what"); fails++ } }

private fun Scenes.demo2() = demo()

/** the scene of the mock-up: drums, bass with them from bar 3, pad from bar 5, voice when the pad ends */
private fun demo(): Scenes.Scene {
    val s = Scenes.Scene("Intro vers Drop")
    val d = Scenes.add(s, "content://drum", "Batterie", 8)
    val b = Scenes.add(s, "content://bass", "Basse", 6)
    Scenes.link(s, b.id, Anchor.START, d.id, 2)
    val p = Scenes.add(s, "content://pad", "Pad", 4)
    Scenes.link(s, p.id, Anchor.START, d.id, 4)
    val v = Scenes.add(s, "content://voice", "Voix", 2)
    v.parts[0].repeats = 2
    Scenes.link(s, v.id, Anchor.END, p.id, 0)
    return s
}

fun main() {
    Locale.setDefault(Locale.FRENCH)
    var s = demo()
    val (d, b, p, v) = s.clips.map { it.id }
    var st = Scenes.starts(s)
    ok(st[d] == 0 && st[b] == 2 && st[p] == 4 && st[v] == 8, "links place the clips: 0, 2, 4, 8")
    ok(Scenes.length(s) == 12, "the scene ends with the voice's two passes: 12 bars")

    // the planning changes the length: what follows the end slides
    Scenes.resize(s, p, 6)
    ok(Scenes.starts(s)[v] == 10, "the pad made longer: the voice, linked to its end, starts 2 bars later")

    // the planning moves a block: its link keeps its kind and clip, the offset changes
    ok(Scenes.moveTo(s, b, 5) == 5 && s.clip(b)!!.link == Scenes.Link(Anchor.START, d, 5), "bass moved to bar 6: still from the drums' start, 5 bars after")
    ok(Scenes.moveTo(s, b, -3) == 0 && s.clip(b)!!.link.offset == 0, "moved before what it waits for: stops at it (\"avec\")")
    Scenes.moveTo(s, d, 2)
    st = Scenes.starts(s)
    ok(st[d] == 2 && st[b] == 2 && st[p] == 6 && st[v] == 12, "the drums moved: everything linked to them follows")

    // the flow chart refuses a loop
    ok(!Scenes.link(s, d, Anchor.END, v), "the drums cannot wait for the voice, which waits for them")
    ok(!Scenes.link(s, d, Anchor.START, d), "nor for themselves")
    ok(Scenes.link(s, v, Anchor.START, b, 1) && Scenes.starts(s)[v] == 3, "the voice relinked to the bass: placed again")

    // one sound, two clips
    val again = Scenes.add(s, "content://bass", "Basse", 6, bar = 2)
    ok(s.clips.count { it.parts[0].sound == "content://bass" } == 2 && again.id != b, "the same sound twice in a scene")
    ok(again.lane != s.clip(b)!!.lane, "the second clip takes a free row")
    ok(Scenes.clashes(s).isEmpty(), "no two clips over the same bars on a row")
    val keepLane = s.clip(b)!!.lane
    Scenes.moveTo(s, again.id, 2, keepLane)
    ok(s.clip(again.id)!!.lane == keepLane && s.clip(b)!!.lane != keepLane && Scenes.clashes(s).isEmpty(), "dropped on a busy row: it takes it, the other makes way")

    // removing a clip keeps those that waited for it where they were
    s = demo()
    val before = Scenes.starts(s)[s.clips[3].id]
    Scenes.remove(s, s.clips[2].id)
    val voice = s.clips.first { it.name == "Voix" }
    ok(voice.link.anchor == Anchor.SCENE && Scenes.starts(s)[voice.id] == before, "the pad removed: the voice stays at bar ${before!! + 1}, from the scene's start")
    Scenes.unlink(s, s.clips[1].id)
    ok(s.clips[1].link == Scenes.Link(Anchor.SCENE, -1, 2), "unlinked: stays at bar 3")

    // the flow chart from the same links
    s = demo()
    val (nodes, edges) = Scenes.graph(s)
    val lvl = nodes.associate { it.id to it.level }
    ok(lvl[s.clips[0].id] == 0 && lvl[s.clips[1].id] == 1 && lvl[s.clips[2].id] == 1 && lvl[s.clips[3].id] == 2, "levels: drums, then bass and pad, then voice")
    ok(nodes.filter { it.level == 1 }.map { it.column } == listOf(0, 1), "bass then pad on the second level (by start)")
    ok(edges.map { it.label } == listOf("au début", "2 mes. après le début de Batterie", "4 mes. après le début de Batterie", "à la fin de Pad"), "the arrows' words")
    ok(edges.first().from == -1 && edges.last().from == s.clips[2].id, "arrows from the scene's start and from the pad")

    // the player's list
    val (plays, len) = Scenes.schedule(s)
    ok(plays.map { it.start } == listOf(0, 2, 4, 8) && len == 12 && plays.last().repeats == 2, "the schedule: in start order, 12 bars")
    s.repeat = Scenes.Repeat.TIMES; s.times = 3
    ok(Scenes.passes(s) == 3 && Scenes.passes(Scenes.Scene("x", repeat = Scenes.Repeat.LOOP)) == 0, "passes: N times, or for ever")

    // in the project and back
    s.clips[1].parts[0].fx = "Delay court"; s.after = Scenes.After.NEXT; s.bpm = 98.5f
    val back = Scenes.fromJson(Scenes.toJson(listOf(s, Scenes.Scene("Vide"))))
    ok(back.size == 2 && back[0].clips.size == 4 && back[1].clips.isEmpty(), "two scenes back from the project")
    ok(Scenes.starts(back[0]) == Scenes.starts(s) && back[0].clips[1].parts[0].fx == "Delay court" && back[0].after == Scenes.After.NEXT && back[0].bpm == 98.5f, "the same scene: places, effect, settings")
    ok(back[0].newId() == 4, "new clips get a new number")
    ok(Scenes.fromJson(null).isEmpty() && Scenes.fromJson("{broken").isEmpty(), "an older project, or a broken one: no scenes")
    val looped = Scenes.fromJson("""[{"name":"L","clips":[{"id":0,"sound":"a","name":"A","anchor":"end","to":1},{"id":1,"sound":"b","name":"B","anchor":"start","to":0,"offset":2},{"id":2,"sound":"c","name":"C","anchor":"start","to":9}]}]""")[0]
    ok(!Scenes.dependsOn(looped, 0, 0) && Scenes.starts(looped).size == 3 && looped.clips[2].link.anchor == Anchor.SCENE, "a loop or a missing clip read from a file is undone")

    // a clip as a suite of parts: full beat, break, fill, full beat; the voice waits for its end
    s = demo()
    val drums = s.clips[0]
    drums.parts[0].bars = 4
    Scenes.addPart(s, drums.id, Scenes.Part("content://break", "Break", 1, fx = "Stutter"))
    Scenes.addPart(s, drums.id, Scenes.Part("content://fill", "Reprise", 1, fx = "Filtre"))
    Scenes.addPart(s, drums.id, Scenes.Part("content://drum", "Batterie", 4))
    ok(drums.length == 10 && drums.partStarts().toList() == listOf(0, 4, 5, 6), "the suite: 4 + 1 + 1 + 4 bars, parts at 0, 4, 5, 6")
    val sched = Scenes.schedule(s).first.filter { it.id == drums.id }
    ok(sched.map { it.start } == listOf(0, 4, 5, 6) && sched.map { it.fx } == listOf(null, "Stutter", "Filtre", null) && sched.all { it.lane == drums.lane },
        "the player gets each part at its bar, with its own effect, on the clip's row")
    val bassClip = s.clips[1]
    Scenes.link(s, bassClip.id, Anchor.END, drums.id)
    ok(Scenes.starts(s)[bassClip.id] == 10, "a clip linked to the suite's end waits for its last part")
    ok(Scenes.movePart(s, drums.id, 1, 1) && drums.parts.map { it.name } == listOf("Batterie", "Reprise", "Break", "Batterie"), "a part moved later")
    ok(!Scenes.movePart(s, drums.id, 0, -1), "not before the first")
    Scenes.duplicatePart(s, drums.id, 2)
    ok(drums.parts.map { it.name } == listOf("Batterie", "Reprise", "Break", "Break", "Batterie") && drums.length == 11 && Scenes.starts(s)[bassClip.id] == 11, "a part doubled: the clip and what follows grow")
    while (drums.parts.size > 1) Scenes.removePart(s, drums.id, 0)
    ok(!Scenes.removePart(s, drums.id, 0) && drums.parts.size == 1, "a clip keeps its last part")
    Scenes.sameFx(s, drums.id, "Reverb")
    ok(drums.parts.all { it.fx == "Reverb" }, "one effect for the whole clip: on each part")
    Scenes.addPart(s, drums.id, Scenes.Part("content://x", "X", 2, repeats = 2))
    Scenes.resize(s, drums.id, 12)
    ok(drums.parts.last().bars == 4 && drums.length == 12, "the planning's edge pulls the last part (4 + 2×4 = 12)")
    val twice = Scenes.fromJson(Scenes.toJson(listOf(s)))[0].clips[0]
    ok(twice.parts.size == 2 && twice.parts[0].fx == "Reverb" && twice.parts[1].repeats == 2 && twice.length == drums.length, "the suite in the project and back")
    val old = Scenes.fromJson("""[{"name":"0.73.0","clips":[{"id":0,"sound":"content://a","name":"A","bars":2,"repeats":3,"fx":"Delay","gain":0.5,"family":"Drum","anchor":"scene","offset":1}]}]""")[0].clips[0]
    ok(old.parts.size == 1 && old.parts[0].sound == "content://a" && old.length == 6 && old.parts[0].fx == "Delay" && old.gain == 0.5f && old.family == "Drum",
        "a scene of 0.73.0 (one sound per clip): a clip of one part, nothing lost")

    // a pad gesture on a part: written, read back, in the project, given to the player
    val pts = listOf(Scenes.Pt(2f, 0.5f, 0.25f, false), Scenes.Pt(0.5f, 0.1f, 0.9f, true))
    val enc = Scenes.encodeGesture(pts)
    ok(Scenes.decodeGesture(enc) == pts.sortedBy { it.beat } && Scenes.encodeGesture(emptyList()) == null && Scenes.decodeGesture("x;1,2") .isEmpty(), "a gesture written and read (in time order)")
    val gs = Scenes.demo2()
    gs.clips[0].parts[0].gesture = enc
    val gb = Scenes.fromJson(Scenes.toJson(listOf(gs)))[0]
    ok(gb.clips[0].parts[0].gesture == enc && Scenes.schedule(gb).first.first { it.id == gb.clips[0].id }.gesture == enc, "the gesture in the project and in the player's list")

    // a part's sound settings: in the project and back, in the player's list; an older project: the defaults
    val sp = Scenes.demo2()
    val q = sp.clips[0].parts[0]
    q.gain = 0.6f; q.pan = -0.4f; q.transpose = 5; q.speed = 2f; q.mode = Scenes.Mode.GLITCH; q.seed = 42
    val sb = Scenes.fromJson(Scenes.toJson(listOf(sp)))[0].clips[0].parts[0]
    ok(sb.gain == 0.6f && sb.pan == -0.4f && sb.transpose == 5 && sb.speed == 2f && sb.mode == Scenes.Mode.GLITCH && sb.seed == 42, "the part's volume, pan, pitch, speed, mode and draw in the project and back")
    val pl = Scenes.schedule(sp).first.first { it.id == sp.clips[0].id }
    ok(pl.pan == -0.4f && pl.speed == 2f && pl.mode == Scenes.Mode.GLITCH && pl.transpose == 5 && pl.seed == 42, "the player gets them")
    sp.clips[0].pan = 0.8f
    ok(Scenes.schedule(sp).first.first { it.id == sp.clips[0].id }.pan == 0.4f, "the clip's pan and the part's add up")
    ok(old.parts[0].speed == 1f && old.parts[0].mode == Scenes.Mode.LOOP && old.parts[0].pan == 0f, "an older scene: speed 1, loop, centre")

    // the envelope and the equaliser
    q.attack = 0.2f; q.decay = 0.5f; q.sustain = 0.6f; q.release = 12f; q.retrig = true; q.eqLow = -6f; q.eqMid = 3f; q.eqHz = 2500f; q.eqHigh = 4.5f
    val eb = Scenes.fromJson(Scenes.toJson(listOf(sp)))[0].clips[0].parts[0]
    ok(eb.attack == 0.2f && eb.decay == 0.5f && eb.sustain == 0.6f && eb.release == 12f && eb.retrig && eb.eqLow == -6f && eb.eqMid == 3f && eb.eqHz == 2500f && eb.eqHigh == 4.5f,
        "the envelope and the equaliser in the project and back")
    val ep = Scenes.schedule(sp).first.first { it.id == sp.clips[0].id }
    ok(ep.env.toList() == listOf(0.2f, 0.5f, 0.6f, 12f) && ep.retrig && ep.eq.toList() == listOf(-6f, 3f, 2500f, 4.5f), "the player gets them")
    ok(old.parts[0].sustain == 1f && old.parts[0].release == 0f && old.parts[0].eqLow == 0f, "an older scene: no envelope, a flat equaliser")

    println(if (fails == 0) "scene_check: all ok" else "scene_check: $fails FAILED")
    if (fails > 0) kotlin.system.exitProcess(1)
}
