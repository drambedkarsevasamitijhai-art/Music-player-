package com.example.ui

import android.app.Application
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MadhuramApp
import com.example.audio.BluetoothRoutingState
import com.example.audio.OfflineStatusState
import com.example.audio.PlaybackState
import com.example.data.AudioAndVaultPrefs
import com.example.data.PlaylistWithSongs
import com.example.data.SongEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MadhuramViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as MadhuramApp
    private val repository = app.musicRepository
    private val controller = app.playbackController
    private val btRouter = app.bluetoothRouter
    private val offlineManager = app.offlineAudioManager

    val playbackState: StateFlow<PlaybackState> = controller.state
    val bluetoothState: StateFlow<BluetoothRoutingState> = btRouter.state
    val offlineStatus: StateFlow<OfflineStatusState> = offlineManager.status

    val prefs: StateFlow<AudioAndVaultPrefs> = repository.prefs.prefsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AudioAndVaultPrefs()
    )

    val publicSongs: StateFlow<List<SongEntity>> = repository.publicSongs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val privateSongs: StateFlow<List<SongEntity>> = repository.privateSongs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val playlists: StateFlow<List<PlaylistWithSongs>> = repository.playlistsWithSongs.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedMood = MutableStateFlow("All Songs")
    val selectedMood: StateFlow<String> = _selectedMood.asStateFlow()

    val filteredPublicSongs: StateFlow<List<SongEntity>> = combine(
        publicSongs,
        searchQuery,
        selectedMood,
        offlineStatus
    ) { songs, query, mood, _ ->
        val q = query.trim().lowercase()
        songs.filter { song ->
            val matchesMood = when (mood) {
                "All Songs" -> true
                "Offline Ready" -> offlineManager.isSongOfflineReady(song)
                "My MP3s" -> song.id.startsWith("local_")
                "Favorites" -> song.isFavorite
                else -> song.mood.equals(mood, ignoreCase = true)
            }
            val matchesQuery = q.isEmpty() ||
                song.title.lowercase().contains(q) ||
                song.artist.lowercase().contains(q) ||
                song.mood.lowercase().contains(q) ||
                song.album.lowercase().contains(q) ||
                song.description.lowercase().contains(q)
            matchesMood && matchesQuery
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    // --- App Open Password Gate (Default: JAAT) ---
    private val _appUnlocked = MutableStateFlow(false)
    val appUnlocked: StateFlow<Boolean> = _appUnlocked.asStateFlow()

    private val _appPasswordError = MutableStateFlow(false)
    val appPasswordError: StateFlow<Boolean> = _appPasswordError.asStateFlow()

    private val _isLoadingCatalog = MutableStateFlow(false)
    val isLoadingCatalog: StateFlow<Boolean> = _isLoadingCatalog.asStateFlow()

    private val _isSearchingOnline = MutableStateFlow(false)
    val isSearchingOnline: StateFlow<Boolean> = _isSearchingOnline.asStateFlow()

    private val _vaultUnlocked = MutableStateFlow(false)
    val vaultUnlocked: StateFlow<Boolean> = _vaultUnlocked.asStateFlow()

    private val _pinError = MutableStateFlow(false)
    val pinError: StateFlow<Boolean> = _pinError.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            offlineManager.refreshStatus()
            launch { enrichFeaturedArtwork() }
        }
        viewModelScope.launch {
            controller.state.collect { s ->
                if (!s.errorMessage.isNullOrBlank()) {
                    postMessage(s.errorMessage)
                    controller.consumeError()
                }
            }
        }
    }

    fun isSongOfflineReady(song: SongEntity): Boolean = offlineManager.isSongOfflineReady(song)

    // --- App Open Password Actions ---
    fun verifyAppOpenPassword(input: String): Boolean {
        val expected = prefs.value.appOpenPassword.trim()
        val ok = input.trim().equals(expected, ignoreCase = true)
        if (ok) {
            _appUnlocked.value = true
            _appPasswordError.value = false
        } else {
            _appPasswordError.value = true
        }
        return ok
    }

    fun clearAppPasswordError() {
        _appPasswordError.value = false
    }

    fun lockApp() {
        _appUnlocked.value = false
        _appPasswordError.value = false
    }

    fun changeAppOpenPassword(newPassword: String) {
        val clean = newPassword.trim()
        if (clean.length >= 2) {
            viewModelScope.launch {
                repository.prefs.updateAppOpenPassword(clean)
                postMessage("App Open Password updated")
            }
        }
    }

    private suspend fun enrichFeaturedArtwork(limit: Int = 14) {
        if (prefs.value.offlineModeEnabled || !offlineManager.checkNetworkConnected()) return
        val songs = repository.getAllSongsOnce().take(limit)
        songs.forEach { song ->
            if (song.artworkKey.startsWith("http") || song.artworkKey.startsWith("file://")) return@forEach
            viewModelScope.launch(Dispatchers.IO) {
                val primaryArtist = song.artist.substringBefore(",").trim()
                val info = com.example.audio.AudiusMusicClient.fetchItunesTrackInfo(song.title, primaryArtist)
                if (info != null) {
                    repository.cacheSongArtwork(song.id, info.artworkUrl, info.albumName)
                }
            }
        }
    }

    fun refreshNewReleases(silent: Boolean = false) {
        viewModelScope.launch {
            _isLoadingCatalog.value = true
            repository.ensureSeeded()
            offlineManager.refreshStatus()
            enrichFeaturedArtwork(limit = 16)
            _isLoadingCatalog.value = false
            if (!silent) {
                postMessage("Library synced (zero duplicates)")
            }
        }
    }

    fun searchOnlineSongs(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        if (prefs.value.offlineModeEnabled || !offlineManager.checkNetworkConnected()) {
            postMessage("Offline Mode active — showing matching saved songs only")
            return
        }
        viewModelScope.launch {
            _isSearchingOnline.value = true
            val tracks = com.example.audio.AudiusMusicClient.searchTracks(
                query = q,
                sortMethod = "recent",
                minDurationSec = 120,
                limit = 25
            )
            _isSearchingOnline.value = false
            if (tracks.isNotEmpty()) {
                val topAnchor = 1_950_000_000_000L + (System.currentTimeMillis() % 1_000_000_000L)
                val entities = tracks.mapIndexed { idx, t ->
                    com.example.audio.AudiusMusicClient.toSongEntity(t, idx, topAnchor - idx)
                }
                val added = repository.insertOnlineTracksNoRepeat(entities)
                _selectedMood.value = "All Songs"
                postMessage(
                    if (added > 0) "Added $added unique songs for \"$q\" (no duplicates)"
                    else "All matching songs for \"$q\" are already in your library"
                )
            } else {
                postMessage("No online 2+ min tracks found for \"$q\". Try another keyword or import MP3s.")
            }
        }
    }

    // --- Offline Download & Cache Controls ---
    fun setOfflineModeEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.prefs.setOfflineModeEnabled(enabled)
            if (enabled) {
                offlineManager.cancelBatchDownload()
                postMessage("Offline Mode ON — zero internet used, playing saved offline songs")
            } else {
                offlineManager.refreshStatus()
                postMessage("Online + Auto-Offline Cache active")
            }
        }
    }

    fun setAutoCacheOnPlay(enabled: Boolean) {
        viewModelScope.launch {
            repository.prefs.setAutoCacheOnPlay(enabled)
        }
    }

    fun downloadSongOffline(song: SongEntity) {
        if (offlineManager.isSongOfflineReady(song)) {
            postMessage("\"${song.title}\" is already saved offline")
            return
        }
        if (prefs.value.offlineModeEnabled) {
            postMessage("Turn OFF Offline Mode briefly to download \"${song.title}\"")
            return
        }
        if (!offlineManager.checkNetworkConnected()) {
            postMessage("Connect to internet once to save \"${song.title}\" offline")
            return
        }
        viewModelScope.launch {
            postMessage("Saving \"${song.title}\" for offline play…")
            val updated = offlineManager.downloadSingleSong(song)
            if (updated != null) {
                controller.updateCurrentSongMetadata(updated)
                postMessage("\"${song.title}\" saved offline!")
            } else {
                postMessage("Could not download \"${song.title}\". Try again when online.")
            }
        }
    }

    fun startBatchOfflineDownload(songs: List<SongEntity>, count: Int = 25) {
        if (prefs.value.offlineModeEnabled) {
            postMessage("Turn OFF Offline Mode first to download songs for offline use")
            return
        }
        if (!offlineManager.checkNetworkConnected()) {
            postMessage("No internet connection — connect briefly to save songs offline")
            return
        }
        val pendingCount = songs.count { !offlineManager.isSongOfflineReady(it) }
        if (pendingCount == 0) {
            postMessage("All listed songs are already saved offline!")
            return
        }
        val batch = pendingCount.coerceAtMost(count)
        postMessage("Saving $batch songs offline in background…")
        offlineManager.startBatchOfflineDownload(
            songs = songs,
            maxBatchSize = batch,
            onSongReady = { updated ->
                controller.updateCurrentSongMetadata(updated)
            },
            onFinished = { saved ->
                postMessage("Saved $saved songs for 100% offline playback!")
            }
        )
    }

    fun cancelBatchOfflineDownload() {
        offlineManager.cancelBatchDownload()
        postMessage("Offline download paused")
    }

    fun clearOfflineCache() {
        viewModelScope.launch {
            offlineManager.clearAllCachedOfflineFiles()
            postMessage("Offline cache cleared (your device MP3s remain safe)")
        }
    }

    // --- Delete Song Permanently ---
    fun deleteSong(song: SongEntity) {
        viewModelScope.launch {
            offlineManager.deleteOfflineFilesForSong(song.id)
            repository.deleteSongPermanently(song.id)
            controller.onSongDeleted(song.id)
            postMessage("Deleted \"${song.title}\"")
        }
    }

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun postMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedMood(mood: String) {
        _selectedMood.value = mood
    }

    // --- Playback Actions ---
    fun playSong(song: SongEntity, queue: List<SongEntity>) {
        controller.playSongInQueue(song, queue)
    }

    fun togglePlayPause() = controller.togglePlayPause()
    fun skipNext() = controller.skipNext()
    fun skipPrevious() = controller.skipPrevious()
    fun seekTo(ms: Long) = controller.seekTo(ms)
    fun toggleShuffle() = controller.toggleShuffle()
    fun cycleRepeatMode() = controller.cycleRepeatMode()
    fun stopBackgroundPlayback() = controller.stopAndDismissService()
    fun playQueueIndex(index: Int) = controller.playQueueIndex(index)

    // --- Modern Sound Studio, Sleep Timer & Live Lyrics ---
    fun setEqPreset(preset: com.example.audio.EqPreset) = controller.setEqPreset(preset)
    fun setBassBoost(strength: Float) = controller.setBassBoost(strength)
    fun setPlaybackSpeed(speed: Float) = controller.setPlaybackSpeed(speed)
    fun toggleSlowedChillMode() {
        controller.toggleSlowedChillMode()
        val active = controller.state.value.effects.slowedChillMode
        postMessage(if (active) "Slowed + Chill Mode enabled (0.85x)" else "Normal tempo restored")
    }
    fun setCrossfadeSec(seconds: Int) {
        controller.setCrossfadeSec(seconds)
        postMessage(
            if (seconds == 0) "Smooth Crossfade turned off"
            else "Smooth Crossfade set to ${seconds}s"
        )
    }
    fun resetSoundEffects() {
        controller.resetSoundEffects()
        postMessage("Sound Studio reset (Crossfade 3s)")
    }
    fun setSleepTimerMinutes(minutes: Int) {
        controller.setSleepTimerMinutes(minutes)
        postMessage("Sleep timer set for $minutes min with smooth fade-out")
    }
    fun setSleepEndOfSong() {
        controller.setSleepEndOfSong(true)
        postMessage("Will pause automatically after this song")
    }
    fun cancelSleepTimer() {
        controller.cancelSleepTimer()
        postMessage("Sleep timer turned off")
    }

    private val lyricsCache = mutableMapOf<String, com.example.audio.SongLyrics?>()
    private val _activeLyrics = MutableStateFlow<com.example.audio.SongLyrics?>(null)
    val activeLyrics: StateFlow<com.example.audio.SongLyrics?> = _activeLyrics.asStateFlow()

    private val _isLoadingLyrics = MutableStateFlow(false)
    val isLoadingLyrics: StateFlow<Boolean> = _isLoadingLyrics.asStateFlow()

    fun loadLyricsForSong(song: SongEntity) {
        if (lyricsCache.containsKey(song.id)) {
            _activeLyrics.value = lyricsCache[song.id]
            _isLoadingLyrics.value = false
            return
        }
        viewModelScope.launch {
            _isLoadingLyrics.value = true
            _activeLyrics.value = null
            val offlineOnly = prefs.value.offlineModeEnabled || !offlineManager.checkNetworkConnected()
            val result = com.example.audio.LyricsClient.fetchAndCacheLyrics(
                context = app,
                songId = song.id,
                title = song.title,
                artist = song.artist,
                offlineOnly = offlineOnly
            )
            if (result != null) {
                lyricsCache[song.id] = result
            }
            if (controller.state.value.currentSong?.id == song.id) {
                _activeLyrics.value = result
            }
            _isLoadingLyrics.value = false
        }
    }

    // --- Song Library Actions ---
    fun toggleFavorite(song: SongEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(song.id, song.isFavorite)
            controller.updateCurrentSongMetadata(song.copy(isFavorite = !song.isFavorite))
        }
    }

    fun moveToPrivateFolder(song: SongEntity) {
        viewModelScope.launch {
            repository.setSongPrivate(song.id, true)
            controller.updateCurrentSongMetadata(song.copy(isPrivate = true))
            postMessage("\"${song.title}\" moved to Private Folder")
        }
    }

    fun removeFromPrivateFolder(song: SongEntity) {
        viewModelScope.launch {
            repository.setSongPrivate(song.id, false)
            controller.updateCurrentSongMetadata(song.copy(isPrivate = false))
            postMessage("\"${song.title}\" restored to Library")
        }
    }

    fun importLocalAudioBatch(uris: List<Uri>, intoPrivateFolder: Boolean) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val importedList = withContext(Dispatchers.IO) {
                uris.map { uri -> buildImportedSong(uri, intoPrivateFolder) }
            }
            var addedCount = 0
            var skippedDuplicates = 0
            for (song in importedList) {
                if (repository.addImportedSongNoRepeat(song)) {
                    addedCount++
                } else {
                    skippedDuplicates++
                }
            }
            offlineManager.refreshStatus()
            val dest = if (intoPrivateFolder) "Private Folder" else "Offline Library"
            postMessage(
                when {
                    addedCount > 0 && skippedDuplicates > 0 ->
                        "Added $addedCount offline MP3s to $dest ($skippedDuplicates duplicate skipped)"
                    addedCount == 1 ->
                        "Added \"${importedList.first().title}\" to $dest (100% Offline)"
                    addedCount > 1 ->
                        "Added $addedCount offline MP3 songs to $dest"
                    else ->
                        "Skipped duplicate song — already in library (no repeats)"
                }
            )
        }
    }

    private fun buildImportedSong(uri: Uri, intoPrivateFolder: Boolean): SongEntity {
        try {
            app.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Exception) {
        }

        var displayName = "Local Melody"
        app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        displayName = cursor.getString(idx)
                            .substringBeforeLast('.')
                            .ifBlank { "Local Melody" }
                    }
                }
            }

        var artist = "My Device Audio"
        var durationSec = 150
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(app, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }?.let { displayName = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.let { ms ->
                    durationSec = (ms / 1000L).toInt().coerceAtLeast(10)
                }
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        return SongEntity(
            id = "local_${UUID.randomUUID()}",
            title = displayName,
            artist = artist,
            album = if (intoPrivateFolder) "Private Imports" else "Device MP3s",
            mood = "Romantic",
            durationSec = durationSec,
            artworkKey = listOf("humsafar", "dhun", "sahiba", "mehfil").random(),
            synthPresetId = 0,
            localUri = uri.toString(),
            isFavorite = false,
            isPrivate = intoPrivateFolder,
            accentHex = 0xFFF4B860L,
            description = "Original MP3 from your device (100% Offline)",
            addedAt = 1_960_000_000_000L + (System.currentTimeMillis() % 1_000_000_000L)
        )
    }

    // --- Playlist Actions ---
    fun createPlaylist(name: String, mood: String, colorIndex: Int) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repository.createPlaylist(name, mood, colorIndex)
            postMessage("Playlist \"$name\" created")
        }
    }

    fun deletePlaylist(playlistId: Long, name: String) {
        viewModelScope.launch {
            repository.deletePlaylist(playlistId)
            postMessage("Deleted playlist \"$name\"")
        }
    }

    fun addSongToPlaylist(playlistId: Long, playlistName: String, song: SongEntity) {
        viewModelScope.launch {
            repository.addSongToPlaylist(playlistId, song.id)
            postMessage("Added \"${song.title}\" to $playlistName")
        }
    }

    fun removeSongFromPlaylist(playlistId: Long, songId: String) {
        viewModelScope.launch {
            repository.removeSongFromPlaylist(playlistId, songId)
        }
    }

    // --- Private Vault PIN Actions ---
    fun verifyVaultPin(enteredPin: String): Boolean {
        val expected = prefs.value.privatePin
        return if (enteredPin == expected) {
            _vaultUnlocked.value = true
            _pinError.value = false
            true
        } else {
            _pinError.value = true
            false
        }
    }

    fun clearPinError() {
        _pinError.value = false
    }

    fun lockVault() {
        _vaultUnlocked.value = false
    }

    fun onLeavingPrivateTab() {
        if (prefs.value.autoLockVault) {
            _vaultUnlocked.value = false
        }
    }

    fun changeVaultPin(newPin: String) {
        if (newPin.length == 5 && newPin.all { it.isDigit() }) {
            viewModelScope.launch {
                repository.prefs.updatePin(newPin)
                postMessage("Private Folder PIN updated")
            }
        }
    }

    fun setHidePrivateNotif(hide: Boolean) {
        viewModelScope.launch {
            repository.prefs.setHidePrivateNotif(hide)
        }
    }

    fun setAutoLockVault(autoLock: Boolean) {
        viewModelScope.launch {
            repository.prefs.setAutoLockVault(autoLock)
        }
    }

    // --- Dual Bluetooth Actions ---
    fun refreshBluetoothDevices() {
        btRouter.refreshDevices()
    }

    fun setDualBtEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.prefs.setDualBtEnabled(enabled)
            controller.notifyRoutingChanged()
            if (enabled) {
                btRouter.refreshDevices()
                val btCount = btRouter.state.value.connectedBluetoothOutputs.size
                if (btCount >= 2) {
                    postMessage("Dual Bluetooth Active across 2 devices!")
                } else {
                    postMessage("Dual BT Mode On — connect 2 Bluetooth devices to stream together")
                }
            }
        }
    }

    fun selectBluetoothDeviceA(deviceId: Int) {
        btRouter.selectDeviceA(deviceId)
        controller.notifyRoutingChanged()
    }

    fun selectBluetoothDeviceB(deviceId: Int?) {
        btRouter.selectDeviceB(deviceId)
        controller.notifyRoutingChanged()
    }

    fun setDeviceAVolume(vol: Float) {
        viewModelScope.launch {
            repository.prefs.setDeviceAVolume(vol)
        }
    }

    fun setDeviceBVolume(vol: Float) {
        viewModelScope.launch {
            repository.prefs.setDeviceBVolume(vol)
        }
    }

    fun setSyncOffsetMs(offsetMs: Int) {
        viewModelScope.launch {
            repository.prefs.setSyncOffsetMs(offsetMs)
        }
    }

    fun setSplitStereoMode(split: Boolean) {
        viewModelScope.launch {
            repository.prefs.setSplitStereoMode(split)
        }
    }
}
