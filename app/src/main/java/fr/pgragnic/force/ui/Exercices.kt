package fr.pgragnic.force.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Réglages → Exercices (Philippe, 17 décembre 2026 9 h 17 : « Est-ce qu'il est possible de voir tous les exercices disponibles dans
 * l'appli ? » ; 9 h 21 : « Une entrée dans réglage et je souhaiterais aussi pouvoir visualiser les futurs exercices avec le matériel que
 * j'ai et avec les futures montées en charge ? » ; à mes questions : « Variantes à venir, Prochaines séances », « Prochaine charge et date,
 * Projection 8 semaines », « Par muscle principal », « Faisables, filtre « Tous » »).
 * Deux vues : tous les exercices rangés par muscle principal (faisables avec le matériel, ou tous avec le matériel qui manque) ;
 * à venir : les séances de ce cycle et du suivant, avec la charge prévue. La fiche de l'exercice montre la progression.
 */
@Composable
fun ExercicesPage() {
    val g by GearStore.g.collectAsState(); val st by Store.st.collectAsState(); Store.log.collectAsState()
    var vue by remember { mutableStateOf(0) }
    var tous by remember { mutableStateOf(false) }
    var sel by remember { mutableStateOf<String?>(null) }
    val names = remember { Prog.raw["EQ"]?.jsonArray?.flatMap { s -> s.jsonArray[1].jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content } }?.toMap() ?: emptyMap() }
    val auProg = remember(g, st.c) { Prog.week(st.c).values.flatten().toSet() }

    Text(t("Tous les exercices de l'appli, et ce qui t'attend. Touche un exercice pour voir sa fiche et sa progression.",
        "Every exercise in the app, and what's coming. Tap an exercise to see its sheet and progression."), color = C.muted, style = Ty.legende)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = vue == 0, onClick = { vue = 0 }, label = { Text(t("Exercices", "Exercises")) })
        FilterChip(selected = vue == 1, onClick = { vue = 1 }, label = { Text(t("À venir", "Coming up")) })
    }
    if (vue == 0) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !tous, onClick = { tous = false }, label = { Text(t("Faisables", "Doable")) })
            FilterChip(selected = tous, onClick = { tous = true }, label = { Text(t("Tous", "All")) })
        }
        val ids = Prog.EX.keys.filter { tous || Prog.ok(it) }
        val prim = ids.groupBy { id -> Prog.MAP[id]?.maxByOrNull { it.value }?.key ?: "" }
        val order = Recovery.MUS + prim.keys.filter { it !in Recovery.MUS }
        Text(t("${ids.size} exercices", "${ids.size} exercises"), color = C.muted, style = Ty.legende)
        order.filter { prim[it]?.isNotEmpty() == true }.forEach { m ->
            Text((if (m.isEmpty()) t("Autres", "Other") else mus(m)).uppercase(), color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
            Panel {
                prim[m]!!.sortedWith(compareBy({ !Prog.ok(it) }, { tr(Prog.EX[it]!!.n) })).forEachIndexed { i, id ->
                    if (i > 0) HorizontalDivider(color = C.line)
                    val e = Prog.EX[id]!!; val ok = Prog.ok(id)
                    val manque = e.eq.filter { q -> q.split("|").none { g.has(it) } }.map { q -> q.split("|").joinToString(t(" ou ", " or ")) { tr(names[it] ?: it) } }
                    val sous = when {
                        ok -> tr(e.l) + if (id in auProg) t(" · au programme", " · in your program") else ""
                        manque.isNotEmpty() -> t("Manque : ", "Missing: ") + manque.joinToString(", ")
                        else -> t("Écarté par une zone ménagée", "Left out by a protected area")
                    }
                    Ligne(tr(e.n), sous, if (ok) C.ink else C.muted) { sel = id }
                }
            }
        }
    } else {
        Text(t("Charge prévue aujourd'hui ; elle monte au fil des séances réussies (fiche de l'exercice : prochaine charge et projection).",
            "Today's planned load; it goes up with successful workouts (exercise sheet: next load and projection)."), color = C.muted, style = Ty.legende)
        listOf(st.c, st.c + 1).forEach { c ->
            Text((if (c == st.c) t("Ce cycle", "This cycle") else t("Cycle suivant", "Next cycle")).uppercase(), color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
            val wk = Prog.week(c, CoachState.eff(g))
            wk.keys.sorted().forEachIndexed { n, s ->
                Panel {
                    Text(t("Séance ${n + 1}", "Workout ${n + 1}"), color = C.ink, fontWeight = FontWeight.Bold)
                    wk[s]!!.forEach { id ->
                        val e = Prog.EX[id] ?: return@forEach; val w = Prog.work(id, st.w)
                        val charge = if (Prog.hasDb(id)) Prog.loadTxt(id, Prog.kgOf(id, st.w, st)) + " · " else ""
                        Ligne(tr(e.n), charge + w.label, C.ink) { sel = id }
                    }
                }
            }
        }
    }
    sel?.let { id -> ExSheet(id, null, emptyList(), swap = false, avenir = true) { sel = null } }
}

@Composable
private fun Ligne(titre: String, sous: String, col: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(titre, color = col, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(sous, color = C.muted, fontSize = 12.sp)
        }
        Icon(Icons.Default.ChevronRight, null, tint = C.muted)
    }
}

/** Partie « Progression » de la fiche d'un exercice ouverte depuis Réglages → Exercices. */
@Composable
fun ProgressionFiche(id: String) {
    val st by Store.st.collectAsState(); val log by Store.log.collectAsState(); val g by GearStore.g.collectAsState()
    val e = Prog.EX[id] ?: return
    Text(t("PROGRESSION", "PROGRESSION"), color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
    when {
        Prog.hasDb(id) -> {
            val pts = remember(id, log, st, g) { Prog.projection(id, log, st) }
            if (pts.isNotEmpty()) {
                val k0 = pts.first().second; val nx = pts.firstOrNull { it.second > k0 + 1e-6 }
                val dfm = remember(fr.pgragnic.force.L.en) { java.text.SimpleDateFormat("d MMM", fr.pgragnic.force.L.loc) }
                Text(t("Charge actuelle : ", "Current load: ") + Prog.loadTxt(id, k0) +
                    (if (id in Prog.ISO_DP) t(", ${Prog.isoReps(id)} répétitions (12 à 15, puis la charge)", ", ${Prog.isoReps(id)} reps (12 to 15, then the load)") else ""),
                    color = C.ink, fontSize = 14.sp)
                Text(if (nx != null) t("Prochaine charge : ${Prog.loadTxt(id, nx.second)}, au plus tôt vers le ${dfm.format(java.util.Date(nx.first))}",
                        "Next load: ${Prog.loadTxt(id, nx.second)}, around ${dfm.format(java.util.Date(nx.first))} at the earliest")
                    else t("Pas de hausse possible dans les 8 semaines : charge la plus lourde de ton matériel atteinte.", "No increase possible within 8 weeks: heaviest load of your equipment reached."),
                    color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                LineChart(pts.map { Pt(it.first, it.second) }, "", step = true, unit = if (e.lt == "band") "" else "kg")
                Text(t("Estimation sur 8 semaines si chaque séance est réussie, hors semaines de décharge.",
                    "8-week estimate if every workout is successful, deload weeks aside."), color = C.muted, style = Ty.legende)
            }
        }
        Prog.bwDp(id) -> {
            val w = Prog.work(id, st.w)
            Text(t("Objectif actuel : ", "Current target: ") + w.label, color = C.ink, fontSize = 14.sp)
            Text(when {
                Prog.bwMax(id) -> t("Au maximum (${Prog.BW_MAX} répétitions, maintien).", "At the maximum (${Prog.BW_MAX} reps, hold).")
                Prog.bwHold(id, st.w) -> t("Prochaine étape : variante plus dure, après deux séances faciles.", "Next step: harder variation, after two easy workouts.")
                w.reps + 2 <= Prog.BW_MAX -> t("Prochaine étape : ${w.reps + 2} répétitions, après deux séances faciles.", "Next step: ${w.reps + 2} reps, after two easy workouts.")
                else -> t("Prochaine étape : maintien de ${Prog.BW_HOLD.toInt()} s, après deux séances faciles.", "Next step: ${Prog.BW_HOLD.toInt()} s hold, after two easy workouts.")
            }, color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        else -> Text(t("Durée et répétitions suivent le schéma de la semaine.", "Duration and reps follow the week's plan."), color = C.muted, fontSize = 13.sp)
    }
    val v = remember(id, g) { Prog.variantes(id) }
    if (v.isNotEmpty()) Text(t("Ensuite : ", "Then: ") + v.joinToString(" → ") { x -> tr(Prog.EX[x]!!.n) + if (Prog.ok(x)) "" else t(" (matériel manquant)", " (missing equipment)") },
        color = C.ink, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.bg).padding(12.dp))
}
