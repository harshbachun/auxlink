package com.auxlink.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.auxlink.data.EventLog
import com.auxlink.data.Settings

/** Starts the receiver after boot / app update, and when external power appears (car ignition). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Settings(context).autoStart) return
        EventLog.init(context)
        EventLog.log("BOOT", "auto-start on ${intent.action?.substringAfterLast('.')}")
        runCatching { ReceiverService.start(context) }
            .onFailure { EventLog.log("BOOT", "start failed: ${it.javaClass.simpleName}") }
    }
}
