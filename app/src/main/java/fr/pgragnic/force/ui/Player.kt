package fr.pgragnic.force.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import android.view.HapticFeedbackConstants
import android.os.Build
import fr.pgragnic.force.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import fr.pgragnic.force.gl.Body3D
import fr.pgragnic.force.gl.BodyState
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Moteur de la séance guidée : horloge murale (continue même si l'écran s'éteint). */
class Session(val c: Int, val w: Int, val s: String, P: List<Phase>, val voice: Voice) {
    /** étapes de la séance (changent si un exercice est remplacé en cours de séance, Remplace) */
    var P by mutableStateOf(P); private set
    var pi by mutableIntStateOf(0)
    var pt by mutableDoubleStateOf(0.0)
    var run by mutableStateOf(true)
    var done by mutableStateOf(false)
    // séance interrompue, enregistrée avec ce qui a été fait (Philippe, 25 novembre 13 h 55)
    var partial = false
    /** suite d'une séance interrompue : date de la séance d'origine à compléter (Suite) */
    var suiteOf: Long? = null
    val sets = HashMap<String, MutableList<SetRec>>()
    val nsets = Prog.W(w).s
    /** nombre de séries prévues pour un exercice (une de plus pour les zones à travailler) */
    fun nsetsOf(id: String) = P.count { it.k == "work" && it.ex == id }.takeIf { it > 0 } ?: nsets
    val nex = P.count { it.k == "work" && it.set == 1 }
    private var last = SystemClock.elapsedRealtime()
    private var lastCue: String? = null
    /** position dans la séance : durée des étapes avant celle-ci, plus le temps passé dans l'étape en cours (« Fin dans » et barre de la
     *  notification justes après « Précédent », « Suivant » ou une mise en veille ; revue du 12 décembre 2026, B8) */
    val elapsed: Double get() { var e = pt; for (i in 0 until pi) e += P[i].dur; return e }
    /** temps réellement passé en séance (lecteur en marche), pour l'Historique (Philippe, 25 novembre 13 h 47 : « Temps de chaque séance ? ») */
    var runSec = 0.0; internal set
    /** secondes réellement passées par type d'étape (dépense de la séance, B7) */
    val secs = HashMap<String, Double>()
    /** séries réellement faites (« exercice#série ») : une série passée avec « Suivant » sans avoir tourné n'est ni pré-remplie ni
     *  enregistrée (revue du 12 décembre 2026, B2) */
    val ran = HashSet<String>()
    fun didRun(p: Phase) = "${p.ex}#${p.set}" in ran
    /** sauvegarde de la séance en cours (Reprise) : appelé à chaque changement d'étape ; vrai si les étapes elles-mêmes ont changé */
    var onChange: ((Boolean) -> Unit)? = null
    var totalDur by mutableDoubleStateOf(P.sumOf { it.dur }); private set
    /** Pause allongée ou raccourcie de [d] secondes (Philippe, 11 décembre 2026 10 h 19, capture de la pause du goblet squat :
     *  « Ici je dois pouvoir avancer ou reculer le temps »). Seulement pendant une pause ; jamais moins de 5 s au total ni moins d'1 s restante. */
    fun ajuste(d: Double) {
        val p = P[pi]; if (p.k != "rest" && p.k != "switch") return
        val n = maxOf(5.0, pt + 1.0, p.dur + d); totalDur += n - p.dur; p.dur = n
        onChange?.invoke(true)
    }

    /** ressenti choisi pendant la séance, après la dernière série de l'exercice (Philippe, 30 décembre 2026 12 h 06 : « Il faudrait pouvoir
     *  évaluer l'exercice pendant la séance ») ; sinon déduit des répétitions et de la réserve */
    val feels = HashMap<String, String>()
    fun noterRessenti(id: String, v: String) { feels[id] = v; onChange?.invoke(false) }
    fun ressentiAuto(id: String, tgt: Int) = Prog.feelOf(setsFaits(nsetsOf(id), sets[id] ?: emptyList(), { "$id#$it" in ran }, tgt), tgt)
    /** exercices remplacés pendant cette séance : prévu → fait à la place */
    val remplaces = HashMap<String, String>()
    /** l'exercice annoncé peut encore être changé : avant sa première série (« Bloquer le changement ») */
    fun peutChanger(): Boolean { val p = P[pi]; val id = p.ex ?: return false; return p.k == "switch" && ran.none { it.startsWith("$id#") } }
    /** remplace l'exercice annoncé ; la pause repart pour laisser le temps de se préparer */
    fun changer(to: String, nP: List<Phase>) {
        if (!peutChanger()) return
        val old = P[pi].ex!!; val prevu = remplaces.entries.firstOrNull { it.value == old }?.key ?: old
        P = nP; totalDur = nP.sumOf { it.dur }; sets.remove(old)
        if (prevu == to) remplaces.remove(prevu) else remplaces[prevu] = to
        onChange?.invoke(true); enter(pi)
    }

    var started = false; private set
    fun start() { if (started) return; started = true; last = SystemClock.elapsedRealtime(); enter(0) }
    /** Reprise d'une séance sauvegardée (Reprise) : à l'étape [i], [t] secondes passées, en pause et sans annonce. */
    fun resume(i: Int, t: Double) {
        started = true; run = false; last = SystemClock.elapsedRealtime()
        pi = i.coerceIn(0, P.size - 1); pt = t.coerceIn(0.0, P[pi].dur); lastCue = null
        if (P[pi].k == "end") done = true
    }

    /** fin de l'étape en cours : une série allée jusqu'au bout est notée (objectif pré-rempli), sinon rien (B2) */
    fun leave(court: Boolean = false) {
        val p = P.getOrNull(pi) ?: return
        if (p.k != "work" || p.ex == null) return
        if (ranEnough(pt, p.dur)) { ran += "${p.ex}#${p.set}"; slot(p.ex!!, p.set, tgtOf(p)); return }
        // série écourtée avec « Suivant » : carte affichée et série comptée avec les répétitions faites, à corriger dans la carte
        // (Philippe, 23 décembre 2026 12 h 33, à « que faire d'une série terminée plus tôt avec ⏭ ? » : « Afficher la carte quand même (Recommandé) » ;
        // remplace « On ne la compte pas » du 12 décembre) ; aucune répétition faite : série passée, rien de noté
        if (!court) return
        val fait = repsFaites(p.reps, p.m == "time", pt, p.dur); if (fait < 1) return
        ran += "${p.ex}#${p.set}"; slot(p.ex!!, p.set, tgtOf(p)); sets[p.ex!!]!![p.set - 1] = SetRec(fait)
    }

    fun enter(i: Int) {
        pi = i.coerceIn(0, P.size - 1); pt = 0.0
        val p = P[pi]
        if (p.k == "end") { done = true; voice.say(t("Séance terminée. Bravo", "Workout complete. Well done")); onChange?.invoke(false); return }
        val prev = P.getOrNull(pi - 1)
        if (run) when {
            p.k == "work" -> voice.buzz(350)
            (p.k == "rest" || p.k == "switch") && prev?.k == "work" -> voice.buzz(120, 80, 120)
        }
        when (p.k) {
            "switch" -> { voice.beep(1); voice.say((if (p.ei == 0) t("Premier exercice : ", "First exercise: ") else t("Exercice suivant : ", "Next exercise: ")) + tr(p.n) + if (p.chg != null) t(". Change les disques.", ". Change the plates.") else "") }
            "work" -> { voice.beep(2); val c = Prog.cueAt(p, 0.0); lastCue = c?.first
                // la série est annoncée à la fin de la pause ; au départ, seulement le premier repère (« Monte »), sinon « Go »
                val pre = P.getOrNull(pi - 1)?.let { (it.k == "rest" || it.k == "switch") && it.dur > 8 } == true
                voice.say(if (c != null && c.second.isNotBlank()) (if (pre) c.second else (if (p.set == 1) "Go. " else t("Série ${p.set}. ", "Set ${p.set}. ")) + c.second) else if (p.set == 1) "Go" else t("Série ${p.set}", "Set ${p.set}")) }
            "warm" -> { voice.beep(2); voice.say((if (prev?.k == "warm") "" else t("Échauffement. ", "Warm-up. ")) + tr(p.n)) }
            "cool" -> { voice.beep(2); voice.say((if (prev?.k == "cool") "" else t("Retour au calme. ", "Cool-down. ")) + tr(p.n)) }
            "rest" -> { voice.beep(1); voice.say(t("Pause", "Rest")) }
            else -> voice.beep(1)
        }
        onChange?.invoke(false)
    }

    fun tgtOf(p: Phase) = if (p.m == "time") p.dur.toInt() else p.reps
    fun slot(id: String, set: Int, tgt: Int): SetRec {
        val a = sets.getOrPut(id) { mutableListOf() }
        while (a.size < set) a += SetRec(tgt, null)
        return a[set - 1]
    }
    fun setSlot(id: String, set: Int, v: SetRec) { slot(id, set, v.r); sets[id]!![set - 1] = v; onChange?.invoke(false) }

    fun tick() {
        val now = SystemClock.elapsedRealtime()
        var dt = (now - last) / 1000.0; last = now
        if (!run || done) return
        runSec += dt
        if (dt > 2.5) { // rattrapage après mise en veille
            while (dt > 0 && !done) { val p = P[pi]; val rem = max(0.0, p.dur - pt)
                if (dt < rem) { pt += dt; secs[p.k] = (secs[p.k] ?: 0.0) + dt; dt = 0.0 } else { dt -= rem; pt = p.dur; secs[p.k] = (secs[p.k] ?: 0.0) + rem; leave(); quietEnter(pi + 1) } }
            return
        }
        val p = P[pi]; val prev = pt; pt += dt; secs[p.k] = (secs[p.k] ?: 0.0) + dt
        for (s in 3 downTo 1) if (prev < p.dur - s && pt >= p.dur - s) { voice.beep(0); if (p.k != "work") voice.buzz(60) }
        if (p.m == "uni") { val r = (p.dur - Prog.SWAP) / 2 + Prog.SWAP
            for (s in 3 downTo 1) if (prev < r - s && pt >= r - s) voice.beep(0)
            if (prev < r && pt >= r) { voice.beep(2); voice.buzz(350) } }
        // étirements d'un seul côté : changement de côté à mi-temps (Philippe : « Étirement quadriceps n'est que d'un côté »)
        if (p.k == "cool" && Prog.sides(p.pose) && prev < p.dur / 2 && pt >= p.dur / 2) { voice.beep(2); voice.buzz(350); voice.say(t("Change de côté", "Switch sides")) }
        if ((p.k == "rest" || p.k == "switch") && p.dur > 15 && prev < p.dur - 10 && pt >= p.dur - 10) voice.say(t("Dix secondes. Prépare-toi", "Ten seconds. Get ready"))
        P.getOrNull(pi + 1)?.let { nx -> if ((p.k == "rest" || p.k == "switch") && nx.k == "work" && p.dur > 8 && prev < p.dur - 6 && pt >= p.dur - 6)
            voice.say((if (nx.set == 1) t("Première série", "First set") else t("Série ${nx.set}", "Set ${nx.set}")) + if (nx.m == "uni") (if (Prog.uniRight(nx.pose, 0)) t(", côté droit", ", right side") else t(", côté gauche", ", left side")) else "") }
        // repères dits 0,4 s en avance : la boucle tourne toutes les 200 ms et la voix met ~0,3 s à partir (Philippe, 18 novembre 12 h 05 :
        // « Pour le gobelet squat, le tiens est un peu tard ? » — pause d'1 s en bas, « Tiens » entendu presque au moment de remonter)
        if (p.k == "work" && pt < p.dur) { val c = Prog.cueAt(p, minOf(pt + CUE_LEAD, p.dur - 0.01)); if (c != null && c.first != lastCue) { lastCue = c.first; voice.say(c.second) } }
        if (pt >= p.dur) { leave(); enter(pi + 1) }
    }

    private fun quietEnter(i: Int) { val v = voice.on; voice.on = false; enter(i); voice.on = v }

    fun next() { leave(court = true); enter(pi + 1) }
    fun prev() { if (pt > 3 || pi == 0) enter(pi) else { leave(); enter(pi - 1) } }
    fun toggle() { run = !run; last = SystemClock.elapsedRealtime(); if (!run) voice.stop() }

    /** k d'animation, côté et libellé du mouvement en cours. */
    fun anim(): Triple<Double, Boolean, String> {
        val q = P[pi]
        if (q.k == "work") {
            if (q.m == "time") return Triple(0.0, false, t("TIENS", "HOLD"))
            val (h, lt, gap) = if (q.m == "uni") Prog.uniPos(q, pt) else Triple(0, pt, false)
            if (gap) return Triple(0.0, true, t("CHANGE DE CÔTÉ", "SWITCH SIDES"))
            val k = Prog.warp(q.pose, Prog.cycleK(lt, q.tp!!))
            val ph = lt % q.rt; val tp = q.tp
            // alterné : côté du bras levé (jambe tendue au dead bug lesté), même règle que la voix (Prog.altSaidRight, B3)
            val mv = if (q.m == "alt") (if (Prog.altSaidRight(floor(pt / q.rt).toInt(), q.ex)) t("DROITE", "RIGHT") else t("GAUCHE", "LEFT"))
            else if (ph < tp[0]) (if (q.inv) t("DESCENDS", "DOWN") else t("MONTE", "UP")) else if (ph < tp[0] + tp[1]) t("TIENS", "HOLD") else if (ph < tp[0] + tp[1] + tp[2]) (if (q.inv) t("MONTE", "UP") else t("DESCENDS", "DOWN")) else ""
            val side = if (q.m == "uni") (if (Prog.uniRight(q.pose, h)) t("DROIT · ", "RIGHT · ") else t("GAUCHE · ", "LEFT · ")) else ""
            // alterné (bird dog, dead bug, halo) : une répétition sur deux en miroir, du côté annoncé (Philippe : captures du bird dog,
            // « GAUCHE » puis « DROITE » avec le même bras levé)
            val alt = q.m == "alt" && !Prog.altRight(floor(pt / q.rt).toInt())
            return Triple(k, h == 1 || alt, side + mv)
        }
        if (q.k == "warm") {
            // échauffement : les mouvements alternés ou d'un seul côté (bird dog, fente) changent de côté à chaque répétition
            // (Philippe : « Le bird dog à l'échauffement n'est que dans un sens »)
            val tp = q.tp ?: listOf(1.0, 0.0, 1.2, 0.0)
            val other = Prog.alternates(q.pose) && floor(pt / tp.sum().coerceAtLeast(.1)).toInt() % 2 == 1
            return Triple(Prog.cycleK(pt, tp), other, "")
        }
        if (q.k == "cool" && Prog.sides(q.pose)) return Triple(0.0, pt >= q.dur / 2, if (pt >= q.dur / 2) t("CÔTÉ DROIT", "RIGHT SIDE") else t("CÔTÉ GAUCHE", "LEFT SIDE"))
        q.ghostTp?.let { return Triple(Prog.cycleK(pt, it), false, "") }
        return Triple(0.0, false, "")
    }

    /** répétition en cours et objectif (null hors répétitions : maintien, pause, changement de côté) */
    fun repNum(): Pair<Int, Int>? {
        val q = P[pi]; if (q.k != "work" || q.m == "time") return null
        if (q.m == "alt") return min(q.reps * 2, floor(pt / q.rt).toInt() + 1) to q.reps * 2
        val (_, lt, gap) = if (q.m == "uni") Prog.uniPos(q, pt) else Triple(0, pt, false)
        if (gap) return null
        return min(q.reps, floor(lt / q.rt).toInt() + 1) to q.reps
    }
    /** exercice en cours (0 pour l'échauffement) */
    fun exIdx(): Int { for (i in pi downTo 0) if (P[i].ei >= 0) return P[i].ei; return 0 }

    companion object {
        /** une série a vraiment tourné si au moins un tiers de sa durée (3 s au moins) est passé (B2) */
        /** répétitions (ou secondes tenues) faites quand une série est écourtée avec « Suivant », d'après le temps passé */
        fun repsFaites(reps: Int, temps: Boolean, pt: Double, dur: Double) =
            if (temps) floor(pt).toInt() else if (dur <= 0.0) 0 else min(reps, floor(reps * pt / dur + 1e-6).toInt())
        fun ranEnough(pt: Double, dur: Double) = pt >= dur - 0.05 // série écourtée avec « Suivant » jamais comptée (Philippe, 12 décembre 2026 : « On ne la compte pas »)
    }

    fun repTxt(): String {
        val q = P[pi]; if (q.k != "work" || q.m == "time") return ""
        if (q.m == "alt") { val n = floor(pt / q.rt).toInt(); return t("Rép ${min(q.reps * 2, n + 1)}/${q.reps * 2} · alterné", "Rep ${min(q.reps * 2, n + 1)}/${q.reps * 2} · alternating") }
        val (_, lt, gap) = if (q.m == "uni") Prog.uniPos(q, pt) else Triple(0, pt, false)
        if (gap) { val s = kotlin.math.ceil((q.dur - Prog.SWAP) / 2 + Prog.SWAP - pt).toInt()
            return if (Prog.uniRight(q.pose, 1)) t("Côté droit dans $s s", "Right side in $s s") else t("Côté gauche dans $s s", "Left side in $s s") }
        return t("Rép ${min(q.reps, floor(lt / q.rt).toInt() + 1)}/${q.reps}", "Rep ${min(q.reps, floor(lt / q.rt).toInt() + 1)}/${q.reps}")
    }
}

// lecteur épuré (maquette « ③ Lecteur épuré » validée par Philippe : « Ok pour ces écrans ! » ; style épuré bleu vif du 14 novembre :
// « mettre le lecteur de séance au style épuré ») : progression de la séance en haut,
// personnage en grand, un seul gros compteur, trois boutons
@Composable
fun PlayerScreen(ses: Session, onClose: () -> Unit, onEnd: () -> Unit) {
    LaunchedEffect(ses) { ses.start(); while (true) { withFrameNanos { }; ses.tick(); if (ses.done) { onEnd(); break } } }
    val p = ses.P[ses.pi]
    val col = C.phase(p.k)
    // légère vibration à chaque changement d'étape (Philippe, 13 décembre 2026 5 h 56 : « 6. Ok ») : retour haptique de la vue, qui suit
    // le réglage « Vibreur au toucher » du téléphone ; pas en double quand la voix vibre déjà (début de série, pause après une série)
    val view = LocalView.current
    var vu by remember(ses) { mutableIntStateOf(ses.pi) }
    LaunchedEffect(ses.pi) {
        if (ses.pi == vu) return@LaunchedEffect
        vu = ses.pi
        val q = ses.P[ses.pi]; val av = ses.P.getOrNull(ses.pi - 1)
        val dejaVibre = ses.run && (q.k == "work" || ((q.k == "rest" || q.k == "switch") && av?.k == "work"))
        if (!dejaVibre && q.k != "end") view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
    }
    val (k, mir, mv) = ses.anim()
    val ex = ses.exIdx().coerceIn(0, max(0, ses.nex - 1))
    Column(Modifier.fillMaxSize().background(C.bg).padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) { Icon(Icons.Default.Close, fr.pgragnic.force.tr("Fermer"), tint = C.ink) }
            Row(Modifier.weight(1f).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                // exercice en cours rempli au fil des répétitions et des repos (Philippe, 13 novembre : « La barre de progression en haut
                // n'avance au fur et à mesure des répétitions d'exercice »)
                // une part par série : la série en cours se remplit pendant l'effort, la pause garde les séries faites (« Série 2/3 terminée » = 2/3)
                val ids = remember(ses, ex, ses.P) { ses.P.indices.filter { ses.P[it].ei == ex && ses.P[it].k == "work" } }
                val frac = run {
                    if (ids.isEmpty()) 0f else {
                        val done = ids.count { it < ses.pi } + (if (ses.pi in ids && ses.P[ses.pi].dur > 0) min(1.0, ses.pt / ses.P[ses.pi].dur) else 0.0)
                        (done / ids.size).toFloat().coerceIn(0f, 1f)
                    }
                }
                repeat(ses.nex) { i ->
                    val full = i < ex || (i == ex && p.k == "cool")
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(C.chip)) {
                        val f = if (full) 1f else if (i == ex && p.k != "warm") frac else 0f
                        if (f > 0f) Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(C.brand))
                    }
                }
            }
            Text(if (p.k == "warm") t("Échauff.", "Warm-up") else if (p.k == "cool") t("Calme", "Cool") else "${ex + 1} / ${ses.nex}", color = C.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            // fiche de l'exercice en cours (aide contextuelle)
            var info by remember { mutableStateOf<String?>(null) }
            p.ex?.let { xid -> IconButton(onClick = { info = xid }, modifier = Modifier.size(40.dp)) { Icon(Icons.Default.Info, t("Fiche de l'exercice", "Exercise sheet"), tint = C.muted) } }
            info?.let { xid -> ExSheet(xid, null, emptyList(), swap = false) { info = null } }
            // musique de la séance choisie par le coach, sur Spotify (Philippe, 19 décembre 2026 : « Bouton dans le lecteur ») ; seulement les comptes de Spotify.COMPTES
            if (fr.pgragnic.force.Spotify.visible()) {
                val ctx = LocalContext.current; val scope = rememberCoroutineScope(); var att by remember { mutableStateOf(false) }
                IconButton(onClick = {
                    if (att) return@IconButton; att = true
                    val noms = ses.P.mapNotNull { it.ex }.distinct().map { fr.pgragnic.force.tr(Prog.EX[it]?.n ?: it) }
                    val cle = java.time.LocalDate.now().toString() + "|" + noms.joinToString().hashCode()
                    scope.launch {
                        val e = fr.pgragnic.force.Spotify.musique(ctx, cle, noms, max(10, (ses.totalDur / 60).toInt()))
                        att = false
                        android.widget.Toast.makeText(ctx, e ?: t("Musique lancée", "Music started"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                }, modifier = Modifier.size(40.dp)) {
                    if (att) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = C.muted)
                    else Icon(Icons.Default.MusicNote, t("Musique de la séance", "Workout music"), tint = C.muted)
                }
            }
            IconButton(onClick = { ses.voice.on = !ses.voice.on }, modifier = Modifier.size(44.dp)) {
                Icon(if (ses.voice.on) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff, fr.pgragnic.force.tr("Son"), tint = C.muted)
            }
        }
        Text((if (p.k == "switch") (if (p.ei == 0) "PREMIER EXERCICE" else "NOUVEL EXERCICE") else PLAB[p.k] ?: "").let { fr.pgragnic.force.tr(it) },
            color = col, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp, top = 6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(p.n, color = C.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp, letterSpacing = (-0.4).sp, modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 2.dp))
            Changer(ses, p)
        }
        Text(p.det.ifBlank { p.blk }, color = C.muted, fontSize = 14.sp, maxLines = 2, modifier = Modifier.padding(horizontal = 8.dp))
        Box(Modifier.fillMaxWidth().weight(1f).padding(vertical = 10.dp).clip(RoundedCornerShape(22.dp))) {
            val ghost = p.k in listOf("prep", "rest", "switch")
            Body3D(BodyState(pose = p.pose ?: "calf", k = k, mirror = mir, ghost = ghost, nodb = p.nodb || p.pose == null, hl = if (p.k == "prep") null else (p.ex ?: p.pose), ex = p.ex).th(), Modifier.fillMaxSize())
        }
        val prevW = ses.P.getOrNull(ses.pi - 1)
        val left = ceil(max(0.0, p.dur - ses.pt)).toInt()
        val pause = p.k == "rest" || p.k == "switch"
        // chiffres en très grand, lisibles à 2 m (Philippe, 13 décembre 2026 5 h 56 : « 6. Ok » au lecteur pensé pour une main) ;
        // taille fixe en dp : ils sont déjà géants, la grande police du téléphone agrandit les autres textes
        val dens = LocalDensity.current
        val huge = with(dens) { 116.dp.toSp() }; val mid = with(dens) { 84.dp.toSp() }; val unit = with(dens) { 34.dp.toSp() }
        // panneau de la série seulement pendant une pause qui suit une série faite : les étirements s'affichent normalement (B5),
        // une série passée avec « Suivant » n'est pas à noter (B2)
        if (prevW?.k == "work" && pause && prevW.ex != null && ses.didRun(prevW)) {
            SetPanel(ses, prevW)
            // dernière série : la carte porte aussi le ressenti, le compte à rebours est réduit pour garder le personnage visible
            val chrono = if (prevW.set == ses.nsetsOf(prevW.ex!!)) with(dens) { 56.dp.toSp() } else mid
            // changement de disques : lesquels, pas seulement la voix (B4)
            p.chg?.let { Text(it, color = C.warm, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics { contentDescription = t("Reprise dans $left secondes", "Back in $left seconds") },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                Text(t("Reprise dans ", "Back in "), color = col, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 14.dp))
                BigNum("$left", col, chrono)
                Text(" s", color = col, fontSize = unit, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 10.dp))
            }
        } else {
            val rn = ses.repNum()
            Row(Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = if (rn != null) t("Répétition ${rn.first} sur ${rn.second}", "Rep ${rn.first} of ${rn.second}") else t("$left secondes", "$left seconds")
            }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                if (rn != null) {
                    BigNum("${rn.first}", C.ink, huge)
                    Text(" / ${rn.second}", color = C.muted, fontSize = unit, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 16.dp))
                } else BigNum("$left", col, huge)
            }
            val sub = if (mv.isNotBlank()) mv else if (rn == null && ses.repTxt().isNotBlank()) ses.repTxt() else ""
            if (sub.isNotBlank()) Text(sub, color = col, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            val tip = if (pause) (p.chg ?: p.tip) else p.tip
            if (tip.isNotBlank()) Text(tip, color = if (p.chg != null && p.k != "work") C.warm else C.muted, fontSize = 14.sp, textAlign = TextAlign.Center, maxLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }
        LinearProgressIndicator(progress = { (ses.pt / max(1.0, p.dur)).toFloat().coerceIn(0f, 1f) }, color = col, trackColor = C.line, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp).height(6.dp).clip(RoundedCornerShape(3.dp)))
        Text(t("Fin dans ${Prog.fmt(ses.totalDur - ses.elapsed)}", "Ends in ${Prog.fmt(ses.totalDur - ses.elapsed)}"), color = C.muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        // commandes regroupées en bas, à portée du pouce, zones de 56 dp et plus ; ±15 s pendant la pause en cours seulement
        if (pause) Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Ajuste(ses, -15, Modifier.weight(1f)); Ajuste(ses, 15, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            RoundBtn(Icons.Default.SkipPrevious, t("Précédent", "Previous")) { ses.prev() }
            FilledIconButton(onClick = { ses.toggle() }, modifier = Modifier.size(88.dp), shape = CircleShape, colors = IconButtonDefaults.filledIconButtonColors(containerColor = C.brand)) {
                Icon(if (ses.run) Icons.Default.Pause else Icons.Default.PlayArrow, fr.pgragnic.force.tr(if (ses.run) "Pause" else "Reprendre"), tint = C.onBrand, modifier = Modifier.size(40.dp))
            }
            // confirmation avant de terminer une série en cours, chrono en pause le temps de répondre (Philippe, 23 décembre 2026 12 h 41 :
            // « Quand le clique sur ⏭, il faudrait demander confirmation » ; à mes questions : « Seulement pendant une série (Recommandé) »,
            // « Oui, en pause le temps de répondre (Recommandé) ») ; pause, échauffement et étirements : passage direct
            var askNext by remember { mutableStateOf(false) }; var wasRun by remember { mutableStateOf(false) }
            RoundBtn(Icons.Default.SkipNext, t("Suivant", "Next")) {
                if (ses.P[ses.pi].k == "work") { wasRun = ses.run; if (ses.run) ses.toggle(); askNext = true } else ses.next()
            }
            if (askNext) AlertDialog(
                onDismissRequest = { askNext = false; if (wasRun && !ses.run) ses.toggle() },
                title = { Text(t("Terminer la série maintenant ?", "End the set now?")) },
                text = { Text(t("Elle comptera avec les répétitions faites, que tu pourras corriger pendant la pause.", "It will count with the reps done, which you can fix during the rest.")) },
                confirmButton = { TextButton(onClick = { askNext = false; ses.next(); if (wasRun && !ses.run) ses.toggle() }) { Text(t("Terminer la série", "End the set")) } },
                dismissButton = { TextButton(onClick = { askNext = false; if (wasRun && !ses.run) ses.toggle() }) { Text(t("Continuer", "Keep going")) } })
        }
    }
}

/** « Changer » : autre exercice pour cette séance seulement, avant la première série (Philippe, 29 décembre 2026 18 h 21, voir Remplace).
 *  Chrono en pause pendant le choix. */
@Composable
private fun Changer(ses: Session, p: Phase) {
    var ouvert by remember { mutableStateOf(false) }; var wasRun by remember { mutableStateOf(false) }
    val id = p.ex; val ctx = LocalContext.current
    if (id == null || !ses.peutChanger()) return
    TextButton(onClick = { wasRun = ses.run; if (ses.run) ses.toggle(); ouvert = true }, modifier = Modifier.heightIn(min = 48.dp)) {
        Icon(Icons.Default.SwapHoriz, null, tint = C.brand, modifier = Modifier.size(20.dp))
        Text(t("Changer", "Change"), color = C.brand, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
    }
    if (!ouvert) return
    fun fermer() { ouvert = false; if (wasRun && !ses.run) ses.toggle() }
    val st = Store.st.value; val etat = remember { Recup.etat() }
    val choix = remember(id) { Remplace.choix(id, Remplace.ordre(ses.P), etat) }
    AlertDialog(onDismissRequest = { fermer() }, containerColor = C.surface,
        title = { Text(t("Changer d'exercice", "Change exercise"), color = C.ink, fontWeight = FontWeight.Bold) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(if (choix.isEmpty()) t("Aucune variante pour ce muscle avec ton matériel.", "No variation for this muscle with your equipment.")
                else t("À la place de « ${p.n} », pour cette séance seulement :", "Instead of \"${fr.pgragnic.force.tr(p.n)}\", for this workout only:"), color = C.muted, modifier = Modifier.padding(bottom = 6.dp))
            choix.forEach { x ->
                HorizontalDivider(color = C.line)
                Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button) {
                    val nP = Remplace.phases(ses.P, p.ei, x, ses.c, ses.w, ses.s, st, Store.log.value)
                    fermer()
                    if (nP != null) { ses.changer(x, nP); fr.pgragnic.force.SessionService.refresh(ctx) }
                }.padding(vertical = 10.dp), verticalArrangement = Arrangement.Center) {
                    Text(fr.pgragnic.force.tr(Prog.EX[x]!!.n), color = C.ink, fontWeight = FontWeight.SemiBold)
                    Text(fr.pgragnic.force.tr(Prog.load(x, ses.w, st)), color = C.muted, fontSize = 13.sp)
                    Recup.bloque(x, etat)?.let { (m, pct) -> Text(t("${mus(m)} encore en récupération ($pct %)", "${mus(m)} still recovering ($pct%)"), color = C.warm, fontSize = 13.sp) }
                }
            }
        } },
        confirmButton = { TextButton(onClick = { fermer() }) { Text(t("Garder cet exercice", "Keep this exercise"), color = C.brand) } })
}

/** Grand chiffre du lecteur (chiffres à chasse fixe : le compte à rebours ne bouge pas d'une seconde à l'autre). */
@Composable
private fun BigNum(s: String, color: Color, size: androidx.compose.ui.unit.TextUnit) =
    Text(s, color = color, fontSize = size, fontWeight = FontWeight.Bold, lineHeight = size, letterSpacing = (-2).sp, maxLines = 1,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))

@Composable
private fun Ajuste(ses: Session, d: Int, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val desc = if (d > 0) t("Ajouter $d secondes à la pause", "Add $d seconds to the rest") else t("Retirer ${-d} secondes à la pause", "Remove ${-d} seconds from the rest")
    Box(modifier.heightIn(min = 56.dp).clip(RoundedCornerShape(28.dp)).background(C.chip)
        .semantics { contentDescription = desc }.clickable(role = Role.Button) { ses.ajuste(d.toDouble()); fr.pgragnic.force.SessionService.refresh(ctx) }
        .padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
        Text(if (d > 0) "+$d s" else "−${-d} s", color = C.ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.clearAndSetSemantics { })
    }
}

@Composable
private fun RoundBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(64.dp).clip(CircleShape).background(C.chip)) { Icon(icon, label, tint = C.ink, modifier = Modifier.size(30.dp)) }
}

/** Panneau « série par série » affiché pendant la pause qui suit une série. */
@Composable
private fun SetPanel(ses: Session, pw: Phase) {
    val id = pw.ex!!; val tgt = ses.tgtOf(pw); val time = pw.m == "time"
    var cur by remember(id, pw.set) { mutableStateOf(ses.slot(id, pw.set, tgt)) }
    fun upd(v: SetRec) { cur = v; ses.setSlot(id, pw.set, v) }
    Column(Modifier.fillMaxWidth().glam().padding(14.dp)) {
        Text(t("${Prog.EX[id]?.n} · série ${pw.set}/${ses.nsetsOf(id)}  ·  objectif $tgt", "${tr(Prog.EX[id]?.n ?: "")} · set ${pw.set}/${ses.nsetsOf(id)}  ·  goal $tgt") + if (time) " s" else " reps", color = C.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            Text(if (time) t("Secondes tenues", "Seconds held") else if (Prog.EX[id]?.m == "uni") t("Répétitions par côté", "Reps per side") else t("Répétitions faites", "Reps done"), color = C.muted, modifier = Modifier.weight(1f))
            Box(Modifier.size(44.dp).clip(CircleShape).background(C.chip).clickable { upd(cur.copy(r = max(0, cur.r - if (time) 5 else 1))) }, contentAlignment = Alignment.Center) { Text("−", color = C.ink, fontSize = 20.sp) }
            Text("${cur.r}", color = C.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(52.dp), textAlign = TextAlign.Center)
            Box(Modifier.size(44.dp).clip(CircleShape).background(C.chip).clickable { upd(cur.copy(r = min(300, cur.r + if (time) 5 else 1))) }, contentAlignment = Alignment.Center) { Text("+", color = C.ink, fontSize = 20.sp) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
            Column(Modifier.weight(1f)) { Text("Encore possibles", color = C.muted); Text("répétitions en réserve", color = C.muted, fontSize = 11.sp) }
            listOf(0, 1, 2, 3).forEach { v ->
                val on = cur.res != null && min(3, cur.res!!) == v
                Box(Modifier.padding(2.dp).size(44.dp).clip(RoundedCornerShape(12.dp)).background(if (on) C.brand else C.chip),
                    contentAlignment = Alignment.Center) {
                    TextButton(onClick = { upd(cur.copy(res = if (on) null else v)) }, contentPadding = PaddingValues(0.dp)) {
                        Text(if (v == 3) "3+" else "$v", color = if (on) C.onBrand else C.ink, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        // ressenti de l'exercice après sa dernière série, prérempli d'après la réserve et modifiable (Philippe, 30 décembre 2026 : « Après la
        // dernière série (Recommandé) », « Garder les deux (Recommandé) ») ; un choix fait à la main n'est plus changé par la réserve
        if (pw.set == ses.nsetsOf(id)) {
            var choisi by remember(id) { mutableStateOf(ses.feels[id]) }
            val v = choisi ?: remember(cur) { ses.ressentiAuto(id, tgt) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Facile", "Juste bien", "Difficile").forEach { f ->
                    Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(if (f == v) C.brand else C.chip)
                        .semantics { selected = f == v }.clickable(role = Role.RadioButton) { choisi = f; ses.noterRessenti(id, f) }, contentAlignment = Alignment.Center) {
                        Text(tr(f), color = if (f == v) C.onBrand else C.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** avance des repères vocaux (s) */
private const val CUE_LEAD = 0.4
