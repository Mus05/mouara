package com.mouara.music.geng

import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mouara.music.playback.toMediaItem
import com.mouara.music.playback.toSong
import com.mouara.music.yt.Song

/**
 * The player every button talks to: the app's own, the notification's, the widgets', the island's and those on headphones.
 * On its own it is simply the player. In a session it passes each wish on to the session, which changes it for everybody
 * and then moves the real player ([ExoDeck]).
 */
class SharedPlayer(private val real: ExoPlayer, private val session: () -> JamSession?) : ForwardingPlayer(real) {
    private inline fun shared(alone: () -> Unit, together: (JamSession) -> Unit) { val s = session(); if (s == null) alone() else together(s) }
    // The line of lyrics shown where the artist stands. The player itself knows nothing of it.
    private val ears = java.util.concurrent.CopyOnWriteArrayList<androidx.media3.common.Player.Listener>()
    override fun addListener(l: androidx.media3.common.Player.Listener) { super.addListener(l); ears += l }
    override fun removeListener(l: androidx.media3.common.Player.Listener) { super.removeListener(l); ears -= l }
    var line: String? = null
        set(v) { if (field == v) return; field = v; val m = mediaMetadata; ears.forEach { it.onMediaMetadataChanged(m) } }
    override fun getMediaMetadata(): androidx.media3.common.MediaMetadata = super.getMediaMetadata().let { m -> val l = line; if (l == null) m else m.buildUpon().setArtist(l).build() }

    private fun JamSession.keyAt(i: Int) = queue.value.getOrNull(i)?.key
    private fun List<MediaItem>.songs(): List<Song> = mapNotNull { it.toSong() }

    override fun play() = shared({ super.play() }) { it.play() }
    override fun pause() = shared({ super.pause() }) { it.pause() }
    override fun setPlayWhenReady(on: Boolean) = shared({ super.setPlayWhenReady(on) }) { if (on) it.play() else it.pause() }

    override fun seekTo(positionMs: Long) = shared({ super.seekTo(positionMs) }) { it.seek(positionMs) }
    override fun seekTo(index: Int, positionMs: Long) = shared({ super.seekTo(index, positionMs) }) { s ->
        val k = s.keyAt(index)
        if (k == s.now.value?.entry) s.seek(if (positionMs == C.TIME_UNSET) 0 else positionMs) else if (k != null) s.jump(k)
    }
    override fun seekToDefaultPosition() = shared({ super.seekToDefaultPosition() }) { it.seek(0) }
    override fun seekToDefaultPosition(index: Int) = seekToOr(index) { super.seekToDefaultPosition(index) }
    private fun seekToOr(index: Int, alone: () -> Unit) = shared(alone) { seekTo(index, 0) }
    override fun seekBack() = shared({ super.seekBack() }) { it.seek((real.currentPosition - real.seekBackIncrement).coerceAtLeast(0)) }
    override fun seekForward() = shared({ super.seekForward() }) { s -> s.seek((real.currentPosition + real.seekForwardIncrement).let { if (real.duration > 0) it.coerceAtMost(real.duration - 800) else it }) }
    override fun seekToNext() = shared({ super.seekToNext() }) { it.next() }
    override fun seekToNextMediaItem() = shared({ super.seekToNextMediaItem() }) { it.next() }
    override fun seekToPrevious() = shared({ super.seekToPrevious() }) { it.prev() }
    override fun seekToPreviousMediaItem() = shared({ super.seekToPreviousMediaItem() }) { it.prev() }

    // A list somebody chose plays for everybody, and what was queued comes after it.
    override fun setMediaItem(item: MediaItem) = setMediaItems(listOf(item), 0, 0)
    override fun setMediaItem(item: MediaItem, startPositionMs: Long) = setMediaItems(listOf(item), 0, startPositionMs)
    override fun setMediaItem(item: MediaItem, resetPosition: Boolean) = setMediaItems(listOf(item), 0, 0)
    override fun setMediaItems(items: List<MediaItem>) = setMediaItems(items, 0, 0)
    override fun setMediaItems(items: List<MediaItem>, resetPosition: Boolean) = setMediaItems(items, 0, 0)
    override fun setMediaItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) =
        shared({ super.setMediaItems(items, startIndex, startPositionMs) }) { it.playNow(items.songs(), startIndex.coerceAtLeast(0)) }

    override fun addMediaItem(item: MediaItem) = addMediaItems(listOf(item))
    override fun addMediaItem(index: Int, item: MediaItem) = addMediaItems(index, listOf(item))
    override fun addMediaItems(items: List<MediaItem>) = shared({ super.addMediaItems(items) }) { it.add(items.songs()) }
    override fun addMediaItems(index: Int, items: List<MediaItem>) = shared({ super.addMediaItems(index, items) }) { s -> s.add(items.songs(), next = index < s.queue.value.size) }

    override fun removeMediaItem(index: Int) = removeMediaItems(index, index + 1)
    override fun removeMediaItems(from: Int, to: Int) = shared({ super.removeMediaItems(from, to) }) { s -> s.remove(s.queue.value.subList(from.coerceIn(0, s.queue.value.size), to.coerceIn(from.coerceIn(0, s.queue.value.size), s.queue.value.size)).map { it.key }) }
    override fun clearMediaItems() = shared({ super.clearMediaItems() }) { }
    override fun moveMediaItem(from: Int, to: Int) = shared({ super.moveMediaItem(from, to) }) { s -> s.keyAt(from)?.let { s.move(it, to) } }
    override fun moveMediaItems(from: Int, to: Int, newIndex: Int) = shared({ super.moveMediaItems(from, to, newIndex) }) { s -> if (to == from + 1) s.keyAt(from)?.let { s.move(it, newIndex) } }
    override fun replaceMediaItem(index: Int, item: MediaItem) = shared({ super.replaceMediaItem(index, item) }) { }
    override fun replaceMediaItems(from: Int, to: Int, items: List<MediaItem>) = shared({ super.replaceMediaItems(from, to, items) }) { }

    // One order and one speed for everybody.
    override fun setShuffleModeEnabled(on: Boolean) = shared({ super.setShuffleModeEnabled(on) }) { if (on) it.mix() }
    override fun setRepeatMode(mode: Int) = shared({ super.setRepeatMode(mode) }) { }
    override fun setPlaybackParameters(p: PlaybackParameters) = shared({ super.setPlaybackParameters(p) }) { }
    override fun setPlaybackSpeed(speed: Float) = shared({ super.setPlaybackSpeed(speed) }) { }
}

/** The real player, moved by a session. While the session lasts nothing else changes its list. */
class ExoDeck(private val p: ExoPlayer) : Deck {
    private var keys = listOf<String>()
    private var last: String? = null
    /** What the player did by itself. */
    var onEnded: ((from: String, to: String?) -> Unit)? = null
    /** The phone silenced it: headphones pulled out, a call, another app's sound. */
    var onHushed: (() -> Unit)? = null

    override val key get() = keys.getOrNull(p.currentMediaItemIndex)
    override val nextKey get() = keys.getOrNull(p.currentMediaItemIndex + 1)
    override val position get() = p.currentPosition
    override val duration get() = p.duration.coerceAtLeast(0)
    override val ready get() = p.playbackState == Player.STATE_READY && p.isPlaying

    private val ears = object : Player.Listener {
        override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
            val from = last; last = key
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && from != null && key != null && from != key) onEnded?.invoke(from, key)
        }

        override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_ENDED) key?.let { onEnded?.invoke(it, null) } }

        override fun onPlayWhenReadyChanged(on: Boolean, reason: Int) {
            if (!on && (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY || reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)) onHushed?.invoke()
        }
    }

    init { p.shuffleModeEnabled = false; p.repeatMode = Player.REPEAT_MODE_OFF; p.addListener(ears) }

    fun release() { p.removeListener(ears); onEnded = null; onHushed = null }

    override fun adopt(first: Queued) {
        if (p.currentMediaItem?.mediaId != first.song.id) return
        val i = p.currentMediaItemIndex
        if (i + 1 < p.mediaItemCount) p.removeMediaItems(i + 1, p.mediaItemCount)
        if (i > 0) p.removeMediaItems(0, i)
        keys = listOf(first.key); last = first.key
    }

    override fun arrange(list: List<Queued>, at: Int, pos: Long) {
        val want = list.map { it.key }
        if (key == null || key != want[at]) {
            if (keys == want && p.mediaItemCount == want.size) p.seekTo(at, pos.coerceAtLeast(0))
            else { keys = want; p.setMediaItems(list.map { it.song.toMediaItem() }, at, pos.coerceAtLeast(0)) }
            last = want[at]
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            return
        }
        if (keys == want) return
        // Around the song that sounds: only what is really different is touched, so the next song keeps what it has loaded.
        val i = p.currentMediaItemIndex
        val old = keys.drop(i + 1); val new = want.drop(at + 1)
        val same = old.zip(new).takeWhile { (a, b) -> a == b }.size
        if (same < old.size) p.removeMediaItems(i + 1 + same, p.mediaItemCount)
        if (same < new.size) p.addMediaItems(list.drop(at + 1 + same).map { it.song.toMediaItem() })
        if (keys.take(i) != want.take(at)) {
            if (i > 0) p.removeMediaItems(0, i)
            if (at > 0) p.addMediaItems(0, list.take(at).map { it.song.toMediaItem() })
        }
        keys = want
    }

    override fun seek(pos: Long) = p.seekTo(pos)
    override fun play() { if (p.playbackState == Player.STATE_IDLE) p.prepare(); p.play() }
    override fun pause() = p.pause()
    override fun tempo(speed: Float) { p.playbackParameters = PlaybackParameters(speed, 1f) }
}
