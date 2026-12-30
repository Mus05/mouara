package com.mouara.music.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.media.audiofx.AudioEffect
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.mouara.music.playback.Downloads
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.glass.LocalBackdrop
import com.mouara.music.ui.glass.kit.LiquidSlider
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
import com.mouara.music.yt.Album
import com.mouara.music.yt.Artist
import com.mouara.music.yt.Playlist
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Shared actions: menus, share, playlists, timers. */
object Actions {
    private val scope: CoroutineScope = MainScope()

    fun link(song: Song) = "https://music.youtube.com/watch?v=${song.id}"

    fun share(text: String, subject: String? = null) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        if (subject != null) i.putExtra(Intent.EXTRA_SUBJECT, subject)
        App.startActivity(Intent.createChooser(i, tr("Kongsi", "Share")))
    }

    fun shareSong(s: Song) {
        if (s.isLocal) { Overlay.toast(tr("Fail tempatan tak boleh dikongsi", "Local files can't be shared")); return }
        share("${s.title} — ${s.artistText}\n${link(s)}", s.title)
    }

    /** Opens the NFC tool ready to write [job] on the next tag. */
    fun writeNfc(job: com.mouara.music.nfc.NfcTags.WriteJob) {
        com.mouara.music.nfc.NfcTags.pending.value = job
        Nav.playerOpen = false
        Nav.push(Route.Nfc)
    }

    fun copy(text: String) {
        val cm = App.ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Mouara", text))
        Overlay.toast(tr("Pautan disalin", "Link copied"))
    }

    fun goAlbum(s: Song) {
        val id = s.album?.id
        if (id != null) Nav.push(Route.AlbumPage(id)) else scope.launch {
            Overlay.toast(tr("Mencari album…", "Finding album…"))
            val r = runCatching { YouTube.next(s.id) }.getOrNull()
            val aid = r?.songs?.firstOrNull { it.id == s.id }?.album?.id
            if (aid != null) Nav.push(Route.AlbumPage(aid)) else Overlay.toast(tr("Album tidak ditemui", "Album not found"))
        }
    }

    fun goArtist(s: Song) {
        val a = s.artists.firstOrNull { it.id != null }
        if (a?.id != null) Nav.push(Route.ArtistPage(a.id, Artist(a.id, a.name))) else Overlay.toast(tr("Artis tidak ditemui", "Artist not found"))
    }

    fun songMenu(song: Song, anchor: Rect? = null, playlistId: String? = null, extra: Triple<String, Int, () -> Unit>? = null) {
        val content: @Composable androidx.compose.foundation.layout.ColumnScope.(() -> Unit) -> Unit = { dismiss ->
            val liked = Library.data.collectAsState().value.likedAt.containsKey(song.id)
            MenuHeader(song.title, song.artistText, song.thumbnail) {
                androidx.compose.foundation.layout.Box(Modifier.size(40.dp).pressable({ Library.toggleLike(song) }), contentAlignment = Alignment.Center) {
                    Icon(painterResource(if (liked) R.drawable.io_heart else R.drawable.ic_heart), null, tint = if (liked) M.c.accent else M.c.text, modifier = Modifier.size(24.dp))
                }
            }
            MenuDivider()
            MenuQuickActions(listOf(
                QuickAction(R.drawable.ic_list_plus, tr("Playlist", "Playlist")) { dismiss(); addToPlaylist(listOf(song)) },
                QuickAction(R.drawable.ic_share, tr("Kongsi", "Share")) { dismiss(); shareSong(song) },
                QuickAction(R.drawable.ic_radio, "Radio") { dismiss(); PlayerConn.playRadio(song) },
                when {
                    song.id in Downloads.running -> QuickAction(R.drawable.ic_x, tr("Batal muat turun", "Stop")) { dismiss(); Downloads.cancel(song.id); Overlay.toast(tr("Muat turun dibatalkan", "Download stopped"), R.drawable.ic_x) }
                    Library.isDownloaded(song.id) -> QuickAction(R.drawable.ic_trash, tr("Padam fail", "Delete file")) { dismiss(); Downloads.remove(listOf(song)); Overlay.toast(tr("Muat turun dipadam", "Download deleted"), R.drawable.ic_trash) }
                    else -> QuickAction(R.drawable.ic_download, tr("Muat turun", "Download")) { dismiss(); if (Downloads.start(listOf(song))) Overlay.toast(tr("Memuat turun…", "Downloading…"), R.drawable.ic_download) }
                },
            ))
            MenuDivider()
            MenuItem(tr("Main seterusnya", "Play next"), R.drawable.ic_list_ordered) { dismiss(); PlayerConn.playNext(song); Overlay.toast(tr("Dimain seterusnya", "Playing next")) }
            MenuItem(tr("Tambah ke barisan", "Add to queue"), R.drawable.ic_list_music) { dismiss(); PlayerConn.enqueue(song); Overlay.toast(tr("Ditambah ke barisan", "Added to queue"), R.drawable.ic_list_music) }
            MenuItem(tr("Hantar ke geng", "Send to the gang"), R.drawable.ic_users) { dismiss(); com.mouara.music.ui.geng.sendSheet(listOf(song)) }
            val later = Library.data.collectAsState().value.later.any { it.id == song.id }
            MenuItem(if (later) tr("Buang dari Dengar kemudian", "Remove from Listen later") else tr("Dengar kemudian", "Listen later"), if (later) R.drawable.ic_check else R.drawable.ic_list_clock) { dismiss(); if (later) Library.notLater(song.id) else { Library.later(listOf(song)); Overlay.toast(tr("Ditambah ke Dengar kemudian", "Added to Listen later"), R.drawable.ic_list_clock) } }
            val note = Library.data.collectAsState().value.notes[song.id]
            MenuItem(tr("Bintang, tag dan nota", "Stars, tags and note"), if (note == null) R.drawable.ic_star else R.drawable.io_star, value = note?.let { n -> listOfNotNull(n.stars.takeIf { it > 0 }?.let { "$it" }, n.tags.firstOrNull()?.let { "#$it" }).joinToString(" ").take(16) }) { dismiss(); com.mouara.music.ui.library.songNoteSheet(song) }
            MenuItem(tr("Pilih beberapa lagu", "Choose several songs"), R.drawable.ic_circle_dot) { dismiss(); Pick.start(song, playlistId?.takeIf { it.startsWith("mp_") }) }
            MenuItem(tr("Halaman lagu", "Song page"), R.drawable.ic_file_music) { dismiss(); Nav.push(Route.SongPage(song)) }
            MenuItem(tr("Maklumat lagu", "Song details"), R.drawable.ic_info) { dismiss(); com.mouara.music.ui.player.songInfoSheet(song) }
            if (!song.isLocal) {
                MenuItem(tr("Pergi ke album", "Go to album"), R.drawable.ic_disc_3) { dismiss(); goAlbum(song) }
                MenuItem(tr("Pergi ke artis", "Go to artist"), R.drawable.ic_mic_vocal) { dismiss(); goArtist(song) }
                MenuItem(tr("Salin pautan", "Copy link"), R.drawable.ic_link) { dismiss(); copy(link(song)) }
                MenuItem(tr("Tulis ke tag NFC", "Write to NFC tag"), R.drawable.ic_nfc) { dismiss(); writeNfc(com.mouara.music.nfc.NfcTags.WriteJob(song.title, song.artistText, com.mouara.music.nfc.NfcTags.songLink(song.id))) }
            }
            MenuItem(tr("Jangan main lagi", "Don't play again"), R.drawable.ic_ban) { dismiss(); blockSheet(song) }
            extra?.let { (label, icon, act) -> MenuItem(label, icon, danger = true) { dismiss(); act() } }
            if (playlistId != null && playlistId.startsWith("mp_")) {
                MenuItem(tr("Buang dari playlist", "Remove from playlist"), R.drawable.ic_trash, danger = true) {
                    dismiss(); if (com.mouara.music.ui.library.free(playlistId)) { Library.removeFromPlaylist(playlistId, song.id); Overlay.toast(tr("Dibuang dari playlist", "Removed from the playlist"), R.drawable.ic_trash, tr("Batal", "Undo")) { Library.bin().firstOrNull { it.song && it.list.id == playlistId && it.list.songs.firstOrNull()?.id == song.id }?.let(Library::unbin) } }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        if (anchor != null) Overlay.popover(anchor, content) else Overlay.sheet(content)
    }

    fun albumMenu(a: Album, songs: List<Song>) = Overlay.sheet { dismiss ->
        val saved = Library.data.collectAsState().value.albums.any { it.browseId == a.browseId }
        MenuHeader(a.title, a.artistText, a.thumbnail)
        MenuDivider()
        MenuItem(if (saved) tr("Buang dari pustaka", "Remove from library") else tr("Simpan ke pustaka", "Add to library"), if (saved) R.drawable.ic_check else R.drawable.ic_plus) { Library.toggleAlbum(a) }
        PinItem(a.key)
        MenuItem(tr("Main seterusnya", "Play next"), R.drawable.ic_list_ordered) { dismiss(); PlayerConn.playNext(songs) }
        MenuItem(tr("Tambah ke barisan", "Add to queue"), R.drawable.ic_list_music) { dismiss(); PlayerConn.enqueue(songs) }
        MenuItem(tr("Tambah ke playlist", "Add to playlist"), R.drawable.ic_list_plus) { dismiss(); addToPlaylist(songs) }
        DownloadAllItem(songs, dismiss)
        MenuItem(tr("Hantar ke geng", "Send to the gang"), R.drawable.ic_users) { dismiss(); com.mouara.music.ui.geng.sendItem(a) }
        MenuItem(tr("Kongsi", "Share"), R.drawable.ic_share) { dismiss(); share("${a.title} — ${a.artistText}\nhttps://music.youtube.com/browse/${a.browseId}") }
        MenuItem(tr("Tulis ke tag NFC", "Write to NFC tag"), R.drawable.ic_nfc) { dismiss(); writeNfc(com.mouara.music.nfc.NfcTags.WriteJob(a.title, a.artistText, com.mouara.music.nfc.NfcTags.albumLink(a.browseId))) }
        Spacer(Modifier.height(6.dp))
    }

    fun playlistMenu(p: Playlist, songs: List<Song>) = Overlay.sheet { dismiss ->
        val saved = Library.data.collectAsState().value.savedPlaylists.any { it.id == p.id }
        MenuHeader(p.title, p.author ?: "", p.thumbnail)
        MenuDivider()
        if (!p.local) MenuItem(if (saved) tr("Buang dari pustaka", "Remove from library") else tr("Simpan ke pustaka", "Add to library"), if (saved) R.drawable.ic_check else R.drawable.ic_plus) { Library.togglePlaylist(p) }
        MenuItem(tr("Main seterusnya", "Play next"), R.drawable.ic_list_ordered) { dismiss(); PlayerConn.playNext(songs) }
        MenuItem(tr("Tambah ke barisan", "Add to queue"), R.drawable.ic_list_music) { dismiss(); PlayerConn.enqueue(songs) }
        PinItem(p.key)
        DownloadAllItem(songs, dismiss)
        if (songs.isNotEmpty()) MenuItem(tr("Pilih beberapa lagu", "Choose several songs"), R.drawable.ic_circle_dot) { dismiss(); Pick.start(null, p.id.takeIf { p.local }) }
        MenuItem(tr("Salin ke playlist saya", "Copy to my playlist"), R.drawable.ic_copy) { dismiss(); Library.createPlaylist(p.title, songs); Overlay.toast(tr("Playlist disalin", "Playlist copied"), R.drawable.ic_check) }
        if (songs.isNotEmpty()) MenuItem(tr("Kongsi senarai lagu", "Share the song list"), R.drawable.ic_scroll_text) { dismiss(); share(songs.mapIndexed { i, s -> "${i + 1}. ${s.title} — ${s.artistText}" }.joinToString("\n", prefix = p.title + "\n\n"), p.title) }
        if (p.local) {
            val self = Library.playlist(p.id)?.rule != null; fun free() = com.mouara.music.ui.library.free(p.id)
            MenuItem(tr("Lagi untuk playlist ini", "More for this playlist"), R.drawable.ic_sliders_horizontal) { dismiss(); com.mouara.music.ui.library.playlistMoreSheet(p.id) }
            if (songs.size > 1 && !self) MenuItem(tr("Susun semula lagu", "Rearrange songs"), R.drawable.ic_arrow_up_down) { dismiss(); if (free()) Nav.push(Route.Rearrange(p.id)) }
            if (!self) MenuItem(tr("Buang lagu berulang", "Remove repeated songs"), R.drawable.ic_layers) { dismiss(); if (!free()) return@MenuItem; val n = Library.dedupePlaylist(p.id); Overlay.toast(if (n == 0) tr("Tiada lagu berulang", "No repeated songs") else tr("$n lagu berulang dibuang", "$n repeated songs removed"), R.drawable.ic_check) }
            if (!self) MenuItem(tr("Gabung dengan playlist lain", "Merge with another playlist"), R.drawable.ic_blend) { dismiss(); if (free()) mergeSheet(p, songs) }
            MenuItem(tr("Tukar nama", "Rename"), R.drawable.ic_pencil) { dismiss(); if (free()) Overlay.prompt(tr("Nama playlist", "Playlist name"), "", p.title) { Library.renamePlaylist(p.id, it) } }
            MenuItem(tr("Padam playlist", "Delete playlist"), R.drawable.ic_trash, danger = true) {
                dismiss(); if (free()) Overlay.confirm(tr("Padam playlist?", "Delete playlist?"), p.title + tr(". Boleh dipulih dari Tong sampah dalam Pustaka selama 30 hari.", ". It can be restored from the Bin in the Library for 30 days."), tr("Padam", "Delete")) { Library.deletePlaylist(p.id); if (Nav.current == Route.LocalPlaylistPage(p.id)) Nav.pop() }
            }
        } else MenuItem(tr("Kongsi", "Share"), R.drawable.ic_share) { dismiss(); share("${p.title}\nhttps://music.youtube.com/playlist?list=${p.id}") }
        if (!p.local) MenuItem(tr("Tulis ke tag NFC", "Write to NFC tag"), R.drawable.ic_nfc) { dismiss(); writeNfc(com.mouara.music.nfc.NfcTags.WriteJob(p.title, p.author ?: "Playlist", com.mouara.music.nfc.NfcTags.playlistLink(p.id))) }
        Spacer(Modifier.height(6.dp))
    }

    fun addToPlaylist(songs: List<Song>) = Overlay.sheet { dismiss ->
        val lists = Library.data.collectAsState().value.let { d -> d.playlists.filter { it.rule == null && "playlist:${it.id}" !in d.archived } }
        SheetTitle(tr("Tambah ke playlist", "Add to playlist"), if (songs.size == 1) songs.first().title else "${songs.size} " + tr("lagu", "songs"))
        MenuItem(tr("Playlist baharu…", "New playlist…"), R.drawable.ic_plus, tint = M.c.accent) {
            dismiss()
            Overlay.prompt(tr("Playlist baharu", "New playlist"), tr("Nama", "Name")) { name ->
                Library.createPlaylist(name, songs); Overlay.toast(tr("Playlist dicipta", "Playlist created"))
            }
        }
        lists.forEach { p ->
            MenuItem(p.name, if (p.locked) R.drawable.ic_lock else null, value = "${p.songs.size}", tint = M.c.text3) { dismiss(); if (!com.mouara.music.ui.library.free(p.id)) return@MenuItem; Library.addToPlaylist(p.id, songs); Overlay.toast(tr("Ditambah ke ${p.name}", "Added to ${p.name}")) }
        }
        Spacer(Modifier.height(6.dp))
    }

    fun sleepTimer() = Overlay.sheet { dismiss ->
        val at by NowPlaying.sleepAt.collectAsState()
        SheetTitle(tr("Pemasa tidur", "Sleep timer"), if (at > 0) tr("Aktif · tamat ", "On · ends ") + android.text.format.DateFormat.format("HH:mm", at) else null)
        listOf(5, 15, 30, 45, 60, 90).forEach { m ->
            MenuItem("$m " + tr("minit", "minutes"), R.drawable.ic_moon) { dismiss(); PlaybackService.instance?.setSleepTimer(m); Overlay.toast(tr("Pemasa: $m minit", "Timer: $m minutes")) }
        }
        MenuItem(tr("Hujung lagu ini", "End of this song"), R.drawable.ic_hourglass) { dismiss(); PlaybackService.instance?.setSleepTimer(0, endOfSong = true) }
        MenuItem(tr("Minit pilihan sendiri…", "Other number of minutes…"), R.drawable.ic_pencil) { dismiss(); Overlay.prompt(tr("Berapa minit?", "How many minutes?"), "20", confirm = tr("Mula", "Start")) { t ->
            val m = t.filter { it.isDigit() }.take(3).toIntOrNull() ?: 0
            if (m in 1..600) { PlaybackService.instance?.setSleepTimer(m); Overlay.toast(tr("Pemasa: $m minit", "Timer: $m minutes"), R.drawable.ic_moon) } else Overlay.toast(tr("Masukkan 1 hingga 600", "Enter 1 to 600"))
        } }
        val songs by NowPlaying.sleepSongs.collectAsState()
        MenuItem(tr("Selepas beberapa lagu", "After a few songs"), R.drawable.ic_list_music, value = if (songs > 0) "$songs" else null) { dismiss(); Overlay.choose(tr("Berhenti selepas", "Stop after"), listOf(2, 3, 5, 10, 15).map { it to "$it " + tr("lagu", "songs") }, songs) { PlaybackService.instance?.sleepAfterSongs(it); Overlay.toast(tr("Berhenti selepas $it lagu", "Stops after $it songs"), R.drawable.ic_moon) } }
        if (at > 0 && !NowPlaying.sleepEndOfSong.collectAsState().value) MenuItem(tr("Tambah 5 minit", "Add 5 minutes"), R.drawable.ic_plus) { val left = ((at - System.currentTimeMillis()) / 60_000.0).let { Math.ceil(it).toInt() }.coerceAtLeast(0); PlaybackService.instance?.setSleepTimer(left + 5) }
        MenuItem(tr("Penggera bangun", "Wake-up alarm"), R.drawable.ic_sunrise, value = com.mouara.music.playback.Alarms.upcoming()?.let { android.text.format.DateFormat.format("HH:mm", it.first).toString() }) { dismiss(); Nav.playerOpen = false; Nav.push(Route.Alarms) }
        if (at > 0 || songs > 0) MenuItem(tr("Matikan pemasa", "Turn off timer"), R.drawable.ic_x, danger = true) { dismiss(); PlaybackService.instance?.setSleepTimer(0) }
        Spacer(Modifier.height(6.dp))
    }

    fun tempoPitch() = Overlay.sheet { _ ->
        val speed by Prefs.speed.flow.collectAsState()
        val pitch by Prefs.pitch.flow.collectAsState()
        SheetTitle(tr("Tempo dan pic", "Tempo and pitch"))
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
                val on = speed == v
                androidx.compose.foundation.layout.Box(Modifier.weight(1f).clip(com.kyant.shapes.Capsule()).background(if (on) M.c.text else M.c.chip).pressable({ Prefs.speed.value = v; com.mouara.music.core.Haptic.tick() }).padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text("$v".removeSuffix(".0") + "×", style = M.t.callout, color = if (on) M.c.bg else M.c.text)
                }
            }
        }
        SliderBlock(tr("Tempo", "Tempo"), "%.2f×".format(speed), speed, 0.5f..2f) { Prefs.speed.value = (it * 20).toInt() / 20f }
        SliderBlock(tr("Pic", "Pitch"), "%.2f×".format(pitch), pitch, 0.5f..2f) { Prefs.pitch.value = (it * 20).toInt() / 20f }
        MenuItem(tr("Set semula", "Reset"), R.drawable.ic_rotate_ccw) { Prefs.speed.value = 1f; Prefs.pitch.value = 1f }
        Spacer(Modifier.height(6.dp))
    }

    fun soundStyle() = Overlay.sheet { dismiss ->
        val cur by Prefs.soundStyle.flow.collectAsState()
        SheetTitle(tr("Gaya bunyi", "Sound style"))
        AudioFx.scenes.forEach { s -> MenuItem(AudioFx.styleLabel(s.key), if (s.key == cur) R.drawable.ic_check else s.icon, tint = if (s.key == cur) M.c.accent else M.c.text2) { AudioFx.setStyle(s.key); dismiss() } }
        Spacer(Modifier.height(6.dp))
    }

    fun systemEqualizer() {
        val i = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, AudioFx.sessionId)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, App.ctx.packageName)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        runCatching { App.startActivity(i) }.onFailure { Overlay.toast(tr("Telefon ini tiada equalizer sistem", "No system equalizer on this phone")) }
    }

    /** Renders a shareable poster: artwork, title, artist and the current lyric line. */
    fun makePoster(song: Song, lyric: String = NowPlaying.currentLineText()) = scope.launch {
        val art = NowPlaying.art.value
        val bmp = withContext(Dispatchers.Default) { renderPoster(song, art, lyric, NowPlaying.palette.value) }
        val f = withContext(Dispatchers.IO) {
            File(App.ctx.cacheDir, "share").apply { mkdirs() }.resolve("mouara_poster.png").also { out ->
                out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
        val uri = FileProvider.getUriForFile(App.ctx, "${App.ctx.packageName}.files", f)
        val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        App.startActivity(Intent.createChooser(i, tr("Kongsi poster", "Share poster")))
    }

    /** Any picture, handed to another app. */
    suspend fun shareImage(b: Bitmap, name: String) {
        val f = withContext(Dispatchers.IO) { File(App.ctx.cacheDir, "share").apply { mkdirs() }.resolve(name).also { o -> o.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } }
        val uri = FileProvider.getUriForFile(App.ctx, "${App.ctx.packageName}.files", f)
        App.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), tr("Kongsi gambar", "Share picture")))
    }

    /** "Don't play again": the song or its artist stays out of radio, mixes and lists. It still plays when tapped. */
    fun blockSheet(song: Song) = Overlay.sheet { dismiss ->
        SheetTitle(tr("Jangan main lagi", "Don't play again"), tr("Radio, mix dan senarai akan melangkaunya. Batalkan bila-bila dalam Tetapan, Umum.", "Radio, mixes and lists will skip it. Undo this any time in Settings, General."))
        fun done(undo: () -> Unit) {
            dismiss()
            if (NowPlaying.song.value?.let { Library.isBlocked(it) } == true) PlayerConn.next()
            Overlay.toast(tr("Takkan dimainkan lagi", "Won't be played again"), R.drawable.ic_ban, tr("Batal", "Undo"), undo)
        }
        MenuItem(tr("Lagu ini", "This song"), R.drawable.io_musical_note, value = song.title.take(22)) { Library.block(song); done { Library.unblock(song) } }
        song.artists.firstOrNull()?.name?.takeIf { it.isNotBlank() }?.let { who -> MenuItem(tr("Semua lagu $who", "Every song by $who"), R.drawable.ic_mic_vocal) { Library.blockArtist(who); done { Library.unblockArtist(who) } } }
        Spacer(Modifier.height(6.dp))
    }

    private fun mergeSheet(p: Playlist, songs: List<Song>) = Overlay.sheet { dismiss ->
        val others = Library.data.collectAsState().value.playlists.filter { it.id != p.id }
        SheetTitle(tr("Gabung dengan", "Merge with"), tr("Lagunya ditambah ke \"${p.title}\". Playlist asal kekal.", "Its songs are added to \"${p.title}\". The other playlist stays."))
        others.forEach { o -> MenuItem(o.name, null, value = "${o.songs.size}") { dismiss(); Library.addToPlaylist(p.id, o.songs); Overlay.toast(tr("${o.name} digabungkan", "${o.name} merged"), R.drawable.ic_check) } }
        if (others.isEmpty()) Text(tr("Belum ada playlist lain.", "There is no other playlist yet."), style = M.t.subhead, color = M.c.text2, modifier = Modifier.padding(20.dp))
        Spacer(Modifier.height(6.dp))
    }

    private fun renderPoster(song: Song, art: Bitmap?, lyric: String, palette: List<Int>): Bitmap {
        val w = 1080; val h = 1920
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val cols = (palette + palette).take(3).toIntArray()
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), cols, null, Shader.TileMode.CLAMP) })
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = 0x55000000 })
        val size = 800f
        val left = (w - size) / 2f
        val top = 300f
        if (art != null) {
            val path = android.graphics.Path().apply { addRoundRect(RectF(left, top, left + size, top + size), 56f, 56f, android.graphics.Path.Direction.CW) }
            c.save(); c.clipPath(path)
            c.drawBitmap(Bitmap.createScaledBitmap(art, size.toInt(), size.toInt(), true), left, top, Paint(Paint.FILTER_BITMAP_FLAG))
            c.restore()
        }
        val typeface = runCatching { androidx.core.content.res.ResourcesCompat.getFont(App.ctx, R.font.plus_jakarta_sans) }.getOrNull()
        val titleP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = -0x1; textSize = 64f; this.typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD) }
        val subP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFFFFF.toInt(); textSize = 42f; this.typeface = typeface }
        val lyrP = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = -0x1; textSize = 58f; this.typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD) }
        fun draw(text: String, p: TextPaint, y: Float): Float {
            val l = StaticLayout.Builder.obtain(text, 0, text.length, p, w - 160).setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(3).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
            c.save(); c.translate(80f, y); l.draw(c); c.restore()
            return y + l.height
        }
        var y = top + size + 80f
        y = draw(song.title, titleP, y) + 10f
        y = draw(song.artistText, subP, y) + 70f
        if (lyric.isNotBlank()) draw("“$lyric”", lyrP, y)
        c.drawText("Mouara", 80f, h - 110f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); textSize = 40f; this.typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD) })
        return b
    }
}

@Composable
fun PinItem(key: String) {
    val on = key in Library.data.collectAsState().value.pins
    MenuItem(if (on) tr("Buang semat", "Unpin") else tr("Semat di Pustaka", "Pin in Library"), if (on) R.drawable.ic_star_off else R.drawable.ic_star) { com.mouara.music.core.Haptic.tap(); Library.togglePin(key) }
}

@Composable
private fun DownloadAllItem(songs: List<Song>, dismiss: () -> Unit) {
    val done by Downloads.done.collectAsState()
    if (songs.isEmpty()) return
    if (songs.any { it.id in Downloads.running }) MenuItem(tr("Batal muat turun", "Stop downloading"), R.drawable.ic_x) { dismiss(); songs.forEach { if (it.id in Downloads.running) Downloads.cancel(it.id) } }
    else if (songs.all { it.id in done || it.isLocal }) MenuItem(tr("Padam muat turun", "Delete downloads"), R.drawable.ic_trash) { dismiss(); Downloads.remove(songs.filter { it.id in done }); Overlay.toast(tr("Muat turun dipadam", "Downloads deleted"), R.drawable.ic_trash) }
    else MenuItem(tr("Muat turun semua", "Download all"), R.drawable.ic_download) { dismiss(); if (Downloads.start(songs)) Overlay.toast(tr("Memuat turun ${songs.size} lagu…", "Downloading ${songs.size} songs…"), R.drawable.ic_download) }
}

@Composable
fun SliderBlock(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    var cur by remember { mutableFloatStateOf(v) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = M.t.body, color = M.c.text)
            Text(value, style = M.t.subhead, color = M.c.text2)
        }
        LiquidSlider(
            value = { cur }, onValueChange = { cur = it; onChange(it) }, valueRange = range, visibilityThreshold = 0.01f,
            backdrop = LocalBackdrop.current, modifier = Modifier.fillMaxWidth(), accent = M.c.accent, light = !M.c.dark,
        )
    }
}
