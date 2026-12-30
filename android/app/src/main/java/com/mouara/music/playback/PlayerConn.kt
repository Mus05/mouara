package com.mouara.music.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.yt.Song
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
    /** Told which song is about to start because somebody asked for it (for the tap animation). */
    var onStart: ((Song) -> Unit)? = null
    private val pending = mutableListOf<(Player) -> Unit>()
    /** What the buttons talk to: [controller], or the bare player in tests. */
    internal var line: Player? = null
        set(v) { field = v; v?.let { sync(it) } }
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
            line = c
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
        line = null
        connected.value = false
    }

    internal fun sync(p: Player) {
        queue.value = (0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).toSong() }
        index.value = p.currentMediaItemIndex
        shuffle.value = p.shuffleModeEnabled
        repeat.value = p.repeatMode
        if (NowPlaying.song.value == null) NowPlaying.song.value = p.currentMediaItem?.toSong()
        NowPlaying.playing.value = p.isPlaying
    }

    private fun run(block: (Player) -> Unit) {
        // Listening together the answer comes from the session. The controller would show its own guess meanwhile, and
        // keep it when the wish is not granted.
        val shared = PlaybackService.instance?.takeIf { com.mouara.music.geng.Jams.on }?.remote
        if (shared != null) { block(shared); later.removeCallbacksAndMessages(null); later.postDelayed({ line?.let(::sync) }, 900); return }
        line?.let(block) ?: pending.add(block)
    }
    private val later by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    private fun filtered(songs: List<Song>, keep: String?) = songs.filterNot { (Prefs.hideExplicit.value && it.explicit) || (it.id != keep && Library.isBlocked(it)) }

    /** Plays a list. With [radio] the queue keeps growing with similar songs once it runs out. */
    fun play(songs: List<Song>, start: Int = 0, shuffle: Boolean = false, from: String? = null, radio: Boolean = true) = run { c ->
        val startSong = songs.getOrNull(start)
        // A song somebody tapped plays even if it was left out of radio and shuffle before.
        val list = filtered(songs, startSong?.id?.takeIf { !shuffle }).ifEmpty { songs }
        if (list.isEmpty()) return@run
        // A locked queue is not replaced: what was tapped plays right away and the rest goes on after it.
        if (Ways.queueLock.value && c.mediaItemCount > 1 && !com.mouara.music.geng.Jams.on) {
            val at = c.currentMediaItemIndex + 1; val one = if (shuffle) list.random() else startSong ?: list[0]
            runCatching { onStart?.invoke(one) }
            c.addMediaItem(at, one.toMediaItem()); c.seekTo(at, 0); if (c.playbackState == Player.STATE_IDLE) c.prepare(); c.play()
            com.mouara.music.ui.components.Overlay.toast(com.mouara.music.core.tr("Barisan dikunci. Lagu diselit sahaja.", "The queue is locked. The song was slipped in."), com.mouara.music.R.drawable.ic_lock, com.mouara.music.core.tr("Buka kunci", "Unlock")) { Ways.queueLock.value = false }
            return@run
        }
        PlaybackService.instance?.remember()
        val startIdx = list.indexOfFirst { it.id == startSong?.id }.coerceAtLeast(0)
        PlaybackService.instance?.startRadio(if (radio) list.getOrNull(startIdx) else null, from ?: "")
        if (!com.mouara.music.geng.Jams.on) NowPlaying.queueName.value = from ?: ""
        if (!com.mouara.music.geng.Jams.on) c.shuffleModeEnabled = shuffle
        val first = if (shuffle) (list.indices).random() else startIdx
        runCatching { onStart?.invoke(list[first]) }
        com.mouara.music.geng.Jams.session.value?.let { j -> com.mouara.music.ui.components.Overlay.toast(if (j.mayControl) com.mouara.music.core.tr("Dimainkan untuk semua", "Playing for everybody") else com.mouara.music.core.tr("Ditambah ke barisan bersama", "Added to the shared queue"), com.mouara.music.R.drawable.ic_users) }
        c.setMediaItems(list.map { it.toMediaItem() }, first, 0)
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
        val soft = if (Fx.softPause.value && !com.mouara.music.geng.Jams.on) PlaybackService.instance else null
        if (c.isPlaying && soft?.sinking != true) { if (soft != null) soft.sinkAndPause() else c.pause() }
        else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
            soft?.rise()
            c.play()
        }
    }

    fun pause() = run { it.pause() }
    fun next() = run { it.seekToNext() }
    fun prev() = run { if (Fx.prevRestart.value && it.currentPosition > 4000) it.seekTo(0) else if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() else it.seekTo(0) }
    fun seek(ms: Long) = run { it.seekTo(ms); NowPlaying.position.value = ms }
    fun seekBy(ms: Long) = run { c ->
        val end = c.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        // Several steps in a row count from where the last one went, not from where the player still is.
        val now = android.os.SystemClock.uptimeMillis(); val id = c.currentMediaItem?.mediaId; val from = if (now - steppedAt < 700 && steppedIn == id) stepped else c.currentPosition; steppedIn = id
        stepped = (from + ms).coerceIn(0L, (end - 800).coerceAtLeast(0)); steppedAt = now
        c.seekTo(stepped); NowPlaying.position.value = stepped
    }
    private var stepped = 0L
    private var steppedAt = 0L
    private var steppedIn: String? = null

    /** The song after this one, in the shuffled order too. */
    fun upNext(): Song? = line?.let { c -> val i = c.nextMediaItemIndex; if (i < 0 || i >= c.mediaItemCount || i == c.currentMediaItemIndex) null else c.getMediaItemAt(i).toSong() }

    fun jumpTo(i: Int) = run { it.seekTo(i, 0); it.play() }
    // The list on screen changes at once; the player's own answer, the same list, follows.
    fun removeAt(i: Int) = run { queue.value = queue.value.toMutableList().apply { if (i in indices) removeAt(i) }; it.removeMediaItem(i) }
    fun insert(i: Int, songs: List<Song>) = run { c -> c.addMediaItems(i.coerceIn(0, c.mediaItemCount), songs.map { it.toMediaItem() }) }
    fun move(from: Int, to: Int) = run { queue.value = queue.value.toMutableList().apply { if (from in indices && to in indices) add(to, removeAt(from)) }; it.moveMediaItem(from, to) }
    fun clearUpcoming() = run { c -> val i = c.currentMediaItemIndex; if (i + 1 < c.mediaItemCount) c.removeMediaItems(i + 1, c.mediaItemCount) }

    /** What is still to come, in another order. */
    fun mixUpcoming() = run { c ->
        com.mouara.music.geng.Jams.session.value?.let { it.mix(); return@run }
        val i = c.currentMediaItemIndex; val rest = queue.value.drop(i + 1)
        if (rest.size > 1) { c.removeMediaItems(i + 1, c.mediaItemCount); c.addMediaItems(rest.shuffled().map { it.toMediaItem() }) }
    }

    /** Removes what comes twice from the rest of the queue. Returns how many went. */
    fun dedupeUpcoming(): Int {
        val c = line ?: return 0
        val i = c.currentMediaItemIndex; val seen = HashSet<String>(); queue.value.getOrNull(i)?.let { seen += it.id }
        val twice = (i + 1 until queue.value.size).filter { !seen.add(queue.value[it].id) }
        twice.asReversed().forEach { c.removeMediaItem(it) }
        return twice.size
    }
    fun toggleShuffle() = run { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = run {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun setVolume(v: Float) = run { it.volume = v }
    fun toggleLike() = run { _ -> controller?.sendCustomCommand(SessionCommand(PlaybackService.CMD_LIKE, Bundle.EMPTY), Bundle.EMPTY) }

}
