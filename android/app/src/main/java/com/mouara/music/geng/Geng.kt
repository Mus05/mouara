package com.mouara.music.geng

import android.content.Context
import com.mouara.music.App
import com.mouara.music.core.Pref
import com.mouara.music.core.bool
import com.mouara.music.core.int
import com.mouara.music.core.str
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** What this phone keeps about the person and the gangs. Not part of a backup or a QR transfer: it belongs to the account. */
object GengPrefs {
    val name = str("geng_name", "")
    val photo = str("geng_photo", "")
    val tone = int("geng_tone", 0)
    val bio = str("geng_bio", "")
    /** The gang last looked at. */
    val here = str("geng_here", "")
    val door = str("geng_door", Door.OPEN)
    /** Guests may also choose and skip, not only add songs. */
    val free = bool("geng_free", true)
    /** Off: nobody sees what is playing here. */
    val shows = bool("geng_shows", true)

    val sharesLists = bool("geng_lists", true)
    /** Playlists the gang does not see (ids, separated by commas). */
    val hidden = str("geng_hidden", "")
    val tasteAt = com.mouara.music.core.long("geng_taste_at", 0L)
    val rings = bool("geng_rings", true)
    val rungAt = com.mouara.music.core.long("geng_rung_at", 0L)
    /** Was in a gang when this phone last heard of it. Without one there is no need for a line. */
    val member = bool("geng_member", false)
    fun hiddenLists(): Set<String> = hidden.value.split(',').filter { it.isNotBlank() }.toSet()

    val all: List<Pref<*>> get() = listOf(name, photo, tone, bio, here, door, free, shows, sharesLists, hidden, tasteAt, rings, rungAt, member)
    val person: Person get() = Person(name.value, photo.value, tone.value, bio.value)
    fun keep(p: Person) { name.value = p.name; photo.value = p.photo; tone.value = p.tone; bio.value = p.bio }
    /** Signed out: the next one here is somebody else. */
    fun forget() = listOf(name, photo, tone, bio, here, hidden, tasteAt, rungAt, member).forEach { it.reset() }
}

/** The gangs of whoever is signed in (com.mouara.music.account.Account). */
object Geng {
    /** [NoProject]: this build was made without firebase.properties. */
    enum class State { NoProject, SignedOut, In }

    private val _state = MutableStateFlow(State.NoProject)
    val state: StateFlow<State> get() = _state

    @Volatile var client: GengClient? = null
        private set

    fun start(ctx: Context, cloud: Cloud) {
        val c = use(cloud, App.scope)
        Line.manage(cloud, App.scope)
        Bell.start(ctx, c, App.scope)
    }

    /** Tests hand over a database of their own, whose line is always open. */
    internal fun use(cloud: Cloud, scope: CoroutineScope): GengClient {
        val c = GengClient(cloud, scope)
        client = c
        _state.value = if (cloud.uid.value != null) State.In else State.SignedOut
        scope.launch { cloud.uid.collect { _state.value = if (it != null) State.In else State.SignedOut } }
        scope.launch { combine(GengPrefs.name.flow, GengPrefs.photo.flow, GengPrefs.tone.flow, GengPrefs.bio.flow) { _, _, _, _ -> GengPrefs.person }.collect { c.self.value = it } }
        scope.launch { c.gangs.collect { if (it != null) GengPrefs.member.value = it.isNotEmpty() } }
        scope.launch { publish(c) }
        return c
    }

    /** Key under which the liked songs are shared. */
    const val LIKED = "liked"

    /** Keeps what the gang sees of this library up to date: the playlists as they change, the taste a few times a day. */
    private suspend fun publish(c: GengClient) = kotlinx.coroutines.coroutineScope {
        val lists = Lists(c)
        withContext(Dispatchers.IO) { Library.data.value } // read it off the main thread: the app is just starting
        launch {
            combine(Library.data.map { it.playlists to it.liked }.distinctUntilChanged(), c.gangs, GengPrefs.sharesLists.flow, GengPrefs.hidden.flow, c.cloud.online) { l, g, on, _, line -> Triple(l, if (line) g.orEmpty().keys else emptySet(), on) }.debounce(4000).collect { (l, g, on) ->
                // Without a line it waits: once there is one, this comes by again.
                if (c.me == null || g.isEmpty()) return@collect
                val off = GengPrefs.hiddenLists()
                val open = if (!on) emptyMap() else (listOf(Triple(LIKED, LIKED, l.second)) + l.first.map { Triple(it.id, it.name, it.songs) }).filter { it.first !in off && it.third.isNotEmpty() }.associate { it.first to (it.second to it.third) }
                runCatching { withContext(Dispatchers.Default) { lists.share(open) } }.onFailure { if (it is CancellationException) throw it }
            }
        }
        launch {
            c.gangs.first { !it.isNullOrEmpty() }
            delay(8000); runCatching { Inbox(c).tidy() }
            while (true) {
                val now = System.currentTimeMillis()
                if (c.cloud.online.value && c.me != null && now - GengPrefs.tasteAt.value > 4 * 3600_000L && GengPrefs.shows.value) runCatching { lists.tellTaste(withContext(Dispatchers.Default) { Match.taste(Library.data.value, now) }); GengPrefs.tasteAt.value = now }
                delay(30 * 60_000L)
            }
        }
    }

    /** What went wrong, for people. */
    fun explain(e: Throwable): String = when ((e as? CloudError)?.kind) {
        CloudError.Kind.Offline -> tr("Tiada internet. Cuba lagi sebentar nanti.", "No internet. Try again in a moment.")
        CloudError.Kind.Denied -> tr("Kau tak dibenarkan buat ini.", "You are not allowed to do this.")
        CloudError.Kind.Setup -> tr("Akaun belum disediakan dalam versi ini.", "Accounts are not set up in this version.")
        CloudError.Kind.Full -> tr("Kau dah hantar ${Room.A_DAY} gambar dan nota suara hari ini. Cuba lagi esok.", "You have sent ${Room.A_DAY} pictures and voice notes today. Try again tomorrow.")
        CloudError.Kind.WrongLogin -> tr("E-mel atau kata laluan tak betul.", "That e-mail or password is not right.")
        CloudError.Kind.Taken -> tr("E-mel ini dah ada akaun. Log masuk sahaja.", "This e-mail already has an account. Just sign in.")
        CloudError.Kind.Weak -> tr("Kata laluan itu terlalu mudah.", "That password is too easy to guess.")
        CloudError.Kind.BadMail -> tr("E-mel itu tak lengkap.", "That is not a complete e-mail address.")
        CloudError.Kind.TooOften -> tr("Terlalu banyak cubaan. Tunggu sebentar.", "Too many tries. Wait a little.")
        CloudError.Kind.Stale -> tr("Sahkan sekali lagi dahulu.", "Confirm it is you first.")
        CloudError.Kind.NoGoogle -> tr("Google tak dapat dibuka di telefon ini. Guna e-mel.", "Google could not be opened on this phone. Use your e-mail.")
        else -> tr("Tak menjadi. Cuba lagi.", "That did not work. Try again.")
    }
}
