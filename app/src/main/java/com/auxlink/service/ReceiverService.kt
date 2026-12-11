package com.auxlink.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.auxlink.R
import com.auxlink.audio.AuxMonitor
import com.auxlink.bt.SinkController
import com.auxlink.bt.SinkProbe
import com.auxlink.data.EventLog
import com.auxlink.data.ReceiverState
import com.auxlink.data.Settings
import com.auxlink.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Long-running coordinator. The Bluetooth stack (system process) does the actual decoding and
 * playback, so audio keeps flowing even if Huawei's power manager kills this service; the
 * service exists to keep BT on/named, reconnect, take audio focus and keep a log.
 */
class ReceiverService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var settings: Settings
    private lateinit var aux: AuxMonitor

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        createChannel(this)
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification("Starting…"),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
        )
        sink = SinkController(this, settings).also { it.start() }
        aux = AuxMonitor(this, settings).also { it.start() }
        auxRef = aux
        ReceiverState.update { it.copy(serviceRunning = true) }
        EventLog.log("SVC", "receiver service started")
        scope.launch { ReceiverState.setProbe(SinkProbe.run(this@ReceiverService)) }
        scope.launch {
            ReceiverState.status
                .map { notifText(it) }
                .distinctUntilChanged()
                .collect { txt ->
                    getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification(txt))
                }
        }
        scope.launch {
            ReceiverState.status.map { it.source?.address }.distinctUntilChanged().collect { addr ->
                if (addr != null) aux.pinVolumeIfEnabled()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> sink?.togglePlay()
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        EventLog.log("SVC", "receiver service stopped")
        sink?.stop(); sink = null
        aux.stop(); auxRef = null
        scope.cancel()
        ReceiverState.update { it.copy(serviceRunning = false) }
        super.onDestroy()
    }

    private fun notifText(s: com.auxlink.data.ReceiverStatus): String = when {
        !s.btEnabled -> "Bluetooth is off"
        s.source != null && s.streaming -> "Playing from ${s.source.name}" + if (s.auxConnected) " → AUX" else " → SPEAKER (no AUX)"
        s.source != null -> "Connected: ${s.source.name}"
        else -> "Waiting as \"${s.adapterName}\" · ${s.verdict.label.lowercase()}"
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pp = PendingIntent.getService(
            this, 1, Intent(this, ReceiverService::class.java).setAction(ACTION_PLAY_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_auxlink)
            .setContentTitle("AuxLink")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Play / Pause", pp)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL = "receiver"
        private const val NOTIF_ID = 7
        const val ACTION_PLAY_PAUSE = "com.auxlink.PLAY_PAUSE"
        const val ACTION_STOP = "com.auxlink.STOP"

        /** Live handles for the UI (null when the service isn't running). */
        @Volatile var sink: SinkController? = null
            private set
        @Volatile var auxRef: AuxMonitor? = null
            private set

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ReceiverService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ReceiverService::class.java))
        }

        fun createChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Receiver status", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }
}
