package fr.pgragnic.force.ui

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.toArgb

/**
 * Couleurs de l'appli. Depuis le 14 novembre 2026 : Material 3, couleur de marque indigo #4C5BD4
 * (Philippe : « Partons sur l'indigo en material 3 », puis « Oui » à : indigo par défaut + option « Couleurs du fond d'écran »).
 * Palette générée par material-color-utilities (SchemeFidelity, graine #4C5BD4).
 * Les couleurs qui portent une information (phases de séance, récupération) ne dépendent pas de la marque.
 */
object C {
    /** "auto", "light" ou "dark" */
    var mode by mutableStateOf("auto")
    var sysDark by mutableStateOf(true)
    /** Material You : couleurs tirées du fond d'écran (Android 12 et plus) */
    var dyn by mutableStateOf(false)
    val dynOk get() = android.os.Build.VERSION.SDK_INT >= 31
    private var app: Context? = null
    val dark get() = when (mode) { "dark" -> true; "light" -> false; else -> sysDark }
    val DARK = darkColorScheme(primary = Color(0xFFA9C7FF), onPrimary = Color(0xFF003063), primaryContainer = Color(0xFF3B90FF), onPrimaryContainer = Color(0xFF00224A), inversePrimary = Color(0xFF005DB7), secondary = Color(0xFFAAC7FD), onSecondary = Color(0xFF0C305D), secondaryContainer = Color(0xFF2B4978), onSecondaryContainer = Color(0xFF9CB9EE), tertiary = Color(0xFFFFB68C), onTertiary = Color(0xFF532200), tertiaryContainer = Color(0xFFE76E0D), onTertiaryContainer = Color(0xFF3D1700), background = Color(0xFF10131A), onBackground = Color(0xFFE0E2EC), surface = Color(0xFF10131A), onSurface = Color(0xFFE0E2EC), surfaceVariant = Color(0xFF414754), onSurfaceVariant = Color(0xFFC1C6D6), surfaceTint = Color(0xFFA9C7FF), inverseSurface = Color(0xFFE0E2EC), inverseOnSurface = Color(0xFF2D3038), error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6), outline = Color(0xFF8B919F), outlineVariant = Color(0xFF414754), scrim = Color(0xFF000000), surfaceBright = Color(0xFF363941), surfaceContainer = Color(0xFF1C2027), surfaceContainerHigh = Color(0xFF262A31), surfaceContainerHighest = Color(0xFF31353D), surfaceContainerLow = Color(0xFF181C23), surfaceContainerLowest = Color(0xFF0B0E15), surfaceDim = Color(0xFF10131A))
    val LIGHT = lightColorScheme(primary = Color(0xFF005BB2), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFF0073DF), onPrimaryContainer = Color(0xFFFEFCFF), inversePrimary = Color(0xFFA9C7FF), secondary = Color(0xFF425F8E), onSecondary = Color(0xFFFFFFFF), secondaryContainer = Color(0xFFAAC7FD), onSecondaryContainer = Color(0xFF355382), tertiary = Color(0xFF964400), onTertiary = Color(0xFFFFFFFF), tertiaryContainer = Color(0xFFBD5700), onTertiaryContainer = Color(0xFFFFFBFF), background = Color(0xFFF9F9FF), onBackground = Color(0xFF181C23), surface = Color(0xFFF9F9FF), onSurface = Color(0xFF181C23), surfaceVariant = Color(0xFFDDE2F3), onSurfaceVariant = Color(0xFF414754), surfaceTint = Color(0xFF005DB7), inverseSurface = Color(0xFF2D3038), inverseOnSurface = Color(0xFFEEF0FB), error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF), errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF93000A), outline = Color(0xFF717785), outlineVariant = Color(0xFFC1C6D6), scrim = Color(0xFF000000), surfaceBright = Color(0xFFF9F9FF), surfaceContainer = Color(0xFFEBEDF8), surfaceContainerHigh = Color(0xFFE6E8F2), surfaceContainerHighest = Color(0xFFE0E2EC), surfaceContainerLow = Color(0xFFF1F3FD), surfaceContainerLowest = Color(0xFFFFFFFF), surfaceDim = Color(0xFFD7DAE4))

    private var cache: Triple<Boolean, Boolean, ColorScheme>? = null
    /** Schéma Material courant (marque ou fond d'écran). */
    val s: ColorScheme get() {
        val d = dark; val y = dyn && dynOk && app != null
        cache?.let { if (it.first == d && it.second == y) return it.third }
        // style « Fitness » (Philippe, 14 novembre 11 h 15 : « Ok » à la voie mélangée inspirée d'Apple Fitness) :
        // fond noir et cartes gris très foncé en sombre ; fond gris clair et cartes blanches en clair
        // style épuré (Philippe, 14 novembre 14 h 39 : « Mon sentiment cest que l'application est trop chargée, que penses-tu d'un style épuré comme ça ? »,
        // 14 h 40 : « Couleur franche », 14 h 44 : « Partons sur le bleu vif ») : fond blanc cassé et tuiles blanches, ou gris très foncé en sombre
        val cs = (if (y) (if (d) dynamicDarkColorScheme(app!!) else dynamicLightColorScheme(app!!)) else if (d) DARK else LIGHT).let {
            // thème sombre soigné (design du 13 décembre 2026, point 9 ; Philippe, 5 h 56 : « 9. Ok ») : fond presque noir et cartes légèrement bleutées
            // au lieu du gris pur, séparateurs discrets. Contrastes (WCAG) : texte #EEF1F6 17,2:1 sur le fond #0B0D12, 15,3:1 sur les cartes #161B24 ;
            // gris secondaire #9AA3B2 7,6:1 sur le fond, 6,8:1 sur les cartes, 5,7:1 sur les pastilles #232A36
            if (d) it.copy(background = Color(0xFF0B0D12), surface = Color(0xFF0B0D12), surfaceContainerLowest = Color(0xFF0B0D12), surfaceContainerLow = Color(0xFF11151C),
                surfaceContainer = Color(0xFF161B24), surfaceContainerHigh = Color(0xFF161B24), surfaceContainerHighest = Color(0xFF232A36), outlineVariant = Color(0xFF262D3A),
                onSurface = Color(0xFFEEF1F6), onSurfaceVariant = Color(0xFF9AA3B2), onBackground = Color(0xFFEEF1F6),
                // composants Material (interrupteurs, champs, boutons, barres) dans le bleu de marque, plus l'ancien bleu clair #A9C7FF
                primary = Color(0xFF1E88FF), onPrimary = Color(0xFF0B0D12), surfaceTint = Color(0xFF1E88FF))
                .let { c -> if (y) it.copy(background = c.background, surface = c.surface, surfaceContainerLowest = c.surfaceContainerLowest, surfaceContainerLow = c.surfaceContainerLow,
                    surfaceContainer = c.surfaceContainer, surfaceContainerHigh = c.surfaceContainerHigh, surfaceContainerHighest = c.surfaceContainerHighest, outlineVariant = c.outlineVariant,
                    onSurface = c.onSurface, onSurfaceVariant = c.onSurfaceVariant, onBackground = c.onBackground) else c }
            else it.copy(background = Color(0xFFF7F6F2), surface = Color(0xFFF7F6F2), surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF1F0EC),
                surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFEDECE7), outlineVariant = Color(0xFFEDECE7),
                // gris secondaire foncé de #8A8A86 (3,2:1) à #6B6B67 : 4,95:1 sur le fond #F7F6F2, 5,35:1 sur les tuiles blanches, 4,52:1 sur les pastilles #EDECE7
                // (rapport de pré-lancement Google ; revue du 12 décembre 2026, E5)
                onSurface = Color(0xFF111111), onSurfaceVariant = Color(0xFF6B6B67), onBackground = Color(0xFF111111))
                // composants Material dans le bleu de marque #006EDC (l'ancien #005BB2 du schéma généré n'était plus la couleur de l'appli)
                .let { c -> if (y) c else c.copy(primary = Color(0xFF006EDC), onPrimary = Color.White, surfaceTint = Color(0xFF006EDC)) }
        }
        cache = Triple(d, y, cs); return cs
    }
    private fun p(d: Long, l: Long) = Color(if (dark) d else l)
    // neutres et marque : tirés du schéma Material
    val bg get() = s.surface; val surface get() = s.surfaceContainerHigh; val ink get() = s.onSurface
    val muted get() = s.onSurfaceVariant; val line get() = s.outlineVariant
    /** or rose (sombre) / cuivre (clair) ; avec Material You, la couleur du fond d'écran */
    // Bleu de marque légèrement foncé en thème clair (Philippe, 12 décembre 2026 13 h 13, « 6. Oui ») : #1E88FF donnait 3,5:1 avec le texte blanc.
    // #006EDC est le bleu le plus proche de #1E88FF (écart de couleur CIELAB ΔE 10,6) qui atteint 4,5:1 à la fois pour le texte blanc posé dessus
    // (4,93:1) et pour ce bleu utilisé comme couleur de texte sur le fond clair #F7F6F2 (4,55:1). En thème sombre, #1E88FF reste : en texte sur le fond
    // noir il donne 5,5:1, et un bleu plus foncé y descendrait sous 4,5:1 (aucun bleu ne passe 4,5:1 dans les deux usages sur fond noir).
    val brand get() = if (dyn && dynOk) s.primary else Color(if (dark) 0xFF1E88FF else 0xFF006EDC); val onBrand get() = if (dyn && dynOk) s.onPrimary else if (dark) Color(0xFF0B0D12) else Color.White
    // Texte sur le bleu en thème sombre : le blanc ne donnait que 3,5:1 sur #1E88FF ; le presque noir #0B0D12 donne 5,6:1 (design du 13 décembre 2026, point 9).
    // En clair, blanc sur #006EDC : 4,9:1.
    /** fond teinté de bleu (pastilles d'action, puces) et texte bleu posé dessus : 5,5:1 en clair (#005BB2), 5,7:1 en sombre (#4DA0FF) */
    val brandTint get() = brand.copy(alpha = if (dark) .12f else .10f)
    val onBrandTint get() = if (dyn && dynOk) s.primary else Color(if (dark) 0xFF4DA0FF else 0xFF005BB2)
    /** dégradé or rose des boutons principaux et du segment choisi, texte foncé dessus */
    val gold1 get() = brand; val gold2 get() = brand; val onGold get() = onBrand
    /** cartes : léger dégradé et filet cuivré */
    val card1 get() = s.surfaceContainerHigh; val card2 get() = s.surfaceContainerHigh; val rim get() = Color.Transparent
    /** fond d'un segment ou d'une pastille neutre */
    val chip get() = s.surfaceContainerHighest
    val brandC get() = s.primaryContainer; val onBrandC get() = s.onPrimaryContainer
    val sel get() = s.secondaryContainer; val onSel get() = s.onSecondaryContainer
    /** segment choisi d'un sélecteur (gris clair sur piste foncée, blanc sur piste claire) */
    val segOn get() = p(0xFF343D4D, 0xFFFFFFFF)
    // scène du personnage 3D
    // en sombre, scène de la teinte des cartes (bleutée) pour ne pas trancher en gris pur au milieu des cartes
    val stage get() = p(0xFF161B24, 0xFFFFFFFF); val stage2 get() = p(0xFF1D2330, 0xFFF1F0EC); val stage3 get() = p(0xFF262D3A, 0xFFE4E3DE)
    // couleurs porteuses d'information : inchangées
    val effort get() = p(0xFF2EC089, 0xFF0E8A5E); val rest get() = p(0xFF5E93F2, 0xFF2B63CC); val switch get() = p(0xFFE66AAE, 0xFFB4307A)
    val warm get() = p(0xFFE3A33E, 0xFFB87412); val cool get() = p(0xFFA88DEC, 0xFF7556C0); val hot get() = p(0xFFE0453A, 0xFFC2410C)
    val danger get() = p(0xFFF06A6A, 0xFFD23B3B); val fig get() = p(0xFFB9C6CF, 0xFF5B6B78); val mat get() = p(0xFF25333C, 0xFFC9D6D2)
    val db get() = p(0xFF1F9E6F, 0xFF0E8A5E)
    val mrest get() = p(0xFFD5D8DC, 0xFFDDE0E3) /* gris clair façon écorché */; val mhot get() = p(0xFFE0453A, 0xFFD7372C)
    /** Texte posé sur une pastille de phase (vert, bleu…). */
    val onColor get() = if (dark) Color(0xFF06261A) else Color.White
    fun phase(k: String) = when (k) { "work" -> effort; "rest" -> rest; "switch" -> switch; "warm" -> warm; "cool" -> cool; else -> muted }
    fun rgb(c: Color) = c.toArgb() and 0xFFFFFF

    fun load(ctx: Context) {
        app = ctx.applicationContext
        sysDark = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val sp = ctx.getSharedPreferences("force", Context.MODE_PRIVATE)
        mode = sp.getString("theme", "auto") ?: "auto"; dyn = sp.getBoolean("dyn", false) }
    fun save(ctx: Context, m: String) { mode = m; ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().putString("theme", m).apply() }
    fun saveDyn(ctx: Context, on: Boolean) { dyn = on; ctx.getSharedPreferences("force", Context.MODE_PRIVATE).edit().putBoolean("dyn", on).apply() }
}

val PLAB = mapOf("prep" to "PRÊT ?", "warm" to "ÉCHAUFFEMENT", "work" to "EFFORT", "rest" to "PAUSE", "cool" to "RETOUR AU CALME", "switch" to "CHANGEMENT")

/** Une seule police, Inter, droite et nette (style épuré du 14 novembre). Nom « Rounded » gardé pour ne pas toucher aux appels. */
val Rounded = FontFamily(
    Font(fr.pgragnic.force.R.font.inter_400, FontWeight.Normal), Font(fr.pgragnic.force.R.font.inter_400, FontWeight.Light),
    Font(fr.pgragnic.force.R.font.inter_500, FontWeight.Medium), Font(fr.pgragnic.force.R.font.inter_600, FontWeight.SemiBold),
    Font(fr.pgragnic.force.R.font.inter_700, FontWeight.Bold), Font(fr.pgragnic.force.R.font.inter_800, FontWeight.ExtraBold),
    Font(fr.pgragnic.force.R.font.inter_800, FontWeight.Black))
val Serif = Rounded

/** Tuile épurée : blanche (ou bleutée très foncée), coins arrondis, sans contour ni dégradé. Un seul rayon de carte : [RAYON_CARTE]. */
fun androidx.compose.ui.Modifier.glam(r: Int = RAYON_CARTE) = this.clip(androidx.compose.foundation.shape.RoundedCornerShape(r.dp)).background(C.card1)

/** Fond des boutons principaux : la couleur d'accent, unie. */
val goldBrush get() = androidx.compose.ui.graphics.SolidColor(C.brand)

/**
 * Hiérarchie typographique fixe (design du 13 décembre 2026, point 8 ; Philippe, 5 h 56 : « 8. Ok ») : trois tailles de titre
 * (grand titre d'écran 28, titre de carte 18, petit titre de section en capitales 12), une taille de texte courant (15) et une de légende (13).
 * Interlignes en « em » : ils suivent la taille du texte, y compris quand un écran donne sa propre taille.
 */
object Ty {
    val titreEcran = TextStyle(fontFamily = Rounded, fontSize = 28.sp, lineHeight = 1.2.em, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.6).sp)
    val titreCarte = TextStyle(fontFamily = Rounded, fontSize = 18.sp, lineHeight = 1.25.em, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp)
    /** à écrire en capitales (voir Cap) */
    val section = TextStyle(fontFamily = Rounded, fontSize = 12.sp, lineHeight = 1.35.em, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
    val texte = TextStyle(fontFamily = Rounded, fontSize = 15.sp, lineHeight = 1.4.em)
    val legende = TextStyle(fontFamily = Rounded, fontSize = 13.sp, lineHeight = 1.35.em)
    /** grand chiffre d'une tuile (pas un titre) */
    val chiffre = TextStyle(fontFamily = Rounded, fontSize = 28.sp, lineHeight = 1.15.em, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp)
}

/** Espacements réguliers (échelle 4 / 8 / 12 / 16 / 24 dp). */
object Esp { val xs = 4.dp; val s = 8.dp; val m = 12.dp; val l = 16.dp; val xl = 24.dp }

/** Rayon unique des cartes (dp) ; RAYON_PETIT pour les éléments posés dans une carte (pastilles, champs, boutons secondaires). */
const val RAYON_CARTE = 20
const val RAYON_PETIT = 12

// styles Material calés sur la même échelle : tout Text sans taille prend le texte courant (15), les boutons 15 demi-gras,
// les titres des fenêtres le titre de carte
private val Typo = Typography().let { t ->
    Typography(displayLarge = t.displayLarge.copy(fontFamily = Rounded), displayMedium = t.displayMedium.copy(fontFamily = Rounded), displaySmall = t.displaySmall.copy(fontFamily = Rounded),
        headlineLarge = Ty.titreEcran, headlineMedium = Ty.titreEcran, headlineSmall = Ty.titreCarte,
        titleLarge = Ty.titreCarte, titleMedium = Ty.titreCarte.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp), titleSmall = Ty.legende.copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = Ty.texte, bodyMedium = Ty.texte, bodySmall = Ty.legende,
        labelLarge = Ty.texte.copy(fontWeight = FontWeight.SemiBold, lineHeight = 1.25.em), labelMedium = Ty.legende.copy(fontWeight = FontWeight.Medium), labelSmall = Ty.section.copy(letterSpacing = 0.5.sp))
}

@Composable
fun ForceTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = C.s, typography = Typo, content = content)
}
