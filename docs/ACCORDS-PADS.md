# Accords pour pads : tables de référence (projet de panneau « Accords »)

Tout est donné en **demi-tons au-dessus de la fondamentale** (0 = fondamentale) ; l'exemple est en **do** (C = note MIDI 60). Les notes de l'émulateur = fondamentale + intervalle.

## 1. Types d'accord (le choix « type »)

| id | Symbole | Nom | Intervalles | Exemple en C | Famille |
|---|---|---|---|---|---|
| maj | C | majeur | 0 4 7 | C E G | triade |
| min | Cm | mineur | 0 3 7 | C Eb G | triade |
| dim | Cdim | diminué | 0 3 6 | C Eb F# | triade |
| aug | Caug | augmenté | 0 4 8 | C E Ab | triade |
| sus2 | Csus2 | suspendu 2 | 0 2 7 | C D G | triade |
| sus4 | Csus4 | suspendu 4 | 0 5 7 | C F G | triade |
| p5 | C5 | power chord | 0 7 | C G | quinte |
| 6 | C6 | sixte | 0 4 7 9 | C E G A | sixte |
| m6 | Cm6 | mineur sixte | 0 3 7 9 | C Eb G A | sixte |
| 7 | C7 | dominante (7) | 0 4 7 10 | C E G Bb | septième |
| maj7 | Cmaj7 | majeur 7 | 0 4 7 11 | C E G B | septième |
| m7 | Cm7 | mineur 7 | 0 3 7 10 | C Eb G Bb | septième |
| mmaj7 | Cm(maj7) | mineur majeur 7 | 0 3 7 11 | C Eb G B | septième |
| m7b5 | Cm7b5 | demi-diminué | 0 3 6 10 | C Eb F# Bb | septième |
| dim7 | Cdim7 | diminué 7 | 0 3 6 9 | C Eb F# A | septième |
| 7sus4 | C7sus4 | 7 suspendu 4 | 0 5 7 10 | C F G Bb | septième |
| aug7 | C7#5 | 7 augmenté | 0 4 8 10 | C E Ab Bb | septième |
| maj7s5 | Cmaj7#5 | maj7 augmenté | 0 4 8 11 | C E Ab B | septième |

Conseil d'interface : montrer d'abord 6 types (majeur, mineur, sus2/sus4, diminué, augmenté, 7) puis « plus… » pour le reste.

## 2. Ajouts (le choix « nombre de add »)

Une extension s'empile **par-dessus** l'accord. Quantité d'ajouts = 0, 1, 2 ou 3 ; ils sont pris dans l'ordre de la colonne « ordre ». Intervalles en demi-tons (une octave = 12).

| Ajout | Intervalle | Note en C | Remarque |
|---|---|---|---|
| add9 | 14 | D | la plus courante |
| add11 | 17 | F | clash avec la tierce majeure : à éviter sur un accord majeur |
| add13 | 21 | A | |
| b9 | 13 | Db | sur dominante seulement |
| #9 | 15 | Eb | sur dominante (accord « Hendrix ») |
| #11 | 18 | F# | sur majeur 7 / dominante (son lydien) |
| b13 | 20 | Ab | sur dominante / mineur |

Ordre d'empilement selon la famille (jusqu'à 3 ajouts) :

| Famille | Ajout 1 | Ajout 2 | Ajout 3 | À éviter |
|---|---|---|---|---|
| majeur / maj7 / 6 | 9 | #11 | 13 | 11 naturel |
| mineur / m7 / m6 | 9 | 11 | 13 | 13 sur m7b5 |
| dominante 7 | 9 | 13 | #11 (ou b9) | 11 naturel |
| diminué / dim7 | 9 | 11 | b13 | — |
| sus2 / sus4 / 7sus4 | 9 | 13 | — | 3e |
| augmenté / 7#5 | 9 | #11 | — | 5e naturelle |

Noms d'usage : 7 + 9 = « 9 » ; 7 + 9 + 13 = « 13 » ; maj7 + 9 = « maj9 » ; m7 + 9 = « m9 » ; m7 + 9 + 11 = « m11 ».

## 3. Renversements et disposition (le choix « voicing », optionnel)

| Disposition | Règle | Exemple C majeur |
|---|---|---|
| Position fondamentale | tel quel | C E G |
| 1er renversement | la plus basse note monte d'une octave | E G C |
| 2e renversement | idem, deux fois | G C E |
| Ouvert (drop 2) | la 2e note depuis le haut descend d'une octave | E(−12) C G |
| Basse ajoutée | fondamentale 1 octave plus bas | C(−12) C E G |
| Étalé | chaque note monte d'une octave de plus que la précédente | C E(+12) G(+24) |
| Dernier accord le plus proche | chaque accord est renversé pour bouger le moins possible (voice leading) | à calculer |

## 4. Gammes et degrés (le choix « tonalité »)

| Gamme | Demi-tons depuis la tonique | Accords de 3 sons par degré | Accords de 4 sons par degré |
|---|---|---|---|
| Majeure (ionien) | 0 2 4 5 7 9 11 | C · Dm · Em · F · G · Am · Bdim | Cmaj7 · Dm7 · Em7 · Fmaj7 · G7 · Am7 · Bm7b5 |
| Mineure naturelle (éolien) | 0 2 3 5 7 8 10 | Cm · Ddim · Eb · Fm · Gm · Ab · Bb | Cm7 · Dm7b5 · Ebmaj7 · Fm7 · Gm7 · Abmaj7 · Bb7 |
| Mineure harmonique | 0 2 3 5 7 8 11 | Cm · Ddim · Ebaug · Fm · G · Ab · Bdim | Cm(maj7) · Dm7b5 · Ebmaj7#5 · Fm7 · G7 · Abmaj7 · Bdim7 |
| Mineure mélodique | 0 2 3 5 7 9 11 | Cm · Dm · Ebaug · F · G · Adim · Bdim | Cm(maj7) · Dm7 · Ebmaj7#5 · F7 · G7 · Am7b5 · Bm7b5 |
| Dorien | 0 2 3 5 7 9 10 | Cm · Dm · Eb · F · Gm · Adim · Bb | Cm7 · Dm7 · Ebmaj7 · F7 · Gm7 · Am7b5 · Bbmaj7 |
| Phrygien | 0 1 3 5 7 8 10 | Cm · C# · Eb · Fm · Gdim · Ab · Bbm | Cm7 · C#maj7 · Eb7 · Fm7 · Gm7b5 · Abmaj7 · Bbm7 |
| Lydien | 0 2 4 6 7 9 11 | C · D · Em · F#dim · G · Am · Bm | Cmaj7 · D7 · Em7 · F#m7b5 · Gmaj7 · Am7 · Bm7 |
| Mixolydien | 0 2 4 5 7 9 10 | C · Dm · Edim · F · Gm · Am · Bb | C7 · Dm7 · Em7b5 · Fmaj7 · Gm7 · Am7 · Bbmaj7 |
| Locrien | 0 1 3 5 6 8 10 | Cdim · C# · Ebm · Fm · F# · Ab · Bbm | Cm7b5 · C#maj7 · Ebm7 · Fm7 · F#maj7 · Ab7 · Bbm7 |

(Noms d'accords en do ; pour une autre tonique, on décale tout du même nombre de demi-tons.)

Chiffrage romain (majuscule = majeur, minuscule = mineur) :

| Gamme | Degrés (3 sons) |
|---|---|
| Majeure (ionien) | I ii iii IV V vi vii° |
| Mineure naturelle (éolien) | i ii° III iv v VI VII |
| Mineure harmonique | i ii° III+ iv V VI vii° |
| Mineure mélodique | i ii III+ IV V vi° vii° |
| Dorien | i ii III IV v vi° VII |
| Phrygien | i II III iv v° VI vii |
| Lydien | I II iii iv° V vi vii |
| Mixolydien | I ii iii° IV v vi VII |
| Locrien | i° II iii iv V VI vii |

Accords empruntés très utilisés (échange modal) en majeur : bVII (Bb en C), bVI (Ab), bIII (Eb), iv (Fm), V/V (D majeur), « sixte napolitaine » bII (Db).

## 5. Progressions prêtes à jouer (le choix « progression »)

Chaque progression = suite de degrés. Une case = une mesure (ou un pad). « Genre » sert au classement.

### En majeur

| Nom | Degrés | Exemple en C | Genre |
|---|---|---|---|
| Pop classique | I V vi IV | C G Am F | pop, rock |
| « Axis » décalée | vi IV I V | Am F C G | pop |
| 50s (doo-wop) | I vi IV V | C Am F G | rock'n'roll |
| Boucle simple | I IV V I | C F G C | folk, rock |
| Rock | I bVII IV I | C Bb F C | rock |
| Mixolydienne | I bVII IV IV | C Bb F F | rock, funk |
| Jazz ii–V–I | ii V I | Dm G C | jazz |
| ii–V–I en 7e | ii7 V7 Imaj7 | Dm7 G7 Cmaj7 | jazz |
| Retournement | I vi ii V | C Am Dm G | jazz, standards |
| Rythm changes (A) | I vi ii V iii vi ii V | C Am Dm G Em Am Dm G | jazz |
| Canon (Pachelbel) | I V vi iii IV I IV V | C G Am Em F C F G | classique |
| Royal road | IV V iii vi | F G Em Am | J-pop |
| Marche de Sol | I iii IV V | C Em F G | pop |
| Lent d'ambiance | I iii vi IV | C Em Am F | pop, ballade |
| Gospel | I IV I V | C F C G | gospel |
| Plagale | I IV I | C F C | gospel, hymne |
| Chromatique | I I7 IV iv | C C7 F Fm | soul, Beatles |
| Soul | I vi IV V7 | C Am F G7 | soul |
| Blues 12 mesures | I I I I IV IV I I V IV I V | C C C C F F C C G F C G | blues |
| Blues rapide (quick change) | I IV I I IV IV I I V IV I V | C F C C F F C C G F C G | blues |
| Blues 12 en 7e | I7 I7 I7 I7 IV7 IV7 I7 I7 V7 IV7 I7 V7 | C7 … | blues |

### En mineur

| Nom | Degrés | Exemple en A | Genre |
|---|---|---|---|
| Andalouse | i bVII bVI V | Am G F E | flamenco, rock |
| Éolienne | i bVI bIII bVII | Am F C G | pop, ciné |
| Mineure pop | i bVII bVI bVII | Am G F G | pop, rock |
| Minimaliste | i iv v i | Am Dm Em Am | folk |
| Harmonique | i iv V i | Am Dm E Am | classique, tango |
| Jazz mineur | ii° V7 i | Bm7b5 E7 Am | jazz |
| Épique | i bVI bVII i | Am F G Am | ciné, jeu vidéo |
| Dorienne | i IV i IV | Am D Am D | funk, jazz |
| Suspendue | i bIII bVII IV | Am C G D | pop |
| Descente chromatique | i i(maj7) i7 i6 | Am Am(maj7) Am7 Am6 | ciné, James Bond |
| Blues mineur | i i i i iv iv i i bVI V i V | Am… | blues |
| Trap / sombre | i bVI bIII bVII | Am F C G | trap, hip-hop |
| Phrygienne | i bII i bII | Am Bb Am Bb | flamenco, metal |
| Cadence picarde | iv V I | Dm E A | baroque |

### Modales

| Mode | Boucle caractéristique | Exemple |
|---|---|---|
| Dorien | i IV | Dm G |
| Phrygien | i bII | Em F |
| Lydien | I II | F G |
| Mixolydien | I bVII | G F |
| Locrien | i° bII | Bdim C |

## 6. Organisation possible de la grille de pads (4×4 comme une MPC)

Trois vues au choix, qui changent ce que font les 16 pads :

| Vue | Pads | Ce qu'un pad joue |
|---|---|---|
| **Degrés** | 7 degrés de la gamme + variantes (7e, sus, …) ; une ligne par « couleur » | l'accord du degré, dans le type/ajouts choisis |
| **Progression** | une case par accord de la progression choisie (jusqu'à 16) ; le pad allumé suit l'horloge | l'accord de cette case ; option : jouer toute la suite en séquence |
| **Variations** | un seul accord (celui touché) sous 16 formes : renversements, ouverts, octaves, arpèges | cette forme |

Les trois pastilles du haut restent : **type d'accord** (§1), **ajouts** (§2, 0 à 3), **progression** (§5). On peut en prévoir deux de plus : **tonique + gamme** (§4) et **disposition** (§3).

Effet des choix sur la grille :
- Choisir une *progression* remplit la vue « Progression » et règle la gamme.
- Choisir un *type* dans la vue « Degrés » force la couleur de tous les pads (tout en sus4, par exemple) ou, en mode « diatonique », laisse la gamme décider.
- Les *ajouts* s'empilent sur chaque pad selon la famille (§2).

## 7. Envoi à l'émulateur

- **Notes** : fondamentale + intervalles + ajouts ; plage conseillée de fondamentale : C3 (48) à C4 (60) pour que l'accord tienne dans la plage de l'émulé ; le renversement ramène chaque note dans [fondamentale, fondamentale+24].
- **Canal** : celui choisi pour le séquenceur de l'émulé (même réglage que les pads actuels).
- **Vélocité** : la pression du pad, ou fixe (100) ; option « humaniser » ±8 sur chaque note.
- **Strum** : option de décalage de 0 à 60 ms entre les notes (haut ou bas).
- **Arrêt** : tous les Note Off au relâchement ; en mode « maintien », le pad suivant coupe le précédent.
- **Horloge** : en vue « Progression », changer d'accord sur le temps, la mesure ou toutes les N mesures (même grille que le départ des boucles).

## 8. Structure de données proposée (pour coder)

```json
{
  "qualities": [{"id":"maj","sym":"","name":"majeur","iv":[0,4,7],"family":"triad"}],
  "adds": {"triad": [14,18,21], "dom7": [14,21,18], "min": [14,17,21]},
  "scales": [{"id":"major","name":"Majeure","steps":[0,2,4,5,7,9,11]}],
  "progressions": [{"id":"pop","name":"Pop classique","mode":"major","degrees":["I","V","vi","IV"],"genre":["pop","rock"]}]
}
```

Les tables ci-dessus s'y traduisent une à une (fichier `app/src/main/assets/chords.json`, prochaine étape).

*Sources : théorie musicale standard (harmonie fonctionnelle, accords diatoniques, symbolique jazz) ; les noms de genres et d'exemples de progressions sont des usages courants, pas une norme.*

---

# Annexe : vue « 7 accords + joystick » (inspirée du HiChord)

Source du fonctionnement : le manuel public du HiChord (updater.hichord.shop/manual). On reprend le **principe** (théorie musicale), pas les textes, le nom ni le visuel : dans l'app on l'appelle autrement (ex. « Accords-7 »).

## A. Les 7 boutons : système diatonique

| Bouton | Degré | Type | En do | Rôle |
|---|---|---|---|---|
| 1 | I | majeur | C | maison |
| 2 | ii | mineur | Dm | doux |
| 3 | iii | mineur | Em | sombre |
| 4 | IV | majeur | F | ouverture |
| 5 | V | majeur | G | tension |
| 6 | vi | mineur | Am | émotion |
| 7 | vii° | diminué | Bdim | suspense |

Le bouton « tonalité » décale les 7 accords (12 tonalités). Ici on reprend la gamme majeure ; on pourra proposer aussi les gammes mineures du §4.

## B. Joystick à 8 directions (modificateur tenu pendant l'appui sur un accord)

Réglage « Par défaut » :

| Direction | Nom | Effet sur l'accord |
|---|---|---|
| ↖ | Rêveur | quinte augmentée |
| ↑ | Inverser | majeur ↔ mineur (la tierce bascule) |
| ↗ | Bluesy | 7e de dominante (7 bémol ajoutée) |
| ← | Sombre | majeur/mineur → diminué ; diminué → mineur |
| → | Jazzy | 7e : maj7 sur majeur, m7 sur mineur, m7b5 sur diminué |
| ↙ | Doux | majeur : ajoute la 6te ; mineur : la tierce devient une seconde (sus2) |
| ↓ | Ouvert | tierce remplacée par la quarte (sus4) |
| ↘ | Riche | 9e (7e + 9e ; sur diminué : m7b5) |

Trois autres jeux de 8 directions, à choisir dans les réglages :

| Dir. | Étendu | Chromatique | Emprunt (change aussi la fondamentale) |
|---|---|---|---|
| ↖ | demi-diminué (ø7) | 7b9 | substitution de triton (5 → Db7) |
| ↑ | majeur ↔ mineur | m(maj7) | dominante secondaire (2 → D7) |
| ↗ | 9 de dominante | 7 altéré | « porte dérobée » bVII7 (1 → Bb7) |
| ← | sus4 + 7 | accord baissé d'un demi-ton | majeur du côté bémol (7 → Bb ; 2 → Db) |
| → | add11 | accord monté d'un demi-ton | diminué de passage (4 → F#°7) |
| ↙ | add9 | 6/9 | 7e empruntée (4 → Fm7) |
| ↓ | 7#9 | maj13 | parallèle majeur ↔ mineur (4 → Fm) |
| ↘ | m11 | ø7 | demi-diminué (2 → Dø7) |

Autres gestes du HiChord à reprendre : **renversement** (1er, 2e, retour) par un bouton ; **verrou** d'un accord modifié ; **octave d'un seul accord** (±2) ; **basse ajoutée** (fondamentale, ou quinte en accord « slash »).

## C. Boutons de menu (trois)

| Bouton | Contenu | Joystick ←/→ | Joystick ↑/↓ |
|---|---|---|---|
| Gris | Tonalité et réglages | tonalité (12) | octave de tous les accords (−2 à +2) |
| Jaune | Sons et effets | choix du son (ici : l'émulé reste la source) | effets |
| Rouge | Modes et tempo | mode | tempo |

Dans l'app, le son vient de l'émulateur : le bouton jaune devient « canal MIDI / presets de l'émulé ». Les molettes (attaque, relâchement, filtre) deviennent des curseurs CC.

## D. Modes de jeu (bouton rouge)

| Mode | Ce que fait un pad |
|---|---|
| Jeu | l'accord complet tant que le pad est tenu |
| Strum (« serum » dans ta note) | les notes s'enchaînent dans l'ordre ; vitesse lente 200 ms, moyenne 80, rapide 40 |
| Leader | une seule note par pad (la fondamentale) ; ↑↓ = octave, ←→ = demi-ton |
| Drone | l'accord sonne jusqu'au changement de mode ; un autre pad fait un fondu |
| Arpège | motifs sur les pads, cadence réglable (1/8 par défaut) |
| Répétition | l'accord pulse au tempo (cadence réglable) |
| Drum | un pad = un son de batterie (notes GM 36–51 vers l'émulé) |

## E. Ce que ça demande côté app

1. **Moteur d'accords** (nouveau, Kotlin) : degré + tonalité + joystick + octave + inversion → liste de notes MIDI. Données dans `chords.json` (§8).
2. **Panneau** : 7 grands boutons + 3 boutons de menu + joystick virtuel. Sur téléphone, le joystick se fait plutôt par **glissement du doigt depuis le bouton d'accord** (8 secteurs), parce qu'on n'a pas la main libre pour tenir le bouton et le joystick à la fois ; un vrai joystick à l'écran reste possible avec deux doigts.
3. **Sortie** : notes MIDI vers l'émulé sur le canal choisi (même chemin que le clavier de l'app) ; option d'envoi aussi au FM-1 branché.
4. **Menu de session** attenant au panneau, plus un raccourci sur le panneau lui-même (pastilles type / ajouts / progression, ou tonalité / octave / mode).
