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
import com.mouara.music.core.Fx
import com.mouara.music.core.Pref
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

/** What the user keeps out of the account ([Part]), and which settings each phone has for itself ([Own]). */
object Choices {
    enum class Part { History, Searches, Identified, Settings }

    /** The same on every phone of the account, so it travels with the settings. */
    val skip = com.mouara.music.core.str("acc_skip", "")
    val here = com.mouara.music.core.str("acc_here", "")
    /** What the account has for the settings that are this phone's own: handed back unchanged. */
    internal val there = com.mouara.music.core.str("acc_there", "")

    fun parts(s: String?): Set<Part> = s.orEmpty().split(',').mapNotNull { n -> Part.entries.firstOrNull { it.name == n } }.toSet()

    /** [d] without what is left out. */
    fun strip(d: LibraryData, off: Set<Part>): LibraryData {
        var x = d
        if (Part.History in off) x = x.copy(history = emptyList(), stats = com.mouara.music.data.Stats(), places = emptyMap())
        if (Part.Searches in off) x = x.copy(searches = emptyList())
        if (Part.Identified in off) x = x.copy(identified = emptyList())
        return x
    }

    /** [new] came from the account; what is left out there stays as it is [here]. What only just came back in is brought together. */
    fun restore(own: LibraryData, new: LibraryData, was: Set<Part>, now: Set<Part>): LibraryData {
        var x = new; val both by lazy { Merge.library(null, own, new) }
        fun <T> pick(p: Part, mine: T, joined: () -> T, theirs: T): T = when (p) { in now -> mine; in was -> joined(); else -> theirs }
        x = x.copy(history = pick(Part.History, own.history, { both.history }, x.history), stats = pick(Part.History, own.stats, { both.stats }, x.stats), places = pick(Part.History, own.places, { both.places }, x.places),
            searches = pick(Part.Searches, own.searches, { both.searches }, x.searches), identified = pick(Part.Identified, own.identified, { both.identified }, x.identified))
        return x
    }

    enum class Own(val keys: List<Pref<*>>) {
        Look(listOf(Prefs.theme, Prefs.pureBlack, Prefs.accent, Fx.customAccent, Fx.darkFrom, Fx.darkTo, Prefs.font, Fx.textScale, Fx.boldText, Fx.highContrast, Prefs.playerStyle, Prefs.playerBackground)),
        Effects(Fx.switches.map { it.pref } + listOf(Fx.level, Prefs.motion, Fx.motionSpeed, Fx.homeSky, Prefs.visualizer, Fx.hapticLevel)),
        Sound(listOf(Prefs.eqEnabled, Prefs.eqBands, Prefs.eqBands10, Prefs.eqPreset, Prefs.soundStyle, Prefs.bassBoost, Prefs.virtualizer, Prefs.fxOn, Prefs.fxSpace, Prefs.fxSpaceAmount, Prefs.fxClarity, Prefs.fxResonance, Prefs.fxVocal, Prefs.fxOrbit, Prefs.fxNight, Prefs.fxOutput) + com.mouara.music.core.Opt.sound),
        Quality(listOf(Prefs.quality, Prefs.qualityMobile, Prefs.qualityDownload, Prefs.hiFi, Prefs.videoQuality, Prefs.videoMobile, Fx.dataSaver, Fx.downloadWifi, Fx.downloadLikes)),
        Lyrics(listOf(Prefs.lyricsSize, Prefs.lyricsFont, Prefs.lyricsAlign, Prefs.lyricsBlur, Prefs.lyricsGlow, Fx.lyricsColor, Fx.lyricsFlow, Fx.lyricsGap, Fx.lyricsWeight)),
    }

    fun owns(): Set<Own> = here.value.split(',').mapNotNull { n -> Own.entries.firstOrNull { it.name == n } }.toSet()
    internal fun ownKeys(): Set<String> = owns().flatMapTo(HashSet()) { o -> o.keys.map { it.key } }

    fun setOwn(o: Own, on: Boolean) {
        // From here on the account keeps what it has now.
        if (on) there.value = write(read() + o.keys.associate { it.key to it.raw() })
        here.value = (if (on) owns() + o else owns() - o).joinToString(",") { it.name }
    }

    private val type = kotlinx.serialization.builtins.MapSerializer(kotlinx.serialization.serializer<String>(), kotlinx.serialization.serializer<String>())
    internal fun read(): Map<String, String> = runCatching { com.mouara.music.core.Net.json.decodeFromString(type, there.value) }.getOrDefault(emptyMap())
    internal fun write(m: Map<String, String>) = com.mouara.music.core.Net.json.encodeToString(type, m)
    val prefs: List<Pref<*>> get() = listOf(skip, here, there)
}

/** The app's own library and settings. */
object PhoneShelf : Shelf {
    private fun prefs(): Map<String, String> {
        val all = Prefs.kept + Choices.skip
        if (Choices.Part.Settings in Choices.parts(Choices.skip.value)) return mapOf(Choices.skip.key to Choices.skip.raw())
        val own = Choices.ownKeys(); val there = if (own.isEmpty()) emptyMap() else Choices.read()
        return all.associate { it.key to (if (it.key in own) there[it.key] ?: it.raw() else it.raw()) }
    }
    override fun read() = Saved(Choices.strip(Saved.clean(Library.data.value), Choices.parts(Choices.skip.value)), prefs())

    override suspend fun write(change: (Saved) -> Saved) {
        val was = prefs(); var new = was; val off = Choices.parts(Choices.skip.value)
        Library.adopt { d ->
            val mine = Saved.clean(d); val r = change(Saved(Choices.strip(mine, off), was)); new = r.prefs
            Saved.settle(d, Choices.restore(mine, r.library, off, Choices.parts(new[Choices.skip.key] ?: Choices.skip.value)))
        }
        val own = Choices.ownKeys()
        if (own.isNotEmpty()) Choices.there.value = Choices.write(Choices.read() + new.filterKeys { it in own })
        val other = (Prefs.kept + Choices.skip).filter { p -> p.key !in own && new[p.key].let { it != null && it != p.raw() } }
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
    /** When the account last had everything, for [overdue]; and when that was last said. */
    private val okAt = com.mouara.music.core.long("acc_ok_at", 0); private val toldAt = com.mouara.music.core.long("acc_told_at", 0)
    val prefs: List<Pref<*>> get() = listOf<Pref<*>>(wifiOnly, on, okAt, toldAt) + Choices.prefs + Phones.prefs + Copies.prefs

    var phones: Phones? = null
        private set
    var copies: Copies? = null
        private set
    val who: String? get() = uid
    /** Another phone asked this one to sign out. */
    var onSentAway: (suspend () -> Unit)? = null
    /** Another phone stopped in the middle of something, later than anything heard here. */
    var onElsewhere: ((Phone) -> Unit)? = null

    /** Saving has failed for more than three days and there is something to save. True once a day. */
    fun overdue(now: Long = System.currentTimeMillis()): Boolean {
        if (uid == null || !on.value || okAt.value == 0L || _state.value.problem == null) return false
        if (now - okAt.value < 3 * DAY || now - toldAt.value < DAY) return false
        toldAt.value = now; return true
    }
    private const val DAY = 24 * 3600_000L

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
        phones = Phones(store); copies = Copies(store)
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

    private val keys by lazy { (Prefs.kept + Choices.skip).mapTo(HashSet()) { it.key } }
    // Kept here because Android itself only remembers it weakly.
    private val ears = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k in keys) changed(true) }

    /** Something the user did on purpose, not just another song that was played. */
    private fun matters(a: LibraryData, b: LibraryData) = a.liked !== b.liked || a.playlists !== b.playlists || a.albums !== b.albums || a.artists !== b.artists || a.savedPlaylists !== b.savedPlaylists || a.pins !== b.pins || a.marks !== b.marks || a.blocked !== b.blocked || a.blockedArtists !== b.blockedArtists || a.tweaks !== b.tweaks || a.later !== b.later || a.notes !== b.notes || a.folders !== b.folders || a.archived !== b.archived || a.lines !== b.lines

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
                if (look && !visit(u)) { _state.value = _state.value.copy(working = false); App.scope.launch { onSentAway?.invoke() }; return@launch }
                val r = k.sync(u, look, choice)
                if (look) looked = System.currentTimeMillis()
                tries = 0
                if (look && r is Keeper.Outcome.Done) extras(u)
                _state.value = when (r) { is Keeper.Outcome.Done -> { dirty = false; okAt.value = System.currentTimeMillis(); State(at = r.at, size = r.size) }; is Keeper.Outcome.Ask -> State(ask = r.head) }
            } catch (e: CancellationException) { _state.value = _state.value.copy(working = false); throw e } catch (e: Exception) {
                val p = when { e is Pack.Newer -> Problem.OldApp; e is Pack.TooLarge -> Problem.TooLarge; e is CloudError && e.kind == CloudError.Kind.Offline -> Problem.Offline; e is CloudError && e.kind == CloudError.Kind.Denied -> Problem.Denied; else -> Problem.Other }
                _state.value = _state.value.copy(working = false, problem = p)
                // Without internet: again after a while, less and less often. The other problems do not go away by themselves.
                if (p == Problem.Offline || p == Problem.Other) soon(listOf(5, 30, 120)[tries.coerceAtMost(2)] * 60_000L, look = true).also { tries++ }
            }
        }
    }

    /** None of this is worth failing for: the library itself comes first. */
    private suspend fun visit(u: String): Boolean = try { phones?.visit(u) != false } catch (e: CancellationException) { throw e } catch (_: Exception) { true }

    private suspend fun extras(u: String) {
        try { copies?.keep(u, PhoneShelf.read().library) } catch (e: CancellationException) { throw e } catch (_: Exception) {}
        val say = onElsewhere ?: return
        if (!Phones.follows.value) return
        try {
            val heard = Library.data.value.history.firstOrNull()?.at ?: 0L
            val p = phones?.all(u)?.filter { it.id != Phones.id && it.stopped != null }?.maxByOrNull { it.stopped!!.at } ?: return
            val at = p.stopped!!.at
            if (at > heard && at > Phones.offered.value && System.currentTimeMillis() - at < DAY) { Phones.offered.value = at; say(p) }
        } catch (e: CancellationException) { throw e } catch (_: Exception) {}
    }

    private var telling: Job? = null
    /** Where this phone is in its queue, for the others. [wait]: people pause for a moment all the time. */
    fun tell(q: () -> com.mouara.music.data.QueueShot?, wait: Long) {
        telling?.cancel()
        if (uid == null || !on.value || !Phones.follows.value || Fx.privateSession.value || wifiOnly.value && !Downloads.onWifi()) return
        telling = scope.launch { delay(wait); val u = uid ?: return@launch; val shot = q() ?: return@launch; try { phones?.tell(u, shot) } catch (e: CancellationException) { throw e } catch (_: Exception) {} }
    }
    fun stopTelling() { telling?.cancel() }

    /** The account is about to be removed: nothing may be written any more. */
    suspend fun stop() { timer?.cancel(); telling?.cancel(); running?.cancel(); running?.join(); uid = null }
    /** What only made sense with the account that was here. */
    fun clean() { listOf(okAt, toldAt, Choices.there, Phones.offered).forEach { it.reset() }; Copies.prefs.forEach { it.reset() } }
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
