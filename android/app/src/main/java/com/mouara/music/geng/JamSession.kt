package com.mouara.music.geng

import com.mouara.music.yt.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.math.abs

/** What everybody in a session hears. [pos] was true at [stamp] on the server's clock; from there each phone works out the rest. */
@Serializable
data class JamNow(val entry: String = "", val pos: Long = 0, val stamp: Long = 0, val playing: Boolean = false, val by: String = "") {
    fun at(time: Long): Long = if (playing) pos + (time - stamp).coerceAtLeast(0) else pos
}

/** A song in the shared queue. Lower [rank] comes first; a song put between two others gets a rank between theirs. */
@Serializable
data class Slot(val song: Song, val by: String = "", val rank: Double = 0.0, /** A few words with it. */ val note: String = "")

data class Queued(val key: String, val slot: Slot) { val song: Song get() = slot.song }

@Serializable
data class Cheer(val by: String = "", val what: String = "", val at: Long = 0)

/** This phone's player, as far as a session needs it. Used on one thread only. */
interface Deck {
    /** Key of the queue entry that is loaded now. */
    val key: String?
    /** Key of the one it will go on to by itself. */
    val nextKey: String?
    val position: Long
    /** 0 while not known. */
    val duration: Long
    /** Sound is coming, or could be: not loading. */
    val ready: Boolean

    /** The song that sounds already is from now on this entry of the queue. */
    fun adopt(first: Queued)
    /** Makes the player's list this one. The song that sounds goes on undisturbed when it is still the current one. */
    fun arrange(list: List<Queued>, at: Int, pos: Long)
    fun seek(pos: Long)
    fun play()
    fun pause()
    /** 1 = as recorded. The pitch stays the same. */
    fun tempo(speed: Float)
}

/**
 * Listening together. There is no leader the others depend on: what plays is one small value in the database, everybody
 * follows it, and whoever acts changes it. Two people who act at once (or two phones reaching the end of a song at once)
 * are told apart by the database: a change only counts when the song it was meant for is still the current one.
 */
class JamSession(
    private val client: GengClient,
    val gang: String,
    /** Whose session it is. */
    val host: String,
    private val deck: Deck,
    parent: CoroutineScope,
    /** Finds songs that go on from the last one, when the queue runs out. */
    private val more: suspend (last: Song, have: Set<String>) -> List<Song> = { _, _ -> emptyList() },
) {
    private val cloud = client.cloud
    private val scope = parent + SupervisorJob(parent.coroutineContext.job)
    val me: String = client.me ?: throw CloudError(CloudError.Kind.Setup)
    val mine: Boolean get() = me == host
    private val base = At.jam(gang, host)

    private val _now = MutableStateFlow<JamNow?>(null)
    private val _queue = MutableStateFlow<List<Queued>>(emptyList())
    private val _people = MutableStateFlow<List<String>>(emptyList())
    private val _free = MutableStateFlow(true)
    private val _votes = MutableStateFlow<Set<String>>(emptySet())
    private val _held = MutableStateFlow(false)
    private val _over = MutableStateFlow(false)
    private val _cheers = MutableSharedFlow<Cheer>(extraBufferCapacity = 16)

    val now: StateFlow<JamNow?> get() = _now
    val queue: StateFlow<List<Queued>> get() = _queue
    /** Everybody listening, the host included, in the order they came. */
    val people: StateFlow<List<String>> get() = _people
    /** Whether guests may choose, pause and skip. Adding songs is always allowed. */
    val free: StateFlow<Boolean> get() = _free
    /** Who wants the current song skipped. */
    val votes: StateFlow<Set<String>> get() = _votes
    /** Silent on this phone only; the others play on. */
    val held: StateFlow<Boolean> get() = _held
    /** The host ended it. The songs stay in the player. */
    val over: StateFlow<Boolean> get() = _over
    val cheers: SharedFlow<Cheer> get() = _cheers

    /** What 4.1 added: turns, votes, talk, the quiz. */
    val extra = JamExtras(this, cloud, base, me, mine)
    val mayControl: Boolean get() = mine || (if (extra.set.value.turn > 0) extra.turn.value.dj == me else _free.value)
    /** A party: only the host's phone sounds, the others are its remote controls. */
    private val mute: Boolean get() = !mine && extra.set.value.party
    private val still: Boolean get() = _held.value || mute
    /** How much later this phone's sound comes out (a Bluetooth speaker), in ms: it plays that much ahead. */
    var lag = 0L
        set(v) { field = v; tries = 0; eager = true }
    private fun JamNow.here(time: Long) = at(time).let { if (playing) it + lag else it }.coerceAtLeast(0)
    val current: Queued? get() = _now.value?.entry?.let { k -> _queue.value.firstOrNull { it.key == k } }
    /** How far this phone is off, in ms, when last looked at. */
    @Volatile var off = 0L; private set

    // ---------------------------------------------------------------- coming and going

    /** The host opens the session with what is playing right now. */
    suspend fun open(songs: List<Song>, index: Int, pos: Long, playing: Boolean, free: Boolean) {
        val from = songs.drop(index).mapNotNull { it.shareable() }.take(LONGEST)
        require(from.isNotEmpty())
        val keys = from.map { cloud.newKey() }
        cloud.whenGone(mapOf(At.jamPerson(gang, host, me) to null))
        deck.adopt(Queued(keys[0], Slot(from[0], me)))
        cloud.put(
            mapOf(
                "$base/queue" to JsonObject(from.mapIndexed { i, s -> keys[i] to Slot(s, me, i * STEP).tree() }.toMap()),
                "$base/now" to JamNow(keys[0], pos, cloud.now(), playing, me).tree(),
                "$base/free" to JsonPrimitive(free),
                "$base/votes" to null, "$base/cheers" to null,
                *JamExtras.fresh.map { "$base/$it" to null }.toTypedArray(),
                At.jamPerson(gang, host, me) to Cloud.NOW,
            ),
        )
        follow()
    }

    /** A guest comes in. The host's phone opens the session when it sees the first one. */
    suspend fun enter() {
        cloud.whenGone(mapOf(At.jamPerson(gang, host, me) to null))
        cloud.put(mapOf(At.jamPerson(gang, host, me) to Cloud.NOW))
        follow()
    }

    /** Leaves; the host takes the whole session along. The player keeps what it has. */
    suspend fun leave() {
        stop()
        cloud.forgetWhenGone(listOf(At.jamPerson(gang, host, me)))
        cloud.put(if (mine) mapOf(base to null) else mapOf(At.jamPerson(gang, host, me) to null, At.jamAsk(gang, host, me) to null))
    }

    /** Stops following without telling anybody. */
    fun stop() { scope.cancel(); deck.tempo(1f) }

    private var started = false
    private fun follow() {
        if (started) return
        started = true
        // The order matters: the queue is known before the song in it is looked for.
        scope.launch { cloud.watch("$base/queue").orNull().map { q -> q.children<Slot>().map { Queued(it.key, it.value) }.sortedWith(compareBy({ it.slot.rank }, { it.key })) }.collect { _queue.value = it; apply() } }
        scope.launch {
            var seen = false
            cloud.watch("$base/now").orNull().collect { e ->
                val n = e.read<JamNow>()
                if (n == null) { if (seen && !_over.value) { _over.value = true; deck.tempo(1f) } } else { seen = true; _over.value = false; val other = _now.value?.entry != n.entry; _now.value = n; awaiting = null; countVotes(); apply(); if (other) extra.onSong(n.entry) }
            }
        }
        scope.launch { cloud.watch("$base/people").orNull().collect { p -> _people.value = p.children<Long>().entries.sortedWith(compareBy({ it.value }, { it.key })).map { it.key }; countVotes(); topUp() } }
        scope.launch { cloud.watch("$base/free").orNull().collect { _free.value = (it as? JsonPrimitive)?.booleanOrNull != false } }
        scope.launch { cloud.watch("$base/votes").orNull().collect { v -> allVotes = v as? JsonObject; countVotes() } }
        scope.launch {
            val from = cloud.now(); var last = ""
            cloud.tail("$base/cheers", 12).orNone().collect { l -> l.filter { it.key > last }.forEach { e -> last = e.key; e.value.read<Cheer>()?.takeIf { it.at >= from - 3000 }?.let { _cheers.tryEmit(it) } } }
        }
        // Back after a gap: the server has taken this person off the list.
        scope.launch {
            var was = true
            cloud.online.collect { on -> if (on && !was) runCatching { cloud.whenGone(mapOf(At.jamPerson(gang, host, me) to null)); cloud.put(mapOf(At.jamPerson(gang, host, me) to Cloud.NOW)) }.onFailure { if (it is CancellationException) throw it }; was = on }
        }
        scope.launch { while (isActive) { val wait = correct(); extra.tend(off, !still && deck.ready); delay(wait) } }
        extra.follow(scope)
        scope.launch { extra.set.map { it.party }.distinctUntilChanged().collect { if (_now.value != null) { if (mute) { deck.pause(); setTempo(1f) }; apply() } } }
    }

    internal fun doing(block: suspend () -> Unit) = act(block)
    internal suspend fun putNext(s: Song, by: String = me): String = insert(listOf(s), true, by = by).first()
    internal suspend fun playEntry(key: String, pos: Long) = go(null, key, pos)
    internal suspend fun halt() = alter { it.copy(playing = false) }
    internal suspend fun begin() = alter { it.copy(playing = true) }
    internal suspend fun suggest(last: Song, have: Set<String>) = more(last, have)
    internal val leads: Boolean get() = keeper

    // ---------------------------------------------------------------- following

    /** The deck went on to this entry by itself and the database has not answered yet. */
    private var awaiting: String? = null
    private var catching: Job? = null
    private var lead = 150L
    private var speed = 1f

    private fun apply() {
        if (_over.value) return
        val n = _now.value ?: return
        val q = _queue.value; val i = q.indexOfFirst { it.key == n.entry }
        if (i < 0) return // its song is on the way
        if (awaiting != null && deck.key == awaiting) return
        catching?.cancel()
        // The others are a moment ahead and the next song is already waiting here: let this one end as it should.
        val left = deck.duration - deck.position
        if (deck.key != n.entry && deck.nextKey == n.entry && deck.duration > 0 && left in 0..PATIENCE && n.at(cloud.now()) < PATIENCE && !still) {
            catching = scope.launch { delay(left + 120); if (deck.key != n.entry) apply() }
            return
        }
        val fresh = deck.key != n.entry
        // In the middle of a song the others move on while it loads here; at its beginning nothing may be cut off.
        val at = n.here(cloud.now()); val running = n.playing && !still && at > 1500
        deck.arrange(q, i, if (!fresh) -1 else if (running) at + lead else at)
        if (fresh) { tries = 0; judging = running; setTempo(1f) }
        if (still) { topUp(); return }
        if (n.playing) deck.play() else {
            deck.pause()
            if (abs(deck.position - n.pos) > 250) deck.seek(n.pos)
        }
        correct()
        topUp()
    }

    /** Brings this phone back in step. Returns how long until the next look. */
    private fun correct(): Long {
        val n = _now.value
        if (n == null || _over.value || still || !n.playing || deck.key != n.entry || !deck.ready) { setTempo(1f); return 700 }
        val want = n.here(cloud.now())
        if (deck.duration > 0 && want > deck.duration - 400) { setTempo(1f); return 700 } // the end takes care of itself
        val d = deck.position - want
        off = d
        // How far the last jump (or a freshly loaded song) missed is how long this phone and this line need to make sound again.
        if (judging) { lead = (lead - d).coerceIn(0, 3000); judging = false }
        return when {
            // After every jump that did not help the next one needs a better reason, so a bad line never makes it stutter.
            // Somebody who has just pressed play expects the right place at once, not after a while of catching up.
            abs(d) > (if (eager) CLOSE * 2 else JUMP * (1 + tries)) -> { eager = false; jumpTo(want); 300 }
            // Once it has begun to catch up it goes on until it is really there. Stopping as soon as it is "close" would leave one
            // phone early and another late, each content with itself, and the two twice as far apart.
            abs(d) > CLOSE || (speed != 1f && abs(d) > THERE) -> {
                // Too small to jump: play a little faster or slower for a few seconds. The pitch stays, so it is hardly heard.
                // In three steps, because every change of speed is work for the sound engine.
                val by = when { abs(d) > 150 -> 0.08f; abs(d) > 50 -> 0.04f; else -> 0.02f }
                setTempo(if (d > 0) 1f - by else 1f + by)
                250
            }
            else -> { tries = 0; eager = false; setTempo(1f); 2500 }
        }
    }
    private var judging = false
    private var tries = 0
    private var eager = false

    private fun jumpTo(want: Long) { deck.seek((want + lead).coerceAtLeast(0)); setTempo(1f); tries++; judging = true }

    private fun setTempo(v: Float) { if (abs(v - speed) > 0.004f || (v == 1f && speed != 1f)) { speed = v; deck.tempo(v) } }
    private fun clock() = System.nanoTime() / 1_000_000

    /** The deck reached the end of [from] and went on to [to] (null: nothing was left). */
    fun onEnded(from: String, to: String?) {
        if (_over.value) return
        val next = to ?: _queue.value.let { q -> q.getOrNull(q.indexOfFirst { it.key == from } + 1)?.key }
        if (next == null) { act { pauseAtEnd(from) }; return }
        awaiting = if (to != null) next else null
        act { go(from, next, if (to != null) deck.position else 0) }
        if (to != null) scope.launch { delay(4000); if (awaiting == to) { awaiting = null; apply() } }
    }

    /** Changes the song for everybody, unless somebody else already has. */
    private suspend fun go(from: String?, to: String, pos: Long = 0) {
        val stamp = cloud.now()
        cloud.change("$base/now") { e -> e.read<JamNow>()?.takeIf { from == null || it.entry == from }?.let { JamNow(to, pos, stamp, true, me).tree() } }
    }

    private suspend fun pauseAtEnd(from: String) { cloud.change("$base/now") { e -> e.read<JamNow>()?.takeIf { it.entry == from && it.playing }?.copy(playing = false, pos = 0, by = me)?.tree() } }

    /** The same song, played or paused, or somewhere else in it. */
    private suspend fun alter(block: (JamNow) -> JamNow) {
        val entry = _now.value?.entry ?: return; val stamp = cloud.now()
        cloud.change("$base/now") { e -> e.read<JamNow>()?.takeIf { it.entry == entry }?.let { block(it.copy(pos = it.at(stamp), stamp = stamp, by = me)).tree() } }
    }

    private fun act(block: suspend () -> Unit) { scope.launch { try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { apply() } } }

    // ---------------------------------------------------------------- what the buttons do

    fun play() {
        // The deck of a remote control stands still, so its button always says "play".
        if (mute && _now.value?.playing == true) { pause(); return }
        if (_held.value) { _held.value = false; if (_now.value?.playing == true || !mayControl) { rejoin(); return } }
        if (mayControl) act { alter { it.copy(playing = true) } }
    }

    /** For everybody, or only here for guests who may not. */
    fun pause() { if (mute && !mayControl) return; if (mayControl) act { alter { it.copy(playing = false) } } else hold() }

    /** Silence on this phone alone: headphones pulled out, a call, or a guest's pause button. */
    fun hold() { if (!_held.value) { _held.value = true; deck.pause(); setTempo(1f) } }

    private fun rejoin() { tries = 0; judging = false; eager = true; apply() }

    fun seek(ms: Long) { if (mayControl) act { alter { it.copy(pos = ms.coerceAtLeast(0)) } } }

    /** Skips, or votes for it. */
    fun next() {
        val n = _now.value ?: return
        val q = _queue.value; val to = q.getOrNull(q.indexOfFirst { it.key == n.entry } + 1)
        if (!mayControl) { act { cloud.put(mapOf("$base/votes/${n.entry}/$me" to JsonPrimitive(true))) }; return }
        if (to != null) act { go(n.entry, to.key) } else act { extend(); _queue.value.let { l -> l.getOrNull(l.indexOfFirst { it.key == n.entry } + 1) }?.let { go(n.entry, it.key) } }
    }

    fun prev() {
        val n = _now.value ?: return
        if (!mayControl) return
        val q = _queue.value; val i = q.indexOfFirst { it.key == n.entry }
        if (i > 0 && n.at(cloud.now()) < 4000) act { go(n.entry, q[i - 1].key) } else seek(0)
    }

    fun jump(key: String) { val n = _now.value ?: return; if (mayControl && _queue.value.any { it.key == key }) act { go(n.entry, key) } }

    /** Adds to the end, or right after the current song. Everybody may. Returns how many can be shared. */
    fun add(songs: List<Song>, next: Boolean = false, note: String = ""): Int {
        val list = extra.allowed(songs.mapNotNull { it.shareable() }.take(LONGEST))
        if (list.isNotEmpty()) act { if (extra.set.value.fair) list.forEach { insert(listOf(it), false, fair = true, note = note) } else insert(list, next, note = note) }
        return list.size
    }

    private suspend fun insert(list: List<Song>, next: Boolean, fair: Boolean = false, note: String = "", by: String = me): List<String> {
        val q = _queue.value; val i = q.indexOfFirst { it.key == _now.value?.entry }
        if (fair && i >= 0) {
            val at = i + 1 + fairPlace(q.drop(i + 1).map { it.slot.by }, by)
            if (at < q.size) {
                val low = q[at - 1].slot.rank; val high = q[at].slot.rank; val k = cloud.newKey(); val s = Slot(list[0], by, (low + high) / 2, note)
                cloud.put(mapOf("$base/queue/$k" to s.tree())); _queue.value = q.toMutableList().apply { add(at, Queued(k, s)) }
                return listOf(k)
            }
        }
        val low = if (next && i >= 0) q[i].slot.rank else q.lastOrNull()?.slot?.rank ?: 0.0
        val high = if (next) q.getOrNull(i + 1)?.slot?.rank ?: (low + STEP * (list.size + 1)) else low + STEP * (list.size + 1)
        val keys = list.map { cloud.newKey() }
        val gap = (high - low) / (list.size + 1)
        cloud.put(list.mapIndexed { n, s -> "$base/queue/${keys[n]}" to Slot(s, by, low + gap * (n + 1), note).tree() }.toMap())
        return keys
    }

    /** Plays this for everybody now; what was queued comes after. */
    fun playNow(songs: List<Song>, start: Int) {
        val list = songs.drop(start).mapNotNull { it.shareable() }.take(30)
        if (list.isEmpty()) return
        if (!mayControl) { add(list.take(1)); return }
        val from = _now.value?.entry
        act { val k = insert(list, true); go(from, k.first()) }
    }

    /** Guests who may not control can still take back what they added themselves. */
    fun remove(key: String) = remove(listOf(key))
    fun remove(keys: List<String>) {
        val gone = _queue.value.filter { it.key in keys && it.key != _now.value?.entry && (mayControl || it.slot.by == me) }
        if (gone.isNotEmpty()) act { cloud.put(gone.associate { "$base/queue/${it.key}" to null }) }
    }

    /** What is still to come, in another order. */
    fun mix() {
        val q = _queue.value; val rest = q.drop(q.indexOfFirst { it.key == _now.value?.entry } + 1)
        if (!mayControl || rest.size < 2) return
        val ranks = rest.map { it.slot.rank }.shuffled()
        act { cloud.put(rest.mapIndexed { i, s -> "$base/queue/${s.key}/rank" to JsonPrimitive(ranks[i]) }.toMap()) }
    }

    fun move(key: String, to: Int) {
        val q = _queue.value.toMutableList(); val i = q.indexOfFirst { it.key == key }
        if (!mayControl || i < 0 || to !in q.indices || i == to) return
        val s = q.removeAt(i); val before = q.getOrNull(to - 1)?.slot?.rank; val after = q.getOrNull(to)?.slot?.rank
        val rank = when { before == null -> (after ?: 0.0) - STEP; after == null -> before + STEP; else -> (before + after) / 2 }
        act { cloud.put(mapOf("$base/queue/$key/rank" to JsonPrimitive(rank))) }
        _queue.value = q.apply { add(to, s.copy(slot = s.slot.copy(rank = rank))) }
    }

    fun setFree(v: Boolean) { if (mine) act { cloud.put(mapOf("$base/free" to JsonPrimitive(v))) } }
    fun sendAway(u: String) { if (mine && u != me) act { cloud.put(mapOf(At.jamPerson(gang, host, u) to null, At.jamAsk(gang, host, u) to null)) } }
    fun cheer(what: String) = act { cloud.put(mapOf("$base/cheers/${cloud.newKey()}" to Cheer(me, what).tree().with("at" to Cloud.NOW))) }

    // ---------------------------------------------------------------- what somebody has to look after

    /** The one phone that does what must be done once: the host's, or the longest listener's while the host is away. */
    private val keeper: Boolean get() = (if (host in _people.value) host else _people.value.firstOrNull()) == me

    private var allVotes: JsonObject? = null
    private fun countVotes() {
        val n = _now.value ?: return
        val v = (allVotes?.get(n.entry) as? JsonObject)?.keys.orEmpty().filter { it in _people.value }.toSet()
        _votes.value = v
        if (keeper && v.isNotEmpty() && v.size * 2 > _people.value.size) _queue.value.let { q -> q.getOrNull(q.indexOfFirst { it.key == n.entry } + 1) }?.let { to -> act { go(n.entry, to.key) } }
    }

    /** Puts what is still to come into the order of [keys], with the places it already has. */
    internal suspend fun reorder(keys: List<String>) {
        val q = _queue.value; val rest = q.drop(q.indexOfFirst { it.key == _now.value?.entry } + 1); val ranks = rest.map { it.slot.rank }.sorted()
        val new = keys.mapIndexedNotNull { i, k -> val was = rest.firstOrNull { it.key == k } ?: return; if (was.slot.rank == ranks.getOrNull(i)) null else "$base/queue/$k/rank" to JsonPrimitive(ranks[i]) }
        if (new.isNotEmpty() && keys.size == rest.size) cloud.put(new.toMap())
    }

    private var extending = false
    private var emptyAt = Long.MIN_VALUE / 2
    private fun topUp() {
        val q = _queue.value; val i = q.indexOfFirst { it.key == _now.value?.entry }
        if (i >= 0 && keeper && !extending && q.size - i - 1 < 3 && clock() - emptyAt > 20_000) act { extend() }
    }

    private suspend fun extend() {
        if (extending) return
        extending = true
        try {
            val q = _queue.value; val last = q.lastOrNull()?.song ?: return
            val new = more(last, q.map { it.song.id }.toSet()).mapNotNull { it.shareable() }.take(12)
            if (new.isEmpty()) emptyAt = clock()
            // What was played long ago makes room, so the queue never grows without end.
            val old = q.take((q.indexOfFirst { it.key == _now.value?.entry } - KEEP).coerceAtLeast(0))
            if (old.isNotEmpty()) cloud.put(old.associate { "$base/queue/${it.key}" to null })
            if (new.isNotEmpty()) _queue.value = (_queue.value - old.toSet()) + insert(new, false).mapIndexed { n, k -> Queued(k, Slot(new[n], me, (q.last().slot.rank) + STEP * (n + 1))) }
        } finally { extending = false }
    }

    companion object {
        private const val STEP = 1000.0
        private const val LONGEST = 60
        private const val KEEP = 10
        /** Further off than this is put right with a jump, less by playing a little faster or slower. */
        private const val JUMP = 350L
        /** Close enough: two phones in one room sound like one. */
        private const val CLOSE = 30L
        private const val THERE = 8L
        private const val PATIENCE = 1500L
    }
}

private fun kotlinx.coroutines.flow.Flow<List<Entry>>.orNone(): kotlinx.coroutines.flow.Flow<List<Entry>> = kotlinx.coroutines.flow.flow { try { collect { emit(it) } } catch (_: CloudError) { emit(emptyList()) } }
