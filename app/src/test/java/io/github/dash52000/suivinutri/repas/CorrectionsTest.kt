package io.github.dash52000.suivinutri.repas

import io.github.dash52000.suivinutri.data.Condition
import io.github.dash52000.suivinutri.data.Questionnaire
import io.github.dash52000.suivinutri.labo.ColonnesRepas
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate

/** v1.20 : relecture après coup des aliments (− / = / +, ± 15 %), lecture brute conservée, exportée ; question du dimanche. */
class CorrectionsTest {

    private val table = TableReelle.table
    private val jour = LocalDate.of(2026, 12, 6) // un dimanche
    private val t0 = Instant.parse("2026-12-06T18:00:00Z")
    private lateinit var dossier: File
    private lateinit var stock: StockRepas

    private val json =
        """{"aliments":[{"nom":"pâtes","grammes":200,"portion_source":"explicite","moment":null,"rab":false},""" +
            """{"nom":"pomme","grammes":150,"portion_source":"explicite","moment":null,"rab":false}],"boissons":[],""" +
            """"tags":{"lieu":null,"rab":null,"dessert":null,"alcool":null},"confiance":"haute"}"""

    @Before
    fun creer() {
        dossier = Files.createTempDirectory("corr-test").toFile()
        stock = StockRepas(File(dossier, "repas.json"))
        stock.ajouterPhrase(PhraseRepas("p1", jour, Moment.SOIR, "pâtes et une pomme", Origine.SPONTANEE, false, t0))
        stock.enregistrerExtraction(Extraction("p1", json, "gemini-3.8-flash", 1, table.version, emptyList(), emptyList(), t0))
    }

    @After
    fun nettoyer() {
        dossier.deleteRecursively()
    }

    private fun lu(corrections: Boolean = true): RepasLu {
        val c = stock.contenu()
        val p = c.phrases.single()
        return LectureRepas.lire(if (corrections) p else p.copy(corrections = emptyMap()), c.extractions.single(), table)!!
    }

    @Test
    fun uneCorrectionChangeLesGrammesDeCetAlimentSeulementEtLesKcalSuivent() {
        val brut = lu()
        assertFalse(brut.corrigee)
        stock.definirCorrection("p1", "Pâtes ", 1)
        val plus = lu()
        assertTrue(plus.corrigee)
        val pates = plus.aliments.first { it.nom == "pâtes" }
        val pommeBrute = brut.aliments.first { it.nom == "pomme" }
        assertEquals(230.0, pates.grammes, 1e-9)
        assertEquals(pommeBrute.grammes, plus.aliments.first { it.nom == "pomme" }.grammes, 1e-9)
        assertTrue(plus.kcal!! > brut.kcal!!)
        stock.definirCorrection("p1", "pâtes", -1)
        assertEquals(170.0, lu().aliments.first { it.nom == "pâtes" }.grammes, 1e-9)
        // « = » retire la correction : retour à la lecture brute.
        stock.definirCorrection("p1", "pâtes", 0)
        assertEquals(brut.kcal!!, lu().kcal!!, 1e-9)
        assertFalse(lu().corrigee)
    }

    @Test
    fun laLectureBruteResteDansLeFichierEtLaCorrectionSeRelitEtSeSauvegarde() {
        stock.definirCorrection("p1", "pomme", -1)
        val relu = StockRepas(File(dossier, "repas.json")).contenu()
        assertEquals(mapOf("pomme" to -1), relu.phrases.single().corrections)
        assertEquals(json, relu.extractions.single().jsonBrut)
        // Sortie déterministe, et sans correction le fichier est celui d'avant la v1.20 (pas de clé en plus).
        assertEquals(stock.exportJson(), StockRepas(File(dossier, "repas.json")).exportJson())
        stock.definirCorrection("p1", "pomme", 0)
        assertFalse(stock.exportJson().contains("corrections"))
        assertFalse(stock.definirCorrection("inconnue", "pomme", 1))
    }

    @Test
    fun retaperLaMemeValeurEfface() {
        assertEquals(1, Corrections.suivante(0, 1))
        assertEquals(0, Corrections.suivante(1, 1))
        assertEquals(-1, Corrections.suivante(1, -1))
        assertEquals(0, Corrections.suivante(-1, 0))
        assertEquals(1.15, Corrections.facteur(1), 1e-12)
        assertEquals(0.85, Corrections.facteur(-1), 1e-12)
    }

    @Test
    fun lExportGardeLesKcalBrutesEtCompteLesPhrasesCorrigees() {
        stock.definirCorrection("p1", "pâtes", 1)
        val c = stock.contenu()
        val colonnes = ColonnesRepas.construire(c, emptyMap(), table, jour.plusDays(2), null)!!
        val cellules = colonnes.cellules(jour)
        val entete = ColonnesRepas.ENTETE
        assertEquals(entete.size, cellules.size)
        assertEquals("1", cellules[entete.indexOf("phrases_corrigees_n")])
        val brutes = cellules[entete.indexOf("kcal_phrases_brutes")].toDouble()
        val corrigees = cellules[entete.indexOf("kcal_phrase_soir")].toDouble()
        assertEquals(Math.round(lu(corrections = false).kcal!!).toDouble(), brutes, 0.5)
        assertTrue("brutes $brutes < corrigées $corrigees", brutes < corrigees)
    }

    @Test
    fun laQuestionDuDimancheNExisteQueLeDimanche() {
        val q = Questionnaire.questions.single { it.id == Questionnaire.ID_SEMAINE_REPRESENTATIVE }
        assertEquals(Condition.DIMANCHE, q.condition)
        assertEquals(listOf("normale", "hors_norme", "pas_sur"), q.options.map { it.code })
        assertEquals(1, Questionnaire.questions.count { it.id == Questionnaire.ID_SEMAINE_REPRESENTATIVE })
    }
}
