package io.github.dash52000.suivinutri.repas

import io.github.dash52000.suivinutri.llm.TagsLus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pré-cochage des taps d'après les phrases (v1.18 B) : ce que la phrase dit, rien de plus, jamais sur une question répondue. */
class PrecochageTest {

    private fun tags(lieu: String? = null, rab: Boolean? = null, dessert: Boolean? = null, alcool: Boolean? = null) =
        TagsLus(lieu, rab, dessert, alcool)

    @Test
    fun laPhraseDuSoirSuggereLieuRabDessertEtAlcool() {
        val s = Precochage.suggerer(
            listOf(Moment.SOIR to tags("beaux-parents", rab = true, dessert = true, alcool = true)), emptyMap(),
        )
        assertEquals("beaux_parents", s["diner"])
        assertEquals("oui", s["resservi"])
        assertEquals("normale", s["dessert"])
        assertEquals("oui", s["alcool"])
    }

    @Test
    fun uneNegationExpliciteSuggereNonEtAucunTagNeSuggereRien() {
        val s = Precochage.suggerer(listOf(Moment.SOIR to tags(rab = false, dessert = false, alcool = false)), emptyMap())
        assertEquals("non", s["resservi"])
        assertEquals("non", s["dessert"])
        assertEquals("aucun", s["alcool"])
        assertTrue(Precochage.suggerer(listOf(Moment.SOIR to tags()), emptyMap()).isEmpty())
        assertTrue(Precochage.suggerer(emptyList(), emptyMap()).isEmpty())
    }

    @Test
    fun uneQuestionDejaRepondueNAPlusDeSuggestion() {
        val s = Precochage.suggerer(
            listOf(Moment.SOIR to tags("maison", rab = true, dessert = true)), mapOf("resservi" to "un_peu", "diner" to "ailleurs"),
        )
        assertNull(s["resservi"])
        assertNull(s["diner"])
        assertEquals("normale", s["dessert"])
    }

    @Test
    fun lesLieuxSontLusSansAccentNiTiret() {
        assertEquals("beaux_parents", Precochage.lieuDiner("Beaux-Parents"))
        assertEquals("beaux_parents", Precochage.lieuDiner("chez la belle-famille"))
        assertEquals("maison", Precochage.lieuDiner("maison"))
        assertEquals("maison", Precochage.lieuDiner("à la maison"))
        assertEquals("ailleurs", Precochage.lieuDiner("restaurant"))
        assertNull(Precochage.lieuDiner(null))
        assertNull(Precochage.lieuDiner("  "))
        assertEquals("boulot", Precochage.lieuMidi("cantine du boulot"))
        assertEquals("exterieur", Precochage.lieuMidi("restaurant"))
        assertEquals("maison", Precochage.lieuMidi("chez moi"))
    }

    @Test
    fun lAlcoolVautPourLaJourneeEtUnOuiL_emporteSurUnNon() {
        val s = Precochage.suggerer(
            listOf(Moment.MIDI to tags(alcool = false), Moment.GRIGNOTAGE to tags(alcool = true), Moment.SOIR to tags(alcool = false)),
            emptyMap(),
        )
        assertEquals("oui", s["alcool"])
    }

    @Test
    fun leLieuDuMidiVientDeLaPhraseDuMidiSeulement() {
        val s = Precochage.suggerer(listOf(Moment.MIDI to tags("boulot"), Moment.SOIR to tags("maison")), emptyMap())
        assertEquals("boulot", s["midi_lieu"])
        assertEquals("maison", s["diner"])
    }
}
