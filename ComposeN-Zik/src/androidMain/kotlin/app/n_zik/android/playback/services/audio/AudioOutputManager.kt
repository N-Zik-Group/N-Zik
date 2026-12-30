package app.n_zik.android.playback.services.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.MediaRoute2Info
import android.media.MediaRouter
import android.media.MediaRouter2
import android.media.RouteDiscoveryPreference
import android.os.Build
import android.view.Choreographer
import androidx.annotation.RequiresApi
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.bridge.ActiveDevice
import app.n_zik.android.bridge.AudioOutput
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.playback.audio.getAudioDeviceIcon
import app.n_zik.android.playback.audio.isBluetoothAudioType

internal data class AudioRouteFallback(val id: Int, val source: String, val fromPlayback: Boolean = false)

/** Used only when neither playback nor the legacy router has identified an active output. */
internal fun selectAudioRouteFallback(
    devices: List<AudioDeviceInfo>,
    isA2dpOn: Boolean,
    isWiredOn: Boolean,
): AudioRouteFallback {
    if (isA2dpOn) {
        devices.firstOrNull { isBluetoothAudioType(it.type) }?.let {
            return AudioRouteFallback(it.id, "Fallback(isA2dpOn)")
        }
    }
    if (isWiredOn) {
        devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }?.let { return AudioRouteFallback(it.id, "Fallback(isWiredOn)") }
    }
    devices.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BUS || it.type == AudioDeviceInfo.TYPE_USB_DEVICE
    }?.let { return AudioRouteFallback(it.id, "Fallback(Bus/USB)") }
    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.let {
        return AudioRouteFallback(it.id, "Fallback(Speaker)")
    }
    return AudioRouteFallback(-1, "none")
}

/** Reports playback outputs and observes hardware, car and Bridge route changes. */
class AudioOutputManager internal constructor(
    context: Context,
    private val audioManager: AudioManager,
    private val carConnectionType: LiveData<Int>?,
) {
    private val context = context.applicationContext

    constructor(context: Context, audioManager: AudioManager) : this(
        context.applicationContext,
        audioManager,
        try {
            CarConnection(context.applicationContext).type
        } catch (e: Exception) {
            Timber.tag("AudioOutputManager").e(e, "Failed to initialize CarConnection")
            null
        },
    )

    data class AudioDevice(
        val id: Int,
        val type: Int,
        val name: String?,
        val isCurrentlyActive: Boolean,
        val isCar: Boolean = false
    ) {
        val icon: Any
            get() = getAudioDeviceIcon(type, name, isCar)
    }

    companion object {
        private val canReadPlaybackDevice by lazy { supportsPlaybackDevice(Build.VERSION.SDK_INT) }

        /** Some Android 10 and 11 vendors expose the public getter before the standard API. */
        internal fun supportsPlaybackDevice(sdk: Int): Boolean {
            if (sdk >= Build.VERSION_CODES.S) return true
            if (sdk < Build.VERSION_CODES.Q) return false
            return try {
                AudioPlaybackConfiguration::class.java.getMethod("getAudioDeviceInfo").returnType == AudioDeviceInfo::class.java
            } catch (_: NoSuchMethodException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }

        /** Bridge contract 8.5 reserves a virtual device ID outside the Android device types. */
        const val TYPE_BRIDGE_PC = -100

        /** Keep exclusive PC activation in sync with the device menu. */
        internal fun withBridgePc(
            devices: List<AudioDevice>,
            pc: ActiveDevice?,
            output: AudioOutput,
            fallbackName: String,
        ): List<AudioDevice> {
            if (pc == null) return devices
            val onPc = output == AudioOutput.PC
            val pcDevice = AudioDevice(
                id = TYPE_BRIDGE_PC,
                type = TYPE_BRIDGE_PC,
                name = pc.deviceName.ifBlank { fallbackName },
                isCurrentlyActive = onPc,
            )
            val phoneDevices = if (onPc) devices.map { it.copy(isCurrentlyActive = false, isCar = false) } else devices
            return (phoneDevices + pcDevice).sortedByDescending { it.isCurrentlyActive }
        }
    }

    private var deviceCallback: AudioDeviceCallback? = null
    private var bridgeScope: CoroutineScope? = null
    private var playbackCallback: AudioManager.AudioPlaybackCallback? = null
    private var mediaRouter2Callback: Any? = null // MediaRouter2.ControllerCallback
    private var carConnectionObserver: Observer<Int>? = null
    private var registrationGeneration = 0L
    private var currentCarConnectionType: Int = try {
        carConnectionType?.value ?: CarConnection.CONNECTION_TYPE_NOT_CONNECTED
    } catch (_: Exception) {
        CarConnection.CONNECTION_TYPE_NOT_CONNECTED
    }

    /** Keeps framework routing authoritative and falls back when no route has been reported. */
    @Suppress("DEPRECATION")
    fun getAvailableDevices(): List<AudioDevice> {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink && it.type != AudioDeviceInfo.TYPE_TELEPHONY }

        val isA2dpOn = audioManager.isBluetoothA2dpOn
        val isWiredOn = audioManager.isWiredHeadsetOn

        val mediaRouter = context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as MediaRouter
        val mediaRouterDeviceType = mediaRouter.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)?.deviceType
        val initial = initialRoute(devices, mediaRouterDeviceType, isA2dpOn, isWiredOn)
        val selected = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            systemRoute(devices, isWiredOn, initial.fromPlayback) ?: initial
        } else initial
        val activeRouteId = selected.id
        val routeSource = selected.source

        Timber.tag("AudioOutputManager").d("getAvailableDevices() - source=$routeSource, mediaRouterLegacyType=$mediaRouterDeviceType, isA2dpOn=$isA2dpOn, isWiredOn=$isWiredOn, activeRouteId=$activeRouteId")

        val isCarProjectionActive = currentCarConnectionType == CarConnection.CONNECTION_TYPE_PROJECTION || currentCarConnectionType == CarConnection.CONNECTION_TYPE_NATIVE

        val phoneDevices = devices.map { device ->
            val isCurrentlyActive = device.id == activeRouteId
            AudioDevice(
                id = device.id,
                type = device.type,
                name = device.productName?.toString(),
                isCurrentlyActive = isCurrentlyActive,
                isCar = isCurrentlyActive && isCarProjectionActive
            )
        }.sortedByDescending { it.isCurrentlyActive }
        return withBridgePc(
            phoneDevices,
            BridgeServerController.activeDevice.value,
            BridgeServerController.audioOutput.value,
            context.getString(R.string.bridge_connected_pc),
        )
    }

    internal fun initialRoute(
        devices: List<AudioDeviceInfo>,
        mediaRouterDeviceType: Int?,
        isA2dpOn: Boolean,
        isWiredOn: Boolean,
    ): AudioRouteFallback = playbackRoute(devices)
        ?: legacyRoute(devices, mediaRouterDeviceType)
        ?: selectAudioRouteFallback(devices, isA2dpOn, isWiredOn)

    // On Q and R the cached capability check above requires an accessible public getter.
    @SuppressLint("NewApi")
    @Suppress("DEPRECATION")
    private fun playbackRoute(devices: List<AudioDeviceInfo>): AudioRouteFallback? {
        if (!canReadPlaybackDevice) return null
        val deviceInfo = runCatching {
            val activeConfig = audioManager.activePlaybackConfigurations.firstOrNull() ?: return null
            activeConfig.audioDeviceInfo
        }.getOrElse { e ->
            Timber.tag("AudioOutputManager").e(e, "Failed to get audioDeviceInfo (vendor framework anomaly)")
            return null
        }
        if (deviceInfo == null) {
            Timber.tag("AudioOutputManager").d("PlaybackConfig present but audioDeviceInfo is null")
            return null
        }
        val device = devices.firstOrNull { it.id == deviceInfo.id } ?: return null
        return AudioRouteFallback(device.id, "PlaybackConfig(type=${deviceInfo.type})", fromPlayback = true)
    }

    private fun legacyRoute(devices: List<AudioDeviceInfo>, type: Int?): AudioRouteFallback? = when (type) {
        MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH ->
            devices.firstOrNull { isBluetoothAudioType(it.type) }?.let { AudioRouteFallback(it.id, "MediaRouterLegacy(BT)") }
        MediaRouter.RouteInfo.DEVICE_TYPE_SPEAKER ->
            devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                ?.let { AudioRouteFallback(it.id, "MediaRouterLegacy(SPEAKER)") }
        else -> null
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun systemRoute(
        devices: List<AudioDeviceInfo>,
        isWiredOn: Boolean,
        fromPlayback: Boolean,
    ): AudioRouteFallback? {
        val mr2 = MediaRouter2.getInstance(context)
        val mr2Route = mr2.systemController.selectedRoutes.firstOrNull()

        val mr2RouteId = mr2Route?.id
        val mr2RouteName = mr2Route?.name?.toString()
        val mr2IsSystem = mr2Route?.isSystemRoute ?: false

        Timber.tag("AudioOutputManager").d("MR2 SystemRoute isSystem=$mr2IsSystem")
        mr2.controllers.forEachIndexed { index, controller ->
            val r = controller.selectedRoutes.firstOrNull()
            Timber.tag("AudioOutputManager").d("MR2 Controller $index - Route isSystem=${r?.isSystemRoute}")
        }

        if (mr2RouteName.isNullOrBlank()) return null
        val match = devices.firstOrNull { it.productName?.toString().equals(mr2RouteName, ignoreCase = true) }
        if (match != null) return AudioRouteFallback(match.id, "MR2(NameMatch=${match.type})")
        val wired = mr2RouteId?.endsWith("WIRED_HEADSET_ROUTE") == true ||
            (isWiredOn && mr2RouteName.contains("casque", ignoreCase = true))
        if (wired) {
            devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            }?.let { return AudioRouteFallback(it.id, "MR2(Wired)") }
        }
        // A generic route name must not override a connected device reported by playback.
        return if (fromPlayback) null else inferSystemRoute(devices, mr2RouteName)
    }

    private fun inferSystemRoute(
        devices: List<AudioDeviceInfo>,
        routeName: String,
    ): AudioRouteFallback? {
        devices.firstOrNull {
            val name = it.productName?.toString().orEmpty()
            name.isNotEmpty() && (routeName.contains(name, ignoreCase = true) || name.contains(routeName, ignoreCase = true))
        }?.let { return AudioRouteFallback(it.id, "MR2(NameMatch=${it.type})") }
        // HyperOS reuses DEFAULT_ROUTE for both the speaker and Bluetooth.
        return devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
        }?.let { AudioRouteFallback(it.id, "MR2(Unmatched->Speaker)") }
    }

    @SuppressLint("NewApi")
    fun registerDeviceChanges(callback: (List<AudioDevice>) -> Unit) {
        unregisterDeviceChanges()
        val generation = registrationGeneration
        val notifyDevicesChanged = {
            if (generation == registrationGeneration) callback(getAvailableDevices())
        }
        deviceCallback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                Timber.tag("AudioOutputManager").d("onAudioDevicesAdded - count=${addedDevices.size}")
                notifyDevicesChanged()
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                Timber.tag("AudioOutputManager").d("AudioOutputManager: onAudioDevicesRemoved - count=${removedDevices.size}")
                notifyDevicesChanged()
            }
        }
        audioManager.registerAudioDeviceCallback(deviceCallback, null) // null = main looper

        // PC bridge: a PC connecting, leaving or taking the output changes the list too
        bridgeScope = NzikDispatchers.fireAndForget(NzikDispatchers.UI).also { scope ->
            scope.launch {
                combine(BridgeServerController.activeDevice, BridgeServerController.audioOutput) { _, _ -> }
                    .drop(1)
                    .collect { notifyDevicesChanged() }
            }
        }

        val observer = Observer<Int> { type ->
            Timber.tag("AudioOutputManager").d("CarConnection type changed: $type")
            currentCarConnectionType = type
            notifyDevicesChanged()
        }
        carConnectionObserver = observer
        try {
            carConnectionType?.observeForever(observer)
        } catch (e: Exception) {
            Timber.tag("AudioOutputManager").e(e, "Failed to observe CarConnection")
        }

        val pbCallback = object : AudioManager.AudioPlaybackCallback(), Choreographer.FrameCallback {
            private var framePending = false
            private var dirty = false

            override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
                if (generation != registrationGeneration) return
                // A single start can send dozens of callbacks. Show the first route immediately
                // and sample the latest hardware state once more if the burst continues.
                if (framePending) {
                    dirty = true
                    return
                }
                framePending = true
                Choreographer.getInstance().postFrameCallback(this)
                Timber.tag("AudioOutputManager").d("onPlaybackConfigChanged - configs=${configs?.size}")
                notifyDevicesChanged()
            }

            override fun doFrame(frameTimeNanos: Long) {
                framePending = false
                if (dirty) {
                    dirty = false
                    notifyDevicesChanged()
                }
            }
        }
        playbackCallback = pbCallback
        audioManager.registerAudioPlaybackCallback(pbCallback, null) // null = main looper

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mr2Callback = object : MediaRouter2.ControllerCallback() {
                override fun onControllerUpdated(controller: MediaRouter2.RoutingController) {
                    Timber.tag("AudioOutputManager").d("onControllerUpdated (MediaRouter2) - selectedRoutes=${controller.selectedRoutes.size}")
                    notifyDevicesChanged()
                }
            }
            mediaRouter2Callback = mr2Callback
            val mr2 = MediaRouter2.getInstance(context)
            mr2.registerControllerCallback(context.mainExecutor, mr2Callback)

            val routeCallback = object : MediaRouter2.RouteCallback() {
                override fun onRoutesAdded(routes: MutableList<MediaRoute2Info>) { notifyDevicesChanged() }
                override fun onRoutesRemoved(routes: MutableList<MediaRoute2Info>) { notifyDevicesChanged() }
                override fun onRoutesChanged(routes: MutableList<MediaRoute2Info>) { notifyDevicesChanged() }
            }
            mediaRouter2RouteCallback = routeCallback
            mr2.registerRouteCallback(
                context.mainExecutor,
                routeCallback,
                RouteDiscoveryPreference.Builder(listOf(MediaRoute2Info.FEATURE_LIVE_AUDIO), true).build()
            )
        }
    }

    private var mediaRouter2RouteCallback: Any? = null

    @SuppressLint("NewApi")
    fun unregisterDeviceChanges() {
        // Invalidate already queued framework events before releasing their registrations.
        registrationGeneration++
        deviceCallback?.let { audioManager.unregisterAudioDeviceCallback(it) }
        deviceCallback = null
        bridgeScope?.cancel()
        bridgeScope = null

        carConnectionObserver?.let {
            try {
                carConnectionType?.removeObserver(it)
            } catch (e: Exception) {
                Timber.tag("AudioOutputManager").e(e, "Failed to remove CarConnection observer")
            }
        }
        carConnectionObserver = null

        (playbackCallback as? Choreographer.FrameCallback)?.let {
            Choreographer.getInstance().removeFrameCallback(it)
        }
        playbackCallback?.let(audioManager::unregisterAudioPlaybackCallback)
        playbackCallback = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mr2 = MediaRouter2.getInstance(context)
            (mediaRouter2Callback as? MediaRouter2.ControllerCallback)?.let {
                mr2.unregisterControllerCallback(it)
            }
            mediaRouter2Callback = null

            (mediaRouter2RouteCallback as? MediaRouter2.RouteCallback)?.let {
                mr2.unregisterRouteCallback(it)
            }
            mediaRouter2RouteCallback = null
        }
    }
}
