package fr.pgragnic.force

/** Tableau de bord des montées en charge (onglet Progrès → Charges, à la place de « Courbes ») :
 *  Philippe, 4 décembre 2026 0 h 40 : « Est-ce qu'on pourrait avoir un dashboard des montées en charge en créant un nouvel onglet dans progrès ? » ;
 *  0 h 42 : « 1. Ok » (résumé, une ligne par exercice : charge actuelle et de départ, mini-courbe des 8 dernières séances, dernière hausse,
 *  état, prochaine fois ; courbe détaillée en touchant la ligne), « 2. du plus au moins progressé », « 3. Le tableau de bord le remplace ». */
object Charges {
    enum class Etat { HAUSSE, PLATEAU, BAISSE, DEPART }
    /** Répétitions d'un exercice d'isolation (Prog.ISO_DP, de 12 à 15 puis la charge) : au départ, à la dernière séance ; courbe qui tient
     *  compte des deux (Philippe, 10 décembre 2026 21 h 19 : « Ok » à : répétitions affichées, une répétition de plus = progression à
     *  charge égale, nouveau départ après une baisse voulue, sans rouge). */
    data class Iso(val depart: Int, val actuelles: Int, val niveau: List<Double>) { val gain get() = actuelles - depart }
    /** pts : (date, charge) de chaque séance avec l'exercice, dans l'ordre ; hausses : nombre de hausses sur les 4 dernières semaines
     *  (charge jamais atteinte avant, niveau d'élastique en plus, ou en isolation une répétition de plus à charge égale). */
    data class Ligne(val id: String, val pts: List<Pair<Long, Double>>, val depart: Double, val actuelle: Double, val il4: Double,
                     val derniereHausse: Long?, val etat: Etat, val iso: Iso? = null, val hausses: Int = 0) {
        val gain get() = actuelle - depart
        val pct get() = if (depart > 0) gain / depart * 100 else 0.0
        /** classement « Du plus au moins progressé » : un niveau d'élastique compte comme +20 % (Philippe, 12 décembre 2026 : « Pour les élastiques, option B ») */
        val tri get() = if (Charges.bande(id)) gain * NIVEAU_PCT else pct
    }
    const val FENETRE = 28L * 86_400_000L
    const val NIVEAU_PCT = 20.0

    /** Exercice à élastique : la « charge » est un niveau de résistance (1, 2, 3…), pas des kg. */
    fun bande(id: String) = Prog.EX[id]?.lt == "band"

    fun lignes(log: List<Entry>, now: Long = System.currentTimeMillis()): List<Ligne> {
        val tri = log.filter { it.d <= now }.sortedBy { it.d }
        fun pts(l: List<Entry>): LinkedHashMap<String, MutableList<Pair<Long, Double>>> {
            val m = LinkedHashMap<String, MutableList<Pair<Long, Double>>>()
            l.forEach { e -> e.ex.forEach { x -> if (x.kg > 0 && x.unit != "s") m.getOrPut(x.id) { ArrayList() } += e.d to x.kg } }
            return m
        }
        // semaines de décharge ignorées, comme pour l'isolation : une charge allégée exprès n'est ni une baisse, ni le point de comparaison
        // d'une « Progression » 4 semaines plus tard (revue du 12 décembre 2026, D1) ; exercice fait seulement en décharge : gardé tel quel
        val tout = pts(tri); val hors = pts(tri.filter { !Prog.isDl(it.w) })
        return tout.keys.map { id ->
            if (id in Prog.ISO_DP) ligneIso(id, tri, now)?.let { return@map it }
            val p = hors[id] ?: tout[id]!!
            val depart = p.first().second; val actuelle = p.last().second
            // charge il y a 4 semaines : dernière séance avant la fenêtre, sinon la première
            val il4 = p.lastOrNull { it.first < now - FENETRE }?.second ?: depart
            // hausse = charge jamais atteinte avant : revenir à sa charge après une baisse n'en est pas une
            // (Philippe, 11 décembre 2026 13 h 54 : développé militaire 4,8 → 3,8 → 4,8 kg affiché « Dernière hausse : 11 déc. »)
            var hausse: Long? = null; var max = p[0].second; var n = 0
            for (i in 1 until p.size) if (p[i].second > max + 1e-6) { hausse = p[i].first; max = p[i].second; if (p[i].first >= now - FENETRE) n++ }
            // une seule séance : rien à comparer, « Première séance » (même jour : l'extension triceps couché était en « Plateau »)
            val etat = when { p.size == 1 -> Etat.DEPART; actuelle > il4 + 1e-6 -> Etat.HAUSSE; actuelle < il4 - 1e-6 -> Etat.BAISSE; else -> Etat.PLATEAU }
            Ligne(id, p, depart, actuelle, il4, hausse, etat, hausses = n)
        // classement : nombre de hausses sur 4 semaines, puis le % gagné (Philippe, 19 décembre 2026 10 h 07, « 2. Que me recommandes-tu? » ;
        // à ma question : « Hausses sur 4 semaines (Recommandé) ») ; avant : le % seul, qui gonflait les petites charges de départ
        }.sortedWith(compareByDescending<Ligne> { it.hausses }.thenByDescending { it.tri }.thenByDescending { it.gain }.thenByDescending { it.iso?.gain ?: 0 })
    }

    private class P(val d: Long, val kg: Double, val reps: Int, val target: Int)
    /** Exercice d'isolation : point de départ = dernière baisse de charge voulue (tout sauf deux séances de suite ratées à 12 répétitions ou plus),
     *  puis charge, et répétitions à charge égale. Semaines de décharge ignorées. */
    private fun ligneIso(id: String, log: List<Entry>, now: Long): Ligne? {
        fun pts(l: List<Entry>) = l.flatMap { e -> e.ex.filter { it.id == id && it.kg > 0 && it.unit != "s" }.map { P(e.d, it.kg, it.done, it.target) } }
        val p = pts(log.filter { !Prog.isDl(it.w) }).ifEmpty { pts(log) }; if (p.isEmpty()) return null
        fun rate(x: P) = x.target >= Prog.ISO_MIN && x.reps < Prog.ISO_MIN - 1
        var ref = 0
        for (i in 1 until p.size) if (p[i].kg < p[i - 1].kg - 1e-6) {
            val subie = i >= 2 && p[i - 2].kg == p[i - 1].kg && rate(p[i - 1]) && rate(p[i - 2])
            if (!subie) ref = i
        }
        val q = p.drop(ref); val dep = q.first(); val act = q.last()
        val il4 = q.lastOrNull { it.d < now - FENETRE } ?: dep
        var hausse: Long? = null; var max = dep.reps; var n = 0
        for (i in 1 until q.size) {
            val up = if (q[i].kg > q[i - 1].kg + 1e-6) true else if (q[i].kg < q[i - 1].kg - 1e-6) { max = q[i].reps; false } else q[i].reps > max
            if (up) { hausse = q[i].d; max = q[i].reps; if (q[i].d >= now - FENETRE) n++ }
        }
        val etat = when {
            q.size == 1 -> Etat.DEPART
            act.kg > il4.kg + 1e-6 -> Etat.HAUSSE
            act.kg < il4.kg - 1e-6 -> Etat.BAISSE
            act.reps > il4.reps -> Etat.HAUSSE
            else -> Etat.PLATEAU }
        // hauteur de la mini-courbe : la charge, plus un quart de kg par répétition au-dessus de 12 (toujours moins qu'un cran de charge)
        val niveau = q.map { it.kg + (it.reps - Prog.ISO_MIN).coerceIn(0, Prog.ISO_MAX - Prog.ISO_MIN) * .25 }
        return Ligne(id, p.map { it.d to it.kg }, dep.kg, act.kg, il4.kg, hausse, etat, Iso(dep.reps, act.reps, niveau), n)
    }

    /** Retour à la charge de départ après une baisse, sans jamais l'avoir dépassée : date de la séance où elle est retrouvée, sinon null.
     *  Affiché « Revenu à ta charge de départ le … » à la place de « Pas encore de hausse », qui contredisait la courbe montante
     *  (Philippe, 19 décembre 2026 12 h 41 : « Option C » ; développé militaire 4,8 → 3,8 → 4,8 kg, « +0 kg » et « Pas encore de hausse »).
     *  Revenir à sa charge n'est toujours pas une hausse (Philippe, 11 décembre 2026 13 h 54). */
    fun retourDepart(l: Ligne): Long? {
        if (l.derniereHausse != null || kotlin.math.abs(l.actuelle - l.depart) > 1e-6) return null
        val bas = l.pts.indexOfLast { it.second < l.depart - 1e-6 }; if (bas < 0) return null
        return l.pts.drop(bas + 1).firstOrNull { it.second >= l.depart - 1e-6 }?.first
    }

    /** Nombre de hausses sur les 4 dernières semaines, tous exercices confondus, à la place des « kg cumulés » qui additionnaient kg par haltère,
     *  kg de barre et niveaux d'élastique (Philippe, 12 décembre 2026 13 h 16 : « Oui » à « N hausses en 4 semaines », isolation comprise).
     *  Semaines de décharge et nouveau départ après une baisse voulue exclus. */
    fun hausses4(l: List<Ligne>) = l.sumOf { it.hausses }

    /** « 3 hausses en 4 semaines » / « 1 increase in 4 weeks ». */
    fun hausses4Txt(n: Int) = t("$n hausse${if (n > 1) "s" else ""} en 4 semaines", "$n increase${if (n == 1) "" else "s"} in 4 weeks")
}
