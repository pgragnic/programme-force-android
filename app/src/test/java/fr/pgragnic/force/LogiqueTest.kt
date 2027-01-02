package fr.pgragnic.force

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import fr.pgragnic.force.ui.resTxt

/** Tests de la logique de séance, lancés à chaque compilation sur GitHub (gradle :app:testDebugUnitTest). */
class LogiqueTest {
    private val prog: JsonObject = Json.parseToJsonElement(File("src/main/assets/programme.json").readText()).jsonObject
    private val st = Settings()

    /** Tout le matériel du programme coché, kettlebells et haltères fixes compris. */
    private val tout: Gear by lazy {
        val items = prog["EQ"]!!.jsonArray.flatMap { g -> g.jsonArray[1].jsonArray.map { it.jsonArray[0].jsonPrimitive.content } }.toSet()
        Gear(items = items + "db", kbs = listOf(8.0, 12.0, 16.0), level = 1, bw = 80.0, done = true)
    }
    private val base = Gear(items = setOf("db", "mat", "wall"), level = 0, bw = 80.0, done = true)

    @Before fun charge() { L.en = false; GearStore.g.value = base; Prog.apply(prog) }

    private fun cycles() = listOf(1, 2)
    private fun seances(c: Int) = Prog.sess(c).keys.sorted()

    @Test fun programmeLivreValide() = assertNull(Prog.check(prog))

    @Test fun programmeIncompletRefuse() {
        assertNotNull(Prog.check(JsonObject(prog - "EX")))
        val sess = prog["SESS1"]!!.jsonObject; val a = sess["A"]!!.jsonObject
        val faux = JsonObject(prog + ("SESS1" to JsonObject(sess + ("A" to JsonObject(a + ("ex" to JsonArray(listOf(JsonPrimitive("inconnu")))))))))
        assertTrue(Prog.check(faux)!!.contains("inconnu"))
        assertNotNull(Prog.check(JsonObject(prog + ("FMT" to JsonPrimitive(Prog.FORMAT + 1)))))
    }

    @Test fun programmeFautifGardeLePrecedent() {
        val n = Prog.EX.size
        assertFalse(Prog.safeApply(JsonObject(prog - "WU")))
        assertEquals(n, Prog.EX.size)
    }

    @Test fun seancesCompletesEtFaisables() {
        for (g in listOf(base, tout)) { GearStore.g.value = g
            for (c in cycles()) for (s in seances(c)) {
                val ex = Prog.sessEx(c, s, g)
                assertTrue("$c$s vide", ex.size >= 4)
                assertEquals("$c$s doublon", ex.size, ex.toSet().size)
                ex.forEach { assertTrue("$c$s : $it pas faisable", Prog.ok(it, g)) }
            }
        }
    }

    @Test fun chaqueMaterielApparaitDansLaSemaine() {
        GearStore.g.value = tout
        for (c in cycles()) {
            val tools = Prog.week(c, tout).values.flatten().map { Prog.toolKey(it) }.toSet()
            listOf("kb", "barbell", "band").forEach { assertTrue("cycle $c : $it absent", it in tools) }
        }
    }

    @Test fun restrictionDeSanteRespectee() {
        val g = base.copy(limits = setOf("genou"))
        GearStore.g.value = g
        for (c in cycles()) for (s in seances(c)) Prog.sessEx(c, s, g).forEach { assertFalse("$it sollicite le genou", "genou" in Prog.EX[it]!!.stress) }
    }

    @Test fun ordreGainageALaFin() {
        for (c in cycles()) for (s in seances(c)) {
            val o = Prog.orderEx(c, s, 0, st); val ex = Prog.sessEx(c, s)
            assertEquals(ex.toSet(), o.toSet())
            val firstCore = o.indexOfFirst { it in Prog.CORE }
            if (firstCore >= 0) assertTrue("$c$s : gainage avant la fin", o.drop(firstCore).all { it in Prog.CORE })
        }
    }

    /** Gros exercices avant l'isolation, poids du corps compris, sans tenir compte des changements de disques (Philippe, 2 janvier 2027). */
    @Test fun grosExercicesAvantLIsolation() {
        GearStore.g.value = base
        for (c in cycles()) for (s in seances(c)) {
            Prog.computeLoads(emptyList(), st)
            val o = Prog.orderEx(c, s, 0, st); val reste = Prog.sessEx(c, s).let { ex -> o.filter { it in ex && it !in Prog.CORE } }
            val iso = reste.indexOfFirst { !Prog.gros(it) }
            if (iso >= 0) assertTrue("$c$s : $reste", reste.drop(iso).none { Prog.gros(it) })
            // d'autres charges : même ordre
            reste.forEachIndexed { i, id -> Prog.loads[id]?.let { it[0] = it[0] + 2.0 * (i % 3) } }
            assertEquals("$c$s", o, Prog.orderEx(c, s, 0, st))
        }
        assertTrue(listOf("pushup", "pullup", "dips", "bulgarian").all { Prog.gros(it) })
    }

    @Test fun pauseSelonLExercice() {
        assertEquals(60, Prog.pauseOf("squat", 45)); assertEquals(45, Prog.pauseOf("curl", 45)); assertEquals(30, Prog.pauseOf("plank", 45))
        assertEquals(45, Prog.pauseOf("squat", 30)); assertEquals(15, Prog.pauseOf("plank", 30))
        assertEquals(120, Prog.pauseOf("squat", 60)); assertEquals(75, Prog.pauseOf("curl", 90)); assertEquals(60, Prog.pauseOf("plank", 60))
        for (c in cycles()) for (s in seances(c)) for (r in listOf(30, 45, 60, 90))
            Prog.phases(c, 0, s, r, st, emptyList()).filter { it.k == "rest" }.forEach { assertTrue("$c$s : pause ${it.dur} s", it.dur in 15.0..120.0) }
    }

    @Test fun plafondDeDureeRespecte() {
        for (cap in listOf(30, 35, 40)) {
            GearStore.g.value = base.copy(maxMin = cap)
            for (c in cycles()) for (s in seances(c)) for (w in listOf(0, 5)) {
                val P = Prog.phases(c, w, s, 45, st, emptyList())
                val sets = P.filter { it.k == "work" }.groupBy { it.ex }.mapValues { it.value.size }
                sets.forEach { (id, n) -> assertTrue("$c$s : $id à $n séries", n >= 2) }
                assertTrue("$c$s S${w + 1} : ${P.sumOf { it.dur } / 60} min > $cap", P.sumOf { it.dur } <= cap * 60.0 || sets.values.all { it == 2 })
            }
        }
    }

    private fun seance(d: Long, id: String, kg: Double, done: Int, target: Int, f: String = "Juste bien") =
        Entry(d = d, w = 1, s = "A", ex = listOf(ExRec(id, id, kg, target, done = done, f = f)))

    /** Répétitions en plus (Philippe, 17 décembre 2026 : « C ») : isolation, on repart du nombre réellement fait ; 3 de plus = facile. */
    @Test fun repetitionsEnPlusComptees() {
        val id = "curl"; Prog.computeLoads(emptyList(), st); val k0 = Prog.kgOf(id, 1, st)
        Prog.computeLoads(listOf(seance(0, id, k0, 14, 12)), st); assertEquals(15, Prog.isoReps(id))
        // la hausse de charge respecte le plafond hebdomadaire : deuxième séance trois semaines après la première
        Prog.computeLoads(listOf(seance(0, id, k0, 12, 12), seance(21 * Prog.DAY, id, k0, 15, 13)), st)
        assertTrue("15 pour 13 : charge au-dessus", Prog.kgOf(id, 1, st) > k0); assertEquals(12, Prog.isoReps(id))
        assertEquals("Facile", Prog.feelOf(List(3) { SetRec(13) }, 10))
        assertEquals("Juste bien", Prog.feelOf(List(3) { SetRec(12) }, 10))
        assertEquals("Difficile", Prog.feelOf(listOf(SetRec(13, 0), SetRec(13)), 10))
    }

    @Test fun chargeMonteApresSeancesReussies() {
        val id = "floor"; Prog.computeLoads(emptyList(), st); val k0 = Prog.kgOf(id, 1, st)
        val log = listOf(0, 7, 15).map { seance(it * Prog.DAY, id, k0, 10, 10) }
        Prog.computeLoads(log, st)
        assertTrue("${Prog.kgOf(id, 1, st)} <= $k0", Prog.kgOf(id, 1, st) > k0)
    }

    @Test fun monteeReglableParGroupe() {
        // bas du dos réglé à 1 : une seule séance réussie suffit ; jambes réglées à 4 : 3 ne suffisent pas
        GearStore.g.value = base.copy(dbMode = "fixed", fixed = listOf(10.0, 10.5, 11.0, 11.5, 12.0))
        val r = Settings(upBack = 1, upLeg = 4)
        Prog.computeLoads(emptyList(), r); val k0 = Prog.kgOf("rdl", 1, r)
        Prog.computeLoads(listOf(seance(0, "rdl", k0, 10, 10), seance(7 * Prog.DAY, "rdl", k0, 10, 10)), r)
        assertTrue(Prog.kgOf("rdl", 1, r) > k0)
        val s0 = Prog.kgOf("squat", 1, r)
        Prog.computeLoads(listOf(0, 7, 15).map { seance(it * Prog.DAY, "squat", s0, 10, 10) }, r)
        assertEquals(s0, Prog.kgOf("squat", 1, r), 1e-6)
    }

    @Test fun basDuDosTroisSeancesAvantHausse() {
        // soulevé de terre jambes tendues : 2 séances réussies ne suffisent plus, il en faut 3 ; le goblet squat reste à 2
        GearStore.g.value = base.copy(dbMode = "fixed", fixed = listOf(10.0, 10.5, 11.0, 11.5, 12.0))
        for ((id, need) in listOf("rdl" to 3, "squat" to 2)) {
            Prog.computeLoads(emptyList(), st); val k0 = Prog.kgOf(id, 1, st)
            Prog.computeLoads(listOf(0, 7).map { seance(it * Prog.DAY, id, k0, 10, 10) }, st)
            assertEquals(need == 2, Prog.kgOf(id, 1, st) > k0)
            if (need == 3) {   // 3e séance réussie au même poids : la hausse arrive
                Prog.computeLoads(listOf(0, 7, 15).map { seance(it * Prog.DAY, id, k0, 10, 10) }, st)
                assertTrue("$id", Prog.kgOf(id, 1, st) > k0)
            }
        }
    }

    @Test fun raisonQuandLaChargeNeMontePas() {
        // floor press du 11 décembre 2026 : hausse bloquée par le plafond (+ 10 % pour tous depuis le 17 décembre 2026 : 20 → 23 kg = + 15 %)
        GearStore.g.value = base.copy(level = 1, obj = "muscle", born = 1974, dbMode = "fixed", fixed = listOf(20.0, 23.0))
        val id = "floor"; Prog.computeLoads(emptyList(), st); val k0 = Prog.kgOf(id, 1, st)
        Prog.computeLoads(listOf(0, 2).map { seance(it * Prog.DAY, id, k0, 12, 12) }, st)
        val l = Prog.ups[2 * Prog.DAY]!!.single(); assertTrue(l, l.startsWith("=") && "+10 %" in l && "au plus tard" in l)
        // répétitions manquées, ressenti difficile : la raison est dite aussi
        Prog.computeLoads(listOf(seance(0, id, k0, 9, 12)), st); assertTrue("2 fois" !in Prog.ups[0]!!.single() && "9 répétitions sur 12" in Prog.ups[0]!!.single())
        Prog.computeLoads(listOf(seance(0, id, k0, 12, 12, "Difficile")), st); assertTrue("ressenti difficile" in Prog.ups[0]!!.single())
        assertEquals("en réserve : 1 à la série 1", resTxt(listOf(SetRec(12, 1), SetRec(12), SetRec(12))))
        assertEquals("en réserve : 3+ · 1", resTxt(listOf(SetRec(12, 4), SetRec(12, 1))))
    }

    @Test fun plafondPetitesChargesUnCranToutesLesDeuxSemaines() {
        // 4,8 → 5,8 kg = + 21 % : au-delà du plafond, permis seulement 14 jours après le premier essai ou la dernière hausse
        GearStore.g.value = base.copy(level = 1)
        val id = "floor"; Prog.computeLoads(emptyList(), st); val k0 = Prog.kgOf(id, 1, st)
        Prog.computeLoads(listOf(0, 2, 4).map { seance(it * Prog.DAY, id, k0, 10, 10) }, st)
        assertEquals(k0, Prog.kgOf(id, 1, st), 1e-6)
        Prog.computeLoads(listOf(0, 2, 4, 14).map { seance(it * Prog.DAY, id, k0, 10, 10) }, st)
        assertTrue(Prog.kgOf(id, 1, st) > k0)
    }

    @Test fun plafondHebdoDixPourCentPourTous() {
        val fixe = base.copy(level = 1, dbMode = "fixed", fixed = listOf(20.0, 21.0, 22.0, 24.0))
        val id = "floor"
        fun apres(g: Gear): Double {
            GearStore.g.value = g; Prog.computeLoads(emptyList(), st)
            var log = listOf(0L, 1L, 2L).map { seance(it * Prog.DAY, id, 20.0, 10, 10) }
            Prog.computeLoads(log, st); val k1 = Prog.kgOf(id, 1, st)
            log = log + listOf(3L, 4L, 5L).map { seance(it * Prog.DAY, id, k1, 10, 10) }
            Prog.computeLoads(log, st); return Prog.kgOf(id, 1, st)
        }
        // + 10 % pour tous (Philippe, 17 décembre 2026, « 10 % pour tous ») : 20 → 21 → 22 dans la semaine, aussi à 50 ans et plus et pour un débutant
        assertEquals(22.0, apres(fixe), 1e-6)
        assertEquals(22.0, apres(fixe.copy(born = java.time.LocalDate.now().year - 55)), 1e-6)
        assertEquals(22.0, apres(fixe.copy(level = 0)), 1e-6)
    }

    /** Un cran à chaque hausse pour tous, jambes comprises (Philippe, 23 décembre 2026 : « Je souhaite remettre les pas de progression à 1 kg? ») */
    @Test fun unCranParHausseJambesComprises() {
        GearStore.g.value = base.copy(level = 1, dbMode = "fixed", fixed = listOf(8.8, 9.8, 10.8, 11.8, 12.8))
        for ((id, attendu) in listOf("squat" to 11.8, "calf" to 11.8, "floor" to 11.8)) {
            Prog.computeLoads(listOf(0L, 2L, 4L).map { seance(it * Prog.DAY, id, 10.8, 10, 10) }, Settings(upBack = 1, upLeg = 1, upTop = 1))
            assertEquals(id, attendu, Prog.kgOf(id, 1, Settings(upBack = 1, upLeg = 1, upTop = 1)), 1e-6)
        }
        // baisse : toujours un cran
        Prog.computeLoads(listOf(0L, 2L).map { seance(it * Prog.DAY, "squat", 10.8, 5, 10) }, st)
        assertEquals(9.8, Prog.kgOf("squat", 1, st), 1e-6)
    }

    @Test fun doubleProgressionIsolation() {
        // oiseau : 12 → 15 répétitions une par une (séances propres), puis charge + 1 cran et retour à 12 ; « Difficile » ne fait pas monter
        GearStore.g.value = base.copy(level = 1)
        val id = "revfly"; Prog.computeLoads(emptyList(), st); val k0 = Prog.kgOf(id, 1, st)
        assertEquals(12, Prog.isoReps(id)); assertEquals(12, Prog.work(id, 1).reps)
        var log = listOf<Entry>(); var r = 12
        for (i in 0 until 3) { log = log + seance(i * 3 * Prog.DAY, id, k0, r, r); Prog.computeLoads(log, st); r = Prog.isoReps(id) }
        assertEquals(15, r); assertEquals(k0, Prog.kgOf(id, 1, st), 1e-6); assertEquals(15, Prog.work(id, 1).reps)
        Prog.computeLoads(log + seance(9 * Prog.DAY, id, k0, 15, 15, "Difficile"), st)
        assertEquals(15, Prog.isoReps(id)); assertEquals(k0, Prog.kgOf(id, 1, st), 1e-6)
        log = log + seance(30 * Prog.DAY, id, k0, 15, 15); Prog.computeLoads(log, st)
        assertTrue(Prog.kgOf(id, 1, st) > k0); assertEquals(12, Prog.isoReps(id))
        // décharge : répétitions de la semaine, pas la fourchette
        assertTrue(Prog.work(id, 7).reps < 12)
        // deux séances manquées à 14 : retour à 12, même charge
        val k1 = Prog.kgOf(id, 1, st)
        log = log + listOf(seance(31 * Prog.DAY, id, k1, 12, 12), seance(33 * Prog.DAY, id, k1, 13, 13)); Prog.computeLoads(log, st)
        assertEquals(14, Prog.isoReps(id))
        log = log + listOf(35L, 37L).map { seance(it * Prog.DAY, id, k1, 9, 14) }; Prog.computeLoads(log, st)
        assertEquals(12, Prog.isoReps(id)); assertEquals(k1, Prog.kgOf(id, 1, st), 1e-6)
        // séances d'avant la double progression (10 répétitions demandées et faites) : ni hausse ni baisse
        Prog.computeLoads(listOf(0L, 2L, 4L).map { seance(it * Prog.DAY, id, k0, 10, 10) }, st)
        assertEquals(12, Prog.isoReps(id)); assertEquals(k0, Prog.kgOf(id, 1, st), 1e-6)
    }

    @Test fun chargeBaisseApresDeuxEchecs() {
        val id = "floor"; val k = 6.8
        Prog.computeLoads(listOf(seance(1, id, k, 5, 10), seance(2, id, k, 5, 10)), st)
        assertTrue(Prog.kgOf(id, 1, st) < k)
    }

    @Test fun disquesParCote() {
        assertEquals("barre seule", Prog.platesFor(1.8, st))
        assertEquals("2 kg par côté", Prog.platesFor(5.8, st))
        assertTrue(Prog.platesFor(4.8, st).contains("0,5 kg"))
    }

    /** Disques ajoutés à la main (Philippe, 24 décembre 2026 : « Je viens d'acheter des disques de 10kg »). */
    @Test fun disquesAjoutes() {
        assertEquals(10.0, Gear.lireDisque("10")!!, 1e-9); assertEquals(1.25, Gear.lireDisque(" 1,25 ")!!, 1e-9)
        for (x in listOf("", "abc", "0", "-5", "80")) assertNull(x, Gear.lireDisque(x))
        assertEquals("1,25\u00A0kg", Gear.disqueTxt(1.25)); assertEquals("10\u00A0kg", Gear.disqueTxt(10.0))
        val siens = listOf(Plate(5.0, 2), Plate(2.0, 4), Plate(0.5, 6))
        val g = base.copy(plates = Gear.avecDisques(siens, 10.0, 2))
        assertEquals("22,8 kg avant, 42,8 kg avec 2 disques de 10 kg", 42.8, g.dbWeights().last(), 1e-6)
        assertEquals(siens.toSet(), Gear.avecDisques(g.plates, 10.0, 0).toSet())
        GearStore.g.value = g
        assertEquals("10 kg + 2 kg par côté", Prog.platesFor(25.8, st)); assertEquals("10 kg + 5 kg + 2 × 2 kg + 3 × 0,5 kg par côté", Prog.platesFor(42.8, st))
        // toutes les charges proposées ont un montage complet, 1,25 kg compris
        for (d in listOf(g, base.copy(plates = listOf(Plate(5.0, 2), Plate(2.0, 6), Plate(1.25, 2))))) { GearStore.g.value = d
            for (w in d.dbWeights()) assertFalse("$w : ${Prog.platesFor(w, st)}", Prog.platesFor(w, st).contains("incomplet")) }
        assertEquals("3 × 2 kg par côté", Prog.montage(6.0, listOf(5.0 to 2, 2.0 to 6)))
        assertTrue(Prog.montage(30.0, listOf(5.0 to 2)).contains("incomplet"))
    }

    /** Disques communs aux haltères et à la barre (Philippe, 24 décembre 2026 9 h 50 : « Oui c'est un stock commun ») : 2 haltères équipés
     *  de 2 × 5, 4 × 2 et 6 × 0,5 kg, plus 2 disques de 10 kg, barre de 10 kg. */
    @Test fun stockCommunHalteresEtBarre() {
        val g = base.copy(items = base.items + "barbell", bbBar = 10.0, commun = true, plates = listOf(Plate(5.0, 2), Plate(2.0, 4), Plate(0.5, 6)), bbPlates = listOf(Plate(10.0, 2)))
        assertEquals(setOf(Plate(10.0, 2), Plate(5.0, 4), Plate(2.0, 8), Plate(0.5, 12)), g.bbStock().toSet())
        assertEquals("62 kg de disques et la barre", 72.0, g.bbWeights().last(), 1e-6)
        assertEquals("sans stock commun, la barre n'a que ses disques", 30.0, g.copy(commun = false).bbWeights().last(), 1e-6)
        GearStore.g.value = g; Prog.computeLoads(emptyList(), st)
        fun charge(id: String, kg: Double) { Prog.loads[id] = doubleArrayOf(kg, 0.0, 0.0, 12.0) }
        charge("floor", 8.8); charge("curl", 8.8)
        // 40 kg : 10 + 5 kg par côté, rien à prendre aux haltères : tout est prêt dès la préparation
        charge("bbrow", 40.0); Prog.simDb(listOf("floor", "bbrow", "curl"), 1, st).let { r ->
            assertTrue(r.preDb); assertEquals("10 kg + 5 kg par côté", r.preBb); assertTrue(r.steps.all { it == null }) }
        // 60 kg : il manque des petits disques, on démonte les haltères, puis la barre
        charge("bbrow", 60.0); Prog.simDb(listOf("floor", "bbrow", "curl"), 1, st).let { r ->
            assertTrue(r.preDb); assertNull(r.preBb); assertNull(r.steps[0])
            assertTrue(r.steps[1]!!.bb && r.steps[1]!!.demonte); assertEquals("10 kg + 2 × 5 kg + 2 × 2 kg + 2 × 0,5 kg par côté", r.steps[1]!!.disques)
            assertTrue(!r.steps[2]!!.bb && r.steps[2]!!.demonte); assertEquals(2, r.steps[2]!!.c) }
        // la barre en premier : les haltères attendent
        Prog.simDb(listOf("bbrow", "floor"), 1, st).let { r -> assertFalse(r.preDb); assertNotNull(r.preBb); assertTrue(r.steps[1]!!.demonte) }
        for (c in cycles()) for (s in seances(c)) assertTrue(Prog.phases(c, 1, s, 45, st, emptyList()).any { it.k == "work" })
    }

    /** Deux exercices à la barre de charges différentes : le changement de disques est annoncé, sans stock commun aussi. */
    @Test fun changementDeDisquesALaBarre() {
        GearStore.g.value = base.copy(items = base.items + "barbell"); Prog.computeLoads(emptyList(), st)
        Prog.loads["bbrow"] = doubleArrayOf(40.0, 0.0, 0.0, 12.0); Prog.loads["bbcurl"] = doubleArrayOf(25.0, 0.0, 0.0, 12.0)
        val r = Prog.simDb(listOf("bbrow", "bbcurl"), 1, st)
        assertEquals("10 kg par côté", r.preBb); assertEquals("2,5 kg par côté", r.steps[1]!!.disques); assertFalse(r.steps[1]!!.demonte)
    }

    /** Changer d'exercice pendant la séance (Philippe, 29 décembre 2026 18 h 21) : même muscle visé, reste de la séance inchangé. */
    @Test fun changerDExercicePendantLaSeance() {
        GearStore.g.value = base; Store.log.value = emptyList(); Recup.refresh()
        val frais = Recovery.State(Recovery.MUS.associateWith { 100 }, emptyMap(), 0.0, emptyMap())
        for (s in seances(1)) {
            val P = Prog.phases(1, 1, s, 45, st, emptyList()); val ids = Remplace.ordre(P)
            for ((ei, id) in ids.withIndex()) {
                val l = Remplace.choix(id, ids, frais); assertTrue(l.size <= Remplace.MAX)
                fun vise(x: String) = Prog.MAP[x]!!.let { mp -> mp.filter { it.value >= mp.values.max() }.keys }
                l.forEach { x -> assertTrue("$x", Prog.ok(x) && x !in ids); assertTrue("$id → $x", vise(x).any { it in vise(id) }) }
                val to = l.firstOrNull() ?: continue
                val N = Remplace.phases(P, ei, to, 1, 1, s, st, emptyList())!!
                assertEquals("$s $id → $to", ids.map { if (it == id) to else it }, Remplace.ordre(N))
                assertEquals("mêmes étapes", P.map { it.k to it.ei }, N.map { it.k to it.ei })
                val i = P.indexOfFirst { it.k == "switch" && it.ei == ei }
                for (k in 0 until i) assertSame("étape $k gardée", P[k], N[k])
                assertEquals(to, N[i].ex); assertEquals(Prog.EX[to]!!.n, N[i].n)
                assertEquals(P.filter { it.k == "cool" || it.k == "end" }, N.filter { it.k == "cool" || it.k == "end" })
            }
            assertNull("déjà dans la séance", if (ids.size > 1) Remplace.phases(P, 0, ids[1], 1, 1, s, st, emptyList()) else null)
        }
        assertNull(Suite.only)
        // muscle fatigué : la variante reste proposée, après celles aux muscles prêts
        val fatigue = Recovery.State(Recovery.MUS.associateWith { if (it == "Épaules") 50 else 100 }, emptyMap(), 0.0, emptyMap())
        val l = Remplace.choix("floor", listOf("floor"), fatigue); val b = l.map { Recup.bloque(it, fatigue) != null }
        assertEquals(b.sorted(), b)
        // matériel réglé pour l'exercice remplacé : le changement de disques est annoncé
        Prog.computeLoads(emptyList(), st)
        Prog.loads["floor"] = doubleArrayOf(8.8, 0.0, 0.0, 12.0); Prog.loads["curl"] = doubleArrayOf(4.8, 0.0, 0.0, 12.0)
        assertNull(Prog.simDb(listOf("curl"), 1, st).steps[0])
        assertEquals(2, Prog.simDb(listOf("curl"), 1, st, listOf("floor")).steps[0]!!.c)
    }

    /** Ressenti donné pendant la séance (Philippe, 30 décembre 2026) : gardé si l'appli est fermée ; séance sauvegardée par une ancienne version lisible. */
    @Test fun ressentiGardeAvecLaSeanceEnCours() {
        val e = Reprise.Etat("2026-12-30", 1, 1, "A", 4, 2.0, 60.0, feels = mapOf("squat" to "Difficile"), rempl = mapOf("floor" to "pushup"))
        val r = Json.decodeFromString(Reprise.Etat.serializer(), Json.encodeToString(Reprise.Etat.serializer(), e))
        assertEquals("Difficile", r.feels["squat"]); assertEquals("pushup", r.rempl["floor"])
        val vieux = Json.decodeFromString(Reprise.Etat.serializer(), """{"jour":"2026-12-30","c":1,"w":1,"s":"A","pi":4,"pt":2.0,"runSec":60.0}""")
        assertTrue(vieux.feels.isEmpty() && vieux.rempl.isEmpty())
    }

    @Test fun fusionSynchroSansPerte() {
        val a = Entry(d = 1, w = 0, s = "A", _id = "a"); val b = Entry(d = 2, w = 0, s = "B", _id = "b")
        val c = Entry(d = 3, w = 0, s = "C", _id = "c"); val bModif = b.copy(f = "Facile")
        // b modifiée hors connexion, c créée hors connexion, a supprimée hors connexion, d vient d'un autre téléphone
        val d = Entry(d = 4, w = 0, s = "D", _id = "d")
        val out = Store.merge(local = listOf(bModif, c), server = listOf(a, b, d), pend = setOf(2L, 3L), del = setOf("a"))
        assertEquals(listOf("b", "c", "d"), out.map { it._id })
        assertEquals("Facile", out.first { it._id == "b" }.f)
        // séance envoyée puis supprimée sur un autre téléphone : elle disparaît ici aussi
        assertEquals(listOf("d"), Store.merge(listOf(a), listOf(d), emptySet(), emptySet()).map { it._id })
    }

    @Test fun exportCsvEtJson() {
        Store.log.value = listOf(seance(1_700_000_000_000, "hammer", 4.8, 10, 10))
        val csv = Export.csv().lines()
        assertEquals(2, csv.size)
        assertTrue(csv[0].startsWith("date;cycle;semaine"))
        assertTrue(csv[1].contains(";4,8;10;10;"))
        assertTrue(Export.json().contains("\"seances\""))
        Store.log.value = emptyList()
    }

    @Test fun semainesEnBoucleDeQuatre() {
        assertEquals(0, Prog.idx(8)); assertEquals(3, Prog.idx(11)); assertEquals(0, Prog.idx(12))
        assertEquals(Prog.WEEKS[1].t, Prog.W(9).t); assertEquals(Prog.WEEKS[7].t, Prog.W(7).t)
        assertFalse(Prog.isDl(9)); assertEquals(2, Prog.weekNo(9)); assertEquals(4, Prog.blockLen(9)); assertEquals(8, Prog.blockLen(3))
        assertEquals(3, Prog.weeksToReview(8)); assertEquals(0, Prog.weeksToReview(11))
    }

    @Test fun decharge() {
        GearStore.g.value = base.copy(dlWeeks = setOf(9))
        assertTrue(Prog.isDl(9)); assertEquals(2, Prog.W(9).s); assertEquals(3, Prog.W(10).s)
        assertFalse(Reeval.deloadDue(emptyList(), emptyList(), System.currentTimeMillis(), 9))
    }

    @Test fun bilanSansDonneesNeChangeRien() {
        assertTrue(Reeval.evaluate(emptyList(), emptyList(), st, System.currentTimeMillis()).isEmpty())
    }

    @Test fun exerciceRateTroisFoisChange() {
        val now = System.currentTimeMillis(); val id = Prog.sessEx(1, "A").first()
        val log = (1..3).map { seance(now - it * Prog.DAY, id, 4.8, 5, 10) } + (4..7).map { seance(now - it * Prog.DAY, "pushup", 0.0, 10, 10) }
        assertTrue(Reeval.failed(log, id))
        val ch = Reeval.evaluate(log, emptyList(), st, now)
        val c = ch.firstOrNull { it.from == id && it.sig == "rate" }
        assertNotNull(c); assertNotNull(c!!.to); assertNotEquals(id, c.to)
        assertTrue(ch.size <= Reeval.MAX)
    }

    @Test fun bilanAppliqueLeRemplacementEtLaChargeDeDepart() {
        val g = Reeval.apply(base, listOf(Change("a", "b", "rate", "x", 6.0)), 1L)
        assertEquals("b", g.swaps["a"]); assertEquals(6.0, g.seeds["b"]!!, 1e-6); assertEquals(1, g.bilans.size)
        // un second bilan sur l'exercice déjà remplacé garde l'exercice d'origine comme base
        val g2 = Reeval.apply(g, listOf(Change("b", "c", "plateau", "y", null)), 2L)
        assertEquals("c", g2.swaps["a"]); assertNull(g2.swaps["b"]); assertEquals(2, g2.bilans.size)
    }

    // Volume par semaine en kg réellement soulevés (Philippe, 11 décembre 2026 13 h 39)
    @Test fun volumeCompteLesDeuxHalteres() {
        assertEquals("2 haltères", Prog.EX["curl"]!!.l); assertEquals("1 kettlebell", Prog.EX["kbgoblet"]!!.l)
        val e = Entry(d = 0L, w = 8, s = "A", ex = listOf(
            ExRec("curl", "curl", 7.8, 12, sets = List(3) { SetRec(12) }, done = 12),
            ExRec("kbgoblet", "goblet", 16.0, 10, sets = List(3) { SetRec(10) }, done = 10)))
        // sans poids du corps connu : seulement les kg ; avec 80 kg, 70 % du corps en plus au goblet squat, rien au curl
        assertEquals(3 * 12 * 7.8 * 2 + 3 * 10 * 16.0, fr.pgragnic.force.ui.volOf(e, null), 1e-6)
        assertEquals(3 * 12 * 7.8 * 2 + 3 * 10 * (16.0 + .7 * 80), fr.pgragnic.force.ui.volOf(e, 80.0), 1e-6)
    }

    // Poids du corps dans le volume (Philippe, 19 décembre 2026 : « Haltère + part du corps (Recommandé) »)
    @Test fun volumeCompteLePoidsDuCorps() {
        val e = Entry(d = 0L, w = 8, s = "A", bw = 75.0, ex = listOf(
            ExRec("pushup", "pushup", 0.0, 10, sets = List(3) { SetRec(10) }, done = 10),
            ExRec("plank", "plank", 0.0, 40, sets = List(3) { SetRec(40) }, done = 40, unit = "s")))
        // gainage : 40 s tenues = 13,3 répétitions à 50 % du poids
        assertEquals(3 * 10 * .64 * 75 + 3 * (40 / 3.0) * .5 * 75, fr.pgragnic.force.ui.volOf(e), 1e-6)
        // tous les exercices de la table existent
        Volume.PART.keys.forEach { assertNotNull(it, Prog.EX[it]) }
    }

    // Charge montée par le coach ou à la main : le délai de 14 jours repart (Philippe, 11 décembre 2026 13 h 54)
    @Test fun hausseHorsProgressionRelanceLeDelai() {
        GearStore.g.value = base.copy(level = 1, obj = "muscle", born = 1974)
        val id = "floor"; Prog.computeLoads(emptyList(), st); val k0 = Prog.kgOf(id, 1, st)
        val k2 = GearStore.g.value.steps(Prog.toolOf(id)).filter { it > k0 + 1e-6 }[1]
        Prog.computeLoads(listOf(seance(0, id, k0, 12, 12), seance(14 * Prog.DAY, id, k2, 12, 12), seance(16 * Prog.DAY, id, k2, 12, 12)), st)
        assertEquals(k2, Prog.kgOf(id, 1, st), 1e-6)
        // baisse : date et raison gardées pour Progrès → Charges
        Prog.computeLoads(listOf(seance(0, id, k2, 8, 12), seance(2 * Prog.DAY, id, k2, 8, 12)), st)
        assertEquals(2 * Prog.DAY, Prog.baisses[id]!!.first); assertTrue("manquées" in Prog.baisses[id]!!.second)
    }

    // ---- Revue du 12 décembre 2026, fil « Séance » ----

    // B3 : côté des exercices alternés, une seule règle pour l'écran et la voix (bras levé ; décision du 13 novembre)
    @Test fun alterneMemeCotePourLaVoix() {
        val q = Phase("work", m = "alt", rt = 3.0, reps = 4, dur = 24.0)
        assertTrue(Prog.altRight(0)); assertFalse(Prog.altRight(1)); assertTrue(Prog.altSaidRight(0, "deadbug")); assertFalse(Prog.altSaidRight(0, "dbugw")); assertTrue(Prog.altSaidRight(1, "dbugw"))
        assertEquals("Droite", Prog.cueAt(q, 0.5)!!.second)
        assertEquals("Gauche", Prog.cueAt(q, 3.5)!!.second)
        assertEquals("Dernière. Gauche", Prog.cueAt(q, 7 * 3.0 + .5)!!.second)
        L.en = true; assertEquals("Right", Prog.cueAt(q, 0.5)!!.second); L.en = false
    }

    // B2 : série passée avec « Suivant » sans avoir tourné ni pré-remplie ni enregistrée
    @Test fun seriePasseeNonEnregistree() {
        assertFalse(fr.pgragnic.force.ui.Session.ranEnough(1.0, 40.0)); assertFalse(fr.pgragnic.force.ui.Session.ranEnough(10.0, 40.0))
        assertFalse(fr.pgragnic.force.ui.Session.ranEnough(14.0, 40.0)); assertFalse(fr.pgragnic.force.ui.Session.ranEnough(39.0, 40.0)); assertTrue(fr.pgragnic.force.ui.Session.ranEnough(40.0, 40.0))
        assertFalse(fr.pgragnic.force.ui.Session.ranEnough(3.0, 6.0)); assertTrue(fr.pgragnic.force.ui.Session.ranEnough(6.0, 6.0))
        val got = listOf(SetRec(10, 2), SetRec(9, 0))
        assertEquals(listOf(SetRec(10, 2), SetRec(12)), fr.pgragnic.force.ui.setsFaits(3, got, { it != 2 }, 12))
        assertTrue(fr.pgragnic.force.ui.setsFaits(3, emptyList(), { false }, 12).isEmpty())
    }

    // B7 : dépense comptée sur le temps réellement passé
    @Test fun kcalDuTempsPasse() {
        assertEquals(0.0, Prog.kcalOf(emptyMap(), 80.0), 1e-9)
        val P = Prog.phases(1, 0, "A", 45, st, emptyList())
        val tout = P.groupBy { it.k }.mapValues { e -> e.value.sumOf { it.dur } }
        assertEquals(Prog.sessKcal(P, 80.0), Prog.kcalOf(tout, 80.0), .2)
        assertTrue(Prog.kcalOf(tout.mapValues { it.value / 2 }, 80.0) < Prog.sessKcal(P, 80.0))
    }

    // D11 : montage de disques incomplet signalé, cas sans disque
    @Test fun montageDisques() {
        assertEquals("barre seule", Prog.montage(0.0, listOf(2.0 to 4)))
        assertEquals("2 kg par côté", Prog.montage(2.0, listOf(2.0 to 4)))
        assertEquals("2 kg par côté (incomplet)", Prog.montage(3.0, listOf(2.0 to 2)))
        assertEquals("barre seule (incomplet)", Prog.montage(5.0, emptyList()))
        assertEquals("2 × 5 kg par côté", Prog.montage(10.0, listOf(5.0 to 4)))
        L.en = true; assertEquals("2 kg per side (incomplete)", Prog.montage(3.0, listOf(2.0 to 2))); L.en = false
    }

    // D11 : isolation bloquée à 15 répétitions faute d'haltère plus lourd : ligne « reste à … » dans l'Historique
    @Test fun isolationBloqueeRaisonDite() {
        GearStore.g.value = base.copy(level = 1, dbMode = "fixed", fixed = listOf(4.0))
        val id = "revfly"; Prog.computeLoads(emptyList(), st); val k0 = Prog.kgOf(id, 1, st)
        var log = listOf<Entry>(); var r = 12
        for (i in 0 until 4) { log = log + seance(i * 3 * Prog.DAY, id, k0, r, r); Prog.computeLoads(log, st); r = Prog.isoReps(id) }
        assertEquals(15, r); assertEquals(k0, Prog.kgOf(id, 1, st), 1e-6)
        val l = Prog.ups[9 * Prog.DAY]!!.single(); assertTrue(l, l.startsWith("=") && "reste à" in l && "pas de charge plus lourde" in l)
    }

    // B14 : seules les 72 dernières heures comptent dans la récupération
    @Test fun recuperationSur72Heures() {
        val now = System.currentTimeMillis(); val h = 3_600_000L
        val recent = Entry(d = now - 10 * h, w = 1, s = "A", ex = listOf(ExRec("squat", "squat", 10.0, 10, done = 10)))
        val vieux = Entry(d = now - 80 * h, w = 1, s = "B", ex = listOf(ExRec("squat", "squat", 10.0, 10, done = 10)))
        assertEquals(listOf(recent), Recovery.recent(listOf(vieux, recent), now))
        assertEquals(Recovery.muscles(listOf(recent), emptyList()).R, Recovery.muscles(listOf(vieux, recent), emptyList()).R)
        assertEquals(Recovery.fatigueAt(now + 5 * h, listOf(recent), emptyList()), Recovery.fatigueAt(now + 5 * h, listOf(vieux, recent), emptyList()))
    }

    // C9 : jour de repos accepté avec le coach, pour la journée seulement
    @Test fun reposAccepteLeJourMeme() {
        assertTrue(ReposCoach.actif("2026-12-12", "2026-12-12"))
        assertFalse(ReposCoach.actif("2026-12-11", "2026-12-12"))
        assertFalse(ReposCoach.actif(null as String?, "2026-12-12"))
        assertFalse(ReposCoach.actif(null as android.content.Context?))
    }

    // B1 : séance en cours gardée puis reprise à l'identique, le jour même seulement
    @Test fun seanceSauvegardeeEtReprise() {
        val P = Prog.phases(1, 0, "A", 45, st, emptyList())
        P[3].dur = 77.0
        val back = Reprise.phasesOf(Reprise.phasesJson(P))
        assertEquals(P, back)
        assertEquals(P.indexOfFirst { it.next != null }.let { P[it].next }, back[P.indexOfFirst { it.next != null }].next)
        val e = Reprise.Etat("2026-12-12", 1, 0, "A", 5, 12.5, 300.0, mapOf("squat" to listOf(SetRec(10, 2))), setOf("squat#1"), mapOf("work" to 60.0), null, 1L)
        val e2 = kotlinx.serialization.json.Json.decodeFromString(Reprise.Etat.serializer(), kotlinx.serialization.json.Json.encodeToString(Reprise.Etat.serializer(), e))
        assertEquals(5, e2.pi); assertEquals(12.5, e2.pt, 1e-9); assertEquals(setOf("squat#1"), e2.ran); assertEquals(listOf(SetRec(10, 2)), e2.sets["squat"])
        assertTrue(Reprise.valable("2026-12-12", "2026-12-12")); assertFalse(Reprise.valable("2026-12-11", "2026-12-12"))
    }

    /** Série écourtée avec « Suivant » : comptée avec les répétitions faites (Philippe, 23 décembre 2026 : « Afficher la carte quand même ») */
    @Test fun repetitionsFaitesSerieEcourtee() {
        assertEquals(6, fr.pgragnic.force.ui.Session.repsFaites(12, false, 20.0, 40.0))
        assertEquals(0, fr.pgragnic.force.ui.Session.repsFaites(12, false, 2.0, 40.0))
        assertEquals(12, fr.pgragnic.force.ui.Session.repsFaites(12, false, 40.0, 40.0))
        assertEquals(25, fr.pgragnic.force.ui.Session.repsFaites(0, true, 25.4, 40.0))
    }

    /** Exercices au banc (Philippe, 24 décembre 2026 8 h 34) : remplacements seulement quand le banc est coché, assis seulement si le dos est ménagé. */
    @Test fun exercicesAuBanc() {
        val plat = base.copy(items = base.items + "bench"); val inc = plat.copy(items = plat.items + "incbench")
        for (id in listOf("bridge", "row1", "row2", "pull", "skull", "press")) assertEquals("sans banc", id, Prog.pick(id, base))
        for ((id, au) in listOf("bridge" to "hipthrust", "row1" to "benchrow", "pull" to "pullbench", "skull" to "skullbench")) assertEquals(au, Prog.pick(id, plat))
        assertEquals("banc plat : rowing penché gardé", "row2", Prog.pick("row2", plat)); assertEquals("chestrow", Prog.pick("row2", inc))
        assertEquals("dos en forme : debout", "press", Prog.pick("press", inc)); assertEquals("seatpress", Prog.pick("press", inc.copy(limits = setOf("dos"))))
        val poses = prog["POSES3"]!!.jsonObject
        for (id in listOf("hipthrust", "benchrow", "chestrow", "pullbench", "skullbench", "seatpress")) {
            assertTrue(id, Prog.EX.containsKey(id) && Prog.MAP.containsKey(id) && poses.containsKey(id)); assertTrue("$id : à éviter", Prog.EX[id]!!.avoid.isNotEmpty())
        }
        assertEquals("hip thrust : 1 haltère", 1, Prog.nDb("hipthrust")); assertTrue("skullbench" in Prog.ISO_DP)
    }
}
