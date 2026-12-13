package fr.pgragnic.force.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*

// Carte « Prochaine séance » et liste « Ce que tu vas faire » : éléments visuels (améliorations de design 1 à 3,
// Philippe, 13 décembre 2026 5 h 56 : « 1. Ok 2. Ok 3. Ok ») ; aucune logique de séance ici, seulement de l'affichage.

private val HAUT = setOf("Pectoraux", "Dos", "Épaules", "Biceps", "Triceps", "Avant-bras")
private val BAS = setOf("Fessiers", "Quadriceps", "Ischios", "Mollets")
private val TRONC = setOf("Abdos", "Lombaires")
private val TIRAGE = setOf("Dos", "Biceps", "Avant-bras")

/** Muscles principaux (≥ 70 %) de la séance, du plus travaillé au moins travaillé, abdos à la fin (même ordre que Recup.muscles), en clés. */
internal fun musclesCles(order: List<String>): List<String> {
    val w = HashMap<String, Double>(); order.forEach { id -> Prog.MAP[id]?.forEach { (m, v) -> if (v >= .7) w[m] = (w[m] ?: 0.0) + v } }
    return w.entries.sortedWith(compareBy<Map.Entry<String, Double>> { it.key == "Abdos" }.thenByDescending { it.value }).map { it.key }
}

/** Titre court d'après les muscles principaux : « Haut du corps », « Bas du corps », « Haut du corps et jambes », « Gainage ». */
internal fun titreCourt(order: List<String>): String {
    val m = musclesCles(order)
    val h = m.any { it in HAUT }; val b = m.any { it in BAS }
    return when {
        h && b -> t("Haut du corps et jambes", "Upper body and legs")
        h -> t("Haut du corps", "Upper body")
        b -> t("Bas du corps", "Lower body")
        else -> t("Gainage", "Core")
    }
}

/** Muscle principal d'un exercice (le plus sollicité). */
internal fun musclePrincipal(id: String): String? = Prog.MAP[id]?.maxByOrNull { it.value }?.key

/** Couleur d'un muscle, sobre, par famille (couleurs du thème) : poussée haut du corps en bleu, tirage en violet, jambes en vert, tronc en ambre. */
internal fun couleurMuscle(m: String?): Color = when (m) {
    null -> C.muted
    in TIRAGE -> C.cool
    in HAUT -> C.brand
    in BAS -> C.effort
    in TRONC -> C.warm
    else -> C.muted
}

/** Pastille de couleur d'un muscle (décorative : le nom du muscle est écrit à côté). */
@Composable
internal fun Pastille(c: Color, size: Int = 10) = Box(Modifier.size(size.dp).clip(CircleShape).background(c))

/** Petite étiquette (objectif, niveau, numéro de séance) ; [accent] pour « Séance en plus ». */
@Composable
internal fun Etiquette(txt: String, accent: Boolean = false) = Text(txt, color = if (accent) C.brand else C.ink, fontSize = 12.sp, lineHeight = 16.sp,
    fontWeight = if (accent) FontWeight.SemiBold else FontWeight.Medium,
    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(if (accent) C.brand.copy(alpha = .12f) else C.chip).padding(horizontal = 8.dp, vertical = 4.dp))

/** Information pratique : pictogramme + texte court ; [desc] lu par TalkBack à la place du texte court. */
@Composable
internal fun InfoPicto(icon: ImageVector, txt: String, desc: String, col: Color = C.muted) =
    Row(Modifier.clearAndSetSemantics { contentDescription = desc }.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = col, modifier = Modifier.size(16.dp))
        Text(txt, color = col, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp))
    }

/** Thème de la semaine en court (« +2 répétitions »), son pictogramme et sa phrase complète (Prog.weekLabel). */
internal fun themeSemaine(w: Int): Triple<ImageVector, String, String> = when {
    Prog.isDl(w) -> Triple(Icons.Default.Spa, t("décharge", "deload"), Prog.weekLabel(w))
    w < Prog.LEGACY -> Triple(Icons.Default.Flag, tr(Prog.W(w).t), Prog.weekLabel(w))
    else -> when (Prog.idx(w)) {
        0 -> Triple(Icons.Default.FitnessCenter, t("charges modérées", "moderate loads"), Prog.weekLabel(w))
        1 -> Triple(Icons.AutoMirrored.Filled.TrendingUp, t("+2 répétitions", "+2 reps"), Prog.weekLabel(w))
        2 -> Triple(Icons.Default.SlowMotionVideo, t("descente lente", "slow lowering"), Prog.weekLabel(w))
        else -> Triple(Icons.Default.TaskAlt, t("3 × 12 propres", "clean 3 × 12"), Prog.weekLabel(w))
    }
}
