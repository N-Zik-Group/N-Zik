package app.n_zik.android.playback.services.audio

import android.annotation.SuppressLint
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.view.Choreographer
import android.content.Context
import android.media.MediaRouter2
import timber.log.Timber
import android.media.MediaRoute2Info
import android.media.AudioPlaybackConfiguration
import android.media.RouteDiscoveryPreference
import android.media.MediaRouter
import androidx.car.app.connection.CarConnection
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import app.n_zik.android.playback.audio.isBluetoothAudioType
import app.n_zik.android.playback.audio.getAudioDeviceIcon
import app.n_zik.android.R
import app.n_zik.android.bridge.ActiveDevice
import app.n_zik.android.bridge.AudioOutput
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.core.coroutines.NzikDispatchers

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
        /** Type of the virtual output "connected PC" of the PC bridge (contract §8.5): outside the `AudioDeviceInfo.TYPE_*` range, also used as its id. */
        const val TYPE_BRIDGE_PC = -100

        /**
         * Adds the connected PC ([pc], `null` when none) to [devices]. While the output is the
         * PC it is the only active device, listed first; [fallbackName] names a PC without one.
         *
         * Counterpart of `withBridgePcEntry` (the device-menu `AudioDevice` model, appended
         * last): the same contract §8.5 rule on two different models — keep both in sync when
         * the rule changes.
         */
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
    private var playbackCallback: Any? = null // AudioManager.AudioPlaybackCallback
    private var mediaRouter2Callback: Any? = null // MediaRouter2.ControllerCallback
    private var carConnectionObserver: Observer<Int>? = null
    private var registrationGeneration = 0L
    private var currentCarConnectionType: Int = try {
        carConnectionType?.value ?: CarConnection.CONNECTION_TYPE_NOT_CONNECTED
    } catch (_: Exception) {
        CarConnection.CONNECTION_TYPE_NOT_CONNECTED
    }

    @SuppressLint("NewApi", "deprecation")
    fun getAvailableDevices(): List<AudioDevice> {
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink && it.type != AudioDeviceInfo.TYPE_TELEPHONY }

        val isA2dpOn = audioManager.isBluetoothA2dpOn
        val isWiredOn = audioManager.isWiredHeadsetOn
        
        var activeRouteId: Int? = null
        var routeSource = "none"

        // Try AudioPlaybackConfiguration (API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val configs = audioManager.activePlaybackConfigurations
            val activeConfig = configs.firstOrNull()
            if (activeConfig != null) {
                val deviceInfo = runCatching { 
                    activeConfig.audioDeviceInfo 
                }.onFailure { e ->
                    Timber.tag("AudioOutputManager").e(e, "Failed to get audioDeviceInfo (vendor framework anomaly)")
                }.getOrNull()
                if (deviceInfo != null) {
                    activeRouteId = devices.firstOrNull { it.id == deviceInfo.id }?.id
                    if (activeRouteId != null) routeSource = "PlaybackConfig(type=${deviceInfo.type})"
                } else {
                    Timber.tag("AudioOutputManager").d("AudioOutputManager: PlaybackConfig present but audioDeviceInfo is null")
                }
            }
        }

        // Fallback to legacy MediaRouter if no active playback.
        val mediaRouter = context.getSystemService(Context.MEDIA_ROUTER_SERVICE) as MediaRouter
        val mediaRouterDeviceType = mediaRouter.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)?.deviceType

        if (activeRouteId == null) {
            when (mediaRouterDeviceType) {
                MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH -> {
                    activeRouteId = devices.firstOrNull { 
                        isBluetoothAudioType(it.type)
                    }?.id
                    if (activeRouteId != null) routeSource = "MediaRouterLegacy(BT)"
                }
                MediaRouter.RouteInfo.DEVICE_TYPE_SPEAKER -> {
                    activeRouteId = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.id
                    if (activeRouteId != null) routeSource = "MediaRouterLegacy(SPEAKER)"
                }
            }
        }

        if (activeRouteId == null) {
            val a2dpId = if (isA2dpOn) devices.firstOrNull { 
                isBluetoothAudioType(it.type)
            }?.id else null
            
            if (a2dpId != null) {
                activeRouteId = a2dpId
                routeSource = "Fallback(isA2dpOn)"
            } else {
                val wiredId = if (isWiredOn) devices.firstOrNull { 
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || 
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || 
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET 
                }?.id else null
                
                if (wiredId != null) {
                    activeRouteId = wiredId
                    routeSource = "Fallback(isWiredOn)"
                } else {
                    val busId = devices.firstOrNull { 
                        it.type == AudioDeviceInfo.TYPE_BUS || 
                        it.type == AudioDeviceInfo.TYPE_USB_DEVICE 
                    }?.id
                    
                    if (busId != null) {
                        activeRouteId = busId
                        routeSource = "Fallback(Bus/USB)"
                    } else {
                        val speakerId = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }?.id
                        if (speakerId != null) {
                            activeRouteId = speakerId
                            routeSource = "Fallback(Speaker)"
                        } else {
                            activeRouteId = -1
                        }
                    }
                }
            }
        }

        var mr2RouteId: String? = null
        var mr2RouteName: String? = null
        var mr2IsSystem = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val mr2 = MediaRouter2.getInstance(context)
            val mr2Route = mr2.systemController.selectedRoutes.firstOrNull()
            
            mr2RouteId = mr2Route?.id
            mr2RouteName = mr2Route?.name?.toString()
            mr2IsSystem = mr2Route?.isSystemRoute ?: false
            
            Timber.tag("AudioOutputManager").d("MR2 SystemRoute id=$mr2RouteId, name=$mr2RouteName, isSystem=$mr2IsSystem")
            mr2.controllers.forEachIndexed { index, controller ->
                val r = controller.selectedRoutes.firstOrNull()
                Timber.tag("AudioOutputManager").d("MR2 Controller $index - Route id=${r?.id}, name=${r?.name}, isSystem=${r?.isSystemRoute}")
            }

            if (mr2RouteName != null) {
                // Try to match the name with connected devices (e.g. Bluetooth device name)
                val match = devices.firstOrNull { 
                    val prodName = it.productName?.toString() ?: ""
                    prodName.isNotEmpty() && (prodName.equals(mr2RouteName, ignoreCase = true) || mr2RouteName.contains(prodName, ignoreCase = true) || prodName.contains(mr2RouteName, ignoreCase = true))
                }
                
                if (match != null) {
                    activeRouteId = match.id
                    routeSource = "MR2(NameMatch=${match.type})"
                } else if (mr2RouteId?.endsWith("WIRED_HEADSET_ROUTE") == true || (isWiredOn && mr2RouteName.contains("casque", ignoreCase = true))) {
                    activeRouteId = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES }?.id
                    if (activeRouteId != null) routeSource = "MR2(Wired)"
                } else {
                    // No match for external device. On HyperOS, DEFAULT_ROUTE is used for both Speaker and BT, but the name changes.
                    // If the name didn't match any connected BT/external device, it's the internal speaker/earpiece.
                    activeRouteId = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER || it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }?.id
                    if (activeRouteId != null) routeSource = "MR2(Unmatched->Speaker)"
                }
            }
        }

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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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
        }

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

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (playbackCallback as? Choreographer.FrameCallback)?.let {
                Choreographer.getInstance().removeFrameCallback(it)
            }
            (playbackCallback as? AudioManager.AudioPlaybackCallback)?.let {
                audioManager.unregisterAudioPlaybackCallback(it)
            }
            playbackCallback = null
        }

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
