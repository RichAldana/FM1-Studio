# Multi-sources (plusieurs FM-1) : le document central

Toutes les décisions sur le multi-sources vivent ici. `TODO.md` renvoie à ce document. Statut : **plan validé en
principe, pas de code avant le go de Richard pour l'étape 1.**

## 1. Décisions (Richard)
- Avec **un seul FM-1**, rien ne change, dans l'état atteint aujourd'hui (son, latence, jouabilité, menus, réglages). Condition du go.
- Tout ce qui touche à « plusieurs » porte une pastille **« bêta »** dans les menus.
- Un seul ajout visible quand c'est éteint : la ligne « Plusieurs FM-1 (bêta) » dans Réglages › Sources et set-up (éteinte par défaut).
- Les FM-1 se reconnaissent par leur **MIDI USB** (même identifiant USB 1209:0001, sans numéro de série probable). Le lien MIDI ↔ audio passe par `PROPERTY_USB_DEVICE`.
- Chaque FM-1 reçoit des **cibles** : sortie du son, PANEL MIDI, flashage du firmware, horloge.
- Raccourci : appui long de 1,5 s sur le bouton de sortie du bandeau → éventail des sources externes ; glisser-lâcher choisit la cible de sortie et l'active ; un toucher bascule ensuite téléphone ↔ cette source.
- Pas de changement de disposition des panneaux existants (ni chevauchement, ni taille).
- L'architecture de mise à jour dans l'app n'est pas liée : elle attend le passage debug → release.

## 2. Garde-fous (à lister, puis à revoir avant la release)
| # | Garde-fou | Où il vit | Coût / impact |
|---|-----------|-----------|---------------|
| G1 | Interrupteur « Plusieurs FM-1 », éteint par défaut ; éteint, aucun nouveau code ne tourne | pref + test au démarrage des lecteurs | un test de booléen |
| G2 | Le chemin actuel (`USB_IN`, `ext_reader`) n'est pas modifié ; les nouveaux lecteurs sont à part | `jni_api.rs`, `usbin.rs` | code en double à maintenir |
| G3 | Test de non-régression : sortie du moteur identique à l'échantillon près avec un flux FM-1 simulé, avant/après | `cargo test` | temps de test, fixture à garder |
| G4 | Pastille « bêta » sur chaque entrée de menu nouvelle | Kotlin | à retirer à la sortie de bêta |
| G5 | Un lecteur ne démarre que pour une source active | Sources/AudioIo | |
| G6 | Marge de tête automatique selon le nombre de sources actives, réglable | `DriftReader` | latence en plus avec ≥ 2 |
| G7 | Compteur de coupures par source dans Mesurer | MainActivity | |
| G8 | Aucun nom de module / « Mutable Instruments » dans l'interface | tout | |

**À faire avant la release :** vérifier la viabilité de chaque garde-fou et décider lesquels on supprime (G1/G2 : garder ou fusionner dans le code principal ; G3 : à garder ; G4 : retirer si la bêta est finie).

## 3. Plan en étapes
Chaque étape est livrable seule, vérifiée par le test de non-régression, et s'arrête si un seul FM-1 change.

| Étape | Contenu | Visible quand éteint ? | Test matériel |
|-------|---------|------------------------|---------------|
| 0 | Modèle « sources » à une entrée, set-up gardé (**fait**, 0.37) | non | fait |
| 1a | **Fait (0.58.0)** : Drapeau « Plusieurs FM-1 (bêta) » + test de non-régression (G1, G3) | une ligne éteinte | non |
| 1b | **Fait (0.58.1, à tester avec 2 FM-1)** : Assistant de reconnaissance MIDI (« appuie sur une touche »), noms, liste « Mes FM-1 » | non | 1 FM-1 + simulation |
| 1c | **Fait (0.58.2, à mesurer avec 2 FM-1)** : Deuxième lecteur USB (audio), dérive par source, compteur de coupures | non | **hub + 2 FM-1** |
| 1d | **Fait (0.58.3, à vérifier à l'oreille)** : Cibles : sortie du son, PANEL MIDI | non | 2 FM-1 |
| 2 | **Fait (0.58.4, à tester)** : Horloge maître relayée en MIDI (Start/Stop) et rôles | non | 2 FM-1 |
| 2b | **Fait (0.58.5, à tester)** : Éventail du bandeau (appui long 1,5 s) | non (≥ 2 sources requises) | 2 FM-1 |
| 3 | Sortie vers un FM-1 choisi (le pilote ne sait que lire aujourd'hui) | non | 2 FM-1 |
| 4 | Jusqu'à 4 FM-1, pages du mixeur, alignement par source | non | hub + 4 FM-1 |
| 5 | Sources dans enregistreur, découpeur, effets, flashage (choix du FM-1 à flasher) | non | 2+ FM-1 |

Point d'arrêt entre chaque étape : tes tests sur le téléphone, puis ton go pour la suivante.

## 4. Modèle de données
- `Sources.Setup` : liste de `Source(id, kind, name, ident)` ; id `fm1-a`..`fm1-d`.
- Nouveauté : `Ident` gagne `midiPort` (le port MIDI associé, via `PROPERTY_USB_DEVICE`) et `hubPort` ; les cibles `out`, `panel`, `flash`, `clock` pointent chacune une id de source.
- Prefs : `multiFm1` (booléen, faux par défaut). Le set-up reste sauvegardé dans l'app, les projets et les `.fm1setup`.
- Moteur : un `Reader` par source active (aujourd'hui un seul : `USB_IN: Mutex<Option<usbin::Reader>>`), chacun avec son `DriftReader`.

## 5. Maquettes
`docs/multi-sources.png` : ① la ligne dans Réglages ; ② l'assistant de reconnaissance ; ③ l'éventail du bandeau.

## 6. Ce qu'on ne sait pas encore
- Si deux FM-1 identiques se distinguent bien par le MIDI (à vérifier avec le matériel).
- Le courant d'un hub pour 4 FM-1 ; un hub « multi-TT » est préférable.
- Le comportement du firmware avec deux entrées audio USB en parallèle (firmware fm1-base inaccessible).

## 7. Journal
- 0.58.0 (1a) : interrupteur `multiFm1`, test `single_fm1_stream_is_bit_identical`.
- 0.58.1 (1b) : `FmFinder.kt`, « Mes FM-1 », reconnaissance par une touche ; identité = numéro de série, sinon prise USB.
- 0.58.2 (1c) : deuxième lecteur `USB_IN2` / `usbStart2` (jni_api.rs), file `ext2` + `ext2_reader` (engine.rs), ajouté à la tranche FM-1 avec son niveau (pref `ext2Gain`), compteur de coupures (Mesurer, page du FM-1 B). Éteint ou sans FM-1 B branché : `ext2_on` faux, la branche n'est pas prise ; le chemin du premier FM-1 est inchangé (seule retouche : la valeur de `ext_relearn` gardée dans une variable, même effet). `UsbAudioIn` prend `pick` (null par défaut = comme avant). Seul le FM-1 B est lu ; C et D à l'étape 4. G6 (marge selon le nombre de sources) pas encore : le FM-1 B prend les réglages du premier ; à décider après mesures.
- Risques à mesurer : Android peut lire lui-même l'un des FM-1 comme entrée (s'il choisit le B, le premier lecteur lirait le B) ; le firmware avec deux flux en parallèle ; la charge du hub.
- 0.58.3 (1d) : Réglages › Sources et set-up › « Cibles » (bêta, visible avec ≥ 2 FM-1 connus) : quel FM-1 reçoit le son quand la sortie est sur « FM-1 » (pref `outFm1`), lequel prête son PANEL MIDI (pref `panelFm1`) ; gardés dans le set-up (`out`, `panel`). `AudioIo.outPick` et `PanelRemote.pick` (null par défaut = comme avant). Le PANEL MIDI se relie au FM-1 par `PROPERTY_USB_DEVICE` (sûr). La sortie : Android ne dit pas quel appareil USB est une sortie ; l'app apparie les cartes son (`card=N`) et les appareils USB dans l'ordre de branchement (à vérifier à l'oreille). Si Android n'offre qu'une sortie FM-1, le son va dessus quel que soit le choix : la vraie solution est l'étape 3 (sortie par le pilote de l'app).
- Son quand la sortie est sur le FM-1 B : chaque FM-1 joue lui-même son propre son sur sa prise ; le B reçoit le mix du téléphone (émulé, boucles…), pas le son du A.
- 0.58.4 (2) : une seule horloge. Cibles › « Horloge » (pref `clockFm1`, rôle `clock` du set-up = fm1-a..d). `MidiIn.clockFrom` : l'horloge, Start et Stop des FM-1 qui ne mènent pas sont retirés de leurs octets (sinon deux horloges se mélangent) ; `MidiIn.relay` → `ClockOut.relay` : quand un FM-1 mène, son horloge/Start/Stop sont renvoyés aux autres FM-1. Quand l'app mène et envoie son horloge, elle part vers tous les FM-1 (`ClockOut.targets`, ports ouverts par FM-1 ; celui qui prête son panneau passe par `PanelRemote`). Éteint : `clockFrom`, `relay`, `targets` restent null → chemin d'avant. Changer de meneur reconnecte le MIDI (une coupure de quelques ms).
- 0.58.5 (2b) : éventail du bandeau. `ModeSwitch.holdMs` (0 par défaut = interrupteur d'avant) passe à 1,5 s quand au moins deux FM-1 connus sont branchés ; `FanView` dessine les FM-1 en arc sous le bouton avec la pastille bêta ; lâcher sur un FM-1 → il reçoit le son (pref `outFm1`) et la sortie passe sur « FM-1 » ; lâcher à côté → rien. Un toucher garde son effet : téléphone ↔ FM-1 choisi.
- Pas fait : alignement par source (étape 4), marge de tête selon le nombre de sources (G6).
