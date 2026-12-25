package com.mouara.car.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.view.Surface
import android.view.SurfaceView
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.mouara.car.core.Prefs
import com.mouara.car.yt.Song
import kotlinx.coroutines.flow.MutableStateFlow

/** The UI's handle on the player service (a MediaController), plus queue state for Compose. */
object PlayerConn {
    var controller: MediaController? = null
        private set
    val queue = MutableStateFlow<List<Song>>(emptyList())
    val index = MutableStateFlow(0)
    val shuffle = MutableStateFlow(false)
    val repeat = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val connected = MutableStateFlow(false)
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private var connecting = false

    fun connect(ctx: Context) {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))
        val f = MediaController.Builder(ctx, token).buildAsync()
        f.addListener({
            connecting = false
            val c = runCatching { f.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) { sync(player) }
            })
            sync(c)
            connected.value = true
            pending.forEach { it(c) }
            pending.clear()
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun release() {
        controller?.release()
        controller = null
        connected.value = false
    }

    private fun sync(p: Player) {
        queue.value = (0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).toSong() }
        index.value = p.currentMediaItemIndex
        shuffle.value = p.shuffleModeEnabled
        repeat.value = p.repeatMode
        if (NowPlaying.song.value == null) NowPlaying.song.value = p.currentMediaItem?.toSong()
        NowPlaying.playing.value = p.isPlaying
    }

    private fun run(block: (MediaController) -> Unit) {
        controller?.let(block) ?: pending.add(block)
    }

    private fun filtered(songs: List<Song>) = songs.filterNot { Prefs.hideExplicit.value && it.explicit }

    /** Plays a list. With [radio] the queue keeps growing with similar songs once it runs out. */
    fun play(songs: List<Song>, start: Int = 0, shuffle: Boolean = false, from: String? = null, radio: Boolean = true) = run { c ->
        val list = filtered(songs).ifEmpty { songs }
        if (list.isEmpty()) return@run
        val startSong = songs.getOrNull(start)
        val startIdx = list.indexOfFirst { it.id == startSong?.id }.coerceAtLeast(0)
        PlaybackService.instance?.startRadio(if (radio) list.getOrNull(startIdx) else null, from ?: "")
        NowPlaying.queueName.value = from ?: ""
        c.shuffleModeEnabled = shuffle
        val video = Prefs.preferVideo.value
        c.setMediaItems(list.map { it.toMediaItem(video = video && it.isVideo) }, if (shuffle) (list.indices).random() else startIdx, 0)
        c.prepare()
        c.play()
    }

    /** One song + endless radio after it (like tapping a search result in YouTube Music). */
    fun playRadio(song: Song, from: String? = null) = play(listOf(song), 0, from = from ?: "Radio · ${song.title}")

    fun playNext(s: Song) = run { c ->
        if (c.mediaItemCount == 0) { play(listOf(s)); return@run }
        c.addMediaItem(c.currentMediaItemIndex + 1, s.toMediaItem())
    }

    fun playNext(list: List<Song>) = run { c ->
        if (c.mediaItemCount == 0) { play(list); return@run }
        c.addMediaItems(c.currentMediaItemIndex + 1, list.map { it.toMediaItem() })
    }

    fun enqueue(s: Song) = run { c -> if (c.mediaItemCount == 0) play(listOf(s)) else c.addMediaItem(s.toMediaItem()) }
    fun enqueue(list: List<Song>) = run { c -> if (c.mediaItemCount == 0) play(list) else c.addMediaItems(list.map { it.toMediaItem() }) }

    fun toggle() = run { c ->
        if (c.isPlaying) c.pause()
        else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
            c.play()
        }
    }

    fun pause() = run { it.pause() }
    fun next() = run { it.seekToNext() }
    fun prev() = run { if (it.currentPosition > 4000) it.seekTo(0) else it.seekToPrevious() }
    fun seek(ms: Long) = run { it.seekTo(ms); NowPlaying.position.value = ms }
    fun jumpTo(i: Int) = run { it.seekTo(i, 0); it.play() }
    fun removeAt(i: Int) = run { it.removeMediaItem(i) }
    fun move(from: Int, to: Int) = run { it.moveMediaItem(from, to) }
    fun clearUpcoming() = run { c -> val i = c.currentMediaItemIndex; if (i + 1 < c.mediaItemCount) c.removeMediaItems(i + 1, c.mediaItemCount) }
    fun toggleShuffle() = run { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = run {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun setVolume(v: Float) = run { it.volume = v }
    fun toggleLike() = run { it.sendCustomCommand(SessionCommand(PlaybackService.CMD_LIKE, Bundle.EMPTY), Bundle.EMPTY) }

    fun setVideo(on: Boolean) { PlaybackService.instance?.setVideoMode(on) }
    fun attachSurface(view: SurfaceView?) = run { c -> if (view != null) c.setVideoSurfaceView(view) else c.clearVideoSurface() }
    fun detachSurface(view: SurfaceView) = run { c -> c.clearVideoSurfaceView(view) }
    fun setSurface(s: Surface?) = run { c -> if (s != null) c.setVideoSurface(s) else c.clearVideoSurface() }
}
