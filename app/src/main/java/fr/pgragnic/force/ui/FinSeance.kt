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
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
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
    // bloc d'une séance en 3 fois (Blocs)
    val bplan = remember { ctx0?.let { Blocs.plan(it, ses.c, ses.w, ses.s) } }
    // même confirmation que dans le lecteur (revue du 12 décembre 2026, B6 : la séance s'effaçait d'un seul toucher, juste sous « Enregistrer »)
    if (quitter) AlertDialog(onDismissRequest = { quitter = false }, containerColor = C.surface,
        title = { Text(t("Quitter la séance ?", "Quit the workout?"), color = C.ink, fontWeight = FontWeight.Bold) },
        text = { Text(t("Sans enregistrement, la séance en cours est perdue.", "Unless you save it, the workout in progress is lost."), color = C.muted) },
        confirmButton = { TextButton(onClick = { quitter = false; onDone() }) { Text(t("Quitter", "Quit"), color = C.ink) } },
        dismissButton = { TextButton(onClick = { quitter = false }) { Text(t("Annuler", "Cancel"), color = C.muted) } })
    // badges gagnés par cette séance : carte sobre après « Enregistrer la séance » (Philippe, 12 décembre 2026 : « Fin de séance (Recommandé) », « Sobre (Recommandé) »)
    // après l'enregistrement : résumé (hausses réellement calculées), puis la carte de badge s'il y en a, puis « Continuer »
    // (Philippe, 13 décembre 2026 6 h 16 : « Oui » ; sans badge, le résumé s'affiche quand même)
    var fini by remember { mutableStateOf<Pair<Int, List<Badges.Badge>>?>(null) }
    fini?.let { (h, nb) -> NouveauxBadges(nb, onDone) { Resume(ses, rows, st, h) }; return }
    Column(Modifier.fillMaxSize().background(C.bg).verticalScroll(rememberScrollState()).padding(16.dp)) {
        Eyebrow(if (bplan != null && bplan.total > 1) t("Bloc ${bplan.no}/${bplan.total} ", "Block ${bplan.no}/${bplan.total} ") + (if (ses.partial) t("interrompu", "stopped early") else t("terminé", "complete"))
            else if (ses.partial) t("Séance interrompue", "Workout stopped early") else t("Séance terminée", "Workout complete"))
        H1(if (ses.partial) t("Ce qui a été fait", "What you did") else "Bravo !")
        Resume(ses, rows, st)
        Text("Chaque série telle que notée pendant les pauses : répétitions et réserve (R, touche pour changer). Corrige si besoin.", color = C.muted, modifier = Modifier.padding(vertical = 8.dp))
        SetsEditor(rows)
        if (rows.isEmpty()) Text(t("Aucune série faite : rien à enregistrer.", "No set done: nothing to save."), color = C.muted, modifier = Modifier.padding(vertical = 8.dp))
        OutlinedTextField(bw, { bw = it }, label = { Text("Poids du jour (facultatif, kg)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
        if (rows.isNotEmpty()) Button(onClick = {
            // séance en 3 fois : chaque exercice garde l'heure de son bloc pour la récupération (Blocs)
            val maintenant = System.currentTimeMillis()
            val ex = recsOf(rows).let { l -> if (bplan != null) l.map { x -> x.copy(t = maintenant) } else l }; val b = bw.replace(',', '.').toDoubleOrNull()
            // dépense du temps réellement passé (séance interrompue ou étapes passées : B7)
            val e = Entry(d = maintenant, c = ses.c, w = ses.w, s = ses.s, f = overall(ex), rest = st.rest, ex = ex, bw = b, kcal = Prog.kcalOf(ses.secs, b ?: 80.0).takeIf { it > 0 }, dur = ses.runSec.toInt().takeIf { it >= 120 })
            val per = Badges.SEUIL
            val avant = runCatching { Badges.calcul(Store.log.value, per, e.d).gagnes }.getOrNull()
            val orig = ses.suiteOf?.let { d -> Store.log.value.firstOrNull { it.d == d } }
            // exercices restants d'une séance interrompue : « Terminer la séance » plus tard dans la journée (Suite) ; séance allée jusqu'au bout,
            // même avec des exercices passés avec « Suivant » : pas de suite (Philippe, 12 décembre 2026 : « 4. Non »)
            val reste = if (ses.done) emptyList() else Suite.reste(ses.P.filter { p -> p.k == "work" }.mapNotNull { p -> p.ex }, ex.map { x -> x.id })
            // séance en 3 fois : blocs restants gardés jusqu'à minuit, rappel 4 heures après ce bloc (Blocs)
            fun suite(c: android.content.Context, en: Entry) {
                if (bplan == null) { Suite.save(c, en, reste); return }
                val nx = Blocs.suivants(bplan, ex.map { x -> x.id })
                Suite.saveBlocs(c, en, nx, bplan.faits + 1, e.d); Blocs.clear(c)
                if (nx.isNotEmpty()) Blocs.rappel(c, e.d, bplan.faits + 1)
            }
            if (orig != null) { val m = Suite.merge(orig, ex, e.dur, e.kcal); Store.update(m); ctx0?.let { suite(it, m) } }
            else {
                Store.add(e)
                ctx0?.let { suite(it, e) }
            }
            // prochaine séance : celle qui ménage le mieux les muscles qui viennent de travailler ; la semaine avance au calendrier (Store.rollWeek)
            val nx = Prog.nextSess(Store.st.value, Store.log.value, Store.days.value)
            Store.setSettings { it.s = nx }
            // badges gagnés grâce à cette séance et jamais annoncés (les séances passées ne sont pas célébrées en rafale)
            val nb = runCatching { if (avant == null || ctx0 == null) emptyList() else Badges.annoncer(ctx0, avant, Badges.calcul(Store.log.value, per, e.d).gagnes) }.getOrDefault(emptyList())
            // hausses réellement prévues par la progression pour cette séance (ligne « Prochaine fois » de l'Historique)
            val cle = orig?.d ?: e.d
            val h = runCatching { Prog.computeLoads(Store.log.value, Store.st.value); Prog.ups[cle]?.count { it.startsWith("↑") } ?: 0 }.getOrDefault(0)
            fini = h to nb
        }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp)) { Text("Enregistrer la séance", fontWeight = FontWeight.Medium, fontSize = 16.sp) }
        Spacer(Modifier.height(40.dp))
        TextButton(onClick = { quitter = true }, modifier = Modifier.fillMaxWidth()) { Text(t("Quitter sans enregistrer", "Quit without saving"), color = C.muted) }
    }
}

/** Après l'enregistrement de la séance : résumé ([resume]), puis carte « Nouveau badge » sobre s'il y en a, dans le style de l'appli. */
@Composable
fun NouveauxBadges(bs: List<Badges.Badge>, onDone: () -> Unit, resume: (@Composable () -> Unit)? = null) {
    androidx.activity.compose.BackHandler { onDone() }
    Column(Modifier.fillMaxSize().background(C.bg).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Eyebrow(t("Séance enregistrée", "Workout saved"))
        resume?.let { H1("Bravo !"); it() }
        val calme = sansAnimations()
        bs.forEachIndexed { i, b ->
            // petite animation sobre : apparition et légère mise à l'échelle, l'une après l'autre ; aucune si « Supprimer les animations »
            // (Philippe, 13 décembre 2026 5 h 56 : « 7. Ok »)
            val a = remember { androidx.compose.animation.core.Animatable(if (calme) 1f else 0f) }
            LaunchedEffect(Unit) { if (!calme) { kotlinx.coroutines.delay(120L + 90L * i); a.animateTo(1f, androidx.compose.animation.core.tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing)) } }
            Panel(Modifier.graphicsLayer { alpha = a.value; val k = 0.92f + 0.08f * a.value; scaleX = k; scaleY = k }) {
                Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = C.brand, modifier = Modifier.size(28.dp))
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(t("Nouveau badge : ", "New badge: ") + Badges.nom(b), color = C.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (bs.isNotEmpty()) Text(t("Tes badges sont dans Progrès → Badges.", "Your badges are in Progress → Badges."), color = C.muted, fontSize = 13.sp)
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp)) { Text(t("Continuer", "Continue"), fontWeight = FontWeight.Medium, fontSize = 16.sp) }
    }
}

/** « Supprimer les animations » (Accessibilité) ou animations désactivées dans les options pour les développeurs. */
@Composable
private fun sansAnimations(): Boolean {
    val ctx = LocalContext.current
    return remember { runCatching { android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false) }
}

/** Séance telle qu'elle serait enregistrée (même calcul que « Enregistrer la séance », sans poids du jour) : pour le résumé seulement. */
private fun brouillon(ses: Session, rows: List<EdRow>, st: Settings): Entry {
    val ex = recsOf(rows)
    val e = Entry(d = System.currentTimeMillis(), c = ses.c, w = ses.w, s = ses.s, f = overall(ex), rest = st.rest, ex = ex, dur = ses.runSec.toInt().takeIf { it >= 120 })
    val orig = ses.suiteOf?.let { d -> Store.log.value.firstOrNull { it.d == d } }
    return if (orig != null) Suite.merge(orig, ex, e.dur, null) else e
}

/** Hausses de charge (ou d'une répétition, isolation) que la progression prévoit si la séance est enregistrée telle quelle :
 *  calcul habituel des charges sur l'historique plus cette séance, puis recalcul sur l'historique réel (rien n'est changé). */
private fun haussesPrevues(e: Entry, st: Settings): Int {
    val log = Store.log.value
    return try {
        Prog.computeLoads(log.filter { it.d != e.d } + e, st)
        Prog.ups[e.d]?.count { it.startsWith("↑") } ?: 0
    } catch (x: Exception) { 0 } finally { runCatching { Prog.computeLoads(log, st) } }
}

/** Résumé visuel en haut de la fin de séance (Philippe, 13 décembre 2026 5 h 56 : « 7. Ok ») : durée, volume soulevé, séries faites,
 *  hausses de charge prévues pour la prochaine fois. */
@Composable
private fun Resume(ses: Session, rows: List<EdRow>, st: Settings, apres: Int? = null) {
    // recalculé quand une série, une réserve ou un ressenti change
    val cle = rows.joinToString("|") { r -> r.id + r.sets.joinToString(",") { "${it.r}/${it.res}" } + r.f.value }
    val e = remember(cle) { brouillon(ses, rows, st) }
    val vol = remember(cle) { volOf(Entry(d = e.d, w = e.w, s = e.s, ex = recsOf(rows))) }
    // après l'enregistrement : hausses réellement calculées ; avant : prévues si la séance est enregistrée telle quelle
    val hausses = apres ?: remember(cle) { if (rows.isEmpty()) 0 else haussesPrevues(e, st) }
    val series = rows.sumOf { it.sets.size }
    val total = ses.P.count { it.k == "work" }
    val prevues = total.takeIf { series < it }
    val kg = java.text.NumberFormat.getIntegerInstance(L.loc).format(Math.round(vol))
    val min = (ses.runSec / 60).toInt().coerceAtLeast(1)
    data class Tuile(val icon: androidx.compose.ui.graphics.vector.ImageVector, val cap: String, val big: String, val unit: String, val dit: String)
    val tuiles = buildList {
        add(Tuile(Icons.Filled.Timer, t("Durée", "Time"), if (min >= 60) "${min / 60} h ${(min % 60).toString().padStart(2, '0')}" else "$min", if (min >= 60) "" else " min",
            t("Durée : $min minutes", "Time: $min minutes")))
        add(Tuile(Icons.Filled.CheckCircle, t("Séries", "Sets"), "$series", prevues?.let { " / $it" } ?: "",
            t("$series séries faites", "$series sets done") + (prevues?.let { t(" sur $it", " of $it") } ?: "")))
        if (vol > 0) add(Tuile(Icons.Filled.FitnessCenter, t("Volume", "Volume"), kg, " kg",
            t("Volume soulevé : ${Math.round(vol)} kilos", "Volume lifted: ${Math.round(vol)} kilograms")))
        if (hausses > 0) add(Tuile(Icons.AutoMirrored.Filled.TrendingUp, t("Hausses", "Increases"), "$hausses", "",
            t("$hausses hausse${if (hausses > 1) "s" else ""} de charge prévue${if (hausses > 1) "s" else ""} pour la prochaine fois", "$hausses load increase${if (hausses > 1) "s" else ""} planned for next time")))
    }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tuiles.chunked(2).forEach { ligne ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ligne.forEach { x ->
                    Column(Modifier.weight(1f).fillMaxHeight().glam().clearAndSetSemantics { contentDescription = x.dit }.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(x.icon, contentDescription = null, tint = C.brand, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp)); Cap(x.cap)
                        }
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
                            Text(x.big, color = C.ink, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
                            if (x.unit.isNotEmpty()) Text(x.unit, color = C.muted, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 4.dp))
                        }
                    }
                }
                if (ligne.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (hausses > 0 && apres == null) Text(t("Hausses prévues pour la prochaine fois si tu enregistres la séance telle quelle.", "Increases planned for next time if you save the workout as it is."), color = C.muted, fontSize = 12.sp)
    }
}
