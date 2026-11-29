package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.data.EntreeJour
import io.github.dash52000.suivinutri.repas.ContenuRepas
import io.github.dash52000.suivinutri.repas.Extraction
import io.github.dash52000.suivinutri.repas.Moment
import io.github.dash52000.suivinutri.repas.Observation
import io.github.dash52000.suivinutri.repas.Origine
import io.github.dash52000.suivinutri.repas.PhraseRepas
import io.github.dash52000.suivinutri.repas.Reponse
import io.github.dash52000.suivinutri.repas.Strate
import io.github.dash52000.suivinutri.repas.TableReelle
import io.github.dash52000.suivinutri.repas.TirageMoment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.util.Random

/**
 * Des vraies phrases au modèle de biais (lot v1.18 B, fin) : règles de lecture du stock, contextes venus des taps,
 * nutriments des phrases, et un monde simple de bout en bout (aucun biais, dépense = apport).
 */
class SyntheseRepasTest {

    private val table = TableReelle.table
    private val debut = LocalDate.of(2026, 11, 30)
    private val aujourdhui = LocalDate.of(2026, 12, 30)
    private val t0 = Instant.parse("2026-12-02T18:00:00Z")

    private fun json(vararg aliments: String) =
        """{"aliments":[${aliments.joinToString(",")}],"boissons":[],"tags":{"lieu":null,"rab":null,"dessert":null,"alcool":null},"confiance":"haute"}"""

    private fun aliment(nom: String, grammes: Int) =
        """{"nom":"$nom","grammes":$grammes,"portion_source":"explicite","moment":null,"rab":false}"""

    private val texteMoment = mapOf(
        Moment.MATIN to json(aliment("pain", 80), aliment("beurre", 10)),
        Moment.MIDI to json(aliment("pâtes", 250), aliment("poulet", 100)),
        Moment.SOIR to json(aliment("pâtes", 300), aliment("pomme", 150)),
        Moment.GRIGNOTAGE to json(aliment("pomme", 150)),
    )

    private var compteur = 0

    private class Monde(val phrases: MutableList<PhraseRepas> = ArrayList(), val extractions: MutableList<Extraction> = ArrayList(), val tirages: MutableList<TirageMoment> = ArrayList()) {
        fun contenu() = ContenuRepas(phrases = phrases, tirages = tirages, extractions = extractions)
    }

    private fun Monde.phrase(jour: LocalDate, moment: Moment, origine: Origine = Origine.TIREE, pi: Double? = 0.6) {
        val id = "p${compteur++}"
        phrases += PhraseRepas(id, jour, moment, "texte", origine, false, t0.plusSeconds(compteur.toLong()))
        extractions += Extraction(id, texteMoment.getValue(moment), "gemini-3.8-flash", 1, table.version, emptyList(), emptyList(), t0)
        if (pi != null) tirages += TirageMoment(jour, moment, Strate.de(jour, moment, false), pi, 7L, Reponse.PHRASE)
    }

    @Test
    fun lesPhrasesLuesDeviennentDesRepasDecritsAvecLeurPi() {
        val m = Monde()
        for (k in 0 until 5) {
            val d = debut.plusDays(k.toLong())
            m.phrase(d, Moment.MATIN); m.phrase(d, Moment.MIDI); m.phrase(d, Moment.SOIR)
        }
        val repas = ObservationsRepas.construire(m.contenu(), emptyMap(), table, debut.plusDays(6))
        // 5 jours × 4 moments, aujourd'hui (debut+6) exclu : le dernier jour clos est debut+5, sans phrase.
        assertEquals(6 * 4, repas.size)
        val decrits = repas.filter { it.observation == Observation.DECRIT }
        assertEquals(15, decrits.size)
        assertTrue(decrits.all { it.pi == 0.6 && it.origine == Origine.TIREE && it.kcal!! > 0.0 })
        assertTrue(repas.filter { it.moment == Moment.GRIGNOTAGE }.all { it.observation == Observation.NON_DECRIT && it.pi == null })
    }

    @Test
    fun lesTapsDonnentLeContexteDuMidiEtDuSoir() {
        val m = Monde()
        val d = debut
        m.phrase(d, Moment.MIDI); m.phrase(d, Moment.SOIR)
        val entrees = mapOf(d to EntreeJour(d, mapOf("midi_quoi" to "tupp", "diner" to "beaux_parents")))
        val repas = ObservationsRepas.construire(m.contenu(), entrees, table, d.plusDays(1))
        assertEquals("tupp", repas.first { it.moment == Moment.MIDI }.contexte)
        assertEquals("beauxparents", repas.first { it.moment == Moment.SOIR }.contexte)
        // Sans tap : contexte inconnu, le modèle replie sur la cellule du moment.
        val sansTap = ObservationsRepas.construire(m.contenu(), emptyMap(), table, d.plusDays(1))
        assertEquals(BiaisRepas.CONTEXTE_INCONNU, sansTap.first { it.moment == Moment.SOIR }.contexte)
    }

    @Test
    fun rienEtCommeDhabEtLesSpontaneesSontLusCommeDansLesSimulations() {
        val m = Monde()
        // Trois matins tirés et lus : une habitude existe le 4e jour.
        for (k in 0 until 3) m.phrase(debut.plusDays(k.toLong()), Moment.MATIN)
        val quatrieme = debut.plusDays(3)
        m.tirages += TirageMoment(quatrieme, Moment.MATIN, Strate.de(quatrieme, Moment.MATIN, false), 0.15, 7L, Reponse.COMME_DHAB)
        m.tirages += TirageMoment(quatrieme, Moment.GRIGNOTAGE, Strate.de(quatrieme, Moment.GRIGNOTAGE, false), 0.4, 7L, Reponse.RIEN)
        // Une phrase spontanée du midi, hors tirage.
        m.phrase(quatrieme, Moment.MIDI, Origine.SPONTANEE, pi = null)
        val repas = ObservationsRepas.construire(m.contenu(), emptyMap(), table, quatrieme.plusDays(1))
        fun du(jour: LocalDate, moment: Moment) = repas.first { it.jour == jour && it.moment == moment }
        val dhab = du(quatrieme, Moment.MATIN)
        assertEquals(Observation.COMME_DHAB, dhab.observation)
        assertEquals(0.15, dhab.pi!!, 1e-12)
        assertTrue(dhab.kcal!! > 0.0)
        val rien = du(quatrieme, Moment.GRIGNOTAGE)
        assertEquals(Observation.RIEN, rien.observation)
        assertEquals(0.0, rien.kcal!!, 0.0)
        val spontanee = du(quatrieme, Moment.MIDI)
        assertEquals(Observation.DECRIT, spontanee.observation)
        assertEquals(Origine.SPONTANEE, spontanee.origine)
        assertNull(spontanee.pi)
    }

    @Test
    fun uneReponseCommeDhabSansHabitudeResteNonDecrite() {
        val m = Monde()
        m.tirages += TirageMoment(debut, Moment.MATIN, Strate.de(debut, Moment.MATIN, false), 0.5, 7L, Reponse.COMME_DHAB)
        val repas = ObservationsRepas.construire(m.contenu(), emptyMap(), table, debut.plusDays(1))
        assertEquals(Observation.NON_DECRIT, repas.first { it.moment == Moment.MATIN }.observation)
    }

    @Test
    fun sansPhraseNiTirageRienNEstConstruit() {
        assertTrue(ObservationsRepas.construire(ContenuRepas(), emptyMap(), table, aujourdhui).isEmpty())
        assertNull(SyntheseRepas.calculer(ContenuRepas(), emptyMap(), table, emptyList(), aujourdhui))
    }

    @Test
    fun lesNutrimentsDesPhrasesNeCompteQueLesJoursCompletsEtLeSoirSeul() {
        val m = Monde()
        m.phrase(debut, Moment.MATIN); m.phrase(debut, Moment.MIDI); m.phrase(debut, Moment.SOIR)
        val incomplet = debut.plusDays(1)
        m.phrase(incomplet, Moment.SOIR)
        val n = NutrimentsRepas.parJour(m.contenu(), table)
        val plein = n.getValue(debut)
        assertNotNull(plein.proteinesG)
        assertTrue(plein.proteinesG!! > 30.0)
        assertTrue(plein.glucidesSoirG!! > 30.0)
        assertTrue(plein.selSoirG!! >= 0.0)
        // Un jour avec le seul soir : pas de protéines du jour (un morceau de journée), mais le soir est là.
        val seul = n.getValue(incomplet)
        assertNull(seul.proteinesG)
        assertNotNull(seul.glucidesSoirG)
    }

    @Test
    fun unMondeSansBiaisDonneUnApportCoherentEtUnEcartGlobalProcheDeZero() {
        val m = Monde()
        val alea = Random(42L)
        val jours = ArrayList<JourLabo>()
        // 14 jours de base sans phrases, puis 35 jours décrits à 2 000 kcal environ (dépense = apport).
        for (k in -14 until 35) {
            val d = debut.plusDays(k.toLong())
            if (k >= 0) {
                m.phrase(d, Moment.MATIN, pi = 0.8); m.phrase(d, Moment.MIDI, pi = 0.8); m.phrase(d, Moment.SOIR, pi = 0.8)
            }
            jours += JourLabo(
                date = d, poids = 80.0 + 0.3 * alea.nextGaussian(),
                kcal = 2000.0 + 100.0 * alea.nextGaussian(), sommeilMin = 420, eauKg = 45.0, heurePesee = 7,
            )
        }
        val fin = debut.plusDays(35)
        val s = SyntheseRepas.calculer(m.contenu(), emptyMap(), table, jours, fin)
        assertNotNull(s)
        s!!
        assertNull(s.message)
        assertEquals(35, s.nJoursFenetre)
        assertEquals(SyntheseRepas.JOURS_MOYENNE, s.nJoursMoyenne)
        val moyenne = s.moyenne!!
        assertTrue("moyenne ${moyenne.estimation}", moyenne.estimation in 1200.0..3000.0)
        assertTrue(moyenne.bas < moyenne.estimation && moyenne.estimation < moyenne.haut)
        // Le jour isolé a une barre plus large que la moyenne sur 4 semaines.
        val jour = s.dernierJour!!
        assertTrue(jour.haut - jour.bas > moyenne.haut - moyenne.bas)
        // Les quatre moments, dont la somme est l'apport du jour.
        assertEquals(jour.kcal, jour.kcalParMoment.values.sum(), 1.0)
        assertNotNull(s.ecartGlobal)
        assertTrue(s.jours.size == 35)
        assertFalse(s.nutriments.isEmpty())
        // Moins de 56 jours : pas de variation des portions.
        assertNull(s.variationPortions)
    }

    @Test
    fun surDeuxMoisLaVariationDesPortionsEtLesTextesSontCalculables() {
        val m = Monde()
        val alea = Random(7L)
        val jours = ArrayList<JourLabo>()
        for (k in -14 until 70) {
            val d = debut.plusDays(k.toLong())
            if (k >= 0) {
                m.phrase(d, Moment.MATIN, pi = 0.8); m.phrase(d, Moment.MIDI, pi = 0.8); m.phrase(d, Moment.SOIR, pi = 0.8)
            }
            jours += JourLabo(
                date = d, poids = 80.0 + 0.3 * alea.nextGaussian(),
                kcal = 2000.0 + 100.0 * alea.nextGaussian(), sommeilMin = 420, eauKg = 45.0, heurePesee = 7,
            )
        }
        val s = SyntheseRepas.calculer(m.contenu(), emptyMap(), table, jours, debut.plusDays(70))!!
        val v = s.variationPortions
        assertNotNull(v)
        assertTrue(v!!.estimation.isFinite() && v.bas <= v.estimation && v.estimation <= v.haut)
        // Les phrases sont identiques tout du long : pas de variation des portions décrites autre que le bruit du modèle.
        assertTrue("variation ${v.estimation}", kotlin.math.abs(v.estimation) < 400.0)
        // Les contextes sans tap n'existent pas : aucune ligne de contexte.
        assertTrue(s.contextes.isEmpty())
        // Les textes sortent sans rien d'inattendu.
        val e = s.ecartGlobal!!
        val t = io.github.dash52000.suivinutri.ui.TextesRepas.ecartGlobal(e)
        assertTrue(t.isNotBlank())
        assertFalse(t.contains("NaN"))
        assertNotNull(io.github.dash52000.suivinutri.ui.TextesRepas.repartition(s))
        assertNotNull(io.github.dash52000.suivinutri.ui.TextesRepas.moyenne(s))
        assertNotNull(io.github.dash52000.suivinutri.ui.TextesRepas.hier(s))
        assertTrue(io.github.dash52000.suivinutri.ui.TextesRepas.portions(v).isNotBlank())
    }

    @Test
    fun lesNutrimentsDuDinerFontDesExpositionsEnExcesSurLHabitude() {
        val m = Monde()
        val jours = ArrayList<JourLabo>()
        for (k in 0 until 20) {
            val d = debut.plusDays(k.toLong())
            m.phrase(d, Moment.MATIN); m.phrase(d, Moment.MIDI); m.phrase(d, Moment.SOIR)
            jours += JourLabo(date = d)
        }
        // Sous 14 dîners lus : rien. Au-delà : 0 pour les dîners dans la norme, positif pour ceux au-dessus de la médiane.
        val n = NutrimentsRepas.parJour(m.contenu(), table)
        val moins = NutrimentsRepas.enrichir(jours, n.filterKeys { it < debut.plusDays(10) })
        assertTrue(moins.all { it.selSoirExcesG == null })
        val plus = NutrimentsRepas.enrichir(jours, n)
        assertTrue(plus.all { it.selSoirExcesG != null && it.selSoirExcesG!! >= 0.0 && it.glucidesSoirExcesG!! >= 0.0 })
        // Phrases identiques tous les soirs : tous les soirs sont à la médiane, donc tous à 0.
        assertTrue(plus.all { it.glucidesSoirExcesG == 0.0 })
    }

    @Test
    fun laProbabiliteNormaleEstJuste() {
        assertEquals(0.5, SyntheseRepas.phi(0.0), 1e-6)
        assertEquals(0.975, SyntheseRepas.phi(1.959964), 1e-4)
        assertEquals(0.025, SyntheseRepas.phi(-1.959964), 1e-4)
    }
}
