# Lot D · Transposer les boucles et suivre le tempo (time-stretch)

Note de faisabilité et technique, 28 novembre 2026 (FM1 Mix 0.45). **Décidé le 29 novembre : la D2 seule, faite en 0.46** ; la D1 reste une idée en suspens, la D3 une option.

## 1. Ce que demande le lot

Deux lignes du `TODO.md` (section C, Boucles) :

- **Transposer une boucle** en demi-tons, avec des centièmes pour accorder finement, par boucle. Deux façons possibles :
  - **comme une platine** : la vitesse et la hauteur changent ensemble ;
  - **en gardant la durée** : la hauteur change, le tempo ne bouge pas.
- **Suivre le tempo en étirant la boucle** (time-stretch) : la durée change, la hauteur ne bouge pas. C'est une option à
  part de l'appairage, qui ne fait que lancer la boucle au bon moment.

Les deux dernières demandes (transposer en gardant la durée, étirer en gardant la hauteur) sont le même problème
technique : la *modification de l'échelle de temps*. Un même moteur fait les deux.

## 2. Ce qui existe dans le code

- `native/src/loops.rs` : 4 boucles de 30 s au plus, gardées en mémoire en 44,1 kHz stéréo 16 bits (5,3 Mo pour 30 s).
  Le son est rééchantillonné une seule fois au chargement (sinc fenêtré, hors du fil audio).
- La lecture avance **d'un échantillon entier par échantillon** (`pos += step`, avec `step` à +1 ou -1). Il n'y a pas
  de lecture à vitesse fractionnaire. C'est ce qui rend la lecture presque gratuite pour le processeur.
- Elle couvre les modes endroit, envers, ping-pong, aléatoire et glitch (tranches), l'enveloppe ADSR, le volume et le
  pano, le départ calé sur l'horloge et l'arrêt à la mesure.
- Il n'y a **aucun suivi du tempo** : une boucle part au bon moment, puis joue à sa vitesse d'origine.
- L'effet **Pitch** du pad (`faust.pitch`, ±12 demi-tons) existe déjà, piste par piste. C'est un décaleur de hauteur en
  temps réel, de type ligne à retard : léger, mais il « grésille » sur les sons tenus et ne règle pas le tempo.
- La page **Mesurer** a déjà une ligne « boucles » (`perf::LOOPS`) : le coût de ce qu'on ajoutera se mesurera sur le
  téléphone, sans outil nouveau.

## 3. Transposer comme une platine (vitesse et hauteur liées)

**Principe** : on lit la boucle plus vite ou plus lentement. Un pas de `2^(demi-tons/12)` donne la hauteur voulue.

**Ce qu'il faut changer** :

- la position de lecture passe d'un entier à un nombre à virgule ;
- on lit entre deux échantillons avec une interpolation à 4 points (Hermite), assez propre jusqu'à ±12 demi-tons ;
- la fin de passage, l'envers, le ping-pong et les tranches de l'aléatoire et du glitch sont recalculés avec ce pas.

**Coût processeur** : négligeable, quelques multiplications par échantillon et par boucle.

**La conséquence** : une boucle transposée de +2 demi-tons dure 11 % de moins et ne tombe plus juste sur l'horloge.
Deux réglages pour garder le calage :

- relancer la boucle à chaque mesure, ou à chaque pas d'horloge choisi : la fin se coupe, ou il reste un silence ;
- ou ne pas caler, et s'en servir comme effet.

**Faisabilité** : sûre. Tout se teste sur ordinateur (`cargo test`). C'est un petit chantier, une version.

## 4. Garder la durée, ou étirer au tempo (time-stretch)

### 4.1 Les familles d'algorithmes

| Famille | Comment | Bon pour | Défaut | Processeur |
|---|---|---|---|---|
| Granulaire / WSOLA (domaine temporel) | on recolle de petits grains qui se chevauchent | voix, instruments seuls, rythmes simples | échos ou doublements sur les sons riches ; attaques un peu molles | faible |
| Vocodeur de phase (FFT) | on modifie le spectre fenêtre par fenêtre | nappes, accords, sons tenus | son « phasé » ou métallique, attaques étalées si rien ne les protège | moyen |
| Hybride (vocodeur + protection des attaques) | le vocodeur, qui garde les attaques intactes | la plupart des boucles, batteries comprises | plus de code | moyen à fort |

Pour des boucles de groovebox, souvent rythmiques, l'hybride est le seul qui garde des batteries propres.

### 4.2 Bibliothèques possibles (à faire confirmer par un humain pour la licence)

| Bibliothèque | Licence (de mémoire, à vérifier) | Avis |
|---|---|---|
| **Signalsmith Stretch** | MIT | C++ en un seul fichier d'en-tête, pensé pour le temps réel, hauteur et durée, bonne qualité. **Mon choix.** Il se compile comme nos effets C++ (`native/fx`, `cc`). |
| Rubber Band | GPL-2.0-or-later, ou licence commerciale | la référence en qualité ; utilisable sous GPL-3.0 si « or later » se confirme ; moteur R3 lourd |
| SoundTouch | LGPL-2.1 | léger (WSOLA), qualité moyenne sur les sons riches |

Toutes les licences ci-dessus sont à confirmer par un humain avant d'en ajouter une au projet, comme d'habitude.

### 4.2 bis Signalsmith Stretch, regardé de près (28 novembre)

- **Licence** : `LICENSE.txt` de Signalsmith Stretch et de sa dépendance Signalsmith Linear (0.6.6, ses FFT) : **MIT**
  toutes les deux (lu dans les dépôts). Le MIT se met dans un projet GPL-3.0 en gardant la notice : une ligne de plus
  dans l'écran des licences. Selon notre règle, à faire confirmer par un humain.
- **Forme** : C++11, en en-têtes seulement, sans autre dépendance. Elle se compile comme nos effets C++ (`cc`), et
  aussi pour ARM64 (essai de compilation pour aarch64 sans erreur).
- **API** : `presetDefault` / `presetCheaper`, `setTransposeSemitones` (avec centièmes), une durée de sortie différente
  de celle d'entrée pour étirer ; `seek` / `flush` pour un son de longueur fixe, exactement ce que fait le mode rendu.
- **Banc d'essai** (ordinateur du cloud, Xeon 2,1 GHz, 1 cœur, -O3) : une boucle de 30 s stéréo (grosse caisse, charley,
  accord tenu) :

| Cas | Durée obtenue | Temps de calcul |
|---|---|---|
| étirée 0,75× | 22,5 s | 0,27 s |
| étirée 1,25× | 37,5 s | 0,40 s |
| étirée 1,5× | 45,0 s | 0,57 s |
| +3 demi-tons, même durée | 30,0 s | 0,40 s |
| −12 demi-tons, même durée | 30,0 s | 0,43 s |
| 1,25×, préréglage « moins cher » | 37,5 s | 0,36 s |

  Les durées tombent juste à l'échantillon près, et il n'y a pas de saturation. Le calcul prend environ 1 % du temps
  réel du son. Un téléphone sera plus lent : c'est à mesurer, mais le rendu d'une boucle de 30 s devrait rester de
  l'ordre de la seconde. Le temps réel (D3) semble lui aussi à portée, à confirmer sur le téléphone avec l'émulateur
  qui tourne.
- **Limite annoncée par l'auteur** : l'étirement sonne le mieux **entre 0,75× et 1,5×**. Une boucle à 120 BPM suit donc
  bien de 80 à 160 BPM. La transposition va bien au-delà (plusieurs octaves).
- Je n'ai pas encore écouté le résultat : la qualité se jugera sur ton téléphone avec tes boucles.

### 4.3 Où faire le calcul : hors du fil audio d'abord

- **Mode « rendu »** (proposé en premier) : quand on change la hauteur ou le tempo d'origine, l'app calcule une seule
  fois la version étirée ou transposée, hors du fil audio, comme le rééchantillonnage d'aujourd'hui. La boucle lit
  ensuite ce tampon comme maintenant.
  - Avantages : aucun coût pendant le jeu (le fil audio et l'émulateur ne sont pas touchés) et la meilleure qualité
    possible. L'envers, le ping-pong, les tranches et l'ADSR marchent sans rien changer.
  - Défaut : un petit temps de calcul à chaque changement, avec « Calcul… » sur la boucle. Il est à mesurer sur ton
    téléphone, je n'ai pas de chiffre. Pendant ce temps, la boucle continue avec l'ancienne version.
  - Mémoire : on borne le rapport entre 0,5× et 2×. Une boucle ralentie de moitié dure 60 s, soit 10,6 Mo. Pour 4
    boucles, cela reste raisonnable.
- **Mode « temps réel »** (seulement si le rendu ne suffit pas) : le calcul se fait en continu dans le fil audio, pour
  un tempo qui bouge sans arrêt (accélérations à la main, horloge qui dérive). Il coûte du processeur pour chaque
  boucle qui joue, en plus de l'émulateur. Le test de faisabilité et les profils de session en tiendraient compte.

### 4.4 Suivre le tempo

- Chaque boucle a besoin d'un **tempo d'origine**. Il se déduit de sa longueur et de son nombre de mesures : l'écran
  Passage donne déjà la longueur en mesures, et `BPM = 240 × mesures / secondes`. On peut aussi le taper à la main.
- Le rapport d'étirement est `tempo de l'horloge / tempo d'origine`.
- L'horloge MIDI tremble un peu. On lisse donc le tempo lu et on ne recalcule le rendu que si l'écart dépasse un seuil,
  par exemple 0,5 BPM. Sinon, il resterait un calage fin au départ de chaque passage, comme aujourd'hui.

## 5. Interface proposée

Dans les réglages de chaque boucle :

- **Hauteur** : −12 à +12 demi-tons, et ±50 centièmes ;
- **Comment** : « comme une platine » ou « garder la durée » ;
- **Suivre le tempo** : non, ou « étirer », avec le tempo d'origine (auto ou tapé) ;
- un repère sur la rangée de la boucle (par exemple `+3` ou `≈120`) pour voir d'un coup d'œil qu'elle est transposée
  ou étirée.

Plus tard : transposer en jouant (une note du clavier en PANEL MIDI) et l'enregistrement dans le motion.

## 6. Découpage proposé

| Version | Contenu | Modèle | Taille | Risque |
|---|---|---|---|---|
| **D1** | platine : lecture à vitesse fractionnaire, hauteur et centièmes, calage à la mesure en option, tests | Sonnet suffit | petit | faible |
| **D2** | moteur d'étirement en mode rendu (Signalsmith, après accord sur la licence) : « garder la durée » et « suivre le tempo », tempo d'origine | Opus | moyen à gros | moyen (qualité sur les batteries, temps de calcul) |
| D3 (option) | temps réel pour un tempo qui bouge en continu | Opus | gros | processeur, à mesurer avant |

## 7. Risques et inconnues

- **Qualité à l'oreille** : seul un essai sur le téléphone avec tes boucles dira si les batteries restent propres.
  J'ajouterai un test qui vérifie la durée et la hauteur produites, mais pas le « goût ».
- **Temps de calcul du rendu** sur ton téléphone : inconnu. Il se mesure dès la D2, et une barre d'avancement
  s'affiche si c'est long.
- **Licence** de la bibliothèque : à faire confirmer par un humain avant la D2.
- **Charge en temps réel** (D3 seulement) : elle s'ajoute à l'émulateur. À mesurer avec « Mesurer » avant de la
  proposer.

## 8. Ce que j'attends de toi pour lancer

1. D1 seule d'abord, ou D1 et D2 d'un coup ?
2. Le mode par défaut d'une transposition : platine ou garder la durée ?
3. Signalsmith Stretch retenu (MIT vérifié dans les dépôts), sous réserve de confirmation par un humain.
