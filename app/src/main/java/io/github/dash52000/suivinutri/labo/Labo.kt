package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.data.EntreeJour
import io.github.dash52000.suivinutri.data.Portions
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.sqrt

/** Une journée vue par le labo : données Health Connect + réponses du questionnaire. */
data class JourLabo(
    val date: LocalDate,
    val poids: Double? = null,
    val kcal: Double? = null,
    val sommeilMin: Long? = null,
    val entree: EntreeJour? = null,
    /** Séance démarrée entre 10 h et 14 h 59 ; null si Health Connect n'a rien pour ce jour. */
    val seanceMidi: Boolean? = null,
    /** Heure locale de la pesée (0 à 23). */
    val heurePesee: Int? = null,
    /** Séance d'endurance d'au moins [Labo.LONGUE_SORTIE_MIN] minutes ; null si Health Connect n'a rien lu. */
    val longueSortie: Boolean? = null,
    val minutesSeances: Long? = null,
    /** Nombre de séances du jour (hors marches) ; null si Health Connect n'a rien lu. */
    val nbSeances: Int? = null,
    /** Séances de renfo du jour (v1.12). */
    val nbRenfos: Int? = null,
    /** Pas de la montre, et sans ceux des séances (v1.10) ; null sans autorisation ou sans donnée. */
    val pasTotal: Long? = null,
    val pasHorsSport: Long? = null,
    /** Composition de la balance (bio-impédance) : taux de graisse en %, masses en kg. */
    val graissePct: Double? = null,
    val masseMaigreHcKg: Double? = null,
    val eauKg: Double? = null,
    val osKg: Double? = null,
    val sourcePoids: String? = null,
    /**
     * Phrases du dîner (v1.18 B, tranche 2) : sel et glucides au-dessus de ce que le dîner contient d'habitude (médiane de
     * ses propres dîners), en g, 0 pour un dîner dans la norme ; null sans phrase du soir lue ou avant 14 dîners lus.
     */
    val selSoirExcesG: Double? = null,
    val glucidesSoirExcesG: Double? = null,
) {
    /** Masse grasse du jour : poids × taux de graisse. */
    val masseGrasse: Double? get() = if (poids != null && graissePct != null) poids * graissePct / 100 else null

    /** Masse maigre du jour : poids − masse grasse (eau, muscle, glycogène, os). */
    val masseMaigre: Double? get() = masseGrasse?.let { poids!! - it }
}

/** Comment les apports d'une semaine ont été estimés. */
enum class Methode(val libelle: String) {
    POIDS("variation du poids × 8 840 kcal/kg (Hall)"),
    COMPOSITION("masse grasse × 9 440 + masse maigre × 1 816 kcal/kg"),
}

/** Tendances de la composition au dernier jour. */
data class ResumeComposition(
    val date: LocalDate,
    val graisseKg: Double,
    val graisseSe: Double,
    val maigreKg: Double,
    val maigreSe: Double,
) {
    val graissePct: Double get() = 100 * graisseKg / (graisseKg + maigreKg)
}

data class PointPoids(
    val date: LocalDate,
    val brut: Double?,
    val tendance: Double,
    val seTendance: Double,
    /** Pesée écartée par le Kalman (aberrante). */
    val ecartee: Boolean,
    val apresMidi: Boolean,
    /** Pesée corrigée de l'eau du jour (null si la balance n'a pas mesuré l'eau). brut − corrigé = part de l'eau. */
    val corrige: Double? = null,
    /** v1.16 : correction de la selle retirée de la pesée (négative pour une pesée après la selle), null sinon. */
    val selle: Double? = null,
) {
    /** Écart de la pesée (corrigée de la selle) à la tendance, null sans pesée ou si elle a été écartée. */
    val ecart: Double? get() = if (brut == null || ecartee) null else brut - (selle ?: 0.0) - tendance

    /** Part de l'écart due à l'eau : 0,73 × (eau du jour − tendance de l'eau). */
    val partEau: Double? get() = if (ecart == null || corrige == null) null else brut!! - corrige
}

/**
 * Apports estimés d'une semaine (ou des jours écoulés de la semaine en cours) : dépense moyenne mesurée par la
 * montre + énergie stockée ou déstockée ÷ nombre de jours, avec IC 95 %. [debut] = premier jour de la période
 * (un dimanche depuis la v1.13 pour les semaines complètes).
 */
data class SemaineApports(
    val debut: LocalDate,
    val depenseMoyenne: Double,
    val deltaTendanceKg: Double,
    val apports: Intervalle,
    val nbPesees: Int,
    val nbJoursDepense: Int,
    val enCours: Boolean,
    val nbJours: Int,
    val methode: Methode = Methode.POIDS,
    val deltaGraisseKg: Double? = null,
    val deltaMaigreKg: Double? = null,
) {
    val apportsEstimes: Double get() = apports.estimation
}

/**
 * Effet d'une exposition du jour J sur l'écart de la pesée à la tendance. [j1] (avec IC), [j2], [j3] : estimations
 * brutes de la régression. Depuis la v1.14, l'affichage utilise l'a posteriori ([post1], [post2], [post3]) avec un
 * a priori sceptique centré sur zéro, et un niveau de preuve comme les réflexes.
 */
data class EffetLendemain(
    val libelle: String,
    val n1: Int,
    val n0: Int,
    val j1: Intervalle?,
    val j2: Double?,
    val j3: Double?,
    val post1: Intervalle? = null,
    val post2: Double? = null,
    val post3: Double? = null,
    /** Probabilité a posteriori que l'exposition fasse monter la pesée du lendemain. */
    val probMonte: Double? = null,
    val niveau: Niveau = Niveau.AUCUN,
    /** Niveau d'un effet à la baisse. */
    val niveauInverse: Niveau = Niveau.AUCUN,
)

/**
 * Une exposition (nuit courte, alcool la veille, séance) et sa fréquence d'issue (rab, dessert). Depuis la v1.14,
 * [ecart] est l'écart a posteriori (bêta-binomial, a priori sceptique, comme les réflexes).
 */
data class EffetCroise(
    val exposition: String,
    val reference: String,
    val issue: String,
    val n1: Int,
    val n0: Int,
    val p1: Double?,
    val p0: Double?,
    val ecart: Intervalle?,
    /** Probabilité a posteriori que l'exposition augmente l'issue. */
    val probAugmente: Double? = null,
    val niveau: Niveau = Niveau.AUCUN,
    val niveauInverse: Niveau = Niveau.AUCUN,
    /** Test direct du mécanisme d'un réflexe, le jour même (ex. pris ton temps → rab). */
    val mecanisme: Boolean = false,
)

data class Qualite(
    val joursRenseignes28: Int,
    /** Poids du lendemain : jours sans réponse − jours renseignés. Positif = signe de NA non aléatoires. */
    val ecartSansReponse: Intervalle?,
    val nSans: Int,
    val nAvec: Int,
)

/** Une ligne du calendrier des réflexes. */
data class LigneCalendrier(val libelle: String, val scores: List<Double?>) {
    /** Somme des scores (un « à moitié » compte pour 0,5) sur les jours renseignés. */
    val tenus: Double get() = scores.filterNotNull().sum()
    val repondus: Int get() = scores.count { it != null }
}

data class ResultatLabo(
    val poids: List<PointPoids>,
    val composition: ResumeComposition? = null,
    val semaines: List<SemaineApports>,
    /**
     * Les 7 derniers jours : pesée d'il y a 7 jours → pesée de ce matin ([SemaineApports.debut] = premier jour,
     * [SemaineApports.enCours] = vrai). Null sans assez de données.
     */
    val septDerniersJours: SemaineApports? = null,
    val lendemain: List<EffetLendemain>,
    val croises: List<EffetCroise>,
    val qualite: Qualite,
    /** Tendance du poids (corrigée de l'eau), calculée une seule fois et partagée avec le Cap (v1.11). */
    val lissage: Kalman.Lissage? = null,
    /** Mécanismes des réflexes en probabilités bayésiennes, à lieu de dîner égal (v1.12). */
    val mecanismes: List<ResultatMecanisme> = emptyList(),
    /** v1.14 : semaine type (balance et soirs), origine de l'écart du jour, graisse et maigre dans le temps. */
    val balanceParJour: List<JourType> = emptyList(),
    val soirsParJour: List<SoirType> = emptyList(),
    val origineEcart: OrigineEcart? = null,
    val serieComposition: List<PointComposition> = emptyList(),
    /** v1.15 : cascade depuis le départ de l'objectif, et sur les 4 dernières semaines. */
    val cascadeDepart: Cascade? = null,
    val cascadeMois: Cascade? = null,
    /** v1.16 : pesée et selle (correction appliquée et niveaux de preuve). */
    val selle: Selle.Modele? = null,
)

object Labo {

    /**
     * Densité d'une variation de poids : ρ de Hall (v1.13, au lieu de la règle des 7 700). La dépense est mesurée
     * par la montre, donc le terme ε de Hall (la dépense qui baisse avec le poids) y est déjà : seul ρ sert ici.
     */
    const val KCAL_PAR_KG = Hall.RHO

    /** Densités énergétiques de Kevin Hall (2008) : 39,5 MJ/kg de graisse, 7,6 MJ/kg de masse maigre. */
    const val KCAL_PAR_KG_GRAISSE = 9440.0
    const val KCAL_PAR_KG_MAIGRE = 1816.0
    const val MIN_MESURES_COMPOSITION = 3
    const val MIN_GROUPE = 5
    const val NUIT_COURTE_MIN = 390L
    const val LONGUE_SORTIE_MIN = 75L

    /**
     * A priori sceptique du lendemain (v1.14) : effet centré sur zéro, écart-type de 0,3 kg pour un oui franc
     * (rab, dessert, beaux-parents, longue sortie) et 0,1 kg par unité d'alcool. Voir SimulationLendemainTest.
     */
    const val TAU_LENDEMAIN = 0.15
    const val TAU_LENDEMAIN_ALCOOL = 0.03

    /** Régression du lendemain : au moins 15 jours complets, retard de Newey-West de 2 jours. */
    const val MIN_JOURS_REGRESSION = 15
    private const val RETARD_JOURS = 2
    private const val KCAL_JOUR_MIN = 800.0

    /** Profondeur du graphe du poids. */
    const val JOURS_AFFICHES = 90L

    /**
     * Sans sommeil ni séance, une journée sous 2 000 kcal est une journée sans montre : Garmin n'y compte que
     * le métabolisme de base (1 565 ou 1 675 kcal dans l'export du 10/11/2026, 83 journées).
     */
    const val KCAL_SANS_MONTRE = 2000.0

    /**
     * Balance (analyse R du 10/11/2026, jours consécutifs) : quand l'eau mesurée dépasse sa tendance de 1 kg,
     * le poids monte de 0,73 kg et la masse grasse affichée baisse de 0,8 kg.
     */
    const val EAU_VERS_POIDS = 0.73
    const val EAU_VERS_GRAISSE = 0.8

    /** Corrélation des erreurs graisse / maigre de la balance : −0,75 brute, −0,15 après correction par l'eau. */
    const val RHO_COMPARTIMENTS_BRUT = -0.75
    const val RHO_COMPARTIMENTS_CORRIGE = -0.15

    // ---------- Codage des réponses ----------

    private fun EntreeJour.rep(id: String): String? = reponses[id]

    private val SCORE_TEMPS = mapOf("oui" to 1.0, "a_moitie" to 0.5, "non" to 0.0)
    private val SCORE_ASSIETTE = mapOf("oui" to 1.0, "en_partie" to 0.5, "non" to 0.0) // « pas possible » : NA

    /**
     * Score de chaque réflexe un jour donné : 1 = tenu, 0,5 = à moitié, 0 = pas tenu, null = sans objet
     * ou sans réponse. Dans l'ordre de la journée.
     */
    val reflexes: List<Pair<String, (EntreeJour) -> Double?>> = listOf(
        "Midi · lentement" to { e: EntreeJour -> e.rep("midi_temps")?.let { SCORE_TEMPS[it] } },
        "Midi · sans écran" to { e: EntreeJour ->
            when (e.rep("midi_ecran")) { "non" -> 1.0; "oui" -> 0.0; else -> null }
        },
        "Midi · assiette ½ ¼ ¼" to { e: EntreeJour -> e.rep("midi_assiette")?.let { SCORE_ASSIETTE[it] } },
        "Soir · boîtes posées" to { e: EntreeJour ->
            when (e.rep("boites")) { "oui" -> 1.0; "non" -> 0.0; else -> null }
        },
        "Soir · assiette ½ ¼ ¼" to { e: EntreeJour -> e.rep("assiette")?.let { SCORE_ASSIETTE[it] } },
        "Soir · lentement" to { e: EntreeJour -> e.rep("temps")?.let { SCORE_TEMPS[it] } },
        "Soir · pas de rab" to { e: EntreeJour ->
            when (e.rep("resservi")) { "non" -> 1.0; "un_peu" -> 0.5; "oui" -> 0.0; else -> null }
        },
        "Soir · dessert évité ou gardé" to { e: EntreeJour ->
            when (e.rep("dessert")) { "non", "tupp" -> 1.0; "petite" -> 0.5; "normale" -> 0.0; else -> null }
        },
        "Soir · tupp remplis" to { e: EntreeJour ->
            when (e.rep("tupp")) { "oui" -> 1.0; "non" -> 0.0; else -> null }
        },
    )

    private fun rab(e: EntreeJour?): Boolean? = when (e?.rep("resservi")) {
        "un_peu", "oui" -> true; "non" -> false; else -> null
    }

    private fun dessertPris(e: EntreeJour?): Boolean? = when (e?.rep("dessert")) {
        "petite", "normale" -> true; "non", "tupp" -> false; else -> null
    }

    private fun alcool(e: EntreeJour?): Boolean? = when (e?.rep("alcool")) {
        "oui" -> true; "aucun" -> false; else -> null
    }

    private fun beauxParents(e: EntreeJour?): Boolean? = when (e?.rep("diner")) {
        "beaux_parents" -> true; "maison", "ailleurs" -> false; else -> null
    }

    /** Unités d'alcool d'un jour renseigné, null si la question est sans réponse. */
    private fun unites(e: EntreeJour?): Double? {
        if (e == null) return null
        return when (e.rep("alcool")) {
            "oui" -> if (e.boissons.isEmpty()) null else e.unitesAlcool
            "aucun" -> 0.0
            else -> null
        }
    }

    /** Unités d'alcool d'un jour renseigné (null sans réponse, ou « oui » sans boisson saisie). */
    fun unitesDuJour(e: EntreeJour?): Double? = unites(e)

    // ---------- Protéines (v1.11) ----------

    const val ID_WHEY = "whey"
    const val ID_OEUFS = "oeufs"
    const val ID_VIANDE = "viande"

    private fun nombrePortions(code: String?): Int? = code?.removeSuffix("+")?.toIntOrNull()

    /**
     * Protéines du jour estimées en grammes (whey, œufs, viande / poisson) ; null si l'une des trois questions est
     * sans réponse. Laitages et légumineuses ne sont pas comptés : sous-estimation systématique.
     */
    fun proteinesG(e: EntreeJour?, p: Portions = Portions()): Double? {
        if (e == null) return null
        val whey = nombrePortions(e.rep(ID_WHEY)) ?: return null
        val oeufs = nombrePortions(e.rep(ID_OEUFS)) ?: return null
        val viande = nombrePortions(e.rep(ID_VIANDE)) ?: return null
        return whey * p.whey + oeufs * p.oeuf + viande * p.viande
    }

    // ---------- Poids ----------

    /** Pesée retenue d'un jour (non écartée par le Kalman). */
    private fun peseeRetenue(lis: Kalman.Lissage, parDate: Map<LocalDate, JourLabo>, d: LocalDate): Double? {
        val i = lis.index(d) ?: return null
        if (i in lis.ecartees) return null
        return parDate[d]?.poids
    }

    /**
     * Dépense retenue d'un jour : null si elle manque, si elle est sous [KCAL_JOUR_MIN], ou si la montre n'a
     * visiblement pas été portée (ni sommeil ni séance, et moins de [KCAL_SANS_MONTRE]).
     */
    fun kcalRetenue(j: JourLabo): Double? {
        val k = j.kcal ?: return null
        if (k < KCAL_JOUR_MIN) return null
        if (j.sommeilMin == null && (j.minutesSeances ?: 0L) == 0L && k < KCAL_SANS_MONTRE) return null
        return k
    }

    /** Lissage d'une série journalière, du premier point jusqu'à aujourd'hui. */
    private fun lisserSerie(
        points: List<Pair<JourLabo, Double>>,
        aujourdHui: LocalDate,
        parametres: Kalman.Parametres,
        variance: (JourLabo) -> Double,
    ): Kalman.Lissage {
        val tries = points.sortedBy { it.first.date }
        val debut = tries.first().first.date
        val n = ChronoUnit.DAYS.between(debut, maxOf(aujourdHui, tries.last().first.date)).toInt() + 1
        val mesures = tries.map { (j, v) -> Kalman.Pesee(ChronoUnit.DAYS.between(debut, j.date).toInt(), v, variance(j)) }
        return Kalman.lisser(debut, n, mesures, parametres)
    }

    /** Tendance de l'eau mesurée par la balance. Null avec moins de [MIN_MESURES_COMPOSITION] mesures. */
    fun lissageEau(jours: List<JourLabo>, aujourdHui: LocalDate): Kalman.Lissage? {
        val mesures = jours.filter { it.eauKg != null }
        if (mesures.size < MIN_MESURES_COMPOSITION) return null
        return lisserSerie(mesures.map { it to it.eauKg!! }, aujourdHui, Kalman.EAU) { Kalman.EAU.variance(it.heurePesee) }
    }

    /**
     * Écart de l'eau du jour à sa tendance, pour chaque jour où l'eau est mesurée et n'a pas été écartée comme
     * aberrante. Positif = plus d'eau que d'habitude (repas salé, glycogène plein) : le poids est gonflé et la
     * balance sous-estime la graisse.
     */
    fun ecartsEau(
        jours: List<JourLabo>,
        aujourdHui: LocalDate,
        eau: Kalman.Lissage? = lissageEau(jours, aujourdHui),
    ): Map<LocalDate, Double> {
        if (eau == null) return emptyMap()
        return jours.mapNotNull { j ->
            val e = j.eauKg ?: return@mapNotNull null
            val i = eau.index(j.date) ?: return@mapNotNull null
            if (i in eau.ecartees) null else j.date to e - eau.niveau(i)
        }.toMap()
    }

    /** Poids corrigé de l'eau du jour ; le poids brut quand l'eau n'est pas mesurée. */
    fun poidsCorrige(j: JourLabo, ecartEau: Double?): Double? =
        j.poids?.let { if (ecartEau != null) it - EAU_VERS_POIDS * ecartEau else it }

    /** Masse grasse corrigée de l'eau du jour ; la masse grasse de la balance quand l'eau n'est pas mesurée. */
    fun graisseCorrigee(j: JourLabo, ecartEau: Double?): Double? =
        j.masseGrasse?.let { if (ecartEau != null) it + EAU_VERS_GRAISSE * ecartEau else it }

    /**
     * Lissage de Kalman de toutes les pesées, de la première jusqu'à aujourd'hui. Null sans pesée.
     * Les jours où la balance mesure l'eau, la pesée est corrigée de l'écart de l'eau à sa tendance et compte
     * deux fois plus. Depuis la v1.16, la pesée est aussi corrigée de la selle ([Selle]) : sa correction est retirée
     * et sa variance ajoutée à celle de la pesée.
     */
    fun lissage(
        jours: List<JourLabo>,
        aujourdHui: LocalDate,
        ecarts: Map<LocalDate, Double> = ecartsEau(jours, aujourdHui),
        corrections: Map<LocalDate, Selle.Correction> = correctionsSelle(jours, modeleSelle(jours, aujourdHui, ecarts)),
    ): Kalman.Lissage? {
        val pesees = jours.filter { it.poids != null }
        if (pesees.isEmpty()) return null
        return lisserSerie(
            pesees.map { it to poidsCorrige(it, ecarts[it.date])!! - (corrections[it.date]?.kg ?: 0.0) },
            aujourdHui, Kalman.POIDS,
        ) { j ->
            (if (ecarts[j.date] != null) Kalman.POIDS_CORRIGE else Kalman.POIDS).variance(j.heurePesee) +
                (corrections[j.date]?.variance ?: 0.0)
        }
    }

    /**
     * Modèle de la selle (v1.16) : écarts des pesées corrigées de l'eau à une première tendance qui ignore la selle,
     * expliqués par la selle du matin et le soir de la veille. L'a priori seul sans pesée.
     */
    fun modeleSelle(
        jours: List<JourLabo>,
        aujourdHui: LocalDate,
        ecarts: Map<LocalDate, Double> = ecartsEau(jours, aujourdHui),
    ): Selle.Modele {
        val parDate = jours.associateBy { it.date }
        val veilles = jours.mapNotNull { Selle.copieux(it.entree) }
        // Sans aucun matin « après » ou « sans selle », rien à estimer : l'a priori, sans relisser.
        if (jours.none { it.poids != null && Selle.etat(it.entree).let { e -> e == Selle.Etat.APRES || e == Selle.Etat.SANS } }) {
            return Selle.estimer(emptyList(), veilles)
        }
        // Deux passes : la première tendance ignore la selle (elle est tirée vers le bas par les matins « après »),
        // la seconde part de la tendance corrigée. Simulation : biais de l'écart après / avant divisé par deux environ.
        var corrections = emptyMap<LocalDate, Selle.Correction>()
        var modele = Selle.A_PRIORI
        repeat(PASSES_SELLE) {
            val lis = lissage(jours, aujourdHui, ecarts, corrections) ?: return Selle.A_PRIORI
            val residus = jours.mapNotNull { j ->
                val i = lis.index(j.date) ?: return@mapNotNull null
                if (j.poids == null || i in lis.ecartees) return@mapNotNull null
                // Écart de la pesée brute (non corrigée de la selle) à la tendance.
                j.date to poidsCorrige(j, ecarts[j.date])!! - lis.niveau(i)
            }.toMap()
            modele = Selle.estimer(Selle.lignes(residus) { parDate[it]?.entree }, veilles)
            corrections = correctionsSelle(jours, modele)
        }
        return modele
    }

    private const val PASSES_SELLE = 2

    /** Correction de la selle de chaque matin qui en a une (« après » ou « sans selle »). */
    fun correctionsSelle(jours: List<JourLabo>, modele: Selle.Modele): Map<LocalDate, Selle.Correction> {
        val parDate = jours.associateBy { it.date }
        return jours.mapNotNull { j ->
            if (j.poids == null) return@mapNotNull null
            Selle.correction(modele, j.entree, parDate[j.date.minusDays(1)]?.entree)?.let { j.date to it }
        }.toMap()
    }

    /**
     * Lissages de la masse grasse et de la masse maigre, sur la même grille de jours.
     * [corriges] : jours dont la composition a été corrigée par l'eau.
     */
    class Compartiments(val graisse: Kalman.Lissage, val maigre: Kalman.Lissage, val corriges: Set<LocalDate>)

    /**
     * Null tant qu'il y a moins de [MIN_MESURES_COMPOSITION] jours avec poids et taux de graisse.
     * Graisse corrigée par l'eau quand elle est mesurée ; maigre = poids − graisse corrigée.
     */
    fun compartiments(
        jours: List<JourLabo>,
        aujourdHui: LocalDate,
        ecarts: Map<LocalDate, Double> = ecartsEau(jours, aujourdHui),
        corrections: Map<LocalDate, Selle.Correction> = correctionsSelle(jours, modeleSelle(jours, aujourdHui, ecarts)),
    ): Compartiments? {
        val mesures = jours.filter { it.masseGrasse != null }
        if (mesures.size < MIN_MESURES_COMPOSITION) return null
        fun corrige(j: JourLabo) = ecarts[j.date] != null
        val graisse = mesures.map { it to graisseCorrigee(it, ecarts[it.date])!! }
        // v1.16 : la selle n'est ni de la graisse ni du muscle, mais elle compte dans le « maigre » de la balance.
        fun selle(j: JourLabo) = corrections[j.date]?.kg ?: 0.0
        return Compartiments(
            graisse = lisserSerie(graisse, aujourdHui, Kalman.GRAISSE) { j ->
                (if (corrige(j)) Kalman.GRAISSE_CORRIGEE else Kalman.GRAISSE).variance(j.heurePesee)
            },
            maigre = lisserSerie(graisse.map { (j, g) -> j to j.poids!! - selle(j) - g }, aujourdHui, Kalman.MAIGRE) { j ->
                (if (corrige(j)) Kalman.MAIGRE_CORRIGEE else Kalman.MAIGRE).variance(j.heurePesee)
            },
            corriges = mesures.filter { corrige(it) }.map { it.date }.toSet(),
        )
    }

    // ---------- Analyse complète ----------

    /**
     * v1.18 B : ce que la balance et la montre disent, jour par jour, pour le modèle de biais des repas ([BiaisRepas]).
     * Pesées retenues (non écartées par le Kalman), corrigées de l'eau et de la selle comme pour la tendance, avec
     * leur variance ; dépense retenue de chaque jour ([kcalRetenue]).
     */
    fun observationsBalance(jours: List<JourLabo>, aujourdHui: LocalDate): ObservationsBalance {
        val tries = jours.sortedBy { it.date }
        val ecarts = ecartsEau(tries, aujourdHui)
        val corrections = correctionsSelle(tries, modeleSelle(tries, aujourdHui, ecarts))
        val lis = lissage(tries, aujourdHui, ecarts, corrections)
        val pesees = if (lis == null) emptyList() else tries.mapNotNull { j ->
            if (j.poids == null) return@mapNotNull null
            val i = lis.index(j.date) ?: return@mapNotNull null
            if (i in lis.ecartees) return@mapNotNull null
            val c = corrections[j.date]
            PeseeJour(
                j.date,
                poidsCorrige(j, ecarts[j.date])!! - (c?.kg ?: 0.0),
                (if (ecarts[j.date] != null) Kalman.POIDS_CORRIGE else Kalman.POIDS).variance(j.heurePesee) + (c?.variance ?: 0.0),
            )
        }
        val depenses = tries.mapNotNull { j -> kcalRetenue(j)?.let { j.date to it } }.toMap()
        return ObservationsBalance(pesees, depenses)
    }

    /**
     * [reflexesPerso] : questions ajoutées par l'utilisateur, avec leur score (1 = tenu, 0 = pas tenu),
     * analysées comme les réflexes intégrés.
     */
    fun analyser(
        jours: List<JourLabo>,
        aujourdHui: LocalDate,
        reflexesPerso: List<Pair<String, (EntreeJour) -> Double?>> = emptyList(),
        /** Questions en pause : les effets croisés qui en dépendent ne sont ni calculés ni comptés (v1.11). */
        enPause: Set<String> = emptySet(),
        /** Dimanche de départ de l'objectif, pour la cascade (v1.15) ; sans lui, pas de cascade. */
        depart: LocalDate? = null,
    ): ResultatLabo {
        val tries = jours.sortedBy { it.date }
        val parDate = tries.associateBy { it.date }
        val ecarts = ecartsEau(tries, aujourdHui)
        val selle = modeleSelle(tries, aujourdHui, ecarts)
        val corrections = correctionsSelle(tries, selle)
        val lis = lissage(tries, aujourdHui, ecarts, corrections)

        val poids = if (lis == null) emptyList() else {
            val depuis = maxOf(lis.debut, aujourdHui.minusDays(JOURS_AFFICHES - 1))
            generateSequence(depuis) { it.plusDays(1) }
                .takeWhile { !it.isAfter(aujourdHui) }
                .mapNotNull { d ->
                    val i = lis.index(d) ?: return@mapNotNull null
                    val j = parDate[d]
                    PointPoids(
                        date = d,
                        brut = j?.poids,
                        tendance = lis.niveau(i),
                        seTendance = sqrt(lis.varNiveau(i)),
                        ecartee = i in lis.ecartees,
                        apresMidi = (j?.heurePesee ?: 0) >= Kalman.HEURE_APRES_MIDI,
                        corrige = j?.let { jl -> ecarts[d]?.let { e -> poidsCorrige(jl, e) } },
                        selle = corrections[d]?.kg,
                    )
                }
                .toList()
        }

        val comp = compartiments(tries, aujourdHui, ecarts, corrections)
        val resume = comp?.let { c ->
            val i = c.graisse.index(aujourdHui) ?: return@let null
            ResumeComposition(
                date = aujourdHui,
                graisseKg = c.graisse.niveau(i),
                graisseSe = sqrt(c.graisse.varNiveau(i)),
                maigreKg = c.maigre.niveau(i),
                maigreSe = sqrt(c.maigre.varNiveau(i)),
            )
        }
        val semaines = if (lis == null) emptyList() else semaines(parDate, lis, comp, aujourdHui)
        val septDerniersJours = if (lis == null) null else septDerniersJours(parDate, lis, comp, aujourdHui)
        // Depuis la v1.14, plus de Benjamini-Hochberg : chaque lien a son niveau de preuve bayésien, comme les
        // réflexes, et seuls « probable » et « solide » sont annoncés.
        val lendemain = lendemain(tries, parDate, lis, corrections)
        val croises = croises(tries, parDate, enPause)

        return ResultatLabo(
            poids = poids,
            composition = resume,
            semaines = semaines.sortedByDescending { it.debut },
            septDerniersJours = septDerniersJours,
            lendemain = lendemain,
            croises = croises,
            balanceParJour = SemaineType.balance(poids, aujourdHui),
            soirsParJour = SemaineType.soirs(tries, aujourdHui),
            origineEcart = origineEcart(poids, lendemain, parDate, aujourdHui),
            serieComposition = comp?.let { c ->
                poids.mapNotNull { p ->
                    val i = c.graisse.index(p.date) ?: return@mapNotNull null
                    val j = c.maigre.index(p.date) ?: return@mapNotNull null
                    PointComposition(
                        p.date, c.graisse.niveau(i), sqrt(c.graisse.varNiveau(i)), c.maigre.niveau(j), sqrt(c.maigre.varNiveau(j)),
                    )
                }
            } ?: emptyList(),
            cascadeDepart = if (lis != null && depart != null) CalculCascade.calculer(parDate, lis, depart, depart, aujourdHui) else null,
            cascadeMois = if (lis != null && depart != null) {
                CalculCascade.calculer(parDate, lis, depart, aujourdHui.minusDays(CalculCascade.JOURS_MIN.toLong()), aujourdHui)
            } else null,
            qualite = qualite(tries, parDate, aujourdHui, corrections),
            lissage = lis,
            selle = selle,
            mecanismes = Mecanismes.evaluer(tries.mapNotNull { j -> j.entree?.let { j.date to it } }.toMap(), aujourdHui, enPause),
        )
    }

    /**
     * Apports estimés entre le matin de [debut] et le matin de [debut] + [jours] : dépense moyenne des jours
     * de la période + énergie stockée ou déstockée (compartiments si la balance a assez mesuré, sinon poids).
     * [joursPesees] : jours dont les pesées comptent pour le minimum. Null si les minimums ne sont pas atteints.
     */
    private fun estimerPeriode(
        parDate: Map<LocalDate, JourLabo>,
        lis: Kalman.Lissage,
        comp: Compartiments?,
        debut: LocalDate,
        jours: Int,
        joursPesees: List<LocalDate>,
        enCours: Boolean,
        minPesees: Int,
        minDepense: Int,
    ): SemaineApports? {
        val i = lis.index(debut) ?: return null
        if (i + jours >= lis.n) return null
        val periode = (0 until jours).map { debut.plusDays(it.toLong()) }
        val pesees = joursPesees.count { peseeRetenue(lis, parDate, it) != null }
        val kcal = periode.mapNotNull { d -> parDate[d]?.let { kcalRetenue(it) } }
        if (pesees < minPesees || kcal.size < minDepense) return null
        val delta = lis.niveau(i + jours) - lis.niveau(i)

        // Par compartiments si la balance a donné assez de mesures sur la période, sinon par le poids.
        val ic = comp?.graisse?.index(debut)
        val joursCompo = joursPesees.filter { parDate[it]?.masseGrasse != null }
        val mesuresCompo = joursCompo.size
        val parCompo = comp != null && ic != null && ic + jours < comp.graisse.n && mesuresCompo >= minPesees
        val estimation: Double
        val se: Double
        var dGraisse: Double? = null
        var dMaigre: Double? = null
        if (parCompo) {
            val g = comp!!.graisse
            val m = comp.maigre
            dGraisse = g.niveau(ic!! + jours) - g.niveau(ic)
            dMaigre = m.niveau(ic + jours) - m.niveau(ic)
            estimation = kcal.average() + (KCAL_PAR_KG_GRAISSE * dGraisse + KCAL_PAR_KG_MAIGRE * dMaigre) / jours
            // Les erreurs de la balance sur la graisse et le maigre sont corrélées (ce qu'elle retire à
            // l'une, elle l'ajoute à l'autre) : −0,75 brutes, −0,15 corrigées par l'eau, au prorata des
            // mesures corrigées de la période.
            val part = joursCompo.count { it in comp.corriges }.toDouble() / mesuresCompo
            val rho = RHO_COMPARTIMENTS_BRUT + (RHO_COMPARTIMENTS_CORRIGE - RHO_COMPARTIMENTS_BRUT) * part
            val a = KCAL_PAR_KG_GRAISSE * sqrt(g.varDifference(ic, jours))
            val b = KCAL_PAR_KG_MAIGRE * sqrt(m.varDifference(ic, jours))
            se = sqrt(maxOf(0.0, a * a + b * b + 2 * rho * a * b)) / jours
        } else {
            val parKg = KCAL_PAR_KG / jours
            estimation = kcal.average() + delta * parKg
            se = sqrt(lis.varDifference(i, jours)) * parKg
        }
        return SemaineApports(
            debut = debut,
            depenseMoyenne = kcal.average(),
            deltaTendanceKg = delta,
            apports = Intervalle(estimation, estimation - Stats.Z975 * se, estimation + Stats.Z975 * se),
            nbPesees = pesees,
            nbJoursDepense = kcal.size,
            enCours = enCours,
            nbJours = jours,
            methode = if (parCompo) Methode.COMPOSITION else Methode.POIDS,
            deltaGraisseKg = dGraisse,
            deltaMaigreKg = dMaigre,
        )
    }

    /**
     * Semaines complètes (dimanche matin → dimanche matin suivant, comme le Cap depuis la v1.11) avec au moins
     * 3 pesées retenues et 5 jours de dépense, puis la semaine en cours dès 2 jours écoulés. Le niveau lissé du
     * dimanche matin reflète ce qui a été mangé jusqu'au samedi soir.
     */
    private fun semaines(
        parDate: Map<LocalDate, JourLabo>,
        lis: Kalman.Lissage,
        comp: Compartiments?,
        aujourdHui: LocalDate,
    ): List<SemaineApports> {
        val resultat = mutableListOf<SemaineApports>()
        val dimancheCourant = aujourdHui.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        var dimanche = lis.debut.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        while (dimanche.isBefore(dimancheCourant)) {
            val periode = (0L until 7L).map { dimanche.plusDays(it) }
            estimerPeriode(parDate, lis, comp, dimanche, 7, periode, enCours = false, minPesees = 3, minDepense = 5)
                ?.let { resultat += it }
            dimanche = dimanche.plusWeeks(1)
        }
        val ecoules = ChronoUnit.DAYS.between(dimancheCourant, aujourdHui).toInt()
        if (ecoules >= 2) {
            // Semaine en cours : la pesée de ce matin compte aussi.
            val joursPesees = (0L..ecoules.toLong()).map { dimancheCourant.plusDays(it) }
            estimerPeriode(parDate, lis, comp, dimancheCourant, ecoules, joursPesees, enCours = true, minPesees = 1, minDepense = 2)
                ?.let { resultat += it }
        }
        return resultat
    }

    /**
     * Les 7 derniers jours : de la pesée d'il y a 7 jours à celle de ce matin (comprises), dépense des 7 jours
     * précédant aujourd'hui. Mêmes minimums qu'une semaine complète.
     */
    private fun septDerniersJours(
        parDate: Map<LocalDate, JourLabo>,
        lis: Kalman.Lissage,
        comp: Compartiments?,
        aujourdHui: LocalDate,
    ): SemaineApports? {
        val debut = aujourdHui.minusDays(7)
        val joursPesees = (0L..7L).map { debut.plusDays(it) }
        return estimerPeriode(parDate, lis, comp, debut, 7, joursPesees, enCours = true, minPesees = 3, minDepense = 5)
    }

    private fun ecartPoids(
        parDate: Map<LocalDate, JourLabo>,
        date: LocalDate,
        k: Long,
        corrections: Map<LocalDate, Selle.Correction>,
    ): Double? {
        fun p(d: LocalDate) = parDate[d]?.poids?.let { it - (corrections[d]?.kg ?: 0.0) }
        val avant = p(date) ?: return null
        val apres = p(date.plusDays(k)) ?: return null
        return apres - avant
    }

    /** Une exposition du jour J testée sur la pesée du lendemain, avec son a priori sceptique. */
    private class Exposition(val libelle: String, val tau: Double, val valeur: (JourLabo) -> Double?)

    private fun binaire(b: Boolean?): Double? = b?.let { if (it) 1.0 else 0.0 }

    /**
     * Expositions graduées : rab et dessert sur 3 niveaux (« un peu », « petite part » = moitié), alcool en unités ;
     * le coefficient est l'effet d'un oui franc, ou d'une unité d'alcool.
     */
    private val EXPOSITIONS_LENDEMAIN = listOf(
        Exposition("Soir avec rab", TAU_LENDEMAIN) { j ->
            when (j.entree?.rep("resservi")) { "oui" -> 1.0; "un_peu" -> 0.5; "non" -> 0.0; else -> null }
        },
        Exposition("Dessert pris", TAU_LENDEMAIN) { j ->
            when (j.entree?.rep("dessert")) { "normale" -> 1.0; "petite" -> 0.5; "non", "tupp" -> 0.0; else -> null }
        },
        Exposition("Alcool, par unité", TAU_LENDEMAIN_ALCOOL) { j -> unites(j.entree) },
        Exposition("Dîner chez les beaux-parents", TAU_LENDEMAIN) { j -> binaire(beauxParents(j.entree)) },
        Exposition("Longue sortie (1 h 15 et plus)", TAU_LENDEMAIN) { j -> binaire(j.longueSortie) },
        // Tranche 2 : continues, en excès sur le dîner habituel (la moitié des soirs vaut donc 0, ce qui sert de groupe témoin).
        Exposition("Sel du dîner, par 5 g au-dessus de l'habitude", TAU_LENDEMAIN) { j -> j.selSoirExcesG?.let { it / 5.0 } },
        Exposition("Glucides du dîner, par 50 g au-dessus de l'habitude", TAU_LENDEMAIN) { j -> j.glucidesSoirExcesG?.let { it / 50.0 } },
    )

    /**
     * D'où vient l'écart de la pesée à la tendance (v1.14), sur les [jours] derniers jours : somme des carrés
     * découpée dans l'ordre. D'abord la veille (effets a posteriori du lendemain × expositions de la veille, effet
     * total, eau comprise), puis l'eau du jour mesurée par la balance et pas expliquée par la veille, puis le reste
     * (bruit de la balance, ce que l'appli ne voit pas). Null sous [MIN_JOURS_ORIGINE] pesées.
     */
    fun origineEcart(
        poids: List<PointPoids>,
        lendemain: List<EffetLendemain>,
        parDate: Map<LocalDate, JourLabo>,
        aujourdHui: LocalDate,
        jours: Long = 28,
    ): OrigineEcart? {
        val effets = EXPOSITIONS_LENDEMAIN.map { x -> x to lendemain.firstOrNull { it.libelle == x.libelle }?.post1?.estimation }
        // (écart, effet de la veille, part de l'eau) par pesée. La tendance passe au-dessus des jours « sans rien »
        // (elle moyenne aussi les jours chargés) : effet de la veille et eau sont centrés sur la période.
        val l = poids.filter { it.date.isAfter(aujourdHui.minusDays(jours)) && !it.date.isAfter(aujourdHui) }.mapNotNull { p ->
            val e = p.ecart ?: return@mapNotNull null
            val veille = parDate[p.date.minusDays(1)]
            val f = if (veille == null) 0.0 else effets.sumOf { (x, b) -> (b ?: 0.0) * (x.valeur(veille) ?: 0.0) }
            Triple(e, f, p.partEau ?: 0.0)
        }
        val n = l.size
        if (n < MIN_JOURS_ORIGINE) return null
        val fm = l.sumOf { it.second } / n
        val wm = l.sumOf { it.third } / n
        var ss0 = 0.0; var ss1 = 0.0; var ss2 = 0.0
        l.forEach { (e, f0, w0) ->
            val f = f0 - fm; val w = w0 - wm
            ss0 += e * e; ss1 += (e - f) * (e - f); ss2 += (e - f - w) * (e - f - w)
        }
        if (ss0 <= 0) return null
        var veille = ((ss0 - ss1) / ss0).coerceAtLeast(0.0)
        var eau = ((ss1 - ss2) / ss0).coerceAtLeast(0.0)
        if (veille + eau > 1) { val t = veille + eau; veille /= t; eau /= t }
        return OrigineEcart(n, sqrt(ss0 / n), veille, eau, 1 - veille - eau)
    }

    const val MIN_JOURS_ORIGINE = 14

    /**
     * Effet lendemain par régression jointe : l'écart de la pesée de J+k à la tendance lissée est expliqué
     * par toutes les expositions du jour J à la fois (rab, dessert, alcool, beaux-parents, longue sortie).
     * Chaque effet est donc estimé « à expositions égales par ailleurs ». Une exposition n'entre dans le
     * modèle que si elle compte au moins [MIN_GROUPE] jours exposés et [MIN_GROUPE] non exposés parmi les
     * jours complets. Erreurs-types de Newey-West (retard 2 jours).
     */
    private fun lendemain(
        tries: List<JourLabo>,
        parDate: Map<LocalDate, JourLabo>,
        lis: Kalman.Lissage?,
        corrections: Map<LocalDate, Selle.Correction> = emptyMap(),
    ): List<EffetLendemain> {
        val tau = EXPOSITIONS_LENDEMAIN.map { it.tau }
        val expositions = EXPOSITIONS_LENDEMAIN.map { it.libelle to it.valeur }
        if (lis == null) return expositions.map { (l, _) -> EffetLendemain(l, 0, 0, null, null, null) }

        fun residu(d: LocalDate): Double? {
            val y = peseeRetenue(lis, parDate, d) ?: return null
            // v1.16 : pesée corrigée de la selle, pour ne pas mêler la selle aux effets de la veille.
            return y - (corrections[d]?.kg ?: 0.0) - lis.niveau(lis.index(d)!!)
        }

        class Ligne(val position: Int, val residu: Double, val x: List<Double?>)

        fun lignes(k: Long): List<Ligne> = tries.mapNotNull { j ->
            val e = residu(j.date.plusDays(k)) ?: return@mapNotNull null
            Ligne(j.date.toEpochDay().toInt(), e, expositions.map { (_, f) -> f(j) })
        }

        // Jours exposés (valeur > 0) et non exposés (valeur 0).
        fun compte(l: List<Ligne>, v: Int) =
            l.count { (it.x[v] ?: 0.0) > 0.0 && it.x[v] != null } to l.count { it.x[v] == 0.0 }

        // Sélection des expositions sur J+1, jusqu'à stabilité (les jours complets dépendent de la sélection).
        val l1 = lignes(1)
        var retenues = expositions.indices.filter { v ->
            val (oui, non) = compte(l1.filter { it.x[v] != null }, v)
            oui >= MIN_GROUPE && non >= MIN_GROUPE
        }
        var completes: List<Ligne> = l1
        while (true) {
            completes = l1.filter { ligne -> retenues.all { ligne.x[it] != null } }
            val stables = retenues.filter { v ->
                val (oui, non) = compte(completes, v)
                oui >= MIN_GROUPE && non >= MIN_GROUPE
            }
            if (stables == retenues) break
            retenues = stables
        }

        fun ajuster(lignes: List<Ligne>): ResultatOls? {
            val c = lignes.filter { ligne -> retenues.all { ligne.x[it] != null } }
            if (retenues.isEmpty() || c.size < MIN_JOURS_REGRESSION || c.size - retenues.size - 1 < 5) return null
            return Stats.olsHac(
                c.map { ligne -> DoubleArray(retenues.size + 1) { a -> if (a == 0) 1.0 else ligne.x[retenues[a - 1]]!! } },
                c.map { it.residu },
                c.map { it.position },
                RETARD_JOURS,
            )
        }

        val m1 = ajuster(l1)
        val m2 = if (m1 != null) ajuster(lignes(2)) else null
        val m3 = if (m1 != null) ajuster(lignes(3)) else null

        return expositions.mapIndexed { v, (libelle, _) ->
            val a = retenues.indexOf(v)
            val (oui, non) = if (a >= 0 && m1 != null) compte(completes, v) else compte(l1.filter { it.x[v] != null }, v)
            val p1 = if (a >= 0 && m1 != null) posterieur(m1, a + 1, tau[v]) else null
            EffetLendemain(
                libelle = libelle,
                n1 = oui,
                n0 = non,
                j1 = if (a >= 0) m1?.intervalle(a + 1) else null,
                j2 = if (a >= 0) m2?.coef?.get(a + 1) else null,
                j3 = if (a >= 0) m3?.coef?.get(a + 1) else null,
                post1 = p1?.intervalle,
                post2 = if (a >= 0 && m2 != null) posterieur(m2, a + 1, tau[v])?.intervalle?.estimation else null,
                post3 = if (a >= 0 && m3 != null) posterieur(m3, a + 1, tau[v])?.intervalle?.estimation else null,
                probMonte = p1?.probPositif,
                niveau = p1?.let { Mecanismes.niveau(it.probPositif, oui, non) } ?: Niveau.AUCUN,
                niveauInverse = p1?.let { Mecanismes.niveau(1 - it.probPositif, oui, non) } ?: Niveau.AUCUN,
            )
        }
    }

    /** A posteriori d'un coefficient : estimation et intervalle crédible à 95 %, probabilité qu'il soit positif. */
    class Posterieur(val intervalle: Intervalle, val probPositif: Double)

    /**
     * A priori normal N(0, [tau]²) combiné à l'estimation de la régression (erreur-type de Newey-West) : moyenne
     * tirée vers zéro d'un facteur τ² / (τ² + se²). Probabilité et intervalle avec la loi de Student à [ResultatOls.ddl]
     * degrés de liberté, prudente sur peu de jours.
     */
    fun posterieur(m: ResultatOls, j: Int, tau: Double): Posterieur? {
        val se = m.se[j]
        if (!(se > 0)) return null
        val k = tau * tau / (tau * tau + se * se)
        val moyenne = m.coef[j] * k
        val sd = sqrt(k) * se
        val t = moyenne / sd
        val queue = Stats.pStudent(kotlin.math.abs(t), m.ddl.toDouble()) / 2
        val prob = if (t >= 0) 1 - queue else queue
        val q = Stats.t975(m.ddl.toDouble()) * sd
        return Posterieur(Intervalle(moyenne, moyenne - q, moyenne + q), prob)
    }

    /** Une exposition d'un jour et l'issue mesurée le même jour. */
    private class Croisement(
        val exposition: String,
        val reference: String,
        val issue: String,
        val expose: (JourLabo) -> Boolean?,
        val mesure: (JourLabo) -> Boolean?,
        val mecanisme: Boolean = false,
        /** Questions du journal dont dépend le croisement. */
        val ids: Set<String> = emptySet(),
    )

    /** Ce qui se passe avant (nuit, veille, midi) change-t-il ce qui suit (midi, soir) ? */
    private fun croises(tries: List<JourLabo>, parDate: Map<LocalDate, JourLabo>, enPause: Set<String>): List<EffetCroise> {
        val nuitCourte: (JourLabo) -> Boolean? = { j -> j.sommeilMin?.let { it < NUIT_COURTE_MIN } }
        val alcoolVeille: (JourLabo) -> Boolean? = { j -> alcool(parDate[j.date.minusDays(1)]?.entree) }
        val tuppVeille: (JourLabo) -> Boolean? = { j ->
            when (parDate[j.date.minusDays(1)]?.entree?.rep("tupp")) { "oui" -> true; "non" -> false; else -> null }
        }
        val creux: (JourLabo) -> Boolean? = { j ->
            when (j.entree?.rep("midi_creux")) { "oui" -> true; "non" -> false; else -> null }
        }
        val tuppMidi: (JourLabo) -> Boolean? = { j ->
            when (j.entree?.rep("midi_quoi")) { "tupp" -> true; "prepare", "achete" -> false; else -> null }
        }
        val ecranMidi: (JourLabo) -> Boolean? = { j ->
            when (j.entree?.rep("midi_ecran")) { "oui" -> true; "non" -> false; else -> null }
        }
        val rabSoir: (JourLabo) -> Boolean? = { j -> rab(j.entree) }
        val dessertSoir: (JourLabo) -> Boolean? = { j -> dessertPris(j.entree) }
        fun ouiNon(id: String): (JourLabo) -> Boolean? = { j ->
            when (j.entree?.rep(id)) { "oui" -> true; "non" -> false; else -> null }
        }

        val croisements = listOf(
            // v1.14 : compensation après le sport.
            Croisement("Un jour de séance", "un jour sans", "rab le soir", { j -> j.nbSeances?.let { it > 0 } }, rabSoir, ids = setOf("resservi")),
            Croisement("Un jour de séance", "un jour sans", "dessert pris", { j -> j.nbSeances?.let { it > 0 } }, dessertSoir, ids = setOf("dessert")),
            // Les mécanismes des réflexes (pris ton temps, boîtes, plaisir → rab) sont en probabilités bayésiennes
            // depuis la v1.12 : voir Mecanismes.
            Croisement("Après une nuit de moins de 6 h 30", "après une nuit plus longue", "rab le soir", nuitCourte, rabSoir, ids = setOf("resservi")),
            Croisement("Après une nuit de moins de 6 h 30", "après une nuit plus longue", "dessert pris", nuitCourte, dessertSoir, ids = setOf("dessert")),
            Croisement("Le lendemain d'un soir avec alcool", "le lendemain d'un soir sans", "rab le soir", alcoolVeille, rabSoir, ids = setOf("alcool", "resservi")),
            Croisement("Le lendemain d'un soir avec alcool", "le lendemain d'un soir sans", "dessert pris", alcoolVeille, dessertSoir, ids = setOf("alcool", "dessert")),
            Croisement("Tupp remplis la veille", "quand ils ne l'ont pas été", "tupp mangé le midi", tuppVeille, tuppMidi, ids = setOf("tupp", "midi_quoi")),
            Croisement("Les jours de séance le midi", "les autres jours", "petit creux l'après-midi", { j -> j.seanceMidi }, creux, ids = setOf("midi_creux")),
            Croisement("Après un petit creux l'après-midi", "sans creux", "rab le soir", creux, rabSoir, ids = setOf("midi_creux", "resservi")),
            // v1.17 : l'écran pendant le repas pèse surtout sur ce qu'on mange ensuite, pas sur le repas lui-même
            // (Robinson et al., AJCN 2013 et mise à jour 2026). Midis à la maison ou au boulot seulement.
            Croisement("Un midi devant un écran", "un midi sans écran", "rab le soir", ecranMidi, rabSoir, ids = setOf("midi_ecran", "resservi")),
            Croisement("Un midi devant un écran", "un midi sans écran", "dessert pris", ecranMidi, dessertSoir, ids = setOf("midi_ecran", "dessert")),
        ).filter { c -> c.ids.none { it in enPause } }
        // v1.14 : même moteur bêta-binomial que les réflexes. Les issues du soir (rab, dessert) sont comparées à lieu
        // de dîner égal ; les autres (midi, creux) en une seule strate.
        val issuesDuSoir = setOf("rab le soir", "dessert pris")
        return croisements.map { c ->
            val strates = mutableMapOf<String, IntArray>()
            tries.forEach { j ->
                val e = c.expose(j) ?: return@forEach
                val r = c.mesure(j) ?: return@forEach
                val strate = if (c.issue in issuesDuSoir) j.entree?.rep("diner") ?: "?" else "tous"
                val n = strates.getOrPut(strate) { IntArray(4) }
                if (e) { n[1]++; if (r) n[0]++ } else { n[3]++; if (r) n[2]++ }
            }
            val n1 = strates.values.sumOf { it[1] }
            val n0 = strates.values.sumOf { it[3] }
            val b = Mecanismes.ecartBayes(strates.values)
            val probAugmente = b?.let { 1 - it.probNegatif }
            EffetCroise(
                exposition = c.exposition,
                reference = c.reference,
                issue = c.issue,
                n1 = n1,
                n0 = n0,
                p1 = if (n1 > 0) strates.values.sumOf { it[0] }.toDouble() / n1 else null,
                p0 = if (n0 > 0) strates.values.sumOf { it[2] }.toDouble() / n0 else null,
                ecart = b?.ecart,
                probAugmente = probAugmente,
                niveau = if (b != null) Mecanismes.niveau(probAugmente!!, b.m1, b.m0) else Niveau.AUCUN,
                niveauInverse = if (b != null) Mecanismes.niveau(b.probNegatif, b.m1, b.m0) else Niveau.AUCUN,
                mecanisme = c.mecanisme,
            )
        }
    }

    private fun qualite(
        tries: List<JourLabo>,
        parDate: Map<LocalDate, JourLabo>,
        aujourdHui: LocalDate,
        corrections: Map<LocalDate, Selle.Correction>,
    ): Qualite {
        val renseignes28 = (1L..28L).count { k -> parDate[aujourdHui.minusDays(k)]?.entree?.vide == false }
        val premierRenseigne = tries.firstOrNull { it.entree?.vide == false }?.date
        val sans = mutableListOf<Double>()
        val avec = mutableListOf<Double>()
        if (premierRenseigne != null) {
            tries.filter { !it.date.isBefore(premierRenseigne) && it.date.isBefore(aujourdHui) }.forEach { j ->
                val d = ecartPoids(parDate, j.date, 1, corrections) ?: return@forEach
                if (j.entree?.vide == false) avec += d else sans += d
            }
        }
        val assez = sans.size >= MIN_GROUPE && avec.size >= MIN_GROUPE
        return Qualite(
            joursRenseignes28 = renseignes28,
            ecartSansReponse = if (assez) Stats.welch(sans, avec) else null,
            nSans = sans.size,
            nAvec = avec.size,
        )
    }

    /**
     * Une ligne par réflexe, une case par date : 1 = tenu, 0,5 = à moitié, 0 = pas tenu, null = sans réponse.
     * Les réflexes sans aucune réponse sur la période sont omis.
     */
    fun calendrier(
        entrees: Map<LocalDate, EntreeJour>,
        dates: List<LocalDate>,
        aAnalyser: List<Pair<String, (EntreeJour) -> Double?>>,
    ): List<LigneCalendrier> =
        aAnalyser
            .map { (libelle, score) -> LigneCalendrier(libelle, dates.map { d -> entrees[d]?.let(score) }) }
            .filter { ligne -> ligne.scores.any { it != null } }

    /** Nombre de jours couverts, pour l'affichage. */
    fun etendue(jours: List<JourLabo>): Long =
        if (jours.isEmpty()) 0 else ChronoUnit.DAYS.between(jours.minOf { it.date }, jours.maxOf { it.date }) + 1
}
