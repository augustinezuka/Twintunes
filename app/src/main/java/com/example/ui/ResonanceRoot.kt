package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.LibraryTab
import com.example.ui.components.AddSongsToPlaylistSheet
import com.example.ui.components.AddToPlaylistSheet
import com.example.ui.components.AudioOutputSheet
import com.example.ui.components.DeletePlaylistDialog
import com.example.ui.components.DeleteTracksDialog
import com.example.ui.components.DevDiagnosticsSheet
import com.example.ui.components.MiniPlayerBar
import com.example.ui.components.PlaylistNameDialog
import com.example.ui.components.ResonanceBottomNavBar
import com.example.ui.components.ResonanceNavRail
import com.example.ui.components.TrackInfoDialog
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.NowPlayingScreen
import com.example.ui.screens.PlaylistsScreen
import com.example.ui.screens.QueueScreen

@Composable
fun ResonanceRoot(viewModel: MusicViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playbackState by viewModel.playbackState.collectAsStateWithLifecycle()
    val outputState by viewModel.outputState.collectAsStateWithLifecycle()
    val wifiShareState by viewModel.wifiShareState.collectAsStateWithLifecycle()
    val diagnosticsState by viewModel.diagnosticsState.collectAsStateWithLifecycle()
    val showDevOptions by viewModel.showDevOptions.collectAsStateWithLifecycle()
    val pendingDeleteIntent by viewModel.pendingDeleteIntent.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ -> }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onPermissionStatusChanged(granted)
        if (granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasNotif) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        viewModel.onBluetoothPermissionChanged()
    }

    val importFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importAudioFiles(uris)
        }
    }

    val deleteRequestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        viewModel.onPendingDeleteResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(pendingDeleteIntent) {
        val request = pendingDeleteIntent ?: return@LaunchedEffect
        runCatching {
            val intentSenderRequest = IntentSenderRequest.Builder(request.pendingIntent.intentSender).build()
            deleteRequestLauncher.launch(intentSenderRequest)
        }.onFailure {
            viewModel.onPendingDeleteResult(false)
        }
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(context, audioPermission) ==
            PackageManager.PERMISSION_GRANTED
        viewModel.onPermissionStatusChanged(granted)
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!useRail) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MiniPlayerBar(
                                playbackState = playbackState,
                                outputState = outputState,
                                syncedSpeakerCount = if (wifiShareState.isRunning) wifiShareState.listenerCount else 0,
                                onOpenNowPlaying = viewModel::openNowPlaying,
                                onOpenOutputSheet = viewModel::openOutputSheet,
                                onTogglePlayPause = viewModel::togglePlayPause,
                                onSkipNext = viewModel::skipNext,
                            )
                            ResonanceBottomNavBar(
                                selectedTab = uiState.selectedTab,
                                queueCount = playbackState.queue.size,
                                onSelectTab = viewModel::selectTab,
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    if (useRail) {
                        ResonanceNavRail(
                            selectedTab = uiState.selectedTab,
                            queueCount = playbackState.queue.size,
                            onSelectTab = viewModel::selectTab,
                        )
                    }

                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 840.dp),
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                AnimatedContent(
                                    targetState = uiState.selectedTab,
                                    transitionSpec = {
                                        val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                                        (fadeIn(tween(240)) + slideInHorizontally(
                                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                                        ) { it / 8 * dir }) togetherWith
                                            (fadeOut(tween(170)) + slideOutHorizontally { -it / 10 * dir })
                                    },
                                    label = "tabTransition",
                                ) { tab ->
                                    when (tab) {
                                    LibraryTab.LIBRARY -> LibraryScreen(
                                        uiState = uiState,
                                        playbackState = playbackState,
                                        outputState = outputState,
                                        onRequestAudioPermission = {
                                            audioPermissionLauncher.launch(audioPermission)
                                        },
                                        onImportFiles = {
                                            importFilesLauncher.launch(arrayOf("audio/*"))
                                        },
                                        onRefreshLibrary = viewModel::scanDeviceLibrary,
                                        onSearchChange = viewModel::updateSearchQuery,
                                        onSortChange = viewModel::setSortOption,
                                        onFilterChange = viewModel::setLibraryFilter,
                                        onOpenOutputSheet = viewModel::openOutputSheet,
                                        onPlayTrack = viewModel::playFromList,
                                        onShuffleAll = viewModel::shuffleAndPlay,
                                        onPlayNext = viewModel::playNext,
                                        onAddToQueue = viewModel::addToQueue,
                                        onAddToPlaylist = viewModel::openPlaylistPickerForTrack,
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onShareTrack = viewModel::shareAudioTrack,
                                        onShowTrackDetails = viewModel::showTrackDetails,
                                        onDeleteTrack = viewModel::requestDeleteTrack,
                                        onStartSelection = viewModel::startSelection,
                                        onToggleSelection = viewModel::toggleTrackSelection,
                                        onSelectAllVisible = viewModel::selectAllVisibleTracks,
                                        onClearSelection = viewModel::clearSelection,
                                        onPlaySelected = viewModel::playSelectedTracks,
                                        onShuffleSelected = viewModel::shuffleSelectedTracks,
                                        onQueueSelected = viewModel::queueSelectedTracks,
                                        onPlaylistSelected = viewModel::openPlaylistPickerForSelected,
                                        onDeleteSelected = viewModel::requestDeleteSelected,
                                        onOpenDevOptions = viewModel::openDevOptions,
                                    )

                                    LibraryTab.PLAYLISTS -> PlaylistsScreen(
                                        uiState = uiState,
                                        playbackState = playbackState,
                                        onCreatePlaylist = { viewModel.openCreatePlaylistDialog() },
                                        onOpenPlaylist = viewModel::openPlaylist,
                                        onOpenRecentlyPlayed = viewModel::openRecentlyPlayed,
                                        onOpenFavorites = viewModel::openFavorites,
                                        onBackFromDetail = viewModel::closePlaylistDetail,
                                        onRenamePlaylist = viewModel::requestRenamePlaylist,
                                        onDeletePlaylist = viewModel::requestDeletePlaylist,
                                        onAddSongsToPlaylist = viewModel::openAddSongsToPlaylist,
                                        onRemoveTrackFromPlaylist = viewModel::removeTrackFromPlaylist,
                                        onPlayTracks = viewModel::playFromList,
                                        onShuffleTracks = viewModel::shuffleAndPlay,
                                        onPlayNext = viewModel::playNext,
                                        onAddToQueue = viewModel::addToQueue,
                                        onAddToPlaylist = viewModel::openPlaylistPickerForTrack,
                                        onToggleFavorite = viewModel::toggleFavorite,
                                        onShareTrack = viewModel::shareAudioTrack,
                                        onShowTrackDetails = viewModel::showTrackDetails,
                                        onDeleteTrack = viewModel::requestDeleteTrack,
                                    )

                                    LibraryTab.QUEUE -> QueueScreen(
                                        playbackState = playbackState,
                                        onPlayQueueIndex = viewModel::playQueueIndex,
                                        onRemoveFromQueue = viewModel::removeFromQueue,
                                        onMoveQueueItem = viewModel::moveQueueItem,
                                        onClearUpcoming = viewModel::clearUpcoming,
                                        onSaveQueueAsPlaylist = {
                                            viewModel.openCreatePlaylistDialog(fromQueue = true)
                                        },
                                    )
                                    }
                                }
                            }

                            if (useRail) {
                                MiniPlayerBar(
                                    playbackState = playbackState,
                                    outputState = outputState,
                                    syncedSpeakerCount = if (wifiShareState.isRunning) wifiShareState.listenerCount else 0,
                                    onOpenNowPlaying = viewModel::openNowPlaying,
                                    onOpenOutputSheet = viewModel::openOutputSheet,
                                    onTogglePlayPause = viewModel::togglePlayPause,
                                    onSkipNext = viewModel::skipNext,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Full-screen Now Playing overlay
        AnimatedVisibility(
            visible = uiState.showNowPlaying && playbackState.currentTrack != null,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
            ) { it } + fadeIn(tween(220)),
            exit = slideOutVertically(
                animationSpec = tween(240),
            ) { it } + fadeOut(tween(180)),
        ) {
            val isFav = playbackState.currentTrack?.id in uiState.favoriteTrackIds
            NowPlayingScreen(
                playbackState = playbackState,
                outputState = outputState,
                isFavorite = isFav,
                syncedSpeakerCount = if (wifiShareState.isRunning) wifiShareState.listenerCount else 0,
                onClose = viewModel::closeNowPlaying,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onSkipPrevious = viewModel::skipPrevious,
                onSeekTo = viewModel::seekTo,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onToggleFavorite = viewModel::toggleFavorite,
                onSelectSpeed = viewModel::setPlaybackSpeed,
                onSelectSleepMinutes = viewModel::setSleepTimerMinutes,
                onSelectSleepEndOfTrack = viewModel::setSleepAtEndOfTrack,
                onOpenOutputSheet = viewModel::openOutputSheet,
                onOpenQueue = { viewModel.selectTab(LibraryTab.QUEUE) },
                onAddToPlaylist = viewModel::openPlaylistPickerForTrack,
                onShareTrack = viewModel::shareAudioTrack,
            )
        }

        // Audio output & sharing sheet
        if (uiState.showOutputSheet) {
            AudioOutputSheet(
                outputState = outputState,
                wifiShareState = wifiShareState,
                onSelectDevice = viewModel::selectOutputDevice,
                onRequestBluetoothPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                },
                onOpenSystemOutputSwitcher = viewModel::openSystemOutputSwitcher,
                onOpenAudioSharingSettings = viewModel::openAudioSharingSettings,
                onOpenBluetoothSettings = viewModel::openBluetoothSettings,
                onToggleWifiSharing = viewModel::toggleWifiSharing,
                onCopyShareUrl = viewModel::copyShareUrl,
                onShareWifiUrl = viewModel::shareWifiUrl,
                onDismiss = viewModel::closeOutputSheet,
            )
        }

        // Playlist modals (now supports single or multi-select batch!)
        if (uiState.tracksForPlaylistPicker.isNotEmpty() && !uiState.showCreatePlaylistDialog) {
            AddToPlaylistSheet(
                playlists = uiState.playlists,
                onSelectPlaylist = { playlist ->
                    viewModel.addTracksToPlaylist(playlist, uiState.tracksForPlaylistPicker)
                },
                onCreateNew = { viewModel.openCreatePlaylistDialog() },
                onDismiss = viewModel::dismissPlaylistPicker,
            )
        }

        if (uiState.showCreatePlaylistDialog) {
            PlaylistNameDialog(
                title = stringResource(R.string.playlists_new),
                confirmLabel = stringResource(R.string.action_create),
                onConfirm = viewModel::createPlaylist,
                onDismiss = viewModel::dismissCreatePlaylistDialog,
            )
        }

        uiState.playlistToRename?.let { playlist ->
            PlaylistNameDialog(
                title = stringResource(R.string.playlists_rename_title),
                confirmLabel = stringResource(R.string.action_save),
                initialValue = playlist.name,
                onConfirm = { newName -> viewModel.renamePlaylist(playlist.id, newName) },
                onDismiss = viewModel::dismissRenamePlaylist,
            )
        }

        uiState.playlistToDelete?.let { playlist ->
            DeletePlaylistDialog(
                playlistName = playlist.name,
                onConfirm = { viewModel.confirmDeletePlaylist(playlist.id) },
                onDismiss = viewModel::dismissDeletePlaylist,
            )
        }

        if (uiState.tracksToDelete.isNotEmpty()) {
            DeleteTracksDialog(
                tracks = uiState.tracksToDelete,
                onConfirm = viewModel::confirmDeleteTracks,
                onDismiss = viewModel::dismissDeleteTracks,
            )
        }

        uiState.trackDetails?.let { details ->
            TrackInfoDialog(
                details = details,
                onDismiss = viewModel::dismissTrackDetails,
            )
        }

        val currentPlaylist = uiState.selectedPlaylist
        if (uiState.showAddSongsToPlaylist && currentPlaylist != null) {
            AddSongsToPlaylistSheet(
                allTracks = uiState.allTracks,
                existingTrackIds = currentPlaylist.tracks.map { it.id }.toSet(),
                onConfirm = viewModel::addSongsToCurrentPlaylist,
                onDismiss = viewModel::dismissAddSongsToPlaylist,
            )
        }

        if (showDevOptions) {
            DevDiagnosticsSheet(
                diagnostics = diagnosticsState,
                outputState = outputState,
                onPlayTestViaPlayer = viewModel::playDevTestAudio,
                onToggleDirectTone = viewModel::toggleDevDirectTone,
                onStopPlayer = viewModel::stopDevPlayer,
                onRefresh = viewModel::refreshDevDiagnostics,
                onCopyReport = viewModel::copyDevReport,
                onClearLogs = viewModel::clearDevLogs,
                onDismiss = viewModel::closeDevOptions,
            )
        }
    }
}
