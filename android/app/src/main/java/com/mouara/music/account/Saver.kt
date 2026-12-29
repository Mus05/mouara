package com.mouara.music.account

import android.content.SharedPreferences
import android.os.Build
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.mouara.music.App
import com.mouara.music.BuildConfig
import com.mouara.music.backup.Backup
import com.mouara.music.core.Eco
import com.mouara.music.core.Prefs
import com.mouara.music.core.bool
import com.mouara.music.core.tr
import com.mouara.music.data.Library
import com.mouara.music.data.LibraryData
import com.mouara.music.geng.CloudError
import com.mouara.music.playback.Downloads
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The app's own library and settings. */
object PhoneShelf : Shelf {
    private fun prefs() = Prefs.kept.associate { it.key to it.raw() }
    override fun read() = Saved(Saved.clean(Library.data.value), prefs())

    override suspend fun write(change: (Saved) -> Saved) {
        val was = prefs(); var new = was
        Library.adopt { d -> val r = change(Saved(Saved.clean(d), was)); new = r.prefs; Saved.settle(d, r.library) }
        val other = Prefs.kept.filter { p -> new[p.key].let { it != null && it != p.raw() } }
        if (other.isNotEmpty()) withContext(Dispatchers.Main) {
            other.forEach { p -> p.setRaw(new.getValue(p.key)) }
            com.mouara.music.playback.AudioFx.reload(); com.mouara.music.core.Lang.load(); App.instance.applyLocale()
        }
    }

    override suspend fun backUp() { Backup.backupNow() }
}

/** Decides when the account is asked and told. Everything about how is in [Keeper]. */
object Saver {
    enum class Problem { Offline, Wifi, Denied, TooLarge, OldApp, Other }

    data class State(
        val working: Boolean = false,
        /** When the account was last written, and how much of its room is used. 0: never. */
        val at: Long = 0, val size: Int = 0,
        val problem: Problem? = null,
        val ask: Head? = null,
    )

    val wifiOnly = bool("acc_wifi", false)
    val on = bool("acc_save", true)
    val prefs get() = listOf(wifiOnly, on)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> get() = _state

    private var keeper: Keeper? = null
    private var scope: CoroutineScope = App.scope
    private var uid: String? = null
    private var timer: Job? = null
    private var due = Long.MAX_VALUE
    private var running: Job? = null
    private var tries = 0
    private var looked = 0L
    /** A change that has not been sent yet. */
    private var dirty = false

    internal fun phoneName(): String = Build.MODEL.let { m -> if (m.startsWith(Build.MANUFACTURER, true)) m else "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} $m" }

    /** Everything this has started. Once in the app; tests start afresh each time. */
    private var life: Job? = null

    fun start(store: Store, account: StateFlow<String?>, folder: java.io.File, scope: CoroutineScope) {
        life?.cancel(); val all = SupervisorJob(scope.coroutineContext[Job]); life = all
        @Suppress("NAME_SHADOWING") val scope = CoroutineScope(scope.coroutineContext + all)
        this.scope = scope; uid = null; timer = null; running = null; due = Long.MAX_VALUE; tries = 0; dirty = false; lookNext = false; _state.value = State()
        keeper = Keeper(store, folder, PhoneShelf, phoneName(), BuildConfig.VERSION_CODE)
        scope.launch { account.collectLatest { u -> uid = u; timer?.cancel(); due = Long.MAX_VALUE; tries = 0; _state.value = State(); if (u != null) sync() } }
        scope.launch {
            // The app is just starting: the main thread must not wait for the library to be read.
            var last = withContext(Dispatchers.IO) { Library.data.value }
            Library.data.drop(1).collect { d -> val big = matters(last, d); last = d; changed(big) }
        }
        Prefs.sp.registerOnSharedPreferenceChangeListener(ears)
        eyes?.let { ProcessLifecycleOwner.get().lifecycle.removeObserver(it) }
        eyes = object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { if (System.currentTimeMillis() - looked > (if (Eco.quiet) 60 else 10) * 60_000L) soon(1500, look = true) }
            // Leaving: a good moment for what has been piling up.
            override fun onStop(owner: LifecycleOwner) { if (dirty && !Eco.quiet) soon(500) }
        }.also { ProcessLifecycleOwner.get().lifecycle.addObserver(it) }
    }
    private var eyes: DefaultLifecycleObserver? = null

    private val keys by lazy { Prefs.kept.mapTo(HashSet()) { it.key } }
    // Kept here because Android itself only remembers it weakly.
    private val ears = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k in keys) changed(true) }

    /** Something the user did on purpose, not just another song that was played. */
    private fun matters(a: LibraryData, b: LibraryData) = a.liked !== b.liked || a.playlists !== b.playlists || a.albums !== b.albums || a.artists !== b.artists || a.savedPlaylists !== b.savedPlaylists || a.pins !== b.pins || a.marks !== b.marks || a.blocked !== b.blocked || a.blockedArtists !== b.blockedArtists

    private fun changed(big: Boolean) {
        if (uid == null) return
        dirty = true
        soon(when { big -> if (Eco.quiet) 180_000L else 20_000L; Eco.quiet -> 3 * 3600_000L; else -> 30 * 60_000L })
    }

    private var lookNext = false
    private fun soon(ms: Long, look: Boolean = false) {
        if (uid == null || !on.value) return
        lookNext = lookNext || look
        val t = System.currentTimeMillis() + ms
        if (timer?.isActive == true && t >= due) return
        due = t; timer?.cancel()
        timer = scope.launch { delay(ms); due = Long.MAX_VALUE; val l = lookNext; lookNext = false; timer = null; sync(look = l) }
    }

    /** The button. */
    fun now() { if (uid != null) sync(force = true) }
    fun choose(c: Keeper.Choice) = sync(choice = c, force = true)

    private fun sync(look: Boolean = true, choice: Keeper.Choice? = null, force: Boolean = false) {
        val k = keeper ?: return; val u = uid ?: return
        if (!on.value && !force) return
        if (running?.isActive == true) { if (choice == null) return else running?.cancel() }
        // Somebody has to choose first. Asking again would only ask again.
        if (_state.value.ask != null && choice == null) return
        if (wifiOnly.value && !force && !Downloads.onWifi()) { _state.value = _state.value.copy(problem = Problem.Wifi); return }
        running = scope.launch {
            _state.value = _state.value.copy(working = true, ask = null)
            try {
                val r = k.sync(u, look, choice)
                if (look) looked = System.currentTimeMillis()
                tries = 0
                _state.value = when (r) { is Keeper.Outcome.Done -> { dirty = false; State(at = r.at, size = r.size) }; is Keeper.Outcome.Ask -> State(ask = r.head) }
            } catch (e: CancellationException) { _state.value = _state.value.copy(working = false); throw e } catch (e: Exception) {
                val p = when { e is Pack.Newer -> Problem.OldApp; e is Pack.TooLarge -> Problem.TooLarge; e is CloudError && e.kind == CloudError.Kind.Offline -> Problem.Offline; e is CloudError && e.kind == CloudError.Kind.Denied -> Problem.Denied; else -> Problem.Other }
                _state.value = _state.value.copy(working = false, problem = p)
                // Without internet: again after a while, less and less often. The other problems do not go away by themselves.
                if (p == Problem.Offline || p == Problem.Other) soon(listOf(5, 30, 120)[tries.coerceAtMost(2)] * 60_000L, look = true).also { tries++ }
            }
        }
    }

    /** The account is about to be removed: nothing may be written any more. */
    suspend fun stop() { timer?.cancel(); running?.cancel(); running?.join(); uid = null }
    fun forget(u: String) { keeper?.forget(u) }

    fun explain(p: Problem): String = when (p) {
        Problem.Offline -> tr("Tiada internet. Akan dicuba lagi.", "No internet. It will be tried again.")
        Problem.Wifi -> tr("Menunggu Wi-Fi", "Waiting for Wi-Fi")
        Problem.Denied -> tr("Pelayan tak membenarkan simpanan ini.", "The server did not accept this.")
        Problem.TooLarge -> tr("Pustaka kau terlalu besar untuk ruang akaun.", "Your library is too large for the account.")
        Problem.OldApp -> tr("Akaun ini disimpan oleh Mouara yang lebih baharu. Kemas kini app dahulu.", "This account was saved by a newer Mouara. Update the app first.")
        Problem.Other -> tr("Tak menjadi. Akan dicuba lagi.", "That did not work. It will be tried again.")
    }
}
