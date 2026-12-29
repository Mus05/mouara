package com.mouara.music.account

import android.content.Context
import android.os.Build
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.mouara.music.core.CrashLog
import com.mouara.music.geng.Geng
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/**
 * What the app really does when it is opened on a phone. Every other test skips it ([Account.start] stands still on the PC), which is how
 * 4.0 went out without anybody having seen it start. Nobody is signed in here and the line stays closed, so no account is touched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 30, 34, 35])
class StartTest {
    private val was = Build.FINGERPRINT
    @After fun back() { ReflectionHelpers.setStaticField(Build::class.java, "FINGERPRINT", was) }

    @Test fun startsLikeOnAPhone() {
        ReflectionHelpers.setStaticField(Build::class.java, "FINGERPRINT", "phone/test")
        CrashLog.clear()
        Account.start(ApplicationProvider.getApplicationContext<Context>())
        repeat(100) { shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50)); Thread.sleep(5) }
        assertEquals(Account.State.SignedOut, Account.state.value)
        assertNotNull(Geng.client)
        // A failure on the way only reaches this file here; on a phone it closes the app.
        assertEquals("", CrashLog.read())
    }
}
