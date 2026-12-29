package app.n_zik.android.playback.radio

import android.content.Context
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.playback.services.streaming.isExplicitForPlayback
import app.n_zik.android.playback.services.streaming.publishWithCommittedPlaybackMarkers
import app.n_zik.innertube.Innertube

@OptIn(UnstableApi::class)
internal class RadioRefill(
    private val radio: NZikRadio,
    private val context: Context,
    private val binder: PlayerServiceModern.Binder,
    private val setShuffleOrder: (IntArray) -> Unit,
) {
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
        if (radio.isLoading || listenTogetherGuestLock.value) return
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

    private var lastAutoFillTail: RadioQueueTail? = null
    private var previousAutoFillBoundary: RadioQueueEntry? = null
    private var pendingPage: PendingRadioPage? = null
    private var queueCapacityWait: QueueCapacityWait? = null

    fun stop(showToast: Boolean) {
        filterContext = null
        lastAutoFillTail = null
        previousAutoFillBoundary = null
        queueCapacityWait = null
        pendingPage = pendingForCurrentQueue()?.takeIf {
            showToast && it.resume.canResume && (!it.resume.generated || binder.player.mediaItemCount == 1)
        }
            ?.copy(explicitRestartOnly = true)
    }

    fun resumeForStart(mediaItem: MediaItem, playlistId: String?, isExplicit: Boolean): PendingRadioPage? {
        val player = binder.player
        return pendingForCurrentQueue()?.takeIf {
            isExplicit && it.resume.canResume && (!it.resume.generated || player.mediaItemCount == 1) &&
                it.seedId == mediaItem.mediaId &&
                player.currentMediaItem?.mediaId == mediaItem.mediaId &&
                (playlistId == null || playlistId == it.resume.playlistId)
        }
    }

    fun start(mediaItem: MediaItem, playlistId: String?, append: Boolean, isExplicit: Boolean, resume: PendingRadioPage?) {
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

    /** Silently extends the queue when at most ten tracks remain in playback order. */
    @MainThread
    fun autoFillQueue() = autoFillQueue(requirePlayback = false)

    @MainThread
    internal fun onPlaybackStarted() {
        if (radio.isLoading || !binder.player.playWhenReady) return
        val waiting = queueCapacityWait
        if (waiting != null) {
            if (waiting.player === binder.player && waiting.current === binder.player.currentMediaItem) {
                retryWhenQueueHasSpace()
                return
            }
            queueCapacityWait = null
        }
        if (pendingForCurrentQueue() != null) {
            retrySeedContinuation()
            return
        }
        autoFillQueue(requirePlayback = true)
    }

    private fun autoFillQueue(requirePlayback: Boolean) {
        val player = binder.player
        if (radio.isLoading || radio.hasActiveRequest) return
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
        if (radio.isLoading || pendingPage?.retrySeed != true) return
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
        if (radio.isLoading || !player.playWhenReady || radioQueueCapacity(player.mediaItemCount) == 0) return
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
        if (listenTogetherGuestLock.value || (!radio.isRadioActive && !radio.isAutoFillEnabled)) return null
        return findRadioAutoFillPosition(player, AUTO_FILL_REMAINING_TRACKS) { previousAutoFillBoundary }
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
        RefillRequest(
            videoId, initialPlaylistId, append, isExplicit, source, autoFillTail, requirePlayback, resume,
            generatedSeedPagesRemaining, filter,
        ).start()
    }

    private inner class RefillRequest(
        private val videoId: String,
        private val initialPlaylistId: String?,
        private val append: Boolean,
        private val isExplicit: Boolean,
        private val source: String,
        private val autoFillTail: RadioQueueTail?,
        private val requirePlayback: Boolean,
        private val resume: RadioPageResume?,
        private val generatedSeedPagesRemaining: Int,
        private val filter: Innertube.RadioFilter?,
    ) {
        private val profile = getActiveProfile(context)
        private val session = Innertube.browseSessionGeneration.value
        private val initialTail = currentRadioTail(binder.player)
        private val initialSelection = radioCurrentQueueEntry(binder.player)
        private val previousFilters = currentFilters()
        private val seedId = if (resume == null) videoId else pendingForCurrentQueue()?.seedId ?: videoId
        private val recoverEmptySeed = autoFillTail?.itemCount == 1 && resume == null && !radio.isRadioActive
        private var stoppedOnCycle = false

        fun start() {
            radio.launchRadioRequest(
                fillTail = autoFillTail,
                onFailure = {
                    if (autoFillTail != null && lastAutoFillTail == autoFillTail) lastAutoFillTail = null
                },
                onFinished = ::finish,
                runRequest = ::run,
            )
        }

        private fun finish() {
            val player = binder.player
            if (!stoppedOnCycle && !isExplicit && autoFillTail == null && player.isPlaying && player.mediaItemCount == 1 &&
                player.currentMediaItem?.mediaId == seedId && pendingPage == null &&
                getActiveProfile(context) == profile && Innertube.browseSessionGeneration.value == session
            ) {
                autoFillQueue(requirePlayback = true)
            } else {
                retrySeedContinuation()
            }
        }

        private fun selectionMatches(player: Player): Boolean {
            val current = radioCurrentQueueEntry(player)
            return current != null && initialSelection != null && current.index == initialSelection.index &&
                current.item.mediaId == initialSelection.item.mediaId
        }

        private fun ownsFeed(request: Job): Boolean =
            radio.ownsRadioRequest(request, profile) && Innertube.browseSessionGeneration.value == session

        private fun ownsUnchangedQueue(request: Job): Boolean =
            ownsFeed(request) && (!requirePlayback || binder.player.playWhenReady) &&
                when {
                    filter != null -> initialTail.matchesRadioQueue(currentRadioTail(binder.player)) && selectionMatches(binder.player)
                    autoFillTail != null -> (autoFillTail.itemCount == 1 || initialTail == currentRadioTail(binder.player)) &&
                        autoFillTail.matchesFill(findAutoFillPosition(binder.player)?.tail)
                    else -> currentRadioTail(binder.player) == initialTail
                }

        private suspend fun run(request: Job) {
            val page = radio.fetchRadioPage(
                context, source, videoId, seedId, initialPlaylistId, resume, filter, append, recoverEmptySeed,
            ) { ownsUnchangedQueue(request) } ?: return
            if (!ownsUnchangedQueue(request)) return
            val (batch, mediaItems, filteredItems) = page
            val playlistId = batch.playlistId
            stoppedOnCycle = batch.cursor?.stoppedOnCycle == true
            if (batch.finiteIncomplete) {
                saveContinuation(batch)
                val player = binder.player
                val canRetrySeed = pendingPage?.retrySeed == true &&
                    player.mediaItemCount == 1 && findAutoFillPosition(player) != null
                if (!canRetrySeed) Toaster.e(R.string.radio_queue_incomplete)
                return
            }
            if (mediaItems.isEmpty()) {
                saveContinuation(batch)
                traceEmptyRadioFetch(context, videoId, playlistId, isExplicit, source, "the Innertube fetch came back empty")
                return
            }
            val allBlocked = publishPage(request, page)
            if (!ownsFeed(request)) return
            if (resume !is BufferedRadioPage) storeRadioItems(context, profile, mediaItems)

            val reason = when {
                filteredItems.isEmpty() -> "the discover/dislike filters removed every song"
                allBlocked -> "parental control removed every song"
                else -> null
            }
            if (reason != null) traceEmptyRadioFetch(context, videoId, playlistId, isExplicit, source, reason)
        }

        private fun saveContinuation(
            batch: RadioPageBatch,
            needsSeedRetry: Boolean = true,
            remaining: List<MediaItem> = emptyList(),
        ) {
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
            val seedPagesRemaining = batch.remainingSeedPages(resume, generatedSeedPagesRemaining)
            val next = if (remaining.isEmpty()) batch.resume?.takeIf { it.canResume } else {
                BufferedRadioPage(batch.playlistId, batch.generated, remaining, batch.cursor?.takeIf { it.canResume })
            }
            pendingPage = next?.let {
                PendingRadioPage(
                    profile, session, currentRadioTail(binder.player), seedId, it, append || remaining.isNotEmpty(),
                    retrySeed = it.shouldRetrySeed(resume, batch.continuationFailed, needsSeedRetry, seedPagesRemaining),
                    generatedSeedPagesRemaining = seedPagesRemaining,
                )
            }
        }

        private suspend fun publishPage(request: Job, page: LoadedRadioPage): Boolean {
            val (batch, _, filteredItems) = page
            val player = binder.player
            val occurrence = if (batch.generated) radioCurrentQueueEntry(player) else initialSelection
            val itemCount = player.mediaItemCount
            val publish: (Map<String, CommittedExplicitMarker>) -> Boolean = { committed ->
                publishSelection(request, page, player, occurrence, itemCount, committed)
            }
            return when {
                filteredItems.isEmpty() -> {
                    saveContinuation(batch)
                    false
                }
                !radio.isParentalControlEnabled() -> publish(emptyMap())
                else -> withContext(radio.fetchDispatcher) {
                    publishWithCommittedPlaybackMarkers(filteredItems.map(MediaItem::mediaId), publish)
                }
            }
        }

        private fun publishSelection(
            request: Job,
            page: LoadedRadioPage,
            player: Player,
            occurrence: RadioQueueEntry?,
            itemCount: Int,
            committed: Map<String, CommittedExplicitMarker>,
        ): Boolean {
            if (!ownsUnchangedQueue(request) ||
                !append && (binder.player !== player || filter == null && radioCurrentQueueEntry(player) != occurrence)
            ) return false
            val allowed = if (radio.isParentalControlEnabled()) {
                page.filteredItems.filterNot { isExplicitForPlayback(committed[it.mediaId], it) == true }
            } else page.filteredItems
            val retainedCount = when {
                append -> itemCount
                filter != null -> player.currentMediaItemIndex + 1
                else -> 1
            }
            publishAllowed(page.batch, player, allowed, retainedCount)
            return allowed.isEmpty()
        }

        private fun publishAllowed(batch: RadioPageBatch, player: Player, allowed: List<MediaItem>, retainedCount: Int) {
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
            saveContinuation(batch, needsSeedRetry = upcoming.isEmpty(), remaining = remaining)
            if (remaining.isNotEmpty()) waitIfQueueFull(player)
        }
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

    data class PendingRadioPage(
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
