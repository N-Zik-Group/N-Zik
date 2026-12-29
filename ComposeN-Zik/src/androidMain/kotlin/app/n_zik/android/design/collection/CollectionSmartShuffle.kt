package app.n_zik.android.design.collection

import kotlin.random.Random

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.withContext

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.playback.SmartShuffle
import app.n_zik.android.app.navigation.tabs.playback.showSmartShuffleResult
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.recommendationsNumberKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.items.rememberSongRowArtistCredits
import app.n_zik.android.design.loading.InlineCircularLoader
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.library.options.MaxSongs
import app.n_zik.android.feature.library.playlists.actions.isSmartShuffleSeed
import app.n_zik.android.feature.library.playlists.actions.loadLocalPlaylistRecommendations
import app.n_zik.android.feature.search.components.bar.matchesCollectionSearch
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.excludeMediaItems
import app.n_zik.android.playback.controls.launchMobileCollectionPlayback
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.playback.utils.smartShuffleInsertionPositions
import app.n_zik.android.playback.utils.spreadSmartShuffleRecommendations
import app.n_zik.innertube.Innertube

internal class CollectionSmartShuffle(
    val available: Boolean,
    val active: Boolean,
    val loading: Boolean,
    val recommendations: List<Song>,
    val action: MenuIcon,
    val deactivate: () -> Unit,
    private val maxQueueSize: Int?,
) {
    val extraCount: Int get() = recommendations.size
    val extraDuration: Long get() = recommendations.sumOf { durationTextToMillis(it.durationText.orEmpty()) }

    fun withRecommendations(recommendations: List<Song>): CollectionSmartShuffle =
        CollectionSmartShuffle(available, active, loading, recommendations, action, deactivate, maxQueueSize)

    private fun additions(items: List<MediaItem>): List<MediaItem> {
        if (items.isEmpty() || recommendations.isEmpty()) return emptyList()
        val ids = items.mapTo(HashSet(), MediaItem::mediaId)
        return recommendations.filterNot { it.id in ids }.map { it.asMediaItem.asSmartShuffleRecommendation(true) }
    }

    fun mix(items: List<MediaItem>): List<MediaItem> {
        val additions = additions(items)
        return if (additions.isEmpty()) items else spreadSmartShuffleRecommendations(items + additions)
    }

    fun mixPlayback(items: List<MediaItem>, selectedIndex: Int): Pair<List<MediaItem>, Int> {
        val selected = items.getOrNull(selectedIndex) ?: return items to selectedIndex
        val additions = additions(items).let { candidates ->
            maxQueueSize?.let { candidates.take((it - 1).coerceAtLeast(0)) } ?: candidates
        }
        if (additions.isEmpty()) return items to selectedIndex
        val sourceSlots = maxQueueSize?.let { it - additions.size }?.coerceAtMost(items.size) ?: items.size
        val first = selectedIndex.coerceAtMost(items.size - sourceSlots)
        val source = items.subList(first, first + sourceSlots)
        val mixed = spreadSmartShuffleRecommendations(source + additions)
        return mixed to mixed.indexOfFirst { it === selected }
    }
}

@Composable
internal fun rememberCollectionSmartShuffle(
    key: Any,
    source: List<Song> = emptyList(),
    enabled: Boolean,
    actionEnabled: Boolean = true,
    initiallyActive: Boolean = false,
    fetchRecommendations: Boolean = true,
    loadSource: (suspend () -> List<Song>)? = null,
): CollectionSmartShuffle {
    val context = LocalContext.current
    val connected by NetworkQualityHelper.isNetworkAvailableComposable(context)
    val offline by OfflineMode.rememberEnabled()
    val amount by rememberPreference(recommendationsNumberKey, RecommendationsNumber.Adaptive)
    val maxQueueSize by rememberPreference(maxSongsInQueueKey, MaxSongs.Unlimited)
    val parentalControl by rememberPreference(parentalControlEnabledKey, false)
    val player = LocalPlayerServiceBinder.current?.player
    val seedIds = remember(source) { source.asSequence().filter(Song::isSmartShuffleSeed).map(Song::id).toSet() }
    val available = enabled && (!fetchRecommendations || (!offline && connected && (seedIds.isNotEmpty() || loadSource != null)))
    var active by remember(key) { mutableStateOf(initiallyActive) }
    var loading by remember(key) { mutableStateOf(false) }
    var reportResult by remember(key) { mutableStateOf(false) }
    val generation = Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA).value
    var suggestions by remember(key, generation, seedIds, active, available, parentalControl) { mutableStateOf(emptyList<Song>()) }
    LaunchedEffect(key, generation, available, active, seedIds, source.size, amount, parentalControl, fetchRecommendations, player) {
        suggestions = emptyList()
        if (!available || !active || !fetchRecommendations) {
            loading = false
            if (!available) {
                if (reportResult) showSmartShuffleResult(0)
                reportResult = false
                active = false
            }
            return@LaunchedEffect
        }
        loading = true
        try {
            val isCurrent = { generation == Innertube.browseSessionGeneration.value }
            val result = loadShuffleRecommendations(
                source, loadSource, isCurrent, { amount }, { parentalControl }, player, context,
            )
            if (!isCurrent()) return@LaunchedEffect
            suggestions = result
            if (reportResult) {
                reportResult = false
                showSmartShuffleResult(suggestions.size)
            }
        } finally {
            loading = false
        }
    }
    val action = SmartShuffle(
        isRecommendationEnabled = { active },
        isRecommendationsLoading = { loading },
        onToggleRecommendation = {
            active = !active
            reportResult = active
        },
        isActionAvailable = { available && actionEnabled },
    )
    val showSuggestions = active && available
    return CollectionSmartShuffle(
        available, showSuggestions, loading, suggestions.takeIf { showSuggestions }.orEmpty(), action,
        deactivate = { active = false },
        maxQueueSize = maxQueueSize.takeUnless { it == MaxSongs.Unlimited }?.toInt(),
    )
}

private suspend fun loadShuffleRecommendations(
    source: List<Song>,
    loadSource: (suspend () -> List<Song>)?,
    isCurrent: () -> Boolean,
    amount: () -> RecommendationsNumber,
    parentalControl: () -> Boolean,
    player: Player?,
    context: Context,
): List<Song> = withContext(NzikDispatchers.DATA) {
    if (!isCurrent()) return@withContext emptyList<Song>()
    val tracks = loadSource?.invoke() ?: source
    if (!isCurrent()) return@withContext emptyList<Song>()
    val matches = loadLocalPlaylistRecommendations(tracks, amount(), isCurrent = isCurrent) {
        !parentalControl() || !it.title.hasExplicitPrefix()
    }.keys.toList()
    if (!isCurrent()) return@withContext emptyList<Song>()
    if (player == null || matches.isEmpty()) matches else {
        val allowedIds = player.excludeMediaItems(matches.map(Song::asMediaItem), context)
            .mapTo(HashSet(), MediaItem::mediaId)
        matches.filter { it.id in allowedIds }
    }
}

@Composable
internal fun CollectionSmartShuffleCount(active: Boolean, loading: Boolean, count: Int, modifier: Modifier = Modifier, startPadding: Dp = 0.dp) {
    AnimatedVisibility(active, modifier) {
        Row(modifier = Modifier.padding(start = startPadding), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painterResource(R.drawable.smart_shuffle),
                contentDescription = stringResource(R.string.recommendations_action_smart_shuffle),
                tint = colorPalette().textSecondary,
                modifier = Modifier.size(12.dp),
            )
            if (loading) InlineCircularLoader(Modifier.size(12.dp), color = colorPalette().textSecondary)
            else if (count > 0) {
                BasicText(
                    count.toString(), style = typography().xxxs.semiBold.copy(color = colorPalette().textSecondary),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal data class CollectionTrackRow<out T>(
    val original: IndexedValue<T>? = null,
    val recommendation: Song? = null,
) {
    fun key(trackKey: (T) -> String): String =
        recommendation?.let { "smart-shuffle:" + it.id } ?: trackKey(requireNotNull(original).value)
}

internal fun <T> collectionTrackRows(source: List<T>, recommendations: List<Song>): List<CollectionTrackRow<T>> {
    val placements = smartShuffleInsertionPositions(source.size, recommendations, Random(recommendations.hashCode()))
        .entries.groupBy({ it.value }, { it.key })
    return buildList(source.size + recommendations.size) {
        source.forEachIndexed { index, item ->
            placements[index].orEmpty().forEach { add(CollectionTrackRow(recommendation = it)) }
            add(CollectionTrackRow(original = IndexedValue(index, item)))
        }
        placements[source.size].orEmpty().forEach { add(CollectionTrackRow(recommendation = it)) }
    }
}

internal fun <T> CollectionSmartShuffle.trackRows(source: List<T>, query: String): List<CollectionTrackRow<T>> =
    collectionTrackRows(source, recommendations.filter { query.isBlank() || it.matchesCollectionSearch(query) })

@OptIn(ExperimentalFoundationApi::class, UnstableApi::class)
@Composable
internal fun CollectionRecommendationSong(
    song: Song,
    smartShuffle: CollectionSmartShuffle,
    navController: NavController,
    selectionActive: Boolean,
    modifier: Modifier = Modifier,
    displaySong: Song? = null,
    playbackTracks: () -> List<MediaItem>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val binder by rememberUpdatedState(LocalPlayerServiceBinder.current)
    val recommendation = remember(song) { song.asMediaItem.asSmartShuffleRecommendation(true) }
    val artistCredits = if (displaySong != null) {
        rememberSongRowArtistCredits(remember(song.id) { listOf(song.id) }).value[song.id].orEmpty()
    } else null
    SongItem(
        song = displaySong ?: song,
        observeStoredMetadata = displaySong == null,
        artistCredits = artistCredits,
        navController = navController,
        isRecommended = true,
        modifier = modifier,
        sourceMediaItem = { recommendation },
        onClick = {
            if (!selectionActive) {
                scope.launchMobileCollectionPlayback(context, { binder }, recommendation) {
                    val sources = playbackTracks() + recommendation
                    smartShuffle.mixPlayback(sources, sources.lastIndex).first
                }
            }
        },
    )
}
