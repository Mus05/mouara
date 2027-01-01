package com.mouara.music

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.mouara.music.core.IconSwitcher
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Installed over any older version: 5.0 starts with its own player once, and nothing of the user's is lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class UpgradeTest {
    private val ctx: Context get() = RuntimeEnvironment.getApplication()
    private fun from(vararg v: Pair<String, Any>) {
        val e = ctx.getSharedPreferences("mouara", Context.MODE_PRIVATE).edit().clear()
        v.forEach { (k, x) -> if (x is Int) e.putInt(k, x) else if (x is Boolean) e.putBoolean(k, x) else e.putString(k, x as String) }
        e.commit(); Prefs.init(ctx)
    }

    @Test fun fromThreeOne() {
        from("look_version" to 4, "accent" to "pearl", "app_icon" to "Drop", "player_style" to "card", "theme" to "dark", "language" to "ms")
        assertEquals("artwork", Prefs.accent.value); assertEquals("Default", Prefs.appIcon.value)
        assertEquals("6.0 starts with the poster", "poster", Prefs.playerStyle.value)
        assertEquals("dark", Prefs.theme.value); assertEquals("ms", Prefs.language.value)
        assertEquals(R.drawable.icon5_default_fg, IconSwitcher.current().fg); assertEquals(R.drawable.icon5_default_bg, IconSwitcher.current().bg)
    }

    @Test fun fromThreeOhAndFromTheOriginal() {
        from("look_version" to 3, "player_style" to "card"); assertEquals("poster", Prefs.playerStyle.value)
        from("player_style" to "card", "accent" to "ocean", "app_icon" to "Ocean")
        assertEquals("poster", Prefs.playerStyle.value); assertEquals("ocean", Prefs.accent.value); assertEquals("Ocean", Prefs.appIcon.value)
        // Chosen again in 6.0 it stays, also after the next start.
        Prefs.playerStyle.value = "card"; Prefs.init(ctx); assertEquals("card", Prefs.playerStyle.value)
    }

    /** 6.0 takes over the look once; what somebody chose on purpose for reading or listening stays. */
    @Test fun fromFive() {
        from("look_version" to 6, "player_style" to "disc", "font" to "plus_jakarta_sans", "lyrics_font" to "caveat", "nav_labels" to true, "fx5_scrub" to "wave", "fx3_mini_ring" to true, "accent" to "ocean")
        assertEquals("poster", Prefs.playerStyle.value); assertEquals("inter", Prefs.font.value); assertEquals("caveat", Prefs.lyricsFont.value); assertEquals("cover", Prefs.backdropKind.value)
        assertEquals(false, Prefs.navLabels.value); assertEquals("plain", com.mouara.music.core.Fx.scrubStyle.value); assertEquals(false, com.mouara.music.core.Fx.miniRing.value); assertEquals("ocean", Prefs.accent.value)
        // The choice of afterwards is not taken away again.
        Prefs.playerStyle.value = "disc"; Prefs.navLabels.value = true; Prefs.font.value = "plus_jakarta_sans"; Prefs.init(ctx)
        assertEquals("disc", Prefs.playerStyle.value); assertEquals(true, Prefs.navLabels.value); assertEquals("plus_jakarta_sans", Prefs.font.value)
    }

    /** Android remembers which entry was switched on, also across an update. Whichever it was must still open Mouara. */
    @Test fun everyIconEverOfferedStillOpensTheApp() {
        val pm = ctx.packageManager
        listOf("Default", "Cocoa", "Drop", "Midnight", "Pearl", "Sunset", "Ocean", "Aurora").forEach { k ->
            val info = pm.getActivityInfo(ComponentName(ctx.packageName, "com.mouara.music.Icon$k"), PackageManager.MATCH_DISABLED_COMPONENTS)
            assertEquals("com.mouara.music.MainActivity", info.targetActivity)
        }
        // Coming from "Drop", then choosing another: exactly one entry is left.
        pm.setComponentEnabledSetting(ComponentName(ctx.packageName, "com.mouara.music.IconDrop"), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, 0)
        IconSwitcher.apply(ctx, "Ocean")
        val on = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(ctx.packageName), 0).map { it.activityInfo.name.substringAfterLast('.') }
        assertEquals(listOf("IconOcean"), on)
    }

    /** The library is read on another thread now. A like in the very first moment must join it, not replace it. */
    @Test fun nothingIsLostWhileTheLibraryLoads() {
        val songs = (1..3000).map { Song("s$it", "Lagu $it", listOf(ArtistRef("Artis"))) }
        val f = File(ctx.filesDir, "library.json")
        f.writeText(Net.json.encodeToString(LibraryData.serializer(), LibraryData(liked = songs, likedAt = songs.associate { it.id to 1L })))
        Library.init(ctx)
        Library.setLiked(Song("baru", "Baru", listOf(ArtistRef("Artis"))), true)
        assertEquals(3001, Library.data.value.liked.size)
        // Several savers at once leave one whole file.
        (1..6).map { Thread { Library.saveNow() }.apply { start() } }.forEach { it.join() }
        val back = Net.json.decodeFromString(LibraryData.serializer(), f.readText())
        assertEquals(3001, back.liked.size); assertTrue(back.likedAt.containsKey("baru"))
        val t = f.lastModified(); f.setLastModified(1000L); Library.saveNow(); assertEquals("nothing changed, nothing written", 1000L, f.lastModified()); assertTrue(t > 0)
    }
}
