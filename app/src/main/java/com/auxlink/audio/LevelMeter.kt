package com.auxlink.audio

import android.media.audiofx.Visualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

/**
 * Taps the global output mix (audio session 0) so the UI can show real levels of whatever the
 * Bluetooth stack is playing. Needs RECORD_AUDIO. Session-0 capture is deprecated and some ROMs
 * refuse it; in that case [available] stays false and the meters simply stay flat.
 * Note: the output-mix tap is mono, so L and R show the same value.
 */
object LevelMeter {
    data class Levels(val peakDb: Float = -60f, val rmsDb: Float = -60f)

    private val _levels = MutableStateFlow(Levels())
    val levels: StateFlow<Levels> = _levels

    /** Rolling history of envelope samples (0..1) for the waveform strip. */
    private val _history = MutableStateFlow(FloatArray(0))
    val history: StateFlow<FloatArray> = _history

    private val _available = MutableStateFlow(false)
    val available: StateFlow<Boolean> = _available

    private var viz: Visualizer? = null
    private const val HISTORY = 240

    @Synchronized
    fun start() {
        if (viz != null) return
        viz = runCatching {
            Visualizer(0).apply {
                captureSize = Visualizer.getCaptureSizeRange()[0].coerceAtLeast(256)
                scalingMode = Visualizer.SCALING_MODE_AS_PLAYED
                measurementMode = Visualizer.MEASUREMENT_MODE_PEAK_RMS
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer, wave: ByteArray, rate: Int) = onWave(v, wave)
                    override fun onFftDataCapture(v: Visualizer, fft: ByteArray, rate: Int) {}
                }, (Visualizer.getMaxCaptureRate() / 2).coerceAtMost(20000), true, false)
                enabled = true
            }
        }.getOrNull()
        _available.value = viz != null
    }

    @Synchronized
    fun stop() {
        runCatching { viz?.enabled = false; viz?.release() }
        viz = null
        _available.value = false
        _levels.value = Levels()
    }

    private val m = Visualizer.MeasurementPeakRms()

    private fun onWave(v: Visualizer, wave: ByteArray) {
        var peak = 0
        for (b in wave) peak = max(peak, abs((b.toInt() and 0xFF) - 128))
        val env = peak / 128f
        val h = _history.value
        val next = if (h.size >= HISTORY) h.copyOfRange(1, h.size) + env else h + env
        _history.value = next

        val lv = if (runCatching { v.getMeasurementPeakRms(m) }.getOrDefault(-1) == Visualizer.SUCCESS) {
            Levels(m.mPeak / 100f, m.mRms / 100f)   // millibels -> dB
        } else {
            val db = if (env <= 0.001f) -60f else 20f * log10(env)
            Levels(db, db - 3f)
        }
        _levels.value = Levels(lv.peakDb.coerceIn(-60f, 0f), lv.rmsDb.coerceIn(-60f, 0f))
    }
}
