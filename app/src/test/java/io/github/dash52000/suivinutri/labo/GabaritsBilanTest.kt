package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.data.JalonFranchi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GabaritsBilanTest {

    private fun iv(e: Double, demi: Double) = Intervalle(e, e - demi, e + demi)

    @Test
    fun arrondisSansSigneNiMoinsZero() {
        assertEquals(400, GabaritsBilan.kcal50(-412.0))
        assertEquals(450, GabaritsBilan.kcal50(430.0))
        assertEquals(0, GabaritsBilan.kcal50(-24.0))
        assertEquals("0,8", GabaritsBilan.kg(-0.84))
        assertEquals("0,0", GabaritsBilan.kg(-0.04)) // l'appelant teste nul() avant d'écrire un kg
        assertTrue(GabaritsBilan.nul(-0.04))
        assertFalse(GabaritsBilan.nul(0.06))
    }

    @Test
    fun chaqueVerdictProduitSaPhrase() {
        val e = iv(-400.0, 120.0)
        Verdict.values().forEach { v ->
            val t = GabaritsBilan.cap(v, e)
            assertTrue("$v : $t", t.isNotBlank() && t.endsWith("."))
        }
        assertTrue(GabaritsBilan.cap(Verdict.DANS_LE_COULOIR, e).contains("couloir visé"))
        assertTrue(GabaritsBilan.cap(Verdict.AU_DESSUS, e).contains("au-dessus du couloir"))
        assertTrue(GabaritsBilan.cap(Verdict.PLUS_VITE, e).contains("plus vite que le couloir"))
        assertTrue(GabaritsBilan.cap(Verdict.RODAGE, e).contains("rodage"))
        assertTrue(GabaritsBilan.cap(null, e).contains("Pas encore de semaine finie"))
    }

    @Test
    fun leNombreDeLaPhraseEstLeNombreCalcule() {
        val t = GabaritsBilan.cap(Verdict.DANS_LE_COULOIR, iv(-412.0, 100.0))
        assertTrue(t, t.contains("environ 400 kcal/j de moins qu'à ton équilibre de départ"))
        val plus = GabaritsBilan.cap(Verdict.AU_DESSUS, iv(180.0, 60.0))
        assertTrue(plus, plus.contains("environ 200 kcal/j de plus"))
        // Jamais de kcal signée dans une phrase.
        listOf(t, plus).forEach { assertFalse(it, it.contains("−4") || it.contains("+1") || it.contains("+2")) }
    }

    @Test
    fun margeQuiContientZeroDitQueLeSensEstInconnu() {
        val t = GabaritsBilan.cap(Verdict.DANS_LE_COULOIR, iv(-100.0, 300.0))
        assertTrue(t, t.contains("on ne sait pas encore dans quel sens"))
        assertFalse(t, t.contains("kcal"))
        val g = GabaritsBilan.composition(iv(-0.3, 0.9), iv(0.1, 0.9), 10)
        assertTrue(g, g.contains("on ne sait pas encore dans quel sens"))
    }

    @Test
    fun auDixiemeSansMoinsZero() {
        val stable = GabaritsBilan.composition(Intervalle(-0.04, -0.04, -0.04), iv(0.0, 0.0), 10)
        // Un intervalle réduit à un point proche de 0 ne passe pas par « -0,0 ».
        assertFalse(stable, stable.contains("0,0") || stable.contains("−"))
        val baisse = GabaritsBilan.composition(iv(-0.84, 0.3), iv(-0.2, 0.4), 10)
        assertTrue(baisse, baisse.contains("a baissé d'environ 0,8 kg"))
        val monte = GabaritsBilan.composition(iv(0.56, 0.2), iv(0.0, 0.4), 10)
        assertTrue(monte, monte.contains("a augmenté d'environ 0,6 kg"))
        val rodage = GabaritsBilan.composition(iv(-0.84, 0.3), iv(-0.2, 0.4), 4)
        assertTrue(rodage, rodage.endsWith("Le maigre est trop tôt pour être lu."))
        assertTrue(GabaritsBilan.composition(null, null, 10).contains("Pas encore assez"))
    }

    @Test
    fun balanceMuscleEtAppris() {
        assertEquals("Pas de pesée retenue cette semaine.", GabaritsBilan.balance(0, 0, 0.8))
        assertTrue(GabaritsBilan.balance(7, 0, 0.8).contains("7 pesées, toutes à moins de 0,8 kg"))
        assertTrue(GabaritsBilan.balance(7, 1, 0.8).startsWith("1 pesée sur 7 s'écarte de plus de 0,8 kg"))
        assertTrue(GabaritsBilan.balance(7, 2, 0.8).startsWith("2 pesées sur 7 s'écartent"))
        assertTrue(GabaritsBilan.muscle(2, 1.64, false).startsWith("2 séances de renfo cette semaine, protéines autour de 1,6 g/kg/j."))
        assertTrue(GabaritsBilan.muscle(0, null, true).startsWith("Pas de renfo") && GabaritsBilan.muscle(0, null, true).contains("plus exposé"))
        assertEquals("Rien de nouveau cette semaine au niveau probable ou solide.", GabaritsBilan.appris(0))
        assertEquals("Cette semaine, 1 lien a changé de niveau de preuve.", GabaritsBilan.appris(1))
        assertEquals("Cette semaine, 3 liens ont changé de niveau de preuve.", GabaritsBilan.appris(3))
    }

    @Test
    fun budgetEtLevier() {
        assertTrue(GabaritsBilan.semaineQuiVient(3, -1, false, 2).startsWith("Je te propose une bière de moins cette semaine (3 → 2)"))
        assertTrue(GabaritsBilan.semaineQuiVient(3, 1, false, 0).contains("(3 → 4)"))
        assertTrue(GabaritsBilan.semaineQuiVient(3, -1, true, 2).startsWith("Budget de 3 bières cette semaine, pas de changement"))
        assertTrue(GabaritsBilan.semaineQuiVient(1, null, false, 2).startsWith("Budget de 1 bière cette semaine"))
    }

    @Test
    fun jalonFranchiEstFactuel() {
        val j = JalonFranchi(2, LocalDate.of(2026, 12, 12), LocalDate.of(2026, 12, 13))
        val t = GabaritsBilan.jalonFranchi(j, 80.0)
        assertTrue(t, t.startsWith("Jalon franchi : ta tendance est passée sous 78,0 kg le 12 "))
    }
}
