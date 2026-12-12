package fr.pgragnic.force.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.*

// Suivi et Progrès (séparé de Screens.kt le 3 décembre 2026, Philippe : « 4. Ok pour découpage »)
// ---------------- Suivi ----------------
@Composable
fun SuiviScreen(inProgres: Boolean = false) {
    val log by Store.log.collectAsState()
    var open by remember { mutableStateOf<Long?>(null) }
    var edit by remember { mutableStateOf<Long?>(null) }
    var arm by remember { mutableStateOf<Long?>(null) }
    val histOpen = rememberFold("historique")
    val df = remember(fr.pgragnic.force.L.en) { SimpleDateFormat("EEE d MMM", fr.pgragnic.force.L.loc) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            if (!inProgres) H1(t("Suivi", "History"))
            val wk = log.count { it.d > System.currentTimeMillis() - 7 * 86400000L }
            Text(t("${log.size} séances au total · $wk ces 7 derniers jours", "${log.size} sessions in total · $wk in the last 7 days"), color = C.muted, modifier = Modifier.padding(bottom = 6.dp))
        }
        item { BilanPanel() }
        // « Le mot du coach » retiré : bilan automatique chaque lundi, dans l'onglet Coach (Philippe, 3 décembre 2026 20 h 36 : « Et on supprime le mot du coach de progrès - semaine »)
        item { BalancePanel() }
        if (!inProgres) item { ProgressPanel() }
        item { Box(Modifier.padding(top = 8.dp)) { Panel { FoldHead(t("Historique", "History"), t("${log.size} séances", "${log.size} workouts"), histOpen) } } }
        if (histOpen.value) items(log.sortedByDescending { it.d }, key = { it.d }) { e ->
            Panel {
                Row(Modifier.fillMaxWidth().clickable { open = if (open == e.d) null else e.d; edit = null }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(if (e.w < Prog.LEGACY) t("C${e.c} · S${e.w + 1} · Séance ${e.s} · ${e.f}", "C${e.c} · W${e.w + 1} · Workout ${e.s} · ${tr(e.f ?: "")}") else Prog.titreSeance(Prog.rang(e, log)), color = C.ink, fontWeight = FontWeight.Bold)
                        // date et durée sur une ligne à part, ressenti en clair (Philippe, 11 décembre 2026 11 h 20 : « Ok » à la mise en page)
                        Text(df.format(Date(e.d)) + (e.dur?.let { " · ${(it + 30) / 60} min" } ?: ""), color = C.muted, fontSize = 13.sp)
                        // muscles travaillés (Philippe, 5 décembre 2026 10 h 44 : « Dans l'historique, il faudrait montrer les muscles travaillés »)
                        val mw = remember(e.d, e.ex.size) { Recup.muscles(e.ex.map { it.id }) }
                        if (mw.isNotEmpty()) Text(mw.mapIndexed { i, m -> if (i == 0) m else m.lowercase() }.joinToString(", "), color = C.ink, fontSize = 13.sp)
                        // même contenu que la carte Séance (Philippe, 5 décembre 2026 10 h 44 : « Que ce soit cohérent avec ça en termes de contenu » ;
                        // 12 h 10 : « A pour l'historique » : objectif et niveau actuels sur toutes les séances)
                        if (e.w >= Prog.LEGACY) Text(Prog.weekLabel(e.w) + (e.f?.let { t(" · Ressenti : ${it.lowercase()}", " · Felt: ${tr(it).lowercase()}") } ?: ""), color = C.muted, fontSize = 12.sp)
                        // changement de charge décidé après cette séance (Philippe, 14 novembre 22 h 31 : « Pour C1 S2 séance 2 on voit indiqué Développé militaire debout » → « Oui » à « Prochaine fois : … »)
                        Prog.ups[e.d]?.forEach { u -> Text(t("Prochaine fois : ", "Next time: ") + u.drop(1), color = if (u.startsWith("↓")) C.warm else if (u.startsWith("=")) C.muted else C.effort, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                    }
                }
                if (open == e.d) {
                    if (edit == e.d) {
                        val rows = remember(e.d) { e.ex.map { x -> val ss = mutableStateListOf<SetRec>().apply { addAll(if (x.sets.isNotEmpty()) x.sets else List(Prog.W(e.w).s) { SetRec(x.done) }) }; EdRow(x.id, x.n, x.target, x.unit, x.kg, ss, mutableStateOf(x.f)) } }
                        SetsEditor(rows)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { val ex = recsOf(rows); Store.update(e.copy(ex = ex, f = overall(ex))); edit = null }) { Text(t("Enregistrer", "Save")) }
                            OutlinedButton(onClick = { edit = null }) { Text(t("Annuler", "Cancel")) }
                        }
                    } else {
                        e.ex.forEach { x ->
                            // nom seul, charge et objectif dessous, réserve en clair, séries à droite (plus de « R1 » ni de « / 12 »)
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(tr(x.n), color = C.ink, fontSize = 13.sp)
                                    val u = if (x.unit == "s") " s" else t(" répétitions", " reps")
                                    Text(listOfNotNull(if (x.kg > 0) Prog.loadTxt(x.id, x.kg) else null, t("objectif ${x.target}$u", "target ${x.target}$u")).joinToString(" · "), color = C.muted, fontSize = 12.sp)
                                    resTxt(x.sets)?.let { Text(it, color = C.muted, fontSize = 12.sp) }
                                }
                                Text(if (x.sets.isNotEmpty()) x.sets.joinToString(" · ") { "${it.r}" } else t("série la plus dure : ${x.done}", "hardest set: ${x.done}"), color = C.ink, fontSize = 13.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            if (e.ex.isNotEmpty()) OutlinedButton(onClick = { edit = e.d }) { Text(t("Modifier", "Edit")) }
                            val armed = arm == e.d
                            Button(onClick = { if (armed) { Store.delete(e); arm = null } else arm = e.d },
                                colors = ButtonDefaults.buttonColors(containerColor = if (armed) C.danger else C.surface, contentColor = if (armed) Color.White else C.danger)) {
                                Text(if (armed) t("Confirmer la suppression", "Confirm deletion") else t("Supprimer", "Delete"))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Répétitions en réserve notées : « en réserve : 1 · 2 · 1 · 0 », ou « en réserve : 1 à la série 1 » si seulement certaines séries. */
fun resTxt(sets: List<SetRec>): String? {
    val n = sets.count { it.res != null }; if (n == 0) return null
    fun v(r: Int) = if (r >= 3) "3+" else "$r"
    return if (n == sets.size) t("en réserve : ", "in reserve: ") + sets.joinToString(" · ") { v(it.res!!) }
        else t("en réserve : ", "in reserve: ") + sets.mapIndexedNotNull { i, s -> s.res?.let { t("${v(it)} à la série ${i + 1}", "${v(it)} on set ${i + 1}") } }.joinToString(", ")
}

// ---------------- Progrès ----------------
// Suivi et Activité réunis (maquette « ④ Progrès » validée par Philippe : « Ok pour ces écrans ! »)
@Composable
fun ProgresScreen() {
    var sub by rememberSaveable { mutableIntStateOf(Demo.sub?.toIntOrNull() ?: 0) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { H1(t("Progrès", "Progress"), Modifier.weight(1f)); HelpButton("progres") }
            // ordre demandé par Philippe : « Je veux les onglets dans l'ordre activité, courbe, semaine »
            // « Courbes » remplacé par le tableau de bord des charges (Philippe, 4 décembre 2026 0 h 42 : « Le tableau de bord le remplace »)
            // onglet Badges ajouté en dernier (Philippe, 12 décembre 2026 : « Onglet Badges dans Progrès »)
            Seg(listOf(t("Activité", "Activity"), t("Charges", "Loads"), t("Semaine", "Week"), t("Badges", "Badges")).mapIndexed { i, l -> l to (sub == i) }, Modifier.fillMaxWidth()) { sub = it }
        }
        Box(Modifier.weight(1f)) {
            when (sub) {
                0 -> ActiviteScreen(inProgres = true)
                1 -> ChargesScreen()
                3 -> BadgesScreen()
                else -> SuiviScreen(inProgres = true)
            }
        }
    }
}

/** Sélecteur segmenté (sous-onglets). */
@Composable
fun Seg3(opts: List<String>, sel: Int, onSel: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(14.dp)).background(C.surface).border(1.dp, C.line, RoundedCornerShape(14.dp)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        opts.forEachIndexed { i, o ->
            val on = i == sel
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(11.dp)).background(if (on) C.line else Color.Transparent).clickable { onSel(i) }, contentAlignment = Alignment.Center) {
                Text(o, color = if (on) C.ink else C.muted, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}
