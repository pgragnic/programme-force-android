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
    val df = remember { SimpleDateFormat("EEE d MMM", fr.pgragnic.force.L.loc) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            if (!inProgres) H1("Suivi")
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
                        Text(if (e.w < Prog.LEGACY) t("C${e.c} · S${e.w + 1} · Séance ${e.s} · ${e.f}", "C${e.c} · W${e.w + 1} · Workout ${e.s} · ${tr(e.f ?: "")}") else Prog.titreSeance(Prog.rang(e, log)) + " · " + tr(e.f ?: ""), color = C.ink, fontWeight = FontWeight.Bold)
                        // muscles travaillés (Philippe, 5 décembre 2026 10 h 44 : « Dans l'historique, il faudrait montrer les muscles travaillés »)
                        val mw = remember(e.d, e.ex.size) { Recup.muscles(e.ex.map { it.id }) }
                        if (mw.isNotEmpty()) Text(mw.mapIndexed { i, m -> if (i == 0) m else m.lowercase() }.joinToString(", "), color = C.ink, fontSize = 13.sp)
                        // même contenu que la carte Séance (Philippe, 5 décembre 2026 10 h 44 : « Que ce soit cohérent avec ça en termes de contenu » ;
                        // 12 h 10 : « A pour l'historique » : objectif et niveau actuels sur toutes les séances)
                        if (e.w >= Prog.LEGACY) Text(Prog.weekLabel(e.w), color = C.muted, fontSize = 12.sp)
                        // changement de charge décidé après cette séance (Philippe, 14 novembre 22 h 31 : « Pour C1 S2 séance 2 on voit indiqué Développé militaire debout » → « Oui » à « Prochaine fois : … »)
                        Prog.ups[e.d]?.forEach { u -> Text(t("Prochaine fois : ", "Next time: ") + u.drop(1), color = if (u.startsWith("↓")) C.warm else C.effort, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
                    }
                    Text(df.format(Date(e.d)) + (e.dur?.let { " · ${(it + 30) / 60} min" } ?: ""), color = C.muted, fontSize = 13.sp)
                }
                if (open == e.d) {
                    if (edit == e.d) {
                        val rows = remember(e.d) { e.ex.map { x -> val ss = mutableStateListOf<SetRec>().apply { addAll(if (x.sets.isNotEmpty()) x.sets else List(Prog.W(e.w).s) { SetRec(x.done) }) }; EdRow(x.id, x.n, x.target, x.unit, x.kg, ss, mutableStateOf(x.f)) } }
                        SetsEditor(rows)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { val ex = recsOf(rows); Store.update(e.copy(ex = ex, f = overall(ex))); edit = null }) { Text("Enregistrer") }
                            OutlinedButton(onClick = { edit = null }) { Text("Annuler") }
                        }
                    } else {
                        e.ex.forEach { x ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                Text(x.n + if (x.kg > 0) " · " + Prog.loadTxt(x.id, x.kg) else "", color = C.ink, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                Text((if (x.sets.isNotEmpty()) x.sets.joinToString(" · ") { s -> "${s.r}" + (s.res?.let { " R" + if (it >= 3) "3+" else "$it" } ?: "") } else t("pire série ${x.done}", "worst set ${x.done}")) + " / ${x.target}", color = C.muted, fontSize = 13.sp)
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                            if (e.ex.isNotEmpty()) OutlinedButton(onClick = { edit = e.d }) { Text("Modifier") }
                            val armed = arm == e.d
                            Button(onClick = { if (armed) { Store.delete(e); arm = null } else arm = e.d },
                                colors = ButtonDefaults.buttonColors(containerColor = if (armed) C.danger else C.surface, contentColor = if (armed) Color.White else C.danger)) {
                                Text(if (armed) "Confirmer la suppression" else "Supprimer")
                            }
                        }
                    }
                }
            }
        }
    }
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
            Seg(listOf(t("Activité", "Activity"), t("Charges", "Loads"), t("Semaine", "Week")).mapIndexed { i, l -> l to (sub == i) }, Modifier.fillMaxWidth()) { sub = it }
        }
        Box(Modifier.weight(1f)) {
            when (sub) {
                0 -> ActiviteScreen(inProgres = true)
                1 -> ChargesScreen()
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
