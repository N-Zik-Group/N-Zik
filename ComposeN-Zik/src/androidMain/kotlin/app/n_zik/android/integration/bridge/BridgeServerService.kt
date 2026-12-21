package app.n_zik.android.integration.bridge

import app.n_zik.android.integration.bridge.audio.AudioOutputController
import app.n_zik.android.integration.bridge.network.HotspotAddressResolver
import app.n_zik.android.integration.bridge.network.WifiNetworkMonitor

import java.util.Locale
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.n_zik.android.R
import app.n_zik.android.core.notifications.ensureAppNotificationChannel
import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.data.backup.startup.LibraryStartupException
import app.n_zik.android.integration.bridge.audio.PhoneAudioLibrary
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.bridge.command.BinderPhoneQueue
import app.n_zik.android.integration.bridge.command.LateFailureTracker
import app.n_zik.android.bridge.command.ListQueueExecutor
import app.n_zik.android.integration.bridge.command.PlayerCommandExecutor
import app.n_zik.android.integration.bridge.command.PreferencePlayerSettings
import app.n_zik.android.integration.bridge.library.BridgeLibraryObserver
import app.n_zik.android.integration.bridge.library.DatabaseLibraryProvider
import app.n_zik.android.integration.bridge.state.BridgePlayerSource
import app.n_zik.android.integration.bridge.state.BridgeStateHub
import app.n_zik.android.bridge.state.ToastMessage
import app.n_zik.android.design.helpers.toast.ToastRelay
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicReference
import timber.log.Timber

import app.n_zik.android.integration.bridge.server.BridgeAutoStop
import app.n_zik.android.integration.bridge.server.BridgeServerController
import app.n_zik.android.integration.bridge.server.BridgeServerCore
import app.n_zik.android.bridge.settings.BridgeUiSettings
import app.n_zik.android.integration.bridge.state.BridgeState
import app.n_zik.android.bridge.AudioOutput
import app.n_zik.android.bridge.BridgeStopCode

private const val TAG = "BridgeServerService"
internal const val BRIDGE_SERVER_CHANNEL_ID = "bridge_server_channel"
private const val NOTIFICATION_ID_RUNNING = 4201
private const val NOTIFICATION_ID_STOPPED = 4202
private const val WIFI_WAIT_MS = 1_500L
private const val HOTSPOT_POLL_MS = 5_000L

/**
 * Dedicated `dataSync` foreground service hosting the local PC bridge (spine AD-8),
 * independent from the `mediaPlayback` service. Started and stopped by the user; stops
 * cleanly on `onTimeout()` (Android 15+ dataSync budget) and when the Wi-Fi is lost.
 */
class BridgeServerService : Service() {
    private val notificationResources get() = ContextCompat.getContextForLanguage(this).resources

    companion object {
        const val ACTION_START = "app.n_zik.android.bridge.action.START"
        const val ACTION_STOP = "app.n_zik.android.bridge.action.STOP"
        internal const val ACTION_REFRESH_LOCALE = "app.n_zik.android.bridge.action.REFRESH_LOCALE"
    }

    private val scope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)
    private var wifiMonitor: WifiNetworkMonitor? = null
    private var server: BridgeServer? = null
    // Output control of the running server: its fallback runs at stop (contract §6.2)
    private var outputs: AudioOutputController? = null
    // Written on the DATA scope, released from the DATA scope or onDestroy (main thread)
    private val playerSource = AtomicReference<BridgePlayerSource?>(null)

    /** Relays the phone's toasts of the running server to its clients (contract §7.9). */
    @Volatile private var toastListener: ToastRelay.Listener? = null
    private var wifiWatch: Job? = null
    private var autoStopWatch: Job? = null
    private var lifecycleJob: Job? = null
    // Contract §10.3 (since 1.7.3): the library writes and sort-menu edits pushed to the
    // clients; written on the DATA scope, released from the DATA scope or onDestroy (main)
    private var libraryObserver: BridgeLibraryObserver? = null
    // Stops come from the DATA pool (user, Wi-Fi, onTimeout, auto-stop): one at a time
    private val stopMutex = Mutex()

    private val localeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val strings = notificationResources
            val text = when (val state = BridgeServerController.state.value) {
                BridgeState.Starting -> strings.getString(R.string.bridge_server_starting)
                is BridgeState.Running -> strings.getString(R.string.bridge_server_running_address).format(Locale.ROOT, state.ip, state.port)
                else -> return
            }
            notificationManager()?.notify(
                NOTIFICATION_ID_RUNNING,
                buildNotification(strings.getString(R.string.bridge_server), text, ongoing = true),
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        ContextCompat.registerReceiver(
            this, localeReceiver, IntentFilter(ACTION_REFRESH_LOCALE), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                // startForeground must happen right away after startForegroundService()
                startInForeground(notificationResources.getString(R.string.bridge_server_starting))
                if (lifecycleJob?.isActive != true && server == null) {
                    lifecycleJob = scope.launch { startServer() }
                }
            }
            ACTION_STOP -> scope.launch { stopServer(BridgeStopCode.STOP_USER) }
            else -> Timber.tag(TAG).w("Ignoring unknown action ${intent?.action}")
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Timber.tag(TAG).w("dataSync time budget exhausted, stopping the bridge")
        scope.launch { stopServer(BridgeStopCode.TIMEOUT) }
    }

    override fun onDestroy() {
        unregisterReceiver(localeReceiver)
        // Never leave the phone muted without a server
        BridgeServerController.attachOutputs(null)
        BridgeServerController.publishAudioOutput(AudioOutput.PHONE)
        wifiMonitor?.stop()
        libraryObserver?.stop()
        libraryObserver = null
        releasePlayerSource()
        scope.cancel()
        super.onDestroy()
    }

    private suspend fun startServer() {
        try {
            awaitLibraryReady()
        } catch (error: LibraryStartupException) {
            Timber.tag(TAG).e(error, "Library is unavailable for the bridge")
            finish(BridgeState.Failed, notificationResources.getString(R.string.bridge_server_failed))
            return
        }
        BridgeServerController.publish(BridgeState.Starting)
        val monitor = WifiNetworkMonitor(this).also { it.start() }
        wifiMonitor = monitor
        // A joined Wi-Fi network wins; otherwise the phone's own hotspot, never mobile data
        val wifiAddress = withTimeoutOrNull(WIFI_WAIT_MS) { monitor.address.filterNotNull().first() }
        val ipv4 = wifiAddress ?: HotspotAddressResolver.currentAddress()
        val viaHotspot = wifiAddress == null
        if (ipv4 == null) {
            Timber.tag(TAG).i("Neither on Wi-Fi nor sharing a hotspot, bridge not started")
            finish(BridgeState.NotOnWifi, notificationResources.getString(R.string.bridge_server_stopped_wifi))
            return
        }
        val host = ipv4.hostAddress ?: return finish(BridgeState.Failed, notificationResources.getString(R.string.bridge_server_failed))
        BridgeServerController.loadAutoStopSettings(this)
        // One hub, one player source and one command executor per server run: the revision starts again at 0
        val stateHub = BridgeStateHub()
        // Contract §10.3 (since 1.7.3): every library write and songs-sort-menu edit reaches the clients —
        // an `onDestroy` that already ran (the scope cancelled) must not leave the observer running:

        // it holds the process-level write notifier and the prefs listener
        libraryObserver?.stop()
        libraryObserver = if (scope.isActive) BridgeLibraryObserver(this, stateHub, onSongsChanged = { playerSource.get()?.onSongsChanged() }).also { it.start() } else null
        val lateFailures = LateFailureTracker(stateHub)
        val source = BridgePlayerSource(this, stateHub, onPlayerError = lateFailures::onPlayerError).also { it.start() }
        playerSource.getAndSet(source)?.stop()
        // The output control needs the core (active session) and the core its fallback: tied lazily
        lateinit var core: BridgeServerCore
        val audioOutputs = AudioOutputController(
            hub = stateHub,
            player = source,
            hasActiveSession = { core.activeDevice.value != null },
            onOutputChanged = BridgeServerController::publishAudioOutput,
        )
        val executor = PlayerCommandExecutor(
            player = source,
            hub = stateHub,
            lateFailures = lateFailures,
            settings = PreferencePlayerSettings(this),
            guestLocked = { listenTogetherGuestLock.value },
            outputs = audioOutputs,
        )
        val libraryProvider = DatabaseLibraryProvider(this, mediaCacheSpace = source::mediaCacheSpace)
        // Contract §9 (since 1.10.0, `queue.fullList`): whole lists through the phone's own queue entries
        val listExecutor = ListQueueExecutor(
            library = libraryProvider,
            queue = BinderPhoneQueue(this, source::binder),
            hub = stateHub,
            guestLocked = { listenTogetherGuestLock.value },
        )
        // Contract §7.9 (since 1.10.0, `ui.toasts`): the phone's relayed toasts reach the clients
        toastListener?.let(ToastRelay::removeListener)
        toastListener = ToastRelay.Listener { toast ->
            stateHub.broadcast(ToastMessage(toast.key, toast.args, toast.kind.wire, toast.message))
        }.also(ToastRelay::addListener)
        core = BridgeServerController.createCore(
            serverName = Build.MODEL,
            deviceStore = BridgeServerController.loadDeviceStore(this),
            stateHub = stateHub,
            commandExecutor = executor,
            libraryProvider = libraryProvider,
            listCommandExecutor = listExecutor,
            // Contract §10.5 (since 1.10.0, `ui.settings`): read on every request
            uiSettings = { withContext(NzikDispatchers.DATA) { BridgeUiSettings.read(BridgeUiSettings.of(applicationContext.preferences)) } },
            audioLibrary = PhoneAudioLibrary(this),
            onSessionEnded = audioOutputs::fallback,
            // Contract §8.5 (since 1.3): as soon as a session is active, the audio sounds on the PC
            onSessionClaimed = { scope.launch { audioOutputs.select(AudioOutput.PC) } },
        )
        val bridge = BridgeServer(core)
        val port = runCatching { bridge.start(host) }
            .onFailure { Timber.tag(TAG).e(it, "Bridge server failed to start") }
            .getOrNull()
        if (port == null) {
            libraryObserver?.stop()
            libraryObserver = null
            releasePlayerSource()
            return finish(BridgeState.Failed, notificationResources.getString(R.string.bridge_server_failed))
        }
        server = bridge
        outputs = audioOutputs
        BridgeServerController.attachOutputs(audioOutputs)
        BridgeServerController.attachCore(core)
        BridgeServerController.publish(BridgeState.Running(host, port, viaHotspot))
        if (Build.VERSION.SDK_INT >= 37) PermissionUsageJournal.record(this, PermissionFeature.PC_SERVER,
            JournalPermission.LOCAL_NETWORK, PermissionEventKind.USED)
        startInForeground(notificationResources.getString(R.string.bridge_server_running_address).format(Locale.ROOT, host, port))
        // Network lost or address changed: stop without the serverStopped frame (transient for clients)
        wifiWatch = scope.launch {
            if (viaHotspot) {
                // No callback exists for the hotspot address: poll the interfaces instead
                while (HotspotAddressResolver.currentAddress() == ipv4) delay(HOTSPOT_POLL_MS)
            } else {
                monitor.address.drop(1).first { it != ipv4 }
            }
            Timber.tag(TAG).i("Network address changed or lost, stopping the bridge")
            // Separate coroutine: stopServer cancels this watcher, the stop sequence must not be cancelled with it
            scope.launch { stopServer(code = null, expected = bridge) }
        }
        // Contract §11.2: the settings are read live, a change applies to this run at once
        autoStopWatch = scope.launch {
            BridgeAutoStop.awaitExpiry(
                settings = BridgeServerController.autoStopSettings,
                activeDevice = core.activeDevice,
                commandTicks = BridgeServerController.commandTicks,
                now = SystemClock::elapsedRealtime,
            )
            Timber.tag(TAG).i("Auto-stop delay elapsed, stopping the bridge")
            // Separate coroutine: stopServer cancels this watcher, the stop sequence must not be cancelled with it
            scope.launch { stopServer(BridgeStopCode.AUTO_STOP, expected = bridge) }
        }
    }

    /** [expected]: stop only that run; a late stop of an already stopped run does nothing. */
    private suspend fun stopServer(code: BridgeStopCode?, expected: BridgeServer? = null) = stopMutex.withLock {
        if (expected != null && server !== expected) return@withLock
        val bridge = server ?: run {
            // Stop requested while still starting (or already stopped): abort the start
            lifecycleJob?.cancel()
            releasePlayerSource()
            finish(BridgeState.Stopped, null)
            return@withLock
        }
        server = null
        wifiWatch?.cancel()
        autoStopWatch?.cancel()
        BridgeServerController.closePairing()
        BridgeServerController.attachCore(null)
        // No output change from the UI once stopping: the fallback below is the last one
        BridgeServerController.attachOutputs(null)
        BridgeServerController.publish(BridgeState.Stopping)
        bridge.stop(code)
        libraryObserver?.stop()
        libraryObserver = null
        // Contract §6.2: the server stop ends the session, pause then phone (no-op when already done)
        outputs?.let { withContext(NonCancellable) { it.fallback() } }
        outputs = null
        // After the sessions are closed: serverStopped stays the last message they received
        releasePlayerSource()
        val message = when (code) {
            BridgeStopCode.STOP_USER -> notificationResources.getString(R.string.bridge_server_stopped_user)
            BridgeStopCode.AUTO_STOP -> notificationResources.getString(R.string.bridge_server_stopped_auto)
            BridgeStopCode.TIMEOUT -> notificationResources.getString(R.string.bridge_server_stopped_timeout)
            null -> notificationResources.getString(R.string.bridge_server_stopped_wifi)
        }
        finish(if (code == null) BridgeState.NotOnWifi else BridgeState.Stopped, message)
    }

    private fun releasePlayerSource() {
        toastListener?.let(ToastRelay::removeListener)
        toastListener = null
        playerSource.getAndSet(null)?.stop()
    }

    /** Publishes the final [state], posts the "stopped" notification when [message] is set, and ends the service. */
    private fun finish(state: BridgeState, message: String?) {
        BridgeServerController.publishAudioOutput(AudioOutput.PHONE)
        wifiMonitor?.stop()
        wifiMonitor = null
        // No server, no pairing: the code only lives while the server runs (contract §4.1)
        BridgeServerController.closePairing()
        BridgeServerController.publish(state)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        if (message != null) {
            notificationManager()?.notify(NOTIFICATION_ID_STOPPED, buildNotification(notificationResources.getString(R.string.bridge_server_stopped), message, ongoing = false))
        }
        stopSelf()
    }

    private fun startInForeground(text: String) {
        notificationManager()?.cancel(NOTIFICATION_ID_STOPPED)
        val notification = buildNotification(notificationResources.getString(R.string.bridge_server), text, ongoing = true)
        runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID_RUNNING,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
            )
        }.onFailure { Timber.tag(TAG).e(it, "Could not enter the foreground") }
    }

    private fun buildNotification(title: String, text: String, ongoing: Boolean): Notification {
        ensureAppNotificationChannel(this, BRIDGE_SERVER_CHANNEL_ID)
        val builder = NotificationCompat.Builder(this, BRIDGE_SERVER_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
        if (ongoing) {
            val stopIntent = PendingIntent.getService(
                this,
                0,
                Intent(this, BridgeServerService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(R.drawable.close, notificationResources.getString(R.string.bridge_server_stop), stopIntent)
        }
        return builder.build()
    }

    private fun notificationManager(): NotificationManager? = getSystemService(NotificationManager::class.java)
}
