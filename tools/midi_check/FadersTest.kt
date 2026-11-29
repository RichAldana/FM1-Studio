package app.fm1mix

fun checkFaders() {
    Faders.decode("")
    check(Faders.list.all { !it.assigned }, "the faders start with no CC")
    Faders.list[0].cc = 21; Faders.list[0].ch = 1; Faders.list[3].cc = 7; Faders.list[3].ch = 2; Faders.list[3].origin = 64
    val s = Faders.encode()
    Faders.decode(s)
    check(Faders.list[3].cc == 7 && Faders.list[3].ch == 2 && Faders.list[3].origin == 64 && Faders.list[0].cc == 21, "kept and read back: $s")
    val m = Faders.message(Faders.list[3], 100)!!
    check((m[0].toInt() and 0xFF) == 0xB1 && m[1].toInt() == 7 && m[2].toInt() == 100, "a fader's message: CC 7 on channel 2")
    check(Faders.message(Faders.list[1], 5) == null, "a fader with no CC sends nothing")
    check(Faders.forCc(2, 7) == 3 && Faders.forCc(1, 7) == -1, "a CC belongs to a fader only on its own channel")
    val got = ArrayList<Pair<Int, Int>>()
    val b = byteArrayOf(0xF8.toByte(), 0xB0.toByte(), 21, 50, 0x90.toByte(), 60, 100, 0xB1.toByte(), 7, 90, 0xB0.toByte(), 22, 5)
    val n = Faders.takeOut(b, b.size) { i, v -> got.add(Pair(i, v)) }
    check(got == listOf(Pair(0, 50), Pair(3, 90)), "the faders' CCs are taken out: $got")
    check(n == 7 && (b[0].toInt() and 0xFF) == 0xF8 && (b[1].toInt() and 0xFF) == 0x90 && (b[4].toInt() and 0xFF) == 0xB0 && b[5].toInt() == 22, "the rest stays in order ($n bytes)")
    Faders.decode("junk|999:99:-5:300")
    check(Faders.list[1].cc == -1 && Faders.list[1].ch == 16 && Faders.list[1].origin == 0 && Faders.list[1].value == 127, "bad values are put back in range")
    Faders.decode("21:1:0:0|-1:1:0:0|-1:1:0:0|7:2:64:0|-1:1:0:0|-1:1:0:0|-1:1:0:0|-1:1:0:0")
    val txt = Faders.profileText("Mon panneau", Faders.encode())
    val back = Faders.parseProfile(txt)
    check(back != null && back.first == "Mon panneau" && back.second == Faders.encode(), "a profile written and read back")
    check(Faders.parseProfile("hello") == null && Faders.parseProfile("fm1mix-faders 1\nx\n1:2:3:4\n") == null, "a file that is not a profile is refused")
    check(Faders.fileName("Mon panneau / live!") == "Mon-panneau---live.txt".replace("---", "---") && Faders.fileName("   ") == "faders.txt", "a file name from a name: ${Faders.fileName("Mon panneau / live!")}")
    // 0.54: a name over a fader
    Faders.decode("")
    Faders.list[0].cc = 74; Faders.list[0].label = "CUTOFF"; Faders.list[2].cc = 5
    val named = Faders.encode()
    check(named.startsWith("74:1:0:0:CUTOFF|") && named.split("|")[2] == "5:1:0:0", "a name is written as a fifth field, only when there is one: $named")
    Faders.decode(named)
    check(Faders.list[0].label == "CUTOFF" && Faders.list[0].title() == "CUTOFF" && Faders.list[2].title() == "CC 5" && Faders.list[1].title() == "—", "read back: the name, or CC n, or a dash")
    check(Faders.cleanLabel("  cutoff-long ") == "CUTOFF" && Faders.cleanLabel("a:b|c") == "ABC" && Faders.cleanLabel("é!?") == "" && Faders.cleanLabel(null) == "", "a name is capitals, at most ${Faders.LABEL_MAX}, no separators")
    Faders.decode("21:1:0:0|7:2:64:0:atk|-1:1:0:0|-1:1:0:0|-1:1:0:0|-1:1:0:0|-1:1:0:0|-1:1:0:0")
    check(Faders.list[0].label == "" && Faders.list[1].label == "ATK" && Faders.list[1].cc == 7 && Faders.list[1].ch == 2, "an old line (no names) reads as before; a lower-case name is put in capitals")
    check(Faders.stripLabels(named) == named.split("|").joinToString("|") { it.split(":").take(4).joinToString(":") } && Faders.hasLabels(named) && !Faders.hasLabels(Faders.stripLabels(named)), "stripLabels / hasLabels")
    val c = Faders.list[1].copy()
    check(c.label == "ATK" && c.cc == 7, "copy keeps the name")
}

/** the faders profiles that come with the app (assets/fader-profiles) are all well formed, and no name or file clashes */
fun checkFaderAssets(dir: java.io.File) {
    val files = (dir.listFiles() ?: emptyArray()).filter { it.name.endsWith(".txt") }.sortedBy { it.name }
    check(files.size >= 11, "the faders profiles that come with the app are there: ${files.size}")
    val names = HashSet<String>(); val fileNames = HashSet<String>()
    for (f in files) {
        val pr = Faders.parseProfile(f.readText())
        check(pr != null, "${f.name} is a faders profile")
        if (pr == null) continue
        Faders.decode(pr.second)
        check(Faders.list.any { it.assigned }, "${f.name}: at least one fader has a CC")
        check(Faders.list.all { !it.assigned || (it.cc in 0..127 && it.ch in 1..16) }, "${f.name}: every CC and channel is in range")
        check(Faders.encode() == pr.second, "${f.name}: read back unchanged")
        check(names.add(pr.first), "${f.name}: its name is its own (${pr.first})")
        check(fileNames.add(Faders.fileName(pr.first)), "${f.name}: its file name once copied is its own")
        check(f.readText().lines().getOrNull(3)?.startsWith("source:") == true, "${f.name}: says where it comes from")
    }
    Faders.decode("")
}
