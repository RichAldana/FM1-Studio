// SPDX-License-Identifier: GPL-3.0-only
// The slicer's screen: SLOOP's CHOP panel (web/editor.html, https://github.com/isod89/sloop-fm1, GPL-3.0-only) for a
// phone: open a recording, find the hits, tap them while it plays, a tempo grid or equal parts, keep or leave out
// chops, export them as WAV files, or send a loop or the chops to the FM-1's firmware when it takes samples.
// Since 0.43 the screen is drawn as the loop player's passage screen (SliceView.kt); the rest is in its Menu.
package app.fm1mix

import android.app.AlertDialog
import android.content.ContentUris
import android.content.ContentValues
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.InputType
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class SlicerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_URI = "uri"
        /** longest recording opened (the analysis and the sound stay in memory) */
        const val MAX_SECONDS = 300
    }

    private val ui = Handler(Looper.getMainLooper())
    private var model: SlicerModel? = null
    private var fileName = ""
    private lateinit var view: SliceView
    private var sheet: Sheet? = null
    private val prefs by lazy { getSharedPreferences("fm1mix", MODE_PRIVATE) }
    private val divs = listOf(tr("1 mesure", "1 bar") to 4.0, "1/2" to 2.0, "1/4" to 1.0, "1/8" to 0.5, "1/16" to 0.25)

    // playback
    private var track: AudioTrack? = null
    @Volatile private var playing = false
    @Volatile private var playFrom = 0      // file frames
    @Volatile private var playTo = 0
    private var playThread: Thread? = null

    // the FM-1's firmware
    @Volatile private var session: SampleTargets.Session? = null
    @Volatile private var busy = false
    private var fwText = tr("Recherche du firmware…", "Looking for the firmware…")
    private var fwProgress = -1

    private val openFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) load(uri) }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        view = SliceView(this).apply {
            bpm = (prefs.getString("chopBpm", "120") ?: "120").replace(',', '.').toDoubleOrNull() ?: 120.0
            sens = prefs.getInt("chopSens", 5)
            onBack = { finish() }
            onMenu = { menu() }
            onPlay = { all -> if (all) playAll() else playSel() }
            onStop = { stopPlay() }
            onTap = { tap() }
            onAttacks = { model?.detect(view.sens); afterEdit() }
            onGrid = { askGrid() }
            onParts = { askParts() }
            onClear = { model?.clear(); afterEdit() }
            onChosen = { playSel() }
            onChanged = { sheet?.refresh() }
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        setContentView(view)
        val u = intent?.getStringExtra(EXTRA_URI)
        if (u != null) load(Uri.parse(u)) else chooseFile()
        detect()
    }

    override fun onStop() {
        stopPlay()
        super.onStop()
    }

    override fun onDestroy() {
        session?.let { s -> Thread { runCatching { s.close() } }.start() }
        session = null
        super.onDestroy()
    }

    // ------------------------------------------------------------------ files

    /** the app's recordings (Music/FM1 Mix), newest first, or any file */
    private fun chooseFile() {
        val names = ArrayList<String>()
        val uris = ArrayList<Uri>()
        val coll = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        runCatching {
            contentResolver.query(coll, arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.RELATIVE_PATH),
                "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?", arrayOf("${Environment.DIRECTORY_MUSIC}/${Recorder.FOLDER}%"),
                "${MediaStore.Audio.Media.DATE_ADDED} DESC")?.use { c ->
                while (c.moveToNext() && names.size < 200) {
                    val n = c.getString(1) ?: continue
                    if (!n.lowercase().endsWith(".wav")) continue
                    val rel = c.getString(2) ?: ""
                    names += if (rel.contains("Découpes")) "✂ $n" else n
                    uris += ContentUris.withAppendedId(coll, c.getLong(0))
                }
            }
        }
        val items = names + tr("Autre fichier WAV…", "Another WAV file…")
        AlertDialog.Builder(this).setTitle(tr("Ouvrir un enregistrement", "Open a recording"))
            .setItems(items.toTypedArray()) { _, i -> if (i < uris.size) load(uris[i]) else openFile.launch(arrayOf("audio/*")) }
            .setNegativeButton(tr("Annuler", "Cancel")) { _, _ -> if (model == null) finish() }
            .show()
    }

    private fun displayName(uri: Uri): String {
        runCatching {
            contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0) ?: tr("son", "sound")
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: tr("son", "sound")
    }

    private fun subtitleOf(): String {
        val m = model ?: return ""
        val s = m.sound
        return "%.2f s · %d Hz · %s · %s".format(m.seconds, s.rate, if (s.channels == 1) "mono" else tr("${s.channels} canaux", "${s.channels} channels"),
            if (s.float) tr("32 bits flottant", "32-bit float") else tr("${s.bits} bits", "${s.bits}-bit"))
    }

    private fun load(uri: Uri) {
        stopPlay()
        view.message = tr("Lecture…", "Reading…")
        Thread {
            val r = runCatching {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException(tr("illisible", "unreadable"))
                val snd = WavIO.read(bytes)
                if (snd.frames.toDouble() / snd.rate > MAX_SECONDS) throw IllegalStateException(tr("plus de ${MAX_SECONDS / 60} minutes : découpe d'abord un passage plus court", "over ${MAX_SECONDS / 60} minutes: slice a shorter part first"))
                SlicerModel(snd)
            }
            ui.post {
                r.onSuccess { m ->
                    model = m
                    fileName = displayName(uri).removeSuffix(".wav").removeSuffix(".WAV")
                    view.title = fileName
                    view.subtitle = subtitleOf()
                    view.message = null
                    view.model = m
                }.onFailure { e -> view.message = tr("Impossible d'ouvrir : ${e.message}", "Cannot open: ${e.message}") }
            }
        }.start()
    }

    // ------------------------------------------------------------------ editing

    private fun afterEdit() { view.invalidate(); sheet?.refresh() }

    /** the grid: a tempo and a division, from the first marker to the last (or the end) */
    private fun askGrid() {
        val m = model ?: return
        val bpmField = EditText(this).apply {
            setText(prefs.getString("chopBpm", "120") ?: "120"); setSelectAllOnFocus(true); isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        val spin = Spinner(this).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, divs.map { it.first })
            setSelection(prefs.getInt("chopDiv", 2))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            addView(TextView(context).apply { text = "BPM" }); addView(bpmField)
            addView(TextView(context).apply { text = tr("Un repère toutes les", "A marker every") }); addView(spin)
        }
        AlertDialog.Builder(this).setTitle(tr("Grille de repères", "Marker grid"))
            .setMessage(tr("Du premier au dernier repère quand il y en a deux, sinon du premier (ou du début) à la fin.", "From the first marker to the last when there are two, else from the first (or the start) to the end."))
            .setView(box)
            .setPositiveButton("OK") { _, _ ->
                val bpm = bpmField.text.toString().replace(',', '.').toDoubleOrNull() ?: 120.0
                prefs.edit().putString("chopBpm", bpmField.text.toString()).putInt("chopDiv", spin.selectedItemPosition).apply()
                view.bpm = bpm
                m.grid(bpm, divs[spin.selectedItemPosition].second); afterEdit()
            }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    private fun askParts() {
        val m = model ?: return
        val field = EditText(this).apply {
            setText(prefs.getString("chopParts", "8") ?: "8"); setSelectAllOnFocus(true); isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        AlertDialog.Builder(this).setTitle(tr("Parts égales", "Equal parts"))
            .setMessage(tr("Combien de morceaux (du premier au dernier repère, ou jusqu'à la fin).", "How many slices (from the first marker to the last, or to the end)."))
            .setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) })
            .setPositiveButton("OK") { _, _ ->
                val n = (field.text.toString().toIntOrNull() ?: 8).coerceIn(1, 64)
                prefs.edit().putString("chopParts", n.toString()).apply()
                m.equal(n); afterEdit()
            }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
    }

    private fun tap() {
        val m = model ?: return
        val t = track
        if (!playing || t == null) { toast(tr("TAP pendant l'écoute (▶ Tout écouter)", "TAP while listening (▶ Listen to all)")); return }
        m.tap((playFrom + t.playbackHeadPosition).toLong(), view.magnet == 0)
        afterEdit()
    }

    // ------------------------------------------------------------------ the menu

    private fun menu() {
        val sh = Sheet(this).onClose { sheet = null }
        sheet = sh
        sh.show(tr("Découpeur", "Slicer")) {
            group(tr("Fichier", "File"))
            action(tr("Ouvrir un enregistrement…", "Open a recording…")) { sh.close(); chooseFile() }
            group(tr("Repères", "Markers"))
            slider(tr("Sensibilité des attaques", "Attacks' sensitivity"), view.sens, 1, 10, { "$it" }) { prefs.edit().putInt("chopSens", it).apply(); view.sens = it }
            note(tr("Plus haut : plus d'attaques repérées. Le bouton « Attaques » place les repères ; les triangles bleus montrent celles que l'app voit.",
                "Higher: more attacks found. The \"Attacks\" button places the markers; the blue triangles show the ones the app sees."))
            group(tr("Exporter", "Export"))
            toggle(tr("Niveau commun", "Common level"), tr("Le plus fort à -0,8 dB, écarts gardés, comme SLOOP", "The loudest at -0.8 dB, differences kept, like SLOOP"), prefs.getBoolean("chopLevel", true)) {
                prefs.edit().putBoolean("chopLevel", it).apply(); sheet?.refresh() }
            action(tr("Morceaux gardés → WAV", "Kept slices → WAV")) { sh.close(); exportPieces() }
            action(tr("Boucle → WAV", "Loop → WAV")) { sh.close(); exportLoop() }
            note(tr("Dans Musique/${Recorder.FOLDER}/Découpes, au format de l'enregistrement (fréquence, canaux, résolution).", "In Music/${Recorder.FOLDER}/Découpes, in the recording's format (rate, channels, resolution)."))
            group(tr("Vers le FM-1", "To the FM-1"))
            text(fwText, 13f)
            if (fwProgress >= 0) info(tr("Avancement", "Progress"), "${fwProgress / 10} %")
            if (SampleTargets.SEND_ENABLED) {
                val m = model
                val bars = if (m != null && m.kept().isNotEmpty()) m.barsAt(view.bpm, (m.kept().last().end - m.kept().first().start).toDouble() / Chop.RATE) else 1
                if (session != null) {
                    action(tr("Boucle →", "Loop →"), tr("$bars mesure(s) à ${"%.0f".format(view.bpm)} BPM", "$bars bar(s) at ${"%.0f".format(view.bpm)} BPM")) { sh.close(); sendLoop(bars) }
                    action(tr("Morceaux →", "Slices →")) { sh.close(); sendPieces() }
                    action(tr("Annuler le dernier envoi", "Undo the last send")) { sh.close(); restore() }
                }
                action(tr("Rechercher le FM-1", "Look for the FM-1")) { detect() }
            }
        }
    }

    // ------------------------------------------------------------------ playback

    private fun playAll() { val m = model ?: return; play(0, m.sound.frames) }

    private fun playSel() {
        val m = model ?: return
        val p = m.pieces()
        if (m.sel !in p.indices) return
        play(m.toFile(p[m.sel].start), m.toFile(p[m.sel].end))
    }

    private fun play(from: Int, to: Int) {
        stopPlay()
        val m = model ?: return
        val s = m.sound
        val ch = if (s.channels >= 2) 2 else 1
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(s.rate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setChannelMask(if (ch == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(AudioTrack.getMinBufferSize(s.rate, if (ch == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT) * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        playFrom = from
        playTo = to
        playing = true
        view.playing = true
        t.play()
        playThread = Thread {
            val block = 1024
            val buf = FloatArray(block * ch)
            var f = from
            while (playing && f < to) {
                val n = minOf(block, to - f)
                for (i in 0 until n) {
                    val base = (f + i) * s.channels
                    if (ch == 2) { buf[2 * i] = s.data[base]; buf[2 * i + 1] = s.data[base + 1] } else buf[i] = s.data[base]
                }
                t.write(buf, 0, n * ch, AudioTrack.WRITE_BLOCKING)
                f += n
            }
            // let the end play out, then stop
            while (playing && t.playbackHeadPosition < to - from) Thread.sleep(10)
            ui.post { if (track === t) stopPlay() }
        }.also { it.start() }
        ui.post(head)
    }

    private val head = object : Runnable {
        override fun run() {
            val t = track ?: return
            val m = model ?: return
            if (!playing) return
            view.playhead = ((playFrom + t.playbackHeadPosition).toDouble() * Chop.RATE / m.sound.rate).toInt()
            view.invalidate()
            ui.postDelayed(this, 30)
        }
    }

    private fun stopPlay() {
        playing = false
        ui.removeCallbacks(head)
        val t = track
        track = null
        runCatching { playThread?.join(300) }
        playThread = null
        if (t != null) { runCatching { t.pause(); t.flush(); t.stop() }; runCatching { t.release() } }
        if (::view.isInitialized) { view.playhead = -1; view.playing = false; view.invalidate() }
    }

    // ------------------------------------------------------------------ export

    private fun saveWav(folder: String, name: String, bytes: ByteArray): Boolean {
        val v = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "$name.wav")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/x-wav")
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/${Recorder.FOLDER}/Découpes/$folder")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = contentResolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v) ?: return false
        return try {
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IllegalStateException()
            contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (e: Exception) {
            runCatching { contentResolver.delete(uri, null, null) }
            false
        }
    }

    private fun outBits(s: WavIO.Sound) = if (s.float) 32 else if (s.bits == 24) 24 else 16

    private fun askName(title: String, def: String, then: (String) -> Unit) {
        val field = EditText(this).apply { setText(def); setSelectAllOnFocus(true); isSingleLine = true }
        AlertDialog.Builder(this).setTitle(title)
            .setView(FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(field) })
            .setPositiveButton("OK") { _, _ -> then(Recorder.clean(field.text.toString())) }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
        field.requestFocus()
    }

    private fun exportPieces() {
        val m = model ?: return
        val use = m.kept()
        if (use.isEmpty()) { toast(tr("Aucun morceau gardé : pose des repères (Attaques, TAP, Grille, Parts égales)", "No slice kept: place markers (Attacks, TAP, Grid, Equal parts)")); return }
        askName(tr("Nom des morceaux", "Slices' name"), fileName) { base ->
            val gain = if (prefs.getBoolean("chopLevel", true)) m.commonGain(use) else 1f
            Thread {
                var ok = 0
                for ((k, c) in use.withIndex()) {
                    val b = WavIO.write(m.render(c, gain), m.sound.channels, m.sound.rate, outBits(m.sound))
                    if (saveWav(base, "%s %02d".format(base, c.i + 1), b)) ok++
                    ui.post { view.subtitle = "Export ${k + 1}/${use.size}"; view.invalidate() }
                }
                ui.post { toast(tr("$ok morceau(x) dans Musique/${Recorder.FOLDER}/Découpes/$base", "$ok slice(s) in Music/${Recorder.FOLDER}/Découpes/$base")); view.subtitle = subtitleOf(); view.invalidate() }
            }.start()
        }
    }

    private fun exportLoop() {
        val m = model ?: return
        val k = m.kept()
        if (k.isEmpty()) { toast(tr("Aucun morceau gardé", "No slice kept")); return }
        askName(tr("Nom de la boucle", "Loop name"), tr("$fileName boucle", "$fileName loop")) { name ->
            val whole = Chop.Piece(k.first().start, k.last().end, 0, false, k.last().end)
            val gain = if (prefs.getBoolean("chopLevel", true)) m.commonGain(listOf(whole)) else 1f
            Thread {
                val ok = saveWav(fileName, name, WavIO.write(m.render(whole, gain), m.sound.channels, m.sound.rate, outBits(m.sound)))
                ui.post { toast(if (ok) tr("Boucle dans Musique/${Recorder.FOLDER}/Découpes/$fileName", "Loop in Music/${Recorder.FOLDER}/Découpes/$fileName") else tr("Export impossible", "Export failed")) }
            }.start()
        }
    }

    // ------------------------------------------------------------------ the FM-1's firmware

    /** find the plugged FM-1 and what its firmware can take (SampleTargets) */
    private fun detect() {
        if (!SampleTargets.SEND_ENABLED) {      // frozen: nothing is sent to the FM-1, the WAV export only
            fwText = tr("L'envoi d'échantillons vers LOOM-8 est gelé dans cette version : il n'a pas encore été testé sur un vrai FM-1. ",
                "Sending samples into LOOM-8 is frozen in this version: it has not been tried on a real FM-1 yet. ") +
                tr("Exporte les morceaux en WAV, puis ajoute-les avec la page Samples du site de LOOM-8.",
                    "Export the slices as WAV, then add them with the Samples page of LOOM-8's site.")
            return
        }
        if (busy) return
        busy = true
        fwText = tr("Recherche du firmware…", "Looking for the firmware…"); sheet?.refresh()
        val old = session
        session = null
        Thread {
            runCatching { old?.close() }
            val found = runCatching { SampleTargets.detect(this) }.getOrNull()
            ui.post {
                busy = false
                val s = found?.session
                session = s
                if (s != null) {
                    fwText = tr("${s.target.label} détecté (${found.deviceName}).\n${s.target.can.note}", "${s.target.label} found (${found.deviceName}).\n${s.target.can.note}")
                } else {
                    fwText = when (found?.deviceName) {
                        null -> tr("Aucun FM-1 branché en USB. Les morceaux s'exportent en WAV.", "No FM-1 plugged over USB. Slices export as WAV.")
                        else -> tr("${found.deviceName} : ce firmware ne prend pas d'échantillons depuis l'appli (ou n'a pas répondu). ", "${found.deviceName}: this firmware takes no samples from the app (or did not answer). ") +
                            tr("Exporte en WAV. Firmwares pris en charge : ${SampleTargets.ALL.joinToString { it.label }}.", "Export as WAV. Supported firmwares: ${SampleTargets.ALL.joinToString { it.label }}.")
                    }
                }
                sheet?.refresh()
            }
        }.start()
    }

    private fun runOnFirmware(what: String, job: (SampleTargets.Session, (String, Double) -> Unit) -> String) {
        if (!SampleTargets.SEND_ENABLED) return
        val s = session ?: return toast(tr("Aucun firmware compatible", "No compatible firmware"))
        if (busy) return
        busy = true
        stopPlay()
        fwProgress = 0
        fwText = what; sheet?.refresh()
        Thread {
            val r = runCatching {
                job(s) { step, f -> ui.post { fwText = step; fwProgress = (f * 1000).toInt(); sheet?.refresh() } }
            }
            ui.post {
                busy = false
                fwProgress = -1
                r.onSuccess { fwText = it; toast(it) }.onFailure { fwText = tr("Échec : ${it.message}", "Failed: ${it.message}") }
                sheet?.refresh()
            }
        }.start()
    }

    private fun sendLoop(barsGuess: Int) {
        val m = model ?: return
        if (m.kept().isEmpty()) return toast(tr("Aucun morceau gardé : la boucle va du premier au dernier gardé", "No slice kept: the loop goes from the first kept to the last"))
        val bars = barsGuess.coerceIn(1, LoomSamples.BARS_MAX)
        askName(tr("Nom dans le firmware (11 lettres)", "Name in the firmware (11 letters)"), fileName.take(11)) { name ->
            val x = m.loopMono()
            confirmThen(tr("Ajouter la boucle « ${LoomSamples.cleanName(name)} » ($bars mesure(s)) à ${session?.target?.label} ?", "Add the loop \"${LoomSamples.cleanName(name)}\" ($bars bar(s)) to ${session?.target?.label}?")) {
                runOnFirmware(tr("Envoi de la boucle…", "Sending the loop…")) { s, p ->
                    s.add(listOf(SampleTargets.NewSample(name, x, m.sound.rate, LoomSamples.LOOP_ROOT, bars)), p)
                }
            }
        }
    }

    private fun sendPieces() {
        val m = model ?: return
        val use = m.kept()
        if (use.isEmpty()) return toast(tr("Aucun morceau gardé", "No slice kept"))
        val can = session?.target?.can ?: return
        if (use.size > can.maxSamples) return toast(tr("${use.size} morceaux : ${session?.target?.label} en prend ${can.maxSamples} au plus", "${use.size} slices: ${session?.target?.label} takes ${can.maxSamples} at most"))
        askName(tr("Début des noms (les numéros suivent)", "Start of the names (numbers follow)"), fileName.take(8)) { base ->
            val items = use.map { c -> SampleTargets.NewSample("%s %02d".format(base.take(8), c.i + 1), m.pieceMono(c), m.sound.rate, 60, 0) }
            confirmThen(tr("Ajouter ${items.size} morceau(x) à ${session?.target?.label} ?", "Add ${items.size} slice(s) to ${session?.target?.label}?")) {
                runOnFirmware(tr("Envoi des morceaux…", "Sending the slices…")) { s, p -> s.add(items, p) }
            }
        }
    }

    private fun restore() {
        val s = session ?: return
        if (!s.canRestore) return toast(tr("Rien à annuler", "Nothing to undo"))
        confirmThen(tr("Remettre la banque de ${s.target.label} comme avant le dernier envoi ?", "Put ${s.target.label}'s bank back as before the last send?")) {
            runOnFirmware(tr("Restauration…", "Restoring…")) { ss, p -> ss.restoreLast(p) }
        }
    }

    private fun confirmThen(msg: String, f: () -> Unit) {
        AlertDialog.Builder(this).setMessage(msg).setPositiveButton(tr("Oui", "Yes")) { _, _ -> f() }.setNegativeButton(tr("Non", "No"), null).show()
    }

    // ------------------------------------------------------------------ small pieces

    private fun toast(s: String) { Toast.makeText(this, s, Toast.LENGTH_LONG).show() }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
