package fr.pgragnic.force

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Badges : régularité (semaines complètes d'affilée, tolérance d'une semaine par trimestre) et paliers de séances. */
class BadgesTest {
    private val z: ZoneId = ZoneId.of("Europe/Paris")
    private fun ms(d: LocalDate, h: Int = 18) = d.atTime(h, 0).atZone(z).toInstant().toEpochMilli()
    private fun e(d: LocalDate, h: Int = 18) = Entry(d = ms(d, h), w = 8, s = "A")
    /** n séances la semaine du lundi lu (lundi, mardi, mercredi…) */
    private fun sem(lu: LocalDate, n: Int) = (0 until n).map { e(lu.plusDays(it.toLong())) }
    private fun lu(s: String) = LocalDate.parse(s)
    private fun calc(log: List<Entry>, per: Int, now: LocalDate) = Badges.calcul(log, per, ms(now, 12), z)
    private fun reg(et: Badges.Etat) = et.gagnes.filter { it.serie == Badges.Serie.REGULARITE }.map { it.n }

    @Test fun paliers() {
        val log = (0 until 25).map { e(lu("2026-01-05").plusDays(it.toLong())) }
        val et = calc(log, 7, lu("2026-03-01"))
        assertEquals(listOf(1, 10, 25), et.gagnes.filter { it.serie == Badges.Serie.SEANCES }.map { it.n })
        assertEquals(log[9].d, et.gagnes.first { it.id == "seances_10" }.d)
        assertEquals(25, et.seances); assertEquals(50, et.prochainSeances)
        assertNull(Badges.Etat(emptyList(), 0, 1, 0, 500, 3).prochainSeances)
        assertTrue(calc(emptyList(), 3, lu("2026-03-01")).gagnes.isEmpty())
    }

    @Test fun serieSansTolerance() {
        // 4 semaines complètes (3 séances), semaine en cours encore vide
        val log = listOf("2026-01-05", "2026-01-12", "2026-01-19", "2026-01-26").flatMap { sem(lu(it), 3) }
        val et = calc(log, 3, lu("2026-02-04"))
        assertEquals(4, et.serie); assertEquals(listOf(2, 4), reg(et)); assertEquals(1, et.toleranceRestante)
        assertEquals(8, et.prochainSemaines)
        // date du badge : séance qui a complété la 4e semaine
        assertEquals(ms(lu("2026-01-28")), et.gagnes.first { it.id == "semaines_4" }.d)
    }

    @Test fun semaineEnCours() {
        val base = listOf("2026-01-05", "2026-01-12", "2026-01-19").flatMap { sem(lu(it), 3) }
        // semaine en cours avec 1 séance sur 3 : ne casse pas la série et ne prend pas la tolérance
        val et = calc(base + sem(lu("2026-01-26"), 1), 3, lu("2026-01-31"))
        assertEquals(3, et.serie); assertEquals(1, et.toleranceRestante); assertEquals(1, et.semaineEnCours)
        // semaine en cours déjà complète : comptée tout de suite (badge célébré en fin de séance)
        val et2 = calc(base + sem(lu("2026-01-26"), 3), 3, lu("2026-01-28"))
        assertEquals(4, et2.serie); assertTrue(4 in reg(et2))
    }

    @Test fun tolerance() {
        // 3 complètes, 1 incomplète (pardonnée, ne compte pas), 2 complètes : 5 semaines d'affilée, tolérance du trimestre prise
        val log = sem(lu("2026-01-05"), 3) + sem(lu("2026-01-12"), 3) + sem(lu("2026-01-19"), 3) + sem(lu("2026-01-26"), 1) +
            sem(lu("2026-02-02"), 3) + sem(lu("2026-02-09"), 3)
        val et = calc(log, 3, lu("2026-02-17"))
        assertEquals(5, et.serie); assertEquals(0, et.toleranceRestante); assertEquals(listOf(2, 4), reg(et))
        // semaine sans aucune séance (vacances) : pardonnée aussi
        val vac = sem(lu("2026-01-05"), 3) + sem(lu("2026-01-12"), 3) + sem(lu("2026-01-26"), 3)
        assertEquals(3, calc(vac, 3, lu("2026-02-03")).serie)
    }

    @Test fun deuxSemainesIncompletesDansUnTrimestre() {
        val log = sem(lu("2026-01-05"), 3) + sem(lu("2026-01-12"), 3) + sem(lu("2026-01-19"), 3) + sem(lu("2026-01-26"), 1) +
            sem(lu("2026-02-02"), 3) + sem(lu("2026-02-09"), 2) + sem(lu("2026-02-16"), 3)
        val et = calc(log, 3, lu("2026-02-24"))
        // la 2e semaine incomplète du trimestre casse la série (4 → 0), puis une nouvelle série de 1
        assertEquals(1, et.serie); assertEquals(0, et.toleranceRestante)
        assertEquals(listOf(2, 4), reg(et))   // badges déjà gagnés : gardés
        assertEquals(8, et.prochainSemaines)
    }

    @Test fun changementDeTrimestre() {
        // incomplète en mars (1er trimestre), puis incomplète en avril (2e trimestre) : chacune pardonnée
        val log = sem(lu("2026-03-02"), 2) + sem(lu("2026-03-09"), 2) + sem(lu("2026-03-16"), 1) + sem(lu("2026-03-23"), 2) +
            sem(lu("2026-03-30"), 2) + sem(lu("2026-04-06"), 2) + sem(lu("2026-04-20"), 2)
        val et = calc(log, 2, lu("2026-04-29"))
        assertEquals(6, et.serie); assertEquals(0, et.toleranceRestante); assertEquals(listOf(2, 4), reg(et))
        // semaine du lundi 30 mars : comptée dans le 1er trimestre (celui de son lundi) ; une incomplète ce jour-là casse la série
        val log2 = sem(lu("2026-03-02"), 2) + sem(lu("2026-03-09"), 2) + sem(lu("2026-03-16"), 1) + sem(lu("2026-03-23"), 2) + sem(lu("2026-04-06"), 2)
        assertEquals(1, calc(log2, 2, lu("2026-04-14")).serie)
        // nouveau trimestre : tolérance de nouveau disponible
        assertEquals(1, calc(log2, 2, lu("2026-04-14")).toleranceRestante)
    }

    @Test fun seancesParSemaine() {
        val log = listOf("2026-01-05", "2026-01-12", "2026-01-19").flatMap { sem(lu(it), 3) }
        assertEquals(3, calc(log, 3, lu("2026-01-27")).serie)
        assertEquals(3, calc(log, 2, lu("2026-01-27")).serie)   // plus que prévu : complète
        assertEquals(0, calc(log, 4, lu("2026-01-27")).serie)   // 3 sur 4 chaque semaine : jamais complète
        assertTrue(reg(calc(log, 4, lu("2026-01-27"))).isEmpty())
    }

    @Test fun terminerLaSeanceCompteUneFois() {
        // séance interrompue à midi, terminée à 15 h avec « Terminer la séance » : même entrée fusionnée (Suite.merge)
        val orig = Entry(d = ms(lu("2026-01-05"), 12), w = 8, s = "A", ex = listOf(ExRec("a", "a", 10.0, 10, done = 10)))
        val m = Suite.merge(orig, listOf(ExRec("b", "b", 10.0, 10, done = 10)), 600, null)
        val log = listOf(m) + e(lu("2026-01-07")) + sem(lu("2026-01-12"), 3)
        val et = calc(log, 3, lu("2026-01-20"))
        assertEquals(5, et.seances)                     // la séance fusionnée compte une fois
        assertEquals(1, et.serie)                       // 1re semaine : 2 séances sur 3, incomplète
    }

    @Test fun pasDeCelebrationEnRafale() {
        val log = listOf("2026-01-05", "2026-01-12", "2026-01-19").flatMap { sem(lu(it), 3) }   // 9 séances, 3 semaines d'affilée
        val avant = calc(log, 3, lu("2026-01-21")).gagnes
        // premier lancement de cette version : badges déjà acquis annoncés en silence
        val vus0 = Badges.silencieux(null, avant)
        assertEquals(avant.map { it.id }.toSet(), vus0)
        assertEquals(setOf("x"), Badges.silencieux(setOf("x"), avant))
        // historique arrivé du compte après le premier lancement (vus vide) : rien n'est célébré pour les séances passées
        val apres = calc(log + e(lu("2026-01-21")), 3, lu("2026-01-21")).gagnes   // 10e séance
        val (n, vus1) = Badges.aCelebrer(emptySet(), avant, apres)
        assertEquals(listOf("seances_10"), n.map { it.id })
        assertTrue(vus1.containsAll(apres.map { it.id }))
        // séance supprimée puis refaite : badge déjà annoncé, pas de nouvelle célébration
        assertTrue(Badges.aCelebrer(vus1, avant, apres).first.isEmpty())
        // plusieurs badges gagnés par la même séance : tous célébrés
        // (1 séance par semaine prévue : la 10e séance complète aussi la 4e semaine)
        val log3 = sem(lu("2026-01-05"), 7) + sem(lu("2026-01-12"), 1) + sem(lu("2026-01-19"), 1)
        val av3 = calc(log3, 1, lu("2026-01-27")).gagnes
        val ap3 = calc(log3 + e(lu("2026-01-27")), 1, lu("2026-01-27")).gagnes
        assertEquals(setOf("seances_10", "semaines_4"), Badges.aCelebrer(null, av3, ap3).first.map { it.id }.toSet())
    }

    @Test fun badgesRecents() {
        val log = listOf("2026-01-05", "2026-01-12").flatMap { sem(lu(it), 3) }
        val now = ms(lu("2026-01-20"), 12)
        val et = Badges.calcul(log, 3, now, z)
        // 1re séance le 5 janvier : plus de 7 jours ; 2 semaines d'affilée le 14 janvier : récent
        assertEquals(listOf("semaines_2"), Badges.recents(et, now, z).map { it.id })
    }
}
