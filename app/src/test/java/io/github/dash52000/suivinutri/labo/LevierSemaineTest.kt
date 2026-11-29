package io.github.dash52000.suivinutri.labo

import io.github.dash52000.suivinutri.ui.TextesLevier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Lot 5 C, un levier par semaine : rien à changer quand l'effort est dans le couloir, rien quand la semaine n'est pas
 * lue, un seul levier recommandé et seulement s'il est direct ou au moins « probable », tirage reproductible, jamais un
 * levier qui pousserait l'effort au-delà du couloir.
 */
class LevierSemaineTest {

    private val dimanche = LocalDate.of(2026, 12, 6)
    private val effortBas = -505.0

    private fun semaine(verdict: Verdict, effort: Double? = -200.0) = SemaineCap(
        debut = dimanche.minusDays(7), nbJours = 7, enCours = false,
        mesure = effort?.let { Mesure(Intervalle(it, it - 80, it + 80), Intervalle(0.0, -0.1, 0.1), 14) },
        nbPesees = 6, verdict = verdict, budget = 3, bieres = null, joursAlcool = 0, levier = null, adherence = null,
        nbSeances = 0, minutesSeances = 0L, depenseMoyenne = null,
    )

    private fun levier(libelle: String, adherence: Double, gain: Double, preuve: Niveau? = null, n: Int = 12) =
        PropositionLevier(libelle, adherence, gain, gain / 7700 * 4, preuve, nReponses = n)

    private val rab = levier("Soir · pas de rab", 0.4, 600.0)
    private val dessert = levier("Soir · dessert évité ou gardé", 0.5, 400.0)
    private val reflexe = levier("Soir · une assiette, pas de resservi", 0.3, 500.0, Niveau.PROBABLE)
    private val piste = levier("Soir · manger assis", 0.3, 800.0, Niveau.PISTE)

    private fun mecanisme(libelle: String, prob: Double, niveau: Niveau) = ResultatMecanisme(
        libelle = libelle, reflexe = libelle, issue = "rab", n1 = 20, n0 = 20, p1 = 0.2, p0 = 0.4,
        ecart = Intervalle(-0.2, -0.35, -0.05), probReduit = prob, niveau = niveau, niveauInverse = Niveau.AUCUN,
    )

    private val mecanismes = listOf(
        mecanisme(reflexe.libelle, 0.93, Niveau.PROBABLE),
        mecanisme(piste.libelle, 0.75, Niveau.PISTE),
    )

    private fun prescrire(
        candidats: List<PropositionLevier>,
        verdict: Verdict = Verdict.AU_DESSUS,
        jour: LocalDate = dimanche,
        effort: Double? = -200.0,
    ): Prescription {
        val avant = candidats.sortedByDescending { it.gainKcalSemaine }.take(3)
        return LeviersSemaine.prescrire(candidats, avant, mecanismes, semaine(verdict, effort), effortBas, jour)
    }

    @Test
    fun dansLeCouloirOuPlusFortOnNeRecommandeRien() {
        for (v in listOf(Verdict.DANS_LE_COULOIR, Verdict.PLUS_VITE)) {
            val p = prescrire(listOf(rab, dessert), v)
            assertEquals(MotifSansLevier.RIEN_A_CHANGER, p.motif)
            assertTrue(p.leviers.none { it.role == RoleLevier.RECOMMANDE })
            assertEquals(2, p.leviers.size) // les leviers restent proposés, comme avant : Damien choisit quand même
        }
    }

    @Test
    fun uneSemaineNonLueNeDonneAucuneConsigne() {
        for (v in listOf(Verdict.PAS_LISIBLE, Verdict.RODAGE)) {
            assertEquals(MotifSansLevier.SEMAINE_NON_LUE, prescrire(listOf(rab), v).motif)
        }
        val sansSemaine = LeviersSemaine.prescrire(listOf(rab), listOf(rab), mecanismes, null, effortBas, dimanche)
        assertEquals(MotifSansLevier.SEMAINE_NON_LUE, sansSemaine.motif)
        assertTrue(sansSemaine.leviers.none { it.role == RoleLevier.RECOMMANDE })
    }

    @Test
    fun auDessusDuCouloirUnSeulLevierEstRecommandeEtTousLesAutresSontDesAlternatives() {
        val p = prescrire(listOf(rab, dessert, reflexe, piste))
        assertNull(p.motif)
        assertEquals(3, p.leviers.size)
        assertEquals(1, p.leviers.count { it.role == RoleLevier.RECOMMANDE })
        assertEquals(RoleLevier.RECOMMANDE, p.leviers.first().role) // le recommandé est en tête
        assertEquals(2, p.leviers.count { it.role == RoleLevier.ALTERNATIVE })
        val principal = p.leviers.first()
        assertTrue(principal.pTenu!! in 0.0..1.0)
        assertTrue(principal.valeurKcalSemaine!! > 0.0)
        assertNotNull(TextesLevier.detailRecommande(principal))
    }

    @Test
    fun unLienSeulementPisteNEstJamaisRecommande() {
        // Le levier « piste » a le plus gros gain, mais il n'est ni direct ni au moins probable.
        for (k in 0 until 60) {
            val principal = prescrire(listOf(piste, rab, reflexe), jour = dimanche.plusWeeks(k.toLong())).leviers.first()
            assertEquals(RoleLevier.RECOMMANDE, principal.role)
            assertTrue(principal.libelle != piste.libelle)
        }
    }

    @Test
    fun sansRienDeSolideToutEstAEssayerEtLeDitOn() {
        val p = prescrire(listOf(piste))
        assertEquals(MotifSansLevier.RIEN_DE_SOLIDE, p.motif)
        assertEquals(listOf(RoleLevier.A_ESSAYER), p.leviers.map { it.role })
        assertEquals("À essayer (pas assez sûr pour être recommandé) :", TextesLevier.role(p.leviers.single()))
    }

    @Test
    fun unLevierQuiPousseraitLEffortAuDelaDuCouloirNEstPasRecommande() {
        // Effort à −480 kcal/j, couloir jusqu'à −505 : un gain de 700 kcal/semaine (100 par jour) le sortirait du couloir.
        val gros = levier("Soir · pas de rab", 0.2, 700.0)
        assertEquals(MotifSansLevier.RIEN_DE_SOLIDE, prescrire(listOf(gros), effort = -480.0).motif)
        assertNull(prescrire(listOf(gros), effort = -200.0).motif)
    }

    @Test
    fun leTirageSeRejoueALIdentiqueEtPartageLesSemainesEntreDeuxLeviersProches() {
        val a = levier("Soir · pas de rab", 0.5, 600.0)
        val b = levier("Soir · dessert évité ou gardé", 0.5, 560.0)
        val semaines = (0 until 80).map { dimanche.plusWeeks(it.toLong()) }
        val choix = semaines.map { prescrire(listOf(a, b), jour = it).leviers.first().libelle }
        assertEquals(choix, semaines.map { prescrire(listOf(a, b), jour = it).leviers.first().libelle }) // reproductible
        val partA = choix.count { it == a.libelle }
        assertTrue("a=$partA sur 80", partA in 15..65) // les deux passent, aucun ne prend toutes les semaines
    }

    @Test
    fun unLevierBienPlusGrosGagneToutesLesSemaines() {
        val fort = levier("Soir · pas de rab", 0.5, 800.0)
        val faible = levier("Soir · dessert évité ou gardé", 0.5, 100.0)
        for (k in 0 until 80) {
            assertEquals(fort.libelle, prescrire(listOf(faible, fort), jour = dimanche.plusWeeks(k.toLong())).leviers.first().libelle)
        }
    }

    @Test
    fun lesTextesNeJugentJamais() {
        for (m in MotifSansLevier.entries) {
            val t = TextesLevier.sansLevier(m)
            assertFalse(t.contains("faut") || t.contains("devrais") || t.contains("culpab"))
        }
        val p = prescrire(listOf(rab, dessert)).leviers.first()
        assertEquals("Cette semaine, le plus utile semble :", TextesLevier.role(p))
    }

    @Test
    fun laPhraseDuBilanAnnonceLeRecommandeOuLaRaison() {
        val avecReco = GabaritsBilan.semaineQuiVient(3, null, true, 3, recommande = "Soir · pas de rab")
        assertTrue(avecReco.contains("Le plus utile cette semaine semble : « Soir · pas de rab »"))
        val rien = GabaritsBilan.semaineQuiVient(3, null, true, 2, motif = MotifSansLevier.RIEN_A_CHANGER)
        assertTrue(rien.contains("Rien à changer cette semaine"))
        // Sans nouveauté, la phrase d'avant est inchangée.
        assertTrue(GabaritsBilan.semaineQuiVient(3, null, true, 3).endsWith(" Tu peux choisir un levier parmi 3."))
    }
}
