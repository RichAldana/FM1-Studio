package app.fm1mix

fun check(c: Boolean, msg: String) { if (!c) { println("FAIL: $msg"); System.exit(1) } else println("ok: $msg") }

fun main(args: Array<String>) {
    val known = listOf(
        MidiProfiles.Known("akai-mpk-mini-3.json", "MPK mini 3", listOf("MPK mini", "MPKmini3")),
        MidiProfiles.Known("generic-keyboard.json", ""),
        MidiProfiles.Known("arturia-minilab-3.json", "MiniLab3", listOf("MiniLab 3", "Minilab3 MIDI")),
        MidiProfiles.Known("appris-minilab.json", "Arturia MiniLab"),
        MidiProfiles.Known("appris-mpk.json", "MPK"))
    check(MidiProfiles.find(known, listOf("MPK mini 3 MIDI 1", "AKAI professional LLC"))?.file == "akai-mpk-mini-3.json", "an MPK mini 3 is found by its name (and beats \"MPK\")")
    check(MidiProfiles.find(known, listOf("MPK Mini Play"))?.file == "akai-mpk-mini-3.json", "an MPK Mini Play: found by \"MPK mini\"")
    check(MidiProfiles.find(known, listOf("Minilab3 MIDI", "Arturia"))?.file == "arturia-minilab-3.json", "a MiniLab 3 is found by its name")
    check(MidiProfiles.find(known, listOf("MPKmini3"))?.file == "akai-mpk-mini-3.json", "spaces do not matter")
    check(MidiProfiles.find(known, listOf("Arturia MiniLab mkII"))?.file == "appris-minilab.json", "a taught profile is found by its device")
    check(MidiProfiles.find(known, listOf("Some Keyboard"))?.file == null, "an unknown keyboard is not taken for another")
    check(MidiProfiles.find(listOf(MidiProfiles.Known("x.json", "ab")), listOf("abc"))?.file == null, "a name under 3 letters is not taken")
    val h = MidiProfiles.hear(byteArrayOf(0xF8.toByte(), 0xB0.toByte(), 70, 64), 4)
    check(h != null && h.ch == 1 && !h.note && h.num == 70, "a CC is heard past a clock byte")
    val h2 = MidiProfiles.hear(byteArrayOf(0x99.toByte(), 40, 100), 3)
    check(h2 != null && h2.ch == 10 && h2.note && h2.num == 40, "a note on channel 10 is heard")
    check(MidiProfiles.hear(byteArrayOf(0x90.toByte(), 40, 0), 3) == null, "a note on with velocity 0 is a note off: not heard")
    val j = MidiProfiles.json("Appris \"test\"", "My Keyboard", listOf(
        MidiProfiles.Bind("KNOB1", 1, false, 21), MidiProfiles.Bind("PLAY", 10, true, 36), MidiProfiles.Bind("MASTER", 0, false, 7)), "relative-64")
    println(j)
    if (args.isNotEmpty()) java.io.File(args[0]).writeText(j)
    checkFaders()
    if (args.size > 1) checkFaderAssets(java.io.File(args[1]))
    checkSources()
    checkFeasibility()
    checkStreamFrames()
    checkRadioStations()
    checkSessionProfiles()
    checkInterfaceChoices()
    checkDrawnCurve()
    checkLoopTempo()
    println("ALL OK")
}
