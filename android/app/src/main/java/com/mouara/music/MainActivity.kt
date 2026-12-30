package com.mouara.music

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlayerConn
import com.mouara.music.sync.YtMusicSync
import com.mouara.music.ui.MouaraSplash
import com.mouara.music.ui.nav.DeepLinks
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        if (com.mouara.music.core.Safe.on) {
            super.onCreate(null)
            startActivity(Intent(this, com.mouara.music.core.SafeActivity::class.java)); finish()
            return
        }
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val fresh = savedInstanceState == null
        if (fresh) Nav.startAt(startTab())
        PlayerConn.connect(this)
        askForNotifications()
        val talk = fresh && com.mouara.music.geng.Bell.open(intent)

        // Skip the opening when the app is opened to show the player (widget, notification).
        val showSplash = fresh && !talk && Prefs.introAnim.value && !intent.getBooleanExtra("open_player", false) && !intent.getBooleanExtra("open_drive", false) && !intent.hasExtra(com.mouara.music.core.Shortcuts.GO) && intent.action != Intent.ACTION_VIEW && intent.action != Intent.ACTION_SEND
        setContent {
            MouaraTheme {
                var splash by rememberSaveable { mutableStateOf(showSplash) }
                Box(Modifier.fillMaxSize()) {
                    MainShell()
                    val pip by com.mouara.music.playback.VideoMode.pip.collectAsState()
                    if (pip) com.mouara.music.ui.player.PipScreen()
                    AnimatedVisibility(
                        splash,
                        enter = EnterTransition.None,
                        exit = fadeOut(tween(200)),
                    ) { MouaraSplash { splash = false } }
                    if (com.mouara.music.core.Lock.locked && !pip) com.mouara.music.ui.shell.LockScreen { com.mouara.music.core.Lock.ask(this@MainActivity) }
                }
            }
        }

        watchDisplayPrefs()
        lifecycleScope.launch { com.mouara.music.core.Lock.hidden.flow.collect { com.mouara.music.core.Lock.dress(this@MainActivity, it) } }
        if (fresh) App.scope.launch { kotlinx.coroutines.delay(20_000); com.mouara.music.ui.account.remindOverdue() }
        watchVideo()
        if (fresh) handle(intent)
        if (fresh) offerUpdate()
        if (fresh) news()
        lifecycleScope.launch { kotlinx.coroutines.delay(1500); com.mouara.music.core.Shortcuts.publish(applicationContext) }
        App.scope.launch { kotlinx.coroutines.delay(15_000); com.mouara.music.backup.Backup.weekly(); kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.mouara.music.data.Covers.tidy(Library.data.value) } } }
        App.scope.launch { kotlinx.coroutines.delay(com.mouara.music.core.Safe.EARLY); com.mouara.music.core.Safe.fine() }
        App.scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.mouara.music.core.SettingsDiary.note() } }
        App.scope.launch {
            // A login that never fetched the account name (1.0 bug): fetch it now.
            if (Prefs.ytCookie.value.isNotBlank() && Prefs.ytName.value.isBlank()) {
                runCatching { com.mouara.music.yt.YouTube.accountInfo() }.getOrNull()?.let { info ->
                    Prefs.ytName.value = info.name
                    Prefs.ytHandle.value = info.handle.orEmpty()
                    Prefs.ytAvatar.value = info.avatar.orEmpty()
                }
            }
            YtMusicSync.maybeAutoSync()
        }
    }

    /** Once a day, after the opening: a new version is offered once by itself, then waits in Settings. */
    private fun offerUpdate() {
        lifecycleScope.launch {
            kotlinx.coroutines.delay(6000)
            val r = com.mouara.music.core.Updater.autoCheck() ?: return@launch
            // Never a sheet over the road, the player or something the user is in the middle of.
            val busy = com.mouara.music.drive.Drive.open || Nav.playerOpen || com.mouara.music.playback.VideoMode.pip.value || com.mouara.music.ui.components.Overlay.entries.isNotEmpty()
            if (busy) com.mouara.music.ui.components.Overlay.toast(com.mouara.music.core.tr("Mouara ${r.version} tersedia dalam Tetapan → Tentang", "Mouara ${r.version} is available in Settings → About"))
            else com.mouara.music.ui.settings.updateSheet()
        }
    }

    /** What changed, once after an update. A new installation has nothing to compare with. */
    private fun news() {
        val seen = com.mouara.music.core.Fx.newsSeen
        if (seen.value >= BuildConfig.VERSION_CODE) return
        val new = System.currentTimeMillis() - Prefs.installedAt.value < 5 * 60_000L
        seen.value = BuildConfig.VERSION_CODE
        if (new) return
        lifecycleScope.launch {
            kotlinx.coroutines.delay(if (Prefs.introAnim.value) 3600 else 1200)
            if (!com.mouara.music.drive.Drive.open && !Nav.playerOpen && com.mouara.music.ui.components.Overlay.entries.isEmpty()) com.mouara.music.ui.settings.newsSheet()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (com.mouara.music.geng.Bell.open(intent)) return
        handle(intent)
    }

    override fun onStart() {
        super.onStart()
        if (isFinishing) return
        com.mouara.music.core.Phone.read(this)
        com.mouara.music.playback.VideoMode.pip.value = isInPictureInPictureMode
        com.mouara.music.core.Lock.back(this)
        PlayerConn.connect(this)
    }

    // ---- floating video window

    private var floats = false

    /** Tells Android 12+ in advance that leaving the app should shrink the video (smoother than asking afterwards). */
    private fun watchVideo() {
        lifecycleScope.launch {
            combine(com.mouara.music.playback.VideoMode.visible, NowPlaying.playing, Prefs.videoPip.flow, com.mouara.music.playback.VideoMode.ratio) { v, p, on, _ -> v && p && on }.collect { on ->
                floats = on && com.mouara.music.ui.player.canPip(this@MainActivity)
                if (Build.VERSION.SDK_INT >= 31) runCatching { setPictureInPictureParams(com.mouara.music.ui.player.pipParams(floats)) }
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (floats && Build.VERSION.SDK_INT < 31) com.mouara.music.ui.player.enterPip(this)
    }

    override fun onPictureInPictureModeChanged(inPip: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(inPip, newConfig)
        com.mouara.music.playback.VideoMode.pip.value = inPip
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == com.mouara.music.core.Lock.CODE) { if (resultCode == RESULT_OK) com.mouara.music.core.Lock.open() else com.mouara.music.core.Lock.failed() }
    }

    override fun onStop() {
        com.mouara.music.core.Lock.away()
        Library.saveSoon()
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) PlayerConn.release()
        super.onDestroy()
    }

    private fun startTab(): Tab = when (Prefs.startTab.value) {
        "explore" -> Tab.Explore
        "radio" -> Tab.Radio
        "library" -> Tab.Library
        "geng" -> Tab.Geng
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
        if (i.getBooleanExtra("open_drive", false)) com.mouara.music.drive.Drive.start()
        if (i.getBooleanExtra("resume", false)) PlayerConn.toggle()
        when (i.getStringExtra(com.mouara.music.core.Shortcuts.GO)) {
            "search" -> { Nav.playerOpen = false; if (Nav.tab != Tab.Search) Nav.select(Tab.Search) }
            "identify" -> { Nav.playerOpen = false; Nav.push(com.mouara.music.ui.nav.Route.Identify) }
            "drive" -> com.mouara.music.drive.Drive.start()
            "geng" -> { Nav.playerOpen = false; if (Nav.tab != Tab.Geng) Nav.select(Tab.Geng) }
            "library" -> { Nav.playerOpen = false; if (Nav.tab != Tab.Library) Nav.select(Tab.Library) }
            "stats" -> { Nav.playerOpen = false; Nav.push(com.mouara.music.ui.nav.Route.Stats) }
            "downloads" -> { Nav.playerOpen = false; Nav.push(com.mouara.music.ui.nav.Route.LibraryList("downloads")) }
            "releases" -> { Nav.playerOpen = false; Nav.push(com.mouara.music.ui.nav.Route.Releases) }
            "alarms" -> { Nav.playerOpen = false; Nav.push(com.mouara.music.ui.nav.Route.Alarms) }
            "shuffle" -> Library.data.value.liked.let { l ->
                if (l.isEmpty()) com.mouara.music.ui.components.Overlay.toast(com.mouara.music.core.tr("Belum ada lagu disukai", "No liked songs yet"), R.drawable.ic_heart)
                else PlayerConn.play(l, 0, shuffle = true, from = com.mouara.music.core.tr("Lagu disukai", "Liked songs"))
            }
        }
        val go = i.getStringExtra(com.mouara.music.core.Shortcuts.GO).orEmpty()
        if (go.startsWith("list:")) { val id = go.removePrefix("list:"); if (Library.playlist(id) == null) com.mouara.music.ui.components.Overlay.toast(com.mouara.music.core.tr("Playlist itu dah tiada", "That playlist is gone")) else { com.mouara.music.widget.MoreWidgets.playList(this, id); Nav.playerOpen = false; Nav.push(com.mouara.music.ui.nav.Route.LocalPlaylistPage(id)) } }
        if (go.startsWith("song:")) DeepLinks.play(go.removePrefix("song:"), null, lifecycleScope)
        val text = when (i.action) {
            Intent.ACTION_VIEW -> i.dataString
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)
            android.nfc.NfcAdapter.ACTION_NDEF_DISCOVERED -> com.mouara.music.nfc.NfcTags.linkFrom(i)
            else -> null
        }
        if (!text.isNullOrBlank()) DeepLinks.open(text, lifecycleScope, shared = i.action == Intent.ACTION_SEND)
    }

    /** High refresh rate when the screen supports it. */
    private fun watchDisplayPrefs() {
        lifecycleScope.launch {
            combine(Prefs.highRefresh.flow, com.mouara.music.core.Eco.resting(com.mouara.music.core.Eco.screen)) { h, eco -> h to eco }.collect { (h, eco) -> applyRefreshRate(h, eco) }
        }
    }

    @Suppress("DEPRECATION")
    private fun currentDisplay(): android.view.Display? =
        if (Build.VERSION.SDK_INT >= 30) display else windowManager.defaultDisplay

    /** [calm]: about 60 pictures a second, whatever the screen could do. */
    private fun applyRefreshRate(high: Boolean, calm: Boolean) {
        val d = currentDisplay() ?: return
        val cur = d.mode
        val modes = d.supportedModes.filter { it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight }
        val best = when {
            calm -> modes.filter { it.refreshRate > 55f }.minByOrNull { it.refreshRate }
            high -> modes.maxByOrNull { it.refreshRate }
            else -> null
        }
        window.attributes = window.attributes.apply { preferredDisplayModeId = best?.modeId ?: 0 }
    }
}
