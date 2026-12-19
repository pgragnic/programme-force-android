package fr.pgragnic.force

import android.content.Context
import android.content.SharedPreferences
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.handleDeeplinks
import android.content.Intent
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.withLock
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

@Serializable
data class SessRow(val id: String? = null, val d: Long, val data: JsonObject)

@Serializable
data class StateRow(val data: JsonObject)

@Serializable
data class BilanRow(val data: JsonObject, val created_at: String? = null)

@Serializable
data class ProgRow(val id: Long, val data: JsonObject, val note: String? = null)

@Serializable
data class RetourRow(val kind: String, val texte: String, val contact: String? = null, val appli: String? = null)

@Serializable
data class MyRetour(val id: Long, val created_at: String, val kind: String, val texte: String, val reponse: String? = null)

@Serializable
data class DayRow(val date: String, val data: JsonObject)

/** Stockage : copie locale sur le téléphone + synchronisation Supabase quand on est connecté. */
object Store {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; explicitNulls = false; coerceInputValues = true }
    private lateinit var prefs: SharedPreferences
    val log = MutableStateFlow<List<Entry>>(emptyList())
    val st = MutableStateFlow(Settings())
    val sync = MutableStateFlow("")
    val user = MutableStateFlow<String?>(null)
    /** Connexion obligatoire (Philippe, 17 novembre 20 h 25 : « Je souhaite que les utilisateurs soient obligés de s'authentifier pour ouvrir
     *  l'application ? » ; 20 h 28 : « Avec email et connection Google »). signedIn reste vrai hors ligne tant qu'on ne se déconnecte pas ;
     *  authReady passe à vrai dès que l'état de la session est connu (ou après 4 s). */
    val signedIn = MutableStateFlow(false)
    /** « Continuer sans compte » choisi à l'accueil (Philippe, 17 novembre 20 h 31 : « On laisse la possibilité de se connecter sans compte mais
     *  en précisant que dans ce cas , on ne peut pas profiter du coach IA » ; 20 h 35 : « On part là-dessus ») */
    val guest = MutableStateFlow(false)
    /** captures / démonstration : on montre le coach même sans compte */
    var demoCoach = false
    /** coach disponible : connecté (ou démonstration) */
    fun coachOk(u: Any?) = u != null || demoCoach
    fun setGuest(v: Boolean) { guest.value = v; if (::prefs.isInitialized) prefs.edit().putBoolean("guest", v).apply() }
    val authReady = MutableStateFlow(false)
    private fun setSigned(v: Boolean) { signedIn.value = v; if (::prefs.isInitialized) prefs.edit().putBoolean("was_signed", v).apply() }
    val ver = MutableStateFlow(0)
    val days = MutableStateFlow<List<DayRec>>(emptyList())
    /** Dernier bilan de la semaine écrit dans la base (table bilans), s'il y en a un. */
    val bilan = MutableStateFlow<JsonObject?>(null)
    /** Message quand une nouvelle version du programme vient d'arriver. */
    val progNote = MutableStateFlow("")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Flux PKCE (audit de sécurité du 22 novembre 2026, point 2 ; Philippe : « Correction points 1,2,3 ») : les liens de confirmation
    // d'adresse et de nouveau mot de passe ne portent plus les jetons de connexion, seulement un code échangé par cette appli
    // (le vérificateur reste sur le téléphone). Une autre appli qui déclarerait le schéma fr.pgragnic.force ne peut rien en faire.
    // Conséquence : le lien doit être ouvert sur le téléphone qui a fait la demande.
    val sb: SupabaseClient? by lazy {
        if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_KEY.isBlank()) null
        else createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) { install(Auth) { scheme = "fr.pgragnic.force"; host = "login"; flowType = FlowType.PKCE }; install(Postgrest) }
    }

    private var app: Context? = null
    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        app = ctx.applicationContext
        prefs = ctx.getSharedPreferences("force", Context.MODE_PRIVATE)
        // nouvelle installation : rien n'est envoyé au compte avant d'avoir relu ses réglages (voir stateReady) ;
        // installations existantes connectées (pas encore de state_uid) : on garde l'envoi, leurs réglages sont déjà les bons
        stateReady = prefs.getString("state_uid", null) != null || prefs.getString("owner", null) != null
        signedIn.value = prefs.getBoolean("was_signed", false)
        scope.launch { kotlinx.coroutines.delay(4000); authReady.value = true }
        runCatching { log.value = json.decodeFromString<List<Entry>>(prefs.getString("log", "[]")!!) }
        // utilisateurs déjà là avant l'écran d'accueil (séances sur le téléphone) : pas d'accueil imposé, ils sont « sans compte » d'office
        guest.value = prefs.getBoolean("guest", false) || (!signedIn.value && log.value.isNotEmpty())
        runCatching { prefs.getString("bilan", null)?.let { bilan.value = json.parseToJsonElement(it).jsonObject } }
        runCatching { days.value = json.decodeFromString<List<DayRec>>(prefs.getString("days", "[]")!!) }
        runCatching { prefs.getString("st", null)?.let { st.value = stFrom(json.parseToJsonElement(it).jsonObject) } }
        migrate()
        if (sb == null) { sync.value = "Base en ligne non configurée : données gardées sur ce téléphone"; return }
        pullProg()
        scope.launch {
            runCatching { sb!!.auth.awaitInitialization() }
            sb!!.auth.sessionStatus.collect { s ->
                when (s) {
                    is SessionStatus.Authenticated -> { authReady.value = true; setSigned(true); val was = user.value; user.value = s.session.user?.email ?: sb!!.auth.currentUserOrNull()?.email; if (was == null) { pull(); CoachData.pull() } }   // connexion depuis l'appli : signIn / signInGoogle lancent eux-mêmes les deux récupérations
                    is SessionStatus.NotAuthenticated -> { authReady.value = true; if (s.isSignOut) setSigned(false); else if (!prefs.getBoolean("was_signed", false)) signedIn.value = false; user.value = null; sync.value = t("Connecte-toi (Réglages → Compte et sauvegarde) pour sauvegarder en ligne", "Sign in (Settings → Account and backup) to back up online") }
                    else -> {}
                }
            }
        }
    }

    private fun stTo(s: Settings) = buildJsonObject {
        put("c", s.c); put("w", s.w); put("s", s.s); put("rest", s.rest); put("bar", s.bar); put("n2", s.n2); put("n05", s.n05)
        put("upLeg", s.upLeg); put("upBack", s.upBack); put("upTop", s.upTop)
        put("gear", GearStore.online(GearStore.g.value))
        devId()?.let { id -> put("dev", JsonObject(devAll + (id to devLocal()))) }
    }

    // Réglages propres à chaque téléphone (affichage et rappels), gardés en base mais par appareil. Demande de Philippe :
    // « Pour l'affichage je souhaite que ce soit en base et lié au téléphone », puis « Pour les rappels aussi ».
    // Clé : identifiant Android de l'appli sur ce téléphone (stable après réinstallation, différent sur un autre téléphone).
    private var devAll: Map<String, JsonElement> = emptyMap()
    private fun devId(): String? = app?.let { runCatching { android.provider.Settings.Secure.getString(it.contentResolver, android.provider.Settings.Secure.ANDROID_ID) }.getOrNull() }
    private fun devLocal(): JsonObject {
        val a = app; val r = a?.let { Reminder.get(it) } ?: Reminder.Cfg()
        return buildJsonObject {
            put("theme", fr.pgragnic.force.ui.C.mode); put("lang", L.mode)
            put("rem", buildJsonObject { put("on", r.on); put("h", r.h); put("m", r.m); put("days", r.days) })
        }
    }
    /** La semaine du programme avance au calendrier : un nouveau lundi fait passer à la semaine suivante si au moins une séance
     *  de la semaine en cours a été faite depuis son début (sinon la semaine est simplement reprise). */
    fun rollWeek() {
        val a = app ?: return; val g = GearStore.g.value; val m = Prog.mondayOf(System.currentTimeMillis())
        val start = g.wkStart
        if (start == null) { GearStore.save(a, g.copy(wkStart = m)); return }
        // Séance faite après le lundi mais rangée dans l'ancienne semaine (Philippe, 30 novembre 2026 12 h 38, captures de Séance :
        // « Je viens de faire la séance A et c'est comme si elle n'était pas prise en compte alors que je l'ai enregistrée ») :
        // l'appli était restée ouverte depuis la semaine précédente, le passage de semaine ne s'est fait qu'après l'enregistrement.
        // Réparation : une séance d'un ancien cycle (semaine 0 à 7) datée de la semaine en cours, alors que le programme sans fin
        // est déjà en place, est rangée dans la semaine en cours.
        if (start >= m) {
            val cur = st.value
            if (cur.w >= Prog.LEGACY) log.value.filter { it.c == cur.c && it.w < Prog.LEGACY && it.d >= start }.takeIf { it.isNotEmpty() }?.let { stray ->
                stray.forEach { update(it.copy(w = cur.w)) }
                setSettings { it.s = Prog.nextSess(st.value, log.value, days.value) }
            }
            return
        }
        val s = st.value
        // programme sans fin (Philippe, 26 novembre 2026, « Option A ») : plus de cycle de 8 semaines ; les semaines avancent en boucle de 4,
        // un bilan de période toutes les 4 semaines. Un ancien cycle (semaine 0 à 7) passe au programme sans fin à la première semaine suivante.
        var review = false
        val rolled = log.value.any { it.c == s.c && it.w == s.w && it.d >= start }
        if (rolled) {
            val migrating = s.w < Prog.LEGACY; val nw = if (migrating) Prog.LEGACY + (s.w + 1) % 4 else s.w + 1
            setSettings { it.w = nw }
            // séances déjà faites depuis lundi avec l'ancienne semaine : rangées dans la nouvelle
            log.value.filter { it.c == s.c && it.w == s.w && it.d >= m }.forEach { update(it.copy(w = nw)) }
            review = migrating || Prog.idx(nw) == 0
        }
        if (review) Reeval.run(a)
        if (rolled && Reeval.deloadDue(log.value, days.value, System.currentTimeMillis(), s.w)) {
            val dw = st.value.w; GearStore.save(a, GearStore.g.value.let { it.copy(dlWeeks = (it.dlWeeks + dw).toList().takeLast(12).toSet()) })
        }
        setSettings { it.s = Prog.nextSess(st.value, log.value, days.value) }
        GearStore.save(a, GearStore.g.value.copy(wkStart = m))
    }

    /** Affichage ou rappels changés sur ce téléphone : à envoyer en ligne. */
    fun devChanged() {
        prefs.edit().putBoolean("devdirty", true).apply()
        val c = sb ?: return; if (user.value == null) return
        scope.launch { runCatching { c.from("state").upsert(StateRow(stTo(st.value))); prefs.edit().putBoolean("devdirty", false).apply() } }
    }
    /** Réglages de ce téléphone trouvés en base : appliqués, sauf changement local pas encore envoyé. */
    private suspend fun devFromOnline(o: JsonObject?) {
        devAll = o ?: emptyMap()
        val id = devId() ?: return; val a = app ?: return
        val mine = devAll[id] as? JsonObject
        if (mine == null || prefs.getBoolean("devdirty", false)) { devChanged(); return }
        withContext(Dispatchers.Main) {
            mine["theme"]?.jsonPrimitive?.contentOrNull?.let { if (it != fr.pgragnic.force.ui.C.mode) fr.pgragnic.force.ui.C.save(a, it) }
            mine["lang"]?.jsonPrimitive?.contentOrNull?.let { if (it != L.mode) L.save(a, it) }
            (mine["rem"] as? JsonObject)?.let { r ->
                val n = Reminder.Cfg(r["on"]?.jsonPrimitive?.booleanOrNull ?: false, r["h"]?.jsonPrimitive?.intOrNull ?: 18, r["m"]?.jsonPrimitive?.intOrNull ?: 0, r["days"]?.jsonPrimitive?.intOrNull ?: 0b0011011)
                if (n != Reminder.get(a)) Reminder.set(a, n)
            }
        }
    }

    /** Envoie le matériel et le profil avec les réglages. */
    /** Réglages du compte (matériel, durée des séances, cycle / semaine) pas encore relus sur ce téléphone : on n'envoie rien,
     *  sinon les valeurs par défaut d'une nouvelle installation écrasent celles du compte (Philippe, 19 novembre 13 h 12, après
     *  l'installation depuis le Play Store : « j'avais aussi perdu la durée des séances »). */
    @Volatile private var stateReady = true
    fun pushGear() {
        val c = sb ?: return; if (user.value == null || !stateReady) return
        scope.launch { runCatching { c.from("state").upsert(StateRow(stTo(st.value))) } }
    }
    private fun stFrom(o: JsonObject) = Settings(
        o["c"]?.jsonPrimitive?.intOrNull ?: 1, o["w"]?.jsonPrimitive?.intOrNull ?: 0, o["s"]?.jsonPrimitive?.contentOrNull ?: "A",
        o["rest"]?.jsonPrimitive?.intOrNull ?: 30, o["bar"]?.jsonPrimitive?.doubleOrNull ?: 1.8,
        o["n2"]?.jsonPrimitive?.intOrNull ?: 2, o["n05"]?.jsonPrimitive?.intOrNull ?: 6,
        o["upLeg"]?.jsonPrimitive?.intOrNull ?: 2, o["upBack"]?.jsonPrimitive?.intOrNull ?: 3, o["upTop"]?.jsonPrimitive?.intOrNull ?: 3)

    private fun saveLocal() {
        prefs.edit().putString("log", json.encodeToString(log.value)).putString("st", stTo(st.value).toString())
            .putString("days", json.encodeToString(days.value)).putString("dpend", json.encodeToString(dPending.toList()))
            .putString("spend", json.encodeToString(sPend.toList())).putString("ddel", json.encodeToString(dDel.toList())).putString("sdel", json.encodeToString(sDel.toList())).apply()
        ver.value++
    }

    fun setSettings(f: (Settings) -> Unit) {
        val s = st.value; f(s); st.value = Settings(s.c, s.w, s.s, s.rest, s.bar, s.n2, s.n05, s.upLeg, s.upBack, s.upTop); saveLocal()
        val c = sb ?: return
        if (user.value == null || !stateReady) return
        scope.launch { runCatching { c.from("state").upsert(StateRow(stTo(st.value))) } }
    }

    private fun entryJson(e: Entry): JsonObject {
        val o = json.encodeToJsonElement(e).jsonObject
        return JsonObject(o.filterKeys { it != "_id" })
    }

    private val dPending: MutableSet<String> by lazy { runCatching { json.decodeFromString<List<String>>(prefs.getString("dpend", "[]")!!).toMutableSet() }.getOrElse { mutableSetOf() } }

    /** Enregistre (ou remplace) une journée d'activité. */
    fun saveDay(d: DayRec) = saveDays(listOf(d))
    fun saveDays(ds: List<DayRec>) {
        if (ds.isEmpty()) return
        val keys = ds.map { it.date }.toSet()
        days.value = (days.value.filter { it.date !in keys } + ds).sortedBy { it.date }
        dPending += keys; saveLocal()
        pushDays()
    }
    /** Journées supprimées sur le téléphone, à supprimer aussi en ligne (gardé même appli fermée). */
    private val dDel: MutableSet<String> by lazy { runCatching { json.decodeFromString<List<String>>(prefs.getString("ddel", "[]")!!).toMutableSet() }.getOrElse { mutableSetOf() } }

    /** Supprime une journée d'activité saisie (sur le téléphone puis en ligne). */
    fun deleteDay(date: String) {
        days.value = days.value.filter { it.date != date }
        dPending -= date; dDel += date; saveLocal()
        pushDays()
    }

    private suspend fun pushDaysNow(c: SupabaseClient) {
        val todo = days.value.filter { it.date in dPending }
        if (todo.isNotEmpty()) { c.from("days").upsert(todo.map { DayRow(it.date, json.encodeToJsonElement(it).jsonObject) }) { onConflict = "user_id,date" }; dPending -= todo.map { it.date }.toSet() }
        dDel.toList().forEach { d -> c.from("days").delete { filter { eq("date", d) } }; dDel -= d }
        saveLocal()
    }

    private fun pushDays() {
        val c = sb ?: return; if (user.value == null) return
        if (dPending.isEmpty() && dDel.isEmpty()) return
        scope.launch {
            try { pushDaysNow(c) } catch (t: Throwable) { sync.value = "Journée gardée sur le téléphone, envoi plus tard" }
        }
    }

    private var lastPull = 0L
    /** Synchronisation automatique : retour dans l'appli, réseau retrouvé. */
    fun autoSync(force: Boolean = false) {
        pullProg()
        if (sb == null || user.value == null) return
        val pending = sPend.isNotEmpty() || sDel.isNotEmpty() || dPending.isNotEmpty() || dDel.isNotEmpty()
        if (force || pending || System.currentTimeMillis() - lastPull > 60_000) pull()
        // données du coach relues au retour dans l'appli (revue du 12 décembre 2026, point C4 : deux téléphones s'écrasaient)
        CoachData.autoPull()
    }

    /** Lien de confirmation d'e-mail ou de connexion reçu par l'appli. */
    fun handleLink(intent: Intent?) {
        val c = sb ?: return; val i = intent ?: return
        if (i.data?.scheme != "fr.pgragnic.force" || i.data?.host == "spotify") return
        // en PKCE, le lien de retour n'indique plus le type : le marqueur type=recovery est mis dans redirectUrl (resetPassword)
        if (i.dataString?.contains("type=recovery") == true) recovery.value = true
        runCatching { c.handleDeeplinks(i) { sync.value = "Adresse confirmée, connecté" } }
    }

    // ---------- séances : le téléphone est la référence ----------
    // Chaque séance reçoit son identifiant dès sa création sur le téléphone. Les changements (ajout, modification, suppression)
    // sont mis en file et gardés même si l'appli est fermée ; ils partent dès que la base répond. La liste en ligne ne remplace
    // jamais une séance pas encore envoyée, et une suppression faite hors connexion ne « revient » plus.
    private val sPend: MutableSet<Long> by lazy { runCatching { json.decodeFromString<List<Long>>(prefs.getString("spend", "[]")!!).toMutableSet() }.getOrElse { mutableSetOf() } }
    private val sDel: MutableSet<String> by lazy { runCatching { json.decodeFromString<List<String>>(prefs.getString("sdel", "[]")!!).toMutableSet() }.getOrElse { mutableSetOf() } }
    private val lock = kotlinx.coroutines.sync.Mutex()
    private fun newId() = java.util.UUID.randomUUID().toString()

    /** Anciennes versions : séances restées sans identifiant → identifiant donné et envoi mis en file. */
    private fun migrate() {
        if (log.value.none { it._id == null }) return
        log.value = log.value.map { if (it._id == null) it.copy(_id = newId()).also { e -> sPend += e.d } else it }
        saveLocal()
    }

    /** Envoie la file des changements de séances. Renvoie false si quelque chose n'a pas pu partir. */
    private suspend fun pushSessions(c: SupabaseClient): Boolean {
        var ok = true
        log.value.filter { it.d in sPend }.forEach { e ->
            try { c.from("sessions").upsert(SessRow(id = e._id, d = e.d, data = entryJson(e))) { onConflict = "id" }; sPend -= e.d }
            catch (t: Throwable) { ok = false }
        }
        sDel.toList().forEach { id ->
            try { c.from("sessions").delete { filter { eq("id", id) } }; sDel -= id } catch (t: Throwable) { ok = false }
        }
        saveLocal(); return ok
    }

    /** Fusion : séances en ligne, sauf celles supprimées ici, et la version du téléphone pour celles pas encore envoyées. */
    internal fun merge(local: List<Entry>, server: List<Entry>, pend: Set<Long>, del: Set<String>): List<Entry> {
        val mine = local.filter { it.d in pend }
        val keep = server.filter { it._id !in del && mine.none { m -> m._id == it._id || m.d == it.d } }
        return (keep + mine).sortedBy { it.d }
    }

    private fun push() {
        val c = sb ?: return; if (user.value == null) return
        scope.launch { lock.withLock { if (pushSessions(c)) sync.value = t("Synchronisé · ${log.value.size} séances", "Synced · ${log.value.size} sessions") else sync.value = t("Changements gardés sur le téléphone, envoi dès que possible", "Changes kept on this phone, will send when possible") } }
    }

    /** Programme : la dernière version en base, lisible même sans compte. Colonnes nommées (audit de sécurité, point 9) :
     *  user_id pourra ainsi être fermé à la lecture (supabase/programme-colonnes.sql). */
    private var lastProg = 0L
    fun pullProg() {
        val c = sb ?: return
        if (System.currentTimeMillis() - lastProg < 60_000) return
        lastProg = System.currentTimeMillis()
        scope.launch {
            runCatching {
                val r = c.from("programme").select(io.github.jan.supabase.postgrest.query.Columns.list("id", "data", "note")) { order("id", io.github.jan.supabase.postgrest.query.Order.DESCENDING); limit(1) }.decodeList<ProgRow>().firstOrNull()
                if (r != null && r.id > Prog.version) {
                    val why = Prog.check(r.data)
                    if (why != null) { Log.w("UpRep", "programme ${r.id} refusé : $why"); return@launch }
                    if (Live.ses == null) withContext(Dispatchers.Main) {
                        if (Prog.safeApply(r.data)) {
                            prefs.edit().putString("prog", r.data.toString()).putLong("progv", r.id).apply()
                            Prog.version = r.id; ver.value++; progNote.value = "Programme mis à jour" + (r.note?.let { " : $it" } ?: "")
                        }
                    }
                }
            }
        }
    }

    /** Récupère tout depuis Supabase, en envoyant d'abord les changements restés sur le téléphone. */
    private var retry = 0
    fun pull() {
        val c = sb ?: return
        scope.launch {
            lock.withLock {
            try {
                lastPull = System.currentTimeMillis()
                sync.value = "Synchronisation…"
                // attendre que la connexion au compte soit prête (au retour dans l'appli, elle se renouvelle) : sinon la base répond
                // « aucune séance » sans erreur (retour de Philippe : « je me demande pourquoi les séances se "perdent" ? »)
                runCatching { c.auth.awaitInitialization() }
                if (c.auth.currentSessionOrNull() == null) runCatching { c.auth.refreshCurrentSession() }
                // sans connexion au compte prête, la base répondrait « aucune séance » sans erreur : on n'interroge pas, on réessaie
                val uid = c.auth.currentUserOrNull()?.id
                if (c.auth.currentSessionOrNull() == null || uid == null) {
                    sync.value = t("Connexion au compte en cours…", "Connecting to your account…")
                    if (retry++ < 3) scope.launch { kotlinx.coroutines.delay(3000); lastPull = 0; pull() } else sync.value = t("Synchronisation impossible pour l'instant : données gardées sur ce téléphone", "Can't sync right now: data kept on this phone")
                    return@withLock
                }
                retry = 0
                // changement de compte : les séances déjà envoyées appartiennent à l'autre compte (elles y restent en ligne) ; le téléphone
                // reprend celles du compte connecté (retour de Philippe, passage au compte Gmail : « Repartir de zéro sur Gmail »)
                if (prefs.getString("state_uid", null) != uid) stateReady = false
                if (prefs.getString("owner", null) != uid) {
                    log.value = log.value.filter { it.d in sPend }; sDel.clear(); dDel.clear()
                    days.value = days.value.filter { it.date in dPending }; bilan.value = null; prefs.edit().remove("bilan").apply()
                    prefs.edit().putString("owner", uid).apply()
                }
                pushSessions(c)
                val rows = c.from("sessions").select().decodeList<SessRow>()
                val server = rows.mapNotNull { r -> runCatching { json.decodeFromJsonElement<Entry>(r.data).copy(_id = r.id) }.getOrNull() }
                log.value = merge(log.value, server, sPend, sDel)
                runCatching { c.from("state").select().decodeList<StateRow>().also { stateReady = true; prefs.edit().putString("state_uid", uid).apply(); if (it.isEmpty()) pushGear() }.firstOrNull()?.let { r ->
                    st.value = stFrom(r.data)
                    runCatching { devFromOnline(r.data["dev"] as? JsonObject) }
                    val a = app
                    if (a != null) { val gj = r.data["gear"]; if (gj != null) withContext(Dispatchers.Main) { GearStore.fromOnline(a, gj) } else pushGear() }
                } }
                lastProg = 0; pullProg()
                runCatching {
                    bilan.value = c.from("bilans").select { order("created_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING); limit(1) }.decodeList<BilanRow>().firstOrNull()?.data
                    bilan.value?.let { prefs.edit().putString("bilan", it.toString()).apply() }
                }
                // journées : ajouts et suppressions faits hors ligne envoyés d'abord ; une journée supprimée sur le téléphone et pas encore
                // supprimée en ligne ne revient plus, une journée pas encore envoyée garde la version du téléphone
                // (revue du 12 décembre 2026, point D12 : une journée supprimée hors ligne réapparaissait au retour du réseau)
                runCatching {
                    runCatching { pushDaysNow(c) }
                    val dr = c.from("days").select().decodeList<DayRow>()
                    val server = dr.mapNotNull { r -> runCatching { json.decodeFromJsonElement<DayRec>(r.data).copy(date = r.date) }.getOrNull() }
                    days.value = mergeDays(days.value, server, dPending, dDel)
                }
                saveLocal()
                val left = sPend.size + sDel.size
                sync.value = if (left == 0) t("Synchronisé · ${log.value.size} séances", "Synced · ${log.value.size} sessions")
                    else t("Synchronisé · $left changement(s) encore à envoyer", "Synced · $left change(s) still to send")
            } catch (ex: Throwable) {
                sync.value = t("Base injoignable : données gardées sur ce téléphone", "Server unreachable: data kept on this phone")
            }
            }
        }
    }

    /** Fusion des journées : celles du compte, sauf celles supprimées ici, et la version du téléphone pour celles pas encore envoyées. */
    internal fun mergeDays(local: List<DayRec>, server: List<DayRec>, pend: Set<String>, del: Set<String>): List<DayRec> {
        val mine = local.filter { it.date in pend }
        return (server.filter { it.date !in del && mine.none { m -> m.date == it.date } } + mine).sortedBy { it.date }
    }

    fun add(e0: Entry) {
        val e = if (e0._id == null) e0.copy(_id = newId()) else e0
        log.value = log.value + e; sPend += e.d; saveLocal(); push()
        app?.let { runCatching { CoachRem.afterSession(it) } }
    }

    fun update(e0: Entry) {
        val e = if (e0._id == null) e0.copy(_id = log.value.firstOrNull { it.d == e0.d }?._id ?: newId()) else e0
        log.value = log.value.map { if (it.d == e.d) e else it }; sPend += e.d; saveLocal(); push()
    }

    fun delete(e: Entry) {
        val id = log.value.firstOrNull { it.d == e.d }?._id ?: e._id
        log.value = log.value.filter { it.d != e.d }; sPend -= e.d; if (id != null) sDel += id; saveLocal(); push()
    }

    private fun noBase() = t("Base en ligne non configurée.", "Online database not configured.")

    /** Erreur de connexion, de mot de passe ou de suppression du compte, traduite et compréhensible (revue du 12 décembre 2026, point A7 :
     *  « Invalid login credentials », « Unable to resolve host »… s'affichaient tels quels, en anglais). */
    fun authMsg(e: Throwable): String = authMsg(e.message, e is java.io.IOException || generateSequence(e.cause) { it.cause }.any { it is java.io.IOException }
        || e.javaClass.name.contains("HttpRequest") || e.javaClass.name.contains("Timeout"))
    internal fun authMsg(msg: String?, network: Boolean): String {
        val m = msg.orEmpty().lowercase()
        return when {
            network || "unable to resolve host" in m || "failed to connect" in m || "timeout" in m || "timed out" in m || "network" in m || "connection" in m ->
                t("Pas de connexion internet : vérifie le réseau et réessaie.", "No internet connection: check your network and try again.")
            "invalid login credentials" in m || "invalid_credentials" in m || "invalid grant" in m ->
                t("E-mail ou mot de passe incorrect.", "Wrong e-mail or password.")
            "already registered" in m || "already been registered" in m || "user_already_exists" in m || "email_exists" in m ->
                t("Cette adresse e-mail a déjà un compte : connecte-toi, ou touche « Mot de passe oublié ».", "This e-mail already has an account: sign in, or tap “Forgot password”.")
            "email not confirmed" in m || "email_not_confirmed" in m ->
                t("Adresse pas encore confirmée : ouvre l'e-mail reçu sur ce téléphone et touche le lien.", "E-mail not confirmed yet: open the e-mail on this phone and tap the link.")
            "should be different" in m || "same_password" in m -> t("Choisis un mot de passe différent de l'ancien.", "Choose a password different from the old one.")
            "password" in m && ("at least" in m || "weak" in m || "short" in m || "characters" in m) ->
                t("Mot de passe trop faible : choisis-en un plus long, avec des lettres et des chiffres.", "Password too weak: choose a longer one, with letters and numbers.")
            "invalid" in m && "email" in m || "email_address_invalid" in m -> t("Adresse e-mail invalide.", "Invalid e-mail address.")
            "rate limit" in m || "too many" in m || "for security purposes" in m || "over_email_send_rate_limit" in m ->
                t("Trop de tentatives : patiente quelques minutes puis réessaie.", "Too many attempts: wait a few minutes and try again.")
            "jwt" in m || "session" in m || "not authenticated" in m || "non connecté" in m ->
                t("Ta connexion a expiré : déconnecte-toi puis reconnecte-toi, et réessaie.", "Your sign-in has expired: sign out, sign in again and retry.")
            "signups not allowed" in m || "signup_disabled" in m -> t("Les inscriptions sont fermées pour l'instant.", "Sign-ups are closed for now.")
            else -> t("Une erreur est survenue. Réessaie dans un moment.", "Something went wrong. Try again in a moment.")
        }
    }

    suspend fun signIn(email: String, pw: String, create: Boolean): String? {
        val c = sb ?: return noBase()
        return try {
            if (create) c.auth.signUpWith(Email, redirectUrl = "fr.pgragnic.force://login") { this.email = email; password = pw }
            else c.auth.signInWith(Email) { this.email = email; password = pw }
            user.value = c.auth.currentUserOrNull()?.email
            if (user.value == null) t("Compte créé : ouvre l'e-mail reçu sur ce téléphone et touche le lien, l'appli s'ouvrira connectée.", "Account created: open the e-mail on this phone and tap the link, the app will open signed in.")
            else { pull(); CoachData.pull(); null }
        } catch (t: Throwable) { authMsg(t) }
    }

    /** Connexion avec le compte Google du téléphone (bouton visible seulement si l'identifiant Google est configuré). */
    val googleReady get() = BuildConfig.GOOGLE_CLIENT_ID.isNotBlank() && sb != null
    suspend fun signInGoogle(activity: Context): String? {
        val c = sb ?: return noBase()
        return try {
            // nonce (audit de sécurité du 22 novembre 2026, point 11) : Google l'inscrit haché dans le jeton, Supabase le vérifie
            // avec la valeur d'origine ; un jeton Google intercepté ne peut donc pas être rejoué pour ouvrir une session.
            val nonce = java.util.UUID.randomUUID().toString()
            val hash = java.security.MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray()).joinToString("") { "%02x".format(it) }
            val opt = com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_CLIENT_ID).setNonce(hash).build()
            val req = androidx.credentials.GetCredentialRequest.Builder().addCredentialOption(opt).build()
            val res = androidx.credentials.CredentialManager.create(activity).getCredential(activity, req)
            val cred = com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(res.credential.data)
            c.auth.signInWith(io.github.jan.supabase.auth.providers.builtin.IDToken) { idToken = cred.idToken; provider = io.github.jan.supabase.auth.providers.Google; this.nonce = nonce }
            user.value = c.auth.currentUserOrNull()?.email; pull(); CoachData.pull(); null
        } catch (t: androidx.credentials.exceptions.GetCredentialCancellationException) { null }
        catch (t: androidx.credentials.exceptions.NoCredentialException) { t("Connexion Google impossible : aucun compte Google sur ce téléphone.", "Google sign-in failed: no Google account on this phone.") }
        catch (t: Throwable) { t("Connexion Google impossible. ", "Google sign-in failed. ") + authMsg(t) }
    }

    /** Mot de passe oublié : e-mail avec un lien qui ouvre l'appli pour choisir un nouveau mot de passe. */
    val recovery = MutableStateFlow(false)
    suspend fun resetPassword(email: String): String {
        val c = sb ?: return noBase()
        return try { c.auth.resetPasswordForEmail(email, redirectUrl = "fr.pgragnic.force://login?type=recovery"); t("E-mail envoyé : touche le lien sur ce téléphone pour choisir un nouveau mot de passe.", "Email sent: tap the link on this phone to choose a new password.") }
        catch (t: Throwable) { t("Envoi impossible. ", "Couldn't send. ") + authMsg(t) }
    }
    suspend fun newPassword(pw: String): String? {
        val c = sb ?: return noBase()
        return try { c.auth.updateUser { password = pw }; recovery.value = false; null } catch (t: Throwable) { authMsg(t) }
    }

    suspend fun signOut() { runCatching { sb?.auth?.signOut() }; user.value = null; setSigned(false) }

    /** Envoie un avis ou une idée d'amélioration (possible sans compte). */
    suspend fun sendFeedback(kind: String, txt: String, contact: String?): String? {
        val c = sb ?: return "Envoi impossible : base non configurée"
        return try {
            c.from("retours").insert(RetourRow(kind, txt.trim().take(2000), contact?.trim()?.takeIf { it.isNotBlank() }?.take(200),
                "UpRep ${BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE}"))
            null
        } catch (t: Throwable) {
            if (t.message?.contains("Trop de messages") == true) t("Tu as envoyé beaucoup de messages : réessaie dans une heure.", "You've sent a lot of messages: try again in an hour.")
            else "Envoi impossible pour l'instant : vérifie ta connexion et réessaie."
        }
    }

    /** Messages envoyés avec ce compte et réponses reçues (les plus récents d'abord). */
    suspend fun myFeedback(): List<MyRetour> {
        val c = sb ?: return emptyList(); if (user.value == null) return emptyList()
        return runCatching { c.from("retours").select(io.github.jan.supabase.postgrest.query.Columns.list("id", "created_at", "kind", "texte", "reponse")) {
            order("created_at", io.github.jan.supabase.postgrest.query.Order.DESCENDING); limit(20) }.decodeList<MyRetour>() }.getOrElse { emptyList() }
    }

    /** Supprime définitivement le compte et toutes ses données en ligne, puis les données du téléphone. */
    suspend fun deleteAccount(): String? {
        val c = sb ?: return noBase()
        return try {
            c.postgrest.rpc("supprimer_mon_compte")
            runCatching { c.auth.signOut() }
            withContext(Dispatchers.Main) {
                user.value = null; setSigned(false)
                log.value = emptyList(); days.value = emptyList(); bilan.value = null; dPending.clear(); dDel.clear(); sPend.clear(); sDel.clear(); st.value = Settings()
                prefs.edit().remove("log").remove("days").remove("dpend").remove("ddel").remove("spend").remove("sdel").remove("bilan").remove("st").apply()
                // tout le reste du compte sur ce téléphone (revue du 12 décembre 2026, point A5) : coach (discussion, mémoire, objectifs,
                // décisions, bilans, données envoyées, accord, suggestion, adaptation du jour), profil et matériel ; rien ne reste ni ne
                // peut être versé dans un autre compte qui se connecterait ensuite
                app?.let { a ->
                    runCatching { CoachRem.cancelAll(a) }
                    CoachData.reset(a); CoachState.reset(a); Adapt.clear(a); GearStore.reset(a)
                }
                prefs.edit().remove("coach_ok").remove("coachsug").remove("coachdebrief").remove("bilan_auto_essai").remove("owner").remove("state_uid").remove("devdirty").apply()
                stateReady = false
                // retour à l'écran d'accueil (ni connecté, ni « sans compte ») puis au premier lancement (profil vide)
                setGuest(false)
                ver.value++
                sync.value = t("Compte supprimé", "Account deleted")
            }
            null
        } catch (t: Throwable) { t("Suppression impossible. ", "Couldn't delete. ") + authMsg(t) }
    }
}
