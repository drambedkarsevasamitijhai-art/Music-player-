package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.outlined.BluetoothAudio
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.SongEntity
import com.example.ui.MadhuramViewModel
import com.example.ui.components.AddToPlaylistBottomSheet
import com.example.ui.components.AppOpenLockScreen
import com.example.ui.components.CreatePlaylistDialog
import com.example.ui.components.DeleteSongConfirmDialog
import com.example.ui.components.FloatingMiniPlayer
import com.example.ui.components.OfflineManagerBottomSheet
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.DualBluetoothScreen
import com.example.ui.screens.NowPlayingOverlay
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.PrivateFolderScreen
import com.example.ui.theme.AmberGold
import com.example.ui.theme.MyApplicationTheme

private const val ROUTE_DISCOVER = "discover"
private const val ROUTE_PLAYLISTS = "playlists"
private const val ROUTE_DUAL_BT = "dual_bt"
private const val ROUTE_PRIVATE = "private"

private data class BottomNavTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val NAV_TABS = listOf(
    BottomNavTab(ROUTE_DISCOVER, R.string.nav_discover, Icons.Filled.MusicNote, Icons.Outlined.MusicNote),
    BottomNavTab(ROUTE_PLAYLISTS, R.string.nav_playlists, Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
    BottomNavTab(ROUTE_DUAL_BT, R.string.nav_bluetooth, Icons.Filled.BluetoothAudio, Icons.Outlined.BluetoothAudio),
    BottomNavTab(ROUTE_PRIVATE, R.string.nav_private, Icons.Filled.Lock, Icons.Outlined.Lock)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme(darkTheme = true) {
                MadhuramRootApp()
            }
        }
    }
}

@Composable
fun MadhuramRootApp(
    viewModel: MadhuramViewModel = viewModel()
) {
    val appUnlocked by viewModel.appUnlocked.collectAsStateWithLifecycle()
    val appPasswordError by viewModel.appPasswordError.collectAsStateWithLifecycle()

    if (!appUnlocked) {
        AppOpenLockScreen(
            hasError = appPasswordError,
            onVerifyPassword = viewModel::verifyAppOpenPassword,
            onClearError = viewModel::clearAppPasswordError
        )
        return
    }

    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DISCOVER

    val publicSongs by viewModel.publicSongs.collectAsStateWithLifecycle()
    val filteredPublicSongs by viewModel.filteredPublicSongs.collectAsStateWithLifecycle()
    val privateSongs by viewModel.privateSongs.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val btState by viewModel.bluetoothState.collectAsStateWithLifecycle()
    val offlineStatus by viewModel.offlineStatus.collectAsStateWithLifecycle()
    val prefs by viewModel.prefs.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedMood by viewModel.selectedMood.collectAsStateWithLifecycle()
    val isLoadingCatalog by viewModel.isLoadingCatalog.collectAsStateWithLifecycle()
    val isSearchingOnline by viewModel.isSearchingOnline.collectAsStateWithLifecycle()
    val vaultUnlocked by viewModel.vaultUnlocked.collectAsStateWithLifecycle()
    val pinError by viewModel.pinError.collectAsStateWithLifecycle()
    val snackbarMsg by viewModel.snackbarMessage.collectAsStateWithLifecycle()
    val activeLyrics by viewModel.activeLyrics.collectAsStateWithLifecycle()
    val isLoadingLyrics by viewModel.isLoadingLyrics.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var showOfflineManagerSheet by remember { mutableStateOf(false) }
    var songForPlaylistSheet by remember { mutableStateOf<SongEntity?>(null) }
    var songPendingDelete by remember { mutableStateOf<SongEntity?>(null) }
    var importIntoPrivate by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importLocalAudioBatch(uris, intoPrivateFolder = importIntoPrivate)
        }
    }

    fun requestNotifIfNeededAndPlay(song: SongEntity, queue: List<SongEntity>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        viewModel.playSong(song, queue)
    }

    LaunchedEffect(snackbarMsg) {
        if (snackbarMsg != null) {
            snackbarHostState.showSnackbar(snackbarMsg!!)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(currentRoute) {
        if (currentRoute != ROUTE_PRIVATE) {
            viewModel.onLeavingPrivateTab()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                Column {
                    if (playbackState.currentSong != null) {
                        FloatingMiniPlayer(
                            playbackState = playbackState,
                            btState = btState,
                            onOpenNowPlaying = { showNowPlaying = true },
                            onPlayPause = { viewModel.togglePlayPause() },
                            onNext = { viewModel.skipNext() }
                        )
                    }
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        NAV_TABS.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.startDestinationId) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = AmberGold,
                                    selectedTextColor = AmberGold,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = ROUTE_DISCOVER,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                composable(ROUTE_DISCOVER) {
                    DiscoverScreen(
                        allPublicSongs = publicSongs,
                        filteredSongs = filteredPublicSongs,
                        searchQuery = searchQuery,
                        selectedMood = selectedMood,
                        isLoadingCatalog = isLoadingCatalog,
                        isSearchingOnline = isSearchingOnline,
                        playbackState = playbackState,
                        btState = btState,
                        offlineStatus = offlineStatus,
                        prefs = prefs,
                        isSongOfflineReady = viewModel::isSongOfflineReady,
                        onSearchChange = viewModel::setSearchQuery,
                        onSearchOnline = viewModel::searchOnlineSongs,
                        onRefreshNewReleases = { viewModel.refreshNewReleases(silent = false) },
                        onMoodSelect = viewModel::setSelectedMood,
                        onPlaySong = { song, queue -> requestNotifIfNeededAndPlay(song, queue) },
                        onShufflePlayAll = {
                            val pool = if (prefs.offlineModeEnabled) {
                                publicSongs.filter { viewModel.isSongOfflineReady(it) }
                            } else {
                                publicSongs
                            }
                            if (pool.isNotEmpty()) {
                                val shuffled = pool.shuffled()
                                requestNotifIfNeededAndPlay(shuffled.first(), shuffled)
                            } else {
                                viewModel.postMessage("No offline songs ready yet — save songs offline or import MP3s")
                            }
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToPlaylist = { songForPlaylistSheet = it },
                        onMoveToPrivate = viewModel::moveToPrivateFolder,
                        onDownloadOffline = viewModel::downloadSongOffline,
                        onDeleteSong = { songPendingDelete = it },
                        onOpenOfflineManager = { showOfflineManagerSheet = true },
                        onImportAudioClick = {
                            importIntoPrivate = false
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        },
                        onOpenDualBluetoothTab = {
                            navController.navigate(ROUTE_DUAL_BT) {
                                popUpTo(navController.graph.startDestinationId) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }

                composable(ROUTE_PLAYLISTS) {
                    PlaylistsScreen(
                        playlists = playlists,
                        allPublicSongs = publicSongs,
                        playbackState = playbackState,
                        downloadingSongIds = offlineStatus.downloadingSongIds,
                        isSongOfflineReady = viewModel::isSongOfflineReady,
                        onCreatePlaylistClick = { showCreatePlaylistDialog = true },
                        onDeletePlaylist = viewModel::deletePlaylist,
                        onAddSongToPlaylist = viewModel::addSongToPlaylist,
                        onRemoveSongFromPlaylist = viewModel::removeSongFromPlaylist,
                        onPlaySong = { song, queue -> requestNotifIfNeededAndPlay(song, queue) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onMoveToPrivate = viewModel::moveToPrivateFolder,
                        onDownloadOffline = viewModel::downloadSongOffline,
                        onDeleteSong = { songPendingDelete = it }
                    )
                }

                composable(ROUTE_DUAL_BT) {
                    DualBluetoothScreen(
                        btState = btState,
                        playbackState = playbackState,
                        onRefreshDevices = viewModel::refreshBluetoothDevices,
                        onToggleDualMode = viewModel::setDualBtEnabled,
                        onSelectDeviceA = viewModel::selectBluetoothDeviceA,
                        onSelectDeviceB = viewModel::selectBluetoothDeviceB,
                        onVolumeAChange = viewModel::setDeviceAVolume,
                        onVolumeBChange = viewModel::setDeviceBVolume,
                        onSyncOffsetChange = viewModel::setSyncOffsetMs,
                        onSplitStereoChange = viewModel::setSplitStereoMode
                    )
                }

                composable(ROUTE_PRIVATE) {
                    PrivateFolderScreen(
                        isUnlocked = vaultUnlocked,
                        pinError = pinError,
                        prefs = prefs,
                        privateSongs = privateSongs,
                        publicSongs = publicSongs,
                        playbackState = playbackState,
                        downloadingSongIds = offlineStatus.downloadingSongIds,
                        isSongOfflineReady = viewModel::isSongOfflineReady,
                        onVerifyPin = viewModel::verifyVaultPin,
                        onClearPinError = viewModel::clearPinError,
                        onLockVault = viewModel::lockVault,
                        onChangePin = viewModel::changeVaultPin,
                        onToggleHideNotif = viewModel::setHidePrivateNotif,
                        onToggleAutoLock = viewModel::setAutoLockVault,
                        onPlaySong = { song, queue -> requestNotifIfNeededAndPlay(song, queue) },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToPlaylist = { songForPlaylistSheet = it },
                        onMoveToPrivate = viewModel::moveToPrivateFolder,
                        onRemoveFromPrivate = viewModel::removeFromPrivateFolder,
                        onDownloadOffline = viewModel::downloadSongOffline,
                        onDeleteSong = { songPendingDelete = it },
                        onImportPrivateAudio = {
                            importIntoPrivate = true
                            audioPickerLauncher.launch(arrayOf("audio/*"))
                        }
                    )
                }
            }
        }

        // Full-Screen Immersive Now Playing Sheet
        AnimatedVisibility(
            visible = showNowPlaying && playbackState.currentSong != null,
            enter = slideInVertically(initialOffsetY = { it }),
            exit = slideOutVertically(targetOffsetY = { it })
        ) {
            val activeSong = playbackState.currentSong
            NowPlayingOverlay(
                playbackState = playbackState,
                btState = btState,
                activeLyrics = activeLyrics,
                isLoadingLyrics = isLoadingLyrics,
                isOfflineReady = activeSong?.let { viewModel.isSongOfflineReady(it) } ?: false,
                isDownloadingOffline = activeSong?.id in offlineStatus.downloadingSongIds,
                onDismiss = { showNowPlaying = false },
                onPlayPause = viewModel::togglePlayPause,
                onNext = viewModel::skipNext,
                onPrevious = viewModel::skipPrevious,
                onSeekTo = viewModel::seekTo,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onToggleFavorite = viewModel::toggleFavorite,
                onAddToPlaylist = { songForPlaylistSheet = it },
                onTogglePrivate = { song ->
                    if (song.isPrivate) viewModel.removeFromPrivateFolder(song)
                    else viewModel.moveToPrivateFolder(song)
                },
                onDownloadOffline = viewModel::downloadSongOffline,
                onDeleteSong = { songPendingDelete = it },
                onOpenDualBluetooth = {
                    navController.navigate(ROUTE_DUAL_BT) {
                        popUpTo(navController.graph.startDestinationId) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                onJumpToQueueIndex = viewModel::playQueueIndex,
                onSelectEqPreset = viewModel::setEqPreset,
                onBassBoostChange = viewModel::setBassBoost,
                onToggleSlowedChill = viewModel::toggleSlowedChillMode,
                onSpeedChange = viewModel::setPlaybackSpeed,
                onCrossfadeSecChange = viewModel::setCrossfadeSec,
                onResetSoundFx = viewModel::resetSoundEffects,
                onSetSleepMinutes = viewModel::setSleepTimerMinutes,
                onSetSleepEndOfSong = viewModel::setSleepEndOfSong,
                onCancelSleepTimer = viewModel::cancelSleepTimer,
                onRequestLyrics = viewModel::loadLyricsForSong
            )
        }
    }

    if (showCreatePlaylistDialog) {
        CreatePlaylistDialog(
            onDismiss = { showCreatePlaylistDialog = false },
            onCreate = { name, mood, colorIndex ->
                viewModel.createPlaylist(name, mood, colorIndex)
            }
        )
    }

    songForPlaylistSheet?.let { targetSong ->
        AddToPlaylistBottomSheet(
            song = targetSong,
            playlists = playlists,
            onDismiss = { songForPlaylistSheet = null },
            onSelectPlaylist = { pl ->
                viewModel.addSongToPlaylist(pl.playlist.id, pl.playlist.name, targetSong)
            },
            onCreateNewPlaylistClick = { showCreatePlaylistDialog = true }
        )
    }

    songPendingDelete?.let { targetSong ->
        DeleteSongConfirmDialog(
            song = targetSong,
            onConfirmDelete = { viewModel.deleteSong(targetSong) },
            onDismiss = { songPendingDelete = null }
        )
    }

    if (showOfflineManagerSheet) {
        val allCombined = publicSongs + privateSongs
        val offlineReadyCount = allCombined.count { viewModel.isSongOfflineReady(it) }
        OfflineManagerBottomSheet(
            offlineCount = offlineReadyCount,
            totalSongCount = allCombined.size,
            offlineStatus = offlineStatus,
            prefs = prefs,
            onToggleOfflineMode = viewModel::setOfflineModeEnabled,
            onToggleAutoCache = viewModel::setAutoCacheOnPlay,
            onDownloadBatch = { count -> viewModel.startBatchOfflineDownload(publicSongs, count) },
            onCancelDownload = viewModel::cancelBatchOfflineDownload,
            onImportDeviceMp3s = {
                importIntoPrivate = false
                audioPickerLauncher.launch(arrayOf("audio/*"))
            },
            onClearOfflineCache = viewModel::clearOfflineCache,
            onLockAppNow = viewModel::lockApp,
            onChangeAppPassword = viewModel::changeAppOpenPassword,
            onDismiss = { showOfflineManagerSheet = false }
        )
    }
}
