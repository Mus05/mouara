package com.mouara.music.playback

import android.graphics.Bitmap
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.yt.ResolvedStream
import com.mouara.music.yt.Song
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Live state of what is playing, written by [PlaybackService] and read by the UI,
 * the notification and the widgets (all in the same process).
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
    val art = MutableStateFlow<Bitmap?>(null)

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
    /** Stop after this many more songs, the current one included. 0 = off. */
    val sleepSongs = MutableStateFlow(0)
    /** How often the current song still comes again before the queue goes on. 0 = as the repeat button says. */
    val again = MutableStateFlow(0)
    /** Trying songs out: thirty seconds of each. */
    val sampling = MutableStateFlow(false)
    /** The queue that was there before the present one. */
    val before = MutableStateFlow<com.mouara.music.data.QueueShot?>(null)
    val stream = MutableStateFlow<ResolvedStream?>(null)

    fun onStreamResolved(videoId: String, s: ResolvedStream) {
        if (song.value?.id == videoId || song.value == null || VideoMode.match.value?.videoId == videoId) {
            stream.value = s
            badge.value = s.badge
        }
        PlaybackService.instance?.onStreamResolved(videoId, s)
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
