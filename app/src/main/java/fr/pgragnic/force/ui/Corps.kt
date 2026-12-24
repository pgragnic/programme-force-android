package fr.pgragnic.force.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import fr.pgragnic.force.gl.Body3D
import fr.pgragnic.force.gl.BodyState
import kotlin.math.PI
import kotlin.math.roundToInt

private fun Int.col() = Color(0xFF000000 or this.toLong())

// couleurs de récupération du personnage, reprises telles quelles dans la légende pour qu'elles correspondent (rouge / orange / vert,
// réglées pour la scène claire et la scène sombre)
private const val P_RED = 0xFF4D4D; private const val P_ORANGE = 0xFFA21A; private const val P_GREEN = 0x16C26A
private fun pCol(r: Int, ov: Boolean) = if (ov) Recovery.overCol() else Recovery.recCol(r, P_RED, P_ORANGE, P_GREEN)

/** état en mots, pour ne pas reposer que sur la couleur (lecteurs d'écran, légende) ; seuil « prêt » : au-dessus de 80 % */
private fun etatTxt(r: Int, ov: Boolean) = when {
    ov -> t("surchargé", "overloaded"); r > 80 -> t("prêt", "ready"); r >= 60 -> t("en récupération", "recovering"); else -> t("fatigué", "tired") }

/** « 13 h », « 1 j 5 h » */
private fun dureeTxt(h: Int) = if (h >= 24) t("${h / 24} j ${h % 24} h", "${h / 24} d ${h % 24} h") else "$h h"

/** Onglet Corps : récupération des muscles, de face et de dos. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CorpsScreen() {
    val log by Store.log.collectAsState(); val days by Store.days.collectAsState()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(10 * 60_000L); tick++ } }
    val rv by Store.ver.collectAsState()
    val MU = remember(log, days, tick) { Recovery.muscles(log, days) }
    // muscles déclarés prêts aujourd'hui (« Je me sens prêt ») : rangés avec les muscles prêts, pourcentage estimé gardé
    val prets = remember(log, tick, rv) { Ressenti.muscles(log) }
    // muscle choisi dans la liste : détail, et seul ce muscle en couleur sur les deux vues (demande de Philippe :
    // « Détails pour chaque muscle, en cliquant dessus »)
    var sel by remember { mutableStateOf(Demo.muscle) }
    val colors = remember(MU, C.dark, sel, prets) { Recovery.MUS.filter { sel == null || it == sel }.associateWith { if (it in prets) pCol(100, false) else pCol(MU.R[it]!!, MU.over(it)) } }   // muscle choisi seul en couleur, les autres gris clair
    val st by Store.st.collectAsState(); val gear by GearStore.g.collectAsState()
    // muscle vers lequel faire défiler l'écran (toucher sur le personnage)
    var goTo by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val rowY = remember { mutableStateMapOf<String, Float>() }
    val scroll = rememberScrollState()
    val dens = androidx.compose.ui.platform.LocalDensity.current
    val open = { m: String -> sel = m; goTo = m to ((goTo?.second ?: 0) + 1) }
    // ouverture d'une fiche : on laisse la bulle du personnage s'afficher un instant, puis on fait défiler jusqu'à la ligne du muscle
    LaunchedEffect(goTo) { val g = goTo ?: return@LaunchedEffect; kotlinx.coroutines.delay(600)
        rowY[g.first]?.let { y -> scroll.animateScrollTo((y - with(dens) { 8.dp.toPx() }).toInt().coerceAtLeast(0)) } }
    // prochaine vraie séance possible : même calcul que la carte « Repos aujourd'hui » de l'écran Séance (Recup.reprise), seulement un jour de repos
    val reprise = remember(st, log, days, MU, prets) {
        if (!Recup.jourDeRepos(st, log, days)) null else {
            val ex = Recup.without { Prog.orderEx(st.c, st.s, st.w, st) }.filter { it !in Balance.extraIds || it in Prog.sessEx(st.c, st.s) }
            if (Recup.repos(Recup.plan(st.c, ex))) Recup.reprise(st.c, ex, log, days) else null } }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            H1(t("Corps", "Body"))
            Spacer(Modifier.weight(1f))
            HelpButton("corps")
        }
        // un seul personnage, qu'on fait tourner au doigt ou avec Face / Dos (Philippe, capture du 11 novembre : « Un seul corps suffit
        // puisqu'on peut le tourner »)
        var back by remember { mutableStateOf(false) }
        // bouton allumé selon le côté réellement visible, y compris après une rotation au doigt (capture de Philippe, 13 novembre 20 h 37)
        var shownBack by remember { mutableStateOf(false) }; var viewKey by remember { mutableIntStateOf(0) }
        val onView = remember { { b: Boolean -> shownBack = b } }
        // muscle touché sur le personnage : bulle avec % et temps avant d'être prêt (Philippe, 12 novembre : « Est-ce qu'on pourrait avoir
        // plus de détails que les 3 niveaux actuels des récupération ? », maquette A, « J'aime bien l'option A »), puis sa fiche s'ouvre
        // (améliorations de design, 13 décembre 2026 : « toucher un muscle ouvre sa fiche »)
        var pick by remember { mutableStateOf<Triple<String, Float, Float>?>(null) }
        LaunchedEffect(pick) { if (pick != null) { kotlinx.coroutines.delay(4000); pick = null } }
        val onPick = remember { { n: String?, x: Float, y: Float -> pick = n?.let { Triple(it, x, y) }; if (n != null) open(n) } }
        // résumé du personnage en mots pour les lecteurs d'écran (les couleurs seules ne suffisent pas)
        val desc = remember(MU, L.en) {
            t("Personnage coloré selon la récupération. ", "Figure colored by recovery. ") + Recovery.MUS.sortedBy { MU.R[it]!! }.joinToString(" ; ") { m ->
                fr.pgragnic.force.mus(m) + " " + MU.R[m]!! + " %, " + etatTxt(MU.R[m]!!, MU.over(m)) } }
        // style épuré : le personnage dans une tuile, Face / Dos dessous, légende courte sous la tuile
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(C.stage), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.fillMaxWidth().height(330.dp)) {
                Body3D(BodyState(pose = "calf", k = 0.0, nodb = true, colors = colors, az = if (back) PI.toFloat() else 0f, map = true, onPick = onPick, onView = onView, viewKey = viewKey).th(),
                    Modifier.fillMaxSize().semantics { contentDescription = desc })
                pick?.let { (m, x, y) ->
                    val r = MU.R[m] ?: 100; val h = MU.ready[m] ?: 0
                    val wPx = with(dens) { 150.dp.toPx() }; val maxX = with(dens) { maxWidth.toPx() } - wPx
                    val ox = (x + with(dens) { 14.dp.toPx() }).let { if (it > maxX) x - wPx - with(dens) { 14.dp.toPx() } else it }.coerceAtLeast(0f)
                    val oy = (y - with(dens) { 24.dp.toPx() }).coerceAtLeast(0f)
                    Column(Modifier.offset { androidx.compose.ui.unit.IntOffset(ox.toInt(), oy.toInt()) }.width(150.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(fr.pgragnic.force.mus(m) + " · $r %", color = Color(0xFF111111), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        if (MU.over(m)) Text(t("surchargé, +${Prog.fk(Prog.r1(MU.ex[m]!!))} séries", "overloaded, +${Prog.fk(Prog.r1(MU.ex[m]!!))} sets"), color = Color(0xFFE3141E), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(if (m in prets) t("prêt selon toi", "ready, you say") else if (r > 80) t("prêt à travailler", "ready to train") else t("prêt dans ~", "ready in ~") + dureeTxt(h), color = Color(0xFF555555), fontSize = 12.sp)
                    }
                }
            }
        }
        // Face / Dos sous la tuile (dans la tuile, la zone sous la vue 3D sortait noire sur téléphone virtuel)
        Seg(listOf(t("Face", "Front") to !shownBack, t("Dos", "Back") to shownBack), Modifier.align(Alignment.CenterHorizontally).width(180.dp)) { i -> back = i == 1; viewKey++ }
        // légende courte : les trois couleurs du personnage en mots (et « Surchargé » s'il y en a un) ; muscle choisi : retour à tous les muscles
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            @Composable fun puce(c: Int, s: String) = Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(c.col())); Text(s, color = C.muted, fontSize = 12.sp, modifier = Modifier.padding(start = 5.dp)) }
            puce(P_RED, t("Fatigué", "Tired")); puce(P_ORANGE, t("En récupération", "Recovering")); puce(P_GREEN, t("Prêt (+ de 80 %)", "Ready (80%+)"))
            if (Recovery.MUS.any { MU.over(it) }) puce(Recovery.overCol(), t("Surchargé", "Overloaded"))
        }
        if (sel != null) Box(Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp).clip(RoundedCornerShape(8.dp)).clickable { sel = null }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            Text(t("Seul : ${fr.pgragnic.force.mus(sel!!)} · Tout afficher", "Only: ${fr.pgragnic.force.mus(sel!!)} · Show all"), color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        else Text(t("Touche un muscle pour ouvrir sa fiche", "Tap a muscle to open its details"), color = C.muted, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        // liste complète (Philippe : « Montre tous les exercices y compris ceux à 100% ») : muscles à laisser reposer d'abord,
        // puis les muscles prêts avec la même ligne détaillée ; toucher un muscle ouvre son détail
        val tired = Recovery.MUS.filter { MU.R[it]!! <= 80 && it !in prets }.sortedBy { MU.R[it]!! }; val ready = Recovery.MUS.filter { MU.R[it]!! > 80 || it in prets }.sortedBy { MU.R[it]!! }
        @Composable fun row(m: String) {
            val r = MU.R[m]!!; val ov = MU.over(m); val c = (if (ov) Recovery.overCol(C.rgb(C.danger)) else Recovery.recCol(r, C.rgb(C.danger), C.rgb(C.warm), C.rgb(C.effort))).col(); val h = MU.ready[m] ?: 0
            Column(Modifier.fillMaxWidth().onGloballyPositioned { rowY[m] = it.positionInParent().y }.glam().clickable { sel = if (sel == m) null else m }.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // anneau de récupération façon Apple Fitness, dans la couleur exacte du niveau (plein et rouge vif si surchargé)
                    Box(contentAlignment = Alignment.Center) { Ring(if (ov) 1f else r / 100f, c, 40.dp, 5.dp); Text("$r", color = C.ink, fontWeight = FontWeight.SemiBold, fontSize = 12.sp) }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(fr.pgragnic.force.mus(m), color = C.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (m in prets) t("Prêt selon toi · estimation $r %", "Ready, you say · estimate $r%") else (if (ov) t("Surchargé (+${Prog.fk(Prog.r1(MU.ex[m]!!))} séries) · ", "Overloaded (+${Prog.fk(Prog.r1(MU.ex[m]!!))} sets) · ") else "") +
                            (if (r > 80) t("Prêt à travailler", "Ready to train") else t("Prêt dans ~", "Ready in ~") + dureeTxt(h)), color = C.muted, fontSize = 12.sp)
                    }
                    Icon(if (sel == m) androidx.compose.material.icons.Icons.Default.ExpandLess else androidx.compose.material.icons.Icons.Default.ExpandMore, null, tint = C.muted, modifier = Modifier.padding(start = 6.dp))
                }
                // « Je me sens prêt » : le dernier mot à l'utilisateur (Philippe, 24 décembre 2026 11 h 58)
                if (sel == m && r <= 80) Column(Modifier.padding(top = 8.dp)) {
                    PChip(t("Je me sens prêt", "I feel ready"), m in prets) { Ressenti.set(m, m !in prets) }
                    Text(t("Compté comme prêt pour aujourd'hui, jusqu'à la prochaine séance qui le travaille.", "Counted as ready for today, until the next workout that uses it."), color = C.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                }
                if (sel == m) MuscleDetail(m, log, st, gear, MU.V[m]!!, MU.tot)
            }
        }
        // à ménager : frise des 48 h retirée (Philippe, 14 décembre 2026 12 h 33 : « On enlève la timeline ») ; tous les muscles affichés,
        // sans bouton « Voir les … » / « Réduire » (Philippe, 18 décembre 2026 20 h 26 : « Ici, enlève le bouton réduire et affiche tout »)
        Cap(if (tired.isNotEmpty()) t("À ménager", "Go easy on") else t("Tous tes muscles sont prêts", "All your muscles are ready"), Modifier.padding(top = 6.dp))
        // jour de repos : prochaine vraie séance possible (repère bleu de l'ancienne frise, gardé en une ligne)
        if (reprise != null) Text(t("Prochaine séance possible : ", "Next workout possible: ") + Recup.quand(reprise), color = C.brand, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        tired.forEach { row(it) }
        // les muscles prêts ont leur propre titre, plus sous « À ménager » (Philippe, 10 décembre 2026 9 h 47 : « 2. Ok »)
        if (tired.isNotEmpty() && ready.isNotEmpty()) Cap(t("Prêts à travailler", "Ready to train"), Modifier.padding(top = 6.dp))
        ready.forEach { row(it) }
    }
}

/** Couleurs de la scène 3D selon le thème. */
fun BodyState.th() = copy(bg = C.rgb(C.stage), ground = C.rgb(C.stage2), mat = C.rgb(C.stage3), db = C.rgb(C.effort), base = C.rgb(C.mrest), acc = C.rgb(C.mhot))

/** « (séance 2/4) » ou « (séance en plus) » : numéro de la séance dans sa semaine, comme dans l'Historique, sans la lettre
 *  (revue du 12 décembre 2026, C8). Anciens cycles de 8 semaines : même calcul. */
private fun seanceTxt(e: Entry, log: List<Entry>): String {
    val n = Prog.rang(e, log); val per = GearStore.g.value.perWeek
    return if (n > per) t(" (séance en plus)", " (extra workout)") else t(" (séance $n/$per)", " (workout $n/$per)")
}

/** Détail d'un muscle : dernier travail, exercices des 7 derniers jours, exercices prévus cette semaine. */
@Composable
private fun MuscleDetail(m: String, log: List<Entry>, st: Settings, gear: Gear, v: Double, tot: Double) {
    val now = System.currentTimeMillis(); val fmt = java.time.format.DateTimeFormatter.ofPattern("EEE d", fr.pgragnic.force.L.loc)
    fun role(id: String) = Prog.MAP[id]?.get(m) ?: 0.0
    val recent = log.filter { now - it.d <= 7 * 864e5 }.sortedByDescending { it.d }.flatMap { e -> e.ex.filter { role(it.id) > 0 }.map { e to it } }
    val last = log.filter { e -> e.ex.any { role(it.id) >= .3 } }.maxByOrNull { it.d }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(10.dp)).background(C.bg).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (v > 0) Text(t("${Prog.fk(v)} séries ces 7 derniers jours · ${(100 * v / tot).roundToInt()} % du volume", "${Prog.fk(v)} sets in the last 7 days · ${(100 * v / tot).roundToInt()}% of volume"), color = C.muted, fontSize = 12.sp)
        // jours du calendrier, pas tranches de 24 h (Philippe, 2 décembre 2026 : séance C de la veille au soir affichée « aujourd'hui »)
        Text(last?.let { e -> val z = java.time.ZoneId.systemDefault()
            val d = java.time.temporal.ChronoUnit.DAYS.between(java.time.Instant.ofEpochMilli(e.d).atZone(z).toLocalDate(), java.time.LocalDate.now(z)).toInt(); t("Dernier travail : ", "Last worked: ") + (if (d == 0) t("aujourd'hui", "today") else if (d == 1) t("hier", "yesterday") else t("il y a $d jours", "$d days ago")) + seanceTxt(e, log) }
            ?: t("Pas encore travaillé.", "Not worked yet."), color = C.ink, fontSize = 13.sp)
        if (recent.isNotEmpty()) {
            Text(t("7 derniers jours", "Last 7 days"), color = C.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            recent.forEach { (e, x) ->
                val n = if (x.sets.isNotEmpty()) x.sets.size else 3
                val d = java.time.Instant.ofEpochMilli(e.d).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(fmt)
                Text("$d · ${fr.pgragnic.force.tr(Prog.EX[x.id]?.n ?: x.n)} · $n × ${x.done}" + (if (x.kg > 0) " · ${Prog.loadTxt(x.id, x.kg)}" else "") +
                    (if (role(x.id) >= .7) "" else t(" · secondaire", " · secondary")), color = C.ink, fontSize = 13.sp)
            }
        }
        val wk = Prog.week(st.c, gear)
        val todo = wk.keys.sorted().mapNotNull { s -> wk[s]!!.filter { role(it) >= .3 }.takeIf { it.isNotEmpty() }?.let { s to it } }
        if (todo.isNotEmpty()) {
            Text(t("Au programme", "In your program"), color = C.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            todo.forEach { (s, ids) ->
                Text(Recup.titre(Prog.orderEx(st.c, s, st.w, st)) + " : " + ids.joinToString(", ") { id -> fr.pgragnic.force.tr(Prog.EX[id]?.n ?: id) + if (role(id) >= .7) "" else t(" (secondaire)", " (secondary)") }, color = C.ink, fontSize = 13.sp)
            }
        }
    }
}
