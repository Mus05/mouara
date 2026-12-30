package com.mouara.music

import android.app.ApplicationExitInfo
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.media3.common.PlaybackException
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Lang
import com.mouara.music.core.Prefs
import com.mouara.music.core.Safe
import com.mouara.music.core.SafeActivity
import com.mouara.music.core.SettingsDiary
import com.mouara.music.core.Stops
import com.mouara.music.core.Updater
import com.mouara.music.playback.RefusedException
import com.mouara.music.playback.Repair
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import com.mouara.music.yt.YtException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** The way in when the app does not open, and what is said when music stops. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34])
class SafeTest {
    private val app: Context get() = RuntimeEnvironment.getApplication()

    @Before fun start() { File(app.filesDir, "safe.json").delete(); CrashLog.clear(); Safe.begin(app); Prefs.language.value = "ms"; Lang.load(); Updater.preview(Updater.State.Idle) }
    @After fun stop() = start()

    private fun texts(v: View): List<TextView> = if (v is ViewGroup) (0 until v.childCount).flatMap { texts(v.getChildAt(it)) } else listOfNotNull(v as? TextView)

    @Test fun twoCrashesAtTheStart() {
        Safe.crashed(); Safe.begin(app); assertFalse("one crash is no pattern", Safe.on)
        Safe.crashed(); Safe.begin(app); assertTrue(Safe.on)
        Safe.fine(); Safe.begin(app); assertFalse("it stayed open", Safe.on)
    }

    @Test fun aLateCrashSaysNothing() {
        Safe.crashed(); Safe.crashed(android.os.SystemClock.elapsedRealtime() + Safe.EARLY + 1)
        Safe.begin(app); assertFalse(Safe.on)
        Safe.crashed(); Safe.begin(app); assertFalse(Safe.on)
    }

    @Test fun aSpoiledFileIsNoObstacle() { File(app.filesDir, "safe.json").writeText("{nonsense"); Safe.begin(app); assertFalse(Safe.on) }

    @Test fun findsWhereItCameFrom() {
        // The crash of 4.0, as it stood in the log.
        val log = """
            === 2026-12-30 02:50:00 · Mouara 4.0 · thread main
            java.lang.NoClassDefFoundError: com.mouara.music.ui.nav.Nav
            	at com.mouara.music.MainActivity.onCreate(MainActivity.kt:52)
            Caused by: java.lang.ExceptionInInitializerError
            	at com.mouara.music.geng.Line${'$'}manage${'$'}1.invoke(Line.kt:40)
            Caused by: java.lang.IllegalStateException: Cannot modify a state object in a read-only snapshot
            	at androidx.compose.runtime.snapshots.ReadonlySnapshot.recordModified(Snapshot.kt:1)
            	at com.mouara.music.ui.nav.Nav.<clinit>(Nav.kt:62)
        """.trimIndent().replace("\n            ", "\n")
        assertEquals(Safe.Part.Account, Safe.suspect(log))
        assertEquals(Safe.Part.Island, Safe.suspect("x\n\tat com.mouara.music.island.IslandView.draw(IslandView.kt:9)"))
        assertNull(Safe.suspect("x\n\tat com.mouara.music.data.Library.init(Library.kt:9)"))
    }

    @Test fun theAppShowsThePage() {
        Safe.crashed(); Safe.crashed(); Safe.begin(app)
        val a = Robolectric.buildActivity(MainActivity::class.java, Intent(Intent.ACTION_MAIN)).create()
        assertTrue(a.get().isFinishing)
        assertEquals(SafeActivity::class.java.name, shadowOf(a.get()).nextStartedActivity.component?.className)
        a.destroy()
    }

    @Test fun thePageOpensTheMusicAlone() {
        Safe.crashed(); Safe.crashed(); Safe.begin(app)
        CrashLog.note("x", RuntimeException("x").apply { stackTrace = arrayOf(StackTraceElement("com.mouara.music.island.Island", "attach", "Island.kt", 1)) })
        val a = Robolectric.buildActivity(SafeActivity::class.java).setup().get()
        val all = texts(a.findViewById(android.R.id.content))
        assertTrue(all.any { it.text.startsWith("Buka tanpa Dynamic Island") })
        all.first { it.text.startsWith("Buka muzik sahaja") }.performClick(); shadowOf(Looper.getMainLooper()).idle()
        assertTrue(a.isFinishing); assertEquals(MainActivity::class.java.name, shadowOf(a).nextStartedActivity.component?.className)
        Safe.begin(app); assertFalse(Safe.on); assertTrue(Safe.Part.entries.all { Safe.off(it) })
        // It crashes again all the same: the page is back at once.
        Safe.crashed(); Safe.begin(app); assertTrue(Safe.on)
        Safe.switchOn(); Safe.begin(app); assertFalse(Safe.on); assertEquals(emptyList<Safe.Part>(), Safe.switchedOff)
    }

    @Test fun settingsOfYesterday() {
        val day = 24 * 3600_000L; val now = 1_800_000_000_000L
        Prefs.fadeSecs.value = 3; SettingsDiary.note(now - day); Prefs.fadeSecs.value = 9; SettingsDiary.note(now); SettingsDiary.note(now)
        assertEquals(2, SettingsDiary.days().size)
        val f = SettingsDiary.before(now); assertNotNull(f); assertEquals(1, SettingsDiary.changes(f!!))
        assertTrue(SettingsDiary.restore(f)); assertEquals(3, Prefs.fadeSecs.value)
        repeat(20) { SettingsDiary.note(now + it * day) }; assertEquals(14, SettingsDiary.days().size)
        Prefs.fadeSecs.reset()
    }

    @Test fun whyTheMusicStopped() {
        Stops.forget(); Stops.look(app); assertEquals("stopped on purpose", 0, Stops.all.size)
        Stops.playing(); Stops.look(app); assertEquals(1, Stops.all.size); Stops.look(app); assertEquals(1, Stops.all.size)
        Stops.playing(); Stops.quiet(); Stops.look(app); assertEquals(1, Stops.all.size)
        assertEquals(Stops.Why.Memory, Stops.why(ApplicationExitInfo.REASON_LOW_MEMORY)); assertEquals(Stops.Why.Swiped, Stops.why(ApplicationExitInfo.REASON_USER_REQUESTED))
        repeat(15) { Stops.add(Stops.Stop(it.toLong(), Stops.Why.Phone)) }; assertEquals(10, Stops.all.size); assertEquals(14L, Stops.all.first().at)
        Stops.forget()
    }

    @Test fun testVersionsOnlyForThoseWhoAsk() {
        fun r(c: Int) = """{"version":"v$c","versionCode":$c}"""
        val t = """{"android":${r(28)},"androidTest":${r(29)}}"""
        assertEquals(28, Updater.parse(t, false)?.versionCode); assertEquals(29, Updater.parse(t, true)?.versionCode)
        assertEquals("the finished one is newer", 30, Updater.parse("""{"android":${r(30)},"androidTest":${r(29)}}""", true)?.versionCode)
    }

    @Test fun anotherUploadOfTheSameSong() {
        fun s(id: String, t: String, a: String, sec: Int) = Song(id, t, listOf(ArtistRef(a)), durationSec = sec)
        val a = s("a", "Gadis Melayu", "Jamal", 240)
        assertEquals("c", Repair.pick(a, listOf(a, s("b", "Gadis Melayu", "Orang Lain", 240), s("c", "gadis melayu!", "Jamal", 243), s("d", "Gadis Melayu", "Jamal", 300)))?.id)
        assertNull("a live version is another song", Repair.pick(a, listOf(s("e", "Gadis Melayu (Live)", "Jamal", 240))))
        assertNull("no Arabic or Chinese title may count as empty and the same", Repair.pick(s("x", "夜曲", "周", 200), listOf(s("y", "晴天", "周", 200))))
    }

    @Test fun saysWhy() {
        fun e(c: Throwable, code: Int = PlaybackException.ERROR_CODE_IO_UNSPECIFIED) = PlaybackException("x", c, code)
        assertEquals(Repair.Why.Internet, Repair.why(e(RefusedException(403, 0)), false, false)); assertEquals(Repair.Why.Refused, Repair.why(e(RefusedException(403, 0)), true, false))
        assertEquals(Repair.Why.Gone, Repair.why(e(java.io.IOException(YtException("No playable stream"))), true, false)); assertEquals(Repair.Why.File, Repair.why(e(java.io.FileNotFoundException()), true, true))
        assertEquals(Repair.Why.Phone, Repair.why(e(RuntimeException(), PlaybackException.ERROR_CODE_DECODING_FAILED), true, false))
    }
}
