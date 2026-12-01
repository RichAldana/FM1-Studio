# Audit des sorties audio (30 novembre 2026, FM1 Mix 0.57.1)

Déclencheur : la radio sonne très mal quand elle est écoutée par le FM-1 branché. Ce qui suit dit ce qui a été
regardé dans le code de l'App, ce qui a été mesuré sur ordinateur, ce qui a été corrigé (0.57.2) et ce qui ne peut
pas se savoir sans essai sur le téléphone et le FM-1.

## 1. Les sorties, une par une

| # | Sortie | Chemin | Fréquence | État |
|---|---|---|---|---|
| 1 | Téléphone (haut-parleur, casque, Bluetooth, USB-C autre que le FM-1) | AAudio, rappel, moteur natif `out.rs` | celle du téléphone (48 kHz), rééchantillonnage sinc fenêtrée dans l'App | **déjà corrigé en 0.49** |
| 2 | Téléphone, **repli** si AAudio refuse de s'ouvrir | `AudioTrack` 44,1 kHz, écriture bloquante | 44,1 kHz : Android rééchantillonne à sa façon | pas corrigé (cas rare) ; même amélioration que le 3 faite en 0.57.2 |
| 3 | **FM-1 branché** (USB) | `AudioTrack` 44,1 kHz, écriture bloquante, blocs de 256 trames | 44,1 kHz (le FM-1 n'en prend pas d'autre) | **corrigé en partie en 0.57.2** (voir §3) |
| 4 | **Aperçu du Découpeur** | `AudioTrack` à part (`SlicerActivity`), flottant, hors du moteur | **celle du fichier** ; Android choisit la sortie (le FM-1 s'il est branché) | **pas corrigé** : pas de limiteur, pas de volume général, rééchantillonné par Android si le fichier n'est pas en 44,1 kHz |
| 5 | Radio, boucles, effets, aperçus des boucles, métronome | dans le moteur, puis sortie 1 ou 3 | 44,1 kHz | rien à signaler sur la partie moteur (§2) |

## 2. La radio, de la source à la sortie

Maillons regardés : flux HTTP, découpage en trames (`StreamFrames`), décodeur du téléphone (MediaCodec), file native
(`radio.rs`), rééchantillonnage (sinc fenêtrée, test « 48 kHz → 44,1 kHz garde la hauteur et le niveau »), mixage
avec le reste, limiteur, arrondi 16 bits avec dither, sortie.

- La file garde jusqu'à 1,5 s d'avance ; l'amorçage attend 0,3 s : une coupure du réseau de moins de 0,3 s ne s'entend
  pas, et rien ne montre un manque chronique.
- **Limiteur** (attaque instantanée, retour en 100 ms) : essai sur un morceau très fort (kick, basse, bruit, crêtes à
  0 dBFS) : il agit 10 % du temps, au plus −1 dB, et l'écart avec le son propre est à **−37 dB** : inaudible. À
  75 % du volume de la radio, il ne fait rien. **Le limiteur n'est pas la cause** pour la radio seule.
- Avec la radio **et** un émulé fort **et** des boucles, la somme dépasse plus facilement ; le limiteur agit plus, et
  le mélange est sans marge de tête pour le FM-1 (voir §4).

Je n'ai pas trouvé dans le code de l'App de défaut qui expliquerait à lui seul « très mal ».

## 3. La sortie vers le FM-1 (AudioTrack), ce qui a été trouvé et corrigé

Écart avec la sortie du téléphone, qui s'adapte :
- La sortie du téléphone grossit son tampon d'un bloc à chaque coupure (jusqu'à 8). Celle du FM-1 restait à **deux
  blocs (11,6 ms)** quoi qu'il arrive : un retard de 6 ms du fil audio (décodeur de la radio, réseau, ramasse-miettes)
  suffisait à vider l'`AudioTrack`, donc à couper le son vers le FM-1. Une musique continue comme la radio rend la
  moindre coupure audible, plus qu'un son de synthé.
- Le fil de sortie n'avait que la priorité Java maximale, pas la priorité « audio » du système.
- Rien n'affichait les coupures de cette sortie.

Fait en 0.57.2 : priorité audio du système pour le fil ; tampon de 2 blocs au départ, **un bloc de plus à chaque
coupure** (jusqu'à 8, sans redescendre) ; Mesurer affiche `AudioTrack 44,1 kHz (N trames, N coupures)`.
Coût : de la latence **seulement si ça coupait** (+5,8 ms par coupure). Non vérifié sur téléphone.

## 4. Ce qui ne peut pas se voir d'ici

- **Le dernier maillon est dans le FM-1** (le firmware de base `fm1-base`, dont je n'ai pas le code) : il reçoit le
  flux USB dans un anneau de 256 trames, le mélange avec son propre son **au niveau de MASTER** (réglage « USB AUDIO
  IN »), puis le convertit. Quatre suspects, que je ne peux ni confirmer ni écarter :
  1. **saturation du mélange** : la radio arrive à pleine échelle, sans marge pour le son du FM-1 qui s'y ajoute ;
  2. **le niveau suit MASTER** (le même fait que le bug (b) du `TODO.md`) : à MASTER bas, la radio est atténuée puis
     remontée, avec un son plus pauvre ;
  3. **dérive d'horloge** entre le téléphone et le FM-1 : un anneau à 256 trames qui se vide ou déborde de temps en
     temps fait un clic, très audible sur une musique continue ;
  4. un filtrage ou un abaissement de la fréquence dans le chemin du FM-1.
- **Les trois suspects 1, 2 et 3 se départagent par les essais du §5.**

## 5. Essais à faire (dans l'ordre, 10 minutes)

1. **La radio sur le téléphone seul** (sortie Téléphone, casque ou haut-parleur) : propre ? Si oui, le défaut est sur
   le chemin du FM-1.
2. **Enregistre la source « Radio »** (Enregistreur › Sources › Radio) et écoute le fichier : s'il est propre, la
   radio dans l'App est saine ; si lui est mauvais, le défaut est en amont (flux, décodeur).
3. **Radio à 50 %, vers le FM-1** : si c'est nettement mieux, c'est la saturation (suspect 1) ; je propose alors un
   réglage « Niveau vers le FM-1 » dans l'App (par exemple −6 dB) et une marge de tête.
4. **Change MASTER sur le FM-1** pendant la radio : si la qualité suit le potard, c'est le suspect 2 (piste 1 du bug
   (b) : « USB AUDIO IN fixe » dans le firmware LOOM-8).
5. **Mesurer pendant la radio, vers le FM-1** (Réglages › Machine › Mesurer) : lis la ligne « sortie ».
   Beaucoup de coupures : le tampon corrigé en 0.57.2 doit les faire baisser ; zéro coupure et son mauvais :
   le défaut est dans le FM-1 (suspects 3 ou 4).

Dis-moi les résultats : chaque réponse oriente la suite.

## 6. Pistes, pas faites

| Piste | Quoi | Coût |
|---|---|---|
| A | Aperçu du Découpeur à travers le moteur (limiteur, volume, 44,1 kHz propre) | moyen |
| B | « Niveau vers le FM-1 » (marge de tête, −6 dB par défaut ?) | petit |
| C | Sortie vers le FM-1 par AAudio en callback, comme le téléphone, à 44,1 kHz | moyen, risque : l'USB n'est pas toujours en MMAP |
| D | Firmware LOOM-8 : « USB AUDIO IN fixe » (le même que le bug (b)) | demande le zip du firmware + patch |
