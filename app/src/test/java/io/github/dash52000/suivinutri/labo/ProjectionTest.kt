package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.data.EtatObjectif
import io.github.dash52000.suivinutri.data.JalonFranchi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.util.Random

/**
 * v1.19 : le cône à 80 % est testé face à un monde simulé avec le bruit réel (pesées = niveau + 0,73 × eau + 0,42 kg,
 * niveau de Hall + 0,05 kg/jour de fluctuation), effort tenu à −400 kcal/j : la vraie tendance, 4 semaines plus loin,
 * doit tomber dans la bande à peu près 8 fois sur 10.
 */
class ProjectionTest {

    private val depart = LocalDate.of(2026, 3, 1) // un dimanche
    private val avant = 28

    private class Monde(val jours: List<JourLabo>, val niveaux: List<Double>)

    private fun monde(semaines: Int, effort: (Double) -> Double, alea: Random): Monde {
        val n = avant + 7 * semaines + 1
        var niveau = 80.0
        val niveaux = ArrayList<Double>(n)
        val jours = (0 until n).map { k ->
            if (k > avant) {
                val ecart = niveau - 80.0
                niveau += (effort(ecart) - Hall.EPS * ecart) / Hall.RHO + 0.05 * alea.nextGaussian()
            }
            niveaux += niveau
            val eau = 0.5 * alea.nextGaussian()
            JourLabo(
                date = depart.plusDays((k - avant).toLong()),
                poids = niveau + 0.73 * eau + 0.42 * alea.nextGaussian(),
                eauKg = 45.0 + eau,
                heurePesee = 7,
            )
        }
        return Monde(jours, niveaux)
    }

    private fun projeter(m: Monde, aujourdHui: LocalDate, etat: EtatObjectif = EtatObjectif(debut = depart)): ResultatProjection {
        val connus = m.jours.filter { !it.date.isAfter(aujourdHui) }
        val lis = Labo.lissage(connus, aujourdHui)
        val res = Cap.analyser(connus, lis, etat, aujourdHui, emptyList())
        return Projection.calculer(connus, lis, res, etat, aujourdHui)
    }

    @Test
    fun laBandeCouvreLaVraieTendanceEnvironHuitFoisSurDix() {
        val alea = Random(19L)
        val aujourdHui = depart.plusWeeks(12)
        val horizons = listOf(28, 56)
        val dedans = IntArray(horizons.size)
        var total = 0
        repeat(100) {
            val m = monde(24, { -400.0 }, alea)
            val r = projeter(m, aujourdHui)
            val cone = r.cone ?: return@repeat
            total++
            horizons.forEachIndexed { i, h ->
                val vrai = m.niveaux[avant + (aujourdHui.toEpochDay() - depart.toEpochDay()).toInt() + h]
                if (vrai >= cone.bas[h] && vrai <= cone.haut[h]) dedans[i]++
            }
        }
        assertTrue("cônes calculés : $total", total >= 90)
        horizons.forEachIndexed { i, h ->
            val part = dedans[i].toDouble() / total
            assertTrue("part couverte à +$h j : $part", part in 0.68..0.95)
        }
    }

    @Test
    fun leConeSeResserreAuDepartEtS_elargitEnsuite() {
        val m = monde(16, { -400.0 }, Random(5L))
        val r = projeter(m, depart.plusWeeks(10))
        val c = r.cone!!
        assertEquals(Projection.HORIZON_JOURS + 1, c.centre.size)
        val l0 = c.haut[0] - c.bas[0]
        val l56 = c.haut[56] - c.bas[56]
        assertTrue(l56 > l0)
        assertTrue(c.centre.zip(c.bas).all { (x, b) -> b <= x })
        assertTrue(c.centre.zip(c.haut).all { (x, h) -> h >= x })
        // Un effort de −400 kcal/j vers l'équilibre : le centre descend.
        assertTrue(c.centre[56] < c.centre[0])
    }

    @Test
    fun pasDeConePendantLeRodage() {
        val m = monde(10, { -400.0 }, Random(6L))
        val r = projeter(m, depart.plusWeeks(1))
        assertNull(r.cone)
        assertEquals(Projection.MOTIF_RODAGE, r.motif)
    }

    @Test
    fun pasDeConeSansTendance() {
        val r = Projection.calculer(emptyList(), null, Cap.analyser(emptyList(), null, EtatObjectif(debut = depart), depart, emptyList()), EtatObjectif(debut = depart), depart)
        assertNull(r.cone)
        assertEquals(Projection.MOTIF_SANS_TENDANCE, r.motif)
    }

    @Test
    fun leProchainJalonEstSousLaTendanceEtDatable() {
        val m = monde(16, { -400.0 }, Random(7L))
        val aujourdHui = depart.plusWeeks(10)
        val r = projeter(m, aujourdHui)
        val j = r.jalon!!
        val niveau = r.niveau!!
        assertTrue(j.niveauKg < niveau)
        assertTrue("jalon trop loin : ${j.niveauKg} vs $niveau", niveau - j.niveauKg <= 1.0 + 1e-9)
        assertEquals(Projection.numeroSuivant(r.reference!!, niveau), j.numero)
    }

    @Test
    fun lObjectifDejaAtteintNAPasDeDate() {
        val m = monde(16, { -400.0 }, Random(8L))
        val aujourdHui = depart.plusWeeks(10)
        val niveau = projeter(m, aujourdHui).niveau!!
        val r = projeter(m, aujourdHui, EtatObjectif(debut = depart, poidsCible = niveau + 1.0))
        val o = r.objectif!!
        assertTrue(o.resteKg < 0)
        assertNull(o.dates)
    }

    @Test
    fun numeroSuivantDuJalon() {
        assertEquals(1, Projection.numeroSuivant(80.0, 81.0))
        assertEquals(1, Projection.numeroSuivant(80.0, 80.0))
        assertEquals(1, Projection.numeroSuivant(80.0, 79.5))
        assertEquals(2, Projection.numeroSuivant(80.0, 79.0))
        assertEquals(2, Projection.numeroSuivant(80.0, 78.4))
        assertEquals(3, Projection.numeroSuivant(80.0, 77.9))
    }

    @Test
    fun lesJalonsFranchisSontConstatesUneFoisEtFiges() {
        val m = monde(24, { -500.0 }, Random(9L))
        val fin = depart.plusWeeks(24)
        val connus = m.jours.filter { !it.date.isAfter(fin) }
        val lis = Labo.lissage(connus, fin)
        val etat = EtatObjectif(debut = depart)
        val res = Cap.analyser(connus, lis, etat, fin, emptyList())
        val ref = Jalons.reference(res, etat)!!
        val tous = Jalons.constates(res, ref)
        assertTrue("jalons constatés : ${tous.size}", tous.size >= 2)
        assertEquals((1..tous.size).toList(), tous.map { it.numero })
        // Chaque jalon a une date, qui précède la clôture qui le constate, et les dates se suivent.
        tous.forEach { assertTrue(it.date <= it.semaine) }
        assertEquals(tous.sortedBy { it.date }.map { it.numero }, tous.map { it.numero })
        // Le premier passage reste : un jalon déjà noté n'est pas remplacé.
        val note = JalonFranchi(1, depart.plusDays(1), depart.plusDays(7))
        val fusion = Jalons.tous(res, ref, mapOf(1 to note))
        assertEquals(note, fusion.first { it.numero == 1 })
        assertTrue(Jalons.nouveaux(res, ref, mapOf(1 to note)).none { it.numero == 1 })
        assertNotNull(fusion.firstOrNull { it.numero == 2 })
    }

    @Test
    fun lExportPorteLeNumeroDuJalonLeJourDuPremierPassage() {
        val m = monde(24, { -500.0 }, Random(10L))
        val fin = depart.plusWeeks(24)
        val connus = m.jours.filter { !it.date.isAfter(fin) }
        val etat = EtatObjectif(debut = depart)
        val csv = TableAnalyse.csv(connus, fin, emptyList(), etat).trim().lines()
        val entete = csv.first().split(",")
        val col = entete.indexOf("jalon_franchi")
        assertTrue("colonne absente", col >= 0)
        val valeurs = csv.drop(1).map { it.split(",")[col] }.filter { it != "NA" }.map { it.toInt() }
        val lis = Labo.lissage(connus, fin)
        val res = Cap.analyser(connus, lis, etat, fin, emptyList())
        val attendus = Jalons.constates(res, Jalons.reference(res, etat)!!).map { it.numero }
        assertTrue("jalons dans l'export : $valeurs", valeurs.isNotEmpty())
        assertEquals(attendus.sorted().takeLast(valeurs.size), valeurs.sorted())
        // Sans objectif, la colonne est là, à NA.
        val sans = TableAnalyse.csv(connus, fin, emptyList()).trim().lines()
        val c2 = sans.first().split(",").indexOf("jalon_franchi")
        assertTrue(sans.drop(1).all { it.split(",")[c2] == "NA" })
    }
}
