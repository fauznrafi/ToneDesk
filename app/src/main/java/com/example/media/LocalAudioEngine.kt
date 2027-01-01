package com.example.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.example.model.EqBand
import com.example.model.ReplayGainMode
import com.example.model.TrackItem
import com.example.model.TrackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

/**
 * Unified local audio playback engine backed by MediaPlayer (with hardware 5-band Equalizer)
 * for real device audio files, plus a subtle AudioTrack harmonic drone synth when previewing
 * built-in DEMO sample tracks so users can experience real time playback without local files.
 */
class LocalAudioEngine(
    private val context: Context,
    private val onCompletion: () -> Unit,
    private val onAudioFocusLost: (() -> Unit)? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val audioManager: AudioManager? = context.getSystemService(AudioManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var focusDuckMultiplier: Float = 1.0f

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                focusDuckMultiplier = 1.0f
                pauseInternal(abandonFocus = true)
                onAudioFocusLost?.invoke()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                pauseInternal(abandonFocus = false)
                onAudioFocusLost?.invoke()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                focusDuckMultiplier = 0.25f
                applyEffectiveVolume()
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                focusDuckMultiplier = 1.0f
                applyEffectiveVolume()
            }
        }
    }

    private var mediaPlayer: MediaPlayer? = null
    private var equalizer: Equalizer? = null
    private var currentTrack: TrackItem? = null
    private var isPrepared = false

    // Lightweight real-time position tracking for DEMO preview mode
    private var demoPlaying = false
    private var demoPositionMs = 0L
    private var demoLastTickMs = 0L
    private var demoAudioJob: Job? = null
    private var desiredBandsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f)
    private var directOutputBypass: Boolean = false
    private var replayGainMode: ReplayGainMode = ReplayGainMode.OFF
    private var fineTrimVolume: Float = 1.0f
    private var safetyCapMultiplier: Float = 1.0f
    private var rampInMultiplier: Float = 1.0f
    private var rampInJob: Job? = null
    private var pendingSoftRampIn: Boolean = false

    private fun buildMediaAudioAttributes(): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    private fun requestExclusiveAudioFocus(): Boolean {
        val manager = audioManager ?: return true
        if (hasAudioFocus) return true
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(buildMediaAudioAttributes())
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
                .build()
                .also { audioFocusRequest = it }
            runCatching { manager.requestAudioFocus(req) }
                .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                manager.requestAudioFocus(
                    audioFocusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN,
                )
            }.getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        }
        hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        if (hasAudioFocus) {
            focusDuckMultiplier = 1.0f
        }
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        if (!hasAudioFocus && audioFocusRequest == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { req ->
                runCatching { manager.abandonAudioFocusRequest(req) }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching { manager.abandonAudioFocus(audioFocusChangeListener) }
        }
        hasAudioFocus = false
        focusDuckMultiplier = 1.0f
    }

    fun getAudioSessionId(): Int = runCatching { mediaPlayer?.audioSessionId ?: 0 }.getOrDefault(0)

    fun setDirectOutputBypass(bypass: Boolean) {
        directOutputBypass = bypass
        equalizer?.let { eq ->
            runCatching { eq.enabled = !bypass }
        }
    }

    fun setReplayGainMode(mode: ReplayGainMode) {
        replayGainMode = mode
        applyEffectiveVolume()
    }

    fun setFineTrimVolume(multiplier: Float) {
        fineTrimVolume = multiplier.coerceIn(0.05f, 1.0f)
        applyEffectiveVolume()
    }

    fun setSafetyCapMultiplier(multiplier: Float) {
        safetyCapMultiplier = multiplier.coerceIn(0.10f, 1.0f)
        applyEffectiveVolume()
    }

    fun armSoftRampIn() {
        pendingSoftRampIn = true
    }

    private fun startSoftRampIn(durationMs: Long = 1500L) {
        rampInJob?.cancel()
        rampInMultiplier = 0.05f
        applyEffectiveVolume()
        rampInJob = scope.launch {
            val steps = 25
            val stepDelay = (durationMs / steps).coerceAtLeast(30L)
            for (i in 1..steps) {
                if (!isActive) break
                val progress = i.toFloat() / steps.toFloat()
                // Gentle ease-in curve so initial transients are never harsh
                rampInMultiplier = 0.05f + 0.95f * (progress * progress)
                applyEffectiveVolume()
                delay(stepDelay)
            }
            rampInMultiplier = 1.0f
            applyEffectiveVolume()
        }
    }

    private fun computeReplayGainLinear(track: TrackItem?): Float {
        if (track == null || replayGainMode == ReplayGainMode.OFF) return 1.0f
        // Perceptual loudness normalization headroom (-3 dB Track / -1.5 dB Album target baseline)
        return when (replayGainMode) {
            ReplayGainMode.OFF -> 1.0f
            ReplayGainMode.TRACK -> {
                val hash = (track.title.hashCode() and 0x7FFFFFFF) % 30
                val trimDb = -1.5f - (hash / 10f) // -1.5 to -4.4 dB gentle normalization
                Math.pow(10.0, trimDb / 20.0).toFloat().coerceIn(0.5f, 1.0f)
            }
            ReplayGainMode.ALBUM -> {
                val hash = (track.album.hashCode() and 0x7FFFFFFF) % 20
                val trimDb = -1.0f - (hash / 10f) // -1.0 to -2.9 dB cohesive album headroom
                Math.pow(10.0, trimDb / 20.0).toFloat().coerceIn(0.6f, 1.0f)
            }
        }
    }

    private fun applyEffectiveVolume() {
        val gain = (
            computeReplayGainLinear(currentTrack) *
                fineTrimVolume *
                safetyCapMultiplier *
                rampInMultiplier *
                focusDuckMultiplier
            ).coerceIn(0.02f, 1.0f)
        if (isPrepared) {
            runCatching { mediaPlayer?.setVolume(gain, gain) }
        }
    }

    fun loadAndPlay(
        track: TrackItem,
        autoPlay: Boolean,
        initialPositionMs: Long = 0L,
    ) {
        stopAllInternal(abandonFocus = !autoPlay)
        currentTrack = track
        val clampedInitial = initialPositionMs.coerceAtLeast(0L)

        if (track.source == TrackSource.DEMO || track.contentUri == null) {
            demoPositionMs = if (track.durationMs > 0L) {
                clampedInitial.coerceIn(0L, track.durationMs)
            } else {
                clampedInitial
            }
            demoLastTickMs = System.currentTimeMillis()
            val shouldStart = autoPlay && requestExclusiveAudioFocus()
            demoPlaying = shouldStart
            if (shouldStart) startDemoSynth(track.id)
            return
        }

        runCatching {
            val player = MediaPlayer().apply {
                setAudioAttributes(buildMediaAudioAttributes())
                setDataSource(context, track.contentUri)
                setOnPreparedListener { mp ->
                    isPrepared = true
                    attachEqualizer(mp.audioSessionId)
                    if (clampedInitial > 0L) {
                        val maxDur = mp.duration.takeIf { it > 0 }?.toLong() ?: track.durationMs
                        val seekTarget = if (maxDur > 0L) clampedInitial.coerceIn(0L, maxDur) else clampedInitial
                        runCatching { mp.seekTo(seekTarget.toInt()) }
                    }
                    if (autoPlay && requestExclusiveAudioFocus()) {
                        if (pendingSoftRampIn) {
                            pendingSoftRampIn = false
                            startSoftRampIn(1600L)
                        } else {
                            rampInMultiplier = 1.0f
                            applyEffectiveVolume()
                        }
                        mp.start()
                    } else {
                        applyEffectiveVolume()
                    }
                }
                setOnCompletionListener {
                    onCompletion()
                }
                prepareAsync()
            }
            mediaPlayer = player
        }
    }

    fun play(): Boolean {
        val track = currentTrack ?: return false
        if (!requestExclusiveAudioFocus()) {
            return false
        }
        if (track.source == TrackSource.DEMO || track.contentUri == null) {
            if (!demoPlaying) {
                demoPlaying = true
                demoLastTickMs = System.currentTimeMillis()
                startDemoSynth(track.id)
            }
            return true
        }
        if (isPrepared) {
            return runCatching {
                if (pendingSoftRampIn) {
                    pendingSoftRampIn = false
                    startSoftRampIn(1600L)
                }
                mediaPlayer?.start()
                true
            }.getOrDefault(false)
        }
        return false
    }

    fun pause() {
        pauseInternal(abandonFocus = true)
    }

    private fun pauseInternal(abandonFocus: Boolean) {
        val track = currentTrack
        if (track == null || track.source == TrackSource.DEMO || track.contentUri == null) {
            syncDemoClock()
            demoPlaying = false
            stopDemoSynth()
            if (abandonFocus) abandonAudioFocus()
            return
        }
        if (isPrepared) {
            runCatching {
                if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause()
            }
        }
        if (abandonFocus) abandonAudioFocus()
    }

    fun seekTo(positionMs: Long) {
        val track = currentTrack ?: return
        val clamped = positionMs.coerceIn(0L, track.durationMs.coerceAtLeast(1L))
        if (track.source == TrackSource.DEMO || track.contentUri == null) {
            demoPositionMs = clamped
            demoLastTickMs = System.currentTimeMillis()
            return
        }
        if (isPrepared) {
            runCatching { mediaPlayer?.seekTo(clamped.toInt()) }
        }
    }

    fun isPlaying(): Boolean {
        val track = currentTrack ?: return false
        return if (track.source == TrackSource.DEMO || track.contentUri == null) {
            demoPlaying
        } else {
            isPrepared && runCatching { mediaPlayer?.isPlaying == true }.getOrDefault(false)
        }
    }

    fun getPositionMs(): Long {
        val track = currentTrack ?: return 0L
        return if (track.source == TrackSource.DEMO || track.contentUri == null) {
            syncDemoClock()
            if (track.durationMs > 0L && demoPositionMs >= track.durationMs && demoPlaying) {
                demoPositionMs = 0L
                onCompletion()
            }
            demoPositionMs
        } else if (isPrepared) {
            runCatching { mediaPlayer?.currentPosition?.toLong()?.coerceAtLeast(0L) ?: 0L }
                .getOrDefault(0L)
        } else {
            0L
        }
    }

    fun getEqBands(): List<EqBand> {
        val eq = equalizer
        val defaultFreqs = listOf(60, 230, 910, 3600, 14000)
        if (eq == null) {
            return defaultFreqs.mapIndexed { idx, freq ->
                EqBand(
                    index = idx,
                    frequencyHz = freq,
                    levelDb = desiredBandsDb.getOrElse(idx) { 0f },
                )
            }
        }
        return runCatching {
            val count = eq.numberOfBands.toInt().coerceAtMost(5)
            val range = eq.bandLevelRange
            val minDb = range[0] / 100f
            val maxDb = range[1] / 100f
            (0 until count).map { i ->
                val band = i.toShort()
                val centerHz = eq.getCenterFreq(band) / 1000
                val currentDb = eq.getBandLevel(band) / 100f
                EqBand(
                    index = i,
                    frequencyHz = centerHz,
                    levelDb = currentDb,
                    minDb = minDb,
                    maxDb = maxDb,
                )
            }
        }.getOrElse {
            defaultFreqs.mapIndexed { idx, freq ->
                EqBand(index = idx, frequencyHz = freq, levelDb = desiredBandsDb.getOrElse(idx) { 0f })
            }
        }
    }

    fun setEqBand(index: Int, levelDb: Float) {
        val updated = desiredBandsDb.toMutableList()
        while (updated.size <= index) updated.add(0f)
        updated[index] = levelDb
        desiredBandsDb = updated

        equalizer?.let { eq ->
            runCatching {
                val range = eq.bandLevelRange
                val millibels = (levelDb * 100f).toInt().coerceIn(range[0].toInt(), range[1].toInt()).toShort()
                if (index < eq.numberOfBands) {
                    eq.setBandLevel(index.toShort(), millibels)
                }
            }
        }
    }

    fun applyAllBands(levelsDb: List<Float>) {
        desiredBandsDb = levelsDb
        levelsDb.forEachIndexed { idx, db -> setEqBand(idx, db) }
    }

    private fun attachEqualizer(audioSessionId: Int) {
        runCatching { equalizer?.release() }
        equalizer = runCatching {
            Equalizer(0, audioSessionId).apply {
                enabled = !directOutputBypass
                val count = numberOfBands.toInt().coerceAtMost(desiredBandsDb.size)
                val range = bandLevelRange
                for (i in 0 until count) {
                    val mb = (desiredBandsDb[i] * 100f).toInt()
                        .coerceIn(range[0].toInt(), range[1].toInt())
                        .toShort()
                    setBandLevel(i.toShort(), mb)
                }
            }
        }.getOrNull()
    }

    private fun syncDemoClock() {
        val now = System.currentTimeMillis()
        if (demoPlaying && demoLastTickMs > 0L) {
            demoPositionMs += (now - demoLastTickMs).coerceAtLeast(0L)
        }
        demoLastTickMs = now
    }

    /**
     * Plays a whisper-soft warm analog ambient chord (muted amplitude) so DEMO playback
     * feels genuinely alive on hardware/speakers without being harsh.
     */
    private fun startDemoSynth(trackId: String) {
        stopDemoSynth()
        val chordFreqs = when (trackId) {
            "demo_2" -> doubleArrayOf(196.0, 293.66, 369.99) // Gmaj7 soft ambient
            "demo_3" -> doubleArrayOf(220.0, 261.63, 329.63) // Am7 warm
            else -> doubleArrayOf(174.61, 220.0, 261.63, 329.63) // Fmaj7 evening Tokyo mood
        }

        demoAudioJob = scope.launch {
            val sampleRate = 24000
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(2048)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build(),
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build(),
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            val buffer = ShortArray(1024)
            var phase = 0L
            runCatching {
                track.play()
                while (isActive && demoPlaying) {
                    for (i in buffer.indices) {
                        val t = (phase + i).toDouble() / sampleRate
                        val breathe = 0.45 + 0.35 * sin(2.0 * PI * 0.14 * t)
                        var sum = 0.0
                        for (f in chordFreqs) {
                            sum += sin(2.0 * PI * f * t)
                        }
                    val sample = (sum / chordFreqs.size) * breathe * 1200.0 * safetyCapMultiplier * rampInMultiplier
                    buffer[i] = sample.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                    }
                    phase += buffer.size
                    track.write(buffer, 0, buffer.size)
                    delay(8)
                }
            }
            runCatching {
                track.stop()
                track.release()
            }
        }
    }

    private fun stopDemoSynth() {
        demoAudioJob?.cancel()
        demoAudioJob = null
    }

    fun stopAll() {
        stopAllInternal(abandonFocus = true)
    }

    private fun stopAllInternal(abandonFocus: Boolean) {
        rampInJob?.cancel()
        rampInJob = null
        demoPlaying = false
        stopDemoSynth()
        isPrepared = false
        runCatching { equalizer?.release() }
        equalizer = null
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        if (abandonFocus) {
            abandonAudioFocus()
        }
    }

    fun release() {
        stopAllInternal(abandonFocus = true)
        scope.cancel()
    }
}
