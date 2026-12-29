package fr.pgragnic.force

/**
 * Changer d'exercice pendant la séance (Philippe, 29 décembre 2026 18 h 21 : « C'est dommage qu'on ne puisse pas changer d'exercice pendant
 * la séance » ; à mes questions : « Cette séance seulement (Recommandé) », « Bloquer le changement » une fois une série faite,
 * « Variantes du même muscle (Recommandé) », « Bouton visible dans le lecteur »).
 * Seul l'exercice annoncé change : mêmes nombres de séries, autres exercices, échauffement et retour au calme gardés ; les changements de
 * disques de la suite sont recalculés. Le programme n'est pas modifié (contrairement à Prog.swap).
 */
object Remplace {
    const val MAX = 8

    /** exercices de la séance, dans l'ordre */
    fun ordre(P: List<Phase>) = P.filter { it.k == "work" && it.set == 1 }.mapNotNull { it.ex }

    /** Variantes faisables qui visent le même muscle, hors exercices de la séance ; muscles prêts d'abord, puis la famille de l'exercice. */
    fun choix(id: String, seance: List<String>, m: Recovery.State = Recup.etat()): List<String> {
        fun vise(x: String): Set<String> { val mp = Prog.MAP[x] ?: return emptySet(); val top = mp.values.maxOrNull() ?: return emptySet(); return mp.filter { it.value >= top }.keys }
        val v = vise(id); val famille = Prog.alternatives(id, seance)
        return (famille + Prog.EX.keys.filter { Prog.ok(it) }).distinct()
            .filter { it != id && it !in seance && it !in Finition.IDS && vise(it).any { x -> x in v } }
            .sortedBy { if (Recup.bloque(it, m) == null) 0 else 1 }.take(MAX)
    }

    /** Étapes de la séance avec l'exercice n° [ei] remplacé par [to] ; null si c'est impossible. Les étapes avant son annonce ne bougent pas. */
    fun phases(P: List<Phase>, ei: Int, to: String, c: Int, w: Int, s: String, st: Settings, log: List<Entry>): List<Phase>? {
        val ids = ordre(P); val old = ids.getOrNull(ei) ?: return null
        if (to in ids || to !in Prog.EX) return null
        val i = P.indexOfFirst { it.k == "switch" && it.ei == ei }; if (i < 0) return null
        val series = ids.associate { id -> (if (id == old) to else id) to P.count { it.k == "work" && it.ex == id } }
        val N = Prog.rebuild(c, w, s, st, log, ids.map { if (it == old) to else it }, series, ids)
        val j = N.indexOfFirst { it.k == "switch" && it.ei == ei }; if (j < 0) return null
        fun fin(l: List<Phase>) = l.indexOfLast { it.k == "work" } + 1
        return P.take(i) + N.subList(j, fin(N)) + P.drop(fin(P))
    }
}
