package app.fm1mix

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.security.MessageDigest

/**
 * One screen: a top bar (firmware ▾, slicer, record, power, MIDI light, CPU, menu) over two zones that each show
 * one page at a time, a swipe from their edge to change (Zones.kt): the middle one the FM-1's screen, encoders and
 * buttons, the recorder (RecorderView) or the effects (FxPadView: two thirds pad, a third to choose); the bottom
 * one the keyboard or the mixer (MixerView). The first time, no firmware: the user picks one in the catalogue; then the machine powers
 * on by itself with the last one chosen. Menus are bottom sheets (Sheet.kt).
 */
/** shown in About and in error reports; keep in step with versionName (app/build.gradle.kts) */
const val APP_VERSION = "0.99.0"

class MainActivity : ComponentActivity() {
    private lateinit var panel: PanelView
    private lateinit var fwBtn: BarButton
    private lateinit var ctlSwitch: ModeSwitch
    private lateinit var outSwitch: ModeSwitch
    private lateinit var powerBtn: PowerButton
    private lateinit var keysPanel: PanelView
    private lateinit var padsView: PadsView
    private lateinit var chordsView: ChordsView
    private val chordState = ChordState()
    private lateinit var recView: RecorderView
    private lateinit var mixView: MixerView
    /** the loop player (Loops.kt, native/src/loops.rs): its page in the middle zone */
    private val loopBank by lazy { LoopBank(this) }
    private lateinit var loopsView: LoopsView
    /** 0.89: the bank pads and their sequencer (BankPads.kt, SeqView.kt, native/src/pads.rs) */
    private val bankPads by lazy { BankPads(this, prefs) }
    private lateinit var seqView: SeqView
    /** the motions (Motion.kt): their page in the middle zone */
    private lateinit var motionView: MotionView
    private val motionFile get() = File(filesDir, "motion.json")
    private var motionSaveQueued = false
    private lateinit var namePill: NamePill
    /** the project open (Project.kt): its name, its file, what it was when saved (fingerprint()) */
    private var projName = ""
    private var projUri: android.net.Uri? = null
    /** until then, what the project is becomes what it was saved as (its loops are still loading) */
    private var projSettleUntil = 0L
    /** bumped by the motions on every change: their part of the fingerprint is worked out again only then */
    @Volatile private var motionRev = 0
    private var motionFpRev = -1
    private var motionFp = 0
    /** what "Exporter" writes: the project at the moment its sheet opened */
    private var exportSnap: Project.Snapshot? = null
    /** the watch over the phone's load: since when it has been too much (0: it is not) */
    private var overSince = 0L
    private var pickSlot = 0
    private val m4 = FloatArray(6)        // the peaks: emulated, real, what plays, what is recorded, the loops, the radio
    private val statPeak = FloatArray(2)
    private lateinit var recBtn: TextView
    private var recSize = 17f
    private val recorder by lazy { Recorder(this) }
    private lateinit var midiLamp: MidiLamp
    /** the plugged FM-1's panel lent to the emulated one (PANEL MIDI: LOOM-8, Skiff-Remote...) */
    private val panelRemote by lazy { PanelRemote(this) { onPanel(it) } }
    /** the emulated FM-1's clock out to the plugged one (its option, the emulated one the master) */
    private val clockOut by lazy { ClockOut(this, panelRemote) }
    /** the MIDI mode and profile before the panel came, put back when it goes */
    private var beforePanel: Pair<Int, String>? = null
    private lateinit var cpu: TextView
    private lateinit var status: TextView
    /** until when a message (notify) holds the status line: the diagnostic does not overwrite it before */
    private var noticeUntil = 0L
    /**
     * An info message, on the status line at the top (the diagnostic's place and look: the sheets rise from the bottom and
     * leave it in view) instead of the system's toast at the bottom. It holds [LONG_MS] or [SHORT_MS], then the status
     * comes back by itself.
     */
    private fun notify(msg: String, long: Boolean = false) {
        status.text = msg
        status.setTextColor(INK)
        noticeUntil = android.os.SystemClock.uptimeMillis() + if (long) 6000L else 3500L
    }
    private val ui = Handler(Looper.getMainLooper())
    /** the web radio (RadioPlayer.kt): one station at a time, into the mixer's radio strip */
    private val radio = RadioPlayer(APP_VERSION) { ui.post { sheet?.refresh(); refreshRecChips() } }
    private var radioList: List<RadioStations.Station>? = null
    private val loopTempo = FloatArray(3)
    private var metroBtn: BarButton? = null
    private var tempoPop: android.widget.PopupWindow? = null
    private var radioListMsg = ""
    private val audio by lazy { AudioIo(this) }
    private val midi by lazy { MidiIn(this) }
    private val prefs by lazy { getSharedPreferences("fm1mix", MODE_PRIVATE) }
    /** the functions turned off in Réglages › Mon interface (InterfaceChoices.kt): their pages are not there, their sound is not made */
    private var ifOffSet: Set<String>? = null      // (read at first use: prefs needs the Activity attached, not yet in its constructor)
    private var ifOff: Set<String>
        get() = ifOffSet ?: run {
            var off = InterfaceChoices.offOf(prefs.getString("ifOff", null))
            // (0.71.2: Motion is off unless asked for in Ma session: turned off once for what was kept before)
            if (!prefs.getBoolean("motionOffDone", false)) {
                off = off + "motion"
                prefs.edit().putBoolean("motionOffDone", true).putString("ifOff", InterfaceChoices.offText(off)).apply()
            }
            off
        }.also { ifOffSet = it }
        set(v) { ifOffSet = v }
    private fun ifOn(id: String) = id !in ifOff
    /** the firmware manager (FirmwareManager.kt): the real FM-1 flashed, backed up, the bank */
    private val fwm by lazy { FirmwareManager(this, fwHost) }
    /** the manager has the FM-1's MIDI to itself (a flash, a backup): MidiIn deaf, PANEL MIDI let go */
    private var fwHeld = false
    /** a backup to give back to the emulated FM-1 once it has started (its USB cable in for that start) */
    private var pendingRestore: FirmwareBank.Save? = null
    private var pickedFw: ((ByteArray, String) -> Unit)? = null

    /** "cat:<id>" for a firmware of the catalogue (downloaded into the app), "file:<name>" for one imported. */
    private var firmware = DEFAULT_FW
    private val store by lazy { FirmwareStore(File(filesDir, "firmware")) { assets.open("firmwares-fm1emu.json").use { it.readBytes().toString(Charsets.UTF_8) } } }
    @Volatile private var catalog: FirmwareCatalog.Catalog? = null
    @Volatile private var downloading: String? = null
    private var downloadPct = -1
    private var lastDownloadUi = 0L
    private var sheet: Sheet? = null
    private var running = false
    private var booting = false
    private var flashFile: File? = null
    private var mhz = 240
    private var newChip = false
    private var audioMsg = ""
    private var midiMode = 0                       // 0 clock only, 1 thru, 2 panel
    private var profileName = "remotefm1-panel.json"
    private var modeMsg = ""
    private var gEmuPct = 100
    private var gExtPct = 100
    private var balEmuPct = 0                       // -100 left .. 100 right
    private var balExtPct = 0
    private var balLoopPct = 0
    private var masterPct = 100
    /** the loops' strip (its fader; each loop has its own volume too) */
    private var loopPct = 100
    /** the mixer's on/off: the emulated FM-1 (its firmware's), the real one, the master, the loops */
    private val muted = BooleanArray(5)       // the strips off: emulated, FM-1, master, loops, radio
    /** the emulated keyboard's octave as the app follows it (OCT- / OCT+ pressed on the screen or the FM-1's panel) */
    private var octave = 0
    /** the EQs' bands in dB: [source * 3 + band], sources EQ_EMU, EQ_EXT, EQ_MASTER, bands low, mid, high */
    /** the EQs, [strip * 3 + band] dB: 0 emulated, 1 FM-1, 2 master, 3 the loops' strip, 4 the web radio */
    private val eqDb = IntArray(15)
    private var outTarget = AudioIo.OUT_FM1
    private var lowLatency = false
    private var offsetMs = 0                        // > 0: the real FM-1 later; < 0: the emulated one later
    private var limiter = true
    private val ai = FloatArray(3)
    private var lastMidiCount = 0
    private var lastCaptured = 0L
    private var lastCaptureMs = 0L
    private var lastClock = 0L
    private val px = ShortArray(240 * 240)
    private val leds = FloatArray(41)
    private val mt = FloatArray(2)
    private val mi = IntArray(2)
    private val pin = IntArray(10)

    companion object {
        /** none: the user picks the first firmware (then the last one chosen comes back) */
        const val DEFAULT_FW = ""
        /** the emulated clock follows the firmware's measured minimum (with a margin) */
        const val MHZ_AUTO = 0
        /** the live feasibility test judges a window this long (s) */
        const val LIVE_SEC = 5
        const val PANEL_PROFILE = "remotefm1-panel.json"
        val AMBER = 0xFFF29B38.toInt()
        val KNOB_SPEEDS = listOf(1 to "¼×", 2 to "½×", 4 to "1×", 8 to "2×")
        val NOTE_NAMES get() = arrayOf(tr("Aucune", "None"), tr("Les do", "The Cs"), tr("Toutes", "All"))
        val NOTE_SUBS get() = arrayOf(tr("Des touches nues", "Bare keys"), tr("C4, C5… : repères légers, avec l'octave", "C4, C5…: light marks, with the octave"), tr("Chaque note, les do avec leur octave", "Every note, the Cs with their octave"))
        val INK = 0xFFD9D6CE.toInt()
        val DIM = 0xFF8E8C87.toInt()
    }

    /**
     * A firmware file the person brought from outside the app (to run in the emulated FM-1 or to flash): kept on the
     * phone with the ones downloaded from the Hub (filesDir/firmware: listed in the catalogue, under "On the phone", and
     * offered when flashing) and in the bank's folder (Documents/FM1 Mix/Firmwares/Importes). Returns the name it has.
     * The name is the one the file shows, with a suffix when that name is taken by another file; the same file twice adds nothing.
     */
    private fun keepImportedFirmware(bytes: ByteArray, shown: String?, fallback: String): String {
        val dir = File(filesDir, "firmware").apply { mkdirs() }
        val name = FirmwareStore.importName(dir, shown, fallback, bytes)
        val f = File(dir, name)
        if (!f.exists()) f.writeBytes(bytes)
        Thread { runCatching { fwm.bank.keepImported(name, bytes) } }.start()
        return name
    }

    /** the firmware files brought from outside, newest first (".fwsc", and the extensionless ones an earlier import left under the picker's number) */
    private fun importedFirmwares(): List<File> =
        File(filesDir, "firmware").listFiles()?.filter { it.isFile && (it.name.endsWith(".fwsc", true) || !it.name.contains('.')) }?.sortedByDescending { it.lastModified() } ?: emptyList()

    private val importFw = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@registerForActivityResult
            val name = keepImportedFirmware(bytes, Project.shownName(this, uri), (uri.lastPathSegment ?: "firmware.fwsc").substringAfterLast(':'))
            selectFirmware("file:$name")
        }
    }
    private val pickFwFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val then = pickedFw
        pickedFw = null
        if (uri != null && then != null) {
            val r = runCatching {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException()
                val name = Project.shownName(this, uri) ?: (uri.lastPathSegment ?: "firmware.fwsc").substringAfterLast('/').substringAfterLast(':')
                bytes to name
            }.getOrNull()
            if (r == null) notify(tr("Fichier illisible", "Unreadable file"), long = true) else then(r.first, r.second)
        }
    }

    private val fwHost = object : FirmwareManager.Host {
        override fun catalog() = cat().entries
        override fun installed(e: FirmwareCatalog.Entry): File? = store.installed(e.id)?.takeIf { it.version == e.version }?.file
        override fun download(e: FirmwareCatalog.Entry, then: (File?, String?) -> Unit) =
            fetch(e) { err -> then(if (err == null) store.installed(e.id)?.file else null, err) }
        override fun hold(on: Boolean) {
            fwHeld = on
            midi.paused = on
            if (on) panelRemote.stop() else panelRemote.start()
        }
        override fun emulate(e: FirmwareCatalog.Entry, save: FirmwareBank.Save?) {
            if (save == null || save.data == null) { runFirmwarePlain(e); return }
            pendingRestore = save
            Native.setEmuUsb(true)
            if (firmware == "cat:${e.id}" && (running || booting) && store.isCurrent(e)) { sheet?.close(); powerOff(); powerOn() }
            else runFirmwarePlain(e)
        }
        override fun pickFile(then: (ByteArray, String) -> Unit) { pickedFw = then; pickFwFile.launch(arrayOf("*/*")) }
        override fun importedFiles(): List<File> = importedFirmwares()
        override fun keepImported(bytes: ByteArray, name: String) { keepImportedFirmware(bytes, name, name) }
        override fun runFile(bytes: ByteArray, name: String) { selectFirmware("file:" + keepImportedFirmware(bytes, name, name)) }
        override fun installedOlder(e: FirmwareCatalog.Entry): Boolean = store.installed(e.id)?.let { it.version != e.version } == true
        override fun share(f: File, mime: String, subject: String) {
            val uri = androidx.core.content.FileProvider.getUriForFile(this@MainActivity, "$packageName.export", f)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = mime
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, subject)
                clipData = android.content.ClipData.newRawUri("", uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { startActivity(android.content.Intent.createChooser(send, subject)) }
                .onFailure { notify(tr("Aucune application pour l'envoyer", "No app to send it"), long = true) }
        }
        override fun say(text: String) { status.text = text }
        override fun notice(text: String, long: Boolean) = notify(text, long)
    }

    /** the system's file picker, opened in [folder] (Music/FM1 Mix for the loops, Documents/Fm1mix projects) */
    private class OpenInFolder(private val folder: android.net.Uri) : androidx.activity.result.contract.ActivityResultContract<Array<String>, android.net.Uri?>() {
        override fun createIntent(context: android.content.Context, input: Array<String>) =
            android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(android.content.Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(android.content.Intent.EXTRA_MIME_TYPES, input)
                putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, folder)
            }
        override fun parseResult(resultCode: Int, intent: android.content.Intent?): android.net.Uri? =
            if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
    }
    private val pickLoop = registerForActivityResult(OpenInFolder(android.provider.DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents", "primary:" + android.os.Environment.DIRECTORY_MUSIC + "/" + Recorder.FOLDER))) { uri ->
        if (uri != null) pickedLoop(pickSlot, uri)
    }
    private var pickPadIndex = 0
    private val pickPad = registerForActivityResult(OpenInFolder(android.provider.DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents", "primary:" + android.os.Environment.DIRECTORY_MUSIC + "/" + Recorder.FOLDER))) { uri ->
        if (uri != null) bankPads.load(pickPadIndex, uri) { e -> if (e.isNotEmpty()) notify(e, long = true) }
    }
    private val pickProject = registerForActivityResult(OpenInFolder(Project.folderUri())) { uri ->
        if (uri != null) openProject(uri)
    }
    /** "Enregistrer sous…": the system's picker, to create the file where one wants (input: the file's name) */
    private class CreateIn(private val folder: android.net.Uri) : androidx.activity.result.contract.ActivityResultContract<String, android.net.Uri?>() {
        override fun createIntent(context: android.content.Context, input: String) =
            android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(android.content.Intent.CATEGORY_OPENABLE)
                type = if (input.endsWith(".zip")) "application/zip" else "application/octet-stream"
                putExtra(android.content.Intent.EXTRA_TITLE, input)
                putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, folder)
            }
        override fun parseResult(resultCode: Int, intent: android.content.Intent?): android.net.Uri? =
            if (resultCode == android.app.Activity.RESULT_OK) intent?.data else null
    }
    private val exportTo = registerForActivityResult(CreateIn(Project.folderUri())) { uri ->
        val s = exportSnap
        if (uri != null && s != null) {
            val light = prefs.getBoolean("ex.light", false)
            val flac = prefs.getBoolean("ex.flac", true)
            notify(tr("Export…", "Exporting…"))
            saver.execute {
                val msg = runCatching {
                    contentResolver.openOutputStream(uri, "wt")!!.use { Project.write(it, s, light, flac) }
                    tr("Projet exporté : ", "Project exported: ") + (Project.shownName(this, uri) ?: s.name)
                }.getOrElse { tr("Export raté : ", "Export failed: ") + (it.message ?: it.toString()) }
                ui.post { notify(msg, long = true) }
            }
        }
    }

    /** a sound chosen for slot [i]: longer than 30 s, the passage screen first; else in as it is */
    private fun pickedLoop(i: Int, uri: android.net.Uri) {
        loopBank.probe(uri) { sec, err ->
            when {
                sec == null -> notify(tr("Boucle ${i + 1} : ", "Loop ${i + 1}: ") + err, long = true)
                sec > 30.05 -> openPassage(i, uri)
                else -> loopBank.load(i, uri) { e -> if (e.isNotEmpty()) notify(e, long = true) }
            }
        }
    }
    private var passage: android.app.Dialog? = null
    private val ble by lazy { BleScan(this, ui) }
    private var bleShown = false
    private val askBle = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.all { it }) { val e = ble.start(); if (e.isNotEmpty()) notify(e, long = true) }
        else notify(tr("Sans l'autorisation Bluetooth, le contrôleur ne peut pas être cherché.", "Without the Bluetooth permission the controller cannot be looked for."), long = true)
        sheet?.refresh()
    }
    private val askNotif = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (running) { audio.stop(); audioMsg = audio.start(ok) }
    }

    // ------------------------------------------------------------------ 0.56: my files (taking back, the audio manager)

    private var freshInstall = false
    private var panelViews: Map<String, View> = emptyMap()
    private var bottomViews: Map<String, View> = emptyMap()
    private var swipeZones: List<SwipeZone> = emptyList()
    private var recoveryShown = false
    private var recoveryMsg = ""
    private var recoveryBusy = false
    private var fmList: List<FileTools.Audio> = emptyList()
    private val fmSel = HashSet<android.net.Uri>()
    private val askAudio = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        notify(if (ok) tr("Lecture des enregistrements autorisée.", "Reading the recordings allowed.")
            else tr("Lecture refusée : les anciens enregistrements restent cachés à l'App.", "Refused: the old recordings stay hidden from the app."), long = true)
        fmLoad(); sheet?.refresh()
    }
    private val pickOldFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) takeBackFiles(uri) }
    private val confirmDelete = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == RESULT_OK) notify(tr("Fichiers supprimés.", "Files deleted."))
        fmSel.clear(); fmLoad(); sheet?.refresh()
    }

    private fun fmLoad() { fmList = FileTools.audio(this) }

    // ------------------------------------------------------------------ 0.56: the panels (their order, how to change page)

    private val PANEL_IDS = listOf("fm1", "fx", "motion", "loops", "rec", "seq")
    private fun panelName(id: String) = when (id) {
        "fm1" -> "FM-1"; "fx" -> tr("Effets", "Effects"); "motion" -> "Motion"; "loops" -> tr("Boucles", "Loops"); "seq" -> tr("Séquenceur", "Sequencer"); else -> tr("Enregistreur", "Recorder")
    }
    /** every panel, in the order chosen (the original one by default; a panel not listed goes after) */
    private fun orderOf(key: String, all: List<String>): List<String> {
        val kept = (prefs.getString(key, null) ?: "").split(',').filter { it in all }.distinct()
        return kept + all.filter { it !in kept }
    }
    private fun panelOrder() = orderOf("panelOrder", PANEL_IDS)

    // the bottom zone's pages: the keyboard, the pads, the mixer and EQ, the faders
    private val BOTTOM_IDS = listOf("keys", "pads", "mix", "faders", "chords")
    private fun bottomName(id: String) = when (id) { "keys" -> tr("Clavier", "Keyboard"); "pads" -> "Pads"; "mix" -> tr("Mixeur et EQ", "Mixer and EQ"); "chords" -> tr("Accords", "Chords"); else -> "Faders" }
    private fun bottomOrder() = orderOf("panelOrderBottom", BOTTOM_IDS)
    private fun bottomOn(id: String) = when (id) {
        "keys" -> prefs.getBoolean("keysOn", prefs.getInt("strip", 0) != 1)
        "pads" -> prefs.getBoolean("padsOn", prefs.getInt("strip", 0) >= 1)
        "mix" -> true
        "chords" -> prefs.getBoolean("chordsOn", false)
        else -> prefs.getBoolean("fadersOn", false)
    }
    private fun shownBottom() = bottomOrder().filter { bottomOn(it) }
    /** the panels the composition keeps, in order */
    private fun shownPanels() = panelOrder().filter { it == "fm1" || ifOn(it) }

    private fun orderSummary(bottom: Boolean) =
        if (bottom) shownBottom().joinToString(" · ") { bottomName(it) } else shownPanels().joinToString(" · ") { panelName(it) }

    /** a small capture of a panel as it is now (null when it has never been laid out) */
    private fun shotOf(v: View?): android.graphics.Bitmap? {
        if (v == null || v.width <= 0 || v.height <= 0) return null
        val sc = 360f / v.width
        return runCatching {
            val b = android.graphics.Bitmap.createBitmap(360, (v.height * sc).toInt().coerceAtLeast(1), android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b); c.scale(sc, sc); v.draw(c); b
        }.getOrNull()
    }

    private fun Sheet.Page.panelOrderPage(bottom: Boolean) {
        val all = if (bottom) BOTTOM_IDS else PANEL_IDS
        val key = if (bottom) "panelOrderBottom" else "panelOrder"
        val nameOf: (String) -> String = if (bottom) { id -> bottomName(id) } else { id -> panelName(id) }
        val views = if (bottom) bottomViews else panelViews
        val ids = (if (bottom) shownBottom() else shownPanels()).toMutableList()
        group()
        note(tr("Fais glisser le carrousel pour choisir un panneau ; « Plus tôt » et « Plus tard » le déplacent. Tu peux aussi le tenir et le glisser. Seuls les panneaux de ta composition sont là.",
            "Slide the carousel to choose a panel; \"Earlier\" and \"Later\" move it. You can also hold it and slide it. Only the panels of your composition are here."))
        val v = PanelOrderView(ctx, ids, all.associateWith { nameOf(it) }, ids.associateWith { shotOf(views[it]) }) { now ->
            val full = orderOf(key, all).toMutableList()
            val slots = full.indices.filter { full[it] in now }
            slots.zip(now).forEach { (i, id) -> full[i] = id }
            prefs.edit().putString(key, full.joinToString(",")).apply()
        }
        root.addView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val off = all.filter { it !in ids }
        if (off.isNotEmpty()) {
            group(tr("Pas dans ta composition", "Not in your composition"))
            note(off.joinToString(", ") { nameOf(it) } + if (bottom) tr(" : écarté par la disposition de l'écran ou le panneau de faders (plus bas dans Ma session).", ": left out by the screen layout or the faders panel (below in My session).")
                else tr(" : désactivé. Coche-le dans ta composition pour le ranger ici.", ": off. Turn it on in your composition to place it here."))
        }
        group()
        action(tr("Revenir à l'ordre d'origine", "Back to the original order")) { prefs.edit().remove(key).apply(); sheet.pop(); sheet.refresh() }
        note(tr("L'ordre change à la prochaine ouverture de l'app.", "The order changes the next time the app opens."))
    }

    // ------------------------------------------------------------------ 0.94: upright or on its side
    private lateinit var rootV: LinearLayout
    private lateinit var barView: View
    private var midAllL: List<Triple<String, View, String>> = emptyList()
    private var midShownL: List<Triple<String, View, String>> = emptyList()
    private var bottomShownL: List<Triple<String, View, String>> = emptyList()
    private var landTop: LandTop? = null
    private var landNow: Boolean? = null
    private var barGrid = false

    /** "orient": 0 follows the phone (the user's rotation lock too), 1 upright, 2 on its side */
    private fun orientPref() = prefs.getInt("orient", 0)
    private fun applyOrientation() {
        requestedOrientation = when (orientPref()) {
            1 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            2 -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
            else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
    }
    private fun orientName(k: Int) = when (k) { 1 -> tr("Portrait", "Portrait"); 2 -> tr("Paysage", "Landscape"); else -> tr("Automatique", "Automatic") }

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        if (::rootV.isInitialized) runCatching { arrange(c.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE) }
            .onFailure { Crumb.mark("arrange: $it") }
    }

    /** the landscape pastilles' short names */
    private fun landName(id: String) = when (id) {
        "keys" -> tr("CLAV", "KEYS"); "pads" -> "PADS"; "mix" -> "MIX"; "faders" -> "FAD"; "chords" -> tr("ACC", "CHD"); "seq" -> "SEQ"
        "fx" -> tr("Effets", "Effects"); "motion" -> "Motion"; "loops" -> tr("Boucles", "Loops"); "rec" -> tr("Enreg.", "Rec"); else -> id
    }

    /** lay the screen out upright (the two zones that slide) or on its side (the FM-1 fixed, its drawers, the strip) */
    private fun arrange(land: Boolean) {
        if (landNow == land) return
        landNow = land
        landTop?.release(); landTop = null
        rootV.removeAllViews()
        (listOf(barView, status as View) + midShownL.map { it.second } + bottomShownL.map { it.second }).forEach { v ->
            (v.parent as? ViewGroup)?.removeView(v); v.translationX = 0f; v.translationY = 0f }
        // 0.95.1: on its side the phone's status bar goes (a swipe from the top brings it back a moment): more room
        runCatching {
            val ic = window.insetsController
            if (ic != null) {
                if (land) {
                    ic.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    ic.hide(android.view.WindowInsets.Type.statusBars())
                } else ic.show(android.view.WindowInsets.Type.statusBars())
            }
        }
        val barH = dp(56) + dp(9)
        // 0.95.2: on its side the bar is a block of three rows beside the FM-1 (built again on each turn)
        if (barGrid != land) {
            barGrid = land
            barView = topBar(land)
            runCatching { showPower(); showSwitches() }
        }
        status.textSize = if (land) 10f else 11f
        status.maxLines = if (land) 4 else 2
        if (!land) {
            rootV.addView(barView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, barH).apply { setMargins(dp(10), dp(6), dp(10), 0) })
            status.setPadding(dp(18), dp(4), dp(18), 0)
            rootV.addView(status)
            val midShown = midShownL
            val kept = midAllL.getOrNull(prefs.getInt("pageMid2", 0).coerceIn(0, midAllL.size - 1))
            val mid = SwipeZone(this, midShown.map { it.second }, midShown.map { it.third },
                midShown.indexOfFirst { it === kept }.coerceAtLeast(0)) { prefs.edit().putInt("pageMid2", midAllL.indexOfFirst { a -> a === midShown[it] }).apply() }
            val bottomShown = bottomShownL
            val bottomStart = bottomShown.indexOfFirst { it.first == prefs.getString("pageBottomId", null) }.takeIf { it >= 0 }
                ?: prefs.getInt("pageBottom", 0).coerceIn(0, bottomShown.size - 1)
            val bottom = SwipeZone(this, bottomShown.map { it.second }, bottomShown.map { it.third }, bottomStart) {
                prefs.edit().putInt("pageBottom", it).putString("pageBottomId", bottomShown[it].first).apply() }
            swipeZones = listOf(mid, bottom)
            applySwipe()
            rootV.addView(Zones(this, mid, bottom, PanelLayout.TOP_H / PanelLayout.REF_W + 0.02f),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        } else {
            // beside the FM-1: the bar (three rows), what the app says under it
            val side = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), dp(6), dp(8), 0) }
            side.addView(barView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(150)))
            status.setPadding(dp(6), dp(4), dp(4), 0)
            side.addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            // on top: the FM-1, the other top panels behind the pastilles of its right edge (the sequencer goes below)
            val tops = midShownL.filter { it.first.isNotEmpty() && it.first != "seq" }.map { Triple(it.first, landName(it.first), it.second) }
            val strip = bottomShownL + midShownL.filter { it.first == "seq" }
            val ids = strip.map { it.first }
            val start = ids.indexOf(prefs.getString("pageBottomLand", null)).takeIf { it >= 0 }
                ?: ids.indexOf(prefs.getString("pageBottomId", null)).coerceAtLeast(0)
            val lb = LandBottom(this, ids.map { landName(it) }, strip.map { it.second }, start) { prefs.edit().putString("pageBottomLand", ids[it]).apply() }
            swipeZones = listOf(lb.zone)
            applySwipe()
            val share = 0.56f
            // (each drawer's height, kept: the effects' pad and the motions start taller, over part of the strip)
            val heights = HashMap<String, Float>()
            // (0.95.1: the panels drawn for an upright phone (loops, recorder, motion) start as tall as the whole: they
            // were squeezed; the effects' pad, laid out wide, leaves a little of the strip)
            for (t in tops) heights[t.first] = prefs.getFloat("landH2_" + t.first, when (t.first) { "fx" -> 0.82f; else -> 1f })
            panel.visibility = View.VISIBLE                // (upright, a page left aside is INVISIBLE: the FM-1 was not shown)
            val head = LandHead(this, panel, side)
            val lt = LandTop(this, LandZones(this, head, lb, share), share, tops, heights, { head.panelRight }) { id, f -> prefs.edit().putFloat("landH2_$id", f).apply() }
            landTop = lt
            rootV.addView(lt, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
    }

    private fun Sheet.Page.orientPage() {
        group(tr("Tenue du téléphone", "Holding the phone"))
        for (k in listOf(0, 1, 2)) choice(orientName(k), when (k) {
            0 -> tr("Suit le téléphone (et son verrou de rotation)", "Follows the phone (and its rotation lock)")
            1 -> tr("Toujours debout, comme avant", "Always upright, as before")
            else -> tr("Toujours couché : le FM-1 en haut, le clavier en long", "Always on its side: the FM-1 on top, the long keyboard")
        }, orientPref() == k) { prefs.edit().putInt("orient", k).apply(); applyOrientation() }
        note(tr("En paysage : le FM-1 reste en haut ; touche son bord droit pour les autres panneaux (ils se rabattent dessus, le bas reste jouable). En bas, les pastilles de gauche changent de panneau, dans l'ordre de tes panneaux du bas, plus le séquenceur.",
            "Landscape: the FM-1 stays on top; touch its right edge for the other panels (they fold over it, the bottom stays playable). Below, the pastilles on the left change panel, in your bottom panels' order, plus the sequencer."))
    }

    private fun swipeOne() = prefs.getBoolean("swipeOne", true)
    private fun swipeTwo() = prefs.getBoolean("swipeTwo", false)
    private fun swipeDots() = prefs.getBoolean("swipeDots", true)
    private fun applySwipe() { swipeZones.forEach { it.oneFinger = swipeOne(); it.twoFingers = swipeTwo(); it.dotsTap = swipeDots() } }
    private fun swipeSummary() = listOfNotNull(
        if (swipeOne()) tr("1 doigt", "1 finger") else null, if (swipeTwo()) tr("2 doigts", "2 fingers") else null,
        if (swipeDots()) tr("points", "dots") else null).joinToString(" · ")

    private fun Sheet.Page.swipePage() {
        fun set(key: String, on: Boolean) {
            val other = listOf("swipeOne" to swipeOne(), "swipeTwo" to swipeTwo(), "swipeDots" to swipeDots()).filter { it.first != key }.count { it.second }
            if (!on && other == 0) { notify(tr("Garde au moins une façon de changer de panneau.", "Keep at least one way to change panel."), true); sheet.refresh(); return }
            prefs.edit().putBoolean(key, on).apply(); applySwipe(); sheet.refresh()
        }
        group(tr("Comment passer d'un panneau à l'autre", "How to change panel"))
        toggle(tr("Glisser un doigt depuis le bord", "One finger from the edge"),
            tr("Comme avant : un doigt qui part du bord gauche ou droit du panneau", "As before: one finger starting at the panel's left or right edge"), swipeOne()) { set("swipeOne", it) }
        toggle(tr("Glisser deux doigts", "Two fingers"),
            tr("Partout sur le panneau, dans le même sens. Un doigt seul reste libre pour jouer ; deux doigts qui jouent ensemble sur un panneau (faders, pad) restent des doigts qui jouent : le geste demande un mouvement net de côté.",
                "Anywhere on the panel, the same way. A single finger stays free to play; two fingers playing together (faders, pad) stay playing: the gesture needs a clear move sideways."), swipeTwo()) { set("swipeTwo", it) }
        toggle(tr("Toucher les points du bas", "Touch the dots below"),
            tr("Les petits points sous chaque panneau, maintenant espacés : toucher un point ouvre ce panneau. Sans cette case, un toucher passe au suivant.",
                "The small dots under each panel, now further apart: touching one opens that panel. Without this, a touch goes to the next one."), swipeDots()) { set("swipeDots", it) }
        note(tr("Les trois marchent ensemble ; au moins une reste cochée. Le changement agit tout de suite. Réglage par défaut : un doigt + points.",
            "All three work together; at least one stays ticked. It acts at once. Default: one finger + dots."))
    }

    /** the first time the app opens on a phone it has not been set up on: offer to take back an earlier installation's files */
    private fun maybeAskRecovery() {
        if (recoveryShown || prefs.getBoolean("recoveryAsked", false)) return
        recoveryShown = true
        if (!freshInstall) { prefs.edit().putBoolean("recoveryAsked", true).apply(); return }     // (an update: nothing to take back)
        ui.postDelayed({
            if (!isFinishing && sheet == null) { prefs.edit().putBoolean("recoveryAsked", true).apply(); openRecovery() }
            else recoveryShown = false
        }, 1500)
    }

    /** a gentle reminder, every two weeks at most: a project not saved is lost with the app (Android cannot warn at the uninstall itself) */
    private fun maybeRemind() {
        val now = System.currentTimeMillis()
        if (!prefs.getBoolean("recoveryAsked", false) || now - prefs.getLong("remindAt", 0L) < 14L * 86_400_000L) return
        ui.postDelayed({
            if (!isFinishing && projUnsaved()) {
                prefs.edit().putLong("remindAt", System.currentTimeMillis()).apply()
                notify(tr("Pense à enregistrer un projet : désinstaller l'App efface tes réglages (Réglages › Mes fichiers).",
                    "Remember to save a project: uninstalling the app erases your settings (Settings › My files)."), long = true)
            }
        }, 6000)
    }

    private fun openRecovery() {
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Reprendre mes anciens fichiers", "Take back my old files")) { recoveryPage() }
    }

    private fun Sheet.Page.recoveryPage() {
        group()
        text(tr("Si tu as déjà utilisé FM1 Mix sur ce téléphone : après une réinstallation, Android cache à l'App ce que l'ancienne a enregistré. Deux étapes pour le lui rendre.",
            "If you already used FM1 Mix on this phone: after a reinstall, Android hides from the app what the old one wrote. Two steps to give it back."))
        group(tr("1 · Les enregistrements", "1 · The recordings"))
        if (FileTools.audioGranted(this@MainActivity)) info(tr("Lecture des fichiers audio", "Reading audio files"), tr("autorisée ✓", "allowed ✓"))
        else action(tr("Autoriser la lecture des enregistrements", "Allow reading the recordings"),
            tr("Android demande l'accès aux fichiers audio : tes prises de Musique/FM1 Mix reviennent dans l'App", "Android asks for the audio files: your takes in Music/FM1 Mix come back in the app")) {
            askAudio.launch(FileTools.AUDIO_PERMISSION) }
        group(tr("2 · Projets, firmwares, set-ups", "2 · Projects, firmwares, set-ups"))
        action(tr("Choisir le dossier « FM1 Mix » de Documents", "Pick the \"FM1 Mix\" folder of Documents"),
            tr("Les fichiers y sont déplacés dans l'App : aucun en double", "The files are moved into the app: none doubled")) {
            if (!recoveryBusy) pickOldFolder.launch(FileTools.oldFolderUri()) }
        if (recoveryMsg.isNotEmpty()) text(recoveryMsg, 14f)
        note(tr("Dans le sélecteur, ouvre Documents, touche FM1 Mix, puis « Utiliser ce dossier ».",
            "In the picker, open Documents, tap FM1 Mix, then \"Use this folder\"."))
        group()
        action(tr("Je n'ai rien à reprendre", "Nothing to take back")) { sheet.close() }
        note(tr("Plus tard : Réglages › Mes fichiers.", "Later: Settings › My files."))
    }

    /** moves the old files of the folder picked into the app (off the screen's thread) */
    private fun takeBackFiles(tree: android.net.Uri) {
        recoveryBusy = true
        recoveryMsg = tr("Reprise en cours…", "Taking back…")
        sheet?.refresh()
        saver.execute {
            val r = runCatching { FileTools.importTree(this, tree) { n, t -> ui.post { notify(tr("Reprise des fichiers : $n / $t", "Taking back files: $n / $t")) } } }
            ui.post {
                recoveryBusy = false
                val res = r.getOrNull()
                recoveryMsg = when {
                    res == null -> tr("Échec : ", "Failed: ") + (r.exceptionOrNull()?.message ?: "")
                    res.seen == 0 -> tr("Aucun fichier de l'App dans ce dossier. Choisis le dossier « FM1 Mix » de Documents.", "No app file in that folder. Pick the \"FM1 Mix\" folder of Documents.")
                    else -> buildString {
                        append(tr("${res.moved + res.copied} fichier(s) repris", "${res.moved + res.copied} file(s) taken back"))
                        if (res.already > 0) append(tr(" · ${res.already} déjà là", " · ${res.already} already there"))
                        if (res.copied > 0) append(tr(" · ${res.copied} copiés (original gardé)", " · ${res.copied} copied (original kept)"))
                        if (res.failed > 0) append(tr(" · ${res.failed} non repris", " · ${res.failed} not done"))
                    }
                }
                notify(recoveryMsg, long = true)
                sheet?.refresh()
            }
        }
    }

    /** the project saved no longer matches what is on the screen, or none was ever saved */
    private fun projUnsaved() = !prefs.contains("proj.fp") || projDirty()

    private fun Sheet.Page.filesPage(sh: Sheet) {
        group(tr("Sons", "Sounds"))
        if (Edition.SCENES) nav(tr("Scènes", "Scenes"), null, tr("Assembler des boucles de la banque en scènes (planning). Le panneau des 4 boucles n'est pas touché", "Put sounds of the bank together in scenes (planning). The 4 loops' panel is not touched")) {
            sh.close(); Edition.openScenes(this@MainActivity, loopBank.tempo) }
        nav(tr("Banque de sons", "Sound bank"), null, tr("Tes sons classés par famille : chercher, renommer, reclasser", "Your sounds filed by family: search, rename, refile")) {
            fmLoad(); bankQuery = ""; sh.push(tr("Banque de sons", "Sound bank")) { bankPage(sh) } }
        nav(tr("Fichiers audio", "Audio files"), null, tr("Voir et supprimer les enregistrements et les découpes", "See and delete the recordings and the slices")) {
            fmLoad(); fmSel.clear(); sh.push(tr("Fichiers audio", "Audio files")) { audioFilesPage(sh) } }
        group(tr("Avant de désinstaller l'App", "Before uninstalling the app"))
        text(tr("Désinstaller efface ce que l'App garde pour elle : réglages, mixeur, effets, motions, mémoire des firmwares émulés, profils. Restent sur le téléphone : tes enregistrements (Musique/FM1 Mix), tes projets, firmwares et set-ups (Documents/FM1 Mix).",
            "Uninstalling erases what the app keeps for itself: settings, mixer, effects, motions, the emulated firmwares' memory, profiles. Left on the phone: your recordings (Music/FM1 Mix), your projects, firmwares and set-ups (Documents/FM1 Mix)."))
        if (projUnsaved()) {
            info(tr("Projet", "Project"), if (prefs.contains("proj.fp")) tr("modifié depuis l'enregistrement", "changed since saved") else tr("jamais enregistré", "never saved"))
            action(tr("Enregistrer un projet maintenant", "Save a project now"), tr("Il garde tout ça, et les sons de tes boucles", "It keeps all that, and your loops' sounds")) { sh.close(); saveProjectNow() }
        } else info(tr("Projet", "Project"), tr("à jour ✓", "up to date ✓"))
        group(tr("Après une réinstallation", "After a reinstall"))
        nav(tr("Reprendre mes anciens fichiers", "Take back my old files"), null, tr("Enregistrements, projets, firmwares, set-ups", "Recordings, projects, firmwares, set-ups")) {
            sh.push(tr("Reprendre mes anciens fichiers", "Take back my old files")) { recoveryPage() } }
    }

    private fun openAudioFiles() {
        fmLoad(); fmSel.clear()
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Fichiers audio", "Audio files")) { audioFilesPage(sh) }
    }

    private fun Sheet.Page.audioFilesPage(sh: Sheet) {
        val total = fmList.sumOf { it.size }
        val used = HashMap<String, Int>()
        loopBank.slots.forEachIndexed { i, sl -> sl.uri?.let { used[it] = i + 1 } }
        val fmt = java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.getDefault())
        fun dur(ms: Long) = if (ms <= 0) "" else if (ms < 60_000) "%.1f s".format(ms / 1000.0) else "%d:%02d".format(ms / 60_000, ms / 1000 % 60)
        group()
        info(tr("Fichiers", "Files"), "${fmList.size} · ${mb(total)}")
        if (!FileTools.audioGranted(this@MainActivity))
            action(tr("Voir aussi les enregistrements d'avant", "Also see the earlier recordings"),
                tr("Autorise la lecture des fichiers audio (réinstallation)", "Allow reading audio files (after a reinstall)")) { askAudio.launch(FileTools.AUDIO_PERMISSION) }
        if (fmList.isEmpty()) note(tr("Rien dans Musique/${Recorder.FOLDER} pour l'instant.", "Nothing in Music/${Recorder.FOLDER} yet."))
        else {
            action(if (fmSel.size == fmList.size) tr("Tout désélectionner", "Select none") else tr("Tout sélectionner", "Select all")) {
                if (fmSel.size == fmList.size) fmSel.clear() else fmSel.addAll(fmList.map { it.uri }); sh.refresh() }
            if (fmSel.isNotEmpty()) {
                val bytes = fmList.filter { it.uri in fmSel }.sumOf { it.size }
                action(tr("Supprimer la sélection (${fmSel.size} · ${mb(bytes)})", "Delete the selection (${fmSel.size} · ${mb(bytes)})"), danger = true) {
                    sh.push(tr("Supprimer ?", "Delete?")) { confirmDeletePage(sh, used) } }
            }
        }
        val shown = fmList.take(300)
        for ((folder, list) in shown.groupBy { it.folder }.toSortedMap(compareBy { it.isNotEmpty() })) {
            group(if (folder.isEmpty()) tr("Enregistrements", "Recordings") else folder)
            for (f in list) {
                val sub = listOf(dur(f.ms), mb(f.size), fmt.format(java.util.Date(f.at))).filter { it.isNotEmpty() }.joinToString(" · ")
                val u = used[f.uri.toString()]
                toggle(f.name, sub, f.uri in fmSel, tag = u?.let { tr("boucle $it", "loop $it") }) { on ->
                    if (on) fmSel.add(f.uri) else fmSel.remove(f.uri); sh.refresh() }
            }
        }
        if (fmList.size > shown.size) note(tr("${fmList.size - shown.size} fichiers plus anciens non montrés.", "${fmList.size - shown.size} older files not shown."))
        note(tr("Un fichier joué par une boucle est repéré : la boucle l'oubliera s'il est supprimé.", "A file a loop plays is marked: the loop loses it if it is deleted."))
    }

    // ------------------------------------------------------------------ the sound bank (0.71.0)

    private var bankQuery = ""

    /** a one-line question with a text field: [then] gets the text typed */
    private fun askText(title: String, start: String, then: (String) -> Unit) {
        val f = EditText(this).apply { setText(start); setSelectAllOnFocus(true); isSingleLine = true }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(f) }
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("OK") { _, _ -> then(f.text.toString()) }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
        f.requestFocus()
    }

    private fun bankWavs() = fmList.filter { it.name.lowercase().endsWith(".wav") }

    private fun bankDur(ms: Long) = if (ms <= 0) "" else if (ms < 60_000) "%.1f s".format(ms / 1000.0) else "%d:%02d".format(ms / 60_000, ms / 1000 % 60)

    /** the families, how many sounds each holds, and a search by name across them */
    private fun Sheet.Page.bankPage(sh: Sheet) {
        val q = bankQuery.trim().lowercase()
        val wavs = bankWavs()
        group()
        info(tr("Sons", "Sounds"), "${wavs.size}")
        if (!FileTools.audioGranted(this@MainActivity))
            action(tr("Voir aussi les enregistrements d'avant", "Also see the earlier recordings"),
                tr("Autorise la lecture des fichiers audio (réinstallation)", "Allow reading audio files (after a reinstall)")) { askAudio.launch(FileTools.AUDIO_PERMISSION) }
        action(tr("Chercher", "Search"), if (q.isEmpty()) tr("Par nom, dans toutes les familles", "By name, in every family") else "« ${bankQuery.trim()} »") {
            askText(tr("Chercher un son", "Search a sound"), bankQuery) { bankQuery = it; sh.refresh() } }
        if (q.isNotEmpty()) {
            action(tr("Effacer la recherche", "Clear the search")) { bankQuery = ""; sh.refresh() }
            group(tr("Résultats", "Results"))
            val hits = wavs.filter { it.name.lowercase().contains(q) }
            if (hits.isEmpty()) note(tr("Aucun son ne porte ce nom.", "No sound has that name."))
            for (a in hits.take(100)) soundRow(sh, a)
            return
        }
        group(tr("Familles", "Families"))
        for (f in SoundBank.Family.values()) {
            val n = wavs.count { SoundBank.familyOf(it.folder) == f }
            nav(f.label, "$n") { sh.push(f.label) { bankFamilyPage(sh, f) } }
        }
        val loose = wavs.count { SoundBank.familyOf(it.folder) == null }
        nav(tr("À classer", "To sort"), "$loose", tr("Les enregistrements d'avant et les découpes", "Earlier recordings and slices")) {
            sh.push(tr("À classer", "To sort")) { bankFamilyPage(sh, null) } }
        note(tr("Chaque son vit dans un dossier de sa famille, sous Musique/${Recorder.FOLDER} : un gestionnaire de fichiers le montre aussi. Le choix de la famille se fait à chaque enregistrement.",
            "Each sound lives in a folder of its family under Music/${Recorder.FOLDER}: a file manager shows it too. The family is chosen at every recording."))
    }

    private fun Sheet.Page.bankFamilyPage(sh: Sheet, f: SoundBank.Family?) {
        val list = bankWavs().filter { SoundBank.familyOf(it.folder) == f }
        group()
        if (list.isEmpty()) note(tr("Aucun son ici pour l'instant.", "No sound here yet."))
        for (a in list.take(300)) soundRow(sh, a)
        if (list.size > 300) note(tr("${list.size - 300} sons plus anciens non montrés : la recherche les trouve.", "${list.size - 300} older sounds not shown: the search finds them."))
    }

    private fun Sheet.Page.soundRow(sh: Sheet, a: FileTools.Audio) {
        val m = SoundBank.metaOf(this@MainActivity, a.folder, a.name)
        val sub = listOfNotNull(bankDur(a.ms).ifEmpty { null }, m?.takeIf { it.bpm > 0f }?.let { "%.0f BPM".format(it.bpm) },
            m?.takeIf { it.bars > 0 }?.let { tr("${it.bars} mesure(s)", "${it.bars} bar(s)") }).joinToString(" · ").ifEmpty { null }
        val fam = SoundBank.familyOf(a.folder)
        val title = SoundBank.stem(a.name)
        nav(title, sub, null, tag = fam?.label) { sh.push(title) { soundPage(sh, a) } }
    }

    /** one sound: what it is, which family it is filed under, rename, delete */
    private fun Sheet.Page.soundPage(sh: Sheet, a: FileTools.Audio) {
        val m = SoundBank.metaOf(this@MainActivity, a.folder, a.name)
        val fam = SoundBank.familyOf(a.folder)
        val used = loopBank.slots.indexOfFirst { it.uri == a.uri.toString() }
        group()
        info(tr("Famille", "Family"), fam?.label ?: tr("à classer", "to sort"))
        if (a.ms > 0) info(tr("Durée", "Length"), bankDur(a.ms))
        info(tr("Taille", "Size"), mb(a.size))
        if (m != null && m.bpm > 0f) info(tr("Tempo", "Tempo"), "%.1f BPM".format(m.bpm).replace('.', ','))
        if (m != null && m.bars > 0) info(tr("Mesures", "Bars"), "${m.bars}")
        if (used >= 0) info(tr("Joué par", "Played by"), tr("la boucle ${used + 1}", "loop ${used + 1}"))
        group(tr("Classer dans", "File under"))
        for (f in SoundBank.Family.values()) {
            choice(f.label, null, fam == f) {
                if (fam == f) return@choice
                if (SoundBank.move(this@MainActivity, a.uri, f)) { notify(tr("Rangé dans ${f.label}.", "Filed under ${f.label}.")); fmLoad(); sh.pop(); sh.refresh() }
                else notify(tr("Ce son vient d'une ancienne installation : Android ne laisse pas l'app le déplacer.", "This sound comes from an earlier installation: Android does not let the app move it."), long = true)
            }
        }
        // 0.86: a lighter copy of a finished sound
        group(tr("Exporter une copie", "Export a copy"))
        toggle(tr("Supprimer le WAV après l'export", "Delete the WAV after the export"),
            tr("Seulement si l'export a réussi, et jamais un son joué par une boucle", "Only if the export worked, and never a sound a loop plays"), prefs.getBoolean("ex.delWav", false)) {
            prefs.edit().putBoolean("ex.delWav", it).apply(); sh.refresh() }
        for (o in AudioExport.OPTIONS) {
            val sz = if (a.ms > 0) "≈ " + mb(o.about(a.ms, a.size)) else null
            action(o.title, sz) {
                val inLoop = used >= 0
                exportFiles(listOf(Triple(a.uri, a.name, a.folder)), o, prefs.getBoolean("ex.delWav", false) && !inLoop,
                    if (inLoop && prefs.getBoolean("ex.delWav", false)) tr("Le WAV est joué par la boucle ${used + 1} : il est gardé.", "The WAV is played by loop ${used + 1}: it is kept.") else null) {
                    fmLoad(); if (sheet === sh) { sh.pop(); sh.refresh() } }
            }
        }
        note(tr("La copie va dans le dossier « ${AudioExport.EXPORT} » de Musique/${Recorder.FOLDER}, à côté des familles. FLAC : sans perte, environ moitié moins lourd. AAC : passe partout (WhatsApp, iPhone, SoundCloud). Opus : plus léger à qualité égale, moins de lecteurs le lisent.",
            "The copy goes to the \"${AudioExport.EXPORT}\" folder of Music/${Recorder.FOLDER}, beside the families. FLAC: lossless, about half the size. AAC: plays everywhere (WhatsApp, iPhone, SoundCloud). Opus: lighter at the same quality, fewer players read it."))
        group()
        action(tr("Renommer", "Rename")) {
            askText(tr("Nom du son", "Sound name"), SoundBank.stem(a.name)) { n ->
                if (n.isNotBlank() && SoundBank.rename(this@MainActivity, a.uri, n)) { fmLoad(); sh.pop(); sh.refresh() }
                else notify(tr("Renommage impossible.", "Cannot rename."), long = true)
            }
        }
        action(tr("Supprimer", "Delete"), danger = true, sub = null) {
            val res = FileTools.delete(this@MainActivity, listOf(a.uri))
            if (used >= 0) loopBank.slots[used].missing = true
            if (res.ask.isNotEmpty()) runCatching { confirmDelete.launch(androidx.activity.result.IntentSenderRequest.Builder(FileTools.deleteRequest(this@MainActivity, res.ask)).build()) }
            else notify(tr("Son supprimé.", "Sound deleted."))
            fmLoad(); sh.pop(); sh.refresh()
        }
    }

    private var exporting = false

    /**
     * 0.86: each sound of [items] (uri, file name, folder) as [o] into Music/FM1 Mix/Export, off the screen's thread. When
     * [delWav] and every export worked, the original WAVs go (Android may ask once). [extra]: a word to add to the end message.
     */
    private fun exportFiles(items: List<Triple<android.net.Uri, String, String>>, o: AudioExport.Option, delWav: Boolean, extra: String? = null, after: () -> Unit = {}) {
        if (exporting) { notify(tr("Un export est déjà en cours", "An export is already running")); return }
        exporting = true
        notify(tr("Export en ${o.title.substringBefore(" ·")}…", "Exporting as ${o.title.substringBefore(" ·")}…"), long = true)
        // (a window, not only the status line: the sheet may hide it, and an export takes a few seconds)
        val wait = AlertDialog.Builder(this).setCancelable(false)
            .setTitle(tr("Export en cours", "Exporting"))
            .setMessage(tr("${o.title} · ${items.size} fichier(s)…", "${o.title} · ${items.size} file(s)…")).show()
        Thread {
            val done = ArrayList<android.net.Uri>()
            var last: Pair<String, Long>? = null
            var err: String? = null
            for ((uri, name, _) in items) {
                val r = runCatching { AudioExport.export(this, uri, AudioExport.exportRel(), SoundBank.stem(name), o) }
                r.onSuccess { last = it; done.add(uri) }.onFailure { err = it.message ?: it.javaClass.simpleName }
            }
            ui.post {
                exporting = false
                val removed = if (delWav && err == null && done.isNotEmpty()) FileTools.delete(this, done) else null
                if (removed != null && removed.ask.isNotEmpty())
                    runCatching { confirmDelete.launch(androidx.activity.result.IntentSenderRequest.Builder(FileTools.deleteRequest(this, removed.ask)).build()) }
                val what = if (done.size == 1) "${last?.first} · ${mb(last?.second ?: 0)}" else tr("${done.size} fichiers", "${done.size} files")
                val msg = if (done.isEmpty()) tr("Export impossible : ", "Cannot export: ") + (err ?: "")
                    else tr("$what, dans ${AudioExport.EXPORT}", "$what, in ${AudioExport.EXPORT}") +
                        (if (removed != null) tr(" · WAV supprimé", " · WAV deleted") else "") +
                        (if (err != null) tr(" · une erreur : $err", " · one error: $err") else "") + (extra?.let { " · $it" } ?: "")
                notify(msg, long = true)
                runCatching { wait.dismiss() }
                AlertDialog.Builder(this)
                    .setTitle(if (done.isEmpty()) tr("Export impossible", "Export failed") else tr("Export terminé", "Export done"))
                    .setMessage(if (done.isEmpty()) (err ?: "") else msg + "\n\n" + tr("Dossier : Musique/${Recorder.FOLDER}/${AudioExport.EXPORT}", "Folder: Music/${Recorder.FOLDER}/${AudioExport.EXPORT}"))
                    .setPositiveButton("OK", null).show()
                after()
            }
        }.start()
    }

    private fun Sheet.Page.confirmDeletePage(sh: Sheet, used: Map<String, Int>) {
        val targets = fmList.filter { it.uri in fmSel }
        val inUse = targets.count { used.containsKey(it.uri.toString()) }
        group()
        text(tr("Supprimer ${targets.size} fichier(s), ${mb(targets.sumOf { it.size })} ? Cela ne se défait pas.", "Delete ${targets.size} file(s), ${mb(targets.sumOf { it.size })}? This cannot be undone."))
        if (inUse > 0) text(tr("$inUse est/sont joué(s) par une boucle : elle ne trouvera plus son son.", "$inUse played by a loop: it will no longer find its sound."))
        action(tr("Supprimer", "Delete"), danger = true) {
            val res = FileTools.delete(this@MainActivity, targets.map { it.uri })
            for (t in targets) if (used.containsKey(t.uri.toString())) loopBank.slots[used[t.uri.toString()]!! - 1].missing = true
            if (res.ask.isNotEmpty()) {
                runCatching { confirmDelete.launch(androidx.activity.result.IntentSenderRequest.Builder(FileTools.deleteRequest(this@MainActivity, res.ask)).build()) }
                    .onFailure { notify(tr("Suppression impossible : ", "Cannot delete: ") + (it.message ?: ""), long = true) }
            } else notify(tr("${res.done} fichier(s) supprimé(s).", "${res.done} file(s) deleted."))
            fmSel.clear(); fmLoad(); sh.pop(); sh.refresh()
        }
        action(tr("Annuler", "Cancel")) { sh.pop() }
    }
    private val pickFaderProfile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val txt = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
            val pr = txt?.let { Faders.parseProfile(it) }
            if (pr == null) { notify(tr("Ce fichier n'est pas un profil de faders.", "That file is not a faders profile."), true); return@registerForActivityResult }
            File(faderDir(), Faders.fileName(pr.first)).writeText(Faders.profileText(pr.first, pr.second))
            useFaders(pr.second); usedProfile(pr.first)
            notify(tr("Profil « ${pr.first} » ouvert.", "Profile \"${pr.first}\" opened."), true)
            sheet?.refresh()
        }
    }
    private val pickProfile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val txt = contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return@registerForActivityResult
            val dir = File(filesDir, "profiles").apply { mkdirs() }
            val name = (uri.lastPathSegment ?: "profil.json").substringAfterLast('/').let { if (it.endsWith(".json")) it else "$it.json" }
            File(dir, name).writeText(txt)
            profileName = name
            fwPutStr("profile", name)
            applyMidiMode()
        }
    }

    // ------------------------------------------------------------------ screen

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        AudioKeep.sleep = { stopAll() }
        AudioKeep.wake = { startAll() }
        freshInstall = prefs.all.isEmpty()      // (before anything is written: a reinstallation starts with no setting)
        catchCrashes()
        TestLog.init(filesDir, prefs.getBoolean("testLog", false))
        crumbReport = Crumb.begin(filesDir)
        Crumb.mark("onCreate")
        if (TestLog.enabled()) {
            TestLog.add("=== FM1 Mix $APP_VERSION · ${perfDevice()} · ${Perf.cores()}")
            crumbReport?.let { TestLog.block("Le dernier démarrage ne s'est pas terminé ; dernière étape : " + Crumb.lastOf(it), it) }
            val seen = prefs.getLong("logExitSeen", 0L)
            TestLog.exitReasons(this, seen).forEach { TestLog.add("Android, fin du lancement précédent : $it") }
            prefs.edit().putLong("logExitSeen", System.currentTimeMillis()).apply()
        }
        // (the last start stopped in the engine or the audio: this one leaves the engine off, see onStart)
        safeStart = crumbReport?.let { Crumb.lastOf(it).let { m -> m.startsWith("Native.start") || m.startsWith("audio") || m.startsWith("powerOn") } } == true
        Native.loadError?.let { showFatal(tr("Le moteur de l'app (libfm1mix.so) ne se charge pas sur ce téléphone.", "The app's engine (libfm1mix.so) does not load on this phone."), it); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!prefs.getBoolean("projMoved", false)) saver.execute {     // (0.29: Documents/FM1 Mix/Projets)
            runCatching { Project.migrate(this) }
            prefs.edit().putBoolean("projMoved", true).apply()
        }
        // (0.88.2: never a reason for the app not to open: whatever goes wrong here is only noted)
        runCatching { Updates.schedule(this, Updates.enabled(this)) }.onFailure { TestLog.add("Mises à jour : ${it}") }
        ui.postDelayed({ runCatching { checkUpdate(false) }.onFailure { e -> TestLog.add("Mises à jour : $e") } }, 6000)
        firmware = prefs.getString("firmware", DEFAULT_FW) ?: DEFAULT_FW
        if (firmware.startsWith("asset:")) firmware = "cat:chordism"      // (0.9 and before: Chordism built in)
        loadFirmwarePrefs()
        newChip = prefs.getBoolean("newChip", false)
        loadMixPrefs()
        outTarget = prefs.getInt("out", AudioIo.OUT_FM1)
        lowLatency = prefs.getBoolean("lowLatency", false)
        offsetMs = prefs.getInt("offsetMs", 0)
        limiter = prefs.getBoolean("limiter", true)
        recorder.voiceGain = 0f                  // 0.87: the voice in the mix is gone (the microphone is its own file)
        setMicExternal(prefs.getBoolean("recMicExt", false))
        recorder.fm1InputId = { runCatching { audio.usbInput()?.id }.getOrNull() }
        recorder.sources = if (prefs.contains("recSrc")) prefs.getInt("recSrc", Recorder.SRC_MIX)
            else if (prefs.getInt("recMode", 0) == 1) Recorder.SRC_EMU or Recorder.SRC_EXT else Recorder.SRC_MIX   // (before 0.40: the mix, or two tracks)
        recorder.bits = prefs.getInt("recBits", 16)
        recorder.rate = prefs.getInt("recRate", 44100)
        recorder.channels = prefs.getInt("recCh", 2)

        loadProjectPrefs()
        loadSetup()
        Crumb.mark("prefs loaded")
        applyOrientation()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF3A3C41.toInt()) }
        rootV = root
        barView = topBar()
        status = TextView(this).apply {
            textSize = 11f; setTextColor(DIM); maxLines = 2; setPadding(dp(18), dp(4), dp(18), 0)
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        panel = PanelView(this, PanelView.PART_TOP)
        panel.potValue = fwInt("pot", 1023)
        panel.onPot = { fwPut("pot", it); Motion.input("pot", it.toFloat()) }
        // MASTER held 1.5 s without moving: the knobs' speed on a knob beside the finger (the sheet stays in the settings)
        panel.potHoldLabels = KNOB_SPEEDS.map { it.second }
        panel.potHoldTitle = tr("vitesse des potards", "knob speed")
        panel.potHoldAt = { KNOB_SPEEDS.indexOfFirst { it.first == knobQ() }.coerceAtLeast(0) }
        panel.onPotHoldPick = { k -> fwPut("knobQ", KNOB_SPEEDS[k].first); applyKnobSpeed() }
        panel.onEnc = { id, clicks -> Motion.input("enc$id", clicks.toFloat()) }
        keysPanel = PanelView(this, PanelView.PART_KEYS)
        padsView = PadsView(this)
        panel.onOct = { moveOctave(it) }
        keysPanel.noteNames = noteNames()
        showOctave()
        recView = RecorderView(this).apply {
            onRec = { toggleRecord() }
            onSlice = { openSlicer(recorder.lastKept.firstOrNull()) }
            onSlicer = { openSlicer(null) }
            onFiles = { openAudioFiles() }
            bars = prefs.getInt("recBars", 0).also { recorder.bars = it }
            onBars = { b -> recorder.bars = b; prefs.edit().putInt("recBars", b).apply(); bars = b }
            onPastille = { id -> recPastille(id) }
        }
        mixView = MixerView(this).apply {
            onVol = { s, v -> setVolume(s, v); Motion.input("vol$s", v.toFloat()) }
            onEq = { s, b, db -> eqDb[3 * s + b] = db; putEq(3 * s + b, db); applyMix(); Motion.input("eq${3 * s + b}", db.toFloat()) }
            onMute = { s, off -> setMuted(s, off) }
        }
        loadEffects()
        Native.recTrigger(prefs.getInt("recTrig", 0))
        Native.fxAllow(ifOn("fx")); Native.loopsAllow(ifOn("loops"))
        loopsView = LoopsView(this, loopBank).apply {
            onPick = { i -> chooseLoopFile(i) }
            onSettings = { i -> loopSettings(i) }
            onTrigger = { i -> loopTriggerSheet(i) }
            onPassage = { i -> loopBank.slots[i].uri?.let { openPassage(i, android.net.Uri.parse(it)) } }
            onOrigin = { i ->
                val sh = Sheet(this@MainActivity).onClose { sheet = null; loopsView.invalidate() }
                sheet = sh
                sh.show(tr("Tempo d'origine · boucle ${i + 1}", "Its own tempo · loop ${i + 1}")) { loopOriginPage(i, sh) }
            }
            onCaler = { toggleCaler() }
            onBadge = { i -> fitSheet(i) }
            caler = prefs.getBoolean("loopCaler", false)
        }
        loopBank.caler = prefs.getBoolean("loopCaler", false)
        loopsView.onTransport = { Native.appTransport(!Native.appRunning()) }
        loopBank.onChange = { loopsView.invalidate() }
        loopBank.restore()
        seqView = SeqView(this, bankPads).apply {
            onPick = { i -> choosePadSound(i) }
            onPadMenu = { i -> padMenu(i) }
            onMenu = { seqMenu() }
            onFx = { i -> padFx(i) }
            onDelete = { i ->
                AlertDialog.Builder(this@MainActivity).setTitle(tr("Vider le pad ${i + 1} ?", "Empty pad ${i + 1}?"))
                    .setMessage(tr("Son, réglages, effet et pas. Le fichier reste dans la banque.", "Sound, settings, effect and steps. The file stays in the bank."))
                    .setPositiveButton(tr("Vider", "Empty")) { _, _ -> bankPads.clear(i); band = -1; seqView.invalidate() }
                    .setNegativeButton(tr("Annuler", "Cancel"), null).show()
            }
            onSlice = { i -> bankPads.pads[i].uri?.let { openSlicer(android.net.Uri.parse(it)) } }
            onFxDelete = { i ->
                AlertDialog.Builder(this@MainActivity).setTitle(tr("Supprimer l'effet du pad ${i + 1} ?", "Delete pad ${i + 1}'s effect?"))
                    .setMessage(tr("Son effet et son geste.", "Its effect and its gesture."))
                    .setPositiveButton(tr("Supprimer", "Delete")) { _, _ -> val pd = bankPads.pads[i]; pd.fx = null; pd.gesture = null; pd.fxOn = true; bankPads.applyFx(i); bankPads.save(); seqView.invalidate() }
                    .setNegativeButton(tr("Annuler", "Cancel"), null).show()
            }
        }
        bankPads.onChange = { seqView.invalidate() }
        Native.padGain(prefs.getInt("padsGain", 100) / 100f)
        Native.padEnable(bankPads.on && ifOn("seq"))
        if (ifOn("seq")) bankPads.restore()
        motionView = MotionView(this).apply { onPatternMenu = { t, k -> patternMenu(t, k) } }
        startMotion()
        // (the middle pages: the emulator, the pad, the effects' sequencer, the loops, the recorder: 0.29.3's order;
        //  the page kept from before is mapped over: it was FM-1, recorder, effects, motion, loops)
        val oldMid = intArrayOf(0, 4, 1, 2, 3)
        val startMid = if (prefs.contains("pageMid2")) prefs.getInt("pageMid2", 0) else oldMid[prefs.getInt("pageMid", 0).coerceIn(0, 4)]
        // (a page whose function is turned off in Mon interface is not there; the page kept is told by its place among all five)
        val fxPage = FxPadView(this)
        val midAll = listOf(Triple("", panel as View, "FM-1"), Triple("fx", fxPage as View, tr("Effets", "Effects")), Triple("motion", motionView as View, "Motion"),
            Triple("loops", loopsView as View, tr("Boucles", "Loops")), Triple("rec", recView as View, tr("Enregistreur", "Recorder")),
            Triple("seq", seqView as View, tr("Séquenceur", "Sequencer")))
        panelViews = midAll.associate { (if (it.first.isEmpty()) "fm1" else it.first) to it.second }
        // (in the order the user gave in Ma session › Panneaux; the page kept is still told by its place among all five)
        val midShown = midAll.filter { it.first.isEmpty() || ifOn(it.first) }.sortedBy { panelOrder().indexOf(if (it.first.isEmpty()) "fm1" else it.first) }
        midAllL = midAll; midShownL = midShown
        if (!prefs.contains("pageMid2")) prefs.edit().putInt("pageMid2", startMid).apply()
        seedFaderProfiles()
        Faders.decode(prefs.getString("faders", null))
        applyLinkedFaders()
        fadersView = FadersView(this).apply {
            onMove = { i, v -> sendFader(i, v); saveFaders() }
            onAssign = { i -> faderSettings(i) }
            profile = prefs.getString("faderProfileNow", "") ?: ""
            onProfiles = { quickFaderProfiles() }
        }
        loadChords()
        FxState.maxActive = prefs.getInt("fxMax", 7).coerceIn(1, FxState.TRACKS)
        val fadersOn = prefs.getBoolean("fadersOn", false)
        val strip = prefs.getInt("strip", 0)                       // 0 piano, 1 pads, 2 both (two pages)
        val bottomAll = listOf(Triple("keys", keysPanel as View, tr("Clavier", "Keyboard")), Triple("pads", padsView as View, "Pads"),
            Triple("mix", mixView as View, tr("Mixeur et EQ", "Mixer and EQ")), Triple("faders", fadersView as View, "Faders"),
            Triple("chords", chordsView as View, tr("Accords", "Chords")))
        bottomViews = bottomAll.associate { it.first to it.second }
        // (in the order given in Ma session › Panneaux; "strip" and the faders' switch say which are there)
        val bottomShown = bottomAll.filter { bottomOn(it.first) }.sortedBy { bottomOrder().indexOf(it.first) }
        bottomShownL = bottomShown
        arrange(resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
        syncMixer()
        refreshRecChips()
        // Android 15 draws apps under the status and navigation bars: keep the bar and the panel clear of them
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        setContentView(root)
        ui.postDelayed({ watchProject() }, 1500)
        Crumb.mark("views built")
        val rep = listOfNotNull(lastCrash(), crumbReport?.let { tr("Étapes du dernier démarrage (la dernière : là où ça s'est arrêté) :\n", "Steps of the last start (the last one: where it stopped):\n") + it })
            .joinToString("\n\n")
        if (rep.isNotEmpty()) showCrash(rep)
    }

    private var crumbReport: String? = null
    /** the last start was stopped by the engine or the audio: the machine is not switched on by itself this time */
    private var safeStart = false

    private val crashFile get() = File(filesDir, "crash.txt")

    /** an uncaught error is written to crash.txt before Android closes the app; the next opening shows it */
    private fun catchCrashes() {
        val before = Thread.getDefaultUncaughtExceptionHandler()
        if (before is CrashKeeper) return
        Thread.setDefaultUncaughtExceptionHandler(CrashKeeper(crashFile, before))
    }

    private class CrashKeeper(val file: File, val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            runCatching {
                val sw = java.io.StringWriter()
                e.printStackTrace(java.io.PrintWriter(sw))
                file.writeText("FM1 Mix ${APP_VERSION}, Android ${android.os.Build.VERSION.RELEASE} " +
                    tr("(${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}), fil ${t.name}\n$sw", "(${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}), thread ${t.name}\n$sw"))
                TestLog.block("PLANTAGE Java (fil ${t.name})", sw.toString().lines().take(25).joinToString("\n"))
            }
            next?.uncaughtException(t, e)
        }
    }

    private fun lastCrash(): String? = runCatching {
        crashFile.takeIf { it.exists() }?.let { f -> f.readText().also { f.delete() } }
    }.getOrNull()

    private fun copyText(label: String, text: String) {
        val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
        notify(tr("Copié", "Copied"))
    }

    /** the last opening crashed: what happened, to copy and send */
    private fun showCrash(report: String) {
        AlertDialog.Builder(this)
            .setTitle(tr("L'app s'est fermée la dernière fois", "The app closed last time"))
            .setMessage(tr("Voici l'erreur. « Copier » la met dans le presse-papiers, pour l'envoyer.\n\n", "Here is the error. \"Copy\" puts it on the clipboard, to send it.\n\n") + report.take(3000))
            .setPositiveButton(tr("Copier", "Copy")) { _, _ -> copyText(tr("FM1 Mix erreur", "FM1 Mix error"), report) }
            .setNegativeButton(tr("Fermer", "Close"), null)
            .show()
    }

    /** the app can't run at all: say why on screen instead of closing */
    private fun showFatal(what: String, detail: String) {
        val text = "$what\n\nFM1 Mix ${APP_VERSION}, Android ${android.os.Build.VERSION.RELEASE} " +
            "(${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, ${android.os.Build.SUPPORTED_ABIS.joinToString()})\n\n$detail"
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF1E1F22.toInt()); setPadding(dp(20), dp(48), dp(20), dp(20))
        }
        box.addView(TextView(this).apply { this.text = text; textSize = 14f; setTextColor(Color.WHITE); setTextIsSelectable(true) })
        box.addView(TextView(this).apply {
            this.text = tr("Copier l'erreur", "Copy the error"); textSize = 16f; gravity = Gravity.CENTER; setTextColor(Color.WHITE)
            background = pill(0xFF4A4B50.toInt(), 0, dp(20)); setPadding(0, dp(12), 0, dp(12))
            setOnClickListener { copyText(tr("FM1 Mix erreur", "FM1 Mix error"), text) }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(24) })
        setContentView(android.widget.ScrollView(this).apply { addView(box) })
    }

    /**
     * The top bar, left to right: the firmware (a fork: the catalogue), the slicer, REC, power, who plays the emulated
     * FM-1 (the phone or the FM-1's panel), where the sound goes (the phone or the FM-1), the MIDI lamp, the load, the
     * settings. Sized to fit the screen's width: everything shrinks together on a narrow phone.
     */
    private fun topBar(grid: Boolean = false): View = BarPager(this, listOf(machineBar(grid), projectBar(grid)), prefs.getInt("pageTop", 0)) {
        prefs.edit().putInt("pageTop", it).apply()
        if (it == 1) watchProject()
    }

    /** The bar's second page: the project's name (a tap: rename it; the amber dot: changed since saved), and save,
     *  open, export. */
    private fun projectBar(grid: Boolean = false): View {
        val bar = LinearLayout(this).apply {
            orientation = if (grid) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pill(0xFF1E1F22.toInt(), 0, dp(18))
            setPadding(dp(8), 0, dp(8), 0)
        }
        namePill = NamePill(this).apply { name = projShown(); setOnClickListener { renameProject() } }
        // 0.95.2 [grid]: on its side, the name over the three buttons (the bar is a block beside the FM-1)
        bar.addView(namePill, if (grid) LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)) else LinearLayout.LayoutParams(0, dp(38), 1f))
        val btns = if (grid) LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }.also {
            bar.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) }) } else bar
        fun btn(kind: Int, label: String, accent: Boolean, f: () -> Unit) =
            btns.addView(LabelButton(this, kind, label, accent).apply { setOnClickListener { f() } },
                LinearLayout.LayoutParams(dp(54), dp(46)).apply { leftMargin = if (grid && btns.childCount == 0) 0 else dp(6) })
        btn(BarIcons.SAVE, tr("Enreg.", "Save"), false) { saveProjectNow() }
        btn(BarIcons.OPEN, tr("Ouvrir", "Open"), false) { openProjects() }
        btn(BarIcons.EXPORT, tr("Exporter", "Export"), true) { exportProject() }
        return bar
    }

    private fun machineBar(grid: Boolean = false): View {
        val bar = LinearLayout(this).apply {
            orientation = if (grid) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = pill(0xFF1E1F22.toInt(), 0, dp(18))
        }
        // what it all takes (dp): 4 round buttons, 2 switches, MIDI, load, settings, 8 gaps, the bar's padding
        val need = 4 * 40 + 2 * 52 + 36 + 46 + 26 + 8 * 3 + 12
        val have = minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) / resources.displayMetrics.density - 20f   // (0.94: the same bar on its side)
        val k = if (grid) 1f else minOf(1f, have / need)
        fun sz(v: Int) = (v * k * resources.displayMetrics.density).toInt()
        bar.setPadding(sz(8), 0, sz(4), 0)
        fun lp(w: Int, h: Int, first: Boolean = false) = LinearLayout.LayoutParams(sz(w), sz(h)).apply { if (!first) leftMargin = sz(3) }
        // 0.95.2 [grid]: on its side, three rows (firmware, rec, tempo, power · the two switches, MIDI · load, settings)
        var added = 0
        val rows = if (grid) List(3) { LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER } }.onEach {
            bar.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = sz(3) }) } else emptyList()
        fun add(v: View, l: LinearLayout.LayoutParams) {
            if (!grid) { bar.addView(v, l); return }
            val row = rows[when { added < 4 -> 0; added < 7 -> 1; else -> 2 }]
            if (row.childCount == 0) l.leftMargin = 0
            row.addView(v, l); added++
        }

        fwBtn = BarButton(this, BarIcons.FORK, "Firmware").apply { setOnClickListener { openCatalog() } }
        add(fwBtn, lp(40, 40, true))
        recBtn = TextView(this).apply {
            textSize = 17f * k; gravity = Gravity.CENTER; maxLines = 1
            contentDescription = tr("Enregistrer", "Record")
            setOnClickListener { toggleRecord() }
        }
        recSize = 17f * k
        add(recBtn, lp(40, 40))
        if (!ifOn("rec")) recBtn.visibility = View.GONE
        // 0.55: the tempo's pastille in STOP's place (STOP is in its window): who leads, who follows, start, stop all
        metroBtn = BarButton(this, BarIcons.METRONOME, tr("Tempo : qui mène, qui suit", "Tempo: who leads, who follows")).apply {
            setOnClickListener { openTempoWindow(this) }
        }
        add(metroBtn!!, lp(40, 40))
        powerBtn = PowerButton(this).apply { setOnClickListener { togglePower() } }
        add(powerBtn, lp(40, 40))
        ctlSwitch = ModeSwitch(this, BarIcons.CONTROL, tr("Qui joue l'émulé : le téléphone ou le FM-1", "Who plays the emulated one: the phone or the FM-1")).apply {
            setOnClickListener { togglePanel() }
        }
        add(ctlSwitch, lp(52, 40))
        outSwitch = ModeSwitch(this, BarIcons.SPEAKER, tr("Sortie du son : le téléphone ou le FM-1", "Sound output: the phone or the FM-1")).apply {
            setOnClickListener {
                setOut(if (outTarget == AudioIo.OUT_FM1) AudioIo.OUT_PHONE else AudioIo.OUT_FM1)
                notify(tr("Son : ", "Sound: ") + outName().lowercase())
            }
        }
        add(outSwitch, lp(52, 40))
        outSwitch.onHoldStart = { openFan() }
        outSwitch.onHoldMove = { x, y -> fan?.track(x, y) }
        outSwitch.onHoldEnd = { x, y -> closeFan(x, y) }
        midiLamp = MidiLamp(this).apply {
            setOnClickListener { openSettings(midiOnly = true) }
            setOnLongClickListener { togglePanel(); true }
        }
        add(midiLamp, lp(36, 34))
        cpu = TextView(this).apply {
            textSize = 13f * k; setTextColor(0xFFFF8F8F.toInt()); gravity = Gravity.CENTER; maxLines = 1
            background = pill(0, 0xFF4A4B50.toInt(), sz(14))
            text = "–"
            // 0.87: a tap: the speed and measures page (Atelier)
            contentDescription = tr("Charge du processeur : touche pour régler la vitesse", "CPU load: tap to set the speed")
            setOnClickListener { openSettings(); sheet?.push(tr("Atelier", "Workshop")) { workshopPage() } }
        }
        add(cpu, lp(46, 34))
        add(TextView(this).apply {
            text = "⋮"; textSize = 22f * k; setTextColor(Color.WHITE); gravity = Gravity.CENTER
            contentDescription = tr("Réglages", "Settings")
            setOnClickListener { v -> settingsShortcuts(v) }
        }, lp(26, 48))
        showSwitches()
        showRec()
        return bar
    }

    /** the top bar's two switches as things are */
    private fun showSwitches() {
        if (!::ctlSwitch.isInitialized) return
        ctlSwitch.fm1 = panelRemote.state == true
        ctlSwitch.usable = panelRemote.state != null
        outSwitch.fm1 = outTarget == AudioIo.OUT_FM1
        midiLamp.panel = panelRemote.state == true
    }

    // ------------------------------------------------------------------ power

    override fun onStart() {
        super.onStart()
        AudioKeep.forScenes = false
        // back from the scenes' screen: nothing was switched off
        if (AudioKeep.kept) { AudioKeep.kept = false; return }
        AudioKeep.slept = false
        startAll()
    }

    /** what the screen switches on as it comes in front: MIDI, the panel, the clock, the machine */
    private fun startAll() {
        midi.onPanelOct = { d -> ui.post { moveOctave(d) } }
        maybeAskRecovery()
        maybeRemind()
        midi.onDevice = { names -> recognizeKeyboard(names) }
        if (prefs.getBoolean("fadersOn", false)) midi.faders = { i, v -> ui.post { Faders.list[i].value = v; fadersView.invalidate(); saveFaders() }; sendFader(i, v) }
        midi.ignored = prefs.getStringSet("midiIgnore", emptySet())!!.toSet()
        midi.bleSaved = prefs.getStringSet("bleMidi", emptySet())!!.toSet()
        panelRemote.ble = prefs.getBoolean("panelBle", false)
        midi.onChange = { ui.post { if (sheet != null && bleShown) sheet?.refresh() } }
        midi.filter = { b, n -> filterMidi(b, n) }
        midi.onNewKind = { k -> if (TestLog.enabled()) TestLog.add("MIDI nouveau : $k (mode ${MIDI_MODES[midiMode].first}, panneau ${when (panelRemote.state) { true -> "prêté"; false -> "rendu"; null -> "—" }})") }
        midi.connect(ui)
        midi.paused = fwHeld
        if (!fwHeld) panelRemote.start()
        clockOut.start()
        applyMaster()
        // the machine is switched on with the app (and back on when the app comes back), unless the user turned it off
        Crumb.mark("onStart")
        if (prefs.getBoolean("power", true) && !safeStart) powerOn()
        else {
            if (safeStart) status.text = tr("Le dernier démarrage du firmware s'est arrêté net : l'émulé n'est pas relancé. Touche ⏻ pour réessayer.", "The last firmware start stopped dead: the emulated FM-1 is not started. Tap ⏻ to try again.")
            Crumb.mark("idle"); showPower()
        }
    }

    override fun onStop() {
        // covered by the scenes' screen: the scenes play through the machine, it stays on
        if (AudioKeep.forScenes) { AudioKeep.kept = true; super.onStop(); return }
        stopAll()
        super.onStop()
    }

    override fun onDestroy() {
        AudioKeep.sleep = null; AudioKeep.wake = null
        super.onDestroy()
    }

    /** what the screen switches off as it leaves: the radio, the machine, the panel, the clock, MIDI */
    private fun stopAll() {
        radio.stop()
        powerOff()
        panelRemote.stop()
        clockOut.stop()
        stopFmFinder()
        midi.close()
    }

    private fun togglePower() {
        val on = !(running || booting)
        safeStart = false
        prefs.edit().putBoolean("power", on).apply()
        if (on) powerOn() else powerOff()
    }

    private fun cat(): FirmwareCatalog.Catalog = catalog ?: store.catalog().also { catalog = it }
    private fun entryOf(fw: String): FirmwareCatalog.Entry? =
        if (fw.startsWith("cat:")) cat().entries.firstOrNull { it.id == fw.removePrefix("cat:") } else null

    private fun firmwareBytes(fw: String): ByteArray? = runCatching {
        if (fw.startsWith("cat:")) store.installed(fw.removePrefix("cat:"))!!.file.readBytes()
        else File(File(filesDir, "firmware"), fw.removePrefix("file:")).readBytes()
    }.getOrNull()

    /** the firmware's name for the status line, or what to do without one */
    private fun firmwareName(): String =
        if (firmware.isEmpty()) tr("pas de firmware (⑂)", "no firmware (⑂)") else firmwareLabel(firmware).lowercase().replaceFirstChar { it.uppercase() }

    private fun firmwareLabel(fw: String): String =
        if (fw.isEmpty()) "CHOISIR UN FIRMWARE"
        else if (fw.startsWith("cat:")) (entryOf(fw)?.name ?: fw.removePrefix("cat:")).uppercase()
        else fw.substringAfter(':').removeSuffix(".fwsc").replace('-', ' ').uppercase()

    /** the clock the firmware runs at: the one chosen, or its measured minimum with a margin (less work for the phone) */
    private fun clockFor(fw: String): Int {
        if (mhz != MHZ_AUTO) return mhz
        val m = entryOf(fw)?.minMhz ?: return learnedMhz(fw) ?: 240
        val base = minOf(240, maxOf(80, (m * 5 / 4 + 9) / 10 * 10))
        return learnedMhz(fw)?.let { minOf(base, it) } ?: base
    }

    // ------------------------------------------------------------------ adaptive clock (AutoMhz.kt)

    private val breaker = AutoMhz.Breaker()
    private val descents = AutoMhz.Descents()
    private var mhzAsked = false

    /** 0 off, 1 asks (the default), 2 decides alone; only with the clock on Auto: a MHz chosen by hand is kept */
    private fun autoAdapt() = prefs.getInt("autoAdapt", 1)
    private fun mhzKey(fw: String) = "autoMhz|$fw|${android.os.Build.MODEL}"
    /** the clock found for this firmware on this phone, or null */
    private fun learnedMhz(fw: String): Int? = prefs.getInt(mhzKey(fw), 0).takeIf { it > 0 }

    /** now and then: the breaker watches the emulation; when it trips, a strategy is asked (or the clock lowered) */
    private fun watchMhz() {
        if (!running || booting || mhz != MHZ_AUTO || autoAdapt() == 0 || recorder.recording || mhzAsked) return
        val now = android.os.SystemClock.uptimeMillis()
        if (!breaker.feed(now, Native.load(), Feasibility.underruns(Native.status()))) return
        val cur = clockFor(firmware)
        val next = AutoMhz.next(cur, AutoMhz.floor(entryOf(firmware)?.minMhz))
        val may = next != null && descents.allowed(now)
        if (autoAdapt() == 2 && may) { lowerClock(next!!, true); return }
        askStrategy(cur, next, may)
    }

    private fun askStrategy(cur: Int, next: Int?, may: Boolean) {
        mhzAsked = true
        val why = tr("Le processeur ne suit plus à $cur MHz : le son craque ou la charge reste au maximum.", "The processor can no longer keep up at $cur MHz: the sound crackles or the load stays at its maximum.")
        val note = when {
            next == null -> tr("\n\nL'horloge est déjà au minimum que ce firmware supporte (${AutoMhz.floor(entryOf(firmware)?.minMhz)} MHz).", "\n\nThe clock is already at the lowest this firmware holds (${AutoMhz.floor(entryOf(firmware)?.minMhz)} MHz).")
            !may -> tr("\n\nL'horloge a déjà été baissée ${AutoMhz.MAX_DOWN} fois de suite : on s'arrête là.", "\n\nThe clock was already lowered ${AutoMhz.MAX_DOWN} times in a row: it stops there.")
            else -> tr("\n\nBaisser l'horloge redémarre le firmware (son état est sauvegardé).", "\n\nLowering the clock restarts the firmware (its state is saved).")
        }
        val b = android.app.AlertDialog.Builder(this)
            .setTitle(tr("Le téléphone ne suit pas", "The phone cannot keep up"))
            .setMessage(why + note)
            .setNegativeButton(tr("Alléger l'app", "Lighten the app")) { _, _ -> lightenApp() }
            .setNeutralButton(tr("Ignorer", "Ignore")) { _, _ -> breaker.hold(android.os.SystemClock.uptimeMillis() + AutoMhz.IGNORE_MS) }
        if (may && next != null) b.setPositiveButton(tr("Baisser à $next MHz", "Lower to $next MHz")) { _, _ -> lowerClock(next, false) }
        b.setOnDismissListener { mhzAsked = false; breaker.hold(android.os.SystemClock.uptimeMillis() + 20_000L) }
        b.show()
    }

    /** the phone's strategy: the clock one step down, remembered for this firmware on this phone; the firmware starts again (it saves its state) */
    private fun lowerClock(next: Int, alone: Boolean) {
        prefs.edit().putInt(mhzKey(firmware), next).apply()
        descents.done(android.os.SystemClock.uptimeMillis())
        notify(tr("Horloge baissée à $next MHz${if (alone) " (automatique)" else ""} : le firmware redémarre", "Clock lowered to $next MHz${if (alone) " (automatic)" else ""}: the firmware restarts"), long = true)
        restart()
    }

    /** the app's strategy: the effect added last is cut; with none, the settings open where functions are removed */
    private fun lightenApp() {
        val t = FxState.lastAdded()
        if (FxState.active() > 0 && t >= 0) {
            val name = FxState.catalog?.let { c -> c.all.getOrNull(FxState.selected[t])?.let { c.shown(it.label) } } ?: ""
            FxState.pick(t, -1)
            notify(tr("$name coupé sur ${FxState.name(t)} pour alléger", "$name turned off on ${FxState.name(t)} to lighten"), long = true)
        } else {
            notify(tr("Retire des fonctions ou choisis une composition plus légère (Ma session)", "Remove functions or pick a lighter composition (My session)"), long = true)
            openSettings()
        }
    }

    /** Download [e] off the screen's thread, then [then] on it with an error or null. */
    private fun fetch(e: FirmwareCatalog.Entry, then: (String?) -> Unit) {
        if (downloading != null) return then(tr("un téléchargement est déjà en cours", "a download is already running"))
        downloading = e.id
        downloadPct = 0
        onDownload()
        Thread {
            val r = runCatching {
                store.download(e, { k, total ->
                    val size = e.size
                    val pct = if (total > 0) (k * 100 / total).toInt() else if (size != null && size > 0) (k * 100 / size).toInt() else -1
                    // 0.87.2: the screen follows at most every 0.8 s (each time it rebuilt the whole list: a hundred times,
                    // while the running firmware already uses the phone, that was the freeze)
                    val now = android.os.SystemClock.uptimeMillis()
                    if (pct != downloadPct) { downloadPct = pct; if (now - lastDownloadUi > 800) { lastDownloadUi = now; ui.post { onDownload() } } }
                })
            }
            // (the package as published, into the bank's Initial too: Documents/FM1 Mix/Firmwares/Initial)
            r.getOrNull()?.let { inst -> runCatching { fwm.bank.keepInitial("${e.id}-${e.version}.fwsc", inst.file.readBytes()) } }
            ui.post {
                downloading = null
                downloadPct = -1
                onDownload()
                then(r.exceptionOrNull()?.let { it.message ?: tr("échec du téléchargement", "download failed") })
            }
        }.start()
    }

    /** a download moved on: the status line, and the catalogue if it is open */
    private fun onDownload() {
        val d = downloading
        if (d != null) status.text = tr("Téléchargement de ${entryOf("cat:$d")?.name ?: d}… ", "Downloading ${entryOf("cat:$d")?.name ?: d}… ") + if (downloadPct >= 0) "$downloadPct %" else ""
        if (catalogList != null) renderCatalogList()
    }

    private fun powerOn() {
        if (running || booting) return
        Crumb.mark("powerOn " + firmware)
        if (firmware.isEmpty()) {                     // none chosen yet: the catalogue, to pick the first one
            Crumb.mark("idle"); showPower()
            status.text = tr("Choisis un firmware (le bouton ⑂, à gauche) : il démarrera, puis reviendra à chaque ouverture.", "Pick a firmware (the ⑂ button, on the left): it will start, then come back each time you open the app.")
            ui.post { if (sheet == null) openCatalog() }
            return
        }
        val bytes = firmwareBytes(firmware)
        if (bytes == null) {
            val e = entryOf(firmware)
            if (e != null && e.pkg != null) {           // a catalogue firmware not on the phone yet: fetch it, then start
                Crumb.mark("idle"); showPower()
                fetch(e) { err -> if (err == null) powerOn() else status.text = tr("Téléchargement impossible : $err (réseau ?). Choisis un firmware : touche son nom en haut.", "Download failed: $err (network?). Pick a firmware: tap ⑂ at the top.") }
            } else {
                Crumb.mark("idle")
                status.text = tr("Firmware introuvable : choisis-en un dans le catalogue", "Firmware not found: pick one in the catalogue")
                openCatalog()
            }
            return
        }
        val state = stateFile()
        flashFile = state
        // (before 0.15: the whole flash image, kept by the package's hash: the same package only)
        val key = MessageDigest.getInstance("SHA-256").digest(bytes).take(8).joinToString("") { "%02x".format(it) }
        val flash = if (state.exists()) state else File(filesDir, "flash-$key.bin")
        booting = true
        showPower()
        status.text = tr("Démarrage de ${firmwareLabel(firmware)}…", "Starting ${firmwareLabel(firmware)}…")
        val chosenMhz = clockFor(firmware)
        val chip = newChip
        if ((clockMaster() == 2 && emuTempo() == 1) || emuMidiToFm1()) Native.setEmuUsb(true)     // (its own clock, or its notes, come over its USB)
        Thread {
            Crumb.mark("Native.start")
            val err = Native.start(bytes, flash.takeIf { it.exists() }?.readBytes(), chosenMhz, chip)
            Native.setEmuUsb(false)                  // (its cable in for this start only)
            ui.post {
                booting = false
                val give = pendingRestore
                pendingRestore = null
                Crumb.mark("Native.start returned")
                if (err.isNotEmpty()) {
                    Crumb.mark("idle")
                    status.text = tr("Échec du démarrage : $err", "Start failed: $err")
                    showPower()
                    return@post
                }
                running = true
                breaker.reset(android.os.SystemClock.uptimeMillis())
                Native.setLatency(lowLatency, offsetMs)
                Native.setLimiter(limiter)
                Native.fxReturnMode(fxReturn())
                applyMix()
                FxState.sendAll()
                Native.pot(panel.potValue)
                Native.loopFollow(prefs.getBoolean("loopFollow", true))
                applyMaster()
                applyMidiMode()
                val micOk = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                applyGains()
                audio.target = outTarget; audio.ownDriver = prefs.getBoolean("usbOwn", true)
                Crumb.mark("audio.start")
                audioMsg = audio.start(micOk)
                Crumb.mark("audio started")
                if (!micOk) askMic.launch(Manifest.permission.RECORD_AUDIO)
                showPower()
                ui.removeCallbacks(tick)
                ui.post(tick)
                sessionCheck()
                refreshCatalog(false)
                give?.let { restoreIntoEmu(it) }
                Crumb.mark("ready")
                TestLog.block("Machine prête", perfContext().joinToString("\n"))
            }
        }.start()
    }

    /**
     * A backup from the bank given back to the emulated FM-1 just started with its USB cable in: by the same protocol
     * as to a real FM-1 (Fm1Backup.kt over the emulated USB-MIDI); the app answers yes to its "RESTORE FROM USB?" (SEL),
     * then LOOM-8's sounds. What it then saves is kept as the emulated firmware's memory.
     */
    private fun restoreIntoEmu(s: FirmwareBank.Save) {
        status.text = tr("Remise de la sauvegarde du ${s.when_} dans l'émulé…", "Giving the ${s.when_} backup to the emulated FM-1…")
        Thread {
            val r = runCatching {
                val (img, sections) = Fm1Backup.split(fwm.bank.read(s.data!!.uri))
                val t = System.currentTimeMillis()
                while (Native.emuUsbProduct().isEmpty()) {
                    if (System.currentTimeMillis() - t > 20000) throw IllegalStateException(tr("l'émulé ne s'est pas présenté en USB", "the emulated FM-1 did not show up over USB"))
                    Thread.sleep(100)
                }
                Thread.sleep(1500)                   // (the firmware's own start)
                val link = EmuUsbLink()
                val id = Fm1Ota.handshake(link) ?: throw IllegalStateException(tr("l'émulé ne répond pas", "the emulated FM-1 does not answer"))
                val rc = Fm1Backup.restore(link, img, onAsk = {
                    Thread { Thread.sleep(400); Native.key(3, true); Thread.sleep(150); Native.key(3, false) }.start()   // SEL: yes
                })
                if (rc != 0) throw IllegalStateException(Fm1Backup.error(rc) + " (${id.text})")
                sections.firstOrNull { it.first == "LSMP" }?.second?.let { bank ->
                    Thread.sleep(1500)
                    ui.post { status.text = tr("Remise de ses sons dans l'émulé…", "Giving its sounds to the emulated FM-1…") }
                    LoomBank(link).write(bank)
                }
            }
            ui.post {
                r.onSuccess { notify(tr("Sauvegarde du ${s.when_} chargée dans l'émulé", "The ${s.when_} backup loaded in the emulated FM-1"), long = true); status.text = firmwareName() }
                r.onFailure { status.text = tr("Sauvegarde non chargée : ", "Backup not loaded: ") + (it.message ?: it.toString()) }
            }
        }.start()
    }

    /** read the lists again (at most once a day unless [force]); [done] with what happened */
    private fun refreshCatalog(force: Boolean, done: ((String) -> Unit)? = null) {
        Thread {
            val msg = runCatching { store.refresh(force) }.getOrElse { it.message ?: tr("erreur", "error") }
            val c = runCatching { store.catalog() }.getOrNull()
            ui.post {
                if (c != null) catalog = c
                showPower()
                done?.invoke(msg)
            }
        }.start()
    }

    private fun powerOff() {
        ui.removeCallbacks(tick)
        if (recorder.recording && recorder.phase() == 1) {   // armed, nothing recorded yet
            recorder.stop(); recorder.discard(); showRec()
        } else if (recorder.recording) {             // (the sound stops with the machine: keep what was recorded)
            recorder.stop()
            val where = keepTake(recorder.defaultName, lastFamily())
            notify(tr("Enregistré : $where", "Saved: $where"), long = true)
            recView.hasTake = true
            showRec()
        }
        if (running) {
            panel.releaseAll()
            keysPanel.releaseAll()
            padsView.releaseAll()
            chordsView.releaseAll()
            for (t in 0 until FxState.TRACKS) Native.fxTouch(t, 0.5f, 0.5f, false)
            running = false
            TestLog.add("Machine éteinte")
            audio.stop()
            Native.stop()?.let { f -> flashFile?.let { writeState(it, f) } }
        }
        panel.clearScreen()
        keysPanel.clearScreen()
        cpu.text = "–"
        status.text = if (prefs.getBoolean("power", true)) firmwareName() else tr("${firmwareName()} · éteint", "${firmwareName()} · off")
        showPower()
    }

    private fun showPower() {
        val on = running || booting
        fwBtn.calling = firmware.isEmpty()
        panel.powered = running
        keysPanel.powered = running
        padsView.powered = running
        chordsView.powered = running
        powerBtn.on = on
    }

    private fun selectFirmware(fw: String) {
        if (fw != firmware) { confirmLoad(fw) { doSelectFirmware(fw) }; return }
        doSelectFirmware(fw)
    }

    private fun doSelectFirmware(fw: String) {
        sheet?.close()
        powerOff()
        firmware = fw
        prefs.edit().putString("firmware", fw).putBoolean("power", true).putLong("fwUsed:$fw", System.currentTimeMillis()).apply()
        loadFirmwarePrefs()
        applyLinkedFaders()
        applyGains()
        syncMixer()
        powerOn()
        offerFaders()
    }

    // ------------------------------------------------------------------ each firmware as it was left

    /*
     * Each firmware comes back as it was left, after a restart of the app or another firmware in between:
     *  - what the firmware saved itself (its patches, presets, settings, projects: on the emulated flash, as on a
     *    real FM-1): its own file in state/, written a second after the firmware writes its flash (Native.savedIfChanged:
     *    a crash or a killed app loses a second of it at most) and when it stops. A newer version of the same
     *    firmware boots with it, as a real FM-1 keeps its data through an update;
     *  - the app's settings that depend on the firmware: its clock, what MIDI does to it and the profile, its volume,
     *    balance and EQ in the mixer, the screen's MASTER: prefs "name@firmware" (the global ones before 0.15 as the
     *    starting point).
     * What the firmware has not saved (an edit not yet saved: Chordism's "*") lives in the emulated RAM, which is not
     * kept: as on a real FM-1 switched off.
     */
    private fun fwKey(name: String, fw: String = firmware) = "$name@$fw"
    private fun fwInt(name: String, def: Int) = prefs.getInt(fwKey(name), prefs.getInt(name, def))
    private fun fwPut(name: String, v: Int) = prefs.edit().putInt(fwKey(name), v).apply()
    private fun fwPutStr(name: String, v: String) = prefs.edit().putString(fwKey(name), v).apply()

    private fun loadFirmwarePrefs() {
        midiMode = fwInt("midiMode", 0)
        profileName = prefs.getString(fwKey("profile"), prefs.getString("profile", PANEL_PROFILE)) ?: PANEL_PROFILE
        mhz = fwInt("mhz", 240)
        gEmuPct = fwInt("gEmu", 100)
        muted[0] = fwInt("muteEmu", 0) == 1
        octave = fwInt("oct", 0)
        applyKnobSpeed()
        Native.setHint(prefs.getBoolean("adpf", false))
        // 0.83: the three safe speed-ups are always on (same sound); "core 1 on its own thread" stays a test (Atelier)
        Native.setCore1Busy(true)
        Native.setCore1Thread(prefs.getBoolean("core1Par", true))   // 0.90.2: on by default, a switch again (Atelier): it may lengthen the queue, so the latency
        Native.setKeepFlags(true)
        Native.setInlinePair(true)
        if (::keysPanel.isInitialized) showOctave()
        balEmuPct = fwInt("balEmu", 0)
        for (i in 0 until 3) eqDb[i] = fwInt("eq$i", 0)
        if (::panel.isInitialized) panel.potValue = fwInt("pot", 1023)
        beforePanel = null
    }

    /** the mixer's settings that are the app's (not the firmware's): the real FM-1, the master, the loops */
    private fun loadMixPrefs() {
        gExtPct = prefs.getInt("gExt", 100)
        balExtPct = prefs.getInt("balExt", 0)
        balLoopPct = prefs.getInt("balLoop", 0)
        masterPct = prefs.getInt("master", 100)
        muted[1] = prefs.getBoolean("muteExt", false)
        muted[2] = prefs.getBoolean("muteMaster", false)
        muted[3] = prefs.getBoolean("muteLoop", false)
        muted[4] = prefs.getBoolean("muteRadio", false); radio.mute = muted[4]
        loopPct = prefs.getInt("gLoop", 100)
        for (i in 3 until 15) eqDb[i] = if (i in 12..14) 0 else prefs.getInt("eq$i", 0)
    }

    /** the firmware's own saved state (state.rs), one file per firmware */
    private fun stateFile(fw: String = firmware) =
        File(File(filesDir, "state").apply { mkdirs() }, fw.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".fm1s")

    private val saver = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** written whole or not at all (a temporary file, then renamed) */
    private fun writeState(f: File, data: ByteArray) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        runCatching { tmp.writeBytes(data); if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) } }
    }

    /** the tick's: what the firmware saved since, to its file (off the screen's thread) */
    private fun saveStateIfChanged() {
        val f = stateFile()
        saver.execute { Native.savedIfChanged()?.let { writeState(f, it) } }
    }

    /** Forget what this firmware saved (it starts as new), after a question. */
    private fun forgetState(fw: String) {
        val f = stateFile(fw)
        android.app.AlertDialog.Builder(this)
            .setTitle(tr("Effacer la mémoire de ${firmwareLabel(fw)} ?", "Erase ${firmwareLabel(fw)}'s memory?"))
            .setMessage(tr("Ses sons, réglages et projets enregistrés sur le FM-1 émulé sont effacés : il repart comme neuf. Les réglages de l'appli (mixeur, MIDI, horloge) restent.", "Its sounds, settings and projects saved on the emulated FM-1 are erased: it starts again as new. The app's settings (mixer, MIDI, clock) stay."))
            .setPositiveButton(tr("Effacer", "Erase")) { _, _ ->
                val was = running && firmware == fw
                if (was) { ui.removeCallbacks(tick); running = false; audio.stop(); Native.stop() }   // (not saved again)
                f.delete()
                saver.execute { f.delete() }   // (after a save still on its way)
                prefs.edit().remove(fwKey("oct", fw)).apply()
                if (fw == firmware) { octave = 0; showOctave() }
                sheet?.close()
                notify(tr("Mémoire effacée", "Memory erased"))
                if (was) { showPower(); powerOn() }
            }
            .setNegativeButton(tr("Annuler", "Cancel"), null)
            .show()
    }

    // ------------------------------------------------------------------ refresh

    /** a text set only when it changes (setting it lays the page out again) */
    private fun TextView.put(s: String) { if (text.toString() != s) text = s }

    private var n = 0
    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            if (panel.isShown) Native.lcd(px)
            Native.leds(leds)
            panel.update(px, leds)
            keysPanel.update(px, leds); padsView.leds(leds)
            // the peaks of this frame: the mixer's meters, the recorder's wave, the status line's
            Native.meters(m4)
            // (played on the FM-1, its sound does not go through the phone's output: the master shows what is heard
            // and recorded, the FM-1 with the emulated one, as the recording holds it)
            mixView.levels(m4[0], m4[1], if (outTarget == AudioIo.OUT_FM1) maxOf(m4[2], m4[3]) else m4[2], m4[4], m4[5])
            loopsView.update()
            if (n % 15 == 0) {
                Native.fxInfo(loopTempo); loopBank.followTempo(loopTempo[0])
                // the pastille amber while a tempo runs (an outside clock, or the app's started); what each one was seen to do
                metroBtn?.calling = loopTempo[2] > 0.5f || Native.appRunning()
                if (loopTempo[2] > 1.5f && clockMaster() == 2 && emuTempo() == 1 && fwInt("sendsClock", 0) == 0) fwPut("sendsClock", 1)
                if (midi.clockCount > 0 && System.currentTimeMillis() - midi.lastClockMs < 500 && !prefs.getBoolean("extSendsClock", false))
                    prefs.edit().putBoolean("extSendsClock", true).apply()
            }
            if (recorder.recording) recView.addPeak(m4[3])
            // the microphone's meter while it is read (its peak falls back slowly)
            recView.micTag = if (recorder.micExternal) "EXT" else "MIC"
            recView.micLevel = if (recorder.mic.running) maxOf(Native.micPeak(), if (recView.micLevel > 0f) recView.micLevel * 0.85f else 0f) else -1f
            statPeak[0] = maxOf(statPeak[0], m4[0]); statPeak[1] = maxOf(statPeak[1], m4[1])
            panelRemote.lights(leds)
            followMaster()
            Native.panelIn(pin)                       // what the FM-1's panel presses and turns, shown on the screen's
            panel.far(pin); keysPanel.far(pin); padsView.far(pin)
            Native.midiInfo(mi)
            if (recorder.recording && n % 15 == 0) {
                // its length reached (a number of bars): it stops on the bar, and its name is asked as for any stop
                if (recorder.phase() == 3) toggleRecord() else showRec()
            }
            val now = System.currentTimeMillis()
            val clockOn = midi.clockCount > 0 && now - midi.lastClockMs < 500
            val active = mi[0] != lastMidiCount || clockOn
            lastMidiCount = mi[0]
            midiLamp.active = active
            if (n % 30 == 0) saveStateIfChanged()
            if (n % 10 == 0) { watchLoad(); watchMhz() }
            if (n % 90 == 0) { watchSources(); syncSecond(); applyTargets() }
            if (n++ % 15 == 0) {
                val load = Native.load()
                if (load == -2) {
                    cpu.text = "ERR"
                    if (android.os.SystemClock.uptimeMillis() >= noticeUntil) status.text = Native.status()
                } else {
                    cpu.put(if (load >= 0) "$load%" else "–")
                    cpu.setTextColor(if (load > 85) 0xFFFF6B6B.toInt() else 0xFFFFB3A8.toInt())
                    mt[0] = minOf(1f, statPeak[0]); mt[1] = minOf(1f, statPeak[1]); statPeak.fill(0f)
                    val clk = if (clockOn) tr("horloge MIDI reçue", "MIDI clock received") else tr("pas d'horloge", "no clock")
                    val got = audio.capturedSamples
                    val rateNow = ((got - lastCaptured) * 1000L / 2L / maxOf(1L, now - lastCaptureMs)).toInt()
                    lastCaptured = got
                    lastCaptureMs = now
                    val cs = audio.captureStatus()
                    val cap = cs + if (cs.startsWith("capture ") && !cs.startsWith(tr("capture impossible", "capture failed")))
                        tr(" · %d Hz reçus", " · %d Hz received").format(rateNow) else ""
                    Native.audioInfo(ai)
                    mixView.limiterDb = if (limiter) ai[2] else 0f
                    val fm1q = if (cs.startsWith("capture ") && !cs.startsWith(tr("capture impossible", "capture failed"))) " · FM-1 %.0f ms, %+.0f ppm".format(ai[0], ai[1]) else ""
                    val lim = if (limiter && ai[2] < -0.5f) tr(" · limiteur %.0f dB", " · limiter %.0f dB").format(ai[2]) else ""
                    if (android.os.SystemClock.uptimeMillis() >= noticeUntil) status.setTextColor(DIM)
                    if (android.os.SystemClock.uptimeMillis() >= noticeUntil) status.put(tr("${firmwareName()} · son → ${audio.outputName()} · $cap$fm1q · $clk · émulé %.2f / FM-1 %.2f$lim $modeMsg", "${firmwareName()} · sound → ${audio.outputName()} · $cap$fm1q · $clk · emulated %.2f / FM-1 %.2f$lim $modeMsg").format(mt[0], mt[1]))
                }
            }
            ui.postDelayed(this, 33)
        }
    }

    /** the plugged FM-1's MASTER (PANEL MIDI, through the panel profile) is the screen's pot too: shown, kept for
     *  the next start (a restart gave the emulated FM-1 the screen's old level, and LOOM-8 sends MASTER only when it
     *  moves: turned all the way up already, it could not be raised), and recorded by a motion like the screen's */
    private var potSavedAt = 0L
    private var potUnsaved = false
    private fun followMaster() {
        val v = Native.potIn()
        val now = System.currentTimeMillis()
        if (v >= 0) {
            panel.potValue = v
            panel.invalidate()
            Motion.input("pot", v.toFloat())
            potUnsaved = true
        }
        if (potUnsaved && now - potSavedAt >= 500) { fwPut("pot", panel.potValue); potSavedAt = now; potUnsaved = false }
    }

    // ------------------------------------------------------------------ the motions (Motion.kt)

    /** the player, its host (the mixer, the panel), and the motions kept from last time */
    private fun startMotion() {
        Motion.start(object : Motion.Host {
            override fun beat() = Native.fxBeat()
            override fun apply(id: String, v: Float) { ui.post { liveControl(id, v) } }
            override fun encoder(e: Int, clicks: Int) { if (running) Native.enc(e, clicks) }
            override fun changed() { motionRev++; ui.post { motionView.invalidate(); FxState.views.forEach { it.invalidate() }; queueMotionSave() } }
        })
        runCatching { Motion.fromJson(org.json.JSONObject(motionFile.readText())) }
    }

    private fun queueMotionSave() {
        if (motionSaveQueued) return
        motionSaveQueued = true
        ui.postDelayed({
            motionSaveQueued = false
            val json = Motion.toJson().toString()
            saver.execute { runCatching { val tmp = File(filesDir, "motion.json.tmp"); tmp.writeText(json); tmp.renameTo(motionFile) } }
        }, 1000)
    }

    /** a pattern's move on the mixer or the panel: applied as the hand would, not kept in the settings */
    private fun liveControl(id: String, v: Float) {
        val iv = Math.round(v)
        when {
            id == "vol0" -> { gEmuPct = iv.coerceIn(0, 150); applyGains(); syncMixer() }
            id == "vol1" -> { gExtPct = iv.coerceIn(0, 150); applyGains(); syncMixer() }
            id == "vol2" -> { masterPct = iv.coerceIn(0, 150); applyMix() }
            id == "vol3" -> { loopPct = iv.coerceIn(0, 150); applyGains(); syncMixer() }
            id.startsWith("eq") -> id.removePrefix("eq").toIntOrNull()?.takeIf { it in 0 until 15 }?.let { eqDb[it] = iv.coerceIn(-12, 12); applyMix() }
            id == "pot" -> if (running) { panel.potValue = iv.coerceIn(0, 1023); Native.pot(panel.potValue); panel.invalidate() }
        }
    }

    /**
     * As many effects play as Ma session allows; when the phone cannot keep up anyway (the audio thread over 85 % of its time, or
     * the emulation over 98 %, for two seconds), the effect added last is cut, and said so.
     */
    private fun watchLoad() {
        if (FxState.active() == 0) { overSince = 0; return }     // 0.83: the safety net is always on
        val audioLoad = Native.fxAudioLoad()
        val emuLoad = Native.load()
        val now = System.currentTimeMillis()
        if (audioLoad > 85f || emuLoad >= 98) {
            if (overSince == 0L) overSince = now
            if (now - overSince > 2000) {
                val t = FxState.lastAdded()
                if (t >= 0) {
                    val name = FxState.catalog?.let { c -> c.all.getOrNull(FxState.selected[t])?.let { c.shown(it.label) } } ?: ""
                    FxState.pick(t, -1)
                    notify(tr("Processeur saturé : $name coupé sur ${FxState.name(t)}", "CPU overloaded: $name turned off on ${FxState.name(t)}"), long = true)
                }
                overSince = 0
            }
        } else overSince = 0
    }

    /** A pattern's menu: play or stop, write over it, add over it, its length, copy it, erase it. */
    private fun patternMenu(t: Int, k: Int) {
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        val name = "ABCD"[k]
        sh.show("${FxState.name(t)} · " + tr("pattern $name", "pattern $name")) {
            val pat = Motion.tracks[t].pats[k]
            val st = Motion.state(t, k)
            if (!pat.isEmpty()) {
                group()
                if (st == Motion.PLAYING) action(tr("■ Arrêter", "■ Stop"), tr("à la prochaine mesure", "on the next bar")) { Motion.stop(t); sh.close() }
                else action(tr("▶ Jouer", "▶ Play"), tr("à la prochaine mesure", "on the next bar")) { Motion.tapPattern(t, k); sh.close() }
            }
            group(tr("Enregistrer", "Record"))
            action(tr("● Écraser (réenregistrer)", "● Write over it (record again)"), tr("à partir de la prochaine mesure", "from the next bar")) {
                Motion.recordInto(t, k, overdub = false); sh.close()
            }
            if (!pat.isEmpty()) action(tr("◐ Ajouter par-dessus", "◐ Add over it"),
                tr("seul ce que tu bouges pendant le passage est remplacé", "only what you move during the pass is replaced")) {
                Motion.recordInto(t, k, overdub = true); sh.close()
            }
            group(tr("Longueur", "Length"))
            for (b in Motion.BARS) choice(tr("$b mesure${if (b > 1) "s" else ""} (${b * 16} pas)", "$b bar${if (b > 1) "s" else ""} (${b * 16} steps)"),
                null, pat.bars == b) { Motion.setLength(t, k, b); sh.refresh() }
            if (!pat.isEmpty()) {
                group(tr("Copier vers…", "Copy to…"))
                for (tt in 0 until Motion.TRACKS) nav(FxState.name(tt), null, null) {
                    sh.push(tr("Copier vers ${FxState.name(tt)}", "Copy to ${FxState.name(tt)}")) {
                        group()
                        for (kk in 0 until Motion.PATTERNS) action(tr("Pattern ${"ABCD"[kk]}", "Pattern ${"ABCD"[kk]}"),
                            if (Motion.tracks[tt].pats[kk].isEmpty()) tr("vide", "empty") else tr("remplacé", "replaced")) {
                            Motion.copy(t, k, tt, kk); sh.close()
                        }
                    }
                }
            }
            group()
            toggle(tr("Le doigt reprend la main", "The finger takes over"),
                tr("Pendant la lecture, un doigt sur le pad ou un fader bougé l'emporte ; lâché, le pattern reprend", "While it plays, a finger on the pad or a fader moved wins; let go, the pattern goes on"),
                Motion.takeOver) { Motion.takeOver = it; queueMotionSave() }
            if (!pat.isEmpty()) action(tr("Effacer le pattern $name", "Erase pattern $name"), danger = true) { Motion.erase(t, k); sh.close() }
        }
    }

    // ------------------------------------------------------------------ the master (native/src/clock.rs)

    /** who keeps time: 0 auto (the plugged FM-1 when its clock comes, else the app's tempo), 1 the plugged FM-1, 2 the emulated one */
    private fun clockMaster() = prefs.getInt("clockMaster", 0)
    /** the emulated one's tempo: 0 the app's (played into it), 1 its firmware's own (sent over its USB) */
    private fun emuTempo() = prefs.getInt("emuTempo", 0)
    private fun sendExtClock() = prefs.getBoolean("sendExtClock", false)
    /** 0.67 (beta): the emulated firmware's notes and controllers (over its USB cable, in at the start) go to the plugged FM-1 */
    private fun emuMidiToFm1() = prefs.getBoolean("emuMidiToFm1", false)

    private fun masterName() = when (clockMaster()) {
        1 -> tr("Le FM-1 branché", "The plugged FM-1")
        2 -> if (emuTempo() == 0) tr("L'app", "The app") else tr("L'émulé (son firmware)", "The emulated one (its firmware)")
        else -> tr("Auto", "Auto")
    }

    private fun applyMaster() {
        Native.setMaster(clockMaster(), emuTempo(), sendExtClock())
        Native.holdTempo(true)                  // 0.83: the last tempo heard always goes on
        if (clockMaster() == 2 && emuTempo() == 0) Native.fxSetBpm(prefs.getInt("appBpm", 120).toFloat())
        Native.setFwdMidi(emuMidiToFm1())
        clockOut.enabled = (clockMaster() == 2 && sendExtClock()) || emuMidiToFm1()
        if (multiFm1()) applyClock()
        if (::loopsView.isInitialized) { loopsView.appClock = clockMaster() == 2 && emuTempo() == 0; loopsView.invalidate() }
    }

    /** the emulated USB cable on or off (the firmware's own clock): from the next start, so the machine starts again */
    private fun setMasterAndRestart(master: Int, tempo: Int) {
        val usbBefore = clockMaster() == 2 && emuTempo() == 1
        prefs.edit().putInt("clockMaster", master).putInt("emuTempo", tempo).apply()
        applyMaster()
        val usbNow = master == 2 && tempo == 1
        if (usbBefore != usbNow && (running || booting)) {
            notify(tr("Redémarrage de l'émulé (son USB)…", "Restarting the emulated FM-1 (its USB)…"))
            powerOff(); powerOn()
        }
    }

    /** one line of the Tempo window and page: who, its part, what is seen, fine (green) or not (amber) */
    private class TempoLine(val who: String, val part: String, val seen: String, val ok: Boolean)

    private fun extClockNow() = midi.clockCount > 0 && System.currentTimeMillis() - midi.lastClockMs < 1000

    /** who leads the tempo now, in a few words */
    private fun leaderText(): String = when {
        clockMaster() == 0 -> if (extClockNow()) tr("le FM-1 mène", "the FM-1 leads") else tr("l'App mène (TAP)", "the app leads (TAP)")
        clockMaster() == 1 -> tr("le FM-1 mène", "the FM-1 leads")
        emuTempo() == 0 -> tr("l'App mène", "the app leads")
        else -> tr("l'émulé mène", "the emulated one leads")
    }

    /** the emulated FM-1, the plugged one, the loops and effects: their part, and what the app does for them */
    private fun tempoLines(): List<TempoLine> {
        val m = clockMaster(); val et = emuTempo(); val ext = extClockNow()
        val emu = when {
            m == 2 && et == 1 -> TempoLine(tr("Émulé", "Emulated"), tr("mène", "leads"),
                if (loopTempo[2] > 1.5f) tr("envoie son horloge", "sends its clock") else tr("rien reçu : son firmware doit envoyer l'horloge (CLOCK = SEND)", "nothing heard: its firmware must send its clock (CLOCK = SEND)"), loopTempo[2] > 1.5f)
            m == 2 -> TempoLine(tr("Émulé", "Emulated"), tr("suit", "follows"), tr("l'App lui envoie son tempo (son firmware en horloge externe)", "the app sends it its tempo (its firmware on an outside clock)"), true)
            ext -> TempoLine(tr("Émulé", "Emulated"), tr("suit", "follows"), tr("l'App lui relaie l'horloge du FM-1", "the app passes the FM-1's clock on to it"), true)
            else -> TempoLine(tr("Émulé", "Emulated"), tr("suit", "follows"), tr("attend l'horloge du FM-1", "waits for the FM-1's clock"), m == 0)
        }
        val fm1 = when {
            m == 2 && sendExtClock() -> TempoLine("FM-1", tr("suit", "follows"), tr("l'App lui envoie l'horloge", "the app sends it the clock"), true)
            m == 2 -> TempoLine("FM-1", tr("indépendant", "on its own"), tr("ne reçoit pas d'horloge (Plus de réglages)", "gets no clock (More settings)"), true)
            ext -> TempoLine("FM-1", tr("mène", "leads"), tr("envoie son horloge", "sends its clock"), true)
            else -> TempoLine("FM-1", if (m == 1) tr("mène", "leads") else "—",
                tr("rien reçu : son firmware doit envoyer l'horloge", "nothing heard: its firmware must send its clock"), m == 0)
        }
        val other = loopBank.slots.count { it.uri != null && it.sync != 0 }
        val loops = TempoLine(tr("Boucles et effets", "Loops and effects"), tr("suivent", "follow"),
            if (other == 0) tr("suivent celui qui mène", "follow whoever leads") else tr("$other boucle(s) suivent une autre horloge", "$other loop(s) follow another clock"), true)
        return listOf(emu, fm1, loops)
    }

    /** the four masters of the window: Auto, the FM-1, the emulated one (its firmware), the app */
    private fun pickMaster(k: Int) = when (k) {
        0 -> setMasterAndRestart(0, emuTempo()); 1 -> setMasterAndRestart(1, emuTempo())
        2 -> setMasterAndRestart(2, 1); else -> setMasterAndRestart(2, 0)
    }
    private fun masterIndex() = when { clockMaster() == 0 -> 0; clockMaster() == 1 -> 1; emuTempo() == 1 -> 2; else -> 3 }

    /**
     * The tempo's light window (0.55), under the pastille: the tempo and who leads; Auto / FM-1 / Émulé / App; who
     * follows; Départ (the app's tempo), Tout arrêter; Plus de réglages (the Tempo page). A touch outside, or Back, shuts it.
     */
    private fun openTempoWindow(anchor: View) {
        tempoPop?.dismiss()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(12))
            background = pill(0xFF2A2B2F.toInt(), AMBER, dp(14))
        }
        fun text(t: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
            text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD }
        val pop = android.widget.PopupWindow(box, resources.displayMetrics.widthPixels - dp(20), ViewGroup.LayoutParams.WRAP_CONTENT, true)
        fun fill() {
            box.removeAllViews()
            box.addView(text(tr("TEMPO", "TEMPO"), 10f, 0xFF9A9892.toInt(), true).apply { letterSpacing = 0.1f })
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
            Native.fxInfo(loopTempo)
            head.addView(text("%.0f".format(loopTempo[0]), 30f, 0xFFF3E9DA.toInt(), true))
            head.addView(text(" BPM · " + leaderText(), 12f, 0xFF9A9892.toInt()).apply { setPadding(dp(6), 0, 0, dp(6)) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            if (loopTempo[2] < 0.5f) head.addView(text("TAP", 13f, 0xFF1E1F22.toInt(), true).apply {
                gravity = Gravity.CENTER; background = pill(AMBER, 0, dp(14)); setPadding(dp(14), dp(6), dp(14), dp(6))
                setOnClickListener { Native.fxTap(); if (clockMaster() == 2 && emuTempo() == 0) { Native.fxInfo(loopTempo); prefs.edit().putInt("appBpm", loopTempo[0].toInt()).apply() }; fill() }
            })
            box.addView(head)
            // 0.89: the tempo set here (when nothing outside gives it): − 1, a slider, + 1
            if (loopTempo[2] < 0.5f) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(4), 0, dp(2)) }
                val bpmNow = loopTempo[0].toInt().coerceIn(Bpm.MIN, Bpm.MAX)
                val bar = android.widget.SeekBar(this).apply { max = Bpm.MAX - Bpm.MIN; progress = bpmNow - Bpm.MIN }
                fun setTo(v: Int) {
                    val b = v.coerceIn(Bpm.MIN, Bpm.MAX)
                    Bpm.note(loopTempo[0]); Bpm.set(this, b.toFloat())
                    (head.getChildAt(0) as? TextView)?.text = "$b"
                    if (bar.progress != b - Bpm.MIN) bar.progress = b - Bpm.MIN
                }
                fun step(t: String, dv: Int) = text(t, 18f, 0xFFF3E9DA.toInt(), true).apply {
                    gravity = Gravity.CENTER; background = pill(0xFF3A3B40.toInt(), 0, dp(9)); setPadding(dp(14), dp(4), dp(14), dp(4))
                    setOnClickListener { Native.fxInfo(loopTempo); setTo(loopTempo[0].toInt() + dv) }
                }
                bar.setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: android.widget.SeekBar, p: Int, user: Boolean) { if (user) setTo(p + Bpm.MIN) }
                    override fun onStartTrackingTouch(sb: android.widget.SeekBar) {}
                    override fun onStopTrackingTouch(sb: android.widget.SeekBar) {}
                })
                row.addView(step("−", -1))
                row.addView(bar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(step("+", 1))
                box.addView(row)
            }
            // the four masters
            val seg = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(6)) }
            for ((k, name) in listOf(tr("Auto", "Auto"), "FM-1", tr("Émulé", "Emulated"), "App").withIndex()) {
                val on = masterIndex() == k
                seg.addView(text(name, 13f, if (on) 0xFF1E1F22.toInt() else 0xFFF3E9DA.toInt(), on).apply {
                    gravity = Gravity.CENTER; setPadding(0, dp(9), 0, dp(9))
                    background = pill(if (on) AMBER else 0xFF3A3B40.toInt(), 0, dp(9))
                    setOnClickListener { pickMaster(k); fill() }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (k > 0) leftMargin = dp(4) })
            }
            box.addView(seg)
            // who follows
            for (l in tempoLines()) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(3), 0, dp(3)) }
                row.addView(View(this).apply { background = pill(if (l.ok) 0xFF5FCF80.toInt() else AMBER, 0, dp(4)) }, LinearLayout.LayoutParams(dp(8), dp(8)).apply { rightMargin = dp(8) })
                row.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(text("${l.who} · ${l.part}", 13.5f, 0xFFF3E9DA.toInt()))
                    addView(text(l.seen, 11f, 0xFF9A9892.toInt()))
                })
                box.addView(row)
            }
            // start (the app's tempo), stop everything
            val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
            val appTempo = clockMaster() == 2 && emuTempo() == 0
            val playing = Native.appRunning()
            btns.addView(text(if (playing) tr("■ Arrêter le tempo", "■ Stop the tempo") else tr("▶ Départ", "▶ Start"), 13f, if (appTempo) 0xFFF3E9DA.toInt() else 0xFF6E6F74.toInt()).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10)); background = pill(0xFF3A3B40.toInt(), 0, dp(9))
                setOnClickListener {
                    if (appTempo) { Native.appTransport(!Native.appRunning()); ui.postDelayed({ fill() }, 120) }
                    else notify(tr("Départ : quand l'App mène (choix « App »). Sinon, c'est celui qui mène qui part.", "Start: when the app leads (“App”). Otherwise whoever leads starts."))
                }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            btns.addView(text(tr("■ Tout arrêter", "■ Stop everything"), 13f, 0xFFF1A19B.toInt()).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10)); background = pill(0xFF3A3B40.toInt(), 0, dp(9))
                setOnClickListener { stopEverything(); pop.dismiss() }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = dp(6) })
            box.addView(btns)
            box.addView(text(tr("Plus de réglages ›", "More settings ›"), 13f, 0xFFF7C489.toInt()).apply {
                gravity = Gravity.END; setPadding(0, dp(10), 0, 0)
                setOnClickListener { pop.dismiss(); openTempoPage() }
            })
        }
        fill()
        pop.isOutsideTouchable = true
        pop.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))
        pop.elevation = dp(8).toFloat()
        pop.setOnDismissListener { tempoPop = null }
        tempoPop = pop
        val at = IntArray(2).also { anchor.getLocationOnScreen(it) }
        pop.showAsDropDown(anchor, dp(10) - at[0], dp(6))           // (the window spans the screen, 10 dp from its edges)
    }

    /** the Tempo page on its own (from the window's "Plus de réglages") */
    private fun openTempoPage() {
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Tempo", "Tempo")) { masterPage() }
    }

    private fun Sheet.Page.masterPage() {
        val sh = sheet
        val usbNow = clockMaster() == 2 && emuTempo() == 1     // (the emulated one's USB is on only then: changing it restarts the emulated FM-1)
        // 0.55: who follows, and what the app does for each
        group(tr("En ce moment", "Now"))
        info(tr("Qui mène", "Who leads"), leaderText())
        for (l in tempoLines()) info(l.who + " · " + l.part, l.seen)
        val fwKnown = fwInt("sendsClock", 0) == 1
        if (fwKnown || prefs.getBoolean("extSendsClock", false))
            note(listOfNotNull(if (fwKnown) tr("Ce firmware émulé a déjà envoyé une horloge.", "This emulated firmware has sent a clock before.") else null,
                if (prefs.getBoolean("extSendsClock", false)) tr("Le FM-1 branché a déjà envoyé une horloge.", "The plugged FM-1 has sent a clock before.") else null).joinToString(" "))
        group(tr("Le master de l'app", "The app's master"))
        choice(tr("Auto", "Auto"), tr("Le FM-1 branché quand il envoie son horloge, sinon le tempo de l'app (TAP)", "The plugged FM-1 when it sends its clock, else the app's tempo (TAP)"), clockMaster() == 0, tag = if (usbNow) TAG_MAYBE else null) {
            setMasterAndRestart(0, emuTempo()); sh?.refresh() }
        choice(tr("L'app", "The app"),
            tr("L'app donne le tempo (TAP, curseur) et l'envoie à l'émulé en horloge MIDI ; Start/Stop par ▶ / ■ sur la page des boucles. Le firmware doit suivre une horloge externe (clock in).",
                "The app keeps the tempo (TAP, slider) and sends it to the emulated one as MIDI clock; Start/Stop with ▶ / ■ on the loops page. The firmware must follow an external clock (clock in)."), clockMaster() == 2 && emuTempo() == 0, tag = if (usbNow) TAG_MAYBE else null) {
            setMasterAndRestart(2, 0); sh?.refresh() }
        choice(tr("L'émulé (son firmware)", "The emulated one (its firmware)"),
            tr("L'app suit l'horloge que le firmware émulé envoie selon son propre réglage (par exemple LOOM-8 avec CLOCK = SEND). L'émulé redémarre avec son USB, qui demande plus de processeur.",
                "The app follows the clock the emulated firmware sends by its own setting (for example LOOM-8 with CLOCK = SEND). The emulated one restarts with its USB, which takes more CPU."), clockMaster() == 2 && emuTempo() == 1, tag = if (!usbNow) TAG_MAYBE else null) {
            setMasterAndRestart(2, 1); sh?.refresh() }
        choice(tr("Le FM-1 branché", "The plugged FM-1"), tr("Son horloge et son Start/Stop ; l'émulé les reçoit et le suit", "Its clock and Start/Stop; the emulated one gets them and follows"), clockMaster() == 1, tag = if (usbNow) TAG_MAYBE else null) {
            setMasterAndRestart(1, emuTempo()); sh?.refresh() }
        if (clockMaster() == 2 && emuTempo() == 0) slider(tr("Tempo", "Tempo"), prefs.getInt("appBpm", 120), 40, 240, { "$it BPM" }) {
            prefs.edit().putInt("appBpm", it).apply(); Native.fxSetBpm(it.toFloat()) }
        if (clockMaster() == 2) {
            group(tr("Le FM-1 branché", "The plugged FM-1"))
            toggle(tr("Il suit l'horloge choisie", "It follows the chosen clock"),
                tr("L'horloge et le Start/Stop choisis (app ou émulé) lui sont envoyés, en avance de son retard dans le mix. Son firmware doit suivre une horloge externe.",
                    "The chosen clock and Start/Stop (app or emulated) are sent to it, early by its lateness in the mix. Its firmware must follow an external clock."), sendExtClock()) {
                prefs.edit().putBoolean("sendExtClock", it).apply(); applyMaster() }
        }
        group(tr("MIDI de l'émulé vers le FM-1 branché", "Emulated MIDI to the plugged FM-1"))
        toggle(tr("Envoyer les notes de l'émulé au FM-1 (bêta)", "Send the emulated one's notes to the FM-1 (beta)"),
            tr("Les notes et les contrôleurs que le firmware émulé envoie par son câble USB émulé vont aussi au FM-1 branché (pas l'horloge, pas le SysEx). Il faut un firmware qui envoie du MIDI par USB. Prend effet au prochain démarrage de l'émulé : le câble émulé est alors branché.",
                "The notes and controllers the emulated firmware sends over its emulated USB cable also go to the plugged FM-1 (not the clock, not SysEx). The firmware must send MIDI over USB. Takes effect at the emulated one's next start: its emulated cable is then plugged in."), emuMidiToFm1()) {
            prefs.edit().putBoolean("emuMidiToFm1", it).apply(); applyMaster() }
        group(tr("Si celui qui mène se tait", "If whoever leads goes quiet"))
        note(tr("Le dernier tempo entendu continue, sans couper ce qui joue ; il revient quand l'horloge revient.", "The last tempo heard goes on, without cutting what plays; it comes back when the clock does."))
        note(tr("Chaque boucle peut aussi suivre une autre horloge que le master (ses réglages › Horloge suivie). Les effets suivent toujours le master.",
            "Each loop can also follow another clock than the master (its settings › Clock followed). The effects always follow the master."))
    }

    // ------------------------------------------------------------------ the loops

    /** a slot's settings: its file, when it starts (on the clock), how it stops, its volume */
    /**
     * How loop [i] starts: on the clock (a beat, a bar, two, four, or any number of bars), on a touch, on a MIDI note
     * (any, one chosen, or learned), on the FM-1's Start, after another loop, or when the FM-1's sound goes over a
     * level. Shared by the loop's settings and the sheet a long press on its number opens.
     */
    private fun Sheet.Page.loopStartGroups(i: Int, sh: Sheet) {
        val s = loopBank.slots[i]
        group(tr("Départ, calé sur l'horloge", "Start, on the clock"))
        for (q in LoopBank.QUANTS) choice(tr("Au prochain ", "On the next ") + LoopBank.quantName(q), null, s.trig == 0 && s.quant == q) { s.trig = 0; s.quant = q; loopBank.apply(i); sh.refresh() }
        slider(tr("Sur plusieurs mesures", "On several bars"), if (s.trig == 0 && s.quant >= 4 && s.quant % 4 == 0) s.quant / 4 else 1, 1, 16,
            { tr("toutes les $it mesure(s)", "every $it bar(s)") }) { s.trig = 0; s.quant = 4 * it; loopBank.apply(i) }
        group(tr("Ou sur un autre événement", "Or on another event"))
        choice(tr("Au toucher", "On touch"), tr("Elle part dès que tu touches son numéro", "It starts the moment you touch its number"), s.trig == 1) { s.trig = 1; loopBank.apply(i); sh.refresh() }
        choice(tr("Sur une note MIDI", "On a MIDI note"), tr("Armée, elle part à la note reçue", "Armed, it starts on the note received"), s.trig == 2) { s.trig = 2; loopBank.apply(i); sh.refresh() }
        if (s.trig == 2) {
            choice(tr("N'importe quelle note", "Any note"), null, s.note < 0) { s.note = -1; loopBank.apply(i); sh.refresh() }
            slider(tr("Une note précise", "One note"), if (s.note >= 0) s.note else 60, 0, 127, { PanelView.noteName(it) }) { s.note = it; loopBank.apply(i) }
            action(tr("Apprendre : joue la note…", "Learn: play the note…"), if (s.note >= 0) tr("actuelle : ", "now: ") + PanelView.noteName(s.note) else null) { learnLoopNote(i, sh) }
        }
        choice(tr("Au Start du FM-1", "On the FM-1's Start"), tr("Armée, elle part au prochain Start (MIDI)", "Armed, it starts at the next Start (MIDI)"), s.trig == 3) { s.trig = 3; loopBank.apply(i); sh.refresh() }
        choice(tr("Après une autre boucle", "After another loop"),
            tr("Armée, elle part quand l'autre a fini un nombre de lectures", "Armed, it starts when the other has played a number of times"), s.trig == 4) { s.trig = 4; loopBank.apply(i); sh.refresh() }
        if (s.trig == 4) {
            for (o in 0 until 4) if (o != i) choice(tr("Après la boucle ${o + 1}", "After loop ${o + 1}") + (loopBank.slots[o].label.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
                null, s.after == o) { s.after = o; loopBank.apply(i); sh.refresh() }
            // (in half-passes: 2 is one pass, 3 a pass and a half, 1 half a pass: the same two sliders, in steps of a half)
            slider(tr("Après au moins", "After at least"), s.afterMin, 1, 32, { tr("${halves(it)} lecture(s)", "${halves(it)} play(s)") }) {
                s.afterMin = it; if (s.afterMax < it) s.afterMax = it; loopBank.apply(i)
            }
            slider(tr("Au plus (tirage au hasard entre les deux)", "At most (drawn at random between the two)"), s.afterMax, 1, 32, { tr("${halves(it)} lecture(s)", "${halves(it)} play(s)") }) {
                s.afterMax = it; if (s.afterMin > it) s.afterMin = it; loopBank.apply(i)
            }
            note(tr("Une demi-lecture tombe au milieu du son de l'autre boucle : « 1,5 » part au milieu de sa deuxième lecture.", "Half a play falls in the middle of the other loop's sound: \"1.5\" starts in the middle of its second play."))
        }
        choice(tr("En même temps qu'une autre boucle", "Together with another loop"),
            tr("Armée, elle part à l'instant où l'autre part (au toucher, à l'horloge, à une note…)", "Armed, it starts the instant the other one starts (on touch, on the clock, on a note…)"), s.trig == 6) { s.trig = 6; loopBank.apply(i); sh.refresh() }
        if (s.trig == 6) for (o in 0 until 4) if (o != i) choice(tr("Avec la boucle ${o + 1}", "With loop ${o + 1}") + (loopBank.slots[o].label.takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""),
            null, s.after == o) { s.after = o; loopBank.apply(i); sh.refresh() }
        choice(tr("Sur le son du FM-1 (seuil)", "On the FM-1's sound (level)"), tr("Armée, elle part quand le son du FM-1 passe le seuil, après un moment de calme", "Armed, it starts when the FM-1's sound goes over the level, after a quiet moment"), s.trig == 5) { s.trig = 5; loopBank.apply(i); sh.refresh() }
        if (s.trig == 5) slider(tr("Seuil", "Level"), s.levelDb, -60, -6, { "$it dB" }) { s.levelDb = it; loopBank.apply(i) }
    }

    /** the next MIDI note played becomes loop [i]'s note (the engine takes it; read back here to keep it) */
    private fun learnLoopNote(i: Int, sh: Sheet) {
        val s = loopBank.slots[i]
        val arr = FloatArray(16)
        Native.loopLearn(i)
        notify(tr("Joue la note qui doit lancer la boucle ${i + 1}…", "Play the note that is to start loop ${i + 1}…"), true)
        var tries = 0
        val poll = object : Runnable {
            override fun run() {
                Native.loopInfo(arr)
                val n = arr[4 * i + 3].toInt()
                if (n >= 0 && n != s.note) {
                    s.note = n; loopBank.apply(i)
                    notify(tr("Note apprise : ", "Note learned: ") + PanelView.noteName(n), true)
                    sheet?.refresh()
                } else if (++tries < 60) ui.postDelayed(this, 300)
            }
        }
        ui.postDelayed(poll, 300)
    }

    /** a long press on loop [i]'s number: how it starts, at once, without the rest of its settings */
    private fun loopTriggerSheet(i: Int) {
        val s = loopBank.slots[i]
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Départ de la boucle ${i + 1}", "Start of loop ${i + 1}") + if (s.label.isNotEmpty()) " · ${s.label}" else "") {
            loopStartGroups(i, sh)
            group()
            action(tr("Tous les réglages de la boucle…", "All of the loop's settings…")) { sh.close(); loopSettings(i) }
        }
    }

    /** a loop's own three-band EQ (before the loops' strip, which has its own in the mixer) */
    private fun Sheet.Page.loopEqPage(i: Int, sh: Sheet) {
        val s = loopBank.slots[i]
        val db = { v: Int -> if (v > 0) "+$v dB" else "$v dB" }
        group(tr("Trois bandes", "Three bands"))
        slider(tr("Grave (150 Hz)", "Low (150 Hz)"), s.eqLo, -12, 12, db) { s.eqLo = it; loopBank.applyEq(i) }
        slider(tr("Médium (1 kHz)", "Mid (1 kHz)"), s.eqMid, -12, 12, db) { s.eqMid = it; loopBank.applyEq(i) }
        slider(tr("Aigu (6 kHz)", "High (6 kHz)"), s.eqHi, -12, 12, db) { s.eqHi = it; loopBank.applyEq(i) }
        group()
        action(tr("Remettre à plat", "Reset to flat")) { s.eqLo = 0; s.eqMid = 0; s.eqHi = 0; loopBank.applyEq(i); sh.refresh() }
        note(tr("Chaque boucle a son EQ, avant le mixeur des boucles (qui garde le sien, Réglages › Mixeur et EQ). À plat, il ne coûte rien.",
            "Each loop has its own EQ, before the loops' mixer strip (which keeps its own, Settings › Mixer and EQ). Flat, it costs nothing."))
    }

    /** the start, in a few words (the summary of its row) */
    private fun startSummary(s: LoopBank.Slot): String = when (s.trig) {
        0 -> tr("Au prochain ", "On the next ") + LoopBank.quantName(s.quant)
        1 -> tr("Au toucher", "On touch")
        2 -> tr("Note MIDI ", "MIDI note ") + if (s.note >= 0) PanelView.noteName(s.note) else tr("(toutes)", "(any)")
        3 -> tr("Au Start du FM-1", "On the FM-1's Start")
        4 -> tr("Après la boucle ${s.after + 1}", "After loop ${s.after + 1}")
        6 -> tr("Avec la boucle ${s.after + 1}", "With loop ${s.after + 1}")
        else -> tr("Sur le son du FM-1", "On the FM-1's sound")
    }

    /** the stop and the clock a loop follows: a page of the loop's settings */
    private fun Sheet.Page.loopStopGroups(i: Int, sh: Sheet) {
        val s = loopBank.slots[i]
        group(tr("Arrêt", "Stop"))
        for ((k, name) in listOf(1 to tr("Au même pas que le départ", "On the same step as the start"), 0 to tr("Tout de suite", "At once"), 2 to tr("À la fin du passage", "At the end of the pass")))
            choice(name, null, s.stop == k) { s.stop = k; loopBank.apply(i); sh.refresh() }
        group(tr("Horloge suivie", "Clock followed"))
        for ((k, name) in listOf(0 to tr("Celle du master de l'app", "The app's master's"), 1 to tr("Le FM-1 branché", "The plugged FM-1"), 2 to tr("L'émulé", "The emulated one")))
            choice(name, if (k == 0) masterName() else null, s.sync == k) { s.sync = k; loopBank.apply(i); sh.refresh() }
        note(tr("Horloge : celle du FM-1 (MIDI) quand elle arrive, sinon le tempo de TAP. Une boucle part sur le prochain pas choisi, calée sur le son du FM-1 tel qu'on l'entend. Sans horloge MIDI et sans rien qui joue, la première boucle part tout de suite et pose la mesure.",
            "Clock: the FM-1's (MIDI) when it comes, else TAP's tempo. A loop starts on the next step chosen, lined up with the FM-1's sound as heard. With no MIDI clock and nothing playing, the first loop starts at once and sets the bar."))
    }

    /**
     * A loop's settings: a short page (its file and name, its direction and repeat, its volume), the rest in pages of
     * their own with their state written on the row (when it starts, how it stops, its pitch and tempo). The envelope
     * and the pan are on the passage screen, over the wave.
     */
    private fun loopSettings(i: Int) {
        val s = loopBank.slots[i]
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Boucle ${i + 1}", "Loop ${i + 1}") + (s.label.ifEmpty { s.name }.let { if (it.isNotEmpty()) " · $it" else "" })) {
            // (two levels: nine lines here, each showing its state; the rest one tap away)
            nav(tr("Nom", "Name"), s.label.ifEmpty { "${i + 1}" }) { renameLoop(i) { sh.refresh() } }
            nav(tr("Fichier et passage", "File and passage"),
                if (s.name.isEmpty()) tr("aucun", "none") else s.name.take(14) + (if (s.uri != null) " · %.1f→%.1f s".format(s.from, s.to) else "")) {
                sh.push(tr("Fichier et passage", "File and passage")) { loopFilePage(i, sh) } }
            nav(tr("Lecture", "Playing"), loopDirName(s.dir) + " · " + if (s.once) tr("une fois", "once") else tr("en boucle", "looped")) {
                sh.push(tr("Lecture", "Playing")) { loopPlayPage(i, sh) } }
            nav(tr("Départ", "Start"), startSummary(s)) { sh.push(tr("Départ", "Start")) { loopStartGroups(i, sh) } }
            nav(tr("Arrêt et horloge", "Stop and clock"),
                when (s.stop) { 0 -> tr("tout de suite", "at once"); 2 -> tr("fin du passage", "end of pass"); else -> tr("même pas", "same step") }) {
                sh.push(tr("Arrêt et horloge", "Stop and clock")) { loopStopGroups(i, sh) } }
            nav(tr("Hauteur et tempo", "Pitch and tempo"), loopBank.tag(i).ifEmpty { tr("aucun", "none") }) {
                sh.push(tr("Hauteur et tempo", "Pitch and tempo")) { loopPitchGroups(i, sh) } }
            slider(tr("Volume", "Volume"), s.volPct, 0, 150, { "$it %" }) { s.volPct = it; loopBank.apply(i) }
            nav(tr("Égaliseur", "Equalizer"), if (s.eqLo == 0 && s.eqMid == 0 && s.eqHi == 0) tr("à plat", "flat") else "${s.eqLo} / ${s.eqMid} / ${s.eqHi} dB") {
                sh.push(tr("Égaliseur de la boucle ${i + 1}", "Loop ${i + 1} equalizer")) { loopEqPage(i, sh) } }
            if (s.uri != null) {
                group()
                action(tr("Vider la case", "Empty the slot"), danger = true) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle(tr("Vider la boucle ${i + 1} ?", "Empty loop ${i + 1}?"))
                        .setMessage(tr("Son fichier et ses réglages sont retirés de la case.", "Its file and settings are removed from the slot."))
                        .setPositiveButton(tr("Vider", "Empty")) { _, _ -> loopBank.clear(i); sh.close() }
                        .setNegativeButton(tr("Annuler", "Cancel"), null).show()
                }
            }
        }
    }

    private fun loopDirName(d: Int) = when (d) {
        1 -> tr("à l'envers", "backward"); 2 -> tr("aller-retour", "back and forth"); 3 -> tr("au hasard", "random")
        4 -> tr("glitch", "glitch"); else -> tr("en avant", "forward") }

    /** CALER (0.55): the loops fitted to the tempo, or back to what each one did */
    private fun toggleCaler() {
        val on = !prefs.getBoolean("loopCaler", false)
        val was = loopBank.setCaler(on, prefs.getInt("loopCalerPrev", 0))
        prefs.edit().putBoolean("loopCaler", on).apply { if (on) putInt("loopCalerPrev", was) }.apply()
        loopsView.caler = on
        loopsView.invalidate()
        notify(if (on) tr("CALER : les boucles suivent le tempo. Badge ambre : trop étirée, touche-le (×2 / ÷2).", "FIT: the loops follow the tempo. Amber badge: stretched too far, tap it (×2 / ÷2).")
            else tr("CALER coupé : chaque boucle reprend son réglage", "FIT off: each loop takes its own setting back"), long = on)
    }

    /** a loop stretched too far: its length counted twice as many bars (×2) or half (÷2), the fit each gives */
    private fun fitSheet(i: Int) {
        val s = loopBank.slots[i]
        val bars = if (s.originBars > 0) s.originBars else LoopTempo.autoBars(s.seconds)
        val sh = Sheet(this).onClose { sheet = null; loopsView.invalidate() }
        sheet = sh
        fun fit(b: Int) = LoopTempo.factor(LoopTempo.bpmOf(s.seconds, b), loopBank.tempo)
        sh.show(tr("Caler la boucle ${i + 1}", "Fit loop ${i + 1}")) {
            info(tr("En ce moment", "Now"), tr("$bars mesure(s) : ≈%.0f BPM, ×%.2f", "$bars bar(s): ≈%.0f BPM, ×%.2f").format(LoopTempo.bpmOf(s.seconds, bars), fit(bars)).replace('.', ','))
            group(tr("Compter sa longueur autrement", "Count its length another way"))
            for ((b, name) in listOf(bars * 2 to tr("×2 : deux fois plus de mesures", "×2: twice as many bars"), bars / 2 to tr("÷2 : deux fois moins de mesures", "÷2: half as many bars"))) {
                if (b < 1 || b > 64) continue
                val f = fit(b)
                choice(name, tr("$b mesure(s) : ≈%.0f BPM, ×%.2f", "$b bar(s): ≈%.0f BPM, ×%.2f").format(LoopTempo.bpmOf(s.seconds, b), f).replace('.', ',') +
                    if (LoopTempo.good(f)) tr(" · sonne bien", " · sounds fine") else "", false) {
                    s.originBars = b; s.originBpm = 0f; loopBank.apply(i); sh.close()
                }
            }
            note(tr("Ne change pas le son chargé : seulement le nombre de mesures qu'il fait, donc son étirement. Il sonne le mieux entre ×0,75 et ×1,5.",
                "Does not change the sound loaded: only the number of bars it makes, so its stretch. It sounds best between ×0.75 and ×1.5."))
        }
    }

    /** a loop's settings, 2nd level: its WAV and its passage (the same gestures as before) */
    private fun Sheet.Page.loopFilePage(i: Int, sh: Sheet) {
        val s = loopBank.slots[i]
        nav(if (s.name.isEmpty()) tr("Choisir un WAV", "Choose a WAV") else tr("Choisir un autre WAV", "Choose another WAV"),
            if (s.name.isEmpty()) null else s.name + if (s.seconds > 0f) " · %.1f s".format(s.seconds) else "",
            tr("Plus de 30 s : choix du passage", "Over 30 s: choose the passage")) { sh.close(); chooseLoopFile(i) }
        if (s.uri != null) nav(tr("Passage", "Passage"), "%.1f → %.1f s".format(s.from, s.to)) {
            sh.close(); openPassage(i, android.net.Uri.parse(s.uri)) }
        note(tr("Le passage ouvre l'écran de l'onde : calage, enveloppe ADSR et panoramique.", "The passage opens the wave's screen: snap, ADSR envelope and pan."))
    }

    /** a loop's settings, 2nd level: which way it plays, and whether it repeats */
    private fun Sheet.Page.loopPlayPage(i: Int, sh: Sheet) {
        val s = loopBank.slots[i]
        group(tr("Sens", "Direction"))
        for ((d, name) in listOf(0 to tr("En avant →", "Forward →"), 1 to tr("À l'envers ←", "Backward ←"), 2 to tr("Aller-retour ↔", "Back and forth ↔")))
            choice(name, null, s.dir == d) { s.dir = d; loopBank.apply(i); sh.refresh() }
        choice(tr("Au hasard", "Random"), tr("16 tranches jouées dans un ordre au hasard", "16 slices played in a random order"), s.dir == 3) { s.dir = 3; loopBank.apply(i); sh.refresh() }
        choice(tr("Glitch", "Glitch"), tr("Répétitions courtes, sauts et tranches à l'envers, au hasard", "Short repeats, jumps and backward slices, at random"), s.dir == 4) { s.dir = 4; loopBank.apply(i); sh.refresh() }
        group(tr("Répétition", "Repeat"))
        choice(tr("En boucle ↻", "Looped ↻"), tr("Elle repart au début jusqu'à l'arrêt", "It goes round until stopped"), !s.once) { s.once = false; loopBank.apply(i); sh.refresh() }
        choice(tr("Une seule fois 1×", "Once 1×"), tr("Elle joue son passage une fois, puis s'arrête", "It plays its passage once, then stops"), s.once) { s.once = true; loopBank.apply(i); sh.refresh() }
    }

    /** a loop's pitch (its length kept) and its tempo (stretched, its pitch kept): native/src/loops.rs, Signalsmith Stretch */
    private fun Sheet.Page.loopPitchGroups(i: Int, sh: Sheet) {
        val s = loopBank.slots[i]
        group(tr("Hauteur (la durée gardée)", "Pitch (its length kept)"))
        slider(tr("Demi-tons", "Semitones"), s.semi, -12, 12, { if (it > 0) "+$it" else "$it" }) { s.semi = it; loopBank.apply(i) }
        slider(tr("Réglage fin (cents)", "Fine tune (cents)"), s.cents, -50, 50, { if (it > 0) "+$it" else "$it" }) { s.cents = it; loopBank.apply(i) }
        group(tr("Suivre le tempo (étirée, la hauteur gardée)", "Follow the tempo (stretched, its pitch kept)"))
        toggle(tr("Suivre le tempo", "Follow the tempo"), tr("La boucle s'allonge ou se raccourcit pour tomber sur le tempo du master de l'app", "The loop grows or shrinks to fall on the tempo of the app's master"), s.follow) {
            s.follow = it; loopBank.apply(i); sh.refresh() }
        val auto = LoopTempo.autoBars(s.seconds)
        nav(tr("Son tempo d'origine", "Its own tempo"), "%.1f BPM".format(loopBank.origin(i)).replace('.', ','),
            if (s.originBpm > 0f) tr("tapé", "typed") else tr("${if (s.originBars > 0) s.originBars else auto} mesure(s) en %.1f s${if (s.originBars == 0) " (deviné)" else ""}", "${if (s.originBars > 0) s.originBars else auto} bar(s) in %.1f s${if (s.originBars == 0) " (guessed)" else ""}").format(s.seconds)) {
            sh.push(tr("Tempo d'origine", "Its own tempo")) { loopOriginPage(i, sh) } }
        if (s.follow) {
            val f = loopBank.factor(i)
            info(tr("En ce moment", "Now"), if (loopBank.tempo <= 0f) tr("pas de tempo", "no tempo") else
                tr("×%.2f pour %.0f BPM".format(f, loopBank.tempo), "×%.2f for %.0f BPM".format(f, loopBank.tempo)).replace('.', ','))
            if (!LoopTempo.good(f)) note(tr("Loin de son tempo d'origine : l'étirement s'entend davantage (il sonne le mieux entre ×0,75 et ×1,5).",
                "Far from its own tempo: the stretch is more audible (it sounds best between ×0.75 and ×1.5)."))
        }
        note(tr("Calculé une fois à chaque changement, sans charger le son pendant le jeu (« calcul… » sur la boucle).", "Worked out once at each change, with no load while playing (\"working…\" on the loop)."))
    }

    private fun Sheet.Page.loopOriginPage(i: Int, sh: Sheet) {
        val s = loopBank.slots[i]
        group(tr("D'après sa longueur", "From its length"))
        val auto = LoopTempo.autoBars(s.seconds)
        choice(tr("Deviné", "Guessed"), tr("$auto mesure(s) : %.1f BPM", "$auto bar(s): %.1f BPM").format(LoopTempo.bpmOf(s.seconds, auto)).replace('.', ','), s.originBpm <= 0f && s.originBars == 0) {
            s.originBars = 0; s.originBpm = 0f; loopBank.apply(i); sh.refresh() }
        for (b in LoopTempo.BARS) choice(tr("$b mesure(s)", "$b bar(s)"), "%.1f BPM".format(LoopTempo.bpmOf(s.seconds, b)).replace('.', ','), s.originBpm <= 0f && s.originBars == b) {
            s.originBars = b; s.originBpm = 0f; loopBank.apply(i); sh.refresh() }
        group(tr("Tapé", "Typed"))
        action(if (s.originBpm > 0f) "%.1f BPM".format(s.originBpm).replace('.', ',') else tr("Taper son tempo…", "Type its tempo…")) {
            val field = EditText(this@MainActivity).apply {
                setText(if (s.originBpm > 0f) "%.1f".format(java.util.Locale.ROOT, s.originBpm) else ""); setSelectAllOnFocus(true); isSingleLine = true
                inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            }
            AlertDialog.Builder(this@MainActivity).setTitle(tr("Tempo d'origine (BPM)", "Its own tempo (BPM)"))
                .setView(FrameLayout(this@MainActivity).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) })
                .setPositiveButton("OK") { _, _ -> field.text.toString().replace(',', '.').toFloatOrNull()?.takeIf { it in 30f..300f }?.let {
                    s.originBpm = it; loopBank.apply(i); sh.refresh() } }
                .setNegativeButton(tr("Annuler", "Cancel"), null).show()
        }
    }

    /** The name on slot [i]'s button (empty: its number again), then [done]. */
    private fun renameLoop(i: Int, done: () -> Unit) {
        val s = loopBank.slots[i]
        val field = EditText(this).apply {
            setText(s.label); setSelectAllOnFocus(true); isSingleLine = true
            filters = arrayOf(android.text.InputFilter.LengthFilter(LoopBank.NAME_MAX))
            hint = tr("ex. BASSE, PAD, BREAK", "e.g. BASS, PAD, BREAK")
        }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle(tr("Nom de la boucle ${i + 1}", "Name of loop ${i + 1}"))
            .setMessage(tr("10 caractères au plus ; le bouton en montre les 5 premiers. Vide : le bouton garde son numéro.", "10 characters at most; the button shows the first 5. Empty: the button keeps its number."))
            .setView(box)
            .setPositiveButton("OK") { _, _ -> s.label = field.text.toString().trim(); loopBank.apply(i); done() }
            .setNeutralButton(tr("Numéro", "Number")) { _, _ -> s.label = ""; loopBank.apply(i); done() }
            .setNegativeButton(tr("Annuler", "Cancel"), null)
            .show()
        field.requestFocus()
    }

    /**
     * A sound for slot [i]: the app's own, in Music/FM1 Mix (its recordings, then the slicer's cuts, newest first), or
     * any WAV through the system's picker (opened in that folder).
     */
    // ------------------------------------------------------------------ 0.89: the bank pads (SeqView, BankPads, pads.rs)

    /** pad [i]'s sound: the bank by family, the slices (one, or a whole slicing over the 16 pads), another WAV */
    /** 0.93: the bank's families in the sound pickers, each opened or closed (remembered) */
    private val pickOpen: HashSet<String> by lazy { HashSet(prefs.getStringSet("pickOpen", emptySet()) ?: emptySet()) }
    private fun Sheet.Page.foldOf(key: String, t: String, n: Int): Boolean {
        val open = key in pickOpen
        fold(t, "$n", open) { if (!pickOpen.remove(key)) pickOpen += key; prefs.edit().putStringSet("pickOpen", HashSet(pickOpen)).apply() }
        return open
    }

    private fun choosePadSound(i: Int) {
        class Found(val name: String, val uri: android.net.Uri, val folder: String, val ms: Long)
        val recs = ArrayList<Found>()
        val cuts = ArrayList<Found>()
        val coll = android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val root = android.os.Environment.DIRECTORY_MUSIC + "/" + Recorder.FOLDER
        runCatching {
            contentResolver.query(coll, arrayOf(android.provider.MediaStore.Audio.Media._ID, android.provider.MediaStore.Audio.Media.DISPLAY_NAME,
                    android.provider.MediaStore.Audio.Media.RELATIVE_PATH, android.provider.MediaStore.Audio.Media.DURATION),
                "${android.provider.MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?", arrayOf("$root%"),
                "${android.provider.MediaStore.Audio.Media.DISPLAY_NAME} ASC")?.use { c ->
                while (c.moveToNext() && recs.size + cuts.size < 600) {
                    val n = c.getString(1) ?: continue
                    if (!n.lowercase().endsWith(".wav")) continue
                    val rel = (c.getString(2) ?: "").trimEnd('/')
                    val f = Found(n.removeSuffix(".wav").removeSuffix(".WAV"), android.content.ContentUris.withAppendedId(coll, c.getLong(0)),
                        rel.removePrefix(root).trim('/'), c.getLong(3))
                    if (f.folder.isEmpty() || SoundBank.familyOf(f.folder) != null) recs += f else cuts += f
                }
            }
        }
        fun dur(ms: Long) = if (ms <= 0) null else if (ms < 60_000) "%.1f s".format(ms / 1000.0) else "%d:%02d".format(ms / 60_000, ms / 1000 % 60)
        fun take(f: Found, fam: String) = bankPads.load(i, f.uri, f.name, fam) { e -> if (e.isNotEmpty()) notify(e, long = true) }
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Pad ${i + 1} · un son", "Pad ${i + 1} · a sound")) {
            if (recs.isEmpty() && cuts.isEmpty())
                note(tr("Rien encore dans Musique/FM1 Mix : enregistre ou découpe d'abord, ou prends un autre fichier.",
                    "Nothing in Music/FM1 Mix yet: record or slice first, or take another file."))
            if (cuts.isNotEmpty()) {
                // a whole slicing over the pads, from this one on (the slicer's pieces, in their order)
                val byCut = cuts.groupBy { it.folder }
                if (foldOf("cutAll", tr("Une découpe entière sur les pads", "A whole slicing over the pads"), byCut.size)) for ((folder, l) in byCut) {
                    val name = folder.substringAfterLast('/').ifEmpty { folder }
                    val n = minOf(l.size, 16 - i)
                    nav(name, tr("${l.size} morceaux", "${l.size} pieces"), tr("Sur les pads ${i + 1} à ${i + n}", "Over pads ${i + 1} to ${i + n}")) {
                        sh.close()
                        val sorted = l.sortedWith(compareBy({ it.name.length }, { it.name }))
                        for ((k, f) in sorted.take(n).withIndex()) bankPads.load(i + k, f.uri, f.name, "") { e -> if (e.isNotEmpty()) notify(e, long = true) }
                    }
                }
            }
            if (recs.isNotEmpty()) {
                val byFam = recs.groupBy { SoundBank.familyOf(it.folder) }
                for (fam in SoundBank.Family.values()) {
                    val l = byFam[fam] ?: continue
                    if (foldOf(fam.folder, fam.label, l.size)) for (f in l) nav(f.name, dur(f.ms)) { sh.close(); take(f, fam.folder) }
                }
                byFam[null]?.let { l ->
                    if (foldOf("rec", tr("Enregistrements", "Recordings"), l.size)) for (f in l) nav(f.name, dur(f.ms)) { sh.close(); take(f, "") }
                }
            }
            if (cuts.isNotEmpty()) {
                if (foldOf("cut", tr("Morceaux de découpes", "Slice pieces"), cuts.size)) for (f in cuts) nav(f.name, dur(f.ms), f.folder.removePrefix("Découpes").trim('/').ifEmpty { null }) { sh.close(); take(f, "") }
            }
            group()
            nav(tr("Autre fichier WAV…", "Another WAV file…"), null, tr("Ouvre Musique/FM1 Mix, et tout le reste", "Opens Music/FM1 Mix, and everything else")) {
                sh.close(); pickPadIndex = i; pickPad.launch(arrayOf("audio/wav", "audio/x-wav", "audio/wave", "audio/*"))
            }
        }
    }

    /** pad [i]'s settings */
    private fun padMenu(i: Int) {
        val pd = bankPads.pads[i]
        if (pd.empty()) { choosePadSound(i); return }
        val sh = Sheet(this).onClose { sheet = null; seqView.invalidate() }
        sheet = sh
        sh.show(tr("Pad ${i + 1} · ", "Pad ${i + 1} · ") + pd.name) {
            group(tr("Son", "Sound"))
            nav(tr("Changer de son", "Change the sound"), pd.name) { sh.close(); choosePadSound(i) }
            action(tr("Écouter", "Listen")) { Native.padHit(i, BankPads.VEL, false); ui.postDelayed({ Native.padRelease(i) }, 600) }
            group(tr("Jeu", "Playing"))
            slider(tr("Volume", "Volume"), pd.volPct, 0, 200, { "$it %" }) { pd.volPct = it; bankPads.apply(i); bankPads.save() }
            slider(tr("Panoramique", "Pan"), pd.pan, -100, 100, { if (it == 0) tr("centre", "centre") else if (it < 0) "G ${-it}" else "D $it" }) { pd.pan = it; bankPads.apply(i); bankPads.save() }
            slider(tr("Hauteur (la vitesse suit)", "Pitch (the speed follows)"), pd.semi, -24, 24, { if (it > 0) "+$it" else "$it" }) { pd.semi = it; bankPads.apply(i); bankPads.save() }
            toggle(tr("À l'envers", "Reversed"), null, pd.dir == 1) { pd.dir = if (it) 1 else 0; bankPads.apply(i); bankPads.save() }
            toggle(tr("Tant que tenu (gate)", "As long as held (gate)"), tr("Le son s'arrête quand le doigt se lève, et à l'arrêt du motif", "The sound stops when the finger lifts, and when the pattern stops"), pd.gate) {
                pd.gate = it; bankPads.apply(i); bankPads.save() }
            group(tr("Groupe de coupure", "Choke group"))
            note(tr("Les pads d'un même groupe se coupent l'un l'autre (charleston ouvert et fermé).", "Pads of the same group cut each other (open and closed hi-hat)."))
            for (g in 0..4) choice(if (g == 0) tr("Aucun", "None") else tr("Groupe $g", "Group $g"), null, pd.choke == g) {
                pd.choke = g; bankPads.apply(i); bankPads.save(); sh.refresh() }
            group(tr("Motif", "Pattern"))
            action(tr("Effacer ses pas", "Clear its steps")) { bankPads.clearSteps(i); notify(tr("Pas du pad ${i + 1} effacés", "Pad ${i + 1}'s steps cleared")) }
            action(tr("Vider le pad", "Empty the pad"), tr("Son, réglages et pas", "Sound, settings and steps"), danger = true) { sh.close(); bankPads.clear(i) }
        }
    }

    /** 0.89: the pattern rendered as a WAV (pads.rs bounce): a name, how many times, where (Export, or a family of the bank) */
    private fun exportPattern() {
        if (!bankPads.on) { notify(tr("Allume d'abord le séquenceur (⏻)", "Turn the sequencer on first (⏻)")); return }
        Native.fxInfo(loopTempo)
        val bpm = loopTempo[0].takeIf { it > 0f } ?: prefs.getInt("appBpm", 120).toFloat()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val field = EditText(this).apply { setText(tr("Motif ", "Pattern ") + java.text.SimpleDateFormat("yyyy-MM-dd HH-mm", java.util.Locale.ROOT).format(java.util.Date())); isSingleLine = true; setSelectAllOnFocus(true) }
        box.addView(field)
        val times = intArrayOf(1, 2, 4, 8)
        box.addView(TextView(this).apply { text = tr("Combien de fois", "How many times"); setPadding(0, dp(12), 0, 0) })
        val rep = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, times.map { tr("$it fois", "${it}×") }); setSelection(1) }
        box.addView(rep)
        box.addView(TextView(this).apply { text = tr("Où", "Where"); setPadding(0, dp(12), 0, 0) })
        val fams = SoundBank.Family.values()
        val dest = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
            listOf(tr("Export", "Export")) + fams.map { it.label }) }
        box.addView(dest)
        box.addView(TextView(this).apply { text = tr("%.0f BPM, %d pas. Les pads passent tels quels (sans l'effet ni l'EQ de la tranche Boucles).", "%.0f BPM, %d steps. The pads as they are (without the Loops strip's effect or EQ).").format(bpm, bankPads.steps)
            setPadding(0, dp(10), 0, 0); textSize = 12f; setTextColor(0xFF9A9892.toInt()) })
        AlertDialog.Builder(this).setTitle(tr("Exporter le motif", "Export the pattern")).setView(box)
            .setPositiveButton(tr("Exporter", "Export")) { _, _ ->
                val stem = Recorder.clean(field.text.toString())
                val n = times[rep.selectedItemPosition.coerceIn(0, times.size - 1)]
                val rel = if (dest.selectedItemPosition <= 0) AudioExport.exportRel() else SoundBank.relPath(fams[dest.selectedItemPosition - 1])
                notify(tr("Rendu du motif…", "Rendering the pattern…"))
                saver.execute {
                    val r = runCatching {
                        val pcm = Native.padBounce(bpm, n) ?: throw IllegalStateException(tr("rien à jouer : aucun pas, ou aucun son", "nothing to play: no step, or no sound"))
                        AudioExport.saveWav(this, stem, pcm, rel).second to pcm.size / 2 / 44100f
                    }
                    ui.post {
                        r.onSuccess { (name, sec) -> notify(tr("Motif exporté : ", "Pattern exported: ") + rel.removePrefix(android.os.Environment.DIRECTORY_MUSIC + "/") + name + " (%.1f s)".format(sec), long = true) }
                            .onFailure { notify(tr("Export impossible : ", "Export failed: ") + (it.message ?: it.toString()), long = true) }
                    }
                }
            }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    /** 0.92: pad [i]'s FX: its effect chosen (the first time), then its window: play the effect on the pad, record a gesture */
    private fun padFx(i: Int) {
        val pd = bankPads.pads[i]
        if (pd.empty()) return
        if (pd.fx == null) { pickPadFx(i) { padFxWindow(i) }; return }
        padFxWindow(i)
    }

    /** an effect for pad [i] (the effects' list); [then] once chosen */
    private fun pickPadFx(i: Int, then: () -> Unit) {
        val all = FxState.catalog?.all.orEmpty()
        if (all.isEmpty()) { notify(tr("La liste des effets n'est pas chargée (effets coupés dans Ma session ?)", "The effects' list is not loaded (effects off in My session?)"), long = true); return }
        val sh = Sheet(this).onClose { sheet = null; seqView.invalidate() }
        sheet = sh
        sh.show(tr("Effet du pad ${i + 1}", "Pad ${i + 1}'s effect")) {
            for (t in all.map { it.type }.distinct()) {
                group(t.ifEmpty { null })
                for (fx in all.filter { it.type == t }) choice(fx.label, null, bankPads.pads[i].fx == fx.id) {
                    sh.close()
                    val pd = bankPads.pads[i]
                    if (pd.fx != fx.id) pd.gesture = null
                    pd.fx = fx.id; pd.fxOn = true
                    bankPads.applyFx(i); bankPads.save(); seqView.invalidate()
                    then()
                }
            }
        }
    }

    /**
     * Pad [i]'s effect window: the effect's pad (heard at once on the pad's sound), and its gesture recorded over the
     * pattern: "Enregistrer" plays the pattern, each lap is a take, "Garder" keeps the last one (played back at each lap).
     */
    private fun padFxWindow(i: Int) {
        val pd = bankPads.pads[i]
        val fx = FxState.catalog?.all?.firstOrNull { it.id == pd.fx } ?: run { pickPadFx(i) { padFxWindow(i) }; return }
        val track = BankPads.FIRST + i
        // heard while the window is open: on, and its kept gesture quiet (the finger leads)
        pd.fxOn = true; bankPads.applyFx(i); Native.padGesture(i, FloatArray(0))
        val status = TextView(this).apply { textSize = 14f; setPadding(0, 0, 0, dp(8)) }
        val padV = SeqGestureView(this).apply { xLabel = fx.xLabel; yLabel = fx.yLabel; trace = SeqGesture.decode(pd.gesture) }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0); addView(status); addView(padV) }
        val got = ArrayList<SeqGesture.Pt>()
        var take: List<SeqGesture.Pt>? = null
        var laps = 0
        var recording = false
        var lastStep = -1f
        val info = FloatArray(3 + 2 * BankPads.PADS)
        fun say(t: String) { status.text = t }
        say(tr("Touche le pad pour entendre l'effet sur le pad ${i + 1}. « Enregistrer » : le motif tourne, chaque tour est une prise ; « Garder » retient la dernière.",
            "Touch the pad to hear the effect on pad ${i + 1}. \"Record\": the pattern plays, each lap is a take; \"Keep\" takes the last one."))
        padV.onFinger = { x, y, down ->
            Native.fxTouch(track, x, y, down)
            if (recording && lastStep >= 0f) got += SeqGesture.Pt(lastStep / 4f, x, y, down)
            if (recording) padV.trace = ArrayList(got)
        }
        var dlg: AlertDialog? = null
        val poll = object : Runnable {
            override fun run() {
                Native.padInfo(info)
                val playing = info[0] > 0.5f
                val step = info[1]; val steps = info[2].coerceAtLeast(1f)
                if (recording && playing && step >= 0f) {
                    if (lastStep >= 0f && step < lastStep - 0.5f) {
                        // a lap is over: a take
                        if (got.isNotEmpty() && got.last().down) got += SeqGesture.Pt(steps / 4f - 0.01f, got.last().x, got.last().y, false)
                        laps++
                        if (got.isNotEmpty()) { take = ArrayList(got); padV.ghost = take!!; padV.trace = emptyList(); dlg?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
                            say(tr("Prise $laps : ${got.size} points. « Garder » la retient ; joue encore pour la remplacer.", "Take $laps: ${got.size} points. \"Keep\" takes it; play again to replace it.")) }
                        else say(tr("Prise $laps : aucun geste. Joue pendant le tour.", "Take $laps: no gesture. Play during the lap."))
                        got.clear()
                    }
                    lastStep = step
                    padV.progress = step / steps
                    if (got.isEmpty() && take == null) say(tr("● Enregistrement · tour ${laps + 1} · pas ${step.toInt() + 1}/${steps.toInt()}", "● Recording · lap ${laps + 1} · step ${step.toInt() + 1}/${steps.toInt()}"))
                } else if (recording && !playing) { recording = false; padV.recording = false; padV.progress = -1f; say(tr("Le motif s'est arrêté.", "The pattern stopped.")) }
                if (recording) ui.postDelayed(this, 30)
            }
        }
        dlg = AlertDialog.Builder(this)
            .setTitle(tr("Pad ${i + 1} · ${fx.label}", "Pad ${i + 1} · ${fx.label}"))
            .setView(box)
            .setPositiveButton(tr("Garder", "Keep"), null)
            .setNeutralButton(tr("Enregistrer", "Record"), null)
            .setNegativeButton(tr("Fermer", "Close"), null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                if (recording) { recording = false; padV.recording = false; dlg.getButton(AlertDialog.BUTTON_NEUTRAL).text = tr("Enregistrer", "Record"); return@setOnClickListener }
                Native.padInfo(info)
                if (info[0] < 0.5f) Native.padPlay(true)
                recording = true; got.clear(); lastStep = -1f; padV.recording = true
                dlg.getButton(AlertDialog.BUTTON_NEUTRAL).text = tr("Arrêter", "Stop")
                ui.post(poll)
            }
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                take?.let { t -> pd.gesture = SeqGesture.encode(t); bankPads.save(); notify(tr("Geste gardé : ${t.size} points", "Gesture kept: ${t.size} points")) }
                dlg.dismiss()
            }
        }
        dlg.setOnDismissListener {
            recording = false
            ui.removeCallbacks(poll)
            Native.fxTouch(track, 0.5f, 0.5f, false)
            bankPads.applyFx(i)            // its kept gesture back (or the new one)
            seqView.invalidate()
        }
        dlg.show()
    }

    /** ⋮ of the sequencer: the pattern and the pads as a whole */
    private fun seqMenu() {
        val sh = Sheet(this).onClose { sheet = null; seqView.invalidate() }
        sheet = sh
        sh.show(tr("Séquenceur", "Sequencer")) {
            group(tr("Motif", "Pattern"))
            info(tr("Longueur", "Length"), tr("${bankPads.steps} pas (${bankPads.steps / 16} mesure${if (bankPads.steps > 16) "s" else ""})", "${bankPads.steps} steps (${bankPads.steps / 16} bar${if (bankPads.steps > 16) "s" else ""})"))
            action(tr("Recopier la 1re mesure sur les suivantes", "Copy bar 1 over the next ones"), tr("Pour varier ensuite les mesures 2 à 4", "To then vary bars 2 to 4")) {
                bankPads.fillFromFirstBar(); notify(tr("Mesure 1 recopiée", "Bar 1 copied")) }
            action(tr("Effacer tout le motif", "Clear the whole pattern"), null, danger = true) {
                AlertDialog.Builder(this@MainActivity).setTitle(tr("Effacer tout le motif ?", "Clear the whole pattern?"))
                    .setPositiveButton(tr("Effacer", "Clear")) { _, _ -> bankPads.clearSteps(-1) }.setNegativeButton(tr("Annuler", "Cancel"), null).show()
            }
            action(tr("Exporter le motif en WAV…", "Export the pattern as WAV…"), tr("Rendu exact au tempo actuel, sans temps réel", "Rendered exactly at the current tempo, not in real time")) { sh.close(); exportPattern() }
            group(tr("Pads", "Pads"))
            slider(tr("Volume des pads", "Pads' volume"), prefs.getInt("padsGain", 100), 0, 200, { "$it %" }) {
                prefs.edit().putInt("padsGain", it).apply(); Native.padGain(it / 100f) }
            note(tr("Les pads passent par la tranche BOUCLES du mixeur (son volume, son EQ), l'effet sur le tout, et le fichier des boucles de l'enregistreur.",
                "The pads go through the mixer's LOOPS strip (its volume, its EQ), the effect on everything, and the recorder's loops file."))
            action(tr("Vider tous les pads", "Empty every pad"), null, danger = true) {
                AlertDialog.Builder(this@MainActivity).setTitle(tr("Vider les 16 pads ?", "Empty the 16 pads?"))
                    .setMessage(tr("Leurs sons, leurs réglages et le motif.", "Their sounds, their settings and the pattern."))
                    .setPositiveButton(tr("Vider", "Empty")) { _, _ -> for (k in 0 until BankPads.PADS) bankPads.clear(k) }
                    .setNegativeButton(tr("Annuler", "Cancel"), null).show()
            }
        }
    }

    private fun chooseLoopFile(i: Int) {
        class Found(val name: String, val uri: android.net.Uri, val folder: String, val ms: Long)
        val recs = ArrayList<Found>()
        val cuts = ArrayList<Found>()
        val coll = android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val root = android.os.Environment.DIRECTORY_MUSIC + "/" + Recorder.FOLDER
        runCatching {
            contentResolver.query(coll, arrayOf(android.provider.MediaStore.Audio.Media._ID, android.provider.MediaStore.Audio.Media.DISPLAY_NAME,
                    android.provider.MediaStore.Audio.Media.RELATIVE_PATH, android.provider.MediaStore.Audio.Media.DURATION),
                "${android.provider.MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?", arrayOf("$root%"),
                "${android.provider.MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext() && recs.size + cuts.size < 300) {
                    val n = c.getString(1) ?: continue
                    if (!n.lowercase().endsWith(".wav")) continue
                    val rel = (c.getString(2) ?: "").trimEnd('/')
                    val f = Found(n.removeSuffix(".wav").removeSuffix(".WAV"), android.content.ContentUris.withAppendedId(coll, c.getLong(0)),
                        rel.removePrefix(root).trim('/'), c.getLong(3))
                    if (f.folder.isEmpty() || SoundBank.familyOf(f.folder) != null) recs += f else cuts += f
                }
            }
        }
        fun dur(ms: Long) = if (ms <= 0) null else if (ms < 60_000) "%.1f s".format(ms / 1000.0) else "%d:%02d".format(ms / 60_000, ms / 1000 % 60)
        fun hint(ms: Long) = if (ms > 30_050) tr("plus de 30 s : choix du passage", "over 30 s: choose the passage") else null
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Boucle ${i + 1} · un son", "Loop ${i + 1} · a sound")) {
            if (recs.isEmpty() && cuts.isEmpty())
                note(tr("Rien encore dans Musique/FM1 Mix : enregistre ou découpe d'abord, ou prends un autre fichier.",
                    "Nothing in Music/FM1 Mix yet: record or slice first, or take another file."))
            if (recs.isNotEmpty()) {
                // (the sound bank's families first, in their order, then the loose recordings)
                val byFam = recs.groupBy { SoundBank.familyOf(it.folder) }
                for (fam in SoundBank.Family.values()) {
                    val l = byFam[fam] ?: continue
                    if (foldOf(fam.folder, fam.label, l.size)) for (f in l) nav(f.name, dur(f.ms), hint(f.ms)) { sh.close(); pickedLoop(i, f.uri) }
                }
                byFam[null]?.let { l ->
                    if (foldOf("rec", tr("Enregistrements", "Recordings"), l.size)) for (f in l) nav(f.name, dur(f.ms), hint(f.ms)) { sh.close(); pickedLoop(i, f.uri) }
                }
            }
            if (cuts.isNotEmpty()) {
                if (foldOf("cut", tr("Découpes", "Slices"), cuts.size)) for (f in cuts) nav(f.name, dur(f.ms), f.folder.removePrefix("Découpes").trim('/').ifEmpty { null }) { sh.close(); pickedLoop(i, f.uri) }
            }
            group()
            nav(tr("Autre fichier WAV…", "Another WAV file…"), null, tr("Ouvre Musique/FM1 Mix, et tout le reste", "Opens Music/FM1 Mix, and everything else")) {
                sh.close(); pickSlot = i; pickLoop.launch(arrayOf("audio/wav", "audio/x-wav", "audio/wave", "audio/*"))
            }
        }
    }

    /**
     * The passage screen (PassageView): the file read whole into the engine (off the screen's thread), then the part
     * slot [i] plays chosen, heard, and kept with OK.
     */
    private fun openPassage(i: Int, uri: android.net.Uri) {
        passage?.dismiss()
        val s = loopBank.slots[i]
        val same = s.uri == uri.toString()
        val v = PassageView(this, tr("Boucle ${i + 1} · le passage", "Loop ${i + 1} · the passage") + if (s.label.isNotEmpty()) " · ${s.label}" else "", loopBank.displayName(uri))
        v.atk = s.atkMs; v.dec = s.decMs; v.sus = s.susPct; v.rel = s.relMs; v.pan = s.panPct
        v.eqLo = s.eqLo; v.eqMid = s.eqMid; v.eqHi = s.eqHi
        v.onEq = { s.eqLo = v.eqLo; s.eqMid = v.eqMid; s.eqHi = v.eqHi; if (s.uri != null) loopBank.applyEq(i) }      // (the loop's own EQ: heard at once)
        val takeSound = { s.atkMs = v.atk; s.decMs = v.dec; s.susPct = v.sus; s.relMs = v.rel; s.panPct = v.pan }
        // (the same file: the loop follows at once, so the sound can be tried on the fly; a new file: kept with OK)
        v.onSound = { if (same && s.uri != null) { takeSound(); loopBank.applySound(i) } }
        val dlg = android.app.Dialog(this, android.R.style.Theme_Black_NoTitleBar)
        dlg.setContentView(v)
        // (drawn edge to edge on Android 15: kept clear of the status and navigation bars)
        ViewCompat.setOnApplyWindowInsetsListener(v) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        passage = dlg
        var rate = 0
        var fileSec = 0f
        dlg.setOnDismissListener {
            Native.loopSrcPreview(0, 0, false)
            loopBank.background { Native.loopSrcFree() }
            if (passage === dlg) passage = null
        }
        v.onBack = { dlg.dismiss() }
        v.onOk = { a, b ->
            Native.loopSrcPreview(0, 0, false)
            takeSound()
            loopBank.commit(i, uri, rate, a, b, fileSec) { err ->
                if (err.isNotEmpty()) notify(err, long = true)
                dlg.dismiss()
            }
        }
        dlg.show()
        loopBank.background {
            runCatching {
                val w = WavStream.open(this, uri)
                val total = minOf(w.frames, (600.0 * w.rate).toLong())
                Native.loopSrcBegin(w.rate, total.toInt())
                var read = 0L
                w.read(0, total, 1 shl 15) { data, n ->
                    Native.loopSrcAppend(data, n, w.channels)
                    read += n / w.channels
                    v.progress = read.toFloat() / maxOf(1L, total)
                }
                val frames = Native.loopSrcEnd()
                ui.post {
                    rate = w.rate; fileSec = w.seconds.toFloat()
                    val a0 = if (same) (s.from * w.rate).toInt() else 0
                    val b0 = if (same && s.to > s.from) (s.to * w.rate).toInt() else a0 + 30 * w.rate
                    v.ready(w.rate, frames, a0, b0)
                    if (w.frames > total) notify(tr("Fichier long : ses 10 premières minutes", "Long file: its first 10 minutes"), long = true)
                }
            }.onFailure { e -> v.error = e.message ?: e.toString() }
        }
    }

    // ------------------------------------------------------------------ projects (Project.kt)

    /** the mixer's own settings a project keeps (the firmware's are its "name@firmware" ones) */
    private val mixKeys = listOf("gExt", "balExt", "master", "muteExt", "muteMaster", "muteLoop", "gLoop",
        "eq3", "eq4", "eq5", "eq6", "eq7", "eq8", "eq9", "eq10", "eq11", "eq12", "eq13", "eq14")

    private fun prefJson(key: String, v: Any?): org.json.JSONObject? = when (v) {
        is Int -> org.json.JSONObject().put("k", key).put("t", "i").put("v", v)
        is Boolean -> org.json.JSONObject().put("k", key).put("t", "b").put("v", v)
        is String -> org.json.JSONObject().put("k", key).put("t", "s").put("v", v)
        is Float -> org.json.JSONObject().put("k", key).put("t", "f").put("v", v.toDouble())
        is Long -> org.json.JSONObject().put("k", key).put("t", "l").put("v", v)
        else -> null
    }

    private fun putPref(e: android.content.SharedPreferences.Editor, key: String, o: org.json.JSONObject) {
        when (o.optString("t")) {
            "i" -> e.putInt(key, o.optInt("v")); "b" -> e.putBoolean(key, o.optBoolean("v"))
            "s" -> e.putString(key, o.optString("v")); "f" -> e.putFloat(key, o.optDouble("v").toFloat())
            "l" -> e.putLong(key, o.optLong("v"))
        }
    }

    // the project open: its name and file (kept), whether it changed since saved (the bar's amber dot)

    private fun loadProjectPrefs() {
        projName = prefs.getString("proj.name", "") ?: ""
        projUri = prefs.getString("proj.uri", null)?.let { android.net.Uri.parse(it) }
    }

    private fun projShown() = projName.ifEmpty { tr("Sans titre", "Untitled") }

    /** what the project is now, in one number: the firmware and its settings, the mixer, the effects, the loops, the
     *  motions (not what plays), the name. Not the firmware's own memory (its patches): the app does not see it change. */
    private fun fingerprint(): Int {
        val sb = StringBuilder(projName).append('|').append(firmware).append('|')
        for ((k, v) in prefs.all.toSortedMap()) {
            if ((firmware.isNotEmpty() && k.endsWith("@$firmware")) || k in mixKeys || (k.startsWith("fx.") && k != "fx.track"))
                sb.append(k).append('=').append(v).append(';')
        }
        for (i in 0 until 4) sb.append(loopBank.slots[i].uri).append(loopBank.toJson(i))
        if (motionFpRev != motionRev) {
            motionFpRev = motionRev
            val m = Motion.toJson()
            m.optJSONArray("tracks")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { it.remove("playing"); it.remove("target") } }
            motionFp = m.toString().hashCode()
        }
        return sb.append(motionFp).toString().hashCode()
    }

    /** the project as saved is the project now */
    private fun projectSaved(name: String, uri: android.net.Uri?, fp: Int) {
        projName = name; projUri = uri
        prefs.edit().putString("proj.name", name).putString("proj.uri", uri?.toString()).putInt("proj.fp", fp).apply()
        if (::namePill.isInitialized) { namePill.name = projShown(); namePill.dirty = false }
    }

    /** the bar's name and dot, once a second (while the bar shows them) */
    private val projWatch = object : Runnable {
        override fun run() {
            ui.removeCallbacks(this)
            if (!::namePill.isInitialized || isFinishing) return
            val fp = fingerprint()
            val settling = System.currentTimeMillis() < projSettleUntil
            if (settling) prefs.edit().putInt("proj.fp", fp).apply()
            namePill.name = projShown()
            // (never saved: nothing to tell apart from)
            namePill.dirty = prefs.contains("proj.fp") && prefs.getInt("proj.fp", 0) != fp
            if (settling || prefs.getInt("pageTop", 0) == 1) ui.postDelayed(this, 1000)
        }
    }
    private fun watchProject() = projWatch.run()

    private fun renameProject() {
        val field = EditText(this).apply { setText(projName); hint = tr("Sans titre", "Untitled"); setSelectAllOnFocus(true); isSingleLine = true }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle(tr("Nom du projet", "Project name"))
            .setView(box)
            .setPositiveButton("OK") { _, _ ->
                val n = field.text.toString().trim()
                if (n.isEmpty() || n == projName) return@setPositiveButton
                projName = n
                prefs.edit().putString("proj.name", n).apply()
                namePill.name = projShown()
                // its file follows (one of ours); else the next save makes a new one with that name
                val u = projUri
                if (u != null) saver.execute {
                    val ok = Project.rename(this, u, n)
                    ui.post { if (!ok) { projUri = null; prefs.edit().remove("proj.uri").apply() }; watchProject() }
                } else watchProject()
            }
            .setNegativeButton(tr("Annuler", "Cancel"), null)
            .show()
        field.requestFocus()
    }

    /** Enregistrer: over the project's file; the first time, its name asked first */
    private fun saveProjectNow() {
        if (firmware.isEmpty()) { notify(tr("Choisis d'abord un firmware", "Pick a firmware first")); return }
        if (projUri != null && projName.isNotEmpty()) saveProject(projName, projUri) else saveProjectDialog()
    }

    private fun saveProjectDialog() {
        if (firmware.isEmpty()) { notify(tr("Choisis d'abord un firmware", "Pick a firmware first")); return }
        val def = projName.ifEmpty { tr("Projet ", "Project ") + java.text.SimpleDateFormat("yyyy-MM-dd HH-mm", java.util.Locale.ROOT).format(java.util.Date()) }
        val field = EditText(this).apply { setText(def); setSelectAllOnFocus(true); isSingleLine = true }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle(tr("Nom du projet", "Project name"))
            .setMessage(tr("Dans Documents/${Project.FOLDER} : ${firmwareLabel(firmware)}, sa mémoire et ses réglages, le mixeur, les effets, les motions, les boucles et leurs sons, le séquenceur et ses pads.",
                "In Documents/${Project.FOLDER}: ${firmwareLabel(firmware)}, its memory and settings, the mixer, the effects, the motions, the loops and their sounds, the sequencer and its pads."))
            .setView(box)
            .setPositiveButton(tr("Enregistrer", "Save")) { _, _ -> saveProject(field.text.toString().trim().ifEmpty { def }, null) }
            .setNegativeButton(tr("Annuler", "Cancel"), null)
            .show()
        field.requestFocus()
    }

    /** The project now ([Project.Snapshot]): what the screen knows here, the rest (the firmware's memory, the sounds)
     *  off the screen's thread; [then] gets it there, with the fingerprint it had. */
    private fun snapshot(name: String, then: (Result<Pair<Project.Snapshot, Int>>) -> Unit) {
        val fw = firmware
        val fp = fingerprint()
        val json = org.json.JSONObject()
            .put("format", Project.FORMAT).put("version", Project.VERSION).put("app", APP_VERSION).put("name", name)
            .put("saved", java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date()))
        val fwPrefs = org.json.JSONArray()
        for ((k, v) in prefs.all) if (k.endsWith("@$fw")) prefJson(k.removeSuffix("@$fw"), v)?.let { fwPrefs.put(it) }
        json.put("firmware", org.json.JSONObject().put("id", fw).put("label", firmwareLabel(fw)).put("prefs", fwPrefs))
        val mix = org.json.JSONArray()
        for (k in mixKeys) if (prefs.contains(k)) prefJson(k, prefs.all[k])?.let { mix.put(it) }
        json.put("mix", mix)
        // each track's effect (FxPadView.kt), the motions (Motion.kt)
        val fx = org.json.JSONArray()
        for ((k, v) in prefs.all) if (k.startsWith("fx.")) prefJson(k, v)?.let { fx.put(it) }
        json.put("fx", fx)
        json.put("motion", Motion.toJson())
        json.put("faders", Faders.encode())
        json.put("controller", (beforePanel ?: Pair(midiMode, profileName)).let { (md, pf) -> org.json.JSONObject().put("mode", md).put("profile", pf) })
        json.put("setup", Sources.encode(syncSetup()))
        val loops = org.json.JSONArray()
        for (i in 0 until 4) loops.put(if (loopBank.slots[i].uri != null) loopBank.toJson(i) else org.json.JSONObject().put("label", loopBank.slots[i].label).put("empty", true))
        json.put("loops", loops)
        // 0.89: the sequencer (its pads' settings, the pattern; their sounds below)
        json.put("pads", bankPads.toJson())
        Edition.projectSave(this, json)
        saver.execute {
            then(runCatching {
                if (running) Native.savedIfChanged()?.let { writeState(stateFile(fw), it) }
                val state = stateFile(fw).takeIf { it.exists() }?.readBytes()
                val pkg = if (fw.startsWith("file:")) firmwareBytes(fw) else null
                val pcm = HashMap<Int, ShortArray>()
                for (i in 0 until 4) if (loopBank.slots[i].uri != null) Native.loopPcm(i)?.let { pcm[i] = it }
                val pads = HashMap<Int, ShortArray>()
                // (asleep, its sounds are not in memory: the project keeps their place, not their sound)
                if (bankPads.on) for (i in 0 until BankPads.PADS) if (!bankPads.pads[i].empty()) Native.padPcm(i)?.let { pads[i] = it }
                Project.Snapshot(name, json, state, pkg, pcm, pads) to fp
            })
        }
    }

    /** Save as [name]: over [over] (the project's file) when given and still there, else a new file. */
    private fun saveProject(name: String, over: android.net.Uri?) {
        notify(tr("Enregistrement du projet…", "Saving the project…"))
        snapshot(name) { r ->
            val res = r.mapCatching { (snap, fp) -> Triple(Project.save(this, snap, over), fp, snap) }
            ui.post {
                res.onSuccess { (saved, fp, _) ->
                    projectSaved(name, saved.first, fp)
                    notify(tr("Projet enregistré : ", "Project saved: ") + saved.second, long = true)
                }
                res.onFailure { notify(tr("Projet non enregistré : ", "Project not saved: ") + (it.message ?: it.toString()), long = true) }
            }
        }
    }

    private fun openProjects() {
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Ouvrir un projet", "Open a project")) { projectsPage(sh) }
    }

    private fun mb(bytes: Long) = String.format(java.util.Locale.getDefault(), "%.1f %s", bytes / 1048576.0, tr("Mo", "MB"))

    /** Exporter: the project now, to put where one wants or to send (mail, messaging...), complete or light, as
     *  .fm1mix or .zip, its sounds compressed or not. */
    private fun exportProject() {
        if (firmware.isEmpty()) { notify(tr("Choisis d'abord un firmware", "Pick a firmware first")); return }
        val name = projShown()
        snapshot(name) { r ->
            ui.post {
                r.onFailure { notify(tr("Export impossible : ", "Cannot export: ") + (it.message ?: it.toString()), long = true) }
                r.onSuccess { (snap, _) -> exportSnap = snap; exportSheet(snap) }
            }
        }
    }

    private fun exportSheet(snap: Project.Snapshot) {
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        val nLoops = snap.loops.size
        sh.show(tr("Exporter « ${snap.name} »", "Export \"${snap.name}\"")) {
            val light = prefs.getBoolean("ex.light", false)
            val zip = prefs.getBoolean("ex.zip", false)
            val flac = prefs.getBoolean("ex.flac", true)
            note(firmwareLabel(firmware) + " · " + tr("$nLoops boucle" + (if (nLoops > 1) "s" else ""), "$nLoops loop" + (if (nLoops > 1) "s" else "")))
            group(tr("Contenu", "Content"))
            choice(tr("Complet", "Complete") + " · " + mb(snap.size(false, flac)),
                tr("Firmware, sa mémoire, réglages, mixeur, effets, motions, boucles et leurs sons",
                    "Firmware, its memory, settings, mixer, effects, motions, loops and their sounds"), !light) {
                prefs.edit().putBoolean("ex.light", false).apply() }
            choice(tr("Léger", "Light") + " · " + mb(snap.size(true, flac)),
                tr("Tout sauf les sons : les boucles reviennent vides, avec leurs noms et réglages",
                    "All but the sounds: the loops come back empty, with their names and settings"), light) {
                prefs.edit().putBoolean("ex.light", true).apply() }
            group(tr("Format et compression", "Format and compression"))
            choice(".fm1mix", tr("Le format de FM1 Mix", "FM1 Mix's format"), !zip) { prefs.edit().putBoolean("ex.zip", false).apply() }
            choice(".zip", tr("S'ouvre sur n'importe quel ordinateur ; FM1 Mix le rouvre aussi", "Opens on any computer; FM1 Mix opens it too"), zip) {
                prefs.edit().putBoolean("ex.zip", true).apply() }
            toggle(tr("Sons compressés sans perte (FLAC)", "Sounds compressed without loss (FLAC)"),
                if (light) tr("Sans effet en Léger : pas de sons", "No effect when light: no sounds")
                else tr("Environ moitié moins lourd : ", "About half the size: ") + mb(snap.size(false, true)), flac) {
                prefs.edit().putBoolean("ex.flac", it).apply(); sh.refresh() }
            val size = snap.size(light, flac)
            if (size > Project.MAIL_MB * 1048576L)
                note(tr("≈ ${mb(size)} : par mail, la limite est souvent de 20 à 25 Mo. Au-delà, choisis « Léger », les sons compressés, ou passe par Drive.",
                    "≈ ${mb(size)}: by mail the limit is often 20 to 25 MB. Beyond that, pick \"Light\", compressed sounds, or go through Drive."))
            else note(tr("≈ ${mb(size)} (estimation)", "≈ ${mb(size)} (estimate)"))
            group()
            action(tr("Enregistrer sous…", "Save as…"), tr("Un dossier, une carte SD, Drive", "A folder, an SD card, Drive")) {
                sh.close(); exportTo.launch(Project.clean(snap.name) + if (zip) ".zip" else Project.EXT)
            }
            action(tr("Envoyer…", "Send…"), tr("Mail, WhatsApp, Signal, Messages…", "Mail, WhatsApp, Signal, Messages…")) {
                sh.close(); shareProject(snap, light, zip, flac)
            }
            note(tr("Le destinataire l'ouvre avec FM1 Mix (bandeau du haut, page 2 › Ouvrir › Autre fichier). Un firmware du catalogue se retélécharge ; un firmware importé voyage dans le projet.",
                "The recipient opens it with FM1 Mix (top bar, page 2 › Open › Another file). A catalogue firmware is downloaded again; an imported one travels in the project."))
        }
    }

    /** Envoyer: the project written in the app's cache, handed to the app chosen (read-only, through the FileProvider). */
    private fun shareProject(snap: Project.Snapshot, light: Boolean, zip: Boolean, flac: Boolean) {
        notify(tr("Préparation…", "Preparing…"))
        saver.execute {
            val r = runCatching {
                val dir = File(cacheDir, "export").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
                val f = File(dir, Project.clean(snap.name) + if (zip) ".zip" else Project.EXT)
                f.outputStream().use { Project.write(it, snap, light, flac) }
                f
            }
            ui.post {
                r.onFailure { notify(tr("Envoi impossible : ", "Cannot send: ") + (it.message ?: it.toString()), long = true) }
                r.onSuccess { f ->
                    val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.export", f)
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = if (zip) "application/zip" else "application/octet-stream"
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        putExtra(android.content.Intent.EXTRA_SUBJECT, "FM1 Mix · " + snap.name)
                        putExtra(android.content.Intent.EXTRA_TEXT, tr("Projet FM1 Mix « ${snap.name} » (${mb(f.length())}). À ouvrir avec FM1 Mix.",
                            "FM1 Mix project \"${snap.name}\" (${mb(f.length())}). To open with FM1 Mix."))
                        clipData = android.content.ClipData.newRawUri("", uri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    runCatching { startActivity(android.content.Intent.createChooser(send, tr("Envoyer le projet", "Send the project"))) }
                        .onFailure { notify(tr("Aucune application pour l'envoyer", "No app to send it"), long = true) }
                }
            }
        }
    }

    /** the projects in Documents/Fm1mix projects, and any other file */
    private fun Sheet.Page.projectsPage(sh: Sheet) {
        val list = Project.list(this@MainActivity)
        val fmt = java.text.SimpleDateFormat("d MMM yyyy, HH:mm", java.util.Locale.getDefault())
        if (list.isEmpty()) note(tr("Aucun projet dans Documents/${Project.FOLDER} pour l'instant.", "No project in Documents/${Project.FOLDER} yet."))
        else {
            group(tr("Dans Documents/${Project.FOLDER}", "In Documents/${Project.FOLDER}"))
            for ((n, uri, t) in list) nav(n, null, fmt.format(java.util.Date(t))) { sh.close(); openProject(uri) }
        }
        group()
        nav(tr("Autre fichier…", "Another file…"), null, tr("Un projet venu d'ailleurs (.fm1mix)", "A project from elsewhere (.fm1mix)")) {
            sh.close(); pickProject.launch(arrayOf("application/octet-stream", "application/zip", "*/*"))
        }
    }

    /** A project file: read (off the screen's thread), then, once agreed, the firmware, its memory, the mixer and the loops. */
    private fun openProject(uri: android.net.Uri) {
        val dir = File(filesDir, "loops")
        val tag = "proj-" + System.currentTimeMillis()
        saver.execute {
            val r = runCatching { contentResolver.openInputStream(uri)!!.use { Project.read(it, dir, tag) } }
            ui.post {
                r.onFailure { notify(tr("Projet illisible : ", "Unreadable project: ") + (it.message ?: it.toString()), long = true) }
                r.onSuccess { p ->
                    val fw = p.json.optJSONObject("firmware")
                    val label = fw?.optString("label").orEmpty().ifEmpty { fw?.optString("id").orEmpty() }
                    val pname = p.json.optString("name")
                    val light = p.json.optBoolean("light")
                    AlertDialog.Builder(this)
                        .setTitle(tr("Ouvrir « $pname » ?", "Open \"$pname\"?"))
                        .setMessage(tr("$label repart avec la mémoire et les réglages du projet, ainsi que le mixeur, les effets, les motions et les quatre boucles. " +
                            "La mémoire actuelle de ce firmware est gardée en copie dans l'app.",
                            "$label starts again with the project's memory and settings, as do the mixer, the effects, the motions and the four loops. " +
                            "This firmware's current memory is kept as a copy in the app.") +
                            (if (light) tr("\n\nProjet léger : les boucles reviennent sans leurs sons (noms et réglages gardés).",
                                "\n\nLight project: the loops come back without their sounds (names and settings kept).") else "") +
                            (if (projDirty()) tr("\n\nLe projet en cours a des changements non enregistrés.", "\n\nThe current project has unsaved changes.") else ""))
                        .setPositiveButton(tr("Ouvrir", "Open")) { _, _ -> applyProject(p, tag, uri) }
                        .setNegativeButton(tr("Annuler", "Cancel")) { _, _ -> p.loops.values.forEach { it.delete() } }
                        .show()
                }
            }
        }
    }

    private fun projDirty() = prefs.contains("proj.fp") && prefs.getInt("proj.fp", 0) != fingerprint()

    private fun applyProject(p: Project.Read, tag: String, uri: android.net.Uri) {
        val fwo = p.json.optJSONObject("firmware") ?: return
        val fw = fwo.optString("id")
        if (fw.isEmpty()) return
        powerOff()
        // the firmware's package, when it was imported and is not on this phone
        if (fw.startsWith("file:") && p.pkg != null) {
            val f = File(File(filesDir, "firmware").apply { mkdirs() }, fw.removePrefix("file:"))
            if (!f.exists()) runCatching { f.writeBytes(p.pkg) }
        }
        // its memory: the project's (the one there kept aside first)
        val st = stateFile(fw)
        if (st.exists()) runCatching { st.copyTo(File(st.parentFile, st.name + ".avant-projet"), overwrite = true) }
        if (p.state != null) writeState(st, p.state) else st.delete()
        val e = prefs.edit()
        fwo.optJSONArray("prefs")?.let { a -> for (k in 0 until a.length()) a.optJSONObject(k)?.let { o -> putPref(e, o.optString("k") + "@" + fw, o) } }
        p.json.optJSONArray("mix")?.let { a -> for (k in 0 until a.length()) a.optJSONObject(k)?.let { o -> putPref(e, o.optString("k"), o) } }
        // each track's effect (since version 2; an older project leaves them as they are)
        p.json.optJSONArray("fx")?.let { a ->
            for (k in prefs.all.keys) if (k.startsWith("fx.")) e.remove(k)
            for (k in 0 until a.length()) a.optJSONObject(k)?.let { o -> putPref(e, o.optString("k"), o) }
        }
        e.putString("firmware", fw).putBoolean("power", true).apply()
        firmware = fw
        // the set-up it was made with: its names and roles (the machine reads the roles when it starts, below)
        Sources.decode(p.json.optString("setup", ""))?.let { useSetup(it, null) }
        loadFirmwarePrefs()
        loadMixPrefs()
        applyGains()
        applyMix()
        syncMixer()
        // the scenes (none in an older project: the ones being worked on stay)
        Edition.projectLoad(this, p.json)
        // the loops
        val loops = p.json.optJSONArray("loops")
        for (i in 0 until 4) {
            val o = loops?.optJSONObject(i)
            val empty = o == null || o.optBoolean("empty")
            loopBank.fromJson(i, o, if (empty) null else p.loops[i])
        }
        // the sequencer (none in a project before 0.89: the pads as they are stay)
        p.json.optJSONObject("pads")?.let { bankPads.fromJson(it, p.pads) }
        // (the sounds of earlier projects no slot plays any more)
        File(filesDir, "loops").listFiles()?.forEach { f ->
            if (f.name.startsWith("proj-") && !f.name.startsWith(tag) && loopBank.slots.none { it.uri == android.net.Uri.fromFile(f).toString() }
                && android.net.Uri.fromFile(f).toString() !in bankPads.uris()) f.delete()
        }
        if (p.json.has("fx")) { loadEffects(); FxState.views.forEach { it.invalidate() } }
        if (p.json.has("motion")) Motion.fromJson(p.json.optJSONObject("motion"))
        if (p.json.has("faders")) chooseFaders(p.json.optString("faders")) else applyLinkedFaders()
        chooseController(p.json.optJSONObject("controller"))
        status.text = firmwareName()
        powerOn()
        // the project open is this one; what it is settles once its loops are loaded
        projectSaved(p.json.optString("name"), uri, fingerprint())
        projSettleUntil = System.currentTimeMillis() + 4000
        ui.postDelayed({ watchProject() }, 500)
        notify(tr("Projet ouvert : ", "Project open: ") + p.json.optString("name"), long = true)
    }

    // ------------------------------------------------------------------ recording

    /** under the recorder's wave */
    private fun recSources(): String = Recorder.listOf(recorder.sources).let { l ->
        if (l == listOf(Recorder.SRC_MIX)) tr("Le mix", "The mix") else l.joinToString(" + ") { Recorder.sourceName(it) } }

    private fun recInfo() = recSources() + " · " + recFormat()

    /** the recorder's three pastilles: the sources taken, the files' format, the web radio (only while that function is on) */
    private fun recPastilles(): List<RecorderView.Pastille> {
        val l = ArrayList<RecorderView.Pastille>()
        val src = Recorder.listOf(recorder.sources)
        l += RecorderView.Pastille(0, tr("SOURCES", "SOURCES"), if (src == listOf(Recorder.SRC_MIX)) tr("le mix", "the mix") else src.joinToString(" + ") { Recorder.sourceName(it) }, src != listOf(Recorder.SRC_MIX))
        l += RecorderView.Pastille(3, tr("DÉPART", "START"), recTriggerName(prefs.getInt("recTrig", 0)), prefs.getInt("recTrig", 0) != 0)
        l += RecorderView.Pastille(1, tr("FICHIERS", "FILES"), recFormat())
        if (ifOn("radio")) {
            val playing = radio.state == RadioPlayer.PLAYING
            val name = prefs.getString("radioName", null)
            l += RecorderView.Pastille(2, "RADIO", when {
                radio.state == RadioPlayer.CONNECTING -> tr("connexion…", "connecting…")
                name == null -> tr("choisir", "choose")
                playing -> "$name ▶"
                else -> name }, playing, if (playing) 0xFF5FCF80.toInt() else 0)
        }
        return l
    }

    private fun refreshRecChips() {
        if (!::recView.isInitialized) return
        recView.pastilles = recPastilles()
        recView.info = recInfo()
        recView.waitText = recWaitText()
    }

    /** what starts an armed recording, in a word (the pastille's second line) */
    private fun recTriggerName(m: Int) = when (m) {
        1 -> tr("la mesure", "the bar"); 2 -> tr("note du mix", "mix note"); 3 -> tr("note émulé", "emulated note")
        4 -> tr("note FM-1", "FM-1 note"); 5 -> tr("note boucles", "loops note"); 6 -> tr("note radio", "radio note")
        7 -> if (recorder.micExternal) tr("micro branché", "plugged mic") else tr("micro tél.", "phone mic")
        else -> tr("auto", "auto")
    }

    /** the recorder's microphone: the phone's own (false) or a plugged one (true), kept */
    private fun setMicExternal(ext: Boolean) {
        recorder.micExternal = ext
        Recorder.micName = if (ext) tr("micro branché", "plugged mic") else tr("micro du téléphone", "phone mic")
        prefs.edit().putBoolean("recMicExt", ext).apply()
    }

    private fun micGranted() = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** the microphone is wanted (a source, or the armed start): its permission asked if not given yet */
    private fun needMic() {
        if (micGranted()) return
        notify(tr("Le micro a besoin de l'autorisation d'enregistrer : accepte-la, puis relance ●.", "The microphone needs the permission to record: accept it, then tap ● again."), long = true)
        askMic.launch(Manifest.permission.RECORD_AUDIO)
    }

    /** what an armed recording waits for, as a sentence (the recorder's screen and the message when arming) */
    private fun recWaitText(m: Int = prefs.getInt("recTrig", 0)) = when (m) {
        1 -> tr("Armé : j'attends la prochaine mesure", "Armed: waiting for the next bar")
        2 -> tr("Armé : j'attends une note du mix", "Armed: waiting for a note of the mix")
        3 -> tr("Armé : j'attends une note de l'émulé", "Armed: waiting for a note of the emulated FM-1")
        4 -> tr("Armé : j'attends une note du FM-1", "Armed: waiting for a note of the FM-1")
        5 -> tr("Armé : j'attends une note des boucles", "Armed: waiting for a note of the loops")
        6 -> tr("Armé : j'attends une note de la radio", "Armed: waiting for a note of the radio")
        7 -> tr("Armé : j'attends un son du ${Recorder.micName}", "Armed: waiting for a sound from the ${Recorder.micName}")
        else -> tr("Armé : j'attends la mesure ou la première note du mix", "Armed: waiting for the bar or the mix's first note")
    }

    /** the page of what starts an armed recording */
    private fun Sheet.Page.recTriggerPage() {
        val now = prefs.getInt("recTrig", 0)
        group(tr("Quand l'enregistrement armé démarre", "When an armed recording starts"))
        val l = arrayListOf(
            Triple(0, tr("Automatique", "Automatic"), tr("La mesure si une horloge ou une boucle joue, sinon la première note du mix", "The bar if a clock or a loop plays, else the mix's first note")),
            Triple(1, tr("La mesure", "The bar"), tr("Attend la prochaine mesure, quand une horloge ou une boucle bouge", "Waits for the next bar, once a clock or a loop moves")),
            Triple(2, tr("Une note du mix", "A note of the mix"), tr("Dès que le mix sonne", "As soon as the mix sounds")),
            Triple(3, tr("Une note de l'émulé", "A note of the emulated FM-1"), tr("Dès que l'émulé sonne, le reste n'y change rien", "As soon as the emulated one sounds, whatever the rest does")),
            Triple(4, tr("Une note du FM-1", "A note of the FM-1"), tr("Dès que le FM-1 branché sonne", "As soon as the plugged FM-1 sounds")),
            Triple(5, tr("Une note des boucles", "A note of the loops"), tr("Dès qu'une boucle joue", "As soon as a loop plays")))
        if (ifOn("radio")) l += Triple(6, tr("Une note de la radio", "A note of the radio"), tr("Dès que la radio web sonne", "As soon as the web radio sounds"))
        l += Triple(7, tr("Un son du micro", "A sound from the microphone"), tr("Dès que le ${Recorder.micName} entend quelque chose (choisi dans SOURCES ; lu seulement pendant l'enregistrement)", "As soon as the ${Recorder.micName} hears something (chosen in SOURCES; read only during the recording)"))
        for ((m, t, sub) in l) choice(t, sub, now == m) {
            prefs.edit().putInt("recTrig", m).apply(); Native.recTrigger(m)
            if (m == 7) needMic()
        }
        note(tr("Ne sert que si l'enregistrement est armé (●). La note est lue avant le volume du mixeur.", "Only when the recording is armed (●). The note is read before the mixer's volume."))
    }

    /** a pastille of the recorder: its sheet (the sources and the format are not changed while a take runs) */
    private fun recPastille(id: Int) {
        if (id != 2 && recorder.recording) { notify(tr("Pas pendant un enregistrement : arrête-le d'abord.", "Not during a recording: stop it first.")); return }
        val sh = Sheet(this).onClose { sheet = null; refreshRecChips() }
        sheet = sh
        when (id) {
            0 -> sh.show(tr("Sources enregistrées", "Recorded sources")) { recContentPage() }
            1 -> sh.show(tr("Fichiers déposés", "Files written")) {
                recFormatPage()
                note(tr("Les fichiers vont dans Musique/${Recorder.FOLDER}.", "The files go to Music/${Recorder.FOLDER}."))
            }
            3 -> sh.show(tr("Départ de l'enregistrement", "Recording start")) { recTriggerPage() }
            else -> sh.show(tr("Radio web", "Web radio")) { radioPage() }
        }
    }

    /** a fader of the mixer page: the emulated FM-1 (its firmware's), the real one, the master */
    private fun setVolume(s: Int, v: Int) {
        when (s) {
            0 -> { gEmuPct = v; applyGains(); fwPut("gEmu", v) }
            1 -> { gExtPct = v; applyGains(); prefs.edit().putInt("gExt", v).apply() }
            3 -> { loopPct = v; applyGains(); prefs.edit().putInt("gLoop", v).apply() }
            4 -> { prefs.edit().putInt("radioVol", v).apply(); radio.volume(v); syncMixer() }
            else -> { masterPct = v; prefs.edit().putInt("master", v).apply(); applyMix() }
        }
    }

    private fun noteNames() = prefs.getInt("noteNames", PanelView.NOTES_C)

    /** the knobs' speed, this firmware's: quarter detents per detent turned (engine.rs KNOB_SPEED_Q) */
    private fun knobQ() = fwInt("knobQ", 4)
    private fun knobAll() = fwInt("knobAll", 1) == 1        // (on unless unticked: 0.29.4)
    private fun applyKnobSpeed() = Native.setKnobSpeed(knobQ(), knobAll())
    /** effects: how a released pad comes back to rest: 0 as each effect says, 1 at once, 2 slowly */
    private fun fxReturn() = prefs.getInt("fxReturn", 0)
    private fun fxReturnName() = when (fxReturn()) { 1 -> tr("Tout de suite", "At once"); 2 -> tr("Lent", "Slow"); else -> tr("Selon l'effet", "As each effect says") }

    private fun Sheet.Page.fxReturnPage() {
        val sh = sheet
        group(tr("Quand on lève le doigt", "When the finger lifts"))
        for ((k, pair) in listOf(
            0 to (tr("Selon l'effet", "As each effect says") to tr("Chaque effet a son temps de retour", "Each effect has its own time back")),
            1 to (tr("Tout de suite", "At once") to tr("Les réglages reviennent à l'origine sans glisser", "The settings jump back to rest")),
            2 to (tr("Lent", "Slow") to tr("Trois fois plus long que le temps de l'effet", "Three times the effect's own time")))) {
            choice(pair.first, pair.second, fxReturn() == k) {
                prefs.edit().putInt("fxReturn", k).apply(); Native.fxReturnMode(k); sh?.refresh() }
        }
        note(tr("Ne change pas les effets que HOLD garde, ni ceux qui se figent (Texture, Tape stop).", "Does not change the effects HOLD keeps, nor those that freeze (Texture, Tape stop)."))
    }

    private fun knobSpeedName() = (KNOB_SPEEDS.firstOrNull { it.first == knobQ() }?.second ?: "1×") +
        if (knobAll()) tr(" · tous les encodeurs", " · every encoder") else ""

    /** settings: how far a knob goes for a detent turned, on the screen and on the FM-1's panel */
    private fun Sheet.Page.knobSpeedPage() {
        group(tr("KNOB 1 à 4", "KNOB 1 to 4"))
        for ((q, name) in KNOB_SPEEDS) choice(name, when (q) {
            1 -> tr("Un cran tous les quatre : réglages fins", "One detent every four: fine settings")
            2 -> tr("Un cran tous les deux : contre les sauts", "One detent every two: against jumps")
            4 -> tr("Comme tourné", "As turned")
            else -> tr("Deux crans par cran : grands balayages", "Two detents per detent: wide sweeps")
        }, knobQ() == q) { fwPut("knobQ", q); applyKnobSpeed(); sheet?.refresh() }
        group(tr("Les autres", "The others"))
        toggle(tr("Aussi SELECT, ALGO et PRESET", "SELECT, ALGO and PRESET too"),
            tr("Sinon ils restent comme tournés (les menus ne sautent pas de ligne)", "Otherwise they stay as turned (menus skip no line)"),
            knobAll()) { fwPut("knobAll", if (it) 1 else 0); applyKnobSpeed() }
        note(tr("Vaut pour les potards de l'écran et pour ceux du FM-1 en PANEL MIDI. Gardé pour chaque firmware : " +
                "certains accélèrent quand on tourne vite, d'autres non.",
            "Applies to the screen's knobs and to the FM-1's in PANEL MIDI. Kept for each firmware: some speed up when " +
                "turned fast, others don't."))
    }

    /** OCT- or OCT+ went to the emulated FM-1: the keys' names follow (its firmware's range is unknown: ±4 kept) */
    private fun moveOctave(d: Int) {
        octave = (octave + d).coerceIn(-4, 4)
        fwPut("oct", octave)
        showOctave()
        // 0.87.2: the chords panel follows (when linked): its octave moves by the same step, within its ±2
        if (!octSyncing && chordOctLink() && ::chordsView.isInitialized) {
            val n = (chordState.oct + d).coerceIn(-2, 2)
            if (n != chordState.oct) { chordState.oct = n; saveChords(); chordsView.invalidate() }
        }
    }

    private var octSyncing = false
    private fun chordOctLink() = prefs.getBoolean("chordOctLink", true)

    /** 0.87.2: the chords panel's octave moved by [d]: the emulated FM-1's OCT- / OCT+ are pressed the same number of times */
    private fun chordOctToEmu(d: Int) {
        if (d == 0 || !chordOctLink() || !running) return
        val id = if (d < 0) 0 else 1
        for (i in 0 until kotlin.math.abs(d)) {
            ui.postDelayed({
                Native.key(id, true)
                octSyncing = true; moveOctave(if (d < 0) -1 else 1); octSyncing = false
            }, i * 160L)
            ui.postDelayed({ Native.key(id, false) }, i * 160L + 70L)
        }
    }

    private fun showOctave() {
        keysPanel.octave = octave
        panel.octave = octave
    }

    /** settings: what the keys show, and the octave the app thinks the emulated keyboard is at */
    private fun Sheet.Page.keyboardPage() {
        group(tr("Notes sur les touches", "Notes on the keys"))
        for (i in NOTE_NAMES.indices) choice(NOTE_NAMES[i], NOTE_SUBS[i], noteNames() == i) {
            prefs.edit().putInt("noteNames", i).apply()
            keysPanel.noteNames = i
            sheet?.refresh()
        }
        group(tr("Octave", "Octave"))
        slider(tr("Octave du clavier", "Keyboard octave"), octave, -4, 4, { tr("do grave : ", "low C: ") + PanelView.noteName(60 + 12 * it) }) {
            octave = it; fwPut("oct", it); showOctave()
        }
        note(tr("Les noms suivent OCT - et OCT +, touchés à l'écran ou sur le FM-1 (PANEL MIDI). Si le firmware change ", "The names follow OCT - and OCT +, pressed on the screen or on the FM-1 (PANEL MIDI). If the firmware changes ") +
            tr("d'octave autrement (un menu, un preset), recale-la ici. Gardée pour chaque firmware.", "octave another way (a menu, a preset), set it again here. Kept for each firmware."))
    }

    /** the volumes as they sound: a strip turned off is silent, its fader kept */
    private fun applyGains() {
        audio.gEmu = if (muted[0]) 0f else gEmuPct / 100f
        audio.gExt = if (muted[1]) 0f else gExtPct / 100f
        Native.loopGain(if (muted[3]) 0f else loopPct / 100f)
    }

    /** a strip of the mixer turned on or off */
    private fun setMuted(s: Int, off: Boolean) {
        muted[s] = off
        when (s) {
            0 -> fwPut("muteEmu", if (off) 1 else 0)
            1 -> prefs.edit().putBoolean("muteExt", off).apply()
            2 -> prefs.edit().putBoolean("muteMaster", off).apply()
            4 -> { prefs.edit().putBoolean("muteRadio", off).apply(); radio.mute = off; radio.volume(prefs.getInt("radioVol", 80)) }
            else -> prefs.edit().putBoolean("muteLoop", off).apply()
        }
        applyGains(); applyMix()
    }

    /** the mixer page as the settings are (they change from the menu too) */
    private fun syncMixer() {
        if (!::mixView.isInitialized) return
        mixView.radioOn = false          // 0.66.0: no radio strip in the mixer (its volume is in Settings › Web radio)
        mixView.set(intArrayOf(gEmuPct, gExtPct, masterPct, loopPct, prefs.getInt("radioVol", 80)), eqDb, muted)
    }

    private fun showRec() {
        if (::recView.isInitialized) {
            val ph = recorder.phase()
            recView.setRecording(ph == 2 || ph == 3)
            recView.armed = ph == 1
            refreshRecChips()
        }
        if (recorder.recording && recorder.phase() == 1) {      // armed: waiting for the bar or the first note
            recBtn.text = "…"
            recBtn.textSize = recSize
            recBtn.typeface = Typeface.DEFAULT_BOLD
            recBtn.setTextColor(AMBER)
            recBtn.background = pill(0, AMBER, dp(21))
        } else if (recorder.recording) {
            val t = recorder.seconds()
            val lost = recorder.dropped()
            recBtn.text = if (t < 600) "%d:%02d".format(t / 60, t % 60) else "${t / 60}'"
            recBtn.textSize = recSize * 0.62f
            recBtn.typeface = Typeface.DEFAULT_BOLD
            recBtn.setTextColor(Color.WHITE)
            recBtn.background = pill(if (lost > 0) 0xFFB8860B.toInt() else 0xFFE5534B.toInt(), 0, dp(21))
        } else {
            recBtn.text = "●"
            recBtn.textSize = recSize
            recBtn.typeface = Typeface.DEFAULT
            recBtn.setTextColor(0xFFE5534B.toInt())
            recBtn.background = pill(0, 0xFF4A4B50.toInt(), dp(21))
        }
    }

    /** The general stop: the loops, the effects' motions and a recording in progress (the take is kept: its name is asked). */
    private fun stopEverything() {
        Native.loopStopAll()
        Motion.stopAll()
        if (Native.appRunning()) Native.appTransport(false)
        if (::loopsView.isInitialized) loopsView.invalidate()
        if (recorder.recording) toggleRecord()
        notify(tr("Tout est arrêté", "Everything stopped"))
    }

    private fun toggleRecord() {
        if (!ifOn("rec")) { notify(tr("L'enregistreur est retiré (Réglages › Mon interface)", "The recorder is turned off (Settings › My interface)")); return }
        if (!recorder.recording) {
            if (!running) { notify(tr("Allume d'abord la machine (⏻)", "Turn the machine on first (⏻)")); return }
            recorder.micTrigger = prefs.getInt("recTrig", 0) == 7
            if ((recorder.sources and Recorder.SRC_MIC != 0 || recorder.micTrigger || recorder.voiceGain > 0f) && !micGranted()) { needMic(); return }
            val err = recorder.start()
            if (err.isNotEmpty()) notify(tr("Enregistrement impossible : $err", "Cannot record: $err"), long = true)
            else notify(
                recWaitText() + (if (recorder.bars > 0) tr(" · ${recorder.bars} mesure(s)", " · ${recorder.bars} bar(s)") else "") +
                    (if (recorder.micError.isNotEmpty()) " · " + recorder.micError else ""), long = recorder.micError.isNotEmpty())
            showRec()
            return
        }
        if (recorder.phase() == 1) {                 // a second tap while armed: cancelled, nothing was recorded
            recorder.stop()
            recorder.discard()
            notify(tr("Armement annulé", "Arming cancelled"))
            showRec()
            return
        }
        val err = recorder.stop()
        showRec()
        val field = EditText(this).apply {
            setText(recorder.defaultName); setSelectAllOnFocus(true); isSingleLine = true
        }
        val fams = SoundBank.Family.values()
        val famBox = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, fams.map { it.label })
            setSelection(lastFamily().ordinal)
            contentDescription = tr("Famille du son", "Sound family")
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            addView(field)
            addView(TextView(this@MainActivity).apply { text = tr("Famille", "Family"); setPadding(0, dp(12), 0, 0) })
            addView(famBox)
        }
        fun fam() = fams[famBox.selectedItemPosition.coerceIn(0, fams.size - 1)]
        // 0.86: a lighter copy at once, into Export (the choice is remembered)
        val exOpts = listOf<AudioExport.Option?>(null) + AudioExport.OPTIONS
        val exBox = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                exOpts.map { it?.title ?: tr("Pas d'export", "No export") })
            setSelection(prefs.getInt("ex.rec", 0).coerceIn(0, exOpts.size - 1))
            contentDescription = tr("Exporter aussi", "Also export")
        }
        val delBox = CheckBox(this).apply {
            text = tr("Supprimer le WAV après l'export", "Delete the WAV after the export")
            isChecked = prefs.getBoolean("ex.delWav", false)
            visibility = if (exBox.selectedItemPosition > 0) View.VISIBLE else View.GONE
        }
        exBox.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { delBox.visibility = if (pos > 0) View.VISIBLE else View.GONE }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        // 0.87.2: several tracks: tick the ones to keep (all by default); one kept = the name as typed
        val labels = recorder.trackLabels
        val trackBoxes = labels.map { l -> CheckBox(this).apply { text = l; isChecked = true } }
        if (labels.size > 1) {
            box.addView(TextView(this).apply { text = tr("Pistes à garder", "Tracks to keep"); setPadding(0, dp(12), 0, 0) })
            trackBoxes.forEach { box.addView(it) }
        }
        fun keepSet(): Set<Int>? = if (labels.size > 1) trackBoxes.withIndex().filter { it.value.isChecked }.map { it.index }.toSet() else null
        box.addView(TextView(this).apply { text = tr("Exporter aussi (dossier Export)", "Also export (Export folder)"); setPadding(0, dp(12), 0, 0) })
        box.addView(exBox)
        box.addView(delBox)
        /** after the take is kept: the export chosen, on the files just written */
        fun exportKept() {
            val o = exOpts[exBox.selectedItemPosition.coerceIn(0, exOpts.size - 1)]
            prefs.edit().putInt("ex.rec", exBox.selectedItemPosition).putBoolean("ex.delWav", delBox.isChecked).apply()
            if (o == null) return
            val items = recorder.lastKept.mapNotNull { u -> SoundBank.where(this, u)?.let { Triple(u, it.first, it.second) } }
            if (items.isNotEmpty()) exportFiles(items, o, delBox.isChecked) { fmLoad() }
        }
        AlertDialog.Builder(this)
            .setTitle(if (err.isEmpty()) tr("Nom de l'enregistrement", "Recording name") else tr("Enregistrement interrompu ($err)", "Recording interrupted ($err)"))
            .setMessage(Recorder.listOf(recorder.sources).let { l -> if (l.size > 1) tr("${l.size} pistes : ", "${l.size} tracks: ") + l.joinToString(", ") { "« nom - ${Recorder.sourceName(it)} »" } + tr(". Une seule gardée : le nom tel que tu l'écris.", ". Only one kept: the name as you type it.") else null })
            .setView(box)
            .setPositiveButton(tr("Enregistrer", "Record")) { _, _ ->
                notify(tr("Enregistré : ", "Saved: ") + keepTake(field.text.toString(), fam(), keepSet()), long = true)
                recView.hasTake = true
                exportKept()
            }
            .setNeutralButton(tr("Enregistrer et découper", "Save and slice")) { _, _ ->
                keepTake(field.text.toString(), fam(), keepSet())
                recView.hasTake = true
                exportKept()
                openSlicer(recorder.lastKept.firstOrNull())
            }
            .setNegativeButton(tr("Supprimer", "Remove")) { _, _ ->
                if (labels.size <= 1) recorder.discard()
                else {   // several tracks: which ones really go (none ticked by default); the name and family typed are kept for those left
                    val name = field.text.toString(); val f = fam()
                    val boxes = labels.map { l -> CheckBox(this).apply { text = l; isChecked = false } }
                    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); boxes.forEach { addView(it) } }
                    AlertDialog.Builder(this).setTitle(tr("Quelles pistes garder ?", "Which tracks to keep?")).setView(col)
                        .setPositiveButton(tr("Garder la sélection", "Keep the selection")) { _, _ ->
                            val keep = boxes.withIndex().filter { it.value.isChecked }.map { it.index }.toSet()
                            if (keep.isEmpty()) recorder.discard()
                            else { notify(tr("Enregistré : ", "Saved: ") + keepTake(name, f, keep), long = true); recView.hasTake = true }
                        }
                        .setNegativeButton(tr("Tout supprimer", "Delete all")) { _, _ -> recorder.discard() }
                        .setCancelable(false).show()
                }
            }
            .setOnCancelListener { keepTake(recorder.defaultName, fam()); recView.hasTake = true }
            .show()
        field.requestFocus()
    }

    /** the family the last recording was filed under (the next one starts there) */
    private fun lastFamily(): SoundBank.Family =
        SoundBank.byFolder(prefs.getString("bankFamName", null)) ?: SoundBank.Family.OTHER

    /** keep the take in [fam]'s folder of the sound bank, with its tempo and bars noted */
    private fun keepTake(name: String, fam: SoundBank.Family, only: Set<Int>? = null): String {
        val bars = recorder.bars
        val where = recorder.keep(name, fam, only)
        prefs.edit().putString("bankFamName", fam.folder).apply()
        for (u in recorder.lastKept) SoundBank.where(this, u)?.let { SoundBank.remember(this, it.second, it.first, loopBank.tempo, bars) }
        return where
    }

    /** 0.88.1: is there a newer version on the releases' page; [manual]: said even when there is none, and even for a skipped one */
    private fun checkUpdate(manual: Boolean) {
        if (Updates.repo().isEmpty()) return
        if (!manual && (!Updates.enabled(this) || System.currentTimeMillis() - prefs.getLong("updLast", 0L) < 6 * 3600_000L)) return
        Thread {
            val info = runCatching { Updates.fetch() }.getOrNull()
            ui.post {
                if (isFinishing) return@post
                if (info != null) prefs.edit().putLong("updLast", System.currentTimeMillis()).apply()
                when {
                    info == null -> if (manual) notify(tr("Impossible de lire la page des versions (réseau ?)", "Could not read the releases page (network?)"), true)
                    Updates.newer(info.version, APP_VERSION) -> if (manual || prefs.getString("updSkip", null) != info.version) showUpdate(info)
                    manual -> notify(tr("À jour : v$APP_VERSION", "Up to date: v$APP_VERSION"), true)
                }
            }
        }.start()
    }

    private fun showUpdate(i: Updates.Info) {
        AlertDialog.Builder(this)
            .setTitle(tr("Nouvelle version ${i.version}", "New version ${i.version}"))
            .setMessage(tr("Tu as la ${APP_VERSION}.\n\n", "You have ${APP_VERSION}.\n\n") + i.notes.replace("\r", "").let { if (it.length > 700) it.take(700) + "…" else it })
            .setPositiveButton(tr("Télécharger", "Download")) { _, _ -> open(Updates.apkUrl()) }
            .setNeutralButton(tr("Plus tard", "Later"), null)
            .setNegativeButton(tr("Ignorer cette version", "Skip this version")) { _, _ -> prefs.edit().putString("updSkip", i.version).apply() }
            .show()
    }

    /** The slicer, on [uri] (a recording) or with its list of recordings. */
    private fun openSlicer(uri: android.net.Uri?) {
        val i = android.content.Intent(this, SlicerActivity::class.java)
        if (uri != null) i.putExtra(SlicerActivity.EXTRA_URI, uri.toString())
        startActivity(i)
    }

    // ------------------------------------------------------------------ menus (bottom sheets: Sheet.kt)

    private fun open(url: String) {
        runCatching { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
    }

    private fun kb(n: Long) = if (n >= 1 shl 20) "%.1f Mo".format(n / 1048576.0) else "${(n + 1023) / 1024} Ko"

    private val KIND_FR = mapOf("synth" to tr("Synthés", "Synths"), "drums" to tr("Batteries", "Drums"), "groovebox" to "Grooveboxes", "sampler" to tr("Échantillonneurs", "Samplers"),
        "game" to tr("Jeux", "Games"), "tool" to tr("Outils", "Tools"), "sequencer" to tr("Séquenceurs", "Sequencers"), "fx" to tr("Effets", "Effects"), "chords" to tr("Accords", "Chords"))
    private fun kindName(k: String) = KIND_FR[k] ?: k.replaceFirstChar { it.uppercase() }

    // the catalogue's list, rebuilt without rebuilding its page (the search field keeps the keyboard)
    private var catalogList: LinearLayout? = null
    private var catalogQuery = ""
    private var catalogFilter = ""            // "": all; "~installed": on the phone; else a kind
    private val thumbs by lazy { Thumbs(File(cacheDir, "hubthumbs")) }
    private var catalogAuthor = ""            // 0.85: "": every author; else only this one's
    /** 0.85: the list's order: "name", "author", "kind", "recent", "phone", "size", "light" */
    private var catalogSort: String
        get() = prefs.getString("catalogSort", "name") ?: "name"
        set(v) { prefs.edit().putString("catalogSort", v).apply() }
    private val SORTS = listOf("name" to tr("Nom", "Name"), "installs" to tr("Plus installés", "Most installed"),
        "trend" to tr("Tendance (7 jours)", "Trending (7 days)"), "stars" to tr("Étoiles GitHub", "GitHub stars"), "date" to tr("Plus récents", "Newest"),
        "recent" to tr("Lancés récemment", "Recently started"),
        "phone" to tr("Sur le téléphone d'abord", "On the phone first"), "author" to tr("Auteur", "Author"), "kind" to tr("Genre", "Kind"),
        "size" to tr("Plus légers", "Smallest"), "light" to tr("Moins gourmands (MHz)", "Least demanding (MHz)"))

    /** The firmware catalogue: search, filters, one row each (what it is, and what touching its button does). */
    private fun openCatalog() {
        val sh = Sheet(this).onClose { catalogList = null; sheet = null; fwm.closed() }
        sheet = sh
        sh.show("Firmwares") { catalogPage(sh) }
        if (System.currentTimeMillis() - store.updatedAt() > FirmwareStore.DAY_MS) refreshCatalog(false) { if (catalogList != null) renderCatalogList() }
    }

    /** the firmwares on the phone whose catalogue version is newer */
    private fun updatesCount(): Int { val inst = store.installed(); return cat().entries.count { e -> inst[e.id]?.let { it.version != e.version } == true } }

    private fun catalogPage(sh: Sheet) {
        val p = sh.page!!
        // the search field
        val search = EditText(this).apply {
            setText(catalogQuery); hint = tr("Rechercher : nom, auteur, style, licence", "Search: name, author, style, licence"); isSingleLine = true
            setTextColor(Color.WHITE); setHintTextColor(Sheet.DIM); textSize = 15f
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = pill(Sheet.CARD, 0, dp(14))
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(e: android.text.Editable?) { catalogQuery = e?.toString() ?: ""; renderCatalogList() }
                override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            })
        }
        p.raw(search)
        // the filters: all, on the phone, then the kinds (when the Hub's list was read)
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(10), 0, dp(4)) }
        // 0.85: the order, then the author (when one is chosen: its name, a tap takes it off)
        fun tool(label: String, on: Boolean, click: () -> Unit) = chips.addView(TextView(this).apply {
            text = label; textSize = 14f; setTextColor(if (on) Sheet.AMBER else Color.WHITE)
            setPadding(dp(14), dp(7), dp(14), dp(7))
            background = pill(0, if (on) Sheet.AMBER else 0xFF4A4B50.toInt(), dp(16))
            setOnClickListener { click() }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        tool("⇅ " + (SORTS.firstOrNull { it.first == catalogSort }?.second ?: SORTS[0].second), false) { pickSort(sh) }
        if (catalogAuthor.isNotEmpty()) tool(catalogAuthor + "  ✕", true) { catalogAuthor = ""; sh.refresh() }
        else tool(tr("Auteur ▾", "Author ▾"), false) { pickAuthor(sh) }
        val filters = listOf("" to tr("Tous", "All"), "~installed" to tr("Sur le téléphone", "On the phone"), "~update" to tr("À mettre à jour", "To update")) + FirmwareCatalog.kinds(cat()).map { it to kindName(it) }
        for ((key, label) in filters) {
            val on = key == catalogFilter
            chips.addView(TextView(this).apply {
                text = label; textSize = 14f; setTextColor(if (on) 0xFF1E1F22.toInt() else Color.WHITE)
                setPadding(dp(14), dp(7), dp(14), dp(7))
                background = pill(if (on) Sheet.AMBER else 0, if (on) 0 else 0xFF4A4B50.toInt(), dp(16))
                setOnClickListener { catalogFilter = key; sh.refresh() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(8) })
        }
        p.raw(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        // the list
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        catalogList = list
        p.raw(list)
        renderCatalogList()
        // the rest
        p.group(tr("Autres", "Others"))
        // (the files brought from outside are in the list above, with the ones downloaded)
        p.action(tr("Ajouter un fichier…", "Add a file…"), tr("un .fwsc : il reste dans Mes fichiers, au choix pour lancer ou flasher", "a .fwsc: it stays in My files, to run or flash")) { importFw.launch(arrayOf("*/*")) }
        p.action(tr("Mettre à jour la liste", "Update the list"), tr("lue ", "read ") + if (store.updatedAt() == 0L) tr("dans l'appli (copie livrée)", "in the app (copy shipped)") else
            java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(store.updatedAt()))) {
            notify(tr("Mise à jour…", "Updating…"))
            refreshCatalog(true) { msg -> notify(msg, long = true); if (sh.isShowing) sh.refresh() }
        }
        p.note(tr("Liste de fm1-emu (Joakim Eriksson) d'après The Firmware Hub (thefirmwarehub.com, zvenson) : les firmwares ", "fm1-emu's list (Joakim Eriksson) after The Firmware Hub (thefirmwarehub.com, zvenson): the firmwares ") +
            tr("que l'émulateur fait tourner. Chacun reste sous la licence de son auteur ; les paquets viennent du Hub ou de ", "the emulator runs. Each stays under its author's licence; packages come from the Hub or the ") +
            tr("l'auteur, téléchargés seulement quand tu en choisis un. ${kb(store.used())} sur le téléphone.", "author, downloaded only when you pick one. ${kb(store.used())} on the phone."))
    }

    /** the rows matching the search and the filter */
    private fun renderCatalogList() {
        val list = catalogList ?: return
        list.removeAllViews()
        val inst = store.installed()
        var rows = FirmwareCatalog.search(cat(), catalogQuery, catalogFilter.takeIf { it.isNotEmpty() && !it.startsWith("~") })
        if (catalogFilter == "~installed") rows = rows.filter { it.id in inst }
        if (catalogFilter == "~update") rows = rows.filter { e -> inst[e.id]?.let { it.version != e.version } == true }
        if (catalogAuthor.isNotEmpty()) rows = rows.filter { it.author.equals(catalogAuthor, true) }
        rows = sortCatalog(rows, inst)
        // (what was brought from outside is on the phone like the downloaded ones: shown under All and On the phone, found by the search)
        val mine = if (catalogAuthor.isEmpty() && (catalogFilter.isEmpty() || catalogFilter == "~installed")) importedFirmwares().filter { catalogQuery.isBlank() || it.name.contains(catalogQuery.trim(), true) } else emptyList()
        list.addView(TextView(this).apply {
            text = if (rows.isEmpty() && mine.isEmpty()) tr("Aucun firmware ne correspond.", "No firmware matches.") else "${rows.size + mine.size} firmware" + (if (rows.size + mine.size > 1) "s" else "")
            textSize = 12f; setTextColor(Sheet.DIM); setPadding(dp(8), dp(8), dp(8), dp(6))
        })
        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = pill(Sheet.CARD, 0, dp(16)); clipToOutline = true }
        for ((k, e) in rows.withIndex()) {
            if (k > 0) card.addView(View(this).apply { setBackgroundColor(Sheet.LINE) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { leftMargin = dp(16) })
            card.addView(firmwareRow(e, inst[e.id]))
        }
        for ((k, f) in mine.withIndex()) {
            if (rows.isNotEmpty() || k > 0) card.addView(View(this).apply { setBackgroundColor(Sheet.LINE) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1).apply { leftMargin = dp(16) })
            card.addView(importedRow(f))
        }
        if (rows.isNotEmpty() || mine.isNotEmpty()) list.addView(card)
    }

    /** a firmware file brought from outside: its name, where it is, and the pill to run it in the emulated FM-1 */
    private fun importedRow(f: File): View {
        val current = firmware == "file:${f.name}"
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(12), dp(12), dp(12))
            isClickable = true
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), null,
                android.graphics.drawable.ColorDrawable(Color.WHITE))
            setOnClickListener { sheet?.push(f.name.removeSuffix(".fwsc")) { importedPage(f) } }
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = f.name.removeSuffix(".fwsc"); textSize = 16f; setTextColor(if (current) Sheet.AMBER else Color.WHITE); typeface = Typeface.DEFAULT_BOLD
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        texts.addView(TextView(this).apply {
            text = tr("ton fichier", "your file") + " · ${kb(f.length())}"; textSize = 12f; setTextColor(Sheet.DIM)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val label = if (current && running) tr("En cours", "Running") else tr("Lancer", "Start")
        row.addView(TextView(this).apply {
            text = label; textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0)
            setTextColor(if (current && running) Sheet.GREEN else 0xFF1E1F22.toInt())
            background = pill(if (current && running) 0 else Sheet.AMBER, if (current && running) Sheet.GREEN else 0, dp(18))
            setOnClickListener { if (current && (running || booting)) sheet?.close() else selectFirmware("file:${f.name}") }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { leftMargin = dp(10) })
        row.addView(moreButton { importedMenu(f) }, LinearLayout.LayoutParams(dp(32), dp(36)).apply { leftMargin = dp(2) })
        return row
    }

    /** a firmware file brought from outside: run it, flash it, take it off the phone */
    private fun importedPage(f: File) {
        val p = sheet!!.page!!
        p.group()
        p.action(tr("Lancer dans l'émulé", "Run in the emulated FM-1"), tag = TAG_RESTART) { selectFirmware("file:${f.name}") }
        p.action(tr("Flasher sur le FM-1…", "Flash to the FM-1…"), tr("l'étape 1 du gestionnaire, ce fichier déjà choisi", "step 1 of the manager, this file already picked")) {
            val b = runCatching { f.readBytes() }.getOrNull()
            if (b == null) notify(tr("Fichier illisible", "Unreadable file"), long = true) else fwm.flashFile(sheet!!, f.name.removeSuffix(".fwsc"), b)
        }
        p.info(tr("Fichier", "File"), f.name)
        p.info(tr("Taille", "Size"), kb(f.length()))
        p.info(tr("Aussi gardé dans", "Also kept in"), "Documents/FM1 Mix/Firmwares/Importes")
        p.group()
        p.action(tr("Retirer du téléphone", "Remove from the phone"), tr("la copie du dossier Documents reste", "the copy in the Documents folder stays"), danger = true) {
            if (firmware == "file:${f.name}") notify(tr("C'est le firmware en cours : choisis-en un autre d'abord", "It is the running firmware: pick another first"), long = true)
            else { f.delete(); sheet?.pop(); if (catalogList != null) renderCatalogList() }
        }
    }

    /** a firmware: name and version, author, licence and kind, what it does; its button: run, install, update, bring */
    private fun firmwareRow(e: FirmwareCatalog.Entry, inst: FirmwareStore.Installed?): View {
        val current = firmware == "cat:${e.id}"
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(16), dp(12), dp(12), dp(12))
            isClickable = true
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x33FFFFFF), null,
                android.graphics.drawable.ColorDrawable(Color.WHITE))
            setOnClickListener { sheet?.push(e.name) { firmwarePage(e) } }
        }
        // 0.85: the Hub's little picture (34 dp: three quarters of the Hub's own)
        row.addView(ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER; background = pill(0xFF16171A.toInt(), 0, dp(6)); clipToOutline = true
            contentDescription = e.name
            thumbs.load(this, e.hub ?: e.id)
        }, LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(12); gravity = Gravity.TOP })
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(TextView(this).apply {
            text = android.text.SpannableStringBuilder(e.name).apply {
                val st = length
                append("  ${e.version}")
                setSpan(android.text.style.ForegroundColorSpan(Sheet.DIM), st, length, 0)
                setSpan(android.text.style.RelativeSizeSpan(0.8f), st, length, 0)
            }
            textSize = 16f; setTextColor(if (current) Sheet.AMBER else Color.WHITE); typeface = Typeface.DEFAULT_BOLD
        })
        texts.addView(TextView(this).apply {
            text = listOfNotNull(e.author.takeIf { it.isNotEmpty() }, e.license.substringBefore(" ("), e.kind?.let { kindName(it) },
                e.stats?.installs?.let { "↓ " + count(it) }).joinToString(" · ")
            textSize = 12f; setTextColor(Sheet.DIM); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        })
        if (e.about.isNotEmpty()) texts.addView(TextView(this).apply {
            text = e.about; textSize = 13f; setTextColor(0xFFC8C6C0.toInt()); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(3), 0, 0)
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(firmwareButton(e, inst, current), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)).apply { leftMargin = dp(10) })
        if (inst != null && !e.byo) row.addView(moreButton { firmwareMenu(e) }, LinearLayout.LayoutParams(dp(32), dp(36)).apply { leftMargin = dp(2) })
        return row
    }

    /** the one thing to do with a firmware, as a pill */
    private fun firmwareButton(e: FirmwareCatalog.Entry, inst: FirmwareStore.Installed?, current: Boolean): TextView {
        val busy = downloading == e.id
        val (label, filled) = when {
            busy -> (if (downloadPct >= 0) "$downloadPct %" else "…") to false
            current && running -> tr("En cours", "Running") to false
            e.byo -> tr("Ton fichier", "Your file") to false
            inst != null && inst.version != e.version -> tr("Mettre à jour", "Update") to true
            inst != null -> tr("Lancer", "Start") to true
            else -> (tr("Installer", "Install") + (e.size?.let { " · ${kb(it)}" } ?: "")) to false
        }
        return TextView(this).apply {
            text = label; textSize = 13f; gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0)
            setTextColor(if (filled) 0xFF1E1F22.toInt() else if (current && running) Sheet.GREEN else Color.WHITE)
            background = pill(if (filled) Sheet.AMBER else 0, if (filled) 0 else if (current && running) Sheet.GREEN else 0xFF55565C.toInt(), dp(18))
            setOnClickListener { runFirmware(e) }
        }
    }

    /** install it if needed (or update it), then run it; with a backup of it in the bank, which version first */
    private fun runFirmware(e: FirmwareCatalog.Entry) {
        if (e.byo) { sheet?.push(e.name) { firmwarePage(e) }; return }
        if (downloading != null) return
        if (firmware == "cat:${e.id}" && (running || booting) && store.isCurrent(e)) { sheet?.close(); return }
        val sh = sheet
        if (sh != null && runCatching { fwm.askEmulated(sh, e, stateFile("cat:${e.id}").exists()) { runFirmwarePlain(e) } }.getOrDefault(false)) return
        runFirmwarePlain(e)
    }

    private fun runFirmwarePlain(e: FirmwareCatalog.Entry) {
        if (downloading != null) return
        if (firmware == "cat:${e.id}" && (running || booting) && store.isCurrent(e)) { sheet?.close(); return }   // (already the one)
        if (store.isCurrent(e)) { selectFirmware("cat:${e.id}"); return }
        fetch(e) { err ->
            if (err != null) notify("${e.name} : $err", long = true) else selectFirmware("cat:${e.id}")
        }
    }

    /** 0.85: 19065 → "19 065" (fr) or "19,065" (en) */
    private fun count(n: Int) = java.text.NumberFormat.getIntegerInstance(if (tr("fr", "en") == "fr") java.util.Locale.FRANCE else java.util.Locale.US).format(n)

    /** 0.85: the small ⋮ at the end of a row (what else can be done with it: a mini panel) */
    private fun moreButton(click: () -> Unit) = TextView(this).apply {
        text = "⋮"; textSize = 20f; gravity = Gravity.CENTER; setTextColor(Sheet.DIM)
        contentDescription = tr("Plus", "More"); setOnClickListener { click() }
    }

    /** 0.85: the rows in the order chosen ([catalogSort]); the default firmware (none to download) stays last */
    private fun sortCatalog(rows: List<FirmwareCatalog.Entry>, inst: Map<String, FirmwareStore.Installed>): List<FirmwareCatalog.Entry> {
        val name = compareBy<FirmwareCatalog.Entry>({ it.byo }, { it.name.lowercase() })
        return when (catalogSort) {
            "installs" -> rows.sortedWith(compareByDescending<FirmwareCatalog.Entry> { it.stats?.installs ?: -1 }.then(name))
            "trend" -> rows.sortedWith(compareByDescending<FirmwareCatalog.Entry> { it.stats?.installs7 ?: -1 }.then(name))
            "stars" -> rows.sortedWith(compareByDescending<FirmwareCatalog.Entry> { it.stats?.stars ?: -1 }.then(name))
            "date" -> rows.sortedWith(compareByDescending<FirmwareCatalog.Entry> { it.stats?.date ?: "" }.then(name))
            "recent" -> rows.sortedWith(compareByDescending<FirmwareCatalog.Entry> { prefs.getLong("fwUsed:cat:${it.id}", 0L) }.then(name))
            "phone" -> rows.sortedWith(compareBy<FirmwareCatalog.Entry> { if (it.id in inst) 0 else 1 }.then(name))
            "author" -> rows.sortedWith(compareBy<FirmwareCatalog.Entry>({ it.author.ifEmpty { "~" }.lowercase() }).then(name))
            "kind" -> rows.sortedWith(compareBy<FirmwareCatalog.Entry>({ it.kind?.let { k -> kindName(k).lowercase() } ?: "~" }).then(name))
            "size" -> rows.sortedWith(compareBy<FirmwareCatalog.Entry>({ it.size ?: Long.MAX_VALUE }).then(name))
            "light" -> rows.sortedWith(compareBy<FirmwareCatalog.Entry>({ it.minMhz ?: Int.MAX_VALUE }).then(name))
            else -> rows.sortedWith(name)
        }
    }

    /** 0.85: the order of the list, in a mini panel */
    private fun pickSort(sh: Sheet) {
        val q = QuickPanel(this)
        q.show(tr("Trier la liste", "Sort the list")) {
            for (pair in SORTS.chunked(2)) row(null, *pair.map { (k, label) -> QuickPanel.Chip(label, k == catalogSort) { catalogSort = k; q.close(); sh.refresh() } }.toTypedArray())
            note(tr("« Moins gourmands » : la plus petite horloge à laquelle fm1-emu l'a vu tourner ; utile sur un téléphone modeste.",
                "\"Least demanding\": the lowest clock fm1-emu saw it run at; handy on a modest phone.") +
                tr(" Installations, étoiles et dates : la liste du Hub (Mettre à jour la liste pour les rafraîchir).", " Installs, stars and dates: the Hub's list (Update the list to refresh them)."))
        }
    }

    /** 0.85: one author's firmwares only: the authors, most firmwares first */
    private fun pickAuthor(sh: Sheet) {
        val by = cat().entries.filter { it.author.isNotEmpty() }.groupBy { it.author }.entries.sortedWith(compareBy({ -it.value.size }, { it.key.lowercase() }))
        val q = QuickPanel(this)
        q.show(tr("Filtrer par auteur", "Filter by author")) {
            for (part in by.chunked(3)) row(null, *part.map { (a, l) -> QuickPanel.Chip("$a · ${l.size}") { catalogAuthor = a; q.close(); sh.refresh() } }.toTypedArray())
        }
    }

    /** 0.85: the ⋮ of a firmware on the phone: start it, flash it, its page, its memory, take it off the phone */
    private fun firmwareMenu(e: FirmwareCatalog.Entry) {
        val inst = store.installed(e.id) ?: return
        val fw = "cat:${e.id}"
        val q = QuickPanel(this)
        q.show(e.name + if (e.version.isNotEmpty()) "  ${e.version}" else "") {
            tiles(null,
                QuickPanel.Tile("play", tr("Lancer", "Start"), false) { q.close(); runFirmware(e) },
                QuickPanel.Tile("link", tr("Flasher", "Flash"), false) { q.close(); sheet?.let { fwm.flash(it, e) } },
                QuickPanel.Tile("sheet", tr("Fiche", "Page"), false) { q.close(); sheet?.push(e.name) { firmwarePage(e) } })
            val mem = stateFile(fw).exists()
            row(tr("Sur le téléphone · ${kb(inst.file.length())}", "On the phone · ${kb(inst.file.length())}"),
                *listOfNotNull(
                    if (mem) QuickPanel.Chip(tr("Effacer sa mémoire", "Erase its memory"), danger = true) { q.close(); forgetState(fw) } else null,
                    QuickPanel.Chip(tr("Supprimer", "Remove"), danger = true) { q.close(); removeFirmware(e, inst) }).toTypedArray())
            if (firmware == fw && (running || booting)) note(tr("Il tourne : pour le supprimer, lance d'abord un autre firmware.", "It is running: to remove it, start another firmware first."))
        }
    }

    /** 0.85: take a downloaded firmware off the phone, after a word (its memory and the bank's copy stay) */
    private fun removeFirmware(e: FirmwareCatalog.Entry, inst: FirmwareStore.Installed) {
        if (firmware == "cat:${e.id}" && (running || booting)) { notify(tr("Il tourne : lance d'abord un autre firmware", "It is running: start another firmware first"), long = true); return }
        AlertDialog.Builder(this)
            .setTitle(tr("Supprimer ${e.name} du téléphone ?", "Remove ${e.name} from the phone?"))
            .setMessage(tr("Libère ${kb(inst.file.length())}. Sa mémoire (sons, réglages) reste : elle revient s'il est réinstallé. Un toucher sur Installer le télécharge à nouveau.",
                "Frees ${kb(inst.file.length())}. Its memory (sounds, settings) stays: it comes back if it is installed again. A tap on Install downloads it again."))
            .setPositiveButton(tr("Supprimer", "Remove")) { _, _ ->
                store.delete(e.id)
                notify(tr("${e.name} supprimé du téléphone", "${e.name} removed from the phone"))
                if (catalogList != null) renderCatalogList()
            }
            .setNegativeButton(tr("Annuler", "Cancel"), null)
            .show()
    }

    /** 0.85: the ⋮ of a file brought from outside */
    private fun importedMenu(f: File) {
        val fw = "file:${f.name}"
        val q = QuickPanel(this)
        q.show(f.name.removeSuffix(".fwsc")) {
            tiles(null,
                QuickPanel.Tile("play", tr("Lancer", "Start"), false) { q.close(); selectFirmware(fw) },
                QuickPanel.Tile("link", tr("Flasher", "Flash"), false) {
                    q.close()
                    val b = runCatching { f.readBytes() }.getOrNull()
                    if (b == null) notify(tr("Fichier illisible", "Unreadable file"), long = true) else sheet?.let { fwm.flashFile(it, f.name.removeSuffix(".fwsc"), b) }
                },
                QuickPanel.Tile("sheet", tr("Fiche", "Page"), false) { q.close(); sheet?.push(f.name.removeSuffix(".fwsc")) { importedPage(f) } })
            row(tr("Sur le téléphone · ${kb(f.length())}", "On the phone · ${kb(f.length())}"),
                *listOfNotNull(
                    if (stateFile(fw).exists()) QuickPanel.Chip(tr("Effacer sa mémoire", "Erase its memory"), danger = true) { q.close(); forgetState(fw) } else null,
                    QuickPanel.Chip(tr("Supprimer", "Remove"), danger = true) {
                        q.close()
                        if (firmware == fw && (running || booting)) notify(tr("Il tourne : lance d'abord un autre firmware", "It is running: start another firmware first"), long = true)
                        else AlertDialog.Builder(this@MainActivity)
                            .setTitle(tr("Supprimer ${f.name.removeSuffix(".fwsc")} du téléphone ?", "Remove ${f.name.removeSuffix(".fwsc")} from the phone?"))
                            .setMessage(tr("La copie dans Documents/FM1 Mix/Firmwares/Importes reste.", "The copy in Documents/FM1 Mix/Firmwares/Importes stays."))
                            .setPositiveButton(tr("Supprimer", "Remove")) { _, _ -> f.delete(); if (catalogList != null) renderCatalogList() }
                            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
                    }).toTypedArray())
        }
    }

    /** a firmware's page: what it is, where it comes from, what can be done with it */
    private fun firmwarePage(e: FirmwareCatalog.Entry) {
        val p = sheet!!.page!!
        val inst = store.installed(e.id)
        if (e.about.isNotEmpty()) { p.group(); p.text(e.about) }
        p.group()
        when {
            e.byo -> {
                p.action(tr("Télécharger le fichier chez ${e.author}", "Download the file from ${e.author}"), tr("puis l'importer ici", "then import it here")) { e.download?.let { open(it) } }
                p.action(tr("Importer le fichier .fwsc…", "Import the .fwsc file…")) { importFw.launch(arrayOf("*/*")) }
            }
            firmware == "cat:${e.id}" && running -> p.info(tr("État", "Status"), tr("en cours", "running"))
            inst != null && inst.version == e.version -> p.action(tr("Lancer", "Start"), tag = TAG_RESTART) { runFirmware(e) }
            inst != null -> p.action(tr("Mettre à jour vers ${e.version} et lancer", "Update to ${e.version} and start"), tr("sur le téléphone : ${inst.version}", "on the phone: ${inst.version}"), tag = TAG_RESTART) { runFirmware(e) }
            else -> p.action(tr("Installer et lancer", "Install and start"), e.size?.let { kb(it) }, tag = TAG_RESTART) { runFirmware(e) }
        }
        if (!e.byo && e.pkg != null) {
            p.group(tr("FM-1 branché", "Plugged FM-1"))
            p.nav(tr("Flasher sur le FM-1…", "Flash onto the FM-1…"), null, tr("le même parcours que le gestionnaire, avec ce firmware déjà choisi", "the manager's own steps, with this firmware already chosen")) { sheet?.let { fwm.flash(it, e) } }
        }
        p.group(tr("Informations", "Information"))
        p.info("Version", e.version.ifEmpty { "—" })
        if (e.author.isNotEmpty()) {
            val n = cat().entries.count { it.author.equals(e.author, true) }
            p.nav(tr("Auteur", "Author"), e.author, if (n > 1) tr("ses $n firmwares dans la liste", "their $n firmwares in the list") else null) {
                catalogAuthor = e.author; catalogQuery = ""; catalogFilter = ""; sheet?.pop() }
        } else p.info(tr("Auteur", "Author"), "—")
        p.info("Licence", e.license)
        e.stats?.let { st ->
            st.installs?.let { p.info(tr("Installations", "Installs"), count(it) + (st.installs7?.let { w -> tr(" · $w cette semaine", " · $w this week") } ?: "")) }
            st.stars?.let { p.info(tr("Étoiles GitHub", "GitHub stars"), count(it)) }
            st.date?.let { p.info(tr("Publié le", "Released"), it.split("-").reversed().joinToString("/")) }
        }
        e.kind?.let { p.info(tr("Genre", "Kind"), kindName(it)) }
        e.minMhz?.let { p.info(tr("Horloge minimale", "Minimum clock"), tr("$it MHz (mesurée par fm1-emu)", "$it MHz (measured by fm1-emu)")) }
        e.size?.let { p.info(tr("Taille", "Size"), kb(it)) }
        p.info(tr("Vérification", "Check"), if (e.sha256 != null) tr("SHA-256 du Hub", "Hub's SHA-256") else tr("aucune empreinte publiée", "no checksum published"))
        if (e.repo != null || e.hubPage != null || e.installer != null) {
            p.group(tr("Liens", "Links"))
            e.repo?.let { r -> p.nav(tr("Code source", "Source code"), r.removePrefix("https://").removePrefix("github.com/")) { open(r) } }
            e.hubPage?.let { h -> p.nav(tr("Sur The Firmware Hub", "On The Firmware Hub")) { open(h) } }
            e.installer?.let { i -> p.nav(tr("L'installer sur le FM-1", "Install it on the FM-1"), tr("page de l'auteur", "author's page")) { open(i) } }
        }
        if (stateFile("cat:${e.id}").exists()) {
            p.group(tr("Mémoire", "Memory"))
            p.info(tr("Sauvegardé", "Saved"), kb(stateFile("cat:${e.id}").length()) + tr(" · revient à chaque lancement", " · comes back at each start"))
            p.action(tr("Effacer sa mémoire", "Erase its memory"), tr("Ses sons et réglages enregistrés : il repart comme neuf", "Its saved sounds and settings: it starts again as new"), danger = true) { forgetState("cat:${e.id}") }
        }
        if (inst != null) {
            p.group()
            p.action(tr("Supprimer du téléphone", "Remove from the phone"), kb(inst.file.length()), danger = true) {
                if (firmware == "cat:${e.id}" && (running || booting)) {
                    notify(tr("Il tourne : choisis-en d'abord un autre", "It is running: pick another one first"))
                } else { store.delete(e.id); sheet?.refresh() }
            }
        }
    }

    // ---- settings

    private fun outName() = if (outTarget == AudioIo.OUT_FM1) tr("Sur le FM-1", "On the FM-1") else tr("Sur le téléphone", "On the phone")
    private val MIDI_MODES = listOf(
        Triple(tr("Horloge seulement", "Clock only"), tr("Start, stop et horloge : le FM-1 (LOOM-8) mène le tempo", "Start, stop and clock: the FM-1 (LOOM-8) leads the tempo"), 0),
        Triple(tr("Tout vers l'entrée MIDI", "Everything to the MIDI input"), tr("Chaque message va à l'entrée MIDI du firmware émulé", "Each message goes to the emulated firmware's MIDI input"), 1),
        Triple(tr("Piloter le panneau", "Play the panel"), tr("Un profil change notes et CC en touches, boutons et encodeurs", "A profile turns notes and CCs into keys, buttons and encoders"), 2))
    private fun recFormat() = tr("${if (recorder.bits == 32) "32 bits flottant" else "${recorder.bits} bits"} · ", "${if (recorder.bits == 32) "32-bit float" else "${recorder.bits}-bit"} · ") +
        tr("${if (recorder.rate == 44100) "44,1" else "48"} kHz · ${if (recorder.channels == 2) "stéréo" else "mono"}", "${if (recorder.rate == 44100) "44.1" else "48"} kHz · ${if (recorder.channels == 2) "stereo" else "mono"}")
    private fun clockName() = if (mhz == MHZ_AUTO) "Auto · ${clockFor(firmware)} MHz" else "$mhz MHz"

    /**
     * 0.82: the settings icon opens a small tab under it, not a page: one line per category, straight to its page (the
     * whole settings menu behind it, the back arrow goes there); "Tout ouvrir" is the whole menu. A tap outside closes it.
     * 0.87: one column, "Ma session" first.
     */
    private fun settingsShortcuts(anchor: View) {
        val pad = dp(10)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply { setColor(0xFF1E1F22.toInt()); cornerRadius = dp(16).toFloat(); setStroke(dp(1), 0xFF3A3B40.toInt()) }
            elevation = dp(12).toFloat()
        }
        var pop: android.widget.PopupWindow? = null
        fun go(f: () -> Unit) { pop?.dismiss(); f() }
        fun page(t: String, build: Sheet.Page.() -> Unit) = go { openSettings(); sheet?.push(t, build) }
        val items: List<Pair<String, () -> Unit>> = listOf(
            tr("Ma session", "My session") to { page(tr("Ma session", "My session")) { migrateSessionProfiles(); interfacePage() } },
            tr("Firmware", "Firmware") to { page(tr("Firmware", "Firmware")) { firmwareRootPage(sheet!!) } },
            tr("Flasher", "Flash") to { go { openSettings(); sheet?.let { fwm.open(it) } } },
            tr("Projets, sons", "Projects, sounds") to { page(tr("Projets et sons", "Projects and sounds")) { projectsSoundsPage(sheet!!) } },
            tr("Banque", "Bank") to { go { openSettings(); fmLoad(); bankQuery = ""; sheet?.let { sh -> sh.push(tr("Banque de sons", "Sound bank")) { bankPage(sh) } } } },
            tr("Son, mixage", "Sound, mix") to { page(tr("Son et mixage", "Sound and mix")) { outputPage(); mixerPage() } },
            tr("Enregistreur", "Recorder") to { page(tr("Enregistreur", "Recorder")) { recorderPage() } },
            "MIDI" to { page(tr("Contrôleurs MIDI", "MIDI controllers")) { midiPage() } },
            tr("Tempo", "Tempo") to { page(tr("Tempo et sources", "Tempo and sources")) { tempoSourcesPage() } },
            tr("Écran de jeu", "Screen") to { page(tr("Écran de jeu", "Playing screen")) { screenPage() } },
            tr("Astuces", "Tips") to { page(tr("Astuces", "Tips")) { tipsPage() } },
            tr("Atelier", "Workshop") to { page(tr("Atelier", "Workshop")) { workshopPage() } },
            tr("À propos", "About") to { page(tr("À propos", "About")) { aboutPage() } },
            tr("Tout ouvrir", "Everything") to { go { openSettings() } },
        )
        for ((k, it) in items.withIndex()) {
            val last = k == items.size - 1
            box.addView(TextView(this).apply {
                text = it.first; textSize = 15f; gravity = Gravity.CENTER_VERTICAL; maxLines = 1
                setPadding(dp(14), 0, dp(14), 0)
                setTextColor(if (last) 0xFF14161A.toInt() else 0xFFE9E6DF.toInt())
                background = GradientDrawable().apply { cornerRadius = dp(10).toFloat(); setColor(if (last) AMBER else 0xFF2A2B2F.toInt()) }
                setOnClickListener { _ -> it.second() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)).apply { if (k > 0) topMargin = dp(5) })
        }
        // (a column: as tall as the screen allows, then it scrolls)
        val w = minOf(resources.displayMetrics.widthPixels - dp(16), dp(210))
        val maxH = resources.displayMetrics.heightPixels - dp(120)
        val scroller = android.widget.ScrollView(this).apply { addView(box); isVerticalScrollBarEnabled = false }
        pop = android.widget.PopupWindow(scroller, w, ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            height = ViewGroup.LayoutParams.WRAP_CONTENT
            isOutsideTouchable = true
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            elevation = dp(12).toFloat()
            showAsDropDown(anchor, -w + anchor.width, dp(4))
        }
        box.post { if (scroller.height > maxH) pop?.update(w, maxH) }
    }

    private fun openSettings(midiOnly: Boolean = false) {
        val sh = Sheet(this).onClose { sheet = null; catalogList = null; fwm.closed(); midi.learner = null; teaching = null }
        sheet = sh
        if (midiOnly) { sh.show("MIDI") { midiPage() }; return }
        migrateSessionProfiles()
        sh.show(tr("Réglages", "Settings")) {
            // 0.83: the audit: four groups, nine entries; each subject on one page
            group(tr("Machine", "Machine"))
            val upd = updatesCount()
            nav(tr("Firmware", "Firmware"), firmwareLabel(firmware).lowercase().replaceFirstChar { it.uppercase() },
                if (upd > 0) tr("$upd mise${if (upd > 1) "s" else ""} à jour disponible${if (upd > 1) "s" else ""}", "$upd update${if (upd > 1) "s" else ""} available")
                else tr("Firmware de l'émulé, flasher le FM-1", "The emulated FM-1's firmware, flashing the FM-1")) { sh.push(tr("Firmware", "Firmware")) { firmwareRootPage(sh) } }
            nav(tr("Projets et sons", "Projects and sounds"), projShown(), tr("Projets, banque de sons, fichiers audio, réinstaller", "Projects, sound bank, audio files, reinstalling")) {
                sh.push(tr("Projets et sons", "Projects and sounds")) { projectsSoundsPage(sh) } }
            group(tr("Son", "Sound"))
            nav(tr("Son et mixage", "Sound and mix"), outName(), tr("Où va le son, volumes, balances, EQ, alignement, limiteur", "Where the sound goes, volumes, balances, EQ, alignment, limiter")) {
                sh.push(tr("Son et mixage", "Sound and mix")) { outputPage(); mixerPage() } }
            nav(tr("Enregistreur", "Recorder"), recSources(), recFormat()) { sh.push(tr("Enregistreur", "Recorder")) { recorderPage() } }
            group(tr("Jeu", "Play"))
            nav(tr("Tempo et sources", "Tempo and sources"), masterName(), tr("Qui mène, horloges, sources et set-up, radio web", "Who leads, clocks, sources and set-up, web radio"), tag = TAG_MAYBE) {
                sh.push(tr("Tempo et sources", "Tempo and sources")) { tempoSourcesPage() } }
            nav(tr("MIDI et contrôleurs", "MIDI and controllers"), if (panelRemote.state == true) tr("PANEL", "PANEL") else MIDI_MODES[midiMode].first) { sh.push(tr("MIDI et contrôleurs", "MIDI and controllers")) { midiPage() } }
            nav(tr("Écran de jeu", "Playing screen"), null, tr("Panneaux, piano, pads, faders, accords, effets du pad, touches et potards", "Panels, piano, pads, faders, chords, pad effects, keys and knobs")) {
                sh.push(tr("Écran de jeu", "Playing screen")) { screenPage() } }
            group(tr("Session", "Session"))
            nav(tr("Ma session", "My session"), prefs.getString("ifActive", null) ?: tr("tout activé", "everything on"),
                tr("Les fonctions que tu gardes, la latence, l'aide du processeur : avec ce que ça change", "The functions you keep, the delay, the CPU help: with what it changes")) {
                sh.push(tr("Ma session", "My session")) { interfacePage() } }
            nav(tr("Astuces", "Tips"), null, tr("Tous les gestes et raccourcis, et quelques « comment faire »", "Every gesture and shortcut, and a few \"how to\"")) {
                sh.push(tr("Astuces", "Tips")) { tipsPage() } }
            nav(tr("À propos", "About"), "v$APP_VERSION" + (if (Edition.SCENES) " · " + Edition.NAME else ""), tr("Licences ; l'Atelier : mesures et tests", "Licences; the workshop: measures and tests")) { sh.push(tr("À propos", "About")) { aboutPage() } }
            note(tr("Les pastilles disent quand un réglage agit : sans pastille, tout de suite.", "The pills say when a setting acts: no pill, at once."))
        }
    }

    private val TAG_RESTART get() = tr("↻ redémarre l'émulé", "↻ restarts the emulated FM-1")
    private val TAG_NEXT get() = tr("à la prochaine ouverture", "at the next opening")
    private val TAG_REC get() = tr("au prochain enregistrement", "at the next recording")
    private val TAG_MAYBE get() = tr("↻ peut redémarrer l'émulé", "↻ may restart the emulated FM-1")

    private fun Sheet.Page.projectsMenuPage(sh: Sheet) {
        group()
        nav(tr("Enregistrer", "Save"), projShown(),
            tr("Le firmware et sa mémoire, ses réglages, le mixeur, les effets, les motions et les boucles",
                "The firmware and its memory, its settings, the mixer, the effects, the motions and the loops")) { sh.close(); saveProjectNow() }
        nav(tr("Enregistrer sous un autre nom…", "Save under another name…")) { sh.close(); saveProjectDialog() }
        nav(tr("Ouvrir un projet…", "Open a project…")) { sh.push(tr("Ouvrir un projet", "Open a project")) { projectsPage(sh) } }
        nav(tr("Exporter…", "Export…"), null, tr("Enregistrer ailleurs ou envoyer (mail, messagerie)", "Save elsewhere or send (mail, messaging)")) { sh.close(); exportProject() }
        note(tr("Aussi dans le bandeau du haut : glisse-le vers la gauche.", "Also in the top bar: swipe it to the left."))
    }

    private fun Sheet.Page.recorderPage() {
        recContentPage()
        recFormatPage()
        note(tr("Bouton ● en haut ; fichiers dans Musique/${Recorder.FOLDER}.", "● button at the top; files in Music/${Recorder.FOLDER}."))
    }

    /** 0.84: the tips: the "how to" guides first, then every gesture by family (Tips.kt), read only */
    private fun Sheet.Page.tipsPage() {
        group(tr("Comment faire", "How to"))
        for (g in Tips.guides()) nav(g.name, null, g.sub) {
            sheet?.push(g.name) { group(); for ((k, w) in g.steps.withIndex()) add(Tips.step(this@MainActivity, k + 1, w)) } }
        group(tr("Gestes et raccourcis", "Gestures and shortcuts"))
        for (f in Tips.families()) nav(f.name, "${f.tips.size}", f.sub) {
            sheet?.push(f.name) { group(); for (t in f.tips) add(Tips.row(this@MainActivity, t)) } }
        note(tr("Les pictogrammes : un rond, toucher ; deux ronds, double appui ; l'arc, appui long (sa durée dessous) ; la flèche, glisser ; deux points, deux doigts. À droite, l'endroit de l'écran.",
            "The pictograms: a ring, tap; two rings, double tap; the arc, long press (its length below); the arrow, slide; two dots, two fingers. On the right, where on the screen."))
    }

    /** 0.83: the firmware: the emulated one's, flashing the plugged one, and its flash chip */
    private fun Sheet.Page.firmwareRootPage(sh: Sheet) {
        group()
        val upd = updatesCount()
        nav(tr("Firmware de l'émulé", "Emulated FM-1's firmware"), firmwareLabel(firmware).lowercase().replaceFirstChar { it.uppercase() },
            if (upd > 0) tr("$upd mise${if (upd > 1) "s" else ""} à jour disponible${if (upd > 1) "s" else ""}", "$upd update${if (upd > 1) "s" else ""} available") else null) { sh.push("Firmwares") { catalogPage(sh) } }
        nav(tr("Flasher le FM-1", "Flash the FM-1"), fwm.pluggedLabel(), tr("Choisir un firmware, sauvegarder, la banque, le secours", "Pick a firmware, back up, the bank, rescue")) { fwm.open(sh) }
        group(tr("Ton FM-1", "Your FM-1"))
        toggle(tr("Puce flash récente", "Recent flash chip"), tr("UC25HQ80, des FM-1 récents", "UC25HQ80, on recent FM-1s"), newChip, tag = TAG_RESTART) {
            newChip = it; prefs.edit().putBoolean("newChip", it).apply(); restart()
        }
    }

    /** 0.83: projects, the sounds (the bank first), and the files around a reinstall */
    private fun Sheet.Page.projectsSoundsPage(sh: Sheet) {
        projectsMenuPage(sh)
        filesPage(sh)
    }

    /** 0.83: the tempo and every clock (who leads, the plugged FM-1's Start/Stop), then the sources and the radio */
    private fun Sheet.Page.tempoSourcesPage() {
        val sh = sheet
        masterPage()
        group(tr("Horloge du FM-1 maître", "The clock master FM-1"))
        toggle(tr("Les boucles suivent Start/Stop", "The loops follow Start/Stop"),
            tr("Stop arrête les boucles qui jouent ; Start les relance toutes depuis leur début, sur le premier temps", "Stop stops the loops playing; Start starts them all again from their beginning, on the first beat"),
            prefs.getBoolean("loopFollow", true)) { prefs.edit().putBoolean("loopFollow", it).apply(); Native.loopFollow(it) }
        note(tr("Sauf quand l'émulé est le master (plus haut sur cette page), l'émulé reçoit l'horloge, Start et Stop du FM-1 branché, régularisés (l'heure d'arrivée de chaque top, remise sur le tempo) : règle son firmware sur l'horloge externe (clock in) pour qu'il suive.",
            "Unless the emulated FM-1 is the master (above on this page), it gets the plugged FM-1's clock, Start and Stop, evened out (each tick's arrival put back on the tempo): set its firmware to the external clock (clock in) for it to follow."))
        group(tr("Sources", "Sources"))
        nav(tr("Sources et set-up", "Sources and set-up"), tr("${setup.sources.size} sources", "${setup.sources.size} sources"), tr("Plusieurs FM-1, cibles, set-up", "Several FM-1s, targets, set-up")) {
            sh?.push(tr("Sources", "Sources")) { sourcesPage() } }
        if (ifOn("radio")) nav(tr("Radio web", "Web radio"), radioName(), tr("Une radio du monde comme source : on l'entend et on peut l'enregistrer", "A radio from anywhere as a source: heard with the rest, and recordable")) {
            sh?.push(tr("Radio web", "Web radio")) { radioPage() } }
    }

    /** 0.83: the playing screen: its panels, what is played at the bottom, the chords, the pad's effects, the keys and knobs */
    private fun Sheet.Page.screenPage() {
        screenGroups()
        keyboardPage()
        knobSpeedPage()
        if (ifOn("fx")) fxReturnPage()
    }

    /** 0.83: the workshop (in About): the emulator's speed by hand, the risky speed-up, the measures, the diagnostic */
    private fun Sheet.Page.workshopPage() {
        val sh = sheet
        group(tr("L'émulateur", "The emulator"))
        nav(tr("Vitesse de l'émulateur", "Emulator speed"), clockName(), tr("Le MHz du firmware émulé ; « Auto » apprend celui du téléphone", "The emulated firmware's MHz; \"Auto\" learns the phone's"), tag = TAG_RESTART) {
            sh?.push(tr("Vitesse de l'émulateur", "Emulator speed")) { clockPage() } }
        toggle(tr("Cœur 1 sur son propre fil", "Core 1 on its own thread"),
            tr("Plus de marge pour les firmwares gourmands. Si le son arrive en retard sur le jeu, coupe-le : quand ce fil prend du retard, l'app allonge sa file pour éviter les craquements (jusqu'à 40 ms de plus).",
                "More headroom for heavy firmwares. If the sound comes late after you play, turn it off: when this thread falls behind, the app lengthens its queue to avoid crackles (up to 40 ms more)."),
            prefs.getBoolean("core1Par", true)) {
            prefs.edit().putBoolean("core1Par", it).apply(); Native.setCore1Thread(it); sheet?.refresh()
        }
        group(tr("Mesures", "Measures"))
        nav(tr("Mesurer le coût des fonctions", "Measure what each function costs"), null,
            tr("Processeur et latence de chaque partie du son ; journal de test ; banc des effets", "CPU and latency of each part of the sound; test log; effects' bench")) {
            sh?.push(tr("Mesurer", "Measure")) { perfPage() } }
        nav(tr("Diagnostic audio USB", "USB audio diagnostic")) { sh?.push("Diagnostic") { diagnosticPage() } }
    }

    private fun balName(v: Int) = when { v < 0 -> tr("G ${-v}", "L ${-v}"); v > 0 -> tr("D $v", "R $v"); else -> tr("centre", "centre") }
    private fun mixSummary() = tr("émulé $gEmuPct % · FM-1 $gExtPct % · master $masterPct %", "emulated $gEmuPct % · FM-1 $gExtPct % · master $masterPct %")

    /** a balance near the centre is the centre (a finger can hardly land on 0) */
    private fun snap(v: Int) = if (kotlin.math.abs(v) < 5) 0 else v

    private fun applyMix() {
        Native.setMix(balEmuPct / 100f, balExtPct / 100f, if (muted[2]) 0f else masterPct / 100f)
        Native.setLoopBal(balLoopPct / 100f)
        // (strip 3: the loops' strip, the engine's source 3; strip 4: the web radio, its source 8)
        for (s in 0 until 4) Native.setEq(s, eqDb[3 * s].toFloat(), eqDb[3 * s + 1].toFloat(), eqDb[3 * s + 2].toFloat())
        Native.setEq(8, 0f, 0f, 0f)                    // (0.62.2: no EQ on the radio any more: the engine's stays flat)
        syncMixer()
    }

    /** the emulated FM-1's EQ (0..2) is the firmware's; the real FM-1's and the master's (3..8) the app's */
    private fun putEq(i: Int, v: Int) = if (i < 3) fwPut("eq$i", v) else prefs.edit().putInt("eq$i", v).apply()

    private fun dbName(v: Int) = if (v > 0) "+$v dB" else if (v < 0) "$v dB" else "0 dB"
    private fun eqSummary(s: Int) = if ((0 until 3).all { eqDb[3 * s + it] == 0 }) tr("plat", "flat")
        else (0 until 3).joinToString(" · ") { b -> listOf("G", "M", "A")[b] + " " + eqDb[3 * s + b].let { if (it > 0) "+$it" else "$it" } }

    /** One EQ: three bands, ±12 dB. */
    private fun Sheet.Page.eqPage(s: Int) {
        group()
        val names = listOf(tr("Grave (150 Hz, plateau)", "Low (150 Hz, shelf)"), tr("Médium (1 kHz, cloche)", "Mid (1 kHz, bell)"), tr("Aigu (6 kHz, plateau)", "High (6 kHz, shelf)"))
        for (b in 0 until 3) slider(names[b], eqDb[3 * s + b], -12, 12, { dbName(it) }) {
            eqDb[3 * s + b] = it; putEq(3 * s + b, it); applyMix()
        }
        action(tr("Remettre à plat", "Flatten")) {
            for (b in 0 until 3) { eqDb[3 * s + b] = 0; putEq(3 * s + b, 0) }
            applyMix(); sheet?.refresh()
        }
    }

    /** Volume and balance of each source, and the master: what plays, and the recording « Le mix ». */
    private fun Sheet.Page.mixerPage() {
        group(tr("FM-1 émulé", "Emulated FM-1"))
        slider("Volume", gEmuPct, 0, 150, { "$it %" }) { gEmuPct = it; applyGains(); fwPut("gEmu", it); syncMixer() }
        slider("Balance", balEmuPct, -100, 100, { balName(it) }) { balEmuPct = snap(it); fwPut("balEmu", balEmuPct); applyMix() }
        nav("EQ", eqSummary(0)) { sheet?.push(tr("EQ · FM-1 émulé", "EQ · emulated FM-1")) { eqPage(0) } }
        group(tr("FM-1 branché (USB)", "Plugged FM-1 (USB)"))
        slider("Volume", gExtPct, 0, 150, { "$it %" }) { gExtPct = it; applyGains(); prefs.edit().putInt("gExt", it).apply(); syncMixer() }
        slider("Balance", balExtPct, -100, 100, { balName(it) }) { balExtPct = snap(it); prefs.edit().putInt("balExt", it).apply(); applyMix() }
        nav("EQ", eqSummary(1)) { sheet?.push(tr("EQ · FM-1 branché", "EQ · plugged FM-1")) { eqPage(1) } }
        group(tr("Boucles", "Loops"))
        slider("Volume", loopPct, 0, 150, { "$it %" }) { loopPct = it; applyGains(); prefs.edit().putInt("gLoop", it).apply(); syncMixer() }
        slider("Balance", balLoopPct, -100, 100, { balName(it) }) { balLoopPct = snap(it); prefs.edit().putInt("balLoop", balLoopPct).apply(); applyMix() }
        nav(tr("EQ des boucles", "Loops' EQ"), eqSummary(3), tr("Sur toutes les boucles ensemble, après l'EQ de chacune", "On all the loops together, after each one's EQ")) {
            sheet?.push(tr("EQ · boucles", "EQ · loops")) { eqPage(3) } }
        group(tr("Sortie", "Output"))
        slider("Master", masterPct, 0, 150, { "$it %" }) { masterPct = it; prefs.edit().putInt("master", it).apply(); applyMix() }
        nav("EQ master", eqSummary(2)) { sheet?.push("EQ · master") { eqPage(2) } }
        action(tr("Tout remettre à zéro", "Reset everything")) {
            gEmuPct = 100; gExtPct = 100; balEmuPct = 0; balExtPct = 0; balLoopPct = 0; masterPct = 100; loopPct = 100
            applyGains()
            prefs.edit().putInt("gExt", 100).putInt("balExt", 0).putInt("balLoop", 0).putInt("master", 100).putInt("gLoop", 100).apply()
            fwPut("gEmu", 100); fwPut("balEmu", 0)
            for (i in 0 until 15) { eqDb[i] = 0; putEq(i, 0) }
            applyMix(); sheet?.refresh()
        }
        note(tr("Ordre : l'EQ de chaque FM-1, son volume et sa balance, puis le master et son EQ, puis le limiteur. ", "Order: each FM-1's EQ, its volume and balance, then the master and its EQ, then the limiter. ") +
            tr("Vaut pour ce qui sort et pour l'enregistrement « Le mix ». « Deux pistes » ", "Applies to what goes out and to the \"The mix\" recording. \"Two tracks\" ") +
            tr("garde les deux sons bruts, pour les retravailler. Balance : vers un côté, l'autre canal baisse ; ", "keeps both sounds raw, to rework them. Balance: towards one side, the other channel goes down; ") +
            tr("l'image stéréo de chaque FM-1 est gardée.", "each FM-1's stereo image is kept."))
    }

    private fun Sheet.Page.outputPage() {
        group()
        choice(tr("Sur le FM-1", "On the FM-1"), tr("Le téléphone lui envoie l'émulé ; le FM-1 mixe avec son propre son (si son firmware a une sortie USB)", "The phone sends it the emulated one; the FM-1 mixes it with its own sound (if its firmware has a USB output)"),
            outTarget == AudioIo.OUT_FM1) { setOut(AudioIo.OUT_FM1) }
        choice(tr("Sur le téléphone", "On the phone"), tr("Le mix complet : un casque branché (USB-C ou adaptateur) d'abord, puis le Bluetooth, sinon le haut-parleur", "The full mix: plugged headphones (USB-C or adapter) first, then Bluetooth, else the speaker"),
            outTarget == AudioIo.OUT_PHONE) { setOut(AudioIo.OUT_PHONE) }
        group(tr("Le son du FM-1", "The FM-1's sound"))
        toggle(tr("Lu par le pilote de l'app", "Read by the app's own driver"),
            tr("Sinon par Android : sur certains téléphones (Pixel 8a, Android 16), il sort craquant, métallique et étouffé. Si cela coupe la sortie vers le FM-1, l'app rend la main à Android d'elle-même",
                "Otherwise through Android: on some phones (Pixel 8a, Android 16) it comes out crackling, metallic and muffled. If it cuts the output to the FM-1, the app gives it back to Android by itself"),
            prefs.getBoolean("usbOwn", true)) { audio.ownDriver = it; prefs.edit().putBoolean("usbOwn", it).apply(); audio.restartCapture() }
        note(tr("Sur le téléphone, le FM-1 joue aussi son propre son : baisse son MASTER ; avec LOOM-8, Setup > USB audio sur « stereo » pour qu'il envoie quand même à plein niveau.", "On the phone, the FM-1 also plays its own sound: turn its MASTER down; with LOOM-8, Setup > USB audio on \"stereo\" so that it still sends at full level."))
        group(tr("Alignement et niveau", "Alignment and level"))
        slider(tr("Alignement des deux FM-1", "Aligning the two FM-1s"), offsetMs, -100, 100, { v ->
            when { v > 0 -> tr("FM-1 branché +$v ms", "plugged FM-1 +$v ms"); v < 0 -> tr("émulé +${-v} ms", "emulated +${-v} ms"); else -> "0 ms" } }) {
            offsetMs = it; prefs.edit().putInt("offsetMs", it).apply(); Native.setLatency(lowLatency, offsetMs)
        }
        toggle(tr("Limiteur", "Limiter"), tr("Le mix ne sature pas quand les deux sons sont forts (-1 dBFS) ; enregistrements en 16 et 24 bits compris", "The mix does not clip when both sounds are loud (-1 dBFS); 16 and 24-bit recordings included"), limiter) {
            limiter = it; prefs.edit().putBoolean("limiter", it).apply(); Native.setLimiter(it)
        }
        note(tr("Alignement : si l'un des deux sons arrive après l'autre, retarde celui qui est en avance. En Bluetooth, ", "Alignment: if one sound arrives after the other, delay the one that is early. Over Bluetooth, ") +
            tr("l'enceinte ajoute 150 à 300 ms à tout : un casque filaire (adaptateur ou hub USB-C) ou une enceinte LE Audio en ajoutent beaucoup moins.", "the speaker adds 150 to 300 ms to everything: wired headphones (adapter or USB-C hub) or an LE Audio speaker add much less."))
    }

    private fun setOut(t: Int) {
        outTarget = t
        prefs.edit().putInt("out", t).apply()
        audio.target = t
        audio.route()
        audio.restartCapture()
        fxOutput()
        showSwitches()
    }

    /** played on the FM-1, the real FM-1 does not go through the phone: its track's effect cannot take it then */
    private fun fxOutput() {
        FxState.fm1Out = outTarget == AudioIo.OUT_FM1
        FxState.sendAll()
    }

    /** The pad's effects (native/src/fx.rs, assets/fx_profiles.json), loaded once; each track's last choice back. */
    private fun loadEffects() {
        if (FxState.catalog == null) {
            val json = runCatching { assets.open("fx_profiles.json").use { it.readBytes().toString(Charsets.UTF_8) } }.getOrDefault("[]")
            val err = Native.fxLoad(json)
            if (err.isNotEmpty()) { status.text = tr("Effets : $err", "Effects: $err"); return }
            FxState.catalog = FxCatalog(json, Native.fxList())
        }
        val cat = FxState.catalog ?: return
        bankPads.applyAllFx()          // 0.92: the pads' own effects, now that the list is known
        // (before 0.28: one effect, sent to TOUT, ÉMU, FM-1 or the loops: it becomes that track's)
        if (!prefs.contains("fx.track") && prefs.contains("fxId")) {
            val t = when (prefs.getInt("fxTarget", 0)) { 1 -> 1; 2 -> 2; 3 -> 3; else -> 0 }
            prefs.edit().putString("fx.$t.id", prefs.getString("fxId", "")).putString("fx.$t.type", prefs.getString("fxType", ""))
                .putInt("fx.track", t).remove("fxId").remove("fxType").remove("fxTarget").remove("fxLoopsInAll").apply()
        }
        var n = 0
        for (t in 0 until FxState.TRACKS) {
            val sel = cat.all.firstOrNull { it.id == prefs.getString("fx.$t.id", "") }
            FxState.selected[t] = if (sel != null && n < FxState.maxActive) { n++; sel.index } else -1
            FxState.type[t] = sel?.type ?: prefs.getString("fx.$t.type", null) ?: cat.types.firstOrNull() ?: ""
            FxState.hold[t] = false
            FxState.addedAt[t] = prefs.getLong("fx.$t.at", 0L)
        }
        FxState.track = prefs.getInt("fx.track", 1).coerceIn(0, FxState.TRACKS - 1)
        FxState.loopLabel = { i -> loopBank.slots.getOrNull(i)?.short?.takeIf { it.isNotEmpty() } ?: "B${i + 1}" }
        FxState.onChange = {
            val e = prefs.edit().putInt("fx.track", FxState.track)
            for (t in 0 until FxState.TRACKS) {
                e.putString("fx.$t.id", cat.all.getOrNull(FxState.selected[t])?.id ?: "").putString("fx.$t.type", FxState.type[t])
                    .putLong("fx.$t.at", FxState.addedAt[t])
            }
            e.apply()
            motionView.invalidate()
        }
        FxState.onRefused = { msg -> notify(msg, long = true) }
        FxState.onPad = { t, x, y, down -> Motion.pad(t, x, y, down) }
        FxState.onPatternMenu = { t, k -> patternMenu(t, k) }
        fxOutput()
    }

    private fun panelSub(): String {
        val nm = panelRemote.name?.substringBefore(" / ") ?: "FM-1"
        val m = panelRemote.masked.takeIf { it.isNotBlank() }?.let { tr(" Pendant ce temps il met de côté : $it.", " Meanwhile it leaves aside: $it.") } ?: ""
        return tr("$nm : ses touches, boutons, encodeurs et MASTER pilotent l'émulé, ses voyants montrent ceux de l'émulé.", "$nm: its keys, buttons, encoders and MASTER play the emulated one, its lights show the emulated one's.") + m + " " +
            tr("Raccourcis : appui long sur MIDI ici, GLO + FX une seconde sur le FM-1.", "Shortcuts: long press on MIDI here, GLO + FX for a second on the FM-1.")
    }

    private fun Sheet.Page.midiPage() {
        group(tr("Appareils MIDI", "MIDI devices"))
        nav(tr("Appareils et Bluetooth", "Devices and Bluetooth"), midi.devicesNow().count { it.listening }.let { if (it == 0) tr("aucun", "none") else "$it" },
            tr("Qui est branché (USB, hub, Bluetooth) ; chercher un contrôleur Bluetooth ; en ignorer un", "What is plugged in (USB, hub, Bluetooth); look for a Bluetooth controller; ignore one"),
            tag = tr("bêta", "beta"),
            help = tr("Cette page montre tous les appareils MIDI que le téléphone te prête : un clavier ou un contrôleur en USB (même plusieurs, par un hub), un FM-1, ou un contrôleur Bluetooth que tu connectes ici. Les faders, le clavier et le contrôle du panneau les écoutent tous.",
                "This page shows every MIDI device the phone lends: a keyboard or controller over USB (even several, through a hub), an FM-1, or a Bluetooth controller you connect here. The faders, the keyboard and the panel control listen to all of them.")) {
            sheet?.push(tr("Appareils MIDI", "MIDI devices")) { devicesPage() } }
        group(tr("Contrôles du FM-1 branché", "Plugged FM-1's controls"))
        when (panelRemote.state) {
            null -> note(tr("Aucun FM-1 avec PANEL MIDI branché en USB : ses contrôles restent à lui. (LOOM-8 ou Skiff dans leur version PANEL MIDI, installable depuis les pages d'installation de LOOM8-Remote et de Skiff-Remote.)",
                "No FM-1 with PANEL MIDI plugged over USB: its controls stay its own. (LOOM-8 or Skiff in their PANEL MIDI version, from the install pages of LOOM8-Remote and Skiff-Remote.)"))
            else -> toggle(tr("Piloter l'émulé", "Play the emulated one"), panelSub(), panelRemote.state == true) { panelRemote.set(it) }
        }
        group(tr("Ce que fait le MIDI reçu", "What received MIDI does"))
        for ((k, t, sub) in listOf(
            Triple(0, tr("Laisser passer tous les CC", "Let every CC through"), tr("Les contrôleurs reçus (potards, faders) vont au firmware émulé", "Controllers received (knobs, faders) go to the emulated firmware")),
            Triple(1, tr("Retenir les CC", "Hold back the CCs"), tr("Aucun contrôleur reçu ne touche l'émulé ; les notes passent", "No controller received touches the emulated one; notes still go through"))))
            choice(t, sub, (if (ccBlockMode() >= 1) 1 else 0) == k) { prefs.edit().putInt("ccBlock", k).apply(); sheet?.refresh() }
        note(tr("Quand tu tournes un potard de ton FM-1 (ou d'un clavier), il envoie des contrôleurs (CC). En « Tout vers l'entrée MIDI », ils arrivent au firmware émulé, qui change de réglage : le volume (CC 7), un filtre… Choisis ce que l'app retient hors du mode panneau. En mode panneau (PANEL MIDI), le profil du panneau prend la main : les CC du FM-1 pilotent alors l'émulé comme prévu. Les canaux 15 et 16 d'un FM-1 en PANEL MIDI sont retenus hors du mode panneau. Le panneau de faders de l'app garde ses propres CC.",
            "Turning a knob on your FM-1 (or a keyboard) sends controllers (CC). In \"All to the MIDI input\" they reach the emulated firmware, which changes a setting: the volume (CC 7), a filter… Choose what the app holds back outside panel mode. In panel mode (PANEL MIDI) the panel's profile takes over: the FM-1's CCs then drive the emulated one as planned. Channels 15 and 16 of an FM-1 in PANEL MIDI are held back outside panel mode. The app's faders panel keeps its own CCs."))
        for ((t, sub, k) in MIDI_MODES) choice(t, sub, midiMode == k) { midiMode = k; fwPut("midiMode", k); applyMidiMode() }
        group(tr("Contrôleur et claviers · profil (« Piloter le panneau »)", "Controller and keyboards · profile (\"Play the panel\")"))
        val names = (assets.list("profiles")?.toList() ?: emptyList()) + (File(filesDir, "profiles").list()?.toList() ?: emptyList())
        for (nm in names) choice(nm.removeSuffix(".json"), null, nm == profileName) { profileName = nm; fwPutStr("profile", nm); applyMidiMode() }
        action(tr("Charger un profil JSON…", "Load a JSON profile…")) { pickProfile.launch(arrayOf("*/*")) }
        group(tr("Contrôleur et claviers · faders et apprentissage", "Controller and keyboards · faders and teaching"))
        nav(tr("Profils de faders", "Faders profiles"), prefs.getString(fwKey("faderProfile"), null),
            tag = if (prefs.getString(fwKey("faderProfile"), null) == null && suggestedFaders().isNotEmpty()) tr("profils conseillés pour ce firmware", "profiles advised for this firmware") else null) {
            sheet?.push(tr("Profils de faders", "Faders profiles")) { faderProfilesPage() } }
        nav(tr("Apprendre un clavier…", "Teach a keyboard…"), null, tr("Si ton clavier n'est pas reconnu, ou pour changer ce que font ses contrôles", "If your keyboard is not recognised, or to change what its controls do")) {
            taught.clear(); teaching = null
            sheet?.push(tr("Apprendre un clavier", "Teach a keyboard")) { learnPage() }
        }
        note(tr("remotefm1-panel : choisi tout seul quand le FM-1 prête ses contrôles, l'ancien réglage revient après.", "remotefm1-panel: chosen on its own when the FM-1 lends its controls, the previous setting comes back after."))
    }

    /**
     * 0.69.0 (beta): the MIDI devices the phone lends (USB, also several through a hub, and Bluetooth), each one to listen to
     * or to ignore, and a search for Bluetooth MIDI controllers (BleScan.kt).
     */
    private fun Sheet.Page.devicesPage() {
        val sh = sheet
        bleShown = true
        group(tr("Branchés maintenant", "Plugged in now"))
        val devs = midi.devicesNow()
        if (devs.isEmpty()) text(tr("Aucun appareil MIDI. Branche un clavier ou un contrôleur en USB (ou par un hub), ou connecte un contrôleur Bluetooth plus bas.",
            "No MIDI device. Plug a keyboard or controller over USB (or through a hub), or connect a Bluetooth controller below."), 14f)
        for (d in devs) {
            toggle(d.name, d.kind + (if (d.listening) tr(" · écouté", " · listened to") else tr(" · ignoré", " · ignored")), d.listening,
                help = tr("Décoche pour que ce contrôleur ne soit plus écouté : utile quand plusieurs sont sur un hub et que l'un d'eux gêne (il joue des notes ou déplace des faders sans que tu le veuilles). Il reste branché, il est seulement ignoré.",
                    "Untick to stop listening to this controller: handy when several share a hub and one gets in the way (it plays notes or moves faders you do not want). It stays plugged in, it is only ignored.")) { on ->
                val set = prefs.getStringSet("midiIgnore", emptySet())!!.toMutableSet()
                if (on) set.remove(d.name) else set.add(d.name)
                prefs.edit().putStringSet("midiIgnore", set).apply()
                midi.ignored = set; midi.connect(ui); sh?.refresh()
            }
        }
        note(tr("Par un hub USB, plusieurs contrôleurs marchent en même temps. Le téléphone alimente peu : un hub avec son alimentation est plus sûr. Un FM-1 reste géré par ses propres réglages (horloge, panneau).",
            "Through a USB hub, several controllers work at once. The phone powers little: a hub with its own supply is safer. An FM-1 stays handled by its own settings (clock, panel)."))
        group(tr("Contrôleur Bluetooth (bêta)", "Bluetooth controller (beta)"))
        toggle(tr("Chercher un contrôleur Bluetooth", "Look for a Bluetooth controller"),
            if (ble.running) tr("Recherche en cours (30 s)… allume ton contrôleur et mets-le en mode Bluetooth", "Looking (30 s)… turn your controller on and put it in Bluetooth mode") else tr("Pour un contrôleur MIDI Bluetooth (BLE MIDI)", "For a Bluetooth MIDI controller (BLE MIDI)"),
            ble.running,
            help = tr("Android ne donne pas aux applications un contrôleur Bluetooth juste parce qu'il est associé dans ses réglages : l'application doit l'ouvrir elle-même. Allume ton contrôleur, mets-le en mode Bluetooth, active la recherche ; touche-le dans la liste pour le connecter. Il est ensuite retenu et se reconnecte à l'ouverture de l'application.",
                "Android does not hand a Bluetooth controller to apps just because it is paired in its settings: the app has to open it itself. Turn your controller on, put it in Bluetooth mode, switch the search on; tap it in the list to connect it. It is then remembered and reconnects when the app opens.")) { on ->
            if (!on) ble.stop()
            else if (!BleScan.allowed(this@MainActivity)) askBle.launch(BleScan.PERMS)
            else { val e = ble.start(); if (e.isNotEmpty()) notify(e, long = true) }
            ble.onFound = { sh?.refresh() }
            sh?.refresh()
        }
        ble.onFound = { sh?.refresh() }
        val saved = midi.bleSaved
        for ((addr, bd) in ble.found) {
            val nm = ble.nameOf(bd)
            if (addr in saved) continue
            action(nm, tr("Trouvé : touche pour le connecter", "Found: tap to connect it"),
                help = tr("Connecte ce contrôleur et le retient. S'il demande un code ou une association, accepte-la.", "Connects this controller and remembers it. If it asks for a code or a pairing, accept it.")) {
                midi.openBle(bd, ui) { ok ->
                    ui.post {
                        if (ok) { prefs.edit().putStringSet("bleMidi", saved + addr).apply(); midi.bleSaved = saved + addr; notify(tr("$nm connecté", "$nm connected")) }
                        else notify(tr("$nm : connexion impossible (allumé, en mode Bluetooth, pas déjà pris par une autre application ?)", "$nm: could not connect (on, in Bluetooth mode, not already taken by another app?)"), long = true)
                        sh?.refresh()
                    }
                }
            }
        }
        for (addr in saved) {
            val bd = ble.found[addr]
            action(tr("Oublier ", "Forget ") + (bd?.let { ble.nameOf(it) } ?: addr), tr("Ne plus le reconnecter tout seul", "Stop reconnecting it on its own"), danger = true) {
                val rest = saved - addr
                prefs.edit().putStringSet("bleMidi", rest).apply(); midi.bleSaved = rest; midi.connect(ui); sh?.refresh()
            }
        }
        if (saved.isEmpty() && ble.found.isEmpty() && !ble.running) note(tr("Aucun contrôleur Bluetooth retenu.", "No Bluetooth controller remembered."))
        toggle(tr("PANEL MIDI par Bluetooth", "PANEL MIDI over Bluetooth"),
            tr("Chercher aussi un FM-1 avec PANEL MIDI parmi les appareils Bluetooth connectés", "Also look for an FM-1 with PANEL MIDI among the connected Bluetooth devices"),
            prefs.getBoolean("panelBle", false),
            help = tr("Par défaut, seul un FM-1 branché en USB peut prêter son panneau. Activé, l'App envoie aussi son bonjour PANEL MIDI aux appareils MIDI Bluetooth que tu as connectés ci-dessus ; seul un FM-1 avec PANEL MIDI répond, les autres contrôleurs l'ignorent. Un FM-1 doit être connecté d'abord (recherche ci-dessus).",
                "By default only an FM-1 plugged over USB can lend its panel. On, the app also sends its PANEL MIDI hello to the Bluetooth MIDI devices you connected above; only an FM-1 with PANEL MIDI answers, other controllers ignore it. An FM-1 must be connected first (search above).")) { on ->
            prefs.edit().putBoolean("panelBle", on).apply()
            panelRemote.ble = on
            panelRemote.stop(); panelRemote.start()
            sh?.refresh()
        }
        note(tr("La latence du Bluetooth est un peu plus haute qu'en USB : sans gêne pour des faders et des potards, moins pour jouer en rythme. Un contrôleur déjà connecté à une autre application (ou à un autre appareil) ne peut pas être pris.",
            "Bluetooth latency is a little higher than over USB: fine for faders and knobs, less so for playing in time. A controller already connected to another app (or device) cannot be taken."))
    }

    private fun Sheet.Page.recContentPage() {
        group(tr("Ce que l'enregistreur prend", "What the recorder takes"))
        for ((bit, title, sub) in listOf(
            Triple(Recorder.SRC_MIX, tr("Le mix", "The mix"), tr("Ce que tu entends, curseurs et effets compris", "What you hear, faders and effects included")),
            Triple(Recorder.SRC_EMU, tr("L'émulé", "The emulated FM-1"), tr("Son FM-1 émulé tel qu'il sort, avant les curseurs", "The emulated FM-1 as it comes, before the faders")),
            Triple(Recorder.SRC_EXT, tr("Le FM-1 branché", "The plugged FM-1"), tr("Son FM-1 branché en USB tel qu'il arrive, avant les curseurs", "The plugged FM-1 over USB as it arrives, before the faders")),
            Triple(Recorder.SRC_LOOPS, tr("Les boucles", "The loops"), tr("La tranche des boucles telle qu'elle joue (leurs effets, son égaliseur et son volume)", "The loops' strip as it plays (their effects, its EQ and volume)")),
            Triple(Recorder.SRC_RADIO, tr("La radio web", "The web radio"), tr("La radio telle qu'elle arrive, à son volume ; silence si elle ne joue pas (Réglages › Radio web)", "The radio as it comes, at its volume; silence if it is not playing (Settings › Web radio)"))))
            toggle(title, sub, recorder.sources and bit != 0, tag = TAG_REC) {
                val now = if (it) recorder.sources or bit else recorder.sources and bit.inv()
                if (now == 0) notify(tr("Au moins une source", "At least one source"))
                else { recorder.sources = now; prefs.edit().putInt("recSrc", now).apply(); refreshRecChips() }
                sheet?.refresh()
            }
        note(tr("Un fichier par source cochée, alignés au même instant : « nom - mix », « nom - émulé », « nom - FM-1 », « nom - boucles ». Le mix seul garde le nom tel quel.",
            "One file per source ticked, aligned to the same instant: \"name - mix\", \"name - emulated\", \"name - FM-1\", \"name - loops\". The mix alone keeps the name as it is."))
        // 0.87: one choice for the microphone (a plugged one is taken when there is one, else the phone's); no voice level to set
        group(tr("Micro", "Microphone"))
        toggle(tr("Enregistrer le micro", "Record the microphone"),
            tr("Un fichier à part (« nom - micro… »), enregistré seul (ni dans le mix ni dans le mixeur : pas de larsen). Un micro branché (casque, USB, Bluetooth) est pris s'il y en a un, sinon celui du téléphone.",
                "A separate file (\"name - mic…\"), recorded alone (not in the mix nor the mixer: no feedback). A plugged microphone (headset, USB, Bluetooth) is used when there is one, else the phone's."),
            recorder.sources and Recorder.SRC_MIC != 0, tag = TAG_REC) {
            if (it) needMic()
            val now = if (it) recorder.sources or Recorder.SRC_MIC else recorder.sources and Recorder.SRC_MIC.inv()
            if (now == 0) notify(tr("Au moins une source", "At least one source"))
            else { recorder.sources = now; prefs.edit().putInt("recSrc", now).apply(); refreshRecChips() }
            sheet?.refresh()
        }
        note(tr("Le micro n'est ouvert que pendant un enregistrement qui le prend. Selon les téléphones, il ne peut pas tourner en même temps que l'entrée USB du FM-1.",
            "The microphone is opened only during a recording that takes it. On some phones it cannot run at the same time as the FM-1's USB input."))
    }

    // ------------------------------------------------------------------ session profiles (SessionProfiles.kt)

    private val recAllBits get() = Recorder.SRC_MIX or Recorder.SRC_EMU or Recorder.SRC_EXT or Recorder.SRC_LOOPS
    /**
     * 0.51: the session profiles and "Mon interface" are one ("Ma session"). The profiles kept before are turned into
     * compositions once (the low-delay mode, the clock, the limiter, the recorder's files; the CPU help and the load watch
     * stay with their own settings), up to the three the person may keep; the old list is then emptied.
     */
    private fun migrateSessionProfiles() {
        val old = SessionProfiles.decode(prefs.getString("sessionProfiles", null))
        if (old.isEmpty()) return
        val have = mineChoices()
        val moved = old.map { p -> InterfaceChoices.Choice(p.name, if (p.limiter) emptySet() else setOf("limiter"), p.lowLatency, p.mhz,
            if (Recorder.listOf(p.recSources).size > 1) 4 else 1) }.filter { m -> have.none { it.name == m.name } }
        saveMineChoices((have + moved).take(InterfaceChoices.MAX))
        prefs.edit().remove("sessionProfiles").remove("sessionActive").apply()
    }

    /** the clock a setting gives for the loaded firmware (Auto: its measured minimum with a margin, as clockFor) */
    private fun clockOfSetting(v: Int): Int {
        if (v != MHZ_AUTO) return v
        val m = entryOf(firmware)?.minMhz ?: return 240
        return minOf(240, maxOf(80, (m * 5 / 4 + 9) / 10 * 10))
    }

    private fun askProfileName(title: String, def: String, then: (String) -> Unit) {
        val field = EditText(this).apply { setText(def); setSelectAllOnFocus(true); isSingleLine = true; filters = arrayOf(android.text.InputFilter.LengthFilter(40)) }
        AlertDialog.Builder(this).setTitle(title)
            .setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) })
            .setPositiveButton("OK") { _, _ -> field.text.toString().trim().takeIf { it.isNotEmpty() }?.let(then) }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    /** the name written over a fader: six capitals at most, empty to go back to "CC 74" */
    private fun askFaderLabel(f: Faders.Fader, done: () -> Unit) {
        val field = EditText(this).apply {
            setText(f.label); setSelection(text.length); isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(android.text.InputFilter.LengthFilter(Faders.LABEL_MAX))
            hint = if (f.assigned) "CC ${f.cc}" else ""
        }
        AlertDialog.Builder(this).setTitle(tr("Nom du fader (${Faders.LABEL_MAX} caractères au plus)", "Fader name (${Faders.LABEL_MAX} characters at most)"))
            .setMessage(tr("Lettres, chiffres et - . / + ; vide : « CC » et son numéro.", "Letters, digits and - . / + ; empty: \"CC\" and its number."))
            .setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) })
            .setPositiveButton("OK") { _, _ -> f.label = Faders.cleanLabel(field.text.toString()); faderConfigChanged(); fadersView.invalidate(); done() }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    private fun recSourcesOf(bits: Int): String = Recorder.listOf(bits).let { l -> if (l == listOf(Recorder.SRC_MIX)) tr("le mix", "the mix") else l.joinToString(" + ") { Recorder.sourceName(it) } }

    // ------------------------------------------------------------------ Mon interface (InterfaceChoices.kt)

    private fun mineChoices() = InterfaceChoices.decode(prefs.getString("ifMine", null))
    private fun saveMineChoices(l: List<InterfaceChoices.Choice>) { prefs.edit().putString("ifMine", InterfaceChoices.encode(l)).apply() }
    /** the composition being edited (the page's toggles change it; "Charger" applies it) */
    private var ifDraft: InterfaceChoices.Choice? = null

    /** the app as it stands now, as a composition */
    private fun nowChoice(name: String = ""): InterfaceChoices.Choice = InterfaceChoices.Choice(name,
        ifOff + (if (limiter) emptySet() else setOf("limiter")), lowLatency, mhz, if (Recorder.listOf(recorder.sources).size > 1) 4 else 1)

    private fun applyChoice(c: InterfaceChoices.Choice) {
        // (a recording in progress ends first: its name is asked as for any stop)
        if (!c.on("rec") && recorder.recording) toggleRecord()
        val pagesWere = ifOff.filter { InterfaceChoices.fn(it)?.page == true }.toSet()
        ifOff = c.off - "limiter"
        Native.fxAllow(ifOn("fx")); Native.loopsAllow(ifOn("loops"))
        // (0.71.3: "motion" is only the management page now: the pad's motions keep playing and recording)
        if (!ifOn("radio") && radio.state != RadioPlayer.STOPPED) radio.stop()
        refreshRecChips()
        limiter = c.on("limiter"); Native.setLimiter(limiter)
        lowLatency = c.lowLatency; Native.setLatency(lowLatency, offsetMs)
        val src = if (c.recFiles <= 1) Recorder.SRC_MIX else recAllBits
        recorder.sources = src
        prefs.edit().putString("ifOff", InterfaceChoices.offText(ifOff)).putString("ifActive", c.name).putBoolean("limiter", limiter)
            .putBoolean("lowLatency", lowLatency).putInt("recSrc", src).apply()
        if (c.mhz != mhz) setClock(c.mhz)
        val pagesNow = ifOff.filter { InterfaceChoices.fn(it)?.page == true }.toSet()
        notify(tr("« ${c.name} » chargé", "\"${c.name}\" loaded") + if (pagesNow != pagesWere) tr(" · les pages changent à la prochaine ouverture de l'app", " · the pages change the next time the app opens") else "", true)
    }

    private fun Sheet.Page.interfacePage() {
        val mine = mineChoices()
        val active = prefs.getString("ifActive", null)
        group(tr("Sessions types", "Ready-made"))
        for (c in InterfaceChoices.builtIn())
            nav(c.name, if (c.name == active) tr("en cours", "current") else null) { ifDraft = c; sheet?.push(c.name) { interfaceDetailPage(c, null) } }
        group(tr("Mes compositions (${mine.size}/${InterfaceChoices.MAX})", "My compositions (${mine.size}/${InterfaceChoices.MAX})"))
        for ((i, c) in mine.withIndex())
            nav(c.name, if (c.name == active) tr("en cours", "current") else null) { ifDraft = c; sheet?.push(c.name) { interfaceDetailPage(c, i) } }
        group()
        action(tr("Composer à partir de l'état actuel", "Compose from the current state"), tr("Coche ce que tu gardes ; le retard et la charge estimés se recalculent à chaque case", "Tick what you keep; the delay and load estimates follow each box")) {
            val c = nowChoice(tr("Ma composition", "My composition")); ifDraft = c; sheet?.push(tr("Composer", "Compose")) { interfaceDetailPage(c, null) } }
        group(tr("Performance", "Performance"))
        toggle(tr("Aide du processeur (ADPF)", "CPU help (ADPF)"),
            tr("Android 13 et plus. Si le son craque davantage, laisse-la coupée", "Android 13 and later. If the sound crackles more, leave it off"),
            prefs.getBoolean("adpf", false), tag = TAG_RESTART) {
            prefs.edit().putBoolean("adpf", it).apply(); Native.setHint(it); restart()
        }
        note(tr("Les accélérations sûres (filtres et calcul 64 bits, cœur 1) sont toujours actives. La vitesse de l'émulateur se règle dans chaque composition ; les tests sont dans À propos › Atelier.",
            "The safe speed-ups (64-bit filters and maths, core 1) are always on. The emulator's speed is set in each composition; the tests are in About › Workshop."))
        note(tr("Une fonction retirée n'est plus faite par le moteur (pas de charge) et sa page disparaît à la prochaine ouverture de l'app ; ce que tu avais réglé revient quand tu la remets. Les poids viennent d'un banc de mesure sur ordinateur (deux cœurs) : ils servent à comparer les fonctions entre elles. Sur ton téléphone, « Mesurer » les met à l'échelle.",
            "A function turned off is no longer made by the engine (no load) and its page goes the next time the app opens; what you had set comes back when you turn it on again. The weights come from a bench on a computer (two cores): they compare the functions with each other. On your phone, \"Measure\" scales them."))
    }

    /** a composition: its toggles, what it changes (estimated), and what to do with it */
    /** 0.83: the playing screen's groups (from "Ma session"): the panels, what is played at the bottom, the pad's effects */
    private fun Sheet.Page.screenGroups() {
        group(tr("Panneaux", "Panels"))
        nav(tr("Ordre des panneaux du haut", "Order of the top panels"), orderSummary(false), tag = TAG_NEXT) {
            sheet?.push(tr("Panneaux du haut", "Top panels")) { panelOrderPage(false) } }
        nav(tr("Ordre des panneaux du bas", "Order of the bottom panels"), orderSummary(true), tag = TAG_NEXT) {
            sheet?.push(tr("Panneaux du bas", "Bottom panels")) { panelOrderPage(true) } }
        nav(tr("Passer d'un panneau à l'autre", "Changing panel"), swipeSummary()) { sheet?.push(tr("Passer d'un panneau à l'autre", "Changing panel")) { swipePage() } }
        nav(tr("Orientation de l'écran", "Screen orientation"), orientName(orientPref())) { sheet?.push(tr("Orientation de l'écran", "Screen orientation")) { orientPage() } }
        group(tr("Interface de jeu", "Playing interface"))
        note(tr("Ce qui se joue en bas de l'écran : coche ce que tu veux, chaque page se glisse de l'une à l'autre (l'ordre : « Ordre des panneaux du bas »). Le mixeur est toujours là.",
            "What you play at the bottom of the screen: tick what you want, each page slides to the next (order: \"Order of the bottom panels\"). The mixer is always there."))
        toggle(tr("Piano", "Piano"), tr("Le clavier de 27 touches", "The 27-key keyboard"), prefs.getBoolean("keysOn", prefs.getInt("strip", 0) != 1), tag = TAG_NEXT) {
            prefs.edit().putBoolean("keysOn", it).apply(); notify(tr("Le bandeau change à la prochaine ouverture de l'app.", "The strip changes the next time the app opens."), true) }
        toggle(tr("Pads", "Pads"), tr("16 pads (les touches blanches) et la bande des 11 noires", "16 pads (the white keys) and the band of the 11 black keys"), prefs.getBoolean("padsOn", prefs.getInt("strip", 0) >= 1), tag = TAG_NEXT,
            help = tr("Les pads appuient les touches du panneau, comme un doigt sur le clavier : les 16 grandes touches numérotées sont les 16 touches blanches (du fa grave au sol aigu), la bande grise du haut les 11 touches noires, avec leur note.",
                "The pads press the panel's keys, as a finger would on the keyboard: the 16 tall numbered keys are the 16 white keys (from the low F to the high G), the grey band on top the 11 black keys, with their note.")) {
            prefs.edit().putBoolean("padsOn", it).apply(); notify(tr("Le bandeau change à la prochaine ouverture de l'app.", "The strip changes the next time the app opens."), true) }
        toggle(tr("Faders", "Faders"),
            tr("Huit faders, une page de plus en bas. Maintiens un doigt 1,5 s sur un fader pour lui donner son CC ; double tap : retour à l'origine.",
                "Eight faders, one more page at the bottom. Hold a finger on a fader for 1.5 s to give it its CC; double tap: back to its origin."), prefs.getBoolean("fadersOn", false), tag = TAG_NEXT) {
            prefs.edit().putBoolean("fadersOn", it).apply(); notify(tr("Le panneau apparaît à la prochaine ouverture de l'app.", "The panel shows up the next time the app opens."), true) }
        toggle(tr("Accords (bêta)", "Chords (beta)"),
            tr("Sept boutons d'accords et un joystick à huit directions : un doigt tient le bouton, l'autre pousse le joystick.", "Seven chord buttons and an eight-way stick: one finger holds the button, the other pushes the stick."),
            prefs.getBoolean("chordsOn", false), tag = TAG_NEXT,
            help = tr("Les sept boutons sont les sept accords d'une gamme (tonalité au choix) : tout s'accorde. Le joystick change l'accord tenu : sept, mineur, sus, neuvième… selon le jeu de directions choisi dans « Réglages des accords ». Glisse le doigt d'un bouton à l'autre pour enchaîner. Les notes partent vers le firmware émulé en MIDI, sur le canal réglé.",
                "The seven buttons are the seven chords of a scale (any key): they all fit together. The stick changes the chord you hold: seventh, minor, sus, ninth… by the set of directions chosen in \"Chord settings\". Slide a finger from one button to the next to chain. The notes go to the emulated firmware as MIDI, on the channel set.")) {
            prefs.edit().putBoolean("chordsOn", it).apply(); notify(tr("Le panneau apparaît à la prochaine ouverture de l'app.", "The panel shows up the next time the app opens."), true) }
        nav(tr("Réglages des accords", "Chord settings"), tr("jeu de directions, canal, strum, vélocité", "set of directions, channel, strum, velocity")) {
            sheet?.push(tr("Réglages des accords", "Chord settings")) { chordsPage() } }
        group(tr("Effets du pad", "Pad effects"))
        for ((k, t) in listOf(3 to tr("3 effets à la fois · prudent", "3 effects at once · careful"), 5 to tr("5 effets à la fois", "5 effects at once"), 7 to tr("Sans limite · un par piste (7)", "No limit · one per track (7)")))
            choice(t, null, FxState.maxActive == k) { FxState.maxActive = k; prefs.edit().putInt("fxMax", k).apply(); sheet?.refresh() }
        note(tr("Si le téléphone sature deux secondes de suite, l'effet ajouté en dernier est coupé et l'app te le dit.", "If the phone stays saturated for two seconds, the effect added last is cut and the app says so."))
    }

    private fun Sheet.Page.interfaceDetailPage(base: InterfaceChoices.Choice, idx: Int?) {
        val d = ifDraft ?: base
        val now = nowChoice()
        val pm = perMhz(firmware)
        val scale = InterfaceChoices.scale(pm)
        val eNow = InterfaceChoices.estimate(now, scale, pm, clockOfSetting(now.mhz))
        val eNew = InterfaceChoices.estimate(d, scale, pm, clockOfSetting(d.mhz))
        fun chg(a: String, b: String) = if (a == b) a else "$a → $b"
        fun ms(v: Float) = "%.0f".format(v)
        group(tr("Ce que ça change (estimation)", "What it changes (estimate)"))
        info(tr("Retard du son (au plus)", "Sound delay (at most)"), tr("émulé ${chg(ms(eNow.emuMax.toFloat()), ms(eNew.emuMax.toFloat()))} ms · FM-1 ${chg(ms(eNow.extMax.toFloat()), ms(eNew.extMax.toFloat()))} ms",
            "emulated ${chg(ms(eNow.emuMax.toFloat()), ms(eNew.emuMax.toFloat()))} ms · FM-1 ${chg(ms(eNow.extMax.toFloat()), ms(eNew.extMax.toFloat()))} ms"))
        info(tr("Fil audio (au plus)", "Audio thread (at most)"), tr("${chg(Perf.pct(eNow.audioCpu), Perf.pct(eNew.audioCpu))} d'un cœur", "${chg(Perf.pct(eNow.audioCpu), Perf.pct(eNew.audioCpu))} of a core"))
        if (eNew.emuCpu != null && eNow.emuCpu != null) {
            info(tr("Émulateur", "Emulator"), tr("${chg(Perf.pct(eNow.emuCpu), Perf.pct(eNew.emuCpu))} d'un cœur", "${chg(Perf.pct(eNow.emuCpu), Perf.pct(eNew.emuCpu))} of a core"))
            val v = Feasibility.judge(Feasibility.Input(listOf(eNew.emuCpu), eNew.audioCpu, fastCores(), 0, thermal()))
            info(tr("Verdict estimé", "Estimated verdict"), Feasibility.said(v))
        } else info(tr("Émulateur", "Emulator"), tr("pas encore mesuré sur ce téléphone : lance « Mesurer » (chiffres de l'ordinateur en attendant)", "not measured on this phone yet: run \"Measure\" (the computer's figures meanwhile)"))
        group(tr("Les fonctions", "The functions"))
        for (f in InterfaceChoices.FUNCTIONS)
            toggle(tr(f.fr, f.en), tr(f.helpFr, f.helpEn) + "\n" + InterfaceChoices.weightText(f, scale, pm != null, d), d.on(f.id),
                tag = if (f.page) tr("la page : à la prochaine ouverture", "its page: at the next opening") else null) { on -> ifDraft = d.with(f.id, on); sheet?.refresh() }
        if (d.on("rec"))
            toggle(tr("Enregistreur : toutes les sources", "Recorder: every source"), tr("Quatre fichiers (mix, émulé, FM-1, boucles) au lieu du mix seul : plus de travail pour le téléphone", "Four files (mix, emulated, FM-1, loops) instead of the mix alone: more work for the phone"), d.recFiles >= 4) {
                ifDraft = d.withRec(if (it) 4 else 1); sheet?.refresh() }
        group(tr("Retard et horloge", "Delay and clock"))
        toggle(tr("Latence basse", "Low latency"), tr("Files plus courtes, un peu plus de risque de craquements", "Shorter queues, a bit more risk of crackles"), d.lowLatency) { ifDraft = d.withLow(it); sheet?.refresh() }
        nav(tr("Horloge de l'émulé", "Emulator's clock"), if (d.mhz == MHZ_AUTO) "Auto · ${clockOfSetting(d.mhz)} MHz" else "${d.mhz} MHz", tag = TAG_RESTART) {
            sheet?.push(tr("Horloge", "Clock")) {
                for (v in listOf(MHZ_AUTO) + Feasibility.CLOCKS.toList())
                    choice(if (v == MHZ_AUTO) "Auto · ${clockOfSetting(v)} MHz" else "$v MHz", null, (ifDraft ?: d).mhz == v) { ifDraft = (ifDraft ?: d).withMhz(v); sheet?.pop() }
            }
        }
        note(tr("Le retard annoncé est le plafond du mode : l'app apprend en quelques secondes ce qu'il faut vraiment, en général bien moins. Retirer des fonctions n'ajoute ni ne retire de retard au son lui-même (mesuré : aucun), mais libère le processeur, donc laisse l'app garder des files courtes sans craquements. Les poids viennent d'un banc sur ordinateur (deux cœurs) ; « Mesurer » les met à l'échelle de ton téléphone. Compare avant et après avec le rapport de « Mesurer ».",
            "The delay shown is the mode's ceiling: the app learns within seconds what is really needed, usually much less. Turning functions off neither adds nor removes delay on the sound itself (measured: none), but it frees the processor, so the app can keep short queues without crackles. The weights come from a bench on a computer (two cores); \"Measure\" scales them to your phone. Compare before and after with the \"Measure\" report."))
        group()
        action(if (d.same(now)) tr("Déjà en place", "Already in place") else tr("Charger cette interface", "Load this interface"), tr("Ce qui est retiré s'arrête tout de suite ; les pages changent à la prochaine ouverture", "What is turned off stops at once; the pages change the next time the app opens"),
            tag = if (clockOfSetting(d.mhz) != clockOfSetting(now.mhz) || d.mhz != now.mhz) TAG_RESTART else null) {
            applyChoice(d); sheet?.pop() }
        val mine = mineChoices()
        if (idx != null) {
            action(tr("Mettre à jour « ${base.name} »", "Update \"${base.name}\""), tr("Avec les cases ci-dessus", "With the boxes above")) { saveMineChoices(mine.toMutableList().also { it[idx] = d.renamed(base.name) }); sheet?.pop() }
            action(tr("Renommer", "Rename")) { askProfileName(tr("Nom", "Name"), base.name) { n ->
                saveMineChoices(mine.toMutableList().also { it[idx] = d.renamed(n) }); if (prefs.getString("ifActive", null) == base.name) prefs.edit().putString("ifActive", n).apply(); sheet?.pop() } }
            action(tr("Supprimer", "Delete"), danger = true) { saveMineChoices(mine.toMutableList().also { it.removeAt(idx) }); sheet?.pop() }
        } else if (mine.size < InterfaceChoices.MAX) {
            action(tr("Enregistrer dans mes compositions…", "Save in my compositions…"), tr("Un nom, et elle revient d'un geste (trois au plus)", "A name, and it comes back in one go (three at most)")) {
                askProfileName(tr("Nom de la composition", "Composition name"), if (d.builtIn) "" else d.name) { n -> saveMineChoices(mine + d.renamed(n)); sheet?.pop() } }
        } else note(tr("Trois compositions à toi au plus : supprime-en une pour en enregistrer une autre.", "Three of your own at most: delete one to save another."))
    }

    // ------------------------------------------------------------------ web radio

    private fun radioName(): String = when (radio.state) {
        RadioPlayer.PLAYING -> "▶ " + radio.station
        RadioPlayer.CONNECTING -> tr("Connexion…", "Connecting…")
        RadioPlayer.FAILED -> tr("Erreur", "Error")
        else -> prefs.getString("radioName", null) ?: tr("Aucune", "None")
    }

    private fun radioCountry() = java.util.Locale.getDefault().country.uppercase()

    private fun Sheet.Page.radioPage() {
        val name = prefs.getString("radioName", null)
        val url = prefs.getString("radioUrl", null)
        group()
        nav(tr("Station", "Station"), name ?: tr("à choisir", "to choose"), tr("Les plus écoutées du pays, ou ton adresse", "The most listened in your country, or your own address")) {
            sheet?.push(tr("Stations", "Stations")) { radioStationsPage() }
        }
        if (url != null) {
            if (radio.state == RadioPlayer.STOPPED || radio.state == RadioPlayer.FAILED)
                action(tr("▶ Écouter", "▶ Listen"), name) { radio.start(name ?: url, url, prefs.getInt("radioVol", 80)) }
            else action(tr("■ Arrêter", "■ Stop"), radio.station) { radio.stop() }
        }
        info(tr("État", "State"), when (radio.state) {
            RadioPlayer.PLAYING -> tr("elle joue", "playing")
            RadioPlayer.CONNECTING -> radio.message.ifEmpty { tr("connexion…", "connecting…") }
            RadioPlayer.FAILED -> radio.message
            else -> tr("arrêtée", "stopped")
        })
        slider(tr("Volume de la radio", "Radio volume"), prefs.getInt("radioVol", 80), 0, 150, { "$it %" }) { prefs.edit().putInt("radioVol", it).apply(); radio.volume(it); syncMixer() }
        note(tr("La radio passe dans le mix : tu l'entends avec le reste, et « Contenu » de l'enregistrement peut la prendre seule (« nom - radio »). Formats : MP3 et AAC.",
            "The radio goes into the mix: you hear it with the rest, and the recording's \"Content\" can take it alone (\"name - radio\"). Formats: MP3 and AAC."))
    }

    private fun Sheet.Page.radioStationsPage() {
        val cc = radioCountry()
        val list = radioList
        if (list == null && radioListMsg.isEmpty()) { radioListMsg = tr("Recherche des stations…", "Looking for stations…"); fetchStations(cc) }
        val cur = prefs.getString("radioUrl", null)
        group(if (cc.isEmpty()) tr("Stations", "Stations") else tr("Les plus écoutées · $cc", "Most listened · $cc"))
        val shown = list ?: RadioStations.builtIn(cc)
        for (s in shown)
            choice(s.name, listOf(s.codec, if (s.bitrate > 0) "${s.bitrate} kb/s" else "").filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { null }, s.url == cur) {
                chooseStation(s); sheet?.pop()
            }
        if (list == null || radioListMsg.isNotEmpty()) note(radioListMsg.ifEmpty { tr("Liste du répertoire radio-browser.info", "From the radio-browser.info directory") })
        group()
        action(tr("Une autre adresse…", "Another address…"), tr("L'adresse d'un flux MP3 ou AAC", "The address of an MP3 or AAC stream")) { askStreamUrl() }
        action(tr("Actualiser la liste", "Refresh the list")) { radioList = null; radioListMsg = ""; sheet?.refresh() }
    }

    private fun chooseStation(s: RadioStations.Station) {
        prefs.edit().putString("radioName", s.name).putString("radioUrl", s.url).apply()
        radio.start(s.name, s.url, prefs.getInt("radioVol", 80))
        // (the directory asks apps to say a station was picked: it ranks the stations by that)
        if (s.uuid.isNotEmpty()) Thread { runCatching { (java.net.URL("${RadioStations.SERVERS[0]}/json/url/${s.uuid}").openConnection() as java.net.HttpURLConnection).apply { setRequestProperty("User-Agent", "FM1Mix/$APP_VERSION"); connectTimeout = 5000; readTimeout = 5000; responseCode; disconnect() } } }.start()
    }

    private fun askStreamUrl() {
        val field = EditText(this).apply {
            setText(prefs.getString("radioUrl", "") ?: ""); setSelectAllOnFocus(true); isSingleLine = true
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_URI
            hint = "https://…"
        }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle(tr("Adresse du flux", "Stream address"))
            .setMessage(tr("Une radio en MP3 ou AAC (Icecast, Shoutcast). Pas les flux HLS (.m3u8) ni Ogg.", "An MP3 or AAC radio (Icecast, Shoutcast). Not HLS (.m3u8) or Ogg streams."))
            .setView(box)
            .setPositiveButton("OK") { _, _ ->
                val u = field.text.toString().trim()
                if (u.startsWith("http://") || u.startsWith("https://")) { chooseStation(RadioStations.Station(u.substringAfter("//").substringBefore('/'), u)); sheet?.pop() }
                else notify(tr("Une adresse en http:// ou https://", "An address starting http:// or https://"), true)
            }
            .setNegativeButton(tr("Annuler", "Cancel"), null)
            .show()
    }

    /** the country's stations from the directory, in a thread; the built-in list stays when it fails */
    private fun fetchStations(cc: String) {
        if (cc.length != 2) { radioListMsg = ""; return }
        Thread {
            var found: List<RadioStations.Station>? = null
            for (srv in RadioStations.SERVERS) {
                try {
                    val c = java.net.URL(srv + RadioStations.listPath(cc)).openConnection() as java.net.HttpURLConnection
                    c.setRequestProperty("User-Agent", "FM1Mix/$APP_VERSION"); c.connectTimeout = 6000; c.readTimeout = 8000
                    val txt = c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    c.disconnect()
                    val l = RadioStations.parse(txt)
                    if (l.isNotEmpty()) { found = l; break }
                } catch (e: Exception) { /* the next server */ }
            }
            ui.post {
                radioList = found
                radioListMsg = if (found == null) tr("Répertoire injoignable : la liste du téléphone est montrée.", "Directory not reachable: the app's own list is shown.") else ""
                if (found == null) radioList = null
                sheet?.refresh()
            }
        }.start()
    }

    private fun Sheet.Page.recFormatPage() {
        group(tr("Résolution", "Resolution"))
        choice(tr("16 bits", "16-bit"), tr("Le format des sources", "The sources' format"), recorder.bits == 16, tag = TAG_REC) { setRec("recBits", 16) { recorder.bits = it } }
        choice(tr("24 bits", "24-bit"), tr("La somme du mix sans saturation", "The mix's sum without clipping"), recorder.bits == 24, tag = TAG_REC) { setRec("recBits", 24) { recorder.bits = it } }
        choice(tr("32 bits flottant", "32-bit float"), tr("Aucune saturation, pour retravailler", "No clipping at all, to rework"), recorder.bits == 32, tag = TAG_REC) { setRec("recBits", 32) { recorder.bits = it } }
        group(tr("Fréquence", "Sample rate"))
        choice("44,1 kHz", tr("Celle des sources", "The sources'"), recorder.rate == 44100, tag = TAG_REC) { setRec("recRate", 44100) { recorder.rate = it } }
        choice("48 kHz", tr("Rééchantillonné : vidéo, projets à 48 kHz", "Resampled: video, 48 kHz projects"), recorder.rate == 48000, tag = TAG_REC) { setRec("recRate", 48000) { recorder.rate = it } }
        group(tr("Canaux", "Channels"))
        choice(tr("Stéréo", "Stereo"), null, recorder.channels == 2, tag = TAG_REC) { setRec("recCh", 2) { recorder.channels = it } }
        choice("Mono", null, recorder.channels == 1, tag = TAG_REC) { setRec("recCh", 1) { recorder.channels = it } }
    }

    private fun setRec(key: String, v: Int, set: (Int) -> Unit) { set(v); prefs.edit().putInt(key, v).apply(); refreshRecChips() }

    private fun Sheet.Page.clockPage() {
        val m = entryOf(firmware)?.minMhz
        group()
        choice("Auto", if (m != null) tr("Le minimum mesuré pour ce firmware ($m MHz) avec une marge : ${clockFor(firmware).takeIf { mhz == MHZ_AUTO } ?: (minOf(240, maxOf(80, (m * 5 / 4 + 9) / 10 * 10)))} MHz, moins de travail pour le téléphone", "The minimum measured for this firmware ($m MHz) with a margin: ${clockFor(firmware).takeIf { mhz == MHZ_AUTO } ?: (minOf(240, maxOf(80, (m * 5 / 4 + 9) / 10 * 10)))} MHz, less work for the phone")
            else tr("Pas de mesure pour ce firmware : 240 MHz", "No measurement for this firmware: 240 MHz"), mhz == MHZ_AUTO, tag = TAG_RESTART) { setClock(MHZ_AUTO) }
        for (v in intArrayOf(240, 200, 160, 120, 100, 80, 60)) choice("$v MHz",
            if (v == 240) tr("Celle du vrai FM-1", "The real FM-1's")
            else if (v < 120) tr("Pour un firmware lourd : moins de travail pour le téléphone. Si le son du firmware saute ou se déforme, remonte", "For a heavy firmware: less work for the phone. If the firmware's sound drops out or distorts, go back up")
            else null, mhz == v, tag = TAG_RESTART) { setClock(v) }
        note(tr("Redémarre le firmware émulé. Si le son craque ou que la charge dépasse 100 %, baisse l'horloge.", "Restarts the emulated firmware. If the sound crackles or the load goes over 100 %, lower the clock."))
        group(tr("Auto adaptatif", "Adaptive Auto"))
        for ((v, t, sub) in listOf(
            Triple(0, tr("Ne pas surveiller", "Do not watch"), tr("L'horloge reste celle d'Auto", "The clock stays Auto's")),
            Triple(1, tr("Demander", "Ask"), tr("Si le son craque ou que la charge reste au maximum, l'app propose quoi faire", "When the sound crackles or the load stays at its maximum, the app asks what to do")),
            Triple(2, tr("Décider seule", "Decide alone"), tr("L'app baisse l'horloge d'un cran (20 MHz) et redémarre le firmware, sans demander", "The app lowers the clock one step (20 MHz) and restarts the firmware, without asking")))) {
            choice(t, sub, autoAdapt() == v) { prefs.edit().putInt("autoAdapt", v).apply(); sheet?.refresh() }
        }
        val l = learnedMhz(firmware)
        info(tr("Appris pour ce téléphone", "Learned for this phone"), if (l != null) "$l MHz" else tr("rien : l'horloge d'Auto n'a pas eu besoin de baisser", "nothing: Auto's clock did not need lowering"))
        if (l != null) action(tr("Réessayer plus haut", "Try higher again"), tr("Efface ce qui a été appris et redémarre le firmware à l'horloge d'Auto", "Forgets what was learned and restarts the firmware at Auto's clock"), tag = TAG_RESTART) {
            prefs.edit().remove(mhzKey(firmware)).apply(); descents.reset(); restart(); sheet?.refresh() }
        note(tr("Seulement avec l'horloge « Auto » : un MHz choisi à la main est respecté. L'horloge ne descend pas sous le minimum mesuré du firmware, ni plus de ${AutoMhz.MAX_DOWN} fois de suite ; elle est retenue par firmware et par téléphone. Jamais pendant un enregistrement.",
            "Only with the \"Auto\" clock: a MHz picked by hand is kept. The clock does not go under the firmware's measured minimum, nor lower ${AutoMhz.MAX_DOWN} times in a row; it is kept per firmware and per phone. Never during a recording."))
    }

    private fun setClock(v: Int) { if (v != mhz) { mhz = v; fwPut("mhz", v); restart() } }

    private fun Sheet.Page.diagnosticPage() {
        val diag = Diagnostic.report(this@MainActivity) + tr("\nCapture : ", "\nCapture: ") + audio.captureStatus() + "\n" + audio.usbReport() +
            tr("\nMoteur : ", "\nEngine: ") + (if (running) Native.status() else tr("éteint", "off")) +
            tr(" (« ADPF » à la fin : l'aide du processeur tourne)", " (\"ADPF\" at the end: the CPU help is running)") +
            (if (running) FloatArray(4).also { Native.clockInfo(it) }.let { c ->
                tr("\nHorloge MIDI vers l'émulé : écart des tops ±%.1f ms à l'arrivée, ±%.1f ms joués ; retard fixe %.0f ms (+%.0f)",
                    "\nMIDI clock to the emulated FM-1: ticks spread ±%.1f ms as they came, ±%.1f ms as played; fixed delay %.0f ms (+%.0f)").format(c[0], c[1], c[3], c[2]) } else "")
        group()
        action(tr("Copier le diagnostic", "Copy the diagnostic")) {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("FM1 Mix diagnostic", diag))
            notify(tr("Diagnostic copié", "Diagnostic copied"))
        }
        group()
        text(diag, 11f, selectable = true)
    }

    private fun Sheet.Page.aboutPage() {
        group(tr("Mises à jour", "Updates"))
        if (Updates.repo().isEmpty()) note(tr("Cette édition n'a pas encore de page de versions connue : rien n'est vérifié.", "This edition has no known releases page yet: nothing is checked."))
        else {
            toggle(tr("Prévenir d'une nouvelle version", "Tell me about a new version"),
                tr("L'app lit la page des versions GitHub (${Updates.repo()}) à l'ouverture, et toutes les 12 h en arrière-plan pour une notification. Rien n'est installé tout seul.",
                    "The app reads the GitHub releases page (${Updates.repo()}) when it opens, and every 12 h in the background for a notification. Nothing is installed by itself."),
                Updates.enabled(this@MainActivity)) { on ->
                prefs.edit().putBoolean("updatesOn", on).apply()
                Updates.schedule(this@MainActivity, on)
                if (on && android.os.Build.VERSION.SDK_INT >= 33) askNotif.launch("android.permission.POST_NOTIFICATIONS")
            }
            action(tr("Vérifier maintenant", "Check now"), "v$APP_VERSION") { checkUpdate(true) }
        }
        group(tr("Atelier", "Workshop"))
        nav(tr("Atelier", "Workshop"), null, tr("Vitesse de l'émulateur à la main, essais, mesures, diagnostic", "Emulator speed by hand, trials, measures, diagnostic")) {
            sheet?.push(tr("Atelier", "Workshop")) { workshopPage() } }
        group()
        text(tr("FM1 Mix $APP_VERSION, bêta. Un FM-1 émulé sur le téléphone, mixé avec un vrai FM-1 en USB, enregistré, découpé.", "FM1 Mix $APP_VERSION, beta. An emulated FM-1 on the phone, mixed with a real FM-1 over USB, recorded, sliced."))
        group("Licences")
        info("FM1 Mix", "GPL-3.0")
        info(tr("Émulateur fm1-emu", "fm1-emu emulator"), "MIT · Joakim Eriksson")
        info(tr("Boucles : hauteur et étirement (Signalsmith Stretch, Signalsmith Linear)", "Loops: pitch and stretch (Signalsmith Stretch, Signalsmith Linear)"), "MIT · Geraint Luff / Signalsmith Audio")
        info(tr("Découpe (CHOP de SLOOP)", "Slicing (SLOOP's CHOP)"), "GPL-3.0")
        info(tr("Envoi vers LOOM-8", "Sending to LOOM-8"), "MPL-2.0 · Charles Vestal")
        info(tr("Gestionnaire de firmwares : mise à jour USB, sauvegardes, ressources", "Firmware manager: USB update, backups, resources"),
            "MPL-2.0 · Charles Vestal (fm1-base), Leo Kuroshita (Hügelton Instruments), Chris Farrell (fm-static), Kerem Kilic (Ellic Studio)")
        info(tr("m-bootloader (menu de secours, livré dans l'app)", "m-bootloader (rescue menu, shipped in the app)"), "MIT · Julius Vitkauskas")
        info(tr("Liste des firmwares", "Firmware list"), "fm1-emu, The Firmware Hub")
        info(tr("Effets du pad : code généré par Faust", "Pad effects: code generated by Faust"), tr("GRAME · bibliothèques Faust", "GRAME · Faust libraries"))
        info(tr("Filtre, Hall, Phaser, Flanger, Overdrive, Pompe", "Filter, Hall, Phaser, Flanger, Overdrive, Pump"), "MIT (STK-4.3) · Julius O. Smith III")
        info(tr("Écho, Pitch, lissages", "Echo, Pitch, smoothing"), tr("LGPL avec exception Faust · GRAME", "LGPL with the Faust exception · GRAME"))
        info(tr("Nuage diffus", "Diffuse cloud"), "GPL-2.0+ · Julian Parker, Till Bovermann")
        info(tr("Tape stop, Beat repeat, moteur du pad", "Tape stop, Beat repeat, pad engine"), "GPL-3.0 · FM1 Mix")
        info(tr("Isolateur, Cosmos, Reverb rétro, Lo-fi, Compression", "Isolator, Cosmos, Retro reverb, Lo-fi, Compression"),
            "MIT · Chris Johnson (Airwindows), Paul Walker (airwin2rack)")
        info(tr("Filtre analogique, Delay ping-pong, Ressort, Ensemble, Waveshaper, Résonateur", "Analog filter, Ping-pong delay, Spring, Ensemble, Waveshaper, Resonator"),
            "GPL-3.0+ · Surge Synth Team (sst-effects, sst-filters, sst-waveshapers, sst-basic-blocks, Surge XT)")
        info(tr("Boucle granulaire, Texture, Résonateur modal, Modulation croisée", "Granular loop, Texture, Modal resonator, Cross modulation"),
            tr("MIT · Emilie Gillet (Mutable Instruments : Clouds, Rings, Warps ; stmlib)", "MIT · Emilie Gillet (Mutable Instruments: Clouds, Rings, Warps; stmlib)"))
        info("SIMD Everywhere, {fmt}", "MIT")
        info(tr("Lecture des sons FLAC des projets", "Reading the projects' FLAC sounds"), "Apache-2.0 · Ruud van Asseldonk (claxon)")
        info(tr("Profils de faders fournis : numéros de CC relevés dans les profils de contrôleurs de QLC+ et dans le tableau MIDI publié par Arturia (MiniLab 3)", "Faders profiles that come with the app: CC numbers taken from the controller profiles of QLC+ and from the MIDI chart Arturia publishes (MiniLab 3)"), "Apache-2.0 · Q Light Controller Plus (mcallegari/qlcplus)")
        nav(tr("Code de fm1-emu", "fm1-emu's code")) { open("https://github.com/joakimeriksson/fm1-emu") }
        nav("SLOOP") { open("https://github.com/isod89/sloop-fm1") }
        nav("fm1-base") { open("https://github.com/charlesvestal/fm1-base") }
        nav("m-bootloader") { open("https://github.com/jvitkauskas/m-bootloader") }
        nav("The Firmware Hub") { open(FirmwareCatalog.HUB) }
        nav("Faust") { open("https://faust.grame.fr") }
        nav(tr("Bibliothèques Faust", "Faust libraries")) { open("https://github.com/grame-cncm/faustlibraries") }
        nav("Airwindows") { open("https://github.com/airwindows/airwindows") }
        nav("Surge Synth Team") { open("https://github.com/surge-synthesizer") }
        nav("eurorack (Emilie Gillet)") { open("https://github.com/pichenettes/eurorack") }
        nav("claxon") { open("https://github.com/ruuda/claxon") }
        note(tr("Chaque firmware reste sous la licence de son auteur (sa page dans le catalogue).", "Each firmware stays under its author's licence (its page in the catalogue)."))
        group(tr("Crédits et inspirations", "Credits and inspirations"))
        info("FM1 Mix", tr("RichAldana : le code de l'app, les effets, les boucles, le mixage", "RichAldana: the app's code, effects, loops, mixing"))
        info("RemoteFM1", tr("Quixotic7 : le protocole de panneau (PANEL MIDI) et ses profils suivent sa documentation",
            "Quixotic7: the panel protocol (PANEL MIDI) and its profiles follow its documentation"))
        info("Felucca", tr("hugelton (Hügelton Instruments) : la famille de firmwares du FM-1 ; son kit felucca-bsp définit la mise à jour USB que parle le gestionnaire",
            "hugelton (Hügelton Instruments): the FM-1 firmware family; its felucca-bsp kit defines the USB update the manager speaks"))
        info("Harbor", tr("markterm : une autre appli Android sur fm1-emu ; ses mesures ont inspiré la session ADPF (gros cœur du processeur)",
            "markterm: another Android app on fm1-emu; its measurements inspired the ADPF session (big processor core)"))
        nav(tr("FM1 Mix : code et versions", "FM1 Mix: code and releases")) { open("https://github.com/RichAldana/FM1-Studio") }
        nav("Felucca") { open("https://github.com/hugelton/Felucca") }
    }

    private fun restart() {
        if (running) { powerOff(); powerOn() }
    }

    private fun profileJson(name: String): String? {
        val user = File(File(filesDir, "profiles"), name)
        val j = if (user.exists()) user.readText()
        else runCatching { assets.open("profiles/$name").use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        return j
    }

    private fun togglePanel() {
        val s = panelRemote.state
        if (s == null) {
            notify(tr("Pas de FM-1 avec PANEL MIDI branché en USB", "No FM-1 with PANEL MIDI plugged over USB"))
            return
        }
        panelRemote.set(!s)
    }

    /** The FM-1 lent its panel (true), took it back (false) or is gone (null). */
    private fun onPanel(s: Boolean?) {
        val on = s == true
        showSwitches()
        if (on) {
            // the panel's MIDI is read by the profile made for it
            if (midiMode != 2 || profileName != PANEL_PROFILE) {
                if (beforePanel == null) beforePanel = Pair(midiMode, profileName)
                midiMode = 2
                profileName = PANEL_PROFILE
                fwPut("midiMode", 2); fwPutStr("profile", PANEL_PROFILE)
                applyMidiMode()
            }
            notify(tr("Contrôles du FM-1 → émulé", "FM-1 controls → emulated"))
        } else {
            beforePanel?.let { (m, p) ->
                midiMode = m
                profileName = p
                fwPut("midiMode", m); fwPutStr("profile", p)
                applyMidiMode()
            }
            beforePanel = null
            if (s == false) notify(tr("Contrôles rendus à LOOM-8", "Controls given back to LOOM-8"))
        }
        sheet?.refresh()
    }

    // ------------------------------------------------------------------ keyboards: found by name, or taught

    private val seenKeyboards = HashSet<String>()

    // ------------------------------------------------------------------ the sources and the set-up (Sources.kt)

    private var setup: Sources.Setup = Sources.simple()
    private val setupBank by lazy { FirmwareBank(this) }

    private fun loadSetup() { setup = Sources.decode(prefs.getString("setup", null)) ?: Sources.simple(firmwareLabel(firmware)) }
    private fun keepSetup() { prefs.edit().putString("setup", Sources.encode(setup)).apply() }

    private fun clockRole() = when (clockMaster()) { 1 -> if (multiFm1()) clockFm1() else Sources.FM1_A; 2 -> if (emuTempo() == 0) "app" else "emu-fw"; else -> "auto" }

    /** the set-up as things are now: the emulated one's name, the roles (from the settings that decide them) */
    private fun syncSetup(): Sources.Setup {
        setup.byId(Sources.EMU)?.name = firmwareLabel(firmware)
        setup.clock = clockRole()
        setup.out = if (outTarget == AudioIo.OUT_FM1) (if (multiFm1()) outFm1() else Sources.FM1_A) else "phone"
        setup.panel = if (multiFm1()) panelFm1() else Sources.FM1_A
        keepSetup()
        return setup
    }

    /** the roles of [s] put into the settings that decide them (before the machine starts: it reads them) */
    private fun applySetupRoles(s: Sources.Setup) {
        if (multiFm1() && s.clock.startsWith("fm1-") && s.byId(s.clock) != null) prefs.edit().putString("clockFm1", s.clock).apply()
        val (m, t) = when (s.clock) { Sources.FM1_A, "fm1-b", "fm1-c", "fm1-d" -> 1 to emuTempo(); "app" -> 2 to 0; "emu-fw" -> 2 to 1; else -> 0 to emuTempo() }
        prefs.edit().putInt("clockMaster", m).putInt("emuTempo", t).apply()
        val out = if (s.out == "phone") AudioIo.OUT_PHONE else AudioIo.OUT_FM1
        // (several FM-1s, beta: which FM-1 gets the sound, which lends its panel)
        if (multiFm1()) {
            if (s.out != "phone" && s.byId(s.out) != null) prefs.edit().putString("outFm1", s.out).apply()
            if (s.byId(s.panel) != null) prefs.edit().putString("panelFm1", s.panel).apply()
        }
        if (out != outTarget) setOut(out)
    }

    /** the FM-1 plugged now, as it can be found again (its serial only when the app may open it), or null */
    private fun seenFm1(): Sources.Ident? {
        val um = getSystemService(android.content.Context.USB_SERVICE) as android.hardware.usb.UsbManager
        val d = um.deviceList.values.firstOrNull { d ->
            val midi = (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == android.hardware.usb.UsbConstants.USB_CLASS_AUDIO && d.getInterface(it).interfaceSubclass == 3 }
            Fm1Id.looksLikeFm1(d.vendorId, d.productId, runCatching { d.productName ?: "" }.getOrDefault(""), midi)
        } ?: return null
        val serial = if (um.hasPermission(d)) runCatching { d.serialNumber ?: "" }.getOrDefault("") else ""
        return Sources.Ident(d.vendorId, d.productId, runCatching { d.productName ?: "" }.getOrDefault(""),
            runCatching { d.manufacturerName ?: "" }.getOrDefault(""), serial, d.deviceName)
    }

    /** now and then: the FM-1 plugged is remembered in the set-up (a new one, or the same one better known) */
    private fun watchSources() {
        val seen = seenFm1() ?: return
        val a = setup.byId(Sources.FM1_A) ?: return
        // (several FM-1s: one already kept as another is not the first one's; with one FM-1, as before)
        if (multiFm1() && Sources.usbSources(setup).size > 1 && Sources.known(setup, seen)?.let { it.id != a.id } == true) return
        val kept = a.ident
        val better = kept == null || Sources.fit(kept, seen) < 2 || (kept.serial.isEmpty() && seen.serial.isNotEmpty()) || kept.port != seen.port
        if (better) { a.ident = seen; keepSetup() }
    }

    private fun kindName(k: Int) = when (k) { Sources.KIND_EMU -> tr("émulé", "emulated"); Sources.KIND_USB -> tr("appareil USB", "USB device"); else -> tr("lecteur", "player") }

    private fun roleText(r: String) = when (r) {
        "auto" -> tr("Auto", "Auto"); "app" -> tr("L'app", "The app"); "emu-fw" -> tr("L'émulé (son firmware)", "The emulated one (its firmware)")
        "phone" -> tr("Le téléphone", "The phone"); "" -> "—"
        else -> setup.byId(r)?.name ?: r
    }

    // ------------------------------------------------------------------ several FM-1s (beta, step 1b)

    private var fmFinder: FmFinder? = null
    private var fmFound: Sources.Ident? = null
    private var fmName = ""

    private fun fm1sPlugged(): List<Sources.Ident> {
        val um = getSystemService(android.content.Context.USB_SERVICE) as android.hardware.usb.UsbManager
        return um.deviceList.values.filter { d ->
            val midi = (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == android.hardware.usb.UsbConstants.USB_CLASS_AUDIO && d.getInterface(it).interfaceSubclass == 3 }
            Fm1Id.looksLikeFm1(d.vendorId, d.productId, runCatching { d.productName ?: "" }.getOrDefault(""), midi)
        }.map { identOfUsb(it) }
    }

    private fun identOfUsb(d: android.hardware.usb.UsbDevice): Sources.Ident {
        val um = getSystemService(android.content.Context.USB_SERVICE) as android.hardware.usb.UsbManager
        return Sources.Ident(d.vendorId, d.productId, runCatching { d.productName ?: "" }.getOrDefault(""),
            runCatching { d.manufacturerName ?: "" }.getOrDefault(""),
            if (um.hasPermission(d)) runCatching { d.serialNumber ?: "" }.getOrDefault("") else "", d.deviceName)
    }

    /**
     * Several FM-1s (beta, step 1c), now and then: with the switch on and an "FM-1 B" recognised and plugged, it is
     * read by its own reader into the FM-1's strip; otherwise (and always with the switch off) nothing is read but the
     * first FM-1, as before.
     */
    private fun syncSecond() {
        val b = if (multiFm1()) setup.byId("fm1-b")?.ident else null
        if (b == null || fm1sPlugged().none { Sources.sameDevice(b, it) }) { audio.setSecond(null); return }
        Native.ext2Gain(prefs.getInt("ext2Gain", 100) / 100f)
        audio.setSecond { d -> Sources.sameDevice(b, identOfUsb(d)) }
    }

    // ------------------------------------------------------------------ targets (beta, step 1d)

    /** the FM-1 that gets the sound when the output is "FM-1", the one that lends its panel (ids; FM-1 A by default) */
    private fun outFm1() = prefs.getString("outFm1", Sources.FM1_A)?.takeIf { setup.byId(it) != null } ?: Sources.FM1_A
    private fun panelFm1() = prefs.getString("panelFm1", Sources.FM1_A)?.takeIf { setup.byId(it) != null } ?: Sources.FM1_A
    private var lastOutDev = -2
    private var lastPanel = ""

    /** the plugged FM-1s in the order Android numbers them (bus, then device: the order they were plugged in) */
    private fun pluggedInOrder(): List<Sources.Ident> = fm1sPlugged().sortedBy { usbOrder(it.port) }
    private fun usbOrder(path: String): Long { val p = path.split('/').mapNotNull { it.toLongOrNull() }; return (p.getOrNull(p.size - 2) ?: 0) * 1000 + (p.lastOrNull() ?: 0) }
    private fun cardOf(d: android.media.AudioDeviceInfo): Int =
        Regex("card=(\\d+)").find(runCatching { d.address ?: "" }.getOrDefault(""))?.groupValues?.get(1)?.toIntOrNull() ?: 99

    /**
     * The output Android offers for the FM-1 [id]. Android does not say which USB device an output is: its sound
     * cards are numbered in the order the FM-1s were plugged in, like the USB devices, so the n-th of each are paired
     * (to check by ear: beta). One output only: that one, whichever FM-1 it is.
     */
    private fun outputOf(id: String, outs: List<android.media.AudioDeviceInfo>): android.media.AudioDeviceInfo? {
        if (outs.size <= 1) return outs.firstOrNull()
        val d = setup.byId(id)?.ident ?: return null
        val order = pluggedInOrder()
        if (order.size != outs.size) return null
        val i = order.indexOfFirst { Sources.sameDevice(d, it) }
        return if (i < 0) null else outs.sortedBy { cardOf(it) }[i]
    }

    /** the FM-1 that leads when "an FM-1 leads" (step 2) */
    private fun clockFm1() = prefs.getString("clockFm1", Sources.FM1_A)?.takeIf { setup.byId(it) != null } ?: Sources.FM1_A
    private var lastClockKey = ""

    private fun isFm1Usb(d: android.hardware.usb.UsbDevice): Boolean {
        val midi = (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == android.hardware.usb.UsbConstants.USB_CLASS_AUDIO && d.getInterface(it).interfaceSubclass == 3 }
        return Fm1Id.looksLikeFm1(d.vendorId, d.productId, runCatching { d.productName ?: "" }.getOrDefault(""), midi)
    }

    /**
     * Several FM-1s (beta, step 2): one clock. Only the leading FM-1's clock is heard (the others' taken out); when an
     * FM-1 leads, its clock, Start and Stop go to the other FM-1s; when the app leads and sends its clock, it goes to
     * all of them. Off: nothing of this.
     */
    private fun applyClock() {
        if (!multiFm1()) {
            if (midi.clockFrom != null) { midi.clockFrom = null; midi.relay = null; clockOut.targets = null; clockOut.panelIsTarget = false; lastClockKey = ""; midi.connect(ui) }
            return
        }
        val lead = clockFm1()
        val li = setup.byId(lead)?.ident
        val fm1Leads = clockMaster() == 1
        val isLead = { d: android.hardware.usb.UsbDevice -> li != null && Sources.sameDevice(li, identOfUsb(d)) }
        val key = "$lead|$fm1Leads|${li?.port}"
        midi.clockFrom = { info -> FmFinder.usbOf(info)?.let { !isFm1Usb(it) || isLead(it) } ?: true }
        midi.relay = if (fm1Leads) { b, t -> clockOut.relay(b, t) } else null
        val pi = setup.byId(panelFm1())?.ident
        val panelLinked = panelRemote.linked
        clockOut.panelIsTarget = panelLinked && !(fm1Leads && panelFm1() == lead)
        clockOut.targets = { info ->
            FmFinder.usbOf(info)?.let { d ->
                isFm1Usb(d) && !(fm1Leads && isLead(d)) && !(panelLinked && pi != null && Sources.sameDevice(pi, identOfUsb(d)))
            } ?: false
        }
        if (key != lastClockKey) { lastClockKey = key; midi.connect(ui) }
    }

    // ------------------------------------------------------------------ the output switch's fan (beta, step 2b)

    private var fan: FanView? = null

    /** the FM-1s for the fan: those known (beta, at least two plugged), the absent ones dim */
    private fun fanItems(): List<FanView.Item> {
        if (!multiFm1()) return emptyList()
        val plugged = fm1sPlugged()
        val items = Sources.usbSources(setup).map { src ->
            val d = src.ident
            FanView.Item(src.id, src.name, d != null && plugged.any { Sources.sameDevice(d, it) })
        }
        return if (items.count { it.usable } >= 2) items else emptyList()
    }

    private fun openFan() {
        val items = fanItems()
        if (items.isEmpty()) return
        val loc = IntArray(2); outSwitch.getLocationOnScreen(loc)
        val f = FanView(this, loc[0] + outSwitch.width / 2f, loc[1] + outSwitch.height.toFloat(), items)
        (window.decorView as android.view.ViewGroup).addView(f, android.view.ViewGroup.LayoutParams(-1, -1))
        fan = f
    }

    /** the finger let go at ([x], [y]) (x < 0: cancelled): on an FM-1, it gets the sound, and the output goes to it */
    private fun closeFan(x: Float, y: Float) {
        val f = fan ?: return
        fan = null
        (window.decorView as android.view.ViewGroup).removeView(f)
        val k = if (x < 0) -1 else f.at(x, y)
        if (k < 0) return
        val it = f.items[k]
        prefs.edit().putString("outFm1", it.id).apply()
        lastOutDev = -2
        if (outTarget != AudioIo.OUT_FM1) setOut(AudioIo.OUT_FM1)
        syncSetup(); applyTargets()
        notify(tr("Son : ", "Sound: ") + it.name)
    }

    /** the targets put to work: off (one FM-1), nothing is chosen, as before */
    private fun applyTargets() {
        outSwitch.holdMs = if (fanItems().isNotEmpty()) 1500L else 0L
        applyClock()
        if (!multiFm1()) {
            if (audio.outPick != null) { audio.outPick = null; audio.route() }
            if (panelRemote.pick != null) { panelRemote.pick = null; lastPanel = ""; repickPanel() }
            return
        }
        val o = outFm1()
        audio.outPick = { outs -> outputOf(o, outs) }
        val dev = audio.currentOutputId()
        if (dev != lastOutDev) { lastOutDev = dev; audio.route() }
        val p = panelFm1()
        val pd = setup.byId(p)?.ident
        panelRemote.pick = if (pd == null) null else { info -> FmFinder.usbOf(info)?.let { Sources.sameDevice(pd, identOfUsb(it)) } == true }
        if (p != lastPanel) { lastPanel = p; repickPanel() }
    }

    /** the panel's link let go, then looked for again (the FM-1 chosen) */
    private fun repickPanel() {
        if (fwHeld) return
        panelRemote.stop()
        ui.postDelayed({ if (!fwHeld) panelRemote.start() }, 800)
    }

    private fun Sheet.Page.targetsPage() {
        val sh = sheet
        val fm1s = Sources.usbSources(setup)
        group(tr("Sortie du son (quand elle est sur « FM-1 »)", "Sound output (when it is on \"FM-1\")"))
        for (src in fm1s) choice(src.name, null, outFm1() == src.id) {
            prefs.edit().putString("outFm1", src.id).apply(); syncSetup(); lastOutDev = -2; applyTargets(); sh?.refresh() }
        val outs = audio.fm1Outputs().size
        note(if (outs <= 1 && fm1s.size > 1) tr("Android n'offre qu'une sortie FM-1 sur ce téléphone : le son va sur celle-là, quel que soit le choix. Le pilote de l'app saura envoyer le son à un FM-1 choisi à l'étape 3.",
                "Android offers only one FM-1 output on this phone: the sound goes there whatever the choice. The app's driver will send the sound to a chosen FM-1 at step 3.")
            else tr("Android offre $outs sorties FM-1. Il ne dit pas laquelle est quel FM-1 : l'app les apparie dans l'ordre où ils ont été branchés. Vérifie à l'oreille.",
                "Android offers $outs FM-1 outputs. It does not say which is which FM-1: the app pairs them in the order they were plugged in. Check by ear."))
        group(tr("PANEL MIDI (le FM-1 qui prête son panneau)", "PANEL MIDI (the FM-1 lending its panel)"))
        for (src in fm1s) choice(src.name, null, panelFm1() == src.id) {
            prefs.edit().putString("panelFm1", src.id).apply(); syncSetup(); applyTargets(); sh?.refresh() }
        note(tr("Les touches de tous les FM-1 jouent l'émulé, comme avant. Le flashage se choisira à l'étape 5.",
            "The keys of every FM-1 play the emulated one, as before. Flashing will be chosen at step 5."))
        group(tr("Horloge (quand « un FM-1 mène » le tempo)", "Clock (when \"an FM-1 leads\" the tempo)"))
        for (src in fm1s) choice(src.name, null, clockFm1() == src.id) {
            prefs.edit().putString("clockFm1", src.id).apply(); syncSetup(); applyTargets(); sh?.refresh() }
        note(tr("Seule l'horloge de ce FM-1 est écoutée ; son horloge, Start et Stop sont renvoyés aux autres FM-1, qui suivent. Quand l'app mène et envoie son horloge (Tempo), elle va à tous les FM-1. Les autres FM-1 doivent être réglés pour suivre l'horloge MIDI.",
            "Only this FM-1's clock is heard; its clock, Start and Stop are sent on to the other FM-1s, which follow. When the app leads and sends its clock (Tempo), it goes to every FM-1. The other FM-1s must be set to follow the MIDI clock."))
    }

    private fun secondLine(): String {
        if (!audio.secondActive) return audio.secondStatus().ifEmpty { tr("pas lu", "not read") }
        val v = FloatArray(4); Native.ext2Info(v)
        return audio.secondStatus() + tr(" · file %.0f ms · %d coupures".format(v[2], v[0].toInt()), " · queue %.0f ms · %d dropouts".format(v[2], v[0].toInt()))
    }

    private fun stopFmFinder() { fmFinder?.stop(); fmFinder = null }

    private fun Sheet.Page.myFm1Page() {
        val sh = sheet
        val plugged = fm1sPlugged()
        group(tr("Mes FM-1", "My FM-1s"))
        for (src in Sources.usbSources(setup)) {
            val d = src.ident
            val here = d != null && plugged.any { Sources.sameDevice(d, it) || (src.id == Sources.FM1_A && plugged.size == 1) }
            nav(src.name, if (here) tr("branché", "plugged") else tr("pas branché", "not plugged"),
                if (d == null) tr("jamais vu", "never seen") else d.shown() + (if (d.port.isNotEmpty()) " · " + d.port else "")) {
                sh?.push(src.name) { fm1Page(src.id) } }
        }
        group()
        val next = Sources.nextFm1Id(setup)
        if (next != null) action(tr("Ajouter un FM-1…", "Add an FM-1…"), tr("Branche-le, puis appuie sur une touche", "Plug it in, then press a key on it")) {
            fmFound = null; fmName = ""; sh?.push(tr("Ajouter un FM-1", "Add an FM-1")) { fm1AddPage() } }
        else note(tr("Quatre FM-1 au plus.", "Four FM-1s at most."))
        note(tr("Les FM-1 se ressemblent tous pour l'USB : on les distingue par la touche que tu presses sur chacun, et par la prise du hub où il est branché. Si tu le changes de prise, refais la reconnaissance. Étape en préparation : le son, le panneau MIDI et le flashage se choisiront dans les étapes suivantes.",
            "All FM-1s look alike to USB: they are told apart by the key you press on each, and by the hub socket they are plugged in. If you move one to another socket, recognise it again. Work in progress: the sound, the MIDI panel and the flashing will be chosen in the next steps."))
    }

    private fun Sheet.Page.fm1Page(id: String) {
        val sh = sheet
        val src = setup.byId(id) ?: return
        group(src.name)
        info(tr("Identité", "Identity"), src.ident?.shown() ?: tr("jamais vu", "never seen"))
        src.ident?.takeIf { it.port.isNotEmpty() }?.let { info(tr("Prise USB", "USB socket"), it.port) }
        if (id == "fm1-b") {
            info(tr("Lecture du son", "Sound reading"), secondLine())
            slider(tr("Niveau dans la tranche FM-1", "Level in the FM-1 strip"), prefs.getInt("ext2Gain", 100), 0, 200, { "$it %" }) {
                prefs.edit().putInt("ext2Gain", it).apply(); Native.ext2Gain(it / 100f) }
            note(tr("En attendant sa propre tranche du mixeur (étape 4), le FM-1 B s'ajoute à la tranche FM-1 : même EQ, balance et effet, et il est dans l'enregistrement « FM-1 ». Il est lu par le pilote de l'app (Android demande l'accès une fois).",
                "Until it has its own mixer strip (step 4), FM-1 B joins the FM-1 strip: same EQ, balance and effect, and it is in the \"FM-1\" recording. It is read by the app's driver (Android asks for access once)."))
            action(tr("Actualiser", "Refresh")) { syncSecond(); sh?.refresh() }
        } else if (id != Sources.FM1_A) note(tr("Les FM-1 C et D seront lus à l'étape 4.", "FM-1 C and D will be read at step 4."))
        action(tr("Renommer…", "Rename…")) {
            askName(src.name) { n -> src.name = n; keepSetup(); sh?.refresh() }
        }
        if (id != Sources.FM1_A) action(tr("Oublier ce FM-1", "Forget this FM-1"), tr("Ses rôles retournent au premier FM-1", "Its roles go back to the first FM-1"), danger = true) {
            Sources.removeFm1(setup, id); keepSetup(); watchSources(); sh?.pop()
        }
    }

    private fun Sheet.Page.fm1AddPage() {
        val sh = sheet
        val found = fmFound
        if (found == null) {
            group(tr("Reconnaître un FM-1", "Recognise an FM-1"))
            text(tr("1. Branche le FM-1 (sur le hub).\n2. Appuie sur une touche de ce FM-1.", "1. Plug the FM-1 in (on the hub).\n2. Press a key on this FM-1."))
            info(tr("État", "State"), tr("en attente d'une touche…", "waiting for a key…"))
            if (fmFinder?.running != true) {
                val f = FmFinder(this@MainActivity)
                f.onHeard = { d -> fmFound = d; stopFmFinder(); sheet?.refresh() }
                fmFinder = f
                f.start(ui)
            }
            action(tr("Annuler", "Cancel")) { stopFmFinder(); sh?.pop() }
            return
        }
        val old = Sources.known(setup, found)
        group(tr("Touche reçue", "Key received"))
        info(tr("Appareil", "Device"), found.shown())
        if (found.port.isNotEmpty()) info(tr("Prise USB", "USB socket"), found.port)
        if (old != null) {
            info(tr("Déjà connu comme", "Already known as"), old.name)
            action(tr("Terminer", "Done")) { sh?.pop() }
        } else if (Sources.nextFm1Id(setup) == null) {
            note(tr("Quatre FM-1 au plus.", "Four FM-1s at most."))
        } else {
            val first = setup.byId(Sources.FM1_A)?.ident
            // (the first FM-1 never seen: this one is it)
            if (first == null) note(tr("Le premier FM-1 n'a jamais été vu : celui-ci sera enregistré comme lui.", "The first FM-1 was never seen: this one will be recorded as it."))
            val nm = fmName.ifEmpty { if (first == null) setup.byId(Sources.FM1_A)?.name ?: "FM-1" else "FM-1 " + Sources.nextFm1Id(setup)!!.last().uppercaseChar() }
            info(tr("Nom", "Name"), nm)
            action(tr("Changer le nom…", "Change the name…")) { askName(nm) { n -> fmName = n; sh?.refresh() } }
            action(tr("Enregistrer", "Save")) {
                if (first == null) { setup.byId(Sources.FM1_A)?.let { it.ident = found; it.name = nm } }
                else Sources.addFm1(setup, nm, found)
                keepSetup(); watchSources()
                notify(tr("« $nm » enregistré.", "\"$nm\" saved."))
                sh?.pop()
            }
        }
        action(tr("Recommencer", "Start again")) { fmFound = null; fmName = ""; sh?.refresh() }
    }

    private fun askName(cur: String, done: (String) -> Unit) {
        val field = EditText(this).apply { setText(cur); setSelectAllOnFocus(true); isSingleLine = true }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) }
        AlertDialog.Builder(this).setTitle(tr("Nom du FM-1", "FM-1 name")).setView(box)
            .setPositiveButton(tr("OK", "OK")) { _, _ -> done(field.text.toString().trim().take(24).ifEmpty { cur }) }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    /** several FM-1s (beta): off by default; off, the app is exactly what it is with one FM-1 (docs/MULTI-SOURCES.md, G1) */
    private fun multiFm1() = prefs.getBoolean("multiFm1", false)

    private fun Sheet.Page.sourcesPage() {
        val sh = sheet
        syncSetup()
        val seen = seenFm1()
        group(tr("Les sources", "The sources"))
        for (src in setup.sources) {
            val sub = when (src.kind) {
                Sources.KIND_USB -> {
                    val d = src.ident
                    val plugged = seen != null && d != null && Sources.fit(d, seen) >= 1
                    (if (d == null) tr("jamais vu", "never seen") else d.shown()) + " · " +
                        (if (plugged) tr("branché", "plugged") else tr("pas branché", "not plugged")) +
                        (if (d != null && d.serial.isEmpty()) tr(" · sans numéro de série connu", " · no serial number known") else "")
                }
                else -> kindName(src.kind)
            }
            info(src.name, sub)
        }
        group(tr("Les rôles", "The roles"))
        info(tr("Qui donne le tempo", "Who keeps time"), roleText(setup.clock))
        info(tr("Où va le mix", "Where the mix goes"), roleText(setup.out))
        info(tr("Qui prête son panneau", "Who lends its panel"), roleText(setup.panel))
        note(tr("Les rôles se changent là où ils se règlent : Tempo, Sortie, MIDI. Le volume, l'EQ et la balance de chaque source restent dans le Mixeur.",
            "The roles are changed where they are set: Tempo, Output, MIDI. Each source's volume, EQ and balance stay in the Mixer."))
        group(tr("Plusieurs FM-1", "Several FM-1s"))
        toggle(tr("Plusieurs FM-1 (bêta)", "Several FM-1s (beta)"),
            tr("Jusqu'à 4 FM-1 en même temps. En préparation : pour l'instant, cela ne change rien", "Up to 4 FM-1s at once. In preparation: for now, it changes nothing"),
            multiFm1(), tag = tr("bêta", "beta")) { prefs.edit().putBoolean("multiFm1", it).apply(); syncSecond(); applyTargets(); syncSetup(); sh?.refresh() }
        if (multiFm1()) nav(tr("Mes FM-1", "My FM-1s"), "${Sources.usbSources(setup).size}", tag = tr("bêta", "beta")) {
            sh?.push(tr("Mes FM-1", "My FM-1s")) { myFm1Page() } }
        if (multiFm1() && Sources.usbSources(setup).size > 1) nav(tr("Cibles", "Targets"),
            tr("son : ", "sound: ") + (setup.byId(outFm1())?.name ?: "") + tr(" · panel : ", " · panel: ") + (setup.byId(panelFm1())?.name ?: ""), tag = tr("bêta", "beta")) {
            sh?.push(tr("Cibles", "Targets")) { targetsPage() } }
        group(tr("Le set-up", "The set-up"))
        action(tr("Enregistrer le set-up…", "Save the set-up…")) { saveSetupDialog() }
        action(tr("Charger un set-up…", "Load a set-up…")) { sh?.push(tr("Charger un set-up", "Load a set-up")) { loadSetupPage() } }
        action(tr("Oublier le set-up", "Forget the set-up"), tr("Les sources retenues et leurs noms ; le FM-1 branché sera reconnu de nouveau", "The sources kept and their names; the plugged FM-1 will be recognised again"), danger = true) {
            setup = Sources.simple(firmwareLabel(firmware)); syncSetup(); watchSources(); sh?.refresh()
            notify(tr("Set-up oublié.", "Set-up forgotten."))
        }
        note(tr("Dans Documents/FM1 Mix/Set-ups. Le set-up est aussi gardé dans chaque projet. Plusieurs FM-1 à la fois viendront plus tard (lot 6).",
            "In Documents/FM1 Mix/Set-ups. The set-up is kept in each project too. Several FM-1s at once come later (lot 6)."))
    }

    private fun saveSetupDialog() {
        val field = EditText(this).apply { setText(tr("Mon set-up", "My set-up")); setSelectAllOnFocus(true); isSingleLine = true }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle(tr("Nom du set-up", "Set-up name"))
            .setView(box)
            .setPositiveButton(tr("Enregistrer", "Save")) { _, _ ->
                val nm = FirmwareBank.clean(field.text.toString().trim().ifEmpty { tr("Mon set-up", "My set-up") })
                val txt = Sources.encode(syncSetup())
                saver.execute {
                    val r = runCatching { setupBank.write(FirmwareBank.SETUPS, "$nm.fm1setup", txt.toByteArray()) }
                    ui.post { notify(if (r.isSuccess) tr("Set-up « $nm » enregistré.", "Set-up \"$nm\" saved.") else tr("Enregistrement impossible : ", "Cannot save: ") + r.exceptionOrNull()?.message, true) }
                }
            }
            .setNegativeButton(tr("Annuler", "Cancel"), null)
            .show()
        field.requestFocus()
    }

    private fun Sheet.Page.loadSetupPage() {
        val sh = sheet
        val list = runCatching { setupBank.setups() }.getOrDefault(emptyList())
        group()
        if (list.isEmpty()) note(tr("Aucun set-up dans Documents/FM1 Mix/Set-ups.", "No set-up in Documents/FM1 Mix/Set-ups."))
        for (it in list) nav(it.name.removeSuffix(".fm1setup"), java.text.DateFormat.getDateInstance().format(java.util.Date(it.at))) {
            val s = runCatching { Sources.decode(String(setupBank.read(it.uri))) }.getOrNull()
            if (s == null) { notify(tr("Ce fichier n'est pas un set-up.", "That file is not a set-up."), true); return@nav }
            useSetup(s, tr("Set-up « ${it.name.removeSuffix(".fm1setup")} » chargé.", "Set-up \"${it.name.removeSuffix(".fm1setup")}\" loaded."))
            sh?.pop(); sh?.refresh()
        }
    }

    /** a set-up from a file or a project: its names and roles; says when its FM-1 is not the one plugged */
    private fun useSetup(s: Sources.Setup, said: String?) {
        val kept = s.byId(Sources.FM1_A)?.ident
        val seen = seenFm1()
        setup = s
        applySetupRoles(s)
        syncSetup()
        watchSources()
        val other = kept != null && seen != null && Sources.fit(kept, seen) < 2
        val msg = if (other) tr("Le set-up attendait « ${kept!!.product} » ; branché : « ${seen!!.product} ». Il est retenu à sa place.",
            "The set-up expected \"${kept!!.product}\"; plugged: \"${seen!!.product}\". It is kept instead.") else null
        listOfNotNull(said, msg).joinToString(" ").takeIf { it.isNotEmpty() }?.let { notify(it, true) }
    }

    // ------------------------------------------------------------------ measuring what each function costs (Perf.kt)

    // ---- the feasibility test (Feasibility.kt)

    private fun thermal(): Int = runCatching { (getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).currentThermalStatus }.getOrDefault(-1)
    private fun fastCores() = Feasibility.fastCores(Perf.freqs())

    /** firmware [fw]'s clock (MHz), as it would start */
    private fun mhzFor(fw: String): Int {
        val m = prefs.getInt(fwKey("mhz", fw), 240)
        if (m != MHZ_AUTO) return m
        val min = entryOf(fw)?.minMhz ?: return 240
        return minOf(240, maxOf(80, (min * 5 / 4 + 9) / 10 * 10))
    }

    /** an emulator's cost per MHz: [fw]'s own when measured, else any firmware's */
    private fun perMhz(fw: String): Float? = prefs.getFloat(fwKey("perfMhz", fw), -1f).takeIf { it > 0f } ?: prefs.getFloat("perfMhz", -1f).takeIf { it > 0f }

    private var checkGen = 0
    private var live = Feasibility.Live(LIVE_SEC.toFloat())

    private fun headroom(): Float = runCatching {
        (getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).getThermalHeadroom(10)
    }.getOrDefault(Float.NaN).let { if (it.isNaN()) -1f else it }

    /**
     * The feasibility test, live: 2.5 s after a start (the start itself is not judged), then a window every
     * [LIVE_SEC] s while the machine runs. Each window gives the emulator's and the audio thread's load, the
     * dropouts heard and the phone's heat to [Feasibility.Live], whose held verdict is said when it changes and kept
     * for the settings page. The limits are the same for any phone (Feasibility.kt). A measure from the settings
     * page, or the effects bench, pauses it.
     */
    private fun sessionCheck() {
        if (!prefs.getBoolean("feasCheck", true)) return
        val gen = ++checkGen
        live = Feasibility.Live(LIVE_SEC.toFloat())
        lastVerdict = null
        val v = FloatArray(Perf.SIZE)
        var u0 = 0L
        var said = Feasibility.UNKNOWN
        fun window() {
            if (gen != checkGen || !running || !prefs.getBoolean("feasCheck", true)) return
            if (measuring || benching) { Native.perfTake(v); u0 = Feasibility.underruns(Native.status()); ui.postDelayed({ window() }, LIVE_SEC * 1000L); return }
            Native.perfTake(v)
            val u = Feasibility.underruns(Native.status())
            val du = (u - u0).toInt().coerceAtLeast(0)
            u0 = u
            val mhzNow = clockFor(firmware)
            if (v[Perf.EMU] > 0f) {
                // the cost per MHz, kept to judge a firmware not loaded yet (a blend of the last windows: a lull or a peak does not rule it)
                val pm = v[Perf.EMU] / mhzNow
                val old = prefs.getFloat(fwKey("perfMhz"), -1f)
                val blend = if (old > 0f) 0.7f * old + 0.3f * pm else pm
                prefs.edit().putFloat(fwKey("perfMhz"), blend).putFloat("perfMhz", blend).putFloat("perfEmu", live.emu).putFloat("perfAudio", live.audio).apply()
            }
            val verdict = live.add(v[Perf.EMU], v[Perf.BLOCK], du, fastCores(), thermal(), headroom())
            if (TestLog.enabled()) midi.takeSeen().takeIf { it.isNotEmpty() }?.let {
                TestLog.add("MIDI reçu (mode ${MIDI_MODES[midiMode].first}, panneau ${when (panelRemote.state) { true -> "prêté"; false -> "rendu"; null -> "—" }}) : $it")
            }
            if (TestLog.enabled() && ++logTick % 6 == 0) {
                // (every half minute: the speed, the load, where the emulator runs, the heat, the dropouts)
                val core = (0 until 16).maxByOrNull { v[Perf.HOST + it] }?.takeIf { v[Perf.HOST + it] >= 0.5f }
                TestLog.add("fenêtre : vitesse " + "%.2f×".format(v[Perf.SPEED]).replace('.', ',') + " (bas " + "%.2f×".format(v[Perf.SPEED + 1]).replace('.', ',') + ")" +
                    " · émulateur ${Perf.pct(v[Perf.EMU])} · cœur 1 ${Perf.pct(v[Perf.CORE1])} · fil audio ${Perf.pct(v[Perf.BLOCK])}" +
                    (core?.let { " · sur le cœur $it" } ?: "") + (if (v[Perf.WORKER] > 0f) " · fil du cœur 1 ${Perf.pct(v[Perf.WORKER])}" else "") +
                    " · chaleur ${thermal()} (marge ${"%.2f".format(headroom())}) · coupures +$du · verdict ${verdict.level}")
            }
            lastVerdict = verdict
            if (verdict.level != said) {
                // said when it changes (the first time, only if not green: a phone that copes needs no message)
                if (said != Feasibility.UNKNOWN || verdict.level != Feasibility.GREEN) {
                    val rec = if (verdict.level >= Feasibility.ORANGE) Feasibility.recommendedMhz(perMhz(firmware))?.takeIf { it < mhzNow }?.let {
                        tr(" Baisse l'horloge à $it MHz (Réglages › Machine › Horloge).", " Lower the clock to $it MHz (Settings › Machine › Clock).") } ?: "" else ""
                    notify(tr("Session ", "Session ") + Feasibility.said(verdict) + rec, true)
                }
                said = verdict.level
            }
            ui.postDelayed({ window() }, LIVE_SEC * 1000L)
        }
        ui.postDelayed({
            if (gen != checkGen || !running) return@postDelayed
            Native.perfTake(v)                                   // (from now: the start is past)
            u0 = Feasibility.underruns(Native.status())
            ui.postDelayed({ window() }, LIVE_SEC * 1000L)
        }, 2500)
    }

    private var lastVerdict: Feasibility.Verdict? = null
    private var logTick = 0

    /** what loading [fw] instead of the firmware playing would ask; null when nothing was measured yet */
    private fun predictFor(fw: String): Feasibility.Verdict? {
        val emu = Feasibility.atMhz(perMhz(fw), mhzFor(fw)) ?: return null
        val audio = prefs.getFloat("perfAudio", 0f)
        return Feasibility.judge(Feasibility.Input(listOf(emu), audio, fastCores(), 0, thermal()))
    }

    /** a second emulator beside the one playing (the same firmware), estimated from the last measure */
    private fun secondEmuVerdict(): Feasibility.Verdict? {
        val emu = prefs.getFloat("perfEmu", -1f).takeIf { it > 0f } ?: return null
        val audio = prefs.getFloat("perfAudio", 0f)
        return Feasibility.judge(Feasibility.Input(listOf(emu, emu), audio * 1.2f, fastCores(), 0, thermal()))
    }

    /** before loading [fw]: orange or red, the user chooses (even in red); green or never measured, at once */
    private fun confirmLoad(fw: String, then: () -> Unit) {
        val v = if (prefs.getBoolean("feasCheck", true)) predictFor(fw) else null
        if (v == null || v.level == Feasibility.GREEN) { then(); return }
        AlertDialog.Builder(this)
            .setTitle(tr("Test de faisabilité : ", "Feasibility test: ") + Feasibility.word(v.level))
            .setMessage(tr("D'après les mesures de ce téléphone, ${firmwareLabel(fw)} serait ", "From this phone's measures, ${firmwareLabel(fw)} would be ") +
                Feasibility.said(v).substringAfter(": ").substringAfter(" : ") + ".\n\n" +
                tr("Le son peut craquer. Baisser son horloge (Réglages › Machine › Horloge) le soulage.", "The sound may crackle. Lowering its clock (Settings › Machine › Clock) eases it."))
            .setPositiveButton(tr("Charger quand même", "Load anyway")) { _, _ -> then() }
            .setNegativeButton(tr("Annuler", "Cancel"), null)
            .show()
    }

    private var measuring = false
    private var benching = false

    private fun perfDevice() = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}" +
        (if (android.os.Build.VERSION.SDK_INT >= 31) " · ${android.os.Build.SOC_MODEL}" else "") + " · Android ${android.os.Build.VERSION.RELEASE}"

    /** what plays now, said in the report */
    private fun perfContext(): List<String> {
        val c = ArrayList<String>()
        c.add(firmwareLabel(firmware) + " · " + clockName())
        c.add(tr("cœur 1 accéléré : toujours", "core 1 boost: always"))
        c.add(tr("cœur 1 sur son fil : ", "core 1 on its thread: ") + if (prefs.getBoolean("core1Par", true)) tr("oui", "yes") else tr("non", "no"))
        c.add(tr("calcul 64 bits accéléré : toujours", "faster 64-bit maths: always"))
        c.add(tr("filtres 64 bits compilés : toujours", "compiled 64-bit filters: always"))
        val fx = (0 until FxState.TRACKS).filter { FxState.selected[it] >= 0 }.map { t ->
            (FxState.catalog?.let { cat -> cat.all.getOrNull(FxState.selected[t])?.let { cat.shown(it.label) } } ?: "?") + " (" + FxState.name(t) + ")" }
        if (fx.isNotEmpty()) c.add(tr("effets : ", "effects: ") + fx.joinToString(", "))
        if (recorder.recording) c.add(tr("enregistrement", "recording"))
        if (outTarget == AudioIo.OUT_FM1) c.add(tr("sortie sur le FM-1", "output on the FM-1"))
        else c.add(tr("sortie : ", "output: ") + audio.outputName() + audio.nativeSummary().let { if (it.isEmpty()) " · AudioTrack 44,1 kHz (${audio.trackBufferFrames} trames, ${audio.trackUnderruns} " + tr("coupures", "dropouts") + ")" + audio.nativeError.let { e -> if (e.isEmpty()) "" else " ($e)" } else " · $it" })
        c.add(if (lowLatency) tr("latence basse", "low latency") else tr("latence normale", "normal latency"))
        if (multiFm1() && audio.secondActive) c.add(tr("FM-1 B (bêta) : ", "FM-1 B (beta): ") + secondLine())
        val ql = FloatArray(2); Native.queuesLearned(ql)
        val learn = { v: Float -> if (v > 0f) "%.0f ms".format(v) else tr("en cours", "learning") }
        c.add(tr("files apprises : émulé ${learn(ql[0])}, FM-1 ${learn(ql[1])}", "queues learned: emulated ${learn(ql[0])}, FM-1 ${learn(ql[1])}"))
        return c
    }

    /** a measure of [secs] seconds of what plays now: kept, then shown */
    private fun measure(secs: Int) {
        if (!running) { notify(tr("Allume d'abord la machine.", "Turn the machine on first.")); return }
        if (measuring) return
        measuring = true
        val v = FloatArray(Perf.SIZE)
        Crumb.mark("measure: start"); TestLog.add("Mesure ${secs} s : début")
        Native.perfProfile(true)
        Crumb.mark("measure: profiling on")
        Native.perfTake(v)          // (from now)
        Crumb.mark("measure: counters taken")
        notify(tr("Mesure pendant $secs s : joue comme d'habitude…", "Measuring for $secs s: play as usual…"), true)
        sheet?.refresh()
        ui.postDelayed({
            measuring = false
            Crumb.mark("measure: end")
            Native.perfProfile(false)
            Crumb.mark("measure: profiling off")
            if (!running) { sheet?.refresh(); return@postDelayed }
            Native.perfTake(v)
            Crumb.mark("measure: counters read")
            val txt = Perf.report(v, audio.outLatencyMs(), perfContext(), perfDevice())
            Crumb.mark("measure: report made")
            TestLog.block("MESURE ${secs} s", txt)
            Crumb.mark("ready")
            prefs.edit().putString("perfLast", txt).putFloat("perfEmu", v[Perf.EMU]).putFloat("perfAudio", v[Perf.BLOCK]).apply()
            notify(tr("Mesure faite : émulateur ${Perf.pct(v[Perf.EMU])}, fil audio ${Perf.pct(v[Perf.BLOCK])}.", "Measured: emulator ${Perf.pct(v[Perf.EMU])}, audio thread ${Perf.pct(v[Perf.BLOCK])}."), true)
            sheet?.refresh()
        }, secs * 1000L)
    }

    /** every effect alone, off the screen's thread: kept, then shown */
    private fun benchEffects() {
        if (benching) return
        benching = true
        notify(tr("Banc d'essai des effets : quelques secondes…", "Effects bench: a few seconds…"), true)
        sheet?.refresh()
        val json = runCatching { assets.open("fx_profiles.json").use { it.readBytes().toString(Charsets.UTF_8) } }.getOrDefault("[]")
        Thread {
            val txt = Native.fxBench(json, 1f)
            ui.post {
                benching = false
                if (txt.startsWith("error")) notify(txt, true)
                else { prefs.edit().putString("perfFx", txt).apply(); notify(tr("Banc d'essai fait.", "Bench done."), true) }
                sheet?.refresh()
            }
        }.apply { priority = Thread.NORM_PRIORITY }.start()
    }

    private fun Sheet.Page.perfPage() {
        group(tr("Journal de test", "Test journal"))
        toggle(tr("Enregistrer le journal", "Record the journal"),
            tr("Tant que c'est activé, l'app note toute seule, ligne après ligne, ce qu'il faut pour un test : démarrages et options, vitesse et chaleur toutes les 30 s, chaque mesure en entier, et la cause d'un plantage. À la fin de ta séquence : « Copier le journal », puis colle-le ici.",
                "While it is on, the app notes by itself, line by line, what a test needs: starts and options, speed and heat every 30 s, each measure in full, and the cause of a crash. At the end of your sequence: \"Copy the journal\", then paste it here."),
            TestLog.enabled()) {
            prefs.edit().putBoolean("testLog", it).apply(); TestLog.setEnabled(it)
            if (it) { TestLog.add("=== Journal activé · FM1 Mix $APP_VERSION · ${perfDevice()} · ${Perf.cores()}"); if (running) TestLog.block("Machine en marche", perfContext().joinToString("\n")) }
            sheet?.refresh()
        }
        if (TestLog.size() > 0) {
            info(tr("Journal", "Journal"), "${TestLog.size() / 1024 + 1} Ko")
            action(tr("Copier le journal", "Copy the journal")) { copyText("FM1 Mix journal", TestLog.text()) }
            action(tr("Effacer le journal", "Clear the journal"), danger = true) { TestLog.clear(); sheet?.refresh() }
        }
        group(tr("Ce que coûte ce qui joue", "What what plays costs"))
        note(tr("Lance la machine, mets ce que tu joues d'habitude (effets, boucles, enregistrement), puis mesure. Les chiffres sont la part d'un cœur du processeur : au-delà de 100 %, le son craque.",
            "Start the machine, play what you usually play (effects, loops, recording), then measure. The figures are a share of one CPU core: above 100 %, the sound crackles."))
        action(if (measuring) tr("Mesure en cours…", "Measuring…") else tr("Mesurer pendant 10 s", "Measure for 10 s")) { measure(10) }
        val last = prefs.getString("perfLast", null)
        if (last != null) {
            text(last, 12f, selectable = true)
            action(tr("Copier le rapport", "Copy the report")) {
                val fx = prefs.getString("perfFx", null)?.let { b -> "\n" + tr("Banc d'essai des effets (seul, 1 s de son)\n", "Effects bench (alone, 1 s of sound)\n") +
                    Perf.parseBench(b).joinToString("\n") { "  ${it.first} : ${Perf.pct(it.second)}" } } ?: ""
                copyText(tr("FM1 Mix mesure", "FM1 Mix measure"), last + fx)
            }
        }
        group(tr("Test de faisabilité", "Feasibility test"))
        lastVerdict?.let { info(tr("Cette session (en direct)", "This session (live)"), Feasibility.said(it)) }
        if (running && prefs.getBoolean("feasCheck", true)) info(tr("Charge en ce moment", "Load now"),
            tr("émulateur ${Perf.pct(live.emu)} d'un cœur · fil audio ${Perf.pct(live.audio)} · ${live.dropouts()} coupure(s) dans la dernière minute",
                "emulator ${Perf.pct(live.emu)} of a core · audio thread ${Perf.pct(live.audio)} · ${live.dropouts()} dropout(s) in the last minute"))
        Feasibility.recommendedMhz(perMhz(firmware))?.let { info(tr("Horloge conseillée pour ce firmware", "Clock advised for this firmware"), "$it MHz" + if (it == clockFor(firmware)) tr(" (celle en cours)", " (the current one)") else "") }
        secondEmuVerdict()?.let { info(tr("Avec un deuxième émulateur (estimation)", "With a second emulator (estimate)"), Feasibility.said(it)) }
        info(tr("Cœurs rapides", "Fast cores"), "${fastCores()} · " + Perf.cores())
        toggle(tr("Surveiller en direct", "Watch live"),
            tr("Pendant que tu joues, l'app juge la charge toutes les 5 s (émulateur, fil audio, coupures du son, chaleur) et le dit quand le verdict change, avec l'horloge conseillée. Avant de charger un firmware qui semble trop lourd, elle demande.",
                "While you play, the app judges the load every 5 s (emulator, audio thread, dropouts, heat) and says so when the verdict changes, with the clock advised. Before loading a firmware that looks too heavy, it asks."),
            prefs.getBoolean("feasCheck", true)) { prefs.edit().putBoolean("feasCheck", it).apply(); if (it && running) sessionCheck() }
        note(tr("Vert : jouable. Orange : à risque. Rouge : très risqué. Les limites sont les mêmes pour tous les téléphones : la part d'un cœur que prend chaque fil face au temps réel (60 % et 85 %), les coupures du son de la dernière minute, la chaleur donnée par Android, les cœurs rapides. Le verdict monte après deux mesures (tout de suite si le son a coupé) et ne redescend qu'après une demi-minute de calme.",
            "Green: playable. Orange: at risk. Red: very risky. The limits are the same on any phone: the share of a core each thread takes against real time (60 % and 85 %), the sound dropouts of the last minute, the heat Android reports, the fast cores. The verdict rises after two measures (at once if the sound dropped) and falls only after half a minute of calm."))
        group(tr("Banc d'essai des effets", "Effects bench"))
        note(tr("Chaque effet seul, une seconde de son, le doigt au milieu du pad. Les effets qui jouent ne sont pas touchés.",
            "Each effect alone, one second of sound, the finger at the middle of the pad. The effects playing are not touched."))
        action(if (benching) tr("Banc d'essai en cours…", "Bench running…") else tr("Lancer le banc d'essai", "Run the bench")) { benchEffects() }
        prefs.getString("perfFx", null)?.let { b ->
            val names = FxState.catalog?.let { c -> c.all.associate { it.id to c.shown(it.label) } } ?: emptyMap()
            for ((id, p) in Perf.parseBench(b)) info(names[id] ?: id, Perf.pct(p))
        }
    }

    // ------------------------------------------------------------------ the faders panel (Faders.kt)

    private lateinit var fadersView: FadersView

    private fun saveFaders() { prefs.edit().putString("faders", Faders.encode()).apply() }

    private fun faderDir() = File(filesDir, "fader-profiles").apply { mkdirs() }

    /**
     * The faders profiles that come with the app (assets/fader-profiles) are copied once into the user's own folder,
     * so they are managed like any other (loaded, linked to a firmware, deleted). A file already copied is not copied
     * again, so a profile the user deleted does not come back; a new one in a later version is added. A profile of
     * the same name the user made is never replaced.
     */
    private fun seedFaderProfiles() {
        val done = prefs.getStringSet("faderSeeded", emptySet())!!.toMutableSet()
        var changed = false
        for (nm in assets.list("fader-profiles") ?: emptyArray()) {
            if (nm in done) continue
            runCatching {
                val txt = assets.open("fader-profiles/$nm").use { it.readBytes().toString(Charsets.UTF_8) }
                val pr = Faders.parseProfile(txt) ?: return@runCatching
                val f = File(faderDir(), Faders.fileName(pr.first))
                if (!f.exists()) f.writeText(txt)
                done.add(nm); changed = true
            }
        }
        if (changed) prefs.edit().putStringSet("faderSeeded", done).apply()
        nameShippedFaders()
    }

    /** 0.54: the profiles that come with the app got names over their faders; a copy seeded earlier that the user has not
     *  changed (same CCs, channels, origins and values, no name yet) is replaced by the new one, once */
    private fun nameShippedFaders() {
        val done = prefs.getStringSet("faderNamed", emptySet())!!.toMutableSet()
        var changed = false
        for (nm in assets.list("fader-profiles") ?: emptyArray()) {
            if (nm in done) continue
            runCatching {
                val txt = assets.open("fader-profiles/$nm").use { it.readBytes().toString(Charsets.UTF_8) }
                val pr = Faders.parseProfile(txt) ?: return@runCatching
                val f = File(faderDir(), Faders.fileName(pr.first))
                if (f.exists()) {
                    val have = Faders.parseProfile(f.readText())
                    if (have != null && !Faders.hasLabels(have.second) && Faders.stripLabels(have.second) == Faders.stripLabels(pr.second)) f.writeText(txt)
                }
                done.add(nm); changed = true
            }
        }
        if (changed) prefs.edit().putStringSet("faderNamed", done).apply()
    }

    /** the saved profiles: (name, file) */
    private fun faderProfiles(): List<Pair<String, File>> = (faderDir().listFiles() ?: emptyArray()).sortedBy { it.name }
        .mapNotNull { f -> runCatching { Faders.parseProfile(f.readText()) }.getOrNull()?.let { Pair(it.first, f) } }

    /** the panel set to [line] (Faders.encode's) */
    private fun usedProfile(name: String) {
        prefs.edit().putString("faderProfileNow", name).apply()
        if (::fadersView.isInitialized) { fadersView.profile = name; fadersView.invalidate() }
    }

    /** the strip at the top of the faders panel: the profiles at hand, a tap loads one */
    private fun quickFaderProfiles() {
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Profils de faders", "Faders profiles")) {
            group()
            val list = faderProfiles()
            val linked = prefs.getString(fwKey("faderProfile"), null)
            if (list.isEmpty()) note(tr("Aucun profil enregistré.", "No saved profile."))
            for ((nm, f) in list) choice(nm, if (nm == linked) tr("lié à ce firmware", "linked to this firmware") else null, nm == fadersView.profile) {
                Faders.parseProfile(f.readText())?.let { useFaders(it.second); usedProfile(nm); notify(tr("Profil « $nm » chargé.", "Profile \"$nm\" loaded."), true) }
                sh.close()
            }
            group()
            action(tr("Enregistrer le panneau actuel…", "Save the current panel…")) { sh.close(); saveFaderProfileDialog() }
            nav(tr("Gérer les profils…", "Manage the profiles…")) { sh.push(tr("Profils de faders", "Faders profiles")) { faderProfilesPage() } }
        }
    }

    private fun useFaders(line: String) {
        Faders.decode(line); saveFaders()
        if (::fadersView.isInitialized) fadersView.invalidate()
    }

    /** the profile this firmware is linked to: (name, line), or null (none, or it is gone) */
    private fun linkedFaders(): Pair<String, String>? {
        val nm = prefs.getString(fwKey("faderProfile"), null) ?: return null
        return faderProfiles().firstOrNull { it.first == nm }?.let { Pair(nm, Faders.parseProfile(it.second.readText())!!.second) }
    }

    /** a firmware opens: the profile it is linked to takes the panel (a project opening asks, see [chooseFaders]) */
    private fun applyLinkedFaders() { linkedFaders()?.let { useFaders(it.second); usedProfile(it.first) } }

    /** the profiles that come with the app for a firmware: its catalogue id, the start of their names */
    private val FADER_PREFIX = mapOf("shrub" to "Shrub - ", "fmini" to "FMini-1 - ", "obervave" to "OberVave - ",
        "cs1" to "CS-1 - ", "fm106" to "FM-106 - ", "choralroot" to "ChoralRoot - ")

    /** the profiles made for the firmware [fw] (empty when it has none) */
    private fun suggestedFaders(fw: String = firmware): List<Pair<String, File>> =
        FADER_PREFIX[fw.removePrefix("cat:")]?.let { p -> faderProfiles().filter { it.first.startsWith(p) } } ?: emptyList()

    /** a firmware has just opened with none linked and profiles made for it: a window offers them, once (or until "never") */
    private fun offerFaders() {
        if (prefs.getString(fwKey("faderProfile"), null) != null || prefs.getBoolean(fwKey("faderOfferOff"), false)) return
        // 0.87.2: the ones made for this firmware first, then every other profile (a firmware with none made for it was never offered)
        val mine = suggestedFaders()
        val list = mine + faderProfiles().filter { p -> mine.none { it.first == p.first } }
        if (list.isEmpty()) return
        val fw = firmware
        ui.postDelayed({
            if (fw != firmware || isFinishing) return@postDelayed
            AlertDialog.Builder(this)
                .setTitle(tr("Faders pour ${firmwareLabel(fw)}", "Faders for ${firmwareLabel(fw)}"))
                .setItems(list.map { it.first }.toTypedArray()) { _, k ->
                    val (nm, f) = list[k]
                    Faders.parseProfile(f.readText())?.let { useFaders(it.second); usedProfile(nm); fwPutStr("faderProfile", nm)
                        notify(tr("Profil « $nm » chargé et lié à ce firmware.", "Profile \"$nm\" loaded and linked to this firmware."), true) }
                }
                .setNegativeButton(tr("Pas maintenant", "Not now"), null)
                .setNeutralButton(tr("Ne plus proposer", "Don't offer again")) { _, _ -> prefs.edit().putBoolean(fwKey("faderOfferOff"), true).apply() }
                .show()
        }, 1500)
    }

    /** the faders' CC, channel or origin changed: kept, and the profile this firmware is linked to (when it is the one on the panel) follows */
    private fun faderConfigChanged() {
        saveFaders()
        val nm = prefs.getString(fwKey("faderProfile"), null) ?: return
        if (::fadersView.isInitialized && fadersView.profile != nm) return
        val f = faderProfiles().firstOrNull { it.first == nm }?.second ?: return
        runCatching {
            val l = f.readText().replace("\r", "").split("\n").toMutableList()
            if (l.size >= 3) { l[2] = Faders.encode(); f.writeText(l.joinToString("\n")) }
        }
    }

    /** the channel all the faders share (the first assigned one's when they differ) */
    private fun commonFaderChannel(): Int = (Faders.list.firstOrNull { it.assigned } ?: Faders.list[0]).ch

    /** the controller profile and MIDI mode as a firmware or a project has them: set, kept for the firmware, put to work */
    private fun useController(mode: Int, profile: String) {
        if (beforePanel != null) { beforePanel = Pair(mode, profile); return }       // (the FM-1's panel is lent now: it comes back to this)
        midiMode = mode; profileName = profile
        fwPut("midiMode", mode); fwPutStr("profile", profile)
        applyMidiMode()
    }

    /**
     * A project opens: its controller profile (kept in it since 0.41). The firmware keeps its own when it has none
     * saved or they are the same; when both exist and differ, the project's is used and a window lets the user
     * keep the firmware's instead. A profile that no longer exists is not used.
     */
    private fun chooseController(o: org.json.JSONObject?) {
        if (o == null) return
        val pm = o.optInt("mode", 0).coerceIn(0, 2)
        val pp = o.optString("profile", PANEL_PROFILE)
        if (pm == 2 && profileJson(pp) == null) {
            notify(tr("Le profil de contrôleur du projet (« ${pp.removeSuffix(".json")} ») n'existe plus : celui du firmware est gardé.",
                "The project's controller profile (\"${pp.removeSuffix(".json")}\") no longer exists: the firmware's is kept."), true)
            return
        }
        val (om, op) = beforePanel ?: Pair(midiMode, profileName)
        val own = prefs.contains(fwKey("profile")) && (om != pm || op != pp)
        useController(pm, pp)
        if (!own) return
        AlertDialog.Builder(this)
            .setTitle(tr("Deux profils de contrôleur", "Two controller profiles"))
            .setMessage(tr("Le projet a son profil de contrôleur « ${pp.removeSuffix(".json")} » ; ce firmware utilisait « ${op.removeSuffix(".json")} ». Lequel garder ?",
                "The project has its controller profile \"${pp.removeSuffix(".json")}\"; this firmware used \"${op.removeSuffix(".json")}\". Which one to keep?"))
            .setPositiveButton(tr("Celui du projet", "The project's"), null)
            .setNegativeButton(tr("« ${op.removeSuffix(".json")} »", "\"${op.removeSuffix(".json")}\"")) { _, _ -> useController(om, op) }
            .show()
    }

    /** a project with faders opens on a firmware linked to another profile: which one stays */
    private fun chooseFaders(projectLine: String) {
        val linked = linkedFaders()
        if (linked == null || linked.second == projectLine) { useFaders(projectLine); return }
        useFaders(projectLine)
        AlertDialog.Builder(this)
            .setTitle(tr("Deux profils de faders", "Two faders profiles"))
            .setMessage(tr("Le projet a ses faders ; ce firmware est lié au profil « ${linked.first} ». Lequel garder ?",
                "The project has its faders; this firmware is linked to the profile \"${linked.first}\". Which one to keep?"))
            .setPositiveButton(tr("Celui du projet", "The project's"), null)
            .setNegativeButton(tr("« ${linked.first} »", "\"${linked.first}\"")) { _, _ -> useFaders(linked.second) }
            .show()
    }

    private fun saveFaderProfileDialog() {
        val field = EditText(this).apply { setText(tr("Mes faders", "My faders")); setSelectAllOnFocus(true); isSingleLine = true }
        val box = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) }
        AlertDialog.Builder(this)
            .setTitle(tr("Nom du profil de faders", "Faders profile name"))
            .setView(box)
            .setPositiveButton(tr("Enregistrer", "Save")) { _, _ ->
                val nm = field.text.toString().trim().ifEmpty { tr("Mes faders", "My faders") }
                File(faderDir(), Faders.fileName(nm)).writeText(Faders.profileText(nm))
                usedProfile(nm)
                notify(tr("Profil « $nm » enregistré.", "Profile \"$nm\" saved."), true)
                sheet?.refresh()
            }
            .setNegativeButton(tr("Annuler", "Cancel"), null)
            .show()
        field.requestFocus()
    }

    // ------------------------------------------------------------------ the chords panels (ChordEngine.kt, ChordsView.kt)

    private fun loadChords() {
        chordState.key = prefs.getInt("chordKey", 0).coerceIn(0, 11)
        chordState.scale = prefs.getInt("chordScale", 0).coerceIn(0, Chords.SCALES.size - 1)
        chordState.oct = prefs.getInt("chordOct", 0).coerceIn(-2, 2)
        chordState.mode = prefs.getInt("chordMode", 0).coerceIn(0, 3)      // 0.87.2: 0 full, 1 strum down, 2 strum up, 3 flowing (a saved "lead" is now strum up)
        chordState.prog = -1                  // (the progression guide is no longer offered; the list stays in ChordEngine)
        chordState.joySet = prefs.getInt("chordSet", 0).coerceIn(0, Chords.SETS.size - 1)
        chordState.strumMs = prefs.getInt("chordStrum", 80)
        chordState.channel = prefs.getInt("chordChan", 0).coerceIn(0, 15)
        chordState.vel = prefs.getInt("chordVel", 100).coerceIn(1, 127)
        chordState.out = prefs.getInt("chordOut", 0).coerceIn(0, 2)
        chordsView = ChordsView(this, chordState).apply {
            send = { b -> if (running) Native.midiIn(b, b.size) }
            sendFm = { b -> clockOut.sendNow(b) }
            onChange = { saveChords(); invalidate() }
            palette = prefs.getInt("chordPalette", 0)
            onPickScale = { pickChordScale() }
            onPickKey = { pickChordKey() }
            onPickOct = { pickChordOct() }
            onOctMoved = { d -> chordOctToEmu(d) }
            onPickStrum = { pickChordStrum() }
            onPickChan = { pickChordChan() }
        }
    }

    private fun saveChords() {
        prefs.edit().putInt("chordKey", chordState.key).putInt("chordScale", chordState.scale).putInt("chordOct", chordState.oct)
            .putInt("chordMode", chordState.mode).putInt("chordProg", chordState.prog).putInt("chordOut", chordState.out).apply()
    }

    private fun pickChordKey() {
        val ctx = this
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0) }
        val dlg = AlertDialog.Builder(ctx).setTitle(tr("Tonalité et gamme", "Key and scale")).setView(col).setNegativeButton(tr("Fermer", "Close"), null).create()
        val sp = android.widget.Spinner(ctx)
        sp.adapter = android.widget.ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, Chords.SCALES.map { if (Lang.fr) it.fr else it.en })
        sp.setSelection(chordState.scale)
        sp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, i: Int, id: Long) { if (i != chordState.scale) { chordState.scale = i; chordState.step = 0; saveChords(); chordsView.invalidate() } }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        col.addView(sp)
        val lv = android.widget.ListView(ctx)
        lv.choiceMode = android.widget.ListView.CHOICE_MODE_SINGLE
        lv.adapter = android.widget.ArrayAdapter(ctx, android.R.layout.simple_list_item_single_choice, (0..11).map { Chords.noteName(it) })
        lv.setItemChecked(chordState.key, true)
        lv.setOnItemClickListener { _, _, i, _ -> chordState.key = i; saveChords(); chordsView.invalidate(); dlg.dismiss() }
        col.addView(lv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(300)))
        dlg.show()
    }

    private fun pickChordOct() {
        val names = (-2..2).map { (if (it > 0) "+" else "") + it }.toTypedArray()
        AlertDialog.Builder(this).setTitle(tr("Octave des accords", "Chords' octave"))
            .setSingleChoiceItems(names, chordState.oct + 2) { dlg, i -> val was = chordState.oct; chordState.oct = i - 2; saveChords(); chordsView.invalidate(); dlg.dismiss(); chordOctToEmu(chordState.oct - was) }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    private fun pickChordChan() {
        val names = (1..16).map { tr("Canal $it", "Channel $it") }.toTypedArray()
        AlertDialog.Builder(this).setTitle(tr("Canal MIDI des accords", "Chords' MIDI channel"))
            .setSingleChoiceItems(names, chordState.channel) { dlg, i ->
                chordsView.releaseAll(); chordState.channel = i; prefs.edit().putInt("chordChan", i).apply(); chordsView.invalidate(); dlg.dismiss() }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    private fun pickChordStrum() {
        val ms = intArrayOf(200, 80, 40)
        val names = arrayOf(tr("Lent · 200 ms entre deux notes", "Slow · 200 ms between notes"), tr("Moyen · 80 ms", "Medium · 80 ms"), tr("Rapide · 40 ms", "Fast · 40 ms"))
        AlertDialog.Builder(this).setTitle(if (chordState.mode == 3) tr("Vitesse du fondu", "Flow speed") else tr("Vitesse du strum", "Strum speed"))
            .setSingleChoiceItems(names, ms.indexOf(chordState.strumMs).coerceAtLeast(1)) { dlg, i -> chordState.strumMs = ms[i]; prefs.edit().putInt("chordStrum", ms[i]).apply(); dlg.dismiss() }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    private fun pickChordScale() {
        val names = Chords.SCALES.map { (if (Lang.fr) it.fr else it.en) + " (" + (if (Lang.fr) it.hintFr else it.hintEn) + ")" }.toTypedArray()
        AlertDialog.Builder(this).setTitle(tr("Gamme", "Scale"))
            .setSingleChoiceItems(names, chordState.scale) { dlg, i -> chordState.scale = i; saveChords(); chordsView.releaseAll(); chordsView.invalidate(); dlg.dismiss() }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    private fun Sheet.Page.chordsPage() {
        group(tr("Octave", "Octave"))
        toggle(tr("Octave liée à l'émulé", "Octave linked to the emulated FM-1"),
            tr("OCT- / OCT+ de l'émulé (écran ou FM-1 branché) déplacent l'octave des accords, et l'octave du panneau d'accords appuie sur OCT- / OCT+ de l'émulé",
                "The emulated FM-1's OCT- / OCT+ (screen or plugged FM-1) move the chords' octave, and the chords panel's octave presses the emulated OCT- / OCT+"),
            chordOctLink()) { prefs.edit().putBoolean("chordOctLink", it).apply() }
        group(tr("Couleurs du panneau", "Panel colours"))
        for ((k, pl) in ChordsView.PALETTES.withIndex())
            choice(if (Lang.fr) pl.fr else pl.en, null, chordsView.palette == k) { chordsView.palette = k; prefs.edit().putInt("chordPalette", k).apply(); sheet?.refresh() }
        group(tr("Jeu de directions", "Set of directions"))
        for ((k, nm) in Chords.SETS.withIndex()) {
            val dirs = Chords.DIR_NAMES[k].joinToString(" · ") { if (Lang.fr) it.first else it.second }
            choice(if (Lang.fr) nm[0] else nm[1], dirs, chordState.joySet == k) { chordState.joySet = k; prefs.edit().putInt("chordSet", k).apply(); sheet?.refresh() }
        }
        note(tr("Les huit directions, de haut en bas et de gauche à droite : ↖ ↑ ↗ ← → ↙ ↓ ↘. « Emprunt » change aussi la fondamentale (substitution de triton, dominante secondaire…). En mode Lead : haut/bas = octave, gauche/droite = demi-ton.",
            "The eight directions, top to bottom and left to right: ↖ ↑ ↗ ← → ↙ ↓ ↘. \"Borrow\" changes the root too (tritone substitution, secondary dominant…). In Lead mode: up/down = octave, left/right = semitone."))
        group(tr("Sortie MIDI", "MIDI output"))
        slider(tr("Canal MIDI", "MIDI channel"), chordState.channel + 1, 1, 16, { it.toString() }) { chordState.channel = it - 1; prefs.edit().putInt("chordChan", it - 1).apply() }
        slider(tr("Vélocité", "Velocity"), chordState.vel, 20, 127, { it.toString() }) { chordState.vel = it; prefs.edit().putInt("chordVel", it).apply() }
        note(tr("Le canal doit être celui que le firmware émulé écoute (le canal « séquenceur » de ton firmware, par exemple). Les notes partent directement vers l'entrée MIDI du firmware, quel que soit le mode MIDI.",
            "The channel must be the one the emulated firmware listens to (your firmware's \"sequencer\" channel, say). The notes go straight to the firmware's MIDI input, whatever the MIDI mode."))
        group(tr("Vitesse du strum et du fondu", "Strum and flow speed"))
        for ((ms, t) in listOf(200 to tr("Lent · 200 ms entre deux notes", "Slow · 200 ms between notes"), 80 to tr("Moyen · 80 ms", "Medium · 80 ms"), 40 to tr("Rapide · 40 ms", "Fast · 40 ms")))
            choice(t, null, chordState.strumMs == ms) { chordState.strumMs = ms; prefs.edit().putInt("chordStrum", ms).apply(); sheet?.refresh() }
        note(tr("Sortie « FM-1 » : les notes vont au FM-1 branché (même canal que ci-dessus) et ton séquenceur peut les enregistrer puis les renvoyer à l'émulé ; « Les 2 » les envoie aux deux. Il faut un FM-1 en USB.",
            "Output \"FM-1\": the notes go to the plugged FM-1 (same channel as above) and your sequencer can record them and send them back to the emulated one; \"Both\" sends to both. A FM-1 over USB is needed."))
        note(tr("Les pastilles du panneau : tonalité et octave (touche un côté : un cran ; maintiens 0,7 s : le menu), gamme (les sept accords : modes, mineure harmonique, ensembles d'accords), mode (plein, strum ↓, strum ↑, fluide : l\'accord glisse note par note vers le suivant ; maintiens 0,7 s hors plein : la vitesse), hold (l'accord continue de sonner jusqu'au suivant, le joystick reste où tu l'as laissé), sortie (émulé, FM-1 ou les deux ; maintiens 0,7 s : le canal MIDI).",
            "The panel's chips: key and octave (tap a side: one step; hold 0.7 s: the menu), scale (the seven chords: modes, harmonic minor, chord sets), mode (full, strum down, strum up, flowing: the chord melts note by note into the next; hold 0.7 s outside full: the speed), hold (the chord keeps sounding until the next, the stick stays where you left it), output (emulated, FM-1 or both; hold 0.7 s: the MIDI channel)."))
    }

    private fun Sheet.Page.faderProfilesPage() {
        val sh = sheet
        group(tr("Canal", "Channel"))
        slider(tr("Canal de tous les faders", "Channel of all the faders"), commonFaderChannel(), 1, 16, { "$it" }) {
            for (f in Faders.list) f.ch = it
            faderConfigChanged(); if (::fadersView.isInitialized) fadersView.invalidate()
        }
        note(tr("Un profil lié à ce firmware suit ces changements (canal, CC, origine) tout seul. Le canal d'un seul fader se règle en le tenant appuyé.",
            "A profile linked to this firmware follows these changes (channel, CC, origin) on its own. One fader's channel is set by holding it."))
        group(tr("Enregistrés", "Saved"))
        val list = faderProfiles()
        val linked = prefs.getString(fwKey("faderProfile"), null)
        val advised = suggestedFaders().map { it.first }.toSet()
        if (list.isEmpty()) note(tr("Aucun profil. Règle tes faders, puis « Enregistrer le panneau actuel… ».", "No profile. Set your faders, then \"Save the current panel…\"."))
        for ((nm, f) in list) nav(nm, if (nm == linked) tr("lié à ce firmware", "linked to this firmware") else null,
            tag = if (nm != linked && nm in advised) tr("conseillé pour ce firmware", "advised for this firmware") else null) {
            sh?.push(nm) { faderProfilePage(nm, f) }
        }
        group()
        action(tr("Enregistrer le panneau actuel…", "Save the current panel…")) { saveFaderProfileDialog() }
        action(tr("Ouvrir un fichier…", "Open a file…")) { pickFaderProfile.launch(arrayOf("*/*")) }
        note(tr("Un profil garde, pour chaque fader, son CC, son canal, son origine et sa position. Lié à un firmware, il est chargé à chaque ouverture de ce firmware ; un projet garde aussi ses faders.",
            "A profile keeps, for each fader, its CC, channel, origin and position. Linked to a firmware, it is loaded each time that firmware opens; a project keeps its faders too."))
    }

    private fun Sheet.Page.faderProfilePage(nm: String, f: File) {
        val sh = sheet
        val linked = prefs.getString(fwKey("faderProfile"), null) == nm
        group()
        action(tr("Charger sur le panneau", "Load onto the panel")) {
            Faders.parseProfile(f.readText())?.let { useFaders(it.second); usedProfile(nm); notify(tr("Profil « $nm » chargé.", "Profile \"$nm\" loaded."), true) }
        }
        toggle(tr("Lié à ce firmware", "Linked to this firmware"), tr("Chargé d'office à chaque ouverture de ${firmwareLabel(firmware)}", "Loaded on its own each time ${firmwareLabel(firmware)} opens"), linked) {
            if (it) fwPutStr("faderProfile", nm) else prefs.edit().remove(fwKey("faderProfile")).apply()
            sh?.refresh()
        }
        action(tr("Dupliquer…", "Duplicate…")) {
            askProfileName(tr("Nom de la copie", "Name of the copy"), "$nm 2") { n ->
                val dest = File(faderDir(), Faders.fileName(n))
                if (dest.exists()) { notify(tr("Un profil porte déjà ce nom.", "A profile already has that name."), true); return@askProfileName }
                runCatching {
                    val l = f.readText().replace("\r", "").split("\n").toMutableList()
                    l[1] = n.replace('\n', ' ')
                    dest.writeText(l.joinToString("\n"))
                }
                notify(tr("Copie « $n » faite.", "Copy \"$n\" made."), true)
                sh?.pop(); sh?.refresh()
            }
        }
        action(tr("Envoyer…", "Send…")) {
            val dir = File(cacheDir, "export").apply { mkdirs() }
            val out = File(dir, f.name).also { it.writeText(f.readText()) }
            fwHost.share(out, "text/plain", tr("Profil de faders ", "Faders profile ") + nm)
        }
        action(tr("Supprimer", "Delete"), danger = true) {
            f.delete()
            if (prefs.getString(fwKey("faderProfile"), null) == nm) prefs.edit().remove(fwKey("faderProfile")).apply()
            sh?.pop(); sh?.refresh()
        }
    }

    /** fader [i] moved on the screen: its CC to the firmware's MIDI IN, whatever the MIDI mode */
    private fun sendFader(i: Int, v: Int) {
        val m = Faders.message(Faders.list[i], v) ?: return
        Native.midiIn(m, m.size)
    }

    /** the CC, channel and origin of fader [i] (a finger held on it, or the settings) */
    private fun faderSettings(i: Int) {
        val sh = Sheet(this).onClose { sheet = null; midi.learner = null; teachingFader = -1 }
        sheet = sh
        sh.show(tr("Fader ${i + 1}", "Fader ${i + 1}")) { faderPage(i) }
    }

    private var teachingFader = -1

    private fun Sheet.Page.faderPage(i: Int) {
        val f = Faders.list[i]
        val sh = sheet
        group(tr("Contrôle MIDI", "MIDI control"))
        choice(tr("Bouger un fader du contrôleur branché", "Move a fader of the plugged controller"),
            if (teachingFader == i) tr("… bouge-le maintenant", "… move it now") else tr("L'app prend son CC et son canal", "The app takes its CC and channel"), teachingFader == i) {
            if (teachingFader == i) { teachingFader = -1; midi.learner = null }
            else {
                teachingFader = i
                midi.learner = { h ->
                    ui.post {
                        if (!h.note) { f.cc = h.num; f.ch = h.ch; faderConfigChanged(); notify(tr("Fader ${i + 1} ← CC ${h.num} · canal ${h.ch}", "Fader ${i + 1} ← CC ${h.num} · channel ${h.ch}")) }
                        else notify(tr("C'est une note : bouge un fader ou un potard.", "That is a note: move a fader or a knob."))
                        teachingFader = -1; fadersView.invalidate(); sh?.refresh()
                    }
                }
            }
            sh?.refresh()
        }
        action(tr("Nom au-dessus du fader", "Name over the fader"), f.label.ifEmpty { tr("aucun : « CC » et son numéro", "none: \"CC\" and its number") }) { askFaderLabel(f) { sheet?.refresh() } }
        slider("CC", maxOf(f.cc, 0), 0, 127, { if (f.assigned || it > 0) "CC $it" else "—" }) { f.cc = it; faderConfigChanged(); fadersView.invalidate() }
        slider(tr("Canal", "Channel"), f.ch, 1, 16, { "$it" }) { f.ch = it; faderConfigChanged(); fadersView.invalidate() }
        slider(tr("Valeur d'origine (double tap)", "Origin value (double tap)"), f.origin, 0, 127, { "$it" }) { f.origin = it; faderConfigChanged(); fadersView.invalidate() }
        action(tr("Retirer son CC", "Remove its CC"), danger = true) { f.cc = -1; faderConfigChanged(); fadersView.invalidate(); sh?.refresh() }
        note(tr("Un fader du contrôleur qui a le même CC et le même canal bouge ce fader : son message ne va plus qu'au firmware par ici.", "A controller fader with the same CC and channel moves this fader: its message reaches the firmware only through here."))
    }

    /** the profiles there are (the app's, then the user's and the taught ones) as far as finding one goes */
    private fun knownProfiles(): List<MidiProfiles.Known> {
        val out = ArrayList<MidiProfiles.Known>()
        fun add(file: String, txt: String?) {
            val o = txt?.let { runCatching { org.json.JSONObject(it) }.getOrNull() } ?: return
            val m = o.optJSONArray("match")
            out.add(MidiProfiles.Known(file, o.optString("device"), (0 until (m?.length() ?: 0)).map { m!!.optString(it) }))
        }
        for (nm in assets.list("profiles") ?: emptyArray()) add(nm, profileJson(nm))
        for (nm in File(filesDir, "profiles").list() ?: emptyArray()) add(nm, profileJson(nm))
        return out
    }

    /** a MIDI device was opened: a keyboard we have a profile for is set up at once; another is told about once */
    private fun recognizeKeyboard(names: List<String>) {
        if (names.isEmpty() || names.any { Fm1Id.looksLikeFm1(0, 0, it, false) }) return   // (an FM-1: the panel's own path)
        if (panelRemote.state == true) return      // 0.83: keyboards with a profile are always recognised
        val k = MidiProfiles.find(knownProfiles(), names)
        val label = names.first()
        if (k == null) {
            if (seenKeyboards.add(label)) notify(tr("Clavier « $label » inconnu : Réglages › MIDI › Apprendre un clavier.", "Keyboard \"$label\" not known: Settings › MIDI › Teach a keyboard."), true)
            return
        }
        if (midiMode == 2 && profileName == k.file) return
        midiMode = 2; profileName = k.file
        fwPut("midiMode", 2); fwPutStr("profile", k.file)
        applyMidiMode()
        if (seenKeyboards.add("$label>")) notify(tr("Clavier reconnu : $label → profil ${k.file.removeSuffix(".json")}.", "Keyboard recognised: $label → profile ${k.file.removeSuffix(".json")}."), true)
        sheet?.refresh()
    }

    // teaching: what has been taught so far, the function waiting for a control, how the knobs are read
    private val taught = ArrayList<MidiProfiles.Bind>()
    private var teaching: String? = null
    private var taughtKnobs = 0

    private fun plugged() = midi.deviceNames().firstOrNull { n -> n.none { Fm1Id.looksLikeFm1(0, 0, it, false) } }?.firstOrNull() ?: ""

    private fun bindText(to: String): String {
        val b = taught.firstOrNull { it.to == to } ?: return tr("pas appris", "not taught")
        return (if (b.note) tr("note ", "note ") else "CC ") + b.num + (if (b.ch in 1..16) tr(" · canal ${b.ch}", " · channel ${b.ch}") else "")
    }

    private fun teach(to: String) {
        midi.learner = null
        if (teaching == to) { teaching = null; sheet?.refresh(); return }
        teaching = to
        notify(tr("Touche le contrôle de ton clavier pour $to…", "Touch your keyboard's control for $to…"), true)
        midi.learner = { h ->
            ui.post {
                // (a control only does one thing: taught again, it moves)
                taught.removeAll { it.to == to || (it.ch == h.ch && it.note == h.note && it.num == h.num) }
                taught.add(MidiProfiles.Bind(to, h.ch, h.note, h.num))
                teaching = null
                notify(tr("$to ← ${bindText(to)}", "$to ← ${bindText(to)}"))
                sheet?.refresh()
            }
        }
        sheet?.refresh()
    }

    private fun Sheet.Page.learnPage() {
        val dev = plugged()
        group(tr("Clavier à apprendre", "Keyboard to teach"))
        info(tr("Branché", "Plugged"), dev.ifEmpty { tr("aucun", "none") })
        note(tr("Choisis une fonction du panneau, puis touche le bouton, le pad ou le potard de ton clavier qui doit la jouer. Les touches du clavier jouent les touches du panneau d'office.",
            "Pick a panel function, then touch the button, pad or knob of your keyboard that should play it. The keyboard's keys play the panel's keys on their own."))
        group(tr("Boutons", "Buttons"))
        for (to in MidiProfiles.BUTTONS) choice(to, if (teaching == to) tr("… touche le contrôle", "… touch the control") else bindText(to), teaching == to) { teach(to) }
        group(tr("Potards et encodeurs", "Knobs and encoders"))
        for (to in MidiProfiles.KNOBS) choice(to, if (teaching == to) tr("… touche le contrôle", "… touch the control") else bindText(to), teaching == to) { teach(to) }
        val modes = listOf(tr("Normaux (butée à chaque bout)", "Normal (stop at each end)"), tr("Sans fin (complément à 2)", "Endless (two's complement)"),
            tr("Sans fin (autour de 64)", "Endless (around 64)"), tr("Sans fin (avec signe)", "Endless (signed)"))
        group(tr("Comment les potards sont lus", "How the knobs are read"))
        for ((k, m) in modes.withIndex()) choice(m, null, taughtKnobs == k) { taughtKnobs = k; sheet?.refresh() }
        note(tr("Un potard sans fin qui saute ou tourne à l'envers : essaie un autre des trois.", "An endless knob that jumps or turns backward: try another of the three."))
        group()
        action(tr("Enregistrer et utiliser", "Save and use"), if (taught.isEmpty()) tr("Apprends au moins une fonction", "Teach at least one function") else null) {
            if (taught.isNotEmpty()) saveTaught(dev)
        }
        action(tr("Tout effacer", "Clear everything"), danger = true) { taught.clear(); teaching = null; midi.learner = null; sheet?.refresh() }
    }

    private fun saveTaught(dev: String) {
        midi.learner = null; teaching = null
        val name = tr("Appris : ", "Taught: ") + dev.ifEmpty { tr("clavier", "keyboard") }
        val txt = MidiProfiles.json(name, dev, taught, MidiProfiles.KNOB_MODES[taughtKnobs])
        val file = MidiProfiles.fileFor(dev)
        File(filesDir, "profiles").apply { mkdirs() }.let { File(it, file).writeText(txt) }
        midiMode = 2; profileName = file
        fwPut("midiMode", 2); fwPutStr("profile", file)
        applyMidiMode()
        notify(if (modeMsg.isEmpty()) tr("Profil enregistré : il sera reconnu à chaque branchement.", "Profile saved: it is recognised each time it is plugged in.") else modeMsg, true)
        sheet?.refresh()
    }

    /** Outside PANEL mode: what the plugged FM-1 says to its panel (channels 15-16) stays out of the firmware,
     *  and its volume CCs (7 and 39) too when "blockVolCc" is on. In PANEL mode everything goes to the mapper. */
    /** what is held back outside PANEL mode: 0 nothing, 1 the volume (CC 7 and 39), 2 every CC */
    private fun ccBlockMode(): Int = prefs.getInt("ccBlock", if (prefs.getBoolean("blockVolCc", true)) 1 else 0)

    private fun filterMidi(b: ByteArray, n: Int): Int {
        if (midiMode == 2) return n
        val noPanel = panelRemote.linked
        val mode = ccBlockMode()
        val noVol = mode >= 1
        if (!noPanel && mode == 0) return n
        var o = 0; var i = 0
        while (i < n) {
            val st = b[i].toInt() and 0xFF
            if (st in 0x80..0xEF) {
                val len = if (st in 0xC0..0xDF) 2 else 3
                if (i + len > n) { while (i < n) b[o++] = b[i++]; break }
                val ch = st and 0x0F
                val cc = b[i + 1].toInt() and 0x7F
                val drop = (noPanel && ch >= 14) || ((st and 0xF0) == 0xB0 && (mode == 2 || (noVol && (cc == 7 || cc == 39))))
                if (!drop) for (k in 0 until len) b[o++] = b[i + k]
                i += len
            } else b[o++] = b[i++]
        }
        return o
    }

    private fun applyMidiMode() {
        if (!running) return
        val json = if (midiMode == 2) profileJson(profileName) else null
        val err = Native.setMidiMode(midiMode, json)
        modeMsg = if (err.isEmpty()) "" else tr("· profil : $err", "· profile: $err")
    }

    // ------------------------------------------------------------------ helpers

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun pill(fillColor: Int, strokeColor: Int, radius: Int) = GradientDrawable().apply {
        cornerRadius = radius.toFloat()
        setColor(fillColor)
        if (strokeColor != 0) setStroke(dp(2), strokeColor)
    }
}
