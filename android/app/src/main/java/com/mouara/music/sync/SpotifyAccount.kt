package com.mouara.music.sync

import com.mouara.music.core.Net
import com.mouara.music.core.Prefs
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Signed-in Spotify, the way Metrolist's "spotlib" (GPL-3.0) does it: the web player's sp_dc session cookie from a
 * WebView login is exchanged for a web-player access token (TOTP-signed) and a client token, then Spotify's own
 * GraphQL ("pathfinder") queries list the profile, liked songs and every playlist in the library.
 * These are unofficial endpoints: if Spotify changes them, update the constants from Metrolist.
 */
object SpotifyAccount {
    private const val UA = "Mozilla/5.0 (X11; Linux x86_64; rv:153.0) Gecko/20100101 Firefox/153.0"
    private const val APP_VERSION = "1.3.14.606.ga40084e7fa51"
    private const val WEB_CLIENT_ID = "d8a5ed958d274c2e8ee717e6a4b0971d"
    private const val PATHFINDER = "https://api-partner.spotify.com/pathfinder/v2/query"
    private const val LIBRARY_V3_HASH = "83c39c86ce0bd2f045ba068154ef1bf7a75483951fa1c7f1bf28a77b9540f38c"
    private const val PLAYLIST_CONTENTS_HASH = "9d10e82a075b6d371a5a8161fc8b1b802ca55971d52bb79d127a0251a432c57e"
    private const val LIBRARY_TRACKS_HASH = "087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240"
    private const val PROFILE_HASH = "08ffb4730af3746e04a8301396f20875dbbce10c75243803091a9274eacc8ac0"
    private const val PAGE = 50
    const val LIKED_URI = "spotify:collection:tracks"

    data class Profile(val name: String, val username: String?, val avatar: String?)
    data class PlaylistMeta(val uri: String, val name: String, val owner: String?, val image: String?, val count: Int = 0)
    data class Track(val title: String, val artists: List<String>, val ms: Long)

    val progress = MutableStateFlow("")
    val busy = MutableStateFlow(false)

    private val lock = Mutex()

    /** Tests only: use an anonymous web-player session (no sp_dc) to check the endpoints and hashes still work. */
    internal var anonymous = false

    /** Tests only: reads the first tracks of a public playlist through the same code path as an import. */
    internal suspend fun probePlaylist(uri: String): Int { anonymous = true; reset(); return try { tracks(uri).size } finally { anonymous = false; reset() } }
    private var accessToken: String? = null
    private var accessExpires = 0L
    private var clientToken: String? = null
    private var clientFetched = 0L

    val signedIn: Boolean get() = Prefs.spotifyCookie.value.isNotBlank()

    class SessionExpired(msg: String) : Exception(msg)

    // ---------------------------------------------------------------- session

    /** Called by the login screen with the sp_dc cookie value. Returns the profile on success. */
    suspend fun signIn(spDc: String): Result<Profile> = withContext(Dispatchers.IO) {
        runCatching {
            Prefs.spotifyCookie.value = spDc
            reset()
            val p = profile()
            Prefs.spotifyName.value = p.name
            Prefs.spotifyAvatar.value = p.avatar.orEmpty()
            p
        }.onFailure { Prefs.spotifyCookie.value = "" }
    }

    fun signOut() {
        Prefs.spotifyCookie.value = ""; Prefs.spotifyName.value = ""; Prefs.spotifyAvatar.value = ""
        reset()
        runCatching {
            android.webkit.CookieManager.getInstance().apply {
                setCookie("https://open.spotify.com/", "sp_dc=; Max-Age=0; Path=/; Domain=.spotify.com; Secure")
                flush()
            }
        }
    }

    private fun reset() { accessToken = null; accessExpires = 0; clientToken = null; clientFetched = 0 }

    private fun get(url: String, headers: Map<String, String>): Pair<Int, String> {
        val req = Request.Builder().url(url).header("User-Agent", UA).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        return Net.okHttp.newCall(req).execute().use { it.code to it.body.string() }
    }

    /** Sends the body as raw bytes so OkHttp does not append "; charset=utf-8": clienttoken answers HTTP 400 to that. */
    private fun post(url: String, body: String, headers: Map<String, String>, contentType: String = "application/json;charset=UTF-8"): Pair<Int, String> {
        val req = Request.Builder().url(url).header("User-Agent", UA).header("Accept-Language", "en").apply { headers.forEach { (k, v) -> header(k, v) } }
            .post(body.toByteArray(Charsets.UTF_8).toRequestBody(contentType.toMediaType())).build()
        return Net.okHttp.newCall(req).execute().use { it.code to it.body.string() }
    }

    private suspend fun ensureAuth() = lock.withLock {
        val now = System.currentTimeMillis()
        if (accessToken == null || now > accessExpires - 60_000) {
            val code = Totp.code()
            val (status, text) = get(
                "https://open.spotify.com/api/token?reason=init&productType=web-player&totp=$code&totpServer=$code&totpVer=${Totp.VERSION}",
                buildMap {
                    put("Accept", "*/*"); put("Referer", "https://open.spotify.com/")
                    if (!anonymous) put("Cookie", "sp_dc=${Prefs.spotifyCookie.value}")
                },
            )
            if (status == 401 || status == 403) throw SessionExpired(tr("Sesi Spotify tamat. Log masuk semula.", "Your Spotify session expired. Sign in again."))
            if (status >= 400) error("Spotify token: HTTP $status")
            val j = Net.json.parseToJsonElement(text) as JsonObject
            if (!anonymous && j["isAnonymous"]?.jsonPrimitive?.content == "true") throw SessionExpired(tr("Spotify tidak mengenali sesi ini. Log masuk semula.", "Spotify didn't recognise this session. Sign in again."))
            accessToken = j["accessToken"]?.jsonPrimitive?.content ?: error("Spotify gave no access token")
            accessExpires = j["accessTokenExpirationTimestampMs"]?.jsonPrimitive?.content?.toLongOrNull() ?: (now + 30 * 60_000)
        }
        if (clientToken == null || now - clientFetched > 30 * 60_000) {
            val payload = buildJsonObject {
                put("client_data", buildJsonObject {
                    put("client_version", APP_VERSION)
                    put("client_id", WEB_CLIENT_ID)
                    put("js_sdk_data", buildJsonObject {
                        put("device_brand", "unknown"); put("device_model", "unknown"); put("os", "android")
                        put("os_version", "unknown"); put("device_id", UUID.randomUUID().toString()); put("device_type", "computer")
                    })
                })
            }.toString()
            val (status, text) = post(
                "https://clienttoken.spotify.com/v1/clienttoken", payload,
                mapOf("Accept" to "application/json", "Origin" to "https://open.spotify.com", "Referer" to "https://open.spotify.com/"),
                contentType = "application/json",
            )
            if (status >= 400) error("Spotify client token: HTTP $status")
            clientToken = ((Net.json.parseToJsonElement(text) as JsonObject)["granted_token"] as? JsonObject)?.get("token")?.jsonPrimitive?.content
                ?: error("Spotify gave no client token")
            clientFetched = now
        }
    }

    private suspend fun query(operation: String, hash: String, variables: JsonObject): JsonObject {
        val body = buildJsonObject {
            put("variables", variables)
            put("operationName", operation)
            put("extensions", buildJsonObject { put("persistedQuery", buildJsonObject { put("version", 1); put("sha256Hash", hash) }) })
        }.toString()
        var tries = 0
        while (true) {
            ensureAuth()
            val (status, text) = post(
                PATHFINDER, body,
                mapOf(
                    "Accept" to "application/json", "Origin" to "https://open.spotify.com", "Referer" to "https://open.spotify.com/",
                    "app-platform" to "WebPlayer", "spotify-app-version" to APP_VERSION,
                    "Authorization" to "Bearer $accessToken", "client-token" to clientToken.orEmpty(),
                ),
            )
            when {
                status == 429 && tries++ < 2 -> delay(2000)
                status == 401 && tries++ < 1 -> reset()
                status == 401 -> throw SessionExpired(tr("Sesi Spotify tamat. Log masuk semula.", "Your Spotify session expired. Sign in again."))
                status >= 400 -> error("Spotify $operation: HTTP $status")
                else -> {
                    val j = Net.json.parseToJsonElement(text) as JsonObject
                    if (j["errors"] != null) error("Spotify $operation: GraphQL error")
                    return j
                }
            }
        }
    }

    // ---------------------------------------------------------------- reading the library

    suspend fun profile(): Profile = withContext(Dispatchers.IO) {
        val p = query("profileAttributes", PROFILE_HASH, buildJsonObject {}).o("data").o("me").o("profile")
        Profile(p.s("name") ?: p.s("username") ?: "Spotify", p.s("username"), p.s("avatar"))
    }

    /** Liked Songs first (if any), then every playlist, folders flattened. */
    suspend fun playlists(): List<PlaylistMeta> = withContext(Dispatchers.IO) {
        val out = ArrayList<PlaylistMeta>()
        var liked: PlaylistMeta? = null
        val seen = HashSet<String>()
        suspend fun collect(folder: String?) {
            var offset = 0
            while (true) {
                val lib = query("libraryV3", LIBRARY_V3_HASH, libraryVars(folder, offset)).o("data").o("me").o("libraryV3")
                for (entry in lib.a("items")) {
                    val w = (entry as? JsonObject).o("item")
                    val d = w.o("data")
                    val uri = d.s("uri") ?: w.s("_uri") ?: continue
                    val name = d.s("name") ?: uri
                    when (w.s("__typename")) {
                        "LibraryFolderResponseWrapper" -> if (seen.add(uri)) collect(uri)
                        "PlaylistResponseWrapper" -> out += PlaylistMeta(
                            uri, name, d.o("ownerV2").o("data").s("name"),
                            d.o("images").a("items").firstOrNull().let { it as? JsonObject }.a("sources").firstOrNull().let { it as? JsonObject }.s("url"),
                        )
                        "LibraryPseudoPlaylistResponseWrapper" -> if (uri == LIKED_URI) liked = PlaylistMeta(uri, tr("Lagu Disukai", "Liked Songs"), null, null, d.s("count")?.toIntOrNull() ?: 0)
                    }
                }
                val total = lib.s("totalCount")?.toIntOrNull() ?: 0
                offset += PAGE
                if (total <= 0 || offset >= total) break
            }
        }
        collect(null)
        listOfNotNull(liked) + out
    }

    suspend fun tracks(uri: String, onProgress: (Int, Int) -> Unit = { _, _ -> }): List<Track> = withContext(Dispatchers.IO) {
        val out = ArrayList<Track>()
        var offset = 0
        while (true) {
            val (items, total) = if (uri == LIKED_URI) {
                val t = query("fetchLibraryTracks", LIBRARY_TRACKS_HASH, buildJsonObject { put("offset", offset); put("limit", PAGE) })
                    .o("data").o("me").o("library").o("tracks")
                t.a("items") to (t.s("totalCount")?.toIntOrNull() ?: 0)
            } else {
                val c = query("fetchPlaylistContents", PLAYLIST_CONTENTS_HASH, buildJsonObject {
                    put("uri", uri); put("offset", offset); put("limit", PAGE); put("includeEpisodeContentRatingsV2", true)
                }).o("data").o("playlistV2").o("content")
                c.a("items") to (c.s("totalCount")?.toIntOrNull() ?: 0)
            }
            items.forEach { e -> parseTrack(e as? JsonObject)?.let(out::add) }
            onProgress(out.size, total)
            offset += PAGE
            if (items.isEmpty() || total <= 0 || offset >= total) break
        }
        out
    }

    private fun parseTrack(entry: JsonObject?): Track? {
        val w = entry.o("itemV2") ?: entry.o("track") ?: entry
        val n = w.o("data") ?: w
        val name = n.s("name") ?: return null
        if (n.s("__typename").let { it != null && it != "Track" }) return null
        val dur = n?.get("duration")?.let { (it as? JsonObject).s("totalMilliseconds") } ?: n.o("trackDuration").s("totalMilliseconds")
        val artists = n.o("artists").a("items").mapNotNull { (it as? JsonObject).o("profile").s("name") }
        return Track(name, artists, dur?.toLongOrNull() ?: 0)
    }

    private fun libraryVars(folder: String?, offset: Int) = buildJsonObject {
        put("filters", buildJsonArray {})
        put("order", JsonNull)
        put("textFilter", "")
        put("features", buildJsonArray { listOf("LIKED_SONGS", "YOUR_EPISODES_V2", "PRERELEASES", "PRERELEASES_V2", "CLIPS", "EVENTS").forEach(::add) })
        put("limit", PAGE)
        put("offset", offset)
        put("flatten", false)
        put("expandedFolders", buildJsonArray {})
        put("folderUri", folder?.let(::JsonPrimitive) ?: JsonNull)
        put("includeFoldersWhenFlattening", true)
    }

    // ---------------------------------------------------------------- import into Mouara

    /**
     * Imports one Spotify playlist (or Liked Songs) as a Mouara playlist, every track matched on YouTube Music.
     * Liked Songs are also added to Mouara's likes when [alsoLike] is set.
     */
    suspend fun import(p: PlaylistMeta, alsoLike: Boolean = false): Result<Int> = withContext(Dispatchers.IO) {
        busy.value = true
        runCatching {
            progress.value = tr("Membaca \"${p.name}\" dari Spotify…", "Reading \"${p.name}\" from Spotify…")
            val list = tracks(p.uri) { n, t -> progress.value = tr("Membaca dari Spotify: $n/$t", "Reading from Spotify: $n/$t") }
            if (list.isEmpty()) error(tr("Senarai kosong", "The list is empty"))
            var done = 0
            val gate = Semaphore(4)
            val songs = coroutineScope {
                list.map { t ->
                    async {
                        gate.withPermit {
                            val s = matchOnYouTube(t.title, t.artists.joinToString(", "), t.ms)
                            done++
                            progress.value = tr("Padan di YouTube Music: $done/${list.size}", "Matching on YouTube Music: $done/${list.size}")
                            s
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            Library.upsertImported(p.name, songs, "spotify", p.uri)
            if (alsoLike) Library.mergeLiked(songs)
            progress.value = tr("Siap · \"${p.name}\": ${songs.size}/${list.size} lagu", "Done · \"${p.name}\": ${songs.size}/${list.size} songs")
            songs.size
        }.also { busy.value = false }.onFailure {
            progress.value = tr("Gagal: ${it.message}", "Failed: ${it.message}")
            if (it is SessionExpired) signOut()
        }
    }

    // ---------------------------------------------------------------- JSON helpers

    private fun JsonObject?.o(k: String): JsonObject? = this?.get(k) as? JsonObject
    private fun JsonObject?.a(k: String): List<JsonElement> = (this?.get(k) as? JsonArray) ?: emptyList()
    private fun JsonObject?.s(k: String): String? = (this?.get(k) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

    /** The web player's TOTP (same secret and version as Metrolist's spotlib). */
    internal object Totp {
        private const val SECRET = ",7/*F(\"rLJ2oxaKL^f+E1xvP@N"
        const val VERSION = 61

        fun code(now: Long = System.currentTimeMillis()): String {
            val key = SECRET.mapIndexed { i, ch -> ch.code xor (i % 33 + 9) }.joinToString("").toByteArray(Charsets.UTF_8)
            val counter = now / 1000 / 30
            val mac = Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key, "HmacSHA1")) }
            val data = ByteArray(8) { i -> ((counter shr (8 * (7 - i))) and 0xFF).toByte() }
            val d = mac.doFinal(data)
            val off = d.last().toInt() and 0x0F
            val bin = ((d[off].toInt() and 0x7F) shl 24) or ((d[off + 1].toInt() and 0xFF) shl 16) or
                ((d[off + 2].toInt() and 0xFF) shl 8) or (d[off + 3].toInt() and 0xFF)
            return (bin % 1_000_000).toString().padStart(6, '0')
        }
    }
}
