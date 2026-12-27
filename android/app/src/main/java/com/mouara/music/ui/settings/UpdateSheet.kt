package com.mouara.music.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mouara.music.BuildConfig
import com.mouara.music.R
import com.mouara.music.core.Release
import com.mouara.music.core.Updater
import com.mouara.music.core.Updater.Problem
import com.mouara.music.core.Updater.State
import com.mouara.music.core.tr
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.AppIconArt
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.theme.M

object UpdateText {
    /** One line under "Check for updates". */
    fun row(s: State): String = when (s) {
        State.Idle -> tr("Tekan untuk semak", "Tap to check")
        State.Checking -> tr("Sedang semak…", "Checking…")
        State.Latest -> tr("Anda menggunakan versi terkini", "You're on the latest version")
        is State.Available -> tr("Versi ${s.release.version} tersedia", "Version ${s.release.version} is available")
        is State.Downloading -> tr("Memuat turun ${s.release.version} · ${(s.progress * 100).toInt()}%", "Downloading ${s.release.version} · ${(s.progress * 100).toInt()}%")
        is State.Ready -> tr("Versi ${s.release.version} sedia dipasang", "Version ${s.release.version} is ready to install")
        is State.Failed -> problem(s)
    }

    fun problem(s: State.Failed): String = when (s.problem) {
        Problem.Offline -> tr("Talian terputus. Semak internet dan cuba lagi.", "The connection dropped. Check your internet and try again.")
        Problem.Broken -> tr("Laman Mouara tidak menjawab dengan betul. Cuba sebentar lagi.", "Mouara's website did not answer properly. Try again shortly.")
        Problem.WrongFile -> tr("Fail yang diterima tidak sepadan dengan yang diterbitkan, jadi ia dibuang.", "The file received does not match the published one, so it was deleted.")
        Problem.Space -> tr("Ruang telefon tidak cukup. Kosongkan sedikit dan cuba lagi.", "Not enough space on the phone. Free some up and try again.")
    }
}

/** What "Check for updates" does: opens the sheet when there is something to say, else checks. */
fun onUpdateRow(s: State) {
    if (Updater.pending(s) != null) updateSheet() else Updater.check()
}

fun updateSheet() = Overlay.sheet { dismiss ->
    val s by Updater.state.collectAsState()
    // Read again when the user comes back from Android's permission page.
    val life by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val allowed = remember(life) { Updater.canInstall() }
    val r = Updater.pending(s)
    if (r == null) {
        Text(UpdateText.row(s), style = M.t.body, color = M.c.text, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
        return@sheet
    }
    Header(r)
    if (r.news.isNotEmpty()) Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        r.news.forEach { n ->
            Row {
                Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(M.c.accent))
                Spacer(Modifier.width(12.dp))
                Text(n, style = M.t.body, color = M.c.text, modifier = Modifier.weight(1f))
            }
        }
    }
    (s as? State.Failed)?.let { Note(UpdateText.problem(it), M.c.danger) }
    (s as? State.Downloading)?.let { Progress(it.progress) }
    if (s is State.Ready) Note(
        if (allowed) tr("Muzik akan berhenti sekejap semasa pemasangan. Playlist dan tetapan kau kekal.", "Music stops for a moment while installing. Your playlists and settings stay.")
        else tr("Android perlu kebenaran kau sekali: hidupkan \"Benarkan daripada sumber ini\" untuk Mouara, kemudian kembali ke sini.", "Android needs your permission once: turn on \"Allow from this source\" for Mouara, then come back here."),
        M.c.text2,
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val half = Modifier.weight(1f)
        when (val now = s) {
            is State.Downloading -> AccentButton(tr("Batal", "Cancel"), null, { Updater.cancel() }, half, filled = false)
            is State.Ready -> {
                AccentButton(tr("Nanti", "Later"), null, dismiss, half, filled = false)
                AccentButton(if (allowed) tr("Pasang", "Install") else tr("Beri kebenaran", "Give permission"), null, {
                    if (!Updater.canInstall()) Updater.askPermission()
                    else if (!Updater.install(now)) Overlay.toast(tr("Pemasang tak dapat dibuka", "The installer could not be opened"))
                }, half)
            }
            else -> {
                AccentButton(tr("Nanti", "Later"), null, dismiss, half, filled = false)
                AccentButton(if (now is State.Failed) tr("Cuba lagi", "Try again") else tr("Muat turun", "Download"), R.drawable.ic_download, { Updater.download(r) }, half)
            }
        }
    }
}

@Composable
private fun Header(r: Release) = Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    AppIconArt(size = 56.dp)
    Spacer(Modifier.width(16.dp))
    Column(Modifier.weight(1f)) {
        Text("Mouara ${r.version}", style = M.t.title3, color = M.c.text)
        val mb = "%.0f MB".format(r.size / 1_000_000f)
        Text(tr("$mb · sekarang ${BuildConfig.VERSION_NAME}", "$mb · you have ${BuildConfig.VERSION_NAME}"), style = M.t.subhead, color = M.c.text2)
    }
}

@Composable
private fun Note(text: String, color: androidx.compose.ui.graphics.Color) =
    Text(text, style = M.t.subhead, color = color, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))

@Composable
private fun Progress(p: Float) = Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
    val w by animateFloatAsState(p, label = "update")
    Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(M.c.chip)) {
        Box(Modifier.fillMaxWidth(w.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(M.c.accent))
    }
    Spacer(Modifier.height(6.dp))
    Text(tr("Memuat turun ", "Downloading ") + "${(p * 100).toInt()}%", style = M.t.footnote, color = M.c.text2)
}
