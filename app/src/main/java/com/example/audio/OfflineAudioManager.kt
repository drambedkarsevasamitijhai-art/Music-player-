package com.example.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.example.data.MusicRepository
import com.example.data.PlaylistCatalogLoader
import com.example.data.SongEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class OfflineStatusState(
    val isBatchDownloading: Boolean = false,
    val downloadingSongIds: Set<String> = emptySet(),
    val batchCompleted: Int = 0,
    val batchTotal: Int = 0,
    val batchCurrentTitle: String = "",
    val storageBytes: Long = 0L,
    val isNetworkAvailable: Boolean = true
)

/**
 * Manages true offline playback storage inside app-private filesDir (zero storage permissions):
 * - Downloads full-length (>= 1 min) real audio files to filesDir/offline_audio/
 * - Caches official HD album artwork to filesDir/offline_art/
 * - Automatically caches songs in the background when played online so they work 100% offline later
 * - Supports one-tap single download, batch "Save Offline" sync, and safe cache deletion
 */
class OfflineAudioManager(
    private val context: Context,
    private val repository: MusicRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlightDownloads = ConcurrentHashMap.newKeySet<String>()
    private var batchJob: Job? = null

    private val audioDir: File by lazy {
        File(context.filesDir, "offline_audio").apply { mkdirs() }
    }
    private val artDir: File by lazy {
        File(context.filesDir, "offline_art").apply { mkdirs() }
    }
    val lyricsDir: File by lazy {
        File(context.filesDir, "offline_lyrics").apply { mkdirs() }
    }

    private val _status = MutableStateFlow(
        OfflineStatusState(
            storageBytes = computeStorageBytes(),
            isNetworkAvailable = checkNetworkConnected()
        )
    )
    val status: StateFlow<OfflineStatusState> = _status.asStateFlow()

    fun refreshStatus() {
        _status.update {
            it.copy(
                storageBytes = computeStorageBytes(),
                isNetworkAvailable = checkNetworkConnected()
            )
        }
    }

    fun checkNetworkConnected(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    fun isSongOfflineReady(song: SongEntity): Boolean {
        val uri = song.localUri ?: return false
        if (uri.startsWith("content://", ignoreCase = true)) return true
        if (uri.startsWith("file://", ignoreCase = true)) {
            val path = Uri.parse(uri).path ?: return false
            val f = File(path)
            return f.exists() && f.length() > 32_768L
        }
        val cached = audioFileFor(song.id)
        return cached.exists() && cached.length() > 32_768L
    }

    fun getExistingOfflineAudioUri(songId: String): String? {
        val file = audioFileFor(songId)
        return if (file.exists() && file.length() > 32_768L) {
            Uri.fromFile(file).toString()
        } else {
            null
        }
    }

    fun getExistingOfflineArtUri(songId: String): String? {
        val file = artFileFor(songId)
        return if (file.exists() && file.length() > 1024L) {
            Uri.fromFile(file).toString()
        } else {
            null
        }
    }

    /**
     * Automatically caches a playing online song in the background so future playback works 100% offline.
     */
    fun cachePlayingSongInBackground(
        song: SongEntity,
        streamUrl: String,
        artworkUrl: String?,
        durationSec: Int,
        onCached: (SongEntity) -> Unit = {}
    ) {
        if (!streamUrl.startsWith("http", ignoreCase = true)) return
        if (isSongOfflineReady(song)) return
        if (!inFlightDownloads.add(song.id)) return

        _status.update { it.copy(downloadingSongIds = it.downloadingSongIds + song.id) }
        scope.launch {
            try {
                val localAudioUri = downloadAudioFile(song.id, streamUrl)
                val localArtUri = artworkUrl?.takeIf { it.startsWith("http", ignoreCase = true) }
                    ?.let { downloadArtFile(song.id, it) }
                // Cache lyrics silently for offline reading too
                runCatching { LyricsClient.fetchAndCacheLyrics(context, song.id, song.title, song.artist, offlineOnly = false) }

                if (localAudioUri != null) {
                    val detectedDur = extractAudioDurationSec(audioFileFor(song.id))
                        ?.coerceAtLeast(60)
                        ?: durationSec.coerceAtLeast(60)
                    repository.markSongOfflineReady(
                        songId = song.id,
                        localAudioFileUri = localAudioUri,
                        durationSec = detectedDur,
                        localArtworkFileUri = localArtUri
                    )
                    val updated = song.copy(
                        localUri = localAudioUri,
                        durationSec = detectedDur,
                        artworkKey = localArtUri ?: song.artworkKey
                    )
                    onCached(updated)
                }
            } finally {
                inFlightDownloads.remove(song.id)
                _status.update {
                    it.copy(
                        downloadingSongIds = it.downloadingSongIds - song.id,
                        storageBytes = computeStorageBytes(),
                        isNetworkAvailable = checkNetworkConnected()
                    )
                }
            }
        }
    }

    /**
     * Explicitly downloads a single song (resolving real >= 1 min audio if needed) for offline playback.
     */
    suspend fun downloadSingleSong(song: SongEntity): SongEntity? = withContext(Dispatchers.IO) {
        if (isSongOfflineReady(song)) {
            val existingUri = getExistingOfflineAudioUri(song.id)
            if (existingUri != null && song.localUri != existingUri) {
                val existingArt = getExistingOfflineArtUri(song.id)
                repository.markSongOfflineReady(song.id, existingUri, song.durationSec.coerceAtLeast(60), existingArt)
                return@withContext song.copy(localUri = existingUri, artworkKey = existingArt ?: song.artworkKey)
            }
            return@withContext song
        }

        if (!checkNetworkConnected()) {
            refreshStatus()
            return@withContext null
        }

        if (!inFlightDownloads.add(song.id)) return@withContext null
        _status.update { it.copy(downloadingSongIds = it.downloadingSongIds + song.id) }

        try {
            var streamUrl = song.localUri
            var artUrl = song.artworkKey.takeIf { it.startsWith("http", ignoreCase = true) }
            var album: String? = null
            var durSec = song.durationSec.coerceAtLeast(60)

            val needsResolve = streamUrl.isNullOrBlank() ||
                streamUrl.startsWith(PlaylistCatalogLoader.RESOLVE_URI_PREFIX) ||
                streamUrl.contains("itunes.apple.com", ignoreCase = true) ||
                song.durationSec < 60

            if (needsResolve) {
                val usedUrls = repository.getUsedStreamUrls(excludeSongId = song.id)
                val resolved = AudiusMusicClient.resolveRealRecording(
                    title = song.title,
                    artist = song.artist,
                    category = song.mood,
                    usedStreamUrls = usedUrls
                ) ?: return@withContext null
                streamUrl = resolved.streamUrl
                durSec = resolved.durationSec.coerceAtLeast(60)
                if (resolved.artworkUrl != null) artUrl = resolved.artworkUrl
                album = resolved.album
                repository.cacheResolvedTrack(song.id, streamUrl, durSec, artUrl, album)
            }

            if (streamUrl.isNullOrBlank() || !streamUrl.startsWith("http", ignoreCase = true)) {
                return@withContext null
            }

            val localAudioUri = downloadAudioFile(song.id, streamUrl) ?: return@withContext null
            val localArtUri = artUrl?.let { downloadArtFile(song.id, it) }
            runCatching { LyricsClient.fetchAndCacheLyrics(context, song.id, song.title, song.artist, offlineOnly = false) }

            val finalDur = extractAudioDurationSec(audioFileFor(song.id))
                ?.coerceAtLeast(60)
                ?: durSec.coerceAtLeast(60)

            repository.markSongOfflineReady(
                songId = song.id,
                localAudioFileUri = localAudioUri,
                durationSec = finalDur,
                localArtworkFileUri = localArtUri
            )

            song.copy(
                localUri = localAudioUri,
                durationSec = finalDur,
                artworkKey = localArtUri ?: artUrl ?: song.artworkKey,
                album = album ?: song.album
            )
        } finally {
            inFlightDownloads.remove(song.id)
            _status.update {
                it.copy(
                    downloadingSongIds = it.downloadingSongIds - song.id,
                    storageBytes = computeStorageBytes(),
                    isNetworkAvailable = checkNetworkConnected()
                )
            }
        }
    }

    /**
     * Downloads up to [maxBatchSize] songs sequentially in the background for offline listening.
     */
    fun startBatchOfflineDownload(
        songs: List<SongEntity>,
        maxBatchSize: Int = 25,
        onSongReady: (SongEntity) -> Unit = {},
        onFinished: (downloadedCount: Int) -> Unit = {}
    ) {
        if (_status.value.isBatchDownloading) return
        val pending = songs.filterNot { isSongOfflineReady(it) }.take(maxBatchSize)
        if (pending.isEmpty()) {
            onFinished(0)
            return
        }

        batchJob?.cancel()
        batchJob = scope.launch {
            var successCount = 0
            _status.update {
                it.copy(
                    isBatchDownloading = true,
                    batchCompleted = 0,
                    batchTotal = pending.size,
                    batchCurrentTitle = pending.first().title
                )
            }
            try {
                pending.forEachIndexed { idx, song ->
                    if (!isActive || !checkNetworkConnected()) return@launch
                    _status.update {
                        it.copy(
                            batchCompleted = idx,
                            batchCurrentTitle = song.title
                        )
                    }
                    val updated = downloadSingleSong(song)
                    if (updated != null) {
                        successCount++
                        onSongReady(updated)
                    }
                }
            } finally {
                _status.update {
                    it.copy(
                        isBatchDownloading = false,
                        batchCompleted = successCount,
                        batchCurrentTitle = "",
                        storageBytes = computeStorageBytes(),
                        isNetworkAvailable = checkNetworkConnected()
                    )
                }
                withContext(Dispatchers.Main) {
                    onFinished(successCount)
                }
            }
        }
    }

    fun cancelBatchDownload() {
        batchJob?.cancel()
        batchJob = null
        _status.update {
            it.copy(
                isBatchDownloading = false,
                batchCurrentTitle = "",
                storageBytes = computeStorageBytes()
            )
        }
    }

    fun deleteOfflineFilesForSong(songId: String) {
        runCatching { audioFileFor(songId).delete() }
        runCatching { File(audioDir, "${safeName(songId)}.tmp").delete() }
        runCatching { artFileFor(songId).delete() }
        runCatching { File(lyricsDir, "${safeName(songId)}.json").delete() }
        refreshStatus()
    }

    suspend fun clearAllCachedOfflineFiles() = withContext(Dispatchers.IO) {
        cancelBatchDownload()
        val allSongs = repository.getAllSongsOnce()
        for (song in allSongs) {
            val uri = song.localUri ?: continue
            if (uri.startsWith("file://", ignoreCase = true)) {
                repository.resetOfflineSongToStreamable(song)
            }
        }
        audioDir.listFiles()?.forEach { runCatching { it.delete() } }
        artDir.listFiles()?.forEach { runCatching { it.delete() } }
        lyricsDir.listFiles()?.forEach { runCatching { it.delete() } }
        refreshStatus()
    }

    private suspend fun downloadAudioFile(songId: String, streamUrl: String): String? {
        val target = audioFileFor(songId)
        if (target.exists() && target.length() > 32_768L) {
            return Uri.fromFile(target).toString()
        }
        val tmp = File(audioDir, "${safeName(songId)}.tmp")
        return try {
            val finalUrl = AudiusMusicClient.resolveStreamUrl(streamUrl)
            val conn = (URL(finalUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 20_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Madhuram-Android/1.0")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { out ->
                        val buffer = ByteArray(16 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (tmp.exists() && tmp.length() > 32_768L) {
                if (target.exists()) target.delete()
                if (tmp.renameTo(target)) {
                    Uri.fromFile(target).toString()
                } else {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                    Uri.fromFile(target).toString()
                }
            } else {
                tmp.delete()
                null
            }
        } catch (_: Exception) {
            runCatching { tmp.delete() }
            null
        }
    }

    private fun downloadArtFile(songId: String, artUrl: String): String? {
        val target = artFileFor(songId)
        if (target.exists() && target.length() > 1024L) {
            return Uri.fromFile(target).toString()
        }
        return try {
            val conn = (URL(artUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 8000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Madhuram-Android/1.0")
            }
            try {
                if (conn.responseCode !in 200..299) return null
                conn.inputStream.use { input ->
                    FileOutputStream(target).use { out ->
                        input.copyTo(out)
                    }
                }
            } finally {
                conn.disconnect()
            }
            if (target.exists() && target.length() > 1024L) {
                Uri.fromFile(target).toString()
            } else {
                target.delete()
                null
            }
        } catch (_: Exception) {
            runCatching { target.delete() }
            null
        }
    }

    private fun extractAudioDurationSec(file: File): Int? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            ms?.let { (it / 1000L).toInt() }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun audioFileFor(songId: String): File = File(audioDir, "${safeName(songId)}.mp3")
    private fun artFileFor(songId: String): File = File(artDir, "${safeName(songId)}.jpg")

    private fun safeName(id: String): String =
        id.replace(Regex("[^a-zA-Z0-9._-]"), "_")

    private fun computeStorageBytes(): Long {
        val audioBytes = audioDir.listFiles()?.sumOf { it.length() } ?: 0L
        val artBytes = artDir.listFiles()?.sumOf { it.length() } ?: 0L
        val lyricsBytes = lyricsDir.listFiles()?.sumOf { it.length() } ?: 0L
        return audioBytes + artBytes + lyricsBytes
    }

    companion object {
        fun formatStorageSize(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb < 0.1) "< 0.1 MB" else String.format("%.1f MB", mb)
        }
    }
}
