package io.github.dash52000.suivinutri.ui

import io.github.dash52000.suivinutri.labo.MotifSansLevier
import io.github.dash52000.suivinutri.labo.PropositionLevier
import io.github.dash52000.suivinutri.labo.RoleLevier
import kotlin.math.roundToLong

/*
 * Le levier de la semaine, en mots (lot 5 C). Texte pur, testé en local. Ton factuel : une recommandation n'est pas une
 * consigne, Damien tape le levier qu'il veut ; jamais de « il faut », jamais de reproche sur ce qui n'a pas été tenu.
 */
internal object TextesLevier {

    private fun cinquantaine(x: Double): Double = (x / 50.0).roundToLong() * 50.0 + 0.0

    /** La ligne au-dessus du levier, selon son rôle ; null pour un levier proposé sans avis. */
    fun role(p: PropositionLevier): String? = when (p.role) {
        RoleLevier.RECOMMANDE -> "Cette semaine, le plus utile semble :"
        RoleLevier.ALTERNATIVE -> "Sinon :"
        RoleLevier.A_ESSAYER -> "À essayer (pas assez sûr pour être recommandé) :"
        RoleLevier.PROPOSE -> null
    }

    /**
     * Ce que vaut le levier recommandé : le gain s'il était tenu à chaque fois, puis ce qu'on peut en attendre vu ce que
     * Damien tient d'habitude, avec le niveau du lien quand il y en a un.
     */
    fun detailRecommande(p: PropositionLevier): String? {
        val gain = p.gainKcalSemaine?.takeIf { it > 0 } ?: return null
        val tenu = p.pTenu
        val attendu = p.valeurKcalSemaine
        return buildString {
            append("≈ ${nombre(cinquantaine(gain), 0)} kcal/semaine de moins s'il est tenu à chaque fois")
            if (tenu != null && attendu != null) {
                append(" ; vu ce que tu tiens d'habitude (${pourcent(tenu)} des fois), on peut en attendre ≈ ${nombre(cinquantaine(attendu), 0)}")
            }
            p.preuve?.let { append(" (lien ${it.avecSymbole()})") }
            append(".")
        }
    }

    /** La raison pour laquelle rien n'est recommandé, en une phrase. */
    fun sansLevier(m: MotifSansLevier): String = when (m) {
        MotifSansLevier.RIEN_A_CHANGER ->
            "Rien à changer cette semaine : ton effort est déjà dans le couloir, ou plus fort. Tu peux quand même choisir un levier."
        MotifSansLevier.SEMAINE_NON_LUE ->
            "La semaine écoulée n'est pas assez lue (rodage ou pas assez de pesées) : je ne recommande aucun levier. Tu peux en choisir un quand même."
        MotifSansLevier.RIEN_DE_SOLIDE ->
            "Aucun levier n'a de lien assez net pour que je le recommande : ceux-ci sont seulement à essayer."
    }
}
