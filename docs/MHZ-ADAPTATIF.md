# MHz adaptatif et mixeur en pages : décisions de Richard (1er décembre)

Statut : A (MHz adaptatif) **fait en 0.59.0, à tester sur téléphone** ; B (mixeur en pages) **mis en attente à la demande de Richard (1er décembre, 11 h) : le ressortir quand il le demandera, avec les questions de la section B.**

## A. MHz adaptatif (couche à ajouter)
Boucle voulue par Richard :
1. **On charge le MHz préconisé** (Auto : minimum mesuré du firmware × 1,25, `clockFor`).
   - 1.a **Garde-fou** : un disjoncteur détecte un son qui craque ou un processeur saturé.
   - 1.b **Deux stratégies proposées** quand il se déclenche :
     - *orientée app* : couche existante (`watchLoad` : couper les effets ajoutés en dernier), changement d'interface (retirer des fonctions) ;
     - *adaptative au téléphone* : couche à créer, descente du MHz par tranches de 20 MHz.
2. **On adapte le MHz au téléphone** : sauvegarde de l'état de l'émulé, puis relance du firmware au nouveau MHz.
3. **On recommence au 1.**

À préciser avant de coder (propositions) :
- Disjoncteur : charge de l'émulé ≥ 98 % ou une coupure de plus (émulé, sortie, FM-1) pendant N secondes (N à régler à l'essai, ~3 s).
- Sauvegarde : l'état du firmware (`state.rs`) est écrit avant la relance ; pas de relance pendant un enregistrement ni une capture (on attend l'arrêt ou on demande).
- Plancher : le `minMhz` du firmware ; en dessous, on ne descend pas et on propose la stratégie « app ».
- Mémoire : le MHz trouvé est retenu par firmware et par téléphone (et revu si on change de mode de latence ou d'effets).
- Un réglage « Auto adaptatif » (par défaut : demander ; option : décider seul), désactivable. Message clair à chaque descente.
- Limite : au plus 3 descentes d'affilée, puis on s'arrête et on le dit.
- Garder la possibilité de remonter (bouton « Réessayer plus haut »).

## B. Mixeur en pages (réglage dans Ma session › Ordre des panneaux du bas)
- **Quatre EQ au plus par page, MASTER sur toutes les pages** : donc jusqu'à trois sources + le MASTER par page.
- **Une page Synthés d'abord, puis une page Lecteurs.** Les tranches ne s'affichent que si la source est active ; les pages s'adaptent. On ajoute une tranche (un EQ) à mesure que des sources deviennent actives, et une page de plus quand la page est pleine.
- Ordre de travail : Synthés d'abord, Lecteurs ensuite.
- Réglage par défaut : un seul panneau, comme aujourd'hui.

À trancher avant de coder :
- **Source active** : BOUCLES = la fonction Boucles est activée ; RADIO = la fonction Radio web est activée ; ÉMULÉ = toujours ; FM-1 = branché ? (aujourd'hui la tranche est toujours là, même sans FM-1).
- Plus de trois synthés (multi-FM-1 : jusqu'à ÉMULÉ + 4 FM-1) : une deuxième page Synthés.
- Si une seule source est active sur une page : la page est-elle quand même montrée ? (par défaut oui, pour que la rangée de points ne saute pas).

## Fait en 0.59.0 (A)
- `AutoMhz.kt` : disjoncteur (émulation ≥ 98 % pendant 3 s, ou 3 coupures en 10 s ; rien pendant 10 s après un démarrage), plancher (`minMhz` du firmware à la dizaine, 80 au moins, 120 si jamais mesuré), descente de 20 MHz, au plus 3 descentes de suite (300 s de calme remettent le compte à zéro). Logique vérifiée hors Android.
- `MainActivity` : `watchMhz` (toutes les ~10 images), `askStrategy` (« Baisser à X MHz » / « Alléger l'app » / « Ignorer »), `lowerClock` (retient le MHz pour ce firmware et ce téléphone, `autoMhz|firmware|modèle`, notifie, redémarre : l'arrêt sauvegarde l'état de l'émulé), `lightenApp` (coupe le dernier effet ajouté, sinon ouvre les réglages). `clockFor` prend le plus bas de l'horloge d'Auto et de l'appris.
- Réglages › Vitesse de l'émulateur › « Auto adaptatif » : Ne pas surveiller / Demander (défaut) / Décider seule ; ligne « Appris pour ce téléphone » ; « Réessayer plus haut ».
- Seulement avec l'horloge Auto (un MHz choisi à la main est respecté) ; jamais pendant un enregistrement.
