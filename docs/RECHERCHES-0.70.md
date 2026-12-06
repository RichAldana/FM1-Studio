# Recherches du 5 décembre (0.70.5) : Bluetooth FM-1, audit du son, rack d'effets, LFO

Rien n'est codé ici, sauf les deux corrections du §6. Les chiffres viennent de la lecture du code (pas de mesure sur téléphone).

## 1. Le FM-1 en Bluetooth, comme contrôleur (clavier et faders)

**Ce qui marche déjà.** Depuis la 0.69.0, l'app ouvre n'importe quel appareil Bluetooth MIDI (Réglages › MIDI › Appareils MIDI). Ce qu'il envoie suit le même chemin que l'USB : apprentissage des contrôles, panneau de faders (`Faders.takeOut`), notes vers l'émulé. **Si le FM-1 apparaît comme un appareil Bluetooth MIDI, son clavier et ses faders pilotent déjà l'app.**

**Ce qui manque : le FM-1 lui-même ne parle pas Bluetooth** (à ma connaissance : il est USB). Trois voies :

| Voie | Ce que ça demande | Risque |
|---|---|---|
| Un adaptateur USB hôte vers Bluetooth MIDI (la catégorie des « WIDI Host » ; à vérifier avec le FM-1 : il doit être reconnu comme MIDI USB classique) | rien dans l'app | prix ; la latence Bluetooth (7 à 15 ms, un peu variable) |
| Un firmware FM-1 avec Bluetooth LE MIDI | seulement si la puce a une radio (**à vérifier**) ; côté app rien | dépend du matériel |
| Le PANEL MIDI (voyants, encodeurs) par Bluetooth | `PanelRemote` ne cherche son FM-1 que parmi les appareils USB : il faut le laisser dire « HELLO » sur n'importe quel appareil ouvert | le SysEx en Bluetooth est découpé (limite de taille de paquet) ; les voyants sont plus bavards |

**Proposition** : (1) tester d'abord clavier + faders par Bluetooth sans rien coder (si tu as l'adaptateur ou un contrôleur Bluetooth) ; (2) si ça te va, généraliser le PANEL MIDI à tout appareil MIDI ouvert (une demi-journée) ; (3) laisser la clock et le flashage en USB seulement.

## 2. Audit du son : d'où viennent les coupures quand tout tourne

### Ce que fait le code aujourd'hui

- **Un fil « fm1-machine »** fait l'émulation (et un second fil pour le cœur 1 si l'option bêta est active) ; il remplit une file (`sh.emu`).
- **Le fil de rappel d'AAudio fait tout le reste**, dans `read_mixed_rec` (native/src/engine.rs) : il vide la file de l'émulé ; lit et rééchantillonne le FM-1 branché ; fait jouer les boucles (`loops::process_split`) ; passe quatre égaliseurs et dix bandes ; fait tourner les effets des 7 pistes (`bank.process`) puis l'effet « TOUT » ; tire la radio ; applique le limiteur ; arrondit en 16 bits avec dither ; alimente l'enregistreur ; puis rééchantillonne de 44,1 à 48 kHz (`out.rs`).
- **Environ 25 `vec![…]` par bloc** (`emu`, `ext`, `extf`, `ef`, `xf`, `parts`, `eb`, `xb`, `lp`, `mix`, `lrec`, `rec`, `rd`…) : des allocations de mémoire dans le fil temps réel.
- **Des verrous partagés** : le verrou global `ENGINE` (`jni_api.rs::with`) est pris par le rappel **et** par chaque appel de l'écran (vumètres, charge, statut, écran du FM-1, voyants : plusieurs fois par seconde) ; `sh.emu` est tenu par l'émulation pendant qu'elle pousse un bloc ; `sh.ext`, `sh.eq` et le limiteur aussi. Seuls les effets sont bien faits (`try_lock` : un bloc sec plutôt qu'un bloc en retard).

### Pourquoi ça craque « quand tout est mélangé et chargé »

1. Le rappel d'AAudio a un budget très court (un bloc de 2 à 4 ms) et on lui donne tout le travail : une pointe (étirement de boucle, effet lourd, radio) suffit à le dépasser.
2. Les allocations et les verrous partagés sont les deux choses à ne jamais faire dans un fil audio : si l'écran tient `ENGINE` à ce moment-là, le rappel attend → coupure.
3. L'émulation (Shrub : deux cœurs), le rappel, l'enregistreur, l'écran et la radio se disputent les mêmes cœurs, sans règle.

### Scinder « production » et « mix/sortie »

**Principe** : un **fil de mixage** (priorité haute) fait aujourd'hui le travail du rappel et remplit **une file sans verrou** de 2 ou 3 blocs d'avance ; le **rappel d'AAudio ne fait plus que copier** (et rééchantillonner) : son coût devient constant et minuscule. Une pointe de calcul est absorbée par l'avance au lieu de couper.

| Étape | Gain attendu | Coût / risque |
|---|---|---|
| **A. Sans changer l'architecture** : supprimer les `vec!` (tampons préparés une fois) ; remplacer `with` dans le rappel par une prise sans attente (ou un instantané) ; faire lire l'écran sur des valeurs atomiques | enlève deux causes de pointes | faible ; une session |
| **B. Fil de mixage + file sans verrou** (la scission) | le plus gros : les pointes ne coupent plus tant que la moyenne tient | **+1 à 2 blocs de latence (3 à 12 ms)** ; refonte de `out.rs` et de `read_mixed_rec` ; deux sessions et des essais sur téléphone |
| **C. Placer les fils sur les cœurs** | l'émulation et le mixage ne se gênent plus | Android ne fournit pas de réglage officiel : `sched_setaffinity` marche sur beaucoup de téléphones mais peut être ignoré ; le moyen propre est la session ADPF (déjà dans `hint.rs`), à étendre au fil de mixage ; à essayer, résultat variable |
| **D. Mesurer d'abord** | dire quel morceau du rappel dépasse, et si c'est l'attente du verrou | peu : `perf::Laps` existe déjà ; il faut y ajouter « temps d'attente de `ENGINE` » et un histogramme des durées du rappel |

**Recommandation** : D puis A (rapide, sûr), puis B comme réglage de profil : « Jeu en direct » garde le chemin direct (latence minimale) ; « Studio » prend la file (aucune coupure). C en essai, à part.

## 3. Pistes à étudier, sans coder

### 3.1 Rack d'effets et fin de la barrière des 3 effets

- La barrière est **dans l'écran, pas dans le moteur** : `FxState.MAX_ACTIVE = 3` (FxPadView.kt) ; le moteur sait faire jouer 7 pistes. La protection automatique existe déjà : si le son charge (> 85 % du temps du rappel, ou l'émulation > 98 % pendant 2 s), le dernier effet ajouté est coupé.
- **Proposition** : remplacer le nombre par un **budget de charge** : chaque effet a un coût mesuré (la page « Mesurer » donne le pourcentage par effet) ; on additionne, et on refuse quand le budget (réglable, ou la marge réelle) est dépassé ; garder la coupure automatique comme filet. Option rapide : un réglage « 3 / 5 / 7 effets » (une demi-heure).
- **Un vrai rack** (plusieurs effets en série sur une piste, ordre au choix, contournement, un « effet actif » que le pad pilote, les autres gardant leurs réglages) : le moteur `fx.rs` a **un effet + une queue** par piste ; il faut une **liste d'instances par piste** et un traitement en chaîne. Pour l'écran : une page « Rack » avec, par piste, des cases d'effets à glisser. Effort : moteur moyen, écran important. Le coût de chaque case s'affiche (barre de budget).

### 3.2 Liste de pistes plus longue (glisser vers le bas, bouton « + »)

- Aujourd'hui : `SLOTS = 4` boucles et `TRACKS = 7` pistes d'effets sont des **constantes** utilisées dans des tableaux (loops.rs, fx.rs, dsp.rs). Les rendre dynamiques est la vraie tâche.
- **Étapes** : (1) passer à 8 boucles par la constante et rendre le mixeur défilant (le plus simple) ; (2) pistes dynamiques avec « + » : chaque piste ajoutée coûte un égaliseur, une instance d'effet et un rendu de boucle ; plafond lié au budget de charge.

### 3.3 Panneau de gestion des boucles

Une page tableau : une ligne par boucle (nom, source, durée, tempo d'origine, départ, mode de lecture, transposition, état du cache d'étirement, bouton Slicer), avec glisser pour réordonner, dupliquer, vider, et le « + ». Elle regroupe ce qui est aujourd'hui réparti entre le panneau Boucles, l'écran de passage et « Mes fichiers ». À dessiner avant de coder (la maquette suffit).

### 3.4 Panneau LFO (idée Elektron Digitakt)

D'après ce que je sais de la Digitakt (à vérifier) : 3 LFO par piste, formes (triangle, sinus, carré, dent de scie, exponentielle, rampe, aléatoire), modes (libre, redéclenché, maintenu, une fois), vitesse en multiples du tempo, profondeur, phase de départ, fondu, et une **destination** choisie dans la liste des paramètres.

Pour FM1 Mix :
- **Cibles faciles** (déjà des valeurs partagées dans `dsp.rs`) : volumes et balances, bandes d'égaliseur, master, transposition des boucles.
- **Cibles « effets »** : le X et le Y du pad, ou un paramètre d'effet précis.
- **Cible MIDI** (la plus utile pour toi) : un LFO qui envoie un **CC** au firmware émulé (comme un fader qui bouge tout seul) ou au FM-1 branché (même chemin que les accords).
- **Moteur** : un fil de contrôle à 500 Hz à 1 kHz écrit dans les valeurs partagées ; les LFO sont synchronisés à l'horloge (`fx.rs` la connaît déjà). Aucun calcul dans le fil audio.
- **Écran** : 3 ou 4 cartes (forme dessinée, vitesse, profondeur, cible) avec un oscilloscope de la valeur.
- Effort : moteur une session ; écran une à deux sessions.

### 3.5 Tempo des effets : appui long de 0,7 s pour un potard

Le potard existe : `FloatKnob`, déjà utilisé pour la transposition (appui long sur une boucle, LoopsView). Même geste sur la pastille TAP/BPM du pad d'effets (et celle des boucles) : appui court = tap ; appui long 0,7 s = potard 30 à 300 BPM (`Native.fxSetBpm`). Quand l'horloge vient du MIDI (la pastille affiche « MIDI »), le potard est grisé avec la raison. Une demi-session.

## 4. Priorités proposées

1. Mesurer le rappel (D) et enlever allocations et verrous (A).
2. Potard de tempo (3.5) et réglage 3 / 5 / 7 effets (3.1).
3. Panneau LFO avec cible MIDI (3.4).
4. Scission du mixage (B), puis pistes plus nombreuses (3.2) et gestion des boucles (3.3).
5. Rack complet (3.1), à part.

## 5. Bluetooth : à te demander

Le FM-1 a-t-il un Bluetooth, ou veux-tu passer par un adaptateur ? Cela décide de la voie du §1.

## 6. Corrigé dans cette version (0.70.5)

- **Delay ping-pong qui craque.** Le delay de Surge (sst-effects) donnait des salves de sauts (quelques échantillons de 30 à 130 fois le saut normal) quand le temps change d'un cran du pad, et avec une longue résonance. Je l'ai remplacé par un delay écrit pour l'app : deux lignes lues en interpolation cubique ; **changement de temps par fondu de 40 ms entre deux lectures** (plus d'épissure ni de glissando) ; échos qui se croisent ; filtre sombre et limiteur doux dans le retour ; filtre de composante continue. Un test (`the_ping_pong_delay_does_not_click`) mesure le saut d'un son continu, temps tenu, changé d'un coup et glissé. **Vérifié sur ordinateur, pas à l'oreille.**
- **CC reçus du FM-1 hors mode panneau.** Trois choix sous « Ce que fait le MIDI reçu » : laisser passer, retenir le volume (CC 7 et 39), retenir **tous** les CC (les notes passent). Le panneau de faders de l'app garde ses CC.

---

## Mise à jour 0.70.6 (réponses de Richard)

### Simulation : mix dans le callback ou thread de mix séparé
**C'est un modèle, pas une mesure** : tes journaux ne montrent que ~6,5 % de charge du fil audio en usage léger, rien en charge lourde. Modèle : bloc de 256 images (5,3 ms), coût lognormal autour de la charge, micro-blocages rares (verrou ENGINE partagé avec l'interface, allocations) ; mode « direct » = 2 blocs de marge ; mode « séparé » = anneau de k blocs, avec moitié moins de blocages.

| Charge | Direct (xruns/min) | Séparé k=2 / 3 / 4 |
|---|---|---|
| 10–70 % | 0 | 0 |
| 90 % + blocages fréquents | 1,3 | 0,2 / 0 / 0 |
| 110 % | ~600 | ~1100 / ~770 / ~590 |

Latence ajoutée par la scission : +10,7 ms (k=2), +16 ms (k=3), +21 ms (k=4).

**Conclusion** : le vrai gain est étroit. Il n'existe que près de 90 % de charge avec des blocages ponctuels. Au-delà de 100 %, un seul cœur ne suffit pas, la scission n'y change rien (elle empire à k=2) et il faut alléger (limite d'effets, filet de sécurité). Un profil « Studio » à +16 ms ne se justifie donc pas encore. **Étape A, sans coût de latence** : supprimer les ~25 `vec![]` par bloc et ne plus tenir le verrou ENGINE pendant le mix. Elle retire la cause des blocages et rapproche le direct du séparé. À mesurer sur ton téléphone avant de décider d'un profil.

### Effets
La barrière de 3 effets devient une option dans « Ma session › Effets » : 3 / 5 / 7 (7 = sans limite, par défaut). Le filet de sécurité (coupe le dernier effet si charge > 85 % ou émulation > 98 % pendant 2 s) reste actif par défaut, désactivable.

### LFO
Les LFO modulent **les paramètres de l'appli**, pas des CC MIDI : X/Y et paramètres des effets, volume et transposition des boucles, EQ, mixeur. Plusieurs LFO (forme, vitesse synchronisée au BPM, profondeur, cible) ; chaque cible est un potard de l'appli avec son pickup, la modulation se superpose à la valeur de base.

### Bluetooth
Le FM-1 a son propre Bluetooth (BLE MIDI). L'appli ouvre déjà les appareils BLE MIDI (0.69.0). Reste à généraliser PanelRemote (HELLO PANEL MIDI/SysEx) à tout appareil MIDI ouvert, BLE compris, pour piloter clavier et faders sans câble : ~une demi-journée, à tester avec ton FM-1 en BLE.

### CC hors panneau
Deux choix : tout laisser passer, ou retenir les CC. En mode panneau, le profil du panneau prend la main.


## Mise à jour 0.72.0 : étape A faite

- `engine.rs` : `Scratch` garde les 14 tampons du mixeur (émulé, FM-1, boucles, pistes, radio, mix, enregistrement) d'un bloc à l'autre ; `fit()` les remet à zéro sans réallouer. Plus aucun `vec!` par bloc hors enregistrement (l'enregistreur reçoit encore une copie par bloc, car son fil d'écriture la possède).
- `jni_api.rs` : `ENGINE` passe de `Mutex` à `RwLock`. Les appels de l'écran (`with`) et le rappel audio (`with_now`, `try_read`) lisent en parallèle ; `start`/`stop` écrivent. Le rappel ne bloque jamais : bloc de silence pendant un démarrage ou un arrêt.
- `radio.rs` : `pull_into` remplit le tampon gardé.
- Restent, hors bloc courant : `fx.rs::new_slot` alloue au changement d'effet (rare, à l'événement), le verrou `INTERNAL_BEAT` des pistes (court, peu disputé).
- Mesure à faire sur téléphone (TESTS-A-FAIRE 0.72.0) avant de décider de l'étape B.
