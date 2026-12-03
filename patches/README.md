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

## fm1-emu-zz-keep-flags.patch (0.68.3, beta, off by default)

Applied last (name sorts after the others). Switch: `fm1_core::KEEP_FLAGS` (app: « Calcul 64 bits accéléré (bêta) », restarts the emulator; read when an instruction is decoded). Off: nothing changes.

Why: Shrub's 64-bit maths is `Sub; SubC (R = R - R - !c); R = psr`. The core marks a flag-writing op whose flags are read later "careful" (kept off the JITs, which drop flags) and has no fast form of `R = psr`, so those blocks stay interpreted and the compiled code leaves around them (core 0: 3.0 M exits per 6 s emulated, 43 % to never-compiled blocks).
What: `Fast::Keep` wraps such an ALU op (run by `exec_fast`, which writes the flags; the JITs compile it as an executor call), `Fast::AddC` stays on the fast path, and `Fast::PsrRd` reads `psr` the same way. Result on PC (x86-64, Shrub, 120 MHz): exits 3.0 M → 1.5 M, interpreted blocks 2.5 M → 0.9 M, sound identical bit for bit on Shrub, Chordism, Loom, Remote; speed ≈ +1 % (noise ±10 %). The phone (ARM JIT, not testable here) may differ: that is what the beta is for.

## fm1-emu-zzz-inline-pair.patch (0.68.4, beta, off by default)

Applied last. Switch: `fm1_core::INLINE_PAIR` (app: « Filtres 64 bits compilés (bêta) », restarts the emulator; read when a block is compiled). Off: nothing changes.

Why: SHRUB's filters are 64-bit pair ops (exec_raw's route 21): on core 0, 27 M per 5 s emulated at 120 MHz, each one an executor call from compiled code (registers written back, call, decode, reload). What: the JITs (x86-64 and AArch64) compile `f8` rP = rA * rB, `fc` rP += rA * rB (u|s) and `d0` shifts by an immediate (not the saturating `<<<=`) inline; the flags are left alone as for every inline op (an op whose flags are read later is on the careful path). Tests: fm1-core's random-state test with the switch on (x86-64); the AArch64 sequence under qemu, 44,800 cases (tools/a64_pair_check). Sound identical bit for bit (Shrub, Chordism, Loom, Remote, Agtdeck, 8 s each). PC, Shrub 120 MHz, CPU time over 4 runs: 8.28 s → 7.54 s (−9 %), with the keep-flags patch 7.03 s (−15 %).

The workflows and build-native.sh now take the patches already applied off (newest first) before applying them all: a later patch touching an earlier one's lines made the old "reverse-check, else apply" fail on a patched tree.
