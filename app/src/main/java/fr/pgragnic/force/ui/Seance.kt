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

// Écran Séance et vignettes des exercices (séparé de Screens.kt le 3 décembre 2026, Philippe : « 4. Ok pour découpage »)
// ---------------- Séance ----------------
// Écran centré sur la prochaine séance (maquette « ② Séance » validée par Philippe : « Ok pour ces écrans ! »)
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeanceScreen(onStart: () -> Unit) {
    val st by Store.st.collectAsState(); val log by Store.log.collectAsState()
    Store.ver.collectAsState().value
    val gear by GearStore.g.collectAsState()
    remember(log, gear, st, CoachState.v) { Prog.computeLoads(log, st); 0 }
    val done = remember(log) { log.map { "${it.c}-${it.w}-${it.s}" }.toSet() }
    val S = Prog.sess(st.c); val W = Prog.W(st.w)
    // séance E ou F sélectionnée puis moins de séances par semaine : on revient à une séance existante
    if (st.s !in S) { LaunchedEffect(st.s, gear.perWeek) { Store.setSettings { it.s = Prog.nextSess(Store.st.value, Store.log.value, Store.days.value) } }; return }
    var weeks by remember { mutableStateOf(false) }; var sel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(log) { Store.rollWeek() }
    val av = Adapt.v
    val rv = Store.ver.collectAsState().value
    val order = remember(st.c, st.w, st.s, log, gear, av, rv) { Prog.orderEx(st.c, st.s, st.w, st) }
    val P = remember(st.c, st.w, st.s, st.rest, log, gear, av, rv) { Prog.phases(st.c, st.w, st.s, st.rest, st, log) }
    // ajustements du jour selon la récupération (Recup) : liste affichée dans la carte, « Séance d'origine » pour les annuler
    val rawOrder = remember(st.c, st.w, st.s, log, gear, av, rv) { Recup.without { Prog.orderEx(st.c, st.s, st.w, st) } }
    val baseRaw = remember(st.c, st.w, st.s, log, gear, av, rv) { if (Adapt.on || CoachState.genes.isNotEmpty() || CoachState.noGear != null) Adapt.without { Recup.without { Prog.orderEx(st.c, st.s, st.w, st) } } else rawOrder }
    val recupCh = remember(rawOrder, rv, log) { if (Prog.doneIn(st.c, st.w, st.s)) emptyList() else Recup.plan(st.c, rawOrder.filter { it !in Balance.extraIds || it in Prog.sessEx(st.c, st.s) }) }
    // séance sans aucune décision du coach : ce qui diffère porte le badge « Coach » et sa raison (Philippe, 15 novembre 10 h 26 :
    // « il faut que chaque décision prise par l'IA soit compréhensible par l'utilisateur »)
    val baseOrder = remember(st.c, st.w, st.s, log, gear, av) { if (Adapt.on || CoachState.genes.isNotEmpty() || CoachState.noGear != null) Adapt.without { Prog.orderEx(st.c, st.s, st.w, st) } else order }
    val nSets = P.count { it.k == "work" }
    // muscles pas encore récupérés sollicités par la séance (Philippe : « Et si je souhaite faire une séance par jour ? », choix « 3 » :
    // alerte avant de démarrer, avec une autre séance proposée)
    val days by Store.days.collectAsState()
    val MU = remember(log, days) { Recovery.muscles(log, days) }
    fun tired(ids: List<String>) = Prog.tired(ids, MU.R)
    val (share, sore) = remember(order, MU) { tired(order) }
    // muscles surchargés (au-delà de 0 %) travaillés en principal par cette séance : alerte franche
    val over = remember(order, MU) { order.flatMap { id -> Prog.MAP[id]?.filter { it.value >= .7 }?.keys.orEmpty() }.distinct().filter { MU.over(it) } }
    val rawShare = remember(rawOrder, MU) { tired(rawOrder).first }
    val alt = remember(st.c, st.w, MU, gear) { S.keys.filter { it != st.s && !Prog.doneIn(st.c, st.w, it) }.map { it to tired(Recup.without { Prog.orderEx(st.c, it, st.w, st) }).first }.minByOrNull { it.second }?.takeIf { it.second < rawShare - .2 }?.first }
    var warn by remember { mutableStateOf(false) }
    // séance pas encore faite mais dont les muscles récupèrent : remplacée d'office par celle qui ménage le mieux (sauf « Faire quand même »)
    val cctx0 = LocalContext.current
    val keep = remember(st.s) { cctx0.getSharedPreferences("force", android.content.Context.MODE_PRIVATE).getString("keep_s", null) }
    val doneWk = remember(log, st.c, st.w) { log.filter { it.c == st.c && it.w == st.w }.map { it.s }.toSet() }
    LaunchedEffect(st.s, rawShare, alt) {
        if (st.s !in doneWk && rawShare >= .4 && alt != null && keep != "${java.time.LocalDate.now()}|${st.s}") Store.setSettings { it.s = alt }
    }
    val postponed = remember(st, log, MU) { Prog.postponed(st, log, MU.R) }
    if (warn) AlertDialog(onDismissRequest = { warn = false }, containerColor = C.surface,
        title = { Text(t("Muscles pas encore récupérés", "Muscles not recovered yet"), color = C.ink, fontWeight = FontWeight.Bold) },
        text = { Text((if (over.isNotEmpty()) t("Surchargés : ", "Overloaded: ") + over.joinToString(", ") { mus(it) } + t(". Les retravailler maintenant freine leur récupération ; mieux vaut une autre séance ou du repos. ", ". Working them now slows their recovery; better pick another workout or rest. ") else "") +
            (if (sore.isNotEmpty()) t("Cette séance sollicite surtout ", "This workout mostly works ") + sore.joinToString(", ") { "${tr(it)} (${MU.R[it]} %)" } + ". " else "") +
            (alt?.let { t("La séance $it (${Recup.titre(Prog.orderEx(st.c, it, st.w, st))}) les ménage davantage.", "Workout $it (${Recup.titre(Prog.orderEx(st.c, it, st.w, st))}) is easier on them.") } ?: t("Un jour de repos ou une activité douce leur ferait du bien.", "A rest day or light activity would help them.")),
            color = C.muted) },
        confirmButton = { Column(horizontalAlignment = Alignment.End) {
            alt?.let { a -> TextButton(onClick = { warn = false; Store.setSettings { it.s = a } }) { Text(t("Passer à la séance $a", "Switch to workout $a"), color = C.brand, fontWeight = FontWeight.Bold) } }
            TextButton(onClick = { warn = false; onStart() }) { Text(t("Démarrer quand même", "Start anyway"), color = C.ink) }
            TextButton(onClick = { warn = false }) { Text(t("Annuler", "Cancel"), color = C.muted) }
        } })
    // muscles les plus sollicités par la séance
    val mus = remember(order) { val m = HashMap<String, Double>(); order.forEach { id -> Prog.MAP[id]?.forEach { (k, v) -> m[k] = (m[k] ?: 0.0) + v } }; m.entries.sortedByDescending { it.value }.take(4).map { it.key } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val nWk = remember(log) { val m = Prog.mondayOf(System.currentTimeMillis()); log.count { it.d >= m } }
        var pick by remember { mutableStateOf(false) }
        // style épuré (Philippe, 14 novembre : « Mon sentiment cest que l'application est trop chargée », « Partons sur le bleu vif ») :
        // titre, une carte « Prochaine séance » avec un seul bouton, puis des tuiles à un seul chiffre
        Row(verticalAlignment = Alignment.CenterVertically) { H1(t("Séance", "Workout"), Modifier.weight(1f)); HelpButton("seance") }
        // coach (Claude) : faire le point avant la séance (maquette du parcours, « Ok pour maquette du parcours »)
        var coach by remember { mutableStateOf<String?>(null) }
        val cctx = LocalContext.current
        coach?.let { md -> CoachScreen(md, onClose = { coach = null }, onStart = onStart) }
        // après une séance du jour pas encore débriefée : le coach propose le debrief
        val lastE = log.maxByOrNull { it.d }
        val cs = CoachState.v
        val debrief = lastE != null && java.time.Instant.ofEpochMilli(lastE.d).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == java.time.LocalDate.now() &&
            cctx.getSharedPreferences("force", android.content.Context.MODE_PRIVATE).getLong("coachdebrief", 0L) != lastE.d && coach == null
        var sug by remember { mutableStateOf<String?>(null) }
        var sugOpen by remember { mutableStateOf(false) }; var sugLong by remember { mutableStateOf(false) }
        LaunchedEffect(Store.user.collectAsState().value, log.maxOfOrNull { it.d }, st.s) { if (Store.coachOk(Store.user.value)) sug = CoachApi.suggestion(cctx) }
        // (clé, libellé) : clé "" = sans matériel ; ✕ pour arrêter avant la date (Philippe, 15 novembre 10 h 16 : « Et comment je peux remettre à zéro ? »)
        val running = remember(cs) { CoachState.genes.map { (z, d) -> z to PlanText.zoneOff(z) + t(" jusqu'au ", " until ") + CoachState.fmt(d) } +
            listOfNotNull(CoachState.noGear?.let { "" to t("Sans matériel jusqu'au ${CoachState.fmt(it)}", "No equipment until ${CoachState.fmt(it)}") }) }
        val acct by Store.user.collectAsState()
        if (!Store.coachOk(acct)) CoachLocked() else
        Row(Modifier.fillMaxWidth().glam().clickable { coach = if (debrief) "apres" else "avant" }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            CoachAvatar(36); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(when { debrief -> t("Comment s'est passée ta séance ?", "How did your workout go?"); Adapt.on -> t("Séance adaptée avec le coach", "Workout adapted with the coach"); else -> t("Faire le point avec le coach", "Check in with the coach") },
                    color = C.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text(when { debrief -> t("Dis-le au coach, il ajuste tes prochaines charges", "Tell the coach, it adjusts your next loads"); Adapt.on -> Adapt.notes.firstOrNull() ?: t("Touche pour en parler", "Tap to talk about it")
                    sug != null -> sug!!; else -> t("Forme, temps, gêne : il adapte ta séance du jour", "Energy, time, discomfort: it adapts today's workout") }, color = C.muted, fontSize = 13.sp,
                    maxLines = if (sugOpen) Int.MAX_VALUE else 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    onTextLayout = { if (!sugOpen) sugLong = it.hasVisualOverflow }, modifier = Modifier.animateContentSize())
                // texte long du coach (Philippe, 15 novembre 9 h 13 : « Laissons le coach faire la longueur souhaitée mais il faut prévoir quelque chose qui permet d'étendre l'affichage »)
                if (sugLong || sugOpen) Text(if (sugOpen) t("Réduire", "Show less") else t("Lire la suite", "Read more"), color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable { sugOpen = !sugOpen }.padding(vertical = 2.dp))
                running.forEach { (z, l) -> Row(Modifier.padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.brand.copy(alpha = .1f))
                    .clickable { if (z.isEmpty()) CoachState.endNoGear(cctx) else CoachState.endGene(cctx, z) }.padding(start = 10.dp, end = 6.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(l, color = C.brand, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.Default.Close, t("Arrêter", "Stop"), tint = C.brand, modifier = Modifier.padding(start = 4.dp).size(14.dp)) } }
                if (Adapt.on) Text(t("Revenir à la séance habituelle", "Back to the usual workout"), color = C.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).clickable { Adapt.clear(cctx) }.padding(vertical = 2.dp))
            }
            Box(Modifier.size(36.dp).clip(CircleShape).background(C.chip).clickable { coach = "libre" }, contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.Chat, t("Parler au coach", "Talk to the coach"), tint = C.ink, modifier = Modifier.size(18.dp)) }
        }
        Column(Modifier.fillMaxWidth().glam().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cap(t("Prochaine séance", "Next workout"), Modifier.weight(1f))
                Text(if (pick) t("Fermer", "Close") else t("Changer", "Change"), color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { pick = !pick }.padding(4.dp))
            }
            // titre toujours calculé d'après les exercices proposés (Philippe, 4 décembre 2026 1 h 06 : « Est-ce qu'avoir des titres prédéfinis
            // pour les séances a encore un sens ? » ; 1 h 07 : « Oui » au titre toujours calculé) ; la lettre et la semaine restent dessous
            val titre = remember(order) { Recup.titre(order) }
            Text(titre, color = C.ink, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, modifier = Modifier.padding(top = 6.dp))
            // muscles travaillés seulement, le détail des exercices est dans « Ce que tu vas faire » (Philippe, 3 décembre 2026 7 h 51,
            // capture de Muscle Booster : « Ici mets juste les muscles travaillés, le détail des exercices est déjà visible plus bas »)
            val worked = remember(order) {
                val w = HashMap<String, Double>(); order.forEach { id -> Prog.MAP[id]?.forEach { (m, v) -> if (v >= .7) w[m] = (w[m] ?: 0.0) + v } }
                w.entries.sortedByDescending { it.value }.map { mus(it.key) }
            }
            // séance adaptée à la récupération : le titre reste celui du programme, avec la raison du changement
            // (Philippe, 4 décembre 2026 0 h 05, capture « Bas · fessiers & ischios » sans fessiers ni ischios dans la liste :
            // « B : on garde le lien avec le programme et on comprend tout de suite pourquoi la séance change. »)
            if (recupCh.isNotEmpty() && !Recup.off) {
                val rested = remember(rawOrder, order) {
                    fun prim(ids: List<String>) = ids.flatMap { id -> Prog.MAP[id]?.filter { it.value >= .7 }?.keys.orEmpty() }.toSet()
                    val now = prim(order); prim(rawOrder).filter { it !in now }.map { mus(it).lowercase() }
                }
                val et = t(" et ", " and ")
                val liste = if (rested.size <= 1) rested.joinToString("") else rested.dropLast(1).joinToString(", ") + et + rested.last()
                Text(if (rested.isEmpty()) t("Adaptée à ta récupération", "Adjusted to your recovery")
                    else t("Adaptée : $liste au repos", "Adjusted: $liste resting"), color = C.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
            }
            if (worked.isNotEmpty()) Text(worked.mapIndexed { i, m -> if (i == 0) m else m.lowercase() }.joinToString(", "), color = C.ink, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
            // type de séance : semaine de la boucle de 4 semaines (Philippe, 7 h 53 : « Les deux », thème en titre et semaine ici)
            Text(t("Séance ${st.s} · ${Prog.weekLabel(st.w)} · ≈ ${((P.sumOf { it.dur } + 59) / 60).toInt()} min", "Workout ${st.s} · ${Prog.weekLabel(st.w)} · ≈ ${((P.sumOf { it.dur } + 59) / 60).toInt()} min"),
                color = C.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            if (Prog.isDl(st.w)) Text(t("Semaine de décharge : tes muscles étaient très fatigués ces deux dernières semaines, 2 séries et une charge un cran plus bas.", "Deload week: your muscles were very tired over the last two weeks, 2 sets and one step lighter."),
                color = C.muted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
            gear.bilans.lastOrNull()?.takeIf { !it.seen }?.let { b ->
                Column(Modifier.padding(top = 8.dp)) {
                    Text(t("Bilan de période", "Period review"), color = C.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (b.changes.isEmpty()) Text(t("Rien à changer : tes exercices restent les mêmes.", "Nothing to change: your exercises stay the same."), color = C.muted, fontSize = 12.sp)
                    else b.changes.forEach { Text("· " + Reeval.line(it), color = C.muted, fontSize = 12.sp, lineHeight = 16.sp) }
                    Text("OK", color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(8.dp)).clickable { Reeval.markSeen(cctx0) }.padding(vertical = 2.dp))
                }
            }
            postponed?.let { pp ->
                val pm = remember(pp, MU) { tired(Prog.orderEx(st.c, pp, st.w, st)).second.take(2) }
                Text(t("Séance $pp reportée : ", "Workout $pp postponed: ") + pm.joinToString(", ") { "${mus(it).lowercase()} ${MU.R[it]} %" } + t(" encore en récupération.", " still recovering."),
                    color = C.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                Text(t("Faire la séance $pp quand même", "Do workout $pp anyway"), color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(8.dp)).clickable {
                        cctx0.getSharedPreferences("force", android.content.Context.MODE_PRIVATE).edit().putString("keep_s", "${java.time.LocalDate.now()}|$pp").apply()
                        Store.setSettings { it.s = pp } }.padding(vertical = 2.dp))
            }
            if (recupCh.isNotEmpty() || Recup.off) Column(Modifier.padding(top = 8.dp)) {
                if (Recup.off) Text(t("Séance d'origine, sans ajustement à ta récupération.", "Original workout, not adjusted to your recovery."), color = C.muted, fontSize = 12.sp)
                // liste des remplacements retirée (Philippe, 3 décembre 7 h 53 : « adaptée à ta récupération : … » doit disparaître) :
                // les remplaçants ont leur badge « Récup » dans « Ce que tu vas faire » ; reste le lien pour revenir à la séance d'origine
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(if (Recup.off) t("Adapter à ma récupération", "Adjust to my recovery") else t("Séance d'origine", "Original workout"), color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(8.dp)).clickable { Recup.setOff(!Recup.off) }.padding(vertical = 2.dp))
                    // « Affiner avec le coach » retiré (Philippe, 21 novembre 21 h 08 : « Tu avais raison, l'IA n'apporte rien sur ce sujet » ;
                    // « On retire ») ; le coach garde la liste des ajustements dans son contexte
                }
            }
            gear.maxMin?.let { m -> if (nSets < order.sumOf { id -> W.s + if (gear.focus(id) || Balance.boost(id)) 1 else 0 })
                Text(t("Raccourcie pour tenir en $m min.", "Shortened to fit in $m min."), color = C.muted, fontSize = 12.sp) }
            // une seule ligne d'alerte, rouge pour les muscles surchargés ; le détail s'ouvre en la touchant
            if (over.isNotEmpty() || share >= .4) Row(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(8.dp)).clickable { warn = true }, verticalAlignment = Alignment.CenterVertically) {
                val c = if (over.isNotEmpty()) Color(0xFFD92D20) else C.warm
                Icon(Icons.Default.ErrorOutline, null, tint = c, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(if (over.isNotEmpty()) t("${over.size} muscle${if (over.size > 1) "s" else ""} encore surchargé${if (over.size > 1) "s" else ""}", "${over.size} muscle${if (over.size > 1) "s" else ""} still overloaded")
                    else t("Encore en récupération : ", "Still recovering: ") + sore.take(2).joinToString(", ") { mus(it) }, color = c, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, null, tint = C.muted, modifier = Modifier.size(18.dp))
            }
            Row(Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 52.dp).tourTarget("start").clip(RoundedCornerShape(26.dp)).background(C.brand)
                .clickable { if (share >= .4 || over.isNotEmpty()) warn = true else onStart() }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PlayArrow, null, tint = C.onBrand); Spacer(Modifier.width(6.dp))
                Text(t("C'est parti", "Let's go"), color = C.onBrand, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
        }
        // « Changer » : semaine, cycle et séance A à F, repliés par défaut
        if (pick) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(C.chip).clickable { weeks = !weeks }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Semaine ${Prog.weekNo(st.w)}", "Week ${Prog.weekNo(st.w)}"), color = C.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Icon(if (weeks) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = C.muted, modifier = Modifier.size(18.dp))
                }
                // le ✓ marque une séance déjà faite cette semaine
                val keys = S.keys.toList()
                Seg(keys.map { s -> (s + if ("${st.c}-${st.w}-$s" in done) (if (S.size > 4) "✓" else " ✓") else "") to (st.s == s) }, Modifier.weight(1f), check = false, small = S.size > 4) { i -> cctx0.getSharedPreferences("force", android.content.Context.MODE_PRIVATE).edit().putString("keep_s", "${java.time.LocalDate.now()}|${keys[i]}").apply(); Store.setSettings { it.s = keys[i] } }
            }
            if (gear.perWeek != S.size) Text(if (gear.perWeek > S.size)
                t("${gear.perWeek} séances par semaine : après A, B, C et D, l'appli te repropose la séance qui ménage le mieux tes muscles.", "${gear.perWeek} workouts a week: after A, B, C and D, the app suggests again the workout that best spares your muscles.")
                else t("${gear.perWeek} séances par semaine : l'appli propose à chaque fois celle qui ménage le mieux tes muscles.", "${gear.perWeek} workouts a week: each time, the app suggests the one that best spares your muscles."),
                color = C.muted, fontSize = 12.sp, lineHeight = 16.sp)
            if (weeks) Panel {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    (1..2).forEach { c -> PChip("Cycle $c", st.c == c) { Store.setSettings { it.c = c } } }
                    Text(if (st.c % 2 == 0) "variantes" else "exercices de base", color = C.muted, fontSize = 13.sp)
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    // programme sans fin : les 4 semaines du bloc en cours ; ancien cycle : les 8 semaines
                    val first = if (st.w < Prog.LEGACY) 0 else st.w - Prog.idx(st.w)
                    (0 until Prog.blockLen(st.w)).forEach { k ->
                        val w = first + k
                        val n = log.count { it.c == st.c && it.w == w }.coerceAtMost(gear.perWeek)
                        WeekChip(k, n, st.w == w, Modifier.weight(1f), gear.perWeek) { Store.setSettings { it.w = w } }
                    }
                }
                Text(Prog.weekLabel(st.w) + " · " + t("${W.s} séries × ${W.r} reps · tempo ${W.tp.take(3).joinToString("-") { Prog.fk(it) }}", "${W.s} sets × ${W.r} reps · tempo ${W.tp.take(3).joinToString("-") { Prog.fk(it) }}"),
                    color = C.ink, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
                Text(W.note, color = C.muted, fontSize = 12.sp)
            }
        }
        // tuiles à un seul chiffre
        val steps = remember(days) { val d = java.time.LocalDate.now().toString(); days.firstOrNull { it.date == d }?.steps }
        val ready = remember(MU) { Recovery.MUS.count { (MU.R[it] ?: 100) > Recup.READY } }   // seuil « prêt » unique à 80 % (1.2.7), comme l'écran Corps
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(t("Cette semaine", "This week"), "$nWk", Modifier.weight(1f), unit = "/${gear.perWeek}", lead = { Ring(nWk / gear.perWeek.toFloat(), C.brand, 40.dp, 6.dp) })
            Stat(t("Pas", "Steps"), steps?.let { "%,d".format(fr.pgragnic.force.L.loc, it).replace('\u202F', ' ').replace(',', ' ') } ?: "—", Modifier.weight(1f), sub = t("aujourd'hui", "today"))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(t("Muscles prêts", "Muscles ready"), "$ready", Modifier.weight(1f), unit = "/${Recovery.MUS.size}")
            Stat(t("Programme", "Program"), "S${Prog.weekNo(st.w)}", Modifier.weight(1f), unit = "/${Prog.blockLen(st.w)}", sub = if (st.w >= Prog.LEGACY) (if (Prog.weeksToReview(st.w) == 0) t("bilan la semaine prochaine", "review next week") else t("bilan dans ${Prog.weeksToReview(st.w) + 1} sem.", "review in ${Prog.weeksToReview(st.w) + 1} wk")) else t("cycle ${st.c}", "cycle ${st.c}"))
        }
        // tous les exercices, chacun avec sa vignette du personnage (muscles travaillés en couleur) — inspiré de la capture de Philippe :
        // « Peux-tu t'inspirer de la première image pour la présentation des séances et on montre tous les exercices ? »
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t("Ce que tu vas faire", "What you'll do"), color = C.muted, fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(t("${order.size} exercices", "${order.size} exercises"), color = C.muted, fontSize = 13.sp)
            }
            order.forEachIndexed { i, id ->
                val e = Prog.EX[id]!!; val wk = Prog.work(id, st.w)
                val line = "${P.count { it.k == "work" && it.ex == id }.takeIf { it > 0 } ?: W.s} × ${wk.label}" + Prog.load(id, st.w, st).takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                // toucher un exercice ouvre sa fiche (aide contextuelle, maquette ⑥)
                Row(Modifier.fillMaxWidth().tourTarget(if (i == 0) "info" else null).clickable { sel = id }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ExThumb(id, 96.dp, info = true)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                        Text(e.n, color = C.ink, fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp)
                        Text(line, color = C.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
                        // exercice mis à la place d'un autre à cause de la récupération des muscles (Recup)
                        recupCh.firstOrNull { it.kind == "swap" && it.to == id }?.let { ch ->
                            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(t("Récup", "Recovery"), color = C.onBrand, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF16A34A)).padding(horizontal = 6.dp, vertical = 1.dp))
                                Text(t(" remplace ${tr(Prog.EX[ch.id]?.n ?: ch.id)} · ${Recup.why(ch)}", " replaces ${tr(Prog.EX[ch.id]?.n ?: ch.id)} · ${Recup.why(ch)}"), color = Color(0xFF16A34A), fontSize = 12.sp, maxLines = 2)
                            }
                        }
                        // décision du coach : comparée sur les séances sans ajustement de récupération
                        val ri = rawOrder.indexOf(id)
                        val was = if (ri >= 0) baseRaw.getOrNull(ri) else null
                        if (was != null && was != id) {
                            val gz = CoachState.genes.keys.firstOrNull { it in (Prog.EX[was]?.stress ?: emptyList()) }
                            val why = Adapt.whyOf(id) ?: gz?.let { PlanText.zoneOff(it) }
                                ?: if (CoachState.noGear != null) t("sans matériel", "no equipment") else t("séance adaptée", "adapted workout")
                            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(t("Coach", "Coach"), color = C.onBrand, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(C.brand).padding(horizontal = 6.dp, vertical = 1.dp))
                                Text(t(" remplace ${tr(Prog.EX[was]?.n ?: was)} · $why", " replaces ${tr(Prog.EX[was]?.n ?: was)} · $why"), color = C.brand, fontSize = 12.sp, maxLines = 2)
                            }
                        }
                    }
                }
                HorizontalDivider(color = C.line, modifier = Modifier.padding(start = 110.dp))
                if (sel == id) ExSheet(id, line, order, swap = true) { sel = null }
            }
        }
    }
}

/** Vignette d'un exercice : le personnage 3D dans la pose du mouvement, muscles travaillés en couleur (rendu une fois, gardé en cache). */
@Composable
fun ExThumb(id: String, size: androidx.compose.ui.unit.Dp, info: Boolean = false) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pose = Prog.EX[id]?.pose ?: id
    val st = fr.pgragnic.force.gl.BodyState(pose = pose, ex = id, hl = id, k = .55, thumb = true).th()
    val key = "$id-${if (C.dark) "s" else "c"}-${BuildConfig.VERSION_CODE}-${Prog.version}-${remember(pose, Prog.version) { Prog.raw["POSES3"]?.jsonObject?.get(pose)?.toString()?.hashCode() ?: 0 }}"
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }
    val bm by produceState(fr.pgragnic.force.gl.Thumbs.cached(key), key) { value = fr.pgragnic.force.gl.Thumbs.get(ctx, key, st, px) }
    Box(Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(C.stage)) {
        bm?.let { androidx.compose.foundation.Image(it.asImageBitmap(), null, Modifier.fillMaxSize()) }
        if (info) Box(Modifier.align(Alignment.BottomEnd).padding(5.dp).size(24.dp).clip(CircleShape).background(C.brand), contentAlignment = Alignment.Center) {
            Text("i", color = C.onBrand, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
        }
    }
}
