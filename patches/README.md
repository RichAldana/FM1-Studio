# Correctifs de FM1 Mix sur fm1-emu

fm1-emu (Joakim Eriksson, licence MIT) est tiré par les workflows au commit indiqué dans `build-apk.yml` et
`release-apk.yml`, puis chaque `patches/fm1-emu-*.patch` y est appliqué (une seule fois : un correctif déjà en place
est reconnu). La licence MIT de fm1-emu s'applique aussi à ces correctifs (THIRD_PARTY / NOTICE.md).

- `fm1-emu-core1-busy-loop.patch` (0.65.0, bêta, option « Cœur 1 accéléré ») : quand le cœur 1 du firmware tourne
  dans une boucle occupée (registres qui changent à chaque tour : Shrub parcourt la flash en attendant un message du
  cœur 0), la sonde bloc par bloc s'arrête après 4 tours et le reste du créneau part en gros appels. La machine
  émulée est la même au bit près ; seul le découpage des appels change. `CORE1_BUSY_ROUNDS` = 0 : comportement
  d'origine. Mesuré sur PC : Shrub +35–45 % à 120 MHz, +27 % à 240 MHz ; son identique sur 18 firmwares.
  0.66.3 : `CORE1_BUSY_CHUNK` (256 par défaut, 4096 avec l'option) : taille des appels une fois la sonde arrêtée ;
  son identique au bit près à 120 et 240 MHz (8 s), ≈ +5–10 % de plus sur PC.
  À proposer à fm1-emu une fois validé sur téléphone.

Pour construire en local : `git -C third_party/fm1-emu apply ../../patches/fm1-emu-core1-busy-loop.patch`
(`build-native.sh` le fait).

- `fm1-emu-phase-sampler.patch` (0.66.1) : deux variables (`PHASE`, `PHASES_ON`) dans fm1-core, écrites seulement pendant
  « Mesurer 10 s » (0.66.4 : aussi `EXIT`/`EXIT_PCS`, pourquoi le code compilé du cœur 1 ressort) : où est le fil de l'émulateur (boucle du moteur ou code compilé, de chaque cœur). Hors mesure, un
  seul test d'un drapeau par passage. Sur PC, Shrub 120 MHz : même vitesse (±5 %) et même son au bit près.

## 0.68.0 : cœur 1 sur son propre fil (bêta), dans `fm1-emu-core1-busy-loop.patch`
`CORE1_THREAD` (0 = coupé, comme en amont ; sinon le nombre de cycles de cœur 0 avant que le fil du cœur 1 reçoive du travail, 32768 = environ
0,27 ms de la puce). Le cœur 1 tourne alors sur un fil persistant (`fm1-core1`), un peu en retard sur le cœur 0 et en même temps que lui ;
chaque appel de `run` attend la fin du fil avant de rendre la machine. Un verrou matériel que le cœur 0 attend fait rattraper le cœur 1 d'abord,
comme en amont. Le fil accède à la même machine que le cœur 0 sans verrou (la RAM partagée, les compteurs) : ce que le cœur 1 voit du cœur 0
est vieux ou neuf de ce retard. Le son n'est donc pas identique au bit près quand le cœur 1 sert (mesuré sur PC : Shrub, niveau à 1 % près ;
16 firmwares du catalogue sans blocage ni plantage ; ceux sans cœur 1 : identiques au bit près).
Mesuré sur PC (2 cœurs) : Shrub 120 MHz de 0,86× à 1,38× (appels de l'app). Sur le téléphone, le fil tombera sur un cœur moyen plus lent.
