package fr.pgragnic.force

import android.content.Context
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** Badges (Philippe, 12 décembre 2026 14 h 11 : « Et est-ce qu'on pourrait rajouter un système de badge/récompense dans l'application ? » ;
 *  « Régularité (Recommandé), Paliers de séances » ; « Fin de séance (Recommandé), Onglet Badges dans Progrès » ; « Sobre (Recommandé) » ;
 *  coach « Oui, en passant » ; 14 h 13, tolérance d'une semaine par trimestre : « 1. Ok » ; 14 h 14 : « Dès maintenant »).
 *  Tout est calculé à partir de l'historique des séances (séances passées comprises) ; seule la liste des badges déjà annoncés
 *  est gardée sur le téléphone, pour ne célébrer un badge qu'une fois. */
object Badges {
    /** régularité : semaines complètes d'affilée */
    val SEMAINES = listOf(2, 4, 8, 12, 26, 52)
    /** paliers : séances terminées */
    val SEANCES = listOf(1, 10, 25, 50, 100, 250, 500)

    enum class Serie { REGULARITE, SEANCES }
    /** d : date de la séance qui a fait gagner le badge */
    data class Badge(val id: String, val serie: Serie, val n: Int, val d: Long)

    data class Etat(
        /** badges gagnés, du plus ancien au plus récent */
        val gagnes: List<Badge>,
        /** semaines complètes d'affilée de la série en cours (semaine en cours comprise si elle est déjà complète) */
        val serie: Int,
        /** semaines incomplètes encore pardonnées ce trimestre (0 ou 1) */
        val toleranceRestante: Int,
        /** séances terminées cette semaine (lundi-dimanche) */
        val semaineEnCours: Int,
        /** séances terminées en tout */
        val seances: Int,
        /** séances prévues par semaine */
        val parSemaine: Int,
    ) {
        /** prochain badge de régularité pas encore gagné (null : tous gagnés) */
        val prochainSemaines: Int? get() = SEMAINES.firstOrNull { n -> gagnes.none { it.serie == Serie.REGULARITE && it.n == n } }
        val prochainSeances: Int? get() = SEANCES.firstOrNull { it > seances }
    }

    private fun lundi(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    private fun jour(ms: Long, z: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(z).toLocalDate()
    /** trimestre civil d'une semaine : celui de son lundi */
    private fun trimestre(lu: LocalDate) = lu.year * 4 + (lu.monthValue - 1) / 3

    /** Badges et séries à la date now. Une séance terminée plus tard avec « Terminer la séance » est fusionnée dans la même entrée
     *  de l'historique (Suite.merge) : elle compte donc une fois. */
    /** Semaine complète pour les badges : 3 séances au moins, quel que soit le nombre prévu (Philippe, 12 décembre 2026 : « Une semaine est complète à partir de 3 séances ») */
    const val SEUIL = 3
    fun calcul(log: List<Entry>, perWeek: Int, now: Long, z: ZoneId = ZoneId.systemDefault()): Etat {
        val per = perWeek.coerceAtLeast(1)
        val tri = log.sortedBy { it.d }
        val gagnes = ArrayList<Badge>()
        // paliers de séances : date de la N-ième séance
        SEANCES.filter { it <= tri.size }.forEach { n -> gagnes += Badge("seances_$n", Serie.SEANCES, n, tri[n - 1].d) }
        // régularité : semaines lundi-dimanche, heure locale
        val cur = lundi(jour(now, z))
        val parSem = tri.groupBy { lundi(jour(it.d, z)) }
        var serie = 0
        val pardonnes = HashSet<Int>()   // trimestres dont la semaine pardonnée est déjà prise
        if (tri.isNotEmpty()) {
            var lu = lundi(jour(tri.first().d, z))
            while (!lu.isAfter(cur)) {
                val s = parSem[lu].orEmpty()
                val complete = s.size >= per
                if (lu == cur && !complete) break   // semaine en cours pas finie : ne casse jamais la série
                if (complete) {
                    serie++
                    if (serie in SEMAINES && gagnes.none { it.serie == Serie.REGULARITE && it.n == serie })
                        gagnes += Badge("semaines_$serie", Serie.REGULARITE, serie, s[per - 1].d)
                } else {
                    val q = trimestre(lu)
                    // une semaine incomplète par trimestre civil est pardonnée (elle ne compte pas) ; la deuxième casse la série
                    if (serie > 0 && q !in pardonnes) pardonnes += q else serie = 0
                }
                lu = lu.plusWeeks(1)
            }
        }
        return Etat(gagnes.sortedBy { it.d }, serie, if (trimestre(cur) in pardonnes) 0 else 1, parSem[cur]?.size ?: 0, tri.size, per)
    }

    /** Badges à célébrer après l'enregistrement d'une séance : gagnés grâce à elle (absents avant) et jamais annoncés.
     *  vus null : premier lancement de cette version, les badges déjà acquis sont annoncés en silence.
     *  Renvoie les badges à célébrer et la nouvelle liste des badges annoncés. */
    fun aCelebrer(vus: Set<String>?, avant: List<Badge>, apres: List<Badge>): Pair<List<Badge>, Set<String>> {
        val deja = (vus ?: emptySet()) + avant.map { it.id }
        val nouveaux = apres.filter { it.id !in deja }
        return nouveaux to (deja + nouveaux.map { it.id })
    }

    /** Premier lancement de cette version : tous les badges déjà acquis sont marqués annoncés, sans célébration. */
    fun silencieux(vus: Set<String>?, gagnes: List<Badge>): Set<String> = vus ?: gagnes.map { it.id }.toSet()

    /** Badges gagnés depuis 7 jours (pour le coach). */
    fun recents(e: Etat, now: Long, z: ZoneId = ZoneId.systemDefault()): List<Badge> {
        val lim = jour(now, z).minusDays(7)
        return e.gagnes.filter { !jour(it.d, z).isBefore(lim) }
    }

    fun nom(b: Badge): String = when (b.serie) {
        Serie.REGULARITE -> t("${b.n} semaines complètes d'affilée", "${b.n} full weeks in a row")
        Serie.SEANCES -> if (b.n == 1) t("Première séance", "First workout") else t("${b.n} séances terminées", "${b.n} workouts completed")
    }

    // ---------- badges déjà annoncés (préférences locales) ----------
    private const val KEY = "badges_vus"
    fun vus(ctx: Context): Set<String>? = ctx.getSharedPreferences("force", Context.MODE_PRIVATE).getString(KEY, null)?.split(",")?.filter { it.isNotBlank() }?.toSet()
    private fun garder(ctx: Context, s: Set<String>) { ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().putString(KEY, s.sorted().joinToString(",")).apply() }

    /** Au lancement : la première fois, les badges déjà acquis sont marqués annoncés en silence. */
    fun init(ctx: Context) {
        if (vus(ctx) != null) return
        runCatching { garder(ctx, silencieux(null, calcul(Store.log.value, SEUIL, System.currentTimeMillis()).gagnes)) }
    }

    /** Après « Enregistrer la séance » : badges à célébrer (et retenus comme annoncés). */
    fun annoncer(ctx: Context, avant: List<Badge>, apres: List<Badge>): List<Badge> {
        val (n, s) = aCelebrer(vus(ctx), avant, apres)
        garder(ctx, s)
        return n
    }
}
