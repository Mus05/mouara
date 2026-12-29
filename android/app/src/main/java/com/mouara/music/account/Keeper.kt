package com.mouara.music.account

import com.mouara.music.core.Net
import com.mouara.music.geng.Cloud
import com.mouara.music.geng.CloudError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/** The library and settings of this phone. Tests have several phones, the app has one ([PhoneShelf]). */
interface Shelf {
    fun read(): Saved
    /** Replaces what is there by what [change] makes of it, without losing what is added at this very moment. */
    suspend fun write(change: (Saved) -> Saved)
    /** Called before anything of this phone is replaced on the user's word. */
    suspend fun backUp() {}
}

/** What stands in an account, without the library itself. */
data class Head(val rev: Long, val at: Long, val phone: String, val songs: Int, val lists: Int)

/**
 * Keeps one phone and one account the same. The account counts how often it was written ([Head.rev]), and the database's rules
 * only take the next number: whoever comes second is refused, reads what is new, and tries again. So two phones never write
 * over each other, without any server of our own.
 */
class Keeper(private val store: Store, private val folder: File, private val shelf: Shelf, private val phone: String, private val app: Int) {
    enum class Choice { Both, Account, Phone }

    sealed interface Outcome {
        /** Both are the same now. [at]: when the account was last written, by whichever phone. */
        data class Done(val at: Long, val size: Int) : Outcome
        /** First time here, and both have something: the user decides. */
        data class Ask(val head: Head) : Outcome
    }

    /** What phone and account agreed on last. */
    private class Base(val rev: Long, val at: Long, val saved: Saved, val text: String)
    @Serializable private data class File_(val rev: Long = 0, val at: Long = 0, val data: String = "", /** On its way, answer not known. */ val sent: String = "")

    private val lock = Mutex()
    private var known: Pair<String, Base?>? = null

    private fun file(uid: String) = File(folder, "agreed-${uid.filter { it.isLetterOrDigit() }}.json")
    private fun at(uid: String) = "saves/$uid/now"

    private fun load(uid: String): File_ = runCatching { Net.json.decodeFromString(File_.serializer(), file(uid).readText()) }.getOrDefault(File_())
    private fun base(uid: String): Base? {
        known?.let { if (it.first == uid) return it.second }
        val f = load(uid)
        val b = if (f.data.isEmpty()) null else runCatching { Base(f.rev, f.at, Pack.read(f.data), f.data) }.getOrNull()
        known = uid to b; return b
    }
    private fun keep(uid: String, b: Base, sent: String = "") { known = uid to b; write(uid, File_(b.rev, b.at, b.text, sent)) }
    private fun write(uid: String, f: File_) {
        folder.mkdirs(); val to = file(uid); val tmp = File(folder, to.name + ".tmp")
        tmp.writeText(Net.json.encodeToString(File_.serializer(), f)); if (!tmp.renameTo(to)) { to.delete(); tmp.renameTo(to) }
    }

    fun forget(uid: String) { known = null; file(uid).delete() }
    /** Whether this phone has ever agreed with that account. */
    fun met(uid: String) = base(uid) != null

    /**
     * Fetches what is new, sends what is new. With [look] off the account is not even asked when nothing changed here.
     * [choice]: the answer to an earlier [Outcome.Ask].
     */
    suspend fun sync(uid: String, look: Boolean = true, choice: Choice? = null): Outcome = lock.withLock { withContext(Dispatchers.Default) {
        var b = base(uid)
        if (!look && b != null && Pack.fit(shelf.read()).first == b.saved) return@withContext Outcome.Done(b.at, b.text.length)
        repeat(6) {
            val rev = store.get("${at(uid)}/rev").number()
            if (rev != (b?.rev ?: 0L)) {
                val node = store.get(at(uid)) as? JsonObject
                val text = (node?.get("data") as? JsonPrimitive)?.content
                if (node == null || text == null) { b = null; known = uid to null } // emptied elsewhere: this phone fills it again
                else {
                    val got = Base(node["rev"].number(), node["at"].number(), Pack.read(text), text)
                    when {
                        // Our own last message arrived after all, only the answer was lost. Merging would count it twice.
                        text == load(uid).sent -> {}
                        b != null || choice == Choice.Both -> { val was = b?.saved; shelf.write { Merge.merge(was, it, got.saved) } }
                        choice == Choice.Phone -> {}
                        choice == Choice.Account -> { shelf.backUp(); shelf.write { got.saved } }
                        got.saved.bare || shelf.read().bare -> shelf.write { Merge.merge(null, it, got.saved) }
                        else -> return@withContext Outcome.Ask(Head(got.rev, got.at, (node["phone"] as? JsonPrimitive)?.content.orEmpty(), got.saved.library.liked.size, got.saved.library.playlists.size))
                    }
                    b = got; keep(uid, got)
                }
            }
            val (mine, text) = Pack.fit(shelf.read())
            val old = b
            if (old != null && mine == old.saved) return@withContext Outcome.Done(old.at, old.text.length)
            val next = (old?.rev ?: 0L) + 1
            write(uid, File_(old?.rev ?: 0, old?.at ?: 0, old?.text.orEmpty(), text))
            try {
                store.put(mapOf(at(uid) to JsonObject(mapOf("rev" to JsonPrimitive(next), "at" to Cloud.NOW, "phone" to JsonPrimitive(phone.take(40)), "app" to JsonPrimitive(app), "data" to JsonPrimitive(text)))))
            } catch (e: CloudError) {
                // Refused because another phone was quicker? Then there is something new to read. Otherwise it is a real no.
                if (e.kind == CloudError.Kind.Denied && store.get("${at(uid)}/rev").number() != (old?.rev ?: 0L)) return@repeat
                throw e
            }
            val new = Base(next, System.currentTimeMillis(), mine, text); keep(uid, new)
            return@withContext Outcome.Done(new.at, text.length)
        }
        throw CloudError(CloudError.Kind.Other)
    } }

    private fun JsonElement?.number(): Long = (this as? JsonPrimitive)?.content?.toDoubleOrNull()?.toLong() ?: 0L
}
