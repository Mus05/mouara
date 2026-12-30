package com.mouara.music

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.geng.SharedPlayer
import com.mouara.music.lyrics.LyricLine
import com.mouara.music.lyrics.LyricWord
import com.mouara.music.lyrics.Lyrics
import com.mouara.music.lyrics.LyricsEdit
import com.mouara.music.lyrics.LyricsRepo
import com.mouara.music.lyrics.Meaning
import com.mouara.music.ui.player.LyricCards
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
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Features 321-335. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class Lyrics42Test {
    private val dir = File(RuntimeEnvironment.getApplication().cacheDir, "lt").apply { deleteRecursively(); mkdirs() }
    private val was = LyricsRepo.cacheDir to LyricsRepo.filesDir
    @Before fun begin() { Library.replaceAll(LibraryData()); LyricsRepo.cacheDir = File(dir, "c").apply { mkdirs() }; LyricsRepo.filesDir = File(dir, "f").apply { mkdirs() } }
    @After fun end() { LyricsRepo.cacheDir = was.first; LyricsRepo.filesDir = was.second; Opt.shared.forEach { it.reset() } }

    private fun song(id: String) = Song(id, "Lagu", listOf(ArtistRef("Artis")), durationSec = 100)
    private fun l(vararg t: Pair<Long, String>, source: String = "X") = Lyrics(t.mapIndexed { i, (s, x) -> LyricLine(s, t.getOrNull(i + 1)?.first ?: s + 3000, x, listOf(LyricWord(s, s + 100, x))) }, true, source)

    @Test fun editingKeepsTimes() {
        val old = l(1000L to "satu", 5000L to "dua", 9000L to "tiga", 13000L to "empat")
        fun e(t: String) = LyricsEdit.retext(old, t, "K", 20_000)!!
        val a = e("satu\nDua!\ntiga\nempat"); assertEquals(listOf(1000L, 5000L, 9000L, 13000L), a.lines.map { it.start }); assertEquals("words of an untouched line stay", 1, a.lines[0].words.size); assertTrue("of a changed one they no longer fit", a.lines[1].words.isEmpty())
        val b = e("satu\nbaru\ndua\ntiga\nempat"); assertEquals(3000L, b.lines[1].start); assertEquals(5000L, b.lines[2].start)
        assertEquals(listOf(1000L, 13000L), e("satu\nempat").lines.map { it.start }); val c = e("x\ny\nz\nw"); assertEquals("all changed, as many as before", listOf(1000L, 5000L, 9000L, 13000L), c.lines.map { it.start })
        val d = e("satu\ndua\ntiga\nempat\nlima\nenam"); assertTrue(d.lines[4].start in 13001..19999 && d.lines[5].start > d.lines[4].start); assertTrue(d.lines.all { it.end > it.start })
        assertNull(LyricsEdit.retext(old, " \n ", "K")); assertFalse(LyricsEdit.retext(null, "a\nb", "K")!!.synced)
    }

    @Test fun tapping() {
        val t = LyricsEdit.timed(listOf("a", "b", "c", "d"), listOf(1000, 900), "K", 10_000)!!; assertEquals(1000L, t.lines[0].start); assertEquals("never backwards", 1050L, t.lines[1].start); assertTrue(t.lines[3].start < 10_000 && t.lines[3].start > t.lines[2].start); assertEquals(t.lines[1].start, t.lines[0].end)
        assertNull(LyricsEdit.timed(listOf("a"), emptyList(), "K", 1))
        val back = LyricsEdit.read(LyricsEdit.toLrc(t), "K")!!; assertEquals(t.lines.map { it.start / 10 }, back.lines.map { it.start / 10 }); assertFalse(LyricsEdit.read("satu\ndua", "K")!!.synced); assertNull(LyricsEdit.read("  ", "K"))
    }

    @Test fun ownWordsComeFirstAndSurviveTheCache() = runBlocking {
        val s = song("a"); LyricsRepo.store("a", l(1L to "dari internet")); assertEquals("dari internet", LyricsRepo.get(s, 0)!!.lines[0].text)
        LyricsRepo.saveOwn("a", l(1L to "tulisan aku")); assertEquals("tulisan aku", LyricsRepo.get(s, 0)!!.lines[0].text); File(dir, "c").deleteRecursively(); assertEquals("tulisan aku", LyricsRepo.get(s, 0)!!.lines[0].text)
        LyricsRepo.dropOwn("a"); assertFalse(LyricsRepo.hasOwn("a"))
    }

    @Test fun downloadedSongsKeepTheirWords() = runBlocking {
        LyricsRepo.store("a", l(1L to "simpan")); assertTrue(LyricsRepo.keep(song("a"))); File(dir, "c").deleteRecursively(); LyricsRepo.store("zz", l(1L to "x")); repeat(41) { LyricsRepo.store("f$it", l(1L to "x")) }
        assertEquals("simpan", LyricsRepo.get(song("a"), 0)!!.lines[0].text); LyricsRepo.unkeep("a"); assertFalse(File(dir, "f/lyrics-kept/a.json").exists())
        Library.markDownloaded(song("b"), true); LyricsRepo.store("b", l(1L to "terus")); assertTrue("what is found later for a downloaded song stays too", File(dir, "f/lyrics-kept/b.json").exists())
    }

    @Test fun findingByWords() {
        LyricsRepo.store("a", l(1000L to "Bulan, bawa aku pergi", 4000L to "jauh dari sini")); LyricsRepo.saveOwn("b", l(9L to "bukan yang ini"))
        assertEquals(listOf("a"), LyricsRepo.search("bulan bawa").map { it.first }); assertEquals("over the end of a line", 1000L, LyricsRepo.search("aku pergi jauh").single().second.start); assertTrue(LyricsRepo.search("bu").isEmpty()); assertTrue(LyricsRepo.search("tiada di mana").isEmpty()); assertEquals(setOf("a", "b"), LyricsRepo.known())
    }

    @Test fun theLineInTheNotification() {
        val exo = ExoPlayer.Builder(RuntimeEnvironment.getApplication()).build(); val p = SharedPlayer(exo) { null }; val heard = ArrayList<String?>()
        exo.setMediaItem(MediaItem.Builder().setUri("asset:///x").setMediaMetadata(MediaMetadata.Builder().setTitle("T").setArtist("A").build()).build())
        p.addListener(object : Player.Listener { override fun onMediaMetadataChanged(m: MediaMetadata) { heard += m.artist?.toString() } })
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); heard.clear()
        p.line = "baris satu"; assertEquals("baris satu", p.mediaMetadata.artist); assertEquals("T", p.mediaMetadata.title); p.line = "baris satu"; p.line = null; assertEquals("A", p.mediaMetadata.artist); assertEquals(listOf("baris satu", "A"), heard); exo.release()
    }

    @Test fun meanings() {
        val e = Meaning.read("rain", "[[[\"hujan\",\"rain\",null,null,5]],[[\"noun\",[\"hujan\",\"bujang\"],[]]],\"en\"]", "{\"en\":[{\"partOfSpeech\":\"Noun\",\"definitions\":[{\"definition\":\"<span>Condensed</span> water &amp; <b>drops</b>\"},{\"definition\":\"\"}]}],\"fr\":[]}")
        assertEquals("hujan", e.translation); assertEquals(listOf("hujan", "bujang"), e.senses[0].means); assertEquals("Condensed water & drops", e.definitions[0].means.single()); assertTrue(Meaning.read("x", null, null).empty); assertTrue(Meaning.read("x", "oops", "[1]").empty)
    }

    /** Asks the two services themselves. */
    @Test fun meaningsLive() = runBlocking {
        val e = Meaning.of("melancholy", "ms"); println("LIVE ${e.language} ${e.translation} ${e.senses.map { it.kind to it.means }} ${e.definitions.map { it.kind to it.means }}"); assertNotNull(e.translation); assertTrue(e.definitions.isNotEmpty())
        val m = Meaning.of("rindu", "en"); println("LIVE ${m.language} ${m.translation} ${m.definitions.map { it.kind to it.means }}"); assertNotNull(m.translation)
    }

    @Test fun cards() {
        assertTrue(androidx.core.graphics.ColorUtils.calculateLuminance(LyricCards.dark(0xFFFFFF00.toInt())) <= 0.18)
        LyricCards.styles.forEach { (k, _) -> val b = LyricCards.render(song("a"), List(6) { "Satu baris yang agak panjang untuk satu kad lirik nombor $it" }, null, listOf(0xFF33AA66.toInt()), k); assertEquals(1080, b.width) }
        assertEquals(0, Prefs.lyricsOffset.value)
    }
}
