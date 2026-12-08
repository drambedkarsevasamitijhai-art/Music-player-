package com.example.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class MusicRepository(
    private val appContext: Context,
    private val dao: MadhuramDao,
    val prefs: PrefsRepository
) {
    val publicSongs: Flow<List<SongEntity>> = dao.observePublicSongs()
    val privateSongs: Flow<List<SongEntity>> = dao.observePrivateSongs()
    val allSongs: Flow<List<SongEntity>> = dao.observeAllSongs()
    val playlistsWithSongs: Flow<List<PlaylistWithSongs>> = dao.observePlaylistsWithSongs()

    fun observePlaylist(playlistId: Long): Flow<PlaylistWithSongs?> =
        dao.observePlaylistWithSongs(playlistId)

    suspend fun getAllSongsOnce(): List<SongEntity> = withContext(Dispatchers.IO) {
        dao.getAllSongsOnce()
    }

    suspend fun getSongById(songId: String): SongEntity? = withContext(Dispatchers.IO) {
        dao.getSongById(songId)
    }

    suspend fun getUsedStreamUrls(excludeSongId: String = ""): Set<String> = withContext(Dispatchers.IO) {
        dao.getUsedHttpStreamUrls(excludeSongId).toSet()
    }

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val currentPrefs = prefs.prefsFlow.first()
        val dedupedCatalog = PlaylistCatalogLoader.loadSongs(appContext)
        if (dedupedCatalog.isEmpty()) return@withContext

        val needsMigration = currentPrefs.catalogSeedVersion < PlaylistCatalogLoader.CATALOG_VERSION
        if (needsMigration) {
            dao.deleteAllSongs()
            dao.deletePlaylistsByNames(
                listOf(
                    "My 205 Hindi Hits",
                    "New Favorites",
                    "Late Night Vibes",
                    "Romantic Hits",
                    "Indie Acoustic",
                    "Soulful & Sad",
                    "Happy & Feel Good",
                    "All 414 New Songs",
                    "Pure Marwadi & Desi",
                    "Romantic Folk & Hindi",
                    "Indie & Sufi Acoustic",
                    "Desi & Rajasthani Happy"
                )
            )
            prefs.clearDeletedSongIds()
            dao.insertSongs(dedupedCatalog)
            prefs.setCatalogSeedVersion(PlaylistCatalogLoader.CATALOG_VERSION)

            ensurePlaylistWithSongs(
                name = "Pure Marwadi & Desi",
                mood = "Complete Marwadi & Hindi Desi",
                coverColorIndex = 0,
                songs = dedupedCatalog
            )
            ensurePlaylistWithSongs(
                name = "Romantic Folk & Hindi",
                mood = "Soft & Romantic",
                coverColorIndex = 1,
                songs = dedupedCatalog.filter { it.mood.equals("Romantic", ignoreCase = true) }
            )
            ensurePlaylistWithSongs(
                name = "Indie & Sufi Acoustic",
                mood = "Unplugged Folk & Sufi",
                coverColorIndex = 2,
                songs = dedupedCatalog.filter { it.mood.equals("Indie Acoustic", ignoreCase = true) }
            )
            ensurePlaylistWithSongs(
                name = "Soulful & Sad",
                mood = "Deep Emotional Melodies",
                coverColorIndex = 3,
                songs = dedupedCatalog.filter { it.mood.equals("Sad", ignoreCase = true) }
            )
            ensurePlaylistWithSongs(
                name = "Desi & Rajasthani Happy",
                mood = "Festive & Upbeat Desi",
                coverColorIndex = 0,
                songs = dedupedCatalog.filter { it.mood.equals("Happy", ignoreCase = true) }
            )
        } else {
            // Respect deleted songs permanently; remove any accidental duplicates & short previews
            dao.resetShortPreviewSongs()
            removeAnyDuplicateSongs()
        }
    }

    private suspend fun removeAnyDuplicateSongs() {
        val all = dao.getAllSongsOnce()
        val seenKeys = HashSet<String>(all.size)
        for (song in all) {
            val key = PlaylistCatalogLoader.canonicalTitleKey(song.title)
            if (key.isNotEmpty() && !seenKeys.add(key)) {
                dao.deleteSong(song.id)
            }
        }
    }

    private suspend fun ensurePlaylistWithSongs(
        name: String,
        mood: String,
        coverColorIndex: Int,
        songs: List<SongEntity>
    ) {
        if (songs.isEmpty()) return
        val existing = dao.getPlaylistByName(name)
        val playlistId = existing?.id ?: dao.insertPlaylist(
            PlaylistEntity(
                name = name,
                mood = mood,
                coverColorIndex = coverColorIndex
            )
        )
        if (existing == null) {
            val refs = songs.map { song ->
                PlaylistSongCrossRef(playlistId = playlistId, songId = song.id)
            }
            dao.addSongsToPlaylist(refs)
        }
    }

    suspend fun toggleFavorite(songId: String, current: Boolean) {
        dao.updateFavorite(songId, !current)
    }

    suspend fun setSongPrivate(songId: String, isPrivate: Boolean) {
        dao.updatePrivate(songId, isPrivate)
    }

    suspend fun deleteSongPermanently(songId: String) = withContext(Dispatchers.IO) {
        dao.deleteSong(songId)
        prefs.addDeletedSongId(songId)
    }

    /**
     * Inserts a local MP3 only if no song with the same canonical title already exists (zero repeats).
     * Returns true if added, false if skipped as duplicate.
     */
    suspend fun addImportedSongNoRepeat(song: SongEntity): Boolean = withContext(Dispatchers.IO) {
        val targetKey = PlaylistCatalogLoader.canonicalTitleKey(song.title)
        val existingKeys = dao.getAllSongsOnce()
            .map { PlaylistCatalogLoader.canonicalTitleKey(it.title) }
            .toSet()
        if (targetKey.isNotEmpty() && targetKey in existingKeys) {
            return@withContext false
        }
        dao.insertSong(song)
        true
    }

    /**
     * Inserts online tracks while strictly skipping any song whose canonical title already exists.
     */
    suspend fun insertOnlineTracksNoRepeat(songs: List<SongEntity>): Int = withContext(Dispatchers.IO) {
        if (songs.isEmpty()) return@withContext 0
        val existingKeys = dao.getAllSongsOnce()
            .map { PlaylistCatalogLoader.canonicalTitleKey(it.title) }
            .toMutableSet()
        val uniqueToInsert = mutableListOf<SongEntity>()
        for (song in songs) {
            val key = PlaylistCatalogLoader.canonicalTitleKey(song.title)
            if (key.isNotEmpty() && existingKeys.add(key)) {
                uniqueToInsert.add(song)
            }
        }
        if (uniqueToInsert.isNotEmpty()) {
            dao.insertSongsIfMissing(uniqueToInsert)
        }
        uniqueToInsert.size
    }

    suspend fun cacheResolvedTrack(
        songId: String,
        streamUrl: String,
        durationSec: Int,
        artworkUrl: String?,
        album: String?
    ) {
        dao.updateResolvedAudio(songId, streamUrl, durationSec)
        if (!artworkUrl.isNullOrBlank() &&
            (artworkUrl.startsWith("http", ignoreCase = true) || artworkUrl.startsWith("file://", ignoreCase = true))
        ) {
            dao.updateArtworkIfFallback(songId, artworkUrl)
        }
        if (!album.isNullOrBlank()) {
            dao.updateAlbumIfGeneric(songId, album)
        }
    }

    suspend fun markSongOfflineReady(
        songId: String,
        localAudioFileUri: String,
        durationSec: Int,
        localArtworkFileUri: String?
    ) = withContext(Dispatchers.IO) {
        dao.updateResolvedAudio(songId, localAudioFileUri, durationSec)
        if (!localArtworkFileUri.isNullOrBlank()) {
            dao.updateArtworkDirect(songId, localArtworkFileUri)
        }
    }

    suspend fun resetOfflineSongToStreamable(song: SongEntity) = withContext(Dispatchers.IO) {
        val numPart = song.id.removePrefix(PlaylistCatalogLoader.ID_PREFIX)
        if (song.id.startsWith(PlaylistCatalogLoader.ID_PREFIX) && numPart.isNotBlank()) {
            dao.updateResolvedAudio(
                songId = song.id,
                streamUrl = "${PlaylistCatalogLoader.RESOLVE_URI_PREFIX}$numPart",
                durationSec = song.durationSec.coerceAtLeast(180)
            )
        }
    }

    suspend fun cacheSongArtwork(songId: String, artworkUrl: String?, album: String?) {
        if (!artworkUrl.isNullOrBlank() &&
            (artworkUrl.startsWith("http", ignoreCase = true) || artworkUrl.startsWith("file://", ignoreCase = true))
        ) {
            dao.updateArtworkIfFallback(songId, artworkUrl)
        }
        if (!album.isNullOrBlank()) {
            dao.updateAlbumIfGeneric(songId, album)
        }
    }

    suspend fun createPlaylist(name: String, mood: String, coverColorIndex: Int): Long {
        return dao.insertPlaylist(
            PlaylistEntity(
                name = name.trim(),
                mood = mood.trim().ifEmpty { "Soft & Melodious" },
                coverColorIndex = coverColorIndex
            )
        )
    }

    suspend fun deletePlaylist(playlistId: Long) {
        dao.deletePlaylist(playlistId)
    }

    suspend fun addSongToPlaylist(playlistId: Long, songId: String) {
        dao.addSongToPlaylist(PlaylistSongCrossRef(playlistId, songId))
    }

    suspend fun removeSongFromPlaylist(playlistId: Long, songId: String) {
        dao.removeSongFromPlaylist(playlistId, songId)
    }
}
