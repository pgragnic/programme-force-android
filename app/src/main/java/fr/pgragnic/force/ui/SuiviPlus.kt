package fr.pgragnic.force.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.*
import kotlin.math.roundToInt

/** Bilan automatique de la semaine, calculé sur le téléphone. */
object Bilan {
    class B(val title: String, val lines: List<String>)

    fun auto(log: List<Entry>, days: List<DayRec>, st: Settings, now: Long = System.currentTimeMillis()): B {
        val m0 = monday(now); val wk = 7 * 864e5.toLong()
        val L = log.filter { it.ex.isNotEmpty() && it.d <= now }.sortedBy { it.d }
        val cur = L.filter { it.d >= m0 }
        // même période de la semaine dernière (du lundi au même moment), pas la semaine entière : plus de « −70 % » dès le mardi (revue du 12 décembre 2026, D6)
        val prev = L.filter { it.d >= m0 - wk && it.d < now - wk }
        val out = ArrayList<String>()
        // séances comptées sans lettre (les lettres ne sont plus affichées nulle part, Philippe, 4 décembre 2026 13 h 29 : « A »)
        val per = GearStore.g.value.perWeek
        out += t("Séances : ${cur.size} sur $per cette semaine.", "Workouts: ${cur.size} of $per this week.")
        // séries de travail à la place du volume en kg (Philippe, 19 décembre 2026 8 h 50 : « Remplacer par les séries (Recommandé) »)
        val v = cur.sumOf { seriesOf(it) }; val vp = prev.sumOf { seriesOf(it) }
        if (v > 0) out += t("Séries de travail : $v", "Working sets: $v") + if (vp > 0) t(" (${if (v >= vp) "+" else "−"}${kotlin.math.abs(v - vp)} par rapport au même moment de la semaine dernière).", " (${if (v >= vp) "+" else "−"}${kotlin.math.abs(v - vp)} vs the same point last week).") else "."
        // charges en hausse, semaines de décharge ignorées (sinon tout « monte » la semaine qui suit une décharge, D1) ; élastiques en niveaux (D5)
        val before = HashMap<String, Double>(); L.filter { it.d < m0 && !Prog.isDl(it.w) }.forEach { e -> e.ex.forEach { x -> if (x.kg > 0 && x.unit != "s") before[x.id] = x.kg } }
        val ups = LinkedHashMap<String, Pair<Double, Double>>()
        cur.filter { !Prog.isDl(it.w) }.forEach { e -> e.ex.forEach { x -> val b = before[x.id]; if (b != null && x.unit != "s" && x.kg > b + 1e-6) ups[x.id] = b to x.kg } }
        if (ups.isNotEmpty()) out += t("Charges en hausse : ", "Loads up: ") + ups.entries.joinToString(", ") { (id, p) -> "${tr(Prog.EX[id]?.n ?: id)} " +
            (if (Charges.bande(id)) "${Prog.loadTxt(id, p.first)} → ${Prog.loadTxt(id, p.second)}" else "${Prog.fk(p.first)} → ${Prog.fk(p.second)} kg") } + "."
        val hard = cur.flatMap { it.ex }.filter { it.f == "Difficile" }.map { Prog.EX[it.id]?.n ?: it.n }.distinct()
        if (hard.isNotEmpty()) out += t("Ressenti difficile sur : ${hard.joinToString(", ") { tr(it) }}. La charge restera la même la prochaine fois.", "Felt hard on: ${hard.joinToString(", ") { tr(it) }}. The load will stay the same next time.")
        val ld = LocalDate.now(); val steps = (0..6).mapNotNull { i -> days.firstOrNull { it.date == ld.minusDays(i.toLong()).toString() }?.steps?.takeIf { it > 0 } }
        if (steps.isNotEmpty()) out += t("Pas : ${String.format(fr.pgragnic.force.L.loc, "%,d", steps.average().roundToInt())} par jour en moyenne sur 7 jours.", "Steps: ${String.format(fr.pgragnic.force.L.loc, "%,d", steps.average().roundToInt())} per day on average over 7 days.")
        val acts = days.filter { it.act != null && Recovery.dayTs(it) >= m0 }
        if (acts.isNotEmpty()) out += t("Activités : ", "Activities: ") + acts.joinToString(", ") { actNom(it.act ?: "") + (it.dur?.let { d -> " $d min" } ?: "") + (it.dplus?.let { d -> " D+ $d m" } ?: "") } + "."
        val t0 = now - wk
        val k = L.filter { it.d >= t0 }.sumOf { Kcal.entry(it, log) } + days.filter { Recovery.dayTs(it) >= t0 }.sumOf { Kcal.day(it, log) }
        if (k > 0) out += t("Dépense estimée sur 7 jours : ${Kcal.kr(k)}.", "Estimated burn over 7 days: ${Kcal.kr(k)}.")
        val MU = Recovery.muscles(log, days)
        val tired = Recovery.MUS.filter { MU.R[it]!! < 60 }; val mid = Recovery.MUS.filter { MU.R[it]!! in 60..89 }
        out += if (tired.isEmpty() && mid.isEmpty()) t("Tous les muscles sont prêts.", "All muscles are ready.") else
            (if (tired.isNotEmpty()) t("Encore fatigués : ${tired.joinToString(", ") { mus(it) }}. ", "Still tired: ${tired.joinToString(", ") { mus(it) }}. ") else "") + (if (mid.isNotEmpty()) t("En récupération : ${mid.joinToString(", ") { mus(it) }}.", "Recovering: ${mid.joinToString(", ") { mus(it) }}.") else "")
        val doneS = cur.map { it.s }.toSet()
        val left = Prog.sess(st.c).keys.filter { it !in doneS }
        if (left.isNotEmpty() && L.isNotEmpty()) {
            val best = left.maxBy { Recovery.sessScore(st.c, it, MU.R) }
            // muscles de la séance, comme sur la carte Séance, sans la lettre (revue du 12 décembre 2026, C8)
            val titre = Recup.titre(Prog.orderEx(st.c, best, st.w, st))
            out += t("Prochaine séance conseillée : $titre (muscles les plus reposés).", "Suggested next workout: $titre (most rested muscles).")
        }
        // « Semaine complète » au nombre de séances prévues par semaine, pas à 4 d'office (D6)
        val title = when { cur.size >= per -> t("Semaine complète, bravo", "Full week, well done"); cur.size >= 2 -> t("Bonne semaine en cours", "Good week so far")
            cur.isEmpty() -> t("Nouvelle semaine", "New week"); else -> t("C'est parti", "Off to a good start") }
        return B(title, out)
    }
}

@Composable
fun BilanPanel() {
    val log by Store.log.collectAsState(); val days by Store.days.collectAsState(); val st by Store.st.collectAsState(); val remote by Store.bilan.collectAsState()
    val auto = remember(log, days, st) { Bilan.auto(log, days, st) }
    val fold = rememberFold("bilan")
    Panel {
        FoldHead(t("Bilan de la semaine", "Week summary"), t("Semaine du ", "Week of ") + LocalDate.now().with(java.time.DayOfWeek.MONDAY).format(DateTimeFormatter.ofPattern("d MMMM", fr.pgragnic.force.L.loc)), fold)
        if (!fold.value) return@Panel
        val r = remote
        val rDate = r?.get("date")?.jsonPrimitive?.contentOrNull
        val fresh = rDate != null && runCatching { LocalDate.parse(rDate) >= LocalDate.now().minusDays(8) }.getOrDefault(false)
        if (r != null && fresh) {
            Text(t("Bilan de Claude · ", "Claude's review · ") + LocalDate.parse(rDate).format(DateTimeFormatter.ofPattern("EEEE d MMMM", fr.pgragnic.force.L.loc)), color = C.cool, style = Ty.legende, modifier = Modifier.padding(top = 6.dp))
            r["title"]?.jsonPrimitive?.contentOrNull?.let { Text(it, color = C.ink, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp)) }
            (r["text"]?.jsonPrimitive?.contentOrNull ?: "").split(Regex("\n+")).filter { it.isNotBlank() }.forEach { t ->
                val b = Regex("^[-•]\\s*").containsMatchIn(t)
                Text((if (b) "• " else "") + t.replace(Regex("^[-•]\\s*"), ""), color = C.ink, style = Ty.texte, modifier = Modifier.padding(top = 4.dp, start = if (b) 6.dp else 0.dp))
            }
            HorizontalDivider(color = C.line, modifier = Modifier.padding(vertical = 10.dp))
            Text(t("En chiffres", "In numbers"), color = C.muted, style = Ty.legende)
        } else Text(auto.title, color = C.ink, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
        auto.lines.forEach { Text("• $it", color = C.ink, style = Ty.texte, modifier = Modifier.padding(top = 4.dp, start = 6.dp)) }
    }
}

@Composable
fun ProgressPanel(chargeParExercice: Boolean = true) {
    val log by Store.log.collectAsState(); val st by Store.st.collectAsState()
    val L = remember(log) { log.filter { it.ex.isNotEmpty() }.sortedBy { it.d } }
    Panel {
        Text(t("Progression", "Progress"), color = C.ink, fontWeight = FontWeight.Medium, style = Ty.texte)
        Text(t("Poids du jour (kg)", "Body weight (kg)"), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 10.dp))
        LineChart(L.filter { it.bw != null }.map { Pt(it.d, it.bw!!) }, t("Note ton poids à la fin d'au moins deux séances pour voir la courbe.", "Log your weight at the end of at least two workouts to see the chart."), etendue = 2.0)

        // Progrès → Charges : la charge par exercice est dans le tableau de bord, seuls le poids et le volume restent ici
        if (chargeParExercice) {
        val ids = remember(L) { val a = ArrayList<String>(); L.forEach { e -> e.ex.forEach { x -> if (x.kg > 0 && x.unit != "s" && !Charges.bande(x.id) && x.id !in a) a += x.id } }; a }
        var cur by remember(ids) { mutableStateOf(if ("squat" in ids) "squat" else ids.firstOrNull()) }
        Text(t("Charge par haltère (kg)", "Load per dumbbell (kg)"), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 14.dp))
        if (ids.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ids.forEach { id ->
                Text(tr(Prog.EX[id]?.n ?: id), color = if (id == cur) C.bg else C.ink, style = Ty.legende, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (id == cur) C.ink else C.bg).clickable { cur = id }.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
        val c = cur
        val lp = if (c == null) emptyList() else L.filter { e -> e.ex.any { it.id == c && it.kg > 0 } }.map { e -> Pt(e.d, e.ex.first { it.id == c }.kg) }.let { p ->
            Prog.computeLoads(log, st); val now = Prog.loads[c]?.get(0)
            if (now != null && p.isNotEmpty()) p + Pt(System.currentTimeMillis(), now) else p
        }
        LineChart(lp, t("La courbe apparaîtra après deux séances avec cet exercice.", "The chart will appear after two workouts with this exercise."), step = true)
        }

        Text(t("Volume par semaine (kg soulevés · nombre de séances)", "Weekly volume (kg lifted · number of workouts)"), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 14.dp))
        val m0 = monday(System.currentTimeMillis()); val wk = 7 * 864e5.toLong()
        // semaines d'avant la première séance retirées (Philippe, 11 décembre 2026 13 h 39)
        val bars = (7 downTo 0).map { i ->
            val m = m0 - i * wk; val es = L.filter { it.d >= m && it.d < m + wk }
            val cal = Calendar.getInstance().apply { timeInMillis = m }
            Bar("${cal.get(Calendar.DAY_OF_MONTH)}/${cal.get(Calendar.MONTH) + 1}", es.sumOf { volOf(it) }.roundToInt().toDouble(), if (es.isNotEmpty()) t("${es.size} s.", "${es.size} w.") else "")
        }.let { b -> val i = b.indexOfFirst { it.n.isNotEmpty() }; if (i > 0) b.drop(i) else b }
        BarChart(bars, t("Le volume apparaîtra après ta première séance.", "The volume will appear after your first workout."))

        // séries par semaine et par muscle, ajoutées sous le volume (Philippe, 19 décembre 2026 8 h 50 : « Ajouter en dessous »)
        Text(t("Séries par semaine (séries de travail · nombre de séances)", "Sets per week (working sets · number of workouts)"), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 14.dp))
        val sb = (7 downTo 0).map { i ->
            val m = m0 - i * wk; val es = L.filter { it.d >= m && it.d < m + wk }
            val cal = Calendar.getInstance().apply { timeInMillis = m }
            Bar("${cal.get(Calendar.DAY_OF_MONTH)}/${cal.get(Calendar.MONTH) + 1}", es.sumOf { seriesOf(it) }.toDouble(), if (es.isNotEmpty()) t("${es.size} s.", "${es.size} w.") else "")
        }.let { b -> val i = b.indexOfFirst { it.n.isNotEmpty() }; if (i > 0) b.drop(i) else b }
        BarChart(sb, t("Les séries apparaîtront après ta première séance.", "Sets will appear after your first workout."))

        Text(t("Séries par muscle, cette semaine (objectif ${Balance.VOLUME_MUSCLE.toInt()})", "Sets per muscle this week (goal ${Balance.VOLUME_MUSCLE.toInt()})"), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 14.dp))
        val sem = L.filter { it.d >= m0 }
        Balance.GRANDS.forEach { mu ->
            // vert dès que le chiffre affiché (arrondi à la demi-série) atteint l'objectif : plus de « 10 / 10 » en bleu
            // (Philippe, 19 décembre 2026 9 h 55 : « Oui »)
            val v = seriesMuscle(sem, mu); val arr = Math.round(v * 2) / 2.0; val ok = arr >= Balance.VOLUME_MUSCLE - 1e-6
            val txt = arr.let { if (it % 1.0 == 0.0) "${it.toInt()}" else Prog.fk(it) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                Text(mus(mu), color = C.ink, fontSize = 13.sp, modifier = Modifier.width(96.dp))
                Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(C.line)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((v / Balance.VOLUME_MUSCLE).toFloat().coerceIn(0f, 1f)).clip(RoundedCornerShape(5.dp)).background(if (ok) C.effort else C.brand))
                }
                Text("$txt / ${Balance.VOLUME_MUSCLE.toInt()}", color = if (ok) C.effort else C.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 10.dp).width(56.dp))
            }
        }
    }
}
