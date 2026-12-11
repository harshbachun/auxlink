package com.auxlink.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.auxlink.data.EventLog
import com.auxlink.data.ReceiverState
import com.auxlink.data.Settings
import kotlin.math.roundToInt

/** Watches the 3.5 mm jack (AUX), charging state, battery temperature and media volume. */
class AuxMonitor(private val context: Context, private val settings: Settings) {

    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private var lastAux: Boolean? = null
    private var lastCharging: Boolean? = null

    private val wiredTypes = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG,
        AudioDeviceInfo.TYPE_AUX_LINE,
    )

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = refreshAux()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = refreshAux()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_BATTERY_CHANGED -> onBattery(i)
                VOLUME_CHANGED -> refreshVolume()
            }
        }
    }

    fun start() {
        am.registerAudioDeviceCallback(deviceCallback, main)
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(VOLUME_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
        refreshAux()
        refreshVolume()
    }

    fun stop() {
        runCatching { am.unregisterAudioDeviceCallback(deviceCallback) }
        runCatching { context.unregisterReceiver(receiver) }
    }

    private fun refreshAux() {
        val out = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in wiredTypes }
        val connected = out != null
        val label = when (out?.type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "3.5MM (TRRS)"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "3.5MM AUX"
            AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_AUX_LINE -> "LINE OUT"
            else -> "SPEAKER"
        }
        ReceiverState.update { it.copy(auxConnected = connected, auxLabel = label) }
        if (lastAux != connected) {
            EventLog.log("AUX", if (connected) "AUX cable plugged ($label)" else "AUX cable unplugged — audio would go to speaker")
            lastAux = connected
            if (connected) pinVolumeIfEnabled()
        }
    }

    /** Applied on plug-in / source connect only, so it never fights the iPhone's own volume keys. */
    fun pinVolumeIfEnabled() {
        if (!settings.pinVolume) return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val target = (max * settings.pinnedVolume).roundToInt().coerceIn(1, max)
        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) != target) {
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
            EventLog.log("AUX", "media volume set to $target/$max")
        }
        refreshVolume()
    }

    fun nudgeVolume(delta: Int) {
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC,
            if (delta > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        refreshVolume()
        val st = ReceiverState.status.value
        if (st.musicVolumeMax > 0) settings.pinnedVolume = st.musicVolume.toFloat() / st.musicVolumeMax
    }

    private fun refreshVolume() {
        ReceiverState.update {
            it.copy(
                musicVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC),
                musicVolumeMax = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC),
            )
        }
    }

    private fun onBattery(i: Intent) {
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val charging = plugged != 0 || status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val tempC = if (temp == Int.MIN_VALUE) Float.NaN else temp / 10f
        ReceiverState.update {
            it.copy(charging = charging, batteryPct = level * 100 / scale, batteryTempC = tempC)
        }
        if (lastCharging != charging) {
            EventLog.log("PWR", if (charging) "external power connected" else "running on battery")
            lastCharging = charging
        }
        if (!tempC.isNaN() && tempC >= 45f) EventLog.log("PWR", "battery hot: ${tempC}°C")
    }

    companion object {
        private const val VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    }
}
