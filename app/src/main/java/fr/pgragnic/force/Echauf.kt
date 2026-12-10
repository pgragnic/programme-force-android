package fr.pgragnic.force

import kotlin.math.max
import kotlin.math.min

/**
 * Échauffement et étirements d'une séance adaptée (Philippe, 10 décembre 2026 10 h 59 : « J'ai l'impression que échauffements et
 * étirements ne sont pas adaptés en même temps que les adaptations de la séance ? » ; 11 h 28 : « Ok » à ma proposition).
 * Choisis d'après les muscles des exercices réellement proposés ; une séance non adaptée garde ses listes du programme.
 */
object Echauf {
    /** muscles préparés par chaque mouvement d'échauffement, dans l'ordre où on les enchaîne (mobilité d'abord, gestes à vide ensuite) */
    private val WARM = linkedMapOf(
        "circle" to mapOf("Épaules" to 1.0, "Pectoraux" to .5),
        "catcow" to mapOf("Lombaires" to .8, "Abdos" to .5, "Dos" to .4),
        "birddog" to mapOf("Abdos" to .7, "Lombaires" to .7, "Fessiers" to .3),
        "bwsquat" to mapOf("Quadriceps" to 1.0, "Fessiers" to .7, "Mollets" to .3),
        "hinge" to mapOf("Ischios" to 1.0, "Fessiers" to .7, "Lombaires" to .5),
        "lungev" to mapOf("Quadriceps" to .9, "Fessiers" to .8, "Mollets" to .3),
        "pressv" to mapOf("Épaules" to 1.0, "Triceps" to .5),
        "rowv" to mapOf("Dos" to 1.0, "Biceps" to .5))
    /** mobilité douce : possible même si les muscles récupèrent encore */
    private val DOUX = setOf("circle", "catcow", "birddog")
    /** geste à vide : exercice du programme dont il reprend le mouvement (zones à ménager) */
    private val GESTE = mapOf("bwsquat" to "squat", "hinge" to "rdl", "lungev" to "lunge", "pressv" to "press", "rowv" to "row2")
    /** muscles étirés par chaque étirement */
    private val COOL = linkedMapOf(
        "stpec" to mapOf("Pectoraux" to 1.0, "Épaules" to .5, "Biceps" to .3),
        "stlat" to mapOf("Dos" to 1.0),
        "sttri" to mapOf("Triceps" to 1.0, "Épaules" to .3),
        "stquad" to mapOf("Quadriceps" to 1.0),
        "stham" to mapOf("Ischios" to 1.0, "Fessiers" to .4, "Mollets" to .4, "Lombaires" to .3))
    private val HAUT = setOf("Pectoraux", "Dos", "Épaules", "Biceps", "Triceps")

    /** travail de chaque muscle dans la séance */
    private fun besoin(ex: List<String>): Map<String, Double> {
        val w = HashMap<String, Double>(); ex.forEach { id -> Prog.MAP[id]?.forEach { (m, v) -> w[m] = (w[m] ?: 0.0) + v } }; return w
    }
    /** choix un par un : celui qui couvre le plus de travail pas encore couvert ; à égalité, celui de la séance d'origine, puis l'ordre de la liste */
    private fun choisir(src: Map<String, Map<String, Double>>, cands: List<String>, deja: List<String>, n: Int, ex: List<String>, origine: List<String>): List<String> {
        val need = besoin(ex); val reste = HashMap<String, Double>(); need.keys.forEach { reste[it] = 1.0 }
        val out = ArrayList<String>()
        fun prend(id: String) { out += id; src[id]!!.forEach { (m, v) -> reste[m] = max(0.0, (reste[m] ?: 0.0) - v) } }
        fun gain(id: String) = src[id]!!.entries.sumOf { (m, v) -> (need[m] ?: 0.0) * min(v, reste[m] ?: 0.0) }
        deja.forEach { prend(it) }
        while (out.size < n) {
            val c = cands.filter { it !in out }.maxWithOrNull(compareBy<String>({ Math.round(gain(it) * 100) }, { if (it in origine) 1 else 0 }, { -cands.indexOf(it) })) ?: break
            prend(c)
        }
        return out
    }

    /** [ex] : exercices proposés ; [R] : récupération (%) ; [limits] : zones à ménager */
    fun warm(origine: List<String>, ex: List<String>, R: Map<String, Int>, limits: Set<String>): List<String> {
        val ok = WARM.keys.filter { id -> id in Prog.WU && (id in DOUX || (
            WARM[id]!!.none { (m, v) -> v >= .7 && (R[m] ?: 100) <= Recup.READY } && Prog.EX[GESTE[id]]?.stress.orEmpty().none { it in limits })) }
        val haut = ex.any { id -> Prog.MAP[id]?.any { (m, v) -> v >= .7 && m in HAUT } == true }
        val l = choisir(WARM, ok, if (haut && "circle" in ok) listOf("circle") else emptyList(), origine.size, ex, origine)
        return if (l.size < origine.size) origine else l.sortedBy { WARM.keys.indexOf(it) }
    }
    fun cool(origine: List<String>, ex: List<String>): List<String> {
        val ok = COOL.keys.filter { it in Prog.COOLN }
        val l = choisir(COOL, ok, emptyList(), origine.size, ex, origine)
        return if (l.size < origine.size) origine else l
    }
}
