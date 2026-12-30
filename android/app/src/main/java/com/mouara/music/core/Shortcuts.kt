package com.mouara.music.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn

/** What a long press on the app icon offers. Made anew at every start, so the names follow the app's language and the chosen icon. */
object Shortcuts {
    const val GO = "go"

    fun intent(ctx: Context, to: String): Intent = Intent(ctx, MainActivity::class.java).setAction("com.mouara.music.SHORTCUT").putExtra(GO, to).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun publish(ctx: Context) {
        runCatching {
            val all = listOf(
                Triple("search", tr("Cari", "Search"), R.drawable.ic_search), Triple("identify", tr("Kenal lagu", "Identify a song"), R.drawable.ic_mic),
                Triple("shuffle", tr("Rawak lagu disukai", "Shuffle liked songs"), R.drawable.ic_shuffle), Triple("drive", tr("Mod memandu", "Driving mode"), R.drawable.ic_steering_wheel),
            )
            ShortcutManagerCompat.setDynamicShortcuts(ctx, all.mapIndexed { i, (k, name, icon) ->
                ShortcutInfoCompat.Builder(ctx, k).setShortLabel(name).setLongLabel(name).setRank(i).setIcon(IconCompat.createWithAdaptiveBitmap(picture(ctx, icon))).setIntent(intent(ctx, k)).build()
            })
        }
    }

    /** Asks the launcher to put a playlist on the home screen, with its cover. */
    fun pinList(ctx: Context, id: String, name: String, cover: Bitmap?): Boolean = runCatching {
        ShortcutManagerCompat.isRequestPinShortcutSupported(ctx) && ShortcutManagerCompat.requestPinShortcut(ctx, ShortcutInfoCompat.Builder(ctx, "list-$id").setShortLabel(name.take(24)).setLongLabel(name.take(60))
            .setIcon(if (cover != null) IconCompat.createWithAdaptiveBitmap(Bitmap.createScaledBitmap(cover, 216, 216, true)) else IconCompat.createWithAdaptiveBitmap(picture(ctx, R.drawable.ic_list_music))).setIntent(intent(ctx, "list:$id")).build(), null)
    }.getOrDefault(false)

    /** White on the colours of Mouara's icon. */
    private fun picture(ctx: Context, icon: Int): Bitmap {
        val n = 216; val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawRect(0f, 0f, n.toFloat(), n.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, n.toFloat(), n.toFloat(), 0xFFFF375F.toInt(), 0xFF8E2DE2.toInt(), Shader.TileMode.CLAMP) })
        ContextCompat.getDrawable(ctx, icon)?.mutate()?.apply { setTint(-1); val m = n * 34 / 100; setBounds(m, m, n - m, n - m); draw(c) }
        return b
    }
}

private fun TileService.openApp(i: Intent, code: Int) {
    if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, code, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    else @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated") startActivityAndCollapse(i)
}

/** Quick settings: "What is this song?" */
class IdentifyTile : TileService() {
    override fun onStartListening() { qsTile?.apply { state = Tile.STATE_INACTIVE; label = tr("Kenal lagu", "Identify a song"); updateTile() } }
    override fun onClick() { openApp(Shortcuts.intent(this, "identify"), 11) }
}

/** Quick settings: play and pause. */
class PlayTile : TileService() {
    override fun onStartListening() = show(NowPlaying.playing.value)

    override fun onClick() {
        // Without the service there is nothing to go on with: open the app, which brings the last queue back.
        if (PlaybackService.instance == null) { openApp(Intent(this, MainActivity::class.java).putExtra("resume", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), 12); return }
        val on = NowPlaying.playing.value
        PlayerConn.connect(applicationContext); PlayerConn.toggle(); show(!on)
    }

    private fun show(playing: Boolean) {
        qsTile?.apply {
            state = if (playing) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "Mouara"
            if (Build.VERSION.SDK_INT >= 29) subtitle = NowPlaying.song.value?.title ?: tr("Main", "Play")
            updateTile()
        }
    }
}
