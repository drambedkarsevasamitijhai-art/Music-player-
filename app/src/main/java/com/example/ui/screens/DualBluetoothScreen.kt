package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SettingsBluetooth
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.BluetoothRoutingState
import com.example.audio.OutputAudioDevice
import com.example.audio.PlaybackState
import com.example.ui.theme.AmberGold
import com.example.ui.theme.DustyRose
import com.example.ui.theme.JadeTeal
import com.example.ui.theme.MidnightPlum
import kotlin.math.roundToInt

@Composable
fun DualBluetoothScreen(
    btState: BluetoothRoutingState,
    playbackState: PlaybackState,
    onRefreshDevices: () -> Unit,
    onToggleDualMode: (Boolean) -> Unit,
    onSelectDeviceA: (Int) -> Unit,
    onSelectDeviceB: (Int?) -> Unit,
    onVolumeAChange: (Float) -> Unit,
    onVolumeBChange: (Float) -> Unit,
    onSyncOffsetChange: (Int) -> Unit,
    onSplitStereoChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        onRefreshDevices()
    }

    LaunchedEffect(Unit) {
        onRefreshDevices()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF102429), MidnightPlum, MidnightPlum)
                )
            ),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 124.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.dual_bt_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.dual_bt_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = JadeTeal
                    )
                }
                Surface(
                    onClick = onRefreshDevices,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("bt_refresh_btn")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.dual_bt_scan_refresh),
                            tint = JadeTeal
                        )
                    }
                }
            }
        }

        // Visual 1 Song -> 2 Bluetooth Routing Diagram Card
        item {
            DualRoutingVisualCard(
                songTitle = playbackState.currentSong?.title ?: "Select a soft melody",
                isPlaying = playbackState.isPlaying,
                btState = btState
            )
        }

        // Runtime Bluetooth Permission Request (Android 12+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !btState.hasBluetoothPermission) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    ),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.dual_bt_permission_needed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = {
                                btPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                            },
                            modifier = Modifier.testTag("bt_grant_permission_btn")
                        ) {
                            Icon(Icons.Filled.Bluetooth, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.dual_bt_grant_permission))
                        }
                    }
                }
            }
        }

        // Master Dual Bluetooth Switch Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = if (btState.dualModeEnabled) JadeTeal.copy(alpha = 0.6f)
                        else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(20.dp)
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (btState.dualModeEnabled) MaterialTheme.colorScheme.tertiaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.BluetoothAudio,
                            contentDescription = null,
                            tint = if (btState.dualModeEnabled) JadeTeal else AmberGold
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.dual_bt_enable_label),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = when {
                                btState.isDualHardwareActive -> "Streaming live to 2 synchronized outputs"
                                btState.dualModeEnabled -> "Enabled • Pair & connect 2 Bluetooth headsets/speakers"
                                else -> "Tap to share one song on two Bluetooth devices"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (btState.isDualHardwareActive) JadeTeal else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = btState.dualModeEnabled,
                        onCheckedChange = onToggleDualMode,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF062622),
                            checkedTrackColor = JadeTeal
                        ),
                        modifier = Modifier.testTag("dual_bt_master_switch")
                    )
                }
            }
        }

        // Device A & Device B Selectors (Real Connected Audio Outputs)
        item {
            DeviceSelectorCard(
                title = stringResource(R.string.dual_bt_device_a),
                accentColor = AmberGold,
                devices = btState.connectedOutputs,
                selectedId = btState.deviceA?.id,
                disabledId = null,
                onSelect = onSelectDeviceA
            )
        }

        item {
            DeviceSelectorCard(
                title = stringResource(R.string.dual_bt_device_b),
                accentColor = JadeTeal,
                devices = btState.connectedOutputs,
                selectedId = btState.deviceB?.id,
                disabledId = btState.deviceA?.id,
                onSelect = { onSelectDeviceB(it) },
                emptyHint = "Connect a 2nd Bluetooth speaker or earbuds in Android Bluetooth Settings to pair Device B."
            )
        }

        // Independent Volume Balance, Sync Offset & L/R Ear Share Controls
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Dual Audio Mixer & Sync",
                        style = MaterialTheme.typography.titleLarge
                    )

                    // Device A Volume
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.VolumeUp,
                                    contentDescription = null,
                                    tint = AmberGold,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Device A: ${btState.deviceA?.name ?: "Primary"}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            Text(
                                text = "${(btState.deviceAVolume * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = AmberGold
                            )
                        }
                        Slider(
                            value = btState.deviceAVolume,
                            onValueChange = onVolumeAChange,
                            colors = SliderDefaults.colors(
                                thumbColor = AmberGold,
                                activeTrackColor = AmberGold
                            ),
                            modifier = Modifier.testTag("bt_vol_a_slider")
                        )
                    }

                    // Device B Volume
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.VolumeUp,
                                    contentDescription = null,
                                    tint = JadeTeal,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Device B: ${btState.deviceB?.name ?: "Secondary"}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            Text(
                                text = "${(btState.deviceBVolume * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = JadeTeal
                            )
                        }
                        Slider(
                            value = btState.deviceBVolume,
                            onValueChange = onVolumeBChange,
                            colors = SliderDefaults.colors(
                                thumbColor = JadeTeal,
                                activeTrackColor = JadeTeal
                            ),
                            modifier = Modifier.testTag("bt_vol_b_slider")
                        )
                    }

                    // Sync Delay Fine-Tune (-100ms to +100ms)
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.dual_bt_sync_offset),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = "${if (btState.syncOffsetMs > 0) "+" else ""}${btState.syncOffsetMs} ms",
                                style = MaterialTheme.typography.labelLarge,
                                color = DustyRose
                            )
                        }
                        Slider(
                            value = btState.syncOffsetMs.toFloat(),
                            onValueChange = { onSyncOffsetChange(it.roundToInt()) },
                            valueRange = -100f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = DustyRose,
                                activeTrackColor = DustyRose
                            ),
                            modifier = Modifier.testTag("bt_sync_offset_slider")
                        )
                    }

                    // Audio Share Mode
                    Text(
                        text = stringResource(R.string.dual_bt_split_mode),
                        style = MaterialTheme.typography.labelLarge
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(
                            selected = !btState.splitStereoMode,
                            onClick = { onSplitStereoChange(false) },
                            label = { Text(stringResource(R.string.dual_bt_mode_mirror)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = JadeTeal,
                                selectedLabelColor = Color(0xFF062622)
                            )
                        )
                        FilterChip(
                            selected = btState.splitStereoMode,
                            onClick = { onSplitStereoChange(true) },
                            label = { Text(stringResource(R.string.dual_bt_mode_split)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = AmberGold,
                                selectedLabelColor = Color(0xFF251703)
                            )
                        )
                    }
                }
            }
        }

        // Paired Bluetooth Devices & System Settings Shortcut
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Paired Bluetooth Audio Devices",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (btState.pairedBtDevices.isEmpty()) {
                        Text(
                            text = if (!btState.bluetoothEnabled) {
                                "Bluetooth is currently turned off. Open Bluetooth Settings to turn it on and pair two audio devices."
                            } else {
                                "No paired Bluetooth audio devices detected yet. Pair your earbuds or speakers in system Bluetooth settings."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        btState.pairedBtDevices.forEach { paired ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Headphones,
                                    contentDescription = null,
                                    tint = if (paired.isCurrentlyConnected) JadeTeal else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(paired.name, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = if (paired.isCurrentlyConnected) "Connected Audio" else "Paired • Tap Settings to Connect",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (paired.isCurrentlyConnected) JadeTeal else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("open_bt_settings_btn")
                        ) {
                            Icon(Icons.Filled.SettingsBluetooth, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.dual_bt_open_settings), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onRefreshDevices,
                            modifier = Modifier.testTag("bt_rescan_btn")
                        ) {
                            Text("Rescan")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DualRoutingVisualCard(
    songTitle: String,
    isPlaying: Boolean,
    btState: BluetoothRoutingState
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, JadeTeal.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            JadeTeal.copy(alpha = if (btState.dualModeEnabled) 0.18f else 0.06f),
                            Color.Transparent
                        )
                    )
                )
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Center Source Song Pill
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.MusicNote,
                        contentDescription = null,
                        tint = AmberGold,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isPlaying) "Playing: $songTitle" else "1 Song: $songTitle",
                        style = MaterialTheme.typography.titleSmall,
                        color = AmberGold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Branching Connection Arcs
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
            ) {
                val topCenter = Offset(size.width / 2f, 4f)
                val leftBottom = Offset(size.width * 0.24f, size.height - 4f)
                val rightBottom = Offset(size.width * 0.76f, size.height - 4f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)

                drawLine(
                    color = AmberGold,
                    start = topCenter,
                    end = leftBottom,
                    strokeWidth = 5f,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = if (btState.dualModeEnabled) JadeTeal else Color.Gray.copy(alpha = 0.4f),
                    start = topCenter,
                    end = rightBottom,
                    strokeWidth = 5f,
                    cap = StrokeCap.Round,
                    pathEffect = if (btState.isDualHardwareActive) null else dash
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                EndpointBadge(
                    label = "Bluetooth A",
                    name = btState.deviceA?.name ?: "Phone Speaker",
                    active = true,
                    accent = AmberGold,
                    modifier = Modifier.weight(1f)
                )
                EndpointBadge(
                    label = "Bluetooth B",
                    name = btState.deviceB?.name ?: "Connect 2nd BT",
                    active = btState.isDualHardwareActive,
                    accent = JadeTeal,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun EndpointBadge(
    label: String,
    name: String,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (active) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant
            )
            .border(
                width = 1.dp,
                color = if (active) accent.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = if (active) Icons.Filled.Headphones else Icons.Filled.Bluetooth,
            contentDescription = null,
            tint = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = name,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DeviceSelectorCard(
    title: String,
    accentColor: Color,
    devices: List<OutputAudioDevice>,
    selectedId: Int?,
    disabledId: Int?,
    onSelect: (Int) -> Unit,
    emptyHint: String? = null
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = accentColor
            )
            val eligible = devices.filter { it.id != disabledId }
            if (eligible.isEmpty()) {
                Text(
                    text = emptyHint ?: "No additional connected audio output available.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                eligible.forEach { dev ->
                    val isSelected = dev.id == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (isSelected) accentColor.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                            .border(
                                width = if (isSelected) 1.5.dp else 0.dp,
                                color = if (isSelected) accentColor else Color.Transparent,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelect(dev.id) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (dev.isBluetooth) Icons.Filled.BluetoothAudio else Icons.Filled.Speaker,
                            contentDescription = null,
                            tint = if (isSelected) accentColor else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = dev.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = dev.typeLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Selected",
                                tint = accentColor
                            )
                        }
                    }
                }
            }
        }
    }
}
