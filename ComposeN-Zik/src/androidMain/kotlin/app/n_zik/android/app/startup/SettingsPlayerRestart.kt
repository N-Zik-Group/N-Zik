package app.n_zik.android.app.startup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.MainActivity
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.feature.listentogether.session.ListenTogetherManager
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.lifecycle.SettingsRestartPlayback
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

@UnstableApi
internal class SettingsPlayerRestart(
    private val activity: MainActivity,
    private val currentBinder: () -> PlayerServiceModern.Binder?,
    private val isLibraryUiBound: () -> Boolean,
    private val bindLibraryUi: () -> Unit,
    private val unbindLibraryUi: () -> Unit,
) {
    var inProgress by mutableStateOf(false)
    var destructionPending = false
        private set

    fun restart(
        service: PlayerServiceModern.Binder,
        afterPlaybackStops: ((ActiveStreamingCleanup.BoundCache?) -> Unit)?,
        afterServiceDestruction: (suspend () -> Unit)?,
        onComplete: (Boolean) -> Unit,
    ) {
        val owner = profileStorageIdentity(activity, getActiveProfile(activity))
        if (owner == null || inProgress || !isLibraryUiBound() || currentBinder() !== service ||
            activity.lifecycle.currentState == Lifecycle.State.DESTROYED ||
            !service.canRestartFromSettings
        ) {
            onComplete(false)
            return
        }
        val playback = service.captureSettingsRestartPlayback()
        inProgress = true
        activity.lifecycleScope.launch(NzikDispatchers.UI.immediate) {
            var restarted = false
            try {
                restarted = ListenTogetherPlayerBridge.withoutPlayerServiceBinding(
                    onReconnect = { ListenTogetherManager.getInstance()?.requestSync() },
                ) {
                    val destroyed = destroyPlayer(service, owner, afterPlaybackStops, afterServiceDestruction)
                    if (destroyed) {
                        reconnectPlayer(service, owner, playback)
                    } else {
                        Timber.tag("MainActivity").w("Player restart timed out waiting for service destruction")
                        service.cancelSettingsRestartStop()
                        if (activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                            isCurrentProcessStorageProfile(activity, owner)
                        ) {
                            bindLibraryUi()
                        }
                        false
                    }
                }
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
            } catch (error: Exception) {
                Timber.tag("MainActivity").e(error, "Could not restart the player service")
            } finally {
                inProgress = false
                onComplete(restarted)
            }
        }
    }

    private suspend fun destroyPlayer(
        service: PlayerServiceModern.Binder,
        owner: ProfileStorageIdentity,
        afterPlaybackStops: ((ActiveStreamingCleanup.BoundCache?) -> Unit)?,
        afterServiceDestruction: (suspend () -> Unit)?,
    ): Boolean {
        destructionPending = true
        return try {
            service.stopForSettingsRestart(afterPlaybackStops)
            unbindLibraryUi()
            val destructionBegan = withTimeoutOrNull(2_000L) { service.awaitDestructionStarted() } != null
            if (destructionBegan) {
                service.awaitDestruction()
                if (isCurrentProcessStorageProfile(activity, owner)) {
                    try {
                        afterServiceDestruction?.invoke()
                    } catch (cancelled: CancellationException) {
                        currentCoroutineContext().ensureActive()
                        Timber.tag("MainActivity").w(cancelled, "Player restart cleanup was interrupted")
                    } catch (error: Exception) {
                        Timber.tag("MainActivity").w(error, "Player restart cleanup failed")
                    }
                }
            }
            destructionBegan
        } finally {
            destructionPending = false
        }
    }

    private suspend fun reconnectPlayer(
        service: PlayerServiceModern.Binder,
        owner: ProfileStorageIdentity,
        playback: SettingsRestartPlayback?,
    ): Boolean {
        val bindingRequested = activity.lifecycle.withStarted {
            if (!isCurrentProcessStorageProfile(activity, owner)) return@withStarted false
            bindLibraryUi()
            isLibraryUiBound()
        }
        return bindingRequested && withTimeoutOrNull(5_000L) {
            val replacement = snapshotFlow { currentBinder() }.filterNotNull().first { it !== service }
            if (!isCurrentProcessStorageProfile(activity, owner)) return@withTimeoutOrNull false
            if (playback != null) replacement.restoreSettingsRestartPlayback(playback)
            true
        } == true
    }
}
