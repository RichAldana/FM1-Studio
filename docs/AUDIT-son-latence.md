# Audit de la qualité sonore et de la latence

29 novembre 2026, FM1 Mix 0.47.0. Volet fait **sur ordinateur** : chaque brique du son, mesurée avec des sons de test,
et la latence calculée d'après le code. La latence **réelle** se mesure sur ton téléphone : le protocole est au §4.

Rien n'a été changé dans l'app pendant l'audit. Chaque piste d'amélioration est au §5, la liste de décisions au §6.
**Les pistes 2, 3, 7 et 8 sont faites en 0.48 (§8).**

## 1. Comment lire les chiffres

- On fait passer une note pure (une sinusoïde) dans une brique, puis on regarde ce qui sort en plus de la note : bruit,
  distorsion, « repliement » (des sons aigus qui reviennent en faux sons plus graves). Le chiffre dit de combien ce
  surplus est sous la note.
- **Repère** : vers −90 dB, c'est inaudible. Vers −60 dB, on ne l'entend pas dans de la musique. Vers −40 dB, une oreille
  attentive peut l'entendre sur un son calme. À −20 dB et au-dessus, c'est franchement audible.
- Ce sont des mesures sur des sons de test, pas des écoutes : un chiffre ne dit pas si un son est agréable. Une
  distorsion voulue (la saturation d'un effet) peut très bien plaire.
- Tout se refait avec trois commandes (§7).

## 2. La chaîne du son, telle qu'elle est

- Tout tourne en **44,1 kHz stéréo**, le rythme de l'émulateur et du FM-1. Le mixage se calcule en virgule flottante
  (32 bits), puis la sortie est arrondie en 16 bits pour Android.
- **Sources** : l'émulé (déjà en 44,1 kHz), le FM-1 branché (relu à l'horloge du téléphone par un « lecteur de dérive »),
  les boucles (rééchantillonnées au chargement), la radio (rééchantillonnée dans le code Kotlin).
- **Traitements** : un EQ trois bandes par tranche, les effets du pad, et le limiteur en sortie et sur l'enregistrement.
- **Enregistreur** : 16 ou 24 bits ou flottant, 44,1 ou 48 kHz (rééchantillonné).
- **Sortie** : une `AudioTrack` Android en 44,1 kHz 16 bits, mode « faible latence », par blocs de 256 trames, en
  écriture bloquante (sans rappel).

## 3. Résultats, brique par brique

### 3.1 Rééchantillonneurs

| Brique | Où | Méthode | 1 kHz | 5 kHz | 10 kHz | 15 kHz | Repliement |
|---|---|---|---|---|---|---|---|
| Chargement des boucles | `loops::resample` | sinc fenêtrée, 32 points | −104 dB | — | −101 dB | −83 dB (18 kHz) | −17 à −31 dB, mais seulement au-dessus de 20,6 kHz |
| **Lecteur de dérive (le FM-1 branché)** | `dsp::DriftReader` | cubique (Catmull-Rom) | −90 dB | **−47 dB** | **−26 dB** | **−14 dB** | — |
| **Enregistrement en 48 kHz** | `recorder::Resampler` | la même cubique | −90 dB | **−47 dB** | **−26 dB** | **−14 dB** | faux sons, par exemple 13,9 kHz pour une note à 10 kHz |
| **Radio web** | `RadioPlayer.kt` | linéaire, sans filtre | −64 dB | **−36 dB** | **−22 dB** | **−13 dB** | **−7 dB** (presque aucun filtrage) |
| Effets granulaires (32 kHz) | `fx/resample.h` | sinc, 16 points | −88 dB | −84 dB | −76 dB | bande coupée vers 14 kHz | — |
| Résonateur (48 kHz) | `fx/resample.h` | sinc, 16 points | −92 dB | −89 dB | −79 dB | −81 dB | — |

Ce qu'il faut en retenir :
- **Le son du FM-1 branché passe toujours par la cubique**, parce que son horloge et celle du téléphone ne sont
  jamais tout à fait égales. Sur les aigus (charleston, cymbales, souffle), c'est une légère modulation et des faux
  sons, de −26 dB à 10 kHz. C'est la brique la plus utile à améliorer, parce que tout le FM-1 y passe.
- **L'enregistrement en 48 kHz** fait la même chose, avec en plus des faux sons repliés dans l'aigu (13,9 kHz pour une
  note à 10 kHz). En 44,1 kHz, l'enregistrement ne rééchantillonne rien et reste propre.
- **La radio** est la moins bonne : interpolation linéaire, aucun filtre. Beaucoup de radios émettent déjà en 44,1 kHz,
  et alors rien n'est rééchantillonné. Le flux MP3 ou AAC coupe souvent l'aigu vers 16 à 19 kHz, ce qui limite le
  repliement. Pour une radio en 48 kHz, la dégradation de −22 dB à 10 kHz reste audible.
- **Le chargement des boucles** est bon. Les effets granulaires coupent vers 14 kHz parce que leur moteur d'origine
  tourne en 32 kHz : c'est leur caractère, pas un défaut à corriger.

### 3.2 Limiteur (sortie et enregistrement)

| Cas | Niveau | Distorsion (THD+N) |
|---|---|---|
| Deux sources pleine échelle additionnées (2×), 50 Hz | −6,5 dB | **−24 dB** |
| idem, 100 Hz | −6,7 dB | **−28 dB** |
| idem, 1 kHz | −7,0 dB | −46 dB |
| Une source à moitié de l'échelle (sous le seuil) | intacte | −154 dB (rien) |

- Le limiteur ne touche à rien tant que le son reste sous −1 dBFS.
- Quand il agit fort, il **distord les basses**. Son attaque est instantanée et sans anticipation, et son retour rapide :
  son gain bouge pendant chaque période d'une note grave. C'est −24 dB sur un 50 Hz, donc audible sur une basse ou un
  kick qui saturent.
- Un détail sans conséquence : la saturation douce prévue après lui (`soft_clip`, au-dessus de 0,9) ne sert jamais,
  puisque le limiteur garde tout sous 0,891.

### 3.3 Effets du pad (les plus « durs »)

| Effet, au maximum | Note de 1 kHz | 3,5 kHz | 7 kHz |
|---|---|---|---|
| Overdrive (`faust.drive`) | repliement −22 dB du total | **−15 dB** | **−11 dB** |
| Waveshaper « dur » (`surge.shaper`) | −30 dB | **−14 dB** | **−12 dB** |

- Ces saturations créent des harmoniques au-delà de 22 kHz, qui **se replient** en faux sons non harmoniques. Elles
  tournent sans suréchantillonnage, d'où ce son « numérique » sur les aigus. C'est fréquent dans les saturations
  simples. Certains aiment ce grain lo-fi : c'est à écouter avant de corriger.

| Pitch du pad (`faust.pitch`, +7 demi-tons, note de 440 Hz) | Mesure |
|---|---|
| Le son obtenu | une famille de raies espacées de 21,5 Hz autour de la note (le rythme de sa fenêtre), la plus forte à **−12 dB** sous la note ; la note elle-même tombe un peu bas (655 Hz au lieu de 659) |

- Le Pitch du pad est un décaleur à ligne à retard (fenêtre de 2048 points, fondu de 256). Sur un son tenu, il
  « grésille » et module fortement. La mesure le confirme, et c'est déjà noté dans le `TODO.md`.

### 3.4 Étirement des boucles (Signalsmith Stretch, rendu hors du temps réel)

| Cas | Niveau | THD+N | Plus forte raie parasite |
|---|---|---|---|
| 1,25× plus long, 440 Hz | intact | −57 dB | −60 dB |
| 1,25× plus long, 3 kHz | intact | −51 dB | −51 dB |
| +7 demi-tons, durée gardée | −0,2 dB | −33 dB | −52 dB |

- C'est propre, et bien meilleur que le Pitch du pad. Le −33 dB de la transposition vient d'une petite ondulation du
  niveau, pas d'un faux son.

### 3.5 Sortie 16 bits (arrondi sans « dither »)

| Note de 1 kHz | Harmoniques, arrondi (l'app) | Avec dither TPDF |
|---|---|---|
| −40 dBFS | −68 dB | disparaissent (bruit seul) |
| −60 dBFS | −49 dB | disparaissent |
| −80 dBFS | **−21 dB** | disparaissent |

- L'arrondi simple crée une petite distorsion sur les sons **très faibles** seulement : les fins de réverbération et les
  fondus. Un « dither » (un bruit très faible ajouté avant l'arrondi) la remplace par un souffle régulier. C'est un
  détail : sur un son normal, rien ne s'entend.

### 3.6 Ce qui est bon et ne demande rien

L'EQ (filtres classiques en 32 bits), le mixage en virgule flottante, le chargement des boucles, l'étirement, les
moteurs granulaires et résonateurs, et le limiteur tant qu'il n'agit pas.

## 4. La latence

### 4.1 Ce que le code impose (calculé, pas mesuré)

| Étape | Normal | « Latence basse » | Remarque |
|---|---|---|---|
| Toucher l'écran → l'app | 20 à 40 ms | idem | Android et l'écran ; l'app n'y peut rien (estimation) |
| File du son émulé | 50 ms | 20 ms | **+4 ms à chaque coupure, jusqu'à +40 ms, sans jamais redescendre** pendant la session (`engine.rs`, `extra_ms`) |
| Bloc de l'app | 5,8 ms | 5,8 ms | 256 trames |
| Tampon de l'`AudioTrack` | ≥ 11,6 ms | idem | 512 trames, ou le minimum d'Android s'il est plus grand |
| Chemin d'Android jusqu'au haut-parleur | **inconnu** | idem | voir 4.2 |
| Le FM-1 branché dans le mix | 8 ms (paquets USB) + 60 ms | 8 + 25 ms | la file du lecteur de dérive |
| L'horloge MIDI vers l'émulé | file + 3 ms | idem | voulu, pour que l'horloge tombe juste |

**Une touche de l'émulé jusqu'au son** : en normal, environ 90 à 110 ms, plus le chemin d'Android ; en latence basse,
environ 60 à 80 ms, plus ce chemin. C'est une estimation.

### 4.2 Le point le plus important : la fréquence de sortie

- L'app ouvre sa sortie en **44,1 kHz**. La plupart des téléphones récents tournent en **48 kHz** (le Pixel 8a le fait pour ses entrées, d'après `usbin.rs` ; pour sa sortie, ta mesure le dira).
  Android doit alors rééchantillonner, et passe le son par un chemin plus lent.
- Google donne lui-même, sur un téléphone de test, un aller-retour de **160 ms en 44,1 kHz** contre **23 ms en 48 kHz
  rééchantillonné par l'app** (page « Low latency audio » d'Oboe). Il recommande aussi un rappel (callback) plutôt que
  l'écriture bloquante : **62 ms** sans rappel, hors MMAP.
- C'est sans doute le plus gros gain de latence possible, plus que toutes les réserves de l'app. Je ne peux pas le
  chiffrer pour ton téléphone sans ta mesure.

### 4.3 Ce que tu mesures sur le téléphone (environ 10 minutes)

Réglages › Machine › **Mesurer** : le rapport donne déjà « Sortie du téléphone », « File du son émulé » et « File du
FM-1 branché ». Lance-le dans ces cas et envoie-moi chaque rapport :

1. Sortie téléphone, haut-parleur, latence **normale**.
2. Idem, **latence basse**.
3. Sortie téléphone, casque filaire (ou adaptateur USB-C), latence basse.
4. Sortie vers le **FM-1**, latence basse.
5. Si tu en as un : casque Bluetooth (le chiffre sera faux par excès d'optimisme : Android ne connaît pas tout le
   retard Bluetooth).

Note aussi si tu as entendu des craquements pendant chaque mesure.

## 5. Les pistes d'amélioration, avec gain et coût

| # | Piste | Gain attendu | Coût de code | Processeur | Risque |
|---|---|---|---|---|---|
| 1 | **Sortie à la fréquence du téléphone (48 kHz)** avec un rééchantillonneur de qualité dans l'app, et un rappel AAudio (mode MMAP quand le téléphone l'offre) | latence : peut-être plusieurs dizaines de ms de moins (à confirmer par ta mesure) | moyen à gros (nouvelle sortie en C/Rust, la sortie vers le FM-1 reste en 44,1 kHz) | +1 rééchantillonnage (≈0,2 % d'un cœur d'ordinateur, mesuré) | moyen : un nouveau chemin audio, à essayer sur plusieurs téléphones |
| 2 | **Lecteur de dérive en sinc fenêtrée** (32 points, comme les boucles) au lieu de la cubique | FM-1 branché : de −26 à environ −80 dB à 10 kHz | petit à moyen (la table existe déjà, il faut la version en continu) | 0,23 % contre 0,06 % d'un cœur d'ordinateur (mesuré, 30 s stéréo) | faible |
| 3 | **Enregistrement 48 kHz** et **radio** avec le même rééchantillonneur | radio : de −22 à environ −80 dB à 10 kHz, repliement de −7 à moins de −60 dB | petit une fois le 2 fait (la radio passe dans le code natif) | idem | faible |
| 4 | **Limiteur à anticipation** (3 ms) avec maintien du gain | sur une basse tenue qui sature : la distorsion disparaît presque (essai en simulation) ; il reste un court effet sur les attaques | petit | négligeable | +3 ms de latence sur tout le mix |
| 5 | **Overdrive et Waveshaper suréchantillonnés** (2× ou 4×), ou par la méthode « ADAA » | repliement de −15 dB à environ −40 à −50 dB (estimation, à mesurer) | moyen | ×2 à ×4 sur ces deux effets seulement | change le grain : à écouter d'abord |
| 6 | **Un autre Pitch pour le pad** | moins de grésillement | moyen à gros | voir à droite | Signalsmith en direct : très bon mais **120 ms** de retard. En blocs réduits (12 à 23 ms), la justesse dérive dans mon essai (657 et 672 Hz au lieu de 659). Pas prêt sans écoute |
| 7 | **Dither TPDF** à l'arrondi 16 bits, ou sortie en flottant | les fins de réverbération sans distorsion | très petit (inclus dans le 1 si la sortie passe en flottant) | négligeable | aucun |
| 8 | **La file de l'émulé redescend** après les coupures (par exemple −1 ms toutes les 10 s sans coupure), et sa valeur s'affiche dans Mesurer | retrouve la latence choisie après un passage difficile, jusqu'à 40 ms gagnés | très petit | aucun | faible |

Ce que je **ne** propose **pas** : changer le mixage en 64 bits (aucun gain audible), toucher au chargement des boucles,
à l'étirement ou aux moteurs granulaires.

## 6. Décisions pour toi

1. **D'abord ta mesure (§4.3)** : elle dit si la piste 1, la plus grosse, vaut le coup sur ton téléphone.
2. **Les pistes 2, 3, 7 et 8 ensemble** (une version, petit chantier, sans changer le grain du son) : oui ou non ?
3. **Piste 4 (limiteur)** : oui ou non, sachant qu'elle ajoute 3 ms.
4. **Piste 5 (saturations)** : écouter d'abord l'Overdrive et le Waveshaper sur des aigus. Le grain actuel te plaît-il ?
5. **Piste 6 (Pitch du pad)** : la garder en idée, ou en faire un essai d'écoute ?
6. **Piste 1 (sortie 48 kHz et AAudio)** : à décider après la mesure.

Les poids de latence des profils de session (0.44) viendront des mesures du §4.3, réglage par réglage.

## 7. Refaire les mesures

```
cd native && cargo run --release --example audit_quality -- /tmp/audit
clang++ -std=c++17 -O2 -I native/fx tools/audit/rate_adapter.cpp -o /tmp/ra && /tmp/ra /tmp/audit
clang++ -std=c++17 -O3 -I native/fx/third_party/signalsmith/stretch -I native/fx/third_party/signalsmith/linear/include tools/audit/stretch_rt.cpp -o /tmp/srt && /tmp/srt
python3 tools/audit/analyze.py /tmp/audit
```

(La deuxième et la troisième commande se lancent depuis la racine du projet ; la sortie de `stretch_rt` dans
`/tmp/audit` demande d'y passer le dossier en argument.)

Sources :
- [Low latency audio, Oboe (Android Developers)](https://developer.android.com/games/sdk/oboe/low-latency-audio)
- [Audio latency (Android NDK)](https://developer.android.com/ndk/guides/audio/audio-latency)

## 8. Fait en 0.48 (29 novembre)

Les pistes 2, 3, 7 et 8, mesurées de nouveau avec les mêmes commandes :

| Brique | Avant (0.47) | Après (0.48) |
|---|---|---|
| FM-1 branché (lecteur de dérive), 10 kHz | −26 dB | **−105 dB** |
| idem, 15 kHz | −14 dB | **−83 dB** |
| idem, 20 kHz | −4 dB, niveau −4,4 dB | −48 dB, niveau −2,3 dB |
| Enregistrement 48 kHz, 10 kHz | −26 dB | **−106 dB** |
| Radio en 48 kHz, 10 kHz | −22 dB | **−92 dB** |
| Radio, repliement (22,5 à 23,5 kHz) | −7 dB | −17 à −31 dB, seulement entre 20,6 et 21,6 kHz |
| Sortie et fichiers 16 bits, −80 dBFS | harmoniques −21 dB | dither : plus d'harmoniques |
| File de l'émulé après des coupures | grandit jusqu'à +40 ms, pour toute la session | redescend de 1 ms toutes les 10 s |

- Coût : 0,22 % d'un cœur d'ordinateur par flux stéréo (mesuré), quelques dixièmes de milliseconde de plus dans la
  file du FM-1 branché (les 15 trames dont la sinc a besoin).
- Rien ne change dans le format reçu du FM-1 ni dans le choix du pilote : le FM-1 envoie toujours son 44,1 kHz, lu
  par le pilote de l'app comme avant ; seul le calcul qui le recale sur l'horloge du téléphone a changé.
- Tests ajoutés : `recorder::tests::the_sinc_keeps_the_highs_clean_at_a_drifts_ratio` (moins de −70 dB à 10 kHz pour
  les trois rapports), `radio::tests::a_48_khz_stream_comes_out_at_44_1_khz_with_its_pitch`,
  `dsp::tests::dither_keeps_exact_samples_and_breaks_up_the_quiet_ones`.

## 9. Fait en 0.49 (29 novembre) : la latence

- **Piste 1** : sortie téléphone par AAudio à la fréquence du téléphone (`native/src/out.rs`), le FM-1 restant en
  44,1 kHz par l'AudioTrack. Pas de réglage : c'est la sortie téléphone. Si AAudio ne s'ouvre pas, l'AudioTrack joue.
- **FM-1 branché** : paquets USB de 2 ms, file apprise sous le réglage (`dsp::DriftReader::read_adaptive`).
- **Émulé** : file apprise sous le réglage (`engine.rs`, `EMU_LEARN`).
- Essai sur ordinateur (Chordism, 16 s, lecture par blocs de 96 trames comme une sortie AAudio, FM-1 simulé par
  paquets de 2 ms) :

| Réglage | File de l'émulé | File du FM-1 branché | Coupures |
|---|---|---|---|
| Normal (50 / 60 ms au plus) | 20 ms | 8,8 ms | 0 |
| Latence basse (20 / 25 ms au plus) | 20 ms | 9,8 ms | 0 |

- Ce n'est qu'un ordinateur : sur le téléphone, la file de l'émulé peut descendre plus bas en latence basse (plancher
  8 ms) ou rester plus haut si l'émulateur peine. La mesure du téléphone le dira.

## 10. Ce que pèse chaque fonction (0.50, 29 novembre)

Banc : `native/examples/function_cost.rs`. Chordism réellement démarré, lu comme la sortie du téléphone le lit (blocs de
96 trames), FM-1 simulé par paquets de 2 ms, le processus tenu à **deux cœurs** (`taskset -c 0,1`) pour ressembler à un
téléphone occupé ; 18 s par cas, une fonction à la fois, en latence normale puis basse. Commande :
`FM1_TEST_FWSC=… taskset -c 0,1 cargo run --release --example function_cost [-- low] [-- rep=3 only=texte nofx]`.

| Fonction (part d'un cœur du fil audio) | Normal | Basse | Retenu |
|---|---|---|---|
| Rien (mixeur, EQ, compteurs) | 0,6 | 0,6 | 0,6 (0,5 à 0,7 sur 5 mesures) |
| FM-1 branché (lecteur de dérive, sinc) | 0,9 | 0,9 | +0,3 |
| Limiteur coupé | 0,6 | 0,5 | ≈ +0,1 |
| 4 boucles qui jouent | 0,9 (0,8 à 0,9 sur 3 mesures) | 0,9 | +0,3 |
| Effet sur TOUT : filtre | 0,9 | 0,9 | +0,3 |
| Effet sur TOUT : grande réverbe | 2,0 | 2,4 | +1,4 à 1,8 |
| Effet sur TOUT : granulaire | 2,3 | 2,2 | +1,6 |
| Effet sur TOUT : pitch | 1,0 | 1,1 | +0,4 |
| Effet sur TOUT : « greyhole » | 3,7 | 3,4 | +2,8 à 3,1 |
| Effet sur l'émulé / sur le FM-1 (réverbe) | 2,4 / 2,8 | 2,2 / 2,5 | ≈ +1,6 |
| **Un effet sur chacune des 4 boucles** (le plus lourd) | 7,0 (6,5 à 7,3 sur 3 mesures) | 6,6 | **jusqu'à 7** |
| Enregistreur, le mix | 1,0 à 1,4 | 1,4 | +0,5 à +0,8 |
| Enregistreur, quatre fichiers | 1,6 à 2,0 | 1,9 | ≈ +0,5 à +0,8 au-dessus du reste |
| Radio web | 0,6 à 0,8 | 0,6 | ≈ +0,1 (voir la remarque) |
| Tout allumé | 3,5 | 3,6 | |

- **Retard ajouté au son lui-même** (une impulsion dans chaque effet, touché au milieu du pad) : **0 ms** pour les 27
  effets, sauf le filtre Moog à 0,4 ms. Le pitch (46 ms) et l'arrêt cassette (43 ms) ont leur réponse principale en
  retard, c'est l'effet voulu, pas un retard ajouté. Le limiteur n'a pas d'anticipation : 0 ms. Un effet « traité » reste
  dans le pas du son sec.
- **L'émulateur** prend 11 à 12 % d'un cœur à 240 MHz (≈ 0,048 % par MHz) quelle que soit la fonction : c'est
  `InterfaceChoices.COMPUTER_PER_MHZ`, l'échelle qui sert à passer des chiffres de l'ordinateur à ceux du téléphone.
- **Ce que le banc n'a pas pu dire** : l'effet d'une fonction sur la **file apprise** (le retard entre l'émulé et le
  FM-1). Le même cas donne 20,1, 20,1 puis 32,4 ms (base, normal), 40,4 / 24,4 / 20,0 ms (quatre boucles) : le bruit d'une
  mesure à l'autre dépasse tout effet visible, parce que deux cœurs se partagent le fil de l'émulateur, celui de la
  lecture et celui de l'enregistreur. En latence basse la file de l'émulé reste au plafond de 20 ms dans tous les cas : le
  banc ne descend pas plus bas. L'app n'invente donc pas de gain en ms par fonction : elle annonce le **plafond du mode** et
  la **charge**. Le gain réel viendra des rapports de Mesurer du téléphone, avant et après (TESTS-A-FAIRE, « Mon interface »).
- **Remarque sur la radio** : le banc pousse la radio depuis le fil de lecture (1152 trames d'un coup), ce que l'app ne
  fait pas (le décodeur a son fil) : un cas a donné 229 coupures, c'est un artefact du banc, pas de la radio.
- Un premier passage a été faussé par une compilation lancée en même temps (enregistreur 3,0 %, radio 50 ms) ; les cas
  concernés ont été refaits trois fois à machine calme (valeurs ci-dessus).
