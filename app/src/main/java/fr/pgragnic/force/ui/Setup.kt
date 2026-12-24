package fr.pgragnic.force.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

/** Ouverture de l'écran de réglage du matériel et du profil depuis Infos. */
val setupOpen = MutableStateFlow(false)


@Composable
private fun Check(t: String, on: Boolean, sub: String? = null, enabled: Boolean = true, radio: Boolean = false, onClick: () -> Unit) {
    // TalkBack : case à cocher ou bouton radio, état coché annoncé (revue du 12 décembre 2026, E6)
    val sel = if (radio) Modifier.selectable(selected = on, enabled = enabled, role = Role.RadioButton, onClick = onClick)
        else Modifier.toggleable(value = on, enabled = enabled, role = Role.Checkbox, onValueChange = { onClick() })
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).then(sel).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t, color = if (enabled) C.ink else C.muted, style = Ty.texte)
            if (sub != null) Text(sub, color = C.muted, style = Ty.legende)
        }
        // choix unique : bouton rond (Philippe, 4 décembre 2026 1 h 43 : « On ne peut faire qu'un choix et ça donne que c'est multi choix ? », « A »)
        if (radio) Box(Modifier.size(26.dp).clip(CircleShape).border(2.dp, if (on) C.brand else C.muted, CircleShape), contentAlignment = Alignment.Center) {
            if (on) Box(Modifier.size(14.dp).clip(CircleShape).background(C.brand))
        }
        else Box(Modifier.size(26.dp).clip(RoundedCornerShape(7.dp)).background(if (on) C.brand else Color.Transparent).border(1.5.dp, if (on) C.brand else C.muted, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
            if (on) Icon(Icons.Default.Check, null, tint = C.onBrand, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun Seg(opts: List<String>, sel: Int, onSel: (Int) -> Unit) {
    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        opts.forEachIndexed { i, t ->
            Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).background(if (i == sel) C.brand else C.chip).selectable(selected = i == sel, role = Role.RadioButton) { onSel(i) }.padding(vertical = 10.dp, horizontal = 4.dp), contentAlignment = Alignment.Center) {
                Text(t, color = if (i == sel) C.onBrand else C.ink, fontWeight = FontWeight.SemiBold, style = Ty.legende, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Premier lancement guidé : matériel, charges disponibles, santé, profil. */
@Composable
fun SetupScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val cur = GearStore.g.collectAsState().value
    var g by remember { mutableStateOf(cur) }
    var step by remember { mutableIntStateOf(Demo.setupStep) }
    var consent by remember { mutableStateOf(cur.limits.isNotEmpty()) }
    var warn by remember { mutableStateOf(false) }
    val eqList = remember { Prog.raw["EQ"]?.jsonArray?.map { s -> s.jsonArray[0].jsonPrimitive.content to s.jsonArray[1].jsonArray.map { it.jsonArray } } ?: emptyList() }
    // onglet « Tes charges » fusionné dans « Mon matériel » : l'étape 1 est toujours sautée
    val needDetail = false
    val steps = listOf("Ton matériel", "Tes charges", "Ta santé", "Ton profil")
    fun save() {
        // valeurs par défaut pour ce qui n'est pas renseigné (étapes passées) : forme, débutant
        val obj = g.obj ?: "forme"
        if (!cur.done || cur.obj != obj) Store.setSettings { it.rest = Gear.restFor(obj) }
        GearStore.save(ctx, g.copy(done = true, obj = obj, level = g.level ?: 0, limits = if (consent) g.limits else emptySet())); onDone()
    }
    fun go(d: Int) {
        var n = step + d; if (n == 1 && !needDetail) n += d; if (n < 0) return
        if (n > 3) { save(); return }
        step = n
    }
    // modification depuis Infos : onglets au lieu des étapes (demande de Philippe : « Dans matériel et profil, je préférerais des onglets
    // (mon matériel, tes charges, ta santé, ton profil) ») ; le premier lancement garde les étapes guidées
    val tabs = cur.done
    val tabNames = listOf(t("Mon matériel", "My equipment"), t("Tes charges", "Your loads"), t("Ta santé", "Your health"), t("Ton profil", "Your profile"))
    if (tabs && step == 1 && !needDetail) step = 0

    Column(Modifier.fillMaxSize().background(C.bg)) {
        if (tabs) {
            Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, fr.pgragnic.force.tr("Retour"), tint = C.ink) }
                Text(t("Matériel et profil", "Equipment and profile"), color = C.ink, style = Ty.titreCarte, modifier = Modifier.weight(1f).semantics { heading() })
            }
            Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabNames.forEachIndexed { i, n ->
                    if (i == 1 && !needDetail) return@forEachIndexed
                    val on = step == i
                    Text(n, color = if (on) C.onBrand else C.ink, fontWeight = FontWeight.SemiBold, style = Ty.legende, maxLines = 2,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(RAYON_PETIT.dp)).background(if (on) C.brand else C.surface).selectable(selected = on, role = Role.Tab) { step = i }
                            .heightIn(min = 44.dp).wrapContentHeight().padding(horizontal = 4.dp, vertical = 6.dp))
                }
            }
        } else Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (step == 0) { if (cur.done) onDone() } else go(-1) }, enabled = step > 0 || cur.done) { Icon(Icons.AutoMirrored.Filled.ArrowBack, fr.pgragnic.force.tr("Retour"), tint = if (step > 0 || cur.done) C.ink else C.bg) }
            Text(tr(steps[step]), color = C.ink, style = Ty.titreCarte, modifier = Modifier.weight(1f).semantics { heading() })
            Text("${if (step == 0) 1 else step}/3", color = C.muted)
            // premier lancement plus court : on peut commencer tout de suite et compléter plus tard dans Infos → Matériel et profil
            // poids manquants (haltères fixes, kettlebell) : « Passer » ramène à « Ton matériel » avec le message (revue du 12 décembre 2026, E2)
            if (!cur.done) TextButton(onClick = { if (okStep1(g)) { step = 3; go(1) } else { step = 0; warn = true } }) { Text(t("Passer", "Skip"), fontWeight = FontWeight.Bold) }
            else Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (step) {
                0 -> {
                    Text("Coche ce que tu as sous la main. Les séances sont composées avec ce matériel, et le poids du corps est toujours disponible.", color = C.muted)
                    if (g.items.isEmpty()) Text(t("Rien de coché : tes séances seront au poids du corps.", "Nothing ticked: your workouts will use your bodyweight."), color = C.muted, style = Ty.legende)
                    eqList.forEach { (cat, items) ->
                        Eyebrow(cat)
                        Panel {
                            items.forEach { it ->
                                val id = it[0].jsonPrimitive.content; val name = it[1].jsonPrimitive.content; val live = it[2].jsonPrimitive.int == 1
                                Check(name, id in g.items, if (live) null else "Exercices bientôt disponibles") {
                                    g = g.copy(items = if (id in g.items) g.items - id else g.items + id)
                                }
                                if (id in g.items && id in setOf("db", "kb", "barbell", "band")) Detail(id, g) { g = it }
                            }
                        }
                    }
                }
                2 -> {
                    Text("Coche jusqu'à trois zones à ménager. Les exercices qui les sollicitent seront remplacés par des variantes plus douces.", color = C.muted)
                    Panel {
                        Gear.LIMITS.forEach { (id, t) ->
                            val on = id in g.limits
                            Check(t, on, enabled = on || g.limits.size < 3) { g = g.copy(limits = if (on) g.limits - id else g.limits + id) }
                        }
                    }
                    if (g.limits.isNotEmpty()) {
                        Check("J'accepte que ces informations de santé servent à adapter mes séances. Elles restent sur ce téléphone.", consent) { consent = !consent }
                        Check("Sauvegarder aussi ces informations avec mon compte en ligne (facultatif).", g.limitsOnline, enabled = consent) { g = g.copy(limitsOnline = !g.limitsOnline) }
                        if (!consent) Text("Sans ton accord, les restrictions ne seront pas prises en compte.", color = C.warm, style = Ty.legende)
                    }
                    Panel {
                        Text("Ceci ne remplace pas un avis médical. Si tu as une maladie cardiovasculaire, une blessure ou des douleurs, demande l'avis d'un médecin avant de t'entraîner, et arrête en cas de douleur ou de malaise.", color = C.ink, style = Ty.texte)
                    }
                }
                else -> {
                    Eyebrow("Objectif")
                    Panel {
                        Gear.OBJS.forEach { (id, t) -> Check(t, g.obj == id, radio = true) { g = g.copy(obj = id) } }
                    }
                    Eyebrow("Niveau")
                    Panel {
                        Gear.LEVELS.forEachIndexed { i, t -> Check(t, (g.level ?: -1) == i, Gear.LEVEL_TXT[i], radio = true) { g = g.copy(level = i) } }
                    }
                    Eyebrow("Zones à travailler")
                    Panel {
                        Gear.ZONES.forEach { (id, t) -> Check(t, id in g.zones) { g = g.copy(zones = if (id in g.zones) g.zones - id else g.zones + id) } }
                        Text("Les exercices de ces zones ont une série de plus et passent en premier.", color = C.muted, style = Ty.legende)
                    }
                    Eyebrow("Poids")
                    Panel {
                        var bw by remember { mutableStateOf(g.bw?.let { Prog.fk(it) } ?: "") }
                        var goal by remember { mutableStateOf(g.goal?.let { Prog.fk(it) } ?: "") }
                        OutlinedTextField(bw, { bw = it; g = g.copy(bw = it.replace(',', '.').toDoubleOrNull()) }, label = { Text("Ton poids (kg)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(goal, { goal = it; g = g.copy(goal = it.replace(',', '.').toDoubleOrNull()) }, label = { Text("Poids visé (facultatif, kg)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        Text("Ton poids sert à estimer tes charges de départ et ta dépense. Elles s'ajustent ensuite à chaque séance selon tes répétitions et ton ressenti.", color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 6.dp))
                    }
                    Eyebrow(t("Taille, sexe et âge (facultatif)", "Height, sex and age (optional)"))
                    Panel {
                        // roulettes (demande de Philippe : « Peux tu prévoir des roulettes pour l'année se naissance et la taille ? ») ; « — » = non renseigné
                        val hv = remember { listOf<Int?>(null) + (140..210).toList() }
                        val yv = remember { val y = java.time.LocalDate.now().year; listOf<Int?>(null) + (y - 16 downTo 1930).toList() }   // 16 ans et plus (public cible Play, revue du 12 décembre 2026, A3)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(t("Ta taille", "Your height"), color = C.muted, style = Ty.legende)
                                Wheel(hv.map { it?.let { v -> "$v cm" } ?: "—" }, hv.indexOf(g.height).coerceAtLeast(0), t("Ta taille", "Your height")) { g = g.copy(height = hv[it]) }
                            }
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(t("Ton année de naissance", "Your year of birth"), color = C.muted, style = Ty.legende)
                                Wheel(yv.map { it?.toString() ?: "—" }, yv.indexOf(g.born).coerceAtLeast(0), t("Ton année de naissance", "Your year of birth")) { g = g.copy(born = yv[it]) }
                                Text(g.age()?.let { a -> t("$a ans", "$a years old") } ?: " ", color = C.muted, style = Ty.legende)
                            }
                        }
                        Text(t("Sexe", "Sex"), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
                        Seg(listOf(t("Homme", "Male"), t("Femme", "Female"), t("Non précisé", "Not specified")), when (g.sex) { "m" -> 0; "f" -> 1; else -> 2 }) { g = g.copy(sex = when (it) { 0 -> "m"; 1 -> "f"; else -> null }) }
                        Text(t("Ta taille règle la longueur de tes pas pour la dépense de l'onglet Activité. Avec ton âge et ton sexe, l'appli estime aussi ta dépense au repos et ajuste tes charges de départ.",
                            "Your height sets your stride length for the burn in the Activity tab. With your age and sex, the app also estimates your resting burn and adjusts your starting loads."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        // les poids du matériel coché sont demandés à l'étape « Ton matériel » (l'ancienne étape 1 est toujours sautée) : revue du 12 décembre 2026, E2
        val okNext = if (tabs) okStep1(g) else when (step) { 0, 1 -> okStep1(g); else -> true }
        if (!okStep1(g) && (tabs || step == 0 || warn)) Text(manque(g), color = C.danger, style = Ty.legende,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite })
        Button(onClick = { if (tabs) save() else go(1) }, enabled = okNext, modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 52.dp)) {
            Text(if (tabs || step == 3) "Enregistrer" else "Continuer", fontWeight = FontWeight.Bold, style = Ty.texte)
        }
        if (!cur.done && step == 0) Text(t("Tout est modifiable plus tard dans Réglages → Mon programme.", "Everything can be changed later in Settings → My program."),
            color = C.muted, style = Ty.legende, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Les charges disponibles sont renseignées pour le matériel coché (haltères fixes, kettlebells). */
private fun okStep1(g: Gear) = !("db" in g.items && g.dbMode == "fixed" && g.fixed.isEmpty()) && !("kb" in g.items && g.kbs.isEmpty())

/** Message quand un poids manque : sans lui, les exercices de ce matériel disparaîtraient sans explication (revue du 12 décembre 2026, E2). */
private fun manque(g: Gear): String {
    val db = "db" in g.items && g.dbMode == "fixed" && g.fixed.isEmpty(); val kb = "kb" in g.items && g.kbs.isEmpty()
    return when {
        db && kb -> t("Touche le poids de tes haltères et de ta ou tes kettlebells (ou décoche-les) pour continuer : sans poids, leurs exercices ne peuvent pas être proposés.",
            "Tap the weight of your dumbbells and of your kettlebell(s) (or untick them) to continue: without a weight, their exercises can't be suggested.")
        db -> t("Touche le poids de tes haltères (ou décoche « Haltères ») pour continuer : sans poids, leurs exercices ne peuvent pas être proposés.",
            "Tap the weight of your dumbbells (or untick \"Dumbbells\") to continue: without a weight, their exercises can't be suggested.")
        else -> t("Touche le poids de ta ou tes kettlebells (ou décoche « Kettlebell ») pour continuer : sans poids, leurs exercices ne peuvent pas être proposés.",
            "Tap the weight of your kettlebell(s) (or untick \"Kettlebell\") to continue: without a weight, their exercises can't be suggested.")
    }
}

/** Résumé du matériel dans l'onglet Infos. */
@Composable
fun GearPanel() {
    val g by GearStore.g.collectAsState()
    val names = remember { Prog.raw["EQ"]?.jsonArray?.flatMap { s -> s.jsonArray[1].jsonArray.map { it.jsonArray[0].jsonPrimitive.content to it.jsonArray[1].jsonPrimitive.content } }?.toMap() ?: emptyMap() }
    Panel {
        Text("Matériel et profil", color = C.ink, fontWeight = FontWeight.Bold)
        Text(g.items.mapNotNull { names[it] }.ifEmpty { listOf("Poids du corps seulement") }.joinToString(" · "), color = C.muted, style = Ty.legende)
        if ("db" in g.items) Text(if (g.dbMode == "fixed") "Haltères fixes : " + g.fixed.joinToString(", ") { Prog.fk(it) } + " kg"
            else t("Haltères réglables : barre ${Prog.fk(g.bar)} kg, charge max ${Prog.fk(g.dbWeights().last())} kg", "Adjustable dumbbells: handle ${Prog.fk(g.bar)} kg, max load ${Prog.fk(g.dbWeights().last())} kg"), color = C.muted, style = Ty.legende)
        if ("barbell" in g.items) Text(t("Barre : ${Prog.fk(g.bbBar)} kg, charge max ${Prog.fk(g.bbWeights().last())} kg", "Barbell: ${Prog.fk(g.bbBar)} kg, max load ${Prog.fk(g.bbWeights().last())} kg"), color = C.muted, style = Ty.legende)
        if ("kb" in g.items) Text("Kettlebells : " + g.kbs.joinToString(", ") { Prog.fk(it) } + " kg", color = C.muted, style = Ty.legende)
        listOfNotNull(g.height?.let { "$it cm" }, g.age()?.let { t("$it ans", "$it years old") }, when (g.sex) { "m" -> t("homme", "male"); "f" -> t("femme", "female"); else -> null }, g.bw?.let { "${Prog.fk(it)} kg" })
            .takeIf { it.isNotEmpty() }?.let { Text(t("Profil : ", "Profile: ") + it.joinToString(" · "), color = C.muted, style = Ty.legende) }
        if (g.limits.isNotEmpty()) Text("À ménager : " + Gear.LIMITS.filter { it.first in g.limits }.joinToString(", ") { it.second }, color = C.muted, style = Ty.legende)
        OutlinedButton(onClick = { setupOpen.value = true }, modifier = Modifier.padding(top = 6.dp)) { Text("Modifier") }
    }
}

/** Roulette verticale : 5 lignes visibles, la ligne du milieu est la valeur choisie. */
@Composable
fun Wheel(items: List<String>, index: Int, label: String = "", onChange: (Int) -> Unit) {
    val rowH = 40.dp; val st = rememberLazyListState(initialFirstVisibleItemIndex = index)
    val half = with(LocalDensity.current) { rowH.toPx() / 2 }; val scope = rememberCoroutineScope()
    val center by remember { derivedStateOf { (st.firstVisibleItemIndex + if (st.firstVisibleItemScrollOffset > half) 1 else 0).coerceIn(0, items.size - 1) } }
    LaunchedEffect(st.isScrollInProgress) { if (!st.isScrollInProgress && center != index) onChange(center) }
    // TalkBack : la roulette se règle comme un curseur (balayer vers le haut ou le bas), valeur lue à voix haute (revue du 12 décembre 2026, E6)
    val none = t("non renseigné", "not set")
    Box(Modifier.fillMaxWidth().height(rowH * 5).padding(top = 4.dp).semantics(mergeDescendants = true) {
        if (label.isNotEmpty()) contentDescription = label
        stateDescription = items.getOrNull(center)?.takeIf { it != "—" } ?: none
        progressBarRangeInfo = ProgressBarRangeInfo(center.toFloat(), 0f..(items.size - 1).coerceAtLeast(1).toFloat(), (items.size - 2).coerceAtLeast(0))
        setProgress { v -> val i = kotlin.math.round(v).toInt().coerceIn(0, items.size - 1); scope.launch { st.scrollToItem(i) }; onChange(i); true }
    }) {
        Box(Modifier.align(Alignment.Center).fillMaxWidth().height(rowH).clip(RoundedCornerShape(10.dp)).background(C.bg))
        LazyColumn(state = st, flingBehavior = rememberSnapFlingBehavior(st), contentPadding = PaddingValues(vertical = rowH * 2), modifier = Modifier.fillMaxSize()) {
            itemsIndexed(items) { i, s ->
                val d = kotlin.math.abs(i - center)
                Text(s, color = if (d == 0) C.ink else C.muted, style = if (d == 0) Ty.titreCarte else Ty.texte, fontWeight = if (d == 0) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().height(rowH).wrapContentHeight().clickable { scope.launch { st.animateScrollToItem(i) } }.alpha(if (d > 1) .45f else 1f).clearAndSetSemantics { })
            }
        }
    }
}

/** Poids du matériel, affichés sous l'équipement coché dans « Mon matériel » (onglet « Tes charges » fusionné :
 *  Philippe, 4 décembre 2026 1 h 46 : « Pourquoi ce n'est pas dans mon matériel ? » ; 1 h 49 : « A. Fusionner »). */
@Composable
private fun Detail(id: String, g0: Gear, set: (Gear) -> Unit) {
    val g = g0
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 10.dp).clip(RoundedCornerShape(RAYON_PETIT.dp)).background(C.bg).padding(12.dp)) {
        when (id) {
            "db" -> {
                        Seg(listOf("Réglables", "Poids fixes"), if (g.dbMode == "fixed") 1 else 0) { set(g.copy(dbMode = if (it == 1) "fixed" else "adj")) }
                        if (g.dbMode == "fixed") {
                            Text(t("Poids de tes haltères (kg)", "Weight of your dumbbells (kg)"), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 8.dp))
                            Poids(listOf(1.0, 2.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0, 10.0, 12.0, 15.0, 20.0), g.fixed) { set(g.copy(fixed = it)) }
                        } else {
                            var bar by remember { mutableStateOf(Prog.fk(g.bar)) }
                            OutlinedTextField(bar, { bar = it; it.replace(',', '.').toDoubleOrNull()?.let { v -> set(g.copy(bar = v)) } }, label = { Text("Poids d'une barre d'haltère (kg)") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                            Text("Disques disponibles pour UN haltère", color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 8.dp))
                            Disques(listOf(10.0, 5.0, 2.5, 2.0, 1.25, 1.0, 0.5), g.plates) { set(g.copy(plates = it)) }
                            val w = g.dbWeights()
                            Text(t("Charges possibles par haltère : de ${Prog.fk(w.first())} à ${Prog.fk(w.last())} kg (${w.size} réglages).", "Possible loads per dumbbell: ${Prog.fk(w.first())} to ${Prog.fk(w.last())} kg (${w.size} settings)."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 6.dp))
                        }
                    
            }
            "kb" -> {
                        Text(t("Poids de ta ou tes kettlebells (kg)", "Weight of your kettlebell(s) (kg)"), color = C.muted, style = Ty.legende)
                        Poids(listOf(4.0, 6.0, 8.0, 10.0, 12.0, 14.0, 16.0, 20.0, 24.0, 28.0, 32.0), g.kbs) { set(g.copy(kbs = it)) }
                    
            }
            "barbell" -> {
                        var bar by remember { mutableStateOf(Prog.fk(g.bbBar)) }
                        OutlinedTextField(bar, { bar = it; it.replace(',', '.').toDoubleOrNull()?.let { v -> set(g.copy(bbBar = v)) } }, label = { Text("Poids de la barre (kg)") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                        // un seul stock de disques pour les haltères et la barre (Philippe, 24 décembre 2026 9 h 50 : « Oui c'est un stock commun »)
                        val possible = "db" in g.items && g.dbMode != "fixed"
                        if (possible) Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(t("Mêmes disques que les haltères", "Same plates as the dumbbells"), color = C.ink, modifier = Modifier.weight(1f))
                            Switch(checked = g.commun, onCheckedChange = { on ->
                                // liste jamais touchée : on ne garde pas les disques d'exemple, ils s'ajouteraient à ceux des haltères
                                set(g.copy(commun = on, bbPlates = if (on && g.bbPlates == Gear().bbPlates) emptyList() else if (!on && g.bbPlates.isEmpty()) Gear().bbPlates else g.bbPlates))
                            })
                        }
                        Text(if (g.partage) t("Les disques de tes 2 haltères sont déjà comptés. Disques en plus, pour la barre :", "The plates of your 2 dumbbells are already counted. Extra plates, for the barbell:")
                            else t("Nombre total de disques de chaque poids", "Total number of plates of each weight"), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 8.dp))
                        Disques(listOf(20.0, 15.0, 10.0, 5.0, 2.5, 2.0, 1.25, 1.0, 0.5), g.bbPlates) { set(g.copy(bbPlates = it)) }
                        if (g.partage) Text(t("En tout : ", "In total: ") + g.bbStock().joinToString(", ") { "${it.n} × ${Gear.disqueTxt(it.kg)}" } + ".", color = C.muted, style = Ty.legende)
                        Text(t("Charge maximale : ${Prog.fk(g.bbWeights().last())} kg.", "Maximum load: ${Prog.fk(g.bbWeights().last())} kg."), color = C.muted, style = Ty.legende)
                    
            }
            "band" -> {
                        Text("Combien de niveaux de résistance as-tu (de la plus souple à la plus dure) ?", color = C.muted, style = Ty.legende)
                        Seg(listOf("1", "2", "3", "4", "5"), g.bands - 1) { set(g.copy(bands = it + 1)) }
                    
            }
        }
    }
}

/** Disques par poids, du plus lourd au plus léger, avec − et + (par paires) ; « Ajouter un poids… » pour un disque absent de la liste
 *  (Philippe, 24 décembre 2026 9 h 46 : « Je viens d'acheter des disques de 10kg, est-ce qu'on pourrait prévoir la possibilité de
 *  rajouter de façon dynamique ? »). Seuls les poids possédés sont affichés (18 h 59 : « Il faudrait pouvoir enlever les poids inutiles ») :
 *  un poids disparaît à 0, et « Ajouter un poids… » propose les poids courants absents ou une saisie libre. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Disques(courants: List<Double>, plates: List<Plate>, set: (List<Plate>) -> Unit) {
    var autre by remember { mutableStateOf<String?>(null) }
    plates.filter { it.n > 0 }.map { it.kg }.distinct().sortedDescending().forEach { kg ->
        val n = plates.firstOrNull { it.kg == kg }?.n ?: 0; val nom = Gear.disqueTxt(kg)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(nom, color = C.ink, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { set(Gear.avecDisques(plates, kg, n - 2)) }, modifier = Modifier.semantics { contentDescription = t("Retirer 2 disques de $nom", "Remove 2 plates of $nom") }) { Text("−") }
            Text("$n", color = C.ink, fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp), textAlign = TextAlign.Center)
            OutlinedButton(onClick = { set(Gear.avecDisques(plates, kg, n + 2)) }, modifier = Modifier.semantics { contentDescription = t("Ajouter 2 disques de $nom", "Add 2 plates of $nom") }) { Text("+") }
        }
    }
    val a = autre
    if (a == null) TextButton(onClick = { autre = "" }) { Text(t("Ajouter un poids…", "Add a weight…"), color = C.brand, fontWeight = FontWeight.Bold) }
    else {
      val absents = courants.filter { kg -> plates.none { it.kg == kg && it.n > 0 } }
      if (absents.isNotEmpty()) FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        absents.forEach { kg -> PChip(Gear.disqueTxt(kg), false) { set(Gear.avecDisques(plates, kg, 2)); autre = null } }
      }
      Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        val v = Gear.lireDisque(a)
        OutlinedTextField(a, { autre = it }, label = { Text(t("Autre poids (kg)", "Other weight (kg)")) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
        // champ vide : on referme ; poids déjà dans la liste : gardé tel quel, sinon une paire ajoutée
        TextButton(enabled = a.isBlank() || v != null, onClick = { if (v != null && plates.none { it.kg == v }) set(Gear.avecDisques(plates, v, 2)); autre = null }) {
            Text(if (a.isBlank()) t("Fermer", "Close") else t("Ajouter", "Add"), color = if (a.isBlank() || v != null) C.brand else C.muted, fontWeight = FontWeight.Bold)
        }
      }
    }
}

/** Poids à toucher au lieu d'une saisie avec points-virgules (Philippe, 4 décembre 2026 21 h 23 : « Ok pour les 2 ») ;
 *  « Autre » pour un poids absent de la liste. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Poids(courants: List<Double>, choisis: List<Double>, set: (List<Double>) -> Unit) {
    var autre by remember { mutableStateOf<String?>(null) }
    FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (courants + choisis).distinct().sorted().forEach { kg ->
            PChip(Prog.fk(kg), kg in choisis) { set(if (kg in choisis) choisis - kg else (choisis + kg).sorted()) }
        }
        PChip(t("Autre…", "Other…"), autre != null) { autre = if (autre == null) "" else null }
    }
    autre?.let { a ->
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(a, { autre = it }, label = { Text(t("Poids (kg)", "Weight (kg)")) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f))
            TextButton(onClick = { a.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it <= 100 }?.let { v -> set((choisis + v).distinct().sorted()) }; autre = null }) {
                Text(t("Ajouter", "Add"), color = C.brand, fontWeight = FontWeight.Bold)
            }
        }
    }
}
