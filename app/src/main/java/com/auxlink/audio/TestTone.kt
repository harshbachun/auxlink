package com.auxlink.audio

import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.content.Context
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

/**
 * Plays a short LEFT-then-RIGHT 440 Hz tone through the normal media path. This proves the
 * Huawei -> 3.5 mm -> car AUX chain (and stereo wiring) independently of Bluetooth.
 */
object TestTone {
    @Volatile private var playing = false

    fun play(context: Context, onDone: () -> Unit = {}) {
        if (playing) return
        playing = true
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        // Transient focus so a running Bluetooth stream resumes afterwards.
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs).build()
        thread(name = "auxlink-tone") {
            try {
                am.requestAudioFocus(focus)
                val rate = 44100
                val seg = rate * 1           // 1 s per side
                val gap = rate / 4
                val pcm = ShortArray((seg * 2 + gap) * 2)
                fun write(startFrame: Int, left: Boolean) {
                    for (n in 0 until seg) {
                        val fade = minOf(1.0, n / 2000.0, (seg - n) / 2000.0)
                        val s = (sin(2 * PI * 440 * n / rate) * 0.5 * fade * Short.MAX_VALUE).toInt().toShort()
                        val idx = (startFrame + n) * 2
                        pcm[idx] = if (left) s else 0
                        pcm[idx + 1] = if (left) 0 else s
                    }
                }
                write(0, true)
                write(seg + gap, false)
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(
                        AudioFormat.Builder().setSampleRate(rate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep(((seg * 2 + gap) * 1000L) / rate + 150)
                track.stop(); track.release()
            } catch (_: Throwable) {
            } finally {
                am.abandonAudioFocusRequest(focus)
                playing = false
                onDone()
            }
        }
    }
}
