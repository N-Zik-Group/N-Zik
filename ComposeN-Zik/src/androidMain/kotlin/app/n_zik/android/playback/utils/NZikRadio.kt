package app.n_zik.android.playback.utils

import android.content.Context
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.streaming.isExplicitForPlayback
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.streaming.publishWithCommittedPlaybackMarkers
import app.n_zik.android.data.settings.autoLoadSongsInQueueKey
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.discoverKey
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.playback.controls.mediaItems
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

@OptIn(UnstableApi::class)
class NZikRadio(
    private val context: Context,
    private val binder: PlayerServiceModern.Binder,
    private val coroutineScope: CoroutineScope,
    setShuffleOrder: (IntArray) -> Unit,
) {
    var isRadioActive by mutableStateOf(false)
        private set

    private val refill = RadioRefill(this, context, binder, setShuffleOrder)
    internal val radioFilters: List<Innertube.RadioFilter> get() = refill.radioFilters

    @MainThread
    internal fun selectRadioFilter(id: String) = refill.selectRadioFilter(id)

    private var radioJob: Job? = null
    private var automaticTail: RadioQueueTail? = null
    private var startingRadio = false
    internal val hasActiveRequest: Boolean get() = radioJob?.isActive == true

    // The test dispatcher makes fetches deterministic in NZikRadioTest.
    internal var fetchDispatcher: CoroutineDispatcher = NzikDispatchers.DATA

    private var reminderShown = false

    var isLoading by mutableStateOf(false)
        private set

    val isDiscoverEnabled: Boolean
        get() = context.preferences.getBoolean(discoverKey, false)

    val isAutoFillEnabled: Boolean
        get() = context.preferences.getBoolean(autoLoadSongsInQueueKey, true)

    val radioActionTextRes: Int
        get() = if (isRadioActive) R.string.radio_action_stop else R.string.radio_action_start


    /** Toggles Discover when the active room permits local queue controls. */
    fun toggleDiscover() {
        if (listenTogetherGuestLock.value) {
            ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
            return
        }
        if (!isRadioActive && !isAutoFillEnabled) {
            Toaster.e(R.string.radio_discovery_requires_radio_or_autofill_message)
            return
        }

        val newState = !isDiscoverEnabled
        context.preferences.edit().putBoolean(discoverKey, newState).apply()
        showDiscoverFeedback(newState)
    }

    /** Starts recommendations using the selected item as the seed. */
    @MainThread
    fun startRadio(
        mediaItem: MediaItem,
        append: Boolean = false,
        endpoint: NavigationEndpoint.Endpoint.Watch? = null,
        isExplicit: Boolean = false
    ) {
        if (listenTogetherGuestLock.value) {
            ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
            return
        }
        if (isExplicit && isRadioActive) {
            stopRadio(showToast = true)
            return
        }
        if (mediaItem.isLocal) return
        if (!isParentalControlEnabled()) {
            startAllowedRadio(mediaItem, append, endpoint, isExplicit)
            return
        }

        val player = binder.player
        val occurrence = radioCurrentQueueEntry(player)
        val tail = player.mediaItemCount.takeIf { it > 0 }?.let { radioQueueTail(player, it - 1) }
        val profile = getActiveProfile(context)
        launchRadioRequest { request ->
            fun cancelPendingSeed() {
                if (radioJob === request) request.cancel()
            }
            val listener = object : Player.Listener {
                override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                    if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) cancelPendingSeed()
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = cancelPendingSeed()
            }
            player.addListener(listener)
            try {
                withContext(fetchDispatcher) {
                    publishWithCommittedPlaybackMarkers(listOf(mediaItem.mediaId)) { markers ->
                        if (!ownsRadioRequest(request, profile) ||
                            binder.player !== player || radioCurrentQueueEntry(player) != occurrence ||
                            player.mediaItemCount != (tail?.itemCount ?: 0) ||
                            (tail != null && radioQueueTail(player, tail.entry.index) != tail)
                        ) return@publishWithCommittedPlaybackMarkers false
                        if (isParentalControlEnabled() && isExplicitForPlayback(markers[mediaItem.mediaId], mediaItem) == true) {
                            Toaster.e(R.string.parental_control_is_enabled)
                            return@publishWithCommittedPlaybackMarkers false
                        }
                        radioJob = null
                        isLoading = false
                        startAllowedRadio(mediaItem, append, endpoint, isExplicit)
                        true
                    }
                }
            } finally {
                player.removeListener(listener)
            }
        }
    }

    internal fun isParentalControlEnabled(): Boolean =
        context.preferences.getBoolean(parentalControlEnabledKey, false)

    internal fun ownsRadioRequest(request: Job, profile: String): Boolean =
        radioJob === request && request.isActive && !listenTogetherGuestLock.value &&
            getActiveProfile(context) == profile

    internal fun launchRadioRequest(
        fillTail: RadioQueueTail? = null,
        onFailure: () -> Unit = {},
        onFinished: () -> Unit = {},
        runRequest: suspend (Job) -> Unit,
    ) {
        radioJob?.cancel()
        val pending = coroutineScope.launch(NzikDispatchers.UI.immediate, start = CoroutineStart.LAZY) {
            val request = currentCoroutineContext().job
            try {
                runRequest(request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("NZikRadio").w(error, "Radio request failed")
                if (radioJob === request) onFailure()
            } finally {
                if (radioJob === request) {
                    radioJob = null
                    automaticTail = null
                    isLoading = false
                    if (request.isActive) onFinished()
                }
            }
        }
        automaticTail = fillTail
        radioJob = pending
        isLoading = true
        if (!pending.start() && radioJob === pending) {
            radioJob = null
            automaticTail = null
            isLoading = false
        }
    }

    private fun startAllowedRadio(
        mediaItem: MediaItem,
        append: Boolean,
        endpoint: NavigationEndpoint.Endpoint.Watch?,
        isExplicit: Boolean,
    ) {
        val player = binder.player
        val playlistId = endpoint?.playlistId
        val resume = refill.resumeForStart(mediaItem, playlistId, isExplicit)
        if (isExplicit) {
            if (!isNetworkConnected(context)) {
                Toaster.noInternet()
                return
            }
            stopRadio(showToast = false)
            isRadioActive = true

            if (isDiscoverEnabled) {
                Toaster.i(R.string.radio_discover_started_message)
            } else {
                Toaster.i(R.string.radio_classic_started_message)
            }
        } else {
            stopRadio(showToast = false)
        }

        // Media3 can dispatch playback callbacks synchronously before the requested feed is loaded.
        startingRadio = true
        try {
            if (player.currentMediaItem?.mediaId != mediaItem.mediaId) {
                player.forcePlay(mediaItem)
            } else if (isExplicit && !player.playWhenReady) {
                Util.handlePlayButtonAction(player)
            }
        } finally {
            startingRadio = false
        }

        refill.start(mediaItem, playlistId, append, isExplicit, resume)
    }

    fun stopRadio(showToast: Boolean = false) {
        if (listenTogetherGuestLock.value) {
            ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
            return
        }
        isLoading = false
        isRadioActive = false
        radioJob?.cancel()
        radioJob = null
        automaticTail = null
        refill.stop(showToast)

        if (showToast) {
            Toaster.i(R.string.radio_stopped_message)
        }
    }

    @MainThread
    fun autoFillQueue() = refill.autoFillQueue()

    @MainThread
    internal fun onPlaybackStarted() {
        if (startingRadio) return
        val player = binder.player
        val tail = automaticTail
        if (tail != null && player.playWhenReady && player.mediaItemCount == 1 &&
            !tail.matchesFill(radioQueueTail(player, 0, forFill = true))
        ) {
            // Only supersede automatic work. Explicit radio and parental checks own their requests.
            radioJob?.cancel()
            radioJob = null
            automaticTail = null
            isLoading = false
        }
        refill.onPlaybackStarted()
    }

    @MainThread
    internal fun retrySeedContinuation() = refill.retrySeedContinuation()

    @MainThread
    internal fun retryWhenQueueHasSpace() = refill.retryWhenQueueHasSpace()

    fun showReminderIfNeeded() {
        if (!reminderShown) {
            reminderShown = true

            if (isRadioActive) return

            if (listenTogetherGuestLock.value) return

            if (isDiscoverEnabled) {
                if (isAutoFillEnabled) {
                    Toaster.i(R.string.radio_discovery_active_reminder)
                } else {
                    context.preferences.edit().putBoolean(discoverKey, false).apply()
                }
            }
        }
    }

    internal suspend fun discoverFilter(
        items: List<MediaItem>,
        generated: Boolean,
        append: Boolean,
        replacingFeed: Boolean = false,
        bufferedFinite: Boolean = false,
    ): List<MediaItem> {
        val currentQueueIds = withContext(NzikDispatchers.UI) {
            val player = binder.player
            when {
                bufferedFinite -> emptySet()
                replacingFeed -> (0..player.currentMediaItemIndex).mapTo(HashSet()) { player.getMediaItemAt(it).mediaId }
                generated || append -> player.mediaItems.mapTo(HashSet()) { it.mediaId }
                else -> setOfNotNull(player.currentMediaItem?.mediaId)
            }
        }

        return filterRadioCandidates(
            items,
            currentQueueIds,
            discoverEnabled = { isDiscoverEnabled },
            readPreferences = { context.preferences },
            shuffle = generated,
        )
    }
}

/** Rechecks connectivity after an empty radio fetch. */
internal fun isRadioFetchNetworkFailure(context: Context): Boolean = !isNetworkConnected(context)

internal fun showDiscoverFeedback(enabled: Boolean) {
    Toaster.i(if (enabled) R.string.radio_discovery_enabled_message else R.string.radio_discovery_disabled_message)
}
