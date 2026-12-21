package app.n_zik.android.playback.services.transport

import android.content.Context
import android.content.Intent
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.media.AudioManager
import androidx.annotation.MainThread
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.MainActivity
import app.n_zik.android.R
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.manageDownload
import app.n_zik.android.data.settings.options.DurationInMilliseconds
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.audio.AudioOutputSwitch
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.notifications.playbackNotificationDownloadState
import app.n_zik.android.playback.utils.fadeInEffect
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.playback.controls.MenuQueueEdits
import app.n_zik.android.playback.controls.shuffleQueue
import app.n_zik.android.playback.controls.toggleRepeatMode

@UnstableApi
internal class PlaybackServiceCommands(
    private val service: PlayerServiceModern,
) {
    val menuQueueEdits = MenuQueueEdits(
        currentPlayer = { if (service.players.hasGuestGuard && !service.playbackLifecycle.isDestroying) service.players.guestGuardPlayer else null },
        setShuffleOrder = { order -> service.player.setShuffleOrder(DefaultShuffleOrder(order, System.currentTimeMillis())) },
    )

    fun toggleRadio() {
        if (service.radioOrNull == null) return
        if (service.nzikRadio.isRadioActive) {
            service.nzikRadio.stopRadio(showToast = true)
        } else {
            service.player.currentMediaItem?.takeUnless { it.isLocal }?.let { service.binder.startRadio(it, isExplicit = true) }
        }
    }

    fun isRadioRunning(): Boolean = service.radioOrNull != null && service.nzikRadio.isRadioActive

    // Issue #866 (gh-866): discover command button (notification + AA overflow) - routed through
    // the central NZikRadio.toggleDiscover() so its guest-lock and radio/auto-fill precheck
    // (error toast) apply exactly as in-app.
    fun toggleDiscover() {
        if (!NetworkQualityHelper.isNetworkConnected(service)) {
            Toaster.e(R.string.common_error_no_internet)
            return
        }
        if (service.radioOrNull != null) service.nzikRadio.toggleDiscover()
    }

    fun setPreferredAudioDevice(deviceId: Int?, audioOutputSwitch: AudioOutputSwitch): Boolean {
        if (listenTogetherGuestLock.value) {
            service.players.guestGuardPlayer.reportBlockedOp()
            return false
        }
        val manager = service.routes.audioManager ?: (service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager) ?: return false
        val device = deviceId?.let { id ->
            manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id } ?: return false
        }
        if (service.preferredDeviceId == deviceId) return true
        return audioOutputSwitch.apply {
            // Clear the current device to force ExoPlayer to re-evaluate the route.
            service.player.setPreferredAudioDevice(null)
            if (device != null) service.player.setPreferredAudioDevice(device)
            service.preferredDeviceId = deviceId
            true
        }
    }

    /** Pause with a fade, through the guarded facade. */
    @MainThread
    fun gracefulPause() {
        val duration = service.preferences.getEnum( playbackFadeAudioDurationKey, DurationInMilliseconds.Disabled )
        // The fade runs on the guarded facade, not the raw player: the fade uses only
        // play/pause/volume (AD-2 pass-through ops, so host behavior is unchanged), but the
        // facade's pause() is the observation point for the guest's pause intent
        // (onGuestPlayPause → guestPlayPause(false) → guestLocalPause). On the raw player the
        // flag was never set and the host's next PLAY resumed an in-app-paused guest
        // (spec-listen-together-guest-lock-hardening).
        service.players.guestGuardPlayer.pauseWithFade( duration.asMillis )
    }

    /** Resume with a fade, through the guarded facade. */
    @MainThread
    fun gracefulPlay() {
        val duration = service.preferences.getEnum( playbackFadeAudioDurationKey, DurationInMilliseconds.Disabled )
        // Same reason as [gracefulPause]: the facade's play() registers the guest's play
        // intent (onGuestPlayPause → guestPlayPause(true) → requestSync, resync to the host
        // position). Raw player would resume from a stale local position without resync.
        service.players.guestGuardPlayer.fadeInEffect( duration.asMillis )
    }

    fun toggleLike() {
        val mediaItem = service.currentMediaItem.value ?: return

        service.coroutineScope.launch(NzikDispatchers.DATA) {
            YouTubeSync.rotateSongLikeState( service, mediaItem )
        }
    }

    fun toggleDownload() {
        if (!NetworkQualityHelper.isNetworkConnected(service)) return
        val mediaItem = service.currentMediaItem.value?.takeUnless { it.isLocal } ?: return
        val downloadState = playbackNotificationDownloadState(mediaItem)
        manageDownload(
            context = service,
            mediaItem = mediaItem,
            downloadState = downloadState == Download.STATE_COMPLETED
        )
    }

    fun toggleRepeat() {
        // External command (notification / automotive): route through the guarded facade so a
        // Listen Together guest is no-oped + toasted (spine AD-1/AD-2).
        service.players.guestGuardPlayer.toggleRepeatMode()
        service.notifications.updateDefaultNotification()
    }

    fun toggleShuffle() {
        // Dynamic queues need reordering. The guest guard blocks remote guests.
        service.players.guestGuardPlayer.shuffleQueue()
        // A blocked guest command has no successful shuffle to acknowledge.
        if (!listenTogetherGuestLock.value) service.notifications.triggerShuffleOkFlash()
        service.notifications.updateDefaultNotification()
    }

    fun actionSearch() {
        // No FLAG_ACTIVITY_CLEAR_TASK - matches the search shortcut intent: with the singleTask MainActivity, CLEAR_TASK relaunches the task and re-delivers the stale intent, dropping action_search.
        service.startActivity(Intent(service.applicationContext, MainActivity::class.java)
            .setAction(MainActivity.action_search)
            .setFlags(FLAG_ACTIVITY_NEW_TASK))
        Timber.tag("PlayerServiceModern").d("actionSearch")
    }
}
