/*
 * FM1 Mix: the tips (0.84): every gesture and shortcut of the app, in families by where they are done, each with a
 * drawn pictogram of the gesture and a small map of the screen (the zone lit); and a few "how to" guides first.
 * Read only: nothing here opens anything. Settings › Session › Astuces, and the ⋮ tab.
 * Copyright (C) 2026 RichAldana. Licence: GPL-3.0-only, as the rest of the app.
 */
package app.fm1mix

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

object Tips {
    /** the gestures drawn */
    enum class G { TAP, HOLD, DOUBLE, SWIPE, TWO, DRAG, FM1, SET }
    /** where on the screen */
    enum class Z { TOP, MID, BOTTOM, PANELS, SHEET, FM1 }

    /** a tip: its gesture (and how long, for a hold), where, what it does */
    class Tip(val g: G, val z: Z, val where: String, val what: String, val hold: String? = null)
    class Family(val name: String, val sub: String, val tips: List<Tip>)
    class Guide(val name: String, val sub: String, val steps: List<String>)

    fun guides(): List<Guide> = listOfNotNull(
        Guide(tr("Jouer l'émulé depuis ton FM-1", "Play the emulated FM-1 from yours"), tr("Les firmwares Remote, PANEL MIDI", "The Remote firmwares, PANEL MIDI"), listOf(
            tr("Ouvre le catalogue (bouton fourche du bandeau) : LOOM-8 Remote et Skiff Remote y sont, à côté des firmwares du Hub.", "Open the catalogue (the fork button in the bar): LOOM-8 Remote and Skiff Remote are there, beside the Hub's firmwares."),
            tr("Flashe-le sur ton FM-1 : Réglages › Firmware › Flasher le FM-1 (ou sa page d'installation dans Chrome).", "Flash it to your FM-1: Settings › Firmware › Flash the FM-1 (or its install page in Chrome)."),
            tr("Branche le FM-1 en USB au téléphone.", "Plug the FM-1 into the phone over USB."),
            tr("Active le prêt du panneau : appui long sur le voyant MIDI, ou GLO + FX une seconde sur le FM-1, ou le bouton « Qui joue » du bandeau.", "Turn the panel lending on: long press on the MIDI light, or GLO + FX for a second on the FM-1, or the \"Who plays\" button in the bar."),
            tr("Ses touches, encodeurs et MASTER jouent l'émulé ; ses voyants montrent ceux de l'émulé. Même geste pour arrêter.", "Its keys, encoders and MASTER play the emulated one; its lights show the emulated one's. The same gesture stops it."))),
        Guide(tr("Changer de firmware émulé", "Change the emulated firmware"), tr("Le catalogue, les mises à jour", "The catalogue, the updates"), listOf(
            tr("Bouton fourche du bandeau, ou Réglages › Firmware › Firmware de l'émulé.", "The fork button in the bar, or Settings › Firmware › Emulated FM-1's firmware."),
            tr("Le catalogue suit le Hub : une mise à jour disponible est signalée.", "The catalogue follows the Hub: an available update is flagged."),
            tr("Choisis un firmware : il est téléchargé, vérifié, et l'émulé redémarre dessus.", "Pick a firmware: it is downloaded, checked, and the emulated FM-1 restarts on it."),
            tr("Chaque firmware garde sa mémoire (presets, réglages) : revenir à un autre le retrouve comme tu l'avais laissé.", "Each firmware keeps its memory (presets, settings): going back to one finds it as you left it."))),
        Guide(tr("Sauver avant de désinstaller", "Save before uninstalling"), tr("Ce qui part, ce qui reste", "What goes, what stays"), listOf(
            tr("Désinstaller efface les réglages, le mixeur, les effets, les motions et la mémoire des firmwares émulés.", "Uninstalling erases the settings, the mixer, the effects, the motions and the emulated firmwares' memory."),
            tr("Restent sur le téléphone : tes enregistrements (Musique/FM1 Mix), tes projets, firmwares et set-ups (Documents/FM1 Mix).", "Left on the phone: your recordings (Music/FM1 Mix), your projects, firmwares and set-ups (Documents/FM1 Mix)."),
            tr("Avant : Réglages › Projets et sons › Enregistrer un projet maintenant. Il garde tout, et les sons de tes boucles.", "Before: Settings › Projects and sounds › Save a project now. It keeps everything, and your loops' sounds."),
            tr("Après la réinstallation : Projets et sons › Reprendre mes anciens fichiers, puis ouvre ton projet.", "After reinstalling: Projects and sounds › Take back my old files, then open your project."))),
        Guide(tr("Composer sa session", "Compose your session"), tr("Moins de fonctions, moins de retard", "Fewer functions, less delay"), listOf(
            tr("Réglages › Ma session : choisis une session type, ou « Composer à partir de l'état actuel ».", "Settings › My session: pick a ready-made one, or \"Compose from the current state\"."),
            tr("Coche les fonctions que tu gardes : le retard et la charge estimés se recalculent à chaque case.", "Tick the functions you keep: the estimated delay and load follow each box."),
            tr("Chaque composition garde sa latence et la vitesse de l'émulateur.", "Each composition keeps its delay and the emulator's speed."),
            tr("Trois compositions à toi au plus ; une fonction retirée ne coûte plus rien au moteur.", "Three compositions of yours at most; a function taken out costs the engine nothing."))),
        Guide(tr("Brancher un clavier ou un contrôleur", "Plug a keyboard or a controller"), tr("USB, Bluetooth, profils", "USB, Bluetooth, profiles"), listOf(
            tr("En USB, directement ou par un hub : plusieurs contrôleurs marchent ensemble.", "Over USB, directly or through a hub: several controllers work together."),
            tr("En Bluetooth : Réglages › MIDI et contrôleurs › Appareils et Bluetooth.", "Over Bluetooth: Settings › MIDI and controllers › Devices and Bluetooth."),
            tr("Un clavier qui a un profil est réglé dès qu'il est branché ; sinon « Apprendre un clavier… ».", "A keyboard with a profile is set up as soon as it is plugged in; otherwise \"Learn a keyboard…\"."),
            tr("Faders de l'écran : tiens un doigt 1,5 s sur un fader, puis bouge un fader du contrôleur pour les lier.", "The screen's faders: hold a finger on one for 1.5 s, then move a controller's fader to link them."))),
        if (!Edition.SCENES) null else Guide(tr("Construire une scène", "Build a scene"), tr("Édition Scènes", "Scenes edition"), listOf(
            tr("Réglages › Projets et sons › Scènes : le planning, 8 lignes de mesures.", "Settings › Projects and sounds › Scenes: the planning, 8 rows of bars."),
            tr("Touche une cellule vide : choisis un son de la banque, par famille.", "Touch an empty cell: pick a sound of the bank, by family."),
            tr("Touche le bloc : sa carte d'icônes. Lien : il démarre avec ou après un autre ; onde : son, enveloppe, égaliseur.", "Touch the block: its card of icons. Link: it starts with or after another; wave: sound, envelope, equaliser."),
            tr("« ▶ Écouter le morceau » le joue seul en boucle ; chaque réglage s'entend 0,3 s après.", "\"▶ Hear the part\" plays it alone, looping; each setting is heard 0.3 s later."),
            tr("Casque : isoler un ou plusieurs clips ; « Tout » pour tout réentendre.", "Headphones: isolate one or more clips; \"All\" to hear everything again."),
            tr("Icône réglages › ● Enregistrer : joue l'effet au pad sur le morceau, en boucle ; « Garder » retient la dernière prise.", "Settings icon › ● Record: play the effect on the pad over the part, looping; \"Keep\" takes the last take."))),
    )

    fun families(): List<Family> = listOfNotNull(
        Family(tr("Naviguer", "Getting around"), tr("Panneaux, bandeau, réglages", "Panels, bar, settings"), listOf(
            Tip(G.SET, Z.SHEET, tr("Tourner le téléphone (paysage)", "Turning the phone (landscape)"), tr("Le FM-1 en entier en haut, la barre en bloc à sa droite, le clavier en long en bas. Réglages › Écran de jeu › Orientation de l'écran : automatique, portrait ou paysage", "The whole FM-1 on top, the bar as a block on its right, the long keyboard below. Settings › Playing screen › Screen orientation: automatic, portrait or landscape")),
            Tip(G.TAP, Z.BOTTOM, tr("Les pastilles à gauche du bas (paysage)", "The pastilles left of the bottom (landscape)"), tr("Clavier, pads, mixeur, faders, accords, séquenceur : dans l'ordre de tes panneaux du bas", "Keyboard, pads, mixer, faders, chords, sequencer: in your bottom panels' order")),
            Tip(G.TAP, Z.MID, tr("Le bord droit du FM-1 (paysage)", "The FM-1's right edge (landscape)"), tr("Les pastilles des autres panneaux du haut ; une pastille rabat son panneau sur le FM-1, le bas reste jouable. La poignée (ou la même pastille) le remonte", "The pastilles of the other top panels; one folds its panel over the FM-1, the bottom stays playable. The grip (or the same pastille) folds it back")),
            Tip(G.DRAG, Z.MID, tr("La poignée d'une fenêtre rabattue (paysage)", "A folded-down window's grip (landscape)"), tr("Tire-la : vers le haut la fenêtre rapetisse (tout en haut, elle se referme), vers le bas elle grandit ; chaque panneau garde sa hauteur", "Pull it: up the window shrinks (at the top, it folds away), down it grows; each panel keeps its height")),
            Tip(G.SWIPE, Z.PANELS, tr("Un panneau, depuis son bord", "A panel, from its edge"), tr("Passe au panneau suivant ou précédent", "Goes to the next or previous panel")),
            Tip(G.TWO, Z.PANELS, tr("Deux doigts, n'importe où sur un panneau", "Two fingers, anywhere on a panel"), tr("Change de panneau ; un seul doigt reste libre pour jouer (option)", "Changes panel; one finger stays free to play (an option)")),
            Tip(G.TAP, Z.PANELS, tr("Les points sous un panneau", "The dots under a panel"), tr("Ouvre directement ce panneau", "Opens that panel at once")),
            Tip(G.SWIPE, Z.TOP, tr("Le bandeau du haut, vers la gauche", "The top bar, to the left"), tr("Les projets : enregistrer, ouvrir, exporter", "The projects: save, open, export")),
            Tip(G.TAP, Z.TOP, tr("Le bouton ⋮ en haut à droite", "The ⋮ button, top right"), tr("Un petit onglet de raccourcis vers chaque page des réglages", "A small tab of shortcuts to each settings page")),
            Tip(G.TAP, Z.TOP, tr("La pastille du tempo", "The tempo's pill"), tr("Qui mène, qui suit, démarrer, tout arrêter", "Who leads, who follows, start, stop all")),
            Tip(G.HOLD, Z.TOP, tr("Le bouton Sortie du son, puis glisser", "The sound output button, then slide"), tr("Avec plusieurs FM-1 : un éventail pour choisir où va le son", "With several FM-1s: a fan to pick where the sound goes"), "1,5 s"),
            Tip(G.SWIPE, Z.SHEET, tr("L'en-tête d'une fenêtre de réglages, vers le bas", "A settings window's header, downwards"), tr("Remonte d'une page, puis ferme", "Goes up a page, then closes")),
            Tip(G.DRAG, Z.SHEET, tr("Le carrousel de l'ordre des panneaux", "The panels' order carousel"), tr("Choisit le panneau ; « Plus tôt » et « Plus tard » le rangent", "Picks the panel; \"Earlier\" and \"Later\" move it")))),
        Family(tr("Jouer", "Playing"), tr("Potards, faders, mixeur, accords", "Knobs, faders, mixer, chords"), listOf(
            Tip(G.HOLD, Z.MID, tr("Le potard MASTER, sans bouger", "The MASTER knob, held still"), tr("Un petit potard à côté du doigt : la vitesse de tous les potards", "A small knob beside the finger: every knob's speed"), "1,5 s"),
            Tip(G.HOLD, Z.BOTTOM, tr("Un fader, sans bouger", "A fader, held still"), tr("Lui donne son CC et son canal (ou bouge un fader d'un contrôleur)", "Gives it its CC and channel (or move a controller's fader)"), "1,5 s"),
            Tip(G.DOUBLE, Z.BOTTOM, tr("Un fader", "A fader"), tr("Retour à sa valeur d'origine", "Back to its origin value")),
            Tip(G.DOUBLE, Z.BOTTOM, tr("Un bouton d'EQ ou un fader du mixeur", "A mixer EQ knob or fader"), tr("Retour au milieu (0 dB, 100 %)", "Back to the middle (0 dB, 100 %)")),
            Tip(G.TAP, Z.BOTTOM, tr("Un côté des pastilles Tonalité et Octave (accords)", "One side of the Key and Octave pills (chords)"), tr("Un cran plus haut ou plus bas", "One step up or down")),
            Tip(G.HOLD, Z.BOTTOM, tr("Les pastilles Tonalité, Octave, Gamme (accords)", "The Key, Octave, Scale pills (chords)"), tr("Le menu complet de la pastille", "The pill's whole menu"), "0,7 s"),
            Tip(G.TWO, Z.BOTTOM, tr("Une touche d'accord tenue, le joystick poussé", "A chord key held, the stick pushed"), tr("Change l'accord : Bluesy, Jazzy, Sombre… ; son nom au-dessus du joystick", "Changes the chord: Bluesy, Jazzy, Dark…; its name above the stick")),
            Tip(G.SWIPE, Z.BOTTOM, tr("D'une touche d'accord à l'autre", "From one chord key to the next"), tr("Enchaîne les accords sans lever le doigt", "Chains the chords without lifting the finger")),
            Tip(G.TAP, Z.MID, tr("OCT − et OCT + (écran ou FM-1)", "OCT − and OCT + (screen or FM-1)"), tr("Les noms des notes sur les touches suivent l'octave", "The note names on the keys follow the octave")))),
        Family(tr("Effets et motions", "Effects and motions"), tr("Le pad, ses motifs", "The pad, its patterns"), listOf(
            Tip(G.TWO, Z.BOTTOM, tr("Le pad d'effets, un deuxième doigt", "The effects' pad, a second finger"), tr("Bascule HOLD : l'effet reste quand tu lèves les doigts", "Toggles HOLD: the effect stays when you lift your fingers")),
            Tip(G.HOLD, Z.BOTTOM, tr("Pitch, doigt en bas du pad", "Pitch, finger low on the pad"), tr("Ta note et la note décalée sonnent ensemble : une deuxième voix. En haut, la note décalée seule", "Your note and the shifted one sound together: a second voice. At the top, the shifted one alone")),
            Tip(G.HOLD, Z.BOTTOM, tr("Stutter ou Beat repeat, doigt tenu", "Stutter or Beat repeat, finger held"), tr("Le même morceau de son se répète tant que tu tiens ; lâche pour revenir au direct", "The same slice of sound repeats as long as you hold; let go to come back live")),
            Tip(G.SWIPE, Z.BOTTOM, tr("Les bords extrêmes du pad", "The pad's very edges"), tr("Change de panneau (le reste du pad joue l'effet)", "Changes panel (the rest of the pad plays the effect)")),
            Tip(G.TAP, Z.BOTTOM, tr("Un motif vide (A B C D), REC armé", "An empty pattern (A B C D), REC armed"), tr("Le prochain geste s'enregistre dans ce motif", "The next gesture is recorded in that pattern")),
            Tip(G.TAP, Z.BOTTOM, tr("Un motif plein", "A full pattern"), tr("Il se rejoue à partir de la mesure suivante", "It plays again from the next bar")),
            Tip(G.HOLD, Z.BOTTOM, tr("Un motif", "A pattern"), tr("Son menu : rejouer, écrire par-dessus, ajouter, longueur, copier, effacer", "Its menu: play, write over, add over, length, copy, erase")),
            Tip(G.TAP, Z.BOTTOM, tr("CHAÎNE", "CHAIN"), tr("Les motifs s'enchaînent A → B → C → D", "The patterns chain A → B → C → D")),
            Tip(G.SET, Z.SHEET, tr("Écran de jeu › Retour à l'origine des effets", "Playing screen › Effects' return to rest"), tr("Doigt levé : l'effet glisse ou revient tout de suite au repos", "Finger lifted: the effect glides or jumps back to rest")))),
        Family(tr("Séquenceur", "Sequencer"), tr("16 pads de la banque et leur motif", "16 bank pads and their pattern"), listOf(
            Tip(G.TAP, Z.MID, tr("⏻ du séquenceur", "The sequencer's ⏻"), tr("Éteint, il ne charge ni ne calcule rien (moins de charge pour l'émulé) ; ses pads et son motif sont gardés", "Off, it loads and computes nothing (less load for the emulated one); its pads and pattern are kept")),
            Tip(G.TAP, Z.MID, tr("••• d'un pad", "A pad's •••"), tr("Son bandeau : sens → ← ↔, ↻ en boucle, gate, ♯, volume, pan, ADSR ; les pads restent jouables", "Its band: direction → ← ↔, ↻ looped, gate, ♯, volume, pan, ADSR; the pads stay playable")),
            Tip(G.TAP, Z.MID, tr("FX dans le bandeau d'un pad", "FX in a pad's band"), tr("Son propre effet : choisis-le, joue-le au pad, enregistre un geste qui rejoue à chaque tour du motif", "Its own effect: choose it, play it on the pad, record a gesture that plays again at each lap of the pattern")),
            Tip(G.TAP, Z.MID, tr("Une pastille de la colonne des effets", "A pastille of the effects' column"), tr("Verte : l'effet joue ; rouge : le pad passe sec. Un toucher bascule", "Green: the effect plays; red: the pad goes dry. A touch switches")),
            Tip(G.TAP, Z.MID, tr("Un effet sur chaque pad", "An effect on every pad"), tr("Tu peux les laisser tous en place : un effet sans son s'endort et ne coûte presque plus rien au processeur", "You can leave them all in place: an effect with no sound falls asleep and costs the processor next to nothing")),
            Tip(G.HOLD, Z.MID, tr("Une pastille de la colonne des effets", "A pastille of the effects' column"), tr("Commutateur : glisse sur Marche, Arrêt ou Supprimer, relâche", "Switch: slide onto On, Off or Delete, let go"), "0,7 s"),
            Tip(G.TAP, Z.MID, tr("DÉB et FIN dans le bandeau d'un pad", "START and FIN in a pad's band"), tr("La partie du son jouée : appuie-tourne ; le reste de la forme d'onde s'assombrit", "The part of the sound played: press and turn; the rest of the waveform dims")),
            Tip(G.TAP, Z.MID, tr("✂ dans le bandeau d'un pad", "✂ in a pad's band"), tr("Son son dans le slicer : découpe-le, puis « une découpe entière sur les pads »", "Its sound in the slicer: slice it, then \"a whole slicing over the pads\"")),
            Tip(G.TAP, Z.MID, tr("Le haut-parleur barré du séquenceur", "The sequencer's crossed-out speaker"), tr("Mode muet : chaque pad touché se coupe ou revient (haut-parleur rouge), même en pleine lecture. Retouche le bouton pour sortir : les pads coupés le restent", "Mute mode: each pad touched goes silent or comes back (red speaker), even while it plays. Touch the button again to leave: muted pads stay muted")),
            Tip(G.TAP, Z.MID, tr("La poubelle du bandeau d'un pad", "The bin in a pad's band"), tr("Vide le pad (son, réglages, effet, pas), après confirmation ; le fichier reste dans la banque", "Empties the pad (sound, settings, effect, steps), once confirmed; the file stays in the bank")),
            Tip(G.TAP, Z.MID, tr("La forme d'onde d'un pad", "A pad's waveform"), tr("Ce qui a joué prend sa couleur, un trait blanc montre où il en est", "What has played takes its colour, a white line shows where it is")),
            Tip(G.TAP, Z.MID, tr("Un pad vide", "An empty pad"), tr("Choisir son son : la banque, un morceau de découpe, ou toute une découpe sur les pads suivants", "Choose its sound: the bank, a slice piece, or a whole slicing over the next pads")),
            Tip(G.TAP, Z.MID, tr("Ce qu'un pad peut jouer", "What a pad can play"), tr("Tout WAV de Musique/FM1 Mix : tes prises par famille, tes découpes, un export ; ou un autre WAV du téléphone. 30 s au plus", "Any WAV in Music/FM1 Mix: your takes by family, your slices, an export; or another WAV on the phone. 30 s at most")),
            Tip(G.TAP, Z.MID, tr("« Une découpe entière sur les pads »", "\"A whole slicing over the pads\""), tr("Les morceaux d'une découpe du slicer se rangent sur ce pad et les suivants, dans l'ordre", "A slicer slicing's pieces go on this pad and the next ones, in order")),
            Tip(G.TAP, Z.MID, tr("Un pad, ses réglages : groupe de coupure", "A pad, its settings: choke group"), tr("Deux pads du même groupe se coupent : charleston ouvert et fermé", "Two pads of the same group cut each other: open and closed hi-hat")),
            Tip(G.TAP, Z.MID, tr("Un pad, ses réglages : gate", "A pad, its settings: gate"), tr("Le son s'arrête quand le doigt se lève : une note tenue, une voix", "The sound stops when the finger lifts: a held note, a voice")),
            Tip(G.TAP, Z.MID, tr("Un pad, ses réglages : hauteur", "A pad, its settings: pitch"), tr("Plus aigu = plus court, comme un sampler : une basse, un kick accordé", "Higher = shorter, as on a sampler: a bass, a tuned kick")),
            Tip(G.TAP, Z.MID, tr("Projets", "Projects"), tr("Les pads, leurs sons et le motif sont gardés dans le projet", "The pads, their sounds and the pattern are kept in the project")),
            Tip(G.HOLD, Z.MID, tr("Un pad", "A pad"), tr("Ses réglages : volume, pan, hauteur, à l'envers, gate, groupe de coupure, ses pas", "Its settings: volume, pan, pitch, reversed, gate, choke group, its steps"), "0,7 s"),
            Tip(G.TAP, Z.MID, tr("▶ puis ● REC", "▶ then ● REC"), tr("Joue les pads : chaque frappe s'écrit au pas le plus proche", "Play the pads: each hit is written at the nearest step")),
            Tip(G.TAP, Z.MID, tr("PAS", "STEPS"), tr("Les 16 cases deviennent les pas du pad choisi (◂ ▸) ; maintenir un pas : un accent", "The 16 squares become the chosen pad's steps (◂ ▸); hold a step: an accent")),
            Tip(G.TAP, Z.MID, tr("⋮ du séquenceur", "The sequencer's ⋮"), tr("Exporter le motif en WAV (1 à 8 fois), recopier la mesure 1, effacer", "Export the pattern as WAV (1 to 8 times), copy bar 1, clear")),
            Tip(G.TAP, Z.MID, tr("16 / 32 / 64 et SW", "16 / 32 / 64 and SW"), tr("La longueur du motif (1, 2 ou 4 mesures) et le swing", "The pattern's length (1, 2 or 4 bars) and the swing")))),
        Family(tr("Boucles, enregistrement, slicer, banque", "Loops, recording, slicer, bank"), tr("Le panneau des 4 boucles et tes prises", "The 4 loops' panel and your takes"), listOf(
            Tip(G.TAP, Z.MID, tr("▾ au bout d'une boucle", "▾ at the end of a loop"), tr("Son tiroir : JEU, SON, TEMPS, DÉPART ; tous ses réglages sous la main", "Its drawer: PLAY, SOUND, TIME, START; all its settings at hand")),
            Tip(G.HOLD, Z.MID, tr("Un potard du tiroir", "A drawer's knob"), tr("Appuie et monte ou descends le doigt ; double tap : sa valeur d'origine", "Press and move your finger up or down; double tap: its default")),
            Tip(G.TAP, Z.BOTTOM, tr("Le bouton d'une boucle vide", "An empty loop's button"), tr("Choisir un fichier", "Pick a file")),
            Tip(G.TAP, Z.BOTTOM, tr("Le bouton d'une boucle chargée", "A loaded loop's button"), tr("Joue, arme, désarme ou arrête ; vert joue, rouge armée", "Plays, arms, disarms or stops; green plays, red armed")),
            Tip(G.HOLD, Z.BOTTOM, tr("Le numéro d'une boucle", "A loop's number"), tr("Comment elle démarre : tout de suite, à la mesure, sur une note…", "How it starts: at once, on the bar, on a note…")),
            Tip(G.TAP, Z.BOTTOM, tr("Le nom ou la forme d'onde", "The name or the wave"), tr("Les réglages de la boucle", "The loop's settings")),
            Tip(G.TAP, Z.BOTTOM, tr("Le pas, le sens, la répétition", "The step, the direction, the repeat"), tr("Passe au choix suivant (temps, mesure… ; avant, arrière, hasard, glitch ; ↻ ou 1×)", "Goes to the next choice (beat, bar…; forward, backward, random, glitch; ↻ or 1×)")),
            Tip(G.TAP, Z.BOTTOM, tr("Le tempo des boucles", "The loops' tempo"), tr("TAP : tape le tempo", "TAP: tap the tempo")),
            Tip(G.TAP, Z.BOTTOM, tr("Le badge orange (CALER)", "The amber badge (FIT)"), tr("×2 ou ÷2 quand la boucle est trop étirée", "×2 or ÷2 when the loop is stretched too far")),
            Tip(G.TAP, Z.TOP, tr("Le bouton ● du bandeau", "The ● button in the bar"), tr("Enregistre ; à la fin, tu nommes la prise et choisis sa famille", "Records; at the end you name the take and pick its family")),
            Tip(G.DRAG, Z.SHEET, tr("La fenêtre « Tout le fichier » (slicer, passage)", "The \"whole file\" window (slicer, passage)"), tr("Déplace la partie zoomée", "Moves the zoomed part")),
            Tip(G.DOUBLE, Z.SHEET, tr("L'EQ du slicer ou du passage", "The slicer's or passage's EQ"), tr("Remet l'EQ à plat", "Puts the EQ back flat")),
            Tip(G.TAP, Z.SHEET, tr("Une famille, au choix d'un son (pad ou boucle)", "A family, when picking a sound (pad or loop)"), tr("La déroule ou la replie (▸ / ▾) ; l'app s'en souvient", "Opens or folds it (▸ / ▾); the app remembers")),
            Tip(G.SET, Z.SHEET, tr("Projets et sons › Banque de sons", "Projects and sounds › Sound bank"), tr("Tes prises par famille : chercher, renommer, reclasser", "Your takes by family: search, rename, refile")))),
        Family(tr("FM-1 branché, MIDI, firmwares", "Plugged FM-1, MIDI, firmwares"), tr("Le vrai FM-1 et le bandeau", "The real FM-1 and the bar"), listOf(
            Tip(G.TAP, Z.TOP, tr("Le bouton « Qui joue » du bandeau", "The \"Who plays\" button in the bar"), tr("Le téléphone ou le FM-1 branché joue l'émulé (PANEL MIDI)", "The phone or the plugged FM-1 plays the emulated one (PANEL MIDI)")),
            Tip(G.HOLD, Z.TOP, tr("Le voyant MIDI du bandeau", "The MIDI light in the bar"), tr("La même bascule PANEL MIDI, sans menu", "The same PANEL MIDI switch, no menu")),
            Tip(G.TAP, Z.TOP, tr("Le voyant MIDI du bandeau", "The MIDI light in the bar"), tr("La page MIDI, directement", "The MIDI page, at once")),
            Tip(G.FM1, Z.FM1, tr("GLO + FX sur le FM-1 (LOOM-8 ou Skiff Remote)", "GLO + FX on the FM-1 (LOOM-8 or Skiff Remote)"), tr("Active ou coupe le prêt du panneau, depuis le FM-1", "Turns the panel lending on or off, from the FM-1"), "1 s"),
            Tip(G.TAP, Z.TOP, tr("Le bouton Sortie du son", "The sound output button"), tr("Le son sort du téléphone ou du FM-1", "The sound comes out of the phone or the FM-1")),
            Tip(G.TAP, Z.TOP, tr("Le bouton fourche du bandeau", "The fork button in the bar"), tr("Le catalogue : firmwares du Hub, mises à jour, firmwares Remote", "The catalogue: the Hub's firmwares, updates, Remote firmwares")),
            Tip(G.HOLD, Z.PANELS, tr("La pastille MODE du panneau d'accords", "The chords panel's MODE pill"), tr("Plein, strum ↓, strum ↑ ou fluide (l'accord glisse note par note vers le suivant) ; maintenue : la vitesse", "Full, strum ↓, strum ↑ or flowing (the chord melts note by note into the next); held: the speed"), "0,7 s"),
            Tip(G.TAP, Z.SHEET, tr("Réglages › À propos › Mises à jour", "Settings › About › Updates"), tr("Une fenêtre et une notification te préviennent d'une nouvelle version ; « Vérifier maintenant » à la demande", "A window and a notification tell you about a new version; \"Check now\" on demand")),
            Tip(G.TAP, Z.PANELS, tr("L'octave du panneau d'accords", "The chords panel's octave"), tr("Elle est liée à OCT- / OCT+ de l'émulé, dans les deux sens (réglable dans Accords)", "It is linked to the emulated OCT- / OCT+, both ways (adjustable in Chords)")),
            Tip(G.TAP, Z.TOP, tr("La pastille % CPU du bandeau", "The CPU % pill in the bar"), tr("Atelier : vitesse de l'émulateur, mesures, diagnostic", "Workshop: emulator speed, measures, diagnostics")),
            Tip(G.HOLD, Z.PANELS, tr("La pastille BPM (effets ou boucles)", "The BPM pill (effects or loops)"), tr("Un potard : monte ou descends le doigt, relâche pour garder ; relâcher sans tourner : le BPM de départ", "A knob: move your finger up or down, release to keep; release without turning: the starting BPM"), "0,7 s"),
            Tip(G.TAP, Z.TOP, tr("Le métronome du bandeau", "The bar's metronome"), tr("Le tempo : − / + et un curseur, qui mène, qui suit", "The tempo: − / + and a slider, who leads, who follows")),
            Tip(G.TAP, Z.SHEET, tr("Exporter un son fini", "Export a finished sound"), tr("Banque de sons › un son › Exporter une copie : FLAC, AAC ou Opus, à côté de l'original", "Sound bank › a sound › Export a copy: FLAC, AAC or Opus, beside the original")),
            Tip(G.TAP, Z.SHEET, tr("Le ⋮ d'un firmware du catalogue", "A catalogue firmware's ⋮"), tr("Lancer, flasher, effacer sa mémoire ou le supprimer du téléphone", "Start, flash, erase its memory or remove it from the phone")),
            Tip(G.TAP, Z.SHEET, tr("⇅ et Auteur ▾ dans le catalogue", "⇅ and Author ▾ in the catalogue"), tr("Trier la liste, ou ne garder qu'un auteur (aussi depuis la fiche d'un firmware)", "Sort the list, or keep one author only (also from a firmware's page)")),
            Tip(G.FM1, Z.FM1, tr("PLAY tenu à l'allumage du FM-1 (m-bootloader)", "PLAY held as the FM-1 powers on (m-bootloader)"), tr("Menu de secours s'il ne démarre plus ; REC : mode mise à jour", "Rescue menu if it no longer starts; REC: update mode")),
            Tip(G.TAP, Z.TOP, tr("Le bouton marche du bandeau", "The power button in the bar"), tr("Allume ou éteint le FM-1 émulé", "Powers the emulated FM-1 on or off")))),
        if (!Edition.SCENES) null else Family(tr("Scènes", "Scenes"), tr("Édition Scènes", "Scenes edition"), listOf(
            Tip(G.TAP, Z.MID, tr("Une cellule vide du planning", "An empty cell of the planning"), tr("Pose un son de la banque", "Puts a sound of the bank")),
            Tip(G.DRAG, Z.MID, tr("Un bloc", "A block"), tr("Le déplace ; ce qui lui est lié suit", "Moves it; what is linked to it follows")),
            Tip(G.DRAG, Z.MID, tr("Le bord droit d'un bloc", "A block's right edge"), tr("Change sa durée", "Changes its length")),
            Tip(G.TAP, Z.BOTTOM, tr("Le casque de la carte du bloc", "The headphones on the block's card"), tr("Isole le clip (plusieurs possibles) ; « Tout » remet tout", "Isolates the clip (several possible); \"All\" brings everything back")),
            Tip(G.TAP, Z.SHEET, tr("« ▶ Écouter le morceau » (volets Son, Durée, Effet)", "\"▶ Hear the part\" (Sound, Length, Effect panels)"), tr("Le morceau seul, en boucle ; chaque changement s'entend 0,3 s après", "The part alone, looping; each change is heard 0.3 s later")),
            Tip(G.DRAG, Z.SHEET, tr("Les points des courbes (enveloppe, égaliseur)", "The curves' points (envelope, equaliser)"), tr("Règle au doigt ; les curseurs suivent", "Sets it by finger; the sliders follow")),
            Tip(G.SET, Z.TOP, tr("Les 4 icônes sous le titre de la scène", "The 4 icons under the scene's title"), tr("Répétition, après la scène, passage, tempo", "Repeat, after the scene, passing on, tempo")))),
    )

    // ------------------------------------------------------------------ the drawing

    private const val AMBER = 0xFFF2A93B.toInt()
    private const val INK = 0xFFE9E6DF.toInt()
    private const val DIM = 0xFF9AA0AA.toInt()
    private const val LINE = 0xFF4A4F58.toInt()

    /** the gesture, drawn (44 dp square) */
    class GestureView(ctx: Context, private val g: G, private val hold: String?) : View(ctx) {
        private val d = resources.displayMetrics.density
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((44 * d).toInt(), (44 * d).toInt())
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f
            fun ring(x: Float, y: Float, r: Float, a: Int = 255) { p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = (AMBER and 0x00FFFFFF) or (a shl 24); c.drawCircle(x, y, r * d, p) }
            fun dot(x: Float, y: Float) { p.style = Paint.Style.FILL; p.color = INK; c.drawCircle(x, y, 5f * d, p) }
            fun arrow(x0: Float, y0: Float, x1: Float) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 2f * d; p.color = AMBER; p.strokeCap = Paint.Cap.ROUND
                c.drawLine(x0, y0, x1, y0, p); val s = if (x1 > x0) -1 else 1
                c.drawLine(x1, y0, x1 + s * 5f * d, y0 - 5f * d, p); c.drawLine(x1, y0, x1 + s * 5f * d, y0 + 5f * d, p)
            }
            when (g) {
                G.TAP -> { ring(cx, cy, 11f); dot(cx, cy) }
                G.DOUBLE -> { ring(cx, cy, 9f); ring(cx, cy, 15f, 140); dot(cx, cy) }
                G.HOLD -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = 2.4f * d; p.color = AMBER; p.strokeCap = Paint.Cap.ROUND
                    c.drawArc(RectF(cx - 13f * d, cy - 15f * d, cx + 13f * d, cy + 11f * d), -90f, 270f, false, p)
                    dot(cx, cy - 2f * d)
                    if (hold != null) { p.style = Paint.Style.FILL; p.color = DIM; p.textSize = 9f * d; p.textAlign = Paint.Align.CENTER; c.drawText(hold, cx, height - 2f * d, p); p.textAlign = Paint.Align.LEFT }
                }
                G.SWIPE -> { dot(cx - 9f * d, cy); arrow(cx - 2f * d, cy, cx + 15f * d) }
                G.DRAG -> { dot(cx - 9f * d, cy + 6f * d); arrow(cx - 4f * d, cy - 6f * d, cx + 14f * d); arrow(cx + 4f * d, cy - 6f * d, cx - 14f * d) }
                G.TWO -> { ring(cx - 7f * d, cy, 8f); ring(cx + 8f * d, cy - 4f * d, 8f); dot(cx - 7f * d, cy); dot(cx + 8f * d, cy - 4f * d) }
                G.FM1 -> {
                    p.style = Paint.Style.STROKE; p.strokeWidth = 1.6f * d; p.color = INK
                    c.drawRoundRect(RectF(cx - 17f * d, cy - 11f * d, cx + 17f * d, cy + 11f * d), 4f * d, 4f * d, p)
                    p.style = Paint.Style.FILL; p.color = AMBER
                    c.drawCircle(cx - 7f * d, cy + 4f * d, 3.5f * d, p); c.drawCircle(cx + 3f * d, cy + 4f * d, 3.5f * d, p)
                    p.color = DIM; c.drawRect(cx - 12f * d, cy - 7f * d, cx + 12f * d, cy - 3f * d, p)
                    if (hold != null) { p.color = DIM; p.textSize = 9f * d; p.textAlign = Paint.Align.CENTER; c.drawText(hold, cx, height - 1f * d, p); p.textAlign = Paint.Align.LEFT }
                }
                G.SET -> Icons.draw(c, p, "fx", cx, cy, 22f * d, AMBER)
            }
            p.strokeCap = Paint.Cap.BUTT
        }
    }

    /** the screen, small, its zone lit (or the FM-1) */
    class ZoneView(ctx: Context, private val z: Z) : View(ctx) {
        private val d = resources.displayMetrics.density
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((26 * d).toInt(), (44 * d).toInt())
        override fun onDraw(c: Canvas) {
            val l = 3f * d; val r = width - 3f * d; val t = 2f * d; val b = height - 2f * d
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.2f * d; p.color = LINE
            c.drawRoundRect(RectF(l, t, r, b), 4f * d, 4f * d, p)
            fun part(y0: Float, y1: Float, on: Boolean) {
                p.style = Paint.Style.FILL; p.color = if (on) AMBER else 0xFF2E3238.toInt()
                c.drawRoundRect(RectF(l + 2.5f * d, y0, r - 2.5f * d, y1), 2f * d, 2f * d, p)
            }
            val h = b - t
            if (z == Tips.Z.SHEET) {
                part(t + 3f * d, t + h * 0.12f, false); part(t + h * 0.15f, t + h * 0.5f, false)
                p.style = Paint.Style.FILL; p.color = AMBER; c.drawRoundRect(RectF(l + 1.5f * d, t + h * 0.45f, r - 1.5f * d, b - 1.5f * d), 3f * d, 3f * d, p)
                return
            }
            if (z == Tips.Z.FM1) {
                p.style = Paint.Style.FILL; p.color = AMBER; c.drawRoundRect(RectF(l + 2.5f * d, t + h * 0.35f, r - 2.5f * d, t + h * 0.65f), 2f * d, 2f * d, p)
                return
            }
            part(t + 3f * d, t + h * 0.12f, z == Tips.Z.TOP)
            part(t + h * 0.15f, t + h * 0.55f, z == Tips.Z.MID || z == Tips.Z.PANELS)
            part(t + h * 0.58f, b - 3f * d, z == Tips.Z.BOTTOM || z == Tips.Z.PANELS)
        }
    }

    /** one tip's row: the gesture, where and what, the map */
    fun row(ctx: Context, t: Tip): View {
        val d = ctx.resources.displayMetrics.density
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
            addView(GestureView(ctx, t.g, t.hold))
            addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; setPadding((12 * d).toInt(), 0, (10 * d).toInt(), 0)
                addView(TextView(ctx).apply { text = t.where; textSize = 13f; setTextColor(INK); typeface = android.graphics.Typeface.DEFAULT_BOLD })
                addView(TextView(ctx).apply { text = t.what; textSize = 13f; setTextColor(DIM) })
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(ZoneView(ctx, t.z))
        }
    }

    /** a guide's step: its number in amber, its words */
    fun step(ctx: Context, n: Int, words: String): View {
        val d = ctx.resources.displayMetrics.density
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
            addView(TextView(ctx).apply {
                text = "$n"; textSize = 13f; setTextColor(0xFF14161A.toInt()); gravity = Gravity.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD
                background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(AMBER) }
            }, LinearLayout.LayoutParams((24 * d).toInt(), (24 * d).toInt()))
            addView(TextView(ctx).apply { text = words; textSize = 14f; setTextColor(INK); setPadding((12 * d).toInt(), (2 * d).toInt(), 0, 0) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }
}
