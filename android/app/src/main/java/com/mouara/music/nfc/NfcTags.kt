package com.mouara.music.nfc

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NdefRecord
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.Ndef
import android.nfc.tech.NdefFormatable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.mouara.music.core.tr
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Music on NFC tags, with Android's standard NDEF API only (no card cloning or emulation).
 * A tag holds a YouTube Music link: tapping it opens Mouara and plays (other phones open YouTube Music or the browser).
 */
object NfcTags {
    /** What will be written on the next tag that touches the phone. */
    data class WriteJob(val title: String, val subtitle: String, val link: String, val lock: Boolean = false)

    sealed interface Event {
        data class Written(val title: String, val bytes: Int, val locked: Boolean) : Event
        data class Read(val links: List<String>, val texts: List<String>, val writable: Boolean, val size: Int, val type: String) : Event
        data class Failed(val message: String) : Event
    }

    val pending = MutableStateFlow<WriteJob?>(null)
    val last = MutableStateFlow<Event?>(null)
    /** True while the NFC screen listens for tags. */
    val listening = MutableStateFlow(false)

    fun songLink(id: String) = "https://music.youtube.com/watch?v=$id"
    fun playlistLink(id: String) = "https://music.youtube.com/playlist?list=${id.removePrefix("VL")}"
    fun albumLink(browseId: String) = "https://music.youtube.com/browse/$browseId"
    fun artistLink(id: String) = "https://music.youtube.com/channel/$id"

    fun adapter(ctx: Context): NfcAdapter? = NfcAdapter.getDefaultAdapter(ctx)
    fun available(ctx: Context) = adapter(ctx) != null
    fun enabled(ctx: Context) = adapter(ctx)?.isEnabled == true
    fun settingsIntent() = Intent(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_NFC else Settings.ACTION_NFC_SETTINGS)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Reader mode while the NFC screen is open: every tag comes straight to Mouara, nothing else pops up. */
    fun startListening(activity: Activity) {
        val a = adapter(activity) ?: return
        listening.value = true
        val flags = NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_NFC_F or
            NfcAdapter.FLAG_READER_NFC_V or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS
        runCatching {
            a.enableReaderMode(activity, { tag -> onTag(tag) }, flags, Bundle().apply { putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250) })
        }
    }

    fun stopListening(activity: Activity) {
        listening.value = false
        runCatching { adapter(activity)?.disableReaderMode(activity) }
    }

    private fun onTag(tag: Tag) {
        val job = pending.value
        last.value = if (job != null) write(tag, job).also { if (it is Event.Written) pending.value = null } else read(tag)
    }

    private fun message(job: WriteJob): NdefMessage = NdefMessage(arrayOf(NdefRecord.createUri(Uri.parse(job.link))))

    fun write(tag: Tag, job: WriteJob): Event = runCatching {
        val msg = message(job)
        val bytes = msg.toByteArray().size
        val ndef = Ndef.get(tag)
        if (ndef != null) {
            ndef.connect()
            try {
                if (!ndef.isWritable) return Event.Failed(tr("Tag ini dikunci (baca sahaja)", "This tag is locked (read-only)"))
                if (ndef.maxSize < bytes) return Event.Failed(tr("Tag terlalu kecil: perlu $bytes bait, ada ${ndef.maxSize}", "Tag too small: needs $bytes bytes, has ${ndef.maxSize}"))
                ndef.writeNdefMessage(msg)
                val locked = job.lock && ndef.canMakeReadOnly() && ndef.makeReadOnly()
                Event.Written(job.title, bytes, locked)
            } finally { runCatching { ndef.close() } }
        } else {
            val f = NdefFormatable.get(tag) ?: return Event.Failed(tr("Tag ini tidak menyokong NDEF", "This tag doesn't support NDEF"))
            f.connect()
            try {
                if (job.lock) f.formatReadOnly(msg) else f.format(msg)
                Event.Written(job.title, bytes, job.lock)
            } finally { runCatching { f.close() } }
        }
    }.getOrElse { Event.Failed(tr("Gagal menulis: jauhkan tag sekejap dan cuba lagi", "Couldn't write: move the tag away and try again") + " (${it.javaClass.simpleName})") }

    fun read(tag: Tag): Event = runCatching {
        val ndef = Ndef.get(tag) ?: return Event.Read(emptyList(), emptyList(), NdefFormatable.get(tag) != null, 0, tech(tag))
        ndef.connect()
        try {
            val msg = ndef.cachedNdefMessage ?: ndef.ndefMessage
            val links = mutableListOf<String>()
            val texts = mutableListOf<String>()
            msg?.records?.forEach { r -> r.toUri()?.let { links += it.toString() } ?: textOf(r)?.let { texts += it } }
            Event.Read(links, texts, ndef.isWritable, ndef.maxSize, ndef.type.substringAfterLast('.'))
        } finally { runCatching { ndef.close() } }
    }.getOrElse { Event.Failed(tr("Tag tidak dapat dibaca", "Couldn't read the tag")) }

    private fun tech(tag: Tag) = tag.techList.firstOrNull()?.substringAfterLast('.') ?: "?"

    private fun textOf(r: NdefRecord): String? {
        if (r.tnf != NdefRecord.TNF_WELL_KNOWN || !r.type.contentEquals(NdefRecord.RTD_TEXT)) return null
        val p = r.payload
        if (p.isEmpty()) return null
        val langLen = p[0].toInt() and 0x3F
        val utf16 = (p[0].toInt() and 0x80) != 0
        return String(p, 1 + langLen, p.size - 1 - langLen, if (utf16) Charsets.UTF_16 else Charsets.UTF_8)
    }

    /** A Mouara link from an NFC intent (tag tapped while Mouara was closed). */
    fun linkFrom(intent: Intent): String? {
        if (intent.action != NfcAdapter.ACTION_NDEF_DISCOVERED && intent.action != NfcAdapter.ACTION_TECH_DISCOVERED &&
            intent.action != NfcAdapter.ACTION_TAG_DISCOVERED) return null
        intent.data?.let { return it.toString() }
        @Suppress("DEPRECATION")
        val msgs = intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)?.filterIsInstance<NdefMessage>().orEmpty()
        return msgs.flatMap { it.records.toList() }.firstNotNullOfOrNull { it.toUri()?.toString() }
    }
}
