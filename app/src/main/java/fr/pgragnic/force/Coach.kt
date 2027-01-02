package fr.pgragnic.force

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.max

// Coach conversationnel (Philippe, 14 novembre 2026 : « L'idée serait qu'il y ait une vraie discussion entre l'application et l'utilisateur »,
// « Et que de cette discussion découle les séances adaptées », « L'application proposerait des suggestions », « Et suivant les réponses
// adapterait les séances » ; maquette du parcours validée : « Ok pour maquette du parcours »).
// L'appli parle à la fonction Supabase « coach » (supabase/functions/coach), qui garde la clé de l'API Claude.

@Serializable data class CoachRep(val de: String, val vers: String, val raison: String? = null)
// kg : charge précise demandée par l'utilisateur (Philippe, 28 novembre 2026 7 h 50, après « Mets la prochaine séance de l'oiseau à 3,8lg » :
// « Je préfère que le coach puisse réellement fixer la charge du prochain exercice »)
@Serializable data class CoachLoad(val id: String, val sens: Int = 0, val raison: String? = null, val kg: Double? = null) {
    // charge précise plafonnée à 200 kg (revue du 12 décembre 2026, point C13) : la carte reste à valider par l'utilisateur
    val ok get() = id in Prog.EX && (kg != null && kg > 0 && kg <= 200 || kg == null && (sens == 1 || sens == -1))
}
@Serializable data class CoachGene(val zone: String, val jours: Int)
@Serializable data class CoachPlan(val seance: String? = null, val repos: Boolean? = null, val duree_max: Int? = null, val series_moins: Int? = null,
                                   val remplacements: List<CoachRep> = emptyList(), val explications: List<String> = emptyList(),
                                   val charges: List<CoachLoad> = emptyList(), val gene: CoachGene? = null, val sans_materiel_jours: Int? = null) {
    /** le plan change-t-il la séance du jour (et pas seulement les jours suivants) ? */
    val today get() = seance != null || duree_max != null || (series_moins ?: 0) > 0 || remplacements.isNotEmpty() || gene != null || sans_materiel_jours != null
}

/** Décisions du coach qui durent (charges, zones ménagées, sans matériel), gardées sur le téléphone et avec le compte (coach_data, champ st :
 *  revue du 12 décembre 2026, point C3 : elles étaient perdues sur un 2e téléphone ou après réinstallation). t : dernière modification. */
@Serializable data class CoachSt(val bias: Map<String, CoachState.Bias> = emptyMap(), val genes: Map<String, String> = emptyMap(), val noGear: String? = null, val t: Long = 0)

/**
 * Ce que le coach a décidé pour plusieurs jours (Philippe, 14 novembre 17 h 22 : « Tous les ajouts ») :
 * cran de charge pour la prochaine fois, zone à ménager quelques jours, séances au poids du corps (vacances).
 */
object CoachState {
    @Serializable data class Bias(val dir: Int, val t: Long, val kg: Double? = null)
    private val js = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private var s = CoachSt()
    /** copie actuelle, pour la sauvegarde avec le compte */
    val snap: CoachSt get() = s
    var v by mutableIntStateOf(0)
    private fun today() = java.time.LocalDate.now()
    private fun live(until: String) = runCatching { !java.time.LocalDate.parse(until).isBefore(today()) }.getOrDefault(false)
    val bias get() = s.bias
    /** plan du coach simulé pour l'avant / après de la carte (jamais enregistré) */
    var preview: CoachPlan? = null
    /** zones ménagées et date de fin (incluse) */
    val genes: Map<String, String> get() = s.genes.filterValues { live(it) } +
        (preview?.gene?.takeIf { it.zone in Gear.LIMITS.map { l -> l.first } }?.let { mapOf(it.zone to today().plusDays(it.jours.coerceIn(1, 14).toLong() - 1).toString()) } ?: emptyMap())
    val noGear: String? get() = preview?.sans_materiel_jours?.let { today().plusDays(it.coerceIn(1, 21).toLong() - 1).toString() } ?: s.noGear?.takeIf { live(it) }
    private val BW = setOf("chair", "wall", "mat")
    /** matériel et restrictions effectivement utilisés par le programme */
    private var effIn: Gear? = null; private var effKey = ""; private var effOut: Gear? = null
    fun eff(g: Gear): Gear {
        if (disabled) return g
        val key = "$v|${today()}|${preview?.hashCode()}"
        if (g === effIn && key == effKey) return effOut!!
        effIn = g; effKey = key; effOut = effRaw(g); return effOut!!
    }
    private fun effRaw(g: Gear): Gear {
        val gz = genes.keys; val ng = noGear != null
        if (gz.isEmpty() && !ng) return g
        return g.copy(limits = g.limits + gz, items = if (ng) g.items.filter { it in BW }.toSet() + "mat" else g.items)
    }
    fun load(ctx: Context) { s = runCatching { js.decodeFromString<CoachSt>(ctx.getSharedPreferences("force", Context.MODE_PRIVATE).getString("coachst", null) ?: return) }.getOrDefault(CoachSt()) }
    private fun write(ctx: Context) { ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().putString("coachst", js.encodeToString(CoachSt.serializer(), s)).apply(); v++; Adapt.v++ }
    private fun save(ctx: Context) { s = s.copy(t = System.currentTimeMillis()); write(ctx); CoachData.stChanged() }
    /** copie du compte plus récente (autre téléphone) : remplace celle du téléphone, sans renvoi */
    fun fromAccount(ctx: Context, n: CoachSt) { if (n != s) { s = n; write(ctx) } }
    /** tout effacer (suppression du compte) */
    fun reset(ctx: Context) { s = CoachSt(); preview = null; ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().remove("coachst").apply(); v++; Adapt.v++ }
    fun apply(ctx: Context, p: CoachPlan) {
        val now = System.currentTimeMillis()
        var b = s.bias; p.charges.filter { it.ok }.forEach { b = b + (it.id to Bias(if (it.kg != null) 0 else it.sens, now, it.kg)) }
        var gz = s.genes; p.gene?.takeIf { it.zone in Gear.LIMITS.map { l -> l.first } }?.let { gz = gz + (it.zone to today().plusDays(it.jours.coerceIn(1, 14).toLong() - 1).toString()) }
        val ng = p.sans_materiel_jours?.let { today().plusDays(it.coerceIn(1, 21).toLong() - 1).toString() } ?: s.noGear
        s = s.copy(bias = b, genes = gz, noGear = ng); save(ctx)
    }
    /** annule ce qu'un plan a mis en place pour plusieurs jours */
    fun undo(ctx: Context, p: CoachPlan) {
        s = s.copy(bias = s.bias - p.charges.map { it.id }.toSet(), genes = p.gene?.let { s.genes - it.zone } ?: s.genes, noGear = if (p.sans_materiel_jours != null) null else s.noGear); save(ctx)
        if (p.repos == true) ReposCoach.clear(ctx)
    }
    /** calcule [block] sans aucune décision du coach (pour repérer ce qu'il a changé dans la séance) */
    var disabled = false
    fun endGene(ctx: Context, zone: String) { s = s.copy(genes = s.genes - zone); save(ctx) }
    fun endBias(ctx: Context, id: String) { s = s.copy(bias = s.bias - id); save(ctx) }
    fun endNoGear(ctx: Context) { s = s.copy(noGear = null); save(ctx) }
    fun fmt(d: String) = runCatching { java.time.LocalDate.parse(d).format(java.time.format.DateTimeFormatter.ofPattern("d MMM", L.loc)) }.getOrDefault(d)
}
@Serializable data class CoachReply(val texte: String = "", val choix: List<String> = emptyList(), val plan: CoachPlan? = null, val erreur: String? = null,
                                    val restant: Int? = null, val retenir: List<String> = emptyList(), val usage: JsonObject? = null,
                                    val musique: List<Morceau> = emptyList())
/** Morceau proposé par le coach pour la musique de la séance (Spotify.kt). */
@Serializable data class Morceau(val artiste: String = "", val titre: String = "")

/** Adaptation de la séance du jour décidée avec le coach ; ne vaut que pour la date du jour. */
object Adapt {
    @Serializable private data class Saved(val day: String, val maxMin: Int? = null, val less: Int = 0, val swaps: Map<String, String> = emptyMap(), val notes: List<String> = emptyList(),
                                           val why: Map<String, String> = emptyMap())
    private var saved: Saved? = null
    /** adaptation simulée pour l'avant / après (Philippe, 15 novembre 10 h 24-10 h 25 : « je ne vois pas le nouveau plan complet ! »,
     *  « En fait il faudrait un avant/après », « Histoire de voir ce qu'apporte le coach comme modifications ») */
    private var pv: Saved? = null; private var pvOn = false
    private val cur: Saved? get() = if (pvOn) pv else saved
    /** change à chaque modification, pour recalculer l'écran Séance */
    var v by mutableIntStateOf(0)
    private fun today() = java.time.LocalDate.now().toString()
    val on get() = cur?.day == today()
    val maxMin get() = if (on) cur?.maxMin else null
    val less get() = if (on) cur?.less ?: 0 else 0
    val notes: List<String> get() = if (on) cur?.notes.orEmpty() else emptyList()
    fun swap(id: String) = if (on) cur?.swaps?.get(id) ?: id else id
    /** raison donnée par le coach pour l'exercice qui en remplace un autre aujourd'hui */
    /** exercices mis par le coach aujourd'hui (non retouchés par Recup) */
    fun targets(): Set<String> = if (on) cur?.swaps?.values?.toSet().orEmpty() else emptySet()
    fun whyOf(id: String): String? = if (on) cur?.let { c -> c.swaps.entries.firstOrNull { it.value == id }?.let { c.why[it.key] } } else null
    /** Calcule [block] comme si le coach n'avait rien changé. */
    fun <T> without(block: () -> T): T {
        pv = null; pvOn = true; CoachState.disabled = true
        try { return block() } finally { pvOn = false; CoachState.disabled = false }
    }

    fun load(ctx: Context) {
        saved = runCatching { Json.decodeFromString<Saved>(ctx.getSharedPreferences("force", Context.MODE_PRIVATE).getString("adapt", null) ?: return) }.getOrNull()
    }
    private fun save(ctx: Context) {
        ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().putString("adapt", cur?.let { Json.encodeToString(Saved.serializer(), it) }).apply(); v++
    }
    private fun planned(p: CoachPlan, s: String): Saved? {
        val st = Store.st.value
        val inSess = Prog.orderEx(st.c, s, st.w, st)
        val ok = p.remplacements.filter { r -> r.de in Prog.EX && r.vers in Prog.EX && (r.vers in Prog.alternatives(r.de, inSess) || Recup.ready(r.vers)) }.associate { it.de to it.vers }
        return if (p.seance != null || p.duree_max != null || (p.series_moins ?: 0) > 0 || ok.isNotEmpty())
            Saved(today(), p.duree_max?.coerceIn(15, 90), (p.series_moins ?: 0).coerceIn(0, 2), ok, p.explications.take(6),
                p.remplacements.filter { it.de in ok && !it.raison.isNullOrBlank() }.associate { it.de to it.raison!! }) else saved
    }
    /** Applique un plan du coach. Les remplacements ne sont gardés que s'ils font partie des variantes autorisées par l'appli. */
    fun apply(ctx: Context, p: CoachPlan) {
        val st = Store.st.value
        p.seance?.takeIf { it in Prog.sess(st.c) }?.let { s -> Store.setSettings { it.s = s } }
        val n = planned(p, Store.st.value.s)
        CoachState.apply(ctx, p)
        saved = n
        save(ctx)
        // « Jour de repos » accepté : carte « Repos aujourd'hui » pour la journée, sans rappel (C9, ReposCoach)
        if (p.repos == true) ReposCoach.set(ctx)
    }
    /** Calcule [block] comme si le plan était appliqué, sans rien enregistrer. */
    fun <T> preview(p: CoachPlan, s: String, block: () -> T): T {
        val n = planned(p, s)
        pv = n; pvOn = true; CoachState.preview = p
        try { return block() } finally { pvOn = false; pv = null; CoachState.preview = null }
    }
    fun clear(ctx: Context) { saved = null; save(ctx) }
}

object CoachApi {
    /** nom de la fonction Supabase déployée par Philippe (code : supabase/functions/coach/index.ts), 14 novembre 16 h 21 */
    const val FN = "clever-service"
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    /** pour « Ce que le coach reçoit » : créé une fois (plus à chaque message) */
    private val jsonLisible = Json { prettyPrint = true }

    /** Semaine du programme en cours envoyée au coach : séances faites (dans l'ordre, avec la date) et séances restantes. */
    fun semaineEnCours(log: List<Entry>, st: Settings, z: java.time.ZoneId = java.time.ZoneId.systemDefault()): JsonObject {
        val wk = log.filter { it.c == st.c && it.w == st.w }.sortedBy { it.d }
        return buildJsonObject {
            putJsonArray("seances_faites") { wk.forEach { e -> addJsonObject { put("seance", e.s); put("date", java.time.Instant.ofEpochMilli(e.d).atZone(z).toLocalDate().toString()) } } }
            putJsonArray("seances_restantes") { Prog.sess(st.c).keys.filter { k -> wk.none { it.s == k } }.forEach { add(it) } }
        }
    }

    /** Lundi de la dernière semaine complète (lundi au dimanche) avant le jour donné : celle du bilan automatique. */
    fun lundiDuBilan(jour: java.time.LocalDate): java.time.LocalDate = jour.with(java.time.DayOfWeek.MONDAY).minusWeeks(1)

    /** Séances faites du lundi au dimanche de la semaine donnée, dans l'ordre. */
    fun seancesDeLaSemaine(log: List<Entry>, monday: java.time.LocalDate, z: java.time.ZoneId = java.time.ZoneId.systemDefault()): List<Entry> =
        log.filter { val j = java.time.Instant.ofEpochMilli(it.d).atZone(z).toLocalDate(); !j.isBefore(monday) && j.isBefore(monday.plusDays(7)) }.sortedBy { it.d }

    /** Demande envoyée au coach pour le bilan de la semaine. */
    fun demandeBilan(monday: java.time.LocalDate, faites: List<Entry>, z: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val fmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", if (L.en) java.util.Locale.ENGLISH else java.util.Locale.FRENCH)
        // sans lettre de séance (revue du 12 décembre 2026, point C8) : rang dans la semaine
        val liste = faites.withIndex().joinToString(", ") { (i, e) -> java.time.Instant.ofEpochMilli(e.d).atZone(z).toLocalDate().format(fmt) + " : " + t("séance", "workout") + " ${i + 1} (" + tr(e.f) + ")" }
        val dim = monday.plusDays(6)
        return t("Fais-moi le bilan de la semaine dernière, du lundi ${monday.format(fmt)} au dimanche ${dim.format(fmt)}. Séances faites cette semaine-là : $liste. Les conseils valent pour la semaine qui commence.",
            "Give me the review of last week, from Monday ${monday.format(fmt)} to Sunday ${dim.format(fmt)}. Workouts done that week: $liste. The tips are for the week starting now.")
    }

    /** Contexte envoyé au coach : profil, matériel, programme, séance proposée et ses variantes, récupération, dernières séances, pas.
     *  upTo : échanges avec le coach pris jusqu'à cet instant (ouverture de l'écran du coach), pour que le contexte ne change pas
     *  d'un message à l'autre et que la mise en cache serve (revue du 12 décembre 2026, point C5). */
    fun context(upTo: Long = Long.MAX_VALUE): JsonObject {
        val st = Store.st.value; val g = GearStore.g.value; val log = Store.log.value; val days = Store.days.value
        val MU = Ressenti.sur(Recovery.muscles(log, days), log)
        Prog.computeLoads(log, st) // charges à jour (dernière séance et décisions du coach comprises)
        // séance d'origine (sans ajustement de récupération) : le coach part d'elle, et reçoit à part ce que l'appli ajuste (Philippe,
        // 21 novembre 20 h 35 : « Est-ce qu'on n'aurait pas intérêt à déléguer ça à l'IA ? » ; « On part là-dessus » : règles de l'appli
        // en base, le coach affine)
        val order = Recup.without { Prog.orderEx(st.c, st.s, st.w, st) }
        val rec = if (Prog.doneIn(st.c, st.w, st.s)) emptyList() else Recup.plan(st.c, order.filter { it !in Balance.extraIds || it in Prog.sessEx(st.c, st.s) })
        val readyEx = Recup.readyList(st.c, 8)
        return buildJsonObject {
            put("aujourdhui", java.time.LocalDate.now().toString())
            putJsonObject("profil") {
                put("objectif", g.obj)
                // lettres de séance cachées à l'écran (4 décembre 2026, « A ») : le coach ne les cite pas
                put("consigne_affichage", "L'utilisateur ne voit plus les lettres des séances (A à F) : ne les cite jamais ; parle d'une séance par ses muscles travaillés ou par son rang dans la semaine (séance 3/6).")
                // isolation des bras et des épaules : double progression (Philippe, 7 décembre 2026)
                put("consigne_isolation", "Isolation des bras et des épaules (oiseau, élévations latérales, curls, extensions triceps) : l'appli fait monter les répétitions de 12 à 15, une par séance réussie proprement, puis ajoute un cran de charge et repart à 12. Pour ces exercices, propose plutôt des répétitions en plus qu'une hausse de charge.")
                // prise de muscle (Philippe, 4 décembre 2026, point 5) : consigne envoyée avec le contexte, sans changer la fonction Supabase
                if (g.obj == "muscle") put("consigne_objectif", "Prise de muscle : insiste sur la progression des charges (double progression : un cran de plus dès que toutes les séries sont réussies) et sur la régularité (environ 10 séries par semaine pour chaque grand muscle). Ne parle d'alimentation ou de protéines que si l'utilisateur le demande.")
                put("niveau", when (g.level) { 0 -> "débutant"; 1 -> "intermédiaire"; 2 -> "confirmé"; else -> null })
                putJsonArray("zones_prioritaires") { g.zones.forEach { add(it) } }
                putJsonArray("restrictions_sante") { g.limits.forEach { add(it) } }
            }
            putJsonArray("materiel") { g.items.forEach { add(it) } }
            putJsonObject("programme") { put("cycle", st.c); put("semaine", Prog.weekNo(st.w)); put("semaines", Prog.blockLen(st.w)); put("programme_sans_fin", st.w >= Prog.LEGACY); put("semaine_de_decharge", Prog.isDl(st.w)); put("seances_par_semaine", g.perWeek); put("duree_max_habituelle", g.maxMin)
                put("series", Prog.W(st.w).s); put("repetitions", Prog.W(st.w).r) }
            putJsonArray("seances") { Prog.sess(st.c).forEach { (k, s) -> addJsonObject { put("lettre", k); put("titre", tr(s.t)) } } }
            put("seance_proposee", st.s)
            // séance qui vient d'être faite, à part de la séance proposée ensuite (Philippe, 1er décembre 2026 13 h 35 : après la séance B,
            // le coach disait « Bravo, tu as terminé ta séance C ! » en citant les exercices de la C, séance proposée ensuite)
            log.maxByOrNull { it.d }?.let { e -> putJsonObject("derniere_seance_faite") {
                put("seance", e.s); put("date", java.time.Instant.ofEpochMilli(e.d).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()); put("ressenti", e.f)
                putJsonArray("exercices") { e.ex.forEach { x -> add(tr(x.n)) } }
            } }
            // séances de la semaine du programme en cours (Philippe, 19 novembre 18 h 57 : « Ce qui est indiqué sur la première image n'est
            // pas cohérent avec les autres images ? » — le coach proposait la séance A déjà faite et comptait une séance D pas encore faite)
            put("semaine_du_programme_en_cours", semaineEnCours(log, st))
            putJsonArray("exercices") { order.forEach { id -> addJsonObject {
                put("id", id); put("nom", tr(Prog.EX[id]?.n ?: id)); put("charge", tr(Prog.load(id, st.w, st)))
                if (id in Prog.ISO_DP) put("double_progression", true)
                putJsonArray("muscles") { (Prog.MAP[id] ?: emptyMap()).filter { it.value >= .7 }.keys.forEach { add(tr(it)) } }
                putJsonArray("alternatives") { (Prog.alternatives(id, order).take(6) + readyEx.filter { it !in order }).distinct().forEach { a -> addJsonObject { put("id", a); put("nom", tr(Prog.EX[a]?.n ?: a)) } } }
            } } }
            // ce que l'appli fait d'office selon la récupération (muscle visé : 80 %, muscle en appui : 60 %) ; un remplacement décidé par le coach passe avant
            putJsonArray("ajustements_recuperation_par_l_appli") { rec.forEach { ch -> addJsonObject {
                put("exercice", ch.id); put("action", when (ch.kind) { "swap" -> "remplace"; "drop" -> "retire"; else -> "une_serie_de_moins" })
                ch.to?.let { put("par", it) }; put("muscle", tr(ch.muscle)); put("recuperation_pct", ch.pct) } } }
            putJsonObject("recuperation") { Recovery.MUS.forEach { put(tr(it), MU.R[it]) } }
            put("regle_recuperation", "Un exercice est adapté par l'appli si son muscle visé est à 80 % ou moins, ou si un muscle en appui (les fessiers au squat) est sous 60 %. Un muscle en appui entre 60 et 80 % ne pose pas de problème.")
            putJsonArray("muscles_que_l_utilisateur_sent_prets") { Ressenti.muscles(log).forEach { add(tr(it)) } }
            putJsonArray("surcharges") { Recovery.MUS.filter { MU.over(it) }.forEach { add(tr(it)) } }
            putJsonArray("dernieres_seances") { log.sortedByDescending { it.d }.take(5).forEach { e -> addJsonObject {
                put("date", java.time.Instant.ofEpochMilli(e.d).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()); put("seance", e.s); put("cycle", e.c); put("semaine", Prog.weekNo(e.w)); put("ressenti", e.f)
                putJsonArray("exercices") { e.ex.forEach { x -> addJsonObject { put("id", x.id); put("nom", tr(x.n)); put("kg", x.kg); put("objectif", x.target); put("fait", x.done)
                    // isolation en double progression : pas de cran +1 / −1 au debrief (revue du 12 décembre 2026, point C6)
                    if (x.id in Prog.ISO_DP) put("double_progression", true)
                    // charge que l'appli a prévue pour la prochaine fois (progression automatique) : c'est elle qui compte (Philippe, 30 novembre 2026
                    // 13 h 11, le coach disait « l'oiseau reste à 3,8 kg » alors que l'appli l'avait baissé à 2,8 kg : « L'application gagne »)
                    Prog.loads[x.id]?.get(0)?.takeIf { x.kg > 0 }?.let { put("prochaine_charge_kg", it) }
                    // charge fixée par le coach et validée par l'utilisateur : elle l'emporte (Philippe, 1er décembre 13 h 41 : « C'est le coach qui gagne »)
                    CoachState.bias[x.id]?.takeIf { b -> x.kg > 0 && log.none { o -> o.d > b.t && o.ex.any { it.id == x.id } } }?.let { put("prochaine_charge_fixee_par_le_coach", true) }
                    x.sets.mapNotNull { it.res }.takeIf { it.isNotEmpty() }?.let { r -> put("reserve_moyenne", r.average()) } } } }
            } } }
            putJsonObject("adaptations_en_cours") {
                putJsonObject("zones_menagees_jusqu_au") { CoachState.genes.forEach { (z, d) -> put(z, d) } }
                put("sans_materiel_jusqu_au", CoachState.noGear)
                putJsonArray("charges_a_ajuster") { CoachState.bias.forEach { (id, b) -> addJsonObject { put("id", id); if (b.kg != null) put("kg", b.kg) else put("sens", b.dir) } } }
            }
            Balance.compute(log).let { b -> putJsonObject("equilibre_4_semaines") {
                putJsonObject("series_par_semaine") { b.sets.forEach { (m, v) -> put(mus(m), Math.round(v * 10) / 10.0) } }
                putJsonArray("desequilibres") { b.pairs.filter { it.state != 0 }.forEach { add(it.advice) } }
                putJsonArray("peu_travailles") { b.low.forEach { add(tr(it)) } }
                putJsonArray("rattrapage_cette_semaine") { val l = Balance.weekRes().pairs.filter { it.state != 0 }; l.forEach { add(if (it.state == -1) it.a else it.b) }
                    if (Balance.tirage4 && l.none { it.id == "pp" && it.state == 1 }) add(t("Tirage", "Pull")) }
            } }
            // mémoire du coach sur 30 jours (Philippe, 15 novembre 11 h 15 : « Je voudrais que le coach se souvienne des 30 derniers jours ») :
            // échanges résumés (texte coupé à 240 caractères, 80 messages au plus) et décisions prises, en plus de la conversation en cours
            val lim30 = System.currentTimeMillis() - 30 * 864e5.toLong()
            fun dd(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
            putJsonArray("echanges_30_derniers_jours") { CoachData.d.msgs.filter { it.t >= lim30 && it.t < upTo && it.text.isNotBlank() }.takeLast(80).forEach { m -> addJsonObject {
                put("date", dd(m.t)); put("qui", if (m.coach) "coach" else "utilisateur"); put("texte", m.text.take(240)) } } }
            putJsonArray("decisions_30_derniers_jours") { CoachData.d.journal.filter { it.id >= lim30 && it.id < upTo }.take(30).forEach { e -> addJsonObject {
                put("date", dd(e.id)); put("decision", e.title); put("pourquoi", e.why.take(200)); put("annulee", e.undone) } } }
            putJsonArray("objectifs") { CoachData.d.goals.forEach { g -> addJsonObject { put("objectif", g.text); put("date", g.date) } } }
            putJsonArray("ce_que_tu_sais_de_l_utilisateur") { CoachData.d.memo.forEach { add(it.text) } }
            // badges gagnés depuis 7 jours (Philippe, 12 décembre 2026, coach : « Oui, en passant ») ; absent s'il n'y en a pas.
            // Calculé d'après l'historique et la date du jour : identique d'un message à l'autre (contexte figé, point C5)
            runCatching { val now = System.currentTimeMillis(); Badges.recents(Badges.calcul(log, Badges.SEUIL, now), now) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { bs ->
                putJsonArray("badges_recents") { bs.forEach { b -> addJsonObject { put("badge", Badges.nom(b)); put("date", java.time.Instant.ofEpochMilli(b.d).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()) } } }
            }
            // date du jour et jour marqué, pour ne plus confondre hier et aujourd'hui (Philippe, 17 décembre 2026 19 h 20, capture de la
            // suggestion « tu as déjà fait 15 000 pas hier... pardon, aujourd'hui » ; 19 h 22 : « Ok pour les 3 corrections »)
            val auj = java.time.LocalDate.now().toString(); put("date_du_jour", auj)
            putJsonArray("activite_3_jours") { days.sortedByDescending { it.date }.take(3).forEach { d -> addJsonObject { put("date", d.date); put("aujourd_hui", d.date == auj); put("pas", d.steps); put("activite", d.act); put("pas_avec_sac", d.rsteps) } } }
        }
    }

    /** Un échange avec le coach. messages : alternance user / assistant, en commençant par user.
     *  cx : contexte figé par l'écran du coach (sinon calculé maintenant). */
    suspend fun ask(messages: List<Pair<String, String>>, mode: String = "avant", cx: JsonObject? = null): CoachReply = withContext(Dispatchers.IO) {
        val a = Store.sb?.auth
        // pas de compte : « Le coach a besoin d'un compte » ; compte connecté mais session expirée : renouvelée, sinon « reconnecte-toi »
        // (revue du 12 décembre 2026, point C10)
        if (a == null || Store.user.value == null && a.currentUserOrNull() == null) return@withContext CoachReply(erreur = "compte")
        var tok = runCatching { a.currentAccessTokenOrNull() }.getOrNull()
            ?: runCatching { a.refreshCurrentSession(); a.currentAccessTokenOrNull() }.getOrNull()
            ?: return@withContext CoachReply(erreur = "session")
        val body = runCatching { buildJsonObject {
            val c0 = cx ?: context(); CoachData.setSent(jsonLisible.encodeToString(JsonObject.serializer(), c0))
            put("lang", if (L.en) "en" else "fr"); put("mode", mode); put("ton", CoachData.d.ton); put("context", c0)
            // 19 derniers messages au plus, jamais une réponse du coach en tête (point C1 : la fonction en garde 20 et refusait
            // une liste qui commençait par le coach) ; chaque message plafonné à 2 000 caractères comme dans la fonction
            putJsonArray("messages") { lastTurns(messages).forEach { (r, t) -> addJsonObject { put("role", r); put("content", t) } } }
        }.toString() }.getOrElse { return@withContext CoachReply(erreur = "api") }
        runCatching {
            var (code, txt) = post(body, tok)
            // 401 : session renouvelée, une seule nouvelle tentative
            if (code == 401) {
                tok = runCatching { a.refreshCurrentSession(); a.currentAccessTokenOrNull() }.getOrNull() ?: return@runCatching CoachReply(erreur = "session")
                val r2 = post(body, tok); code = r2.first; txt = r2.second
            }
            val r = runCatching { json.decodeFromString<CoachReply>(txt) }.getOrElse { CoachReply(erreur = "api") }
            if (code == 429 || r.erreur == "quota") CoachData.setLeft(0)
            r.restant?.let { CoachData.setLeft(it.coerceAtLeast(0)) }
            r.usage?.let { CoachData.setUsage(mode, it) }
            // ce que l'utilisateur a dit de durable (« je n'aime pas les burpees ») : retenu, visible et supprimable dans « Ce que sait le coach » ;
            // rien qui touche à la santé (point C13), même si le modèle le propose
            r.retenir.map { it.trim().take(160) }.filter { it.isNotBlank() && !sensible(it) && CoachData.d.memo.none { m -> m.text.equals(it, true) } }.take(3).forEach { f ->
                withContext(Dispatchers.Main) { CoachData.update { d -> d.copy(memo = d.memo + CMemo(System.nanoTime(), f)) } } }
            when {
                code == 401 -> r.copy(erreur = "session")
                code !in 200..299 && r.erreur == null -> r.copy(erreur = if (code == 404) "absent" else "api")
                // lettre de séance retirée de toutes les réponses (discussion, debrief, bilan du lundi, suggestion) : Philippe, 19 décembre 2026
                // 18 h 16, à « faut-il aussi retirer la lettre de séance du bilan du lundi et de la discussion avec le coach ? » : « Oui »
                else -> r.copy(texte = sansLettre(r.texte))
            }
        }.getOrElse { CoachReply(erreur = "reseau") }
    }

    private fun post(body: String, tok: String): Pair<Int, String> {
        val c = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/functions/v1/" + FN).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 45000
        c.setRequestProperty("Content-Type", "application/json"); c.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
        c.setRequestProperty("Authorization", "Bearer $tok")
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        val txt = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        return code to txt
    }

    /** Messages envoyés : 19 derniers au plus, en commençant par l'utilisateur, 2 000 caractères au plus chacun. */
    fun lastTurns(m: List<Pair<String, String>>): List<Pair<String, String>> =
        m.takeLast(19).dropWhile { it.first != "user" }.map { (r, x) -> r to x.take(2000) }

    /** Préférence à ne pas retenir : santé, corps, intimité (filet de sécurité en plus de la règle donnée au coach). */
    private val SENSIBLE = Regex("douleur|bless|maladi|médica|médecin|traitement|opération|opéré|enceinte|grossesse|diabèt|cardiaque|asthm|hernie|tendin|arthros|dépression|anxiét|mal au|mal à|mal aux|injur|illness|disease|medicat|pregnan|surgery|diabet|\\bpain|\\bhurt",
        RegexOption.IGNORE_CASE)
    fun sensible(s: String) = SENSIBLE.containsMatchIn(s)

    /** suggestion du jour (une par jour au plus, gardée sur le téléphone) */
    suspend fun suggestion(ctx: Context): String? {
        val p = ctx.getSharedPreferences("force", Context.MODE_PRIVATE)
        // accord retiré ou pas de compte : plus de suggestion, même gardée
        if (!p.getBoolean("coach_ok", false) || Store.user.value == null) return null
        // gardée pour la journée, mais refaite après une nouvelle séance ou si la séance proposée change
        val d = java.time.LocalDate.now().toString() + "/" + (Store.log.value.maxOfOrNull { it.d } ?: 0) + "/" + Store.st.value.s
        p.getString("coachsug", null)?.let { if (it.startsWith("$d|")) return sansLettre(it.substringAfter("|")).ifBlank { null } }
        val r = ask(listOf("user" to t("Une suggestion pour aujourd'hui ?", "A suggestion for today?")), "suggestion")
        // échec gardé pour la journée (revue du 12 décembre 2026, point C11) : la suggestion n'est plus redemandée à chaque affichage
        // de l'écran Séance ; seule l'absence de compte ou de session n'est pas retenue (rien n'a été envoyé)
        if (r.erreur != null) { if (r.erreur != "compte" && r.erreur != "session") p.edit().putString("coachsug", "$d|").apply(); return null }
        val txt = sansLettre(r.texte.trim())
        p.edit().putString("coachsug", "$d|$txt").apply(); return txt.ifBlank { null }
    }
    /** Lettre de séance retirée du texte du coach : « ta séance E (bas du corps…) » → « ta séance (bas du corps…) ». La consigne donnée au coach
     *  (« jamais de lettre de séance », 17 décembre 2026) n'était pas toujours suivie (Philippe, 19 décembre 2026 14 h, capture de l'écran Séance :
     *  « Le coach écrit encore « ta séance E »). */
    private val LETTRE = Regex("""\b([Ss]éance|[Ww]orkout|[Ss]ession) [A-H]\b(?![\p{L}'’])""")
    fun sansLettre(s: String) = LETTRE.replace(s) { it.groupValues[1] }
    /** Bilan automatique de la semaine écoulée (lundi au dimanche), rangé dans « Bilans » sous la date du lundi.
     *  Philippe, 3 décembre 2026 20 h 34, « Je ne vois plus de bilans ? » (le bilan n'était fait qu'à la demande) ; 20 h 35, à « automatique
     *  chaque lundi, ou à la demande ? » et « une notification quand il est prêt ? » : « 1. Automatique », « 2. Oui pour notification ».
     *  Rien si la semaine est sans séance ou si le bilan existe déjà. Renvoie le texte écrit, ou null. */
    suspend fun bilanSemaine(monday: java.time.LocalDate): String? {
        val key = monday.toString()
        if (key in CoachData.d.bilans) return null
        val faites = seancesDeLaSemaine(Store.log.value, monday)
        if (faites.isEmpty()) return null
        val q = demandeBilan(monday, faites)
        val r = ask(listOf("user" to q), "bilan")
        if (r.erreur != null || r.texte.isBlank()) return null
        withContext(Dispatchers.Main) { CoachData.update { it.copy(bilans = it.bilans + (key to r.texte.trim())) } }
        return r.texte.trim()
    }

    /** Message lisible pour chaque erreur (revue du 12 décembre 2026, point C10) : « réessaie » seulement quand ça peut marcher. */
    fun errText(e: String) = when (e) {
        "compte" -> t("Le coach a besoin d'un compte : Réglages → Compte et sauvegarde.", "The coach needs an account: Settings → Account and backup.")
        "session" -> t("Ta connexion au compte a expiré : reconnecte-toi dans Réglages → Compte et sauvegarde.", "Your sign-in has expired: sign in again in Settings → Account and backup.")
        "quota" -> t("Tu as atteint la limite de messages du jour. Le coach revient demain !", "You've reached today's message limit. The coach is back tomorrow!")
        "quota_commun" -> t("Le coach est très demandé aujourd'hui, réessaie demain.", "The coach is in high demand today, try again tomorrow.")
        "reseau" -> t("Pas de connexion pour l'instant. Réessaie dans un moment.", "No connection right now. Try again in a moment.")
        "trop_long" -> t("Ta demande est trop longue pour le coach : raccourcis ton message.", "Your request is too long for the coach: shorten your message.")
        "requete", "absent", "cle" -> t("Le coach n'est pas disponible pour le moment.", "The coach isn't available at the moment.")
        else -> t("Le coach ne répond pas pour l'instant. Réessaie dans un moment.", "The coach isn't answering right now. Try again in a moment.")
    }
}

/** Série par défaut moins l'allègement du jour, jamais sous 1. */
fun adaptSets(n: Int) = max(1, n - Adapt.less)


/** Ce qu'un plan change, en phrases lisibles : avant / après de la séance du jour, puis ce qui dure plusieurs jours. */
object PlanText {
    class Line(val before: String?, val after: String?, val why: String?, val same: Boolean)
    class Diff(val beforeN: Int, val afterN: Int, val beforeMin: Int, val afterMin: Int, val lines: List<Line>)

    private fun zoneName(z: String) = tr(Gear.LIMITS.firstOrNull { it.first == z }?.second ?: z)
    /** « Genou ménagé », « Épaule ménagée » */
    fun zoneOff(z: String) = zoneName(z) + t(if (z in setOf("cheville", "hanche", "epaule")) " ménagée" else " ménagé", " protected")

    /** Avant / après de la séance [s] (séance du jour par défaut) avec le plan, sans rien enregistrer. */
    fun diff(p: CoachPlan): Diff? = runCatching {
        val st = Store.st.value; val log = Store.log.value
        fun snap(s: String): Pair<List<Pair<String, Int>>, Int> {
            val P = Prog.phases(st.c, st.w, s, st.rest, st, log)
            return Prog.orderEx(st.c, s, st.w, st).map { id -> id to P.count { it.k == "work" && it.ex == id } } to ((P.sumOf { it.dur } + 59) / 60).toInt()
        }
        val s1 = p.seance?.takeIf { it in Prog.sess(st.c) } ?: st.s
        val (b, bm) = snap(st.s); val (a, am) = Adapt.preview(p, s1) { snap(s1) }
        val gz = p.gene?.zone
        fun nm(id: String) = tr(Prog.EX[id]?.n ?: id)
        fun lab(id: String, n: Int) = nm(id) + " · $n × " + Prog.work(id, st.w).label
        val lines = (0 until maxOf(b.size, a.size)).map { i ->
            val x = b.getOrNull(i); val y = a.getOrNull(i)
            when {
                x != null && y != null && x == y -> Line(lab(x.first, x.second), null, null, true)
                x != null && y != null && x.first == y.first -> Line(nm(x.first) + t(" · ${x.second} → ${y.second} séries", " · ${x.second} → ${y.second} sets"), null,
                    when { (p.series_moins ?: 0) > 0 -> t("Moins de séries aujourd'hui", "Fewer sets today"); p.duree_max != null -> t("Pour tenir en ${p.duree_max} min", "To fit in ${p.duree_max} min"); else -> null }, false)
                else -> Line(x?.let { lab(it.first, it.second) }, y?.let { lab(it.first, it.second) },
                    p.remplacements.firstOrNull { it.de == x?.first && it.vers == y?.first }?.raison
                        ?: if (gz != null && x != null && gz in (Prog.EX[x.first]?.stress ?: emptyList())) zoneOff(gz)
                        else if (p.sans_materiel_jours != null) t("Sans matériel", "No equipment")
                        else if (p.seance != null && p.seance != st.s) t("Autre séance : ", "Other workout: ") + Recup.titre(Prog.orderEx(st.c, s1, st.w, st))
                        else if (y == null && p.duree_max != null) t("Pour tenir en ${p.duree_max} min", "To fit in ${p.duree_max} min") else null, false)
            }
        }
        Diff(b.size, a.size, bm, am, lines)
    }.getOrNull()

    /** Résumé des changements pour le journal. */
    fun changes(p: CoachPlan, dd: Diff?): List<String> {
        val out = ArrayList<String>()
        dd?.lines?.filter { !it.same }?.forEach { l -> out += when {
            l.after == null && l.before != null && l.before.contains("→") -> l.before
            l.after == null -> (l.before ?: "") + t(" : retiré", " : removed")
            l.before == null -> t("Ajouté : ", "Added: ") + l.after
            else -> l.before.substringBefore(" · ") + " → " + l.after.substringBefore(" · ")
        } + (l.why?.let { " ($it)" } ?: "") }
        if (dd != null && dd.beforeMin != dd.afterMin) out += t("Durée : ≈ ${dd.beforeMin} → ≈ ${dd.afterMin} min", "Duration: ≈ ${dd.beforeMin} → ≈ ${dd.afterMin} min")
        p.gene?.let { out += zoneOff(it.zone) + t(" pendant ${it.jours} jour${if (it.jours > 1) "s" else ""} : exercices qui la sollicitent remplacés", " for ${it.jours} day(s): exercises that load it replaced") }
        p.sans_materiel_jours?.let { out += t("Séances au poids du corps pendant $it jour(s)", "Bodyweight workouts for $it day(s)") }
        p.charges.filter { it.ok }.forEach { c -> out += (if (c.kg != null) t("Prochaine fois : ${tr(Prog.EX[c.id]?.n ?: c.id)} à ${Prog.loadTxt(c.id, Prog.snap(c.id, c.kg))}", "Next time: ${tr(Prog.EX[c.id]?.n ?: c.id)} at ${Prog.loadTxt(c.id, Prog.snap(c.id, c.kg))}")
            else t("Prochaine fois : ${tr(Prog.EX[c.id]?.n ?: c.id)} ${if (c.sens > 0) "+1 cran" else "−1 cran"}", "Next time: ${tr(Prog.EX[c.id]?.n ?: c.id)} ${if (c.sens > 0) "+1 step" else "−1 step"}")) +
            (c.raison?.let { " ($it)" } ?: "") }
        if (out.isEmpty()) out += p.explications
        return out
    }

    fun title(p: CoachPlan): String = when {
        p.gene != null -> zoneOff(p.gene.zone) + t(" ${p.gene.jours} jour${if (p.gene.jours > 1) "s" else ""}", " ${p.gene.jours} day(s)")
        p.sans_materiel_jours != null -> t("Sans matériel ${p.sans_materiel_jours} jour(s)", "No equipment ${p.sans_materiel_jours} day(s)")
        p.repos == true -> t("Jour de repos", "Rest day")
        p.charges.size == 1 && p.charges[0].kg != null && !p.today -> p.charges[0].let { c -> t("${tr(Prog.EX[c.id]?.n ?: c.id)} à ${Prog.loadTxt(c.id, Prog.snap(c.id, c.kg!!))} la prochaine fois", "${tr(Prog.EX[c.id]?.n ?: c.id)} at ${Prog.loadTxt(c.id, Prog.snap(c.id, c.kg))} next time") }
        p.charges.isNotEmpty() && !p.today -> t("Charges ajustées pour la prochaine fois", "Loads adjusted for next time")
        p.seance != null && p.seance != Store.st.value.s -> t("Autre séance à la place", "Another workout instead")
        p.duree_max != null -> t("Séance raccourcie à ${p.duree_max} min", "Workout shortened to ${p.duree_max} min")
        else -> t("Séance du jour adaptée", "Today's workout adapted")
    }
}
