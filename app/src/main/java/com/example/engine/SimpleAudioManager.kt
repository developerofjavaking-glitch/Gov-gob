package com.example.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural audio synthesizer ported from SimpleAudioManager.cs.
 * Generates footsteps, jumps, and collectible chimes with zero external audio files.
 */
class SimpleAudioManager {
    private val sampleRate = 22050

    @Volatile
    var enabled: Boolean = true

    private val stepPcm: ShortArray = makeTone(0.06f, 110f, 55f, noisy = true, harmonic = false)
    private val jumpPcm: ShortArray = makeTone(0.14f, 180f, 420f, noisy = false, harmonic = false)
    private val pickupPcm: ShortArray = makeTone(0.28f, 520f, 1040f, noisy = false, harmonic = true)
    private val victoryPcm: ShortArray = makeChordFanfare()
    private val doorOpenPcm: ShortArray = makeTone(0.16f, 240f, 155f, noisy = true, harmonic = false)
    private val doorSlamPcm: ShortArray = makeTone(0.14f, 130f, 48f, noisy = true, harmonic = false)
    private val throwThudPcm: ShortArray = makeTone(0.20f, 165f, 52f, noisy = true, harmonic = false)
    private val hornPcm: ShortArray = makeTone(0.32f, 420f, 420f, noisy = false, harmonic = true)
    private val enginePulsePcm: ShortArray = makeTone(0.12f, 74f, 92f, noisy = true, harmonic = false)

    private val lock = Any()
    private val activeTracks = mutableListOf<AudioTrack>()

    fun playFootstep(sprinting: Boolean) {
        if (!enabled) return
        val pitch = if (sprinting) Random.nextFloat() * 0.17f + 1.08f else Random.nextFloat() * 0.13f + 0.92f
        val vol = if (sprinting) 0.28f else 0.16f
        playPcm(stepPcm, vol, pitch)
    }

    fun playJump() {
        if (!enabled) return
        playPcm(jumpPcm, 0.28f, 1.0f)
    }

    fun playPickup() {
        if (!enabled) return
        playPcm(pickupPcm, 0.36f, 1.0f)
    }

    fun playVictory() {
        if (!enabled) return
        playPcm(victoryPcm, 0.42f, 1.0f)
    }

    fun playDoorOpen() {
        if (!enabled) return
        playPcm(doorOpenPcm, 0.30f, 1.08f)
    }

    fun playDoorSlam() {
        if (!enabled) return
        playPcm(doorSlamPcm, 0.40f, 0.92f)
    }

    fun playThrowThud() {
        if (!enabled) return
        playPcm(throwThudPcm, 0.38f, 0.85f)
    }

    fun playHorn(isAuto: Boolean) {
        if (!enabled) return
        playPcm(hornPcm, 0.36f, if (isAuto) 1.38f else 0.95f)
    }

    fun playEnginePulse(speedRatio: Float) {
        if (!enabled) return
        val pitch = 0.72f + speedRatio.coerceIn(0f, 1f) * 1.15f
        val vol = 0.08f + speedRatio.coerceIn(0f, 1f) * 0.12f
        playPcm(enginePulsePcm, vol, pitch)
    }

    private fun playPcm(pcm: ShortArray, volume: Float, pitch: Float) {
        try {
            val sr = (sampleRate * pitch).toInt().coerceIn(8000, 48000)
            val bytesCount = pcm.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bytesCount)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()

            track.write(pcm, 0, pcm.size)
            track.setVolume(volume.coerceIn(0f, 1f))
            track.setNotificationMarkerPosition(pcm.size)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack) {
                    cleanupTrack(t)
                }

                override fun onPeriodicNotification(t: AudioTrack) {}
            })
            synchronized(lock) {
                // Keep pool small on low-end devices
                if (activeTracks.size > 6) {
                    val oldest = activeTracks.removeAt(0)
                    runCatching {
                        oldest.stop()
                        oldest.release()
                    }
                }
                activeTracks.add(track)
            }
            track.play()
        } catch (_: Throwable) {
            // Audio hardware unavailable in headless environments; fail silently
        }
    }

    private fun cleanupTrack(track: AudioTrack) {
        synchronized(lock) {
            activeTracks.remove(track)
        }
        runCatching {
            track.stop()
            track.release()
        }
    }

    fun release() {
        synchronized(lock) {
            activeTracks.forEach {
                runCatching {
                    it.stop()
                    it.release()
                }
            }
            activeTracks.clear()
        }
    }

    private fun makeTone(
        duration: Float,
        fStart: Float,
        fEnd: Float,
        noisy: Boolean,
        harmonic: Boolean
    ): ShortArray {
        val count = (sampleRate * duration).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        var phase2 = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val env = (1f - t) * (1f - t)
            val freq = fStart + (fEnd - fStart) * t
            phase += (2.0 * PI * freq) / sampleRate
            var sample = sin(phase).toFloat()
            if (harmonic) {
                phase2 += (2.0 * PI * (freq * 1.5)) / sampleRate
                sample = sample * 0.65f + sin(phase2).toFloat() * 0.35f
            }
            if (noisy) {
                sample = sample * 0.4f + (Random.nextFloat() * 2f - 1f) * 0.6f
            }
            val value = (sample * env * 0.55f).coerceIn(-1f, 1f)
            out[i] = (value * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun makeChordFanfare(): ShortArray {
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f) // C5 E5 G5 C6
        val duration = 0.68f
        val count = (sampleRate * duration).toInt()
        val out = ShortArray(count)
        val phases = DoubleArray(notes.size)
        for (i in 0 until count) {
            val t = i.toFloat() / count
            var sum = 0f
            for (n in notes.indices) {
                val startT = n * 0.12f
                if (t >= startT) {
                    val local = ((t - startT) / (1f - startT)).coerceIn(0f, 1f)
                    val env = (1f - local) * (1f - local)
                    phases[n] += (2.0 * PI * notes[n]) / sampleRate
                    sum += sin(phases[n]).toFloat() * env * 0.35f
                }
            }
            out[i] = (sum.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
