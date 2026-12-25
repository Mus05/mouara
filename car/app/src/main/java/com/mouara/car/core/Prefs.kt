package com.mouara.car.core

import android.content.Context
import android.content.SharedPreferences
import com.mouara.car.yt.KeyValueStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** A preference that is also a StateFlow, so Compose, services and widgets all see changes live. */
class Pref<T>(
    val key: String,
    val def: T,
    private val read: SharedPreferences.(String, T) -> T,
    private val write: SharedPreferences.Editor.(String, T) -> Unit,
) {
    private var sp: SharedPreferences? = null
    private val _flow = MutableStateFlow(def)
    val flow: StateFlow<T> get() = _flow

    fun bind(p: SharedPreferences) {
        sp = p
        _flow.value = runCatching { p.read(key, def) }.getOrDefault(def)
    }

    var value: T
        get() = _flow.value
        set(v) {
            _flow.value = v
            sp?.edit()?.apply { write(key, v) }?.apply()
        }

    fun reset() { value = def }
    fun raw(): String = value.toString()

    @Suppress("UNCHECKED_CAST")
    fun setRaw(s: String) {
        value = when (def) {
            is Boolean -> s.toBoolean() as T
            is Int -> (s.toIntOrNull() ?: def) as T
            is Long -> (s.toLongOrNull() ?: def) as T
            is Float -> (s.toFloatOrNull() ?: def) as T
            else -> s as T
        }
    }
}

internal fun bool(k: String, d: Boolean) = Pref(k, d, { a, b -> getBoolean(a, b) }, { a, b -> putBoolean(a, b) })
internal fun int(k: String, d: Int) = Pref(k, d, { a, b -> getInt(a, b) }, { a, b -> putInt(a, b) })
internal fun long(k: String, d: Long) = Pref(k, d, { a, b -> getLong(a, b) }, { a, b -> putLong(a, b) })
internal fun float(k: String, d: Float) = Pref(k, d, { a, b -> getFloat(a, b) }, { a, b -> putFloat(a, b) })
internal fun str(k: String, d: String) = Pref(k, d, { a, b -> getString(a, b) ?: b }, { a, b -> putString(a, b) })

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
    val quality = str("quality", "best")                   // best | auto | saver
    val qualityMobile = str("quality_mobile", "auto")      // best | auto | saver (on mobile data)
    val autoRadio = bool("auto_radio", true)
    val normalize = bool("normalize", true)
    val skipSilence = bool("skip_silence", false)
    val gapless = bool("gapless", true)
    val persistQueue = bool("persist_queue", true)
    val resumeOnStart = bool("resume_on_start", true)
    val speed = float("speed", 1f)
    val pitch = float("pitch", 1f)
    val sleepFade = bool("sleep_fade", true)
    val pauseOnNoisy = bool("pause_noisy", true)
    // New key in Car 1.0.1: 1.0 defaulted to "keep playing", which the user did not want. Default: stop.
    val stopOnSwipe = bool("stop_on_swipe_v2", true)       // stop when Mouara is swiped away from Recents
    val cacheMb = int("cache_mb", 1024)
    val preferVideo = bool("prefer_video", false)
    val videoHdr = bool("video_hdr", true)                 // HDR / Dolby Vision output when the screen supports it
    val videoMaxHeight = int("video_max_h", 1080)

    // ---- Sound
    val eqEnabled = bool("eq_enabled", false)
    val eqBands = str("eq_bands", "")
    val eqPreset = str("eq_preset", "Flat")
    val soundStyle = str("sound_style", "Normal")          // Normal | Warm | Bright | Spatial | Night
    val bassBoost = int("bass_boost", 0)                   // 0..1000
    val virtualizer = int("virtualizer", 0)                // 0..1000
    val ambientMode = bool("ambient_mode", false)

    // ---- Appearance
    val theme = str("theme", "dark")                       // system | light | dark (car: dark by default)
    val pureBlack = bool("pure_black", true)
    val font = str("font", "plus_jakarta_sans")
    val lyricsFont = str("lyrics_font", "plus_jakarta_sans")
    val accent = str("accent", "artwork")                  // artwork | rose | ocean | mint | sunset | lavender | mono
    val playerStyle = str("player_style", "immersive")     // immersive | card
    val playerBackground = str("player_bg", "flow")        // flow | blur | solid
    val showCodec = bool("show_codec", true)
    val hdArtwork = bool("hd_artwork", true)
    val enhanceArtwork = bool("enhance_artwork", true)     // on-device detail enhancement of small covers
    val appIcon = str("app_icon", "Default")
    val navLabels = bool("nav_labels", true)
    val cornerScale = int("corner_scale", 100)

    // ---- Performance
    val glassLevel = str("glass_level", "auto")            // auto | full | blur | frosted
    val motion = str("motion", "full")                     // full | reduced
    val animatedBackground = bool("animated_bg", false)
    val highRefresh = bool("high_refresh", true)
    val phoneScore = int("phone_score", 0)

    // ---- Car
    val carBootStart = bool("car_boot_start", true)        // open Mouara Car when the head unit boots
    val carTextScale = float("car_text_scale", 1.12f)      // larger type for reading at a glance
    val carDriveMode = bool("car_drive_mode", false)       // big-button driving view
    val carRail = str("car_rail", "right")                 // right | left: the rail sits on the driver's side (RHD default)

    // ---- Lyrics
    val lyricsOn = bool("lyrics_on", true)
    val lyricsProviders = str("lyrics_providers", "betterlyrics,lyricsplus,binilyrics,paxsenix,simpmusic,lrclib,kugou,youtube")
    val lyricsDisabled = str("lyrics_disabled", "")
    val lyricsSize = float("lyrics_size", 30f)
    val lyricsAlign = str("lyrics_align", "start")         // start | center
    val lyricsWordSync = bool("lyrics_word_sync", true)
    val lyricsBlur = bool("lyrics_blur", false)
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

    /** Preferences carried by a backup / QR transfer. Account secrets are deliberately left out. */
    val exportable: List<Pref<*>> by lazy {
        listOf(
            language, region, startTab, hideExplicit, hideVideos, keepHistory, keepSearches, haptics,
            quality, qualityMobile, autoRadio, normalize, skipSilence, gapless, persistQueue, speed, pitch,
            sleepFade, pauseOnNoisy, cacheMb, preferVideo, videoHdr, videoMaxHeight,
            eqEnabled, eqBands, eqPreset, soundStyle, bassBoost, virtualizer, ambientMode,
            theme, pureBlack, font, lyricsFont, accent, playerStyle, playerBackground, showCodec, hdArtwork, enhanceArtwork,
            appIcon, navLabels, cornerScale,
            lyricsOn, lyricsProviders, lyricsDisabled, lyricsSize, lyricsAlign, lyricsWordSync, lyricsGlow,
            lyricsTranslate, lyricsTranslateTo, lyricsRomanize, lyricsOffset, lyricsPreviewInPlayer,
            widgetStyle, widgetLyrics, ytAutoSync, ytPushLikes,
            // Device-specific prefs (glass, motion, refresh, lyric blur, stop-on-swipe, resume) are not carried
            // between devices, so a phone backup never turns the car's settings back into phone settings.
            carTextScale, carRail,
        ) + com.mouara.car.island.IslandPrefs.all
    }

    /** Saved on this device but never put in a backup (see [exportable]). */
    private val deviceOnly: List<Pref<*>> by lazy {
        listOf(glassLevel, motion, animatedBackground, highRefresh, stopOnSwipe, resumeOnStart, lyricsBlur, carBootStart, carDriveMode)
    }

    private val secrets: List<Pref<*>> by lazy {
        listOf(
            ytCookie, ytDataSyncId, ytVisitor, ytName, ytHandle, ytAvatar, ytLastSync,
            spotifyClientId, spotifyToken, spotifyRefresh, spotifyExpires, spotifyName, spotifyCookie, spotifyAvatar,
            lastBackup, firstRun, installedAt, phoneScore,
        )
    }

    lateinit var sp: SharedPreferences
        private set

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("mouara", Context.MODE_PRIVATE)
        (exportable + deviceOnly + secrets).forEach { it.bind(sp) }
        if (installedAt.value == 0L) installedAt.value = System.currentTimeMillis()
        Lang.load()
    }

    /** Backing store for InnerTubeX's cached cipher hints. */
    val keyValue: KeyValueStore = object : KeyValueStore {
        override fun getString(key: String) = if (::sp.isInitialized) sp.getString("kv_$key", null) else null
        override fun putString(key: String, value: String) { if (::sp.isInitialized) sp.edit().putString("kv_$key", value).apply() }
        override fun getLong(key: String) = if (::sp.isInitialized) sp.getLong("kv_$key", 0L) else 0L
        override fun putLong(key: String, value: Long) { if (::sp.isInitialized) sp.edit().putLong("kv_$key", value).apply() }
    }

    fun lyricsOrder(): List<String> {
        val disabled = lyricsDisabled.value.split(',').filter { it.isNotBlank() }.toSet()
        val known = listOf("betterlyrics", "lyricsplus", "binilyrics", "paxsenix", "simpmusic", "lrclib", "kugou", "youtube")
        val order = lyricsProviders.value.split(',').filter { it in known }.toMutableList()
        known.forEach { if (it !in order) order += it }
        return order.filter { it !in disabled }
    }
}
