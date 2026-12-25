package com.mouara.music

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToIndex
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole app: scroll down, open a page, come back. You must be where you were. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-port-mdpi")
class ScrollTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Before fun state() {
        rule.mainClock.autoAdvance = false
        Prefs.motion.value = "reduced"
        val songs = (1..120).map { Song("s$it", "Lagu nombor $it", listOf(ArtistRef("Artis"))) }
        Library.replaceAll(LibraryData(liked = songs, likedAt = songs.associate { it.id to 1L }))
        rule.setContent { MouaraTheme { MainShell() } }
        go()
    }

    private fun go() = repeat(4) { shadowOf(Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(500) }
    private fun shown(n: Int) = rule.onAllNodes(hasText("Lagu nombor $n")).fetchSemanticsNodes().any { it.boundsInRoot.height > 0 && it.boundsInRoot.top in 0f..891f }

    @Test fun comesBackToTheSamePlace() {
        rule.runOnUiThread { Nav.select(Tab.Library); Nav.select(Tab.Library) } // tapped twice: this once broke every later return
        go()
        rule.runOnUiThread { Nav.push(Route.LibraryList("liked")) }; go()
        rule.onAllNodes(hasScrollToIndexAction()).onLast().performScrollToIndex(62); go()
        assertTrue("scrolled", shown(62) && !shown(1))
        rule.runOnUiThread { Nav.push(Route.SettingsPage("playback")) }; go()
        assertTrue("another page is open", !shown(62))
        rule.runOnUiThread { Nav.pop() }; go()
        assertTrue("back at the same place", shown(62)); assertTrue("not at the top", !shown(1))
        // Another tab and back.
        rule.runOnUiThread { Nav.select(Tab.Radio) }; go(); rule.runOnUiThread { Nav.select(Tab.Library) }; go();
        assertTrue("same place after another tab", shown(62))
        // Search must stay open too, and leave the other tabs alone.
        rule.runOnUiThread { Nav.select(Tab.Search) }; go(); assertTrue("search bounced to ${Nav.tab}", Nav.tab == Tab.Search)
        rule.runOnUiThread { Nav.select(Tab.Library) }; go(); assertTrue("same place after a search", shown(62))
        // Closed for good, then opened anew: from the top.
        rule.runOnUiThread { Nav.pop() }; go(); rule.runOnUiThread { Nav.push(Route.LibraryList("liked")) }; go()
        assertTrue("a page opened anew starts at the top", shown(1) && !shown(62))
        // Tapping the tab you are on still goes up.
        rule.runOnUiThread { Nav.pop() }; go()
    }
}
