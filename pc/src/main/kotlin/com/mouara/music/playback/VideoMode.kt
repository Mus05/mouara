package com.mouara.music.playback

import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.ui.components.Overlay
import com.mouara.music.yt.Song
import com.mouara.music.yt.VideoMatch
import com.mouara.music.yt.Videos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * The music video of the current song, in a window of its own (ui/player/VideoWindow.kt). YouTube's official embedded
 * player gives picture and sound; Mouara's engine keeps running underneath with the clip's own sound, silent, so the
 * queue, lyrics, media keys and every button work exactly as without video. If the picture fails or the window is
 * closed, the engine is simply heard again. UI thread only.
 */
object VideoMode {
    enum class State { Off, Finding, On, None }

    val state = MutableStateFlow(State.Off)
    val match = MutableStateFlow<VideoMatch?>(null)
    /** Height of the picture YouTube is sending now (0 = not known). */
    val height = MutableStateFlow(0)
    /** Where the picture is, for tests. */
    @Volatile var pictureMs = 0L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var songId: String? = null

    val wanted: Boolean get() = state.value != State.Off
    val on: Boolean get() = state.value == State.On

    /** The clip whose sound the engine should fetch for [song]; null = the song itself. Any thread. */
    fun clipFor(song: Song): String? = if (on && songId == song.id) match.value?.videoId else null

    fun toSong(ms: Long): Long = if (on) match.value?.toSong(ms) ?: ms else ms

    fun toggle() { if (wanted) off() else PlayerConn.current?.let { find(it) } }

    fun off() {
        if (!wanted) return
        val was = on; val m = match.value
        job?.cancel()
        PlayerConn.engine.silent = false
        val pos = NowPlaying.position.value
        state.value = State.Off; match.value = null; songId = null; height.value = 0
        if (was) PlayerConn.restartAt(m?.toSong(pos) ?: pos)
    }

    /** Another song starts while the video window is open. */
    fun onSong(s: Song) { if (wanted && s.id != songId) find(s) }

    private fun find(s: Song) {
        job?.cancel()
        PlayerConn.engine.silent = false
        songId = s.id; match.value = null; height.value = 0
        state.value = State.Finding
        job = scope.launch {
            val m = runCatching { Videos.find(s) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
            if (songId != s.id || PlayerConn.current?.id != s.id) return@launch
            if (m == null) {
                state.value = State.None
                Overlay.toast(tr("Tiada video untuk lagu ini", "No video for this song"))
                return@launch
            }
            match.value = m
            state.value = State.On
            if (m.videoId != s.id) PlayerConn.restartAt(m.toVideo(NowPlaying.position.value))
        }
    }

    /** YouTube would not play this clip here (the owner forbids it, or it is gone): back to the song. */
    fun failed() {
        if (!on) return
        PlayerConn.engine.silent = false
        val pos = NowPlaying.position.value; val m = match.value
        state.value = State.None; match.value = null
        PlayerConn.restartAt(m?.toSong(pos) ?: pos)
        Overlay.toast(tr("Video ini tak dibenarkan dimainkan di luar YouTube", "This video may not be played outside YouTube"))
    }
}
