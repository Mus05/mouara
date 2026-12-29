package com.mouara.music.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import kotlin.math.abs

/**
 * Frame-accurate playback position for animations (lyrics, visualiser). Windows reports what was heard in steps of
 * 10-20 ms, so between reports the clock runs on by itself and is only nudged towards the engine.
 */
object PlaybackClock {
    private var shown = 0.0
    private var at = 0L

    /** Current position in ms. */
    @Synchronized fun now(): Long {
        val engine = PlayerConn.engine
        val real = (if (engine.hasSession) engine.positionMs else NowPlaying.position.value).toDouble()
        val t = System.nanoTime()
        val guess = shown + (t - at) / 1e6 * engine.pace
        shown = if (!engine.isPlaying || NowPlaying.buffering.value || abs(guess - real) > 120) real else guess + (real - guess) * 0.06
        at = t
        return VideoMode.toSong(shown.toLong())
    }
}

@Composable
fun rememberPlaybackClock(): State<Long> {
    val clock = remember { mutableLongStateOf(PlaybackClock.now()) }
    val playing by NowPlaying.playing.collectAsState()
    val coarse by NowPlaying.position.collectAsState() // follows seeks while paused
    LaunchedEffect(playing, coarse.takeIf { !playing }) {
        clock.longValue = PlaybackClock.now()
        while (playing) withFrameMillis { clock.longValue = PlaybackClock.now() }
    }
    return clock
}
