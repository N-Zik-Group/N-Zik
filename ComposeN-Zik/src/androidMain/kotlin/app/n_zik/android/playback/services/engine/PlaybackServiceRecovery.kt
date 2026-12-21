package app.n_zik.android.playback.services.engine

import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.streaming.OfflinePlaybackRecovery
import app.n_zik.android.playback.services.streaming.PlaybackSourceSession
import app.n_zik.android.playback.services.streaming.createAudioTransportFactory
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackRefusal
import app.n_zik.android.playback.services.streaming.matchesPlaybackErrorPeriod
import app.n_zik.android.playback.services.streaming.playbackPolicyKey
import app.n_zik.android.playback.services.streaming.playbackTransportLoadFailure
import app.n_zik.android.R
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.diagnostics.PLAYBACK_DIAG_TAG
import app.n_zik.android.playback.services.diagnostics.PlaybackServiceDiagnostics
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.skipMediaOnErrorKey

@UnstableApi
internal fun handleExplicitPlaybackRefusal(
    error: PlaybackException,
    player: Player,
    showWarning: () -> Unit,
): Boolean {
    if (!error.isExplicitPlaybackRefusal()) return false
    showWarning()
    player.pause()
    return true
}

@UnstableApi
internal class PlaybackServiceRecovery(
    private val service: PlayerServiceModern,
) {
    private var connectivityJob: Job? = null
    private val isNetworkAvailable = MutableStateFlow(true)
    val offlinePlaybackRecovery = OfflinePlaybackRecovery()
    val playbackRetry = PlaybackRetry(service.coroutineScope, currentPlayer = { service.player }, currentCache = { service.cache })

    val playbackDiagnosticsListener = PlaybackServiceDiagnostics(
        coroutineScope = service.coroutineScope,
        player = { service.player },
        isNetworkAvailable = { isNetworkAvailable.value },
    )

    var stoppedWhileBuffering: ExoPlayer? = null

    // P16 (2026-10-23): main-thread snapshot of the current item's locality, read by the
    // load-gate lambda (ExoPlayer playback thread, where a player read would throw).
    @Volatile
    var currentMediaIsLocal: Boolean = false

    // A3 (offline audit, 2026-10-22): stale-monitor hole - raw connection failure while the monitor
    // is stale-online; a fresh check decides. Remote media only (local I/O errors keep their path).
    // P16 (2026-10-23): the remote-media check is passed in - the load-gate lambda runs on the
    // ExoPlayer playback thread, where reading the player (currentMediaItem) throws (main-thread-only).
    private fun isStaleMonitorOfflineFailure(exception: Throwable, isRemoteMedia: Boolean): Boolean =
        isRemoteMedia &&
            isRawConnectionFailure(exception) &&
            !isNetworkConnected(service.applicationContext)

    fun onPlayerError(error: PlaybackException, dispatchBaseError: () -> Unit) {
        val errorPeriodUid = (error as? ExoPlaybackException)?.mediaPeriodId?.periodUid
        if (!matchesPlaybackErrorPeriod(service.player, errorPeriodUid)) return
        val transportFailure = error.playbackTransportLoadFailure()
        if (errorPeriodUid == null && transportFailure?.owns(service.player.currentMediaItem) == false) return
        if (!service.player.playWhenReady && stoppedWhileBuffering === service.player && !error.isExplicitPlaybackRefusal()) return

        service.boundaries.trackBoundaryPause.cancel()
        offlinePlaybackRecovery.cancel()
        playbackRetry.cancel()
        dispatchBaseError()

        Timber.tag("PlayerServiceModern").e(
            "onPlayerError code=%s detail=%s", error.errorCodeName, diagnosticExceptionSummary(error),
        )

        if (handleExplicitPlaybackRefusal(error, service.player) {
            Toaster.w(R.string.parental_control_is_enabled)
        }) return
        if (error.isPlaybackCancellation()) return

        val currentMediaId = service.player.currentMediaItem?.mediaId
        val playbackKey = service.player.currentMediaItem?.playbackPolicyKey() ?: currentMediaId

        if (offlinePlaybackRecovery.handleOfflineError(
                error = error,
                currentPlayer = { service.player },
                networkAvailable = { isNetworkAvailable.value },
                networkConnected = { isNetworkConnected(service.applicationContext) },
                staleMonitorOffline = { isStaleMonitorOfflineFailure(error, service.player.currentMediaItem?.isLocal != true) },
                isGuest = { listenTogetherGuestLock.value },
                mediaIsLocal = { currentMediaIsLocal },
                isDestroying = { service.playbackLifecycle.isDestroying },
                retryScope = { CoroutineScope(service.coroutineScope.coroutineContext + NzikDispatchers.UI) },
            )
        ) return

        playbackRetry.handlePlaybackError(
            service.player, service, error, currentMediaId, playbackKey, transportFailure,
        ) { service.preferences.getBoolean(skipMediaOnErrorKey, false) }
    }

    fun maybeRecoverPlaybackError() {
        if (service.player.playerError != null) {
            service.player.prepare()
        }
    }

    fun createMediaSourceFactory(sourceSession: PlaybackSourceSession): MediaSource.Factory {
        return service.createAudioTransportFactory(
            sourceSession,
            PlaybackLoadErrorPolicy(
                onRetryCount = { playbackDiagnosticsListener.diagnosticRetryCount = it },
                onRetryExhausted = playbackRetry::recordExhaustedLoad,
                isNetworkAvailable = { isNetworkAvailable.value },
                isStaleMonitorOfflineFailure = { isStaleMonitorOfflineFailure(it, !currentMediaIsLocal) },
            ),
        )
    }

    fun cancelPendingPlaybackFor(owner: ExoPlayer) {
        if (service.players.currentPlayer != null && service.player === owner) {
            service.boundaries.trackBoundaryPause.cancel()
            offlinePlaybackRecovery.cancel()
        }
    }

    fun cancelDelayedPlaybackRetryFor(owner: ExoPlayer) {
        if (service.players.currentPlayer != null && service.player === owner) playbackRetry.cancel()
    }

    fun observeNetwork() {
        connectivityJob?.cancel()
        connectivityJob = service.coroutineScope.launch {
            NetworkQualityHelper.observeConnection(service).collect { isAvailable ->
                isNetworkAvailable.value = isAvailable
                Timber.tag("PlayerServiceModern").d("network status: $isAvailable")
                // Issue #881 (gh-881): network markers correlate the stall with connectivity loss
                // after the screen off→on cycle (spec S5).
                Timber.tag(PLAYBACK_DIAG_TAG).i("NETWORK_%s", if (isAvailable) "AVAILABLE" else "LOST")
                if (isAvailable) {
                    withContext(NzikDispatchers.UI) {
                        if (!service.playbackLifecycle.isDestroying && service.players.currentPlayer != null && !listenTogetherGuestLock.value) {
                            offlinePlaybackRecovery.recover(service.player)
                        }
                    }
                }
            }
        }
    }
}
