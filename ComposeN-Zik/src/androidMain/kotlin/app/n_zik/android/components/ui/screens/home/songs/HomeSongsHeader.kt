package app.n_zik.android.components.ui.screens.home.songs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Alignment
import app.n_zik.android.R
import app.n_zik.android.components.glass.toolbar.GlassToolbarButtons
import app.n_zik.android.components.tab.controls.Search
import app.n_zik.android.components.tab.layout.TabHeader
import app.n_zik.android.components.tab.toolbar.Button
import app.n_zik.android.components.ui.collection.CollectionSmartShuffleCount
import app.n_zik.android.components.ui.screens.home.header.CollapsibleTitleRow
import app.n_zik.android.enums.library.BuiltInPlaylist
import app.n_zik.android.enums.library.FilterBy
import app.n_zik.android.components.ui.header.HeaderInfo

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
