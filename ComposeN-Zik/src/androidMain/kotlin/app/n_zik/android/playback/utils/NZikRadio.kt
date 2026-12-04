package app.n_zik.android.playback.utils

import app.n_zik.android.playback.services.isLocal
import android.content.Context
import android.widget.Toast
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import app.n_zik.android.R
import app.n_zik.android.core.database.Database
import app.n_zik.android.playback.services.CommittedExplicitMarker
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isExplicitForPlayback
import app.n_zik.android.playback.services.provisionalExplicitMarker
import app.n_zik.android.playback.services.publishWithCommittedPlaybackMarkers
import app.n_zik.android.playback.services.readCommittedPlaybackMarkers
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.utils.discoverKey
import app.n_zik.android.utils.autoLoadSongsInQueueKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.excludeDislikedSongsKey
import app.n_zik.android.utils.excludeDislikedArtistsKey
import app.n_zik.android.utils.excludeDislikedAlbumsKey
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.enums.DislikeMode
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.requests.nextPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.listentogether.listenTogetherGuestLock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.fastMap
import app.n_zik.android.utils.forcePlay
import app.n_zik.android.utils.mediaItems
import timber.log.Timber

private const val DISCOVER_QUERY_CHUNK_SIZE = 900

@OptIn(UnstableApi::class)
class NZikRadio(
    private val context: Context,
    private val binder: PlayerServiceModern.Binder,
    private val coroutineScope: CoroutineScope,
    private val setShuffleOrder: (IntArray) -> Unit,
) {
    var isRadioActive by mutableStateOf(false)
        private set

    private var radioJob: Job? = null
    private var lastAutoFillTail: QueueTail? = null
    private var previousAutoFillBoundary: QueueEntry? = null

    // Crossfade clones the playlist into a second player, where window UIDs can change.
    private data class QueueEntry(val index: Int, val item: MediaItem)

    private data class QueueTail(
        val entry: QueueEntry,
        val firstItem: MediaItem,
        val itemCount: Int,
        val shuffleEnabled: Boolean,
    )

    private data class AutoFillPosition(val tail: QueueTail, val remaining: Int, val hasPreviousBoundary: Boolean)

    // The test dispatcher makes fetches deterministic in NZikRadioTest.
    internal var fetchDispatcher: CoroutineDispatcher = NzikDispatchers.DATA

    private var reminderShown = false
    
    // Tracks if radio is currently fetching data (to prevent double-fetching)
    var isLoading by mutableStateOf(false)
        private set

    val isDiscoverEnabled: Boolean
        get() = context.preferences.getBoolean(discoverKey, false)

    val isAutoFillEnabled: Boolean
        get() = context.preferences.getBoolean(autoLoadSongsInQueueKey, true)

    val radioActionTextRes: Int
        get() = if (isRadioActive) R.string.radio_action_stop else R.string.radio_action_start


    /**
     * Toggles the discover filter ON/OFF and shows a toast.
     *
     * Guest lock (spec-listen-together-guest-lock-hardening): Discover is a stateful ON/OFF
     * control owned by the host room — a locked guest gets the shared blocked toast and no
     * state change (no preference write, no "Discover ON/OFF" toast).
     */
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
    }

    /**
     * Explicit Radio activation (Toggle)
     *
     * Guest lock (spec-listen-together-guest-lock-hardening): Radio is a stateful ON/OFF
     * control — a locked guest gets the shared blocked toast and nothing else: no
     * `isRadioActive` state change, no "Radio ON/OFF" toast, no `forcePlay`, no fetch/inject.
     * (An already-active radio stays inert while locked: its queue injections are blocked by
     * the central guard.)
     */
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
        val occurrence = currentQueueEntry(player)
        val tail = player.mediaItemCount.takeIf { it > 0 }?.let { queueTail(player, it - 1) }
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
                            binder.player !== player || currentQueueEntry(player) != occurrence ||
                            player.mediaItemCount != (tail?.itemCount ?: 0) ||
                            (tail != null && queueTail(player, tail.entry.index) != tail)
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

    private fun currentQueueEntry(player: Player): QueueEntry? =
        player.currentMediaItem?.let { QueueEntry(player.currentMediaItemIndex, it) }

    private fun queueTail(player: Player, index: Int): QueueTail = QueueTail(
        QueueEntry(index, player.getMediaItemAt(index)),
        player.getMediaItemAt(0),
        player.mediaItemCount,
        player.shuffleModeEnabled,
    )

    private fun isParentalControlEnabled(): Boolean =
        context.preferences.getBoolean(parentalControlEnabledKey, false)

    private fun ownsRadioRequest(request: Job, profile: String): Boolean =
        radioJob === request && request.isActive && !listenTogetherGuestLock.value &&
            getActiveProfile(context) == profile

    private fun launchRadioRequest(
        onFailure: () -> Unit = {},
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
                    isLoading = false
                }
            }
        }
        radioJob = pending
        isLoading = true
        if (!pending.start() && radioJob === pending) {
            radioJob = null
            isLoading = false
        }
    }

    private fun startAllowedRadio(
        mediaItem: MediaItem,
        append: Boolean,
        endpoint: NavigationEndpoint.Endpoint.Watch?,
        isExplicit: Boolean,
    ) {
        if (isExplicit) {
            if (!isNetworkConnected(context)) {
                Toaster.noInternet()
                return
            }
            stopRadio(showToast = false) // Clean state before starting
            isRadioActive = true

            // Toast: Radio ON
            if (isDiscoverEnabled) {
                Toaster.i(R.string.radio_discover_started_message)
            } else {
                Toaster.i(R.string.radio_classic_started_message)
            }
        } else {
            // Implicit start (fetching songs silently for queue/autofill)
            stopRadio(showToast = false)
        }

        val player = binder.player
        if (player.currentMediaItem?.mediaId != mediaItem.mediaId) {
            player.forcePlay(mediaItem)
        } else if (isExplicit && !player.playWhenReady) {
            Util.handlePlayButtonAction(player)
        }

        fetchAndInject(
            mediaItem.mediaId,
            endpoint?.playlistId,
            append,
            isExplicit,
            if (isExplicit) "explicit start" else "implicit start"
        )
    }

    fun stopRadio(showToast: Boolean = false) {
        // Guest lock (spec-listen-together-guest-lock-hardening): stopping the radio flips the
        // host-owned isRadioActive and cancels the radio job — a locked guest gets the shared
//
        // blocked toast and nothing else, same policy as startRadio().
        if (listenTogetherGuestLock.value) {
            ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
            return
        }
        isLoading = false
        isRadioActive = false
        radioJob?.cancel()
        radioJob = null
        lastAutoFillTail = null
        previousAutoFillBoundary = null
        
        if (showToast) {
            Toaster.i(R.string.radio_stopped_message)
        }
    }

    /** Silently extends the queue when at most ten tracks remain in playback order. */
    @MainThread
    fun autoFillQueue() {
        // Guest lock (spec-listen-together-guest-lock-hardening): in a room the host owns the
        // queue. The auto-fill fetch+inject would only be no-op'd by the central guard (a
//
        // throttled "host controls playback" toast + a wasted Innertube fetch and DB insert on
        // every host-side track transition), so skip it entirely while locked.
        val player = binder.player
        if (isLoading || radioJob?.isActive == true) return
        val position = findAutoFillPosition(player) ?: return
        if (position.remaining > 0 && (position.hasPreviousBoundary || position.tail == lastAutoFillTail)) return

        val currentMediaItem = player.currentMediaItem?.takeUnless { it.isLocal } ?: return
        lastAutoFillTail = position.tail
        fetchAndInject(
            currentMediaItem.mediaId,
            initialPlaylistId = null,
            append = true,
            source = "auto-fill",
            autoFillTail = position.tail,
        )
    }

    private fun findAutoFillPosition(player: Player): AutoFillPosition? {
        if (listenTogetherGuestLock.value || (!isRadioActive && !isAutoFillEnabled)) return null
        if (player.repeatMode != Player.REPEAT_MODE_OFF) return null
        val count = player.mediaItemCount
        var index = player.currentMediaItemIndex
        if (index !in 0 until count) return null

        val shuffle = player.shuffleModeEnabled
        if (!shuffle && count - index > AUTO_FILL_REMAINING_TRACKS + 1) return null

        val timeline = player.currentTimeline
        var hasPreviousBoundary = false
        val previousBoundary = previousAutoFillBoundary
        for (remaining in 0..AUTO_FILL_REMAINING_TRACKS) {
            if (previousBoundary != null && index == previousBoundary.index && player.getMediaItemAt(index) == previousBoundary.item) {
                hasPreviousBoundary = true
            }
            val next = if (shuffle) {
                timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
            } else {
                (index + 1).takeIf { it < count } ?: C.INDEX_UNSET
            }
            if (next == C.INDEX_UNSET) {
                return AutoFillPosition(queueTail(player, index), remaining, hasPreviousBoundary)
            }
            index = next
        }
        return null
    }

    fun showReminderIfNeeded() {
        if (!reminderShown) {
            reminderShown = true

            if (isRadioActive) return // No reminder needed if they explicitly started radio

            // Guest lock (spec-listen-together-guest-lock-hardening): the auto-correction below
            // mutates the host-owned Discover setting — no state change (and no toast) for a
//
            // locked guest, same policy as toggleDiscover().
            if (listenTogetherGuestLock.value) return

            if (isDiscoverEnabled) {
                if (isAutoFillEnabled) {
                    Toaster.i(R.string.radio_discovery_active_reminder)
                } else {
                    // Auto-correction: if Discover is ON but AutoFill is OFF and Radio is OFF
                    context.preferences.edit().putBoolean(discoverKey, false).apply()
                }
            }
        }
    }

    private fun fetchAndInject(
        videoId: String,
        initialPlaylistId: String?,
        append: Boolean,
        isExplicit: Boolean = false,
        source: String = "start",
        autoFillTail: QueueTail? = null,
    ) {
        val profile = getActiveProfile(context)
        launchRadioRequest(onFailure = {
            if (autoFillTail != null && lastAutoFillTail == autoFillTail) lastAutoFillTail = null
        }) { request ->
            val (playlistId, mediaItems, filteredItems) = withContext(fetchDispatcher) {
                if (!isNetworkConnected(context)) {
                    Timber.tag("NZikRadio").d("Radio fetch skipped, no network (source=%s, videoId=%s)", source, videoId)
                    return@withContext null
                }
                val playlistId = initialPlaylistId ?: Innertube.nextPage(videoId = videoId)
                    ?.getOrNull()?.itemsPage?.items?.firstOrNull()?.info?.endpoint?.playlistId
                val page = if (playlistId.isNullOrBlank()) Innertube.nextPage(videoId = videoId)
                    else Innertube.nextPage(videoId = videoId, playlistId = playlistId)
                val items = page?.getOrNull()?.itemsPage?.items.orEmpty().map { it.asMediaItem }
                Triple(playlistId, items, if (items.isEmpty()) items else discoverFilter(items))
            } ?: return@launchRadioRequest
            if (!ownsRadioRequest(request, profile)) return@launchRadioRequest
            if (mediaItems.isEmpty()) {
                traceEmptyFetch(videoId, playlistId, isExplicit, source, "the Innertube fetch came back empty")
                return@launchRadioRequest
            }

            val player = binder.player
            val occurrence = currentQueueEntry(player)
            val itemCount = player.mediaItemCount
            val tail = itemCount.takeIf { it > 0 }?.let { queueTail(player, it - 1) }
            fun publish(committed: Map<String, CommittedExplicitMarker>): Boolean {
                if (!ownsRadioRequest(request, profile)) return false
                val allowed = if (isParentalControlEnabled()) {
                    filteredItems.filterNot { isExplicitForPlayback(committed[it.mediaId], it) == true }
                } else filteredItems
                if (allowed.isEmpty()) return true
                if (autoFillTail != null) {
                    if (findAutoFillPosition(binder.player)?.tail != autoFillTail) return false
                    previousAutoFillBoundary = autoFillTail.entry
                } else if (!append && (binder.player !== player || currentQueueEntry(player) != occurrence ||
                        player.mediaItemCount != itemCount || (tail != null && queueTail(player, tail.entry.index) != tail))
                ) return false
                injectIntoPlayer(allowed, append, extendShuffleOrder = autoFillTail != null)
                return false
            }
            val allBlocked = when {
                filteredItems.isEmpty() -> false
                !isParentalControlEnabled() -> publish(emptyMap())
                else -> withContext(fetchDispatcher) {
                    publishWithCommittedPlaybackMarkers(filteredItems.map(MediaItem::mediaId), ::publish)
                }
            }
            if (!ownsRadioRequest(request, profile)) return@launchRadioRequest

            Database.asyncTransaction {
                if (getActiveProfile(context) != profile || FILE_NAME != fileNameForProfile(profile)) return@asyncTransaction
                val latest = readCommittedPlaybackMarkers(mediaItems.map(MediaItem::mediaId))
                for (item in mediaItems) {
                    val wouldClearExplicit = latest[item.mediaId] == CommittedExplicitMarker.Explicit &&
                        item.provisionalExplicitMarker() != true
                    if (wouldClearExplicit) {
                        Database.insertIgnore(
                            item, autoFix = true, preparedArtwork = null, reconcileExistingIdentity = false,
                        )
                    } else {
                        Database.insertIgnore(item)
                    }
                }
            }

            val reason = when {
                filteredItems.isEmpty() -> "the discover/dislike filters removed every song"
                allBlocked -> "parental control removed every song"
                else -> null
            }
            if (reason != null) traceEmptyFetch(videoId, playlistId, isExplicit, source, reason)
        }
    }

    /**
     * Trace policy for an empty radio fetch (issue #880), shared by the pre-filter empty fetch
     * and the list emptied by the discover/dislike filters: a `Timber.tag("NZikRadio")` log
     * (fetch identity + path-aware radio-state claim), the queue left intact, and a toast ONLY
     * for an explicit start — implicit paths (quick picks, search) and [autoFillQueue] stay
     * silent so a repeated empty playlist doesn't spam a toast. A5a (offline audit, 2026-10-22):
     * the explicit-start toast is "No Connection" while offline, else `state_radio_fetch_error`;
     * an offline fetch is skipped up front in [fetchAndInject] (F4), so this offline branch only
     * covers a network drop mid-fetch (the fetch started online; the player may not have
     * errored yet). Auto-fill can retry when a later transition reaches the final track,
     * provided AutoFill is enabled or the radio is still ON. The toast hops to the UI
     * dispatcher (Toaster is @MainThread; the fetch runs on the DATA pool).
     */
    private suspend fun traceEmptyFetch(videoId: String, playlistId: String?, isExplicit: Boolean, source: String, reason: String) {
        val radioOutcome = when (source) {
            "explicit start" ->
                "radio stays ON; auto-fill can retry on the final track"
            "auto-fill" ->
                "silent fetch (no toast), radio unchanged; auto-fill can retry on the final track"
            else ->
                "silent fetch (no toast), the implicit start stopped the radio first; a retry on the final track needs AutoFill enabled"
        }
        Timber.tag("NZikRadio").e(
            "Radio fetch is empty (videoId=%s, playlistId=%s, source=%s): %s — queue left intact, %s",
            videoId,
            playlistId,
            source,
            reason,
            radioOutcome
        )
        if (isExplicit) {
            // A5a (offline audit, 2026-10-22): offline -> "No Connection" (a network problem, not
            // a radio fetch problem). Toaster is @MainThread, so the toast hops to the UI dispatcher.
            withContext(NzikDispatchers.UI) {
                if (isRadioFetchNetworkFailure(context)) Toaster.noInternet()
                else Toaster.e(R.string.radio_fetch_empty_queue_preserved_message)
            }
        }
    }

    private suspend fun discoverFilter(items: List<MediaItem>): List<MediaItem> {
        // Any call to player must happen on Main thread
        val currentQueueIds = withContext(NzikDispatchers.UI) {
            binder.player.mediaItems.fastMap { it.mediaId }
        }

        // Deduplicate
        var filtered = items.filter { it.mediaId !in currentQueueIds }

        // Apply Discover Filter (remove known songs)
        if (isDiscoverEnabled) {
            val knownIds = HashSet<String>()
            val candidateIds = filtered.map { it.mediaId }.distinct()
            for (ids in candidateIds.chunked(DISCOVER_QUERY_CHUNK_SIZE)) {
                knownIds += Database.songPlaylistMapTable.songsInPlaylists(ids).first()
                val remainingIds = ids.filterNot { it in knownIds }
                if (remainingIds.isNotEmpty()) {
                    knownIds += Database.songTable.findLikedIdsDirect(remainingIds)
                }
            }
            filtered = filtered.filterNot { it.mediaId in knownIds }
        }

        // Apply Dislike Filter
        val preferences = context.preferences
        val excludeDislikedSongs = preferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
        if (excludeDislikedSongs.isEnabled) {
            val dislikedSongIds = Database.songTable.getAllDislikedIds()
            if (dislikedSongIds.isNotEmpty()) {
                filtered = filtered.filter { !dislikedSongIds.contains(it.mediaId) }
            }
        }

        val excludeDislikedArtists = preferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
        if (excludeDislikedArtists.isEnabled) {
            val dislikedArtistSongIds = Database.songTable.getSongsByDislikedArtists()
            if (dislikedArtistSongIds.isNotEmpty()) {
                filtered = filtered.filter { !dislikedArtistSongIds.contains(it.mediaId) }
            }
        }

        val excludeDislikedAlbums = preferences.getString(excludeDislikedAlbumsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() } ?: DislikeMode.Enabled
        if (excludeDislikedAlbums.isEnabled) {
            val dislikedAlbumSongIds = Database.songTable.getSongsByDislikedAlbums()
            if (dislikedAlbumSongIds.isNotEmpty()) {
                filtered = filtered.filter { !dislikedAlbumSongIds.contains(it.mediaId) }
            }
        }

        return Shuffler.shuffle(filtered)
    }

    @MainThread
    private fun injectIntoPlayer(items: List<MediaItem>, append: Boolean, extendShuffleOrder: Boolean) {
        // Issue #880: nothing to inject -> the remaining queue must be left intact (no trim, no
        // injection). The trace (Timber log, toast for explicit starts) happens in
//
        // fetchAndInject before this call.
        if (items.isEmpty()) return

        val player = binder.player
        val curIndex = player.currentMediaItemIndex
        val endIndex = player.mediaItemCount

        if (!append && player.mediaItemCount > 1) {
            // Replace remaining queue (issue #880 scene 1): move the current song to the front,
            // then remove everything AFTER it. The previous `removeMediaItems(curIndex + 1,
//
            // endIndex)` left the list songs BEFORE the current song in the queue, so they
            // played before the radio.
            player.moveMediaItem(curIndex, 0)
            player.removeMediaItems(1, endIndex)
        }

        val extendedShuffleOrder = if (extendShuffleOrder && player.shuffleModeEnabled) {
            val timeline = player.currentTimeline
            val order = IntArray(endIndex + items.size) { it }
            var next = timeline.getFirstWindowIndex(true)
            repeat(endIndex) { slot ->
                order[slot] = next
                next = timeline.getNextWindowIndex(next, Player.REPEAT_MODE_OFF, true)
            }
            order
        } else null

        player.addMediaItems(items)
        // Media3 normally inserts new items at random points in the shuffled order.
        // Keep the queue already played ahead of the newly fetched songs.
        if (extendedShuffleOrder != null) {
            setShuffleOrder(extendedShuffleOrder)
        }
    }

    private companion object {
        const val AUTO_FILL_REMAINING_TRACKS = 10
    }
}

/** A5a (offline audit, 2026-10-22): true when an empty explicit radio fetch is a network problem (a fresh check says offline) — the caller toasts "No Connection", not the fetch error. */
internal fun isRadioFetchNetworkFailure(context: Context): Boolean = !isNetworkConnected(context)
