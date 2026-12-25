package com.mouara.music.island

import com.mouara.music.core.Pref
import com.mouara.music.core.bool
import com.mouara.music.core.int
import com.mouara.music.core.str

/** Dynamic Island settings (keys from v2 kept so 1.6 choices carry over to the v3 island). */
object IslandPrefs {
    val on = bool("isl2_on", true)
    /**
     * auto: attached on phones without a punch-hole or notch, below the status bar on the others · edge: attached to the
     * top edge of the screen · below: under the status bar (safe on HyperOS, which draws its own island on the camera) ·
     * camera: on the punch-hole.
     */
    val position = str("isl2_position", "auto")
    val yOffset = int("isl2_y", 6)          // dp below the status bar
    val size = int("isl2_size", 100)        // %
    val showInApp = bool("isl2_in_app", false)
    val tapAction = str("isl2_tap", "expand") // expand | open | toggle
    val collapseAfter = int("isl2_collapse", 5) // seconds, 0 = never
    val haptics = bool("isl2_haptics", true)
    val colourful = bool("isl2_colour", true)  // tint with the artwork colour (Material You style)

    val all: List<Pref<*>> = listOf(on, position, yOffset, size, showInApp, tapAction, collapseAfter, haptics, colourful)
}
