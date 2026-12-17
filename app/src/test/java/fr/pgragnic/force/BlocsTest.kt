package fr.pgragnic.force

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** Séance en 3 blocs d'environ 20 minutes (Philippe, 17 décembre 2026 22 h 15 et 23 h 05) : répartition par muscles, séries, durée. */
class BlocsTest {
    private val prog: JsonObject = Json.parseToJsonElement(File("src/main/assets/programme.json").readText()).jsonObject
    private val base = Gear(items = setOf("db", "mat", "wall", "bench"), level = 1, bw = 80.0, done = true, perWeek = 5, obj = "muscle")

    @Before fun charge() { L.en = false; GearStore.g.value = base; Prog.apply(prog); Store.log.value = emptyList(); Recup.refresh() }

    private fun seances() = Prog.sess(1).keys.sorted()

    @Test fun troisBlocsSansExercicePerduNiBlocVide() {
        val w = Prog.LEGACY; val st = Settings(c = 1, w = w)
        for (s in seances()) {
            val ex = Prog.orderEx(1, s, w, st); val b = Blocs.split(ex)
            assertEquals("séance $s : 3 blocs", minOf(3, ex.size), b.size)
            assertTrue("séance $s : aucun bloc vide", b.all { it.isNotEmpty() })
            assertEquals("séance $s : mêmes exercices", ex.sorted(), b.flatten().sorted())
        }
    }

    @Test fun groupesParMuscles() {
        assertEquals(1, Blocs.groupe("sldl"))
        assertEquals(2, Blocs.groupe("plank"))
        assertEquals(2, Blocs.groupe("curl"))
        assertEquals(0, Blocs.groupe("floor"))
        // jambes et haut du corps jamais dans le même bloc quand la séance a les deux
        val b = Blocs.split(listOf("floor", "kbgoblet", "sldl", "press", "curl", "plank"))
        assertEquals(listOf(listOf("floor", "press"), listOf("kbgoblet", "sldl"), listOf("curl", "plank")), b)
    }

    @Test fun grosExercicesUneSerieDePlusEtVingtMinutes() {
        val w = Prog.LEGACY; val st = Settings(c = 1, w = w, rest = 45)
        for (s in seances()) {
            val ex = Prog.orderEx(1, s, w, st)
            val un = Prog.phases(1, w, s, st.rest, st, emptyList(), limite = false)
            for (bl in Blocs.split(ex)) {
                val P = Blocs.phases(1, w, s, bl, st, emptyList())
                assertEquals("séance $s : exercices du bloc seulement", bl, P.filter { it.k == "work" }.mapNotNull { it.ex }.distinct())
                assertEquals("séance $s : 3 minutes d'échauffement", 3, P.count { it.k == "warm" })
                assertEquals("séance $s : pas de retour au calme", 0, P.count { it.k == "cool" })
                // environ 20 minutes : au-delà, toutes les séries possibles ont déjà été retirées (jamais moins de 2)
                val n = bl.associateWith { id -> P.count { it.k == "work" && it.ex == id } }
                assertTrue("séance $s : bloc d'environ 20 minutes (${P.sumOf { it.dur } / 60} min, $n)", P.sumOf { it.dur } <= Blocs.MINUTES * 60.0 + 1 || n.values.all { it <= 2 })
                // sans plafond de durée : une série de plus que la séance en une fois sur les gros exercices
                val PL = Blocs.phases(1, w, s, bl, st, emptyList(), limite = false)
                bl.forEach { id ->
                    val n1 = un.count { it.k == "work" && it.ex == id }; val nb = PL.count { it.k == "work" && it.ex == id }
                    val ajout = id in Balance.extraIds && id !in Prog.sessEx(1, s)
                    assertEquals("séance $s, $id", if (Prog.gros(id) && id !in Prog.CORE && !ajout) n1 + 1 else n1, nb)
                }
            }
            assertFalse("drapeau remis à zéro", Blocs.actif); assertNull(Suite.only)
        }
    }

    @Test fun exercicesPasFaitsRepartentAuBlocSuivant() {
        val p = Blocs.Plan(1, 8, "A", 0, listOf(listOf("floor", "press"), listOf("kbgoblet"), listOf("plank")))
        assertEquals(listOf(listOf("kbgoblet"), listOf("plank")), Blocs.suivants(p, listOf("floor", "press")))
        assertEquals(listOf(listOf("press", "kbgoblet"), listOf("plank")), Blocs.suivants(p, listOf("floor")))
        val dernier = Blocs.Plan(1, 8, "A", 2, listOf(listOf("plank", "curl")))
        assertEquals(emptyList<List<String>>(), Blocs.suivants(dernier, listOf("plank", "curl")))
        assertEquals(listOf(listOf("curl")), Blocs.suivants(dernier, listOf("plank")))
        assertEquals(listOf(listOf("a", "b"), listOf("c")), Blocs.parse("a,b/c"))
    }

    @Test fun rappelLeJourMemeSeulement() {
        val z = java.time.ZoneId.systemDefault()
        val matin = java.time.LocalDate.of(2026, 12, 18).atTime(9, 0).atZone(z).toInstant().toEpochMilli()
        assertEquals(matin + 4 * 3_600_000L, Blocs.heureRappel(matin))
        val soir = java.time.LocalDate.of(2026, 12, 18).atTime(21, 0).atZone(z).toInstant().toEpochMilli()
        assertNull(Blocs.heureRappel(soir))
    }

    @Test fun recuperationDepuisLHeureDuBloc() {
        val H = 3_600_000L; val d0 = 1_000L * H
        fun rec(id: String, t: Long?) = ExRec(id, id, 10.0, 10, sets = List(3) { SetRec(10, 2) }, done = 10, t = t)
        // jambes faites au bloc 3, 8 heures après le bloc 1 : même fatigue qu'une séance faite à cette heure-là
        val blocs = Entry(d = d0, w = 8, s = "A", ex = listOf(rec("floor", d0), rec("kbgoblet", d0 + 8 * H)))
        val vraie = Entry(d = d0 + 8 * H, w = 8, s = "A", ex = listOf(rec("kbgoblet", null)))
        val a = Recovery.fatigueAt(d0 + 10 * H, listOf(blocs), emptyList())["Quadriceps"]!!
        val b = Recovery.fatigueAt(d0 + 10 * H, listOf(vraie), emptyList())["Quadriceps"]!!
        assertEquals(b, a, 1e-9)
        // avant le bloc 3, ses exercices ne comptent pas encore
        assertEquals(0.0, Recovery.fatigueAt(d0 + 4 * H, listOf(blocs), emptyList())["Quadriceps"]!!, 1e-9)
    }
}
