package com.mouara.music.playback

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
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionCommands
import androidx.media3.session.SessionResult
import androidx.palette.graphics.Palette
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.Net
import com.mouara.music.core.CrashLog
import com.mouara.music.core.Eco
import com.mouara.music.core.Fx
import com.mouara.music.core.Phone
import com.mouara.music.core.Opt
import com.mouara.music.core.Prefs
import com.mouara.music.core.Safe
import com.mouara.music.core.Stops
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.lyrics.LyricsRepo
import com.mouara.music.ui.ArtEnhancer
import com.mouara.music.widget.Widgets
import com.mouara.music.yt.ResolvedStream
import com.mouara.music.yt.Song
import com.mouara.music.yt.Streams
import com.mouara.music.yt.YouTube
import com.mouara.music.yt.hdArt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    /** What every button talks to: the player itself, or the session when listening together (com.mouara.music.geng.Jams). */
    lateinit var remote: Player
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
    /** Where the last failure was: a song that then plays on for a while has earned its retries back. */
    private var failedAt = 0L
    private val sound = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()

    /** A radio the listener put together (data/RadioMaker.kt), instead of YouTube's own. */
    private var made: com.mouara.music.data.RadioMaker.Order? = null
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
        Keep.start(); Ambience.start()
        // Two minutes ahead for songs; with a picture the 48 MB limit is reached first, so memory stays safe.
        val load = DefaultLoadControl.Builder().setBufferDurationsMs(25_000, 120_000, 1_200, 2_500)
            .setTargetBufferBytes(48 * 1024 * 1024).setPrioritizeTimeOverSizeThresholds(false).build()
        AudioFx.processor.hiFi = Prefs.hiFi.value
        player = ExoPlayer.Builder(this, if (Safe.off(Safe.Part.Sound)) androidx.media3.exoplayer.DefaultRenderersFactory(this) else SoundRenderersFactory(this, AudioFx.processor))
            .setMediaSourceFactory(MouaraMediaSourceFactory())
            .setAudioAttributes(sound, true)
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
        remote = com.mouara.music.geng.SharedPlayer(player) { com.mouara.music.geng.Jams.session.value }
        session = MediaLibrarySession.Builder(this, remote, sessionCallback).setSessionActivity(open).build()
        setMediaNotificationProvider(DefaultMediaNotificationProvider.Builder(this).build().apply { setSmallIcon(R.drawable.ic_stat_mouara) })

        player.addListener(listener)
        player.addListener(VideoMode.listener)
        player.addListener(HdLink.listener)
        VideoMode.wanted.value = Prefs.videoAuto.value
        // Pictures are only fetched while somebody looks at them.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.addObserver(appWatcher)
        AudioFx.attach(this, player.audioSessionId)
        if (!Safe.off(Safe.Part.Drive)) com.mouara.music.drive.DriveBar.attach(this)
        if (!Safe.off(Safe.Part.Island)) com.mouara.music.island.Island.attach(this)
        Stops.look(this)
        scope.launch { combine(Prefs.speed.flow, Prefs.pitch.flow, Library.data) { s, p, d -> Triple(s, p, d.tweaks[lastSong?.id]) }.distinctUntilChanged().collect { wordsLate = it.third?.words ?: 0; applyTweak() } }
        scope.launch { Opt.notifButtons.flow.collect { updateLikeButton() } }
        scope.launch { Library.data.map { it.playlists to it.pins }.distinctUntilChanged().collect { com.mouara.music.widget.MoreWidgets.refresh(this@PlaybackService) } }
        scope.launch { com.mouara.music.core.Opt.lyricsNotice.flow.collect { shownLine() } }
        Devices.attach(this)
        scope.launch { Prefs.skipSilence.flow.collect { player.skipSilenceEnabled = it && !com.mouara.music.geng.Jams.on } }
        scope.launch { Prefs.normalize.flow.collect { applyNormalization(NowPlaying.stream.value) } }
        MotionGestures.attach(this, scope)
        // The screen comes on: what stood still meanwhile is brought up to date at once.
        scope.launch { Phone.screen.collect { on -> if (on && player.isPlaying) { NowPlaying.position.value = player.currentPosition; updateLine(); Widgets.updateProgress(this@PlaybackService) } } }
        ChipSound.attach(player, scope)
        restoreQueue()
        com.mouara.music.geng.Jams.attach(this)
        scope.launch(Dispatchers.IO) { Streams.prewarm() }
    }

    private val appWatcher = object : androidx.lifecycle.DefaultLifecycleObserver {
        override fun onStart(owner: androidx.lifecycle.LifecycleOwner) = VideoMode.appVisible(true)
        override fun onStop(owner: androidx.lifecycle.LifecycleOwner) = VideoMode.appVisible(false)
    }

    /** Listening together: what only this phone does to a song (skipped silence, melting, another speed) would put it out of step. */
    internal fun together(on: Boolean) {
        player.skipSilenceEnabled = Prefs.skipSilence.value && !on
        if (on) { setSleepTimer(0); melt = 1f; stopAgain(); NowPlaying.sampling.value = false; volume() }
        applyTweak()
        saveQueue()
    }

    /** Silence for this phone's own reasons (timers): the others hear on. */
    private fun rest() { com.mouara.music.geng.Jams.session.value?.hold() ?: player.pause() }

    internal fun launchMain(block: suspend CoroutineScope.() -> Unit): Job = scope.launch(block = block)

    private val likeCommand = SessionCommand(CMD_LIKE, Bundle.EMPTY)

    /** Who may look into the library: Mouara itself, the system, and Google's car and assistant apps. Playlist names are nobody else's business. */
    private fun mayBrowse(c: MediaSession.ControllerInfo) = c.isTrusted || c.packageName == packageName || c.packageName in setOf("com.google.android.projection.gearhead", "com.google.android.carassistant", "com.google.android.googlequicksearchbox", "com.google.android.wearable.app", "com.android.car.media", "com.google.android.apps.automotive.templates.host")
    private fun <T> later(block: suspend () -> T): ListenableFuture<T> { val f = com.google.common.util.concurrent.SettableFuture.create<T>(); scope.launch { runCatching { block() }.onSuccess { f.set(it) }.onFailure { f.setException(it) } }; return f }

    private val sessionCallback = object : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(if (mayBrowse(browser)) LibraryResult.ofItem(CarShelves.root(), params) else LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_PERMISSION_DENIED))

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<com.google.common.collect.ImmutableList<MediaItem>>> = later {
            val all = if (mayBrowse(browser)) withContext(Dispatchers.IO) { CarShelves.children(parentId, Library.data.value) } else null
            if (all == null) LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_BAD_VALUE) else LibraryResult.ofItemList(all.drop((page.toLong() * pageSize).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).take(pageSize), params)
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> = later {
            val hit = if (mayBrowse(browser)) withContext(Dispatchers.IO) { CarShelves.chosen(mediaId, Library.data.value)?.let { (l, i) -> l[i].toMediaItem() } } else null
            if (hit == null) LibraryResult.ofError(androidx.media3.session.SessionError.ERROR_BAD_VALUE) else LibraryResult.ofItem(hit, null)
        }

        /** Mouara's own lists come complete. From a car comes only a name: of a song in a list, or what somebody said. */
        override fun onSetMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val one = mediaItems.singleOrNull()
            if (one == null || one.localConfiguration != null) return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            return later {
                val said = one.requestMetadata.searchQuery
                val (songs, at) = withContext(Dispatchers.IO) {
                    CarShelves.chosen(one.mediaId, Library.data.value) ?: (if (said.isNullOrBlank()) Library.data.value.liked.shuffled().take(100) to 0 else com.mouara.music.yt.YouTube.search(said, com.mouara.music.yt.SearchFilter.Songs).items.filterIsInstance<Song>().take(1) to 0)
                }
                startRadio(songs.getOrNull(at), if (said.isNullOrBlank()) "Android Auto" else said)
                MediaSession.MediaItemsWithStartPosition(songs.map { it.toMediaItem() }, at, 0)
            }
        }

        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: List<MediaItem>): ListenableFuture<List<MediaItem>> {
            if (mediaItems.all { it.localConfiguration != null }) return Futures.immediateFuture(mediaItems)
            return later { val d = withContext(Dispatchers.IO) { Library.data.value }; mediaItems.mapNotNull { m -> if (m.localConfiguration != null) m else CarShelves.chosen(m.mediaId, d)?.let { (l, i) -> l[i].toMediaItem() } } }
        }

        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val cmds = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS.buildUpon().add(likeCommand).apply { extraButtons.forEach { add(SessionCommand(EXTRA + it, Bundle.EMPTY)) } }.build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(cmds).build()
        }

        /** Taps on headphones and in cars. The notification's own buttons keep their meaning. */
        override fun onMediaButtonEvent(session: MediaSession, controllerInfo: MediaSession.ControllerInfo, intent: Intent): Boolean {
            if (Ways.headNext.value == "next" && Ways.headPrev.value == "prev" || session.isMediaNotificationController(controllerInfo)) return false
            val k = (if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, android.view.KeyEvent::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)) ?: return false
            return onHeadKey(k)
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            if (customCommand.customAction == CMD_LIKE) toggleLike() else if (customCommand.customAction.startsWith(EXTRA)) extra(customCommand.customAction.removePrefix(EXTRA))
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
        fun other(k: String, icon: Int, name: String, res: Int = 0) = CommandButton.Builder(icon).setDisplayName(name).setSessionCommand(SessionCommand(EXTRA + k, Bundle.EMPTY)).apply { if (res != 0) setCustomIconResId(res) }.build()
        val all = Opt.notifButtons.value.split(',').take(2).mapNotNull { k -> when (k) {
            "like" -> CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED).setDisplayName(if (liked) tr("Buang suka", "Unlike") else tr("Suka", "Like")).setSessionCommand(likeCommand).build()
            "shuffle" -> other(k, if (player.shuffleModeEnabled) CommandButton.ICON_SHUFFLE_ON else CommandButton.ICON_SHUFFLE_OFF, tr("Rawak", "Shuffle"))
            "repeat" -> other(k, when (player.repeatMode) { Player.REPEAT_MODE_ONE -> CommandButton.ICON_REPEAT_ONE; Player.REPEAT_MODE_ALL -> CommandButton.ICON_REPEAT_ALL; else -> CommandButton.ICON_REPEAT_OFF }, tr("Ulang", "Repeat"))
            "back" -> other(k, CommandButton.ICON_SKIP_BACK_10, tr("Undur 10 saat", "Back 10 seconds")); "forward" -> other(k, CommandButton.ICON_SKIP_FORWARD_10, tr("Maju 10 saat", "Forward 10 seconds"))
            "later" -> other(k, CommandButton.ICON_PLAYLIST_ADD, tr("Dengar kemudian", "Listen later")); "sleep" -> other(k, CommandButton.ICON_UNDEFINED, tr("Pemasa tidur", "Sleep timer"), R.drawable.ic_moon)
            else -> null
        } }
        runCatching { session?.setMediaButtonPreferences(all) }
    }

    private fun extra(k: String) {
        when (k) {
            "shuffle" -> remote.shuffleModeEnabled = !player.shuffleModeEnabled
            "repeat" -> remote.repeatMode = when (player.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
            "back" -> remote.seekTo((player.currentPosition - 10_000).coerceAtLeast(0)); "forward" -> remote.seekTo((player.currentPosition + 10_000).let { if (player.duration > 0) it.coerceAtMost(player.duration - 800) else it })
            "later" -> NowPlaying.song.value?.let { Library.later(listOf(it)) }
            "sleep" -> setSleepTimer(SleepTile.following(NowPlaying.sleepAt.value.let { if (it > 0) ((it - System.currentTimeMillis() + 59_999) / 60_000).toInt() else 0 }))
        }
        updateLikeButton()
    }

    /** What an automation app asked for (playback/Control.kt). */
    internal fun obey(what: String, name: String?, minutes: Int) {
        fun go() { if (player.playbackState == Player.STATE_IDLE) player.prepare(); remote.play() }
        when (what) {
            "PLAY" -> if (!player.isPlaying) go(); "PAUSE" -> remote.pause(); "TOGGLE" -> if (player.isPlaying) remote.pause() else go()
            "NEXT" -> remote.seekToNext(); "PREVIOUS" -> remote.seekToPrevious(); "LIKE" -> toggleLike(); "SLEEP" -> setSleepTimer(minutes.coerceIn(0, 600))
            "SHUFFLE" -> Library.data.value.liked.let { l -> if (l.isNotEmpty()) { PlayerConn.connect(applicationContext); PlayerConn.play(l, 0, shuffle = true, from = tr("Lagu disukai", "Liked songs")) } }
            "PLAYLIST" -> Library.data.value.playlists.let { l -> l.firstOrNull { it.name.equals(name?.trim(), true) } ?: l.firstOrNull { !name.isNullOrBlank() && it.name.contains(name.trim(), true) } }?.let { com.mouara.music.widget.MoreWidgets.playList(this, it.id) }
        }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // The same song, now with or without its video. (The player may tell us a moment late.)
            if (swapping || (mediaItem != null && mediaItem.mediaId == swappedId && mediaItem.mediaId == lastSong?.id &&
                    (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK))) { swappedId = null; return }
            swappedId = null
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) countAgain() else if (NowPlaying.again.value > 0) stopAgain()
            flushListen()
            retries = 0; failedAt = 0L
            val s = mediaItem?.toSong()
            NowPlaying.song.value = s
            NowPlaying.position.value = 0
            NowPlaying.duration.value = (s?.durationSec ?: 0) * 1000L
            NowPlaying.error.value = null
            NowPlaying.badge.value = if (s?.isLocal == true) tr("Fail tempatan", "Local file") else ""
            // The player reads ahead, so this song's stream is usually known already.
            NowPlaying.stream.value = mediaItem?.takeIf { it.isYouTube }?.let { Streams.peek(it.soundId, Quality.forSong(it.soundId)) }
            NowPlaying.stream.value?.let { NowPlaying.badge.value = it.badge; applyNormalization(it) }
            lastSong = s
            if (s != null) begin(s, reason)
            if (s != null) { VideoMode.onSong(this@PlaybackService, s); onNewSong(s); if (player.playWhenReady && !NowPlaying.sampling.value) com.mouara.music.drive.Speaker.song(s) }
            if (NowPlaying.sleepEndOfSong.value && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                rest(); NowPlaying.sleepEndOfSong.value = false; NowPlaying.sleepAt.value = 0
            }
            if (NowPlaying.sleepSongs.value > 0 && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && --NowPlaying.sleepSongs.value == 0) rest()
            Loop.clear()
            preloadNext()
            maybeExtendRadio()
            saveQueue()
            updateLikeButton()
            com.mouara.music.island.Island.refresh()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            NowPlaying.playing.value = isPlaying
            if (isPlaying) { com.mouara.music.account.Saver.stopTelling(); listenStart = System.currentTimeMillis(); Devices.limit(this@PlaybackService); Stops.playing(); startTicker(); startMelting(); VideoMode.onPlaying(this@PlaybackService) }
            else {
                if (listenStart > 0) listened += System.currentTimeMillis() - listenStart
                listenStart = 0
                saveQueue()
                if (!player.playWhenReady && player.playbackState != Player.STATE_ENDED) leaving(player.currentMediaItem, player.currentPosition, false)
                if (!player.playWhenReady) com.mouara.music.account.Saver.tell({ shot(150) }, 15_000)
                // Still wanted to play (a slow connection): not stopped by anybody yet.
                if (!player.playWhenReady || player.playbackState == Player.STATE_ENDED) Stops.quiet()
            }
            Widgets.refresh(this@PlaybackService)
            com.mouara.music.island.Island.refresh()
        }

        override fun onPlaybackStateChanged(state: Int) {
            NowPlaying.buffering.value = state == Player.STATE_BUFFERING
            if (state == Player.STATE_READY && player.duration > 0) NowPlaying.duration.value = player.duration
            if (state == Player.STATE_ENDED) { leaving(player.currentMediaItem, player.currentPosition, true); flushListen(); com.mouara.music.island.Island.refresh(); maybeExtendRadio(force = true) }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) { AudioFx.attach(this@PlaybackService, audioSessionId) }

        override fun onShuffleModeEnabledChanged(on: Boolean) { if (on) orderShuffle(); updateLikeButton(); Widgets.refresh(this@PlaybackService) }
        override fun onRepeatModeChanged(mode: Int) = updateLikeButton()

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            val ids = (0 until player.mediaItemCount).mapTo(HashSet()) { player.getMediaItemAt(it).mediaId }
            val new = ids.isNotEmpty() && ids.none { it in listed }; listed = ids
            if (new && player.shuffleModeEnabled) orderShuffle()
        }

        override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
            if (oldPosition.mediaItemIndex != newPosition.mediaItemIndex || reason == Player.DISCONTINUITY_REASON_REMOVE) leaving(oldPosition.mediaItem, oldPosition.positionMs, reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION || cutOff)
            cutOff = false
            NowPlaying.position.value = player.currentPosition
            updateLine()
            Widgets.updateProgress(this@PlaybackService)
        }

        override fun onPlayerError(error: PlaybackException) {
            val item = player.currentMediaItem
            val id = item?.soundId
            if (Prefs.hiFi.value && (error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED || error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED)) {
                // This phone (or speaker) does not take 32-bit sound: go on in 16 bits.
                Prefs.hiFi.value = false
                AudioFx.apply()
                player.prepare(); player.play()
                return
            }
            if (item?.clipId != null && retries >= 1 && Quality.online()) {
                item.toSong()?.let { s ->
                    retries = 0
                    NowPlaying.error.value = tr("Video ini tak dapat dimainkan. Lagu disambung.", "This video can't be played. The song goes on.")
                    VideoMode.giveUp(this@PlaybackService, s)
                    player.play()
                    return
                }
            }
            val at = player.currentPosition
            if (id != null && item.isYouTube) {
                CrashLog.note("playback of $id (${NowPlaying.badge.value}, itag ${NowPlaying.stream.value?.itag}) at ${at / 1000} s, try $retries", error.cause ?: error)
                if (at - failedAt > 20_000) retries = 0
                failedAt = at
            }
            if (id != null && item.isYouTube && retries < 3) {
                // Whole-song failure: forget the URL and continue from the same spot.
                retries++
                Repair.prepare(id, retries)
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
            val why = Repair.explain(Repair.why(error, true, item?.toSong()?.isLocal == true))
            val song = item?.toSong()
            if (com.mouara.music.geng.Jams.on) { NowPlaying.error.value = "$why."; com.mouara.music.geng.Jams.broken(); return }
            if (song != null && Repair.mayReplace(song)) {
                scope.launch {
                    val other = withTimeoutOrNull(8000) { Repair.twin(song) }
                    if (player.currentMediaItem?.mediaId != song.id || player.isPlaying) return@launch
                    if (other == null) { skipBroken(why); return@launch }
                    NowPlaying.error.value = tr("$why. Versi lain lagu yang sama dimainkan.", "$why. Playing another upload of the same song.")
                    replaceQuietly(player.currentMediaItemIndex, other.toMediaItem())
                    player.seekTo(player.currentMediaItemIndex, at); player.prepare(); player.play()
                }
                return
            }
            skipBroken(why)
        }
    }

    private fun skipBroken(why: String) {
        val more = player.hasNextMediaItem()
        NowPlaying.error.value = if (more) tr("$why. Beralih ke lagu seterusnya.", "$why. Skipping ahead.") else "$why."
        if (more) { player.seekToNextMediaItem(); player.prepare(); player.play() } else Stops.quiet()
    }

    fun onStreamResolved(videoId: String, s: ResolvedStream) {
        scope.launch {
            if (player.currentMediaItem?.soundId == videoId) applyNormalization(s)
        }
    }

    /** YouTube reports loudness relative to its target; turn loud masters down so songs sit together. */
    private fun applyNormalization(s: ResolvedStream?) {
        val db = s?.loudnessDb
        level = if (Prefs.normalize.value && db != null && db > 0) 10.0.pow(-db / 20.0).toFloat().coerceIn(0.2f, 1f) else 1f
        volume()
    }

    // The volume is a product: evened-out loudness × the melt between songs × silence while YouTube's player sounds.
    private var level = 1f
    private var melt = 1f
    private var silent = false
    private var hush = 1f
    /** What the listener wants of this one song, and the slow rise of an alarm. */
    private var gain = 1f
    private var dawn = 1f
    private fun volume() { player.volume = if (silent) 0f else level * melt * hush * gain * dawn }

    private var hushing: Job? = null
    /** On the way to a pause: pressing the button again plays on. */
    internal var sinking = false
        private set

    /** The sound sinks for a moment, then the player pauses. The buttons show it at once. */
    internal fun sinkAndPause() {
        hushing?.cancel(); sinking = true
        NowPlaying.playing.value = false
        hushing = scope.launch {
            try { while (hush > 0.03f) { hush *= 0.72f; volume(); delay(18) }; player.pause() } finally { sinking = false }
            delay(60); hush = 1f; volume()
        }
    }

    /** …and comes back softly. */
    internal fun rise() {
        val again = sinking
        hushing?.cancel(); sinking = false
        if (!again) hush = 0.05f
        volume()
        if (player.isPlaying) NowPlaying.playing.value = true
        hushing = scope.launch { while (hush < 1f) { hush = (hush + 0.055f).coerceAtMost(1f); volume(); delay(18) } }
    }

    /** YouTube's player has the sound: go on without it, and leave the phone's audio focus to that player. */
    internal fun setSilent(on: Boolean) {
        if (silent == on) return
        silent = on
        player.setAudioAttributes(sound, !on)
        volume()
    }

    private var melting: Job? = null

    /** Smooth transitions: the end of a song sinks away, the next one rises. */
    private fun startMelting() {
        if (melting?.isActive == true) return
        melting = scope.launch {
            while (isActive && player.isPlaying) {
                val f = if (com.mouara.music.geng.Jams.on) 0f else Prefs.fadeSecs.value * 1000f
                val left = player.duration - player.currentPosition
                val m = if (f <= 0f || player.duration < f * 4) 1f else {
                    val out = (left / f).coerceIn(0f, 1f); val into = ((player.currentPosition + 150) / (f * 0.45f)).coerceIn(0f, 1f)
                    kotlin.math.sin(minOf(out, into) * Math.PI / 2).toFloat()
                }
                if (m != melt) { melt = m; volume() }
                delay(if (f > 0f && (left < f + 500 || player.currentPosition < f)) 40 else 400)
            }
            if (melt != 1f && !player.playWhenReady) { melt = 1f; volume() }
        }
    }

    private fun onNewSong(s: Song) {
        NowPlaying.lyrics.value = null
        NowPlaying.line.value = -1
        wordsLate = Library.tweak(s.id).words; shownLine()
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
        val url = (if (Prefs.hdArtwork.value && !(Fx.dataSaver.value && Quality.metered())) hdArt(s.thumbnail, 900) else s.thumbnail) ?: return null
        val r = images.execute(ImageRequest.Builder(this).data(url).size(900).allowHardware(false).build())
        val bmp = ((r as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap
            ?: s.thumbnail?.let { t -> (images.execute(ImageRequest.Builder(this).data(t).allowHardware(false).build()) as? SuccessResult)?.drawable as? BitmapDrawable }?.bitmap
            ?: return null
        return if (Prefs.enhanceArtwork.value) withContext(Dispatchers.Default) { ArtEnhancer.enhance(bmp) } else bmp
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            var widgets = 0L; var queue = 0L; var ears = 0L
            while (isActive && player.isPlaying) {
                if (!com.mouara.music.geng.Jams.on) Loop.jump(player.currentPosition)?.let { player.seekTo(it) }
                val edge = if (com.mouara.music.geng.Jams.on) null else watchEnds()
                NowPlaying.position.value = player.currentPosition
                if (player.duration > 0) NowPlaying.duration.value = player.duration
                val seen = Phone.screen.value
                if (seen) updateLine()
                // With the screen off nobody sees time or lyrics go by; only a repeated part has to be left on time.
                val step = if (seen || Loop.on) 200L else 1000L
                widgets += step; queue += step; ears += step
                if (widgets >= 4_000) { widgets = 0; if (seen) Widgets.updateProgress(this@PlaybackService) }
                if (queue >= 24_000) { queue = 0; saveQueue(); Stops.playing() }
                if (ears >= 60_000) { ears = 0; com.mouara.music.core.Profiles.check(com.mouara.music.core.Profiles.deviceNow.value); EarRest.minute(this@PlaybackService); planSleep() }
                delay(edge?.coerceIn(30L, step) ?: step)
            }
            NowPlaying.position.value = player.currentPosition
        }
    }

    private fun updateLine() {
        val l = NowPlaying.lyrics.value
        val idx = l?.indexAt(VideoMode.toSong(player.currentPosition) + Prefs.lyricsOffset.value + wordsLate + 120) ?: -1
        if (idx != NowPlaying.line.value) {
            NowPlaying.line.value = idx
            shownLine()
            Widgets.refreshLyrics(this)
        }
    }

    /** How much later than usual the words of this song come (ms). */
    private var wordsLate = 0
    /** The line being sung takes the artist's place in the notification (and on a car's display), when that is wanted. */
    private fun shownLine() {
        val r = remote as? com.mouara.music.geng.SharedPlayer ?: return; val l = NowPlaying.lyrics.value
        r.line = if (!com.mouara.music.core.Opt.lyricsNotice.value || l == null || !l.synced) null else l.lines.getOrNull(NowPlaying.line.value)?.text?.takeIf { it.isNotBlank() }
    }

    private fun flushListen() {
        val s = lastSong ?: return
        if (listenStart > 0) {
            listened += System.currentTimeMillis() - listenStart
            listenStart = if (player.isPlaying) System.currentTimeMillis() else 0
        }
        if (listened > 0 && !Fx.privateSession.value) Library.logPlay(s, listened)
        listened = 0
    }

    private var preload: Job? = null

    /** Resolve the next song's URL (and its video, in video mode) ahead of time so the jump is instant. */
    private fun preloadNext() {
        preload?.cancel()
        val i = player.nextMediaItemIndex
        val next = if (i == C.INDEX_UNSET) null else player.getMediaItemAt(i)
        Quality.keepOnly(listOfNotNull(player.currentMediaItem, next).flatMap { listOf(it.mediaId, it.soundId) }.toSet())
        if (next == null || !next.isYouTube) return
        val song = next.toSong() ?: return
        preload = scope.launch {
            withContext(Dispatchers.IO) { runCatching { Streams.resolve(song.id, Quality.forSong(song.id)) } }
            delay(1500) // the current song's own requests go first
            val clip = VideoMode.clipFor(song)?.videoId
            val at = player.nextMediaItemIndex
            if (at == C.INDEX_UNSET || player.getMediaItemAt(at).mediaId != song.id) return@launch
            if (player.getMediaItemAt(at).clipId != clip && (clip != null || !VideoMode.wanted.value)) replaceQuietly(at, song.toMediaItem(clip))
            if (Eco.quiet && clip == null) fetchWhole(song)
        }
    }

    /** Saving battery: the next song comes in one go, right after the current one, and the radio sleeps until the one after that. */
    private suspend fun fetchWhole(song: Song) {
        if ((Fx.dataSaver.value && Quality.metered()) || MediaCache.isDownloaded(song.id)) return
        withTimeoutOrNull(90_000) { while (player.isLoading) delay(1000) } ?: return
        val me = currentCoroutineContext()[Job]
        withContext(Dispatchers.IO) { MediaCache.fill(song.id) { me?.isActive != false } }
    }

    private var swapping = false
    private var swappedId: String? = null

    /** Replaces one queue entry without disturbing the shuffled order (the player would draw a new place for it). */
    private fun replaceQuietly(i: Int, item: MediaItem) {
        val t = player.currentTimeline
        val order = if (!player.shuffleModeEnabled || t.isEmpty) null else IntArray(t.windowCount).also { a ->
            var w = t.getFirstWindowIndex(true); var n = 0
            while (w != C.INDEX_UNSET && n < a.size) { a[n++] = w; w = t.getNextWindowIndex(w, Player.REPEAT_MODE_OFF, true) }
        }
        player.replaceMediaItem(i, item)
        if (order != null && player.mediaItemCount == order.size) player.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(order, System.nanoTime()))
    }

    /** Plays the current song with ([to]) or without its video, from the same moment of the music. */
    internal fun swapClip(song: Song, to: com.mouara.music.yt.VideoMatch?, from: com.mouara.music.yt.VideoMatch?) {
        val i = player.currentMediaItemIndex
        if (player.currentMediaItem?.mediaId != song.id) return
        val pos = player.currentPosition
        val at = to?.toVideo(pos) ?: from?.toSong(pos) ?: pos
        val idle = player.playbackState == Player.STATE_IDLE
        swapping = true
        swappedId = song.id
        try {
            replaceQuietly(i, song.toMediaItem(to?.videoId))
            player.seekTo(i, at)
        } finally { swapping = false }
        if (!idle) player.prepare()
        val id = to?.videoId ?: song.id
        Streams.peek(id, Quality.forSong(id))?.let { NowPlaying.stream.value = it; NowPlaying.badge.value = it.badge; applyNormalization(it) }
        updateLine()
        preloadNext()
    }

    /** The listener chose another quality (or output): fetch the current song again and go on from the same spot. */
    fun reloadStream() {
        val item = player.currentMediaItem ?: return
        Quality.keepOnly(emptySet())
        AudioFx.apply()
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) return
        val pos = player.currentPosition
        val play = player.playWhenReady
        player.stop()
        player.seekTo(player.currentMediaItemIndex, pos)
        player.prepare()
        player.playWhenReady = play
        if (item.isYouTube) preloadNext()
    }

    // ------------------------------------------------------------------ queue API (called by PlayerConn)

    fun startRadio(seed: Song?, name: String) {
        if (com.mouara.music.geng.Jams.on) return
        radioSeed = seed?.id
        radioCont = null
        made = nextMade; nextMade = null
        NowPlaying.queueName.value = name
    }

    /** Endless radio: near the end of the queue, add songs YouTube Music would play next. */
    private fun maybeExtendRadio(force: Boolean = false) {
        val own = made
        // A mix with a length ends when it ends, and children hear only what was chosen for them.
        if (Opt.kidsOn.value) return
        if (own != null && own.minutes > 0) return
        if ((!Prefs.autoRadio.value && own == null) || radioBusy || com.mouara.music.geng.Jams.on) return
        if (player.repeatMode != Player.REPEAT_MODE_OFF) return
        val cur = player.currentMediaItem ?: return
        val left = player.mediaItemCount - player.currentMediaItemIndex - 1
        if (!force && left > 3) return
        val seed = radioSeed ?: cur.mediaId.takeIf { cur.isYouTube } ?: return
        radioBusy = true
        scope.launch {
            val have = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toHashSet()
            val r = if (own != null) null else runCatching {
                if (radioCont != null && radioSeed == seed) YouTube.next(null, continuation = radioCont)
                else YouTube.radio(seed)
            }.getOrNull()
            if (own == null) radioSeed = seed
            radioCont = r?.continuation
            val more = (if (own != null) runCatching { withContext(Dispatchers.Default) { com.mouara.music.data.RadioMaker.build(own, Library.data.value, have) } }.getOrDefault(emptyList()) else r?.songs.orEmpty())
                .filterNot { it.id in have }
                .filterNot { Prefs.hideExplicit.value && it.explicit }
                .filterNot { Prefs.hideVideos.value && it.isVideo }
                .filterNot { Library.isBlocked(it) }
                .filterNot { com.mouara.music.core.Opt.radioNoLiked.value && Library.isLiked(it.id) }
                .let { if (Fx.varyArtists.value) varied(it, player.getMediaItemAt(player.mediaItemCount - 1).toSong()) else it }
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

    // ------------------------------------------------------------------ one song's own ways (data/Library.kt, SongTweak)

    private var listed = HashSet<String>()
    private var cutOff = false
    private var sampleEnd = 0L

    /** Speed and volume of the song that plays. Listening together, everybody has the same. */
    private fun applyTweak() {
        val t = if (com.mouara.music.geng.Jams.on) com.mouara.music.data.SongTweak() else lastSong?.let { Library.tweak(it.id) } ?: com.mouara.music.data.SongTweak()
        gain = (1f + t.gain / 100f).coerceIn(0.1f, 1f); volume()
        if (com.mouara.music.geng.Jams.on) return
        val p = PlaybackParameters(if (t.speed > 0f) t.speed else Prefs.speed.value, if (t.pitch > 0f) t.pitch else Prefs.pitch.value)
        if (player.playbackParameters != p) player.playbackParameters = p
    }

    /** A song begins: at its own beginning, or where a long one was left. */
    private fun begin(s: Song, reason: Int) {
        applyTweak(); sampleEnd = 0
        if (com.mouara.music.geng.Jams.on || player.currentPosition > 1500) return
        val t = Library.tweak(s.id); val left = if (Ways.resumeLong.value && reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) Library.data.value.places[s.id] else null
        if (left != null && !NowPlaying.sampling.value) {
            player.seekTo(left)
            com.mouara.music.ui.components.Overlay.toast(tr("Sambung dari ${com.mouara.music.core.formatTime(left)}", "Going on from ${com.mouara.music.core.formatTime(left)}"), R.drawable.ic_clock, tr("Dari mula", "From the start")) { if (NowPlaying.song.value?.id == s.id) player.seekTo(0) }
        } else if (t.from > 0) player.seekTo(t.from)
    }

    private fun leaving(item: MediaItem?, pos: Long, done: Boolean) {
        val s = item?.toSong() ?: return
        if (com.mouara.music.geng.Jams.on) return
        if (done) { if (Ways.laterGone.value) Library.notLater(s.id) }
        val length = (s.durationSec ?: 0) * 1000L
        if (length >= Ways.LONG && Ways.resumeLong.value && !Fx.privateSession.value) Library.leftAt(s.id, if (done) null else Ways.placeOf(pos, length))
    }

    /** Ends a song early where that is wanted. Returns how long until then, or null when nothing is near. */
    private fun watchEnds(): Long? {
        val s = lastSong ?: return null; val pos = player.currentPosition; val dur = player.duration
        if (NowPlaying.sampling.value) {
            if (sampleEnd == 0L && dur > 0) { val at = if (dur > 90_000 && pos < 5000) dur * 3 / 10 else pos; if (at != pos) player.seekTo(at); sampleEnd = at + 30_000 }
            if (sampleEnd in 1..pos) { if (player.hasNextMediaItem()) player.seekToNextMediaItem() else { NowPlaying.sampling.value = false; sampleEnd = 0 } }
            return null
        }
        val to = Library.tweak(s.id).to
        if (to <= 0 || dur in 1..to) return null
        if (pos >= to) {
            // Only when it was reached by playing: whoever goes there by hand wants to hear it.
            if (pos - to > 1500) return null
            if (player.repeatMode == Player.REPEAT_MODE_ONE) { player.seekTo(Library.tweak(s.id).from); countAgain() }
            else if (NowPlaying.sleepEndOfSong.value) { rest(); NowPlaying.sleepEndOfSong.value = false; NowPlaying.sleepAt.value = 0 }
            else { if (NowPlaying.sleepSongs.value > 0 && --NowPlaying.sleepSongs.value == 0) rest(); cutOff = true; if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.pause() }
            return null
        }
        return to - pos
    }

    // ------------------------------------------------------------------ again and again, shuffled, kept queues

    private var repeatBefore = Player.REPEAT_MODE_OFF

    /** The current song [n] times altogether, then on. */
    fun playTimes(n: Int) {
        if (com.mouara.music.geng.Jams.on) return
        if (n <= 1) { stopAgain(); return }
        if (NowPlaying.again.value == 0) repeatBefore = player.repeatMode
        NowPlaying.again.value = n - 1; player.repeatMode = Player.REPEAT_MODE_ONE
    }
    private fun countAgain() { if (NowPlaying.again.value > 0 && --NowPlaying.again.value == 0) player.repeatMode = repeatBefore }
    private fun stopAgain() { if (NowPlaying.again.value > 0) { NowPlaying.again.value = 0; player.repeatMode = repeatBefore } }

    fun orderShuffle() {
        val kind = Ways.shuffleKind.value; val n = player.mediaItemCount
        if (kind == "plain" || n < 3 || com.mouara.music.geng.Jams.on) return
        val songs = (0 until n).map { player.getMediaItemAt(it).toSong() ?: Song(player.getMediaItemAt(it).mediaId, "") }
        player.setShuffleOrder(androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder(Ways.order(kind, songs, player.currentMediaItemIndex, Library.data.value.history), System.nanoTime()))
    }

    /** Another list is about to take the place of this one. */
    fun remember() { shot()?.takeIf { it.songs.size > 1 }?.let { NowPlaying.before.value = it } }

    // ------------------------------------------------------------------ headphones

    private var hooks = 0
    private var hookJob: Job? = null

    internal fun onHeadKey(k: android.view.KeyEvent): Boolean {
        val code = k.keyCode
        val ours = code == android.view.KeyEvent.KEYCODE_MEDIA_NEXT || code == android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS || code == android.view.KeyEvent.KEYCODE_HEADSETHOOK
        if (!ours) return false
        if (k.action != android.view.KeyEvent.ACTION_DOWN || k.repeatCount > 0) return true
        when (code) {
            android.view.KeyEvent.KEYCODE_MEDIA_NEXT -> headAct(Ways.headNext.value)
            android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS -> headAct(Ways.headPrev.value)
            else -> { hooks++; hookJob?.cancel(); hookJob = scope.launch { delay(420); val n = hooks; hooks = 0; when (n) { 1 -> PlayerConn.toggle(); 2 -> headAct(Ways.headNext.value); else -> headAct(Ways.headPrev.value) } } }
        }
        return true
    }

    private fun headAct(what: String) {
        when (what) {
            "next" -> remote.seekToNext(); "prev" -> remote.seekToPrevious(); "like" -> { toggleLike(); com.mouara.music.core.Haptic.thump() }
            "forward" -> remote.seekTo((player.currentPosition + Fx.jumpSecs.value * 1000L).let { if (player.duration > 0) it.coerceAtMost(player.duration - 800) else it }); "back" -> remote.seekTo((player.currentPosition - Fx.jumpSecs.value * 1000L).coerceAtLeast(0))
            "again" -> remote.seekTo(0); "shuffle" -> remote.shuffleModeEnabled = !player.shuffleModeEnabled; "later" -> NowPlaying.song.value?.let { Library.later(listOf(it)) }
        }
    }

    // ------------------------------------------------------------------ alarm

    private var dawning: Job? = null

    /** Plays as an alarm: with the alarm's volume, also when the phone is silent. */
    internal fun wake(songs: List<Song>, slowly: Boolean) {
        com.mouara.music.geng.Jams.leave(); remember(); NowPlaying.sampling.value = false
        player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_ALARM).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)
        made = null; radioSeed = songs.first().id; radioCont = null; NowPlaying.queueName.value = tr("Penggera", "Alarm")
        dawning?.cancel(); dawn = if (slowly) 0.06f else 1f; volume()
        player.shuffleModeEnabled = false; player.setMediaItems(songs.map { it.toMediaItem() }, 0, 0); player.prepare(); player.play()
        // Counted from the first sound, not from the wait for it.
        if (slowly) dawning = scope.launch { while (dawn < 1f) { if (player.isPlaying) { dawn = (dawn * 1.045f).coerceAtMost(1f); volume() }; delay(1000) } }
    }

    internal fun awake(music: Boolean) {
        dawning?.cancel(); dawn = 1f; volume()
        if (!music) player.pause()
        player.setAudioAttributes(sound, true)
    }

    /** Android wants to see a notification within seconds of being asked to start, whatever the player does. */
    private fun hold() {
        val m = getSystemService(android.app.NotificationManager::class.java)
        m.createNotificationChannel(android.app.NotificationChannel("start", tr("Muzik bermula", "Music starting"), android.app.NotificationManager.IMPORTANCE_LOW))
        val n = androidx.core.app.NotificationCompat.Builder(this, "start").setSmallIcon(R.drawable.ic_stat_mouara).setContentTitle("Mouara").setContentText(tr("Memulakan muzik…", "Starting music…")).build()
        runCatching { androidx.core.app.ServiceCompat.startForeground(this, DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, n, if (android.os.Build.VERSION.SDK_INT >= 29) android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0) }.onFailure { CrashLog.note("start", it) }
    }

    // ------------------------------------------------------------------ sleep

    /** Once a night, when music plays in the hours of the plan. */
    private fun planSleep() {
        if (!Ways.planOn.value || NowPlaying.sleepAt.value > 0 || NowPlaying.sleepSongs.value > 0 || com.mouara.music.geng.Jams.on) return
        val n = Ways.night(System.currentTimeMillis()) ?: return
        if (n == Ways.planDone.value) return
        Ways.planDone.value = n; setSleepTimer(Ways.planMinutes.value)
        com.mouara.music.ui.components.Overlay.toast(tr("Pemasa tidur: ${Ways.planMinutes.value} minit", "Sleep timer: ${Ways.planMinutes.value} minutes"), R.drawable.ic_moon, tr("Batal", "Undo")) { setSleepTimer(0) }
    }

    /** In the last minute of the timer: the phone is picked up, so somebody is still awake. */
    private suspend fun watchLift() {
        val sm = getSystemService(android.hardware.SensorManager::class.java) ?: return; val acc = sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER) ?: return
        val r = LiftReader()
        val l = object : android.hardware.SensorEventListener {
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
            override fun onSensorChanged(e: android.hardware.SensorEvent) { if (r.feed(e.values[0], e.values[1], e.values[2])) { sm.unregisterListener(this); com.mouara.music.core.Haptic.thump(); setSleepTimer(5); com.mouara.music.ui.components.Overlay.toast(tr("5 minit lagi", "5 more minutes"), R.drawable.ic_moon) } }
        }
        try { sm.registerListener(l, acc, android.hardware.SensorManager.SENSOR_DELAY_UI); kotlinx.coroutines.awaitCancellation() } finally { sm.unregisterListener(l) }
    }

    fun setSleepTimer(minutes: Int, endOfSong: Boolean = false) {
        sleepJob?.cancel()
        NowPlaying.sleepEndOfSong.value = false
        NowPlaying.sleepSongs.value = 0
        if (minutes <= 0 && !endOfSong) { NowPlaying.sleepAt.value = 0; return }
        if (endOfSong) {
            NowPlaying.sleepEndOfSong.value = true
            NowPlaying.sleepAt.value = System.currentTimeMillis() + (player.duration - player.currentPosition).coerceAtLeast(0)
            return
        }
        NowPlaying.sleepAt.value = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch {
            if (Ways.lift.value) { delay((minutes * 60_000L - 60_000).coerceAtLeast(0)); launch { watchLift() }; delay(minOf(50_000L, minutes * 60_000L - 10_000)) }
            else delay((minutes * 60_000L - 10_000).coerceAtLeast(0))
            if (Prefs.sleepFade.value) {
                val start = player.volume
                for (v in 20 downTo 1) { player.volume = start * v / 20f; delay(500) }
            } else delay(10_000)
            rest()
            applyNormalization(NowPlaying.stream.value)
            NowPlaying.sleepAt.value = 0
            coroutineContext[Job]?.children?.forEach { it.cancel() }
        }
    }

    /** The queue as it stands, the listener's own only. */
    fun shot(most: Int = 300): com.mouara.music.data.QueueShot? {
        if (com.mouara.music.geng.Jams.on || player.mediaItemCount == 0) return null
        val at = player.currentMediaItemIndex; val from = (at - most / 3).coerceAtLeast(0)
        val songs = (from until minOf(player.mediaItemCount, from + most)).mapNotNull { player.getMediaItemAt(it).toSong() }
        return if (songs.isEmpty()) null else com.mouara.music.data.QueueShot(songs, (at - from).coerceIn(0, songs.size - 1), VideoMode.toSong(player.currentPosition), NowPlaying.queueName.value)
    }

    fun playShot(q: com.mouara.music.data.QueueShot, play: Boolean = true) {
        if (com.mouara.music.geng.Jams.on || q.songs.isEmpty()) return
        made = null; radioSeed = null; radioCont = null; NowPlaying.queueName.value = q.name
        player.shuffleModeEnabled = false
        player.setMediaItems(q.songs.map { it.toMediaItem() }, q.index.coerceIn(0, q.songs.size - 1), q.pos)
        player.prepare(); player.playWhenReady = play
    }

    fun sleepAfterSongs(n: Int) { setSleepTimer(0); NowPlaying.sleepSongs.value = n }

    fun download(song: Song) { scope.launch { Downloads.start(listOf(song)) } }

    private fun saveQueue() {
        // With a friend it is their queue that plays; what is kept is this phone's own.
        if (!Prefs.persistQueue.value || com.mouara.music.geng.Jams.session.value?.mine == false) return
        val n = player.mediaItemCount
        if (n == 0) { queueFile.delete(); return }
        val songs = (0 until n).mapNotNull { player.getMediaItemAt(it).toSong() }
        val start = (player.currentMediaItemIndex - 100).coerceAtLeast(0)
        val window = songs.drop(start).take(300)
        val q = SavedQueue(window, (player.currentMediaItemIndex - start).coerceIn(0, (window.size - 1).coerceAtLeast(0)), VideoMode.toSong(player.currentPosition),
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
            ACTION_TOGGLE -> if (player.isPlaying) remote.pause() else { if (player.playbackState == Player.STATE_IDLE) player.prepare(); remote.play() }
            ACTION_NEXT -> remote.seekToNext()
            ACTION_PREV -> remote.seekToPrevious()
            ACTION_LIKE -> toggleLike()
            ACTION_CONNECTED -> { hold(); if (player.mediaItemCount == 0) { stopForeground(STOP_FOREGROUND_REMOVE) } else if (!player.isPlaying) scope.launch { delay(2500); if (player.playbackState == Player.STATE_IDLE) player.prepare(); remote.play() } }
            ACTION_CONTROL -> { hold(); val what = intent.getStringExtra("what").orEmpty(); if (player.mediaItemCount == 0 && what != "PLAYLIST") stopForeground(STOP_FOREGROUND_REMOVE) else obey(what, intent.getStringExtra("name"), 0) }
            ACTION_ALARM -> { hold(); val a = Alarms.all.firstOrNull { it.id == intent.getIntExtra("id", 0) }; if (a != null) Ringer.start(this, a) }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        com.mouara.music.drive.DriveBar.onConfigChanged()
        com.mouara.music.island.Island.onConfigChanged()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /** Swiping Mouara away from Recents stops the music (unless "Keep playing after closing" is on). */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (Prefs.stopOnSwipe.value || !player.playWhenReady || player.mediaItemCount == 0) {
            saveQueue()
            flushListen()
            com.mouara.music.geng.Jams.detach()
            player.pause()
            player.stop()
            com.mouara.music.drive.DriveBar.detach()
            com.mouara.music.island.Island.detach()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        Stops.quiet()
        Devices.detach(this); com.mouara.music.drive.Speaker.close()
        ChipSound.detach()
        com.mouara.music.geng.Jams.detach()
        flushListen()
        saveQueue()
        Library.saveNow()
        com.mouara.music.drive.DriveBar.detach()
        com.mouara.music.island.Island.detach()
        AudioFx.release(this)
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.removeObserver(appWatcher)
        HdLink.end(null, close = true)
        VideoMode.state.value = VideoMode.State.Off; VideoMode.match.value = null; VideoMode.full.value = false
        session?.release(); session = null
        player.release()
        scope.cancel()
        instance = null
        NowPlaying.playing.value = false
        super.onDestroy()
    }

    companion object {
        /** The next list that is played is this one. */
        internal var nextMade: com.mouara.music.data.RadioMaker.Order? = null
        /** The same songs with no artist twice in a row, as far as that is possible. */
        internal fun varied(songs: List<Song>, before: Song?): List<Song> {
            val left = songs.toMutableList(); val out = ArrayList<Song>(); var last = before?.artists?.firstOrNull()?.name
            while (left.isNotEmpty()) { val i = left.indexOfFirst { it.artists.firstOrNull()?.name != last }.coerceAtLeast(0); val s = left.removeAt(i); out += s; last = s.artists.firstOrNull()?.name }
            return out
        }

        const val ACTION_CONTROL = "com.mouara.music.CONTROL"
        private const val EXTRA = "com.mouara.music.X_"
        /** What may stand beside play and skip in the notification, besides the heart. */
        val extraButtons = listOf("shuffle", "repeat", "back", "forward", "later", "sleep")
        const val ACTION_TOGGLE = "com.mouara.music.TOGGLE"
        const val ACTION_NEXT = "com.mouara.music.NEXT"
        const val ACTION_PREV = "com.mouara.music.PREV"
        const val ACTION_LIKE = "com.mouara.music.LIKE"
        const val ACTION_CONNECTED = "com.mouara.music.CONNECTED"
        const val ACTION_ALARM = "com.mouara.music.RING"
        const val CMD_LIKE = "mouara.like"
        @Volatile var instance: PlaybackService? = null
            private set
    }
}
