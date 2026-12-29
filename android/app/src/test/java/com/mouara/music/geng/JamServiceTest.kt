package com.mouara.music.geng

import android.os.Looper
import com.mouara.music.App
import com.mouara.music.core.Prefs
import com.mouara.music.playback.NowPlaying
import com.mouara.music.playback.PlaybackService
import com.mouara.music.playback.PlayerConn
import com.mouara.music.playback.toMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.time.Duration

/** Listening together in the app's real player service. The friend is a simulated phone on the same database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JamServiceTest {
    private val server = MemoryServer()
    private lateinit var svc: ServiceController<PlaybackService>
    private lateinit var app: GengClient
    private lateinit var siti: Listener
    private lateinit var g: String
    private val p get() = svc.get().player
    private fun ids() = (0 until p.mediaItemCount).map { p.getMediaItemAt(it).mediaId }
    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    /** Lets both phones get on with it. */
    private fun wait(what: String, ok: () -> Boolean) { repeat(400) { if (ok()) return; idle(10); Thread.sleep(8) }; throw AssertionError("never: $what; here ${ids()} at ${p.currentMediaItemIndex}, session ${Jams.session.value?.now?.value}; player state ${p.playbackState}, error ${p.playerError?.cause}, told ${live()?.song?.id}/${live()?.playing}, note ${NowPlaying.error.value}") }
    private fun <T> doing(block: suspend () -> T): T { val d = CoroutineScope(Dispatchers.Default).async { block() }; wait("done") { d.isCompleted }; return d.getCompleted() }

    @Before fun start() {
        com.mouara.music.yt.Streams.stub = { kotlinx.coroutines.awaitCancellation() } // for ever loading, never refused
        Prefs.autoRadio.value = false; Prefs.lyricsOn.value = false; GengPrefs.door.value = Door.OPEN
        app = Geng.use(MemoryCloud(server), App.scope)
        siti = Listener("Siti", server)
        doing { app.signUp(Person("Ali")); siti.app.signUp(Person("Siti")) }
        g = doing { app.create("G", 0, listOf("umum")) }
        doing { siti.app.join((server.at(server.root.value, At.code(g)) as JsonPrimitive).content) }
        wait("both in") { app.gangs.value?.size == 1 && siti.app.gangs.value?.size == 1 }
        svc = Robolectric.buildService(PlaybackService::class.java).create()
        p.setMediaItems((0..4).map { song("s$it").toMediaItem() }, 1, 40_000); PlayerConn.line = svc.get().remote; idle(50)
    }
    @After fun stop() { com.mouara.music.yt.Streams.stub = null; PlayerConn.line = null; svc.destroy(); idle(200); siti.off() }

    private fun live() = (server.at(server.root.value, At.live(g, app.me!!))).read<Live>()

    @Test fun aFriendComesInAndEveryButtonWorksForBoth() {
        p.playWhenReady = true; p.prepare()
        wait("the gang sees it") { live()?.song?.id == "s1" && live()?.playing == true }
        doing { siti.here { siti.session(g, app.me!!).enter() } }
        wait("open") { Jams.on && siti.jam.queue.value.size == 4 && siti.deck.on }
        assertEquals("what was over is gone, the song itself stays", listOf("s1", "s2", "s3", "s4"), ids()); assertEquals(0, p.currentMediaItemIndex)
        assertTrue("from the same place", siti.deck.position >= 40_000)

        PlayerConn.next(); wait("both at s2") { ids()[p.currentMediaItemIndex] == "s2" && siti.jam.current?.song?.id == "s2" && siti.deck.list.getOrNull(1)?.key == siti.deck.key }
        PlayerConn.playNext(song("wish")); wait("queued for both") { ids().getOrNull(2) == "wish" && siti.deck.list.getOrNull(2)?.song?.id == "wish" }
        PlayerConn.pause(); wait("both silent") { !p.playWhenReady && !siti.deck.on }
        doing { siti.here { siti.jam.play() } }; wait("she starts it again") { p.playWhenReady && siti.deck.on }
        svc.get().onStartCommand(android.content.Intent(PlaybackService.ACTION_NEXT), 0, 1); wait("a widget's button too") { siti.jam.current?.song?.id == "wish" }
        PlayerConn.play(listOf(song("a"), song("b"), song("c")), 1); wait("another list") { siti.jam.current?.song?.id == "b" && ids()[p.currentMediaItemIndex] == "b" }
        assertTrue("the queue is still there", "s4" in ids())
        PlayerConn.removeAt(ids().indexOf("s3")); wait("removed") { "s3" !in ids() && siti.jam.queue.value.none { it.song.id == "s3" } }

        doing { siti.here { siti.jam.leave() } }; idle(21_000)
        wait("alone again") { !Jams.on }; assertEquals("the song goes on", "b", ids()[p.currentMediaItemIndex]); assertTrue(p.playWhenReady)
        PlayerConn.next(); assertEquals("and the buttons are the player's own", "c", ids()[p.currentMediaItemIndex])
        wait("nothing is left behind") { server.at(server.root.value, At.jam(g, app.me!!)) == null }
    }

    @Test fun goingToAFriendAndBack() {
        doing { siti.here { siti.app.tell(song("h1"), 60_000, true, Door.ASK) }; siti.here { siti.session(g, siti.app.me!!).open(listOf(song("h1"), song("h2")), 0, 60_000, true, false) } }
        val her = doing { app.friends(g).first { l -> l.any { it.person.name == "Siti" && it.live.listening } } }.first { it.person.name == "Siti" }
        Jams.join(g, her); wait("asked") { server.at(server.root.value, At.jamAsk(g, her.id, app.me!!)) != null }; assertFalse(Jams.on)
        server.write(mapOf(At.jamAsk(g, her.id, app.me!!) to JsonPrimitive("yes")))
        wait("in") { Jams.session.value?.now?.value != null && ids() == listOf("h1", "h2") }
        assertTrue("where she is", p.currentPosition >= 60_000); wait("playing") { p.playWhenReady }; assertEquals("Bersama Siti", NowPlaying.queueName.value.replace("With", "Bersama"))
        wait("others see with whom") { live()?.with == her.id }

        PlayerConn.pause(); wait("only here") { !p.playWhenReady }; assertTrue("she hears on", siti.deck.on); assertTrue(Jams.session.value!!.held.value)
        PlayerConn.toggle(); wait("back in") { p.playWhenReady && p.currentPosition >= 60_000 }
        Jams.leave(); wait("own songs again") { !Jams.on && ids() == (0..4).map { "s$it" } }
        assertEquals(1, p.currentMediaItemIndex); assertEquals(40_000, p.currentPosition); assertFalse("it was paused before", p.playWhenReady); assertTrue(siti.deck.on)
        wait("gone from her list") { siti.jam.people.value == listOf(her.id) }
    }

    @Test fun nobodySeesWhatIsHidden() {
        p.playWhenReady = true; p.prepare(); wait("seen") { live()?.song != null }
        GengPrefs.shows.value = false; try { wait("hidden") { live()?.song == null && live()?.playing == false } } finally { GengPrefs.shows.value = true }
    }
}
