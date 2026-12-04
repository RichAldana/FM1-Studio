# To-do list de FM1 Mix

Dernière mise à jour : 29 novembre (version en cours : 0.52.0 ; le tableau « Reste à faire » ci-dessous est le plus récent, les tableaux par thème gardent quelques lignes anciennes). Elle remplace l'ancienne liste « Sujets en suspens »
(`EN-SUSPENS.md`), dont tout le contenu est repris plus bas, regroupé par thème.

## Reste à faire au 29 novembre (0.52.0), par priorité

**Ce qui reste à modifier**

| Priorité | Sujet | Remarque |
|---|---|---|
| **P1** | Reprendre le fork de Skiff (Skiff-Remote) ; puis le publier (pas à pas : `docs/PUBLIER-UN-FIRMWARE.md`) | le fork est parti d'une version plus récente que la 2.7.1 : le firmware ne marche pas ; voir la fiche plus bas ; besoin du lien du fork |
| **P1** | Faire confirmer les licences par une personne | MPL-2.0 dans un projet GPL-3.0 (`Fm1Ota.kt`, m-bootloader, `panel_link.c`), licences affichées pour LOOM8-Remote et Skiff-Remote, droits de la radio web |
| **P2** | Alignement des deux FM-1 : l'afficher seulement si un FM-1 est branché | petit (toujours visible dans Sortie depuis 0.51) |
| **P2** | Version « release » de l'app et mesure du processeur ; clé de signature privée | marge de calcul donc files plus courtes ; changer de clé oblige à désinstaller une fois |
| **P2** | Mon interface : chiffrer le gain réel par fonction | à partir des rapports de Mesurer (« Toutes les fonctions » contre « Jeu minimal »), puis remettre des ms par fonction |
| **P2** | Retravailler les FX | attend ton inventaire (effets à retrouver, ceux qui sonnent mal) |
| **P2** | Petites choses : « prototype » → « bêta » dans la vidéo, lien du fork de Skiff | la vidéo n'est pas dans le dossier |
| **P3** | Pastilles « quand ça agit » sur les pages hors racine (Sources, boucles…) | racine, Avancé, Ma session et firmwares sont faits |
| **P3** | À propos : titres repliables | |
| **P3** | Mon interface : pages retirées sans rouvrir l'app ; bandeau, faders et images par seconde comme choix ; « un seul effet à la fois » ; coût de Motion | |
| **P3** | Latence : alignement automatique (idée 4), appuis datés (5), limiteur à anticipation (13, à décider) | |
| **P3** | Effets sur le FM-1 quand le son sort sur le FM-1 (E2) | attend un essai sur le vrai FM-1 |
| **P3** | Deuxième émulateur, sources multiples (jusqu'à 4 FM-1), choix du FM-1 à flasher | gros ; après les mesures |
| **P3** | Audit des écrans de jeu (hors réglages) ; audit 3, volet téléphone | l'audit des menus de réglages et celui des menus firmware sont faits (0.51, 0.52) |
| **P3** | Mises à jour dans l'app, page d'installation, Obtainium | |
| **P4** | Axe du pad XY trop sensible ; autres formats de boucles ; Ableton Link, pression du doigt ; émulé à la demande, retour arrière, sortie USB par le pilote de l'app, émulateur plus rapide | à mesurer ou à creuser avant de décider |
| **P4** | Le test « Chordism en premier » du catalogue échoue (tri par nom) | sans effet sur l'app |

**Les essais à mener** sont dans `TESTS-A-FAIRE.md`, classés P1 à P4 (reclassés en 0.52) :
- **P1** : rapports de Mesurer (machine seule, en jouant, autre horloge) ; **0.49 : sortie vers le FM-1 d'abord, puis le rapport AAudio** ; **0.50 : « Toutes les fonctions » contre « Jeu minimal »** ; 0.48 : FM-1 branché 10 minutes.
- **P2** : le vrai FM-1 (flasheur, Skiff-Remote, LOOM8-Remote) ; **menus remaniés 0.50.1 à 0.52** (racine, Ma session et la migration des anciens profils, flasher le FM-1 avec recherche et M-VAVE d'origine, Mes fichiers après réinstallation) ; **le nom des paquets des releases de LOOM8-Remote et Skiff-Remote**.
- **P3** : le jeu en séance (enregistrement armé, boucles, tempo, effets, chaîne, faders, claviers, pads, radio web, découpeur).
- **P4** : confort (logo, STOP général, messages d'info, égaliseur, granulaire), questions à me répondre.

## Comment la lire

**Priorités**
- **P1** : à faire en premier. Un bug qui gêne, un petit geste rapide, ou une vérification qui bloque la suite.
- **P2** : ensuite. Une fonction utile, ou une base dont d'autres dépendent.
- **P3** : plus tard. Une grosse fonction, qui demande d'autres choses avant.
- **P4** : à creuser ou à mesurer avant de décider si on le fait.

**Tailles** (mon estimation d'après le code, pas une mesure) : **petit** (un correctif ou un bouton), **moyen**
(une fonction dans une version), **gros** (plusieurs versions, ou une partie à refaire).

**Comment j'ai classé** : d'abord ce qui est cassé ou à vérifier ; puis les gestes rapides qui servent tout de suite ;
puis les bases dont plusieurs idées dépendent (le choix du master, le modèle de sources) ; en dernier les grosses
idées, et celles qu'il faut d'abord mesurer. Tout ça se rediscute : c'est une proposition.

**Les essais à faire sur le téléphone et le FM-1** pour chaque version livrée sont dans `TESTS-A-FAIRE.md`.

## Ordre de travail proposé

| Lot | Contenu | Pourquoi dans cet ordre |
|---|---|---|
| **1. Correctifs et gestes rapides** | firmware importé absent de la liste ; poignées du découpage ; croix supprimer des boucles ; ordre des pages ; double tap EQ ; bouton STOP général ; messages d'info en haut ; sensibilité du pad et des potards | tout est petit, et chaque point se voit tout de suite à l'usage |
| **2. Enregistrement et boucles** | enregistrement armé avec durée en mesures ; armement des boucles par appui long ; ADSR ; modes glitch et random | la suite de ce qu'on joue au quotidien ; peu de dépendances |
| **3. Master, horloge et mixage** | choisir qui est le master ; appairage des boucles à l'émulé ou au FM-1 ; panoramique par source | le choix du master est la base de l'appairage par boucle |
| **4. Effets** | stutter et retravail des FX ; chaînage et sens de lecture ; retour d'effet | demande d'abord de trancher des questions (voir plus bas) et d'écouter sur le téléphone |
| **5. MIDI et firmwares** | reconnaître n'importe quel clavier ; Skiff-Remote et LOOM8-Remote dans le gestionnaire ; panneau de faders et profils | les profils de CC servent à la fois aux claviers et aux faders |
| **6. Grosses fonctions** | modèle de sources et multi-sources ; deuxième émulateur et test de faisabilité ; bandeau pads ; dessin de la forme d'onde ; profils de session | elles se touchent (sources, émulateurs, charge) : mieux vaut les faire ensemble, après les lots précédents |

**En parallèle, et à ta main** : les vérifications sur le vrai FM-1 (tableau B ci-dessous) et la confirmation des
licences par une personne. Elles ne dépendent pas du code, et certaines font gagner du temps (un défaut trouvé tôt).

## Vue d'ensemble par thème

### A. Bugs et correctifs

| Sujet | Priorité | Taille | Remarque |
|---|---|---|---|
| Un firmware importé n'apparaît pas dans la liste | **P1** | petit | décidé : copier le fichier dans `Documents/FM1 Mix/Firmwares` à l'import, avec un suffixe si le nom existe déjà |
| Poignées du découpage des boucles : les descendre sous la forme d'onde | **P1** | petit | |
| ~~Granulaire (Texture, Boucle granulaire) sans effet audible~~ (corrigé en 0.29.4) ; repasser les autres effets | **P2** | moyen | à confirmer à l'oreille ; les autres effets restent à repasser |
| Potards : sauts de valeur (au doigt et en PANEL MIDI) | **P2** | moyen | 0.29.4 : « tous » coché d'office, crans rejoués au rythme tourné ; à confirmer sur le FM-1 ; reste les quarts de cran (demande un changement dans fm1-emu) |
| Un axe du pad XY trop sensible | P4 | petit | mis de côté par Richard (28 novembre) ; lequel et sur quel effet : à voir plus tard |
| ~~Messages d'info du bas (logo Android) à passer en haut, comme le diagnostic~~ (fait en 0.29.3) | fait | petit | même emplacement que le futur message du test de faisabilité |

### B. À vérifier sur le vrai FM-1 (c'est toi qui peux le faire)

| Sujet | Priorité | Remarque |
|---|---|---|
| Skiff-Remote 2.7.1-pm1 : la compilation sur GitHub, PANEL MIDI, **USB PLAY** | **P1** | USB PLAY est le plus incertain : le flux USB de sortie n'existait pas dans Skiff |
| 0.29 et 0.29.1 : crépitement (Horloge Auto, ADPF), MASTER du FM-1, horloge, LEDs | **P1** | avec les réglages conseillés ; le diagnostic montre l'état |
| Flasheur de firmware : jamais essayé sur un vrai FM-1 | **P1** | avec m-bootloader déjà là ou le script de secours sous la main, « Sauvegarder d'abord » coché |
| Licences : du code MPL-2.0 dans un projet GPL-3.0 (Skiff-Remote, `Fm1Ota.kt`, m-bootloader) | **P1** | à faire confirmer par une personne avant de diffuser largement |
| Envoi d'échantillons vers LOOM-8 (gelé) | P4 | à tester avec une banque sauvegardée d'abord |

### C. Boucles

| Sujet | Priorité | Taille | Dépend de |
|---|---|---|---|
| Croix rouge « supprimer » à la suite des options de chaque boucle | **P1** | petit | décidé : supprime directement, sans confirmation |
| Ordre des pages du milieu : émulateur, pad, séquenceur d'effets, boucles, enregistreur | **P1** | petit | |
| ~~Armement des boucles~~ | fait en 0.30 (Start, après N lectures) et **0.41** (appui long sur le numéro ouvre le départ ; départ « N mesures » ; au toucher ; sur une note, une note précise ou apprise ; seuil du son du FM-1) | | `loopStartGroups` dans `MainActivity.kt` ; la touche d'une boucle au repos agit au relâchement, pour laisser la place à l'appui long |
| ~~ADSR par boucle~~ | fait en 0.30 | | réglages de la boucle ; départ et arrêt seulement |
| ~~Appairage par boucle, tempo et lancement : l'émulé ou le FM-1~~ | fait en 0.31 | | réglages de la boucle › Horloge suivie (master, FM-1, émulé) |
| ~~Modes de lecture glitch et random~~ | fait en 0.30 | | puce ✦ de la boucle (RND, GLT) et réglages ; à régler à l'oreille |
| ~~Transposer une boucle en gardant la durée~~ (lot D2) | fait en 0.46 | | Signalsmith Stretch (MIT) : demi-tons et centièmes dans les réglages de la boucle ; calculé hors du fil audio |
| **Idée en suspens (D1)** : transposer une boucle comme une platine (vitesse et hauteur liées) | en suspens | petit | décidé le 29 novembre : gardé pour plus tard ; lecture à vitesse fractionnaire, coût négligeable, voir `docs/LOT-D-faisabilite.md` §3 |
| ~~Suivre le tempo en étirant la boucle (time-stretch)~~ (lot D2) | fait en 0.46 | | option « Suivre le tempo » par boucle, tempo d'origine deviné de sa longueur ou tapé ; suit le tempo du master de l'app (pas encore celui de l'appairage par boucle) ; refait à chaque écart d'un demi-BPM |
| Lot D3 (option) : étirement en temps réel, pour un tempo qui bouge en continu | P4 | gros | seulement si la D2 ne suffit pas, et après une mesure de charge sur le téléphone |
| Autres formats (MP3, M4A), plusieurs groupes de 4 | P4 | moyen | |

### D. Enregistrement et sampler

| Sujet | Priorité | Taille | Remarque |
|---|---|---|---|
| ~~Bouton STOP général : arrête tout d'un coup~~ | fait en 0.29.3 | petit | arrête boucles, motions, enregistrement |
| ~~Enregistrement armé : démarre à la mesure suivante (tout en lecture) ou à la première note (tout à l'arrêt)~~ | fait en 0.30 | | |
| ~~Durée de l'enregistrement en mesures, ou sans limite~~ | fait en 0.30 | | page Enregistreur : 1, 2, 4, 8, 16 ou ∞ |
| ~~Choisir les sources enregistrées~~ | fait en 0.40 | | Réglages › Enregistreur › Contenu : mix, émulé, FM-1, boucles, à cocher ; un fichier par source ; grandira avec les sources multiples |
| ~~Slicer déplacé sur la page d'enregistrement~~ | fait en 0.41 | | « ✂ Découpeur » sur la page Enregistreur ; le bouton de la barre du haut est retiré (place pour le futur bouton du deuxième émulateur) |
| ~~Radio web comme source de l'enregistreur~~ | fait en 0.42 (radio web seulement) | | `RadioPlayer.kt`, `RadioStations.kt`, `StreamFrames.kt`, `native/src/radio.rs` ; MP3 et AAC (pas Ogg ni HLS) ; liste des plus écoutées du pays (répertoire radio-browser.info) + adresse libre ; **droits d'auteur à faire confirmer par un humain** ; `usesCleartextTraffic` activé pour les radios en http |

### E. Effets

| Sujet | Priorité | Taille | Remarque |
|---|---|---|---|
| Double tap sur un potard de l'égaliseur : retour à 0 | **P1** | petit | |
| Retravailler les FX (Elektron, Teenage Engineering, et les firmwares custom du FM-1 : surtout LOOM-8, Melodee, Sloop) | **P2** | moyen | le **stutter** est fait en 0.32 ; en attente de l'inventaire de Richard : effets à retrouver, et ceux qui sonnent mal ou ne servent à rien ; l'axe trop sensible est dans TESTS-A-FAIRE.md |
| ~~Ajouter un stutter~~ | fait en 0.32 | | effet Stutter (Glitch) : tranche rejouée, X = durée, Y = accélération puis hachage |
| ~~Retour à l'origine du pad : progressif ou immédiat~~ | fait en 0.32 | | Réglages › Effets › Retour à l'origine : selon l'effet, tout de suite, lent |
| ~~Au changement d'effet, le suivant garde la position des réglages du précédent~~ | fait en 0.32 | | la position du pad était déjà gardée ; en plus, un effet tenu par HOLD passe au suivant sans se couper |
| ~~Chaînage de patterns d'effet, avec sens (endroit, envers, ping-pong)~~ | fait en 0.33 | | bouton CHAÎNE sur la page Effets ; une suite de patterns de mouvement, écrite puis lancée, en boucle ou N fois, gardée dans le projet |
| ~~Dessiner la forme d'onde, interface à deux listes, oscilloscope~~ | fait en 0.45 (lot E, partie 2) | | `DrawnCurve.kt`, `CurveDrawView.kt`, `Motion.setDrawn` ; l'oscilloscope à gauche des deux rangées (type, effet) ; un tap : dessiner une courbe sur 1, 2, 4 ou 8 mesures, envoyée sur A B C D comme un pattern (CHAÎNE comprise) |
| Effets sur le FM-1 quand le son sort sur le FM-1 (lot E, partie 1 : E2) | P3 | gros | d'abord les effets d'envoi à retour mouillé (a) ; **attend un essai sur le vrai FM-1** (que sa sortie USB accepte le flux de retour, et le décalage) avant de coder |
| Encodeurs du FM-1 en PANEL MIDI non enregistrés dans le motion | P4 | moyen | |
| Pression du doigt sur Y, écran de debug, Ableton Link | P4 | gros | |

### F. Mixage, master et horloge

| Sujet | Priorité | Taille | Remarque |
|---|---|---|---|
| ~~Choisir qui est le master (FM-1 branché ou émulateur)~~ | fait en 0.31 | | Réglages › Qui donne le tempo ; tempo de l'émulé donné par l'app ou par son firmware ; le FM-1 branché peut suivre |
| ~~Panoramique réglable pour chaque source~~ | fait en 0.31 | | balance de la tranche boucles (Mixeur) et panoramique de chaque boucle ; l'émulé et le FM-1 avaient déjà leur balance |

### G. MIDI et contrôleurs

| Sujet | Priorité | Taille | Remarque |
|---|---|---|---|
| ~~Reconnaître n'importe quel clavier MIDI (Akai MPK Mini, MiniLab…)~~ | fait en 0.34 | | reconnu par son nom (profil `device` / `match`), sinon appris (Réglages › MIDI › Apprendre un clavier) ; à compléter : profils fournis pour d'autres modèles, quand on connaîtra leurs noms |
| ~~LOOM8-Remote au protocole PANEL MIDI commun~~ | fait côté code (0.40) | | patch `loom8-remote-maj.zip` : `panelmidi.c` répond au protocole commun (HELLO, PANEL, LEDS, état poussé) en plus de l'ancien ; **à pousser dans ton dépôt LOOM8-Remote, compiler, tester sur le FM-1** ; la CI lance `tests/run_tests.sh` (scénario 6 ajouté, non lancé ici : le sous-module `base` manque) |
| Profils fournis pour une **large liste de claviers et contrôleurs MIDI** (Akai, Arturia, Novation, Korg, Behringer, M-Audio, Native Instruments…) | P3 | moyen | **version petite faite en 0.47** : 11 profils de faders (QLC+, Arturia) + clavier MiniLab 3, voir README v0.47. **Reste** : les claviers dont la notice officielle donne les réglages d'usine (Launchkey Mini MK3, MPK mini Plus, MiniLab mkII, Korg, M-Audio… : les notices lues n'en donnent pas), le M-VAVE SMC-Mixer (faders en pitch bend : demanderait au panneau de lire le pitch bend), les pads du MiniLab 3 (type de message inconnu) ; mieux : un appareil en main, ou le nom copié par le message « clavier inconnu » |
| ~~Panneau de faders en bas, attribution des CC par appui de 1,5 s, double tap = origine~~ | fait en 0.35 | | 8 faders à l'écran, aussi pilotés par un contrôleur branché ; profils de faders nommés, envoyés, liés à un firmware : fait en 0.35.1 |
| ~~Profil de CC lié à un firmware (chargé à l'ouverture) et gardé dans le projet~~ | fait en 0.41 | | le profil de contrôleur et le mode MIDI sont dans le projet ; si le firmware a le sien et que les deux diffèrent, une fenêtre laisse choisir ; un profil disparu : celui du firmware est gardé, avec un message |
| **Idée en suspens** : scanner les CC d'un firmware, ou fiches de CC par firmware, **comme aide pour attribuer les CC des faders** | en suspens | gros | **décidé le 29 novembre : on laisse tomber pour l'instant.** Estimation : fiches à la main pour les 203 firmwares = des dizaines d'heures ; balayage automatique par l'émulateur = gros chantier, résultat sans noms ; le plus abordable serait les seuls firmwares utilisés (Skiff, LOOM-8, CoralFlower, Melodee, Sloop, Chordism), après un tri de ceux qui écoutent le MIDI. Voir « Question : l'app peut-elle scanner les CC… » plus bas |
| Dépôt automatique `fm1-panelmidi` | P4 | gros | |

### H. Firmwares et gestionnaire

| Sujet | Priorité | Taille | Remarque |
|---|---|---|---|
| **Mettre à jour Skiff-Remote : reprendre le fork** (signalé le 28 novembre, soir) | **P1** | moyen | le fork de Richard est parti d'une version de Skiff **plus récente** que la 2.7.1 sur laquelle les modifs PANEL MIDI avaient été faites : le firmware ne marche pas. Voir la fiche « Reprendre le fork de Skiff » plus bas |
| ~~Skiff-Remote et LOOM8-Remote connus d'office dans le gestionnaire~~ | fait (0.51.1) | | **fait dans le catalogue de l'émulé** (dernière release GitHub) ; reste : les voir aussi dans la liste de flash du FM-1 si ce n'est pas déjà le cas ; ancien statut : reporté (28 novembre) ; décidé : téléchargés depuis la dernière release GitHub |
| Choisir le FM-1 à flasher quand il y en a plusieurs | P3 | moyen | avec les sources multiples |
| ~~Garder le firmware flashé pour le remettre à l'identique~~ | fait en 0.41.1, avec avertissement avant d'écraser en 0.41.2 (remplace le téléchargement de la V15, retiré) | | Tout flash est déjà rangé dans Sauvegardes (« Flasher ce paquet… ») ; avant l'écriture, la page de vérification dit si le firmware actuel du FM-1 est dans la banque et, sinon, permet de donner son fichier (un FM-1 ne rend pas son firmware, seulement ses données). Le « Remettre le firmware M-VAVE » avec ton fichier reste |

### I. Sessions : plusieurs sources, deuxième émulateur, profils

| Sujet | Priorité | Taille | Dépend de |
|---|---|---|---|
| Mesurer le coût de chaque fonction (processeur puis latence) | **P2** | moyen | **outil fait en 0.36** (Réglages › Machine › Mesurer) ; les rapports de Richard restent utiles pour vérifier les limites, mais **le test de faisabilité n'en dépend plus** (0.40 : en direct, mêmes limites pour tous les téléphones) |
| ~~Modèle « sources » à une seule entrée, set-up gardé dans l'app et les projets~~ | fait en 0.37 | | `Sources.kt` ; Réglages › Sources et set-up ; reste à savoir si les FM-1 donnent un numéro de série (test à faire) |
| Sources multiples (jusqu'à 4 FM-1) : reconnaissance, horloge maître, sortie choisie | P3 | gros | le modèle de sources |
| ~~Test de faisabilité invisible avant de charger un émulateur (vert, orange, rouge)~~ | fait en 0.38, **en direct depuis 0.40** | | `Feasibility.kt` (`Live`) : fenêtre de 5 s en continu, limites communes (part d'un cœur, coupures de la dernière minute, chaleur Android), hystérésis, horloge conseillée ; reste : l'appliquer au deuxième émulateur quand il existera |
| Deuxième émulateur : page, entrées, bouton dans le bandeau | P3 | gros | choix du master, test de faisabilité |
| ~~Profils de session (3 sauvegardés) avec poids de latence des fonctions~~ | fait en 0.44 | | `SessionProfiles.kt` ; 3 profils types + 3 à toi ; le retard est connu (tampons 50/60 ou 20/25 ms), la charge est estimée de la dernière mesure, le reste « non mesuré » ; **le coût de chaque fonction est mesuré en 0.50** (`function_cost.rs`) ; reste : ADPF et l'effet de chaque fonction sur la file apprise, à mesurer sur le téléphone |

### J. Interface et identité

| Sujet | Priorité | Taille | Remarque |
|---|---|---|---|
| ~~Choix du bandeau : piano, pads de boîte à rythmes, ou les deux (swipe)~~ | fait en 0.39 | | `PadsView.kt` ; 16 pads numérotés de 4 en 4 qui appuient les touches du panneau (première touche réglable) ; à vérifier : sur quels firmwares ces touches sont bien les pas du séquenceur |
| ~~Nouveau logo (esprit Juno-6, sans clavier)~~ | fait en 0.39 (logo A choisi par Richard le 28 novembre) | | trois propositions dans `docs/logo/` (A en service) ; `python3 docs/logo/make_logos.py android b` change d'icône |
| Petites choses : « prototype » → « bêta » dans la vidéo, lien du fork, ligne de crédits | **P2** | petit | crédits et lien du dépôt faits en 0.39 (À propos) ; reste la **vidéo** (pas dans le dossier) et le **lien du fork de Skiff** (à me donner) |
| Vrai travail de design d'interface ; l'écran de l'émulé sur l'écran du FM-1 | P4 | gros | |

### K. Performance et distribution

| Sujet | Priorité | Taille | Remarque |
|---|---|---|---|
| Construire en version « release » et mesurer le processeur | **P2** | moyen | peut diminuer la charge ; à faire avant les grosses fonctions |
| Clé de signature privée (à la place de la clé de debug du dépôt) | **P2** | petit | changer de clé oblige à désinstaller une fois |
| Mises à jour dans l'app, page d'installation, Obtainium | P3 | moyen | |
| Rendre le choix LOOM-8 ou Skiff sur la page d'installation | fait | | page de choix livrée avec la 0.29.2 |

### M. Latence : toutes les idées (notées le 29 novembre)

Le but de Richard : **très peu de retard entre l'émulé et le FM-1**, et **entre l'appui (clavier, panneau) et le son**,
sur le FM-1 comme sur le téléphone, **sans retirer de fonction**. Détail chiffré : `docs/AUDIT-son-latence.md`.

| # | Idée | Où on en est | Gain attendu | Taille |
|---|---|---|---|---|
| 1 | Sortie téléphone à sa propre fréquence (48 kHz), par AAudio (rappel, MMAP quand le téléphone l'offre), le FM-1 restant en 44,1 kHz | **fait en 0.49** | le plus gros (Google : 160 ms contre 23 ms selon la façon d'ouvrir la sortie) ; à mesurer | gros |
| 2 | FM-1 branché : paquets USB de 2 ms au lieu de 8, et une file qui apprend les à-coups réels sous le réglage | **fait en 0.49** | 60 ms → environ 9 ms dans l'essai sur ordinateur | moyen |
| 3 | File de l'émulé apprise de la même façon sous le réglage (et redescente après les coupures, 0.48) | **fait en 0.49** | 50 ms → 20 ms dans l'essai sur ordinateur (le plancher du réglage normal ; 8 ms en latence basse sur un téléphone qui suit) | moyen |
| 4 | Alignement automatique émulé / FM-1 : un clic envoyé au FM-1, réécouté, le décalage réglé seul | à faire | l'écart entre les deux machines, sans réglage à la main | moyen |
| 5 | Appuis et notes datés : chaque événement joué avec exactement le même retard (moins de flottement) | à faire | régularité, pas moins de retard | moyen |
| 6 | Version « release » de l'app : le fil de l'interface coûte beaucoup moins, l'émulé a plus de marge | à faire (section K) | marge, donc files plus courtes | petit |
| 7 | Garder l'émulé sur un gros cœur (ADPF ou affinité), tranches d'émulation plus courtes | ADPF en essai depuis 0.20 | marge | petit à moyen |
| 8 | **Émulé à la demande** de la sortie (il calcule dans le rappel, sans file d'avance) | idée | la file de l'émulé tombe à 1 ou 2 rafales de sortie | gros, risqué tant que la charge est à 80 % |
| 9 | **Retour arrière** (comme le « rollback » des jeux en réseau) : l'émulé prend de l'avance avec des instantanés de son état, et revient en arrière quand on appuie | idée | presque plus de retard d'appui, avec la sécurité d'une file | très gros ; demande un émulateur 2× plus rapide que le temps réel |
| 10 | Sortie vers le FM-1 par le pilote de l'app (USB isochrone OUT), comme l'entrée | idée | maîtrise des deux sens, plus de rééchantillonnage ni de tampon Android ; base des sources multiples (lot F) | gros |
| 11 | Émulateur plus rapide (JIT de fm1-emu, second cœur du FM-1) | idée, dans fm1-emu | marge, donc files plus courtes | gros |
| 12 | Côté matériel : casque filaire ou sortie USB-C plutôt que Bluetooth (100 à 300 ms) ; en mode insert de LOOM-8, le son du FM-1 ne passe pas par le téléphone | conseil | énorme pour le Bluetooth | — |
| 13 | Limiteur à anticipation (piste 4 de l'audit) : **ajoute** 3 ms ; à peser contre la latence | à décider | qualité, pas latence | petit |

### L. Audits (demandés le 28 novembre)

| Sujet | Priorité | Taille | Remarque |
|---|---|---|---|
| **Grand audit des écrans de jeu (hors réglages) pour rationaliser les menus et les fonctions** | P4 | gros | **Séparé de l'audit des menus de paramétrage ci-dessous : ici seulement ce qu'on touche en jouant (pages, boutons, feuilles du jeu : mixeur, pads, boucles, effets, Motion, enregistreur, panneau FM-1), jamais Réglages.** Passer en revue : ce qui est en double, ce qui est rarement utile, ce qui est mal rangé, ce qui peut être fusionné ou retiré ; une carte des menus avant/après proposée à Richard avant toute modification. À faire avec la refonte du design (section J), de préférence après les lots B à E pour auditer l'application complète |
| **Grand audit de la qualité sonore et de la latence** | P4 | gros | **Volet ordinateur fait le 29 novembre : `docs/AUDIT-son-latence.md`** (mesures, pistes chiffrées, décisions §6) ; **pistes 2, 3, 7, 8 faites en 0.48**. Reste : la piste 1 (sortie 48 kHz + AAudio), 4 (limiteur), 5 (saturations), 6 (Pitch du pad), et avant tout les mesures de latence sur le téléphone (§4.3), puis les décisions. Texte d'origine : Mesurer puis comparer : (1) la latence aller-retour réelle (touche, son, sortie ; entrée USB, effets, enregistrement) par téléphone et par chemin audio (Oboe/AAudio, tailles de tampon, mode basse latence) ; (2) la qualité du rendu : rééchantillonnage, effets, mixage, bruit, repliement, niveaux ; (3) pour chaque brique, **s'il existe un modèle ou un algorithme plus performant mais plus coûteux à coder** (autre rééchantillonneur, autres filtres/effets, traitement en virgule flottante 32 bits partout, planification des threads, etc.), avec le gain attendu, le coût de code et le coût en processeur. Résultat : un rapport chiffré, puis une liste de décisions pour Richard. S'appuie sur le test de faisabilité dynamique (0.40) et sur la version « release » (section K) |
| **Grand audit des menus de paramétrage (réglages), pour les rationaliser et les rendre plus simples** | P4 | gros | Passer en revue chaque page de Réglages et chaque feuille de réglages (boucles, enregistreur, MIDI, firmwares, effets…) : regrouper, renommer en mots simples, mettre des valeurs par défaut sûres, cacher les réglages avancés derrière un « Avancé ». **Retirer ce qui est peu utile et dont la complexité n'est pas intuitive** ; chaque retrait ou déplacement est proposé à Richard dans une liste avant d'être fait. **Audit à part, indépendant de celui des écrans de jeu** : il ne couvre que Réglages et les feuilles de paramétrage (pas les menus qu'on utilise en jouant), peut se faire avant ou après l'autre, et a sa propre liste de propositions. Y inclure « Mon interface » (0.50) et les profils de session (0.44), qui se recoupent |
| ~~Menu d'édition de l'enregistrement (découpeur) au format de l'écran Passage des boucles~~ | fait en 0.43 | | `SliceView.kt` ; le reste (ouvrir, sensibilité, export, FM-1) dans son « Menu » ; à juger sur le téléphone : la place sur les petits écrans, le glisser des repères |

## Tes réponses du 28 novembre

Prises en compte dans les tableaux ci-dessus et dans les fiches. Les deux points restants sont réglés (28 novembre, 14 h 45) :

- **Question 5, le hasard dans l'armement des boucles** : ce qui est tiré au hasard est le **nombre de lectures** d'une
  autre boucle (par exemple entre 2 et 4 tours avant de partir). La plage se règle sur la boucle.
- **Question 10, la portée du master** : chaque boucle choisit elle-même qui elle suit comme horloge et maître (le
  FM-1 branché ou l'émulateur). Les **effets suivent le master de l'app** pour le moment.

Les autres réponses, en bref :

| # | Sujet | Décision |
|---|---|---|
| 1 | FX : inspirations | firmwares custom du FM-1, surtout LOOM-8, Melodee, Sloop (en plus d'Elektron et Teenage Engineering) |
| 2 | Axe trop sensible | gardé pour plus tard (P4) |
| 3 | Changement d'effet | le suivant garde la position des réglages |
| 4 | Pattern d'effet | une suite d'effets |
| 6 | Glitch et random | random = tranches dans un ordre au hasard ; glitch = répétitions courtes et sauts |
| 7 | Import de firmware | copié dans le dossier de l'app, avec un suffixe si le nom existe |
| 8 | Croix supprimer | supprime directement |
| 9 | Appairage des boucles | seulement lancer au bon moment ; l'étirement reste une option à part |
| 11 | ADSR | seulement au départ et à l'arrêt |
| 12 | Pads du bandeau | les pas du séquenceur, numérotés de 4 en 4 |
| 13 | Profil de CC projet / firmware | une fenêtre laisse l'utilisateur choisir |
| 14 | Test de faisabilité en rouge | l'utilisateur choisit de charger ou non |
| 15 | Nom d'auteur | « RichAldana » confirmé |

## Ce qui est fait et gardé pour mémoire

Les sections « Fait en 0.2x » de chaque thème, et la section « Archive » en bas des fiches. Rien n'a été supprimé de
l'ancienne liste.

---

# Fiches détaillées

Le détail de chaque sujet, regroupé par thème (les mêmes noms que dans le tableau ci-dessus, sauf « À vérifier sur le vrai FM-1 » dont les points sont dans les fiches de bugs et de firmwares). Les textes sont ceux de l'ancienne liste « Sujets en suspens », déplacés tels quels.

## Bugs et correctifs

### Bugs signalés le 25 novembre

#### 1. La vitesse des potards n'agit pas (Coralflower, PANEL MIDI : un cran = ±4 lignes) — réglé par l'option « tous »
- **Vérifié le 25 novembre (Richard)** : avec l'option « tous » cochée (Réglages › Potards), la vitesse marche
  parfaitement. Reste à décider : cocher « tous » d'office (au moins pour les firmwares qui comptent les contacts),
  et la correction en quarts de cran ci-dessous, si un firmware en a encore besoin.
- Ce qui arrive : LOOM-8 envoie bien **un cran = +1** (`panelmidi.c` : « 64 + crans »). L'app le passe à l'émulateur,
  qui le joue comme **un cycle complet de 4 contacts** (`fm1-soc/src/periph.rs`, `Action::Enc` : `clicks * 4`). Un
  firmware qui avance d'une ligne **par contact** (Coralflower, apparemment) fait donc 4 lignes par cran.
- Pourquoi le réglage n'y peut rien : il compte en **crans entiers** (`engine.rs`, `scale_detents`). À ¼×, il faut
  4 crans pour en jouer 1, et ce cran fait toujours 4 contacts, donc 4 lignes. Il ne descend jamais sous un cran.
  De plus, il ne touche que KNOB 1-4 ; SELECT, ALGORITHM et PRESETS seulement avec l'option « tous ».
- Correction proposée : que l'émulateur accepte des **contacts** (quarts de cran) et que le réglage compte en quarts :
  à ¼×, un cran = 1 contact, donc 1 ligne dans Coralflower. Changement dans `periph.rs` (une action en contacts, à côté
  de `Action::Enc`) et dans le routeur (`enc_q` en quarts). Garder un réglage par firmware, et proposer ¼× d'office
  pour les firmwares qui comptent les contacts.
- À vérifier : le même saut sur les potards de l'écran ? Avec l'option « tous » cochée ? (Si l'écran saute aussi, la
  cause est bien l'émulation des contacts, pas PANEL MIDI.)

#### 2. L'enregistrement saturé, métallique et étouffé quand le son sort sur le FM-1 — corrigé en 0.29
- **Fait en 0.29** : le pilote de l'app lit aussi le FM-1 quand le son sort sur le FM-1, avec le repli prévu (si
  Android perd sa sortie USB vers le FM-1, l'app lui rend l'entrée et le dit). À confirmer à l'oreille sur le Pixel.
- **Aussi en 0.29** : sortie sur le FM-1, la jauge du master montre le niveau (ce qui est entendu et enregistré, le
  FM-1 compris) ; avant, elle restait vide puisque le son du FM-1 ne passe pas par la sortie du téléphone.
- Ce qui arrive (piste la plus probable) : le son du FM-1 enregistré vient de la **capture d'Android**, celle qui
  abîme le son sur le Pixel 8a (le défaut corrigé en 0.28.1, mais seulement quand le son sort du téléphone : sortie
  sur le FM-1, l'app garde la capture d'Android). L'enregistreur mêle ce son au mix (`engine.rs` : `rec = mix + xf
  × (gxr − gx)`), sans limiteur : d'où aussi la saturation quand tout est fort.
- Écarté : un son en double. LOOM-8 ne renvoie jamais par l'USB ce que le téléphone lui joue (manuel de LOOM-8 :
  « the USB recording holds LOOM-8 alone »).
- Test pour trancher : enregistrer en « deux pistes » (Réglages › Enregistrement). Piste de l'émulé propre et piste
  du FM-1 abîmée : c'est la capture. Les deux abîmées : autre chose (niveaux), à creuser.
- Correction proposée : le pilote de l'app aussi quand le son sort sur le FM-1. Risque : en prenant l'entrée du FM-1
  à Android, Android peut perdre aussi sa sortie USB vers le FM-1. À essayer avec un repli automatique : si la sortie
  USB disparaît, l'app rend l'entrée à Android et le dit. Si le risque se confirme : écrire la sortie vers le FM-1
  dans le pilote de l'app (déjà prévu pour le multi-sources). Et un limiteur doux sur l'enregistrement.

#### 3. Pas d'effet sur le FM-1 quand le son sort sur le FM-1 (connu, à réfléchir)
- Pourquoi : sortie sur le FM-1, le son du FM-1 va directement de lui à son haut-parleur ; il ne passe jamais par
  le téléphone, qui n'a donc rien à traiter. Ce n'est pas un réglage : c'est le trajet du son.
- Pistes :
  - **(a) Effets « d'envoi » seulement, retour mouillé** (sans changer LOOM-8) : le FM-1 garde son son sec, le
    téléphone lui renvoie seulement l'effet (le « mouillé »). Marche bien pour les échos, les réverbes, les nuages
    granulaires : le retard de l'aller-retour USB (quelques dizaines de ms) s'entend à peine sur un écho. Pas pour les
    filtres ou la distorsion, qui doivent remplacer le son sec. À faire dans l'app : sur la piste FM-1, sortie FM-1,
    ne proposer que ces effets, et n'envoyer que leur part mouillée.
  - **(b) Mode « insert » dans notre LOOM-8** : une option USB AUDIO IN « remplace » où LOOM-8 coupe son propre son et
    ne joue que ce que le téléphone lui renvoie (son son, traité). Tous les effets marchent, mais le son du FM-1 arrive
    avec le retard de l'aller-retour : gênant pour jouer au clavier en direct, acceptable pour le séquenceur. Seulement
    pour LOOM-8 (les autres firmwares n'auraient pas l'option).
  - **(c) Le son sur le téléphone** (déjà possible) : tous les effets, au prix de la latence Bluetooth si casque sans fil.
- Proposition : (a) d'abord (simple, sans toucher au firmware), (b) ensuite si le besoin reste.
- **À noter (25 novembre)** : avec un firmware à mode « insert » (piste b : le FM-1 envoie son son au téléphone et ne
  joue que ce que l'app lui renvoie), l'**EQ du master** et les **effets** s'appliquent aussi au son du FM-1 en sortie
  FM-1 : tout le son passe alors par l'app. Le gestionnaire de firmwares (0.29) permet de basculer de firmware pour ça.

#### 4. MASTER par PANEL MIDI lent et qui ne remonte pas, horloge, LEDs (signalés le 25 novembre, corrigés en 0.29.1)
- MASTER : l'app le passe à l'émulé en 40 à 60 ms (mesuré, comme le potard de l'écran). Le reste vient de
  CoralFlower, qui lisse son MASTER d'un huitième par image (environ 0,4 s, `firmware/src/master.c`), et de la sortie
  vers le FM-1. « Ne remonte pas » : l'émulé redémarrait au niveau de l'écran, que le FM-1 ne corrigeait qu'en bougeant.
  Corrigé : l'écran suit et garde le MASTER du FM-1, en 14 bits. À voir sur le téléphone.
- Horloge : régularisée (`native/src/clocksync.rs`), boucles sur Start/Stop. À voir avec CoralFlower en clock in ; le
  diagnostic montre l'écart des tops à l'arrivée et joués.
- LEDs : ramenées au plein niveau, quatre niveaux avec marge. Le scintillement n'a pas pu être reproduit sur
  ordinateur (aucun aller-retour mesuré, avant comme après) : à confirmer sur le FM-1.
- Fait en 0.29.1 : le panneau de l'écran suit celui du FM-1 (boutons, touches, encodeurs, MASTER). Coût : une
  lecture de l'état par rafraîchissement (0,08 µs sur ordinateur) ; le panneau était déjà redessiné à chaque
  rafraîchissement (30 par seconde) pour l'écran du FM-1.

### Sensibilité des potards (encodeurs) : toujours un problème
- Constat : des sauts de valeur restent, au doigt sur l'écran comme depuis le FM-1 (PANEL MIDI).
- Ce que fait RemoteFM1 (Quixotic7, même protocole que notre PANEL MIDI) :
  - le FM-1 envoie les crans tournés depuis le dernier envoi (`BE 16+e 64+d`), découpés à ±63, rien de perdu ;
  - l'hôte les passe d'un coup à fm1-emu (`fm1_enc(e, d)`), qui les joue à son rythme (un cran = 4 contacts, 2 ms
    chacun) : pas de file d'attente en plus, pas de lissage ;
  - à l'écran : 8 px par cran ; pour les potards appris en MIDI, un réglage « vitesse » ½×, 1×, 2× (les fractions
    sont gardées). Rien sur l'accélération des firmwares.
- Hypothèse : beaucoup de firmwares accélèrent quand les crans arrivent vite (Chordism : 3 pas par cran quand il en lit
  plus de 2 d'un coup). Les crans arrivent par paquets (USB, Android) et l'app les rejoue à 9 ms d'écart : un tour lent
  à la main ressemble pour le firmware à un tour très rapide, d'où les sauts.
- Fait en 0.20 : le réglage de vitesse (¼×, ½×, 1×, 2×, par firmware). Reste à voir s'il suffit.
- **Fait en 0.29.4** : (1) les crans arrivés ensemble sont rejoués au rythme où ils ont été tournés (étalés sur le temps
  depuis les précédents, de 9 à 40 ms par cran ; un tour qui commence, ou un retard de plus de 8 crans : 9 ms) ;
  (2) l'option « tous les encodeurs » est cochée d'office (sauf si tu l'as décochée pour ce firmware). Le compte reste
  juste (`enc_bursts.rs` avec Chordism : 30 crans, 30 comptés de toutes les façons).
- **Pas fait** : les quarts de cran (un contact). Il faut changer `periph.rs` dans fm1-emu, un sous-module tiré tel quel
  du dépôt d'origine à la compilation ; à proposer à son auteur, ou à faire par un patch appliqué au build.
- Pistes encore ouvertes : (1) rejouer les crans au rythme où ils ont été tournés (étalés sur le temps écoulé depuis le paquet
  précédent) au lieu de 9 ms ; (2) à l'écran, revoir la distance par cran (22 unités aujourd'hui) ; (3) mesurer avec Chordism et 2 ou 3 autres
  firmwares (tests `enc_bursts.rs`) avant de choisir.

### Bug : un firmware importé n'apparaît pas dans la liste (signalé le 28 novembre)
- **Constat** : un firmware importé (choisi dans les fichiers du téléphone) n'apparaît pas dans la liste des firmwares
  du gestionnaire sur le téléphone.
- **Piste** : à l'import, copier (ou déplacer) le fichier dans le dossier des firmwares de l'app
  (`Documents/FM1 Mix/Firmwares`), pour qu'il reste répertorié et qu'on puisse y revenir plus tard.
- À décider plus tard : copier (le fichier d'origine reste) ou déplacer (il disparaît de son dossier), et quoi faire si
  un firmware du même nom est déjà là.

### Boucles : poignées du découpage décalées vers le bas (signalé le 28 novembre)
- Dans le réglage d'une boucle, sur la grille de découpage, les deux intervalles qu'on déplace au doigt ont chacun une
  poignée de manipulation posée sur son axe. Elle gêne la lecture de la forme d'onde.
- À faire : décaler ces poignées vers le bas (sous la forme d'onde), pour qu'elles ne la recouvrent plus.
- À vérifier au moment de le faire : que la zone qu'on touche reste assez grande pour le doigt, et que le décalage
  n'empiète pas sur les boutons du dessous.


## Boucles

### Lecteur de boucles (0.23)
- Fait en 0.24 : la tranche BOUCLES fine au mixeur, l'envoi BOUCLES aux effets (l'option « aussi dans TOUT » a
  disparu en 0.28 : chaque boucle a sa piste d'effet, et TOUT prend tout le mix).
- Fait en 0.25 : l'écran du passage (fichiers longs : quelle partie, aimant aux attaques, écoute).
- Fait en 0.27 : les noms des boucles (option), ↻ visible, les projets (firmware + mémoire + mixeur + boucles).
- Fait en 0.28 : les projets gardent aussi l'effet de chaque piste et les motions ; bandeau des projets ; export.
- Projets, plus tard si besoin : le profil MIDI importé ; « Nouveau projet » (repartir de zéro) ; le point orange ne
  voit pas les changements de la mémoire du firmware (ses patchs), seulement ceux de l'app.
- Plus tard, si besoin : suivre le tempo (vitesse ou étirement), d'autres formats que le WAV (MP3, M4A), plusieurs
  groupes de 4, le départ sur évènement (déjà dans le moteur), les boucles dans « Deux pistes ».
- À vérifier en jeu : le calage sur l'horloge du FM-1 (s'il faut un réglage de décalage).
- **Transposer les boucles** (demandé le 25 novembre) : changer la hauteur d'une boucle, en demi-tons (et en
  centièmes pour accorder finement), par boucle. À choisir ensemble :
  - comme une platine (vitesse et hauteur liées : simple, léger pour le processeur, mais la boucle se raccourcit ou
    s'allonge et ne tombe plus juste sur l'horloge) ;
  - ou en gardant la durée (changement de hauteur sans changer le tempo : reste calée sur l'horloge, plus gourmand,
    un peu de couleur sur le son) ;
  - où le régler (réglages de la boucle, ou une puce sur sa rangée), et s'il se pilote depuis le FM-1 (une note du
    clavier en PANEL MIDI pour transposer en jouant) ou s'enregistre dans le motion.

### Ordre des pages du milieu et bouton supprimer des boucles (demandé le 28 novembre)
- **Ordre des pages du milieu** : l'émulateur, le pad, le séquenceur d'effets, les boucles, l'enregistreur.
- **Page des boucles** : un bouton supprimer (une croix rouge, dans un carré de la même taille que les autres) à la suite
  des options de lecture de chaque boucle (one shot, reverse, ping-pong, 1x), pour aller plus vite.
- À décider plus tard : si la suppression demande une confirmation (ou un « annuler » juste après), puisqu'elle est à un
  tap des autres options.

### Idée : modes de lecture glitch et random pour les boucles (proposé le 28 novembre) — fait en 0.30
- **Fait** : random = 16 tranches jouées dans un ordre au hasard (jamais la même deux fois de suite) ; glitch = 40 % la tranche
  suivante, 25 % une répétition courte (2 à 4 fois, moitié ou quart de tranche), 20 % un saut, 15 % la tranche à l'envers.
  Un fondu de 1,5 ms aux jointures. Le hasard change à chaque lecture.
- Ajouter à la lecture d'une boucle un mode **glitch** et un mode **random**, à côté de one shot, reverse, ping-pong et 1x.
- À préciser avec Richard : ce que fait chacun. Piste : random = les tranches de la boucle jouées dans un ordre tiré au
  hasard ; glitch = des répétitions courtes, des sauts et des retournements au hasard, façon bégaiement. Et si le
  hasard est le même à chaque tour (graine fixe) ou nouveau à chaque fois.
- Lié à : le bouton supprimer et les options de lecture de la page des boucles.

### Idée : choisir par boucle qui la déclenche, l'émulé ou le FM-1 (proposé le 28 novembre)
- **Aujourd'hui** (lu dans `native/src/loops.rs`) : chaque boucle choisit son déclencheur, parmi six : l'horloge (la
  prochaine pulsation, mesure, 2 ou 4 mesures), le toucher, une note MIDI, le Start, la fin d'une autre boucle, ou le
  son du vrai FM-1 qui dépasse un seuil.
  - L'horloge est celle du FM-1 quand il en envoie une (en MIDI), sinon le tempo interne de l'app (celui du TAP). Ce
    n'est pas un choix par boucle : c'est automatique.
  - Depuis 0.29.1, les boucles suivent aussi le Start et le Stop du FM-1 maître (réglage global « loopFollow »).
- **Idée** : pouvoir choisir, boucle par boucle, la source de l'horloge et du Start/Stop : celle de l'émulé (son
  tempo interne et son Start/Stop) ou celle du FM-1 branché, au lieu d'un réglage global.
- À décider plus tard : ce que veut dire « déclenchée par l'émulé » pour le déclencheur par note (les notes de
  l'émulé jouées à l'écran, ou celles du FM-1) et pour le seuil de niveau, et si ce choix remplace le réglage
  global « loopFollow » ou s'y ajoute.
- **Précisé le 28 novembre** : chaque boucle est appairée, **en tempo (BPM) et en lancement**, à l'émulé ou au FM-1
  branché, au choix, boucle par boucle.
  - Le **tempo** : la boucle se cale sur le BPM de la machine choisie (son horloge) : si l'appairage est changé, elle
    suit l'autre tempo.
  - Le **lancement** : elle part et s'arrête avec le Start et le Stop de la machine choisie.
  - Aujourd'hui (voir plus haut) l'horloge et le Start/Stop sont ceux du FM-1 quand il envoie son horloge, sinon ceux
    de l'app : le choix par boucle remplace ce réglage unique.
- À décider plus tard : ce qu'on fait si la machine appairée à une boucle n'envoie pas d'horloge (retour au tempo
  interne, comme aujourd'hui), et si la boucle est étirée en temps (time-stretch) pour suivre le tempo ou seulement
  lancée au bon moment.

### Boucles : choisir sur quoi une boucle s'arme, par appui long sur son numéro (demandé le 28 novembre)
- Pouvoir choisir sur quoi la boucle est armée (elle démarre) :
  - le **Start de l'horloge maître** ;
  - le **tap manuel** ;
  - **un nombre de mesures défini** (par exemple 2, 4, 8 mesures).
- Ce choix s'atteint par un **appui long sur le numéro de la boucle**.
- Lié à : les déclencheurs qui existent déjà (le Start, le toucher, l'horloge sur la pulsation, la mesure, 2 ou 4
  mesures : voir « choisir par boucle qui la déclenche »). Cette idée réorganise ces choix dans un seul endroit, et
  ajoute le nombre de mesures choisi librement.
- À décider plus tard : où ces réglages vivent aujourd'hui dans l'interface, et si l'appui long remplace ce menu.
- **Autres déclencheurs ajoutés** :
  - **calée sur le démarrage d'une autre boucle** (elle part quand l'autre part) ;
  - **calée sur un nombre de lectures d'une autre boucle** (elle part après N tours de l'autre).
  - Aujourd'hui une boucle peut déjà partir à la fin d'une passe d'une autre : ces deux-là s'y ajoutent.
- **Randomisation** : possibilité de rendre le choix aléatoire (par exemple un nombre de mesures ou de lectures tiré au
  hasard dans une plage, ou un déclencheur tiré au hasard parmi ceux choisis).
- À préciser avec Richard : ce qui est randomisé (le nombre, le déclencheur, ou les deux), et la plage du hasard.

### Boucles : une enveloppe ADSR pour chaque boucle (demandé le 28 novembre) — fait en 0.30
- **Fait** : attaque, déclin, maintien, relâchement dans les réglages de la boucle, au départ et à l'arrêt seulement ; par
  défaut 2 ms / 0 / 100 % / 5 ms (les anciens fondus).
- Une enveloppe ADSR (attaque, déclin, maintien, relâchement) réglable pour chaque boucle, pour façonner le début et la
  fin du son à chaque départ et à chaque arrêt.
- Aujourd'hui l'arrêt d'une boucle est un fondu fixe de 5 ms (lu dans `loops.rs`) : le relâchement le remplacerait.
- À préciser avec Richard : où se règle l'enveloppe (sur la boucle, par appui long comme les autres options), et si
  elle s'applique à chaque tour de la boucle ou seulement au départ et à l'arrêt.
- Lié à : « sur quoi une boucle s'arme » et les modes glitch et random (une enveloppe adoucit les coupures).


## Enregistrement et sampler

### Enregistrement armé et bouton STOP général (demandé le 25 novembre) — fait en 0.29.3 (STOP) et 0.30 (armement)
- **Fait en 0.30** (native/src/recorder.rs, loops.rs) : le ● arme ; il part à la prochaine mesure quand quelque chose
  bouge (l'horloge MIDI arrive, ou une boucle joue ou attend), sinon à la première note (le mix au-dessus de -50 dB).
  Les mesures se règlent sur la page Enregistreur (∞, 1, 2, 4, 8, 16) ; l'arrêt tombe sur la trame de la mesure, ou au
  plus tard à deux fois la durée si l'horloge repart. Un second appui armé annule (rien n'est gardé). Mesuré par
  tests (`armed_*` dans recorder.rs).
- Pas fait : choisir le départ à la main (toujours « mesure ou première note »), un compte à rebours à l'écran.
- **Armer l'enregistrement** : un appui sur le bouton d'enregistrement l'arme au lieu de le lancer tout de suite.
  - Si tout est en lecture : il démarre au début de la mesure suivante.
  - Si tout est à l'arrêt : il démarre à la première note jouée.
  - Un second appui pendant qu'il est armé l'annule.
- **Durée** (page Enregistrement) : choisir le nombre de mesures à enregistrer (1, 2, 4, 8, 16...) ou « sans limite »
  (c'est l'utilisateur qui arrête). Avec un nombre de mesures, l'arrêt tombe pile sur la fin de la dernière mesure.
- **Bouton STOP général** sur l'interface : arrête la lecture de tout d'un coup (l'émulé, les boucles, le séquenceur,
  et l'enregistrement en cours s'il y en a un).

### Enregistreur et découpeur : choisir les sources (demandé le 25 novembre)
- Choisir la ou les sources enregistrées : **tout** (le mix) par défaut, puis une sélection multiple qui suit les
  sources reconnues (l'émulé, chaque FM-1, les boucles).
- Faisabilité : simple. Le moteur enregistre déjà « le mix » ou « deux pistes » ; ce sera une liste à cocher, un WAV
  par source cochée (ou un seul WAV à plusieurs pistes). Une première version possible dès maintenant (émulé, FM-1,
  boucles, mix) ; elle grandit avec les sources multiples.

### Radio web comme source de l'enregistreur (proposé le 28 novembre ; décidé : radio web seulement)
- **Décidé le 28 novembre** : on ne garde que la **radio web**. La radio FM et Deezer sont abandonnées.
- Sur la page de l'enregistrement (sampler), pouvoir prendre comme source d'entrée la radio : une radio web, une radio
  FM, ou un service comme l'API de Deezer.
- Points à vérifier avant de se lancer (de mémoire, à confirmer) :
  - **Radio web** : le plus simple, un flux (Icecast ou Shoutcast) lu par l'app puis envoyé à l'enregistreur.
  - **Radio FM** : la plupart des téléphones n'ont pas de récepteur FM accessible aux applications, il faudrait un
    récepteur USB.
  - **Deezer** : son API ne donne en général que des extraits d'environ 30 secondes, pas les morceaux entiers, et ses
    conditions d'utilisation sont à lire.
  - **Droits** : échantillonner de la musique diffusée pose une question de droits d'auteur, à garder en tête (surtout
    si les enregistrements sont publiés ou partagés).


## Effets

### Effets (pad XY)
- Fait en 0.21 : la nouvelle convention (X = quoi, Y = combien en macro, coins, cases aimantées et nommées, étiquettes,
  deuxième doigt = HOLD) et les 26 effets du brief.
- **À régler à l'oreille, sur le téléphone** : les plages de chaque profil (`assets/fx_profiles.json`, sans recompiler)
  et la sensibilité des axes.
- **Retour à l'origine** quand on lève le doigt ou qu'on sort de HOLD : progressif ou immédiat, au choix (par effet,
  ou en réglage général). Aujourd'hui : chaque profil a son geste (`return`, `hold`, `action`) et ses temps.
- **Granulaire corrigé en 0.29.4** (mesuré avec `native/examples/fx_wet.rs`, la part de l'effet contre le son sec) :
  - Texture : une bande du pad (DENSITY entre 0,47 et 0,53) jouait un silence total, et le milieu presque rien
    (-30 dB). Les quatre coins sont maintenant dans la zone des grains au hasard (0,74 à 0,97) : -10 dB en bas,
    0 dB en haut, sans trou.
  - Le gel ne vient plus du doigt posé mais de **HOLD** (le bouton, ou un deuxième doigt) : au doigt seul, les grains
    suivent le son en direct (profil : `"actionOn": "hold"`).
  - Boucle granulaire : plus présente (wet 0,8 à 1, feedback 0,25 à 0,8), gel par HOLD aussi.
  - Aussi corrigé : HOLD allumé pendant que le doigt est posé (deuxième doigt) garde maintenant l'effet quand le doigt
    se lève.
- **Effets à revérifier en jeu** (retour de test du 24 novembre) : le granulaire (Texture, Boucle granulaire) ne
  semble pas du tout effectif ; repasser les autres un par un.
  Pistes pour le granulaire : (1) dans Clouds, DENSITY au milieu (0,5) ne joue **aucun** grain (à gauche des grains
  réguliers, à droite des grains au hasard) ; les coins du profil sont à 0,35-0,9, donc le milieu du pad tombe près de
  0,6 : presque rien ; à remapper sur 0,7-1,0 (ou 0-0,3) ; (2) doigt posé = gel immédiat : on n'entend que ce qui
  était déjà dans le tampon, et rien ne suit le son en direct ; essayer le gel seulement par HOLD ou après un appui
  long ; (3) vérifier le niveau d'entrée (Clouds attend un signal fort) et la position de lecture.
- Options du brief non faites : la pression du doigt sur Y, l'écran de debug (latence, CPU par effet), Ableton Link.

### Idée : retravailler les effets (FX) (proposé le 28 novembre)
- S'inspirer des effets essentiels des machines Elektron, Teenage Engineering (et d'autres dont l'effet marche bien).
- Ajouter un effet **stutter** (répétition rapide d'une tranche du son).
- **Attention** : un axe est trop sensible (le pad XY des effets, à vérifier : un petit geste change trop le réglage).
  À corriger en même temps : courbe de réponse moins brutale, ou plage réduite.
- À préciser avec Richard : « formware qui fonctionne » (le message dit « elektron, formware qui fonctionne, teenager
  engeneering » : une autre marque ? « firmware » ?), l'axe qui est trop sensible (lequel, sur quel effet), et la liste
  des effets qu'on veut retrouver.

### Changement d'effet : le suivant garde le repère du précédent (demandé le 25 novembre)
- Quand un effet est actif et qu'on passe à un autre, le nouvel effet reprend le repère de l'ancien : il se met en
  route au même endroit, sans repartir de zéro ni de sa position par défaut.
- Précisé le 28 novembre : à valider par un essai de 0.32 (point dans TESTS-A-FAIRE.md). Question d'origine : « repère » = l'état actif (l'effet suivant est actif aussi), la position des réglages
  (les curseurs ou le pad restent où ils étaient), ou le point de départ dans le temps (la mesure ou le pas).

### Chaînage de patterns d'effet (demandé le 25 novembre) — fait en 0.33 (voir README)
- Pouvoir enchaîner des patterns d'effet : à la fin d'un pattern d'effet, le suivant de la chaîne prend le relais, sans
  intervention (par exemple A, puis B, puis A de nouveau).
- Précisé le 28 novembre : un pattern d'effet est une suite de **mouvements enregistrés** (A B C D), et la chaîne **suit la mesure**. Reste : l'ordre et le nombre de répétitions de chaque pattern. Question d'origine : ce qu'on appelle « pattern d'effet » (les réglages d'un effet qui changent dans le temps,
  ou une suite d'effets), la façon de bâtir la chaîne (ordre et nombre de répétitions de chaque pattern), et si la
  chaîne suit la mesure comme les boucles.
- **Construction de la chaîne, en pleine séance (demandé le 28 novembre)** : réglable par l'utilisateur pendant qu'il
  joue, de façon intuitive, sans menu profond.
  - Un bouton **CHAÎNE** sur le panneau des patterns (A B C D).
  - Appui sur CHAÎNE : mode « écriture ». On touche les patterns dans l'ordre voulu ; chaque touche ajoute un pas.
    Un pas se règle sur place : nombre de répétitions (en mesures ou en tours) et sens (endroit, envers, ping-pong).
  - La chaîne s'**écrit à l'écran** pendant la construction (par exemple `A×2 → B↺ → A → C×4`), modifiable : retirer le
    dernier pas, vider.
  - Rien ne joue tant qu'on n'a pas **confirmé** : un bouton « Lancer » démarre la chaîne (sur la prochaine mesure) ;
    « Annuler » sort sans rien changer.
  - Pendant la lecture : le pas en cours est surligné ; la chaîne peut se modifier sans arrêter la musique (les
    changements prennent effet au prochain pas ou à la prochaine mesure).
  - **Décidé le 28 novembre** : la lecture de la chaîne est **au choix** : en boucle, ou un nombre de fois réglable
    (1, 2, 3, …). La chaîne est **gardée dans le projet** (enregistrée et rechargée avec lui).
- **Sens de lecture** : chaque pattern d'effet se joue **à l'endroit**, **à l'envers** ou en **ping-pong** (à l'endroit
  puis à l'envers, sans répéter la dernière et la première position). Dans une chaîne, chaque pattern a son sens.

### Égaliseur : double tap pour remettre à zéro (demandé le 25 novembre) — déjà en place (vérifié en 0.29.3)
- Un double tap sur un potard de l'égaliseur le remet à l'origine (0, le gain neutre).
- Vaut pour chaque potard de l'égaliseur (chaque bande, et l'EQ du master).

### Effets : dessiner la forme d'onde au lieu de jouer sur le pad (demandé le 25 novembre)
- **Concept** : au lieu du pad, on dessine la forme d'onde que l'effet doit jouer, sur une grille dont l'échelle suit
  le nombre de mesures choisi (la grille s'allonge ou se resserre avec la durée).
- **Fenêtre live** (éventuelle) : une petite fenêtre sous le pad montre la courbe se dessiner au fur et à mesure
  qu'on joue sur le pad.
- **Interface des effets repensée pour gagner de la place** :
  - deux listes, rang 1 au-dessus et rang 2 en dessous ;
  - à gauche, la petite fenêtre type oscilloscope, où la courbe se dessine en direct ;
  - un tap sur cette fenêtre ouvre le dessin au doigt d'une courbe, qu'on envoie sur un des 4 emplacements.
- Lié à : « Chaînage de patterns d'effet » (une courbe dessinée est un pattern d'effet, avec son sens de lecture).


## Mixage, master et horloge

### Choisir qui est le master de l'app : le FM-1 branché ou l'émulateur (demandé le 28 novembre) — fait en 0.31
- **Fait** (native/src/clock.rs, Réglages › Qui donne le tempo) : Auto (comme avant), le FM-1 branché, ou l'émulé.
  - Tempo de l'émulé **donné par l'app** : l'app joue son tempo dans l'émulé (horloge MIDI 24 tops par temps) ; ▶ / ■ sur
    la page des boucles ; TAP ou le curseur Tempo le règlent.
  - Tempo **donné par son firmware** : l'app lit l'horloge que le firmware émulé envoie par son USB (l'émulé redémarre
    avec son câble USB). Vérifié le 28 novembre : Chordism, LOOM-8 (réglage d'usine), Sloop et le firmware officiel V15
    n'envoient **aucune** horloge dans l'émulateur ; LOOM-8 seulement avec CLOCK = SEND (`seq.c`).
  - L'horloge est posée sur les trames du son de l'émulé : le temps qu'on suit est là où on entend le son de l'émulé.
  - Option « le FM-1 branché suit » : l'horloge et le Start/Stop de l'émulé lui sont envoyés, en avance de son retard
    dans le mix (horodatage Android).
  - Quand l'émulé est le master, l'horloge du FM-1 branché ne va plus à l'émulé.
- Pas fait : le deuxième émulateur (lot 6) ; choisir séparément le master des effets.
- Un réglage pour choisir qui est le master (l'horloge et le Start/Stop) pour l'app : ses effets et ses boucles.
  Aujourd'hui, c'est le FM-1 branché quand il envoie son horloge (sinon le tempo interne de l'app). Le choix
  permettrait de prendre l'émulateur à la place.
- Lié à : « choisir par boucle qui la déclenche » (même sujet, en plus fin : par boucle), et au deuxième émulateur
  (il faudra dire lequel des deux émulateurs est le master).
- À décider plus tard : ce que fait l'app quand le master choisi n'envoie pas d'horloge (retour au tempo interne), et
  si le choix vaut pour toute l'app ou se règle séparément pour les effets et pour les boucles.

### Panoramique réglable pour chaque source (demandé le 28 novembre) — fait en 0.31
- **Fait** : balance de la tranche boucles (Réglages › Mixeur et EQ) et panoramique de chaque boucle (ses réglages).
  Pas encore sur la page du mixeur (les potards du mixeur n'ont que volume et EQ).
- Pouvoir ajuster le panoramique (gauche / droite) de chaque source du mix : l'émulé, le FM-1 branché, les boucles, et
  le deuxième émulateur s'il est ajouté.
- À préciser avec Richard : si c'est un réglage sur chaque bande du master (à côté du volume et de l'EQ), et si on veut
  un potard de panoramique par source ou aussi un réglage de largeur stéréo.


## Interface et identité

### Choix du bandeau : clavier piano ou pads de boîte à rythmes (demandé le 25 novembre)
- Un réglage dans les paramètres globaux, trois choix :
  - **piano** : le clavier, comme aujourd'hui ;
  - **pads** : une bande de pads de boîte à rythmes, dans l'esprit d'une 808 ou d'une 909 ;
  - **les deux** : le piano et les pads sont deux pages du même bandeau, qu'on passe de l'une à l'autre en glissant le
    doigt (swipe). Ils ne sont pas côte à côte.
- À décider plus tard : ce que jouent les pads (les 27 notes du FM-1, ou les pas du séquenceur), et comment le
  PANEL MIDI et l'enregistrement les voient.

### Messages d'info en haut, comme le diagnostic (demandé le 28 novembre)
- Les messages d'info actuellement affichés en bas (avec le logo Android) passent tous en haut, sous le même
  formalisme que les messages de diagnostic.
- Lié à : le message du test de faisabilité (même emplacement, sous le premier bandeau).

### Nouveau logo de l'application (demandé le 28 novembre)
- Changer le logo de l'app installée : dans l'esprit du Juno-6, avec seulement le nom « FM1 Mix », sans clavier.
- Je prépare plusieurs propositions à étudier, quand on arrivera à ce point. Contrainte à garder : ne pas utiliser de
  marque ni de dessin de Roland (le Juno-6 est son produit) : s'en inspirer par l'esprit (couleurs, typographie
  sobre, aplats), pas par une copie.

### Pistes ouvertes (du post)
- Plusieurs émulateurs en même temps, un bouton pour passer de l'un à l'autre.
- L'écran de l'émulé sur l'écran du FM-1 (mesuré faisable, pas fait).
- Un vrai travail de design d'interface ; l'optimisation (charge processeur).

### Petites choses
- Vidéo explicative : « prototype » à remplacer par « bêta ».
- Le lien GitHub de ton fork, pour le post et les crédits.
- Vérifier la ligne de crédits RemoteFM1 / Felucca / Harbor (ce que chacun a apporté).

### L'app en deux langues
- Fait en 0.19 (français si le téléphone est en français, anglais sinon). À relire à l'usage : quelques textes
  anglais pourront être ajustés.


## MIDI, contrôleurs et PANEL MIDI

### Reconnaître n'importe quel clavier MIDI (demandé le 25 novembre)
- Pouvoir reconnaître un clavier MIDI quelconque (Akai MPK Mini, MiniLab ou un autre), pas seulement les FM-1.
- À décider plus tard : la reconnaissance par le nom du port USB MIDI, ou un apprentissage des touches et des
  molettes (un « MIDI learn » du clavier), pour que n'importe quel appareil joue l'émulé sans réglage à la main.

### Large liste de claviers et contrôleurs MIDI (demandé le 28 novembre, pour plus tard)
- Fournir avec l'app des profils prêts pour beaucoup de matériel courant (claviers, pads, contrôleurs à potards), pour
  qu'il soit reconnu au branchement sans rien apprendre. Aujourd'hui : MPK mini 3 et le profil générique.
- Mécanique déjà en place (0.34) : un profil porte `device` (nom) et `match` (autres graphies) ; la reconnaissance
  compare au nom que donne Android. Reste : écrire les profils, un par modèle, et connaître les noms exacts.
- Pistes : partir des programmes d'usine de chaque modèle (CC et notes documentés par les fabricants) ; recueillir les
  noms réels par les retours des utilisateurs (le message « clavier inconnu » pourrait proposer de copier le nom).
- À décider : embarqués dans l'app, ou une liste téléchargée à part (mise à jour sans nouvelle version).

### Panneau de faders MIDI en bas, avec attribution des CC (demandé le 28 novembre)
- **Panneau** : un panneau en bas, activé par un paramètre, pour des contrôleurs MIDI à potentiomètre à glissière
  (faders).
- **Attribution** : chaque fader s'attribue à un CC de l'émulé en le **maintenant immobile 1,5 seconde** dessus.
  Un **double tap** le remet à l'origine.
- **Profil du panneau de CC** : pouvoir enregistrer son profil, en ouvrir un et l'exporter, depuis les paramètres.
  - L'app sait déjà ouvrir un profil JSON de contrôleur (format fm1-map, dossier `profiles` de l'app, choisi dans les
    fichiers du téléphone). L'export et l'enregistrement du profil de CC seraient à ajouter à ce mécanisme.
- **Question : l'app peut-elle scanner les CC de l'émulation et leur destination dans le firmware ?** Je ne le sais pas
  avec certitude. Ce que je vois :
  - Lire la table des CC **dans le code du firmware** n'est pas fiable : le firmware est un programme compilé que
    l'app fait tourner, sans noms ni documentation de ses CC. Remonter de ses instructions à « ce CC règle cette
    fonction » serait fragile et différent pour chaque firmware.
  - Piste plus réaliste : un **scan par essai**. L'app envoie chaque CC (0 à 127) à l'émulé, et regarde ce qui change
    (écran, voyants, son). Elle en tire une liste de CC qui font quelque chose, mais sans noms sûrs. À tester pour
    voir ce que ça donne.
  - Piste la plus simple : des **fiches de CC fournies avec chaque firmware connu** (Skiff, LOOM-8, CoralFlower), lues
    dans leur documentation, sous forme d'un profil prêt à charger.
- À décider plus tard : la piste à retenir, et si le panneau de faders sert aussi pour le PANEL MIDI.
- Lié à : « reconnaître n'importe quel clavier MIDI » (même mécanique d'apprentissage et de profils).
- **Décidé le 28 novembre** : on commence le lot 5 par le clavier. Les firmwares Skiff-Remote et LOOM8-Remote seront
  **téléchargés** (dernière release GitHub), connus d'office dans le gestionnaire. Méthode de reconnaissance du clavier
  encore à trancher (voir la discussion : nom ou identifiant USB, puis apprentissage en secours).
- **Profil assigné à un firmware** (précisé le 28 novembre) : on peut lier un profil de CC à un firmware.
  - À l'ouverture d'un firmware, une routine vérifie s'il a un profil assigné ; s'il existe, il est chargé et utilisé
    d'office, sans rien demander.
  - Le profil assigné est aussi **enregistré dans le projet** : à la réouverture d'un projet, on retrouve le profil
    qui allait avec.
  - À décider plus tard : le profil du projet l'emporte-t-il sur celui du firmware si les deux existent, et que faire
    si le profil assigné a disparu (retour au profil par défaut, avec un message).

### PANEL MIDI sur d'autres firmwares
- **Skiff** (illuminus5, GPL-3.0-only, base Felucca) : porter PANEL MIDI (lecture des touches, voyants, envoi MIDI,
  menu MIDI, raccourci GLO + FX, MASTER), avec les tests ; mêmes messages que LOOM-8, donc rien à changer dans l'app.
  Skiff a déjà REMOTE (le sens inverse). Le proposer ensuite à son auteur.
- **Dépôt automatique** (`fm1-panelmidi`) : une liste de firmwares suivis, les surcouches en patchs, un robot GitHub
  qui guette les nouvelles versions, applique, construit, teste, publie, met à jour un catalogue (page de liens +
  fichier lu par FM1 Mix) et ouvre une « issue » quand un patch ne passe plus. LOOM-8 en premier, Skiff ensuite.
- À terme : PANEL MIDI comme module commun dans fm1-base.


## Firmwares et gestionnaire

### Gestionnaire de firmwares : flasher, sauvegarder, exporter (demandé le 25 novembre)
- La demande :
  - **flasher** un firmware sur le FM-1, avec ou sans **m-bootloader** (au choix, comme l'installateur web de
    Charles) ;
  - **sauvegarder** avant : la version installée et tout ce qu'elle garde (projets, sons) ;
  - une **banque sur le téléphone** (firmwares, sauvegardes, historique), réutilisable ; l'**exporter** comme un
    projet (le même menu Export) ;
  - s'inspirer de M-FLASH, FM-1 Swap et de l'installateur web ; un déroulé par étapes, qu'on enrichit petit à petit ;
  - accessible depuis le choix du firmware (sous-menu) et surtout depuis les Réglages ;
  - avec plusieurs FM-1 branchés : les reconnaître et choisir lequel on flashe ;
  - des **sécurités** pour que rien ne casse pendant le flashage.
- Faisabilité (25 novembre) : **faisable**, car l'installation passe par le **MIDI USB** (des messages SysEx), que l'app
  sait déjà parler. C'est le protocole de `fm1-base` (`web/fm1ota.js`, `tools/fm1_install.py`, Charles Vestal et
  Leo Kuroshita) : le firmware en marche lance le chargeur, le chargeur demande le paquet `.fwsc` morceau par morceau ;
  l'installation rapide ne réécrit que les secteurs qui changent et **reprend** une installation coupée. m-bootloader
  (jvitkauskas, MIT) s'installe de la même façon, après le firmware.
- Les limites :
  - **la sauvegarde de la version installée** : le protocole écrit, il ne relit pas le firmware. On garde donc le
    paquet qu'on a installé (et l'identité que le FM-1 annonce) ; le firmware d'origine de M-VAVE se retélécharge chez
    M-VAVE (empreintes vérifiées, comme le script de secours) ;
  - **sauvegarder les données** (projets, sons) : seulement pour les firmwares qui le proposent (ceux de `fm1-base`
    construits avec la sauvegarde : LOOM-8, ses sons compris, par `tools/fm1_backup.py`) ; pas pour les autres ;
  - **le mode de mise à jour de la puce** (écran noir) : l'app ne peut pas l'atteindre (il faut le script de secours
    sur un ordinateur, ou m-bootloader déjà installé). D'où l'intérêt de proposer m-bootloader.
- Les sécurités prévues : l'empreinte (SHA-256) et le modèle vérifiés avant d'écrire ; batterie suffisante ou
  téléphone en charge ; écran allumé et l'app gardée au premier plan pendant l'écriture ; l'émulé et PANEL MIDI mis en
  pause (le port MIDI réservé au flashage) ; un seul FM-1 à la fois ; « ne débranche pas » affiché ; reprise si c'est
  coupé ; l'identité relue après le redémarrage ; l'historique (quoi, quand, réussi ou non).
- Licence à vérifier par un humain : `fm1ota.js` et `fm1_install.py` sont sous MPL-2.0. Les réécrire en Kotlin en
  gardant ces fichiers sous MPL-2.0 dans une app GPL-3.0 devrait aller (la MPL-2.0 le permet, sauf mention contraire),
  mais à confirmer avant de commencer.
- Ordre proposé : (1) installer un firmware du catalogue (vérifications, progression, reprise) ; (2) la banque et
  l'historique ; (3) la sauvegarde et la restauration des données (firmwares qui le permettent) ; (4) m-bootloader en
  option ; (5) l'export et l'import de la banque ; (6) le choix du FM-1 quand il y en a plusieurs.
- **Étude faite (25 novembre)** :
  - le protocole est porté dans l'app : `Fm1Ota.kt` (MPL-2.0, comme `LoomLink.kt` ; d'après `fm1ota.js` et
    `fm1pkg.js` de fm1-base, version du 22 novembre). Pas encore branché à l'écran ;
  - testé contre **le vrai chargeur de mise à jour du FM-1** compilé sur ordinateur (`bsp/tests/ldr_pipe.c` de
    felucca-bsp) : `tools/ota_check/run.sh BSP_DIR [paquets…]`. Passent : l'installation rapide (seuls les secteurs
    qui changent), le même paquet une 2ᵉ fois (rien d'envoyé), l'installation classique, un chargeur ancien, un paquet
    M-VAVE (sans chargeur Felucca), une coupure de courant puis la reprise (seul le reste est envoyé), un paquet abîmé
    refusé avant tout effacement ; les vrais paquets Chordism 0.9 et m-bootloader 2.4 lus et vérifiés ;
  - **ce qui reste** : (1) brancher le protocole sur le MIDI d'Android (comme `LoomLink.kt`), y compris le FM-1 qui
    disparaît et revient sous un autre nom pendant la mise à jour ; (2) mettre en pause l'émulé et PANEL MIDI pendant
    le flashage ; (3) les écrans (canevas « Flasheur de firmware ») ; (4) la sauvegarde et la restauration des
    données (`fm1_backup.py` et la page `web/backup`, à porter) et la région de ressources (`installRes`, LOOM-8) ;
    (5) m-bootloader (MIT, 18 Ko) fourni avec l'app, sa licence comprise ; (6) le retour au firmware M-VAVE (V16,
    empreinte connue) ; (7) **un essai sur un vrai FM-1**, avec un moyen de secours sous la main (m-bootloader ou le
    script de secours sur ordinateur) ;
  - licence (à confirmer par un humain) : même montage que `LoomLink.kt`, déjà dans l'app : le fichier garde sa
    MPL-2.0, le reste de l'app reste GPL-3.0 ; crédité dans `NOTICE.md`.
- **Décidé (25 novembre)** : on fait le maximum possible malgré les limites, avec m-bootloader et le firmware choisi.
  - **Deux dossiers de firmwares**, sous le dossier de FM1 Mix dans Documents :
    - **Initial** : rempli au premier téléchargement d'un firmware depuis The Firmware Hub (le paquet tel que publié,
      son empreinte, sa version) ;
    - **Sauvegardes** : rempli par le flashage : le paquet écrit sur le FM-1, et la sauvegarde de ses données quand
      le firmware le permet (projets, sons), datés, un dossier par firmware.
  - **Dans l'émulateur** : le choix du firmware demande quelle version charger : **la sauvegarde** (de préférence,
    quand il y en a une : on retrouve dans le téléphone ce qu'on avait sur le FM-1) ou **la version initiale** du
    Firmware Hub.
  - Faisabilité : la sauvegarde des données n'est pas une image de la mémoire de l'émulé (le `.fm1s` de l'app). Pour
    la charger, l'app démarre le firmware puis lui **rejoue la restauration par MIDI**, comme sur le vrai FM-1 (même
    protocole SysEx que `tools/fm1_backup.py`) ; l'émulé demande « RESTORE FROM USB ? » à l'écran, l'app répond SEL.
    Seulement pour les firmwares qui ont la sauvegarde ; pour les autres, la version initiale.
  - **Décidé : un seul dossier FM1 Mix** pour tout regrouper (voir « Le dossier FM1 Mix » plus bas).
  - Ces deux dossiers vont aussi dans l'export (même menu que les projets).
- **Fait en 0.29** (Réglages › FM-1 matériel › Gestionnaire de firmwares ; et la page d'un firmware › « Flasher sur
  le FM-1… ») :
  - le protocole sur le MIDI d'Android (`Fm1OtaAndroid.kt`) : les envois longs en morceaux de 1015 octets, le FM-1
    qui disparaît et revient pendant la mise à jour (cherché chaque seconde) ; le Bluetooth jamais ;
  - les pages du canevas : le choix (Hub, sauvegardes, un fichier ; « Sauvegarder d'abord », « m-bootloader après »),
    les vérifications avant le premier octet (empreinte du Hub, structure du paquet, modèle, firmware Open de M-VAVE,
    empreinte M-VAVE V15/V16, batterie ≥ 30 % ou en charge, MIDI réservé), la progression (pas d'Annuler pendant
    l'écriture), la fin (identité relue, rangé dans la banque, « Charger dans l'émulé », « Remettre sur le FM-1 »), la
    coupure et la reprise (le paquet gardé dans l'app jusqu'à la fin : reprise même après un redémarrage de l'app) ;
  - la sauvegarde et la restauration des données : `Fm1Backup.kt` (MPL-2.0, d'après `fm1_backup.py`) et les sons de
    LOOM-8 (section `LSMP`, comme la page Backup de LOOM-8) ; **testées de bout en bout** contre l'émulateur de l'app
    qui fait tourner le vrai LOOM-8 0.18.2-pm1, par son USB émulé (`tools/ota_check/run_emu.sh`) : sauvegarde,
    banque de sons écrite et relue, restauration refusée sur le FM-1 (HOME) puis acceptée (SEL), sauvegarde abîmée
    refusée, données remises à l'identique après des changements ;
  - la région de ressources après l'installation (`installRes`, d'après Melodee/fm1-base) : le fichier `-res.bin`
    à côté du paquet du Hub quand il existe ;
  - m-bootloader 2.4 livré dans l'app (sa licence MIT comprise), son empreinte vérifiée avant usage ;
  - la banque (`FirmwareBank.kt`) : `Documents/FM1 Mix/Firmwares/Initial`, `Sauvegardes/<firmware>/<date>/`
    (`firmware.fwsc`, `donnees.<ext>`, `fiche.json`), `Historique.json` ; l'export en `.zip` ;
  - l'émulé : choisir un firmware dont la banque a une sauvegarde demande laquelle charger (la sauvegarde, conseillée,
    ou la version initiale) ; avec la sauvegarde, l'émulé démarre avec son câble USB et l'app lui rejoue la
    restauration en répondant SEL ;
  - les projets déplacés une fois dans `Documents/FM1 Mix/Projets`.
- **Pas encore essayé sur un vrai FM-1**. Premier essai prudent : avec m-bootloader déjà là ou le script de secours
  sous la main, un firmware du Hub, « Sauvegarder d'abord » coché. Les sons de LOOM-8 sont sauvegardés (lus) mais
  pas encore renvoyés au vrai FM-1 : l'envoi de sons reste gelé (`SampleTargets.SEND_ENABLED`) tant qu'il n'a pas été
  essayé ; dans l'émulé, ils sont renvoyés.
- Reste : le choix du FM-1 quand il y en a plusieurs (avec l'état multi-sources) ; « Remettre le firmware M-VAVE »
  prend ton fichier V15/V16 (vérifié par son empreinte) mais ne le télécharge pas chez M-VAVE ; dans l'émulateur, une
  installation complète ne peut pas être rejouée (il ne redémarre pas dans le chargeur : l'étape 1 passe, testée).
- Licence, pour un humain : `Fm1Ota.kt` et `Fm1Backup.kt` restent sous MPL-2.0 dans l'app GPL-3.0, comme
  `LoomLink.kt`. Le paquet `fm1-uboot-2.4.fwsc` vient de la copie de fm1-base (dossier `web/m-bootloader`, avec la
  licence MIT de Julius Vitkauskas) : à confirmer qu'il ne contient que le code de m-bootloader.
- À regarder : FM-1 Hub (iPhone, Janos Debreczi) fait déjà installation vérifiée, reprise, retour au firmware
  M-VAVE, sauvegardes et historique. M-FLASH et FM-1 Swap : liens à retrouver.

### Skiff-Remote et le protocole PANEL MIDI commun (0.29.2)
- **À essayer sur le vrai FM-1** : Skiff-Remote 2.7.1-pm1 n'a été compilé que par GitHub (pas d'outils JieLi ici).
  Vérifier : l'app le trouve (nom « Skiff v2.7.1-pm1 » dans Réglages › MIDI), GLO + FX une seconde dans les deux sens,
  les LEDs, le MASTER (reprise sans saut au retour), et **USB PLAY** (le son du téléphone dans le casque du FM-1 :
  le plus incertain, le flux USB de sortie n'existait pas dans Skiff).
- Faire passer LOOM8-Remote au protocole commun (`panel_link.c` tel quel, `F0 7D 50 4D`) à sa prochaine version ;
  l'app garde l'ancien chemin (`7D 46 4C 30/31`) pour 0.18.2-pm1.
- Licences : `panel_link.c` et le code USB repris de felucca-bsp sont en MPL-2.0, mis dans Skiff (GPL-3.0) ; à faire
  confirmer par une personne (felucca-bsp ne porte pas la mention « Incompatible With Secondary Licenses »).

### Reprendre le fork de Skiff (signalé le 28 novembre, soir) — à faire
- **Constat** : Skiff-Remote ne marche pas, parce que Richard a forké une version de Skiff sortie **après** la 2.7.1 (celle
  qui a servi à écrire les modifs PANEL MIDI, `panel_link.c`, le code USB, les voyants, USB PLAY).
- **À faire** :
  1. Savoir exactement quelle version a été forkée (le dépôt de Richard, son tag ou son dernier commit) et la comparer à la
     2.7.1 : ce qui a changé dans le dépôt de Skiff entre les deux (USB, MIDI, boucle principale, voyants).
  2. Soit refaire le fork depuis la bonne base, soit rejouer nos modifs (patches) sur la nouvelle version, en les
     adaptant à ce qui a bougé. Garder l'idée du dépôt qui applique les patches et ouvre une « issue » quand un patch ne
     passe plus (voir « PANEL MIDI sur d'autres firmwares »).
  3. Recompiler par GitHub Actions, puis les essais de la section B (PANEL MIDI, voyants, MASTER, USB PLAY).
  4. Renommer la version (nom affiché dans l'app « Skiff v… -pm1 ») et vérifier la reconnaissance par l'app.
- **À me donner** : le lien du fork de Richard et la version de Skiff visée (ou « la dernière »). L'accès au dépôt de
  Skiff passe par GitHub : à vérifier au moment de s'y mettre.
- Licences : même remarque qu'avant (Skiff est en GPL-3.0, `panel_link.c` en MPL-2.0).

### Skiff-Remote et LOOM8-Remote intégrés en natif au gestionnaire de firmware (demandé le 25 novembre)
- Dans le chargeur de firmware de l'app, et dans sa mémoire (les firmwares gardés dans `Documents/FM1 Mix/Firmwares`),
  les forks **Skiff-Remote** et **LOOM8-Remote** sont connus d'office : ils apparaissent dans la liste sans qu'il faille
  les chercher ni les importer à la main.
- À décider plus tard :
  - embarqués dans l'app (fichiers `.fwsc` fournis avec chaque version, utilisables hors ligne) ou téléchargés depuis les
    releases GitHub (toujours la dernière version, mais il faut du réseau) ;
  - la vérification de ce qu'on installe (l'attestation de la release).

### Le dossier FM1 Mix (décidé le 25 novembre)
- Un seul dossier pour tout, proposé :
  - `Documents/FM1 Mix/Projets` (avant 0.29 `Documents/Fm1mix projects` : déplacés une fois ; **fait en 0.29**) ;
  - `Documents/FM1 Mix/Firmwares/Initial` (téléchargés du Firmware Hub) et `…/Firmwares/Sauvegardes` (le flashage) ;
  - `Documents/FM1 Mix/Set-ups` (les set-ups multi-sources).
- Les **enregistrements et les découpes** restent dans `Music/FM1 Mix` (décidé : visibles des autres apps de musique).

### Envoi d'échantillons vers LOOM-8 (découpeur) : gelé en 0.22
- Jamais testé sur un vrai FM-1 : gelé (`SampleTargets.SEND_ENABLED = false`), l'export WAV seul. À tester un jour
  avec une banque sauvegardée d'abord (page Backup du site de LOOM-8), puis remettre à `true`.


## Sessions : plusieurs sources, deuxième émulateur, profils

### Plusieurs sources audio USB (plusieurs FM-1, d'autres machines)
- Le but : brancher plus d'un FM-1, ou d'autres machines audio USB (une autre groovebox, une carte son, un synthé
  « class compliant »), par un hub USB-C, et que **tous jouent en même temps** : chacun sur sa tranche du mixeur,
  avec l'émulé, au même tempo, mixés, enregistrés et envoyés aux effets ensemble.
- Jouer ensemble demande en plus :
  - **un seul tempo** : une horloge maître (un des FM-1, ou l'app) relayée en MIDI vers tous les autres et vers
    l'émulé, Start et Stop compris, pour que tout parte et tombe ensemble ;
  - **l'alignement** : chaque appareil arrive avec son propre retard USB ; un décalage par source (mesuré ou réglé,
    comme « Alignement des deux FM-1 » aujourd'hui) pour que les temps tombent ensemble dans le mix ;
  - **la lecture en parallèle** : toutes les sources lues en continu, sans que l'une en attende une autre (un lecteur
    par appareil dans le pilote intégré), et une dérive corrigée pour chacune.
- Faisable, mais pas par le chemin d'Android : Android n'ouvre qu'un appareil audio USB à la fois. Par le pilote
  intégré de l'app (`UsbAudioIn` + `native/src/usbin.rs`, qui lit déjà le FM-1 en direct), chaque appareil peut être
  ouvert à part : un lecteur par appareil.
- À faire :
  1. **la reconnaissance** : identifier chaque appareil (fabricant, nom, numéro de série USB quand il en a un, sinon le
     port du hub), lui donner un nom (« FM-1 A », « FM-1 B », « Volca »…) et retenir ses réglages (volume, EQ, balance,
     coupé) d'une fois sur l'autre ; dire ce qu'il sait faire (entrée, sortie, MIDI, nombre de canaux, fréquences) ;
  2. **le moteur** : une file par source, chacune avec sa correction de dérive (chaque appareil a sa propre horloge),
     son EQ et son vumètre ; le mix et l'enregistrement « Deux pistes » deviennent N pistes ;
  3. **le mixeur** : une tranche par source branchée, qui apparaît et disparaît avec elle (le mixeur défile s'il y en
     a trop) ; le send des effets choisit parmi toutes ;
  4. **le MIDI** : chaque appareil a son port ; l'horloge vient d'un maître choisi ; PANEL MIDI : lequel des LOOM-8
     prête son panneau ;
  5. **la sortie** : « sur le FM-1 » devient « sur l'appareil choisi ».
- Limites à vérifier : le courant (un hub alimenté si plusieurs appareils tirent sur le téléphone), la bande passante
  USB (les FM-1 sont en « full speed » : plusieurs passent sur un hub, à mesurer), la charge du processeur, et les
  appareils qui ne sont pas « class compliant » (pilote propriétaire : impossibles).

- **Demandé le 25 novembre** (précise ce qui précède) :
  - jusqu'à **4 FM-1** par un hub USB sur la prise du téléphone ; les reconnaître, les nommer ;
  - un **traitement par source** (EQ, volume, mastering) ; **choisir la source de l'horloge** ; **choisir où va le mix**
    (le téléphone ou l'un des FM-1) ;
  - l'interface s'adapte au nombre de sources : une source de plus ajoute sa tranche et ses réglages, et une page de
    plus quand il en faut pour rester agréable ;
  - à trancher : **le faire grandir dans l'app actuelle** (recommandé : un seul code) ou un **mode « multi-sources »**
    (activé dans les Réglages ou dès que plusieurs FM-1 sont reconnus) qui coupe ce qui coûte (l'émulé, les effets)
    pour se concentrer sur le mix de 4 FM-1.
- Faisabilité (25 novembre) : faisable par le pilote USB de l'app (celui qui lit déjà le FM-1 sur le Pixel 8a) ; pas
  par Android (un seul appareil audio USB à la fois). Points durs :
  - **la sortie vers un FM-1** : aujourd'hui elle passe par Android ; avec plusieurs FM-1, il faudra l'écrire dans le
    pilote de l'app (il ne sait que lire) ;
  - **reconnaître chaque FM-1** : ils ont tous le même identifiant USB (1209:0001), sans doute pas de numéro de série ;
    par la réponse de leur firmware (son nom), par le port du hub, ou en demandant d'appuyer sur une touche du FM-1 à
    nommer ;
  - **le courant** : un hub alimenté (4 FM-1 sur la batterie du téléphone, non) ; un hub « multi-TT » de préférence ;
  - le processeur : une source de plus coûte peu (sa correction de dérive, son EQ) ; l'émulé reste le gros poste.
- Ordre proposé : (1) le pilote lit 2 FM-1 en même temps, une tranche chacun ; (2) nommer et retenir ; (3) l'horloge
  maître relayée ; (4) la sortie vers un FM-1 choisi par le pilote de l'app ; (5) jusqu'à 4, la mise en page qui
  s'adapte ; (6) le mode multi-sources, si l'émulé et les effets ne tiennent pas avec 4.
- **Décidé (25 novembre) : le multi-sources est un état** de l'app, qu'on bascule à la main dans les Réglages (le
  plus sûr, parce qu'il faut une étape de reconnaissance) ; l'app peut le **proposer** quand elle voit plusieurs FM-1,
  sans basculer seule. Le set-up (la reconnaissance et les réglages des sources) est gardé dans l'app, dans les
  projets, et peut s'enregistrer, se charger et s'oublier. Cet état décide des sources proposées partout : flashage,
  enregistreur et découpeur, mixeur, effets, horloge, sortie, PANEL MIDI.
- Propositions d'intégration (25 novembre, à valider) :
  1. **Un seul modèle « sources »** : même hors multi-sources, l'app a une liste de sources, d'une seule entrée (le
     FM-1, reconnu tout seul). Le multi-sources n'est pas une autre app : c'est la même liste, avec jusqu'à 4 FM-1 et
     le set-up. Tout ce qui demande « quelle source ? » lit cette liste ; en mode simple la question ne se pose pas.
  2. **L'assistant de reconnaissance** (Réglages › Sources › Configurer), pas à pas :
     - l'app liste les FM-1 branchés (le hub, ses ports) ;
     - « Appuie sur une touche du FM-1 que tu veux appeler A » : l'app écoute tous les ports MIDI ; le port qui
       répond désigne l'appareil USB, son audio compris (le MIDI et l'audio d'un FM-1 sont sur le même appareil) ;
     - un nom et une couleur par FM-1 (A à D, « Lead », « Basse »…) ;
     - les rôles : qui donne l'horloge (un FM-1 ou l'app) et à qui elle est relayée ; où va le mix (le téléphone ou
       un FM-1) ; quel FM-1 joue l'émulé en PANEL MIDI ;
     - un test : un vumètre par FM-1, « joue une note sur chacun ».
  3. **Le set-up**, un objet à part (les sources, leurs noms, comment les retrouver : port du hub, identité du
     firmware, numéro de série s'il y en a ; leurs volumes, EQ, alignement ; les rôles) :
     - le set-up en cours est gardé dans l'app (retrouvé au lancement) ;
     - il est enregistré **dans chaque projet** ;
     - Réglages › Sources : **Enregistrer le set-up** (dans `FM1 Mix/Set-ups`), **Charger un set-up**, **Oublier le
       set-up** (vider le cache pour en refaire un) ;
     - à l'ouverture d'un projet ou d'un set-up dont les FM-1 ne sont pas ceux branchés : l'app propose de les
       rattacher (« ce FM-1 est-il A ? »), sinon l'assistant.
  4. **Ce que l'état change** :

     | Fonction | Mode simple | Multi-sources |
     | --- | --- | --- |
     | Mixeur | comme aujourd'hui | une tranche par FM-1 (+ émulé, boucles, master), une page de plus au-delà de 4 tranches |
     | Effets | piste FM-1 | une piste par FM-1 (FM-1 A à D) ; option : effets coupés pour soulager le processeur |
     | Horloge | celle du FM-1 | le maître choisi, relayée aux autres |
     | Sortie | téléphone ou FM-1 | téléphone ou le FM-1 choisi |
     | PANEL MIDI | le FM-1 | le FM-1 choisi |
     | Enregistreur, découpeur | tout, ou deux pistes | cases à cocher : tout, l'émulé, chaque FM-1, les boucles |
     | Flashage | le FM-1 branché | le FM-1 à flasher choisi (les autres mis en pause) |
     | Motion | faders et EQ des tranches | les tranches de chaque FM-1 aussi |
     | Émulé | toujours là | option : coupé (« multi sans émulé ») si le processeur ne suit pas |

  5. **Le bandeau** : en multi-sources, un petit indicateur (« 3 FM-1 ») ; le toucher ouvre Réglages › Sources.
- Ordre (révisé) : (0) le modèle « sources » à une seule entrée et le set-up gardé dans l'app et les projets, sans
  rien changer pour l'utilisateur ; (1) l'état multi-sources, l'assistant, 2 FM-1 lus en même temps ; (2) l'horloge
  maître et les rôles ; (3) la sortie vers un FM-1 choisi (pilote de l'app) ; (4) jusqu'à 4, les pages du mixeur ;
  (5) les sources dans l'enregistreur, le découpeur, les effets et le flashage.

### Un deuxième émulateur dans la session (demandé le 28 novembre)
- **Ajout** : dans les paramètres généraux, une option pour ajouter un deuxième émulateur à la session. Elle ajoute une
  page dans le panneau du milieu, avec l'interface de l'émulateur éteinte : on le démarre par le menu d'ouverture de
  firmware.
- **Qui reçoit les entrées** : les entrées du clavier et des pas du séquenceur vont à l'émulateur qu'on a sous les
  yeux. Même règle pour le PANEL MIDI quand il est activé.
- **Ce que ça change ailleurs** :
  - une entrée de plus dans les choix d'effet (l'émulateur 2 comme source) ;
  - une entrée de plus dans le master (une bande pour l'émulateur 2).
- **Bouton dans le bandeau** : un bouton actif, visible seulement quand il y a plusieurs émulateurs, pour choisir vite
  lequel est piloté par le clavier et les pads.
  - Il prend la place du bouton du slicer dans le bandeau. Le slicer passe sur la page d'enregistrement (plus besoin
    de raccourci dans le bandeau).
- Lié à : le test de faisabilité ci-dessous, et le choix du bandeau piano / pads.

### Test de faisabilité avant de charger un émulateur (demandé le 28 novembre)
- Avant de charger un émulateur (et donc le deuxième), une courte séquence masquée fait un test de charge invisible :
  la session est-elle jouable sur la puissance de ce téléphone, avec la charge qu'elle demande en stress test ?
- Un message sous le premier bandeau donne le résultat, en trois degrés : **vert** (valide), **orange** (à risque),
  **rouge** (très risqué). Il dit le degré de risque.
- À décider plus tard : ce que le test mesure (le temps de rendu par rapport au temps disponible, les « out
  underruns » du diagnostic, la chaleur), sa durée (il ne doit pas faire attendre), et si on peut charger quand même
  en rouge.

### Profils de session : régler l'interface et les fonctions selon la latence (demandé le 28 novembre)
- **Idée** : après le test de faisabilité, laisser l'utilisateur composer sa session. Il privilégie une latence basse
  au détriment de fonctions, ou l'inverse.
  - Une liste de fonctions à cocher, chacune avec son **poids sur la latence**.
  - Une **estimation du gain (ou de la perte) de latence** affichée avant de charger les choix.
  - Des **profils types** (par exemple « jeu en direct, latence minimale », « studio, toutes les fonctions ») pour aller
    plus vite.
  - **Jusqu'à 3 profils sauvegardés** par l'utilisateur.
- **Question posée : les fonctions ajoutées pèsent-elles sur la latence entre les deux machines ?** Ce que je sais
  aujourd'hui, de la lecture du code et du README :
  - La latence vient d'abord des **réserves du tampon audio** : 50 ms (émulé) et 60 ms (FM-1 branché) par défaut,
    20 ms et 25 ms avec « Latence basse » (README v0.11). C'est le réglage qui pèse le plus.
  - L'**horloge MIDI régularisée** (0.29.1) retarde l'horloge d'une durée fixe, un peu plus que la file audio (+3 ms
    de marge dans `engine.rs`), pour qu'elle arrive régulière : c'est ce que « Alignement des deux FM-1 » reprend. Les
    notes et les contrôles ne sont pas retardés.
  - Les autres fonctions (boucles, enregistreur, jauge du master, EQ, PANEL MIDI) ne rallongent pas un chemin audio en
    soi. Leur effet est indirect : elles prennent du processeur, et si le téléphone manque de temps (« out underruns »),
    il faut des réserves plus grandes, donc plus de latence. J'avais mesuré sur ordinateur que le suivi du PANEL MIDI
    coûte 0,08 µs par appel et l'horloge régularisée aucune charge notable.
  - **Je n'ai pas de mesure de latence par fonction**, donc pas de moyenne à donner : je ne veux pas inventer de chiffres.
- **Pour chiffrer** : mesurer, fonction par fonction, le coût en processeur sur ordinateur (banc de mesure déjà utilisé
  pour la 0.29.1), puis sur un vrai téléphone, et en déduire la réserve audio nécessaire donc la latence. On en tire
  la moyenne par fonction, et c'est elle qui alimente les poids de la liste à cocher.
- Lié à : le test de faisabilité (même mesure de charge), le deuxième émulateur (une fonction lourde), « Latence basse ».


## Performance et distribution

### Optimisation du processeur (réflexion)
- Où on en est : l'émulateur tourne avec son JIT ARM64 (activé sur Android dans la version de fm1-emu utilisée),
  l'horloge suit le minimum mesuré de chaque firmware ; la charge affichée tourne autour de 77-82 % avec Chordism.
- Ce que Harbor (markterm, autre app Android sur fm1-emu) a mesuré et fait :
  - une session ADPF (`PerformanceHintManager`, « 6 ms de travail pour 10 ms d'audio ») qui garde le moteur sur un
    gros cœur : de 72-93 % à environ 50 % de charge sur un firmware lourd, sans craquement ;
  - une version « release » (non debuggable) : le fil de l'interface tombe de environ un tiers de cœur à moins de 10 % ;
  - ne pas retenir une baisse d'horloge décidée quand l'app est en arrière-plan.
- 0.20 : la session ADPF et la priorité audio ont fait craquer et saturer plus vite. 0.20.1 retire la priorité ; l'ADPF
  devient un essai coupé par défaut (Réglages > Machine). À mesurer : avec et sans, et si besoin chercher ailleurs.
- Pour FM1 Mix, ensuite : (1) construire en release (en attente : d'autres modifications d'abord) ; (2) mesurer qui coûte quoi (moteur, capture USB et
  rééchantillonnage, effets, dessin de l'écran à 30 images/s) ; (3) dessiner moins souvent ce qui ne bouge pas.
- Plus loin : RemoteFM1 fait tourner beaucoup de firmwares recompilés pour l'hôte (`.rfm1`, en WebAssembly, et des
  cœurs natifs) au lieu de les émuler : bien moins de calcul, mais il faut le code source de chaque firmware et un
  moteur WebAssembly dans l'app.
- Faire tourner l'émulation sur un serveur web (un hébergeur) : non, la latence et les à-coups du réseau rendent le jeu
  en direct impossible.

### Installateur web de l'app
- Préparé (24 novembre) : `.github/workflows/release-apk.yml` (« Publish the app », à la main ou sur un tag) publie
  `fm1mix.apk` dans une release ; lien fixe dans le README :
  `https://github.com/RichAldana/FM1-Studio/releases/latest/download/fm1mix.apk`. Signé avec la clé du dépôt
  (`app/debug.keystore`) : les versions s'installent l'une sur l'autre. Reste ci-dessous : la clé privée, la page,
  les mises à jour dans l'app, Obtainium.
- 0.22 : le dépôt étant privé, le lien ne marchait que pour toi. Le workflow peut publier dans un dépôt public à part
  (`RichAldana/FM1-Mix`, variable `PUBLIC_REPO` et secret `PUBLIC_REPO_TOKEN`), avec le code source joint à chaque
  version (GPL-3.0). Lien pour tous : `https://github.com/RichAldana/FM1-Mix/releases/latest/download/fm1mix.apk`.
- LOOM-8 PANEL MIDI : site et installateur web préparés pour LOOM8-Remote (`pages.yml`, appelé par `release.yml`
  sur un tag `v0.18.2-pm1`), lien `https://richaldana.github.io/LOOM8-Remote/install/`.
- Une page (GitHub Pages) avec un bouton « Installer » qui pointe toujours vers le dernier APK publié, la version et les
  nouveautés, un QR code pour qui ouvre la page sur ordinateur, et le mode d'emploi pour autoriser l'installation.
- À faire :
  1. une clé de signature privée (dans les secrets GitHub) à la place de la clé de debug publique du dépôt ; changer
     de clé oblige à désinstaller une fois (sauvegarder d'abord la mémoire des firmwares) ;
  2. le workflow : sur un tag `v0.19`, construire l'APK signé et créer une release GitHub avec `fm1mix.apk` attaché ;
  3. la page `docs/index.html` publiée par GitHub Pages, lien fixe
     `https://github.com/<toi>/FM1-Studio/releases/latest/download/fm1mix.apk` ;
  4. dans l'app : « Mises à jour » qui lit la dernière release et propose de télécharger et d'installer ;
  5. en plus : la recette pour Obtainium (mises à jour automatiques depuis GitHub), et plus tard IzzyOnDroid.
- Option : sur la même page, l'installateur de LOOM-8 PANEL MIDI dans le navigateur (Chrome ou Edge), comme celui
  de Skiff.


## Archive (fait ou décidé)

### Motion recording (fait en 0.28)
- Choisi : enregistrer les gestes (pad, faders, EQ, potard et encodeurs de l'écran), un jeu de 4 patterns par piste.
- **Pas enregistrés** : les encodeurs du vrai FM-1 en PANEL MIDI (ils vont directement à l'émulé, sans passer par
  l'écran). À faire si besoin.
- À vérifier en jeu : le calage sur l'horloge du FM-1, la reprise en main (doigt, fader), la longueur 8 mesures.
- Plus tard, si besoin : le téléphone comme manette (gyroscope, accéléromètre) ; quantifier les gestes.

### Mon interface (fait en 0.50, demandé le 29 novembre)
- Fait : écran de composition (fonctions à cocher avec leur poids, estimation avant chargement, trois choix types, trois
  compositions à soi), interrupteurs réels (effets, boucles, radio, Motion, enregistreur, limiteur), pages retirées à la
  prochaine ouverture. Poids mesurés sur ordinateur (`docs/AUDIT-son-latence.md` §10).
- **En suspens** : (1) le gain réel sur la file apprise, à chiffrer avec les rapports de Mesurer du téléphone (avant /
  après), puis remettre des « ms » par fonction dans `InterfaceChoices.FUNCTIONS` ; (2) faire disparaître les pages sans
  rouvrir l'app (reconstruire la zone du milieu) ; (3) ajouter au choix le bandeau (clavier, pads), les faders et la
  fluidité de l'affichage (30 ou 15 images par seconde), qui pèsent sur le fil principal et pas sur le fil audio : pas
  encore mesuré ; (4) un effet par tranche est le cas le plus lourd (7 %) : proposer « un seul effet à la fois » ;
  (5) mesurer Motion (son coût est dans le fil principal, pas dans le fil audio).

## Réglages 0.51 : restes
- Alignement des deux FM-1 : à n'afficher que si un FM-1 est branché (toujours visible pour l'instant).
- À propos : titres repliables, la version est déjà en bout de ligne dans la racine.
- Pastilles : les autres pages (hors racine) n'en ont pas encore partout (p. ex. Sources).

## Shrub (Xfer Records) : ce que l'audit du guide a donné (29 novembre)
- Carte de CC d'usine (annexe C du guide) : 5 glide, 7 niveau, 16-19 macros 1-4, 20/21 position d'onde A/B, 22/23 warp A/B, 24/25 niveau A/B, 26 sub, 27 bruit, 28/29 désaccord A/B, 30 mélange A, 31 mélange du filtre, 70 drive, 71 résonance, 72 à 75 et 78 enveloppe 1, 74 cutoff, 76/77 LFO 1/2, 79 fat, 80 à 85 enveloppe 2, 86/87 LFO 3/4, 90 hyper, 91 à 95 et 102 à 110 effets, 111/112 EQ, 113/114 arpégiateur ; sustain 64 ; 120/123 panique ; 121 remise à zéro. Programme : change de préset (1-128). NRPN : 369 paramètres (la liste n'est pas dans la page lue). Canal : GLOBAL › MIDI CH (OMNI, 1-16, MPE). Trois profils de faders en sont tirés (0.52.2).
- **Reste** : les NRPN (le guide dit 369, sans les lister dans le texte lu) ; le profil du clavier ; les 8 encodeurs du FM-1 sous Shrub (le guide lu ne dit pas quel bouton envoie quoi) ; si l'émulateur fait tourner Shrub (il n'est pas dans la liste de fm1-emu). Licence : propriétaire, binaire seul : à ne pas embarquer ; demander à un humain avant tout ajout au catalogue.

## CC des firmwares (audit du 29 novembre, 0.52.3)
- FMini-1 : table par défaut FA_CC0 (50 contrôles) lue ; 3 profils faits (filtre/enveloppes, ampli/effets, contrôles). Restent : OSC et MIX (libellés exacts à relire dans fmg_field), ARP.
- OberVave : carte déduite du code (obv_params.h) ; 3 profils. Reste : vérifier le canal par défaut.
- CS-1 : pas de carte fixe, seulement les macros du Circuit Tracks (CC 80-87) et l'apprentissage MIDI ; 1 profil.
- Baud Girl : aucune documentation CC publique ni dépôt trouvé ; rien ajouté. À demander à son auteur(e).
- Licences : les trois dépôts sont listés GPL-3.0 au catalogue ; à faire confirmer par une personne.

## CC des firmwares, suite (0.52.4)
- FM-106 : tableau complet de 45 paramètres lu dans le manuel en ligne ; 3 profils. Restent : interrupteurs (PULSE/SAW/SUB SW 91/92/94, CHORUS 93) et séquenceur (102-108).
- ChoralRoot : CC communs seulement (1 profil). La carte par moteur (FM6, FM TONE, VA…) existe dans docs/MANUAL.md section 15 : un profil par moteur possible.
- CoralFlower : aucun tableau de CC de paramètres (seulement 1, 64, 120, 121, 123, pitch bend, RPN). Rien ajouté.
- Chordism : pas de carte fixe ; le CC est choisi à la main sur la page Control. Rien ajouté.

## Canal des faders et profils qui suivent le firmware (demandé le 29 novembre) : FAIT en 0.53.0, restes ci-dessous
- **Canal du profil d'un coup** : un réglage « canal du profil » qui change le canal des 8 faders en une fois (aujourd'hui : un curseur Canal par fader, ou l'apprentissage « bouge-le maintenant » qui prend CC et canal ensemble).
- **Profils enregistrables** : enregistrer l'état actuel des faders sous un nom (déjà possible), et pouvoir dupliquer un profil livré avec l'app pour en changer le canal ou les CC sans toucher à l'original.
- **Profils qui suivent le firmware** : l'app sait déjà lier un profil à un firmware (chargé à chaque ouverture de ce firmware). À faire : lier d'office les profils livrés à leur firmware (Shrub, FMini-1, OberVave, CS-1, FM-106, ChoralRoot), avec une proposition « Charger les faders de ce firmware ? » à la première ouverture ; un canal mémorisé par firmware (ex. ChoralRoot : canal MIDI Perform).
- À vérifier avant : où la liaison profil/firmware est faite aujourd'hui (MainActivity ~3537, Faders.kt) et si elle se défait quand on change de firmware.

- Restes 0.53.0 : Shrub n'est pas au catalogue, donc ses 3 profils ne sont proposés que le jour où il y entre (id « shrub » déjà prévu) ; profils par moteur de ChoralRoot ; la proposition n'a lieu qu'à l'ouverture choisie d'un firmware, pas au démarrage de l'app ; un profil livré lié est modifié en place quand on change CC/canal/origine (le dupliquer d'abord pour garder l'original).

## Site installateur FM1-Mix (29 novembre, patch livré à part)
- Fait (patch `site-installateur-patch.zip`, à pousser dans LOOM8-Remote et Skiff-Remote) : une seule page, l'installateur, en couleurs Juno-60 (panneau sombre, lettres crème, ambre), nom « FM1-Mix » en haut, choix LOOM-8 / Skiff gardé. Plus de manuel, émulateur, échantillons, sauvegarde, export, miroir, Learn Skiff ni émulateur Skiff. `pages.yml` simplifié (plus d'Emscripten côté LOOM8-Remote).
- Pas testé de bout en bout : le paquet publié n'est pas lisible d'ici. Testé : l'habillage et le choix, en capture d'écran.
- Décidé le 29 novembre : la page LOOM-8 renvoie vers la sauvegarde de FM1 Mix (Réglages › Flasher le FM-1 › Sauvegarder ce FM-1 maintenant) ; le lien « Editor » de la page Skiff est gardé (la restauration en a besoin).
- Pour tester : Actions › « Site » dans chaque dépôt, puis ouvrir `…/LOOM8-Remote/install/` et `…/Skiff-Remote/install/`.

## Faders et contrôleurs vers le FM-1 branché (demandé le 29 novembre)
- **Aujourd'hui** (vérifié dans le code) : les faders à l'écran et un contrôleur USB (nano…) ne pilotent que l'émulé (`sendFader` → `Native.midiIn` ; `MidiIn` envoie tout ce qui arrive au moteur natif). Vers le FM-1 branché, l'app n'envoie que l'horloge (`ClockOut`), la mise à jour du firmware et la sauvegarde.
- **À faire** : une option « Envoyer aussi au FM-1 branché » (ou « seulement au FM-1 ») pour les faders de l'écran, et un « MIDI thru » du contrôleur vers le FM-1 (notes et CC), par choix dans Contrôleurs MIDI. À décider : canal, filtrage (horloge exclue), et ce qui se passe quand le FM-1 fait lui-même PANEL MIDI.
- **Matériel** : un seul port USB-C sur le téléphone : FM-1 et contrôleur ensemble demandent un hub USB-C, de préférence alimenté (le FM-1 et le contrôleur tirent sur la batterie du téléphone). Pas besoin de « hub MIDI » : les deux sont des appareils USB class-compliant, le téléphone fait l'hôte. À essayer avec le nano.

## Ma session : compositions complètes (idée du 29 novembre, pas décidée)
- **Constat** : une composition (3 à soi + 3 types) garde aujourd'hui 6 fonctions (effets du pad, boucles, Motion, enregistreur, radio web, limiteur), la latence basse, les MHz et les fichiers de l'enregistreur. L'affichage (bandeau, base des pads, panneau de faders) est un réglage à part, dans Ma session mais hors composition.
- **Pourquoi ils n'y sont pas** : les poids de la composition sont ceux du fil audio, mesurés sur ordinateur (`function_cost.rs`, `docs/AUDIT-son-latence.md` §10) ; ces trois-là pèsent sur le fil principal, non mesuré, donc pas de chiffre inventé. Le bandeau et les faders se construisent au démarrage (comme les pages retirées : prochaine ouverture). La fluidité (30 ou 15 images par seconde) n'existe pas encore comme réglage.
- **Rien de technique ne l'empêche** : bandeau, base des pads et faders sont déjà des réglages de l'app ; les ranger dans la composition = les enregistrer avec elle et les appliquer au chargement.
- **Proposition (à valider)** : une composition garde aussi bandeau, base des pads, faders et fluidité ; à l'écran « charge non mesurée » pour ces trois-là ; bandeau et faders pris à la prochaine ouverture (pastille) ; une composition déjà enregistrée garde son affichage actuel (migration sans changement) ; la fluidité comme nouveau choix, ou laissée telle quelle : à décider.
- **Liés** : mesurer le coût du bandeau, des faders, de Motion et du minuteur du fil principal (Mesurer) ; retirer une page sans rouvrir l'app (reconstruire la zone du milieu).

## Skiff-Remote 2.7.2-pm1 (29 novembre, patch livré : `skiff-remote-2.7.2-patch.zip`)
- **Constat** : le fork (un seul commit « Remote Patch ») a pour sources celles de Skiff **2.7.2** (cast.c, SMK37.md, noinit_check.py identiques) avec le numéro « v2.7.1-pm1 », le README de la 2.7.1 et un `run_tests.sh` sans la ligne `noinit` de la 2.7.2. Le dépôt de Skiff a 2.7.2 comme dernière version (master = 2.7.2).
- **Fait** : version `v2.7.2-pm1` (felucca.c, panel_test.c, exemples des workflows), README sur la base du README 2.7.2 avec la note du fork, ligne `noinit` remise dans `run_tests.sh`, `ui_golden.txt` régénéré (42 images : écran de départ et À PROPOS portent la version ; 0 défaut de mise en page). Essais passés sur ordinateur : `panel_test` (avec et sans CDC), rendu de tous les écrans.
- **Pas fait / pas testé** : la compilation JieLi (pas d'outils ici) ; le reste de `run_tests.sh` (la compilation de `ui_test` échoue sur ordinateur aussi pour Skiff d'origine : instructions `csync` du matériel) ; le firmware sur le vrai FM-1. Si « le firmware ne marche pas » venait d'autre chose que la version, on ne le saura qu'au premier essai sur le FM-1 (voir `TESTS-A-FAIRE.md`, 0.29.2).
- **À faire après publication** : mettre `fallbackVersion` de Skiff-Remote à `2.7.2-pm1` dans `FirmwareCatalog.REMOTES` (la version de secours hors ligne) une fois la release publiée, sinon le lien de secours serait mort ; vérifier le nom du paquet `skiff-2.7.2-pm1.fwsc`.

## APK debug qui se ferme aussitôt (29 novembre, 21 h)
- **Constat** : `third_party/fm1-emu` est un **sous-module** (`.gitmodules`, son propre `.git`) : GitHub Desktop ne le pousse pas, c'est normal. Les workflows `build-apk.yml` et `release-apk.yml` le re-clonaient donc **au dernier état** de fm1-emu (`--depth 1`), pas à celui avec lequel l'app est faite (commit `7042b51`, 22 novembre). Depuis, fm1-core a changé (15 commits, 53 lignes dans `crates/fm1-core/src/lib.rs`, le 23 novembre).
- **Fait** : les deux workflows prennent maintenant ce commit précis (`7042b5127ce4e509ca5041f2cdb657e8e59488b9`). C'est une hypothèse, pas une preuve : le plantage peut aussi venir de l'app (0.51 à 0.53).
- **Si ça plante encore** : il faut la cause. L'app écrit une erreur Java dans `crash.txt` et l'affiche à l'ouverture suivante, mais pas un plantage du moteur (Rust). À demander : la dernière version qui s'ouvrait, et si une fenêtre d'erreur apparaît à la 2e ouverture.

## Build de Skiff-Remote : fontTools manquant (29 novembre, 21 h)
- Erreur : `gen_aa_icons.py failed … No module named 'fontTools'`. Skiff 2.7.2 génère ses icônes avec fontTools ; le constructeur partagé (`zvenson/fm1-build@v1`) n'a que Pillow.
- Corrigé dans `release.yml` (installe `fonttools` au début de l'étape `build`) et `pages.yml` (même besoin pour le site). Dans `skiff-remote-2.7.2-patch.zip`. LOOM8-Remote n'est pas touché (pas la même génération d'icônes).
- À vérifier : que le constructeur partagé laisse `pip install` ; sinon l'erreur suivante dira lequel.
- 21 h 13 : « tag already exists » : le 1er lancement à la main avait créé le tag `v2.7.2-pm1` avant l'échec du build. `release.yml` déplace maintenant un tag sans release sur le commit en cours (`git tag -f`, `push -f`). Sans ce correctif : supprimer le tag sur GitHub (Tags › ⋯ › Delete).
- 21 h 30 : 2e échec du build : l'image dépasse la mémoire du FM-1 (`.ram_text will not fit in region XIP`, **880 octets en trop**) et `__floatunsisf` manque (conversion entier vers flottant dans `uac_play`, USB PLAY).
  - Fait (3e version) : `uac_play` en calcul entier (~130 octets de moins) et **SYNC OUT retiré** (idée de Richard : le sync pour Pocket Operators) : `FELUCCA_SYNC_OUT 0` par défaut dans felucca.c, plus le code `sync_out.c` ni les 3 lignes SYNC OUT / SYNC PPQN / SYNC INVERT du menu AUDIO. **USB PLAY est de retour.** Estimation locale (Thumb, pas la vraie chaîne JieLi) : sync ≈ 600 octets + l'entier ≈ 130 : proche des 880 à gagner, **marge incertaine**.
  - Si ça déborde encore : le message donnera l'écart, on retirera autre chose (pistes : un effet d'insert, `pl_sysex`). `-DFELUCCA_SYNC_OUT=1` rétablit le sync (sync_out_test le fait).

## Boucles : panoramique et enveloppe ADSR dans l'édition, et l'aimant (demande de Richard, 29 novembre, 23 h 50)
- Demande : le **panoramique** et l'**enveloppe ADSR** (attaque, déclin, maintien, relâchement) doivent être accessibles dans l'édition de la boucle, le menu ouvert par le **bouton vert en haut à droite**.
- État du code : les deux existent déjà dans la feuille de réglages de la boucle (`MainActivity` : groupes « Enveloppe (au départ et à l'arrêt) » et « Volume », avec « Panoramique »), mais **pas** dans l'écran du passage (`PassageView`, « Boucle n · le passage ») où se trouvent l'onde, les poignées, les mesures et l'aimant. À éclaircir : quel écran ouvre le bouton vert de Richard. S'il s'agit de l'écran du passage : y ajouter une zone « Son » (panoramique + 4 curseurs ADSR), ou un bouton qui ouvre cette feuille de réglages depuis le passage.
- **Précisé par Richard (23 h 50, capture)** : l'écran est bien « Boucle 2 · le passage » (`PassageView`). Décisions :
  - **Renommer « AIMANT » en « CALAGE »**, choix « attaques », « zéro », « libre » (au lieu de « aux attaques », « au zéro », « non »).
  - **Explication derrière une petite pastille « ? »** à côté du mot CALAGE (une fenêtre courte au toucher), pas de texte permanent : la fenêtre reste légère.
  - **Panoramique et ADSR** : l'écran est déjà plein (l'onde prend la hauteur). Proposition : une pastille **« SON »** sur la ligne du calage, à droite, qui ouvre une petite feuille avec Panoramique, Attaque, Déclin, Maintien, Relâchement (les mêmes curseurs que la feuille de réglages de la boucle, mêmes valeurs). Le résumé sur la pastille (« pan G20 · A 5 ms »). À valider avec Richard avant de coder.
- **Changement de décision de Richard (23 h 52)** : l'ADSR doit être **sur la même fenêtre que l'onde**, pour faire des essais à la volée (avec « Écouter en boucle » qui tourne). Donc **pas** de feuille derrière une pastille « SON » : à la place, dessiner l'**enveloppe par-dessus l'onde du passage** (courbe attaque, déclin, maintien, relâchement avec 3 points qu'on tire au doigt : fin de l'attaque, fin du déclin / niveau du maintien, début du relâchement), et le **panoramique** en un curseur fin sous l'onde ou dans la rangée du calage. Valeurs en ms et % lues sur la courbe pendant qu'on tire ; mêmes champs que la feuille de réglages de la boucle (`atkMs`, `decMs`, `susPct`, `relMs`, `panPct`) et `loopBank.apply(i)` à chaque geste, pour l'entendre tout de suite. La hauteur de l'onde est à réduire un peu (elle occupe presque tout l'écran).
- **Renommer la boucle (Richard, 23 h 52)** : **correction après audit : un nom existe déjà**, « Nom sur le bouton » (`Slot.label`, 10 caractères, 3e ligne du groupe « Fichier »), mais il est mal placé et le titre de la feuille et l'écran du passage montrent le nom du **fichier** (`Slot.name`, `loopBank.displayName(uri)`). Voir l'audit ci-dessous. Ancienne note : `Slot.name` existe mais l'écran du passage affiche le nom du fichier (`loopBank.displayName(uri)`). À faire : une ligne « Nom » en haut de la feuille de réglages de la boucle (saisie libre, 24 caractères au plus ; vide : le nom du fichier), le nom affiché dans la feuille, l'écran du passage, la case de la boucle et enregistré avec le projet.
- **Aimant** (`PassageView`, ligne « AIMANT ») : au moment où l'on lâche une poignée de début ou de fin du passage, elle est attirée : « aux attaques » (vers l'attaque la plus proche, à 80 ms près, pour couper juste sur un coup), « au zéro » (vers le point où l'onde passe par zéro, pour éviter un clic) ou « non » (elle reste où on l'a lâchée). Le nom prête à confusion : à renommer en « Calage des poignées » ou « Cale sur », avec une explication d'une ligne sous les trois choix.

## Audit du menu de réglages d'une boucle (`loopSettings`, 29 novembre, 23 h 58)
- **Constat** : une seule page défilante d'environ **45 lignes en 12 groupes** : Fichier (3) › Lecture (7 choix) › Hauteur (2 curseurs) › Suivre le tempo (1 bascule + 1 sous-page + infos) › Départ calé sur l'horloge (6 choix + 1 curseur) › Ou sur un autre événement (7 choix + sous-options) › Arrêt (3) › Horloge suivie (3) › Enveloppe (4 curseurs) › Volume (2 curseurs) › Vider la case › un long paragraphe d'aide.
- **Problèmes** :
  1. Trop long : on cherche le volume ou l'enveloppe tout en bas, après le départ ; l'ordre ne suit pas l'usage (jouer › régler le son › caler).
  2. Le **nom existe déjà** (« Nom sur le bouton ») mais enfoui, limité à 10 caractères, et le titre montre le nom du fichier.
  3. « Lecture » mélange le sens (5 choix) et la répétition (en boucle / une fois) sous le même titre.
  4. « Départ » : 13 lignes + sous-options ; le même contenu existe déjà dans la feuille de l'appui long sur le numéro (`loopTriggerSheet`) : doublon.
  5. Libellés à double langue dans le texte (« Aléatoire (random) », « Aller-retour ↔ (ping-pong) ») ; « Centièmes » (des cents), « Un nombre de mesures » peu clairs.
  6. Pas de résumé des réglages avancés : on ne voit pas d'un coup d'œil le départ, l'arrêt, la hauteur.
  7. Long paragraphe d'aide en bas, que personne ne lit.
  8. À confirmer : « Vider la case » (action destructive) demande-t-elle une confirmation ?
- **Propositions** (feuille d'accueil courte, environ 14 lignes, avec résumés à droite) :
  - Titre : « Boucle 2 · NOM » (le nom donné, sinon le fichier).
  - **Fichier** : fichier (nom du fichier · durée) ; **Passage ›** (ouvre l'écran du passage, où seront le calage, l'ADSR et le panoramique) ; **Nom ›** (placé ici, en premier, et jusqu'à 24 caractères ; le bouton coupe à 10).
  - **Lecture** : « Sens » (en avant, à l'envers, aller-retour, aléatoire, glitch) puis « Répétition » (en boucle, une seule fois) en deux groupes.
  - **Départ ›** (sous-page, la même que l'appui long : fin du doublon), résumé « Au prochain 1 mesure ».
  - **Arrêt et horloge ›** (sous-page), résumé « Même pas · master de l'app ».
  - **Hauteur et tempo ›** (sous-page : demi-tons, réglage fin en cents, suivre le tempo, tempo d'origine), résumé « +2 · suit le tempo ×1,05 ».
  - **Son** : Volume en curseur ici ; **panoramique et ADSR : seulement sur l'écran du passage** (plus dans la feuille) ; une ligne « Enveloppe et panoramique › » y renvoie.
  - **Vider la case** en bas, en rouge, avec confirmation.
  - L'aide de l'horloge passe derrière une pastille « ? ».
- **À décider avec Richard** : sous-pages ou tout sur une page ; nom jusqu'à 24 caractères ou rester à 10 ; panoramique et ADSR retirés de la feuille ou gardés en double.

## 0.54.0 : pads 808, noms de faders, pastilles de l'enregistreur (29 novembre, 22 h 50)
- **Pads** : `PadsView` redessiné (touches hautes, rouge / orange / jaune / crème par groupe de 4, voyant en haut, numéros dessous, rail sous chaque rangée, la touche s'enfonce de 2 dp). Le voyant s'allume quand le pad est pressé (ici ou sur le FM-1 branché) ; **il ne montre pas encore les pas actifs ni le pas joué du séquenceur** (l'app ne les connaît pas : à étudier). Le cadre ambre de la maquette n'est donc pas dessiné.
- **Faders** : nom de 6 caractères au plus (majuscules, chiffres, espace, `- . / +`), saisi dans la feuille du fader (« Nom au-dessus du fader »), écrit en 5e champ `:NOM` de la ligne (profils et projets), police réduite si trop long. Les profils livrés des firmwares (FM-106, FMini-1, OberVave, ChoralRoot, CS-1, Shrub) ont de vrais noms ; une copie déjà installée et non modifiée est mise à jour une fois (`faderNamed`). Pas de nom sur les profils de contrôleurs (nanoKONTROL, etc.) ni sur FMini-1 CTRL (CC 21 à 26) et F.ENV 46-49 : noms inconnus.
- **Enregistreur** : 3 pastilles sous le chrono, SOURCES (les sources prises : ouvre « Contenu »), FICHIERS (le format : résolution, fréquence, canaux), RADIO (station, lecture, volume ; seulement si la fonction radio est active ; voyant vert quand elle joue). Sources et Fichiers refusées pendant un enregistrement ; la radio reste accessible.
- **Écart avec la maquette** : la fenêtre FICHIERS n'a pas « un fichier par source », dossier ni nom (ils n'existent pas dans l'app : dossier fixe Musique/FM1 Mix). À ajouter si voulu.
- Dans `tools/midi_check` : tests des noms de faders (écriture, lecture, nettoyage, anciennes lignes).

## Pads de 16 pas : un visuel inspiré du séquenceur du TR-808 (idée de Richard, 29 novembre, 22 h)
- Constat (Richard) : l'organisation des pads (`PadsView.kt` : 16 pads, 4 groupes de 4, 2 rangées de 8) est bonne, mais le visuel ne lui plaît pas. Référence : la photo du TR-808 (touches hautes et étroites, couleurs par groupe de 4).
- Proposition, d'après la photo :
  - **Forme** : chaque pas est une touche **haute et étroite** (environ 1 de large pour 1,6 de haut, coins très peu arrondis), pas un carré. Une seule rangée de 16 si la largeur le permet (environ 20 dp par touche sur un téléphone de 360 dp, avec 4 dp d'écart) ; sinon 2 rangées de 8 comme aujourd'hui, mêmes touches.
  - **Couleur par groupe de 4**, comme le 808 : pas 1-4 rouge, 5-8 orange, 9-12 jaune, 13-16 blanc crème. Le teinte donne le repère de temps sans aucun texte.
  - **Voyant** : une petite pastille (LED) en haut de chaque touche, éteinte (rouge sombre) ou allumée (rouge vif avec un léger halo). Elle s'allume pour un pas actif et suit le pas joué.
  - **Chiffres 1 à 16** gros et gras en dessous, comme sur le 808 (le 808 recommence à 1 après 12 ; ici 1 à 16 d'affilée).
  - **Bandeau sous les chiffres** : un fin rail gris sombre sur toute la largeur, avec un petit repère par groupe de 4 (dans le 808, des barres de croches).
  - **Appui** : la touche s'enfonce de 2 dp (ombre réduite) et la vélocité par la hauteur du doigt reste, avec un bref éclair du voyant.
  - **Palette** : fond du panneau gris très sombre (#1e1f22), touches mates avec un léger dégradé haut-bas, façon plastique ; cohérent avec le thème Juno-60 du reste de l'app.
- **Choix de Richard (29 novembre, 22 h 02) : mode portrait, 2 rangées de 8**, d'après la maquette (touches 30 x 48 dp, 4 couleurs par groupe de 4, voyant en haut, chiffres 1 à 16 dessous, rail gris sous chaque rangée, cadre ambre sur le pas joué). Le paysage n'est pas retenu.
- (Options d'origine, tranchées ci-dessus) : 16 touches sur une rangée (plus fidèle au 808) ou 2 rangées de 8 (plus grosses, plus faciles au doigt) ; garder la 1re touche de chaque groupe ambrée seule, ou les 4 couleurs complètes. Mon avis : une rangée de 16 en paysage, 2 rangées de 8 en portrait.
- Avant de coder : je peux dessiner une maquette (image) pour valider. Couleurs des groupes à vérifier sur fond clair et sombre. Les pads doivent rester pressables sans erreur à 20 dp de large (test au doigt).

## Panneau de faders : renommer l'étiquette d'un fader (idée de Richard, 29 novembre, 21 h 55)
- Idée : l'utilisateur donne son propre nom à l'étiquette qui surplombe chaque fader (aujourd'hui « CC 74 »), par exemple « CUTOFF », « RESO », « ATK ».
- Longueur proposée : **6 caractères au maximum**. Huit faders sur la largeur d'un téléphone (environ 45 dp chacun), l'étiquette en gras 11 sp : 6 lettres majuscules tiennent sans réduire la police ; au-delà ce serait coupé ou illisible. Variante : 8 caractères avec une police qui rétrécit, moins lisible.
- Saisie : champ limité à 6 caractères (compteur visible), tout en majuscules pour la cohérence, lettres, chiffres, espace et quelques signes (`-` `.` `/` `+`) ; vide = revient à « CC 74 ».
- Où : appui long (1,5 s) sur le fader ouvre déjà « donner un CC » ; y ajouter une ligne « Nom » (ou une feuille « Fader : CC, canal, nom »). Le nom est une 5e donnée du fader, à côté de `cc:ch:origin:value`.
- Profils : le nom suit le fader dans le profil enregistré. Le format actuel (ligne 3 : huit champs `cc:ch:origin:value` séparés par `|`) devra gagner un 5e champ optionnel `:nom` (les anciens profils, sans nom, se lisent comme avant ; vérifier avec `tools/midi_check/check.sh`). Les profils livrés peuvent recevoir de vrais noms (CUTOFF, RESO, ATK, DEC, SUS, REL, LFO, MIX…) : bien plus lisible que « CC 74 ».
- Les « conseillés » par firmware (cat:<id>) en profiteraient en premier.

## 0.53.2 : cause trouvée du plantage au démarrage (29 novembre, 21 h 45)
- Symptôme (Richard) : installée, ferme aussitôt, aucune fenêtre de rapport. Cause probable : `ifOff` (Mon interface) lisait `prefs` (`getSharedPreferences`) dans le constructeur de MainActivity, avant que l'Activity soit rattachée : plantage avant `onCreate`, donc ni crash.txt ni repères. Corrigé : lecture au premier usage. Présent depuis l'ajout de « Mon interface ».
- Si ça plante encore : la cause est ailleurs, et la fenêtre de la 0.53.1 s'affichera à l'ouverture suivante.

## 0.53.1 : démarrage qui plante (29 novembre, 21 h 30)
- Ajouté : `Crumb.kt`, des repères écrits sur le disque pendant le démarrage (onCreate, démarrage du moteur, audio). Si l'app a été fermée net par le moteur (Rust) ou le pilote audio, l'ouverture suivante affiche où elle s'est arrêtée (avec « Copier »), et **ne relance pas l'émulé toute seule** (« Touche ⏻ pour réessayer ») : l'app s'ouvre donc, même si le moteur plante.
- Limite : un plantage **après** « ready » n'est pas repéré par les repères ; un plantage Java l'est par `crash.txt` comme avant.
- Cause du plantage : toujours inconnue (hypothèses : moteur fm1-emu plus récent que le commit prévu, corrigé dans les workflows ; ou le code 0.51 à 0.53). Le rapport d'ouverture dira laquelle.
- Dernière version qui s'ouvrait chez Richard : **0.29.2** (dit le 29 novembre, 21 h 18). Entre elle et la 0.53.1 : beaucoup de changements (sortie AAudio depuis 0.49, ADPF, Ma session, menus, catalogue…). Si le rapport d'ouverture ne suffit pas, chercher dans cet écart.

## 0.54.1 (30 novembre) : fait
- Réglages de la boucle en sous-pages (Départ, Arrêt et horloge, Hauteur et tempo), nom 10/5 caractères, panoramique et ADSR sur l'écran du passage, CALAGE + « ? », confirmation avant de vider. Reste : rien dans la liste de l'audit, sauf l'aide « ? » de l'horloge (mise en note dans sa sous-page).

## 0.54.2 : fait
- Pads : les 16 pads = les 16 touches blanches, bande de 11 noires avec leur note, numéros sur les touches, réglage « première touche » retiré (pref `padBase` ignorée, inoffensive).

## 0.54.3 : fait, et à décider
- Fait : release sur la fin de passe (`pass_taper`, loops.rs, test à l'appui), EQ par boucle (sources EQ 4 à 7, `Eq3` avant la somme des boucles), voyants des pads, noires sans texte.
- **À préciser avec Richard : « le mode avec une autre boucle » du départ.** « Après une autre boucle » existe déjà (Départ › Ou sur un autre événement, après N lectures de l'autre, N tiré entre deux nombres). Idée possible : « En même temps qu'une autre boucle » (part au départ de l'autre).

## 0.54.4 : fait
- Départ de boucle « En même temps qu'une autre boucle » (TRIG_WITH, chaînes possibles) ; déclencheur d'armement de l'enregistreur choisi (pastille DÉPART). Le texte « Armé : j'attends la mesure ou la première note » de l'enregistreur n'en tient pas encore compte (à adapter).

## Idée (Richard, 30 novembre) : le micro comme source de l'enregistreur
- Une source de plus à côté de Mix / Émulé / FM-1 / Boucles / Radio : « Micro » (le micro du téléphone, ou un micro USB / casque que le téléphone expose).
- Déjà là : la permission `RECORD_AUDIO` (demandée pour l'entrée USB du FM-1), `AudioIo` qui sait ouvrir un `AudioRecord`, le moteur d'enregistrement par source (`Source` dans recorder.rs) et le déclencheur d'armement par source (0.54.4).
- À faire : un 2e `AudioRecord` (source `MIC` ou `UNPROCESSED`, sans AGC ni annulation d'écho, sinon le son est abîmé) qui alimente un tampon du moteur ; `Source::Mic` (fichier, pastille SOURCES, déclencheur « note du micro », jauge) ; choix du micro si plusieurs ; test Rust sur le tampon.
- Questions : (1) enregistrer seulement le micro, ou aussi l'entendre dans le mix pendant qu'il enregistre (risque de larsen sans casque) ? (2) un volume de micro dans le mixeur ? (3) le micro peut-il tourner en même temps que l'entrée USB du FM-1 ? Selon les téléphones, Android n'ouvre pas toujours deux entrées à la fois : à tester.

## Idée (Richard, 30 novembre) : choisir les effets par deux pastilles et une fenêtre légère
- Aujourd'hui : l'écran des effets (FxPadView) montre deux bandeaux à faire coulisser pour choisir l'effet de chaque côté.
- Proposition : deux pastilles (une par effet, avec son nom et un point si actif) ; un appui ouvre une **fenêtre légère par-dessus** (une liste courte par type : delay, reverb, filtre…), l'effet se choisit d'un appui ; la fenêtre se ferme en touchant **hors d'elle**, en choisissant, ou avec Retour. Le pad XY reste visible derrière (assombri), pour entendre l'effet choisi tout de suite.
- À décider : la fenêtre se ferme-t-elle dès qu'on choisit un effet, ou reste-t-elle pour en essayer plusieurs ? À montrer d'abord en image (comme les pads) avant de coder. Tous les textes via `tr()`.

## LOT À LANCER AU « GO » DE RICHARD (rien n'est codé ; version visée 0.55.0)
Décisions validées :
1. **Effets : deux pastilles TYPE et EFFET + fenêtre légère** (image validée : `effets-pastilles.png`). Remplace les deux bandeaux qui coulissent (rangées 0 et 1 de `FxPadView`, `scroll[0..1]`). La fenêtre reste ouverte après le choix d'un effet (on peut en essayer plusieurs) ; elle se ferme en touchant hors d'elle, ou avec Retour. Choisir un type charge son premier effet et montre la liste de ses effets. Pastille ouverte : contour ambre. Le pad gagne la place des deux bandeaux. Pad XY visible derrière, assombri. Textes via `tr()`.
2. **Micro comme source de l'enregistreur** : `AudioRecord` micro sans traitement (UNPROCESSED, sinon MIC), `Source::Mic`, dans la pastille SOURCES, déclencheur « note du micro » (pastille DÉPART), jauge de niveau, choix du micro s'il y en a plusieurs, test Rust sur le tampon. Choix par défaut (à confirmer par Richard) : micro **enregistré seulement**, pas dans le mix (pas de larsen), pas de volume dans le mixeur ; à tester sur son téléphone : micro en même temps que l'entrée USB du FM-1.
3. **Texte d'attente de l'enregistreur** : « Armé : j'attends… » doit citer le déclencheur choisi (pastille DÉPART).
Dans ce lot, à la demande : un seul zip, tests à ajouter à `TESTS-A-FAIRE.md`, `cargo test` et les deux contrôles Kotlin avant l'envoi.

## VALIDÉ par Richard (30 novembre, 9 h 23) et ajouté au lot « au go » : réglages de boucle sur 2 niveaux (image `boucle-menu.png`)
- Premier niveau, 9 lignes : Nom › · Fichier et passage › · Lecture › (sens + répétition) · Départ › · Arrêt et horloge › · Hauteur et tempo › · Volume (curseur) · Égaliseur › · Vider la case. Chaque ligne à flèche montre son état.
- 2e niveau « Lecture » : Sens (5 choix) et Répétition (2). « Fichier et passage » : choisir un autre WAV, Passage (ouvre l'écran de l'onde).
- Rien ne change sur le panneau des boucles : le tap sur la case (choisir un WAV), le bouton vert (`onSettings` → cette feuille), l'appui long sur le numéro (`loopTriggerSheet`, avec « Tous les réglages… ») et l'ouverture directe du passage (`onPassage`, et au-delà de 30 s à l'import) gardent les mêmes appels ; seule la feuille `loopSettings` est réorganisée. « Fichier et passage › » garde les gestes actuels (`sh.close(); chooseLoopFile(i)` / `sh.close(); openPassage(...)`).
- Lot au go : 1. effets en pastilles ; 2. micro ; 3. texte d'attente de l'enregistreur ; **4. réglages de boucle sur 2 niveaux** (0.55.0).

## Recherche (Richard, 30 novembre) : caler les boucles les unes avec les autres (tempo, longueur logique)
- **Déjà là** : une boucle peut suivre le tempo (étirée sans changer sa hauteur, facteur 0,5 à 2 ; bon son de 0,75 à 1,5), son tempo d'origine vient de sa longueur et de son nombre de mesures (deviné : le nombre de mesures qui la met le plus près de 120 BPM entre 70 et 180) ou est tapé ; départ calé sur la mesure (quantification) ; horloge suivie au choix. Voir `LoopTempo.kt`.
- **Manque** : (1) aucune mesure du tempo *dans le son* (le devinage ne regarde que la durée) ; (2) pas de réglage d'ensemble « caler toutes les boucles » ; (3) pas de calage de la longueur sur un nombre entier de mesures ; (4) rien sur la tonalité.
- **Étapes proposées** : A. réglage de fond « Caler les boucles sur le tempo » (facile : active le suivi sur toutes, devine les mesures, signale celles dont le facteur sort de 0,75 à 1,5 avec une suggestion ×2 / ÷2) ; B. mesure du tempo dans le son (moyen : analyse des attaques au chargement, plusieurs candidats, confirmation « ≈ 92 BPM ? » ; à valider sur de vrais fichiers de Richard, je ne peux pas le garantir sur n'importe quel son) ; C. longueur logique (moyen : le passage se cale sur N mesures à partir de B ; les demi/double tempos et le début de la 1re mesure restent à confirmer à l'oreille) ; D. tonalité (difficile et peu fiable : à laisser).
## Idée (Richard, 30 novembre) : bouton « transposition » sur chaque boucle
- Un bouton sur la case ; on appuie et on garde le doigt : un potard (vertical ou horizontal) se joue du doigt ; on lâche : la valeur est gardée et le potard disparaît.
- Mesuré ici (serveur) : changer la hauteur d'une boucle de 8 s refait un rendu en environ 0,12 s ; sur un téléphone plus lent, compter 0,3 à 0,6 s. Donc pas de glissé instantané : prévoir des crans de demi-tons (−12 à +12), un rendu lancé quand le doigt s'arrête ~150 ms (le moteur sait déjà prendre le plus récent, `generation`), la valeur lue sous le doigt en grand. Pour un vrai glissé en temps réel : un 2e moteur (variation de vitesse, qui change aussi la durée) pendant le geste, puis on revient au rendu qui garde la durée ; plus long à faire.
- Le réglage existe déjà (demi-tons et cents dans Hauteur et tempo) : le potard serait un raccourci, sur le même `Slot.semi`.

## DÉCISIONS de Richard (30 novembre, 9 h 40)
- **Transposition par boucle : on part sur les crans instantanés** (pas de vrai glissé). Pastille ♯ sur chaque boucle ; appui gardé = potard à crans de demi-tons (−12 à +12) ; au lâcher la valeur reste et le potard disparaît. Les rendus voisins (±1 à ±3 demi-tons autour de la valeur) sont calculés à l'avance en tâche de fond, le passage de l'un à l'autre est instantané avec un fondu court, la durée et la place dans la mesure sont gardées, l'enregistrement reste propre. Limiter la mémoire (≈1,4 Mo par rendu de 8 s stéréo). Même réglage que `Slot.semi`.
- **Calage des boucles : les 4 étapes sont sauvegardées pour plus tard (voir « Recherche … caler les boucles » plus haut), on démarre par l'étape A** : réglage de fond « CALER » (activable) qui active le suivi sur toutes les boucles, devine les mesures, signale par un badge (vert : bon, ambre : facteur hors 0,75 à 1,5) et propose ×2 / ÷2 d'un appui sur le badge. B (mesure du tempo dans le son), C (longueur logique), D (tonalité) : plus tard.
- Interface montrée avant tout code : image `boucles-transpose-calage.png` (en attente de validation).

## Précisions de Richard (30 novembre, 9 h 38) sur la transposition et le calage
- Bandeau CALER en haut du panneau des boucles : OK.
- Potard de transposition : **centré au-dessus du doigt** quand il est actif (bille fixe au-dessus du doigt, échelle des demi-tons qui défile dessous, geste relatif : un cran = un demi-ton ; au lâcher la valeur reste et la règle disparaît). Image `boucles-transpose-v2.png`.
- **Rangée de la boucle : on retire le bouton « répétition » (↻).** La boucle est la norme ; seul « 1× » (une seule fois) se voit, écrit sur le bouton du sens (« → 1× ») quand il est réglé. Le carré libéré sert à la pastille ♯. **Reste à décider : comment on bascule en 1×** (proposition : appui long sur le bouton du sens, et toujours dans Réglages › Lecture › Répétition).
- Lot « au go » : 5. transposition par crans instantanés (pastille ♯, règle au-dessus du doigt, rendus voisins précalculés) ; 6. calage, étape A (bandeau CALER, badges, feuille ×2 / ÷2).

## Correction (Richard, 30 novembre, 9 h 41) : 1× et potard
- **Répétition** : un seul bouton comme les autres modes, un appui : ↻ (terne, la norme) ou 1× (allumé, ambre). C'est déjà un seul bouton dans le code (`LoopsView`) : retirer « ↻ » ne libère donc pas de place. Pour loger ♯ : l'état du calage (badge ≈120 ×1,0) passe sur la ligne du nom, à côté de la durée, et ♯ prend la place du badge dans la rangée des boutons.
- **Transposition** : un **vrai potard rotatif posé à côté du doigt** (à gauche, pas sous la main), qui tourne selon que le doigt monte (vers +) ou descend (vers −), un cran = un demi-ton (retour haptique léger à chaque cran), la valeur au centre. Plus de règle horizontale. Au lâcher : la valeur reste, le potard disparaît. Image `boucles-transpose-v3.png` (remplace v2).

## LOT DU 30 NOVEMBRE : FAIT en 0.55.0 (lancé au « go » de Richard, 10 h 39) ; liste d'origine ci-dessous
Tout est validé par Richard ; rien n'est codé. À la livraison : un seul zip, tests ajoutés à `TESTS-A-FAIRE.md`, `cargo test` + les deux contrôles Kotlin avant l'envoi.
1. **Effets en pastilles** TYPE et EFFET + fenêtre légère (image `effets-pastilles.png`) : reste ouverte après un choix, se ferme au toucher dehors ou Retour.
2. **Micro, source de l'enregistreur** (par défaut : enregistré seul, pas dans le mix ni dans le mixeur ; à tester avec l'entrée USB du FM-1).
3. **Texte d'attente de l'enregistreur** : cite le déclencheur choisi (pastille DÉPART).
4. **Réglages de boucle sur deux niveaux** (image `boucle-menu.png`) : 9 lignes au premier niveau, sous-pages Lecture et Fichier et passage.
5. **Transposition par boucle, crans instantanés** (image `boucles-transpose-v3.png`) : pastille ♯ par boucle, potard rotatif à côté du doigt, crans de demi-tons −12 à +12 avec haptique, rendus voisins (±1 à ±3) précalculés en tâche de fond, fondu court, durée gardée ; au lâcher la valeur reste. Bouton de répétition unique ↻ (terne) / 1× (ambre), badge de calage déplacé sur la ligne du nom.
6. **Calage des boucles, étape A** : bandeau CALER en haut du panneau, suivi du tempo activé sur toutes les boucles, mesures devinées, badges vert/ambre (zone 0,75 à 1,5), feuille ×2 / ÷2 d'un appui sur le badge ambre. Étapes B, C, D gardées pour plus tard.
7. **Raccourci vers « Vitesse des potards »** : maintenir 1,5 s sans bouger sur le potard MASTER de l'App (écran du FM-1 émulé) ouvre un potard flottant « Vitesse des potards » (voir la forme décidée ci-dessous ; la feuille `knobSpeedPage`, sous Réglages › … › Vitesse des potards, ne change pas). Cette feuille règle le ralentissement/l'accélération des crans (KNOB 1 à 4, un cran tous les quatre / deux / comme tourné / deux crans par cran, et SELECT/ALGO/PRESET) : le bug de crans persiste et le réglage est loin dans les réglages centraux. Cela n'a rien à voir avec le volume du MASTER.
   - **Forme décidée (Richard, 30 novembre, 10 h 04) : sur le modèle du potard de transposition des boucles** : une fois les 1,5 s passées, un petit potard rotatif apparaît **à droite du doigt** (pas de place à gauche : le MASTER est au bord gauche), avec la valeur affichée (¼×, ½×, 1×, 2×). Sans lever le doigt : monter ou descendre fait tourner le potard et change de **cran instantané** entre les quatre valeurs de `KNOB_SPEEDS`. On lève le doigt : la valeur est gardée (`fwPut("knobQ")` + `applyKnobSpeed()`, comme la feuille) et le potard disparaît. Pas de feuille à ouvrir pour le cas courant ; la feuille complète (avec « Aussi SELECT, ALGO et PRESET ») reste dans les réglages. Même dessin et même code de rendu que le potard ♯ des boucles (à factoriser : une seule vue de potard flottant, deux usages).
   - À trancher au moment du lot : où mettre l'accès à « Aussi SELECT, ALGO et PRESET » depuis ce geste (proposé : rien, il reste dans les réglages).
   - Réalisation prévue : `PanelView` (`press`, `HIT_POT`) arme un délai de 1,5 s (`postDelayed`), annulé si le doigt bouge de plus de ~12 px ou se lève ; au bout, retour haptique long (`LONG_PRESS`), le potard ne bouge plus, et le potard flottant prend le doigt ; `onPotHold` (nouveau) prévient `MainActivity`. Le glissé normal du MASTER n'est pas changé. À ajouter à `TESTS-A-FAIRE.md` : appui bref et glissé inchangés ; appui long fait apparaître le potard à droite du doigt ; monter/descendre change de cran ; lever le doigt garde la valeur ; le volume ne bouge pas pendant l'appui.
8. **Page « Tempo » et pastille métronome** (images `tempo-options.png`, `tempo-pastille.png`) : la pastille (icône de métronome, orange quand un tempo tourne) prend la place du bouton ■ dans `machineBar` ; elle ouvre une fenêtre légère (Auto / FM-1 / Émulé / App, état de qui mène et qui suit, « ▶ Départ », « ■ Tout arrêter », « Plus de réglages › ») ; la page complète « Tempo » est aussi sous Réglages. Tout est gardé (accord de Richard, 30 novembre, 10 h 17) : « Tout arrêter » (boucles, motifs, tempo de l'App, enregistrement) passe dans la fenêtre ; « Auto » reste le défaut avec repli (l'App garde le tempo si celui qui mène se tait 2 s) ; la boucle garde son choix « Horloge suivie » (note de revue plus tard). Détection par firmware (horloge envoyée / suivie) mémorisée. Reprend les réglages éparpillés (Qui donne le tempo, il suit l'horloge choisie, horloge suivie) sans en retirer.

## DÉBUG (Richard, 30 novembre, 9 h 50) : MASTER du FM-1 branché à l'envers sur l'émulé
- Symptôme : avec le potard du **vrai FM-1 branché** (PANEL MIDI), le MASTER de l'émulé va à l'envers (on monte, ça descend). Firmware : inconnu.
- Chaîne relue, aucune inversion trouvée : firmware branché (LOOM-8 : `plat_master()` 0..4095 → ×4 en 14 bits → CC 7 + CC 39, canal 15, sens direct) → profil `remotefm1-panel.json` (MASTER, absolute) → `fm1-map` `Target::Master` (valeur × 1023 / 127, sens direct) → CC 39 ajoute les bits bas (`engine.rs`, `>> 4`, sens direct) → ADC 4 de l'émulé (défaut amont 900 = fort) et `potIn` → arc du potard de l'écran. Le glissé du doigt sur l'écran monte quand on glisse vers le haut ou la droite (`PanelView` `drag`).
- Hypothèses : (a) le firmware branché envoie le sens inverse (autre firmware que LOOM-8 : voir son `plat_master`) ; (b) le firmware émulé lit le potard à l'envers (câblage du FM-1 d'origine) ; (c) un profil appris avec un codage inversé.
- Test demandé : sur le FM-1, tourner MASTER vers le haut ; regarder l'arc du potard à l'écran et le son. Arc qui descend = (a) ou (c) ; arc qui monte et son qui baisse = (b).
- Filet de sécurité possible, à ajouter selon le résultat : option « Inverser le MASTER du FM-1 branché » (Réglages › MIDI), appliquée dans `engine.rs` sur la valeur ADC avant l'émulé et l'écran.

## DÉBUG (Richard, 30 novembre) : le MASTER du FM-1 baisse aussi l'audio d'entrée de l'App (USB AUDIO IN)
- Voulu : le MASTER du FM-1 ne pilote que le son du FM-1 ; l'audio entrant de l'App (émulé, EQ) reste réglé par l'App. Réglages côté LOOM-8 : USB AUDIO = stereo, USB AUDIO IN = mixed.
- Constat (firmware LOOM8-Remote, `app/app.c app_frame`) : par conception (MANUAL « mixed… at MASTER's level »), l'audio de l'ordinateur/téléphone est mélangé au niveau de MASTER. Sous PANEL MIDI, le code ne rétablit le niveau « tenu » que par `plat_usb_play_gain(q)` avec `q ≤ 4096` : il sait seulement ATTÉNUER (quand le potard est au-dessus du niveau tenu), jamais remonter quand le potard est en dessous. Donc potard baissé → l'audio entrant baisse.
- `plat_usb_play_gain` / `plat_usb_audio_full` sont dans le SDK (non lisible ici) : à confirmer si le MASTER est appliqué après le mélange.
- Pistes : (1) nouveau choix USB AUDIO IN « fixe » (gain 4096 ou réglable, indépendant de `plat_master`) ; (2) sous PANEL MIDI, ne plus compenser et mélanger l'audio entrant après le master si le SDK le permet.
- Statut : en attente de la décision de Richard (touche au firmware).

## PISTES D'AMÉLIORATION : jouabilité audio
- **Séparer le MASTER du FM-1 de l'audio entrant de l'App (USB AUDIO IN)** : le MASTER ne doit piloter que le son du FM-1 ; l'audio de l'App reste réglé par l'App (émulé, EQ). Aujourd'hui le MASTER baisse aussi l'audio entrant, car il est mélangé « au niveau de MASTER » et la compensation sous PANEL MIDI ne sait qu'atténuer (`q ≤ 4096`).
  - Piste 1 : choix « USB AUDIO IN : fixe » (niveau indépendant de `plat_master`), patch firmware LOOM8-Remote.
  - Piste 2 : mélanger l'audio entrant après le master, si le SDK le permet (`plat_usb_play_gain` / `plat_usb_audio_full` à lire).
  - Détail et constat : section « DÉBUG : le MASTER du FM-1 baisse aussi l'audio d'entrée » ci-dessus.

## 0.54.5 (fait) : horloge MIDI plus stable (débug de Richard, 30 novembre)
- Symptôme 1 : 120 BPM envoyés par le FM-1, l'x0x émulé lit 120 à 122 ; au Start, très haut ou très bas pendant quelques secondes, puis jamais fixe.
  - Cause (`clocksync.rs`) : (a) un Start vidait la tendance, donc les 12 premiers ticks passaient bruts (groupés par Android) ; (b) la marge d'avance (« late ») se recalait par à-coups sur une droite qui bougeait, car l'ordonnée était prise au tick 0 (une petite variation de période la déplaçait de période × numéro du tick) ; (c) fenêtre courte (2 temps).
  - Corrigé : le Start garde la droite (les ticks suivent la même grille) ; une période connue sert de départ à un nouveau run ; fenêtre de 8 temps ; la marge est l'enveloppe haute de la fenêtre prise au tick courant, qui ne baisse que de 0,01 ms par tick. Mesuré sur le banc (arrivées groupées de 5 à 50 ms) : ticks joués à ±0,27 ms (avant ±0,4 à ±1,5), tempo par temps de 119,5 à 120,2 une fois la marge apprise (avant 118 à 122) ; premiers ticks après un Start à ±0,2 ms (avant ±5).
  - `engine.rs` : le décalage « entendu / téléphone » (`sync_d`) ne rattrape plus que de 0,2 ms par seconde au maximum une fois stabilisé (6 premières secondes de son : rattrapage rapide) ; avant, un écart de quelques ms se rattrapait en une seconde, soit une erreur de tempo de 1 à 2 % vue par le firmware.
- Symptôme 2 : après être allé dans une autre application et revenu, l'horloge lue vaut le double.
  - Cause probable (`MidiIn.kt`) : `close()` fermait les appareils mais ne déconnectait pas l'écouteur des ports, et une ouverture asynchrone arrivant après une fermeture ou un second `connect()` créait un deuxième écouteur sur le même port : chaque tick arrivait deux fois.
  - Corrigé : `connect()` ferme d'abord ; les ports sont déconnectés puis fermés ; un appareil ouvert après une fermeture est refermé aussitôt (compteur `gen`) ; un même appareil n'est écouté qu'une fois.
  - À confirmer sur le téléphone ; si le doublement persiste, regarder `ClockOut.kt` (envoi) et `clockOn` (MainActivity ~1010).

## IDÉE (Richard, 30 novembre, 10 h 05) : rationaliser l'horloge maître pour chaque piste (émulé, FM-1, boucles)
- Constat : selon les firmwares, le FM-1 et l'émulé peuvent chacun être réglés en horloge entrante (clock in) et sortante (clock out) ; parfois l'un ou l'autre n'a pas la fonction. C'est là que l'App peut prendre le relais. Aujourd'hui les réglages sont éparpillés : Réglages › Qui donne le tempo (Auto / App / Émulé / FM-1, avec l'émulé en tempo de l'app ou du firmware), « il suit l'horloge choisie » (envoi au FM-1), « Horloge suivie » dans les réglages de chaque boucle, « Horloge du FM-1 maître » (note), et le tempo TAP. Rien ne dit d'un coup d'œil qui mène, qui suit, et ce que l'App fait pour combler un manque.
- Existant à réutiliser (`clock.rs`, `clocksync.rs`) : master AUTO/EXT/EMU, EMU_MODE APP/FW, SEND_EXT, horloge suivie par boucle, relais de l'horloge du FM-1 vers l'émulé (`clocksync`).
- Proposition à montrer en image avant tout code :
  1. Une seule page « Tempo » : **qui mène** (FM-1, émulé, l'App) en un choix, puis trois lignes **qui suit** : l'émulé, le FM-1, les boucles et effets (chaque ligne : suit le tempo / indépendant), avec pour chacune un état lisible : « reçoit l'horloge », « envoie une horloge », « rien reçu ».
  2. **Ce que fait l'App pour combler** : en une ligne sous chaque piste (« l'App lui envoie le tempo de l'émulé », « l'App suit le FM-1 et le donne à l'émulé »).
  3. **Détection par firmware** (mémorisée) : le firmware émulé envoie-t-il une horloge (octets 0xF8 vus sur son USB), en suit-il une (déjà vu : le tempo mesuré bouge avec ce qu'on lui envoie) ; pour le FM-1 branché, l'horloge reçue (déjà comptée par `MidiIn`).
  4. **Repli automatique** : si celui qui mène se tait (aucune horloge pendant 2 s), l'App garde le tempo (TAP) sans couper la lecture ; il revient quand l'horloge revient.
- Questions pour Richard avant de dessiner : (a) garder « Auto » comme valeur par défaut avec ce repli ? (b) une boucle peut-elle toujours choisir une autre horloge que le maître (réglage actuel « Horloge suivie ») ? (c) où mettre la page : sous Réglages, ou en raccourci depuis la pastille de tempo ?
- Statut : idée notée, rien de codé ; hors lot pour l'instant.
- **Décisions (Richard, 30 novembre, 10 h 09)** : (1) « Auto » reste la valeur par défaut, avec le repli (l'App garde le tempo si celui qui mène se tait 2 s) : oui. (2) Une boucle peut toujours suivre une autre horloge que le maître : oui. **Note à garder pour plus tard** : ce choix par boucle (« Horloge suivie ») sera à revoir quand la page Tempo existera : le montrer dans la ligne « Boucles et effets » (« 2 boucles suivent une autre horloge ») et le retirer des réglages de la boucle seulement si la page Tempo le rend plus clair. (3) Emplacement : trois options montrées (image `tempo-options.png` : A Réglages seulement, B pastille ♩ seulement en fenêtre légère, C pastille + « Plus de réglages › » vers la page, aussi dans Réglages) ; recommandation C ; en attente du choix de Richard.
- **Emplacement choisi (Richard, 30 novembre, 10 h 13) : option C**, pastille dans le bandeau du haut avec une icône de **métronome miniature**, à la place du bouton ■ « Tout arrêter » (3ᵉ bouton de `machineBar`, même taille 40 dp : rien ne se décale). Image `tempo-pastille.png`.
  - Orange quand un tempo tourne ; un appui ouvre la fenêtre légère (Auto / FM-1 / Émulé / App, état de qui suit, « ▶ Départ », « ■ Tout arrêter », « Plus de réglages › » vers la page Tempo).
  - Point signalé à Richard : le ■ du bandeau ne fait pas que doubler le 2ᵉ appui sur ● : `stopEverything()` arrête aussi les boucles (`loopStopAll`), les motifs (`Motion.stopAll`) et le tempo de l'App ; seul l'enregistrement est doublé. D'où « ■ Tout arrêter » gardé dans la fenêtre. Les boucles gardent leur propre ■ (`LoopsView`).
  - En attente : accord de Richard pour mettre la page Tempo et la pastille dans le lot au « go ».

## DÉBUG (Richard, 30 novembre, 10 h 20) : HTTP 404 à l'installation de LOOM8-Remote depuis l'app : audit
- Ce que fait l'app (`FirmwareCatalog.kt`, `FirmwareStore.kt`) : lit `api.github.com/repos/RichAldana/LOOM8-Remote/releases/latest` ; sans réponse valable, elle prend le paquet « connu à la fabrication » : `…/releases/download/v0.18.2-pm1/loom-0.18.2-pm1.fwsc`. Un `HTTP 404` s'affiche dès que cette version n'est pas PUBLIQUE sur GitHub. (Skiff-Remote : repli `v2.7.1-pm1`, qui n'existera sans doute jamais : le fork est sur 2.7.2.)
- Le nom du paquet est le bon : `release.yml` produit `loom-$version.fwsc` (préfixe `loom-` attendu par l'app). Ce n'est donc pas un défaut de nom.
- La chaîne de publication (`release.yml`) : tag `v0.18.2-pm1` poussé → job `prepare` crée la version en BROUILLON → `firmware` (fabrication + tests) → `verify` (sommes SHA-256 et attestation) → seulement alors « Publish the verified draft » → `pages` (site et installateur web). Un brouillon est invisible pour `releases/latest` et pour le téléchargement : 404 pour tout le monde, l'app comme l'installateur web.
- Cause la plus probable : aucun tag n'a été poussé (le workflow « Site » d'hier échouait pour cela : `git fetch` de `v0.18.2-pm1`), ou le tag a été poussé mais `firmware` / `verify` n'est pas allé au bout (la version reste en brouillon). Non vérifiable d'ici (le dépôt n'est pas lisible par l'API depuis la session).
- Vérifications pour Richard : (1) github.com/RichAldana/LOOM8-Remote/tags : `v0.18.2-pm1` existe ? (2) Releases : la version est-elle « Draft » (brouillon) ou publiée, avec `loom-0.18.2-pm1.fwsc` dans ses fichiers ? (3) Actions › « Build and attest firmware » : verte jusqu'à `verify` ?
- Améliorations possibles côté app (à proposer, rien de codé) : (a) message clair au lieu de « HTTP 404 » : « Cette version n'est pas encore publiée sur GitHub » ; (b) ne pas proposer l'installation du repli tant qu'aucune version publiée n'a été lue (état « pas encore publié ») ; (c) repli Skiff-Remote à passer à 2.7.2-pm1 quand ce tag existera ; (d) un test qui vérifie que le repli de chaque fork a bien le nom de paquet du workflow.


## 0.55.0 (fait) : le lot des 8 éléments
- Codé et vérifié ici (cargo test : 106 tests ; les deux contrôles Kotlin), rien d'essayé sur un téléphone.
- Écarts et choix faits en codant :
  - **Boucles, rangée des modes** : comme sur l'image validée `boucles-transpose-v3.png`, le sens est une seule puce qui passe au suivant (→ ← ↔ RND GLT) au lieu de quatre puces ; sinon la puce du départ (« 1 mesure ») ne tenait plus sur un téléphone de 360 dp. À dire si Richard préfère les quatre puces (il faudrait alors retirer autre chose).
  - **Transposition** : le potard est à gauche du doigt (image v3). Cents gardés tels quels (le potard ne règle que les demi-tons). Cache de 8 rendus par boucle (environ 1,4 Mo par rendu de 8 s), fondu de 12 ms.
  - **Micro** : AudioRecord UNPROCESSED, sinon MIC, mono 44,1 kHz recopié en stéréo ; ouvert seulement pendant un enregistrement qui le prend.
  - **0.55.1 (précision de Richard, 11 h 01 : il parlait du micro du téléphone)** : deux choix bien distincts dans SOURCES, un seul à la fois : « Le micro du téléphone » (intégré, `TYPE_BUILTIN_MIC`, pris même si un casque est branché, par `setPreferredDevice`) et « Un micro branché » (casque, USB, Bluetooth ; jamais l'entrée USB du FM-1, exclue par son identifiant). Fichier « nom - micro du téléphone » ou « nom - micro branché » ; jauge « MIC » ou « EXT » ; textes du départ et de l'attente selon le choix ; « aucun micro branché » si on choisit le branché sans rien de branché.
  - **Repli du tempo** : l'horloge extérieure est tenue pour perdue au bout de 0,5 s (comme avant), pas 2 s : au-delà, la position du temps se figerait. Le tempo, lui, est gardé (réglage « L'App garde le tempo », activé par défaut).
  - **Pastille métronome** : la fenêtre est une `PopupWindow` (ferme au toucher dehors et au Retour) ; ▶ Départ ne sert que quand l'App mène (sinon un message le dit).
  - **Détection mémorisée** : « ce firmware émulé a déjà envoyé une horloge » (par firmware) et « le FM-1 branché a déjà envoyé une horloge », montrés sur la page Tempo.
  - Outil de contrôle : `tools/android_check/stubs/activity.kt` gagne `OnBackPressedCallback` et `onBackPressedDispatcher` (Retour qui ferme la fenêtre des effets).
- Note gardée pour plus tard (décision 2) : revoir le choix « Horloge suivie » de chaque boucle maintenant que la page Tempo existe.

## Idée (Richard, 30 novembre) : gestionnaire de fichiers audio
- Une petite icône sous celle du slicer, dans le panneau d'enregistrement, ouvre une liste des fichiers audio de l'App (prises dans Musique/FM1 Mix, sons des boucles) pour pouvoir les **supprimer** (et, plus tard, les écouter, renommer, partager).
- À prévoir : taille et durée de chaque fichier, tri par date, sélection multiple, confirmation avant suppression, et signaler les fichiers encore utilisés par une boucle. La liste des prises existe déjà (`MainActivity` ~ligne 1685, requête MediaStore).
- Réponse donnée sur la désinstallation : voir TESTS-A-FAIRE / conversation du 30 novembre (prises et projets restent, sons des boucles non enregistrés dans un projet disparaissent).

## Idée (Richard, 30 novembre) : retrouver ses fichiers après réinstallation (confirmé : non retrouvés)
- Demande à la **première ouverture** : « Reprendre mes anciens fichiers ? » → sélecteur de dossier (accès par dossier, `OpenDocumentTree`, départ sur Musique/FM1 Mix puis Documents/FM1 Mix) ; l'App garde l'autorisation et lit prises, projets, firmwares et set-ups par ce dossier.
- Si cela suffit, pas de bouton de sélection séparé (garder un accès dans les réglages au cas où on a dit non).
- À tester sur le téléphone : l'autorisation survit-elle ; les fichiers de la précédente installation sont-ils lisibles par ce biais.
- Sauvegarde automatique des boucles dans un projet (Documents/FM1 Mix) avant désinstallation : à décider avec le rappel.

## Idée (Richard, 30 novembre) : mise à jour de l'App depuis l'App
- Proposition faite, en attente de son choix (voir la conversation) : vérification de la dernière version publiée (API GitHub des releases de RichAldana/FM1-Mix, déjà utilisée pour les firmwares), page « Version de l'App » dans les réglages, message discret au démarrage (au plus 1 fois par jour), téléchargement de `fm1mix.apk` + contrôle SHA-256 (`SHA256SUMS` déjà publié) + installateur système. Même clé de signature = installation par-dessus, réglages gardés.

## Décisions de Richard (30 novembre, 13 h) : pas de code pour l'instant
- **Gestionnaire de fichiers audio** (suppression) : à faire plus tard, voir l'idée ci-dessus.
- **Reprise des fichiers à la première ouverture** (sélecteur de dossier) : validée, pas codée ; sans bouton séparé si cela suffit. Rappel avant désinstallation : impossible au moment même (Android ne prévient pas) → rappel dans les réglages + sauvegarde automatique des boucles dans un projet, à décider.
- **Mise à jour de l'App** : validée dans son principe (page « Version de l'App », message discret au plus 1 fois par jour, téléchargement + SHA-256 + installateur système), dépôt public `RichAldana/FM1-Mix`. **Pas d'architecture avant le passage de la version debug à la version release** : on la fera une fois en release.
- **Passage debug → release : à anticiper** (à vérifier avec Richard avant) :
  - la clé de signature change (aujourd'hui `app/debug.keystore`) : Android refuse d'installer une release par-dessus une debug → il faudra **désinstaller puis réinstaller une fois**, donc perdre réglages et sons de boucles non sauvegardés. À faire passer **avant** par un projet sauvegardé, d'où l'intérêt de la reprise des fichiers.
  - choisir **une clé de release définitive** et la garder en lieu sûr : si on la perd, plus aucune mise à jour par-dessus n'est possible. Ne jamais la mettre dans le dépôt (secret GitHub Actions).
  - l'identifiant de l'App ne doit plus changer ensuite ; vérifier s'il y a un suffixe « debug » aujourd'hui.
  - build release : réduction/obfuscation (R8) à régler pour ne pas casser le JNI du moteur Rust ; nom de l'APK produit (`app-release.apk`) à reprendre dans `release-apk.yml` ; à tester sur téléphone.

## 0.56.0 (30 novembre) : fait
- **Reprise des fichiers** à la première ouverture d'une installation neuve (aucun réglage trouvé) : feuille « Reprendre mes anciens fichiers » en 2 étapes (permission de lecture des fichiers audio ; choix du dossier Documents/FM1 Mix, dont les fichiers sont **déplacés** dans l'App, sans doublon). Aussi dans Réglages › Mes fichiers. Une mise à jour d'une installation existante ne pose pas la question.
- **Rappel** : Réglages › Mes fichiers dit ce qui est perdu à la désinstallation et si le projet est à jour (bouton « Enregistrer un projet maintenant ») ; message discret au plus tous les 14 jours si le projet n'est pas enregistré ou a changé.
- **Fichiers audio** : petite icône dossier « Fichiers » sous le Découpeur (panneau enregistrement) et Réglages › Mes fichiers › Fichiers audio : liste (durée, taille, date, boucle qui le joue), sélection, suppression avec confirmation ; pour un fichier d'une ancienne installation, Android pose sa propre question.
- Manifeste : READ_MEDIA_AUDIO (et READ_EXTERNAL_STORAGE jusqu'à Android 12L).
- Non fait : sauvegarde automatique des boucles dans un projet ; écoute/renommage/partage dans le gestionnaire ; reprise des dossiers Musique/FM1 Mix par sélecteur (la permission suffit pour l'audio).

## Idées (Richard, 30 novembre, 13 h 10) : Ma session, ordre des panneaux et manière de swiper
- **Ordre des panneaux** : un menu dans Ma session pour agencer l'ordre des panneaux (FM-1, Effets, Motion, Boucles, Faders… ceux que la session garde) comme l'utilisateur veut. Présentation en **carrousel de miniatures** (aperçu de chaque panneau) à faire glisser pour les réordonner, pour qu'on voie de quoi on parle.
  - Aujourd'hui l'ordre est fixe dans `MainActivity` (`midAll` / `midShown`, mémorisé par `pageMid2` = indice dans `midAll`) : il faudra mémoriser l'ordre (liste d'identifiants) et migrer `pageMid2` vers un identifiant.
  - Miniatures : capture réelle de la vue (`View.draw` dans un bitmap réduit) ou dessin simplifié ; à décider.
- **Manière de passer d'un panneau à l'autre** (Ma session), au choix :
  - glisser **un doigt** depuis le bord (comme aujourd'hui) ;
  - glisser **deux doigts** (le geste d'un doigt est alors libre pour jouer) ;
  - **boutons du bas** (pression sur une pastille de panneau) ;
  - combinables (cases à cocher) plutôt qu'un choix unique, avec « un doigt + boutons » par défaut pour garder le comportement actuel.
  - Code concerné : `Zones.kt` (`SwipeZone`) ; vérifier ce que fait déjà la zone de bord, le conflit avec les gestes des panneaux (faders, pads, potards) et la détection à deux doigts.
- Pas codé : en attente de ton go.

## Décisions de Richard (30 novembre, 14 h) : ordre des panneaux et manière de swiper
- Toutes les idées validées (ordre des panneaux en carrousel de vraies miniatures avec pastille de nom, sous-menu « Panneaux » de Ma session après les compositions, seulement les panneaux activés par la composition).
- Réordonner : les deux gestes sont proposés ensemble (boutons ◀ ▶ « Plus tôt / Plus tard » et tenir-glisser), pas de choix à faire.
- **Pas de rangée de pastilles en bas** : l'interface ne change pas, rien ne chevauche, la place des objets des panneaux ne bouge pas. On ajoute seulement le réglage des doigts/touchers.
- Piste sans rien changer à l'écran : la petite rangée de points déjà sous chaque panneau (`SwipeZone.dots`, 18 dp, un toucher = panneau suivant aujourd'hui) pourrait faire passer au panneau touché, point par point, sans changer son aspect ni sa taille. À valider avant de coder.
- Réglage « Passer d'un panneau à l'autre » : glisser un doigt depuis le bord (aujourd'hui) / glisser deux doigts / toucher les points du bas (si validé ci-dessus). Cumulable, au moins un coché, défaut = comportement actuel.

## 0.57.0 (30 novembre) : fait
- **Ma session › Panneaux** (après les compositions) : « Ordre des panneaux » (carrousel de vraies captures des panneaux, pastille numéro + nom ; glisser le carrousel pour choisir, « Plus tôt / Plus tard », ou tenir la carte et la glisser ; seuls les panneaux de la composition ; « Revenir à l'ordre d'origine » ; pris en compte à la prochaine ouverture) et « Passer d'un panneau à l'autre ».
- **Passer d'un panneau à l'autre** : trois cases cumulables, au moins une cochée, effet immédiat : un doigt depuis le bord (défaut), deux doigts (mouvement net de côté, défaut éteint), toucher les points du bas (défaut allumé). Les points sont espacés (26 dp au lieu de 14) ; aucun objet des panneaux ne bouge (la rangée garde ses 18 dp).
- Écart : si le panneau n'a jamais été affiché, sa capture est remplacée par un cadre sombre avec son nom. Le panneau du bas (clavier, pads, mixeur, faders) n'est pas dans l'ordre : seuls les cinq panneaux du milieu.
- Outil de contrôle : `tools/android_check/stubs` gagne OpenDocumentTree, StartIntentSenderForResult, IntentSenderRequest (0.56.0).

## 0.57.1 (30 novembre) : fait
- **Ordre des panneaux du bas** (clavier, pads, mixeur et EQ, faders), même carrousel que ceux du haut : Ma session › Panneaux a maintenant « Ordre des panneaux du haut » et « … du bas ». Y figurent ceux que la disposition de l'écran (Piano/Pads/Les deux) et le panneau de faders gardent ; les autres sont listés à part. Le panneau du bas où l'on était est retenu par son nom (`pageBottomId`), plus par sa place.
- Le carrousel accepte les panneaux larges et bas (proportion 0,2 à 1,6).

## Audit des sorties audio (30 novembre, 22 h) : fait, voir `docs/AUDIT-sorties-audio.md`
- Déclencheur : la radio sonne très mal vers le FM-1 branché. Pas de cause trouvée côté moteur ; le limiteur n'est pas en cause (mesuré, −37 dB d'écart sur un morceau très fort).
- 0.57.2 : sortie FM-1 (AudioTrack) : priorité audio, tampon qui grossit à chaque coupure, coupures dans Mesurer.
- Attend les 5 essais du §5 de l'audit. Pistes non faites : aperçu du Découpeur dans le moteur, « Niveau vers le FM-1 », sortie FM-1 en AAudio, firmware « USB AUDIO IN fixe ».

## 0.57.3 (30 novembre, 23 h) : départ « après une autre boucle » par demi-lectures : fait
- Les deux curseurs existants (« Après au moins », « Au plus ») vont maintenant par demi-lecture : aucune ligne de plus dans le menu, seulement une note. Une demi-lecture tombe au milieu de la lecture de l'autre boucle (aller-retour : le milieu de l'aller-retour). Réglages anciens repris (×2). Moteur : `after_min/max` en demi-passes, milieu relevé dans `render`.
- Question laissée : il s'agit de lectures de l'autre **boucle**, pas de mesures ; si tu voulais des demi-**mesures** du tempo (une boucle de 4 mesures : après 1,5 mesure), dis-le : c'est un autre réglage.

## Multi-sources : ce que ça change, et le shuntage par composition (analyse du 1er décembre)
- Mesuré (ordinateur) : le lecteur à correction de dérive (`DriftReader`) coûte 17 µs par bloc de 256 trames (0,3 % du bloc) ; 2 sources 0,6 % ; 4 sources 1,2 %. Sur téléphone, compter 2 à 3 fois plus : le lecteur n'est pas ce qui pèse (l'émulé et les effets, oui).
- Latence : chaque source a sa file (marge 6 ms / plancher 8 ms ; 2 / 4 ms en latence basse) plus ce que son USB a appris en 6 s. Le mix est aussi en retard que la source la plus lente **si on les aligne** ; sans alignement, les FM-1 sonnent décalés entre eux (flams) mais chacun garde sa latence propre.
- Qualité : la correction de dérive est transparente (±0,3 %) ; N sources qui s'additionnent demandent de la marge de tête (le limiteur n'est pas fait pour ça) et le bruit de fond de chaque convertisseur s'ajoute (+6 dB à 4).
- USB : un FM-1 en entrée = environ 1,5 Mbit/s ; les FM-1 sont en « full speed » (12 Mbit/s) : 4 passent, sur un hub « multi-TT » de préférence ; la sortie vers un FM-1 ajoute autant.
- Règles à tenir : (0) avec **une** source, rien ne change (même chemin de code, test de non-régression) ; (1) le multi-sources est éteint par défaut ; (2) un lecteur ne démarre que pour une source **active** ; (3) marge de tête automatique selon le nombre de sources actives, réglable ; (4) pas d'alignement tant qu'on ne le demande pas ; (5) l'état se règle **par composition** (Ma session) comme la latence basse : champ « Sources actives » (FM-1 A seulement / toutes / choisies) ; (6) un compteur de coupures par source dans Mesurer.
- Pas mesuré : latence et qualité à plusieurs vrais FM-1 (matériel : hub alimenté, deux FM-1).

## Conditions de Richard pour lancer le multi-sources (1er décembre, 9 h)
- **Go seulement si rien ne change pour un seul FM-1 branché**, dans l'état atteint aujourd'hui (son, latence, jouabilité, menus, réglages).
- **Une pastille « bêta »** partout où la possibilité d'en avoir plusieurs apparaît dans les menus.
- **Reconnaissance par le MIDI USB** pour différencier les FM-1 et attribuer à l'un chaque **cible** : le FM-1 de la **sortie du son**, du **PANEL MIDI**, du **flashage du firmware** (et l'horloge). L'assistant « Appuie sur une touche du FM-1 A » (voir plus haut) en est le moyen ; le lien MIDI ↔ audio passe par l'appareil USB que le MIDI d'Android indique (`PROPERTY_USB_DEVICE`), à vérifier derrière un hub (les FM-1 ont tous 1209:0001).
- Garanties prévues : un drapeau « plusieurs FM-1 » éteint par défaut ; avec lui éteint, le chemin audio actuel (`USB_IN`, `ext_reader`) n'est pas touché, les nouveaux lecteurs sont à part ; test de non-régression (sortie du moteur identique à l'échantillon près avec un flux FM-1 simulé, avant et après) ; seul ajout visible, éteint : une ligne « Plusieurs FM-1 » avec sa pastille bêta dans Réglages › Sources et set-up.

## Multi-FM-1 : drapeau « bêta » et raccourci éventail (idée de Richard, pas de code avant son go)
- Drapeau : une seule ligne « Plusieurs FM-1 (bêta) » dans Réglages › Sources et set-up, désactivée par défaut. Désactivée = rien d'autre ne change dans l'app (un seul FM-1 inchangé).
- Raccourci : appui long 1,5 s sur le bouton de sortie du bandeau (ModeSwitch, TopBar.kt) → éventail des sources audio externes reconnues autour du bouton ; glisser puis lâcher sur la source = elle devient la cible de sortie et est activée ; ensuite un simple toucher bascule téléphone ↔ cette source. Pastille « bêta » sur l'éventail. N'apparaît que si ≥ 2 sources externes sont reconnues. Composition du bandeau inchangée. Retour haptique à 1,5 s, annulation en lâchant hors éventail.

## Garde-fous du multi-sources : à revoir avant la release (1er décembre)
Liste complète dans `docs/MULTI-SOURCES.md` § 2 (G1 à G8 : interrupteur éteint par défaut, chemin actuel intact, test de non-régression, pastille bêta, lecteur seulement si source active, marge de tête, compteur de coupures, aucun nom de module). **Avant de passer en release : vérifier leur viabilité et décider lesquels on supprime.** Toutes les décisions multi-sources sont centralisées dans `docs/MULTI-SOURCES.md` (plan en étapes 0 à 5, modèle de données, maquettes).

## 0.58.0 — multi-sources, étape 1a (faite, non testée sur téléphone)
- Réglages › Sources et set-up › « Plusieurs FM-1 (bêta) » : interrupteur éteint par défaut (pref `multiFm1`). Pour l'instant il ne commande rien : les étapes 1b et suivantes le liront.
- Test de non-régression `dsp::tests::single_fm1_stream_is_bit_identical` : empreinte figée de la lecture d'un FM-1 simulé (latence normale et basse). 98 tests de la bibliothèque passent. À relancer à chaque étape ; l'empreinte ne se change que volontairement.

## 0.58.1 — multi-sources, étape 1b (faite, non testée sur téléphone)
- `FmFinder.kt` : écoute MIDI à part (récepteurs propres, 90 s au plus, seulement pendant l'assistant) ; le chemin MIDI normal (`MidiIn`) n'est pas touché. Le port MIDI se relie à l'appareil USB par `PROPERTY_USB_DEVICE` ; un FM-1 se reconnaît par son numéro de série s'il en a un, sinon par sa prise USB (`deviceName`).
- `Sources.kt` : `sameDevice`, `known`, `addFm1`, `removeFm1`, `nextFm1Id` (fm1-b..d, quatre au plus) ; logique vérifiée hors Android.
- Réglages › Sources et set-up › (si « Plusieurs FM-1 » allumé) « Mes FM-1 » (bêta) : liste, détail (renommer, oublier), « Ajouter un FM-1… » (appuie sur une touche → nom → enregistrer). Éteint : rien ne change.
- Limite connue : la prise USB change si on déplace le FM-1 sur une autre prise du hub ; il faut alors refaire la reconnaissance. À voir avec 2 FM-1 si leur numéro de série existe.
- `watchSources` : avec plusieurs FM-1, un FM-1 déjà connu comme autre n'écrase pas l'identité du premier.

## 0.58.2 — multi-sources, étape 1c (faite, non testée) — détails dans docs/MULTI-SOURCES.md § 7
- Deuxième lecteur USB pour le FM-1 B (pilote de l'app), dans la tranche FM-1 avec son niveau ; coupures du FM-1 B dans Mesurer et dans sa page. Éteint : rien ne change. À décider après mesures : G6 (marge selon le nombre de sources).

## 0.58.3 — multi-sources, étape 1d (faite, non testée) — détails dans docs/MULTI-SOURCES.md § 7
- « Cibles » (bêta) : FM-1 de la sortie du son et du PANEL MIDI. Limite : Android n'offre peut-être qu'une seule sortie FM-1 (alors le choix de sortie ne peut rien) → étape 3.

## 0.58.4 / 0.58.5 — multi-sources, étapes 2 et 2b (faites, non testées) — détails dans docs/MULTI-SOURCES.md § 7
- Horloge : un FM-1 meneur choisi (Cibles), les autres le suivent par relais MIDI ; l'horloge de l'app va à tous.
- Éventail : appui 1,5 s sur le bouton de sortie (seulement avec ≥ 2 FM-1 connus branchés).
- À mesurer : retard du relais d'horloge vers les FM-1 suiveurs (quelques ms ?) ; s'il faut le compenser.

## 0.58.6 — EQ de la radio et EQ des boucles (fait, non testé)
- Boucles : la tranche BOUCLES du panneau « Mixeur et EQ » a ses trois boutons G/M/A, plus petits, à la place de « sans EQ (par boucle) » ; largeur de la tranche, fader et vu-mètre inchangés. C'est un master des boucles : après l'EQ de chaque boucle, avant le volume des boucles. Aussi dans Réglages › Mixeur › Boucles › « EQ des boucles ». Moteur : source EQ 3 (existait déjà, jamais réglée).
- Radio : nouvel EQ (moteur : source 8, `EQ_RADIO`), dans Réglages › Sources › Radio web › « Égaliseur » et Réglages › Mixeur › Radio web › EQ. L'enregistrement « radio » le garde (comme la tranche des boucles telle qu'elle joue).
- Gardés : prefs `eq9..eq11` (boucles), `eq12..eq14` (radio), dans les projets ; automatisables par Motion. « Tout remettre à zéro » les remet à plat.

## 0.58.7 — la radio a sa tranche dans « Mixeur et EQ » (faite, non testée)
- Une tranche RADIO fine (comme BOUCLES) entre les boucles et le MASTER : EQ G/M/A, fader (le volume de la radio, 0 à 150 %), vu-mètre avec son voyant, bouton marche/arrêt (coupe la radio sans l'arrêter). Elle n'existe que si la fonction Radio web est active : sinon le panneau est exactement comme avant. Quand elle est là, les tranches sont un peu plus étroites (même répartition que pour BOUCLES).
- Moteur : `peak_radio`, `take_meters6` (Native.meters à 6 valeurs).
- Prefs : `muteRadio` ; le volume est `radioVol` (le même que dans la page Radio web, les deux restent synchronisés).

## Idées de Richard (1er décembre, 10 h 20) — à trancher avant de coder
- Boutons d'EQ de taille uniforme dans tout le mixeur : aujourd'hui BOUCLES et RADIO ont des boutons à 68 % de la taille des autres (tranches fines). Options : tout à la petite taille / tranches fines plus larges / laisser.
- Mixeur découpable dans Ma session › Ordre des panneaux du bas : « un seul panneau » (par défaut, comme aujourd'hui) ou « scindé en 2 ou 3 », les tranches (et leurs EQ) étant réparties automatiquement. Technique : `MixerView` reçoit un mode (quelles tranches dessiner), deux ou trois instances partagent les mêmes réglages ; ids de panneau en plus dans `BOTTOM_IDS`. Découpage à choisir (par exemple « sources » / « boucles et radio » / « master »).

## Décision de Richard (1er décembre, 10 h 24) : mixeur scindé en deux pages — à coder plus tard, rien de codé
- Réglage dans Ma session › Ordre des panneaux du bas : « un seul panneau » (par défaut, comme aujourd'hui) ou « deux pages ».
- Page **Synthés** : ÉMULÉ, FM-1 et MASTER (avec son EQ). Page **Lecteurs** : BOUCLES, RADIO et MASTER (avec son EQ). Le MASTER est sur les deux pages (même fader, même EQ, même vu-mètre : un seul réglage, deux vues).
- Chaque page a trois tranches : les boutons d'EQ y sont à pleine taille partout (règle l'uniformité).
- À prévoir au moment de coder : (1) la page Lecteurs quand la radio est désactivée (BOUCLES + MASTER seulement, ou page masquée ?) ; (2) les deux pages comme deux entrées du carrousel de l'ordre des panneaux, avec miniature et badge ; (3) un point de plus dans la rangée du bas ; (4) maquette à montrer avant le code ; (5) les tranches BOUCLES et RADIO ne sont plus « fines » dans ce mode.

## Tâche secondaire : MHz automatique qui s'adapte au téléphone (idée de Richard, comparaison avec Harbor)
- Harbor (d'après Richard) baisse le MHz de l'émulé par tranches, avec redémarrage automatique, tant que le processeur ou le son craque, jusqu'à une situation correcte.
- Chez nous, « Auto » est **statique** : le minimum mesuré pour ce firmware (`minMhz` du catalogue) × 1,25, arrondi à la dizaine, entre 80 et 240 MHz (`clockFor`) ; 240 sans mesure. Aucune mesure sur le téléphone, aucun redémarrage automatique. Garde-fou d'exécution : seulement les effets (`watchLoad` : charge audio > 85 % ou émulé ≥ 98 % pendant 2 s → coupe le dernier effet ajouté), plus l'aide ADPF (optionnelle) et les files qui apprennent leur marge.
- Idée à étudier : démarrer à Auto, et si coupures ou charge ≥ 98 % durant N secondes, descendre d'une tranche (20 MHz), redémarrer, et retenir la valeur par firmware et par téléphone ; plancher = `minMhz` du firmware (en dessous, le firmware lui-même ne tient plus) ; message clair ; réglage « Auto adaptatif » désactivable.

## Décisions du 1er décembre, 10 h 38 : voir docs/MHZ-ADAPTATIF.md
- MHz adaptatif : boucle 1 (MHz préconisé + disjoncteur + choix entre stratégie « app » et stratégie « téléphone » par tranches de 20 MHz) → 2 (sauvegarde de l'émulé, relance) → 3 (recommencer).
- Mixeur en pages : 4 EQ au plus par page, MASTER sur toutes, Synthés d'abord puis Lecteurs, tranches seulement si la source est active, une page de plus quand elle est pleine.

## 0.59.0 — MHz adaptatif (fait, non testé sur téléphone) — détails dans docs/MHZ-ADAPTATIF.md
- Mixeur en pages (section B du même document) : **mis en attente à la demande de Richard** ; le ressortir, avec ses questions, quand il le demandera.
- À régler après essais : seuils du disjoncteur (98 %, 3 s, 3 coupures en 10 s), pas de 20 MHz, délai de grâce de 10 s ; et si « Alléger l'app » doit aussi proposer d'autres actions (réduire la latence basse, couper des fonctions).

## Proposition de style inspirée de Harbor (1er décembre, 15 h 45) — maquettes faites (docs/style-panneaux.png, docs/style-kit.png), rien de codé
- Reprendre l'esprit (pas les fichiers) : petites icônes sur les boutons, barres de LED segmentées, crans autour des potards (et arc de petites LED jusqu'à la valeur), ombres douces et liseré clair sur ce qui est posé, fondus en haut et en bas des panneaux, halo des voyants.
- Pour tous les panneaux sauf celui du haut (le panneau du FM-1 et le bandeau, déjà dessinés d'après l'appareil) : Effets, Mouvement, Boucles, Enregistreur, Mixeur, Faders, Pads/Piano. Couleurs inchangées (ambre, vert, rouge, bleu de l'app).
- Les icônes sont dessinées pour FM1 Mix (famille unique, trait de 1,7, bouts ronds) : aucune image de Harbor n'est copiée. En cas de doute de licence ou de ressemblance, demander à un humain.
- Option envisagée : un réglage dans Ma session, sous « Panneaux » (Style des panneaux : actuel / avec icônes et LED), pas avant d'y être.

## Style « esthétique seulement » (maquette docs/style-face-avant.png) — en attente de validation, aucun code
- Retenu : Mixeur EQ (déjà montré). Écartés : boucles, FX, enregistreur.
- À valider : faders (barre LED dans la rainure + graduation + capuchon strié), Motion (relief/halo des états), Pads (reflet + halo voyant), face avant (potards à crans + arc LED, icônes dessinées par nous sur les boutons, clavier en relief).
- Contrainte : même contenu, même disposition, mêmes couleurs ; barres LED seulement faders et EQ ; icônes = dessins originaux (aucune copie de Harbor). Option « style des panneaux » dans Ma session plus tard.
- Ajout (maquette docs/style-relief-pads-clavier.png) : OCT−/OCT+ avec petite LED pilotée par le firmware ; pads au relief TR-808 (doigt surélevé, zone voyant en retrait) ; numéros/notes moulés peints en noir. En attente de validation.
- Pads 808 (docs/style-pads-808-A-B.png) : bords carrés, aplats nets sans fondu, dimensions actuelles inchangées (boutons OCT et pads : seul le remplissage change). A = numéros sur la touche ; B = numéros sur une frise grise sous chaque rangée. Choix de Richard en attente.

## 0.60.0 — style esthétique (fait, non testé sur téléphone)
- `Look.kt` (crans, colonne de LED, capuchon strié, graduation). Mixeur EQ (potards à crans, faders à barre de LED, vumètres à segments), Faders, Mouvement (halo des cellules vivantes), Pads (style 808 B : bords carrés, aplats, frise grise avec numéros), face avant (icônes dessinées par nous, LED sur tous les boutons dont OCT, relief des touches, notes moulées peintes en noir).
- **À trancher** : arc de LED sur KNOB1–4 (potards bornés). L'appli ne connaît pas leur valeur (le firmware la garde : on ne suit que l'angle des clics). Il faut une source de valeur (lire le firmware, ou compter les clics avec bornes = risque de dérive). MASTER a déjà son arc. SELECT/PRST/ALGO (infinis) : crans + repère, sans arc.
- Pads : la frise prend ~15 dp en bas de chaque rangée, la zone de toucher est inchangée, la touche dessinée est un peu moins haute.
- Arc KNOB1–4, enquête (0.60.0) : le matériel FM-1 n'a que 41 LED (boutons + touches), aucune pour les potards ; la valeur d'un potard n'existe que dans la RAM du firmware et à l'écran, et change selon le firmware et l'écran de menu. Aucune source indépendante du firmware → pas d'arc « valeur » honnête. Piste agnostique proposée : repère lumineux qui suit la rotation (pas une valeur). Décision de Richard en attente.
- Décision de Richard : KNOB1–4 restent sans arc ni repère lumineux (rien de non fiable). Sujet clos.

## Performance d'un seul cœur (question du 1er décembre, Shrub V1.33)
- Mesure Pixel 8a (Tensor G3), Shrub à 240 MHz : fil de l'émulateur 99 % ; Shrub tient à 120 MHz → il faudrait environ 2× le cœur du 8a pour 240 MHz.
- Pistes, rien de codé : (1) essayer l'ADPF (Réglages › Machine, déjà là, désactivé par défaut) ; (2) option expérimentale « épingler le fil de l'émulateur sur le plus gros cœur » (sched_setaffinity, numéros de cœurs lus dans /sys par fréquence max, repli si refusé) ; (3) mesurer la part de temps du cœur 1 émulé dans le rapport de mesure : si Shrub s'en sert beaucoup, étudier l'exécuter sur un 2e fil (gros chantier côté fm1-emu, exactitude cycle par cycle, tiers).
- Déjà en place : JIT natif actif sur Android arm64 (`jit_on = true`).

## 0.61.0 — mesures du cœur 1 et du cœur du téléphone (fait, non testé sur téléphone)
- Rapport « Mesurer » : ligne « Cœur 1 du FM-1 émulé : X % du temps de l'émulateur » et « L'émulateur tourne sur : N % cœur i (MHz) ». Méthode : une tranche du cœur 0 sur 16 est chronométrée avec l'écart qui la suit (= le cœur 1), et `sched_getcpu` note le cœur du téléphone au même moment. Coût négligeable, son inchangé (98 tests Rust passent).
- Limite : la partie `sched_getcpu` n'existe que pour Android et n'a pas pu être compilée dans le bac à sable (pas de cible Android) ; si le build échoue, c'est là.
- Suite selon les chiffres : épinglage sur le gros cœur (option) ; second fil (chantier fm1-emu) seulement si la part du cœur 1 est forte.

## Mesures Shrub du 2 décembre (0.63.0, Pixel 8a) et conclusion
- 240 MHz : émulateur 99 %, cœur 1 = 39 % du temps de l'émulateur, 100 % sur le cœur 8 (2914 MHz), file émulée 12 ms.
- 120 MHz : émulateur 99 %, cœur 1 = 33 %, 100 % sur le cœur 8, file émulée 6 ms. Shrub y tient mais sans marge
  (le 99 % est du vrai calcul : le fil dort 1 ms dès qu'il est en avance ; et fm1-emu saute déjà l'attente du firmware).
- Épinglage sur le gros cœur : inutile (Android le fait déjà, 100 % sur le cœur 8). Abandonné.
- Second fil : gain théorique plafonné à 1,5–1,6× (le cœur 0 reste seul à 61–67 %), donc ~180 MHz au mieux, pas 240.
  En pratique bien moins : les deux cœurs se recalent toutes les 1024 instructions (quelques µs) ; une synchro entre
  deux fils coûte du même ordre, et agrandir la tranche change le comportement (son plus identique). Pas rentable : non retenu.
- Réévaluation (passage sur Opus, 2 déc.) : conclusion confirmée.
- Piste retenue si besoin de marge : profil du temps de l'émulateur pendant Shrub (exécution JIT, retombées dans
  l'interpréteur, recompilations JIT, périphériques, accès mémoire lents) pour viser la zone la plus chère.
- Mesures bon marché à ajouter au rapport (non codé, attendre le go) : vitesse « × temps réel » et part du temps émulé
  sautée par l'attente (fm1_soc `skip_idle`) à chaque fréquence.

## Rapport Harbor fourni par Richard (2 déc., Pixel 8a, Shrub V1.33)
- Harbor (autre app) : Shrub 240 MHz → 0,43–0,66× le temps réel ; 200 MHz → 0,57–0,69× ; 160 MHz → 0,68–0,76×. Ne tient nulle part.
- Autres firmwares à 240 MHz dans Harbor : ZEN 2,1×, GHOULBOX 2,2×, PurpleMonkey 2,2×, Vector37 2,4×, Monk 3,5×,
  Fart Machine 3,2× ; GuitChordi limite (0,96–1,02×). Shrub et GuitChordi sont les deux lourds.
- Lecture : 240 MHz demande ~2,1–2,3× ce cœur → hors de portée d'un second fil (≤1,6×) et de toute optimisation réaliste.
- Le coût ne suit pas la fréquence (–33 % de MHz → seulement ~–15 % de travail) : une grosse part du travail de Shrub
  est fixe par seconde de son. La ligne « attente sautée » de notre rapport dirait pourquoi.
- La vitesse baisse avec le temps à fréquence fixe (0,65× → 0,43× en 45 s à 240 MHz) : chauffe probable du téléphone.
- À faire par Richard (sans code) : Shrub dans Harbor à 120 MHz (même jeu), pour comparer les deux apps ; et Shrub dans
  FM1 Mix à 120 MHz pendant 10 min, pour voir si la chauffe le fait décrocher.

## Miniatures dans le catalogue des firmwares (demande du 1er décembre) — en attente
- Choix de Richard : option 1 = images du Hub (thefirmwarehub.com/catalog.json), chargées à l'affichage, gardées sur le téléphone, icône par défaut sinon, vignette à gauche de chaque ligne, disposition inchangée.
- Bloqué : (a) le catalogue du Hub n'est pas lisible depuis le bac à sable ; savoir s'il a un champ d'image (Richard doit coller une entrée) ; (b) droit d'afficher ces images : demander à zvenson (Hub) — doute de licence → un humain.
- Plan B si pas d'images : option 2, miniature de l'écran du firmware capturée au premier démarrage.

## 0.62.0 — clavier et boucles (retours de Richard sur 0.60.0/0.61.0)
- **Clavier (bug de 0.60.0, corrigé)** : le pinceau gardait l'opacité d'une couleur presque transparente (reflet, flanc à 7 %) quand le dégradé des touches blanches était dessiné : toutes les touches blanches étaient presque invisibles, sauf celle qui suivait une touche allumée/appuyée (dont la barre de lumière remettait l'opacité à fond) → « la touche d'après s'allume ». Même défaut évité sur le capuchon des faders (Look.cap).
- **Boucles** : retour aux pastilles séparées : → ← ↔ (une chacune, la courante en ambre), la pastille ✦ random/glitch (un appui : RND, puis GLT, puis retour à →), ↻/1×, ♯, ✕, déclencheur. Pour la place, les pastilles sont plus étroites ; si le déclencheur ne tient plus, il n'affiche que « MESURE » au lieu de « CALÉ · MESURE ».

## 0.62.1 — égaliseurs trop chargés (retour de Richard)
- Crans plus près du potard, aucun sur les tranches fines (BOUCLES, RADIO) ; rainure des faders du mixeur = celle de la page Faders (même largeur et même couleur, 28 segments, capuchon gris).
- Les potards se chevauchaient déjà à 5 tranches : la vraie solution est la section B de `docs/MHZ-ADAPTATIF.md` (4 EQ au plus par page, MASTER partout) — remise à l'ordre du jour par Richard ; question en attente : où va la radio (page à part avec MASTER, ou son EQ ailleurs).

## 0.62.2 — radio sans égaliseur, retour des menus (retours de Richard du 1er décembre, soir)
- Fait : l'EQ de la radio est retiré (tranche RADIO du mixeur : volume, vumètre et marche/arrêt seulement ; plus de ligne EQ dans les réglages du mixeur ni de la radio ; le moteur garde son EQ radio à plat ; eq12–14 ignorés). On revient à 4 EQ : émulé, FM-1, boucles, master. La question des pages (4 EQ au plus + MASTER) sera reposée quand on branchera plus d'un FM-1.
- Fait : le bouton Retour (geste, bouton du téléphone) d'un menu remonte d'une page au lieu de fermer tout le menu (Android 13+ passait par `onBackPressed` du Dialog, pas par l'écouteur de touche) — dans `Sheet.kt`, donc pour toutes les pages.
- Maquette faite (docs/passage-eq.png), pas codée : fenêtre de passage avec 3 potards GRAVES/MÉDIUMS/AIGUS = l'EQ propre à la boucle (déjà existant : `eqLo/eqMid/eqHi`, sources 4..7 du moteur), poignées moins hautes. À valider.
- À préciser : quels pop-ups « surveillance, gestionnaire de fichiers, diagnostic » (captures ?) ; où mettre la pastille du découpeur et du gestionnaire de fichiers.

## 0.62.3 — fenêtre de passage, pop-ups, pastilles de l'enregistreur (fait, non testé sur téléphone)
- **Passage** : rangée GRAVES / MÉDIUMS / AIGUS = l'EQ propre à la boucle (glisser haut/bas, double appui = à plat, entendu tout de suite) ; poignées moins hautes (minimum 100 dp au lieu de 150, elles occupent la place libre).
- **Pop-ups** : thème `FmApp` (res/values/themes.xml) : toutes les AlertDialog de l'app (surmenage, questions, avertissements, choix) en carte sombre arrondie, texte clair, boutons ambre (validation) et gris (le reste). Rien à changer dans le code des fenêtres. À juger sur le téléphone : les fenêtres de fichiers du système (sélecteur Android) ne se stylisent pas.
- **Enregistreur** : Découpeur et Fichiers en pastilles (fond sombre, contour fin, icône ambre dessinée par nous), Découper › en pastille ambre pleine ; mêmes places, mêmes touches.
- Non vérifié : aucun build Android dans le bac à sable ; si le build échoue, regarder `themes.xml` en premier.

## Style potards/boutons inspiré d'une vidéo (proposé, en attente du choix de Richard, aucun code)
- Potards : rebord strié, face sombre, aiguille ambre, ~11 crans fins autour (option : crans allumés jusqu'à l'aiguille), arc lumineux seulement pour MASTER, capot lisse sans lumière pour SELECT/PRST/ALGO.
- Boutons : contour fin ambre quand actif, petite diode centrée en haut, icône au trait au-dessus, libellé condensé espacé centré. Mockup : docs/style-inspiration-potards-boutons.png
- Filtre firmware par notation : à vérifier (pas de notation dans nos données ; voir une entrée catalog.json du Hub).

## 0.63.0 — potards et boutons inspirés de la vidéo (validé par Richard)
- MASTER : face lisse, aiguille ivoire, arc ambre. KNOB1–4 : rebord strié, aiguille ambre. SELECT/PRST/ALGO : même face sombre, lisse, point ivoire, sans lumière.
- Crans : s'allument légèrement quand on tourne (le cran sous l'aiguille plus fort), s'éteignent en ~0,9 s.
- Boutons : variante 1 (contour ambre fin + diode centrée en haut) + léger dégradé de face.

## 0.63.1 — mesures ajoutées (vitesse, attente sautée, remplissages manqués)
- perf.rs `speed()` alimenté toutes les 0,5 s par la boucle de l'émulateur : temps émulé/temps réel, minimum par demi-seconde,
  `periph.skipped` converti en µs émulées, `refill.starved` (son du firmware non rempli : il casse sur tout appareil).
- Le rapport affiche les trois lignes sous « L'émulateur tourne sur ».

## Audit des performances (2 déc.) — voir docs/AUDIT-PERF.md
- Moteur = fm1-emu (MIT), commit 7042b51 ; Harbor tourne sur le même moteur. Trois passes de vitesse déjà faites en amont.
- Pistes : A profil dans l'app (compteurs publics de fm1-core, sans toucher fm1-emu) ; B codegen-units=1 ; C fm1-emu à jour
  (f5dc1d9 : paires 64 bits collées) ; D PGO ; E/F/G optimisations dans fm1-emu, à proposer en PR à l'amont ; H second fil non retenu.
- Réaliste : 1,15–1,4× → Shrub ~140–170 MHz sur le Pixel 8a. En attente de la décision de Richard.
- Trouvé : images d'écran par firmware dans fm1-emu (web/shots, 358) → miniatures possibles, droits à demander ; aucune notation dans ce catalogue.

## 0.64.0 — A, B, C de l'audit (2 déc.)
- C : fm1-emu passé de 7042b51 à 364138f (workflows build + release). Shrub dans le bac à sable : +10–15 %, son identique au bit près. Tests natifs : 99 OK.
- B : `codegen-units = 1` (native/Cargo.toml). Pas de gain mesurable sur PC, son identique ; à juger sur le téléphone.
- A : profil du moteur pendant « Mesurer 10 s » (Native.perfProfile) : par cœur, M instructions par seconde émulée, % en code compilé, instructions par entrée, % en chemin lent. `Cpu::profile` activé seulement après 50 M instructions (son code compilé est déjà fait : sinon il compterait chaque helper par nom, lentement).
- Découverte : le cœur 1 de Shrub tourne en boucle d'attente (parcourt la flash, compte ses tours) : 57–68 % des instructions, 9,4 instructions par entrée dans le JIT. Détail dans docs/AUDIT-PERF.md §7. Piste : proposer à fm1-emu que le cœur 1 boucle plus longtemps dans le code compilé.
- Si l'APK plante au démarrage : revenir au commit 7042b51 dans les deux workflows (voir « APK debug qui se ferme aussitôt »).

## 0.65.0 — « Cœur 1 accéléré (bêta) » : correctif à nous sur fm1-emu (2 déc.)
- Cause trouvée (bac à sable, Shrub) : la sonde d'attente du cœur 1 (`run_cpu1_in`, 512 instructions bloc par bloc) ne
  trouve jamais d'attente dans la boucle de Shrub (registres qui changent) et fait 24 M d'appels de ~4,6 instructions
  en 3 s (96 % des appels du cœur 1). Correctif : après 4 retours au départ avec d'autres registres, fin de la sonde.
- `patches/fm1-emu-core1-busy-loop.patch`, appliqué par les workflows et `build-native.sh` ; `CORE1_BUSY_ROUNDS` (0 = d'origine).
- Mesuré sur PC : Shrub +35–45 % à 120 MHz, +27 % à 240 MHz ; M-VAVE V15 jusqu'à +42 %, clatter +27 % ; les autres égaux.
  Son identique au bit près sur 18 firmwares (Shrub + 17 du catalogue clonés depuis GitHub).
- Option désactivée par défaut, réglable sans redémarrer. Si confirmé sur téléphone : l'activer par défaut, et le proposer à Joakim Eriksson (avec l'accord de Richard).
- Calcul déporté dans le cloud : non retenu (latence réseau, gigue, hors ligne, coût serveur) — voir réponse du 2 déc.

## FAIT en 0.66.0 (était en attente)
- Raccourci vitesse des potards (appui long sur MASTER) : décalé de 1 cm vers la droite (FloatKnob `shift`, uniquement pour MASTER).
- Mixeur et EQ : la colonne radio n'est plus affichée (son volume reste dans Réglages › Radio web).

## 2 déc., rapports 0.65.0 (Pixel 8a, Shrub, son lourd)
- « Cœur 1 accéléré » : ~+10 % au mieux sur le téléphone (bruit ±10–20 %) → laissée désactivée, ne pas activer par défaut.
- Shrub avec un son lourd ne tient pas à 120 MHz (×0,42) ; réaliste : ~50 MHz pour tenir. Piste : essayer les MHz les plus bas.
- Un rapport collé à 09:59 montrait « Émulateur 0,0 % » et aucune ligne de vitesse : la mesure a été prise émulateur arrêté ; à refaire.
- Profil PC : 72 % du temps dans la boucle Rust du moteur (run_stretch, exec_rare…), 23 % dans le code compilé — voir AUDIT-PERF §8.

## 0.66.0 — horloges 100, 80 et 60 MHz (2 déc.)
- Bac à sable, Shrub : 80 MHz 0,91×, 60 MHz 1,23×, 50 MHz 1,35× mais le son du firmware saute (327 demi-tampons). Donc ~60 MHz = plancher de Shrub.
- Choix à la main seulement : « Auto » et « Auto adaptatif » ne descendent pas sous 80.

## 0.66.1 — compteurs sur le téléphone (2 déc.)
- `patches/fm1-emu-phase-sampler.patch` + échantillonneur (perf.rs, toutes les 0,25 ms pendant la mesure) : part du temps dans le code compilé et dans la boucle du moteur, par cœur. Le code compilé inclut ses appels d'aide. Test sur PC : Shrub, même son au bit près, vitesse égale (±5 %).
- Décision à prendre selon le rapport du Pixel : si la « boucle du moteur » domine (comme sur PC : ~72 %), la piste 2 (restructurer la boucle, en option bêta) a un sens ; sinon non.

- 0.66.2 : compteur « Cœur 1 : où il est » ; rapports 0.66.1 préset gourmand : 120 MHz 0,80×, 240 MHz 0,66× (cœur 1 = 60 % du temps) ; léger 240 MHz 1,00×. Piste 2 (boucle du moteur) écartée : ≈ +20 % au mieux.
- Shrub : le son est mauvais sous 120 MHz (retour de Richard) → 120 MHz est le minimum utile. Préset gourmand à 120 MHz : 0,80× sur Pixel 8a. Reste : option cœur 1 accéléré (≈+10 %) et piste 2 (≈+20 % au mieux), cumulées peut-être suffisant, non garanti.
- 0.66.3 mesuré (Pixel 8a, Shrub préset gourmand, 120 MHz) : sans option 0,77×, avec option 0,82× (+6 %). Cœur 1 : 47,8 → 62,3 instructions par entrée seulement (sur PC les gros appels les portent à ~2000) : sur le téléphone, le code compilé du cœur 1 ressort ailleurs que par la taille des appels (cause inconnue, non mesurable sur PC). Conclusion : on s'arrête là sur la vitesse de Shrub lourd ; option bêta gardée, coupée par défaut.
- 0.66.4 mesuré (Pixel 8a, Shrub gourmand, 120 MHz, option activée ; 0,70× ce jour-là, 0,82× en 0.66.3 : écart probablement thermique) : sorties du code compilé du cœur 1 : appel épuisé 1,2 %, sortie non chaînée 32 %, autre (arrêt, manque de temps, saut calculé) 53 %, interruption/rien exécuté 13 % ; 2,36 M blocs sans code compilé pour 4,96 M sorties. Les adresses de sortie sont très dispersées (RAM 0x01c76xxx, aucune > 0,0 %) : le cœur 1 fait du vrai travail, pas une boucle d'attente. Le levier restant est dans le JIT arm64 de fm1-emu (sauts calculés, chaînage) : à proposer à Joakim Eriksson avec ces chiffres, non testable ici (pas de cible arm64). On ne code rien de plus.
- 0.66.5 : BPM instable côté boucles avec l'horloge du firmware émulé (retour de Richard, 2 déc.). Causes trouvées dans le code : (1) le tempo était un lissage sur ~10 ticks seulement (clock.rs `from_emu`), alors que les ticks sont datés à la milliseconde par l'USB émulé ; (2) la date d'un tick lisait la tête de la file avant de prendre son verrou (engine.rs), donc un bloc audio de retard quand le fil audio venait de la vider. Remplacé par la tendance (moindres carrés) des 96 derniers ticks, avec redémarrage de la fenêtre si le dernier temps s'écarte de plus de 8 %, et lecture sous verrou. Test simulé (gigue de 40 images, ticks datés 256 images trop tôt un sur 37) : tempo à ±0,4 BPM ; changement 120→140 suivi. À confirmer sur le téléphone.
- 0.67.0 : option bêta « Envoyer les notes de l'émulé au FM-1 » (clock.rs `FWD_MIDI`/`midi_to_ext`, jni `setFwdMidi`, pref `emuMidiToFm1`, câble USB émulé branché au démarrage si l'option est active ; `ClockOut` envoie les octets de même date en un message). Reste à faire : faders et contrôleur vers le FM-1 branché (« Faders et contrôleurs vers le FM-1 branché »), filtrage de canal.
- Second fil pour le cœur 1 (demande du 2 déc.) : prototype commutable à étudier d'abord sur PC (synchro par quantum, son non identique au bit près) ; non commencé.
- Shrub : ajouter PANEL MIDI / USB audio demande le code source du firmware (binaire propriétaire Xfer Records) : décision humaine / demande à l'éditeur.
- 0.68.0 : option bêta « Cœur 1 sur son propre fil » (patch `CORE1_THREAD`, fil `fm1-core1`, pref `core1Thread`) ; prototype PC concluant (+40 à +70 % sur Shrub). À mesurer sur le Pixel 8a. Pistes si le fil tombe sur un cœur trop lent : épingler le fil du cœur 1 sur le gros cœur (cœur 8) et laisser le cœur 0 sur un cœur moyen (le cœur 1 prend ~55 % du travail) ; quantum réglable ; ne pas laisser le fil tourner à vide entre deux appels (il attend 20 000 tours puis dort par tranches de 300 µs).
- 0.68.0 mesuré (Pixel 8a, Shrub, 120 MHz, option « Cœur 1 sur son propre fil » activée, préset supposé gourmand) : **1,00×** (0,99× au plus bas), son du firmware non rempli 0, émulateur 94 %, fil du cœur 1 occupé 6,8 % sur les cœurs moyens 4–7 (2367 MHz, change de cœur), 155 instructions par entrée (contre 62). Sans l'option : 0,77–0,82×. À confirmer : préset, son à l'oreille, chaleur sur 10 min, 240 MHz gourmand (0,67× sans l'option).
- 0.68.0, 240 MHz (Pixel 8a, Shrub, même séance) : sans option 0,72× ; avec le fil du cœur 1 0,65× ; fil + accéléré 0,65×. Le fil du cœur 1 n'est occupé que 17–19 % : c'est le fil de l'émulateur (cœur 0) qui ralentit (≈1,0 s de travail par seconde émulée attendue, 1,5 s mesurée). Sur PC à 240 MHz le fil donne +45 % (0,6× → 0,9×). Causes possibles sur le téléphone : lignes de cache partagées entre les deux cœurs (grappes différentes), réveils du fil (il dort après 20 000 tours d'attente, ≈ 200 µs entre deux tâches), frais de lancement. 0.68.1 ajoute les compteurs (attente du fil de l'émulateur, nombre de sommeils, tâches) pour trancher.
- 0.68.2 : le rapport donne aussi les sorties du code compilé du cœur 0. Analyse PC (Shrub, 120 MHz) : 44 % des sorties vont vers des petits blocs jamais compilés ; les plus fréquents (RAM 0x01c043b2 / 0x01c0438e / 0x01c043f4) commencent par une soustraction 64 bits (Sub puis SubC/AddC avec retenue) : l'émulateur les marque « careful » (les drapeaux sont lus plus loin et le JIT ne les produit pas), le préfixe compilable est vide et le bloc reste interprété pour toujours. Les corriger = apprendre aux JIT (aarch64 surtout, non testable sur PC) à fusionner opération + retenue : travail risqué, gain estimé +10–15 % sur le cœur 0. Non fait ; à proposer à l'auteur d'fm1-emu plutôt que de forker (décision de Richard).
- Piste 2 essayée sur PC (2 déc., non livrée) : opération « Keep » (producteur de drapeaux lu plus loin, exécuté par l'exécuteur au lieu du chemin prudent) + AddC non prudent, derrière un interrupteur. Son identique au bit près ; blocs interprétés du cœur 0 divisés par 2 (2,5 M → 1,1 M), mais vitesse inchangée sur PC (Shrub 120 MHz : 0,78–0,85× avec et sans, bruit ±10 %) : le coût est dans les sorties du code compilé (3 M par 6 s), pas dans ces blocs. Abandonnée, rien dans le dépôt.
- 0.68.3 (bêta, coupée par défaut) : « Calcul 64 bits accéléré » (patches/fm1-emu-zz-keep-flags.patch : Sub/SubC/`R = psr` restent dans le code compilé). PC : sorties du cœur 0 3,0 M → 1,5 M, son identique (Shrub, Chordism, Loom, Remote), vitesse ≈ +1 %. À mesurer sur Pixel ; si rien, retirer le patch et le bouton. Les tests sonores couvrent peu de firmwares (3 s) : élargir avant de l'activer par défaut.
- 0.68.4 (bêta, coupée par défaut) : « Filtres 64 bits compilés » (patches/fm1-emu-zzz-inline-pair.patch). Origine : la recherche « pourquoi le navigateur marche mieux » n'a rien trouvé de plus rapide côté navigateur (même machine, même découpe ; WebAssembly plus lent que natif sur PC : 0,58× contre ~0,8×) ; il faut les chiffres de Richard (firmware, préset, MHz, vitesse de chaque côté). En profilant, point chaud trouvé : 27 M appels de l'exécuteur par 5 s pour les ops 64 bits de Shrub. PC : −9 % de temps CPU, −15 % avec « Calcul 64 bits accéléré ». À mesurer sur Pixel. Si gain : envisager d'activer par défaut après un test d'écoute plus large ; proposer à Joakim Eriksson (décision de Richard). Restent en appel : `<<<=`, `fe`, `d8`, `de/df`, `f6` (rares sur Shrub), LdPair/StPair côté x86 seulement.
- 0.68.5 : journal de test (TestLog.kt ; Réglages › Mesurer › « Journal de test ») : fichier test-log.txt dans filesDir, écrit ligne par ligne (≤300 Ko) : en-tête (version, téléphone, cœurs), démarrages de machine avec toutes les options, une fenêtre toutes les 30 s (vitesse, charges, cœur du téléphone, chaleur, coupures), chaque « Mesurer » en entier, étapes de la mesure (Crumb : la dernière dit où le moteur s'est arrêté), plantage Java (CrashKeeper) et raison de fin du lancement précédent (ApplicationExitInfo : un plantage natif y apparaît comme signal). Plantage de « Mesurer 10 s » signalé sur 0.68.3/0.68.4 : cause non trouvée par lecture du code (compteurs et rapport cohérents, tests PC OK) ; le journal doit la montrer. Pistes : course sur `Cpu::profile` du cœur 1 quand il tourne sur son fil, ou code ARM seulement.

## 0.68.6
- Enregistreur : « Ma voix dans le mix enregistré » (sans / normale x1,5 / forte x3) — le micro est mêlé au fichier du mix seulement (jamais à l'écoute), limiteur de l'enregistreur actif ; test `the_voice_goes_into_the_mix_file_only_when_asked`.
- Options bêta de performance : page dédiée (Avancé › Options bêta), pastille « ? » par option, classées par gain attendu (1 filtres 64 bits, 2 calcul 64 bits, 3 cœur 1 accéléré ; 4 cœur 1 sur son fil à part), boutons « Activer les trois sûres » / « Tout couper », avertissement de combinaison.
- Icône réglages : fenêtre de raccourcis par catégorie, « Tout ouvrir » en bas.
- Effets : choisir un effet ferme la fenêtre ; HOLD activé (ou effet changé avec HOLD) avec le pad hors origine → application instantanée ; HOLD coupé → retour lent (≥ 400 ms). Native fx.rs (snap/slow), non testé sur téléphone.
- À confirmer sur téléphone : voix (niveau, qualité), effets instantanés/retour lent, crash « Mesurer 10 s » (journal).

## 0.68.7
- 3 profils de faders Clipper (isod89, docs/midi.md « Received ») : macros et morph, enveloppes et LFO, niveau et effets ; canal 1 supposé, origine 64 pour PAN et LFO pitch. Copiés au premier lancement (assets/fader-profiles). À vérifier sur un Clipper chargé : canal MIDI du firmware.

## 0.69.0 — contrôleurs MIDI Bluetooth (bêta) et appareils USB/hub
- BleScan.kt : recherche des contrôleurs BLE MIDI (service 03B80E5A-…, 30 s), MidiIn.openBle (MidiManager.openBluetoothDevice) ; adresses retenues (pref `bleMidi`) et rouvertes à chaque `connect()`. Permissions BLUETOOTH_SCAN (neverForLocation) et BLUETOOTH_CONNECT (minSdk 31 : pas de localisation).
- Réglages › MIDI › « Appareils et Bluetooth » : liste de tout ce que le téléphone prête (USB, hub, Bluetooth), case « écouté » par appareil (pref `midiIgnore`, par nom), recherche/connexion/oubli Bluetooth. Pastille « ? » sur chaque réglage (Sheet : `help` ajouté à nav/action/toggle).
- Page MIDI réordonnée : Appareils en tête, puis FM-1 branché, MIDI reçu, contrôleur et claviers (profil, faders, apprentissage).
- Les faders reçoivent déjà les CC de tous les appareils ouverts (`midi.faders`) : aucun autre changement.
- Non testé sur téléphone. À vérifier : contrôleur BLE réel (nanoKONTROL Studio, etc.), reconnexion au démarrage, deux contrôleurs sur un hub, ignorer l'un d'eux. Limite : seul le port de sortie 0 de chaque appareil est écouté.

## 0.69.1
- Bug : en mode PANEL (le FM-1 prête son panneau), les CC des faders et le MIDI du séquenceur du FM-1 n'arrivaient plus à l'émulé : le profil `remotefm1-panel.json` avait `pass_unmapped: false` (mode Panel = tout ce qui n'est pas le panneau est jeté, au lieu du mode « Tout vers l'entrée MIDI »). Passé à `true` (aussi dans `tools/gen_profiles.py`, et forcé dans `profileJson` pour une copie ancienne). Test `the_panel_profile_lets_the_rest_of_the_midi_through`. À confirmer sur téléphone avec Shrub + FM-1 en PANEL.

## 0.69.2 (corrige 0.69.1)
- 0.69.1 avait mis `pass_unmapped: true` au profil du panneau : trop large (laissait passer vers le firmware des CC du FM-1, dont possiblement son volume). Retiré. À la place : en mode Panel avec le profil « RemoteFM1 panel », seules les notes des canaux 1 à 14 (séquenceur du FM-1) vont au firmware (`Router.seq_notes`, `is_seq_note`). Tests `only_notes_on_the_first_fourteen_channels_are_the_sequencers`, `the_panel_profile_drops_what_is_not_the_panel`.
- Les faders de l'App n'ont jamais passé par le profil : `Native.midiIn` envoie droit au firmware. Leur bug en mode PANEL reste inexpliqué : le journal note désormais chaque type de message MIDI reçu (« MIDI nouveau » et « MIDI reçu »), avec le mode et l'état du panneau.
- Non expliqué : le volume qui change au passage en PANEL, et le knob 4 qui change le volume du firmware après le retour. Besoin du journal (séquence ci-dessous).

- 0.69.3 : faders qui ne pilotent pas les CC en mode panneau : cause encore inconnue (aucune trace dans le journal).

- Idée en étude : panneau inférieur « Accords » (pads MPC). Tables de référence dans docs/ACCORDS-PADS.md.

- Firmware Clipper (isod89) : aucune note ne sort (touches, pads ni accords) : à examiner plus tard.
