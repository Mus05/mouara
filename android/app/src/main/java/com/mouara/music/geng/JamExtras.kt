package com.mouara.music.geng

import com.mouara.music.yt.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.math.abs

/** What the host decides about a session. A phone with 4.0 knows nothing of it and goes on as before. */
@Serializable
data class JamSet(
    val name: String = "",
    /** How many may listen, the host included, and how many songs each may have waiting. 0: as many as they like. */
    val most: Int = 0, val each: Int = 0,
    /** Everybody's songs in turn, instead of first come first served. */
    val fair: Boolean = false,
    /** Nothing that was already played in this session. */
    val fresh: Boolean = false,
    /** No word about who comes and goes. */
    val quiet: Boolean = false,
    /** The music has not begun: people gather first. */
    val wait: Boolean = false,
    /** Only the host's phone sounds. */
    val party: Boolean = false,
    /** One chooses at a time, for this many songs. */
    val turn: Int = 0,
    val sing: Boolean = false,
    /** Three songs to choose from while one plays. */
    val pick: Boolean = false,
    /** When the queue runs out: songs of everybody who is here. */
    val mix: Boolean = false,
)

/** Whose turn it is since [entry] began. */
@Serializable data class Turn(val entry: String = "", val dj: String = "", val left: Int = 0, val singer: String = "")
@Serializable data class PickNext(val entry: String = "", val options: List<Song> = emptyList())
@Serializable data class Talk(val by: String = "", val text: String = "", val at: Long = 0)

/** One round of "which song is this?". [right] is -1 until the time is up; only the host's phone knows it before. */
@Serializable
data class Quiz(val n: Int = 0, val of: Int = 0, val options: List<String> = emptyList(), val right: Int = -1, val ends: Long = 0, val score: Map<String, Int> = emptyMap(), val over: Boolean = false)

/** Why songs were not taken. */
enum class Refusal { TooMany, Played }

/** Behind which of the songs still to come (by who added them) the next one of [me] belongs, so that everybody has one in each round. */
internal fun fairPlace(by: List<String>, me: String): Int {
    val mine = by.count { it == me }; val n = HashMap<String, Int>(); var at = 0
    by.forEachIndexed { i, u -> val round = n.getOrDefault(u, 0); n[u] = round + 1; if (round <= mine) at = i + 1 }
    return at
}

/** The order after hearts: more hearts first, otherwise as it was. */
internal fun byHearts(keys: List<String>, hearts: Map<String, Int>): List<String> = keys.sortedByDescending { hearts[it] ?: 0 }

/** The next one of [people] after [who]; somebody who has left is followed by the first. */
internal fun after(people: List<String>, who: String): String = if (people.isEmpty()) "" else people[(people.indexOf(who) + 1) % people.size]

/** Points of one round: ten for the right answer, five more for the first who had it. [answers]: who chose what, and when (server time). */
internal fun points(answers: Map<String, Long>, right: Int): Map<String, Int> {
    val good = answers.filterValues { (it % 10).toInt() == right }; val first = good.minByOrNull { it.value / 10 }?.key
    return good.mapValues { if (it.key == first) 15 else 10 }
}

/**
 * Everything around the shared queue. What concerns all is decided by one phone (the host's, or the longest listener's while
 * the host is away) and written once; the others only read it.
 */
class JamExtras(private val jam: JamSession, private val cloud: Cloud, private val base: String, private val me: String, private val mine: Boolean) {
    private val _set = MutableStateFlow(JamSet()); private val _turn = MutableStateFlow(Turn()); private val _pick = MutableStateFlow<PickNext?>(null); private val _picks = MutableStateFlow<Map<String, Int>>(emptyMap())
    private val _hearts = MutableStateFlow<Map<String, Set<String>>>(emptyMap()); private val _talk = MutableStateFlow<List<Talk>>(emptyList()); private val _sync = MutableStateFlow<Map<String, Long>>(emptyMap())
    private val _quiz = MutableStateFlow<Quiz?>(null); private val _answers = MutableStateFlow<Map<String, Long>>(emptyMap()); private val _count = MutableStateFlow(0L)
    private val _refused = MutableSharedFlow<Refusal>(extraBufferCapacity = 4)

    val set: StateFlow<JamSet> get() = _set
    val turn: StateFlow<Turn> get() = _turn
    val pick: StateFlow<PickNext?> get() = _pick
    /** Who chose which of the three. */
    val picks: StateFlow<Map<String, Int>> get() = _picks
    /** Queue entry → who likes it. */
    val hearts: StateFlow<Map<String, Set<String>>> get() = _hearts
    /** What was said over the music, oldest first. */
    val talk: StateFlow<List<Talk>> get() = _talk
    /** How far each phone is off, in ms. */
    val sync: StateFlow<Map<String, Long>> get() = _sync
    val quiz: StateFlow<Quiz?> get() = _quiz
    val answers: StateFlow<Map<String, Long>> get() = _answers
    /** When the music begins, on the server's clock; 0: nobody is counting. */
    val count: StateFlow<Long> get() = _count
    val refused: SharedFlow<Refusal> get() = _refused
    val serverNow: Long get() = cloud.now()

    /** What this phone heard in this session, for its history: the song, and who added it. */
    val heard = LinkedHashMap<String, Slot>()
    val met = LinkedHashSet<String>()

    private lateinit var scope: CoroutineScope

    internal fun follow(scope: CoroutineScope) {
        this.scope = scope
        fun <T> watch(at: String, into: MutableStateFlow<T>, read: (JsonElement?) -> T, then: () -> Unit = {}) = scope.launch { cloud.watch("$base/$at").orNull().collect { into.value = read(it); then() } }
        watch("set", _set, { it.read<JamSet>() ?: JamSet() })
        watch("turn", _turn, { it.read<Turn>() ?: Turn() })
        watch("pick", _pick, { it.read<PickNext>() }) { readPicks() }
        watch("picks", all, { it as? JsonObject }) { readPicks() }
        watch("hearts", _hearts, { e -> (e as? JsonObject)?.mapValues { (it.value as? JsonObject)?.keys.orEmpty() }.orEmpty() }) { liked() }
        watch("sync", _sync, { it.children<Long>() })
        watch("quiz", _quiz, { it.read<Quiz>() }) { readAnswers() }
        watch("answers", given, { it as? JsonObject }) { readAnswers() }
        watch("count", _count, { (it as? JsonPrimitive)?.content?.toDoubleOrNull()?.toLong() ?: 0L })
        scope.launch { cloud.tail("$base/talk", 30).orEmptyList().collect { l -> _talk.value = l.mapNotNull { it.value.read<Talk>() } } }
        scope.launch { jam.people.collect { met += it } }
        scope.launch { jam.queue.collect { note(jam.now.value?.entry) } }
    }

    private val all = MutableStateFlow<JsonObject?>(null)
    private fun readPicks() { _picks.value = _pick.value?.let { p -> all.value?.get(p.entry).children<Int>() }.orEmpty() }
    private val given = MutableStateFlow<JsonObject?>(null)
    private fun readAnswers() { _answers.value = _quiz.value?.let { q -> given.value?.get("r${q.n}").children<Long>() }.orEmpty() }

    private fun note(entry: String?) { val q = jam.queue.value.firstOrNull { it.key == entry } ?: return; if (q.song.title != HIDDEN) heard.putIfAbsent(q.key, q.slot) }

    // ---------------------------------------------------------------- what the host decides

    fun change(f: (JamSet) -> JamSet) { if (mine) jam.doing { val s = f(_set.value); cloud.put(mapOf("$base/set" to s.tree()) + (if (s.turn > 0 && _turn.value.dj.isEmpty() || s.sing && _turn.value.singer.isEmpty()) mapOf("$base/turn" to Turn(jam.now.value?.entry.orEmpty(), me, s.turn, me).tree()) else emptyMap())) } }

    /** 3, 2, 1, for everybody at the same moment; then the song begins from the start. */
    fun countDown() { if (mine) jam.doing {
        val at = cloud.now() + COUNT; jam.halt(); cloud.put(mapOf("$base/count" to JsonPrimitive(at), "$base/set/wait" to JsonPrimitive(false)))
        delay(at - cloud.now()); jam.now.value?.entry?.let { jam.playEntry(it, 0) }; cloud.put(mapOf("$base/count" to null))
    } }

    fun giveTurn(u: String) { if (jam.mayControl) jam.doing { cloud.put(mapOf("$base/turn" to _turn.value.copy(entry = jam.now.value?.entry.orEmpty(), dj = u, left = _set.value.turn, singer = if (_set.value.sing) u else "").tree())) } }

    // ---------------------------------------------------------------- what everybody can do

    internal fun allowed(songs: List<Song>): List<Song> {
        val s = _set.value; var l = songs
        if (s.fresh) { val gone = heard.values.mapTo(HashSet()) { it.song.id }; jam.queue.value.forEach { gone += it.song.id }; l = l.filterNot { it.id in gone }; if (l.size < songs.size) _refused.tryEmit(Refusal.Played) }
        if (s.each > 0 && !mine) {
            val q = jam.queue.value; val waiting = q.drop(q.indexOfFirst { it.key == jam.now.value?.entry } + 1).count { it.slot.by == me }; val room = (s.each - waiting).coerceAtLeast(0)
            if (l.size > room) { l = l.take(room); _refused.tryEmit(Refusal.TooMany) }
        }
        return l
    }

    fun heart(key: String) { val on = me !in _hearts.value[key].orEmpty(); jam.doing { cloud.put(mapOf("$base/hearts/$key/$me" to if (on) JsonPrimitive(true) else null)) } }
    fun say(text: String) { val t = text.trim().take(200); if (t.isNotEmpty()) jam.doing { cloud.put(mapOf("$base/talk/${cloud.newKey()}" to Talk(me, t).tree().with("at" to Cloud.NOW))) } }
    fun choose(i: Int) { val p = _pick.value ?: return; jam.doing { cloud.put(mapOf("$base/picks/${p.entry}/$me" to JsonPrimitive(i))) } }

    // ---------------------------------------------------------------- what one phone does for all

    private fun liked() {
        if (!jam.leads) return
        val q = jam.queue.value; val rest = q.drop(q.indexOfFirst { it.key == jam.now.value?.entry } + 1).map { it.key }
        val n = _hearts.value.mapValues { it.value.size }; if (rest.none { it in n }) return
        val new = byHearts(rest, n); if (new != rest) jam.doing { jam.reorder(new) }
    }

    internal fun onSong(entry: String) {
        note(entry)
        if (!jam.leads) return
        val s = _set.value
        if (s.turn > 0 || s.sing) jam.doing {
            val people = jam.people.value
            // Several phones may see the new song before they agree who leads: only the first one counts.
            cloud.change("$base/turn") { e ->
                val t = e.read<Turn>() ?: Turn(); if (t.entry == entry) return@change null
                val done = t.left <= 1 || t.dj !in people
                Turn(entry, if (s.turn == 0) t.dj else if (done) after(people, t.dj) else t.dj, if (s.turn == 0) 0 else if (done) s.turn else t.left - 1, if (s.sing) after(people, t.singer) else "").tree()
            }
        }
        if (s.pick && _quiz.value?.over != false) jam.doing {
            val last = jam.current?.song ?: return@doing; val have = jam.queue.value.mapTo(HashSet()) { it.song.id } + heard.values.map { it.song.id }
            val three = jam.suggest(last, have).mapNotNull { it.shareable() }.distinctBy { it.id }.take(3)
            if (three.size == 3 && jam.now.value?.entry == entry) cloud.put(mapOf("$base/pick" to PickNext(entry, three).tree()))
        }
    }

    /** The first seconds say nothing: every phone is still finding its place. */
    private var told = 0L; private var toldAt = System.nanoTime() / 1_000_000
    private var settled = ""

    /** Looked at every second or two. [off]: how far this phone is out of step. */
    internal fun tend(off: Long, playing: Boolean) {
        val t = System.nanoTime() / 1_000_000
        // Phones that are in step say nothing, so nothing is written while a song simply plays. The free plan counts every word.
        val now = if (abs(off) < 40) 0L else off
        if (playing && jam.people.value.size > 1 && t - toldAt > 10_000 && abs(now - told) > 25) { told = now; toldAt = t; jam.doing { cloud.put(mapOf("$base/sync/$me" to if (now == 0L) null else JsonPrimitive(now))) } }
        val p = _pick.value ?: return; val n = jam.now.value ?: return; val s = jam.current?.song ?: return
        if (!jam.leads || p.entry != n.entry || settled == n.entry) return
        val left = (s.durationSec ?: return) * 1000L - n.at(cloud.now())
        if (left < 12_000) {
            settled = n.entry
            val best = _picks.value.values.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            jam.doing { if (best != null) p.options.getOrNull(best)?.let { jam.putNext(it) }; cloud.put(mapOf("$base/pick" to null)) }
        }
    }

    // ---------------------------------------------------------------- the quiz (run by the host)

    private var running: kotlinx.coroutines.Job? = null

    /** [pool]: songs people here know. Each round plays one of them from the middle, under a covered name. */
    fun startQuiz(pool: List<Song>, rounds: Int = 10, seconds: Int = 20, r: kotlin.random.Random = kotlin.random.Random.Default): Boolean {
        val songs = pool.mapNotNull { it.shareable() }.distinctBy { it.title.lowercase().trim() }.filter { (it.durationSec ?: 0) > 60 }.shuffled(r)
        if (!mine || songs.size < 4) return false
        running?.cancel()
        running = scope.launch {
            var score = emptyMap<String, Int>(); val asked = songs.take(rounds)
            try {
                cloud.put(mapOf("$base/answers" to null))
                asked.forEachIndexed { i, s ->
                    val wrong = songs.filter { it !== s }.shuffled(r).take(3); val options = (wrong + s).shuffled(r); val right = options.indexOf(s)
                    val key = jam.putNext(Song(s.id, HIDDEN, listOf(com.mouara.music.yt.ArtistRef("?")), durationSec = s.durationSec))
                    val q = Quiz(i + 1, asked.size, options.map { "${it.title} · ${it.artistText}".take(90) }, -1, cloud.now() + seconds * 1000L, score)
                    cloud.put(mapOf("$base/quiz" to q.tree())); jam.playEntry(key, (s.durationSec ?: 0) * 350L)
                    // Everybody has answered: no need to wait.
                    while (cloud.now() < q.ends && !(_quiz.value?.n == q.n && _answers.value.size >= jam.people.value.size)) delay(200)
                    delay(350)
                    score = points(_answers.value, right).entries.fold(score) { a, (u, p) -> a + (u to (a[u] ?: 0) + p) }
                    cloud.put(mapOf("$base/quiz" to q.copy(right = right, score = score, over = i == asked.lastIndex).tree())); heard[key] = Slot(s, me)
                    delay(REVEAL)
                }
            } finally { running = null }
        }
        return true
    }

    fun answer(i: Int) { val q = _quiz.value ?: return; if (q.right >= 0 || me in _answers.value) return; jam.doing { cloud.put(mapOf("$base/answers/r${q.n}/$me" to JsonPrimitive(cloud.now() * 10 + i))) } }
    fun endQuiz() { if (mine) { running?.cancel(); running = null; jam.doing { cloud.put(mapOf("$base/quiz" to null, "$base/answers" to null)); jam.next() } } }

    companion object {
        const val HIDDEN = "???"
        const val COUNT = 3200L
        private const val REVEAL = 5000L
        /** What an earlier session of the same host may have left behind. */
        internal val fresh = listOf("set", "turn", "pick", "picks", "hearts", "talk", "sync", "quiz", "answers", "count")
    }
}

private fun kotlinx.coroutines.flow.Flow<List<Entry>>.orEmptyList(): kotlinx.coroutines.flow.Flow<List<Entry>> = kotlinx.coroutines.flow.flow { try { collect { emit(it) } } catch (_: CloudError) { emit(emptyList()) } }
