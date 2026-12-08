package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.PlaybackState
import com.example.data.AudioAndVaultPrefs
import com.example.data.SongEntity
import com.example.ui.components.SongRowItem
import com.example.ui.components.artworkResForKey
import com.example.ui.components.formatDurationSeconds
import com.example.ui.theme.AmberGold
import com.example.ui.theme.DustyRose
import com.example.ui.theme.MidnightPlum

@Composable
fun PrivateFolderScreen(
    isUnlocked: Boolean,
    pinError: Boolean,
    prefs: AudioAndVaultPrefs,
    privateSongs: List<SongEntity>,
    publicSongs: List<SongEntity>,
    playbackState: PlaybackState,
    downloadingSongIds: Set<String>,
    isSongOfflineReady: (SongEntity) -> Boolean,
    onVerifyPin: (String) -> Boolean,
    onClearPinError: () -> Unit,
    onLockVault: () -> Unit,
    onChangePin: (String) -> Unit,
    onToggleHideNotif: (Boolean) -> Unit,
    onToggleAutoLock: (Boolean) -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    onMoveToPrivate: (SongEntity) -> Unit,
    onRemoveFromPrivate: (SongEntity) -> Unit,
    onDownloadOffline: (SongEntity) -> Unit,
    onDeleteSong: (SongEntity) -> Unit,
    onImportPrivateAudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!isUnlocked) {
        PrivateVaultPinGate(
            pinError = pinError,
            onVerifyPin = onVerifyPin,
            onClearError = onClearPinError,
            modifier = modifier
        )
    } else {
        PrivateVaultUnlockedContent(
            prefs = prefs,
            privateSongs = privateSongs,
            publicSongs = publicSongs,
            playbackState = playbackState,
            downloadingSongIds = downloadingSongIds,
            isSongOfflineReady = isSongOfflineReady,
            onLockVault = onLockVault,
            onChangePin = onChangePin,
            onToggleHideNotif = onToggleHideNotif,
            onToggleAutoLock = onToggleAutoLock,
            onPlaySong = onPlaySong,
            onToggleFavorite = onToggleFavorite,
            onAddToPlaylist = onAddToPlaylist,
            onMoveToPrivate = onMoveToPrivate,
            onRemoveFromPrivate = onRemoveFromPrivate,
            onDownloadOffline = onDownloadOffline,
            onDeleteSong = onDeleteSong,
            onImportPrivateAudio = onImportPrivateAudio,
            modifier = modifier
        )
    }
}

@Composable
private fun PrivateVaultPinGate(
    pinError: Boolean,
    onVerifyPin: (String) -> Boolean,
    onClearError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var entered by remember { mutableStateOf("") }

    fun appendDigit(digit: String) {
        if (pinError) onClearError()
        if (entered.length < 5) {
            val next = entered + digit
            entered = next
            if (next.length == 5) {
                val ok = onVerifyPin(next)
                if (!ok) {
                    entered = ""
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF251328), MidnightPlum)
                )
            )
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .border(1.5.dp, DustyRose.copy(alpha = 0.65f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = "Locked Private Folder",
                tint = DustyRose,
                modifier = Modifier.size(32.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.private_folder_title),
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.private_locked_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(10.dp))

        // Helpful Demo Password badge (12345)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        ) {
            Text(
                text = stringResource(R.string.private_demo_hint),
                style = MaterialTheme.typography.labelLarge,
                color = AmberGold,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        // 5-Digit PIN Dots
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.testTag("pin_dots_row")
        ) {
            repeat(5) { idx ->
                val filled = idx < entered.length
                val dotColor by animateColorAsState(
                    targetValue = when {
                        pinError -> MaterialTheme.colorScheme.error
                        filled -> AmberGold
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    label = "pin_dot"
                )
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                        .border(
                            width = 1.5.dp,
                            color = if (filled) AmberGold else MaterialTheme.colorScheme.outline,
                            shape = CircleShape
                        )
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = if (pinError) stringResource(R.string.private_wrong_pin) else " ",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Numeric Keypad
        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("C", "0", "DEL")
        )
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    row.forEach { key ->
                        Surface(
                            onClick = {
                                when (key) {
                                    "C" -> {
                                        entered = ""
                                        onClearError()
                                    }
                                    "DEL" -> {
                                        if (entered.isNotEmpty()) entered = entered.dropLast(1)
                                    }
                                    else -> appendDigit(key)
                                }
                            },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .size(66.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                .testTag("pin_key_$key")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                when (key) {
                                    "DEL" -> Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                                        contentDescription = "Delete digit",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                    "C" -> Text(
                                        text = "CLR",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = DustyRose
                                    )
                                    else -> Text(
                                        text = key,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PrivateVaultUnlockedContent(
    prefs: AudioAndVaultPrefs,
    privateSongs: List<SongEntity>,
    publicSongs: List<SongEntity>,
    playbackState: PlaybackState,
    downloadingSongIds: Set<String>,
    isSongOfflineReady: (SongEntity) -> Boolean,
    onLockVault: () -> Unit,
    onChangePin: (String) -> Unit,
    onToggleHideNotif: (Boolean) -> Unit,
    onToggleAutoLock: (Boolean) -> Unit,
    onPlaySong: (SongEntity, List<SongEntity>) -> Unit,
    onToggleFavorite: (SongEntity) -> Unit,
    onAddToPlaylist: (SongEntity) -> Unit,
    onMoveToPrivate: (SongEntity) -> Unit,
    onRemoveFromPrivate: (SongEntity) -> Unit,
    onDownloadOffline: (SongEntity) -> Unit,
    onDeleteSong: (SongEntity) -> Unit,
    onImportPrivateAudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showChangePinDialog by remember { mutableStateOf(false) }
    var showHidePickerSheet by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF251328), MidnightPlum))
            ),
        contentPadding = PaddingValues(bottom = 124.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.LockOpen,
                                contentDescription = null,
                                tint = DustyRose,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.private_folder_title),
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        Text(
                            text = "${privateSongs.size} hidden songs safely locked",
                            style = MaterialTheme.typography.bodyMedium,
                            color = DustyRose
                        )
                    }
                    FilledTonalButton(
                        onClick = onLockVault,
                        modifier = Modifier.testTag("lock_vault_now_btn")
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.private_lock_now))
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Vault Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { showHidePickerSheet = true },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vault_hide_songs_btn")
                    ) {
                        Icon(Icons.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.private_add_from_library), maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onImportPrivateAudio,
                        modifier = Modifier.testTag("vault_import_audio_btn")
                    ) {
                        Icon(Icons.Filled.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    FilledTonalButton(
                        onClick = { showChangePinDialog = true },
                        modifier = Modifier.testTag("vault_change_pin_btn")
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = stringResource(R.string.private_change_pin), modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Privacy Preferences Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VisibilityOff,
                                contentDescription = null,
                                tint = AmberGold,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.private_hide_notif),
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Shows \"Private Melody\" during background play",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = prefs.hidePrivateNotifTitle,
                                onCheckedChange = onToggleHideNotif
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                tint = DustyRose,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-lock when leaving tab",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Require PIN every time you open Private tab",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = prefs.autoLockVault,
                                onCheckedChange = onToggleAutoLock
                            )
                        }
                    }
                }
            }
        }

        if (privateSongs.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.private_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            items(privateSongs, key = { it.id }) { song ->
                SongRowItem(
                    song = song,
                    isCurrentSong = playbackState.currentSong?.id == song.id,
                    isPlaying = playbackState.isPlaying,
                    isOfflineReady = isSongOfflineReady(song),
                    isDownloadingOffline = song.id in downloadingSongIds,
                    onPlayClick = { onPlaySong(song, privateSongs) },
                    onFavoriteClick = { onToggleFavorite(song) },
                    onAddToPlaylistClick = { onAddToPlaylist(song) },
                    onTogglePrivateClick = { onRemoveFromPrivate(song) },
                    onDownloadOfflineClick = { onDownloadOffline(song) },
                    onDeleteSongClick = { onDeleteSong(song) },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)
                )
            }
        }
    }

    if (showChangePinDialog) {
        var newPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChangePinDialog = false },
            title = { Text(stringResource(R.string.private_change_pin)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter a new 5-digit numeric PIN for your Private Folder.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { if (it.length <= 5 && it.all(Char::isDigit)) newPin = it },
                        label = { Text("New 5-digit PIN") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onChangePin(newPin)
                        showChangePinDialog = false
                    },
                    enabled = newPin.length == 5
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showChangePinDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showHidePickerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showHidePickerSheet = false },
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
                    text = "Move Songs into Private Folder",
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Selected songs will be hidden from the main Discover library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(publicSongs, key = { it.id }) { song ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable {
                                    onMoveToPrivate(song)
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
                                imageVector = Icons.Filled.Lock,
                                contentDescription = "Move to Private",
                                tint = DustyRose
                            )
                        }
                    }
                }
            }
        }
    }
}
