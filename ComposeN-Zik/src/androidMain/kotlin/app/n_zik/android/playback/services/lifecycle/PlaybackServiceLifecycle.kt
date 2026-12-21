package app.n_zik.android.playback.services.lifecycle

import android.app.Service.START_NOT_STICKY
import android.app.Service.START_STICKY
import android.content.Intent
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.MainApplication
import app.n_zik.android.awaitLibraryReady
import app.n_zik.android.data.backup.startup.LibraryStartupException
import app.n_zik.android.data.backup.startup.LibraryStartupState
import app.n_zik.android.data.backup.startup.isLibraryReady
import app.n_zik.android.data.settings.closebackgroundPlayerKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.queueLoopTypeKey
import app.n_zik.android.data.settings.skipSilenceKey
import app.n_zik.android.data.downloads.services.MyDownloadService
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.feature.player.options.QueueLoopType
import app.n_zik.android.app.intents.entry.broadcastPendingIntent
import app.n_zik.android.app.intents.entry.intent
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.notifications.PlaybackStartupNotification
import app.n_zik.android.playback.utils.NZikRadio
import app.n_zik.android.data.recommendations.QuickPicksRepository
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.integration.widgets.MusicWidgetReceiver
import app.n_zik.android.integration.widgets.TurntableWidgetReceiver

@UnstableApi
internal class PlaybackServiceLifecycle(
    private val service: PlayerServiceModern,
    private val setNotificationProvider: () -> Unit,
) {
    val playbackReady = CompletableDeferred<Unit>()
    val destructionCompleted = CompletableDeferred<Unit>()
    val destructionStarted = CompletableDeferred<Unit>()
    var isDestroying = false
        private set
    var playbackInitializationStarted = false
        private set
    private data class PendingPlaybackStart(val intent: Intent?, val flags: Int, val id: Int)
    private val pendingPlaybackStarts = ArrayDeque<PendingPlaybackStart>()
    val startupNotification = PlaybackStartupNotification(PlayerServiceModern.NotificationChannelId)
    private var guestLockObserverJob: Job? = null
    private var radioStateObserverJob: Job? = null

    fun create(dispatchStart: (Intent?, Int, Int) -> Int) {
        if (service.isLibraryReady()) {
            initializePlayback()
            return
        }
        service.coroutineScope.launch(NzikDispatchers.UI) {
            try {
                service.awaitLibraryReady()
            } catch (error: LibraryStartupException) {
                Timber.tag("PlayerServiceModern").e(error, "Library is unavailable for playback")
                val startup = (service.application as? MainApplication)?.libraryStartup
                if (startup == null) {
                    startupNotification.remove(service)
                    playbackReady.completeExceptionally(error)
                    service.stopSelf()
                    return@launch
                }
                // A bound controller can keep this service alive through a recovery retry.
                startup.state.first { state ->
                    if (state is LibraryStartupState.Failed) startupNotification.remove(service)
                    state == LibraryStartupState.Ready
                }
            }
            if (!playbackInitializationStarted) initializePlaybackAndReplay(dispatchStart)
        }
    }


    fun initializeIfReady(dispatchStart: (Intent?, Int, Int) -> Int) {
        if (!playbackInitializationStarted && service.isLibraryReady()) {
            initializePlaybackAndReplay(dispatchStart)
        }
    }

    private fun initializePlaybackAndReplay(dispatchStart: (Intent?, Int, Int) -> Int) {
        initializePlayback()
        while (pendingPlaybackStarts.isNotEmpty()) {
            val pending = pendingPlaybackStarts.removeFirst()
            dispatchStart(pending.intent, pending.flags, pending.id)
        }
        startupNotification.scheduleRemoval(service, service.coroutineScope)
    }

    fun start(intent: Intent?, flags: Int, startId: Int, dispatchStart: (Intent?, Int, Int) -> Int): Int {
        if (!playbackInitializationStarted) {
            if (service.isLibraryReady()) {
                initializePlaybackAndReplay(dispatchStart)
            } else {
                pendingPlaybackStarts.addLast(PendingPlaybackStart(intent, flags, startId))
                if (intent?.action == Intent.ACTION_MEDIA_BUTTON) {
                    startupNotification.show(service)
                    val startup = (service.application as? MainApplication)?.libraryStartup
                    if (startup?.state?.value is LibraryStartupState.Failed) startup.start()
                }
                // Re-delivering an already replayed play/pause toggle could reverse its action.
                return START_STICKY
            }
        }
        return dispatchStart(intent, flags, startId)
    }

    fun taskRemoved() {
        if (!playbackInitializationStarted) return
        val closePlayer = service.preferences.getBoolean(closebackgroundPlayerKey, false)
        if (closePlayer) {
            service.broadcastPendingIntent<PlayerServiceModern.NotificationDismissReceiver>().send()
            service.stopService(service.intent<MyDownloadService>())
            service.stopService(service.intent<PlayerServiceModern>())
            service.onDestroy()
        }
    }

    @kotlin.OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    fun initializePlayback() {
        playbackInitializationStarted = true
        PlayerServiceModern.isRunning = true
        service.notifications.initializeProvider()
        service.recovery.observeNetwork()
        setNotificationProvider()
        service.widgets.initializeBitmapProvider()
        service.preferencesOwner.registerProfileListeners()
        service.session.registerRewindListener()
        service.preferencesOwner.readInitialSettings()
        service.storage.initialize()
        service.players.initializePlayer()
        service.players.initializeGuard()
        service.session.initialize()
        service.player.skipSilenceEnabled = service.preferences.getBoolean(skipSilenceKey, false)
        service.player.addListener(service)
        service.player.addListener(service.recovery.playbackDiagnosticsListener)
        service.player.repeatMode = service.preferences.getEnum(queueLoopTypeKey, QueueLoopType.Default).type
        service.boundaries.refreshTrackBoundaryPause()
        service.preferencesOwner.applyPlaybackTuning(service.preferences)
        service.addSession(service.session.mediaSession)
        service.routes.registerAudioVolume()
        MyDownloadHelper.getDownloadManager(service)
        service.notifications.prepareActionReceiver()
        observeGuestLock()
        QuickPicksRepository.refreshIfNeeded(service.binder)
        service.nzikRadio = NZikRadio(service, service.binder, service.coroutineScope) { indices ->
            service.player.setShuffleOrder(DefaultShuffleOrder(indices, System.currentTimeMillis()))
        }
        observeRadioState()
        service.notifications.registerActionReceiver()
        service.routes.registerNoisyReceiver()
        service.routes.observeCarConnection()
        service.routes.registerScreenStateReceiver()
        service.notifications.observeNotificationState()
        service.preferencesOwner.maybeRestorePlayerQueue()
        service.routes.maybeResumePlaybackWhenDeviceConnected()
        service.audioEffects.maybeBassBoost()
        service.audioEffects.maybeReverb()
        service.preferencesOwner.schedulePeriodicQueueSave()
        service.events.discordPresence.updateManager()
        service.events.lastFmScrobbling.configure()
        service.preferencesOwner.registerEncryptedListener()
        playbackReady.complete(Unit)
    }

    private fun observeGuestLock() {
        guestLockObserverJob?.cancel()
        guestLockObserverJob = service.coroutineScope.launch(NzikDispatchers.UI) {
            snapshotFlow { listenTogetherGuestLock.value }
                .distinctUntilChanged()
                .collect { guestLocked ->
                    if (guestLocked) {
                        service.boundaries.trackBoundaryPause.cancel()
                        service.recovery.offlinePlaybackRecovery.cancel()
                        service.recovery.playbackRetry.cancel()
                    }
                    service.boundaries.refreshTrackBoundaryPause()
                    service.preparation.scheduleCrossfade()
                    service.notifications.updateDefaultNotification()
                    service.players.guestGuardPlayer.announceAvailableCommandsChanged()
                }
        }
    }

    private fun observeRadioState() {
        radioStateObserverJob?.cancel()
        radioStateObserverJob = service.coroutineScope.launch(NzikDispatchers.UI) {
            snapshotFlow { service.nzikRadio.isRadioActive }
                .distinctUntilChanged()
                .collect {
                    service.session.refreshAccessCommands()
                    service.notifications.updateDefaultNotification()
                }
        }
    }

    fun destroy(destroyBase: () -> Unit) {
        service.activePlaybackSources.clear()
        if (isDestroying) return
        isDestroying = true
        QuickPicksRepository.detach(service.binder)
        service.storage.closePromotion()
        service.routes.removeCarConnectionObserver()
        service.boundaries.trackBoundaryPause.cancel()
        service.recovery.offlinePlaybackRecovery.cancel()
        service.recovery.playbackRetry.cancel()
        service.boundaries.cancelMedley()
        service.routes.unregisterDeviceResume()
        pendingPlaybackStarts.clear()
        playbackReady.cancel()
        if (!playbackInitializationStarted) {
            if (service.session.hasSession) service.session.mediaSession.release()
            service.session.mediaLibrarySessionCallback.release()
            service.coroutineScope.cancel()
            destroyBase()
            destructionStarted.complete(Unit)
            destructionCompleted.complete(Unit)
            return
        }
        runCatching { service.preferencesOwner.maybeSavePlayerQueue(finalSnapshot = true) }.onFailure {
            Timber.tag("PlayerServiceModern").e(it, "Failed to capture queue during destruction")
        }
        PlayerServiceModern.isRunning = false
        service.session.cancelPlaybackIdentity()
        service.retiredPlayer.cancelRecovery()
        service.audioEffects.closeAudioEffectSession()
        service.crossfade.cancelCrossfadeAndReset()
        runCatching {
            service.events.discordPresence.stop()
            service.events.lastFmScrobbling.destroy()
            service.session.cancelArtworkObservation()
            service.preferencesOwner.unregisterListeners()
            service.session.unregisterRewindListener()
            service.session.cancelBrowseRefresh()
            service.stopService(service.intent<MyDownloadService>())
            service.session.mediaLibrarySessionCallback.release()
            service.retiredPlayer.releasePlaybackPlayersOnDestroy()
            service.notifications.unregisterActionReceiver()
            service.routes.unregisterReceivers()
            service.loudnessEnhancer?.release()
            service.routes.unregisterAudioVolume()
            service.notifications.clearPublishedNotifications()
            guestLockObserverJob?.cancel()
            guestLockObserverJob = null
            radioStateObserverJob?.cancel()
            radioStateObserverJob = null
            service.notifications.cancelFlash()
            service.recovery.playbackDiagnosticsListener.stopStallWatchdogSampling()
            service.coroutineScope.cancel()
        }.onFailure {
            Timber.tag("PlayerServiceModern").e("Failed onDestroy " + it.stackTraceToString())
        }
        // Teardown must also run when an unrelated, partially initialized dependency failed.
        service.boundaries.sleepTimer.cancel()
        service.retiredPlayer.releasePlaybackPlayersOnDestroy()
        service.coroutineScope.cancel()
        destroyBase()
        val bound = service.storage.detachStreamingCache()
        val cleanup = service.restart.takeCleanup()
        destructionStarted.complete(Unit)
        service.storage.shutdown(bound, cleanup) { destructionCompleted.complete(Unit) }
    }

    fun dispatchPlaybackStart(intent: Intent?, startBase: () -> Int): Int {
        if (intent?.action == MusicWidgetReceiver.ACTION_UPDATE_WIDGET ||
            intent?.action == TurntableWidgetReceiver.ACTION_UPDATE_TURNTABLE_WIDGET
        ) {
            service.widgets.refreshArtworkWidgets()
        }
        return try {
            startBase()
        } catch (e: Exception) {
            Timber.tag("PlayerServiceModern").e(e, "Failed to start service safely (ForegroundServiceStartNotAllowedException)")
            START_NOT_STICKY
        }
    }
}
