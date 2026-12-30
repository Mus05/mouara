package com.mouara.music.playback

import com.mouara.music.core.Pref
import com.mouara.music.core.bool
import com.mouara.music.core.int
import com.mouara.music.core.str
import com.mouara.music.data.PlayEvent
import com.mouara.music.yt.Song
import java.util.Calendar
import kotlin.math.abs
import kotlin.random.Random

/** How songs are played, as far as 4.1 added to it. Everything that changes what the app did before starts switched off. */
object Ways {
    val queueLock = bool("queue_lock", false)
    val shuffleKind = str("shuffle_kind", "plain")    // plain | fresh (not what was just heard) | album
    val resumeLong = bool("resume_long", false)       // songs of ten minutes and more go on where they were left
    val laterGone = bool("later_gone", true)          // heard to the end: off the "listen later" list
    // the sleep timer
    val planOn = bool("sleep_plan", false)
    val planFrom = int("sleep_plan_from", 22)
    val planTo = int("sleep_plan_to", 5)
    val planMinutes = int("sleep_plan_min", 45)
    val lift = bool("sleep_lift", false)              // picking the phone up near the end: five minutes more
    // buttons and gestures
    val edgeVolume = bool("edge_volume", false)
    val headNext = str("head_next", "next")           // what two taps on headphones do, and three
    val headPrev = str("head_prev", "prev")
    // this phone only
    val btPlay = bool("bt_play", false)
    val btDevices = str("bt_devices", "")             // addresses
    val deviceVolume = bool("device_volume", false)
    val volumes = str("device_volumes", "")           // "key=7,key=3"
    val planDone = str("sleep_plan_done", "")

    val shared: List<Pref<*>> get() = listOf(queueLock, shuffleKind, resumeLong, laterGone, planOn, planFrom, planTo, planMinutes, lift, edgeVolume, headNext, headPrev)
    val privateToPhone: List<Pref<*>> get() = listOf(btPlay, btDevices, deviceVolume, volumes, planDone)

    const val LONG = 10 * 60_000L

    /** Where a long song that is left at [pos] should go on, or null when it is hardly begun or nearly over. */
    fun placeOf(pos: Long, length: Long): Long? = if (length >= LONG && pos > 60_000 && pos < length - 60_000) pos else null

    /** The order in which a shuffled list is played, the current song first. */
    fun order(kind: String, songs: List<Song>, current: Int, history: List<PlayEvent>, now: Long = System.currentTimeMillis(), r: Random = Random(now)): IntArray {
        val rest = songs.indices.filter { it != current }
        val out: List<Int> = when (kind) {
            "album" -> {
                // The album that has begun is finished first, then the others, each in its own order.
                fun album(i: Int) = songs[i].album?.let { it.id ?: it.title } ?: "song:${songs[i].id}"
                val groups = rest.groupBy(::album); val mine = if (current in songs.indices) album(current) else ""
                groups[mine].orEmpty().let { g -> g.filter { it > current } + g.filter { it < current } } + (groups.keys - mine).shuffled(r).flatMap { groups.getValue(it) }
            }
            "fresh" -> {
                val heard = HashMap<String, Long>(); history.forEach { if (it.ms > 20_000 && it.song.id !in heard) heard[it.song.id] = it.at }
                // Three days: long enough to matter for a list of a few hundred songs.
                val (recent, fresh) = rest.shuffled(r).partition { i -> heard[songs[i].id]?.let { now - it < 3 * 24 * 3600_000L } == true }
                fresh + recent.sortedBy { heard.getValue(songs[it].id) }
            }
            else -> rest.shuffled(r)
        }
        return (if (current in songs.indices) listOf(current) + out else out).toIntArray()
    }

    /** The night [now] belongs to, if the plan covers this hour; each night has one name, so the timer starts once in it. */
    fun night(now: Long, from: Int = planFrom.value, to: Int = planTo.value): String? {
        val c = Calendar.getInstance().apply { timeInMillis = now }; val h = c.get(Calendar.HOUR_OF_DAY)
        val inside = if (from == to) true else if (from < to) h in from until to else h >= from || h < to
        if (!inside) return null
        if (from > to && h < to) c.add(Calendar.DAY_OF_YEAR, -1)
        return "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
    }

    fun volumeOf(key: String): Int? = volumes.value.split(',').firstOrNull { it.substringBeforeLast('=') == key }?.substringAfterLast('=')?.toIntOrNull()
    fun keepVolume(key: String, v: Int) { if (volumeOf(key) != v) volumes.value = (listOf("$key=$v") + volumes.value.split(',').filter { it.isNotBlank() && it.substringBeforeLast('=') != key }).take(20).joinToString(",") }
}

/** Tells when a phone that lay still is picked up. */
class LiftReader {
    private var x = 0f; private var y = 0f; private var z = 0f; private var n = 0
    fun feed(a: Float, b: Float, c: Float): Boolean {
        if (n < 5) { x += a / 5; y += b / 5; z += c / 5; n++; return false }
        return abs(a - x) + abs(b - y) + abs(c - z) > 4.5f
    }
}
