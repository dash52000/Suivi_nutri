package io.github.dash52000.suivinutri.data

import android.content.Context
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate

/** Stockage de l'objectif dans les préférences de l'appli. */
class Objectif(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("objectif", Context.MODE_PRIVATE)

    init {
        // Démarrage « tout de suite » : la date du premier lancement de la v1.9.
        if (!prefs.contains(DEBUT)) prefs.edit().putString(DEBUT, LocalDate.now().toString()).apply()
    }

    fun etat(): EtatObjectif = EtatObjectif(
        debut = LocalDate.parse(prefs.getString(DEBUT, null) ?: LocalDate.now().toString()),
        budgetInitial = prefs.getInt(BUDGET, EtatObjectif.BUDGET_INITIAL),
        leviers = leviersDepuisJson(JSONObject(prefs.getString(LEVIERS, "{}") ?: "{}")),
        plans = plansDepuisJson(JSONObject(prefs.getString(PLANS, "{}") ?: "{}")),
        signalActif = prefs.getBoolean(SIGNAL, true),
        decisionsBudget = decisionsDepuisJson(JSONObject(prefs.getString(DECISIONS, "{}") ?: "{}")),
        propositionsLevier = propositionsDepuisJson(JSONObject(prefs.getString(PROPOSITIONS, "{}") ?: "{}")),
        portions = portionsDepuisJson(JSONObject(prefs.getString(PORTIONS, "{}") ?: "{}")),
        poidsCible = prefs.getString(POIDS_CIBLE, null)?.toDoubleOrNull(),
        referenceKg = prefs.getString(REFERENCE, null)?.toDoubleOrNull(),
        jalons = jalonsDepuisJson(JSONObject(prefs.getString(JALONS, "{}") ?: "{}")),
    )

    /** Poids cible en kg ; null ou valeur hors de 30 à 300 efface (champ vide = rien ne change). */
    fun reglerPoidsCible(kg: Double?) {
        val e = prefs.edit()
        if (kg == null || kg < 30.0 || kg > 300.0) e.remove(POIDS_CIBLE) else e.putString(POIDS_CIBLE, kg.toString())
        e.apply()
    }

    /** Fixe la tendance de départ (référence des jalons) si elle ne l'est pas encore ; une fois fixée, elle ne bouge plus. */
    fun fixerReference(kg: Double) {
        if (!prefs.contains(REFERENCE)) prefs.edit().putString(REFERENCE, kg.toString()).apply()
    }

    /** Enregistre les jalons constatés ; un jalon déjà noté n'est jamais remplacé (le premier passage reste). */
    fun noterJalons(nouveaux: Collection<JalonFranchi>) {
        val e = etat()
        val tous = nouveaux.associateBy { it.numero } + e.jalons
        if (tous.size != e.jalons.size) prefs.edit().putString(JALONS, jalonsVersJson(tous).toString()).apply()
    }

    /**
     * [semaine] : dimanche qui ouvre la semaine. [libelle] null : retire le levier de la semaine. [proposes] : les
     * leviers proposés à ce moment-là ; les non choisis servent de témoins (v1.12).
     */
    fun choisirLevier(semaine: LocalDate, libelle: String?, proposes: List<String> = emptyList()) {
        val e = etat()
        val leviers = e.leviers.toMutableMap()
        val propositions = e.propositionsLevier.toMutableMap()
        if (libelle == null) {
            leviers.remove(semaine)
            propositions.remove(semaine)
        } else {
            leviers[semaine] = libelle
            propositions[semaine] = proposes
        }
        prefs.edit()
            .putString(LEVIERS, leviersVersJson(leviers).toString())
            .putString(PROPOSITIONS, propositionsVersJson(propositions).toString())
            .apply()
    }

    /** Réponse à la proposition de budget du bilan du dimanche [semaine] (v1.12). */
    fun deciderBudget(semaine: LocalDate, ecart: Int, acceptee: Boolean) {
        val decisions = etat().decisionsBudget + (semaine to DecisionBudget(ecart, acceptee))
        prefs.edit().putString(DECISIONS, decisionsVersJson(decisions).toString()).apply()
    }

    fun reglerPortions(p: Portions) {
        prefs.edit().putString(PORTIONS, portionsVersJson(p).toString()).apply()
    }

    fun enregistrerPlan(plan: PlanWeekEnd) {
        val plans = etat().plans.toMutableMap()
        if (plan.vide) plans.remove(plan.vendredi) else plans[plan.vendredi] = plan
        prefs.edit().putString(PLANS, plansVersJson(plans).toString()).apply()
    }

    fun reglerBudget(n: Int) {
        prefs.edit().putInt(BUDGET, n.coerceIn(0, 14)).apply()
    }

    fun reglerSignal(actif: Boolean) {
        prefs.edit().putBoolean(SIGNAL, actif).apply()
    }

    /** Repart de [date] : les semaines d'avant ne comptent plus dans le budget. Leviers et plans sont gardés. */
    fun repartir(date: LocalDate) {
        // v1.19 : un nouveau départ efface la référence et les jalons de l'ancien ; le poids cible reste.
        prefs.edit().putString(DEBUT, date.toString()).remove(REFERENCE).remove(JALONS).apply()
    }

    /** Budget de la semaine en cours, calculé par l'onglet Cap ; sert au texte du signal (qui ne lit pas le poids). */
    fun memoriserBudgetCourant(n: Int) {
        prefs.edit().putInt(BUDGET_COURANT, n).apply()
    }

    fun budgetCourant(): Int = prefs.getInt(BUDGET_COURANT, prefs.getInt(BUDGET, EtatObjectif.BUDGET_INITIAL))

    // ---------- Signal de la semaine : état technique ----------

    fun derniereSemaineSignal(): LocalDate? = prefs.getString(SIGNAL_SEMAINE, null)?.let { LocalDate.parse(it) }

    fun noterSignal(semaine: LocalDate) {
        prefs.edit().putString(SIGNAL_SEMAINE, semaine.toString()).apply()
    }

    // ---------- Sauvegarde ----------

    fun versJson(): JSONObject {
        val e = etat()
        return JSONObject()
            .put("debut", e.debut.toString())
            .put("budget_initial", e.budgetInitial)
            .put("signal_actif", e.signalActif)
            .put("leviers", leviersVersJson(e.leviers))
            .put("plans", plansVersJson(e.plans))
            .put("decisions_budget", decisionsVersJson(e.decisionsBudget))
            .put("propositions_levier", propositionsVersJson(e.propositionsLevier))
            .put("portions", portionsVersJson(e.portions))
            .put("poids_cible", e.poidsCible ?: JSONObject.NULL)
            .put("reference_kg", e.referenceKg ?: JSONObject.NULL)
            .put("jalons", jalonsVersJson(e.jalons))
    }

    /** Restaure une sauvegarde : leviers et plans fusionnés, la sauvegarde l'emporte pour un même jour. */
    fun importer(json: JSONObject) {
        val e = etat()
        val leviers = e.leviers + (json.optJSONObject("leviers")?.let { leviersDepuisJson(it) } ?: emptyMap())
        val plans = e.plans + (json.optJSONObject("plans")?.let { plansDepuisJson(it) } ?: emptyMap())
        val decisions = e.decisionsBudget + (json.optJSONObject("decisions_budget")?.let { decisionsDepuisJson(it) } ?: emptyMap())
        val propositions = e.propositionsLevier +
            (json.optJSONObject("propositions_levier")?.let { propositionsDepuisJson(it) } ?: emptyMap())
        val edit = prefs.edit()
            .putString(LEVIERS, leviersVersJson(leviers).toString())
            .putString(PLANS, plansVersJson(plans).toString())
            .putString(DECISIONS, decisionsVersJson(decisions).toString())
            .putString(PROPOSITIONS, propositionsVersJson(propositions).toString())
        json.optJSONObject("portions")?.let { edit.putString(PORTIONS, it.toString()) }
        // v1.19 : absents d'une sauvegarde plus ancienne. Le poids cible vide de la sauvegarde ne défait pas celui du téléphone ;
        // la référence et les premiers passages déjà notés ici l'emportent sur ceux de la sauvegarde.
        if (json.has("poids_cible") && !json.isNull("poids_cible") && !prefs.contains(POIDS_CIBLE)) {
            json.getDouble("poids_cible").takeIf { it in 30.0..300.0 }?.let { edit.putString(POIDS_CIBLE, it.toString()) }
        }
        if (json.has("reference_kg") && !json.isNull("reference_kg") && !prefs.contains(REFERENCE)) {
            edit.putString(REFERENCE, json.getDouble("reference_kg").toString())
        }
        json.optJSONObject("jalons")?.let { edit.putString(JALONS, jalonsVersJson(jalonsDepuisJson(it) + e.jalons).toString()) }
        json.optString("debut", "").takeIf { it.isNotEmpty() }?.let { edit.putString(DEBUT, it) }
        if (json.has("budget_initial")) edit.putInt(BUDGET, json.getInt("budget_initial"))
        if (json.has("signal_actif")) edit.putBoolean(SIGNAL, json.getBoolean("signal_actif"))
        edit.apply()
    }

    private fun leviersVersJson(leviers: Map<LocalDate, String>): JSONObject {
        val o = JSONObject()
        leviers.toSortedMap().forEach { (d, l) -> o.put(d.toString(), l) }
        return o
    }

    /**
     * v1.11 : les semaines commencent le dimanche. Un levier enregistré sur un lundi (v1.9, v1.10) passe au
     * dimanche de la veille, qui ouvre désormais la même semaine.
     */
    private fun leviersDepuisJson(o: JSONObject): Map<LocalDate, String> =
        o.keys().asSequence().mapNotNull { k ->
            runCatching {
                val d = LocalDate.parse(k)
                (if (d.dayOfWeek == DayOfWeek.MONDAY) d.minusDays(1) else d) to o.getString(k)
            }.getOrNull()
        }.toMap()

    private fun plansVersJson(plans: Map<LocalDate, PlanWeekEnd>): JSONObject {
        val o = JSONObject()
        plans.toSortedMap().forEach { (d, p) ->
            val repas = JSONObject()
            p.repas.forEach { (k, v) -> repas.put(k, v) }
            val bieres = JSONObject()
            p.bieres.forEach { (k, v) -> bieres.put(k, v) }
            o.put(d.toString(), JSONObject().put("repas", repas).put("bieres", bieres))
        }
        return o
    }

    private fun plansDepuisJson(o: JSONObject): Map<LocalDate, PlanWeekEnd> =
        o.keys().asSequence().mapNotNull { k ->
            runCatching {
                val p = o.getJSONObject(k)
                val repas = p.optJSONObject("repas") ?: JSONObject()
                val bieres = p.optJSONObject("bieres") ?: JSONObject()
                val vendredi = LocalDate.parse(k)
                vendredi to PlanWeekEnd(
                    vendredi = vendredi,
                    repas = repas.keys().asSequence().associateWith { repas.getString(it) },
                    bieres = bieres.keys().asSequence().associateWith { bieres.getInt(it) },
                )
            }.getOrNull()
        }.toMap()

    private fun decisionsVersJson(d: Map<LocalDate, DecisionBudget>): JSONObject {
        val o = JSONObject()
        d.toSortedMap().forEach { (k, v) -> o.put(k.toString(), JSONObject().put("ecart", v.ecart).put("acceptee", v.acceptee)) }
        return o
    }

    private fun decisionsDepuisJson(o: JSONObject): Map<LocalDate, DecisionBudget> =
        o.keys().asSequence().mapNotNull { k ->
            runCatching {
                val v = o.getJSONObject(k)
                LocalDate.parse(k) to DecisionBudget(v.getInt("ecart"), v.getBoolean("acceptee"))
            }.getOrNull()
        }.toMap()

    private fun propositionsVersJson(p: Map<LocalDate, List<String>>): JSONObject {
        val o = JSONObject()
        p.toSortedMap().forEach { (k, v) -> o.put(k.toString(), org.json.JSONArray(v)) }
        return o
    }

    private fun propositionsDepuisJson(o: JSONObject): Map<LocalDate, List<String>> =
        o.keys().asSequence().mapNotNull { k ->
            runCatching {
                val a = o.getJSONArray(k)
                LocalDate.parse(k) to (0 until a.length()).map { a.getString(it) }
            }.getOrNull()
        }.toMap()

    private fun jalonsVersJson(j: Map<Int, JalonFranchi>): JSONObject {
        val o = JSONObject()
        j.toSortedMap().forEach { (k, v) -> o.put(k.toString(), JSONObject().put("date", v.date.toString()).put("semaine", v.semaine.toString())) }
        return o
    }

    private fun jalonsDepuisJson(o: JSONObject): Map<Int, JalonFranchi> =
        o.keys().asSequence().mapNotNull { k ->
            runCatching {
                val v = o.getJSONObject(k)
                val n = k.toInt()
                n to JalonFranchi(n, LocalDate.parse(v.getString("date")), LocalDate.parse(v.getString("semaine")))
            }.getOrNull()
        }.toMap()

    private fun portionsVersJson(p: Portions): JSONObject =
        JSONObject().put("whey", p.whey).put("oeuf", p.oeuf).put("viande", p.viande)

    private fun portionsDepuisJson(o: JSONObject): Portions {
        val d = Portions()
        return Portions(o.optDouble("whey", d.whey), o.optDouble("oeuf", d.oeuf), o.optDouble("viande", d.viande))
    }

    companion object {
        private const val DEBUT = "debut"
        private const val BUDGET = "budget_initial"
        private const val BUDGET_COURANT = "budget_courant"
        private const val LEVIERS = "leviers"
        private const val PLANS = "plans"
        private const val SIGNAL = "signal_actif"
        private const val SIGNAL_SEMAINE = "signal_semaine"
        private const val DECISIONS = "decisions_budget"
        private const val PROPOSITIONS = "propositions_levier"
        private const val PORTIONS = "portions"
        private const val POIDS_CIBLE = "poids_cible"
        private const val REFERENCE = "reference_kg"
        private const val JALONS = "jalons"
    }
}
