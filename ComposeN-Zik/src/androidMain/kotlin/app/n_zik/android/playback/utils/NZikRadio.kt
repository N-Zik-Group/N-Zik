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
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.MaxSongs
import app.n_zik.android.listentogether.ListenTogetherGuestGuardPlayer
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.playback.services.CommittedExplicitMarker
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isExplicitForPlayback
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.provisionalExplicitMarker
import app.n_zik.android.playback.services.publishWithCommittedPlaybackMarkers
import app.n_zik.android.playback.services.readCommittedPlaybackMarkers
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.autoLoadSongsInQueueKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.discoverKey
import app.n_zik.android.utils.forcePlay
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.getEnum
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.maxSongsInQueueKey
import app.n_zik.android.utils.mediaItems
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.NavigationEndpoint

@OptIn(UnstableApi::class)
class NZikRadio(
    private val context: Context,
    private val binder: PlayerServiceModern.Binder,
    private val coroutineScope: CoroutineScope,
    private val setShuffleOrder: (IntArray) -> Unit,
) {
    var isRadioActive by mutableStateOf(false)
        private set

    private var filterContext by mutableStateOf<RadioFilterContext?>(null)

    internal val radioFilters: List<Innertube.RadioFilter>
        get() = currentFilters()?.filters.orEmpty()

    private fun currentFilters() = filterContext?.takeIf {
        it.profile == getActiveProfile(context) && it.session == Innertube.browseSessionGeneration.value &&
            it.tail.matchesRadioQueue(currentRadioTail(binder.player))
    }

    // Playback can replace metadata on the same queue entries as tracks are resolved.
    private fun RadioQueueTail?.matchesRadioQueue(other: RadioQueueTail?): Boolean =
        this != null && other != null && itemCount == other.itemCount &&
            firstItem.mediaId == other.firstItem.mediaId && entry.item.mediaId == other.entry.item.mediaId

    /** Applies a server-provided filter to the current radio without restarting playback. */
    @MainThread
    internal fun selectRadioFilter(id: String) {
        if (isLoading || listenTogetherGuestLock.value) return
        val feed = currentFilters() ?: return
        val filter = feed.filters.firstOrNull { it.id == id && !it.selected } ?: return
        if (!isNetworkConnected(context)) {
            Toaster.noInternet()
            return
        }
        fetchAndInject(
            feed.seedId, filter.playlistId, append = false, isExplicit = true,
            source = "radio filter", filter = filter,
        )
    }

    private var radioJob: Job? = null
    private var lastAutoFillTail: RadioQueueTail? = null
    private var previousAutoFillBoundary: RadioQueueEntry? = null
    private var pendingPage: PendingRadioPage? = null
    private var queueCapacityWait: QueueCapacityWait? = null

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

    private fun isParentalControlEnabled(): Boolean =
        context.preferences.getBoolean(parentalControlEnabledKey, false)

    private fun ownsRadioRequest(request: Job, profile: String): Boolean =
        radioJob === request && request.isActive && !listenTogetherGuestLock.value &&
            getActiveProfile(context) == profile

    private fun launchRadioRequest(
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
                    isLoading = false
                    if (request.isActive) onFinished()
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
        val player = binder.player
        val playlistId = endpoint?.playlistId
        val resume = pendingForCurrentQueue()?.takeIf {
            isExplicit && it.resume.canResume && (!it.resume.generated || player.mediaItemCount == 1) &&
                it.seedId == mediaItem.mediaId &&
                player.currentMediaItem?.mediaId == mediaItem.mediaId &&
                (playlistId == null || playlistId == it.resume.playlistId)
        }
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

        if (player.currentMediaItem?.mediaId != mediaItem.mediaId) {
            player.forcePlay(mediaItem)
        } else if (isExplicit && !player.playWhenReady) {
            Util.handlePlayButtonAction(player)
        }

        pendingPage = resume?.copy(retrySeed = false, explicitRestartOnly = false)
        fetchAndInject(
            mediaItem.mediaId,
            playlistId,
            append || resume?.let { it.append || it.resume.generated } == true,
            isExplicit,
            if (isExplicit) "explicit start" else "implicit start",
            resume = resume?.resume,
        )
    }

    fun stopRadio(showToast: Boolean = false) {
        if (listenTogetherGuestLock.value) {
            ListenTogetherGuestGuardPlayer.reportUiBlockedOp(context)
            return
        }
        isLoading = false
        isRadioActive = false
        filterContext = null
        radioJob?.cancel()
        radioJob = null
        lastAutoFillTail = null
        previousAutoFillBoundary = null
        queueCapacityWait = null
        pendingPage = pendingForCurrentQueue()?.takeIf {
            showToast && it.resume.canResume && (!it.resume.generated || binder.player.mediaItemCount == 1)
        }
            ?.copy(explicitRestartOnly = true)

        if (showToast) {
            Toaster.i(R.string.radio_stopped_message)
        }
    }

    /** Silently extends the queue when at most ten tracks remain in playback order. */
    @MainThread
    fun autoFillQueue() = autoFillQueue(requirePlayback = false)

    @MainThread
    internal fun onPlaybackStarted() {
        if (isLoading || !binder.player.playWhenReady) return
        if (queueCapacityWait != null) {
            retryWhenQueueHasSpace()
            return
        }
        if (pendingForCurrentQueue() != null) {
            retrySeedContinuation()
            return
        }
        autoFillQueue(requirePlayback = true)
    }

    private fun autoFillQueue(requirePlayback: Boolean) {
        val player = binder.player
        if (isLoading || radioJob?.isActive == true) return
        val position = findAutoFillPosition(player) ?: return
        if (waitIfQueueFull(player)) return
        if (position.remaining > 0 && (position.hasPreviousBoundary || position.tail == lastAutoFillTail)) return

        val currentMediaItem = player.currentMediaItem?.takeUnless { it.isLocal } ?: return
        val pending = pendingForCurrentQueue()?.takeUnless { it.explicitRestartOnly }
        lastAutoFillTail = position.tail
        fetchAndInject(
            currentMediaItem.mediaId,
            initialPlaylistId = null,
            append = pending?.let { it.append || it.resume.generated } ?: true,
            source = "auto-fill",
            autoFillTail = position.tail,
            requirePlayback = requirePlayback,
            resume = pending?.resume,
        )
    }

    /** Continues a seed-only queue within its page budget, with one automatic recovery from an initial failure. */
    @MainThread
    internal fun retrySeedContinuation() {
        if (isLoading || pendingPage?.retrySeed != true) return
        val player = binder.player
        if (!player.playWhenReady || player.mediaItemCount != 1) return
        val position = findAutoFillPosition(player) ?: return
        val pending = pendingForCurrentQueue()?.takeIf { it.retrySeed && !it.explicitRestartOnly } ?: return
        if (!isNetworkConnected(context)) return
        pendingPage = pending.copy(retrySeed = false)
        fetchAndInject(
            pending.seedId,
            initialPlaylistId = null,
            append = pending.append || pending.resume.generated,
            source = "seed queue retry",
            autoFillTail = position.tail,
            resume = pending.resume,
            requirePlayback = true,
            generatedSeedPagesRemaining = pending.generatedSeedPagesRemaining,
        )
    }

    /** A manual queue edit can free space after the last automatic fill was blocked. */
    @MainThread
    internal fun retryWhenQueueHasSpace() {
        val waiting = queueCapacityWait ?: return
        val player = binder.player
        if (player !== waiting.player || player.currentMediaItem !== waiting.current ||
            getActiveProfile(context) != waiting.profile || Innertube.browseSessionGeneration.value != waiting.session
        ) {
            queueCapacityWait = null
            return
        }
        if (isLoading || !player.playWhenReady || radioQueueCapacity(player.mediaItemCount) == 0) return
        queueCapacityWait = null
        pendingPage = pendingPage?.let { saved ->
            if (saved.tail == waiting.tail && saved.profile == waiting.profile && saved.session == waiting.session) {
                val tail = currentRadioTail(player)
                filterContext = filterContext?.takeIf { it.tail == waiting.tail }?.copy(tail = tail)
                saved.copy(tail = tail)
            } else saved
        }
        autoFillQueue(requirePlayback = true)
    }

    private fun radioQueueCapacity(existingItems: Int): Int? =
        context.preferences.getEnum(maxSongsInQueueKey, MaxSongs.Unlimited)
            .takeUnless { it == MaxSongs.Unlimited }?.let { (it.toInt() - existingItems).coerceAtLeast(0) }

    private fun waitIfQueueFull(player: Player): Boolean {
        if (radioQueueCapacity(player.mediaItemCount) != 0) return false
        val current = player.currentMediaItem
        val tail = currentRadioTail(player)
        if (current != null && tail != null) {
            queueCapacityWait = QueueCapacityWait(
                player, current, tail, getActiveProfile(context), Innertube.browseSessionGeneration.value,
            )
        }
        return true
    }

    private fun findAutoFillPosition(player: Player): RadioAutoFillPosition? {
        if (listenTogetherGuestLock.value || (!isRadioActive && !isAutoFillEnabled)) return null
        return findRadioAutoFillPosition(player, AUTO_FILL_REMAINING_TRACKS) { previousAutoFillBoundary }
    }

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

    private fun fetchAndInject(
        videoId: String,
        initialPlaylistId: String?,
        append: Boolean,
        isExplicit: Boolean = false,
        source: String = "start",
        autoFillTail: RadioQueueTail? = null,
        requirePlayback: Boolean = false,
        resume: RadioPageResume? = null,
        generatedSeedPagesRemaining: Int = GENERATED_SEED_CONTINUATION_LIMIT,
        filter: Innertube.RadioFilter? = null,
    ) {
        if (append && waitIfQueueFull(binder.player)) return
        val profile = getActiveProfile(context)
        val session = Innertube.browseSessionGeneration.value
        val initialTail = currentRadioTail(binder.player)
        val initialSelection = radioCurrentQueueEntry(binder.player)
        val previousFilters = currentFilters()
        fun selectionMatches(player: Player): Boolean {
            val current = radioCurrentQueueEntry(player)
            return current != null && initialSelection != null && current.index == initialSelection.index &&
                current.item.mediaId == initialSelection.item.mediaId
        }
        val seedId = if (resume == null) videoId else pendingForCurrentQueue()?.seedId ?: videoId
        var stoppedOnCycle = false
        launchRadioRequest(onFailure = {
            if (autoFillTail != null && lastAutoFillTail == autoFillTail) lastAutoFillTail = null
        }, onFinished = {
            val player = binder.player
            if (!stoppedOnCycle && !isExplicit && autoFillTail == null && player.isPlaying && player.mediaItemCount == 1 &&
                player.currentMediaItem?.mediaId == seedId && pendingPage == null &&
                getActiveProfile(context) == profile && Innertube.browseSessionGeneration.value == session
            ) {
                autoFillQueue(requirePlayback = true)
            } else {
                retrySeedContinuation()
            }
        }) { request ->
            fun ownsFeed(): Boolean =
                ownsRadioRequest(request, profile) && Innertube.browseSessionGeneration.value == session

            fun ownsUnchangedQueue(): Boolean =
                ownsFeed() && (!requirePlayback || binder.player.playWhenReady) &&
                    (if (filter == null) currentRadioTail(binder.player) == initialTail
                    else initialTail.matchesRadioQueue(currentRadioTail(binder.player)) && selectionMatches(binder.player)) &&
                    (autoFillTail == null || findAutoFillPosition(binder.player)?.tail == autoFillTail)

            val (batch, mediaItems, filteredItems) = withContext(fetchDispatcher) {
                if (!isNetworkConnected(context)) {
                    Timber.tag("NZikRadio").d("Radio fetch skipped, no network (source=%s, videoId=%s)", source, videoId)
                    return@withContext null
                }
                if (resume is BufferedRadioPage) {
                    val batch = RadioPageBatch(resume.playlistId, emptyList(), resume.cursor, resume.generated)
                    val filtered = discoverFilter(
                        resume.items, generated = false, append = true, bufferedFinite = !resume.generated,
                    )
                    return@withContext Triple(batch, resume.items, filtered)
                }
                val initialRetry = resume as? RadioInitialRetry
                val requestVideoId = if (initialRetry == null) videoId else seedId
                val playlistId = if (initialRetry == null) initialPlaylistId else initialRetry.playlistId
                val batch = loadUpNextPages(requestVideoId, playlistId, resume as? RadioPageCursor, filter?.params) {
                    withContext(NzikDispatchers.UI.immediate) { ownsUnchangedQueue() }
                }
                val items = batch.songs.map { it.asMediaItem }
                val filtered = if (items.isEmpty()) items else discoverFilter(items, batch.generated, append, replacingFeed = filter != null)
                Triple(batch, items, filtered)
            } ?: return@launchRadioRequest
            if (!ownsUnchangedQueue()) return@launchRadioRequest
            val playlistId = batch.playlistId
            stoppedOnCycle = batch.cursor?.stoppedOnCycle == true
            val previousTokenCount = (resume as? RadioPageCursor)?.completedTokens?.size ?: 0
            val advancedGeneratedPage = resume !is BufferedRadioPage && batch.generated &&
                (batch.cursor?.completedTokens?.size ?: 0) > previousTokenCount
            val seedPagesRemaining = generatedSeedPagesRemaining - if (advancedGeneratedPage) 1 else 0
            fun saveContinuation(needsSeedRetry: Boolean = true, remaining: List<MediaItem> = emptyList()) {
                if (filter != null && needsSeedRetry) return
                val filters = when {
                    filter != null -> batch.filters.ifEmpty { previousFilters?.filters.orEmpty() }
                        .map { it.copy(selected = it.id == filter.id) }
                    resume != null -> batch.filters.ifEmpty { previousFilters?.filters.orEmpty() }
                    else -> batch.filters
                }
                filterContext = filters.takeIf { it.isNotEmpty() }?.let {
                    RadioFilterContext(profile, session, currentRadioTail(binder.player), seedId, it)
                }
                val next = if (remaining.isEmpty()) batch.resume?.takeIf { it.canResume } else {
                    BufferedRadioPage(playlistId, batch.generated, remaining, batch.cursor?.takeIf { it.canResume })
                }
                pendingPage = next?.let {
                    val retryInitialFailure = resume == null &&
                        (it is RadioInitialRetry || batch.continuationFailed || !it.generated)
                    val advanceGeneratedFeed = it is RadioPageCursor && it.generated &&
                        !batch.continuationFailed && needsSeedRetry && seedPagesRemaining > 0
                    PendingRadioPage(
                        profile, session, currentRadioTail(binder.player), seedId, it, append || remaining.isNotEmpty(),
                        retrySeed = remaining.isEmpty() && (retryInitialFailure || advanceGeneratedFeed),
                        generatedSeedPagesRemaining = seedPagesRemaining,
                    )
                }
            }
            if (batch.finiteIncomplete) {
                saveContinuation()
                val player = binder.player
                val canRetrySeed = pendingPage?.retrySeed == true &&
                    player.mediaItemCount == 1 && findAutoFillPosition(player) != null
                if (!canRetrySeed) Toaster.e(R.string.radio_queue_incomplete)
                return@launchRadioRequest
            }
            if (mediaItems.isEmpty()) {
                saveContinuation()
                traceEmptyRadioFetch(context, videoId, playlistId, isExplicit, source, "the Innertube fetch came back empty")
                return@launchRadioRequest
            }

            val player = binder.player
            val occurrence = if (batch.generated) radioCurrentQueueEntry(player) else initialSelection
            val itemCount = player.mediaItemCount
            fun publish(committed: Map<String, CommittedExplicitMarker>): Boolean {
                if (!ownsUnchangedQueue() ||
                    !append && (binder.player !== player || filter == null && radioCurrentQueueEntry(player) != occurrence)
                ) return false
                val allowed = if (isParentalControlEnabled()) {
                    filteredItems.filterNot { isExplicitForPlayback(committed[it.mediaId], it) == true }
                } else filteredItems
                val retainedCount = when {
                    append -> itemCount
                    filter != null -> player.currentMediaItemIndex + 1
                    else -> 1
                }
                val capacity = radioQueueCapacity(existingItems = retainedCount)
                val upcoming = capacity?.let(allowed::take) ?: allowed
                if (upcoming.isNotEmpty()) {
                    if (autoFillTail != null) previousAutoFillBoundary = autoFillTail.entry
                    injectIntoPlayer(
                        upcoming, append, extendShuffleOrder = autoFillTail != null, preserveHistory = filter != null,
                    )
                    if (filter != null) {
                        queueCapacityWait = null
                        previousAutoFillBoundary = null
                        lastAutoFillTail = null
                    }
                }
                val remaining = if (upcoming.size == allowed.size) emptyList() else allowed.drop(upcoming.size)
                saveContinuation(needsSeedRetry = upcoming.isEmpty(), remaining = remaining)
                if (remaining.isNotEmpty()) waitIfQueueFull(player)
                return allowed.isEmpty()
            }
            val allBlocked = when {
                filteredItems.isEmpty() -> {
                    saveContinuation()
                    false
                }
                !isParentalControlEnabled() -> publish(emptyMap())
                else -> withContext(fetchDispatcher) {
                    publishWithCommittedPlaybackMarkers(filteredItems.map(MediaItem::mediaId), ::publish)
                }
            }
            if (!ownsFeed()) return@launchRadioRequest

            if (resume !is BufferedRadioPage) Database.asyncTransaction {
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
            if (reason != null) traceEmptyRadioFetch(context, videoId, playlistId, isExplicit, source, reason)
        }
    }

    private suspend fun discoverFilter(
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

    @MainThread
    private fun injectIntoPlayer(
        items: List<MediaItem>,
        append: Boolean,
        extendShuffleOrder: Boolean,
        preserveHistory: Boolean,
    ) {
        if (items.isEmpty()) return

        val player = binder.player
        val curIndex = player.currentMediaItemIndex
        val endIndex = player.mediaItemCount

        if (preserveHistory) {
            if (curIndex + 1 < endIndex) player.removeMediaItems(curIndex + 1, endIndex)
        } else if (!append && player.mediaItemCount > 1) {
            player.moveMediaItem(curIndex, 0)
            player.removeMediaItems(1, endIndex)
        }

        val extendedShuffleOrder = if (extendShuffleOrder && player.shuffleModeEnabled) {
            extendedRadioShuffleOrder(player.currentTimeline, endIndex, items.size)
        } else null

        player.addMediaItems(items)
        // Media3 normally inserts new items at random points in the shuffled order.
        // Keep the queue already played ahead of the newly fetched songs.
        if (extendedShuffleOrder != null) {
            setShuffleOrder(extendedShuffleOrder)
        }
    }

    private fun currentRadioTail(player: Player): RadioQueueTail? =
        player.mediaItemCount.takeIf { it > 0 }?.let { radioQueueTail(player, it - 1) }

    private fun pendingForCurrentQueue(): PendingRadioPage? = pendingPage?.takeIf {
        it.profile == getActiveProfile(context) && it.session == Innertube.browseSessionGeneration.value &&
            it.tail == currentRadioTail(binder.player)
    }

    private data class RadioFilterContext(
        val profile: String,
        val session: Long,
        val tail: RadioQueueTail?,
        val seedId: String,
        val filters: List<Innertube.RadioFilter>,
    )

    private data class PendingRadioPage(
        val profile: String,
        val session: Long,
        val tail: RadioQueueTail?,
        val seedId: String,
        val resume: RadioPageResume,
        val append: Boolean,
        val retrySeed: Boolean,
        val generatedSeedPagesRemaining: Int,
        val explicitRestartOnly: Boolean = false,
    )

    private data class QueueCapacityWait(
        val player: Player,
        val current: MediaItem,
        val tail: RadioQueueTail,
        val profile: String,
        val session: Long,
    )

    private companion object {
        const val AUTO_FILL_REMAINING_TRACKS = 10
        const val GENERATED_SEED_CONTINUATION_LIMIT = 4
    }
}

/** Rechecks connectivity after an empty radio fetch. */
internal fun isRadioFetchNetworkFailure(context: Context): Boolean = !isNetworkConnected(context)

internal fun showDiscoverFeedback(enabled: Boolean) {
    Toaster.i(if (enabled) R.string.radio_discovery_enabled_message else R.string.radio_discovery_disabled_message)
}
