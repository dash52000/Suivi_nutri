package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.data.EntreeJour
import io.github.dash52000.suivinutri.repas.ContenuRepas
import io.github.dash52000.suivinutri.repas.HabitudeMatin
import io.github.dash52000.suivinutri.repas.LectureRepas
import io.github.dash52000.suivinutri.repas.Marges
import io.github.dash52000.suivinutri.repas.Moment
import io.github.dash52000.suivinutri.repas.Observation
import io.github.dash52000.suivinutri.repas.Origine
import io.github.dash52000.suivinutri.repas.PhraseMatin
import io.github.dash52000.suivinutri.repas.PhraseRepas
import io.github.dash52000.suivinutri.repas.Quantite
import io.github.dash52000.suivinutri.repas.RepasObserve
import io.github.dash52000.suivinutri.repas.Reponse
import io.github.dash52000.suivinutri.repas.TableCiqual
import java.time.LocalDate

/*
 * Lot v1.18 B, fin : des vraies phrases (repas.json) aux `RepasObserve` du modèle de biais. Jusqu'ici seul le générateur
 * des simulations les produisait. Aucune dépendance Android.
 *
 * Règles (mêmes que le générateur des simulations 1 à 11, qui a validé le modèle) :
 *  - fenêtre : du premier jour avec une phrase ou un tirage à hier (aujourd'hui n'est pas clos) ;
 *  - un moment porte une phrase lue (kcal > 0)  → DÉCRIT (plusieurs phrases du grignotage : kcal sommés) ;
 *    tap « Rien »                                → RIEN (zéro observé) ;
 *    tap « Comme d'hab » (matin)                 → COMME_DHAB, avec l'habitude apprise avant ce jour ;
 *    tout le reste (pas demandé, refus, ignoré, moment encore ouvert, phrase pas lue ou sans aliment reconnu) → NON_DÉCRIT ;
 *  - π = celle du tirage enregistré ; une phrase spontanée n'a pas de π (hors tirage) ;
 *  - contexte du midi = tap « Mangé quoi ? » (tupp, préparé, acheté), du soir = tap « Dîner où ? » ; sans tap, contexte
 *    inconnu (le modèle replie sur la cellule du moment) ;
 *  - marge des phrases spontanées : deux passes, la seconde avec l'écart spontanée / tirée détecté et le nombre de phrases
 *    comparables de la première.
 */
object ObservationsRepas {

    fun contexte(moment: Moment, reponses: Map<String, String>?): String = when (moment) {
        Moment.MATIN -> "matin"
        Moment.GRIGNOTAGE -> "grignotage"
        Moment.MIDI -> when (reponses?.get("midi_quoi")) {
            "tupp" -> "tupp"
            "prepare" -> "prepare"
            "achete" -> "achete"
            else -> BiaisRepas.CONTEXTE_INCONNU
        }
        Moment.SOIR -> when (reponses?.get("diner")) {
            "beaux_parents" -> "beauxparents"
            "maison" -> "maison"
            "ailleurs" -> "ailleurs"
            else -> BiaisRepas.CONTEXTE_INCONNU
        }
    }

    /** Libellé lisible d'une étiquette du modèle (« soir:beauxparents »). */
    fun libelleEtiquette(etiquette: String): String = when (etiquette) {
        "midi:tupp" -> "Midi, tupp"
        "midi:prepare" -> "Midi, plat préparé"
        "midi:achete" -> "Midi, acheté ou resto"
        "soir:beauxparents" -> "Soir chez les beaux-parents"
        "soir:maison" -> "Soir à la maison"
        "soir:ailleurs" -> "Soir ailleurs"
        else -> etiquette.replace(':', ' ')
    }

    fun construire(
        contenu: ContenuRepas,
        entrees: Map<LocalDate, EntreeJour>,
        table: TableCiqual,
        aujourdHui: LocalDate,
    ): List<RepasObserve> {
        val derniere = aujourdHui.minusDays(1)
        val premier = (contenu.phrases.map { it.jour } + contenu.tirages.map { it.jour })
            .filter { !it.isAfter(derniere) }.minOrNull() ?: return emptyList()

        val extraction = contenu.extractions.groupBy { it.phraseId }.mapValues { (_, l) -> l.maxBy { it.horodatage } }
        val phrasesDe = contenu.phrases.groupBy { it.jour to it.moment }
        val tirageDe = contenu.tirages.associateBy { it.jour to it.moment }

        val facteurs = contenu.facteurs()
        fun lire(p: PhraseRepas, comparables: Int, ecart: Boolean) =
            extraction[p.id]?.let { LectureRepas.lire(p, it, table, comparables, ecart, facteurs) }

        // Petit-déj habituel : les phrases du matin tirées et lues, jour après jour (l'habitude d'un jour ne voit que le passé).
        val phrasesMatin = contenu.phrases.filter { it.moment == Moment.MATIN && it.origine == Origine.TIREE }.mapNotNull { p ->
            val lu = lire(p, 0, false) ?: return@mapNotNull null
            val t = tirageDe[p.jour to Moment.MATIN] ?: return@mapNotNull null
            PhraseMatin(p.jour, lu.kcal ?: return@mapNotNull null, lu.sigma ?: return@mapNotNull null, t.pi, p.origine)
        }
        val habitudes = HashMap<LocalDate, HabitudeMatin?>()
        fun habitude(jour: LocalDate) = habitudes.getOrPut(jour) { HabitudeMatin.apprendre(phrasesMatin.filter { it.jour.isBefore(jour) }, jour) }

        fun passe(ecart: Boolean, comparables: Map<Pair<Moment, String>, Int>): List<RepasObserve> {
            val resultat = ArrayList<RepasObserve>()
            var jour = premier
            while (!jour.isAfter(derniere)) {
                val reponses = entrees[jour]?.reponses
                for (moment in Moment.entries) {
                    val ctx = contexte(moment, reponses)
                    val t = tirageDe[jour to moment]
                    val pi = t?.pi
                    val lues = phrasesDe[jour to moment].orEmpty().sortedBy { it.horodatage }.mapNotNull { p ->
                        lire(p, comparables[moment to ctx] ?: 0, ecart)?.takeIf { (it.kcal ?: 0.0) > 0.0 && it.sigma != null }?.let { p to it }
                    }
                    resultat += when {
                        lues.isNotEmpty() -> {
                            val kcal = lues.sumOf { it.second.kcal!! }
                            val sigma = Marges.sigmaRepas(lues.map { it.second.kcal!! to it.second.sigma!! })
                            val origine = when {
                                lues.any { it.first.origine == Origine.CHARGEE } -> Origine.CHARGEE
                                lues.any { it.first.origine == Origine.TIREE } -> Origine.TIREE
                                else -> Origine.SPONTANEE
                            }
                            // Lot 5 A : le tap petite / grosse qui a réellement changé les grammes ; deux taps contraires s'annulent.
                            val quantite = lues.filter { (p, lu) -> lu.ligneStandard && (p.quantite == Quantite.PETITE || p.quantite == Quantite.GROSSE) }
                                .map { it.first.quantite }.distinct().singleOrNull()
                            RepasObserve.decrit(jour, moment, ctx, kcal, sigma, origine, if (origine == Origine.SPONTANEE) null else pi, quantite)
                        }
                        t?.reponse == Reponse.RIEN && pi != null -> RepasObserve.rien(jour, moment, ctx, pi)
                        t?.reponse == Reponse.COMME_DHAB && pi != null && moment == Moment.MATIN ->
                            habitude(jour)?.let { RepasObserve.commeDhab(jour, moment, ctx, it.kcal, it.sigma, pi) }
                                ?: RepasObserve.nonDecrit(jour, moment, ctx, pi)
                        else -> RepasObserve.nonDecrit(jour, moment, ctx, pi)
                    }
                }
                jour = jour.plusDays(1)
            }
            return resultat
        }

        val premiere = passe(false, emptyMap())
        val ecart = EcartSpontanees.estimer(premiere)?.detecte == true
        val comparables = premiere.filter { it.observation == Observation.DECRIT && it.origine != Origine.SPONTANEE }
            .groupingBy { it.moment to it.contexte }.eachCount()
        return passe(ecart, comparables)
    }
}
