package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlaybackState
import com.example.data.PlaylistWithSongs
import com.example.data.SongEntity
import com.example.ui.components.SongRowItem
import com.example.ui.components.artworkResForKey
import com.example.ui.components.formatDurationSeconds
import com.example.ui.components.playlistCoverColors
import com.example.ui.theme.AmberGold
import com.example.ui.theme.JadeTeal
import com.example.ui.theme.MidnightPlum

@Composable
fun PlaylistsScreen(
    playlists: List<PlaylistWithSongs>,
    allPublicSongs: List<SongEntity>,
    playbackState: PlaybackState,
    downloadingSongIds: Set<String>,
    isSongOfflineReady: (SongEntity) -> Boolean,
    onCreatePlaylistClick: () -> Unit,
    onDeletePlaylist: (Long, String) -> Unit,
    onAddSongToPlaylist: (Long, String, SongEntity) -> Unit,
    onRemoveSongFromPlaylist: (Long, String) -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onMoveToPrivate: (SongEntity) -> Unit,
    onDownloadOffline: (SongEntity) -> Unit,
    onDeleteSong: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var openedPlaylistId by remember { mutableStateOf<Long?>(null) }
    val activePlaylist = playlists.firstOrNull { it.playlist.id == openedPlaylistId }

    if (activePlaylist != null) {
        BackHandler { openedPlaylistId = null }
        PlaylistDetailView(
            playlistWithSongs = activePlaylist,
            availableSongs = allPublicSongs,
            playbackState = playbackState,
            downloadingSongIds = downloadingSongIds,
            isSongOfflineReady = isSongOfflineReady,
            onBack = { openedPlaylistId = null },
            onDeletePlaylist = {
                onDeletePlaylist(activePlaylist.playlist.id, activePlaylist.playlist.name)
                openedPlaylistId = null
            },
            onPlaySong = onPlaySong,
            onToggleFavorite = onToggleFavorite,
            onAddSong = { song ->
                onAddSongToPlaylist(activePlaylist.playlist.id, activePlaylist.playlist.name, song)
            },
            onRemoveSong = { songId ->
                onRemoveSongFromPlaylist(activePlaylist.playlist.id, songId)
            },
            onMoveToPrivate = onMoveToPrivate,
            onDownloadOffline = onDownloadOffline,
            onDeleteSong = onDeleteSong,
            modifier = modifier
        )
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF1E142D), MidnightPlum)
                    )
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.playlists_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.playlists_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onCreatePlaylistClick,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("create_playlist_btn")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.create_playlist))
                }
            }

            if (playlists.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.QueueMusic,
                            contentDescription = null,
                            tint = AmberGold,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Create your first melodious playlist",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Group Humsafar, Dhun, Sahiba and your favorite tracks by mood.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 164.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(playlists, key = { it.playlist.id }) { item ->
                        PlaylistGridCard(
                            item = item,
                            onOpen = { openedPlaylistId = item.playlist.id },
                            onQuickPlay = {
                                val visibleSongs = item.songs.filter { !it.isPrivate }
                                if (visibleSongs.isNotEmpty()) {
                                    onPlaySong(visibleSongs.first(), visibleSongs)
                                } else {
                                    openedPlaylistId = item.playlist.id
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistGridCard(
    item: PlaylistWithSongs,
    onOpen: () -> Unit,
    onQuickPlay: () -> Unit
) {
    val visibleSongs = item.songs.filter { !it.isPrivate }
    val totalMin = (visibleSongs.sumOf { it.durationSec } / 60).coerceAtLeast(0)
    val coverSong = visibleSongs.firstOrNull()

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(206.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(playlistCoverColors(item.playlist.coverColorIndex)))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
            .clickable(onClick = onOpen)
            .testTag("playlist_card_${item.playlist.id}")
    ) {
        if (coverSong != null) {
            com.example.ui.components.SongArtworkImage(
                artworkKey = coverSong.artworkKey,
                contentDescription = item.playlist.name,
                alpha = 0.42f,
                modifier = Modifier.fillMaxSize()
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xFF0E0B14).copy(alpha = 0.90f))
                    )
                )
        )

        Surface(
            onClick = onQuickPlay,
            shape = CircleShape,
            color = AmberGold,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Play ${item.playlist.name}",
                    tint = Color(0xFF251703)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp)
        ) {
            Text(
                text = item.playlist.mood.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = AmberGold,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = item.playlist.name,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${visibleSongs.size} songs • ${totalMin}m",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlaylistDetailView(
    playlistWithSongs: PlaylistWithSongs,
    availableSongs: List<SongEntity>,
    playbackState: PlaybackState,
    downloadingSongIds: Set<String>,
    isSongOfflineReady: (SongEntity) -> Boolean,
    onBack: () -> Unit,
    onDeletePlaylist: () -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onAddSong: (SongEntity) -> Unit,
    onRemoveSong: (String) -> Unit,
    onMoveToPrivate: (SongEntity) -> Unit,
    onDownloadOffline: (SongEntity) -> Unit,
    onDeleteSong: (SongEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    var showAddSongsSheet by remember { mutableStateOf(false) }
    val songs = playlistWithSongs.songs.filter { !it.isPrivate }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MidnightPlum),
        contentPadding = PaddingValues(bottom = 120.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            playlistCoverColors(playlistWithSongs.playlist.coverColorIndex) + listOf(MidnightPlum)
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("playlist_detail_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                        IconButton(
                            onClick = onDeletePlaylist,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("delete_playlist_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.action_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = playlistWithSongs.playlist.mood.uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = AmberGold
                    )
                    Text(
                        text = playlistWithSongs.playlist.name,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White
                    )
                    Text(
                        text = "${songs.size} soft melodies",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = {
                                if (songs.isNotEmpty()) onPlaySong(songs.first(), songs)
                            },
                            enabled = songs.isNotEmpty(),
                            modifier = Modifier.testTag("playlist_play_all_btn")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Play All")
                        }
                        FilledTonalButton(
                            onClick = { showAddSongsSheet = true },
                            modifier = Modifier.testTag("playlist_add_songs_btn")
                        ) {
                            Icon(Icons.Filled.PlaylistAdd, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.playlist_add_songs))
                        }
                    }
                }
            }
        }

        if (songs.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.playlist_empty_songs),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(songs, key = { it.id }) { song ->
                SongRowItem(
                    song = song,
                    isCurrentSong = playbackState.currentSong?.id == song.id,
                    isPlaying = playbackState.isPlaying,
                    isOfflineReady = isSongOfflineReady(song),
                    isDownloadingOffline = song.id in downloadingSongIds,
                    onPlayClick = { onPlaySong(song, songs) },
                    onFavoriteClick = { onToggleFavorite(song) },
                    onAddToPlaylistClick = { showAddSongsSheet = true },
                    onTogglePrivateClick = { onMoveToPrivate(song) },
                    onDownloadOfflineClick = { onDownloadOffline(song) },
                    onDeleteSongClick = { onDeleteSong(song) },
                    extraMenuActionLabel = "Remove from Playlist",
                    onExtraMenuAction = { onRemoveSong(song.id) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                )
            }
        }
    }

    if (showAddSongsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val existingIds = songs.map { it.id }.toSet()
        ModalBottomSheet(
            onDismissRequest = { showAddSongsSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    text = "Add Melodies to ${playlistWithSongs.playlist.name}",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(availableSongs, key = { it.id }) { song ->
                        val isIn = song.id in existingIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable {
                                    if (isIn) onRemoveSong(song.id) else onAddSong(song)
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            com.example.ui.components.SongArtworkImage(
                                artworkKey = song.artworkKey,
                                contentDescription = song.title,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(song.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${song.artist} • ${formatDurationSeconds(song.durationSec)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (isIn) Icons.Filled.CheckCircle else Icons.Outlined.AddCircleOutline,
                                contentDescription = if (isIn) "Added" else "Add",
                                tint = if (isIn) JadeTeal else AmberGold
                            )
                        }
                    }
                }
            }
        }
    }
}
