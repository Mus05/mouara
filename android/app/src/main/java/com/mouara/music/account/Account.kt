package com.mouara.music.account

import android.content.Context
import com.mouara.music.App
import com.mouara.music.BuildConfig
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.geng.CloudError
import com.mouara.music.geng.FireCloud
import com.mouara.music.geng.Geng
import com.mouara.music.geng.GengPrefs
import com.mouara.music.geng.Jams
import com.mouara.music.geng.Line
import com.mouara.music.geng.Person
import com.mouara.music.geng.read
import com.mouara.music.geng.tree
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/**
 * The Mouara account: who somebody is, on every phone they use. It brings their library along ([Saver]) and lets them into
 * gangs ([Geng]). Nobody needs one: without it Mouara works as it always did.
 */
object Account {
    enum class State { NoProject, SignedOut, In }

    private val _state = MutableStateFlow(State.NoProject)
    val state: StateFlow<State> get() = _state
    var identity: Identity? = null
        private set
    private var store: Store? = null
    private var scope: CoroutineScope = App.scope

    val mail: String get() = identity?.mail?.value.orEmpty()

    fun start(ctx: Context) {
        // Tests on the PC start the whole app too; they must never reach the real accounts.
        if (android.os.Build.FINGERPRINT == "robolectric") return
        val app = FireCloud.app(ctx) ?: return
        val id = FireIdentity(app)
        Geng.start(ctx, FireCloud.open(app))
        use(id, RestStore(BuildConfig.FIRE_DB) { id.token(it) }, File(ctx.filesDir, "account"), App.scope)
    }

    internal fun use(id: Identity, st: Store, folder: File, scope: CoroutineScope) {
        identity = id; store = st; this.scope = scope
        _state.value = if (id.uid.value != null) State.In else State.SignedOut
        Saver.onSentAway = { signOut(false); com.mouara.music.ui.components.Overlay.toast(com.mouara.music.core.tr("Telefon ini dilog keluar dari telefon lain", "This phone was signed out from another phone"), com.mouara.music.R.drawable.ic_log_out) }
        Saver.onElsewhere = { p -> com.mouara.music.ui.account.offerContinue(p) }
        Saver.start(st, id.uid, folder, scope)
        scope.launch { id.uid.collect { _state.value = if (it != null) State.In else State.SignedOut } }
    }

    private fun id() = identity ?: throw CloudError(CloudError.Kind.Setup)

    // ---------------------------------------------------------------- coming in

    suspend fun signUp(name: String, tone: Int, mail: String, secret: String) {
        check(mail); if (secret.length < SHORTEST) throw CloudError(CloudError.Kind.Weak)
        id().signUp(mail.trim(), secret)
        introduce(Person(name.trim().take(24), tone = tone))
        entered()
    }

    suspend fun signIn(mail: String, secret: String) { check(mail); id().signIn(mail.trim(), secret); known(); entered() }
    suspend fun google(idToken: String) { id().google(idToken); known(); entered() }
    suspend fun forgot(mail: String) { check(mail); id().forgot(mail.trim()) }

    private fun check(mail: String) { if (!MAIL.matches(mail.trim())) throw CloudError(CloudError.Kind.BadMail) }

    /** Who this is, as they told on another phone. A failure here is no reason to turn them away. */
    private suspend fun known() {
        val u = id().uid.value ?: return
        try { store?.get(at(u)).read<Person>()?.let { GengPrefs.keep(it) } } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    /** Are there gangs? The line stays closed for people without one, so this has to be asked once. */
    private fun entered() {
        val c = Geng.client ?: return
        scope.launch { runCatching { Line.hold { withTimeoutOrNull(10_000) { c.gangs.first { it != null } } } } }
    }

    // ---------------------------------------------------------------- who I am

    /** A new name, picture or line: here, in the account, and in every gang. */
    suspend fun introduce(p: Person) {
        GengPrefs.keep(p)
        val u = id().uid.value ?: return
        store?.put(mapOf(at(u) to p.tree()))
        val c = Geng.client
        if (c != null && GengPrefs.member.value) Line.hold { c.gangs.first { it != null }; c.introduce(p) }
    }

    // ---------------------------------------------------------------- going

    /** [clear]: the songs and playlists go from this phone too (they stay in the account). */
    suspend fun signOut(clear: Boolean) {
        Jams.leave()
        Saver.stop()
        id().uid.value?.let { u -> if (clear) Saver.forget(u); try { withTimeoutOrNull(4000) { Saver.phones?.leave(u) } } catch (e: CancellationException) { throw e } catch (_: Exception) {} }
        id().signOut(); GengPrefs.forget(); Saver.clean()
        if (clear) Library.adopt { d -> LibraryData(local = d.local, downloads = d.downloads) }
    }

    /**
     * Removes the account and everything kept under it. What was said in gangs stays there without a name. The library on this
     * phone stays. [Identity.confirm] has to come right before. Every step can be done again if one fails.
     */
    suspend fun delete() {
        val u = id().uid.value ?: return
        Jams.leave()
        Geng.client?.let { c -> Line.hold { c.vanish() } }
        Saver.stop()
        // Never a reason to keep somebody from leaving: where the database does not know these places, there is nothing in them.
        try { store?.put(Saver.phones?.gone(u).orEmpty() + Saver.copies?.gone(u).orEmpty()) } catch (e: CloudError) { if (e.kind != CloudError.Kind.Denied) throw e }
        store?.put(mapOf(at(u) to null, "saves/$u/now" to null, "quota/$u" to null))
        id().delete()
        Saver.forget(u); GengPrefs.forget(); Saver.clean()
    }

    private fun at(u: String) = "users/$u"
    private val MAIL = Regex("[^@\\s]+@[^@\\s]+\\.[^@\\s.]{2,}")
    const val SHORTEST = 8
}
