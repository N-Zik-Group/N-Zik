@file:JvmName("OnlineAlbumItemMenuKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.library.albums.menu

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.graph.LibraryBrowseKind
import app.n_zik.android.app.navigation.graph.rememberLibraryBrowseDestination
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.app.navigation.tabs.playback.shuffleMenuQueueApplied
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.core.media.withPlaybackAlbum
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.database.queries.storeAlbumSourceMembership
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.youtube.playlist.loadPlaylistTrackContinuations
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.icons.shuffleButtonIconRes
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.actions.OpenEntityMenuAction
import app.n_zik.android.design.menu.actions.artistMoreFromTitle
import app.n_zik.android.design.menu.actions.artistSearchMenuAction
import app.n_zik.android.design.menu.actions.collectionQueueActions
import app.n_zik.android.design.menu.entries.ListMenuItems
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.entries.gridMenuItems
import app.n_zik.android.design.menu.sheet.MenuSheetSurface
import app.n_zik.android.design.menu.sheet.PendingLibraryItemMenu
import app.n_zik.android.design.menu.state.LocalMenuEntry
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.menu.state.ObserveMenuProfile
import app.n_zik.android.design.menu.state.collectionMenuPickerSongs
import app.n_zik.android.design.menu.state.menuAllowsTrack
import app.n_zik.android.design.menu.state.rememberMenuSongMetadata
import app.n_zik.android.design.menu.state.resolveMenuSongs
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.toast.ToastRelay
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumAuthorsDialog
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumCoverDialog
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumTitleDialog
import app.n_zik.android.feature.library.playlists.menu.actions.rememberAlbumPlaylistActions
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.feature.player.menu.playerMenuMediaItem
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.catalogue.albumPage

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
class OnlineAlbumItemMenu private constructor(
    private val navController: NavController,
    private val album: Innertube.AlbumItem,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>
) : Menu {

    private val ownerProfile = getActiveProfile(appContext())

    companion object {
        @Composable
        operator fun invoke(navController: NavController, album: Innertube.AlbumItem): OnlineAlbumItemMenu =
            OnlineAlbumItemMenu(
                navController = navController,
                album = album,
                menuState = LocalMenuState.current,
                styleState = rememberPreference(menuStyleKey, MenuStyle.List)
            )
    }

    private var buttons: List<Button> = emptyList()
    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() = ListMenu(buttons)

    @Composable
    private fun ListMenu(buttons: List<Button>) = ListMenu.Menu(title = null, showDragHandle = false) {
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.ListMenuItems(0..2)

        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        buttons.ListMenuItems(3..5)
        buttons.ListMenuItems(buttons.size - 4 until buttons.size)

        val navRange = 6 until buttons.size - 4
        if (!navRange.isEmpty()) {
            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            buttons.ListMenuItems(navRange)
        }
    }

    @Composable
    override fun GridMenu() = GridMenu(buttons)

    @Composable
    private fun GridMenu(buttons: List<Button>) = GridMenu.Menu(title = null, showDragHandle = false) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        }
        gridMenuItems(buttons, 0..2)

        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
        }
        gridMenuItems(buttons, 3..5)
        gridMenuItems(buttons, buttons.size - 4 until buttons.size)

        val navRange = 6 until buttons.size - 4
        if (!navRange.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            }
            gridMenuItems(buttons, navRange)
        }
    }

    @Composable
    override fun MenuComponent() {
        if (!ObserveMenuProfile(ownerProfile, menuState::hide)) return
        val browseId = rememberLibraryBrowseDestination(album.key, LibraryBrowseKind.Album)?.browseId
        if (browseId == null) {
            PendingLibraryItemMenu()
            return
        }
        key(browseId) { ResolvedMenu(browseId) }
    }

    @Composable
    private fun ResolvedMenu(browseId: String) {
        val sourceAlbum = album.takeIf { browseId == it.key }
        val binder = LocalPlayerServiceBinder.current
        val context = LocalContext.current
        val coroutineScope = rememberCoroutineScope()
        val offlineMode by OfflineMode.rememberEnabled()
        val isLocalAlbum = browseId.startsWith("LOCAL_ALBUM_")

        val content = rememberAlbumContent(sourceAlbum, browseId)

        val dbAlbum by remember(browseId) { Database.albumTable.findById(browseId) }
            .collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
        val (menuSongs, songsUnavailable) = content.observeSongs(browseId, isLocalAlbum) { offlineMode }
        val savedMenuSongs by rememberMenuSongMetadata(menuSongs)
        val songs by rememberUpdatedState(resolveMenuSongs(menuSongs, savedMenuSongs, parentalControlEnabled = false))
        val listedCredits = remember(sourceAlbum) { sourceAlbum?.authors.toAlbumCreditArtists() }
        var headerArtists by remember(browseId, listedCredits) {
            mutableStateOf(if (isLocalAlbum) emptyList() else listedCredits)
        }
        val storedCredits = dbAlbum?.authorsText?.takeIf { it.startsWith(MODIFIED_PREFIX, ignoreCase = true) }
            ?: content.displayAuthors.takeIf(String::isNotBlank)
            ?: dbAlbum?.authorsText
        val creditedArtists by rememberAlbumMenuArtists(storedCredits, headerArtists, context.preferences)

        val albumProvider = {
            dbAlbum ?: Album(
                id = browseId,
                title = content.displayTitle,
                thumbnailUrl = content.displayThumbnailUrl,
                year = content.displayYear,
                authorsText = content.displayAuthors,
                shareUrl = "https://music.youtube.com/browse/${Uri.encode(browseId.removePrefix(MODIFIED_PREFIX))}",
                timestamp = System.currentTimeMillis()
            )
        }
        val changeTitle = ChangeAlbumTitleDialog(albumProvider)
        val changeAuthors = ChangeAlbumAuthorsDialog(albumProvider)
        val changeCover = ChangeAlbumCoverDialog(albumProvider)
        val changeId = ChangeAlbumBrowseIdDialog(menuState = menuState, getAlbum = albumProvider)

        LaunchedEffect(browseId, offlineMode) {
            if (isLocalAlbum || offlineMode) return@LaunchedEffect
            content.load(context, browseId, listedCredits) { headerArtists = it }
        }

        val displayedAlbum = onlineAlbumMenuDisplay(
            stored = albumProvider(),
            title = content.displayTitle,
            thumbnailUrl = content.displayThumbnailUrl,
            year = content.displayYear,
            credits = storedCredits,
        )
        val playbackAlbumTitle = displayedAlbum.cleanTitle()
        val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
        val playableSongs = remember(songs, parentalControlEnabled) {
            songs?.filter { menuAllowsTrack(it.title, parentalControlEnabled) }
        }
        val playbackSources = content.sourceTracks
        fun playbackItem(song: Song) = onlineAlbumMenuMediaItem(
            song, playbackSources[song.id], browseId, playbackAlbumTitle, displayedAlbum.thumbnailUrl,
        )
        val (playNext, enqueue) = collectionQueueActions(
            context, menuState, { binder?.captureMenuQueueEdit() }, playableSongs, songsUnavailable,
            queueAvailable = binder != null,
            mediaItemForQueue = ::playbackItem,
        )

        fun warnAlbumSongsUnavailable() {
            if (songsUnavailable) Toaster.e(R.string.common_load_failed) else ToastRelay.loadingWarning()
        }

        val addToPlaylist = albumPlaylistActions(
            browseId, content, songs, parentalControlEnabled, isLocalAlbum, displayedAlbum,
        ) { offlineMode }

        val downloadableSongs by rememberUpdatedState(
            resolveMenuSongs(menuSongs, savedMenuSongs, parentalControlEnabled),
        )
        val downloadAllDialog = DownloadAllSongsDialog.forCollection { downloadableSongs.orEmpty() }
        val downloadAll = downloadAllDialog.withMenuClick(enabledWhen = {
            if (offlineMode) !downloadableSongs.isNullOrEmpty() else downloadableSongs?.isEmpty() != true
        }) {
            whenTracksReady(downloadableSongs, downloadAllDialog, ::warnAlbumSongsUnavailable)
        }

        val deleteAllDialog = DeleteAllDownloadedSongsDialog { songs ?: emptyList() }
        val deleteAll = deleteAllDialog.withMenuClick {
            whenTracksReady(songs, deleteAllDialog, ::warnAlbumSongsUnavailable)
        }

        val shuffle = albumShuffle(binder, playableSongs, ::playbackItem, ::warnAlbumSongsUnavailable)

        val updatedButtons = buildList<Button> {
            add(shuffle)
            add(playNext)
            add(enqueue)
            add(addToPlaylist)
            add(downloadAll)
            add(deleteAll)

            add(OpenEntityMenuAction(
                navController, menuState, NavRoutes.album, browseId, R.drawable.album, R.string.album_action_open,
            ))
            creditedArtists.forEach { artist ->
                add(object : MenuIcon, Descriptive, Clickable {
                    override val iconId: Int = R.drawable.people
                    override val messageId: Int = R.string.library_artists_title
                    @get:Composable override val menuIconTitle: String get() = artistMoreFromTitle(artist.name)
                    override fun onShortClick() {
                        navigateToAlbumMenuArtist(
                            artist, storedCredits, headerArtists, context.preferences,
                            menuState, navController, coroutineScope,
                        )
                    }
                    override fun onLongClick() {}
                })
            }

            albumMenuArtistFallbackNames(storedCredits, headerArtists, creditedArtists)
                .forEach { name -> add(artistSearchMenuAction(name, navController, menuState)) }

            add(changeTitle)
            add(changeAuthors)
            add(changeCover)
            add(changeId)
        }

        buttons = updatedButtons

        MenuSheetSurface {
            changeTitle.Render()
            changeAuthors.Render()
            changeCover.Render()
            changeId.Render()
            downloadAllDialog.Render()
            deleteAllDialog.Render()
            OnlineAlbumMenuHeader(
                ownerProfile = ownerProfile,
                browseId = browseId,
                sourcePlaylistId = content.sourcePlaylistId,
                title = displayedAlbum.title,
                authorsText = displayedAlbum.authorsText,
                year = displayedAlbum.year,
                thumbnailUrl = displayedAlbum.thumbnailUrl,
                loading = content.isLoading(isLocalAlbum) { offlineMode },
            )

            if (menuStyle == MenuStyle.List)
                ListMenu(updatedButtons)
            else
                GridMenu(updatedButtons)
        }
    }

    @Composable
    private fun rememberAlbumContent(sourceAlbum: Innertube.AlbumItem?, browseId: String) = AlbumMenuContent(
        remember { mutableStateOf<List<Song>?>(null) },
        remember { mutableStateOf(emptyMap<String, Innertube.SongItem>()) },
        remember(browseId) { mutableStateOf<List<Song>?>(null) },
        remember(browseId) { mutableStateOf(false) },
        remember { mutableStateOf(sourceAlbum?.title ?: sourceAlbum?.info?.name) },
        remember { mutableStateOf(sourceAlbum?.authors.artistEntryNames().joinToString(", ")) },
        remember { mutableStateOf(sourceAlbum?.playlistId) },
        remember { mutableStateOf(sourceAlbum?.year) },
        remember { mutableStateOf(sourceAlbum?.thumbnail?.url) },
    )

    private class AlbumMenuContent(
        fetchedSongsState: MutableState<List<Song>?>,
        sourceTracksState: MutableState<Map<String, Innertube.SongItem>>,
        partialSongsState: MutableState<List<Song>?>,
        songsLoadFailedState: MutableState<Boolean>,
        displayTitleState: MutableState<String?>,
        displayAuthorsState: MutableState<String>,
        sourcePlaylistIdState: MutableState<String?>,
        displayYearState: MutableState<String?>,
        displayThumbnailUrlState: MutableState<String?>,
    ) {
        var fetchedSongs by fetchedSongsState
        var sourceTracks by sourceTracksState
        var partialSongs by partialSongsState
        var songsLoadFailed by songsLoadFailedState
        var displayTitle by displayTitleState
        var displayAuthors by displayAuthorsState
        var sourcePlaylistId by sourcePlaylistIdState
        var displayYear by displayYearState
        var displayThumbnailUrl by displayThumbnailUrlState

        fun isLoading(isLocalAlbum: Boolean, offlineMode: () -> Boolean) =
            fetchedSongs == null && !songsLoadFailed && !offlineMode() && !isLocalAlbum

        @Composable
        fun observeSongs(
            browseId: String,
            isLocalAlbum: Boolean,
            offlineMode: () -> Boolean,
        ): Pair<List<Song>?, Boolean> {
            val storedSongs = if (offlineMode() || isLocalAlbum || songsLoadFailed) {
                remember(browseId) { Database.songAlbumMapTable.allSongsOf(browseId) }
                    .collectAsStateWithLifecycle<List<Song>?>(null, context = NzikDispatchers.DATA).value
            } else null
            val songsUnavailable = (songsLoadFailed || (offlineMode() && !isLocalAlbum)) && storedSongs.isNullOrEmpty()
            val menuSongs = fetchedSongs ?: storedSongs?.takeUnless { songsUnavailable }
            return menuSongs to songsUnavailable
        }

        suspend fun load(
            context: Context,
            browseId: String,
            listedCredits: List<Artist>,
            onCredits: (List<Artist>) -> Unit,
        ) {
            partialSongs = null
            songsLoadFailed = false
            withContext(NzikDispatchers.DATA) {
                if (OfflineMode.enabled(context)) return@withContext
                val owner = ProfileWorkOwner.capture(context)
                val result = Innertube.albumPage(browseId = browseId.removePrefix(MODIFIED_PREFIX))?.getOrNull()
                if (result != null) {
                    updateDetails(result, listedCredits, onCredits)
                    val tracks = result.songsPage?.let { page ->
                        if (page.continuation == null) page else loadPlaylistTrackContinuations(
                            page, requestNextPage = { token ->
                                YtMusic.getPlaylistContinuation(token, browseRequest = result.browseRequest)
                            },
                        )
                    }
                    val sourceItems = tracks?.items.orEmpty()
                    val loadedSongs = sourceItems.map { it.asSong }
                    if (tracks?.continuation != null) {
                        partialSongs = loadedSongs
                        songsLoadFailed = true
                        return@withContext
                    }
                    sourceTracks = sourceItems.associateBy(Innertube.SongItem::key)
                    fetchedSongs = loadedSongs
                    val album = Album(
                        id = browseId,
                        title = displayTitle,
                        thumbnailUrl = displayThumbnailUrl,
                        year = displayYear,
                        authorsText = displayAuthors,
                        shareUrl = result.url,
                        timestamp = System.currentTimeMillis(),
                    )
                    Database.asyncTransaction {
                        transaction {
                            if (owner != null && ProfileWorkOwner.isBound(context, owner)) {
                                storeOnlineAlbumMenuSongs(album, sourceItems)
                            }
                        }
                    }
                } else {
                    songsLoadFailed = true
                }
            }
        }

        private fun updateDetails(
            result: Innertube.PlaylistOrAlbumPage,
            listedCredits: List<Artist>,
            onCredits: (List<Artist>) -> Unit,
        ) {
            sourcePlaylistId = result.url?.let { Uri.parse(it).getQueryParameter("list") } ?: sourcePlaylistId
            onCredits(result.authors.toAlbumCreditArtists().ifEmpty { listedCredits })
            displayTitle = result.title.takeIf { !it.isNullOrBlank() } ?: displayTitle
            displayAuthors = result.authors.artistEntryNames().joinToString(", ").takeIf { it.isNotBlank() } ?: displayAuthors
            displayYear = result.year.takeIf { !it.isNullOrBlank() } ?: displayYear
            displayThumbnailUrl = result.thumbnail?.url.takeIf { !it.isNullOrBlank() } ?: displayThumbnailUrl
        }
    }

    @Composable
    private fun albumPlaylistActions(
        browseId: String,
        content: AlbumMenuContent,
        songs: List<Song>?,
        parentalControlEnabled: Boolean,
        isLocalAlbum: Boolean,
        displayedAlbum: Album,
        offlineMode: () -> Boolean,
    ): MenuIcon {
        val pickerSongs = remember(songs, content.partialSongs, parentalControlEnabled) {
            collectionMenuPickerSongs(songs, content.partialSongs, parentalControlEnabled)
        }
        val playlistsMenu = PlaylistsMenu.init(
            navController = navController,
            mediaItems = { pickerSongs.map { it.asMediaItem } },
            localDestinationsOnly = isLocalAlbum,
            partialSource = !isLocalAlbum && content.fetchedSongs == null && !content.partialSongs.isNullOrEmpty(),
            onFailure = { _, _ -> },
            finalAction = { menuState.hide() }
        )

        val importTracks = remember(content.fetchedSongs, parentalControlEnabled) {
            content.fetchedSongs?.filterNot { parentalControlEnabled && it.title.hasExplicitPrefix() }
        }
        return rememberAlbumPlaylistActions(
            sourceId = browseId,
            sourcePlaylistId = content.sourcePlaylistId,
            title = displayedAlbum.title,
            author = content.displayAuthors,
            menuState = menuState,
            loading = content.isLoading(isLocalAlbum, offlineMode),
            loadedTracks = importTracks,
            canAdd = pickerSongs.isNotEmpty(),
            menuEntry = LocalMenuEntry.current,
            openPicker = playlistsMenu::openPicker,
        )
    }

    private fun whenTracksReady(currentSongs: List<Song>?, action: MenuIcon, warnUnavailable: () -> Unit) {
        when {
            currentSongs == null -> warnUnavailable()
            currentSongs.isEmpty() -> Toaster.e(R.string.player_no_song_found)
            else -> action.onShortClick()
        }
    }

    private fun albumShuffle(
        binder: PlayerServiceModern.Binder?,
        playableSongs: List<Song>?,
        playbackItem: (Song) -> MediaItem,
        warnAlbumSongsUnavailable: () -> Unit,
    ) = object : MenuIcon, Descriptive, Clickable {
        override val iconId: Int get() = shuffleButtonIconRes(binder)
        override val isEnabled: Boolean get() = binder != null && !listenTogetherGuestLock.value && playableSongs?.isEmpty() != true
        override val color: Color
            @Composable
            get() = colorPalette().text
        override val messageId: Int = R.string.player_action_shuffle
        @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
        override fun onShortClick() {
            if (!Shuffler.canStart() || !isEnabled) return
            val currentSongs = playableSongs
            if (currentSongs == null) {
                warnAlbumSongsUnavailable()
            } else if (currentSongs.isNotEmpty()) {
                val activeBinder = binder ?: return
                Shuffler.play(
                    activeBinder,
                    currentSongs.map(playbackItem),
                    onQueueApplied = menuState.shuffleMenuQueueApplied(activeBinder::triggerShuffleOkFlash),
                )
            } else {
                Toaster.e(R.string.player_no_song_found)
            }
        }
        override fun onLongClick() {}
    }

}

@UnstableApi
internal fun onlineAlbumMenuMediaItem(
    song: Song,
    source: Innertube.SongItem?,
    albumId: String,
    albumTitle: String?,
    thumbnailUrl: String? = null,
): MediaItem =
    (source?.let { playerMenuMediaItem(it.asMediaItem, song) } ?: song.asMediaItem)
        .withPlaybackAlbum(albumId, albumTitle)
        .withHistorySource("album", albumId, albumTitle, thumbnailUrl)

/** Stores provider credits while leaving album identity and ordering to the membership writer. */
internal suspend fun Database.storeOnlineAlbumMenuSongs(album: Album, tracks: List<Innertube.SongItem>) {
    albumTable.insertIgnore(album)
    tracks.forEach { insertIgnore(it.copy(album = null).asMediaItem) }
    storeAlbumSourceMembership(album.id, tracks.map(Innertube.SongItem::key), complete = false)
}
