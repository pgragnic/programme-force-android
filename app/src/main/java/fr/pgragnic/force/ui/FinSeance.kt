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
import androidx.compose.ui.semantics.semantics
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

// Fin de séance : saisie des séries (séparé de Screens.kt le 3 décembre 2026, Philippe : « 4. Ok pour découpage »)
// ---------------- Fin de séance ----------------
class EdRow(val id: String, val n: String, val target: Int, val unit: String, val kg: Double, val sets: SnapshotStateList<SetRec>, var f: MutableState<String>)

/** Séries à enregistrer : seulement celles qui ont vraiment tourné (ran), avec ce qui a été noté pendant les pauses, sinon l'objectif
 *  (revue du 12 décembre 2026, B2 : un exercice passé avec « Suivant » était enregistré comme fait, répétitions visées pré-remplies). */
fun setsFaits(n: Int, got: List<SetRec>, ran: (Int) -> Boolean, tgt: Int): List<SetRec> = (1..n).filter(ran).map { got.getOrNull(it - 1) ?: SetRec(tgt, null) }

fun rowsFor(ses: Session, st: Settings): List<EdRow> {
    if (ses.partial) ses.leave()   // série en cours au moment d'arrêter : comptée si elle a assez tourné
    val ids = ses.P.filter { it.k == "work" && it.set == 1 }.mapNotNull { it.ex }
    return ids.mapNotNull { id ->
        val wk = Prog.work(id, ses.w); val time = Prog.EX[id]!!.m == "time"; val tgt = if (time) wk.dur.toInt() else wk.reps
        val got = ses.sets[id] ?: mutableListOf()
        val faits = setsFaits(ses.nsetsOf(id), got, { "$id#$it" in ses.ran }, tgt).ifEmpty { return@mapNotNull null }
        val sets = mutableStateListOf<SetRec>().apply { addAll(faits) }
        EdRow(id, Prog.EX[id]!!.n, tgt, if (time) "s" else "reps", if (Prog.hasDb(id)) Prog.kgOf(id, ses.w, st) else 0.0, sets, mutableStateOf(Prog.feelOf(sets, tgt)))
    }
}

@Composable
fun SetsEditor(rows: List<EdRow>) {
    rows.forEach { r ->
        Panel(Modifier.padding(vertical = 4.dp)) {
            Text(r.n, color = C.ink, fontWeight = FontWeight.Bold)
            Text((if (r.kg > 0) Prog.loadTxt(r.id, r.kg) + " · " else "") + t("objectif ${r.target} ${if (r.unit == "s") "s" else "reps"}", "goal ${r.target} ${if (r.unit == "s") "s" else "reps"}"), color = C.muted, fontSize = 12.sp)
            // une ligne par série, boutons de 48 dp (revue du 12 décembre 2026, B13 : « − », « + » et « R » faisaient environ 25 dp)
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                r.sets.forEachIndexed { i, x ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).border(1.dp, C.line, RoundedCornerShape(10.dp)).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Série ${i + 1}", "Set ${i + 1}"), color = C.muted, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
                        Box(Modifier.size(48.dp).clip(CircleShape).clickable { r.sets[i] = x.copy(r = maxOf(0, x.r - 1)); r.f.value = Prog.feelOf(r.sets, r.target) }, contentAlignment = Alignment.Center) { Text("−", color = C.ink, fontSize = 22.sp) }
                        Text("${x.r}", color = C.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.widthIn(min = 32.dp))
                        Box(Modifier.size(48.dp).clip(CircleShape).clickable { r.sets[i] = x.copy(r = x.r + 1); r.f.value = Prog.feelOf(r.sets, r.target) }, contentAlignment = Alignment.Center) { Text("+", color = C.ink, fontSize = 22.sp) }
                        Box(Modifier.padding(start = 6.dp).heightIn(min = 48.dp).widthIn(min = 64.dp).clip(RoundedCornerShape(10.dp))
                            .clickable { val nv = when (x.res) { null -> 0; 0 -> 1; 1 -> 2; 2 -> 3; else -> null }; r.sets[i] = x.copy(res = nv); r.f.value = Prog.feelOf(r.sets, r.target) }, contentAlignment = Alignment.Center) {
                            Text("R " + (x.res?.let { if (it >= 3) "3+" else "$it" } ?: "–"), color = C.muted, fontSize = 14.sp)
                        }
                    }
                }
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Facile", "Juste bien", "Difficile").forEach { v -> Box(Modifier.weight(1f)) { PChip(v, r.f.value == v) { r.f.value = v } } }
            }
        }
    }
}

fun recsOf(rows: List<EdRow>) = rows.map { r -> ExRec(r.id, r.n, r.kg, r.target, r.unit, r.sets.toList(), r.sets.minOf { it.r }, r.f.value) }
fun overall(ex: List<ExRec>): String { val nF = ex.count { it.f == "Facile" }; val nD = ex.count { it.f == "Difficile" }; return if (nD > ex.size / 2.0) "Difficile" else if (nF > ex.size / 2.0) "Facile" else "Juste bien" }

@Composable
fun EndScreen(ses: Session, onDone: () -> Unit) {
    val st = Store.st.value
    val rows = remember { rowsFor(ses, st) }
    var bw by remember { mutableStateOf("") }
    val ctx0: android.content.Context? = androidx.compose.ui.platform.LocalContext.current
    var quitter by remember { mutableStateOf(false) }
    // même confirmation que dans le lecteur (revue du 12 décembre 2026, B6 : la séance s'effaçait d'un seul toucher, juste sous « Enregistrer »)
    if (quitter) AlertDialog(onDismissRequest = { quitter = false }, containerColor = C.surface,
        title = { Text(t("Quitter la séance ?", "Quit the workout?"), color = C.ink, fontWeight = FontWeight.Bold) },
        text = { Text(t("Sans enregistrement, la séance en cours est perdue.", "Unless you save it, the workout in progress is lost."), color = C.muted) },
        confirmButton = { TextButton(onClick = { quitter = false; onDone() }) { Text(t("Quitter", "Quit"), color = C.ink) } },
        dismissButton = { TextButton(onClick = { quitter = false }) { Text(t("Annuler", "Cancel"), color = C.muted) } })
    // badges gagnés par cette séance : carte sobre après « Enregistrer la séance » (Philippe, 12 décembre 2026 : « Fin de séance (Recommandé) », « Sobre (Recommandé) »)
    var nouveaux by remember { mutableStateOf<List<Badges.Badge>>(emptyList()) }
    if (nouveaux.isNotEmpty()) { NouveauxBadges(nouveaux, onDone); return }
    Column(Modifier.fillMaxSize().background(C.bg).verticalScroll(rememberScrollState()).padding(16.dp)) {
        Eyebrow(if (ses.partial) t("Séance interrompue", "Workout stopped early") else t("Séance terminée", "Workout complete"))
        H1(if (ses.partial) t("Ce qui a été fait", "What you did") else "Bravo !")
        Text("Chaque série telle que notée pendant les pauses : répétitions et réserve (R, touche pour changer). Corrige si besoin.", color = C.muted, modifier = Modifier.padding(vertical = 8.dp))
        SetsEditor(rows)
        if (rows.isEmpty()) Text(t("Aucune série faite : rien à enregistrer.", "No set done: nothing to save."), color = C.muted, modifier = Modifier.padding(vertical = 8.dp))
        OutlinedTextField(bw, { bw = it }, label = { Text("Poids du jour (facultatif, kg)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        if (rows.isNotEmpty()) Button(onClick = {
            val ex = recsOf(rows); val b = bw.replace(',', '.').toDoubleOrNull()
            // dépense du temps réellement passé (séance interrompue ou étapes passées : B7)
            val e = Entry(d = System.currentTimeMillis(), c = ses.c, w = ses.w, s = ses.s, f = overall(ex), rest = st.rest, ex = ex, bw = b, kcal = Prog.kcalOf(ses.secs, b ?: 80.0).takeIf { it > 0 }, dur = ses.runSec.toInt().takeIf { it >= 120 })
            val per = GearStore.g.value.perWeek
            val avant = runCatching { Badges.calcul(Store.log.value, per, e.d).gagnes }.getOrNull()
            val orig = ses.suiteOf?.let { d -> Store.log.value.firstOrNull { it.d == d } }
            // exercices restants d'une séance interrompue : « Terminer la séance » plus tard dans la journée (Suite) ; séance allée jusqu'au bout,
            // même avec des exercices passés avec « Suivant » : pas de suite (Philippe, 12 décembre 2026 : « 4. Non »)
            val reste = if (ses.done) emptyList() else Suite.reste(ses.P.filter { p -> p.k == "work" }.mapNotNull { p -> p.ex }, ex.map { x -> x.id })
            if (orig != null) { val m = Suite.merge(orig, ex, e.dur, e.kcal); Store.update(m); ctx0?.let { Suite.save(it, m, reste) } }
            else {
                Store.add(e)
                ctx0?.let { Suite.save(it, e, reste) }
            }
            // prochaine séance : celle qui ménage le mieux les muscles qui viennent de travailler ; la semaine avance au calendrier (Store.rollWeek)
            val nx = Prog.nextSess(Store.st.value, Store.log.value, Store.days.value)
            Store.setSettings { it.s = nx }
            // badges gagnés grâce à cette séance et jamais annoncés (les séances passées ne sont pas célébrées en rafale)
            val nb = runCatching { if (avant == null || ctx0 == null) emptyList() else Badges.annoncer(ctx0, avant, Badges.calcul(Store.log.value, per, e.d).gagnes) }.getOrDefault(emptyList())
            if (nb.isEmpty()) onDone() else nouveaux = nb
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp)) { Text("Enregistrer la séance", fontWeight = FontWeight.Medium, fontSize = 16.sp) }
        Spacer(Modifier.height(40.dp))
        TextButton(onClick = { quitter = true }, modifier = Modifier.fillMaxWidth()) { Text(t("Quitter sans enregistrer", "Quit without saving"), color = C.muted) }
    }
}

/** Carte « Nouveau badge » après l'enregistrement de la séance : sobre, dans le style de l'appli. */
@Composable
fun NouveauxBadges(bs: List<Badges.Badge>, onDone: () -> Unit) {
    androidx.activity.compose.BackHandler { onDone() }
    Column(Modifier.fillMaxSize().background(C.bg).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Eyebrow(t("Séance enregistrée", "Workout saved"))
        bs.forEach { b ->
            Panel {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = C.brand, modifier = Modifier.size(28.dp))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(t("Nouveau badge : ", "New badge: ") + Badges.nom(b), color = C.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Text(t("Tes badges sont dans Progrès → Badges.", "Your badges are in Progress → Badges."), color = C.muted, fontSize = 13.sp)
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp)) { Text(t("Continuer", "Continue"), fontWeight = FontWeight.Medium, fontSize = 16.sp) }
    }
}
