package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AudioTrack
import com.example.data.model.PlaylistSummary
import com.example.playback.PlaybackUiState
import com.example.ui.LibraryUiState
import com.example.ui.components.ArtworkImage
import com.example.ui.components.TrackRow

@Composable
fun PlaylistsScreen(
    uiState: LibraryUiState,
    playbackState: PlaybackUiState,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (Long) -> Unit,
    onOpenRecentlyPlayed: () -> Unit,
    onOpenFavorites: () -> Unit,
    onBackFromDetail: () -> Unit,
    onRenamePlaylist: (PlaylistSummary) -> Unit,
    onDeletePlaylist: (PlaylistSummary) -> Unit,
    onAddSongsToPlaylist: () -> Unit,
    onRemoveTrackFromPlaylist: (Long, String) -> Unit,
    onPlayTracks: (List<AudioTrack>, Int) -> Unit,
    onShuffleTracks: (List<AudioTrack>) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onShareTrack: (AudioTrack) -> Unit,
    onShowTrackDetails: (AudioTrack) -> Unit,
    onDeleteTrack: (AudioTrack) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeDetail = uiState.selectedPlaylist
    if (activeDetail != null) {
        BackHandler(onBack = onBackFromDetail)
        PlaylistDetailView(
            title = activeDetail.name,
            tracks = activeDetail.tracks,
            favoriteTrackIds = uiState.favoriteTrackIds,
            playbackState = playbackState,
            canAddSongs = true,
            emptyMessage = stringResource(R.string.playlists_detail_empty),
            onBack = onBackFromDetail,
            onAddSongs = onAddSongsToPlaylist,
            onPlayTracks = onPlayTracks,
            onShuffleTracks = onShuffleTracks,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onToggleFavorite = onToggleFavorite,
            onShareTrack = onShareTrack,
            onShowTrackDetails = onShowTrackDetails,
            onDeleteTrack = onDeleteTrack,
            onRemoveTrack = { trackId -> onRemoveTrackFromPlaylist(activeDetail.id, trackId) },
            modifier = modifier,
        )
        return
    }

    if (uiState.showFavorites) {
        BackHandler(onBack = onBackFromDetail)
        PlaylistDetailView(
            title = stringResource(R.string.favorites_title),
            tracks = uiState.favoriteTracks,
            favoriteTrackIds = uiState.favoriteTrackIds,
            playbackState = playbackState,
            canAddSongs = false,
            emptyMessage = stringResource(R.string.favorites_empty),
            onBack = onBackFromDetail,
            onAddSongs = {},
            onPlayTracks = onPlayTracks,
            onShuffleTracks = onShuffleTracks,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onToggleFavorite = onToggleFavorite,
            onShareTrack = onShareTrack,
            onShowTrackDetails = onShowTrackDetails,
            onDeleteTrack = onDeleteTrack,
            onRemoveTrack = null,
            modifier = modifier,
        )
        return
    }

    if (uiState.showRecentlyPlayed) {
        BackHandler(onBack = onBackFromDetail)
        PlaylistDetailView(
            title = stringResource(R.string.recently_played),
            tracks = uiState.recentlyPlayedTracks,
            favoriteTrackIds = uiState.favoriteTrackIds,
            playbackState = playbackState,
            canAddSongs = false,
            emptyMessage = stringResource(R.string.playlists_detail_empty),
            onBack = onBackFromDetail,
            onAddSongs = {},
            onPlayTracks = onPlayTracks,
            onShuffleTracks = onShuffleTracks,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onToggleFavorite = onToggleFavorite,
            onShareTrack = onShareTrack,
            onShowTrackDetails = onShowTrackDetails,
            onDeleteTrack = onDeleteTrack,
            onRemoveTrack = null,
            modifier = modifier,
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = stringResource(R.string.nav_playlists),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 92.dp),
            ) {
                item(key = "favorites") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClick = onOpenFavorites)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .testTag("playlist_favorites"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.favorites_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = if (uiState.favoriteTracks.size == 1) {
                                    stringResource(R.string.track_count_singular)
                                } else {
                                    stringResource(
                                        R.string.track_count_plural,
                                        uiState.favoriteTracks.size,
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                if (uiState.recentlyPlayedTracks.isNotEmpty()) {
                    item(key = "recently_played") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(onClick = onOpenRecentlyPlayed)
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag("playlist_recently_played"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.recently_played),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = if (uiState.recentlyPlayedTracks.size == 1) {
                                        stringResource(R.string.track_count_singular)
                                    } else {
                                        stringResource(
                                            R.string.track_count_plural,
                                            uiState.recentlyPlayedTracks.size,
                                        )
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (uiState.playlists.isEmpty()) {
                    item(key = "empty_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 56.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QueueMusic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.playlists_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.playlists_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    items(uiState.playlists, key = { it.id }) { playlist ->
                        PlaylistRow(
                            playlist = playlist,
                            onClick = { onOpenPlaylist(playlist.id) },
                            onRename = { onRenamePlaylist(playlist) },
                            onDelete = { onDeletePlaylist(playlist) },
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onCreatePlaylist,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .testTag("create_playlist_fab"),
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.playlists_new),
            )
        }
    }
}

@Composable
private fun PlaylistRow(
    playlist: PlaylistSummary,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)
            .testTag("playlist_row_${playlist.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            if (playlist.coverArtUri != null) {
                ArtworkImage(playlist.coverArtUri, playlist.name)
            } else {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (playlist.trackCount == 1) {
                    stringResource(R.string.track_count_singular)
                } else {
                    stringResource(R.string.track_count_plural, playlist.trackCount)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { expanded = true }) {
                Icon(
                    imageVector = Icons.Outlined.MoreVert,
                    contentDescription = stringResource(R.string.action_more),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_rename)) },
                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_delete)) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onDelete()
                    },
                )
            }
        }
    }
}

@Composable
private fun PlaylistDetailView(
    title: String,
    tracks: List<AudioTrack>,
    favoriteTrackIds: Set<String>,
    playbackState: PlaybackUiState,
    canAddSongs: Boolean,
    emptyMessage: String,
    onBack: () -> Unit,
    onAddSongs: () -> Unit,
    onPlayTracks: (List<AudioTrack>, Int) -> Unit,
    onShuffleTracks: (List<AudioTrack>) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onShareTrack: (AudioTrack) -> Unit,
    onShowTrackDetails: (AudioTrack) -> Unit,
    onDeleteTrack: (AudioTrack) -> Unit,
    onRemoveTrack: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("playlist_detail_back"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_close),
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (canAddSongs) {
                IconButton(
                    onClick = onAddSongs,
                    modifier = Modifier.testTag("playlist_detail_add_songs"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.playlists_add_songs),
                    )
                }
            }
        }

        if (tracks.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { onShuffleTracks(tracks) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_shuffle_all))
                }
                OutlinedButton(
                    onClick = { onPlayTracks(tracks, 0) },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.action_play_all))
                }
            }
        }

        if (tracks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    if (canAddSongs) {
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onAddSongs) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.playlists_add_songs))
                        }
                    }
                }
            }
        } else {
            val activeId = playbackState.currentTrack?.id
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp),
            ) {
                itemsIndexed(tracks, key = { _, track -> track.id }) { index, track ->
                    TrackRow(
                        track = track,
                        isCurrent = track.id == activeId,
                        isPlaying = track.id == activeId && playbackState.isPlaying,
                        isBuffering = track.id == activeId && playbackState.isBuffering,
                        isFavorite = track.id in favoriteTrackIds,
                        onClick = { onPlayTracks(tracks, index) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) },
                        onToggleFavorite = { onToggleFavorite(track) },
                        onShareTrack = { onShareTrack(track) },
                        onShowDetails = { onShowTrackDetails(track) },
                        onDeleteTrack = { onDeleteTrack(track) },
                        modifier = Modifier.animateItem(),
                        extraMenuItem = onRemoveTrack?.let { remove ->
                            { dismiss ->
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_remove_from_playlist)) },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Delete, contentDescription = null)
                                    },
                                    onClick = {
                                        dismiss()
                                        remove(track.id)
                                    },
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}
