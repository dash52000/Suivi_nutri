package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.repas.ContenuRepas
import io.github.dash52000.suivinutri.repas.Extraction
import io.github.dash52000.suivinutri.repas.Moment
import io.github.dash52000.suivinutri.repas.Origine
import io.github.dash52000.suivinutri.repas.PhraseRepas
import io.github.dash52000.suivinutri.repas.TableReelle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** Colonnes des phrases dans la table pour R : absentes sans phrase (table de la v1.17 à l'identique), alignées avec l'en-tête sinon. */
class ColonnesRepasTest {

    private val table = TableReelle.table
    private val jour = LocalDate.of(2026, 12, 1)
    private val t0 = Instant.parse("2026-12-01T18:00:00Z")

    private fun contenu(): ContenuRepas {
        val json = """{"aliments":[{"nom":"pâtes","grammes":300,"portion_source":"explicite","moment":null,"rab":false}],"boissons":[],"tags":{"lieu":null,"rab":null,"dessert":null,"alcool":null},"confiance":"haute"}"""
        val p = PhraseRepas("p1", jour, Moment.SOIR, "pâtes", Origine.SPONTANEE, false, t0)
        return ContenuRepas(phrases = listOf(p), extractions = listOf(Extraction("p1", json, "gemini-3.8-flash", 1, table.version, emptyList(), emptyList(), t0)))
    }

    private fun jourLabo(d: LocalDate) = JourLabo(date = d, poids = 80.0, kcal = 2200.0, sommeilMin = 420)

    @Test
    fun sansPhraseAucuneColonneNiCelluleEnPlus() {
        assertNull(ColonnesRepas.construire(ContenuRepas(), emptyMap(), table, jour.plusDays(2), null))
        val jours = listOf(jourLabo(jour), jourLabo(jour.plusDays(1)))
        val sans = TableAnalyse.csv(jours, jour.plusDays(1), emptyList())
        val explicite = TableAnalyse.csv(jours, jour.plusDays(1), emptyList(), null, null)
        assertEquals(sans, explicite)
        assertTrue(!sans.lines().first().contains("kcal_phrase_soir"))
    }

    @Test
    fun avecPhrasesLesColonnesSuiventLEnteteEtLaLigneDuJourPorteLesKcalDuSoir() {
        val c = ColonnesRepas.construire(contenu(), emptyMap(), table, jour.plusDays(2), null)
        assertNotNull(c)
        assertEquals(ColonnesRepas.ENTETE.size, c!!.cellules(jour).size)
        val jours = listOf(jourLabo(jour), jourLabo(jour.plusDays(1)))
        val csv = TableAnalyse.csv(jours, jour.plusDays(1), emptyList(), null, c)
        val lignes = csv.trim().lines()
        val entete = lignes.first().split(",")
        assertTrue("kcal_phrase_soir" in entete && "apport_kcal" in entete && "sel_soir_g" in entete)
        // Toutes les lignes ont autant de cellules que l'en-tête.
        assertTrue(lignes.drop(1).all { it.split(",").size == entete.size })
        val ligne = lignes[1].split(",")
        assertTrue(ligne[entete.indexOf("kcal_phrase_soir")].toDouble() > 300.0)
        assertEquals("decrit", ligne[entete.indexOf("obs_soir")])
        assertEquals("spontanee", ligne[entete.indexOf("origine_soir")])
        // Pas de modèle : l'apport reste NA ; le midi, sans phrase, aussi.
        assertEquals("NA", ligne[entete.indexOf("apport_kcal")])
        assertEquals("NA", ligne[entete.indexOf("kcal_phrase_midi")])
        // Un jour sans phrase : tout est NA dans ces colonnes.
        assertEquals(List(ColonnesRepas.ENTETE.size) { "NA" }, c.cellules(jour.plusDays(5)))
    }
}
