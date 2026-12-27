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
import androidx.compose.ui.graphics.lerp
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

/** Mouara palette ("Cozy", 3.0): linen and sage by day, cocoa and lamplight by night, one accent at a time. */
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
    /** The filled part of a thick slider: the accent, spoken softly. */
    val soft: Color,
    /** Liked songs: the one warm sign that stays whatever the accent. */
    val love: Color,
    val good: Color = Color(0xFF6E9A6C),
    val danger: Color = Color(0xFFC9503F),
)

/** Pale and dark ink for words on pictures, whatever the theme. */
val Pearl = Color(0xFFFAF3EA)
val Ink = Color(0xFF2A1F17)

/** The house accents. */
val Sage = Color(0xFF47533F)
val Lamp = Color(0xFFF0CFA6)

val LocalColors = staticCompositionLocalOf { lightColors(Sage) }
val LocalFonts = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

/** Dark ink on light accents (lamplight), pale on dark ones (sage). */
fun onAccent(accent: Color): Color = if (accent.luminance() > 0.42f) Color(0xFF2B1D12) else Color(0xFFFBF7EF)

fun lightColors(accent: Color) = MouaraColors(
    dark = false,
    bg = Color(0xFFEFE9E1),
    bgElevated = Color(0xFFFBF8F3),
    card = Color(0xFFFBF8F3),
    cardPressed = Color(0xFFE6DFD5),
    text = Color(0xFF2C2821),
    text2 = Color(0xFF6A6257),
    text3 = Color(0xFF756C60),
    line = Color(0xFF2C2821).copy(alpha = 0.07f),
    accent = accent,
    onAccent = onAccent(accent),
    glassTint = Color(0xFFFBF8F3).copy(alpha = 0.72f),
    glassRim = Color.White.copy(alpha = 0.60f),
    chip = Color(0xFFE8E1D7),
    soft = if (accent == Sage) Color(0xFFCDD4C0) else lerp(accent, Color(0xFFFBF8F3), 0.68f),
    love = Color(0xFFC2573F),
)

fun darkColors(accent: Color, pureBlack: Boolean) = MouaraColors(
    dark = true,
    bg = if (pureBlack) Color(0xFF000000) else Color(0xFF1F1814),
    bgElevated = Color(0xFF352A23),
    card = if (pureBlack) Color(0xFF1C1613) else Color(0xFF2D241E),
    cardPressed = Color(0xFF3A2F27),
    text = Color(0xFFF5ECE3),
    text2 = Color(0xFFBDAB9B),
    text3 = Color(0xFFA39181),
    line = Color(0xFFF5ECE3).copy(alpha = 0.07f),
    accent = accent,
    onAccent = onAccent(accent),
    glassTint = Color(0xFF2D241E).copy(alpha = 0.72f),
    glassRim = Color.White.copy(alpha = 0.10f),
    chip = Color(0xFF3A2F27),
    soft = if (accent == Lamp) Color(0xFF5C4231) else lerp(accent, Color(0xFF2D241E), 0.70f),
    love = Color(0xFFEE9079),
    danger = Color(0xFFEC7B66),
)

/** "pearl" is the house accent (sage by day, lamplight by night); the colour given here is only its swatch. */
val accentChoices: List<Pair<String, Color>> = listOf(
    "pearl" to Sage,
    "artwork" to Lamp,
    "rose" to Color(0xFFC9657A),
    "coral" to Color(0xFFD9785C),
    "sunset" to Color(0xFFDDA353),
    "mint" to Color(0xFF6FA98A),
    "ocean" to Color(0xFF5E8FB0),
    "lavender" to Color(0xFF9485B8),
    "mono" to Color(0xFF8E857C),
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

/** Soft and even: titles in semibold, words in regular, and only a few sizes. */
fun mouaraType(f: FontFamily) = MouaraType(
    largeTitle = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 31.sp, lineHeight = 38.sp, letterSpacing = (-1.0).sp),
    title1 = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 27.sp, lineHeight = 33.sp, letterSpacing = (-0.8).sp),
    title2 = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.5).sp),
    title3 = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, lineHeight = 24.sp, letterSpacing = (-0.4).sp),
    headline = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.3).sp),
    body = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp),
    callout = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = (-0.2).sp),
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
    val house = if (dark) Lamp else Sage
    val accent = when (accentKey) {
        "pearl" -> house
        "artwork" -> Color(artAccent).let { a -> if (a == Color(0xFFFF5C8A)) house else readableAccent(a, dark) } // nothing played yet
        else -> accentChoices.firstOrNull { it.first == accentKey }?.second ?: house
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
    hsv[1] = if (dark) hsv[1].coerceIn(0.22f, 0.50f) else hsv[1].coerceIn(0.30f, 0.62f) // softened, so it belongs in the room
    hsv[2] = if (dark) hsv[2].coerceIn(0.84f, 0.96f) else hsv[2].coerceIn(0.34f, 0.46f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}
