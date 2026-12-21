package app.n_zik.android.feature.home.screen.artist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.glass.toolbar.GlassToolbarButtons
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.layout.TabHeader
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.CollectionSmartShuffleCount
import app.n_zik.android.feature.home.screen.grid.HomeCollectionOriginFilter
import app.n_zik.android.feature.home.screen.header.CollapsibleTitleRow
import app.n_zik.android.feature.home.screen.header.GlassHomeChips
import app.n_zik.android.feature.library.options.ArtistsType
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.design.header.HeaderInfo

@Composable
internal fun HomeArtistsHeader(
    titleOffsetState: MutableFloatState,
    titleHeightState: MutableIntState,
    search: Search,
    artistCount: () -> Int,
    toolbarButtons: List<Button>,
    smartShuffle: CollectionSmartShuffle,
    chips: List<Pair<ArtistsType, String>>,
    artistType: ArtistsType,
    onArtistTypeChanged: (ArtistsType) -> Unit,
    showOriginFilter: Boolean,
    filterBy: () -> FilterBy,
    onFilterChanged: (FilterBy) -> Unit,
    menuState: MenuState,
    exportDialog: @Composable () -> Unit,
) {
    Column {
        Column {
            search.HeaderContent {
                CollapsibleTitleRow(titleOffsetState, titleHeightState) {
                    TabHeader(R.string.library_artists_title) {
                        HeaderInfo(artistCount().toString(), R.drawable.people)
                    }
                }
            }
            exportDialog()
            GlassToolbarButtons(toolbarButtons)
            search.SearchBar(this)
            CollectionSmartShuffleCount(
                smartShuffle.active, smartShuffle.loading, smartShuffle.extraCount,
                Modifier.align(Alignment.CenterHorizontally),
            )
        }

        Column {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 8.dp).fillMaxWidth(),
            ) {
                GlassHomeChips(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp),
                    chips = chips,
                    currentValue = artistType,
                    onValueUpdate = onArtistTypeChanged,
                    modifier = Modifier.weight(1f),
                )
            }
            HomeCollectionOriginFilter(
                visible = showOriginFilter,
                selected = filterBy,
                onSelected = onFilterChanged,
                menuState = menuState,
            )
        }
    }
}
