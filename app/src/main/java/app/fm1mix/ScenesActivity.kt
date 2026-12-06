/*
 * FM1 Mix: the scenes' screen (0.73). Apart from the jam panel (its 4 loops are not touched): the scenes being
 * worked on (SceneStore), drawn as a planning (PlanningView); sounds come from the bank (SoundBank).
 * The play button plays the scene (ScenePlayer, native scene.rs); the jam's loops are held meanwhile. The flow chart
 * comes next: its tab says so.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class ScenesActivity : ComponentActivity() {
    companion object { const val EXTRA_BPM = "bpm" }

    private lateinit var view: PlanningView
    private val ui = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("fm1mix", MODE_PRIVATE) }
    private var sounds: List<FileTools.Audio> = emptyList()

    private val scene get() = SceneStore.scene(this)

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        SceneStore.ensure(this)
        view = PlanningView(this).apply {
            bpm = intent?.getFloatExtra(EXTRA_BPM, 120f) ?: 120f
            onBack = { finish() }
            onSceneMenu = { sceneMenu() }
            onPickScene = { i -> pickScene(i) }
            onNewScene = { newScene() }
            onTab = { say(tr("Le tableau des boucles arrive à une étape suivante.", "The loops' table comes in a next step.")) }
            onLinkDrop = { from, to -> linkDrop(from, to) }
            onAddAfter = { after -> addAfter(after) }
            onAdd = { lane, bar -> pickSound(lane, bar) }
            onOpen = { id -> clipSheet(id) }
            onLink = { id -> linkSheet(id) }
            onSceneIcon = { k -> sceneIcon(k) }
            onFx = { id -> fxPanel(id) }
            onVolume = { id -> volumePanel(id) }
            onLength = { id -> lengthPanel(id) }
            onDelete = { id -> Scenes.remove(scene, id); selected = -1; changed() }
            onPlay = { playOrStop() }
            onChanged = { changed() }
        }
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val b = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(b.left, b.top, b.right, b.bottom)
            insets
        }
        setContentView(view)
        show()
        Thread { val l = FileTools.audio(this).filter { it.name.lowercase().endsWith(".wav") }; ui.post { sounds = l } }.start()
    }

    // ------------------------------------------------------------------ playing (ScenePlayer, scene.rs)

    private var lastTag = -1
    private var lastState = 0
    private val tick = object : Runnable {
        override fun run() {
            val i = ScenePlayer.info()
            val on = i.state == 1
            if (on && i.tag != lastTag) {
                lastTag = i.tag
                // the next scene took over (or this one started): shown, and the one after queued if it says so
                if (i.tag in SceneStore.scenes.indices && SceneStore.current != i.tag) { SceneStore.current = i.tag; show() }
                queueAfter(i.tag)
            }
            if (i.state == 2 && lastState == 1) { ScenePlayer.stop(this@ScenesActivity); lastTag = -1 }
            if (!on) lastTag = -1
            lastState = i.state
            view.playing = on
            view.playBar = if (on && i.tag == SceneStore.current) i.bar else -1f
            ui.postDelayed(this, 40)
        }
    }

    override fun onResume() { super.onResume(); ui.post(tick) }
    override fun onPause() { super.onPause(); ui.removeCallbacks(tick) }
    override fun onDestroy() {
        super.onDestroy()
        // (leaving the scenes: the jam gets its loops back)
        if (ScenePlayer.held) ScenePlayer.stop(this)
        ScenePlayer.forget()
    }

    private fun whenOf(s: Scenes.Scene) = when (s.switch) {
        Scenes.Switch.BAR -> ScenePlayer.WHEN_BAR
        Scenes.Switch.SCENE_END -> ScenePlayer.WHEN_END
        Scenes.Switch.NOW -> ScenePlayer.WHEN_NOW
    }

    private fun playOrStop() {
        if (ScenePlayer.info().state == 1) { ScenePlayer.stop(this); view.playing = false; view.playBar = -1f; return }
        say(tr("Préparation des sons…", "Getting the sounds ready…"), short = true)
        ScenePlayer.play(this, SceneStore.current, view.bpm, ScenePlayer.WHEN_NOW) { err ->
            if (err != null) say(err)
            else {
                if (ScenePlayer.dryLanes > 0) say(tr("${ScenePlayer.dryLanes} ligne(s) avec effets jouent sans effet : 4 lignes à effets au plus.", "${ScenePlayer.dryLanes} row(s) with effects play dry: 4 rows with effects at most."))
                // a scene that does not move, or moves without a sound: said (and the numbers, to tell what is wrong)
                ui.postDelayed({
                    val i = ScenePlayer.info()
                    val d = FloatArray(4); Native.sceneDebug(d)
                    val facts = "état ${i.state}, mesure ${"%.2f".format(i.bar)}, moteur : ${d[0].toInt()} appels (${d[1].toInt()} courts, ${d[2].toInt()} occupés), sons chargés ${d[3].toInt()}"
                    val pr = getSharedPreferences("fm1mix", MODE_PRIVATE)
                    val m = FloatArray(4); Native.meters(m)
                    val why = when {
                        i.state != 1 -> tr("La scène ne tourne pas (elle s'est arrêtée ou ne s'est pas lancée).", "The scene is not running (it stopped, or did not start).")
                        i.bar <= 0f && d[0] < 1f -> tr("Le moteur audio ne tourne pas : allume le FM-1 (écran principal).", "The audio engine is not running: power the FM-1 on (main screen).")
                        i.bar <= 0f -> tr("Le moteur tourne mais ne fait pas avancer la scène.", "The engine runs but does not move the scene.")
                        pr.getBoolean("muteLoop", false) -> tr("La scène joue mais la piste « Boucles » du mélangeur est coupée.", "The scene plays but the mixer's \"Loops\" strip is off.")
                        pr.getInt("gLoop", 100) < 5 -> tr("La scène joue mais le volume de la piste « Boucles » est à zéro.", "The scene plays but the mixer's \"Loops\" volume is at zero.")
                        m[2] < 0.001f -> tr("La scène avance mais aucun signal ne sort : volume général, sortie ?", "The scene moves but no signal comes out: master volume, output?")
                        else -> null
                    }
                    if (why != null) {
                        if (i.state == 1) ScenePlayer.stop(this)
                        android.app.AlertDialog.Builder(this).setTitle(tr("Pas de son", "No sound")).setMessage("$why\n\n$facts").setPositiveButton("OK", null).show()
                    }
                }, 1500)
            }
        }
    }

    /** a scene chosen: shown; while one plays, it takes over as the playing scene's "passage" setting says */
    private fun pickScene(i: Int) {
        val playing = ScenePlayer.info()
        val from = SceneStore.scenes.getOrNull(playing.tag)
        SceneStore.current = i
        show()
        if (playing.state == 1 && i != playing.tag && from != null) {
            ScenePlayer.play(this, i, view.bpm, whenOf(from)) { err -> if (err != null) say(err) }
            say(when (from.switch) {
                Scenes.Switch.BAR -> tr("Elle démarre à la prochaine mesure.", "It starts at the next bar.")
                Scenes.Switch.SCENE_END -> tr("Elle démarre à la fin de la scène en cours.", "It starts when the scene playing ends.")
                Scenes.Switch.NOW -> tr("Elle démarre tout de suite.", "It starts at once.")
            }, short = true)
        }
    }

    /** the scene [tag] says "next scene" after it: the next one queued for its end */
    private fun queueAfter(tag: Int) {
        val s = SceneStore.scenes.getOrNull(tag) ?: return
        if (s.after != Scenes.After.NEXT || s.repeat == Scenes.Repeat.LOOP) return
        val next = tag + 1
        if (next !in SceneStore.scenes.indices || SceneStore.scenes[next].clips.isEmpty()) return
        ScenePlayer.play(this, next, view.bpm, ScenePlayer.WHEN_END) { err -> if (err != null) say(err) }
    }

    private fun show() {
        view.sceneNames = SceneStore.scenes.map { it.name }
        view.sceneIndex = SceneStore.current
        view.scene = scene
    }

    private fun changed() { SceneStore.save(this); view.sceneNames = SceneStore.scenes.map { it.name }; view.invalidate() }

    private fun say(t: String, short: Boolean = false) = Toast.makeText(this, t, if (short) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()

    private fun askText(title: String, start: String, then: (String) -> Unit) {
        val d = resources.displayMetrics.density
        val f = EditText(this).apply { setText(start); setSelectAllOnFocus(true); isSingleLine = true }
        val box = FrameLayout(this).apply { setPadding((20 * d).toInt(), (8 * d).toInt(), (20 * d).toInt(), 0); addView(f) }
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setPositiveButton("OK") { _, _ -> then(f.text.toString().trim()) }
            .setNegativeButton(tr("Annuler", "Cancel"), null).show()
        f.requestFocus()
    }

    // ------------------------------------------------------------------ scenes

    private fun newScene() {
        val n = SceneStore.scenes.size + 1
        askText(tr("Nouvelle scène", "New scene"), tr("Scène $n", "Scene $n")) { name ->
            SceneStore.scenes += Scenes.Scene(name.ifEmpty { tr("Scène $n", "Scene $n") })
            SceneStore.current = SceneStore.scenes.size - 1
            SceneStore.save(this); show()
        }
    }

    private fun sceneMenu() {
        val s = scene
        Sheet(this).show(s.name) {
            group()
            action(tr("Renommer la scène", "Rename the scene")) { askText(tr("Nom de la scène", "Scene name"), s.name) { if (it.isNotEmpty()) { s.name = it; changed(); sheet.refresh() } } }
            group(tr("Répétition", "Repeat"))
            choice(tr("Une fois", "Once"), null, s.repeat == Scenes.Repeat.ONCE) { s.repeat = Scenes.Repeat.ONCE; changed(); sheet.refresh() }
            choice(tr("En boucle", "Looping"), null, s.repeat == Scenes.Repeat.LOOP) { s.repeat = Scenes.Repeat.LOOP; changed(); sheet.refresh() }
            for (n in listOf(2, 4, 8)) choice(tr("$n fois", "$n times"), null, s.repeat == Scenes.Repeat.TIMES && s.times == n) { s.repeat = Scenes.Repeat.TIMES; s.times = n; changed(); sheet.refresh() }
            group(tr("Après la scène", "After the scene"))
            choice(tr("S'arrêter", "Stop"), null, s.after == Scenes.After.STOP) { s.after = Scenes.After.STOP; changed(); sheet.refresh() }
            choice(tr("Recommencer", "Start again"), null, s.after == Scenes.After.RESTART) { s.after = Scenes.After.RESTART; changed(); sheet.refresh() }
            choice(tr("Passer à la scène suivante", "Go to the next scene"), null, s.after == Scenes.After.NEXT) { s.after = Scenes.After.NEXT; changed(); sheet.refresh() }
            group(tr("Passage d'une scène à l'autre", "From one scene to the next"))
            choice(tr("À la fin de la mesure", "At the end of the bar"), null, s.switch == Scenes.Switch.BAR) { s.switch = Scenes.Switch.BAR; changed(); sheet.refresh() }
            choice(tr("À la fin de la scène", "At the end of the scene"), null, s.switch == Scenes.Switch.SCENE_END) { s.switch = Scenes.Switch.SCENE_END; changed(); sheet.refresh() }
            choice(tr("Tout de suite", "At once"), null, s.switch == Scenes.Switch.NOW) { s.switch = Scenes.Switch.NOW; changed(); sheet.refresh() }
            group(tr("Tempo", "Tempo"))
            choice(tr("Celui de l'app", "The app's"), null, s.bpm <= 0f) { s.bpm = 0f; changed(); sheet.refresh() }
            action(tr("Un tempo propre à la scène", "A tempo of its own"), if (s.bpm > 0f) "%.1f BPM".format(s.bpm) else null) {
                askText(tr("Tempo (BPM)", "Tempo (BPM)"), if (s.bpm > 0f) "%.1f".format(s.bpm) else "120") { t ->
                    t.replace(',', '.').toFloatOrNull()?.takeIf { it in 30f..300f }?.let { s.bpm = it; changed(); sheet.refresh() } }
            }
            group()
            if (SceneStore.scenes.size > 1) action(tr("Supprimer la scène", "Delete the scene"), danger = true) {
                SceneStore.scenes.removeAt(SceneStore.current)
                SceneStore.current = (SceneStore.current - 1).coerceAtLeast(0)
                SceneStore.save(this@ScenesActivity); sheet.close(); show()
            }
        }
    }

    // ------------------------------------------------------------------ the icons: small panels (QuickPanel)

    /** the icons under the title: repeat, after the scene, passing to the next, tempo */
    private fun sceneIcon(k: Int) {
        val s = scene
        fun ch(t: String, on: Boolean, f: () -> Unit) = QuickPanel.Chip(t, on) { f(); changed(); quick?.refresh() }
        quick?.close()
        quick = QuickPanel(this).show(s.name) {
            when (k) {
                0 -> row(tr("Répétition de la scène", "Scene repeat"),
                    ch(tr("Une fois", "Once"), s.repeat == Scenes.Repeat.ONCE) { s.repeat = Scenes.Repeat.ONCE },
                    ch(tr("En boucle", "Looping"), s.repeat == Scenes.Repeat.LOOP) { s.repeat = Scenes.Repeat.LOOP },
                    *listOf(2, 4, 8).map { n -> ch(tr("$n fois", "$n times"), s.repeat == Scenes.Repeat.TIMES && s.times == n) { s.repeat = Scenes.Repeat.TIMES; s.times = n } }.toTypedArray())
                1 -> row(tr("Après la scène", "After the scene"),
                    ch(tr("S'arrêter", "Stop"), s.after == Scenes.After.STOP) { s.after = Scenes.After.STOP },
                    ch(tr("Recommencer", "Start again"), s.after == Scenes.After.RESTART) { s.after = Scenes.After.RESTART },
                    ch(tr("Scène suivante", "Next scene"), s.after == Scenes.After.NEXT) { s.after = Scenes.After.NEXT })
                2 -> {
                    row(tr("Passage vers une autre scène", "Passing to another scene"),
                        ch(tr("Fin de mesure", "End of the bar"), s.switch == Scenes.Switch.BAR) { s.switch = Scenes.Switch.BAR },
                        ch(tr("Fin de scène", "End of the scene"), s.switch == Scenes.Switch.SCENE_END) { s.switch = Scenes.Switch.SCENE_END },
                        ch(tr("Tout de suite", "At once"), s.switch == Scenes.Switch.NOW) { s.switch = Scenes.Switch.NOW })
                    note(tr("Quand tu touches une autre scène pendant la lecture.", "When you touch another scene while one plays."))
                }
                else -> {
                    val now = ScenePlayer.bpmOf(s, view.bpm)
                    title(tr("Tempo · %.1f BPM", "Tempo · %.1f BPM").format(now) + if (s.bpm <= 0f) tr(" (celui de l'app)", " (the app's)") else "")
                    fun nudge(dv: Float) = ch(if (dv > 0) "+${"%g".format(dv)}" else "%g".format(dv), false) { s.bpm = (ScenePlayer.bpmOf(s, view.bpm) + dv).coerceIn(30f, 300f) }
                    row(null, nudge(-5f), nudge(-1f), nudge(-0.1f), nudge(0.1f), nudge(1f), nudge(5f))
                    row(null,
                        ch(tr("Celui de l'app", "The app's"), s.bpm <= 0f) { s.bpm = 0f },
                        QuickPanel.Chip(tr("Saisir…", "Type…")) {
                            askText(tr("Tempo (BPM)", "Tempo (BPM)"), "%.1f".format(now)) { t ->
                                t.replace(',', '.').toFloatOrNull()?.takeIf { it in 30f..300f }?.let { s.bpm = it; changed(); quick?.refresh() } }
                        })
                }
            }
        }
    }

    private var quick: QuickPanel? = null

    /** which part a panel works on, when the clip has several (one row of chips) */
    private fun QuickPanel.partRow(c: Scenes.Clip, k: Int, pick: (Int) -> Unit) {
        if (c.parts.size > 1) row(tr("Morceau", "Part"), *c.parts.mapIndexed { i, p -> QuickPanel.Chip("${i + 1}. ${p.name}".take(18), i == k) { pick(i) } }.toTypedArray())
    }

    private fun volumePanel(id: Int) {
        val c = scene.clip(id) ?: return
        quick?.close()
        quick = QuickPanel(this).show(tr("Volume · ${c.name}", "Volume · ${c.name}")) {
            row(null, *listOf(125, 100, 75, 50, 25).map { v -> QuickPanel.Chip("$v %", (c.gain * 100).toInt() == v) { c.gain = v / 100f; changed(); refresh() } }.toTypedArray())
            note(tr("Le volume de tout le clip. Chaque morceau a le sien dans sa fiche.", "The whole clip's volume. Each part has its own in its sheet."))
        }
    }

    private fun lengthPanel(id: Int) {
        val c = scene.clip(id) ?: return
        var k = 0
        quick?.close()
        quick = QuickPanel(this).show(tr("Durée · ${c.name}", "Length · ${c.name}")) {
            val part = c.parts.getOrNull(k) ?: return@show
            partRow(c, k) { k = it; refresh() }
            row(tr("Durée d'un passage", "A pass's length"), *listOf(1, 2, 4, 8, 16).map { b ->
                QuickPanel.Chip(tr("$b mes.", "$b bar"), part.bars == b) { part.bars = b; Scenes.settle(scene, id); changed(); refresh() } }.toTypedArray())
            row(tr("Passages", "Passes"), *listOf(1, 2, 4, 8).map { n ->
                QuickPanel.Chip("$n ×", part.repeats == n) { part.repeats = n; Scenes.settle(scene, id); changed(); refresh() } }.toTypedArray())
            note(tr("Le clip dure ${c.length} mesure(s) en tout.", "The clip lasts ${c.length} bar(s) in all."))
        }
    }

    private fun fxPanel(id: Int) {
        val c = scene.clip(id) ?: return
        var k = 0
        quick?.close()
        quick = QuickPanel(this).show(tr("Effet · ${c.name}", "Effect · ${c.name}")) {
            val part = c.parts.getOrNull(k) ?: return@show
            partRow(c, k) { k = it; refresh() }
            val pts = Scenes.decodeGesture(part.gesture)
            row(tr("Effet", "Effect"),
                QuickPanel.Chip(fxLabel(part.fx) ?: tr("Choisir…", "Choose…"), part.fx != null) {
                    pickFx(tr("Effet de ${part.name}", "${part.name}'s effect"), part.fx) { fx -> part.fx = fx; if (fx == null) part.gesture = null; changed(); refresh() }
                },
                *(if (part.fx != null) arrayOf(QuickPanel.Chip(tr("Aucun", "None"), danger = true) { part.fx = null; part.gesture = null; changed(); refresh() }) else emptyArray<QuickPanel.Chip>()))
            row(tr("Geste au pad", "Pad gesture"),
                QuickPanel.Chip(tr("● Enregistrer", "● Record")) { quick?.close(); recordGesture(id, k) },
                *(if (pts.isNotEmpty()) arrayOf(QuickPanel.Chip(tr("Effacer le geste", "Clear the gesture"), danger = true) { part.gesture = null; changed(); refresh() }) else emptyArray<QuickPanel.Chip>()))
            note(if (pts.isEmpty()) tr("Sans geste, l'effet reste au repos pendant le morceau.", "Without a gesture, the effect stays at rest over the part.") else tr("Geste enregistré : rejoué à chaque passage.", "Gesture recorded: played at each pass."))
        }
    }

    // ------------------------------------------------------------------ a sound of the bank, put in the scene

    private fun barsOf(a: FileTools.Audio): Int {
        SoundBank.metaOf(this, a.folder, a.name)?.bars?.takeIf { it > 0 }?.let { return it }
        return if (a.ms > 0) LoopTempo.autoBars(a.ms / 1000f) else 4
    }

    /** a sound of the bank chosen by family; [then] gets it, its family and its bars */
    private fun pickSound(title: String, then: (FileTools.Audio, SoundBank.Family?, Int) -> Unit) {
        Sheet(this).show(title) {
            if (sounds.isEmpty()) { note(tr("La banque est vide (ou se lit encore). Enregistre un son, ou réessaie dans un instant.", "The bank is empty (or still being read). Record a sound, or try again in a moment.")); return@show }
            group(tr("Familles", "Families"))
            for (f in SoundBank.Family.values()) {
                val l = sounds.filter { SoundBank.familyOf(it.folder) == f }
                if (l.isEmpty()) continue
                nav(f.label, "${l.size}") { sheet.push(f.label) { soundList(l, f, then) } }
            }
            val loose = sounds.filter { SoundBank.familyOf(it.folder) == null }
            if (loose.isNotEmpty()) nav(tr("À classer", "To sort"), "${loose.size}") { sheet.push(tr("À classer", "To sort")) { soundList(loose, null, then) } }
        }
    }

    private fun Sheet.Page.soundList(l: List<FileTools.Audio>, f: SoundBank.Family?, then: (FileTools.Audio, SoundBank.Family?, Int) -> Unit) {
        group()
        for (a in l.take(300)) {
            val bars = barsOf(a)
            nav(SoundBank.stem(a.name), tr("$bars mes.", "$bars bars")) { sheet.close(); then(a, f, bars) }
        }
    }

    private fun pickSound(lane: Int, bar: Int) = pickSound(tr("Poser une boucle", "Put a loop")) { a, f, bars ->
        val c = Scenes.add(scene, a.uri.toString(), SoundBank.stem(a.name), bars, bar, f?.folder ?: "")
        Scenes.moveTo(scene, c.id, bar, lane)
        view.selected = c.id
        changed()
    }

    // ------------------------------------------------------------------ effects (the pad's)

    private fun fxLabel(id: String?): String? = id?.let { i -> FxState.catalog?.all?.firstOrNull { it.id == i }?.label ?: i }

    /** an effect of the pad, or none; [then] gets its id (null: none) */
    private fun pickFx(title: String, now: String?, then: (String?) -> Unit) {
        Sheet(this).show(title) {
            group()
            choice(tr("Aucun effet", "No effect"), null, now == null) { sheet.close(); then(null) }
            val all = FxState.catalog?.all.orEmpty()
            if (all.isEmpty()) { note(tr("La liste des effets se charge avec l'écran principal : reviens-y une fois, puis réessaie.", "The effects' list loads with the main screen: go back to it once, then try again.")); return@show }
            for (t in all.map { it.type }.distinct()) {
                group(t.ifEmpty { null })
                for (fx in all.filter { it.type == t }) choice(fx.label, null, now == fx.id) { sheet.close(); then(fx.id) }
            }
        }
    }

    // ------------------------------------------------------------------ a clip, its suite

    private fun clipSheet(id: Int) {
        val c = scene.clip(id) ?: return
        Sheet(this).show(c.name) {
            group()
            info(tr("Départ", "Start"), Scenes.label(scene, c))
            info(tr("Durée", "Length"), tr("${c.length} mesure(s)", "${c.length} bar(s)"))
            action(tr("Changer le lien", "Change the link")) { sheet.close(); linkSheet(id) }
            action(tr("Renommer", "Rename"), c.name) { askText(tr("Nom du clip", "Clip name"), c.name) { if (it.isNotEmpty()) { c.name = it; changed(); sheet.refresh() } } }
            group(tr("Suite des morceaux", "The parts, in order"))
            for ((k, part) in c.parts.withIndex()) {
                val sub = listOfNotNull(tr("${part.length} mes.", "${part.length} bars"), fxLabel(part.fx)).joinToString(" · ")
                nav("${k + 1}. ${part.name}", sub, null, tag = SoundBank.byFolder(part.family)?.label) { sheet.push(part.name) { partPage(id, k) } }
            }
            action(tr("+ Ajouter un morceau à la suite", "+ Add a part at the end")) {
                pickSound(tr("Morceau suivant", "Next part")) { a, f, bars ->
                    Scenes.addPart(scene, id, Scenes.Part(a.uri.toString(), SoundBank.stem(a.name), bars, family = f?.folder ?: ""))
                    changed(); clipSheet(id)
                }
                sheet.close()
            }
            group(tr("Effet", "Effect"))
            action(tr("Même effet sur tous les morceaux…", "Same effect on every part…")) {
                pickFx(tr("Effet pour tout le clip", "Effect for the whole clip"), c.parts.map { it.fx }.distinct().singleOrNull()) { fx -> Scenes.sameFx(scene, id, fx); changed() }
            }
            note(tr("Chaque morceau peut avoir son effet (ouvre-le) : il joue sur toute sa durée, réglé au repos, le précédent s'éteint avec sa queue. 4 lignes à effets au plus jouent en même temps (elles empruntent les pistes d'effets des 4 boucles du jam).", "Each part may have its effect (open it): it plays over the whole part, at rest, the one before rings out. 4 rows with effects at most play together (they borrow the jam loops' effect tracks)."))
            group(tr("Volume du clip", "Clip volume"))
            for (v in listOf(100, 75, 50, 25)) choice("$v %", null, (c.gain * 100).toInt() == v) { c.gain = v / 100f; changed(); sheet.refresh() }
            group()
            action(tr("Retirer de la scène", "Remove from the scene"), danger = true) { Scenes.remove(scene, id); view.selected = -1; changed(); sheet.close() }
        }
    }

    private fun Sheet.Page.partPage(id: Int, k: Int) {
        val c = scene.clip(id) ?: return
        val part = c.parts.getOrNull(k) ?: return
        group()
        info(tr("Son", "Sound"), part.name)
        action(tr("Effet", "Effect"), fxLabel(part.fx) ?: tr("aucun", "none")) {
            pickFx(tr("Effet de ${part.name}", "${part.name}'s effect"), part.fx) { fx -> part.fx = fx; if (fx == null) part.gesture = null; changed(); sheet.refresh() }
        }
        val pts = Scenes.decodeGesture(part.gesture)
        action(tr("Jouer l'effet au pad et l'enregistrer", "Play the effect on the pad and record it"),
            if (pts.isEmpty()) tr("au repos pour l'instant", "at rest for now") else tr("geste enregistré", "gesture recorded")) {
            sheet.close(); recordGesture(id, k)
        }
        if (pts.isNotEmpty()) action(tr("Effacer le geste (effet au repos)", "Clear the gesture (effect at rest)")) { part.gesture = null; changed(); sheet.refresh() }
        group(tr("Durée d'un passage", "A pass's length"))
        for (b in listOf(1, 2, 4, 8, 16)) choice(tr("$b mesure(s)", "$b bar(s)"), null, part.bars == b) { part.bars = b; Scenes.settle(scene, id); changed(); sheet.refresh() }
        group(tr("Passages", "Passes"))
        for (n in listOf(1, 2, 4, 8)) choice(tr("$n fois", "$n times"), null, part.repeats == n) { part.repeats = n; Scenes.settle(scene, id); changed(); sheet.refresh() }
        group(tr("Volume", "Volume"))
        for (v in listOf(100, 75, 50, 25)) choice("$v %", null, (part.gain * 100).toInt() == v) { part.gain = v / 100f; changed(); sheet.refresh() }
        group(tr("Place dans la suite", "Place in the suite"))
        if (k > 0) action(tr("Monter (jouer plus tôt)", "Move up (play earlier)")) { Scenes.movePart(scene, id, k, -1); changed(); sheet.pop(); sheet.refresh() }
        if (k < c.parts.size - 1) action(tr("Descendre (jouer plus tard)", "Move down (play later)")) { Scenes.movePart(scene, id, k, 1); changed(); sheet.pop(); sheet.refresh() }
        action(tr("Dupliquer", "Duplicate")) { Scenes.duplicatePart(scene, id, k); changed(); sheet.pop(); sheet.refresh() }
        if (c.parts.size > 1) action(tr("Retirer ce morceau", "Remove this part"), danger = true) { Scenes.removePart(scene, id, k); changed(); sheet.pop(); sheet.refresh() }
    }

    // ------------------------------------------------------------------ an effect played on the pad, kept

    /**
     * The pad over the scene, for part [k] of clip [id]: the scene plays from its start, the finger moves the part's
     * effect (heard at once); while the part plays, the gesture is recorded (beats from the part's start). Kept, it is
     * played back at each pass in place of the effect at rest.
     */
    private fun recordGesture(id: Int, k: Int) {
        val c = scene.clip(id) ?: return
        val part = c.parts.getOrNull(k) ?: return
        if (part.fx == null) {
            pickFx(tr("D'abord l'effet de ${part.name}", "First ${part.name}'s effect"), null) { fx -> if (fx != null) { part.fx = fx; changed(); recordGesture(id, k) } }
            return
        }
        val sceneIdx = SceneStore.current
        val bpm = ScenePlayer.bpmOf(scene, view.bpm)
        val fx = FxState.catalog?.all?.firstOrNull { it.id == part.fx }
        val d = resources.displayMetrics.density
        val status = android.widget.TextView(this).apply { textSize = 14f; setPadding(0, 0, 0, (8 * d).toInt()) }
        val padV = GesturePadView(this).apply { xLabel = fx?.xLabel ?: "X"; yLabel = fx?.yLabel ?: "Y"; trace = Scenes.decodeGesture(part.gesture) }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), 0)
            addView(status); addView(padV)
        }
        val got = ArrayList<Scenes.Pt>()
        var startBar = 0f; var lenBars = 1f
        var lastBar = -1f; var lastAt = 0L
        var phase = 0                       // 0 waiting, 1 playing before the part, 2 recording, 3 done
        fun place() {
            val st = Scenes.starts(scene)
            startBar = ((st[id] ?: 0) + (scene.clip(id)?.partStarts()?.getOrNull(k) ?: 0)).toFloat()
            lenBars = part.length.toFloat()
        }
        fun say(t: String) { status.text = t }
        place()
        say(tr("« Enregistrer » : la scène part du début ; ton geste est gardé pendant « ${part.name} » (mesures ${startBar.toInt() + 1} à ${(startBar + lenBars).toInt()}). Le pad s'entend dès que la scène joue.",
            "\"Record\": the scene plays from its start; your gesture is kept while \"${part.name}\" plays (bars ${startBar.toInt() + 1} to ${(startBar + lenBars).toInt()}). The pad is heard as soon as the scene plays."))
        val lane = c.lane
        padV.onFinger = { x, y, down ->
            val heard = ScenePlayer.touch(lane, x, y, down)
            if (phase == 2 && lastBar >= 0f) {
                val bar = lastBar + (System.currentTimeMillis() - lastAt) / 1000f * bpm / 240f
                val beat = (bar - startBar) * 4f
                if (beat >= 0f && beat < lenBars * 4f) got += Scenes.Pt(beat, x, y, down)
                padV.trace = ArrayList(got)
            }
            if (!heard && phase >= 1) say(tr("Cette ligne n'a pas de piste d'effet libre (4 lignes à effets au plus).", "This row has no effect track free (4 rows with effects at most)."))
        }
        var dlg: AlertDialog? = null
        val poll = object : Runnable {
            override fun run() {
                val i = ScenePlayer.info()
                if (i.state == 1 && i.tag == sceneIdx) {
                    lastBar = i.bar; lastAt = System.currentTimeMillis()
                    if (phase == 1 && i.bar >= startBar) { phase = 2; padV.recording = true; say(tr("● Enregistrement…", "● Recording…")) }
                    if (phase == 1) say(tr("La scène joue : « ${part.name} » commence dans ${"%.1f".format(startBar - i.bar)} mesure(s).", "The scene plays: \"${part.name}\" starts in ${"%.1f".format(startBar - i.bar)} bar(s)."))
                    padV.progress = if (phase == 2) (i.bar - startBar) / lenBars else -1f
                    if (phase == 2 && i.bar >= startBar + lenBars) finish()
                } else if (phase == 2) finish()
                if (phase in 1..2) ui.postDelayed(this, 30)
            }
            fun finish() {
                phase = 3; padV.recording = false; padV.progress = -1f
                ScenePlayer.stop(this@ScenesActivity)
                if (got.isNotEmpty() && got.last().down) got += Scenes.Pt(lenBars * 4f - 0.01f, got.last().x, got.last().y, false)
                say(if (got.isEmpty()) tr("Aucun geste pendant le morceau : rien à garder. Recommence quand tu veux.", "No gesture during the part: nothing to keep. Try again when you like.")
                    else tr("Geste enregistré (${got.size} points). « Garder » le remplace dans le morceau.", "Gesture recorded (${got.size} points). \"Keep\" puts it in the part."))
                dlg?.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = got.isNotEmpty()
                dlg?.getButton(AlertDialog.BUTTON_NEUTRAL)?.text = tr("Recommencer", "Again")
            }
        }
        dlg = AlertDialog.Builder(this)
            .setTitle(tr("Pad : ${part.name} · ${fxLabel(part.fx) ?: ""}", "Pad: ${part.name} · ${fxLabel(part.fx) ?: ""}"))
            .setView(box)
            .setPositiveButton(tr("Garder", "Keep"), null)
            .setNeutralButton(tr("Enregistrer", "Record"), null)
            .setNegativeButton(tr("Fermer", "Close"), null)
            .create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                part.gesture = Scenes.encodeGesture(got); changed(); dlg.dismiss()
                say(tr("Geste gardé.", "Gesture kept."))
            }
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                got.clear(); padV.trace = emptyList(); place()
                phase = 1
                say(tr("Préparation des sons…", "Getting the sounds ready…"))
                ScenePlayer.play(this, sceneIdx, view.bpm, ScenePlayer.WHEN_NOW, skip = id to k) { err ->
                    if (err != null) { phase = 0; say(err) } else ui.post(poll)
                }
            }
        }
        dlg.setOnDismissListener { ui.removeCallbacks(poll); phase = 3; if (ScenePlayer.held) ScenePlayer.stop(this) }
        dlg.show()
    }

    /** the flow chart: [from] dragged onto [to]: with it, or when it ends */
    private fun linkDrop(from: Int, to: Int) {
        val a = scene.clip(from) ?: return
        val b = scene.clip(to) ?: return
        if (Scenes.dependsOn(scene, to, from)) { say(tr("${b.name} attend déjà ${a.name} : ce lien ferait une boucle sans fin.", "${b.name} already waits for ${a.name}: that link would loop for ever.")); return }
        Sheet(this).show(tr("${a.name} démarre…", "${a.name} starts…")) {
            group()
            nav(tr("avec ${b.name}", "with ${b.name}")) { sheet.push(tr("Avec ${b.name}", "With ${b.name}")) { offsets(from, Scenes.Anchor.START, to) } }
            nav(tr("à la fin de ${b.name}", "when ${b.name} ends")) { sheet.push(tr("À la fin de ${b.name}", "When ${b.name} ends")) { offsets(from, Scenes.Anchor.END, to) } }
        }
    }

    /** the flow chart's "+": a loop of the bank, starting when the card chosen ends (or at the scene's start) */
    private fun addAfter(after: Int) = pickSound(tr("Ajouter une boucle", "Add a loop")) { a, f, bars ->
        val c = Scenes.add(scene, a.uri.toString(), SoundBank.stem(a.name), bars, 0, f?.folder ?: "")
        if (after >= 0) Scenes.link(scene, c.id, Scenes.Anchor.END, after, 0)
        view.selected = c.id
        changed()
    }

    /** the link's sheet: from the scene's start, or from another clip's start or end, N bars after */
    private fun linkSheet(id: Int) {
        val c = scene.clip(id) ?: return
        val st = Scenes.starts(scene)
        Sheet(this).show(tr("Lien de ${c.name}", "${c.name}'s link")) {
            group(tr("Maintenant", "Now"))
            info(tr("Départ", "Start"), Scenes.label(scene, c))
            group(tr("Démarre…", "Starts…"))
            choice(tr("à sa place, sans lien", "where it is, unlinked"), null, c.link.anchor == Scenes.Anchor.SCENE) { Scenes.unlink(scene, id); changed(); sheet.refresh() }
            val others = scene.clips.filter { it.id != id }
            for (o in others) {
                val loops = Scenes.dependsOn(scene, o.id, id)
                if (loops) continue
                nav(tr("avec ${o.name}", "with ${o.name}"), if (c.link.anchor == Scenes.Anchor.START && c.link.to == o.id) "✓" else null) {
                    sheet.push(tr("Avec ${o.name}", "With ${o.name}")) { offsets(id, Scenes.Anchor.START, o.id) } }
                nav(tr("à la fin de ${o.name}", "when ${o.name} ends"), if (c.link.anchor == Scenes.Anchor.END && c.link.to == o.id) "✓" else null) {
                    sheet.push(tr("À la fin de ${o.name}", "When ${o.name} ends")) { offsets(id, Scenes.Anchor.END, o.id) } }
            }
            if (others.isEmpty()) note(tr("Pose une autre boucle pour pouvoir les lier.", "Put another loop to be able to link them."))
            else if (others.any { Scenes.dependsOn(scene, it.id, id) }) note(tr("Les boucles qui attendent déjà celle-ci ne sont pas proposées (ça ferait une boucle sans fin).", "Loops already waiting for this one are not offered (that would loop for ever)."))
            if (st.isEmpty()) return@show
        }
    }

    private fun Sheet.Page.offsets(id: Int, anchor: Scenes.Anchor, to: Int) {
        val c = scene.clip(id) ?: return
        group()
        for (n in listOf(0, 1, 2, 4, 8)) {
            val t = when {
                n == 0 && anchor == Scenes.Anchor.START -> tr("en même temps", "at the same time")
                n == 0 -> tr("tout de suite", "right away")
                else -> tr("$n mesure(s) après", "$n bar(s) after")
            }
            choice(t, null, c.link == Scenes.Link(anchor, to, n)) {
                if (Scenes.link(scene, id, anchor, to, n)) { changed(); sheet.close() }
                else say(tr("Ce lien ferait une boucle sans fin.", "That link would loop for ever."))
            }
        }
    }
}
