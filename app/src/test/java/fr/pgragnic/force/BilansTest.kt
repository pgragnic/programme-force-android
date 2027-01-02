package fr.pgragnic.force

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Tests du bilan de période, de la décharge, du bilan automatique du lundi et de la semaine envoyée au coach
 *  (Philippe, 3 décembre 2026 21 h 27 : « Ajouter des tests sur le bilan de période, la décharge, le bilan du lundi et la semaine envoyée au coach. » Ok). */
class BilansTest {
    private val prog: JsonObject = Json.parseToJsonElement(File("src/main/assets/programme.json").readText()).jsonObject
    private val st = Settings()
    private val base = Gear(items = setOf("db", "mat", "wall"), level = 0, bw = 80.0, done = true)
    private val z: ZoneId = ZoneId.of("Europe/Paris")
    private val now = System.currentTimeMillis()

    @Before fun charge() { L.en = false; GearStore.g.value = base; Prog.apply(prog) }

    private fun ex(id: String, kg: Double, done: Int, target: Int, f: String = "Juste bien") = ExRec(id, id, kg, target, done = done, f = f)
    private fun at(date: String, h: Int, m: Int = 0) = LocalDate.parse(date).atTime(h, m).atZone(z).toInstant().toEpochMilli()

    // ---------- Bilan de période (Reeval) ----------

    @Test fun plateauQuatreSeancesMemeCharge() {
        val id = Prog.EX.keys.first { Prog.hasDb(it) }
        val same = (1..4).map { Entry(d = now - it * 5 * Prog.DAY, w = 8, s = "A", ex = listOf(ex(id, 10.0, 10, 10))) }
        assertTrue(Reeval.plateau(same, id, now))
        // charge qui change : pas de plateau
        val moved = same.mapIndexed { i, e -> e.copy(ex = listOf(ex(id, 10.0 + i, 10, 10))) }
        assertFalse(Reeval.plateau(moved, id, now))
        // séries ratées : pas de plateau
        assertFalse(Reeval.plateau(same.map { it.copy(ex = listOf(ex(id, 10.0, 6, 10))) }, id, now))
        // 3 séances seulement : pas encore de plateau
        assertFalse(Reeval.plateau(same.take(3), id, now))
        // séances de plus de 4 semaines : ignorées
        assertFalse(Reeval.plateau(same.map { it.copy(d = it.d - 30 * Prog.DAY) }, id, now))
    }

    @Test fun exerciceSauteTroisFoisChange() {
        val plan = Prog.sessEx(st.c, "A"); val id = plan.first()
        val sans = plan.filter { it != id }.map { ex(it, 0.0, 10, 10) }
        val log = (1..3).map { Entry(d = now - it * 6 * Prog.DAY, w = 8, s = "A", ex = sans) } +
            (1..3).map { Entry(d = now - it * 6 * Prog.DAY - 3_600_000L, w = 8, s = "B", ex = Prog.sessEx(st.c, "B").map { x -> ex(x, 0.0, 10, 10) }) }
        assertEquals(3, Reeval.skipped(log, id, now))
        val c = Reeval.evaluate(log, emptyList(), st, now).firstOrNull { it.from == id }
        assertNotNull(c); assertEquals("saute", c!!.sig); assertNotEquals(id, c.to)
    }

    @Test fun troisChangementsAuPlusParBilan() {
        val plan = Prog.sessEx(st.c, "A")
        assertTrue("séance A trop courte pour le test", plan.size > Reeval.MAX)
        val log = (1..6).map { Entry(d = now - it * Prog.DAY, w = 8, s = "A", ex = plan.map { x -> ex(x, 5.0, 3, 10) }) }
        val ch = Reeval.evaluate(log, emptyList(), st, now)
        assertEquals(Reeval.MAX, ch.size)
        // chaque exercice change une fois au plus, et jamais vers un exercice déjà touché
        val touched = ch.flatMap { listOfNotNull(it.from, it.to) }
        assertEquals(touched.size, touched.toSet().size)
    }

    @Test fun moinsDeSixSeancesPasDeBilan() {
        val id = Prog.sessEx(st.c, "A").first()
        val log = (1..5).map { Entry(d = now - it * Prog.DAY, w = 8, s = "A", ex = listOf(ex(id, 5.0, 3, 10))) }
        assertTrue(Reeval.evaluate(log, emptyList(), st, now).isEmpty())
    }

    @Test fun bilansGardesHuitAuPlus() {
        var g = base
        (1..10).forEach { g = Reeval.apply(g, emptyList(), it.toLong()) }
        assertEquals(8, g.bilans.size); assertEquals(3L, g.bilans.first().d)
    }

    // ---------- Décharge ----------

    /** Exercices qui sollicitent fortement au moins 3 muscles. */
    private fun lourds() = Prog.MAP.filter { (id, r) -> id in Prog.EX && r.count { it.value >= .5 } >= 3 }.keys.take(3)

    @Test fun dechargeApresDeuxSemainesSurchargees() {
        val ids = lourds(); assertTrue("pas d'exercice polyarticulaire", ids.isNotEmpty())
        // une grosse séance « Difficile » chaque jour pendant 3 semaines
        val log = (0 until 21).map { d -> Entry(d = now - d * Prog.DAY - 6 * 3_600_000L, w = 9, s = "A", f = "Difficile",
            ex = (ids + ids + ids).map { ex(it, 10.0, 10, 10, "Difficile") }) }
        assertTrue(Reeval.deloadDue(log, emptyList(), now, 9))
        // jamais deux semaines de décharge de suite
        GearStore.g.value = base.copy(dlWeeks = setOf(9))
        assertFalse(Reeval.deloadDue(log, emptyList(), now, 9))
    }

    @Test fun pasDeDechargeAvecUneSemaineSurchargeeSeulement() {
        val ids = lourds()
        // surcharge la dernière semaine seulement (il en faut 2 de suite)
        val log = (8 until 14).map { d -> Entry(d = now - d * Prog.DAY, w = 9, s = "A", f = "Difficile",
            ex = (ids + ids + ids).map { ex(it, 10.0, 10, 10, "Difficile") }) }
        assertFalse(Reeval.deloadDue(log, emptyList(), now, 9))
    }

    @Test fun pasDeDechargeAvecUnRythmeNormal() {
        val ids = lourds()
        val log = (0 until 21 step 3).map { d -> Entry(d = now - d * Prog.DAY, w = 9, s = "A", ex = listOf(ex(ids.first(), 10.0, 10, 10))) }
        assertFalse(Reeval.deloadDue(log, emptyList(), now, 9))
    }

    @Test fun semaineDeDechargeMoinsDeSeries() {
        GearStore.g.value = base.copy(dlWeeks = setOf(10))
        assertTrue(Prog.isDl(10)); assertFalse(Prog.isDl(11))
        assertTrue(Prog.W(10).s < Prog.W(11).s)
    }

    // ---------- Bilan automatique du lundi ----------

    @Test fun lundiDuBilan() {
        // lundi 7 décembre 2026 : bilan de la semaine du 30 novembre
        assertEquals(LocalDate.parse("2026-11-30"), CoachApi.lundiDuBilan(LocalDate.parse("2026-12-07")))
        // en cours de semaine (jeudi 3 décembre) ou le dimanche : toujours la dernière semaine complète
        assertEquals(LocalDate.parse("2026-11-23"), CoachApi.lundiDuBilan(LocalDate.parse("2026-12-03")))
        assertEquals(LocalDate.parse("2026-11-23"), CoachApi.lundiDuBilan(LocalDate.parse("2026-12-06")))
    }

    @Test fun seancesDuLundiAuDimanche() {
        val lundi = LocalDate.parse("2026-11-30")
        val log = listOf(
            Entry(d = at("2026-11-29", 23, 30), w = 8, s = "F"),   // dimanche d'avant : hors semaine
            Entry(d = at("2026-12-02", 12, 0), w = 8, s = "B"),
            Entry(d = at("2026-11-30", 0, 15), w = 8, s = "A"),    // lundi juste après minuit : dedans
            Entry(d = at("2026-12-06", 23, 50), w = 8, s = "C"),   // dimanche soir : dedans
            Entry(d = at("2026-12-07", 0, 10), w = 9, s = "D"))    // lundi suivant : hors semaine
        assertEquals(listOf("A", "B", "C"), CoachApi.seancesDeLaSemaine(log, lundi, z).map { it.s })
        assertTrue(CoachApi.seancesDeLaSemaine(log, LocalDate.parse("2026-11-16"), z).isEmpty())
    }

    @Test fun demandeDuBilanListeLesSeances() {
        val lundi = LocalDate.parse("2026-11-30")
        val faites = listOf(Entry(d = at("2026-11-30", 12, 0), w = 8, s = "A"), Entry(d = at("2026-12-02", 18, 0), w = 8, s = "B", f = "Difficile"))
        val q = CoachApi.demandeBilan(lundi, faites, z)
        assertTrue(q, q.contains("30 nov") && q.contains("6 déc"))
        // sans lettre de séance (revue du 12 décembre 2026, point C8) : rang dans la semaine
        assertTrue(q, q.contains("séance 1") && q.contains("séance 2 (Difficile)") && !q.contains("séance A"))
        L.en = true
        val e = CoachApi.demandeBilan(lundi, faites, z)
        assertTrue(e, e.startsWith("Give me the review") && e.contains("workout 1") && !e.contains("workout A"))
        L.en = false
    }

    // ---------- Semaine envoyée au coach ----------

    @Test fun semaineEnCoursEnvoyeeAuCoach() {
        val s = Settings(c = 1, w = 9)
        val log = listOf(
            Entry(d = at("2026-12-02", 18, 0), c = 1, w = 9, s = "C"),
            Entry(d = at("2026-11-30", 12, 0), c = 1, w = 9, s = "A"),
            Entry(d = at("2026-11-27", 12, 0), c = 1, w = 8, s = "B"))   // semaine précédente : pas comptée
        val j = CoachApi.semaineEnCours(log, s, z)
        val faites = j["seances_faites"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("A", "C"), faites.map { it["seance"]!!.jsonPrimitive.content })
        assertEquals("2026-11-30", faites[0]["date"]!!.jsonPrimitive.content)
        val restantes = j["seances_restantes"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(Prog.sess(1).keys.filter { it != "A" && it != "C" }, restantes)
        assertTrue("B" in restantes)
    }

    @Test fun semaineVideToutesLesSeancesRestent() {
        val j = CoachApi.semaineEnCours(emptyList(), Settings(c = 1, w = 10), z)
        assertTrue(j["seances_faites"]!!.jsonArray.isEmpty())
        assertEquals(Prog.sess(1).keys.toList(), j["seances_restantes"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    // ---------- Charges de départ ----------

    @Test fun chargeDeDepartPlafonneeEtIsolationPlusLegere() {
        // 80 kg, débutant : l'oiseau démarrait à 4,8 kg (6 % du poids), il démarre au plus à la charge prévue (2,8 kg)
        GearStore.g.value = Gear(items = setOf("db", "mat", "wall"), level = 0, bw = 80.0, done = true)
        assertTrue(Prog.startLoad("revfly") <= 2.8 + 1e-6)
        assertTrue(Prog.startLoad("skull") <= 3.8 + 1e-6)
        // confirmé : toujours plafonné
        GearStore.g.value = Gear(items = setOf("db", "mat", "wall"), level = 2, bw = 80.0, done = true)
        assertTrue(Prog.startLoad("revfly") <= 2.8 + 1e-6)
        // élévations latérales (pas de charge prévue) : plus légères que le curl, qui garde 6 %
        assertTrue(Prog.startLoad("lateral") < Prog.startLoad("curl"))
    }

    // ---------- Nom de la semaine et titre d'une séance adaptée ----------

    @Test fun nomDeLaSemaineExplicite() {
        assertEquals("Semaine 1/4 · charges modérées", Prog.weekLabel(8))
        assertEquals("Semaine 3/4 · descente lente", Prog.weekLabel(10))
        assertEquals("Semaine 1/4 · charges modérées", Prog.weekLabel(12))
        GearStore.g.value = base.copy(dlWeeks = setOf(9))
        assertEquals("Semaine de décharge · récupération", Prog.weekLabel(9))
    }

    @Test fun titreRecalculeAPartirDeLaMoitie() {
        val o = listOf("a", "b", "c", "d", "e", "f")
        assertTrue(Recup.moitieRemplacee(o, listOf("x", "y", "z", "d", "e", "f")))
        assertFalse(Recup.moitieRemplacee(o, listOf("x", "y", "c", "d", "e", "f")))
        // séance du haut du corps : titre « Haut · … »
        val haut = Prog.MAP.filter { (id, r) -> id in Prog.EX && r.any { it.value >= .7 } && r.filter { it.value >= .7 }.keys.all { it in setOf("Pectoraux", "Épaules", "Dos") } }.keys.take(3).toList()
        assertTrue(Recup.titre(haut), Recup.titre(haut).startsWith("Haut · "))
        val bas = Prog.MAP.filter { (id, r) -> id in Prog.EX && r.any { it.value >= .7 } && r.filter { it.value >= .7 }.keys.all { it in setOf("Fessiers", "Quadriceps", "Ischios") } }.keys.take(3).toList()
        assertTrue(Recup.titre(bas), Recup.titre(bas).startsWith("Bas · "))
    }

    @Test fun pauseLongueRelevee() {
        assertEquals(120, Prog.pauseOf("squat", 60, "muscle"))
        assertEquals(120, Prog.pauseOf("squat", 60, "forme"))
        assertEquals(60, Prog.pauseOf("squat", 45, "muscle"))
        assertEquals(75, Prog.pauseOf("curl", 60, "muscle"))
        assertEquals(60, Prog.pauseOf("plank", 60, "forme"))
    }

    @Test fun priseDeMuscleUneSerieDePlusSurLesGrosExercices() {
        GearStore.g.value = base.copy(obj = "muscle")
        assertTrue(Prog.gros("squat")); assertFalse(Prog.gros("curl")); assertFalse(Prog.gros("plank"))
        assertEquals(1, Prog.extraSets("squat", 8))
    }

    @Test fun numeroEtTitreDeSeance() {
        GearStore.g.value = base.copy(obj = "muscle", level = 1, perWeek = 6)
        val log = listOf(Entry(d = 1L, c = 1, w = 8, s = "A"), Entry(d = 3L, c = 1, w = 8, s = "F"), Entry(d = 2L, c = 1, w = 8, s = "B"))
        assertEquals(3, Prog.numSeance(1, 8, "F", log))   // séance faite : son rang
        assertEquals(4, Prog.numSeance(1, 8, "D", log))   // la suivante
        assertEquals(2, Prog.rang(log[2], log))
        assertEquals("Séance 4/6 · Prise de muscle · Intermédiaire", Prog.titreSeance(4))
    }

    @Test fun seanceEnPlus() {
        GearStore.g.value = base.copy(obj = "muscle", level = 1, perWeek = 6)
        val log = "ABCDEF".mapIndexed { i, c -> Entry(d = i + 1L, c = 1, w = 8, s = c.toString()) }
        assertEquals("Séance en plus · Prise de muscle · Intermédiaire", Prog.titreSeance(Prog.numProchaine(1, 8, "A", log)))
        assertEquals("Séance 3/6 · Prise de muscle · Intermédiaire", Prog.titreSeance(Prog.numProchaine(1, 8, "C", log.take(2))))
    }

    @Test fun recuperationStableEntreDeuxActualisations() {
        val now = System.currentTimeMillis()
        val e = Entry(d = now - 3_600_000, w = 0, s = "A", ex = listOf(ExRec("plank", "plank", 0.0, 15, done = 15, sets = List(4) { SetRec(15, 0) })))
        Store.log.value = listOf(e); Recup.refresh()
        val a = Recup.etat(now)
        assertSame(a, Recup.etat(now + 14 * 60_000L))          // la séance démarrée est celle affichée
        val b = Recup.etat(now + 16 * 60_000L); assertNotSame(a, b)   // au-delà de 15 min : refait
        val v = Store.ver.value; Recup.refresh()
        assertTrue(Store.ver.value > v); assertNotSame(b, Recup.etat(now + 16 * 60_000L))
        Store.log.value = emptyList()
        assertEquals(100, Recup.etat(now + 16 * 60_000L).R["Abdos"])   // séance supprimée : refait aussitôt
        Recup.refresh()
    }

    @Test fun remplacantIsolationApresLesGrosExercices() {
        // séance du 11 décembre : le curl marteau remplace le rowing, en tête de séance
        val l = listOf("hammer", "sldl", "floor", "kbgoblet", "press", "plank")
        assertEquals(listOf("sldl", "floor", "kbgoblet", "press", "hammer", "plank"), Recup.range(l, setOf("hammer")))
        assertEquals(l, Recup.range(l, emptySet()))
        assertEquals(listOf("hammer", "plank"), Recup.range(listOf("hammer", "plank"), setOf("hammer")))
    }

    @Test fun avantBrasDouziemeMuscleEtFinition() {
        assertEquals(12, Recovery.MUS.size); assertTrue(Finition.IDS.all { it in Prog.EX && Prog.raw["POSES3"]!!.jsonObject.containsKey(it) })
        Store.log.value = emptyList(); GearStore.g.value = base; Recup.refresh()
        val w = Prog.LEGACY; val sr = Settings(c = 1, w = w, s = "B"); fun ordre() = Prog.orderEx(1, "B", w, sr)
        val sans = ordre(); assertTrue(sans.none { it in Finition.IDS })
        // activée : à la fin de la séance, 2 séries chacun, séance non considérée comme adaptée
        GearStore.g.value = base.copy(avantBras = true)
        assertEquals(sans + Finition.IDS, ordre())
        val P = Prog.phases(1, w, "B", 45, sr, emptyList())
        Finition.IDS.forEach { id -> assertEquals(2, P.count { it.k == "work" && it.ex == id }) }
        assertEquals(Prog.sess(1)["B"]!!.warm.map { (Prog.WU[it]!![1] as JsonPrimitive).content }, P.filter { it.k == "warm" }.map { it.n })
        // durée plafonnée : la finition reste, les autres exercices perdent des séries
        GearStore.g.value = base.copy(avantBras = true, maxMin = 30)
        assertTrue(Prog.phases(1, w, "B", 45, sr, emptyList()).mapNotNull { it.ex }.containsAll(Finition.IDS))
        GearStore.g.value = base.copy(avantBras = true)
        // avant-bras fatigués : pas de finition ; coude à ménager : non plus
        fun e(h: Long, vararg id: String) = Entry(d = System.currentTimeMillis() - h * 3_600_000, w = 0, s = "A", ex = id.map { ExRec(it, it, 4.0, 12, done = 12, sets = List(4) { SetRec(12, 0) }) })
        Store.log.value = listOf(e(1, "revcurl", "wristcurl")); assertTrue(ordre().none { it in Finition.IDS })
        Store.log.value = emptyList(); GearStore.g.value = base.copy(avantBras = true, limits = setOf("coude")); assertTrue(ordre().none { it in Finition.IDS })
        // travail indirect compté, jamais « peu travaillé », jamais remplaçant « Récup »
        GearStore.g.value = base; Store.log.value = listOf(e(1, "hammer", "row1")); assertTrue(Recup.etat().R["Avant-bras"]!! in 50..79)
        val j = List(8) { e(it * 48L + 1, "squat", "floor", "press", "crunch") }; assertFalse("Avant-bras" in Balance.compute(j).low)
        assertTrue(Prog.EX.keys.none { id -> id !in Finition.IDS && (Prog.MAP[id]?.get("Avant-bras") ?: 0.0) >= .7 })
        Store.log.value = listOf(e(1, "floor", "press", "ohtri", "row2", "superman", "squat", "calf", "crunch", "rdl"))
        assertTrue(Recup.plan(1, listOf("squat", "lunge", "rdl", "bridge", "calf", "plank")).none { it.to in Finition.IDS })
        Store.log.value = emptyList(); Recup.refresh()
    }

    @Test fun reposQuandAucunExerciceNEstPret() {
        // seuls quadriceps et ischios prêts : tous leurs exercices travaillent aussi les fessiers (Philippe, 10 décembre 2026 13 h 49)
        val z = java.time.ZoneId.systemDefault(); val now = System.currentTimeMillis()
        Store.log.value = listOf(Entry(d = now - 60_000, w = 0, s = "A", ex = listOf("floor", "press", "ohtri", "curl", "row2", "superman", "bridge", "calf", "crunch").map {
            ExRec(it, it, 0.0, 12, done = 12, sets = List(4) { SetRec(12, 0) }) }))
        val R = Recup.etat().R; assertTrue("$R", R["Quadriceps"]!! > Recup.READY && R["Fessiers"]!! <= Recup.READY)
        val ex = listOf("squat", "lunge", "rdl", "bridge", "calf", "plank")
        assertTrue(Recup.repos(Recup.plan(1, ex)))
        val t = Recup.reprise(1, ex, Store.log.value, emptyList(), now)!!
        val p = Recup.plan(1, ex, Recovery.at(t, Store.log.value, emptyList()))
        assertFalse(Recup.repos(p)); assertTrue(ex.size - p.count { it.kind == "drop" } >= Recup.MIN_EX)
        assertTrue(java.time.Instant.ofEpochMilli(t).atZone(z).toLocalDate() > java.time.Instant.ofEpochMilli(now).atZone(z).toLocalDate())   // séance déjà faite : pas avant demain
        // rappel de séance : rien un jour de repos, envoyé quand les muscles sont prêts
        val sr = Settings(c = 1, w = Prog.LEGACY, s = "B")
        assertTrue(Recup.jourDeRepos(sr, Store.log.value, emptyList()))
        Store.log.value = emptyList()
        assertFalse(Recup.jourDeRepos(sr, emptyList(), emptyList()))
        assertFalse(Recup.repos(Recup.plan(1, ex)))
        fun a(j: Int, h: Int) = java.time.LocalDate.of(2026, 12, j).atTime(h, 0).atZone(z).toInstant().toEpochMilli()
        assertEquals("aujourd'hui vers 18 h", Recup.quand(a(10, 18), a(10, 14)))
        assertEquals("demain matin", Recup.quand(a(10, 23), a(10, 14))); assertEquals("demain matin", Recup.quand(a(11, 3), a(10, 14)))
        assertEquals("demain après-midi", Recup.quand(a(11, 14), a(10, 14))); assertEquals("samedi matin", Recup.quand(a(12, 8), a(10, 14)))
    }

    @Test fun messageRaccourcieSeulementParLaDuree() {
        Store.log.value = emptyList(); GearStore.g.value = base.copy(maxMin = 20)
        val n = { l: Boolean -> Prog.phases(1, Prog.LEGACY, "A", 45, st, emptyList(), limite = l).count { it.k == "work" } }
        assertTrue(n(true) < n(false))
        GearStore.g.value = base.copy(maxMin = 240); assertEquals(n(false), n(true))
    }

    @Test fun echauffementEtEtirementsSuiventLaSeanceAdaptee() {
        // séance de jambes devenue rowing, curl, mollets, dead bug, jambes fatiguées (Philippe, 10 décembre 2026)
        val R = Recovery.MUS.associateWith { 100 } + mapOf("Fessiers" to 56, "Quadriceps" to 79, "Lombaires" to 67, "Épaules" to 62)
        val ex = listOf("row1", "curl", "calf1", "dbugw"); val ow = listOf("bwsquat", "hinge", "lungev"); val oc = listOf("stquad", "stham", "stlat")
        assertEquals(listOf("circle", "birddog", "rowv"), Echauf.warm(ow, ex, R, emptySet()))
        val c = Echauf.cool(oc, ex)
        assertEquals("$c", 3, c.toSet().size); assertEquals("$c", "stlat", c[0]); assertFalse("$c", "stquad" in c)
        // dos à ménager : pas de rowing à vide ; jamais de geste à vide sur un muscle fatigué
        assertFalse("rowv" in Echauf.warm(ow, ex, R, setOf("dos")))
        assertTrue(Echauf.warm(ow, listOf("press", "floor"), R, emptySet()).none { it in ow || it == "pressv" })
        // toujours 3 mouvements différents et connus du programme, pour toutes les séances du programme
        Prog.sess(1).forEach { (_, s) ->
            val w = Echauf.warm(s.warm, s.ex, emptyMap(), emptySet()); val e = Echauf.cool(s.cool, s.ex)
            assertEquals("$w", s.warm.size, w.toSet().size); assertTrue("$w", w.all { it in Prog.WU })
            assertEquals("$e", s.cool.size, e.toSet().size); assertTrue("$e", e.all { it in Prog.COOLN })
        }
        // séance non adaptée : listes du programme gardées
        Store.log.value = emptyList(); Recup.refresh(); GearStore.g.value = base.copy(perWeek = 6)
        val s = Prog.sess(1)["E"]!!; val P = Prog.phases(1, Prog.LEGACY, "E", 45, st, emptyList())
        assertEquals(s.warm.map { (Prog.WU[it]!![1] as JsonPrimitive).content }, P.filter { it.k == "warm" }.map { it.n })
        // séance adaptée : l'échauffement du lecteur change avec les exercices
        Store.log.value = listOf(Entry(d = System.currentTimeMillis() - 3_600_000, w = 0, s = "A", ex = listOf("squat", "lunge", "bridge").map {
            ExRec(it, it, 0.0, 12, done = 12, sets = List(4) { SetRec(12, 0) }) }))
        val Q = Prog.phases(1, Prog.LEGACY, "E", 45, st, Store.log.value)
        val n = Q.filter { it.k == "warm" }.map { it.n }
        assertEquals("$n", 3, n.size); assertFalse("$n", "Squat sans charge" in n); assertFalse("$n", "Fente arrière sans charge" in n)
        assertEquals(3, Q.count { it.k == "cool" })
        Store.log.value = emptyList()
    }

    /** Fessiers à 73 %, quadriceps et ischios prêts (captures de Philippe, 24 décembre 2026 11 h 57) : muscle en appui à 60 %, muscle visé à 80 %. */
    @Test fun muscleEnAppuiNeBloquePlus() {
        fun etat(fessiers: Int, quadri: Int = 85) = Recovery.State(Recovery.MUS.associateWith { when (it) { "Fessiers" -> fessiers; "Quadriceps" -> quadri; else -> 90 } }, emptyMap(), 0.0, emptyMap())
        val jambes = listOf("sldlbw", "squat", "fwdlunge")
        jambes.forEach { assertNull(it, Recup.bloque(it, etat(73))); assertNull(it, Recup.bloque(it, etat(60))); assertEquals(it, "Fessiers" to 59, Recup.bloque(it, etat(59))) }
        for (id in listOf("bridge", "hipthrust")) assertEquals("fessiers visés", "Fessiers" to 73, Recup.bloque(id, etat(73)))
        assertEquals("muscle visé", "Quadriceps" to 80, Recup.bloque("squat", etat(90, 80)))
        assertTrue(Recup.plan(1, jambes + "calf1", etat(73)).isEmpty())
        assertEquals("bridge", Recup.plan(1, jambes + "bridge", etat(73)).single().id)
    }

    /** « Je me sens prêt » : pour la journée, jusqu'à la prochaine séance qui travaille le muscle. */
    @Test fun jeMeSensPret() {
        val z = java.time.ZoneId.systemDefault(); val midi = java.time.LocalDate.now(z).atTime(12, 0).atZone(z).toInstant().toEpochMilli()
        fun e(d: Long, id: String) = Entry(d = d, w = 0, s = "A", ex = listOf(ExRec(id, id, 0.0, 12, done = 12, sets = List(4) { SetRec(12, 0) })))
        val avant = listOf(e(midi - 3_600_000, "bridge"))
        try {
            Ressenti.set("Fessiers", true, midi)
            assertEquals(setOf("Fessiers"), Ressenti.muscles(avant, midi + 60_000))
            val s = Ressenti.sur(Recovery.State(mapOf("Fessiers" to 0, "Dos" to 50), emptyMap(), 0.0, mapOf("Fessiers" to 20), mapOf("Fessiers" to 2.0)), avant, midi + 60_000)
            assertEquals(81, s.R["Fessiers"]); assertEquals(50, s.R["Dos"]); assertFalse(s.over("Fessiers")); assertNull(Recup.bloque("bridge", s))
            assertTrue("séance de fessiers ensuite", Ressenti.muscles(avant + e(midi + 3_600_000, "squat"), midi + 7_200_000).isEmpty())
            assertEquals("séance sans fessiers", setOf("Fessiers"), Ressenti.muscles(avant + e(midi + 3_600_000, "curl"), midi + 7_200_000))
            assertTrue("le lendemain", Ressenti.muscles(avant, midi + 24 * 3_600_000).isEmpty())
        } finally { Ressenti.set("Fessiers", false, midi) }
        assertTrue(Ressenti.muscles(avant, midi + 60_000).isEmpty())
    }

    @Test fun seanceAdapteeAuMoinsQuatreExercices() {
        // seuls biceps, abdos, mollets et ischios sont prêts : la séance de jambes garde 4 exercices, quitte à reprendre un muscle prêt
        val now = System.currentTimeMillis()
        Store.log.value = listOf(Entry(d = now - 3_600_000, w = 0, s = "A", ex = listOf("squat", "lunge", "floor", "press", "ohtri", "superman").map {
            ExRec(it, it, 0.0, 12, done = 12, sets = List(4) { SetRec(12, 0) }) }))
        val R = Recup.etat().R
        listOf("Fessiers", "Quadriceps", "Pectoraux", "Dos", "Épaules", "Triceps", "Lombaires").forEach { assertTrue("$it ${R[it]}", R[it]!! <= Recup.READY) }
        fun prim(id: String) = (Prog.MAP[id] ?: emptyMap()).filter { it.value >= .7 }.keys
        val s = Recup.apply(1, listOf("sldl", "fwdlunge", "squat", "bridge", "calf1", "dbugw"))
        assertEquals("$s", 4, s.size)
        assertTrue("$s", "calf1" in s && "dbugw" in s)
        s.forEach { id -> prim(id).forEach { m -> assertTrue("$id $m ${R[m]}", R[m]!! > Recup.READY) } }
        Recovery.MUS.forEach { m -> assertTrue("$s $m", s.count { m in prim(it) } <= Recup.MAX_PAR_MUSCLE) }
        assertEquals("$s", 1, s.count { "Mollets" in prim(it) })
        // séance d'origine plus courte : pas allongée
        assertTrue(Recup.apply(1, listOf("squat", "calf1")).size <= 2)
        Store.log.value = emptyList()
    }

    @Test fun remplacantRecupNeSurchargePasLaSeance() {
        // abdos fatigués par la séance d'aujourd'hui : le gainage de la séance est remplacé par du gainage sur d'autres muscles,
        // ou par un exercice dont les muscles ne sont pas déjà travaillés (pas de pompes en plus, pas de triceps), sinon retiré
        val now = System.currentTimeMillis()
        Store.log.value = listOf(Entry(d = now - 3_600_000, w = 0, s = "A", ex = listOf("plank", "crunchbw", "deadbug").map {
            ExRec(it, it, 0.0, 15, done = 15, sets = List(4) { SetRec(15, 0) }) }))
        val garde = listOf("pushup", "row1", "squat", "calf")   // 4 exercices gardés : pas de complément (Recup.MIN_EX)
        val ex = garde + listOf("plank", "deadbug")
        val plan = Recup.plan(1, ex)
        assertTrue(plan.isNotEmpty())
        val deja = Recup.sollicitation(garde)
        plan.filter { it.kind == "swap" }.forEach { ch ->
            val prim = (Prog.MAP[ch.to!!] ?: emptyMap()).filter { it.value >= .7 }.keys
            assertTrue("${ch.id} → ${ch.to}", Recup.famille(ch.to) == "gainage" || prim.none { (deja[it] ?: 0.0) >= Recup.DEJA })
            assertFalse("${ch.to}", "Abdos" in prim)
        }
        Store.log.value = emptyList()
    }

    // ---------- Revue du 12 décembre 2026 (D2, D3, D5, D6, D7, D8) ----------

    @Test fun rateToleranceUneRepetition() {
        val id = Prog.EX.keys.first { Prog.hasDb(it) && it !in Prog.ISO_DP }
        fun log(done: Int) = (1..3).map { Entry(d = now - it * 2 * Prog.DAY, w = 8, s = "A", ex = listOf(ex(id, 10.0, done, 10))) }
        assertFalse(Reeval.failed(log(9), id))    // objectif − 1 : toléré, comme la progression des charges
        assertTrue(Reeval.failed(log(8), id))
        // isolation : même règle
        fun iso(done: Int) = (1..3).map { Entry(d = now - it * 2 * Prog.DAY, w = 8, s = "A", ex = listOf(ex("curl", 7.8, done, 13))) }
        assertFalse(Reeval.failed(iso(12), "curl")); assertTrue(Reeval.failed(iso(11), "curl"))
    }

    @Test fun plateauIsolationRepetitionsGagnees() {
        assertTrue("curl" in Prog.ISO_DP && Prog.hasDb("curl"))
        // 12 → 15 répétitions à même charge : progression, pas plateau
        val monte = (1..4).map { Entry(d = now - it * 5 * Prog.DAY, w = 8, s = "A", ex = listOf(ex("curl", 7.8, 16 - it, 16 - it))) }
        assertFalse(Reeval.plateau(monte, "curl", now))
        // bloqué à 15 répétitions, même charge : plateau
        val bloque = (1..4).map { Entry(d = now - it * 5 * Prog.DAY, w = 8, s = "A", ex = listOf(ex("curl", 7.8, 15, 15))) }
        assertTrue(Reeval.plateau(bloque, "curl", now))
    }

    @Test fun plateauIgnoreLaDecharge() {
        val id = Prog.EX.keys.first { Prog.hasDb(it) && it !in Prog.ISO_DP }
        val same = (1..4).map { Entry(d = now - it * 5 * Prog.DAY, w = 8, s = "A", ex = listOf(ex(id, 10.0, 10, 10))) }
        val dl = Entry(d = now - 2 * Prog.DAY, w = 7, s = "A", ex = listOf(ex(id, 8.0, 8, 8)))
        assertTrue(Reeval.plateau(same + dl, id, now))
    }

    @Test fun elastiquesEnNiveaux() {
        assertTrue(Charges.bande("bandrow")); assertFalse(Charges.bande("curl"))
        assertEquals("niveau 2/3", Prog.loadTxt("bandrow", 2.0))
        // nombre d'haltères affiché (Philippe, 19 décembre 2026 : « 1x9,8 », « Ok ») ; barre en charge totale
        assertEquals("2 × 7,8 kg", Prog.loadTxt("calf", 7.8).replace('\u00A0', ' '))
        assertEquals("1 × 9,8 kg", Prog.loadTxt("calf1", 9.8).replace('\u00A0', ' '))
        assertEquals("1 × 12 kg", Prog.loadTxt("kbcalf", 12.0).replace('\u00A0', ' '))
        assertEquals("20 kg", Prog.loadTxt("bbrow", 20.0).replace('\u00A0', ' '))
        val e = Entry(d = now - Prog.DAY, w = 8, s = "A", ex = listOf(ExRec("bandrow", "bandrow", 2.0, 12, sets = List(3) { SetRec(12) }, done = 12)))
        assertEquals(3 * 12 * 2 * Volume.KG_NIVEAU, fr.pgragnic.force.ui.volOf(e, null), 1e-6)   // 5 kg par niveau dans le volume
        val l = Charges.lignes(listOf(e.copy(d = now - 10 * Prog.DAY, ex = listOf(e.ex[0].copy(kg = 1.0))), e), now).single()
        assertEquals(1, l.hausses); assertEquals(Charges.Etat.HAUSSE, l.etat)
    }

    private fun sys(date: String, h: Int) = LocalDate.parse(date).atTime(h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun seance(d: Long, kg: Double = 7.8, w: Int = 8) = Entry(d = d, w = w, s = "A", kcal = 100.0,
        ex = listOf(ExRec("curl", "curl", kg, 12, sets = List(3) { SetRec(12) }, done = 12)))

    @Test fun bilanSemaineComparaisonEtSemaineComplete() {
        GearStore.g.value = base.copy(perWeek = 2)
        val mardi = sys("2026-12-08", 20)
        // semaine dernière : lundi, puis jeudi (après le même moment de la semaine) ; cette semaine : lundi et mardi
        val log = listOf(seance(sys("2026-11-30", 18)), seance(sys("2026-12-03", 18)), seance(sys("2026-12-07", 18)), seance(sys("2026-12-08", 7)))
        val b = fr.pgragnic.force.ui.Bilan.auto(log, emptyList(), st, mardi)
        assertEquals("Semaine complète, bravo", b.title)
        assertTrue(b.lines.joinToString(), b.lines.any { it.startsWith("Séances : 2 sur 2 cette semaine.") })
        // 2 séances contre 1 au même moment de la semaine dernière : 6 séries de travail, +3 (en séries depuis le 19 décembre 2026)
        assertTrue(b.lines.joinToString(), b.lines.any { it.startsWith("Séries de travail : 6 (+3 ") })
        // plus de lettres de séance
        assertTrue(b.lines.none { it.contains("(A") || it.contains(": A ") })
        GearStore.g.value = base.copy(perWeek = 4)
        assertEquals("Bonne semaine en cours", fr.pgragnic.force.ui.Bilan.auto(log, emptyList(), st, mardi).title)
    }

    @Test fun bilanSemaineApresDechargePasDeHausse() {
        val mardi = sys("2026-12-08", 20)
        val log = listOf(seance(sys("2026-11-23", 18)), seance(sys("2026-12-01", 18), 6.8, w = 7), seance(sys("2026-12-07", 18)))
        val b = fr.pgragnic.force.ui.Bilan.auto(log, emptyList(), st, mardi)
        assertTrue(b.lines.joinToString(), b.lines.none { it.startsWith("Charges en hausse") })
        // une vraie hausse reste signalée
        val up = fr.pgragnic.force.ui.Bilan.auto(log + seance(sys("2026-12-08", 7), 8.8), emptyList(), st, mardi)
        assertTrue(up.lines.joinToString(), up.lines.any { it.startsWith("Charges en hausse") && it.replace('\u00A0', ' ').let { s -> s.contains("7,8 kg → ") && s.contains("8,8 kg") } })
    }

    @Test fun depensePoidsDuProfil() {
        assertEquals(80.0, fr.pgragnic.force.ui.Kcal.bwNow(emptyList()), 1e-6)   // poids du profil, plus 74 kg d'office
        assertEquals(70.0, fr.pgragnic.force.ui.Kcal.bwNow(listOf(seance(now - Prog.DAY).copy(bw = 70.0))), 1e-6)
        GearStore.g.value = base.copy(bw = null)
        assertEquals(74.0, fr.pgragnic.force.ui.Kcal.bwNow(emptyList()), 1e-6)
        GearStore.g.value = base
        val d = DayRec(LocalDate.now().toString(), steps = 10000)
        assertEquals(10000 * base.stride() / 1000 * 0.5 * 80, fr.pgragnic.force.ui.Kcal.day(d, emptyList()).toDouble(), 1.0)
        assertEquals("≈ 30 kcal", fr.pgragnic.force.ui.Kcal.kr(30.0).replace('\u202f', ' ').replace('\u00a0', ' '))
    }

    @Test fun equilibrePaireEtPriseDeMuscle() {
        val pousse = Prog.MAP.entries.first { (id, r) -> id in Prog.EX && (r["Pectoraux"] ?: 0.0) >= .7 && (r["Dos"] ?: 0.0) == 0.0 && (r["Biceps"] ?: 0.0) == 0.0 }.key
        val log = (1..6).map { Entry(d = now - it * 2 * Prog.DAY, w = 8, s = "A", ex = listOf(ExRec(pousse, pousse, 10.0, 10, sets = List(3) { SetRec(10) }, done = 10))) }
        val r = Balance.compute(log, 28, now)
        val pp = r.pairs.first { it.id == "pp" }
        assertEquals(1, pp.state); assertTrue("Dos" in pp.lag)   // tirage en retard
        // prise de muscle : grands muscles sous 10 séries par semaine rattrapés, avec 2 semaines d'historique seulement
        val m = Prog.mondayOf(now); val vieux = log + Entry(d = m - 20 * Prog.DAY, w = 8, s = "A", ex = listOf(ExRec(pousse, pousse, 10.0, 10, done = 10)))
        val r2 = Balance.compute(vieux, 14, m)
        assertEquals(Balance.GRANDS.filter { (r2.sets[it] ?: 0.0) < Balance.VOLUME_MUSCLE }, Balance.grandsEnRetard(vieux, m, "muscle", r2))
        assertTrue(Balance.grandsEnRetard(vieux, m, "muscle", r2).isNotEmpty())
        assertTrue(Balance.grandsEnRetard(vieux, m, "force", r2).isEmpty())
        assertTrue(Balance.grandsEnRetard(log.filter { it.d >= m - 14 * Prog.DAY }, m, "muscle", r2).isEmpty())
    }

    /** L'oiseau est du tirage ; tirage en retard sur 4 semaines rattrapé même si les 2 semaines avant lundi ne le montrent pas (Philippe, 2 janvier 2027). */
    @Test fun arriereDEpauleEtTirageSurQuatreSemaines() {
        fun e(d: Long, vararg id: String) = Entry(d = d, w = 8, s = "A", ex = id.map { ExRec(it, it, 10.0, 10, sets = List(3) { SetRec(10) }, done = 10) })
        fun pp(l: List<Entry>) = Balance.compute(l, 28, now).pairs.first { it.id == "pp" }
        val sans = pp((1..4).map { e(now - it * 2 * Prog.DAY, "floor", "row1") }); val avec = pp((1..4).map { e(now - it * 2 * Prog.DAY, "floor", "row1", "revfly") })
        assertEquals("poussée inchangée avec l'oiseau", sans.va, avec.va, 1e-6); assertTrue(avec.vb > sans.vb)
        // déséquilibre ancien, hors des 2 semaines avant lundi
        val m = Prog.mondayOf(now); GearStore.g.value = base.copy(obj = "force")
        Store.log.value = (15L..19L).map { e(m - it * Prog.DAY, "floor", "press") }
        assertEquals(0, Balance.weekRes().pairs.first { it.id == "pp" }.state); assertTrue(Balance.tirage4)
        assertTrue(Balance.boost("row1") && Balance.boost("curl")); assertFalse(Balance.boost("floor"))
        // prise de muscle : une série en plus au plus
        GearStore.g.value = base.copy(obj = "muscle"); assertEquals(1, Prog.extraSets("row1", 1)); assertEquals(1, Prog.extraSets("curl", 1))
        GearStore.g.value = base; Store.log.value = emptyList()
    }
}
