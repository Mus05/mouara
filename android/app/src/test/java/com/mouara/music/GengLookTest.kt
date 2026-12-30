package com.mouara.music

import android.graphics.Bitmap
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.geng.Card
import com.mouara.music.geng.Door
import com.mouara.music.geng.FakeDeck
import com.mouara.music.geng.Geng
import com.mouara.music.geng.GengClient
import com.mouara.music.geng.GengPrefs
import com.mouara.music.geng.JamSession
import com.mouara.music.geng.Jams
import com.mouara.music.geng.Listener
import com.mouara.music.geng.Lists
import com.mouara.music.geng.Match
import com.mouara.music.geng.MemoryCloud
import com.mouara.music.geng.MemoryServer
import com.mouara.music.geng.Person
import com.mouara.music.geng.Pictures
import com.mouara.music.geng.Place
import com.mouara.music.geng.Room
import com.mouara.music.geng.Taste
import com.mouara.music.geng.signUp
import com.mouara.music.ui.components.Overlay
import com.mouara.music.ui.nav.Nav
import com.mouara.music.ui.nav.Route
import com.mouara.music.ui.nav.Tab
import com.mouara.music.ui.shell.MainShell
import com.mouara.music.ui.theme.MouaraTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test

/** The gang's screens with four made-up friends, to look at. */
abstract class GengLookTest : LookTest() {
    private val server = MemoryServer()
    private val friends = ArrayList<Listener>()
    private lateinit var app: GengClient
    private lateinit var g: String

    @After fun away() { Jams.preview(null); friends.forEach { it.off() }; while (Overlay.dismissTop()) Unit }

    private fun <T> doing(block: suspend () -> T): T { val t = System.nanoTime(); val d = CoroutineScope(Dispatchers.Default).async { block() }; repeat(3000) { if (d.isCompleted) { val ms = (System.nanoTime() - t) / 1_000_000; if (ms > 1500) println("a slow step: $ms ms"); return d.getCompleted() }; org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(5)); Thread.sleep(5) }; throw AssertionError("stuck") }
    private fun friend(name: String, tone: Int, bio: String = "") = Listener(name, server).also { friends += it; doing { it.app.signUp(Person(name, tone = tone, bio = bio)) } }
    private fun root() { while (Nav.depth > 1) Nav.pop() }

    private fun fill() {
        app = Geng.use(MemoryCloud(server), App.scope)
        GengPrefs.keep(Person("Mus", tone = 1, bio = "Jiwang tapi rock")); app.signUp(GengPrefs.person)
        g = doing { app.create("Geng Lepak", 2, listOf("umum", "lagu", "cadangan")) }
        val code = (server.at(server.root.value, "codes/$g") as JsonPrimitive).content
        val siti = friend("Siti", 0, "Pencari lagu lama"); val abu = friend("Abu Bakar", 3); val mira = friend("Mira", 4); val dan = friend("Danial", 6)
        listOf(siti, abu, mira, dan).forEach { f -> doing { f.app.join(code) } }; go(3)
        val s = siti.app.me!!; val now = server.time()
        doing { siti.app.tell(songs[3], 71_000, true, Door.OPEN); abu.app.tell(songs[3], 71_000, true, Door.OPEN, with = s); mira.app.tell(songs[5], 20_000, true, Door.ASK) }
        dan.cloud.drop()
        val ch = (server.at(server.root.value, "channels/$g") as kotlinx.serialization.json.JsonObject).keys.sorted(); val umum = Place(g, ch[0])
        doing {
            val a = Room(app, umum); val b = Room(siti.app, umum); val c = Room(abu.app, umum); val d = Room(mira.app, umum)
            val k = b.say("wei dengar lagu ni 🔥 best gila"); b.say("", card = Card(songs[3])); c.say("dah join kau 😂 @Mus mana kau", to = setOf(app.me!!))
            val m = a.say("jap aku tengah makan", re = k); b.react(k, "🔥", true); c.react(k, "🔥", true); a.react(k, "🔥", true); d.react(k, "❤️", true)
            d.sayMedia(Room.VOICE, "AA", ms = 14_000, wave = "0123456787654345678998765432123454321012"); a.say("🎧🔥"); b.edit(b.say("malam ni jam 9 kita dengar sama sama, aku jadi DJ"), "malam ni jam 9 kita dengar sama-sama, aku jadi DJ"); b.pin(b.messages(1).first().last(), true)
            Room(abu.app, Place(g, ch[1])).say("ada cadangan lagu raya?"); Room(mira.app, Place.between(g, mira.app.me!!, app.me!!)).say("eh playlist kau best la")
            val l = Lists(siti.app); l.share(mapOf("p1" to ("Lagu Hujan" to songs.take(9)), "p2" to ("Kenangan 2009" to songs.drop(5).take(7)), Geng.LIKED to (Geng.LIKED to songs.take(3))))
            val id = l.newGangList(g, "Roadtrip Pantai Timur"); l.addToGangList(g, id, songs.take(6)); Lists(mira.app).addToGangList(g, id, songs.drop(8).take(4)); listId = id
            fun taste(vararg x: Pair<String, Long>, from: Int, h: Long) = Taste(x.map { Taste.Liking(it.first, it.second) }, songs.drop(from).take(9), songs.drop(from).take(6).mapIndexed { i, q -> Taste.Played(q, 9 - i) }, h * 3600_000)
            l.tellTaste(taste("Nadia Rahman" to 9000, "Kota Senja" to 5000, "Akar & Angin" to 3000, "Yuna" to 900, from = 0, h = 19)); Lists(mira.app).tellTaste(taste("A" to 9, "B" to 5, "C" to 3, from = 2, h = 8))
            Lists(app).tellTaste(taste("Nadia Rahman" to 7000, "Mouara Band" to 5000, "Kota Senja" to 4000, from = 1, h = 12))
        }
        who = s; umumPlace = umum
        assertTrue(Match.percent(Taste(), Taste()) == null)
    }
    private lateinit var who: String
    private lateinit var umumPlace: Place
    private lateinit var listId: String

    protected fun tourGang(theme: String) {
        Prefs.theme.value = theme; play()
        GengPrefs.name.value = "Mus"
        val c = Geng.use(MemoryCloud(server), App.scope); assertTrue(c.me == null)
        rule.setContent { MouaraTheme { MainShell() } }
        ui { Nav.select(Tab.Geng); root() }; snap("$theme-geng-0welcome")
        fill(); go(4); snap("$theme-geng-1home")
        rule.onAllNodes(hasScrollToIndexAction())[0].performScrollToIndex(6); snap("$theme-geng-2home")
        ui { Nav.push(Route.GengChat(umumPlace, "umum")) }; go(4); snap("$theme-geng-3chat")
        ui { root(); Nav.push(Route.GengFriend(g, who)) }; go(3); snap("$theme-geng-4friend")
        ui { root(); Nav.push(Route.GengList(g, "", listId, "Roadtrip Pantai Timur")) }; go(3); snap("$theme-geng-5list")
        ui { root(); Nav.push(Route.GengChart(g)) }; go(3); snap("$theme-geng-6chart")
        ui { root(); Nav.push(Route.GengMe) }; go(2); snap("$theme-geng-7me")
        ui { root(); com.mouara.music.ui.geng.inviteSheet(app, g, app.gangs.value!!.getValue(g), true) }; go(3); snap("$theme-geng-8invite"); ui { Overlay.dismissTop() }

        val host = friends[0]; doing { host.here { host.session(g, host.app.me!!).open(songs.drop(3).take(8), 0, 71_000, true, true) }; friends[1].here { friends[1].session(g, host.app.me!!).enter() } }
        val jam = JamSession(app, g, host.app.me!!, FakeDeck(20), App.scope); doing { jam.enter() }; go(3)
        ui { Jams.preview(jam); Nav.playerOpen = true }; go(3)
        doing { host.here { host.jam.cheer("🔥") }; friends[1].here { friends[1].jam.cheer("❤️") } }; snap("$theme-geng-9player")
        // Once more, caught while they are on their way.
        doing { host.here { host.jam.cheer("🔥") }; friends[1].here { friends[1].jam.cheer("🎶") } }; repeat(3) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(30)); Thread.sleep(40); rule.mainClock.advanceTimeBy(200) }; save("$theme-geng-9cheers")
        ui { com.mouara.music.ui.geng.jamSheet(jam) }; go(2); snap("$theme-geng-9sheet"); ui { Overlay.dismissTop() }
        ui { com.mouara.music.playback.PlayerConn.queue.value = songs.drop(3).take(8); Nav.queueOpen = true }; snap("$theme-geng-9queue"); ui { Nav.queueOpen = false; Nav.playerOpen = false }
    }

    protected fun tour41(theme: String) {
        Prefs.theme.value = theme; play(); GengPrefs.name.value = "Mus"; Geng.use(MemoryCloud(server), App.scope); rule.setContent { MouaraTheme { MainShell() } }; fill(); go(3)
        val ali = friends[0]; val circle = com.mouara.music.geng.Circle(ali.app); val room = Room(ali.app, umumPlace)
        doing { circle.tellStatus("tengah drive balik kampung"); circle.plan(g, "Dengar album baharu Yuna", System.currentTimeMillis() + 26 * 3600_000); circle.choose(g, songs[2], "sesuai untuk hari hujan"); room.ask("Bila nak dengar sama-sama?", listOf("Jumaat malam", "Sabtu petang", "Ahad"))
            room.stick(4, "🔥"); room.say("“Hujan di tepi jendela”", card = Card(songs[3]), pos = 71_000, line = "Hujan turun di tepi jendela, mengingatkan aku padamu"); room.say("🎵 1:11", card = Card(songs[5]), pos = 71_000) }
        doing { val r = Room(friends[1].app, umumPlace); val q = r.messages(40).first { l -> l.any { it.msg.poll.isNotEmpty() } }.first { it.msg.poll.isNotEmpty() }; r.vote(q, 1); Room(friends[2].app, umumPlace).vote(q, 1); Room(app, umumPlace).vote(q, 0); com.mouara.music.geng.Circle(friends[1].app).haveRead(umumPlace) }
        ui { Nav.select(Tab.Geng); root() }; go(3); snap("$theme-g41-1home"); ui { Nav.push(Route.GengChat(umumPlace, "umum")) }; go(4); snap("$theme-g41-2chat")
        ui { com.mouara.music.ui.geng.stickerSheet(room, "") {} }; snap("$theme-g41-3stickers"); ui { Overlay.dismissTop() }; go(3); ui { com.mouara.music.ui.geng.chatMenu(Room(app, umumPlace), "umum", emptyMap(), false, 1) {} }; snap("$theme-g41-4menu"); ui { Overlay.dismissTop() }; go(3)
        doing { ali.here { ali.session(g, ali.app.me!!).open(songs.drop(3).take(8), 0, 71_000, true, true) } }; val jam = JamSession(app, g, ali.app.me!!, FakeDeck(20), App.scope); doing { jam.enter() }; go(3)
        doing { ali.here { ali.jam.extra.change { it.copy(name = "Malam Minggu", turn = 2, sing = true) }; ali.jam.extra.say("part ni sedap gila"); ali.jam.extra.heart(ali.jam.queue.value[2].key) }; server.write(mapOf("${com.mouara.music.geng.At.jam(g, ali.app.me!!)}/pick" to kotlinx.serialization.json.Json.encodeToJsonElement(com.mouara.music.geng.PickNext.serializer(), com.mouara.music.geng.PickNext(ali.jam.now.value!!.entry, songs.take(3))))) }
        ui { root(); Jams.preview(jam); Nav.playerOpen = true }; go(3); snap("$theme-g41-5player"); ui { com.mouara.music.ui.geng.jamSettings(ali.jam) }; snap("$theme-g41-6settings"); ui { Overlay.dismissTop() }; go(3); ui { com.mouara.music.ui.geng.jamSheet(jam) }; snap("$theme-g41-7sheet"); ui { Overlay.dismissTop() }; go(3)
        doing { server.write(mapOf("${com.mouara.music.geng.At.jam(g, ali.app.me!!)}/quiz" to kotlinx.serialization.json.Json.encodeToJsonElement(com.mouara.music.geng.Quiz.serializer(), com.mouara.music.geng.Quiz(3, 10, songs.take(4).map { it.title + " · " + it.artistText }, 1, 0, mapOf(ali.app.me!! to 25, app.me!! to 15))))) }; go(3); snap("$theme-g41-8quiz")
    }
}

class GengLookDarkTest : GengLookTest() { @Test fun dark() = tourGang("dark") }
class GengLookLightTest : GengLookTest() { @Test fun light() = tourGang("light") }
