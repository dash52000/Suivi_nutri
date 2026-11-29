package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.repas.DecisionFacteur
import io.github.dash52000.suivinutri.repas.FacteursQuantite
import io.github.dash52000.suivinutri.repas.Quantite
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Une proposition de facteur de portion, au bilan du dimanche (lot 5 A). [propose] est arrondi à 0,05 ; [bas] et [haut]
 * la marge à 95 % du facteur vrai (même échelle) ; [probabilite] que le facteur vrai diffère de [actuel] de plus de 10 %.
 */
class PropositionFacteur(
    val quantite: Quantite,
    val actuel: Double,
    val propose: Double,
    val bas: Double,
    val haut: Double,
    val probabilite: Double,
    val nRepas: Int,
) {
    val niveau: Niveau get() = if (probabilite >= Niveau.SOLIDE.seuil) Niveau.SOLIDE else Niveau.PROBABLE
}

/**
 * Quand proposer un autre facteur que 0,7 ou 1,4 (lot 5 A, décisions du 29/11) : au moins [REPAS_MIN] repas à ce tap,
 * au moins [JOURS_MIN] jours de phrases, probabilité d'un écart de plus de 10 % d'au moins « probable » (90 %), et pas
 * de réponse de Damien pour cette classe depuis [DELAI_JOURS] jours (adopter ou garder : on ne le redemande pas tout de
 * suite). Rien ne change sans son tap.
 */
object FacteursPortion {
    const val REPAS_MIN = 8
    const val JOURS_MIN = 42
    const val DELAI_JOURS = 28L
    const val PAS = 0.05

    private val PLAGE = mapOf(Quantite.PETITE to (0.30..0.95), Quantite.GROSSE to (1.05..2.50))

    fun arrondir(x: Double): Double = (x / PAS).roundToLong() * PAS

    fun proposer(res: ResultatBiais, facteurs: FacteursQuantite, decisions: List<DecisionFacteur>, aujourdhui: LocalDate): List<PropositionFacteur> {
        return listOf(Quantite.PETITE, Quantite.GROSSE).mapNotNull { q ->
            val e = res.facteurQuantite(q) ?: return@mapNotNull null
            choisir(q, e, facteurs.de(q), res.modele.nJours, decisions, aujourdhui)
        }
    }

    /** Les règles seules, sur une estimation donnée : null = rien à proposer pour cette classe. */
    fun choisir(
        q: Quantite,
        e: EstimationFacteur,
        actuel: Double,
        nJours: Int,
        decisions: List<DecisionFacteur>,
        aujourdhui: LocalDate,
    ): PropositionFacteur? {
        if (nJours < JOURS_MIN || e.nRepas < REPAS_MIN || e.probabiliteEcart < Niveau.PROBABLE.seuil) return null
        if (decisions.any { it.quantite == q && it.jour.isAfter(aujourdhui.minusDays(DELAI_JOURS)) }) return null
        val propose = arrondir(actuel * e.ratio)
        if (abs(propose - actuel) < PAS / 2 || propose !in PLAGE.getValue(q)) return null
        return PropositionFacteur(q, actuel, propose, actuel * e.bas, actuel * e.haut, e.probabiliteEcart, e.nRepas)
    }
}
