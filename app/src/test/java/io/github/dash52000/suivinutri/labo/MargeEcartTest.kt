package io.github.dash52000.suivinutri.labo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * Lot 5 B, « d'où vient la marge » : la covariance restreinte à toutes les sources redonne celle du modèle, les parts
 * sont des parts (positives, somme 1), et une source mise à zéro dans les hypothèses ne pèse plus rien.
 */
class MargeEcartTest {

    private val semaines = 10

    private fun resultat(monde: Monde, hyp: HypothesesBiais = HypothesesBiais(), graine: Long = 7L): ResultatBiais {
        val d = GenerateurRepas.generer(Random(graine), monde, semaines, graine * 1000)
        val fin = d.depart.plusDays(7L * semaines)
        val obs = Labo.observationsBalance(d.jours.take(GenerateurRepas.AVANT + 7 * semaines + 1), fin)
        val r = BiaisRepas.estimer(d.repas.filter { it.jour < fin }, obs, fin, hyp)
        assertNotNull(r)
        return r!!
    }

    @Test
    fun toutesLesSourcesRedonnentLaCovarianceDuModele() {
        val res = resultat(Monde(grignotageCache = 150.0))
        val m = res.modele
        val attendu = m.etat(res.theta).sigma
        val obtenu = m.sigmaSources(res.theta, 0.0) { true }
        for (i in attendu.indices) for (j in attendu.indices) assertEquals(attendu[i][j], obtenu[i][j], 1e-12)
    }

    @Test
    fun lesPartsSontPositivesEtSommentAUn() {
        val dec = res(Monde(grignotageCache = 150.0, biaisGlobal = -0.1))
        assertEquals(1.0, dec.parts.sumOf { it.second }, 1e-9)
        assertTrue(dec.parts.all { it.second >= 0.0 })
        assertEquals(SourceMarge.entries.size, dec.parts.size)
        assertTrue(dec.varianceTotale > 0.0)
    }

    @Test
    fun uneSourceMiseAZeroNePesePlusRien() {
        // Plus de grignotage caché dans les hypothèses : sa part tombe à zéro.
        val hyp = HypothesesBiais(sigmaUJour = 0.0)
        val dec = res(Monde(), hyp)
        assertEquals(0.0, dec.part(SourceMarge.GRIGNOTAGE), 1e-6)
        assertEquals(1.0, dec.parts.sumOf { it.second }, 1e-9)
    }

    @Test
    fun laBalanceSeuleBruiteDonneQuasiToutSurLaBalance() {
        // Ni eau, ni montre, ni grignotage dans les hypothèses ; marges des phrases négligeables : reste la balance.
        val hyp = HypothesesBiais(sigmaUJour = 0.0, qNiveau = 0.0)
        val dec = res(Monde(refus = 0.0), hyp)
        assertEquals(0.0, dec.part(SourceMarge.GRIGNOTAGE), 1e-6)
        assertEquals(0.0, dec.part(SourceMarge.EAU_MONTRE), 1e-6)
        assertTrue(dec.part(SourceMarge.BALANCE) > 0.0)
    }

    private fun res(monde: Monde, hyp: HypothesesBiais = HypothesesBiais()): DecompositionMarge {
        val dec = resultat(monde, hyp).decomposerEcartGlobal()
        assertNotNull(dec)
        return dec!!
    }
}
