package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.DownloadForOffline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.BluetoothRoutingState
import com.example.audio.EqPreset
import com.example.audio.PlaybackState
import com.example.audio.RepeatMode
import com.example.audio.SongLyrics
import com.example.data.SongEntity
import com.example.ui.components.LiveLyricsBottomSheet
import com.example.ui.components.SleepTimerBottomSheet
import com.example.ui.components.SongArtworkImage
import com.example.ui.components.SoundEffectsBottomSheet
import com.example.ui.components.UpNextQueueBottomSheet
import com.example.ui.components.formatDurationMs
import com.example.ui.components.formatDurationSeconds
import com.example.ui.theme.AmberGold
import com.example.ui.theme.DustyRose
import com.example.ui.theme.JadeTeal
import com.example.ui.theme.MidnightPlum

@Composable
fun NowPlayingOverlay(
    playbackState: PlaybackState,
    btState: BluetoothRoutingState,
    activeLyrics: SongLyrics?,
    isLoadingLyrics: Boolean,
    isOfflineReady: Boolean,
    isDownloadingOffline: Boolean,
    onDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    onTogglePrivate: (SongEntity) -> Unit,
    onDownloadOffline: (SongEntity) -> Unit,
    onDeleteSong: (SongEntity) -> Unit,
    onOpenDualBluetooth: () -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onSelectEqPreset: (EqPreset) -> Unit,
    onBassBoostChange: (Float) -> Unit,
    onToggleSlowedChill: () -> Unit,
    onSpeedChange: (Float) -> Unit,
    onCrossfadeSecChange: (Int) -> Unit,
    onResetSoundFx: () -> Unit,
    onSetSleepMinutes: (Int) -> Unit,
    onSetSleepEndOfSong: () -> Unit,
    onCancelSleepTimer: () -> Unit,
    onRequestLyrics: (SongEntity) -> Unit
) {
    val song = playbackState.currentSong ?: return
    val context = LocalContext.current
    BackHandler { onDismiss() }

    val effects = playbackState.effects
    val accent = Color(song.accentHex)
    val artScale by animateFloatAsState(
        targetValue = if (playbackState.isPlaying) 1.0f else 0.93f,
        animationSpec = tween(350),
        label = "art_scale"
    )

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableFloatStateOf(0f) }
    var showSoundFxSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showLyricsSheet by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }

    val durationMs = playbackState.durationMs.coerceAtLeast(1000L)
    val displayPosMs = if (isScrubbing) scrubMs.toLong() else playbackState.positionMs

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.28f),
                        Color(0xFF1A1328),
                        MidnightPlum
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("now_playing_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.action_close),
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (song.isPrivate) "PRIVATE VAULT" else "NOW PLAYING",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (song.isPrivate) DustyRose else AmberGold
                    )
                    if (effects.isCrossfading) {
                        Text(
                            text = "Smooth Crossfade (${effects.crossfadeSec}s)…",
                            style = MaterialTheme.typography.labelSmall,
                            color = JadeTeal
                        )
                    } else if (effects.hasActiveSleepTimer) {
                        Text(
                            text = if (effects.sleepEndOfSong) "Sleep: End of Song"
                            else "Sleep in ${formatDurationSeconds(effects.sleepTimerRemainingSec)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = JadeTeal
                        )
                    } else if (playbackState.backgroundServiceActive) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.GraphicEq,
                                contentDescription = null,
                                tint = JadeTeal,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.bg_play_active_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = JadeTeal
                            )
                        }
                    }
                }

                IconButton(
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "Listening to \"${song.title}\" by ${song.artist} on Madhuram"
                            )
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Song"))
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("now_playing_share_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = "Share Song",
                        tint = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Hero Album Artwork
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .aspectRatio(1f)
                    .scale(artScale)
                    .clip(RoundedCornerShape(30.dp))
                    .border(1.5.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(30.dp))
            ) {
                SongArtworkImage(
                    artworkKey = song.artworkKey,
                    contentDescription = song.title,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Live 16-Band Soundwave Visualizer
            Row(
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .height(26.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                playbackState.visualizerBars.forEach { frac ->
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .fillMaxHeight(frac.coerceIn(0.12f, 1f))
                            .clip(RoundedCornerShape(4.dp))
                            .background(Brush.verticalGradient(listOf(AmberGold, accent)))
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Title, Artist & Favorite
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = song.title,
                        style = MaterialTheme.typography.headlineLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${song.artist} • ${song.mood}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (effects.slowedChillMode || effects.eqPreset != EqPreset.NORMAL || effects.crossfadeSec > 0) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = buildList {
                                if (effects.crossfadeSec > 0) add("Crossfade ${effects.crossfadeSec}s")
                                if (effects.slowedChillMode) add("Slowed + Chill 0.85x")
                                if (effects.eqPreset != EqPreset.NORMAL) add("EQ: ${effects.eqPreset.label}")
                            }.joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium,
                            color = JadeTeal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(
                    onClick = { onToggleFavorite(song) },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("now_playing_fav_btn")
                ) {
                    Icon(
                        imageVector = if (song.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(R.string.action_favorite),
                        tint = if (song.isFavorite) DustyRose else Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Interactive Seek Slider
            Slider(
                value = displayPosMs.toFloat().coerceIn(0f, durationMs.toFloat()),
                onValueChange = {
                    isScrubbing = true
                    scrubMs = it
                },
                onValueChangeFinished = {
                    onSeekTo(scrubMs.toLong())
                    isScrubbing = false
                },
                valueRange = 0f..durationMs.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = AmberGold,
                    activeTrackColor = AmberGold,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("now_playing_seek_slider")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatDurationMs(displayPosMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = formatDurationMs(durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Main Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onToggleShuffle,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("now_playing_shuffle_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Shuffle,
                        contentDescription = stringResource(R.string.action_shuffle),
                        tint = if (playbackState.shuffleEnabled) AmberGold else Color.White.copy(alpha = 0.55f)
                    )
                }

                IconButton(
                    onClick = onPrevious,
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("now_playing_prev_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipPrevious,
                        contentDescription = stringResource(R.string.action_previous),
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }

                Surface(
                    onClick = onPlayPause,
                    shape = CircleShape,
                    color = AmberGold,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .size(72.dp)
                        .testTag("now_playing_play_pause_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(30.dp),
                                strokeWidth = 3.dp,
                                color = Color(0xFF251703)
                            )
                        } else {
                            Icon(
                                imageVector = if (playbackState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (playbackState.isPlaying) stringResource(R.string.action_pause) else stringResource(R.string.action_play),
                                tint = Color(0xFF251703),
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onNext,
                    modifier = Modifier
                        .size(56.dp)
                        .testTag("now_playing_next_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.SkipNext,
                        contentDescription = stringResource(R.string.action_next),
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }

                IconButton(
                    onClick = onCycleRepeat,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("now_playing_repeat_btn")
                ) {
                    Icon(
                        imageVector = if (playbackState.repeatMode == RepeatMode.ONE) {
                            Icons.Filled.RepeatOne
                        } else {
                            Icons.Filled.Repeat
                        },
                        contentDescription = stringResource(R.string.action_repeat),
                        tint = if (playbackState.repeatMode != RepeatMode.OFF) AmberGold else Color.White.copy(alpha = 0.55f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Modern Feature Dock: Live Lyrics, EQ/Speed, Sleep Timer, Up Next Queue
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModernActionPill(
                    icon = Icons.Filled.Lyrics,
                    label = "Lyrics",
                    active = false,
                    onClick = {
                        onRequestLyrics(song)
                        showLyricsSheet = true
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("now_playing_lyrics_btn")
                )
                ModernActionPill(
                    icon = Icons.Filled.Equalizer,
                    label = if (effects.slowedChillMode) "Slowed" else "EQ & FX",
                    active = effects.hasActiveSoundFx,
                    onClick = { showSoundFxSheet = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("now_playing_eq_btn")
                )
                ModernActionPill(
                    icon = Icons.Filled.Bedtime,
                    label = if (effects.hasActiveSleepTimer) {
                        if (effects.sleepEndOfSong) "1 Song"
                        else formatDurationSeconds(effects.sleepTimerRemainingSec)
                    } else "Sleep",
                    active = effects.hasActiveSleepTimer,
                    onClick = { showSleepTimerSheet = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("now_playing_sleep_btn")
                )
                ModernActionPill(
                    icon = Icons.Filled.QueueMusic,
                    label = "Queue",
                    active = false,
                    onClick = { showQueueSheet = true },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("now_playing_queue_btn")
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Utility Bar: Playlist Add, Dual BT Output, Private Folder Toggle
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onAddToPlaylist(song) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlaylistAdd,
                            contentDescription = stringResource(R.string.action_add_to_playlist),
                            tint = AmberGold
                        )
                    }

                    Surface(
                        onClick = {
                            onDismiss()
                            onOpenDualBluetooth()
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (btState.dualModeEnabled) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.testTag("now_playing_dual_bt_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.BluetoothAudio,
                                contentDescription = null,
                                tint = if (btState.dualModeEnabled) JadeTeal else AmberGold,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (btState.dualModeEnabled) "Dual BT Active" else "1 Song → 2 BT",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (btState.dualModeEnabled) JadeTeal else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    IconButton(
                        onClick = { onDownloadOffline(song) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("now_playing_offline_btn")
                    ) {
                        if (isDownloadingOffline) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = JadeTeal
                            )
                        } else {
                            Icon(
                                imageVector = if (isOfflineReady) Icons.Filled.OfflinePin else Icons.Outlined.DownloadForOffline,
                                contentDescription = if (isOfflineReady) "Saved Offline" else stringResource(R.string.action_save_offline),
                                tint = if (isOfflineReady) JadeTeal else Color.White
                            )
                        }
                    }

                    IconButton(
                        onClick = { onTogglePrivate(song) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (song.isPrivate) Icons.Filled.LockOpen else Icons.Filled.Lock,
                            contentDescription = if (song.isPrivate) stringResource(R.string.action_remove_from_private) else stringResource(R.string.action_move_to_private),
                            tint = DustyRose
                        )
                    }

                    IconButton(
                        onClick = { onDeleteSong(song) },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("now_playing_delete_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete_song),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showSoundFxSheet) {
        SoundEffectsBottomSheet(
            effects = effects,
            onSelectEqPreset = onSelectEqPreset,
            onBassBoostChange = onBassBoostChange,
            onToggleSlowedChill = onToggleSlowedChill,
            onSpeedChange = onSpeedChange,
            onCrossfadeSecChange = onCrossfadeSecChange,
            onReset = onResetSoundFx,
            onDismiss = { showSoundFxSheet = false }
        )
    }

    if (showSleepTimerSheet) {
        SleepTimerBottomSheet(
            effects = effects,
            onSelectMinutes = onSetSleepMinutes,
            onSelectEndOfSong = onSetSleepEndOfSong,
            onCancelTimer = onCancelSleepTimer,
            onDismiss = { showSleepTimerSheet = false }
        )
    }

    if (showLyricsSheet) {
        LiveLyricsBottomSheet(
            song = song,
            positionMs = playbackState.positionMs,
            lyrics = activeLyrics,
            isLoading = isLoadingLyrics,
            onSeekTo = onSeekTo,
            onDismiss = { showLyricsSheet = false }
        )
    }

    if (showQueueSheet) {
        UpNextQueueBottomSheet(
            playbackState = playbackState,
            onJumpToIndex = onJumpToQueueIndex,
            onDismiss = { showQueueSheet = false }
        )
    }
}

@Composable
private fun ModernActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (active) MaterialTheme.colorScheme.tertiaryContainer
        else MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
        modifier = modifier.height(56.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) JadeTeal else AmberGold,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) JadeTeal else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
