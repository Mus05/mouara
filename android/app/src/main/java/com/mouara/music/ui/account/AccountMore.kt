package com.mouara.music.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.App
import com.mouara.music.R
import com.mouara.music.account.Bring
import com.mouara.music.account.Choices
import com.mouara.music.account.Copy
import com.mouara.music.account.Phone
import com.mouara.music.account.Phones
import com.mouara.music.account.Saver
import com.mouara.music.core.Haptic
import com.mouara.music.core.formatTime
import com.mouara.music.core.now
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.Trashed
import com.mouara.music.geng.Geng
import com.mouara.music.playback.PlaybackService
import com.mouara.music.ui.components.AccentButton
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.EmptyState
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.alive.Spinner
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.components.rowMotion
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.screens.LargeTitleScreen
import com.mouara.music.ui.settings.SGroup
import com.mouara.music.ui.settings.SLabel
import com.mouara.music.ui.settings.SRow
import com.mouara.music.ui.settings.SToggle
import com.mouara.music.ui.theme.M
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private fun trying(block: suspend () -> Unit) { App.scope.launch { try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { Overlay.toast(Geng.explain(e), R.drawable.ic_octagon_exclamation_point) } } }

internal fun ago(at: Long, now: Long = System.currentTimeMillis()): String { val m = (now - at) / 60_000; return when { at <= 0 -> "?"; m < 2 -> tr("baru tadi", "just now"); m < 60 -> tr("$m minit lalu", "$m min ago"); m < 1440 -> tr("${m / 60} jam lalu", "${m / 60} h ago"); else -> tr("${m / 1440} hari lalu", "${m / 1440} days ago") } }

// ---------------------------------------------------------------- going on from another phone

/** Said once when the app opens and another phone stopped later than this one. */
fun offerContinue(p: Phone) {
    val s = p.stopped ?: return
    if (com.mouara.music.playback.NowPlaying.playing.value || com.mouara.music.geng.Jams.on) return
    Overlay.toast("${s.title} · ${p.name}", R.drawable.ic_smartphone, tr("Sambung", "Continue")) { goOn(p) }
}

internal fun goOn(p: Phone) = trying {
    val u = Saver.who ?: return@trying
    val q = Saver.phones?.queue(u, p.id)
    if (q == null || q.songs.isEmpty()) { Overlay.toast(tr("Barisan itu dah tiada", "That queue is gone")); return@trying }
    PlaybackService.instance?.playShot(q)
}

/** The phones of this account. */
@Composable
fun PhonesScreen() {
    val c = M.c; var all by remember { mutableStateOf<List<Phone>?>(null) }; var wrong by remember { mutableStateOf<String?>(null) }; var again by remember { mutableStateOf(0) }
    LaunchedEffect(again) { val u = Saver.who ?: return@LaunchedEffect; try { Saver.phones?.visit(u); all = Saver.phones?.all(u); wrong = null } catch (e: CancellationException) { throw e } catch (e: Exception) { wrong = Geng.explain(e) } }
    LargeTitleScreen(tr("Telefon kau", "Your phones"), actions = {}) {
        val l = all
        if (l == null) { item { Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) { if (wrong != null) Text(wrong!!, style = M.t.subhead, color = c.text2) else Spinner(c.accent, 26.dp, 2.6.dp) } }; return@LargeTitleScreen }
        item(key = "all") {
            SGroup {
                l.forEachIndexed { i, p ->
                    val mine = p.id == Phones.id
                    val line = listOfNotNull(if (mine) tr("Telefon ini", "This phone") else tr("Dibuka ", "Opened ") + ago(p.at), p.stopped?.let { "${it.title} (${formatTime(it.pos)})" }).joinToString(" · ")
                    SRow(R.drawable.ic_smartphone, p.name.ifBlank { "?" }, line, divider = i < l.lastIndex) { phoneSheet(p, mine) { again++ } }
                }
            }
        }
        item(key = "follow") { SGroup { SToggle(R.drawable.ic_list_music, tr("Barisan ikut akaun", "The queue follows you"), Phones.follows, tr("Sambung lagu yang sama di telefon lain, pada saat kau berhenti", "Go on with the same song on another phone, where you stopped"), divider = false) } }
        item(key = "note") { Text(tr("Telefon yang masih guna Mouara 4.0 tidak muncul di sini.", "Phones that still have Mouara 4.0 do not show up here."), style = M.t.footnote, color = c.text3, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp)) }
    }
}

private fun phoneSheet(p: Phone, mine: Boolean, changed: () -> Unit) = Overlay.sheet { dismiss ->
    SheetTitle(p.name, if (mine) tr("Telefon ini", "This phone") else tr("Dibuka ", "Opened ") + ago(p.at))
    if (!mine && p.stopped != null) MenuItem(tr("Sambung di sini", "Continue here"), R.drawable.io_play, value = p.stopped.title.take(22)) { dismiss(); goOn(p) }
    if (mine) MenuItem(tr("Tukar nama", "Rename"), R.drawable.ic_pencil) { dismiss(); Overlay.prompt(tr("Nama telefon ini", "This phone's name"), Saver.phoneName(), Phones.called()) { n -> trying { Saver.who?.let { Saver.phones?.rename(it, n) }; changed() } } }
    else MenuItem(tr("Log keluar telefon itu", "Sign that phone out"), R.drawable.ic_log_out, danger = true) {
        dismiss()
        Overlay.confirm(tr("Log keluar ${p.name}?", "Sign out ${p.name}?"), tr("Ia keluar kali seterusnya Mouara dibuka di sana dengan internet. Kalau telefon itu hilang, tukar kata laluan kau juga.", "It signs out the next time Mouara is opened there with internet. If that phone is lost, change your password as well."), tr("Log keluar", "Sign out")) {
            trying { Saver.who?.let { Saver.phones?.sendAway(it, p.id) }; Haptic.thump(); changed() }
        }
    }
    Spacer(Modifier.height(6.dp))
}

// ---------------------------------------------------------------- old copies

internal fun copiesSheet() = Overlay.sheet { dismiss ->
    var all by remember { mutableStateOf<List<Copy>?>(null) }; var wrong by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { val u = Saver.who ?: return@LaunchedEffect; try { all = Saver.copies?.all(u) } catch (e: CancellationException) { throw e } catch (e: Exception) { wrong = Geng.explain(e) } }
    SheetTitle(tr("Salinan lama", "Older copies"), tr("Lagu disukai, playlist, album dan artis. Disimpan seminggu sekali, tiga yang terakhir.", "Liked songs, playlists, albums and artists. Kept once a week, the last three."))
    when {
        wrong != null -> Text(wrong!!, style = M.t.subhead, color = M.c.text2, modifier = Modifier.padding(20.dp))
        all == null -> Box(Modifier.fillMaxWidth().height(90.dp), contentAlignment = Alignment.Center) { Spinner(M.c.accent, 24.dp, 2.4.dp) }
        all!!.isEmpty() -> Text(tr("Belum ada. Yang pertama dibuat selepas simpanan seterusnya.", "None yet. The first is made after the next save."), style = M.t.subhead, color = M.c.text2, modifier = Modifier.padding(20.dp))
        else -> all!!.forEach { k -> MenuItem(whenSaved(k.at), R.drawable.ic_rotate_ccw, value = tr("${k.songs} lagu, ${k.lists} playlist", "${k.songs} songs, ${k.lists} playlists")) {
            dismiss(); trying { val u = Saver.who ?: return@trying; val d = Saver.copies?.open(u, k.slot); if (d == null) Overlay.toast(tr("Salinan ini rosak", "This copy is damaged")) else insideSheet(whenSaved(k.at), d) }
        } }
    }
    Spacer(Modifier.height(6.dp))
}

/** What is in an older copy or a backup, before anything is touched. */
internal fun insideSheet(name: String, old: LibraryData) = Overlay.sheet { dismiss ->
    val now by Library.data.collectAsState(); val c = M.c
    val gone = remember(now, old) { old.liked.count { it.id !in now.likedAt } }; val lists = remember(now, old) { old.playlists.filter { o -> now.playlists.none { it.id == o.id } } }
    SheetTitle(tr("Isi salinan $name", "What is in the copy of $name"), "${old.liked.size} " + tr("lagu disukai", "liked songs") + " · ${old.playlists.size} playlist · ${old.albums.size} album · ${old.artists.size} " + tr("artis", "artists"))
    Text(if (gone == 0 && lists.isEmpty()) tr("Semua lagu dan playlist di sini masih ada dalam pustaka kau.", "Every song and playlist in here is still in your library.")
        else tr("Yang tiada sekarang: $gone lagu disukai, ${lists.size} playlist.", "Missing now: $gone liked songs, ${lists.size} playlists."), style = M.t.callout, color = c.text, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
    old.playlists.take(12).forEach { p -> Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(p.cover, Modifier.size(40.dp), RoundedRectangle(15.dp), hdSize = 226); Spacer(Modifier.width(12.dp))
        Text(p.name, style = M.t.body, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(if (p in lists) tr("tiada sekarang", "missing now") else "${p.songs.size}", style = M.t.footnote, color = if (p in lists) c.accent else c.text2)
    } }
    if (old.playlists.size > 12) Text(tr("dan ${old.playlists.size - 12} lagi", "and ${old.playlists.size - 12} more"), style = M.t.footnote, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AccentButton(tr("Tambah yang tiada sahaja", "Add only what is missing"), R.drawable.ic_plus, { dismiss(); Library.adopt { Bring.missing(it, old) }; Haptic.thump(); Overlay.toast(tr("Dipulihkan", "Restored"), R.drawable.ic_check) }, Modifier.fillMaxWidth())
        AccentButton(tr("Ganti dengan salinan ini", "Replace with this copy"), R.drawable.ic_rotate_ccw, {
            Overlay.confirm(tr("Ganti pustaka?", "Replace your library?"), tr("Lagu dan playlist yang ditambah selepas itu akan hilang. Sejarah dan tetapan kekal. Sandaran telefon ini dibuat dahulu.", "Songs and playlists added since then are lost. History and settings stay. A backup of this phone is made first."), tr("Ganti", "Replace")) {
                dismiss(); trying { com.mouara.music.backup.Backup.backupNow(); Library.adopt { Bring.instead(it, old) }; Overlay.toast(tr("Dipulihkan", "Restored"), R.drawable.ic_check) }
            }
        }, Modifier.fillMaxWidth(), filled = false)
    }
}

// ---------------------------------------------------------------- what is kept, and where

internal fun partName(p: Choices.Part) = when (p) { Choices.Part.History -> tr("Sejarah dan statistik", "History and statistics"); Choices.Part.Searches -> tr("Carian", "Searches"); Choices.Part.Identified -> tr("Lagu dikenal pasti", "Recognised songs"); Choices.Part.Settings -> tr("Tetapan", "Settings") }

internal fun keptSheet() = Overlay.sheet { _ ->
    val off = Choices.parts(Choices.skip.now())
    SheetTitle(tr("Apa yang disimpan", "What is kept"), tr("Lagu disukai, playlist, album dan artis sentiasa disimpan. Yang dimatikan dibuang dari akaun, dan kekal dalam telefon.", "Liked songs, playlists, albums and artists are always kept. What is switched off is removed from the account and stays on the phone."))
    Choices.Part.entries.forEach { p -> val on = p !in off; MenuItem(partName(p), if (on) R.drawable.ic_check else null, value = if (on) null else tr("Dalam telefon sahaja", "On the phone only"), tint = M.c.accent) { Haptic.tick(); Choices.skip.value = (if (on) off + p else off - p).joinToString(",") { it.name } } }
    Spacer(Modifier.height(6.dp))
}

internal fun ownName(o: Choices.Own) = when (o) { Choices.Own.Look -> tr("Tema, warna, font dan gaya pemain", "Theme, colours, font and player style"); Choices.Own.Effects -> tr("Kesan dan animasi", "Effects and animation"); Choices.Own.Sound -> tr("Equalizer dan kesan bunyi", "Equalizer and sound effects"); Choices.Own.Quality -> tr("Kualiti dan muat turun", "Quality and downloads"); Choices.Own.Lyrics -> tr("Rupa lirik", "Look of the lyrics") }

internal fun ownSheet() = Overlay.sheet { _ ->
    Choices.here.now(); val own = Choices.owns()
    SheetTitle(tr("Tetapan telefon ini sahaja", "Settings of this phone only"), tr("Yang ditanda tidak ikut telefon lain, dan telefon lain tidak menukarnya.", "What is ticked does not follow other phones, and other phones do not change it."))
    Choices.Own.entries.forEach { o -> val on = o in own; MenuItem(ownName(o), if (on) R.drawable.ic_check else null, tint = M.c.accent) { Haptic.tick(); Choices.setOwn(o, !on) } }
    Spacer(Modifier.height(6.dp))
}

/** Every day while saving has been failing for more than three days. */
fun remindOverdue() {
    if (!Saver.overdue()) return
    val p = Saver.state.value.problem ?: return
    Overlay.toast(tr("Pustaka belum disimpan lebih 3 hari. ", "Your library has not been saved for over 3 days. ") + Saver.explain(p), R.drawable.ic_octagon_exclamation_point, tr("Lihat", "Look")) { Nav.playerOpen = false; Nav.push(Route.Account) }
}

// ---------------------------------------------------------------- the bin

@Composable
fun BinScreen() {
    val c = M.c; val lib by Library.data.collectAsState(); val all = remember(lib.trash) { Library.bin() }
    LargeTitleScreen(tr("Tong sampah", "Bin"), actions = {}) {
        if (all.isEmpty()) { item { EmptyState(R.drawable.ic_trash, tr("Kosong", "Empty"), tr("Playlist dan lagu yang dibuang kekal di sini ${Library.BIN_DAYS} hari.", "Deleted playlists and songs stay here for ${Library.BIN_DAYS} days.")) }; return@LargeTitleScreen }
        item(key = "note") { Text(tr("Dibuang selama-lamanya selepas ${Library.BIN_DAYS} hari. Hanya di telefon ini.", "Gone for good after ${Library.BIN_DAYS} days. Only on this phone."), style = M.t.subhead, color = c.text2, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }
        items(all, key = { "${it.at}-${it.list.id}-${it.list.songs.firstOrNull()?.id}" }) { t -> BinRow(t) }
        item(key = "clear") { SGroup { SRow(R.drawable.ic_trash, tr("Kosongkan tong sampah", "Empty the bin"), chevron = false, danger = true, divider = false) { Overlay.confirm(tr("Kosongkan tong sampah?", "Empty the bin?"), tr("${all.size} perkara hilang selama-lamanya.", "${all.size} things are gone for good."), tr("Kosongkan", "Empty")) { Library.emptyBin() } } } }
    }
}

@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.BinRow(t: Trashed) {
    val c = M.c; val s = t.list.songs.firstOrNull()
    Row(rowMotion().fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(t.list.cover, Modifier.size(48.dp), RoundedRectangle(15.dp), hdSize = 226); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(if (t.song) s?.title.orEmpty() else t.list.name, style = M.t.body, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (t.song) tr("Dari ${t.list.name}", "From ${t.list.name}") + " · " + ago(t.at) else "Playlist · ${t.list.songs.size} " + tr("lagu", "songs") + " · " + ago(t.at), style = M.t.subhead, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(tr("Pulih", "Restore"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.accent, modifier = Modifier.pressable({ Haptic.tap(); Library.unbin(t); Overlay.toast(tr("Dipulihkan", "Restored"), R.drawable.ic_check) }).padding(8.dp))
    }
}
