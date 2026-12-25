package com.mouara.car.playback

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import androidx.core.graphics.ColorUtils
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.LibraryResult
import com.google.common.collect.ImmutableList
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionResult
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.mouara.car.MainActivity
import com.mouara.car.R
import com.mouara.car.core.Net
import com.mouara.car.core.Prefs
import com.mouara.car.core.tr
import com.mouara.car.data.Library
import com.mouara.car.lyrics.LyricsRepo
import com.mouara.car.ui.ArtEnhancer
import com.mouara.car.widget.Widgets
import com.mouara.car.yt.ResolvedStream
import com.mouara.car.yt.Song
import com.mouara.car.yt.Streams
import com.mouara.car.yt.YouTube
import com.mouara.car.yt.hdArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.math.pow

@Serializable
private data class SavedQueue(
    val songs: List<Song>,
    val index: Int,
    val pos: Long,
    val name: String = "",
    val radioFor: String? = null,
    val radioCont: String? = null,
)

class PlaybackService : MediaLibraryService() {
    lateinit var player: ExoPlayer
        private set
    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ticker: Job? = null
    private var sleepJob: Job? = null
    private lateinit var images: ImageLoader
    private var listenStart = 0L
    private var listened = 0L
    private var lastSong: Song? = null
    private var retries = 0

    /** Endless radio state: the seed song and YouTube's continuation token. */
    private var radioSeed: String? = null
    private var radioCont: String? = null
    private var radioBusy = false
    private val queueFile by lazy { File(filesDir, "queue.json") }

    override fun onCreate() {
        super.onCreate()
        instance = this
        images = ImageLoader.Builder(this).okHttpClient(Net.okHttp).build()
        MediaCache.init(this)
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(25_000, 120_000, 1_200, 2_500).build()
        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(MouaraMediaSourceFactory())
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(Prefs.pauseOnNoisy.value)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setLoadControl(load)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra("open_player", true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, player, sessionCallback)
            .setSessionActivity(open)
            .build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_stat_mouara) })

        player.addListener(listener)
        AudioFx.attach(player.audioSessionId)
        com.mouara.car.island.Island.attach(this)
        scope.launch {
            combine(Prefs.speed.flow, Prefs.pitch.flow) { s, p -> s to p }.collect { (s, p) -> player.playbackParameters = PlaybackParameters(s, p) }
        }
        scope.launch { Prefs.skipSilence.flow.collect { player.skipSilenceEnabled = it } }
        scope.launch { Prefs.normalize.flow.collect { applyNormalization(NowPlaying.stream.value) } }
        restoreQueue()
        scope.launch(Dispatchers.IO) { Streams.prewarm() }
    }

    private val likeCommand = SessionCommand(CMD_LIKE, Bundle.EMPTY)

    private val browser by lazy { CarBrowser(scope) }

    /** Media session + the browse tree for Android Auto and head-unit media apps (CarBrowser). */
    private val sessionCallback = object : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?) =
            this@PlaybackService.browser.root(params)

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = this@PlaybackService.browser.children(parentId, page, pageSize, params)

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String) =
            this@PlaybackService.browser.item(mediaId)

        override fun onSearch(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, params: LibraryParams?) =
            this@PlaybackService.browser.search(session, browser, query, params)

        override fun onGetSearchResult(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, query: String, page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = this@PlaybackService.browser.searchResult(query, page, pageSize, params)

        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(browser.resolve(mediaItems).toMutableList())

        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = browser.setItems(mediaItems, startIndex, startPositionMs)

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(likeCommand).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(cmds).build()
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            if (customCommand.customAction == CMD_LIKE) toggleLike()
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    fun toggleLike() {
        val s = NowPlaying.song.value ?: return
        Library.toggleLike(s)
        updateLikeButton()
        Widgets.refresh(this)
    }

    private fun updateLikeButton() {
        val s = NowPlaying.song.value ?: return
        val liked = Library.isLiked(s.id)
        val btn = CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName(if (liked) tr("Buang suka", "Unlike") else tr("Suka", "Like"))
            .setSessionCommand(likeCommand)
            .build()
        runCatching { session?.setMediaButtonPreferences(listOf(btn)) }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            flushListen()
            retries = 0
            val s = mediaItem?.toSong()
            NowPlaying.song.value = s
            NowPlaying.position.value = 0
            NowPlaying.duration.value = (s?.durationSec ?: 0) * 1000L
            NowPlaying.error.value = null
            NowPlaying.video.value = mediaItem?.isVideoItem == true
            NowPlaying.badge.value = if (s?.isLocal == true) tr("Fail tempatan", "Local file") else ""
            NowPlaying.stream.value = null
            lastSong = s
            if (s != null) onNewSong(s)
            if (NowPlaying.sleepEndOfSong.value && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                player.pause(); NowPlaying.sleepEndOfSong.value = false; NowPlaying.sleepAt.value = 0
            }
            preloadNext()
            maybeExtendRadio()
            saveQueue()
            updateLikeButton()
            com.mouara.car.island.Island.refresh()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            NowPlaying.playing.value = isPlaying
            if (isPlaying) { listenStart = System.currentTimeMillis(); startTicker() }
            else {
                if (listenStart > 0) listened += System.currentTimeMillis() - listenStart
                listenStart = 0
                saveQueue()
            }
            Widgets.refresh(this@PlaybackService)
            com.mouara.car.island.Island.refresh()
        }

        override fun onPlaybackStateChanged(state: Int) {
            NowPlaying.buffering.value = state == Player.STATE_BUFFERING
            if (state == Player.STATE_READY && player.duration > 0) NowPlaying.duration.value = player.duration
            if (state == Player.STATE_ENDED) { flushListen(); com.mouara.car.island.Island.refresh(); maybeExtendRadio(force = true) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            NowPlaying.videoAvailable.value = videoSize.width > 0
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) { AudioFx.attach(audioSessionId) }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            NowPlaying.position.value = player.currentPosition
            updateLine()
            Widgets.updateProgress(this@PlaybackService)
        }

        override fun onPlayerError(error: PlaybackException) {
            val item = player.currentMediaItem
            val id = item?.mediaId
            if (id != null && item.isYouTube && retries < 2) {
                // Whole-song failure: forget the URL and continue from the same spot.
                retries++
                Streams.invalidate(id)
                val pos = player.currentPosition
                player.prepare()
                player.seekTo(pos)
                player.play()
                return
            }
            if (!Quality.online()) {
                NowPlaying.error.value = tr("Tiada internet. Sambung semula dan tekan main.", "No internet. Reconnect and press play.")
                player.pause()
                return
            }
            NowPlaying.error.value = tr("Lagu ini tak dapat dimainkan, beralih ke lagu seterusnya.", "This song can't be played. Skipping ahead.")
            if (player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare(); player.play() }
        }
    }

    fun onStreamResolved(videoId: String, s: ResolvedStream) {
        scope.launch {
            if (player.currentMediaItem?.mediaId == videoId) applyNormalization(s)
        }
    }

    /** YouTube reports loudness relative to its target; turn loud masters down so songs sit together. */
    private fun applyNormalization(s: ResolvedStream?) {
        val db = s?.loudnessDb
        player.volume = if (Prefs.normalize.value && db != null && db > 0) 10.0.pow(-db / 20.0).toFloat().coerceIn(0.2f, 1f) else 1f
    }

    private fun onNewSong(s: Song) {
        NowPlaying.lyrics.value = null
        NowPlaying.line.value = -1
        if (Prefs.lyricsOn.value) scope.launch {
            NowPlaying.lyricsLoading.value = true
            val l = runCatching { LyricsRepo.get(s, (s.durationSec ?: 0) * 1000L) }.getOrNull()
            if (NowPlaying.song.value?.id == s.id) { NowPlaying.lyrics.value = l; updateLine() }
            NowPlaying.lyricsLoading.value = false
            Widgets.refresh(this@PlaybackService)
        }
        scope.launch {
            val bmp = loadArt(s)
            if (NowPlaying.song.value?.id != s.id) return@launch
            NowPlaying.art.value = bmp
            if (bmp != null) withContext(Dispatchers.Default) { extractColors(bmp) }
            Widgets.refresh(this@PlaybackService)
        }
    }

    private fun extractColors(bmp: Bitmap) {
        val p = Palette.from(bmp).maximumColorCount(24).generate()
        val dominant = p.getDominantColor(0xFF6D5BD0.toInt())
        NowPlaying.accent.value = p.getVibrantColor(p.getLightVibrantColor(dominant))
        NowPlaying.accentDark.value = p.getDarkMutedColor(p.getDarkVibrantColor(ColorUtils.blendARGB(dominant, 0xFF000000.toInt(), 0.55f)))
        val low = Palette.from(bmp).setRegion(0, (bmp.height * 0.6f).toInt(), bmp.width, bmp.height).maximumColorCount(12).generate()
        NowPlaying.surface.value = low.getDominantColor(NowPlaying.accentDark.value)
        NowPlaying.palette.value = listOfNotNull(
            p.vibrantSwatch?.rgb, p.mutedSwatch?.rgb, p.darkVibrantSwatch?.rgb, p.lightMutedSwatch?.rgb, p.dominantSwatch?.rgb,
        ).distinct().ifEmpty { listOf(dominant) }.let { if (it.size == 1) it + ColorUtils.blendARGB(it[0], 0xFF000000.toInt(), 0.4f) else it }
        NowPlaying.lightArt.value = ColorUtils.calculateLuminance(NowPlaying.surface.value) > 0.6
    }

    private suspend fun loadArt(s: Song): Bitmap? {
        val url = (if (Prefs.hdArtwork.value) hdArt(s.thumbnail, 900) else s.thumbnail) ?: return null
        val r = images.execute(ImageRequest.Builder(this).data(url).size(900).allowHardware(false).build())
        val bmp = ((r as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            ?: s.thumbnail?.let { t -> (images.execute(ImageRequest.Builder(this).data(t).allowHardware(false).build()) as? SuccessResult)?.drawable as? BitmapDrawable }?.bitmap
            ?: return null
        return if (Prefs.enhanceArtwork.value) withContext(Dispatchers.Default) { ArtEnhancer.enhance(bmp) } else bmp
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            var n = 0
            while (isActive && player.isPlaying) {
                NowPlaying.position.value = player.currentPosition
                if (player.duration > 0) NowPlaying.duration.value = player.duration
                updateLine()
                if (++n % 20 == 0) Widgets.updateProgress(this@PlaybackService)
                if (n % 120 == 0) saveQueue()
                delay(200)
            }
            NowPlaying.position.value = player.currentPosition
        }
    }

    private fun updateLine() {
        val l = NowPlaying.lyrics.value
        val idx = l?.indexAt(player.currentPosition + Prefs.lyricsOffset.value + 120) ?: -1
        if (idx != NowPlaying.line.value) {
            NowPlaying.line.value = idx
            Widgets.refreshLyrics(this)
        }
    }

    private fun flushListen() {
        val s = lastSong ?: return
        if (listenStart > 0) {
            listened += System.currentTimeMillis() - listenStart
            listenStart = if (player.isPlaying) System.currentTimeMillis() else 0
        }
        if (listened > 0) Library.logPlay(s, listened)
        listened = 0
    }

    /** Resolve the next song's URL ahead of time so the jump is instant. */
    private fun preloadNext() {
        val i = player.nextMediaItemIndex
        if (i == C.INDEX_UNSET) return
        val next = player.getMediaItemAt(i)
        if (!next.isYouTube) return
        scope.launch(Dispatchers.IO) { runCatching { Streams.resolve(next.mediaId, Quality.current(), wantVideo = next.isVideoItem) } }
    }

    // ------------------------------------------------------------------ queue API (called by PlayerConn)

    fun startRadio(seed: Song?, name: String) {
        radioSeed = seed?.id
        radioCont = null
        NowPlaying.queueName.value = name
    }

    /** Endless radio: near the end of the queue, add songs YouTube Music would play next. */
    private fun maybeExtendRadio(force: Boolean = false) {
        if (!Prefs.autoRadio.value || radioBusy) return
        if (player.repeatMode != Player.REPEAT_MODE_OFF) return
        val cur = player.currentMediaItem ?: return
        val left = player.mediaItemCount - player.currentMediaItemIndex - 1
        if (!force && left > 3) return
        val seed = radioSeed ?: cur.mediaId.takeIf { cur.isYouTube } ?: return
        radioBusy = true
        scope.launch {
            val have = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toHashSet()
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
                .take(20)
            if (more.isNotEmpty()) {
                player.addMediaItems(more.map { it.toMediaItem() })
                if (NowPlaying.queueName.value.isBlank()) NowPlaying.queueName.value = tr("Radio", "Radio")
                if (force && player.playbackState == Player.STATE_ENDED) { player.seekToNextMediaItem(); player.prepare(); player.play() }
            }
            radioBusy = false
            saveQueue()
        }
    }

    fun setVideoMode(on: Boolean) {
        val idx = player.currentMediaItemIndex
        val item = player.currentMediaItem ?: return
        if (!item.isYouTube || item.isVideoItem == on) return
        val song = item.toSong() ?: return
        val pos = player.currentPosition
        val wasPlaying = player.isPlaying
        player.replaceMediaItem(idx, song.toMediaItem(video = on))
        player.seekTo(idx, pos)
        player.prepare()
        if (wasPlaying) player.play()
        NowPlaying.video.value = on
    }

    fun setSleepTimer(minutes: Int, endOfSong: Boolean = false) {
        sleepJob?.cancel()
        NowPlaying.sleepEndOfSong.value = false
        if (minutes <= 0 && !endOfSong) { NowPlaying.sleepAt.value = 0; return }
        if (endOfSong) {
            NowPlaying.sleepEndOfSong.value = true
            NowPlaying.sleepAt.value = System.currentTimeMillis() + (player.duration - player.currentPosition).coerceAtLeast(0)
            return
        }
        NowPlaying.sleepAt.value = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch {
            delay((minutes * 60_000L - 10_000).coerceAtLeast(0))
            if (Prefs.sleepFade.value) {
                val start = player.volume
                for (v in 20 downTo 1) { player.volume = start * v / 20f; delay(500) }
            } else delay(10_000)
            player.pause()
            applyNormalization(NowPlaying.stream.value)
            NowPlaying.sleepAt.value = 0
        }
    }

    fun download(song: Song) {
        if (song.isLocal || Library.isDownloaded(song.id)) return
        scope.launch(Dispatchers.IO) {
            val ok = MediaCache.download(song)
            if (ok) Library.markDownloaded(song, true)
        }
    }

    private fun saveQueue() {
        if (!Prefs.persistQueue.value) return
        val n = player.mediaItemCount
        if (n == 0) { queueFile.delete(); return }
        val songs = (0 until n).mapNotNull { player.getMediaItemAt(it).toSong() }
        val start = (player.currentMediaItemIndex - 100).coerceAtLeast(0)
        val window = songs.drop(start).take(300)
        val q = SavedQueue(window, (player.currentMediaItemIndex - start).coerceIn(0, (window.size - 1).coerceAtLeast(0)), player.currentPosition,
            NowPlaying.queueName.value, radioSeed, radioCont)
        scope.launch(Dispatchers.IO) { runCatching { queueFile.writeText(Net.json.encodeToString(SavedQueue.serializer(), q)) } }
    }

    private fun restoreQueue() {
        if (!Prefs.persistQueue.value) return
        val q = runCatching { Net.json.decodeFromString(SavedQueue.serializer(), queueFile.readText()) }.getOrNull() ?: return
        if (q.songs.isEmpty()) return
        // Restore without preparing: nothing is fetched until the user presses play.
        player.setMediaItems(q.songs.map { it.toMediaItem() }, q.index.coerceIn(0, q.songs.size - 1), q.pos)
        NowPlaying.queueName.value = q.name
        radioSeed = q.radioFor
        radioCont = q.radioCont
        if (Prefs.resumeOnStart.value) { player.prepare(); player.play() } else player.playWhenReady = false
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE -> if (player.isPlaying) player.pause() else { if (player.playbackState == Player.STATE_IDLE) player.prepare(); player.play() }
            ACTION_NEXT -> player.seekToNext()
            ACTION_PREV -> player.seekToPrevious()
            ACTION_LIKE -> toggleLike()
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.mouara.car.island.Island.onConfigChanged()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /** Swiping Mouara away from Recents stops the music (unless "Stop music when the app is closed" is off). */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (Prefs.stopOnSwipe.value || !player.playWhenReady || player.mediaItemCount == 0) stopForClose()
    }

    /**
     * Stops playback and the service. Also called when the Mouara window is closed with Back / a head unit's own
     * close button, which many units do without ever calling onTaskRemoved.
     */
    fun stopForClose() {
        saveQueue()
        flushListen()
        player.pause()
        player.stop()
        com.mouara.car.island.Island.detach()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        flushListen()
        saveQueue()
        Library.saveNow()
        com.mouara.car.island.Island.detach()
        AudioFx.release()
        session?.release(); session = null
        player.release()
        scope.cancel()
        instance = null
        NowPlaying.playing.value = false
        super.onDestroy()
    }

    companion object {
        const val ACTION_TOGGLE = "com.mouara.car.TOGGLE"
        const val ACTION_NEXT = "com.mouara.car.NEXT"
        const val ACTION_PREV = "com.mouara.car.PREV"
        const val ACTION_LIKE = "com.mouara.car.LIKE"
        const val CMD_LIKE = "mouara.like"
        @Volatile var instance: PlaybackService? = null
            private set
    }
}
