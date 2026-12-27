package com.mouara.music.ui.player

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mouara.music.core.Prefs

/**
 * How the phone is tilted, -1..1 on both axes, around however it is being held: the resting position follows slowly,
 * so lying in bed or sitting up both feel neutral. Zero (and no sensor) when the setting or animations are off.
 */
@Composable
fun rememberTilt(): State<Offset> {
    val ctx = LocalContext.current
    val tilt = remember { mutableStateOf(Offset.Zero) }
    val on by Prefs.art3d.flow.collectAsState()
    val moves = com.mouara.music.core.Fx.moves()
    DisposableEffect(on, moves) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val s = sm?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (!on || !moves || s == null) { tilt.value = Offset.Zero; return@DisposableEffect onDispose { } }
        val l = object : SensorEventListener {
            private var sx = 0f; private var sy = 0f; private var rx = 0f; private var ry = 0f; private var first = true
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            override fun onSensorChanged(e: SensorEvent) {
                val x = -e.values[0] / 9.81f; val y = e.values[1] / 9.81f
                if (first) { first = false; sx = x; sy = y; rx = x; ry = y }
                sx += (x - sx) * 0.16f; sy += (y - sy) * 0.16f
                rx += (sx - rx) * 0.008f; ry += (sy - ry) * 0.008f
                val n = Offset(((sx - rx) * 2.6f).coerceIn(-1f, 1f), ((sy - ry) * 2.6f).coerceIn(-1f, 1f))
                // A phone lying still trembles a little all the time: too little to see, but every step would draw the page again.
                if ((n - tilt.value).getDistance() > 0.012f) tilt.value = n
            }
        }
        sm!!.registerListener(l, s, SensorManager.SENSOR_DELAY_GAME)
        onDispose { sm.unregisterListener(l) }
    }
    return tilt
}

/** A cover you could pick up: leans with the phone, with light sliding over it. */
fun Modifier.card3d(tilt: State<Offset>): Modifier = this
    .graphicsLayer { val t = tilt.value; rotationY = t.x * 11f; rotationX = -t.y * 11f; cameraDistance = 14f * density }
    .drawWithContent {
        drawContent()
        val t = tilt.value
        if (t != Offset.Zero) drawRect(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.20f), Color.Transparent), Offset(size.width * (0.5f - t.x * 0.6f), size.height * (0.2f - t.y * 0.6f)), size.width * 0.75f))
    }

/** The full-width cover: a window with depth behind it. */
fun Modifier.depth(tilt: State<Offset>): Modifier = graphicsLayer {
    val t = tilt.value
    scaleX = 1.07f; scaleY = 1.07f
    translationX = t.x * 12.dp.toPx(); translationY = t.y * 12.dp.toPx()
}
