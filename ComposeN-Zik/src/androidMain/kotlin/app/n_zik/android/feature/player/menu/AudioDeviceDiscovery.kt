package app.n_zik.android.feature.player.menu

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.playback.audio.isBluetoothAudioType

@Immutable
data class AudioDevice(
    val name: String,
    val type: AudioDeviceType,
    val isConnected: Boolean,
    val isActive: Boolean = false,
    val batteryLevel: Int? = null,
    val deviceId: Int? = null,
    val isCar: Boolean = false,
    val hardwareType: Int = -1
)

enum class AudioDeviceType {
    BLUETOOTH,
    WIRED_HEADPHONES,
    PHONE_SPEAKER,
    EXTERNAL_SPEAKER,
    USB_HEADSET,
    HDMI,
    /** Connected PC of the PC bridge: a virtual output (contract §8.5). */
    PC,
}

/** Scope paired-device names to one scan and stop as soon as every output is matched. */
internal fun <T> matchPairedOutputs(
    outputs: Set<String>,
    permitted: () -> Boolean,
    paired: () -> Set<T>?,
    nameOf: (T) -> String?,
): Map<String, T> {
    if (outputs.isEmpty() || !permitted()) return emptyMap()
    return try {
        val matches = mutableMapOf<String, T>()
        for (device in paired() ?: return emptyMap()) {
            val name = nameOf(device) ?: continue
            if (name in outputs && name !in matches) matches[name] = device
            if (matches.size == outputs.size) break
        }
        matches
    } catch (_: SecurityException) {
        Timber.tag("AudioDeviceMenu").w("Bluetooth device access revoked")
        // Permission may be revoked between enumeration and the device name read.
        emptyMap()
    }
}

@SuppressLint("MissingPermission")
private fun pairedOutputs(context: Context, outputs: Array<AudioDeviceInfo>): Map<String, BluetoothDevice> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyMap()
    val names = mutableSetOf<String>()
    for (device in outputs) {
        if (isBluetoothAudioType(device.type)) device.productName?.toString()?.let { names.add(it) }
    }
    return matchPairedOutputs(
        names,
        permitted = { checkBluetoothPermission(context) },
        paired = {
            val manager = context.getSystemService(BluetoothManager::class.java)
            manager?.adapter?.bondedDevices?.also {
                PermissionUsageJournal.record(
                    context, PermissionFeature.AUDIO_DEVICES, JournalPermission.BLUETOOTH, PermissionEventKind.USED,
                )
            }
        },
        nameOf = { it.name },
    )
}

/** Enumerates outputs, including Bluetooth details. Call on a data dispatcher. */
internal fun loadDevices(
    context: Context,
    preferredDeviceId: Int?,
    isCarProjectionActive: Boolean,
    onSuccess: (List<AudioDevice>) -> Unit,
    onError: (String) -> Unit
) {
    try {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val devices = mutableListOf<AudioDevice>()

        val audioDevices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

        val paired = try {
            pairedOutputs(context, audioDevices)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("AudioDeviceMenu").w("Bluetooth discovery unavailable: %s", error.javaClass.simpleName)
            // A missing or unavailable Bluetooth service must not hide other outputs.
            emptyMap()
        }
        audioDevices.forEach { deviceInfo ->
            val device = if (isBluetoothAudioType(deviceInfo.type)) {
                val productName = deviceInfo.productName?.toString()
                val btDevice = productName?.let { paired[it] }
                val customName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && btDevice != null &&
                    checkBluetoothPermission(context)
                ) {
                    try {
                        @SuppressLint("MissingPermission")
                        val alias = btDevice.alias
                        alias?.takeIf(String::isNotBlank)
                    } catch (_: SecurityException) {
                        Timber.tag("AudioDeviceMenu").w("Bluetooth alias access revoked")
                        null
                    }
                } else null
                val batteryLevel = if (btDevice != null && checkBluetoothPermission(context)) {
                    try {
                        BluetoothDevice::class.java.getMethod("getBatteryLevel").invoke(btDevice) as? Int
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        Timber.tag("AudioDeviceMenu").w("Bluetooth battery unavailable: %s", error.javaClass.simpleName)
                        null
                    }
                } else null

                AudioDevice(
                    name = customName ?: productName?.takeIf(String::isNotBlank)
                        ?: context.getString(R.string.audio_output_bluetooth_device_label),
                    type = AudioDeviceType.BLUETOOTH,
                    isConnected = true,
                    isActive = false,
                    batteryLevel = batteryLevel?.takeIf { it in 0..100 },
                    deviceId = deviceInfo.id,
                    hardwareType = deviceInfo.type
                )
            } else when (deviceInfo.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> {
                    AudioDevice(
                        name = context.getString(R.string.audio_output_wired_headphones_label),
                        type = AudioDeviceType.WIRED_HEADPHONES,
                        isConnected = true,
                        isActive = false,
                        deviceId = deviceInfo.id,
                        hardwareType = deviceInfo.type
                    )
                }
                AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> {
                    AudioDevice(
                        name = deviceInfo.productName?.toString() ?: context.getString(R.string.audio_output_usb_audio_label),
                        type = AudioDeviceType.USB_HEADSET,
                        isConnected = true,
                        isActive = false,
                        deviceId = deviceInfo.id,
                        hardwareType = deviceInfo.type
                    )
                }
                AudioDeviceInfo.TYPE_BUS -> AudioDevice(
                    name = deviceInfo.productName?.toString()?.takeIf(String::isNotBlank)
                        ?: context.getString(R.string.audio_output_external_speaker_label),
                    type = AudioDeviceType.EXTERNAL_SPEAKER,
                    isConnected = true,
                    deviceId = deviceInfo.id,
                    hardwareType = deviceInfo.type,
                )
                AudioDeviceInfo.TYPE_HDMI -> {
                    AudioDevice(
                        name = "HDMI",
                        type = AudioDeviceType.HDMI,
                        isConnected = true,
                        isActive = false,
                        deviceId = deviceInfo.id,
                        hardwareType = deviceInfo.type
                    )
                }
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> {
                    AudioDevice(
                        name = context.getString(R.string.audio_output_phone_speaker_label),
                        type = AudioDeviceType.PHONE_SPEAKER,
                        isConnected = true,
                        isActive = false,
                        deviceId = deviceInfo.id,
                        hardwareType = deviceInfo.type
                    )
                }
                else -> null
            }
            device?.let { devices.add(it) }
        }

        val activeDevice = determineActiveDevice(audioManager, audioDevices, preferredDeviceId)
        val updatedDevices = devices.map { device ->
            val isActive = device.deviceId == activeDevice?.id
            val isCar = isActive && isCarProjectionActive
            val displayName = when {
                isCar -> context.getString(R.string.automotive_title)
                device.type == AudioDeviceType.PHONE_SPEAKER -> context.getString(R.string.audio_output_this_phone_label)
                else -> device.name
            }

            device.copy(
                name = displayName,
                isActive = isActive,
                isCar = isCar,
                batteryLevel = if (isCar) null else device.batteryLevel
            )
        }

        val sortedDevices = updatedDevices.sortedWith(
            compareBy<AudioDevice> {
                when (it.type) {
                    AudioDeviceType.PHONE_SPEAKER -> 0
                    AudioDeviceType.WIRED_HEADPHONES -> 1
                    AudioDeviceType.USB_HEADSET -> 2
                    AudioDeviceType.BLUETOOTH -> 3
                    else -> 4
                }
            }
            .thenBy { it.isCar } // Show phone outputs before Android Auto.
            .thenByDescending { it.isActive }
            .thenBy { it.name }
        )

        onSuccess(sortedDevices.distinctBy { it.deviceId })
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Timber.tag("AudioDeviceMenu").w("Failed to load audio devices: %s", e.javaClass.simpleName)
        onError(context.getString(R.string.audio_output_devices_unavailable))
    }
}

private fun determineActiveDevice(
    audioManager: AudioManager,
    audioDevices: Array<AudioDeviceInfo>,
    preferredDeviceId: Int?
): AudioDeviceInfo? {
    if (preferredDeviceId != null) {
        val preferred = audioDevices.find { it.id == preferredDeviceId }
        if (preferred != null) return preferred
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val activeConfig = audioManager.activePlaybackConfigurations.firstOrNull()
        val activeDeviceInfo = activeConfig?.audioDeviceInfo
        if (activeDeviceInfo != null) {
            val matched = audioDevices.find { it.id == activeDeviceInfo.id }
            if (matched != null) return matched
        }
    }

    return when {
        audioDevices.any { isBluetoothAudioType(it.type) } ->
            audioDevices.find { isBluetoothAudioType(it.type) }
        audioDevices.any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
        } ->
            audioDevices.find {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                        it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
            }
        else -> audioDevices.find { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
    }
}

internal fun checkBluetoothPermission(context: Context): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.BLUETOOTH_CONNECT
    ) == PackageManager.PERMISSION_GRANTED
} else true
