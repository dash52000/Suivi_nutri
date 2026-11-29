package io.github.dash52000.suivinutri.ui

import io.github.dash52000.suivinutri.labo.Intervalle
import io.github.dash52000.suivinutri.labo.Niveau
import io.github.dash52000.suivinutri.labo.PointPoids
import kotlin.math.roundToLong
import java.time.format.DateTimeFormatter
import java.util.Locale

// Mise en forme partagée par le labo et le bilan : nombres à la française, vrai signe moins.

internal fun signe(x: Double, decimales: Int, unite: String): String =
    String.format(Locale.FRENCH, "%+,.${decimales}f", x).replace('-', '−') + " " + unite

internal fun nombre(x: Double, decimales: Int): String =
    String.format(Locale.FRENCH, "%,.${decimales}f", x).replace('-', '−')

/** 3 → « 3 », 3,5 → « 3,5 ». */
internal fun nombreCourt(x: Double): String = if (x % 1.0 == 0.0) nombre(x, 0) else nombre(x, 1)

internal fun ic(i: Intervalle, decimales: Int, unite: String): String =
    "IC 95 % : ${signe(i.bas, decimales, unite)} à ${signe(i.haut, decimales, unite)}"

internal fun pourcent(p: Double): String = String.format(Locale.FRENCH, "%.0f %%", p * 100)

/** Niveau de preuve, toujours avec le mot : ○ piste · ◐ probable · ● solide (le symbole seul ne dit rien à un lecteur d'écran). */
internal fun Niveau.avecSymbole(): String = when (this) {
    Niveau.AUCUN -> libelle
    Niveau.PISTE -> "○ $libelle"
    Niveau.PROBABLE -> "◐ $libelle"
    Niveau.SOLIDE -> "● $libelle"
}

internal val formatCourt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)

private fun auDixieme(x: Double): Double = (x * 10).roundToLong() / 10.0 + 0.0 // + 0.0 : pas de « −0,0 »

/**
 * « écart à la tendance +0,8 kg : eau +0,6 kg, reste +0,2 kg ». Le reste est calculé sur les valeurs arrondies,
 * pour que la somme tombe juste. Null sans pesée retenue.
 */
internal fun texteEcartPesee(p: PointPoids): String? {
    val ecart = p.ecart ?: return null
    val e = auDixieme(ecart)
    val base = "écart à la tendance ${signe(e, 1, "kg")}"
    // v1.16 : l'écart est déjà corrigé de la selle ; on dit de combien la pesée brute l'a été.
    val selle = p.selle?.let { s -> " (pesée corrigée de ${signe(auDixieme(-s), 1, "kg")} pour la selle)" } ?: ""
    val eau = p.partEau ?: return "$base$selle (eau non mesurée)"
    val w = auDixieme(eau)
    return "$base$selle : eau ${signe(w, 1, "kg")}, reste ${signe(auDixieme(e - w), 1, "kg")}"
}
