package com.mouara.music.geng

import com.mouara.music.yt.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Where everything is kept. The rules in firebase/database.rules.json are written for exactly these places. */
internal object At {
    fun gang(g: String) = "gangs/$g"
    fun members(g: String) = "members/$g"
    fun member(g: String, u: String) = "members/$g/$u"
    fun people(g: String) = "people/$g"
    fun person(g: String, u: String) = "people/$g/$u"
    fun live(g: String) = "live/$g"
    fun live(g: String, u: String) = "live/$g/$u"
    fun code(g: String) = "codes/$g"
    fun invite(code: String) = "invites/$code"
    fun mine(u: String) = "mine/$u"
    fun mine(u: String, g: String) = "mine/$u/$g"
    fun banned(g: String, u: String) = "banned/$g/$u"
    fun channels(g: String) = "channels/$g"
    fun channel(g: String, c: String) = "channels/$g/$c"
    fun jam(g: String, host: String) = "jams/$g/$host"
    fun jamPerson(g: String, host: String, u: String) = "jams/$g/$host/people/$u"
    fun asks(g: String, host: String) = "asks/$g/$host"
    fun jamAsk(g: String, host: String, u: String) = "asks/$g/$host/$u"

    /** Everything kept by gang. */
    val whole = listOf("gangs", "members", "people", "codes", "banned", "channels", "live", "jams", "asks", "chat", "reacts", "media", "typing", "last", "pins", "moments", "plans", "status", "daily", "reports", "reads", "lists", "listSongs", "together", "togetherSongs", "taste")
}

/** One signed-in person and the gangs they are in. */
class GengClient(val cloud: Cloud, private val scope: CoroutineScope) {
    val me: String? get() = cloud.uid.value

    /** How this person shows themselves; written to every gang they are in. */
    val self = MutableStateFlow(Person())

    /** The gangs this person is in, oldest first. Null until known. */
    val gangs: StateFlow<Map<String, Gang>?> = cloud.uid.flatMapLatest { u ->
        if (u == null) flowOf(null)
        else cloud.watch(At.mine(u)).orNull().map { (it as? JsonObject)?.keys.orEmpty().sorted() }.distinctUntilChanged().flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyMap())
            else combine(ids.map { g -> cloud.watch(At.gang(g)).orNull().map { g to it.read<Gang>() } }) { all ->
                all.mapNotNull { (g, x) -> x?.let { g to it } }.sortedBy { it.second.at }.toMap()
            }
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    /** Everybody in the gang: those listening first, then whoever is here, then the rest by name. */
    fun friends(g: String): Flow<List<Friend>> = combine(
        cloud.watch(At.members(g)).orNull(), cloud.watch(At.people(g)).orNull(), cloud.watch(At.live(g)).orNull(),
    ) { m, p, l ->
        val people = p.children<Person>(); val live = l.children<Live>()
        m.children<Member>().map { (id, who) -> Friend(id, people[id] ?: Person(), who, live[id] ?: Live()) }
            .sortedWith(compareBy({ !it.live.listening }, { !it.live.on }, { it.person.name.lowercase() }, { it.id }))
    }.distinctUntilChanged()

    fun channels(g: String): Flow<Map<String, Channel>> = cloud.watch(At.channels(g)).orNull().map { c -> c.children<Channel>().entries.sortedBy { it.value.at }.associate { it.key to it.value } }
    fun invite(g: String): Flow<String?> = cloud.watch(At.code(g)).orNull().map { (it as? JsonPrimitive)?.content }

    // ---------------------------------------------------------------- account

    /** Shows the new name or picture in every gang. */
    suspend fun introduce(person: Person) {
        self.value = person
        val u = me ?: return
        val all = gangs.value.orEmpty().keys
        if (all.isNotEmpty()) cloud.put(all.associate { At.person(it, u) to person.tree() })
    }

    // ---------------------------------------------------------------- gangs

    suspend fun create(name: String, tone: Int, channels: List<String>): String {
        val u = need(); val g = cloud.newKey(); val code = Codes.invite()
        cloud.put(
            mapOf(
                At.gang(g) to Gang(name.trim().take(40), tone, u).tree().with("at" to Cloud.NOW),
                At.member(g, u) to Member(Member.OWNER, code = code).tree().with("at" to Cloud.NOW),
                At.person(g, u) to self.value.tree(),
                At.code(g) to JsonPrimitive(code),
                At.invite(code) to Invite(g, name.trim().take(40), tone).tree(),
                At.mine(u, g) to Cloud.NOW,
            ) + channels.map { At.channel(g, cloud.newKey()) to Channel(it).tree().with("at" to Cloud.NOW) },
        )
        return g
    }

    /** What a code leads to, before joining. */
    suspend fun look(code: String): Invite? = cloud.get(At.invite(code)).read<Invite>()?.takeIf { it.gang.isNotBlank() }

    suspend fun join(code: String): String? {
        val u = need(); val i = look(code) ?: return null
        if (gangs.value.orEmpty().containsKey(i.gang)) return i.gang // joining twice would make an owner an ordinary member
        saying.withLock { left -= i.gang }
        cloud.put(
            mapOf(
                At.member(i.gang, u) to Member(code = code).tree().with("at" to Cloud.NOW),
                At.person(i.gang, u) to self.value.tree(),
                At.mine(u, i.gang) to Cloud.NOW,
            ),
        )
        return i.gang
    }

    /** The old code stops working at once; whoever is in stays in. */
    suspend fun renewCode(g: String): String {
        val old = (cloud.get(At.code(g)) as? JsonPrimitive)?.content; val new = Codes.invite(); val gang = cloud.get(At.gang(g)).read<Gang>() ?: Gang()
        cloud.put(buildMap {
            if (old != null) put(At.invite(old), null)
            put(At.code(g), JsonPrimitive(new)); put(At.invite(new), Invite(g, gang.name, gang.tone).tree())
        })
        return new
    }

    suspend fun setRole(g: String, u: String, role: String) = cloud.put(mapOf("${At.member(g, u)}/role" to JsonPrimitive(role)))

    /** Takes somebody out, and gives the gang a new code, or they would be back with the old one. */
    suspend fun remove(g: String, u: String) {
        cloud.put(gone(g, u) + (At.banned(g, u) to JsonPrimitive(true)))
        renewCode(g)
    }

    suspend fun leave(g: String) {
        val u = need()
        saying.withLock {
            left += g
            cloud.forgetWhenGone(listOf(At.live(g, u)))
            // Did not work out: still in it after all.
            try { cloud.put(gone(g, u)) } catch (e: Exception) { left -= g; throw e }
        }
    }

    /** The gang gets another owner; this person stays on as an admin. */
    suspend fun handOver(g: String, to: String) = cloud.put(mapOf("${At.gang(g)}/owner" to JsonPrimitive(to), "${At.member(g, to)}/role" to JsonPrimitive(Member.OWNER), "${At.member(g, need())}/role" to JsonPrimitive(Member.ADMIN)))

    /** Ends the gang for everybody, with all that was said and shared in it. Only its owner may. */
    suspend fun erase(g: String) {
        val all = (cloud.get(At.members(g)) as? JsonObject)?.keys.orEmpty(); val code = (cloud.get(At.code(g)) as? JsonPrimitive)?.content
        all.forEach { cloud.forgetWhenGone(listOf(At.live(g, it))) }
        cloud.put(buildMap {
            At.whole.forEach { put("$it/$g", null) }
            all.forEach { put(At.mine(it, g), null) }
            if (code != null) put(At.invite(code), null)
        })
    }

    /** Takes this person out of everything, before the account goes. Gangs of their own pass to whoever has been in the longest, admins first. */
    suspend fun vanish() {
        val u = need(); val ids = (cloud.get(At.mine(u)) as? JsonObject)?.keys.orEmpty()
        Inbox(this).tidy(all = true)
        cloud.put(mapOf("seen/$u" to null, "dmLast/$u" to null))
        ids.forEach { g ->
            val m = cloud.get(At.members(g)).children<Member>()
            if (m[u]?.role == Member.OWNER) {
                val next = (m - u).entries.sortedWith(compareBy({ it.value.role != Member.ADMIN }, { it.value.at })).firstOrNull()
                if (next == null) { erase(g); return@forEach }
                handOver(g, next.key)
            }
            leave(g)
        }
    }

    private fun gone(g: String, u: String): Map<String, JsonElement?> = listOf(
        At.member(g, u), At.person(g, u), At.live(g, u), At.mine(u, g), "lists/$g/$u", "listSongs/$g/$u", "taste/$g/$u", "status/$g/$u",
    ).associateWith { null }

    suspend fun addChannel(g: String, name: String): String {
        val c = cloud.newKey()
        cloud.put(mapOf(At.channel(g, c) to Channel(channelName(name)).tree().with("at" to Cloud.NOW)))
        return c
    }

    // ---------------------------------------------------------------- what I am hearing

    private var told: Live? = null

    init {
        // After the line was gone (or a gang was joined) the server has forgotten this person: say it again.
        scope.launch {
            combine(cloud.online, gangs, cloud.uid) { on, g, u -> Triple(on, g.orEmpty().keys, u) }.distinctUntilChanged()
                .collect { (on, g, u) -> if (on && u != null && g.isNotEmpty()) runCatching { say(told ?: Live(), g, u) } }
        }
    }

    /**
     * Tells every gang what is playing. Only when something changed: a song, play or pause, a jump. Where the song is in
     * between follows from the server's clock, so nothing has to be written while it simply goes on.
     */
    suspend fun tell(song: Song?, pos: Long, playing: Boolean, door: String, with: String = "") {
        val now = Live(true, 0, song?.shareable(), pos.coerceAtLeast(0), cloud.now(), playing && song?.isLocal != true, door, with)
        told = now
        val u = me ?: return
        val g = gangs.value.orEmpty().keys
        if (cloud.online.value && g.isNotEmpty()) say(now, g, u)
    }

    /** What is said and what is left behind must not overtake each other: a word said too late would put a ghost into the gang. */
    private val saying = Mutex()
    private val left = HashSet<String>()

    private suspend fun say(l: Live, all: Set<String>, u: String) = saying.withLock {
        val gangs = all - left
        if (gangs.isEmpty()) return@withLock
        // Written by the server when this phone drops off, however that happens.
        val off = Live(false, door = l.door).tree().with("seen" to Cloud.NOW)
        cloud.whenGone(gangs.associate { At.live(it, u) to off })
        cloud.put(gangs.associate { At.live(it, u) to l.copy(on = true).tree().with("seen" to Cloud.NOW) })
    }

    private fun need() = me ?: throw CloudError(CloudError.Kind.Setup)

    companion object {
        /** "Lagu Baru!" → "lagu-baru" */
        fun channelName(text: String) = text.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "-").trim('-').take(24).ifBlank { "channel" }
    }
}

/** A place that may not be read (any more) looks empty instead of taking the screen down with it. */
internal fun Flow<JsonElement?>.orNull(): Flow<JsonElement?> = catch { emit(null) }
