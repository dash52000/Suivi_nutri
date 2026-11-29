package io.github.dash52000.suivinutri.ui

import io.github.dash52000.suivinutri.labo.DecompositionMarge
import io.github.dash52000.suivinutri.labo.Intervalle
import io.github.dash52000.suivinutri.labo.LigneContexte
import io.github.dash52000.suivinutri.labo.PropositionFacteur
import io.github.dash52000.suivinutri.labo.SyntheseRepas
import io.github.dash52000.suivinutri.repas.Moment
import io.github.dash52000.suivinutri.repas.Quantite
import kotlin.math.abs
import kotlin.math.roundToLong

/*
 * Ce que le Labo et le bilan disent des phrases (v1.18 B). Texte pur, sans Compose : testé en local.
 * Les kcal sont une information, jamais un verdict : pas de « trop », pas de « bien », pas de couleur de jugement.
 * Les valeurs sont arrondies à 50 kcal (v1.19) : plus précis que la barre à 95 % serait mensonger.
 */
internal object TextesRepas {

    private fun cinquantaine(x: Double): Double = (x / 50.0).roundToLong() * 50.0 + 0.0

    fun kcal(x: Double): String = nombre(cinquantaine(x), 0)

    private fun signeKcal(x: Double): String = signe(cinquantaine(x), 0, "kcal/j")

    fun moyenne(s: SyntheseRepas): String? = s.moyenne?.let {
        "En moyenne sur ${s.nJoursMoyenne} jours : ${kcal(it.estimation)} kcal/j (entre ${kcal(it.bas)} et ${kcal(it.haut)}, à 95 %)."
    }

    /** « Matin 410 · Midi 720 · Soir 860 · Grignotage et non-dit 150 », en kcal/j. */
    fun repartition(s: SyntheseRepas): String? = s.parMoment?.let { p ->
        Moment.entries.joinToString(" · ") { m ->
            val nom = if (m == Moment.GRIGNOTAGE) "Grignotage et non-dit" else m.code.replaceFirstChar { it.uppercase() }
            "$nom ${kcal(p[m] ?: 0.0)}"
        }
    }

    fun hier(s: SyntheseRepas): String? = s.dernierJour?.let {
        "Le ${it.jour.format(formatCourt)} : ${kcal(it.kcal)} kcal (entre ${kcal(it.bas)} et ${kcal(it.haut)}). " +
            "Un jour seul se lit avec une marge large : la moyenne dit plus."
    }

    /**
     * L'écart entre ce que décrivent les phrases et ce que voit la balance, sans dire laquelle des deux se trompe
     * (v1.19 : phrases, montre ou non-dit, on ne sépare pas).
     */
    fun ecartGlobal(e: Intervalle): String {
        val bornes = "(entre ${signeKcal(e.bas)} et ${signeKcal(e.haut)})"
        return when {
            e.bas > 0 -> "La balance voit environ ${kcal(e.estimation)} kcal/j de plus que ce que tes phrases décrivent $bornes : " +
                "portions plus grosses, apports non dits ou phrases un peu légères. Phrases, montre ou non-dit : on ne les sépare pas."
            e.haut < 0 -> "La balance voit environ ${kcal(abs(e.estimation))} kcal/j de moins que ce que tes phrases décrivent $bornes : " +
                "portions plus petites que tu ne l'écris, ou phrases un peu généreuses. Phrases, montre ou non-dit : on ne les sépare pas."
            else -> "Tes phrases et la balance s'accordent : écart ${signeKcal(e.estimation)} $bornes, pas distinguable de zéro."
        }
    }

    fun contexte(l: LigneContexte): String {
        val sens = if (l.ecartPct > 0) "plus lourds" else "plus légers"
        return "${l.libelle} : repas $sens que ta phrase ne le dit, d'environ ${nombre(abs(l.ecartPct), 0)} % de plus ou de moins que " +
            "les autres du même moment · ${l.niveau.avecSymbole()} (${l.nRepas} repas)"
    }

    /** La part « portions » : ce que les phrases disent des repas, entre les 4 premières et les 4 dernières semaines. */
    fun portions(e: Intervalle): String =
        "Portions décrites dans tes phrases : ${signeKcal(e.estimation)} entre tes premières et tes dernières 4 semaines " +
            "(entre ${signeKcal(e.bas)} et ${signeKcal(e.haut)}). C'est ce que tu écris, pas la perte mesurée : " +
            "elle est dans la cascade ci-dessus, et cette ligne ne change pas le « non expliqué »."

    /**
     * « D'où vient la marge » (lot 5 B) : une ligne par source, la plus grosse d'abord, en pourcentage entier de la
     * variance de l'écart global. Information, pas un conseil.
     */
    fun margeEcart(d: DecompositionMarge): List<String> =
        d.parts.sortedByDescending { it.second }.map { (s, p) -> "${s.libelle} : ${Math.round(p * 100)} %" }

    /** Un facteur de portion, en deux décimales au plus : « 1,4 », « 1,25 ». */
    fun facteur(x: Double): String = nombre(x, 2).let { if (it.contains(',') || it.contains('.')) it.trimEnd('0').trimEnd(',', '.') else it }

    /** La proposition du bilan (lot 5 A) : ce que disent les repas, avec leur niveau en toutes lettres et leur marge. */
    fun propositionFacteur(p: PropositionFacteur): String {
        val classe = if (p.quantite == Quantite.GROSSE) "grosses" else "petites"
        return "Tes $classe portions semblent valoir × ${facteur(p.propose)} plutôt que × ${facteur(p.actuel)} " +
            "(${p.niveau.avecSymbole()}, marge × ${facteur(p.bas)} à × ${facteur(p.haut)}, d'après ${p.nRepas} repas). " +
            "Rien ne change sans ton tap ; adopté, ça vaut aussi pour les repas passés."
    }

    const val AIDE_MARGE =
        "La marge à 95 % de l'écart vient de cinq sources de bruit. Chaque part dit quelle fraction de la variance de " +
            "l'écart elle explique, les cinq faisant 100 %. Seul le bruit de la balance est mesuré sur tes pesées ; les " +
            "quatre autres reposent sur les hypothèses du modèle (marges de tes phrases, variabilité des repas non " +
            "décrits, grignotage caché, eau et erreurs de la montre). Un ordre de grandeur, pas une mesure."

    /** Pourquoi il n'y a pas (encore) d'apport, ou null. */
    fun absence(s: SyntheseRepas): String? = if (s.moyenne == null) s.message else null

    const val AIDE =
        "Le total vient de la balance (ta dépense et la variation du poids) ; la répartition vient de tes phrases. Les phrases " +
            "décrivent ce que tu dis avoir mangé, pas toujours ce que tu as mangé : l'appli ajuste ses chiffres sur ce que la " +
            "balance voit, avec une marge à 95 %. Le grignotage porte aussi ce que tu n'as pas dit. Les kcal sont une " +
            "information, pas un verdict, et ne sortent jamais de l'écran Ce soir."
}
