package fr.pgragnic.force

import android.content.Context

/**
 * Séance adaptée à la récupération des muscles (Philippe, 21 novembre 19 h 00 : « Mais globalement toutes les séances devraient s'adapter
 * par rapport aux muscles déjà travaillés ou à travailler, comment peut-on faire ça ? » ; 19 h 02 : « Ok pour combiner 1 et 2 »).
 * Niveau 1 : la séance qui ménage le mieux les muscles est proposée (Prog.nextSess / postponeAlt).
 * Niveau 2 (ici) : avant de démarrer, chaque exercice est ajusté selon ses muscles principaux (poids ≥ 0,7 dans Prog.MAP).
 * Règle de Philippe (21 novembre 19 h 04 : « Tout muscle <= 80% doit être remplacé sur un muscle prêt ») :
 *   - tous au-dessus de 80 % : comme prévu ;
 *   - un muscle principal à 80 % ou moins (ou surchargé) : remplacé par un exercice du cycle dont tous les muscles principaux sont
 *     au-dessus de 80 % ; s'il n'y en a plus, retiré (s'il ne restait plus rien, le dernier est gardé avec une série de moins).
 * Muscle visé et muscle en appui (Philippe, 24 décembre 2026 11 h 57 : « Les fessiers blpque les autres exercices de jambe alors que j'ai
 * l'impression qu'ils sont prêts » ; 11 h 58 : « Ok pour A et B ») : A. seul le muscle visé (le poids le plus fort de l'exercice) doit être
 * au-dessus de 80 % ; un muscle principal en appui (les fessiers au goblet squat) suffit à 60 % ; B. « Je me sens prêt » (Ressenti).
 * « Séance d'origine » (pour la journée) remet la séance prévue.
 */
object Recup {
    /** au-dessus : muscle prêt */
    const val READY = 80
    /** à partir de là : un muscle principal en appui (pas le muscle visé) ne bloque plus l'exercice */
    const val APPUI = 60
    /** nombre maximum d'exercices sur le même muscle principal dans une séance adaptée */
    const val MAX_PAR_MUSCLE = 2
    /** nombre minimum d'exercices d'une séance adaptée (Philippe, 10 décembre 2026 10 h 12 : « Oui » à « veux-tu un minimum d'exercices
     *  dans une séance adaptée, 4 par exemple, quitte à retravailler un muscle prêt déjà présent dans la séance ? ») */
    const val MIN_EX = 4
    class Change(val id: String, val kind: String, val to: String? = null, val muscle: String, val pct: Int)

    /** Titre recalculé d'une séance adaptée (Philippe, 4 décembre 2026 1 h 00 : « Adapter le titre de la séance par rapport aux exercices proposés » ;
     *  1 h 04 : « ok pour on recalcule le titre quand au moins la moitié des exercices sont remplacés ») : au moins la moitié des exercices remplacés. */
    /** Muscles principaux d'une liste d'exercices, du plus au moins travaillé, abdos à la fin (carte Séance et historique). */
    fun muscles(ex: List<String>): List<String> {
        val w = HashMap<String, Double>(); ex.forEach { id -> Prog.MAP[id]?.forEach { (m, v) -> if (v >= .7) w[m] = (w[m] ?: 0.0) + v } }
        return w.entries.sortedWith(compareBy<Map.Entry<String, Double>> { it.key == "Abdos" }.thenByDescending { it.value }).map { mus(it.key) }
    }
    fun moitieRemplacee(origine: List<String>, adaptee: List<String>) = origine.isNotEmpty() && origine.count { it !in adaptee } * 2 >= origine.size
    private val HAUT = setOf("Pectoraux", "Dos", "Épaules", "Biceps", "Triceps", Finition.MUSCLE)
    private val BAS = setOf("Fessiers", "Quadriceps", "Ischios", "Mollets")
    /** « Haut · épaules & pectoraux » d'après les muscles principaux des exercices, comme les titres du programme. */
    fun titre(ex: List<String>): String {
        val w = HashMap<String, Double>(); ex.forEach { id -> Prog.MAP[id]?.forEach { (m, v) -> if (v >= .7) w[m] = (w[m] ?: 0.0) + v } }
        val top = w.entries.sortedByDescending { it.value }.map { it.key }
        val h = w.filterKeys { it in HAUT }.values.sum(); val b = w.filterKeys { it in BAS }.values.sum()
        val zone = when { h > 0 && b == 0.0 -> 0; b > 0 && h == 0.0 -> 1; h >= 2 * b -> 0; b >= 2 * h -> 1; else -> 2 }
        val deux = top.filter { when (zone) { 0 -> it in HAUT; 1 -> it in BAS; else -> it in HAUT || it in BAS } }.take(2).ifEmpty { top.take(2) }
        val z = listOf(t("Haut", "Upper"), t("Bas", "Lower"), t("Full body", "Full body"))[zone]
        return if (deux.isEmpty()) z else "$z · " + deux.joinToString(" & ") { mus(it).lowercase() }
    }

    /** calcul sans adaptation (choix de la séance, comparaisons) */
    @Volatile var disabled = false
    fun <T> without(block: () -> T): T { val d = disabled; disabled = true; try { return block() } finally { disabled = d } }

    private var app: Context? = null
    fun load(ctx: Context) { app = ctx.applicationContext; Ressenti.load(ctx) }
    private fun today() = java.time.LocalDate.now().toString()
    /** « Séance d'origine » choisie aujourd'hui */
    val off get() = app?.getSharedPreferences("force", Context.MODE_PRIVATE)?.getString("recup_off", null) == today()
    fun setOff(v: Boolean) { app?.getSharedPreferences("force", Context.MODE_PRIVATE)?.edit()?.putString("recup_off", if (v) today() else null)?.apply(); Store.ver.value++ }

    // Récupération mise en cache (le calcul relit tout le journal), refaite quand une séance ou une journée change, après 15 min,
    // ou par refresh(). L'écran Séance la refait au retour dans l'appli et toutes les 10 minutes (Philippe, 10 décembre 2026 9 h 03 :
    // « Est-ce cette séance est recalculee automatiquement quand un nouveau muscle passe au-dessus de 80%? » ; 9 h 31 : « Oui ») :
    // entre deux, elle ne change pas, donc la séance démarrée est bien celle qui est affichée.
    private const val MAX_AGE = 15 * 60_000L
    private var kLog: List<Entry>? = null; private var kDays: List<DayRec>? = null; private var kAt = 0L; private var state: Recovery.State? = null
    /** état des muscles partagé par la séance, ses ajustements et la tuile « Muscles prêts » */
    @Synchronized fun etat(now: Long = System.currentTimeMillis()): Recovery.State {
        val log = Store.log.value; val days = Store.days.value
        state?.let { if (log === kLog && days === kDays && now - kAt in 0 until MAX_AGE) return it }
        return Ressenti.sur(Recovery.muscles(log, days), log, now).also { state = it; kLog = log; kDays = days; kAt = now }
    }
    private fun mu() = etat()
    /** refait le calcul maintenant et met à jour l'écran Séance */
    fun refresh() { synchronized(this) { state = null }; Store.ver.value++ }

    private fun prim(id: String) = (Prog.MAP[id] ?: emptyMap()).filter { it.value >= .7 }.keys
    /** muscle principal le moins récupéré et son pourcentage (surchargé compté 0) */
    private fun worst(id: String, m: Recovery.State): Pair<String, Int>? =
        prim(id).map { it to if (m.over(it)) 0 else (m.R[it] ?: 100) }.minByOrNull { it.second }

    /** Muscle qui empêche l'exercice et son pourcentage : muscle visé à 80 % ou moins, ou muscle en appui sous 60 % ; null si l'exercice convient. */
    fun bloque(id: String, m: Recovery.State): Pair<String, Int>? {
        val mp = (Prog.MAP[id] ?: emptyMap()).filter { it.value >= .7 }; val vise = mp.values.maxOrNull() ?: return null
        return mp.map { (mus, v) -> Triple(mus, if (m.over(mus)) 0 else (m.R[mus] ?: 100), v >= vise) }
            .filter { (_, pct, principal) -> if (principal) pct <= READY else pct < APPUI }.minByOrNull { it.second }?.let { it.first to it.second }
    }

    /** Famille d'un exercice d'après son muscle le plus travaillé : gainage (abdos, lombaires), poussée, tirage ou jambes. */
    fun famille(id: String): String = when (Prog.MAP[id]?.maxByOrNull { it.value }?.key) {
        "Abdos", "Lombaires" -> "gainage"; "Pectoraux", "Épaules", "Triceps" -> "poussee"; "Dos", "Biceps", Finition.MUSCLE -> "tirage"; null -> ""; else -> "jambes" }
    /** Sollicitation de chaque muscle par des exercices : 1 par exercice où il est principal, 0,5 où il est secondaire. */
    fun sollicitation(ex: List<String>): Map<String, Double> {
        val w = HashMap<String, Double>(); ex.forEach { e -> Prog.MAP[e]?.forEach { (m, v) -> w[m] = (w[m] ?: 0.0) + if (v >= .7) 1.0 else .5 } }
        return w
    }
    /** au-delà, un muscle est déjà travaillé dans la séance (principal une fois, ou secondaire une fois) */
    const val DEJA = .5

    /** Ajustements de la séance [ex] (ordre déjà calculé), dans l'ordre. */
    fun plan(c: Int, ex: List<String>, etat: Recovery.State? = null): List<Change> {
        if (disabled || off) return emptyList()
        val m = etat ?: mu(); val out = ArrayList<Change>()
        val used = ex.toMutableSet(); var kept = ex.size
        // candidats de remplacement : exercices du cycle (toutes séances) dont tous les muscles principaux sont prêts
        // d'abord les exercices du cycle, puis tout exercice faisable avec le matériel (Philippe, 21 novembre 20 h 09, quand presque tout est
        // fatigué : « l'appli la complète avec des exercices pour les muscles prêts » plutôt qu'une séance raccourcie)
        val pool by lazy {
            val cyc = Prog.sess(c).keys.flatMap { Prog.sessEx(c, it) }.distinct()
            (cyc + Prog.EX.keys.filter { it !in cyc }).filter { Prog.ok(it) && Prog.EX[it]?.m != "time" && it !in Finition.IDS }
                .mapNotNull { id -> worst(id, m)?.let { id to it.second } }.filter { it.second > READY }
                .sortedWith(compareBy({ if (it.first in cyc) 0 else 1 }, { -it.second })).map { it.first }
        }
        // exercices choisis aujourd'hui par le coach : sa décision passe avant les règles
        val coach = Adapt.targets()
        // exercices de la séance qui seront ajustés (muscle principal pas prêt) : ils ne comptent pas dans les muscles déjà pris
        val changed = ex.filter { it !in coach && bloque(it, m) != null }.toSet()
        for (id in ex) {
            if (id in coach) continue
            val (mus, pct) = bloque(id, m) ?: continue
            // jamais plus de MAX_PAR_MUSCLE exercices sur le même muscle principal dans la séance (Philippe, 25 novembre 13 h 45 :
            // « pourquoi proposer 2 fois les mollets debouts dans une même séance » ; 13 h 46 : « Option 1 »)
            val reste = ex.filter { it != id && it !in changed } + out.filter { it.kind == "swap" }.map { it.to!! }
            val nb = HashMap<String, Int>(); reste.forEach { e -> prim(e).forEach { m2 -> nb[m2] = (nb[m2] ?: 0) + 1 } }
            // remplaçant qui ne surcharge pas la séance (Philippe, 8 décembre 2026 13 h 50 : « elle devrait choisir un exercice qui ne
            // surcharge pas des muscles déjà bien sollicités dans la séance. Ici, elle a remplacé deux exercices de gainage par du biceps
            // et de la poussée » ; 13 h 51 : « Oui » à ma proposition) : 1. même famille (gainage, poussée, tirage, jambes), muscles prêts et
            // pas déjà travaillés dans la séance ; 2. sinon l'exercice dont les muscles principaux sont les moins sollicités ; 3. sinon retiré.
            val charge = sollicitation(reste)
            fun libre(c: String) = prim(c).all { p -> (charge[p] ?: 0.0) < DEJA }
            val ok = pool.filter { it !in used && prim(it).all { p -> (nb[p] ?: 0) < MAX_PAR_MUSCLE } && libre(it) }
            val fam = famille(id)
            val to = ok.firstOrNull { famille(it) == fam } ?: ok.minByOrNull { c -> prim(c).sumOf { p -> charge[p] ?: 0.0 } }
            when {
                to != null -> { used += to; out += Change(id, "swap", to, mus, pct) }
                kept > 1 -> { kept--; out += Change(id, "drop", muscle = mus, pct = pct) }
                else -> out += Change(id, "less", muscle = mus, pct = pct)
            }
        }
        // au moins MIN_EX exercices (ou autant que la séance d'origine) : un exercice retiré est remplacé par un exercice aux muscles prêts,
        // même déjà travaillés dans la séance (MAX_PAR_MUSCLE au plus) : les moins sollicités d'abord, les mollets en dernier (Philippe,
        // 25 novembre : « pourquoi proposer 2 fois les mollets debouts dans une même séance »). Sans muscle prêt, la séance reste plus courte.
        fun reste() = ex.filter { id -> out.none { it.id == id } } + out.filter { it.kind == "swap" }.map { it.to!! }
        for (i in out.indices) {
            val ch = out[i]; if (ch.kind == "swap") continue
            val r = reste(); if (r.size >= minOf(MIN_EX, ex.size)) break
            val charge = sollicitation(r)
            val to = pool.filter { c -> c !in used && prim(c).all { p -> r.count { p in prim(it) } < MAX_PAR_MUSCLE } }
                .minWithOrNull(compareBy({ c -> prim(c).maxOf { p -> charge[p] ?: 0.0 } }, { c -> if ("Mollets" in prim(c)) 1 else 0 })) ?: break
            used += to; out[i] = Change(ch.id, "swap", to, ch.muscle, ch.pct)
        }
        // exercice fatigué gardé faute de mieux (une série de moins) : retiré si la séance a finalement d'autres exercices
        if (reste().isNotEmpty()) for (i in out.indices) if (out[i].kind == "less") out[i] = Change(out[i].id, "drop", muscle = out[i].muscle, pct = out[i].pct)
        return out
    }

    // --- Repos aujourd'hui (Philippe, 10 décembre 2026 13 h 49, captures d'une séance réduite à « Gainage planche » avec 2 muscles prêts ;
    // 13 h 51 : « Oui » à la carte « Repos aujourd'hui », avec l'heure de la prochaine séance et le lien « M'entraîner quand même ») ---
    /** aucun exercice aux muscles prêts : il ne restait qu'un exercice fatigué, gardé avec une série de moins */
    fun repos(ch: List<Change>) = ch.any { it.kind == "less" }
    /** jour de repos pour la séance prévue et pour celle que l'appli proposerait à sa place : même règle que la carte « Repos aujourd'hui » */
    fun jourDeRepos(st: Settings, log: List<Entry>, days: List<DayRec>): Boolean {
        if (quandMeme || off) return false
        // jour de repos accepté avec le coach (C9)
        if (ReposCoach.actif(app)) return true
        return listOf(st.s, Prog.nextSess(st, log, days)).distinct().all { s ->
            s in Prog.sess(st.c) && // adaptée aussi quand la séance est déjà faite cette semaine (« Séance en plus ») (Philippe, 12 décembre 2026 21 h 52 : « Ok »)

                repos(plan(st.c, without { Prog.orderEx(st.c, s, st.w, st) }.filter { it !in Balance.extraIds || it in Prog.sessEx(st.c, s) })) }
    }
    /** « M'entraîner quand même » choisi aujourd'hui */
    val quandMeme get() = app?.getSharedPreferences("force", Context.MODE_PRIVATE)?.getString("repos_non", null) == today()
    fun setQuandMeme() { app?.getSharedPreferences("force", Context.MODE_PRIVATE)?.edit()?.putString("repos_non", today())?.apply(); Store.ver.value++ }
    /** Premier moment (à l'heure près, 5 jours au plus) où la séance [ex] retrouve au moins MIN_EX exercices aux muscles prêts ;
     *  pas avant demain matin si une séance est déjà faite aujourd'hui. */
    fun reprise(c: Int, ex: List<String>, log: List<Entry>, days: List<DayRec>, now: Long = System.currentTimeMillis()): Long? {
        val t = (1..120).asSequence().map { now + it * 3_600_000L }.firstOrNull { t ->
            val p = plan(c, ex, Recovery.at(t, log, days)); !repos(p) && ex.size - p.count { it.kind == "drop" } >= minOf(MIN_EX, ex.size) } ?: return null
        val z = java.time.ZoneId.systemDefault(); val j = java.time.Instant.ofEpochMilli(now).atZone(z).toLocalDate()
        val faite = log.any { java.time.Instant.ofEpochMilli(it.d).atZone(z).toLocalDate() == j }
        return if (faite) maxOf(t, j.plusDays(1).atTime(6, 0).atZone(z).toInstant().toEpochMilli()) else t
    }
    /** « aujourd'hui vers 18 h », « demain matin », « samedi après-midi » (après 22 h : le lendemain matin) */
    fun quand(quand: Long, now: Long = System.currentTimeMillis()): String {
        val z = java.time.ZoneId.systemDefault(); val j = java.time.Instant.ofEpochMilli(now).atZone(z).toLocalDate()
        var d = java.time.Instant.ofEpochMilli(quand).atZone(z).toLocalDateTime()
        if (d.hour >= 22) d = d.toLocalDate().plusDays(1).atTime(6, 0)
        if (d.toLocalDate() == j) return t("aujourd'hui vers ${d.hour} h", "today around ${d.hour}:00")
        val jour = if (d.toLocalDate() == j.plusDays(1)) t("demain", "tomorrow") else d.format(java.time.format.DateTimeFormatter.ofPattern("EEEE", L.loc))
        return jour + " " + if (d.hour < 12) t("matin", "morning") else if (d.hour < 18) t("après-midi", "afternoon") else t("soir", "evening")
    }

    /** exercice faisable que la récupération n'empêche pas (le coach peut le proposer en remplacement) */
    fun ready(id: String): Boolean = Prog.ok(id) && worst(id, mu()) != null && bloque(id, mu()) == null
    /** exercices prêts, pour le contexte du coach (les plus récupérés d'abord) */
    fun readyList(c: Int, n: Int): List<String> {
        val m = mu(); val cyc = Prog.sess(c).keys.flatMap { Prog.sessEx(c, it) }.distinct()
        return (cyc + Prog.EX.keys.filter { it !in cyc }).filter { Prog.ok(it) && Prog.EX[it]?.m != "time" && it !in Finition.IDS }
            .mapNotNull { id -> worst(id, m)?.let { id to it.second } }.filter { it.second > READY }.sortedByDescending { it.second }.map { it.first }.take(n)
    }
    /** ordre de la séance après remplacements et retraits */
    fun apply(c: Int, ex: List<String>): List<String> {
        val p = plan(c, ex); if (p.isEmpty()) return ex
        val l = ex.mapNotNull { id -> val ch = p.firstOrNull { it.id == id }; when (ch?.kind) { "swap" -> ch.to; "drop" -> null; else -> id } }.distinct()
        return range(l, p.filter { it.kind == "swap" && it.to in Prog.PAUSE_45 && Prog.gros(it.id) }.mapNotNull { it.to }.toSet())
    }
    /** Remplaçant d'isolation (curl, élévations, extensions…) d'un gros exercice : placé après le dernier gros exercice, avant le gainage
     *  (Philippe, 11 décembre 2026 8 h 00, curl marteau en tête de séance avant le soulevé de terre jambes tendues ; « Ok » au déplacement). */
    fun range(l: List<String>, iso: Set<String>): List<String> {
        val reste = l.filter { it !in iso }; val m = l.filter { it in iso }; if (m.isEmpty()) return l
        val i = reste.indexOfLast { Prog.gros(it) } + 1
        return reste.take(i) + m + reste.drop(i)
    }
    /** séries en moins pour l'exercice (dans la séance [ex] d'origine) */
    fun less(c: Int, ex: List<String>, id: String) = if (plan(c, ex).any { it.id == id && it.kind == "less" }) 1 else 0

    /** raison courte (muscle et pourcentage) */
    fun why(ch: Change) = if (ch.pct <= 0) t("${mus(ch.muscle).lowercase()} surchargés", "${mus(ch.muscle).lowercase()} overloaded") else "${mus(ch.muscle).lowercase()} ${ch.pct} %"
    /** phrase courte pour la carte « Prochaine séance » */
    fun text(ch: Change): String {
        val n = { id: String -> tr(Prog.EX[id]?.n ?: id) }
        val why = if (ch.pct <= 0) t("${mus(ch.muscle).lowercase()} surchargés", "${mus(ch.muscle).lowercase()} overloaded") else "${mus(ch.muscle).lowercase()} ${ch.pct} %"
        return when (ch.kind) {
            "swap" -> t("${n(ch.id)} → ${n(ch.to!!)} ($why)", "${n(ch.id)} → ${n(ch.to!!)} ($why)")
            "drop" -> t("${n(ch.id)} retiré ($why)", "${n(ch.id)} removed ($why)")
            else -> t("${n(ch.id)} −1 série ($why)", "${n(ch.id)} −1 set ($why)")
        }
    }
}

/**
 * « Je me sens prêt » (Philippe, 24 décembre 2026 11 h 58 : « Ok pour A et B ») : muscle compté comme prêt malgré l'estimation, pour la
 * journée et jusqu'à la prochaine séance qui le travaille. L'écran Corps garde le pourcentage estimé.
 */
object Ressenti {
    private var app: Context? = null
    /** muscle → instant où il a été déclaré prêt */
    @Volatile private var prets: Map<String, Long> = emptyMap()
    fun load(ctx: Context) { app = ctx.applicationContext
        prets = app?.getSharedPreferences("force", Context.MODE_PRIVATE)?.getString("prets", null).orEmpty().split(",")
            .mapNotNull { x -> val i = x.lastIndexOf(':'); if (i < 1) null else x.substring(i + 1).toLongOrNull()?.let { x.substring(0, i) to it } }.toMap() }
    private fun jour(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    fun muscles(log: List<Entry>, now: Long = System.currentTimeMillis()): Set<String> = prets.filter { (m, t) ->
        jour(t) == jour(now) && log.none { e -> e.d > t && e.ex.any { (Prog.MAP[it.id]?.get(m) ?: 0.0) >= .3 } } }.keys
    fun set(m: String, pret: Boolean, now: Long = System.currentTimeMillis()) {
        prets = prets.filter { jour(it.value) == jour(now) } - m + (if (pret) mapOf(m to now) else emptyMap())
        app?.getSharedPreferences("force", Context.MODE_PRIVATE)?.edit()?.putString("prets", prets.entries.joinToString(",") { "${it.key}:${it.value}" })?.apply()
        Recup.refresh()
    }
    /** état des muscles, ceux déclarés prêts juste au-dessus du seuil (sans passer devant les muscles vraiment reposés) */
    fun sur(s: Recovery.State, log: List<Entry>, now: Long = System.currentTimeMillis()): Recovery.State {
        val p = muscles(log, now); if (p.isEmpty()) return s
        return Recovery.State(s.R.mapValues { (m, r) -> if (m in p) maxOf(r, Recup.READY + 1) else r }, s.V, s.tot, s.ready.mapValues { (m, h) -> if (m in p) 0 else h }, s.ex.filterKeys { it !in p })
    }
}
