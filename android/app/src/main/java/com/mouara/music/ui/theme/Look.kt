package com.mouara.music.ui.theme

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R

/*
 * The original Mouara look, refined (3.1): white cards on a cool page, ink buttons, one rose for what is alive, and artwork
 * as the only strong colour. Everything the screens share about shape and tone lives here; do not add loose radii, borders
 * or gradients in the screens. Page gutter: 20 dp. Between tiles: 10 dp. Between sections: 30 dp.
 */

/** The only corner sizes in the app: small covers, tiles and covers, cards, sheets. */
object Round {
    val s = RoundedRectangle(13.dp)
    val m = RoundedRectangle(18.dp)
    val l = RoundedRectangle(22.dp)
    val xl = RoundedRectangle(28.dp)
}

/** The page gutter and the space between tiles, the same on every screen. */
val Gutter = 20.dp
val Gap = 10.dp

/** The one card surface: white on the cool page with the faintest shadow by day, a step lighter than the page by night. */
@Composable
fun Modifier.card(shape: Shape = Round.l): Modifier = (if (M.c.dark) this else shadow(7.dp, shape, clip = false, ambientColor = Ink.copy(alpha = 0.10f), spotColor = Ink.copy(alpha = 0.16f)))
    .clip(shape).background(M.c.card)

/** The shadow of the few things that float: covers, the bottom bar. Night needs hardly any. */
@Composable
fun Modifier.lift(shape: Shape, height: Dp = 18.dp, tint: Color = Ink): Modifier =
    shadow(height, shape, clip = false, ambientColor = tint.copy(alpha = if (M.c.dark) 0.5f else 0.26f), spotColor = tint.copy(alpha = if (M.c.dark) 0.7f else 0.36f))

/** Artwork colours used as light: pale ones are held back on the dark page, or they turn it milky. */
fun Color.asLight(dark: Boolean): Color = if (!dark) this else lerp(this, Color.Black, ((luminance() - 0.18f) * 0.9f).coerceIn(0f, 0.62f))

/** Digits of equal width, so times and counters do not wobble. */
fun TextStyle.figures(): TextStyle = copy(fontFeatureSettings = "tnum")

// ---------------------------------------------------------------------------------------------- scenes

/** Mouara's own pictures, for everything that has no artwork of its own: moods, stations, mixes, the recap. */
enum class Scene(val res: Int) {
    Tea(R.drawable.scene_teh), Lamp(R.drawable.scene_lampu), Knit(R.drawable.scene_kait), Hills(R.drawable.scene_bukit),
    Window(R.drawable.scene_tingkap), Sea(R.drawable.scene_ombak), Moon(R.drawable.scene_bulan), Rain(R.drawable.scene_hujan),
    Road(R.drawable.scene_lebuh), Silk(R.drawable.scene_sutera), Ink(R.drawable.scene_dakwat), Clouds(R.drawable.scene_awan),
    Candle(R.drawable.scene_lilin), Record(R.drawable.scene_rekod);

    companion object {
        /** Order for things known only by their place in a list: neighbours never look alike. */
        private val mixed = listOf(Tea, Ink, Silk, Hills, Record, Moon, Knit, Rain, Window, Sea, Candle, Road, Clouds, Lamp)
        fun at(i: Int) = mixed[Math.floorMod(i, mixed.size)]

        private val words = listOf(
            Moon to listOf("sleep", "tidur", "night", "malam", "ambient"), Silk to listOf("romance", "jiwang", "cinta", "love", "r&b", "soul"),
            Tea to listOf("chill", "santai", "relax", "coffee", "kopi", "feel good", "acoustic", "akustik"), Lamp to listOf("focus", "fokus", "study", "belajar"),
            Road to listOf("commute", "memandu", "drive", "perjalanan", "workout", "senaman", "energ", "tenaga", "rock", "metal"),
            Rain to listOf("party", "parti", "dance", "electronic", "elektronik", "hujan", "rain", "k-pop"), Record to listOf("jazz", "blues", "decade", "dekad", "nostalg", "90", "80", "70", "classic", "klasik", "hip"),
            Hills to listOf("morning", "pagi", "folk", "country", "indie", "world"), Sea to listOf("sunset", "senja", "summer", "reggae", "latin", "tropical"),
            Candle to listOf("sad", "sedih", "piano", "gospel", "christian", "spirit", "raya"), Knit to listOf("family", "keluarga", "kid", "kanak", "melayu", "malay", "nusantara", "lokal"),
            Clouds to listOf("new", "baharu", "release", "pop"),
        )
        /** The picture that suits a mood's name, or a steady one from its place in the list. */
        fun forName(name: String, i: Int): Scene {
            val n = name.lowercase()
            return words.firstOrNull { (_, w) -> w.any { it in n } }?.first ?: at(i)
        }
    }
}

@Composable
fun ScenePicture(scene: Scene, modifier: Modifier = Modifier, shape: Shape = Round.m) {
    Image(painterResource(scene.res), null, modifier.clip(shape), contentScale = ContentScale.Crop)
}

/** Darkens the lower part of a picture so pale words on it stay readable. */
fun Modifier.wordsBelow(from: Float = 0.35f, strength: Float = 0.80f): Modifier =
    background(Brush.verticalGradient(from to Ink.copy(alpha = 0f), 1f to Color(0xFF0A0A0E).copy(alpha = strength)))

// ---------------------------------------------------------------------------------------------- the player's room

/**
 * The room takes the colour of the cover: one quiet hue for the page and its panels, and the accent as its deepest
 * (day) or brightest (night) tone. The lightness is fixed, so every cover gives readable words.
 */
fun roomColors(palette: List<Int>, base: MouaraColors, keepAccent: Boolean): MouaraColors {
    val hsl = FloatArray(3)
    // The first colour with something to say; black and white covers keep the cool house grey.
    // The muted one (second) is asked first: it makes the calmer room.
    val seed = (palette.drop(1).take(1) + palette.take(1) + palette.drop(2).take(2)).firstOrNull { ColorUtils.colorToHSL(it, hsl); hsl[1] > 0.14f && hsl[2] in 0.08f..0.92f }
    val hue = if (seed != null) hsl[0] else 240f
    val sat = if (seed != null) hsl[1].coerceIn(0.14f, 0.60f) else 0.06f
    fun tone(s: Float, l: Float) = Color(ColorUtils.HSLToColor(floatArrayOf(hue, s.coerceIn(0f, 1f), l)))
    val accent = if (keepAccent) base.accent else if (base.dark) tone(0.42f + sat * 0.5f, 0.80f) else tone(0.12f + sat * 0.35f, 0.27f)
    return if (base.dark) base.copy(
        bg = tone(sat * 0.62f, 0.145f), bgElevated = tone(sat * 0.55f, 0.24f), card = tone(sat * 0.55f, 0.225f), cardPressed = tone(sat * 0.5f, 0.28f), chip = tone(sat * 0.55f, 0.27f),
        text = tone(0.40f, 0.945f), text2 = tone(0.24f, 0.745f), text3 = tone(0.18f, 0.66f), accent = accent, onAccent = onAccent(accent), soft = tone(sat * 0.7f, 0.33f),
    ) else base.copy(
        bg = tone(sat * 0.62f, 0.855f), bgElevated = tone(sat * 0.6f, 0.93f), card = tone(sat * 0.6f, 0.915f), cardPressed = tone(sat * 0.5f, 0.82f), chip = tone(sat * 0.55f, 0.80f),
        text = tone(0.20f, 0.145f), text2 = tone(0.12f, 0.335f), text3 = tone(0.10f, 0.385f), accent = accent, onAccent = onAccent(accent), soft = tone(sat * 0.6f, 0.77f),
    )
}

/** Hands [colors] to everything inside. */
@Composable
fun Room(colors: MouaraColors, content: @Composable () -> Unit) = CompositionLocalProvider(LocalColors provides colors, content = content)

// ---------------------------------------------------------------------------------------------- status bar

/** White status bar icons while something dark covers the screen, whatever the theme. */
object Bars { internal var dark by mutableIntStateOf(0) }

@Composable
fun DarkBars(on: Boolean = true) {
    DisposableEffect(on) {
        if (on) Bars.dark++
        onDispose { if (on) Bars.dark-- }
    }
}

/** Screens that are dark whatever the theme (desk, recap): the night colours inside, white status bar icons above. */
@Composable
fun DarkStage(content: @Composable () -> Unit) {
    DarkBars()
    Room(darkColors(Night, pureBlack = false), content)
}
