package fr.pgragnic.force

import org.junit.Assert.*
import org.junit.Test

/** Tableau de bord des charges (Progrès → Charges). */
class ChargesTest {
    private val now = 100L * 86_400_000L
    private fun e(day: Long, vararg x: Pair<String, Double>) = Entry(d = now - day * 86_400_000L, w = 8, s = "A", ex = x.map { (id, kg) -> ExRec(id, id, kg, 10, done = 10) })

    @Test fun classementEtEtats() {
        val log = listOf(
            e(40, "a" to 10.0, "b" to 20.0, "c" to 5.0),
            e(30, "a" to 10.0, "b" to 20.0, "c" to 5.0),
            e(10, "a" to 12.0, "b" to 20.0, "c" to 4.0),
            e(2, "a" to 12.5, "b" to 20.0, "c" to 4.0))
        val l = Charges.lignes(log, now)
        assertEquals(listOf("a", "b", "c"), l.map { it.id })            // +25 %, 0 %, −20 %
        assertEquals(Charges.Etat.HAUSSE, l[0].etat); assertEquals(Charges.Etat.PLATEAU, l[1].etat); assertEquals(Charges.Etat.BAISSE, l[2].etat)
        assertEquals(25.0, l[0].pct, 1e-6)
        assertEquals(now - 2 * 86_400_000L, l[0].derniereHausse)
        assertNull(l[1].derniereHausse)
        assertEquals(2.5 + 0.0 - 1.0, Charges.gain4(l), 1e-6)
    }

    @Test fun sansChargeOuEnSecondesIgnores() {
        val log = listOf(Entry(d = now - 86_400_000L, w = 8, s = "A", ex = listOf(ExRec("pompes", "pompes", 0.0, 10, done = 10))))
        assertTrue(Charges.lignes(log, now).isEmpty())
    }

    @Test fun exerciceRecentToutDansLaFenetre() {
        // exercice commencé il y a moins de 4 semaines : comparé à sa première séance
        val l = Charges.lignes(listOf(e(10, "a" to 8.0), e(3, "a" to 9.0)), now)
        assertEquals(Charges.Etat.HAUSSE, l.single().etat); assertEquals(8.0, l.single().il4, 1e-6)
    }

    // ---------- Séance coupée en deux (Suite) ----------
    @Test fun suiteResteEtFusion() {
        assertEquals(listOf("c", "d"), Suite.reste(listOf("a", "a", "b", "c", "c", "d"), listOf("a", "b")))
        val orig = Entry(d = 1L, w = 8, s = "E", ex = listOf(ExRec("a", "a", 5.0, 10, done = 10)), dur = 1800, kcal = 100.0)
        val m = Suite.merge(orig, listOf(ExRec("c", "c", 4.0, 10, done = 10)), 900, 50.0)
        assertEquals(listOf("a", "c"), m.ex.map { it.id }); assertEquals(2700, m.dur); assertEquals(150.0, m.kcal!!, 1e-6); assertEquals(1L, m.d)
    }
}
