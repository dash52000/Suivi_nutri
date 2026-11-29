package io.github.dash52000.suivinutri.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.dash52000.suivinutri.labo.Hall
import io.github.dash52000.suivinutri.data.Affichage
import io.github.dash52000.suivinutri.data.Condition
import io.github.dash52000.suivinutri.data.Configuration
import io.github.dash52000.suivinutri.data.Journal
import io.github.dash52000.suivinutri.data.Moment
import io.github.dash52000.suivinutri.data.Objectif
import io.github.dash52000.suivinutri.data.QuestionPerso
import io.github.dash52000.suivinutri.data.Questionnaire
import io.github.dash52000.suivinutri.data.TypePerso
import io.github.dash52000.suivinutri.data.Usage
import io.github.dash52000.suivinutri.health.HealthData
import io.github.dash52000.suivinutri.labo.ColonnesRepas
import io.github.dash52000.suivinutri.labo.JourLabo
import io.github.dash52000.suivinutri.labo.SyntheseRepas
import io.github.dash52000.suivinutri.labo.TableAnalyse
import io.github.dash52000.suivinutri.labo.collecterJours
import io.github.dash52000.suivinutri.labo.joursSansSante
import io.github.dash52000.suivinutri.notif.Rappel
import io.github.dash52000.suivinutri.notif.Rattrapage
import io.github.dash52000.suivinutri.notif.Signal
import io.github.dash52000.suivinutri.repas.ServicesRepas
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate

private val libellesConditions = listOf(
    Condition.TOUJOURS to "Tous les soirs",
    Condition.SEANCE to "Jours de séance",
    Condition.SEANCE_MIDI to "Séance le midi",
    Condition.BEAUX_PARENTS to "Soirs chez les beaux-parents",
    Condition.MIDI_PAS_EXTERIEUR to "Midi pas à l'extérieur",
)

@Composable
fun EcranReglages(
    journal: Journal,
    config: Configuration,
    health: HealthData,
    objectif: Objectif,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var actif by remember { mutableStateOf(Rappel.actif(context)) }
    var heure by remember { mutableIntStateOf(Rappel.heure(context)) }
    var minute by remember { mutableIntStateOf(Rappel.minute(context)) }
    var notifsOk by remember { mutableStateOf(Rappel.notifsAutorisees(context)) }
    var rattrapage by remember { mutableStateOf(Rattrapage.reglageActif(context)) }
    var message by remember { mutableStateOf<String?>(null) }
    var masquerPesee by remember { mutableStateOf(Affichage.masquerPesee(context)) }
    val aDesPhrases = remember {
        try { ServicesRepas.contenu(context).let { it.phrases.isNotEmpty() || it.tirages.isNotEmpty() } } catch (e: Exception) { false }
    }

    val demanderNotifs = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifsOk = it
    }
    val exporterJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            // La sauvegarde contient le journal, la configuration des questions et, s'il y en a, les phrases (repas.json).
            val racine = JSONObject(journal.exportJson())
                .put("configuration", config.versJson())
                .put("objectif", objectif.versJson())
            var sansPhrases: String? = null
            try {
                val c = ServicesRepas.contenu(context)
                if (c.phrases.isNotEmpty() || c.tirages.isNotEmpty()) racine.put("repas", JSONObject(ServicesRepas.exporterJson(context)))
            } catch (e: Exception) {
                sansPhrases = e.message ?: e.javaClass.simpleName
                Usage.log(context, "export_erreur", "repas: $sansPhrases")
            }
            val ok = ecrire(context, uri, racine.toString(2), "Sauvegarde enregistrée.")
            message = if (sansPhrases != null && ok == "Sauvegarde enregistrée.") "$ok Sans les phrases ($sansPhrases)." else ok
            Usage.log(context, "export", "json")
        }
    }
    val exporterRepas = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            message = try {
                ecrire(context, uri, ServicesRepas.exporterJson(context), "Phrases enregistrées (repas.json).")
            } catch (e: Exception) {
                "Échec de l'export des phrases : ${e.message ?: e.javaClass.simpleName}"
            }
            Usage.log(context, "export", "repas")
        }
    }
    val exporterCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            message = "Préparation de la table d'analyse… (ne quitte pas l'appli avant le message de fin)"
            val appCtx = context.applicationContext
            // Hors de l'écran : changer d'onglet n'annule plus le calcul. Sinon le fichier choisi restait à 0 octet,
            // créé par le sélecteur avant que la table soit prête.
            scopeExport.launch {
                val aujourdHui = LocalDate.now()
                // Une colonne par question : intégrées, perso, puis l'alcool.
                val ids = Questionnaire.questions.map { it.id } + config.perso().map { it.id } + Questionnaire.ID_ALCOOL
                message = try {
                    val (lus, cause) = joursPourExport(appCtx, health, journal, config)
                    val jours = lus ?: joursSansSante(journal.toutes())
                    // Après le calcul du Labo : sa synthèse des phrases est alors en cache (apport du jour par le modèle).
                    val colonnes = colonnesRepas(appCtx, journal, aujourdHui, CalculLabo.enCache(journal, config)?.repas)
                    val texte = TableAnalyse.csv(jours, aujourdHui, ids, objectif.etat(), colonnes)
                    Usage.log(appCtx, "export", if (lus != null) "analyse" else "analyse_sans_sante: $cause")
                    ecrire(
                        appCtx, uri, texte,
                        if (lus != null) "Table d'analyse enregistrée (une ligne par jour)."
                        else "Health Connect inaccessible ($cause) : table enregistrée avec tes réponses seulement. " +
                            "Ouvre le Labo, attends le calcul, puis relance l'export.",
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Dernier recours : un fichier jamais vide, avec les réponses seules, et la cause dans le journal.
                    Usage.log(appCtx, "export_erreur", e.message ?: e.javaClass.simpleName)
                    try {
                        val texte = TableAnalyse.csv(
                            joursSansSante(journal.toutes()), aujourdHui, ids, objectif.etat(),
                            colonnesRepas(appCtx, journal, aujourdHui, null),
                        )
                        ecrire(
                            appCtx, uri, texte,
                            "Le calcul complet a échoué (${e.message ?: e.javaClass.simpleName}) : table enregistrée " +
                                "avec tes réponses seulement.",
                        )
                    } catch (e2: Exception) {
                        "Échec de l'export : ${e2.message ?: e2.javaClass.simpleName}"
                    }
                }
            }
        }
    }
    val exporterUsage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            Usage.log(context, "export", "usage")
            message = ecrire(context, uri, Usage.exporter(context), "Journal d'utilisation enregistré.")
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            message = try {
                val texte = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("fichier illisible")
                val jours = journal.importJson(texte)
                JSONObject(texte).optJSONObject("configuration")?.let { config.importer(it) }
                JSONObject(texte).optJSONObject("objectif")?.let {
                    objectif.importer(it)
                    Signal.programmer(context)
                }
                // Les phrases ont leur propre format et leur propre version : un échec ici ne défait pas le reste.
                val phrases = JSONObject(texte).optJSONObject("repas")?.let {
                    try {
                        ServicesRepas.importerJson(context, it.toString()).toString()
                    } catch (e: Exception) {
                        Usage.log(context, "import_erreur", "repas: ${e.message ?: e.javaClass.simpleName}")
                        "erreur : ${e.message ?: e.javaClass.simpleName}"
                    }
                }
                Usage.log(context, "import", "jours=$jours phrases=${phrases ?: "-"}")
                if (phrases == null) "$jours jour(s) restauré(s)."
                else if (phrases.startsWith("erreur")) "$jours jour(s) restauré(s). Phrases non restaurées ($phrases)."
                else "$jours jour(s) et $phrases phrase(s) restauré(s)."
            } catch (e: Exception) {
                "Import impossible : ${e.message}"
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Rappel du soir", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Notif quotidienne", modifier = Modifier.weight(1f))
            Switch(
                checked = actif,
                onCheckedChange = {
                    actif = it
                    Rappel.regler(context, it, heure, minute)
                    Usage.log(context, "reglage", "notif_active=$it")
                },
            )
        }
        OutlinedButton(
            enabled = actif,
            onClick = {
                TimePickerDialog(
                    context,
                    { _, h, m ->
                        heure = h
                        minute = m
                        Rappel.regler(context, actif, h, m)
                        Usage.log(context, "reglage", "notif_heure=%02d:%02d".format(h, m))
                    },
                    heure, minute, true,
                ).show()
            },
        ) { Text("Heure : %02d:%02d".format(heure, minute)) }
        Text(
            "Pas de relance si tu l'ignores, et pas de notif si tu as déjà rempli la journée.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Rattrapage le lendemain matin")
                Text(
                    "À %02d h %02d, seulement si la veille n'a aucune réponse.".format(Rattrapage.HEURE, Rattrapage.MINUTE),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = rattrapage,
                enabled = actif,
                onCheckedChange = {
                    rattrapage = it
                    Rattrapage.regler(context, it)
                    Usage.log(context, "reglage", "rattrapage_actif=$it")
                },
            )
        }
        if (!notifsOk && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Text("Les notifications sont bloquées pour l'appli.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { demanderNotifs.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                Text("Autoriser les notifications")
            }
        }

        HorizontalDivider()
        Text("Affichage", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Masquer la pesée du jour")
                Text(
                    "Seule la tendance lissée s'affiche. Les calculs du labo restent identiques.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = masquerPesee,
                onCheckedChange = {
                    masquerPesee = it
                    Affichage.regler(context, it)
                    Usage.log(context, "reglage", "masquer_pesee=$it")
                },
            )
        }
        HorizontalDivider()
        SectionObjectif(objectif)
        HorizontalDivider()
        SectionQuestions(config)
        HorizontalDivider()
        SectionLectureIa()
        HorizontalDivider()

        Text("Sauvegarde", style = MaterialTheme.typography.titleMedium)
        Text(
            "Tes réponses restent sur le téléphone. Exporte de temps en temps une sauvegarde, " +
                "par exemple dans ton Drive : c'est elle qui protège ton historique.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { exporterJson.launch("suivi-nutri-${LocalDate.now()}.json") }) {
            Text("Exporter une sauvegarde (JSON)")
        }
        OutlinedButton(onClick = { exporterCsv.launch("suivi-nutri-${LocalDate.now()}.csv") }) {
            Text("Exporter pour R (CSV)")
        }
        Text(
            "Une ligne par jour : pesée, tendance et son incertitude, dépense, sommeil, séances, réponses, alcool.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (aDesPhrases) {
            OutlinedButton(onClick = { exporterRepas.launch("suivi-nutri-repas-${LocalDate.now()}.json") }) {
                Text("Exporter les phrases (repas.json)")
            }
            Text(
                "Tes phrases, leur lecture et les tirages, pour R (jsonlite). Elles sont déjà dans la sauvegarde JSON ; " +
                    "les clés API n'y sont jamais.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "application/octet-stream", "*/*")) }) {
            Text("Restaurer une sauvegarde")
        }
        OutlinedButton(onClick = { exporterUsage.launch("suivi-nutri-usage-${LocalDate.now()}.csv") }) {
            Text("Exporter le journal d'utilisation")
        }
        Text(
            "Ce que tu fais dans l'appli (notifs, ouvertures, réponses, écrans consultés), horodaté. " +
                "Il reste sur le téléphone ; il sert à décider quoi alléger au prochain point.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        message?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun SectionQuestions(config: Configuration) {
    var enPause by remember { mutableStateOf(config.enPause()) }
    var perso by remember { mutableStateOf(config.perso()) }
    var formulaireOuvert by remember { mutableStateOf(false) }
    var aSupprimer by remember { mutableStateOf<QuestionPerso?>(null) }

    val context = LocalContext.current

    fun basculer(id: String, active: Boolean) {
        config.mettreEnPause(id, !active)
        Usage.log(context, "reglage", "question=$id;active=$active")
        enPause = config.enPause()
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Questions du soir", style = MaterialTheme.typography.titleMedium)
        Text(
            "Mets en pause ce qui ne te sert plus. Les réponses déjà données restent dans l'historique et le labo.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Questionnaire.questions.forEach { q ->
            LigneQuestion(
                libelle = "${q.moment.libelle} · ${q.libelle}" + if (q.ressenti) " (ressenti)" else "",
                active = q.id !in enPause,
                verrouillee = q.id == Questionnaire.ID_DINER,
                onBasculer = { basculer(q.id, it) },
            )
        }

        Text("Tes questions", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        if (perso.isEmpty()) {
            Text(
                "Aucune pour l'instant.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        perso.forEach { q ->
            LigneQuestion(
                libelle = "${q.moment.libelle} · ${q.libelle}",
                active = q.id !in enPause,
                verrouillee = false,
                onBasculer = { basculer(q.id, it) },
                onSupprimer = { aSupprimer = q },
            )
        }
        if (formulaireOuvert) {
            FormulaireQuestion(
                onAjouter = { libelle, type, tenuSi, condition, moment ->
                    val q = config.ajouter(libelle, type, tenuSi, condition, moment)
                    Usage.log(context, "reglage", "question_ajoutee=${q.id}")
                    perso = config.perso()
                    formulaireOuvert = false
                },
                onAnnuler = { formulaireOuvert = false },
            )
        } else {
            TextButton(onClick = { formulaireOuvert = true }) { Text("+ Ajouter une question") }
        }
    }

    aSupprimer?.let { q ->
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            title = { Text("Supprimer la question ?") },
            text = {
                Text("« ${q.libelle} » ne sera plus posée. Les réponses déjà données restent dans tes sauvegardes.")
            },
            confirmButton = {
                TextButton(onClick = {
                    config.supprimer(q.id)
                    Usage.log(context, "reglage", "question_supprimee=${q.id}")
                    perso = config.perso()
                    enPause = config.enPause()
                    aSupprimer = null
                }) { Text("Supprimer") }
            },
            dismissButton = { TextButton(onClick = { aSupprimer = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun LigneQuestion(
    libelle: String,
    active: Boolean,
    verrouillee: Boolean,
    onBasculer: (Boolean) -> Unit,
    onSupprimer: (() -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            libelle,
            style = MaterialTheme.typography.bodyMedium,
            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (onSupprimer != null) TextButton(onClick = onSupprimer) { Text("Supprimer") }
        Switch(checked = active, enabled = !verrouillee, onCheckedChange = onBasculer)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormulaireQuestion(
    onAjouter: (String, TypePerso, String, Condition, Moment) -> Unit,
    onAnnuler: () -> Unit,
) {
    var libelle by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(TypePerso.OUI_NON) }
    var tenuSi by remember { mutableStateOf("oui") }
    var condition by remember { mutableStateOf(Condition.TOUJOURS) }
    var moment by remember { mutableStateOf(Moment.SOIR) }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = libelle,
                onValueChange = { libelle = it },
                label = { Text("Question") },
                placeholder = { Text("Ex. : Grignoté après le dîner ?") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Réponses possibles", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TypePerso.entries.forEach { t ->
                    FilterChip(selected = t == type, onClick = { type = t }, label = { Text(t.libelle) })
                }
            }
            Text("Réflexe tenu si la réponse est", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tenuSi == "oui", onClick = { tenuSi = "oui" }, label = { Text("Oui") })
                FilterChip(selected = tenuSi == "non", onClick = { tenuSi = "non" }, label = { Text("Non") })
            }
            Text("Moment de la journée", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Moment.entries.forEach { m ->
                    FilterChip(selected = m == moment, onClick = { moment = m }, label = { Text(m.libelle) })
                }
            }
            Text("Quand la poser", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                libellesConditions.forEach { (c, l) ->
                    FilterChip(selected = c == condition, onClick = { condition = c }, label = { Text(l) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = libelle.isNotBlank(),
                    onClick = { onAjouter(libelle, type, tenuSi, condition, moment) },
                ) { Text("Ajouter") }
                TextButton(onClick = onAnnuler) { Text("Annuler") }
            }
        }
    }
}

/**
 * Jours de la table d'analyse (correctif du 20/11/2026). L'export reprend le calcul partagé du Labo et du Cap : en
 * cache s'il a moins de 3 heures (aucune lecture de Health Connect), sinon la même lecture que le Labo. Avant,
 * l'export relisait seul un an de Health Connect au retour du sélecteur de fichier ; un refus (SecurityException)
 * y donnait une table sans poids ni montre, sans dire pourquoi (export du 20/11/2026).
 * Un refus est retenté une fois après 2 s (au retour du sélecteur, l'appli n'est pas toujours déjà vue au premier
 * plan par Health Connect). Renvoie (jours, null), ou (null, cause du refus).
 */
private suspend fun joursPourExport(
    context: Context,
    health: HealthData,
    journal: Journal,
    config: Configuration,
): Pair<List<JourLabo>?, String?> {
    var cause: String? = null
    for (essai in 0..1) {
        if (essai > 0) delay(2_000)
        try {
            return CalculLabo.obtenir(context, health, journal, config, forcer = false, origine = "export").jours to null
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            cause = e.message ?: e.javaClass.simpleName
        } catch (e: Exception) {
            // Le calcul du Labo a échoué après la lecture : la table n'en dépend pas, on relit sans lui.
            Usage.log(context, "export_erreur_labo", e.message ?: e.javaClass.simpleName)
            return try {
                collecterJours(health, journal, LocalDate.now()) to null
            } catch (e2: SecurityException) {
                null to (e2.message ?: e2.javaClass.simpleName)
            }
        }
    }
    return null to cause
}

/** Colonnes des phrases pour la table d'analyse ; null sans phrase, ou si leur lecture échoue (la table reste celle d'avant). */
private fun colonnesRepas(context: Context, journal: Journal, aujourdHui: LocalDate, synthese: SyntheseRepas?): ColonnesRepas? =
    try {
        ColonnesRepas.construire(ServicesRepas.contenu(context), journal.toutes(), ServicesRepas.table(context), aujourdHui, synthese)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Usage.log(context, "export_erreur", "repas: ${e.message ?: e.javaClass.simpleName}")
        null
    }

/** Portée de l'export CSV : vit autant que l'appli, pour que quitter l'onglet n'interrompe pas l'écriture. */
private val scopeExport = CoroutineScope(SupervisorJob() + Dispatchers.Default)

private fun ecrire(context: Context, uri: Uri, texte: String, succes: String): String =
    try {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(texte.toByteArray()) }
            ?: error("fichier inaccessible")
        succes
    } catch (e: Exception) {
        "Échec : ${e.message}"
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SectionObjectif(objectif: Objectif) {
    val context = LocalContext.current
    var etat by remember { mutableStateOf(objectif.etat()) }
    var confirmerDepart by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Objectif", style = MaterialTheme.typography.titleMedium)
        Text(
            "Couloir d'effort de ${nombre(Hall.effortPourPente(etat.couloirBas), 0)} à " +
                "${nombre(Hall.effortPourPente(etat.couloirHaut), 0)} kcal/j (au départ, ${nombre(etat.couloirBas, 2)} à " +
                "${nombre(etat.couloirHaut, 2)} kg par semaine), depuis le ${etat.debut.format(formatCourt)}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Budget bière de départ (bouteilles de 33 cl par semaine)", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (0..7).forEach { n ->
                FilterChip(
                    selected = etat.budgetInitial == n,
                    onClick = {
                        objectif.reglerBudget(n)
                        Usage.log(context, "reglage", "budget_bieres=$n")
                        etat = objectif.etat()
                    },
                    label = { Text(n.toString()) },
                )
            }
        }
        Text(
            "Le bilan du dimanche propose une bière de moins après 2 semaines de suite au-dessus du couloir, une de " +
                "plus après 2 semaines dans le couloir (sans dépasser ce budget de départ) ; c'est toi qui valides.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Notif du bilan du dimanche")
                Text(
                    "Une notif par semaine, le dimanche à ${Signal.HEURE} h : ton bilan est prêt, et le soir à surveiller " +
                        "dans la semaine qui vient.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = etat.signalActif,
                onCheckedChange = {
                    objectif.reglerSignal(it)
                    Signal.programmer(context)
                    Usage.log(context, "reglage", "signal_actif=$it")
                    etat = objectif.etat()
                },
            )
        }
        // v1.19 : poids cible facultatif. Vide = rien ne change ; renseigné = la distance en kg sous le graphique du Cap.
        var cibleTexte by remember { mutableStateOf(etat.poidsCible?.let { nombre(it, 1).replace(" ", "") } ?: "") }
        OutlinedTextField(
            value = cibleTexte,
            onValueChange = { t ->
                cibleTexte = t
                val kg = t.replace(',', '.').toDoubleOrNull()
                if (t.isBlank() || (kg != null && kg in 30.0..300.0)) {
                    objectif.reglerPoidsCible(kg)
                    Usage.log(context, "objectif_saisi", "poids_cible=${if (kg == null) "efface" else "renseigne"}")
                    etat = objectif.etat()
                }
            },
            label = { Text("Poids cible (kg)") },
            placeholder = { Text("facultatif") },
            supportingText = { Text("Vide par défaut. Le Cap en tire une distance en kg, jamais une date lointaine.") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Protéines par portion (g)", style = MaterialTheme.typography.labelLarge)
        listOf(
            Triple("Whey (une dose)", listOf(20.0, 25.0, 30.0), etat.portions.whey),
            Triple("Œuf", listOf(6.0, 7.0), etat.portions.oeuf),
            Triple("Viande ou poisson (100-120 g)", listOf(20.0, 25.0, 30.0), etat.portions.viande),
        ).forEachIndexed { i, (libelle, choix, actuel) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(libelle, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                choix.forEach { g ->
                    FilterChip(
                        selected = actuel == g,
                        onClick = {
                            val p = etat.portions
                            objectif.reglerPortions(
                                when (i) { 0 -> p.copy(whey = g); 1 -> p.copy(oeuf = g); else -> p.copy(viande = g) }
                            )
                            Usage.log(context, "reglage", "portion_${i}=$g")
                            etat = objectif.etat()
                        },
                        label = { Text(nombre(g, 0)) },
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
        OutlinedButton(onClick = { confirmerDepart = true }) { Text("Repartir de cette semaine") }
    }

    if (confirmerDepart) {
        AlertDialog(
            onDismissRequest = { confirmerDepart = false },
            title = { Text("Repartir de cette semaine ?") },
            text = {
                Text(
                    "Les semaines d'avant ne comptent plus pour le cap ni pour le budget bière. Leviers et plans " +
                        "du week-end restent enregistrés."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    objectif.repartir(LocalDate.now())
                    Usage.log(context, "reglage", "objectif_depart=${LocalDate.now()}")
                    etat = objectif.etat()
                    confirmerDepart = false
                }) { Text("Repartir") }
            },
            dismissButton = { TextButton(onClick = { confirmerDepart = false }) { Text("Annuler") } },
        )
    }
}
