package io.github.dash52000.suivinutri.labo

import java.time.LocalDate
import java.util.Random
import kotlin.math.sqrt

/** Ce qu'un levier est dans le bilan du dimanche (lot 5 C). [PROPOSE] : comme avant, sans avis. */
enum class RoleLevier { PROPOSE, RECOMMANDE, ALTERNATIVE, A_ESSAYER }

/** Pourquoi le bilan ne recommande aucun levier cette semaine (lot 5 C). Les leviers restent proposés, sans avis. */
enum class MotifSansLevier {
    /** L'effort de la semaine écoulée est déjà dans le couloir, ou plus fort. */
    RIEN_A_CHANGER,

    /** La semaine écoulée n'est pas lue (rodage, pas assez de pesées) : un doute sur les données n'est pas une consigne. */
    SEMAINE_NON_LUE,

    /** Aucun levier n'a un gain chiffré avec un lien au moins « probable » (ou direct) : on dit « à essayer ». */
    RIEN_DE_SOLIDE,
}

/** Les leviers de la semaine qui vient, dans l'ordre d'affichage : le recommandé d'abord, puis au plus deux autres. */
class Prescription(val leviers: List<PropositionLevier>, val motif: MotifSansLevier?)

/**
 * Un levier prescrit par semaine (lot 5 C, décisions du 29/11). Pour chaque levier :
 * `valeur = P(le lien existe) × effet (kcal/semaine, si tenu à chaque fois) × P(tenu | ton historique)`.
 *
 * - **P(lien)** : 1 pour un gain direct (rab, dessert, pas : arithmétique de ce que tu déclares) ; sinon la probabilité a
 *   posteriori du mécanisme du Labo (a priori sceptique, effet déjà rétréci vers zéro), et le levier n'est recommandé
 *   qu'à partir de « probable ». En dessous : « à essayer », dit comme tel.
 * - **P(tenu)** : l'adhérence des 14 derniers jours, tirée vers la moyenne de tous les leviers (4 observations fictives).
 * - **Le tirage** : échantillonnage de Thompson (le lien existe ou non, tiré selon sa probabilité ; P(tenu) tirée autour
 *   de sa valeur) ; le levier au plus grosse valeur tirée est recommandé. Deux leviers proches se partagent donc les
 *   semaines. Graine = le dimanche du bilan : un bilan se relit à l'identique.
 * - **Garde-fous** : un seul levier principal ; rien si l'effort de la semaine est déjà dans le couloir ou plus fort ;
 *   rien si la semaine n'est pas lue ; jamais un levier qui pousserait l'effort au-delà du couloir. Tu choisis toujours
 *   toi-même (le choix de la semaine et ses témoins ne changent pas) ; refuser le recommandé, c'est en taper un autre.
 */
object LeviersSemaine {
    const val PSEUDO_OBSERVATIONS = 4.0
    private const val PTENU_MIN = 0.02
    private const val PTENU_MAX = 0.98
    private val DIRECTS = setOf("Soir · pas de rab", "Soir · dessert évité ou gardé", Cap.LEVIER_PAS)

    /** Gain direct (sans lien du Labo) : les leviers dont le gain est ce que tu déclares. */
    fun direct(libelle: String): Boolean = libelle in DIRECTS

    private class Candidat(val p: PropositionLevier, val probLien: Double, val pTenu: Double, val ecartTypeTenu: Double) {
        val gain: Double get() = p.gainKcalSemaine ?: 0.0
        val recommandable: Boolean get() = gain > 0.0 && (probLien >= 1.0 || (p.preuve != null && p.preuve >= Niveau.PROBABLE))
        val valeur: Double get() = probLien * gain * pTenu
    }

    /**
     * [candidats] : tous les leviers chiffrables ou non, sans troncature. [proposesAvant] : la liste que le bilan montrait
     * jusqu'ici (les 3 premiers), reprise telle quelle quand rien n'est recommandé. [semaine] : la semaine écoulée.
     */
    fun prescrire(
        candidats: List<PropositionLevier>,
        proposesAvant: List<PropositionLevier>,
        mecanismes: List<ResultatMecanisme>,
        semaine: SemaineCap?,
        effortBas: Double,
        dimanche: LocalDate,
        n: Int = Cap.NB_PROPOSITIONS,
    ): Prescription {
        val verdict = semaine?.verdict
        if (verdict == null || verdict == Verdict.PAS_LISIBLE || verdict == Verdict.RODAGE) {
            return Prescription(proposesAvant, MotifSansLevier.SEMAINE_NON_LUE)
        }
        if (verdict == Verdict.DANS_LE_COULOIR || verdict == Verdict.PLUS_VITE) {
            return Prescription(proposesAvant, MotifSansLevier.RIEN_A_CHANGER)
        }
        val moyenne = candidats.mapNotNull { it.adherence }.takeIf { it.isNotEmpty() }?.average() ?: 0.5
        val cands = candidats.mapNotNull { p ->
            val adh = p.adherence ?: return@mapNotNull null
            val lien = if (direct(p.libelle)) 1.0 else mecanismes.firstOrNull {
                it.reflexe == p.libelle && it.niveau >= Niveau.PISTE && (it.ecart?.estimation ?: 0.0) < 0
            }?.probReduit ?: return@mapNotNull null
            val poids = p.nReponses + PSEUDO_OBSERVATIONS
            val pTenu = ((adh * p.nReponses + moyenne * PSEUDO_OBSERVATIONS) / poids).coerceIn(PTENU_MIN, PTENU_MAX)
            Candidat(p, lien, pTenu, sqrt(pTenu * (1 - pTenu) / (poids + 1)))
        }
        // Jamais un levier qui pousserait l'effort au-delà du couloir (effort en kcal/j, négatif ; [effortBas] est le plus fort).
        val effort = semaine.effort?.estimation
        val admissibles = cands.filter { it.recommandable && (effort == null || effort - it.gain / 7 >= effortBas) }
        val alea = Random(dimanche.toEpochDay() * 2654435761L + 12345L)
        val principal = admissibles.maxByOrNull { c ->
            val lien = if (alea.nextDouble() < c.probLien) 1.0 else 0.0
            val tenu = (c.pTenu + c.ecartTypeTenu * alea.nextGaussian()).coerceIn(PTENU_MIN, PTENU_MAX)
            lien * c.gain * tenu
        }
        val ordre = (cands - listOfNotNull(principal).toSet()).sortedByDescending { it.valeur }.map { it.p }
        val sans = candidats.filter { c -> cands.none { it.p === c } }.sortedBy { it.adherence ?: 1.0 }
        if (principal == null) {
            // Rien de recommandable : on propose quand même, en disant « à essayer » pour ce qui est chiffré.
            val essais = (cands.sortedByDescending { it.valeur }.map { it.p } + sans).take(n)
            return Prescription(essais.map { it.copy(role = RoleLevier.A_ESSAYER) }, MotifSansLevier.RIEN_DE_SOLIDE)
        }
        val autres = (ordre + sans).take(n - 1).map { it.copy(role = RoleLevier.ALTERNATIVE) }
        return Prescription(listOf(principal.p.copy(role = RoleLevier.RECOMMANDE, pTenu = principal.pTenu, valeurKcalSemaine = principal.valeur)) + autres, null)
    }
}
