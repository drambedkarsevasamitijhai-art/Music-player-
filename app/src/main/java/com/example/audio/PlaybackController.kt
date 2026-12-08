package com.example.audio

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.PlaylistCatalogLoader
import com.example.data.PrefsRepository
import com.example.data.SongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RepeatMode {
    OFF, ALL, ONE
}

data class PlaybackState(
    val currentSong: SongEntity? = null,
    val queue: List<SongEntity> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val backgroundServiceActive: Boolean = false,
    val hidePrivateNotifTitle: Boolean = true,
    val visualizerBars: List<Float> = List(16) { 0.10f },
    val errorMessage: String? = null,
    val effects: AudioEffectsState = AudioEffectsState(),
    val recentlyPlayed: List<SongEntity> = emptyList()
)

class PlaybackController(
    private val context: Context,
    val bluetoothRouter: BluetoothAudioRouter,
    private val prefsRepository: PrefsRepository,
    private val musicRepository: com.example.data.MusicRepository,
    private val offlineAudioManager: OfflineAudioManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var focusRequest: AudioFocusRequest? = null

    @Volatile
    private var offlineModeEnabled: Boolean = false

    @Volatile
    private var autoCacheOnPlay: Boolean = true

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val engine = MelodiousAudioEngine(
        context = context,
        bluetoothRouter = bluetoothRouter,
        onTrackCompleted = {
            scope.launch { handleTrackCompleted() }
        },
        onPlaybackError = { msg ->
            scope.launch {
                _state.update { it.copy(isPlaying = false, isBuffering = false, errorMessage = msg) }
            }
        }
    )

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pause()
            AudioManager.AUDIOFOCUS_GAIN -> {
                // Keep manual control clean
            }
        }
    }

    init {
        scope.launch {
            engine.positionMs.collect { pos ->
                _state.update { it.copy(positionMs = pos) }
                checkCrossfadeWindow(pos)
            }
        }
        scope.launch {
            engine.durationMs.collect { dur ->
                _state.update { it.copy(durationMs = dur) }
            }
        }
        scope.launch {
            engine.isBuffering.collect { buffering ->
                _state.update { it.copy(isBuffering = buffering) }
            }
        }
        scope.launch {
            engine.isCrossfading.collect { active ->
                _state.update { it.copy(effects = it.effects.copy(isCrossfading = active)) }
            }
        }
        scope.launch {
            engine.visualizerBars.collect { bars ->
                _state.update { it.copy(visualizerBars = bars) }
            }
        }
        scope.launch {
            prefsRepository.prefsFlow.collect { prefs ->
                offlineModeEnabled = prefs.offlineModeEnabled
                autoCacheOnPlay = prefs.autoCacheOnPlay
                bluetoothRouter.applyPreferences(
                    dualEnabled = prefs.dualBtEnabled,
                    volA = prefs.deviceAVolume,
                    volB = prefs.deviceBVolume,
                    offsetMs = prefs.syncOffsetMs,
                    splitStereo = prefs.splitStereoMode
                )
                engine.markRoutingChanged()
                _state.update {
                    it.copy(
                        hidePrivateNotifTitle = prefs.hidePrivateNotifTitle,
                        effects = it.effects.copy(crossfadeSec = prefs.crossfadeSec)
                    )
                }
            }
        }
    }

    fun consumeError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private var resolveJob: kotlinx.coroutines.Job? = null
    private var preResolveJob: kotlinx.coroutines.Job? = null
    private var sleepTimerJob: kotlinx.coroutines.Job? = null
    private var plannedNextIndex: Int? = null
    private var preResolvedNextSong: SongEntity? = null
    private var preResolvedForSongId: String? = null
    private var crossfadeTriggeredForSongId: String? = null

    // Non-repeating shuffle history: ensures zero song repeats until every track in queue has played
    private val playedShuffleIds = LinkedHashSet<String>()

    private fun normalizePlayableSong(song: SongEntity): SongEntity {
        val offlineAudio = offlineAudioManager.getExistingOfflineAudioUri(song.id)
        val offlineArt = offlineAudioManager.getExistingOfflineArtUri(song.id)
        return if (offlineAudio != null && song.localUri != offlineAudio) {
            song.copy(
                localUri = offlineAudio,
                artworkKey = offlineArt ?: song.artworkKey
            )
        } else {
            song
        }
    }

    private fun needsOnlineResolution(song: SongEntity): Boolean {
        val uri = song.localUri
        if (uri.isNullOrBlank()) return true
        if (uri.startsWith("content://", ignoreCase = true)) return false
        if (uri.startsWith("file://", ignoreCase = true)) {
            return !offlineAudioManager.isSongOfflineReady(song)
        }
        if (uri.startsWith(PlaylistCatalogLoader.RESOLVE_URI_PREFIX)) return true
        if (uri.contains("itunes.apple.com", ignoreCase = true) || song.durationSec < 60) return true
        return false
    }

    fun playSongInQueue(song: SongEntity, queue: List<SongEntity>, softFadeInMs: Long = 0L) {
        // Deduplicate queue by song ID so zero duplicates ever enter the playback queue
        val dedupQueue = queue.distinctBy { it.id }
        val normalizedSong = normalizePlayableSong(song)
        val list = if (dedupQueue.any { it.id == normalizedSong.id }) {
            dedupQueue.map { if (it.id == normalizedSong.id) normalizedSong else it }
        } else {
            listOf(normalizedSong)
        }
        val idx = list.indexOfFirst { it.id == normalizedSong.id }.coerceAtLeast(0)
        playedShuffleIds.add(normalizedSong.id)

        resolveJob?.cancel()
        preResolveJob?.cancel()
        plannedNextIndex = null
        preResolvedNextSong = null
        preResolvedForSongId = null
        crossfadeTriggeredForSongId = null

        val isOfflineReady = offlineAudioManager.isSongOfflineReady(normalizedSong)
        val isOnlineNow = offlineAudioManager.checkNetworkConnected()
        if (!isOfflineReady && (offlineModeEnabled || !isOnlineNow)) {
            engine.pause()
            _state.update { s ->
                s.copy(
                    currentSong = normalizedSong,
                    queue = list,
                    queueIndex = idx,
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = if (offlineModeEnabled) {
                        "Offline Mode is ON. Download \"${normalizedSong.title}\" first or pick an Offline Ready song."
                    } else {
                        "No internet. \"${normalizedSong.title}\" is not saved offline yet — play Offline Ready tracks or import MP3s."
                    }
                )
            }
            return
        }

        ensureMediaVolumeAudible()
        requestAudioFocus()
        _state.update { s ->
            val updatedRecent = if (!normalizedSong.isPrivate) {
                (listOf(normalizedSong) + s.recentlyPlayed.filterNot { it.id == normalizedSong.id }).take(12)
            } else {
                s.recentlyPlayed
            }
            s.copy(
                currentSong = normalizedSong,
                queue = list,
                queueIndex = idx,
                isPlaying = true,
                isBuffering = !isOfflineReady,
                errorMessage = null,
                positionMs = 0L,
                durationMs = (normalizedSong.durationSec.coerceAtLeast(60)) * 1000L,
                recentlyPlayed = updatedRecent
            )
        }
        syncForegroundService(startIfNeeded = true)

        if (needsOnlineResolution(normalizedSong)) {
            engine.pause()
            resolveJob = scope.launch {
                val usedUrls = musicRepository.getUsedStreamUrls(excludeSongId = normalizedSong.id)
                val resolved = AudiusMusicClient.resolveRealRecording(
                    title = normalizedSong.title,
                    artist = normalizedSong.artist,
                    category = normalizedSong.mood,
                    usedStreamUrls = usedUrls
                )
                if (_state.value.currentSong?.id != normalizedSong.id || !_state.value.isPlaying) return@launch
                if (resolved != null) {
                    val safeDur = resolved.durationSec.coerceAtLeast(60)
                    musicRepository.cacheResolvedTrack(
                        songId = normalizedSong.id,
                        streamUrl = resolved.streamUrl,
                        durationSec = safeDur,
                        artworkUrl = resolved.artworkUrl,
                        album = resolved.album
                    )
                    val updatedSong = normalizedSong.copy(
                        localUri = resolved.streamUrl,
                        durationSec = safeDur,
                        artworkKey = resolved.artworkUrl ?: normalizedSong.artworkKey,
                        album = resolved.album ?: normalizedSong.album
                    )
                    updateCurrentSongMetadata(updatedSong)
                    _state.update {
                        it.copy(durationMs = safeDur * 1000L)
                    }
                    engine.playSong(updatedSong, 0L, softFadeInMs = softFadeInMs)
                    syncForegroundService(startIfNeeded = true)

                    // Automatically save offline in the background so next time it plays 100% offline!
                    if (autoCacheOnPlay) {
                        offlineAudioManager.cachePlayingSongInBackground(
                            song = updatedSong,
                            streamUrl = resolved.streamUrl,
                            artworkUrl = resolved.artworkUrl,
                            durationSec = safeDur,
                            onCached = { offlineUpdated ->
                                scope.launch { updateCurrentSongMetadata(offlineUpdated) }
                            }
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            errorMessage = "Could not load audio for \"${normalizedSong.title}\". Check internet or play an Offline Ready song."
                        )
                    }
                }
            }
        } else {
            engine.playSong(normalizedSong, 0L, softFadeInMs = softFadeInMs)
            // If playing an already-resolved HTTP stream, quietly cache it offline too
            val uri = normalizedSong.localUri
            if (autoCacheOnPlay && !uri.isNullOrBlank() && uri.startsWith("http", ignoreCase = true)) {
                offlineAudioManager.cachePlayingSongInBackground(
                    song = normalizedSong,
                    streamUrl = uri,
                    artworkUrl = normalizedSong.artworkKey.takeIf { it.startsWith("http", ignoreCase = true) },
                    durationSec = normalizedSong.durationSec,
                    onCached = { offlineUpdated ->
                        scope.launch { updateCurrentSongMetadata(offlineUpdated) }
                    }
                )
            }
        }
    }

    private fun pickNonRepeatingShuffleIndex(s: PlaybackState): Int? {
        if (s.queue.size <= 1) return null
        val unplayed = s.queue.indices.filter { idx ->
            idx != s.queueIndex && s.queue[idx].id !in playedShuffleIds
        }
        return if (unplayed.isNotEmpty()) {
            unplayed.random()
        } else if (s.repeatMode == RepeatMode.ALL) {
            // Only restart shuffle bag if user explicitly chose Repeat All
            playedShuffleIds.clear()
            s.currentSong?.id?.let { playedShuffleIds.add(it) }
            s.queue.indices.filter { it != s.queueIndex }.randomOrNull()
        } else {
            null // Stop cleanly after every song has played once — zero repeats!
        }
    }

    private fun resolveNextIndexForCurrent(s: PlaybackState): Int? {
        if (s.queue.isEmpty() || s.effects.sleepEndOfSong) return null
        return when (s.repeatMode) {
            RepeatMode.ONE -> s.queueIndex.takeIf { it in s.queue.indices }
            RepeatMode.OFF -> {
                if (s.shuffleEnabled && s.queue.size > 1) {
                    plannedNextIndex ?: pickNonRepeatingShuffleIndex(s)?.also {
                        plannedNextIndex = it
                    }
                } else if (s.queueIndex < s.queue.lastIndex) {
                    s.queueIndex + 1
                } else {
                    null
                }
            }
            RepeatMode.ALL -> {
                if (s.shuffleEnabled && s.queue.size > 1) {
                    plannedNextIndex ?: pickNonRepeatingShuffleIndex(s)?.also {
                        plannedNextIndex = it
                    }
                } else {
                    (s.queueIndex + 1) % s.queue.size
                }
            }
        }
    }

    private fun checkCrossfadeWindow(posMs: Long) {
        val s = _state.value
        val current = s.currentSong ?: return
        val crossfadeSec = s.effects.crossfadeSec
        if (!s.isPlaying || s.isBuffering || crossfadeSec <= 0) return
        if (s.durationMs <= (crossfadeSec * 1000L + 4000L)) return

        val remainingMs = s.durationMs - posMs
        val crossfadeMs = crossfadeSec * 1000L
        val nextIdx = resolveNextIndexForCurrent(s) ?: return
        val nextCandidate = normalizePlayableSong(s.queue.getOrNull(nextIdx) ?: return)

        // Pre-resolve the upcoming track ~14s before song end for zero-gap crossfade
        if (remainingMs in (crossfadeMs + 900L)..14_000L && preResolvedForSongId != current.id) {
            preResolvedForSongId = current.id
            if (!needsOnlineResolution(nextCandidate)) {
                preResolvedNextSong = nextCandidate
            } else if (!offlineModeEnabled && offlineAudioManager.checkNetworkConnected()) {
                preResolveJob?.cancel()
                preResolveJob = scope.launch {
                    val usedUrls = musicRepository.getUsedStreamUrls(excludeSongId = nextCandidate.id)
                    val resolved = AudiusMusicClient.resolveRealRecording(
                        title = nextCandidate.title,
                        artist = nextCandidate.artist,
                        category = nextCandidate.mood,
                        usedStreamUrls = usedUrls
                    )
                    if (resolved != null) {
                        val safeDur = resolved.durationSec.coerceAtLeast(60)
                        musicRepository.cacheResolvedTrack(
                            songId = nextCandidate.id,
                            streamUrl = resolved.streamUrl,
                            durationSec = safeDur,
                            artworkUrl = resolved.artworkUrl,
                            album = resolved.album
                        )
                        val ready = nextCandidate.copy(
                            localUri = resolved.streamUrl,
                            durationSec = safeDur,
                            artworkKey = resolved.artworkUrl ?: nextCandidate.artworkKey,
                            album = resolved.album ?: nextCandidate.album
                        )
                        updateCurrentSongMetadata(ready)
                        if (_state.value.currentSong?.id == current.id) {
                            preResolvedNextSong = ready
                        }
                    }
                }
            }
        }

        // Trigger overlapping Smooth Crossfade ~2-3s before track finishes
        if (remainingMs in 350L..(crossfadeMs + 450L) && crossfadeTriggeredForSongId != current.id) {
            crossfadeTriggeredForSongId = current.id
            triggerSmoothCrossfadeToNext(nextIdx, nextCandidate, crossfadeMs)
        }
    }

    private fun triggerSmoothCrossfadeToNext(nextIndex: Int, fallbackSong: SongEntity, crossfadeMs: Long) {
        val normalizedFallback = normalizePlayableSong(fallbackSong)
        val readySong = preResolvedNextSong?.takeIf { it.id == normalizedFallback.id }
            ?: normalizedFallback.takeIf { !needsOnlineResolution(it) }

        plannedNextIndex = null
        preResolvedNextSong = null
        preResolvedForSongId = null

        if (readySong != null) {
            if (!offlineAudioManager.isSongOfflineReady(readySong) &&
                (offlineModeEnabled || !offlineAudioManager.checkNetworkConnected())
            ) {
                return
            }
            startCrossfadeIntoReadySong(readySong, nextIndex, crossfadeMs)
        } else if (!offlineModeEnabled && offlineAudioManager.checkNetworkConnected()) {
            resolveJob?.cancel()
            resolveJob = scope.launch {
                val usedUrls = musicRepository.getUsedStreamUrls(excludeSongId = normalizedFallback.id)
                val resolved = AudiusMusicClient.resolveRealRecording(
                    title = normalizedFallback.title,
                    artist = normalizedFallback.artist,
                    category = normalizedFallback.mood,
                    usedStreamUrls = usedUrls
                )
                if (!_state.value.isPlaying) return@launch
                if (resolved != null) {
                    val safeDur = resolved.durationSec.coerceAtLeast(60)
                    musicRepository.cacheResolvedTrack(
                        songId = normalizedFallback.id,
                        streamUrl = resolved.streamUrl,
                        durationSec = safeDur,
                        artworkUrl = resolved.artworkUrl,
                        album = resolved.album
                    )
                    val updated = normalizedFallback.copy(
                        localUri = resolved.streamUrl,
                        durationSec = safeDur,
                        artworkKey = resolved.artworkUrl ?: normalizedFallback.artworkKey,
                        album = resolved.album ?: normalizedFallback.album
                    )
                    startCrossfadeIntoReadySong(updated, nextIndex, crossfadeMs)
                }
            }
        }
    }

    private fun startCrossfadeIntoReadySong(nextSong: SongEntity, nextIndex: Int, crossfadeMs: Long) {
        crossfadeTriggeredForSongId = null
        playedShuffleIds.add(nextSong.id)
        _state.update { s ->
            val updatedQueue = s.queue.mapIndexed { idx, item ->
                if (idx == nextIndex || item.id == nextSong.id) nextSong else item
            }
            val updatedRecent = if (!nextSong.isPrivate) {
                (listOf(nextSong) + s.recentlyPlayed.filterNot { it.id == nextSong.id }).take(12)
            } else {
                s.recentlyPlayed
            }
            s.copy(
                currentSong = nextSong,
                queue = updatedQueue,
                queueIndex = nextIndex,
                isPlaying = true,
                isBuffering = false,
                errorMessage = null,
                positionMs = 0L,
                durationMs = (nextSong.durationSec.coerceAtLeast(60)) * 1000L,
                recentlyPlayed = updatedRecent
            )
        }
        engine.crossfadeToSong(nextSong, crossfadeMs)
        syncForegroundService(startIfNeeded = true)

        val uri = nextSong.localUri
        if (autoCacheOnPlay && !uri.isNullOrBlank() && uri.startsWith("http", ignoreCase = true)) {
            offlineAudioManager.cachePlayingSongInBackground(
                song = nextSong,
                streamUrl = uri,
                artworkUrl = nextSong.artworkKey.takeIf { it.startsWith("http", ignoreCase = true) },
                durationSec = nextSong.durationSec,
                onCached = { offlineUpdated ->
                    scope.launch { updateCurrentSongMetadata(offlineUpdated) }
                }
            )
        }
    }

    fun onSongDeleted(songId: String) {
        playedShuffleIds.remove(songId)
        val s = _state.value
        val wasCurrent = s.currentSong?.id == songId
        val newQueue = s.queue.filterNot { it.id == songId }
        val newRecent = s.recentlyPlayed.filterNot { it.id == songId }

        if (!wasCurrent) {
            val newIdx = s.currentSong?.let { cur -> newQueue.indexOfFirst { it.id == cur.id } } ?: -1
            _state.update {
                it.copy(
                    queue = newQueue,
                    queueIndex = newIdx,
                    recentlyPlayed = newRecent
                )
            }
            return
        }

        // Deleted the currently playing song
        resolveJob?.cancel()
        preResolveJob?.cancel()
        engine.pause()
        if (newQueue.isNotEmpty() && s.isPlaying) {
            val nextIdx = s.queueIndex.coerceIn(0, newQueue.lastIndex)
            _state.update { it.copy(recentlyPlayed = newRecent) }
            playSongInQueue(newQueue[nextIdx], newQueue)
        } else {
            abandonAudioFocus()
            _state.update {
                it.copy(
                    currentSong = null,
                    queue = newQueue,
                    queueIndex = -1,
                    isPlaying = false,
                    isBuffering = false,
                    positionMs = 0L,
                    durationMs = 0L,
                    recentlyPlayed = newRecent
                )
            }
            syncForegroundService(startIfNeeded = false)
        }
    }

    fun togglePlayPause() {
        val s = _state.value
        val song = s.currentSong ?: return
        if (s.isPlaying) {
            pause()
        } else {
            val normalized = normalizePlayableSong(song)
            if (needsOnlineResolution(normalized)) {
                playSongInQueue(normalized, s.queue)
                return
            }
            ensureMediaVolumeAudible()
            requestAudioFocus()
            _state.update { it.copy(isPlaying = true) }
            if (s.positionMs >= s.durationMs && s.durationMs > 0L) {
                engine.playSong(normalized, 0L)
            } else {
                engine.resume()
            }
            syncForegroundService(startIfNeeded = true)
        }
    }

    private fun ensureMediaVolumeAudible() {
        runCatching {
            val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (current == 0) {
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val target = (max * 0.65f).toInt().coerceAtLeast(1)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
            }
        }
    }

    fun pause() {
        resolveJob?.cancel()
        engine.pause()
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
        syncForegroundService(startIfNeeded = false)
    }

    fun stopAndDismissService() {
        engine.pause()
        abandonAudioFocus()
        _state.update { it.copy(isPlaying = false, backgroundServiceActive = false) }
        val intent = Intent(context, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_STOP
        }
        context.startService(intent)
    }

    fun seekTo(ms: Long) {
        val s = _state.value
        val cfMs = s.effects.crossfadeSec * 1000L
        if (s.durationMs - ms > cfMs + 1500L) {
            crossfadeTriggeredForSongId = null
        }
        engine.seekTo(ms)
        _state.update { it.copy(positionMs = ms) }
    }

    fun skipNext() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        val nextIndex = if (s.shuffleEnabled && s.queue.size > 1) {
            pickNonRepeatingShuffleIndex(s) ?: run {
                // User manually pressed Next after finishing all songs -> reset shuffle bag cleanly
                playedShuffleIds.clear()
                s.currentSong?.id?.let { playedShuffleIds.add(it) }
                s.queue.indices.filter { it != s.queueIndex }.random()
            }
        } else if (s.queueIndex < s.queue.lastIndex) {
            s.queueIndex + 1
        } else {
            0
        }
        playSongInQueue(s.queue[nextIndex], s.queue)
    }

    fun skipPrevious() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        if (s.positionMs > 4000L) {
            seekTo(0L)
            return
        }
        val prevIndex = if (s.queueIndex <= 0) s.queue.lastIndex else s.queueIndex - 1
        playSongInQueue(s.queue[prevIndex], s.queue)
    }

    fun toggleShuffle() {
        playedShuffleIds.clear()
        _state.value.currentSong?.id?.let { playedShuffleIds.add(it) }
        _state.update { it.copy(shuffleEnabled = !it.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        _state.update {
            val next = when (it.repeatMode) {
                RepeatMode.OFF -> RepeatMode.ALL
                RepeatMode.ALL -> RepeatMode.ONE
                RepeatMode.ONE -> RepeatMode.OFF
            }
            it.copy(repeatMode = next)
        }
    }

    fun playQueueIndex(index: Int) {
        val s = _state.value
        if (index in s.queue.indices) {
            playSongInQueue(s.queue[index], s.queue)
        }
    }

    // --- Modern Audio Effects & Sleep Timer Controls ---
    fun setEqPreset(preset: EqPreset) {
        updateEffects { it.copy(eqPreset = preset) }
    }

    fun setBassBoost(strength: Float) {
        updateEffects { it.copy(bassBoostStrength = strength.coerceIn(0f, 1f)) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.75f, 1.50f)
        updateEffects { it.copy(playbackSpeed = clamped, slowedChillMode = false) }
    }

    fun toggleSlowedChillMode() {
        updateEffects { it.copy(slowedChillMode = !it.slowedChillMode) }
    }

    fun setCrossfadeSec(seconds: Int) {
        val clamped = seconds.coerceIn(0, 8)
        updateEffects { it.copy(crossfadeSec = clamped) }
        scope.launch {
            prefsRepository.setCrossfadeSec(clamped)
        }
    }

    fun resetSoundEffects() {
        updateEffects {
            it.copy(
                eqPreset = EqPreset.NORMAL,
                bassBoostStrength = 0f,
                playbackSpeed = 1.0f,
                slowedChillMode = false,
                crossfadeSec = 3
            )
        }
        scope.launch {
            prefsRepository.setCrossfadeSec(3)
        }
    }

    private fun updateEffects(transform: (AudioEffectsState) -> AudioEffectsState) {
        var nextFx = AudioEffectsState()
        _state.update { s ->
            nextFx = transform(s.effects)
            s.copy(effects = nextFx)
        }
        engine.applyEffects(nextFx)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        engine.setFadeMultiplier(1.0f)
        if (minutes <= 0) {
            _state.update {
                it.copy(effects = it.effects.copy(sleepTimerRemainingSec = 0, sleepEndOfSong = false))
            }
            return
        }
        val totalSec = minutes * 60
        _state.update {
            it.copy(effects = it.effects.copy(sleepTimerRemainingSec = totalSec, sleepEndOfSong = false))
        }
        sleepTimerJob = scope.launch {
            var remaining = totalSec
            while (remaining > 0) {
                kotlinx.coroutines.delay(1000L)
                remaining--
                _state.update {
                    it.copy(effects = it.effects.copy(sleepTimerRemainingSec = remaining))
                }
                if (remaining in 1..5) {
                    engine.setFadeMultiplier(remaining / 5f)
                }
            }
            pause()
            engine.setFadeMultiplier(1.0f)
        }
    }

    fun setSleepEndOfSong(enabled: Boolean) {
        sleepTimerJob?.cancel()
        engine.setFadeMultiplier(1.0f)
        _state.update {
            it.copy(effects = it.effects.copy(sleepTimerRemainingSec = 0, sleepEndOfSong = enabled))
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        engine.setFadeMultiplier(1.0f)
        _state.update {
            it.copy(effects = it.effects.copy(sleepTimerRemainingSec = 0, sleepEndOfSong = false))
        }
    }

    fun updateCurrentSongMetadata(updatedSong: SongEntity) {
        _state.update { s ->
            val updatedQueue = s.queue.map { if (it.id == updatedSong.id) updatedSong else it }
            val updatedRecent = s.recentlyPlayed.map { if (it.id == updatedSong.id) updatedSong else it }
            val updatedCurrent = if (s.currentSong?.id == updatedSong.id) updatedSong else s.currentSong
            s.copy(
                currentSong = updatedCurrent,
                queue = updatedQueue,
                recentlyPlayed = updatedRecent
            )
        }
    }

    fun notifyRoutingChanged() {
        engine.markRoutingChanged()
    }

    fun setServiceRunning(running: Boolean) {
        _state.update { it.copy(backgroundServiceActive = running) }
    }

    private fun handleTrackCompleted() {
        val s = _state.value
        val current = s.currentSong ?: return
        if (s.effects.sleepEndOfSong) {
            _state.update { it.copy(effects = it.effects.copy(sleepEndOfSong = false)) }
            pause()
            return
        }
        val softFadeMs = if (s.effects.crossfadeSec > 0) 1400L else 0L
        when (s.repeatMode) {
            RepeatMode.ONE -> playSongInQueue(current, s.queue, softFadeInMs = softFadeMs)
            RepeatMode.ALL -> {
                val nextIdx = resolveNextIndexForCurrent(s) ?: return
                playSongInQueue(s.queue[nextIdx], s.queue, softFadeInMs = softFadeMs)
            }
            RepeatMode.OFF -> {
                val nextIdx = resolveNextIndexForCurrent(s)
                if (nextIdx != null) {
                    playSongInQueue(s.queue[nextIdx], s.queue, softFadeInMs = softFadeMs)
                } else {
                    pause()
                }
            }
        }
    }

    private fun syncForegroundService(startIfNeeded: Boolean) {
        val intent = Intent(context, MusicPlaybackService::class.java).apply {
            action = MusicPlaybackService.ACTION_SYNC
        }
        try {
            if (startIfNeeded) {
                ContextCompat.startForegroundService(context, intent)
            } else if (_state.value.backgroundServiceActive) {
                context.startService(intent)
            }
        } catch (_: Exception) {
        }
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            )
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
    }
}
