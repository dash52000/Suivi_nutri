package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.repas.DecisionFacteur
import io.github.dash52000.suivinutri.repas.Extraction
import io.github.dash52000.suivinutri.repas.FacteursQuantite
import io.github.dash52000.suivinutri.repas.LectureRepas
import io.github.dash52000.suivinutri.repas.Moment
import io.github.dash52000.suivinutri.repas.Observation
import io.github.dash52000.suivinutri.repas.Origine
import io.github.dash52000.suivinutri.repas.PhraseRepas
import io.github.dash52000.suivinutri.repas.Quantite
import io.github.dash52000.suivinutri.repas.StockRepas
import io.github.dash52000.suivinutri.repas.TableReelle
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Random

/**
 * Lot 5 A, calibration des quantités : les décisions de Damien sont gardées et relues, un facteur adopté change aussi
 * les repas passés, le modèle voit un facteur trop grand, et sans écart réel il ne propose rien.
 */
class FacteursPortionTest {

    private val table = TableReelle.table
    private val jour = LocalDate.of(2026, 12, 6)
    private val t0 = Instant.parse("2026-12-06T18:00:00Z")
    private lateinit var dossier: File
    private lateinit var stock: StockRepas

    @Before
    fun creer() {
        dossier = Files.createTempDirectory("facteurs-test").toFile()
        stock = StockRepas(File(dossier, "repas.json"))
    }

    @After
    fun nettoyer() {
        dossier.deleteRecursively()
    }

    @Test
    fun sansDecisionLeFichierEtLesFacteursSontCeuxDeDepart() {
        assertFalse(stock.exportJson().contains("facteurs"))
        assertEquals(FacteursQuantite.DEPART, stock.contenu().facteurs())
        assertEquals(0.7, FacteursQuantite.DEPART.petite, 0.0)
        assertEquals(1.4, FacteursQuantite.DEPART.grosse, 0.0)
    }

    @Test
    fun adopterChangeLeFacteurGarderLaisseCeluiEnVigueurEtToutSurvitAuFichier() {
        stock.enregistrerDecision(DecisionFacteur(Quantite.GROSSE, 1.2, jour, true))
        stock.enregistrerDecision(DecisionFacteur(Quantite.PETITE, 0.7, jour.plusDays(1), false))
        stock.enregistrerDecision(DecisionFacteur(Quantite.GROSSE, 1.3, jour.plusDays(40), true))
        val f = stock.contenu().facteurs()
        assertEquals(1.3, f.grosse, 0.0) // la dernière adoption
        assertEquals(0.7, f.petite, 0.0) // « garder » ne change rien
        // Aller-retour par la sauvegarde JSON.
        val autre = StockRepas(File(dossier, "autre.json"))
        autre.importJson(stock.exportJson())
        assertEquals(stock.contenu().decisions, autre.contenu().decisions)
        assertEquals(f, autre.contenu().facteurs())
    }

    @Test
    fun unFacteurAdopteChangeLesKcalDesPhrasesDejaSaisies() {
        val json = """{"aliments":[{"nom":"pâtes","grammes":200,"portion_source":"standard","moment":null,"rab":false}],"boissons":[],""" +
            """"tags":{"lieu":null,"rab":null,"dessert":null,"alcool":null},"confiance":"haute"}"""
        val phrase = PhraseRepas("p1", jour, Moment.SOIR, "des pâtes", Origine.TIREE, false, t0, Quantite.GROSSE)
        val e = Extraction("p1", json, "gemini-3.8-flash", 1, table.version, emptyList(), emptyList(), t0)
        val depart = LectureRepas.lire(phrase, e, table)!!
        val adopte = LectureRepas.lire(phrase, e, table, facteurs = FacteursQuantite(grosse = 1.2))!!
        assertEquals(depart.kcal!! * 1.2 / 1.4, adopte.kcal!!, 1e-6)
        assertEquals(240.0, adopte.aliments.single().grammes, 1e-9)
    }

    // ---------- Le modèle ----------

    private val semaines = 24

    /**
     * Un monde sans biais (π = 1 partout : tout est décrit, rien n'est imputé) où les soirées décrites des semaines paires
     * portent le tap « grosse », dont les kcal sont gonflées de [gonflement].
     */
    private fun monde(gonflement: Double, graine: Long): ResultatBiais {
        val d = GenerateurRepas.generer(Random(graine), Monde(refus = 0.0), semaines, graine * 1000, PlanTirage(uniforme = 1.0))
        val fin = d.depart.plusDays(7L * semaines)
        val repas = d.repas.filter { it.jour < fin }.map { r ->
            val paire = (ChronoUnit.DAYS.between(d.depart, r.jour) / 7) % 2 == 0L
            if (r.moment == Moment.SOIR && r.observation == Observation.DECRIT && paire) r.copy(quantite = Quantite.GROSSE, kcal = r.kcal!! * gonflement) else r
        }
        val obs = Labo.observationsBalance(d.jours.take(GenerateurRepas.AVANT + 7 * semaines + 1), fin)
        val res = BiaisRepas.estimer(repas, obs, fin)
        assertNotNull(res)
        return res!!
    }

    @Test
    fun lesDeuxNouveauxParametresOntLaBonneDeriveeParRapportALaMoyenneDesPesees() {
        // Dérivée analytique de la moyenne des pesées contre différence finie, pour δ petite et δ grosse.
        val res = monde(1.4, 3L)
        val m = res.modele
        val e0 = m.etat(res.theta)
        for (i in listOf(m.iPetite, m.iPetite + 1)) {
            val th = res.theta.copyOf().also { it[i] += 1e-6 }
            val e1 = m.etat(th)
            for (k in e0.mu.indices) assertEquals((e1.mu[k] - e0.mu[k]) / 1e-6, e0.jacMu[k][i], 1e-4)
        }
        // Le paramètre « grosse » pèse bien sur la moyenne (des repas portent le tap) ; « petite » pas du tout.
        assertTrue(e0.jacMu.any { abs(it[m.iPetite + 1]) > 1.0 })
        assertTrue(e0.jacMu.all { it[m.iPetite] == 0.0 })
    }

    @Test
    fun sansEcartReelOnNeProposeRien() {
        val res = monde(1.0, 3L)
        val e = res.facteurQuantite(Quantite.GROSSE)!!
        assertEquals(1.0, e.ratio, 0.1)
        assertTrue(e.nRepas >= FacteursPortion.REPAS_MIN)
        assertTrue(FacteursPortion.proposer(res, FacteursQuantite.DEPART, emptyList(), LocalDate.of(2026, 6, 1)).isEmpty())
    }

    @Test
    fun sansTapPetiteLaMargeResteCelleDeLApriori() {
        val res = monde(1.0, 5L)
        assertEquals(res.modele.nParam, res.covariance.size)
        val e = res.facteurQuantite(Quantite.PETITE)!!
        assertEquals(0, e.nRepas)
        assertEquals(1.0, e.ratio, 0.01)
        assertTrue(e.bas < 0.85 && e.haut > 1.15) // l'a priori sceptique (± 0,1 en log) : large
        assertTrue(e.probabiliteEcart < 0.6)
    }

    // ---------- Les règles de proposition ----------

    private val aujourdhui = LocalDate.of(2026, 6, 1)

    /** Une estimation nette : facteur vrai à 0,857 × celui en vigueur, 10 repas, 95 % de chances d'un écart de plus de 10 %. */
    private fun estimation(ratio: Double = 0.857, probabilite: Double = 0.95, n: Int = 10) =
        EstimationFacteur(ratio, ratio * 0.85, ratio * 1.15, probabilite, n)

    private fun choisir(e: EstimationFacteur, q: Quantite = Quantite.GROSSE, actuel: Double = 1.4, nJours: Int = 80, decisions: List<DecisionFacteur> = emptyList()) =
        FacteursPortion.choisir(q, e, actuel, nJours, decisions, aujourdhui)

    @Test
    fun uneEstimationNetteDonneUneProposition() {
        val p = choisir(estimation())!!
        assertEquals(1.2, p.propose, 1e-9) // 1,4 × 0,857 = 1,2
        assertEquals(1.4, p.actuel, 0.0)
        assertEquals(Niveau.PROBABLE, p.niveau)
        assertEquals(1.4 * 0.857 * 0.85, p.bas, 1e-9)
        val petite = choisir(estimation(ratio = 1.2), Quantite.PETITE, actuel = 0.7)!!
        assertEquals(0.85, petite.propose, 1e-9) // 0,7 × 1,2 = 0,84, arrondi à 0,05
        assertEquals(Niveau.SOLIDE, choisir(estimation(probabilite = 0.98))!!.niveau)
    }

    @Test
    fun lesSeuilsDeLaDecisionDuVingtNeufNovembreTiennent() {
        assertNull(choisir(estimation(probabilite = 0.89))) // en dessous de « probable »
        assertNull(choisir(estimation(n = 7))) // moins de 8 repas
        assertNull(choisir(estimation(), nJours = 41)) // moins de 6 semaines
        assertNull(choisir(estimation(ratio = 1.01))) // l'arrondi retombe sur le facteur en vigueur
        assertNull(choisir(estimation(ratio = 0.3))) // facteur absurde (0,42) : jamais proposé
    }

    @Test
    fun uneReponseDeMoinsDeVingtHuitJoursFaitTaireLaClasseEtSeulementElle() {
        val garde = DecisionFacteur(Quantite.GROSSE, 1.4, aujourdhui.minusDays(27), false)
        assertNull(choisir(estimation(), decisions = listOf(garde)))
        assertNotNull(choisir(estimation(ratio = 1.2), Quantite.PETITE, actuel = 0.7, decisions = listOf(garde)))
        assertNotNull(choisir(estimation(), decisions = listOf(garde.copy(jour = aujourdhui.minusDays(28)))))
    }
}
