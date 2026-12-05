package com.onemore.arcade.filament.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.SoundPool
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class SoundEngine(private val context: Context) {
    private var musicPlayer: MediaPlayer? = null
    private var soundPool: SoundPool? = null
    private var coinId = 0
    private var hitId = 0

    @Volatile var musicEnabled: Boolean = true
        set(value) {
            field = value
            if (value) startMusic() else pauseMusic()
        }

    @Volatile var sfxEnabled: Boolean = true

    private val sampleRate = 22050
    private val shotPcm: ShortArray
    private val levelPcm: ShortArray
    private val hurtPcm: ShortArray
    private val slamPcm: ShortArray
    private val synthPcm: ShortArray
    private var lastShotMs = 0L
    private var lastPickupMs = 0L

    init {
        shotPcm = synthPulse(0.055f, 680f, 190f, 0.24f, noise = 0.14f)
        levelPcm = synthChord(0.28f, floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f), 0.28f)
        hurtPcm = synthPulse(0.14f, 185f, 68f, 0.34f, noise = 0.22f)
        slamPcm = synthPulse(0.26f, 118f, 38f, 0.42f, noise = 0.35f)
        synthPcm = synthChord(0.32f, floatArrayOf(440f, 554.37f, 659.25f, 880f), 0.30f)

        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            soundPool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(attrs).build().apply {
                context.assets.openFd("audio/coin.ogg").use { coinId = load(it, 1) }
                context.assets.openFd("audio/hit.ogg").use { hitId = load(it, 1) }
            }
        }
    }

    fun startMusic() {
        if (!musicEnabled) return
        runCatching {
            val player = musicPlayer ?: MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                context.assets.openFd("audio/vega-signal.ogg").use { afd ->
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                isLooping = true
                setVolume(0.36f, 0.36f)
                prepare()
                musicPlayer = this
            }
            if (!player.isPlaying) player.start()
        }
    }

    fun pauseMusic() {
        runCatching { musicPlayer?.takeIf { it.isPlaying }?.pause() }
    }

    fun playShot() {
        if (!sfxEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastShotMs < 65L) return
        lastShotMs = now
        playPcm(shotPcm, 0.48f)
    }

    fun playPickup(isCell: Boolean) {
        if (!sfxEnabled) return
        val now = System.currentTimeMillis()
        if (now - lastPickupMs < 42L) return
        lastPickupMs = now
        if (coinId != 0) {
            soundPool?.play(coinId, if (isCell) 0.72f else 0.42f, if (isCell) 0.72f else 0.42f, 1, 0, if (isCell) 1.24f else 1.0f)
        }
    }

    fun playHit() {
        if (!sfxEnabled) return
        if (hitId != 0) soundPool?.play(hitId, 0.42f, 0.42f, 1, 0, 1.15f)
    }

    fun playHurt() {
        if (!sfxEnabled) return
        playPcm(hurtPcm, 0.75f)
    }

    fun playLevelUp() {
        if (!sfxEnabled) return
        playPcm(levelPcm, 0.78f)
    }

    fun playSynth() {
        if (!sfxEnabled) return
        playPcm(synthPcm, 0.82f)
    }

    fun playSlam() {
        if (!sfxEnabled) return
        playPcm(slamPcm, 0.85f)
    }

    fun release() {
        runCatching { musicPlayer?.release() }
        musicPlayer = null
        runCatching { soundPool?.release() }
        soundPool = null
    }

    private fun playPcm(data: ShortArray, volume: Float) {
        Thread {
            runCatching {
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(data.size * 2)
                    .build()
                track.write(data, 0, data.size)
                track.setVolume(volume)
                track.play()
                Thread.sleep((data.size * 1000L / sampleRate) + 40L)
                track.release()
            }
        }.start()
    }

    private fun synthPulse(duration: Float, f0: Float, f1: Float, gain: Float, noise: Float): ShortArray {
        val count = (sampleRate * duration).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        var seed = 0x1337CAFE
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val freq = f0 + (f1 - f0) * t
            phase += 2.0 * PI * freq / sampleRate
            seed = seed * 1664525 + 1013904223
            val n = ((seed ushr 16) and 0xFFFF) / 32768f - 1f
            val env = exp(-t * 5.2f) * (1f - t)
            val s = (sin(phase).toFloat() * (1f - noise) + n * noise) * env * gain
            out[i] = (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }
        return out
    }

    private fun synthChord(duration: Float, freqs: FloatArray, gain: Float): ShortArray {
        val count = (sampleRate * duration).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toFloat() / sampleRate
            val u = i.toFloat() / count
            val env = exp(-u * 3.8f) * (if (u < 0.06f) u / 0.06f else 1f)
            var sum = 0f
            for (k in freqs.indices) {
                val delay = k * 0.032f
                if (t >= delay) {
                    sum += sin(2.0 * PI * freqs[k] * (t - delay)).toFloat() / freqs.size
                }
            }
            out[i] = ((sum * env * gain).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }
        return out
    }
}
