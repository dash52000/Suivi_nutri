package io.github.dash52000.suivinutri.llm

import android.content.Context

/**
 * « IA coupée » (v1.20) : l'interrupteur de Réglages. Coupée, plus aucun texte ne part (ni lecture d'une phrase, ni reprise
 * des phrases en attente, ni test des modèles) ; les phrases restent enregistrées et sont lues à la réactivation. Actif par
 * défaut. Réglage de ce téléphone : ni dans la sauvegarde, ni dans l'export (comme les clés).
 */
object ReglageIa {

    private const val FICHIER = "llm"
    private const val CLE = "ia_active"

    fun actif(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(FICHIER, Context.MODE_PRIVATE).getBoolean(CLE, true)

    fun regler(context: Context, actif: Boolean) {
        context.applicationContext.getSharedPreferences(FICHIER, Context.MODE_PRIVATE).edit().putBoolean(CLE, actif).apply()
    }
}
