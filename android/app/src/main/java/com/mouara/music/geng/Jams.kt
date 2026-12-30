package com.mouara.music.geng

import androidx.media3.common.Player
import com.mouara.music.R
import com.mouara.music.core.Fx
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.playback.Loop
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.VideoMode
import com.mouara.music.playback.toMediaItem
import com.mouara.music.playback.toSong
import com.mouara.music.ui.components.Overlay
import com.mouara.music.yt.Song
import com.mouara.music.yt.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs

/** Somebody at the door. */
data class Ask(val gang: String, val who: String)

/**
 * Listening along, for the app: tells the gang what plays here, opens a session when the first friend comes in, and joins
 * those of others. Lives as long as the player service. Main thread only.
 */
object Jams {
    private val _session = MutableStateFlow<JamSession?>(null)
    val session: StateFlow<JamSession?> get() = _session
    val on: Boolean get() = _session.value != null

    /** Friends who would like to come in. */
    val asks = MutableStateFlow<List<Ask>>(emptyList())
    /** Whose answer (or player) is being waited for. */
    val joining = MutableStateFlow<String?>(null)

    /** How late the sound of this phone's speaker is, in ms (a Bluetooth speaker). */
    val lag = com.mouara.music.core.int("jam_lag", 0)
    val prefs: List<com.mouara.music.core.Pref<*>> get() = listOf(lag)

    private class Own(val songs: List<Song>, val index: Int, val pos: Long, val name: String, val playing: Boolean)

    private var service: PlaybackService? = null
    private var scope: CoroutineScope? = null
    private var deck: ExoDeck? = null
    /** What played here before going to a friend. */
    private var own: Own? = null
    private var going: Job? = null
    private var watching: Job? = null
    /** Something about the place in the song changed other than by playing on. */
    private val moved = MutableStateFlow(0)

    internal fun preview(s: JamSession?) { _session.value = s }

    fun attach(s: PlaybackService) {
        val client = Geng.client ?: return
        val sc = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        service = s; scope = sc
        s.player.addListener(ears)
        sc.launch {
            merge(NowPlaying.song.map { }, NowPlaying.playing.map { }, moved.map { }, _session.map { }, GengPrefs.door.flow.map { }, GengPrefs.shows.flow.map { }, Fx.privateSession.flow.map { })
                .debounce(350).collect { runCatching { tell(client) } }
        }
        sc.launch {
            client.gangs.map { it.orEmpty().keys }.distinctUntilChanged().collectLatest { all ->
                asks.value = emptyList()
                val me = client.me
                if (me != null) coroutineScope {
                    all.forEach { g ->
                        launch { client.cloud.watch("${At.jam(g, me)}/people").orNull().collect { p -> guests(client, g, (p as? JsonObject)?.keys.orEmpty() - me) } }
                        launch {
                            client.cloud.watch(At.asks(g, me)).orNull().collect { a ->
                                val new = (a as? JsonObject)?.filterValues { (it as? JsonPrimitive)?.content != YES }?.keys.orEmpty().map { Ask(g, it) }
                                asks.value = asks.value.filter { it.gang != g } + new
                            }
                        }
                    }
                }
            }
        }
    }

    fun detach() {
        val s = _session.value
        // The service is on its way out: say goodbye from a scope that outlives it.
        if (s != null) com.mouara.music.App.scope.launch { runCatching { withTimeoutOrNull(4000) { s.leave() } } }
        close()
        service?.player?.removeListener(ears)
        Geng.client?.let { c -> com.mouara.music.App.scope.launch { runCatching { withTimeoutOrNull(4000) { c.tell(null, 0, false, GengPrefs.door.value) } } } }
        scope?.cancel(); scope = null; service = null; own = null; told = null
        joining.value = null; asks.value = emptyList()
    }

    private val ears = object : Player.Listener {
        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) { if (reason == Player.DISCONTINUITY_REASON_SEEK) moved.value++ }
        override fun onPlayWhenReadyChanged(on: Boolean, reason: Int) { moved.value++ }
    }

    // ---------------------------------------------------------------- what the gang sees

    private data class Told(val song: String?, val playing: Boolean, val door: String, val with: String, val pos: Long, val at: Long)
    private var told: Told? = null

    private suspend fun tell(c: GengClient) {
        val p = service?.player ?: return
        val hidden = !GengPrefs.shows.value || Fx.privateSession.value
        val s = if (hidden) null else NowPlaying.song.value
        val j0 = _session.value
        // A room that waits can be joined although nothing sounds yet.
        val playing = s != null && (p.playWhenReady || j0 != null && j0.mine && (j0.extra.set.value.wait || j0.now.value?.playing == true)) && p.playbackState != Player.STATE_IDLE && p.playbackState != Player.STATE_ENDED
        val j = _session.value; val pos = p.currentPosition; val now = c.cloud.now()
        val new = Told(s?.id, playing, GengPrefs.door.value, if (j == null || j.mine) "" else j.host, pos, now)
        val old = told
        // What everybody can work out for themselves is not written again.
        if (old != null && old.copy(pos = 0, at = 0) == new.copy(pos = 0, at = 0) && abs((if (playing) old.pos + now - old.at else old.pos) - pos) < 2500) return
        told = new
        c.tell(s, pos, playing, new.door, new.with)
    }

    // ---------------------------------------------------------------- friends who come to me

    private var alone: Job? = null

    private suspend fun guests(c: GengClient, g: String, who: Set<String>) {
        val s = _session.value
        when {
            s == null && who.isNotEmpty() -> host(c, g, who.first())
            s != null && s.mine && s.gang == g -> {
                alone?.cancel()
                // Everybody has left: after a while this is an ordinary player again.
                // (Closing cancels this very wait, so it lets go of it first; the goodbye must still be sent.)
                if (who.isNotEmpty()) waiting = false
                if (who.isEmpty() && !waiting) alone = scope?.launch { delay(20_000); if (_session.value === s) { alone = null; close(); runCatching { s.leave() } } }
            }
        }
    }

    private suspend fun host(c: GengClient, g: String, first: String) {
        val sv = service ?: return
        val p = sv.player
        val songs = (0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).toSong() }
        val i = p.currentMediaItemIndex
        if (songs.getOrNull(i)?.isLocal != false || songs.size != p.mediaItemCount) return
        val s = begin(c, g, c.me ?: return)
        try {
            s.open(songs, i, p.currentPosition, p.playWhenReady, GengPrefs.free.value)
            val name = name(c, g, first)
            Overlay.toast(tr("$name join lagu kau", "$name is listening along"), R.drawable.ic_users)
        } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { close() }
    }

    fun answer(a: Ask, yes: Boolean) {
        val c = Geng.client ?: return; val me = c.me ?: return
        asks.value = asks.value - a
        run { c.cloud.put(mapOf(At.jamAsk(a.gang, me, a.who) to if (yes) JsonPrimitive(YES) else null)) }
    }

    // ---------------------------------------------------------------- going to a friend

    fun join(gang: String, friend: Friend) {
        val c = Geng.client ?: return; val me = c.me ?: return
        // Whoever is listening along with somebody leads to that somebody.
        val host = friend.live.with.ifBlank { friend.id }
        if (host == me || _session.value?.host == host) return
        if (service == null) { Overlay.toast(tr("Pemain belum sedia. Cuba lagi.", "The player is not ready. Try again.")); return }
        going?.cancel()
        going = scope?.launch {
            joining.value = host
            try { go(c, gang, host) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { back(); Overlay.toast(Geng.explain(e), R.drawable.ic_octagon_exclamation_point) } finally { joining.value = null }
        }
    }

    fun giveUp() { going?.cancel(); joining.value = null }

    private suspend fun go(c: GengClient, g: String, host: String) {
        val me = c.me ?: return
        val live = c.cloud.get(At.live(g, host)).read<Live>()
        val name = name(c, g, host)
        // A session that is full says so before anybody goes in.
        val most = c.cloud.get("${At.jam(g, host)}/set").read<JamSet>()?.most ?: 0
        if (most > 0 && ((c.cloud.get("${At.jam(g, host)}/people") as? JsonObject)?.keys.orEmpty() - me).size >= most) { Overlay.toast(tr("Sesi $name dah penuh ($most orang)", "$name's session is full ($most people)"), R.drawable.ic_users); return }
        if (live?.listening != true) { Overlay.toast(tr("$name dah berhenti dengar", "$name has stopped listening")); return }
        if (live.door == Door.SHUT) { Overlay.toast(tr("$name nak dengar sendiri sekarang", "$name wants to listen alone right now")); return }
        if (live.door == Door.ASK) {
            val at = At.jamAsk(g, host, me)
            c.cloud.whenGone(mapOf(at to null))
            c.cloud.put(mapOf(at to JsonPrimitive("?")))
            Overlay.toast(tr("Menunggu $name benarkan…", "Waiting for $name to let you in…"), R.drawable.ic_hourglass)
            var asked = false; var said: Boolean? = null
            try {
                withTimeoutOrNull(60_000) { c.cloud.watch(at).orNull().first { a -> val t = (a as? JsonPrimitive)?.content; if (t != null) asked = true; if (t == YES) said = true else if (t == null && asked) said = false; said != null } }
            } finally { if (said != true) com.mouara.music.App.scope.launch { runCatching { c.cloud.put(mapOf(at to null)) } } }
            if (said != true) { Overlay.toast(if (said == false) tr("$name tak benarkan kali ini", "$name said not this time") else tr("$name tak menjawab", "$name did not answer")); return }
        }
        // The answer has to stand for as long as the visit lasts, also when the line is lost for a moment.
        if (live.door == Door.ASK) c.cloud.forgetWhenGone(listOf(At.jamAsk(g, host, me)))
        leaveNow(restore = false)
        val p = service?.player ?: return
        if (own == null) own = Own((0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).toSong() }, p.currentMediaItemIndex, p.currentPosition, NowPlaying.queueName.value, p.playWhenReady)
        val s = begin(c, g, host)
        s.enter()
        if (withTimeoutOrNull(12_000) { s.now.first { it != null } } == null) {
            close(); runCatching { s.leave() }; back()
            Overlay.toast(tr("Tak dapat sambung dengan $name", "Could not connect to $name"), R.drawable.ic_octagon_exclamation_point)
            return
        }
        NowPlaying.queueName.value = tr("Bersama $name", "With $name")
        Overlay.toast(tr("Kau dengar bersama $name", "You are listening with $name"), R.drawable.ic_users)
    }

    private fun begin(c: GengClient, g: String, host: String): JamSession {
        val sv = service!!; val sc = scope!!
        // Things that belong to one phone alone would pull it out of step.
        if (VideoMode.wanted.value) VideoMode.set(false)
        Loop.clear()
        val d = ExoDeck(sv.player); deck = d
        val s = JamSession(c, g, host, d, sc, ::more); s.lag = lag.value.toLong(); begun = System.currentTimeMillis()
        d.onEnded = s::onEnded; d.onHushed = s::hold
        _session.value = s
        sv.together(true)
        watching?.cancel()
        watching = sc.launch {
            launch { lag.flow.collect { s.lag = it.toLong() } }
            launch { s.extra.refused.collect { r -> Overlay.toast(if (r == Refusal.Played) tr("Lagu itu dah dimainkan dalam sesi ini", "That song was already played in this session") else tr("Had ${s.extra.set.value.each} lagu seorang. Tunggu lagu kau dimainkan.", "${s.extra.set.value.each} songs each. Wait until yours have played."), R.drawable.ic_hourglass) } }
            launch {
                var was: Set<String>? = null
                s.people.collect { p ->
                    val now = p.toSet() - s.me; val old = was; was = now
                    if (old == null || s.extra.set.value.quiet) return@collect
                    // The first guest is told about by whoever opens the session.
                    (now - old).firstOrNull()?.takeIf { old.isNotEmpty() || !s.mine }?.let { Overlay.toast(tr("${name(c, g, it)} masuk", "${name(c, g, it)} came in"), R.drawable.ic_user_plus) }
                    (old - now).firstOrNull()?.takeIf { it != host }?.let { Overlay.toast(tr("${name(c, g, it)} keluar", "${name(c, g, it)} left"), R.drawable.ic_user_minus) }
                }
            }
            launch {
                s.over.first { it }
                val name = name(c, g, host)
                close(); own = null
                NowPlaying.queueName.value = ""
                Overlay.toast(tr("$name tamatkan sesi. Lagu terus main di sini.", "$name ended the session. The music goes on here."), R.drawable.ic_users)
            }
            if (!s.mine) launch {
                var in_ = false
                s.people.collectLatest { p -> if (s.me in p) in_ = true else if (in_ && c.cloud.online.value) { delay(3000); if (c.cloud.online.value) { leave(); Overlay.toast(tr("Kau dah dikeluarkan dari sesi ini", "You were taken out of this session")) } } }
            }
        }
        return s
    }

    /** Leaves, and goes on with what played here before. */
    fun leave() { run { leaveNow(restore = true) } }

    private suspend fun leaveNow(restore: Boolean) {
        val s = _session.value ?: return
        val guest = !s.mine
        close()
        if (guest && restore) back()
        runCatching { s.leave() }
    }

    /** This phone's player is its own again. */
    private fun close() {
        val s = _session.value ?: return
        _session.value = null
        keep(s)
        s.stop(); deck?.release(); deck = null; alone?.cancel()
        // The one who watches may be the one who calls this.
        val w = watching; watching = null; scope?.launch { w?.cancel() }
        service?.together(false)
    }

    private var begun = 0L
    /** For the history: only what was really a session. */
    private fun keep(s: JamSession) {
        val others = s.extra.met - s.me; val songs = s.extra.heard.values.map { it.song }.distinctBy { it.id }
        if (others.isEmpty() || songs.isEmpty()) return
        val c = Geng.client ?: return; val at = begun; val name = s.extra.set.value.name
        com.mouara.music.App.scope.launch {
            val people = runCatching { withTimeoutOrNull(4000) { others.map { name(c, s.gang, it) } } }.getOrNull() ?: List(others.size) { tr("Kawan", "Your friend") }
            Library.keepSession(JamLog(at, System.currentTimeMillis(), name.ifBlank { tr("Bersama ", "With ") + people.take(3).joinToString(", ") }, people, songs))
        }
    }

    /** Opens a session before anybody has come: the song waits until the host lets it begin. */
    fun gather(g: String, name: String) {
        val c = Geng.client ?: return; val sv = service ?: return; val p = sv.player
        if (on) return
        val songs = (0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).toSong() }; val i = p.currentMediaItemIndex
        if (songs.getOrNull(i)?.isLocal != false) { Overlay.toast(tr("Mainkan satu lagu dahulu", "Play a song first"), R.drawable.io_musical_note); return }
        run {
            val s = begin(c, g, c.me ?: return@run); waiting = true
            try { p.pause(); s.open(songs, i, 0, false, GengPrefs.free.value); s.extra.change { it.copy(name = name.trim().take(40), wait = true) }; tell(c); Overlay.toast(tr("Bilik dibuka. Kawan boleh masuk sekarang.", "The room is open. Your friends can come in now."), R.drawable.ic_door_open) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { close(); Overlay.toast(Geng.explain(e)) }
        }
    }
    /** Nobody is here yet, and that is meant so. */
    private var waiting = false

    private fun back() {
        val o = own ?: return; own = null
        val p = service?.player ?: return
        NowPlaying.queueName.value = o.name
        if (o.songs.isEmpty()) { p.stop(); p.clearMediaItems(); return }
        p.setMediaItems(o.songs.map { it.toMediaItem() }, o.index.coerceIn(0, o.songs.size - 1), o.pos)
        p.playWhenReady = o.playing
        p.prepare()
    }

    /** A song that cannot be played on this phone: the host skips it for all, a guest waits for the next one. */
    fun broken() { val s = _session.value ?: return; if (s.mine) s.next() else s.hold() }

    private suspend fun more(last: Song, have: Set<String>): List<Song> {
        val s = _session.value; val c = Geng.client
        if (s != null && c != null && s.extra.set.value.mix) {
            val here = s.people.value.toSet(); val all = c.cloud.get("taste/${s.gang}").children<Taste>().filterKeys { it in here }.values.map { t -> t.songs.filter { it.id !in have && !Library.isBlocked(it) }.shuffled() }
            val round = blend(all, 9); if (round.size >= 3) return round
        }
        return radio(last, have)
    }

    /** One of each in turn, nothing twice. */
    internal fun blend(all: List<List<Song>>, most: Int): List<Song> = (0 until (all.maxOfOrNull { it.size } ?: 0)).flatMap { i -> all.mapNotNull { it.getOrNull(i) } }.distinctBy { it.id }.take(most)

    /** Songs people in this session know, for the quiz. */
    suspend fun known(s: JamSession): List<Song> {
        val c = Geng.client ?: return emptyList(); val here = s.people.value.toSet()
        return blend(c.cloud.get("taste/${s.gang}").children<Taste>().filterKeys { it in here }.values.map { it.songs.shuffled() } + listOf(Library.data.value.liked.filterNot { it.isLocal }.shuffled().take(40)), 80)
    }

    private suspend fun radio(last: Song, have: Set<String>): List<Song> =
        if (!Prefs.autoRadio.value) emptyList() else runCatching { YouTube.radio(last.id).songs }.getOrNull().orEmpty()
            .filterNot { it.id in have || Library.isBlocked(it) || (Prefs.hideExplicit.value && it.explicit) || (Prefs.hideVideos.value && it.isVideo) }

    private suspend fun name(c: GengClient, g: String, u: String) = c.cloud.get(At.person(g, u)).read<Person>()?.name?.ifBlank { null } ?: tr("Kawan", "Your friend")
    private fun run(block: suspend () -> Unit) { scope?.launch { try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { Overlay.toast(Geng.explain(e)) } } }

    private const val YES = "yes"
}
