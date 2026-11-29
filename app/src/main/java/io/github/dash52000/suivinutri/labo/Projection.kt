package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.data.EtatObjectif
import io.github.dash52000.suivinutri.data.JalonFranchi
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sqrt

/*
 * Projection de la tendance du poids (v1.19) : le modèle de Hall prolonge l'effort mesuré sur les 2 dernières semaines,
 * tenu tel quel, et la bande à 80 % porte l'incertitude du niveau, de l'effort et le bruit de la tendance. Jamais stockée :
 * recalculée à chaque ouverture. Jamais une promesse : « si tu tiens ce que tu tiens ».
 */

/** Le cône : un point par jour de 0 (aujourd'hui) à [Projection.HORIZON_JOURS]. [bas] est le côté plus léger, [haut] le plus lourd. */
data class Cone(
    val debut: LocalDate,
    val niveau: Double,
    val centre: List<Double>,
    val bas: List<Double>,
    val haut: List<Double>,
) {
    fun date(h: Int): LocalDate = debut.plusDays(h.toLong())
}

/** Quand la tendance passe sous un seuil : [tot] (bord léger de la bande), [centre], [tard] (bord lourd) ; null = pas dans l'horizon. */
data class DatesProjetees(val tot: LocalDate?, val centre: LocalDate?, val tard: LocalDate?) {
    /** Assez proche pour être dit : le centre passe dans l'horizon. */
    val dicible: Boolean get() = tot != null && centre != null
}

data class JalonProjete(val numero: Int, val niveauKg: Double, val dates: DatesProjetees)

/** [resteKg] ≤ 0 : la tendance est déjà au poids cible ou sous lui. [dates] seulement si le cible tombe dans l'horizon. */
data class ObjectifProjete(val cibleKg: Double, val resteKg: Double, val dates: DatesProjetees?)

data class ResultatProjection(
    /** Tendance du poids aujourd'hui et son erreur-type ; null sans tendance. */
    val niveau: Double?,
    val se: Double?,
    /** Effort des 2 dernières semaines, avec lequel le cône est calculé ; null quand il n'est pas lisible. */
    val effort: Intervalle?,
    val cone: Cone?,
    /** Pourquoi il n'y a pas de cône ; null quand il y en a un. */
    val motif: String?,
    /** Référence des jalons (tendance au départ de l'objectif, à 0,1 kg près). */
    val reference: Double?,
    val jalon: JalonProjete?,
    val objectif: ObjectifProjete?,
)

object Projection {

    const val HORIZON_JOURS = 56
    const val JOURS_EFFORT = 14

    /** Pesées retenues minimum sur les 14 jours de l'effort (3 par semaine, comme le verdict). */
    const val MIN_PESEES = 2 * Cap.MIN_PESEES

    /** 80 % : un quantile à 90 % d'un côté. */
    const val Z80 = Cap.Z90

    const val MOTIF_SANS_TENDANCE = "Pas de projection : pas encore de tendance du poids."
    const val MOTIF_RODAGE = "Pas de projection pendant le rodage : la tendance met environ 3 semaines à suivre un changement d'effort."
    const val MOTIF_PAS_LISIBLE = "Pas de projection : l'effort de ces 2 dernières semaines n'est pas encore lisible (peu de pesées, ou trop d'écart)."

    private fun arrondi(x: Double): Double = (x * 10).roundToLong() / 10.0

    private fun datesPour(seuil: Double, c: Cone): DatesProjetees {
        fun premier(serie: List<Double>): LocalDate? = serie.indexOfFirst { it <= seuil }.takeIf { it >= 0 }?.let { c.date(it) }
        return DatesProjetees(tot = premier(c.bas), centre = premier(c.centre), tard = premier(c.haut))
    }

    /** Prochain jalon sous la tendance actuelle : un multiple de 1 kg sous la référence, 1 si la tendance est au-dessus d'elle. */
    fun numeroSuivant(reference: Double, niveau: Double): Int {
        val perdu = reference - niveau
        return if (perdu < 0) 1 else floor(perdu).toInt() + 1
    }

    fun calculer(
        jours: List<JourLabo>,
        lis: Kalman.Lissage?,
        res: ResultatCap,
        etat: EtatObjectif,
        aujourdHui: LocalDate,
    ): ResultatProjection {
        val reference = Jalons.reference(res, etat)
        fun sans(motif: String, niveau: Double? = null, se: Double? = null): ResultatProjection {
            val obj = etat.poidsCible?.let { c -> niveau?.let { ObjectifProjete(c, it - c, null) } }
            val jalon = if (reference != null && niveau != null) {
                val k = numeroSuivant(reference, niveau)
                JalonProjete(k, reference - k, DatesProjetees(null, null, null))
            } else null
            return ResultatProjection(niveau, se, null, null, motif, reference, jalon, obj)
        }
        if (lis == null) return sans(MOTIF_SANS_TENDANCE)
        val iN = lis.index(aujourdHui) ?: (lis.n - 1)
        val niveau = lis.niveau(iN)
        val se = sqrt(lis.varNiveau(iN))
        val rodage = ChronoUnit.WEEKS.between(res.semaineDepart, Cap.debutSemaine(aujourdHui)) < Cap.SEMAINES_RODAGE
        if (rodage) return sans(MOTIF_RODAGE, niveau, se)
        val i0 = lis.index(res.semaineDepart) ?: return sans(MOTIF_SANS_TENDANCE, niveau, se)
        if (iN - JOURS_EFFORT < 0) return sans(MOTIF_PAS_LISIBLE, niveau, se)

        val parDate = jours.associateBy { it.date }
        val pesees = (0..JOURS_EFFORT).count { k ->
            val i = iN - k
            parDate[lis.date(i)]?.poids != null && i !in lis.ecartees
        }
        val mesure = Cap.mesure(lis, res.semaineDepart, lis.date(iN - JOURS_EFFORT), JOURS_EFFORT)
        if (mesure == null || pesees < MIN_PESEES) return sans(MOTIF_PAS_LISIBLE, niveau, se)

        val e = mesure.effort
        val seEffort = (e.haut - e.estimation) / Stats.Z975
        val ecartDepart = niveau - lis.niveau(i0)
        val varNiveau = lis.varNiveau(iN)
        val varDepart = lis.varNiveau(i0)
        val centre = ArrayList<Double>(HORIZON_JOURS + 1)
        val bas = ArrayList<Double>(HORIZON_JOURS + 1)
        val haut = ArrayList<Double>(HORIZON_JOURS + 1)
        for (h in 0..HORIZON_JOURS) {
            val g = 1 - exp(-Hall.EPS * h / Hall.RHO)
            val c = niveau + (e.estimation / Hall.EPS - ecartDepart) * g
            val v = varNiveau * (1 - g) * (1 - g) + (g / Hall.EPS) * (g / Hall.EPS) * seEffort * seEffort +
                g * g * varDepart + Kalman.Q_NIVEAU * h
            val sd = sqrt(v)
            centre += c; bas += c - Z80 * sd; haut += c + Z80 * sd
        }
        val cone = Cone(lis.date(iN), niveau, centre, bas, haut)

        val jalon = reference?.let {
            val k = numeroSuivant(it, niveau)
            JalonProjete(k, it - k, datesPour(it - k, cone))
        }
        val objectif = etat.poidsCible?.let { cible ->
            val reste = niveau - cible
            ObjectifProjete(cible, reste, if (reste > 0) datesPour(cible, cone).takeIf { it.dicible } else null)
        }
        return ResultatProjection(niveau, se, e, cone, null, reference, jalon, objectif)
    }
}

/**
 * Jalons de 1 kg sous la tendance du départ (v1.19). Un jalon est franchi quand la tendance de clôture d'une semaine finie,
 * lue avec ce qu'on savait ce dimanche-là, est sous lui : le premier passage reste, même si la tendance remonte ensuite.
 */
object Jalons {

    const val PAS_KG = 1.0
    private const val MAX_JALONS = 80

    /** Tendance du départ de l'objectif, à 0,1 kg près : celle qui est fixée dans l'objectif, sinon celle du lissage actuel. */
    fun reference(res: ResultatCap, etat: EtatObjectif): Double? =
        (etat.referenceKg ?: res.niveauAuDebut ?: res.niveauDepart)?.let { (it * 10).roundToLong() / 10.0 }

    /** Tous les jalons que les semaines finies permettent de constater, du premier au dernier. */
    fun constates(res: ResultatCap, reference: Double): List<JalonFranchi> {
        val finies = res.semainesFinies.filter { it.niveaux.isNotEmpty() }
        val resultat = ArrayList<JalonFranchi>()
        for (k in 1..MAX_JALONS) {
            val seuil = reference - k * PAS_KG
            val semaine = finies.firstOrNull { w -> w.niveaux.lastOrNull()?.let { it <= seuil } == true } ?: break
            val i = semaine.niveaux.indexOfFirst { it != null && it <= seuil }
            resultat += JalonFranchi(k, semaine.debut.plusDays(i.toLong()), semaine.debut.plusDays(7))
        }
        return resultat
    }

    /** Ceux que [deja] n'a pas encore : à noter dans l'objectif au bilan qui les constate. */
    fun nouveaux(res: ResultatCap, reference: Double, deja: Map<Int, JalonFranchi>): List<JalonFranchi> =
        constates(res, reference).filter { it.numero !in deja }

    /** Ceux du journal d'abord (le premier passage noté reste), complétés par les calculés. */
    fun tous(res: ResultatCap, reference: Double?, deja: Map<Int, JalonFranchi>): List<JalonFranchi> {
        val calcules = if (reference == null) emptyList() else constates(res, reference)
        return (calcules.associateBy { it.numero } + deja).values.sortedBy { it.numero }
    }
}
