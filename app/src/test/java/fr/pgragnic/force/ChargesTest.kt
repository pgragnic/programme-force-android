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
        assertEquals(2, l[0].hausses); assertEquals(0, l[1].hausses); assertEquals(0, l[2].hausses)
        assertEquals(2, Charges.hausses4(l))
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

    @Test fun retourALaChargeDeDepart() {
        // développé militaire 4,8 → 3,8 → 4,8 kg : pas une hausse, mais « Revenu à ta charge de départ » (Philippe, 19 décembre 2026 : « Option C »)
        val l = Charges.lignes(listOf(e(20, "ohp" to 4.8), e(12, "ohp" to 3.8), e(6, "ohp" to 4.8), e(1, "ohp" to 4.8)), now).single()
        assertNull(l.derniereHausse); assertEquals(0.0, l.gain, 1e-6)
        assertEquals(now - 6 * 86_400_000L, Charges.retourDepart(l))
        // jamais descendu, toujours en dessous, ou déjà dépassé : rien à dire de plus
        assertNull(Charges.retourDepart(Charges.lignes(listOf(e(20, "a" to 4.8), e(1, "a" to 4.8)), now).single()))
        assertNull(Charges.retourDepart(Charges.lignes(listOf(e(20, "a" to 4.8), e(1, "a" to 3.8)), now).single()))
        assertNull(Charges.retourDepart(Charges.lignes(listOf(e(20, "a" to 4.8), e(12, "a" to 3.8), e(1, "a" to 5.8)), now).single()))
    }

    // ---------- Isolation : répétitions d'abord, puis la charge (Philippe, 10 décembre 2026 21 h 19) ----------
    private fun iso(day: Long, kg: Double, done: Int, target: Int) = Entry(d = now - day * 86_400_000L, w = 8, s = "A", ex = listOf(ExRec("revfly", "Oiseau", kg, target, done = done)))
    private fun un(vararg l: Entry) = Charges.lignes(l.toList(), now).single()

    @Test fun oiseauBaisseVoulueNouveauDepart() {
        val l = un(iso(20, 5.8, 10, 10), iso(12, 5.8, 10, 10), iso(3, 3.8, 12, 12))
        assertEquals(Charges.Etat.DEPART, l.etat); assertEquals(3.8, l.depart, 1e-6); assertEquals(0, Charges.hausses4(listOf(l)))
    }
    @Test fun oiseauRepetitionsEnPlusProgression() {
        val l = un(iso(20, 5.8, 10, 10), iso(12, 3.8, 12, 12), iso(6, 3.8, 13, 13), iso(1, 3.8, 14, 14))
        assertEquals(Charges.Etat.HAUSSE, l.etat); assertEquals(2, l.iso!!.gain); assertEquals(now - 86_400_000L, l.derniereHausse)
        // une répétition de plus à charge égale compte comme une hausse (Philippe, 12 décembre 2026 13 h 16) ; nouveau départ exclu
        assertEquals(2, l.hausses)
        assertTrue(l.iso!!.niveau.zipWithNext().all { (a, b) -> b > a })
        // charge montée, retour à 12 répétitions : toujours une progression
        val m = un(iso(12, 3.8, 15, 15), iso(1, 4.8, 12, 12))
        assertEquals(Charges.Etat.HAUSSE, m.etat); assertTrue(m.iso!!.niveau[1] > m.iso!!.niveau[0])
    }
    @Test fun isolationBaisseSubieResteUneBaisse() {
        val l = un(iso(20, 4.8, 12, 12), iso(12, 4.8, 9, 12), iso(6, 4.8, 9, 12), iso(1, 3.8, 12, 12))
        assertEquals(Charges.Etat.BAISSE, l.etat); assertEquals(4.8, l.depart, 1e-6)
        assertEquals(Charges.Etat.PLATEAU, un(iso(6, 4.8, 12, 12), iso(1, 4.8, 12, 13)).etat)
    }

    // ---------- Séance coupée en deux (Suite) ----------
    @Test fun suiteResteEtFusion() {
        assertEquals(listOf("c", "d"), Suite.reste(listOf("a", "a", "b", "c", "c", "d"), listOf("a", "b")))
        val orig = Entry(d = 1L, w = 8, s = "E", ex = listOf(ExRec("a", "a", 5.0, 10, done = 10)), dur = 1800, kcal = 100.0)
        val m = Suite.merge(orig, listOf(ExRec("c", "c", 4.0, 10, done = 10)), 900, 50.0)
        assertEquals(listOf("a", "c"), m.ex.map { it.id }); assertEquals(2700, m.dur); assertEquals(150.0, m.kcal!!, 1e-6); assertEquals(1L, m.d)
    }

    // Philippe, 11 décembre 2026 13 h 54 : revenir à sa charge après une baisse n'est pas une hausse ; une seule séance = « Première séance »
    @Test fun retourApresBaisseEtPremiereSeance() {
        val l = Charges.lignes(listOf(e(20, "a" to 4.8), e(10, "a" to 3.8), e(1, "a" to 4.8), e(1, "b" to 5.0)), now)
        assertNull(l.first { it.id == "a" }.derniereHausse)
        assertEquals(Charges.Etat.DEPART, l.first { it.id == "b" }.etat)
    }

    // ---------- Revue du 12 décembre 2026 : décharge (D1) et nombre de hausses (D9) ----------
    private fun dl(day: Long, vararg x: Pair<String, Double>) = e(day, *x).copy(w = 7)

    @Test fun dechargeIgnoreeDansLeTableauDeBord() {
        // en pleine décharge : pas de « Baisse »
        val pendant = Charges.lignes(listOf(e(40, "a" to 10.0), e(20, "a" to 10.0), dl(3, "a" to 8.0)), now).single()
        assertEquals(Charges.Etat.PLATEAU, pendant.etat); assertEquals(10.0, pendant.actuelle, 1e-6); assertEquals(0, pendant.hausses)
        // 4 semaines après : la décharge n'est pas le point de comparaison, pas de « Progression » à tort
        val apres = Charges.lignes(listOf(e(40, "a" to 10.0), dl(33, "a" to 8.0), e(20, "a" to 10.0), e(5, "a" to 10.0)), now).single()
        assertEquals(Charges.Etat.PLATEAU, apres.etat); assertEquals(10.0, apres.il4, 1e-6); assertNull(apres.derniereHausse); assertEquals(0, apres.hausses)
        // exercice fait seulement en décharge : gardé
        assertEquals(1, Charges.lignes(listOf(dl(3, "b" to 4.0)), now).size)
    }

    @Test fun nombreDeHaussesSurQuatreSemaines() {
        // hausse d'avant la fenêtre non comptée, retour à une charge déjà atteinte non compté
        val l = Charges.lignes(listOf(e(50, "a" to 9.0), e(40, "a" to 10.0), e(20, "a" to 11.0), e(15, "a" to 10.0), e(10, "a" to 11.0), e(5, "a" to 12.0)), now).single()
        assertEquals(2, l.hausses)
        // isolation : la décharge ne compte pas, la charge qui monte non plus deux fois
        val m = un(iso(20, 3.8, 12, 12), iso(12, 3.8, 13, 13), Entry(d = now - 8 * 86_400_000L, w = 7, s = "A", ex = listOf(ExRec("revfly", "Oiseau", 2.8, 10, done = 10))), iso(3, 4.8, 12, 12))
        assertEquals(2, m.hausses)
    }

    @Test fun texteDesHausses() {
        val en = L.en
        try {
            L.en = false
            assertEquals("0 hausse en 4 semaines", Charges.hausses4Txt(0)); assertEquals("1 hausse en 4 semaines", Charges.hausses4Txt(1)); assertEquals("3 hausses en 4 semaines", Charges.hausses4Txt(3))
            L.en = true
            assertEquals("0 increases in 4 weeks", Charges.hausses4Txt(0)); assertEquals("1 increase in 4 weeks", Charges.hausses4Txt(1)); assertEquals("3 increases in 4 weeks", Charges.hausses4Txt(3))
        } finally { L.en = en }
    }

    /** Élastique : un niveau compte comme +20 % dans le classement (option B du 12 décembre 2026) */
    @Test fun elastiqueClasseCommeVingtPourCent() {
        val log = listOf(e(40, "bandrow" to 1.0, "rdl" to 10.0, "curl" to 10.0), e(2, "bandrow" to 2.0, "rdl" to 13.0, "curl" to 11.0))
        val l = Charges.lignes(log, now)
        assertEquals(listOf("rdl", "bandrow", "curl"), l.map { it.id })   // +30 %, 1 niveau = +20 %, +10 %
        assertEquals(20.0, l[1].tri, 1e-6)
    }

    /** Classement par nombre de hausses sur 4 semaines, puis le % (Philippe, 19 décembre 2026 : « Hausses sur 4 semaines (Recommandé) ») */
    @Test fun classementParHaussesPuisPourcentage() {
        // « a » : une hausse de 4,8 à 10,8 kg (+125 %) ; « b » : deux hausses, 8,8 → 9,8 → 10,8 kg (+23 %)
        val log = listOf(e(20, "a" to 4.8, "b" to 8.8), e(10, "a" to 4.8, "b" to 9.8), e(2, "a" to 10.8, "b" to 10.8))
        val l = Charges.lignes(log, now)
        assertEquals(listOf("b", "a"), l.map { it.id }); assertEquals(2, l[0].hausses); assertEquals(1, l[1].hausses)
    }
}
