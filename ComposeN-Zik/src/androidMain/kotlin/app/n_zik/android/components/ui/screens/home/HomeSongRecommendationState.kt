package app.n_zik.android.components.ui.screens.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.n_zik.android.bridge.library.SongRecommendations
import app.n_zik.android.enums.BuiltInPlaylist
import app.n_zik.android.enums.RecommendationsNumber
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.utils.smartShuffleInsertionPositions
import app.n_zik.android.playback.utils.smartShuffleRecommendationIds
import app.n_zik.android.utils.recommendationsNumberKey
import app.n_zik.android.utils.rememberPreference

internal data class HomeSongRecommendationState(
    val songs: State<List<Song>>,
    val positions: State<Map<Song, Int>>,
)

@Composable
internal fun rememberHomeSongRecommendations(
    builtInPlaylist: BuiltInPlaylist,
    isRecommendationEnabled: Boolean,
    items: List<Song>,
    isLoading: Boolean,
    parentalControlEnabled: () -> Boolean,
    onRecommendationsLoadingChange: (Boolean) -> Unit,
    onRecommendationLoadFinished: (Int) -> Unit,
): HomeSongRecommendationState {
    val recommendationsNumber by rememberPreference( recommendationsNumberKey, RecommendationsNumber.Adaptive )
    val songs = remember { mutableStateOf(emptyList<Song>()) }
    val positions = remember { mutableStateOf(emptyMap<Song, Int>()) }
    var relatedSongs by songs
    var relatedSongsPositions by positions
    LaunchedEffect(isRecommendationEnabled, items, isLoading) {
        if (isLoading && isRecommendationEnabled) return@LaunchedEffect
        val remoteSongs = items.filterNot(Song::isLocal)
        if (!isRecommendationEnabled || remoteSongs.isEmpty()) {
            relatedSongs = emptyList()
            onRecommendationsLoadingChange(false)
            if (isRecommendationEnabled) onRecommendationLoadFinished(0)
            return@LaunchedEffect
        }

        if (relatedSongs.isNotEmpty() &&
            relatedSongs.size >= recommendationsNumber.calculateAdaptiveRecommendations(items.size) * 0.8) {
            return@LaunchedEffect
        }

        onRecommendationsLoadingChange(true)

        val targetRecommendations = recommendationsNumber.calculateAdaptiveRecommendations(items.size)
        relatedSongs = loadHomeSongRecommendations(items, remoteSongs, targetRecommendations, parentalControlEnabled)
        relatedSongsPositions = smartShuffleInsertionPositions(items.size, relatedSongs)
        onRecommendationLoadFinished(smartShuffleRecommendationIds(items, relatedSongsPositions).size)

        onRecommendationsLoadingChange(false)
    }

    // Contract §10.1 (since 1.12.0, `library.recommendations`): the PC bridge shows the same
    // recommendations at the same positions, published as displayed, cleared when switched off
    LaunchedEffect( builtInPlaylist, isRecommendationEnabled, relatedSongsPositions ) {
        if (isRecommendationEnabled && relatedSongsPositions.isNotEmpty()) {
            SongRecommendations.publish( builtInPlaylist, relatedSongsPositions )
        } else {
            SongRecommendations.clear()
        }
    }
    DisposableEffect( Unit ) {
        onDispose { SongRecommendations.clear() }
    }
    return HomeSongRecommendationState(songs, positions)
}
