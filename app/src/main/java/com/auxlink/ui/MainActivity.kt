package com.auxlink.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.auxlink.audio.LevelMeter
import com.auxlink.audio.TestTone
import com.auxlink.bt.SinkProbe
import com.auxlink.data.EventLog
import com.auxlink.data.ReceiverState
import com.auxlink.data.Settings
import com.auxlink.service.ReceiverService
import com.auxlink.ui.screens.Deck
import com.auxlink.ui.screens.DeckActions
import com.auxlink.ui.screens.DeckModel
import com.auxlink.ui.screens.DiagPanel
import com.auxlink.ui.screens.InfoPanel
import com.auxlink.ui.screens.Panel
import com.auxlink.ui.screens.SystemActions
import com.auxlink.ui.screens.SystemModel
import com.auxlink.ui.screens.SystemPanel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private lateinit var settings: Settings
    private var panel by mutableStateOf(Panel.NONE)
    private var meterOn by mutableStateOf(false)
    private var toneActive by mutableStateOf(false)
    private var settingsRev by mutableLongStateOf(0L)
    private var discoverSeconds = 300

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
            EventLog.log("UI", "permissions: " + res.entries.joinToString { "${it.key.substringAfterLast('.')}=${it.value}" })
            if (settings.autoStart || ReceiverState.status.value.serviceRunning) ReceiverService.start(this)
            if (res[Manifest.permission.RECORD_AUDIO] == true) startMeter()
        }

    private val discoverLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            // resultCode == granted duration in seconds, or RESULT_CANCELED (0)
            if (r.resultCode > 0) {
                EventLog.log("BT", "visible for ${r.resultCode}s as \"${ReceiverState.status.value.adapterName}\"")
                ReceiverService.sink?.markDiscoverable(r.resultCode)
            } else EventLog.log("BT", "discoverable request declined")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }

        requestNeededPermissions()
        if (settings.autoStart) ReceiverService.start(this)
        lifecycleScope.launch { if (ReceiverState.probe.value == null) ReceiverState.setProbe(SinkProbe.run(this@MainActivity)) }

        setContent {
            val status by ReceiverState.status.collectAsStateWithLifecycle()
            val probe by ReceiverState.probe.collectAsStateWithLifecycle()
            val levels by LevelMeter.levels.collectAsStateWithLifecycle()
            val history by LevelMeter.history.collectAsStateWithLifecycle()
            var now by androidx.compose.runtime.remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }
            @Suppress("UNUSED_EXPRESSION") settingsRev

            Deck(
                DeckModel(status, levels, history, meterOn, toneActive, settings.autoStart, now, panel),
                deckActions,
            ) { p ->
                when (p) {
                    Panel.SYSTEM -> {
                        @Suppress("UNUSED_EXPRESSION") settingsRev
                        SystemPanel(systemModel(status.serviceRunning), systemActions)
                    }
                    Panel.DIAG -> DiagPanel(probe, status, ::shareReport, ::reprobe)
                    Panel.INFO -> InfoPanel()
                    Panel.NONE -> {}
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (meterOn) startMeter()
    }

    override fun onPause() {
        super.onPause()
        LevelMeter.stop()
    }

    // ---- Actions ----------------------------------------------------------------------------

    private val deckActions = object : DeckActions {
        override fun playPause() { sinkOrStart()?.togglePlay() }
        override fun stopPlayback() { sinkOrStart()?.pause() }
        override fun next() { sinkOrStart()?.next() }
        override fun previous() { sinkOrStart()?.previous() }
        override fun pair() = requestDiscoverable()
        override fun volume(delta: Int) {
            ReceiverService.auxRef?.nudgeVolume(delta) ?: run {
                val am = getSystemService(AUDIO_SERVICE) as android.media.AudioManager
                am.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC,
                    if (delta > 0) android.media.AudioManager.ADJUST_RAISE else android.media.AudioManager.ADJUST_LOWER, 0)
            }
        }
        override fun testTone() {
            if (toneActive) return
            toneActive = true
            EventLog.log("AUX", "test tone: LEFT then RIGHT")
            TestTone.play(this@MainActivity) { runOnUiThread { toneActive = false } }
        }
        override fun reprobe() = this@MainActivity.reprobe()
        override fun toggleMeter() {
            meterOn = !meterOn
            if (meterOn) startMeter() else LevelMeter.stop()
        }
        override fun toggleAutoStart() {
            settings.autoStart = !settings.autoStart
            settingsRev++
            EventLog.log("UI", "auto-start ${if (settings.autoStart) "on" else "off"}")
        }
        override fun showPanel(p: Panel) { panel = p }
    }

    private val systemActions = object : SystemActions {
        override fun rename(name: String) {
            if (name.isBlank()) return
            settings.deviceName = name
            ReceiverService.sink?.applyName(name)
            settingsRev++
        }
        override fun setAutoStart(v: Boolean) { settings.autoStart = v; settingsRev++ }
        override fun setForceBt(v: Boolean) { settings.forceBluetoothOn = v; settingsRev++ }
        override fun setPinVolume(v: Boolean) { settings.pinVolume = v; settingsRev++ }
        override fun setAutoPlay(v: Boolean) { settings.autoPlayOnConnect = v; settingsRev++ }
        @SuppressLint("BatteryLife")
        override fun openBatterySettings() {
            val pm = getSystemService(PowerManager::class.java)
            val i = if (!pm.isIgnoringBatteryOptimizations(packageName))
                Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            else Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            launchSafely(i)
        }
        override fun openHuaweiLaunchManager() {
            // EMUI "App launch" (manage manually: auto-launch, secondary launch, run in background).
            val candidates = listOf(
                ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
                ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
            )
            for (c in candidates) if (launchSafely(Intent().setComponent(c), quiet = true)) return
            launchSafely(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        override fun openBluetoothSettings() { launchSafely(Intent(AndroidSettings.ACTION_BLUETOOTH_SETTINGS)) }
        override fun toggleService() {
            if (ReceiverState.status.value.serviceRunning) ReceiverService.stop(this@MainActivity)
            else ReceiverService.start(this@MainActivity)
        }
    }

    private fun systemModel(running: Boolean) = SystemModel(
        deviceName = settings.deviceName,
        autoStart = settings.autoStart,
        forceBt = settings.forceBluetoothOn,
        pinVolume = settings.pinVolume,
        pinnedPct = (settings.pinnedVolume * 100).roundToInt(),
        autoPlay = settings.autoPlayOnConnect,
        batteryExempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName),
        serviceRunning = running,
    )

    private fun sinkOrStart() = ReceiverService.sink ?: run { ReceiverService.start(this); null }

    private fun requestDiscoverable() {
        if (!hasBtConnect()) { requestNeededPermissions(); return }
        val sink = sinkOrStart()
        val i = sink?.discoverableIntent(discoverSeconds)
            ?: Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
                .putExtra(android.bluetooth.BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, discoverSeconds)
        try { discoverLauncher.launch(i) } catch (e: ActivityNotFoundException) { EventLog.log("BT", "no discoverable dialog") }
    }

    private fun reprobe() {
        lifecycleScope.launch {
            val r = SinkProbe.run(this@MainActivity)
            ReceiverState.setProbe(r)
            EventLog.log("PROBE", r.verdict.label)
        }
    }

    private fun shareReport() {
        val text = buildString {
            append(ReceiverState.probe.value?.asText() ?: "no probe yet\n")
            appendLine()
            appendLine("---- events ----")
            append(EventLog.persistedText().takeLast(20_000))
        }
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "AuxLink diagnostics")
            .putExtra(Intent.EXTRA_TEXT, text)
        launchSafely(Intent.createChooser(send, "Share AuxLink report"))
    }

    private fun startMeter() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            return
        }
        LevelMeter.start()
        if (!LevelMeter.available.value) EventLog.log("UI", "level meter unavailable on this ROM")
    }

    private fun hasBtConnect() = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun requestNeededPermissions() {
        val want = buildList {
            if (Build.VERSION.SDK_INT >= 31) { add(Manifest.permission.BLUETOOTH_CONNECT); add(Manifest.permission.BLUETOOTH_ADVERTISE) }
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (want.isNotEmpty()) permissionLauncher.launch(want.toTypedArray())
    }

    private fun launchSafely(i: Intent, quiet: Boolean = false): Boolean = try {
        startActivity(i); true
    } catch (e: Exception) {
        if (!quiet) EventLog.log("UI", "cannot open ${i.action ?: i.component?.shortClassName}: ${e.javaClass.simpleName}")
        false
    }
}
