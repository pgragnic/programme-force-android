package fr.pgragnic.force

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

/**
 * Séance en 3 blocs d'environ 20 minutes dans la journée (Philippe, 17 décembre 2026 22 h 15 : « 3 blocs de 20 minutes pour chaque séance,
 * 5 par semaine en ce moment » ; contenu « Plus de séries (Recommandé) », choix « Les deux », rappel « Oui, 4 h après », répartition
 * « Par muscles (Recommandé) » ; 23 h 05 : bloc pas fait dans la journée « Séance interrompue (Recommandé) », durée et pause « 20 min, pause
 * choisie (Recommandé) », récupération « Après chaque bloc (Recommandé) »).
 *
 * Les exercices de la séance (Prog.orderEx) sont répartis par muscles : haut du corps, jambes, gainage et isolation. Chaque bloc a son
 * échauffement de 3 minutes, une série de plus sur les gros exercices, pas de retour au calme, et vise 20 minutes avec la pause choisie. Le bloc 1 crée la séance
 * dans l'historique ; les suivants y sont ajoutés (Suite.merge) : les 3 blocs comptent comme une seule séance, et la récupération est à
 * jour dès la fin de chaque bloc. Les blocs restants sont gardés par Suite jusqu'à minuit ; un bloc pas fait dans la journée laisse une
 * séance interrompue. Rappel 4 heures après la fin du bloc précédent.
 */
object Blocs {
    const val MINUTES = 20
    const val RAPPEL_H = 4
    private const val PLAN = "blocs_plan"
    /** vrai pendant la construction d'un bloc (Prog.phases / Prog.build) */
    @Volatile var actif = false
    /** « En 3 fois » touché sur la carte Prochaine séance : la séance lancée juste après se fait en blocs, même sans le réglage */
    @Volatile var demande = false
    /** « En une fois » touché alors que le réglage est actif : la séance lancée juste après se fait d'un bloc */
    @Volatile var uneFois = false

    private val JAMBES = setOf("Fessiers", "Quadriceps", "Ischios", "Mollets")

    /** muscle principal d'un exercice (plus forte sollicitation) */
    fun principal(id: String) = Prog.MAP[id]?.maxByOrNull { it.value }?.key

    /** 0 = haut du corps, 1 = jambes, 2 = gainage et isolation */
    fun groupe(id: String) = when {
        id in Prog.CORE || !Prog.gros(id) -> 2
        principal(id) in JAMBES -> 1
        else -> 0
    }

    /** Répartition par muscles, dans l'ordre de la séance. Un groupe vide : le plus gros groupe est coupé en deux pour garder 3 blocs
     *  (jamais un bloc vide ; moins de 3 exercices : un bloc par exercice). */
    fun split(exo: List<String>): List<List<String>> {
        val g = (0..2).map { k -> exo.filter { groupe(it) == k } }.filter { it.isNotEmpty() }.toMutableList()
        while (g.size < 3) {
            val i = g.indices.maxByOrNull { g[it].size } ?: break
            if (g[i].size < 2) break
            val a = g[i]; val h = (a.size + 1) / 2
            g[i] = a.take(h); g.add(i + 1, a.drop(h))
        }
        return g
    }

    /** séance en blocs à lancer : réglage permanent ou bouton « En 3 fois » */
    fun voulu() = !uneFois && (demande || GearStore.g.value.blocs3)

    /** étapes d'un bloc, telles que le lecteur les jouera (carte Prochaine séance) */
    fun phases(c: Int, w: Int, s: String, bloc: List<String>, st: Settings, log: List<Entry>, limite: Boolean = true): List<Phase> {
        Suite.only = bloc; actif = true
        try { return Prog.phases(c, w, s, st.rest, st, log, limite) } finally { Suite.only = null; actif = false }
    }

    /** Bloc en cours (gardé pour l'enregistrement, même après une reprise par Reprise) : séance, nombre de blocs déjà faits,
     *  blocs restants (le premier est celui en cours). */
    class Plan(val c: Int, val w: Int, val s: String, val faits: Int, val blocs: List<List<String>>) {
        val total get() = faits + blocs.size
        val no get() = faits + 1
    }

    fun begin(ctx: Context, p: Plan) {
        ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().putString(PLAN,
            listOf(java.time.LocalDate.now().toString(), p.c, p.w, p.s, p.faits, p.blocs.joinToString("/") { it.joinToString(",") }).joinToString("|")).apply()
    }

    fun plan(ctx: Context, c: Int, w: Int, s: String): Plan? {
        val v = ctx.getSharedPreferences("force", Context.MODE_PRIVATE).getString(PLAN, null)?.split("|") ?: return null
        if (v.size < 6 || v[0] != java.time.LocalDate.now().toString()) return null
        val p = runCatching { Plan(v[1].toInt(), v[2].toInt(), v[3], v[4].toInt(), parse(v[5])) }.getOrNull() ?: return null
        return p.takeIf { it.c == c && it.w == w && it.s == s && it.blocs.isNotEmpty() }
    }

    fun clear(ctx: Context) { ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().remove(PLAN).apply() }

    fun parse(s: String) = s.split("/").map { b -> b.split(",").filter { it.isNotBlank() } }.filter { it.isNotEmpty() }

    /** Blocs qui restent après le bloc en cours : exercices pas faits du bloc en cours remis en tête du bloc suivant. */
    fun suivants(p: Plan, faitsIci: Collection<String>): List<List<String>> {
        val pasFaits = Suite.reste(p.blocs.first(), faitsIci)
        val apres = p.blocs.drop(1).toMutableList()
        if (pasFaits.isEmpty()) return apres
        if (apres.isEmpty()) return listOf(pasFaits)
        apres[0] = (pasFaits + apres[0]).distinct()
        return apres
    }

    /** heure du rappel du bloc suivant : 4 heures après la fin du bloc, le jour même seulement (après minuit, la séance reste interrompue) */
    fun heureRappel(fin: Long): Long? {
        val t = fin + RAPPEL_H * 3_600_000L
        val z = java.time.ZoneId.systemDefault()
        val j = java.time.Instant.ofEpochMilli(fin).atZone(z).toLocalDate()
        return t.takeIf { java.time.Instant.ofEpochMilli(it).atZone(z).toLocalDate() == j }
    }

    private fun pi(ctx: Context, faits: Int) = PendingIntent.getBroadcast(ctx, 9, Intent(ctx, BlocReceiver::class.java).putExtra("faits", faits),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun rappel(ctx: Context, fin: Long, faits: Int) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.cancel(pi(ctx, faits))
        val t = heureRappel(fin) ?: return
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi(ctx, faits))
    }

    fun fire(ctx: Context, faits: Int) {
        runCatching { L.load(ctx); Prog.load(ctx); GearStore.load(ctx); Store.init(ctx) }
        // bloc déjà lancé ou séance passée à autre chose : pas de rappel
        val su = Suite.get(ctx, Store.log.value) ?: return
        if (su.blocs == null || su.faits != faits || Live.ses?.done == false) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        SessionService.channels(ctx)
        val open = PendingIntent.getActivity(ctx, 2, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val no = su.faits + 1; val tot = su.faits + su.blocs.size
        nm.notify(44, NotificationCompat.Builder(ctx, Reminder.CH).setSmallIcon(R.drawable.ic_stat).setAutoCancel(true).setContentIntent(open)
            .setContentTitle(t("C'est l'heure du bloc $no/$tot", "Time for block $no/$tot"))
            .setContentText(su.blocs.first().joinToString(", ") { tr(Prog.EX[it]?.n ?: it) }).build())
    }
}

/** Rappel du bloc suivant : récepteur non exporté, seule l'appli peut le déclencher. */
class BlocReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) = Blocs.fire(ctx, i.getIntExtra("faits", -1))
}
