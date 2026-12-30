package com.example.ui.screens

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.playback.PlaybackUiState
import com.example.ui.components.TrackRow

@Composable
fun QueueScreen(
    playbackState: PlaybackUiState,
    onPlayQueueIndex: (Int) -> Unit,
    onRemoveFromQueue: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onClearUpcoming: () -> Unit,
    onSaveQueueAsPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.nav_queue),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (playbackState.queue.isNotEmpty()) {
                Row {
                    IconButton(
                        onClick = onSaveQueueAsPlaylist,
                        modifier = Modifier.testTag("queue_save_playlist"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlaylistAdd,
                            contentDescription = stringResource(R.string.action_save_as_playlist),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (playbackState.currentIndex in playbackState.queue.indices &&
                        playbackState.currentIndex < playbackState.queue.lastIndex
                    ) {
                        TextButton(
                            onClick = onClearUpcoming,
                            modifier = Modifier.testTag("queue_clear_upcoming"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.action_clear_queue),
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        if (playbackState.queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.queue_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.queue_empty_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            return@Column
        }

        val currentIdx = playbackState.currentIndex
        val currentTrack = playbackState.queue.getOrNull(currentIdx)
        val upcoming = if (currentIdx in playbackState.queue.indices) {
            playbackState.queue.subList(currentIdx + 1, playbackState.queue.size)
        } else {
            playbackState.queue
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
        ) {
            if (currentTrack != null) {
                item(key = "header_now") {
                    Text(
                        text = stringResource(R.string.queue_now_playing),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                item(key = "current_${currentTrack.id}_$currentIdx") {
                    TrackRow(
                        track = currentTrack,
                        isCurrent = true,
                        isPlaying = playbackState.isPlaying,
                        isBuffering = playbackState.isBuffering,
                        onClick = { onPlayQueueIndex(currentIdx) },
                        onPlayNext = {},
                        onAddToQueue = {},
                        onAddToPlaylist = {},
                        trailingContent = {},
                    )
                }
            }

            if (upcoming.isNotEmpty()) {
                item(key = "header_next") {
                    Text(
                        text = stringResource(R.string.queue_up_next),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                    )
                }
                val startOffset = if (currentIdx in playbackState.queue.indices) currentIdx + 1 else 0
                itemsIndexed(
                    items = upcoming,
                    key = { offset, track -> "q_${startOffset + offset}_${track.id}" },
                ) { offset, track ->
                    val actualIndex = startOffset + offset
                    TrackRow(
                        track = track,
                        isCurrent = false,
                        isPlaying = false,
                        onClick = { onPlayQueueIndex(actualIndex) },
                        onPlayNext = {},
                        onAddToQueue = {},
                        onAddToPlaylist = {},
                        modifier = Modifier.animateItem(),
                        trailingContent = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (offset > 0) {
                                    IconButton(
                                        onClick = { onMoveQueueItem(actualIndex, actualIndex - 1) },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowUpward,
                                            contentDescription = stringResource(R.string.action_move_up),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                if (offset < upcoming.lastIndex) {
                                    IconButton(
                                        onClick = { onMoveQueueItem(actualIndex, actualIndex + 1) },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ArrowDownward,
                                            contentDescription = stringResource(R.string.action_move_down),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onRemoveFromQueue(actualIndex) },
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.action_remove_from_queue),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}
