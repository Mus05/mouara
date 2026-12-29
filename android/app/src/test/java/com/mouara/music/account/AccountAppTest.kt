package com.mouara.music.account

import android.os.Looper
import com.mouara.music.App
import com.mouara.music.core.Eco
import com.mouara.music.core.Fx
import com.mouara.music.core.Phone
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.geng.CloudError
import com.mouara.music.geng.GengPrefs
import com.mouara.music.geng.Person
import com.mouara.music.geng.read
import com.mouara.music.geng.song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.Duration

/** The account in the app itself: its real library, its real settings, and a made-up server. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountAppTest {
    private val id = MemoryIdentity(); private val store = MemoryStore(); private lateinit var dir: File
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun wait(what: String, ok: () -> Boolean) { repeat(500) { if (ok()) return; idle(10); Thread.sleep(8) }; throw AssertionError("never: $what; ${Saver.state.value}") }
    private fun doing(block: suspend () -> Unit) { val d = CoroutineScope(Dispatchers.Main).async { runCatching { block() } }; wait("done") { d.isCompleted }; d.getCompleted().getOrThrow() }
    private fun at(p: String) = store.server.at(store.server.root.value, p)
    private fun kept() = (at("saves/${id.uid.value}/now/data") as? kotlinx.serialization.json.JsonPrimitive)?.content?.let { Pack.read(it) }

    @Before fun start() {
        dir = Files.createTempDirectory("acc").toFile(); Eco.mode.value = "off"; Library.replaceAll(LibraryData()); GengPrefs.forget(); Prefs.theme.value = "system"
        Account.use(id, store, dir, App.scope)
    }
    @After fun stop() { dir.deleteRecursively() }

    @Test fun fromSigningUpToANewPhone() {
        assertEquals(Account.State.SignedOut, Account.state.value)
        Library.setLiked(song("a"), true); val p = Library.createPlaylist("Hujan", listOf(song("a"), song("b"))); Prefs.theme.value = "dark"; Prefs.glassLevel.value = "blur"
        doing { Account.signUp(" Mus ", 3, "mus@example.com", "rahsia-betul") }
        assertEquals(Account.State.In, Account.state.value); assertEquals(Person("Mus", tone = 3), at("users/user1").read<Person>()); wait("saved") { Saver.state.value.at > 0 }
        assertEquals(listOf("a"), kept()!!.library.liked.map { it.id }); assertEquals("dark", kept()!!.prefs["theme"]); assertFalse("what depends on the phone stays on it", "glass_level" in kept()!!.prefs); assertTrue("no sign-ins of other services", kept()!!.prefs.keys.none { "cookie" in it || "token" in it || it == "sp_dc" })

        Library.setLiked(song("c"), true); idle(5000); val w = store.writes; assertEquals("not at every touch", w, store.writes); idle(16_000); wait("the like arrives") { kept()!!.library.liked.map { it.id } == listOf("c", "a") }
        Prefs.lyricsSize.value = 41f; idle(21_000); wait("so does a setting") { kept()!!.prefs["lyrics_size"] == "41.0" }
        val n = store.writes; Library.logPlay(song("a"), 90_000); idle(60_000); assertEquals("a song played can wait", n, store.writes); idle(31 * 60_000L); wait("but not for ever") { kept()!!.library.history.size == 1 }

        doing { Account.signOut(true) }; assertEquals(Account.State.SignedOut, Account.state.value); assertTrue(Library.data.value.liked.isEmpty()); assertEquals("", GengPrefs.name.value)
        val quiet = store.reads + store.writes; Library.setLiked(song("z"), true); Library.setLiked(song("z"), false); idle(40 * 60_000L); assertEquals("signed out nothing is sent", quiet, store.reads + store.writes)
        Prefs.theme.value = "light"; Prefs.lyricsSize.value = 30f
        doing { Account.signIn("mus@example.com", "rahsia-betul") }; wait("everything is back") { Library.data.value.liked.map { it.id } == listOf("c", "a") }
        assertEquals("Mus", GengPrefs.name.value); assertEquals(listOf("a", "b"), Library.playlist(p.id)!!.songs.map { it.id }); assertEquals(1, Library.data.value.history.size); wait("settings too") { Prefs.theme.value == "dark" && Prefs.lyricsSize.value == 41f }; assertEquals("this phone's own", "blur", Prefs.glassLevel.value)
    }

    @Test fun signingOutAndKeepingTheSongsDoesNotDoubleAnything() {
        Library.logPlay(song("a"), 60_000); Library.setLiked(song("a"), true)
        doing { Account.signUp("Mus", 0, "m@example.com", "rahsia-betul") }; wait("saved") { Saver.state.value.at > 0 }
        repeat(3) { doing { Account.signOut(false) }; assertEquals(1, Library.data.value.liked.size); doing { Account.signIn("m@example.com", "rahsia-betul") }; wait("again") { Saver.state.value.at > 0 && !Saver.state.value.working }; assertNull("no question: it is the same library", Saver.state.value.ask) }
        assertEquals(60_000L, Library.data.value.stats.totalMs); assertEquals(60_000L, kept()!!.library.stats.totalMs)
    }

    @Test fun whatIsTypedWrong() {
        fun kind(b: suspend () -> Unit) = try { doing(b); null } catch (e: CloudError) { e.kind }
        assertEquals(CloudError.Kind.BadMail, kind { Account.signUp("A", 0, "bukan emel", "rahsia-betul") }); assertEquals(CloudError.Kind.Weak, kind { Account.signUp("A", 0, "a@example.com", "pendek") })
        doing { Account.signUp("A", 0, "a@example.com", "rahsia-betul") }; doing { Account.signOut(false) }
        assertEquals(CloudError.Kind.Taken, kind { Account.signUp("B", 0, "a@example.com", "lain-lagi-ni") }); assertEquals(CloudError.Kind.WrongLogin, kind { Account.signIn("a@example.com", "salah-salah") }); assertEquals(CloudError.Kind.WrongLogin, kind { Account.signIn("tiada@example.com", "salah-salah") })
        assertEquals(Account.State.SignedOut, Account.state.value)
    }

    @Test fun offlineItWaitsAndTriesAgain() {
        doing { Account.signUp("A", 0, "a@example.com", "rahsia-betul") }; wait("saved") { Saver.state.value.at > 0 }
        store.online = false; Library.setLiked(song("x"), true); idle(21_000); wait("says so") { Saver.state.value.problem == Saver.Problem.Offline }; assertEquals("nothing is lost here", 1, Library.data.value.liked.size)
        store.online = true; idle(5 * 60_000L + 2000); wait("by itself") { Saver.state.value.problem == null && kept()!!.library.liked.size == 1 }
    }

    @Test fun deletingLeavesNothingOnTheServerAndTheSongsHere() {
        Library.setLiked(song("a"), true); doing { Account.signUp("A", 0, "a@example.com", "rahsia-betul") }; wait("saved") { Saver.state.value.at > 0 }
        try { doing { Account.delete() }; throw AssertionError("without confirming") } catch (e: CloudError) { assertEquals(CloudError.Kind.Stale, e.kind) }
        doing { id.confirm("rahsia-betul"); Account.delete() }; assertTrue(store.server.root.value.toString(), store.server.root.value.isEmpty()); assertEquals(Account.State.SignedOut, Account.state.value); assertEquals(1, Library.data.value.liked.size)
        assertTrue("nor on the phone", dir.listFiles().orEmpty().isEmpty())
    }

    /** What rests while saving battery, in the app's own switches. */
    @Test fun savingBatteryCalmsTheApp() {
        Phone.charging.value = false; Phone.saver.value = false; Phone.battery.value = 60; Eco.mode.value = "auto"; Eco.below.value = 20; idle(50)
        assertFalse(Eco.on.value); assertFalse(Fx.calm.value); Phone.battery.value = 20; idle(50); assertTrue(Eco.on.value); assertTrue(Fx.calm.value); assertTrue(Eco.quiet)
        Fx.ecoBattery.value = false; idle(50); assertFalse("chosen to keep the effects", Fx.calm.value); Fx.ecoBattery.value = true; Phone.charging.value = true; idle(50); assertFalse(Eco.on.value); assertFalse(Fx.calm.value)
        Phone.charging.value = false; Eco.mode.value = "off"; idle(50); assertFalse(Eco.on.value)
    }
}
