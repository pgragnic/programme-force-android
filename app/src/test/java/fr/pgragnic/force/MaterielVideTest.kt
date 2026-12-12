package fr.pgragnic.force

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File

/** Premier lancement sans aucun matériel coché (Philippe, 12 décembre 2026 13 h 09 : « matériel coché par défaut au premier lancement ; aucun ») :
 *  le parcours doit proposer des séances complètes au poids du corps, sans exercice qui demande un matériel ou une charge. */
class MaterielVideTest {
    private val prog: JsonObject = Json.parseToJsonElement(File("src/main/assets/programme.json").readText()).jsonObject

    @Before fun charge() { L.en = false; GearStore.g.value = Gear(level = 0, bw = 80.0, done = true); Prog.apply(prog) }

    @Test fun aucunMaterielParDefaut() = assertTrue(Gear().items.isEmpty())

    @Test fun seancesAuPoidsDuCorps() {
        val g = GearStore.g.value
        for (c in listOf(1, 2)) for (s in Prog.sess(c).keys.sorted()) {
            val ex = Prog.sessEx(c, s, g)
            assertTrue("$c$s : séance trop courte ($ex)", ex.size >= 4)
            ex.forEach { id ->
                assertTrue("$c$s : $id pas faisable", Prog.ok(id, g))
                assertTrue("$c$s : $id demande du matériel", Prog.EX[id]!!.eq.all { q -> q.split("|").any { it.isEmpty() } })
            }
        }
    }

    @Test fun phasesSansMateriel() {
        val st = Settings(c = 1, w = Prog.LEGACY, s = "A")
        for (s in Prog.sess(1).keys.sorted()) {
            val P = Prog.phases(1, Prog.LEGACY, s, 45, st, emptyList())
            assertTrue("séance $s sans effort", P.any { it.k == "work" })
        }
    }
}
