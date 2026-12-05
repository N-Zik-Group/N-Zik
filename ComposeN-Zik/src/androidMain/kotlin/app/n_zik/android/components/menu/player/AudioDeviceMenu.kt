@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.components.menu.player

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.car.app.connection.CarConnection
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.bridge.ActiveDevice
import app.n_zik.android.bridge.AudioOutput
import app.n_zik.android.bridge.BridgeServerController
import app.n_zik.android.components.glass.glassAwareContentSize
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.MenuStyle
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.privacy.JournalPermission
import app.n_zik.android.privacy.PermissionEventKind
import app.n_zik.android.privacy.PermissionFeature
import app.n_zik.android.privacy.PermissionUsageJournal
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.menuStyleKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.setMusicStreamVolumeLevel

/** Adds the connected PC and clears local selections while it holds the output, matching `AudioOutputManager.withBridgePc` (contract §8.5). */

internal fun withBridgePcEntry(
    devices: List<AudioDevice>,
    pc: ActiveDevice?,
    output: AudioOutput,
    fallbackName: String,
): List<AudioDevice> {
    if (pc == null) return devices
    val onPc = output == AudioOutput.PC
    val pcEntry = AudioDevice(
        name = pc.deviceName.ifBlank { fallbackName },
        type = AudioDeviceType.PC,
        isConnected = true,
        isActive = onPc,
    )
    return (if (onPc) devices.map { it.copy(isActive = false) } else devices) + pcEntry
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AudioDeviceMenu(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var audioDevices by remember { mutableStateOf<List<AudioDevice>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var currentVolume by remember {
        mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat())
    }
    var isUserDragging by remember { mutableStateOf(false) }
    var maxVolume by remember { mutableStateOf(audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) }
    val coroutineScope = rememberCoroutineScope()

    fun refreshStreamVolume() {
        currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }

    val binder = LocalPlayerServiceBinder.current
    val service = binder?.service
    var showDevicePopup by remember { mutableStateOf(false) }

    val carConnection = remember { CarConnection(context) }
    val carConnectionType by carConnection.type.observeAsState(CarConnection.CONNECTION_TYPE_NOT_CONNECTED)
    val isCarProjectionActive = carConnectionType == CarConnection.CONNECTION_TYPE_PROJECTION || carConnectionType == CarConnection.CONNECTION_TYPE_NATIVE

    val currentIsCarProjectionActive by rememberUpdatedState(isCarProjectionActive)
    val currentService by rememberUpdatedState(service)
    var deviceRefresh by remember { mutableStateOf<Job?>(null) }

    // PC bridge (contract §8.5): the connected PC is one more output
    val bridgePc by BridgeServerController.activeDevice.collectAsStateWithLifecycle()
    val bridgeOutput by BridgeServerController.audioOutput.collectAsStateWithLifecycle()
    val bridgePcFallbackName = stringResource(R.string.bridge_connected_pc)
    val shownDevices = remember(audioDevices, bridgePc, bridgeOutput, bridgePcFallbackName) {
        withBridgePcEntry(audioDevices, bridgePc, bridgeOutput, bridgePcFallbackName)
    }

    fun confirmOutput(name: String) {
        Toaster.s(context.getString(R.string.common_setting_value_applied, context.getString(R.string.audio_output_title), name))
    }
    fun selectBridgeOutput(output: AudioOutput, name: String) {
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            if (BridgeServerController.selectAudioOutput(output)) confirmOutput(name)
            else Toaster.w(R.string.bridge_audio_output_pc_unavailable)
        }
    }

    fun refreshDevices() {
        val serviceAtRequest = currentService
        val preferredId = serviceAtRequest?.preferredDeviceId
        val carProjection = currentIsCarProjectionActive
        deviceRefresh?.cancel()
        deviceRefresh = coroutineScope.launch {
            val (devices, failure) = withContext(NzikDispatchers.DATA) {
                var loaded: List<AudioDevice>? = null
                var error: String? = null
                loadDevices(context, preferredId, carProjection, onSuccess = { loaded = it }, onError = { error = it })
                loaded to error
            }
            if (currentService !== serviceAtRequest || currentService?.preferredDeviceId != preferredId ||
                currentIsCarProjectionActive != carProjection
            ) return@launch
            if (devices != null) {
                audioDevices = devices
                errorMessage = null
                refreshStreamVolume()
            } else if (isLoading) {
                errorMessage = failure
            }
            isLoading = false
        }
    }

    val bluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        PermissionUsageJournal.result(context, PermissionFeature.AUDIO_DEVICES, Manifest.permission.BLUETOOTH_CONNECT, isGranted)
        if (!isGranted) Toaster.w(R.string.audio_output_bluetooth_permission_description)
        refreshDevices()
    }

    fun selectDevice(device: AudioDevice) {
        if (device.type == AudioDeviceType.PC) {
            selectBridgeOutput(AudioOutput.PC, device.name)
            return
        }
        if (binder?.setPreferredAudioDevice(device.deviceId) != true) {
            refreshDevices()
            if (binder == null || !listenTogetherGuestLock.value) Toaster.w(R.string.audio_output_device_unavailable)
            return
        }
        if (BridgeServerController.audioOutput.value == AudioOutput.PC) selectBridgeOutput(AudioOutput.PHONE, device.name)
        else confirmOutput(device.name)
        refreshDevices()
        coroutineScope.launch {
            repeat(12) {
                delay(250)
                if (!isUserDragging) {
                    refreshStreamVolume()
                }
            }
        }
    }

    LaunchedEffect(service, service?.preferredDeviceId, carConnectionType) {
        refreshDevices()
    }

    DisposableEffect(Unit) {
        val volumeChangeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == "android.media.VOLUME_CHANGED_ACTION") {
                    val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                    if (streamType == AudioManager.STREAM_MUSIC && !isUserDragging) {
                        refreshStreamVolume()
                    }
                }
            }
        }

        val audioDeviceReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refreshDevices()
            }
        }

        context.registerReceiver(
            volumeChangeReceiver,
            IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            context.registerReceiver(
                audioDeviceReceiver,
                IntentFilter().apply {
                    addAction(AudioManager.ACTION_HEADSET_PLUG)
                    addAction(AudioManager.ACTION_HDMI_AUDIO_PLUG)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                    }
                }
            )
        }

        if (!checkBluetoothPermission(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PermissionUsageJournal.record(context, PermissionFeature.AUDIO_DEVICES, JournalPermission.BLUETOOTH, PermissionEventKind.REQUESTED)
                bluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            }
        }

        // Timers below; cancelled in onDispose.
        val timerScope = NzikDispatchers.fireAndForget(NzikDispatchers.UI)

        val audioDeviceCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    refreshDevices()
                }
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                    refreshDevices()
                }
            }
        } else null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && audioDeviceCallback != null) {
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, null) // null = main looper
        }

        val bluetoothReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refreshDevices()
                timerScope.launch { delay(1000); refreshDevices() }
                timerScope.launch { delay(2500); refreshDevices() }
            }
        }

        context.registerReceiver(
            bluetoothReceiver,
            IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            }
        )

        timerScope.launch {
            while (true) {
                delay(30000)
                refreshDevices()
            }
        }

        onDispose {
            timerScope.cancel()
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && audioDeviceCallback != null) {
                    audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
                }
                context.unregisterReceiver(volumeChangeReceiver)
                context.unregisterReceiver(audioDeviceReceiver)
                context.unregisterReceiver(bluetoothReceiver)
            } catch (error: IllegalArgumentException) {
                Timber.tag("AudioDeviceMenu").d("Unable to unregister audio device receiver (%s)", error.javaClass.simpleName)
            }
        }
    }

    val menuStyle by rememberPreference(menuStyleKey, MenuStyle.List)
    Column(modifier = Modifier.glassAwareContentSize()) {
        AudioDeviceMenuOptions(
            menuStyle = menuStyle,
            isLoading = isLoading,
            error = errorMessage,
            shownDevices = shownDevices,
            isCarProjectionActive = isCarProjectionActive,
            currentVolume = currentVolume,
            maxVolume = maxVolume.toFloat(),
            selectDevice = ::selectDevice,
            onRetry = {
                errorMessage = null
                isLoading = true
                refreshDevices()
            },
            onVolumeChange = { newVolume ->
                isUserDragging = true
                audioManager.setMusicStreamVolumeLevel(newVolume, flags = 0)
                refreshStreamVolume()
            },
            onVolumeChangeComplete = {
                isUserDragging = false
                refreshStreamVolume()
                Toaster.done()
            },
        )
    }
}
