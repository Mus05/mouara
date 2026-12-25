package com.mouara.car.island

import com.mouara.car.core.Pref
import com.mouara.car.core.bool
import com.mouara.car.core.int
import com.mouara.car.core.str

/** Dynamic Island settings (v2, Material Expressive look). New keys, so old 1.0–1.3 island settings are ignored. */
object IslandPrefs {
    val on = bool("isl2_on", true)
    /** below: under the status bar (safe on HyperOS, which draws its own island on the camera) · camera: on the punch-hole. */
    val position = str("isl2_position", "below")
    val yOffset = int("isl2_y", 6)          // dp below the status bar
    val size = int("isl2_size", 100)        // %
    val showInApp = bool("isl2_in_app", false)
    val tapAction = str("isl2_tap", "expand") // expand | open | toggle
    val collapseAfter = int("isl2_collapse", 5) // seconds, 0 = never
    val haptics = bool("isl2_haptics", true)
    val colourful = bool("isl2_colour", true)  // tint with the artwork colour (Material You style)

    val all: List<Pref<*>> = listOf(on, position, yOffset, size, showInApp, tapAction, collapseAfter, haptics, colourful)
}
