package io.github.dash52000.suivinutri.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.dash52000.suivinutri.data.Alcool
import io.github.dash52000.suivinutri.data.Boisson
import io.github.dash52000.suivinutri.data.Condition
import io.github.dash52000.suivinutri.data.Configuration
import io.github.dash52000.suivinutri.data.EntreeJour
import io.github.dash52000.suivinutri.data.Journal
import io.github.dash52000.suivinutri.data.Usage
import io.github.dash52000.suivinutri.data.Moment
import io.github.dash52000.suivinutri.data.Question
import io.github.dash52000.suivinutri.data.Questionnaire
import io.github.dash52000.suivinutri.data.StyleBoisson
import io.github.dash52000.suivinutri.health.HealthData
import io.github.dash52000.suivinutri.notif.Rattrapage
import io.github.dash52000.suivinutri.repas.ServicesRepas
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val formatDate = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)

private fun libelleDate(date: LocalDate): String {
    val aujourdHui = LocalDate.now()
    return when (date) {
        aujourdHui -> "Ce soir"
        aujourdHui.minusDays(1) -> "Hier"
        else -> date.format(formatDate).replaceFirstChar { it.uppercase() }
    }
}

private fun fmt(x: Double, decimales: Int): String =
    String.format(Locale.FRENCH, "%.${decimales}f", x)

private fun fmtDegre(d: Double): String = if (d % 1.0 == 0.0) fmt(d, 0) else fmt(d, 1)

@Composable
fun EcranSoir(
    journal: Journal,
    config: Configuration,
    health: HealthData,
    modifier: Modifier = Modifier,
    /** v1.17 : journée demandée par la notif de rattrapage (hier), consommée à l'ouverture. */
    dateDemandee: MutableState<LocalDate?>? = null,
) {
    // Relu à chaque entrée dans l'onglet : reflète les changements faits dans Réglages.
    val context = LocalContext.current
    val questions = remember { config.questionnaire() }
    val phrasesActives = remember { ServicesRepas.disponible(context) }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var entree by remember(date) { mutableStateOf(journal.entree(date)) }
    var seance by remember(date) { mutableStateOf<Boolean?>(null) }
    var seanceMidi by remember(date) { mutableStateOf<Boolean?>(null) }
    var ressentisOuverts by remember { mutableStateOf(false) }

    LaunchedEffect(dateDemandee?.value) {
        val demande = dateDemandee ?: return@LaunchedEffect
        val d = demande.value ?: return@LaunchedEffect
        date = d
        demande.value = null
    }
    // v1.17 : hier sans aucune réponse ? Bandeau de rattrapage sur la journée du jour (relu quand on change de jour).
    val hier = LocalDate.now().minusDays(1)
    var hierVide by remember(date) { mutableStateOf(journal.entree(hier).vide) }

    // Séances du jour, pour n'afficher que les questions utiles. En cas d'échec : on affiche tout.
    LaunchedEffect(date) {
        try {
            // Les marches enregistrées sur la montre ne sont pas des séances (v1.11).
            val activites = health.journees(date, date).firstOrNull()?.activites.orEmpty().filter { !it.marche }
            seance = activites.isNotEmpty()
            seanceMidi = activites.any { it.debut.hour in 10..14 }
        } catch (_: Exception) {
            seance = null
            seanceMidi = null
        }
    }

    fun mettreAJour(nouvelle: EntreeJour) {
        entree = nouvelle
        journal.enregistrer(nouvelle)
        if (nouvelle.date == hier && !nouvelle.vide) {
            hierVide = false
            Rattrapage.retirer(context)
        }
    }

    // v1.18 B : pré-cochage d'après les phrases lues (suggéré, jamais enregistré tant qu'il n'est pas tapé).
    val versionRepas by ServicesRepas.version.collectAsState()
    var suggestions by remember(date) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(date, entree.reponses, versionRepas, phrasesActives) {
        // Hors du fil principal : lit repas.json et la table CIQUAL.
        suggestions = if (!phrasesActives) emptyMap() else withContext(Dispatchers.IO) {
            try {
                ServicesRepas.saisie(context).precochage(date, entree.reponses)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }

    // Retaper la réponse choisie l'efface : retour à « pas de réponse ».
    fun repondre(id: String, code: String) {
        val suggere = suggestions[id]
        if (suggere != null && entree.reponses[id] == null) {
            Usage.log(context, "precochage", "jour=$date;question=$id;issue=${if (code == suggere) "valide" else "corrige"}")
        }
        val reponses = entree.reponses.toMutableMap()
        if (reponses[id] == code) reponses.remove(id) else reponses[id] = code
        Usage.log(context, "reponse", "jour=$date;question=$id;valeur=${reponses[id] ?: "efface"}")
        // Une question qui devient masquée (ex. « Devant un écran ? » après « Extérieur ») perd sa réponse.
        questions.forEach { q ->
            if (Questionnaire.conditionRemplie(q.condition, reponses) == false) reponses.remove(q.id)
        }
        val boissons = if (id == Questionnaire.ID_ALCOOL && reponses[id] != "oui") emptyList() else entree.boissons
        mettreAJour(entree.copy(reponses = reponses, boissons = boissons))
    }

    fun visible(q: Question): Boolean = when (q.condition) {
        Condition.TOUJOURS -> true
        Condition.SEANCE -> seance != false
        Condition.SEANCE_MIDI -> seanceMidi != false
        Condition.BEAUX_PARENTS, Condition.MIDI_PAS_EXTERIEUR ->
            Questionnaire.conditionRemplie(q.condition, entree.reponses) == true
        Condition.DIMANCHE -> date.dayOfWeek == java.time.DayOfWeek.SUNDAY
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { date = date.minusDays(1) }) {
                Text("‹", style = MaterialTheme.typography.headlineSmall)
            }
            Text(
                libelleDate(date),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { date = date.plusDays(1) }, enabled = date.isBefore(LocalDate.now())) {
                Text("›", style = MaterialTheme.typography.headlineSmall)
            }
        }
        if (date == LocalDate.now() && hierVide) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Hier n'est pas rempli. Quelques taps si ça te revient, sinon ça reste vide.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        Usage.log(context, "rattrapage_bandeau", "jour=$hier")
                        date = hier
                    }) { Text("Remplir hier") }
                }
            }
        }
        Text(
            "Chaque tap est enregistré. Retape une réponse pour l'effacer : une question sans réponse ne compte pas.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Par moment de la journée ; un moment sans question visible n'a pas de titre.
        Moment.entries.forEach { moment ->
            val duMoment = questions.filter { !it.ressenti && it.moment == moment && visible(it) }
            if (duMoment.isEmpty() && moment != Moment.JOURNEE) return@forEach
            Text(
                moment.libelle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            duMoment.forEach { q ->
                BlocQuestion(q, entree.reponses[q.id], suggestions[q.id]) { repondre(q.id, it) }
            }
            if (moment == Moment.JOURNEE) {
                BlocAlcool(
                    entree = entree,
                    suggestion = suggestions[Questionnaire.ID_ALCOOL],
                    onRepondre = { repondre(Questionnaire.ID_ALCOOL, it) },
                    onBoissons = {
                Usage.log(context, "boissons", "jour=$date;nb=${it.size}")
                mettreAJour(entree.copy(boissons = it))
            },
                )
            }
        }

        // v1.18 B : les phrases du repas, seulement si une clé API est saisie (sans clé, l'écran reste celui de la v1.17).
        if (phrasesActives) {
            val reponsesVeille = remember(date) { journal.entree(date.minusDays(1)).reponses }
            SectionPhrases(date, entree.reponses, reponsesVeille)
        }

        if (questions.any { it.ressenti }) TextButton(onClick = { ressentisOuverts = !ressentisOuverts }) {
            Text(if (ressentisOuverts) "Masquer les ressentis" else "Ressentis (en option)")
        }
        if (ressentisOuverts) {
            questions.filter { it.ressenti && visible(it) }.forEach { q ->
                BlocQuestion(q, entree.reponses[q.id]) { repondre(q.id, it) }
            }
        }
        // Bilan : relu à chaque réponse, pour que le constat suive ce que tu viens de saisir.
        val toutes = remember(entree) { journal.toutes() }
        val perso = remember { config.perso() }
        BilanSemaine(toutes, perso, date)

        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlocQuestion(q: Question, reponse: String?, suggestion: String? = null, onChoix: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(q.libelle, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            q.options.forEach { o ->
                ChipReponse(o.libelle, reponse == o.code, suggestion != null && reponse == null && suggestion == o.code) { onChoix(o.code) }
            }
        }
        if (suggestion != null && reponse == null) LegendeSuggestion()
    }
}

/** Une réponse à taper ; [suggeree] : la phrase la dit déjà, contour plein et coche (un tap la valide, un autre la corrige). */
@Composable
private fun ChipReponse(libelle: String, selectionnee: Boolean, suggeree: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selectionnee,
        onClick = onClick,
        label = { Text(if (suggeree) "✓ $libelle" else libelle) },
        border = if (suggeree) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    )
}

@Composable
private fun LegendeSuggestion() {
    Text(
        "✓ d'après ta phrase : tape pour valider, ou choisis autre chose. Sans tap, rien n'est enregistré.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlocAlcool(
    entree: EntreeJour,
    suggestion: String? = null,
    onRepondre: (String) -> Unit,
    onBoissons: (List<Boisson>) -> Unit,
) {
    val reponse = entree.reponses[Questionnaire.ID_ALCOOL]
    var formulaireOuvert by remember(entree.date) { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Alcool aujourd'hui", style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChipReponse("Aucun", reponse == "aucun", suggestion == "aucun" && reponse == null) { onRepondre("aucun") }
            ChipReponse("J'en ai bu", reponse == "oui", suggestion == "oui" && reponse == null) {
                formulaireOuvert = reponse != "oui"
                onRepondre("oui")
            }
        }
        if (suggestion != null && reponse == null) LegendeSuggestion()

        if (reponse == "oui") {
            entree.boissons.forEachIndexed { i, b ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${b.libelle} · ${fmt(b.cl, 0)} cl à ${fmtDegre(b.degre)} % → ${fmt(b.unites, 1)} u",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { onBoissons(entree.boissons.filterIndexed { j, _ -> j != i }) }) {
                        Text("Retirer")
                    }
                }
            }
            if (entree.boissons.isNotEmpty()) {
                Text(
                    "Total : ${fmt(entree.unitesAlcool, 1)} unités",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (formulaireOuvert) {
                FormulaireBoisson(
                    onAjouter = {
                        onBoissons(entree.boissons + it)
                        formulaireOuvert = false
                    },
                    onAnnuler = { formulaireOuvert = false },
                )
            } else {
                TextButton(onClick = { formulaireOuvert = true }) { Text("+ Ajouter une boisson") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormulaireBoisson(onAjouter: (Boisson) -> Unit, onAnnuler: () -> Unit) {
    var style by remember { mutableStateOf<StyleBoisson>(Alcool.styles.first()) }
    var cl by remember { mutableDoubleStateOf(style.clParDefaut.toDouble()) }
    var degreTexte by remember { mutableStateOf(fmtDegre(style.degre)) }
    val degre = degreTexte.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 100 }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Style", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Alcool.styles.forEach { s ->
                    FilterChip(
                        selected = s == style,
                        onClick = {
                            style = s
                            cl = s.clParDefaut.toDouble()
                            degreTexte = fmtDegre(s.degre)
                        },
                        label = { Text(s.libelle) },
                    )
                }
            }
            Text("Format", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Alcool.formatsCl.forEach { f ->
                    FilterChip(
                        selected = cl == f.toDouble(),
                        onClick = { cl = f.toDouble() },
                        label = { Text("$f cl") },
                    )
                }
            }
            OutlinedTextField(
                value = degreTexte,
                onValueChange = { degreTexte = it },
                label = { Text("Degré (%)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            Text(
                if (degre != null) "= ${fmt(Alcool.unites(cl, degre), 1)} unité(s)" else "Degré invalide",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = degre != null,
                    onClick = { degre?.let { onAjouter(Boisson(style.code, cl, it)) } },
                ) { Text("Ajouter") }
                TextButton(onClick = onAnnuler) { Text("Annuler") }
            }
        }
    }
}
