package com.mouara.music.playback

import androidx.media3.common.PlaybackException
import com.mouara.music.core.tr
import com.mouara.music.yt.SearchFilter
import com.mouara.music.yt.Song
import com.mouara.music.yt.Streams
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.YtException
import kotlin.math.abs

/** What to do when a song will not play, from the mildest to the last thing left; and what to tell the listener. */
object Repair {
    /** Songs whose own recording gave up; a stand-in is only looked for once. */
    private val given = HashSet<String>()

    /** The [n]th try for the same song (1..3). */
    fun prepare(id: String, n: Int) {
        Streams.invalidate(id)
        // A damaged piece in the cache would fail for ever.
        if (n >= 2) MediaCache.dropPlayback(id)
        if (n >= 3) Quality.modest(id)
    }

    fun mayReplace(s: Song): Boolean = !s.isLocal && given.add(s.id)

    /** The same song as another upload. Null rather than something that only looks like it. */
    suspend fun twin(s: Song): Song? {
        val hits = runCatching { YouTube.search("${s.title} ${s.artists.firstOrNull()?.name.orEmpty()}", SearchFilter.Songs) }.getOrNull() ?: return null
        return pick(s, hits.items.filterIsInstance<Song>())
    }

    internal fun pick(s: Song, all: List<Song>): Song? = all.filter { it.id != s.id && it.id !in given && same(s, it) }.minByOrNull { abs((it.durationSec ?: 0) - (s.durationSec ?: it.durationSec ?: 0)) }

    internal fun same(a: Song, b: Song): Boolean {
        val who = a.artists.map { plain(it.name) }.filter { it.isNotEmpty() }
        val near = a.durationSec == null || b.durationSec == null || abs(a.durationSec - b.durationSec) <= 4
        return near && plain(a.title) == plain(b.title) && who.isNotEmpty() && b.artists.any { plain(it.name) in who }
    }

    private fun plain(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    enum class Why { Internet, Refused, Gone, Phone, File, Unknown }

    fun why(e: PlaybackException, online: Boolean, local: Boolean): Why {
        val chain = generateSequence(e as Throwable) { it.cause }.take(8).toList()
        return when {
            local && chain.any { it is java.io.FileNotFoundException || it is SecurityException } -> Why.File
            !online || chain.any { it is java.net.UnknownHostException || it is java.net.SocketTimeoutException || it is java.net.ConnectException } || e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED || e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> Why.Internet
            chain.any { it is RefusedException } -> Why.Refused
            chain.any { it is YtException } -> Why.Gone
            e.errorCode in 4000..4999 || e.errorCode in 5000..5999 -> Why.Phone
            else -> Why.Unknown
        }
    }

    fun explain(w: Why): String = when (w) {
        Why.Internet -> tr("Internet terputus", "The internet connection was lost"); Why.Refused -> tr("YouTube menolak lagu ini sekarang", "YouTube is refusing this song right now")
        Why.Gone -> tr("Lagu ini tiada lagi atau tak dibuka di negara ini", "This song is gone or not available in this country"); Why.Phone -> tr("Telefon tak dapat memainkan format ini", "The phone cannot play this format")
        Why.File -> tr("Fail ini dah dipindah atau dipadam", "This file was moved or deleted"); Why.Unknown -> tr("Lagu ini tak dapat dimainkan", "This song cannot be played")
    }
}
