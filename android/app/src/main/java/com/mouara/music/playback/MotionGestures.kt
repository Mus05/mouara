package com.mouara.music.playback

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import com.mouara.music.core.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt

/** Reads the accelerometer: phone laid on its face, picked up again, or shaken. No Android in here, so it can be tested. */
class MotionReader(var flip: Boolean = true, var shake: Boolean = true) {
    enum class Act { None, FaceDown, PickedUp, Shaken }

    private var downSince = -1L
    private var down = false
    private var swings = 0
    private var lastSwing = 0L
    private var side = 0
    private var quietUntil = 0L

    fun feed(x: Float, y: Float, z: Float, t: Long): Act {
        if (flip) {
            val flat = z < -8.3f && abs(x) < 3.2f && abs(y) < 3.2f
            if (flat) { if (downSince < 0) downSince = t; if (!down && t - downSince > 550) { down = true; return Act.FaceDown } }
            else { downSince = -1; if (down && z > 3f) { down = false; return Act.PickedUp } }
        }
        if (shake && t > quietUntil) {
            val force = sqrt(x * x + y * y + z * z) - 9.81f
            // A shake goes back and forth: count hard changes of direction, not one bump of the car.
            val s = if (force > 11f) (if (abs(x) > abs(y)) (if (x > 0) 1 else -1) else (if (y > 0) 2 else -2)) else 0
            if (s != 0 && s != side) { swings = if (t - lastSwing < 420) swings + 1 else 1; side = s; lastSwing = t }
            if (swings >= 4) { swings = 0; side = 0; quietUntil = t + 1500; return Act.Shaken }
        }
        return Act.None
    }
}

/** Face down = pause, pick up = go on, shake = next. The sensor only runs while it can matter. */
object MotionGestures {
    fun attach(s: PlaybackService, scope: CoroutineScope) {
        val sm = s.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        val reader = MotionReader()
        var ours = false // paused by laying the phone down
        val l = object : SensorEventListener {
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            override fun onSensorChanged(e: SensorEvent) {
                when (reader.feed(e.values[0], e.values[1], e.values[2], e.timestamp / 1_000_000)) {
                    MotionReader.Act.FaceDown -> if (s.player.isPlaying) { ours = true; com.mouara.music.geng.Jams.session.value?.hold() ?: s.player.pause() }
                    MotionReader.Act.PickedUp -> if (ours) { ours = false; s.remote.play() }
                    MotionReader.Act.Shaken -> if (s.player.isPlaying) s.remote.seekToNext()
                    MotionReader.Act.None -> {}
                }
            }
        }
        scope.launch {
            try {
                combine(NowPlaying.playing, Prefs.flipPause.flow, Prefs.shakeSkip.flow, com.mouara.music.core.Eco.resting(com.mouara.music.core.Eco.sensors)) { p, f, k, eco -> reader.flip = f; reader.shake = k; if (p) ours = false; (f || k) && !eco && (p || ours) }
                    .distinctUntilChanged().collect { on ->
                        sm.unregisterListener(l)
                        if (on) sm.registerListener(l, acc, SensorManager.SENSOR_DELAY_UI)
                    }
            } finally { sm.unregisterListener(l) }
        }
    }
}
