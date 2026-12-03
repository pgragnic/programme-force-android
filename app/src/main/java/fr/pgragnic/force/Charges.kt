package fr.pgragnic.force

/** Tableau de bord des montées en charge (onglet Progrès → Charges, à la place de « Courbes ») :
 *  Philippe, 4 décembre 2026 0 h 40 : « Est-ce qu'on pourrait avoir un dashboard des montées en charge en créant un nouvel onglet dans progrès ? » ;
 *  0 h 42 : « 1. Ok » (résumé, une ligne par exercice : charge actuelle et de départ, mini-courbe des 8 dernières séances, dernière hausse,
 *  état, prochaine fois ; courbe détaillée en touchant la ligne), « 2. du plus au moins progressé », « 3. Le tableau de bord le remplace ». */
object Charges {
    enum class Etat { HAUSSE, PLATEAU, BAISSE }
    /** pts : (date, charge) de chaque séance avec l'exercice, dans l'ordre. */
    data class Ligne(val id: String, val pts: List<Pair<Long, Double>>, val depart: Double, val actuelle: Double, val il4: Double,
                     val derniereHausse: Long?, val etat: Etat) {
        val gain get() = actuelle - depart
        val pct get() = if (depart > 0) gain / depart * 100 else 0.0
    }
    const val FENETRE = 28L * 86_400_000L

    fun lignes(log: List<Entry>, now: Long = System.currentTimeMillis()): List<Ligne> {
        val pts = LinkedHashMap<String, MutableList<Pair<Long, Double>>>()
        log.filter { it.d <= now }.sortedBy { it.d }.forEach { e -> e.ex.forEach { x -> if (x.kg > 0 && x.unit != "s") pts.getOrPut(x.id) { ArrayList() } += e.d to x.kg } }
        return pts.map { (id, p) ->
            val depart = p.first().second; val actuelle = p.last().second
            // charge il y a 4 semaines : dernière séance avant la fenêtre, sinon la première
            val il4 = p.lastOrNull { it.first < now - FENETRE }?.second ?: depart
            var hausse: Long? = null
            for (i in 1 until p.size) if (p[i].second > p[i - 1].second + 1e-6) hausse = p[i].first
            val etat = when { actuelle > il4 + 1e-6 -> Etat.HAUSSE; actuelle < il4 - 1e-6 -> Etat.BAISSE; else -> Etat.PLATEAU }
            Ligne(id, p, depart, actuelle, il4, hausse, etat)
        }.sortedWith(compareByDescending<Ligne> { it.pct }.thenByDescending { it.gain })
    }

    /** Gain cumulé sur 4 semaines (somme des écarts de charge de chaque exercice). */
    fun gain4(l: List<Ligne>) = l.sumOf { it.actuelle - it.il4 }
}
