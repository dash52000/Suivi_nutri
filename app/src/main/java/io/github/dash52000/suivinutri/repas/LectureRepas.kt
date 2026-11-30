package io.github.dash52000.suivinutri.repas

import io.github.dash52000.suivinutri.llm.ExtractionLue
import io.github.dash52000.suivinutri.llm.Lecture
import io.github.dash52000.suivinutri.llm.LectureJson
import io.github.dash52000.suivinutri.llm.TagsLus

/**
 * Ce qu'une phrase donne une fois lue (étape 6). Recalculé à chaque appel depuis le JSON brut de l'extraction, la table
 * CIQUAL et le tap de quantité : jamais stocké (SPEC section 6), donc tout suit si le prompt ou la table change.
 *
 * [kcal] et [sigma] : somme des lignes reconnues et marge du repas (`Estimation.repas`) ; null = aucune ligne reconnue,
 * le repas reste « non décrit ». Les kcal n'atteignent jamais l'écran Ce soir (décision du 29/10) : elles servent au
 * petit-déj habituel ici, au biais, au bilan et au Labo ensuite.
 * [ligneStandard] : au moins un aliment est revenu en portion « standard » (le LLM n'a pas lu de quantité) : l'écran
 * propose alors petite · normale · grosse. Calculé sur ce que le LLM a écrit, donc il reste vrai après le tap.
 */
data class RepasLu(
    val aliments: List<AlimentExtrait>,
    val boissons: List<BoissonExtraite>,
    val kcal: Double?,
    val sigma: Double?,
    val nonReconnus: List<String>,
    val ligneStandard: Boolean,
    val tags: TagsLus,
    val confiance: Confiance,
    /** Au moins un aliment a été relu après coup (−15 % ou +15 %) : la lecture est marquée « corrigée » (v1.20). */
    val corrigee: Boolean = false,
)

object LectureRepas {

    /**
     * Phrase + extraction + table → [RepasLu], ou null si le JSON brut n'est plus lisible (ne devrait pas arriver : il a
     * été validé avant d'être stocké ; une version future du schéma pourrait le rendre illisible).
     * [nComparables] et [ecartDetecte] viennent du modèle de biais (marge des phrases spontanées) ; sans effet sur une
     * phrase tirée ou chargée.
     */
    fun lire(
        phrase: PhraseRepas,
        extraction: Extraction,
        table: TableCiqual,
        nComparables: Int = 0,
        ecartDetecte: Boolean = false,
        facteurs: FacteursQuantite = FacteursQuantite.DEPART,
    ): RepasLu? {
        val lue = lueDe(extraction) ?: return null
        val confiance = Confiance.depuisCode(lue.confiance)
        val quantite = phrase.quantite

        val aliments = lue.aliments.flatMap { a ->
            var portion = PortionSource.depuisCode(a.portionSource)
            var grammes = a.grammes
            // Le tap ne touche que les lignes « standard » (voir Quantite) ; « normale » ne change rien.
            if (portion == PortionSource.STANDARD && quantite != null && quantite != Quantite.NORMALE) {
                grammes *= facteurs.de(quantite)
                portion = if (quantite == Quantite.PETITE) PortionSource.PETITE else PortionSource.GROSSE
            }
            // v1.20 : relecture après coup, ± 15 % des grammes lus ; l'extraction brute n'est pas touchée.
            val delta = phrase.corrections[Corrections.cle(a.nom)] ?: 0
            if (delta != 0) grammes *= Corrections.facteur(delta)
            val ligne = Estimation.aliment(table, a.nom, grammes, portion, confiance, phrase.origine, a.moment, a.rab, nComparables, ecartDetecte)
            // Deuxième passe (30/11) : un plat sans ligne CIQUAL est remplacé par ses ingrédients, qui repassent par CIQUAL.
            val ingredients = if (ligne.kcal == null) decomposer(extraction, a, grammes, phrase, confiance, table, nComparables, ecartDetecte) else null
            ingredients ?: listOf(ligne)
        }
        val corrigee = lue.aliments.any { (phrase.corrections[Corrections.cle(it.nom)] ?: 0) != 0 } ||
            aliments.any { (phrase.corrections[Corrections.cle(it.nom)] ?: 0) != 0 }
        val boissons = lue.boissons.map { b ->
            Estimation.boisson(table, b.nom, b.format, b.degre, confiance, phrase.origine, nComparables, ecartDetecte)
        }
        val repas = Estimation.repas(aliments, boissons)
        return RepasLu(
            aliments = aliments,
            boissons = boissons,
            kcal = repas?.first,
            sigma = repas?.second,
            nonReconnus = Estimation.nonReconnus(aliments, boissons),
            ligneStandard = lue.aliments.any { it.portionSource == "standard" },
            tags = lue.tags,
            confiance = confiance,
            corrigee = corrigee,
        )
    }

    /**
     * Les ingrédients d'un plat non reconnu, d'après la décomposition stockée avec l'extraction (même nom de plat), ou null
     * sans décomposition lisible. Les proportions sont celles du LLM ; la somme est ramenée aux [grammes] du plat (tap de
     * quantité et correction du plat compris), donc la règle des parts reste valable. Chaque ingrédient repasse par CIQUAL ;
     * un ingrédient encore inconnu reste « non reconnu » (une seule décomposition, pas de boucle). Marge : portion
     * « standard » (le LLM a composé le plat de tête). Une correction ± 15 % sur un ingrédient s'applique à lui seul.
     */
    private fun decomposer(
        extraction: Extraction,
        plat: io.github.dash52000.suivinutri.llm.AlimentLu,
        grammes: Double,
        phrase: PhraseRepas,
        confiance: Confiance,
        table: TableCiqual,
        nComparables: Int,
        ecartDetecte: Boolean,
    ): List<AlimentExtrait>? {
        val brute = extraction.decompositions.firstOrNull { Corrections.cle(it.nom) == Corrections.cle(plat.nom) } ?: return null
        val ingredients = (LectureJson.lire(brute.jsonBrut) as? Lecture.Valide)?.extraction?.aliments ?: return null
        val somme = ingredients.sumOf { it.grammes }
        if (ingredients.isEmpty() || somme <= 0.0 || !somme.isFinite()) return null
        return ingredients.map { ing ->
            var g = ing.grammes * grammes / somme
            val delta = phrase.corrections[Corrections.cle(ing.nom)] ?: 0
            if (delta != 0) g *= Corrections.facteur(delta)
            Estimation.aliment(table, ing.nom, g, PortionSource.STANDARD, confiance, phrase.origine, plat.moment, plat.rab, nComparables, ecartDetecte)
        }
    }

    private fun lueDe(extraction: Extraction): ExtractionLue? =
        (LectureJson.lire(extraction.jsonBrut) as? Lecture.Valide)?.extraction
}
