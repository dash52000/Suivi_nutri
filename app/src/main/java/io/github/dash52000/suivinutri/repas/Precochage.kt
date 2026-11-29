package io.github.dash52000.suivinutri.repas

import io.github.dash52000.suivinutri.llm.TagsLus
import java.text.Normalizer

/*
 * Pré-cochage des taps (v1.18 B) : ce que la phrase dit déjà (« chez mes beaux-parents », « j'ai repris des pâtes », « deux
 * bières ») est proposé comme réponse aux questions du soir, que Damien valide d'un tap ou corrige d'un autre.
 *
 * Règles :
 *  - une suggestion n'est jamais enregistrée tant qu'elle n'est pas tapée : sans tap, la question reste « sans réponse » et
 *    ne compte pas (aucune donnée n'est inventée, aucune relance) ;
 *  - une question déjà répondue n'a plus de suggestion ;
 *  - on ne suggère que ce que la phrase dit : « un peu » pour le rab ou « petite part » pour le dessert restent au tap ;
 *  - les phrases viennent du moment concerné (le dîner pour le dîner, le déjeuner pour le lieu du midi) ; l'alcool vaut
 *    pour la journée entière.
 */
object Precochage {

    /** Texte du lieu sans accents ni tirets, en minuscules. */
    private fun normaliser(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().replace('-', ' ').replace('\'', ' ').trim()

    /** Code de la réponse « Dîner où ? » pour un lieu dit par la phrase ; null si le lieu n'est pas dit. */
    fun lieuDiner(lieu: String?): String? {
        val l = normaliser(lieu ?: return null)
        if (l.isEmpty()) return null
        return when {
            "beaux parents" in l || "belle famille" in l || "beau pere" in l || "belle mere" in l -> "beaux_parents"
            l == "maison" || "a la maison" in l || "chez nous" in l || "domicile" in l -> "maison"
            else -> "ailleurs"
        }
    }

    /** Code de la réponse « Déjeuner où ? » ; null si le lieu n'est pas dit. */
    fun lieuMidi(lieu: String?): String? {
        val l = normaliser(lieu ?: return null)
        if (l.isEmpty()) return null
        return when {
            l == "maison" || "a la maison" in l || "chez moi" in l || "chez nous" in l || "domicile" in l -> "maison"
            "boulot" in l || "bureau" in l || "travail" in l || "cantine" in l -> "boulot"
            else -> "exterieur"
        }
    }

    /**
     * [tags] : ce que les phrases lues du jour disent, avec leur moment (plusieurs grignotages possibles). [reponses] : réponses déjà données (id → code).
     * Renvoie id de question → code suggéré, pour les seules questions sans réponse.
     */
    fun suggerer(tags: List<Pair<Moment, TagsLus>>, reponses: Map<String, String>): Map<String, String> {
        val suggestions = LinkedHashMap<String, String>()
        val soir = tags.lastOrNull { it.first == Moment.SOIR }?.second
        val midi = tags.lastOrNull { it.first == Moment.MIDI }?.second

        lieuDiner(soir?.lieu)?.let { suggestions["diner"] = it }
        lieuMidi(midi?.lieu)?.let { suggestions["midi_lieu"] = it }
        soir?.rab?.let { suggestions["resservi"] = if (it) "oui" else "non" }
        // Un dessert dit sans taille : part normale ; « un peu » et « petite part » restent un choix de Damien.
        soir?.dessert?.let { suggestions["dessert"] = if (it) "normale" else "non" }

        // Alcool, pour la journée : un « oui » d'une phrase suffit ; « aucun » seulement si une phrase le dit et qu'aucune ne dit oui.
        val alcool = tags.mapNotNull { it.second.alcool }
        if (alcool.any { it }) suggestions["alcool"] = "oui" else if (alcool.isNotEmpty()) suggestions["alcool"] = "aucun"

        return suggestions.filterKeys { it !in reponses }
    }
}
