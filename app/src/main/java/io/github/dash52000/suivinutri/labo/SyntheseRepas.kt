package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.data.EntreeJour
import io.github.dash52000.suivinutri.repas.ApportJour
import io.github.dash52000.suivinutri.repas.ContenuRepas
import io.github.dash52000.suivinutri.repas.LectureRepas
import io.github.dash52000.suivinutri.repas.Moment
import io.github.dash52000.suivinutri.repas.RepasLu
import io.github.dash52000.suivinutri.repas.TableCiqual
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sqrt

/*
 * Ce que le bilan, le Labo et l'export montrent des phrases (lot v1.18 B, fin + tranche 2). Aucune dépendance Android.
 *
 * Le total vient de la balance, la répartition vient des phrases : l'apport journalier est celui du modèle de biais
 * (`ApportsCalcules`), conditionné par toutes les pesées. L'appli annonce l'écart global en kcal/j, jamais un pourcentage
 * de surestimation des phrases (décision du 26/11, option A). Les kcal ne sortent jamais de l'écran Ce soir.
 */

// ---------------------------------------------------------------------------------------------------------------
// Nutriments des phrases (tranche 2)
// ---------------------------------------------------------------------------------------------------------------

/**
 * Nutriments d'un jour d'après les phrases lues (CIQUAL, pour 100 g). [proteinesG] : seulement si matin, midi et soir sont
 * tous lus (sinon la somme serait un morceau de journée) ; [selSoirG] et [glucidesSoirG] : la phrase du soir seule, ce que
 * le corps reçoit avant la pesée du lendemain. [partiel] : au moins un aliment ou une boisson non reconnu dans ce qui sert.
 * Jamais affichés sur Ce soir.
 */
data class NutrimentsJour(
    val proteinesG: Double?,
    val selSoirG: Double?,
    val glucidesSoirG: Double?,
    val partiel: Boolean,
)

object NutrimentsRepas {

    private class Somme(var prot: Double = 0.0, var gluc: Double = 0.0, var sel: Double = 0.0, var partiel: Boolean = false) {
        operator fun plusAssign(o: Somme) { prot += o.prot; gluc += o.gluc; sel += o.sel; partiel = partiel || o.partiel }
    }

    private fun somme(lu: RepasLu, table: TableCiqual): Somme {
        val s = Somme(partiel = lu.nonReconnus.isNotEmpty())
        fun ajoute(code: String?, grammes: Double) {
            val a = code?.let { table.parCode(it) } ?: return
            s.prot += (a.proteinesG ?: 0.0) * grammes / 100.0
            s.gluc += (a.glucidesG ?: 0.0) * grammes / 100.0
            s.sel += (a.selG ?: 0.0) * grammes / 100.0
        }
        lu.aliments.forEach { ajoute(it.codeCiqual, it.grammes) }
        // Une boisson pèse à peu près son volume (1 ml ≈ 1 g).
        lu.boissons.forEach { ajoute(it.codeCiqual, it.millilitres ?: 0.0) }
        return s
    }

    /** Dîners lus nécessaires pour fixer l'« habitude » (médiane) du sel et des glucides du soir. */
    const val MIN_DINERS = 14

    /**
     * Ajoute aux [jours] le sel et les glucides du dîner en excès sur la médiane des dîners lus (0 si dans la norme), pour
     * les expositions du lendemain du Labo. Les dîners où un aliment n'est pas reconnu comptent pour inconnus : le sel
     * serait sous-estimé. Inchangé sous [MIN_DINERS] dîners.
     */
    fun enrichir(jours: List<JourLabo>, nutriments: Map<LocalDate, NutrimentsJour>): List<JourLabo> {
        val sains = nutriments.filterValues { !it.partiel && it.selSoirG != null && it.glucidesSoirG != null }
        if (sains.size < MIN_DINERS) return jours
        fun mediane(l: List<Double>): Double = l.sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }
        val mSel = mediane(sains.values.map { it.selSoirG!! })
        val mGluc = mediane(sains.values.map { it.glucidesSoirG!! })
        return jours.map { j ->
            val n = sains[j.date] ?: return@map j
            j.copy(selSoirExcesG = maxOf(0.0, n.selSoirG!! - mSel), glucidesSoirExcesG = maxOf(0.0, n.glucidesSoirG!! - mGluc))
        }
    }

    fun parJour(contenu: ContenuRepas, table: TableCiqual): Map<LocalDate, NutrimentsJour> {
        val extraction = contenu.extractions.groupBy { it.phraseId }.mapValues { (_, l) -> l.maxBy { it.horodatage } }
        val facteurs = contenu.facteurs()
        val resultat = HashMap<LocalDate, NutrimentsJour>()
        for ((jour, phrases) in contenu.phrases.groupBy { it.jour }) {
            val parMoment = HashMap<Moment, Somme>()
            for (p in phrases) {
                val lu = extraction[p.id]?.let { LectureRepas.lire(p, it, table, facteurs = facteurs) } ?: continue
                if ((lu.kcal ?: 0.0) <= 0.0) continue
                parMoment.getOrPut(p.moment) { Somme() } += somme(lu, table)
            }
            if (parMoment.isEmpty()) continue
            val complet = listOf(Moment.MATIN, Moment.MIDI, Moment.SOIR).all { it in parMoment }
            val soir = parMoment[Moment.SOIR]
            val tout = Somme().also { t -> parMoment.values.forEach { t += it } }
            resultat[jour] = NutrimentsJour(
                proteinesG = if (complet) tout.prot else null,
                selSoirG = soir?.sel,
                glucidesSoirG = soir?.gluc,
                partiel = (if (complet) tout.partiel else false) || (soir?.partiel ?: false),
            )
        }
        return resultat
    }
}

// ---------------------------------------------------------------------------------------------------------------
// Synthèse
// ---------------------------------------------------------------------------------------------------------------

/** Un écart entre contextes (« soir chez les beaux-parents ») : deviation du biais du contexte autour de son moment, en log. */
data class LigneContexte(
    val etiquette: String,
    val libelle: String,
    val nRepas: Int,
    /** Écart relatif en % : exp(δ) − 1 (repas plus lourds que les phrases ne le disent, par rapport aux autres du moment). */
    val ecartPct: Double,
    val niveau: Niveau,
    val prob: Double,
)

data class SyntheseRepas(
    val nPhrases: Int,
    /** Jours de la fenêtre d'estimation (premier jour avec un repas → hier). */
    val nJoursFenetre: Int,
    val debut: LocalDate?,
    val fin: LocalDate?,
    /** Apport moyen sur [nJoursMoyenne] jours (28 au plus, 7 au moins), barre à 95 %. */
    val moyenne: Intervalle?,
    val nJoursMoyenne: Int,
    /** Répartition de cette moyenne par moment (le grignotage porte aussi l'apport non dit). */
    val parMoment: Map<Moment, Double>?,
    /** Le dernier jour clos, seul (barre plus large). */
    val dernierJour: ApportJour?,
    /** Écart global (kcal/j) sur les mêmes jours : ce que la balance voit en plus ou en moins de ce que décrivent les repas. */
    val ecartGlobal: Intervalle?,
    val contextes: List<LigneContexte>,
    /** Variation des portions décrites entre les 28 premiers et les 28 derniers jours de la fenêtre (kcal/j), null avant 56 jours. */
    val variationPortions: Intervalle?,
    val jours: Map<LocalDate, ApportJour>,
    val nutriments: Map<LocalDate, NutrimentsJour>,
    /** Pourquoi il n'y a pas (encore) d'apport : pas assez de pesées, de jours… Null quand tout est calculé. */
    val message: String?,
    /** Lot 5 B : d'où vient la marge de l'écart global (parts de variance, hypothèses du modèle) ; null si non calculable. */
    val margeEcart: DecompositionMarge? = null,
    /** Lot 5 A : facteurs de portion que les repas à tap petite / grosse suggèrent de changer (jamais appliqués sans le tap de Damien). */
    val propositionsFacteurs: List<PropositionFacteur> = emptyList(),
) {
    companion object {
        const val JOURS_MOYENNE = 28
        const val JOURS_MIN = 7
        const val JOURS_PORTIONS = 28

        /** Probabilité normale centrée réduite (Abramowitz et Stegun 7.1.26). */
        internal fun phi(z: Double): Double {
            val x = abs(z) / sqrt(2.0)
            val t = 1.0 / (1.0 + 0.3275911 * x)
            val erf = 1.0 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-x * x)
            return if (z >= 0) 0.5 * (1.0 + erf) else 0.5 * (1.0 - erf)
        }

        /**
         * Null sans aucune phrase ni tirage (l'appli reste celle de la v1.17). Sinon une synthèse, avec un [message] quand le
         * modèle ne peut pas tourner (moins de 2 pesées dans la fenêtre, pas de dépense de la montre).
         */
        fun calculer(
            contenu: ContenuRepas,
            entrees: Map<LocalDate, EntreeJour>,
            table: TableCiqual,
            jours: List<JourLabo>,
            aujourdHui: LocalDate,
        ): SyntheseRepas? {
            if (contenu.phrases.isEmpty() && contenu.tirages.isEmpty()) return null
            val nutriments = NutrimentsRepas.parJour(contenu, table)
            val repas = ObservationsRepas.construire(contenu, entrees, table, aujourdHui)
            fun vide(message: String) = SyntheseRepas(
                contenu.phrases.size, 0, null, null, null, 0, null, null, null, emptyList(), null, emptyMap(), nutriments, message,
            )
            if (repas.none { it.observation != io.github.dash52000.suivinutri.repas.Observation.NON_DECRIT }) {
                return vide("Pas encore de phrase lue sur un jour clos.")
            }
            val res = BiaisRepas.estimer(repas, Labo.observationsBalance(jours, aujourdHui), aujourdHui)
                ?: return vide("Pas assez de pesées ou de dépense de la montre sur la période des phrases : réessaie dans quelques jours.")
            val calc = ApportsRepas.calculer(res)
            val dates = calc.jours
            val n = min(JOURS_MOYENNE, dates.size)
            val fin = dates.last()
            val moyenne = if (n >= JOURS_MIN) calc.moyenne(fin, n) else null
            val parJour = dates.mapNotNull { d -> calc.jour(d)?.let { d to it } }.toMap()
            val parMoment = if (n >= JOURS_MIN) {
                val recents = (0 until n).mapNotNull { parJour[fin.minusDays(it.toLong())] }
                Moment.entries.associateWith { m -> recents.map { it.kcalParMoment[m] ?: 0.0 }.average() }
            } else null
            return SyntheseRepas(
                nPhrases = contenu.phrases.size,
                nJoursFenetre = dates.size,
                debut = dates.first(),
                fin = fin,
                moyenne = moyenne,
                nJoursMoyenne = n,
                parMoment = parMoment,
                dernierJour = parJour[fin],
                ecartGlobal = if (n >= JOURS_MIN) res.ecartGlobal(n) else null,
                contextes = contextes(res),
                variationPortions = variationPortions(res),
                jours = parJour,
                nutriments = nutriments,
                message = if (n < JOURS_MIN) "Moyenne sur 4 semaines dès $JOURS_MIN jours de phrases (là : ${dates.size})." else null,
                // Un échec de cette décomposition ne coûte jamais le reste de la synthèse.
                margeEcart = if (n >= JOURS_MIN) runCatching { res.decomposerEcartGlobal(n) }.getOrNull() else null,
                propositionsFacteurs = runCatching { FacteursPortion.proposer(res, contenu.facteurs(), contenu.decisions, aujourdHui) }.getOrDefault(emptyList()),
            )
        }

        /** Écart de chaque contexte à son moment (δ du modèle), avec son niveau de preuve ; seuls les contextes assez vus. */
        fun contextes(res: ResultatBiais): List<LigneContexte> {
            val m = res.modele
            val actifs = m.jours.flatMap { it.repas }.filter { !it.rien }
            return m.etiquettes.withIndex().map { (k, nom) ->
                val poids = DoubleArray(m.nParam).also { it[3 + k] = 1.0 }
                val (delta, sd) = res.combinaison(poids)
                val moment = if (nom.startsWith("${Moment.MIDI.code}:")) 0 else 1
                val n1 = actifs.count { it.iCtx == k }
                val n0 = actifs.count { it.iMoment == moment && it.iCtx != k }
                val prob = if (sd > 0) phi(abs(delta) / sd) else 0.5
                LigneContexte(nom, ObservationsRepas.libelleEtiquette(nom), n1, (exp(delta) - 1.0) * 100.0, Mecanismes.niveau(prob, n1, n0), prob)
            }.sortedByDescending { it.prob }
        }

        /**
         * Les portions décrites (apport du modèle sans le non-dit u) : moyenne des [JOURS_PORTIONS] derniers jours moins moyenne des
         * [JOURS_PORTIONS] premiers, avec l'incertitude sur les paramètres (méthode delta). Null sous 2 × [JOURS_PORTIONS] jours.
         * Ce n'est pas la perte depuis le départ de l'objectif : les phrases ne couvrent pas les 4 semaines d'avant.
         */
        fun variationPortions(res: ResultatBiais): Intervalle? {
            val m = res.modele
            val t = m.nJours
            if (t < 2 * JOURS_PORTIONS) return null
            val et = res.etat
            val uKcal = ModeleBiais.ECHELLE_U * res.theta[m.iU]
            var valeur = 0.0
            val grad = DoubleArray(m.nParam)
            fun fenetre(debut: Int, signe: Double) {
                for (s in debut until debut + JOURS_PORTIONS) {
                    valeur += signe * (et.f[s] - uKcal) / JOURS_PORTIONS
                    for (j in 0 until m.nParam) if (j != m.iU) grad[j] += signe * et.jacF[s][j] / JOURS_PORTIONS
                }
            }
            fenetre(t - JOURS_PORTIONS, 1.0)
            fenetre(0, -1.0)
            var v = 0.0
            for (i in 0 until m.nParam) for (j in 0 until m.nParam) v += grad[i] * res.covariance[i][j] * grad[j]
            val e = Stats.Z975 * sqrt(maxOf(0.0, v))
            return Intervalle(valeur, valeur - e, valeur + e)
        }
    }
}
