package com.mouara.music

import android.view.ViewGroup
import android.widget.FrameLayout
import com.mouara.music.playback.HdLink
import com.mouara.music.ui.player.HdWeb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The WebView that holds YouTube's player. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-port-420dpi")
class HdWebTest {
    @Test fun opensTheRightPage() {
        HdWeb.install()
        val p = HdLink.open("4NRXx6U8ABQ", 41.7) as HdWeb
        assertSame(p, HdWeb.current)
        val sent = shadowOf(p.view).lastLoadDataWithBaseURL
        assertEquals("https://com.mouara.music/", sent.baseUrl)
        assertTrue(sent.data.contains("videoId:'4NRXx6U8ABQ'")); assertTrue(sent.data.contains("start:41,"))
        val width = Regex("content=\"width=(\\d+)\"").find(sent.data)!!.groupValues[1].toInt()
        val density = RuntimeEnvironment.getApplication().resources.displayMetrics.density
        println("page is $width wide × $density = ${width * density} real pixels")
        assertTrue("wide enough for 1080p", width * density in 1920f..1925f)
        assertTrue(p.view.settings.javaScriptEnabled); assertFalse(p.view.settings.allowFileAccess); assertFalse(p.view.settings.mediaPlaybackRequiresUserGesture)
        p.load("abc');alert('x", 3.0)
        assertTrue("an id can never carry code", shadowOf(p.view).lastEvaluatedJavascript.contains("load('abcalertx',3.0)"))
        val box = FrameLayout(RuntimeEnvironment.getApplication()).apply { addView(p.view) }
        p.close()
        assertEquals(0, box.childCount); assertNull(p.view.parent as? ViewGroup); assertNull(HdWeb.current); assertTrue(shadowOf(p.view).wasDestroyCalled())
    }
}
