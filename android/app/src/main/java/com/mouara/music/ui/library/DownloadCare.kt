package com.mouara.music.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Opt
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.Keep
import com.mouara.music.playback.MediaCache
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.settings.SRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun KeepLikedRow() {
    val on = Keep.LIKED in Opt.keepLists.now().split(',')
    if (!com.mouara.music.core.Fx.downloadLikes.now() && !on) return
    SRow(R.drawable.ic_cloud_download, tr("Yang lama pun", "The old ones too"), if (on) tr("Semua lagu disukai sentiasa ada dalam telefon", "Every liked song is always on the phone") else tr("Ketik untuk memuat turun lagu yang dah disukai sebelum ini", "Tap to download what you liked before as well"), chevron = false) { Haptic.tick(); Opt.flip(Opt.keepLists, Keep.LIKED, !on) }
}

/** Being moved between phone and card: how many are done. */
private var moving by mutableStateOf<Pair<Int, Int>?>(null)
private var mover: Job? = null

@Composable
fun DownloadRoomRows() {
    val cap = Opt.downloadCap.now(); fun gb(mb: Int) = if (mb == 0) tr("Tiada had", "No limit") else "${mb / 1024} GB"
    SRow(R.drawable.ic_gauge, tr("Had ruang muat turun", "Download limit"), if (cap == 0) gb(0) else gb(cap) + " · " + tr("yang lama tak didengar dibuang dahulu", "what you haven't played for longest goes first")) {
        Overlay.choose(tr("Had ruang muat turun", "Download limit"), listOf(0, 1024, 2048, 4096, 8192, 16_384, 32_768).map { it to gb(it) }, cap) { new ->
            val use = MediaCache.downloadBytes() / (1024 * 1024)
            if (new in 1 until use.toInt()) Overlay.confirm(tr("Buang sebahagian muat turun?", "Remove some downloads?"), tr("Muat turun sekarang $use MB. Lagu yang paling lama tak didengar akan dibuang sampai muat dalam ${gb(new)}. Lagu kekal dalam pustaka.", "Downloads now take $use MB. What you haven't played for longest is removed until it fits into ${gb(new)}. The songs stay in your library."), tr("Teruskan", "Continue")) { Opt.downloadCap.value = new; Keep.trim() }
            else Opt.downloadCap.value = new
        }
    }
    val card = remember { MediaCache.cardFolder(App.ctx) }; val onCard = Opt.downloadCard.now(); val now = moving
    if (card != null || onCard) SRow(R.drawable.ic_database, tr("Simpan muat turun di", "Keep downloads on"), when {
        now != null -> tr("Memindahkan ${now.first} / ${now.second}", "Moving ${now.first} / ${now.second}")
        card == null -> tr("Kad SD tiada. Buat masa ini dalam telefon.", "The memory card is missing. On the phone for now.")
        onCard -> tr("Kad SD", "The memory card"); else -> tr("Telefon", "The phone")
    }) { if (now != null) { mover?.cancel(); moving = null } else placeSheet(card != null) }
}

private fun placeSheet(there: Boolean) = Overlay.sheet { dismiss ->
    val on by Opt.downloadCard.flow.collectAsState()
    SheetTitle(tr("Simpan muat turun di", "Keep downloads on"), tr("Lagu di kad SD hanya boleh dimainkan luar talian selagi kad itu ada.", "Songs on the card only play offline while the card is in."))
    MenuItem(tr("Telefon", "The phone"), if (!on) R.drawable.ic_check else null) { dismiss(); Opt.downloadCard.value = false; offerMove(false) }
    if (there) MenuItem(tr("Kad SD", "The memory card"), if (on) R.drawable.ic_check else null) { dismiss(); if (MediaCache.useCard()) { Opt.downloadCard.value = true; offerMove(true) } else Overlay.toast(tr("Kad SD ini tak dapat ditulis", "This card cannot be written to")) }
}

private fun offerMove(toCard: Boolean) {
    val ids = Library.data.value.downloads.map { it.id }
    if (ids.isEmpty() || (!toCard && MediaCache.cardBytes() == 0L) || (toCard && MediaCache.downloadBytes() == MediaCache.cardBytes())) return
    Overlay.confirm(tr("Pindahkan yang dah ada?", "Move what is already there?"), tr("${ids.size} lagu. Biarkan app terbuka sampai siap.", "${ids.size} songs. Keep the app open until it is done."), tr("Pindahkan", "Move")) {
        mover = App.scope.launch {
            val me = coroutineContext[Job]; moving = 0 to ids.size
            val n = withContext(Dispatchers.IO) { MediaCache.move(ids, toCard, { me?.isActive != false }) { i -> App.scope.launch(Dispatchers.Main) { if (moving != null) moving = i to ids.size } } }
            moving = null; Overlay.toast(tr("$n lagu dipindahkan", "$n songs moved"), R.drawable.ic_check)
        }
    }
}
