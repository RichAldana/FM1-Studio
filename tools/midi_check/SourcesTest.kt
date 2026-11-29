package app.fm1mix

fun checkSources() {
    val s = Sources.simple("Chordism")
    check(s.sources.map { it.id } == listOf("emu", "fm1-a", "loops"), "the simple set-up: the emulated one, the FM-1, the loops")
    s.byId(Sources.FM1_A)!!.ident = Sources.Ident(0x1209, 0x0001, "LOOM-8 FM-1", "Felucca", "", "/dev/bus/usb/001/004")
    s.byId(Sources.FM1_A)!!.name = "Lead\tA"
    s.clock = "app"; s.out = "phone"; s.panel = ""
    val back = Sources.decode(Sources.encode(s))!!
    val a = back.byId(Sources.FM1_A)!!
    check(back.clock == "app" && back.out == "phone" && back.panel == "", "the roles read back")
    check(a.name == "Lead\tA" && a.ident!!.product == "LOOM-8 FM-1" && a.ident!!.vid == 0x1209 && a.ident!!.port == "/dev/bus/usb/001/004", "a source and its identity read back")
    check(back.byId("emu")!!.name == "Chordism" && back.byId("emu")!!.ident == null, "the emulated one has no USB identity")
    check(Sources.decode("hello") == null && Sources.decode("") == null, "a text that is not a set-up is refused")
    val partial = Sources.decode("fm1mix-setup 1\nclock\tauto\n")!!
    check(partial.sources.size == 3, "a set-up missing its sources gets the fixed three back")
    val kept = Sources.Ident(0x1209, 1, "LOOM-8 FM-1")
    check(Sources.fit(kept, Sources.Ident(0x1209, 1, "loom-8 fm-1")) == 2, "same identity and name: 2")
    check(Sources.fit(kept, Sources.Ident(0x1209, 1, "Chordism FM-1")) == 1, "same identity, another firmware's name: 1")
    check(Sources.fit(kept, Sources.Ident(0x0499, 1, "LOOM-8 FM-1")) == 0, "another maker: 0")
    check(Sources.fit(Sources.Ident(0x1209, 1, "x", serial = "A1"), Sources.Ident(0x1209, 1, "y", serial = "A1")) == 3, "the same serial number: 3")
    check(Sources.fit(Sources.Ident(0x1209, 1, "x", serial = "A1"), Sources.Ident(0x1209, 1, "x", serial = "B2")) == 0, "another serial number: 0")
}
