# SPEC — Suivi_nutri (fiche unique)

> Créée le 29/11/2026. **Une seule fiche, courte.** Elle remplace les fiches par lot (`spec-v1-18-B`, `spec-v1-19`), qui restent dans le projet comme archives. Socle commun et règle « Fini quand » allégée : voir SOCLE.md.
> Repo : `dash52000/Suivi_nutri` (copie de cette fiche : `SPEC.md`). APK : `releases/latest/download/suivi-nutri.apk`.
> **Pour coder, lire cette fiche seulement.** `suivi-nutri.md` (stats, simulations, journal complet) ne se lit que si une question de calcul l'exige.
> Règle : un lot = un bloc ci-dessous (4 à 6 lignes). Chaque changement met cette fiche à jour dans le même commit.
> **Mode de travail du 29/11** : tout est codé d'une traite sur la branche `lots-v1.18-v2` (elle lance le build, sans publier de release) ; rien sur `main` avant l'accord de Damien. Pas de « Fini quand » lot par lot : Damien regarde l'APK à la fin. Tests automatiques seulement pour les calculs, l'export, la migration de données et les suppressions.

## 1. L'appli
Android natif (Kotlin, Compose), pour Damien seul. Comprendre ce qui fait bouger son poids, puis s'en servir pour piloter : la balance juge le total, les phrases du repas répartissent, l'appli propose et Damien valide. Calories = info, jamais verdict ; aucune série, aucune culpabilité. Cinq onglets : Ce soir · Cap · Données · Labo · Réglages.

## 2. Ce qui existe
- **v1.17** : questionnaire du soir (taps) avec rattrapage à 8 h 30, tendance (Kalman + eau + selle), couloir d'effort (Hall), bilan du dimanche à 19 h, Labo (liens avec niveaux de preuve), export R.
- **v1.18 B** : quatre champs libres (Matin, Midi, Soir, Grignotage) avec dictée, tirage au sort des moments demandés, lecture par LLM (Gemini → Groq, JSON seulement), kcal par CIQUAL dans le code, écran « Phrases lues » dans Données, modèle de biais par contexte et apport journalier (simulations 1 à 11 passées). Écran Ce soir, dictée et « Phrases lues » essayés sur le téléphone le 29/11 : OK. **Branchement des phrases au Labo, au bilan, à la sauvegarde et à l'export R codé le 29/11 (voir lot ci-dessous).**

## 3. Lots

### v1.18 B — codé le 29/11 (CI verte ; à regarder sur le téléphone)
- **Phrases → apport** : `ObservationsRepas` (stock → repas observés, jours clos seulement, habitude du matin apprise jour par jour) et `SyntheseRepas` (modèle de biais sur les vraies pesées). Le Labo montre, dans « Ce que tu manges, d'après tes phrases » : apport moyen sur 28 jours (dès 7 jours de phrases) avec barre à 95 %, répartition par moment (le grignotage porte le non-dit), dernier jour clos à part (marge plus large), **écart global** libellé « portions plus grosses, apports non dits ou phrases un peu légères » (la balance ne sait pas dire lequel), écarts entre contextes (soir chez les beaux-parents, midi tupp…) avec niveau de preuve, seulement à partir de « piste ». Une carte résumée sous le bilan de la semaine en cours. Jamais de kcal sur Ce soir.
- **Sauvegarde et export** : `repas.json` dans la sauvegarde JSON (clé `repas`, import par fusion, une version plus récente ne défait pas le reste) et bouton « Exporter les phrases (repas.json) » ; l'export R ajoute en fin de ligne `kcal_phrase_*`, `obs_*`, `origine_*`, `pi_*` par moment, `apport_kcal/bas/haut`, `apport_<moment>`, `proteines_phrases_g`, `sel_soir_g`, `glucides_soir_g` ; **sans phrase, la table est identique à celle de la v1.17**. Aucune clé API dans ces fichiers.
- **Pré-cochage des taps** : le tag d'une phrase lue (lieu du midi, lieu du dîner, rab, dessert, alcool) devient une suggestion (coche « ✓ d'après ta phrase »). Un tap la valide, un autre la corrige ; **sans tap, rien n'est enregistré** (la question reste sans réponse). Rab « un peu » et dessert « petite part » restent au choix de Damien. Journal d'usage : `precochage` avec `issue=valide|corrige`.
- **Tranche 2** : protéines des phrases (jour complet seulement), sel et glucides du dîner dans l'export ; deux expositions du lendemain au Labo, « sel du dîner par 5 g » et « glucides du dîner par 50 g », **en excès sur la médiane de ses propres dîners** (dès 14 dîners lus, dîners avec un aliment non reconnu écartés) ; sous la cascade, une ligne « portions décrites » (écart entre les 4 premières et les 4 dernières semaines de phrases, dès 8 semaines), **sans toucher au « non expliqué »** (la mêler à la cascade serait circulaire : le modèle de biais est déjà conditionné par la balance).
- **Non simulé** : la tranche 2 (nutriments, expositions sel et glucides, ligne « portions »), le pré-cochage et les textes du Labo ne sont vérifiés que par des tests ciblés ; aucune simulation de couverture n'a été refaite. À regarder à l'usage, et au recalage R.
- **Reste pour Damien** : essai de la chaîne avec « Tester les modèles » ; conditions de Groq vérifiées ; regarder si l'apport affiché a l'air plausible après 7 à 10 jours de phrases.
- **Hors périmètre** : plats types, scan code-barres, offre payante.

### v1.19 — Cap lisible et projection
- **Ce que ça fait** : chaque bloc du bilan commence par une phrase en clair (gabarits fixes, pas de LLM), chiffres derrière « Détails » ; en haut du Cap, graphique de la tendance avec **cône de projection à 80 %**, jalons de 1 kg, objectif final facultatif ; libellé de l'écart global « phrases, montre ou non-dit ».
- **Écran** : Cap = graphique d'abord, puis trois chiffres avec fourchette (tendance, effort, levier) ; Réglages = « Poids cible (kg) », vide par défaut.
- **Règles tranchées** : jalons sur la tendance du poids, comptés depuis la tendance du 10/11 ; cône absent en rodage et en « pas lisible », avec une ligne qui dit pourquoi ; horizon 8 semaines, au-delà « trop loin pour dire » ; jalon franchi = une ligne factuelle au bilan à la clôture de la semaine, le premier passage reste ; objectif lointain = distance en kg, jamais de date ; appétit hors du cône ; kcal à 50 près, poids à 0,1 kg ; aucune notification.
- **Fini quand** : (1) chaque verdict produit sa phrase et chaque nombre de la phrase est celui calculé ; (2) le cône, les jalons et le poids cible s'affichent et se comportent comme ci-dessus ; (3) export identique sauf la colonne `jalon_franchi` ; (4) tests existants verts.
- **Avant de coder** : une seule simulation, la couverture de la bande à 80 % (la vraie date de passage du jalon tombe dans la bande 70 à 90 % du temps, à 4 et 8 semaines).
- **Hors périmètre** : design v2, section « IA et confidentialité », projection de la masse grasse.
- **v1.19 — codé le 29/11** : `labo/Projection.kt` (cône à 80 % sur 56 jours : niveau, effort des 14 derniers jours et son erreur, bruit du niveau ; absent en rodage, sans tendance ou « pas lisible », avec le motif en une ligne), `Jalons` (1 kg sous la tendance du départ, constatés sur la tendance **figée** à chaque clôture ; référence et jalons notés une fois dans l'objectif, le premier passage reste ; « Repartir » les efface, le poids cible reste), `labo/GabaritsBilan.kt` (une phrase par bloc du bilan, kcal à 50 près, kg à 0,1, aucun signe sur les kcal, « on ne sait pas encore dans quel sens » quand la marge contient zéro), `ui/TextesProjection.kt`. Écran : Cap = graphique d'abord (bascule 4 / 12 semaines, cône, jalons en traits fins, points aux jalons franchis, poids cible s'il tient dans l'échelle), puis trois chiffres avec fourchette 95 % ; bilan : phrase + « Détails » par bloc (le bloc « semaine qui vient » reste ouvert), ligne « Jalon franchi », « Les mots ? » ; Réglages : « Poids cible (kg) » (30 à 300, vide = rien). Écart global : « phrases, montre ou non-dit : on ne les sépare pas », kcal à 50 près. Export : colonne `jalon_franchi` en fin du bloc objectif (numéro le jour du premier passage, NA sinon), le reste identique. Journal : `cone_affiche`, `cone_trop_loin`, `cone_absent`, `jalon_franchi`, `objectif_saisi`, `periode_graphique`.
- **v1.19 — vérifié par test** : couverture de la bande à 80 % face à un monde simulé (effort −400 kcal/j, bruit réel) : entre 68 et 95 % à +28 et à +56 jours ; colonne `jalon_franchi`. **Non simulé** : le cône face à un effort qui change en cours de route (il suppose l'effort tenu), les jalons sur de vraies données, l'écran lui-même (à regarder sur l'APK). Choix à relire : la référence des jalons est la tendance **au départ de l'objectif** (`debut`), lue une fois à la première ouverture du Cap en v1.19.

### v1.20 — IA et confidentialité, relecture
- Réglages : section « IA et confidentialité » (clés, chaîne, « LLM coupé » : phrases gardées et lues à la réactivation, page « Ce qui sort du téléphone » sans le texte).
- Données : relecture après coup des aliments (− / = / +), lecture corrigée marquée « corrigée » (± 15 %), brute conservée et exportée.
- Ce soir, le dimanche : « semaine représentative ? » (normale / hors norme / pas sûr).
- **Fini quand** : on coupe le LLM et rien ne part ; une correction relance les kcal de la phrase ; la réponse du dimanche est enregistrée.

### Design v2 (après l'analyse R)
Tuiles cliquables avec mini-courbe, icônes Material, graphiques épurés (cône, effort dans son couloir, apport avec barres d'erreur, cascade, cartes thermiques neutres), bilan en 7 cartes balayables, Labo en sections repliées, thème qui suit le téléphone. Une couleur d'accent, jamais de rouge ni de vert de verdict ; niveau de preuve ○ piste · ◐ probable · ● solide, toujours avec le mot. À trancher avant : couleur et police, accessibilité, bibliothèque de graphiques.

### Plus tard
Calibration des quantités (petite × 0,7, grosse × 1,4) après 6 à 8 semaines de phrases, proposée au bilan à partir de « probable » ; décomposition de l'incertitude (Labo, repliée derrière « ? ») ; levier prescriptif hebdomadaire, après l'analyse R et 8 semaines de phrases.

## 4. Décisions qui tiennent
- Le total vient de la balance, la répartition vient des phrases. L'appli annonce **l'écart global** en kcal/j, jamais « tes phrases surestiment de X % » (non identifiable).
- Le LLM ne produit que du JSON ; il ne calcule aucun nombre ; seuls le texte de la phrase et son moment partent. Offre gratuite uniquement (risque Gemini accepté).
- Aucune clé API dans le repo, les secrets, la sauvegarde ou l'export.
- Pas de recalcul de l'allocation de tirage : les probabilités de départ restent fixes. Soir chargé = resservi ou alcool.
- L'appli propose, Damien valide ; rien ne s'ajuste seul. Ton factuel, sans jugement. Un pré-cochage n'est jamais une réponse tant qu'il n'est pas tapé.
- Fourchettes : 95 % partout, 80 % pour le cône (annoncé comme tel).
- CI : la branche de travail `lots-v1.18-v2` compile et teste à chaque push et dépose l'APK en artefact ; la release publique ne part que depuis `main` ou à la main (`workflow_dispatch`). Un échec des phrases ne coûte jamais le Labo (journal d'usage `repas_erreur`).

## 5. En attente
- **Recalage en R** : bruit réel de la balance, fluctuation du niveau, couplage de la correction par l'eau, cycle de la semaine, non-réponse informative.
- Pourquoi `gemini-3.8-flash` ne répond jamais : à lire dans le journal d'usage (`llm_essai`).
