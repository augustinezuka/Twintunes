package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioOutputState
import com.example.audio.OutputKind
import com.example.playback.PlaybackUiState

@Composable
fun MiniPlayerBar(
    playbackState: PlaybackUiState,
    outputState: AudioOutputState,
    syncedSpeakerCount: Int = 0,
    onOpenNowPlaying: () -> Unit,
    onOpenOutputSheet: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = playbackState.currentTrack
    val haptics = LocalHapticFeedback.current

    AnimatedVisibility(
        visible = track != null,
        enter = slideInVertically(
            animationSpec = spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow),
        ) { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        if (track == null) return@AnimatedVisibility
        val targetProgress = if (playbackState.durationMs > 0L) {
            (playbackState.positionMs.toFloat() / playbackState.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        val smoothProgress by animateFloatAsState(
            targetValue = targetProgress,
            animationSpec = tween(durationMillis = 320),
            label = "miniProgress",
        )
        val borderColor by animateColorAsState(
            targetValue = if (playbackState.isPlaying || playbackState.isBuffering) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
            },
            animationSpec = tween(durationMillis = 280),
            label = "miniBorder",
        )

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .border(1.dp, borderColor, RoundedCornerShape(18.dp))
                .testTag("mini_player_bar"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 4.dp,
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenNowPlaying)
                        .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedContent(
                        targetState = track.id,
                        transitionSpec = {
                            (fadeIn(tween(240)) + slideInHorizontally { it / 5 }) togetherWith
                                (fadeOut(tween(180)) + slideOutHorizontally { -it / 5 })
                        },
                        label = "miniArt",
                    ) { _ ->
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(11.dp)),
                        ) {
                            ArtworkImage(
                                artworkUri = track.albumArtUri,
                                contentDescription = track.title,
                            )
                            if (playbackState.isPlaying || playbackState.isBuffering) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(Color.Black.copy(alpha = 0.38f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (playbackState.isBuffering) {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.primary,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    } else {
                                        EqualizerBars(
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    AnimatedContent(
                        targetState = track,
                        transitionSpec = {
                            (fadeIn(tween(240)) + slideInVertically { it / 3 }) togetherWith
                                (fadeOut(tween(160)) + slideOutVertically { -it / 3 })
                        },
                        modifier = Modifier.weight(1f),
                        label = "miniText",
                    ) { shownTrack ->
                        Column {
                            Text(
                                text = shownTrack.title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = if (playbackState.isPlaying) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val statusPrefix = when {
                                syncedSpeakerCount > 0 -> "$syncedSpeakerCount synced  ·  "
                                playbackState.isBuffering -> "Buffering  ·  "
                                playbackState.isPlaying -> "Playing  ·  "
                                else -> ""
                            }
                            Text(
                                text = statusPrefix + shownTrack.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenOutputSheet,
                        modifier = Modifier.testTag("mini_player_output_button"),
                    ) {
                        Icon(
                            imageVector = if (syncedSpeakerCount > 0) {
                                Icons.Rounded.SpeakerGroup
                            } else {
                                outputIconFor(outputState)
                            },
                            contentDescription = stringResource(R.string.action_output),
                            tint = if (syncedSpeakerCount > 0 || outputState.connectedBluetoothOutputCount > 0) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTogglePlayPause()
                        },
                        modifier = Modifier.testTag("mini_player_play_pause"),
                    ) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(22.dp),
                            )
                        } else {
                            AnimatedContent(
                                targetState = playbackState.isPlaying,
                                transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(150)) },
                                label = "miniPlayIcon",
                            ) { playing ->
                                Icon(
                                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = stringResource(
                                        if (playing) R.string.action_pause else R.string.action_play,
                                    ),
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipNext()
                        },
                        modifier = Modifier.testTag("mini_player_next"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = stringResource(R.string.action_next),
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }

                // Slim gradient progress ribbon
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(smoothProgress)
                            .height(2.5.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.secondary,
                                    ),
                                ),
                            ),
                    )
                }
            }
        }
    }
}

fun outputIconFor(state: AudioOutputState) = when {
    state.selectedDeviceId != null -> {
        when (state.devices.firstOrNull { it.id == state.selectedDeviceId }?.kind) {
            OutputKind.BLUETOOTH_A2DP, OutputKind.BLE_AUDIO, OutputKind.BLE_BROADCAST, OutputKind.HEARING_AID ->
                Icons.Rounded.BluetoothAudio
            OutputKind.WIRED, OutputKind.LINE_OUT -> Icons.Rounded.Headphones
            OutputKind.USB -> Icons.Rounded.Usb
            else -> Icons.Rounded.Speaker
        }
    }
    state.connectedBluetoothOutputCount > 0 -> Icons.Rounded.BluetoothAudio
    state.devices.any { it.kind == OutputKind.WIRED } -> Icons.Rounded.Headphones
    state.devices.any { it.kind == OutputKind.USB } -> Icons.Rounded.Usb
    else -> Icons.Rounded.Speaker
}
