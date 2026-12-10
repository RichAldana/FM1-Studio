# Tests à faire sur l'appareil

Ce qui a été livré sans avoir été essayé sur un téléphone ou sur un vrai FM-1. Le code compile et les tests
automatiques passent, mais seul l'essai en vrai dit si c'est bon. Coche une case quand c'est vérifié, et note ce qui
ne va pas juste en dessous (ou dis-le-moi).

Classé **par priorité** (dernier classement : 0.52.0). Chaque ligne porte la version qui l'a apportée (`0.30`…).
Légende : **[téléphone]** = l'app seule suffit ; **[FM-1]** = il faut le vrai FM-1 branché ; **[téléphone + clavier]** ou
**[téléphone + contrôleur]** = un clavier ou un contrôleur MIDI.

## ⚠️ EN PREMIER — 0.64.0 (moteur fm1-emu mis à jour, profil du moteur)
- [ ] `0.64.0` **[téléphone]** L'app s'ouvre et les firmwares démarrent (moteur fm1-emu du 1er décembre). Si l'app se ferme aussitôt : le dire, on revient à l'ancien moteur.
- [ ] `0.64.0` **[téléphone]** Écoute : Shrub, ZEN et un firmware habituel sonnent comme avant.
- [ ] `0.64.0` **[téléphone]** Shrub à 120, 150 et 180 MHz (même jeu, « Auto adaptatif » coupé) : Réglages › Machine › Mesurer 10 s. Copier les trois rapports entiers (lignes Vitesse, Attente sautée, Son du firmware non rempli, section « Profil du moteur »).
- [ ] `0.64.0` **[téléphone]** Les mêmes trois mesures avec l'ADPF activé (Réglages › Machine).
- [ ] `0.64.0` **[téléphone]** Shrub à 120 MHz pendant 10 min : décroche-t-il avec la chauffe ?
- [ ] `0.64.0` **[téléphone]** Facultatif : Shrub dans Harbor à 120 MHz (même jeu), pour comparer les deux apps.
- [ ] `0.66.1` **[téléphone]** Shrub avec ton son lourd, 120 MHz : « Mesurer 10 s » → copier le rapport entier : la nouvelle section « Où est le fil de l'émulateur » (code compilé / boucle du moteur, cœur 0 et cœur 1) dit où le téléphone dépense son temps. À faire une fois avec « Cœur 1 accéléré » coupé.
- [ ] `0.66.0` **[téléphone]** Vitesse de l'émulateur : 100, 80, 60 MHz apparaissent ; Shrub avec ton son lourd : « Mesurer 10 s », ligne Vitesse ≥ 1,00× ? le son du firmware est-il intact (pas de saut) ? Noter la plus basse fréquence qui tient.
- [ ] `0.66.0` **[téléphone]** Appui long sur MASTER : le sélecteur de vitesse des potards apparaît 1 cm plus à droite, le doigt ne le cache plus.
- [ ] `0.66.0` **[téléphone]** Mixeur et EQ : plus de colonne RADIO, même si la radio web est activée.
- [ ] `0.65.0` **[téléphone]** Réglages › Machine › « Cœur 1 accéléré (bêta) » : Shrub à 120 puis 180 MHz, Mesurer 10 s avec l'option coupée puis activée (même jeu). Comparer « Vitesse » et « Profil du moteur » (instructions par entrée du cœur 1). Écouter : aucune différence de son attendue.

| Priorité | Ce que c'est | Pourquoi |
|---|---|---|
| **P1** | Ce qui débloque la suite : les rapports de mesure, le son et la latence (0.48 à 0.50) | ils décident du deuxième émulateur et disent si le travail sur la latence a servi |
| **P2** | Ce qui peut être cassé ou dangereux : FM-1 réel, flasheur, crépitements, licences, menus remaniés (0.50.1 à 0.52) | un défaut ici gêne tout le reste |
| **P3** | Les nouveautés du jeu en séance : enregistrement, boucles, horloge, effets, chaîne, faders, claviers, pads | c'est ce que tu utilises le plus |
| **P4** | Confort et vérifications rapides (une minute chacune) | à cocher quand tu passes |

---

# P1 : à envoyer d'abord (les rapports de mesure)

Ils servent à vérifier que les limites communes du test de faisabilité (en direct depuis 0.40) collent à ton téléphone, et à décider du deuxième émulateur.
Réglages › Machine › Mesurer le coût des fonctions, puis « Copier le rapport » et me le coller.

## Les rapports à m'envoyer

- [ ] **Rapport 1** : la machine seule (un firmware qui tourne, rien d'autre).
- [ ] **Rapport 2** : en jouant comme d'habitude (deux ou trois effets, des boucles, un enregistrement).
- [ ] **Rapport 3** : la même chose qu'au rapport 1, avec une autre horloge de l'émulateur (Réglages › Machine ›
      Horloge), si tu peux.
- [ ] **Banc d'essai des effets** : « Lancer le banc d'essai », puis le rapport copié (il contient la liste).
- [ ] **Numéro de série du FM-1** : Réglages › Sources et set-up, le FM-1 branché affiche-t-il un numéro de série ?
- [ ] Le **verdict** du test de faisabilité (0.38) après le démarrage d'un firmware : vert, orange ou rouge, et si tu
      entends des craquements quand même.
- [ ] `0.36` **[téléphone]** En Bluetooth puis en filaire : noter la latence de sortie donnée par le rapport.

## La mesure (0.36)

- [ ] `0.36` **[téléphone]** Réglages › Machine › Mesurer le coût des fonctions › « Mesurer pendant 10 s », machine allumée,
      **sans rien d'autre** : le rapport s'affiche (émulateur, fil audio, latences). « Copier le rapport » et me
      l'envoyer.
- [ ] `0.36` **[téléphone]** Même chose **en jouant comme d'habitude** (deux ou trois effets, des boucles, un
      enregistrement) : me l'envoyer aussi.
- [ ] `0.36` **[téléphone]** Même chose avec l'horloge de l'émulateur plus haute ou plus basse (Réglages › Machine ›
      Horloge), si tu peux : l'émulateur doit coûter plus ou moins.
- [ ] `0.36` **[téléphone]** « Lancer le banc d'essai » : la liste des effets, du plus cher au moins cher, en quelques
      secondes ; le son continue pendant ce temps (peut-être un craquement).
- [ ] `0.36` **[téléphone]** La mesure ne change rien au son quand on ne s'en sert pas (pas de craquement nouveau).

## Le test de faisabilité (0.38)

- [ ] `0.40` **[téléphone]** Jouer 10 minutes comme d'habitude : le verdict ne clignote pas ; s'il passe orange ou rouge, le message dit pourquoi et conseille une horloge.
- [ ] `0.40` **[téléphone]** Réglages › Machine › Mesurer : « Charge en ce moment » (émulateur, fil audio, coupures de la dernière minute), « Cette session (en direct) » et « Horloge conseillée » s'affichent et bougent. **M'envoyer ces lignes.**
- [ ] `0.40` **[téléphone]** Suivre l'horloge conseillée quand elle est plus basse que la tienne : le son craque-t-il moins ? Dire si le conseil colle à ce que tu entends.
- [ ] `0.40` **[téléphone]** Laisser le téléphone chauffer (charge, soleil, longue séance) : un message « le téléphone approche de sa limite de chaleur » apparaît-il avant que le son ne craque ?
- [ ] `0.38` **[téléphone]** Démarrer un firmware : environ 7 s après, un message « Session VERT / ORANGE / ROUGE » s'affiche
      sous la barre, avec ses raisons. **Me dire le verdict** et s'il colle à ce que tu entends.
- [ ] `0.38` **[téléphone]** Monter l'horloge de l'émulateur au maximum (240 MHz), redémarrer : le verdict change-t-il ?
- [ ] `0.38` **[téléphone]** Après un premier démarrage, choisir un autre firmware avec une horloge haute : si l'estimation est
      orange ou rouge, une fenêtre demande ; « Charger quand même » et « Annuler » marchent.
- [ ] `0.38` **[téléphone]** Un firmware estimé vert se charge sans question.
- [ ] `0.38` **[téléphone]** Réglages › Machine › Mesurer : « Cette session », « Avec un deuxième émulateur (estimation) »
      et « Cœurs rapides » s'affichent. **M'envoyer ces trois lignes.**
- [ ] `0.38` **[téléphone]** « Surveiller en direct » (ex « Tester à chaque démarrage ») décoché : plus de message ni de question.
- [ ] `0.38` **[téléphone]** Le test ne fait pas craquer le son au démarrage.

## Numéro de série du FM-1 et set-up (0.37)

- [ ] `0.37` **[FM-1]** Réglages › Sources et set-up, le FM-1 branché : il apparaît avec son nom (celui de son firmware), son
      identifiant USB et « branché ». **Me dire s'il affiche un numéro de série** : c'est ce qui permettra de
      distinguer plusieurs FM-1.
- [ ] `0.37` **[FM-1]** Changer de firmware sur le FM-1, rebrancher : le nom se met à jour.
- [ ] `0.37` **[téléphone]** Les rôles affichés suivent les réglages (Tempo, Sortie).
- [ ] `0.37` **[téléphone]** « Enregistrer le set-up… » : un fichier `.fm1setup` dans Documents/FM1 Mix/Set-ups ;
      « Charger un set-up… » le retrouve et remet ses rôles.
- [ ] `0.37` **[téléphone]** Enregistrer un projet avec « Sortie sur le téléphone », changer la sortie, rouvrir le projet :
      la sortie du projet revient. Même chose pour « Qui donne le tempo ».
- [ ] `0.37` **[FM-1]** Ouvrir un projet fait avec un autre firmware sur le FM-1 : un message le dit.
- [ ] `0.37` **[téléphone]** Un ancien projet (avant 0.37) s'ouvre comme avant.
- [ ] `0.37` **[téléphone]** Rien ne change dans l'usage habituel (son, mixeur, effets).

## Audit son et latence (29 novembre)
- [ ] **[téléphone]** Réglages › Machine › Mesurer, rapport envoyé pour chaque cas (voir `docs/AUDIT-son-latence.md` §4.3) : haut-parleur en latence normale ; haut-parleur en latence basse ; casque filaire en latence basse ; sortie vers le FM-1 en latence basse ; casque Bluetooth si tu en as un. Noter les craquements entendus pendant chaque mesure.
- [ ] **[téléphone]** Écouter l'Overdrive et le Waveshaper au maximum sur des aigus (charleston, lead) : le grain « numérique » te plaît-il ou faut-il le lisser ?

## Son plus propre (0.48)
- [ ] `0.48` **[FM-1]** Le FM-1 branché s'entend toujours, sans craquement, en sortie téléphone **et** en sortie vers le FM-1 (rien n'a changé dans la façon de le lire, seulement le calcul derrière). Écouter les aigus (charleston, cymbales) : plus nets qu'avant ?
- [ ] `0.48` **[FM-1]** Laisser jouer 10 minutes avec le FM-1 branché : pas de coupure, pas de dérive entre les deux machines.
- [ ] `0.48` **[téléphone]** Radio web : une station en 48 kHz (la plupart des AAC) et une en 44,1 kHz (souvent les MP3) jouent à la bonne hauteur et à la bonne vitesse, sans craquement.
- [ ] `0.48` **[téléphone]** Enregistrer en 48 kHz : le fichier a la bonne hauteur et la bonne durée.
- [ ] `0.48` **[téléphone]** Après des craquements (par exemple avec la latence basse et beaucoup d'effets), revenir au calme : dans Mesurer, la « File du son émulé » redescend vers sa valeur d'origine en quelques minutes.

## Moins de latence (0.49)
- [ ] `0.49` **[FM-1]** **D'abord** : sortie vers le FM-1 : le son sort bien du FM-1 (rien n'a changé de ce côté, mais à vérifier en premier). Puis sortie téléphone : le son sort du haut-parleur.
- [ ] `0.49` **[téléphone]** Réglages › Machine › Mesurer, sortie téléphone : le rapport dit « AAudio 48.0 kHz · MMAP » (ou « partagé ») et la latence de sortie. Me l'envoyer, en latence normale et basse. S'il dit « AudioTrack 44,1 kHz (raison) », m'envoyer la raison.
- [ ] `0.49` **[téléphone]** Brancher puis débrancher un casque filaire, connecter puis couper le Bluetooth pendant que ça joue : le son passe à la bonne sortie à chaque fois, sans rester muet.
- [ ] `0.49` **[FM-1]** FM-1 branché, sortie téléphone : 10 minutes sans craquement. Dans Mesurer, « files apprises » donne deux valeurs (après une quinzaine de secondes) : me les envoyer.
- [ ] `0.49` **[FM-1]** L'alignement des deux FM-1 a sans doute changé (les files sont plus courtes) : le refaire dans Réglages, et me dire la nouvelle valeur.
- [ ] `0.49` **[téléphone + clavier]** Jouer au clavier sur l'émulé : le retard entre l'appui et le son se sent-il moins, sur le téléphone et sur le FM-1 ?
- [ ] `0.49` **[téléphone]** Avec beaucoup d'effets et la latence basse : s'il craque, ça doit se calmer tout seul en quelques coupures (la file reprend de la marge). Dire si ça craque souvent.

## Mon interface (0.50)
- [ ] `0.50` **[téléphone]** Réglages › Mon interface › Composer : les trois choix types s'ouvrent, chaque case change l'estimation (retard, charge, verdict) sans charger quoi que ce soit.
- [ ] `0.50` **[téléphone]** Charger « Jeu minimal » : les effets, boucles, Motion, radio et l'enregistreur s'arrêtent tout de suite (le bouton ● disparaît, la radio se coupe) ; après avoir fermé puis rouvert l'app, leurs pages ne sont plus là et le clavier, le mixeur, l'émulé jouent comme avant.
- [ ] `0.50` **[téléphone]** Revenir à « Toutes les fonctions » : les pages reviennent à la prochaine ouverture, et les effets et les boucles rejouent.
- [ ] `0.50` **[téléphone]** Enregistrer une composition à soi, la recharger, la renommer, la supprimer ; essayer d'en faire une quatrième (refusé).
- [ ] `0.50` **[téléphone]** Pendant un enregistrement, charger une composition sans enregistreur : l'enregistrement s'arrête et son nom est demandé.
- [ ] `0.50` **[téléphone]** **La mesure qui compte** : Mesurer avec « Toutes les fonctions », puis avec « Jeu minimal », dans la même situation (même firmware, même sortie, avec les mêmes effets et boucles en route pour le premier). M'envoyer les deux rapports : la part du fil audio, de l'émulateur et les « files apprises » diront le gain réel.
- [ ] `0.50` **[téléphone]** Les chiffres de charge de l'écran (« jusqu'à X % d'un cœur ») sont-ils du bon ordre de grandeur à côté du rapport de Mesurer ?

---

# P2 : ce qui peut être cassé ou dangereux

## Sur le vrai FM-1, en attente depuis longtemps

- [ ] `ancien` **[FM-1]** Skiff-Remote 2.7.1-pm1 : la compilation sur GitHub, PANEL MIDI, **USB PLAY**.
- [ ] `ancien` **[FM-1]** 0.29 et 0.29.1 : crépitement (Horloge Auto, ADPF), MASTER du FM-1, horloge, LEDs.
- [ ] `ancien` **[FM-1]** Flasheur de firmware sur un vrai FM-1 (avec « Sauvegarder d'abord » coché).
- [ ] `ancien` Licences : le code MPL-2.0 dans un projet GPL-3.0 (Skiff-Remote, `Fm1Ota.kt`, m-bootloader), à faire
      *(Skiff-Remote : à refaire après la mise à jour du fork, voir TODO.md « Reprendre le fork de Skiff ».)*
- [ ] `ancien` Licences : le code MPL-2.0 dans un projet GPL-3.0 (Skiff-Remote, `Fm1Ota.kt`, m-bootloader), à faire
      confirmer par une personne avant de diffuser largement.

## LOOM8-Remote : protocole commun (0.40, firmware)

À faire avec le zip `loom8-remote-maj.zip` (fichiers `app/panelmidi.c`, `app/samples.c`, `tests/scenarios/panelmidi.xy` à copier dans ton dépôt LOOM8-Remote, puis lancer la publication de ton firmware).

- [ ] `0.40` **[FM-1]** La compilation GitHub passe, y compris `tests/run_tests.sh` (le scénario 6 n'a pas pu être lancé ici). **Si le test échoue, dis-le-moi avec le message** : c'est probablement le dispatch des SysEx de `base` que je n'ai pas pu lire.
- [ ] `0.40` **[FM-1]** Installer ce firmware : l'app le reconnaît (Réglages › MIDI), « Piloter l'émulé » marche comme avant (touches, boutons, potards, MASTER, voyants).
- [ ] `0.40` **[FM-1]** Allumer ou éteindre PANEL MIDI par GLO + FX ou le menu du FM-1 : l'app le voit tout de suite (état poussé), sans attendre.
- [ ] `0.40` **[FM-1]** Un ancien LOOM-8 (0.18.2-pm1) marche toujours avec l'app (rien de changé de ce côté).

## Le FM-1 branché : potards, horloge, panneau

- [ ] `0.29.4` **[téléphone]** Potards de l'écran : plus de sauts de valeur en tournant lentement.
- [ ] `0.29.4` **[FM-1]** Potards du FM-1 en PANEL MIDI : plus de sauts.
- [ ] `0.29.4` **[FM-1]** Un tour rapide reste rapide (pas de retard qui s'accumule).
- [ ] `0.29.4` **[téléphone]** Réglages › Potards : « Aussi SELECT, ALGO et PRESET » est coché d'office.
- [ ] `0.29.4` Noter le firmware utilisé pour chaque essai, et ceux qui sautent encore.
- [ ] `0.31.0` **[FM-1]** « Le FM-1 branché suit » : le FM-1 branché démarre, s'arrête et joue au tempo de l'émulé, calé à
      l'oreille sur l'émulé (sinon : de combien il est en avance ou en retard).
- [ ] `0.31.0` **[FM-1]** Avec le prêt du panneau (PANEL MIDI) en même temps : les deux marchent ensemble.
- [ ] `0.31.0` **[FM-1]** « Le FM-1 branché » en master : comme avant.
- [ ] `0.31.0` **[FM-1]** L'émulé en master, une boucle sur « Le FM-1 branché » : elle suit le tempo et le Start du FM-1, les
- [ ] `0.31.1` **[FM-1]** Passer de l'un à l'autre (app, émulé, FM-1 branché) en cours de jeu : pas de blocage, les boucles
      reprennent la bonne horloge.
- [ ] `0.31.1` **[FM-1]** « Il suit l'horloge choisie » : le FM-1 branché suit l'app, puis l'émulé quand on change.
- [ ] `0.34` **[FM-1]** Un FM-1 branché n'est pas pris pour un clavier (pas de message de reconnaissance).

## Firmwares apportés (0.50.1)
- [ ] `0.50.1` **[téléphone]** Importer un `.fwsc` de l'extérieur pour l'émulé : il tourne, puis dans la liste des firmwares il apparaît sous « Sur le téléphone » (et « Tous »), avec « Lancer » ; sa page propose de le lancer, de le flasher, de le retirer.
- [ ] `0.50.1` **[FM-1]** Flasher le FM-1 › « Ajouter un fichier… » : après le flashage, ce fichier est dans « Mes fichiers » (étape 1), dans la liste des firmwares, et dans la banque › Mes fichiers.
- [ ] `0.50.1` **[téléphone]** Importer deux fois le même fichier : une seule entrée. Deux fichiers différents du même nom : le second prend un suffixe « -2 ».

## Réglages remaniés (0.51)
- [ ] `0.51` **[téléphone]** La racine des Réglages tient presque en un écran (Firmwares, Projets, Son, Jeu, Performance, Plus loin) ; chaque ligne ouvre la bonne page : Projets (enregistrer, sous un autre nom, ouvrir, exporter), Enregistreur (contenu et format ensemble), Contrôleurs MIDI, Sources et tempo (avec la radio web), Gestes (notes, potards, retour des effets), Avancé, À propos.
- [ ] `0.51` **[téléphone]** Ma session : charger une session type, composer, enregistrer, renommer, supprimer ; **un ancien profil de session (0.44) apparaît dans « Mes compositions »** (trois au plus), sans doublon si tu rouvres les Réglages.
- [ ] `0.51` **[téléphone]** Ma session › Disposition de l'écran : bandeau (piano, pads, les deux), première touche des pads, panneau de faders. La pastille « à la prochaine ouverture » est là ; après avoir fermé puis rouvert l'app, le changement est fait.
- [ ] `0.51` **[téléphone]** Avancé : vitesse de l'émulateur (ex-« Horloge »), aide du processeur, puce flash : chacun redémarre l'émulé (pastille « ↻ redémarre l'émulé »). Qui donne le tempo : « peut redémarrer ».
- [ ] `0.51` **[téléphone]** Sortie : l'alignement des deux FM-1 et le limiteur y sont, et agissent tout de suite. La latence basse n'est plus dans Son : elle est dans Ma session (par composition).
- [ ] `0.51` **[téléphone]** Contrôleurs MIDI : le mode MIDI, les profils, l'apprentissage d'un clavier, les profils de faders et « Les boucles suivent Start/Stop » marchent comme avant (le bandeau et le panneau de faders n'y sont plus).
- [ ] `0.51` **[téléphone]** Une fonction retirée dans Ma session (par exemple la radio, les effets) : sa ligne disparaît de Sources et tempo, de Gestes.

## LOOM8-Remote et Skiff-Remote dans le catalogue (0.51.1)
- [ ] `0.51.1` **[téléphone]** Réglages › Firmware de l'émulé : LOOM8-Remote et Skiff-Remote sont dans la liste ; les télécharger, les lancer sur l'émulé.
- [ ] `0.51.1` **[téléphone]** « Mettre à jour la liste » : la version affichée est celle de la **dernière release GitHub**. **Les noms attendus (`loom-<version>.fwsc`, `skiff-<version>.fwsc`) viennent des fichiers `release.yml` de tes dépôts, pas d'une vraie release. Si un des deux reste sur 0.18.2-pm1 / 2.7.1-pm1 après une mise à jour réussie, me donner le nom exact du paquet.** Pour publier une release : `docs/PUBLIER-UN-FIRMWARE.md`.
- [ ] `0.51.1` **[téléphone]** Hors ligne (mode avion) : les deux restent listés avec la version de secours.
- [ ] `0.51.1` **[téléphone]** La page de chacun : licence, lien du code source, empreinte (« SHA-256 du Hub » ou « aucune empreinte publiée » : GitHub peut ne pas la donner).
- [ ] `0.51.1` **[FM-1]** Skiff-Remote : le fork est à reprendre (TODO.md) ; le firmware peut ne pas démarrer tant que ce n'est pas fait.

## Menus firmware rangés (0.52)
- [ ] `0.52` **[téléphone]** Réglages › Firmwares : « n mises à jour disponibles » sous Firmware de l'émulé quand un firmware gardé a une version plus récente ; filtre « À mettre à jour » dans la liste.
- [ ] `0.52` **[téléphone]** Pastille « ↻ redémarre l'émulé » sur Lancer, Installer et lancer, Mettre à jour (page du firmware et page de tes fichiers).
- [ ] `0.52` **[FM-1]** Réglages › Flasher le FM-1 : la valeur à droite dit « — » avant la première recherche, puis ce que le FM-1 branché affiche (ou « aucun FM-1 »).
- [ ] `0.52` **[FM-1]** Flasher un firmware : recherche (touche loupe du clavier : la page se reconstruit), filtres, choisir un firmware du catalogue, un fichier de « Mes fichiers », le **M-VAVE d'origine** (un fichier qui n'est pas d'origine est refusé), « Ajouter un fichier… » ; « Continuer » en haut et en bas.
- [ ] `0.52` **[téléphone]** Banque › Mes fichiers : un fichier s'ouvre sur « Lancer dans l'émulé » (il revient dans la liste du téléphone) et « Flasher sur le FM-1… ». À essayer **après avoir réinstallé l'app**.
- [ ] `0.52` **[FM-1]** Banque : Téléchargés · Mes fichiers · Sauvegardes · Historique ; Secours : « Reprendre une installation coupée » une seule fois (quand le FM-1 attend en mode mise à jour, elle est dans l'état du FM-1, pas dans Secours).

---

# P3 : les nouveautés du jeu en séance

## Enregistrement armé (0.30)

- [ ] `0.30` **[téléphone]** Tout à l'arrêt : le ● arme (le bouton montre « … » en ambre), puis l'enregistrement part à la
      première note jouée.
- [ ] `0.30` **[téléphone]** Une boucle qui joue : il part pile au début de la mesure suivante.
- [ ] `0.30` **[FM-1]** Le FM-1 qui joue (horloge MIDI) : il part pile sur la mesure.
- [ ] `0.30` **[téléphone]** Page Enregistreur : choisir 2 mesures ; l'enregistrement s'arrête seul au bout de 2 mesures,
      sur la mesure, puis demande le nom.
- [ ] `0.30` **[téléphone]** « ∞ » : il continue jusqu'à ce qu'on l'arrête.
- [ ] `0.30` **[téléphone]** Un deuxième appui pendant l'attente annule, et aucun fichier n'est gardé.
- [ ] `0.30` **[téléphone]** Le bruit de fond ne déclenche pas l'enregistrement tout seul (seuil -50 dB).
- [ ] `0.30` **[téléphone]** Éteindre la machine pendant l'attente : rien n'est gardé, pas d'erreur.

## Départs des boucles et ADSR (0.30)

- [ ] `0.30` **[FM-1]** « Au Start du FM-1 » : la boucle armée part au Start.
- [ ] `0.30` **[téléphone]** « Après une autre boucle », 3 et 3 : elle part après 3 lectures de l'autre.
- [ ] `0.30` **[téléphone]** « Après une autre boucle », 2 à 4 : le nombre change d'une fois à l'autre.
- [ ] `0.30` **[téléphone]** Le choix de la boucle suivie et la plage sont gardés après fermeture de l'app, et dans un projet.
- [ ] `0.30` **[téléphone]** Une attaque longue (500 ms) : la boucle monte doucement au départ.
- [ ] `0.30` **[téléphone]** Un maintien à 50 % avec un déclin : elle redescend puis reste à mi-volume, à chaque tour,
      sans nouvelle attaque.
- [ ] `0.30` **[téléphone]** Un relâchement long (1 s) : elle s'éteint doucement à l'arrêt.
- [ ] `0.30` **[téléphone]** Les réglages par défaut : rien ne change par rapport à avant.

## Random et glitch des boucles (0.30)

- [ ] `0.30` **[téléphone]** La puce ✦ d'une boucle passe à RND, puis GLT, puis revient à l'état normal.
- [ ] `0.30` **[téléphone]** RND : les morceaux de la boucle dans le désordre, sans clic aux jointures.
- [ ] `0.30` **[téléphone]** GLT : bégaiements, sauts, morceaux à l'envers, sans clic.
- [ ] `0.30` **[téléphone]** RND et GLT restent calés sur l'horloge (la boucle garde sa longueur).
- [ ] `0.30` Dire si les proportions du glitch plaisent (on peut en changer facilement).

## Qui donne le tempo (0.31)

- [ ] `0.31.0` **[téléphone]** « Auto » : tout se passe comme avant.
- [ ] `0.31.0` **[téléphone]** « L'émulé », tempo donné par l'app : ▶ et ■ apparaissent sur la page des boucles ; ▶ lance
      l'horloge, le tempo affiché dit « ÉMULÉ ».
- [ ] `0.31.0` **[téléphone]** Avec un firmware réglé sur horloge externe (LOOM-8 CLOCK = RECEIVE), il joue au tempo de l'app.
- [ ] `0.31.0` **[téléphone]** TAP et le curseur Tempo changent le tempo, sans à-coup.
- [ ] `0.31.0` **[téléphone]** Une boucle calée sur la mesure part pile avec le son de l'émulé.
- [ ] `0.31.0` **[téléphone]** Le bouton STOP général arrête aussi l'horloge de l'app.
- [ ] `0.31.0` **[téléphone]** Tempo donné par son firmware : l'émulé redémarre ; avec LOOM-8 réglé sur CLOCK = SEND, l'app
      suit son tempo (BPM affiché, boucles calées).
- [ ] `0.31.0` **[téléphone]** Noter si l'USB de l'émulé fait monter le processeur ou crépiter le son.
      autres suivent l'émulé.
- [ ] `0.31.0` **[téléphone]** Le choix est gardé après fermeture de l'app, et dans un projet.
      branché), un seul coché.
- [ ] `0.31.1` **[téléphone]** « L'app » : le curseur Tempo et ▶ / ■ apparaissent ; changer de choix les fait disparaître.
- [ ] `0.31.1` **[téléphone]** Passer de L'app à L'émulé (son firmware) et retour : l'émulé redémarre seulement pour son USB,
      et le tempo suit chaque fois le bon maître.
- [ ] `0.31.1` **[téléphone]** Avec un autre firmware qui envoie son horloge selon son réglage interne : « L'émulé (son
      firmware) » l'affiche en BPM. Noter lesquels marchent.

## Effets : stutter, retour, changement d'effet (0.32)

- [ ] `0.32` **[téléphone]** **Stutter** (Glitch) : toucher le pad répète la dernière tranche du son, calée sur le tempo.
- [ ] `0.32` **[téléphone]** Stutter : X change la durée (1/4 à 1/64) ; Y en haut accélère puis hache ; lever le doigt rend le son.
- [ ] `0.32` **[téléphone]** Stutter : pas de clic aux jointures. Dire si l'accélération et le hachage plaisent.
- [ ] `0.32` **[téléphone]** Réglages › Effets › Retour à l'origine : « Tout de suite » ramène les réglages d'un coup (filtre,
      phaser…), « Lent » les ramène en traînant, « Selon l'effet » comme avant.
- [ ] `0.32` **[téléphone]** HOLD allumé sur un effet, puis choix d'un autre effet : le nouveau joue tout de suite, à la
      position du pad, sans repartir de zéro.
- [ ] `0.32` **[téléphone]** Changer d'effet sans HOLD : le pad garde sa position, l'effet suivant démarre au doigt suivant.
- [ ] `0.32` **[téléphone]** Changement d'effet : dire si le « repère » gardé (position du pad, HOLD) suffit, ou s'il faut
      aussi que le nouvel effet démarre sur la même mesure.
- [ ] `0.32` Dire **quel axe est trop sensible** (sur quel effet) : pas encore corrigé, faute de savoir lequel.

## Chaîne de patterns d'effet (0.33)

Préparer d'abord deux ou trois patterns (A, B, C) sur une même piste de la page Effets.

- [ ] `0.33` **[téléphone]** Le bouton CHAÎNE tient dans la bande, à côté de la durée ; A B C D et HOLD restent lisibles.
- [ ] `0.33` **[téléphone]** CHAÎNE ouvre le cadre en haut du pad ; le pad reste jouable en dessous du cadre.
- [ ] `0.33` **[téléphone]** Toucher A, A, B : le cadre écrit « A ×2 → B ». Toucher un pattern vide : message, rien n'est ajouté.
- [ ] `0.33` **[téléphone]** Tap sur un pas : − / + changent ses répétitions ; le bouton de sens passe endroit → envers →
      ping-pong ; ⌫ retire du dernier pas.
- [ ] `0.33` **[téléphone]** Rien ne joue avant LANCER ; LANCER part pile sur la mesure suivante.
- [ ] `0.33` **[téléphone]** À l'envers : le geste du pattern se rejoue à l'envers. Ping-pong : aller puis retour, sans saut.
- [ ] `0.33` **[téléphone]** « 2 fois » : la chaîne s'arrête seule après deux tours ; « ∞ boucle » : elle tourne sans fin.
- [ ] `0.33` **[téléphone]** Pendant la lecture : la chaîne affichée en haut du pad, le pas en cours en vert, le tour en cours.
- [ ] `0.33` **[téléphone]** CHAÎNE pendant la lecture, un pas changé, APPLIQUER : la musique ne s'arrête pas, le changement
      arrive au pas suivant.
- [ ] `0.33` **[téléphone]** Arrêt : toucher un pattern, le STOP général, ou Vider puis ARRÊTER.
- [ ] `0.33` **[téléphone]** Fermer et rouvrir l'app, puis enregistrer et rouvrir un projet : la chaîne est toujours là (et
      repart si elle jouait).
- [ ] `0.33` **[téléphone]** Un pattern avec des tours d'encodeur, joué à l'envers : le FM-1 émulé revient où il était.
- [ ] `0.33` **[téléphone]** Changer de piste en écrivant : chaque piste garde sa chaîne.
- [ ] `0.33` Dire si l'écriture est assez rapide en pleine séance, et ce qui gêne.

## Panneau de faders et profils (0.35)

- [ ] `0.35.0` **[téléphone]** Réglages › MIDI › Panneau de faders en bas : coché, puis rouvrir l'app : une page « Faders » en bas
      (après Clavier et Mixeur), huit faders lisibles.
- [ ] `0.35.0` **[téléphone]** Un doigt tenu immobile 1,5 s sur un fader : ses réglages s'ouvrent (avec une vibration).
- [ ] `0.35.0` **[téléphone]** Régler un CC (par exemple 20 sur le canal 1), fermer : le fader affiche « CC 20 » ; le bouger
      change quelque chose dans le firmware qui écoute ce CC. Noter le firmware et ce que fait le CC.
- [ ] `0.35.0` **[téléphone]** Le fader bouge doucement au doigt, sans saut au premier contact.
- [ ] `0.35.0` **[téléphone]** Double tap : retour à la valeur d'origine ; régler une origine à 64 et vérifier.
- [ ] `0.35.0` **[téléphone]** Le panneau marche avec « Horloge seulement » comme avec « Tout vers l'entrée MIDI ».
- [ ] `0.35.0` **[téléphone + contrôleur]** « Bouger un fader du contrôleur branché » : l'app prend son CC et son canal.
- [ ] `0.35.0` **[téléphone + contrôleur]** Ensuite le fader du contrôleur bouge le fader à l'écran, et le firmware ne reçoit
      pas le message en double.
- [ ] `0.35.0` **[téléphone]** Fermer l'app et rouvrir : les faders sont à la même place, avec leurs CC. Enregistrer un projet,
      en ouvrir un autre : chaque projet retrouve ses faders.
- [ ] `0.35.0` Dire si huit faders suffisent, et si la page est facile à trouver.
- [ ] `0.35.1` **[téléphone]** Réglages › MIDI › Profils de faders › « Enregistrer le panneau actuel… » : le nom demandé, le
      profil apparaît dans la liste.
- [ ] `0.35.1` **[téléphone]** Changer des faders, puis « Charger sur le panneau » : le profil revient tel qu'enregistré.
- [ ] `0.35.1` **[téléphone]** « Lié à ce firmware », puis changer de firmware et revenir : le profil se recharge seul.
- [ ] `0.35.1` **[téléphone]** « Envoyer… » : l'app de partage s'ouvre avec un petit fichier texte ; « Ouvrir un fichier… »
      relit ce fichier (sur le téléphone ou un autre).
- [ ] `0.35.1` **[téléphone]** Un fichier qui n'est pas un profil est refusé avec un message.
- [ ] `0.35.1` **[téléphone]** Ouvrir un projet dont les faders diffèrent du profil lié au firmware : la fenêtre demande lequel
      garder ; les deux choix marchent.
- [ ] `0.35.1` **[téléphone]** Supprimer un profil lié : le lien disparaît, rien d'autre ne casse.
- [ ] `0.35.2` **[téléphone]** La bande en haut de la page Faders montre « Profils de faders », puis le nom du profil chargé.
- [ ] `0.35.2` **[téléphone]** Un tap sur la bande : la liste ; un tap sur un profil le charge et ferme la liste.
- [ ] `0.35.2` **[téléphone]** Depuis la liste : « Enregistrer le panneau actuel… » et « Gérer les profils… » marchent.
- [ ] `0.35.2` **[téléphone]** La bande ne gêne pas les faders (leur course reste entière, le geste de balayage entre pages
      marche encore au bord).

## Claviers MIDI (0.34)

- [ ] `0.34` **[téléphone + clavier]** Brancher un **Akai MPK mini 3** : un message dit « Clavier reconnu », Réglages › MIDI
      montre le profil Akai choisi, et ses pads et potards jouent le panneau.
- [ ] `0.34` **[téléphone + clavier]** Démarrer l'app avec le clavier déjà branché : même chose.
- [ ] `0.34` **[téléphone + clavier]** Brancher un **autre clavier** : message « inconnu », une seule fois.
- [ ] `0.34` **[téléphone + clavier]** Réglages › MIDI › Apprendre un clavier : le nom du clavier branché s'affiche ; une
      fonction choisie attend le contrôle ; le toucher la lie (message, ligne mise à jour) et il ne joue pas le panneau
      pendant ce temps.
- [ ] `0.34` **[téléphone + clavier]** Apprendre un contrôle déjà pris par une autre fonction : il passe à la nouvelle.
- [ ] `0.34` **[téléphone + clavier]** « Enregistrer et utiliser » : les contrôles appris jouent le panneau ; débrancher puis
      rebrancher : le clavier est reconnu seul (message).
- [ ] `0.34` **[téléphone + clavier]** Potards sans fin : noter lequel des trois codages va avec ton clavier.
- [ ] `0.34` **[téléphone]** « Reconnaître les claviers tout seul » décoché : plus de réglage automatique.
- [ ] `0.34` Dire pour quels claviers la reconnaissance par le nom ne marche pas (le nom exact que donne Android).

## Boucles : hauteur et étirement (0.46)

- [ ] `0.46` **[téléphone]** Réglages d'une boucle › Hauteur : +3 demi-tons ; la rangée dit « calcul… » un court moment, puis « +3 » ; la boucle sonne plus haut et garde sa durée (toujours calée sur la mesure). Dire combien de temps dure « calcul… » pour une boucle de 30 s.
- [ ] `0.46` **[téléphone]** Centièmes : un petit écart s'entend (accorder deux boucles entre elles).
- [ ] `0.46` **[téléphone]** −12 et +12 : écouter la qualité (voix, batterie, nappe) ; dire ce qui sonne mal.
- [ ] `0.46` **[téléphone]** « Suivre le tempo » : changer le tempo (TAP ou horloge du FM-1) ; la boucle suit sans changer de hauteur, la rangée dit « ≈ tempo ». « Son tempo d'origine » montre ce qui est deviné ; le choisir (mesures) ou le taper change le calage.
- [ ] `0.46` **[téléphone]** Loin du tempo d'origine (au-delà de ×1,5) : la note d'avertissement apparaît ; écouter.
- [ ] `0.46` **[téléphone]** La jointure de la boucle (fin → début) ne claque pas, transposée ou étirée.
- [ ] `0.46` **[téléphone]** Pendant le jeu : pas de craquement en changeant la hauteur (la boucle continue avec l'ancienne version pendant le calcul).
- [ ] `0.46` **[téléphone]** Enregistrer un projet avec une boucle transposée, le rouvrir : le son et la hauteur reviennent.
- [ ] `0.46` **[téléphone]** À propos et licences : la ligne Signalsmith Stretch (MIT).

## Oscilloscope et dessin de courbe (0.45)

- [ ] `0.45` **[téléphone]** Page Effets : en bas à gauche, l'oscilloscope ; les deux rangées (type, effet) commencent à sa droite et défilent toujours au doigt ; TAP et le tempo restent à droite.
- [ ] `0.45` **[téléphone]** Doigt sur le pad : la courbe se dessine dans l'oscilloscope (Y ambre, X pâle) ; un pattern qui joue s'y dessine en vert.
- [ ] `0.45` **[téléphone]** Tap sur l'oscilloscope : l'écran « Dessiner une courbe » s'ouvre en plein écran ; dessiner au doigt suit le doigt sans trou, même vite.
- [ ] `0.45` **[téléphone]** Mesures 1 / 2 / 4 / 8 : la grille et la courbe s'étirent ou se resserrent. Grille 1/16, 1/8, 1/4 : la courbe passe en marches.
- [ ] `0.45` **[téléphone]** Formes ∿ △ ↗ ↘ ⊓ ⁂ — : chacune remplace la courbe. « Partir de » A B C D reprend un pattern existant.
- [ ] `0.45` **[téléphone + effet]** Choisir un effet, dessiner, « Envoyer sur » A : A joue à la prochaine mesure et l'effet suit la courbe ; « Elle règle » X au lieu de Y, et le curseur de l'autre axe, changent bien ce qu'on entend.
- [ ] `0.45` **[téléphone]** Envoyer sur un pattern déjà plein : une question « Remplacer ? ». La courbe dans une CHAÎNE (envers, ping-pong) se joue comme un geste.
- [ ] `0.45` **[téléphone]** Fermer puis rouvrir le dessin : la courbe est toujours là. Enregistrer le projet, le rouvrir : le pattern dessiné revient.

## Profils de session (0.44, devenus « Ma session » en 0.51)
*(Les profils de session et « Mon interface » sont une seule page depuis 0.51 : Réglages › Performance › Ma session ; les anciens profils sont convertis en compositions.)*

- [ ] `0.44` **[téléphone]** Réglages › Session › Profils de session : les trois profils types s'ouvrent ; chacun dit le retard avant → après, et la charge de l'émulateur si une mesure existe.
- [ ] `0.44` **[téléphone]** « Charger ce profil » (jeu en direct) : la latence basse s'active, l'horloge passe en Auto, la surveillance se coupe ; le son ne craque pas (sinon dire à quel profil).
- [ ] `0.44` **[téléphone]** Le profil Studio : horloge 240 MHz (l'émulé redémarre) et l'enregistreur prend le mix, l'émulé, le FM-1 et les boucles.
- [ ] `0.44` **[téléphone]** « Enregistrer les réglages actuels… » : un nom, le profil apparaît dans « Mes profils (1/3) » ; le recharger après avoir changé des réglages les remet.
- [ ] `0.44` **[téléphone]** Renommer, remplacer par les réglages actuels, supprimer un profil à moi ; à trois, le bouton d'enregistrement laisse place à une note.
- [ ] `0.44` **[téléphone]** Après un redémarrage de l'app, mes profils sont toujours là.

## Découpeur au format Passage (0.43)

- [ ] `0.43` **[téléphone]** Ouvrir le découpeur (page Enregistreur › ✂ Découpeur) : l'écran a le même style que l'écran Passage d'une boucle ; tout est visible sans défiler, même sur un petit écran ? (dire si quelque chose se chevauche)
- [ ] `0.43` **[téléphone]** « Tout écouter » : le trait rouge avance sur la forme d'onde ; « Arrêter » coupe.
- [ ] `0.43` **[téléphone]** « Attaques » : des repères apparaissent sur les attaques ; le curseur de sensibilité du Menu en change le nombre.
- [ ] `0.43` **[téléphone]** TAP pendant l'écoute : un repère se pose sur le coup entendu (l'aimant « aux attaques » le cale).
- [ ] `0.43` **[téléphone]** Tirer la poignée d'un repère : il suit le doigt et se cale à l'attaque la plus proche au relâchement (aimant « aux attaques »), ou reste où il est (« non »).
- [ ] `0.43` **[téléphone]** Toucher un morceau : il est choisi et s'écoute ; appui long : gardé/écarté (la teinte change) ; la carte « Morceau » fait la même chose.
- [ ] `0.43` **[téléphone]** ◀ ▶ sous Début et Fin déplacent le repère de 10 ms ; sur le dernier morceau, la fin ne bouge pas.
- [ ] `0.43` **[téléphone]** Grille (BPM, division) et Parts égales : les repères se placent ; les lignes de mesure suivent le tempo choisi.
- [ ] `0.43` **[téléphone]** Vue 30 s / 10 s / 4 s / 1 s sur un long fichier : la fenêtre se déplace en la glissant dans le fichier entier.
- [ ] `0.43` **[téléphone]** Menu : Ouvrir, Morceaux gardés → WAV, Boucle → WAV (fichiers dans Musique/FM1 Mix/Découpes), Niveau commun.
- [ ] `0.43` **[FM-1]** Menu › Vers le FM-1 : le message d'état (gelé tant que l'envoi n'est pas testé).

## Radio web (0.42)

- [ ] `0.42` **[téléphone]** Réglages › Radio web › Station : la liste des plus écoutées de ton pays apparaît (« Recherche des stations… » d'abord), sinon la liste de l'app (FIP, France Inter… pour la France).
- [ ] `0.42` **[téléphone]** Choisir une station : « Connexion… » puis « elle joue » ; le son de la radio s'ajoute au reste, sans à-coups après la première seconde.
- [ ] `0.42` **[téléphone]** Volume de la radio : le curseur règle son niveau en direct. ■ Arrêter la coupe tout de suite.
- [ ] `0.42` **[téléphone]** « Une autre adresse… » avec un flux en http:// et un en https:// : les deux jouent. Un flux Ogg ou une adresse fausse donne un message clair.
- [ ] `0.42` **[téléphone]** Couper le Wi-Fi pendant l'écoute : « reconnexion (1) »… puis la radio revient, ou « Erreur » après trois essais.
- [ ] `0.42` **[téléphone]** Enregistreur › Contenu › cocher « La radio web » avec la radio qui joue : un fichier « … - radio » avec la radio seule. Radio arrêtée : le fichier est muet.
- [ ] `0.42` **[téléphone]** Les adresses de la liste de secours (Radio France) jouent toujours ; sinon me les dire.

## Lot A : boucles, slicer, M-VAVE, profil de contrôleur (0.41)

- [ ] `0.41` **[téléphone]** Un appui long (une demi-seconde) sur le numéro d'une boucle prête : une vibration, puis la feuille « Départ de la boucle N » ; la boucle **n'est pas armée** pour autant.
- [ ] `0.41` **[téléphone]** Un appui court sur ce numéro arme toujours la boucle (au relâchement du doigt) ; une boucle qui joue s'arrête au toucher, sans attendre. Dire si le léger retard au relâchement gêne.
- [ ] `0.41` **[téléphone]** « Un nombre de mesures » : 3 mesures, la boucle part toutes les 3 mesures ; la puce de la boucle dit « CALÉ · 3 MESURES ».
- [ ] `0.41` **[téléphone]** « Au toucher » : la boucle part dès qu'on touche son numéro (au toucher, pas au relâchement).
- [ ] `0.41` **[téléphone + clavier]** « Sur une note MIDI » : « N'importe quelle note », puis une note précise au curseur, puis « Apprendre » (jouer la note) ; la boucle part à cette note seulement.
- [ ] `0.41` **[FM-1]** « Sur le son du FM-1 (seuil) » : armée, elle part quand le FM-1 dépasse le seuil après un moment de calme ; régler le seuil.
- [ ] `0.41` **[téléphone]** Note et seuil sont gardés après fermeture de l'app, et dans un projet.
- [ ] `0.41` **[téléphone]** Page Enregistreur : « ✂ Découpeur » à gauche du bouton, ouvre la liste des enregistrements ; après une prise, « Découper › » à droite marche toujours. La barre du haut n'a plus le ✂ et tient sur la largeur.
- [ ] `0.41.1` **[FM-1]** Flasher un firmware : sur la page « Avant d'écrire », la ligne « Son firmware actuel est dans la banque » dit non si le FM-1 a été flashé hors de l'app ; « Garder le fichier de son firmware actuel… » accepte son fichier (refuse un autre modèle) et la ligne passe à oui après « Vérifier à nouveau ».
- [ ] `0.41.2` **[FM-1]** Si le firmware actuel n'est pas dans la banque, « Flasher » ouvre d'abord une page d'avertissement : « Retour : donner son fichier » revient ; « Flasher quand même » écrit. S'il y est, « Flasher » écrit directement.
- [ ] `0.41.1` **[FM-1]** Après un flashage, Sauvegardes › (firmware) › « Flasher ce paquet… » remet exactement cette version.
- [ ] `0.41` **[téléphone]** Réglages › MIDI : choisir un autre profil de contrôleur pour un firmware, enregistrer le projet, changer le profil, rouvrir le projet : celui du projet revient ; une fenêtre demande lequel garder quand le firmware avait le sien et qu'ils diffèrent.
- [ ] `0.41` **[téléphone]** Un ancien projet (sans profil de contrôleur) s'ouvre comme avant.

## Sources de l'enregistreur (0.40)

- [ ] `0.40` **[téléphone]** Réglages › Enregistreur › Contenu : quatre cases (Le mix, L'émulé, Le FM-1 branché, Les boucles) ; décocher la dernière est refusé (« Au moins une source »).
- [ ] `0.40` **[téléphone]** Mix seul : un fichier au nom tel quel, comme avant. Avant 0.40 « Deux pistes » : le réglage devient émulé + FM-1.
- [ ] `0.40` **[téléphone]** Émulé + boucles cochés : deux fichiers « nom - émulé » et « nom - boucles » ; la fenêtre du nom le dit ; les deux commencent au même instant (les ouvrir dans un éditeur, les superposer).
- [ ] `0.40` **[FM-1]** FM-1 coché : le fichier « nom - FM-1 » contient le son du FM-1 branché, avant les curseurs.
- [ ] `0.40` **[téléphone]** Boucles cochées avec des boucles qui jouent : « nom - boucles » les contient avec leurs effets, leur égaliseur et leur volume ; sans boucle qui joue : silence.
- [ ] `0.40` **[téléphone]** Quatre cases cochées : quatre fichiers, l'enregistrement armé et la durée en mesures marchent comme avant ; le message d'enregistrement dit « 4 pistes ».
- [ ] `0.40` **[téléphone]** « Enregistrer et découper » ouvre le découpeur sur le premier fichier.

## Bandeau du bas : pads (0.39)

Réglages › MIDI › Bandeau du bas : choisir « Pads » ou « Les deux », puis rouvrir l'app.

- [ ] `0.39` **[téléphone]** « Pads » : le bandeau montre 16 pads en deux rangées de huit, numérotés 1 à 16 en quatre groupes de quatre ; le 1, 5, 9 et 13 ont un contour ambre.
- [ ] `0.39` **[téléphone]** « Les deux » : deux pages, Clavier et Pads, qu'on passe en glissant depuis le bord ; « Piano » : comme avant.
- [ ] `0.39` **[téléphone]** Un pad touché allume le pad et joue la touche du panneau (pad 1 = première touche, fa grave) ; le toucher en bas du pad joue plus fort qu'en haut.
- [ ] `0.39` **[téléphone]** Glisser le doigt d'un pad à l'autre : le premier se lâche, le second joue. Plusieurs doigts : plusieurs pads.
- [ ] `0.39` **[téléphone]** Réglages › MIDI › « Première touche jouée par les pads » : le pad 1 joue la touche choisie, les suivants les touches d'après.
- [ ] `0.39` **[téléphone]** Sur un firmware dont le séquenceur prend ses pas sur les touches : les pads sont-ils bien les pas ? **Noter le firmware et dire si c'est le cas** (sinon dis-moi comment le firmware reçoit ses pas).
- [ ] `0.39` **[FM-1]** Les touches pressées sur le FM-1 branché allument aussi les pads.
- [ ] `0.39` **[téléphone]** Pads éteints (machine éteinte) : grisés, sans réaction.

---

# P4 : confort et vérifications rapides

## Nouveau logo et à propos (0.39)

- [ ] `0.39` **[téléphone]** L'icône de l'app est le logo A (fond gris foncé, FM1 en ambre, MIX et trois bandes) ; elle tient bien dans une icône ronde. Dire si tu préfères B ou C (`docs/logo/propositions.png`).
- [ ] `0.39` **[téléphone]** Réglages › À propos : la section « Crédits et inspirations » (RichAldana, RemoteFM1, Felucca, Harbor) et ses deux liens s'ouvrent. Dire si les mots te conviennent.

## Fichiers, boucles et pages (0.29.3)

### Import de firmware
- [ ] `0.29.3` **[téléphone]** Importer un `.fwsc` depuis les fichiers du téléphone : il apparaît dans la liste « Importés ».
- [ ] `0.29.3` **[téléphone]** Importer un deuxième fichier du même nom, mais différent : il arrive avec un suffixe `-2`.
- [ ] `0.29.3` **[téléphone]** Importer exactement le même fichier une deuxième fois : pas de doublon.
- [ ] `0.29.3` **[téléphone]** Le fichier est aussi copié dans `Documents/FM1 Mix/Firmwares/Importes`.
- [ ] `0.29.3` **[téléphone]** La croix rouge à droite des options d'une boucle la vide tout de suite (sans question).
- [ ] `0.29.3` **[téléphone]** La croix n'apparaît pas sur une boucle vide ou en cours de chargement.
- [ ] `0.29.3` **[téléphone]** Écran du passage (découpage) : les poignées sont sous la forme d'onde et ne la cachent plus.
- [ ] `0.29.3` **[téléphone]** Pages du milieu dans l'ordre : FM-1, Effets, Motion, Boucles, Enregistreur.
- [ ] `0.29.3` **[téléphone]** Après la mise à jour, l'app rouvre sur la même page qu'avant.

## Bouton STOP général (0.29.3)

- [ ] `0.29.3` **[téléphone]** Il arrête toutes les boucles.
- [ ] `0.29.3` **[téléphone]** Il arrête les motions d'effet.
- [ ] `0.29.3` **[téléphone]** Pendant un enregistrement, il l'arrête et demande le nom.
- [ ] `0.29.3` **[téléphone]** La barre du haut tient toujours sur la largeur de l'écran (un bouton de plus).

## Messages d'info (0.29.3)

- [ ] `0.29.3` **[téléphone]** Les messages (« Enregistré : … », « Son : … », erreurs) s'affichent en haut, sur la ligne du
      diagnostic, et non plus en bas avec le logo Android.
- [ ] `0.29.3` **[téléphone]** Ils restent lisibles quand un menu du bas est ouvert.
- [ ] `0.29.3` **[téléphone]** Le diagnostic revient de lui-même après quelques secondes.

## Égaliseur et panoramique

- [ ] `0.29.3` **[téléphone]** Un double tap sur un potard de l'EQ le remet à 0.
- [ ] `0.31.0` **[téléphone]** Réglages › Mixeur et EQ › Boucles › Balance : toutes les boucles vont à gauche ou à droite.
- [ ] `0.31.0` **[téléphone]** Panoramique d'une boucle (ses réglages) : elle seule se déplace.

## Granulaire (0.29.4)

- [ ] `0.29.4` **[téléphone]** **Texture** : on l'entend partout sur le pad, sans bande muette (avant : une bande vers le quart
      de la hauteur ne faisait rien).
- [ ] `0.29.4` **[téléphone]** Texture : le doigt seul suit le son en direct.
- [ ] `0.29.4` **[téléphone]** Texture : **HOLD** (le bouton, ou un deuxième doigt) fige le son.
- [ ] `0.29.4` **[téléphone]** **Boucle granulaire** : plus présente qu'avant, figée par HOLD.
- [ ] `0.29.4` **[téléphone]** HOLD allumé avec un deuxième doigt : l'effet continue quand on lève le premier doigt.
- [ ] `0.29.4` **[téléphone]** Le réglage d'ensemble (niveaux, zones du pad) plaît à l'oreille.

## Réglages du tempo (0.31.1)

- [ ] `0.31.1` **[téléphone]** Réglages › Tempo : quatre choix visibles d'un coup (Auto, L'app, L'émulé (son firmware), Le FM-1

## Questions à me répondre quand tu auras essayé

- [ ] Dire **quel axe du pad est trop sensible** (sur quel effet) : pas corrigé, faute de savoir lequel.
- [ ] Pour quels claviers la reconnaissance par le nom ne marche pas (le nom exact que donne Android).
- [ ] Si huit faders suffisent, et si la page est facile à trouver.
- [ ] Si l'écriture de la chaîne est assez rapide en pleine séance.

## Profils de contrôleurs fournis (0.47)
- [ ] `0.47` **[téléphone]** Profils de faders (bandeau des faders ou Réglages › MIDI) : les 11 profils fournis sont dans la liste (nanoKONTROL2, Launch Control XL, X-Touch Compact, BCF2000, APC mini, SMC-PAD, nanoPAD2, MiniLab 3). En supprimer un : il ne revient pas au lancement suivant.
- [ ] `0.47` **[téléphone + contrôleur]** Avec un de ces contrôleurs : charger son profil de faders, bouger un fader physique ; le fader à l'écran suit. Dire pour quels modèles ça ne bouge pas et **sur quel canal MIDI** le contrôleur envoie (le profil suppose le canal 1).
- [ ] `0.47` **[téléphone + clavier]** MiniLab 3 : branché, il est reconnu tout seul (« Arturia MiniLab 3 » dans le profil) ; les encodeurs 1 à 8 pilotent KNOB1-4, SELECT, PRESETS, ALGORITHM, MASTER ; les touches jouent. Dire le **nom exact que donne Android** si la reconnaissance ne se fait pas, et si les encodeurs sont absolus ou sans fin.
- [ ] `0.47` **[téléphone + clavier]** MiniLab 3 : dire quels messages envoient les 8 pads (notes ou CC, quel canal), pour que je les ajoute au profil.


## Pastilles (0.52.1)
- [ ] `0.52.1` **[téléphone]** Enregistreur : chaque case et chaque choix porte « au prochain enregistrement » ; changer le format pendant un enregistrement ne change pas celui-ci.
- [ ] `0.52.1` **[téléphone]** Qui donne le tempo : la pastille « peut redémarrer » est sur les choix qui changent l'USB de l'émulé ; vérifier que l'émulé redémarre bien dans ces cas et dans ceux-là seulement.
- [ ] `0.52.1` **[téléphone]** Vitesse de l'émulateur et horloge d'une composition : « ↻ redémarre l'émulé » ; « Charger cette interface » ne la porte que si la vitesse change.

## Profils de faders Shrub (0.52.2)
- [ ] `0.52.2` **[FM-1]** Avec Shrub sur le FM-1 (son installateur web), charger un des trois profils « Shrub - … » dans le panneau de faders : chaque fader bouge bien le réglage annoncé (cutoff, résonance, macros…). Dire sur quel canal MIDI (GLOBAL › MIDI CH) et si les retours à l'origine (0) sont gênants.

## 0.52.3 : profils de faders FMini-1, OberVave, CS-1
- Réglages › Contrôleurs MIDI : les 7 nouveaux profils de faders apparaissent (FMini-1 ×3, OberVave ×3, CS-1 Circuit Tracks). Les profils sont semés fichier par fichier : une mise à jour les ajoute.
- Avec le firmware concerné sur le FM-1, bouger un fader : le paramètre annoncé réagit. Canal 1 supposé partout.

## 0.52.4 : profils de faders FM-106 et ChoralRoot
- Réglages › Contrôleurs MIDI : 4 nouveaux profils (FM-106 ×3, ChoralRoot « CC communs »). Avec le firmware sur le FM-1, bouger un fader : le bon paramètre réagit. Canal 1 supposé ; ChoralRoot : canal « MIDI Perform » à régler dans ses Options, et « Options > MIDI CC » sur In.

## Faders : canal et profils (état actuel, à tester pour préparer la suite)
- Sur un fader d'un profil livré, régler le curseur Canal (ex. 5) : le fader suit-il bien le CC sur ce canal ?
- Apprentissage « bouge-le maintenant » : prend-il le CC et le canal du contrôleur ?
- Lier un profil à un firmware, fermer et rouvrir ce firmware : le profil se recharge-t-il ? Changer de firmware : les faders reviennent-ils à ceux de l'autre firmware ?
- Un projet garde-t-il ses faders (canaux compris) ?
- Noter ce qui manque ou gêne : cela décidera la forme de « profils qui suivent le firmware » (voir TODO.md).

## 0.53.0 : canal des faders, copies, profils qui suivent le firmware
- Réglages › Contrôleurs MIDI › Profils de faders : en haut « Canal de tous les faders » : le mettre à 5, puis tenir un fader : son canal est 5 ; tous les huit aussi.
- Sur un firmware lié à un profil (ex. FM-106 · FM-106 - filtre et enveloppe) : changer le canal d'un coup, fermer l'app, rouvrir : le profil lié a gardé le canal (ouvrir sa page et « Charger »).
- Changer le canal alors que le panneau montre un AUTRE profil que le lié : le lié ne bouge pas.
- Déplacer un fader (la valeur) ne réécrit pas le profil.
- Page d'un profil › « Dupliquer… » : une copie apparaît, modifiable sans toucher l'original ; un nom déjà pris est refusé.
- Choisir FM-106, FMini-1, OberVave, CS-1 ou ChoralRoot dans le catalogue, sans profil lié : une fenêtre propose les profils. Choisir un profil le charge et le lie. « Pas maintenant » : elle revient à la prochaine ouverture. « Ne plus proposer » : plus jamais pour ce firmware.
- Pastille « profils conseillés pour ce firmware » sur la ligne « Profils de faders » tant qu'aucun n'est lié ; « conseillé pour ce firmware » sur chaque profil concerné dans la liste.

## Site installateur FM1-Mix (patch à pousser dans LOOM8-Remote et Skiff-Remote)
- Après Actions › « Site » : `richaldana.github.io/LOOM8-Remote/install/` montre « FM1-Mix », le fond sombre Juno-60, le choix LOOM-8 / Skiff, et aucun onglet. La racine du site renvoie vers l'installateur.
- Choisir LOOM-8 : le bouton Installer marche (écriture du firmware, puis ajout des sons dans la banque d'échantillons : `samples/factory.bin` doit exister).
- Choisir Skiff : la page Skiff porte le même habillage ; l'installation marche ; pas de lien « Learn Skiff ».

## Contrôleur USB et FM-1 ensemble (à essayer)
- Nano (ou autre contrôleur) + FM-1 branchés par un hub USB-C alimenté : l'app voit les deux ? Un fader du nano bouge-t-il l'émulé ? Le FM-1 reste-t-il reconnu (flasheur, horloge) ? Sans hub alimenté, y a-t-il des coupures ?

## Skiff-Remote 2.7.2-pm1 (après push, tag v2.7.2-pm1 et publication)
- Actions › « Publish Skiff-Remote » (ou le tag) passe au vert ; la release contient `skiff-2.7.2-pm1.fwsc`. Un message « FELUCCA_VERSION » à l'arrêt = le tag n'est pas exactement `v2.7.2-pm1`.
- L'app : Réglages › Firmware de l'émulé › Mettre à jour la liste : Skiff-Remote 2.7.2-pm1 apparaît.
- Sur le FM-1 : le firmware démarre (le départ doit durer environ une seconde), PANEL MIDI (GLO + FX une seconde), les voyants, MASTER, USB PLAY (liste de la section 0.29.2).
- Menu AUDIO du Skiff-Remote 2.7.2-pm1 : **USB PLAY est là** (OFF, 25 à 100 %) ; **plus de SYNC OUT / PPQN / INVERT** (retirés pour que le firmware tienne). Tester le son du téléphone par USB dans le casque du FM-1.

## 0.54.4 : « En même temps qu'une autre boucle », départ de l'enregistrement armé
- Boucle B : Réglages › Départ › « En même temps qu'une autre boucle », choisir la boucle A. B armée (en attente) ; A part (au toucher, à l'horloge, sur une note…) : B part à l'instant même. Chaîne : C avec B, B avec A : les trois partent ensemble. Le résumé de la ligne dit « Avec la boucle 1 » ; le badge de la case dit « AVEC B1 ». Rouvrir l'app : le réglage est gardé.
- Enregistreur : 4e pastille « DÉPART » (auto, la mesure, note du mix / émulé / FM-1 / boucles / radio). Armer (●), choisir « note de la radio » : l'enregistrement ne part pas au son du mix, mais quand la radio joue. Pareil pour les autres sources. « Automatique » : comme avant. Le choix est refusé pendant une prise. Vérifier que les 4 pastilles tiennent sur ton écran (texte coupé ?).

## 0.54.3 : release en fin de passage, EQ par boucle, voyants des pads
- Boucle « Une seule fois » ou arrêt « À la fin du passage », avec un Relâchement de 500 ms (écran du passage, point R) : le son descend en douceur pendant les 500 dernières millisecondes de la passe au lieu de s'arrêter net. À 5 ms (défaut) : comme avant. Arrêt « tout de suite » ou « au même pas » : la release joue déjà après l'arrêt.
- Boucle très courte avec une longue release : la descente ne dépasse jamais la moitié de la passe.
- EQ par boucle : feuille de la boucle › Son › Égaliseur : 3 bandes ±12 dB (grave 150 Hz, médium 1 kHz, aigu 6 kHz), « Remettre à plat ». S'entend tout de suite sur la boucle qui joue ; chaque boucle garde le sien (rouvrir l'app, projet). L'EQ du mixeur des boucles reste en plus.
- Pads : une touche dont le voyant est allumé par le firmware (pas actif du séquenceur) reste éclairée sur le pad ; la touche ne s'enfonce que sous le doigt. Les noires n'ont plus aucun texte. Vérifier avec un firmware à séquenceur (pas actifs) et sur la page Clavier.

## 0.54.2 : pads : 16 blanches + bande des 11 noires
- Bandeau Pads : en haut une bande de 11 petites touches grises (groupées 5 + 6) avec leur note écrite dessus (F♯ G♯ A♯ C♯ D♯ F♯ G♯ A♯ C♯ D♯ F♯) ; dessous, deux rangées de 8 grandes touches numérotées 1 à 16, le numéro écrit sur la touche.
- Pad 1 = fa grave du clavier ; pad 16 = sol aigu ; chaque pad joue la même touche blanche que sur le clavier. Chaque pad de la bande du haut joue la touche noire correspondante. Comparer avec la page Clavier.
- Un FM-1 branché qui joue une touche allume le bon pad (blanche ou noire).
- Vélocité : la hauteur du doigt sur la touche (haut doux, bas fort). Une noire de la bande reste facile à viser du pouce (26 dp de large environ).
- Le réglage « Première touche jouée par les pads » a disparu (Mon interface).

## 0.54.1 : écran du passage (calage, ADSR, panoramique) et réglages de la boucle en sous-pages
- Passage : « AIMANT » s'appelle « CALAGE » (aux attaques / au zéro / libre) avec une pastille « ? » qui explique.
- Passage : l'enveloppe est dessinée sur l'onde, trois points A, D·S, R à tirer au doigt ; les quatre valeurs (attaque, déclin, maintien, relâchement) sont lues dessous ; un curseur PANO. Sur une boucle déjà chargée, le changement s'entend tout de suite sur la boucle qui joue (pas dans « Écouter en boucle », qui joue le passage brut). Sur un nouveau fichier : gardé avec OK, perdu avec ‹ retour.
- Les points A et D·S ne se confondent pas au départ (D·S est décalé à droite) ; le point R ne gêne pas la poignée de fin.
- Feuille de la boucle : page courte (Nom, fichier, passage, sens, répétition, Départ ›, Arrêt et horloge ›, Hauteur et tempo ›, volume, vider). Les résumés à droite des lignes se mettent à jour au retour d'une sous-page. Plus d'enveloppe ni de panoramique dans la feuille.
- Nom : 10 caractères au plus, le bouton en montre les 5 premiers ; vide : le numéro. Le titre de la feuille et du passage montrent le nom, sinon le fichier.
- « Vider la case » demande confirmation. L'appui long sur le numéro ouvre toujours le départ (même page que la sous-page).

## 0.54.0 : pads, noms de faders, pastilles de l'enregistreur
- Pads : 16 touches hautes en 2 rangées de 8, 4 couleurs ; la touche s'enfonce et le voyant rouge s'allume à l'appui ; la vélocité (hauteur du doigt sur la touche) marche ; pas de pad voisin touché.
- Faders : appui long sur un fader puis « Nom au-dessus du fader » : 6 caractères au plus, mis en majuscules ; vide : « CC 74 » revient. Enregistrer le profil, le recharger : le nom est là. Un profil livré (FM-106, OberVave…) montre CUTOFF, RESO… au lieu de « CC 74 » (copies déjà installées et non modifiées : mises à jour au 1er démarrage).
- Enregistreur : 3 pastilles sous le chrono. SOURCES ouvre la liste (mix, émulé, FM-1, boucles, radio) et la pastille résume ; FICHIERS ouvre résolution, fréquence, canaux ; RADIO ouvre station, lecture, volume (voyant vert si elle joue). Pendant un enregistrement : SOURCES et FICHIERS refusent avec un message, RADIO s'ouvre. Radio retirée dans « Mon interface » : la pastille disparaît.
- Vérifier que le chrono, les pastilles et l'onde ne se chevauchent pas sur ton écran.

## À prévoir : nouveau visuel des pads de 16 pas (pas encore fait)
- Les 16 touches sont reconnaissables d'un coup d'œil (4 couleurs par groupe de 4), les chiffres 1 à 16 lisibles, le voyant suit le pas joué.
- Pas d'appui manqué ni de pad voisin touché à 20 dp de large ; la vélocité par la hauteur du doigt marche toujours.

## À prévoir : nom d'un fader (pas encore fait)
- Appui long sur un fader : saisir un nom de 6 caractères au plus ; il s'affiche en majuscules au-dessus du fader ; vide : « CC 74 » revient.
- Enregistrer le profil, le recharger : les noms sont revenus ; un ancien profil (sans noms) se charge comme avant.

## 0.53.2 : l'app s'ouvre enfin ?
- Installer le debug 0.53.2 : l'app doit s'ouvrir. Sinon : rouvrir une 2e fois, une fenêtre de rapport peut apparaître ; me la copier.

## 0.53.1 : l'app qui se ferme au démarrage
- Ouvrir l'app : si elle s'ouvre, tout va bien. Si elle s'était fermée net la fois d'avant, une fenêtre « L'app s'est fermée la dernière fois » donne les étapes du démarrage (appuyer sur Copier et m'envoyer le texte), et l'émulé reste éteint : toucher ⏻ pour le relancer.
- Fermer l'app normalement, la rouvrir : pas de fenêtre.

## 0.54.5 : horloge MIDI
- FM-1 branché à 120 BPM, x0x émulé en clock-in : l'horloge lue par l'émulé reste à 120 (écart ≤ 0,3), dès le Start (pas de départ très haut ou très bas) ; vérifier aussi 90 et 140 BPM.
- Changer le tempo du FM-1 pendant la lecture : l'émulé suit en quelques secondes, sans osciller.
- Quitter l'application (autre application ou écran d'accueil), puis revenir : l'horloge reste à la valeur envoyée (pas de doublement) ; recommencer 3 fois de suite.
- Débrancher puis rebrancher le FM-1 après un retour d'application : l'horloge revient sans doublement.
- Écran de diagnostic de l'horloge : écart des ticks joués (2e valeur) petit, stable.

## 0.55.0 : le lot du 30 novembre
### 1. Effets en pastilles
- Page Effets : en bas, l'oscilloscope, les pastilles TYPE et EFFET, puis le tempo (TAP). Le pad est plus grand qu'avant.
- Appui sur EFFET : la fenêtre s'ouvre au-dessus, le reste assombri ; choisir un effet : il est pris, la fenêtre reste ouverte ; en choisir un autre ; retoucher le même : plus d'effet.
- Appui sur TYPE : la liste des types ; en choisir un : son premier effet est pris et la fenêtre montre ses effets.
- Fenêtre ouverte : toucher dehors la ferme ; le bouton Retour du téléphone la ferme (sans quitter l'app) ; toucher l'autre pastille bascule de liste.
- Beaucoup d'effets : la liste défile au doigt. Changer de piste (ÉMU, FM-1…) ferme la fenêtre.
- Toujours trois effets au plus : un quatrième est refusé avec le message.
### 2. Micro dans l'enregistreur
- SOURCES › « Le micro » : coché, l'autorisation du micro est demandée si besoin.
- Enregistrer (mix + micro) : deux fichiers « nom - mix » et « nom - micro » ; le micro contient ta voix, le mix ne la contient pas (et rien ne s'entend en direct : pas de larsen).
- Pendant l'enregistrement : la jauge verte « MIC » à droite de l'onde bouge avec la voix.
- DÉPART › « Un son du micro » : armer, attendre (rien ne s'enregistre), parler : l'enregistrement part.
- Avec le FM-1 branché en entrée USB : micro et FM-1 en même temps (selon le téléphone, l'un des deux peut être refusé : noter lequel).
- Micro branché (casque, USB) : vérifier lequel est pris.
### 3. Texte d'attente
- Chaque choix de DÉPART : armer, le texte sous l'onde et le message disent ce qui est attendu (« la prochaine mesure », « une note de l'émulé »…).
### 4. Réglages de boucle sur deux niveaux
- Bouton vert d'une boucle : 9 lignes (Nom, Fichier et passage, Lecture, Départ, Arrêt et horloge, Hauteur et tempo, Volume, Égaliseur, Vider la case), chacune avec son état à droite.
- Lecture › sens et répétition ; Fichier et passage › choisir un autre WAV, Passage (ouvre l'écran de l'onde) : mêmes gestes qu'avant.
- Rien n'a changé ailleurs : appui sur la case vide, appui long sur le numéro, bouton [ ] du passage.
### 5. Transposition ♯
- Rangée d'une boucle : une puce de sens (un appui : → ← ↔ RND GLT), une puce ↻ / 1× (un appui : l'autre ; 1× en ambre), la puce ♯ ±0, la croix, le départ.
- Garder le doigt sur ♯ : un potard apparaît à gauche du doigt ; monter : +1, +2… (petite vibration à chaque cran), descendre : −1… ; chaque cran s'entend tout de suite, sans « calcul… » pour ±1 à ±3 autour (attendre une seconde après avoir posé le doigt la première fois).
- Lâcher : la valeur reste (♯ +3 en ambre) ; elle est aussi dans Réglages › Hauteur et tempo ; elle revient après redémarrage.
- Pendant que la boucle joue : pas de clic au changement de cran ; la boucle garde sa place dans la mesure.
### 6. CALER
- En haut des boucles : CALER ; un appui : toutes les boucles suivent le tempo ; badge « ≈120 ×1,0 » vert sur la ligne du nom.
- Une boucle très lente ou très rapide : badge ambre ; un appui dessus : la feuille ×2 / ÷2 avec le résultat ; choisir : le badge redevient vert si ça sonne bien.
- CALER recoupé : chaque boucle reprend son réglage d'avant. Charger un son avec CALER allumé : il suit le tempo.
### 7. Potard flottant de vitesse
- Poser le doigt sur MASTER sans bouger 1,5 s : vibration longue, un potard « vitesse des potards » à droite du doigt (¼×, ½×, 1×, 2×) ; monter / descendre change de cran ; lâcher : la valeur reste (la même que Réglages › Vitesse des potards).
- Le volume MASTER ne bouge pas pendant l'appui ; un glissé normal sur MASTER marche comme avant (le tout premier petit mouvement, environ 12 px, ne compte pas).
### 8. Pastille métronome et page Tempo
- Bandeau du haut : le métronome à la place de ■ ; orange quand un tempo tourne.
- Appui : la fenêtre (BPM, qui mène ; Auto / FM-1 / Émulé / App ; les trois lignes de qui suit ; ▶ Départ, ■ Tout arrêter ; Plus de réglages ›). Toucher dehors ou Retour la ferme.
- ■ Tout arrêter : boucles, motifs, tempo de l'App et enregistrement s'arrêtent, comme l'ancien bouton.
- Choix App : ▶ Départ lance le tempo de l'App (l'émulé suit) ; choix Émulé : l'émulé redémarre avec son USB, comme avant.
- Auto avec le FM-1 qui envoie son horloge, puis débrancher le FM-1 (ou Stop sans horloge) : le tempo reste celui du FM-1 (pas de saut vers 120) ; avec « L'App garde le tempo » coupé, il revient au tempo TAP.
- Plus de réglages : la page Tempo (en ce moment, le master, le FM-1, « Si celui qui mène se tait ») ; la même page sous Réglages › Tempo : qui mène, qui suit.

## 0.55.1 : deux micros distincts
- SOURCES › groupe Micro : « Le micro du téléphone » et « Un micro branché » ; cocher l'un décoche l'autre.
- Micro du téléphone avec un casque branché : c'est bien le micro du téléphone qui enregistre (parler près du téléphone, pas du casque).
- Micro branché : sans rien de branché, le message « aucun micro branché » ; avec un casque à micro, c'est lui qui enregistre ; le FM-1 branché en USB n'est jamais pris comme micro.
- Noms des fichiers : « … - micro du téléphone » / « … - micro branché » ; jauge MIC / EXT ; DÉPART « micro tél. » / « micro branché ».

## 0.56.0 : fichiers
- [ ] **Réinstallation** : enregistrer 2 prises, enregistrer un projet, désinstaller, installer la 0.56.0. À l'ouverture, la feuille « Reprendre mes anciens fichiers » apparaît.
- [ ] Étape 1 : « Autoriser la lecture » → Android demande l'accès aux fichiers audio ; après, Fichiers audio liste les anciennes prises.
- [ ] Étape 2 : choisir Documents › FM1 Mix → message « N fichiers repris » ; Réglages › Projets › Ouvrir un projet montre le projet ; dans un gestionnaire de fichiers, plus de doublons dans Documents/FM1 Mix.
- [ ] Mise à jour par-dessus une installation existante : la feuille ne s'ouvre pas.
- [ ] Icône « Fichiers » sous le Découpeur (masquée pendant l'enregistrement) ouvre le gestionnaire ; sélection, « Tout sélectionner », suppression : confirmation, fichiers disparus.
- [ ] Supprimer une prise d'une ancienne installation : Android affiche sa propre demande.
- [ ] Supprimer un fichier joué par une boucle : la boucle est signalée absente.
- [ ] Réglages › Mes fichiers : état du projet, « Enregistrer un projet maintenant ».

## 0.57.0 : panneaux
- [ ] Ma session › Panneaux › Ordre des panneaux : le carrousel montre les panneaux de la composition avec leur aspect réel et leur pastille ; faire glisser le carrousel change le panneau choisi.
- [ ] « Plus tôt » / « Plus tard » déplacent la carte ; tenir la carte puis la glisser la déplace (vibration à chaque place passée) ; fermer, relancer l'App : les panneaux sont dans le nouvel ordre ; « Revenir à l'ordre d'origine ».
- [ ] Désactiver Motion dans la composition : Motion est absent du carrousel et listé « Pas dans ta composition » ; l'ordre des autres ne bouge pas.
- [ ] Passer d'un panneau à l'autre : « Deux doigts » activé, glisser deux doigts de côté change de panneau ; jouer à deux doigts sur les faders ne change pas de panneau.
- [ ] « Un doigt depuis le bord » désactivé : le glissement du bord ne fait plus rien ; impossible de tout décocher (message).
- [ ] Points du bas : plus espacés, toucher un point ouvre ce panneau ; case décochée : un toucher passe au suivant.

## 0.57.1 : ordre des panneaux du bas
- [ ] Ma session › Panneaux › Ordre des panneaux du bas : le carrousel montre Clavier, Mixeur et EQ (et Pads / Faders s'ils sont activés), sans déformation ; déplacer le Mixeur avant le Clavier, relancer : le bas s'ouvre dans ce nouvel ordre.
- [ ] Disposition « Pads » seuls : le Clavier est listé « Pas dans ta composition ».

## 0.57.2 : sortie vers le FM-1
- [ ] **Essai 1 : la radio sur le téléphone seul** (sortie Téléphone, casque ou haut-parleur) : propre ? Si oui, le défaut est sur le chemin du FM-1.
- [ ] **Essai 2 : enregistrer la source « Radio »** (Enregistreur › Sources › Radio), écouter le fichier : propre = la radio dans l'App est saine ; mauvais = défaut en amont (flux, décodeur).
- [ ] **Essai 3 : radio à 50 %, vers le FM-1** : nettement mieux = saturation du mélange (suspect 1) ; alors ajouter un réglage « Niveau vers le FM-1 ».
- [ ] **Essai 4 : bouger MASTER sur le FM-1 pendant la radio** : si la qualité suit le potard, le firmware règle le niveau (suspect 2, bug (b) : « USB AUDIO IN fixe »).
- [ ] **Essai 5 : Mesurer pendant la radio, vers le FM-1** : lire la ligne « sortie » ; beaucoup de coupures = le tampon de 0.57.2 doit les réduire ; zéro coupure et mauvais son = défaut dans le FM-1 (suspects 3 ou 4).
- [ ] Radio vers le FM-1 pendant 10 minutes : Mesurer affiche « AudioTrack 44,1 kHz (N trames, N coupures) » ; le son ne se dégrade pas, la latence ne change pas tant que les coupures restent à 0.

## 0.57.3 : départ « après une autre boucle » par demi-lectures
- [ ] Boucle 2 : Départ › Après une autre boucle › boucle 1 : les deux curseurs avancent par demi-lecture (0,5 · 1 · 1,5 · 2 · 2,5…). « Après au moins » à 1,5 : la boucle 2 part **au milieu de la deuxième lecture** de la boucle 1 ; à 0,5 : au milieu de la première.
- [ ] Entre deux valeurs (par exemple 1,5 et 3) : tirage au hasard parmi les demi-lectures.
- [ ] Une boucle réglée avant la 0.57.3 sur « 2 lectures » est toujours « 2 lectures » ; la pastille de la boucle affiche « APRÈS B1 · 1,5× ».
- [ ] Sens inverse et aller-retour : le milieu est le milieu du temps de lecture de l'autre boucle.

## 0.58.0 — Plusieurs FM-1 (étape 1a)
- Réglages › Sources et set-up : une ligne « Plusieurs FM-1 » avec la pastille « bêta » en bas de la page, éteinte. L'allumer et l'éteindre ne change rien d'autre (son, latence, menus) ; elle reste dans l'état choisi après redémarrage.

## 0.58.1 — Mes FM-1 (étape 1b), à faire avec un hub et 2 FM-1
- Un seul FM-1, « Plusieurs FM-1 » éteint : rien n'a changé (son, panneau MIDI, menus).
- Allumé : Mes FM-1 liste « FM-1 » ; Ajouter un FM-1…, brancher le second sur le hub, appuyer sur une touche : « Touche reçue » doit afficher l'appareil et sa prise USB.
- Appuyer sur une touche du premier FM-1 : « Déjà connu comme FM-1 ». Renommer, oublier le second (pas le premier).
- Le panneau MIDI et le son du premier FM-1 continuent de marcher pendant l'assistant.
- Relever ce que « Touche reçue » affiche (numéro de série ou non) et nous le dire.

## 0.58.2 — Deux FM-1 lus ensemble (étape 1c), avec un hub alimenté
- Un seul FM-1, interrupteur éteint puis allumé sans FM-1 B : son, latence et coupures identiques à avant (comparer la ligne de Mesurer).
- Deux FM-1, FM-1 B reconnu (étape 1b) : Android demande l'accès au FM-1 B une fois ; puis Mes FM-1 › FM-1 B › « Lecture du son » doit dire « capture pilote intégré… ». Jouer sur les deux : on entend les deux dans le téléphone.
- Régler « Niveau dans la tranche FM-1 » du B : seul le B change.
- Laisser jouer 5 min : relever les coupures du FM-1 A (Mesurer) et du B (sa page). Débrancher le B : le A continue ; le rebrancher : le B revient (dans les 10 s environ).
- Vérifier lequel des deux le premier lecteur lit (couper le son du B à la main : le A doit rester).

## 0.58.3 — Cibles (étape 1d), deux FM-1
- Un seul FM-1 ou interrupteur éteint : la ligne « Cibles » n'apparaît pas ; sortie et PANEL MIDI comme avant.
- Deux FM-1 reconnus : Réglages › Sources et set-up › Cibles. Lire la note : combien de sorties FM-1 Android offre-t-il ? (nous le dire)
- Sortie du son : choisir FM-1 B, mettre la sortie du bandeau sur FM-1 : le son du téléphone sort-il du B ? Puis A.
- PANEL MIDI : choisir B : le panneau du B pilote l'émulé (attendre ~1 s), plus celui du A. Revenir au A.
- Éteindre « Plusieurs FM-1 » : tout revient comme avec un seul FM-1.

## 0.58.4 — Horloge avec deux FM-1 (étape 2)
- Un seul FM-1 / interrupteur éteint : tempo, Start/Stop, « Envoyer l'horloge » comme avant.
- Tempo : « un FM-1 mène ». Cibles › Horloge : FM-1 A. Régler le FM-1 B pour suivre l'horloge MIDI. Lancer le A : le B part avec lui, au même tempo, et s'arrête avec lui. L'émulé suit le A seulement (pas de tempo qui saute).
- Choisir B comme meneur : l'inverse.
- Tempo : l'app mène + « Envoyer l'horloge » : les deux FM-1 suivent.
- Écouter si le suiveur est en retard sur le meneur (dire de combien à l'oreille).

## 0.58.5 — Éventail du bandeau (étape 2b)
- Un seul FM-1 : un appui long sur le bouton de sortie ne fait rien de plus ; le toucher bascule comme avant.
- Deux FM-1 branchés et connus : appui 1,5 s → vibration, éventail sous le bouton avec la pastille bêta. Glisser sur FM-1 B, lâcher : « Son : FM-1 B », sortie sur FM-1. Un toucher : téléphone ; un autre : FM-1 B.
- Lâcher à côté : rien ne change. L'éventail ne cache pas d'autre bouton de façon gênante (nous dire).

## 0.58.6 — EQ radio et EQ boucles
- Panneau « Mixeur et EQ » : la tranche BOUCLES montre trois petits boutons G/M/A ; rien d'autre n'a bougé (largeurs, faders, vu-mètres). Tourner : le son de toutes les boucles change ; double toucher : retour à 0.
- L'EQ de chaque boucle (menu de la boucle) marche toujours, et l'EQ des boucles s'ajoute après.
- Radio web › Égaliseur : grave, médium, aigu changent la radio seule. Un enregistrement « radio » garde l'EQ.
- Enregistrer le projet, le rouvrir : les deux EQ reviennent.

## 0.58.7 — Tranche RADIO dans le mixeur
- Radio web activée (Réglages › Fonctions) : le panneau « Mixeur et EQ » montre RADIO entre BOUCLES et MASTER. Radio désactivée : le panneau est comme avant.
- Lancer une radio : le vu-mètre bouge ; le fader change son volume, et le curseur de la page Radio web suit (et inversement).
- Toucher le nom RADIO : la radio devient muette sans s'arrêter ; retoucher : elle revient.
- Les trois boutons G/M/A changent la radio seule ; double toucher : retour à 0.
- Les tranches restent lisibles et faciles à toucher avec cinq tranches (nous le dire).

## 0.59.0 — MHz adaptatif
- Réglages › Vitesse de l'émulateur : le groupe « Auto adaptatif » (Demander par défaut), la ligne « Appris pour ce téléphone », l'horloge sur « Auto ».
- Pour provoquer le cas : choisir un firmware lourd, activer des effets et la latence basse. Si le son craque ou la charge reste au maximum 3 s, une fenêtre « Le téléphone ne suit pas » propose : Baisser à X MHz, Alléger l'app, Ignorer.
- « Baisser » : le firmware redémarre, son état est gardé (sons, réglages) ; le MHz appris s'affiche. Recommencer jusqu'à trois fois ; au-delà, la fenêtre dit qu'on s'arrête.
- « Alléger l'app » : coupe le dernier effet ajouté ; sans effet, ouvre les réglages.
- « Ignorer » : plus de fenêtre pendant 2 minutes.
- « Décider seule » : même chose sans question, avec un message.
- Avec un MHz choisi à la main (pas Auto) : rien ne se déclenche.
- Pendant un enregistrement : rien ne se déclenche.
- « Réessayer plus haut » : remet l'horloge d'Auto et redémarre.
- Un téléphone qui tient bien : aucune fenêtre, aucun changement (le plus important).

## 0.60.0 — style
- Mixeur EQ, Faders, Mouvement, Pads, face avant, clavier : tout se lit comme avant (rien qui change de place), couleurs inchangées.
- Pads : la frise grise avec numéros, les LED, l'appui (descend de 2 dp), vitesse selon la hauteur du doigt toujours OK.
- Boutons OCT − / + : la LED s'allume quand le firmware l'envoie. Icônes lisibles sur les 12 boutons.
- Fluidité (nouvelles ombres/dégradés) : pas de ralentissement sur ton téléphone.

## 0.61.0 — mesures du cœur 1 et du cœur du téléphone
- [ ] `0.61.0` **[téléphone]** Shrub allumé, Réglages › Machine › Mesurer 10 s, à 240 MHz puis à 120 MHz : copier le rapport. Y lire « Cœur 1 du FM-1 émulé » (la part du second cœur) et « L'émulateur tourne sur » (le ou les cœurs du téléphone, avec leur vitesse). Dire si l'émulateur reste sur le cœur à 2914 MHz.
- [ ] `0.61.0` **[téléphone]** La mesure ne change rien au son (pas de craquement nouveau).

## 0.62.0
- [ ] `0.62.0` **[téléphone]** Clavier : toutes les touches blanches crème, une touche appuyée devient ambre (pas la voisine) ; notes C4/C5 lisibles.
- [ ] `0.62.0` **[téléphone]** Boucles : pastilles → ← ↔ séparées, ✦ (RND puis GLT puis retour) bien visible, ↻/1×, ♯, ✕ ; le déclencheur reste lisible (au pire « MESURE »), rien ne déborde.
- [ ] `0.62.0` **[téléphone]** Faders : capuchon bien opaque.

## 0.62.1
- [ ] `0.62.1` **[téléphone]** Mixeur EQ : plus de potards ni de crans qui se chevauchent ; rainure et LED des faders comme sur la page Faders.

## 0.62.2
- [ ] `0.62.2` **[téléphone]** Retour (geste ou bouton) dans Ma session › Ordre des panneaux : revient à la page précédente ; sur la première page du menu, ferme le menu.
- [ ] `0.62.2` **[téléphone]** Mixeur : la tranche radio n'a plus de potards ; volume, vumètre, marche/arrêt marchent ; pas de ligne EQ radio dans les réglages.

## 0.62.3
- [ ] `0.62.3` **[téléphone]** Passage : trois potards GRAVES/MÉDIUMS/AIGUS (glisser, double appui = à plat) ; on entend l'effet sur la boucle ; les poignées restent faciles à tirer avec leur hauteur réduite ; rien ne déborde sur un petit écran.
- [ ] `0.62.3` **[téléphone]** Pop-ups : la fenêtre de surmenage (CPU) et les autres questions ont la carte sombre arrondie, texte lisible, boutons ambre ; vérifier aussi les listes à choix et les champs de saisie.
- [ ] `0.62.3` **[téléphone]** Enregistreur : pastilles Découpeur / Fichiers (à gauche, l'une sur l'autre) et Découper › (après une prise) ; touches comme avant ; pas de chevauchement avec le bouton rouge ni la ligne d'info.

## 0.63.0
- Tourner KNOB1–4, SELECT, PRST, ALGO, MASTER : les crans s'allument un peu puis s'éteignent ; le point/aiguille suit.
- Les trois potards infinis ont la même teinte sombre que les autres (pas de gris clair).
- Boutons : contour ambre + diode centrée en haut quand allumés ; libellés centrés.

## 0.63.1 — vitesse et attente dans le rapport de mesure
- [ ] `0.63.1` **[téléphone]** Réglages › Machine › Mesurer 10 s : nouvelles lignes « Vitesse : X× le temps réel (Y× au plus bas) », « Attente du firmware sautée : N % du temps émulé », « Son du firmware non rempli à temps : N fois ».
- [ ] `0.63.1` **[téléphone]** Shrub à 120, 150, 180 MHz (même jeu) : copier les trois rapports. Puis même chose avec l'ADPF activé (Réglages › Machine).
- [ ] `0.63.1` **[téléphone]** Shrub à 120 MHz pendant 10 min : décroche-t-il avec la chauffe ?


## 0.66.2 — où est le cœur 1
- Mesure Shrub (préset gourmand, 120 MHz) : le rapport a une ligne « Cœur 1 : où il est » (part de la zone de 64 octets la plus visitée, son adresse, part des trois plus visitées).
  Lecture : une zone à ~90 % et adresse proche de 0x1c00f40 = le cœur 1 attend (boucle inutile). Beaucoup de zones à faible part = il travaille vraiment.

## 0.66.3 — option « Cœur 1 accéléré (bêta) » renforcée
- Le rapport de mesure dit maintenant « cœur 1 accéléré (bêta) : oui/non ». Mesurer Shrub préset gourmand à 120 MHz avec l'option coupée puis activée (même préset, même durée, moteur sur le gros cœur).
  PC : option 0.65.0 ≈ +40 %, 0.66.3 ≈ +5–10 % de plus. Téléphone attendu : à confirmer. Le son doit rester le même.

## 0.66.4 — pourquoi le code compilé du cœur 1 ressort
- Mesure Shrub préset gourmand, 120 MHz, option coupée puis activée : le rapport a une section « Cœur 1 : pourquoi son code compilé ressort » (appel épuisé / sortie non chaînée / autre / interruption ou rien exécuté, blocs exécutés sans code compilé, adresses des sorties les plus fréquentes). Coller les deux rapports.

## 0.66.5 — tempo des boucles suivant l'horloge envoyée par le firmware émulé
- Réglages › Qui donne le tempo : l'émulé, tempo du firmware (un firmware qui envoie son horloge, câble USB émulé branché ; ex. LOOM-8 avec CLOCK = SEND). Une boucle avec « Suivre le tempo » : le BPM affiché / suivi doit rester stable (±0,3 BPM) et suivre un vrai changement de tempo en 1 à 2 temps. À comparer avec 0.66.4 (instable).

## 0.67.0 — MIDI de l'émulé vers le FM-1 branché (bêta)
- Réglages › Qui donne le tempo › « Envoyer les notes de l'émulé au FM-1 (bêta) » : activer, relancer l'émulé (son câble USB émulé est branché au démarrage), brancher un FM-1, jouer un firmware qui envoie des notes par USB (séquenceur) : le FM-1 doit jouer ; l'horloge n'est pas doublée ; couper l'option : plus rien ne part. Vérifier aussi qu'avec « Il suit l'horloge choisie » l'horloge reste régulière.

## 0.68.0 — cœur 1 sur son propre fil (bêta) : à mesurer en premier
- Réglages › Machine › « Cœur 1 sur son propre fil (bêta) » (prend effet tout de suite, sans redémarrer). Shrub, préset gourmand, 120 MHz, « Mesurer 10 s », option coupée puis activée.
  Le rapport dit « cœur 1 sur son fil : oui/non », et, activé, « Cœur 1 sur son propre fil : occupé X % », « tourne sur : cœur N (MHz) ».
  À regarder : la Vitesse (0,80× sans), sur quel cœur tournent l'émulateur (cœur 8 = 2914 MHz) et le fil du cœur 1 (cœurs 4–7 = 2367 MHz ?), le son (craquements ?), la chaleur après 10 min.
  Sur PC : 0,86× → 1,38×. Sur le téléphone : si le fil tombe sur un cœur moyen, gain plus faible ; la chaleur augmente.
- Essayer aussi un firmware sans second cœur utile (le son doit être identique à l'option coupée) et un firmware avec séquenceur (le tempo et le départ doivent rester justes).

## 0.68.1 — compteurs du fil du cœur 1
- Refaire 240 MHz (préset gourmand) avec « Cœur 1 sur son propre fil » : le rapport a une ligne « le fil de l'émulateur attend celui du cœur 1 : X % du temps ; ce fil s'est endormi N fois pour M tâches ». X grand = le cœur 1 est le frein ; N proche de M = le fil se rendort à chaque tâche (frais de réveil) ; X petit et N petit = frais de partage entre les deux cœurs. Refaire aussi 120 MHz sans option, dans la même séance, pour comparer.

## 0.68.2 — sorties du code compilé du cœur 0
- Préset gourmand, 120 MHz, avec l'option « Cœur 1 sur son propre fil » puis sans (A/B/A/B, 3–5 min de repos entre deux, émulateur sur le cœur 8) : le rapport a une section « Cœur 0 : pourquoi son code compilé ressort ». Envoie-la : elle confirme (ou non) sur le téléphone l'analyse faite sur PC.

## 0.68.3 — « Calcul 64 bits accéléré (bêta) »
- Préset gourmand (Shrub), 120 MHz, A/B/A/B (option coupée / activée ; l'activer redémarre l'émulateur), 3–5 min de repos entre deux, émulateur sur le cœur 8 : « Mesurer 10 s » ; compare la vitesse (×) et la ligne « Cœur 0 : pourquoi son code compilé ressort » (les sorties « non reliées » doivent chuter).
- À l'oreille : le son doit être le même. Essaie aussi un autre firmware (Loom, Skiff) avec l'option : aucun craquement, aucune dérive de hauteur.
- Combine avec « Cœur 1 sur son propre fil » : le rapport doit rester cohérent.

## 0.68.4 — « Filtres 64 bits compilés (bêta) »
- Shrub préset gourmand, 120 MHz, « Mesurer 10 s » dans 4 réglages, 3–5 min de repos entre deux, émulateur sur le cœur 8 : A aucune option ; B « Filtres 64 bits compilés » ; C B + « Calcul 64 bits accéléré » ; D C + « Cœur 1 sur son propre fil ». Note la vitesse (×) de chacun.
- À l'oreille, même son ; essaie aussi Loom et Skiff avec B et C : pas de craquement, pas de note fausse. Au moindre doute : coupe l'option et dis-moi le firmware.
- Si C ou D atteint 1,00× sur le préset gourmand : test de 10 min (chaleur) avec ce réglage.

## 0.68.5 — journal de test
- Réglages › Mesurer : active « Enregistrer le journal » AVANT ta séquence. Puis fais tes essais comme d'habitude (démarrer la machine, changer d'option, « Mesurer pendant 10 s »…). À la fin : « Copier le journal », colle-le dans la conversation.
- Si « Mesurer 10 s » plante encore : rouvre l'app, active le journal si besoin, relance : au démarrage il note « Android, fin du lancement précédent : CRASH NATIF … » et la dernière étape de la mesure. Envoie-le.
- Le journal n'écrit rien tant que l'option est coupée ; « Effacer le journal » le vide.

## 0.68.6
1. Enregistreur › Ma voix dans le mix : « Voix normale », enregistrer en jouant un firmware en parlant ; vérifier le fichier mix (voix + son, pas de saturation, pas de larsen dans le casque). Essayer « Voix forte ».
2. Avancé › Options bêta : lire les « ? », essayer « Activer les trois sûres », mesurer.
3. Icône ⋮ : fenêtre de raccourcis, « Tout ouvrir ».
4. Effets : choisir un effet ferme la fenêtre ; bouger le pad, lâcher, activer HOLD : effet instantané ; couper HOLD : retour lent ; changer d'effet avec HOLD : instantané.

## 0.69.0 — Bluetooth MIDI et hub
1. Réglages › MIDI › Appareils et Bluetooth : accepter les autorisations Bluetooth, allumer le contrôleur en mode Bluetooth, « Chercher », le toucher dans la liste ; bouger un fader de contrôleur : le fader à l'écran suit (panneau de faders actif, profil chargé).
2. Fermer et rouvrir l'app : le contrôleur se reconnecte seul ; « Oublier » le retire.
3. Hub USB avec 2 contrôleurs : les deux apparaissent ; décocher l'un : il n'est plus écouté ; le recocher.

## 0.69.1
1. Shrub émulé + FM-1 en PANEL actif : les faders de l'App (CC) commandent bien les paramètres de Shrub.
2. Le séquenceur du FM-1 joue l'émulé avant et après le passage en PANEL (notes sur ses autres canaux que 15 et 16).

## 0.69.2 — journal MIDI (pour comprendre le volume et le knob 4)
Journal de test activé (Avancé › Journal de test), puis dans cet ordre, en notant l'heure : 1. panneau rendu, le séquenceur du FM-1 joue ; 2. panneau prêté (PANEL on) ; 3. tourner le knob 4 ; 4. bouger un fader de l'app ; 5. PANEL off ; 6. tourner le knob 4. Copier le journal.

## 0.69.3
- Basculer le panneau : le volume de l émulé ne doit plus sauter (MASTER du FM-1 retenu hors mode panneau).
- Knob 4 du FM-1 hors panneau : le volume de l émulé ne bouge plus (option Bloquer le volume reçu, activée).
- Désactiver l option : le volume reçu repilote l émulé.

## 0.69.4
- Panneau activé, FM-1 master à 0 : le master de l émulé ne bouge pas. Tourner le MASTER jusqu à la valeur de l émulé : il reprend la main.

## 0.70.0 (accords)
- Activer Accords joystick et Accords touches (Ma session), relancer l app. Régler le canal MIDI sur celui du firmware émulé.
- Les 7 boutons jouent C Dm Em F G Am Bdim ; tenir un bouton et pousser le joystick (ou glisser le doigt) change l accord (↑ mineur, → maj7, ↓ sus4, ← dim).
- Mode strum : les notes s enchaînent ; lead : une note, joystick haut/bas octave.
- Progression : le bouton attendu est cerclé, il avance quand on le joue.
- Voir si un glissement sur un bouton change de page (il ne devrait pas).

## 0.70.1 (accords)
- Glisser d un bouton à l autre : le premier s arrête, le second joue.
- HOLD : appuyer, relâcher : ça sonne encore ; autre bouton : remplace ; HOLD off : s arrête.
- Maintenir 0,7 s TONALITÉ, OCTAVE, MODE (en strum) : menus.
- Menu Interface de jeu : cocher Piano / Pads / Faders / Accords (à la prochaine ouverture).

## 0.70.2 (accords)
- SORTIE = FM-1 : jouer un accord, il doit sonner sur le FM-1 branché (canal réglé dans Réglages des accords) ; le séquenceur du FM-1 le renvoie à l émulé.
- HOLD + joystick : relâcher le joystick le laisse en place ; HOLD off le recentre.

## 0.70.4 (accords)
- Pastille GAMME : choisir chaque gamme, jouer les 7 boutons, vérifier que ça sonne (harmonique : Am Bdim Caug Dm E F G#dim en la).

## 0.70.5
- Delay ping-pong : le tester sur un son tenu, en changeant le temps au pad (plus de craquements) ; écouter le caractère (retour plus sombre).
- MIDI reçu : choisir Retenir tous les CC, tourner les potards du FM-1 : l émulé ne bouge pas, les notes passent.

## 0.76.0
- Fiche du break (effet choisi) › « Jouer l'effet au pad et l'enregistrer » › Enregistrer : la scène part ; le pad s'entend ; le message compte les mesures jusqu'au break ; pendant le break, barre rouge et point rouge ; à la fin du break, la scène s'arrête et « Garder » s'allume.
- Garder, puis lecture : l'effet bouge comme le geste, à chaque passage du break, et pas ailleurs.
- Rouvrir le pad : la trace du geste est dessinée. « Effacer le geste » : l'effet revient au repos.
- Un morceau sans effet : le pad demande d'abord l'effet.
- Enregistrer le projet et le rouvrir : le geste est toujours là.

## 0.75.0
- Onglet Logigramme : la scène du planning y est (cartes par niveaux, flèches avec leurs mots) ; revenir au Planning : rien n'a bougé.
- Tirer la carte Pad sur la carte Basse › « à la fin de Basse » › tout de suite : la flèche change ; dans le planning, le Pad est maintenant collé à la fin de la Basse.
- Tirer Batterie sur une carte qui l'attend : refusé avec le message.
- Choisir Pad, « + Boucle après » : la nouvelle carte arrive sous le Pad, liée « à la fin de Pad » ; dans le planning, elle suit.
- Lecture depuis le logigramme : les cartes qui jouent sont entourées.

## 0.74.0
- Scène avec Batterie (mes. 1-8) et Basse (mes. 3-8) : lecture ; la barre avance ; on entend la basse entrer à la mesure 3, au tempo ; pas de clic aux débuts et fins.
- Pendant la lecture, revenir au jam (bouton retour) : la scène s'arrête, les 4 boucles se relancent normalement, leurs effets reviennent.
- Un clip Batterie en 4 morceaux, break avec un effet : l'effet s'entend sur le break seul, puis s'éteint avec sa queue.
- 5 lignes avec effets : message « 1 ligne joue sans effet ».
- Scène 1 « 2 fois » + « Passer à la scène suivante », scène 2 non vide : après deux passages, la 2 enchaîne sans trou ; la puce de la scène 2 s'allume.
- Pendant la scène 1, toucher la puce de la scène 2 avec « Passage : fin de mesure » : elle prend la suite à la mesure suivante ; avec « Tout de suite » : immédiatement.
- Une boucle de 7 s posée sur 4 mesures à 120 BPM (8 s) : jouée étirée ; une boucle de 2 s sur 4 mesures : jouée telle quelle puis silence.
- Mixeur : le volume de la tranche Boucles agit sur la scène ; Diagnostic : charge audio raisonnable.

## 0.73.1
- Une scène faite en 0.73.0 s'ouvre : chaque bloc est là, un seul morceau.
- Fiche d'un clip Batterie › « + Ajouter un morceau » : un break de 1 mesure, puis une reprise, puis la batterie : le bloc montre 4 segments ; un clip lié « à la fin de » glisse d'autant.
- Ouvrir le break : Effet › choisir un effet ; le nom de l'effet apparaît sur son segment. Monter, descendre, dupliquer, retirer un morceau.
- « Même effet sur tous les morceaux » : chaque segment porte le même nom d'effet.

## 0.73.0
- Réglages › Audio › Scènes : l'écran s'ouvre sur « Scène 1 » vide ; le panneau des 4 boucles n'a pas bougé.
- Toucher la case ligne 1, mesure 1 : la banque par famille ; choisir un Drum : bloc de sa couleur, durée en mesures.
- Poser une Basse en mesure 3 ligne 2, puis Lier… › avec Batterie › 2 mesures après : elle reste en mesure 3 ; déplacer la batterie : la basse suit.
- Tirer le bord droit d'un bloc choisi : il s'allonge ; une boucle liée « à la fin de » glisse.
- Poser deux blocs sur la même ligne et les mêmes mesures : l'autre change de ligne.
- « ⋯ » : renommer, 4 fois, scène suivante. « + » : une scène 2, puis revenir sur la 1.
- Enregistrer le projet, le rouvrir (ou en ouvrir un autre puis celui-ci) : les scènes reviennent.
- Le bouton lecture et l'onglet Logigramme disent « étape suivante ».

## 0.72.0
- Jouer 5 minutes avec l'émulé, 2 boucles et 3 effets : comparer les craquements (Diagnostic : « xruns », charge audio) avec la 0.71 sur le même réglage. On attend autant ou moins de coupures, surtout en touchant l'écran (mixeur, pad) pendant le jeu.
- Éteindre et rallumer la machine pendant que la radio ou une boucle joue : pas de blocage, un court silence au plus.
- Enregistrer 30 s (mix + boucles) : fichiers complets, sans trou.
- Motion désactivé dans Ma session : sur le pad d'effets, REC enregistre une motion et elle se rejoue.

## 0.71.2
- Après la mise à jour : le panneau Motion a disparu des panneaux du haut ; Ma session › Motion est décoché ; le cocher (puis rouvrir l'app, c'est une page) le fait revenir avec ses anciens mouvements.

## 0.71.1
- La fenêtre d'enregistrement propose Brouillon, Jam et Song en plus ; un enregistrement en Jam est dans Musique/FM1 Mix/Jam ; la banque les compte.

## 0.71.0
- Enregistrer 5 s, arrêter : la fenêtre demande le nom ET une famille ; choisir Drum, enregistrer : le fichier est dans Musique/FM1 Mix/Drum (gestionnaire de fichiers). Le prochain enregistrement propose Drum d'office.
- « Enregistrer et découper » et fermer la fenêtre (retour) gardent le son dans la famille choisie.
- Réglages › Audio › Banque de sons : les familles comptent les sons ; ouvrir Drum, toucher le son : durée, tempo, mesures ; le reclasser dans Basse ; il apparaît sous Basse.
- Une boucle qui joue un son : le reclasser ne l'interrompt pas, la boucle le retrouve.
- Chercher « dru » : trouve le son quelle que soit la famille. Renommer, supprimer.
- Un ancien enregistrement (avant 0.71) est dans « À classer » ; essayer de le ranger dans une famille (peut être refusé par Android s'il vient d'une ancienne installation).
- Boucle › choisir un son : les sons sont groupés par famille.

## 0.70.7
- PANEL MIDI : brancher LOOM8-Remote 0.25-pm1 et Skiff-Remote en USB : le panneau est prêté comme avant (et plus vite pour LOOM-8).
- Bluetooth : activer « PANEL MIDI par Bluetooth », connecter un FM-1 PANEL MIDI en Bluetooth (si ton FM-1 le permet) : « PANEL » apparaît. Désactivé : rien ne change, un contrôleur Bluetooth ordinaire n'est pas dérangé.
- Firmwares › Mettre à jour la liste : LOOM8-Remote 0.25-pm1 et Skiff-Remote 2.7.2-pm1 apparaissent ; chaque fiche a « L'installer sur le FM-1 » qui ouvre sa page (LOOM8-REMOTE/install, SKIFF-REMOTE/webapp/installer).
- Flasher chacun depuis l'app ; pour LOOM-8, vérifier les kits d'usine après (sinon repasser par la page).

## 0.70.6
- Ma session › Effets : choisir 7, lancer 4 effets ou plus, vérifier qu'ils jouent ; le filet coupe le dernier si le son sature.
- MIDI reçu : « Retenir les CC » : tourner un potard du FM-1 hors panneau, l'émulé ne bouge pas ; en mode panneau il suit.

## 0.76.1
- Scènes sans FM-1 allumé : lecture › après 1,5 s le message « Pas de son : le moteur audio est éteint » apparaît et la scène s'arrête. Avec le FM-1 allumé : le son sort.
- Scène muette ou immobile : après 1,5 s une fenêtre « Pas de son » dit pourquoi et donne des chiffres (état, mesure, appels du moteur, sons chargés).

## 0.77.0 — planning : icônes et mini-volets
- Sous le titre : 4 icônes de scène (↻ répétition, ⏭ après la scène, ⇄ passage vers une autre scène, ♩ tempo avec −5/−1/−0,1/+0,1/+1/+5). Chacune ouvre un mini-volet en bas, l'écran reste visible.
- Carte du bloc choisi : 🔗 lier · 🎛 effet et geste au pad · 🔊 volume du clip · ⏱ durée et passages · 📄 fiche complète · 🗑 retirer. Un clip à plusieurs morceaux propose d'abord le choix du morceau.
- Le menu « ⋯ » (renommer, supprimer la scène) et la fiche complète restent.
- Aucun changement du moteur ni du format du projet.

## 0.77.1 — icônes dessinées
- Les icônes du planning (en-tête et carte du bloc) sont dessinées, plus d'emojis. Vérifier leur lisibilité et leur taille.

## Test audio des scènes (à faire en premier)
1. Écran principal : allumer le FM-1, volume général au milieu, piste « Boucles » du mélangeur active et à 100 %.
2. Scènes › nouvelle scène › toucher une cellule vide › choisir un son de la banque (une boucle de 2 ou 4 mesures).
3. Lecture. Attendu : le son sort, la tête de lecture avance. Sinon la fenêtre « Pas de son » donne la cause : noter son texte et les chiffres.
4. Ajouter une 2e boucle sur une autre piste, lier « avec la 1re », relancer : les deux jouent ensemble en place.
5. 🎛 effet sur un bloc › choisir un effet : audible. ● Enregistrer un geste au pad : rejoué au passage suivant.

## 0.77.2 — chiffres de diagnostic en plus
- La fenêtre « Pas de son » donne aussi : appels joués, position (en milliers d'images), appels du moteur depuis le lancement. Si « depuis le lancement » vaut 0, le moteur audio est bloqué ; sinon la scène ne progresse pas.

## 0.78.0 — le son d'un morceau, l'enregistrement du geste en boucle
- Carte du bloc : l'icône « volume » devient « son » (forme d'onde). Elle ouvre un mini-volet : morceau (si le clip en a plusieurs), volume (0 à 150 %, curseur continu), panoramique, transposition (−24 à +24 demi-tons), vitesse (×¼ à ×4, hauteur inchangée, ÷2 ×1 ×2), lecture de la boucle (Boucle, Une fois, Inversée, Au hasard, Glitch), « Autre tirage » pour Au hasard et Glitch, « Découper ce son… » (ouvre le slicer sur le son). Toucher une valeur la remet à zéro.
- Les changements s'entendent au prochain lancement de la scène (la scène en cours ne change pas).
- Une fois : le son garde sa longueur et ne se répète pas. Boucle : il se répète sur la durée du morceau (utile avec la vitesse ×2).
- Enregistrer un geste (🎛 › ● Enregistrer) : la scène tourne en boucle de la mesure qui précède le morceau à sa fin ; chaque tour est une prise, « Garder » retient la dernière. « Arrêter » coupe.
- À écouter : transposition +7 / −5 sans changer la durée ; vitesse ×2 (le son se répète deux fois) ; Inversée ; Au hasard / Glitch avec « Autre tirage » ; Une fois sur un coup de batterie.
- Étape 2 (à faire) : enveloppe ADSR avec release long, égaliseur.

## 0.79.0 — enveloppe et égaliseur par morceau (étape 2)
- Icône « son » › trois onglets : Son, Enveloppe, Égaliseur.
- Enveloppe : attaque et déclin (0 à 10 s), maintien (0 à 100 %), relâchement (0 à 30 s). « Sur tout le morceau » ou « À chaque passage ». Le relâchement continue le son après la fin du morceau, par-dessus ce qui suit sur la ligne.
- Égaliseur : graves (200 Hz), médiums (fréquence réglable de 150 Hz à 6 kHz), aigus (4 kHz), ±18 dB.
- À écouter : une attaque de 2 s sur une nappe ; un relâchement de 10 s en fin de scène ; graves −18 dB sur une batterie ; médiums +6 dB vers 2 kHz sur une voix.
- Limite : le relâchement est coupé quand la scène repart du début ou s'arrête.

## 0.80.0 — le panneau Son comme la maquette
- Onglet Son : les 5 modes en tuiles à icône (Boucle, Une fois, Inversée, Hasard, Glitch) ; tuiles « Découper ce son… » et « Autre tirage ».
- Onglet Enveloppe : la courbe ADSR, ses 4 points à tirer au doigt (attaque ; déclin et maintien ; maintien ; relâchement), le trait « fin du morceau » ; les curseurs suivent ; préréglages Plat, Fondu d'entrée, Coup, Longue queue.
- Onglet Égaliseur : la courbe réelle des filtres, 3 points de couleur (haut/bas = gain ; médiums : gauche/droite = fréquence) ; 3 cartes de bandes (toucher = ses curseurs) ; préréglages Plat, Moins de boue, Présence, Téléphone.
- Geste au pad : barre « mesure d'avant / morceau » avec la tête de lecture ; « ● Enregistrement · prise N · mesure X » ; la prise précédente reste en trace pâle sous la prise en cours.
- Vérifier : tirer un point de courbe ne fait pas défiler le volet ; les icônes des tuiles sont lisibles.

## 0.80.1 — CORRECTIF : la scène est enfin lue
- Cause trouvée grâce au diagnostic : en ouvrant l'écran Scènes, l'écran principal passait en arrière-plan et éteignait le FM-1 émulé et le moteur audio. La scène démarrait sur un moteur arrêté.
- Maintenant, tant que l'écran Scènes est devant, la machine reste allumée. Si l'app part en arrière-plan depuis Scènes, la scène s'arrête et la machine s'éteint ; elle se rallume au retour.
- À tester : Lecture → le son sort, le curseur avance. Retour à l'écran principal : le FM-1 joue toujours, sans redémarrer. Bouton accueil depuis Scènes puis retour : la machine se rallume.

## 0.81.0 — écouter en construisant
- Panneaux Son, Durée, Effet : tuile « ▶ Écouter le morceau » (le morceau seul, en boucle) ; « ▶ Écouter le clip » quand il a plusieurs morceaux (ses morceaux à la suite, en boucle). La même tuile devient « ■ Arrêter ». Changer de morceau pendant l'écoute fait écouter le nouveau.
- À la volée : tout changement (curseur, courbe, mode, préréglage, déplacement d'un bloc…) est entendu ~0,3 s après, sans repartir du début (la lecture reprend à la même mesure). Vaut pour l'écoute d'un morceau et pour la scène entière.
- Isoler : nouvelle icône casque sur la carte du bloc. Un ou plusieurs clips isolés : seuls eux jouent, les autres sont grisés et gardent leur place. Sous Lecture : « Écoute : N clip(s) isolé(s) » et « Tout » pour tout réentendre. Les isolements ne sont pas enregistrés dans le projet (séance seulement).
- À écouter : régler l'ADSR en écoutant un morceau ; tirer la courbe d'égaliseur en écoutant ; isoler batterie + basse puis « Tout ».

## 0.81.1 — diagnostic du son, sans fausse alerte
- La fenêtre « Pas de son » mesure maintenant le niveau pendant une seconde entière, à trois étapes : la scène (avant effets) → la piste Boucles → la sortie. Elle dit où le son se perd.
- Elle n'arrête plus la scène quand c'est seulement un silence (début vide, batterie entre deux coups) : la scène continue, on peut écouter plus loin.
- À tester : lancer la scène, écouter jusqu'au drone (mesure 4). Si la fenêtre apparaît, noter la ligne « niveaux ».

## 0.82.0 — deux éditions, panneau d'accords, raccourci des réglages
- Deux zips : FM1 Mix (sans scènes) et FM1 Mix Scènes. Même appli : l'une remplace l'autre. « À propos » dit « · Scènes » pour la seconde. Dans FM1 Mix, Réglages › Audio n'a plus « Scènes » ; un projet avec scènes, ouvert puis réenregistré, les garde.
- Accords : touches carrées simples, l'accord seul en petit en bas ; la touche jouée a son contour éclairé (plus de LED) ; la touche attendue par la progression, un contour en pointillés. Pastilles du haut : à plat, leurs couleurs ; HOLD allumé = contour éclairé.
- Au-dessus du joystick : la direction tenue (« ↗ Bluesy »), rien au repos.
- Noms des directions comme la référence : Rêveur, Maj/Min, Bluesy, Sombre, Jazzy, Doux, Ouvrir, Luxuriant. ↗ Bluesy = 7e de dominante aussi sur un accord mineur (Dm → D7).
- Liste des gammes : « Nom (style) », ex. « Dorien (funk, house) ».
- Palettes : Réglages des accords › Couleurs du panneau : Origine, Nuit, Pastel, Ambre, Tropical.
- Bouton ⋮ en haut à droite : un petit onglet de tuiles sous le bouton (le tiers de l'écran), plus la grande fenêtre. « Tout ouvrir » = le menu complet. Une tuile ouvre sa page (retour = le menu complet). Toucher à côté ferme.

## 0.83.0 — les réglages rangés (audit)
- Menu Réglages : 4 groupes, 9 entrées. Machine : Firmware (émulé, flasher, puce flash), Projets et sons (projets, banque de sons en tête, fichiers audio, réinstaller). Son : Son et mixage (sortie + mixeur sur une page), Enregistreur. Jeu : Tempo et sources (qui mène, horloge du FM-1 maître, sources, radio), MIDI et contrôleurs, Écran de jeu (panneaux, piano/pads/faders/accords, effets du pad, notes des touches, potards, retour des effets). Session : Ma session (compositions, latence et vitesse par composition, aide du processeur ADPF), À propos (Atelier : vitesse à la main, cœur 1 sur son fil, mesures, diagnostic).
- Toujours actifs, plus de case : filtres 64 bits, calcul 64 bits, cœur 1 accéléré ; filet « couper le dernier effet » ; reconnaître les claviers ; garder le tempo si celui qui mène se tait.
- Restent manuels : ADPF (Ma session), latence et vitesse de l'émulateur (dans les compositions).
- Raccourci ⋮ : tuiles mises à jour (Banque, Tempo, Écran de jeu, Atelier).
- À vérifier : le son et la charge sur un firmware gourmand (Shrub), maintenant que les 3 accélérations sont actives d'office.

## 0.87.1 — effets : stutter, tape stop, Texture, reverbs
- [ ] `0.87.1` **[téléphone]** Stutter : monter le doigt accélère les répétitions progressivement sur toute la hauteur du pad (plus de ronflement dès le bas), sans passer sous 1/16 de la tranche.
- [ ] `0.87.1` **[téléphone]** Tape stop : la chute en hauteur se fait sur toute la hauteur du pad (bas : léger ralentissement, haut : arrêt complet, sur les ~7 % du haut).
- [ ] `0.87.1` **[téléphone]** Texture (granulaire) : audible sur tout le pad, plus présente (moins de son sec), position de lecture plus en arrière. Dire si ça sonne enfin « granulaire ».
- [ ] `0.87.1` **[téléphone]** Hall et Ressort : audibles dès le bas du pad ; on entend la différence entre eux et Nuage diffus.
- [ ] `0.87.1` **[téléphone]** Cosmos et Reverb rétro : plus de saturation en haut du pad (niveau plus bas, résonance 0,8 au lieu de 0,95). Vérifier sur un son fort.

## 0.87.0 — réglages avant la version publique
- [ ] `0.87.0` **[téléphone]** Vider une boucle d'un emplacement : transposition, calage, ADSR, pan, EQ, niveau… tout revient aux valeurs d'un emplacement neuf (l'effet et le mouvement de la boucle restent).
- [ ] `0.87.0` **[téléphone]** « Cœur 1 sur son fil » n'est plus dans l'Atelier : toujours actif. Vérifier à 120 et 240 MHz sur un firmware gourmand : pas de craquement.
- [ ] `0.87.0` **[téléphone]** Enregistreur : un seul choix « Enregistrer le micro » (micro branché sinon celui du téléphone), fichier séparé « nom - micro ». Plus de « ma voix dans le mix ».
- [ ] `0.87.0` **[téléphone]** Toucher la pastille % CPU du bandeau ouvre l'Atelier (vitesse de l'émulateur).
- [ ] `0.87.0` **[téléphone]** Panneau d'effets : tap sur la pastille BPM = TAP ; maintenir 0,7 s = potard 40-240, glisser puis relâcher garde la valeur ; double tap = BPM de départ. Pas de potard en synchro MIDI.
- [ ] `0.87.0` **[téléphone]** Menu des raccourcis : une colonne, « Ma session » en premier, « Tout ouvrir » en dernier, défilement si l'écran est petit.
- [ ] `0.87.0` **[téléphone]** Écouter une prise enregistrée et la comparer au direct : noter si l'écart de tonalité persiste (aucune cause trouvée dans le code : même EQ, même fréquence).

## 0.86.0 — exporter un son en FLAC, AAC ou Opus
- [ ] `0.86.0` **[téléphone]** Banque de sons › un son › « Exporter une copie » : FLAC, AAC 256/192/128, Opus 160/128/96, chacun avec sa taille estimée.
- [ ] `0.86.0` **[téléphone]** Les copies vont dans Musique/FM1 Mix/Export, au même niveau que Drum, Basse… (le dossier est créé au premier export).
- [ ] `0.86.0` **[téléphone]** Fin d'enregistrement : la fenêtre du nom propose « Exporter aussi » (Pas d'export par défaut) et, si un format est choisi, « Supprimer le WAV après l'export ». Enregistrer, puis le message annonce l'export. Le choix est retenu pour la prise suivante.
- [ ] `0.86.0` **[téléphone]** Avec la suppression cochée : le WAV disparaît de la banque après un export réussi ; Android peut demander une confirmation. Un WAV joué par une boucle est gardé (message).
- [ ] `0.86.0` **[téléphone]** Prise à plusieurs sources (plusieurs fichiers) : un export par fichier.
- [ ] `0.86.0` **[téléphone]** Banque › un son : message « Export en … », puis « nom · taille, à côté du son ». Le fichier est dans le même dossier de famille (Fichiers › Music › FM1 Mix › famille), l'original WAV est intact.
- [ ] `0.86.0` **[téléphone]** Lire chaque copie dans un lecteur (FLAC, .m4a, .ogg) : durée juste, pas de craquement ni de décalage de hauteur (surtout l'Opus, rééchantillonné à 48 kHz).
- [ ] `0.86.0` **[téléphone]** Envoyer le .m4a par WhatsApp ou le lire sur un autre téléphone. Un jam long (30 Mo) : l'export aboutit en quelques secondes, sans bloquer l'écran.
- [ ] `0.86.0` **[téléphone]** Un son en mono, un son très court : l'export marche. Les copies apparaissent dans Fichiers audio (pas dans la banque, qui ne montre que les WAV).

## 0.85.0 — catalogue des firmwares : supprimer, trier, filtrer par auteur
- [ ] `0.85.0` **[téléphone]** Catalogue (bouton fourche) : un firmware installé a un petit ⋮ après sa pastille. Il ouvre un mini-volet : Lancer, Flasher, Fiche, et « Sur le téléphone · taille » avec Supprimer (et Effacer sa mémoire s'il en a une).
- [ ] `0.85.0` **[téléphone]** Supprimer : une confirmation, puis la ligne repasse à « Installer · taille ». Le relancer : sa mémoire revient.
- [ ] `0.85.0` **[téléphone]** Le firmware en cours : Supprimer refuse (« lance d'abord un autre firmware »).
- [ ] `0.85.0` **[téléphone]** Un fichier à toi (.fwsc importé) : même ⋮, Supprimer le retire de la liste.
- [ ] `0.85.0` **[téléphone]** ⇅ au début des filtres : Nom, Lancés récemment, Sur le téléphone d'abord, Auteur, Genre, Plus légers, Moins gourmands. Le choix reste après fermeture.
- [ ] `0.85.0` **[téléphone]** « Auteur ▾ » : la liste des auteurs ; en choisir un ne garde que ses firmwares ; la pastille « Nom ✕ » l'enlève.
- [ ] `0.85.0` **[téléphone]** Fiche d'un firmware : la ligne Auteur se touche et ramène au catalogue filtré sur cet auteur.
- [ ] `0.85.0` **[téléphone]** Catalogue : une petite miniature carrée (34 dp) au début de chaque ligne du Hub ; vide si le Hub n'en a pas. Elles se chargent au fil de l'eau, puis restent sans réseau. Hors ligne : cases vides, rien ne plante.
- [ ] `0.85.0` **[téléphone]** Après « Mettre à jour la liste » : les lignes montrent « ↓ 19 065 » (installations du Hub) ; la fiche montre Installations (dont cette semaine), Étoiles GitHub, Publié le. Tris Plus installés, Tendance, Étoiles GitHub, Plus récents.

## 0.84.0 — l'onglet Astuces
- Réglages › Session › Astuces (et la tuile « Astuces » de l'onglet ⋮). En tête, « Comment faire » : jouer l'émulé depuis ton FM-1 (Remote), changer de firmware, sauver avant de désinstaller, composer sa session, brancher un clavier ; « Construire une scène » dans l'édition Scènes seulement.
- Puis « Gestes et raccourcis » : Naviguer (9), Jouer (9), Effets et motions (7), Boucles, enregistrement, slicer, banque (11), FM-1 branché, MIDI, firmwares (8) ; Scènes (7) dans l'édition Scènes.
- Chaque astuce : pictogramme du geste à gauche (rond toucher, deux ronds double appui, arc appui long avec sa durée, flèche glisser, deux points deux doigts, boîtier FM-1), l'endroit et l'effet au milieu, la mini-carte de l'écran à droite (zone en ambre). Lecture seule.
- À vérifier : lisibilité des pictogrammes, exactitude de chaque astuce.
