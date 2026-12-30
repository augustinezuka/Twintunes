package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioOutputState
import com.example.data.model.AudioTrack
import com.example.data.model.LibraryFilter
import com.example.data.model.SortOption
import com.example.playback.PlaybackUiState
import com.example.ui.LibraryUiState
import com.example.ui.components.TrackRow
import com.example.ui.components.outputIconFor

@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    playbackState: PlaybackUiState,
    outputState: AudioOutputState,
    onRequestAudioPermission: () -> Unit,
    onImportFiles: () -> Unit,
    onRefreshLibrary: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSortChange: (SortOption) -> Unit,
    onFilterChange: (LibraryFilter) -> Unit,
    onOpenOutputSheet: () -> Unit,
    onPlayTrack: (List<AudioTrack>, Int) -> Unit,
    onShuffleAll: (List<AudioTrack>) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onShareTrack: (AudioTrack) -> Unit,
    onShowTrackDetails: (AudioTrack) -> Unit,
    onDeleteTrack: (AudioTrack) -> Unit,
    onStartSelection: (String?) -> Unit,
    onToggleSelection: (String) -> Unit,
    onSelectAllVisible: () -> Unit,
    onClearSelection: () -> Unit,
    onPlaySelected: () -> Unit,
    onShuffleSelected: () -> Unit,
    onQueueSelected: () -> Unit,
    onPlaylistSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
    onOpenDevOptions: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    var devTapCount by remember { mutableIntStateOf(0) }
    var lastDevTapMs by remember { mutableLongStateOf(0L) }
    val titleInteractionSource = remember { MutableInteractionSource() }

    if (uiState.selectionMode) {
        BackHandler(onBack = onClearSelection)
    }

    Column(modifier = modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = uiState.selectionMode,
            transitionSpec = {
                (fadeIn(tween(200)) + slideInVertically { -it / 4 }) togetherWith
                    (fadeOut(tween(140)) + slideOutVertically { -it / 4 })
            },
            label = "headerToggle",
        ) { inSelection ->
            if (inSelection) {
                SelectionHeader(
                selectedCount = uiState.selectedTrackIds.size,
                allSelected = uiState.filteredTracks.isNotEmpty() &&
                    uiState.selectedTrackIds.size >= uiState.filteredTracks.size,
                onClose = onClearSelection,
                onToggleSelectAll = {
                    if (uiState.selectedTrackIds.size >= uiState.filteredTracks.size &&
                        uiState.filteredTracks.isNotEmpty()
                    ) {
                        onStartSelection(null)
                    } else {
                        onSelectAllVisible()
                    }
                },
                onPlaySelected = onPlaySelected,
                onShuffleSelected = onShuffleSelected,
                onQueueSelected = onQueueSelected,
                onPlaylistSelected = onPlaylistSelected,
                onDeleteSelected = onDeleteSelected,
            )
        } else {
            // Standard header with brand title & live audio output route pill
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.clickable(
                            interactionSource = titleInteractionSource,
                            indication = null,
                        ) {
                            val now = System.currentTimeMillis()
                            devTapCount = if (now - lastDevTapMs > 2_000L) 1 else devTapCount + 1
                            lastDevTapMs = now
                            if (devTapCount >= 7) {
                                devTapCount = 0
                                onOpenDevOptions()
                            }
                        },
                    )
                    if (uiState.allTracks.isNotEmpty()) {
                        Text(
                            text = if (uiState.allTracks.size == 1) {
                                stringResource(R.string.track_count_singular)
                            } else {
                                stringResource(R.string.track_count_plural, uiState.allTracks.size)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (outputState.connectedBluetoothOutputCount > 0) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .widthIn(max = 180.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenOutputSheet)
                        .testTag("header_output_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = outputIconFor(outputState),
                            contentDescription = stringResource(R.string.action_output),
                            tint = if (outputState.connectedBluetoothOutputCount > 0) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = outputState.activeSummaryLabel.ifBlank {
                                stringResource(R.string.output_phone_speaker)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (outputState.connectedBluetoothOutputCount > 0) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        }

        val showEmptyPermissionState = !uiState.hasAudioPermission && uiState.allTracks.isEmpty()
        if (showEmptyPermissionState) {
            EmptyLibraryHero(
                title = stringResource(R.string.empty_library_title),
                subtitle = stringResource(R.string.empty_library_subtitle),
                primaryActionLabel = stringResource(R.string.action_scan_phone),
                onPrimaryAction = onRequestAudioPermission,
                secondaryActionLabel = stringResource(R.string.action_import_files),
                onSecondaryAction = onImportFiles,
                modifier = Modifier.weight(1f),
            )
            return@Column
        }

        if (!uiState.selectionMode) {
            // Search input
            OutlinedTextField(
                value = uiState.searchQuery,
                onValueChange = onSearchChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.action_search),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingIcon = {
                    if (uiState.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(
                                imageVector = Icons.Rounded.Clear,
                                contentDescription = stringResource(R.string.action_clear_search),
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .testTag("library_search_input"),
            )

            // Quick filter chips (only shown when library has songs)
            if (uiState.allTracks.isNotEmpty() && (uiState.favoriteTracks.isNotEmpty() || uiState.hasImportedTracks)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = uiState.libraryFilter == LibraryFilter.ALL,
                        onClick = { onFilterChange(LibraryFilter.ALL) },
                        label = { Text(stringResource(R.string.filter_all)) },
                    )
                    if (uiState.favoriteTracks.isNotEmpty()) {
                        FilterChip(
                            selected = uiState.libraryFilter == LibraryFilter.FAVORITES,
                            onClick = { onFilterChange(LibraryFilter.FAVORITES) },
                            label = { Text(stringResource(R.string.filter_favorites)) },
                        )
                    }
                    if (uiState.hasImportedTracks) {
                        FilterChip(
                            selected = uiState.libraryFilter == LibraryFilter.IMPORTED,
                            onClick = { onFilterChange(LibraryFilter.IMPORTED) },
                            label = { Text(stringResource(R.string.filter_imported)) },
                        )
                    }
                }
            }

            // Action strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (uiState.filteredTracks.isNotEmpty()) {
                    Button(
                        onClick = { onShuffleAll(uiState.filteredTracks) },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp),
                        modifier = Modifier.testTag("library_shuffle_all"),
                    ) {
                        Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_shuffle_all))
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { onPlayTrack(uiState.filteredTracks, 0) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                        modifier = Modifier.testTag("library_play_all"),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.action_play_all))
                    }
                }

                Spacer(Modifier.weight(1f))

                if (uiState.filteredTracks.isNotEmpty()) {
                    IconButton(
                        onClick = { onStartSelection(null) },
                        modifier = Modifier.testTag("library_select_mode"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Checklist,
                            contentDescription = stringResource(R.string.action_select),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                IconButton(
                    onClick = onImportFiles,
                    modifier = Modifier.testTag("library_import_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.action_import_files),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                if (uiState.hasAudioPermission) {
                    IconButton(
                        onClick = onRefreshLibrary,
                        modifier = Modifier.testTag("library_refresh_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.action_refresh_library),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Box {
                    IconButton(
                        onClick = { sortMenuOpen = true },
                        modifier = Modifier.testTag("library_sort_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Sort,
                            contentDescription = stringResource(R.string.action_sort),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = sortMenuOpen,
                        onDismissRequest = { sortMenuOpen = false },
                    ) {
                        listOf(
                            SortOption.TITLE to R.string.sort_title,
                            SortOption.ARTIST to R.string.sort_artist,
                            SortOption.ALBUM to R.string.sort_album,
                            SortOption.RECENT to R.string.sort_recent,
                            SortOption.DURATION to R.string.sort_duration,
                        ).forEach { (option, labelRes) ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(labelRes),
                                        color = if (uiState.sortOption == option) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                },
                                onClick = {
                                    sortMenuOpen = false
                                    onSortChange(option)
                                },
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = uiState.isScanning) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
            }
        }

        when {
            uiState.allTracks.isEmpty() && !uiState.isScanning -> {
                EmptyLibraryHero(
                    title = stringResource(R.string.empty_no_tracks_title),
                    subtitle = stringResource(R.string.empty_no_tracks_subtitle),
                    primaryActionLabel = stringResource(R.string.action_import_files),
                    onPrimaryAction = onImportFiles,
                    secondaryActionLabel = if (!uiState.hasAudioPermission) {
                        stringResource(R.string.action_scan_phone)
                    } else {
                        stringResource(R.string.action_refresh_library)
                    },
                    onSecondaryAction = if (!uiState.hasAudioPermission) {
                        onRequestAudioPermission
                    } else {
                        onRefreshLibrary
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            uiState.filteredTracks.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(stringResource(R.string.empty_search_title), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.empty_search_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        TextButton(
                            onClick = {
                                onSearchChange("")
                                onFilterChange(LibraryFilter.ALL)
                            },
                        ) {
                            Text(stringResource(R.string.action_clear_search))
                        }
                    }
                }
            }

            else -> {
                val activeId = playbackState.currentTrack?.id
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                ) {
                    itemsIndexed(
                        items = uiState.filteredTracks,
                        key = { _, track -> track.id },
                    ) { index, track ->
                        val isCurrent = track.id == activeId
                        TrackRow(
                            track = track,
                            isCurrent = isCurrent,
                            isPlaying = isCurrent && playbackState.isPlaying,
                            isBuffering = isCurrent && playbackState.isBuffering,
                            isFavorite = track.id in uiState.favoriteTrackIds,
                            selectionMode = uiState.selectionMode,
                            isSelected = track.id in uiState.selectedTrackIds,
                            onClick = {
                                if (uiState.selectionMode) {
                                    onToggleSelection(track.id)
                                } else {
                                    onPlayTrack(uiState.filteredTracks, index)
                                }
                            },
                            onLongClick = {
                                if (!uiState.selectionMode) {
                                    onStartSelection(track.id)
                                } else {
                                    onToggleSelection(track.id)
                                }
                            },
                            onPlayNext = { onPlayNext(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onAddToPlaylist = { onAddToPlaylist(track) },
                            onToggleFavorite = { onToggleFavorite(track) },
                            onShareTrack = { onShareTrack(track) },
                            onShowDetails = { onShowTrackDetails(track) },
                            onDeleteTrack = { onDeleteTrack(track) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionHeader(
    selectedCount: Int,
    allSelected: Boolean,
    onClose: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onPlaySelected: () -> Unit,
    onShuffleSelected: () -> Unit,
    onQueueSelected: () -> Unit,
    onPlaylistSelected: () -> Unit,
    onDeleteSelected: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(top = 8.dp, bottom = 10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("selection_close")) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_close))
                }
                Text(
                    text = stringResource(R.string.selected_count, selectedCount),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onToggleSelectAll,
                    modifier = Modifier.testTag("selection_toggle_all"),
                ) {
                    Text(
                        stringResource(
                            if (allSelected) R.string.action_deselect_all else R.string.action_select_all,
                        ),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val enabled = selectedCount > 0
                BatchActionChip(
                    icon = Icons.Rounded.PlayArrow,
                    label = stringResource(R.string.action_play_selected),
                    enabled = enabled,
                    onClick = onPlaySelected,
                    testTag = "batch_play",
                )
                BatchActionChip(
                    icon = Icons.Rounded.Shuffle,
                    label = stringResource(R.string.action_shuffle_selected),
                    enabled = enabled,
                    onClick = onShuffleSelected,
                    testTag = "batch_shuffle",
                )
                BatchActionChip(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = stringResource(R.string.action_queue_selected),
                    enabled = enabled,
                    onClick = onQueueSelected,
                    testTag = "batch_queue",
                )
                BatchActionChip(
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    label = stringResource(R.string.action_playlist_selected),
                    enabled = enabled,
                    onClick = onPlaylistSelected,
                    testTag = "batch_playlist",
                )
                BatchActionChip(
                    icon = Icons.Rounded.DeleteOutline,
                    label = stringResource(R.string.action_delete_audio),
                    enabled = enabled,
                    isDestructive = true,
                    onClick = onDeleteSelected,
                    testTag = "batch_delete",
                )
            }
        }
    }
}

@Composable
private fun BatchActionChip(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    isDestructive: Boolean = false,
) {
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceContainer
        isDestructive -> MaterialTheme.colorScheme.errorContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        isDestructive -> MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = fg)
        }
    }
}

@Composable
private fun EmptyLibraryHero(
    title: String,
    subtitle: String,
    primaryActionLabel: String,
    onPrimaryAction: () -> Unit,
    secondaryActionLabel: String,
    onSecondaryAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.LibraryMusic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onPrimaryAction,
            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("empty_primary_action"),
        ) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(primaryActionLabel)
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onSecondaryAction,
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("empty_secondary_action"),
        ) {
            Text(secondaryActionLabel)
        }
    }
}
