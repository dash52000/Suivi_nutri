# Suivi_nutri — propositions du lot 5 (écrites le 29/11/2026, **rien n'est codé**)

> Trois propositions, chacune à valider (ou à refuser) par Damien avant la moindre ligne de code. Elles s'appuient sur la v1.20 : modèle de biais par contexte (`labo/BiaisRepas.kt`), phrases lues (`repas/`), cascade, leviers du bilan. Les planchers du socle restent : zéro culpabilité, anti-friction, données exportables, rien ne s'ajuste seul.
> **Ordre conseillé** : B (aucune donnée nouvelle, seulement montrer d'où vient la marge), puis A (il faut 6 à 8 semaines de phrases), puis C (il faut A, B et l'analyse R).
> **Pour chaque proposition** : ce que ça fait, ce que tu vois, la méthode, ce qui peut mal tourner, ce qu'il faut simuler avant de coder, et la décision que je te demande.

---

## A. Calibrer les quantités (petite × 0,7, grosse × 1,4)

**Le problème.** Le tap « petite · normale · grosse » multiplie les grammes des lignes en portion « standard » par 0,7 ou 1,4. Ce sont des hypothèses de départ. Aujourd'hui, si ta « grosse » vaut en réalité × 1,2, c'est le biais du contexte du dîner qui absorbe l'écart : le total reste juste, la répartition par repas est fausse.

**Ce que tu verrais.** Au bilan du dimanche, à partir du niveau « probable » (◐), une ligne : « Tes grosses portions semblent valoir × 1,2 plutôt que × 1,4 (◐ probable, marge × 1,0 à × 1,4). » Deux boutons : « Adopter × 1,2 » et « Garder × 1,4 ». Rien ne change sans ton tap. Une fois adopté, le facteur sert pour tous les repas, passés compris (les kcal sont toujours recalculées, jamais stockées).

**La méthode.**
- Deux nouveaux contextes dans le modèle de biais : « petite » et « grosse », au même titre que « soir chez les beaux-parents ». Le facteur estimé est `facteur_départ × e^δ`, avec l'a priori sceptique déjà utilisé (δ ~ N(0 ; 0,1²)) : sans données, on reste à 0,7 et 1,4.
- Seuils : au moins 8 repas par classe (petite, grosse) et au moins 6 semaines de phrases ; proposition dès que la probabilité que le facteur diffère du départ de plus de 10 % dépasse 90 %.
- Une fois un facteur adopté, le δ du contexte est recentré sur zéro (sinon l'écart serait compté deux fois) et le modèle est réajusté ; la date d'adoption et la valeur sont gardées.
- Export : colonnes `facteur_petite`, `facteur_grosse` (valeurs en vigueur), `repas.json` garde l'historique des adoptions.

**Ce qui peut mal tourner.**
- Identifiabilité : la balance ne voit que le total du jour. Si tu prends « grosse » surtout les soirs avec alcool ou chez les beaux-parents, le facteur se mélange à ces contextes. Le modèle les met tous dans la même régression, mais avec peu de soirs le mélange reste.
- Sélection : tu tapes « grosse » quand tu as très faim ; la portion est peut-être plus grosse en dehors de la ligne tapée (rab non dit). Le facteur absorberait ce non-dit.
- Peu de données : 8 repas par classe donnent une marge large ; on ne proposera presque rien avant 10 à 12 semaines.

**À simuler avant de coder (une simulation).** Un monde où le vrai facteur « grosse » vaut 1,2, 56 soirs dont 10 grosses, bruit réel de la balance : le facteur estimé retombe-t-il à ± 0,15 dans 9 mondes sur 10, et la proposition ne part-elle presque jamais quand le vrai facteur vaut 1,4 ? Un deuxième monde avec un rab non dit les soirs « grosse ».

**Ta décision.** (1) Seuil de proposition : « probable » (90 %) comme prévu, ou « solide » (97,5 %) pour être plus prudent ? (2) Adopter rétroactivement (les anciens repas changent) ou seulement pour la suite ? Mon conseil : rétroactif, parce que les kcal ne sont jamais stockées, mais tu peux préférer figer le passé.

---

## B. Décomposer l'incertitude : d'où vient la marge

**Le problème.** Les chiffres du Labo ont des marges à 95 %, mais on ne voit pas ce qui les rend larges : la balance, la montre, les repas non décrits, les marges de tes phrases ? Sans ça, impossible de savoir ce qui ferait le plus baisser la marge.

**Ce que tu verrais.** Dans le Labo, sous l'apport moyen et l'écart global, derrière un « ? » : une barre empilée « D'où vient la marge », en un seul accent plus des gris, chaque part avec son nom en toutes lettres. Exemple : « bruit de la balance 18 % · eau et montre 31 % · repas non décrits 29 % · marges de tes phrases 14 % · grignotage caché 8 % ». En dessous : « Selon les hypothèses du modèle ». Pas de verdict, pas de conseil dans cet écran.

**La méthode.** La covariance des pesées dans `BiaisRepas` est déjà une somme de morceaux (marche aléatoire du niveau, qui porte l'eau non corrigée et les erreurs de la montre ; cellules d'imputation des repas non décrits ; bruit de pesée ; marges des phrases ; grignotage caché). Pour chaque source : on recalcule la variance a posteriori de l'apport moyen avec cette source ramenée à zéro (au θ estimé, sans refaire l'optimisation). Les parts sont les contributions de Shapley sur les 5 sources (32 recalculs de matrice, négligeable), donc elles somment à 100 % quel que soit l'ordre.

**Ce qui peut mal tourner.** Seul le bruit de la balance est mesuré ; les autres parts dépendent des hypothèses (`HypothesesBiais`). Il faut le dire à l'écran, sinon la précision du chiffre est trompeuse. Une part « non expliqué » plus grosse que prévu peut venir d'un a priori trop large, pas du monde.

**À tester avant de coder (tests, pas une simulation).** Les parts somment à 100 % ; une source mise à zéro dans les hypothèses sort à 0 % ; un monde simulé où seule la balance est bruitée donne ~100 % balance.

**Ta décision.** (1) Le montrer à tout le monde dans le Labo ou seulement quand tu ouvres le « ? » (conseillé) ? (2) Les noms des 5 sources en français : te parlent-ils ? Sinon on les renomme avant de coder.

---

## C. Un levier prescriptif par semaine

**Le problème.** Le bilan propose aujourd'hui les leviers que tu as le moins tenus, classés par gain si tenu à chaque fois. Ce n'est pas la même chose qu'un levier qui a de bonnes chances de marcher *pour toi* et que tu tiendras vraiment.

**Ce que tu verrais.** Dans « Pour la semaine qui vient », une recommandation principale, avec sa fourchette : « Cette semaine, le plus utile semble : pas de rab le soir (≈ 300 kcal/semaine de moins si tenu 3 soirs sur 5 ; lien ◐ probable). » Deux alternatives dessous. « Rien à changer cette semaine » est une réponse valide, notamment quand l'effort est déjà dans le couloir ou au-dessus.

**La méthode.** Pour chaque levier : `valeur = P(le lien existe) × effet (kcal/semaine) × P(tenu | ton historique)`. L'effet vient du Labo (a priori sceptique déjà en place, donc rétréci vers zéro), la probabilité de tenir vient de l'adhérence des 14 derniers jours lissée vers sa moyenne. On garde les « témoins » (leviers proposés et non choisis) pour mesurer l'effet propre, comme aujourd'hui. Quand deux leviers sont à égalité, tirage entre les deux (échantillonnage de Thompson) plutôt que toujours le même : on apprend plus vite et le bilan reste mesurable.

**Garde-fous.** Jamais plus d'un levier principal ; jamais de cible d'effort au-delà du couloir ; aucun levier nouveau si la semaine passée n'a pas été lue (un doute sur les données ne se transforme pas en consigne) ; ton factuel, aucune culpabilité.

**Ce qui peut mal tourner.** Prescrire sur un lien « piste » (70 %) peut te faire changer pour du bruit : on ne prescrit qu'à partir de « probable » ; en dessous, on propose seulement d'essayer, en le disant. Le tirage au sort peut te donner un levier que tu aimes moins ; tu peux refuser comme aujourd'hui.

**À simuler avant de coder.** Un monde à 4 leviers dont 1 réel (effet 250 kcal/semaine) et 3 nuls : en 12 semaines, la règle recommande-t-elle le bon levier plus souvent que le hasard, et se trompe-t-elle (recommande un levier nul avec confiance) moins d'une fois sur dix ? Comparer à « toujours le moins tenu ».

**Ta décision.** (1) Accepter le tirage entre leviers proches (plus d'information, un peu moins de contrôle) ou garder ton choix manuel parmi les trois ? (2) Seuil de prescription : « probable » (conseillé). (3) Attendre l'analyse R et 8 semaines de phrases avant de coder, comme prévu ?

---

## Décisions de Damien (29/11/2026, 16 h) : les trois propositions sont validées

| | Question | Réponse |
|---|---|---|
| A | Seuil de proposition | ◐ probable (90 %) |
| A | Facteur adopté : passé compris ? | oui, rétroactif |
| B | Où l'afficher | derrière un « ? » du Labo |
| C | Tirage entre leviers proches | oui, avec refus possible |
| C | Seuil de prescription | ◐ probable |
| C | Quand coder | **le plus tôt possible** (pas d'attente de l'analyse R ni des 8 semaines de phrases) |

Conséquences : ordre de codage B, A, C. Règle allégée du 29/11 : pas de simulation avant de coder, seulement des tests ciblés sur les calculs. Comme C est codé avant l'analyse R, il ne recommande un levier qu'à partir de « probable » ; en dessous il dit seulement « à essayer ».
