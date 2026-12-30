package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.AudioTrack
import com.example.data.model.TrackFileDetails
import com.example.data.model.formatDuration
import com.example.ui.theme.JetBrainsMono
import java.util.Locale

@Composable
fun DeleteTracksDialog(
    tracks: List<AudioTrack>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (tracks.isEmpty()) return
    val deviceCount = tracks.count { !it.isImported }
    val importedCount = tracks.count { it.isImported }

    val title = if (tracks.size == 1) {
        stringResource(R.string.delete_track_title)
    } else {
        stringResource(R.string.delete_tracks_title, tracks.size)
    }

    val body = when {
        deviceCount > 0 && importedCount > 0 ->
            stringResource(R.string.delete_mixed_body, deviceCount, importedCount)
        tracks.size == 1 && importedCount == 1 ->
            stringResource(R.string.delete_imported_body, tracks.first().title)
        tracks.size == 1 ->
            stringResource(R.string.delete_device_body, tracks.first().title)
        importedCount > 0 ->
            stringResource(R.string.delete_multiple_imported_body, importedCount)
        else ->
            stringResource(R.string.delete_multiple_device_body, deviceCount)
    }

    val confirmLabel = if (deviceCount == 0) {
        stringResource(R.string.action_remove)
    } else {
        stringResource(R.string.action_delete_audio)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
        },
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                modifier = Modifier.testTag("delete_tracks_confirm"),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
fun TrackInfoDialog(
    details: TrackFileDetails,
    onDismiss: () -> Unit,
) {
    val track = details.track
    val unknown = stringResource(R.string.info_unknown)
    val sizeText = details.fileSizeBytes?.let(::formatFileSize) ?: unknown

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.action_track_info),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoField(stringResource(R.string.info_title), track.title)
                InfoField(stringResource(R.string.info_artist), track.artist.ifBlank { unknown })
                InfoField(stringResource(R.string.info_album), track.album.ifBlank { unknown })
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                InfoField(stringResource(R.string.info_duration), formatDuration(track.durationMs), mono = true)
                InfoField(stringResource(R.string.info_format), track.mimeType.ifBlank { unknown }, mono = true)
                InfoField(stringResource(R.string.info_size), sizeText, mono = true)
                InfoField(
                    stringResource(R.string.info_source),
                    stringResource(if (track.isImported) R.string.info_source_imported else R.string.info_source_device),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("track_info_close"),
            ) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
private fun InfoField(label: String, value: String, mono: Boolean = false) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            fontFamily = if (mono) JetBrainsMono else null,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(
    remainingMs: Long?,
    endOfTrack: Boolean,
    onSelectMinutes: (Int?) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(5, 15, 30, 45, 60)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.sleep_timer_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Spacer(Modifier.height(12.dp))

            OptionSheetRow(
                label = stringResource(R.string.sleep_timer_off),
                selected = remainingMs == null && !endOfTrack,
                onClick = {
                    onSelectMinutes(null)
                    onDismiss()
                },
                testTag = "sleep_timer_off",
            )
            options.forEach { mins ->
                OptionSheetRow(
                    label = stringResource(R.string.sleep_timer_minutes, mins),
                    selected = false,
                    onClick = {
                        onSelectMinutes(mins)
                        onDismiss()
                    },
                    testTag = "sleep_timer_${mins}",
                )
            }
            OptionSheetRow(
                label = stringResource(R.string.sleep_timer_end_of_track),
                selected = endOfTrack,
                onClick = {
                    onSelectEndOfTrack()
                    onDismiss()
                },
                testTag = "sleep_timer_end_of_track",
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackSpeedSheet(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.playback_speed_title),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            Spacer(Modifier.height(12.dp))

            speeds.forEach { speed ->
                val label = stringResource(R.string.playback_speed_label, formatSpeed(speed))
                OptionSheetRow(
                    label = label,
                    selected = kotlin.math.abs(currentSpeed - speed) < 0.05f,
                    onClick = {
                        onSelectSpeed(speed)
                        onDismiss()
                    },
                    testTag = "speed_${speed}",
                )
            }
        }
    }
}

@Composable
private fun OptionSheetRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

fun formatSpeed(speed: Float): String {
    return if (speed % 1.0f == 0f) {
        String.format(Locale.US, "%.1f", speed)
    } else {
        speed.toString().trimEnd('0').trimEnd('.')
    }
}

private fun formatFileSize(bytes: Long): String {
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
        kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}
