package app.n_zik.android.feature.library.playlists.local.screen.header

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.glass.controls.GlassControlOverflowColumn
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.feature.home.screen.header.GlassHomeChips
import app.n_zik.android.data.database.mappings.canBookmarkPlaylist
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.feature.rewind.data.RewindPlaylists.rewindDisplayName
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.design.items.Playlist
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.px

@UnstableApi
@Composable
internal fun LocalPlaylistHeaderContent(
    playlist: Playlist?,
    glassSettings: GlassSettings,
    glassActions: Boolean,
    bookmark: Button,
    shuffle: Button,
    recommendationButton: Button?,
    artworkLoading: Boolean,
    songCount: Int,
    disableScrollingText: () -> Boolean,
    thumbnailUrl: State<String>,
    showDeviceBadge: () -> Boolean,
    itemsOnDisplay: List<Song>,
    recommendationsOnDisplay: Set<String>,
    songProjectionReady: Boolean,
    isPreview: Boolean,
    isRecommendationEnabled: Boolean,
    recommendationsLoading: State<Boolean>,
    showDeviceChips: Boolean,
    onDeviceOnly: Boolean,
    onDeviceSelectedChange: (Boolean) -> Unit,
    search: Search,
    toolbar: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val playlistThumbnailSizeDp = Dimensions.thumbnails.playlist
    val playlistThumbnailSizePx = playlistThumbnailSizeDp.px
    GlassControlOverflowColumn {
        LocalPlaylistHeader(
            title = { context.rewindDisplayName(cleanPrefix(playlist?.name ?: "")) },
            glassSettings = glassSettings,
            glassActions = glassActions,
            bookmark = { bookmark.takeIf { canBookmarkPlaylist(playlist) } },
            shuffle = shuffle,
            recommendation = recommendationButton,
            artwork = {
                LocalPlaylistHeaderArtwork(
                    loading = artworkLoading,
                    playlist = playlist,
                    songCount = songCount,
                    playlistThumbnailSizeDp = playlistThumbnailSizeDp,
                    playlistThumbnailSizePx = playlistThumbnailSizePx,
                    disableScrollingText = disableScrollingText,
                    thumbnailUrl = { thumbnailUrl.value.takeIf(String::isNotEmpty) },
                    showDeviceBadge = showDeviceBadge,
                )
            },
            summary = {
                LocalPlaylistHeaderSummary(
                    itemsOnDisplay = itemsOnDisplay,
                    recommendationsOnDisplay = recommendationsOnDisplay,
                    songProjectionReady = songProjectionReady,
                    isPreview = isPreview,
                    isRecommendationEnabled = isRecommendationEnabled,
                    isRecommendationsLoading = { recommendationsLoading.value },
                )
            },
        )
        toolbar()
        if (showDeviceChips) GlassHomeChips(
            chips = listOf(
                false to stringResource(R.string.common_option_all),
                true to stringResource(R.string.library_on_device_title),
            ),
            currentValue = onDeviceOnly,
            onValueUpdate = onDeviceSelectedChange,
            contentPadding = PaddingValues(horizontal = 16.dp),
        )
        Column { search.SearchBar(this) }
    }
}
