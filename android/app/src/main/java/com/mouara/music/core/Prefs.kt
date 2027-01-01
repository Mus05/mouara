package com.mouara.music.core

import android.content.Context
import android.content.SharedPreferences
import com.mouara.music.yt.KeyValueStore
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
    val quality = str("quality", "best")                   // max | best | balanced | auto | saver
    val qualityMobile = str("quality_mobile", "auto")      // the same, on mobile data
    val qualityDownload = str("quality_download", "best")  // max | best | balanced
    val hiFi = bool("hifi_out", true)                      // 32-bit float all the way to the phone's mixer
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
    val fadeSecs = int("fade_secs", 0)                     // songs melt into each other over this many seconds
    val flipPause = bool("flip_pause", false)              // face down = pause
    val shakeSkip = bool("shake_skip", false)              // shake = next song
    val stopOnSwipe = bool("stop_on_swipe", true)          // stop when Mouara is swiped away from Recents
    val cacheMb = int("cache_mb", 1024)

    // ---- Sound
    val eqEnabled = bool("eq_enabled", false)
    val eqBands = str("eq_bands", "")
    val eqPreset = str("eq_preset", "Flat")
    val eqBands10 = str("eq_bands10", "")                  // ten levels in dB (2.0); eqBands is the 1.x list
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
    val fxOutput = str("fx_output", "auto")                // auto | head | speaker
    val bassBoost = int("bass_boost", 0)                   // 0..1000
    val virtualizer = int("virtualizer", 0)                // 0..1000
    val ambientMode = bool("ambient_mode", false)

    // ---- Appearance
    val theme = str("theme", "system")                     // system | light | dark | schedule
    val pureBlack = bool("pure_black", true)
    val font = str("font", "inter")
    val lyricsFont = str("lyrics_font", "inter")
    val accent = str("accent", "artwork")                  // artwork | rose | ocean | mint | sunset | lavender | mono | custom
    val playerStyle = str("player_style", "poster")        // poster (6.0) | disc | immersive | card
    val backdropKind = str("backdrop6", "cover")           // what lies behind the pages: cover | light (5.0)
    val playerBackground = str("player_bg", "flow")        // flow (light) | river | blur | solid
    val visualizer = str("visualizer", "off")              // off | bars | wave | ring | dots | mirror
    val videoQuality = str("video_quality", "auto")        // auto (HD on Wi-Fi) | hd | sd
    val tapFx = str("tap_fx", "random")                    // off | drop | vinyl | notes | random
    val art3d = bool("art_3d", true)                       // artwork that follows the tilt of the phone
    val deskFace = int("desk_face", 0)                     // the clock face last used on the desk
    val videoAuto = bool("video_auto", false)              // open songs with their video
    val videoMobile = bool("video_mobile", true)           // also on mobile data
    val videoPip = bool("video_pip", true)                 // small floating window when leaving the app
    val showCodec = bool("show_codec", true)
    val hdArtwork = bool("hd_artwork", true)
    val enhanceArtwork = bool("enhance_artwork", true)     // on-device detail enhancement of small covers
    val appIcon = str("app_icon", "Default")
    val navLabels = bool("nav_labels", false)
    val cornerScale = int("corner_scale", 100)

    // ---- Performance
    val glassLevel = str("glass_level", "auto")            // auto | full | blur | frosted
    val motion = str("motion", "full")                     // full | reduced
    val animatedBackground = bool("animated_bg", true)
    val highRefresh = bool("high_refresh", true)
    val introAnim = bool("intro_anim", true)               // cinematic opening on cold start
    val introSound = bool("intro_sound", true)             // its short synthesized "thump"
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
    val updateTest = bool("update_test", false)            // also versions that are still being tried out
    val updateChecked = long("update_checked", 0L)
    val updateSeen = int("update_seen", 0)                 // versionCode already offered by itself
    val lookVersion = int("look_version", 0)               // set by 2.3 - 3.1, the versions with other looks

    /** Preferences carried by a backup / QR transfer. Account secrets are deliberately left out. */
    val exportable: List<Pref<*>> by lazy {
        listOf(
            language, region, startTab, hideExplicit, hideVideos, keepHistory, keepSearches, haptics,
            quality, qualityMobile, qualityDownload, hiFi, autoRadio, normalize, skipSilence, gapless, persistQueue, resumeOnStart, speed, pitch,
            sleepFade, pauseOnNoisy, stopOnSwipe, cacheMb,
            eqEnabled, eqBands, eqBands10, eqSaved, eqPreset, soundStyle, bassBoost, virtualizer, ambientMode,
            fxOn, fxSpace, fxSpaceAmount, fxClarity, fxResonance, fxVocal, fxOrbit, fxNight, fxOutput,
            visualizer, videoQuality, tapFx, art3d, deskFace, fadeSecs, flipPause, shakeSkip, videoAuto, videoMobile, videoPip,
            theme, pureBlack, font, lyricsFont, accent, playerStyle, playerBackground, backdropKind, showCodec, hdArtwork, enhanceArtwork,
            appIcon, navLabels, cornerScale, glassLevel, motion, animatedBackground, highRefresh, introAnim, introSound,
            lyricsOn, lyricsProviders, lyricsDisabled, lyricsSize, lyricsAlign, lyricsWordSync, lyricsBlur, lyricsGlow,
            lyricsTranslate, lyricsTranslateTo, lyricsRomanize, lyricsOffset, lyricsPreviewInPlayer,
            widgetStyle, widgetLyrics, ytAutoSync, ytPushLikes, updateAuto,
        ) + com.mouara.music.island.IslandPrefs.all + com.mouara.music.drive.DrivePrefs.shared + Fx.shared + Eco.prefs + com.mouara.music.playback.Ways.shared + com.mouara.music.geng.ChatPrefs.shared + Opt.shared
    }

    /** What an account carries from phone to phone: all of the above, except what depends on the phone itself. */
    val kept: List<Pref<*>> by lazy {
        val here = setOf<Pref<*>>(appIcon, glassLevel, highRefresh, cacheMb, animatedBackground) + com.mouara.music.island.IslandPrefs.all + Eco.prefs
        exportable.filterNot { it in here }
    }

    private val secrets: List<Pref<*>> by lazy {
        listOf(
            ytCookie, ytDataSyncId, ytVisitor, ytName, ytHandle, ytAvatar, ytLastSync,
            spotifyClientId, spotifyToken, spotifyRefresh, spotifyExpires, spotifyName, spotifyCookie, spotifyAvatar,
            lastBackup, firstRun, installedAt, phoneScore, updateTest, updateChecked, updateSeen, lookVersion,
        ) + com.mouara.music.drive.DrivePrefs.privateToPhone + Fx.privateToPhone + com.mouara.music.geng.GengPrefs.all + com.mouara.music.account.Saver.prefs + EcoMeter.prefs + Stops.prefs + Lock.prefs + com.mouara.music.playback.Ways.privateToPhone + com.mouara.music.playback.Alarms.prefs + com.mouara.music.geng.ChatPrefs.privateToPhone + com.mouara.music.geng.Plans.prefs + com.mouara.music.geng.Jams.prefs + Opt.privateToPhone + Profiles.prefs
    }

    lateinit var sp: SharedPreferences
        private set

    /** 3.2 is the original look again: settings that only the looks in between knew go back to the original ones. */
    private fun fitLook() {
        if (accent.value == "pearl") accent.reset()
        if (appIcon.value == "Cocoa" || appIcon.value == "Drop") appIcon.value = "Default" // both show the original icon now
        if (lookVersion.value in 1..3) playerStyle.reset() // 3.0 had chosen the card for everybody
        // 5.0 is a new look: the player starts with the disc for everybody, whatever was chosen for the looks before.
        if (lookVersion.value < 6) { playerStyle.reset(); playerBackground.reset(); lookVersion.value = 6 }
        // 6.0 looks like Mouara on the PC: cover behind everything, Inter, a plain time line, signs without names. Once; what is chosen afterwards stays.
        if (lookVersion.value < 7) {
            playerStyle.reset(); playerBackground.reset(); backdropKind.reset(); navLabels.reset(); Fx.scrubStyle.reset(); Fx.miniRing.reset(); Fx.wordGlow.reset()
            listOf(font, lyricsFont).forEach { if (it.value == "plus_jakarta_sans") it.reset() }
            lookVersion.value = 7
        }
    }

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("mouara", Context.MODE_PRIVATE)
        (exportable + secrets).forEach { it.bind(sp) }
        if (installedAt.value == 0L) installedAt.value = System.currentTimeMillis()
        fitLook()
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
