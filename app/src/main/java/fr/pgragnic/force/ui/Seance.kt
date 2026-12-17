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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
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
/** Badge (« Récup », « Coach ») et raison du remplacement : badge aligné sur la première ligne, seconde ligne alignée sous la première. */
@Composable
private fun Remplace(badge: String, col: Color, txt: String) = Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Top) {
    Text(badge, color = C.onBrand, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(col).padding(horizontal = 6.dp, vertical = 1.dp))
    Text(txt, color = col, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 6.dp))
}

/** Carte « Repos aujourd'hui » : presque aucun muscle prêt, prochaine séance possible, et « M'entraîner quand même » pour rester libre.
 *  Aussi pour un « Jour de repos » accepté avec le coach (C9, [coach]). */
@Composable
private fun CarteRepos(MU: Recovery.State, reprise: Long?, coach: Boolean = false) = Column(Modifier.fillMaxWidth().glam().padding(18.dp)) {
    val n = Recovery.MUS.count { (MU.R[it] ?: 100) > Recup.READY }
    Cap(if (coach) t("Coach", "Coach") else t("Récupération", "Recovery"))
    Text(t("Repos aujourd'hui", "Rest today"), color = C.ink, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, modifier = Modifier.padding(top = 6.dp))
    if (reprise != null) Text(t("Prochaine séance : ", "Next workout: ") + Recup.quand(reprise), color = C.ink, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
    else if (coach) Text(t("Prochaine séance : demain", "Next workout: tomorrow"), color = C.ink, fontSize = 15.sp, modifier = Modifier.padding(top = 2.dp))
    Text(if (coach) t("Jour de repos choisi avec le coach. Une marche ou une activité douce, c'est parfait.", "Rest day agreed with the coach. A walk or some light activity is perfect.")
        else t("$n muscle${if (n > 1) "s" else ""} prêt${if (n > 1) "s" else ""} sur ${Recovery.MUS.size} : pas assez pour une vraie séance. Une marche ou une activité douce, c'est parfait.",
        "$n of ${Recovery.MUS.size} muscles ready: not enough for a real workout. A walk or some light activity is perfect."),
        color = C.muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))
    Text(t("M'entraîner quand même", "Work out anyway"), color = C.brand, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).clickable { Recup.setQuandMeme() }.padding(vertical = 8.dp))
}

/** Carte « Séance interrompue » : séance coupée par Android, à reprendre ou abandonner (B1). */
@Composable
private fun CarteReprise(e: Reprise.Etat, P: List<Phase>, onReprendre: () -> Unit, onAbandon: () -> Unit) = Column(Modifier.fillMaxWidth().glam().padding(18.dp)) {
    val h = java.time.Instant.ofEpochMilli(e.debut).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    val nex = P.count { it.k == "work" && it.set == 1 }
    val ex = (e.pi downTo 0).firstNotNullOfOrNull { i -> P[i].ei.takeIf { it >= 0 } } ?: 0
    Cap(t("Séance en cours", "Workout in progress"))
    Text(t("Séance interrompue", "Workout interrupted"), color = C.ink, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, modifier = Modifier.padding(top = 6.dp))
    Text(if (P[e.pi].k == "end") t("Ta séance commencée à ${h.hour} h ${"%02d".format(h.minute)} est terminée mais pas encore enregistrée.", "Your workout started at ${"%d:%02d".format(h.hour, h.minute)} is finished but not saved yet.")
        else t("Ta séance commencée à ${h.hour} h ${"%02d".format(h.minute)} s'est arrêtée (exercice ${(ex + 1).coerceAtMost(maxOf(1, nex))}/$nex). Les séries notées sont gardées.",
            "Your workout started at ${"%d:%02d".format(h.hour, h.minute)} was stopped (exercise ${(ex + 1).coerceAtMost(maxOf(1, nex))}/$nex). Logged sets are kept."),
        color = C.muted, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))
    Row(Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(C.brand).clickable { onReprendre() },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.PlayArrow, null, tint = C.onBrand); Spacer(Modifier.width(6.dp))
        Text(t("Reprendre la séance", "Resume the workout"), color = C.onBrand, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
    Text(t("Abandonner", "Discard"), color = C.muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable { onAbandon() }.padding(vertical = 12.dp))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeanceScreen(onStart: () -> Unit) {
    val st by Store.st.collectAsState(); val log by Store.log.collectAsState()
    Store.ver.collectAsState().value
    val gear by GearStore.g.collectAsState()
    remember(log, gear, st, CoachState.v) { Prog.computeLoads(log, st); 0 }
    val S = Prog.sess(st.c); val W = Prog.W(st.w)
    // séance E ou F sélectionnée puis moins de séances par semaine : on revient à une séance existante
    if (st.s !in S) { LaunchedEffect(st.s, gear.perWeek) { Store.setSettings { it.s = Prog.nextSess(Store.st.value, Store.log.value, Store.days.value) } }; return }
    var sel by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(log) { Store.rollWeek() }
    // muscles devenus prêts pendant que l'écran reste ouvert : séance refaite à l'ouverture de l'onglet puis toutes les 10 minutes, comme l'écran Corps
    // (au retour dans l'appli : MainActivity.onResume)
    LaunchedEffect(Unit) { while (true) { Recup.refresh(); kotlinx.coroutines.delay(10 * 60_000L) } }
    val av = Adapt.v
    val rv = Store.ver.collectAsState().value
    val order = remember(st.c, st.w, st.s, log, gear, av, rv) { Prog.orderEx(st.c, st.s, st.w, st) }
    val P = remember(st.c, st.w, st.s, st.rest, log, gear, av, rv) { Prog.phases(st.c, st.w, st.s, st.rest, st, log) }
    // séance en 3 fois (Blocs) : blocs par muscles et leurs étapes, pour la durée et les séries affichées
    val blocs = remember(order, gear.blocs3) { if (gear.blocs3) Blocs.split(order).takeIf { it.size > 1 } else null }
    val PB = remember(blocs, st.rest, log, av, rv) { blocs?.map { Blocs.phases(st.c, st.w, st.s, it, st, log) } }
    // ajustements du jour selon la récupération (Recup) : liste affichée dans la carte, « Séance d'origine » pour les annuler
    val rawOrder = remember(st.c, st.w, st.s, log, gear, av, rv) { Recup.without { Prog.orderEx(st.c, st.s, st.w, st) } }
    val baseRaw = remember(st.c, st.w, st.s, log, gear, av, rv) { if (Adapt.on || CoachState.genes.isNotEmpty() || CoachState.noGear != null) Adapt.without { Recup.without { Prog.orderEx(st.c, st.s, st.w, st) } } else rawOrder }
    val recupCh = remember(rawOrder, rv, log) { // adaptée aussi quand la séance est déjà faite cette semaine (« Séance en plus ») (Philippe, 12 décembre 2026 21 h 52 : « Ok »)
        Recup.plan(st.c, rawOrder.filter { it !in Balance.extraIds || it in Prog.sessEx(st.c, st.s) }) }
    // séance sans aucune décision du coach : ce qui diffère porte le badge « Coach » et sa raison (Philippe, 15 novembre 10 h 26 :
    // « il faut que chaque décision prise par l'IA soit compréhensible par l'utilisateur »)
    val baseOrder = remember(st.c, st.w, st.s, log, gear, av) { if (Adapt.on || CoachState.genes.isNotEmpty() || CoachState.noGear != null) Adapt.without { Prog.orderEx(st.c, st.s, st.w, st) } else order }
    // muscles pas encore récupérés sollicités par la séance (Philippe : « Et si je souhaite faire une séance par jour ? », choix « 3 » :
    // alerte avant de démarrer, avec une autre séance proposée)
    val days by Store.days.collectAsState()
    val MU = remember(log, days, rv) { Recup.etat() }
    // date du jour relue à chaque rafraîchissement (au retour dans l'appli et toutes les 10 minutes) : après minuit, compte de la semaine
    // et « Terminer la séance » de la veille recalculés (revue du 12 décembre 2026, B10)
    val jour = java.time.LocalDate.now().toString()
    // aucun exercice aux muscles prêts, ou jour de repos accepté avec le coach (C9) : carte « Repos aujourd'hui » à la place de la séance
    // (sauf séance interrompue à terminer)
    val rctx = LocalContext.current
    val reposCoach = remember(rv, jour) { ReposCoach.actif(rctx) }
    val repos = (Recup.repos(recupCh) || reposCoach) && !Recup.quandMeme && remember(log, jour) { Suite.get(rctx, log) } == null
    val reprise = remember(repos, rawOrder, MU) { if (repos && Recup.repos(recupCh)) Recup.reprise(st.c, rawOrder.filter { it !in Balance.extraIds || it in Prog.sessEx(st.c, st.s) }, log, days) else null }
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
    if (warn) AlertDialog(onDismissRequest = { warn = false }, containerColor = C.surface,
        title = { Text(t("Muscles pas encore récupérés", "Muscles not recovered yet"), color = C.ink, fontWeight = FontWeight.Bold) },
        text = { Text((if (over.isNotEmpty()) t("Surchargés : ", "Overloaded: ") + over.joinToString(", ") { mus(it) } + t(". Les retravailler maintenant freine leur récupération ; mieux vaut du repos. ", ". Working them now slows their recovery; better rest. ") else "") +
            (if (sore.isNotEmpty()) t("Cette séance sollicite surtout ", "This workout mostly works ") + sore.joinToString(", ") { "${mus(it)} (${MU.R[it]} %)" } + ". " else "") +
            t("Un jour de repos ou une activité douce leur ferait du bien.", "A rest day or light activity would help them."),
            color = C.muted) },
        confirmButton = { Column(horizontalAlignment = Alignment.End) {
            TextButton(onClick = { warn = false; onStart() }) { Text(t("Démarrer quand même", "Start anyway"), color = C.ink) }
            TextButton(onClick = { warn = false }) { Text(t("Annuler", "Cancel"), color = C.muted) }
        } })
    // muscles les plus sollicités par la séance
    val mus = remember(order) { val m = HashMap<String, Double>(); order.forEach { id -> Prog.MAP[id]?.forEach { (k, v) -> m[k] = (m[k] ?: 0.0) + v } }; m.entries.sortedByDescending { it.value }.take(4).map { it.key } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        val nWk = remember(log, jour) { val m = Prog.mondayOf(System.currentTimeMillis()); log.count { it.d >= m } }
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
        // séance coupée par Android (appli fermée en pleine séance) : la reprendre là où elle en était, le jour même (B1)
        var sauvee by remember(rv, jour) { mutableStateOf(if (Live.ses == null) Reprise.get(rctx) else null) }
        sauvee?.let { (e, PP) -> CarteReprise(e, PP,
            onReprendre = { Live.begin(rctx, Reprise.session(e, PP, Live.voice(rctx))); sauvee = null },
            onAbandon = { Reprise.clear(rctx); sauvee = null }) }
        if (repos) CarteRepos(MU, reprise, coach = reposCoach && !Recup.repos(recupCh)) else
        Column(Modifier.fillMaxWidth().glam().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cap(t("Prochaine séance", "Next workout"), Modifier.weight(1f))
                // « Changer » retiré (Philippe, 4 décembre 2026 1 h 24 : « Il n'y a plus de notion de changement de séance, les séances
                // s'adaptent automatiquement » ; 1 h 26 : « Ok ») : semaine et cycle se règlent dans Réglages → Programme
            }
            // titre toujours calculé d'après les exercices proposés (Philippe, 4 décembre 2026 1 h 06 : « Est-ce qu'avoir des titres prédéfinis
            // pour les séances a encore un sens ? » ; 1 h 07 : « Oui » au titre toujours calculé) ; la lettre et la semaine restent dessous
            // puis (4 décembre 2026 13 h 29, « A ») : « Séance 6/6 · Prise de muscle · Intermédiaire », les muscles travaillés dessous
            // design (Philippe, 13 décembre 2026 5 h 56, propositions 1 et 2 : « Ok ») : titre court d'après les muscles principaux,
            // puis numéro de séance (ou « Séance en plus »), objectif et niveau en étiquettes, 3 muscles + « +N », infos pratiques en pictogrammes
            val num = remember(log, st.s, gear) { Prog.numProchaine(st.c, st.w, st.s, log) }
            val titre = remember(order) { titreCourt(order) }
            Text(titre, color = C.ink, fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, modifier = Modifier.padding(top = 6.dp))
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val per = gear.perWeek
                Etiquette(if (num > per) t("Séance en plus", "Extra workout") else t("Séance $num/$per", "Workout $num/$per"), accent = num > per)
                Gear.OBJS.firstOrNull { it.first == gear.obj }?.second?.let { Etiquette(tr(it)) }
                gear.level?.let { Gear.LEVELS.getOrNull(it) }?.let { Etiquette(tr(it)) }
            }
            // muscles travaillés seulement, le détail des exercices est dans « Ce que tu vas faire » (Philippe, 3 décembre 2026 7 h 51,
            // capture de Muscle Booster : « Ici mets juste les muscles travaillés, le détail des exercices est déjà visible plus bas »)
            // abdos à la fin (Philippe, 4 décembre 2026 1 h 23 : « mettre les abdos à la fin »)
            val worked = remember(order) { musclesCles(order) }
            // ligne « Adaptée : … au repos » retirée (Philippe, 4 décembre 2026 1 h 21 : « On enlève la ligne "Adaptée :..." ») :
            // le titre calculé dit déjà ce que contient la séance ; reste le lien « Séance d'origine »
            // « +N » aligné sur la ligne des muscles (Philippe, 17 décembre 2026 19 h 20, capture : « +4 » plus bas que les muscles ; « Ok pour les 3 corrections »)
            if (worked.isNotEmpty()) FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // « +N » touché : tous les muscles, puis « Réduire » (Philippe, 13 décembre 2026 9 h 59 : « quand je clique sur +4 il ne sa passe rien »)
                var tous by remember(order) { mutableStateOf(false) }
                (if (tous) worked else worked.take(3)).forEach { m -> Row(Modifier.heightIn(min = 24.dp).align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                    Pastille(couleurMuscle(m)); Text(mus(m), color = C.ink, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.padding(start = 6.dp)) } }
                if (worked.size > 3) Text(if (tous) t("Réduire", "Less") else "+${worked.size - 3}", color = C.brand, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.CenterVertically).heightIn(min = 48.dp).clickable { tous = !tous }.padding(horizontal = 6.dp).wrapContentHeight(Alignment.CenterVertically)
                        .semantics { role = Role.Button; contentDescription = if (tous) t("Réduire la liste des muscles", "Show fewer muscles") else t("Voir aussi ", "Also show ") + worked.drop(3).joinToString(", ") { mus(it) } })
            }
            // type de séance : semaine de la boucle de 4 semaines (Philippe, 7 h 53 : « Les deux », thème en titre et semaine ici), en pictogrammes
            val minutes = ((P.sumOf { it.dur } + 59) / 60).toInt()
            val (icTheme, theme, themeLong) = themeSemaine(st.w)
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (PB != null) { val mb = PB.maxOf { ((it.sumOf { p -> p.dur } + 59) / 60).toInt() }
                    InfoPicto(Icons.Default.Schedule, "${PB.size} × $mb min", t("${PB.size} blocs d'environ $mb minutes dans la journée", "${PB.size} blocks of about $mb minutes during the day")) }
                else InfoPicto(Icons.Default.Schedule, "$minutes min", t("Environ $minutes minutes", "About $minutes minutes"))
                InfoPicto(Icons.Default.DateRange, "S${Prog.weekNo(st.w)}/${Prog.blockLen(st.w)}", t("Semaine ${Prog.weekNo(st.w)} sur ${Prog.blockLen(st.w)}", "Week ${Prog.weekNo(st.w)} of ${Prog.blockLen(st.w)}"))
                InfoPicto(icTheme, theme, themeLong)
                // séance réellement raccourcie par la durée maximale
                // pictogramme « raccourcie » retiré (Philippe, 13 décembre 2026 9 h 59 : « On peut enlever raccourcie »)
            }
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
            // « Séance X reportée » et « Faire la séance X quand même » retirés (même demande) : l'appli choisit et adapte la séance
            // lien « Séance d'origine » retiré (Philippe, 4 décembre 2026 1 h 22 : « On enlève séance d'origine ») : la séance adaptée
            // est la séance ; le bloc ne reste que pour qui avait déjà choisi la séance d'origine, afin de pouvoir revenir à l'adaptation
            if (Recup.off) Column(Modifier.padding(top = 8.dp)) {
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
            // une seule ligne d'alerte, rouge pour les muscles surchargés ; le détail s'ouvre en la touchant
            if (over.isNotEmpty() || share >= .4) Row(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(8.dp)).clickable { warn = true }, verticalAlignment = Alignment.CenterVertically) {
                val c = if (over.isNotEmpty()) Color(0xFFD92D20) else C.warm
                Icon(Icons.Default.ErrorOutline, null, tint = c, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(if (over.isNotEmpty()) t("${over.size} muscle${if (over.size > 1) "s" else ""} encore surchargé${if (over.size > 1) "s" else ""}", "${over.size} muscle${if (over.size > 1) "s" else ""} still overloaded")
                    else t("Encore en récupération : ", "Still recovering: ") + sore.take(2).joinToString(", ") { mus(it) }, color = c, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Icon(Icons.Default.ChevronRight, null, tint = C.muted, modifier = Modifier.size(18.dp))
            }
            // suite d'une séance interrompue aujourd'hui (Suite) : terminer les exercices restants
            val suite = remember(log, jour) { Suite.get(cctx0, log) }
            val blocSuivant = suite?.let { su -> su.blocs?.let { "${su.faits + 1}/${su.faits + it.size}" } }
            if (suite?.blocs != null) Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.bg).padding(12.dp)) {
                // séance en 3 fois (Blocs) : bloc suivant, conseillé 4 heures après la fin du précédent
                val no = suite.faits + 1; val tot = suite.faits + suite.blocs.size; val b = suite.blocs.first()
                Text(t("Bloc $no/$tot · ${titreCourt(b)}", "Block $no/$tot · ${titreCourt(b)}"), color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Blocs.heureRappel(suite.fin)?.let { h0 -> val h = java.time.Instant.ofEpochMilli(h0).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                    if (h0 > System.currentTimeMillis()) Text(t("Conseillé à partir de ${h.hour} h ${"%02d".format(h.minute)} (rappel prévu)", "Best from ${"%d:%02d".format(h.hour, h.minute)} (reminder set)"), color = C.muted, fontSize = 12.sp, lineHeight = 16.sp) }
                Text(b.joinToString(", ") { tr(Prog.EX[it]?.n ?: it) }, color = C.muted, fontSize = 12.sp, lineHeight = 16.sp)
            } else
            if (suite != null) Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.bg).padding(12.dp)) {
                val h = java.time.Instant.ofEpochMilli(suite.d).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                Text(t("Séance interrompue à ${h.hour} h ${"%02d".format(h.minute)} : ${suite.reste.size} exercice${if (suite.reste.size > 1) "s" else ""} restant${if (suite.reste.size > 1) "s" else ""}",
                    "Workout stopped at ${"%d:%02d".format(h.hour, h.minute)}: ${suite.reste.size} exercise${if (suite.reste.size > 1) "s" else ""} left"), color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(suite.reste.joinToString(", ") { tr(Prog.EX[it]?.n ?: it) }, color = C.muted, fontSize = 12.sp, lineHeight = 16.sp)
                Text(t("Terminer la séance", "Finish the workout"), color = C.brand, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    // suite d'hier (appli restée ouverte après minuit) : rien à lancer, l'écran se met à jour (B10)
                    modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable { if (Suite.get(cctx0, Store.log.value) != null) { Suite.armed = true; onStart() } else Store.ver.value++ }.padding(vertical = 4.dp))
            }
            Row(Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(min = 52.dp).tourTarget("start").clip(RoundedCornerShape(26.dp)).background(C.brand)
                // bloc suivant d'une séance en 3 fois commencée aujourd'hui : le bouton le lance (Blocs) ; suite d'hier : l'écran se met à jour (B10)
                .clickable { if (blocSuivant != null) { if (Suite.get(cctx0, Store.log.value) != null) { Suite.armed = true; onStart() } else Store.ver.value++ }
                    else if (share >= .4 || over.isNotEmpty()) warn = true else onStart() }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PlayArrow, null, tint = C.onBrand); Spacer(Modifier.width(6.dp))
                Text(when { blocSuivant != null -> t("Bloc $blocSuivant · C'est parti", "Block $blocSuivant · Let's go"); PB != null -> t("Bloc 1/${PB.size} · C'est parti", "Block 1/${PB.size} · Let's go"); else -> t("C'est parti", "Let's go") },
                    color = C.onBrand, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            }
            // « En 3 fois » pour cette séance seulement, ou « En une fois » quand le réglage « Séance en 3 fois » est actif (Blocs)
            if (order.size > 1 && blocSuivant == null) Text(if (gear.blocs3) t("En une fois", "All at once") else t("En 3 fois", "In 3 blocks"), color = C.brand, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp))
                    .clickable { if (gear.blocs3) Blocs.uneFois = true else Blocs.demande = true; if (share >= .4 || over.isNotEmpty()) warn = true else onStart() }
                    .padding(horizontal = 12.dp).wrapContentHeight(Alignment.CenterVertically))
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
        if (!repos) Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t("Ce que tu vas faire", "What you'll do"), color = C.muted, fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(t("${order.size} exercice${if (order.size > 1) "s" else ""}", "${order.size} exercise${if (order.size > 1) "s" else ""}"), color = C.muted, fontSize = 13.sp)
            }
            // séance en 3 fois : exercices rangés par bloc, avec un titre par bloc (Blocs)
            val liste = blocs?.flatten() ?: order
            val PP = PB?.flatten() ?: P
            liste.forEachIndexed { i, id ->
                blocs?.indexOfFirst { it.firstOrNull() == id }?.takeIf { it >= 0 }?.let { k ->
                    val mb = ((PB!![k].sumOf { p -> p.dur } + 59) / 60).toInt()
                    Text(t("Bloc ${k + 1} · ${titreCourt(blocs!![k])} · $mb min", "Block ${k + 1} · ${titreCourt(blocs!![k])} · $mb min"), color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = if (k > 0) 14.dp else 4.dp, bottom = 2.dp).semantics { heading() })
                }
                val e = Prog.EX[id]!!; val wk = Prog.work(id, st.w)
                val line = "${PP.count { it.k == "work" && it.ex == id }.takeIf { it > 0 } ?: W.s} × ${wk.label}" + Prog.load(id, st.w, st).takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
                // toucher un exercice ouvre sa fiche (aide contextuelle, maquette ⑥) ; liste plus compacte, vignette de 68 dp et pastille
                // de couleur du muscle principal (Philippe, 13 décembre 2026 5 h 56, proposition 3 : « Ok »)
                val mp = remember(id) { musclePrincipal(id) }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).tourTarget(if (i == 0) "info" else null).clickable(onClickLabel = t("Voir la fiche", "Open details")) { sel = id }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ExThumb(id, 68.dp, info = true)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(e.n, color = C.ink, fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp)
                        Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.Top) {
                            if (mp != null) Box(Modifier.padding(top = 5.dp, end = 6.dp)) { Pastille(couleurMuscle(mp), 8) }
                            Text((if (mp != null) mus(mp) + " · " else "") + line, color = C.muted, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.weight(1f))
                        }
                        // exercice mis à la place d'un autre à cause de la récupération des muscles (Recup)
                        recupCh.firstOrNull { it.kind == "swap" && it.to == id }?.let { ch ->
                            Remplace(t("Récup", "Recovery"), Color(0xFF16A34A), t("remplace ${tr(Prog.EX[ch.id]?.n ?: ch.id)} · ${Recup.why(ch)}", "replaces ${tr(Prog.EX[ch.id]?.n ?: ch.id)} · ${Recup.why(ch)}"))
                        }
                        // décision du coach : comparée sur les séances sans ajustement de récupération
                        val ri = rawOrder.indexOf(id)
                        val was = if (ri >= 0) baseRaw.getOrNull(ri) else null
                        if (was != null && was != id) {
                            val gz = CoachState.genes.keys.firstOrNull { it in (Prog.EX[was]?.stress ?: emptyList()) }
                            val why = Adapt.whyOf(id) ?: gz?.let { PlanText.zoneOff(it) }
                                ?: if (CoachState.noGear != null) t("sans matériel", "no equipment") else t("séance adaptée", "adapted workout")
                            Remplace(t("Coach", "Coach"), C.brand, t("remplace ${tr(Prog.EX[was]?.n ?: was)} · $why", "replaces ${tr(Prog.EX[was]?.n ?: was)} · $why"))
                        }
                    }
                }
                HorizontalDivider(color = C.line, modifier = Modifier.padding(start = 80.dp))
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
        // pastille « i » à l'échelle des petites vignettes (liste compacte, 68 dp)
        val petit = size < 80.dp
        if (info) Box(Modifier.align(Alignment.BottomEnd).padding(if (petit) 4.dp else 5.dp).size(if (petit) 20.dp else 24.dp).clip(CircleShape).background(C.brand), contentAlignment = Alignment.Center) {
            Text("i", color = C.onBrand, fontWeight = FontWeight.ExtraBold, fontSize = if (petit) 12.sp else 14.sp)
        }
    }
}
