package com.auxlink.data

import android.content.Context
import android.content.SharedPreferences

class Settings(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("auxlink", Context.MODE_PRIVATE)

    var deviceName: String
        get() = p.getString("device_name", DEFAULT_NAME) ?: DEFAULT_NAME
        set(v) = p.edit().putString("device_name", v).apply()

    /** Start the receiver service on boot / when the app is opened. */
    var autoStart: Boolean
        get() = p.getBoolean("auto_start", true)
        set(v) = p.edit().putBoolean("auto_start", v).apply()

    /** Turn Bluetooth on automatically if it is found off. */
    var forceBluetoothOn: Boolean
        get() = p.getBoolean("force_bt_on", true)
        set(v) = p.edit().putBoolean("force_bt_on", v).apply()

    /** Keep Huawei's media volume pinned so the car amp gets a strong line-level signal. */
    var pinVolume: Boolean
        get() = p.getBoolean("pin_volume", true)
        set(v) = p.edit().putBoolean("pin_volume", v).apply()

    /** Pinned media volume as a fraction of max (0..1). */
    var pinnedVolume: Float
        get() = p.getFloat("pinned_volume", 0.85f)
        set(v) = p.edit().putFloat("pinned_volume", v.coerceIn(0f, 1f)).apply()

    /** Ask the Bluetooth stack to start playback (audio focus) as soon as a source connects. */
    var autoPlayOnConnect: Boolean
        get() = p.getBoolean("auto_play", true)
        set(v) = p.edit().putBoolean("auto_play", v).apply()

    var lastSourceAddress: String?
        get() = p.getString("last_source", null)
        set(v) = p.edit().putString("last_source", v).apply()

    var lastSourceName: String?
        get() = p.getString("last_source_name", null)
        set(v) = p.edit().putString("last_source_name", v).apply()

    companion object {
        const val DEFAULT_NAME = "NISSAN MARCH"
    }
}
