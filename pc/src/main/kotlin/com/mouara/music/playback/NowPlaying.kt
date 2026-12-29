package com.mouara.music.playback

import androidx.compose.ui.graphics.ImageBitmap
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.yt.ResolvedStream
import com.mouara.music.yt.Song
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Live state of what is playing, written by [PlayerConn] and read by every window (main, mini player, tray).
 */
object NowPlaying {
    val song = MutableStateFlow<Song?>(null)
    val playing = MutableStateFlow(false)
    val buffering = MutableStateFlow(false)
    val position = MutableStateFlow(0L)
    val duration = MutableStateFlow(0L)
    val lyrics = MutableStateFlow<Lyrics?>(null)
    val lyricsLoading = MutableStateFlow(false)
    val line = MutableStateFlow(-1)
    val art = MutableStateFlow<ImageBitmap?>(null)

    /** ARGB colours taken from the artwork; the player background flows between them. */
    val accent = MutableStateFlow(0xFFFF5C8A.toInt())
    val accentDark = MutableStateFlow(0xFF2B1B3D.toInt())
    val surface = MutableStateFlow(0xFF2B1B3D.toInt())
    val palette = MutableStateFlow(listOf(0xFF6D5BD0.toInt(), 0xFFE0569B.toInt(), 0xFF2B1B3D.toInt(), 0xFF3E7CB1.toInt()))
    /** True when the artwork is light, so the player switches to dark text. */
    val lightArt = MutableStateFlow(false)

    /** Where the queue came from, shown at the top of the player. */
    val queueName = MutableStateFlow("")
    val badge = MutableStateFlow("")
    val error = MutableStateFlow<String?>(null)
    val sleepAt = MutableStateFlow(0L)
    val sleepEndOfSong = MutableStateFlow(false)
    val video = MutableStateFlow(false)
    val videoAvailable = MutableStateFlow(false)
    /** Stop after this many more songs, the current one included. 0 = off. */
    val sleepSongs = MutableStateFlow(0)
    val stream = MutableStateFlow<ResolvedStream?>(null)
    /** 0..1 of the current song already downloaded. */
    val buffered = MutableStateFlow(0f)

    fun onStreamResolved(videoId: String, s: ResolvedStream) {
        if (song.value?.id == videoId || song.value == null) {
            stream.value = s
            badge.value = s.badge
        }
    }

    fun currentLineText(): String {
        val l = lyrics.value ?: return ""
        val i = line.value
        return if (l.synced && i in l.lines.indices) l.lines[i].text else ""
    }

    fun nextLineText(): String {
        val l = lyrics.value ?: return ""
        var i = line.value + 1
        while (l.synced && i in l.lines.indices && l.lines[i].background) i++
        return if (l.synced && i in l.lines.indices) l.lines[i].text else ""
    }
}
