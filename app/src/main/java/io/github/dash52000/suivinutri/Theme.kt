package io.github.dash52000.suivinutri

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * Design v2 : un thème fixe, qui suit seulement le mode clair ou sombre du téléphone (pas les couleurs du fond d'écran :
 * l'appli garde son identité). UNE couleur d'accent, l'ambre ; les autres teintes sont neutres (ardoise et pierre, pour
 * distinguer deux courbes sans rien « juger »). Ni rouge ni vert : même l'erreur reste dans la famille de l'ambre,
 * parce que cette appli montre des informations, jamais un verdict. Police du système, chiffres tabulaires (les
 * colonnes de nombres s'alignent).
 */

private val Ambre = Color(0xFF9A5B00)
private val AmbreClair = Color(0xFFFFB867)

private val Clair = lightColorScheme(
    primary = Ambre,
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDCB8),
    onPrimaryContainer = Color(0xFF2F1700),
    secondary = Color(0xFF4B6272),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDE5EB),
    onSecondaryContainer = Color(0xFF0F1E28),
    tertiary = Color(0xFF6E665C),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE8E1D8),
    onTertiaryContainer = Color(0xFF2A2520),
    error = Color(0xFF7A3E00),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDCB8),
    onErrorContainer = Color(0xFF2F1700),
    background = Color(0xFFFFFBF6),
    onBackground = Color(0xFF1F1B16),
    surface = Color(0xFFFFFBF6),
    onSurface = Color(0xFF1F1B16),
    surfaceVariant = Color(0xFFEFE6DA),
    onSurfaceVariant = Color(0xFF4E453A),
    surfaceTint = Ambre,
    inverseSurface = Color(0xFF353029),
    inverseOnSurface = Color(0xFFF9EFE6),
    inversePrimary = AmbreClair,
    outline = Color(0xFF80756A),
    outlineVariant = Color(0xFFD2C5B6),
    scrim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAF4EC),
    surfaceContainer = Color(0xFFF5EEE5),
    surfaceContainerHigh = Color(0xFFEFE8DE),
    surfaceContainerHighest = Color(0xFFE9E1D6),
)

private val Sombre = darkColorScheme(
    primary = AmbreClair,
    onPrimary = Color(0xFF4A2800),
    primaryContainer = Color(0xFF6B3F00),
    onPrimaryContainer = Color(0xFFFFDCB8),
    secondary = Color(0xFFB2C9D9),
    onSecondary = Color(0xFF1C333F),
    secondaryContainer = Color(0xFF334A58),
    onSecondaryContainer = Color(0xFFCEE5F5),
    tertiary = Color(0xFFCDC4B8),
    onTertiary = Color(0xFF342F27),
    tertiaryContainer = Color(0xFF4B453D),
    onTertiaryContainer = Color(0xFFE8E1D8),
    error = Color(0xFFFFC98A),
    onError = Color(0xFF4A2800),
    errorContainer = Color(0xFF6B3F00),
    onErrorContainer = Color(0xFFFFDCB8),
    background = Color(0xFF17130E),
    onBackground = Color(0xFFEBE1D5),
    surface = Color(0xFF17130E),
    onSurface = Color(0xFFEBE1D5),
    surfaceVariant = Color(0xFF4E453A),
    onSurfaceVariant = Color(0xFFD2C5B6),
    surfaceTint = AmbreClair,
    inverseSurface = Color(0xFFEBE1D5),
    inverseOnSurface = Color(0xFF342F27),
    inversePrimary = Ambre,
    outline = Color(0xFF9B8F82),
    outlineVariant = Color(0xFF4E453A),
    scrim = Color(0xFF000000),
    surfaceContainerLowest = Color(0xFF110D09),
    surfaceContainerLow = Color(0xFF1F1A14),
    surfaceContainer = Color(0xFF231E18),
    surfaceContainerHigh = Color(0xFF2E2822),
    surfaceContainerHighest = Color(0xFF39332C),
)

private const val TABULAIRE = "tnum"

/** Typographie de Material 3 avec des chiffres de même largeur partout où l'on lit des nombres. */
private fun typographie(): Typography {
    val t = Typography()
    return t.copy(
        titleLarge = t.titleLarge.copy(fontFeatureSettings = TABULAIRE),
        titleMedium = t.titleMedium.copy(fontFeatureSettings = TABULAIRE),
        titleSmall = t.titleSmall.copy(fontFeatureSettings = TABULAIRE),
        bodyLarge = t.bodyLarge.copy(fontFeatureSettings = TABULAIRE),
        bodyMedium = t.bodyMedium.copy(fontFeatureSettings = TABULAIRE),
        bodySmall = t.bodySmall.copy(fontFeatureSettings = TABULAIRE),
        labelLarge = t.labelLarge.copy(fontFeatureSettings = TABULAIRE),
        labelMedium = t.labelMedium.copy(fontFeatureSettings = TABULAIRE),
        labelSmall = t.labelSmall.copy(fontFeatureSettings = TABULAIRE),
    )
}

private val Formes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun SuiviNutriTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Sombre else Clair,
        typography = typographie(),
        shapes = Formes,
        content = content,
    )
}
