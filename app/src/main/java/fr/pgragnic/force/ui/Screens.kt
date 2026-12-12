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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.*

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().glam(26).padding(16.dp), content = content)
}

/** Sélecteur segmenté façon Apple Fitness : piste pleine, segment choisi en pastille plus claire (check gardé pour compatibilité, sans effet). */
@Composable
fun Seg(items: List<Pair<String, Boolean>>, modifier: Modifier = Modifier, @Suppress("UNUSED_PARAMETER") check: Boolean = true, small: Boolean = false, onClick: (Int) -> Unit) {
    // hauteur minimale au lieu de fixe, 2 lignes possibles (grandes polices) ; TalkBack annonce le segment choisi (revue du 12 décembre 2026, E6 et E7)
    Row(modifier.heightIn(min = 38.dp).height(IntrinsicSize.Min).clip(RoundedCornerShape(19.dp)).background(C.chip).padding(3.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        items.forEachIndexed { i, (lab, on) ->
            // largeur selon la longueur du libellé (« Comme le téléphone » plus large que « Clair »)
            Box(Modifier.weight(maxOf(1f, lab.length / 7f)).fillMaxHeight().heightIn(min = 32.dp).clip(RoundedCornerShape(16.dp)).then(if (on) Modifier.background(C.segOn) else Modifier).selectable(selected = on, role = Role.RadioButton) { onClick(i) }.padding(horizontal = 4.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center) {
                Text(lab, color = if (on) C.ink else C.muted, fontWeight = FontWeight.SemiBold, fontSize = if (small) 12.sp else 14.sp, maxLines = 2, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Titre d'écran épuré : Inter très gras, serré, noir (style épuré du 14 novembre). */
@Composable
fun H1(text: String, modifier: Modifier = Modifier, size: Int = 28) = Text(text, color = C.ink, fontSize = size.sp, lineHeight = (size + 6).sp, fontWeight = FontWeight.ExtraBold,
    letterSpacing = (-0.6).sp, modifier = modifier)

/** Petite étiquette en majuscules au-dessus d'un chiffre (style épuré). */
@Composable
fun Cap(text: String, modifier: Modifier = Modifier) = Text(text.uppercase(fr.pgragnic.force.L.loc), color = C.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, modifier = modifier)

/** Tuile à un seul chiffre : étiquette, grand chiffre (avec un complément gris), petite ligne dessous. */
@Composable
fun Stat(cap: String, big: String, modifier: Modifier = Modifier, unit: String = "", sub: String? = null, color: Color = C.ink, lead: (@Composable () -> Unit)? = null) =
    Column(modifier.glam().padding(16.dp)) {
        Cap(cap)
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            lead?.let { it(); Spacer(Modifier.width(10.dp)) }
            Text(big, color = color, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
            if (unit.isNotEmpty()) Text(unit, color = C.muted, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
        }
        sub?.let { Text(it, color = C.muted, fontSize = 12.sp) }
    }

/** Anneau de progression façon Apple Fitness (piste à 25 %, arc arrondi). */
@Composable
fun Ring(frac: Float, color: Color, size: androidx.compose.ui.unit.Dp, width: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) = Canvas(modifier.size(size)) {
    val w = width.toPx(); val tl = androidx.compose.ui.geometry.Offset(w / 2, w / 2); val sz = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w)
    drawArc(color.copy(alpha = .25f), 0f, 360f, false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(w))
    if (frac > 0f) drawArc(color, -90f, 360f * frac.coerceIn(0f, 1f), false, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round))
}

@Composable
fun Eyebrow(t: String) = Text(fr.pgragnic.force.tr(t).uppercase(), color = C.muted, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)

@Composable
fun PChip(label: String, on: Boolean, sub: String? = null, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) C.sel else Color.Transparent).border(1.dp, if (on) C.sel else C.line, RoundedCornerShape(8.dp))
        .selectable(selected = on, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = if (on) C.onSel else C.ink, fontWeight = FontWeight.Medium)
        if (sub != null) Text(sub, color = if (on) C.onSel else C.brand, fontSize = 10.sp, letterSpacing = 1.sp)
    }
}

/** Pastille de semaine compacte : « S1 » sur une ligne, puis 4 points (séances faites) sur une ligne. */
@Composable
fun WeekChip(w: Int, n: Int, on: Boolean, modifier: Modifier, total: Int = 4, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(8.dp)).background(if (on) C.sel else Color.Transparent).border(1.dp, if (on) C.sel else C.line, RoundedCornerShape(8.dp))
        .selectable(selected = on, role = Role.RadioButton, onClick = onClick).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(t("S${w + 1}", "W${w + 1}"), color = if (on) C.onSel else C.ink, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, softWrap = false)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(if (total > 4) 1.5.dp else 2.dp)) {
            val c = if (on) C.onSel else C.brand
            // autant de points que de séances prévues par semaine (Philippe, 5 séances choisies et 4 points affichés : « J'ai choisi 5 séances »)
            repeat(total) { i -> Box(Modifier.size(if (total > 4) 4.dp else 5.dp).clip(CircleShape).then(if (i < n) Modifier.background(c) else Modifier.border(1.dp, c, CircleShape))) }
        }
    }
}
