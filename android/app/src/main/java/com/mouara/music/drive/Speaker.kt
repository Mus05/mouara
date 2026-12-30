package com.mouara.music.drive

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mouara.music.App
import com.mouara.music.MainActivity
import com.mouara.music.R
import com.mouara.music.core.Lang
import com.mouara.music.core.tr
import com.mouara.music.yt.Song
import java.util.Locale

/** Says things aloud with the phone's own voice, while the music steps back for a moment. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false
    private val waiting = ArrayDeque<String>()
    private var focus: AudioFocusRequest? = null
    /** For tests: what would have been said. */
    internal var heard: ((String) -> Unit)? = null

    fun say(text: String) {
        val t = text.replace(Regex("https?://\\S+"), tr("pautan", "a link")).replace(Regex("\\s+"), " ").trim().take(300); if (t.isEmpty()) return
        heard?.let { it(t); return }
        waiting += t; while (waiting.size > 5) waiting.removeFirst()
        if (tts == null) tts = runCatching { TextToSpeech(App.ctx) { ok -> ready = ok == TextToSpeech.SUCCESS; if (ready) { dress(); next() } else { tts = null; waiting.clear() } } }.getOrNull() else if (ready) next()
    }

    private fun dress() {
        val t = tts ?: return
        // Not every phone has a Malay voice; an Indonesian one reads it best after that.
        listOf(if (Lang.ms) Locale("ms", "MY") else Locale.ENGLISH, if (Lang.ms) Locale("id", "ID") else Locale.US).firstOrNull { runCatching { t.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE }.getOrDefault(false) }
        val a = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(); t.setAudioAttributes(a)
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(a).build()
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = over(id); @Deprecated("") override fun onError(id: String?) = over(id)
            private fun over(id: String?) { if (id == "last") focus?.let { App.ctx.getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(it) } }
        })
    }

    private fun next() {
        val t = tts ?: return; if (waiting.isEmpty()) return
        focus?.let { App.ctx.getSystemService(AudioManager::class.java)?.requestAudioFocus(it) }
        while (waiting.isNotEmpty()) { val x = waiting.removeFirst(); t.speak(x, TextToSpeech.QUEUE_ADD, null, if (waiting.isEmpty()) "last" else "more") }
    }

    fun close() { waiting.clear(); runCatching { tts?.shutdown() }; tts = null; ready = false }

    private var last: String? = null
    /** A new song has begun. */
    fun song(s: Song) {
        val how = DrivePrefs.speakSongs.value; if (how == "off" || (how == "drive" && !Drive.open) || last == s.id) return
        last = s.id; say(if (s.artistText.isBlank()) s.title else tr("${s.title}, oleh ${s.artistText}", "${s.title}, by ${s.artistText}"))
    }
    /** New messages of the gang: read out only in driving mode, and only when that is wanted. */
    fun messages(l: List<Pair<String, String>>) { if (Drive.open && DrivePrefs.readChat.value) l.takeLast(3).forEach { (from, text) -> say(tr("Mesej di $from. $text", "Message in $from. $text")) } }
}

/** Driving mode by itself, when the car's Bluetooth connects. */
object AutoDrive {
    fun chosen(): Set<String> = DrivePrefs.autoOn.value.split(',').filter { it.isNotBlank() }.toSet()

    fun connected(ctx: Context, address: String?) {
        if (address == null || address !in chosen() || Drive.open) return
        val i = Intent(ctx, MainActivity::class.java).setAction("com.mouara.music.AUTODRIVE").putExtra("open_drive", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // Android lets an app come to the front by itself only with this permission; otherwise a notification offers it.
        if (Settings.canDrawOverlays(ctx)) runCatching { ctx.startActivity(i) }
        else runCatching {
            ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("drive", tr("Mod memandu", "Driving mode"), NotificationManager.IMPORTANCE_HIGH))
            NotificationManagerCompat.from(ctx).notify(7104, NotificationCompat.Builder(ctx, "drive").setSmallIcon(R.drawable.ic_stat_mouara).setContentTitle(tr("Kereta disambung", "Car connected")).setContentText(tr("Ketik untuk mod memandu", "Tap for driving mode")).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setTimeoutAfter(120_000)
                .setContentIntent(PendingIntent.getActivity(ctx, 7104, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).build())
        }
    }
}
