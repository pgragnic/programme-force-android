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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.*

// Réglages et ses sous-pages (séparé de Screens.kt le 3 décembre 2026, Philippe : « 4. Ok pour découpage »)
// ---------------- Réglages ----------------
// Infos devient « Réglages » : une liste courte et des sous-pages (maquette « ① Réglages » validée par Philippe : « Ok pour ces écrans ! »)
/** sous-page ouverte de Réglages ; gardée en dehors de l'écran pour y revenir après la modification du matériel ou du profil */
val regSub = mutableStateOf<String?>(null)

@Composable
fun ReglagesScreen() {
    var sub by regSub
    if (sub != null) {
        androidx.activity.compose.BackHandler { sub = null }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable { sub = null }.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ChevronLeft, null, tint = C.muted); Text(t("Réglages", "Settings"), color = C.muted, fontWeight = FontWeight.SemiBold)
            }
            H1(REG.first { it.k == sub }.t())
            when (sub) {
                "prog" -> ProgrammePage()
                "exercices" -> ExercicesPage()
                "rappels" -> RappelPanel()
                "coach" -> CoachSettingsPage()
                "compte" -> { AccountPanel(); ExportPanel() }
                "affichage" -> ThemePanel()
                "avis" -> FeedbackPanel()
                else -> {
                    Panel {
                        Text(t("Visite guidée", "Guided tour"), color = C.ink, fontWeight = FontWeight.Bold)
                        Text(t("Les bulles d'aide du premier lancement, à revoir quand tu veux.", "The first-launch help bubbles, to watch again whenever you like."), color = C.muted, style = Ty.legende)
                        TextButton(onClick = { sub = null; Tour.start() }) { Text(t("Revoir la visite guidée", "Watch the tour again"), color = C.brand, fontWeight = FontWeight.Bold) }
                    }
                    NewsPanel(); LegalPanel()
                    Panel {
                        Text("Comment ça marche", color = C.ink, fontWeight = FontWeight.Bold)
                        Text(t("Un programme sans fin, de 3 à 6 séances par semaine selon ton choix, adaptées à ton matériel et à la récupération de tes muscles : chaque jour, l'appli propose la séance qui les ménage le mieux. Toutes les 4 semaines, un bilan change les exercices seulement si besoin. Pendant chaque pause, note les répétitions faites et combien tu aurais encore pu en faire : la charge monte quand c'est réussi plusieurs fois, et baisse après deux échecs.", "A program that never ends, 3 to 6 workouts a week as you choose, adapted to your equipment and to your muscles' recovery: each day, the app suggests the workout that spares them best. Every 4 weeks, a review changes exercises only if needed. During each rest, log the reps you did and how many more you could have done: the load goes up after several successes and down after two misses."), color = C.muted)
                        Text(t("Version ${BuildConfig.VERSION_NAME}. Personnage : MakeHuman (domaine public, CC0). Muscles : atlas BodyParts3D, © The Database Center for Life Science (CC BY-SA 2.1 JP).", "Version ${BuildConfig.VERSION_NAME}. Character: MakeHuman (public domain, CC0). Muscles: BodyParts3D atlas, © The Database Center for Life Science (CC BY-SA 2.1 JP)."), color = C.muted, style = Ty.legende)
                    }
                }
            }
        }
        return
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val user by Store.user.collectAsState(); val g by GearStore.g.collectAsState(); val sync by Store.sync.collectAsState()
    val rem = remember(sub) { Reminder.get(ctx) }
    fun subOf(k: String): String = when (k) {
        "prog" -> t("Matériel, charges, santé, profil, durée", "Equipment, loads, health, profile, length")
        "rappels" -> if (rem.on) t("LMMJVSD", "MTWTFSS").filterIndexed { i, _ -> (rem.days shr i) and 1 == 1 } + " · ${rem.h} h ${rem.m.toString().padStart(2, '0')}" else t("Désactivés", "Off")
        "compte" -> if (user != null) user!! else t("Non connecté · sauvegarde en ligne", "Not signed in · online backup")
        "affichage" -> (when (C.mode) { "light" -> t("Thème clair", "Light theme"); "dark" -> t("Thème sombre", "Dark theme"); else -> t("Thème du téléphone", "Phone theme") }) + " · " +
            when (fr.pgragnic.force.L.mode) { "fr" -> "Français"; "en" -> "English"; else -> t("Langue du téléphone", "Phone language") }
        "avis" -> t("Une idée, un souci ?", "An idea, a problem?")
        "coach" -> t("Ce que sait le coach, ton, rappels, données envoyées", "What the coach knows, tone, reminders, data sent")
        "exercices" -> t("Tous les exercices, séances à venir, charges", "All exercises, upcoming workouts, loads")
        else -> t("Nouveautés, version, confidentialité", "What's new, version, privacy")
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { H1(t("Réglages", "Settings"), Modifier.weight(1f)); HelpButton("reglages") }
        // encarts groupés façon Apple Fitness, icônes de couleur (choix de Philippe du 14 novembre, 11 h 15)
        listOf(REG.take(6), REG.drop(6)).forEach { grp ->
            Column(Modifier.fillMaxWidth().glam()) {
                grp.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = C.line, thickness = .5.dp, modifier = Modifier.padding(start = 54.dp))
                    Row(Modifier.fillMaxWidth().clickable { sub = r.k }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(C.s.surfaceContainerLow), contentAlignment = Alignment.Center) { Icon(r.ic, null, tint = C.ink, modifier = Modifier.size(20.dp)) }
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(r.t(), color = C.ink, style = Ty.texte, fontWeight = FontWeight.SemiBold)
                            Text(subOf(r.k), color = C.muted, style = Ty.legende, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                        Icon(Icons.Default.ChevronRight, null, tint = C.muted)
                    }
                }
            }
        }
        if (user != null && sync.isNotBlank()) Text(sync, color = C.muted, style = Ty.legende, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text("UpRep ${BuildConfig.VERSION_NAME}", color = C.muted, style = Ty.legende, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

class RegItem(val k: String, val fr: String, val en: String, val ic: androidx.compose.ui.graphics.vector.ImageVector, val c: Long = 0) { fun t() = t(fr, en); val col get() = if (c == 0L) C.brand else Color(c) }
val REG = listOf(
    RegItem("prog", "Mon programme", "My program", Icons.Default.FitnessCenter),
    RegItem("exercices", "Exercices", "Exercises", Icons.Default.List, 0xFF30D158),
    RegItem("coach", "Coach", "Coach", Icons.Default.AutoAwesome),
    RegItem("rappels", "Rappels", "Reminders", Icons.Default.NotificationsNone, 0xFFFF453A),
    RegItem("compte", "Compte et sauvegarde", "Account and backup", Icons.Default.CloudDone, 0xFF0A84FF),
    RegItem("affichage", "Affichage", "Display", Icons.Default.DarkMode, 0xFF8E8E93),
    RegItem("avis", "Donner mon avis", "Send feedback", Icons.Default.ChatBubbleOutline, 0xFF30D158),
    RegItem("apropos", "À propos et confidentialité", "About and privacy", Icons.Default.Info, 0xFF8E8E93))

/** Sous-page « Mon programme » : tout ce qui change les séances. */
@Composable
fun ProgrammePage() {
    val ctx0 = androidx.compose.ui.platform.LocalContext.current; fun ctxOf() = ctx0
    val g by GearStore.g.collectAsState(); val st by Store.st.collectAsState()
    val names = remember { Prog.raw["EQ"]?.jsonArray?.flatMap { s -> s.jsonArray[1].jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content } }?.toMap() ?: emptyMap() }
    Text(t("Tout ce qui change tes séances, au même endroit. Une modification met le programme à jour.", "Everything that shapes your workouts, in one place. Any change updates your program."), color = C.muted, style = Ty.legende)
    val rows = listOf(
        // « Tes charges » fusionné dans « Mon matériel » (Philippe, 4 décembre 2026 1 h 49 : « A. Fusionner ») : les poids suivent le matériel
        t("Mon matériel", "My equipment") to (listOf(g.items.mapNotNull { names[it]?.let { n -> tr(n) } }.ifEmpty { listOf(t("Poids du corps seulement", "Bodyweight only")) }.joinToString(" · ")) + listOfNotNull(
            if ("db" in g.items) (if (g.dbMode == "fixed") t("Haltères ", "Dumbbells ") + g.fixed.joinToString(", ") { Prog.fk(it) } + " kg" else t("Haltères jusqu'à ${Prog.fk(g.dbWeights().last())} kg", "Dumbbells up to ${Prog.fk(g.dbWeights().last())} kg")) else null,
            if ("kb" in g.items) "Kettlebell " + g.kbs.joinToString(", ") { Prog.fk(it) } + " kg" else null,
            if ("barbell" in g.items) t("Barre jusqu'à ${Prog.fk(g.bbWeights().last())} kg", "Barbell up to ${Prog.fk(g.bbWeights().last())} kg") else null).joinToString(" · ")).filter { it.isNotBlank() }.joinToString(" · "),
        t("Ta santé", "Your health") to (if (g.limits.isEmpty()) t("Aucune zone à ménager", "No area to protect") else t("À ménager : ", "Protect: ") + Gear.LIMITS.filter { it.first in g.limits }.joinToString(", ") { tr(it.second) }),
        t("Ton profil", "Your profile") to listOfNotNull(g.height?.let { "$it cm" }, g.age()?.let { t("$it ans", "$it years old") }, when (g.sex) { "m" -> t("homme", "male"); "f" -> t("femme", "female"); else -> null }, g.bw?.let { "${Prog.fk(it)} kg" })
            .ifEmpty { listOf(t("Taille, sexe, âge, poids", "Height, sex, age, weight")) }.joinToString(" · "))
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(RAYON_CARTE.dp)).background(C.surface).border(1.dp, C.line, RoundedCornerShape(RAYON_CARTE.dp))) {
        rows.forEachIndexed { i, (h, d) ->
            Row(Modifier.fillMaxWidth().clickable { Demo.setupStep = listOf(0, 2, 3)[i]; setupOpen.value = true }.padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(h, color = C.ink, fontWeight = FontWeight.Bold, style = Ty.texte)
                    Text(d, color = C.muted, style = Ty.legende, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Icon(Icons.Default.ChevronRight, null, tint = C.muted)
            }
            if (i < rows.size - 1) HorizontalDivider(color = C.line)
        }
    }
    Panel {
        Text(t("Séances par semaine", "Workouts per week"), color = C.ink, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(3, 4, 5, 6).forEach { n -> val on = g.perWeek == n
                Text("$n", color = if (on) C.bg else C.ink, style = Ty.texte, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) C.ink else C.bg).selectable(selected = on, role = Role.RadioButton) { GearStore.save(ctxOf(), g.copy(perWeek = n)) }.padding(vertical = 10.dp)) }
        }
        Text(t("La semaine du programme avance chaque lundi. La prochaine séance est choisie pour laisser récupérer les muscles déjà travaillés.",
            "The program week moves on every Monday. Your next workout is picked to let recently worked muscles recover."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 6.dp))
    }
    SemainePanel(st, g)
    DureePanel()
    BlocsPanel()
    AvantBrasPanel()
    Panel {
        Text(t("Pause entre séries", "Rest between sets"), color = C.ink, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            // pause choisie par exercice ; ce réglage la décale (Philippe, 1er décembre 2026 : « 1. B »), gardé en secondes (30, 45, 60) pour le compte
            listOf(Triple(30, "Courte", "Short"), Triple(45, "Normale", "Normal"), Triple(60, "Longue", "Long")).forEach { (r, fr, en) -> val on = Prog.restLevel(st.rest) == Prog.restLevel(r)
                Text(t(fr, en), color = if (on) C.bg else C.ink, style = Ty.legende, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) C.ink else C.bg).selectable(selected = on, role = Role.RadioButton) { Store.setSettings { it.rest = r } }.padding(vertical = 10.dp)) }
        }
        // texte selon le réglage choisi (Philippe, 13 décembre 2026 12 h 24 : « Pour les pauses entre séries, le texte est tout le temps le même »)
        val pG = Prog.pauseOf("_gros", st.rest); val pI = Prog.pauseOf("curl", st.rest); val pA = Prog.pauseOf("plank", st.rest)
        Text(t("Avec ce réglage : $pG s pour les gros exercices, $pI s pour les exercices d'un seul muscle, $pA s pour le gainage et les abdos.",
            "With this setting: $pG s for big lifts, $pI s for single-muscle moves, $pA s for core."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 6.dp))
    }
    ProgressionPanel(st)
}

/** Semaine et cycle du programme, réglables à la main (déplacés de « Changer » de la carte Séance : Philippe, 4 décembre 2026 1 h 26, « Ok »).
 *  Sert surtout à corriger si la semaine affichée n'est pas la bonne. */
@Composable
fun SemainePanel(st: Settings, g: Gear) {
    val log by Store.log.collectAsState(); val W = Prog.W(st.w)
    Panel {
        Text(t("Semaine du programme", "Program week"), color = C.ink, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            // programme sans fin : les 4 semaines du bloc en cours ; ancien cycle : les 8 semaines
            val first = if (st.w < Prog.LEGACY) 0 else st.w - Prog.idx(st.w)
            (0 until Prog.blockLen(st.w)).forEach { k ->
                val w = first + k
                val n = log.count { it.c == st.c && it.w == w }.coerceAtMost(g.perWeek)
                WeekChip(k, n, st.w == w, Modifier.weight(1f), g.perWeek) { Store.setSettings { it.w = w } }
            }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            (1..2).forEach { c -> PChip("Cycle $c", st.c == c) { Store.setSettings { it.c = c } } }
            Text(if (st.c % 2 == 0) t("variantes", "variations") else t("exercices de base", "base exercises"), color = C.muted, style = Ty.legende)
        }
        Text(Prog.weekLabel(st.w) + " · " + t("${W.s} séries × ${W.r} reps · tempo ${W.tp.take(3).joinToString("-") { Prog.fk(it) }}", "${W.s} sets × ${W.r} reps · tempo ${W.tp.take(3).joinToString("-") { Prog.fk(it) }}"),
            color = C.ink, fontWeight = FontWeight.Bold, style = Ty.legende, modifier = Modifier.padding(top = 10.dp))
        Text(W.note, color = C.muted, style = Ty.legende)
        Text(t("L'appli choisit chaque jour la séance qui ménage le mieux tes muscles et l'adapte. À changer seulement si la semaine affichée n'est pas la bonne.",
            "The app picks the workout that best spares your muscles each day and adapts it. Change this only if the week shown is wrong."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Séances réussies avant une hausse de charge, par groupe (Philippe, 14 novembre 2026 : « Est-ce qu'on peut prévoir que ce soit paramétrable ? »). */
@Composable
fun ProgressionPanel(st: Settings) {
    Panel {
        Text(t("Montée des charges", "Load increases"), color = C.ink, fontWeight = FontWeight.Bold)
        Text(t("Nombre de séances réussies avant d'ajouter du poids. Plus le chiffre est grand, plus la progression est prudente. Isolation des bras et des épaules (oiseau, élévations latérales, curls, extensions triceps) : une répétition de plus à chaque séance réussie, de 12 à 15, puis du poids et retour à 12.",
            "Successful sessions before adding weight. The higher the number, the more cautious the progression. Arm and shoulder isolation (reverse fly, lateral raises, curls, triceps extensions): one more rep after each successful session, from 12 to 15, then more weight and back to 12."), color = C.muted, style = Ty.legende)
        listOf(Triple(t("Jambes", "Legs"), t("squats, fentes, mollets, et le rowing un bras appuyé", "squats, lunges, calves, plus the supported one-arm row"), "leg"),
            Triple(t("Bas du dos", "Lower back"), t("soulevés de terre, rowings penchés, développé debout, swing", "deadlifts, bent-over rows, standing press, swing"), "back"),
            Triple(t("Haut du corps et le reste", "Upper body and the rest"), t("pompes et développés couchés, épaules, bras, gainage", "push-ups and floor presses, shoulders, arms, core"), "top")).forEach { (n, ex, k) ->
            val cur = when (k) { "leg" -> st.upLeg; "back" -> st.upBack; else -> st.upTop }
            Text(n, color = C.ink, fontWeight = FontWeight.SemiBold, style = Ty.texte, modifier = Modifier.padding(top = 10.dp))
            Text(ex, color = C.muted, style = Ty.legende)
            Row(Modifier.fillMaxWidth().padding(top = 6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { v -> val on = cur == v
                    Text("$v", color = if (on) C.bg else C.ink, style = Ty.legende, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(if (on) C.ink else C.bg)
                            .selectable(selected = on, role = Role.RadioButton) { Store.setSettings { when (k) { "leg" -> it.upLeg = v; "back" -> it.upBack = v; else -> it.upTop = v } } }.padding(vertical = 10.dp)) }
            }
        }
        Text(t("Une séance « Facile » avec l'objectif atteint compte double. Le plafond de hausse par semaine s'applique toujours.",
            "An \"Easy\" session with the target reached counts double. The weekly increase cap still applies."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 8.dp))
    }
}

/** Compte et sauvegarde en ligne. */
@Composable
fun AccountPanel(welcome: Boolean = false) {
    val user by Store.user.collectAsState()
    var email by remember { mutableStateOf("") }; var pw by remember { mutableStateOf("") }; var pw2 by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }; var create by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }; val scope = rememberCoroutineScope()
    val change = t("Mot de passe changé", "Password changed")
        Panel {
            if (!welcome) Text("Compte et sauvegarde en ligne", color = C.ink, fontWeight = FontWeight.Bold)
            // écran d'accueil : Google d'abord (le plus simple), puis l'e-mail
            if (welcome && user == null && Store.googleReady) {
                val act0 = androidx.compose.ui.platform.LocalContext.current
                Button(onClick = { scope.launch { msg = Store.signInGoogle(act0) } }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text(t("Continuer avec Google", "Continue with Google"), fontWeight = FontWeight.Bold) }
                Text(t("ou avec ton e-mail", "or with your email"), color = C.muted, style = Ty.legende, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            val rec by Store.recovery.collectAsState()
            if (rec) {
                // arrivée par le lien « mot de passe oublié »
                var np by remember { mutableStateOf("") }
                // œil pour afficher ou masquer, comme à la connexion (Philippe, 30 décembre 2026 12 h 32 : « Il faudrait pouvoir afficher le mot de passe »)
                // et champ de confirmation, comme à la création de compte (12 h 32 : « Et le confirmer »)
                var voir by remember { mutableStateOf(false) }; var np2 by remember { mutableStateOf("") }
                OutlinedTextField(np, { np = it }, label = { Text(t("Nouveau mot de passe", "New password")) }, singleLine = true,
                    visualTransformation = if (voir) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { IconButton(onClick = { voir = !voir }) { Icon(if (voir) Icons.Default.VisibilityOff else Icons.Default.Visibility, fr.pgragnic.force.tr(if (voir) "Masquer le mot de passe" else "Afficher le mot de passe")) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(np2, { np2 = it }, label = { Text("Confirmer le mot de passe") }, singleLine = true,
                    visualTransformation = if (voir) VisualTransformation.None else PasswordVisualTransformation(),
                    isError = np2.isNotEmpty() && np2 != np, supportingText = { if (np2.isNotEmpty() && np2 != np) Text("Les deux mots de passe sont différents") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                Button(onClick = { scope.launch { msg = when {
                        np.length < 6 -> t("6 caractères minimum.", "At least 6 characters.")
                        np != np2 -> "Les deux mots de passe sont différents."
                        else -> Store.newPassword(np) ?: change } } },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(t("Enregistrer le mot de passe", "Save password")) }
            }
            if (user != null) {
                Text(t("Connecté : $user", "Signed in: $user"), color = C.muted)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Store.sync.collectAsState().value, color = C.muted, style = Ty.legende, modifier = Modifier.weight(1f))
                    TextButton(onClick = { Store.pull() }) { Text("Actualiser", style = Ty.legende) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { scope.launch { Store.signOut() } }, contentPadding = PaddingValues(0.dp)) { Text("Se déconnecter", color = C.muted) }
                    Spacer(Modifier.weight(1f))
                    var armDel by remember { mutableStateOf(false) }
                    TextButton(onClick = { if (!armDel) armDel = true else scope.launch { msg = Store.deleteAccount(); armDel = false } }, contentPadding = PaddingValues(0.dp)) {
                        Text(if (armDel) "Confirmer : tout effacer" else "Supprimer mon compte", color = C.danger)
                    }
                }
                Text("La suppression efface définitivement ton compte et toutes tes données, en ligne et sur ce téléphone.", color = C.muted, style = Ty.legende)
                // succès en gris, erreurs en rouge
                msg?.let { Text(it, color = if (it == change) C.muted else C.danger, style = Ty.legende) }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    PChip("J'ai un compte", !create) { create = false; msg = null }
                    PChip("Créer un compte", create) { create = true; msg = null }
                }
                OutlinedTextField(email, { email = it }, label = { Text("E-mail") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                val eye = @Composable { IconButton(onClick = { show = !show }) { Icon(if (show) Icons.Default.VisibilityOff else Icons.Default.Visibility, fr.pgragnic.force.tr(if (show) "Masquer le mot de passe" else "Afficher le mot de passe")) } }
                OutlinedTextField(pw, { pw = it }, label = { Text("Mot de passe") }, singleLine = true, trailingIcon = eye,
                    visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                if (create) {
                    OutlinedTextField(pw2, { pw2 = it }, label = { Text("Confirmer le mot de passe") }, singleLine = true, trailingIcon = eye,
                        visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                        isError = pw2.isNotEmpty() && pw2 != pw, supportingText = { if (pw2.isNotEmpty() && pw2 != pw) Text("Les deux mots de passe sont différents") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth())
                    Text("6 caractères minimum.", color = C.muted, style = Ty.legende)
                }
                Button(onClick = {
                    msg = when {
                        email.isBlank() || pw.isEmpty() -> "Renseigne l'e-mail et le mot de passe."
                        create && pw.length < 6 -> "Le mot de passe doit faire au moins 6 caractères."
                        create && pw != pw2 -> "Les deux mots de passe sont différents."
                        else -> { scope.launch { msg = Store.signIn(email.trim(), pw, create) ?: "Connecté" }; "…" }
                    }
                }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(if (create) "Créer le compte" else "Se connecter") }
                if (!create) TextButton(onClick = { scope.launch { msg = if (email.isBlank()) t("Renseigne ton e-mail.", "Enter your email.") else Store.resetPassword(email.trim()) } }, contentPadding = PaddingValues(0.dp)) {
                    Text(t("Mot de passe oublié ?", "Forgot password?"), color = C.muted, style = Ty.legende)
                }
                if (Store.googleReady && !welcome) {
                    val act = androidx.compose.ui.platform.LocalContext.current
                    OutlinedButton(onClick = { scope.launch { msg = Store.signInGoogle(act) } }, modifier = Modifier.fillMaxWidth()) { Text(t("Continuer avec Google", "Continue with Google"), fontWeight = FontWeight.Bold) }
                }
                msg?.let { Text(it, color = C.muted, style = Ty.legende) }
            }
        }
}

@Composable
fun Soon(title: String, txt: String) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        H1(title)
        Panel(Modifier.padding(top = 12.dp)) { Text(txt, color = C.muted) }
    }
}

/** Rappel de séance : jours et heure. */
@Composable
fun RappelPanel() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var c by remember { mutableStateOf(Reminder.get(ctx)) }
    val perm = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    fun upd(n: Reminder.Cfg) { c = n; Reminder.set(ctx, n); Store.devChanged() }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Rappel de séance", color = C.ink, fontWeight = FontWeight.Bold)
                Text(if (c.on) t("Notification à ${c.h} h ${c.m.toString().padStart(2, '0')} les jours cochés, sauf si tu t'es déjà entraîné ce jour-là", "Notification at ${c.h}:${c.m.toString().padStart(2, '0')} on the selected days, unless you already trained that day") else "Désactivé", color = C.muted, style = Ty.legende)
            }
            Switch(c.on, { on ->
                if (on && android.os.Build.VERSION.SDK_INT >= 33) runCatching { perm.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
                upd(c.copy(on = on))
            })
        }
        if (c.on) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                t("LMMJVSD", "MTWTFSS").forEachIndexed { i, l ->
                    val on = (c.days shr i) and 1 == 1
                    // TalkBack : nom complet du jour et case cochée ou non, au lieu de « M », « M » (revue du 12 décembre 2026, E6)
                    val jour = java.time.DayOfWeek.of(i + 1).getDisplayName(java.time.format.TextStyle.FULL, L.loc)
                    Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).background(if (on) C.ink else C.bg)
                        .toggleable(value = on, role = Role.Checkbox) { upd(c.copy(days = c.days xor (1 shl i))) }.semantics { contentDescription = jour }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                        Text(l.toString(), color = if (on) C.bg else C.muted, fontWeight = FontWeight.Bold, modifier = Modifier.clearAndSetSemantics { })
                    }
                }
            }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Heure", color = C.muted, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { upd(c.copy(h = (c.h + 23) % 24)) }) { Text("−") }
                Text("${c.h} h ${c.m.toString().padStart(2, '0')}", color = C.ink, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp).clickable { upd(c.copy(m = (c.m + 15) % 60)) })
                OutlinedButton(onClick = { upd(c.copy(h = (c.h + 1) % 24)) }) { Text("+") }
            }
            Text("Touche les minutes pour avancer de 15 min.", color = C.muted, style = Ty.legende)
        }
    }
}

@Composable
fun ThemePanel() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Panel {
        Text("Langue", color = C.ink, fontWeight = FontWeight.Bold)
        val langs = listOf("auto" to "Comme le téléphone", "fr" to "Français", "en" to "English")
        Seg(langs.map { (m, tx) -> tr(tx) to (fr.pgragnic.force.L.mode == m) }, Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp), check = false, small = true) { i -> fr.pgragnic.force.L.save(ctx, langs[i].first); Store.devChanged() }
        Text("Apparence", color = C.ink, fontWeight = FontWeight.Bold)
        val modes = listOf("auto" to "Comme le téléphone", "light" to "Clair", "dark" to "Sombre")
        Seg(modes.map { (m, tx) -> tr(tx) to (C.mode == m) }, Modifier.fillMaxWidth().padding(top = 8.dp), check = false, small = true) { i -> C.save(ctx, modes[i].first); Store.devChanged() }
        // Material You (Philippe, 14 novembre : indigo par défaut + option « Couleurs du fond d'écran »)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t("Couleurs du fond d'écran", "Wallpaper colors"), color = if (C.dynOk) C.ink else C.muted, fontWeight = FontWeight.Bold)
                Text(if (C.dynOk) t("L'appli prend les couleurs de ton fond d'écran au lieu de l'indigo UpRep.", "The app uses your wallpaper colors instead of UpRep indigo.") else t("Demande Android 12 ou plus récent.", "Requires Android 12 or newer."), color = C.muted, style = Ty.legende)
            }
            Switch(checked = C.dyn && C.dynOk, enabled = C.dynOk, onCheckedChange = { C.saveDyn(ctx, it); Store.devChanged() })
        }
    }
}

/** Nouveautés de l'appli, la plus récente en premier (Philippe, 8 décembre 2026, capture de « Nouveautés » restée au 14 novembre ;
 *  « Notes Play + historique ») : assets/nouveautes-fr.txt et nouveautes-en.txt, un bloc par version (« 1.2.29 · 8 décembre 2026 »
 *  puis les lignes « • … »), complétés à chaque « Publication » avec les notes de version Google Play. */
fun news(ctx: android.content.Context): List<Pair<String, List<String>>> = runCatching {
    ctx.assets.open(if (L.en) "nouveautes-en.txt" else "nouveautes-fr.txt").bufferedReader().readText()
}.getOrDefault("").split(Regex("\\n\\s*\\n")).map { it.trim().lines() }.filter { it.size > 1 }
    .map { it.first() to it.drop(1).map { l -> l.removePrefix("•").trim() } }

@Composable
fun NewsPanel() {
    var all by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val NEWS = remember(L.en) { news(ctx) }
    Panel {
        Text(t("Nouveautés", "What's new"), color = C.ink, fontWeight = FontWeight.Bold)
        (if (all) NEWS else NEWS.take(1)).forEach { (d, items) ->
            Text(d, color = C.brand, style = Ty.legende, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
            items.forEach { Text("• $it", color = C.ink, style = Ty.texte, modifier = Modifier.padding(top = 3.dp, start = 4.dp)) }
        }
        if (NEWS.size > 1) TextButton(onClick = { all = !all }, contentPadding = PaddingValues(0.dp)) { Text(if (all) t("Moins", "Less") else t("Versions précédentes", "Previous versions")) }
        Text(t("Version ${fr.pgragnic.force.BuildConfig.VERSION_NAME} · programme ", "Version ${fr.pgragnic.force.BuildConfig.VERSION_NAME} · programme ") + if (Prog.version > 0) t("n° ${Prog.version} (en ligne)", "no. ${Prog.version} (online)") else t("d'origine", "original"), color = C.muted, style = Ty.legende)
    }
}

const val SITE = "https://pgragnic.github.io/programme-force-android/"

/** Avertissement santé, à accepter au premier lancement. */
@Composable
fun HealthNotice() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val p = remember { ctx.getSharedPreferences("force", android.content.Context.MODE_PRIVATE) }
    var ok by remember { mutableStateOf(p.getBoolean("avert", false)) }
    if (ok) return
    AlertDialog(onDismissRequest = {}, containerColor = C.surface,
        title = { Text("Avant de commencer", color = C.ink, fontWeight = FontWeight.Bold) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(t("UpRep propose des exercices de renforcement musculaire. Ce n'est pas un dispositif médical et elle ne remplace pas l'avis d'un médecin.", "UpRep offers strength training exercises. It is not a medical device and does not replace medical advice."), color = C.ink)
            Text("Demande l'avis d'un médecin avant de commencer si tu as un problème cardiaque, une tension élevée, une blessure, des douleurs articulaires ou dorsales, si tu es enceinte, ou si tu reprends le sport après une longue pause.", color = C.ink, modifier = Modifier.padding(top = 8.dp))
            Text("Arrête immédiatement en cas de douleur, de vertige, d'essoufflement inhabituel ou de malaise. Choisis des charges que tu maîtrises et garde une bonne technique.", color = C.ink, modifier = Modifier.padding(top = 8.dp))
            Text("Appli réservée aux personnes de 16 ans et plus.", color = C.muted, modifier = Modifier.padding(top = 8.dp))
        } },
        confirmButton = { Button(onClick = { p.edit().putBoolean("avert", true).apply(); ok = true }) { Text("J'ai compris") } })
}

@Composable
fun LegalPanel() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    fun open(u: String) = runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(u))) }
    Panel {
        Text("Santé et confidentialité", color = C.ink, fontWeight = FontWeight.Bold)
        Text(t("UpRep n'est pas un dispositif médical. En cas de doute sur ta santé, demande l'avis d'un médecin avant de t'entraîner, et arrête en cas de douleur ou de malaise.", "UpRep is not a medical device. If in doubt about your health, ask a doctor before training, and stop if you feel pain or unwell."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 4.dp))
        // liens l'un sous l'autre : côte à côte, « Supprimer mon compte » était coupé (Philippe, 15 novembre 17 h 43 : « Supprimer mon compte est tronqué »)
        // pages en anglais quand l'appli est en anglais (revue du 12 décembre 2026, A6)
        TextButton(onClick = { open(SITE + if (L.en) "privacy.html" else "confidentialite.html") }, contentPadding = PaddingValues(0.dp)) { Text(t("Politique de confidentialité", "Privacy policy")) }
        TextButton(onClick = { open(SITE + if (L.en) "delete-account.html" else "suppression.html") }, contentPadding = PaddingValues(0.dp)) { Text(t("Supprimer mon compte", "Delete my account")) }
    }
}

/** Avis et idées d'amélioration envoyés au développeur. */
@Composable
fun FeedbackPanel() {
    val user by Store.user.collectAsState(); val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf("idee") }; var txt by remember { mutableStateOf("") }
    var contact by remember(user) { mutableStateOf(user ?: "") }; var msg by remember { mutableStateOf<String?>(null) }; var busy by remember { mutableStateOf(false) }
    Panel {
        Text("Ton avis compte", color = C.ink, fontWeight = FontWeight.Bold)
        Text("Une idée d'amélioration, un problème, un exercice qui manque ? Écris-le ici : chaque message est lu.", color = C.muted, style = Ty.legende)
        Row(Modifier.padding(top = 8.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("idee" to "Idée", "probleme" to "Problème", "avis" to "Commentaire").forEach { (k, t) ->
                Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (kind == k) C.ink else C.bg).selectable(selected = kind == k, role = Role.RadioButton) { kind = k }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text(t, color = if (kind == k) C.bg else C.ink, fontWeight = FontWeight.Bold, style = Ty.legende)
                }
            }
        }
        OutlinedTextField(txt, { if (it.length <= 2000) txt = it }, label = { Text("Ton message") }, minLines = 3, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        OutlinedTextField(contact, { contact = it }, label = { Text("E-mail pour te répondre (facultatif)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Button(onClick = { busy = true; scope.launch { msg = Store.sendFeedback(kind, txt, contact) ?: "Merci ! Ton message est bien arrivé.".also { txt = "" }; busy = false } },
            enabled = !busy && txt.trim().length >= 3, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(if (busy) "Envoi…" else "Envoyer") }
        msg?.let { Text(it, color = C.muted, style = Ty.legende) }
        // messages déjà envoyés avec ce compte, et la réponse quand il y en a une
        var mine by remember { mutableStateOf<List<MyRetour>>(emptyList()) }
        LaunchedEffect(user, msg) { mine = Store.myFeedback() }
        if (mine.isNotEmpty()) {
            Text(t("Tes messages", "Your messages"), color = C.ink, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            mine.take(5).forEach { r ->
                Column(Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(C.bg).padding(10.dp)) {
                    Text(r.created_at.take(10).split("-").reversed().joinToString("/") + " · " + r.texte.take(140), color = C.ink, style = Ty.legende)
                    Text(r.reponse?.let { t("Réponse : ", "Reply: ") + it } ?: t("En attente de réponse", "Awaiting reply"),
                        color = if (r.reponse != null) C.rest else C.muted, style = Ty.legende, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

/** Durée maximale des séances (demande de Philippe : « Actuellement les séances sont à 40 minutes », choix « Plafond au choix dans Infos »). */
@Composable
fun DureePanel() {
    val g by GearStore.g.collectAsState(); val ctx = androidx.compose.ui.platform.LocalContext.current
    Panel {
        Text(t("Durée des séances", "Workout length"), color = C.ink, fontWeight = FontWeight.Bold)
        Text(t("Si une séance dépasse, l'appli retire une série au gainage puis aux petits exercices, jamais en dessous de 2 séries ; les gros exercices et tes zones à travailler passent en dernier.",
            "If a workout runs over, the app drops a set from core work, then from smaller exercises, never below 2 sets; big lifts and your focus areas come last."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp))
        val opts = listOf(30, 35, 40, 45, null)
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            opts.forEach { m ->
                val on = g.maxMin == m
                Text(m?.let { "$it min" } ?: t("Sans limite", "No limit"), color = if (on) C.bg else C.ink, style = Ty.legende, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 2,
                    modifier = Modifier.weight(if (m == null) 1.6f else 1f).fillMaxHeight().clip(RoundedCornerShape(50)).background(if (on) C.ink else C.bg).selectable(selected = on, role = Role.RadioButton) { GearStore.save(ctx, g.copy(maxMin = m)) }.wrapContentHeight().padding(vertical = 9.dp))
            }
        }
    }
}

/** Finition avant-bras (Finition.kt). */
@Composable
fun AvantBrasPanel() {
    val g by GearStore.g.collectAsState(); val ctx = androidx.compose.ui.platform.LocalContext.current
    val ok = remember(g) { Finition.possible() }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(t("Finition avant-bras", "Forearm finisher"), color = if (ok) C.ink else C.muted, fontWeight = FontWeight.Bold)
                Text(if (ok) t("Curl inversé et curl de poignets en fin de séance, 2 séries chacun (environ 7 min), quand tes avant-bras sont prêts, ${Finition.MAX_SEMAINE} fois par semaine au plus.",
                        "Reverse curls and wrist curls at the end of your workout, 2 sets each (about 7 min), when your forearms are ready, up to ${Finition.MAX_SEMAINE} times a week.")
                    else t("Il faut des haltères, et aucune gêne au coude.", "You need dumbbells and no elbow discomfort."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 4.dp))
            }
            Switch(checked = g.avantBras && ok, enabled = ok, onCheckedChange = { GearStore.save(ctx, g.copy(avantBras = it)) })
        }
    }
}

/** « Séance en 3 fois » : chaque séance en 3 blocs d'environ 20 minutes dans la journée (Blocs ; Philippe, 17 décembre 2026 : « Les deux »,
 *  réglage permanent et bouton « En 3 fois » sur la carte Prochaine séance). */
@Composable
fun BlocsPanel() {
    val g by GearStore.g.collectAsState(); val ctx = androidx.compose.ui.platform.LocalContext.current
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(t("Séance en 3 fois", "Workout in 3 blocks"), color = C.ink, fontWeight = FontWeight.Bold)
                Text(t("Chaque séance en 3 blocs d'environ ${Blocs.MINUTES} minutes dans la journée, par muscles (haut du corps, jambes, gainage et isolation), avec un échauffement et une série de plus sur les gros exercices. Rappel ${Blocs.RAPPEL_H} heures après chaque bloc ; les 3 blocs comptent comme une seule séance.",
                    "Each workout in 3 blocks of about ${Blocs.MINUTES} minutes during the day, by muscles (upper body, legs, core and isolation), with a warm-up and one more set on the big lifts. Reminder ${Blocs.RAPPEL_H} hours after each block; the 3 blocks count as one workout."),
                    color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 4.dp))
            }
            Switch(checked = g.blocs3, onCheckedChange = { GearStore.save(ctx, g.copy(blocs3 = it)) })
        }
    }
}

/** Export de toutes ses données (droit à la portabilité du RGPD). */
@Composable
fun ExportPanel() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var msg by remember { mutableStateOf<String?>(null) }
    fun done(ok: Boolean) { msg = if (ok) t("Fichier enregistré.", "File saved.") else t("Enregistrement impossible.", "Couldn't save the file.") }
    val jsonL = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { u -> if (u != null) done(Export.write(ctx, u, Export.json())) }
    val csvL = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv")) { u -> if (u != null) done(Export.write(ctx, u, Export.csv())) }
    val day = java.time.LocalDate.now().toString()
    Panel {
        Text(t("Mes données", "My data"), color = C.ink, fontWeight = FontWeight.Bold)
        Text(t("Télécharge toutes tes données : séances, journées, matériel et profil (JSON), ou tes séances pour un tableur (CSV).",
            "Download all your data: workouts, days, equipment and profile (JSON), or your workouts for a spreadsheet (CSV)."), color = C.muted, style = Ty.legende)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { jsonL.launch("uprep-$day.json") }, modifier = Modifier.weight(1f)) { Text(t("Tout (JSON)", "All (JSON)")) }
            OutlinedButton(onClick = { csvL.launch("uprep-seances-$day.csv") }, modifier = Modifier.weight(1f)) { Text(t("Séances (CSV)", "Workouts (CSV)")) }
        }
        msg?.let { Text(it, color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 4.dp)) }
    }
}
