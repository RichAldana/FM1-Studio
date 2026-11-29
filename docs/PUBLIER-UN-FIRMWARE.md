# Publier un firmware pour que l'app le trouve (LOOM8-Remote, Skiff-Remote)

L'app lit, à chaque « Mettre à jour la liste », la **dernière release GitHub** de chaque fork et télécharge le paquet
`loom-<version>.fwsc` (LOOM8-Remote) ou `skiff-<version>.fwsc` (Skiff-Remote). Rien à refaire dans l'app : une nouvelle
release apparaît toute seule. (Noms de paquets lus dans `release.yml` des deux dépôts, le 29 novembre ; pas encore
vérifiés sur une vraie release.)

Conditions pour que la release soit prise : elle est **publiée** (ni brouillon, ni « prerelease »), et elle contient un
fichier `.fwsc` dont le nom commence par `loom-` ou `skiff-`.

## LOOM8-Remote (https://github.com/RichAldana/LOOM8-Remote)
1. Mettre les fichiers modifiés dans le dossier du dépôt (par exemple ceux de `loom8-remote-maj.zip`), puis dans
   GitHub Desktop : écrire un résumé, **Commit to main**, **Push origin**.
2. Créer le tag de la version : GitHub Desktop › **History** › clic droit sur le dernier commit › **Create Tag…** ›
   `v0.18.2-pm2` (la version de LOOM-8 sur laquelle c'est construit, puis `-pmN` : le N monte à chaque fois) ›
   puis **Push origin** (ça envoie aussi le tag).
3. Sur le site GitHub › onglet **Actions** › « Build and attest firmware » : il construit, lance les tests, signe,
   puis publie la release tout seul (quelques minutes). Un test qui échoue arrête tout : m'envoyer le message.
4. Onglet **Releases** : la release contient `loom-0.18.2-pm2.fwsc`. Un tag avec un autre suffixe (`-beta1`) donne
   une *prerelease* : l'app ne la prend **pas**.
5. Dans l'app : Réglages › Firmware de l'émulé › « Mettre à jour la liste » : la version affichée est la nouvelle.
Une release publiée n'est jamais reconstruite : pour changer, monter le numéro (`-pm3`).

## Skiff-Remote (https://github.com/RichAldana/Skiff-Remote)
**À faire d'abord : reprendre le fork** (TODO.md, « Reprendre le fork de Skiff »). Le fork actuel ne marche pas.
1. Dans `firmware/src/felucca.c`, la ligne `#define FELUCCA_VERSION "…"` doit être **exactement** le tag
   (par exemple `v2.7.1-pm2`) : sinon la publication s'arrête avec un message.
2. Commit et Push comme ci-dessus.
3. Au choix : le tag dans GitHub Desktop (comme pour LOOM8-Remote), **ou** sur le site : **Actions** › « Publish
   Skiff-Remote » › **Run workflow** › taper le tag (`v2.7.1-pm2`) : le tag est créé sur le dernier commit.
4. La release contient `skiff-<version>.fwsc` ; puis « Mettre à jour la liste » dans l'app.

## Et l'app elle-même
L'app a besoin d'un nouveau zip seulement quand son code change (ou pour mettre à jour la version de secours hors
ligne, `FirmwareCatalog.REMOTES`). À chaque changement de firmware fait ici, je dépose le zip de l'app et le zip de
patch du dépôt concerné ; c'est toi qui pousses ces deux dépôts (je ne peux que les lire).
