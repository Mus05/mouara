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
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.core.now
import com.mouara.music.playback.NowPlaying

/** Mouara palette: cozy minimal neutrals + one accent. */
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
    val danger: Color = Color(0xFFFF453A),
)

val LocalColors = staticCompositionLocalOf { lightColors(Color(0xFFFF375F)) }
val LocalFonts = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

fun lightColors(accent: Color) = MouaraColors(
    dark = false,
    bg = Color(0xFFF2F2F7),
    bgElevated = Color(0xFFFFFFFF),
    card = Color(0xFFFFFFFF),
    cardPressed = Color(0xFFE9E9EE),
    text = Color(0xFF0B0B0F),
    text2 = Color(0xFF5E616B),
    text3 = Color(0xFF9A9CA5),
    line = Color(0xFFE3E3E8),
    accent = accent,
    onAccent = Color.White,
    glassTint = Color(0xFFFAFAFC).copy(alpha = 0.42f),
    glassRim = Color.White.copy(alpha = 0.7f),
    chip = Color(0xFFE6E7EC),
)

fun darkColors(accent: Color, pureBlack: Boolean) = MouaraColors(
    dark = true,
    bg = if (pureBlack) Color(0xFF000000) else Color(0xFF0E0E12),
    bgElevated = Color(0xFF1C1C1E),
    card = Color(0xFF1C1C1F),
    cardPressed = Color(0xFF2A2A2E),
    text = Color(0xFFF5F5F7),
    text2 = Color(0xFFA0A0A8),
    text3 = Color(0xFF6B6B73),
    line = Color(0xFF2C2C30),
    accent = accent,
    onAccent = Color.White,
    glassTint = Color(0xFF1A1A1E).copy(alpha = 0.42f),
    glassRim = Color.White.copy(alpha = 0.22f),
    chip = Color(0xFF232327),
)

val accentChoices: List<Pair<String, Color>> = listOf(
    "artwork" to Color(0xFFFF375F),
    "rose" to Color(0xFFFF375F),
    "coral" to Color(0xFFFF6B4A),
    "sunset" to Color(0xFFFF9F0A),
    "mint" to Color(0xFF30C48D),
    "ocean" to Color(0xFF0A84FF),
    "lavender" to Color(0xFF8E7CF0),
    "mono" to Color(0xFF8E8E93),
    "custom" to Color(0xFFFF375F),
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

fun mouaraType(f: FontFamily) = MouaraType(
    largeTitle = TextStyle(fontFamily = f, fontWeight = FontWeight.ExtraBold, fontSize = 33.sp, lineHeight = 40.sp, letterSpacing = (-0.6).sp),
    title1 = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 27.sp, lineHeight = 33.sp, letterSpacing = (-0.4).sp),
    title2 = TextStyle(fontFamily = f, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    title3 = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = (-0.2).sp),
    headline = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp),
    body = TextStyle(fontFamily = f, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 22.sp),
    callout = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeight = 20.sp),
    subhead = TextStyle(fontFamily = f, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp),
    footnote = TextStyle(fontFamily = f, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    caption = TextStyle(fontFamily = f, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    caption2 = TextStyle(fontFamily = f, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 13.sp, letterSpacing = 0.2.sp),
)

val LocalType = staticCompositionLocalOf { mouaraType(FontFamily.Default) }

object M {
    val c: MouaraColors @Composable get() = LocalColors.current
    val t: MouaraType @Composable get() = LocalType.current
}

@Composable
fun isDarkTheme(): Boolean {
    val mode by Prefs.theme.flow.collectAsState()
    if (mode == "schedule") return darkByClock()
    return when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
}

/** Dark between two hours of the day, also over midnight. */
fun darkAt(hour: Int, from: Int, to: Int): Boolean = if (from == to) false else if (from < to) hour in from until to else hour >= from || hour < to

@Composable
private fun darkByClock(): Boolean {
    val from by Fx.darkFrom.flow.collectAsState(); val to by Fx.darkTo.flow.collectAsState()
    fun hour() = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val h by androidx.compose.runtime.produceState(hour()) { while (true) { value = hour(); kotlinx.coroutines.delay(30_000) } }
    return darkAt(h, from, to)
}

/** Easier to read: the greys come closer to the text colour and lines are clearer. */
private fun MouaraColors.sharper() = copy(text = if (dark) Color.White else Color.Black, text2 = lerp(text2, text, 0.55f), text3 = lerp(text3, text, 0.5f), line = lerp(line, text, 0.35f), chip = lerp(chip, text, 0.10f))

private fun MouaraType.bolder(): MouaraType {
    fun TextStyle.b() = copy(fontWeight = FontWeight(((fontWeight?.weight ?: 400) + 200).coerceAtMost(800)))
    return MouaraType(largeTitle.b(), title1.b(), title2.b(), title3.b(), headline.b(), body.b(), callout.b(), subhead.b(), footnote.b(), caption.b(), caption2.b())
}

@Composable
fun MouaraTheme(content: @Composable () -> Unit) {
    val dark = isDarkTheme()
    val accentKey by Prefs.accent.flow.collectAsState()
    val pureBlack by Prefs.pureBlack.flow.collectAsState()
    val fontKey by Prefs.font.flow.collectAsState()
    val artAccent by NowPlaying.accent.collectAsState()
    val accent = when (accentKey) {
        "artwork" -> Color(artAccent).let { a -> if (a == Color(0xFFFF5C8A)) Color(0xFFFF375F) else readableAccent(a, dark) }
        "custom" -> Color(Fx.customAccent.now())
        else -> accentChoices.firstOrNull { it.first == accentKey }?.second ?: Color(0xFFFF375F)
    }
    val sharp = Fx.highContrast.now(); val bold = Fx.boldText.now()
    val colors = (if (dark) darkColors(accent, pureBlack) else lightColors(accent)).let { if (sharp) it.sharper() else it }
    val family = remember(fontKey) { fontFamily(fontKey) }
    val type = remember(family, bold) { mouaraType(family).let { if (bold) it.bolder() else it } }
    val corners = Prefs.cornerScale.now()
    SideEffect { com.kyant.shapes.CornerScale.factor = corners / 100f }
    val density = androidx.compose.ui.platform.LocalDensity.current; val scale = Fx.textScale.now()
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val w = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val scheme = if (dark) darkColorScheme(primary = accent, background = colors.bg, surface = colors.card, onSurface = colors.text, onBackground = colors.text)
    else lightColorScheme(primary = accent, background = colors.bg, surface = colors.card, onSurface = colors.text, onBackground = colors.text)
    CompositionLocalProvider(
        LocalColors provides colors, LocalType provides type, LocalFonts provides family,
        com.mouara.music.ui.components.LocalTouchLight provides Fx.on(Fx.touchRipple),
        androidx.compose.ui.platform.LocalDensity provides if (scale == 100) density else androidx.compose.ui.unit.Density(density.density, density.fontScale * scale / 100f),
    ) {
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
