package fr.pgragnic.force

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import fr.pgragnic.force.ui.PLAB
import fr.pgragnic.force.ui.Session
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import kotlin.math.ceil
import kotlin.math.max

/** Séance en cours, partagée entre l'écran et la notification (survit à l'écran éteint). */
object Live {
    var ses by mutableStateOf<Session?>(null)
    private var v: Voice? = null
    fun voice(ctx: Context) = v ?: Voice(ctx.applicationContext).also { v = it }

    fun begin(ctx: Context, s: Session) {
        ses = s
        // séance gardée dans les préférences à chaque étape : reprise possible si Android ferme l'appli (Reprise)
        val app = ctx.applicationContext
        s.onChange = { full -> if (ses === s) runCatching { Reprise.save(app, s, full) } }
        runCatching { Reprise.save(app, s, true) }
        val i = Intent(ctx, SessionService::class.java)
        runCatching { if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i) }
    }
    fun end(ctx: Context) { ses?.onChange = null; ses = null; Reprise.clear(ctx); runCatching { ctx.stopService(Intent(ctx, SessionService::class.java)) } }
}

/**
 * Séance en cours gardée sur le téléphone (revue du 12 décembre 2026, B1 : si Android tuait l'appli en pleine séance, séries notées
 * et position étaient perdues). Les étapes sont enregistrées au démarrage (et quand une pause est allongée), la position et les séries
 * à chaque changement d'étape ; l'écran Séance propose « Reprendre la séance » ou « Abandonner », le jour même seulement.
 */
object Reprise {
    private const val KP = "seance_p"; private const val KE = "seance_e"
    @Serializable class Etat(val jour: String, val c: Int, val w: Int, val s: String, val pi: Int, val pt: Double, val runSec: Double,
                             val sets: Map<String, List<SetRec>> = emptyMap(), val ran: Set<String> = emptySet(), val secs: Map<String, Double> = emptyMap(),
                             val suiteOf: Long? = null, val debut: Long = 0L, val rempl: Map<String, String> = emptyMap(),
                             val feels: Map<String, String> = emptyMap())
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("force", Context.MODE_PRIVATE)
    private fun today() = java.time.LocalDate.now().toString()
    private val debuts = java.util.WeakHashMap<Session, Long>()

    fun etat(s: Session, jour: String = today(), debut: Long = System.currentTimeMillis()) =
        Etat(jour, s.c, s.w, s.s, s.pi, s.pt, s.runSec, s.sets.mapValues { it.value.toList() }, s.ran.toSet(), s.secs.toMap(), s.suiteOf, debut, s.remplaces.toMap(), s.feels.toMap())

    fun save(ctx: Context, s: Session, full: Boolean) {
        val d = debuts.getOrPut(s) { System.currentTimeMillis() }
        val e = prefs(ctx).edit().putString(KE, Json.encodeToString(Etat.serializer(), etat(s, debut = d)))
        if (full) e.putString(KP, phasesJson(s.P))
        e.apply()
    }
    fun clear(ctx: Context) { prefs(ctx).edit().remove(KE).remove(KP).apply() }

    /** séance sauvegardée aujourd'hui (null sinon, ou si illisible) */
    fun get(ctx: Context): Pair<Etat, List<Phase>>? = runCatching {
        val p = prefs(ctx); val e = Json.decodeFromString(Etat.serializer(), p.getString(KE, null) ?: return null)
        if (!valable(e.jour, today())) return null
        val P = phasesOf(p.getString(KP, null) ?: return null)
        if (e.pi !in P.indices) null else e to P
    }.getOrNull()
    /** une séance sauvegardée ne se reprend que le jour même */
    fun valable(jour: String, aujourdhui: String) = jour == aujourdhui

    /** recrée la séance sauvegardée, en pause à l'étape où elle s'était arrêtée */
    fun session(e: Etat, P: List<Phase>, voice: Voice): Session = Session(e.c, e.w, e.s, P, voice).apply {
        e.sets.forEach { (k, v) -> sets[k] = v.toMutableList() }
        ran += e.ran; secs += e.secs; remplaces += e.rempl; feels += e.feels; runSec = e.runSec; suiteOf = e.suiteOf
        resume(e.pi, e.pt)
    }.also { debuts[it] = e.debut }

    fun phasesJson(P: List<Phase>): String = JsonArray(P.map { p ->
        buildJsonObject {
            put("k", p.k); put("blk", p.blk); put("n", p.n); put("det", p.det); put("tip", p.tip); put("dur", p.dur)
            p.pose?.let { put("pose", it) }; put("ei", p.ei); put("set", p.set); p.ex?.let { put("ex", it) }; put("inv", p.inv)
            p.tp?.let { l -> put("tp", JsonArray(l.map { JsonPrimitive(it) })) }; put("rt", p.rt); put("reps", p.reps); p.m?.let { put("m", it) }
            put("nodb", p.nodb); p.chg?.let { put("chg", it) }; p.next?.let { nx -> put("next", P.indexOf(nx)) }
            p.ghostTp?.let { l -> put("gtp", JsonArray(l.map { JsonPrimitive(it) })) }
        }
    }).toString()

    fun phasesOf(txt: String): List<Phase> {
        val a = Json.parseToJsonElement(txt).jsonArray.map { it.jsonObject }
        fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.contentOrNull
        fun JsonObject.d(k: String) = this[k]?.jsonPrimitive?.doubleOrNull ?: 0.0
        fun JsonObject.i(k: String) = this[k]?.jsonPrimitive?.intOrNull ?: 0
        fun JsonObject.b(k: String) = this[k]?.jsonPrimitive?.booleanOrNull ?: false
        fun JsonObject.l(k: String) = this[k]?.jsonArray?.map { it.jsonPrimitive.double }
        val P = a.map { o -> Phase(o.s("k") ?: "rest", o.s("blk") ?: "", o.s("n") ?: "", o.s("det") ?: "", o.s("tip") ?: "", o.d("dur"), o.s("pose"),
            o["ei"]?.jsonPrimitive?.intOrNull ?: -1, o.i("set"), o.s("ex"), o.b("inv"), o.l("tp"), o.d("rt"), o.i("reps"), o.s("m"), o.b("nodb"), o.s("chg"), null, o.l("gtp")) }
        a.forEachIndexed { i, o -> o["next"]?.jsonPrimitive?.intOrNull?.let { P[i].next = P.getOrNull(it) } }
        return P
    }
}

/** Boutons de la notification (écran verrouillé compris). */
class SessionAction : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        val s = Live.ses ?: return
        when (i.action) {
            "fr.pgragnic.force.TOGGLE" -> s.toggle()
            "fr.pgragnic.force.NEXT" -> s.next()
            "fr.pgragnic.force.PREV" -> s.prev()
        }
        SessionService.refresh(ctx)
    }
}

/** Service au premier plan : fait avancer la séance et affiche la notification avec le minuteur. */
class SessionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wl: PowerManager.WakeLock? = null
    private var shown = ""

    companion object {
        const val CH = "seance"; const val ID = 42
        private var inst: SessionService? = null
        fun refresh(ctx: Context) { inst?.update(true) }
        fun channels(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            // noms des catégories dans la langue de l'appli (revue du 12 décembre 2026, E3) ; recréer une catégorie existante met à jour son nom
            nm.createNotificationChannel(NotificationChannel(CH, t("Séance en cours", "Workout in progress"), NotificationManager.IMPORTANCE_LOW).apply {
                description = t("Minuteur et boutons pendant la séance", "Timer and controls during the workout"); lockscreenVisibility = Notification.VISIBILITY_PUBLIC; setShowBadge(false) })
            nm.createNotificationChannel(NotificationChannel(Reminder.CH, t("Rappel de séance", "Workout reminder"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = t("Rappel quand une séance est prévue", "Reminder when a workout is planned") })
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate(); inst = this; channels(this)
        wl = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "force:seance").apply { setReferenceCounted(false); acquire(3 * 3600_000L) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = build()
        ServiceCompat.startForeground(this, ID, n, if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        scope.coroutineContext.cancelChildren()
        scope.launch {
            while (isActive) {
                val s = Live.ses ?: break
                if (s.started) s.tick()
                update(false)
                if (s.done) break
                delay(200)
            }
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun pi(a: String) = PendingIntent.getBroadcast(this, a.hashCode(), Intent(a).setPackage(packageName).setClass(this, SessionAction::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun build(): Notification {
        val s = Live.ses
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(this, CH).setSmallIcon(R.drawable.ic_stat).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC).setCategory(NotificationCompat.CATEGORY_WORKOUT).setContentIntent(open).setSilent(true)
        if (s == null) return b.setContentTitle(t("Séance", "Workout")).build()
        val p = s.P[s.pi]
        val rem = max(0.0, p.dur - s.pt)
        b.setContentTitle(tr(PLAB[p.k] ?: "") + " · " + tr(p.n)).setContentText(if (s.run) tr(p.blk) else t("En pause · ", "Paused · ") + tr(p.blk))
        b.setSubText(Prog.weekLabel(s.w))
        if (s.run && p.dur > 0) b.setUsesChronometer(true).setChronometerCountDown(true).setWhen(System.currentTimeMillis() + (rem * 1000).toLong()).setShowWhen(true)
        else b.setShowWhen(false).setContentText(t("En pause · ${ceil(rem).toInt()} s restantes", "Paused · ${ceil(rem).toInt()} s left"))
        b.addAction(0, t("Précédent", "Previous"), pi("fr.pgragnic.force.PREV"))
        b.addAction(0, if (s.run) t("Pause", "Pause") else t("Reprendre", "Resume"), pi("fr.pgragnic.force.TOGGLE"))
        b.addAction(0, t("Suivant", "Next"), pi("fr.pgragnic.force.NEXT"))
        b.setProgress(1000, ((s.elapsed / max(1.0, s.totalDur)) * 1000).toInt().coerceIn(0, 1000), false)
        return b.build()
    }

    fun update(force: Boolean) {
        val s = Live.ses ?: return
        val key = "${s.pi}/${s.run}/${(s.elapsed / 30).toInt()}"
        if (!force && key == shown) return
        shown = key
        runCatching { getSystemService(NotificationManager::class.java).notify(ID, build()) }
    }

    override fun onDestroy() { inst = null; scope.cancel(); runCatching { wl?.release() }; super.onDestroy() }
}
