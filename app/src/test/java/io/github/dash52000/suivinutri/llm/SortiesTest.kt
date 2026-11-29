package io.github.dash52000.suivinutri.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class SortiesTest {

    private val csv = """
        horodatage,evenement,detail
        2026-12-05T20:10:00+01:00,llm_essai,fournisseur=gemini;modele=gemini-3.8-flash;essai=1;issue=ok;duree_ms=900
        2026-12-05T20:11:00+01:00,llm_essai,fournisseur=gemini;modele=gemini-3.8-flash;essai=1;issue=surcharge;http=503;duree_ms=300
        2026-12-05T20:11:05+01:00,llm_essai,fournisseur=groq;modele=llama;essai=1;issue=ok;duree_ms=700
        2026-12-05T20:12:00+01:00,llm_essai,fournisseur=gemini;modele=m;essai=1;issue=hors_ligne;duree_ms=0
        2026-12-05T20:13:00+01:00,llm_essai,fournisseur=groq;modele=m;essai=1;issue=sans_cle;duree_ms=0
        2026-12-04T08:00:00+01:00,llm_essai,fournisseur=groq;modele=llama;essai=1;issue=ok;duree_ms=500
        2026-12-04T09:00:00+01:00,llm_test,fournisseur=gemini;modele=m;essai=1;issue=ok;duree_ms=400
        2026-12-04T09:01:00+01:00,reponse,jour=2026-12-04;question=alcool;valeur=non
        2026-11-01T09:00:00+01:00,llm_essai,fournisseur=gemini;modele=m;essai=1;issue=ok;duree_ms=400
        n'importe quoi
    """.trimIndent()

    @Test
    fun compteLesEnvoisParJourEtParFournisseurSansLesEssaisQuiNOntRienEnvoye() {
        val r = Sorties.resumer(csv, LocalDate.of(2026, 11, 20))
        assertEquals(listOf(LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 4)), r.jours.map { it.jour })
        val d5 = r.jours[0]
        assertEquals(2, d5.gemini) // l'essai surchargé est parti, l'essai hors ligne non
        assertEquals(1, d5.groq)   // l'essai sans clé n'est pas parti
        assertEquals(0, d5.tests)
        val d4 = r.jours[1]
        assertEquals(0, d4.gemini)
        assertEquals(1, d4.groq)
        assertEquals(1, d4.tests)
        assertEquals(4, r.total)
        assertEquals(LocalDate.of(2026, 12, 5), r.dernier)
    }

    @Test
    fun rienAfficherDeVieuxNiDeTexte() {
        val r = Sorties.resumer(csv, LocalDate.of(2026, 12, 5))
        assertEquals(1, r.jours.size)
        assertFalse(r.jours.any { it.jour.isBefore(LocalDate.of(2026, 12, 5)) })
        val vide = Sorties.resumer("horodatage,evenement,detail\n", LocalDate.of(2026, 1, 1))
        assertEquals(0, vide.total)
        assertNull(vide.dernier)
    }
}
