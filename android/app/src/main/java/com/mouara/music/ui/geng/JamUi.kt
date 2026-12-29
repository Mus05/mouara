package com.mouara.music.ui.geng

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.shapes.Capsule
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Haptic
import com.mouara.music.core.tr
import com.mouara.music.geng.Friend
import com.mouara.music.geng.Geng
import com.mouara.music.geng.GengPrefs
import com.mouara.music.geng.JamSession
import com.mouara.music.geng.Jams
import com.mouara.music.geng.Person
import com.mouara.music.ui.components.MenuDivider
import com.mouara.music.ui.components.MenuItem
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.SheetTitle
import com.mouara.music.ui.components.pressable
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.theme.M
import kotlin.math.PI
import kotlin.math.sin

@Composable
private fun friendsOf(s: JamSession): Map<String, Friend> { val c = Geng.client ?: return emptyMap(); return remember(s) { c.friends(s.gang) }.collectAsState(emptyList()).value.associateBy { it.id } }

/** Who put the song at this place of the shared queue there. */
@Composable
fun addedBy(s: JamSession, i: Int): String? { val q by s.queue.collectAsState(); val u = q.getOrNull(i)?.slot?.by ?: return null; return friendsOf(s)[u]?.person?.name }

/** In the player: who is listening along, and a cheer for them. Not there at all when alone. */
@Composable
fun JamStrip(fg: Color) {
    val session by Jams.session.collectAsState(); val s = session ?: return
    val people by s.people.collectAsState(); val votes by s.votes.collectAsState(); val held by s.held.collectAsState(); val who = friendsOf(s)
    val others = people.filter { it != s.me }
    val names = others.map { who[it]?.person?.name ?: "…" }
    Row(Modifier.fillMaxWidth().clip(Capsule()).background(fg.copy(alpha = 0.13f)).pressable({ jamSheet(s) }).padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatars(others.map { who[it]?.person ?: Person("?") }, 28.dp, Color.Transparent, most = 3); Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(when { others.isEmpty() -> tr("Menunggu kawan…", "Waiting for friends…"); names.size <= 2 -> tr("Bersama ", "With ") + names.joinToString(tr(" dan ", " and ")); else -> tr("Bersama ${names[0]} dan ${names.size - 1} lagi", "With ${names[0]} and ${names.size - 1} more") }, style = M.t.footnote.copy(fontWeight = FontWeight.SemiBold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val more = when { held -> tr("Dijeda di telefon ini sahaja", "Paused on this phone only"); votes.isNotEmpty() -> tr("Undi langkau ${votes.size}/${people.size / 2 + 1}", "Votes to skip ${votes.size}/${people.size / 2 + 1}"); else -> null }
            AnimatedVisibility(more != null, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) { Text(more.orEmpty(), style = M.t.caption2, color = fg.copy(alpha = 0.7f)) }
        }
        listOf("❤️", "🔥", "😂").forEach { e -> Box(Modifier.size(34.dp).clip(CircleShape).pressable({ Haptic.tap(); s.cheer(e) }), contentAlignment = Alignment.Center) { Text(e, fontSize = 17.sp) } }
    }
}

internal fun jamSheet(s: JamSession) = Overlay.sheet { dismiss ->
    val c = M.c; val people by s.people.collectAsState(); val who = friendsOf(s); val free by s.free.collectAsState(); val held by s.held.collectAsState()
    val host = who[s.host]?.person?.name ?: "…"
    SheetTitle(tr("Dengar bersama", "Listening together"), if (s.mine) tr("Lagu kau, ${people.size} orang mendengar", "Your music, ${people.size} listening") else tr("Lagu $host, ${people.size} orang mendengar", "$host's music, ${people.size} listening"))
    people.forEach { u -> val f = who[u]
        Line({ Avatar(f?.person ?: Person("?"), 40.dp) }, (f?.person?.name ?: "…") + if (u == s.me) tr(" (kau)", " (you)") else "", if (u == s.host) tr("Tuan lagu", "Host") else null, onClick = {
            if (s.mine && u != s.me) Overlay.confirm(tr("Keluarkan dari sesi?", "Take out of the session?"), f?.person?.name.orEmpty(), tr("Keluarkan", "Take out")) { s.sendAway(u) }
        })
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf("❤️", "🔥", "😂", "🎶", "💃", "🤘").forEach { e -> Box(Modifier.size(48.dp).clip(CircleShape).background(c.chip).pressable({ Haptic.tap(); s.cheer(e) }), contentAlignment = Alignment.Center) { Text(e, fontSize = 22.sp) } }
    }
    MenuDivider()
    if (s.mine) MenuItem(tr("Tetamu boleh tukar lagu", "Guests may change the song"), if (free) R.drawable.ic_check else null, tint = c.accent) { s.setFree(!free); GengPrefs.free.value = !free; Haptic.tick() }
    else MenuItem(if (free) tr("Semua boleh tukar lagu", "Everybody may change the song") else tr("Kau boleh tambah lagu dan undi langkau", "You can add songs and vote to skip"), R.drawable.ic_info) { }
    if (held) MenuItem(tr("Sambung semula dengan mereka", "Go on with them"), R.drawable.ic_play) { s.play(); dismiss() }
    MenuItem(tr("Barisan bersama", "Shared queue"), R.drawable.ic_list_music) { dismiss(); Nav.playerOpen = true; Nav.lyricsOpen = false; Nav.queueOpen = true }
    MenuItem(if (s.mine) tr("Tamatkan sesi", "End the session") else tr("Keluar", "Leave"), R.drawable.ic_log_out, danger = true) { dismiss(); Jams.leave() }
    Spacer(Modifier.height(6.dp))
}

private class Flying(val id: Int, val what: String, val name: String, val x: Float, val sway: Float)

/** Cheers rise over the player, each on its own way. */
@Composable
fun CheerRain(modifier: Modifier = Modifier) {
    val session by Jams.session.collectAsState(); val s = session ?: return
    val who by rememberUpdatedState(friendsOf(s)); val up = remember(s) { mutableStateListOf<Flying>() }; var n by remember { mutableIntStateOf(0) }
    LaunchedEffect(s) { s.cheers.collect { c -> if (up.size < 14) up += Flying(++n, c.what.take(8), if (c.by == s.me) "" else who[c.by]?.person?.name.orEmpty(), (12..80).random() / 100f, (-10..10).random() / 10f); if (c.by != s.me) Haptic.tick() } }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = constraints.maxWidth; val h = constraints.maxHeight
        up.forEach { f -> key(f.id) {
            val a = remember { Animatable(0f) }; LaunchedEffect(Unit) { a.animateTo(1f, tween(if (Fx.moves) 2900 else 1400, easing = LinearEasing)); up.remove(f) }
            Column(Modifier.graphicsLayer {
                val t = a.value; val ease = 1f - (1f - t) * (1f - t)
                translationX = w * f.x + sin(t * 2.4f * PI.toFloat() + f.sway * 3f) * 22.dp.toPx() * f.sway; translationY = h * (0.80f - (if (Fx.moves) 0.62f else 0.1f) * ease)
                val k = (t * 7f).coerceAtMost(1f) * (1f + 0.25f * sin(t * 9f)); scaleX = k; scaleY = k; alpha = ((1f - t) * 3.2f).coerceIn(0f, 1f); rotationZ = f.sway * 14f * sin(t * 6f)
            }, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(f.what, fontSize = 40.sp)
                if (f.name.isNotEmpty()) Text(f.name, style = M.t.caption2.copy(fontWeight = FontWeight.Bold), color = Color.White, modifier = Modifier.clip(Capsule()).background(Color.Black.copy(alpha = 0.42f)).padding(horizontal = 8.dp, vertical = 2.dp))
            }
        } }
    }
}
