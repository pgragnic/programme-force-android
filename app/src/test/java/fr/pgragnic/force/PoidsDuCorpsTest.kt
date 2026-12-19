package fr.pgragnic.force

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** Progression des exercices au poids du corps (Philippe, 16 décembre 2026 13 h 50 : « Option C ») : répétitions, puis maintien. */
class PoidsDuCorpsTest {
    private val prog: JsonObject = Json.parseToJsonElement(File("src/main/assets/programme.json").readText()).jsonObject
    private val st = Settings()
    private val base = Gear(items = setOf("db", "mat", "wall"), level = 0, bw = 80.0, done = true)

    @Before fun charge() { L.en = false; GearStore.g.value = base; Prog.apply(prog) }

    private fun facile(d: Int, id: String, target: Int, res: Int = 3, done: Int = target) = Entry(d = d * Prog.DAY, w = 1, s = "A",
        ex = listOf(ExRec(id, id, 0.0, target, sets = List(2) { SetRec(done, res) }, done = done)))

    @Test fun birdDogEstAuPoidsDuCorps() = assertTrue(Prog.bwDp("birddog"))

    @Test fun deuxSeancesFacilesAjoutentDeuxRepetitions() {
        Prog.computeLoads(emptyList(), st); val r0 = Prog.work("birddog", 1).reps
        Prog.computeLoads(listOf(facile(0, "birddog", r0)), st)
        assertEquals("une seule séance facile : rien ne change", r0, Prog.work("birddog", 1).reps)
        Prog.computeLoads(listOf(facile(0, "birddog", r0), facile(3, "birddog", r0)), st)
        assertEquals(r0 + 2, Prog.work("birddog", 1).reps)
    }

    @Test fun reserveFaibleNeFaitPasMonter() {
        Prog.computeLoads(emptyList(), st); val r0 = Prog.work("birddog", 1).reps
        Prog.computeLoads(listOf(facile(0, "birddog", r0, res = 1), facile(3, "birddog", r0, res = 2)), st)
        assertEquals(r0, Prog.work("birddog", 1).reps)
    }

    @Test fun auPlafondOnPasseAuMaintien() {
        Prog.computeLoads(emptyList(), st); val r0 = Prog.work("birddog", 1).reps
        val log = ArrayList<Entry>(); var r = r0; var d = 0
        while (r < Prog.BW_MAX - 1) { log += facile(d, "birddog", r); log += facile(d + 2, "birddog", r); d += 4
            Prog.computeLoads(log, st); r = Prog.work("birddog", 1).reps }
        assertFalse(Prog.bwHold("birddog", 1))
        log += facile(d, "birddog", r); log += facile(d + 2, "birddog", r); Prog.computeLoads(log, st)
        assertTrue("maintien après le plafond", Prog.bwHold("birddog", 1))
        assertTrue("tiens" in Prog.work("birddog", 1).label)
        assertTrue(Prog.work("birddog", 1).tp[1] >= Prog.BW_HOLD)
        assertFalse("pas de maintien en semaine de décharge", Prog.bwHold("birddog", 7))
    }

    @Test fun deuxSeancesManqueesRetirentLeMaintienPuisLesRepetitions() {
        Prog.computeLoads(emptyList(), st); val r0 = Prog.work("birddog", 1).reps
        val log = arrayListOf(facile(0, "birddog", r0), facile(2, "birddog", r0))
        Prog.computeLoads(log, st); val r1 = Prog.work("birddog", 1).reps; assertEquals(r0 + 2, r1)
        log += facile(4, "birddog", r1, res = 0, done = r1 - 3); log += facile(6, "birddog", r1, res = 0, done = r1 - 3)
        Prog.computeLoads(log, st); assertEquals(r0, Prog.work("birddog", 1).reps)
    }

    @Test fun deuxRepetitionsAuDelaDeLObjectifSansReserveNotee() {   // cas de Philippe : bird dog 10 · 10 pour 8, réserve non notée
        Prog.computeLoads(emptyList(), st); val r0 = Prog.work("birddog", 1).reps
        fun s(d: Int) = Entry(d = d * Prog.DAY, w = 1, s = "A", ex = listOf(ExRec("birddog", "Bird dog", 0.0, r0, sets = List(2) { SetRec(r0 + 2) }, done = r0 + 2)))
        Prog.computeLoads(listOf(s(0), s(3)), st); assertEquals(r0 + 2, Prog.work("birddog", 1).reps)
    }

    /** Séances faciles jusqu'au maximum (15 répétitions, puis maintien, puis deux séances de plus). */
    private fun auMaximum(id: String): List<Entry> {
        Prog.computeLoads(emptyList(), st); val log = ArrayList<Entry>(); var d = 0
        repeat(12) { if (!Prog.bwMax(id)) { val r = Prog.work(id, 1).reps; log += facile(d, id, r); log += facile(d + 2, id, r); d += 4; Prog.computeLoads(log, st) } }
        return log
    }

    @Test fun birdDogAuMaximumDevientDeadBugLeste() {
        auMaximum("birddog"); assertTrue(Prog.bwMax("birddog"))
        assertEquals("dbugw", Prog.harder("birddog"))
        assertEquals("sans haltères, on garde le bird dog", "birddog", Prog.harder("birddog", base.copy(items = setOf("mat"))))
        assertEquals("variante déjà dans la séance : on garde", "birddog", Prog.harder("birddog", base, setOf("dbugw")))
    }

    @Test fun pompesEnChaine() {
        val log = ArrayList(auMaximum("wallpush")); assertEquals("incline", Prog.harder("wallpush"))
        var d = 100; repeat(12) { if (!Prog.bwMax("incline")) { val r = Prog.work("incline", 1).reps; log += facile(d, "incline", r); log += facile(d + 2, "incline", r); d += 4; Prog.computeLoads(log, st) } }
        assertEquals("pushup", Prog.harder("wallpush"))
    }

    @Test fun supermanAuMaximumDevientSupermanLeste() {   // Philippe, 19 décembre 2026 17 h 55 : « Option B »
        auMaximum("superman"); assertEquals("supermanw", Prog.harder("superman"))
        assertEquals("sans haltères, on garde le superman", "superman", Prog.harder("superman", base.copy(items = setOf("mat"))))
        assertTrue(Prog.EX.containsKey("supermanw")); assertTrue("supermanw" in Prog.ISO_DP)
    }

    @Test fun chargesInchangees() {
        Prog.computeLoads(emptyList(), st); assertFalse(Prog.bwDp("floor")); assertFalse(Prog.bwDp("plank"))
    }
}
