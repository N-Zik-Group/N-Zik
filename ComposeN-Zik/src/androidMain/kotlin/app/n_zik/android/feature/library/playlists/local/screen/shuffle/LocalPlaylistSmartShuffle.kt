package app.n_zik.android.feature.library.playlists.local.screen.shuffle

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.components.PositionLock
import app.n_zik.android.app.navigation.tabs.playback.showSmartShuffleResult
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.models.Song
import app.n_zik.android.playback.utils.smartShuffleRecommendationIds
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.library.playlists.actions.isSmartShuffleSeed
import app.n_zik.android.feature.library.playlists.actions.loadLocalPlaylistRecommendations
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.suggestions.YouTubePlaylistSuggestions

@Composable
internal fun localPlaylistSmartShuffleAction(
    context: Context,
    items: List<Song>,
    podcastBrowseId: String?,
    onDeviceOnly: Boolean,
    offlineMode: Boolean,
    parentalControlEnabled: Boolean,
    recommendationsNumber: RecommendationsNumber,
    suggestions: YouTubePlaylistSuggestions?,
    generation: Long,
    enabledState: MutableState<Boolean>,
    relatedSongsState: MutableState<Map<Song, Int>>,
    loadingState: MutableState<Boolean>,
    positionLock: PositionLock,
): MenuIcon? {
    var isRecommendationEnabled by enabledState
    var relatedSongs by relatedSongsState
    var isRecommendationsLoading by loadingState
    var reportRecommendationResult by remember { mutableStateOf(false) }

    val networkAvailable by NetworkQualityHelper.isNetworkAvailableComposable(context)
    val recommendationSeedIds = remember(items) {
        items.asSequence().filter(Song::isSmartShuffleSeed).map(Song::id).toSet()
    }
    val canStartRecommendations = podcastBrowseId == null && !onDeviceOnly && !offlineMode && networkAvailable &&
        hasRecommendationSource(recommendationSeedIds, suggestions, items)
    val showRecommendationButton = podcastBrowseId == null && !onDeviceOnly
    val recommendationButton = SmartShuffleButton(enabledState, canStartRecommendations) {
        reportRecommendationResult = it
    }

    LaunchedEffect(
        isRecommendationEnabled, canStartRecommendations, recommendationSeedIds, items.size,
        recommendationsNumber, parentalControlEnabled, suggestions, generation,
    ) {
        relatedSongs = emptyMap()
        if (!isRecommendationEnabled || !canStartRecommendations) {
            isRecommendationsLoading = false
            if (!canStartRecommendations) {
                if (reportRecommendationResult) showSmartShuffleResult(0)
                reportRecommendationResult = false
                isRecommendationEnabled = false
            }
            return@LaunchedEffect
        }

        isRecommendationsLoading = true
        try {
            val matches = loadLocalPlaylistRecommendations(
                items, recommendationsNumber,
                linkedSuggestions = suggestions?.let { it::load },
                isCurrent = { generation == Innertube.browseSessionGeneration.value },
            ) {
                !parentalControlEnabled || !it.title.hasExplicitPrefix()
            }
            if (generation != Innertube.browseSessionGeneration.value) return@LaunchedEffect
            relatedSongs = matches
            positionLock.isFirstIcon = true
            if (reportRecommendationResult) {
                reportRecommendationResult = false
                showSmartShuffleResult(smartShuffleRecommendationIds(items, relatedSongs).size)
            }
        } finally {
            isRecommendationsLoading = false
        }
    }
    return recommendationButton.takeIf { showRecommendationButton }
}

private fun hasRecommendationSource(
    seedIds: Set<String>,
    suggestions: YouTubePlaylistSuggestions?,
    items: List<Song>,
): Boolean = seedIds.isNotEmpty() || (suggestions != null && items.isNotEmpty())

private class SmartShuffleButton(
    enabledState: MutableState<Boolean>,
    private val canStartRecommendations: Boolean,
    private val onToggle: (Boolean) -> Unit,
) : MenuIcon {
    private var isRecommendationEnabled by enabledState

    override val iconId = R.drawable.smart_shuffle
    override val isEnabled get() = isRecommendationEnabled || canStartRecommendations
    override val menuToggleState: Boolean get() = isRecommendationEnabled
    override val menuIconTitle: String
        @Composable get() = stringResource(R.string.recommendations_action_smart_shuffle)
    override val color
        @Composable get() = if (isRecommendationEnabled) colorPalette().accent else colorPalette().text
    override fun onShortClick() {
        if (isRecommendationEnabled || canStartRecommendations) {
            isRecommendationEnabled = !isRecommendationEnabled
            onToggle(isRecommendationEnabled)
        }
    }
}
