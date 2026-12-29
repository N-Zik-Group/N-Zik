package app.n_zik.android.feature.player.components.queue

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import app.n_zik.android.app.navigation.tabs.playback.SmartShuffle
import app.n_zik.android.app.navigation.tabs.playback.showSmartShuffleResult
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.normalizedSongId
import app.n_zik.android.core.media.podcastBrowseId
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.recommendationsNumberKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.library.playlists.actions.loadLocalPlaylistRecommendations
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.playback.controls.withFilteredQueueItems
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation
import app.n_zik.android.playback.utils.smartShuffleInsertionPositions
import app.n_zik.android.playback.utils.smartShuffleQueueOwner
import app.n_zik.innertube.Innertube

private const val queueRecommendationOwner = "player-queue"
internal val LocalQueueSmartShuffle = compositionLocalOf<QueueSmartShuffle?> { null }

internal class QueueSmartShuffle(
    val active: Boolean,
    val loading: Boolean,
    val count: Int,
    val enabled: Boolean,
    val toggle: () -> Unit,
) {
    @Composable
    fun toolbarAction(selectionAllowsAction: Boolean) = SmartShuffle(
        isRecommendationEnabled = { active },
        isRecommendationsLoading = { loading },
        onToggleRecommendation = toggle,
        isActionAvailable = { enabled && selectionAllowsAction },
    )
}

internal val MediaItem?.isQueuePodcast: Boolean
    get() = this != null && (podcastBrowseId != null ||
        mediaMetadata.mediaType == MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)

internal fun MediaItem.canSeedQueueRecommendations() =
    !isLocal && !isSmartShuffleRecommendation && !isQueuePodcast

internal fun MediaItem.showPlayerSmartShuffle(hasQueueAction: Boolean) =
    !isQueuePodcast && (!isLocal || hasQueueAction)

internal fun <T> insertQueueRecommendations(upcoming: List<T>, additions: List<T>): List<T> {
    val byGap = smartShuffleInsertionPositions(upcoming.size, additions).entries.groupBy({ it.value }, { it.key })
    return buildList(upcoming.size + additions.size) {
        upcoming.forEachIndexed { index, item ->
            addAll(byGap[index].orEmpty())
            add(item)
        }
        addAll(byGap[upcoming.size].orEmpty())
    }
}

private inline fun Timeline.forEachShuffledIndex(visit: (position: Int, index: Int) -> Unit) {
    var index = getFirstWindowIndex(true)
    var position = 0
    val size = windowCount
    while (index != C.INDEX_UNSET && position < size) {
        visit(position++, index)
        index = getNextWindowIndex(index, Player.REPEAT_MODE_OFF, true)
    }
}

private fun Timeline.shuffledQueueIndices(): List<Int> = buildList(windowCount) {
    forEachShuffledIndex { _, index -> add(index) }
}

private fun removeShuffledQueueRecommendations(
    player: Player,
    order: List<Int>,
    removed: Set<Int>,
    setOrder: (IntArray) -> Unit,
) {
    if (removed.isEmpty()) return
    val newIndex = IntArray(order.size)
    var kept = 0
    for (index in newIndex.indices) {
        if (index !in removed) newIndex[index] = kept++
    }
    val descending = removed.sortedDescending()
    var end = descending.first() + 1
    var start = end - 1
    for (index in descending.drop(1)) {
        if (index == start - 1) start = index else {
            player.removeMediaItems(start, end)
            start = index
            end = index + 1
        }
    }
    player.removeMediaItems(start, end)
    setOrder(order.filterNot(removed::contains).map { newIndex[it] }.toIntArray())
}

internal data class QueueRecommendationState(
    val hasSeed: Boolean,
    val lastOwnedIndex: Int,
    val count: Int,
    val size: Int,
    private val shuffledPosition: IntArray?,
) {
    fun ownsUpcoming(current: Int) = lastOwnedIndex > (shuffledPosition?.getOrNull(current) ?: current)
}

internal fun Timeline.queueRecommendationState(shuffle: Boolean): QueueRecommendationState {
    val size = windowCount
    var hasSeed = false
    var lastOwnedIndex = -1
    var count = 0
    val window = Timeline.Window()
    val owned = if (shuffle) mutableListOf<Int>() else null
    for (index in 0 until size) {
        val item = getWindow(index, window).mediaItem
        if (item.isSmartShuffleRecommendation) {
            count++
            if (item.smartShuffleQueueOwner == queueRecommendationOwner) {
                lastOwnedIndex = index
                owned?.add(index)
            }
        } else if (!hasSeed && item.canSeedQueueRecommendations()) {
            hasSeed = true
        }
    }
    val positions = if (!owned.isNullOrEmpty()) {
        IntArray(size).also { positions ->
            forEachShuffledIndex { position, index -> positions[index] = position }
            lastOwnedIndex = owned.maxOf { positions[it] }
        }
    } else null
    return QueueRecommendationState(hasSeed, lastOwnedIndex, count, size, positions)
}

@Composable
internal fun rememberQueueSmartShuffle(binder: PlayerServiceModern.Binder?): QueueSmartShuffle? {
    val player = binder?.player ?: return null
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connection by NetworkQualityHelper.isNetworkAvailableComposable(context)
    val offline by OfflineMode.rememberEnabled()
    val guestLocked by listenTogetherGuestLock
    val parentalControl by rememberPreference(parentalControlEnabledKey, false)
    val amount by rememberPreference(recommendationsNumberKey, RecommendationsNumber.Adaptive)
    val maxQueueSize by rememberPreference(maxSongsInQueueKey, MaxSongs.Unlimited)
    val shuffle = remember(player) { ShuffleSession(player) }
    DisposableEffect(player) {
        player.addListener(shuffle)
        onDispose {
            player.removeListener(shuffle)
            shuffle.request?.cancel()
        }
    }
    val state = shuffle.state
    val currentIndex = shuffle.currentIndex
    val podcast = shuffle.podcast
    val canRequest = !offline && connection && state.hasSeed
    val active = state.ownsUpcoming(currentIndex)
    val loading = shuffle.request != null
    if (podcast || guestLocked || (!canRequest && !active && !loading)) return null
    val enabled = !QueueToolBarState.selectionActive && !QueueToolBarState.dragInProgress && (active || state.size < maxQueueSize.toInt())
    return remember(player, active, loading, state.count, canRequest, enabled) {
        QueueSmartShuffle(active, loading, state.count, enabled) toggle@{
            if (!shuffle.canToggle(binder)) return@toggle
            if (shuffle.state.ownsUpcoming(player.currentMediaItemIndex)) {
                shuffle.removeUpcoming(binder)
            } else if (canRequest) {
                shuffle.requestRecommendations(
                    binder, scope, context, { maxQueueSize.toInt() }, { amount }, { parentalControl }, { offline },
                )
            }
        }
    }
}

private class ShuffleSession(private val player: Player) : Player.Listener {
    var state by mutableStateOf(player.currentTimeline.queueRecommendationState(player.shuffleModeEnabled))
    var currentIndex by mutableStateOf(player.currentMediaItemIndex)
    var podcast by mutableStateOf(player.currentMediaItem.isQueuePodcast)
    var request by mutableStateOf<Job?>(null)

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
            currentIndex = player.currentMediaItemIndex
            podcast = player.currentMediaItem.isQueuePodcast
            if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED)) {
                state = player.currentTimeline.queueRecommendationState(player.shuffleModeEnabled)
            }
        }
    }

    fun canToggle(binder: PlayerServiceModern.Binder) = binder.player === player &&
        !listenTogetherGuestLock.value && !QueueToolBarState.selectionActive && !QueueToolBarState.dragInProgress &&
        !player.currentMediaItem.isQueuePodcast && request == null

    fun removeUpcoming(binder: PlayerServiceModern.Binder) {
        if (player.shuffleModeEnabled) {
            val order = player.currentTimeline.shuffledQueueIndices()
            val upcoming = order.drop(order.indexOf(player.currentMediaItemIndex) + 1)
            val removed = upcoming.filterTo(HashSet()) {
                player.getMediaItemAt(it).smartShuffleQueueOwner == queueRecommendationOwner
            }
            removeShuffledQueueRecommendations(player, order, removed) { updatedOrder ->
                binder.setQueueSmartShuffleOrder(player, updatedOrder)
            }
            state = player.currentTimeline.queueRecommendationState(true)
            return
        }
        val start = player.currentMediaItemIndex + 1
        val count = player.mediaItemCount
        val remaining = (start until count).map(player::getMediaItemAt)
            .filterNot { it.smartShuffleQueueOwner == queueRecommendationOwner }
        if (remaining.size < count - start) player.replaceMediaItems(start, count, remaining)
        state = player.currentTimeline.queueRecommendationState(player.shuffleModeEnabled)
    }

    fun requestRecommendations(
        binder: PlayerServiceModern.Binder,
        scope: CoroutineScope,
        context: Context,
        maxSize: () -> Int,
        amount: () -> RecommendationsNumber,
        parentalControl: () -> Boolean,
        offline: () -> Boolean,
    ) {
        val timeline = player.currentTimeline
        if (timeline.isEmpty || player.mediaItemCount >= maxSize()) return
        val anchor = timeline.getWindow(0, Timeline.Window()).uid
        val seeds = (0 until player.mediaItemCount).asSequence().map(player::getMediaItemAt)
            .filter(MediaItem::canSeedQueueRecommendations).map(MediaItem::asSong).distinctBy { it.id }.toList()
        if (seeds.isEmpty()) return
        val generation = Innertube.browseSessionGeneration.value
        val isCurrent = { generation == Innertube.browseSessionGeneration.value }
        request = scope.launch {
            try {
                val recommended = withContext(NzikDispatchers.DATA) {
                    loadLocalPlaylistRecommendations(seeds, amount(), isCurrent = isCurrent) {
                        !parentalControl() || !it.title.hasExplicitPrefix()
                    }.keys.map { it.asMediaItem.asSmartShuffleRecommendation(true, queueRecommendationOwner) }
                }
                if (!isCurrent()) return@launch
                var addedCount = 0
                withFilteredQueueItems(recommended, context, { binder.player.takeIf { it === player } }) { livePlayer, eligible ->
                    addedCount = livePlayer.applyQueueRecommendations(
                        binder, eligible, anchor, maxSize, offline, isCurrent,
                    ) ?: return@withFilteredQueueItems false
                    state = livePlayer.currentTimeline.queueRecommendationState(livePlayer.shuffleModeEnabled)
                    addedCount > 0
                }
                if (isCurrent()) showSmartShuffleResult(addedCount)
            } finally {
                request = null
            }
        }
    }
}

/** Returns the live queue growth, or null when the queue edit was rejected. */
internal fun Player.applyQueueRecommendations(
    binder: PlayerServiceModern.Binder,
    eligible: List<MediaItem>,
    anchor: Any?,
    maxSize: () -> Int,
    offline: () -> Boolean,
    isCurrent: () -> Boolean,
): Int? {
    val liveTimeline = currentTimeline
    if (!mayEdit(liveTimeline, anchor, offline())) return null
    val current = currentMediaItemIndex
    val count = mediaItemCount
    val remaining = maxSize() - count
    if (current !in 0 until count || remaining <= 0 || eligible.isEmpty() || !isCurrent()) return null
    val ids = HashSet<String>()
    val upcoming = if (shuffleModeEnabled) null else ArrayList<MediaItem>(count - current - 1)
    for (index in 0 until count) {
        val item = getMediaItemAt(index)
        ids.add(item.normalizedSongId)
        if (index > current) upcoming?.add(item)
    }
    val additions = eligible.asSequence().filterNot { it.normalizedSongId in ids }.take(remaining).toList()
    if (additions.isEmpty()) return null
    val applied = if (upcoming == null) {
        appendShuffled(binder, liveTimeline, current, count, additions, isCurrent)
    } else {
        mixUpcoming(current, count, upcoming, additions, isCurrent)
    }
    if (!applied) return null
    return (mediaItemCount - count).coerceAtLeast(0)
}

private fun Player.mayEdit(timeline: Timeline, anchor: Any?, offline: Boolean) =
    !offline && !QueueToolBarState.selectionActive && !QueueToolBarState.dragInProgress &&
        !currentMediaItem.isQueuePodcast && !timeline.isEmpty && timeline.getWindow(0, Timeline.Window()).uid == anchor

private fun Player.appendShuffled(
    binder: PlayerServiceModern.Binder,
    liveTimeline: Timeline,
    current: Int,
    count: Int,
    additions: List<MediaItem>,
    isCurrent: () -> Boolean,
): Boolean {
    val order = liveTimeline.shuffledQueueIndices()
    val split = order.indexOf(current) + 1
    if (split == 0) return false
    val mixed = insertQueueRecommendations(order.drop(split), additions.indices.map { count + it })
    if (!isCurrent()) return false
    addMediaItems(additions)
    binder.setQueueSmartShuffleOrder(this, (order.take(split) + mixed).toIntArray())
    return true
}

private fun Player.mixUpcoming(
    current: Int,
    count: Int,
    upcoming: List<MediaItem>,
    additions: List<MediaItem>,
    isCurrent: () -> Boolean,
): Boolean {
    val start = current + 1
    val mixed = insertQueueRecommendations(upcoming, additions)
    if (!isCurrent()) return false
    replaceMediaItems(start, count, mixed)
    return true
}
