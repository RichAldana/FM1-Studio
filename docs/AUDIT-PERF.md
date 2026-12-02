# Audit des performances de l'émulateur (2 décembre 2026)

But : savoir où des gains sont possibles pour les firmwares lourds (Shrub V1.33 : 120 MHz tient sur un Pixel 8a,
240 MHz demanderait ~2,2× le cœur le plus rapide). Rien n'est codé ici : lecture du code et de l'historique.

## 1. Ce qu'on fait tourner

- Le moteur est **fm1-emu** (Joakim Eriksson, MIT), tiré au commit `7042b51` (22 novembre) par les workflows — passé à `364138f` (1er décembre) en 0.64.0.
  Harbor (markterm, l'autre app Android) tourne sur le **même moteur** : markterm y a contribué (PLAN.md §5.33).
  Les deux apps doivent donc avoir à peu près la même vitesse ; l'écart viendrait de l'hôte (boucle, fils, réglages).
- Le moteur a déjà eu trois passes de vitesse sérieuses (PLAN.md §5.9, §5.20, §5.34), une revue en quatre zones
  (§5.28) et un JIT AArch64 natif avec chaînage des blocs, registres invités dans des registres hôte, sauts de
  l'attente du firmware (`skip_idle`), boucles de scrutation sautées au cycle (§5.31), cœur 1 « en étirements » (§5.33).
  Il n'y a pas de gros gain évident oublié : ce qui reste, l'auteur l'a listé lui-même.
- Depuis notre commit, l'amont a 7 commits dans le cœur, dont un qui touche la vitesse : `f5dc1d9` (23 nov.)
  « une paire dont la tête est une opération 64 bits est collée ou permutée comme les autres » : ces paires
  passaient par le chemin lent (PLAN.md §5.34 les citait). Gain seulement pour les firmwares qui en font beaucoup.
- La PR de dispatch (osleg, `bbf2bbd`, lecture directe du compteur TIMER4, moins de frais de scrutation du cœur 1)
  est **déjà dans notre commit**.

## 2. Où part le temps (profil de l'amont, §5.34, Mac, JIT actif, 240 MHz)

| Part | Felucca / X0X / Melodee |
|---|---|
| Code généré par le JIT | 30–42 % |
| Boucle Rust (dispatch, chemin lent, sonde du cœur 1) | 22–40 % |
| Helpers du JIT | 5–12 % |
| Périphériques (lectures/écritures, interruptions) | 16–36 % |

Shrub n'a jamais été profilé (il n'est pas dans le catalogue de fm1-emu : propriétaire, binaire seul).

## 3. Pistes, de la moins risquée à la plus risquée

| # | Piste | Où | Gain espéré | Risque | Travail |
|---|---|---|---|---|---|
| A | **Profil dans l'app** : activer `Cpu::profile` (option, au démarrage de la machine) et lire les compteurs publics de fm1-core : part d'instructions en code compilé (`jit_insns`/`insn_count`), instructions par entrée dans le JIT (`jit_entries`), helpers les plus appelés (`jit_helpers`), classes du chemin lent (`slow_hist`, `route_hist`), décodages (`decodes`), pour chaque cœur | notre code seulement | 0 (c'est la mesure) | nul (désactivé par défaut) | petit |
| B | Réglages de compilation : `codegen-units = 1` (et garder `lto`) dans `native/Cargo.toml` | notre code | 0–5 % sur la partie Rust (pas sur le code généré) | nul (même code, autre optimisation) | minime |
| C | Passer fm1-emu au dernier commit (`f5dc1d9` et suivants) | workflows (le commit tiré) | 0–5 %, selon que Shrub fait des opérations 64 bits en paire | faible (l'amont vérifie tout le catalogue bit à bit) ; à refaire : nos 98 tests + écoute | petit |
| D | PGO (optimisation guidée par profil) de la bibliothèque native | build | 5–15 % sur la partie Rust | faible pour le son ; build CI plus compliqué | moyen |
| E | Ce que l'amont a laissé (§5.34) : drapeaux lus par `+ c` compilés (`flags_live`), if-else imbriqués compilés, têtes de paire route 41 (qasl/cls/brev), constantes de chargement dans des registres libres | fm1-emu | 1–5 % chacune, **seulement si** le profil A montre que Shrub passe par là | moyen : doit rester bit à bit identique | moyen à gros chacune |
| F | Cache de registres gardé d'un bloc à l'autre (aujourd'hui vidé à chaque chaînage) : « le plus gros reste dans le code généré » selon l'auteur | fm1-emu (JIT AArch64) | 5–15 % sur la part code généré | élevé | gros |
| G | Cœur 1 : morceaux de 256 instructions quand il est occupé (Shrub : 33–39 % du temps) → moins d'entrées/sorties du JIT | fm1-emu (`run_cpu1_in`) | 2–8 % si les frais par appel pèsent | élevé : change les points où les interruptions sont regardées → son peut-être différent | moyen |
| H | Second fil pour le cœur 1 | fm1-emu | ≤ 1,5× en théorie, bien moins en pratique | très élevé | très gros — non retenu |

Toutes les pistes dans fm1-emu (E, F, G) se feraient **avec l'amont** : proposées en PR à fm1-emu (licence MIT),
vérifiées par ses outils (`tools/bench_ab.sh`, contrôle du catalogue bit à bit). Les porter seulement chez nous
obligerait à appliquer des correctifs dans les workflows (le sous-module n'est pas poussé par GitHub Desktop) et
à les maintenir à chaque mise à jour.

## 4. Ce que ça peut donner au total

- Sans toucher fm1-emu (B, C, D) : de l'ordre de 5 à 20 %.
- Avec E et F réussies : encore 10 à 25 % de plus, au mieux.
- Au total, réaliste : 1,15 à 1,4× → Shrub de ~120 MHz vers ~140–170 MHz sur le Pixel 8a. 240 MHz reste hors de portée.

## 5. Ce qu'il faut pour décider

1. Les rapports 0.63.1 (vitesse, attente sautée, son du firmware non rempli) à 120 / 150 / 180 MHz, avec et sans ADPF.
2. Le profil A sur Shrub : il dit si Shrub est surtout du calcul déjà compilé (alors peu à gagner) ou s'il passe
   par le chemin lent, les helpers ou les périphériques (alors E/G peuvent payer).
3. Optionnel : pouvoir faire tourner Shrub ici (bac à sable x86-64) pour mesurer avant/après. Shrub est propriétaire :
   l'utiliser seulement pour tester, sans le copier dans le dépôt, est une question de licence → décision humaine.

## 6. Trouvé en passant (hors performances)

- L'amont a une image de l'écran de chaque firmware (`web/shots/<id>.webp`, 358, faites par l'émulateur, mises à
  jour chaque jour). Ça répond à la question des miniatures du catalogue — mais ce sont des captures d'écrans de
  firmwares de tiers : droit de les afficher → décision humaine (demander à Joakim Eriksson et/ou aux auteurs).
- Le catalogue de fm1-emu n'a **aucune notation** (champs : id, name, version, author, license, about, repo,
  package, hub, minMhz…). La note ne pourrait venir que du Hub.

## 7. Shrub mesuré dans le bac à sable (2 décembre, PC x86-64 à 2 cœurs, fm1-live --bench, JIT actif)

Fichier fourni par Richard pour ces tests seulement (gardé hors du dépôt). Chiffres d'un PC, pas du téléphone :
utiles pour comparer, pas comme valeurs absolues. Bruit de mesure ici : ±10 %.

| | 120 MHz | 240 MHz |
|---|---|---|
| Vitesse (7042b51) | 0,59–0,65× | 0,44–0,47× |
| Vitesse (364138f, dernier fm1-emu) | 0,69–0,72× | 0,51–0,52× |
| Son du firmware non rempli | 0 | 0 |
| Attente sautée (cœur 0) | 25 % | 54 % |
| Instructions du cœur 1 / seconde émulée | 120 M (= 100 % des cycles) | 236 M (= 100 %) |

- **Dernier fm1-emu : +10 à +15 % sur Shrub, son identique au bit près** (fichiers audio comparés à 120 et 240 MHz).
- **`codegen-units = 1`** : pas de différence mesurable ici (dans le bruit), son identique. Gardé : sans risque ; à
  confirmer sur le téléphone.
- **Le cœur 1 de Shrub ne s'arrête jamais.** Il tourne en boucle à 0x01c00f56–0x01c00fda : il attend un message du
  cœur 0 dans la mémoire partagée (0x01c7f800), et en attendant parcourt la flash mot à mot en additionnant
  (r13 += [r14++]) avec une petite pause de 8 tours, et compte ses tours dans la mémoire partagée ([r4+68..80]).
  Comme ses registres changent à chaque tour, le détecteur de boucles d'attente de fm1-emu ne la reconnaît pas
  (« 0 found a loop »). C'est **57 % (120 MHz) à 68 % (240 MHz) des instructions** émulées, sans rôle dans le son.
  Sur le téléphone, c'est les 33–39 % « cœur 1 » du rapport.
- Le cœur 1 entre dans le code compilé **35 millions de fois en 3 s, 9,4 instructions par entrée** : la boucle est
  courte et ressort sans cesse ; c'est surtout ce va-et-vient qui coûte.
- Cœur 0 (le son) : 84 % en code compilé, chemin lent 0,2 % (presque tout `sreg_mov_craw`). Helper le plus appelé :
  `Raw21` (paires 64 bits) — ce que le dernier fm1-emu colle désormais, d'où le gain.

### Ce que ça ouvre
- Le plus gros gain possible pour Shrub est **le cœur 1 en attente** : s'il ne coûtait presque rien, Shrub irait
  jusqu'à ~1,5× plus vite (autant que le second fil, sans fil). Deux façons :
  1. **Générique (fm1-emu)** : que le code compilé du cœur 1 boucle plus longtemps avant de ressortir (moins
     d'entrées). Gain partiel, son identique possible. À proposer à Joakim Eriksson avec ces mesures.
  2. **Sauter l'attente** : pas sans changer ce que le firmware voit (ses compteurs de tours en mémoire partagée,
     peut-être son indicateur de charge) → son non garanti identique. Non recommandé.

## 8. Rapports du téléphone (0.65.0, Pixel 8a, Shrub, son très chargé) et profil du moteur sur PC (2 déc.)
- Téléphone, option « Cœur 1 accéléré » coupée : 120 MHz 0,42×, 160 MHz 0,35×, 200 MHz 0,28×. Activée : 0,24× (le fil a quitté le
  gros cœur : mesure invalide), 0,38×, 0,31× (≈ +10 %, dans le bruit). Vitesse × MHz ≈ constante (50–56) : à ce jeu, Shrub
  demande ~2,4× le cœur le plus rapide à 120 MHz ; il lui faudrait environ 50 MHz pour tenir. Richard confirme : « ça ne passe pas
  à 120 MHz, ressenti ×0,4 ; cela dépend du son joué, pas du firmware ».
- Cœur 0 et cœur 1 font chacun ~120 M instructions par seconde émulée et se partagent le temps 47/53 % : plus de gaspillage propre au
  cœur 1 sur le téléphone (36–62 instructions par entrée, contre 9 sur PC).
- Profil du PC (perf, Shrub 120 MHz, x86-64) : le code compilé ne prend que 23 % du temps ; 72 % sont dans la boucle Rust du moteur :
  `run_stretch` 21 %, `exec_rare` 8+3 %, `h_op` 7+3 %, `run_cpu1_in` 6,5 %, `run_blocks` 4 %, `block_at` 3,4 %, `memcmp` 2,9 % (la sonde
  du cœur 1 qui compare les registres). Le cœur 1 de Shrub ne fait aucun appel d'aide (`helpers: {}`) : ses lectures ne sont pas en cause.
  Le cœur 0 fait 21 M appels `Raw21` (paires 64 bits) pour 324 M instructions (6,5 %), 4 M `LdPair`, 0,9 M `StPair`.
- Boucle du cœur 1 (0x01c00f56–0x01c00fda) : attend un message dans la mémoire partagée (0x01c7f800) ; sans message, additionne la flash
  mot à mot (r13 += [r14++]), puis une petite pause de 8 tours. `csync` y est un `Nop` pour le JIT.
- Limite : ce profil est x86-64. Sur le téléphone (arm64) la répartition peut différer ; on ne l'a pas mesurée.
