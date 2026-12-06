package com.onemore.arcade.filament.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

class SoundEngine(private val context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OneMoreAudioInit").apply { isDaemon = true }
    }

    private var musicPlayer: MediaPlayer? = null
    private var musicPrepared = false
    private var musicWantPlay = false
    private var musicDucked = false
    private var focusRequest: AudioFocusRequest? = null
    private var hasFocus = false
    @Volatile private var released = false

    @Volatile private var soundPool: SoundPool? = null
    @Volatile private var coinId = 0
    @Volatile private var hitId = 0
    @Volatile private var shotId = 0
    @Volatile private var levelId = 0
    @Volatile private var hurtId = 0
    @Volatile private var slamId = 0
    @Volatile private var synthId = 0
    @Volatile private var warnId = 0
    @Volatile private var victoryId = 0
    @Volatile private var defeatId = 0
    @Volatile private var vehicleId = 0
    @Volatile private var echoId = 0
    @Volatile private var crateId = 0
    @Volatile private var clickId = 0
    @Volatile private var upgradeId = 0
    @Volatile private var caseOpenId = 0
    @Volatile private var critId = 0

    @Volatile var musicEnabled: Boolean = true
    @Volatile var sfxEnabled: Boolean = true

    private val sampleRate = 22050
    private var lastShotMs = 0L
    private var lastPickupMs = 0L
    private var lastHitMs = 0L
    private var lastHurtMs = 0L
    private var lastClickMs = 0L
    private var xpStreak = 0
    private var pitchSeed = 0x51A7BEEF

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasFocus = false
                runCatching { musicPlayer?.takeIf { it.isPlaying }?.pause() }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                applyMusicVolume(forceDuck = true)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                applyMusicVolume(forceDuck = false)
                if (musicEnabled && musicWantPlay && musicPrepared && !released) {
                    runCatching { musicPlayer?.takeIf { !it.isPlaying }?.start() }
                }
            }
        }
    }

    init {
        ioExecutor.execute {
            if (released) return@execute
            runCatching {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val pool = SoundPool.Builder().setMaxStreams(14).setAudioAttributes(attrs).build()
                if (released) {
                    pool.release()
                    return@execute
                }
                soundPool = pool
                runCatching { appContext.assets.openFd("audio/coin.ogg").use { coinId = pool.load(it, 1) } }
                runCatching { appContext.assets.openFd("audio/hit.ogg").use { hitId = pool.load(it, 1) } }
                shotId = loadOrCreateWav(pool, "sfx_v2_shot.wav") { synthPulse(0.055f, 720f, 185f, 0.84f, noise = 0.16f) }
                levelId = loadOrCreateWav(pool, "sfx_v2_level.wav") { synthChord(0.30f, floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f), 0.86f) }
                hurtId = loadOrCreateWav(pool, "sfx_v2_hurt.wav") { synthPulse(0.15f, 195f, 62f, 0.88f, noise = 0.25f) }
                slamId = loadOrCreateWav(pool, "sfx_v2_slam.wav") { synthPulse(0.28f, 125f, 34f, 0.90f, noise = 0.36f) }
                synthId = loadOrCreateWav(pool, "sfx_v2_synth.wav") { synthChord(0.34f, floatArrayOf(440f, 554.37f, 659.25f, 880f), 0.86f) }
                warnId = loadOrCreateWav(pool, "sfx_v2_warn.wav") { synthSiren(0.36f, 420f, 760f, 0.86f) }
                victoryId = loadOrCreateWav(pool, "sfx_v2_victory.wav") { synthChord(0.55f, floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f, 1318.5f), 0.88f) }
                defeatId = loadOrCreateWav(pool, "sfx_v2_defeat.wav") { synthChord(0.52f, floatArrayOf(392f, 349.23f, 311.13f, 261.63f), 0.84f) }
                vehicleId = loadOrCreateWav(pool, "sfx_v2_vehicle.wav") { synthPulse(0.24f, 110f, 380f, 0.86f, noise = 0.22f) }
                echoId = loadOrCreateWav(pool, "sfx_v2_echo.wav") { synthPulse(0.22f, 880f, 320f, 0.82f, noise = 0.12f) }
                crateId = loadOrCreateWav(pool, "sfx_v2_crate.wav") { synthPulse(0.11f, 310f, 95f, 0.85f, noise = 0.42f) }
                clickId = loadOrCreateWav(pool, "sfx_v2_click.wav") { synthPulse(0.025f, 980f, 540f, 0.65f, noise = 0.05f) }
                upgradeId = loadOrCreateWav(pool, "sfx_v2_upgrade.wav") { synthChord(0.28f, floatArrayOf(392f, 523.25f, 783.99f, 1174.66f), 0.86f) }
                caseOpenId = loadOrCreateWav(pool, "sfx_v2_case_open.wav") { synthSiren(0.45f, 220f, 920f, 0.86f) }
                critId = loadOrCreateWav(pool, "sfx_v2_crit.wav") { synthPulse(0.08f, 1480f, 820f, 0.78f, noise = 0.08f) }
            }
        }
    }

    private fun loadOrCreateWav(pool: SoundPool, fileName: String, gen: () -> ShortArray): Int {
        return runCatching {
            val outFile = File(appContext.cacheDir, fileName)
            if (!outFile.exists() || outFile.length() < 128L) {
                writeMonoWav(outFile, gen(), sampleRate)
            }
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
        buf.putInt(16)
        buf.putShort(1)
        buf.putShort(1)
        buf.putInt(rate)
        buf.putInt(rate * 2)
        buf.putShort(2)
        buf.putShort(16)
        buf.put("data".toByteArray(Charsets.US_ASCII))
        buf.putInt(dataBytes)
        for (s in pcm) buf.putShort(s)
        FileOutputStream(file).use { it.write(buf.array()) }
    }

    private fun requestFocus(): Boolean {
        if (hasFocus) return true
        val am = audioManager ?: return true
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener(focusListener)
            .build()
            .also { focusRequest = it }
        hasFocus = am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        return hasFocus
    }

    private fun applyMusicVolume(forceDuck: Boolean = false) {
        val vol = if (musicDucked || forceDuck) 0.14f else 0.34f
        runCatching { musicPlayer?.setVolume(vol, vol) }
    }

    fun setMusicEnabledLive(enabled: Boolean) {
        musicEnabled = enabled
        if (enabled) startMusic() else pauseMusic()
    }

    fun setMusicDucked(ducked: Boolean) {
        if (musicDucked == ducked) return
        musicDucked = ducked
        applyMusicVolume()
    }

    fun startMusic() {
        musicWantPlay = true
        if (!musicEnabled || released) return
        if (!requestFocus()) return
        runCatching {
            val existing = musicPlayer
            if (existing != null) {
                applyMusicVolume()
                if (musicPrepared && !existing.isPlaying) existing.start()
                return
            }
            musicPrepared = false
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                appContext.assets.openFd("audio/vega-signal.ogg").use { afd ->
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                }
                isLooping = true
                setOnPreparedListener { player ->
                    if (released) {
                        runCatching { player.release() }
                        return@setOnPreparedListener
                    }
                    musicPrepared = true
                    applyMusicVolume()
                    if (musicEnabled && musicWantPlay && hasFocus) {
                        runCatching { player.start() }
                    }
                }
                setOnErrorListener { player, _, _ ->
                    runCatching { player.release() }
                    if (musicPlayer === player) {
                        musicPlayer = null
                        musicPrepared = false
                    }
                    true
                }
                prepareAsync()
            }
            musicPlayer = mp
        }
    }

    fun pauseMusic() {
        musicWantPlay = false
        runCatching { musicPlayer?.takeIf { it.isPlaying }?.pause() }
    }

    private fun jitterPitch(span: Float = 0.06f): Float {
        pitchSeed = pitchSeed * 1664525 + 1013904223
        val u = ((pitchSeed ushr 16) and 0xFFFF) / 65535f
        return 1f - span + u * (span * 2f)
    }

    fun playShot(pitch: Float = 1.0f, isCrit: Boolean = false) {
        if (!sfxEnabled || shotId == 0 || released) return
        val now = System.currentTimeMillis()
        if (now - lastShotMs < 62L) return
        lastShotMs = now
        val rate = (pitch * jitterPitch(0.06f)).coerceIn(0.55f, 1.85f)
        soundPool?.play(shotId, 0.36f, 0.36f, 1, 0, rate)
        if (isCrit && critId != 0) {
            soundPool?.play(critId, 0.44f, 0.44f, 2, 0, jitterPitch(0.05f))
        }
    }

    fun playUpgrade() {
        if (!sfxEnabled || upgradeId == 0 || released) return
        soundPool?.play(upgradeId, 0.78f, 0.78f, 2, 0, 1.0f)
    }

    fun playCaseOpen() {
        if (!sfxEnabled || caseOpenId == 0 || released) return
        soundPool?.play(caseOpenId, 0.74f, 0.74f, 2, 0, 1.0f)
    }

    fun playCaseReveal(rarityId: Int) {
        if (!sfxEnabled || released) return
        val id = if (rarityId >= 3) victoryId else if (rarityId >= 2) synthId else levelId
        if (id == 0) return
        val rate = when (rarityId) {
            0 -> 0.92f
            1 -> 1.02f
            2 -> 1.08f
            3 -> 1.05f
            else -> 1.18f
        }
        soundPool?.play(id, 0.88f, 0.88f, 3, 0, rate)
    }

    fun playPickup(isCell: Boolean) {
        if (!sfxEnabled || coinId == 0 || released) return
        val now = System.currentTimeMillis()
        if (now - lastPickupMs < 42L) return
        xpStreak = if (!isCell && now - lastPickupMs < 240L) min(10, xpStreak + 1) else 0
        lastPickupMs = now
        val vol = if (isCell) 0.72f else 0.40f
        val rate = if (isCell) 1.24f else (1.0f + xpStreak * 0.032f).coerceAtMost(1.32f)
        soundPool?.play(coinId, vol, vol, 1, 0, rate)
    }

    fun playHit() {
        if (!sfxEnabled || hitId == 0 || released) return
        val now = System.currentTimeMillis()
        if (now - lastHitMs < 42L) return
        lastHitMs = now
        soundPool?.play(hitId, 0.42f, 0.42f, 1, 0, 1.12f * jitterPitch(0.06f))
    }

    fun playCrate() {
        if (!sfxEnabled || crateId == 0 || released) return
        soundPool?.play(crateId, 0.56f, 0.56f, 2, 0, jitterPitch(0.08f))
    }

    fun playHurt() {
        if (!sfxEnabled || hurtId == 0 || released) return
        val now = System.currentTimeMillis()
        if (now - lastHurtMs < 180L) return
        lastHurtMs = now
        soundPool?.play(hurtId, 0.64f, 0.64f, 3, 0, 1.0f)
    }

    fun playLevelUp() {
        if (!sfxEnabled || levelId == 0 || released) return
        soundPool?.play(levelId, 0.74f, 0.74f, 4, 0, 1.0f)
    }

    fun playSynth() {
        if (!sfxEnabled || synthId == 0 || released) return
        soundPool?.play(synthId, 0.78f, 0.78f, 4, 0, 1.0f)
    }

    fun playSlam() {
        if (!sfxEnabled || slamId == 0 || released) return
        soundPool?.play(slamId, 0.80f, 0.80f, 4, 0, 1.0f)
    }

    fun playBossWarn() {
        if (!sfxEnabled || warnId == 0 || released) return
        soundPool?.play(warnId, 0.76f, 0.76f, 4, 0, 1.0f)
    }

    fun playVehicle() {
        if (!sfxEnabled || vehicleId == 0 || released) return
        soundPool?.play(vehicleId, 0.72f, 0.72f, 3, 0, 1.0f)
    }

    fun playEcho() {
        if (!sfxEnabled || echoId == 0 || released) return
        soundPool?.play(echoId, 0.72f, 0.72f, 3, 0, 1.0f)
    }

    fun playVictory() {
        if (!sfxEnabled || victoryId == 0 || released) return
        soundPool?.play(victoryId, 0.82f, 0.82f, 5, 0, 1.0f)
    }

    fun playDefeat() {
        if (!sfxEnabled || defeatId == 0 || released) return
        soundPool?.play(defeatId, 0.76f, 0.76f, 5, 0, 1.0f)
    }

    fun playUiClick() {
        if (!sfxEnabled || clickId == 0 || released) return
        val now = System.currentTimeMillis()
        if (now - lastClickMs < 40L) return
        lastClickMs = now
        soundPool?.play(clickId, 0.34f, 0.34f, 1, 0, 1.0f)
    }

    fun release() {
        released = true
        musicWantPlay = false
        musicPrepared = false
        focusRequest?.let { req -> runCatching { audioManager?.abandonAudioFocusRequest(req) } }
        focusRequest = null
        hasFocus = false
        runCatching { musicPlayer?.release() }
        musicPlayer = null
        runCatching { soundPool?.release() }
        soundPool = null
        coinId = 0; hitId = 0; shotId = 0; levelId = 0; hurtId = 0; slamId = 0
        synthId = 0; warnId = 0; victoryId = 0; defeatId = 0; vehicleId = 0
        echoId = 0; crateId = 0; clickId = 0
        ioExecutor.shutdownNow()
    }

    private fun synthPulse(duration: Float, f0: Float, f1: Float, gain: Float, noise: Float): ShortArray {
        val count = (sampleRate * duration).toInt().coerceAtLeast(1)
        val attackSamples = (sampleRate * 0.002f).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        var seed = 0x1337CAFE
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val freq = f0 + (f1 - f0) * t
            phase += 2.0 * PI * freq / sampleRate
            seed = seed * 1664525 + 1013904223
            val n = ((seed ushr 16) and 0xFFFF) / 32768f - 1f
            val attack = if (i < attackSamples) i.toFloat() / attackSamples else 1f
            val env = attack * exp(-t * 4.8f) * (1f - t)
            val s = (sin(phase).toFloat() * (1f - noise) + n * noise) * env * gain
            out[i] = (s.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }
        return out
    }

    private fun synthSiren(duration: Float, fLow: Float, fHigh: Float, gain: Float): ShortArray {
        val count = (sampleRate * duration).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val pulse = 0.5f + 0.5f * sin(t * 2f * PI.toFloat() * 2f)
            val freq = fLow + (fHigh - fLow) * pulse
            phase += 2.0 * PI * freq / sampleRate
            val env = (if (t < 0.08f) t / 0.08f else 1f) * (1f - t * 0.35f)
            val s = (sin(phase).toFloat() * 0.72f + sin(phase * 2.0).toFloat() * 0.28f) * env * gain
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
            val env = exp(-u * 3.4f) * (if (u < 0.05f) u / 0.05f else 1f)
            var sum = 0f
            for (k in freqs.indices) {
                val delay = k * 0.036f
                if (t >= delay) {
                    sum += sin(2.0 * PI * freqs[k] * (t - delay)).toFloat() / freqs.size
                }
            }
            out[i] = ((sum * env * gain).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }
        return out
    }
}
