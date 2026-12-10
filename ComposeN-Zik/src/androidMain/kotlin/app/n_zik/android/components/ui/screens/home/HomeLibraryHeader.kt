package app.n_zik.android.components.ui.screens.home

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.n_zik.android.R
import app.n_zik.android.components.glass.GlassToolbarButtons
import app.n_zik.android.components.tab.Search
import app.n_zik.android.components.ui.CollectionSmartShuffle
import app.n_zik.android.components.ui.CollectionSmartShuffleCount
import app.n_zik.android.enums.PlaylistsType
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.ui.components.tab.TabHeader
import app.n_zik.android.ui.components.tab.toolbar.Button

@Composable
internal fun HomeLibraryHeader(
    titleOffsetState: MutableFloatState,
    titleHeightState: MutableIntState,
    search: Search,
    displayedGrid: List<PlaylistPreview>?,
    toolbarButtons: List<Button>,
    smartShuffle: CollectionSmartShuffle,
    chips: List<Pair<PlaylistsType, String>>,
    playlistType: PlaylistsType,
    onPlaylistTypeChanged: (PlaylistsType) -> Unit,
    subfilterKind: () -> HomeLibrarySubfilter?,
    subfilterContent: @Composable (HomeLibrarySubfilter) -> Unit,
    exportDialog: @Composable () -> Unit,
    createPlaylist: @Composable () -> Unit,
    deletionConfirmation: @Composable () -> Unit,
) {
    Column {
        Column {
            search.HeaderContent {
                CollapsibleTitleRow(titleOffsetState, titleHeightState) {
                    TabHeader(R.string.library_playlists_title) {
                        HomeLibraryPlaylistCount(displayedGrid)
                    }
                }
            }
            exportDialog()
            createPlaylist()
            deletionConfirmation()

            GlassToolbarButtons(toolbarButtons)
            search.SearchBar(this)
            CollectionSmartShuffleCount(
                smartShuffle.active, smartShuffle.loading, smartShuffle.extraCount,
                Modifier.align(Alignment.CenterHorizontally),
            )
        }

        HomeLibraryPlaylistFilters(
            chips = chips,
            selected = playlistType,
            onSelectionChange = onPlaylistTypeChanged,
            subfilterKind = subfilterKind,
            subfilterContent = subfilterContent,
        )
    }
}
