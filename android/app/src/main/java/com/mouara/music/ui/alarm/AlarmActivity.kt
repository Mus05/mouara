package com.mouara.music.ui.alarm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.tr
import com.mouara.music.playback.Alarms
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.Ringer
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.MouaraTheme
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Over the lock screen while an alarm rings. */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(state)
        if (android.os.Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { MouaraTheme { val a by Ringer.now.collectAsState(); LaunchedEffect(a) { if (a == null) finish() }; AlarmFace({ Ringer.later(this) }, { Ringer.stop(false) }, { Ringer.stop(true) }) } }
    }
}

@Composable
internal fun AlarmFace(later: () -> Unit, stop: () -> Unit, music: () -> Unit) {
    val c = M.c; val song by NowPlaying.song.collectAsState(); val playing by NowPlaying.playing.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    // Half asleep, the back key must not lose the alarm.
    BackHandler { }
    Column(Modifier.fillMaxSize().background(c.bg).systemBarsPadding().verticalScroll(rememberScrollState()).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
        Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)), style = M.t.largeTitle.copy(fontSize = 92.sp, lineHeight = 100.sp, fontWeight = FontWeight.SemiBold), color = c.text)
        Text(SimpleDateFormat("EEEE, d MMMM", if (com.mouara.music.core.Lang.ms) Locale("ms") else Locale.ENGLISH).format(Date(now)), style = M.t.title3, color = c.text2)
        Spacer(Modifier.height(18.dp))
        val s = song
        if (s != null && playing) {
            Artwork(s.thumbnail, Modifier.size(190.dp), RoundedRectangle(24.dp)); Spacer(Modifier.height(10.dp))
            Text(s.title, style = M.t.title3.copy(fontWeight = FontWeight.SemiBold), color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(s.artistText, style = M.t.callout, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        } else Text(tr("Penggera", "Alarm"), style = M.t.title2, color = c.text)
        Spacer(Modifier.height(26.dp))
        val wide = Modifier.widthIn(max = 420.dp).fillMaxWidth()
        AccentButton(tr("Tunda ${Alarms.SNOOZE} minit", "Snooze ${Alarms.SNOOZE} minutes"), R.drawable.ic_moon, { Haptic.thump(); later() }, wide.height(64.dp))
        Spacer(Modifier.height(4.dp))
        AccentButton(tr("Berhenti", "Stop"), R.drawable.ic_x, { Haptic.thump(); stop() }, wide.height(56.dp), filled = false)
        if (s != null && playing) AccentButton(tr("Dah bangun, biar lagu main", "I'm up, keep the music on"), R.drawable.io_play, { Haptic.tap(); music() }, wide, filled = false)
    }
}
