package fr.pgragnic.force

import android.content.Context
import kotlinx.serialization.json.*
import kotlin.math.*

/** Données du programme (exportées de la page web) et logique de séance. */
class Ex(val id: String, val n: String, val l: String, val tip: String, val m: String?, val inv: Boolean,
         val dr: Int, val kg0: Double?, val cues: List<String>,
         /** matériel requis (« a|b » = l'un ou l'autre), type de charge (kg, band, bw), outil affiché, articulations sollicitées */
         val eq: List<String> = emptyList(), val lt: String = "bw", val tool: String = "", val stress: List<String> = emptyList(),
         val pose: String = id, val band: List<List<String>> = emptyList(), val f0: Double? = null,
         /** rythme propre (mouvements explosifs : swing, slam), à la place du tempo de la semaine */
         val tp: List<Double>? = null,
         /** erreurs à éviter, affichées dans la fiche de l'exercice (tools/avoid.py) */
         val avoid: List<String> = emptyList())

class Week(val t: String, val s: Int, val r: Int, val tp: List<Double>, val pl: Int, val note: String)

class Sess(val t: String, val warm: List<String>, val ex: List<String>, val cool: List<String>)

class Work(val dur: Double, val reps: Int, val rt: Double, val tp: List<Double>, val label: String)

/** Une étape de la séance guidée. */
data class Phase(
    val k: String, var blk: String = "", var n: String = "", var det: String = "", var tip: String = "",
    var dur: Double = 0.0, var pose: String? = null, val ei: Int = -1, val set: Int = 0, var ex: String? = null,
    val inv: Boolean = false, val tp: List<Double>? = null, val rt: Double = 0.0, val reps: Int = 0,
    val m: String? = null, var nodb: Boolean = false, var chg: String? = null, var next: Phase? = null,
    var ghostTp: List<Double>? = null
)

class Settings(var c: Int = 1, var w: Int = 0, var s: String = "A", var rest: Int = 30,
               var bar: Double = 1.8, var n2: Int = 2, var n05: Int = 6,
               /** séances réussies avant une hausse de charge, par groupe (Philippe, 14 novembre 2026 : réglable par groupe) */
               var upLeg: Int = 2, var upBack: Int = 3, var upTop: Int = 3)

/** Un exercice enregistré dans une séance. */
@kotlinx.serialization.Serializable
data class SetRec(val r: Int, val res: Int? = null)

@kotlinx.serialization.Serializable
data class ExRec(val id: String, val n: String, val kg: Double = 0.0, val target: Int, val unit: String = "reps",
                 val sets: List<SetRec> = emptyList(), val done: Int, val f: String = "Juste bien",
                 /** heure du bloc où l'exercice a été fait, séance en 3 fois (Blocs) : la récupération part de cette heure
                  *  (Philippe, 17 décembre 2026 23 h 43 : « Heure réelle par bloc (Recommandé) ») ; null = heure de la séance */
                 val t: Long? = null)

@kotlinx.serialization.Serializable
data class Entry(val d: Long, val c: Int = 1, val w: Int, val s: String, val f: String = "Juste bien",
                 val rest: Int? = null, val ex: List<ExRec> = emptyList(), val bw: Double? = null,
                 val kcal: Double? = null, val _id: String? = null,
                 /** durée réelle de la séance en secondes (temps en marche du lecteur, pauses de l'utilisateur exclues) */
                 val dur: Int? = null)

object Prog {
    lateinit var raw: JsonObject
    val EX = LinkedHashMap<String, Ex>()
    val WEEKS = ArrayList<Week>()
    /** Semaines 0 à 7 : cycle de 8 semaines des versions précédentes. À partir de 8 : programme sans fin, boucle de 4 semaines
     *  (prise en main, volume, tempo lent, consolidation ; Philippe, 26 novembre 2026 : « Option A »). */
    const val LEGACY = 8
    fun idx(w: Int) = if (w < LEGACY) w else (w - LEGACY) % 4
    /** Semaine de décharge : celle de l'ancien cycle (semaine 8) ou une semaine déclenchée par la fatigue (Reeval.deloadDue). */
    fun isDl(w: Int) = w == 7 || w in gear.dlWeeks
    fun W(w: Int): Week = if (isDl(w)) WEEKS[7] else WEEKS[idx(w)]
    /** Position dans le bloc de 4 semaines (1 à 4), ou numéro de semaine dans l'ancien cycle de 8. */
    /** Nom de la semaine affiché : « Semaine 1/4 · charges modérées » (Philippe, 4 décembre 2026 1 h 02 : « Prise en main n'est explicite je trouve » ;
     *  1 h 04 : « Ok pour C »). Anciens cycles de 8 semaines : nom d'origine. */
    fun weekLabel(w: Int): String = when {
        isDl(w) -> t("Semaine de décharge · récupération", "Deload week · recovery")
        w < LEGACY -> tr(W(w).t)
        else -> t("Semaine ${idx(w) + 1}/4 · ", "Week ${idx(w) + 1}/4 · ") +
            listOf(t("charges modérées", "moderate loads"), t("2 répétitions de plus", "2 more reps"), t("descente lente", "slow lowering"), t("3 × 12 propres", "clean 3 × 12"))[idx(w)]
    }
    fun weekNo(w: Int) = if (w < LEGACY) w + 1 else idx(w) + 1
    fun blockLen(w: Int) = if (w < LEGACY) 8 else 4
    /** Semaines avant le prochain bilan (0 = bilan à la prochaine semaine). */
    fun weeksToReview(w: Int) = if (w < LEGACY) 0 else 3 - idx(w)
    val SESS1 = LinkedHashMap<String, Sess>()
    val SESS2 = LinkedHashMap<String, Sess>()
    val WU = HashMap<String, List<JsonElement>>()
    val COOLN = HashMap<String, String>()
    val MAP = HashMap<String, Map<String, Double>>()
    lateinit var HEAVY: Set<String>; lateinit var BIG: Set<String>; lateinit var CORE: Set<String>
    val METP = HashMap<String, Double>()
    val FEF = HashMap<String, Double>()

    /** Version du programme en cours : 0 = celle livrée avec l'appli, sinon numéro de la version en base. */
    var version = 0L

    /** Part de la séance (pondérée par muscle principal) qui sollicite des muscles pas encore récupérés (< 75 %), et ces muscles. */
    fun tired(ids: List<String>, R: Map<String, Int>): Pair<Double, List<String>> {
        val w = HashMap<String, Double>(); ids.forEach { id -> MAP[id]?.forEach { (k, v) -> w[k] = (w[k] ?: 0.0) + v } }
        val tot = w.values.sum().takeIf { it > 0 } ?: return 0.0 to emptyList()
        val t = w.filter { (k, v) -> v >= .7 && (R[k] ?: 100) < 75 }
        return t.values.sum() / tot to t.keys.sortedBy { R[it] ?: 100 }
    }

    /** Prochaine séance : celle qui ménage le mieux les muscles en récupération ; à égalité, celle faite il y a le plus longtemps. */
    fun nextSess(st: Settings, log: List<Entry>, days: List<DayRec>): String = Recup.without { nextSess0(st, log, days) }
    private fun nextSess0(st: Settings, log: List<Entry>, days: List<DayRec>): String {
        val R = Ressenti.sur(Recovery.muscles(log, days), log).R
        val last = sess(st.c).keys.associateWith { s -> log.filter { it.s == s }.maxOfOrNull { it.d } ?: 0L }
        // d'abord une séance pas encore faite cette semaine du programme (avec E et F, chacune a son tour), puis celle qui ménage le mieux les muscles
        val doneW = log.filter { it.c == st.c && it.w == st.w }.map { it.s }.toSet()
        val sh = sess(st.c).keys.associateWith { tired(orderEx(st.c, it, st.w, st), R).first }
        val pick = sess(st.c).keys.minWith(compareBy<String>({ if (it in doneW) 1 else 0 }, { (sh[it]!! * 10).roundToInt() }, { last[it] }))
        // séance prévue sur des muscles encore en récupération : on propose à la place celle qui ménage le mieux le corps, même déjà faite
        // cette semaine ; la séance prévue reste proposée (« Faire la séance E quand même ») (Philippe, 21 novembre 18 h 56 : « Actuellement
        // j'ai une séance E en S3 qui travaille les jambes alors que les muscles des jambes ont déjà bien travaillés » ; choix « Proposer une autre séance »)
        // une séance faite est figée (Philippe, 21 novembre 21 h 22 : « Une fois qu'une séance est faite, elle est figée ») : le
        // remplacement se choisit parmi les séances pas encore faites ; sinon la séance prévue reste, adaptée exercice par exercice (Recup)
        return postponeAlt(st, sh.filterKeys { it == pick || it !in doneW }, last, pick) ?: pick
    }
    /** séance de remplacement si « s » sollicite surtout des muscles pas encore récupérés (part ≥ 40 %) et qu'une autre les ménage nettement */
    fun postponeAlt(st: Settings, sh: Map<String, Double>, last: Map<String, Long>, s: String): String? {
        val cur = sh[s] ?: return null; if (cur < .4) return null
        return sh.filterKeys { it != s }.entries.minWithOrNull(compareBy({ (it.value * 10).roundToInt() }, { last[it.key] ?: 0L }))?.takeIf { it.value <= cur - .2 }?.key
    }
    /** séance de la semaine pas encore faite, reportée parce que ses muscles récupèrent (null sinon) */
    fun postponed(st: Settings, log: List<Entry>, R: Map<String, Int>): String? = Recup.without { postponed0(st, log, R) }
    private fun postponed0(st: Settings, log: List<Entry>, R: Map<String, Int>): String? {
        val doneW = log.filter { it.c == st.c && it.w == st.w }.map { it.s }.toSet()
        // séance proposée pas encore faite, une autre séance restante écartée parce que ses muscles récupèrent
        if (st.s in doneW) return null
        val cur = tired(orderEx(st.c, st.s, st.w, st), R).first
        return sess(st.c).keys.filter { it !in doneW && it != st.s }.map { it to tired(orderEx(st.c, it, st.w, st), R).first }.filter { it.second >= .4 && it.second >= cur + .2 }.minByOrNull { it.second }?.first
    }

    /** pose d'un exercice alterné ou d'un seul côté (bird dog, dead bug, fentes…) : à faire des deux côtés */
    fun alternates(pose: String?) = pose != null && EX.values.any { it.pose == pose && (it.m == "alt" || it.m == "uni") }

    /** Lundi 0 h (heure locale) de la semaine de « t ». */
    fun mondayOf(t: Long): Long {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = t; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
        while (c.get(java.util.Calendar.DAY_OF_WEEK) != java.util.Calendar.MONDAY) c.add(java.util.Calendar.DAY_OF_YEAR, -1)
        return c.timeInMillis
    }
    /** étirement d'un seul côté (drapeau « sides » de la pose 3D) : changement de côté à mi-temps */
    fun sides(id: String?) = id != null && raw["POSES3"]?.jsonObject?.get(id)?.jsonObject?.get("sides")?.jsonPrimitive?.booleanOrNull == true

    /** Format de programme que cette version de l'appli sait lire : un programme en base marqué « FMT » plus grand est ignoré. */
    const val FORMAT = 1

    fun load(ctx: Context) {
        if (::raw.isInitialized) return
        val p = ctx.getSharedPreferences("force", Context.MODE_PRIVATE)
        val bundled = Json.parseToJsonElement(ctx.assets.open("programme.json").bufferedReader().readText()).jsonObject
        val bv = bundled["V"]?.jsonPrimitive?.longOrNull ?: 0L
        val cached = p.getString("prog", null)?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        val cv = p.getLong("progv", 0)
        // le programme en base gardé sur le téléphone, s'il est valide et pas plus ancien que celui livré avec l'appli
        if (cached != null && cv >= bv && check(cached) == null && safeApply(cached)) { version = cv; return }
        apply(bundled); version = bv
    }

    /** Contrôle un programme avant de l'appliquer : renvoie la raison du refus, ou null s'il est utilisable. */
    fun check(o: JsonObject): String? { return runCatching {
        val fmt = o["FMT"]?.jsonPrimitive?.intOrNull ?: 1
        if (fmt > FORMAT) return "format $fmt trop récent pour cette version de l'appli"
        listOf("EX", "WEEKS", "SESS1", "SESS2", "WU", "COOLN", "MAP", "METP", "FEF").forEach { if (o[it] == null) return "clé $it manquante" }
        val ex = o["EX"]!!.jsonObject; val wu = o["WU"]!!.jsonObject
        if (ex.isEmpty()) return "aucun exercice"
        val weeks = o["WEEKS"]!!.jsonArray
        if (weeks.size < 8) return "${weeks.size} semaines au lieu de 8"
        weeks.forEachIndexed { i, w -> if ((w.jsonObject["tp"]?.jsonArray?.size ?: 0) != 4) return "semaine ${i + 1} : tempo invalide" }
        for (k in listOf("SESS1", "SESS2")) o[k]!!.jsonObject.forEach { (s, v) ->
            val so = v.jsonObject
            (so["ex"]?.jsonArray ?: return "$k $s sans exercices").forEach { if (it.jsonPrimitive.content !in ex) return "$k $s : exercice ${it.jsonPrimitive.content} inconnu" }
            so["warm"]?.jsonArray?.forEach { if (it.jsonPrimitive.content !in wu) return "$k $s : échauffement ${it.jsonPrimitive.content} inconnu" }
        }
        for (k in listOf("UP", "ALT")) o[k]?.jsonObject?.forEach { (_, v) -> v.jsonArray.forEach { if (it.jsonPrimitive.content !in ex) return "$k : exercice ${it.jsonPrimitive.content} inconnu" } }
        o["SIG"]?.jsonObject?.values?.forEach { c -> c.jsonObject.values.forEach { s -> s.jsonObject.values.forEach { l -> l.jsonArray.forEach { if (it.jsonPrimitive.content !in ex) return "SIG : exercice ${it.jsonPrimitive.content} inconnu" } } } }
        null
    }.getOrElse { "programme illisible (${it.message})" } }

    /** Applique un programme ; en cas d'erreur, remet le précédent et renvoie false. */
    @Synchronized fun safeApply(o: JsonObject): Boolean {
        val old = if (::raw.isInitialized) raw else null
        return try { apply(o); true } catch (t: Throwable) { if (old != null) runCatching { apply(old) }; false }
    }

    /** Remplace le programme (exercices, semaines, séances…) par celui reçu. */
    @Synchronized fun apply(o: JsonObject) {
        listOf("EX", "WEEKS", "SESS1", "SESS2").forEach { require(o[it] != null) { "programme incomplet" } }
        EX.clear(); WEEKS.clear(); SESS1.clear(); SESS2.clear(); WU.clear(); COOLN.clear(); MAP.clear(); METP.clear(); FEF.clear()
        raw = o
        fr.pgragnic.force.ui.Poses.clear()
        raw["EX"]!!.jsonObject.forEach { (id, v) ->
            val o = v.jsonObject
            EX[id] = Ex(id, o.s("n"), o.s("l"), o.s("tip"), o["m"]?.jsonPrimitive?.contentOrNull,
                o["inv"]?.jsonPrimitive?.let { it.booleanOrNull ?: (it.intOrNull == 1) } ?: false,
                o["dr"]?.jsonPrimitive?.intOrNull ?: 0, o["kg0"]?.jsonPrimitive?.doubleOrNull,
                o["cues"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList(),
                o.list("eq"), o["lt"]?.jsonPrimitive?.contentOrNull ?: (if (o.s("l").contains("haltère")) "kg" else "bw"),
                o["tool"]?.jsonPrimitive?.contentOrNull ?: (if (o.s("l").contains("haltère")) "db" else ""), o.list("stress"),
                o["pose"]?.jsonPrimitive?.contentOrNull ?: id,
                o["band"]?.jsonArray?.map { b -> b.jsonArray.map { it.jsonPrimitive.content } } ?: emptyList(),
                o["f0"]?.jsonPrimitive?.doubleOrNull,
                o["tp"]?.jsonArray?.map { it.jsonPrimitive.double }, o.list("avoid"))
        }
        raw["WEEKS"]!!.jsonArray.forEach { v ->
            val o = v.jsonObject
            WEEKS += Week(o.s("t"), o.i("s"), o.i("r"), o["tp"]!!.jsonArray.map { it.jsonPrimitive.double }, o.i("pl"), o.s("note"))
        }
        for ((key, dst) in listOf("SESS1" to SESS1, "SESS2" to SESS2))
            raw[key]!!.jsonObject.forEach { (s, v) ->
                val o = v.jsonObject
                dst[s] = Sess(o.s("t"), o.list("warm"), o.list("ex"), o.list("cool"))
            }
        raw["WU"]!!.jsonObject.forEach { (k, v) -> WU[k] = v.jsonArray }
        raw["COOLN"]!!.jsonObject.forEach { (k, v) -> COOLN[k] = v.jsonPrimitive.content }
        raw["MAP"]!!.jsonObject.forEach { (k, v) -> MAP[k] = v.jsonObject.mapValues { it.value.jsonPrimitive.double } }
        HEAVY = raw.list("HEAVY").toSet(); BIG = raw.list("BIG").toSet(); CORE = raw.list("CORE").toSet()
        raw["METP"]!!.jsonObject.forEach { (k, v) -> METP[k] = v.jsonPrimitive.double }
        raw["FEF"]!!.jsonObject.forEach { (k, v) -> FEF[k] = v.jsonPrimitive.double }
        L.dict.clear(); raw["EN"]?.jsonObject?.forEach { (k, v) -> L.dict[k] = v.jsonPrimitive.content }
        UP.clear(); ALT.clear(); WARM_UP.clear(); COOL_UP.clear()
        raw["WARMUP_UP"]?.jsonObject?.forEach { (k, v) -> WARM_UP[k] = v.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content } }
        raw["COOL_UP"]?.jsonObject?.forEach { (k, v) -> COOL_UP[k] = v.jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content } }
        raw["UP"]?.jsonObject?.forEach { (k, v) -> UP[k] = v.jsonArray.map { it.jsonPrimitive.content } }
        raw["ALT"]?.jsonObject?.forEach { (k, v) -> ALT[k] = v.jsonArray.map { it.jsonPrimitive.content } }
        SIG.clear(); raw["SIG"]?.jsonObject?.forEach { (c, ss) -> SIG[c] = ss.jsonObject.mapValues { (_, sl) -> sl.jsonObject.mapValues { (_, v) -> v.jsonArray.map { it.jsonPrimitive.content } } } }
        weekCache = null
    }

    val UP = HashMap<String, List<String>>()
    /** exercices propres à chaque matériel : cycle (SESS1/SESS2) -> séance -> emplacement -> exercices */
    val SIG = HashMap<String, Map<String, Map<String, List<String>>>>()
    /** échauffement / retour au calme remplacés quand on a le matériel (corde à sauter, rouleau) */
    val WARM_UP = HashMap<String, List<Pair<String, String>>>()
    val COOL_UP = HashMap<String, List<Pair<String, String>>>()
    /** Échauffement / retour au calme : s'il y a plusieurs matériels possibles, chaque séance en prend un différent. */
    private fun upg(m: Map<String, List<Pair<String, String>>>, id: String, s: String = "A"): String {
        val own = m[id]?.filter { gear.has(it.second) } ?: return id
        return if (own.isEmpty()) id else own[((s.firstOrNull() ?: 'A') - 'A').coerceAtLeast(0) % own.size].first
    }
    val ALT = HashMap<String, List<String>>()
    // matériel et restrictions du profil, plus ce que le coach a décidé pour quelques jours (zone ménagée, vacances sans matériel)
    private val gear get() = CoachState.eff(GearStore.g.value)

    /** L'exercice est-il faisable avec le matériel et compatible avec les restrictions de santé ? */
    fun ok(id: String, g: Gear = gear): Boolean {
        val e = EX[id] ?: return false
        if (e.stress.any { it in g.limits }) return false
        if (!e.eq.all { q -> q.split("|").any { g.has(it) } }) return false
        if (e.lt == "kg" && g.steps(e.tool).isEmpty()) return false
        return true
    }

    /** Exercice réellement proposé pour un emplacement de séance : meilleure option, sinon le premier remplaçant possible. */
    fun pick(id: String, g: Gear = gear): String? =
        ((UP[id] ?: emptyList()) + id + (ALT[id] ?: emptyList())).firstOrNull { ok(it, g) }

    /** Exercices de la séance après adaptation au matériel (sans doublon). */
    fun sessEx(c: Int, s: String, g: Gear = gear): List<String> = week(c, g)[s] ?: emptyList()

    /** Matériel qui caractérise un exercice (vide pour le poids du corps et les haltères seuls). */
    fun toolKey(id: String): String = EX[id]?.eq?.map { it.split("|").first() }?.lastOrNull { it != "db" } ?: ""

    private var weekCache: Triple<Int, Gear, Map<String, List<String>>>? = null
    private var weekVer = -1
    /**
     * Exercices de chaque séance de la semaine. Chaque matériel coché reçoit au moins un emplacement s'il en a un possible
     * (demande de Philippe : « je veux que ça devienne vrai pour tous les matériels ») ; les matériels qui ont le moins
     * d'emplacements possibles passent en premier ; sans exercice propre possible, on garde le choix habituel (pick).
     */
    fun week(c: Int, g: Gear = gear): Map<String, List<String>> {
        weekCache?.let { if (it.first == c && it.second == g && weekVer == bwVer) return it.third }
        val S = sess(c, g); val sig = SIG[if (c % 2 == 0) "SESS2" else "SESS1"] ?: emptyMap()
        val cands = S.keys.sorted().associateWith { s -> S[s]!!.ex.map { slot -> (sig[s]?.get(slot) ?: emptyList()).filter { ok(it, g) && toolKey(it).isNotEmpty() } } }
        val count = HashMap<String, Int>(); cands.values.flatten().forEach { l -> l.map { toolKey(it) }.toSet().forEach { count[it] = (count[it] ?: 0) + 1 } }
        val used = HashSet<String>(); val chosen = HashMap<Pair<String, Int>, String>()
        // d'abord chaque matériel sur un emplacement où il est le choix principal, puis les matériels restants sur un emplacement libre
        for (prim in listOf(true, false)) count.keys.sortedBy { count[it] }.filter { it !in used }.forEach { tool ->
            run {
                val hit = cands.entries.firstNotNullOfOrNull { (s, sl) -> sl.indices.firstNotNullOfOrNull { i ->
                    if ((s to i) in chosen) null else sl[i].firstOrNull { toolKey(it) == tool }?.takeIf { !prim || it == sig[s]?.get(S[s]!!.ex[i])?.firstOrNull() }?.let { (s to i) to it } } }
                if (hit != null) { chosen[hit.first] = hit.second; used += tool }
            }
        }
        // 2e passage : un emplacement restant prend son exercice propre principal (premier de la liste) si le matériel est là, sinon le choix habituel
        val out = S.keys.sorted().associateWith { s ->
            S[s]!!.ex.mapIndexedNotNull { i, slot -> chosen[s to i] ?: cands[s]!![i].firstOrNull()?.takeIf { it == sig[s]?.get(slot)?.firstOrNull() } ?: pick(slot, g) }
                // remplacements choisis à la main dans la fiche de l'exercice (« Remplacer »)
                .map { x -> g.swaps[x]?.takeIf { ok(it, g) } ?: x }.distinct()
                // exercices au poids du corps au maximum : variante plus dure, si elle n'est pas déjà dans la séance (étape B)
                .let { l -> val taken = HashSet(l); l.map { x -> harder(x, g, taken - x).also { taken += it } } }.distinct()
        }
        weekCache = Triple(c, g, out); weekVer = bwVer; return out
    }

    /** Exercice d'origine quand celui-ci est un remplacement choisi à la main. */
    fun origin(id: String, g: Gear = gear): String? = g.swaps.entries.firstOrNull { it.value == id }?.key
    /** Remplaçants possibles : même famille (variantes et remplaçants du programme), faisables avec le matériel, pas déjà dans la séance. */
    fun alternatives(id: String, inSess: List<String>, g: Gear = gear): List<String> {
        val base = origin(id, g) ?: id; val fam = LinkedHashSet<String>()
        if (base != id) fam += base
        EX.keys.forEach { b -> val grp = (UP[b] ?: emptyList()) + b + (ALT[b] ?: emptyList()); if (base in grp || id in grp) fam += grp }
        return fam.filter { it != id && ok(it, g) && (it == base || it !in inSess) }
    }
    /** Remplace un exercice par un autre dans toutes les séances (revenir à l'exercice d'origine annule le remplacement). */
    fun swap(ctx: android.content.Context, id: String, to: String) {
        val g = gear; val base = origin(id, g) ?: id
        GearStore.save(ctx, g.copy(swaps = (g.swaps - base).let { if (to != base) it + (base to to) else it }))
    }

    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.contentOrNull ?: ""
    private fun JsonObject.i(k: String) = this[k]?.jsonPrimitive?.intOrNull ?: 0
    private fun JsonObject.list(k: String) = this[k]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()

    /** Séances du cycle : A à D, plus E à partir de 5 séances par semaine et F à 6 (Philippe : « une E et une F avec leurs propres exercices »). */
    fun sess(c: Int, g: Gear = gear): Map<String, Sess> = (if (c % 2 == 0) SESS2 else SESS1).filterKeys { it <= "D" || (it == "E" && g.perWeek >= 5) || (it == "F" && g.perWeek >= 6) }

    // ---------- charges ----------
    var loads = HashMap<String, DoubleArray>() // id -> [kg, ok, miss]
    val ups = HashMap<Long, MutableList<String>>()
    /** Dernière baisse de charge par exercice : date et raison (Progrès → Charges ; Philippe, 11 décembre 2026 13 h 54 : « Oui »). */
    val baisses = HashMap<String, Pair<Long, String>>()
    /** Exercices dont la prochaine charge a été fixée avec le coach (Progrès → Charges, mention « fixé avec le coach »). */
    val parCoach = HashSet<String>()

    fun r1(x: Double) = (x * 10).roundToInt() / 10.0
    fun fk(x: Double): String { val v = r1(x); return (if (v == floor(v)) v.toLong().toString() else v.toString()).let { if (L.en) it else it.replace('.', ',') } }
    /** Groupe de progression : "back" si l'exercice charge le bas du dos (soulevés de terre, rowings penchés, swing, développé debout…),
     *  "leg" pour les gros exercices de jambes, "top" pour le reste (haut du corps, mollets légers, gainage). */
    fun upGroup(id: String) = if ("dos" in (EX[id]?.stress ?: emptyList())) "back" else if (id in HEAVY) "leg" else "top"
    /** Séances réussies avant une hausse, réglables par groupe dans Réglages → Mon programme (par défaut 2 jambes, 3 dos, 3 haut du corps).
     *  Philippe, 14 novembre 2026, douleur au bas du dos après la hausse des charges : dos à 3 séances, puis « paramétrable » par groupe. */
    private fun need(id: String, st: Settings): Int {
        val n = when (upGroup(id)) { "back" -> st.upBack; "leg" -> st.upLeg; else -> st.upTop }.coerceIn(1, 5)
        // prise de muscle : double progression, hausse dès une séance réussie (sauf exercices qui chargent le dos, gardés au réglage)
        // (Philippe, 4 décembre 2026 1 h 54 : « Ok pour les points 1, 2, 3 et 5 »)
        return if (GearStore.g.value.obj == "muscle" && upGroup(id) != "back") 1 else n
    }
    /** Lettres de séance cachées à l'écran (Philippe, 4 décembre 2026 12 h 44 : « Est-ce que dans ce cas le principe de lettre veut encore dire
     *  quelque chose ? » ; 13 h 25 : « Ok » et « dans le titre de la séance je souhaite voir objectif et niveau » ; 13 h 29 : « A ») :
     *  numéro de la séance dans sa semaine (séance faite : son rang ; sinon la suivante), et « Prise de muscle · Intermédiaire ». */
    fun numSeance(c: Int, w: Int, s: String, log: List<Entry>): Int {
        val wk = log.filter { it.c == c && it.w == w }.sortedBy { it.d }
        val i = wk.indexOfFirst { it.s == s }
        return if (i >= 0) i + 1 else (wk.size + 1).coerceAtMost(maxOf(GearStore.g.value.perWeek, wk.size + 1))
    }
    fun rang(e: Entry, log: List<Entry>): Int = log.filter { it.c == e.c && it.w == e.w && it.d <= e.d }.size
    fun profil(): String { val g = GearStore.g.value
        return listOfNotNull(Gear.OBJS.firstOrNull { it.first == g.obj }?.second?.let { tr(it) }, g.level?.let { Gear.LEVELS.getOrNull(it) }?.let { tr(it) }).joinToString(" · ") }
    /** « Séance 4/6 · Prise de muscle · Intermédiaire » ; au-delà des séances de la semaine, « Séance en plus »
     *  (Philippe, 5 décembre 2026 12 h 10 : « Pour le point 1, séance en plus »). */
    fun titreSeance(n: Int): String { val p = profil(); val per = GearStore.g.value.perWeek
        return (if (n > per) t("Séance en plus", "Extra workout") else t("Séance $n/$per", "Workout $n/$per")) + if (p.isNotEmpty()) " · $p" else "" }
    /** Carte « Prochaine séance » : séance déjà faite cette semaine ou semaine complète → séance en plus. */
    fun numProchaine(c: Int, w: Int, s: String, log: List<Entry>): Int {
        val wk = log.filter { it.c == c && it.w == w }
        return if (wk.any { it.s == s }) maxOf(wk.size + 1, GearStore.g.value.perWeek + 1) else wk.size + 1
    }

    /** Gros exercice (pause de base 60 s) : ni isolation, ni gainage. */
    fun gros(id: String) = id !in PAUSE_30 && id !in PAUSE_45
    /** Séries en plus pour un exercice (une au plus) : en prise de muscle, +1 sur les gros exercices hors décharge ; sinon zone à travailler ou muscle en retard
     *  (Philippe, 4 décembre 2026 1 h 54, point 1). */
    fun extraSets(id: String, w: Int): Int = if (GearStore.g.value.obj == "muscle" && gros(id) && !isDl(w)) 1   // une série de plus au plus
        else if (gear.focus(id) || Balance.boost(id)) 1 else 0
    /** L'exercice a une charge réglable (haltère, kettlebell ou élastique). */
    fun hasDb(id: String) = EX[id]?.lt.let { it == "kg" || it == "band" }
    fun toolOf(id: String) = EX[id]?.tool ?: ""

    /** Charge disponible la plus proche de kg (matériel de l'utilisateur). */
    fun snap(id: String, kg: Double): Double {
        val st = gear.steps(toolOf(id)); if (st.isEmpty()) return kg
        return st.minByOrNull { kotlin.math.abs(it - kg) } ?: kg
    }

    /** Hausse et baisse d'un cran (la charge disponible juste au-dessus ou au-dessous), pour tous les exercices. Les hausses de 2 kg des jambes
     *  (19 décembre 2026, « 1. Hausses de 2kg ») sont retirées (Philippe, 23 décembre 2026 8 h 12 : « Je souhaite remettre les pas de progression à 1 kg? »). */
    private fun nextStep(id: String, cur: Double, dir: Int): Double {
        val st = gear.steps(toolOf(id)); if (st.isEmpty()) return cur
        return if (dir > 0) st.firstOrNull { it > cur + 1e-6 } ?: cur else st.lastOrNull { it < cur - 1e-6 } ?: cur
    }

    /** Charge de départ : réglée à la main dans le programme, sinon estimée d'après le poids et le niveau. */
    fun startLoad(id: String): Double {
        val e = EX[id]!!; val g = gear; val st = g.steps(e.tool)
        if (st.isEmpty()) return 0.0
        if (e.lt == "band") return st[min(st.size - 1, g.level ?: 0)]
        if (g.bw == null) { val k = e.kg0 ?: 4.8; return st.lastOrNull { it <= k + 1e-6 } ?: st.first() }
        val one = e.l.startsWith("1")
        val f = e.f0 ?: if (e.tool == "bb") (if (e.id == "bbcurl") .2 else if (e.id == "bbpress") .25 else .35) else if (e.tool == "kb") (if (e.l.contains("2 mains")) .14 else .09) else if (one) .08 else .06
        // femmes : charges de départ plus prudentes (surtout le haut du corps) ; plus de 60 ans : un peu plus prudentes aussi
        val sx = if (g.sex == "f") .75 else 1.0; val ag = if ((g.age() ?: 0) >= 60) .85 else 1.0
        // petits exercices d'isolation : 3,5 % du poids du corps au lieu de 6 % ; et la charge de départ prévue dans le programme (kg0)
        // sert de plafond (Philippe, 3 décembre 2026 21 h 38, « Oui » aux deux : l'oiseau démarrait à 4,8 kg au lieu des 2,8 kg prévus)
        val iso = if (id in ISO_DEPART) .035 / .06 else 1.0
        val est = g.bw * f * iso * sx * ag * listOf(1.0, 1.5, 2.0)[(g.level ?: 0).coerceIn(0, 2)]
        val target = e.kg0?.let { min(est, it) } ?: est
        return st.lastOrNull { it <= target + 1e-6 } ?: st.first()
    }
    /** Exercices d'isolation dont la charge de départ estimée est réduite (oiseau, élévations latérales, extensions triceps). */
    val ISO_DEPART = setOf("revcurl", "wristcurl", "revfly", "lateral", "skull", "skullbench", "ohtri")

    /** Charge de départ d'un exercice qui en remplace un autre : charge de l'ancien ajustée de la difficulté relative des deux
     *  (Philippe, 26 novembre 13 h 48 : « 2. A » ; 13 h 56 : « 2. Ok »), jamais au-dessus de 1,5 fois la charge de départ habituelle. */
    fun startFrom(old: String, to: String, kgOld: Double): Double? {
        if (!hasDb(to)) return null
        val st = gear.steps(toolOf(to)); if (st.isEmpty()) return null
        val sn = startLoad(to); val so = if (hasDb(old)) startLoad(old) else 0.0
        val target = min(if (so > 0 && kgOld > 0) kgOld * sn / so else sn, sn * 1.5)
        return st.lastOrNull { it <= target + 1e-6 } ?: st.first()
    }

    /** Charge affichée : niveau d'élastique ; barre en charge totale (« 20 kg ») ; haltères et kettlebells avec leur nombre, « 2 × 7,8 kg » ou « 1 × 9,8 kg »
     *  (Philippe, 19 décembre 2026 10 h 38, mollets debout à 7,8 kg et sur une jambe à 9,8 kg pris pour une incohérence : « Oui » à « 2 × 7,8 kg » ;
     *  10 h 40 : « 2. 1x9,8 » ; 10 h 41 : « Ok » à « partout où une charge est indiquée », barre sans « 1 × », kettlebell « 1 × 12 kg »).
     *  Espaces insécables : « 4,8 / kg » ne se coupe plus en fin de ligne. */
    fun loadTxt(id: String, v: Double) = if (EX[id]?.lt == "band") t("niveau ${v.toInt()}/${gear.bands}", "level ${v.toInt()}/${gear.bands}") else nbTxt(id) + "${fk(v)}\u00A0kg"
    /** « 2 × » ou « 1 × » devant la charge des haltères et kettlebells, rien pour la barre. */
    fun nbTxt(id: String) = if (toolOf(id) == "db" || toolOf(id) == "kb") "${nDb(id)}\u00A0×\u00A0" else ""

    // ---------- plafond de progression hebdomadaire ----------
    // Demande de Philippe (10 novembre 2026) : « Oui pour un plafond de progression hebdomadaire, plus prudent pour les débutants et après 50 ans ».
    // + 10 % par semaine au plus, pour tous depuis le 17 décembre 2026 (avant : + 5 % pour un débutant ou à partir de 50 ans).
    // Si le plus petit cran disponible dépasse le plafond (petites charges), ce cran est permis au plus une fois toutes les deux semaines.
    const val DAY = 86_400_000L

    /** Hausse de charge maximale sur 7 jours glissants : +10 % pour tous (Philippe, 17 décembre 2026 22 h 28 : « Plafond de hausse par semaine ! » ;
     *  à « Passer à 10 % par semaine » et « 10 % pour tous ») ; remplace le +5 % du profil prudent du 10 novembre 2026. */
    @Suppress("UNUSED_PARAMETER") fun weeklyCap(g: Gear = gear) = .10

    /** Hausse permise ? hist = charges successives de l'exercice (date, charge), last = date de la dernière hausse ou du premier essai. */
    fun capOk(id: String, nk: Double, d: Long, hist: List<Pair<Long, Double>>, last: Long, g: Gear = gear): Boolean {
        val wait = d - last >= 14 * DAY
        // niveaux d'élastique : pas de pourcentage, un niveau de plus au plus tous les 7 jours, pour tous
        // (Philippe, 17 décembre 2026 : « 7 jours pour tous » ; avant : 14 jours pour un débutant ou à partir de 50 ans)
        if (EX[id]?.lt == "band") return d - last >= 7 * DAY
        val ref = hist.lastOrNull { it.first <= d - 7 * DAY }?.second ?: hist.firstOrNull()?.second ?: return true
        return nk <= ref * (1 + weeklyCap(g)) + 1e-6 || wait
    }

    fun computeLoads(log: List<Entry>, st: Settings) {
        val L = HashMap<String, DoubleArray>()
        EX.values.forEach { if (hasDb(it.id)) L[it.id] = doubleArrayOf(gear.seeds[it.id] ?: startLoad(it.id), 0.0, 0.0, ISO_MIN.toDouble()) }
        ups.clear(); baisses.clear(); parCoach.clear(); bwq.clear(); bwVer++
        val hist = HashMap<String, MutableList<Pair<Long, Double>>>(); val last = HashMap<String, Long>()
        log.sortedBy { it.d }.forEach { e ->
            if (isDl(e.w)) return@forEach
            e.ex.forEach { x ->
                if (x.kg <= 0 && bwDp(x.id)) { bwStep(x, e.d); return@forEach }
                val q = L[x.id] ?: return@forEach
                if (x.kg <= 0) return@forEach
                if (x.id in ISO_DP) { isoStep(x, q, e.d, hist, last); return@forEach }
                q[0] = x.kg
                val h = hist.getOrPut(x.id) { mutableListOf() }
                // charge montée hors progression automatique (coach, saisie à la main) : c'est aussi une hausse, le délai de 14 jours repart d'ici
                // (Philippe, 11 décembre 2026 13 h 54 : fente arrière et soulevé de terre jambes tendues annoncés à 8,8 kg trois jours après une hausse)
                if (h.isNotEmpty() && x.kg > h.last().second + 1e-6) last[x.id] = e.d
                if (h.lastOrNull()?.second != x.kg) h += e.d to x.kg
                last.putIfAbsent(x.id, e.d)
                // 3 répétitions ou plus au-delà de l'objectif à la série la plus dure : séance facile, même sans réserve notée
                // (Philippe, 17 décembre 2026 9 h 07, à « A. 3 répétitions ou plus au-delà de l'objectif comptent comme « Facile » » : « C »)
                val fe = if (x.f != "Difficile" && x.target > 0 && x.done >= x.target + 3) "Facile" else x.f
                // charge qui ne monte pas : la raison, dans l'Historique (Philippe, 11 décembre 2026 11 h 15, floor press 14 · 14 · 13 · 14 pour 12
                // sans « Prochaine fois » ; 11 h 20 : « Ok » à « afficher la raison quand une charge ne monte pas »)
                val nm = t(x.n, tr(x.n)); val kg = loadTxt(x.id, q[0])
                fun reste(fr: String, en: String) { ups.getOrPut(e.d) { mutableListOf() }.add("=" + t("$nm reste à $kg : $fr", "$nm stays at $kg: $en")) }
                if (x.done >= x.target && fe == "Difficile") { q[2] = 0.0; reste("ressenti difficile", "felt hard") }
                else if (x.done >= x.target) {
                    q[2] = 0.0; q[1] += if (fe == "Facile") 2.0 else 1.0
                    if (q[1] >= need(x.id, st)) {
                        val nk = nextStep(x.id, q[0], 1)
                        if (nk > q[0] && !capOk(x.id, nk, e.d, h, last[x.id]!!)) { // plafond atteint : la hausse attend
                            q[1] = need(x.id, st).toDouble()
                            val j = java.text.SimpleDateFormat("d MMM", fr.pgragnic.force.L.loc).format(java.util.Date(last[x.id]!! + 14 * DAY))
                            val pc = Math.round(weeklyCap() * 100)
                            reste("hausse limitée à +$pc % par semaine, ${loadTxt(x.id, nk)} au plus tard le $j", "increase capped at +$pc % a week, ${loadTxt(x.id, nk)} by $j at the latest")
                            return@forEach }
                        if (nk > q[0]) { ups.getOrPut(e.d) { mutableListOf() }.add("↑" + t("${x.n} ${loadTxt(x.id, q[0])} → ${loadTxt(x.id, nk)}", "${tr(x.n)} ${loadTxt(x.id, q[0])} → ${loadTxt(x.id, nk)}")); q[0] = nk; h += e.d to nk; last[x.id] = e.d }
                        else reste("charge la plus lourde atteinte", "heaviest load reached")
                        q[1] = 0.0
                    } else reste("séance réussie ${q[1].toInt()} sur ${need(x.id, st)} avant la hausse", "${q[1].toInt()} of ${need(x.id, st)} successful workouts before the increase")
                } else if (x.done < x.target - 1) {
                    q[1] = 0.0; q[2]++
                    if (q[2] < 2) reste("${x.done} répétitions sur ${x.target} à la série la plus dure ; si ça se répète, la charge baisse", "${x.done} of ${x.target} reps on the hardest set; if it happens again, the load goes down")
                    if (q[2] >= 2) { val nk = nextStep(x.id, q[0], -1); if (nk < q[0]) { ups.getOrPut(e.d) { mutableListOf() }.add("↓" + t("${x.n} ${loadTxt(x.id, q[0])} → ${loadTxt(x.id, nk)} (répétitions manquées 2 fois)", "${tr(x.n)} ${loadTxt(x.id, q[0])} → ${loadTxt(x.id, nk)} (reps missed twice)")); q[0] = nk
                        baisses[x.id] = e.d to t("répétitions manquées 2 fois de suite", "reps missed twice in a row") }; q[2] = 0.0 }
                } else { q[1] = 0.0; q[2] = 0.0; reste("${x.done} répétitions sur ${x.target} à la série la plus dure", "${x.done} of ${x.target} reps on the hardest set") }
            }
        }
        // cran décidé avec le coach après une séance, ou charge précise demandée au coach : appliqué tant que l'exercice n'a pas été refait depuis
        CoachState.bias.forEach { (id, b) ->
            val q = L[id] ?: return@forEach
            if (log.any { e -> e.d > b.t && e.ex.any { it.id == id } }) return@forEach
            // charge demandée par l'utilisateur : appliquée telle quelle (arrondie à la charge disponible la plus proche), sans plafond hebdomadaire.
            // Cran du coach validé : appliqué lui aussi sans plafond (Philippe, 1er décembre 2026 13 h 41 : « C'est le coach qui gagne » ;
            // 13 h 42 : « 1. Dans les 2 cas mais avec validation de ma part » ; 13 h 44, plafond de la semaine atteint : « oui »)
            val nk = if (b.kg != null) snap(id, b.kg) else nextStep(id, q[0], b.dir)
            if (id in ISO_DP && nk > q[0] + 1e-6) q[3] = ISO_MIN.toDouble()   // isolation : charge plus lourde → retour à 12 répétitions
            if (nk < q[0] - 1e-6) baisses[id] = b.t to t("décidée avec le coach", "decided with the coach")
            q[0] = nk; parCoach += id
            // Historique : la ligne « Prochaine fois » de la dernière séance avec cet exercice montre la charge du coach
            // (Philippe, 1er décembre 13 h 42, « … afficher la charge du coach, avec la mention (coach) ? » : « 2. Ok »)
            val e = log.filter { en -> en.d <= b.t && en.ex.any { it.id == id && it.kg > 0 } }.maxByOrNull { it.d } ?: return@forEach
            val x = e.ex.first { it.id == id && it.kg > 0 }
            val nm = t(x.n, tr(x.n))
            ups[e.d]?.removeAll { it.drop(1).startsWith("$nm ") }
            val line = if (nk == x.kg) t("$nm reste à ${loadTxt(id, nk)} (coach)", "$nm stays at ${loadTxt(id, nk)} (coach)")
                else t("$nm ${loadTxt(id, x.kg)} → ${loadTxt(id, nk)} (coach)", "$nm ${loadTxt(id, x.kg)} → ${loadTxt(id, nk)} (coach)")
            ups.getOrPut(e.d) { mutableListOf() }.add((if (nk < x.kg) "↓" else "↑") + line)
        }
        loads = L
    }

    /** Isolation des bras et des épaules : double progression, les répétitions d'abord, puis la charge (Philippe, 7 décembre 2026 :
     *  « Pas de souci sur l'oiseau, charge trop lourde pour de l'isolation » ; 12 à 15 répétitions, poids ajouté seulement quand le haut
     *  de la fourchette est atteint proprement sur toutes les séries ; à mes questions : tous les objectifs, bras et épaules,
     *  tempo et décharge de la boucle gardés). */
    val ISO_DP = setOf("revcurl", "wristcurl", "revfly", "lateral", "curl", "hammer", "bbcurl", "kbcurl", "ohtri", "kbohtri", "skull", "skullbench",
        // superman lesté : de 12 à 15 répétitions puis la charge (Philippe, 19 décembre 2026 17 h 55 : « Option B »)
        "supermanw")
    const val ISO_MIN = 12
    const val ISO_MAX = 15
    /** Répétitions par série visées pour un exercice d'isolation (12 à 15). */
    fun isoReps(id: String): Int = (loads[id]?.getOrNull(3)?.toInt() ?: ISO_MIN).coerceIn(ISO_MIN, ISO_MAX)

    /** Une séance d'isolation : toutes les séries au nombre visé, sans « Difficile » → une répétition de plus ; à 15 → charge + 1 cran
     *  et retour à 12 ; deux séances manquées → retour à 12, puis charge − 1 cran si on était déjà à 12. */
    private fun isoStep(x: ExRec, q: DoubleArray, d: Long, hist: HashMap<String, MutableList<Pair<Long, Double>>>, last: HashMap<String, Long>) {
        if (x.kg > q[0] + 1e-6) q[3] = ISO_MIN.toDouble()   // charge montée à la main : on repart de 12
        q[0] = x.kg
        val h = hist.getOrPut(x.id) { mutableListOf() }
        if (h.isNotEmpty() && x.kg > h.last().second + 1e-6) last[x.id] = d   // hausse hors progression automatique (voir computeLoads)
        if (h.lastOrNull()?.second != x.kg) h += d to x.kg
        last.putIfAbsent(x.id, d)
        val r = q[3].toInt().coerceIn(ISO_MIN, ISO_MAX); val nm = t(x.n, tr(x.n))
        if (x.done >= r && x.f != "Difficile") {
            q[2] = 0.0
            // on repart des répétitions réellement faites à la série la plus dure, pas seulement de l'objectif : 14 pour 12 → 15 la fois
            // suivante, 15 pour 12 → charge au-dessus (Philippe, 17 décembre 2026 9 h 06 : « si je fais 15 répétitions pour un objectif
            // de 12, c'est pris en compte pour la montée en charge ? » ; 9 h 07, à « C. Les deux » : « C »)
            val fait = minOf(maxOf(x.done, r), ISO_MAX)
            if (fait < ISO_MAX) { q[3] = fait + 1.0; ups.getOrPut(d) { mutableListOf() }.add("↑" + t("$nm ${loadTxt(x.id, q[0])} : ${fait + 1} répétitions", "$nm ${loadTxt(x.id, q[0])}: ${fait + 1} reps")); return }
            val nk = nextStep(x.id, q[0], 1)
            if (nk > q[0] && capOk(x.id, nk, d, h, last[x.id]!!)) {
                ups.getOrPut(d) { mutableListOf() }.add("↑" + t("$nm ${loadTxt(x.id, q[0])} → ${loadTxt(x.id, nk)}, $ISO_MIN répétitions", "$nm ${loadTxt(x.id, q[0])} → ${loadTxt(x.id, nk)}, $ISO_MIN reps"))
                q[0] = nk; q[3] = ISO_MIN.toDouble(); h += d to nk; last[x.id] = d
            } else {
                // à 15 répétitions, la charge ne monte pas : la raison dans l'Historique (revue du 12 décembre 2026, D11)
                val kg = loadTxt(x.id, q[0])
                ups.getOrPut(d) { mutableListOf() }.add("=" + if (nk <= q[0]) t("$nm reste à $kg : $ISO_MAX répétitions atteintes, pas de charge plus lourde", "$nm stays at $kg: $ISO_MAX reps reached, no heavier load")
                    else { val j = java.text.SimpleDateFormat("d MMM", fr.pgragnic.force.L.loc).format(java.util.Date(last[x.id]!! + 14 * DAY)); val pc = Math.round(weeklyCap() * 100)
                        t("$nm reste à $kg : hausse limitée à +$pc % par semaine, ${loadTxt(x.id, nk)} au plus tard le $j", "$nm stays at $kg: increase capped at +$pc % a week, ${loadTxt(x.id, nk)} by $j at the latest") })
            }
        } else if (x.done < min(r, x.target) - 1) {   // manquée par rapport à ce qui était demandé (anciennes séances à 10 : pas un échec)
            q[2]++
            if (q[2] >= 2) {
                q[2] = 0.0
                if (r > ISO_MIN) { q[3] = ISO_MIN.toDouble(); ups.getOrPut(d) { mutableListOf() }.add("↓" + t("$nm ${loadTxt(x.id, q[0])} : retour à $ISO_MIN répétitions (manquées 2 fois)", "$nm ${loadTxt(x.id, q[0])}: back to $ISO_MIN reps (missed twice)")) }
                else { val nk = nextStep(x.id, q[0], -1); if (nk < q[0]) { ups.getOrPut(d) { mutableListOf() }.add("↓" + t("$nm ${loadTxt(x.id, q[0])} → ${loadTxt(x.id, nk)} (répétitions manquées 2 fois)", "$nm ${loadTxt(x.id, q[0])} → ${loadTxt(x.id, nk)} (reps missed twice)")); q[0] = nk
                    baisses[x.id] = d to t("répétitions manquées 2 fois de suite", "reps missed twice in a row") } }
            }
        } else q[2] = 0.0
    }

    /** Progression des exercices au poids du corps (Philippe, 16 décembre 2026 13 h 39, capture de Progrès → Semaine, bird dog 10 · 10
     *  pour 8 : « Oui c'est trop facile, est-ce que l'application le remplacera ? » ; 13 h 50, à « A. Progression au poids du corps,
     *  B. Passage à une variante plus dure, C. A puis B » : « Option C »). Étape A : deux séances faciles (toutes les séries faites
     *  avec 3 répétitions ou plus en réserve, 2 répétitions ou plus au-delà de l'objectif à la série la plus dure, ou ressenti « Facile ») → 2 répétitions de plus, jusqu'à $BW_MAX ; puis maintien de 3 s en
     *  haut du mouvement ; deux séances manquées → on revient d'un cran. Étape B (variante plus dure) : annoncée, liste à valider.
     *  Par exercice : [répétitions en plus, maintien (0 / 1), séances faciles, séances manquées, au maximum (0 / 1)]. */
    val bwq = HashMap<String, DoubleArray>()
    const val BW_MAX = 15
    const val BW_HOLD = 3.0
    fun bwDp(id: String) = EX[id]?.let { it.lt == "bw" && it.m != "time" } == true
    fun bwBonus(id: String, w: Int) = if (isDl(w)) 0 else bwq[id]?.get(0)?.toInt() ?: 0
    fun bwHold(id: String, w: Int) = !isDl(w) && (bwq[id]?.get(1) ?: 0.0) > 0
    /** Étape B : variante plus dure une fois au maximum (Philippe, 16 décembre 2026 15 h 46, à la liste proposée : « Cette liste me
     *  convient, pour le bird dog : dead Bug lesté »). Premier exercice faisable avec le matériel ; la variante a ensuite sa propre progression. */
    val HARDER = mapOf("wallpush" to listOf("incline"), "incline" to listOf("pushup"), "squatpdc" to listOf("lungebw"),
        "lungebw" to listOf("bulgarian"), "crunchbw" to listOf("crunch", "medcrunch"), "deadbug" to listOf("dbugw"),
        "chairdip" to listOf("dips"), "calfbw" to listOf("calf1"), "birddog" to listOf("dbugw"),
        // superman au maximum : superman lesté (Philippe, 19 décembre 2026 17 h 55 : « Option B »)
        "superman" to listOf("supermanw"))
    fun bwMax(id: String) = (bwq[id]?.get(4) ?: 0.0) > 0
    /** Exercice proposé à la place de [id] s'il est au maximum (en chaîne : pompes contre le mur → sur les genoux → classiques). */
    fun harder(id: String, g: Gear = gear, taken: Set<String> = emptySet()): String {
        var cur = id; val seen = HashSet<String>()
        while (bwMax(cur) && seen.add(cur)) cur = HARDER[cur]?.firstOrNull { ok(it, g) && it !in taken } ?: break
        return cur
    }
    var bwVer = 0; private set

    /** Suite des variantes plus dures d'un exercice (étape B), dans l'ordre : la première faisable avec le matériel à chaque étape,
     *  sinon la première de la liste (écran Réglages → Exercices). */
    fun variantes(id: String, g: Gear = gear): List<String> {
        val out = ArrayList<String>(); var cur = id
        while (true) { val l = HARDER[cur]?.filter { it != id && it !in out } ?: break; val nx = l.firstOrNull { ok(it, g) } ?: l.firstOrNull() ?: break; out += nx; cur = nx }
        return out
    }

    /** Charges des 8 prochaines semaines si chaque séance est réussie (objectif atteint, ressenti « Juste bien »), avec les mêmes règles que
     *  la progression réelle (séances avant une hausse, plafond par semaine, double progression en isolation) ; hors semaines de décharge.
     *  Rythme : nombre de séances de la semaine qui contiennent l'exercice. Écran Réglages → Exercices (Philippe, 17 décembre 2026 9 h 21 :
     *  « je souhaiterais aussi pouvoir visualiser les futurs exercices avec le matériel que j'ai et avec les futures montées en charge ? » ;
     *  « Prochaine charge et date », « Projection 8 semaines »). Remet l'état réel des charges à la fin. */
    fun projection(id: String, log: List<Entry>, st: Settings, weeks: Int = 8): List<Pair<Long, Double>> {
        if (!hasDb(id)) return emptyList()
        val perWk = week(st.c).values.count { id in it }.coerceAtLeast(1)
        val wf = if (isDl(st.w)) (0..12).firstOrNull { !isDl(it) } ?: st.w else st.w
        val now = System.currentTimeMillis(); val n = EX[id]?.n ?: id
        computeLoads(log, st)
        val out = arrayListOf(now to (loads[id]?.get(0) ?: return emptyList())); val fake = ArrayList<Entry>()
        try {
            for (i in 1..weeks * perWk) {
                val d = now + (i * 7.0 / perWk * DAY).toLong(); val kg = loads[id]?.get(0) ?: break
                val tg = if (id in ISO_DP) isoReps(id) else work(id, wf).reps
                fake += Entry(d = d, c = st.c, w = wf, s = "P", ex = listOf(ExRec(id, n, kg, tg, sets = List(3) { SetRec(tg, 1) }, done = tg)))
                computeLoads(log + fake, st); out += d to (loads[id]?.get(0) ?: kg)
            }
        } finally { computeLoads(log, st) }
        return out
    }

    private fun bwStep(x: ExRec, d: Long) {
        val q = bwq.getOrPut(x.id) { doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0) }; val nm = t(x.n, tr(x.n))
        fun line(c: String, fr: String, en: String) { ups.getOrPut(d) { mutableListOf() }.add(c + t("$nm : $fr", "$nm: $en")) }
        val facile = x.done >= x.target && x.f != "Difficile" &&
            (x.f == "Facile" || x.done >= x.target + 2 || (x.sets.isNotEmpty() && x.sets.all { (it.res ?: 0) >= 3 }))
        if (facile) {
            q[3] = 0.0; q[2]++
            if (q[2] < 2) { line("=", "séance facile 1 sur 2 avant la hausse", "easy workout 1 of 2 before the increase"); return }
            q[2] = 0.0
            when {
                x.target + 2 <= BW_MAX -> { q[0] += 2; line("↑", "${x.target + 2} répétitions", "${x.target + 2} reps") }
                q[1] == 0.0 -> { q[1] = 1.0; line("↑", "maintien de ${BW_HOLD.toInt()} s en haut du mouvement", "${BW_HOLD.toInt()} s hold at the top") }
                else -> { q[4] = 1.0
                    val v = HARDER[x.id]?.firstOrNull { ok(it) }?.let { EX[it]?.n }
                    if (v != null) line("↑", "au maximum ($BW_MAX répétitions, maintien), place à : $v", "at the maximum ($BW_MAX reps, hold), next: ${tr(v)}")
                    else line("=", "au maximum ($BW_MAX répétitions, maintien)", "at the maximum ($BW_MAX reps, hold)") }
            }
        } else if (x.done < x.target - 1) {
            q[2] = 0.0; q[3]++
            if (q[3] >= 2) {
                q[3] = 0.0; q[4] = 0.0
                if (q[1] > 0) { q[1] = 0.0; line("↓", "sans maintien (répétitions manquées 2 fois)", "no hold (reps missed twice)") }
                else if (q[0] > 0) { q[0] = maxOf(0.0, q[0] - 2); line("↓", "${x.target - 2} répétitions (répétitions manquées 2 fois)", "${x.target - 2} reps (reps missed twice)") }
            }
        } else { q[2] = 0.0; q[3] = 0.0 }
    }

    fun kgOf(id: String, w: Int, st: Settings): Double { val q = loads[id] ?: return 0.0; return if (isDl(w)) nextStep(id, q[0], -1) else q[0] }

    /** Disques à mettre de chaque côté d'un haltère réglable pour obtenir kg. */
    fun platesFor(kg: Double, st: Settings): String {
        val g = gear
        if (g.dbMode == "fixed") return t("haltères de ${fk(kg)} kg", "${fk(kg)} kg dumbbells")
        return montage((kg - g.bar) / 2, g.plates.map { it.kg to it.n })
    }

    /** Disques de chaque côté pour [rem0] kg par côté avec les disques [plates] (poids, nombre total) ; « (incomplet) » si le compte n'y est pas,
     *  « barre seule » sans disque (revue du 12 décembre 2026, D11 et E3). Les plus lourds d'abord, mais toutes les combinaisons sont essayées :
     *  avec des poids ajoutés à la main (24 décembre 2026), 6 kg se fait en 3 × 2 kg même si un disque de 5 kg est là. */
    fun montage(rem0: Double, plates: List<Pair<Double, Int>>): String {
        if (rem0 <= TOL) return t("barre seule", "bar only")
        val ok = parCote(rem0, plates)
        val ns = ok ?: run { var rem = rem0; plates.sortedByDescending { it.first }.map { (kg, nb) -> val n = min(nb / 2, floor((rem + TOL) / kg).toInt()); rem -= n * kg; kg to n }.filter { it.second > 0 } }
        val parts = ns.map { (kg, n) -> (if (n > 1) "$n × " else "") + Gear.disqueTxt(kg).replace('\u00A0', ' ') }
        val inc = if (ok == null) t(" (incomplet)", " (incomplete)") else ""
        return if (parts.isEmpty()) t("barre seule", "bar only") + inc else parts.joinToString(" + ") + t(" par côté", " per side") + inc
    }
    /** les charges sont arrondies au dixième : 0,05 kg d'écart par côté au plus */
    private const val TOL = .06
    /** Disques d'un côté (poids, nombre) pour [rem0] kg, les plus lourds d'abord ; vide pour la barre seule, null si c'est impossible. */
    fun parCote(rem0: Double, plates: List<Pair<Double, Int>>): List<Pair<Double, Int>>? {
        val l = plates.filter { it.first > 0 && it.second >= 2 }.sortedByDescending { it.first }
        val reste = DoubleArray(l.size + 1); for (i in l.indices.reversed()) reste[i] = reste[i + 1] + l[i].first * (l[i].second / 2)
        fun exact(i: Int, rem: Double): List<Pair<Double, Int>>? {
            if (rem <= TOL) return emptyList()
            if (rem > reste[i] + TOL) return null
            for (n in min(l[i].second / 2, floor((rem + TOL) / l[i].first).toInt()) downTo 0) {
                val r = exact(i + 1, rem - n * l[i].first) ?: continue
                return if (n > 0) listOf(l[i].first to n) + r else r
            }
            return null
        }
        return exact(0, rem0)
    }

    /** Disques de chaque côté de la barre longue. */
    fun bbPlates(kg: Double): String {
        val g = gear; return montage((kg - g.bbBar) / 2, g.bbStock().map { it.kg to it.n })
    }

    fun nDb(id: String) = if (EX[id]!!.l.startsWith("1")) 1 else 2
    fun load(id: String, w: Int, st: Settings): String {
        val e = EX[id]!!
        if (!hasDb(id)) return e.l
        val v = kgOf(id, w, st); val kg = fk(v)
        return when (e.tool) {
            "kb" -> if (L.en) tr(e.l) + " · $kg kg" else e.l.replace("1 kettlebell", "1 kettlebell de $kg kg")
            "bb" -> t("barre chargée à $kg kg", "barbell loaded to $kg kg")
            "band", "mini" -> tr(e.l) + t(" · résistance ", " · resistance ") + loadTxt(id, v)
            else -> if (e.l.startsWith("1")) (if (L.en) tr(e.l) + " · $kg kg" else e.l.replace("1 haltère", "1 haltère de $kg kg")) else "2 × $kg kg"
        }
    }

    fun work(id: String, w: Int): Work {
        val e = EX[id]!!; val W = W(w)
        if (e.m == "time") return Work(W.pl.toDouble(), 0, 0.0, listOf(1.5, 1.5, 1.5, 1.5), "${W.pl} s")
        // isolation des bras et des épaules : 12 à 15 répétitions selon la progression (décharge : répétitions de la semaine)
        val reps0 = if (id in ISO_DP && !isDl(w)) isoReps(id)
            else max(5, W.r + e.dr + if (e.lt == "bw" || e.lt == "band") Gear.repsFor(gear.obj) else Gear.repsFor(gear.obj) / 2)
        // poids du corps : répétitions en plus (jusqu'à BW_MAX) et maintien en haut, d'après les séances faciles (bwStep)
        val reps = if (bwDp(id) && bwBonus(id, w) > 0) maxOf(reps0, minOf(BW_MAX, reps0 + bwBonus(id, w))) else reps0
        val hold = bwDp(id) && bwHold(id, w)
        val tient = if (hold) t(" · tiens ${BW_HOLD.toInt()} s", " · hold ${BW_HOLD.toInt()} s") else ""
        if (e.m == "alt") { val tpa = listOf(1.0, if (hold) BW_HOLD else 1.0, 1.0, 0.0); val rta = tpa.sum()
            return Work(reps * 2 * rta, reps, rta, tpa, t("$reps / côté", "$reps / side") + tient) }
        val tp = (e.tp ?: W.tp).let { if (hold && it.size > 1) it.toMutableList().also { m -> m[1] = maxOf(m[1], BW_HOLD) } else it }
        val rt = tp.sum(); val n = if (e.m == "uni") reps * 2 else reps
        return Work(n * rt + (if (e.m == "uni") SWAP else 0.0), reps, rt, tp, "$reps" + (if (e.m == "uni") t(" / côté", " / side") else " reps") + tient)
    }

    /** Changement de disques avant un exercice : [c] haltères à recharger pour un exercice à [n] haltères, ou la barre ([bb]) ;
     *  [demonte] : stock commun, l'autre matériel est à démonter d'abord ; [disques] : montage de la barre. */
    class Pas(val c: Int, val n: Int, val bb: Boolean = false, val demonte: Boolean = false, val disques: String = "")
    /** [preDb], [preBb] : haltères et barre réglés dès la préparation (montage de la barre, null si elle attend). */
    class Sim(val ch: Int, val stops: Int, val steps: List<Pas?>, val kgs: List<Double>, val preDb: Boolean, val preBb: String?)
    /** Montages déjà calculés pour une même séance (deux exercices à la même charge). */
    private class Montages(val g: Gear) {
        private val haltere = HashMap<Double, Map<Double, Int>>(); private val barre = HashMap<List<Double>, Map<Double, Int>?>()
        /** disques d'un haltère : poids → nombre */
        fun db(kg: Double) = haltere.getOrPut(kg) { (parCote((kg - g.bar) / 2, g.plates.map { it.kg to it.n }) ?: emptyList()).associate { it.first to it.second * 2 } }
        /** disques de la barre à [kg] quand les haltères sont à [s] (null : démontés) ; null si le stock n'y suffit pas */
        fun bb(kg: Double, s: DoubleArray?): Map<Double, Int>? = barre.getOrPut(listOf(kg) + (if (g.partage && s != null) s.sorted() else emptyList())) {
            val pris = HashMap<Double, Int>()
            if (g.partage) s?.forEach { v -> db(v).forEach { (p, n) -> pris[p] = (pris[p] ?: 0) + n } }
            parCote((kg - g.bbBar) / 2, g.bbStock().map { it.kg to it.n - (pris[it.kg] ?: 0) })?.associate { it.first to it.second * 2 }
        }
        /** les haltères à [s] et la barre déjà chargée avec [b] tiennent-ils ensemble dans le stock ? */
        fun ensemble(s: DoubleArray, b: Map<Double, Int>): Boolean {
            if (!g.partage) return true
            val pris = HashMap(b); s.forEach { v -> db(v).forEach { (p, n) -> pris[p] = (pris[p] ?: 0) + n } }
            val stock = g.bbStock().associate { it.kg to it.n }
            return pris.all { (p, n) -> n <= (stock[p] ?: 0) }
        }
        fun texte(b: Map<Double, Int>) = if (b.isEmpty()) t("barre seule", "bar only") else montage(b.entries.sumOf { it.key * it.value } / 2, b.map { it.key to it.value })
    }
    /** [prep] : exercices d'après lesquels le matériel a été réglé à la préparation (l'exercice remplacé en cours de séance, Remplace) */
    fun simDb(order: List<String>, w: Int, st: Settings, prep: List<String> = order): Sim = simDb(order, w, st, Montages(gear), prep)
    private fun simDb(order: List<String>, w: Int, st: Settings, M: Montages, prep: List<String> = order): Sim {
        val g = M.g; val steps = ArrayList<Pas?>(); val kgs = order.map { kgOf(it, w, st) }; var ch = 0; var stops = 0
        val kgp = if (prep === order) kgs else prep.map { kgOf(it, w, st) }
        fun db(id: String, kg: Double) = kg > 0 && toolOf(id) == "db" && g.dbMode != "fixed"
        fun bb(id: String, kg: Double) = kg > 0 && toolOf(id) == "bb"
        fun estDb(i: Int) = db(order[i], kgs[i])
        fun estBb(i: Int) = bb(order[i], kgs[i])
        // préparation : haltères et barre réglés pour leur premier exercice ; stock commun insuffisant : seulement le premier des deux à servir
        val d0 = prep.indices.firstOrNull { db(prep[it], kgp[it]) }; val b0 = prep.indices.firstOrNull { bb(prep[it], kgp[it]) }
        var cur: DoubleArray? = d0?.let { doubleArrayOf(kgp[it], kgp[it]) }; var bar: Map<Double, Int>? = null; var barKg = 0.0
        if (b0 != null) {
            bar = M.bb(kgp[b0], cur)
            if (bar == null && (d0 == null || b0 < d0)) { cur = null; bar = M.bb(kgp[b0], null) ?: emptyMap() }
            if (bar != null) barKg = kgp[b0]
        }
        val preDb = cur != null; val preBb = bar?.let { M.texte(it) }
        order.indices.forEach { i ->
            val kg = kgs[i]
            if (estDb(i)) {
                val n = nDb(order[i]); var c = 0
                // haltères démontés : un exercice à un haltère n'en recharge qu'un
                val s = cur?.copyOf() ?: doubleArrayOf(g.bar, g.bar)
                if (n == 2) { c = (if (s[0] != kg) 1 else 0) + (if (s[1] != kg) 1 else 0); s[0] = kg; s[1] = kg }
                else if (s[0] != kg && s[1] != kg) { c = 1; s[1] = kg }
                cur = s
                val dem = c > 0 && bar?.let { !M.ensemble(s, it) } == true
                if (dem) { bar = null; barKg = 0.0 }
                ch += c + (if (dem) 1 else 0); if (c > 0) stops++
                steps += if (c > 0) Pas(c, n, demonte = dem) else null
            } else if (estBb(i) && barKg != kg) {
                var b = M.bb(kg, cur); val dem = b == null && cur != null
                if (b == null) { cur = null; b = M.bb(kg, null) ?: emptyMap() }
                bar = b; barKg = kg
                ch += 1 + (if (dem) 2 else 0); stops++
                steps += Pas(1, 1, bb = true, demonte = dem, disques = M.texte(b))
            } else steps += null
        }
        return Sim(ch, stops, steps, kgs, preDb, preBb)
    }

    private fun prim(id: String) = (MAP[id] ?: emptyMap()).filter { it.value >= .7 }.keys

    /** séance déjà faite cette semaine du programme : figée, sans ajustement de récupération */
    fun doneIn(c: Int, w: Int, s: String) = Store.log.value.any { it.c == c && it.w == w && it.s == s }
    fun orderEx(c: Int, s: String, w: Int, st: Settings): List<String> {
        val ex = sessEx(c, s)
        val core = ex.filter { it in CORE }; val rest = ex.filter { it !in CORE }
        var best: List<String>? = null; var bc = 1e9
        fun perm(a: List<String>, pre: List<String>) {
            if (a.isEmpty()) {
                val o = pre + core
                // Changements de disques plus pris en compte (Philippe, 2 janvier 2027 11 h 49 : « Oublions le critère changement de disque, je les change
                // assez vite avec l'habitude »). Ordre : zone à travailler, gros exercices (avec ou sans charge) avant l'isolation,
                // pas deux fois de suite le même muscle, puis l'ordre du programme ; gainage toujours à la fin.
                var cost = 0.0
                for (i in 1 until o.size) { val p = prim(o[i - 1]); if (prim(o[i]).any { it in p }) cost += 8 }
                for (i in pre.indices) for (j in i + 1 until pre.size) if (!gros(pre[i]) && gros(pre[j])) cost += 12
                pre.forEachIndexed { i, x -> cost += abs(ex.indexOf(x) - i) * .01; if (gear.focus(x)) cost += i * 15 }
                if (cost < bc) { bc = cost; best = o }
                return
            }
            a.forEachIndexed { i, x -> perm(a.take(i) + a.drop(i + 1), pre + x) }
        }
        perm(rest, emptyList())
        // remplacements du jour décidés avec le coach (Adapt)
        // puis ajustements selon la récupération des muscles (Recup : remplacé, retiré ou une série de moins)
        val base0 = (best ?: ex).map { Adapt.swap(it) }.distinct()
        val base = Recup.apply(c, base0) // adaptée aussi quand la séance est déjà faite cette semaine (« Séance en plus ») (Philippe, 12 décembre 2026 21 h 52 : « Ok »)
        // muscle peu travaillé les 2 semaines passées : petit exercice ajouté en fin de séance (Balance.extras)
        return base + (Balance.extras(base) + Finition.pour(base, w)).filter { it !in base }
    }

    /**
     * Séance complète. Si elle dépasse la durée maximale choisie (Infos → Durée des séances), on retire des séries une à une,
     * d'abord au gainage, puis aux petits exercices (bras, épaules…), en dernier aux gros exercices ; jamais en dessous de 2 séries,
     * et les zones à travailler passent en dernier.
     */
    fun phases(c: Int, w: Int, s: String, restS: Int, st: Settings, log: List<Entry>, limite: Boolean = true): List<Phase> {
        // durée maximale habituelle, ou celle du jour décidée avec le coach si elle est plus courte
        // bloc d'une séance en 3 fois : environ 20 minutes avec la pause choisie (Blocs)
        val cap = if (!limite) null else listOfNotNull(gear.maxMin, Adapt.maxMin, if (Blocs.actif) Blocs.MINUTES else null).minOrNull()?.let { it * 60.0 }
        val ns = HashMap<String, Int>()
        var P = build(c, w, s, restS, st, log, ns)
        if (cap == null) return P
        val exo = P.filter { it.k == "work" }.mapNotNull { it.ex }.distinct()
        exo.forEach { ns[it] = P.count { p -> p.k == "work" && p.ex == it } }
        fun rank(id: String) = (if (id in CORE) 0 else if (id in BIG || id in HEAVY) 2 else 1) + (if (gear.focus(id)) 3 else 0)
        while (P.sumOf { it.dur } > cap) {
            val id = exo.filter { ns[it]!! > 2 }.sortedWith(compareBy<String>({ rank(it) }, { -ns[it]!! }, { -exo.indexOf(it) })).firstOrNull() ?: break
            ns[id] = ns[id]!! - 1
            P = build(c, w, s, restS, st, log, ns)
        }
        // toujours trop long : l'exercice ajouté pour un muscle peu travaillé saute
        if (P.sumOf { it.dur } > cap && orderEx(c, s, w, st).any { it in Balance.extraIds }) {
            Balance.noExtra = true; try { P = build(c, w, s, restS, st, log, ns) } finally { Balance.noExtra = false }
        }
        return P
    }

    /** Séance avec exactement les exercices [ids] et leurs nombres de séries ; [prep] : exercices prévus quand le matériel a été préparé (Remplace). */
    fun rebuild(c: Int, w: Int, s: String, st: Settings, log: List<Entry>, ids: List<String>, series: Map<String, Int>, prep: List<String>): List<Phase> {
        val av = Suite.only; Suite.only = ids
        try { return build(c, w, s, st.rest, st, log, series, prep) } finally { Suite.only = av }
    }

    private fun build(c: Int, w: Int, s: String, restS: Int, st: Settings, log: List<Entry>, nsOver: Map<String, Int>, prep: List<String>? = null): ArrayList<Phase> {
        val S = sess(c)[s] ?: sess(c).values.first(); val W = W(w); val P = ArrayList<Phase>()
        computeLoads(log, st)
        // suite d'une séance interrompue : exactement les exercices restants, dans leur ordre (Suite)
        val exo = Suite.only ?: orderEx(c, s, w, st); val sim = simDb(exo, w, st, prep ?: exo)
        val pre = Recup.without { // adaptée aussi quand la séance est déjà faite cette semaine (« Séance en plus ») (Philippe, 12 décembre 2026 21 h 52 : « Ok »)
             orderEx(c, s, w, st) }.filter { it !in Balance.extraIds || it in sessEx(c, s) }
        val first = exo.firstOrNull { kgOf(it, w, st) > 0 && toolOf(it) == "db" }
        val adj = gear.dbMode != "fixed"
        val need = exo.mapNotNull { EX[it]?.eq }.flatten().flatMap { it.split("|").take(1) }.toSet()
        val tools = listOfNotNull(if ("kb" in need) t("ta kettlebell", "your kettlebell") else null, if ("band" in need) t("ta bande à poignées", "your handle band") else null, if ("mini" in need) t("ta mini-bande", "your mini band") else null,
            if (exo.any { EX[it]?.eq?.any { q -> "chair" in q } == true }) t("une chaise stable", "a sturdy chair") else null, if ("bench" in need || "incbench" in need) t("ton banc", "your bench") else null,
            exo.firstOrNull { toolOf(it) == "bb" }?.let { sim.preBb?.let { d -> t("la barre à ${fk(kgOf(it, w, st))} kg ($d)", "the barbell at ${fk(kgOf(it, w, st))} kg ($d)") } ?: t("la barre, à charger plus tard", "the barbell, to load later") },
            if ("abwheel" in need) t("ta roue abdominale", "your ab wheel") else null)
        P += Phase("prep", blk = "Préparation", n = "Prépare ton matériel",
            tip = (if (first != null) (if (adj && !sim.preDb) t("Laisse les haltères démontés pour l'instant, leurs disques servent à la barre", "Leave the dumbbells unloaded for now, their plates go on the barbell") else if (adj) t("Règle les 2 haltères à ${fk(kgOf(first, w, st))} kg : ${platesFor(kgOf(first, w, st), st)}", "Set both dumbbells to ${fk(kgOf(first, w, st))} kg: ${platesFor(kgOf(first, w, st), st)}") else t("Prends les haltères de ${fk(kgOf(first, w, st))} kg", "Take the ${fk(kgOf(first, w, st))} kg dumbbells")) else "Un tapis au sol") +
                (if (tools.isNotEmpty()) t(" · Prévois aussi ", " · Also have ") + tools.joinToString(", ") else ""),
            dur = if (first != null) 20.0 else 10.0, pose = "circle")
        // séance adaptée (récupération ou coach) : échauffement et étirements choisis d'après les exercices proposés (Echauf)
        // bloc d'une séance en 3 fois : échauffement de 3 minutes pour les muscles du bloc (Blocs)
        val adaptee = Blocs.actif || Suite.only == null && exo.filter { it !in Balance.extraIds || it in sessEx(c, s) }.toSet() != sessEx(c, s).toSet()
        val warm = if (adaptee) Echauf.warm(S.warm, exo, Recup.etat().R, gear.limits) else S.warm
        // séance en 3 fois : aucun retour au calme dans les blocs (Philippe, 17 décembre 2026 23 h 40 : « Aucun en mode blocs »)
        val cool = if (Blocs.actif) emptyList() else if (adaptee) Echauf.cool(S.cool, exo) else S.cool
        warm.map { upg(WARM_UP, it, s) }.forEachIndexed { i, k ->
            val x = WU[k]!!
            P += Phase("warm", blk = "Échauffement", n = x[1].jsonPrimitive.content, det = "${i + 1}/3 · 1 min", tip = x[2].jsonPrimitive.content,
                dur = 60.0, pose = x[0].jsonPrimitive.content, nodb = x.size > 3,
                // rythme propre au mouvement si le programme en donne un (WTP), sinon 2,2 s par aller-retour
                tp = raw["WTP"]?.jsonObject?.get(k)?.jsonArray?.map { it.jsonPrimitive.double } ?: listOf(1.0, 0.0, 1.2, 0.0))
        }
        P += Phase("switch", ei = 0, set = 0, blk = "Échauffement terminé", dur = 20.0)
        exo.forEachIndexed { ei, id ->
            val wk = work(id, w); val e = EX[id]!!
            sim.steps[ei]?.let { sc ->
                val pr = P.last()
                if (pr.k == "rest" || pr.k == "switch") {
                    val kg = sim.kgs[ei]
                    pr.chg = if (sc.bb) (if (sc.demonte) t("Démonte les haltères, puis charge la barre à ", "Unload the dumbbells, then load the barbell to ") else t("Charge la barre à ", "Load the barbell to ")) + t("${fk(kg)} kg : ${sc.disques}", "${fk(kg)} kg: ${sc.disques}")
                        else (if (sc.demonte) t("Démonte la barre, puis change les disques : ", "Unload the barbell, then change the plates: ") else t("Change les disques : ", "Change the plates: ")) +
                        (if (sc.c == 1 && sc.n == 2) t("le 2ᵉ haltère", "the 2nd dumbbell") else if (sc.c == 1) t("un haltère", "one dumbbell") else t("les 2 haltères", "both dumbbells")) +
                        t(" à ${fk(kg)} kg : ${platesFor(kg, st)}", " to ${fk(kg)} kg: ${platesFor(kg, st)}")
                    pr.dur = max(pr.dur, if (sc.demonte) 90.0 else 60.0)
                }
            }
            val invOn = e.inv && e.m != "time" && e.m != "alt"
            // bloc d'une séance en 3 fois : une série de plus sur les gros exercices, hors décharge (Blocs)
            val bloc = if (Blocs.actif && gros(id) && id !in CORE && !isDl(w)) 1 else 0
            val ns = nsOver[id] ?: if (id in Balance.extraIds && id !in sessEx(c, s)) 2 else max(1, adaptSets(W.s + extraSets(id, w) + bloc) - Recup.less(c, pre, id))
            for (i in 1..ns) {
                P += Phase("work", ei = ei, set = i, inv = invOn, blk = t("Exercice ${ei + 1}/${exo.size} · Série $i/${ns}", "Exercise ${ei + 1}/${exo.size} · Set $i/${ns}"), n = e.n,
                    det = t("Série $i/${ns} · ${wk.label} · ${load(id, w, st)}", "Set $i/${ns} · ${wk.label} · ${tr(load(id, w, st))}"), tip = e.tip, dur = wk.dur, pose = e.pose, ex = id, nodb = e.tool != "db" && e.tool != "kb",
                    tp = if (invOn) listOf(wk.tp[2], wk.tp[1], wk.tp[0], wk.tp[3]) else wk.tp, rt = wk.rt, reps = wk.reps, m = e.m)
                val last = ei == exo.size - 1 && i == ns
                if (last) continue
                val pz = pauseOf(id, restS)
                if (i < ns) P += Phase("rest", ei = ei, set = i, blk = t("Exercice ${ei + 1}/${exo.size}", "Exercise ${ei + 1}/${exo.size}"), n = "Pause",
                    det = t("Série $i/${ns} terminée · encore ${ns - i} série", "Set $i/${ns} done · ${ns - i} more set") + (if (ns - i > 1) "s" else "") + t(" de ", " of ") + tr(e.n), dur = pz.toDouble())
                else P += Phase("switch", ei = ei + 1, set = 0, blk = t("Exercice ${ei + 1}/${exo.size} terminé", "Exercise ${ei + 1}/${exo.size} done"), dur = max(45, pz).toDouble())
            }
        }
        cool.map { upg(COOL_UP, it, s) }.forEachIndexed { i, cId -> P += Phase("cool", blk = "Retour au calme", n = COOLN[cId] ?: cId, det = "${i + 1}/3 · " + if (sides(cId)) t("20 s par côté", "20 s per side") else "40 s", tip = "Respire, relâche sans forcer", dur = 40.0, pose = cId) }
        P += Phase("end")
        P.forEachIndexed { i, p ->
            if (p.k == "rest" || p.k == "prep" || p.k == "switch") {
                val nx = P.drop(i + 1).firstOrNull { it.k != "rest" && it.k != "switch" }
                if (nx != null && nx.k != "end") {
                    p.next = nx; p.pose = nx.pose; p.ex = nx.ex; p.nodb = nx.nodb; p.ghostTp = listOf(1.2, .4, 1.6, .6)
                    if (p.k == "switch") { p.n = nx.n; p.det = t("Exercice ${nx.ei + 1}/${exo.size} · ${P.count { it.k == "work" && it.ei == nx.ei }} séries · ", "Exercise ${nx.ei + 1}/${exo.size} · ${P.count { it.k == "work" && it.ei == nx.ei }} sets · ") + nx.det.split(" · ").drop(1).joinToString(" · "); p.tip = p.chg ?: nx.tip }
                }
            }
        }
        return P
    }

    /** Temps de pose pour une avancée « visible » f (0 → 1). Certaines poses ont déjà des images clés resserrées en fin de mouvement
     *  (goblet squat, soulevé de terre jambes tendues), et l'accélération / décélération du lecteur s'y ajoutait : le personnage semblait
     *  arrivé en bas près d'une seconde avant « Tiens » (Philippe, 21 novembre 18 h 43 : « Est-ce que tu pourrais vérifier le timing de
     *  l'étape tiens dans les exercices de soulevé de terre jambes tendues et gobelet squat ? »). On répartit donc f selon le déplacement
     *  réel des articulations entre les images clés : le personnage arrive en bas au moment de « Tiens ». */
    private val warpCache = HashMap<String, Pair<DoubleArray, DoubleArray>>()
    fun warp(id: String?, f: Double): Double {
        if (id == null) return f
        val (ts, cum) = warpCache.getOrPut(id) {
            runCatching {
                val ks = raw["POSES3"]!!.jsonObject[id]!!.jsonObject["k"]!!.jsonArray.map { it.jsonObject }
                val ts = DoubleArray(ks.size) { ks[it]["t"]!!.jsonPrimitive.double }; val cum = DoubleArray(ks.size)
                for (i in 1 until ks.size) {
                    var d = 0.0
                    for ((k, av) in ks[i - 1]) { val a = av as? JsonArray ?: continue; val b = ks[i][k] as? JsonArray ?: continue
                        if (a.size != 3 || b.size != 3) continue
                        d += sqrt((0..2).sumOf { j -> (a[j].jsonPrimitive.double - b[j].jsonPrimitive.double).pow(2) }) }
                    cum[i] = cum[i - 1] + d
                }
                ts to cum
            }.getOrDefault(DoubleArray(0) to DoubleArray(0))
        }
        if (ts.size < 2 || ts.first() != 0.0 || ts.last() != 1.0) return f
        val tot = cum.last(); if (tot < 1e-3) return f
        val target = f.coerceIn(0.0, 1.0) * tot
        for (i in 1 until ts.size) if (cum[i] >= target) {
            val seg = cum[i] - cum[i - 1]; val u = if (seg < 1e-9) 1.0 else (target - cum[i - 1]) / seg
            return ts[i - 1] + (ts[i] - ts[i - 1]) * u
        }
        return 1.0
    }

    fun ease(x: Double) = if (x < .5) 2 * x * x else 1 - (-2 * x + 2).pow(2) / 2
    fun cycleK(t: Double, tp: List<Double>): Double {
        val T = tp.sum(); if (T <= 0) return 0.0
        val c = t % T
        if (c < tp[0]) return ease(c / tp[0])
        if (c < tp[0] + tp[1]) return 1.0
        if (c < tp[0] + tp[1] + tp[2]) return 1 - ease((c - tp[0] - tp[1]) / tp[2])
        return 0.0
    }

    /** Pause entre deux séries choisie selon l'exercice (Philippe, 1er décembre 2026 18 h 31 : « Choisis les temps de pause en fonction des exercices » ;
     *  18 h 33 : « 1. B » (réglage Courte / Normale / Longue qui décale toutes les pauses), « 2. Max 60 secondes ») :
     *  gros exercices et polyarticulaires 60 s, isolation 45 s, gainage et abdos 30 s ; Courte −15 s (15 s au moins) ; Longue : 120 s, 75 s et 60 s (15 décembre 2026). */
    val PAUSE_30 = setOf("plank", "wallsit", "birddog", "deadbug", "dbugw", "crunch", "crunchbw", "medcrunch", "superman", "supermanw", "abwheel", "kneeraise", "kbhalo")
    val PAUSE_45 = setOf("revcurl", "wristcurl", "curl", "bbcurl", "hammer", "kbcurl", "bandcurl", "ohtri", "kbohtri", "skull", "skullbench", "bandext", "lateral", "bandlat", "revfly", "pronet",
        "bandpull", "calf", "calf1", "calfbw", "kbcalf", "bridge", "mbbridge", "ballcurl")
    /** Réglage « Pause entre séries » (gardé en secondes dans le compte : 30, 45, 60, et 90 pour les anciennes versions) → −1 Courte, 0 Normale, 1 Longue. */
    fun restLevel(restS: Int) = if (restS <= 30) -1 else if (restS >= 60) 1 else 0
    fun pauseOf(id: String, restS: Int, obj: String? = GearStore.g.value.obj): Int {
        val base = if (id in PAUSE_30) 30 else if (id in PAUSE_45) 45 else 60
        // Longue : plafonds relevés avec les charges qui montent, 2 min sur les gros exercices, 75 s en isolation, 60 s en gainage et abdos,
        // quel que soit l'objectif (Philippe, 15 décembre 2026 17 h 46 : « comme les charges augmentent je pense qu'il faudrait rallonger
        // les pauses ? » ; 17 h 47, à « A. Relever les plafonds » : « A ») ; remplace l'exception de 90 s en prise de muscle du 4 décembre
        if (restLevel(restS) == 1) return when (base) { 30 -> 60; 45 -> 75; else -> 120 }
        return (base + if (restLevel(restS) == -1) -15 else 0).coerceIn(15, 60)
    }

    /** Pause pour changer de côté au milieu d'un exercice unilatéral (retour de Philippe : « Sur le rowing il n'y a pas de pause (5 secondes par exemple) pour changer de mains »). */
    const val SWAP = 5.0
    /** Exercice unilatéral : côté (0 gauche, 1 droit), temps écoulé dans le côté, et vrai pendant la pause de changement de côté. */
    /** Exercices d'un seul côté dont la pose de base travaille le côté droit (le personnage a sa gauche en x+) : rowing un bras (bras qui
     *  tire) et montée sur banc (jambe qui monte). Les autres commencent par la gauche ; le soulevé de terre sur une jambe annonce la
     *  jambe levée, la gauche en pose de base (Philippe, 13 novembre 16 h 35 : « Pour soulevé de terre sur une jambe, la gauche et la
     *  droite sont inversés »).
     *  (Philippe, capture du rowing unilatéral, 13 novembre : « C'est indiqué gauche pour le bras droit et vice versa ») */
    private val FIRST_RIGHT = setOf("row1", "benchrow", "stepup")
    /** côté travaillé : h = 0 première moitié de la série, 1 seconde moitié (en miroir) */
    fun uniRight(pose: String?, h: Int) = (pose in FIRST_RIGHT) == (h == 0)
    fun uniPos(q: Phase, pt: Double): Triple<Int, Double, Boolean> {
        val side = (q.dur - SWAP) / 2
        return when { pt < side -> Triple(0, pt, false); pt < side + SWAP -> Triple(1, 0.0, true); else -> Triple(1, pt - side - SWAP, false) }
    }

    /** Exercices alternés (bird dog, dead bug, halo) : côté annoncé à la répétition n (0 = première), celui du bras levé (décision du
     *  13 novembre, Philippe : « Je préfère bras levé »). Pose de base : bras droit levé (W2, côté x−, comme le bras qui tire du rowing
     *  unilatéral), donc droite aux répétitions paires, gauche (pose en miroir) aux impaires. Partagé par l'écran et la voix (revue du
     *  12 décembre 2026, B3 : la voix disait « Gauche » quand l'écran affichait « DROITE »). */
    fun altRight(n: Int) = n % 2 == 0
    /** Côté annoncé (écran et voix) : bras levé, sauf au dead bug lesté où seules les jambes bougent : jambe tendue, côté opposé au bras de la même répétition (Philippe, 12 décembre 2026 : « Jambe tendue ») */
    fun altSaidRight(n: Int, ex: String?) = if (ex == "dbugw") !altRight(n) else altRight(n)

    /** Repère vocal à l'instant t d'une phase d'effort. */
    fun cueAt(q: Phase, t0: Double): Pair<String, String>? {
        val t = max(0.0, t0)
        if (q.m == "time") {
            val cps = listOf(0.0 to "Tiens la position", q.dur / 2 to "Moitié", q.dur - 10 to "Dix secondes").filter { it.first >= 0 && (it.first == 0.0 || q.dur > 20) }
            var i = -1; cps.forEachIndexed { j, cp -> if (t >= cp.first) i = j }
            return if (i < 0) null else ("t$i" to if (i == 0) "" else cps[i].second)
        }
        if (q.m == "alt") {
            val n = floor(t / q.rt).toInt(); val tot = q.reps * 2; if (n >= tot) return null
            return ("a$n" to (if (n == tot - 1) t("Dernière. ", "Last one. ") else "") + if (altSaidRight(n, q.ex)) t("Droite", "Right") else t("Gauche", "Left"))
        }
        val tp = q.tp ?: return null
        val (h, lt, gap) = if (q.m == "uni") uniPos(q, t) else Triple(0, t, false)
        if (gap) return ("swap" to t("Change de côté", "Switch sides"))
        val rep = floor(lt / q.rt).toInt(); if (rep >= q.reps) return null
        val c = lt - rep * q.rt
        val ph = if (c < tp[0]) 0 else if (c < tp[0] + tp[1]) 1 else if (c < tp[0] + tp[1] + tp[2]) 2 else 3
        val txt = (if (q.inv) listOf("Descends", "Tiens", "Monte", "") else listOf("Monte", "Tiens", "Descends", ""))[ph]
        // « Dernière » dit au début de la dernière répétition, dans la même phrase que « Monte » pour ne pas se chevaucher (Philippe,
        // 15 décembre 2026 : « J'ai l'impression que depuis la dernière version, il y a une répétition de plus après le dernière ? » ;
        // 18 h 10 : « Dernière, option B ») ; avant, il était dit pendant la descente de l'avant-dernière répétition
        if (ph == 0 && rep == q.reps - 1 && q.reps > 1) return ("$h-$rep-$ph" to t("Dernière, ", "Last one, ") + tr(txt).lowercase())
        return ("$h-$rep-$ph" to txt)
    }

    fun feelOf(sets: List<SetRec>, tgt: Int): String {
        val rs = sets.mapNotNull { it.res }
        if (sets.any { it.r < tgt } || rs.any { it == 0 }) return "Difficile"
        if (rs.isNotEmpty() && rs.size == sets.size && rs.all { it >= 3 }) return "Facile"
        if (sets.isNotEmpty() && tgt > 0 && sets.all { it.r >= tgt + 3 }) return "Facile"   // 3 répétitions de plus à toutes les séries (« C », 17 décembre 2026)
        return "Juste bien"
    }

    fun fmt(s0: Double): String { val s = max(0, ceil(s0).toInt()); return "${s / 60}:" + (s % 60).toString().padStart(2, '0') }

    /** Kcal approximatives d'une séance (MET par type de phase). */
    fun sessKcal(P: List<Phase>, bw: Double) = r1(P.sumOf { (METP[it.k] ?: 0.0) * bw * it.dur / 3600 })
    /** Kcal du temps réellement passé dans chaque type de phase (secondes par type) : séance interrompue ou étapes passées comptées
     *  pour ce qui a été fait (revue du 12 décembre 2026, B7). */
    fun kcalOf(secs: Map<String, Double>, bw: Double) = r1(secs.entries.sumOf { (k, s) -> (METP[k] ?: 0.0) * bw * s / 3600 })
}
