package io.github.dash52000.suivinutri.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/*
 * Design v2 : une tuile = un chiffre, sa fourchette, une mini-courbe, et un tap qui déplie ce que le chiffre veut dire.
 * Une seule couleur (l'accent) ; aucune couleur de verdict.
 */

/** Tuile cliquable : titre, valeur, fourchette, mini-courbe ([courbe] : une valeur par pas de temps, null = trou). */
@Composable
internal fun Tuile(
    titre: String,
    valeur: String,
    fourchette: String,
    courbe: List<Double?>,
    explication: String,
    modifier: Modifier = Modifier,
) {
    var ouverte by rememberSaveable(titre) { mutableStateOf(false) }
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            Modifier
                .clickable { ouverte = !ouverte }
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(titre, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valeur, style = MaterialTheme.typography.titleMedium)
            if (fourchette.isNotEmpty()) {
                Text(fourchette, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            MiniCourbe(courbe, Modifier.fillMaxWidth().height(28.dp))
            if (ouverte) {
                Text(explication, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Courbe sans axes ni chiffres : seulement la forme, ramenée à son propre minimum et maximum. Sans deux points, un
 * trait pointillé (« rien à montrer encore »). Le dernier point est marqué.
 */
@Composable
internal fun MiniCourbe(valeurs: List<Double?>, modifier: Modifier = Modifier) {
    val trait = MaterialTheme.colorScheme.primary
    val repos = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val marge = 3.dp.toPx()
        val points = valeurs.mapIndexedNotNull { i, v -> if (v == null || !v.isFinite()) null else i to v }
        if (points.size < 2) {
            drawLine(
                repos,
                Offset(0f, size.height / 2),
                Offset(size.width, size.height / 2),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx())),
            )
            return@Canvas
        }
        val mini = points.minOf { it.second }
        val maxi = points.maxOf { it.second }
        val etendue = if (maxi - mini < 1e-9) 1.0 else maxi - mini
        val pas = valeurs.size - 1
        fun x(i: Int): Float = marge + (size.width - 2 * marge) * i / pas
        fun y(v: Double): Float = marge + (size.height - 2 * marge) * (1f - ((v - mini) / etendue).toFloat())
        val chemin = Path()
        var precedent = -2
        for ((i, v) in points) {
            if (i == precedent + 1) chemin.lineTo(x(i), y(v)) else chemin.moveTo(x(i), y(v))
            precedent = i
        }
        drawPath(chemin, trait, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        val (dernierI, dernierV) = points.last()
        drawCircle(trait, radius = 3.dp.toPx(), center = Offset(x(dernierI), y(dernierV)))
    }
}
