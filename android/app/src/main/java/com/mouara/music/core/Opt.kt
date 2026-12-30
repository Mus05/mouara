package com.mouara.music.core

/** Settings that came with 4.2. What changes how the app behaves begins switched off. */
object Opt {
    // ---- library
    val albumGroups = bool("lib_album_groups", false)      // albums under the name of their artist
    val releaseNotes = bool("rel_notify", false)           // a notification when a followed artist has something new
    /** Playlists (ids, and "liked") whose songs are kept on this phone by themselves. */
    val keepLists = str("dl_lists", "")
    val downloadCap = int("dl_cap", 0)                     // MB, 0 = no limit
    val downloadCard = bool("dl_card", false)              // new downloads go to the memory card

    // ---- lyrics
    val lyricsOffline = bool("lyrics_offline", true)       // a download brings its words along
    val lyricsScroll = int("lyrics_scroll", 0)             // %, for words without times; 0 = stand still
    val lyricsNotice = bool("lyrics_notice", false)        // the line being sung in the player's notification
    val cardStyle = str("lyrics_card", "cover")            // LyricCards

    // ---- sound
    val eqPoints = str("eq_points", "")                    // EqPoint list (JSON)
    val mono = bool("snd_mono", false)
    val balance = int("snd_balance", 0)                    // -100 left .. 100 right
    val crossfeed = int("snd_cross", 0)                    // 0..100, headphones only
    val volumeCap = int("snd_cap", 100)                    // % of the phone's volume, 100 = no limit
    val capWorn = bool("snd_cap_worn", true)               // only with headphones
    val soundByDevice = bool("snd_by_device", false)       // every headphone and speaker keeps its own sound
    val deviceSounds = str("snd_devices", "")              // device → SoundShot (JSON)
    val lastDevice = str("snd_last_device", "")
    val ambience = str("amb_mix", "")                      // "rain=40,waves=20"
    val ambienceFollows = bool("amb_follow", true)         // rests when the music rests
    val sound: List<Pref<*>> get() = listOf(eqPoints, mono, balance, crossfeed)

    // ---- finding music
    val radioNoLiked = bool("radio_no_liked", false)
    val chartCountry = str("chart_country", "")            // "" = the content region, ZZ = the whole world
    val homeOrder = str("home_order", "")                  // homeParts, as arranged
    val homePins = bool("home_pins", false)                // what is pinned stands on Home too
    val savedSearches = str("saved_searches", "")          // one a line

    // ---- the phone around Mouara
    val friendSongs = str("w_friends", "")                 // widget/MoreWidgets.kt: Heard (JSON)
    val notifButtons = str("notif_buttons", "like")        // up to two of PlaybackService.extraButtons
    val tasker = bool("tasker", false)
    val downloadNote = bool("dl_note", false)
    val shareTo = str("share_to", "play")                  // a link from another app: play | next | queue | ask

    val focusPlan = int("focus_plan", 0)                   // Focus.plans

    val kidsOn = bool("kids_on", false)                    // stays on when the app is opened again
    val kidsLists = str("kids_lists", "")

    fun has(p: Pref<String>, id: String) = id in p.value.split(',')
    fun flip(p: Pref<String>, id: String, on: Boolean) { p.value = (p.value.split(',').filter { it.isNotBlank() && it != id } + if (on) listOf(id) else emptyList()).joinToString(",") }

    val shared: List<Pref<*>> get() = listOf(albumGroups, releaseNotes, lyricsOffline, lyricsScroll, lyricsNotice, cardStyle, ambienceFollows, radioNoLiked, chartCountry, homeOrder, homePins, savedSearches, notifButtons, downloadNote, shareTo, focusPlan) + sound
    val privateToPhone: List<Pref<*>> get() = listOf(keepLists, downloadCap, downloadCard, volumeCap, capWorn, soundByDevice, deviceSounds, lastDevice, ambience, friendSongs, tasker, kidsOn, kidsLists)
}
