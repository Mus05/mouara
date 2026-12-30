package com.mouara.music.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.mouara.music.R
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Everything added in 3.3 that can be switched. The look underneath is the one of 3.2; with the level "original" every
 * switch here is off and the app draws exactly what 3.2 drew (LookTest compares the pictures).
 *
 * The Effects page, the levels and "reset" are all made from [switches], so a new effect needs one line here.
 */
object Fx {
    enum class Group { Player, Background, Lyrics, Bar, Home, Lists, Menus }

    class Switch(val pref: Pref<Boolean>, val group: Group, val icon: Int, private val ms: String, private val en: String, val premium: Boolean = true) {
        val title: String get() = tr(ms, en)
    }

    // ---- player
    val artSwap = bool("fx3_art_swap", true)          // covers melt into each other and follow the finger
    val artSheen = bool("fx3_art_sheen", true)        // light passes over a new cover
    val artGlow = bool("fx3_art_glow", true)          // the shadow takes the colour of the song
    val artBreath = bool("fx3_art_breath", true)
    val iconMorph = bool("fx3_icon_morph", true)
    val playGlow = bool("fx3_play_glow", true)
    val nudge = bool("fx3_nudge", true)
    val heartBurst = bool("fx3_heart", true)
    val doubleTapLike = bool("fx3_double_tap", true)
    val timeGlow = bool("fx3_time_glow", true)
    val timeBubble = bool("fx3_time_bubble", true)
    val rollTime = bool("fx3_roll_time", true)
    val titleSlide = bool("fx3_title_slide", true)
    val prism = bool("fx5_prism", true)               // rainbow on the disc and round the play button
    // ---- background
    val dust = bool("fx5_dust", true)                 // specks of light in the light
    val particles = bool("fx3_particles", false)
    val melt = bool("fx3_melt", true)
    // ---- lyrics
    val wordGlow = bool("fx3_word_glow", true)
    val lyricsEdge = bool("fx3_lyrics_edge", true)
    val lyricsDots = bool("fx3_lyrics_dots", true)
    val previewSlide = bool("fx3_preview_slide", true)
    // ---- bottom bar
    val tiltLight = bool("fx5_tilt_light", true)      // bright edges turn with the phone
    val tabFill = bool("fx5_tab_fill", true)          // the chosen tab fills up like a drop
    val miniRing = bool("fx3_mini_ring", true)
    val miniSpin = bool("fx3_mini_spin", false)
    val miniMarquee = bool("fx3_mini_marquee", true)
    val miniFollow = bool("fx3_mini_follow", true)
    val glassSheen = bool("fx3_glass_sheen", true)
    val tabTrail = bool("fx3_tab_trail", true)
    // ---- home and pages
    val flow3d = bool("fx5_flow3d", true)             // big cards stand in a curve
    val pull = bool("fx3_pull", true)
    val titleDepth = bool("fx3_title_depth", true)
    val cardDepth = bool("fx3_card_depth", true)
    val mixFan = bool("fx3_mix_fan", true)
    val touchLight = bool("fx3_touch_light", true)
    val skyTime = bool("fx3_sky_time", true)
    val fabIn = bool("fx3_fab_in", true)
    val pageDots = bool("fx3_page_dots", true)
    val chipSlide = bool("fx3_chip_slide", true)
    val headShrink = bool("fx3_head_shrink", true)
    val heroStretch = bool("fx3_hero_stretch", true)
    // ---- lists
    val listMotion = bool("fx3_list_motion", true)
    val swipeHint = bool("fx3_swipe_hint", true)
    val countUp = bool("fx3_count_up", true)
    val tiltCard = bool("fx3_tilt_card", true)
    val toTop = bool("fx3_to_top", true)
    val searchGlow = bool("fx3_search_glow", true)
    // ---- menus and touch
    val sheetDrag = bool("fx3_sheet_drag", true)
    val menuStagger = bool("fx3_menu_stagger", true)
    val pageSink = bool("fx3_page_sink", true)
    val touchRipple = bool("fx3_touch_ripple", true)
    val toastFx = bool("fx3_toast", true)
    val drawnCheck = bool("fx3_check", true)
    val dropsLoader = bool("fx3_drops_loader", true)

    val switches: List<Switch> = listOf(
        Switch(artSwap, Group.Player, R.drawable.ic_image, "Cover bertukar licin dan ikut jari", "Covers melt and follow the finger"),
        Switch(artSheen, Group.Player, R.drawable.ic_sparkles, "Kilauan pada cover baharu", "Light over a new cover"),
        Switch(artGlow, Group.Player, R.drawable.ic_sun, "Bayang ikut warna lagu", "Shadow in the song's colour"),
        Switch(artBreath, Group.Player, R.drawable.ic_waves_horizontal, "Cover bernafas", "Breathing cover"),
        Switch(iconMorph, Group.Player, R.drawable.io_play, "Ikon berubah bentuk", "Icons that change shape"),
        Switch(playGlow, Group.Player, R.drawable.ic_circle_play, "Cahaya butang main ikut bass", "Play button glows with the bass"),
        Switch(nudge, Group.Player, R.drawable.ic_skip_forward, "Butang menolak ikut arah", "Buttons push in their direction"),
        Switch(heartBurst, Group.Player, R.drawable.ic_heart, "Hati meletup kecil", "Bursting heart"),
        Switch(doubleTapLike, Group.Player, R.drawable.ic_mouse_pointer_click, "Ketuk cover dua kali untuk suka", "Double-tap the cover to like"),
        Switch(timeGlow, Group.Player, R.drawable.ic_circle_dot, "Hujung garis masa bercahaya", "Glow at the end of the time line"),
        Switch(timeBubble, Group.Player, R.drawable.ic_message_square_text, "Gelembung masa semasa seret", "Time bubble while dragging"),
        Switch(rollTime, Group.Player, R.drawable.ic_clock, "Nombor masa bergolek", "Rolling time digits"),
        Switch(titleSlide, Group.Player, R.drawable.ic_type, "Tajuk masuk beranimasi", "Titles slide in"),
        Switch(prism, Group.Player, R.drawable.ic_disc_3, "Pelangi pada cakera", "Rainbow on the disc"),
        Switch(dust, Group.Background, R.drawable.ic_sparkles, "Debu cahaya di latar", "Specks of light in the background"),
        Switch(melt, Group.Background, R.drawable.ic_blend, "Warna latar bertukar licin", "Background colours melt"),
        Switch(particles, Group.Background, R.drawable.ic_star, "Zarah cahaya terapung", "Floating light", premium = false),
        Switch(wordGlow, Group.Lyrics, R.drawable.ic_sparkles, "Cahaya pada perkataan semasa", "Glow on the sung word"),
        Switch(lyricsEdge, Group.Lyrics, R.drawable.ic_layers, "Tepi atas dan bawah memudar", "Fading edges"),
        Switch(lyricsDots, Group.Lyrics, R.drawable.ic_droplet, "Titisan semasa jeda muzik", "Drops during instrumental parts"),
        Switch(previewSlide, Group.Lyrics, R.drawable.ic_captions, "Pratonton lirik beranimasi", "Animated lyric preview"),
        Switch(tiltLight, Group.Bar, R.drawable.ic_smartphone, "Kilau kaca ikut condong telefon", "Glass glints follow the tilt"),
        Switch(tabFill, Group.Bar, R.drawable.ic_droplet, "Ikon tab terisi macam air", "Tab icons fill like water"),
        Switch(miniRing, Group.Bar, R.drawable.ic_circle_dot, "Cincin masa keliling cover", "Time ring around the cover"),
        Switch(miniSpin, Group.Bar, R.drawable.ic_disc_3, "Cover berputar", "Spinning cover", premium = false),
        Switch(miniMarquee, Group.Bar, R.drawable.ic_text_cursor_input, "Tajuk panjang bergerak", "Long titles scroll"),
        Switch(miniFollow, Group.Bar, R.drawable.ic_hand, "Pemain mini ikut jari", "Small player follows the finger"),
        Switch(glassSheen, Group.Bar, R.drawable.ic_sparkles, "Kilauan kaca bila lagu bertukar", "Light over the glass on a new song"),
        Switch(tabTrail, Group.Bar, R.drawable.ic_droplet, "Ekor cahaya titisan tab", "Trail behind the tab drop"),
        Switch(flow3d, Group.Home, R.drawable.ic_layers, "Kad besar melengkung 3D", "Big cards in a 3D curve"),
        Switch(pull, Group.Home, R.drawable.ic_refresh_cw, "Tarik untuk segar semula", "Pull to refresh"),
        Switch(titleDepth, Group.Home, R.drawable.ic_type, "Tajuk besar berkedalaman", "Large titles with depth"),
        Switch(cardDepth, Group.Home, R.drawable.ic_layers, "Kad berkedalaman", "Cards with depth"),
        Switch(mixFan, Group.Home, R.drawable.ic_disc_album, "Kipas cover mix", "Mix covers fan out"),
        Switch(touchLight, Group.Home, R.drawable.ic_hand, "Cahaya kad ikut sentuhan", "Card light follows the touch"),
        Switch(skyTime, Group.Home, R.drawable.ic_sunset, "Cahaya latar ikut waktu", "Light follows the hour"),
        Switch(fabIn, Group.Home, R.drawable.ic_move, "Butang terapung muncul satu-satu", "Floating buttons appear in turn"),
        Switch(pageDots, Group.Home, R.drawable.ic_ellipsis, "Titik halaman Pilihan pantas", "Page dots under Quick picks"),
        Switch(chipSlide, Group.Home, R.drawable.ic_tag, "Cip penapis bertukar licin", "Filter chips change smoothly"),
        Switch(headShrink, Group.Home, R.drawable.ic_disc, "Cover album mengecil semasa skrol", "Album covers shrink while scrolling"),
        Switch(heroStretch, Group.Home, R.drawable.ic_maximize, "Gambar artis meregang", "Stretching artist picture"),
        Switch(listMotion, Group.Lists, R.drawable.ic_list, "Baris masuk dan pindah beranimasi", "Rows move into place"),
        Switch(swipeHint, Group.Lists, R.drawable.ic_trash, "Tanda semasa leret buang", "Sign while swiping away"),
        Switch(countUp, Group.Lists, R.drawable.ic_trending_up, "Nombor mengira naik", "Numbers count up"),
        Switch(tiltCard, Group.Lists, R.drawable.ic_smartphone, "Kad Pustaka ikut condong telefon", "Library card follows the tilt"),
        Switch(toTop, Group.Lists, R.drawable.ic_arrow_up, "Butang balik ke atas", "Back-to-top button"),
        Switch(searchGlow, Group.Lists, R.drawable.ic_search, "Kotak carian menyala", "Glowing search field"),
        Switch(sheetDrag, Group.Menus, R.drawable.ic_grip_vertical, "Tarik helaian untuk tutup", "Drag sheets to close"),
        Switch(menuStagger, Group.Menus, R.drawable.ic_list_ordered, "Isi menu masuk berperingkat", "Menu items arrive in turn"),
        Switch(pageSink, Group.Menus, R.drawable.ic_minimize, "Halaman mengecil di belakang helaian", "Page sinks behind sheets"),
        Switch(touchRipple, Group.Menus, R.drawable.ic_mouse_pointer_click, "Cahaya di tempat sentuhan", "Light under the finger"),
        Switch(toastFx, Group.Menus, R.drawable.ic_bell, "Mesej kecil berikon", "Messages with icons"),
        Switch(drawnCheck, Group.Menus, R.drawable.ic_check, "Tanda semak dilukis", "Ticks are drawn"),
        Switch(dropsLoader, Group.Menus, R.drawable.ic_droplet, "Pemuat titisan", "Loading drops"),
    )

    fun groupName(g: Group) = when (g) {
        Group.Player -> tr("Pemain", "Player"); Group.Background -> tr("Latar", "Background"); Group.Lyrics -> tr("Lirik", "Lyrics")
        Group.Bar -> tr("Bar bawah dan pemain mini", "Bottom bar and small player"); Group.Home -> tr("Utama, album dan artis", "Home, albums and artists")
        Group.Lists -> tr("Senarai dan carian", "Lists and search"); Group.Menus -> tr("Menu dan sentuhan", "Menus and touch")
    }

    // ---- choices and amounts
    val level = str("fx3_level", "premium")           // original | premium | max | custom
    val scrubStyle = str("fx5_scrub", "wave")         // plain | wavy | wave
    val visColor = str("fx3_vis_color", "white")      // white | song
    val visSense = int("fx3_vis_sense", 100)          // %
    val bgSpeed = int("fx3_bg_speed", 100)            // %
    val bgDim = int("fx3_bg_dim", 22)                 // % black over the flowing colours
    val bgBeat = int("fx3_bg_beat", 100)              // %
    val lyricsColor = str("fx3_lyrics_color", "white") // white | song
    val lyricsFlow = str("fx3_lyrics_flow", "flow")   // flow | fade | bounce
    val lyricsGap = int("fx3_lyrics_gap", 20)         // dp
    val lyricsWeight = int("fx5_lyrics_weight", 600)
    val lyricsBlurAmount = int("fx3_lyrics_blur", 100) // %
    val lyricsAwake = bool("fx3_lyrics_awake", true)
    val homeSky = str("fx3_home_sky", "both")         // both | aurora | bubbles | stars | off
    val pageMotion = str("fx3_page_motion", "slide")  // slide | fade | zoom
    val motionSpeed = int("fx3_motion_speed", 100)    // %, higher = quicker
    val glassAmount = int("fx3_glass_amount", 100)    // %
    val glassKind = str("fx5_glass_kind", "clear")    // clear | frosted
    val lightAmount = int("fx5_light", 100)           // % of the light behind everything, 0 = black
    val introLength = str("fx3_intro", "full")        // full | short
    val ecoBattery = bool("fx3_eco", true)
    val touchSound = bool("fx3_touch_sound", false)

    private val amounts: List<Pref<*>> = listOf(scrubStyle, visColor, visSense, bgSpeed, bgDim, bgBeat, lyricsColor, lyricsFlow, lyricsGap, lyricsWeight,
        lyricsBlurAmount, homeSky, pageMotion, motionSpeed, glassAmount, glassKind, lightAmount, introLength)

    // ---- not effects, so no level touches them
    val hapticLevel = int("haptic_level", 2)          // 1 light, 2 medium, 3 strong
    val textScale = int("text_scale", 100)            // %
    val customAccent = int("accent_custom", 0xFFFF375F.toInt())
    val darkFrom = int("dark_from", 19)               // hours, for the theme "schedule"
    val darkTo = int("dark_to", 7)
    val homeFab = bool("home_fab5", false)
    val homeHidden = str("home_hidden", "")           // parts of Home that are switched off
    val swipeNext = bool("swipe_next", true)          // song rows: swipe right = play next
    val boldText = bool("bold_text", false)
    val highContrast = bool("high_contrast", false)
    val bigControls = bool("big_controls", false)
    // player
    val jumpButtons = bool("jump_buttons", false)
    val jumpSecs = int("jump_secs", 10)
    val timeTotal = bool("time_total", false)         // the right-hand time: whole length instead of what is left
    val coverShape = str("cover_shape", "square")     // square | circle | vinyl (card player)
    val showVolume = bool("show_volume", true)
    val focusMode = bool("focus_mode", false)
    val nextHint = bool("next_hint", true)
    val swipeQueue = bool("swipe_queue", true)
    val playerAwake = bool("player_awake", false)
    // playing
    val softPause = bool("soft_pause", true)
    val prevRestart = bool("prev_restart", true)
    val varyArtists = bool("vary_artists", false)
    val dataSaver = bool("data_saver", false)
    val downloadLikes = bool("download_likes", false)
    val downloadWifi = bool("download_wifi", false)
    val earRest = int("ear_rest", 0)                  // hours, 0 = off
    // library
    val listGrid = bool("list_grid", false)
    val listSort = str("list_sort", "")               // "liked=title,downloads=artist"
    val searchKeyboard = bool("search_keyboard", false)
    val autoBackup = bool("auto_backup", true)
    val offlineNote = bool("offline_note", true)
    // desk
    val deskBattery = bool("desk_battery", true)
    val deskNight = bool("desk_night", false)
    val deskHours = str("desk_hours", "auto")         // auto | 12 | 24
    val deskSeconds = bool("desk_seconds", false)
    val deskRing = bool("desk_ring", true)
    // this phone only
    val privateSession = bool("private_session", false)
    val newsSeen = int("news_seen", 0)

    private val other: List<Pref<*>> = listOf(lyricsAwake, ecoBattery, touchSound, hapticLevel, textScale, customAccent, darkFrom, darkTo, homeFab, homeHidden, swipeNext,
        boldText, highContrast, bigControls, jumpButtons, jumpSecs, timeTotal, coverShape, showVolume, focusMode, nextHint, swipeQueue, playerAwake,
        softPause, prevRestart, varyArtists, dataSaver, downloadLikes, downloadWifi, earRest, listGrid, listSort, searchKeyboard, autoBackup, offlineNote,
        deskBattery, deskNight, deskHours, deskSeconds, deskRing)

    /** Carried by backups. */
    val shared: List<Pref<*>> get() = switches.map { it.pref } + amounts + level + other
    val privateToPhone: List<Pref<*>> get() = listOf(privateSession, newsSeen)

    fun apply(to: String) {
        amounts.forEach { it.reset() }
        when (to) {
            "original" -> switches.forEach { it.pref.value = false }
            "max" -> { switches.forEach { it.pref.value = true }; visColor.value = "song"; lyricsFlow.value = "bounce"; bgBeat.value = 140 }
            else -> switches.forEach { it.pref.value = it.premium }
        }
        level.value = to
    }

    /** One effect was changed by hand: the level is no longer one of the ready-made ones. */
    fun touched() { level.value = "custom" }

    fun levelName(k: String) = when (k) {
        "original" -> tr("Tenang", "Calm"); "max" -> tr("Maksimum", "Maximum"); "custom" -> tr("Pilihan sendiri", "Your own"); else -> "Premium"
    }

    // ---- does anything move at all?

    /** Saving battery ([Eco], when effects rest with it) or the phone's own "remove animations". */
    val calm = MutableStateFlow(false)
    val moves: Boolean get() = Prefs.motion.value != "reduced" && !calm.value

    @Composable
    fun moves(): Boolean {
        val m by Prefs.motion.flow.collectAsState()
        val k by calm.collectAsState()
        return m != "reduced" && !k
    }

    /** The effect is chosen and things may move. */
    @Composable
    fun on(p: Pref<Boolean>): Boolean {
        val v by p.flow.collectAsState()
        return moves() && v
    }

    fun live(p: Pref<Boolean>): Boolean = p.value && moves
}

/** Reads a preference as Compose state. */
@Composable
fun <T> Pref<T>.now(): T { val v by flow.collectAsState(); return v }
