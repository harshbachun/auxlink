package com.auxlink.data

import com.auxlink.bt.ProbeReport
import com.auxlink.bt.SinkVerdict
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

data class SourceDevice(val name: String, val address: String)

data class AudioFormatInfo(val sampleRate: Int, val channels: Int) {
    fun label(): String = "${sampleRate / 1000.0}".removeSuffix(".0") + "k/" + (if (channels == 1) "MONO" else "ST")
}

data class ReceiverStatus(
    val serviceRunning: Boolean = false,
    val btEnabled: Boolean = false,
    val adapterName: String = "",
    val discoverable: Boolean = false,
    val discoverableUntil: Long = 0L,
    val verdict: SinkVerdict = SinkVerdict.UNKNOWN,
    val source: SourceDevice? = null,
    val connectedSince: Long = 0L,
    val streaming: Boolean = false,
    val format: AudioFormatInfo? = null,
    val auxConnected: Boolean = false,
    val auxLabel: String = "",
    val charging: Boolean = false,
    val batteryPct: Int = -1,
    val batteryTempC: Float = Float.NaN,
    val musicVolume: Int = 0,
    val musicVolumeMax: Int = 15,
    val pairedSources: Int = 0,
)

/** Process-wide state shared by the service (producer) and the UI (consumer). */
object ReceiverState {
    private val _status = MutableStateFlow(ReceiverStatus())
    val status: StateFlow<ReceiverStatus> = _status

    private val _probe = MutableStateFlow<ProbeReport?>(null)
    val probe: StateFlow<ProbeReport?> = _probe

    fun update(block: (ReceiverStatus) -> ReceiverStatus) = _status.update(block)
    fun setProbe(r: ProbeReport) {
        _probe.value = r
        _status.update { it.copy(verdict = r.verdict) }
    }
}
