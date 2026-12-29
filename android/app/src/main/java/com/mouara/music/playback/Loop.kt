package com.mouara.music.playback

import kotlinx.coroutines.flow.MutableStateFlow

/** Repeats a part of the current song: the first mark is A, the second B. Forgotten when the song changes. */
object Loop {
    val a = MutableStateFlow<Long?>(null)
    val b = MutableStateFlow<Long?>(null)

    /** Both marks are set. */
    val on: Boolean get() = a.value != null && b.value != null

    /** Sets A, then B, then clears. */
    fun mark(at: Long = NowPlaying.position.value) {
        val from = a.value
        when {
            from == null -> a.value = at
            b.value != null -> clear()
            at - from >= 1000 -> b.value = at
            from - at >= 1000 -> { a.value = at; b.value = from } // marked backwards
        }
    }

    fun clear() { a.value = null; b.value = null }

    /** Where to go from [pos], or null to play on. */
    fun jump(pos: Long): Long? { val from = a.value ?: return null; val to = b.value ?: return null; return if (pos >= to || pos < from - 1500) from else null }
}
