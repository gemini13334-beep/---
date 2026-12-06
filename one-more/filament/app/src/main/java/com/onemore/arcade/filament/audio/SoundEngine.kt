package com.onemore.arcade.filament.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class SoundEngine(private val context: Context) {
    private var musicPlayer: MediaPlayer? = null
    private var soundPool: SoundPool? = null
    private var coinId = 0
    private var hitId = 0
    private var shotId = 0
    private var levelId = 0
    private var hurtId = 0
    private var slamId = 0
    private var synthId = 0

    @Volatile var musicEnabled: Boolean = true
        set(value) {
            field = value
            if (value) startMusic() else pauseMusic()
        }

    @Volatile var sfxEnabled: Boolean = true

    private val sampleRate = 22050
    private var lastShotMs = 0L
    private var lastPickupMs = 0L
    private var lastHitMs = 0L
    private var lastHurtMs = 0L

    init {
        val shotPcm = synthPulse(0.055f, 680f, 190f, 0.24f, noise = 0.14f)
        val levelPcm = synthChord(0.28f, floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f), 0.28f)
        val hurtPcm = synthPulse(0.14f, 185f, 68f, 0.34f, noise = 0.22f)
        val slamPcm = synthPulse(0.26f, 118f, 38f, 0.42f, noise = 0.35f)
        val synthPcm = synthChord(0.32f, floatArrayOf(440f, 554.37f, 659.25f, 880f), 0.30f)

        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            soundPool = SoundPool.Builder().setMaxStreams(10).setAudioAttributes(attrs).build().apply {
                runCatching { context.assets.openFd("audio/coin.ogg").use { coinId = load(it, 1) } }
                runCatching { context.assets.openFd("audio/hit.ogg").use { hitId = load(it, 1) } }
                shotId = loadSynthesizedWav(this, "sfx_shot.wav", shotPcm)
                levelId = loadSynthesizedWav(this, "sfx_level.wav", levelPcm)
                hurtId = loadSynthesizedWav(this, "sfx_hurt.wav", hurtPcm)
                slamId = loadSynthesizedWav(this, "sfx_slam.wav", slamPcm)
                synthId = loadSynthesizedWav(this, "sfx_synth.wav", synthPcm)
            }
        }
    }

    private fun loadSynthesizedWav(pool: SoundPool, fileName: String, pcm: ShortArray): Int {
        return runCatching {
            val outFile = File(context.cacheDir, fileName)
            writeMonoWav(outFile, pcm, sampleRate)
            pool.load(outFile.absolutePath, 1)
        }.getOrDefault(0)
    }

    private fun writeMonoWav(file: File, pcm: ShortArray, rate: Int) {
        val dataBytes = pcm.size * 2
        val buf = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray(Charsets.US_ASCII))
        buf.putInt(36 + dataBytes)
        buf.put("WAVE".toByteArray(Charsets.US_ASCII))
        buf.put("fmt ".toByteArray(Charsets.US_ASCII))
        buf.putInt(16) // PCM chunk size
        buf.putShort(1) // PCM format
        buf.putShort(1) // Mono
        buf.putInt(rate)
        buf.putInt(rate * 2) // Byte rate
        buf.putShort(2) // Block align
        buf.putShort(16) // Bits per sample
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataBytes)
        for (s in pcm) buf.putShort(s)
        FileOutputStream(file).use { it.write(buf.array()) }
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
        if (!sfxEnabled || shotId == 0) return
        val now = System.currentTimeMillis()
        if (now - lastShotMs < 70L) return
        lastShotMs = now
        soundPool?.play(shotId, 0.45f, 0.45f, 1, 0, 1.0f)
    }

    fun playPickup(isCell: Boolean) {
        if (!sfxEnabled || coinId == 0) return
        val now = System.currentTimeMillis()
        if (now - lastPickupMs < 45L) return
        lastPickupMs = now
        val vol = if (isCell) 0.72f else 0.42f
        val rate = if (isCell) 1.24f else 1.0f
        soundPool?.play(coinId, vol, vol, 1, 0, rate)
    }

    fun playHit() {
        if (!sfxEnabled || hitId == 0) return
        val now = System.currentTimeMillis()
        if (now - lastHitMs < 40L) return
        lastHitMs = now
        soundPool?.play(hitId, 0.42f, 0.42f, 1, 0, 1.15f)
    }

    fun playHurt() {
        if (!sfxEnabled || hurtId == 0) return
        val now = System.currentTimeMillis()
        if (now - lastHurtMs < 110L) return
        lastHurtMs = now
        soundPool?.play(hurtId, 0.72f, 0.72f, 2, 0, 1.0f)
    }

    fun playLevelUp() {
        if (!sfxEnabled || levelId == 0) return
        soundPool?.play(levelId, 0.78f, 0.78f, 3, 0, 1.0f)
    }

    fun playSynth() {
        if (!sfxEnabled || synthId == 0) return
        soundPool?.play(synthId, 0.82f, 0.82f, 3, 0, 1.0f)
    }

    fun playSlam() {
        if (!sfxEnabled || slamId == 0) return
        soundPool?.play(slamId, 0.85f, 0.85f, 2, 0, 1.0f)
    }

    fun release() {
        runCatching { musicPlayer?.release() }
        musicPlayer = null
        runCatching { soundPool?.release() }
        soundPool = null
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
