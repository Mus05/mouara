package com.mouara.music.data

import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.Calendar
import kotlin.random.Random

/** A list made for this listener. [own] are songs already known, [seeds] are used to find new ones around them. */
class Mix(val key: String, val title: String, val sub: String, val icon: Int, val a: Long, val b: Long, val own: List<Song>, val seeds: List<Song>, val onlyNew: Boolean = false) {
    val covers: List<String> get() = (own + seeds).mapNotNull { it.thumbnail }.distinct().take(3)
}

/** "Made for you": put together on the phone from the listening history. Nothing about it leaves the phone. */
object Mixes {
    private const val DAY = 24 * 3600_000L

    /** The same all day, different tomorrow. */
    fun build(d: LibraryData, now: Long = System.currentTimeMillis()): List<Mix> {
        val ev = d.history.filter { it.ms > 20_000 && !it.song.isLocal }
        val known = ev.map { it.song }.distinctBy { it.id }
        if (known.size < 6) return emptyList()
        val day = now / DAY
        val out = ArrayList<Mix>()

        // What you usually play around this time of day.
        val cal = Calendar.getInstance()
        fun hour(t: Long): Int { cal.timeInMillis = t; return cal.get(Calendar.HOUR_OF_DAY) }
        val h = hour(now)
        val same = ev.filter { val x = Math.abs(hour(it.at) - h); minOf(x, 24 - x) <= 2 }
        val sameSongs = same.groupBy { it.song.id }.values.sortedByDescending { it.size }.map { it.first().song }
        if (sameSongs.size >= 6 && same.map { it.at / DAY }.distinct().size >= 3) out += Mix(
            "hour", when (h) { in 5..10 -> tr("Teman Pagi", "Your Mornings"); in 11..15 -> tr("Teman Tengah Hari", "Your Middays"); in 16..19 -> tr("Teman Petang", "Your Evenings"); else -> tr("Teman Malam", "Your Nights") },
            tr("Lagu yang selalu kau main waktu begini", "What you usually play at this hour"), R.drawable.ic_clock, 0xFF355C7D, 0xFFC06C84,
            sameSongs.take(24).shuffled(Random(day)), sameSongs.take(2),
        )

        // Daily mixes: your artists of the last three months, three at a time.
        val time = LinkedHashMap<String, Long>()
        ev.filter { now - it.at < 90 * DAY }.forEach { e -> e.song.artists.firstOrNull()?.name?.let { time[it] = (time[it] ?: 0) + e.ms } }
        val artists = time.entries.sortedByDescending { it.value }.map { it.key }
        val pool = (known + d.liked.filter { !it.isLocal }).distinctBy { it.id }
        val looks = listOf(Triple(R.drawable.ic_sparkles, 0xFF7A5CFF, 0xFFFF5C8A), Triple(R.drawable.ic_flame, 0xFFFF8A3D, 0xFFE0387A), Triple(R.drawable.ic_waves_horizontal, 0xFF1FA2B8, 0xFF3B5BDB))
        for (i in 0..2) {
            val who = listOf(i, i + 3, i + 6).mapNotNull { artists.getOrNull(it) }
            val songs = pool.filter { s -> s.artists.firstOrNull()?.name in who }
            if (songs.size < 3) continue
            val r = Random(day * 31 + i)
            out += Mix("daily$i", tr("Mix Harian ", "Daily Mix ") + (i + 1), who.take(2).joinToString(", ") + if (who.size > 2) tr(" dan lagi", " and more") else "",
                looks[i].first, looks[i].second, looks[i].third, songs.shuffled(r).take(16), songs.shuffled(r).take(2))
        }

        // Songs you loved and forgot.
        val lost = ev.groupBy { it.song.id }.values.filter { l -> l.size >= 3 && now - l.maxOf { it.at } > 21 * DAY }.sortedByDescending { it.size }.map { it.first().song }
        if (lost.size >= 5) out += Mix("lost", tr("Lama Tak Dengar", "Long Time No Hear"), tr("Lagu yang pernah kau ulang-ulang", "Songs you once had on repeat"), R.drawable.ic_hourglass, 0xFF8E6E53, 0xFF3E2C41, lost.take(30).shuffled(Random(day)), emptyList())

        // New to you.
        val seeds = (d.liked.filter { !it.isLocal }.take(40) + known.take(40)).distinctBy { it.id }.shuffled(Random(day + 7)).take(3)
        out += Mix("new", tr("Penemuan", "Discovery"), tr("Belum pernah kau dengar, tapi mungkin kau suka", "You have never played these, but you might like them"), R.drawable.ic_navigation, 0xFF11998E, 0xFF38EF7D, emptyList(), seeds, onlyNew = true)
        return out
    }

    /** The songs to play. Offline it is simply the known part. */
    suspend fun songs(m: Mix, d: LibraryData = Library.data.value): List<Song> = coroutineScope {
        val near = m.seeds.map { s -> async { runCatching { YouTube.radio(s.id).songs }.getOrDefault(emptyList()) } }.awaitAll()
        val seen = (d.history.map { it.song.id } + d.liked.map { it.id }).toHashSet()
        // One from each seed in turn, so no single one takes over.
        val found = LinkedHashMap<String, Song>()
        for (i in 0 until (near.maxOfOrNull { it.size } ?: 0)) near.forEach { l -> l.getOrNull(i)?.let { if (it.id !in seen && !(Prefs.hideVideos.value && it.isVideo)) found.putIfAbsent(it.id, it) } }
        val new = found.values.toList()
        if (m.onlyNew) return@coroutineScope new.take(40)
        val out = ArrayList<Song>(); var n = 0
        m.own.forEachIndexed { i, s -> out += s; if (i % 2 == 1 && n < new.size) out += new[n++] }
        while (out.size < 30 && n < new.size) out += new[n++]
        out
    }
}
