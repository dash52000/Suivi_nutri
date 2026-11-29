package io.github.dash52000.suivinutri.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import io.github.dash52000.suivinutri.labo.Niveau
import io.github.dash52000.suivinutri.labo.SyntheseRepas

/** Ce que les phrases disent de l'apport (v1.18 B), dans le Labo : détail ; le bilan en montre un résumé ([CarteApportBilan]). */
@Composable
internal fun SectionRepasLabo(s: SyntheseRepas) {
    Section("Ce que tu manges, d'après tes phrases", TextesRepas.AIDE) {
        val absence = TextesRepas.absence(s)
        if (absence != null) {
            Ligne(absence)
            return@Section
        }
        Ligne(listOfNotNull(TextesRepas.moyenne(s), TextesRepas.repartition(s)).joinToString("\n"))
        TextesRepas.hier(s)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        s.ecartGlobal?.let { Ligne(TextesRepas.ecartGlobal(it)) }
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
    }
}
