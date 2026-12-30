package com.mouara.music.geng

import com.mouara.music.core.Net
import com.mouara.music.yt.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Base64

private const val HOST = "127.0.0.1"
private const val PORT = 9017

/** The app's own code against Google's database emulator with the real rules. Each user is known by an unsigned token, which only the emulator accepts. */
private class RestCloud(private val ns: String, user: String?) : Cloud {
    override val uid = MutableStateFlow(user)
    override val online = MutableStateFlow(true)
    override val skew = MutableStateFlow(0L)
    private val http = OkHttpClient()
    private val token = user?.let { com.mouara.music.account.emulatorToken(ns, it) }

    private suspend fun call(method: String, path: String, body: String? = null, query: String = "", head: Map<String, String> = emptyMap()): Pair<String, String?> = withContext(Dispatchers.IO) {
        val url = "http://$HOST:$PORT/${path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }}.json?ns=$ns$query" + (token?.let { "&auth=$it" } ?: "")
        http.newCall(Request.Builder().url(url).method(method, body?.toRequestBody()).apply { head.forEach { (k, v) -> header(k, v) } }.build()).execute().use { r ->
            val t = r.body.string()
            if (r.code == 412) return@withContext "412" to r.header("ETag")
            if (r.code == 401 || r.code == 403 || "Permission denied" in t) throw CloudError(CloudError.Kind.Denied, Exception(t))
            if (!r.isSuccessful) throw CloudError(CloudError.Kind.Other, Exception("${r.code} $t"))
            t to r.header("ETag")
        }
    }
    private fun read(s: String): JsonElement? = Json.parseToJsonElement(s).takeUnless { it is JsonNull }?.toPlain().toJson().takeUnless { it is JsonNull }

    override fun line(open: Boolean) = Unit
    override fun watch(path: String): Flow<JsonElement?> = flow { while (true) { emit(get(path)); delay(60) } }.distinctUntilChanged()
    override fun tail(path: String, count: Int) = watch(path).map { list(it).takeLast(count) }
    override suspend fun before(path: String, key: String, count: Int) = list(get(path)).filter { it.key < key }.takeLast(count)
    override suspend fun get(path: String) = read(call("GET", path).first)
    override suspend fun put(values: Map<String, JsonElement?>) { call("PATCH", "", JsonObject(values.mapValues { it.value ?: JsonNull }).toString(), "&print=silent") }
    override suspend fun change(path: String, block: (JsonElement?) -> JsonElement?): Boolean {
        repeat(20) { val (now, tag) = call("GET", path, head = mapOf("X-Firebase-ETag" to "true")); val next = block(read(now)) ?: return false; if (call("PUT", path, next.toString(), head = mapOf("if-match" to tag!!)).first != "412") return true }
        return false
    }
    private var n = 0
    override fun newKey() = "k%d%03d%s".format(System.currentTimeMillis(), ++n, uid.value.orEmpty().take(3))
    override fun whenGone(values: Map<String, JsonElement?>) = Unit
    override fun forgetWhenGone(paths: Collection<String>) = Unit
    private fun list(e: JsonElement?) = (e as? JsonObject)?.entries?.sortedBy { it.key }?.map { Entry(it.key, it.value) }.orEmpty()
}

/**
 * Do the rules let the gang do everything it needs, and nobody anything else? Skipped (and says so) unless the emulator runs:
 *   java -jar firebase-database-emulator.jar --host 127.0.0.1 --port 9017
 */
class RulesTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val ns = "geng-${System.nanoTime()}"

    @Before fun ready() {
        val up = runCatching { Socket().use { it.connect(InetSocketAddress(HOST, PORT), 400) } }.isSuccess
        if (!up) println("RulesTest SKIPPED: no database emulator on port $PORT")
        assumeTrue(up)
        val f = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "firebase/database.rules.json") }.first { it.exists() }
        val r = OkHttpClient().newCall(Request.Builder().url("http://$HOST:$PORT/.settings/rules.json?ns=$ns").header("Authorization", "Bearer owner").put(f.readText().toRequestBody()).build()).execute().use { it.code to it.body.string() }
        assertEquals("the rules can be read at all: ${r.second}", 200, r.first)
    }
    @After fun stop() = scope.cancel()

    private inner class Who(name: String?) { val cloud = RestCloud(ns, name); val app = GengClient(cloud, scope).also { it.self.value = Person(name.orEmpty()) }; val id = name.orEmpty() }
    private suspend fun no(what: String, block: suspend () -> Unit) { try { block() } catch (e: CloudError) { assertEquals(what, CloudError.Kind.Denied, e.kind); return }; fail("allowed: $what") }
    private fun j(s: String) = JsonPrimitive(s)

    private suspend fun gang(vararg more: Who): Pair<Who, String> {
        val ali = Who("ali"); val g = ali.app.create("Geng", 1, listOf("umum")); ali.app.gangs.until { it?.containsKey(g) == true }
        more.forEach { w -> assertEquals(g, w.app.join(ali.app.invite(g).until { it != null }!!)); w.app.gangs.until { it?.containsKey(g) == true } }
        return ali to g
    }

    @Test fun strangersSeeAndChangeNothing() = runBlocking {
        val siti = Who("siti"); val (ali, g) = gang(siti); val c = ali.app.channels(g).until { it.isNotEmpty() }.keys.first(); Room(ali.app, Place(g, c)).say("rahsia")
        for (x in listOf(Who("mallory"), Who(null))) {
            for (p in listOf("", "gangs", "gangs/$g", "members/$g", "people/$g", "codes/$g", "live/$g", "chat/$g", "chat/$g/$c", "last/$g", "lists/$g", "jams/$g", "taste/$g", "together/$g", "mine/ali", "seen/ali", "invites", "myMedia/ali", "dmLast/ali", "dms")) no("${x.id} reads '$p'") { x.cloud.get(p) }
            no("writes a message") { x.cloud.put(mapOf("chat/$g/$c/zz" to Msg(x.id, text = "hai").tree().with("at" to Cloud.NOW))) }
            no("walks in without a code") { x.cloud.put(mapOf("members/$g/${x.id.ifEmpty { "x" }}" to Member().tree())) }
            no("walks in with a wrong code") { x.cloud.put(mapOf("members/$g/${x.id.ifEmpty { "x" }}" to Member(code = "ABCDEFGH").tree())) }
            no("takes the gang") { x.cloud.put(mapOf("gangs/$g" to Gang("Mine", 0, x.id).tree())) }
            no("writes at the top") { x.cloud.put(mapOf("anything" to j("x"))) }
            no("announces a version") { x.cloud.put(mapOf("release" to j("x"))) }
        }
    }

    /** Somebody has the APK, so they can make an account. That alone must be worth nothing. */
    @Test fun anAccountWithoutAGangCanStoreNothing() = runBlocking {
        val (ali, g) = gang(); val x = Who("mallory"); val big = "A".repeat(5000)
        for ((p, v) in mapOf("mine/mallory/$g" to Cloud.NOW, "mine/mallory/nowhere" to Cloud.NOW, "seen/mallory/x" to Cloud.NOW, "dms/ali_mallory/k" to Msg("mallory", text = big).tree().with("at" to Cloud.NOW), "dmMedia/ali_mallory/k" to JsonObject(mapOf("by" to j("mallory"), "data" to j(big))),
            "dmLast/ali/mallory" to Last(1, "mallory", "hai").tree(), "dmTyping/ali_mallory/mallory" to Cloud.NOW, "myMedia/mallory/k" to j(big), "locked" to JsonPrimitive(false))) no("writes $p") { x.cloud.put(mapOf(p to v)) }
        // Locked by the owner of the project: no more gangs, while the ones there are go on.
        val r = OkHttpClient().newCall(Request.Builder().url("http://$HOST:$PORT/locked.json?ns=$ns").header("Authorization", "Bearer owner").put("true".toRequestBody()).build()).execute().use { it.code }; assertEquals(200, r)
        no("makes a gang") { x.app.create("Penuh", 0, listOf("a")) }; no("nor does a member") { ali.app.create("Lagi", 0, emptyList()) }
        ali.app.addChannel(g, "masih-boleh"); assertEquals("friends still get in", g, Who("siti").app.join(ali.app.invite(g).first()!!))
    }

    @Test fun nobodyIsMadeToHaveSaidOrChosenSomething() = runBlocking {
        val siti = Who("siti"); val (ali, g) = gang(siti); val c = ali.app.channels(g).until { it.isNotEmpty() }.keys.first(); val k = Room(ali.app, Place(g, c)).say("asal"); val l = Lists(ali.app); val id = l.newGangList(g, "P")
        no("a pin with other words") { siti.cloud.put(mapOf("pins/$g/$c/$k" to Msg("ali", 1, "aku bodoh").tree())) }; no("a pin of nothing") { siti.cloud.put(mapOf("pins/$g/$c/zz" to Msg("ali", 1, "aku bodoh").tree())) }
        val s = Room(siti.app, Place(g, c)); s.pin(s.messages(5).until { it.isNotEmpty() }[0], true); s.pin(s.messages(5).first()[0], false)
        no("a song in ali's name") { siti.cloud.put(mapOf("togetherSongs/$g/$id/x" to Slot(song("x"), "ali").tree())) }; l.addToGangList(g, id, listOf(song("1"))); siti.app.also { Lists(it).removeFromGangList(g, id, Lists(it).gangSongs(g, id).until { q -> q?.size == 1 }!![0].key) }
        ali.app.tell(song("a"), 0, true, Door.OPEN); val h = JamSession(ali.app, g, "ali", FakeDeck(20), scope); h.open(listOf(song("a"), song("b"), song("c")), 0, 0, true, true); val t = JamSession(siti.app, g, "ali", FakeDeck(20), scope); t.enter(); t.queue.until { it.size == 3 }; t.now.until { it != null }
        no("queued in ali's name") { siti.cloud.put(mapOf("${At.jam(g, "ali")}/queue/x" to Slot(song("x"), "ali").tree())) }; t.move(t.queue.value[2].key, 1); h.queue.until { it[1].song.id == "c" }; assertEquals("still ali's", "ali", h.queue.value[1].slot.by)
    }

    @Test fun membersCannotTakeOverOrPretend() = runBlocking {
        val siti = Who("siti"); val abu = Who("abu"); val (ali, g) = gang(siti, abu); val c = ali.app.channels(g).until { it.isNotEmpty() }.keys.first(); val room = Room(ali.app, Place(g, c)); val k = room.say("asal")
        no("makes herself admin") { siti.app.setRole(g, "siti", Member.ADMIN) }; no("removes the owner") { siti.app.remove(g, "ali") }; no("removes another") { siti.cloud.put(mapOf("members/$g/abu" to null)) }
        no("changes the code") { siti.app.renewCode(g) }; no("makes a channel") { siti.app.addChannel(g, "x") }; no("renames another") { siti.cloud.put(mapOf("people/$g/abu" to Person("Bodoh").tree())) }
        no("pretends another is listening") { siti.cloud.put(mapOf("live/$g/abu" to Live(true).tree())) }
        no("writes under another's name") { siti.cloud.put(mapOf("chat/$g/$c/zz" to Msg("ali", text = "aku bodoh").tree().with("at" to Cloud.NOW))) }
        no("changes another's message") { Room(siti.app, Place(g, c)).edit(k, "lain") }; no("deletes it") { siti.cloud.put(mapOf("chat/$g/$c/$k" to null)) }
        no("a message from the future") { siti.cloud.put(mapOf("chat/$g/$c/zz" to Msg("siti", at = System.currentTimeMillis() + 9_999_999, text = "x").tree())) }
        no("a huge message") { siti.cloud.put(mapOf("chat/$g/$c/zz" to Msg("siti", text = "x".repeat(2001)).tree().with("at" to Cloud.NOW))) }
        no("reacts for another") { siti.cloud.put(mapOf("reacts/$g/$c/$k/🔥/abu" to JsonPrimitive(true))) }
        assertEquals("asal", room.one(k)?.text)
        // the owner may
        ali.app.setRole(g, "siti", Member.ADMIN); siti.app.addChannel(g, "baru"); no("an admin cannot touch the owner") { siti.cloud.put(mapOf("members/$g/ali" to null)) }; no("nor become one") { siti.app.setRole(g, "siti", Member.OWNER) }
        no("the owner cannot just vanish") { ali.app.leave(g) }
    }

    @Test fun whoWasTakenOutCannotComeBack() = runBlocking {
        val siti = Who("siti"); val (ali, g) = gang(siti); ali.app.remove(g, "siti"); siti.app.gangs.until { it?.isEmpty() == true }
        val code = ali.app.invite(g).first()!!; no("back with the new code") { siti.app.join(code) }; no("reads on") { siti.cloud.get("people/$g") }
        val abu = Who("abu"); assertEquals(g, abu.app.join(code)); abu.app.gangs.until { it?.containsKey(g) == true }; abu.app.leave(g); no("after leaving") { abu.cloud.get("people/$g") }; assertEquals("may come back with the code", g, Who("abu").app.join(code))
    }

    @Test fun everythingTheGangDoesIsAllowed() = runBlocking {
        val siti = Who("siti"); val (ali, g) = gang(siti); val c = ali.app.channels(g).until { it.isNotEmpty() }.keys.first(); val a = Room(ali.app, Place(g, c)); val s = Room(siti.app, Place(g, c))
        siti.app.introduce(Person("Siti Baru", bio = "hai")); siti.app.tell(song("x"), 0, true, Door.OPEN); assertEquals("x", ali.app.friends(g).until { l -> l.any { it.live.listening } }[0].live.song?.id)
        val k = s.say("hai", card = Card(song("y"))); a.react(k, "❤️", true); a.react(k, "❤️", false); s.edit(k, "hai!"); a.pin(a.messages(9).until { it.isNotEmpty() }[0], true); s.typing(); s.stoppedTyping(); a.read()
        val m = s.sayMedia(Room.VOICE, "AAAA", ms = 900); assertEquals("AAAA", a.media(m)); s.delete(s.messages(9).until { it.size == 2 }[1]); a.delete(a.messages(9).until { it.size == 1 }[0]); assertTrue(Inbox(ali.app).channels(g).first().last.isNotEmpty())
        val l = Lists(siti.app); l.share(mapOf("p" to ("P" to listOf(song("1"), song("2"))))); assertEquals(2, Lists(ali.app).songs(g, "siti", "p").size); l.share(emptyMap())
        val id = l.newGangList(g, "Bersama"); assertEquals(1, Lists(ali.app).addToGangList(g, id, listOf(song("1")))); l.renameGangList(g, id, "Lain"); l.deleteGangList(g, id); assertNull(ali.cloud.get("togetherSongs/$g/$id"))
        l.tellTaste(Taste(listOf(Taste.Liking("A", 1)))); assertEquals(1, Lists(ali.app).tastes(g).first().size); ali.app.renewCode(g); siti.app.leave(g); assertNull(ali.cloud.get("taste/$g/siti"))
    }

    @Test fun talksBetweenTwoStayBetweenThem() = runBlocking {
        val siti = Who("siti"); val abu = Who("abu"); val (ali, g) = gang(siti, abu); val p = Place.between(g, "ali", "siti"); val k = Room(ali.app, p).say("antara kita"); val pic = Room(ali.app, p).sayMedia(Room.PIC, "PIC")
        assertEquals("antara kita", Room(siti.app, p).one(k)?.text); Room(siti.app, p).react(k, "❤️", true); assertEquals("PIC", Room(siti.app, p).media(pic)); assertEquals(setOf("ali"), Inbox(siti.app).direct().first().last.keys)
        for (path in listOf("dms/ali_siti", "dms/ali_siti/$k", "dmMedia/ali_siti/$pic", "dmReacts/ali_siti", "dmLast/siti", "dmLast/ali")) no("abu reads $path") { abu.cloud.get(path) }
        no("abu writes there") { Room(abu.app, p).say("aku pun") }; no("abu in between") { abu.cloud.put(mapOf("dmLast/siti/ali" to Last(1, "ali", "tipu", g).tree())) }
    }

    @Test fun listeningTogether() = runBlocking {
        val siti = Who("siti"); val abu = Who("abu"); val (ali, g) = gang(siti, abu); val base = At.jam(g, "ali")
        // Each phone does its things on one thread, as in the app.
        fun jam(w: Who) = JamSession(w.app, g, "ali", FakeDeck(20), CoroutineScope(scope.coroutineContext + Dispatchers.Default.limitedParallelism(1)))
        ali.app.tell(song("a"), 0, true, Door.OPEN)
        val h = jam(ali); h.open(listOf(song("a"), song("b"), song("c")), 0, 0, true, true); val s = jam(siti); s.enter(); s.queue.until { it.size == 3 }; s.now.until { it != null }; h.people.until { it.size == 2 }
        s.add(listOf(song("w"))); h.queue.until { it.size == 4 }; s.next(); listOf(h, s).forEach { x -> x.now.until { n -> x.queue.value.firstOrNull { it.key == n?.entry }?.song?.id == "b" } }; s.cheer("🔥"); h.setFree(false); s.free.until { !it }; s.next(); h.votes.until { it == setOf("siti") }
        no("abu, not in it, skips") { abu.cloud.put(mapOf("$base/now" to JamNow("x").tree())) }; no("or queues") { abu.cloud.put(mapOf("$base/queue/x" to Slot(song("x"), "abu").tree())) }
        no("siti opens it to all") { siti.cloud.put(mapOf("$base/free" to JsonPrimitive(true))) }; no("siti ends it") { siti.cloud.put(mapOf(base to null)) }; no("siti brings abu") { siti.cloud.put(mapOf(At.jamPerson(g, "ali", "abu") to Cloud.NOW)) }

        ali.app.tell(song("a"), 9_000, true, Door.ASK); no("abu walks in unasked") { abu.cloud.put(mapOf(At.jamPerson(g, "ali", "abu") to Cloud.NOW)) }
        no("abu answers himself") { abu.cloud.put(mapOf(At.jamAsk(g, "ali", "abu") to j("yes"))) }; abu.cloud.put(mapOf(At.jamAsk(g, "ali", "abu") to j("?"))); no("siti answers for ali") { siti.cloud.put(mapOf(At.jamAsk(g, "ali", "abu") to j("yes"))) }
        ali.cloud.put(mapOf(At.jamAsk(g, "ali", "abu") to j("yes"))); jam(abu).enter(); h.people.until { it.size == 3 }; h.sendAway("abu"); h.people.until { it.size == 2 }; no("abu is back at once") { abu.cloud.put(mapOf(At.jamPerson(g, "ali", "abu") to Cloud.NOW)) }
        s.leave(); h.people.until { it.size == 1 }; h.leave(); assertNull(ali.cloud.get(base)); Unit
    }

    /** 4.1: everything around the queue, by the app's own code. */
    @Test fun moreThanAQueue() = runBlocking {
        val siti = Who("siti"); val abu = Who("abu"); val (ali, g) = gang(siti, abu); val base = At.jam(g, "ali")
        fun jam(w: Who) = JamSession(w.app, g, "ali", FakeDeck(20), CoroutineScope(scope.coroutineContext + Dispatchers.Default.limitedParallelism(1)))
        ali.app.tell(song("a"), 0, true, Door.OPEN); val h = jam(ali); h.open(listOf(song("a"), song("b"), song("c")), 0, 0, true, true); val s = jam(siti); s.enter(); s.queue.until { it.size == 3 }; h.people.until { it.size == 2 }
        h.extra.change { it.copy(name = "Malam", turn = 1, sing = true, fair = true) }; s.extra.set.until { it.name == "Malam" }; s.extra.say("hai semua"); h.extra.talk.until { it.size == 1 }
        val c = s.queue.value[2].key; s.extra.heart(c); h.queue.until { it[1].key == c }; h.next(); s.extra.turn.until { it.dj == "siti" }
        ali.cloud.put(mapOf("$base/quiz" to Quiz(1, 1, listOf("a", "b"), -1, Long.MAX_VALUE / 4).tree(), "$base/pick" to PickNext("e", listOf(song("x"))).tree())); s.extra.quiz.until { it != null }; s.extra.pick.until { it != null }; s.extra.answer(1); s.extra.choose(0); h.extra.answers.until { it.size == 1 }; h.extra.picks.until { it["siti"] == 0 }
        siti.cloud.put(mapOf("$base/sync/siti" to JsonPrimitive(12)))
        no("a second answer") { siti.cloud.put(mapOf("$base/answers/r1/siti" to JsonPrimitive(5))) }; no("for somebody else") { siti.cloud.put(mapOf("$base/answers/r1/ali" to JsonPrimitive(5))) }; no("siti changes the session") { siti.cloud.put(mapOf("$base/set" to JamSet("X").tree())) }; no("siti runs a quiz") { siti.cloud.put(mapOf("$base/quiz" to null)) }
        no("abu, not in it, talks") { abu.cloud.put(mapOf("$base/talk/k" to Talk("abu", "x", 1).tree())) }; no("abu takes the turn") { abu.cloud.put(mapOf("$base/turn" to Turn(dj = "abu").tree())) }; no("in another's name") { siti.cloud.put(mapOf("$base/talk/k" to Talk("ali", "x", 1).tree())) }; h.leave(); Unit
    }

    @Test fun whatElseAGangHas() = runBlocking {
        val siti = Who("siti"); val abu = Who("abu"); val (ali, g) = gang(siti, abu); val a = Circle(ali.app); val s = Circle(siti.app); val c = ali.app.channels(g).until { it.isNotEmpty() }.keys.first(); val p = Place(g, c); val out = Who("luar").cloud
        s.tellStatus("tengah masak"); a.status(g).until { it["siti"]?.text == "tengah masak" }; s.tellStatus(""); a.status(g).until { it.isEmpty() }
        val k = s.plan(g, "Album baharu", System.currentTimeMillis() + 3600_000); a.coming(g, k, true); s.plans(g).until { it[k]?.yes?.size == 2 }; no("abu calls it off") { Circle(abu.app).callOff(g, k) }; a.callOff(g, k); s.plans(g).until { it.isEmpty() }
        s.choose(g, song("d"), "sedap"); a.choose(g, song("e"), "lambat"); assertEquals("one a day, the first counts", "d", a.daily(g).until { it.isNotEmpty() }.values.single().song?.id); no("yesterday, in siti's name") { abu.cloud.put(mapOf("daily/$g/20200101" to Daily("siti", 1, song("z")).tree())) }
        repeat(Circle.MOMENTS + 2) { s.leave(g, "vid.eo#1", "🔥", 1000L * it) }; assertEquals("the oldest make room", Circle.MOMENTS, a.moments(g, "vid.eo#1").until { it.isNotEmpty() }.size); no("abu clears siti's") { val m = abu.cloud.get("moments/$g/videoxx") ; abu.cloud.put(mapOf("moments/$g/${Circle.safe("vid.eo#1")}/${(siti.cloud.get("moments/$g/${Circle.safe("vid.eo#1")}") as JsonObject).keys.first()}" to m)) }
        val r = Room(siti.app, p); val m = r.say("kasar"); Circle(abu.app).report(g, c, Said(m, r.one(m)!!)); val rep = a.reports(g).until { it.size == 1 }; no("siti reads who told") { siti.cloud.get("reports/$g") }; no("abu too") { abu.cloud.get("reports/$g") }; no("siti takes it away") { s.settle(g, rep.keys.first()) }; a.settle(g, rep.keys.first())
        s.haveRead(p); a.readers(p).until { "siti" in it }; no("read for ali") { siti.cloud.put(mapOf("reads/$g/$c/ali" to JsonPrimitive(1))) }; val dm = Place.between(g, "ali", "siti"); s.haveRead(dm); a.readers(dm).until { "siti" in it }; no("abu looks") { abu.cloud.get("dmReads/ali_siti") }
        val q = Room(ali.app, p).ask("Bila?", listOf("Jumaat", "Sabtu", "Jumaat")); val sq = r.messages(20).until { l -> l.any { it.key == q } }.first { it.key == q }; assertEquals(listOf("Jumaat", "Sabtu"), sq.msg.poll); r.vote(sq, 1); val v = r.messages(20).until { l -> l.first { it.key == q }.reacts["v1"]?.size == 1 }.first { it.key == q }; r.vote(v, 0); r.messages(20).until { l -> l.first { it.key == q }.reacts.keys == setOf("v0") }
        a.announce(g, c, true); siti.app.channels(g).until { it[c]?.only == true }; no("siti writes where only admins may") { r.say("hai") }; Room(ali.app, p).say("pengumuman"); r.react(q, "❤️", true); no("siti opens it") { s.announce(g, c, false) }; a.announce(g, c, false); r.say("boleh semula")
        for (x in listOf("status", "plans", "daily", "reports")) no("a stranger reads $x") { out.get("$x/$g") }; no("and moments") { out.get("moments/$g/videoxx") }
        s.tellStatus("sekali lagi"); siti.app.leave(g); assertNull(ali.cloud.get("status/$g/siti")); ali.app.erase(g); for (x in listOf("status", "plans", "daily", "reports", "moments", "reads")) assertNull(x, ownerReads("$x/$g"))
    }

    // ---------------------------------------------------------------- accounts

    private fun store(name: String) = com.mouara.music.account.RestStore("http://$HOST:$PORT", ns) { com.mouara.music.account.emulatorToken(ns, name) }
    private fun save(rev: Long, data: String = "AAAA", vararg more: Pair<String, JsonElement>) = JsonObject(mapOf("rev" to JsonPrimitive(rev), "at" to Cloud.NOW, "phone" to j("P"), "app" to JsonPrimitive(25), "data" to j(data)) + more)
    private suspend fun top(key: String, v: String) = assertEquals(200, OkHttpClient().newCall(Request.Builder().url("http://$HOST:$PORT/$key.json?ns=$ns").header("Authorization", "Bearer owner").put(v.toRequestBody()).build()).execute().use { it.code })

    @Test fun aSavedLibraryBelongsToOnePerson() = runBlocking {
        val ali = store("ali"); val at = "saves/ali/now"
        ali.put(mapOf("users/ali" to Person("Ali", bio = "hai").tree(), at to save(1))); assertEquals("Ali", ali.get("users/ali").read<Person>()?.name); assertEquals(JsonPrimitive(1), ali.get("$at/rev")); assertNull(ali.get("users/ali/nothing"))
        for (x in listOf(Who("siti").cloud, Who(null).cloud)) { for (p in listOf("users/ali", "users", "saves", "saves/ali", at, "$at/rev")) no("reads $p") { x.get(p) }; no("writes a library") { x.put(mapOf(at to save(2))) }; no("renames ali") { x.put(mapOf("users/ali" to Person("X").tree())) }; no("removes it") { x.put(mapOf(at to null)) } }
        no("the same number again") { ali.put(mapOf(at to save(1))) }; no("skips one") { ali.put(mapOf(at to save(3))) }; no("back to the start") { ali.put(mapOf(at to save(0))) }; ali.put(mapOf(at to save(2)))
        no("only the number") { ali.put(mapOf("$at/rev" to JsonPrimitive(3))) }; no("more than there is room for") { ali.put(mapOf(at to save(3, "A".repeat(700_001)))) }; ali.put(mapOf(at to save(3, "A".repeat(700_000))))
        no("something else beside it") { ali.put(mapOf("saves/ali/more" to j("x"))) }; no("or inside") { ali.put(mapOf(at to save(4, "A", "junk" to j("x")))) }; no("a made-up time") { ali.put(mapOf(at to JsonObject(save(4) + ("at" to JsonPrimitive(5))))) }; no("a picture that is too large") { ali.put(mapOf("users/ali" to Person("A", "A".repeat(60_001)).tree())) }
        top("full", "true"); ali.put(mapOf(at to save(4))); no("no new ones when it is full") { store("baru").put(mapOf("saves/baru/now" to save(1))) }; ali.put(mapOf(at to null, "users/ali" to null)); assertNull(ali.get(at))
    }

    /** The app's own code from one end to the other, against the real rules: two phones that write at the same moment. */
    @Test fun twoPhonesOneAccount() = runBlocking {
        val dirs = List(2) { java.nio.file.Files.createTempDirectory("k").toFile() }; val shelves = List(2) { com.mouara.music.account.MemoryShelf() }; val s = store("ali")
        val k = List(2) { com.mouara.music.account.Keeper(s, dirs[it], shelves[it], "P$it", 25) }
        try {
            shelves[0].like("x", "y"); k[0].sync("ali"); k[1].sync("ali"); assertEquals(shelves[0].now, shelves[1].now)
            shelves[0].like("a"); shelves[1].like("b"); shelves[1].unlike("y"); listOf(0, 1).map { i -> async { k[i].sync("ali") } }.forEach { it.await() }; k[0].sync("ali"); k[1].sync("ali")
            assertEquals(setOf("a", "b", "x"), shelves[0].liked.toSet()); assertEquals(shelves[0].now, shelves[1].now)
        } finally { dirs.forEach { it.deleteRecursively() } }
    }

    /** 4.1: the phones of an account, their queues and the older copies. */
    @Test fun phonesAndCopiesBelongToOnePerson() = runBlocking {
        com.mouara.music.account.Phones.name.value = "Telefon Ali"; val ali = store("ali"); val phones = com.mouara.music.account.Phones(ali); val siti = Who("siti").cloud
        ali.put(mapOf("users/ali" to Person("Ali").tree())); assertTrue("before anything is saved", phones.visit("ali", 1)); val me = com.mouara.music.account.Phones.id; val q = com.mouara.music.data.QueueShot(List(300) { song("s$it") }, 200, 5000, "Hujan")
        no("a queue without a library") { phones.tell("ali", q) }; ali.put(mapOf("saves/ali/now" to save(1))); phones.tell("ali", q)
        assertEquals("s200", phones.queue("ali", me)!!.let { it.songs[it.index].id }); assertEquals(5000L, phones.all("ali").single().stopped!!.pos)
        for (p in listOf("devices/ali", "devices/ali/$me", "queues/ali/$me", "copies/ali/a", "copiesAt/ali")) { no("reads $p") { siti.get(p) }; no("removes $p") { siti.put(mapOf(p to null)) } }; no("signs ali out") { siti.put(mapOf("devices/ali/$me/out" to JsonPrimitive(true))) }
        no("a name without end") { ali.put(mapOf("devices/ali/$me/name" to j("x".repeat(41)))) }; no("something else in it") { ali.put(mapOf("devices/ali/$me/junk" to j("x"))) }; no("a huge queue") { ali.put(mapOf("queues/ali/$me" to j("A".repeat(40_001)))) }; no("for a phone that is not there") { ali.put(mapOf("queues/ali/lain" to j("A"))) }
        val lib = com.mouara.music.data.LibraryData(liked = listOf(song("a")), likedAt = mapOf("a" to 1L)); val c = com.mouara.music.account.Copies(ali); repeat(5) { c.keep("ali", lib, force = true) }; assertEquals(3, c.all("ali").size); assertEquals("a", c.open("ali", "b")!!.liked.single().id)
        no("a fourth place") { ali.put(mapOf("copies/ali/d" to j("A"))) }; no("too large") { ali.put(mapOf("copies/ali/a" to j("A".repeat(200_001)))) }; no("a made-up time") { ali.put(mapOf("copiesAt/ali/a" to JsonObject(mapOf("at" to JsonPrimitive(5))))) }
        phones.sendAway("ali", me); assertEquals("told to leave", false, phones.visit("ali")); phones.leave("ali"); assertTrue(phones.visit("ali"))
        ali.put(phones.gone("ali") + c.gone("ali")); ali.put(mapOf("users/ali" to null, "saves/ali/now" to null, "quota/ali" to null)); for (p in listOf("devices/ali", "queues/ali", "copies/ali", "copiesAt/ali")) assertNull(p, ownerReads(p))
    }

    @Test fun onlySoManyPicturesADay() = runBlocking {
        val siti = Who("siti"); val (ali, g) = gang(siti); val c = ali.app.channels(g).until { it.isNotEmpty() }.keys.first(); val room = Room(siti.app, Place(g, c)); val day = System.currentTimeMillis().let { it - it % 86_400_000 }
        fun pic(by: String) = JsonObject(mapOf("by" to j(by), "data" to j("AAAA")))
        fun share(n: Int, key: String, d: Long = day) = JsonObject(mapOf("day" to JsonPrimitive(d), "used" to JsonPrimitive(n), "key" to j(key)))
        no("uncounted") { siti.cloud.put(mapOf("media/$g/$c/k1" to pic("siti"))) }; room.sayMedia(Room.PIC, "AAAA"); val k = room.sayMedia(Room.PIC, "BBBB")
        no("with the last one's count") { siti.cloud.put(mapOf("media/$g/$c/k1" to pic("siti"))) }; no("two on one count") { siti.cloud.put(mapOf("quota/siti" to share(3, "k1"), "media/$g/$c/k1" to pic("siti"), "media/$g/$c/k2" to pic("siti"))) }
        no("counts backwards") { siti.cloud.put(mapOf("quota/siti" to share(1, "k1"), "media/$g/$c/k1" to pic("siti"))) }; no("tomorrow already") { siti.cloud.put(mapOf("quota/siti" to share(1, "k1", day + 86_400_000), "media/$g/$c/k1" to pic("siti"))) }; no("ali's count") { siti.cloud.put(mapOf("quota/ali" to share(1, "k1"))) }
        top("quota/siti", share(Room.A_DAY - 1, "z").toString()); room.sayMedia(Room.PIC, "CCCC"); no("one more than allowed") { siti.cloud.put(mapOf("quota/siti" to share(Room.A_DAY + 1, "k1"), "media/$g/$c/k1" to pic("siti"))) }
        try { room.sayMedia(Room.PIC, "DDDD"); fail() } catch (e: CloudError) { assertEquals(CloudError.Kind.Full, e.kind) }; room.say("teks masih boleh"); Room(ali.app, Place.between(g, "ali", "siti")).sayMedia(Room.VOICE, "AAAA"); siti.cloud.put(mapOf("media/$g/$c/$k" to null))
        top("full", "true"); no("none at all when it is full") { Room(ali.app, Place(g, c)).sayMedia(Room.PIC, "EEEE") }
    }

    @Test fun aGangIsHandedOverOrEnded() = runBlocking {
        val siti = Who("siti"); val abu = Who("abu"); val (ali, g) = gang(siti, abu); val c = ali.app.channels(g).until { it.isNotEmpty() }.keys.first(); Room(siti.app, Place(g, c)).say("hai"); val code = ali.app.invite(g).first()!!
        fun over(to: String, role: String = Member.OWNER, mine: String = Member.ADMIN) = mapOf("gangs/$g/owner" to j(to), "members/$g/$to/role" to j(role), "members/$g/ali/role" to j(mine))
        no("siti takes it") { siti.app.handOver(g, "siti") }; no("siti gives it away") { siti.app.handOver(g, "abu") }; no("siti ends it") { siti.app.erase(g) }; no("to a stranger") { ali.cloud.put(over("mallory")) }; no("two owners") { ali.cloud.put(over("siti", mine = Member.OWNER)) }; no("without a role") { ali.cloud.put(over("siti", Member.MEMBER)) }
        no("the owner makes a second one") { ali.app.setRole(g, "siti", Member.OWNER) }; no("ends only the talk") { ali.cloud.put(mapOf("chat/$g" to null)) }; no("or the members") { ali.cloud.put(mapOf("members/$g" to null)) }
        ali.app.handOver(g, "siti"); no("no longer ali's") { ali.app.erase(g) }; ali.app.leave(g); siti.app.renewCode(g); siti.app.erase(g); abu.app.gangs.until { it?.isEmpty() == true }
        for (p in At.whole) assertNull(p, ownerReads("$p/$g")); assertNull(ownerReads("invites/$code")); assertNull(ownerReads("invites")); assertNull(ownerReads("mine"))
    }
    private fun ownerReads(p: String): String? = OkHttpClient().newCall(Request.Builder().url("http://$HOST:$PORT/$p.json?ns=$ns").header("Authorization", "Bearer owner").build()).execute().use { r -> r.body.string().trim().takeUnless { it == "null" } }

    /** Deleting the account: nothing with their name on it is left, and the friends keep their gang. */
    @Test fun theAccountGoes() = runBlocking {
        val siti = Who("siti"); val abu = Who("abu"); val (ali, g) = gang(siti, abu); val c = ali.app.channels(g).until { it.isNotEmpty() }.keys.first(); ali.app.setRole(g, "abu", Member.ADMIN)
        val alone = ali.app.create("Sendiri", 0, listOf("a")); ali.app.gangs.until { it?.size == 2 }; val room = Room(ali.app, Place(g, c)); val pic = room.sayMedia(Room.PIC, "PIC"); val k = room.say("selamat tinggal"); Room(ali.app, Place.between(g, "ali", "siti")).say("hai"); room.read()
        ali.app.tell(song("a"), 0, true, Door.OPEN); Lists(ali.app).share(mapOf("p" to ("P" to listOf(song("1"))))); ali.app.vanish()
        val s = store("ali"); s.put(mapOf("users/ali" to null, "saves/ali/now" to null, "quota/ali" to null))
        for (p in listOf("mine/ali", "members/$g/ali", "people/$g/ali", "live/$g/ali", "lists/$g/ali", "listSongs/$g/ali", "taste/$g/ali", "seen/ali", "dmLast/ali", "quota/ali", "users/ali", "myMedia/ali", "media/$g/$c/$pic", "gangs/$alone", "members/$alone", "channels/$alone")) assertNull(p, ownerReads(p))
        assertEquals("abu was an admin", "abu", siti.app.gangs.until { it?.get(g)?.owner == "abu" }!!.getValue(g).owner); assertEquals("selamat tinggal", Room(siti.app, Place(g, c)).one(k)?.text); abu.app.addChannel(g, "terus"); Unit
    }
}
