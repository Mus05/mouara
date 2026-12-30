package com.mouara.music.core

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Process
import android.os.SystemClock
import kotlinx.serialization.Serializable
import java.io.File

/**
 * The way in when Mouara cannot be opened (4.0 closed at every start, for everybody, and nobody could update from inside it).
 * Two crashes in a row right after the start, and the next start shows [SafeActivity] instead: a page without anything of the
 * app in it, from where the music can be opened alone, a part switched off, or an update fetched.
 *
 * All of this is one small file of its own. It must not need anything that could be what is broken.
 */
object Safe {
    /** What Mouara can do without. [packages]: how its code is recognised in a crash. */
    enum class Part(internal vararg val packages: String) {
        Account("music.account.", "music.geng.", "music.ui.geng.", "music.ui.account.", "google.firebase."),
        Island("music.island."), Drive("music.drive."), Widgets("music.widget."),
        Video("music.ui.player.HdWeb", "music.ui.player.VideoStage", "music.playback.HdLink", "music.playback.VideoMode"),
        Sound("music.playback.SoundEngine", "music.playback.SoundProcessor", "music.playback.SoundSink", "music.playback.TimedSink"),
        Effects("music.ui.alive.", "music.ui.player.PlayerFx", "music.ui.player.Visualizer", "music.ui.Splash");
    }

    @Serializable data class Note(val crashes: Int = 0, val off: Set<String> = emptySet(), val last: Long = 0)

    private var file: File? = null
    @Volatile private var note = Note()
    private var born = 0L

    /** Looked up once at the start of the process, so nothing changes under way. */
    @Volatile var on = false
        private set

    const val ENOUGH = 2
    /** A crash later than this says nothing about opening the app. */
    const val EARLY = 20_000L

    fun begin(ctx: Context) {
        file = File(ctx.filesDir, "safe.json"); born = SystemClock.elapsedRealtime()
        note = read(); on = note.crashes >= ENOUGH
    }

    private fun read(): Note = runCatching { Net.json.decodeFromString(Note.serializer(), file!!.readText()) }.getOrDefault(Note())
    private fun write(n: Note) { note = n; runCatching { file!!.writeText(Net.json.encodeToString(Note.serializer(), n)) } }

    /** The app is closing by itself. */
    fun crashed(now: Long = SystemClock.elapsedRealtime()) {
        if (file == null) return
        write(read().let { it.copy(crashes = if (now - born < EARLY) it.crashes + 1 else 0, last = System.currentTimeMillis()) })
    }

    /** It has been open for a while: whatever happened before is over. */
    fun fine() { if (note.crashes > 0) write(note.copy(crashes = 0)) }

    fun off(p: Part): Boolean = p.name in note.off
    val switchedOff: List<Part> get() = Part.entries.filter { it.name in note.off }
    fun switchOn() = write(note.copy(off = emptySet(), crashes = 0))

    /** One more try. If it closes again, this page is back at the start after. */
    fun retry(off: Set<Part>) { write(Note(ENOUGH - 1, off.mapTo(LinkedHashSet()) { it.name }, note.last)); on = false }

    /** Which part the last crash came from, or null when it could be anything. The oldest cause counts, not where it surfaced. */
    fun suspect(log: String): Part? {
        val trace = log.substringAfterLast("\n=== ", log)
        val causes = trace.split("Caused by: ").asReversed()
        for (c in causes) for (l in c.lineSequence()) { val f = l.trim(); if (f.startsWith("at ")) Part.entries.firstOrNull { p -> p.packages.any { "com.mouara.$it" in f || (it.startsWith("google") && "com.$it" in f) } }?.let { return it } }
        return null
    }

    fun name(p: Part): String = when (p) {
        Part.Account -> tr("Akaun dan Geng", "Account and Geng"); Part.Island -> "Dynamic Island"; Part.Drive -> tr("Butang terapung memandu", "Floating driving buttons"); Part.Widgets -> "Widget"
        Part.Video -> "Video HD"; Part.Sound -> tr("Studio bunyi", "Sound studio"); Part.Effects -> tr("Kesan dan animasi", "Effects and animation")
    }

    /** [SafeActivity] lives in a process of its own, so the broken one can be ended and started afresh. */
    fun ownProcess(app: Application): Boolean = processName(app)?.endsWith(":safe") == true

    private fun processName(ctx: Context): String? = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName()
        else ctx.getSystemService(ActivityManager::class.java)?.runningAppProcesses?.firstOrNull { it.pid == Process.myPid() }?.processName

    fun endOther(ctx: Context) {
        ctx.getSystemService(ActivityManager::class.java)?.runningAppProcesses?.filter { it.uid == Process.myUid() && it.pid != Process.myPid() }?.forEach { Process.killProcess(it.pid) }
    }
}
