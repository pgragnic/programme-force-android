package fr.pgragnic.force

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import java.util.Calendar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import io.github.jan.supabase.auth.auth

/** Rappels du coach (onglet Coach → Rappels) : debrief 30 min après une séance, suggestion du matin à 8 h. Facultatifs.
 *  Bilan de la semaine écoulée chaque lundi à 8 h 30, avec une notification (Philippe, 3 décembre 2026 20 h 35 : « 1. Automatique »,
 *  « 2. Oui pour notification ») ; s'il n'a pas pu se faire (téléphone éteint, pas de réseau), il est fait à l'ouverture suivante de l'appli. */
object CoachRem {
    private fun pi(ctx: Context, kind: String, code: Int) = PendingIntent.getBroadcast(ctx, code,
        Intent(ctx, CoachRemReceiver::class.java).putExtra("kind", kind), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** matin : chaque jour à 8 h si l'option est active */
    fun schedule(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java); val p = pi(ctx, "matin", 71)
        am.cancel(p)
        // accord retiré (ou jamais donné) : ni bilan du lundi ni suggestion du matin
        if (!ctx.getSharedPreferences("force", Context.MODE_PRIVATE).getBoolean("coach_ok", false)) { am.cancel(pi(ctx, "bilan", 73)); return }
        // lundi 8 h 30 : bilan de la semaine écoulée
        val lundi = Calendar.getInstance().apply { set(Calendar.DAY_OF_WEEK, Calendar.MONDAY); set(Calendar.HOUR_OF_DAY, 8); set(Calendar.MINUTE, 30); set(Calendar.SECOND, 0)
            if (timeInMillis < System.currentTimeMillis() + 30_000) add(Calendar.WEEK_OF_YEAR, 1) }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, lundi.timeInMillis, pi(ctx, "bilan", 73))
        if (!CoachData.d.remMorning) return
        val k = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 8); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); if (timeInMillis < System.currentTimeMillis() + 30_000) add(Calendar.DAY_OF_YEAR, 1) }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, k.timeInMillis, p)
    }
    /** Arrête tout ce que le coach fait seul : alarmes (matin, lundi, debrief) et notifications en attente. */
    fun cancelAll(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.cancel(pi(ctx, "matin", 71)); am.cancel(pi(ctx, "debrief", 72)); am.cancel(pi(ctx, "bilan", 73))
        ctx.getSystemService(NotificationManager::class.java).let { n -> n.cancel(44); n.cancel(45); n.cancel(46) }
    }

    /** « Retirer mon accord » (Réglages → Coach ; Philippe, 12 décembre 2026 13 h 13 : « 5. Ok ») : coach_ok à faux, suggestion du jour,
     *  bilan automatique et rappels arrêtés ; l'accord est redemandé au prochain échange avec le coach. */
    fun withdraw(ctx: Context) {
        ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().putBoolean("coach_ok", false).remove("coachsug").apply()
        cancelAll(ctx)
    }

    /** appelé quand une séance est enregistrée */
    fun afterSession(ctx: Context) {
        if (!CoachData.d.remDebrief || !ctx.getSharedPreferences("force", Context.MODE_PRIVATE).getBoolean("coach_ok", false)) return
        ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 30 * 60_000L, pi(ctx, "debrief", 72))
    }

    /** Bilan de la semaine écoulée, s'il manque : fait par l'alarme du lundi ou à l'ouverture de l'appli ; notification quand il est prêt. */
    suspend fun weekly(ctx: Context) {
        val p = ctx.getSharedPreferences("force", Context.MODE_PRIVATE)
        if (!p.getBoolean("coach_ok", false) || Store.sb == null) return
        val lundi = CoachApi.lundiDuBilan(java.time.LocalDate.now())
        // une seule tentative par semaine et par jour (évite de redemander à chaque ouverture si le coach ne répond pas)
        val essai = lundi.toString() + "/" + java.time.LocalDate.now()
        if (p.getString("bilan_auto_essai", null) == essai) return
        withTimeoutOrNull(15_000) { runCatching { Store.sb!!.auth.awaitInitialization() } }
        if (Store.sb!!.auth.currentSessionOrNull() == null) return
        p.edit().putString("bilan_auto_essai", essai).apply()
        val txt = CoachApi.bilanSemaine(lundi) ?: return
        SessionService.channels(ctx)
        val open = PendingIntent.getActivity(ctx, 4, Intent(ctx, MainActivity::class.java).putExtra("tab", 9), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ctx.getSystemService(NotificationManager::class.java).notify(46,
            NotificationCompat.Builder(ctx, Reminder.CH).setSmallIcon(R.drawable.ic_stat).setAutoCancel(true).setContentIntent(open)
                .setContentTitle(t("Ton bilan de la semaine est prêt", "Your weekly review is ready"))
                .setContentText(txt).setStyle(NotificationCompat.BigTextStyle().bigText(txt)).build())
    }

    fun fire(ctx: Context, kind: String) {
        runCatching { CoachData.load(ctx) }
        if (kind == "matin") schedule(ctx)
        val p = ctx.getSharedPreferences("force", Context.MODE_PRIVATE)
        if (!p.getBoolean("coach_ok", false)) return
        if (kind == "matin" && !CoachData.d.remMorning) return
        if (kind == "debrief" && !CoachData.d.remDebrief) return
        if (kind == "debrief") {
            val last = runCatching { Prog.load(ctx); Store.init(ctx); Store.log.value.maxByOrNull { it.d }?.d }.getOrNull() ?: return
            if (p.getLong("coachdebrief", 0L) == last) return // déjà débriefée
        }
        SessionService.channels(ctx)
        val open = PendingIntent.getActivity(ctx, 3, Intent(ctx, MainActivity::class.java).putExtra("tab", 9), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val (ti, tx) = if (kind == "debrief") t("Comment s'est passée ta séance ?", "How did your workout go?") to t("Dis-le au coach : il ajuste tes prochaines charges.", "Tell the coach: it adjusts your next loads.")
            else t("Ta suggestion du jour", "Your daily suggestion") to t("Le coach a un conseil pour aujourd'hui.", "The coach has a tip for today.")
        ctx.getSystemService(NotificationManager::class.java).notify(if (kind == "debrief") 45 else 44,
            NotificationCompat.Builder(ctx, Reminder.CH).setSmallIcon(R.drawable.ic_stat).setAutoCancel(true).setContentIntent(open).setContentTitle(ti).setContentText(tx).build())
    }
}

class CoachRemReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val kind = i.getStringExtra("kind") ?: "matin"
        if (kind != "bilan") { CoachRem.fire(ctx, kind); return }
        // bilan : appel au coach (jusqu'à 45 s) hors du fil principal, le récepteur reste actif jusqu'à la fin
        val fin = goAsync()
        runCatching { CoachData.load(ctx) }; CoachRem.schedule(ctx)
        runCatching { L.load(ctx); Prog.load(ctx); GearStore.load(ctx); Store.init(ctx); CoachState.load(ctx) }
        CoroutineScope(Dispatchers.IO).launch { runCatching { withTimeoutOrNull(55_000) { CoachRem.weekly(ctx) } }; fin.finish() }
    }
}
