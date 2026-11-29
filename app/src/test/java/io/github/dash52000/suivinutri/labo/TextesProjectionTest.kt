package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.ui.TextesProjection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TextesProjectionTest {

    private val debut = LocalDate.of(2026, 12, 1)

    private fun cone(): Cone {
        val n = Projection.HORIZON_JOURS + 1
        val centre = (0 until n).map { 80.0 - it * 0.04 }
        return Cone(debut, 80.0, centre, centre.mapIndexed { i, c -> c - 0.2 - i * 0.01 }, centre.mapIndexed { i, c -> c + 0.2 + i * 0.01 })
    }

    private fun projection(dates: DatesProjetees, cible: Double? = null, reste: Double = 0.0): ResultatProjection {
        val c = cone()
        return ResultatProjection(
            niveau = 80.0, se = 0.2, effort = Intervalle(-400.0, -500.0, -300.0), cone = c, motif = null, reference = 80.5,
            jalon = JalonProjete(1, 79.5, dates),
            objectif = cible?.let { ObjectifProjete(it, reste, null) },
        )
    }

    @Test
    fun leConeDitLesChiffresCalcules() {
        val p = projection(DatesProjetees(debut.plusDays(10), debut.plusDays(15), debut.plusDays(21)))
        val t = TextesProjection.cone(p)
        val c = p.cone!!
        assertTrue(t, t.contains("entre ${GabaritsBilan.kg(c.bas[28])} et ${GabaritsBilan.kg(c.haut[28])} kg dans 4 semaines"))
        assertTrue(t, t.contains("entre ${GabaritsBilan.kg(c.bas[56])} et ${GabaritsBilan.kg(c.haut[56])} kg dans 8"))
        assertTrue(t, t.contains("environ 400 kcal/j de moins"))
        assertTrue(t, t.contains("fourchette à 80 %") && t.contains("appétit"))
    }

    @Test
    fun pasDeConeUneLigneQuiDitPourquoi() {
        val p = ResultatProjection(80.0, 0.2, null, null, Projection.MOTIF_RODAGE, 80.5, null, null)
        assertEquals(Projection.MOTIF_RODAGE, TextesProjection.cone(p))
        assertNull(TextesProjection.jalon(p))
    }

    @Test
    fun leJalonSeDateEntreDeuxBornesOuEstTropLoin() {
        val proche = TextesProjection.jalon(projection(DatesProjetees(debut.plusDays(10), debut.plusDays(15), debut.plusDays(21))))!!
        assertTrue(proche, proche.startsWith("Prochain jalon, 79,5 kg : entre le 11 déc"))
        assertTrue(proche, proche.contains("fourchette à 80 %"))
        val ouvert = TextesProjection.jalon(projection(DatesProjetees(debut.plusDays(30), debut.plusDays(50), null)))!!
        assertTrue(ouvert, ouvert.contains("et après 8 semaines"))
        val loin = TextesProjection.jalon(projection(DatesProjetees(null, null, null)))!!
        assertEquals("Prochain jalon, 79,5 kg : trop loin pour dire.", loin)
        val centreHors = TextesProjection.jalon(projection(DatesProjetees(debut.plusDays(50), null, null)))!!
        assertTrue(centreHors, centreHors.endsWith("trop loin pour dire."))
    }

    @Test
    fun lObjectifLointainEstUneDistanceJamaisUneDate() {
        val loin = TextesProjection.objectif(projection(DatesProjetees(null, null, null), cible = 72.0, reste = 8.04))!!
        assertEquals("Poids cible 72,0 kg : encore 8,0 kg.", loin)
        assertFalse(loin, loin.contains("entre le"))
        val atteint = TextesProjection.objectif(projection(DatesProjetees(null, null, null), cible = 80.0, reste = 0.03))!!
        assertEquals("Poids cible 80,0 kg : ta tendance y est.", atteint)
        val sansCible = projection(DatesProjetees(null, null, null))
        assertNull(TextesProjection.objectif(sansCible))
    }

    @Test
    fun lesTroisChiffres() {
        assertEquals("80,3 kg" to "95 % : 79,9 à 80,7", TextesProjection.tendance(80.3, 0.2).let { it.first to it.second.replace("79,9", "79,9") })
        assertEquals("—" to "", TextesProjection.tendance(null, null))
        assertEquals("—" to "pas assez de pesées", TextesProjection.effort(null))
    }
}
