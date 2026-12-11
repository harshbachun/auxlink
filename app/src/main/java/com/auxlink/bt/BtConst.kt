package com.auxlink.bt

import android.content.ComponentName
import java.util.UUID

/**
 * Hidden/@hide Bluetooth constants. A2DP Sink is not public API, but the framework
 * still accepts these raw values from regular apps (verified against AOSP android10 /
 * LineageOS 17.1 packages/apps/Bluetooth).
 */
object BtConst {
    const val PROFILE_A2DP_SINK = 11          // BluetoothProfile.A2DP_SINK (@hide)
    const val PROFILE_AVRCP_CONTROLLER = 12   // BluetoothProfile.AVRCP_CONTROLLER (@hide)

    const val ACTION_SINK_CONNECTION_STATE_CHANGED =
        "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED"
    const val ACTION_SINK_PLAYING_STATE_CHANGED =   // Android 11+ only
        "android.bluetooth.a2dp-sink.profile.action.PLAYING_STATE_CHANGED"

    const val BT_PACKAGE = "com.android.bluetooth"

    /** SDP UUID a phone looks for when deciding "this is a speaker / car stereo". */
    val UUID_AUDIO_SINK: UUID = UUID.fromString("0000110b-0000-1000-8000-00805f9b34fb")
    val UUID_AUDIO_SOURCE: UUID = UUID.fromString("0000110a-0000-1000-8000-00805f9b34fb")
    val UUID_AVRCP_CT: UUID = UUID.fromString("0000110f-0000-1000-8000-00805f9b34fb")

    /** Media browser services that front the AVRCP-controller media session, newest first. */
    val MEDIA_BROWSER_SERVICES = listOf(
        ComponentName(BT_PACKAGE, "com.android.bluetooth.avrcpcontroller.BluetoothMediaBrowserService"),
        ComponentName(BT_PACKAGE, "com.android.bluetooth.a2dpsink.mbs.A2dpMediaBrowserService"),
    )

    /** Service class names that indicate the ROM still ships the sink implementation. */
    val SINK_SERVICE_CLASSES = listOf(
        "com.android.bluetooth.a2dpsink.A2dpSinkService",
    )
    val AVRCP_CT_SERVICE_CLASSES = listOf(
        "com.android.bluetooth.avrcpcontroller.AvrcpControllerService",
    )
}
