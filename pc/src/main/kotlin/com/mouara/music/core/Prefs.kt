package com.mouara.music.core

import com.mouara.music.yt.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** Flat string key/value file (settings.json). Writes are batched a moment after the last change. */
class SettingsStore(private val file: File) {
    private val map = ConcurrentHashMap<String, String>()
    private val io = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "mouara-settings").apply { isDaemon = true } }
    private var pending: ScheduledFuture<*>? = null
    private val ser = MapSerializer(String.serializer(), String.serializer())

    init {
        if (file.exists()) runCatching { map.putAll(Net.json.decodeFromString(ser, file.readText())) }
    }

    fun get(key: String): String? = map[key]

    fun put(key: String, value: String) {
        if (map.put(key, value) == value) return
        synchronized(this) {
            pending?.cancel(false)
            pending = io.schedule({ flush() }, 400, TimeUnit.MILLISECONDS)
        }
    }

    @Synchronized
    fun flush() {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(Net.json.encodeToString(ser, map.toSortedMap()))
            if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
        }
    }
}

/** A preference that is also a StateFlow, so every window sees changes live. */
class Pref<T>(val key: String, val def: T) {
    private var store: SettingsStore? = null
    private val _flow = MutableStateFlow(def)
    val flow: StateFlow<T> get() = _flow

    fun bind(s: SettingsStore) {
        store = s
        s.get(key)?.let { _flow.value = parse(it) }
    }

    var value: T
        get() = _flow.value
        set(v) {
            _flow.value = v
            store?.put(key, v.toString())
        }

    fun reset() { value = def }
    fun raw(): String = value.toString()
    fun setRaw(s: String) { value = parse(s) }

    @Suppress("UNCHECKED_CAST")
    private fun parse(s: String): T = when (def) {
        is Boolean -> (s.toBooleanStrictOrNull() ?: def) as T
        is Int -> (s.toIntOrNull() ?: def) as T
        is Long -> (s.toLongOrNull() ?: def) as T
        is Float -> (s.toFloatOrNull() ?: def) as T
        else -> s as T
    }
}

internal fun bool(k: String, d: Boolean) = Pref(k, d)
internal fun int(k: String, d: Int) = Pref(k, d)
internal fun long(k: String, d: Long) = Pref(k, d)
internal fun float(k: String, d: Float) = Pref(k, d)
internal fun str(k: String, d: String) = Pref(k, d)

/** Every app setting, grouped like the Settings screen. */
object Prefs {
    // ---- General
    val language = str("language", "en")                 // en | ms
    val region = str("region", "MY")                      // content region (gl)
    val startTab = str("start_tab", "home")               // home | explore | radio | library
    val hideExplicit = bool("hide_explicit", false)
    val hideVideos = bool("hide_videos", false)
    val keepHistory = bool("keep_history", true)
    val keepSearches = bool("keep_searches", true)
    val haptics = bool("haptics", true)

    // ---- Playback
    val quality = str("quality", "best")                   // max | best | saver (the phone also has balanced and auto)
    val qualityMobile = str("quality_mobile", "auto")      // the phone's, kept for backups
    val qualityDownload = str("quality_download", "best")
    val hiFi = bool("hifi_out", true)                      // the phone's 32-bit output, kept for backups
    val fadeSecs = int("fade_secs", 0)                     // songs melt into each other over this many seconds
    val flipPause = bool("flip_pause", false)              // phone only, like shakeSkip
    val shakeSkip = bool("shake_skip", false)
    val autoRadio = bool("auto_radio", true)
    val normalize = bool("normalize", true)
    val skipSilence = bool("skip_silence", false)
    val gapless = bool("gapless", true)
    val persistQueue = bool("persist_queue", true)
    val resumeOnStart = bool("resume_on_start", false)
    val speed = float("speed", 1f)
    val pitch = float("pitch", 1f)
    val sleepFade = bool("sleep_fade", true)
    val pauseOnNoisy = bool("pause_noisy", true)
    val stopOnSwipe = bool("stop_on_swipe", true)          // stop when Mouara is swiped away from Recents
    val cacheMb = int("cache_mb", 1024)

    // ---- Sound
    val eqEnabled = bool("eq_enabled", false)
    val eqBands = str("eq_bands", "")
    val eqPreset = str("eq_preset", "Flat")
    val eqBands10 = str("eq_bands10", "")                  // ten levels in dB; eqBands is the 1.x list
    val eqSaved = str("eq_saved", "")                      // the user's own presets (JSON)
    val soundStyle = str("sound_style", "Normal")          // AudioFx.scenes, or Custom
    val fxOn = bool("fx_on", true)
    val fxSpace = str("fx_space", "off")                   // SPACES
    val fxSpaceAmount = int("fx_space_amount", 0)          // 0..100, like the ones below
    val fxClarity = int("fx_clarity", 0)
    val fxResonance = int("fx_resonance", 0)
    val fxVocal = int("fx_vocal", 0)                       // -100 karaoke .. 100 voice forward
    val fxOrbit = int("fx_orbit", 0)
    val fxNight = int("fx_night", 0)
    val fxOutput = str("fx_output", "auto")                // head | speaker (auto = speaker on a PC)
    val bassBoost = int("bass_boost", 0)                   // 0..1000
    val virtualizer = int("virtualizer", 0)                // 0..1000
    val ambientMode = bool("ambient_mode", false)

    // ---- Appearance
    val theme = str("theme", "system")                     // system | light | dark | schedule
    val pureBlack = bool("pure_black", true)
    val font = str("font", "plus_jakarta_sans")
    val lyricsFont = str("lyrics_font", "plus_jakarta_sans")
    val accent = str("accent", "artwork")                  // artwork | rose | ocean | mint | sunset | lavender | mono | custom
    val playerStyle = str("player_style", "immersive")     // immersive | card
    val playerBackground = str("player_bg", "flow")        // flow | blur | solid
    val visualizer = str("visualizer", "bars")             // off | bars | wave | ring | dots | mirror
    val tapFx = str("tap_fx", "random")                    // off | drop | vinyl | notes | random
    val deskFace = int("desk_face", 0)                     // the clock face last used on the desk
    val art3d = bool("art_3d", true)                       // the library card leans towards the pointer; the next four are the phone's
    val videoQuality = str("video_quality", "auto")
    val videoAuto = bool("video_auto", false)
    val videoMobile = bool("video_mobile", true)
    val videoPip = bool("video_pip", true)
    val showCodec = bool("show_codec", true)
    val hdArtwork = bool("hd_artwork", true)
    val enhanceArtwork = bool("enhance_artwork", true)     // on-device detail enhancement of small covers
    val appIcon = str("app_icon", "Default")
    val navLabels = bool("nav_labels", true)
    val cornerScale = int("corner_scale", 100)

    // ---- Performance
    val glassLevel = str("glass_level", "auto")            // auto | full | blur | frosted
    val motion = str("motion", "full")                     // full | reduced
    val animatedBackground = bool("animated_bg", true)
    val highRefresh = bool("high_refresh", true)
    val introAnim = bool("intro_anim", true)               // opening animation
    val introSound = bool("intro_sound", true)
    val phoneScore = int("phone_score", 0)

    // ---- Lyrics
    val lyricsOn = bool("lyrics_on", true)
    val lyricsProviders = str("lyrics_providers", "betterlyrics,lyricsplus,binilyrics,paxsenix,simpmusic,lrclib,kugou,youtube")
    val lyricsDisabled = str("lyrics_disabled", "")
    val lyricsSize = float("lyrics_size", 30f)
    val lyricsAlign = str("lyrics_align", "start")         // start | center
    val lyricsWordSync = bool("lyrics_word_sync", true)
    val lyricsBlur = bool("lyrics_blur", true)
    val lyricsGlow = bool("lyrics_glow", true)
    val lyricsTranslate = bool("lyrics_translate", false)
    val lyricsTranslateTo = str("lyrics_translate_to", "en")
    val lyricsRomanize = bool("lyrics_romanize", false)
    val lyricsOffset = int("lyrics_offset", 0)             // ms, global
    val lyricsPreviewInPlayer = bool("lyrics_preview", true)

    // ---- Widgets
    val widgetStyle = str("widget_style", "glass")         // glass | solid | minimal
    val widgetLyrics = bool("widget_lyrics", true)

    // ---- Account / sync
    val ytCookie = str("yt_cookie", "")
    val ytDataSyncId = str("yt_datasync", "")
    val ytVisitor = str("yt_visitor", "")
    val ytName = str("yt_name", "")
    val ytHandle = str("yt_handle", "")
    val ytAvatar = str("yt_avatar", "")
    val ytAutoSync = bool("yt_auto_sync", true)
    val ytLastSync = long("yt_last_sync", 0L)
    val ytPushLikes = bool("yt_push_likes", true)
    val spotifyClientId = str("sp_client_id", "")
    val spotifyToken = str("sp_token", "")
    val spotifyRefresh = str("sp_refresh", "")
    val spotifyExpires = long("sp_expires", 0L)
    val spotifyName = str("sp_name", "")
    val spotifyCookie = str("sp_dc", "")                  // web-player session (sync/SpotifyAccount.kt)
    val spotifyAvatar = str("sp_avatar", "")
    val lastBackup = long("last_backup", 0L)
    val firstRun = bool("first_run", true)
    val installedAt = long("installed_at", 0L)
    val updateAuto = bool("update_auto", true)             // look for a new version once a day
    val updateChecked = long("update_checked", 0L)
    val updateSeen = str("update_seen_pc", "")             // version already offered by itself

    /** Preferences carried by a backup / QR transfer. Account secrets are deliberately left out. */
    val exportable: List<Pref<*>> by lazy {
        listOf(
            language, region, startTab, hideExplicit, hideVideos, keepHistory, keepSearches, haptics,
            quality, qualityMobile, autoRadio, normalize, skipSilence, gapless, persistQueue, resumeOnStart, speed, pitch,
            sleepFade, pauseOnNoisy, stopOnSwipe, cacheMb, qualityDownload, hiFi, fadeSecs, flipPause, shakeSkip,
            eqEnabled, eqBands, eqBands10, eqSaved, eqPreset, soundStyle, bassBoost, virtualizer, ambientMode,
            fxOn, fxSpace, fxSpaceAmount, fxClarity, fxResonance, fxVocal, fxOrbit, fxNight, fxOutput,
            visualizer, videoQuality, tapFx, art3d, deskFace, videoAuto, videoMobile, videoPip, updateAuto,
            theme, pureBlack, font, lyricsFont, accent, playerStyle, playerBackground, showCodec, hdArtwork, enhanceArtwork,
            appIcon, navLabels, cornerScale, glassLevel, motion, animatedBackground, highRefresh, introAnim, introSound,
            lyricsOn, lyricsProviders, lyricsDisabled, lyricsSize, lyricsAlign, lyricsWordSync, lyricsBlur, lyricsGlow,
            lyricsTranslate, lyricsTranslateTo, lyricsRomanize, lyricsOffset, lyricsPreviewInPlayer,
            widgetStyle, widgetLyrics, ytAutoSync, ytPushLikes,
        ) + desktop + Fx.shared
    }

    // ---- PC only
    val volume = float("pc_volume", 1f)
    val miniPlayer = bool("pc_mini_player", false)
    val miniOnTop = bool("pc_mini_on_top", true)
    val closeToTray = bool("pc_close_to_tray", true)
    val mediaKeys = bool("pc_media_keys", true)
    val sidebarWide = bool("pc_sidebar_wide", true)
    val winW = int("pc_win_w", 1280)
    val winH = int("pc_win_h", 820)
    val winMax = bool("pc_win_max", false)
    val lastQueue = str("pc_last_queue", "")
    val miniX = int("pc_mini_x", -1)
    val miniY = int("pc_mini_y", -1)

    private val desktop: List<Pref<*>> by lazy { listOf(miniOnTop, closeToTray, mediaKeys, sidebarWide) }

    private val secrets: List<Pref<*>> by lazy {
        listOf(
            ytCookie, ytDataSyncId, ytVisitor, ytName, ytHandle, ytAvatar, ytLastSync,
            spotifyClientId, spotifyToken, spotifyRefresh, spotifyExpires, spotifyName, spotifyCookie, spotifyAvatar,
            lastBackup, firstRun, installedAt, phoneScore, updateChecked, updateSeen,
            volume, miniPlayer, winW, winH, winMax, lastQueue, miniX, miniY,
        ) + Fx.privateToPhone
    }

    lateinit var store: SettingsStore
        private set

    fun init(file: File = File(AppDirs.data, "settings.json")) {
        store = SettingsStore(file)
        (exportable + secrets).forEach { it.bind(store) }
        if (installedAt.value == 0L) installedAt.value = System.currentTimeMillis()
        Lang.load()
    }

    /** Backing store for InnerTubeX's cached cipher hints. */
    val keyValue: KeyValueStore = object : KeyValueStore {
        override fun getString(key: String) = if (::store.isInitialized) store.get("kv_$key") else null
        override fun putString(key: String, value: String) { if (::store.isInitialized) store.put("kv_$key", value) }
        override fun getLong(key: String) = getString(key)?.toLongOrNull() ?: 0L
        override fun putLong(key: String, value: Long) = putString(key, value.toString())
    }

    fun lyricsOrder(): List<String> {
        val disabled = lyricsDisabled.value.split(',').filter { it.isNotBlank() }.toSet()
        val known = listOf("betterlyrics", "lyricsplus", "binilyrics", "paxsenix", "simpmusic", "lrclib", "kugou", "youtube")
        val order = lyricsProviders.value.split(',').filter { it in known }.toMutableList()
        known.forEach { if (it !in order) order += it }
        return order.filter { it !in disabled }
    }
}
