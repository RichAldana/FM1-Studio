package app.fm1mix

fun checkInterfaceChoices() {
    val b = InterfaceChoices.builtIn()
    check(b.size == 3 && b.all { it.builtIn }, "three compositions made by the app")
    check(b[0].lowLatency && !b[0].on("fx") && !b[0].on("loops") && b[0].on("limiter"), "minimal: low delay, no effects, no loops, the limiter stays")
    check(b[2].off.isEmpty() && b[2].recFiles == 4, "every function: nothing off, every source")
    check(InterfaceChoices.FUNCTIONS.map { it.id }.toSet().size == InterfaceChoices.FUNCTIONS.size, "each function has its own id")
    // the estimate: less on, less load; low delay, shorter queues
    val all = b[2]
    val few = b[0]
    val ea = InterfaceChoices.estimate(all, 1f, null, 240)
    val ef = InterfaceChoices.estimate(few, 1f, null, 240)
    check(ef.audioCpu < ea.audioCpu && ef.emuMax < ea.emuMax && ef.extMax < ea.extMax && ef.emuMax == 20 && ea.extMax == 60, "fewer functions and low delay: less load, lower ceilings (20/25 against 50/60 ms)")
    check(Math.abs(InterfaceChoices.estimate(few, 3f, null, 240).audioCpu - ef.audioCpu * 3f) < 0.001f, "the load scales with the phone")
    check(ea.emuCpu == null && InterfaceChoices.estimate(all, 1f, 0.25f, 200).emuCpu == 50f, "the emulator's load needs a measure")
    check(InterfaceChoices.scale(null) == 1f && InterfaceChoices.scale(InterfaceChoices.COMPUTER_PER_MHZ * 4f) == 4f && InterfaceChoices.scale(0.0001f) == 1f, "the scale is 1 unmeasured, never under 1")
    check(InterfaceChoices.estimate(all.withRec(1), 1f, null, 240).audioCpu < ea.audioCpu, "the recorder weighs less with one file")
    // with / without
    val c = all.with("fx", false).with("rec", false)
    check(!c.on("fx") && !c.on("rec") && c.on("loops") && c.with("fx", true).on("fx"), "a function goes off and back on")
    check(c.same(all.with("rec", false).with("fx", false)) && !c.same(all), "same compares the choices")
    // as text
    val mine = listOf(InterfaceChoices.Choice("Scène \"A\"", setOf("fx", "radio"), true, 160, 4), InterfaceChoices.Choice("Maison", emptySet(), false, 0, 1))
    val back = InterfaceChoices.decode(InterfaceChoices.encode(mine + b))
    check(back.size == 2 && back[0].name == "Scène \"A\"" && back[0].off == setOf("fx", "radio") && back[0].lowLatency && back[0].mhz == 160 && back[0].recFiles == 4, "my compositions read back, the made ones are not kept")
    check(back[1].same(mine[1]) && !back[1].same(mine[0]), "same compares what is kept")
    check(InterfaceChoices.decode(null).isEmpty() && InterfaceChoices.decode("nope").isEmpty() && InterfaceChoices.decode("{}").isEmpty(), "what is not a list gives none")
    val many = (1..5).map { InterfaceChoices.Choice("p$it", emptySet(), false, 0, 1) }
    check(InterfaceChoices.decode(InterfaceChoices.encode(many)).size == InterfaceChoices.MAX, "at most three")
    check(InterfaceChoices.decode("[{\"low\":true},{\"name\":\"x\"}]").map { it.name } == listOf("x"), "a composition without a name is left out")
    check(InterfaceChoices.decode("[{\"name\":\"x\",\"off\":[\"fx\",\"nothing\"],\"rec\":99}]")[0].let { it.off == setOf("fx") && it.recFiles == 4 }, "an unknown function is left out, the files are bounded")
    check(InterfaceChoices.offOf("fx, loops,bogus") == setOf("fx", "loops") && InterfaceChoices.offOf(null).isEmpty(), "the list of what is off reads back")
    check(InterfaceChoices.offOf(InterfaceChoices.offText(setOf("rec", "fx"))) == setOf("fx", "rec"), "and writes")
    check(InterfaceChoices.weightText(InterfaceChoices.fn("motion")!!, 1f, true).isNotEmpty(), "a weight is said")
}
