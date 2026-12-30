package com.mouara.music.ui.geng

import com.mouara.music.ui.glass.pane
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kyant.shapes.Capsule
import com.kyant.shapes.RoundedRectangle
import com.mouara.music.R
import com.mouara.music.core.Haptic
import com.mouara.music.core.Lang
import com.mouara.music.core.tr
import com.mouara.music.geng.Circle
import com.mouara.music.geng.Friend
import com.mouara.music.geng.GengClient
import com.mouara.music.geng.Jams
import com.mouara.music.geng.Person
import com.mouara.music.geng.Plan
import com.mouara.music.geng.Plans
import com.mouara.music.geng.Place
import com.mouara.music.geng.Report
import com.mouara.music.geng.Room
import com.mouara.music.geng.Said
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.ui.components.Actions
import com.mouara.music.ui.components.Artwork
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.theme.M
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date

/** On the gang's page: the song of the day, what is planned, and what the admins should look at. */
@Composable
internal fun Board(client: GengClient, g: String, all: List<Friend>, runs: Boolean) {
    val c = M.c; val me = client.me.orEmpty(); val ctx = LocalContext.current; val circle = remember(client) { Circle(client) }; val now = rememberNow(60_000)
    val days by remember(g) { circle.daily(g) }.collectAsState(null); val plans by remember(g) { circle.plans(g) }.collectAsState(null); val reports by remember(g, runs) { if (runs) circle.reports(g) else kotlinx.coroutines.flow.flowOf(emptyMap()) }.collectAsState(emptyMap())
    LaunchedEffect(plans) { plans?.let { Plans.remember(ctx, g, it, me) } }
    fun who(u: String) = all.firstOrNull { it.id == u }?.person?.name ?: tr("Bekas ahli", "Former member")
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (reports.isNotEmpty()) Row(Modifier.fillMaxWidth().clip(RoundedRectangle(20.dp)).background(c.danger.copy(alpha = 0.16f)).pressable({ reportsSheet(client, g, reports, all) }).padding(15.dp), verticalAlignment = Alignment.CenterVertically) { Icon(painterResource(R.drawable.ic_octagon_exclamation_point), null, tint = c.danger, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp)); Text(tr("${reports.size} mesej dilaporkan", "${reports.size} reported messages"), style = M.t.callout.copy(fontWeight = FontWeight.SemiBold), color = c.text) }
        val today = days?.get(Circle.day(now)); val turn = remember(all, now / 60_000) { Circle.turn(all, now) }
        if (days != null && all.size > 1) Row(Modifier.fillMaxWidth().pane(RoundedRectangle(24.dp)).pressable({ if (today?.song != null) PlayerConn.playRadio(today.song) else if (turn == me) chooseDaily(client, g) }, { today?.song?.let { Actions.songMenu(it) } }).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            if (today?.song != null) Artwork(today.song.thumbnail, Modifier.size(52.dp), androidx.compose.foundation.shape.CircleShape, hdSize = 226) else Sign(R.drawable.ic_sun, c.accent, 52.dp)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(tr("Lagu hari ini", "Song of the day"), style = M.t.caption, color = c.accent)
                Text(today?.song?.title ?: if (turn == me) tr("Giliran kau memilih", "Your turn to choose") else tr("Menunggu ${turn?.let(::who).orEmpty()}", "Waiting for ${turn?.let(::who).orEmpty()}"), style = M.t.headline, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (today?.song != null) today.note.ifBlank { today.song.artistText } + " · " + who(today.by) else if (turn == me) tr("Ketik untuk pilih lagu yang sedang dimainkan", "Tap to choose the song that is playing") else tr("Seorang memilih setiap hari", "One person chooses each day"), style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (days!!.size > 1) Text(tr("Lepas", "Past"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent, modifier = Modifier.pressable({ pastDays(days!!.values.mapNotNull { d -> d.song?.let { d.at to it } }.sortedByDescending { it.first }.map { it.second }) }).padding(8.dp))
        }
        plans.orEmpty().forEach { (k, p) -> PlanRow(circle, g, k, p, me, runs, ::who, now) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Small(R.drawable.ic_calendar, tr("Rancang sesi", "Plan a session")) { newPlan(ctx, circle, g) }
            val on by Jams.session.collectAsState(); if (on == null) Small(R.drawable.ic_door_open, tr("Buka bilik", "Open a room")) { Overlay.prompt(tr("Nama bilik", "Name of the room"), tr("Contoh: Malam Minggu", "For example: Saturday Night"), confirm = tr("Buka", "Open")) { Jams.gather(g, it) } }
            val lib by com.mouara.music.data.Library.data.collectAsState(); if (lib.sessions.isNotEmpty()) Small(R.drawable.ic_clock, tr("Sesi lepas", "Past sessions")) { Nav.push(Route.Sessions) }
        }
    }
}

@Composable
private fun Small(icon: Int, text: String, onClick: () -> Unit) = Row(Modifier.clip(Capsule()).background(M.c.chip).pressable(onClick).padding(horizontal = 13.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Icon(painterResource(icon), null, tint = M.c.accent, modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text(text, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = M.c.text, maxLines = 1) }

@Composable
private fun PlanRow(circle: Circle, g: String, k: String, p: Plan, me: String, runs: Boolean, who: (String) -> String, now: Long) {
    val c = M.c; val mine = p.yes[me] == true; val fmt = SimpleDateFormat("EEE d MMM, HH:mm", if (Lang.ms) java.util.Locale("ms") else java.util.Locale.ENGLISH)
    Row(Modifier.fillMaxWidth().pane(RoundedRectangle(24.dp)).pressable({ if (p.by == me || runs) Overlay.confirm(tr("Batalkan rancangan?", "Call it off?"), p.title, tr("Batalkan", "Call off")) { attempt { circle.callOff(g, k) } } }).padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
        Sign(R.drawable.ic_calendar, c.accent, 46.dp); Spacer(Modifier.width(13.dp))
        Column(Modifier.weight(1f)) { Text(p.title, style = M.t.headline, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (p.time < now) tr("Sudah bermula", "Has begun") else fmt.format(Date(p.time)), style = M.t.footnote, color = c.accent); Text(p.yes.keys.joinToString(", ") { who(it) }.ifEmpty { "—" }, style = M.t.footnote, color = c.text2, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        Text(if (mine) tr("Datang ✓", "Coming ✓") else tr("Aku datang", "I'm in"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = if (mine) c.onAccent else c.accent, modifier = Modifier.clip(Capsule()).background(if (mine) c.accent else c.chip).pressable({ Haptic.tap(); attempt { circle.coming(g, k, !mine) } }).padding(horizontal = 13.dp, vertical = 8.dp))
    }
}

private fun newPlan(ctx: android.content.Context, circle: Circle, g: String) = Overlay.prompt(tr("Rancang sesi", "Plan a session"), tr("Contoh: Album baharu bersama", "For example: The new album together"), confirm = tr("Pilih masa", "Pick a time")) { title ->
    val n = Calendar.getInstance()
    DatePickerDialog(ctx, { _, y, m, d -> TimePickerDialog(ctx, { _, h, min ->
        val t = Calendar.getInstance().apply { set(y, m, d, h, min, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis
        if (t < System.currentTimeMillis()) Overlay.toast(tr("Masa itu dah lepas", "That time has passed")) else attempt(tr("Dirancang. Kau diingatkan 10 minit awal.", "Planned. You are reminded 10 minutes before.")) { circle.plan(g, title, t) }
    }, 21, 0, android.text.format.DateFormat.is24HourFormat(ctx)).show() }, n.get(Calendar.YEAR), n.get(Calendar.MONTH), n.get(Calendar.DAY_OF_MONTH)).show()
}

private fun chooseDaily(client: GengClient, g: String) {
    val s = NowPlaying.song.value
    if (s == null || s.isLocal) { Overlay.toast(tr("Mainkan lagu yang kau nak pilih dahulu", "Play the song you want to choose first"), R.drawable.io_musical_note); return }
    Overlay.prompt(tr("Lagu hari ini: ${s.title}", "Song of the day: ${s.title}"), tr("Kenapa lagu ini?", "Why this song?"), "♪", tr("Pilih", "Choose")) { n -> attempt(tr("Dipilih untuk geng", "Chosen for the gang")) { Circle(client).choose(g, s, n.removePrefix("♪")) } }
}

private fun pastDays(l: List<com.mouara.music.yt.Song>) = Overlay.sheet { dismiss ->
    SheetTitle(tr("Lagu harian lepas", "Past songs of the day")); MenuItem(tr("Main semua", "Play all"), R.drawable.io_play) { dismiss(); PlayerConn.play(l, 0, from = tr("Lagu hari ini", "Song of the day")) }
    l.forEachIndexed { i, s -> MenuItem(s.title, null, value = s.artistText.take(20)) { dismiss(); PlayerConn.play(l, i, from = tr("Lagu hari ini", "Song of the day")) } }
}

private fun reportsSheet(client: GengClient, g: String, all: Map<String, Report>, who: List<Friend>) = Overlay.sheet { dismiss ->
    val circle = Circle(client); fun name(u: String) = who.firstOrNull { it.id == u }?.person?.name ?: "?"
    SheetTitle(tr("Mesej dilaporkan", "Reported messages"))
    all.forEach { (k, r) -> Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp)) {
        Text(tr("${name(r.of)}, dilaporkan oleh ${name(r.by)}", "${name(r.of)}, reported by ${name(r.by)}"), style = M.t.caption, color = M.c.text2); Text(r.text.ifBlank { tr("(gambar, suara atau lagu)", "(picture, voice or song)") }, style = M.t.callout, color = M.c.text)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(tr("Padam mesej", "Delete the message"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = M.c.danger, modifier = Modifier.pressable({ dismiss(); attempt(tr("Dipadam", "Deleted")) { val room = Room(client, Place(g, r.channel)); room.one(r.key)?.let { room.delete(Said(r.key, it)) }; circle.settle(g, k) } }).padding(vertical = 6.dp))
            Text(tr("Biarkan", "Leave it"), style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = M.c.accent, modifier = Modifier.pressable({ dismiss(); attempt { circle.settle(g, k) } }).padding(vertical = 6.dp))
        }
    } }
}

/** What friends are up to, by person. */
@Composable
internal fun statuses(client: GengClient, g: String): Map<String, com.mouara.music.geng.Status> = remember(client, g) { Circle(client).status(g) }.collectAsState(emptyMap()).value

internal fun statusSheet(client: GengClient) = Overlay.prompt(tr("Status 24 jam", "Status for 24 hours"), tr("Tengah buat apa?", "What are you up to?"), confirm = tr("Kongsi", "Share")) { t -> attempt(tr("Dikongsi dengan geng", "Shared with your gangs")) { Circle(client).tellStatus(t, NowPlaying.song.value?.takeIf { NowPlaying.playing.value }) } }
