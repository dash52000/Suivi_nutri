package io.github.dash52000.suivinutri.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.dash52000.suivinutri.labo.DecompositionMarge
import io.github.dash52000.suivinutri.labo.Niveau
import io.github.dash52000.suivinutri.repas.ServicesRepas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import io.github.dash52000.suivinutri.labo.SyntheseRepas

/** Ce que les phrases disent de l'apport (v1.18 B), dans le Labo : détail ; le bilan en montre un résumé ([CarteApportBilan]). */
@Composable
internal fun SectionRepasLabo(s: SyntheseRepas) {
    Section("Ce que tu manges, d'après tes phrases", TextesRepas.AIDE) {
        val absence = TextesRepas.absence(s)
        if (absence != null) {
            LigneRepas(absence)
            return@Section
        }
        LigneRepas(listOfNotNull(TextesRepas.moyenne(s), TextesRepas.repartition(s)).joinToString("\n"))
        TextesRepas.hier(s)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        s.ecartGlobal?.let { LigneRepas(TextesRepas.ecartGlobal(it)) }
        s.margeEcart?.let { MargeEcart(it) }
        val contextes = s.contextes.filter { it.niveau != Niveau.AUCUN }
        if (contextes.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Écarts entre contextes", style = MaterialTheme.typography.titleSmall)
                contextes.forEach { Text(TextesRepas.contexte(it), style = MaterialTheme.typography.bodyMedium) }
            }
        }
        s.message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Carte d'apport du bilan : la moyenne, la répartition et l'écart avec la balance, en trois lignes. */
@Composable
internal fun CarteApportBilan(s: SyntheseRepas) {
    if (s.moyenne == null) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Ce que tes phrases racontent", style = MaterialTheme.typography.titleSmall)
        TextesRepas.moyenne(s)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        TextesRepas.repartition(s)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        s.ecartGlobal?.let { Text(TextesRepas.ecartGlobal(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        PropositionsFacteurs(s)
    }
}

/**
 * Lot 5 A, au bilan du dimanche : un facteur de portion à changer, ou rien. Deux boutons par proposition ; sans tap, rien
 * ne change. Une réponse, dans un sens ou dans l'autre, fait taire la proposition 28 jours.
 */
@Composable
private fun PropositionsFacteurs(s: SyntheseRepas) {
    if (s.propositionsFacteurs.isEmpty()) return
    val context = LocalContext.current
    val portee = rememberCoroutineScope()
    s.propositionsFacteurs.forEach { p ->
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(TextesRepas.propositionFacteur(p), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    portee.launch(Dispatchers.IO) { ServicesRepas.decider(context, p.quantite, p.propose, true) }
                }) { Text("Adopter × ${TextesRepas.facteur(p.propose)}") }
                TextButton(onClick = {
                    portee.launch(Dispatchers.IO) { ServicesRepas.decider(context, p.quantite, p.actuel, false) }
                }) { Text("Garder × ${TextesRepas.facteur(p.actuel)}") }
            }
        }
    }
}

/**
 * « D'où vient la marge » (lot 5 B), derrière un « ? » : une barre empilée, la plus grosse source en accent, les autres
 * en gris plus ou moins foncés, chacune nommée en toutes lettres dessous. Aucun conseil.
 */
@Composable
private fun MargeEcart(d: DecompositionMarge) {
    var ouvert by remember { mutableStateOf(false) }
    TextButton(onClick = { ouvert = !ouvert }) { Text(if (ouvert) "Masquer d'où vient la marge" else "D'où vient la marge ?") }
    if (!ouvert) return
    val triees = d.parts.sortedByDescending { it.second }
    val gris = MaterialTheme.colorScheme.onSurfaceVariant
    val couleurs = triees.indices.map { i ->
        if (i == 0) MaterialTheme.colorScheme.primary else gris.copy(alpha = (0.65f - 0.12f * (i - 1)).coerceAtLeast(0.2f))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
            triees.forEachIndexed { i, (_, p) ->
                if (p > 0.0) Box(Modifier.weight(p.toFloat()).height(14.dp).background(couleurs[i]))
            }
        }
        triees.forEachIndexed { i, (s, p) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(couleurs[i]))
                Text(
                    "  ${s.libelle} : ${Math.round(p * 100)} %",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Text(
            TextesRepas.AIDE_MARGE,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LigneRepas(texte: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Text(texte, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
