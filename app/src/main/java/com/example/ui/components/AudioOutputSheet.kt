package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SpeakerGroup
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.audio.AudioOutputDevice
import com.example.audio.AudioOutputState
import com.example.audio.OutputKind
import com.example.audio.WifiShareState
import com.example.ui.theme.JetBrainsMono

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioOutputSheet(
    outputState: AudioOutputState,
    wifiShareState: WifiShareState,
    onSelectDevice: (Int?) -> Unit,
    onRequestBluetoothPermission: () -> Unit,
    onOpenSystemOutputSwitcher: () -> Unit,
    onOpenAudioSharingSettings: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onToggleWifiSharing: (Boolean) -> Unit,
    onCopyShareUrl: () -> Unit,
    onShareWifiUrl: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.output_sheet_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (outputState.connectedBluetoothOutputCount >= 2) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SpeakerGroup,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(
                                    R.string.output_dual_bt_badge,
                                    outputState.connectedBluetoothOutputCount,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.output_devices_section),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(8.dp))

            OutputDeviceRow(
                icon = Icons.Rounded.Tune,
                label = stringResource(R.string.output_system_default),
                isSelected = outputState.selectedDeviceId == null,
                isBluetoothAccent = false,
                onClick = { onSelectDevice(null) },
                testTag = "output_device_default",
            )

            outputState.devices.forEach { device ->
                Spacer(Modifier.height(6.dp))
                OutputDeviceRow(
                    icon = iconForDevice(device),
                    label = device.label,
                    isSelected = outputState.selectedDeviceId == device.id,
                    isBluetoothAccent = device.isBluetooth,
                    onClick = { onSelectDevice(device.id) },
                    testTag = "output_device_${device.id}",
                )
            }

            if (outputState.needsBluetoothConnectPermission) {
                Spacer(Modifier.height(10.dp))
                AssistChip(
                    onClick = onRequestBluetoothPermission,
                    label = { Text(stringResource(R.string.output_allow_bt_names)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    modifier = Modifier.testTag("grant_bluetooth_permission_chip"),
                )
            }

            val hasAnySystemControl = outputState.supportsSystemOutputSwitcher ||
                outputState.canOpenAudioSharingSettings ||
                outputState.canOpenBluetoothSettings

            if (hasAnySystemControl) {
                Spacer(Modifier.height(20.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.output_system_controls),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(8.dp))

                if (outputState.supportsSystemOutputSwitcher) {
                    SystemActionRow(
                        icon = Icons.Rounded.SpeakerGroup,
                        title = stringResource(R.string.output_system_switcher),
                        subtitle = stringResource(R.string.output_system_switcher_sub),
                        onClick = {
                            onDismiss()
                            onOpenSystemOutputSwitcher()
                        },
                        testTag = "open_system_output_switcher",
                    )
                    Spacer(Modifier.height(6.dp))
                }

                if (outputState.canOpenAudioSharingSettings) {
                    SystemActionRow(
                        icon = Icons.Rounded.Radio,
                        title = stringResource(R.string.output_audio_sharing),
                        subtitle = stringResource(R.string.output_audio_sharing_sub),
                        onClick = {
                            onDismiss()
                            onOpenAudioSharingSettings()
                        },
                        testTag = "open_audio_sharing_settings",
                    )
                    Spacer(Modifier.height(6.dp))
                }

                if (outputState.canOpenBluetoothSettings) {
                    SystemActionRow(
                        icon = Icons.Rounded.Bluetooth,
                        title = stringResource(R.string.output_bluetooth_settings),
                        subtitle = stringResource(R.string.output_bluetooth_settings_sub),
                        onClick = {
                            onDismiss()
                            onOpenBluetoothSettings()
                        },
                        testTag = "open_bluetooth_settings",
                    )
                }
            }

            if (outputState.localWifiIpAddress != null || wifiShareState.isRunning) {
                Spacer(Modifier.height(20.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(16.dp))

                Text(
                    text = stringResource(R.string.output_wifi_share_section),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Spacer(Modifier.height(10.dp))

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (wifiShareState.isRunning) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Wifi,
                                    contentDescription = null,
                                    tint = if (wifiShareState.isRunning) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }

                            Spacer(Modifier.width(12.dp))

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.output_wifi_share_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.output_wifi_share_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            Spacer(Modifier.width(8.dp))

                            Switch(
                                checked = wifiShareState.isRunning,
                                onCheckedChange = onToggleWifiSharing,
                                modifier = Modifier.testTag("wifi_share_toggle"),
                            )
                        }

                        AnimatedVisibility(visible = wifiShareState.isRunning && wifiShareState.shareUrl != null) {
                            val url = wifiShareState.shareUrl.orEmpty()
                            Column(modifier = Modifier.padding(top = 14.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = url,
                                        fontFamily = JetBrainsMono,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    )
                                }

                                Spacer(Modifier.height(10.dp))

                                val listenersLabel = when (wifiShareState.listenerCount) {
                                    0 -> stringResource(R.string.output_wifi_listeners_zero)
                                    1 -> stringResource(R.string.output_wifi_listeners_one)
                                    else -> stringResource(
                                        R.string.output_wifi_listeners_many,
                                        wifiShareState.listenerCount,
                                    )
                                }
                                Text(
                                    text = listenersLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (wifiShareState.listenerCount > 0) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )

                                Spacer(Modifier.height(10.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = onCopyShareUrl,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wifi_share_copy_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.action_copy_link))
                                    }
                                    OutlinedButton(
                                        onClick = onShareWifiUrl,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("wifi_share_send_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Share,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.action_share_link))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutputDeviceRow(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    isBluetoothAccent: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val bg = when {
        isSelected && isBluetoothAccent -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val accent = when {
        isSelected && isBluetoothAccent -> MaterialTheme.colorScheme.secondary
        isSelected -> MaterialTheme.colorScheme.primary
        isBluetoothAccent -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = stringResource(R.string.output_active),
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun SystemActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun iconForDevice(device: AudioOutputDevice): ImageVector = when (device.kind) {
    OutputKind.SPEAKER -> Icons.Rounded.Speaker
    OutputKind.BLUETOOTH_A2DP, OutputKind.BLE_AUDIO -> Icons.Rounded.BluetoothAudio
    OutputKind.BLE_BROADCAST -> Icons.Rounded.Radio
    OutputKind.WIRED, OutputKind.LINE_OUT -> Icons.Rounded.Headphones
    OutputKind.USB -> Icons.Rounded.Usb
    OutputKind.HEARING_AID -> Icons.Rounded.Hearing
    OutputKind.HDMI -> Icons.Rounded.SettingsInputHdmi
}
