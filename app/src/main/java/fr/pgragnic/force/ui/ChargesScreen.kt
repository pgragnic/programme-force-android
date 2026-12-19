package fr.pgragnic.force.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.*
import kotlin.math.roundToInt

/** Progrès → Charges : tableau de bord des montées en charge (voir Charges.kt). Le poids du jour et le volume par semaine
 *  de l'ancien onglet « Courbes » restent en bas. */
@Composable
fun ChargesScreen(onSeance: () -> Unit = {}) {
    val log by Store.log.collectAsState(); val st by Store.st.collectAsState()
    val now = remember(log) { System.currentTimeMillis() }
    val L = remember(log) { Charges.lignes(log, now) }
    // semaine de décharge : « prochaine fois » montre la charge et les répétitions de la séance allégée (revue du 12 décembre 2026, D4)
    val dl = Prog.isDl(st.w)
    val next = remember(log, st) { Prog.computeLoads(log, st)
        L.associate { l -> l.id to Prog.loads[l.id]?.let { if (dl) Prog.kgOf(l.id, st.w, st) else it[0] }?.let { kg ->
            val reps = if (dl || l.iso != null) runCatching { Prog.work(l.id, st.w).reps }.getOrNull() ?: (if (l.iso != null) Prog.isoReps(l.id) else null) else null
            Prochaine(kg, reps, dl) } } }
    var open by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Esp.l), verticalArrangement = Arrangement.spacedBy(Esp.m)) {
        // état vide accueillant (design du 13 décembre 2026, point 10) ; l'action seulement tant qu'aucune séance n'est faite
        if (L.isEmpty()) EtatVide(Icons.Default.FitnessCenter, t("Pas encore de charges", "No loads yet"),
            t("Le tableau de bord apparaîtra après ta première séance avec des charges : hausses, plateaux et prochaine charge de chaque exercice.",
                "The dashboard will appear after your first workout with weights: increases, plateaus and next load for each exercise."),
            if (log.isEmpty()) t("Voir ma première séance", "See my first workout") else null, onAction = onSeance)
        else {
            // « Progression » tout en haut de l'onglet (Philippe, 13 décembre 2026 10 h 15 : « Mettre la partie progression tout en haut de l'onglet charges »)
            ProgressPanel(chargeParExercice = false)
            Panel {
                Cap(t("4 dernières semaines", "Last 4 weeks"))
                Row(Modifier.fillMaxWidth().padding(top = Esp.s), horizontalArrangement = Arrangement.SpaceBetween) {
                    Tuile(L.count { it.etat == Charges.Etat.HAUSSE }, t("en progression", "progressing"), C.effort)
                    Tuile(L.count { it.etat == Charges.Etat.PLATEAU }, t("en plateau", "plateau"), C.warm)
                    Tuile(L.count { it.etat == Charges.Etat.BAISSE }, t("en baisse", "lower"), C.danger)
                }
                // nombre de hausses à la place des « kg cumulés » (Philippe, 12 décembre 2026 13 h 16 : « Oui »)
                Text(Charges.hausses4Txt(Charges.hausses4(L)),
                    color = C.ink, style = Ty.texte, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = Esp.m))
            }
            Panel {
                Cap(t("Du plus au moins progressé", "Most to least progress"))
                L.forEachIndexed { i, l ->
                    if (i > 0) HorizontalDivider(color = C.line, modifier = Modifier.padding(vertical = Esp.s))
                    LigneCharge(l, next[l.id], open == l.id) { open = if (open == l.id) null else l.id }
                }
            }
        }
    }
}

/** Prochaine séance d'un exercice : charge (kg ou niveau d'élastique), répétitions si utiles, semaine de décharge. */
private class Prochaine(val kg: Double, val reps: Int?, val decharge: Boolean)

@Composable
private fun RowScope.Tuile(n: Int, label: String, col: Color) = Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
    Text("$n", color = col, style = Ty.chiffre, fontWeight = FontWeight.Bold)
    Text(label, color = C.muted, style = Ty.legende)
}

private fun couleur(e: Charges.Etat) = when (e) { Charges.Etat.HAUSSE -> C.effort; Charges.Etat.PLATEAU -> C.warm; Charges.Etat.BAISSE -> C.danger; Charges.Etat.DEPART -> C.muted }

@Composable
private fun LigneCharge(l: Charges.Ligne, next: Prochaine?, ouvert: Boolean, onClick: () -> Unit) {
    val fmt = remember(fr.pgragnic.force.L.en) { DateTimeFormatter.ofPattern("d MMM", if (fr.pgragnic.force.L.en) Locale.ENGLISH else Locale.FRENCH) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr(Prog.EX[l.id]?.n ?: l.id), color = C.ink, style = Ty.texte, fontWeight = FontWeight.SemiBold, maxLines = 1)
                val iso = l.iso
                if (iso != null) {
                    // isolation : « 3,8 kg × 12 → 3,8 kg × 14 · +2 répétitions » ou, si la charge a changé, « … · +1 kg (+26 %) »
                    // « 2 × 8,8 kg, 11 rép. » : le « × » est réservé au nombre d'haltères (Philippe, 19 décembre 2026 10 h 41 : « Ok »)
                    fun rep(n: Int) = t(", $n\u00A0rép.", ", $n\u00A0reps")
                    val fin = Prog.loadTxt(l.id, l.actuelle) + rep(iso.actuelles)
                    val kg = kotlin.math.abs(l.gain) > 1e-6
                    Text(if (!kg && iso.gain == 0) fin else Prog.loadTxt(l.id, l.depart) + rep(iso.depart) + " → $fin · " +
                        (if (kg) (if (l.gain >= 0) "+" else "−") + "${Prog.fk(kotlin.math.abs(l.gain))} kg (${if (l.pct >= 0) "+" else "−"}${kotlin.math.abs(l.pct).roundToInt()} %)"
                        else (if (iso.gain >= 0) "+" else "−") + kotlin.math.abs(iso.gain).let { n -> t("$n répétition${if (n > 1) "s" else ""}", "$n rep${if (n > 1) "s" else ""}") }),
                        color = C.ink, style = Ty.legende)
                } else if (Charges.bande(l.id)) {
                    // élastique : niveaux de résistance, jamais des kg ni un pourcentage (revue du 12 décembre 2026, D5)
                    val n = kotlin.math.abs(l.gain).roundToInt()
                    Text(Prog.loadTxt(l.id, l.depart) + " → " + Prog.loadTxt(l.id, l.actuelle) + if (n == 0) "" else " · " + (if (l.gain >= 0) "+" else "−") +
                        t("$n niveau${if (n > 1) "x" else ""}", "$n level${if (n > 1) "s" else ""}"), color = C.ink, style = Ty.legende)
                } else Text(Prog.loadTxt(l.id, l.depart) + " → " + Prog.loadTxt(l.id, l.actuelle) + " · " + (if (l.gain >= 0) "+" else "−") + "${Prog.fk(kotlin.math.abs(l.gain))} kg (${if (l.pct >= 0) "+" else "−"}${kotlin.math.abs(l.pct).roundToInt()} %)",
                    color = C.ink, style = Ty.legende)
                fun jour(d: Long) = Instant.ofEpochMilli(d).atZone(ZoneId.systemDefault()).toLocalDate().format(fmt)
                val h = l.derniereHausse?.let { jour(it) }
                // en baisse : date et raison de la baisse ; prochaine charge fixée avec le coach : mentionnée
                // (Philippe, 11 décembre 2026 13 h 54 : « Oui »)
                val b = if (l.etat == Charges.Etat.BAISSE) Prog.baisses[l.id] ?: l.pts.zipWithNext().lastOrNull { (a, c) -> c.second < a.second - 1e-6 }?.let { it.second.first to "" } else null
                val debut = when {
                    b != null -> t("Baissée le ${jour(b.first)}", "Lowered on ${jour(b.first)}") + (if (b.second.isNotEmpty()) " : ${b.second}".let { if (fr.pgragnic.force.L.en) it.drop(1) else it } else "")
                    h != null -> t("Dernière hausse : $h", "Last increase: $h")
                    Charges.retourDepart(l) != null -> Charges.retourDepart(l)!!.let { t("Revenu à ta charge de départ le ${jour(it)}", "Back to your starting load on ${jour(it)}") }
                    else -> t("Pas encore de hausse", "No increase yet") }
                Text(debut + (next?.let { val r = it.reps?.let { n -> t(", $n\u00A0rép.", ", $n\u00A0reps") } ?: ""
                        t(" · prochaine fois ${Prog.loadTxt(l.id, it.kg)}$r", " · next time ${Prog.loadTxt(l.id, it.kg)}$r") +
                        (if (it.decharge) t(" (semaine de décharge)", " (deload week)") else "") +
                        if (l.id in Prog.parCoach) t(" (fixé avec le coach)", " (set with the coach)") else "" } ?: ""),
                    color = C.muted, style = Ty.legende)
            }
            Column(horizontalAlignment = Alignment.End) {
                Mini((l.iso?.niveau ?: l.pts.map { it.second }).takeLast(8), couleur(l.etat))
                Text(when (l.etat) { Charges.Etat.HAUSSE -> t("Progression", "Progressing"); Charges.Etat.PLATEAU -> t("Plateau", "Plateau"); Charges.Etat.BAISSE -> t("Baisse", "Lower"); Charges.Etat.DEPART -> if (l.pts.size == 1) t("Première séance", "First workout") else t("Nouveau départ", "Fresh start") },
                    color = couleur(l.etat), style = Ty.legende, fontWeight = FontWeight.Bold)
            }
        }
        if (ouvert) LineChart(l.pts.map { Pt(it.first, it.second) }.let { p -> if (next != null) p + Pt(System.currentTimeMillis(), next.kg) else p },
            t("La courbe apparaîtra après deux séances avec cet exercice.", "The chart will appear after two workouts with this exercise."), step = true)
    }
}

/** Mini-courbe des dernières charges. */
@Composable
private fun Mini(v: List<Double>, col: Color) = Canvas(Modifier.size(width = 72.dp, height = 28.dp)) {
    if (v.size < 2) { drawCircle(col, 3.dp.toPx(), Offset(size.width - 4.dp.toPx(), size.height / 2)); return@Canvas }
    val lo = v.min(); val hi = v.max(); val span = (hi - lo).takeIf { it > 1e-6 } ?: 1.0
    val pad = 3.dp.toPx()
    fun pt(i: Int): Offset { val x = pad + i * (size.width - 2 * pad) / (v.size - 1)
        val y = if (hi - lo < 1e-6) size.height / 2 else size.height - pad - ((v[i] - lo) / span).toFloat() * (size.height - 2 * pad); return Offset(x, y) }
    val p = Path().apply { moveTo(pt(0).x, pt(0).y); for (i in 1 until v.size) lineTo(pt(i).x, pt(i).y) }
    drawPath(p, col, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    drawCircle(col, 3.dp.toPx(), pt(v.size - 1))
}
