package com.auxlink.bt

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Overall verdict of whether this ROM can act as an A2DP receiver right now. */
enum class SinkVerdict(val label: String) {
    READY("SINK READY"),
    DISABLED("SINK PRESENT BUT DISABLED"),
    ABSENT("SINK NOT IN ROM"),
    BT_OFF("BLUETOOTH OFF"),
    UNKNOWN("UNKNOWN"),
}

data class ProbeLine(val key: String, val value: String, val ok: Boolean?)

data class ProbeReport(
    val verdict: SinkVerdict,
    val lines: List<ProbeLine>,
    val timestamp: Long = System.currentTimeMillis(),
) {
    fun asText(): String = buildString {
        appendLine("AuxLink sink probe — ${java.util.Date(timestamp)}")
        appendLine("VERDICT: ${verdict.label}")
        lines.forEach { l ->
            val mark = when (l.ok) { true -> "[ok]"; false -> "[!!]"; null -> "[..]" }
            appendLine("$mark ${l.key}: ${l.value}")
        }
    }
}

/**
 * Non-root capability probe. Everything here is readable by a normal app on Android 9/10:
 *  - reads com.android.bluetooth's own resource flags (profile_supported_a2dp_sink etc.)
 *  - lists the Bluetooth app's declared services
 *  - binds the hidden A2DP_SINK profile proxy
 *  - reads the UUIDs the local adapter advertises over SDP
 */
object SinkProbe {

    suspend fun run(context: Context): ProbeReport {
        val lines = mutableListOf<ProbeLine>()
        val pm = context.packageManager

        lines += ProbeLine("Device", "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})", null)
        lines += ProbeLine("Android", "${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}", null)
        lines += ProbeLine("Build", Build.DISPLAY, null)
        sysProp("ro.build.version.emui").takeIf { it.isNotBlank() }?.let {
            lines += ProbeLine("EMUI", it, null)
        }

        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null) {
            lines += ProbeLine("Bluetooth adapter", "none", false)
            return ProbeReport(SinkVerdict.ABSENT, lines)
        }
        val btOn = runCatching { adapter.isEnabled }.getOrDefault(false)
        lines += ProbeLine("Bluetooth", if (btOn) "on" else "off", btOn)
        runCatching { adapter.name }.getOrNull()?.let { lines += ProbeLine("Adapter name", it, null) }

        // 1. Resource flags inside the system Bluetooth app.
        val res = runCatching { pm.getResourcesForApplication(BtConst.BT_PACKAGE) }.getOrNull()
        fun flag(name: String): Boolean? {
            val r = res ?: return null
            val id = r.getIdentifier(name, "bool", BtConst.BT_PACKAGE)
            return if (id == 0) null else runCatching { r.getBoolean(id) }.getOrNull()
        }
        val fSink = flag("profile_supported_a2dp_sink")
        val fSrc = flag("profile_supported_a2dp")
        val fAvrcpCt = flag("profile_supported_avrcp_controller")
        val fFocus = flag("a2dp_sink_automatically_request_audio_focus")
        lines += ProbeLine("res profile_supported_a2dp_sink", fSink.fmt(), fSink)
        lines += ProbeLine("res profile_supported_avrcp_controller", fAvrcpCt.fmt(), fAvrcpCt)
        lines += ProbeLine("res profile_supported_a2dp (source)", fSrc.fmt(), null)
        lines += ProbeLine("res a2dp_sink_automatically_request_audio_focus", fFocus.fmt(), null)

        // 2. Sysprops used by Android 13+ stacks (informational on Android 9/10).
        val propSink = sysProp("bluetooth.profile.a2dp.sink.enabled")
        if (propSink.isNotBlank()) lines += ProbeLine("prop bluetooth.profile.a2dp.sink.enabled", propSink, propSink == "true")

        // 3. Does the ROM even ship the sink service class?
        val services = runCatching {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(BtConst.BT_PACKAGE, PackageManager.GET_SERVICES or PackageManager.MATCH_DISABLED_COMPONENTS)
                .services?.map { it.name to it.enabled } ?: emptyList()
        }.getOrDefault(emptyList())
        val sinkSvc = services.firstOrNull { it.first in BtConst.SINK_SERVICE_CLASSES }
        val ctSvc = services.firstOrNull { it.first in BtConst.AVRCP_CT_SERVICE_CLASSES }
        lines += ProbeLine("A2dpSinkService declared", when {
            services.isEmpty() -> "unreadable"
            sinkSvc == null -> "NO"
            else -> "yes (manifest enabled=${sinkSvc.second})"
        }, if (services.isEmpty()) null else sinkSvc != null)
        lines += ProbeLine("AvrcpControllerService declared", when {
            services.isEmpty() -> "unreadable"
            ctSvc == null -> "NO"
            else -> "yes (manifest enabled=${ctSvc.second})"
        }, if (services.isEmpty()) null else ctSvc != null)
        val mbs = BtConst.MEDIA_BROWSER_SERVICES.firstOrNull { c -> services.any { it.first == c.className } }
        lines += ProbeLine("Media browser service", mbs?.shortClassName ?: "not found", mbs != null)

        // 4. Live profile proxy (only binds when the stack actually started the profile).
        val proxyOk = if (btOn) bindsProfile(context, adapter, BtConst.PROFILE_A2DP_SINK) else null
        lines += ProbeLine("A2DP_SINK profile proxy", when (proxyOk) {
            true -> "bound"; false -> "did not bind"; null -> "skipped (BT off)"
        }, proxyOk)

        // 5. What the adapter advertises over SDP. Sink UUID 110B is what the iPhone needs to see.
        val uuids = if (btOn) adapterUuids(adapter) else null
        val advertisesSink = uuids?.any { it.uuid == BtConst.UUID_AUDIO_SINK }
        lines += ProbeLine("SDP advertises AudioSink (110B)", when (advertisesSink) {
            true -> "yes"; false -> "no"; null -> "unreadable"
        }, advertisesSink)
        uuids?.let { lines += ProbeLine("Adapter UUIDs", it.joinToString { u -> u.uuid.toString().substring(4, 8) }, null) }

        val verdict = when {
            !btOn -> if (fSink == true) SinkVerdict.BT_OFF else if (sinkSvc == null && services.isNotEmpty()) SinkVerdict.ABSENT else SinkVerdict.BT_OFF
            proxyOk == true || advertisesSink == true -> SinkVerdict.READY
            sinkSvc == null && services.isNotEmpty() -> SinkVerdict.ABSENT
            fSink == false || proxyOk == false -> SinkVerdict.DISABLED
            else -> SinkVerdict.UNKNOWN
        }
        return ProbeReport(verdict, lines)
    }

    private fun Boolean?.fmt() = when (this) { true -> "true"; false -> "false"; null -> "not found" }

    private suspend fun bindsProfile(context: Context, adapter: BluetoothAdapter, profile: Int): Boolean =
        withTimeoutOrNull(4000) {
            suspendCancellableCoroutine { cont ->
                val listener = object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(p: Int, proxy: BluetoothProfile) {
                        runCatching { adapter.closeProfileProxy(p, proxy) }
                        if (cont.isActive) cont.resume(true)
                    }
                    override fun onServiceDisconnected(p: Int) {}
                }
                val started = runCatching { adapter.getProfileProxy(context, listener, profile) }.getOrDefault(false)
                if (!started && cont.isActive) cont.resume(false)
            }
        } ?: false

    @Suppress("UNCHECKED_CAST")
    fun adapterUuids(adapter: BluetoothAdapter): List<ParcelUuid>? = runCatching {
        val m = BluetoothAdapter::class.java.getMethod("getUuids")
        (m.invoke(adapter) as? Array<ParcelUuid>)?.toList()
    }.getOrNull()

    fun sysProp(key: String): String = runCatching {
        val c = Class.forName("android.os.SystemProperties")
        c.getMethod("get", String::class.java).invoke(null, key) as String
    }.getOrDefault("")
}
