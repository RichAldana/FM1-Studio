package app.fm1mix

fun checkSessionProfiles() {
    val b = SessionProfiles.builtIn(1, 31)
    check(b.size == 3 && b.all { it.builtIn }, "three profiles made by the app")
    check(b[0].lowLatency && !b[2].lowLatency && b[2].mhz == 240 && b[2].recSources == 31 && b[0].recSources == 1, "live: low latency, studio: 240 MHz and every recorder source")
    check(SessionProfiles.delays(true) == Pair(20, 25) && SessionProfiles.delays(false) == Pair(50, 60), "the delays are the buffers'")
    check(SessionProfiles.emuLoad(null, 240) == null, "never measured: no figure")
    check(SessionProfiles.emuLoad(0.25f, 200) == 50f, "the load follows the clock")
    val mine = listOf(SessionProfiles.Profile("Scène \"A\"", true, 160, true, false, false, 9), SessionProfiles.Profile("Maison", false, 0, false, true, true, 1))
    val back = SessionProfiles.decode(SessionProfiles.encode(mine + b))
    check(back.size == 2 && back[0].name == "Scène \"A\"" && back[0].mhz == 160 && back[0].adpf && !back[0].limiter && !back[0].feasCheck && back[0].recSources == 9, "my profiles read back, the made ones are not kept")
    check(back[1].same(mine[1]) && !back[1].same(mine[0]), "same compares the settings")
    check(SessionProfiles.decode(null).isEmpty() && SessionProfiles.decode("nope").isEmpty() && SessionProfiles.decode("{}").isEmpty(), "what is not a list gives none")
    val many = (1..5).map { SessionProfiles.Profile("p$it", false, 0, false, true, true, 1) }
    check(SessionProfiles.decode(SessionProfiles.encode(many)).size == SessionProfiles.MAX, "at most three")
    check(SessionProfiles.decode("[{\"low\":true},{\"name\":\"x\"}]").map { it.name } == listOf("x"), "a profile without a name is left out; the rest has safe defaults")
    check(SessionProfiles.decode("[{\"name\":\"x\"}]")[0].let { it.limiter && it.feasCheck && it.recSources == 1 }, "defaults: limiter and check on, the mix")
}
