package com.mouara.music.geng

import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/** A player without sound: it moves through its songs in real time, needs [loading] ms after every jump, and goes on by itself. */
class FakeDeck(private val loading: Long) : Deck {
    var list = listOf<Queued>(); private set
    private var i = -1
    private var base = 0L
    private var since = 0L
    private var readyAt = 0L
    private var speed = 1f
    var on = false; private set
    var jumps = 0; private set
    var loads = 0; private set
    var ended: ((String, String?) -> Unit)? = null

    private fun ms() = System.nanoTime() / 1_000_000
    override val key get() = list.getOrNull(i)?.key
    override val nextKey get() = list.getOrNull(i + 1)?.key
    override val duration get() = (list.getOrNull(i)?.song?.durationSec ?: 0) * 1000L
    override val ready get() = ms() >= readyAt
    override val position get() = if (on && ready) base + ((ms() - maxOf(since, readyAt)) * speed).toLong() else base

    override fun adopt(first: Queued) = Unit
    private fun rebase(pos: Long = position) { base = pos; since = ms() }
    override fun arrange(list: List<Queued>, at: Int, pos: Long) {
        val same = key != null && key == list[at].key
        this.list = list; i = at
        if (!same) { loads++; rebase(pos.coerceAtLeast(0)); readyAt = ms() + loading }
    }
    override fun seek(pos: Long) { jumps++; rebase(pos); readyAt = ms() + loading }
    override fun play() { if (!on) { rebase(); on = true } }
    override fun pause() { if (on) { rebase(); on = false } }
    override fun tempo(speed: Float) { rebase(); this.speed = speed }

    fun tick() {
        val from = key ?: return
        if (!on || !ready || position < duration) return
        if (nextKey != null) { i++; rebase(0); ended?.invoke(from, key) } else { rebase(duration); on = false; ended?.invoke(from, null) }
    }
}

/** One person with a phone: a line to the shared database, a player, and maybe a session. */
class Listener(val name: String, server: MemoryServer, lag: Long = 0, loading: Long = 60) {
    // Everything of one phone happens on one thread, as in the app.
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1))
    val cloud = MemoryCloud(server, lag)
    val app = GengClient(cloud, scope)
    val deck = FakeDeck(loading)
    lateinit var jam: JamSession
    var asked = 0
    private var clock: Job? = null

    fun session(g: String, host: String, more: List<Song> = emptyList()): JamSession {
        jam = JamSession(app, g, host, deck, scope) { _, have -> asked++; more.filter { it.id !in have } }
        deck.ended = jam::onEnded
        clock?.cancel(); clock = scope.launch { while (isActive) { deck.tick(); delay(4) } }
        return jam
    }

    suspend fun <T> here(block: suspend () -> T): T = withContext(scope.coroutineContext) { block() }
    suspend fun place() = here { deck.position }
    fun off() = scope.cancel()
}

/** Ali listens, the others come and join. */
class Party(private val lag: Long = 0) {
    val server = MemoryServer()
    val all = ArrayList<Listener>()
    lateinit var g: String
    lateinit var code: String

    suspend fun phone(name: String, loading: Long = 60): Listener = Listener(name, server, lag, loading).also { all += it; it.app.signUp(Person(name)) }

    suspend fun host(songs: List<Song>, at: Int = 0, pos: Long = 0, free: Boolean = true, more: List<Song> = emptyList()): Listener {
        val a = phone("Ali")
        g = a.app.create("G", 0, emptyList()); a.app.gangs.until { it?.containsKey(g) == true }; code = a.app.invite(g).until { it != null }!!
        a.here { a.session(g, a.app.me!!, more).open(songs, at, pos, true, free) }
        a.jam.now.until { it != null }
        return a
    }

    suspend fun guest(name: String, loading: Long = 60, more: List<Song> = emptyList()): Listener {
        val p = phone(name, loading)
        p.app.join(code); p.app.gangs.until { it?.containsKey(g) == true }
        p.here { p.session(g, all[0].app.me!!, more).enter() }
        all.forEach { x -> x.jam.people.until { it.size == all.size } }
        p.jam.now.until { it != null }
        return p
    }

    fun off() = all.forEach { it.off() }
}

suspend fun <T> Flow<T>.until(ok: (T) -> Boolean): T = withTimeout(6000) { first(ok) }
suspend fun eventually(what: String, ms: Long = 6000, ok: suspend () -> Boolean) {
    val end = System.nanoTime() + ms * 1_000_000
    while (!ok()) { if (System.nanoTime() > end) throw AssertionError("never: $what"); delay(15) }
}
fun song(id: String, sec: Int = 200) = Song(id, "Lagu $id", listOf(ArtistRef("Artis")), durationSec = sec)

/** A new account on this phone, under this name. */
fun GengClient.signUp(p: Person) { (cloud as MemoryCloud).enter(); self.value = p }
