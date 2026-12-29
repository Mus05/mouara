package com.mouara.music

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.mouara.music.core.Lang
import com.mouara.music.core.Prefs
import com.mouara.music.core.Release
import com.mouara.music.core.Updater
import com.mouara.music.core.Updater.Problem
import com.mouara.music.core.Updater.State
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.components.OverlayHost
import com.mouara.music.ui.settings.updateSheet
import com.mouara.music.ui.theme.M
import com.mouara.music.ui.theme.MouaraTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-port-xhdpi")
class UpdaterTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val out = File(System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara/shots").apply { mkdirs() }
    private val bytes = ByteArray(700_000) { (it * 31 % 251).toByte() }
    private val sum = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private var server: ServerSocket? = null

    private fun release(code: Int = 99) = Release("9.9", code, bytes.size.toLong(), "https://example.com/Mouara.apk", sum,
        Release.Notes(listOf("Update terus dari dalam app", "Mod memandu lebih kemas"), listOf("Updates from inside the app")))

    @Before fun start() { rule.mainClock.autoAdvance = false; Prefs.language.value = "ms"; Lang.load(); Updater.preview(State.Idle) }
    @After fun stop() { server?.close(); while (Overlay.dismissTop()) Unit; Updater.preview(State.Idle); Updater.folder().deleteRecursively() }

    private fun serve(status: Int, body: ByteArray): String {
        val s = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")); server = s
        kotlin.concurrent.thread(isDaemon = true) {
            while (!s.isClosed) runCatching {
                s.accept().use { c ->
                    val r = c.getInputStream().bufferedReader(); while (!r.readLine().isNullOrEmpty()) Unit
                    c.getOutputStream().run { write("HTTP/1.1 $status X\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush() }
                }
            }
        }
        return "http://127.0.0.1:${s.localPort}/a.apk"
    }

    @Test fun readsTheWebsite() {
        val json = """{"source":"x","android":{"version":"2.3","versionCode":16,"date":"2027-01-01","size":10,"url":"","sha256":"$sum","notes":{"ms":["Satu"],"en":["One"]}},"windows":{"version":"1.0.3"}}"""
        val r = Updater.parse(json)!!
        assertEquals(16, r.versionCode); assertEquals(listOf("Satu"), r.news); assertFalse("no file yet", r.downloadable)
        assertNull(Updater.parse("<html>Not found</html>")); assertNull(Updater.parse("{}")); assertNull(Updater.parse("""{"android":{"version":"2.3"}}"""))
    }

    @Test fun onlyProvableFiles() {
        assertTrue(release().downloadable)
        assertFalse(release().copy(url = "http://example.com/a.apk").downloadable)
        assertFalse(release().copy(sha256 = "abc").downloadable)
        assertFalse(release().copy(size = 0).downloadable)
        assertFalse(release().copy(size = Updater.MAX_SIZE + 1).downloadable)
    }

    @Test fun decides() {
        assertEquals(State.Latest, Updater.decide(release(15), 15))
        assertEquals("never an older one", State.Latest, Updater.decide(release(14), 15))
        assertEquals("newer but not published", State.Latest, Updater.decide(release(16).copy(url = ""), 15))
        assertEquals(State.Available(release(16)), Updater.decide(release(16), 15))
        val f = Updater.fileFor(release(16)); f.writeBytes(bytes)
        assertEquals("already downloaded", State.Ready(release(16), f), Updater.decide(release(16), 15))
        f.writeBytes(ByteArray(bytes.size))
        assertEquals("damaged since", State.Available(release(16)), Updater.decide(release(16), 15)); assertFalse(f.exists())
        f.writeBytes(bytes); Updater.decide(release(16), 16)
        assertFalse("tidied after updating", f.exists())
    }

    @Test fun downloadsAndChecks() = runBlocking {
        val url = serve(200, bytes); val to = File(Updater.folder(), "t"); val seen = ArrayList<Float>()
        Updater.fetch(release().copy(url = url), to) { seen += it }
        assertTrue(to.readBytes().contentEquals(bytes)); assertEquals(1f, seen.last()); assertEquals(seen.sorted(), seen)
        suspend fun fails(r: Release): Problem? = try { Updater.fetch(r, to) {}; null } catch (e: Updater.UpdateError) { e.problem }
        assertEquals("another file", Problem.WrongFile, fails(release().copy(url = url, sha256 = "0".repeat(64))))
        assertEquals("too long", Problem.WrongFile, fails(release().copy(url = url, size = 1000)))
        assertEquals("too short", Problem.WrongFile, fails(release().copy(url = url, size = bytes.size + 5L)))
    }

    @Test fun missingFile() = runBlocking {
        val url = serve(404, ByteArray(3))
        val p = try { Updater.fetch(release().copy(url = url), File(Updater.folder(), "t")) {}; null } catch (e: Updater.UpdateError) { e.problem }
        assertEquals(Problem.Broken, p)
    }

    /** FileProvider itself cannot match paths with backslashes, so on the PC its settings are checked instead. */
    @Test fun opensTheInstaller() {
        val i = Updater.installer(android.net.Uri.parse("content://com.mouara.music.files/update/Mouara-99.apk"))
        assertEquals("application/vnd.android.package-archive", i.type)
        assertTrue(i.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val x = App.ctx.resources.getXml(R.xml.file_paths); val shared = ArrayList<String>()
        while (x.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) if (x.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && x.name == "cache-path") shared += x.getAttributeValue(null, "path")
        assertTrue("the folder is shared with the installer", Updater.folder().relativeTo(App.ctx.cacheDir).path + "/" in shared)
        val asked = App.ctx.packageManager.getPackageInfo(App.ctx.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions!!
        assertTrue(android.Manifest.permission.REQUEST_INSTALL_PACKAGES in asked)
        assertFalse("gone from the cache", Updater.install(State.Ready(release(), File(Updater.folder(), "none.apk"))))
        assertTrue(Updater.state.value is State.Available)
    }

    /** The real website, as every phone sees it. */
    @Test fun liveWebsite() = runBlocking {
        Prefs.updateAuto.value = true; Prefs.updateChecked.value = 0
        val told = Updater.autoCheck()
        val s = Updater.state.value
        if (s == State.Idle) { Updater.check(); repeat(100) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(100) }; println("live, asked again: ${Updater.state.value}") }
        println("live: $s, offered ${told?.version}")
        assertTrue("the site answers with a usable version.json", s == State.Latest || s is State.Available)
        assertTrue(Prefs.updateChecked.value > 0)
        Updater.preview(State.Idle)
        assertNull("once a day", Updater.autoCheck()); assertEquals(State.Idle, Updater.state.value)
    }

    /** The live site, seen from a phone that still has the version before: it has to be offered, and be a file the app will take. */
    @Test fun whoeverHasTheOneBeforeIsOfferedIt() {
        val r = Updater.parse(com.mouara.music.core.Net.get("${Updater.SITE}/version.json") ?: return println("UpdaterTest: the site could not be reached"))!!
        val s = Updater.decide(r, r.versionCode - 1); println("live: ${r.version} (${r.versionCode}) for ${r.versionCode - 1} and for 24: $s / ${Updater.decide(r, 24)}")
        assertTrue(s is State.Available); assertEquals(State.Latest, Updater.decide(r, r.versionCode))
    }

    private fun shot(name: String, s: State) {
        Updater.preview(s)
        rule.setContent { CompositionLocalProvider(LocalInspectionMode provides true) { MouaraTheme { Box(Modifier.fillMaxSize().background(M.c.bg)) { OverlayHost() } } } }
        rule.mainClock.advanceTimeBy(300); updateSheet(); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); rule.mainClock.advanceTimeBy(1500)
        shadowOf(Looper.getMainLooper()).idle()
        val v = rule.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b))
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertNotNull(b)
    }

    @Test fun sheetAvailable() = shot("update-available", State.Available(release()))
    @Test fun sheetDownloading() = shot("update-downloading", State.Downloading(release(), 0.43f))
    @Test fun sheetReady() = shot("update-ready", State.Ready(release(), File("x")))
    @Test fun sheetFailed() = shot("update-failed", State.Failed(Problem.WrongFile, release()))
}
