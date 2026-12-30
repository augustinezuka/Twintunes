package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioOutputState
import com.example.data.model.AudioTrack
import com.example.data.model.RepeatMode as TrackRepeatMode
import com.example.data.model.formatDuration
import com.example.playback.PlaybackUiState
import com.example.ui.components.ArtworkImage
import com.example.ui.components.PlaybackSpeedSheet
import com.example.ui.components.SleepTimerSheet
import com.example.ui.components.formatSpeed
import com.example.ui.components.outputIconFor
import com.example.ui.theme.TimecodeTextStyle
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun NowPlayingScreen(
    playbackState: PlaybackUiState,
    outputState: AudioOutputState,
    isFavorite: Boolean,
    syncedSpeakerCount: Int = 0,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectSleepMinutes: (Int?) -> Unit,
    onSelectSleepEndOfTrack: () -> Unit,
    onOpenOutputSheet: () -> Unit,
    onOpenQueue: () -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    onShareTrack: (AudioTrack) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)

    val track = playbackState.currentTrack
    LaunchedEffect(track) {
        if (track == null) onClose()
    }
    if (track == null) return

    val haptics = LocalHapticFeedback.current
    var showSleepSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }

    // Smooth vertical drag-to-dismiss state
    var dismissDragY by remember { mutableFloatStateOf(0f) }
    val animatedDismissY by animateFloatAsState(
        targetValue = dismissDragY,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "dismissY",
    )
    val dismissCornerRadius by animateDpAsState(
        targetValue = if (animatedDismissY > 12f) 32.dp else 0.dp,
        animationSpec = tween(160),
        label = "dismissCorner",
    )

    // Swipe left/right on artwork to skip track
    var artDragX by remember { mutableFloatStateOf(0f) }
    val animatedArtDragX by animateFloatAsState(
        targetValue = artDragX,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "artDragX",
    )

    // Favorite spring pop animation
    var favBurst by remember { mutableStateOf(false) }
    LaunchedEffect(isFavorite) {
        if (isFavorite) {
            favBurst = true
            kotlinx.coroutines.delay(180L)
            favBurst = false
        }
    }
    val favScale by animateFloatAsState(
        targetValue = if (favBurst) 1.32f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium),
        label = "favScale",
    )

    // Ambient breathing glow orbs
    val ambient = rememberInfiniteTransition(label = "aurora")
    val orbDrift by ambient.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(9000, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "orbDrift",
    )
    val wavePhase by ambient.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "wavePhase",
    )
    val pulseAlpha by ambient.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(820), RepeatMode.Reverse),
        label = "statusDotAlpha",
    )

    val primaryGlowColor = MaterialTheme.colorScheme.primary.copy(
        alpha = if (playbackState.isPlaying) 0.24f else 0.11f,
    )
    val secondaryGlowColor = MaterialTheme.colorScheme.secondary.copy(
        alpha = if (syncedSpeakerCount > 0 || outputState.connectedBluetoothOutputCount > 0) 0.22f else 0.10f,
    )
    val tertiaryGlowColor = if (isFavorite) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)
    } else {
        Color.Transparent
    }
    val backgroundColor = MaterialTheme.colorScheme.background

    val artworkScale by animateFloatAsState(
        targetValue = if (playbackState.isPlaying) 1f else 0.91f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "artScale",
    )

    // Main play/pause button morphs cleanly from circle (paused) to squircle (playing)
    val playInteraction = remember { MutableInteractionSource() }
    val playPressed by playInteraction.collectIsPressedAsState()
    val playButtonScale by animateFloatAsState(
        targetValue = if (playPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMedium),
        label = "playScale",
    )
    val playCorner by animateDpAsState(
        targetValue = if (playbackState.isPlaying) 24.dp else 38.dp,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow),
        label = "playCorner",
    )

    // Shuffle / Repeat active rotation cues
    val repeatRotation by animateFloatAsState(
        targetValue = when (playbackState.repeatMode) {
            TrackRepeatMode.OFF -> 0f
            TrackRepeatMode.ALL -> 180f
            TrackRepeatMode.ONE -> 360f
        },
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "repeatRot",
    )

    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }

    val durationMs = playbackState.durationMs.coerceAtLeast(track.durationMs).coerceAtLeast(1L)
    val displayedPositionMs = if (isSeeking) {
        (seekFraction * durationMs).toLong()
    } else {
        playbackState.positionMs.coerceIn(0L, durationMs)
    }
    val rawProgress = if (isSeeking) {
        seekFraction
    } else {
        (displayedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }
    val smoothProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = if (isSeeking) tween(0) else tween(260),
        label = "smoothSeek",
    )

    val waveformHeights = remember(track.id) {
        // Deterministic decorative visual bar profile per track id (no fake audio analysis claimed)
        val seed = track.id.hashCode()
        List(44) { idx ->
            val v = sin((idx * 0.42) + (seed % 17) * 0.35) * 0.32 +
                sin((idx * 1.13) + (seed % 9) * 0.7) * 0.22 + 0.56
            v.toFloat().coerceIn(0.18f, 0.96f)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedDismissY.roundToInt()) }
            .clip(RoundedCornerShape(topStart = dismissCornerRadius, topEnd = dismissCornerRadius))
            .background(backgroundColor)
            .drawBehind {
                // Drifting aurora backdrop orbs
                val pCenter = Offset(
                    x = size.width * (0.28f + 0.44f * orbDrift),
                    y = size.height * (0.18f + 0.14f * (1f - orbDrift)),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(primaryGlowColor, Color.Transparent),
                        center = pCenter,
                        radius = size.width * 0.95f,
                    ),
                )
                val sCenter = Offset(
                    x = size.width * (0.78f - 0.36f * orbDrift),
                    y = size.height * (0.78f - 0.16f * orbDrift),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(secondaryGlowColor, Color.Transparent),
                        center = sCenter,
                        radius = size.width * 0.85f,
                    ),
                )
                if (tertiaryGlowColor != Color.Transparent) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(tertiaryGlowColor, Color.Transparent),
                            center = Offset(size.width * 0.5f, size.height * 0.45f),
                            radius = size.width * 0.7f,
                        ),
                    )
                }
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (dismissDragY > 210f) {
                            dismissDragY = 0f
                            onClose()
                        } else {
                            dismissDragY = 0f
                        }
                    },
                    onDragCancel = { dismissDragY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        val next = dismissDragY + dragAmount
                        if (next >= 0f) {
                            dismissDragY = next * 0.85f
                        }
                    },
                )
            }
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 540.dp)
                .padding(horizontal = 24.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Subtle pull handle indicating drag-to-dismiss
            Box(
                modifier = Modifier
                    .padding(top = 4.dp, bottom = 6.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)),
            )

            // Top bar with close button, quiet status pill, and sleep timer
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("now_playing_close")) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.action_close),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(30.dp),
                    )
                }

                val pillBg by animateColorAsState(
                    targetValue = if (playbackState.isPlaying || playbackState.isBuffering) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
                    },
                    animationSpec = tween(250),
                    label = "statusPillBg",
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = pillBg,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(10.dp),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .alpha(if (playbackState.isPlaying) pulseAlpha else 0.4f)
                                    .clip(CircleShape)
                                    .background(
                                        if (playbackState.isPlaying) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                            )
                        }
                        Spacer(Modifier.width(7.dp))
                        val statusText = stringResource(
                            when {
                                playbackState.isBuffering -> R.string.now_playing_status_buffering
                                playbackState.isPlaying -> R.string.now_playing_status_playing
                                else -> R.string.now_playing_status_paused
                            },
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (playbackState.isPlaying || playbackState.isBuffering) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }

                IconButton(
                    onClick = { showSleepSheet = true },
                    modifier = Modifier.testTag("now_playing_sleep_timer"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = stringResource(R.string.sleep_timer_title),
                        tint = if (playbackState.sleepRemainingMs != null || playbackState.sleepAtEndOfTrack) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // Interactive swipe-to-skip artwork stage
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.86f)
                    .aspectRatio(1f)
                    .graphicsLayer {
                        translationX = animatedArtDragX
                        rotationZ = (animatedArtDragX / 36f).coerceIn(-7f, 7f)
                        scaleX = artworkScale
                        scaleY = artworkScale
                    }
                    .pointerInput(track.id) {
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                when {
                                    artDragX < -120f -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSkipNext()
                                    }
                                    artDragX > 120f -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSkipPrevious()
                                    }
                                }
                                artDragX = 0f
                            },
                            onDragCancel = { artDragX = 0f },
                            onHorizontalDrag = { _, dragAmount ->
                                artDragX = (artDragX + dragAmount * 0.72f).coerceIn(-220f, 220f)
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = track,
                    transitionSpec = {
                        (fadeIn(tween(280)) + scaleIn(initialScale = 0.94f) + slideInHorizontally { it / 4 }) togetherWith
                            (fadeOut(tween(220)) + scaleOut(targetScale = 0.92f) + slideOutHorizontally { -it / 4 })
                    },
                    label = "nowPlayingArt",
                ) { shownTrack ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .shadow(
                                elevation = if (playbackState.isPlaying) 28.dp else 14.dp,
                                shape = RoundedCornerShape(30.dp),
                                ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                spotColor = Color.Black.copy(alpha = 0.65f),
                            )
                            .clip(RoundedCornerShape(30.dp))
                            .border(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.primary.copy(
                                    alpha = if (playbackState.isPlaying) 0.22f else 0.08f,
                                ),
                                shape = RoundedCornerShape(30.dp),
                            ),
                    ) {
                        ArtworkImage(
                            artworkUri = shownTrack.albumArtUri,
                            contentDescription = shownTrack.title,
                        )
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            // Track title, artist, favorite heart pop, share & add to playlist
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AnimatedContent(
                    targetState = track,
                    transitionSpec = {
                        (fadeIn(tween(240)) + slideInHorizontally { it / 6 }) togetherWith
                            (fadeOut(tween(180)) + slideOutHorizontally { -it / 6 })
                    },
                    modifier = Modifier.weight(1f),
                    label = "trackMeta",
                ) { shownTrack ->
                    Column {
                        Text(
                            text = shownTrack.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = shownTrack.artist,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleFavorite(track)
                    },
                    modifier = Modifier.testTag("now_playing_favorite"),
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(
                            if (isFavorite) R.string.action_unfavorite else R.string.action_favorite,
                        ),
                        tint = if (isFavorite) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.scale(favScale),
                    )
                }

                IconButton(
                    onClick = { onShareTrack(track) },
                    modifier = Modifier.testTag("now_playing_share"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.action_share_audio),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(
                    onClick = { onAddToPlaylist(track) },
                    modifier = Modifier.testTag("now_playing_add_playlist"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlaylistAdd,
                        contentDescription = stringResource(R.string.action_add_to_playlist),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Animated waveform seek scrubber + tabular timestamps
            WaveformScrubber(
                progress = smoothProgress,
                barHeights = waveformHeights,
                isPlaying = playbackState.isPlaying,
                isSeeking = isSeeking,
                wavePhase = wavePhase,
                onSeekStart = { fraction ->
                    isSeeking = true
                    seekFraction = fraction
                },
                onSeekChange = { fraction ->
                    seekFraction = fraction
                },
                onSeekEnd = {
                    val targetMs = (seekFraction * durationMs).toLong()
                    isSeeking = false
                    onSeekTo(targetMs)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .testTag("now_playing_slider"),
            )

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatDuration(displayedPositionMs),
                    style = TimecodeTextStyle,
                    color = if (isSeeking) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                AnimatedVisibility(visible = playbackState.sleepRemainingMs != null || playbackState.sleepAtEndOfTrack) {
                    val sleepLabel = if (playbackState.sleepAtEndOfTrack) {
                        stringResource(R.string.sleep_timer_end_of_track)
                    } else {
                        formatDuration(playbackState.sleepRemainingMs ?: 0L)
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    ) {
                        Text(
                            text = sleepLabel,
                            style = TimecodeTextStyle,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = formatDuration(durationMs),
                    style = TimecodeTextStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(16.dp))

            // Expressive transport cluster with morphing Play/Pause squircle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onToggleShuffle, modifier = Modifier.testTag("now_playing_shuffle")) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = stringResource(R.string.action_shuffle),
                            tint = if (playbackState.shuffleEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .alpha(if (playbackState.shuffleEnabled) 1f else 0f)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }

                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSkipPrevious()
                    },
                    modifier = Modifier.size(56.dp).testTag("now_playing_prev"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.action_previous),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(38.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .scale(playButtonScale)
                        .shadow(
                            elevation = if (playbackState.isPlaying) 18.dp else 8.dp,
                            shape = RoundedCornerShape(playCorner),
                            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                            spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                        )
                        .clip(RoundedCornerShape(playCorner))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.secondary,
                                ),
                            ),
                        )
                        .clickable(
                            interactionSource = playInteraction,
                            indication = null,
                        ) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTogglePlayPause()
                        }
                        .testTag("now_playing_play_pause"),
                    contentAlignment = Alignment.Center,
                ) {
                    if (playbackState.isBuffering) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(28.dp),
                        )
                    } else {
                        AnimatedContent(
                            targetState = playbackState.isPlaying,
                            transitionSpec = {
                                (fadeIn(tween(150)) + scaleIn(initialScale = 0.72f)) togetherWith
                                    (fadeOut(tween(120)) + scaleOut(targetScale = 0.72f))
                            },
                            label = "playPauseIcon",
                        ) { playing ->
                            Icon(
                                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(
                                    if (playing) R.string.action_pause else R.string.action_play,
                                ),
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSkipNext()
                    },
                    modifier = Modifier.size(56.dp).testTag("now_playing_next"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.action_next),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(38.dp),
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(onClick = onCycleRepeat, modifier = Modifier.testTag("now_playing_repeat")) {
                        Icon(
                            imageVector = if (playbackState.repeatMode == TrackRepeatMode.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            contentDescription = stringResource(R.string.action_repeat),
                            tint = if (playbackState.repeatMode != TrackRepeatMode.OFF) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.rotate(repeatRotation),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .alpha(if (playbackState.repeatMode != TrackRepeatMode.OFF) 1f else 0f)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            // Bottom dock: Multi-speaker pill, speed chip, and queue button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val hasMultiSpeaker = syncedSpeakerCount > 0 || outputState.connectedBluetoothOutputCount > 0
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (hasMultiSpeaker) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onOpenOutputSheet)
                        .testTag("now_playing_output_pill"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (syncedSpeakerCount > 0) {
                                Icons.Rounded.SpeakerGroup
                            } else {
                                outputIconFor(outputState)
                            },
                            contentDescription = stringResource(R.string.action_output),
                            tint = if (hasMultiSpeaker) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        val outputLabel = when {
                            syncedSpeakerCount > 0 -> stringResource(R.string.multispeaker_synced_pill, syncedSpeakerCount)
                            else -> outputState.activeSummaryLabel.ifBlank {
                                stringResource(R.string.output_phone_speaker)
                            }
                        }
                        Text(
                            text = outputLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (hasMultiSpeaker) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.weight(1f))

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (abs(playbackState.playbackSpeed - 1.0f) > 0.05f) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { showSpeedSheet = true }
                        .testTag("now_playing_speed_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = stringResource(R.string.playback_speed_title),
                            tint = if (abs(playbackState.playbackSpeed - 1.0f) > 0.05f) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                R.string.playback_speed_label,
                                formatSpeed(playbackState.playbackSpeed),
                            ),
                            style = TimecodeTextStyle,
                            color = if (abs(playbackState.playbackSpeed - 1.0f) > 0.05f) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }

                IconButton(
                    onClick = {
                        onClose()
                        onOpenQueue()
                    },
                    modifier = Modifier.testTag("now_playing_queue_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QueueMusic,
                        contentDescription = stringResource(R.string.nav_queue),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }

    if (showSleepSheet) {
        SleepTimerSheet(
            remainingMs = playbackState.sleepRemainingMs,
            endOfTrack = playbackState.sleepAtEndOfTrack,
            onSelectMinutes = onSelectSleepMinutes,
            onSelectEndOfTrack = onSelectSleepEndOfTrack,
            onDismiss = { showSleepSheet = false },
        )
    }

    if (showSpeedSheet) {
        PlaybackSpeedSheet(
            currentSpeed = playbackState.playbackSpeed,
            onSelectSpeed = onSelectSpeed,
            onDismiss = { showSpeedSheet = false },
        )
    }
}

@Composable
private fun WaveformScrubber(
    progress: Float,
    barHeights: List<Float>,
    isPlaying: Boolean,
    isSeeking: Boolean,
    wavePhase: Float,
    onSeekStart: (Float) -> Unit,
    onSeekChange: (Float) -> Unit,
    onSeekEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val activeAccent = MaterialTheme.colorScheme.secondary
    val inactiveColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val thumbScale by animateFloatAsState(
        targetValue = if (isSeeking) 1.35f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "thumbScale",
    )

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeekStart(frac)
                    onSeekEnd()
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekStart(frac)
                    },
                    onDragEnd = { onSeekEnd() },
                    onDragCancel = { onSeekEnd() },
                    onHorizontalDrag = { change, _ ->
                        val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onSeekChange(frac)
                    },
                )
            },
    ) {
        val count = barHeights.size
        if (count == 0 || size.width <= 0f) return@Canvas

        val slotW = size.width / count
        val barW = (slotW * 0.56f).coerceAtLeast(2.5f)
        val centerY = size.height / 2f
        val maxH = size.height * (if (isSeeking) 0.92f else 0.78f)
        val playX = size.width * progress.coerceIn(0f, 1f)

        barHeights.forEachIndexed { idx, baseH ->
            val x = idx * slotW + (slotW - barW) / 2f
            val isPlayed = (x + barW / 2f) <= playX
            val breathe = if (isPlaying && isPlayed) {
                1f + 0.14f * sin(wavePhase + idx * 0.55f)
            } else {
                1f
            }
            val barH = (maxH * baseH * breathe).coerceIn(barW, maxH)
            val color = if (isPlayed) {
                val mix = (idx.toFloat() / count.coerceAtLeast(1))
                Color(
                    red = activeColor.red + (activeAccent.red - activeColor.red) * mix,
                    green = activeColor.green + (activeAccent.green - activeColor.green) * mix,
                    blue = activeColor.blue + (activeAccent.blue - activeColor.blue) * mix,
                    alpha = 1f,
                )
            } else {
                inactiveColor
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, centerY - barH / 2f),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }

        // Playhead thumb indicator
        val thumbH = size.height * 0.88f * thumbScale.coerceAtMost(1.15f)
        drawRoundRect(
            color = activeColor,
            topLeft = Offset((playX - 2.dp.toPx()).coerceIn(0f, size.width - 4.dp.toPx()), centerY - thumbH / 2f),
            size = Size(4.dp.toPx(), thumbH),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )
    }
}
