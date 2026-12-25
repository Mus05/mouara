package com.mouara.music.yt

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement

/** A stretch where the song and its video run in step: song time [song], video time [video], for [len] ms. */
data class TimeSegment(val song: Long, val video: Long, val len: Long)

/**
 * The video that belongs to a song. A music video often has an intro or a break the audio version lacks, so
 * [segments] (when YouTube gives them) translate between the two timelines: seeks land right and lyrics stay in step.
 */
class VideoMatch(val videoId: String, val segments: List<TimeSegment>, val official: Boolean) {
    fun toVideo(songMs: Long): Long = map(songMs, { it.song }, { it.video })
    fun toSong(videoMs: Long): Long = map(videoMs, { it.video }, { it.song })

    private inline fun map(ms: Long, from: (TimeSegment) -> Long, to: (TimeSegment) -> Long): Long {
        if (segments.isEmpty()) return ms
        var last = segments.first()
        for (s in segments) {
            if (ms < from(s)) break
            last = s
        }
        // Before the first segment or in a gap: hold at the edge instead of running on into unrelated time.
        return to(last) + (ms - from(last)).coerceIn(0, last.len)
    }
}

/** Finds the video for a song: YouTube Music's own pairing first, a careful search second. */
object Videos {
    private val cache = LinkedHashMap<String, VideoMatch?>()

    /** Null when the song has no video. Throws only when offline or refused, so that is not remembered as "none". */
    suspend fun find(song: Song): VideoMatch? {
        if (song.isLocal) return null
        synchronized(cache) { if (cache.containsKey(song.id)) return cache[song.id] }
        val m = if (song.isVideo) VideoMatch(song.id, emptyList(), true)
        else paired(song.id) ?: searched(song)
        synchronized(cache) {
            cache[song.id] = m
            while (cache.size > 200) cache.remove(cache.keys.first())
        }
        return m
    }

    fun cached(songId: String): VideoMatch? = synchronized(cache) { cache[songId] }

    /** The "Song | Video" switch data of YouTube Music. */
    private suspend fun paired(songId: String): VideoMatch? {
        val j = try { YouTube.nextJson(songId) } catch (e: CancellationException) { throw e }
        return parsePair(j, songId)
    }

    internal fun parsePair(j: JsonElement, songId: String): VideoMatch? {
        val panel = j.at("contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer", "watchNextTabbedResultsRenderer", "tabs", 0,
            "tabRenderer", "content", "musicQueueRenderer", "content", "playlistPanelRenderer", "contents")
        for (c in panel.arr) {
            val w = c["playlistPanelVideoWrapperRenderer"] ?: continue
            val primary = w.at("primaryRenderer", "playlistPanelVideoRenderer", "videoId").str ?: continue
            for (e in w["counterpart"].arr) {
                val r = e.at("counterpartRenderer", "playlistPanelVideoRenderer")
                val other = r["videoId"].str ?: continue
                if (primary != songId || other == songId) continue
                val type = r.at("navigationEndpoint", "watchEndpoint", "watchEndpointMusicSupportedConfigs", "watchEndpointMusicConfig", "musicVideoType").str
                if (type == "MUSIC_VIDEO_TYPE_ATV") continue
                val seg = e.at("segmentMap", "segment").arr.mapNotNull { s ->
                    TimeSegment(
                        s["primaryVideoStartTimeMilliseconds"].str?.toLongOrNull() ?: return@mapNotNull null,
                        s["counterpartVideoStartTimeMilliseconds"].str?.toLongOrNull() ?: return@mapNotNull null,
                        s["durationMilliseconds"].str?.toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null,
                    )
                }.sortedBy { it.song }
                return VideoMatch(other, seg, true)
            }
        }
        return null
    }

    /** Cheapest first, and only as far as needed: one search, a second wording, the artist's own page. */
    private suspend fun searched(song: Song): VideoMatch? {
        val artist = song.artists.firstOrNull()
        val seen = LinkedHashMap<String, Song>()
        suspend fun search(q: String) { YouTube.search(q, SearchFilter.Videos).items.filterIsInstance<Song>().take(15).forEach { seen.putIfAbsent(it.id, it) } }
        search("${song.title} ${artist?.name.orEmpty()}")
        var best = best(song, seen.values)
        if (best == null || !fromArtist(song, best)) { search("${artist?.name.orEmpty()} ${song.title} official music video"); best = best(song, seen.values) }
        if ((best == null || !fromArtist(song, best)) && artist?.id != null) {
            val page = try { YouTube.artist(artist.id) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            page?.shelves.orEmpty().flatMap { it.items }.filterIsInstance<Song>().filter { it.isVideo }
                .forEach { v -> seen.putIfAbsent(v.id, if (v.artists.isEmpty()) v.copy(artists = song.artists) else v) }
            best = best(song, seen.values)
        }
        return best?.let { VideoMatch(it.id, emptyList(), false) }
    }

    internal fun best(song: Song, found: Collection<Song>): Song? = found.mapNotNull { v -> score(song, v)?.let { v to it } }.maxByOrNull { it.second }?.first

    private val noise = Regex("""\(.*?\)|\[.*?]|official|music video|video|lyrics?|lirik|audio|mv|hd|4k|feat\.?|ft\.?""", RegexOption.IGNORE_CASE)
    /** Words that say "this is another version". */
    private val others = setOf("cover", "karaoke", "reaction", "sped", "speed", "slowed", "reverb", "nightcore", "remix", "live", "performs", "instrumental", "8d", "tutorial", "concert", "konsert", "acoustic", "akustik", "versi", "version", "parody", "parodi", "teaser", "trailer", "behind", "extended", "loop", "choreography", "dance", "edit", "shorts")
    /** Words that say nothing about the version. */
    private val plain = setOf("official", "music", "video", "lyric", "lyrics", "lirik", "lagu", "letra", "mv", "m", "v", "hd", "hq", "4k", "audio", "clip", "klip", "ft", "feat", "with", "the", "and", "dan", "x")
    private fun split(s: String) = s.lowercase().split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotBlank() }
    private fun words(s: String) = split(s.replace(noise, " ")).toSet()
    private fun by(song: Song) = song.artists.map { words(it.name) }.filter { it.isNotEmpty() }
    private fun fromArtist(song: Song, v: Song) = by(song).any { a -> words(v.artistText).containsAll(a) }

    /** "44M views" → 7.6 (powers of ten). */
    private fun views(label: String?): Double {
        val m = Regex("""([\d.,]+)\s*([KMBkmb]?)""").find(label ?: return 0.0) ?: return 0.0
        val n = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return 0.0
        return kotlin.math.log10(n * when (m.groupValues[2].uppercase()) { "K" -> 1e3; "M" -> 1e6; "B" -> 1e9; else -> 1.0 } + 1)
    }

    /** Null = not this song. Showing the wrong video is worse than showing none, so the match is strict. */
    internal fun score(song: Song, v: Song): Double? {
        val want = words(song.title).ifEmpty { return null }
        val title = words(v.title)
        if (!title.containsAll(want)) return null
        val own = fromArtist(song, v)
        val t = split(v.title); val named = split(song.title).toSet()
        if (t.any { it in others && it !in named }) return null
        if (!own) {
            // Somebody else's upload: it must name the artist, and nothing in the title may be unexplained.
            val names = song.artists.flatMap { split(it.name) }.toSet()
            if (by(song).none { a -> title.containsAll(a) }) return null
            if (t.any { it !in named && it !in names && it !in plain }) return null
        }
        val a = song.durationSec; val b = v.durationSec
        val off = if (a != null && b != null) kotlin.math.abs(a - b) else 0
        // The artist's own upload may have a longer story around the song; a stranger's may not.
        if (a != null && off > (if (own) maxOf(100, a / 2) else maxOf(30, a / 6))) return null
        var s = 1.0
        if (own) s += 1.2
        if (title == want) s += 0.4
        if (t.any { it.startsWith("lyric") || it == "lirik" || it == "letra" }) s -= 0.6
        if ("audio" in t) s -= 0.8 // a still picture
        else if ("official" in t || "mv" in t) s += 0.3
        return s + views(v.playsLabel) * 0.05 - off / 400.0
    }
}
