@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.feature.player.menu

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
import kotlinx.coroutines.CoroutineScope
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
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.material.surfaces.glassAwareContentSize
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.playback.audio.setMusicStreamVolumeLevel
import app.n_zik.android.playback.services.PlayerServiceModern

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
fun AudioDeviceMenu() {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val state = remember { AudioMenuState(audioManager) }
    val coroutineScope = rememberCoroutineScope()

    val binder = LocalPlayerServiceBinder.current
    val service = binder?.service

    val carConnection = remember { CarConnection(context) }
    val carConnectionType by carConnection.type.observeAsState(CarConnection.CONNECTION_TYPE_NOT_CONNECTED)
    val isCarProjectionActive = carConnectionType == CarConnection.CONNECTION_TYPE_PROJECTION || carConnectionType == CarConnection.CONNECTION_TYPE_NATIVE

    val currentIsCarProjectionActive by rememberUpdatedState(isCarProjectionActive)
    val currentService by rememberUpdatedState(service)
    val refreshDevices = {
        state.refreshDevices(context, coroutineScope, { currentService }, { currentIsCarProjectionActive })
    }

    val audioDevices = state.audioDevices
    val bridgePc by BridgeServerController.activeDevice.collectAsStateWithLifecycle()
    val bridgeOutput by BridgeServerController.audioOutput.collectAsStateWithLifecycle()
    val bridgePcFallbackName = stringResource(R.string.bridge_connected_pc)
    val shownDevices = remember(audioDevices, bridgePc, bridgeOutput, bridgePcFallbackName) {
        withBridgePcEntry(audioDevices, bridgePc, bridgeOutput, bridgePcFallbackName)
    }

    val bluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        PermissionUsageJournal.result(context, PermissionFeature.AUDIO_DEVICES, Manifest.permission.BLUETOOTH_CONNECT, isGranted)
        if (!isGranted) Toaster.w(R.string.audio_output_bluetooth_permission_description)
        refreshDevices()
    }

    LaunchedEffect(service, service?.preferredDeviceId, carConnectionType) {
        refreshDevices()
    }

    AudioMenuReceivers(context, audioManager, state, refreshDevices) {
        bluetoothLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
    }

    val menuStyle by rememberPreference(menuStyleKey, MenuStyle.List)
    Column(modifier = Modifier.glassAwareContentSize()) {
        AudioDeviceMenuOptions(
            menuStyle = menuStyle,
            isLoading = state.isLoading,
            error = state.errorMessage,
            shownDevices = shownDevices,
            isCarProjectionActive = isCarProjectionActive,
            currentVolume = state.currentVolume,
            maxVolume = state.maxVolume.toFloat(),
            selectDevice = { state.selectDevice(context, binder, it, coroutineScope, refreshDevices) },
            onRetry = {
                state.errorMessage = null
                state.isLoading = true
                refreshDevices()
            },
            onVolumeChange = state::changeVolume,
            onVolumeChangeComplete = state::completeVolumeChange,
        )
    }
}

private class AudioMenuState(private val audioManager: AudioManager) {
    var audioDevices by mutableStateOf<List<AudioDevice>>(emptyList())
    var isLoading by mutableStateOf(true)
    var errorMessage by mutableStateOf<String?>(null)
    var currentVolume by mutableFloatStateOf(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat())
    var isUserDragging by mutableStateOf(false)
    var maxVolume by mutableStateOf(audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
    private var deviceRefresh: Job? = null

    fun refreshStreamVolume() {
        currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
        maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }

    fun changeVolume(newVolume: Float) {
        isUserDragging = true
        audioManager.setMusicStreamVolumeLevel(newVolume, flags = 0)
        refreshStreamVolume()
    }

    fun completeVolumeChange() {
        isUserDragging = false
        refreshStreamVolume()
        Toaster.done()
    }

    fun refreshDevices(
        context: Context,
        coroutineScope: CoroutineScope,
        service: () -> PlayerServiceModern?,
        projectionActive: () -> Boolean,
    ) {
        val serviceAtRequest = service()
        val preferredId = serviceAtRequest?.preferredDeviceId
        val carProjection = projectionActive()
        deviceRefresh?.cancel()
        deviceRefresh = coroutineScope.launch {
            val (devices, failure) = withContext(NzikDispatchers.DATA) {
                var loaded: List<AudioDevice>? = null
                var error: String? = null
                loadDevices(context, preferredId, carProjection, onSuccess = { loaded = it }, onError = { error = it })
                loaded to error
            }
            if (service() !== serviceAtRequest || service()?.preferredDeviceId != preferredId ||
                projectionActive() != carProjection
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

    fun selectDevice(
        context: Context,
        binder: PlayerServiceModern.Binder?,
        device: AudioDevice,
        coroutineScope: CoroutineScope,
        refreshDevices: () -> Unit,
    ) {
        if (device.type == AudioDeviceType.PC) {
            context.selectBridgeOutput(AudioOutput.PC, device.name)
            return
        }
        if (binder?.setPreferredAudioDevice(device.deviceId) != true) {
            refreshDevices()
            if (binder == null || !listenTogetherGuestLock.value) Toaster.w(R.string.audio_output_device_unavailable)
            return
        }
        if (BridgeServerController.audioOutput.value == AudioOutput.PC) context.selectBridgeOutput(AudioOutput.PHONE, device.name)
        else context.confirmOutput(device.name)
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
}

private fun Context.confirmOutput(name: String) {
    Toaster.s(getString(R.string.common_setting_value_applied, getString(R.string.audio_output_title), name))
}

private fun Context.selectBridgeOutput(output: AudioOutput, name: String) {
    NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
        if (BridgeServerController.selectAudioOutput(output)) confirmOutput(name)
        else Toaster.w(R.string.bridge_audio_output_pc_unavailable)
    }
}

@Composable
private fun AudioMenuReceivers(
    context: Context,
    audioManager: AudioManager,
    state: AudioMenuState,
    refreshDevices: () -> Unit,
    requestBluetooth: () -> Unit,
) {
    DisposableEffect(Unit) {
        val volumeChangeReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == "android.media.VOLUME_CHANGED_ACTION") {
                    val streamType = intent.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1)
                    if (streamType == AudioManager.STREAM_MUSIC && !state.isUserDragging) {
                        state.refreshStreamVolume()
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

        if (!checkBluetoothPermission(context)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PermissionUsageJournal.record(context, PermissionFeature.AUDIO_DEVICES, JournalPermission.BLUETOOTH, PermissionEventKind.REQUESTED)
                requestBluetooth()
            }
        }

        val timerScope = NzikDispatchers.fireAndForget(NzikDispatchers.UI)

        val audioDeviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                refreshDevices()
            }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
                refreshDevices()
            }
        }

        audioManager.registerAudioDeviceCallback(audioDeviceCallback, null) // null = main looper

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
                audioManager.unregisterAudioDeviceCallback(audioDeviceCallback)
                context.unregisterReceiver(volumeChangeReceiver)
                context.unregisterReceiver(audioDeviceReceiver)
                context.unregisterReceiver(bluetoothReceiver)
            } catch (error: IllegalArgumentException) {
                Timber.tag("AudioDeviceMenu").d("Unable to unregister audio device receiver (%s)", error.javaClass.simpleName)
            }
        }
    }
}
