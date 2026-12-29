package com.mouara.music.playback

import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Notes
import com.mouara.music.core.tr
import com.mouara.music.ui.components.Overlay

/** "Rest your ears": after so many hours of music with no break of ten minutes, one quiet notification. */
object EarRest {
    private var minutes = 0
    private var last = 0L

    /** Called about once a minute while music plays. Returns true when it is time for a rest. */
    internal fun count(now: Long, hours: Int): Boolean {
        if (hours <= 0) { minutes = 0; return false }
        if (now - last > 10 * 60_000L) minutes = 0
        last = now
        if (++minutes < hours * 60) return false
        minutes = 0
        return true
    }

    fun minute() {
        if (!count(System.currentTimeMillis(), Fx.earRest.value)) return
        val text = tr("Kau dah mendengar ${Fx.earRest.value} jam tanpa henti.", "You have been listening for ${Fx.earRest.value} hours without a break.")
        Notes.show(tr("Rehatkan telinga sekejap", "Give your ears a rest"), text)
        Overlay.toast(tr("Rehatkan telinga sekejap", "Give your ears a rest"), R.drawable.ic_headphones)
    }
}
