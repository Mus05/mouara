package com.mouara.music.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle

/*
 * "Mutiara Hitam" (black pearl), Mouara 2.3: calm stone surfaces, thin large type, one pearl light, and the artwork as
 * the only strong colour. Everything the screens share about shape and tone lives here; do not add loose radii,
 * bright gradients or heavy weights in the screens.
 */

/** The only corner sizes in the app: small covers, cards, panels, sheets. */
object Round {
    val s = RoundedRectangle(10.dp)
    val m = RoundedRectangle(16.dp)
    val l = RoundedRectangle(22.dp)
    val xl = RoundedRectangle(28.dp)
}

/** One family of deep colours, from the still water at the edge to the light where the drop fell. */
@Immutable
class Tone(deep: Long, r1: Long, r2: Long, r3: Long, core: Long) {
    val deep = Color(deep); val r1 = Color(r1); val r2 = Color(r2); val r3 = Color(r3); val core = Color(core)
}

object Tones {
    val garnet = Tone(0xFF2B0D16, 0xFF4A1826, 0xFF5B2030, 0xFF7E3344, 0xFFC97F82)
    val teal = Tone(0xFF0B1B1E, 0xFF12282C, 0xFF19383D, 0xFF275257, 0xFF6FA3A3)
    val indigo = Tone(0xFF161325, 0xFF25213A, 0xFF322C4F, 0xFF4C4474, 0xFFA79CC9)
    val bronze = Tone(0xFF1D140D, 0xFF33251A, 0xFF463324, 0xFF6A4E36, 0xFFC09A78)
    val slate = Tone(0xFF0D1522, 0xFF182338, 0xFF22324E, 0xFF34496E, 0xFF8CA3C7)
    val moss = Tone(0xFF0F1911, 0xFF1A291D, 0xFF26392A, 0xFF3B5540, 0xFF93AF92)
    val rosewood = Tone(0xFF22101A, 0xFF3A1D2E, 0xFF50293F, 0xFF734059, 0xFFC893AC)
    val graphite = Tone(0xFF121115, 0xFF1E1C22, 0xFF2A2830, 0xFF3E3B47, 0xFF9A95A6)
    val all = listOf(garnet, teal, indigo, bronze, slate, rosewood, moss, graphite)
    fun at(i: Int) = all[Math.floorMod(i, all.size)]
}

/** Where the drop fell, so covers of the same tone still differ. */
private val places = listOf(0.80f to 0.24f, 0.06f to 0.92f, 0.5f to 0.42f, 0.98f to 0.04f, 0.16f to 0.10f, 0.92f to 0.80f)

/**
 * Mouara's own cover: rings spreading from one drop of water, in a single tone. [breath] (-1..1) lets the rings move
 * a little. With [words] the lower part darkens so text on it stays readable.
 */
fun Modifier.ripples(tone: Tone, place: Int = 0, words: Boolean = true, breath: () -> Float = { 0f }): Modifier = drawBehind {
    val (px, py) = places[Math.floorMod(place, places.size)]
    val at = Offset(size.width * px, size.height * py)
    val r = size.maxDimension * 0.86f
    val b = breath()
    drawRect(tone.r1)
    drawCircle(tone.r2, r * (0.78f + 0.022f * b), at)
    drawCircle(tone.r3, r * (0.52f + 0.018f * b), at)
    drawCircle(lerp(tone.r3, tone.core, 0.20f), r * (0.29f + 0.014f * b), at)
    drawCircle(lerp(tone.r3, tone.core, 0.62f), r * (0.105f + 0.008f * b), at)
    if (words) drawRect(Brush.verticalGradient(0.30f to tone.deep.copy(alpha = 0f), 1f to tone.deep.copy(alpha = 0.94f)))
}

/** A hairline that catches light at the top left: the edge of cut stone. */
fun Modifier.edge(shape: Shape, strength: Float = 1f): Modifier = border(
    0.7.dp,
    Brush.linearGradient(listOf(Color.White.copy(alpha = 0.26f * strength), Color.White.copy(alpha = 0.04f * strength), Color.White.copy(alpha = 0.10f * strength))),
    shape,
)

/** The one card surface: a step above the page with a hairline around it. */
@Composable
fun Modifier.card(shape: Shape = Round.l): Modifier = clip(shape).background(M.c.card).border(0.7.dp, M.c.line, shape)

/** Artwork colours used as light: pale ones are held back on the dark page, or they turn it milky. */
fun Color.asLight(dark: Boolean): Color = if (!dark) this else lerp(this, Color.Black, ((luminance() - 0.18f) * 0.9f).coerceIn(0f, 0.62f))

/** Digits of equal width, so times and counters do not wobble. */
fun TextStyle.figures(): TextStyle = copy(fontFeatureSettings = "tnum")

/** White status bar icons while something dark covers the screen, whatever the theme. */
object Bars { internal var dark by mutableIntStateOf(0) }

@Composable
fun DarkBars(on: Boolean = true) {
    DisposableEffect(on) {
        if (on) Bars.dark++
        onDispose { if (on) Bars.dark-- }
    }
}

/** Screens that are dark whatever the theme (driving, desk, recap): dark colours inside, white status bar icons above. */
@Composable
fun DarkStage(content: @Composable () -> Unit) {
    DarkBars()
    CompositionLocalProvider(LocalColors provides darkColors(Pearl, pureBlack = false), content = content)
}
