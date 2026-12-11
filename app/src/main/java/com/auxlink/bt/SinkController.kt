package com.auxlink.bt

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.auxlink.data.AudioFormatInfo
import com.auxlink.data.EventLog
import com.auxlink.data.ReceiverState
import com.auxlink.data.Settings
import com.auxlink.data.SourceDevice

/**
 * Drives the system Bluetooth stack's A2DP-sink role. The audio itself is decoded and played
 * inside com.android.bluetooth (it creates its own AudioTrack on STREAM_MUSIC, which Android
 * routes to the 3.5 mm jack when a cable is plugged in). This class only:
 *  - keeps the adapter on and named,
 *  - tracks the connected source (iPhone),
 *  - nudges the stack to take audio focus (otherwise Android 9/10 stays silent),
 *  - re-connects to the last source.
 */
@SuppressLint("MissingPermission")
class SinkController(private val context: Context, private val settings: Settings) {

    private val main = Handler(Looper.getMainLooper())
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private var sinkProxy: BluetoothProfile? = null
    private var browser: MediaBrowserCompat? = null
    private var controller: MediaControllerCompat? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        val f = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_SCAN_MODE_CHANGED)
            addAction(BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BtConst.ACTION_SINK_CONNECTION_STATE_CHANGED)
            addAction(BtConst.ACTION_SINK_PLAYING_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, f, ContextCompat.RECEIVER_EXPORTED)
        onAdapterState(adapter?.state ?: BluetoothAdapter.STATE_OFF)
        main.postDelayed(poll, 2000)
    }

    fun stop() {
        if (!started) return
        started = false
        main.removeCallbacksAndMessages(null)
        runCatching { context.unregisterReceiver(receiver) }
        disconnectBrowser()
        sinkProxy?.let { p -> runCatching { adapter?.closeProfileProxy(BtConst.PROFILE_A2DP_SINK, p) } }
        sinkProxy = null
    }

    // ---- Adapter ---------------------------------------------------------------------------

    private fun onAdapterState(state: Int) {
        val on = state == BluetoothAdapter.STATE_ON
        ReceiverState.update { it.copy(btEnabled = on, adapterName = safeName()) }
        when (state) {
            BluetoothAdapter.STATE_ON -> {
                EventLog.log("BT", "adapter on")
                applyName()
                bindSink()
                refreshScanMode()
                refreshBonded()
                main.postDelayed({ reconnectLast() }, 3000)
            }
            BluetoothAdapter.STATE_OFF -> {
                EventLog.log("BT", "adapter off")
                sinkProxy = null
                ReceiverState.update { it.copy(source = null, streaming = false) }
                if (settings.forceBluetoothOn) ensureEnabled()
            }
        }
    }

    @Suppress("DEPRECATION")
    fun ensureEnabled() {
        val a = adapter ?: return
        if (!a.isEnabled) {
            // Works silently on Android <= 12 (the P30 Lite is Android 10).
            val ok = runCatching { a.enable() }.getOrDefault(false)
            EventLog.log("BT", "enable() -> $ok")
        }
    }

    private fun safeName(): String = runCatching { adapter?.name }.getOrNull() ?: ""

    fun applyName(name: String = settings.deviceName) {
        val a = adapter ?: return
        if (!a.isEnabled || name.isBlank()) return
        if (safeName() != name) {
            val ok = runCatching { a.setName(name) }.getOrDefault(false)
            EventLog.log("BT", "setName(\"$name\") -> $ok")
        }
    }

    private fun refreshScanMode() {
        val mode = runCatching { adapter?.scanMode }.getOrNull()
        val disc = mode == BluetoothAdapter.SCAN_MODE_CONNECTABLE_DISCOVERABLE
        ReceiverState.update { it.copy(discoverable = disc, discoverableUntil = if (disc) it.discoverableUntil else 0L) }
    }

    private fun refreshBonded() {
        val n = runCatching { adapter?.bondedDevices?.size }.getOrNull() ?: 0
        ReceiverState.update { it.copy(pairedSources = n) }
    }

    // ---- Sink profile ----------------------------------------------------------------------

    private fun bindSink() {
        val a = adapter ?: return
        if (sinkProxy != null) return
        val ok = runCatching {
            a.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    sinkProxy = proxy
                    EventLog.log("SINK", "A2DP sink profile bound")
                    syncConnected()
                }
                override fun onServiceDisconnected(profile: Int) {
                    sinkProxy = null
                    EventLog.log("SINK", "A2DP sink profile unbound")
                }
            }, BtConst.PROFILE_A2DP_SINK)
        }.getOrDefault(false)
        if (!ok) EventLog.log("SINK", "getProfileProxy(A2DP_SINK) refused — sink not enabled in this ROM")
    }

    private fun syncConnected() {
        val dev = runCatching { sinkProxy?.connectedDevices?.firstOrNull() }.getOrNull()
        onSinkDevice(dev, if (dev != null) BluetoothProfile.STATE_CONNECTED else BluetoothProfile.STATE_DISCONNECTED)
    }

    private fun onSinkDevice(dev: BluetoothDevice?, state: Int) {
        when (state) {
            BluetoothProfile.STATE_CONNECTED -> if (dev != null) {
                val name = runCatching { dev.name }.getOrNull() ?: dev.address
                val already = ReceiverState.status.value.source?.address == dev.address
                if (!already) EventLog.log("SINK", "source connected: $name")
                settings.lastSourceAddress = dev.address
                settings.lastSourceName = name
                ReceiverState.update {
                    it.copy(
                        source = SourceDevice(name, dev.address),
                        connectedSince = if (already) it.connectedSince else System.currentTimeMillis(),
                        format = readAudioConfig(dev) ?: it.format,
                    )
                }
                if (!already) {
                    connectBrowser()
                    if (settings.autoPlayOnConnect) main.postDelayed({ requestPlay() }, 1500)
                }
            }
            BluetoothProfile.STATE_DISCONNECTED -> {
                if (ReceiverState.status.value.source != null) EventLog.log("SINK", "source disconnected")
                ReceiverState.update { it.copy(source = null, streaming = false, connectedSince = 0L) }
                disconnectBrowser()
            }
        }
    }

    /** Hidden BluetoothA2dpSink.getAudioConfig(device) -> BluetoothAudioConfig(sampleRate, channelConfig, fmt). */
    private fun readAudioConfig(dev: BluetoothDevice): AudioFormatInfo? = runCatching {
        val p = sinkProxy ?: return null
        val cfg = p.javaClass.getMethod("getAudioConfig", BluetoothDevice::class.java).invoke(p, dev) ?: return null
        val rate = cfg.javaClass.getMethod("getSampleRate").invoke(cfg) as Int
        val chCfg = cfg.javaClass.getMethod("getChannelConfig").invoke(cfg) as Int
        AudioFormatInfo(rate, if (chCfg == android.media.AudioFormat.CHANNEL_IN_MONO) 1 else 2)
    }.getOrNull()

    /** Hidden BluetoothA2dpSink.isA2dpPlaying(device). */
    private fun isPlaying(dev: BluetoothDevice): Boolean? = runCatching {
        val p = sinkProxy ?: return null
        p.javaClass.getMethod("isA2dpPlaying", BluetoothDevice::class.java).invoke(p, dev) as Boolean
    }.getOrNull()

    /** Ask the sink to (re)connect to the last iPhone. The iPhone normally does this itself. */
    fun reconnectLast() {
        val addr = settings.lastSourceAddress ?: return
        val p = sinkProxy ?: return
        if (ReceiverState.status.value.source != null) return
        val dev = runCatching { adapter?.getRemoteDevice(addr) }.getOrNull() ?: return
        if (dev.bondState != BluetoothDevice.BOND_BONDED) return
        val ok = runCatching {
            p.javaClass.getMethod("connect", BluetoothDevice::class.java).invoke(p, dev) as Boolean
        }.getOrElse { EventLog.log("SINK", "connect() not callable: ${it.javaClass.simpleName}"); false }
        EventLog.log("SINK", "reconnect ${settings.lastSourceName ?: addr} -> $ok")
    }

    // ---- Audio focus / transport via the stack's own media session --------------------------

    private fun connectBrowser() {
        if (browser?.isConnected == true) return
        disconnectBrowser()
        tryBrowser(0)
    }

    private fun tryBrowser(i: Int) {
        val comp: ComponentName = BtConst.MEDIA_BROWSER_SERVICES.getOrNull(i) ?: run {
            EventLog.log("AVRCP", "no media browser service reachable; using media keys")
            return
        }
        val b = MediaBrowserCompat(context, comp, object : MediaBrowserCompat.ConnectionCallback() {
            override fun onConnected() {
                val br = browser ?: return
                controller = runCatching { MediaControllerCompat(context, br.sessionToken) }.getOrNull()
                EventLog.log("AVRCP", "media session attached (${comp.shortClassName})")
            }
            override fun onConnectionFailed() {
                browser = null
                tryBrowser(i + 1)
            }
            override fun onConnectionSuspended() { controller = null }
        }, null)
        browser = b
        runCatching { b.connect() }.onFailure { browser = null; tryBrowser(i + 1) }
    }

    private fun disconnectBrowser() {
        runCatching { browser?.disconnect() }
        browser = null
        controller = null
    }

    /**
     * On Android 9/10 the sink only renders audio after com.android.bluetooth holds audio focus,
     * and (unless a2dp_sink_automatically_request_audio_focus is set) it only requests focus when
     * its media session receives play/prepare. So we press "play" on *its* session.
     */
    fun requestPlay() {
        val c = controller
        if (c != null) {
            runCatching { c.transportControls.prepare(); c.transportControls.play() }
            EventLog.log("AVRCP", "play via media session")
        } else {
            sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
            EventLog.log("AVRCP", "play via media key")
        }
    }

    fun pause() = transport({ it.pause() }, KeyEvent.KEYCODE_MEDIA_PAUSE)
    fun next() = transport({ it.skipToNext() }, KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous() = transport({ it.skipToPrevious() }, KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    fun togglePlay() {
        val st = controller?.playbackState?.state
        if (st == PlaybackStateCompat.STATE_PLAYING || ReceiverState.status.value.streaming) pause() else requestPlay()
    }

    private fun transport(op: (MediaControllerCompat.TransportControls) -> Unit, key: Int) {
        val c = controller
        if (c != null) runCatching { op(c.transportControls) } else sendMediaKey(key)
    }

    private fun sendMediaKey(code: Int) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    // ---- Discoverability --------------------------------------------------------------------

    /** Returns an intent the activity must launch; Android shows a confirmation dialog. */
    fun discoverableIntent(seconds: Int = 300): Intent =
        Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, seconds)

    fun markDiscoverable(seconds: Int) {
        ReceiverState.update { it.copy(discoverableUntil = System.currentTimeMillis() + seconds * 1000L) }
        refreshScanMode()
    }

    // ---- Polling (state that has no broadcast on Android 10) --------------------------------

    private val poll = object : Runnable {
        override fun run() {
            val src = ReceiverState.status.value.source
            if (src != null) {
                val dev = runCatching { adapter?.getRemoteDevice(src.address) }.getOrNull()
                val playing = dev?.let { isPlaying(it) }
                if (playing != null && playing != ReceiverState.status.value.streaming) {
                    EventLog.log("SINK", if (playing) "stream started" else "stream stopped")
                    ReceiverState.update { it.copy(streaming = playing, format = readAudioConfig(dev) ?: it.format) }
                }
            } else if (sinkProxy != null) {
                syncConnected()
            }
            refreshScanMode()
            if (started) main.postDelayed(this, 2000)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED ->
                    onAdapterState(i.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.STATE_OFF))
                BluetoothAdapter.ACTION_SCAN_MODE_CHANGED -> refreshScanMode()
                BluetoothAdapter.ACTION_LOCAL_NAME_CHANGED ->
                    ReceiverState.update { it.copy(adapterName = safeName()) }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val d = i.device()
                    val s = i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)
                    if (s == BluetoothDevice.BOND_BONDED) EventLog.log("BT", "paired: ${d?.name ?: d?.address}")
                    refreshBonded()
                }
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val d = i.device()
                    EventLog.log("BT", "link up: ${runCatching { d?.name }.getOrNull() ?: d?.address}")
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val d = i.device()
                    EventLog.log("BT", "link down: ${runCatching { d?.name }.getOrNull() ?: d?.address}")
                }
                BtConst.ACTION_SINK_CONNECTION_STATE_CHANGED ->
                    onSinkDevice(i.device(), i.getIntExtra(BluetoothProfile.EXTRA_STATE, -1))
                BtConst.ACTION_SINK_PLAYING_STATE_CHANGED -> {
                    val playing = i.getIntExtra(BluetoothProfile.EXTRA_STATE, -1) == 10 // STATE_PLAYING
                    ReceiverState.update { it.copy(streaming = playing) }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun Intent.device(): BluetoothDevice? = getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
}
