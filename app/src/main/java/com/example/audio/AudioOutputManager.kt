package com.example.audio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Inet4Address
import java.net.NetworkInterface

enum class OutputKind {
    SPEAKER,
    BLUETOOTH_A2DP,
    BLE_AUDIO,
    BLE_BROADCAST,
    WIRED,
    USB,
    HEARING_AID,
    HDMI,
    LINE_OUT,
}

@Immutable
data class AudioOutputDevice(
    val id: Int,
    val label: String,
    val kind: OutputKind,
    val isBluetooth: Boolean,
)

@Immutable
data class AudioOutputState(
    val devices: List<AudioOutputDevice> = emptyList(),
    val selectedDeviceId: Int? = null,
    val activeSummaryLabel: String = "",
    val connectedBluetoothOutputCount: Int = 0,
    val supportsSystemOutputSwitcher: Boolean = false,
    val supportsLeAudioBroadcastSource: Boolean = false,
    val canOpenAudioSharingSettings: Boolean = false,
    val canOpenBluetoothSettings: Boolean = false,
    val needsBluetoothConnectPermission: Boolean = false,
    val localWifiIpAddress: String? = null,
)

class AudioOutputManager(private val context: Context) {

    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    private val connectivityManager = context.getSystemService(ConnectivityManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(AudioOutputState())
    val state: StateFlow<AudioOutputState> = _state.asStateFlow()

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshState()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            val currentSelected = _state.value.selectedDeviceId
            if (currentSelected != null && resolveAudioDeviceInfo(currentSelected) == null) {
                _state.update { it.copy(selectedDeviceId = null) }
            }
            refreshState()
        }
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshNetworkOnly()
        override fun onLost(network: Network) = refreshNetworkOnly()
        override fun onLinkPropertiesChanged(
            network: Network,
            linkProperties: android.net.LinkProperties,
        ) = refreshNetworkOnly()
    }

    private var callbacksRegistered = false

    fun startMonitoring() {
        if (!callbacksRegistered) {
            callbacksRegistered = true
            audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)
            runCatching {
                connectivityManager?.registerDefaultNetworkCallback(networkCallback)
            }
        }
        refreshState()
    }

    fun stopMonitoring() {
        if (callbacksRegistered) {
            callbacksRegistered = false
            runCatching { audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback) }
            runCatching { connectivityManager?.unregisterNetworkCallback(networkCallback) }
        }
    }

    fun markSelectedDevice(deviceId: Int?) {
        _state.update { current ->
            val resolvedId = if (deviceId != null && current.devices.any { it.id == deviceId }) {
                deviceId
            } else {
                null
            }
            current.copy(
                selectedDeviceId = resolvedId,
                activeSummaryLabel = computeSummaryLabel(
                    devices = current.devices,
                    selectedId = resolvedId,
                    btCount = current.connectedBluetoothOutputCount,
                ),
            )
        }
    }

    fun resolveAudioDeviceInfo(deviceId: Int): AudioDeviceInfo? {
        return audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.firstOrNull { it.id == deviceId }
    }

    fun refreshState() {
        val rawDevices = audioManager?.getDevices(AudioManager.GET_DEVICES_OUTPUTS).orEmpty()
        val mapped = mutableListOf<AudioOutputDevice>()
        var hasRegularSpeaker = false

        for (info in rawDevices) {
            val device = mapDevice(info) ?: continue
            if (info.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                hasRegularSpeaker = true
            }
            mapped += device
        }

        // Remove duplicate speaker-safe entry when the main built-in speaker is already listed
        val deduped = if (hasRegularSpeaker) {
            val seenIds = mutableSetOf<Int>()
            mapped.filter { seenIds.add(it.id) }
        } else {
            mapped
        }

        val sorted = deduped.sortedWith(
            compareBy<AudioOutputDevice>(
                { !it.isBluetooth },
                { it.kind != OutputKind.WIRED && it.kind != OutputKind.USB },
                { it.kind != OutputKind.SPEAKER },
                { it.label.lowercase() },
            ),
        )

        val btCount = sorted.count { it.isBluetooth }
        val prevSelected = _state.value.selectedDeviceId
        val validSelected = if (prevSelected != null && sorted.any { it.id == prevSelected }) {
            prevSelected
        } else {
            null
        }

        val supportsSwitcher = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        val needsBtPerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) !=
            PackageManager.PERMISSION_GRANTED
        val supportsBroadcastSource = detectLeAudioBroadcastSource(needsBtPerm)
        val canOpenSharing = supportsBroadcastSource && resolveAudioSharingIntent() != null
        val canOpenBtSettings = resolveBluetoothSettingsIntent() != null
        val localIp = findLocalWifiIpv4Address()

        _state.value = AudioOutputState(
            devices = sorted,
            selectedDeviceId = validSelected,
            activeSummaryLabel = computeSummaryLabel(sorted, validSelected, btCount),
            connectedBluetoothOutputCount = btCount,
            supportsSystemOutputSwitcher = supportsSwitcher,
            supportsLeAudioBroadcastSource = supportsBroadcastSource,
            canOpenAudioSharingSettings = canOpenSharing,
            canOpenBluetoothSettings = canOpenBtSettings,
            needsBluetoothConnectPermission = needsBtPerm && sorted.any { it.isBluetooth },
            localWifiIpAddress = localIp,
        )
    }

    private fun refreshNetworkOnly() {
        val localIp = findLocalWifiIpv4Address()
        _state.update { it.copy(localWifiIpAddress = localIp) }
    }

    fun openSystemOutputSwitcher(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return runCatching {
                MediaRouter2.getInstance(context).showSystemOutputSwitcher()
            }.getOrDefault(false)
        }
        return false
    }

    fun openAudioSharingSettings(): Boolean {
        val intent = resolveAudioSharingIntent() ?: return false
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openBluetoothSettings(): Boolean {
        val intent = resolveBluetoothSettingsIntent() ?: return false
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun resolveBluetoothSettingsIntent(): Intent? {
        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
        return intent.takeIf { it.resolveActivity(context.packageManager) != null }
    }

    private fun resolveAudioSharingIntent(): Intent? {
        val candidates = listOf(
            Intent("android.settings.AUDIO_SHARING_SETTINGS"),
            Intent("android.settings.LE_AUDIO_BROADCAST_SETTINGS"),
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
        )
        return candidates.firstOrNull { it.resolveActivity(context.packageManager) != null }
    }

    @SuppressLint("MissingPermission")
    private fun detectLeAudioBroadcastSource(needsBtPerm: Boolean): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        if (needsBtPerm) return false
        val adapter = bluetoothManager?.adapter ?: return false
        return runCatching {
            adapter.isEnabled &&
                adapter.isLeAudioBroadcastSourceSupported() == BluetoothStatusCodes.FEATURE_SUPPORTED
        }.getOrDefault(false)
    }

    private fun mapDevice(info: AudioDeviceInfo): AudioOutputDevice? {
        val productName = info.productName?.toString()?.trim().orEmpty()
        val deviceModel = Build.MODEL.orEmpty().trim()
        val cleanCustomName = productName.takeIf {
            it.isNotEmpty() && !it.equals(deviceModel, ignoreCase = true)
        }

        val type = info.type
        return when {
            type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioOutputDevice(
                id = info.id,
                label = context.getString(R.string.output_phone_speaker),
                kind = OutputKind.SPEAKER,
                isBluetooth = false,
            )

            type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioOutputDevice(
                id = info.id,
                label = cleanCustomName ?: context.getString(R.string.output_bluetooth_generic),
                kind = OutputKind.BLUETOOTH_A2DP,
                isBluetooth = true,
            )

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) ->
                AudioOutputDevice(
                    id = info.id,
                    label = cleanCustomName ?: context.getString(R.string.output_ble_headset),
                    kind = OutputKind.BLE_AUDIO,
                    isBluetooth = true,
                )

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                type == AudioDeviceInfo.TYPE_BLE_BROADCAST ->
                AudioOutputDevice(
                    id = info.id,
                    label = cleanCustomName ?: context.getString(R.string.output_ble_broadcast),
                    kind = OutputKind.BLE_BROADCAST,
                    isBluetooth = true,
                )

            type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || type == AudioDeviceInfo.TYPE_WIRED_HEADSET ->
                AudioOutputDevice(
                    id = info.id,
                    label = cleanCustomName ?: context.getString(R.string.output_wired_headphones),
                    kind = OutputKind.WIRED,
                    isBluetooth = false,
                )

            type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET ->
                AudioOutputDevice(
                    id = info.id,
                    label = cleanCustomName ?: context.getString(R.string.output_usb_audio),
                    kind = OutputKind.USB,
                    isBluetooth = false,
                )

            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && type == AudioDeviceInfo.TYPE_HEARING_AID ->
                AudioOutputDevice(
                    id = info.id,
                    label = cleanCustomName ?: context.getString(R.string.output_hearing_aid),
                    kind = OutputKind.HEARING_AID,
                    isBluetooth = true,
                )

            type == AudioDeviceInfo.TYPE_HDMI ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && type == AudioDeviceInfo.TYPE_HDMI_ARC) ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && type == AudioDeviceInfo.TYPE_HDMI_EARC) ->
                AudioOutputDevice(
                    id = info.id,
                    label = cleanCustomName ?: context.getString(R.string.output_hdmi),
                    kind = OutputKind.HDMI,
                    isBluetooth = false,
                )

            type == AudioDeviceInfo.TYPE_LINE_ANALOG || type == AudioDeviceInfo.TYPE_LINE_DIGITAL ->
                AudioOutputDevice(
                    id = info.id,
                    label = cleanCustomName ?: context.getString(R.string.output_line_out),
                    kind = OutputKind.LINE_OUT,
                    isBluetooth = false,
                )

            else -> null
        }
    }

    private fun computeSummaryLabel(
        devices: List<AudioOutputDevice>,
        selectedId: Int?,
        btCount: Int,
    ): String {
        if (selectedId != null) {
            devices.firstOrNull { it.id == selectedId }?.let { return it.label }
        }
        if (btCount >= 2) {
            return context.getString(R.string.output_dual_bt_badge, btCount)
        }
        val preferredAuto = devices.firstOrNull { it.isBluetooth }
            ?: devices.firstOrNull { it.kind == OutputKind.WIRED || it.kind == OutputKind.USB }
            ?: devices.firstOrNull { it.kind == OutputKind.SPEAKER }
        return preferredAuto?.label ?: context.getString(R.string.output_system_default)
    }

    private fun findLocalWifiIpv4Address(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            val candidates = mutableListOf<Pair<Int, String>>()

            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback || iface.isVirtual) continue
                val name = iface.name.orEmpty().lowercase()
                val priority = when {
                    name.startsWith("wlan") -> 1
                    name.startsWith("ap") || name.startsWith("softap") || name.startsWith("swlan") -> 0
                    name.startsWith("eth") || name.startsWith("rndis") -> 2
                    else -> 3
                }
                for (addr in iface.inetAddresses.toList()) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        candidates += priority to ip
                    }
                }
            }
            candidates.minByOrNull { it.first }?.second
        }.getOrNull()
    }
}
