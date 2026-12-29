package com.mouara.music.account

import com.mouara.music.data.LibraryData
import com.mouara.music.data.LocalPlaylist
import com.mouara.music.data.PlayEvent
import com.mouara.music.geng.Cloud
import com.mouara.music.geng.CloudError
import com.mouara.music.geng.MemoryServer
import com.mouara.music.geng.song
import com.mouara.music.yt.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.Base64

/** The accounts' database in memory, with the one rule that matters here: only the next number is taken. */
class MemoryStore(val server: MemoryServer = MemoryServer()) : Store {
    var online = true
    var reads = 0; var writes = 0
    /** Written, but the answer gets lost on the way back. */
    var loseAnswer = false
    /** Runs right before a write reaches the server. */
    var before: (suspend () -> Unit)? = null

    private fun up() { if (!online) throw CloudError(CloudError.Kind.Offline) }
    override suspend fun get(path: String): JsonElement? { up(); reads++; return server.at(server.root.value, path) }
    override suspend fun put(values: Map<String, JsonElement?>) {
        up(); before?.let { before = null; it() }
        // Looked at and written in one go, as the real one does: phones come from several threads.
        synchronized(server) {
        values.forEach { (p, v) -> if (p.startsWith("saves/") && v != null) { val next = ((v as JsonObject)["rev"] as JsonPrimitive).content.toLong(); val now = (server.at(server.root.value, "$p/rev") as? JsonPrimitive)?.content?.toLong() ?: 0; if (next != now + 1) throw CloudError(CloudError.Kind.Denied) } }
        writes++; server.write(values)
        }
        if (loseAnswer) { loseAnswer = false; throw CloudError(CloudError.Kind.Offline) }
    }
}

class MemoryShelf(var now: Saved = Saved()) : Shelf {
    var backups = 0
    override fun read() = now
    override suspend fun write(change: (Saved) -> Saved) { now = change(now) }
    override suspend fun backUp() { backups++ }
    fun edit(f: (LibraryData) -> LibraryData) { now = now.copy(library = f(now.library)) }

    val liked get() = now.library.liked.map { it.id }
    val lists get() = now.library.playlists.map { it.name }
    fun like(vararg id: String) = edit { d -> d.copy(liked = id.map { song(it) } + d.liked, likedAt = d.likedAt + id.map { it to 5L }) }
    fun unlike(id: String) = edit { d -> d.copy(liked = d.liked.filterNot { it.id == id }, likedAt = d.likedAt - id) }
    fun list(id: String, name: String, vararg songs: String) = edit { d -> d.copy(playlists = listOf(LocalPlaylist(id, name, songs.map { song(it) }, createdAt = 1, updatedAt = 1)) + d.playlists) }
    fun listen(id: String, at: Long, ms: Long = 60_000) = edit { d -> d.copy(history = listOf(PlayEvent(song(id), at, ms)) + d.history, stats = d.stats.copy(totalMs = d.stats.totalMs + ms, plays = d.stats.plays + 1, firstAt = if (d.stats.firstAt == 0L) at else d.stats.firstAt)) }
}

/** Somebody made up. Addresses and passwords are only compared. */
class MemoryIdentity : Identity {
    private val known = HashMap<String, Pair<String, String>>()
    override val uid = MutableStateFlow<String?>(null)
    override val mail = MutableStateFlow("")
    override var hasSecret = true
    var confirmed = false; var letters = 0
    private fun come(m: String) { mail.value = m; uid.value = known.getValue(m).first }
    override suspend fun signUp(mail: String, secret: String) { if (mail in known) throw CloudError(CloudError.Kind.Taken); known[mail] = "user${known.size + 1}" to secret; come(mail) }
    override suspend fun signIn(mail: String, secret: String) { if (known[mail]?.second != secret) throw CloudError(CloudError.Kind.WrongLogin); come(mail) }
    override suspend fun google(idToken: String) { known.getOrPut(idToken) { "user${known.size + 1}" to "" }; hasSecret = false; come(idToken) }
    override suspend fun forgot(mail: String) { letters++ }
    override suspend fun confirm(secret: String) { if (known[mail.value]?.second != secret) throw CloudError(CloudError.Kind.WrongLogin); confirmed = true }
    override suspend fun confirmGoogle(idToken: String) { confirmed = true }
    override suspend fun changeSecret(new: String) { known[mail.value] = known.getValue(mail.value).first to new }
    override suspend fun delete() { if (!confirmed) throw CloudError(CloudError.Kind.Stale); known.remove(mail.value); signOut() }
    override fun signOut() { uid.value = null; mail.value = "" }
    override suspend fun token(fresh: Boolean) = uid.value
}

/** What the database emulator takes for a signed-in user. The real one would laugh at it: there is no signature. */
fun emulatorToken(ns: String, u: String): String {
    val t = System.currentTimeMillis() / 1000
    val who = JsonObject(mapOf(
        "sub" to JsonPrimitive(u), "user_id" to JsonPrimitive(u), "iat" to JsonPrimitive(t), "exp" to JsonPrimitive(t + 3600), "auth_time" to JsonPrimitive(t), "aud" to JsonPrimitive(ns),
        "iss" to JsonPrimitive("https://securetoken.google.com/$ns"), "firebase" to JsonObject(mapOf("sign_in_provider" to JsonPrimitive("password"))),
    ))
    return listOf(JsonObject(mapOf("alg" to JsonPrimitive("none"), "typ" to JsonPrimitive("JWT"))), who).joinToString(".") { Base64.getUrlEncoder().withoutPadding().encodeToString(it.toString().toByteArray()) } + "."
}

/** Songs as they really are: ids and covers that do not zip well. */
fun realSong(i: Int, r: java.util.Random): Song {
    val abc = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    fun code(n: Int) = String(CharArray(n) { abc[r.nextInt(64)] })
    val words = listOf("Langit", "Hujan", "Rindu", "Malam", "Cinta", "Senja", "Hati", "Bulan", "Pergi", "Kembali", "Sampai", "Akhir", "Jalan", "Pulang")
    val artist = r.nextInt(300); val album = r.nextInt(900)
    fun fixed(n: Int, seed: Int): String { val q = java.util.Random(seed * 7919L); return String(CharArray(n) { abc[q.nextInt(64)] }) } // one artist, one id
    return Song(code(11), List(3) { words[r.nextInt(words.size)] }.joinToString(" ") + " $i", listOf(com.mouara.music.yt.ArtistRef("Artis $artist", "UC${fixed(22, artist)}")), com.mouara.music.yt.AlbumRef("Album $album", "MPREb_${fixed(11, 1000 + album)}"), 150 + r.nextInt(200), "https://lh3.googleusercontent.com/${code(64)}=w120-h120-l90-rj")
}
