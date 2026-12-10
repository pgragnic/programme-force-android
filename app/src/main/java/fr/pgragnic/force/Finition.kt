package fr.pgragnic.force

/**
 * Avant-bras, 12e muscle (Philippe, 10 décembre 2026 22 h 03 : « Je ne vois pas d'exercices pour les avant-bras ? » ; 22 h 04 : « C »,
 * un muscle complet : écran Corps, récupération, travail indirect compté, et une finition de deux exercices à activer).
 * Finition : curl inversé et curl de poignets, 2 séries chacun, en fin de séance, quand les avant-bras sont prêts (au-dessus de 80 %),
 * [MAX_SEMAINE] fois par semaine au plus, pas en semaine de décharge. Ces exercices ne servent jamais de remplaçants « Récup ».
 */
object Finition {
    const val MUSCLE = "Avant-bras"
    val IDS = listOf("revcurl", "wristcurl")
    const val MAX_SEMAINE = 3

    /** finitions déjà faites depuis lundi */
    fun faites(log: List<Entry>, now: Long = System.currentTimeMillis()): Int { val m = Prog.mondayOf(now); return log.count { e -> e.d >= m && e.ex.any { it.id in IDS } } }
    /** faisable avec le matériel et les zones à ménager */
    fun possible(): Boolean = IDS.any { it in Prog.EX && Prog.ok(it) }

    /** exercices à ajouter à la fin de la séance [base] */
    fun pour(base: List<String>, w: Int): List<String> {
        if (!GearStore.g.value.avantBras || base.size < 2 || Prog.isDl(w)) return emptyList()
        if ((Recup.etat().R[MUSCLE] ?: 100) <= Recup.READY || faites(Store.log.value) >= MAX_SEMAINE) return emptyList()
        return IDS.filter { it in Prog.EX && Prog.ok(it) }
    }
}
