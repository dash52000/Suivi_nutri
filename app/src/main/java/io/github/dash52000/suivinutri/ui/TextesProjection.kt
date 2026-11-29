package io.github.dash52000.suivinutri.ui

import io.github.dash52000.suivinutri.labo.Cone
import io.github.dash52000.suivinutri.labo.DatesProjetees
import io.github.dash52000.suivinutri.labo.GabaritsBilan
import io.github.dash52000.suivinutri.labo.Intervalle
import io.github.dash52000.suivinutri.labo.Projection
import io.github.dash52000.suivinutri.labo.ResultatProjection
import java.time.LocalDate

/*
 * Ce que dit l'onglet Cap de la projection (v1.19). Texte pur, testé en local. Poids à 0,1 kg, kcal à 50 près ; la
 * projection est toujours « si tu tiens ce que tu tiens », jamais une promesse, et elle ne compte pas l'appétit.
 */
internal object TextesProjection {

    private fun jour(d: LocalDate): String = d.format(formatCourt)

    private fun fourchette(c: Cone, h: Int): String =
        "entre ${GabaritsBilan.kg(c.bas[h])} et ${GabaritsBilan.kg(c.haut[h])} kg"

    /** « Si tu tiens l'effort… ta tendance serait entre A et B kg dans 4 semaines, entre C et D dans 8 (fourchette à 80 %). » */
    fun cone(p: ResultatProjection): String {
        val c = p.cone ?: return p.motif ?: Projection.MOTIF_SANS_TENDANCE
        val effort = p.effort?.let { GabaritsBilan.effortEnMots(it) } ?: "au rythme des 2 dernières semaines"
        return "Si tu tiens ce rythme des 2 dernières semaines ($effort), ta tendance serait ${fourchette(c, 28)} dans 4 semaines, " +
            "${fourchette(c, Projection.HORIZON_JOURS)} dans 8 (fourchette à 80 %). La projection ne compte pas un changement d'appétit."
    }

    private fun entreDates(d: DatesProjetees): String {
        val tot = jour(d.tot!!)
        val tard = d.tard?.let { "le ${jour(it)}" } ?: "après 8 semaines"
        return "entre le $tot et $tard (au plus probable vers le ${jour(d.centre!!)}, fourchette à 80 %)"
    }

    /** Le prochain jalon de 1 kg : sa date entre deux bornes, « trop loin pour dire » au-delà de 8 semaines. */
    fun jalon(p: ResultatProjection): String? {
        val j = p.jalon ?: return null
        val niveau = "${GabaritsBilan.kg(j.niveauKg)} kg"
        return when {
            p.cone == null -> "Prochain jalon, $niveau : pas de date sans projection."
            j.dates.dicible -> "Prochain jalon, $niveau : ${entreDates(j.dates)}."
            else -> "Prochain jalon, $niveau : trop loin pour dire."
        }
    }

    /** Le poids cible : toujours la distance en kg ; une date seulement quand elle tombe dans les 8 semaines. */
    fun objectif(p: ResultatProjection): String? {
        val o = p.objectif ?: return null
        val cible = "${GabaritsBilan.kg(o.cibleKg)} kg"
        return when {
            o.resteKg <= 0 || GabaritsBilan.nul(o.resteKg) -> "Poids cible $cible : ta tendance y est."
            o.dates?.dicible == true -> "Poids cible $cible : encore ${GabaritsBilan.kg(o.resteKg)} kg, ${entreDates(o.dates)}."
            else -> "Poids cible $cible : encore ${GabaritsBilan.kg(o.resteKg)} kg."
        }
    }

    /** Les trois chiffres sous le graphique : (titre, valeur, fourchette). */
    fun tendance(niveau: Double?, se: Double?): Pair<String, String> =
        if (niveau == null) "—" to ""
        else "${nombre(niveau, 1)} kg" to (se?.let { "95 % : ${nombre(niveau - 1.96 * it, 1)} à ${nombre(niveau + 1.96 * it, 1)}" } ?: "")

    fun effort(e: Intervalle?): Pair<String, String> =
        if (e == null) "—" to "pas assez de pesées"
        else signe(e.estimation, 0, "kcal/j") to "95 % : ${signe(e.bas, 0, "")}à ${signe(e.haut, 0, "kcal/j")}".replace("  ", " ")
}
