package com.mouara.music.playback

import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters.AudioOffloadPreferences
import androidx.media3.exoplayer.ExoPlayer
import com.mouara.music.core.Eco
import com.mouara.music.core.Phone
import com.mouara.music.core.Prefs
import com.mouara.music.geng.Jams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Hands the compressed song to the phone's sound chip, so that the processor can sleep. Then nothing of Mouara's own can
 * touch the sound: with any effect, tempo or repeat in use it stays with [SoundEngine]. A change of hands is heard as a tiny
 * gap, so it only happens between songs, except when the sound has to come back at once.
 */
object ChipSound {
    private var on = false
    private var player: ExoPlayer? = null

    /** Whether the chip could play exactly what is heard now. */
    internal fun possible(sound: SoundParams, speed: PlaybackParameters, skipSilence: Boolean, fades: Boolean, loop: Boolean, jam: Boolean) =
        sound.neutral && speed == PlaybackParameters.DEFAULT && !skipSilence && !fades && !loop && !jam

    private fun fits(p: ExoPlayer) = Eco.rests(Eco.chip) && possible(AudioFx.processor.params, p.playbackParameters, p.skipSilenceEnabled, Prefs.fadeSecs.value > 0, Loop.on, Jams.on)

    fun attach(p: ExoPlayer, scope: CoroutineScope) {
        on = false; player = p
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(item: androidx.media3.common.MediaItem?, reason: Int) = set(p, fits(p) && !Phone.screen.value)
            override fun onPlaybackParametersChanged(x: PlaybackParameters) { if (on && !fits(p)) set(p, false) }
        })
        scope.launch {
            combine(Eco.resting(Eco.chip), Jams.session, Prefs.fxOn.flow, Prefs.eqEnabled.flow, Prefs.skipSilence.flow) { _, _, _, _, _ -> fits(p) }.distinctUntilChanged().collect { if (on && !it) set(p, false) }
        }
    }

    /** The sound was changed by hand: from now on it needs Mouara's own engine. */
    fun recheck() { val p = player ?: return; if (on && !fits(p)) set(p, false) }
    fun detach() { player = null }

    private fun set(p: ExoPlayer, want: Boolean) {
        if (want == on) return
        on = want
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setAudioOffloadPreferences(
            AudioOffloadPreferences.Builder().setAudioOffloadMode(if (want) AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_ENABLED else AudioOffloadPreferences.AUDIO_OFFLOAD_MODE_DISABLED).build(),
        ).build()
    }
}
