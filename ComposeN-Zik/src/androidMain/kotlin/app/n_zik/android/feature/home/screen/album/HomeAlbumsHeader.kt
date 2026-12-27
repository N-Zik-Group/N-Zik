package app.n_zik.android.feature.home.screen.album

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
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.visibleHomeToolbarIds
import app.n_zik.android.design.glass.toolbar.GlassToolbarButtons
import app.n_zik.android.feature.library.playlists.menu.actions.playlistActionsAnchor
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.layout.TabHeader
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.collection.CollectionSmartShuffle
import app.n_zik.android.design.collection.CollectionSmartShuffleCount
import app.n_zik.android.feature.home.screen.grid.HomeCollectionOriginFilter
import app.n_zik.android.feature.home.screen.header.CollapsibleTitleRow
import app.n_zik.android.feature.home.screen.header.GlassHomeChips
import app.n_zik.android.feature.library.options.AlbumsType
import app.n_zik.android.feature.library.options.FilterBy
import app.n_zik.android.models.Album
import app.n_zik.android.design.header.HeaderInfo

@Composable
internal fun HomeAlbumsHeader(
    titleOffsetState: MutableFloatState,
    titleHeightState: MutableIntState,
    search: Search,
    albumCount: () -> Int,
    toolbarButtons: List<Button>,
    smartShuffle: CollectionSmartShuffle,
    chips: List<Pair<AlbumsType, String>>,
    albumType: AlbumsType,
    onAlbumTypeChanged: (AlbumsType) -> Unit,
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
                    TabHeader(R.string.library_albums_title) {
                        HeaderInfo(albumCount().toString(), R.drawable.album)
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
                    currentValue = albumType,
                    onValueUpdate = onAlbumTypeChanged,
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

@Composable
internal fun homeAlbumToolbarButtons(
    albumType: AlbumsType,
    menuState: MenuState,
    itemSelector: ItemSelector<Album>,
    gridReady: Boolean,
    hasPlaylistTargets: Boolean,
    hasVisibleRows: () -> Boolean,
    hasPlaybackTargets: () -> Boolean,
    showSync: Boolean,
    sort: Button,
    positionLock: Button?,
    sync: Button,
    search: Button,
    randomizer: Button,
    shuffle: MenuIcon,
    smartShuffle: MenuIcon,
    playNext: MenuIcon,
    enqueue: MenuIcon,
    itemSize: ItemSize,
    openPicker: ((() -> Unit)?) -> Unit,
    openExport: () -> Unit,
): List<Button> {
    val toolbarTab = when (albumType) {
        AlbumsType.OnDevice -> "dev"
        AlbumsType.Favorites -> "favs"
        AlbumsType.Disliked -> "disliked"
        AlbumsType.History -> "history"
        else -> "all"
    }
    val toolbarOrder = HomeAlbumsToolbarSettingsDialog.portableLists().getValue(toolbarTab).visibleHomeToolbarIds()
    val playlistAnchor = playlistActionsAnchor(toolbarOrder)
    val playlistActions = rememberCollectionAddAction(
        sourceId = "home-albums",
        menuState = menuState,
        canImportCollection = false,
        hasTracks = "add_to_playlist" in toolbarOrder && gridReady && hasPlaylistTargets,
        supportsAdd = "add_to_playlist" in toolbarOrder,
        supportsExport = "export_dialog" in toolbarOrder && albumType != AlbumsType.OnDevice,
        importFromCurrentCollection = false,
        canExport = "export_dialog" in toolbarOrder && (gridReady && albumType != AlbumsType.OnDevice && hasPlaylistTargets),
        openImport = {},
        openPicker = openPicker,
        openExport = openExport,
    )

    return buildList {
        toolbarOrder.forEach { id ->
            when (id) {
                "sort" -> add(sort)
                "position_lock" -> positionLock?.let(::add)
                "sync" -> if (showSync) add(sync)
                "search" -> add(search)
                "randomizer" -> add(randomizer)
                "shuffle" -> add(itemSelector.guard(shuffle, hasPlaybackTargets))
                "smart_shuffle" -> add(smartShuffle)
                "item_selector" -> add(itemSelector.guard(itemSelector) { itemSelector.isActive || (gridReady && hasVisibleRows()) })
                "play_next" -> add(itemSelector.guard(playNext, hasPlaybackTargets))
                "enqueue" -> add(itemSelector.guard(enqueue, hasPlaybackTargets))
                playlistAnchor -> add(playlistActions)
                "display" -> itemSize.displayButton?.let { add(it) }
            }
        }
    }
}
