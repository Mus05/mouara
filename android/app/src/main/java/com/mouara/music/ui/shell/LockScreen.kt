package com.mouara.music.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mouara.music.R
import com.mouara.music.core.tr
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.AppIconArt
import com.mouara.music.ui.theme.M

/** Over everything until the phone says who it is (core/Lock.kt). */
@Composable
fun LockScreen(ask: () -> Unit) {
    val ctx = LocalContext.current
    BackHandler { (ctx as? android.app.Activity)?.moveTaskToBack(true) }
    Column(
        Modifier.fillMaxSize().background(M.c.bg).clickable(remember { MutableInteractionSource() }, null) {},
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIconArt(size = 84.dp)
        Text(tr("Mouara dikunci", "Mouara is locked"), style = M.t.title2, color = M.c.text)
        AccentButton(tr("Buka", "Unlock"), R.drawable.ic_lock_open, ask)
    }
}
