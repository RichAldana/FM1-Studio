# FM1 Mix (bêta, v0.76.0)

**Un FM-1 dans ta poche, et tout ce qu'il faut autour pour en faire un vrai instrument de scène et de studio.**

FM1 Mix fait tourner sur ton téléphone Android le firmware de ton choix (catalogue du Firmware Hub), le mélange avec un
vrai FM-1 branché en USB, enregistre le tout, le passe dans un looper, le retraite, le réenregistre, et se pilote avec
ton FM-1, un clavier, un contrôleur à faders en USB ou en Bluetooth. Chaque fonction se garde ou se retire selon ce que
tu veux faire et ce que ton téléphone peut porter : tout est personnalisable.

> Bêta : une partie des fonctions est marquée **bêta** dans les menus (pastille). Elles marchent à l'essai, mais n'ont
> pas toutes été éprouvées sur beaucoup de téléphones. Dis-moi ce que tu observes.

---

## 1. Workflow : de l'idée au morceau fini

### Générer du son
- **Émulateur** : choisis un firmware dans le catalogue (celui du **Firmware Hub** et la liste de fm1-emu, avec leurs
  licences et leurs mises à jour). **Un émulateur à la fois** ; plusieurs émulateurs en même temps : prévu, bêta à venir.
- **FM-1 branché** : branche un vrai FM-1 en USB : son audio USB, horloge MIDI, panneau. **Un à la fois d'office** ;
  **plusieurs FM-1 se testent dès maintenant** (réglage « Plusieurs FM-1 », bêta, par un hub USB).
- **Radio web** : une radio du monde comme source (les plus écoutées de ton pays), qu'on entend et qu'on enregistre.
- **Micro** : celui du téléphone, ou un micro branché (casque, USB, Bluetooth).

### Enregistrer
- **Choisis tes sources** (Réglages › Enregistreur › Contenu), une ou toutes en même temps :

  | Source | Ce qu'elle enregistre | Fichier |
  |---|---|---|
  | **Le mix** | Ce que tu entends : curseurs, effets, égaliseur et limiteur compris | « nom » |
  | **L'émulé** | Le FM-1 émulé seul, avant les curseurs | « nom - émulé » |
  | **Le FM-1 branché** | Le vrai FM-1 seul, tel qu'il arrive en USB | « nom - FM-1 » |
  | **Les boucles** | La tranche des boucles telle qu'elle joue (effets, EQ, volume) | « nom - boucles » |
  | **La radio web** | La radio seule | « nom - radio » |
  | **Le micro** | Le micro seul, jamais dans le mix (donc jamais de larsen) | « nom - micro » |

  Un fichier par source cochée, **tous alignés au même instant** : tu les retrouves calés dans ton logiciel de montage.
- **Ma voix dans le mix** (nouveau) : en option, ta voix et les sons autour se mêlent au fichier « mix » seulement
  (jamais dans le casque : pas de larsen), avec un niveau normal ou fort et le limiteur contre la saturation.
- **Format** : 16 bits, 24 bits ou 32 bits flottant (sans aucune saturation, pour retravailler), 44,1 ou 48 kHz,
  stéréo. **Départ armé** : l'enregistrement attend que le son (ou le micro) se déclenche.
- **Dépôt** : les pistes vont dans **Musique/FM1 Mix** du téléphone ; **Mes fichiers** les liste, les supprime
  et reprend ceux d'une installation précédente.

### Looper : quatre boucles
- **Affecter** : un appui sur une case charge un fichier de ton téléphone, ou un morceau (« **passage** ») d'un fichier.
  Les pistes que tu viens d'enregistrer y sont tout de suite disponibles.
- **Nommer** chaque boucle ; **vider** une case ; un écran de **passage** avec son égaliseur pour choisir la partie à jouer.
- **Slicer** (découpeur) : coupe un enregistrement en tranches, sur la grille de temps, et envoie les tranches aux
  pads ou aux boucles. Code de SLOOP (GPL-3.0).
- **Modes de lecture** : en avant, à l'envers, aller-retour, au hasard, glitch ; une fois ou en boucle.
- **Départ** de la boucle : sur le temps, la mesure, 2, 4 ou N mesures ; au toucher ; sur une **note MIDI** (n'importe
  laquelle, une choisie ou apprise) ; au Start du FM-1 ; après une autre boucle ; ou quand le son dépasse un niveau.
  **Arrêt** : tout de suite, à la mesure ou à la fin du passage.

### Traiter le son
- **Égaliseur à trois bandes par tranche** (émulé, FM-1, boucles, master) et un **volume** par tranche, avec vumètres.
- **Effets** (pad XY) : on peut les appliquer à tout, à l'émulé, au FM-1 ou à chaque boucle. **HOLD**, stutter,
  **retour à l'origine** réglable, **chaîne de patterns** A B C D, oscilloscope et **courbe dessinée au doigt**.
  Depuis la 0.68.6 : choisir un effet ferme la fenêtre ; avec HOLD, l'effet s'applique instantanément là où était le
  pad, et s'arrête en revenant doucement à l'origine.
- **Transposition avec traitement de la longueur** : chaque boucle monte ou descend de −12 à +12 demi-tons et ±50
  centièmes, en gardant sa durée.
- **Calage de mesure** (CALER) : la boucle s'étire ou se raccourcit pour tomber pile sur le tempo du master, avec un
  traitement de longueur et de son. Un badge ambre avertit d'un étirement trop fort : un toucher le corrige (×2 / ÷2).

### Réenregistrer
Le circuit est bouclé : enregistre la source **Boucles** ou le **Mix** (avec les effets, l'égaliseur, la transposition
et le calage), recharge le résultat dans une case, retravaille-le, réenregistre. Tu superposes ainsi des couches,
sans jamais sortir de l'app.

---

## 2. Jeu et interface

### Le FM-1 comme contrôleur de l'émulateur (PANEL MIDI)
Ton vrai FM-1 prête son panneau (touches, encodeurs, MASTER) à l'émulé : l'émulé s'y joue, ses voyants s'y allument.
Cela demande **un firmware forké** : seules les versions **LOOM-8 et Skiff « PANEL MIDI »** le font. Elles s'installent
avec l'**outil firmware de l'app**, ou par leurs pages d'installation : [LOOM-8](https://richaldana.github.io/LOOM8-REMOTE/install/) et [Skiff](https://richaldana.github.io/SKIFF-REMOTE/webapp/installer/). Protocole ouvert : `docs/PANEL-MIDI.md`.

### Métronome et horloge
Une pastille dans le bandeau dit **qui mène** (Auto, FM-1, émulé ou l'App), qui suit, et lance Départ/Tout.
**Choisis l'horloge maître** ; les boucles peuvent **suivre Start/Stop** (option) ou une autre horloge chacune.
Si celui qui mène se tait, l'App garde le dernier tempo ou reprend son TAP.

### Panneau de faders
- **Huit faders** (et une page de plus), un CC, un canal, une valeur d'origine par fader ; maintiens 1,5 s pour régler ;
  double tap pour revenir à l'origine ; noms sur les faders.
- **Presets par firmware connu** (conseillés pour chaque firmware, chargés tout seuls à l'ouverture), **personnalisables,
  enregistrables** dans le projet. Profils fournis : nanoKONTROL2, Launch Control XL, X-Touch Compact, BCF2000, APC mini,
  SMC-PAD, nanoPAD2, MiniLab 3, Shrub, Clipper…
- **Pilotables par un contrôleur matériel**, en USB (hub compris) ou **en Bluetooth (bêta à tester)**.

### MIDI de l'émulé vers le FM-1 (bêta)
Les notes et contrôleurs que le firmware émulé envoie par son câble USB émulé vont aussi au FM-1 branché : l'émulé
joue ton vrai FM-1.

### Contrôleurs MIDI
Profils fournis (**incomplets** : des modèles s'ajoutent à chaque version), **reconnaissance automatique** par le nom
du clavier, et **apprentissage** pour tout clavier inconnu : choisis une fonction, touche le contrôle. Bandeau du bas
Piano, Pads ou les deux.

### Plusieurs FM-1 par un hub USB (bêta à tester)
L'app reconnaît chaque FM-1 par son MIDI USB : **l'attribution est manuelle**, un assistant te dit « appuie sur une
touche du FM-1 » pour reconnaître lequel est lequel. Tu les nommes, puis tu donnes à chacun ses **cibles** : sortie
du son, PANEL MIDI, flashage, horloge. Un appui long 1,5 s sur le bouton de sortie ouvre l'éventail des sources.

---

## 3. Paramétrage de l'interface

### Mon profil selon mes besoins
Trois profils prêts, et tu peux créer les tiens (jusqu'à trois) :
- **Jeu en direct · latence minimale** : délai le plus court, émulateur en horloge automatique, enregistre le mix seul.
- **Équilibré** : latence normale, vérification de faisabilité à chaque firmware, enregistre le mix.
- **Studio · toutes les fonctions** : horloge 240 MHz, toutes les sources enregistrables.
Dans **Mon interface**, tu **gardes les fonctions qui servent** : Effets du pad, Boucles, Motion, Enregistreur, Radio
web, Limiteur. Chacune montre ce qu'elle pèse sur le processeur ; **ce qui est retiré n'est plus calculé du tout**.

### Les panneaux
- **Pages du milieu** : FM-1 (l'émulateur), Effets, Motion, Boucles, Enregistreur.
- **Bandeau du bas** : Clavier, Pads, Mixeur et EQ, Faders.
- **Ordre des panneaux** : un carrousel de petites captures ; glisse, ou « plus tôt / plus tard », ou maintiens et porte
  une carte pour la déplacer.
- **Raccourcis de réglages** (0.68.6) : l'icône en haut à droite ouvre d'abord toutes les catégories ; « Tout ouvrir » en bas.

---

## 4. Paramétrage avancé

- **Mesures de sécurité activables** : vérification de faisabilité avant de charger un firmware lourd ; **horloge
  adaptative** (Auto adaptatif) : si le son craque ou si le processeur reste saturé (> 98 % pendant 3 s, ou 3 coupures en
  10 s), l'app **demande** ou **décide seule** : couper des effets, alléger l'interface, ou **baisser l'horloge par pas de
  20 MHz** (jamais sous le minimum mesuré du firmware) ; **aide du processeur (ADPF)** : l'app demande au téléphone son gros cœur pour l'émulateur. Baisser l'horloge est aussi la
  stratégie qui ménage le plus le processeur et la batterie.
- **Mesures de contrôle** : **Mesurer 10 s** (le temps de chaque étape du son), banc d'essai des effets, diagnostic,
  verdict de session toutes les 5 s, et **journal de test** à copier pour un rapport.
- **Options bêta pour mieux traiter l'émulation sur deux cœurs ou plus** (page « Options bêta », classées par gain) :
  les firmwares lourds comme **Shrub** font tourner deux cœurs de calcul et des filtres en 64 bits, et saturaient le
  téléphone. Quatre options : filtres 64 bits compilés ; calcul 64 bits accéléré ; cœur 1 accéléré (ces trois ne
  changent pas le son et se cumulent) ; cœur 1 sur son propre fil (à part, à essayer seule). Chacune a sa pastille « ? ».
  D'après les premiers essais sur Pixel 8a à 120 MHz, Shrub ne coupe plus et la charge plafonne vers 70 %.

---

## 5. Gestionnaire global

- **Projets** : un projet garde le firmware, les boucles, les faders, le profil de contrôleur et les réglages ;
  enregistrer, ouvrir, exporter, envoyer (Documents/FM1 Mix/Projets).
- **Dépôts de musique** : les pistes (Musique/FM1 Mix), et **Mes fichiers** pour les reprendre après une réinstallation.
- **Banque de firmwares** (Documents/FM1 Mix/Firmwares) : les paquets tels que le Hub les publie, ceux que tu importes,
  et les **sauvegardes** de ton FM-1.
- **Firmware Hub** : le catalogue en ligne, avec les mises à jour disponibles et la vérification des paquets.
- **Outil de flashage embarqué** : flashe ton FM-1 depuis le téléphone (USB seulement), sauvegarde avant d'écrire,
  installation rapide (seuls les secteurs qui changent), **remise à l'identique**, secours.

---

## Aussi
Français et anglais · limiteur · tempo TAP · notes de test intégrées (`TESTS-A-FAIRE.md`) · crédits : fm1-emu (Joakim
Eriksson, MIT), le Firmware Hub (zvenson), SLOOP, QLC+, Arturia.


## Télécharger et construire

Licence : GPL-3.0-only pour l'ensemble (voir `NOTICE.md` : le découpeur reprend le code de SLOOP).

**Télécharger la dernière version** (Android, arm64), lien pour tout le monde :
[fm1mix.apk](https://github.com/RichAldana/FM1-Studio/releases/latest/download/fm1mix.apk) ·
[toutes les versions](https://github.com/RichAldana/FM1-Studio/releases) (ou, si `PUBLIC_REPO` est réglé, le dépôt public des seules versions publiées,
avec le code source de chacune ; ce dépôt-ci peut rester privé).
Ce lien ne change qu'à la publication d'une version (Actions > « Publish the app » > Run workflow, qui prend
`versionName` de `app/build.gradle.kts`), jamais à un simple push. Chaque version s'installe par-dessus la précédente.
Réglage : `.github/workflows/release-apk.yml` (variable `PUBLIC_REPO`, secret `PUBLIC_REPO_TOKEN`).

Un FM-1 émulé sur Android (cœur : [fm1-emu](https://github.com/joakimeriksson/fm1-emu), MIT) qui
mélange sa sortie avec l'audio USB d'un vrai FM-1, et qui reçoit l'horloge MIDI de ce FM-1.

    FM-1 réel (LOOM-8) --USB-C--> téléphone
        |-- audio USB ---> AudioRecord ---+
        |-- MIDI (horloge) -> MidiManager -> MIDI IN émulé (Chordism)
                                           +-> AudioTrack <- mixage <- sortie de l'émulateur

## Journal des versions

## 0.76.0
- **Scènes : jouer un effet au pad et l'enregistrer** (fiche d'un morceau › « Jouer l'effet au pad et l'enregistrer »). Un pad s'ouvre par-dessus la scène, avec les deux axes de l'effet :
  - « Enregistrer » : la scène part du début (le morceau rejoue sans son ancien geste) ; le pad s'entend tout de suite ; pendant le morceau (barre rouge), le geste est gardé, en temps de la mesure ; à la fin du morceau, la scène s'arrête.
  - « Garder » : le geste remplace l'effet au repos ; il est rejoué à chaque passage du morceau, à chaque lecture de la scène (moteur : `scene.rs`, la position du pad suit le geste bloc par bloc). « Recommencer » pour un nouvel essai ; « Effacer le geste » revient à l'effet au repos.
  - Le geste est gardé dans le morceau (et le projet) ; il se dessine en trace sur le pad.
- Limites : la scène repart toujours du début pour enregistrer ; un geste ne se copie pas encore d'un morceau à l'autre (la bibliothèque de gestes viendra si tu en as besoin).

## 0.75.0
- **Scènes : le logigramme** (onglet Logigramme de l'écran Scènes). Le même modèle que le planning, dessiné autrement : ce qui change d'un côté est déjà changé de l'autre.
  - « Début » en haut, puis une rangée par niveau de lien ; chaque clip est une carte (son nom, sa mesure de départ, sa durée, ses effets, sa suite de morceaux en petites barres de couleur).
  - Les flèches portent leur lien en mots (« au début », « avec Batterie », « 2 mes. après le début de Batterie », « à la fin de Pad ») ; « à la fin de » en trait plein, « avec » en pointillé.
  - Toucher une carte : la choisir (fiche rapide en bas : Lier…, Fiche, Retirer) ; la toucher encore : sa fiche.
  - Tirer une carte sur une autre : la lier (« avec » ou « à la fin de », 0 à 8 mesures après) ; un lien qui ferait une boucle sans fin est refusé.
  - « + Boucle après » : une boucle de la banque qui démarre à la fin de la carte choisie (sans carte choisie : au début).
  - Pendant la lecture, les cartes qui jouent sont entourées ; glisser le fond fait défiler.

## 0.74.0
- **Le lecteur de scène** (moteur : `native/src/scene.rs`, app : `ScenePlayer.kt`). Le bouton lecture de l'écran Scènes joue la scène :
  - chaque morceau à sa mesure, ses passages, son volume ; les sons sont ajustés à la durée de leur passage au tempo de la scène (étirés entre la moitié et le double de leur longueur ; au-delà, joués tels quels, coupés ou suivis de silence) ; fondu de 2 ms à chaque bout ;
  - les effets par morceau : chaque ligne qui a des effets emprunte une piste d'effet des 4 boucles du jam (4 lignes à effets au plus ; les autres jouent sans effet, l'app le dit) ; l'effet change à chaque morceau, réglé au repos, sans doigt sur le pad ;
  - la répétition (une fois, N fois, en boucle), « Recommencer » (en boucle), « Passer à la scène suivante » (mise en file pour la fin du dernier passage) ;
  - toucher une autre scène pendant la lecture : elle prend la suite à la prochaine mesure, à la fin de la scène ou tout de suite, selon le réglage « Passage » de la scène qui joue ;
  - la barre de lecture suit dans le planning.
- **Le jam est bridé pendant une scène** : les 4 boucles s'arrêtent et prêtent leurs pistes d'effets ; à l'arrêt (ou en quittant l'écran Scènes), elles et leurs effets reviennent comme avant.
- Le son passe par la tranche Boucles du mixeur (son volume, son EQ ; les lignes à effets passent aussi par l'EQ de la boucle dont elles empruntent la piste).
- Limites : le tempo suit la scène (ou l'app), pas encore l'horloge MIDI ; une modification pendant la lecture compte au prochain lancement ; la scène s'arrête en quittant son écran.

## 0.73.1
- **Scènes : un clip est une suite de morceaux** joués l'un après l'autre sur sa ligne (batterie complète, break, reprise, batterie ; boucles de voix enchaînées). Le bloc du planning montre chaque morceau dans la couleur de sa famille, avec son nom et son effet. La durée du clip est la somme de ses morceaux ; « à la fin de » attend le dernier.
- **Fiche du clip** : « Suite des morceaux » (chaque morceau ouvre sa fiche : effet, durée, passages, volume, monter, descendre, dupliquer, retirer), « + Ajouter un morceau à la suite » (depuis la banque), « Même effet sur tous les morceaux », volume du clip.
- **Effets par morceau** : choisis parmi les effets du pad ; joués sur toute la durée du morceau (dès que le lecteur existe). Un clip = une piste = un effet à la fois.
- Tirer le bord droit d'un bloc change la durée de son dernier morceau.
- Les scènes de la 0.73.0 deviennent des clips d'un seul morceau, sans rien perdre.

## 0.73.0
- **Scènes : l'écran Planning** (Réglages › Audio › Scènes). Un espace à part : le panneau des 4 boucles n'est pas touché.
  - Les scènes en puces (« + » pour en créer une), le menu « ⋯ » de la scène : nom, répétition (une fois, en boucle, 2/4/8 fois), après la scène (s'arrêter, recommencer, scène suivante), passage d'une scène à l'autre, tempo propre.
  - 8 lignes, une colonne par mesure. Toucher une case vide : choisir un son de la banque par famille ; il est posé là, avec sa durée (mesures notées à l'enregistrement, ou devinées à 120 BPM). Couleur du bloc = sa famille.
  - Toucher un bloc : la fiche rapide en bas (place, lien, effet) avec Lier…, Fiche, Retirer. Glisser un bloc : il change de mesure et de ligne, son lien est gardé ; tirer son bord droit (bloc choisi) : sa durée. Glisser le fond : les mesures défilent.
  - Lier… : « avec » un autre clip ou « à la fin de » un autre clip, 0 à 8 mesures après ; les liens qui feraient une boucle ne sont pas proposés.
  - Fiche : durée d'un passage, nombre de passages, volume, renommer, retirer.
  - Les scènes sont gardées dans l'app et enregistrées dans le projet. Un projet sans scènes (plus ancien) laisse les scènes en cours telles quelles.
  - Pas encore : le son (le lecteur de scène est l'étape suivante), le logigramme, l'ajout d'effet au pad.

## 0.72.1
- **Scènes, le modèle** (`Scenes.kt`, rien de visible encore) : une scène est une liste de clips (un son de la banque, une durée en mesures, un nombre de passages, un effet capturé au pad, volume, balance, transposition, une ligne du planning). Le début d'un clip lié n'est pas stocké : il se calcule depuis son lien (début de scène, début d'un autre clip, fin d'un autre clip, plus N mesures). Planning et logigramme sont deux dessins de cette même liste.
  - Déplacer un bloc garde son lien et change son décalage ; les clips liés suivent. Allonger un clip fait glisser ceux liés à sa fin.
  - Un lien qui ferait une boucle est refusé ; supprimer un clip laisse ceux qui l'attendaient à leur place.
  - Deux clips ne se recouvrent jamais sur une ligne : celui qu'on pose garde sa ligne, l'autre se décale.
  - Les scènes s'écrivent en JSON pour le projet ; un projet plus ancien n'en a pas et s'ouvre comme avant.
  - Vérifié sur ordinateur : `tools/scene_check/check.sh` (26 cas).

## 0.72.0
- **Étape A audio** (moteur, sans changement de latence) :
  - le mixeur ne fait plus aucune allocation mémoire à chaque bloc audio (tampons gardés d'un bloc à l'autre) ; seule une copie pour l'enregistreur reste, et seulement pendant un enregistrement ;
  - le moteur est protégé par un verrou lecture/écriture : l'écran et le rappel audio le lisent en même temps, sans s'attendre. Seuls le démarrage et l'arrêt de la machine le prennent seuls, et le rappel audio n'attend jamais : il joue un bloc de silence à ce moment-là au lieu de bloquer ;
  - la radio remplit son tampon gardé au lieu d'en créer un.
- **Motion** : désactiver la fonction Motion ne cache plus que le panneau de gestion ; les motions du pad d'effets se jouent et s'enregistrent toujours.

## 0.71.2
- **Motion** (le panneau des mouvements sur effets) est inactif par défaut : il n'apparaît plus dans les panneaux du haut et ne joue rien. Il se réactive dans Ma session (fonction « Motion »). Une fois, au premier lancement de cette version, il est désactivé pour ta session actuelle ; ses données sont gardées.
- La composition « Toutes les fonctions » devient « Toutes les fonctions, sauf Motion ».

## 0.71.1
- **Banque de sons** : trois familles de plus, Brouillon, Jam et Song (pour les prises entières : idée, jam, morceau). Huit familles de sons plus ces trois, plus « Autre ».
- La dernière famille choisie est retenue par son nom de dossier (ajouter une famille ne décale plus rien).

## 0.71.0
- **Banque de sons (étape 1)** : chaque enregistrement gardé demande son nom et une famille (Drum, Basse, Lead, Voix, Pad, Drone, FX, Autre). Le son est rangé dans Musique/FM1 Mix/<Famille>/ ; la dernière famille choisie revient par défaut.
- **Réglages › Audio › Banque de sons** : les familles et leur nombre de sons, une recherche par nom, une fiche par son (famille, durée, tempo et mesures notés à l'enregistrement, changer de famille, renommer, supprimer). « À classer » regroupe les enregistrements d'avant et les découpes.
- Le choix d'un son pour une boucle montre les familles. Un son déplacé garde son adresse : une boucle qui le joue continue de le jouer.
- Le tempo et les mesures sont gardés dans un petit index de l'app (perdu à la désinstallation ; la famille, elle, reste dans le dossier).

## 0.70.7
- **PANEL MIDI par Bluetooth** (option, désactivée par défaut) : Réglages › Contrôleurs MIDI › Appareils et Bluetooth › « PANEL MIDI par Bluetooth ». L'App cherche alors aussi un FM-1 PANEL MIDI parmi les appareils MIDI Bluetooth connectés. L'USB reste le chemin habituel.
- **Nettoyage** : l'ancien dialogue SysEx de LOOM-8 0.18.2-pm1 est retiré (la 0.25-pm1 parle le protocole commun) : la connexion d'un LOOM-8 gagne 0,8 s.
- **Firmwares PANEL MIDI** : LOOM8-Remote 0.25-pm1 et Skiff-Remote 2.7.2-pm1 (versions connues hors ligne), avec leur page d'installation propre dans la fiche (« L'installer sur le FM-1 »). Il y a une page par firmware, pas d'adresse commune : https://richaldana.github.io/LOOM8-REMOTE/install/ et https://richaldana.github.io/SKIFF-REMOTE/webapp/installer/.

## 0.70.6
- **Effets** : la limite de 3 effets devient un réglage (Ma session › Effets : 3 / 5 / sans limite, par défaut sans limite). Le filet de sécurité reste actif et peut être désactivé.
- **CC reçus hors panneau** : deux choix seulement, tout laisser passer ou retenir les CC.
- `docs/RECHERCHES-0.70.md` : simulation du mix séparé (gain étroit, pas de profil Studio pour l'instant), LFO sur les paramètres de l'appli, Bluetooth du FM-1.

## 0.70.5
- **Delay ping-pong** : remplacé par un delay propre à l'app (retemporisation par fondu, plus de salves de craquements). **CC reçus** : trois choix (laisser passer, retenir le volume, retenir tous les CC). Recherches : `docs/RECHERCHES-0.70.md` (Bluetooth FM-1, audit du son, rack d'effets, LFO, tempo des effets).

## 0.70.4
- Accords : la pastille Progression laisse place à **GAMME**, qui change les sept accords de base : les 7 modes, mineure harmonique et mélodique, phrygien dominant, et trois ensembles d'accords (mineur avec V majeur, majeur emprunté « rock », médiantes « cinéma »). Un accord augmenté est possible dans certaines gammes.

## 0.70.3
- Accords : maintenir 0,7 s la pastille SORTIE ouvre le choix du canal MIDI (affiché dans la pastille, « c1 »).

## 0.70.2
- Accords : pastille **SORTIE** (émulé, FM-1, les deux) : les accords peuvent partir vers le FM-1 branché (MIDI USB), dont le séquenceur les enregistre et les renvoie à l'émulé. **HOLD** garde aussi le joystick là où tu l'as laissé.

## 0.70.1
- Accords : on garde le **joystick** (la version « touches » est retirée). On peut **glisser le doigt d'un bouton d'accord à l'autre**. Pastille **HOLD** (l'accord continue jusqu'au suivant ; le joystick le module encore). Tonalité et octave : un côté = un cran, **maintien 0,7 s = le menu** ; en strum, maintien 0,7 s sur MODE = la vitesse. Progressions **par style** (techno, house, deep house, UK garage, nu disco, drum'n'bass, jungle, trance, ambient, drone, lo-fi…) avec la direction du joystick suggérée. Polices réduites, boutons dans le style des pads.
- « Disposition de l'écran » devient **« Interface de jeu »** : Piano, Pads, Faders et Accords se cochent chacun.

## 0.70.0
- **Panneaux d'accords (bêta)**, deux versions à comparer (Ma session › Panneaux d'accords) : *joystick* (sept boutons et un joystick à huit directions, deux doigts) et *touches* (les mêmes boutons, on glisse le doigt depuis le bouton). Sept boutons = les sept accords d'une gamme (7 gammes, 12 tonalités) ; quatre jeux de directions (par défaut, étendu, chromatique, emprunt) ; pastilles tonalité, progression (guide), octave et mode (plein, strum, lead). Les notes partent vers le firmware émulé en MIDI. Tables de référence : `docs/ACCORDS-PADS.md`.

## 0.69.4
- Pas de saut au passage en panneau : le MASTER du FM-1 est ignoré tant que son potard n'a pas rejoint la valeur du master de l'émulé (reprise de valeur). Une fois rejoint, il le pilote normalement ; à chaque nouvelle bascule en panneau, la reprise recommence.

## 0.69.3
- Hors mode panneau, les messages que le FM-1 adresse à son panneau (canaux 15 et 16) n'atteignent plus le firmware émulé.
- Nouvelle option « Bloquer le volume reçu (CC 7 et 39) » (activée par défaut, avec « ? ») : le potard de volume du FM-1 ou d'un clavier ne change plus le volume de l'émulé en « Tout vers l'entrée MIDI ».

## 0.69.2
- Panneau prêté par le FM-1 : ses notes de séquenceur (canaux 1 à 14) jouent de nouveau l'émulé ; rien d'autre ne passe (0.69.1 laissait tout passer : retiré). Le journal de test note les messages MIDI reçus (canal, CC, mode, état du panneau).
## 0.69.0
- Contrôleurs MIDI Bluetooth (bêta) : recherche, connexion et reconnexion ; page « Appareils et Bluetooth » (USB, hub, ignorer un appareil) ; pastille « ? » sur les réglages.
## 0.68.x
- Voix dans le mix enregistré ; options bêta de performance rangées par gain (filtres 64 bits compilés, calcul 64 bits, cœur 1) ; raccourcis de réglages ; effets : fermeture à la sélection, HOLD instantané et retour lent ; profils de faders Clipper ; journal de test.
## 0.59 à 0.67
- Horloge adaptative (Auto adaptatif, ADPF), plusieurs FM-1 (étapes 1 à 2b, bêta), MIDI de l'émulé vers le FM-1 (bêta), tempo des boucles, profils de faders Shrub, optimisations du cœur de l'émulateur (voir `patches/README.md`).

## v0.99.0 : better sound, lighter engine

Everything new since 0.96.0.

**Sound**

- **Even effect volumes:** switching effects or moving on the pad no longer makes the level jump. Loud effects are held close to the level of the dry sound; Ensemble and Flanger, which were too quiet, are louder.
- **New Pitch effect:** rewritten from scratch. Single notes are clean; chords keep a slight grain.
- **Overdrive and Waveshaper:** oversampled 4x, with far fewer harsh false tones in the highs.
- **Transposed pads:** a better resampler keeps the highs clear.
- **Limiter:** it now looks ahead (1.5 ms), so loud bass no longer distorts.

**Fixed effects**

- **Stutter and Beat Repeat:** the same slice repeats for as long as you hold. Stutter no longer clicks on release, and Beat Repeat no longer fades away.
- **Tape Stop:** the pitch stays steady while held.
- **Compression:** the sound no longer disappears in the top left of the pad.
- **Spring:** choosing it no longer interrupts the sound, and it uses much less CPU.
- **Echo:** its tail is no longer cut short when you change effects.

**Performance**

- **Sleeping effects:** an effect with no sound going through it now uses almost no CPU, so you can leave one on every pad.
- **Smarter drawing:** the FM-1 panel, keyboard, pads, mixer and loops are redrawn only when something changes.
- **Fewer dropouts:** saving a project or changing settings while playing is less likely to cause clicks or gaps, in the sound and in recordings.

**Also**

- New tips for Pitch, Stutter / Beat Repeat, and effects on pads.

**Good to know:** projects using effects may sound slightly different from 0.96, because of the new volumes and the rewritten effects.

## 0.58.0
- Plusieurs FM-1, étape 1a : interrupteur « bêta » éteint (ne change rien), test de non-régression du FM-1 seul. Voir docs/MULTI-SOURCES.md.

## v0.55.0 : le lot du 30 novembre (effets, micro, boucles, tempo)

- **Effets** : deux pastilles TYPE et EFFET à la place des deux bandeaux ; un appui ouvre une fenêtre légère au-dessus
  du pad (elle reste ouverte pour essayer plusieurs effets, se ferme en touchant dehors ou avec Retour).
- **Enregistreur** : le micro du téléphone comme source (enregistré seul : ni dans le mix ni dans le mixeur), et comme
  départ d'un enregistrement armé ; jauge MIC à droite de l'onde ; le texte d'attente cite le départ choisi.
- **Boucles** : réglages sur deux niveaux (9 lignes) ; une puce par mode (sens, répétition ↻ / 1×) ; **♯ tenu** : un
  potard à côté du doigt, un cran = un demi-ton, entendu tout de suite (crans voisins calculés d'avance, fondu court) ;
  **CALER** en haut : toutes les boucles suivent le tempo, badge vert ou ambre sur la ligne du nom (ambre : ×2 / ÷2).
- **MASTER tenu 1,5 s** sans bouger : un potard « vitesse des potards » à droite du doigt (¼×, ½×, 1×, 2×).
- **Pastille métronome** à la place de ■ dans le bandeau : qui mène (Auto, FM-1, Émulé, App), qui suit, Départ, Tout
  arrêter, Plus de réglages (page Tempo) ; quand celui qui mène se tait, l'App garde son tempo (réglable).

## v0.50.1 : les firmwares apportés restent sur le téléphone

- Un firmware `.fwsc` apporté de l'extérieur (pour l'émulé **ou pour flasher**) est gardé sur le téléphone avec ceux du
  Hub : il apparaît dans la liste des firmwares (sous « Tous » et « Sur le téléphone », trouvé par la recherche) avec
  « Lancer », et sa page permet de le lancer dans l'émulé, de le flasher ou de le retirer du téléphone.
- Dans le gestionnaire, à l'étape 1 du flashage, un groupe « Tes fichiers » les propose ; un fichier choisi avec
  « Un fichier… » y est gardé aussi (avant, il disparaissait après le flashage).
- Dans la banque, une page **Importés** (Documents/FM1 Mix/Firmwares/Importes) les garde même si l'app est réinstallée,
  avec de quoi les flasher.

## v0.50 : Mon interface (garder les fonctions qui servent, voir ce qu'elles pèsent)

- **Réglages › Mon interface › Composer mon interface** (après la section Machine, où se trouve « Mesurer »). On
  coche les fonctions qu'on garde : effets du pad, boucles, Motion, enregistreur, radio web, limiteur ; on y ajoute la
  latence basse, l'horloge de l'émulé et, pour l'enregistreur, un fichier ou quatre. À chaque case, **l'estimation se
  recalcule avant tout chargement** : retard du son (le plafond du mode), part d'un cœur que prend le fil audio, charge
  de l'émulateur et verdict vert/orange/rouge d'après la dernière mesure du téléphone.
- Trois choix types (jeu minimal, jeu avec boucles et effets, toutes les fonctions) et **trois compositions à soi** au
  plus (enregistrer, mettre à jour, renommer, supprimer).
- **Ce qui est retiré l'est vraiment** : le moteur ne fait plus les effets ni les boucles (`fx::set_allowed`,
  `loops::set_allowed` : aucun travail, aucun son), la radio s'arrête, Motion s'arrête, l'enregistreur est refusé (et son
  bouton disparaît), le limiteur se coupe. Les **pages** (Effets, Motion, Boucles, Enregistreur) disparaissent à la
  prochaine ouverture de l'app, comme le bandeau et les faders.
- **Les poids sont mesurés** (`native/examples/function_cost.rs`, `docs/AUDIT-son-latence.md` §10), firmware réel,
  deux cœurs : fil audio de base 0,6 % d'un cœur ; un effet 0,3 à 3 % (grande réverbe 1,5 %, « greyhole » 3 %), jusqu'à 7 % avec
  un effet sur chacune des quatre boucles ; boucles 0,3 % ; enregistreur 0,5 à 0,7 % ; radio ≈ 0,1 % ; limiteur ≈ 0,1 % ;
  FM-1 branché 0,3 %. **Aucune fonction n'ajoute de retard au son lui-même** (réponse à une impulsion en moins de 1 ms ;
  le pitch et l'arrêt cassette traitent le son avec ≈ 45 ms, c'est l'effet voulu).
- **Ce qu'il ne dit pas** : l'effet d'une fonction sur la file apprise (le retard entre l'émulé et le FM-1) n'a pas pu
  être chiffré sur ordinateur, le bruit d'une mesure à l'autre (20, 20 puis 32 ms pour le même cas) étant plus grand que
  l'effet. L'écran annonce donc le plafond du mode (20/25 ms ou 50/60 ms) et la charge, pas un gain inventé ; retirer des
  fonctions libère le processeur, donc laisse l'app garder des files courtes. C'est « Mesurer » sur le téléphone qui dira
  le gain réel : avant et après.

## v0.49 : moins de latence (sortie téléphone 48 kHz, files apprises)

- **Sortie téléphone par AAudio, à la fréquence du téléphone** (48 kHz sur la plupart) : le mix en 44,1 kHz est
  rééchantillonné par l'app (la sinc de la 0.48) dans le rappel d'AAudio, en mode faible latence, exclusif (MMAP)
  quand le téléphone l'offre, deux rafales de tampon (une de plus à chaque coupure, jusqu'à 8). Rouvert tout seul
  quand la sortie change (casque branché, Bluetooth) ou meurt. `native/src/out.rs`. **La sortie vers le FM-1 reste
  l'AudioTrack en 44,1 kHz**, la seule fréquence qu'il prend. Si AAudio refuse de s'ouvrir, l'AudioTrack joue sur le
  téléphone (le rapport de Mesurer le dit).
- **FM-1 branché** : le pilote de l'app lit des paquets USB de 2 ms (8 avant) ; sa file **apprend** en 6 s à quel
  point l'arrivée est irrégulière, et ne garde que ça plus une marge (2 ms en latence basse, 6 ms sinon ; au moins
  4 ou 8 ms), sous le réglage qui devient un plafond. Une coupure remet 3 ms pour de bon. Le décalage d'alignement
  s'ajoute par-dessus et n'est jamais « appris ».
- **File de l'émulé apprise** de la même façon (8 s, après 2 s de démarrage) : marge 4 ms en latence basse (au moins
  8 ms), 10 ms sinon (au moins 20 ms). Une coupure remet 2 ms pour de bon (et les 4 ms passagères de la 0.48).
- Essai sur ordinateur avec Chordism (`tests/latency_learn.rs`) : file de l'émulé 50 → 20 ms, file du FM-1 60 → 9 ms,
  sans coupure. Sur le téléphone, c'est Mesurer qui dira (le rapport donne la sortie, AAudio ou non, et les files
  apprises).
- Toutes les idées de latence sont dans `TODO.md` (section M).

## v0.48 : son plus propre (audit son et latence, pistes 2, 3, 7, 8)

- **Le FM-1 branché** est relu à l'horloge du téléphone par une sinc fenêtrée (32 points) au lieu d'une cubique : sur
  une note de 10 kHz, ce qui n'est pas la note passe de −26 dB à −105 dB (mesuré sur ordinateur). Le format reçu du
  FM-1 (44,1 kHz, 16 bits, lu par le pilote de l'app) ne change pas ; 0,4 ms de plus dans la file.
- **L'enregistrement en 48 kHz** et **la radio web** passent par le même rééchantillonneur. La radio est désormais
  rééchantillonnée dans le code natif (`radio::push_at`) et plus par des segments droits en Kotlin : de −22 à −92 dB
  à 10 kHz, et le repliement ne touche plus que l'extrême aigu (au-dessus de 20,6 kHz).
- **Dither TPDF** à l'arrondi en 16 bits (sortie et fichiers 16 bits), seulement pour les échantillons qui tombent
  entre deux pas : les fins de réverbération et les fondus restent sans distorsion ; un son joué tel quel reste exact.
- **La file de l'émulé redescend** : après des coupures, elle grandissait de 4 ms à chaque fois (jusqu'à +40 ms) sans
  jamais revenir ; elle rend maintenant 1 ms toutes les 10 s sans coupure.
- Détail et chiffres : `docs/AUDIT-son-latence.md` (§8).

## v0.47 : profils de contrôleurs fournis (lot C, version petite)

- **11 profils de faders prêts**, copiés une fois dans « Profils de faders » au premier lancement (on peut les charger,
  les lier à un firmware, les supprimer ; un profil supprimé ne revient pas) : KORG nanoKONTROL2 (faders, potards),
  Novation Launch Control XL (faders, potards rangée A), Behringer X-Touch Compact (faders), Behringer BCF2000
  (faders), Akai APC mini (faders), M-VAVE SMC-PAD (potards), KORG nanoPAD2 (pavé XY), Arturia MiniLab 3 (encodeurs,
  faders). Fichiers : `app/src/main/assets/fader-profiles/`, écrits par `tools/gen_fader_profiles.py`.
- **Arturia MiniLab 3 reconnu par son nom** (profil de clavier `arturia-minilab-3.json`) : les 8 encodeurs pilotent
  KNOB1-4, SELECT, PRESETS, ALGORITHM, MASTER ; les touches jouent les touches du panneau.
- **Sources** : les numéros de CC viennent des profils de contrôleurs de QLC+ (Apache-2.0) pour les 9 premiers, et du
  tableau MIDI qu'Arturia publie pour le MiniLab 3. Aucun fichier n'est repris tel quel. QLC+ ne dit pas sur quel canal
  MIDI un contrôleur envoie : le canal 1 (réglage d'usine) est supposé et se change fader par fader.
- **Écartés** : le M-VAVE SMC-Mixer (ses faders envoient du pitch bend, que le panneau ne sait pas lire) ; les
  claviers Launchkey Mini MK3 et MPK mini Plus (leurs notices officielles ne donnent pas les réglages d'usine).
- Crédit ajouté dans « À propos et licences ».

## v0.46 : transposer et étirer les boucles (lot D2)

- **Réglages d'une boucle › Hauteur** : de −12 à +12 demi-tons et ±50 centièmes. La boucle garde sa durée et reste
  calée sur l'horloge.
- **Suivre le tempo** (par boucle) : la boucle s'allonge ou se raccourcit pour tomber sur le tempo du master de l'app,
  sans changer de hauteur. Son tempo d'origine est deviné de sa longueur (le nombre de mesures qui la met au plus près de
  120 BPM) ou choisi (1 à 16 mesures, ou tapé). Elle sonne le mieux entre ×0,75 et ×1,5 ; elle va de ×0,5 à ×2.
- Calculé une fois à chaque changement, hors du fil audio : pendant le jeu, rien de plus pour le processeur. La rangée
  de la boucle dit « calcul… », puis son repère (`+3`, `≈128`). Le projet garde le son d'origine et les réglages.
- Moteur : **Signalsmith Stretch** et Signalsmith Linear (MIT, `native/fx/third_party/signalsmith`), dans
  `native/fx/stretch.cpp` ; la boucle reste une boucle (sa fin rejoint son début sans clic).

*English: a loop's pitch (semitones and cents, its length kept) and tempo following (stretched, its pitch kept), rendered off the audio thread with Signalsmith Stretch (MIT).*

## v0.45 : l'oscilloscope et le dessin de courbe (effets)

- **Écran des effets** : en bas, à gauche des deux rangées (le type de l'effet au-dessus, l'effet en dessous), un
  **oscilloscope** montre la position du pad se dessiner en direct sur les deux dernières mesures : Y en ambre, X en
  pâle, en vert quand c'est un pattern qui joue.
- **Un tap sur l'oscilloscope : dessiner une courbe** au doigt, sur une grille qui suit le nombre de mesures (1, 2, 4,
  8). Grille libre ou aux pas (1/16, 1/8, 1/4), formes de départ (sinus, triangle, rampes, carré, hasard, plat), ou
  repartir d'un pattern existant. La courbe règle Y (combien) ou X (quoi) ; l'autre axe reste où on le met.
- **Envoyer sur A B C D** : la courbe devient ce pattern et joue à la prochaine mesure ; elle entre dans une CHAÎNE comme
  un geste enregistré (endroit, envers, ping-pong) et se garde dans le projet.

*English: the effects page gets a live scope beside its two rows; a tap on it opens a curve drawn with a finger over 1-8 bars, sent to pattern A-D.*

## v0.44 : profils de session

- **Réglages › Session › Profils de session** : trois profils types (jeu en direct à latence minimale, équilibré, studio
  avec toutes les fonctions) et jusqu'à trois profils à toi (« Enregistrer les réglages actuels »).
- Un profil règle ensemble : la latence basse, l'horloge de l'émulé, l'aide du processeur, le limiteur, la surveillance de
  la charge et ce que l'enregistreur prend.
- Avant de charger un profil, l'app dit ce que ça change : le retard du son (connu : 50 et 60 ms, ou 20 et 25 ms en
  latence basse), la charge de l'émulateur et un verdict vert / orange / rouge, estimés de ta dernière mesure sur ce
  téléphone. Sans mesure, elle le dit au lieu d'inventer un chiffre.

*English: three ready-made session profiles and three of your own (low latency, clock, CPU help, limiter, load watch, recorder sources), with what loading one changes shown first.*

## v0.43 : le découpeur comme l'écran Passage

- L'écran du découpeur est dessiné comme l'écran Passage des boucles : le fichier entier en haut avec une fenêtre qu'on
  glisse (chips « Vue » : tout, 30 s, 10 s, 4 s, 1 s), la fenêtre en grand avec les lignes de mesure, les attaques
  (triangles bleus) et les repères comme des poignées qu'on tire ; un morceau touché s'écoute, un appui long le garde ou
  l'écarte.
- Début, morceau et fin du morceau choisi, avec ◀ ▶ de 10 ms ; chips Attaques, TAP, Grille, Parts, Effacer ; l'aimant
  (les repères se posent sur l'attaque la plus proche, ou non) ; écouter tout, ou le morceau.
- Le bouton **Menu** : ouvrir un enregistrement, sensibilité des attaques, export WAV (morceaux, boucle, niveau commun),
  envoi au FM-1 (gelé tant qu'il n'est pas testé).

*English: the slicer is drawn like the loop player's passage screen; the rest is in its Menu.*

## v0.42 : la radio web

- **Réglages › Radio web** : choisir une station (les plus écoutées de ton pays, tirées du répertoire radio-browser.info,
  ou une courte liste de secours dans l'app, ou une adresse de flux à toi), puis ▶ Écouter. La radio passe dans le mix :
  tu l'entends avec le reste, et elle a son volume.
- **Enregistreur › Contenu › La radio web** : un fichier « nom - radio » avec la radio seule, aligné sur les autres.
  Le mix la contient aussi. Elle ne s'enregistre que si elle joue.
- MP3 et AAC (Icecast, Shoutcast). Pas les flux Ogg ni HLS. Elle se reconnecte trois fois si le flux est coupé.
- L'app autorise maintenant les flux en `http://` (beaucoup de radios n'ont pas d'adresse https).
- Droits d'auteur : échantillonner de la musique diffusée est ta responsabilité ; un point à faire confirmer par un humain.

*English: Settings › Web radio plays an MP3/AAC stream into the mix (country's most listened stations from radio-browser.info, a built-in list, or your own address); the recorder can take it as a file of its own.*

## v0.41 : lot A (boucles, slicer, M-VAVE, profil de contrôleur)

- **Départ des boucles** : un **appui long sur le numéro** d'une boucle au repos ouvre son départ (sans l'armer) :
  horloge (temps, mesure, 2, 4, ou **un nombre de mesures** de 1 à 16), au toucher, **sur une note MIDI** (toutes, une
  précise, ou apprise en la jouant), au Start du FM-1, après une autre boucle, ou **au seuil du son du FM-1**. Les mêmes
  choix sont dans les réglages de la boucle. Note et seuil sont gardés dans les projets. Une boucle au repos agit
  maintenant au relâchement du doigt (pour que l'appui long ne l'arme pas) ; celle qui joue s'arrête toujours au toucher.
- **Slicer** : « ✂ Découpeur » sur la page Enregistreur ; le bouton de la barre du haut est retiré.
- **Remettre à l'identique** (0.41.1) : chaque firmware écrit est rangé dans Sauvegardes (« Flasher ce paquet… »). Avant
  un flashage, la page de vérification dit si le firmware actuel du FM-1 est déjà dans la banque ; sinon, « Garder le
  fichier de son firmware actuel… » le range (un FM-1 ne rend pas son firmware, seulement ses données).
- **Profil de contrôleur dans le projet** : le profil et le mode MIDI s'enregistrent avec le projet ; à l'ouverture, si le
  firmware a le sien et qu'ils diffèrent, une fenêtre demande lequel garder.

*English: loops start from a long press on their number (clock, any number of bars, touch, MIDI note learned or
chosen, Start, after another loop, FM-1 level); the slicer moves to the Recorder page; each flashed firmware is kept in the bank, and the FM-1's current one can be added before a flash; the controller profile is kept in projects.*

## v0.40 : sources de l'enregistreur, test de faisabilité en direct, LOOM8-Remote

- **Sources de l'enregistreur** (Réglages › Enregistreur › Contenu) : le mix, l'émulé, le FM-1 branché, les boucles,
  chacun à cocher ; **un fichier par source cochée**, alignés au même instant (« nom - mix », « nom - émulé »,
  « nom - FM-1 », « nom - boucles » ; le mix seul garde le nom tel quel). Le moteur (`recorder.rs`, `Source::Loops`)
  reçoit maintenant la tranche des boucles telle qu'elle joue. L'ancien réglage « Deux pistes » devient émulé + FM-1.
- **Test de faisabilité en direct** (`Feasibility.Live`) : plus un essai au démarrage seulement. Toutes les 5 s l'app juge
  la charge réelle (émulateur et fil audio en part d'un cœur, coupures du son de la dernière minute, chaleur et marge
  thermique d'Android, cœurs rapides) avec des **limites communes à tous les téléphones**, sans réglage propre au tien.
  Le verdict monte après deux fenêtres (tout de suite si le son coupe) et ne redescend qu'après une demi-minute de calme ;
  il est dit quand il change, avec l'**horloge conseillée** (la plus haute qui laisse l'émulateur sous 54 % d'un cœur).
  Réglages › Machine › Mesurer montre la charge en ce moment, le verdict et l'horloge conseillée.
- **LOOM8-Remote** : `panelmidi.c` parle aussi le protocole PANEL MIDI commun (patch livré à part, `loom8-remote-maj.zip` ;
  l'app FM1 Mix le gérait déjà).

*English: recorder sources (mix, emulated, plugged FM-1, loops: one file per ticked source); the feasibility test now runs
live with phone-independent limits, hysteresis and an advised clock; LOOM8-Remote's firmware patch for the common PANEL
MIDI protocol.*

## v0.39 : bandeau de pads, logo, crédits

- **Bandeau du bas** (`PadsView.kt`, Réglages › MIDI › Bandeau du bas) : Piano, Pads ou Les deux (deux pages). 16 pads en
  deux rangées de huit, numérotés de 1 à 16 en quatre groupes de quatre ; le premier de chaque groupe a un contour ambre.
  Un pad appuie une touche du panneau (le pad 1 la première, réglable) : sur un firmware dont le séquenceur prend ses pas
  sur les touches, ce sont les pas. Le doigt plus bas sur le pad joue plus fort ; les touches pressées sur le FM-1 branché
  allument les pads. Prend effet à la prochaine ouverture de l'app.
- **Logo** : trois propositions originales dans `docs/logo/` (`propositions.png`), la A en service (icône adaptative, aussi
  monochrome). `make_logos.py` les dessine (glyphes tracés, pas de police, rien de Roland).
- **À propos** : section « Crédits et inspirations » (RichAldana, RemoteFM1, Felucca, Harbor) et liens du dépôt.
- `TESTS-A-FAIRE.md` classé par priorité (P1 rapports, P2 FM-1 réel, P3 séance, P4 confort).

*English: the bottom strip can show piano, 16 numbered pads (groups of four, pressing the panel's keys) or both; three
original logo proposals (A in use); credits section; the to-test list sorted by priority.*

## v0.38 : le test de faisabilité

Lot 6, étape 3 (`Feasibility.kt`).

- **À chaque démarrage d'un firmware**, sans rien montrer : 2,5 s après le démarrage, l'app mesure 4 s (l'émulateur, le
  fil audio, les coupures du son), regarde la chaleur du téléphone et ses cœurs rapides, et donne son verdict sous la
  barre : **VERT** (jouable), **ORANGE** (à risque) ou **ROUGE** (très risqué), avec ses raisons.
- Elle retient au passage ce que coûte l'émulateur par MHz, pour chaque firmware.
- **Avant de charger un autre firmware** : si ce qu'elle a mesuré le dit orange ou rouge (à son horloge), elle demande ;
  « Charger quand même » reste possible, même en rouge. Vert, ou jamais mesuré : il se charge tout de suite.
- **Réglages › Machine › Mesurer** montre le verdict de la session, une **estimation avec un deuxième émulateur**, les
  cœurs rapides, et un réglage pour couper le test.
- Les seuils (60 % et 85 % d'un cœur par fil ; un cœur rapide par fil lourd ; la chaleur d'Android) sont une première
  estimation, à régler avec les rapports du téléphone.

*English: lot 6 step 3: a hidden feasibility check a few seconds after each firmware start (green / orange / red with
reasons), a warning before loading a firmware that looks too heavy (load anyway is allowed), and a second-emulator
estimate on the Measure page.*

## v0.37 : le modèle des sources et le set-up

Lot 6, étape 2 : la fondation des sources multiples, sans rien changer à l'usage (`Sources.kt`).

- **Une liste de sources** : l'émulé, le FM-1 branché, les boucles. Les sources multiples (jusqu'à 4 FM-1) seront la
  même liste, plus longue.
- **Le FM-1 branché est retenu** : son identité USB (fabricant, produit, nom donné par le firmware, numéro de série quand
  Android le donne, place sur le bus), relevée toutes les 3 secondes sans rien demander.
- **Le set-up** : les sources, leurs noms, et les rôles (qui donne le tempo, où va le mix, qui prête son panneau). Il
  est gardé dans l'app et **dans chaque projet** ; à l'ouverture d'un projet, ses rôles reviennent (tempo, sortie), et
  un message dit si son FM-1 n'est pas celui qui est branché.
- **Réglages › Sources et set-up** : les sources et ce que l'app sait de chacune, les rôles ; **Enregistrer**,
  **Charger** (Documents/FM1 Mix/Set-ups, fichiers `.fm1setup`) et **Oublier** le set-up.
- Le volume, l'EQ et la balance de chaque source restent dans le Mixeur (et dans les projets, comme avant).

*English: lot 6 step 2: one list of sources (emulated, plugged FM-1, loops), the plugged FM-1's USB identity kept, and a
set-up (sources, names, roles) kept in the app and each project, saved/loaded/forgotten from Settings › Sources.*

## v0.36 : mesurer le coût des fonctions

Réglages › Machine › **Mesurer le coût des fonctions** (début du lot 6 : la base du test de faisabilité d'un deuxième
émulateur).

- **Mesurer pendant 10 s** : pendant que tu joues, l'app chronomètre chaque étape du son : l'émulateur (son propre fil),
  et dans le fil audio le mixeur et les EQ, le lecteur de boucles, l'effet de chaque piste (TOUT, ÉMU, FM-1, chaque
  boucle), le limiteur, l'enregistreur. Chaque chiffre est la part d'un cœur du processeur (au-delà de 100 %, le son
  craque). Avec les latences : la sortie du téléphone (d'après son horodatage), la file du son émulé, celle du FM-1
  branché. Le rapport dit aussi le téléphone, ses cœurs et ce qui jouait ; il se copie.
- **Banc d'essai des effets** : chaque effet seul, une seconde de son, le doigt au milieu du pad ; sur ses propres
  commandes, donc sans toucher aux effets qui jouent. Sur l'ordinateur, tous coûtent moins de 5 % d'un cœur ; le
  téléphone sera plus lent.
- La dernière mesure est gardée, pour le futur test de faisabilité.

*English: Settings › Machine › Measure what each function costs: a 10 s live measure (emulator thread, each audio stage
and each track's effect, as a share of one core; output and queue latencies) and a bench of every effect alone; a
report to copy.*

## v0.35.2 : raccourci des profils en haut du panneau de faders

Une bande en haut de la page Faders montre le profil en cours (le dernier chargé ou enregistré) : un tap ouvre la liste,
un tap sur un profil le charge. « Enregistrer le panneau actuel… » et « Gérer les profils… » y sont aussi.

*English: a strip at the top of the faders page shows the current profile; a tap lists the profiles, a tap loads one.*

## v0.35.1 : profils de faders

Réglages › MIDI › **Profils de faders** : enregistrer le panneau actuel sous un nom, ouvrir un profil (de l'app, ou un
fichier reçu), le charger, l'**envoyer** (texte `.txt`), le supprimer. Un profil garde, pour chaque fader, son CC, son
canal, son origine et sa position. **Lié à un firmware**, il est chargé à chaque ouverture de ce firmware. À l'ouverture
d'un projet qui a ses faders sur un firmware lié à un autre profil, une fenêtre demande lequel garder.

*English: named faders profiles (save, open, send, delete), linkable to a firmware; opening a project asks which to keep.*

## v0.35 : panneau de faders

Réglages › MIDI › « Panneau de faders en bas » ajoute une page au bas de l'écran (après Clavier et Mixeur) : **huit
faders** à l'écran, pris à la prochaine ouverture de l'app.

- Un fader envoie son **CC** à l'entrée MIDI du firmware émulé, quel que soit le réglage « Ce que fait le MIDI reçu ».
- **Attribuer** : un doigt tenu immobile **1,5 s** sur un fader ouvre ses réglages : CC, canal, valeur d'origine, ou
  « bouger un fader du contrôleur branché » (l'app prend son CC et son canal).
- **Double tap** : le fader revient à sa valeur d'origine (0 d'office).
- Un fader d'un **contrôleur branché** qui a le même CC et le même canal bouge le fader à l'écran, et son message
  n'arrive au firmware que par ce chemin (pas deux fois).
- Les faders sont gardés dans l'app et dans les projets.
- Pas encore : enregistrer et ouvrir des profils de faders nommés, les exporter, les lier à un firmware (voir TODO.md).

*English: a faders panel (eight on-screen faders, a bottom page): each sends a CC to the firmware's MIDI IN; hold 1.5 s to
assign (or move a controller's fader), double tap to reset; plugged controllers' faders move them; kept in projects.*

## v0.34 : claviers MIDI reconnus tout seuls, ou appris

- **Reconnaissance par le nom :** quand un clavier MIDI est branché (ou que l'app démarre avec lui), l'app compare son
  nom à celui des profils (champ `device`, et `match` pour d'autres graphies ; majuscules et espaces sans importance,
  le nom le plus long l'emporte). Si un profil existe (MPK mini 3 d'office, et tous ceux que tu apprends), il est
  choisi et mis en service ; un message le dit. Un FM-1 n'est pas concerné (son chemin reste PANEL MIDI). Réglable :
  Réglages › MIDI › « Reconnaître les claviers tout seul ».
- **Clavier inconnu :** un message le signale une fois, et renvoie vers l'apprentissage.
- **Apprendre un clavier** (Réglages › MIDI) : on choisit une fonction du panneau (14 boutons, 8 potards), on touche le
  contrôle voulu du clavier, et l'app note la note ou le CC (et le canal). Quatre façons de lire les potards (normaux
  ou sans fin, en trois codages). « Enregistrer et utiliser » écrit le profil (`profiles/appris-….json`), le met en
  service, et il sera reconnu à chaque branchement. Les touches du clavier jouent les touches du panneau d'office.
- Vérifié sur l'ordinateur (`tools/midi_check/check.sh`) : choix du profil par le nom, lecture des messages MIDI, et
  le profil écrit est relu par le moteur (fm1-map) comme les profils fournis.

*English: keyboards are recognised on their own by name (profile's `device` / `match`), else taught: pick a panel
function, touch the control, save; the profile is then recognised each time.*

## v0.33 : chaîne de patterns d'effet

Sur la page Effets, le bouton **CHAÎNE** (à côté de la durée, avant A B C D) écrit une suite de patterns de mouvement :

1. Appuie sur CHAÎNE : un cadre s'ouvre en haut du pad, le pad reste jouable en dessous.
2. Touche les patterns dans l'ordre. Chaque touche ajoute un pas ; le même pattern deux fois de suite fait « ×2 ». Un
   pattern vide est refusé.
3. La chaîne s'écrit dans le cadre (par exemple `A ×2 → B ← → C ↔`). Un tap sur un pas le choisit : − et + changent
   ses répétitions (1 à 16), le bouton de sens passe de **→ endroit** à **← envers** puis **↔ ping-pong** (aller puis
   retour). ⌫ retire une répétition du dernier pas, puis le pas.
4. En bas : la lecture (**∞ boucle**, ou 1, 2, 3, 4, 8 fois), Vider, Annuler.
5. **LANCER** : la chaîne part sur la mesure suivante. Rien ne joue avant.

Pendant la lecture, la chaîne s'affiche en haut du pad, le pas en cours en vert, avec le tour en cours. CHAÎNE la
rouvre : les changements faits pendant qu'elle joue (**APPLIQUER**) prennent effet au pas suivant ; une chaîne vidée
puis **ARRÊTER** l'arrête à la mesure. Toucher un pattern hors écriture, ou le STOP général, arrête aussi la chaîne. La
chaîne est gardée dans le projet. Chaque pas finit sur une mesure ; le ping-pong dure deux fois le pattern. En sens
inverse, les encodeurs enregistrés tournent à l'envers, donc chaque passage finit là où il a commencé.

Vérifié sur l'ordinateur par `tools/motion_check/check.sh` : ordre, répétitions, envers, ping-pong, départ sur la
mesure, changement en cours de lecture, arrêt, encodeurs.

*English: the CHAIN button on the effects page writes a chain of motion patterns (steps with repeats and a direction:
forward, backward, ping-pong), shown on the pad, launched on the next bar, looped or played N times, kept in the project.*

## v0.32 : stutter, retour à l'origine, effet suivant

- **Stutter** (type Glitch) : au toucher, la dernière tranche du son (1/4 à 1/64 de temps, sur la grille) est rejouée en
  boucle. Y monte : les répétitions s'accélèrent, puis sont hachées.
- **Retour à l'origine** (Réglages › Effets) : quand on lève le doigt, les réglages reviennent selon l'effet (comme
  avant), tout de suite, ou trois fois plus lentement.
- **Changer d'effet** : la position du pad était déjà gardée ; un effet tenu par HOLD continue maintenant avec le
  suivant, sans se couper.

*English: new Stutter effect (Glitch); Settings › Effects › Return to rest (as the effect says / at once / slow); an
effect held by HOLD carries over to the next one chosen.*

## v0.31.1 : les quatre horloges au même niveau

Réglages › Tempo propose maintenant quatre choix côte à côte : **Auto**, **L'app** (elle donne le tempo et l'envoie à
l'émulé), **L'émulé (son firmware)** (l'app suit l'horloge que le firmware émulé envoie selon son propre réglage) et
**Le FM-1 branché**. Avant, « L'app » était cachée dans un sous-choix de « L'émulé ». « Il suit l'horloge choisie »
envoie l'horloge au FM-1 branché, que ce soit celle de l'app ou celle de l'émulé.

*English: Settings › Tempo now lists four clock choices side by side: Auto, The app, The emulated one (its firmware), The plugged FM-1.*

## v0.31 : qui donne le tempo, horloge par boucle, panoramique
- **Réglages › Qui donne le tempo** : Auto (comme avant), le FM-1 branché, ou l'émulé. L'émulé prend son tempo de
  l'app (TAP ou curseur, ▶ / ■ sur la page des boucles) ou de son firmware (s'il envoie son horloge : LOOM-8 avec
  CLOCK = SEND). En option, le FM-1 branché suit l'émulé.
- **Chaque boucle** choisit l'horloge qu'elle suit : le master de l'app, le FM-1 branché ou l'émulé.
- **Panoramique** : balance de la tranche des boucles, et panoramique de chaque boucle.

### What's new in 0.31 (English)
Settings › Who keeps time: auto, the plugged FM-1, or the emulated one (its tempo from the app, with ▶/■ on the loops
page, or from its firmware's own clock over its USB). Optionally the plugged FM-1 follows the emulated one. Each loop
picks the clock it follows. Loops strip balance and per-loop pan.

## v0.30 : enregistrement armé, boucles armées, ADSR, random et glitch
- **Enregistreur** : le ● arme l'enregistrement. Il part à la prochaine mesure si quelque chose joue (horloge MIDI,
  boucle), sinon à la première note. Choix du nombre de mesures (∞, 1, 2, 4, 8, 16) sur la page ; il s'arrête pile sur la
  mesure. Un deuxième appui pendant l'attente annule.
- **Boucles** : départ « Au Start du FM-1 » ou « Après une autre boucle » (après N lectures, N tiré au hasard entre deux
  nombres), dans les réglages de la boucle ; une enveloppe ADSR par boucle (départ et arrêt) ; modes **random**
  (tranches dans un ordre au hasard) et **glitch** (répétitions, sauts, retournements), puce ✦ sur la boucle.

### What's new in 0.30 (English)
Armed recording (starts on the next bar when anything moves, else on the first note; length in bars or open);
loops can start on the FM-1's Start or after another loop has played N times (N drawn between two numbers); per-loop
ADSR at start and stop; random-slice and glitch playback modes.

## v0.29.4 : le granulaire s'entend, les potards suivent le rythme tourné
- Texture : plus de bande muette sur le pad (le réglage DENSITY tombait dans la zone sans grain) ; présente partout.
- Texture et Boucle granulaire : le doigt seul joue en direct ; **HOLD** (bouton ou deuxième doigt) fige le son.
- HOLD allumé avec un deuxième doigt garde l'effet quand le premier se lève.
- Potards : les crans reçus en paquet sont rejoués au rythme où ils ont été tournés (moins de sauts sur les firmwares qui
  accélèrent) ; « tous les encodeurs » coché d'office dans Réglages › Potards.

### What's new in 0.29.4 (English)
The granular texture no longer has a silent band (its DENSITY sat in Clouds' no-grain zone); the finger plays the
granular effects live and HOLD freezes them; HOLD turned on with a second finger now keeps the effect; encoder detents
that arrive bunched are replayed at the pace they were turned; "every encoder" is on by default for the knob speed.

## v0.29.3 : lot 1, petits correctifs
- Firmware importé : copié dans la liste de l'app (suffixe -2, -3… si le nom existe) et gardé dans Documents/FM1 Mix/Firmwares/Importes.
- Boucles : croix rouge pour supprimer ; poignées du découpage décalées sous la forme d'onde.
- Pages du milieu : FM-1, Effets, Motion, Boucles, Enregistreur.
- Bouton STOP général (carré, barre du haut) : arrête les boucles, les motions et l'enregistrement en cours.
- Messages d'info : en haut, sur la ligne de diagnostic, au lieu du bas de l'écran.
- Double tap sur un potard de l'égaliseur : retour à 0 (déjà en place).

### What's new in 0.29.3 (English)
Imported firmwares now appear in the list (name suffix if it exists); delete cross on loops; slicing handles moved down; new middle-page order; a general STOP button (loops, motions, recording in progress); info messages shown on the top status line instead of toasts.

## v0.29.2 : PANEL MIDI avec Skiff (Skiff-Remote), et tout firmware qui parle le protocole commun
### What's new since 0.28 (English)

**0.29.2**
- **PANEL MIDI with Skiff:** the app now lends the panel of a FM-1 running **Skiff-Remote** (Skiff 2.7.1 with PANEL MIDI, installable from LOOM8-Remote's install page, which now asks which firmware) as it does with LOOM-8.
  - One common protocol for any firmware (docs/PANEL-MIDI.md): the app asks every USB MIDI device once, the firmware answers with its name and what it leaves aside while lent.
  - Settings › MIDI shows the FM-1's name and what it sets aside (on Skiff: SYNC OUT, CLICK, USB LEVEL, its MIDI out on channels 15 and 16).
  - LOOM-8 PANEL MIDI 0.18.2-pm1 keeps working as before.
- **Skiff-Remote** (the firmware, its own repository): MENU › MIDI › PANEL MIDI, GLO + FX held one second, and MENU › AUDIO › USB PLAY (the phone's sound in the FM-1's headphones and speaker, as on LOOM-8).

**0.29.1**
- **Hardware MASTER kept:** the on-screen MASTER now follows the plugged FM-1's MASTER (PANEL MIDI) and remembers it. The emulator no longer restarts at a stale level that couldn't be raised.
- **Finer MASTER:** MASTER now uses 14 bits (CC 7 + CC 39) instead of 128 steps, and motions record the hardware MASTER like the on-screen one.
- **On-screen panel mirrors the FM-1's panel:** buttons and keys press down, encoders turn and MASTER moves when you play the real FM-1.
- **Steady MIDI clock to the emulator:** ticks that Android delivers in bunches are put back on the tempo and played to the emulated firmware evenly. In a desktop test, ±22 ms of jitter went down to ±0.7 ms.
  - Start, Continue and Stop keep their place among the ticks.
  - The emulator now hears the clock after a fixed delay, so "Align the two FM-1s" may need a small retouch.
- **Clock diagnostic:** Settings › Diagnostic shows the clock's spread as it arrives and as it's played.
- **Loops follow Start/Stop** (Settings › MIDI, on by default): Stop stops the playing loops, Start or Continue restarts them all from their beginning on the first beat.
- **PANEL MIDI LEDs fixed:**
  - LEDs are scaled to full brightness: they all looked dim before, and the faintest ones went out.
  - Each LED is mapped to one of LOOM-8's four levels, with a margin so it no longer flickers at a threshold.
  - The app only sends LED updates when a level changes.
- **CPU:** no measurable extra load from any of these.

**0.29**
- **Firmware manager** (Settings › FM-1 hardware, or a firmware's page › "Flash onto the FM-1…"):
  - Flash the USB-plugged FM-1 with a firmware from the Hub, from the bank, or from a file.
  - Three steps: choose, checks before the first byte is written, writing.
  - The checks: Hub checksum, package structure, FM-1 model, battery at 30 % or charging, MIDI reserved for the flash.
  - "Back up first" saves the firmware's projects and sounds when it supports backups (LOOM-8).
  - "Install m-bootloader after" adds a rescue menu (hold PLAY at power-on). m-bootloader 2.4 is bundled (MIT) and checked by its SHA-256 before use.
  - A cut install resumes where it stopped, even after restarting the app (Rescue › Resume).
  - The FM-1's identity is read back after the reboot, and LOOM-8's resource region is written after the install.
  - M-VAVE's original firmware can be put back from your own V15/V16 file, checked by its checksum.
- **Firmware bank** in `Documents/FM1 Mix/Firmwares`:
  - Initial: the packages as published.
  - Backups: per firmware and date, with the package, the data and an info sheet.
  - History: every flash and backup. The whole bank exports as a .zip.
- **Real FM-1 backups load into the emulator:** when you pick a firmware with a backup in the bank, the app asks which to load (the backup, recommended, or the initial version). Your LOOM-8 projects and sounds then arrive in the emulator.
- **Projects moved** to `Documents/FM1 Mix/Projets`, once, automatically.
- **Sound out on the FM-1:** the FM-1's sound is now read by the app's own USB driver here too, so recordings are no longer metallic or muffled.
  - If Android loses its USB output to the FM-1, the app falls back to Android's capture automatically.
- **Master meter:** in FM-1 output mode, the master meter now shows the level, the FM-1 included.

**0.28.1 / 0.28.2**
- **Clean FM-1 sound on the phone output:** fixed crackly, metallic, muffled sound on the Pixel 8a with Android 16. The FM-1 is read by the app's own USB driver again, toggled in Settings › Output › "Read by the app's driver".
- **Stable BPM display:** the MIDI clock's tempo no longer jumps to tens of thousands of BPM. It's measured over the last 4 beats.
- **Effects page:** a track's dot no longer covers its name.
- **No late audio on effect changes:** while an effect changes, one audio block plays dry instead of late.

**Still untested on real hardware:** flashing and backups (tested on a computer against the real update loader and an emulated LOOM-8), everything in 0.29.1, and Skiff-Remote (its protocol and USB PLAY are tested on a computer; the firmware itself is built only on GitHub).

### En français (0.29.2)
- **PANEL MIDI avec Skiff** : l'app prête aussi le panneau d'un FM-1 sous **Skiff-Remote** (Skiff 2.7.1 avec PANEL MIDI,
  installable depuis la page d'installation de LOOM8-Remote, qui demande maintenant quel firmware). Un seul protocole
  pour tous les firmwares (`docs/PANEL-MIDI.md`) : l'app interroge une fois chaque appareil MIDI USB, le firmware répond
  avec son nom et ce qu'il met de côté pendant le prêt (affiché dans Réglages › MIDI). LOOM-8 0.18.2-pm1 marche comme avant.

## v0.29.1 : MASTER du FM-1 retenu, horloge régulière vers l'émulé, boucles sur Start/Stop, LEDs de PANEL MIDI

### En français (0.29.1)
- **MASTER par PANEL MIDI** : le potard de l'écran suit le MASTER du FM-1 et le garde. Avant, chaque redémarrage de
  l'émulé lui redonnait l'ancien niveau de l'écran, et LOOM-8 n'envoie son MASTER que quand on le bouge : déjà tourné
  à fond, il ne pouvait plus remonter. Le MASTER passe aussi en 14 bits (CC 7 puis CC 39) au lieu de 128 pas, et une
  motion l'enregistre comme le potard de l'écran. Le temps de réaction de l'app est celui du potard de l'écran (40 à
  60 ms) ; CoralFlower lisse lui-même son MASTER (environ 0,4 s pour arriver : son code, comme sur un vrai FM-1).
- **Le panneau de l'écran suit celui du FM-1** (PANEL MIDI) : ses boutons et ses touches s'enfoncent, ses encodeurs
  tournent, son MASTER bouge, comme si on les touchait à l'écran.
- **L'horloge vers l'émulé** : les tops arrivent d'Android par paquets ; ils sont maintenant remis sur le tempo
  (l'heure d'arrivée de chaque top, la tendance des 4 derniers temps) et joués à l'émulé à intervalles réguliers, avec
  un retard fixe (environ la file audio de l'émulé). Mesuré sur ordinateur avec des paquets de 5 à 50 ms : ±22 ms
  d'écart entre les tops à l'arrivée, ±0,7 ms à l'émulé. Start, Continue et Stop gardent leur place parmi les tops.
  Le firmware doit être réglé sur l'horloge externe (clock in). Réglages › Diagnostic montre ces écarts sur le téléphone.
  Le retard des tops change un peu : revoir au besoin « Alignement des deux FM-1 ».
- **Les boucles suivent Start/Stop** (Réglages › MIDI, activé d'office) : Stop arrête les boucles qui jouent, Start
  (ou Continue) les relance toutes depuis leur début, sur le premier temps.
- **LEDs en PANEL MIDI** : le FM-1 allume ses LEDs par balayage, une LED pleinement allumée ne l'est qu'un dixième du
  temps ; envoyées telles quelles, toutes paraissaient faibles sur LOOM-8 et les plus pâles s'éteignaient. Elles sont
  maintenant ramenées au plein niveau et rangées dans les quatre niveaux de LOOM-8 avec une marge (plus de va-et-vient
  autour d'un seuil), envoyées seulement quand un niveau change.
- Coût processeur : aucun écart mesurable sur la charge de l'émulateur ; quelques dixièmes de microseconde par
  rafraîchissement côté écran.

## v0.29 : le gestionnaire de firmwares, le son du FM-1 propre en sortie FM-1
- **Gestionnaire de firmwares** (Réglages › FM-1 matériel ; et la page d'un firmware › « Flasher sur le FM-1… ») :
  flasher le FM-1 branché en USB avec un firmware du Hub, de la banque ou un fichier, en trois étapes (choix,
  vérifications avant le premier octet, écriture). « Sauvegarder d'abord » garde les projets et les sons du firmware
  en place quand il sait se sauvegarder (LOOM-8) ; « Installer m-bootloader après » ajoute le menu de secours (PLAY à
  l'allumage). Une écriture coupée reprend là où elle s'était arrêtée, même après avoir relancé l'app (Secours ›
  Reprendre). Le firmware M-VAVE V15/V16 se remet depuis ton fichier, vérifié par son empreinte.
- **La banque** dans `Documents/FM1 Mix/Firmwares` : `Initial` (les paquets tels que publiés), `Sauvegardes` (par
  firmware et par date : le paquet, les données, une fiche), `Historique.json` ; exportable en `.zip`.
- **L'émulé reprend une sauvegarde du vrai FM-1** : en choisissant un firmware dont la banque a une sauvegarde, l'app
  demande laquelle charger (la sauvegarde, conseillée, ou la version initiale) ; avec la sauvegarde, tes projets et
  tes sons de LOOM-8 arrivent dans l'émulé.
- Les projets passent dans `Documents/FM1 Mix/Projets` (déplacés une fois, tout seuls).
- **Sortie sur le FM-1** : le son du FM-1 est lu par le pilote de l'app là aussi (l'enregistrement n'est plus
  métallique ni étouffé sur le Pixel), avec un repli sur la capture d'Android si la sortie USB vers le FM-1 se perdait.
  La jauge du master montre le niveau (FM-1 compris).
- Testé sur ordinateur, pas encore sur un vrai FM-1 : le flashage contre le vrai chargeur de mise à jour
  (`tools/ota_check/run.sh`), la sauvegarde et la restauration contre LOOM-8 émulé par l'app
  (`tools/ota_check/run_emu.sh`). Premier essai réel : avec un moyen de secours sous la main.

## v0.28.1 et v0.28.2 : le son du FM-1 propre sur la sortie téléphone, un tempo stable
- **Tempo de l'horloge MIDI** : l'affichage sautait sans cesse, jusqu'à des dizaines de milliers de BPM. Android livre
  le MIDI de l'USB par paquets (plusieurs tops d'horloge à la fois), et le tempo était mesuré entre deux tops. Il est
  maintenant tiré de tous les tops des 4 derniers temps (une régression), et suit un changement de tempo en un temps
  ou deux. Test : `native/src/fx.rs` (`bunched_ticks_give_a_steady_tempo`).
- Pixel 8a sous Android 16 : le son du FM-1 sortait craquant, métallique et étouffé sur le téléphone. Il est de nouveau
  lu par le pilote USB de l'app (détails dans la 0.28 ci-dessous ; réglage : Réglages › Sortie › « Lu par le pilote de
  l'app »). Testé sur le Pixel 8a : propre.
- Les effets : le point d'une piste ne mord plus sur son nom.
- Le son n'attend plus les effets : pendant un changement d'effet, un bloc passe sans effet plutôt qu'en retard.

## v0.28 : motion recording, un effet par piste, bandeau des projets, export
- **Un effet par piste** (page Effets) : une rangée de pistes en haut du pad (TOUT, ÉMU, FM-1, puis chaque boucle) ;
  chacune garde son effet et son type. TOUT agit sur tout le mix (boucles comprises) : l'option « aussi dans TOUT »
  disparaît. FM-1 ne prend un effet que si son son passe par le téléphone.
- **Trois effets à la fois au plus** : un quatrième est refusé avec un message. **Garde-fou du processeur** : si le
  son prend plus de 85 % du temps (ou le téléphone 98 %) pendant 2 s, le dernier effet ajouté s'éteint, avec un
  message, même longtemps après l'avoir ajouté.
- **Motion recording** (gestes enregistrés, calés sur l'horloge ; 1 mesure = 16 pas) :
  - sous le pad, une bande MOTION : REC, la longueur (1, 2, 4 ou 8 mesures), les patterns A B C D, HOLD ;
  - une page MOTION (zone du milieu) : toutes les pistes, leurs quatre patterns (geste dessiné en petit), REC, STOP ;
  - un jeu de 4 patterns par piste ; REC arme, l'enregistrement part à la mesure suivante et rejoue tout de suite ;
    un appui sur un pattern le lance à la mesure suivante ; appui long : jouer, écraser, ajouter par-dessus,
    longueur, copier, effacer ;
  - enregistre le pad, les faders et les EQ du mixeur, le potard et les encodeurs de l'écran ; un doigt ou un fader
    touché reprend la main pendant la lecture ;
  - gardé entre deux lancements (et dans les projets).
- **Bandeau du haut en deux pages** : glisser vers la gauche (ou toucher les points dessous). Page 1 : le bandeau
  habituel. Page 2 : le **nom du projet** (le toucher pour le renommer ; point orange = des changements depuis le
  dernier enregistrement), **Enreg.** (par-dessus le fichier du projet ; la première fois, demande le nom),
  **Ouvrir**, **Exporter**.
- **Exporter** : Complet ou Léger (sans les sons : les boucles reviennent vides avec leurs noms et réglages),
  `.fm1mix` ou `.zip` (s'ouvre partout ; l'app le rouvre aussi), sons compressés sans perte en **FLAC** (environ
  moitié moins lourd), taille estimée et avertissement au-delà de 20 Mo pour un mail ; « Enregistrer sous… » (où on
  veut : dossier, carte SD, Drive) ou « Envoyer… » (mail, WhatsApp, Signal…).
- Projets version 2 : ils gardent aussi l'effet de chaque piste et les motions ; les projets 0.27 s'ouvrent toujours.
- Encodeur FLAC maison (`native/src/flac.rs`), lecture par la bibliothèque claxon (Apache-2.0, voir `NOTICE.md`).
- **Son du FM-1 sur la sortie téléphone** (craquements, son métallique et étouffé, Pixel 8a sous Android 16) : depuis
  Android 16, le Pixel 8a propose le FM-1 en entrée audio, et l'app passait par cette capture d'Android au lieu de son
  propre pilote USB (celui de la 0.7, propre sur ce téléphone). Quand le son sort du téléphone, le FM-1 est de nouveau lu
  par le pilote de l'app (Réglages › Sortie › « Lu par le pilote de l'app », activé par défaut) ; quand il sort sur le
  FM-1, Android garde la main (prendre l'interface audio du FM-1 pourrait lui retirer sa sortie USB).
  Pour la capture d'Android, quand elle sert encore : elle ne passe plus par
  la source « MIC » d'Android (traitée comme une voix sur certains téléphones) mais par UNPROCESSED, sinon
  VOICE_RECOGNITION (plate, sans contrôle de gain ni réduction de bruit), et l'app coupe ce que le téléphone ajouterait
  encore (réduction de bruit, gain automatique, annulation d'écho). La ligne d'état dit la source utilisée. Le son
  n'attend plus les effets : pendant un changement d'effet, un bloc passe sans effet plutôt qu'en retard.

## v0.27 : projets, noms des boucles, mode boucle visible
- **Projets** (Réglages > Projet) : « Enregistrer le projet… » écrit un fichier `.fm1mix` dans Documents/Fm1mix projects
  avec le firmware (son id, et son paquet s'il a été importé), sa mémoire (ce qu'il a sauvé lui-même), ses réglages
  dans l'app (horloge, MIDI, profil, volume, EQ, octave…), le mixeur (FM-1 branché, master, boucles) et les quatre
  boucles avec leurs réglages, leurs noms et leurs sons (le passage joué, en WAV : le projet se suffit à lui-même).
  « Ouvrir un projet… » liste ceux de ce dossier (et « Autre fichier… ») ; à l'ouverture, la mémoire actuelle du
  firmware est gardée en copie dans l'app. Format : un zip (`project.json`, `firmware.fm1s`, `firmware.fwsc`,
  `loop1.wav`…), voir `Project.kt`.
- **Nom des boucles** (option) : dans les réglages d'une boucle, « Nom sur le bouton » (10 caractères) ; vide, le
  bouton garde son numéro.
- **Mode boucle visible** : sur chaque piste, ↻ (en boucle) et 1× (une fois) côte à côte après → ← ↔ ; de même dans
  les réglages (« En boucle ↻ » / « Une seule fois 1× »).

## v0.26 : les boucles cherchent dans Musique/FM1 Mix
- Charger un son dans une boucle ouvre la liste des sons de l'app, dans Musique/FM1 Mix : les enregistrements, puis les
  découpes du découpeur (avec leur dossier), les plus récents d'abord, avec leur durée (plus de 30 s : choix du
  passage). « Autre fichier WAV… » ouvre le sélecteur d'Android directement dans ce dossier.

## v0.25 : choisir le passage d'un fichier long (écran « Passage 1 »)
- **L'écran du passage** (`PassageView.kt`) : tout le fichier en haut avec la fenêtre du passage à glisser ; le passage
  en grand, la grille des mesures depuis son début (au tempo du moment) et les attaques marquées, deux poignées à
  tirer ; début, durée, fin, avec ◀ ▶ (10 ms) ; la longueur en mesures (libre, 1, 2, 4, 8, 16 : grisée au-delà de
  30 s) ; l'aimant au lâcher (aux attaques à 80 ms près, au passage par zéro, aucun) ; « Écouter en boucle » (par la
  tranche BOUCLES) ; OK garde le passage.
- **Quand** : tout seul quand un fichier de plus de 30 s est choisi ; à tout moment par le bouton [ ] de chaque piste
  (et « Passage » dans les réglages de la boucle). Le passage est gardé et rechargé au démarrage.
- **Moteur** (`loops.rs`) : le fichier entier gardé à son débit (10 min au plus), ses crêtes, ses attaques, le zéro le
  plus proche, l'aperçu en boucle, la découpe vers une case ; le rééchantillonnage passe par une table (30 s à 48 kHz :
  0,09 s au lieu de 1,4 s sur le serveur). Les fichiers sont lus en flux (`WavStream.kt`), sans tout garder en mémoire.

## v0.24 : les boucles au mixeur et dans les effets
- **Mixeur** : une tranche BOUCLES fine entre FM-1 et MASTER (maquette « Mixeur 2 » validée) : allumer/couper, fader,
  vumètre, sans EQ de bande ; depuis 0.54.3 chaque boucle a son EQ à 3 bandes dans ses réglages (Son › Égaliseur) et son volume. Aussi dans Réglages > Mixeur.
- **Effets** : l'envoi devient un sélecteur compact TOUT / ÉMU / FM-1 / BOUCLES. BOUCLES n'envoie que les boucles ;
  TOUT reste les deux FM-1, sauf avec le réglage « Aussi dans TOUT (effets) » (Réglages > Mixeur > Boucles).

## v0.23 : le lecteur de boucles (page « Boucles », zone du milieu)
- **Quatre cases**, une piste chacune (maquette B validée) : le bouton (noir vide, contour vert chargée et arrêtée,
  rouge en attente de son départ, vert joue), le nom et la durée, la forme d'onde avec la tête de lecture, les modes
  → ← ↔ 1× (en avant, à l'envers, aller-retour, une seule fois) et le pas de départ. En tête : le tempo (horloge MIDI
  du FM-1, sinon TAP : toucher = TAP) et STOP (tout, tout de suite).
- **Départ calé sur l'horloge** : au prochain temps, mesure, 2 ou 4 mesures (toucher le pas le fait tourner). Avec
  l'horloge du FM-1, le départ est placé là où son son de ce temps passe dans le mix (son retard USB compté). Sans
  horloge et sans rien qui joue, la première boucle part tout de suite et pose la mesure. **Arrêt** au même pas, tout
  de suite ou à la fin du passage (un deuxième toucher : tout de suite).
- **Fichiers** : WAV (ceux de l'app et la plupart des autres), coupés à 30 s, remis à 44,1 kHz stéréo au chargement
  (5,3 Mo par boucle de 30 s) ; les cases et leurs réglages sont gardés et rechargés au démarrage. Appui sur le nom ou
  la forme d'onde : réglages (fichier, lecture, départ, arrêt, volume, vider).
- **Mix** : les boucles sortent au niveau du master, dans l'enregistrement « Le mix » (pas dans « Deux pistes »).
- **Moteur** : `native/src/loops.rs` (lecture à l'échantillon près, fondus de 1,5 ms à l'entrée et 5 ms à l'arrêt,
  rééchantillonnage sinc fenêtré au chargement), tests `cargo test loops` ; il sait aussi partir sur un évènement
  (note MIDI, Start, fin d'une autre case, seuil), non proposé dans l'app pour garder simple.

## v0.22 : envoi d'échantillons vers LOOM-8 gelé
- **Découpeur** : l'envoi des morceaux et des boucles dans la banque de LOOM-8 est gelé (pas encore testé sur un vrai
  FM-1) : rien n'est envoyé au FM-1, pas même la détection ; la partie « Vers le FM-1 » le dit et renvoie à l'export
  WAV (puis à la page Samples du site de LOOM-8). Le code reste : `SampleTargets.SEND_ENABLED` à remettre à `true`
  pour le tester. PANEL MIDI n'est pas concerné.
- **Publication** : les versions peuvent aller dans un dépôt public à part (FM1-Mix), avec leur code source joint,
  pendant que ce dépôt reste privé.

## v0.21 : les 26 effets du brief, avec la convention de jeu live
- **La convention** (`native/src/fx.rs`, profils dans `assets/fx_profiles.json`) : X = quoi (à gauche sombre, lent,
  long ou grave ; à droite brillant, rapide, court ou aigu), Y = combien. Y est une macro : plusieurs paramètres à la
  fois, chacun avec sa plage, sa courbe (lin, exp, pow, steps, scale) et la hauteur d'où il entre en jeu (`from`).
  Mode « coins » pour Cosmos, Reverb rétro et Texture : quatre réglages aux coins, le doigt entre eux (bilinéaire, les
  valeurs discrètes prises au coin le plus proche). Plages bornées, jamais muet en bas. Les divisions de tempo, les
  notes et les formes sont des cases aimantées (hystérésis de 3 %), dessinées et nommées sur le pad ; le sens des axes
  est écrit sur ses bords. Un deuxième doigt sur le pad allume ou éteint HOLD.
- **Les 26 effets**, par type : Filtre (Filtre Moog, Isolateur, Filtre analogique), Delay (Écho, Delay ping-pong,
  Boucle granulaire), Reverb (Hall, Nuage diffus, Cosmos, Reverb rétro, Ressort), Modulation (Phaser, Flanger,
  Ensemble), Distorsion (Overdrive, Waveshaper), Lo-fi, Pitch (Pitch, Tape stop), Granulaire (Texture), Glitch (Beat
  repeat), Résonateur (Résonateur modal, Modulation croisée, Résonateur), Dynamique (Pompe, Compression).
- **Moteurs** : Faust et C++ (`fxengine.cpp`), Airwindows (`airwin.cpp`), Surge (`surge.cpp` : sst-effects,
  sst-filters, sst-waveshapers, et le ressort et l'ensemble de Surge XT), Eurorack (`mi.cpp` : Clouds à 32 kHz, Rings
  à 48 kHz, rééchantillonnés par `resample.h` ; Warps au rythme du téléphone). Sources tierces dans
  `native/fx/third_party` (liste, commits et licences : son `README.md`).
- **Ce qui reste de 0.17-0.20** : le pad dans la zone du milieu sur les deux tiers, type puis nom, send TOUT / ÉMULÉ /
  FM-1, HOLD, tempo du FM-1 ou TAP, traînes qui continuent après le doigt et au changement d'effet.
- **Nouveau type d'effet « listen »** (Boucle granulaire, Texture, Beat repeat) : il entend le son en permanence, pour
  que son tampon soit plein quand le doigt arrive ; doigt posé = gel (Clouds), la sortie s'efface au relâcher.
- **Tests** (`cargo test`) : les 26 se chargent ; chacun, touché au milieu et aux quatre coins, change le son, reste
  fini et borné ; courbes, cases avec hystérésis, coins. `examples/fx_bench.rs` : de 0,1 % (Tape stop) à 5,2 %
  (Ressort) du temps réel sur un cœur de serveur, 8,8 % au pire (un effet joué pendant la traîne du Ressort) ; sur un
  téléphone, compter 2 à 4 fois plus. Tout le C++ compilé aussi pour ARM64 (NEON, via simde).
- Écarts au brief : chemin audio existant gardé (pas d'Oboe) ; le Résonateur « Surge » est fait de trois passe-bande
  sst-filters à la manière du Resonator de Surge, et l'Ensemble reprend le chemin BBD de Surge XT sans ses classes de
  stockage ; la pression du doigt (option du brief, désactivée par défaut) n'est pas faite.

## v0.20.1 : retour en arrière sur le processeur
- 0.20 craquait et saturait plus vite. Retiré : la priorité audio demandée pour le fil du moteur (occupé presque tout
  un cœur, il pouvait passer devant le fil qui donne le son à Android). La session ADPF devient un essai, **coupé par
  défaut** : Réglages > Machine > Aide du processeur (ADPF). La vitesse des potards reste.

## v0.20 : vitesse des potards, session ADPF
- **Réglages > Potards > Vitesse des potards** : ¼×, ½×, 1× ou 2× pour KNOB 1 à 4, ceux de l'écran comme ceux du FM-1
  en PANEL MIDI ; en option SELECT, ALGO et PRESET aussi. Les fractions sont gardées (deux demi-crans font un cran) ;
  gardé pour chaque firmware. Dans le moteur (`engine.rs` `KNOB_SPEED_Q`, test `knob_speed_keeps_what_is_left`).
- **Session ADPF** (`native/src/hint.rs`, sur le modèle de celle de Harbor) : toutes les 10 ms, le fil du moteur dit
  à Android combien de temps a pris le son de ces 10 ms, pour une cible de 6 ms ; Android peut monter l'horloge ou
  le passer sur un gros cœur avant que le son manque. Android 13 et plus (cherché à l'exécution : rien ne change
  avant) ; le fil demande aussi la priorité audio. « | ADPF » dans l'état du moteur (Réglages > Aide > Diagnostic)
  quand la session tourne.

## v0.19 : français ou anglais
- L'app parle **français si le téléphone est en français, anglais sinon**. Sur Android 13 et plus, la langue de FM1 Mix
  se choisit aussi seule dans les réglages du téléphone (Applications > FM1 Mix > Langue), grâce à
  `res/xml/locales_config.xml`.
- Chaque texte est écrit en place dans les deux langues : `tr("Enregistrer", "Record")` (`Lang.kt`). Environ 460 textes :
  menus, aides, messages, enregistreur, mixeur, découpeur, diagnostic ; les noms des effets et de leurs axes aussi.
- Restent tels quels : les noms des boutons du FM-1 (sérigraphiés), les noms de firmwares, le dossier `Découpes`, les
  messages techniques déjà en anglais.

## v0.18 : nouveau bandeau, coupe/allumé au mixeur, noms des notes qui suivent l'octave
- **Bandeau** (`TopBar.kt`) : un bouton ⑂ (le catalogue de firmwares) remplace le nom écrit ; le nom du firmware passe
  en tête de la ligne d'état. Puis le découpeur, REC (le chrono s'affiche dans le bouton), marche/arrêt, et deux
  interrupteurs gauche/droite :
  - **qui joue l'émulé** : le téléphone (icône téléphone) ou le panneau du FM-1 (icône machine, PANEL MIDI) ; grisé
    sans LOOM-8 avec PANEL MIDI branché ;
  - **où sort le son** : le téléphone ou le FM-1, même principe d'icônes.
  Ensuite le voyant MIDI (cerclé d'ambre en PANEL MIDI ; appui long : bascule PANEL), la charge, les réglages. Tout se
  réduit ensemble sur un écran étroit.
- **Mixeur** : le nom de chaque tranche (ÉMULÉ, FM-1, MASTER) est son bouton allumé/coupé ; coupée, la tranche est
  muette et voilée, son volume et son EQ gardés. Retenu (l'émulé par firmware).
- **Clavier** : les noms des notes suivent l'octave. L'app compte OCT - et OCT + (touchés à l'écran, ou sur le FM-1 en
  PANEL MIDI), de -4 à +4, gardé par firmware. Réglages > Clavier : notes **aucune**, **les do** (C4, C5…, par défaut)
  ou **toutes** ; et l'octave à recaler si le firmware en change autrement.
- `TODO.md` : la to-do list (ce qui reste à faire, classé par thème et par priorité).

## v0.17.3 : correctif de compilation
- 0.17.2 ne se compilait pas (`pthread_atfork` introuvable) : le chemin ajouté en 0.17.1 vers le dossier C++ du NDK
  contient aussi `libc.a`, qui passait devant la `libc.so` du téléphone. Chemin retiré : clang trouve `libc++abi`
  tout seul. (Ce même chemin explique sans doute aussi la fermeture de 0.17.1.)

## v0.17.2 : correctif de démarrage
- 0.17 se fermait à l'ouverture : la bibliothèque native était liée avec le runtime C++ dans le mauvais ordre
  (`c++abi` avant le code qui en a besoin), il lui manquait des symboles et Android refusait de la charger. Ordre
  corrigé dans `native/build.rs`, et `-Wl,--no-undefined` : un symbole manquant fait maintenant échouer la
  compilation sur GitHub au lieu de l'app sur le téléphone.
- Si la bibliothèque ne se charge pas, l'app l'écrit à l'écran (avec un bouton pour copier l'erreur) au lieu de se
  fermer. Toute autre fermeture inattendue est gardée et montrée à l'ouverture suivante, à copier.

## v0.17 : moteur d'effets XY (étape 1 du brief : 11 effets)
- **Le pad n'est plus que dans la zone du milieu** (la plus grande) ; le bas garde le clavier et le mixeur.
- **Mise en page** : les deux tiers du haut sont le pad ; le tiers du bas a trois rangées : le **type** (Filtre,
  Delay, Reverb, Modulation, Distorsion, Pitch, Glitch, Dynamique), puis le **nom** de l'effet dans ce type (une
  deuxième touche sur l'effet choisi le retire), puis le **send** : TOUT, ÉMULÉ ou FM-1, HOLD, le tempo et TAP.
- **Effets** (`native/fx`) : Filtre Moog, Écho (temps calés sur le tempo : 1/16 à 1/2), Hall, Nuage diffus, Phaser,
  Flanger, Overdrive, Pitch (demi-tons), Tape stop, Beat repeat (1/4 à 1/64, calé sur la grille), Pompe. Les neuf
  premiers et la Pompe sont écrits en Faust (`native/fx/faust/*.dsp`, code C++ généré dans `native/fx/generated`,
  `tools/fx_regen.sh` le refait) ; Tape stop et Beat repeat en C++ (`fxengine.cpp`).
- **Couche XY** (`native/src/fx.rs`, profils dans `assets/fx_profiles.json`) : chaque axe a sa courbe (linéaire,
  exponentielle, crans, gamme), son lissage, son inversion ; geste au relâché (retour, maintien, action) ; montée
  et descente de l'effet (pas de clic) ; HOLD ; les effets « send » (écho, reverbs) laissent sonner leur traîne
  quand on change d'effet ou qu'on lève le doigt, jusqu'au silence.
- **Tempo** : l'horloge MIDI du FM-1 (LOOM-8) quand elle arrive, sinon un tempo interne réglé avec TAP.
- **Sûreté audio** : traitement par blocs de 64 échantillons, valeurs non finies remises à zéro (l'effet est
  réinitialisé), dénormaux coupés (bit FZ sur ARM64).
- Tests : `cargo test` (chaque effet seul et au pad, sorties finies, traînes, tap tempo) ; `examples/fx_bench.rs`
  (chaque effet coûte moins de 2 % du temps réel sur ordinateur).
- Écarts au brief : le chemin audio existant (Rust, AudioTrack, capture USB) est gardé au lieu d'Oboe ; les effets
  C++ sont liés au Rust par une petite interface C (`fxengine.h`).
- Licences : `NOTICE.md`, `native/fx/generated/README.md`, et l'écran « À propos et licences ».

## v0.16 : démarrage à vide, écran en trois parties, enregistreur, mixeur, pad d'effets
- **Pas de firmware imposé** : au premier lancement, aucun firmware ; le catalogue s'ouvre pour choisir. Ensuite,
  chaque ouverture reprend le dernier firmware lancé. Le catalogue n'a plus de firmware en tête de liste.
- **Bouton marche/arrêt** dessiné (le symbole d'alimentation, `PowerButton`), vert allumé, rouge éteint.
- **Trois parties** (`Zones.kt`) : le bandeau (inchangé), la zone du milieu, la zone du bas. Chacune des deux
  dernières montre une page à la fois ; un glissé qui part du bord gauche ou droit de la zone change de page (le
  milieu reste à l'instrument : touches qui glissent, potards), ou une touche sur les points sous la zone. La page
  choisie est retenue.
  - milieu : l'écran, les encodeurs et les boutons du FM-1 / l'enregistreur / le pad d'effets ;
  - bas : le clavier / le mixeur et EQ / le pad d'effets.
- **Enregistreur** (`RecorderView`) : un chrono, l'onde du mix enregistré qui se dessine pendant l'enregistrement
  (rouge là où ça sature), un gros bouton ; après une prise, « Découper › » l'ouvre dans le découpeur.
- **Mixeur** (`MixerView`) : trois tranches (émulé, FM-1, master), un curseur à glissière chacune (0 à 150 %, double
  tape : 100 %), un vumètre avec un voyant de saturation (rouge 1,5 s), trois potards d'EQ (grave, médium, aigu,
  ±12 dB, double tape : 0) ; sur le master, le travail du limiteur.
- **Pad d'effets** (remplacé en 0.17), à la Kaoss Pad : l'effet joue tant que le doigt est posé (HOLD le
  garde), sa place le règle. Filtre (gauche passe-bas, droite passe-haut, résonance vers le haut), écho (temps de
  40 à 740 ms, répétitions ; sa traîne continue après le doigt), crush (échantillonnage, bits). Sur tout, sur
  l'émulé ou sur le FM-1 (avec la sortie sur le FM-1, l'effet sur le FM-1 ne s'entend que dans l'enregistrement).
  Testés dans `dsp.rs` (fx_tests). Enregistré dans « Le mix ».
- `tools/layout_check` vérifie aussi les deux zones (tout tient, chaque touche et chaque bouton répond).

## v0.15 : chaque firmware revient tel qu'on l'a laissé
- **Sa mémoire** : ce que le firmware enregistre lui-même (sons, presets, réglages, projets : sa flash émulée, comme
  sur un vrai FM-1) a son propre fichier par firmware (`state/<firmware>.fm1s`, seulement les secteurs qu'il a écrits :
  `native/src/state.rs`). Il est écrit une seconde après chaque enregistrement du firmware (`Native.savedIfChanged`),
  pas seulement à l'arrêt : un plantage ou une appli tuée ne perd qu'une seconde au plus. Une nouvelle version du
  même firmware démarre avec, comme un vrai FM-1 garde ses données à une mise à jour (avant, une mise à jour repartait
  de zéro). Catalogue > le firmware > Mémoire : « Effacer sa mémoire ».
- **Ses réglages dans l'appli** : horloge, mode MIDI et profil, volume, balance et EQ de l'émulé, MASTER de l'écran,
  par firmware (`nom@firmware`). Le FM-1 branché, le master et la sortie restent communs.
- Limite : une modification que le firmware n'a pas encore enregistrée (l'astérisque de Chordism) vit dans la RAM
  émulée, qui n'est pas gardée, comme sur un vrai FM-1 éteint. Vérifié : un volume de Chordism enregistré revient
  au redémarrage (`examples/save_check.rs`), `tests/boot.rs` saved_state_comes_back.

## v0.14 : encodeurs corrigés pour de bon, EQ
- **Encodeurs** : le rythme fixe de 0.13 (20 ms par cran, au-delà de 40 en attente jetés) faisait traîner et perdre
  les tours rapides. Maintenant chaque cran est joué dès que possible, un à la fois, 9 ms au moins entre deux (le temps
  qu'un cran met dans l'émulateur : avant, deux crans arrivés ensemble se marchaient dessus) ; aucun n'est jeté.
  `tests/enc_bursts.rs` : 30 crans = 30, lents, réguliers, groupés par USB, plusieurs par message, et un tour rapide
  (30 en 150 ms).
- **EQ** (Réglages > Son > Mixeur et EQ) : trois bandes (grave 150 Hz en plateau, médium 1 kHz en cloche, aigu 6 kHz
  en plateau, ±12 dB) sur chaque FM-1 et sur le master. Ordre : EQ de la source, volume, balance, master, EQ master,
  limiteur. Vaut pour la sortie et « Le mix » enregistré (`dsp.rs` Eq3, `Native.setEq`).

## v0.13 : mixeur (et un rythme d'encodeurs remplacé en 0.14)
- **Encodeurs** : les crans reçus en MIDI (PANEL MIDI en envoie 2 ou 3 par message) étaient rejoués par l'émulateur en
  8 ms chacun ; Chordism, qui accélère les tours rapides, comptait alors 36 à 38 crans pour 30. Ils sont maintenant
  rejoués un par un, 20 ms au moins entre deux (`engine.rs` ENC_PACE_MS ; Chordism les compte juste dès 16 ms) :
  30 crans = 30, vérifié par `native/tests/enc_bursts.rs`. Les encodeurs de l'écran passent par le même chemin.
- **Mixeur** (Réglages > Son > Mixeur) : volume et balance de chaque source (FM-1 émulé, FM-1 branché), master.
  Vaut pour la sortie et l'enregistrement « Le mix » ; « Deux pistes » reste brut (`dsp.rs` `lr`, `Native.setMix`).
- `native/tests/multi.rs` : plusieurs émulateurs en même temps (mesure de charge), `screen_traffic.rs` : débit d'un
  écran recopié.

## v0.12 : les contrôles du FM-1 branché pilotent l'émulé (LOOM-8 PANEL MIDI)
- Avec un FM-1 sous **LOOM-8 forké avec PANEL MIDI** (`loom8-panelmidi-v2.patch`), l'appli le trouve toute seule
  (nom « LOOM-8 » puis réponse à SB_PANEL) : réglages > MIDI > « Contrôles du FM-1 branché » > **Piloter l'émulé**.
  Raccourcis : **appui long sur MIDI** dans la barre du haut, ou **GLO + FX une seconde** sur le FM-1 ; Setup > USB and
  MIDI > PANEL MIDI dans LOOM-8 aussi. La pastille devient « PANEL ».
- Pendant ce temps, le profil `remotefm1-panel` est choisi tout seul (l'ancien réglage MIDI revient après) et les
  **voyants de l'émulé sont renvoyés au FM-1** (SysEx SB_LEDS, 41 niveaux, à chaque changement, 20 fois par seconde au
  plus, et toutes les 500 ms) : ses boutons et touches montrent ce que joue Chordism.
- L'appli rend le panneau à LOOM-8 quand elle passe en arrière-plan ou se ferme. Sans les voyants (appli fermée,
  câble débranché), LOOM-8 n'allume que GLO et FX : le chemin du retour. LOOM-8 continue de jouer et d'envoyer
  son horloge et son audio USB pendant tout ce temps.
- Code : `PanelRemote.kt` (fil à part : demande l'état chaque seconde, envoie les voyants), `LoomLink.post`.

## v0.11 : son plus propre, latence réglable, casque USB
- **Plus de clics sur le son du FM-1 branché** (`native/src/dsp.rs`, `DriftReader`) : l'horloge du FM-1 et celle
  du téléphone ne tournent jamais exactement à la même vitesse. Au lieu de jeter ou de répéter des morceaux, l'appli
  lit le son capté à une vitesse ajustée en continu (interpolation cubique, ±0,3 % au plus, la dérive réelle étant
  de l'ordre de 0,01 %), réglée sur le remplissage de sa réserve ; une réserve vide s'éteint en fondu et repart en
  fondu. Testé : un FM-1 300 ppm trop rapide ou trop lent, son arrivant par paquets USB de 8 ms, pendant une minute :
  aucun manque, aucun saut, vitesse moyenne exacte ; et de bout en bout avec Chordism émulé.
- **Latence basse** (Réglages > Son) : réserves de 20 ms (émulé) et 25 ms (FM-1 branché) au lieu de 50 et 60.
  **Alignement** : retarde l'un des deux FM-1 de 0 à 100 ms pour les remettre ensemble.
- **Limiteur** (-1 dBFS, attaque immédiate, relâchement 100 ms, puis écrêtage doux) sur l'écoute et sur le mix
  enregistré en 16/24 bits (le 32 bits flottant garde tout). La ligne d'état indique quand il travaille.
- **Casque USB-C** : l'appli reconnaît le FM-1 (`Fm1Id.kt` : l'identité 1209:0001 des firmwares de la famille
  Felucca, un nom de FM-1, ou une interface MIDI) et ne le confond plus avec un casque ou un adaptateur USB-C : avec un
  hub USB-C, FM-1 et casque branchés ensemble, le son « sur le téléphone » va au casque (le moins de retard), puis à
  un casque filaire, au Bluetooth LE Audio, au Bluetooth classique, au haut-parleur. Le micro d'un casque USB n'est
  jamais pris pour le son du FM-1.
- La ligne d'état montre la réserve du FM-1 branché (ms) et l'écart des horloges (ppm).

## v0.10 : catalogue de firmwares et nouveaux menus
- **Plus aucun firmware dans l'appli.** Le nom du firmware en haut à gauche (▾) ouvre le catalogue : la liste de
  fm1-emu (tout ce que l'émulateur fait tourner, d'après The Firmware Hub de zvenson, avec la licence de chacun et
  l'horloge minimale mesurée), complétée par le catalogue du Hub quand il est lisible (versions plus récentes,
  SHA-256, genres) et par nos ajouts (Chordism, depuis sa page de publication GitHub). Une copie de la liste est
  livrée pour le premier lancement et hors réseau ; elle est relue au plus une fois par jour (ou sur demande).
- Un firmware se télécharge quand on le choisit, vérifié par SHA-256 quand le Hub en donne un, et reste sur le
  téléphone (« Sur le téléphone », suppression dans sa fiche). Au premier lancement, Chordism se télécharge seul et
  la machine démarre.
- Recherche (nom, auteur, style, licence), filtres, une fiche par firmware (description, licence, horloge, liens :
  code source, page du Hub, installateur sur le FM-1), import d'un .fwsc.
- **Menus refaits** en feuilles qui montent du bas (`Sheet.kt`), comme les réglages d'Android et d'iOS : groupes de
  lignes, chaque ligne montre sa valeur actuelle et ouvre une page ; les choix sont des listes cochées avec ce que fait
  chaque option ; retour par la flèche, le bouton retour du téléphone ou un glissement vers le bas.
- Horloge « Auto » : le minimum mesuré par fm1-emu pour le firmware, avec une marge (moins de travail pour le téléphone).
- Vérifié sur ordinateur (`tools/catalog_check`, 25 points sur la vraie liste de 202 firmwares) : lecture, fusion avec
  le Hub, comparaison de versions, recherche, rafraîchissement d'un jour, liste invalide refusée, téléchargement vérifié,
  mauvaise empreinte refusée, mise à jour et suppression ; tout le Kotlin compile contre Android 35.

## v0.9 : découpe (CHOP de SLOOP) et envoi vers LOOM-8
Bouton ✂ dans la barre du haut (ou « Enregistrer et découper » à l'arrêt d'un enregistrement) :
- ouvre un enregistrement de Musique/FM1 Mix (ou n'importe quel WAV, 5 minutes au plus) ;
- repères par les attaques (sensibilité 1-10), par TAP pendant l'écoute (calés sur l'attaque la plus proche), en
  grille au tempo (1 mesure à 1/16) ou en parts égales ; toucher la forme d'onde écoute un morceau, appui long le
  garde ou l'écarte ;
- export des morceaux gardés ou de la boucle en WAV dans Musique/FM1 Mix/Découpes/<nom>, au format de la source,
  avec en option le niveau commun de SLOOP (le plus fort à 30000, les écarts gardés) ;
- envoi vers le firmware du FM-1 branché quand il prend des échantillons : aujourd'hui **LOOM-8** (une boucle de
  N mesures que son moteur slice joue au tempo, ou les morceaux comme sons), sans effacer sa banque (relue d'abord,
  sauvegardée dans l'appli, « Annuler le dernier envoi » la remet).

Le découpeur travaille sur le son de l'appli (ses WAV) : le langage ou le moteur d'un firmware n'y change rien.
Seul l'envoi d'échantillons dépend du firmware : `SampleTargets.kt` le reconnaît à son nom USB (« LOOM-8 FM-1 »...),
le confirme par une question sans risque (LOOM-8 : SB_PING) avant tout envoi, et propose ce qu'il sait faire ; un
firmware inconnu ou sans protocole ici a l'export WAV. Ajouter un firmware = ajouter une cible dans `SampleTargets.ALL`.

Vérifications (sur ordinateur) :
- `tools/chop_check` : le portage Kotlin contre les fonctions CHOP extraites de l'éditeur de SLOOP, sur son propre
  signal de test : nouveauté, attaques (sensibilités 1-10), calage des TAP, grilles, parts, options, fondus :
  identiques ; et les affirmations des tests de SLOOP ; plus l'app : WAV 24 bits stéréo 44,1 kHz découpé et exporté.
- `tools/loom_check` : `LoomSamples.kt` contre `loom_samples.js` de LOOM-8 : banque, rééchantillonnage, choix de la
  fréquence, trames SysEx (134 479 octets) identiques octet pour octet ; puis ces trames jouées dans le simulateur de
  LOOM-8 (chaque trame acceptée, contrôle final bon, banque relue identique).
- `tools/android_check` : tout le Kotlin de l'appli compile contre Android 35 (doublures AndroidX).

## v0.8 : enregistrement en WAV
Bouton ● dans la barre du haut (le temps s'affiche pendant l'enregistrement). À l'arrêt, une fenêtre propose un nom
(prérempli avec la date) : Enregistrer ou Supprimer. Fichiers dans **Musique/FM1 Mix** (MediaStore : aucune
autorisation de stockage, visibles des applis de musique, de fichiers et des DAW).
Réglages > Enregistrement :
- le mix tel qu'on l'entend (curseurs compris, même quand le son sort sur le FM-1), ou deux pistes séparées
  (« nom - émulé », « nom - FM-1 », chacune telle qu'elle arrive, alignées) ;
- 16 bits, 24 bits ou 32 bits flottant ; 44,1 kHz (natif) ou 48 kHz (rééchantillonné) ; stéréo ou mono.
L'écriture est native (`native/src/recorder.rs`), hors du fil audio. Testé sur ordinateur : en-têtes WAV (PCM et
flottant), mix et pistes, 24 bits et flottant sans saturation, rééchantillonnage 48 kHz (niveau et hauteur), relus
par le module `wave` de Python et par scipy.

## v0.7 : pilote USB intégré pour le son du FM-1
Sur un Pixel 8a (Android 16), le FM-1 apparaît comme sortie audio mais jamais comme entrée : toutes les entrées
du téléphone tournent à 48 kHz, le FM-1 n'envoie que du 44,1 kHz. Quand Android ne propose pas d'entrée USB,
l'appli lit elle-même le FM-1 :
- `UsbAudioIn.kt` trouve l'interface audio qui envoie vers le téléphone, demande l'accès au FM-1 (fenêtre
  d'Android), la prend au pilote d'Android (le MIDI et la sortie restent à Android) et choisit son réglage actif ;
- `native/src/usbin.rs` envoie des requêtes isochrones (usbdevfs, comme libusb), garde les canaux 1-2 (le master,
  aussi sur les 10 canaux de LOOM-8) et les passe au mixeur.
Testé sur ordinateur : lecture des descriptions (Chordism 2 canaux, LOOM-8 10 canaux), conversion des
échantillons, disposition mémoire et numéros d'ioctl du noyau, échec propre sur un descripteur non USB.
Non testé : sur un vrai FM-1 et un vrai téléphone.

## v0.6 : capter le son de LOOM-8
LOOM-8 envoie 10 canaux en USB (master sur 1-2, pistes sur 3-10). L'appli demande d'abord à Android les canaux 1 et 2
par leur numéro (aucun pilote ne les mélange), puis la stéréo, puis tous les canaux de l'appareil, et garde 1-2
(`CaptureFormat.kt`, vérifié par `tools/capture_check`). Un format qu'Android détourne vers le micro du téléphone est
écarté. La capture se rouvre quand le FM-1 est branché après le lancement. La ligne d'état indique le format retenu
et le débit reçu (environ 44 100 Hz attendus) ; « capture impossible (...) » donne la raison de chaque échec.
Le choix de sortie (v0.5) reste en option : il dépend du firmware (LOOM-8 n'a pas de sortie USB, `usb_audio_out = false`).

## v0.5 : choisir où sort le son
Dès qu'un appareil audio USB est branché, Android lui envoie le son des applis ; LOOM-8 (fm1-base) joue ce que le
téléphone lui envoie sur son haut-parleur et son casque, mélangé à son propre son. D'où le son sur le FM-1.
Réglages > « Sortie du son » :
- **Sur le FM-1 (USB)** : le téléphone n'envoie que l'émulé (renvoyer au FM-1 son propre son le ferait jouer deux fois).
- **Sur le téléphone** : casque Bluetooth s'il est connecté, sinon haut-parleur, avec le mix complet. Baisser MASTER
  sur le FM-1 et régler LOOM-8 Setup > USB audio sur « stereo » pour qu'il envoie quand même son son à plein niveau.
Dans les deux cas le téléphone a les deux sons (l'émulé et celui capté en USB) : c'est là que se branchera
l'enregistrement en WAV.

## v0.4 : démonstration prête à l'emploi
- Chordism 0.9 (Charles Vestal, MPL-2.0) est intégré : la machine s'allume toute seule à l'ouverture de l'appli et
  démarre dessus. Le bouton ⏻ de la barre du haut l'éteint ou la rallume ; l'appli s'en souvient.
- Panneau en portrait, qui s'adapte à la taille de l'écran (`PanelLayout.kt`, vérifié sur 8 tailles par
  `tools/layout_check`) : MASTER, SELECT, PRST, ALGO, OCT -/+, écran, KNOB1-4, deux rangées de boutons, clavier
  sur deux étages (F4-G5 en haut, F3-E4 en bas).
- Barre du haut : nom du firmware (toucher pour en changer ou importer un .fwsc), ⏻, voyant MIDI, charge CPU, ⋮ réglages.
- Corrige l'interface cachée sous la barre d'état d'Android 15.
- Clé de signature fixe (`app/debug.keystore`) : les prochaines versions s'installent par-dessus.

## v0.3 : un vrai panneau tactile
L'appli s'affiche en paysage avec le panneau du FM-1 dessiné à l'échelle (écran, 7 encodeurs, potentiomètre MASTER,
14 boutons avec leurs LEDs, 27 touches). On tourne un bouton en le faisant glisser ; la hauteur du doigt sur une
touche donne la vélocité ; un doigt qui glisse sur plusieurs touches les joue à la suite ; plusieurs doigts à la
fois. Le menu (firmware, MIDI, mixage) est derrière le bouton « Menu ». La disposition reprend fm1-emu
(`panel.rs`, MIT, Joakim Eriksson) ; `PanelGeometry.kt` en est le portage, vérifié point par point contre l'original
(`tools/panel_check`, 117 025 points identiques). Le dessin lui-même (PanelView) n'est pas testé sur un appareil.

## v0.2 : le MIDI du téléphone pilote l'émulé
L'appli ne filtre plus le MIDI. Trois modes (choisis dans l'appli, retenus entre deux lancements) :

| Mode | Effet | Pour quoi faire |
| --- | --- | --- |
| Horloge seulement | seuls clock / start / continue / stop atteignent le firmware émulé | FM-1 sous LOOM-8 (ou autre firmware) maître d'horloge |
| Tout vers MIDI IN | chaque message va à l'entrée MIDI de l'émulé tel quel | clavier MIDI classique jouant Chordism |
| Piloter le panneau | un profil (format fm1-map) transforme notes et CC en touches, boutons, encodeurs et MASTER de l'émulé | FM-1 sous RemoteFM1, ou n'importe quel contrôleur |

Profils fournis (`app/src/main/assets/profiles/`, générés par `tools/gen_profiles.py` d'après
RemoteFM1 `docs/PROTOCOL.md`) :
- `remotefm1-panel.json` : le format « événements de panneau » de RemoteFM1 (touches canal 16, boutons canal 15,
  encodeurs CC 16-22 relatifs, MASTER CC 7/39). RemoteFM1 ne l'émet qu'en session hôte, que cette appli n'ouvre pas ;
  en revanche PANEL MIDI (LOOM-8 forké, `loom8-panelmidi-v2.patch`) émet exactement ce format : **c'est le profil
  d'un FM-1 sous LOOM-8 avec PANEL MIDI**, choisi tout seul quand le panneau arrive (voir v0.12).
- `remotefm1-midi-remote-*.json` : le mode autonome « MIDI REMOTE » de RemoteFM1 (GLO + FX sur le FM-1) :
  touches en notes, boutons CC 20-31/85/86, encodeurs CC 102-108, MASTER CC 109. Trois variantes selon le
  réglage KNOBS de la page de réglages (absolu, REL 1/127, REL 65/63). **C'est celui à utiliser avec ce téléphone.**
- `generic-keyboard.json` et `akai-mpk-mini-3.json` (repris de fm1-emu), et « Charger un profil JSON… » pour les tiens.
Le moniteur affiche le nombre de messages reçus et le dernier (hexadécimal), utile pour écrire un profil.

**Un FM-1 polyvalent ?** Oui avec LOOM-8 + PANEL MIDI : le même FM-1 joue LOOM-8 ou pilote l'émulé, au choix
(GLO + FX, ou l'appli), sans réinstaller de firmware.

## Ce qui est vérifié, ce qui ne l'est pas
Vérifié (sur ordinateur, avec Chordism 0.9 : `native/tests/`) : le crate Rust compile ; le firmware démarre,
l'écran se remplit, le son sort, un faux signal « externe » est mixé ; en mode « horloge seulement » une
note ne joue rien ; en mode panneau, une touche joue (profil RemoteFM1 session et profil MIDI REMOTE), un
bouton et un encodeur changent l'écran ; le découpeur de flux MIDI (running status, temps réel, SysEx) est
testé. Les profils suivent la documentation de RemoteFM1, **pas un FM-1 réel** : à confirmer avec le tien.
**Non vérifié** (je n'avais ni SDK ni NDK Android) : la compilation Kotlin/Gradle, les écrans de choix de mode, le JIT et les
performances sur ton téléphone, la capture USB audio, la lecture MIDI, et surtout que LOOM-8 émette
une horloge et que Chordism la suive.

## Construire
1. `git submodule update --init` (ou `git clone https://github.com/joakimeriksson/fm1-emu third_party/fm1-emu`)
2. Rust stable récent (>= 1.88 ; testé en 1.97), NDK Android, `cargo install cargo-ndk`
3. `./build-native.sh` puis ouvrir le dossier dans Android Studio et lancer `app`
   (versions AGP/Kotlin de `build.gradle.kts` à ajuster si besoin).
4. Test moteur seul : `cd native && FM1_TEST_FWSC=chordism-0.9.fwsc cargo test --release -- --nocapture`

## Obtenir un APK sans installer Android Studio
Le dépôt contient `.github/workflows/build-apk.yml` : crée un dépôt GitHub (gratuit), envoie-y ce dossier, puis
onglet Actions > « Build APK » > Run workflow ; télécharge `fm1mix-debug-apk` (app-debug.apk) et installe-le sur le
téléphone (autoriser les sources inconnues). Non testé : si le build échoue, le journal de l'étape en rouge dit pourquoi.

## Essai sur le téléphone
1. Brancher le FM-1 (LOOM-8) en USB-C, accorder l'accès micro (nécessaire à la capture USB).
2. « Firmware… » : choisir `chordism-0.9.fwsc`. Le statut doit afficher le facteur temps réel, des
   sous-alimentations à 0, et « capture from … » si le FM-1 est vu comme entrée audio.
3. Lancer le séquenceur de LOOM-8 : le moniteur doit passer à « horloge reçue ». Sinon, LOOM-8 n'émet
   pas d'horloge (ou Android ne l'expose pas) : voir son manuel, section MIDI.
4. Régler les deux curseurs de mixage ; les niveaux s'affichent sous l'écran.

## Limites connues
- Un seul firmware émulé ; le moteur s'arrête quand l'appli quitte l'écran (pas de service d'arrière-plan).
- Dérive entre horloges : l'entrée USB est ramenée à 30-120 ms en jetant des échantillons (grossier,
  des clics sont possibles). Un rééchantillonnage adaptatif serait la suite.
- Le mixage reste dans l'appli : rien n'est enregistré (l'enregistrement WAV de la sortie mixée est à ajouter).
- Panneau minimal (boutons Android), pas de reproduction du visuel de la façade.
- Le mode MIDI s'applique à tous les appareils MIDI branchés (pas de réglage par appareil), et il n'y a pas
  encore d'apprentissage MIDI (fm1-map le permet : à exposer). Si ton FM-1 envoie ses boutons sur d'autres
  canaux ou CC que ceux de la doc, édite le profil JSON.
- RemoteFM1 évolue vite (les versions 0.2.x et 0.3.x diffèrent) : relis `docs/PROTOCOL.md` de ta version.

## v0.51 — Réglages remaniés
- Racine courte, par groupes : Firmwares (émulé, FM-1) · Projets · Son (Sortie, Mixeur et EQ, Enregistreur) · Jeu (Contrôleurs MIDI, Sources et tempo, Gestes) · Performance (Ma session) · Plus loin (Avancé, À propos).
- « Ma session » fusionne les profils de session et « Mon interface » : 3 sessions types + 3 à toi, et la disposition de l'écran (bandeau, première touche des pads, panneau de faders). Les anciens profils sont convertis une fois en compositions (dans la limite de trois).
- « Sortie » reçoit l'alignement et le limiteur ; « Enregistreur » réunit contenu et format ; « Avancé » : vitesse de l'émulateur (ex-« Horloge »), aide du processeur, puce flash, Mesurer, diagnostic USB.
- Pastilles : « ↻ redémarre l'émulé » (vitesse, ADPF, puce flash ; tempo : peut redémarrer) et « à la prochaine ouverture » (bandeau, panneau de faders). Sans pastille : tout de suite.

## v0.51.1 — LOOM8-Remote et Skiff-Remote dans le catalogue
- Les deux forks (PANEL MIDI) sont connus d'office : ils apparaissent dans « Firmware de l'émulé » et se téléchargent comme les autres.
- À chaque rafraîchissement de la liste, l'app lit la **dernière release GitHub** de chacun (`releases/latest`) et prend le paquet `loom-<version>.fwsc` / `skiff-<version>.fwsc` (avec son SHA-256 quand GitHub le donne). Hors ligne ou avant la première lecture : la release connue à la fabrication de l'app (LOOM8-Remote 0.18.2-pm1, Skiff-Remote 2.7.1-pm1).
- Une nouvelle release d'un des forks n'oblige donc pas à republier l'app ; le zip de l'app est redéposé quand l'app elle-même change (dont la version de secours).

## v0.52 — Menus firmware rangés
- Racine : « Firmware de l'émulé » (avec « n mises à jour disponibles ») et « Flasher le FM-1 » (valeur : ce que la dernière recherche a lu sur le FM-1 branché, « — » avant la première).
- Le choix du flashage reprend la liste du catalogue : recherche (touche loupe du clavier), filtres Tous / Sur le téléphone / À mettre à jour / genres, « Mes fichiers », « Sauvegardes », « Firmware M-VAVE d'origine… » (vérifié par son empreinte) et « Ajouter un fichier… ».
- Un seul mot : « Mes fichiers » (catalogue, flashage, banque). La banque : Téléchargés · Mes fichiers · Sauvegardes · Historique. Depuis la banque, un fichier se lance dans l'émulé (il revient dans la liste du téléphone) ou se flashe.
- Secours : « Reprendre une installation coupée » une seule fois.
- Pastille « ↻ redémarre l'émulé » sur Lancer, Installer et lancer, Mettre à jour.

## v0.52.1 — Pastilles sur d'autres pages
- Nouvelle pastille « au prochain enregistrement » : contenu et format de l'enregistreur (elle remplace la note « Vaut pour le prochain enregistrement »).
- « ↻ peut redémarrer l'émulé » sur « Qui donne le tempo » : sur le choix qui change l'USB de l'émulé (en y entrant ou en en sortant).
- « ↻ redémarre l'émulé » sur les choix de la vitesse de l'émulateur, sur l'horloge d'une composition et sur « Charger cette interface » quand la vitesse change.
- Ma session : les fonctions qui ont une page portent « la page : à la prochaine ouverture ».
- Pas encore relues réglage par réglage : les pages Sources, boucles, MIDI, mixeur (voir TODO).

## v0.52.2 — Shrub (Xfer Records) : profils de faders
- Trois profils de faders d'après l'annexe C du guide de SHRUB (shrub.audio/guide, Steve Duda, Xfer Inc.) : « Shrub - filtre et enveloppes », « Shrub - oscillateurs », « Shrub - macros et effets ». Canal 1 supposé (le guide donne OMNI ou 1 à 16) ; les retours à l'origine sont à 0.
- Rappel : Shrub est un firmware propriétaire (copyright 2026 Xfer Inc., sans source ni conditions de redistribution publiées) : il n'est pas dans le catalogue de l'app ; seuls ses numéros de CC (des faits publiés dans son guide) sont repris.

## v0.56.0

Reprise des fichiers d'une ancienne installation à la première ouverture, rappel avant désinstallation (Réglages › Mes fichiers) et gestionnaire de fichiers audio (icône « Fichiers » sous le Découpeur).

## v0.57.0

Ordre des panneaux en carrousel et choix de la manière de changer de panneau (Ma session › Panneaux).

## v0.57.1

Ordre aussi pour les panneaux du bas (clavier, pads, mixeur, faders).

## v0.57.2

Sortie vers le FM-1 : priorité audio, tampon adaptatif, coupures dans Mesurer ; audit des sorties audio (docs/AUDIT-sorties-audio.md).

## v0.57.3

Départ « après une autre boucle » : demi-lectures (1,5 ; 2,5…) avec les mêmes deux curseurs.
