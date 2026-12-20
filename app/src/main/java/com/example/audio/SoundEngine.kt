package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.model.WeaponType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Low-latency procedural PCM audio engine generating energetic racing synth music
 * and distinct crisp sound effects for every gameplay interaction.
 */
class SoundEngine {
    private val sampleRate = 22050
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var musicJob: Job? = null
    @Volatile var muted: Boolean = false
    @Volatile private var raceActive: Boolean = false

    private val sfxJump by lazy { synthSweep(240.0, 620.0, 0.19, 0.55f, wave = Wave.TRIANGLE) }
    private val sfxBoost by lazy { synthSweep(320.0, 1180.0, 0.34, 0.55f, wave = Wave.SAW, noiseMix = 0.25f) }
    private val sfxObstacle by lazy { synthSweep(170.0, 58.0, 0.24, 0.65f, wave = Wave.SQUARE, noiseMix = 0.35f) }
    private val sfxPyramid by lazy { synthChord(listOf(523.25, 659.25, 783.99, 1046.5), 0.34, 0.52f) }
    private val sfxOrb by lazy { synthArpeggio(listOf(440.0, 554.37, 659.25, 880.0, 1108.73), 0.32, 0.50f) }
    private val sfxBump by lazy { synthSweep(130.0, 72.0, 0.14, 0.58f, wave = Wave.TRIANGLE, noiseMix = 0.28f) }
    private val sfxShrink by lazy { synthSweep(780.0, 190.0, 0.28, 0.58f, wave = Wave.SAW) }
    private val sfxExplosion by lazy { synthExplosion() }
    private val sfxBeep by lazy { synthSweep(660.0, 660.0, 0.12, 0.45f, wave = Wave.SINE) }
    private val sfxGo by lazy { synthSweep(987.77, 1318.5, 0.25, 0.55f, wave = Wave.SINE) }
    private val sfxLap by lazy { synthArpeggio(listOf(523.25, 659.25, 783.99, 1046.5, 1318.5), 0.45, 0.55f) }

    // 4 distinct weapon audio signatures
    private val sfxArrow by lazy { synthSweep(1400.0, 380.0, 0.16, 0.52f, wave = Wave.TRIANGLE, noiseMix = 0.12f) }
    private val sfxShadow by lazy { synthSweep(210.0, 48.0, 0.28, 0.65f, wave = Wave.SAW, noiseMix = 0.30f) }
    private val sfxElectric by lazy { synthElectricZap() }
    private val sfxFlame by lazy { synthSweep(320.0, 95.0, 0.30, 0.60f, wave = Wave.SAW, noiseMix = 0.62f) }

    fun startMusic() {
        if (musicJob?.isActive == true) return
        raceActive = true
        musicJob = scope.launch {
            val bufferSamples = 2048
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(bufferSamples * 2)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            try {
                track.play()
                val pcm = ShortArray(bufferSamples)
                var sampleIndex = 0L
                val bassNotes = doubleArrayOf(55.0, 55.0, 65.41, 73.42, 55.0, 55.0, 82.41, 73.42)
                val leadNotes = doubleArrayOf(220.0, 261.63, 329.63, 392.0, 440.0, 392.0, 329.63, 293.66, 261.63, 293.66, 329.63, 440.0, 523.25, 440.0, 392.0, 329.63)
                val stepSamples = sampleRate / 8 // 150 BPM sixteenth/eighth drive
                val rng = Random(42)

                while (isActive && raceActive) {
                    for (i in 0 until bufferSamples) {
                        if (muted) {
                            pcm[i] = 0
                            sampleIndex++
                            continue
                        }
                        val t = sampleIndex.toDouble() / sampleRate
                        val step = ((sampleIndex / stepSamples) % 16).toInt()
                        val stepPos = (sampleIndex % stepSamples).toDouble() / stepSamples

                        // Driving synth bass
                        val bassFreq = bassNotes[(step / 2) % bassNotes.size]
                        val bassPhase = (t * bassFreq) % 1.0
                        val bass = (2.0 * bassPhase - 1.0) * 0.22 * exp(-stepPos * 2.2)

                        // Energetic arcade lead
                        val leadFreq = leadNotes[step]
                        val leadEnv = exp(-stepPos * 4.5)
                        val lead = sin(2.0 * PI * leadFreq * t) * 0.16 * leadEnv

                        // Kick drum on beats 0, 4, 8, 12
                        val kick = if (step % 4 == 0 && stepPos < 0.45) {
                            val kFreq = 130.0 * exp(-stepPos * 14.0) + 42.0
                            sin(2.0 * PI * kFreq * stepPos * 0.12) * exp(-stepPos * 8.0) * 0.34
                        } else 0.0

                        // Crisp hi-hat on offbeats
                        val hat = if (step % 2 == 1 && stepPos < 0.16) {
                            (rng.nextDouble() * 2.0 - 1.0) * exp(-stepPos * 24.0) * 0.10
                        } else 0.0

                        val mixed = ((bass + lead + kick + hat) * 0.55).coerceIn(-0.95, 0.95)
                        pcm[i] = (mixed * Short.MAX_VALUE).toInt().toShort()
                        sampleIndex++
                    }
                    track.write(pcm, 0, pcm.size)
                }
            } catch (_: Throwable) {
            } finally {
                runCatching { track.stop() }
                runCatching { track.release() }
            }
        }
    }

    fun stopMusic() {
        raceActive = false
        musicJob?.cancel()
        musicJob = null
    }

    fun playJump() = playBuffer(sfxJump)
    fun playBoost() = playBuffer(sfxBoost)
    fun playObstacleHit() = playBuffer(sfxObstacle)
    fun playPyramidPickup() = playBuffer(sfxPyramid)
    fun playWeaponOrbPickup() = playBuffer(sfxOrb)
    fun playCarCollision() = playBuffer(sfxBump)
    fun playShrinkHit() = playBuffer(sfxShrink)
    fun playExplosion() = playBuffer(sfxExplosion)
    fun playCountdownBeep() = playBuffer(sfxBeep)
    fun playGoSignal() = playBuffer(sfxGo)
    fun playLapFanfare() = playBuffer(sfxLap)

    fun playWeaponFire(type: WeaponType) {
        when (type) {
            WeaponType.CROSSBOW_ARROW -> playBuffer(sfxArrow)
            WeaponType.SHADOW_CANNON -> playBuffer(sfxShadow)
            WeaponType.ELECTRIC_BOLT -> playBuffer(sfxElectric)
            WeaponType.FLAME_BLAST -> playBuffer(sfxFlame)
        }
    }

    private fun playBuffer(samples: ShortArray) {
        if (muted) return
        scope.launch {
            try {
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
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(samples, 0, samples.size)
                track.play()
                kotlinx.coroutines.delay((samples.size * 1000L / sampleRate) + 40L)
                track.stop()
                track.release()
            } catch (_: Throwable) {
            }
        }
    }

    private enum class Wave { SINE, TRIANGLE, SAW, SQUARE }

    private fun synthSweep(
        startHz: Double,
        endHz: Double,
        durationSec: Double,
        gain: Float,
        wave: Wave,
        noiseMix: Float = 0f
    ): ShortArray {
        val count = (sampleRate * durationSec).toInt()
        val out = ShortArray(count)
        val rng = Random(1337)
        var phase = 0.0
        for (i in 0 until count) {
            val u = i.toDouble() / count
            val freq = startHz + (endHz - startHz) * u
            phase = (phase + freq / sampleRate) % 1.0
            val sig = when (wave) {
                Wave.SINE -> sin(2.0 * PI * phase)
                Wave.TRIANGLE -> 1.0 - 4.0 * kotlin.math.abs(phase - 0.5)
                Wave.SAW -> 2.0 * phase - 1.0
                Wave.SQUARE -> if (phase < 0.5) 1.0 else -1.0
            }
            val noise = if (noiseMix > 0f) (rng.nextDouble() * 2.0 - 1.0) * noiseMix else 0.0
            val env = (1.0 - u) * (if (u < 0.04) u / 0.04 else 1.0)
            val v = ((sig * (1.0 - noiseMix) + noise) * env * gain).coerceIn(-0.95, 0.95)
            out[i] = (v * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthChord(freqs: List<Double>, durationSec: Double, gain: Float): ShortArray {
        val count = (sampleRate * durationSec).toInt()
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val u = i.toDouble() / count
            var sum = 0.0
            for (f in freqs) {
                sum += sin(2.0 * PI * f * t)
            }
            val env = exp(-u * 3.5) * (if (u < 0.03) u / 0.03 else 1.0)
            val v = ((sum / freqs.size) * env * gain).coerceIn(-0.95, 0.95)
            out[i] = (v * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthArpeggio(freqs: List<Double>, durationSec: Double, gain: Float): ShortArray {
        val count = (sampleRate * durationSec).toInt()
        val out = ShortArray(count)
        val noteLen = count / freqs.size.coerceAtLeast(1)
        for (i in 0 until count) {
            val noteIdx = (i / noteLen).coerceAtMost(freqs.size - 1)
            val localU = (i % noteLen).toDouble() / noteLen
            val t = i.toDouble() / sampleRate
            val env = exp(-localU * 2.5)
            val v = (sin(2.0 * PI * freqs[noteIdx] * t) * env * gain).coerceIn(-0.95, 0.95)
            out[i] = (v * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthElectricZap(): ShortArray {
        val count = (sampleRate * 0.22).toInt()
        val out = ShortArray(count)
        val rng = Random(99)
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val u = i.toDouble() / count
            val fm = sin(2.0 * PI * 90.0 * t) * 420.0
            val carrier = sin(2.0 * PI * (1100.0 + fm) * t)
            val crackle = (rng.nextDouble() * 2.0 - 1.0) * 0.35
            val env = exp(-u * 4.2)
            out[i] = (((carrier * 0.65 + crackle) * env * 0.60).coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }

    private fun synthExplosion(): ShortArray {
        val count = (sampleRate * 0.55).toInt()
        val out = ShortArray(count)
        val rng = Random(777)
        var lp = 0.0
        for (i in 0 until count) {
            val u = i.toDouble() / count
            val white = rng.nextDouble() * 2.0 - 1.0
            lp = lp * 0.84 + white * 0.16
            val rumble = sin(2.0 * PI * (75.0 * (1.0 - u * 0.6)) * (i.toDouble() / sampleRate))
            val env = exp(-u * 4.8)
            val v = ((lp * 0.75 + rumble * 0.45) * env * 0.85).coerceIn(-0.95, 0.95)
            out[i] = (v * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
