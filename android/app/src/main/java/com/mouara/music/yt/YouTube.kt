package com.mouara.music.yt

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.models.YouTubeClient
import com.metrolist.innertubex.models.YouTubeLocale
import com.mouara.music.core.Net
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Mouara's YouTube Music facade. Raw requests go through InnerTubeX ([InnerTube]);
 * this file turns the WEB_REMIX JSON into Mouara models.
 */
object YouTube {
    val tube: InnerTube by lazy { InnerTube(Net.ktor) }
    private val client get() = YouTubeClient.WEB_REMIX

    fun setLocale(gl: String, hl: String) {
        runCatching { tube.locale = YouTubeLocale(gl = gl.ifBlank { "US" }, hl = hl.ifBlank { "en" }) }
    }

    private suspend fun HttpResponse.json(): JsonElement {
        val body = bodyAsText()
        if (status.value !in 200..299) throw YtException("HTTP ${status.value}", status.value)
        return Net.json.parseToJsonElement(body)
    }

    /** True while a YouTube Music cookie is installed in [tube]. */
    val signedIn: Boolean get() = runCatching { !tube.sessionSnapshot().cookie.isNullOrBlank() }.getOrDefault(false)

    /**
     * Runs a public request with the signed-in session, and if YouTube rejects the account (4xx/5xx other than
     * 404) runs it once more anonymously, so Home, Search and Explore keep working even when the login is broken.
     */
    private suspend fun call(block: suspend (InnerTube) -> HttpResponse): JsonElement = try {
        block(tube).json()
    } catch (e: YtException) {
        if (signedIn && e.code >= 400 && e.code != 404) {
            accountBroken = true
            block(tube.createIsolatedSession(includeAccount = false)).json()
        } else throw e
    }

    /** Set when a signed-in request failed and was retried without the account. */
    @Volatile var accountBroken = false

    /** Google's DATASYNC_ID looks like "123456||" (or "||123456"); only the id may go into requests. */
    fun sanitizeDataSyncId(raw: String): String =
        raw.trim().substringBefore("||").ifBlank { raw.trim().substringAfter("||", "").trim() }

    // ---------------------------------------------------------------- browse pages

    suspend fun home(continuation: String? = null, params: String? = null): Page = withContext(Dispatchers.IO) {
        val j = if (continuation != null) call { it.browse(client, continuation = continuation) }
        else call { it.browse(client, browseId = "FEmusic_home", params = params) }
        parseSectionPage(j)
    }

    suspend fun explore(): Page = withContext(Dispatchers.IO) {
        parseSectionPage(call { it.browse(client, browseId = "FEmusic_explore") })
    }

    suspend fun charts(): Page = withContext(Dispatchers.IO) {
        parseSectionPage(call { it.browse(client, browseId = "FEmusic_charts") })
    }

    /** Charts of one country (ISO code, ZZ for the whole world). The library's own request cannot carry the choice, so this one is written out; it goes without an account. */
    suspend fun chartsOf(country: String): Page = withContext(Dispatchers.IO) {
        require(Regex("[A-Z]{2}").matches(country)); val loc = tube.locale
        val body = """{"context":{"client":{"clientName":"WEB_REMIX","clientVersion":"${client.clientVersion}","gl":"${loc.gl}","hl":"${loc.hl}"}},"browseId":"FEmusic_charts","formData":{"selectedValues":["$country"]}}"""
        val text = Net.postJson("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", body, mapOf("Origin" to "https://music.youtube.com")) ?: throw YtException("charts")
        parseSectionPage(Net.json.parseToJsonElement(text))
    }

    /** Who performed, wrote and produced a song, as far as the label told YouTube. */
    suspend fun credits(videoId: String): List<Pair<String, List<String>>> = withContext(Dispatchers.IO) {
        if (videoId.length != 11) return@withContext emptyList()
        call { it.browse(client, browseId = "MPTC$videoId") }.findAll("dismissableDialogContentSectionRenderer").mapNotNull { x ->
            val names = x["subtitle"].runs.mapNotNull { r -> r["text"].str?.trim()?.takeIf { it.isNotEmpty() } }; val role = x["title"].text ?: return@mapNotNull null
            if (names.isEmpty()) null else role to names
        }
    }

    suspend fun moodsAndGenres(): Page = withContext(Dispatchers.IO) {
        parseSectionPage(call { it.browse(client, browseId = "FEmusic_moods_and_genres") })
    }

    suspend fun browsePage(browseId: String, params: String? = null): Page = withContext(Dispatchers.IO) {
        parseSectionPage(call { it.browse(client, browseId = browseId, params = params) })
    }

    suspend fun newReleases(): Page = withContext(Dispatchers.IO) {
        parseSectionPage(call { it.browse(client, browseId = "FEmusic_new_releases") })
    }

    // ---------------------------------------------------------------- search

    suspend fun search(query: String, filter: SearchFilter = SearchFilter.All): SearchResult = withContext(Dispatchers.IO) {
        val j = call { it.search(client, query = query, params = filter.params) }
        parseSearch(j, filter)
    }

    suspend fun searchMore(continuation: String, filter: SearchFilter): SearchResult = withContext(Dispatchers.IO) {
        val j = call { it.search(client, continuation = continuation) }
        val shelf = j.at("continuationContents", "musicShelfContinuation")
        SearchResult(
            items = shelf["contents"].arr.mapNotNull { parseAnyItem(it) },
            continuation = shelf.at("continuations", 0, "nextContinuationData", "continuation").str,
        )
    }

    suspend fun suggestions(input: String): Suggestions = withContext(Dispatchers.IO) {
        val j = call { it.getSearchSuggestions(client, input) }
        val queries = mutableListOf<String>()
        val items = mutableListOf<YtItem>()
        j["contents"].arr.forEach { section ->
            section.at("searchSuggestionsSectionRenderer", "contents").arr.forEach { c ->
                c.at("searchSuggestionRenderer", "suggestion").text?.let { queries += it }
                c["historySuggestionRenderer"]?.let { h -> h["suggestion"].text?.let { queries += it } }
                c["musicResponsiveListItemRenderer"]?.let { r -> parseResponsiveItem(r)?.let { items += it } }
            }
        }
        Suggestions(queries.distinct(), items)
    }

    // ---------------------------------------------------------------- detail pages

    suspend fun album(browseId: String): AlbumPage = withContext(Dispatchers.IO) {
        val j = call { it.browse(client, browseId = browseId) }
        parseAlbum(browseId, j)
    }

    suspend fun artist(browseId: String): ArtistPage = withContext(Dispatchers.IO) {
        val j = call { it.browse(client, browseId = browseId) }
        parseArtist(browseId, j)
    }

    suspend fun playlist(playlistId: String): PlaylistPage = withContext(Dispatchers.IO) {
        val browseId = if (playlistId.startsWith("VL") || playlistId.startsWith("FE")) playlistId else "VL$playlistId"
        val j = call { it.browse(client, browseId = browseId) }
        parsePlaylist(playlistId.removePrefix("VL"), j)
    }

    suspend fun playlistMore(continuation: String): Pair<List<Song>, String?> = withContext(Dispatchers.IO) {
        val j = call { it.browse(client, continuation = continuation) }
        val items = j.at("onResponseReceivedActions", 0, "appendContinuationItemsAction", "continuationItems").arr
            .ifEmpty { j.at("continuationContents", "musicPlaylistShelfContinuation", "contents").arr }
        val songs = items.mapNotNull { it["musicResponsiveListItemRenderer"]?.let { r -> parseResponsiveItem(r) as? Song } }
        val next = items.lastOrNull()?.at("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token").str
            ?: j.at("continuationContents", "musicPlaylistShelfContinuation", "continuations", 0, "nextContinuationData", "continuation").str
        songs to next
    }

    // ---------------------------------------------------------------- queue / radio

    suspend fun next(videoId: String?, playlistId: String? = null, params: String? = null, continuation: String? = null): NextResult =
        withContext(Dispatchers.IO) {
            val j = call { it.next(client, videoId = videoId, playlistId = playlistId, params = params, continuation = continuation) }
            parseNext(j)
        }

    /** Raw answer for one song, for [Videos]. */
    internal suspend fun nextJson(videoId: String): JsonElement = withContext(Dispatchers.IO) { call { it.next(client, videoId = videoId) } }

    /** Endless radio seeded from a song (YouTube Music "Start radio"). */
    suspend fun radio(videoId: String): NextResult = next(videoId, playlistId = "RDAMVM$videoId", params = "wAEB")

    /** Everything about songs of which only the ids are known, in the same order. Those that are gone are missing, see [lookUp]. */
    suspend fun songs(ids: List<String>): List<Song> = lookUp(ids).first

    private fun missing(e: Throwable) = generateSequence(e) { it.cause }.take(4).any { val m = it.message.orEmpty(); "HTTP 404" in m || "HTTP 400" in m || "HTTP 500" in m }

    /** The songs behind [ids], and the ids YouTube will not play here. Up to fifty go in one request. */
    suspend fun lookUp(ids: List<String>): Pair<List<Song>, Set<String>> = withContext(Dispatchers.IO) {
        val found = LinkedHashMap<String, Song>(); val gone = HashSet<String>(); var failed: Exception? = null
        suspend fun ask(some: List<String>) {
            // One id that no longer exists spoils the whole answer (404 or 500): ask for each half, until only that one is left.
            val j = try { call { it.getQueue(client, videoIds = some, playlistId = null) } } catch (e: Exception) {
                if (!missing(e)) throw e
                failed = e
                if (some.size == 1) gone += some else { ask(some.take(some.size / 2)); ask(some.drop(some.size / 2)) }
                return
            }
            val got = j["queueDatas"].arr
            got.forEachIndexed { i, q ->
                val r = q.at("content", "playlistPanelVideoRenderer") ?: q.at("content", "playlistPanelVideoWrapperRenderer", "primaryRenderer", "playlistPanelVideoRenderer") ?: return@forEachIndexed
                val s = parsePanelVideo(r) ?: return@forEachIndexed
                // A song can come back under the id of its present upload; the place tells which one was asked for.
                val asked = if (s.id in some) s.id else some.getOrNull(i)?.takeIf { got.size == some.size } ?: return@forEachIndexed
                if (r["unplayableText"] != null) gone += asked else found[asked] = s
            }
            some.forEach { if (it !in found) gone += it }
        }
        ids.distinct().chunked(50).forEach { ask(it) }
        // Not one of many: that is YouTube having a bad day, not a list of dead songs.
        failed?.let { if (found.isEmpty() && ids.size > 3) throw it }
        ids.mapNotNull { found[it] } to gone
    }

    suspend fun lyricsYouTube(lyricsBrowseId: String): String? = withContext(Dispatchers.IO) {
        val j = call { it.browse(client, browseId = lyricsBrowseId) }
        j.findFirst("musicDescriptionShelfRenderer")?.get("description").text
    }

    suspend fun related(browseId: String): Page = withContext(Dispatchers.IO) {
        val j = call { it.browse(client, browseId = browseId) }
        val shelves = j.findAll("musicCarouselShelfRenderer").mapNotNull { parseCarousel(it) }
        Page(shelves)
    }

    // ---------------------------------------------------------------- account (cookie login)

    suspend fun accountInfo(): AccountInfo? = withContext(Dispatchers.IO) {
        val j = tube.accountMenu(client).json()
        val header = j.findFirst("activeAccountHeaderRenderer") ?: return@withContext null
        AccountInfo(
            name = header["accountName"].text ?: return@withContext null,
            handle = header["channelHandle"].text,
            avatar = header["accountPhoto"].bestThumb(),
            email = header["email"].text,
        )
    }

    suspend fun likedSongs(): PlaylistPage = playlist("LM")

    suspend fun libraryPlaylists(): List<Playlist> = withContext(Dispatchers.IO) {
        val j = tube.browse(client, browseId = "FEmusic_liked_playlists", setLogin = true).json()
        j.findAll("musicTwoRowItemRenderer").mapNotNull { parseTwoRow(it) as? Playlist }
            .filter { it.id != "LM" && !it.id.startsWith("SE") }
    }

    suspend fun history(): List<Song> = withContext(Dispatchers.IO) {
        val j = tube.browse(client, browseId = "FEmusic_history", setLogin = true).json()
        j.findAll("musicResponsiveListItemRenderer").mapNotNull { parseResponsiveItem(it) as? Song }
    }

    suspend fun like(videoId: String, like: Boolean) = withContext(Dispatchers.IO) {
        runCatching { if (like) tube.likeVideo(client, videoId) else tube.unlikeVideo(client, videoId) }
    }

    // ================================================================ parsing

    internal fun parseSectionPage(j: JsonElement): Page {
        val sectionList = j.at("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer")
            ?: j.at("continuationContents", "sectionListContinuation")
            ?: j.at("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer")
            ?: j.findFirst("sectionListRenderer")
        val shelves = sectionList["contents"].arr.mapNotNull { parseSection(it) }.toMutableList()
        val chips = sectionList.at("header", "chipCloudRenderer", "chips").arr.mapNotNull { c ->
            val r = c["chipCloudChipRenderer"] ?: return@mapNotNull null
            val title = r["text"].text ?: return@mapNotNull null
            Chip(title, r.at("navigationEndpoint", "browseEndpoint", "params").str)
        }
        val continuation = sectionList.at("continuations", 0, "nextContinuationData", "continuation").str
        return Page(shelves, chips, continuation)
    }

    private fun parseSection(s: JsonElement): Shelf? {
        s["musicCarouselShelfRenderer"]?.let { return parseCarousel(it) }
        s["musicImmersiveCarouselShelfRenderer"]?.let { return parseCarousel(it) }
        s["musicShelfRenderer"]?.let { r ->
            val items = r["contents"].arr.mapNotNull { parseAnyItem(it) }
            if (items.isEmpty()) return null
            return Shelf(
                title = r["title"].text ?: "",
                items = items,
                style = ShelfStyle.List,
                moreBrowseId = r.at("bottomEndpoint", "browseEndpoint", "browseId").str,
                moreParams = r.at("bottomEndpoint", "browseEndpoint", "params").str,
            )
        }
        s["gridRenderer"]?.let { r ->
            val items = r["items"].arr.mapNotNull { parseAnyItem(it) }
            if (items.isEmpty()) return null
            val moods = items.all { it is Mood }
            return Shelf(
                title = r.at("header", "gridHeaderRenderer", "title").text ?: "",
                items = items,
                style = if (moods) ShelfStyle.Moods else ShelfStyle.Grid,
            )
        }
        s["musicPlaylistShelfRenderer"]?.let { r ->
            val items = r["contents"].arr.mapNotNull { parseAnyItem(it) }
            if (items.isNotEmpty()) return Shelf(title = "", items = items, style = ShelfStyle.List)
        }
        return null
    }

    internal fun parseCarousel(r: JsonElement): Shelf? {
        val header = r.at("header", "musicCarouselShelfBasicHeaderRenderer") ?: r.at("header", "musicImmersiveCarouselShelfBasicHeaderRenderer")
        val title = header["title"].text ?: return null
        val raw = r["contents"].arr
        val items = raw.mapNotNull { parseAnyItem(it) }
        if (items.isEmpty()) return null
        val listStyle = raw.firstOrNull()?.get("musicResponsiveListItemRenderer") != null
        val moods = items.all { it is Mood }
        val more = header.at("moreContentButton", "buttonRenderer", "navigationEndpoint", "browseEndpoint")
            ?: header.at("title", "runs", 0, "navigationEndpoint", "browseEndpoint")
        return Shelf(
            title = title,
            subtitle = header["strapline"].text,
            items = items,
            style = when {
                moods -> ShelfStyle.Moods
                listStyle -> ShelfStyle.QuickPicks
                else -> ShelfStyle.Carousel
            },
            moreBrowseId = more["browseId"].str,
            moreParams = more["params"].str,
        )
    }

    internal fun parseAnyItem(e: JsonElement): YtItem? {
        e["musicResponsiveListItemRenderer"]?.let { return parseResponsiveItem(it) }
        e["musicTwoRowItemRenderer"]?.let { return parseTwoRow(it) }
        e["musicNavigationButtonRenderer"]?.let { return parseNavButton(it) }
        e["playlistPanelVideoRenderer"]?.let { return parsePanelVideo(it) }
        return null
    }

    private fun parseNavButton(r: JsonElement): Mood? {
        val title = r["buttonText"].text ?: return null
        val ep = r.at("clickCommand", "browseEndpoint") ?: return null
        return Mood(title, ep["browseId"].str ?: return null, ep["params"].str, r.at("solid", "leftStripeColor").long)
    }

    private fun pageTypeOf(endpoint: JsonElement?): String? =
        endpoint.at("browseEndpoint", "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType").str

    private fun musicVideoTypeOf(endpoint: JsonElement?): String? =
        endpoint.at("watchEndpoint", "watchEndpointMusicSupportedConfigs", "watchEndpointMusicConfig", "musicVideoType").str

    private fun explicitOf(r: JsonElement?): Boolean =
        r["badges"].arr.any { it.at("musicInlineBadgeRenderer", "icon", "iconType").str == "MUSIC_EXPLICIT_BADGE" } ||
            r["subtitleBadges"].arr.any { it.at("musicInlineBadgeRenderer", "icon", "iconType").str == "MUSIC_EXPLICIT_BADGE" }

    private val durationRegex = Regex("^\\d{1,2}(:\\d{2}){1,2}$")
    private val yearRegex = Regex("^(19|20)\\d{2}$")
    private val typeWords = setOf(
        "Song", "Video", "Album", "Single", "EP", "Playlist", "Artist", "Episode", "Podcast", "Profile", "Station",
        "Lagu", "Video muzik", "Artis", "Senarai main",
    )

    /** Splits subtitle runs into artists / album / duration / year using endpoints, not positions. */
    private data class Byline(
        val artists: List<ArtistRef>,
        val album: AlbumRef?,
        val duration: Int?,
        val year: String?,
        val type: String?,
        val extra: String?,
    )

    private fun parseByline(runs: List<JsonElement>): Byline {
        val artists = mutableListOf<ArtistRef>()
        var album: AlbumRef? = null
        var duration: Int? = null
        var year: String? = null
        var type: String? = null
        var extra: String? = null
        val segments = mutableListOf<MutableList<JsonElement>>(mutableListOf())
        for (run in runs) {
            val t = run["text"].str ?: continue
            if (t == " • " || t == " · " || t.trim() == "•") segments += mutableListOf<JsonElement>() else segments.last() += run
        }
        segments.filter { it.isNotEmpty() }.forEachIndexed { idx, seg ->
            val joined = seg.joinToString("") { it["text"].str.orEmpty() }.trim()
            val firstEp = seg.firstNotNullOfOrNull { it["navigationEndpoint"] }
            val pt = pageTypeOf(firstEp)
            when {
                pt == "MUSIC_PAGE_TYPE_ARTIST" || pt == "MUSIC_PAGE_TYPE_USER_CHANNEL" || pt == "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" ->
                    seg.forEach { r ->
                        val name = r["text"].str?.trim().orEmpty()
                        val id = r.at("navigationEndpoint", "browseEndpoint", "browseId").str
                        if (name.isNotBlank() && name != "," && name != "&" && name != "and") artists += ArtistRef(name, id)
                    }
                pt == "MUSIC_PAGE_TYPE_ALBUM" -> album = AlbumRef(joined, firstEp.at("browseEndpoint", "browseId").str)
                durationRegex.matches(joined) -> duration = parseDuration(joined)
                yearRegex.matches(joined) -> year = joined
                idx == 0 && joined in typeWords -> type = joined
                joined.endsWith("views") || joined.endsWith("plays") || joined.contains("subscriber") ||
                    joined.contains("tontonan") || joined.contains("main") -> extra = joined
                firstEp == null && artists.isEmpty() && idx <= 1 && type != null -> {
                    // Artists without links ("Various Artists") right after the type word.
                    joined.split(", ", " & ").filter { it.isNotBlank() }.forEach { artists += ArtistRef(it) }
                }
                firstEp == null && artists.isEmpty() && idx == 0 -> {
                    joined.split(", ", " & ").filter { it.isNotBlank() }.forEach { artists += ArtistRef(it) }
                }
            }
        }
        return Byline(artists, album, duration, year, type, extra)
    }

    internal fun parseResponsiveItem(r: JsonElement): YtItem? {
        val cols = r["flexColumns"].arr.map { it.at("musicResponsiveListItemFlexColumnRenderer", "text") }
        val titleRun = cols.getOrNull(0).at("runs", 0)
        val title = cols.getOrNull(0).text ?: return null
        val thumb = r.at("thumbnail", "musicThumbnailRenderer", "thumbnail").bestThumb()
        val navEp = r["navigationEndpoint"] ?: titleRun["navigationEndpoint"]
        val pageType = pageTypeOf(navEp)
        val bylineRuns = cols.drop(1).flatMapIndexed { i, c ->
            val rr = c.runs
            if (i > 0 && rr.isNotEmpty()) listOf(kotlinx.serialization.json.JsonObject(mapOf("text" to kotlinx.serialization.json.JsonPrimitive(" • ")))) + rr else rr
        }
        val byline = parseByline(bylineRuns)
        val fixedDuration = r["fixedColumns"].arr.firstNotNullOfOrNull {
            it.at("musicResponsiveListItemFixedColumnRenderer", "text").text
        }?.let(::parseDuration)

        val videoId = r.at("playlistItemData", "videoId").str
            ?: navEp.at("watchEndpoint", "videoId").str
            ?: r.at("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer", "playNavigationEndpoint", "watchEndpoint", "videoId").str
        if (videoId != null && (pageType == null || pageType == "MUSIC_PAGE_TYPE_UNKNOWN")) {
            val mvType = musicVideoTypeOf(navEp)
                ?: musicVideoTypeOf(r.at("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer", "playNavigationEndpoint"))
            return Song(
                id = videoId,
                title = title,
                artists = byline.artists,
                album = byline.album,
                durationSec = byline.duration ?: fixedDuration,
                thumbnail = thumb,
                explicit = explicitOf(r),
                isVideo = mvType != null && mvType != "MUSIC_VIDEO_TYPE_ATV",
                year = byline.year,
                setVideoId = r.at("playlistItemData", "playlistSetVideoId").str,
                playsLabel = byline.extra,
            )
        }
        val browseId = navEp.at("browseEndpoint", "browseId").str ?: return null
        return when (pageType) {
            "MUSIC_PAGE_TYPE_ALBUM", "MUSIC_PAGE_TYPE_AUDIOBOOK" -> Album(
                browseId = browseId, title = title, artists = byline.artists, year = byline.year,
                thumbnail = thumb, explicit = explicitOf(r), kind = byline.type,
                playlistId = r.at("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer",
                    "playNavigationEndpoint", "watchPlaylistEndpoint", "playlistId").str,
            )
            "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL", "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" ->
                Artist(id = browseId, title = title, thumbnail = thumb, subtitle = cols.getOrNull(1).text)
            "MUSIC_PAGE_TYPE_PLAYLIST" -> Playlist(
                id = browseId.removePrefix("VL"), title = title,
                author = byline.artists.joinToString(", ") { it.name }.ifBlank { null }, thumbnail = thumb,
                countLabel = cols.getOrNull(1).text,
            )
            else -> null
        }
    }

    internal fun parseTwoRow(r: JsonElement): YtItem? {
        val title = r["title"].text ?: return null
        val thumb = r.at("thumbnailRenderer", "musicThumbnailRenderer", "thumbnail").bestThumb()
            ?: r.at("thumbnailRenderer", "croppedSquareThumbnailRenderer", "thumbnail").bestThumb()
        val navEp = r["navigationEndpoint"] ?: r.at("title", "runs", 0, "navigationEndpoint")
        val subtitleRuns = r["subtitle"].runs
        val byline = parseByline(subtitleRuns)
        navEp["watchEndpoint"]?.let { w ->
            val videoId = w["videoId"].str ?: return null
            val mv = musicVideoTypeOf(navEp)
            return Song(
                id = videoId, title = title, artists = byline.artists, album = byline.album, thumbnail = thumb,
                explicit = explicitOf(r), isVideo = mv != null && mv != "MUSIC_VIDEO_TYPE_ATV", playsLabel = byline.extra,
            )
        }
        val browseId = navEp.at("browseEndpoint", "browseId").str ?: return null
        val overlayPlaylist = r.at("thumbnailOverlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer",
            "playNavigationEndpoint", "watchPlaylistEndpoint", "playlistId").str
        return when (pageTypeOf(navEp)) {
            "MUSIC_PAGE_TYPE_ALBUM", "MUSIC_PAGE_TYPE_AUDIOBOOK" -> Album(
                browseId = browseId, title = title, artists = byline.artists, year = byline.year, thumbnail = thumb,
                playlistId = overlayPlaylist, explicit = explicitOf(r), kind = byline.type,
            )
            "MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL", "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" ->
                Artist(id = browseId, title = title, thumbnail = thumb, subtitle = r["subtitle"].text)
            "MUSIC_PAGE_TYPE_PLAYLIST" -> Playlist(
                id = browseId.removePrefix("VL"), title = title,
                author = r["subtitle"].text?.substringAfter(" • ", "")?.ifBlank { r["subtitle"].text },
                thumbnail = thumb, countLabel = r["subtitle"].text,
            )
            else -> if (browseId.startsWith("VL") || browseId.startsWith("RD") || browseId.startsWith("PL"))
                Playlist(id = browseId.removePrefix("VL"), title = title, thumbnail = thumb, author = r["subtitle"].text)
            else null
        }
    }

    private fun parsePanelVideo(r: JsonElement): Song? {
        val videoId = r["videoId"].str ?: return null
        val title = r["title"].text ?: return null
        val byline = parseByline(r["longBylineText"].runs.ifEmpty { r["shortBylineText"].runs })
        val mv = musicVideoTypeOf(r["navigationEndpoint"])
        return Song(
            id = videoId,
            title = title,
            artists = byline.artists.ifEmpty { listOfNotNull(r["shortBylineText"].text?.let { ArtistRef(it) }) },
            album = byline.album,
            durationSec = parseDuration(r["lengthText"].text),
            thumbnail = r["thumbnail"].bestThumb(),
            explicit = explicitOf(r),
            isVideo = mv != null && mv != "MUSIC_VIDEO_TYPE_ATV",
            year = byline.year,
        )
    }

    internal fun parseNext(j: JsonElement): NextResult {
        val tabs = j.at("contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer", "watchNextTabbedResultsRenderer", "tabs")
        val panel = tabs.at(0, "tabRenderer", "content", "musicQueueRenderer", "content", "playlistPanelRenderer")
            ?: j.at("continuationContents", "playlistPanelContinuation")
        val songs = panel["contents"].arr.mapNotNull { c ->
            c["playlistPanelVideoRenderer"]?.let { parsePanelVideo(it) }
                ?: c.at("playlistPanelVideoWrapperRenderer", "primaryRenderer", "playlistPanelVideoRenderer")?.let { parsePanelVideo(it) }
        }
        val cont = panel.at("continuations", 0, "nextRadioContinuationData", "continuation").str
            ?: panel.at("continuations", 0, "nextContinuationData", "continuation").str
        var lyrics: String? = null
        var related: String? = null
        tabs.arr.forEach { t ->
            val id = t.at("tabRenderer", "endpoint", "browseEndpoint", "browseId").str ?: return@forEach
            when {
                id.startsWith("MPLY") -> lyrics = id
                id.startsWith("MPTR") -> related = id
            }
        }
        return NextResult(songs, cont, lyrics, related, panel["playlistId"].str, panel["title"].text)
    }

    internal fun parseSearch(j: JsonElement, filter: SearchFilter): SearchResult {
        val sections = j.at("contents", "tabbedSearchResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents").arr
        var top: YtItem? = null
        val shelves = mutableListOf<Shelf>()
        var cont: String? = null
        val flat = mutableListOf<YtItem>()
        sections.forEach { s ->
            s["musicCardShelfRenderer"]?.let { card ->
                val t = card["title"].runs.firstOrNull()
                val ep = t["navigationEndpoint"]
                val thumb = card.at("thumbnail", "musicThumbnailRenderer", "thumbnail").bestThumb()
                val byline = parseByline(card["subtitle"].runs)
                top = when {
                    ep["watchEndpoint"] != null -> Song(
                        id = ep.at("watchEndpoint", "videoId").str ?: "", title = t["text"].str ?: "",
                        artists = byline.artists, album = byline.album, durationSec = byline.duration, thumbnail = thumb,
                        isVideo = musicVideoTypeOf(ep).let { it != null && it != "MUSIC_VIDEO_TYPE_ATV" },
                    ).takeIf { it.id.isNotBlank() }
                    pageTypeOf(ep) == "MUSIC_PAGE_TYPE_ARTIST" -> Artist(
                        ep.at("browseEndpoint", "browseId").str ?: "", t["text"].str ?: "", thumb, card["subtitle"].text,
                    )
                    pageTypeOf(ep) == "MUSIC_PAGE_TYPE_ALBUM" -> Album(
                        ep.at("browseEndpoint", "browseId").str ?: "", t["text"].str ?: "", byline.artists, byline.year, thumb,
                    )
                    else -> null
                }
                val extra = card["contents"].arr.mapNotNull { parseAnyItem(it) }
                if (extra.isNotEmpty()) shelves += Shelf(card["header"].findFirst("title").text ?: "", extra, style = ShelfStyle.List)
            }
            s["musicShelfRenderer"]?.let { r ->
                val items = r["contents"].arr.mapNotNull { parseAnyItem(it) }
                if (items.isNotEmpty()) {
                    shelves += Shelf(r["title"].text ?: filter.label, items, style = ShelfStyle.List)
                    flat += items
                }
                cont = r.at("continuations", 0, "nextContinuationData", "continuation").str ?: cont
            }
        }
        return SearchResult(top, shelves, flat, cont)
    }

    internal fun parseAlbum(browseId: String, j: JsonElement): AlbumPage {
        val header = j.findFirst("musicResponsiveHeaderRenderer") ?: j.at("header", "musicDetailHeaderRenderer")
        val title = header["title"].text ?: ""
        val subtitleRuns = header["subtitle"].runs
        val byline = parseByline(subtitleRuns)
        val artistRuns = header["straplineTextOne"].runs.ifEmpty { subtitleRuns }
        val artists = artistRuns.mapNotNull { r ->
            val id = r.at("navigationEndpoint", "browseEndpoint", "browseId").str
            val name = r["text"].str?.trim().orEmpty()
            if (id != null && name.isNotBlank()) ArtistRef(name, id) else null
        }.ifEmpty { header["straplineTextOne"].text?.let { listOf(ArtistRef(it)) } ?: byline.artists }
        val thumb = header.at("thumbnail", "musicThumbnailRenderer", "thumbnail").bestThumb()
            ?: header.at("thumbnail", "croppedSquareThumbnailRenderer", "thumbnail").bestThumb()
        val playlistId = j.at("microformat", "microformatDataRenderer", "urlCanonical").str?.substringAfter("list=", "")?.ifBlank { null }
            ?: header.findFirst("watchPlaylistEndpoint")?.get("playlistId").str
            ?: j.findFirst("watchPlaylistEndpoint")?.get("playlistId").str
        val album = Album(
            browseId = browseId, title = title, artists = artists, year = byline.year, thumbnail = thumb,
            playlistId = playlistId, kind = byline.type ?: subtitleRuns.firstOrNull()["text"].str,
        )
        val shelf = j.at("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer", "contents", 0, "musicShelfRenderer")
            ?: j.findFirst("musicShelfRenderer")
        val songs = shelf["contents"].arr.mapNotNull { c ->
            (c["musicResponsiveListItemRenderer"]?.let { parseResponsiveItem(it) } as? Song)?.let { s ->
                s.copy(
                    artists = s.artists.ifEmpty { artists },
                    album = AlbumRef(title, browseId),
                    thumbnail = s.thumbnail ?: thumb,
                )
            }
        }
        val more = j.findAll("musicCarouselShelfRenderer").mapNotNull { parseCarousel(it) }
        return AlbumPage(
            album = album,
            songs = songs,
            description = header.at("description", "musicDescriptionShelfRenderer", "description").text ?: header["description"].text,
            subtitle = header["subtitle"].text,
            totalDuration = header["secondSubtitle"].text,
            more = more,
        )
    }

    internal fun parseArtist(browseId: String, j: JsonElement): ArtistPage {
        val header = j.at("header", "musicImmersiveHeaderRenderer") ?: j.at("header", "musicVisualHeaderRenderer")
            ?: j.findFirst("musicImmersiveHeaderRenderer") ?: j.findFirst("musicVisualHeaderRenderer")
        val name = header["title"].text ?: ""
        val banner = header.at("thumbnail", "musicThumbnailRenderer", "thumbnail").bestThumb()
            ?: header.at("foregroundThumbnail", "musicThumbnailRenderer", "thumbnail").bestThumb()
        val sections = j.at("contents", "singleColumnBrowseResultsRenderer", "tabs", 0, "tabRenderer", "content", "sectionListRenderer", "contents").arr
        val shelves = mutableListOf<Shelf>()
        var description: String? = header["description"].text
        sections.forEach { s ->
            s["musicShelfRenderer"]?.let { r ->
                val items = r["contents"].arr.mapNotNull { parseAnyItem(it) }
                if (items.isNotEmpty()) shelves += Shelf(
                    title = r["title"].text ?: "Songs",
                    items = items,
                    style = ShelfStyle.List,
                    moreBrowseId = r.at("bottomEndpoint", "browseEndpoint", "browseId").str
                        ?: r.at("title", "runs", 0, "navigationEndpoint", "browseEndpoint", "browseId").str,
                    moreParams = r.at("bottomEndpoint", "browseEndpoint", "params").str,
                )
            }
            s["musicCarouselShelfRenderer"]?.let { r -> parseCarousel(r)?.let { shelves += it } }
            s["musicDescriptionShelfRenderer"]?.let { r -> description = description ?: r["description"].text }
        }
        val shuffle = header.at("playButton", "buttonRenderer", "navigationEndpoint", "watchEndpoint")
            ?: header.findFirst("watchPlaylistEndpoint")
        val radio = header.at("startRadioButton", "buttonRenderer", "navigationEndpoint", "watchEndpoint")
            ?: header.at("startRadioButton", "buttonRenderer", "navigationEndpoint", "watchPlaylistEndpoint")
        return ArtistPage(
            artist = Artist(browseId, name, banner),
            banner = banner,
            description = description,
            subscribers = header.at("subscriptionButton", "subscribeButtonRenderer", "subscriberCountText").text
                ?: header["monthlyListenerCount"].text,
            shuffleEndpoint = shuffle?.let { it["videoId"].str to it["playlistId"].str },
            radioEndpoint = radio?.let { it["videoId"].str to it["playlistId"].str },
            shelves = shelves,
            channelId = header.at("subscriptionButton", "subscribeButtonRenderer", "channelId").str,
        )
    }

    internal fun parsePlaylist(playlistId: String, j: JsonElement): PlaylistPage {
        val header = j.findFirst("musicResponsiveHeaderRenderer") ?: j.at("header", "musicDetailHeaderRenderer")
            ?: j.at("header", "musicEditablePlaylistDetailHeaderRenderer", "header", "musicDetailHeaderRenderer")
        val title = header["title"].text ?: if (playlistId == "LM") "Liked Music" else ""
        val thumb = header.at("thumbnail", "musicThumbnailRenderer", "thumbnail").bestThumb()
            ?: header.at("thumbnail", "croppedSquareThumbnailRenderer", "thumbnail").bestThumb()
        val shelf = j.at("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer", "contents", 0, "musicPlaylistShelfRenderer")
            ?: j.findFirst("musicPlaylistShelfRenderer") ?: j.findFirst("musicShelfRenderer")
        val raw = shelf["contents"].arr
        val songs = raw.mapNotNull { c -> c["musicResponsiveListItemRenderer"]?.let { parseResponsiveItem(it) as? Song } }
        val cont = raw.lastOrNull()?.at("continuationItemRenderer", "continuationEndpoint", "continuationCommand", "token").str
            ?: shelf.at("continuations", 0, "nextContinuationData", "continuation").str
        val author = header["straplineTextOne"].text ?: header["subtitle"].runs.getOrNull(2)?.get("text").str
        return PlaylistPage(
            playlist = Playlist(playlistId, title, author, thumb, header["secondSubtitle"].text),
            songs = songs,
            description = header.at("description", "musicDescriptionShelfRenderer", "description").text ?: header["description"].text,
            subtitle = header["subtitle"].text,
            continuation = cont,
        )
    }
}

class YtException(message: String, val code: Int = 0) : Exception(message)
