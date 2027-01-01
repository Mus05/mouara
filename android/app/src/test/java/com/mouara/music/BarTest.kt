package com.mouara.music

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.playback.NowPlaying
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.shell.Chrome
import com.mouara.music.ui.shell.Cover
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The bottom bar under a real finger: scrolling folds it, touching opens it, the tabs can be tapped and dragged. 411 x 891, one pixel per dp. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-port-mdpi")
class BarTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val songs = (1..80).map { Song("s$it", "Lagu nombor $it", listOf(ArtistRef("Artis"))) }

    @Before fun state() {
        rule.mainClock.autoAdvance = false
        Library.replaceAll(LibraryData(liked = songs, likedAt = songs.associate { it.id to 1L }))
        NowPlaying.song.value = songs[0]; NowPlaying.duration.value = 200_000; NowPlaying.position.value = 50_000
        rule.setContent { MouaraTheme { MainShell() } }; go()
        // Left over from the test before: these are objects of the whole app.
        rule.runOnUiThread { Nav.playerOpen = false; Chrome.collapsed = false; Nav.select(Tab.Library); while (Nav.depth > 1) Nav.pop() }; go()
        rule.runOnUiThread { Nav.push(Route.LibraryList("liked")) }; go()
    }

    private fun go() = repeat(4) { shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(500) }
    private fun touch(f: TouchInjectionScope.() -> Unit) { rule.onRoot().performTouchInput(f); go() }
    private fun up() = touch { swipe(Offset(200f, 600f), Offset(200f, 250f), 300) }
    private fun down() = touch { swipe(Offset(200f, 250f), Offset(200f, 600f), 300) }

    /** Middle of the menu and of the player above it; there is 8 below them and 14 at their sides. */
    private val row = 891f - 8f - 28f
    private val upper = 891f - 8f - 58f - 8f - 32f
    /** Middle of a sign: Home, Search, Library, Explore, Radio, Geng. */
    private fun x(i: Int) = 14f + 4f + (411f - 28f - 8f) / 6f * (i + 0.5f)

    @Test fun scrollingFoldsAndOpens() {
        assertEquals(0f, Chrome.progress, 0f)
        up(); assertTrue("folded after scrolling down", Chrome.collapsed); assertEquals(1f, Chrome.progress, 0.001f)
        down(); assertFalse("open after scrolling up", Chrome.collapsed); assertEquals(0f, Chrome.progress, 0.001f)
    }

    @Test fun theBarLeadsWithTheFingerAndNeverStopsHalfway() {
        rule.onRoot().performTouchInput { down(Offset(200f, 600f)); repeat(5) { moveBy(Offset(0f, -16f)) } }
        rule.mainClock.advanceTimeByFrame()
        assertTrue("half way under the finger: ${Chrome.progress}", Chrome.progress > 0.2f && Chrome.progress < 0.95f)
        touch { up() }
        assertTrue("came to rest at an end: ${Chrome.progress}", Chrome.progress == 0f || Chrome.progress == 1f)
        assertEquals(Chrome.collapsed, Chrome.progress == 1f)
    }

    @Test fun theRoundButtonOpensTheBarAndKeepsThePage() {
        up(); val at = Nav.depth
        touch { click(Offset(14f + 30f, row)) }
        assertFalse(Chrome.collapsed); assertEquals(0f, Chrome.progress, 0.001f)
        assertEquals("the tab was not tapped as well", at, Nav.depth); assertEquals(Tab.Library, Nav.tab)
    }

    @Test fun searchIsOneOfTheSigns() { up(); touch { click(Offset(14f + 27f, row)) }; touch { click(Offset(x(1), row)) }; assertEquals(Tab.Search, Nav.tab); assertFalse(Chrome.collapsed) }

    @Test fun tabsAreTappedAndDragged() {
        listOf(Tab.Home, Tab.Search, Tab.Library, Tab.Explore, Tab.Radio, Tab.Geng).forEachIndexed { i, t -> touch { click(Offset(x(i), row)) }; assertEquals(t, Nav.tab) }
        // The drop is pulled from Geng to Explore, then all the way to Home.
        touch { swipe(Offset(x(5), row), Offset(x(3), row), 300) }; assertEquals(Tab.Explore, Nav.tab)
        touch { swipe(Offset(x(3), row), Offset(x(0), row), 400) }; assertEquals(Tab.Home, Nav.tab)
    }

    @Test fun thePlayerOpensFromBothPlacesAndThePageRestsBehindIt() {
        assertFalse(Cover.hidesPage)
        touch { click(Offset(150f, upper)) }; assertTrue("open bar", Nav.playerOpen); assertTrue("page not drawn behind it", Cover.hidesPage)
        rule.runOnUiThread { Nav.playerOpen = false }; rule.mainClock.advanceTimeByFrame(); assertFalse("back at once", Cover.hidesPage); go()
        up(); touch { click(Offset(170f, row)) }; assertTrue("folded bar", Nav.playerOpen); assertTrue(Cover.hidesPage)
        // Pulled down a little: the page must be there under the finger at once, and rest again when the player goes back.
        rule.onRoot().performTouchInput { down(Offset(200f, 60f)); repeat(6) { moveBy(Offset(0f, 12f)) } }
        assertFalse("seen beside the player", Cover.hidesPage)
        touch { up() }; assertTrue(Nav.playerOpen); assertTrue(Cover.hidesPage)
        rule.runOnUiThread { Nav.playerOpen = false }; go(); assertFalse(Cover.hidesPage)
    }

    @Test fun playAndHeartWorkInTheSmallPlayer() {
        touch { click(Offset(411f - 14f - 10f - 42f - 44f - 20f, upper)) } // the heart
        assertFalse("unliked", Library.isLiked("s1")); assertFalse(Nav.playerOpen)
    }

    @Test fun withoutASongTheBarStaysOpen() {
        rule.runOnUiThread { NowPlaying.song.value = null }; go(); up()
        assertEquals(0f, Chrome.progress, 0f); assertFalse(Chrome.collapsed)
    }

    /** The slow decorations share one clock: it runs on a page at rest, waits while the page is scrolled and stops behind the player. */
    @Test fun decorationsRestWhenTheyShould() {
        // Home itself stands still since 6.0; the turning cover of the small player is one of the slow decorations.
        rule.runOnUiThread { com.mouara.music.core.Fx.miniSpin.value = true; NowPlaying.playing.value = true; Nav.pop(); Nav.select(Tab.Home) }; go()
        val page = com.mouara.music.ui.alive.Drift.page
        fun ran(ms: Long, each: () -> Unit = {}): Long { val a = page.ms; repeat((ms / 16).toInt()) { each(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(16)); rule.mainClock.advanceTimeByFrame() }; return page.ms - a }
        val still = ran(1000); assertTrue("runs at the pace of the clock: $still", still in 800..1100)
        assertEquals("waits for the finger", 0L, ran(500) { com.mouara.music.ui.alive.Drift.hold() })
        assertTrue("goes on afterwards", ran(600) > 200)
        rule.runOnUiThread { Nav.playerOpen = true }; go(); assertTrue(Cover.hidesPage)
        assertEquals("nobody sees it", 0L, ran(500))
        rule.runOnUiThread { Nav.playerOpen = false }; go(); assertTrue(ran(500) > 200)
        rule.runOnUiThread { com.mouara.music.core.Fx.miniSpin.reset(); NowPlaying.playing.value = false }; go(); assertEquals("nothing moves, so nothing is counted", 0L, ran(500))
    }

    @Test fun noRecapIsLeft() {
        rule.runOnUiThread { Nav.pop(); Prefs.language.value = "ms"; com.mouara.music.core.Lang.load() }; go()
        assertTrue(rule.onAllNodes(hasText("KILAS MUZIK", ignoreCase = true)).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodes(hasText("MUSIC RECAP", ignoreCase = true)).fetchSemanticsNodes().isEmpty())
        assertTrue("the tabs have names", rule.onAllNodes(hasContentDescription("Pustaka") or hasContentDescription("Library")).fetchSemanticsNodes().isNotEmpty())
    }
}
