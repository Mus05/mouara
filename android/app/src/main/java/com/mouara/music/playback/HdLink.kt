package com.mouara.music.playback

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.Player
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

/** The page with YouTube's embedded player, as seen from here (ui/player/HdWeb.kt; a stand-in in the tests). */
interface HdPage {
    fun load(id: String, sec: Double)
    fun play()
    fun pause()
    fun seek(sec: Double)
    fun sound(on: Boolean)
    fun rate(r: Float)
    fun close()
}

/**
 * Up to 1080p inside Mouara's own player. YouTube gives sharp pictures only to its own (embeddable) player, so that is
 * what draws them, in Mouara's video card, with Mouara's buttons.
 *
 * The normal player keeps running underneath, silent and in step: so the queue, notification, lyrics, visualiser and
 * every button work exactly as always, and the moment the video leaves the screen (or anything fails) the sound simply
 * comes from the normal player again. The 360p picture is there first and stays until the sharp one really moves.
 *
 * Main thread only.
 */
object HdLink {
    enum class Stage { Off, Warming, On }

    val stage = MutableStateFlow(Stage.Off)
    /** The page is in front of the 360p picture. Also true while it shows an advert: those are never hidden. */
    val shown = MutableStateFlow(false)
    /** What YouTube really sends now: 1080, 720… 0 = not known yet. */
    val height = MutableStateFlow(0)

    /** Opens the page; replaced in tests. */
    var open: (id: String, sec: Double) -> HdPage? = { _, _ -> null }

    private val main = Handler(Looper.getMainLooper())
    private val refused = HashSet<String>()
    private var page: HdPage? = null
    private var id = ""
    private var pageTime = 0.0
    private var pageState = -1
    private var aligned = 0
    private var ownSeekAt = 0L      // Mouara moved the silent player to follow the page
    private var userSeekAt = 0L     // the listener moved it: the page follows
    private var orderAt = 0L        // the page was told to play or pause
    private fun now() = SystemClock.elapsedRealtime()

    val on: Boolean get() = stage.value == Stage.On

    fun wanted(): Boolean = when (Prefs.videoQuality.value) { "hd" -> true; "sd" -> false; else -> !Quality.metered() }

    /** A video is on screen: get the sharp version of it. Harmless to call again. */
    internal fun begin(s: PlaybackService, video: String) {
        if (!wanted() || video in refused) { end(s); return }
        if (stage.value != Stage.Off && id == video) return
        if (stage.value == Stage.On) s.setSilent(false)
        id = video; pageTime = 0.0; pageState = -1; aligned = 0
        shown.value = false; height.value = 0
        stage.value = Stage.Warming
        val sec = s.player.currentPosition / 1000.0 + 0.8 // it needs a moment to start
        val p = page
        if (p != null) p.load(video, sec)
        else page = runCatching { open(video, sec) }.getOrNull()
        if (page == null) { stage.value = Stage.Off; return }
        main.removeCallbacks(tooLate); main.postDelayed(tooLate, 20_000)
    }

    /** Back to the normal player, at the same moment. [close]: the page is not needed any more. */
    internal fun end(s: PlaybackService?, close: Boolean = false) {
        main.removeCallbacks(tooLate); main.removeCallbacks(reveal)
        if (stage.value != Stage.Off) {
            page?.let { it.sound(false); it.pause() }
            if (on && s != null) { follow(s, 300); s.setSilent(false) }
        }
        stage.value = Stage.Off; shown.value = false; height.value = 0
        if (close) { page?.close(); page = null; id = ""; ownSeekAt = 0; userSeekAt = 0; orderAt = 0 }
    }

    private val tooLate = Runnable { if (stage.value == Stage.Warming) { end(PlaybackService.instance, close = true) } }
    private val reveal = Runnable { if (stage.value == Stage.Warming) { shown.value = true; VideoMode.ready.value = true } }

    /** Sets the silent player to the page's time when they drifted more than [ms] apart. */
    private fun follow(s: PlaybackService, ms: Long) {
        if (pageTime <= 0.0) return
        val at = (pageTime * 1000).toLong()
        if (abs(at - s.player.currentPosition) > ms && VideoMode.match.value?.videoId == id) { ownSeekAt = now(); s.player.seekTo(at) }
    }

    // ------------------------------------------------------------------ from the page

    fun onReady() { if (stage.value == Stage.Warming) { main.removeCallbacks(reveal); main.postDelayed(reveal, 1800) } }

    fun onQuality(h: Int) { if (h > 0) height.value = h }

    fun onError(code: Int) {
        val s = PlaybackService.instance
        if (stage.value == Stage.Off) return
        if (code == 100 || code == 101 || code == 150) {
            refused += id
            NowPlaying.error.value = tr("Pemilik video ini tak benarkan HD dalam app lain, jadi 360p digunakan.", "The owner of this video does not allow HD in other apps, so it plays in 360p.")
        }
        end(s, close = true)
        VideoMode.pictureBack()
    }

    fun onState(state: Int) {
        val s = PlaybackService.instance ?: return
        pageState = state
        if (!on) return
        val p = s.player
        val told = now() - orderAt < 900
        when (state) {
            // Touched directly on the picture (or a phone call): the buttons follow.
            2 -> if (p.playWhenReady && !told) p.pause()
            1 -> if (!p.playWhenReady && !told) p.play()
            0 -> if (p.playWhenReady && p.duration - p.currentPosition > 3000 && p.hasNextMediaItem()) p.seekToNextMediaItem()
        }
    }

    fun onTime(sec: Double) {
        val s = PlaybackService.instance ?: return
        if (sec <= 0) return
        pageTime = sec
        val p = s.player
        when (stage.value) {
            Stage.Warming -> {
                if (pageState != 1) return
                if (!p.playWhenReady) { page?.pause(); orderAt = now(); return }
                if (!p.isPlaying) return
                val gap = p.currentPosition / 1000.0 - sec
                // Bring the page to the music, so the change is not heard; after two tries accept what is left.
                if (abs(gap) > 0.25 && aligned < 2 && now() - userSeekAt > 700) { aligned++; userSeekAt = now(); page?.seek(sec + gap + 0.15); return }
                if (now() - userSeekAt < 700 && aligned > 0 && abs(gap) > 0.25) return
                main.removeCallbacks(tooLate); main.removeCallbacks(reveal)
                s.setSilent(true)
                if (p.playbackParameters.speed != 1f) page?.rate(p.playbackParameters.speed)
                page?.sound(true)
                stage.value = Stage.On; shown.value = true; VideoMode.ready.value = true
                VideoMode.pictureNotNeeded()
            }
            Stage.On -> if (pageState == 1 && p.isPlaying && now() - userSeekAt > 1500 && now() - ownSeekAt > 3000) follow(s, 700)
            Stage.Off -> {}
        }
    }

    // ------------------------------------------------------------------ from the player

    val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(play: Boolean, reason: Int) {
            if (stage.value == Stage.Off) return
            orderAt = now()
            if (play) page?.play() else page?.pause()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            if (stage.value == Stage.Off || reason != Player.DISCONTINUITY_REASON_SEEK || old.mediaItemIndex != new.mediaItemIndex) return
            if (now() - ownSeekAt in 0..49) return
            userSeekAt = now()
            pageTime = new.positionMs / 1000.0
            page?.seek(new.positionMs / 1000.0)
        }

        override fun onMediaItemTransition(item: androidx.media3.common.MediaItem?, reason: Int) {
            // Repeat one: the same video from the top.
            if (stage.value != Stage.Off && reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && VideoMode.match.value?.videoId == id) { pageTime = 0.0; userSeekAt = now(); orderAt = now(); page?.seek(0.0); page?.play() }
        }

        override fun onPlaybackParametersChanged(p: androidx.media3.common.PlaybackParameters) { if (on) page?.rate(p.speed) }
    }

    /** For tests and after sign-in changes. */
    internal fun forget() { refused.clear() }
}
