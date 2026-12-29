package com.mouara.music.playback

import android.view.TextureView
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.yt.Song
import com.mouara.music.yt.Streams
import com.mouara.music.yt.VideoMatch
import com.mouara.music.yt.Videos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * "Song | Video". The queue, likes, lyrics and controls stay those of the song; only what is played for the current
 * item changes: the picture of its video plus that video's sound in the best audio quality. The song keeps playing
 * until the video is known to be there, and comes back by itself if anything goes wrong.
 *
 * Main thread only.
 */
object VideoMode {
    enum class State { Off, Looking, On, None }

    /** The switch. Stays on from song to song. */
    val wanted = MutableStateFlow(false)
    val state = MutableStateFlow(State.Off)
    val match = MutableStateFlow<VideoMatch?>(null)
    val ratio = MutableStateFlow(16f / 9f)
    /** The first picture is on screen: until then the artwork stays. */
    val ready = MutableStateFlow(false)
    /** Fullscreen inside Mouara. */
    val full = MutableStateFlow(false)
    val pip = MutableStateFlow(false)

    private var job: Job? = null
    private var hideJob: Job? = null
    private var stages = 0
    private var view: TextureView? = null

    /** A picture is on screen somewhere in Mouara. */
    val visible = MutableStateFlow(false)

    fun toggle() = set(!wanted.value)

    fun set(on: Boolean) {
        val s = PlaybackService.instance ?: return
        if (on && com.mouara.music.geng.Jams.on) {
            NowPlaying.error.value = tr("Video tak tersedia semasa dengar bersama", "Video is not available while listening together")
            return
        }
        if (on && !allowed()) {
            NowPlaying.error.value = tr("Video dimatikan untuk data mudah alih (Tetapan → Main balik)", "Video is off on mobile data (Settings → Playback)")
            return
        }
        wanted.value = on
        NowPlaying.song.value?.let { onSong(s, it) }
    }

    /** A new song started, or the switch moved. */
    internal fun onSong(s: PlaybackService, song: Song) {
        job?.cancel()
        val clip = s.player.currentMediaItem?.clipId
        when {
            !wanted.value -> {
                val m = match.value
                HdLink.end(s, close = true)
                state.value = State.Off; match.value = null; ready.value = false; full.value = false
                if (clip != null) s.swapClip(song, null, m)
            }
            song.isLocal -> { state.value = State.None; match.value = null }
            // A restored queue: nothing is fetched before the listener presses play.
            clip == null && s.player.playbackState == Player.STATE_IDLE && !s.player.playWhenReady -> { state.value = State.Off; match.value = null }
            clip == null && !allowed() -> { state.value = State.None; match.value = null }
            clip != null -> { match.value = Videos.cached(song.id) ?: VideoMatch(clip, emptyList(), false); state.value = State.On; ready.value = false; sharpen() }
            else -> {
                HdLink.end(s)
                state.value = State.Looking; match.value = null; ready.value = false
                job = s.launchMain {
                    val m = find(song)
                    if (NowPlaying.song.value?.id != song.id || !wanted.value) return@launchMain
                    if (m == null) { state.value = State.None; return@launchMain }
                    match.value = m
                    s.swapClip(song, m, null)
                    state.value = State.On
                    sharpen()
                }
            }
        }
    }

    private fun allowed() = (Prefs.videoMobile.value && !com.mouara.music.core.Fx.dataSaver.value) || !Quality.metered()

    /** Music started: look now if we had been waiting for it. */
    internal fun onPlaying(s: PlaybackService) { if (wanted.value && state.value == State.Off) NowPlaying.song.value?.let { onSong(s, it) } }

    /** The video, only if its picture and sound are really available. */
    private suspend fun find(song: Song): VideoMatch? = try {
        withContext(Dispatchers.IO) {
            Videos.find(song)?.also { Streams.resolveVideo(it.videoId); Streams.resolve(it.videoId, Quality.forSong(it.videoId)) }
        }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { null }

    /** Prepares the next song's video while this one plays, so the change is seamless. */
    internal suspend fun clipFor(song: Song): VideoMatch? = if (wanted.value && !song.isLocal && allowed()) find(song) else null

    /** The video stopped working: back to the song, at the same place. */
    internal fun giveUp(s: PlaybackService, song: Song) {
        val m = match.value
        HdLink.end(s, close = true)
        job?.cancel()
        state.value = State.None; match.value = null; ready.value = false; full.value = false
        s.swapClip(song, null, m)
    }

    /** Song time for the lyrics while a video with a different timeline plays. */
    fun toSong(ms: Long) = if (state.value == State.On) match.value?.toSong(ms) ?: ms else ms
    fun toVideo(ms: Long) = if (state.value == State.On) match.value?.toVideo(ms) ?: ms else ms

    val listener = object : Player.Listener {
        override fun onVideoSizeChanged(v: VideoSize) { if (v.width > 0 && v.height > 0) ratio.value = (v.width * v.pixelWidthHeightRatio / v.height).coerceIn(0.4f, 3f) }
        override fun onRenderedFirstFrame() { ready.value = true }
    }

    // ------------------------------------------------------------------ the picture

    internal fun show(tv: TextureView) {
        hideJob?.cancel()
        stages++
        visible.value = true
        view = tv
        val p = PlaybackService.instance?.player ?: return
        p.setVideoTextureView(tv)
        if (!HdLink.on) picture(p, true)
        sharpen()
    }

    /** Somebody is watching: ask for the sharp picture too. */
    private fun sharpen() {
        val s = PlaybackService.instance ?: return
        val m = match.value ?: return
        if (state.value == State.On && stages > 0 && foreground) HdLink.begin(s, m.videoId)
    }

    /** The choice of quality changed. */
    fun qualityChanged() {
        val s = PlaybackService.instance ?: return
        if (!HdLink.wanted()) { HdLink.end(s, close = true); pictureBack() } else sharpen()
    }

    /** The sharp picture has taken over: stop fetching the small one, or bring it back. */
    internal fun pictureNotNeeded() { PlaybackService.instance?.player?.let { picture(it, false) } }
    internal fun pictureBack() { if (stages > 0) PlaybackService.instance?.player?.let { picture(it, true) } }

    internal fun hide(tv: TextureView) {
        stages = (stages - 1).coerceAtLeast(0)
        val s = PlaybackService.instance ?: return
        if (view === tv) { s.player.clearVideoTextureView(tv); view = null }
        // Nobody is looking: stop downloading pictures. The short wait covers moving between small and full screen.
        if (stages == 0) { hideJob?.cancel(); hideJob = s.launchMain { delay(1200); if (stages == 0) { visible.value = false; HdLink.end(s); picture(s.player, false); ready.value = false } } }
    }

    /** The app went to the background or came back (picture-in-picture counts as visible). */
    internal fun appVisible(v: Boolean) {
        foreground = v
        val s = PlaybackService.instance ?: return
        if (!v) HdLink.end(s) // the music goes on in the normal player
        picture(s.player, v && stages > 0)
        if (v) sharpen()
    }
    private var foreground = true

    private fun picture(p: Player, on: Boolean) {
        val off = C.TRACK_TYPE_VIDEO in p.trackSelectionParameters.disabledTrackTypes
        if (off == !on) return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on).build()
    }
}
