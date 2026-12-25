package com.mouara.music

import android.content.ComponentName
import android.content.Intent
import android.os.Binder
import android.os.Looper
import com.mouara.music.core.Prefs
import com.mouara.music.drive.Drive
import com.mouara.music.playback.PlaybackService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration

/** The whole app, started the way the floating driving bar starts it. API 30: the PC cannot compile the glass shaders of API 33+. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w411dp-h891dp-port-xxhdpi")
class LaunchTest {
    private fun ms(n: Int) = repeat(n / 16) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16)) }

    @Test fun opensStraightIntoDriving() {
        // Endless animations would keep the test clock busy for ever.
        Prefs.motion.value = "reduced"
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        // Robolectric needs to be told which service answers the media controller.
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(
            ComponentName(RuntimeEnvironment.getApplication(), PlaybackService::class.java), Binder())
        val i = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra("open_drive", true)
        val a = Robolectric.buildActivity(MainActivity::class.java, i).setup()
        ms(800)
        assertTrue(Drive.open)
        a.get().onBackPressedDispatcher.onBackPressed(); ms(500)
        assertFalse("back leaves driving mode, not the app", Drive.open)
        assertFalse(a.get().isFinishing)
        Drive.start(); ms(300)
        a.pause().stop(); ms(200)
        a.restart().start().resume(); ms(300)
        assertTrue(Drive.open)
        a.pause().stop().destroy()
    }
}
