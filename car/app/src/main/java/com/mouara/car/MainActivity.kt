package com.mouara.car

import android.Manifest
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.mouara.car.core.Prefs
import com.mouara.car.data.Library
import com.mouara.car.playback.NowPlaying
import com.mouara.car.playback.PlayerConn
import com.mouara.car.playback.PlaybackService
import com.mouara.car.sync.YtMusicSync
import com.mouara.car.ui.MouaraSplash
import com.mouara.car.ui.nav.DeepLinks
import com.mouara.car.ui.nav.Nav
import com.mouara.car.ui.nav.Tab
import com.mouara.car.ui.shell.MainShell
import com.mouara.car.ui.theme.MouaraTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val fresh = savedInstanceState == null
        if (fresh) Nav.startAt(startTab())
        PlayerConn.connect(this)
        askForNotifications()

        // Skip the opening when the app is opened to show the player (widget, notification).
        val showSplash = fresh && !intent.getBooleanExtra("open_player", false) && intent.action != Intent.ACTION_VIEW && intent.action != Intent.ACTION_SEND
        setContent {
            MouaraTheme {
                var splash by rememberSaveable { mutableStateOf(showSplash) }
                Box(Modifier.fillMaxSize()) {
                    MainShell()
                    AnimatedVisibility(
                        splash,
                        enter = EnterTransition.None,
                        exit = fadeOut(tween(320)) + scaleOut(tween(320), targetScale = 1.04f),
                    ) { MouaraSplash { splash = false } }
                }
            }
        }

        watchDisplayPrefs()
        if (fresh) handle(intent)
        App.scope.launch {
            // A login that never fetched the account name (1.0 bug): fetch it now.
            if (Prefs.ytCookie.value.isNotBlank() && Prefs.ytName.value.isBlank()) {
                runCatching { com.mouara.car.yt.YouTube.accountInfo() }.getOrNull()?.let { info ->
                    Prefs.ytName.value = info.name
                    Prefs.ytHandle.value = info.handle.orEmpty()
                    Prefs.ytAvatar.value = info.avatar.orEmpty()
                }
            }
            YtMusicSync.maybeAutoSync()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        PlayerConn.connect(this)
    }

    override fun onStop() {
        Library.saveNow()
        super.onStop()
    }

    override fun onDestroy() {
        // Closing the window (Back at the root, swipe away, a head unit's close button) stops the music when
        // "Stop music when the app is closed" is on. Rotation / theme changes are not closing.
        if (isFinishing && !isChangingConfigurations && Prefs.stopOnSwipe.value) PlaybackService.instance?.stopForClose()
        if (isFinishing) PlayerConn.release()
        super.onDestroy()
    }

    private fun startTab(): Tab = when (Prefs.startTab.value) {
        "explore" -> Tab.Explore
        "radio" -> Tab.Radio
        "library" -> Tab.Library
        else -> Tab.Home
    }

    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        runCatching { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    /** Widget and notification taps, "resume" from a widget, and links / text shared to Mouara. */
    private fun handle(i: Intent?) {
        i ?: return
        if (i.getBooleanExtra("open_player", false)) {
            Nav.playerOpen = true
            Nav.queueOpen = false
            Nav.lyricsOpen = i.getBooleanExtra("open_lyrics", false)
        }
        if (i.getBooleanExtra("resume", false)) PlayerConn.toggle()
        val text = when (i.action) {
            Intent.ACTION_VIEW -> i.dataString
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
            android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED -> com.mouara.car.nfc.NfcTags.linkFrom(i)
            else -> null
        }
        if (!text.isNullOrBlank()) DeepLinks.open(text, lifecycleScope)
    }

    /** High refresh rate, and HDR output while an HDR video plays (when the screen supports it). */
    private fun watchDisplayPrefs() {
        lifecycleScope.launch {
            Prefs.highRefresh.flow.collect { applyRefreshRate(it) }
        }
        if (Build.VERSION.SDK_INT >= 26) lifecycleScope.launch {
            combine(NowPlaying.video, Prefs.videoHdr.flow) { video, hdr -> video && hdr }.collect { wantHdr ->
                val supported = runCatching { currentDisplay()?.isHdr == true }.getOrDefault(false)
                window.colorMode = if (wantHdr && supported) ActivityInfo.COLOR_MODE_HDR else ActivityInfo.COLOR_MODE_DEFAULT
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun currentDisplay(): android.view.Display? =
        if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay

    private fun applyRefreshRate(high: Boolean) {
        val d = currentDisplay() ?: return
        val cur = d.mode
        val best = if (high) d.supportedModes
            .filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
            .maxByOrNull { it.refreshRate } else null
        window.attributes = window.attributes.apply { preferredDisplayModeId = best?.modeId ?: 0 }
    }
}
