package com.mouara.music.core

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.mouara.music.App
import com.mouara.music.BuildConfig
import com.mouara.music.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** See [Safe]. Plain views on purpose: no Compose, no theme, no icons, nothing that could be what is broken. */
class SafeActivity : Activity() {
    private lateinit var update: TextView
    private var watching: Job? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val log = CrashLog.read(); val part = Safe.suspect(log)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
        fun text(s: String, size: Float, bold: Boolean = false, tone: Int = Color.WHITE) = TextView(this).apply { text = s; textSize = size; setTextColor(tone); if (bold) typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, dp(10)) }.also { list.addView(it) }
        fun button(s: String, more: String?, main: Boolean = false, go: () -> Unit) = TextView(this).apply {
            text = if (more == null) s else "$s\n$more"; textSize = 16f; setTextColor(Color.WHITE); setPadding(dp(18), dp(15), dp(18), dp(15)); isClickable = true; isFocusable = true
            if (more != null) text = android.text.SpannableString("$s\n$more").apply { setSpan(android.text.style.RelativeSizeSpan(0.82f), s.length, length, 0); setSpan(android.text.style.ForegroundColorSpan(0xCCFFFFFF.toInt()), s.length, length, 0) }
            background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(if (main) 0xFFD42A50.toInt() else 0xFF26262C.toInt()) }
            accessibilityDelegate = object : View.AccessibilityDelegate() { override fun onInitializeAccessibilityNodeInfo(v: View, i: android.view.accessibility.AccessibilityNodeInfo) { super.onInitializeAccessibilityNodeInfo(v, i); i.className = "android.widget.Button" } }
            setOnClickListener { go() }
        }.also { list.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) }) }

        text(tr("Mod selamat", "Safe mode"), 30f, true)
        text(tr("Mouara tertutup sendiri dua kali semasa dibuka. Lagu, playlist dan akaun kau tidak disentuh.", "Mouara closed by itself twice while opening. Your songs, playlists and account are untouched."), 16f, tone = 0xFFC9C9D1.toInt())
        if (part != null) button(tr("Buka tanpa ${Safe.name(part)}", "Open without ${Safe.name(part)}"), tr("Ranap terakhir datang dari situ", "The last crash came from there"), true) { open(setOf(part)) }
        button(tr("Buka muzik sahaja", "Open the music only"), tr("Semua ciri tambahan dimatikan dahulu", "Every extra is switched off for now"), part == null) { open(Safe.Part.entries.toSet()) }
        update = button(tr("Semak versi baharu", "Look for a new version"), null) { onUpdate() }
        val old = SettingsDiary.before(System.currentTimeMillis())
        if (old != null) button(tr("Guna tetapan ${SettingsDiary.label(old)}", "Use the settings of ${SettingsDiary.label(old)}"), tr("Kemudian buka semula", "Then open again")) { if (SettingsDiary.restore(old)) open(emptySet()) }
        button(tr("Cuba buka seperti biasa", "Try to open as usual"), null) { open(emptySet()) }
        if (log.isNotBlank()) button(tr("Kongsi laporan ranap", "Share the crash report"), null) {
            runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, log.takeLast(30_000)), "Mouara")) }
        }
        text("Mouara ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", 13f, tone = 0xFF8E8E98.toInt()).gravity = Gravity.CENTER_HORIZONTAL

        val scroll = ScrollView(this).apply { setBackgroundColor(0xFF111114.toInt()); isFillViewport = true; clipToPadding = false; addView(list) }
        val m = dp(22)
        scroll.setPadding(m, dp(48), m, dp(32))
        scroll.setOnApplyWindowInsetsListener { v, i ->
            @Suppress("DEPRECATION") val (t, b) = if (android.os.Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let { it.top to it.bottom } else i.systemWindowInsetTop to i.systemWindowInsetBottom
            v.setPadding(m, t + dp(28), m, b + dp(20)); i
        }
        setContentView(scroll)
        watching = App.scope.launch { runCatching { Updater.state.collect { show(it) } } }
    }

    override fun onDestroy() { watching?.cancel(); super.onDestroy() }

    private fun show(s: Updater.State) {
        update.text = when (s) {
            Updater.State.Idle -> tr("Semak versi baharu", "Look for a new version"); Updater.State.Checking -> tr("Sedang semak…", "Looking…")
            Updater.State.Latest -> tr("Ini versi terkini. Ketik untuk buka laman Mouara", "This is the latest version. Tap for Mouara's website")
            is Updater.State.Available -> tr("Muat turun ${s.release.version}", "Download ${s.release.version}"); is Updater.State.Downloading -> tr("Memuat turun… ${(s.progress * 100).toInt()}%", "Downloading… ${(s.progress * 100).toInt()}%")
            is Updater.State.Ready -> tr("Pasang ${s.release.version}", "Install ${s.release.version}"); is Updater.State.Failed -> tr("Tak menjadi. Ketik untuk buka laman Mouara", "That failed. Tap for Mouara's website")
        }
    }

    private fun onUpdate() {
        when (val s = Updater.state.value) {
            Updater.State.Idle -> Updater.check(); is Updater.State.Available -> Updater.download(s.release)
            is Updater.State.Ready -> if (!Updater.canInstall()) Updater.askPermission() else if (!Updater.install(s)) site()
            Updater.State.Latest, is Updater.State.Failed -> site()
            else -> {}
        }
    }

    private fun site() { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Updater.SITE))) } }

    private fun open(off: Set<Safe.Part>) {
        Safe.retry(off); Safe.endOther(this)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)); finish()
    }
}
