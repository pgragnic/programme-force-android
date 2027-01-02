package fr.pgragnic.force.ui

import androidx.compose.material.icons.automirrored.filled.HelpOutline
import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import fr.pgragnic.force.gl.Body3D
import fr.pgragnic.force.gl.BodyState
import kotlin.math.floor
import kotlin.math.roundToInt

// Aide contextuelle (Philippe, 11 novembre : « Est-ce qu'on ne rajouterait pas une aide contextuelle ? », maquettes validées :
// « Tout me semble bien et ok pour le raccourci "Remplacer". […] ok pour les 3 niveaux 6,7 et 8 ») :
// ⑥ fiche de l'exercice (« i »), ⑦ explication de chaque écran (« ? »), ⑧ bulles au premier lancement.

// ---------------- ⑦ explication de l'écran ----------------
private class HelpItem(val h: String, val t: String, val legend: Boolean = false)

private fun helpOf(screen: String): Pair<String, List<HelpItem>> = when (screen) {
    "seance" -> t("Comment lire cet écran", "How to read this screen") to listOf(
        // aide remise à jour (revue du 12 décembre 2026, E4) : « Changer » retiré en 1.2.23, l'alerte ne propose plus d'autre séance
        HelpItem(t("La prochaine séance", "Your next workout"), t("Chaque jour, l'appli propose la séance qui ménage le mieux tes muscles encore fatigués et l'adapte à leur récupération ; « Séance d'origine » annule ces ajustements. Si presque aucun muscle n'est prêt, elle conseille un jour de repos, et « M'entraîner quand même » reste possible.", "Each day, the app suggests the workout that best spares your muscles that are still tired and adjusts it to their recovery; \"Original workout\" cancels these adjustments. If almost no muscle is ready, it suggests a rest day, and \"Work out anyway\" is still possible.")),
        HelpItem(t("La semaine", "The week"), t("Le programme n'a pas de fin : les semaines tournent par blocs de 4 (prise en main, volume, tempo lent, consolidation). La semaine avance chaque lundi si tu as fait au moins une séance, et un bilan toutes les 4 semaines change les exercices seulement si besoin.", "The program never ends: weeks rotate in blocks of 4 (first steps, volume, slow tempo, consolidation). The week moves on every Monday if you did at least one workout, and a review every 4 weeks changes exercises only if needed.")),
        HelpItem(t("Les exercices", "The exercises"), t("Touche un exercice pour voir le mouvement en 3D, les consignes, et le remplacer s'il ne te convient pas.", "Tap an exercise to see the move in 3D, the cues, and to replace it if it doesn't suit you.")),
        HelpItem(t("Les charges", "The loads"), t("Elles s'ajustent toutes seules : elles montent quand la série est réussie plusieurs fois, et baissent après deux échecs.", "They adjust on their own: they go up when the set is completed several times, and down after two misses.")),
        HelpItem(t("L'alerte de récupération", "The recovery warning"), t("Si la séance sollicite surtout des muscles pas encore récupérés, une ligne d'alerte s'affiche sous la séance (en rouge pour les muscles surchargés). Touche-la pour voir lesquels ; tu peux démarrer quand même.", "If the workout mostly uses muscles that haven't recovered yet, a warning line appears below the workout (in red for overloaded muscles). Tap it to see which ones; you can still start.")))
    "corps" -> t("Comment lire cet écran", "How to read this screen") to listOf(
        // explication et légende retirées de l'écran Corps au passage au style épuré, reprises ici (Philippe, 14 novembre :
        // « remettre l'explication et la légende de l'écran Corps dans le « ? » »)
        HelpItem(t("Le personnage", "The character"), t("Fais tourner le personnage avec le doigt, ou touche Face ou Dos. Touche un muscle pour voir sa récupération.", "Rotate the character with your finger, or tap Front or Back. Tap a muscle to see its recovery.")),
        HelpItem(t("Les couleurs", "The colors"), t("De rouge (0 %, fatigué) à vert (prêt dès 80 %), en passant par l'orange. Rouge vif : surchargé, la fatigue dépasse 0 %.", "From red (0%, tired) to green (ready from 80%), through orange. Bright red: overloaded, fatigue beyond 0%."), legend = true),
        HelpItem(t("À ménager", "Go easy on"), t("Les muscles pas encore récupérés, du moins au plus récupéré, puis les muscles prêts à travailler.", "Muscles not yet recovered, least recovered first, then the muscles ready to train.")),
        HelpItem(t("Le pourcentage", "The percentage"), t("C'est la récupération du muscle depuis tes dernières séances. À 100 %, il est prêt à retravailler.", "It is the muscle's recovery since your last workouts. At 100%, it is ready to work again.")),
        HelpItem(t("Muscle visé et muscle en appui", "Target and supporting muscles"), t("Un exercice est remplacé si le muscle qu'il vise est à 80 % ou moins, ou si un muscle en appui est sous 60 %. Exemple : au goblet squat, les quadriceps sont visés, les fessiers sont en appui.", "An exercise is replaced if its target muscle is at 80% or less, or if a supporting muscle is below 60%. Example: in the goblet squat, quads are the target and glutes support.")),
        HelpItem(t("« Je me sens prêt »", "\"I feel ready\""), t("Dans le détail d'un muscle : le compte comme prêt pour aujourd'hui, même si l'estimation dit le contraire.", "In a muscle's detail: counts it as ready for today, even if the estimate disagrees.")),
        HelpItem(t("« Prêt dans ~1 j 6 h »", "\"Ready in ~1 d 6 h\""), t("Le temps estimé avant que le muscle soit de nouveau prêt.", "The estimated time before the muscle is ready again.")),
        HelpItem(t("Toucher un muscle", "Tapping a muscle"), t("Ouvre son détail : les exercices qui le font travailler et ton volume de la semaine.", "Opens its detail: the exercises that work it and your volume for the week.")),
        HelpItem(t("Pourquoi c'est utile", "Why it matters"), t("L'appli choisit ta prochaine séance pour ménager les muscles encore fatigués.", "The app picks your next workout to spare the muscles that are still tired.")))
    "progres" -> t("Comment lire cet écran", "How to read this screen") to listOf(
        HelpItem(t("Activité", "Activity"), t("Tes pas de chaque jour et tes sorties (marche, randonnée, trail). Touche un jour pour le corriger.", "Your daily steps and your outings (walk, hike, trail run). Tap a day to edit it.")),
        HelpItem(t("Charges", "Loads"), t("Tes exercices du plus au moins progressé (nombre de hausses sur 4 semaines, puis le pourcentage gagné) : charge de départ et actuelle, dernière hausse, progression, plateau ou baisse sur 4 semaines ; touche un exercice pour voir sa courbe. En bas, ton poids et le volume par semaine (au poids du corps, une part de ton poids compte : environ 64 % aux pompes, 70 % au squat ; gainage : 3 s = 1 répétition ; élastiques : 5 kg par niveau).", "Your exercises from most to least progress (number of increases over 4 weeks, then percentage gained): starting and current load, last increase, progressing, plateau or lower over 4 weeks; tap an exercise to see its chart. Below, your body weight and weekly volume (for bodyweight moves, part of your weight counts: about 64% for push-ups, 70% for squats; core holds: 3 s = 1 rep; bands: 5 kg per level).")),
        HelpItem(t("Semaine", "Week"), t("Le bilan de la semaine : séances faites, volume par muscle et conseils.", "The week's summary: workouts done, volume per muscle and advice.")),
        HelpItem(t("Badges", "Badges"), t("Tes badges de régularité (semaines complètes d'affilée : 3 séances ou plus dans la semaine) et de séances terminées, avec leur date, et la progression vers les prochains.", "Your consistency badges (full weeks in a row: 3 or more workouts in the week) and workouts-completed badges, with their date, and your progress towards the next ones.")))
    else -> t("Comment lire cet écran", "How to read this screen") to listOf(
        // les 7 entrées de Réglages (revue du 12 décembre 2026, E4)
        HelpItem(t("Mon programme", "My program"), t("Tout ce qui change tes séances : matériel et poids, santé, profil, séances par semaine, semaine du programme, durée maximale, finition avant-bras, pause entre séries et montée des charges.", "Everything that changes your workouts: equipment and weights, health, profile, workouts per week, program week, maximum length, forearm finisher, rest between sets and load increases.")),
        HelpItem(t("Coach", "Coach"), t("Ce que sait le coach, son ton, ses rappels et les dernières données qui lui ont été envoyées. C'est aussi là que tu peux retirer ton accord.", "What the coach knows, its tone, its reminders and the last data sent to it. This is also where you can withdraw your agreement.")),
        HelpItem(t("Rappels", "Reminders"), t("Les jours et l'heure où le téléphone te rappelle ta séance.", "The days and time your phone reminds you of your workout.")),
        HelpItem(t("Compte et sauvegarde", "Account and backup"), t("Un compte garde tes séances en ligne et les retrouve sur un autre téléphone. Tu peux aussi y télécharger toutes tes données ou supprimer ton compte.", "An account keeps your workouts online and restores them on another phone. You can also download all your data or delete your account there.")),
        HelpItem(t("Affichage", "Display"), t("Thème clair ou sombre, couleurs du fond d'écran, et langue. Ces réglages sont propres à ce téléphone.", "Light or dark theme, wallpaper colors, and language. These settings belong to this phone.")),
        HelpItem(t("Donner mon avis", "Send feedback"), t("Une idée, un problème, un exercice qui manque : ton message est lu, et la réponse s'affiche sous tes messages.", "An idea, a problem, a missing exercise: your message is read, and the reply shows below your messages.")),
        HelpItem(t("À propos et confidentialité", "About and privacy"), t("La visite guidée à revoir, les nouveautés de chaque version, la politique de confidentialité et la suppression du compte.", "The guided tour to watch again, what's new in each version, the privacy policy and account deletion.")))
}

/** Bouton « ? » en haut d'un écran : ouvre l'explication de l'écran. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpButton(screen: String, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier.size(40.dp).tourTarget(if (screen == "seance") "help" else null).clip(CircleShape).clickable { open = true }, contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.HelpOutline, t("Aide", "Help"), tint = C.muted, modifier = Modifier.size(24.dp))
    }
    if (open) {
        val (title, items) = helpOf(screen)
        ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.surface) {
            BarresFiche()
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(title, color = C.ink, fontSize = 24.sp, fontWeight = FontWeight.Normal)
                items.forEach {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(it.h, color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(it.t, color = C.muted, fontSize = 13.sp, lineHeight = 19.sp)
                        if (it.legend) Column(Modifier.padding(top = 6.dp)) {
                            Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(androidx.compose.ui.graphics.Brush.horizontalGradient(
                                0f to C.danger, .6f to C.warm, .8f to C.effort, 1f to C.effort)))
                            Box(Modifier.fillMaxWidth().padding(top = 3.dp)) {
                                Text(t("0 % fatigué", "0% tired"), color = C.muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterStart))
                                Text("60 %", color = C.muted, fontSize = 11.sp, modifier = Modifier.fillMaxWidth(.6f).wrapContentWidth(Alignment.End).align(Alignment.CenterStart))
                                Text(t("prêt 80 %", "ready 80%"), color = C.muted, fontSize = 11.sp, modifier = Modifier.fillMaxWidth(.83f).wrapContentWidth(Alignment.End).align(Alignment.CenterStart))
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFE3141E)))
                                Text(t(" Surchargé : fatigue au-delà de 0 %", " Overloaded: fatigue beyond 0%"), color = C.muted, fontSize = 11.sp)
                            }
                        }
                    }
                }
                Button(onClick = { open = false }, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = C.brand, contentColor = C.onBrand)) { Text(t("Compris", "Got it"), fontWeight = FontWeight.SemiBold, fontSize = 16.sp) }
            }
        }
    }
}

/** Barres du téléphone d'une fiche (fenêtre à part) : suivent le thème d'UpRep, pas celui du téléphone. Avant, thème sombre de l'appli et thème clair du
 *  téléphone : heure en noir sur noir et barre du bas blanche (Philippe, 2 janvier 2027 15 h 36, captures de la fiche du pull-over). */
@Composable
private fun BarresFiche() {
    val v = androidx.compose.ui.platform.LocalView.current; val dk = C.dark; val fond = C.surface
    LaunchedEffect(v, dk, fond) {
        var p: android.view.ViewParent? = v.parent
        while (p != null && p !is androidx.compose.ui.window.DialogWindowProvider) p = p.parent
        val w = (p as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return@LaunchedEffect
        if (android.os.Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
        @Suppress("DEPRECATION") run { w.navigationBarColor = android.graphics.Color.argb((fond.alpha * 255).toInt(), (fond.red * 255).toInt(), (fond.green * 255).toInt(), (fond.blue * 255).toInt()) }
        // heure et batterie : au-dessus de la fiche, sur le voile sombre, donc toujours en clair ; barre du bas : sur la fiche
        androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).run { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = !dk }
    }
}

// ---------------- ⑥ fiche de l'exercice ----------------
/** Fiche d'un exercice : animation 3D en boucle, muscles travaillés, consignes, erreurs à éviter, remplacement. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExSheet(id: String, sub: String?, inSess: List<String>, swap: Boolean, avenir: Boolean = false, onClose: () -> Unit) {
    val e = Prog.EX[id] ?: return
    val ctx = LocalContext.current
    val gear by GearStore.g.collectAsState()
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.surface) {
        BarresFiche()
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr(e.n), color = C.ink, fontSize = 22.sp, fontWeight = FontWeight.Normal, lineHeight = 28.sp)
                    if (!sub.isNullOrBlank()) Text(sub, color = C.muted, fontSize = 13.sp)
                }
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, t("Fermer", "Close"), tint = C.muted) }
            }
            // animation en boucle (une répétition sur deux en miroir pour les exercices alternés)
            var tt by remember { mutableStateOf(0.0) }
            LaunchedEffect(id) { val t0 = System.nanoTime(); while (true) { withFrameNanos { }; tt = (System.nanoTime() - t0) / 1e9 } }
            // tempo réel (Philippe, « Partons sur 2,3,5 et 7 », point 3) : montée 1,5 s, courte tenue, descente lente 2,5 s, courte pause ;
            // les mouvements qui commencent par la descente (squat, pompes, fentes…) démarrent par la phase lente
            val base = listOf(1.5, .5, 2.5, .4)
            val tp = e.tp ?: if (e.inv && e.m != "alt" && e.m != "time") listOf(base[2], base[1], base[0], base[3]) else base
            val k = if (e.m == "time") 0.0 else Prog.cycleK(tt, tp)
            val mir = e.m == "alt" && floor(tt / tp.sum().coerceAtLeast(.1)).toInt() % 2 == 1
            Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(18.dp)).background(C.stage)) {
                Body3D(BodyState(pose = e.pose, ex = id, hl = id, k = k, mirror = mir).th(), Modifier.fillMaxSize())
            }
            Text(t("Fais tourner le personnage avec le doigt.", "Rotate the character with your finger."), color = C.muted, fontSize = 12.sp)
            val mus = (Prog.MAP[id] ?: emptyMap()).entries.filter { it.value >= .25 }.sortedByDescending { it.value }
            if (mus.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Head(t("MUSCLES TRAVAILLÉS", "MUSCLES WORKED"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    mus.forEach { (m, v) ->
                        Text(mus(m), color = C.ink, fontSize = 12.sp, fontWeight = if (v >= .7) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (v >= .7) C.mhot.copy(alpha = .38f) else C.bg).padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                }
            }
            // dos ménagé (profil ou coach) et exercice qui sollicite le dos : consigne de prudence
            val dosOn = "dos" in CoachState.eff(gear).limits
            if (dosOn && (Prog.MAP[id] ?: emptyMap()).let { (it["Dos"] ?: 0.0) >= .25 || (it["Lombaires"] ?: 0.0) >= .25 })
                Text((if (id == "row1" || id == "kbrow") t("Dos ménagé : garde l'appui sur le genou, le buste immobile. ", "Back protected: keep your hand on your knee, torso still. ")
                      else t("Dos ménagé : garde le dos bien gainé et le buste immobile. ", "Back protected: keep your core braced and torso still. ")) +
                    (if (swap) t("Si ça tire dans le bas du dos, touche Remplacer.", "If your lower back pulls, tap Replace.") else t("Si ça tire dans le bas du dos, passe cet exercice.", "If your lower back pulls, skip this exercise.")),
                    color = C.ink, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.warm.copy(alpha = .14f)).padding(12.dp))
            val how = e.cues.ifEmpty { listOf(e.tip).filter { it.isNotBlank() } }
            if (how.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Head(t("COMMENT FAIRE", "HOW TO DO IT")); how.forEach { Line("✓", C.effort, tr(it)) }
            }
            if (e.avoid.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Head(t("À ÉVITER", "AVOID")); e.avoid.forEach { Line("✕", C.danger, tr(it)) }
            }
            // ouverte depuis Réglages → Exercices : prochaine charge, projection, étapes suivantes
            if (avenir) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { ProgressionFiche(id) }
            if (swap) {
                val base = Prog.origin(id, gear); val alts = remember(id, gear, inSess) { Prog.alternatives(id, inSess, gear) }
                var open by remember { mutableStateOf(false) }
                if (alts.isNotEmpty()) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.bg)) {
                    Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t("Trop dur ou pas le matériel ?", "Too hard or missing the equipment?"), color = C.muted, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Text(if (open) t("Fermer", "Close") else t("Remplacer", "Replace"), color = C.brand, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    if (open) alts.forEach { a ->
                        val x = Prog.EX[a]!!
                        HorizontalDivider(color = C.line)
                        Row(Modifier.fillMaxWidth().clickable { Prog.swap(ctx, id, a); onClose() }.padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(tr(x.n), color = C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(if (a == base) t("Exercice d'origine", "Original exercise") else tr(x.l), color = C.muted, fontSize = 12.sp)
                            }
                            Icon(Icons.Default.ChevronRight, null, tint = C.muted)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Head(s: String) = Text(s, color = C.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
@Composable private fun Line(mark: String, c: Color, s: String) = Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(mark, color = c, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, modifier = Modifier.width(14.dp))
    Text(s, color = C.ink, fontSize = 14.sp, lineHeight = 19.sp)
}

// ---------------- ⑧ bulles au premier lancement ----------------
object Tour {
    /** étape en cours, -1 = pas de visite */
    val step = mutableStateOf(-1)
    val rects = mutableStateMapOf<String, Rect>()
    val KEYS = listOf("start", "info", "corps", "help")
    fun seen(ctx: Context) = ctx.getSharedPreferences("force", Context.MODE_PRIVATE).getBoolean("tour", false)
    fun start() { step.value = 0 }
    fun end(ctx: Context) { step.value = -1; ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().putBoolean("tour", true).apply() }
    fun text(k: String): Pair<String, String> = when (k) {
        "start" -> t("Lance ta séance", "Start your workout") to t("L'appli te guide exercice par exercice : mouvement en 3D, compte des répétitions et temps de repos.", "The app guides you exercise by exercise: 3D move, rep count and rest time.")
        "info" -> t("Le détail de chaque exercice", "Each exercise in detail") to t("Touche un exercice pour voir le mouvement, les consignes, et le remplacer s'il ne te convient pas.", "Tap an exercise to see the move, the cues, and to replace it if it doesn't suit you.")
        "corps" -> t("Tes muscles", "Your muscles") to t("L'onglet Corps montre quels muscles sont récupérés et lesquels laisser reposer.", "The Body tab shows which muscles have recovered and which to rest.")
        else -> t("Besoin d'aide ?", "Need help?") to t("Le « ? » explique chaque écran.", "The \"?\" explains each screen.")
    }
}

/** Repère un élément que la visite guidée met en évidence. */
fun Modifier.tourTarget(k: String?): Modifier = if (k == null) this else this.onGloballyPositioned { val r = it.boundsInRoot(); if (Tour.rects[k] != r) Tour.rects[k] = r }

/** Visite guidée : fond assombri, élément mis en évidence, bulle avec « Passer » et « Suivant ». À poser au-dessus de tout l'écran. */
@Composable
fun TourOverlay() {
    val i = Tour.step.value; if (i < 0) return
    val ctx = LocalContext.current; val den = LocalDensity.current
    if (i >= Tour.KEYS.size) { LaunchedEffect(i) { Tour.end(ctx) }; return }
    val key = Tour.KEYS[i]
    var size by remember { mutableStateOf(Size.Zero) }; var bh by remember { mutableStateOf(0) }
    val r = Tour.rects[key]
    // élément absent ou hors de l'écran (petit téléphone) : on passe à la bulle suivante
    val visible = r != null && size.height > 0 && r.top >= 0 && r.bottom <= size.height && r.height > 4
    LaunchedEffect(i, visible, size) { if (size.height > 0) { kotlinx.coroutines.delay(600); if (!visible && Tour.step.value == i) Tour.step.value = i + 1 } }
    Box(Modifier.fillMaxSize().onSizeChanged { size = Size(it.width.toFloat(), it.height.toFloat()) }.pointerInput(Unit) { detectTapGestures { } }) {
        if (!visible) return@Box
        val pad = with(den) { 6.dp.toPx() }; val rad = with(den) { 16.dp.toPx() }
        val green = C.brand
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Color(0xB305080A))
            val tl = Offset(r.left - pad, r.top - pad); val sz = Size(r.width + 2 * pad, r.height + 2 * pad)
            drawRoundRect(Color.Black, tl, sz, CornerRadius(rad, rad), blendMode = BlendMode.Clear)
            drawRoundRect(green, tl, sz, CornerRadius(rad, rad), style = Stroke(with(den) { 2.dp.toPx() }))
        }
        val gap = with(den) { 14.dp.toPx() }
        val below = r.center.y < size.height / 2
        val y = if (below) r.bottom + pad + gap else r.top - pad - gap - bh
        val (title, body) = Tour.text(key)
        Column(Modifier.offset { IntOffset(0, y.roundToInt().coerceAtLeast(0)) }.padding(horizontal = 16.dp).fillMaxWidth().onSizeChanged { bh = it.height }
            .clip(RoundedCornerShape(16.dp)).background(Color(0xFFE7EDEF)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = Color(0xFF0E1317), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
            Text(body, color = Color(0xFF2A353D), fontSize = 14.sp, lineHeight = 20.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Tour.KEYS.indices.forEach { j -> Box(Modifier.size(width = 18.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(if (j == i) Color(0xFF0E1317) else Color(0xFF9AA7AF))) }
                }
                TextButton(onClick = { Tour.end(ctx) }) { Text(t("Passer", "Skip"), color = Color(0xFF5B6770), fontWeight = FontWeight.SemiBold) }
                Button(onClick = { Tour.step.value = i + 1 }, shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0E1317), contentColor = Color(0xFFE7EDEF))) {
                    Text(if (i == Tour.KEYS.size - 1) t("Terminer", "Done") else t("Suivant", "Next"), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
