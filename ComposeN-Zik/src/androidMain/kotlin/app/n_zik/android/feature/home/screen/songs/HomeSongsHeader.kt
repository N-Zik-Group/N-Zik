package app.n_zik.android.feature.home.screen.songs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Alignment
import app.n_zik.android.R
import app.n_zik.android.design.glass.toolbar.GlassToolbarButtons
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.layout.TabHeader
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.design.collection.CollectionSmartShuffleCount
import app.n_zik.android.feature.home.screen.header.CollapsibleTitleRow
import app.n_zik.android.feature.library.options.BuiltInPlaylist
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.design.header.HeaderInfo

@Composable
internal fun HomeSongsHeader(
    titleOffsetState: MutableFloatState,
    titleHeightState: MutableIntState,
    search: Search,
    songCount: () -> Int,
    showRecommendations: Boolean,
    isRecommendationsLoading: Boolean,
    recommendationCount: Int,
    buttons: List<Button>,
    builtInPlaylist: BuiltInPlaylist,
    showOnDeviceChip: Boolean,
    showOriginFilter: Boolean,
    filterBy: () -> FilterBy,
    onPlaylistChanged: (BuiltInPlaylist) -> Unit,
    onFilterChanged: (FilterBy) -> Unit,
    dialogs: @Composable () -> Unit,
) {
    Column {
        search.HeaderContent {
            CollapsibleTitleRow(titleOffsetState, titleHeightState) {
                TabHeader(R.string.library_songs_title) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HeaderInfo(songCount().toString(), R.drawable.musical_notes)
                        }
                        CollectionSmartShuffleCount(
                            showRecommendations, isRecommendationsLoading, recommendationCount,
                        )
                    }
                }
            }
        }
        dialogs()
        GlassToolbarButtons(buttons)
        HomeSongsFilters(
            builtInPlaylist = builtInPlaylist,
            showOnDeviceChip = showOnDeviceChip,
            showOriginFilter = showOriginFilter,
            filterBy = filterBy,
            onPlaylistChanged = onPlaylistChanged,
            onFilterChanged = onFilterChanged,
        )
        search.SearchBar(columnScope = this)
    }
}
