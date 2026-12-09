# Deux éditions, une seule source (0.82)

- **FM1 Mix** : l'application sans les scènes (dépôt RichAldana/FM1-Studio).
- **FM1 Mix Scènes** : la même, plus l'écran Scènes (planning, logigramme, lecteur de scène). Dépôt à part.

Les deux sont la **même application** (`app.fm1mix`) : en installer une remplace l'autre, réglages gardés.
Un projet fait avec les scènes et rouvert dans FM1 Mix garde ses scènes (lues telles quelles et réécrites).

## Fabriquer les deux
`tools/editions/make.sh DOSSIER` crée `DOSSIER/fm1mix` et `DOSSIER/fm1mix-scenes`.
Ces sources-ci sont celles de l'édition Scènes (`versionName` finit par `-scenes`). Pour FM1 Mix, le script :
- retire les fichiers propres aux scènes (Scenes, SceneStore, ScenePlayer, ScenesActivity, PlanningView,
  GesturePadView, EnvelopeView, EqView) et `tools/scene_check` ;
- met `tools/editions/base/Edition.kt` à la place de `Edition.kt` (tout ce que l'app sait des scènes passe par lui) ;
- retire l'écran Scènes du manifeste (bloc entre `<!-- edition: scenes -->` et `<!-- /edition: scenes -->`) ;
- enlève `-scenes` de la version.

Le moteur (Rust) est le même : le lecteur de scène (`native/src/scene.rs`) y reste, muet tant que rien ne lui
donne de scène. La banque de sons et le reste du socle sont dans les deux.
