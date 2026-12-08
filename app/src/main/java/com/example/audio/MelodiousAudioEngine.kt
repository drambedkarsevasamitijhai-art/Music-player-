package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import com.example.data.SongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure real-audio MediaPlayer engine (zero fake/synthesized audio):
 * - Streams real recorded songs over HTTPS with redirect resolution
 * - Plays original local MP3/M4A/WAV/FLAC songs imported from the user's device
 * - Dual-deck equal-power Smooth Crossfade (overlapping outgoing fade-out & incoming fade-in)
 * - Hardware 5-band Equalizer, BassBoost, and Speed / Slowed+Chill pitch DSP
 * - Synchronized Dual Bluetooth secondary MediaPlayer routing, independent volume,
 *   sync offset, and L/R ear-share split mode
 */
class MelodiousAudioEngine(
    private val context: Context,
    private val bluetoothRouter: BluetoothAudioRouter,
    private val onTrackCompleted: () -> Unit,
    private val onPlaybackError: (String) -> Unit
) {
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sessionCounter = AtomicLong(0L)
    private var mediaPrepareJob: Job? = null
    private var mediaProgressJob: Job? = null
    private var crossfadeJob: Job? = null

    private var mediaPlayerA: MediaPlayer? = null
    private var mediaPlayerB: MediaPlayer? = null
    private var equalizerA: Equalizer? = null
    private var bassBoostA: BassBoost? = null

    // Outgoing deck kept alive during Smooth Crossfade
    private var outgoingPlayerA: MediaPlayer? = null
    private var outgoingPlayerB: MediaPlayer? = null
    private var outgoingEqualizer: Equalizer? = null
    private var outgoingBassBoost: BassBoost? = null

    @Volatile
    private var currentEffects: AudioEffectsState = AudioEffectsState()

    @Volatile
    private var fadeMultiplier: Float = 1.0f

    @Volatile
    private var incomingGain: Float = 1.0f

    @Volatile
    private var outgoingGain: Float = 0.0f

    @Volatile
    private var isPlayingFlag: Boolean = false

    private var activeSong: SongEntity? = null

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _isCrossfading = MutableStateFlow(false)
    val isCrossfading: StateFlow<Boolean> = _isCrossfading.asStateFlow()

    private val _visualizerBars = MutableStateFlow(List(16) { 0.10f })
    val visualizerBars: StateFlow<List<Float>> = _visualizerBars.asStateFlow()

    fun applyEffects(effects: AudioEffectsState) {
        currentEffects = effects
        applyHardwareEffectsToActivePlayers()
    }

    fun setFadeMultiplier(multiplier: Float) {
        fadeMultiplier = multiplier.coerceIn(0f, 1f)
        markRoutingChanged()
    }

    fun markRoutingChanged() {
        val btState = bluetoothRouter.state.value
        val split = btState.splitStereoMode && btState.isDualHardwareActive
        val inVolA = (btState.deviceAVolume * fadeMultiplier * incomingGain).coerceIn(0f, 1f)
        val inVolB = (btState.deviceBVolume * fadeMultiplier * incomingGain).coerceIn(0f, 1f)
        val outVolA = (btState.deviceAVolume * fadeMultiplier * outgoingGain).coerceIn(0f, 1f)
        val outVolB = (btState.deviceBVolume * fadeMultiplier * outgoingGain).coerceIn(0f, 1f)

        mediaPlayerA?.let { mp ->
            runCatching {
                mp.setPreferredDevice(btState.effectivePreferredDeviceA)
                mp.setVolume(inVolA, if (split) 0f else inVolA)
            }
        }
        mediaPlayerB?.let { mp ->
            runCatching {
                mp.setPreferredDevice(btState.deviceB?.deviceInfo)
                mp.setVolume(if (split) 0f else inVolB, inVolB)
            }
        }
        outgoingPlayerA?.let { mp ->
            runCatching {
                mp.setVolume(outVolA, if (split) 0f else outVolA)
            }
        }
        outgoingPlayerB?.let { mp ->
            runCatching {
                mp.setVolume(if (split) 0f else outVolB, outVolB)
            }
        }
    }

    private fun attachAudioEffects(sessionId: Int) {
        releaseActiveAudioEffects()
        if (sessionId <= 0) return
        runCatching {
            equalizerA = Equalizer(0, sessionId).apply { enabled = true }
        }
        runCatching {
            bassBoostA = BassBoost(0, sessionId).apply { enabled = true }
        }
        applyHardwareEffectsToActivePlayers()
    }

    private fun applyHardwareEffectsToActivePlayers() {
        val fx = currentEffects
        equalizerA?.let { eq ->
            runCatching {
                val bands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minLvl = range[0].toInt()
                val maxLvl = range[1].toInt()
                for (b in 0 until bands) {
                    val presetIdx = b.coerceAtMost(fx.eqPreset.bandLevelsMb.lastIndex)
                    val target = fx.eqPreset.bandLevelsMb[presetIdx].toInt().coerceIn(minLvl, maxLvl)
                    eq.setBandLevel(b.toShort(), target.toShort())
                }
            }
        }
        bassBoostA?.let { bb ->
            runCatching {
                val strength = (fx.bassBoostStrength * 1000f).toInt().coerceIn(0, 1000).toShort()
                if (bb.strengthSupported) {
                    bb.setStrength(strength)
                }
                bb.enabled = strength > 0
            }
        }
        val speed = fx.effectiveSpeed
        val pitch = fx.effectivePitch
        listOfNotNull(mediaPlayerA, mediaPlayerB).forEach { mp ->
            runCatching {
                val params = mp.playbackParams
                params.speed = speed
                params.pitch = pitch
                mp.playbackParams = params
            }
        }
    }

    private fun releaseActiveAudioEffects() {
        equalizerA?.let { runCatching { it.release() } }
        equalizerA = null
        bassBoostA?.let { runCatching { it.release() } }
        bassBoostA = null
    }

    private fun releaseOutgoingDeck() {
        crossfadeJob?.cancel()
        crossfadeJob = null
        outgoingGain = 0f
        _isCrossfading.value = false
        outgoingEqualizer?.let { runCatching { it.release() } }
        outgoingEqualizer = null
        outgoingBassBoost?.let { runCatching { it.release() } }
        outgoingBassBoost = null
        outgoingPlayerA?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        outgoingPlayerA = null
        outgoingPlayerB?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        outgoingPlayerB = null
    }

    fun playSong(song: SongEntity, startMs: Long = 0L, softFadeInMs: Long = 0L) {
        stopInternal()
        fadeMultiplier = 1.0f
        incomingGain = if (softFadeInMs > 0L) 0f else 1f
        activeSong = song
        val durMs = (song.durationSec.coerceAtLeast(1)) * 1000L
        _durationMs.value = durMs
        _positionMs.value = startMs.coerceIn(0L, durMs)

        val uriToPlay = song.localUri
        if (uriToPlay.isNullOrBlank()) {
            onPlaybackError("Audio stream unavailable for \"${song.title}\".")
            return
        }
        startRealMediaPlayback(song, uriToPlay, startMs, crossfadeMs = softFadeInMs, hasOutgoing = false)
    }

    /**
     * Smoothly transitions from the currently playing song to [song] over [crossfadeMs]
     * using an equal-power overlapping fade-out / fade-in curve (no abrupt stop or cut).
     */
    fun crossfadeToSong(song: SongEntity, crossfadeMs: Long) {
        val uriToPlay = song.localUri
        if (uriToPlay.isNullOrBlank()) {
            onPlaybackError("Audio stream unavailable for \"${song.title}\".")
            return
        }

        // Release any previous lingering outgoing deck first
        releaseOutgoingDeck()
        mediaPrepareJob?.cancel()
        mediaPrepareJob = null
        mediaProgressJob?.cancel()
        mediaProgressJob = null

        val prevA = mediaPlayerA
        val prevB = mediaPlayerB
        val prevActive = prevA != null && runCatching { prevA.isPlaying }.getOrDefault(false)

        if (prevActive && crossfadeMs >= 500L) {
            // Detach completion/error callbacks so finishing the outgoing song doesn't double-skip
            runCatching {
                prevA?.setOnCompletionListener(null)
                prevA?.setOnErrorListener(null)
            }
            outgoingPlayerA = prevA
            outgoingPlayerB = prevB
            outgoingEqualizer = equalizerA
            outgoingBassBoost = bassBoostA
            mediaPlayerA = null
            mediaPlayerB = null
            equalizerA = null
            bassBoostA = null

            outgoingGain = 1.0f
            incomingGain = 0.0f
            _isCrossfading.value = true
        } else {
            releaseMediaPlayers()
            outgoingGain = 0.0f
            incomingGain = if (crossfadeMs >= 500L) 0.0f else 1.0f
        }

        fadeMultiplier = 1.0f
        activeSong = song
        val durMs = (song.durationSec.coerceAtLeast(1)) * 1000L
        _durationMs.value = durMs
        _positionMs.value = 0L

        startRealMediaPlayback(
            song = song,
            uriString = uriToPlay,
            startMs = 0L,
            crossfadeMs = crossfadeMs.coerceIn(500L, 8000L),
            hasOutgoing = prevActive && crossfadeMs >= 500L
        )
    }

    fun pause() {
        sessionCounter.incrementAndGet()
        isPlayingFlag = false
        _isBuffering.value = false
        mediaPrepareJob?.cancel()
        mediaPrepareJob = null
        releaseOutgoingDeck()
        incomingGain = 1.0f
        mediaPlayerA?.let { mp -> runCatching { if (mp.isPlaying) mp.pause() } }
        mediaPlayerB?.let { mp -> runCatching { if (mp.isPlaying) mp.pause() } }
        mediaProgressJob?.cancel()
        mediaProgressJob = null
        _visualizerBars.value = List(16) { 0.08f }
    }

    fun resume() {
        val song = activeSong ?: return
        fadeMultiplier = 1.0f
        incomingGain = 1.0f
        markRoutingChanged()
        val mpA = mediaPlayerA
        if (mpA != null) {
            runCatching {
                mpA.start()
                applyHardwareEffectsToActivePlayers()
                mediaPlayerB?.let { mpB ->
                    val offset = bluetoothRouter.state.value.syncOffsetMs
                    mpB.seekTo((mpA.currentPosition + offset).coerceAtLeast(0))
                    mpB.start()
                }
            }
            isPlayingFlag = true
            startMediaProgressLoop()
        } else {
            playSong(song, _positionMs.value)
        }
    }

    fun seekTo(targetMs: Long) {
        val dur = _durationMs.value.coerceAtLeast(1000L)
        val clamped = targetMs.coerceIn(0L, dur)
        _positionMs.value = clamped
        val mpA = mediaPlayerA ?: return
        runCatching {
            mpA.seekTo(clamped.toInt())
            mediaPlayerB?.let { mpB ->
                val offset = bluetoothRouter.state.value.syncOffsetMs
                mpB.seekTo((clamped.toInt() + offset).coerceIn(0, dur.toInt()))
            }
        }
    }

    fun release() {
        stopInternal()
    }

    private fun stopInternal() {
        sessionCounter.incrementAndGet()
        isPlayingFlag = false
        _isBuffering.value = false
        mediaPrepareJob?.cancel()
        mediaPrepareJob = null
        mediaProgressJob?.cancel()
        mediaProgressJob = null
        releaseOutgoingDeck()
        releaseMediaPlayers()
        incomingGain = 1.0f
        _visualizerBars.value = List(16) { 0.08f }
    }

    private fun releaseMediaPlayers() {
        releaseActiveAudioEffects()
        mediaPlayerA?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayerA = null
        mediaPlayerB?.let { mp ->
            runCatching {
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayerB = null
    }

    private fun startRealMediaPlayback(
        song: SongEntity,
        uriString: String,
        startMs: Long,
        crossfadeMs: Long,
        hasOutgoing: Boolean
    ) {
        val mySession = sessionCounter.incrementAndGet()
        isPlayingFlag = true
        _isBuffering.value = !hasOutgoing

        mediaPrepareJob = engineScope.launch(Dispatchers.IO) {
            try {
                val isHttp = uriString.startsWith("http://", ignoreCase = true) ||
                    uriString.startsWith("https://", ignoreCase = true)
                val isLocalFile = uriString.startsWith("file://", ignoreCase = true)
                val finalSource = if (isHttp) {
                    AudiusMusicClient.resolveStreamUrl(uriString)
                } else if (isLocalFile) {
                    Uri.parse(uriString).path ?: uriString
                } else {
                    uriString
                }

                if (sessionCounter.get() != mySession || !isPlayingFlag) return@launch

                val btState = bluetoothRouter.state.value
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()

                val mpA = MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    when {
                        isHttp || isLocalFile -> setDataSource(finalSource)
                        else -> setDataSource(context, Uri.parse(finalSource))
                    }
                    prepare()
                }

                if (sessionCounter.get() != mySession || !isPlayingFlag) {
                    runCatching { mpA.release() }
                    return@launch
                }

                val actualDur = mpA.duration.toLong().takeIf { it > 1000L }
                    ?: (song.durationSec.coerceAtLeast(30) * 1000L)
                _durationMs.value = actualDur

                val split = btState.splitStereoMode && btState.isDualHardwareActive
                val initialGain = if (crossfadeMs >= 500L) 0f else 1f
                incomingGain = initialGain
                val volA = (btState.deviceAVolume * fadeMultiplier * initialGain).coerceIn(0f, 1f)
                btState.effectivePreferredDeviceA?.let { mpA.setPreferredDevice(it) }
                mpA.setVolume(volA, if (split) 0f else volA)
                if (startMs > 0L) {
                    mpA.seekTo(startMs.toInt().coerceAtMost(actualDur.toInt()))
                }

                var mpB: MediaPlayer? = null
                if (btState.isDualHardwareActive && btState.deviceB != null) {
                    mpB = runCatching {
                        MediaPlayer().apply {
                            setAudioAttributes(attrs)
                            when {
                                isHttp || isLocalFile -> setDataSource(finalSource)
                                else -> setDataSource(context, Uri.parse(finalSource))
                            }
                            prepare()
                            setPreferredDevice(btState.deviceB!!.deviceInfo)
                            val volB = (btState.deviceBVolume * fadeMultiplier * initialGain).coerceIn(0f, 1f)
                            setVolume(if (split) 0f else volB, volB)
                            val targetB = (startMs.toInt() + btState.syncOffsetMs).coerceIn(0, actualDur.toInt())
                            if (targetB > 0) seekTo(targetB)
                        }
                    }.getOrNull()
                }

                mpA.setOnCompletionListener {
                    if (sessionCounter.get() == mySession) {
                        isPlayingFlag = false
                        onTrackCompleted()
                    }
                }
                mpA.setOnErrorListener { _, _, _ ->
                    if (sessionCounter.get() == mySession) {
                        isPlayingFlag = false
                        _isBuffering.value = false
                        releaseOutgoingDeck()
                        onPlaybackError("Could not stream \"${song.title}\". Check internet or try next track.")
                    }
                    true
                }

                withContext(Dispatchers.Main) {
                    if (sessionCounter.get() != mySession || !isPlayingFlag) {
                        runCatching { mpA.release() }
                        runCatching { mpB?.release() }
                        return@withContext
                    }
                    mediaPlayerA = mpA
                    mediaPlayerB = mpB
                    _isBuffering.value = false
                    mpA.start()
                    mpB?.start()
                    attachAudioEffects(mpA.audioSessionId)
                    startMediaProgressLoop()

                    if (crossfadeMs >= 500L) {
                        runCrossfadeRamp(mySession, crossfadeMs, hasOutgoing)
                    } else {
                        incomingGain = 1.0f
                        markRoutingChanged()
                    }
                }
            } catch (_: Exception) {
                if (sessionCounter.get() == mySession && isPlayingFlag) {
                    isPlayingFlag = false
                    _isBuffering.value = false
                    releaseOutgoingDeck()
                    onPlaybackError("Unable to load audio for \"${song.title}\". Check internet connection.")
                }
            }
        }
    }

    private fun runCrossfadeRamp(sessionId: Long, durationMs: Long, hasOutgoing: Boolean) {
        crossfadeJob?.cancel()
        _isCrossfading.value = true
        crossfadeJob = engineScope.launch {
            val stepMs = 40L
            val steps = (durationMs / stepMs).toInt().coerceAtLeast(10)
            for (step in 1..steps) {
                if (!isActive || sessionCounter.get() != sessionId || !isPlayingFlag) {
                    break
                }
                val t = step.toFloat() / steps.toFloat()
                // Equal-power crossfade curve: silky seamless energy transition with zero dip
                incomingGain = sin(t * PI * 0.5).toFloat().coerceIn(0f, 1f)
                outgoingGain = if (hasOutgoing) {
                    cos(t * PI * 0.5).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
                markRoutingChanged()
                delay(stepMs)
            }
            if (sessionCounter.get() == sessionId) {
                incomingGain = 1.0f
                outgoingGain = 0.0f
                markRoutingChanged()
                withContext(Dispatchers.Main) {
                    releaseOutgoingDeck()
                }
            }
        }
    }

    private fun startMediaProgressLoop() {
        mediaProgressJob?.cancel()
        mediaProgressJob = engineScope.launch {
            var tick = 0
            while (isActive && isPlayingFlag) {
                val mp = mediaPlayerA ?: break
                try {
                    if (mp.isPlaying) {
                        _positionMs.value = mp.currentPosition.toLong()
                        tick++
                        _visualizerBars.value = List(16) { idx ->
                            val centerBoost = 1f - abs(idx - 7.5f) / 10.5f
                            val wave = 0.42f + 0.52f * sin(tick * 0.30f + idx * 0.52f).toFloat()
                            (wave * centerBoost).coerceIn(0.14f, 0.96f)
                        }
                    }
                } catch (_: Exception) {
                    break
                }
                delay(110L)
            }
        }
    }
}
