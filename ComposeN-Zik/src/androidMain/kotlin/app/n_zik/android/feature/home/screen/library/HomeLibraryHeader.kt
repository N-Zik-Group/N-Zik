package app.n_zik.android.feature.home.screen.library

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSize
import app.n_zik.android.feature.settings.dialog.home.HomeLibraryToolbarSettingsDialog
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
import app.n_zik.android.feature.home.screen.header.CollapsibleTitleRow
import app.n_zik.android.feature.library.options.PlaylistsType
import app.n_zik.android.data.models.library.PlaylistPreview

@Composable
internal fun HomeLibraryHeader(
    titleOffsetState: MutableFloatState,
    titleHeightState: MutableIntState,
    search: Search,
    displayedGrid: List<LibraryPlaylistRow>?,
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

@Composable
internal fun homeLibraryToolbarButtons(
    playlistType: PlaylistsType,
    youtubeLibraryFilter: YouTubeLibraryFilter,
    menuState: MenuState,
    itemSelector: ItemSelector<PlaylistPreview>,
    hasTracksToAdd: Boolean,
    hasVisibleRows: () -> Boolean,
    hasEligibleSelection: () -> Boolean,
    hasPlayer: Boolean,
    showSync: Boolean,
    sort: Button,
    positionLock: Button?,
    sync: Button,
    search: Button,
    shuffle: MenuIcon,
    smartShuffle: MenuIcon,
    playNext: MenuIcon,
    enqueue: MenuIcon,
    deletePlaylistsButton: MenuIcon,
    itemSize: ItemSize,
    openExport: () -> Unit,
    importDialogOpen: Boolean,
    openImport: (() -> Unit) -> Unit,
    openPicker: ((() -> Unit)?) -> Unit,
    openCreate: () -> Unit,
): List<Button> {
    val toolbarTab = when (playlistType) {
        PlaylistsType.OnDevice -> "dev"
        PlaylistsType.YTPlaylist -> "yt"
        PlaylistsType.PinnedPlaylist -> "pin"
        PlaylistsType.MonthlyPlaylist -> "rw"
        PlaylistsType.History -> "history"
        PlaylistsType.Playlist -> "all"
    }
    val toolbarOrder = HomeLibraryToolbarSettingsDialog.portableLists().getValue(toolbarTab).visibleHomeToolbarIds()
    val playlistAnchor = playlistActionsAnchor(toolbarOrder)
    val addPlaylistAction = rememberCollectionAddAction(
        sourceId = "library",
        menuState = menuState,
        canImportCollection = "import_menu" in toolbarOrder && playlistType != PlaylistsType.OnDevice,
        hasTracks = "add_to_playlist" in toolbarOrder && hasTracksToAdd,
        supportsAdd = "add_to_playlist" in toolbarOrder,
        supportsExport = "export_dialog" in toolbarOrder && playlistType != PlaylistsType.OnDevice,
        importFromCurrentCollection = false,
        canExport = "export_dialog" in toolbarOrder && (playlistType != PlaylistsType.OnDevice && hasTracksToAdd),
        openExport = openExport,
        importDialogOpen = importDialogOpen,
        openImport = openImport,
        openPicker = openPicker,
        openCreate = openCreate,
    )

    return buildList {
        toolbarOrder.forEach { id ->
            when (id) {
                "sort" -> add(sort)
                "position_lock" -> positionLock?.let(::add)
                "sync" -> if (showSync) add(sync)
                "search" -> add(search)
                "shuffle" -> add(itemSelector.guard(shuffle) { hasPlayer && hasTracksToAdd })
                "smart_shuffle" -> if (playlistType != PlaylistsType.YTPlaylist ||
                    youtubeLibraryFilter != YouTubeLibraryFilter.Podcasts
                ) add(smartShuffle)
                "item_selector" -> add(itemSelector.guard(itemSelector) { itemSelector.isActive || hasVisibleRows() })
                "play_next" -> add(itemSelector.guard(playNext) { hasPlayer && hasTracksToAdd })
                "enqueue" -> add(itemSelector.guard(enqueue) { hasPlayer && hasTracksToAdd })
                playlistAnchor -> add(addPlaylistAction)
                "delete_playlists" -> add(itemSelector.guard(deletePlaylistsButton, hasEligibleSelection))
                "display" -> itemSize.displayButton?.let { add(it) }
            }
        }
    }
}
