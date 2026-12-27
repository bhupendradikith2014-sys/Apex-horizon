package com.example.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight procedural motorsport audio synthesizer using Android AudioTrack.
 * Generates dynamic engine RPM harmonics, nitro jet rush, tire drift screech, and impact burst
 * with zero external audio assets.
 */
class AudioEngine {
    @Volatile var enabled = true
    @Volatile private var running = false
    @Volatile private var targetRpm = 0.16f
    @Volatile private var targetThrottle = 0f
    @Volatile private var targetDrift = 0f
    @Volatile private var targetNitro = 0f
    @Volatile private var crashImpulse = 0f

    private var thread: Thread? = null
    private var audioTrack: AudioTrack? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({
            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(1024)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(buildAudioFormat(sampleRate))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBuf)
                    .build()
            } catch (_: Throwable) {
                return@Thread
            }
            audioTrack = track
            try {
                track.play()
            } catch (_: Throwable) {
                return@Thread
            }

            val buf = ShortArray(512)
            var phase1 = 0.0
            var phase2 = 0.0
            var smoothRpm = 0.16f
            val rng = Random(7)

            while (running) {
                if (!enabled) {
                    buf.fill(0)
                    track.write(buf, 0, buf.size)
                    try { Thread.sleep(24) } catch (_: InterruptedException) {}
                    continue
                }
                val rpmTarget = targetRpm
                val thr = targetThrottle
                val drift = targetDrift
                val nit = targetNitro
                var crash = crashImpulse
                crashImpulse *= 0.85f

                for (i in buf.indices) {
                    smoothRpm += (rpmTarget - smoothRpm) * 0.004f
                    val freq = 52.0 + smoothRpm * 165.0 + nit * 38.0
                    phase1 += freq * 2.0 * PI / sampleRate
                    phase2 += freq * 2.01 * 2.0 * PI / sampleRate

                    // Layered V8/V10 harmonic growl
                    val eng = sin(phase1) * 0.55 +
                        sin(phase1 * 2.0) * 0.25 +
                        sin(phase2 * 3.0) * (0.14 + thr * 0.18)
                    val engVol = 0.14 + thr * 0.12 + smoothRpm * 0.10

                    // Filtered noise for nitro jet whoosh & tire screech
                    val noise = (rng.nextFloat() * 2f - 1f)
                    val screech = if (drift > 0.1f) {
                        sin(phase1 * 17.5) * 0.18 * drift + noise * 0.08 * drift
                    } else 0.0
                    val jet = noise * nit * 0.20
                    val hit = noise * crash * 0.42
                    crash *= 0.992f

                    val sample = (eng * engVol + screech + jet + hit).coerceIn(-0.92, 0.92)
                    buf[i] = (sample * 16000.0).toInt().toShort()
                }
                try {
                    track.write(buf, 0, buf.size)
                } catch (_: Throwable) {
                    break
                }
            }
            try {
                track.stop()
                track.release()
            } catch (_: Throwable) {}
            audioTrack = null
        }, "ApexAudio").apply {
            isDaemon = true
            start()
        }
    }

    fun update(rpm: Float, throttle: Float, driftIntensity: Float, nitroActive: Boolean) {
        targetRpm = rpm.coerceIn(0.12f, 1.0f)
        targetThrottle = throttle.coerceIn(0f, 1f)
        targetDrift = driftIntensity.coerceIn(0f, 1f)
        targetNitro = if (nitroActive) 1f else 0f
    }

    fun triggerCrash(strength: Float) {
        crashImpulse = (strength / 22f).coerceIn(0.35f, 1.0f)
    }

    fun stop() {
        running = false
        thread?.interrupt()
        thread = null
    }
}

private fun buildAudioFormat(sampleRate: Int): AudioFormat = AudioFormat.Builder()
    .setSampleRate(sampleRate)
    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
    .build()
