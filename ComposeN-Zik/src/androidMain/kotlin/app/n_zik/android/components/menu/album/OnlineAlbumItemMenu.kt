package app.n_zik.android.components.menu.album

import app.n_zik.android.components.menu.MenuSectionTitle
import app.n_zik.android.components.menu.openExternalMenuLink
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.albumPage
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.enums.DislikeMode
import app.n_zik.android.enums.MenuStyle
import app.n_zik.android.components.navigation.LibraryBrowseKind
import app.n_zik.android.components.navigation.rememberLibraryBrowseDestination
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.core.database.storeAlbumSourceMembership
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.ui.components.LocalMenuEntry
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.components.tab.toolbar.Button
import app.n_zik.android.ui.components.tab.toolbar.Clickable
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.Menu
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.ui.components.themed.PlaylistsMenu
import app.n_zik.android.components.menu.playlist.rememberAlbumPlaylistActions
import app.n_zik.android.hasExplicitPrefix
import app.n_zik.android.components.menu.collectionMenuPickerSongs
import app.n_zik.android.components.menu.player.playerMenuMediaItem
import app.n_zik.android.components.menu.menuAllowsTrack
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.ui.screens.playlist.loadPlaylistTrackContinuations
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.withPlaybackAlbum
import app.n_zik.android.utils.asSong
import app.n_zik.android.utils.excludeDislikedAlbumsKey
import app.n_zik.android.utils.menuStyleKey
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.album.ChangeAlbumAuthorsDialog
import app.n_zik.android.components.dialog.album.ChangeAlbumBrowseIdDialog
import app.n_zik.android.components.dialog.album.ChangeAlbumCoverDialog
import app.n_zik.android.components.dialog.album.ChangeAlbumTitleDialog
import app.n_zik.android.components.dialog.tab.DeleteAllDownloadedSongsDialog
import app.n_zik.android.components.dialog.tab.DownloadAllSongsDialog
import app.n_zik.android.components.glass.GlassHorizontalSeparator
import app.n_zik.android.components.menu.artistMoreFromTitle
import app.n_zik.android.core.utils.PropUtils
import app.n_zik.android.components.menu.artistSearchMenuAction
import app.n_zik.android.components.menu.rememberMenuSongMetadata
import app.n_zik.android.components.menu.resolveMenuSongs
import app.n_zik.android.components.menu.ObserveMenuProfile
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.MenuBookmarkBadge
import app.n_zik.android.components.menu.MenuMediaHeader
import app.n_zik.android.components.menu.MenuMediaHeaderDragHandle
import app.n_zik.android.components.menu.MenuSheetSurface
import app.n_zik.android.components.menu.PendingLibraryItemMenu
import app.n_zik.android.components.menu.OpenEntityMenuAction
import app.n_zik.android.components.menu.menuLikeActionDescription
import app.n_zik.android.components.shuffleButtonIconRes
import app.n_zik.android.components.tab.shuffleMenuQueueApplied
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.components.menu.collectionQueueActions
import app.n_zik.android.components.menu.withMenuClick
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.database.artistEntryNames
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.thumbnailShape
import app.n_zik.android.utils.ToastRelay
import app.n_zik.android.utils.coroutines.NzikDispatchers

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
    override fun ListMenu() = ListMenu(buttons, OfflineMode.rememberEnabled().value)

    @Composable
    private fun ListMenu(buttons: List<Button>, offlineMode: Boolean) = ListMenu.Menu(title = null, showDragHandle = false) {
        // Section: Playback
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.getOrNull(0)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(1)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(2)?.let { if (it is MenuIcon) it.ListMenuItem() }

        // Section: Management
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        buttons.getOrNull(3)?.let { if (it is MenuIcon) it.ListMenuItem() }
        if (!offlineMode) buttons.getOrNull(4)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(5)?.let { if (it is MenuIcon) it.ListMenuItem() }
        for (i in (buttons.size - 4) until buttons.size) {
            buttons.getOrNull(i)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }

        // Section: Navigation
        val navRange = 6 until (buttons.size - 4)
        if (!navRange.isEmpty()) {
            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            for (i in navRange) {
                buttons.getOrNull(i)?.let { if (it is MenuIcon) it.ListMenuItem() }
            }
        }
    }

    @Composable
    override fun GridMenu() = GridMenu(buttons, OfflineMode.rememberEnabled().value)

    @Composable
    private fun GridMenu(buttons: List<Button>, offlineMode: Boolean) = GridMenu.Menu(title = null, showDragHandle = false) {
        // Section: Playback
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        }
        buttons.getOrNull(0)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.getOrNull(1)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.getOrNull(2)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

        // Section: Management
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
        }
        buttons.getOrNull(3)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        if (!offlineMode) buttons.getOrNull(4)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.getOrNull(5)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        for (i in (buttons.size - 4) until buttons.size) {
            buttons.getOrNull(i)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        }

        // Section: Navigation
        val navRange = 6 until (buttons.size - 4)
        if (!navRange.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            }
            for (i in navRange) {
                buttons.getOrNull(i)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
            }
        }
    }

    @Composable
    private fun AlbumItemDisplay(
        browseId: String,
        sourcePlaylistId: String?,
        title: String?,
        authorsText: String?,
        year: String?,
        thumbnailUrl: String?,
        loading: Boolean,
        modifier: Modifier = Modifier
    ) {
        val context = LocalContext.current
        val showDisliked by rememberPreference(excludeDislikedAlbumsKey, DislikeMode.Enabled)

        MenuMediaHeader(modifier.fillMaxWidth()) {
            MenuMediaHeaderDragHandle()

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        vertical = Dimensions.itemsVerticalPadding,
                        horizontal = 16.dp
                    )
            ) {
                // Album's thumbnail
                Box(
                    Modifier.size(Dimensions.thumbnails.album / 2)
                ) {
                    Box(
                        modifier = Modifier
                            .size(Dimensions.thumbnails.album / 2)
                            .clip(thumbnailShape())
                    ) {
                        ImageCacheFactory.Thumbnail(
                            thumbnailUrl = thumbnailUrl,
                            modifier = Modifier.size(Dimensions.thumbnails.album / 2)
                        )
                    }

                    val likeState by remember(browseId) {
                        Database.albumTable
                            .likeState(browseId)
                            .distinctUntilChanged()
                    }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

                    likeState?.let { MenuBookmarkBadge(bookmarked = it) }
                }

                // Album's information
                AlbumMenuMetadata(
                    title = title,
                    authors = authorsText,
                    year = year,
                    modifier = Modifier.weight(1f),
                    loading = loading,
                )

                // Trailing content (Bookmark & Share)
                val likeState by remember(browseId) {
                    Database.albumTable
                        .likeState(browseId)
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

                Column(
                    Modifier.width(48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    IconButton(
                        contentDescription = menuLikeActionDescription(
                            likeState, showDisliked.isEnabled, R.string.album_action_bookmark, R.string.library_action_remove_bookmark,
                        ),
                        icon = when(likeState) {
                            true -> R.drawable.bookmark
                            false -> R.drawable.bookmark_slash
                            null -> R.drawable.bookmark_outline
                        },
                        color = when(likeState) {
                            true -> colorPalette().favoritesIcon
                            false -> colorPalette().red
                            null -> colorPalette().text
                        },
                        onClick = {
                            toggleAlbumMenuFavorite(
                                context, ownerProfile,
                                Album(id = browseId, title = title, thumbnailUrl = thumbnailUrl, year = year, authorsText = authorsText),
                                showDisliked.isEnabled, onlineEntry = true, sourcePlaylistId = sourcePlaylistId,
                            )
                        },
                        modifier = Modifier
                            .padding(all = 4.dp)
                            .size(20.dp)
                    )

                    if (!browseId.startsWith("LOCAL_ALBUM_")) IconButton(
                        icon = R.drawable.share_social,
                        contentDescription = stringResource(R.string.player_mini_button_share),
                        color = colorPalette().text,
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/browse/${Uri.encode(browseId.removePrefix(MODIFIED_PREFIX))}")
                            }
                            openExternalMenuLink { context.startActivity(Intent.createChooser(intent, null)) }
                        },
                        modifier = Modifier
                            .padding(all = 4.dp)
                            .size(20.dp)
                    )
                }
            }

            GlassHorizontalSeparator(Modifier.height(1.dp))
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

        var fetchedSongs by remember { mutableStateOf<List<Song>?>(null) }
        var sourceTracks by remember { mutableStateOf(emptyMap<String, Innertube.SongItem>()) }
        var partialSongs by remember(browseId) { mutableStateOf<List<Song>?>(null) }
        var songsLoadFailed by remember(browseId) { mutableStateOf(false) }

        var displayTitle by remember { mutableStateOf(sourceAlbum?.title ?: sourceAlbum?.info?.name) }
        var displayAuthors by remember { mutableStateOf(sourceAlbum?.authors.artistEntryNames().joinToString(", ")) }
        var sourcePlaylistId by remember { mutableStateOf(sourceAlbum?.playlistId) }
        var displayYear by remember { mutableStateOf(sourceAlbum?.year) }
        var displayThumbnailUrl by remember { mutableStateOf(sourceAlbum?.thumbnail?.url) }

        val dbAlbum by remember(browseId) { Database.albumTable.findById(browseId) }
            .collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
        val storedSongs = if (offlineMode || isLocalAlbum || songsLoadFailed) {
            remember(browseId) { Database.songAlbumMapTable.allSongsOf(browseId) }
                .collectAsStateWithLifecycle<List<Song>?>(null, context = NzikDispatchers.DATA).value
        } else null
        val songsUnavailable = (songsLoadFailed || (offlineMode && !isLocalAlbum)) && storedSongs.isNullOrEmpty()
        val menuSongs = fetchedSongs ?: storedSongs?.takeUnless { songsUnavailable }
        val savedMenuSongs by rememberMenuSongMetadata(menuSongs)
        val songs by rememberUpdatedState(resolveMenuSongs(menuSongs, savedMenuSongs, parentalControlEnabled = false))
        val listedCredits = remember(sourceAlbum) { sourceAlbum?.authors.toAlbumCreditArtists() }
        var headerArtists by remember(browseId, listedCredits) {
            mutableStateOf(if (isLocalAlbum) emptyList() else listedCredits)
        }
        val storedCredits = dbAlbum?.authorsText?.takeIf { it.startsWith(MODIFIED_PREFIX, ignoreCase = true) }
            ?: displayAuthors.takeIf(String::isNotBlank)
            ?: dbAlbum?.authorsText
        val creditedArtists by rememberAlbumMenuArtists(storedCredits, headerArtists, context.preferences)

        val albumProvider = {
            dbAlbum ?: Album(
                id = browseId,
                title = displayTitle,
                thumbnailUrl = displayThumbnailUrl,
                year = displayYear,
                authorsText = displayAuthors,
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
            partialSongs = null
            songsLoadFailed = false
            withContext(NzikDispatchers.DATA) {
                if (OfflineMode.enabled(context)) return@withContext
                val owner = ProfileWorkOwner.capture(context)
                val result = Innertube.albumPage(browseId = browseId.removePrefix(MODIFIED_PREFIX))?.getOrNull()
                if (result != null) {
                    sourcePlaylistId = result.url?.let { Uri.parse(it).getQueryParameter("list") } ?: sourcePlaylistId
                    headerArtists = result.authors.toAlbumCreditArtists().ifEmpty { listedCredits }
                    displayTitle = result.title.takeIf { !it.isNullOrBlank() } ?: displayTitle
                    displayAuthors = result.authors.artistEntryNames().joinToString(", ").takeIf { it.isNotBlank() } ?: displayAuthors
                    displayYear = result.year.takeIf { !it.isNullOrBlank() } ?: displayYear
                    displayThumbnailUrl = result.thumbnail?.url.takeIf { !it.isNullOrBlank() } ?: displayThumbnailUrl
                    val tracks = result.songsPage?.let { page ->
                        if (page.continuation == null) page else loadPlaylistTrackContinuations(page)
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

        val displayedAlbum = onlineAlbumMenuDisplay(
            stored = albumProvider(),
            title = displayTitle,
            thumbnailUrl = displayThumbnailUrl,
            year = displayYear,
            credits = storedCredits,
        )
        val playbackAlbumTitle = displayedAlbum.cleanTitle()
        val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
        val playableSongs = remember(songs, parentalControlEnabled) {
            songs?.filter { menuAllowsTrack(it.title, parentalControlEnabled) }
        }
        val playbackSources = sourceTracks
        fun playbackItem(song: Song) = onlineAlbumMenuMediaItem(song, playbackSources[song.id], browseId, playbackAlbumTitle)
        val (playNext, enqueue) = collectionQueueActions(
            context, menuState, { binder?.captureMenuQueueEdit() }, playableSongs, songsUnavailable,
            queueAvailable = binder != null,
            mediaItemForQueue = ::playbackItem,
        )

        fun warnAlbumSongsUnavailable() {
            if (songsUnavailable) Toaster.e(R.string.common_load_failed) else ToastRelay.loadingWarning()
        }

        val pickerSongs = remember(songs, partialSongs, parentalControlEnabled) {
            collectionMenuPickerSongs(songs, partialSongs, parentalControlEnabled)
        }
        val playlistsMenu = PlaylistsMenu.init(
            navController = navController,
            mediaItems = { pickerSongs.map { it.asMediaItem } },
            localDestinationsOnly = isLocalAlbum,
            partialSource = !isLocalAlbum && fetchedSongs == null && !partialSongs.isNullOrEmpty(),
            onFailure = { _, _ -> },
            finalAction = { menuState.hide() }
        )

        val importTracks = remember(fetchedSongs, parentalControlEnabled) {
            fetchedSongs?.filterNot { parentalControlEnabled && it.title.hasExplicitPrefix() }
        }
        val addToPlaylist = rememberAlbumPlaylistActions(
            sourceId = browseId,
            sourcePlaylistId = sourcePlaylistId,
            title = displayedAlbum.title,
            author = displayAuthors,
            menuState = menuState,
            loading = fetchedSongs == null && !songsLoadFailed && !offlineMode && !isLocalAlbum,
            loadedTracks = importTracks,
            canAdd = pickerSongs.isNotEmpty(),
            menuEntry = LocalMenuEntry.current,
            openPicker = playlistsMenu::openPicker,
        )

        val downloadableSongs by rememberUpdatedState(
            resolveMenuSongs(menuSongs, savedMenuSongs, parentalControlEnabled),
        )
        val downloadAllDialog = DownloadAllSongsDialog { downloadableSongs.orEmpty() }
        val downloadAll = downloadAllDialog.withMenuClick(enabledWhen = { downloadableSongs?.isEmpty() != true }) {
            if (OfflineMode.enabled(context)) return@withMenuClick
            val currentSongs = downloadableSongs
            when {
                currentSongs == null -> warnAlbumSongsUnavailable()
                currentSongs.isEmpty() -> Toaster.e(R.string.player_no_song_found)
                else -> downloadAllDialog.onShortClick()
            }
        }

        val deleteAllDialog = DeleteAllDownloadedSongsDialog { songs ?: emptyList() }
        val deleteAll = deleteAllDialog.withMenuClick {
            val currentSongs = songs
            when {
                currentSongs == null -> warnAlbumSongsUnavailable()
                currentSongs.isEmpty() -> Toaster.e(R.string.player_no_song_found)
                else -> deleteAllDialog.onShortClick()
            }
        }

        val shuffle = object : MenuIcon, Descriptive, Clickable {
            // Issue #866 (gh-866): app-wide shuffle confirmation flash - the icon follows the
            // binder's flash state (shuffle_ok ~1 s), triggered in onShortClick below.
            override val iconId: Int get() = shuffleButtonIconRes(binder)
            override val isEnabled: Boolean get() = binder != null && !listenTogetherGuestLock.value && playableSongs?.isEmpty() != true
            override val color: androidx.compose.ui.graphics.Color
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
                        currentSongs.map(::playbackItem),
                        onQueueApplied = menuState.shuffleMenuQueueApplied(activeBinder::triggerShuffleOkFlash),
                    )
                } else {
                    Toaster.e(R.string.player_no_song_found)
                }
            }
            override fun onLongClick() {}
        }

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
            AlbumItemDisplay(
                browseId = browseId,
                sourcePlaylistId = sourcePlaylistId,
                title = displayedAlbum.title,
                authorsText = displayedAlbum.authorsText,
                year = displayedAlbum.year,
                thumbnailUrl = displayedAlbum.thumbnailUrl,
                loading = fetchedSongs == null && !songsLoadFailed && !offlineMode && !isLocalAlbum,
            )

            if (menuStyle == MenuStyle.List)
                ListMenu(updatedButtons, offlineMode)
            else
                GridMenu(updatedButtons, offlineMode)
        }
    }

}

@UnstableApi
internal fun onlineAlbumMenuMediaItem(song: Song, source: Innertube.SongItem?, albumId: String, albumTitle: String?): MediaItem =
    (source?.let { playerMenuMediaItem(it.asMediaItem, song) } ?: song.asMediaItem)
        .withPlaybackAlbum(albumId, albumTitle)

/** Stores provider credits while leaving album identity and ordering to the membership writer. */
internal suspend fun Database.storeOnlineAlbumMenuSongs(album: Album, tracks: List<Innertube.SongItem>) {
    albumTable.insertIgnore(album)
    tracks.forEach { insertIgnore(it.copy(album = null).asMediaItem) }
    storeAlbumSourceMembership(album.id, tracks.map(Innertube.SongItem::key), complete = false)
}

internal fun onlineAlbumMenuDisplay(
    stored: Album,
    title: String?,
    thumbnailUrl: String?,
    year: String?,
    credits: String?,
): Album = stored.copy(
    title = PropUtils.retainIfModified(stored.title, title ?: stored.title),
    thumbnailUrl = PropUtils.retainIfModified(stored.thumbnailUrl, thumbnailUrl ?: stored.thumbnailUrl),
    year = year ?: stored.year,
    authorsText = credits,
)

internal fun onlineAlbumBookmarkChange(likeState: Boolean?, dislikesEnabled: Boolean): Boolean? =
    when (likeState) {
        true -> false
        false -> if (dislikesEnabled) null else true
        null -> true
    }
