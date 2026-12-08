package com.example.audio

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class OutputAudioDevice(
    val id: Int,
    val name: String,
    val address: String,
    val typeLabel: String,
    val isBluetooth: Boolean,
    val deviceInfo: AudioDeviceInfo
)

data class PairedBtDevice(
    val name: String,
    val address: String,
    val isCurrentlyConnected: Boolean
)

data class BluetoothRoutingState(
    val hasBluetoothPermission: Boolean = false,
    val bluetoothEnabled: Boolean = false,
    val connectedOutputs: List<OutputAudioDevice> = emptyList(),
    val pairedBtDevices: List<PairedBtDevice> = emptyList(),
    val selectedDeviceAId: Int? = null,
    val selectedDeviceBId: Int? = null,
    val userSelectedBluetoothA: Boolean = false,
    val dualModeEnabled: Boolean = false,
    val deviceAVolume: Float = 0.95f,
    val deviceBVolume: Float = 0.95f,
    val syncOffsetMs: Int = 0,
    val splitStereoMode: Boolean = false
) {
    val connectedBluetoothOutputs: List<OutputAudioDevice>
        get() = connectedOutputs.filter { it.isBluetooth }

    val deviceA: OutputAudioDevice?
        get() = connectedOutputs.firstOrNull { it.id == selectedDeviceAId }
            ?: connectedBluetoothOutputs.firstOrNull()
            ?: connectedOutputs.firstOrNull()

    val deviceB: OutputAudioDevice?
        get() = connectedOutputs.firstOrNull { it.id == selectedDeviceBId && it.id != deviceA?.id }
            ?: connectedBluetoothOutputs.firstOrNull { it.id != deviceA?.id }

    val isDualHardwareActive: Boolean
        get() = dualModeEnabled && deviceA != null && deviceB != null

    /**
     * Only pin AudioTrack A to a specific AudioDeviceInfo when Dual Mode is active or the user
     * explicitly picked a Bluetooth audio device. Returning null lets Android route through the
     * active system media output (speaker, wired headset, emulator audio bridge, or default BT).
     */
    val effectivePreferredDeviceA: AudioDeviceInfo?
        get() {
            val devA = deviceA ?: return null
            return if ((isDualHardwareActive || userSelectedBluetoothA) && devA.isBluetooth) {
                devA.deviceInfo
            } else {
                null
            }
        }

    val summaryLabel: String
        get() = when {
            isDualHardwareActive -> "Dual BT: ${deviceA!!.name} + ${deviceB!!.name}"
            dualModeEnabled && connectedBluetoothOutputs.size == 1 ->
                "Dual BT Ready • ${connectedBluetoothOutputs.first().name} (Connect 2nd BT)"
            dualModeEnabled -> "Dual BT Mode On (Connect 2 Bluetooth devices)"
            deviceA != null && deviceA!!.isBluetooth -> "Bluetooth: ${deviceA!!.name}"
            else -> deviceA?.name ?: "Phone Speaker"
        }
}

class BluetoothAudioRouter(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager

    private val _state = MutableStateFlow(BluetoothRoutingState())
    val state: StateFlow<BluetoothRoutingState> = _state.asStateFlow()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshDevices()
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(deviceCallback, null)
        refreshDevices()
    }

    fun hasBluetoothPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshDevices() {
        val permitted = hasBluetoothPermission()
        val adapter = bluetoothManager?.adapter
        val btEnabled = try {
            adapter?.isEnabled == true
        } catch (_: SecurityException) {
            false
        }

        val rawOutputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val mappedOutputs = rawOutputs.mapNotNull { info ->
            val (isBt, label) = classifyDevice(info) ?: return@mapNotNull null
            val rawName = info.productName?.toString()?.trim().orEmpty()
            val displayName = when {
                rawName.isNotEmpty() && !rawName.equals(Build.MODEL, ignoreCase = true) -> rawName
                isBt -> "Bluetooth Audio #${info.id}"
                info.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    info.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    info.type == AudioDeviceInfo.TYPE_USB_HEADSET -> "Wired Headphones"
                else -> "Phone Speaker"
            }
            val addr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.address.orEmpty()
            } else {
                ""
            }
            OutputAudioDevice(
                id = info.id,
                name = displayName,
                address = addr,
                typeLabel = label,
                isBluetooth = isBt,
                deviceInfo = info
            )
        }.distinctBy { "${it.name}_${it.isBluetooth}_${it.typeLabel}" }
            .sortedWith(compareByDescending<OutputAudioDevice> { it.isBluetooth }.thenBy { it.id })

        val connectedAddresses = mappedOutputs.mapNotNull { it.address.takeIf(String::isNotBlank) }.toSet()
        val connectedNames = mappedOutputs.map { it.name.lowercase() }.toSet()

        val pairedList = if (permitted && adapter != null && btEnabled) {
            try {
                adapter.bondedDevices.orEmpty()
                    .filter { isAudioBluetoothDevice(it) }
                    .map { device ->
                        val name = device.name ?: "Bluetooth Device"
                        val addr = device.address ?: ""
                        val connected = addr in connectedAddresses || name.lowercase() in connectedNames
                        PairedBtDevice(
                            name = name,
                            address = addr,
                            isCurrentlyConnected = connected
                        )
                    }
                    .sortedByDescending { it.isCurrentlyConnected }
            } catch (_: SecurityException) {
                emptyList()
            }
        } else {
            emptyList()
        }

        _state.update { prev ->
            val btOutputs = mappedOutputs.filter { it.isBluetooth }
            val validA = prev.selectedDeviceAId?.takeIf { id -> mappedOutputs.any { it.id == id } }
                ?: btOutputs.firstOrNull()?.id
                ?: mappedOutputs.firstOrNull()?.id
            val validB = prev.selectedDeviceBId?.takeIf { id ->
                id != validA && mappedOutputs.any { it.id == id }
            } ?: btOutputs.firstOrNull { it.id != validA }?.id

            prev.copy(
                hasBluetoothPermission = permitted,
                bluetoothEnabled = btEnabled,
                connectedOutputs = mappedOutputs,
                pairedBtDevices = pairedList,
                selectedDeviceAId = validA,
                selectedDeviceBId = validB
            )
        }
    }

    fun selectDeviceA(deviceId: Int) {
        _state.update { prev ->
            val nextB = if (prev.selectedDeviceBId == deviceId) prev.selectedDeviceAId else prev.selectedDeviceBId
            val chosenIsBt = prev.connectedOutputs.firstOrNull { it.id == deviceId }?.isBluetooth == true
            prev.copy(
                selectedDeviceAId = deviceId,
                selectedDeviceBId = nextB,
                userSelectedBluetoothA = chosenIsBt
            )
        }
    }

    fun selectDeviceB(deviceId: Int?) {
        _state.update { prev ->
            if (deviceId == prev.selectedDeviceAId) prev
            else prev.copy(selectedDeviceBId = deviceId)
        }
    }

    fun applyPreferences(
        dualEnabled: Boolean,
        volA: Float,
        volB: Float,
        offsetMs: Int,
        splitStereo: Boolean
    ) {
        _state.update {
            it.copy(
                dualModeEnabled = dualEnabled,
                deviceAVolume = volA,
                deviceBVolume = volB,
                syncOffsetMs = offsetMs,
                splitStereoMode = splitStereo
            )
        }
    }

    private fun classifyDevice(info: AudioDeviceInfo): Pair<Boolean, String>? {
        return when (info.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> true to "Bluetooth A2DP"
            AudioDeviceInfo.TYPE_HEARING_AID -> true to "BT Hearing Aid"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> false to "Wired Audio"
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE -> false to "USB Audio"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> false to "Device Speaker"
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (info.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                        info.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
                ) {
                    true to "Bluetooth LE Audio"
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    info.type == AudioDeviceInfo.TYPE_BLE_BROADCAST
                ) {
                    true to "LE Auracast"
                } else {
                    null
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun isAudioBluetoothDevice(device: BluetoothDevice): Boolean {
        val major = device.bluetoothClass?.majorDeviceClass ?: return true
        return major == BluetoothClass.Device.Major.AUDIO_VIDEO ||
            major == BluetoothClass.Device.Major.WEARABLE ||
            major == BluetoothClass.Device.Major.UNCATEGORIZED
    }
}
