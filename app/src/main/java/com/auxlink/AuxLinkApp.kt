package com.auxlink

import android.app.Application
import com.auxlink.data.EventLog
import com.auxlink.service.ReceiverService

class AuxLinkApp : Application() {
    override fun onCreate() {
        super.onCreate()
        EventLog.init(this)
        ReceiverService.createChannel(this)
    }
}
