package fr.pgragnic.force

/**
 * Équilibre musculaire (Philippe, 14 novembre : « Ça m'intéresserait aussi de savoir si les muscles sont utilisés de façon équilibrée »).
 * Séries pondérées par le rôle de chaque muscle (Prog.MAP) sur les 4 dernières semaines, comparées par paires antagonistes.
 */
object Balance {
    class Pair(val id: String, val a: String, val b: String, val ma: List<String>, val mb: List<String>, val va: Double, val vb: Double, val lo: Double, val hi: Double, val fixA: String, val fixB: String) {
        /** part de a dans a+b, entre 0 et 1 */
        val share get() = if (va + vb <= 0) .5 else va / (va + vb)
        val ratio get() = if (vb <= 0) (if (va > 0) 9.0 else 1.0) else va / vb
        /** -1 : a en retard ; 0 : équilibré ; 1 : b en retard */
        val state get() = when { va + vb < 4 -> 0; ratio < lo -> -1; ratio > hi -> 1; else -> 0 }
        val advice get() = when (state) { -1 -> fixA; 1 -> fixB; else -> null }
        /** muscles du côté en retard */
        val lag get() = when (state) { -1 -> ma; 1 -> mb; else -> emptyList() }
    }
    class Res(val sets: Map<String, Double>, val pairs: List<Pair>, val weeks: Int, val low: List<String>) { val ok get() = pairs.none { it.state != 0 } && low.isEmpty() }

    /** Arrière de l'épaule : mouvements de tirage, leurs séries d'épaules comptent comme du tirage dans la paire poussée / tirage
     *  (Philippe, 2 janvier 2027 13 h 14 : « Oui » à la correction, capture d'Équilibre des muscles). */
    val ARRIERE = setOf("revfly", "pronet", "bandpull")

    /** end : fin de la fenêtre (par défaut maintenant) */
    fun compute(log: List<Entry>, days: Int = 28, end: Long = System.currentTimeMillis()): Res {
        val t0 = end - days * 864e5.toLong()
        val S = Recovery.MUS.associateWith { 0.0 }.toMutableMap(); var arr = 0.0
        log.filter { it.d >= t0 && it.d < end }.forEach { e -> e.ex.forEach { x ->
            val n = (if (x.sets.isNotEmpty()) x.sets.size else 3).toDouble()
            Prog.MAP[x.id]?.forEach { (m, r) -> if (m in S) S[m] = S[m]!! + n * r; if (m == "Épaules" && x.id in ARRIERE) arr += n * r }
        } }
        val wk = (days / 7).coerceAtLeast(1)
        fun v(m: List<String>) = m.sumOf { S[it] ?: 0.0 }
        val PU = listOf("Pectoraux", "Épaules", "Triceps"); val PL = listOf("Dos", "Biceps")
        val UP = PU + PL; val LO = listOf("Fessiers", "Quadriceps", "Ischios", "Mollets")
        val pairs = listOf(
            Pair("pp", t("Poussée", "Push"), t("Tirage", "Pull"), PU, PL, v(PU) - arr, (v(PL) + arr) * 1.2, .75, 1.35,
                t("La poussée est en retard : ajoute des pompes ou du développé.", "Push is lagging: add push-ups or presses."),
                t("Le tirage est en retard : ajoute du rowing ou du tirage, bon pour le dos et la posture.", "Pull is lagging: add rows, good for the back and posture.")),
            Pair("hb", t("Haut du corps", "Upper body"), t("Bas du corps", "Lower body"), UP, LO, v(UP), v(LO) * 1.4, .6, 1.7,
                t("Le haut du corps est peu travaillé par rapport aux jambes.", "Upper body gets little work compared to legs."),
                t("Les jambes sont peu travaillées par rapport au haut du corps.", "Legs get little work compared to upper body.")),
            Pair("qi", t("Avant des cuisses", "Front of thighs"), t("Arrière des cuisses", "Back of thighs"), listOf("Quadriceps"), listOf("Ischios"), v(listOf("Quadriceps")), v(listOf("Ischios")), .5, 2.0,
                t("Les quadriceps sont en retard : squats ou fentes.", "Quads are lagging: squats or lunges."),
                t("L'arrière des cuisses est en retard : soulevé de terre jambes tendues ou pont fessier, utile pour protéger les genoux.", "The back of the thighs is lagging: Romanian deadlifts or glute bridges, useful to protect the knees.")),
            Pair("al", t("Abdos", "Abs"), t("Lombaires", "Lower back"), listOf("Abdos"), listOf("Lombaires"), v(listOf("Abdos")), v(listOf("Lombaires")), .5, 2.2,
                t("Les abdos sont peu travaillés : gainage ou crunchs.", "Abs get little work: planks or crunches."),
                t("Les lombaires sont peu travaillées : superman ou soulevé de terre.", "Lower back gets little work: supermans or deadlifts.")),
        )
        // avant-bras : muscle suivi à part (Finition), jamais « peu travaillé » ni rattrapé d'office
        val tot = S.filterKeys { it != Finition.MUSCLE }.values.sum()
        // muscle quasi oublié : moins de 3 % du volume alors qu'on s'entraîne
        val low = if (tot < 20) emptyList() else Recovery.MUS.filter { it != Finition.MUSCLE && S[it]!! / tot < .03 }
        return Res(S.mapValues { it.value / wk }, pairs, wk, low)
    }

    /** Rattrapage (Philippe : « Et que la semaine suivante rattrape le déséquilibre s'il y en a un ») :
     *  bilan des 2 semaines avant ce lundi, figé toute la semaine ; les exercices qui travaillent surtout un côté en retard gagnent 1 série. */
    private var key = ""; private var lagM: Set<String> = emptySet(); var week: Res? = null; private set
    fun weekRes(): Res {
        val log = Store.log.value; val m = Prog.mondayOf(System.currentTimeMillis()); val obj = GearStore.g.value.obj
        val k = "$m|${log.size}|${log.maxOfOrNull { it.d }}|$obj"
        if (k != key) { key = k; val r = compute(log, 14, m); week = r; grands = grandsEnRetard(log, m, obj, r); tirage4 = compute(log).pairs.any { it.id == "pp" && it.state == 1 }
            lagM = r.pairs.flatMap { it.lag }.toSet() + r.low + grands + (if (tirage4) listOf("Dos", "Biceps") else emptyList())
            // poussée en retard : l'arrière de l'épaule (tirage) n'est pas rattrapé
            epaulesSeules = r.pairs.any { it.id == "pp" && it.state == -1 } && "Épaules" !in r.low && "Épaules" !in grands
            // travail déjà fait depuis lundi, par muscle (séries pondérées)
            doneM = Recovery.MUS.associateWith { mu -> log.filter { it.d >= m }.sumOf { e -> e.ex.sumOf { x -> (if (x.sets.isNotEmpty()) x.sets.size else 3) * (Prog.MAP[x.id]?.get(mu) ?: 0.0) } } } }
        return week!!
    }
    private var doneM: Map<String, Double> = emptyMap(); private var epaulesSeules = false
    /** Tirage en retard sur les 4 dernières semaines : rattrapé aussi, pour que le conseil affiché et le programme disent la même chose
     *  (Philippe, 2 janvier 2027 13 h 14 : « Oui »). */
    var tirage4 = false; private set
    /** Grands muscles rattrapés d'une série cette semaine en prise de muscle (affichés dans Équilibre des muscles, revue du 12 décembre 2026, D8). */
    var grands: List<String> = emptyList(); private set
    /** Prise de muscle : environ 10 séries par semaine pour chaque grand muscle ; en dessous, une série de plus (Philippe, 4 décembre 2026, point 3),
     *  seulement avec au moins 2 semaines d'historique. r : bilan des 2 semaines avant le lundi m. */
    fun grandsEnRetard(log: List<Entry>, m: Long, obj: String?, r: Res): List<String> =
        if (obj == "muscle" && log.any { it.d < m - 14 * 864e5.toLong() }) GRANDS.filter { (r.sets[it] ?: 0.0) < VOLUME_MUSCLE } else emptyList()
    /** grands muscles suivis en prise de muscle, et séries (pondérées) visées par semaine */
    val GRANDS = listOf("Pectoraux", "Dos", "Épaules", "Quadriceps", "Fessiers", "Ischios")
    const val VOLUME_MUSCLE = 10.0
    /** exercices ajoutés pour un muscle peu travaillé (2 séries en fin de séance) */
    val extraIds = HashSet<String>(Finition.IDS)
    /** vrai pendant que Prog.phases retire l'ajout faute de temps */
    var noExtra = false
    /** Muscle peu travaillé (Philippe, 14 novembre 19 h 38 : « Ok pour les mollets ») : si aucun exercice de la séance ne le travaille
     *  et qu'il n'a pas encore eu 2 séries cette semaine, petit exercice de 2 séries en fin de séance, faisable avec le matériel. */
    fun extras(order: List<String>): List<String> {
        val w = weekRes(); if (noExtra || w.low.isEmpty()) return emptyList()
        return w.low.filter { m -> (doneM[m] ?: 0.0) < 2 && order.none { (Prog.MAP[it]?.get(m) ?: 0.0) >= .7 } }.mapNotNull { m ->
            Prog.MAP.entries.filter { (id, r) -> (r[m] ?: 0.0) >= .7 && id in Prog.EX && Prog.ok(id) }
                .sortedWith(compareBy({ -(it.value[m] ?: 0.0) }, { it.value.size }, { it.key })).firstOrNull()?.key
        }.distinct().also { extraIds += it }
    }
    fun boost(id: String): Boolean { weekRes(); return lagM.isNotEmpty() && (Prog.MAP[id] ?: emptyMap()).any { it.value >= .7 && it.key in lagM && !(epaulesSeules && it.key == "Épaules" && id in ARRIERE) } }
}
