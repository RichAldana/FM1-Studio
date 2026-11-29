package app.fm1mix

fun checkFeasibility() {
    val F = Feasibility
    check(F.judge(Feasibility.Input(listOf(35f), 12f, 5)).level == F.GREEN, "one emulator at 35 %, audio 12 %, 5 fast cores: green")
    check(F.judge(Feasibility.Input(listOf(70f), 12f, 5)).level == F.ORANGE, "an emulator at 70 %: orange")
    check(F.judge(Feasibility.Input(listOf(90f), 12f, 5)).level == F.RED, "an emulator at 90 %: red")
    check(F.judge(Feasibility.Input(listOf(35f, 35f), 12f, 5)).level == F.GREEN, "two emulators at 35 % on 5 fast cores: green")
    check(F.judge(Feasibility.Input(listOf(35f, 35f), 12f, 2)).level == F.ORANGE, "three heavy threads on 2 fast cores: orange")
    check(F.judge(Feasibility.Input(listOf(35f, 35f), 12f, 1)).level == F.RED, "three heavy threads on 1 fast core: red")
    check(F.judge(Feasibility.Input(listOf(35f), 12f, 5, underruns = 2)).level == F.ORANGE, "dropouts while measuring: orange")
    check(F.judge(Feasibility.Input(listOf(35f), 12f, 5, thermal = 3)).level == F.RED, "a very hot phone: red")
    check(F.judge(Feasibility.Input(listOf(35f), 12f, 0)).level == F.GREEN, "cores not known: not held against it")
    check(F.atMhz(0.25f, 120) == 30f && F.atMhz(null, 120) == null, "cost at another clock, from the cost per MHz")
    check(F.fastCores(listOf(2910, 2370, 2370, 2370, 2370, 1700, 1700, 1700, 1700)) == 5, "Tensor G3: 5 fast cores")
    check(F.underruns("1.00x real time | out underruns 7 | ext underruns 0 drops 0") == 7L, "underruns read from the status line")
    println("verdict: " + F.said(F.judge(Feasibility.Input(listOf(70f, 40f), 90f, 2))))

    // ---- the live monitor: the same limits for any phone, held so that the verdict does not flicker
    check(F.judge(Feasibility.Input(listOf(35f), 12f, 5, headroom = 0.95f)).level == F.ORANGE, "heat headroom near 1: orange")
    check(F.judge(Feasibility.Input(listOf(35f), 12f, 5, headroom = 1.05f)).level == F.RED, "heat headroom past 1: red")
    check(F.judge(Feasibility.Input(listOf(35f), 12f, 5, underruns = 6)).level == F.RED, "six dropouts in a minute: red")
    check(F.recommendedMhz(0.20f) == 240 && F.recommendedMhz(0.30f) == 160 && F.recommendedMhz(0.9f) == 80 && F.recommendedMhz(null) == null,
        "recommended clock: 0.20 %/MHz -> 240, 0.30 -> 160, too dear -> 80, unknown -> null")
    val live = Feasibility.Live(5f)
    check(live.verdict() == null, "no verdict before the first window")
    check(live.add(30f, 10f, 0, 5, 0, -1f).level == F.GREEN, "first window: green")
    check(live.add(70f, 10f, 0, 5, 0, -1f).level == F.GREEN, "a first orange window is not believed yet")
    check(live.add(70f, 10f, 0, 5, 0, -1f).level == F.ORANGE, "the second one is")
    check(live.add(30f, 10f, 0, 5, 0, -1f).level == F.ORANGE, "a calm window does not clear it")
    var l = live.level
    repeat(10) { l = live.add(30f, 10f, 0, 5, 0, -1f).level }
    check(l == F.GREEN, "after a calm stretch it goes back to green")
    check(live.add(30f, 10f, 1, 5, 0, -1f).level == F.ORANGE, "a dropout turns it orange at once")
    val l2 = Feasibility.Live(5f)
    l2.add(30f, 10f, 0, 5, 0, -1f)
    check(l2.add(95f, 10f, 0, 5, 0, -1f).level == F.GREEN && l2.add(95f, 10f, 0, 5, 0, -1f).level == F.RED, "a heavy emulator: red after two windows")
    println("live: " + F.said(l2.verdict()!!))
}
