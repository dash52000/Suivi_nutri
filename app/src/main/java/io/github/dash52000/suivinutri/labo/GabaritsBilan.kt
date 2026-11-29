package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.data.JalonFranchi
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/*
 * Phrases en clair du bilan (v1.19) : une par bloc, gabarits fixes (pas de LLM), qui ouvrent le bloc ; les chiffres
 * exacts restent derrière « Détails ». Règles : kcal à 50 près, poids à 0,1 kg, jamais de kcal signées (le sens est dit
 * avec un mot), jamais « −0,0 », et quand la marge n'exclut pas zéro on dit qu'on ne sait pas encore dans quel sens.
 * Chaque nombre d'une phrase est celui du calcul, arrondi une seule fois, ici.
 */
object GabaritsBilan {

    const val ON_NE_SAIT_PAS = "on ne sait pas encore dans quel sens"

    private val JOUR_MOIS: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)

    /** kcal à 50 près, sans signe. */
    fun kcal50(x: Double): Int = ((abs(x) / 50.0).roundToLong() * 50).toInt()

    /** kg à 0,1 près, sans signe ; « 0,0 » ne sort jamais d'ici : l'appelant teste [nul]. */
    fun kg(x: Double): String = String.format(Locale.FRENCH, "%.1f", abs((abs(x) * 10).roundToLong() / 10.0))

    /** Vrai si [x] s'arrondit à 0,0 kg. */
    fun nul(x: Double): Boolean = (abs(x) * 10).roundToLong() == 0L

    private fun entier(x: Double, decimales: Int): String = String.format(Locale.FRENCH, "%.${decimales}f", x)

    private fun pl(n: Int, mot: String): String = "$n $mot${if (n > 1) "s" else ""}"

    /** « environ 400 kcal/j de moins qu'à ton équilibre de départ » ; « à peu près à ton équilibre de départ » sous 25 kcal/j. */
    internal fun effortEnMots(e: Intervalle): String {
        val k = kcal50(e.estimation)
        return when {
            k == 0 -> "à peu près à ton équilibre de départ"
            e.estimation < 0 -> "environ $k kcal/j de moins qu'à ton équilibre de départ"
            else -> "environ $k kcal/j de plus qu'à ton équilibre de départ"
        }
    }

    // ---------- 1. Le cap ----------

    fun cap(verdict: Verdict?, effort: Intervalle?): String {
        if (verdict == null) return "Pas encore de semaine finie à lire."
        val chiffre = when {
            effort == null -> "pas assez de pesées pour chiffrer l'effort"
            effort.contientZero -> "la marge est large : $ON_NE_SAIT_PAS va ton bilan d'énergie"
            else -> "sur les 2 dernières semaines, tu es ${effortEnMots(effort)}"
        }
        return when (verdict) {
            Verdict.RODAGE -> "Tu es dans le rodage : la tendance du poids met environ 3 semaines à suivre un changement d'effort, donc pas de verdict pour l'instant."
            Verdict.PAS_LISIBLE -> "Je ne peux pas encore dire si tu es dans le couloir : $chiffre."
            Verdict.DANS_LE_COULOIR -> "Tu es dans le couloir visé : $chiffre."
            Verdict.AU_DESSUS -> "Tu es au-dessus du couloir, la perte est plus lente que prévu : $chiffre."
            Verdict.PLUS_VITE -> "Tu perds plus vite que le couloir : $chiffre."
        }
    }

    /** Une ligne factuelle par jalon constaté à ce bilan. */
    fun jalonFranchi(j: JalonFranchi, referenceKg: Double): String =
        "Jalon franchi : ta tendance est passée sous ${kg(referenceKg - j.numero)} kg le ${j.date.format(JOUR_MOIS)}."

    // ---------- 2. La balance de la semaine ----------

    fun balance(lues: Int, sortent: Int, seuilKg: Double): String = when {
        lues == 0 -> "Pas de pesée retenue cette semaine."
        sortent == 0 -> "Ta balance a été calme : ${pl(lues, "pesée")}, toutes à moins de ${kg(seuilKg)} kg de ta tendance."
        else -> "${sortent} ${if (sortent > 1) "pesées" else "pesée"} sur $lues ${if (sortent > 1) "s'écartent" else "s'écarte"} de plus de ${kg(seuilKg)} kg de ta tendance : " +
            "en général de l'eau, du sel ou la balance, pas un vrai changement de graisse en un jour."
    }

    // ---------- 3. Graisse et maigre ----------

    fun composition(graisse: Intervalle?, maigre: Intervalle?, semainesDepuisDepart: Int): String {
        if (graisse == null || maigre == null) return "Pas encore assez de mesures de composition pour lire la graisse sur 4 semaines."
        val lead = when {
            graisse.contientZero -> "Sur 4 semaines, la balance ne montre pas de variation nette de ta graisse : $ON_NE_SAIT_PAS."
            nul(graisse.estimation) -> "Sur 4 semaines, ta graisse n'a presque pas bougé."
            graisse.estimation < 0 -> "Sur 4 semaines, ta graisse a baissé d'environ ${kg(graisse.estimation)} kg."
            else -> "Sur 4 semaines, ta graisse a augmenté d'environ ${kg(graisse.estimation)} kg."
        }
        return if (semainesDepuisDepart < 8) "$lead Le maigre est trop tôt pour être lu." else lead
    }

    // ---------- 4. Protection du muscle ----------

    fun muscle(renfos: Int, proteinesGkg: Double?, rythmeTropRapide: Boolean): String {
        val r = if (renfos == 0) "pas de renfo cette semaine" else "${pl(renfos, "séance")} de renfo cette semaine"
        val p = proteinesGkg?.let { "protéines autour de ${entier(it, 1)} g/kg/j" } ?: "protéines pas assez renseignées"
        val fin = if (rythmeTropRapide) " Tu perds plus vite que le couloir : le muscle est plus exposé." else ""
        return "${r.replaceFirstChar { it.uppercase() }}, $p.$fin"
    }

    // ---------- 5. D'où vient la perte / effort déclaré ----------

    fun perte(c: Cascade): String {
        val semaines = (c.jours / 7.0).roundToInt().coerceAtLeast(1)
        val duree = pl(semaines, "semaine")
        val tendance = when {
            nul(c.variationKg.estimation) -> "ta tendance n'a presque pas bougé"
            c.variationKg.estimation < 0 -> "ta tendance a baissé de ${kg(c.variationKg.estimation)} kg"
            else -> "ta tendance a monté de ${kg(c.variationKg.estimation)} kg"
        }
        val ne = c.nonExplique
        val reste = when {
            !c.lisible -> "Ce que tu déclares et ta montre expliquent à peu près ce que voit la balance."
            ne.estimation < 0 -> "La balance voit environ ${kcal50(ne.estimation)} kcal/j d'effort de plus que ce que tu déclares."
            else -> "Environ ${kcal50(ne.estimation)} kcal/j échappent au questionnaire et à la montre."
        }
        return "Sur $duree, $tendance. $reste"
    }

    fun effortDeclare(d: EffortDeclare?): String {
        if (d == null) return "Pas assez de réponses pour chiffrer ton effort déclaré."
        val k = kcal50(d.total)
        return when {
            k == 0 -> "D'après tes réponses, tu fais à peu près comme avant ton départ."
            d.total < 0 -> "D'après tes réponses, tu fais environ $k kcal/j de moins qu'avant ton départ."
            else -> "D'après tes réponses, tu fais environ $k kcal/j de plus qu'avant ton départ."
        }
    }

    // ---------- 6. Ce qu'on a appris ----------

    fun appris(n: Int): String =
        if (n == 0) "Rien de nouveau cette semaine au niveau probable ou solide."
        else "Cette semaine, ${pl(n, "lien")} ${if (n > 1) "ont" else "a"} changé de niveau de preuve."

    // ---------- 7. La semaine qui vient ----------

    fun semaineQuiVient(
        budget: Int,
        proposition: Int?,
        decidee: Boolean,
        nbLeviers: Int,
        /** Lot 5 C : le levier recommandé, ou la raison de n'en recommander aucun. */
        recommande: String? = null,
        motif: MotifSansLevier? = null,
    ): String {
        val b = when {
            decidee || proposition == null -> "Budget de ${pl(budget, "bière")} cette semaine, pas de changement à décider."
            proposition < 0 -> "Je te propose une bière de moins cette semaine (${budget} → ${budget - 1}), après 2 semaines au-dessus du couloir."
            else -> "Je te propose une bière de plus cette semaine (${budget} → ${budget + 1}), après 2 semaines dans le couloir."
        }
        val l = when {
            nbLeviers == 0 -> " Pas encore assez de réponses pour proposer un levier."
            recommande != null -> " Le plus utile cette semaine semble : « $recommande » ; tu choisis parmi $nbLeviers."
            motif == MotifSansLevier.RIEN_A_CHANGER -> " Rien à changer cette semaine ; tu peux quand même choisir un levier parmi $nbLeviers."
            else -> " Tu peux choisir un levier parmi $nbLeviers."
        }
        return b + l
    }

    // ---------- Le bilan entier ----------

    /** Les 7 phrases, dans l'ordre des blocs (le 5e est la cascade ou, avant 4 semaines, l'effort déclaré). */
    fun toutes(b: ResultatBilan, decidee: Boolean): List<String> {
        val lues = b.balance.count { it.ecart != null }
        val sortent = b.balance.count { it.sortDuLot }
        return listOf(
            cap(b.semaine?.verdict, b.semaine?.effort),
            balance(lues, sortent, BilanDimanche.SEUIL_JOUR),
            composition(b.graisse4, b.maigre4, b.semainesDepuisDepart),
            muscle(b.renfos, b.proteinesGkg, b.rythmeTropRapide),
            b.cascade?.let(::perte) ?: effortDeclare(b.effortDeclare),
            appris(b.appris.size),
            semaineQuiVient(
                b.budget, b.propositionBudget, decidee, b.propositionsLevier.size,
                recommande = b.propositionsLevier.firstOrNull { it.role == RoleLevier.RECOMMANDE }?.libelle,
                motif = b.sansLevier,
            ),
        )
    }

    /** Dates des jalons constatés à ce bilan, pour les tests et l'export. */
    fun datesJalons(jalons: List<JalonFranchi>): List<LocalDate> = jalons.map { it.date }
}
