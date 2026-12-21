package app.n_zik.android.feature.home.screen.songs.recommendations

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateList

import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.data.settings.recommendationsNumberKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.integration.bridge.library.SongRecommendations
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.utils.smartShuffleInsertionPositions
import app.n_zik.android.playback.utils.smartShuffleRecommendationIds
import app.n_zik.innertube.Innertube

@Composable
internal fun rememberHomeSongRecommendations(
    builtInPlaylist: BuiltInPlaylist,
    generation: Long,
    isRecommendationEnabled: Boolean,
    items: List<Song>,
    itemsOnDisplay: SnapshotStateList<Song>,
    recommendationsOnDisplay: MutableState<Set<String>>,
    isLoading: Boolean,
    parentalControlEnabled: Boolean,
    onRecommendationsLoadingChange: (Boolean) -> Unit,
    onRecommendationLoadFinished: (Int) -> Unit,
): Map<Song, Int> {
    val amount by rememberPreference(recommendationsNumberKey, RecommendationsNumber.Adaptive)
    val sourceIds = remember(items) { items.map(Song::id) }
    var positions by remember(builtInPlaylist, sourceIds, generation, isRecommendationEnabled, amount, parentalControlEnabled, isLoading) {
        mutableStateOf(emptyMap<Song, Int>())
    }
    val isCurrent = { generation == Innertube.browseSessionGeneration.value }
    LaunchedEffect(builtInPlaylist, sourceIds, generation, isRecommendationEnabled, amount, parentalControlEnabled, isLoading) {
        if (!isRecommendationEnabled || isLoading || positions.isNotEmpty()) {
            onRecommendationsLoadingChange(false)
            return@LaunchedEffect
        }
        val remoteSongs = items.filterNot(Song::isLocal)
        if (remoteSongs.isEmpty()) {
            onRecommendationsLoadingChange(false)
            onRecommendationLoadFinished(0)
            return@LaunchedEffect
        }
        onRecommendationsLoadingChange(true)
        try {
            val songs = loadHomeSongRecommendations(
                items, remoteSongs, amount.calculateAdaptiveRecommendations(items.size),
                parentalControlEnabled = parentalControlEnabled, isCurrent = isCurrent,
            )
            if (!isCurrent()) return@LaunchedEffect
            positions = smartShuffleInsertionPositions(items.size, songs)
            onRecommendationLoadFinished(smartShuffleRecommendationIds(items, positions).size)
        } finally {
            onRecommendationsLoadingChange(false)
        }
    }

    DisposableEffect(builtInPlaylist, generation, positions) {
        val release = if (positions.isNotEmpty()) SongRecommendations.publish(builtInPlaylist, positions, generation) else null
        onDispose {
            release?.invoke()
            val staleIds = recommendationsOnDisplay.value
            if (staleIds.isNotEmpty()) Snapshot.withMutableSnapshot {
                itemsOnDisplay.removeAll { it.id in staleIds }
                recommendationsOnDisplay.value = emptySet()
            }
        }
    }
    return positions
}
