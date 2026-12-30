package com.mouara.music.core

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Asks for the phone's own fingerprint, face or PIN before the app is shown. The music, the notification and the widgets go on
 * working: this keeps eyes out of the library and the chat, it does not encrypt anything.
 */
object Lock {
    val on = bool("lock_on", false)
    /** Seconds away after which it asks again. */
    val after = int("lock_after", 60)
    /** No picture of the app among the recent ones. */
    val hidden = bool("lock_hidden", false)
    val prefs: List<Pref<*>> get() = listOf(on, after, hidden)

    var locked by mutableStateOf(false)
        private set
    private var left = 0L
    private var fresh = true
    private var asking = false
    const val CODE = 7219

    private fun guard(ctx: Context) = ctx.getSystemService(KeyguardManager::class.java)
    /** Without a screen lock there is nothing to ask for. */
    fun possible(ctx: Context): Boolean = guard(ctx)?.isDeviceSecure == true

    fun away() { if (!asking) left = SystemClock.elapsedRealtime() }

    fun back(a: Activity) {
        if (on.value && possible(a) && (fresh || left > 0 && SystemClock.elapsedRealtime() - left >= after.value * 1000L)) locked = true
        fresh = false; left = 0
        if (locked && !asking) ask(a)
    }

    fun open() { asking = false; locked = false }
    fun failed() { asking = false }
    /** The user switched it off, or removed the phone's own lock. */
    fun release(ctx: Context) { if (!on.value || !possible(ctx)) locked = false }

    @Suppress("DEPRECATION")
    fun ask(a: Activity) {
        if (!possible(a)) { open(); return }
        asking = true
        val title = tr("Buka Mouara", "Open Mouara")
        if (Build.VERSION.SDK_INT >= 29) runCatching {
            val b = BiometricPrompt.Builder(a).setTitle(title)
            if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) else b.setDeviceCredentialAllowed(true)
            b.build().authenticate(CancellationSignal(), a.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = open()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = failed()
            })
        }.onSuccess { return }
        val i = guard(a)?.createConfirmDeviceCredentialIntent(title, null)
        if (i == null) open() else a.startActivityForResult(i, CODE)
    }

    fun dress(a: Activity, hide: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) a.setRecentsScreenshotEnabled(!hide)
        // Before Android 13 only together with screenshots.
        else if (hide) a.window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE) else a.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    internal fun startAgain() { fresh = true; left = 0; locked = false; asking = false }
}
