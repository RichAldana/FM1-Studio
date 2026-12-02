# Quel téléphone pour faire tourner un FM-1 émulé à 240 MHz en temps réel (×1,00) ? (2 décembre 2026)

## Ce que nos mesures disent (Pixel 8a, Tensor G3, cœur le plus rapide à 2914 MHz, fil de l'émulateur à 100 %)
| Shrub V1.33 | Vitesse |
|---|---|
| 240 MHz, préset léger | 1,00× (97 % occupé : juste) |
| 240 MHz, préset gourmand | 0,66–0,67× |
| 120 MHz, préset gourmand | 0,77–0,80× (0,82× avec l'option bêta) |

- L'émulateur tourne dans **un seul fil** (les deux cœurs du FM-1 se partagent ce fil, le cœur 1 en prend 45–60 %).
  Ce qui compte est donc la **vitesse d'un seul cœur du téléphone**, pas le nombre de cœurs ni le multicœur.
- Pour tenir **240 MHz, préset gourmand, à ×1** : il faut environ **1,5× la vitesse du cœur du Pixel 8a** (1 / 0,67).
  Avec l'option bêta : environ 1,4×. Pour un préset léger : environ 1,05×. Pour 120 MHz gourmand : environ 1,25×.
- Hypothèse : la vitesse de l'émulateur est proportionnelle à la vitesse d'un cœur. Ce n'est pas garanti (cache, latence mémoire,
  prédiction de branchement comptent pour un émulateur) : un test sur le téléphone visé reste la seule preuve.

## Critères
1. **Score monocœur** (Geekbench 6, « Single-Core ») : le Tensor G3 fait environ 1 700–1 800 (ordre de grandeur, à vérifier).
   Viser **au moins ~2 700 pour tenir de justesse, ~3 100 ou plus pour avoir de la marge**.
2. **Tenue en charge** : un cœur à 100 % pendant des heures. Choisir un modèle connu pour ne pas throttler (châssis métal, chambre à vapeur,
   ou téléphone de jeu avec ventilateur). Éviter de jouer en charge ou au soleil. L'app doit rester sur le cœur le plus rapide (le rapport
   dit « L'émulateur tourne sur : 100 % cœur N »).
3. **Android 64 bits** (arm64) obligatoire : l'app est Android. Pas d'iPhone.
4. Sortie audio / USB : sans effet sur la vitesse (le fil audio coûte ~2–3 %).

## Puces (Geekbench 6 monocœur, Android Central, 2026)
| Puce | Monocœur | Facteur vs Tensor G3 (~1 750) | Prévision 240 MHz gourmand |
|---|---|---|---|
| Tensor G3 (Pixel 8/8a) | ~1 750 | 1,0 | 0,67× |
| Tensor G5 (Pixel 10) | 2 288 | 1,3 | ~0,87× : **insuffisant** |
| Snapdragon 8 Elite | 3 133 | 1,8 | ~1,2× : **ok** |
| Dimensity 9500 | 3 391 | 1,9 | ~1,3× : **ok** |
| Snapdragon 8 Elite Gen 5 | 3 614 | 2,1 | ~1,4× : **ok, avec marge** |

Le Dimensity 9400 (~2 800–2 900 selon mes souvenirs, non vérifié) serait juste. Exynos : moins bon en monocœur que le Snapdragon du même modèle
(Galaxy S26 Ultra Snapdragon > S26 Exynos, d'après GSMArena) : préférer la version Snapdragon.
Les prévisions sont des produits (facteur × 0,67), pas des mesures.

## Avant d'acheter
- Essayer l'app sur le téléphone visé (prêt d'un ami, magasin avec reprise), mesurer Shrub préset gourmand à 240 MHz : « Vitesse ≥ 1,00× » et « au plus bas » ≥ 1,00×.
- Lire les mesures de tenue en charge (tests de stress CPU 20 min) du modèle, pas seulement le score de pic.
- Sources : Android Central (comparaison Snapdragon 8 Elite Gen 5, 8 Elite, Tensor G5, Dimensity 9500), Android Authority et GSMArena (Galaxy S26).
