package com.mouara.music.geng

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.Socket
import java.time.Duration

/**
 * [FireCloud] itself: Google's own Android library talking to the database emulator on this PC, never to the real project.
 * Two phones on one database. Skipped (and says so) without the emulator, like [RulesTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FireCloudTest {
    private val ns = "fire-${System.nanoTime()}"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var a: FireCloud
    private lateinit var b: FireCloud

    private fun rules(json: String) = assertEquals(200, OkHttpClient().newCall(Request.Builder().url("http://127.0.0.1:9017/.settings/rules.json?ns=$ns").header("Authorization", "Bearer owner").put(json.toRequestBody()).build()).execute().use { it.code })

    @Before fun start() {
        val up = runCatching { Socket().use { it.connect(InetSocketAddress("127.0.0.1", 9017), 400) } }.isSuccess
        if (!up) println("FireCloudTest SKIPPED: no database emulator on port 9017")
        assumeTrue(up)
        rules("""{"rules":{"shut":{".read":false,".write":false},"$ any":{".read":true,".write":true}}}""".replace("$ any", "\$any"))
        a = FireCloud.local(ApplicationProvider.getApplicationContext(), "127.0.0.1", 9017, ns, "a"); b = FireCloud.local(ApplicationProvider.getApplicationContext(), "127.0.0.1", 9017, ns, "b")
        wait("both online") { a.online.value && b.online.value }
    }
    @After fun stop() { scope.cancel(); if (::a.isInitialized) { a.line(false); b.line(false) } }

    /** Firebase answers on the main thread, which stands still in a test unless it is moved. */
    private fun wait(what: String, ok: () -> Boolean) { repeat(700) { if (ok()) return; shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(5)); Thread.sleep(8) }; throw AssertionError("never: $what") }
    private fun <T> doing(block: suspend () -> T): T { val d = scope.async { runCatching { block() } }; wait("an answer") { d.isCompleted }; return d.getCompleted().getOrThrow() }
    private fun denied(block: suspend () -> Unit) { val e = runCatching { doing(block) }.exceptionOrNull(); assertEquals("$e", CloudError.Kind.Denied, (e as? CloudError)?.kind) }

    @Test fun writesReadsAndTheServersClock() {
        val s = Song("x", "Lagu", listOf(ArtistRef("A"), ArtistRef("B", "id")), durationSec = 200)
        doing { a.put(mapOf("t/song" to s.tree(), "t/at" to Cloud.NOW, "t/on" to JsonPrimitive(true), "t/rank" to JsonPrimitive(1500.5), "t/ratio" to Msg(ratio = 1f).tree())) }
        val t = doing { b.get("t") } as JsonObject
        assertEquals("lists come back as lists", s, t["song"].read<Song>()); assertEquals(1500.5, t["rank"].read<Double>()!!, 0.0); assertEquals(true, t["on"].read<Boolean>()); assertEquals(1f, t["ratio"].read<Msg>()!!.ratio, 0f)
        assertTrue("the server's time", kotlin.math.abs(t["at"].read<Long>()!! - a.now()) < 5000)
        doing { a.put(mapOf("t/song" to null, "t/on" to null)) }; assertEquals(setOf("at", "rank", "ratio"), (doing { b.get("t") } as JsonObject).keys); assertNull(doing { b.get("nothing/here") })
    }

    @Test fun changesReachTheOtherPhone() {
        val seen = MutableStateFlow<JsonElement?>(JsonPrimitive("not yet")); scope.launch { b.watch("w/x").collect { seen.value = it } }
        wait("nothing there") { seen.value == null }; doing { a.put(mapOf("w/x" to JsonPrimitive("hai"))) }; wait("hai") { seen.value == JsonPrimitive("hai") }
        doing { a.put(mapOf("w/x" to null)) }; wait("gone again") { seen.value == null }
    }

    @Test fun theLastOnesAndTheOnesBefore() {
        val k = (1..7).map { a.newKey() }; assertEquals("later keys sort later", k.sorted(), k); doing { a.put(k.mapIndexed { i, x -> "l/$x" to JsonPrimitive("m$i") }.toMap()) }
        assertEquals(listOf("m4", "m5", "m6"), doing { b.tail("l", 3).first { it.size == 3 } }.map { it.value.read<String>() })
        assertEquals(listOf("m2", "m3"), doing { b.before("l", k[4], 2) }.map { it.value.read<String>() }); assertTrue(doing { b.tail("empty", 3).first() }.isEmpty())
    }

    /** The heart of listening together: a song is only skipped once, whoever presses and however late they hear of it. */
    @Test fun changingWhatOthersChangeToo() {
        doing { a.put(mapOf("j/now" to JamNow("one", 0, 0, true, "a").tree())) }
        fun skip(c: FireCloud, from: String, to: String) = scope.async { c.change("j/now") { e -> e.read<JamNow>()?.takeIf { it.entry == from }?.copy(entry = to)?.tree() } }
        val r = listOf(skip(a, "one", "two"), skip(b, "one", "three")); wait("both answered") { r.all { it.isCompleted } }
        assertEquals("one of the two counts", 1, r.count { it.getCompleted() }); val now = doing { a.get("j/now") }.read<JamNow>()!!.entry; assertEquals(if (r[0].getCompleted()) "two" else "three", now)
        assertFalse("too late", skip(b, "one", "four").let { d -> wait("answered") { d.isCompleted }; d.getCompleted() }); assertEquals(now, doing { b.get("j/now") }.read<JamNow>()!!.entry)
        assertFalse("nothing there to change", doing { b.change("j/none") { e -> e } }); assertNull(doing { a.get("j/none") })
        val add = (1..12).map { i -> scope.async { (if (i % 2 == 0) a else b).change("j/n") { e -> JsonPrimitive((e.read<Long>() ?: 0) + 1) } } }; wait("all counted") { add.all { it.isCompleted } }; assertEquals(12L, doing { a.get("j/n") }.read<Long>())
    }

    @Test fun whoDropsOffIsWrittenOffByTheServer() {
        doing { b.put(mapOf("p/b" to JsonPrimitive("here"), "p/c" to JsonPrimitive("here"))) }; b.whenGone(mapOf("p/b" to JsonObject(mapOf("on" to JsonPrimitive(false), "seen" to Cloud.NOW)), "p/c" to null)); b.whenGone(mapOf("p/keep" to JsonPrimitive("no"))); b.forgetWhenGone(listOf("p/keep"))
        doing { b.get("p") }; b.line(false); wait("offline") { !b.online.value }
        val p = doing { a.watch("p").first { ((it as? JsonObject)?.get("b") as? JsonObject)?.get("seen") != null } } as JsonObject; assertNull(p["c"]); assertNull("what was taken back", p["keep"])
        b.line(true); wait("back") { b.online.value }; doing { b.put(mapOf("p/b" to JsonPrimitive("again"))) }; assertEquals(JsonPrimitive("again"), doing { a.get("p/b") })
    }

    @Test fun aNoIsToldAsANo() {
        denied { a.put(mapOf("shut/x" to JsonPrimitive(1))) }; denied { a.get("shut/x") }; denied { a.watch("shut/x").first() }; denied { a.tail("shut", 3).first() }; denied { a.change("shut/x") { JsonPrimitive(1) } }
        assertNull("a screen just shows nothing", doing { a.watch("shut/x").orNull().first() })
    }
}
