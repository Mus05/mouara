package com.mouara.music.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis

/**
 * Frame-accurate playback position for animations (lyrics). [NowPlaying.position] only ticks every 200 ms,
 * which made word fills step and lines change late; this asks the player itself on every display frame.
 * Read the returned state inside draw / graphicsLayer lambdas so only drawing (not composition) repeats.
 */
object PlaybackClock {
    /** Current position in ms; ExoPlayer interpolates it between its own updates. Main thread only. */
    fun now(): Long = VideoMode.toSong(runCatching { PlaybackService.instance?.player?.currentPosition }.getOrNull()
        ?: NowPlaying.position.value)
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
