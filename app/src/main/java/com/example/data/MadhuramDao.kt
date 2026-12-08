package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MadhuramDao {

    @Query("SELECT * FROM songs WHERE isPrivate = 0 AND localUri IS NOT NULL AND localUri != '' ORDER BY addedAt DESC")
    fun observePublicSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE isPrivate = 1 AND localUri IS NOT NULL AND localUri != '' ORDER BY addedAt DESC")
    fun observePrivateSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs WHERE localUri IS NOT NULL AND localUri != '' ORDER BY addedAt DESC")
    fun observeAllSongs(): Flow<List<SongEntity>>

    @Query("SELECT * FROM songs ORDER BY addedAt DESC")
    suspend fun getAllSongsOnce(): List<SongEntity>

    @Query("SELECT * FROM songs WHERE id = :songId LIMIT 1")
    suspend fun getSongById(songId: String): SongEntity?

    @Query("SELECT localUri FROM songs WHERE localUri LIKE 'http%' AND id != :excludeId")
    suspend fun getUsedHttpStreamUrls(excludeId: String): List<String>

    @Query("DELETE FROM songs")
    suspend fun deleteAllSongs()

    @Query("SELECT COUNT(*) FROM songs WHERE id LIKE :prefix")
    suspend fun countSongsWithPrefix(prefix: String): Int

    @Query("DELETE FROM playlists WHERE name IN (:names)")
    suspend fun deletePlaylistsByNames(names: List<String>)

    @Query("SELECT COUNT(*) FROM songs")
    suspend fun getSongCount(): Int

    @Query("SELECT COUNT(*) FROM playlists")
    suspend fun getPlaylistCount(): Int

    @Query("SELECT * FROM playlists WHERE name = :name LIMIT 1")
    suspend fun getPlaylistByName(name: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSongs(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSongsIfMissing(songs: List<SongEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSong(song: SongEntity)

    @Query("UPDATE songs SET isFavorite = :favorite WHERE id = :songId")
    suspend fun updateFavorite(songId: String, favorite: Boolean)

    @Query("UPDATE songs SET isPrivate = :isPrivate WHERE id = :songId")
    suspend fun updatePrivate(songId: String, isPrivate: Boolean)

    @Query("UPDATE songs SET localUri = :streamUrl, durationSec = :durationSec WHERE id = :songId")
    suspend fun updateResolvedAudio(songId: String, streamUrl: String, durationSec: Int)

    @Query("UPDATE songs SET localUri = 'resolve://' || id, durationSec = 210 WHERE (id LIKE 'desi370_%' OR id LIKE 'new414_%') AND (durationSec < 60 OR localUri LIKE '%itunes.apple.com%')")
    suspend fun resetShortPreviewSongs()

    @Query("UPDATE songs SET artworkKey = :artworkUrl WHERE id = :songId AND artworkKey NOT LIKE 'http%' AND artworkKey NOT LIKE 'file://%'")
    suspend fun updateArtworkIfFallback(songId: String, artworkUrl: String)

    @Query("UPDATE songs SET artworkKey = :localArtUri WHERE id = :songId")
    suspend fun updateArtworkDirect(songId: String, localArtUri: String)

    @Query("UPDATE songs SET album = :album WHERE id = :songId AND (album LIKE '%New Hits' OR album LIKE '%Marwadi & Desi' OR album LIKE '%Collection')")
    suspend fun updateAlbumIfGeneric(songId: String, album: String)

    @Query("DELETE FROM songs WHERE id = :songId")
    suspend fun deleteSong(songId: String)

    @Transaction
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylistsWithSongs(): Flow<List<PlaylistWithSongs>>

    @Transaction
    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun observePlaylistWithSongs(playlistId: Long): Flow<PlaylistWithSongs?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addSongToPlaylist(crossRef: PlaylistSongCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addSongsToPlaylist(crossRefs: List<PlaylistSongCrossRef>)

    @Query("DELETE FROM playlist_song_cross_ref WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSongFromPlaylist(playlistId: Long, songId: String)
}
