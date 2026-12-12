package fr.pgragnic.force

import android.content.Context

/**
 * « Jour de repos » accepté sur une carte du coach (revue du 12 décembre 2026, C9 ; décision de Philippe, 12 décembre 2026 13 h 16 : « Oui »
 * à la carte « Repos aujourd'hui » pour la journée, sans rappel de séance, avec le lien « M'entraîner quand même ») : gardé pour la date
 * du jour seulement, le lendemain tout redevient normal.
 */
object ReposCoach {
    private const val KEY = "repos_coach"
    private fun today() = java.time.LocalDate.now().toString()

    /** repos accepté aujourd'hui ? (date enregistrée comparée à la date du jour) */
    fun actif(jour: String?, aujourdhui: String = today()) = jour != null && jour == aujourdhui
    fun actif(ctx: Context?): Boolean = ctx != null && actif(ctx.getSharedPreferences("force", Context.MODE_PRIVATE).getString(KEY, null))

    fun set(ctx: Context) { ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().putString(KEY, today()).apply(); Store.ver.value++ }
    fun clear(ctx: Context) { ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().remove(KEY).apply(); Store.ver.value++ }
}
