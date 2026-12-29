package app.n_zik.android.feature.library.albums.menu

import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.core.media.withPlaybackAlbum
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.ondevice.DeviceLibraryResults
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.actions.OpenEntityMenuAction
import app.n_zik.android.design.menu.actions.artistMoreFromTitle
import app.n_zik.android.design.menu.actions.artistSearchMenuAction
import app.n_zik.android.design.menu.actions.collectionQueueActions
import app.n_zik.android.design.menu.actions.navigateToMenuEntity
import app.n_zik.android.design.menu.entries.ListMenuItems
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.entries.gridMenuItems
import app.n_zik.android.design.menu.sheet.MenuSheetSurface
import app.n_zik.android.design.menu.state.EntityMenuSnapshot
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.menu.state.ObserveEntityMenuSnapshot
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.design.menu.state.withMenuGuestLock
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.toast.ToastRelay
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumAuthorsDialog
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumCoverDialog
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumTitleDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.innertube.YtMusic

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
class AlbumItemMenu private constructor(
    private val navController: NavController,
    album: Album,
    private val binder: PlayerServiceModern.Binder?,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>
) : Menu {

    private val snapshot = EntityMenuSnapshot(album, getActiveProfile(appContext()), Album::id)
    private val album: Album get() = snapshot.value

    companion object {
        @Composable
        operator fun invoke(
            navController: NavController,
            album: Album,
            binder: PlayerServiceModern.Binder?
        ): AlbumItemMenu =
            AlbumItemMenu(
                navController = navController,
                album = album,
                binder = binder,
                menuState = LocalMenuState.current,
                styleState = rememberPreference(menuStyleKey, MenuStyle.List)
            )
    }

    private var buttons: List<Button> = emptyList()
    private var offlineMode = false
    private var trailingManagementActions = 4
    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() = ListMenu(buttons, trailingManagementActions)

    @Composable
    private fun ListMenu(buttons: List<Button>, trailingManagementActions: Int) = ListMenu.Menu(title = null, showDragHandle = false) {
        val sections = AlbumMenuSections(buttons, isDeviceAlbumId(album.id), trailingManagementActions)
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.ListMenuItems(sections.playback, sections::include)
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        buttons.ListMenuItems(sections.management, sections::include)
        buttons.ListMenuItems(sections.additionalManagement, sections::include)
        if (sections.hasNavigation) {
            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            buttons.ListMenuItems(sections.navigation, sections::include)
        }
    }

    @Composable
    override fun GridMenu() = GridMenu(buttons, trailingManagementActions)

    @Composable
    private fun GridMenu(buttons: List<Button>, trailingManagementActions: Int) = GridMenu.Menu(title = null, showDragHandle = false) {
        val sections = AlbumMenuSections(buttons, isDeviceAlbumId(album.id), trailingManagementActions)
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        }
        gridMenuItems(buttons, sections.playback, sections::include)
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
        }
        gridMenuItems(buttons, sections.management, sections::include)
        gridMenuItems(buttons, sections.additionalManagement, sections::include)
        if (sections.hasNavigation) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            }
            gridMenuItems(buttons, sections.navigation, sections::include)
        }
    }

    @Composable
    override fun MenuComponent() {
        if (!ObserveEntityMenuSnapshot(snapshot, { Database.albumTable.findById(it) }, menuState::hide)) return
        offlineMode = OfflineMode.enabled(appContext())
        val coroutineScope = rememberCoroutineScope()
        val changeTitle = ChangeAlbumTitleDialog { album }
        val changeAuthors = ChangeAlbumAuthorsDialog { album }
        val changeCover = if (isDeviceAlbumId(album.id)) ChangeAlbumCoverDialog.forAlbumDetails { album }
        else ChangeAlbumCoverDialog { album }
        val changeId = ChangeAlbumBrowseIdDialog(menuState = menuState) { album }

        val (deviceGroup, availableSongs, playbackSongs) = observeAlbumSongs()
        val songs = availableSongs.orEmpty()

        val headerArtists by observeHeaderArtists(deviceGroup)
        val profilePreferences = LocalContext.current.preferences
        val creditedArtists by rememberAlbumMenuArtists(
            album.authorsText.takeUnless { deviceGroup },
            headerArtists,
            profilePreferences
        )
        val firstDeviceSongId = songs.firstOrNull()?.id?.takeIf { deviceGroup }
        val deviceArtists by produceState(emptyList<Artist>(), firstDeviceSongId) {
            value = withContext(NzikDispatchers.DATA) {
                firstDeviceSongId?.let { Database.artistTable.findBySongIdDirect(it) }
                    .orEmpty().filter { isDeviceArtistId(it.id) }
            }
        }
        val artistToEdit = if (deviceGroup) null else creditedArtists.singleOrNull()
        val changeArtistId = ChangeArtistBrowseIdDialog(menuState = menuState, allowInsert = true) { artistToEdit }
        val editArtistId = changeArtistId.takeIf { artistToEdit != null }

        val downloadAll = DownloadAllSongsDialog.forCollection { playbackSongs.orEmpty() }
        val deleteAll = DeleteAllDownloadedSongsDialog { songs }
        val (playNext, enqueue) = collectionQueueActions(appContext(), menuState, { binder?.captureMenuQueueEdit() }, playbackSongs, queueAvailable = binder != null) {
            albumMediaItem(it, deviceGroup)
        }
        val addToPlaylist = PlaylistsMenu.init(
            navController = navController,
            mediaItems = { playbackSongs.orEmpty().map { it.asMediaItem } },
            localDestinationsOnly = deviceGroup,
            onFailure = { _, _ -> },
            finalAction = { menuState.hide() }
        )

        val shuffle = SongShuffler.fromMediaItems {
            playbackSongs.orEmpty().map { albumMediaItem(it, deviceGroup) }
        }.withMenuGuestLock(enabled = binder != null && playbackSongs?.isEmpty() != true)

        val onDevice = isDeviceAlbumId(album.id)
        val updatedButtons = buildList<Button> {
            add(whenSongsLoaded(shuffle, availableSongs))
            add(playNext)
            add(enqueue)
            add(addToPlaylist.withMenuClick(enabledWhen = { !playbackSongs.isNullOrEmpty() }, onClick = addToPlaylist::onShortClick))
            if (onDevice) {
                add(changeTitle)
                add(changeCover)
            } else {
                add(whenSongsLoaded(downloadAll, availableSongs))
                add(whenSongsLoaded(deleteAll, availableSongs))
            }

            add(OpenEntityMenuAction(
                navController, menuState, NavRoutes.album, album.id, R.drawable.album, R.string.album_action_open,
            ))
            val linkedArtists = if (onDevice) deviceArtists else creditedArtists
            linkedArtists.forEach { artist ->
                add(artistButton(artist, onDevice) {
                    navigateToAlbumMenuArtist(
                        artist, album.authorsText, headerArtists.orEmpty(), profilePreferences,
                        menuState, navController, coroutineScope,
                    )
                })
            }

            albumMenuArtistFallbackNames(album.authorsText, headerArtists.orEmpty(), linkedArtists)
                .forEach { name -> add(artistSearchMenuAction(name, navController, menuState)) }

            if (!onDevice) {
                add(changeTitle)
                add(changeAuthors)
                add(changeCover)
                add(changeId)
                editArtistId?.let(::add)
            }
        }

        val updatedTrailingManagementActions = if (editArtistId != null) 5 else 4
        buttons = updatedButtons
        trailingManagementActions = updatedTrailingManagementActions

        MenuSheetSurface {
            downloadAll.Render()
            deleteAll.Render()
            changeTitle.Render()
            changeAuthors.Render()
            changeCover.Render()
            changeId.Render()
            changeArtistId.Render()
            SavedAlbumMenuHeader(album = album, ownerProfile = this@AlbumItemMenu.snapshot.profile)

            AlbumMenuButtons(updatedButtons, updatedTrailingManagementActions)
        }
    }

    @Composable
    private fun AlbumMenuButtons(items: List<Button>, trailingActions: Int) {
        if (menuStyle == MenuStyle.List) ListMenu(items, trailingActions)
        else GridMenu(items, trailingActions)
    }

    private fun artistButton(artist: Artist, onDevice: Boolean, openOnline: () -> Unit): MenuIcon =
        object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int = R.drawable.people
            override val messageId: Int = R.string.library_artists_title
            @get:Composable
            override val menuIconTitle: String get() = artistMoreFromTitle(artist.name)

            override fun onShortClick() {
                if (onDevice) navigateToMenuEntity(navController, menuState, NavRoutes.artist, artist.id)
                else openOnline()
            }
        }

    private fun albumMediaItem(song: Song, deviceGroup: Boolean) = song.asMediaItem
        .withHistorySource("album", album.id, album.cleanTitle(), album.thumbnailUrl)
        .let { if (deviceGroup) it else it.withPlaybackAlbum(album.id, album.cleanTitle()) }

    private fun whenSongsLoaded(action: MenuIcon, availableSongs: List<Song>?): MenuIcon = action.withMenuClick {
        if (availableSongs == null) ToastRelay.loadingWarning() else action.onShortClick()
    }

    private data class AlbumSongs(
        val deviceGroup: Boolean,
        val available: List<Song>?,
        val playable: List<Song>?,
    )

    @Composable
    private fun observeAlbumSongs(): AlbumSongs {
        val mappedSongs by remember(album.id) {
            Database.songAlbumMapTable
                .allSongsOf(album.id)
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle<List<Song>?>(null, context = NzikDispatchers.DATA)

        val deviceGroup = isDeviceAlbumId(album.id)
        val profile = getActiveProfile(LocalContext.current)
        val snapshot by remember(profile) { DeviceLibraryResults.forProfile(profile) }
            .collectAsStateWithLifecycle(DeviceLibraryResults.current(profile))
        val eligible = snapshot?.albumSongIds?.get(album.id).orEmpty()
        val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
        val availableSongs = mappedSongs?.takeUnless { deviceGroup && snapshot == null }
            ?.filter { it.isLocal == deviceGroup && (!deviceGroup || it.id in eligible) }
        return AlbumSongs(deviceGroup, availableSongs, albumMenuPlaybackSongs(availableSongs, parentalControlEnabled))
    }

    @Composable
    private fun observeHeaderArtists(deviceGroup: Boolean) =
        produceState<List<Artist>?>(null, album.id, offlineMode) {
            if (!deviceGroup && !offlineMode && !album.id.startsWith("LOCAL_ALBUM_")) {
                value = withContext(NzikDispatchers.DATA) {
                    YtMusic.getAlbum(album.id.removePrefix(MODIFIED_PREFIX), withSongs = false)
                        .getOrNull()?.album?.authors.toAlbumCreditArtists()
                }
            } else {
                value = emptyList()
            }
        }

}

internal fun albumMenuPlaybackSongs(songs: List<Song>?, parentalControlEnabled: Boolean): List<Song>? =
    if (parentalControlEnabled) songs?.filterNot {
        it.title.hasExplicitPrefix() || it.title.startsWith(EXPLICIT_PREFIX, ignoreCase = true)
    } else songs

internal fun currentAlbumShareUrl(album: Album): String? {
    val id = album.id.removePrefix(MODIFIED_PREFIX)
    if (id.isBlank() || id.startsWith("LOCAL_")) return null
    return album.shareUrl?.takeUnless { album.id.startsWith(MODIFIED_PREFIX) }
        ?: "https://music.youtube.com/browse/${Uri.encode(id)}"
}
