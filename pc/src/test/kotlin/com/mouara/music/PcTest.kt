package com.mouara.music

import com.mouara.music.backup.Backup
import com.mouara.music.core.Lang
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.core.Release
import com.mouara.music.core.Updater
import com.mouara.music.core.Updater.Problem
import com.mouara.music.core.Updater.State
import com.mouara.music.data.Library
import com.mouara.music.playback.AudioEngine
import com.mouara.music.playback.AudioFx
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.Quality
import com.mouara.music.playback.Spectrum
import com.mouara.music.remote.RemoteServer
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import kotlin.math.PI
import kotlin.math.sin

/** What Mouara PC 2.2.1 took over from the phone app, plus the parts that only exist here. No window needed. */
class PcTest {
    private val dir = File(System.getProperty("java.io.tmpdir"), "mouara-pc-test-" + System.nanoTime()).apply { mkdirs() }
    private val bytes = ByteArray(300_000) { (it * 31 % 251).toByte() }.also { it[0] = 'M'.code.toByte(); it[1] = 'Z'.code.toByte() }
    private val sum = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private var server: ServerSocket? = null

    @Before fun start() {
        System.setProperty("mouara.mute", "true"); System.setProperty("mouara.data", dir.path); System.setProperty("mouara.cache", File(dir, "cache").path)
        Prefs.init(File(dir, "settings-" + System.nanoTime() + ".json")); Library.init(dir)
    }
    @After fun stop() { server?.close(); RemoteServer.stop(); Updater.folder().deleteRecursively() }

    private fun release(v: String = "9.9") = Release(v, bytes.size.toLong(), "https://example.com/M.exe", sum, Release.Notes(listOf("Satu"), listOf("One")))

    @Test fun versions() {
        assertTrue(Updater.newer("2.2.1", "2.2")); assertTrue(Updater.newer("2.10", "2.9.9")); assertTrue(Updater.newer("3", "2.2.1"))
        assertFalse(Updater.newer("2.2.1", "2.2.1")); assertFalse(Updater.newer("2.2", "2.2.0")); assertFalse(Updater.newer("1.0.3", "2.2.1"))
        assertNull("nothing odd may reach a file name", Updater.number("../2.3")); assertFalse(Updater.newer("abc", "1"))
    }

    @Test fun readsTheWindowsPart() {
        val r = Updater.parse("""{"android":{"version":"5.0"},"windows":{"version":"2.3","size":10,"url":"","sha256":"$sum"}}""")!!
        assertEquals("2.3", r.version); assertFalse("no file yet", r.downloadable); assertEquals("old notes-less files work", emptyList<String>(), r.news)
        assertNull(Updater.parse("<html>")); assertNull(Updater.parse("""{"android":{"version":"5.0"}}"""))
    }

    @Test fun decides() {
        assertEquals(State.Latest, Updater.decide(release("2.2.1"), "2.2.1"))
        assertEquals(State.Latest, Updater.decide(release().copy(url = ""), "2.2.1"))
        assertEquals(State.Available(release()), Updater.decide(release(), "2.2.1"))
        val f = Updater.fileFor(release()).apply { writeBytes(bytes) }
        assertEquals(State.Ready(release(), f), Updater.decide(release(), "2.2.1"))
        f.writeBytes(ByteArray(bytes.size)); assertEquals("damaged since", State.Available(release()), Updater.decide(release(), "2.2.1"))
    }

    @Test fun downloadsOnlyTheRightFile() = runBlocking {
        val s = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")); server = s
        kotlin.concurrent.thread(isDaemon = true) { while (!s.isClosed) runCatching { s.accept().use { c ->
            val r = c.getInputStream().bufferedReader(); while (!r.readLine().isNullOrEmpty()) Unit
            c.getOutputStream().run { write("HTTP/1.1 200 OK\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(bytes); flush() }
        } } }
        val url = "http://127.0.0.1:${s.localPort}/"; val to = File(Updater.folder(), "t")
        Updater.fetch(release().copy(url = url), to) {}; assertTrue(to.readBytes().contentEquals(bytes))
        val p = try { Updater.fetch(release().copy(url = url, sha256 = "0".repeat(64)), to) {}; null } catch (e: Updater.UpdateError) { e.problem }
        assertEquals(Problem.WrongFile, p)
    }

    @Test fun liveWebsite() {
        val r = Updater.parse(Net.get("https://mouara.pages.dev/version.json")!!)
        println("live windows: ${r?.version}, downloadable ${r?.downloadable}"); assertNotNull(r)
    }

    /** A backup made by the phone app: its sound must arrive here, and what only the phone knows must not hurt. */
    @Test fun phoneBackup() {
        val bands = "5.0,4.0,2.5,0.5,-1.5,-1.0,1.0,3.0,4.0,4.5"
        val json = """{"app":"Mouara","format":1,"version":"2.2.1","prefs":{"sound_style":"Spatial","fx_space":"dome","fx_space_amount":"78","eq_enabled":"true","eq_bands10":"$bands","eq_preset":"Rock",
            "eq_saved":"[{\"name\":\"Kereta aku\",\"bands\":[1,2,3,4,5,6,7,8,9,10]}]","quality":"balanced","isl2_on":"true","language":"ms"},"library":{}}"""
        assertTrue(Backup.restore(json).isSuccess)
        assertEquals(listOf(5f, 4f, 2.5f, 0.5f, -1.5f, -1f, 1f, 3f, 4f, 4.5f), AudioFx.levels.value)
        assertEquals("Kereta aku", AudioFx.saved.value.single().name); assertTrue(Lang.ms)
        val t = PlayerConn.engine.sound.target
        assertEquals("dome", t.space); assertEquals(0.78f, t.spaceAmount, 0.001f); assertEquals(5f, t.bands[0]); assertTrue(t.on)
        assertEquals("AAC is not for this engine", "Best", Quality.current().name)
        // And back again: nothing the phone has may get lost here.
        assertTrue(bands in Backup.toJson()); assertTrue("\"quality\":\"balanced\"" in Backup.toJson().replace(" ", ""))
    }

    @Test fun spectrumFollowsTheMusic() {
        Spectrum.watching = 1; Spectrum.reset()
        val n = AudioEngine.RATE; val x = FloatArray(n * 2) { val i = it / 2; (0.5 * sin(2 * PI * (if (i < n / 2) 100.0 else 5000.0) * i / n)).toFloat() }
        Spectrum.feed(x, n, 0)
        val v = FloatArray(Spectrum.BARS)
        assertTrue(Spectrum.read(v, true, 300_000)); val low = v.indices.maxBy { v[it] }
        assertTrue(Spectrum.read(v, true, 900_000)); val high = v.indices.maxBy { v[it] }
        println("100 Hz -> bar $low, 5 kHz -> bar $high"); assertTrue(low < 8 && high > 20)
        assertFalse("silent when paused", Spectrum.read(v, false, 300_000)); Spectrum.watching = 0
    }

    @Test fun remoteNeedsTheKey() {
        val link = RemoteServer.start() ?: return println("no network on this PC, skipped")
        val base = link.substringBefore("/?").replace(Regex("//[^:/]+"), "//127.0.0.1"); val key = link.substringAfter("k=")
        assertNull("no key", Net.get("$base/api/state")); assertNull("wrong key", Net.get("$base/api/state?k=zzzzzzzzzz"))
        val s = Net.get("$base/api/state?k=$key")!!; println(s.take(160)); assertTrue("\"ok\":true" in s)
        assertTrue("<html" in Net.get("$base/?k=$key")!!.lowercase())
        Net.get("$base/api/cmd?k=$key&c=volume&v=0.4"); assertEquals(0.4f, Prefs.volume.value, 0.001f)
        val old = key; RemoteServer.start(freshKey = true)
        val now = RemoteServer.link.value!!.substringBefore("/?").replace(Regex("//[^:/]+"), "//127.0.0.1")
        assertNull("old key is dead", Net.get("$now/api/state?k=$old"))
    }

    @Test fun pagesKeepTheirPlace() {
        Nav.select(Tab.Library); Nav.push(Route.Settings); Nav.select(Tab.Home)
        assertTrue(Nav.pageKey(Tab.Library, 2, Route.Settings) in Nav.openPages())
        Nav.select(Tab.Library); Nav.pop(); assertFalse(Nav.pageKey(Tab.Library, 2, Route.Settings) in Nav.openPages())
    }
}
