package com.mouara.music.playback

import com.mouara.music.core.AppDirs
import com.mouara.music.core.Fx
import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.lyrics.LyricsRepo
import com.mouara.music.yt.ResolvedStream
import com.mouara.music.yt.Song
import com.mouara.music.yt.StreamQuality
import com.mouara.music.yt.Streams
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.hdArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.math.pow

object Repeat {
    const val OFF = 0
    const val ALL = 1
    const val ONE = 2
}

object Quality {
    /** What a PC offers. "balanced" (AAC) comes from the phone app: this engine plays Opus only, so it means "best". */
    val keys = listOf("max", "best", "saver")

    fun pref() = Prefs.quality
    /** On the phone: mobile data. Here the listener says so, with "Data saver". */
    fun metered(): Boolean = Fx.dataSaver.value
    fun online(): Boolean = com.mouara.music.core.Phone.online.value
    private fun of(key: String) = when (key) { "max" -> StreamQuality.Max; "saver" -> StreamQuality.DataSaver; else -> StreamQuality.Best }
    fun current(): StreamQuality = if (Fx.dataSaver.value) StreamQuality.DataSaver else of(Prefs.quality.value)
    fun forDownload(): StreamQuality = of(Prefs.qualityDownload.value)

    /** The stream for [id]; if YouTube hands out a format that is not Opus, the next quality that is. */
    suspend fun resolve(id: String, q: StreamQuality): ResolvedStream {
        val s = Streams.resolve(id, q)
        return if (q == StreamQuality.Max && s.mimeType?.contains("webm") == false) Streams.resolve(id, StreamQuality.Best) else s
    }
}

@Serializable
private data class SavedQueue(
    val songs: List<Song>,
    val index: Int,
    val pos: Long,
    val name: String = "",
    val radioFor: String? = null,
    val radioCont: String? = null,
)

/**
 * The player: queue, shuffle/repeat, endless radio, lyrics, artwork colours, sleep timer and history.
 * It is the PC counterpart of the phone app's PlayerConn + PlaybackService, driving [AudioEngine].
 * All state is touched on the UI thread; the engine reports back from its own thread.
 */
object PlayerConn : AudioEngine.Listener {
    val engine = AudioEngine().also { it.listener = this }
    val queue = MutableStateFlow<List<Song>>(emptyList())
    val index = MutableStateFlow(0)
    val shuffle = MutableStateFlow(false)
    val repeat = MutableStateFlow(Repeat.OFF)
    val connected = MutableStateFlow(true)
    /** Told which song is about to start because somebody asked for it (for the tap animation). */
    var onStart: ((Song) -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var token = 0
    private var wantPlay = false
    private var resumeAt = 0L
    private var ended = false
    private var retries = 0
    /** Where the last failure was: a song that then plays on for a while has earned its retries back. */
    private var failedAt = 0L
    private var ticker: Job? = null
    private var sleepJob: Job? = null
    private var sleepFade = 1f
    /** 1..0 while the sleep timer lets the music sink. */
    val fade: Float get() = sleepFade
    /** Counts the jumps the user makes, so the video window can follow them. */
    var seeks = 0
        private set
    private var listenStart = 0L
    private var listened = 0L
    private var lastSong: Song? = null

    /** Shuffle: the order indices are visited in, and how far along we are. */
    private var order: List<Int> = emptyList()

    /** Endless radio state: the seed song and YouTube's continuation token. */
    private var radioSeed: String? = null
    private var radioCont: String? = null
    private var radioBusy = false
    private var advanceWhenExtended = false
    private val queueFile by lazy { File(AppDirs.data, "queue.json") }

    val current: Song? get() = queue.value.getOrNull(index.value)

    fun init() {
        AudioFx.load()
        scope.launch { Prefs.fadeSecs.flow.collect { engine.fadeSecs = it } }
        // The video window has a clock of its own, so with it the music runs at its normal pace.
        scope.launch { kotlinx.coroutines.flow.combine(Prefs.speed.flow, Prefs.pitch.flow, VideoMode.state) { s, p, v -> if (v == VideoMode.State.On) 1f to 1f else s to p }.collect { (s, p) -> engine.tempo.speed = s; engine.tempo.pitch = p } }
        applyVolume()
        scope.launch { Prefs.volume.flow.collect { applyVolume() } }
        scope.launch { Prefs.normalize.flow.collect { applyNormalization(NowPlaying.stream.value?.loudnessDb) } }
        restoreQueue()
        scope.launch(Dispatchers.IO) { Streams.prewarm() }
    }

    /** Developer switch: play silently while the app is being driven by a test script. */
    internal val muted = System.getProperty("mouara.mute") == "true"

    private fun applyVolume() { engine.volume = if (muted) 0f else Prefs.volume.value.coerceIn(0f, 1f).pow(2) * sleepFade }

    /** YouTube reports loudness relative to its target; turn loud masters down so songs sit together. */
    private fun applyNormalization(db: Double?) {
        engine.gain = if (Prefs.normalize.value && db != null && db > 0) 10.0.pow(-db / 20.0).toFloat().coerceIn(0.2f, 1f) else 1f
    }

    // ------------------------------------------------------------------ engine callbacks (audio thread)

    override fun onReady(token: Int, durationMs: Long) = post(token) { if (durationMs > 0) NowPlaying.duration.value = durationMs }
    override fun onBuffering(token: Int, buffering: Boolean) = post(token) { NowPlaying.buffering.value = buffering }
    override fun onEnded(token: Int) = post(token) { songEnded() }
    override fun onError(token: Int, error: Throwable) = post(token) { songFailed(error) }

    private fun post(t: Int, block: () -> Unit) { scope.launch { if (t == token) block() } }

    /** Called on the audio thread: finds the bytes for a song (cache first, then YouTube). */
    private fun openSource(song: Song, t: Int): ByteSource {
        val id = VideoMode.clipFor(song) ?: song.id
        cachedFor(id)?.let { f ->
            val db = Prefs.keyValue.getString("ld_$id")?.toDoubleOrNull()
            scope.launch {
                if (t == token) {
                    NowPlaying.badge.value = "Opus · " + tr("disimpan", "cached")
                    applyNormalization(db)
                }
            }
            return FileSource(f)
        }
        val s = resolve(id)
        s.loudnessDb?.let { Prefs.keyValue.putString("ld_$id", it.toString()) }
        scope.launch { if (t == token) { NowPlaying.onStreamResolved(song.id, s); applyNormalization(s.loudnessDb) } }
        return HttpChunkSource(s, AudioCache.file(id, s.itag)) {
            Streams.invalidate(id)
            runCatching { resolve(id) }.getOrNull()
        }
    }

    /** The kept file, unless it is a data-saver copy and better sound is wanted now. */
    private fun cachedFor(id: String): File? = AudioCache.find(id)?.takeIf {
        Prefs.quality.value == "saver" || Fx.dataSaver.value || Library.isDownloaded(id) || it.nameWithoutExtension.substringAfterLast('_') !in setOf("139", "249", "250", "599", "600")
    }

    /** The same song from another source (its video's sound, or back), from [ms]. */
    internal fun restartAt(ms: Long) { if (current != null && engine.hasSession && !ended) { seeks++; startCurrent(wantPlay, ms.coerceAtLeast(0)) } }

    /** Quality or output changed: carry on from the same moment with the new one. */
    fun reloadStream() {
        val s = current ?: return
        if (!engine.hasSession || ended) return
        Streams.invalidate(s.id)
        startCurrent(wantPlay, NowPlaying.position.value)
    }

    private fun resolve(id: String): ResolvedStream = runBlocking(Dispatchers.IO) { Quality.resolve(id, Quality.current()) }

    // ------------------------------------------------------------------ transitions

    private fun startCurrent(play: Boolean, startMs: Long = 0, flush: Boolean = true) {
        val s = current ?: return
        flushListen()
        token++
        val t = token
        ended = false
        wantPlay = play
        resumeAt = 0
        NowPlaying.song.value = s
        NowPlaying.position.value = startMs
        NowPlaying.duration.value = (s.durationSec ?: 0) * 1000L
        NowPlaying.error.value = null
        NowPlaying.badge.value = ""
        NowPlaying.stream.value = null
        NowPlaying.buffered.value = 0f
        NowPlaying.playing.value = play
        if (lastSong?.id != s.id) { Loop.clear(); retries = 0; failedAt = 0L; onNewSong(s); VideoMode.onSong(s) }
        lastSong = s
        engine.start(t, startMs, play, flush) { openSource(s, t) }
        if (play) { listenStart = System.currentTimeMillis(); startTicker() }
        preloadNext()
        maybeExtendRadio()
        saveQueue()
    }

    private fun songEnded() {
        flushListen()
        if (NowPlaying.sleepEndOfSong.value) {
            NowPlaying.sleepEndOfSong.value = false; NowPlaying.sleepAt.value = 0
            stopAtEnd(); return
        }
        if (NowPlaying.sleepSongs.value > 0 && --NowPlaying.sleepSongs.value == 0) { stopAtEnd(); return }
        if (repeat.value == Repeat.ONE) { startCurrent(true, flush = false); return }
        val n = nextIndex()
        if (n != null) { index.value = n; startCurrent(true, flush = false); return }
        stopAtEnd()
        maybeExtendRadio(force = true)
    }

    private fun stopAtEnd() {
        ended = true
        wantPlay = false
        NowPlaying.playing.value = false
        saveQueue()
    }

    private fun songFailed(e: Throwable) {
        val s = current ?: return
        val id = VideoMode.clipFor(s) ?: s.id
        val at = NowPlaying.position.value
        com.mouara.music.core.CrashLog.record("playback of $id (${NowPlaying.badge.value}, itag ${NowPlaying.stream.value?.itag}, ${NowPlaying.stream.value?.client}) at ${at / 1000} s, try $retries", e)
        if (at - failedAt > 20_000) retries = 0
        failedAt = at
        if (retries < 3) {
            // Continue from the same spot; after a refusal with another stream, not the same one again.
            retries++
            if (e is RefusedException || e.cause is RefusedException) Streams.refused(id) else Streams.invalidate(id)
            startCurrent(wantPlay, NowPlaying.position.value)
            return
        }
        val offline = e is java.net.UnknownHostException || e.cause is java.net.UnknownHostException
        if (offline) {
            NowPlaying.error.value = tr("Tiada internet. Sambung semula dan tekan main.", "No internet. Reconnect and press play.")
            resumeAt = NowPlaying.position.value
            engine.stop(); ended = true; wantPlay = false; NowPlaying.playing.value = false; NowPlaying.buffering.value = false
            return
        }
        val n = nextIndex()
        if (n != null) {
            index.value = n; startCurrent(true)
            NowPlaying.error.value = tr("Lagu tadi tak dapat dimainkan, beralih ke lagu seterusnya.", "That song couldn't be played. Skipped ahead.")
        } else {
            NowPlaying.error.value = tr("Lagu ini tak dapat dimainkan.", "This song can't be played.")
            engine.stop(); stopAtEnd(); NowPlaying.buffering.value = false
        }
    }

    private fun nextIndex(): Int? {
        val n = queue.value.size
        if (n == 0) return null
        if (shuffle.value) {
            if (order.size != n) reshuffle()
            val at = order.indexOf(index.value)
            return order.getOrNull(at + 1) ?: if (repeat.value == Repeat.ALL) { reshuffle(keepCurrentFirst = false); order.firstOrNull() } else null
        }
        val i = index.value + 1
        return if (i < n) i else if (repeat.value == Repeat.ALL) 0 else null
    }

    private fun prevIndex(): Int? {
        if (shuffle.value) return order.getOrNull(order.indexOf(index.value) - 1)
        val i = index.value - 1
        return if (i >= 0) i else if (repeat.value == Repeat.ALL) queue.value.lastIndex else null
    }

    private fun reshuffle(keepCurrentFirst: Boolean = true) {
        val all = queue.value.indices.shuffled()
        order = if (keepCurrentFirst) listOf(index.value) + all.filter { it != index.value } else all
    }

    private fun onNewSong(s: Song) {
        NowPlaying.lyrics.value = null
        NowPlaying.line.value = -1
        if (Prefs.lyricsOn.value) scope.launch {
            NowPlaying.lyricsLoading.value = true
            val l = runCatching { LyricsRepo.get(s, (s.durationSec ?: 0) * 1000L) }.getOrNull()
            if (NowPlaying.song.value?.id == s.id) { NowPlaying.lyrics.value = l; updateLine() }
            NowPlaying.lyricsLoading.value = false
        }
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                val hd = if (Prefs.hdArtwork.value && !Fx.dataSaver.value) hdArt(s.thumbnail, 900) else s.thumbnail
                hd?.let { ArtColors.load(it) } ?: s.thumbnail?.let { ArtColors.load(it) }
            }
            if (NowPlaying.song.value?.id != s.id) return@launch
            NowPlaying.art.value = bmp
            if (bmp != null) withContext(Dispatchers.Default) { runCatching { ArtColors.apply(bmp) } }
        }
    }

    /** Reloads lyrics for the current song (after the user changes provider or asks again). */
    fun reloadLyrics(only: String? = null) {
        val s = NowPlaying.song.value ?: return
        scope.launch {
            NowPlaying.lyricsLoading.value = true
            val l = runCatching { LyricsRepo.get(s, NowPlaying.duration.value, force = true, only = only) }.getOrNull()
            if (NowPlaying.song.value?.id == s.id && (l != null || only == null)) { NowPlaying.lyrics.value = l; updateLine() }
            NowPlaying.lyricsLoading.value = false
        }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            var n = 0
            while (isActive && wantPlay) {
                Loop.jump(engine.positionMs)?.let { if (engine.hasSession && !ended) seek(it) }
                tick()
                if (++n % 120 == 0) saveQueue()
                if (n % 300 == 0) EarRest.minute()
                delay(200)
            }
            tick()
        }
    }

    private fun tick() {
        if (!engine.hasSession) return
        NowPlaying.position.value = engine.positionMs
        NowPlaying.buffered.value = engine.buffered
        // Known to stop early: change streams now, while there is still music in hand, instead of when it runs dry.
        (engine.failed as? RefusedException)?.let { songFailed(it); return }
        updateLine()
    }

    private fun updateLine() {
        val l = NowPlaying.lyrics.value
        val idx = l?.indexAt(VideoMode.toSong(NowPlaying.position.value) + Prefs.lyricsOffset.value + 120) ?: -1
        if (idx != NowPlaying.line.value) NowPlaying.line.value = idx
    }

    private fun flushListen() {
        val s = lastSong ?: return
        if (listenStart > 0) {
            listened += System.currentTimeMillis() - listenStart
            listenStart = if (wantPlay) System.currentTimeMillis() else 0
        }
        if (listened > 0 && !Fx.privateSession.value) Library.logPlay(s, listened)
        listened = 0
    }

    /** Resolve the next song's URL ahead of time so the jump is instant. */
    private fun preloadNext() {
        val next = nextIndex()?.let { queue.value.getOrNull(it) } ?: return
        if (next.isLocal || AudioCache.find(next.id) != null) return
        scope.launch(Dispatchers.IO) { runCatching { Quality.resolve(next.id, Quality.current()) } }
    }

    /** Endless radio: near the end of the queue, add songs YouTube Music would play next. */
    private fun maybeExtendRadio(force: Boolean = false) {
        if (!Prefs.autoRadio.value || radioBusy) return
        if (repeat.value != Repeat.OFF) return
        val cur = current ?: return
        val left = queue.value.size - index.value - 1
        if (!force && left > 3) return
        val seed = radioSeed ?: cur.id.takeIf { !cur.isLocal } ?: return
        radioBusy = true
        scope.launch {
            val have = queue.value.mapTo(HashSet()) { it.id }
            val r = runCatching {
                if (radioCont != null && radioSeed == seed) YouTube.next(null, continuation = radioCont)
                else YouTube.radio(seed)
            }.getOrNull()
            radioSeed = seed
            radioCont = r?.continuation
            val more = r?.songs.orEmpty()
                .filterNot { it.id in have }
                .filterNot { Prefs.hideExplicit.value && it.explicit }
                .filterNot { Prefs.hideVideos.value && it.isVideo }
                .filterNot { Library.isBlocked(it) }
                .let { if (Fx.varyArtists.value) varied(it, queue.value.lastOrNull()) else it }
                .take(20)
            if (more.isNotEmpty()) {
                queue.value = queue.value + more
                if (shuffle.value) order = order + (queue.value.size - more.size until queue.value.size).shuffled()
                if (NowPlaying.queueName.value.isBlank()) NowPlaying.queueName.value = tr("Radio", "Radio")
                if (force && (ended || advanceWhenExtended)) nextIndex()?.let { index.value = it; startCurrent(true) }
            }
            advanceWhenExtended = false
            radioBusy = false
            saveQueue()
        }
    }

    // ------------------------------------------------------------------ queue API (called by the UI)

    private fun filtered(songs: List<Song>, keep: String?) = songs.filterNot { (Prefs.hideExplicit.value && it.explicit) || (it.id != keep && Library.isBlocked(it)) }

    /** The same songs with no artist twice in a row, as far as that is possible. */
    internal fun varied(songs: List<Song>, before: Song?): List<Song> {
        val left = songs.toMutableList(); val out = ArrayList<Song>(); var last = before?.artists?.firstOrNull()?.name
        while (left.isNotEmpty()) { val i = left.indexOfFirst { it.artists.firstOrNull()?.name != last }.coerceAtLeast(0); val s = left.removeAt(i); out += s; last = s.artists.firstOrNull()?.name }
        return out
    }

    /** Plays a list. With [radio] the queue keeps growing with similar songs once it runs out. */
    fun play(songs: List<Song>, start: Int = 0, shuffle: Boolean = false, from: String? = null, radio: Boolean = true) {
        val startSong = songs.getOrNull(start)
        // A song somebody clicked plays even if it was left out of radio and shuffle before.
        val list = filtered(songs, startSong?.id?.takeIf { !shuffle }).ifEmpty { songs }
        if (list.isEmpty()) return
        val startIdx = list.indexOfFirst { it.id == startSong?.id }.coerceAtLeast(0)
        radioSeed = if (radio) list.getOrNull(startIdx)?.id else null
        radioCont = null
        NowPlaying.queueName.value = from ?: ""
        this.shuffle.value = shuffle
        queue.value = list
        index.value = if (shuffle) list.indices.random() else startIdx
        if (shuffle) reshuffle()
        current?.let { s -> runCatching { onStart?.invoke(s) } }
        lastSong?.let { if (it.id == current?.id) lastSong = null }   // same song chosen again: reload lyrics state
        startCurrent(true)
    }

    /** One song + endless radio after it (like clicking a search result in YouTube Music). */
    fun playRadio(song: Song, from: String? = null) = play(listOf(song), 0, from = from ?: "Radio · ${song.title}")

    fun playNext(s: Song) = playNext(listOf(s))

    fun playNext(list: List<Song>) {
        if (queue.value.isEmpty()) { play(list); return }
        val at = index.value + 1
        queue.value = queue.value.toMutableList().apply { addAll(at, list) }
        if (shuffle.value) reshuffle()
        saveQueue()
    }

    fun enqueue(s: Song) = enqueue(listOf(s))

    fun enqueue(list: List<Song>) {
        if (queue.value.isEmpty()) { play(list); return }
        queue.value = queue.value + list
        if (shuffle.value) order = order + (queue.value.size - list.size until queue.value.size)
        saveQueue()
    }

    fun toggle() {
        if (current == null) return
        if (!engine.hasSession || ended) {
            startCurrent(true, if (ended) 0 else resumeAt.coerceAtLeast(NowPlaying.position.value.takeIf { !ended } ?: 0))
            return
        }
        setPlaying(!wantPlay, Fx.softPause.value)
    }

    private fun setPlaying(on: Boolean, soft: Boolean = false) {
        if (on == wantPlay) return
        wantPlay = on
        engine.setPlaying(on, soft)
        // The sound goes on for a moment while it sinks: show where it really stopped.
        if (!on && soft) scope.launch { delay(650); if (!wantPlay) tick() }
        NowPlaying.playing.value = on
        if (on) { listenStart = System.currentTimeMillis(); startTicker() }
        else {
            if (listenStart > 0) listened += System.currentTimeMillis() - listenStart
            listenStart = 0
            saveQueue()
        }
    }

    fun pause() { if (engine.hasSession) setPlaying(false) }
    fun resume() { if (!wantPlay) toggle() }

    fun next() {
        val n = nextIndex()
        if (n != null) { index.value = n; startCurrent(true) } else { advanceWhenExtended = true; maybeExtendRadio(force = true) }
    }

    fun prev() {
        if (Fx.prevRestart.value && NowPlaying.position.value > 4000) { seek(0); return }
        val p = prevIndex()
        if (p != null) { index.value = p; startCurrent(true) } else seek(0)
    }

    fun seek(ms: Long) {
        val d = NowPlaying.duration.value
        val to = if (d > 0) ms.coerceIn(0, (d - 500).coerceAtLeast(0)) else ms.coerceAtLeast(0)
        NowPlaying.position.value = to
        seeks++
        if (engine.hasSession && !ended) engine.seek(to) else { resumeAt = to; if (ended) startCurrent(false, to) }
        updateLine()
    }

    /** Several steps in a row count from where the last one went, not from where the sound still is. */
    fun seekBy(ms: Long) {
        val now = com.mouara.music.ui.SystemClock.uptimeMillis(); val id = current?.id ?: return
        val from = if (now - steppedAt < 700 && steppedIn == id) stepped else NowPlaying.position.value
        val end = NowPlaying.duration.value.takeIf { it > 0 } ?: Long.MAX_VALUE
        steppedIn = id; stepped = (from + ms).coerceIn(0L, (end - 800).coerceAtLeast(0)); steppedAt = now
        seek(stepped)
    }
    private var stepped = 0L
    private var steppedAt = 0L
    private var steppedIn: String? = null

    /** The song after this one, in the shuffled order too. Only looks: a new round is not shuffled for it. */
    fun upNext(): Song? {
        val n = queue.value.size; if (n < 2 || repeat.value == Repeat.ONE) return null
        val i = if (shuffle.value) order.getOrNull(order.indexOf(index.value) + 1) ?: return null
        else (index.value + 1).let { if (it < n) it else if (repeat.value == Repeat.ALL) 0 else return null }
        return queue.value.getOrNull(i)
    }

    /** Puts songs into the queue at a place (undoing a removal). */
    fun insert(i: Int, songs: List<Song>) {
        if (songs.isEmpty()) return
        if (queue.value.isEmpty()) { queue.value = songs; index.value = 0; current?.let { NowPlaying.song.value = it; NowPlaying.duration.value = (it.durationSec ?: 0) * 1000L; lastSong = it; onNewSong(it) }; ended = true; saveQueue(); return }
        val at = i.coerceIn(0, queue.value.size)
        queue.value = queue.value.toMutableList().apply { addAll(at, songs) }
        if (at <= index.value) index.value += songs.size
        if (shuffle.value) reshuffle()
        saveQueue()
    }

    /** What is still to come, in another order. */
    fun mixUpcoming() {
        val i = index.value; val rest = queue.value.drop(i + 1)
        if (rest.size < 2) return
        queue.value = queue.value.take(i + 1) + rest.shuffled()
        if (shuffle.value) reshuffle()
        saveQueue()
    }

    /** Removes what comes twice from the rest of the queue. Returns how many went. */
    fun dedupeUpcoming(): Int {
        val i = index.value; val q = queue.value; val seen = HashSet<String>(); q.getOrNull(i)?.let { seen += it.id }
        val keep = q.filterIndexed { k, s -> k <= i || seen.add(s.id) }
        val gone = q.size - keep.size
        if (gone > 0) { queue.value = keep; if (shuffle.value) reshuffle(); saveQueue() }
        return gone
    }

    fun jumpTo(i: Int) {
        if (i !in queue.value.indices) return
        index.value = i
        lastSong = lastSong?.takeIf { it.id != queue.value[i].id }
        startCurrent(true)
    }

    fun removeAt(i: Int) {
        val q = queue.value
        if (i !in q.indices) return
        val cur = index.value
        queue.value = q.toMutableList().apply { removeAt(i) }
        when {
            queue.value.isEmpty() -> stopAll()
            i < cur -> index.value = cur - 1
            i == cur -> { index.value = cur.coerceAtMost(queue.value.lastIndex); startCurrent(wantPlay) }
        }
        if (shuffle.value) reshuffle()
        saveQueue()
    }

    fun move(from: Int, to: Int) {
        val q = queue.value
        if (from !in q.indices || to !in q.indices || from == to) return
        val cur = index.value
        queue.value = q.toMutableList().apply { add(to, removeAt(from)) }
        index.value = when {
            from == cur -> to
            cur in (from + 1)..to -> cur - 1
            cur in to until from -> cur + 1
            else -> cur
        }
        if (shuffle.value) reshuffle()
        saveQueue()
    }

    fun clearUpcoming() {
        queue.value = queue.value.take(index.value + 1)
        if (shuffle.value) reshuffle()
        saveQueue()
    }

    fun stopAll() {
        VideoMode.off()
        flushListen()
        token++
        engine.stop()
        queue.value = emptyList(); index.value = 0
        wantPlay = false; ended = false; lastSong = null
        NowPlaying.song.value = null; NowPlaying.playing.value = false; NowPlaying.art.value = null
        NowPlaying.lyrics.value = null; NowPlaying.position.value = 0; NowPlaying.duration.value = 0
        saveQueue()
    }

    fun toggleShuffle() {
        shuffle.value = !shuffle.value
        if (shuffle.value) reshuffle()
    }

    fun cycleRepeat() {
        repeat.value = when (repeat.value) { Repeat.OFF -> Repeat.ALL; Repeat.ALL -> Repeat.ONE; else -> Repeat.OFF }
    }

    fun setVolume(v: Float) { Prefs.volume.value = v.coerceIn(0f, 1f) }

    fun toggleLike() { NowPlaying.song.value?.let { Library.toggleLike(it) } }

    fun setSleepTimer(minutes: Int, endOfSong: Boolean = false) {
        sleepJob?.cancel()
        sleepFade = 1f; applyVolume()
        NowPlaying.sleepEndOfSong.value = false
        NowPlaying.sleepSongs.value = 0
        if (minutes <= 0 && !endOfSong) { NowPlaying.sleepAt.value = 0; return }
        if (endOfSong) {
            NowPlaying.sleepEndOfSong.value = true
            NowPlaying.sleepAt.value = System.currentTimeMillis() + (NowPlaying.duration.value - NowPlaying.position.value).coerceAtLeast(0)
            return
        }
        NowPlaying.sleepAt.value = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch {
            delay((minutes * 60_000L - 10_000).coerceAtLeast(0))
            if (Prefs.sleepFade.value) {
                for (v in 20 downTo 1) { sleepFade = v / 20f; applyVolume(); delay(500) }
            } else delay(10_000)
            pause()
            sleepFade = 1f; applyVolume()
            NowPlaying.sleepAt.value = 0
        }
    }

    /** Stops after [n] more songs, the current one included. */
    fun sleepAfterSongs(n: Int) { setSleepTimer(0); NowPlaying.sleepSongs.value = n }

    /** Keeps a song on this PC for offline listening. */
    fun download(song: Song) { Downloads.start(listOf(song)) }

    // ------------------------------------------------------------------ persistence

    fun saveQueue() {
        if (!Prefs.persistQueue.value) return
        val songs = queue.value
        if (songs.isEmpty()) { queueFile.delete(); return }
        val start = (index.value - 100).coerceAtLeast(0)
        val window = songs.drop(start).take(300)
        val q = SavedQueue(window, (index.value - start).coerceIn(0, (window.size - 1).coerceAtLeast(0)), NowPlaying.position.value,
            NowPlaying.queueName.value, radioSeed, radioCont)
        scope.launch(Dispatchers.IO) { runCatching { queueFile.writeText(Net.json.encodeToString(SavedQueue.serializer(), q)) } }
    }

    private fun restoreQueue() {
        if (!Prefs.persistQueue.value) return
        val q = runCatching { Net.json.decodeFromString(SavedQueue.serializer(), queueFile.readText()) }.getOrNull() ?: return
        if (q.songs.isEmpty()) return
        // Restore without loading: nothing is fetched until the user presses play.
        queue.value = q.songs
        index.value = q.index.coerceIn(0, q.songs.size - 1)
        NowPlaying.queueName.value = q.name
        radioSeed = q.radioFor
        radioCont = q.radioCont
        val s = current ?: return
        resumeAt = q.pos
        NowPlaying.song.value = s
        NowPlaying.position.value = q.pos
        NowPlaying.duration.value = (s.durationSec ?: 0) * 1000L
        lastSong = s
        onNewSong(s)
        if (Prefs.resumeOnStart.value) startCurrent(true, q.pos)
    }

    fun shutdown() {
        flushListen()
        runCatching {
            val songs = queue.value
            if (Prefs.persistQueue.value && songs.isNotEmpty()) {
                val start = (index.value - 100).coerceAtLeast(0)
                val window = songs.drop(start).take(300)
                queueFile.writeText(Net.json.encodeToString(SavedQueue.serializer(),
                    SavedQueue(window, (index.value - start).coerceIn(0, window.size - 1), NowPlaying.position.value, NowPlaying.queueName.value, radioSeed, radioCont)))
            }
        }
        engine.release()
    }
}
