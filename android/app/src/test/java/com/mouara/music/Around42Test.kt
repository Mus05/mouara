package com.mouara.music

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.media3.common.MediaItem
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.PlayEvent
import com.mouara.music.playback.CarShelves
import com.mouara.music.playback.ControlReceiver
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.SleepTile
import com.mouara.music.playback.toMediaItem
import com.mouara.music.widget.DreamFace
import com.mouara.music.widget.Heard
import com.mouara.music.widget.MoreWidgets
import com.mouara.music.widget.NextWidgetReceiver
import com.mouara.music.widget.Plate
import com.mouara.music.widget.WidgetActionReceiver
import com.mouara.music.yt.ArtistRef
import com.mouara.music.yt.Song
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** Features 363-376: the car, widgets, tiles, automation. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class Around42Test {
    private lateinit var svc: ServiceController<PlaybackService>
    private val app: Context get() = RuntimeEnvironment.getApplication()
    private fun song(i: Int) = Song("song$i", "Lagu $i", listOf(ArtistRef("Artis $i")), durationSec = 200)
    private val p get() = svc.get().player
    private fun idle(ms: Long = 0) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private val out = File(System.getenv("LOCALAPPDATA") + "/MuaraTools/build-mouara/shots/look").apply { mkdirs() }

    @Before fun start() {
        com.mouara.music.yt.Streams.stub = { kotlinx.coroutines.awaitCancellation() }; Prefs.autoRadio.value = false; Prefs.lyricsOn.value = false; (Opt.shared + Opt.privateToPhone).forEach { it.reset() }
        Library.replaceAll(LibraryData(liked = (0..5).map { song(it) }, likedAt = (0..5).associate { "song$it" to 1L }, playlists = listOf(LocalPlaylist("p", "Malam Minggu", (10..14).map { song(it) }), LocalPlaylist("q", "Kosong"), LocalPlaylist("z", "Simpan", listOf(song(1)))), archived = listOf("playlist:z"), history = (0..9).map { PlayEvent(song(it), System.currentTimeMillis() - it * 9 * 3600_000L, 200_000) }))
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(ComponentName(app, PlaybackService::class.java), android.os.Binder())
        svc = Robolectric.buildService(PlaybackService::class.java).create(); p.setMediaItems((0..4).map { song(it).toMediaItem() }, 1, 40_000); idle(); PlayerConn.line = p
    }
    @After fun stop() { com.mouara.music.yt.Streams.stub = null; PlayerConn.line = null; svc.destroy(); idle(); (Opt.shared + Opt.privateToPhone).forEach { it.reset() } }

    private fun <T> wait(f: ListenableFuture<T>): T { repeat(200) { if (f.isDone) return f.get(); idle(20); Thread.sleep(10) }; error("no answer") }

    @Test fun theCarSeesTheLibrary() {
        val name = ComponentName(app, PlaybackService::class.java); val i = Intent(MediaLibraryService.SERVICE_INTERFACE).setComponent(name)
        shadowOf(RuntimeEnvironment.getApplication()).setComponentNameAndServiceForBindService(name, svc.get().onBind(i))
        val b = wait(MediaBrowser.Builder(app, SessionToken(app, name)).buildAsync())
        fun kids(id: String): List<MediaItem> = wait(b.getChildren(id, 0, 100, null)).let { r -> assertEquals(LibraryResult.RESULT_SUCCESS, r.resultCode); r.value!! }
        val root = wait(b.getLibraryRoot(null)).value!!; assertEquals(CarShelves.ROOT, root.mediaId); assertEquals(listOf("recent", "liked", "lists", "downloads"), kids(root.mediaId).map { it.mediaId })
        assertEquals("neither empty nor put away", listOf("list:p"), kids("lists").map { it.mediaId }); val songs = kids("list:p"); assertEquals(5, songs.size); assertTrue(songs.all { it.mediaMetadata.isPlayable == true }); assertEquals(2, wait(b.getChildren("list:p", 1, 3, null)).value!!.size)
        assertFalse(wait(b.getChildren("nothing", 0, 10, null)).resultCode == LibraryResult.RESULT_SUCCESS)
        // One song is chosen: its whole list plays, from there on.
        b.setMediaItem(songs[2]); b.prepare(); repeat(40) { idle(20); Thread.sleep(5) }; assertEquals(5, p.mediaItemCount); assertEquals("song12", p.currentMediaItem?.mediaId); assertEquals("mouara", p.currentMediaItem?.localConfiguration?.uri?.scheme)
        // Mouara's own lists still come through as they are.
        b.setMediaItems((0..3).map { song(it).toMediaItem() }, 3, 5000); repeat(40) { idle(20); Thread.sleep(5) }; assertEquals("song3", p.currentMediaItem?.mediaId); assertEquals(4, p.mediaItemCount); assertEquals(5000L, p.currentPosition); b.release(); idle()
    }

    @Test fun shelves() { val d = Library.data.value; assertNull(CarShelves.chosen("song1", d)); assertEquals(2, CarShelves.chosen("list:p|song12", d)!!.second); assertNull(CarShelves.chosen("list:p|song1", d)); assertEquals(10, CarShelves.songs("recent", d)!!.size); assertNull(CarShelves.songs("list:x", d)) }

    @Test fun automation() {
        val i = Intent(ControlReceiver.HEAD + "NEXT"); ControlReceiver().onReceive(app, i); idle(); assertEquals("switched off: nothing happens", 1, p.currentMediaItemIndex)
        Opt.tasker.value = true; ControlReceiver().onReceive(app, i); idle(); assertEquals(2, p.currentMediaItemIndex); fun go(a: String, f: Intent.() -> Unit = {}) { ControlReceiver().onReceive(app, Intent(ControlReceiver.HEAD + a).apply(f)); idle(50) }
        go("PLAY"); assertTrue(p.playWhenReady); go("PAUSE"); assertFalse(p.playWhenReady); go("SLEEP") { putExtra("minutes", "30") }; assertTrue(NowPlaying.sleepAt.value > 0); go("SLEEP"); assertEquals(0L, NowPlaying.sleepAt.value)
        go("PLAYLIST") { putExtra("name", "malam") }; assertEquals("song10", p.currentMediaItem?.mediaId); go("PLAYLIST") { putExtra("name", "") }; assertEquals("song10", p.currentMediaItem?.mediaId); go("DESTROY")
    }

    @Test fun tilesAndButtons() { assertEquals(listOf(15, 30, 60, 0), listOf(0, 12, 30, 55).map { SleepTile.following(it) }); PlaybackService.extraButtons.forEach { Opt.notifButtons.value = "like,$it"; idle() }; Opt.notifButtons.value = ""; idle(); Opt.notifButtons.value = "junk"; idle() }

    @Test fun widgetTaps() {
        val r = WidgetActionReceiver(); r.onReceive(app, Intent(MoreWidgets.JUMP).putExtra("at", 3).putExtra("id", "song3")); idle(); assertEquals(3, p.currentMediaItemIndex); r.onReceive(app, Intent(MoreWidgets.JUMP).putExtra("at", 1).putExtra("id", "song9")); idle(); assertEquals("the queue has changed since: no wrong song", 3, p.currentMediaItemIndex)
        r.onReceive(app, Intent(MoreWidgets.LIST).putExtra("id", "p")); idle(); assertEquals("song10", p.currentMediaItem?.mediaId); r.onReceive(app, Intent(MoreWidgets.LIST).putExtra("id", "gone")); idle()
    }

    @Test fun friends() {
        fun f(n: String, i: Int, on: Boolean) = com.mouara.music.geng.Friend(n, com.mouara.music.geng.Person(n), com.mouara.music.geng.Member(), com.mouara.music.geng.Live(on = on, seen = 5, song = song(i), playing = on))
        MoreWidgets.told(app, listOf(f("Ali", 1, false), f("Mia", 2, true), f("aku", 3, true)), "aku"); assertEquals(listOf("Mia", "Ali"), MoreWidgets.heard().map { it.name }); MoreWidgets.told(app, listOf(f("Zul", 4, true)), "aku"); assertEquals(listOf("Zul", "Mia", "Ali"), MoreWidgets.heard().sortedByDescending { it.now }.map { it.name }.let { if (it[1] == "Ali") listOf(it[0], it[2], it[1]) else it }); assertTrue(MoreWidgets.heard().count { it.now } == 1)
    }

    /** Built and laid out as a launcher does it: what RemoteViews does not allow fails here. */
    @Test fun widgetsAreDrawn() = runBlocking {
        val art = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { Canvas(it).drawColor(0xFFE0569B.toInt()) }; NowPlaying.art.value = art; NowPlaying.song.value = song(1); val card = Plate.make(art, 0xFFE0569B.toInt(), 900, 400, "glass")
        fun show(name: String, rv: RemoteViews, w: Int, h: Int) { val v = rv.apply(app, FrameLayout(app)); val d = app.resources.displayMetrics.density; v.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY)); v.layout(0, 0, v.measuredWidth, v.measuredHeight); val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "42-w-$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        show("small", MoreWidgets.small(app, Plate.make(art, 0xFFE0569B.toInt(), 380, 160, "glass")), 150, 56); show("next", MoreWidgets.next(app, card, listOf(2 to song(2), 3 to song(3), 4 to song(4))), 330, 170); show("next0", MoreWidgets.next(app, card, emptyList()), 330, 170)
        show("lists", MoreWidgets.lists(app, card, MoreWidgets.chosen(Library.data.value)), 330, 130); show("lists0", MoreWidgets.lists(app, card, emptyList()), 330, 130); show("week", MoreWidgets.week(app, card, Library.data.value), 240, 150); show("friends", MoreWidgets.friends(app, card, listOf(Heard("Mia", song(2), 1, true), Heard("Ali", song(3), System.currentTimeMillis() - 7200_000, false))), 330, 170)
        for ((n, w, h) in listOf(Triple("dream", 411, 891), Triple("dream-wide", 891, 411))) { val v = DreamFace(app); v.at = 1_800_000_000_000L; v.layout(0, 0, w * 2, h * 2); val b = Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File(out, "42-$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        shadowOf(AppWidgetManager.getInstance(app)).let { assertNotNull(it) }; NextWidgetReceiver().onUpdate(app, AppWidgetManager.getInstance(app), intArrayOf(1)); assertNotNull(app.getSystemService(NotificationManager::class.java)); NowPlaying.song.value = null; NowPlaying.art.value = null
    }
}
