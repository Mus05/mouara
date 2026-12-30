package com.mouara.music.core

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.mouara.music.App
import com.mouara.music.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.CacheControl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** One release, as the "android" part of the website's version.json describes it. */
@Serializable
data class Release(
    val version: String = "",
    val versionCode: Int = 0,
    val size: Long = 0,
    val url: String = "",
    val sha256: String = "",
    val notes: Notes = Notes(),
) {
    @Serializable data class Notes(val ms: List<String> = emptyList(), val en: List<String> = emptyList())

    val news: List<String> get() = if (Lang.ms) notes.ms.ifEmpty { notes.en } else notes.en.ifEmpty { notes.ms }

    /** Only a file we can prove is the right one may be downloaded: https, a known size and a full SHA-256. */
    val downloadable: Boolean get() = url.startsWith("https://") && size in 1..Updater.MAX_SIZE && SHA.matches(sha256)

    private companion object { val SHA = Regex("[0-9a-fA-F]{64}") }
}

/**
 * Keeps Mouara up to date from its own website, since it is not on Play Store.
 * The APK is checked against the published SHA-256 before Android's installer sees it, and Android itself
 * refuses anything not signed with Mouara's key.
 */
object Updater {
    const val SITE = "https://mouara.pages.dev"
    const val MAX_SIZE = 300L * 1024 * 1024
    private const val DAY = 24 * 3600_000L

    enum class Problem { Offline, Broken, WrongFile, Space }

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object Latest : State
        data class Available(val release: Release) : State
        data class Downloading(val release: Release, val progress: Float) : State
        data class Ready(val release: Release, val file: File) : State
        /** [release] is null when the check itself failed. */
        data class Failed(val problem: Problem, val release: Release? = null) : State
    }

    internal class UpdateError(val problem: Problem) : IOException(problem.name)

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> get() = _state
    private var job: Job? = null

    /** The release waiting for the user, if any (Settings shows it as a hint). */
    fun pending(s: State): Release? = when (s) {
        is State.Available -> s.release
        is State.Downloading -> s.release
        is State.Ready -> s.release
        is State.Failed -> s.release
        else -> null
    }

    /** Null when the text is not a usable version.json. */
    fun parse(text: String, test: Boolean = Prefs.updateTest.value): Release? = runCatching {
        val s = Net.json.decodeFromString<Site>(text)
        // The version being tried out only counts for those who asked for it, and only while it is the newer one.
        listOfNotNull(s.android, s.androidTest.takeIf { test }).filter { it.versionCode > 0 && it.version.isNotBlank() }.maxByOrNull { it.versionCode }
    }.getOrNull()

    @Serializable private data class Site(val android: Release? = null, val androidTest: Release? = null)

    // Never follow a redirect from https down to http.
    private val client: OkHttpClient by lazy { Net.okHttp.newBuilder().followSslRedirects(false).build() }

    fun check() {
        if (job?.isActive == true) return
        _state.value = State.Checking
        job = App.scope.launch { _state.value = look() }
    }

    /** At most once a day, silently. Returns a release the user has not been told about yet. */
    suspend fun autoCheck(now: Long = System.currentTimeMillis()): Release? {
        if (!Prefs.updateAuto.value || job?.isActive == true) return null
        if (now - Prefs.updateChecked.value in 0 until DAY) return null
        val found = look()
        if (job?.isActive == true) return null // the user pressed a button meanwhile
        if (found is State.Failed) return null // try again next time, without bothering anyone
        _state.value = found
        val r = pending(found) ?: return null
        if (r.versionCode <= Prefs.updateSeen.value) return null
        Prefs.updateSeen.value = r.versionCode
        return r
    }

    private suspend fun look(): State = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url("$SITE/version.json").cacheControl(CacheControl.FORCE_NETWORK).build()
            val text = client.newCall(req).execute().use { if (it.isSuccessful) it.body.string() else throw UpdateError(Problem.Broken) }
            val r = parse(text) ?: throw UpdateError(Problem.Broken)
            Prefs.updateChecked.value = System.currentTimeMillis()
            decide(r, BuildConfig.VERSION_CODE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: UpdateError) {
            State.Failed(e.problem)
        } catch (e: Exception) {
            State.Failed(Problem.Offline)
        }
    }

    internal fun decide(r: Release, installed: Int): State {
        // A version whose file is not published yet is not an update anyone can use.
        if (r.versionCode <= installed || !r.downloadable) { folder().listFiles()?.forEach { it.delete() }; return State.Latest }
        val f = fileFor(r)
        folder().listFiles()?.forEach { if (it != f) it.delete() }
        return if (f.length() == r.size && sha(f).equals(r.sha256, true)) State.Ready(r, f) else { f.delete(); State.Available(r) }
    }

    fun download(r: Release) {
        if (job?.isActive == true) return
        _state.value = State.Downloading(r, 0f)
        job = App.scope.launch {
            _state.value = try {
                val f = withContext(Dispatchers.IO) {
                    val part = File.createTempFile("download", ".part", folder())
                    try {
                        if (folder().usableSpace < r.size * 2) throw UpdateError(Problem.Space)
                        fetch(r, part) { _state.value = State.Downloading(r, it) }
                        if (!isMouara(part, r)) throw UpdateError(Problem.WrongFile)
                        fileFor(r).also { it.delete(); if (!part.renameTo(it)) throw UpdateError(Problem.Space) }
                    } finally {
                        part.delete()
                    }
                }
                State.Ready(r, f)
            } catch (e: CancellationException) {
                _state.value = State.Available(r); throw e
            } catch (e: UpdateError) {
                State.Failed(e.problem, r)
            } catch (e: Exception) {
                State.Failed(Problem.Offline, r)
            }
        }
    }

    fun cancel() { job?.cancel() }

    /** Streams the file to [to] and hashes it on the way. Throws unless size and SHA-256 are exactly as published. */
    internal suspend fun fetch(r: Release, to: File, progress: (Float) -> Unit) {
        val hash = MessageDigest.getInstance("SHA-256")
        val call = client.newCall(Request.Builder().url(r.url).header("Accept-Encoding", "identity").build())
        call.execute().use { res ->
            if (!res.isSuccessful) throw UpdateError(Problem.Broken)
            var got = 0L; var shown = -1
            to.outputStream().use { out ->
                val input = res.body.byteStream(); val buf = ByteArray(64 * 1024)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = input.read(buf); if (n < 0) break
                    got += n
                    if (got > r.size) throw UpdateError(Problem.WrongFile)
                    hash.update(buf, 0, n); out.write(buf, 0, n)
                    val pct = (got * 100 / r.size).toInt()
                    if (pct != shown) { shown = pct; progress(pct / 100f) }
                }
            }
            if (got != r.size || !hex(hash.digest()).equals(r.sha256, true)) throw UpdateError(Problem.WrongFile)
        }
    }

    @Suppress("DEPRECATION")
    private fun isMouara(f: File, r: Release): Boolean {
        val p = App.ctx.packageManager.getPackageArchiveInfo(f.path, 0) ?: return false
        return p.packageName == App.ctx.packageName && p.versionCode == r.versionCode
    }

    fun canInstall(): Boolean = App.ctx.packageManager.canRequestPackageInstalls()

    /** Android's page where the user lets Mouara install its own update. */
    fun askPermission() {
        val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${App.ctx.packageName}"))
        runCatching { App.startActivity(i) }.onFailure { runCatching { App.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) } }
    }

    /** Opens Android's installer; the user confirms there. False when the file is gone or nothing can open it. */
    fun install(s: State.Ready): Boolean {
        if (!s.file.exists()) { _state.value = State.Available(s.release); return false }
        return runCatching {
            val uri = FileProvider.getUriForFile(App.ctx, "${App.ctx.packageName}.files", s.file)
            App.startActivity(installer(uri))
        }.isSuccess
    }

    internal fun installer(uri: Uri) = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    internal fun folder() = File(App.ctx.cacheDir, "update").apply { mkdirs() }
    internal fun fileFor(r: Release) = File(folder(), "Mouara-${r.versionCode}.apk")

    private fun sha(f: File): String {
        val d = MessageDigest.getInstance("SHA-256"); val buf = ByteArray(64 * 1024)
        f.inputStream().use { i -> while (true) { val n = i.read(buf); if (n < 0) break; d.update(buf, 0, n) } }
        return hex(d.digest())
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }

    internal fun preview(s: State) { _state.value = s }
}
