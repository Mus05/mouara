package com.mouara.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset

/** Where the pointer is in the window, -1..1 on both axes from its middle. Set by the window itself (Main.kt). */
object Mouse { var at by mutableStateOf(Offset.Zero) }

/** The phone leans its covers with a sensor; a PC has a pointer. Read it while drawing. */
@Composable
fun rememberTilt(): State<Offset> {
    val on by rememberUpdatedState(com.mouara.music.core.Fx.moves())
    return remember { androidx.compose.runtime.derivedStateOf { if (on) Mouse.at else Offset.Zero } }
}
