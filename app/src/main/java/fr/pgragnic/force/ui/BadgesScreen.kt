package fr.pgragnic.force.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.pgragnic.force.*
import java.text.SimpleDateFormat
import java.util.Date

/** Progrès → Badges (Philippe, 12 décembre 2026 : « Onglet Badges dans Progrès ») : série de régularité en cours, tolérance du trimestre,
 *  prochain badge de chaque série avec la progression, badges gagnés avec leur date. Tout est calculé à partir de l'historique (Badges.kt). */
@Composable
fun BadgesScreen(onSeance: () -> Unit = {}) {
    val log by Store.log.collectAsState(); val g by GearStore.g.collectAsState()
    val et = remember(log) { Badges.calcul(log, Badges.SEUIL, System.currentTimeMillis()) }
    val df = remember(fr.pgragnic.force.L.en) { SimpleDateFormat("d MMM yyyy", fr.pgragnic.force.L.loc) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Esp.l), verticalArrangement = Arrangement.spacedBy(Esp.m)) {
        // aucun badge : état vide accueillant en tête (design du 13 décembre 2026, point 10)
        if (et.gagnes.isEmpty()) EtatVide(Icons.Filled.EmojiEvents, t("Ton premier badge t'attend", "Your first badge is waiting"),
            t("Termine ta première séance pour le gagner. Ensuite, chaque semaine complète allonge ta série.", "Finish your first workout to earn it. Then each full week extends your streak."),
            if (log.isEmpty()) t("Voir ma première séance", "See my first workout") else null, onAction = onSeance)
        // régularité
        Panel {
            Cap(t("Régularité", "Consistency"))
            Text(when (et.serie) { 0 -> t("Pas de série en cours", "No streak yet"); 1 -> t("1 semaine complète d'affilée", "1 full week in a row")
                else -> t("${et.serie} semaines complètes d'affilée", "${et.serie} full weeks in a row") },
                color = C.ink, style = Ty.titreCarte, modifier = Modifier.padding(top = Esp.s))
            Text(t("Cette semaine : ${et.semaineEnCours} / ${et.parSemaine} séances", "This week: ${et.semaineEnCours} / ${et.parSemaine} workouts"), color = C.muted, style = Ty.legende)
            Text(if (et.toleranceRestante > 0) t("Tolérance du trimestre : une semaine incomplète ne cassera pas la série", "This quarter's allowance: one incomplete week won't break the streak")
                else t("Tolérance du trimestre déjà utilisée : une semaine incomplète cassera la série", "This quarter's allowance is used: an incomplete week will break the streak"),
                color = C.muted, style = Ty.legende)
            et.prochainSemaines?.let { n -> Prochain(t("Prochain badge : $n semaines", "Next badge: $n weeks"), et.serie.coerceAtMost(n), n, t("${et.serie.coerceAtMost(n)} / $n semaines", "${et.serie.coerceAtMost(n)} / $n weeks")) }
                ?: Text(t("Tous les badges de régularité sont gagnés.", "All consistency badges earned."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 8.dp))
        }
        // paliers de séances
        Panel {
            Cap(t("Séances terminées", "Workouts completed"))
            Text(t("${et.seances} séance${if (et.seances > 1) "s" else ""}", "${et.seances} workout${if (et.seances == 1) "" else "s"}"), color = C.ink, style = Ty.titreCarte, modifier = Modifier.padding(top = Esp.s))
            et.prochainSeances?.let { n -> Prochain(if (n == 1) t("Prochain badge : première séance", "Next badge: first workout") else t("Prochain badge : $n séances", "Next badge: $n workouts"),
                et.seances, n, t("${et.seances} / $n séances", "${et.seances} / $n workouts")) }
                ?: Text(t("Tous les badges de séances sont gagnés.", "All workout badges earned."), color = C.muted, style = Ty.legende, modifier = Modifier.padding(top = 8.dp))
        }
        // badges gagnés, du plus récent au plus ancien (aucun : voir l'état vide en tête)
        if (et.gagnes.isNotEmpty()) Panel {
            Cap(t("Badges gagnés", "Badges earned"))
            et.gagnes.sortedByDescending { it.d }.forEach { b ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 6.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = C.brand, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(Badges.nom(b), color = C.ink, style = Ty.texte, fontWeight = FontWeight.SemiBold)
                        Text(df.format(Date(b.d)), color = C.muted, style = Ty.legende)
                    }
                }
            }
        }
        Text(t("Semaine complète : au moins ${et.parSemaine} séances terminées du lundi au dimanche (réglage Séances par semaine). La semaine en cours ne casse jamais la série ; une semaine incomplète par trimestre est pardonnée (elle ne compte pas dans la série).",
            "Full week: at least ${et.parSemaine} workouts completed from Monday to Sunday (Workouts per week setting). The current week never breaks the streak; one incomplete week per quarter is forgiven (it doesn't count in the streak)."),
            color = C.muted, style = Ty.legende)
    }
}

/** Prochain badge d'une série : libellé, barre de progression, « 3 / 4 semaines ». */
@Composable
private fun Prochain(titre: String, v: Int, n: Int, txt: String) {
    Column(Modifier.padding(top = 10.dp).semantics(mergeDescendants = true) {}) {
        Text(titre, color = C.ink, style = Ty.texte, fontWeight = FontWeight.Medium)
        val f = (v.toFloat() / n).coerceIn(0f, 1f)
        Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(C.brand.copy(alpha = .2f))
            .clearAndSetSemantics {}) {   // barre décorative : TalkBack lit le texte « 3 / 4 semaines » dessous
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(C.brand))
        }
        Text(txt, color = C.muted, style = Ty.legende)
    }
}
