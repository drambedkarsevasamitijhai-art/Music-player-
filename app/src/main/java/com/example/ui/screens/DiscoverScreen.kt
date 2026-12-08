package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.BluetoothRoutingState
import com.example.audio.OfflineStatusState
import com.example.audio.PlaybackState
import com.example.data.AudioAndVaultPrefs
import com.example.data.SongEntity
import com.example.ui.components.SongArtworkImage
import com.example.ui.components.SongRowItem
import com.example.ui.components.formatDurationSeconds
import com.example.ui.theme.AmberGold
import com.example.ui.theme.JadeTeal
import com.example.ui.theme.MidnightPlum

private val MOOD_FILTERS = listOf(
    "All Songs",
    "Offline Ready",
    "Romantic",
    "Indie Acoustic",
    "Sad",
    "Happy",
    "Favorites",
    "My MP3s"
)

@Composable
fun DiscoverScreen(
    allPublicSongs: List<SongEntity>,
    filteredSongs: List<SongEntity>,
    searchQuery: String,
    selectedMood: String,
    isLoadingCatalog: Boolean,
    isSearchingOnline: Boolean,
    playbackState: PlaybackState,
    btState: BluetoothRoutingState,
    offlineStatus: OfflineStatusState,
    prefs: AudioAndVaultPrefs,
    isSongOfflineReady: (SongEntity) -> Boolean,
    onSearchChange: (String) -> Unit,
    onSearchOnline: (String) -> Unit,
    onRefreshNewReleases: () -> Unit,
    onMoodSelect: (String) -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    onShufflePlayAll: () -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    onMoveToPrivate: (SongEntity) -> Unit,
    onDownloadOffline: (SongEntity) -> Unit,
    onDeleteSong: (SongEntity) -> Unit,
    onOpenOfflineManager: () -> Unit,
    onImportAudioClick: () -> Unit,
    onOpenDualBluetoothTab: () -> Unit,
    modifier: Modifier = Modifier
) {
    val featuredSongs = allPublicSongs.take(8)
    val offlineReadyCount = allPublicSongs.count { isSongOfflineReady(it) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF1E142D),
                        MidnightPlum,
                        MidnightPlum
                    )
                )
            ),
        contentPadding = PaddingValues(bottom = 124.dp)
    ) {
        // Editorial Hero Header
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${allPublicSongs.size} Unique Marwadi, Hindi & Desi Songs",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AmberGold
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            onClick = onRefreshNewReleases,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("refresh_new_releases_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (isLoadingCatalog) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                        color = JadeTeal
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = "Refresh New Releases",
                                        tint = JadeTeal,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                        Surface(
                            onClick = onImportAudioClick,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("import_public_audio_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.AudioFile,
                                    contentDescription = stringResource(R.string.action_import_audio),
                                    tint = AmberGold,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Surface(
                            onClick = onShufflePlayAll,
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("shuffle_all_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Shuffle,
                                    contentDescription = stringResource(R.string.action_shuffle),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Quick Status Ribbon: Dual Bluetooth & Background Play
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = onOpenDualBluetoothTab,
                        shape = RoundedCornerShape(14.dp),
                        color = if (btState.dualModeEnabled) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("discover_dual_bt_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BluetoothAudio,
                                contentDescription = null,
                                tint = if (btState.dualModeEnabled) JadeTeal else AmberGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = btState.summaryLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (btState.dualModeEnabled) JadeTeal else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Surface(
                        onClick = onOpenOfflineManager,
                        shape = RoundedCornerShape(14.dp),
                        color = if (prefs.offlineModeEnabled || !offlineStatus.isNetworkAvailable || offlineReadyCount > 0) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.testTag("discover_offline_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (prefs.offlineModeEnabled || !offlineStatus.isNetworkAvailable) {
                                    Icons.Filled.CloudOff
                                } else {
                                    Icons.Filled.OfflinePin
                                },
                                contentDescription = "Offline Manager",
                                tint = JadeTeal,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    prefs.offlineModeEnabled -> "Offline ($offlineReadyCount)"
                                    offlineStatus.isBatchDownloading -> "Saving ${offlineStatus.batchCompleted}/${offlineStatus.batchTotal}"
                                    else -> "$offlineReadyCount Offline"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = JadeTeal,
                                maxLines = 1
                            )
                        }
                    }

                    if (playbackState.backgroundServiceActive) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = AmberGold,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = "BG Play",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = AmberGold
                                )
                            }
                        }
                    }
                }

                if (offlineStatus.isBatchDownloading && offlineStatus.batchTotal > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        onClick = onOpenOfflineManager,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                text = "Saving Offline (${offlineStatus.batchCompleted}/${offlineStatus.batchTotal}): ${offlineStatus.batchCurrentTitle}",
                                style = MaterialTheme.typography.labelSmall,
                                color = JadeTeal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(5.dp))
                            LinearProgressIndicator(
                                progress = {
                                    (offlineStatus.batchCompleted.toFloat() / offlineStatus.batchTotal.toFloat()).coerceIn(0f, 1f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = JadeTeal
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Search Bar + Live Online Real Song Fetch
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = {
                        Text(
                            text = "Search Marwadi, Rajasthani Folk, Hindi songs…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isSearchingOnline) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .padding(end = 10.dp)
                                        .size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = JadeTeal
                                )
                            } else if (searchQuery.isNotBlank()) {
                                Surface(
                                    onClick = { onSearchOnline(searchQuery) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    modifier = Modifier.testTag("search_online_btn")
                                ) {
                                    Text(
                                        text = "Search",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = JadeTeal,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = { if (searchQuery.isNotBlank()) onSearchOnline(searchQuery) }
                    ),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = AmberGold,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("discover_search_input")
                )
            }
        }

        // Mood / Category Chips
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(MOOD_FILTERS) { mood ->
                    val selected = selectedMood == mood
                    FilterChip(
                        selected = selected,
                        onClick = { onMoodSelect(mood) },
                        label = { Text(mood, style = MaterialTheme.typography.labelLarge) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            containerColor = MaterialTheme.colorScheme.surface,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = MaterialTheme.colorScheme.outlineVariant,
                            selectedBorderColor = AmberGold
                        ),
                        modifier = Modifier.testTag("mood_chip_$mood")
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        // Recently Played Strip (Modern Quick Resume)
        if (searchQuery.isBlank() && selectedMood == "All Songs" && playbackState.recentlyPlayed.isNotEmpty()) {
            item {
                Text(
                    text = "Recently Played",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(playbackState.recentlyPlayed, key = { "recent_${it.id}" }) { recent ->
                        Surface(
                            onClick = { onPlaySong(recent, playbackState.recentlyPlayed) },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                            modifier = Modifier
                                .width(196.dp)
                                .testTag("recent_chip_${recent.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SongArtworkImage(
                                    artworkKey = recent.artworkKey,
                                    contentDescription = recent.title,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = recent.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = recent.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }

        // Featured Carousel
        if (searchQuery.isBlank() && selectedMood == "All Songs" && featuredSongs.isNotEmpty()) {
            item {
                Text(
                    text = "Featured New Hits",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(featuredSongs, key = { "feat_${it.id}" }) { song ->
                        FeaturedSongCard(
                            song = song,
                            isCurrent = playbackState.currentSong?.id == song.id,
                            onClick = { onPlaySong(song, allPublicSongs) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(22.dp))
            }
        }

        // All Songs Section Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (selectedMood == "All Songs") "All Unique Songs" else selectedMood,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "${filteredSongs.size} songs",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        if (filteredSongs.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (isLoadingCatalog || isSearchingOnline) {
                        CircularProgressIndicator(color = AmberGold)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Fetching real newly released songs…",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.MusicNote,
                            contentDescription = null,
                            tint = AmberGold,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "No saved match for \"$searchQuery\""
                            else "No songs in this view yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (searchQuery.isNotBlank()) "Tap Search Online to fetch real newly released recordings."
                            else "Load fresh releases from online or import original MP3s from your device.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (searchQuery.isNotBlank()) onSearchOnline(searchQuery)
                                    else onRefreshNewReleases()
                                }
                            ) {
                                Text(if (searchQuery.isNotBlank()) "Search Online" else "Load New Releases")
                            }
                            FilledTonalButton(onClick = onImportAudioClick) {
                                Text("Import MP3s")
                            }
                        }
                    }
                }
            }
        } else {
            items(filteredSongs, key = { it.id }) { song ->
                SongRowItem(
                    song = song,
                    isCurrentSong = playbackState.currentSong?.id == song.id,
                    isPlaying = playbackState.isPlaying,
                    isOfflineReady = isSongOfflineReady(song),
                    isDownloadingOffline = song.id in offlineStatus.downloadingSongIds,
                    onPlayClick = { onPlaySong(song, filteredSongs) },
                    onFavoriteClick = { onToggleFavorite(song) },
                    onAddToPlaylistClick = { onAddToPlaylist(song) },
                    onTogglePrivateClick = { onMoveToPrivate(song) },
                    onDownloadOfflineClick = { onDownloadOffline(song) },
                    onDeleteSongClick = { onDeleteSong(song) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun FeaturedSongCard(
    song: SongEntity,
    isCurrent: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(178.dp)
            .height(216.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(
                width = if (isCurrent) 2.dp else 1.dp,
                color = if (isCurrent) AmberGold else Color.White.copy(alpha = 0.12f),
                shape = RoundedCornerShape(24.dp)
            )
            .clickable(onClick = onClick)
            .testTag("featured_card_${song.id}")
    ) {
        SongArtworkImage(
            artworkKey = song.artworkKey,
            contentDescription = song.title,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.10f),
                            Color.Black.copy(alpha = 0.35f),
                            Color(0xFF0E0B14).copy(alpha = 0.92f)
                        )
                    )
                )
        )

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color.Black.copy(alpha = 0.58f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        ) {
            Text(
                text = formatDurationSeconds(song.durationSec),
                style = MaterialTheme.typography.labelMedium,
                color = AmberGold,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        Surface(
            shape = CircleShape,
            color = AmberGold,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
                .size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = "Play ${song.title}",
                    tint = Color(0xFF251703),
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp)
        ) {
            Text(
                text = song.album.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = JadeTeal,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
