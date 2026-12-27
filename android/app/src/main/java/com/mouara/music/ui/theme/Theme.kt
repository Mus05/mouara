package com.mouara.music.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.playback.NowPlaying

/** Mouara palette ("Mutiara Hitam", 2.3): stone neutrals with a trace of rose, and one pearl light. */
@Immutable
data class MouaraColors(
    val dark: Boolean,
    val bg: Color,
    val bgElevated: Color,
    val card: Color,
    val cardPressed: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    val glassTint: Color,
    val glassRim: Color,
    val chip: Color,
    /** Liked songs: the one warm sign that stays whatever the accent. */
    val love: Color = Color(0xFFE0566C),
    val good: Color = Color(0xFF6FA98C),
    val danger: Color = Color(0xFFE5524B),
)

val Pearl = Color(0xFFEAE5E8)
val Ink = Color(0xFF17151A)

val LocalColors = staticCompositionLocalOf { lightColors(Ink) }
val LocalFonts = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

/** Dark ink on light accents (pearl), pearl on dark ones. */
fun onAccent(accent: Color): Color = if (accent.luminance() > 0.5f) Color(0xFF141215) else Color(0xFFF9F7FA)

fun lightColors(accent: Color) = MouaraColors(
    dark = false,
    bg = Color(0xFFF1F0F2),
    bgElevated = Color(0xFFFBFAFC),
    card = Color(0xFFFBFAFC),
    cardPressed = Color(0xFFE6E4E8),
    text = Ink,
    text2 = Color(0xFF5F5A63),
    text3 = Color(0xFF746F78),
    line = Ink.copy(alpha = 0.10f),
    accent = accent,
    onAccent = onAccent(accent),
    glassTint = Color(0xFFFBFAFC).copy(alpha = 0.50f),
    glassRim = Color.White.copy(alpha = 0.75f),
    chip = Color(0xFFE5E3E8),
)

fun darkColors(accent: Color, pureBlack: Boolean) = MouaraColors(
    dark = true,
    bg = if (pureBlack) Color(0xFF000000) else Color(0xFF0B0A0C),
    bgElevated = Color(0xFF18161A),
    card = Color(0xFF151317),
    cardPressed = Color(0xFF221F24),
    text = Color(0xFFF3EFF1),
    text2 = Color(0xFFA8A2A6),
    text3 = Color(0xFF8A8488),
    line = Color(0xFFF0EAEE).copy(alpha = 0.10f),
    accent = accent,
    onAccent = onAccent(accent),
    glassTint = Color(0xFF161418).copy(alpha = 0.50f),
    glassRim = Color.White.copy(alpha = 0.20f),
    chip = Color(0xFF1F1C21),
)

/** "pearl" follows the theme (pearl on dark, ink on light); the colour given here is only its swatch. */
val accentChoices: List<Pair<String, Color>> = listOf(
    "pearl" to Pearl,
    "artwork" to Pearl,
    "rose" to Color(0xFFFF375F),
    "coral" to Color(0xFFFF6B4A),
    "sunset" to Color(0xFFFF9F0A),
    "mint" to Color(0xFF30C48D),
    "ocean" to Color(0xFF0A84FF),
    "lavender" to Color(0xFF8E7CF0),
    "mono" to Color(0xFF8E8E93),
)

/** Every font from the brief; Plus Jakarta Sans is the default. All are variable fonts. */
data class FontChoice(val key: String, val label: String, val res: Int)

val fontChoices = listOf(
    FontChoice("plus_jakarta_sans", "Plus Jakarta Sans", R.font.plus_jakarta_sans),
    FontChoice("inter", "Inter", R.font.inter),
    FontChoice("nunito", "Nunito", R.font.nunito),
    FontChoice("arimo", "Arimo", R.font.arimo),
    FontChoice("albert_sans", "Albert Sans", R.font.albert_sans),
    FontChoice("nunito_sans", "Nunito Sans", R.font.nunito_sans),
    FontChoice("jost", "Jost", R.font.jost),
    FontChoice("figtree", "Figtree", R.font.figtree),
    FontChoice("newsreader", "Newsreader", R.font.newsreader),
    FontChoice("bricolage_grotesque", "Bricolage Grotesque", R.font.bricolage_grotesque),
    FontChoice("gelasio", "Gelasio", R.font.gelasio),
    FontChoice("playfair_display", "Playfair Display", R.font.playfair_display),
    FontChoice("space_grotesk", "Space Grotesk", R.font.space_grotesk),
    FontChoice("rubik", "Rubik", R.font.rubik),
    FontChoice("dm_sans", "DM Sans", R.font.dm_sans),
    FontChoice("jetbrains_mono", "JetBrains Mono", R.font.jetbrains_mono),
    FontChoice("caveat", "Caveat", R.font.caveat),
)

private val familyCache = HashMap<String, FontFamily>()

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
fun fontFamily(key: String): FontFamily = familyCache.getOrPut(key) {
    val res = (fontChoices.firstOrNull { it.key == key } ?: fontChoices.first()).res
    val weights = listOf(300, 400, 500, 600, 700, 800)
    FontFamily(weights.map { w ->
        Font(res, weight = FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    })
}

val Jakarta: FontFamily get() = fontFamily("plus_jakarta_sans")
val Mono: FontFamily get() = fontFamily("jetbrains_mono")

@Immutable
data class MouaraType(
    val largeTitle: TextStyle,
    val title1: TextStyle,
    val title2: TextStyle,
    val title3: TextStyle,
    val headline: TextStyle,
    val body: TextStyle,
    val callout: TextStyle,
    val subhead: TextStyle,
    val footnote: TextStyle,
    val caption: TextStyle,
    val caption2: TextStyle,
)

/** Large type is thin, small type is regular, and medium is the only emphasis. */
fun mouaraType(f: FontFamily) = MouaraType(
    largeTitle = TextStyle(fontFamily = f, fontWeight = FontWeight.Light, fontSize = 38.sp, lineHeight = 45.sp, letterSpacing = (-1.2).sp),
    title1 = TextStyle(fontFamily = f, fontWeight = FontWeight.Light, fontSize = 28.sp, lineHeight = 35.sp, letterSpacing = (-0.8).sp),
    title2 = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.4).sp),
    title3 = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.3).sp),
    headline = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp),
    body = TextStyle(fontFamily = f, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.1).sp),
    callout = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 14.5.sp, lineHeight = 20.sp, letterSpacing = (-0.1).sp),
    subhead = TextStyle(fontFamily = f, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp),
    footnote = TextStyle(fontFamily = f, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    caption = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    caption2 = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

val LocalType = staticCompositionLocalOf { mouaraType(FontFamily.Default) }

object M {
    val c: MouaraColors @Composable get() = LocalColors.current
    val t: MouaraType @Composable get() = LocalType.current
}

@Composable
fun isDarkTheme(): Boolean {
    val mode by Prefs.theme.flow.collectAsState()
    return when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
}

@Composable
fun MouaraTheme(content: @Composable () -> Unit) {
    val dark = isDarkTheme()
    val accentKey by Prefs.accent.flow.collectAsState()
    val pureBlack by Prefs.pureBlack.flow.collectAsState()
    val fontKey by Prefs.font.flow.collectAsState()
    val artAccent by NowPlaying.accent.collectAsState()
    val pearl = if (dark) Pearl else Ink
    val accent = when (accentKey) {
        "pearl" -> pearl
        "artwork" -> Color(artAccent).let { a -> if (a == Color(0xFFFF5C8A)) pearl else readableAccent(a, dark) } // nothing played yet
        else -> accentChoices.firstOrNull { it.first == accentKey }?.second ?: pearl
    }
    val colors = if (dark) darkColors(accent, pureBlack) else lightColors(accent)
    val family = remember(fontKey) { fontFamily(fontKey) }
    val type = remember(family) { mouaraType(family) }
    val view = LocalView.current
    val lightBars = !dark && Bars.dark == 0
    if (!view.isInEditMode) SideEffect {
        val w = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = lightBars
            isAppearanceLightNavigationBars = lightBars
        }
    }
    val scheme = if (dark) darkColorScheme(primary = accent, background = colors.bg, surface = colors.card, onSurface = colors.text, onBackground = colors.text)
    else lightColorScheme(primary = accent, background = colors.bg, surface = colors.card, onSurface = colors.text, onBackground = colors.text)
    CompositionLocalProvider(LocalColors provides colors, LocalType provides type, LocalFonts provides family) {
        MaterialTheme(colorScheme = scheme, typography = androidx.compose.material3.Typography(bodyLarge = type.body), content = content)
    }
}

/** Keeps artwork-derived accents readable on the current background. */
fun readableAccent(c: Color, dark: Boolean): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(c.toArgb(), hsv)
    hsv[1] = hsv[1].coerceIn(0.45f, 0.9f)
    hsv[2] = if (dark) hsv[2].coerceIn(0.75f, 1f) else hsv[2].coerceIn(0.55f, 0.85f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}
