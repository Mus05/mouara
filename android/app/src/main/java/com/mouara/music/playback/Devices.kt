package com.mouara.music.playback

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.io.File

/** Headphones, speakers and cars: music that starts with them, and a volume for each. */
object Devices {
    private val worth = listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, 26 /* BLE headset */, 27 /* BLE speaker */, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)

    /** The device music comes out of, as a name that stays the same. Commas and "=" would break the list it is kept in. */
    internal fun key(all: List<Pair<Int, String>>): String? {
        val d = worth.firstNotNullOfOrNull { t -> all.firstOrNull { it.first == t } } ?: return null
        return when (d.first) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "speaker"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wire"
            else -> "${d.first}:" + d.second.filter { it.isLetterOrDigit() || it == ' ' }.take(30)
        }
    }

    private var ears: AudioDeviceCallback? = null
    private var knob: BroadcastReceiver? = null
    private var at: String? = null
    /** Changing the device makes Android move the volume by itself; that is not the listener's hand. */
    private var settled = 0L

    fun attach(ctx: Context) {
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        fun here() = runCatching { key(am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type to it.productName?.toString().orEmpty() }) }.getOrNull()
        fun look() {
            val k = here(); if (k == at) return
            SoundShot.moved(at ?: com.mouara.music.core.Opt.lastDevice.value, k); at = k; com.mouara.music.core.Profiles.deviceNow.value = k; com.mouara.music.core.Profiles.check(k); settled = android.os.SystemClock.elapsedRealtime() + 2500
            Handler(Looper.getMainLooper()).postDelayed({ limit(ctx) }, 1000)
            if (!Ways.deviceVolume.value || k == null) return
            val v = Ways.volumeOf(k) ?: return
            Handler(Looper.getMainLooper()).postDelayed({ if (at == k) runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, v.coerceIn(0, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)), 0) } }, 900)
        }
        at = here(); SoundShot.moved(com.mouara.music.core.Opt.lastDevice.value, at); com.mouara.music.core.Profiles.deviceNow.value = at; com.mouara.music.core.Profiles.check(at)
        ears = object : AudioDeviceCallback() { override fun onAudioDevicesAdded(a: Array<out AudioDeviceInfo>?) = look(); override fun onAudioDevicesRemoved(r: Array<out AudioDeviceInfo>?) = look() }
            .also { e -> runCatching { am.registerAudioDeviceCallback(e, Handler(Looper.getMainLooper())) } }
        knob = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { limit(ctx); val k = at; if (Ways.deviceVolume.value && k != null && android.os.SystemClock.elapsedRealtime() > settled) Ways.keepVolume(k, am.getStreamVolume(AudioManager.STREAM_MUSIC)) }
        }.also { runCatching { ContextCompat.registerReceiver(ctx, it, IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_NOT_EXPORTED) } }
    }

    /** The loudest step of [max] that is allowed; null when there is no limit for this device. */
    internal fun most(max: Int, cap: Int, onlyWorn: Boolean, device: String?): Int? = if (cap >= 100 || (onlyWorn && (device == null || device == "speaker"))) null else (max * cap / 100f).let { Math.round(it) }.coerceAtLeast(1)
    /** Turns the phone down to the limit, but only while Mouara itself plays. */
    fun limit(ctx: Context) {
        if (!NowPlaying.playing.value) return
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        val most = most(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), com.mouara.music.core.Opt.volumeCap.value, com.mouara.music.core.Opt.capWorn.value, at) ?: return
        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) > most) runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, most, 0) }
    }

    fun detach(ctx: Context) {
        ears?.let { e -> runCatching { ctx.getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(e) } }; knob?.let { runCatching { ctx.unregisterReceiver(it) } }
        ears = null; knob = null
    }

    val permission: String? get() = if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_CONNECT else null
    fun mayAsk(ctx: Context) = permission?.let { ContextCompat.checkSelfPermission(ctx, it) == PackageManager.PERMISSION_GRANTED } ?: true

    /** Paired devices: address to name. */
    @SuppressLint("MissingPermission")
    fun paired(ctx: Context): List<Pair<String, String>> = if (!mayAsk(ctx)) emptyList() else runCatching { ctx.getSystemService(BluetoothManager::class.java).adapter?.bondedDevices.orEmpty().map { it.address to (it.name ?: it.address) }.sortedBy { it.second.lowercase() } }.getOrDefault(emptyList())
    fun chosen(): Set<String> = Ways.btDevices.value.split(',').filter { it.isNotBlank() }.toSet()
}

/** One of the chosen Bluetooth devices has connected: the last queue goes on. */
class BluetoothReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action != BluetoothDevice.ACTION_ACL_CONNECTED || (!Ways.btPlay.value && com.mouara.music.drive.DrivePrefs.autoOn.value.isBlank())) return
        val d = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java) else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        com.mouara.music.drive.AutoDrive.connected(ctx, d?.address)
        if (!Ways.btPlay.value || d?.address !in Devices.chosen() || NowPlaying.playing.value) return
        // Nothing to go on with: starting would only show an empty notification.
        if (PlaybackService.instance == null && !File(ctx.filesDir, "queue.json").exists()) return
        runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, PlaybackService::class.java).setAction(PlaybackService.ACTION_CONNECTED)) }
    }
}
