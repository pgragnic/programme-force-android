package fr.pgragnic.force

import android.content.Context

/** Séance coupée en deux (Philippe, 4 décembre 2026 1 h 56 : « Et si je fais 30 minutes de la séance à 12h et 15 minutes à 15h? » ;
 *  1 h 57 : « A ») : après une séance interrompue et enregistrée, la carte Séance propose le même jour « Terminer la séance X » avec
 *  les exercices restants ; ils s'ajoutent à la même séance (compte de la semaine et bilan justes). Gardé sur le téléphone seulement. */
object Suite {
    /** [blocs] : blocs restants d'une séance en 3 fois (le premier est le prochain à faire), [faits] : blocs déjà faits (Blocs) */
    class S(val d: Long, val c: Int, val w: Int, val s: String, val reste: List<String>, val blocs: List<List<String>>? = null, val faits: Int = 0, val fin: Long = d)
    private const val KEY = "suite"
    /** vrai quand la prochaine séance lancée est la suite (posé par la carte, lu au lancement) */
    @Volatile var armed = false
    /** exercices à garder pendant la construction de la suite (Prog.build) */
    @Volatile var only: List<String>? = null

    fun save(ctx: Context, e: Entry, reste: List<String>) {
        val p = ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit()
        if (reste.isEmpty()) p.remove(KEY) else p.putString(KEY, listOf(java.time.LocalDate.now().toString(), e.d, e.c, e.w, e.s, reste.joinToString(",")).joinToString("|"))
        p.apply()
    }
    /** séance en 3 fois : blocs restants, nombre de blocs faits et heure de fin du dernier bloc (Blocs) */
    fun saveBlocs(ctx: Context, e: Entry, blocs: List<List<String>>, faits: Int, fin: Long) {
        val p = ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit()
        if (blocs.isEmpty()) p.remove(KEY) else p.putString(KEY, listOf(java.time.LocalDate.now().toString(), e.d, e.c, e.w, e.s,
            blocs.joinToString("/") { it.joinToString(",") }, faits, fin).joinToString("|"))
        p.apply()
    }
    fun clear(ctx: Context) { ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().remove(KEY).apply() }

    /** suite valable : enregistrée aujourd'hui, séance d'origine toujours dans l'historique */
    fun get(ctx: Context, log: List<Entry>): S? {
        val v = ctx.getSharedPreferences("force", Context.MODE_PRIVATE).getString(KEY, null)?.split("|") ?: return null
        if (v.size < 6 || v[0] != java.time.LocalDate.now().toString()) return null
        val d = v[1].toLongOrNull() ?: return null
        if (log.none { it.d == d }) return null
        val bl = if (v.size >= 8) Blocs.parse(v[5]) else null
        return S(d, v[2].toInt(), v[3].toInt(), v[4], v[5].split(",", "/").filter { it.isNotBlank() }, bl?.takeIf { it.isNotEmpty() },
            v.getOrNull(6)?.toIntOrNull() ?: 0, v.getOrNull(7)?.toLongOrNull() ?: d)
    }

    /** exercices de la séance faits ou non : restants = exercices de travail prévus moins ceux qui ont au moins une série notée */
    fun reste(planned: List<String>, done: Collection<String>) = planned.distinct().filter { it !in done }

    /** ajoute à la séance d'origine les exercices faits pendant la suite */
    fun merge(orig: Entry, ex: List<ExRec>, dur: Int?, kcal: Double?): Entry {
        val all = orig.ex.filter { o -> ex.none { it.id == o.id } } + ex
        return orig.copy(ex = all, dur = listOfNotNull(orig.dur, dur).sum().takeIf { it > 0 }, kcal = listOfNotNull(orig.kcal, kcal).sum().takeIf { it > 0 })
    }
}
