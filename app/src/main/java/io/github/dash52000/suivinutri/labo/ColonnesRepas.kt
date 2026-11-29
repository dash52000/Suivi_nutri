package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.data.EntreeJour
import io.github.dash52000.suivinutri.repas.ContenuRepas
import io.github.dash52000.suivinutri.repas.LectureRepas
import io.github.dash52000.suivinutri.repas.Moment
import io.github.dash52000.suivinutri.repas.Observation
import io.github.dash52000.suivinutri.repas.TableCiqual
import java.time.LocalDate
import java.util.Locale

/*
 * Colonnes des phrases dans la table d'analyse pour R (v1.18 B). En fin de ligne : le coach et les scripts R qui ne les
 * connaissent pas les ignorent. Sans phrase, la table reste identique à celle de la v1.17 (aucune colonne en plus).
 */

/**
 * Pour chaque moment : kcal lus de la phrase (0 pour « Rien », NA sans phrase), ce qui a été observé (decrit, rien, comme_dhab,
 * non_decrit), l'origine de la phrase (tiree, chargee, spontanee) et le π du tirage. Puis l'apport estimé du jour par le modèle
 * de biais (centre et barre à 95 %, par moment) quand il a tourné, et les nutriments des phrases (protéines du jour, sel et
 * glucides du dîner).
 */
class ColonnesRepas private constructor(private val parJour: Map<LocalDate, List<String>>) {

    fun cellules(jour: LocalDate): List<String> = parJour[jour] ?: VIDE

    companion object {
        private val MOMENTS = Moment.entries

        val ENTETE: List<String> =
            MOMENTS.flatMap { m -> listOf("kcal_phrase_${m.code}", "obs_${m.code}", "origine_${m.code}", "pi_${m.code}") } +
                listOf("apport_kcal", "apport_bas", "apport_haut") + MOMENTS.map { "apport_${it.code}" } +
                listOf("proteines_phrases_g", "sel_soir_g", "glucides_soir_g") +
                // v1.20 : relecture après coup. Le nombre de phrases du jour relues par Damien (±15 % d'un aliment) et les kcal
                // des phrases lues du jour telles que le LLM les a lues, sans correction : la lecture brute reste exportée.
                listOf("phrases_corrigees_n", "kcal_phrases_brutes") +
                // Lot 5 A : les facteurs de portion en vigueur (0,7 et 1,4 au départ), les mêmes sur toutes les lignes : les adoptions sont rétroactives.
                listOf("facteur_petite", "facteur_grosse")

        private val VIDE: List<String> = ENTETE.map { "NA" }

        private fun nombre(x: Double?, decimales: Int): String =
            x?.let { String.format(Locale.US, "%.${decimales}f", it) } ?: "NA"

        /** Null sans aucune phrase ni tirage : la table garde alors exactement ses colonnes d'avant. */
        fun construire(
            contenu: ContenuRepas,
            entrees: Map<LocalDate, EntreeJour>,
            table: TableCiqual,
            aujourdHui: LocalDate,
            synthese: SyntheseRepas?,
        ): ColonnesRepas? {
            if (contenu.phrases.isEmpty() && contenu.tirages.isEmpty()) return null
            val repas = ObservationsRepas.construire(contenu, entrees, table, aujourdHui).groupBy { it.jour }
            val nutriments = synthese?.nutriments ?: NutrimentsRepas.parJour(contenu, table)
            val extractions = contenu.extractions.groupBy { it.phraseId }.mapValues { (_, l) -> l.maxBy { it.horodatage } }
            val phrasesDuJour = contenu.phrases.groupBy { it.jour }
            val facteurs = contenu.facteurs()
            val jours = (repas.keys + nutriments.keys + (synthese?.jours?.keys ?: emptySet()) + phrasesDuJour.keys).toSortedSet()
            val resultat = HashMap<LocalDate, List<String>>()
            for (d in jours) {
                val cellules = ArrayList<String>(ENTETE.size)
                val duJour = repas[d].orEmpty().associateBy { it.moment }
                for (m in MOMENTS) {
                    val r = duJour[m]
                    cellules += nombre(r?.kcal, 0)
                    cellules += when (r?.observation) {
                        Observation.DECRIT -> "decrit"
                        Observation.RIEN -> "rien"
                        Observation.COMME_DHAB -> "comme_dhab"
                        Observation.NON_DECRIT -> "non_decrit"
                        null -> "NA"
                    }
                    cellules += r?.origine?.code ?: "NA"
                    cellules += nombre(r?.pi, 3)
                }
                val a = synthese?.jours?.get(d)
                cellules += nombre(a?.kcal, 0)
                cellules += nombre(a?.bas, 0)
                cellules += nombre(a?.haut, 0)
                MOMENTS.forEach { cellules += nombre(a?.kcalParMoment?.get(it), 0) }
                val n = nutriments[d]
                cellules += nombre(n?.proteinesG, 0)
                cellules += nombre(n?.selSoirG, 2)
                cellules += nombre(n?.glucidesSoirG, 0)
                val dujour = phrasesDuJour[d].orEmpty()
                cellules += if (dujour.isEmpty()) "NA" else dujour.count { it.corrections.isNotEmpty() }.toString()
                val brutes = dujour.mapNotNull { p ->
                    extractions[p.id]?.let { LectureRepas.lire(p.copy(corrections = emptyMap()), it, table, facteurs = facteurs)?.kcal }
                }
                cellules += nombre(brutes.takeIf { it.isNotEmpty() }?.sum(), 0)
                cellules += nombre(facteurs.petite, 2)
                cellules += nombre(facteurs.grosse, 2)
                resultat[d] = cellules
            }
            return ColonnesRepas(resultat)
        }
    }
}
