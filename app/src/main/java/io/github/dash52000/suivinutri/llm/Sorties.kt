package io.github.dash52000.suivinutri.llm

import java.time.LocalDate
import java.time.OffsetDateTime

/*
 * « Ce qui sort du téléphone » (v1.20) : ce que le journal d'usage sait des envois à un fournisseur d'IA, jamais le texte.
 * Le journal ne garde que le fournisseur, le modèle, l'issue et la durée de chaque essai (pas la phrase) ; cette page ne
 * fait que les compter par jour. Texte pur : testé en local.
 */

data class JourSorties(val jour: LocalDate, val gemini: Int, val groq: Int, val tests: Int) {
    val phrases: Int get() = gemini + groq
}

data class ResumeSorties(val jours: List<JourSorties>, val total: Int, val dernier: LocalDate?)

object Sorties {

    /** Ces issues n'ont atteint aucun serveur (pas de clé, modèle sauté, hors ligne, temps imparti épuisé avant l'appel) : rien n'est parti. */
    private val SANS_ENVOI = setOf(Issue.SANS_CLE.code, Issue.FOURNISSEUR_SAUTE.code, Issue.HORS_LIGNE.code, Issue.BUDGET_EPUISE.code)

    private fun champs(detail: String): Map<String, String> =
        detail.split(';').mapNotNull { kv -> kv.indexOf('=').takeIf { it > 0 }?.let { kv.substring(0, it) to kv.substring(it + 1) } }.toMap()

    /**
     * [csv] : le journal d'usage (`horodatage,evenement,detail`). Compte, par jour depuis [depuis], les essais de lecture
     * (`llm_essai`) qui ont atteint un serveur, par fournisseur, et les essais du bouton « Tester les modèles »
     * (`llm_test`, une phrase fixe, jamais une des tiennes). Les lignes illisibles sont ignorées.
     */
    fun resumer(csv: String, depuis: LocalDate): ResumeSorties {
        class Compte(var gemini: Int = 0, var groq: Int = 0, var tests: Int = 0)
        val parJour = sortedMapOf<LocalDate, Compte>()
        for (ligne in csv.lineSequence()) {
            val a = ligne.indexOf(',')
            val b = if (a < 0) -1 else ligne.indexOf(',', a + 1)
            if (a < 0 || b < 0) continue
            val evenement = ligne.substring(a + 1, b)
            if (evenement != "llm_essai" && evenement != "llm_test") continue
            val jour = runCatching { OffsetDateTime.parse(ligne.substring(0, a)).toLocalDate() }.getOrNull() ?: continue
            if (jour.isBefore(depuis)) continue
            val f = champs(ligne.substring(b + 1))
            if (f["issue"] in SANS_ENVOI) continue
            val c = parJour.getOrPut(jour) { Compte() }
            if (evenement == "llm_test") c.tests++
            else if (f["fournisseur"] == "groq") c.groq++ else c.gemini++
        }
        val jours = parJour.map { (j, c) -> JourSorties(j, c.gemini, c.groq, c.tests) }
        return ResumeSorties(jours.asReversed(), jours.sumOf { it.phrases }, jours.lastOrNull { it.phrases > 0 }?.jour)
    }
}
