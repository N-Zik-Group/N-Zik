package app.n_zik.android.components.menu.playlist

import app.n_zik.android.components.menu.MenuSectionTitle
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.text.BasicText
import app.n_zik.android.components.menu.MenuMetadataText
import app.n_zik.android.components.menu.distinctMenuMetadataSubtitle
import app.n_zik.android.components.menu.menuMetadataValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.components.navigation.LibraryBrowseKind
import app.n_zik.android.components.navigation.rememberLibraryBrowseDestination
import app.n_zik.innertube.Innertube
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import app.n_zik.android.components.podcast.podcastBookmarkOperation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.MODIFIED_PREFIX
import app.n_zik.android.cleanPrefix
import app.n_zik.android.enums.MenuStyle
import app.n_zik.android.models.Playlist
import app.n_zik.android.core.rewind.RewindPlaylists.portablePlaylistName
import app.n_zik.android.models.Song
import app.n_zik.android.ui.components.LocalMenuEntry
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.ui.components.tab.toolbar.Clickable
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.Menu
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.ui.components.themed.PlaylistsMenu
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.utils.asMediaItem
import androidx.media3.common.MediaItem
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.conditional
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.menuStyleKey
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.secondary
import app.n_zik.android.utils.semiBold
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.components.menu.collectionMenuPickerSongs
import app.n_zik.android.appContext
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.playlist.ChangePlaylistBrowseIdDialog
import app.n_zik.android.components.playlist.PlaylistBookmarkRequest
import app.n_zik.android.components.playlist.rememberOnlinePlaylistBookmark
import app.n_zik.android.components.playlist.seedImportedPlaylistSource
import app.n_zik.android.components.playlist.toggleOnlinePlaylistBookmark
import app.n_zik.android.components.dialog.playlist.RenamePlaylistAuthorDialog
import app.n_zik.android.components.dialog.playlist.RenamePlaylistDialog
import app.n_zik.android.components.dialog.playlist.ImportPlaylistDialog
import app.n_zik.android.components.dialog.tab.DeleteAllDownloadedSongsDialog
import app.n_zik.android.components.dialog.tab.DownloadAllSongsDialog
import app.n_zik.android.components.glass.GlassHorizontalSeparator
import app.n_zik.android.components.menu.rememberMenuSongs
import app.n_zik.android.components.menu.menuAllowsTrack
import app.n_zik.android.components.menu.ObserveMenuProfile
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.MenuBookmarkBadge
import app.n_zik.android.components.menu.MenuMediaHeader
import app.n_zik.android.components.menu.MenuMediaHeaderDragHandle
import app.n_zik.android.components.menu.MenuSheetSurface
import app.n_zik.android.components.menu.PendingLibraryItemMenu
import app.n_zik.android.components.menu.menuLikeActionDescription
import app.n_zik.android.components.menu.openExternalMenuLink
import app.n_zik.android.components.podcast.PodcastBookmarkOperation
import app.n_zik.android.components.podcast.togglePodcastBookmark
import app.n_zik.android.components.tab.SongShuffler
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.components.menu.isCurrentMenu
import app.n_zik.android.components.menu.collectionQueueActions
import app.n_zik.android.components.menu.withMenuClick
import app.n_zik.android.components.menu.withMenuGuestLock
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.profiles.profileDataPrefs
import app.n_zik.android.utils.playlist.saveImportedPlaylistSort
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.database.PlaylistLinkKind
import app.n_zik.android.core.database.playlistLinkKind
import app.n_zik.android.core.database.canBookmarkPlaylist
import app.n_zik.android.core.database.isPlaylistBookmarked
import app.n_zik.android.core.database.isPodcastBrowseId
import app.n_zik.android.core.database.podcastEpisodeFallback
import app.n_zik.android.thumbnailShape
import app.n_zik.android.typography
import app.n_zik.android.utils.ToastRelay
import app.n_zik.android.utils.coroutines.NzikDispatchers

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
class OnlinePlaylistItemMenu private constructor(
    private val navController: NavController,
    private val playlist: Innertube.PlaylistItem,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>
) : Menu {

    private val ownerProfile = getActiveProfile(appContext())
    private val browseGeneration = Innertube.browseSessionGeneration.value

    companion object {
        @Composable
        operator fun invoke(navController: NavController, playlist: Innertube.PlaylistItem): OnlinePlaylistItemMenu {
            val menuState = LocalMenuState.current
            val styleState = rememberPreference(menuStyleKey, MenuStyle.List)
            return remember(navController, playlist, menuState, styleState) {
                OnlinePlaylistItemMenu(navController, playlist, menuState, styleState)
            }
        }
    }

    private data class MenuSection(val title: Int, val actions: List<MenuIcon>)

    private var sections by mutableStateOf(emptyList<MenuSection>())
    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() = PlaylistListMenu(sections)

    @Composable
    private fun PlaylistListMenu(sections: List<MenuSection>) = ListMenu.Menu(title = null, showDragHandle = false) {
        sections.forEach { section ->
            MenuSectionTitle(stringResource(section.title))
            section.actions.forEach { it.ListMenuItem() }
        }
    }

    @Composable
    override fun GridMenu() = PlaylistGridMenu(sections)

    @Composable
    private fun PlaylistGridMenu(sections: List<MenuSection>) = GridMenu.Menu(title = null, showDragHandle = false) {
        sections.forEach { section ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(section.title))
            }
            section.actions.forEach { action -> item { action.GridMenuItem() } }
        }
    }

    @Composable
    private fun PlaylistItemDisplay(
        sourceId: String,
        shareUrl: String?,
        title: String,
        authorText: String?,
        metadataLoading: Boolean,
        thumbnailUrl: String?,
        songs: List<Song>?,
        completeSourceTracks: List<Song>?,
        contentLoadFailed: Boolean,
        owner: PlaylistOwner?,
        onExistingPodcastImport: () -> Unit,
        modifier: Modifier = Modifier
    ) {
        val context = LocalContext.current
        val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

        val localPlaylist by rememberOnlinePlaylistBookmark(context, sourceId)
        val isBookmarked = isPlaylistBookmarked(localPlaylist)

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
                // Playlist's thumbnail
                Box(
                    Modifier.size(Dimensions.thumbnails.album / 2)
                ) {
                    // Clipped thumbnail content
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

                    if (isBookmarked) MenuBookmarkBadge(bookmarked = true)
                }

                // Playlist's information
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    MenuMetadataText(
                        text = title,
                        style = typography().xs.semiBold.copy(
                            color = colorPalette().text,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                    )

                    playlistMenuAuthorSubtitle(
                        title = title,
                        author = authorText,
                        missingAuthor = if (metadataLoading) null else stringResource(R.string.metadata_unknown_author),
                    )?.let { author ->
                        MenuMetadataText(
                            text = author,
                            style = typography().xs.semiBold.secondary.copy(
                                color = colorPalette().textSecondary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                        )
                    }
                }

                // Trailing content (Bookmark & Share)
                val bookmarkSource = Playlist(name = "", browseId = sourceId)
                val canBookmark = canBookmarkPlaylist(bookmarkSource)
                val coroutineScope = rememberCoroutineScope()
                var bookmarkBusy by remember(sourceId) { mutableStateOf(false) }
                val bookmarkContent by rememberUpdatedState(Triple(completeSourceTracks, contentLoadFailed, owner))
                val openExistingPodcastImport by rememberUpdatedState(onExistingPodcastImport)
                val isPodcast = isPodcastBrowseId(sourceId)

                Column(
                    Modifier.width(48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (canBookmark) IconButton(
                        contentDescription = menuLikeActionDescription(
                            isBookmarked, false, R.string.library_action_bookmark, R.string.library_action_remove_bookmark,
                        ),
                        icon = if (isBookmarked) R.drawable.bookmark else R.drawable.bookmark_outline,
                        color = colorPalette().favoritesIcon,
                        enabled = !bookmarkBusy,
                        onClick = {
                            if (bookmarkBusy || !canBookmark || Innertube.browseSessionGeneration.value != browseGeneration) {
                                return@IconButton
                            }
                            if (isPodcast) {
                                bookmarkBusy = true
                                coroutineScope.launch {
                                    try {
                                        val pendingOperation = podcastBookmarkOperation(localPlaylist)
                                        val ready = if (pendingOperation == PodcastBookmarkOperation.Remove) bookmarkContent
                                            else snapshotFlow { bookmarkContent }.first { it.first != null || it.second }
                                        if (pendingOperation != PodcastBookmarkOperation.Remove && ready.first == null) {
                                            warnPlaylistSongsUnavailable(true)
                                            return@launch
                                        }
                                        val operation = togglePodcastBookmark(
                                            sourceId,
                                            title.orEmpty(),
                                            ready.first.orEmpty().map { it.asMediaItem },
                                            owner = ready.third ?: authorText?.let { Innertube.Info(it, null) },
                                        )
                                        if (operation == PodcastBookmarkOperation.ExistingImport) openExistingPodcastImport()
                                        else Toaster.done()
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        Timber.tag("PodcastBookmark").e(error, "Unable to update podcast bookmark from search")
                                        Toaster.e(R.string.playlist_import_failed)
                                    } finally {
                                        bookmarkBusy = false
                                    }
                                }
                                return@IconButton
                            }
                            if (!isBookmarked && owner == null && songs == null) {
                                warnPlaylistSongsUnavailable(contentLoadFailed)
                                return@IconButton
                            }
                            val request = PlaylistBookmarkRequest.capture(context)
                                ?: return@IconButton Toaster.e(R.string.library_collection_favorites_update_failed)
                            if (request.owner.id != ownerProfile || !request.isCurrent()) return@IconButton
                            val draft = Playlist(
                                name = request.app.portablePlaylistName(title.orEmpty()),
                                browseId = sourceId,
                            ).withSourcePlaylistOwner(owner)
                            bookmarkBusy = true
                            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                                try {
                                    val tracks = completeSourceTracks?.map { it.asMediaItem }
                                    val result = toggleOnlinePlaylistBookmark(request, draft, isBookmarked, tracks)
                                    if (result == null) {
                                        if (request.isCurrent()) Toaster.e(R.string.library_collection_favorites_update_failed)
                                        return@launch
                                    }
                                    val updated = result.playlist
                                    if (!request.isCurrent()) return@launch
                                    if (updated.isYoutubePlaylist) {
                                        MyDownloadHelper.downloadBookmarkedPlaylist(request.app, sourceId, updated)
                                    }
                                    if (!request.isCurrent()) return@launch
                                    if (result.remoteSyncFailed) {
                                        Toaster.w(R.string.library_collection_favorites_sync_failed)
                                    } else {
                                        Toaster.s(if (updated.isYoutubePlaylist) R.string.library_favorites_added
                                            else R.string.library_favorites_removed)
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    Timber.tag("PlaylistBookmark").e(error, "Unable to update the online playlist bookmark")
                                    if (request.isCurrent()) Toaster.e(R.string.common_error_title)
                                } finally {
                                    withContext(NzikDispatchers.UI) { bookmarkBusy = false }
                                }
                            }
                        },
                        modifier = Modifier
                            .padding(all = 4.dp)
                            .size(20.dp)
                    )

                    if (shareUrl != null) IconButton(
                        icon = R.drawable.share_social,
                        contentDescription = stringResource(R.string.player_mini_button_share),
                        color = colorPalette().text,
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareUrl)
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
        val menuEntry = LocalMenuEntry.current
        val currentGeneration by Innertube.browseSessionGeneration.collectAsStateWithLifecycle(context = NzikDispatchers.DATA)
        if (currentGeneration != browseGeneration) {
            LaunchedEffect(menuEntry) {
                if (menuEntry == null || menuState.containsEntry(menuEntry)) menuState.hide()
            }
            return
        }
        val binder = LocalPlayerServiceBinder.current
        val context = LocalContext.current
        val app = context.applicationContext
        val profile = remember(app) { ProfileWorkOwner.capture(app) } ?: return
        val offlineMode by OfflineMode.rememberEnabled()

        val kind = if (isPodcastBrowseId(playlist.key)) LibraryBrowseKind.Podcast else LibraryBrowseKind.Playlist
        val sourceId = rememberLibraryBrowseDestination(playlist.key, kind)?.browseId
        val currentSourceId by rememberUpdatedState(sourceId)
        if (sourceId == null) {
            PendingLibraryItemMenu()
            return
        }
        val shareUrl = onlinePlaylistShareUrl(sourceId)
        val isPodcastSource = isPodcastBrowseId(sourceId.removePrefix(MODIFIED_PREFIX))
        val sourceChanged = sourceId != playlist.key
        fun ownsSource(): Boolean = Innertube.browseSessionGeneration.value == browseGeneration &&
            currentSourceId == sourceId && ProfileWorkOwner.isBound(app, profile)

        var fetchedSongs by remember(sourceId) { mutableStateOf<List<Song>?>(null) }
        var partialSongs by remember(sourceId) { mutableStateOf<List<Song>?>(null) }
        var sourceContent by remember(sourceId) { mutableStateOf<OnlinePlaylistContent?>(null) }
        var contentLoadFailed by remember(sourceId) { mutableStateOf(false) }
        
        var displayTitle by remember(sourceId) {
            mutableStateOf(
                (menuMetadataValue(playlist.title) ?: menuMetadataValue(playlist.info?.name)).takeUnless { sourceChanged }
            )
        }
        var displayAuthor by remember(sourceId) { mutableStateOf(playlist.channel?.name.takeUnless { sourceChanged }) }
        var ownerChannel by remember(sourceId) { mutableStateOf(playlist.channel.takeUnless { sourceChanged }) }
        var displayThumbnailUrl by remember(sourceId) { mutableStateOf(playlist.thumbnail?.url.takeUnless { sourceChanged }) }

        val localPlaylist by rememberOnlinePlaylistBookmark(context, sourceId)
        val savedPlaylistId = localPlaylist?.id?.takeIf { offlineMode || contentLoadFailed }
        val savedSongs by remember(savedPlaylistId) {
            savedPlaylistId?.let { Database.songPlaylistMapTable.sortSongsByPosition(it) } ?: flowOf(null)
        }.collectAsStateWithLifecycle<List<Song>?>(null, context = NzikDispatchers.DATA)
        val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
        val visibleFetchedSongs = remember(fetchedSongs, parentalControlEnabled) {
            fetchedSongs?.filter { menuAllowsTrack(it.title, parentalControlEnabled) }
        }
        val menuSongs = remember(visibleFetchedSongs, savedSongs, parentalControlEnabled) {
            visibleFetchedSongs ?: savedSongs?.filter { menuAllowsTrack(it.title, parentalControlEnabled) }
        }
        val songs by rememberMenuSongs(menuSongs, parentalControlEnabled)
        val contentUnavailable = contentLoadFailed || offlineMode
        val rename = RenamePlaylistDialog { localPlaylist }
        val renameAuthor = RenamePlaylistAuthorDialog { localPlaylist }
        val changePlaylistId = ChangePlaylistBrowseIdDialog(menuState = menuState) { localPlaylist }

        LaunchedEffect(sourceId, offlineMode) {
            if (offlineMode) return@LaunchedEffect
            contentLoadFailed = false
            if (isPodcastSource) partialSongs = null
            fun fetchAllowed() = ownsSource() && !OfflineMode.enabled(app)
            val result = withContext(NzikDispatchers.DATA) {
                loadOnlinePlaylistContent(
                    sourceId.removePrefix(MODIFIED_PREFIX),
                    fetchAllowed = ::fetchAllowed,
                )
            }
            currentCoroutineContext().ensureActive()
            if (!fetchAllowed()) return@LaunchedEffect
            if (result != null) {
                displayTitle = menuMetadataValue(result.title) ?: displayTitle
                displayAuthor = result.author.takeIf { !it.isNullOrBlank() } ?: displayAuthor
                ownerChannel = result.channel ?: ownerChannel
                displayThumbnailUrl = result.thumbnailUrl.takeIf { !it.isNullOrBlank() } ?: displayThumbnailUrl
            }
            sourceContent = result
            fetchedSongs = result?.songs
            partialSongs = result?.takeIf { it.songs == null }?.availableSongs
            contentLoadFailed = result?.songs == null
        }

        val currentContent = sourceContent
        fun mediaItem(song: Song) = onlinePlaylistMenuMediaItem(song, currentContent, localPlaylist.podcastEpisodeFallback())

        val (playNext, enqueue) = collectionQueueActions(
            context, menuState, { binder?.captureMenuQueueEdit() }, songs, contentUnavailable, mediaItemForQueue = ::mediaItem,
            queueAvailable = binder != null,
        )

        val pickerTracks = remember(songs, partialSongs, parentalControlEnabled) {
            collectionMenuPickerSongs(songs, partialSongs, parentalControlEnabled)
        }
        val pickerSongs by rememberMenuSongs(pickerTracks, parentalControlEnabled)
        val playlistsMenu = PlaylistsMenu.init(
            navController = navController,
            mediaItems = {
                if (!ownsSource()) emptyList()
                else {
                    val filterExplicit = context.preferences.getBoolean(parentalControlEnabledKey, false)
                    pickerSongs.orEmpty().filter { menuAllowsTrack(it.title, filterExplicit) }
                        .map(::mediaItem)
                }
            },
            partialSource = songs.isNullOrEmpty() && !partialSongs.isNullOrEmpty(),
            onFailure = { _, _ -> },
            finalAction = { menuState.hide() }
        )

        val downloadAllDialog = DownloadAllSongsDialog { songs ?: emptyList() }
        val downloadAll = downloadAllDialog.withMenuClick {
            if (OfflineMode.enabled(context)) return@withMenuClick
            val currentSongs = songs
            when {
                currentSongs == null -> warnPlaylistSongsUnavailable(contentUnavailable)
                currentSongs.isEmpty() -> Toaster.e(R.string.player_no_song_found)
                else -> downloadAllDialog.onShortClick()
            }
        }

        val deleteAllDialog = DeleteAllDownloadedSongsDialog { songs ?: emptyList() }
        val deleteAll = deleteAllDialog.withMenuClick {
            val currentSongs = songs
            when {
                currentSongs == null -> warnPlaylistSongsUnavailable(contentUnavailable)
                currentSongs.isEmpty() -> Toaster.e(R.string.player_no_song_found)
                else -> deleteAllDialog.onShortClick()
            }
        }
        
        val importStatus = when {
            fetchedSongs?.isNotEmpty() == true -> CollectionImportStatus.Ready
            fetchedSongs != null -> CollectionImportStatus.Empty
            contentUnavailable -> CollectionImportStatus.Unavailable
            else -> CollectionImportStatus.Loading
        }
        val importDialog = key(sourceId) {
            ImportPlaylistDialog(
                initialValue = cleanPrefix(localPlaylist?.name ?: displayTitle ?: ""),
                unavailableMessage = importStatus.unavailableMessage,
            ) { text ->
                if (!ownsSource()) return@ImportPlaylistDialog
                val importSongs = fetchedSongs?.takeIf { it.isNotEmpty() } ?: return@ImportPlaylistDialog
                val newPlaylist = Playlist(name = text, browseId = sourceId).withSourcePlaylistOwner(ownerChannel)
                val menuKey = menuState.transitionKey
                NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                    try {
                        val playlistId = Database.awaitWriteBatch {
                            if (!ownsSource()) return@awaitWriteBatch null
                            importOnlinePlaylist(newPlaylist, importSongs, ::ownsSource)
                        }
                        if (playlistId == null || !ProfileWorkOwner.isBound(app, profile)) return@launch
                        profileDataPrefs(app, profile.id).saveImportedPlaylistSort(listOf(playlistId))
                        withContext(NzikDispatchers.UI) {
                            if (!ownsSource()) return@withContext
                            if (menuState.isCurrentMenu(menuKey)) menuState.hide()
                            Toaster.done()
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        Timber.tag("OnlinePlaylistItemMenu").e(error, "Unable to import playlist")
                        if (ownsSource()) Toaster.e(R.string.playlist_import_failed)
                    }
                }
            }
        }
        importDialog.RenderAboveMenu(menuState)
        val addToPlaylist = rememberCollectionAddAction(
            sourceId = sourceId,
            menuState = menuState,
            canImportCollection = importStatus.canOpenImport,
            hasTracks = !pickerSongs.isNullOrEmpty(),
            importDialogOpen = importDialog.isActive,
            openImport = importDialog::open,
            menuEntry = menuEntry,
            openPicker = playlistsMenu::openPicker,
        )

        val shuffleAction = SongShuffler.deferredMediaItems {
            val candidates = menuSongs
            val menuKey = menuState.transitionKey
            if (candidates == null || !ownsSource()) return@deferredMediaItems null
            val load: suspend () -> List<MediaItem>? = shuffle@{
                val shuffleSongs = if (context.preferences.getBoolean(parentalControlEnabledKey, false)) {
                    try {
                        withContext(NzikDispatchers.DATA) {
                            loadParentallyAllowedPlaylistShuffleSongs(candidates, Database.songTable::findByIds)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("OnlinePlaylistItemMenu").e(error, "Failed to load songs for shuffle")
                        if (ownsSource() && menuState.isCurrentMenu(menuKey)) warnPlaylistSongsUnavailable(true)
                        return@shuffle null
                    }
                } else songs.orEmpty()
                if (!ownsSource() || !menuState.isCurrentMenu(menuKey)) return@shuffle null
                shuffleSongs.map(::mediaItem)
            }
            load
        }
        val shuffle = shuffleAction.withMenuGuestLock(enabled = binder != null && songs?.isEmpty() != true) {
            if (songs == null) warnPlaylistSongsUnavailable(contentUnavailable)
            else shuffleAction.onShortClick()
        }

        val navigationActions = buildList<MenuIcon> {
            if (!offlineMode) {
                val openSource = OpenCollectionMenuAction(navController, menuState, sourceId, R.drawable.open, useExactSource = true)
                add(
                    openSource.withMenuClick(
                        enabledWhen = { ownsSource() && !OfflineMode.enabled(context) },
                        onClick = openSource::onShortClick,
                    ),
                )
            }
            val savedOwner = localPlaylist?.sourcePlaylistOwner()
            val sourceOwner = ownerChannel?.takeIf { !it.endpoint?.browseId.isNullOrBlank() }
            val displayOwner = displayAuthor?.takeIf(String::isNotBlank)?.let { PlaylistOwner(it, null) }
            val navigationOwner = if (!savedOwner?.endpoint?.browseId.isNullOrBlank()) savedOwner
                else sourceOwner?.copy(name = savedOwner?.name ?: sourceOwner.name ?: displayAuthor)
                    ?: savedOwner ?: displayOwner
            playlistOwnerAction(navigationOwner, navController, menuState)?.let(::add)
            if (!offlineMode && shareUrl != null) add(object : MenuIcon, Descriptive, Clickable {
                override val iconId: Int = R.drawable.play
                override val messageId: Int = R.string.player_action_listen_on_youtube_music
                @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
                override fun onShortClick() {
                    if (openExternalMenuLink {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(shareUrl)))
                    }) {
                        menuState.hide()
                    }
                }
                override fun onLongClick() {}
            })
        }
        val menuSections = listOfNotNull(
            MenuSection(R.string.common_playback_section_title, listOf(shuffle, playNext, enqueue)),
            MenuSection(
                R.string.library_management_section_title,
                buildList {
                    add(addToPlaylist)
                    if (!offlineMode) add(downloadAll)
                    add(deleteAll)
                    if (localPlaylist != null) {
                        add(rename)
                        add(renameAuthor)
                        if (playlistLinkKind(localPlaylist?.browseId) == PlaylistLinkKind.YouTubePlaylist) {
                            add(changePlaylistId)
                        }
                    }
                },
            ),
            MenuSection(R.string.common_navigation_section_title, navigationActions).takeIf { it.actions.isNotEmpty() },
        )
        SideEffect { sections = menuSections }
        val metadataLoading = fetchedSongs == null && !contentUnavailable

        MenuSheetSurface {
            downloadAllDialog.Render()
            deleteAllDialog.Render()
            rename.Render()
            renameAuthor.Render()
            changePlaylistId.Render()
            PlaylistItemDisplay(
                sourceId = sourceId,
                shareUrl = shareUrl,
                title = onlinePlaylistMenuTitle(
                    savedTitle = localPlaylist?.name,
                    sourceTitle = displayTitle,
                    loading = metadataLoading,
                    fallbackTitle = stringResource(
                        if (isPodcastSource) R.string.metadata_unknown_podcast else R.string.metadata_unknown_playlist
                    ),
                ),
                authorText = menuMetadataValue(localPlaylist?.displayAuthorName()) ?: menuMetadataValue(displayAuthor),
                metadataLoading = metadataLoading,
                thumbnailUrl = displayThumbnailUrl,
                songs = songs,
                completeSourceTracks = fetchedSongs,
                contentLoadFailed = contentUnavailable,
                owner = ownerChannel,
                onExistingPodcastImport = {
                    if (importStatus == CollectionImportStatus.Ready) importDialog.onShortClick()
                    else warnPlaylistSongsUnavailable(contentUnavailable)
                },
            )

            if (menuStyle == MenuStyle.List)
                PlaylistListMenu(menuSections)
            else
                PlaylistGridMenu(menuSections)
        }
    }

}

internal fun onlinePlaylistMenuTitle(
    savedTitle: String?,
    sourceTitle: String?,
    loading: Boolean,
    fallbackTitle: String,
): String = menuMetadataValue(savedTitle)
    ?: menuMetadataValue(sourceTitle)
    ?: fallbackTitle.takeUnless { loading }.orEmpty()

internal fun playlistMenuAuthorSubtitle(title: String?, author: String?, missingAuthor: String?): String? {
    val knownAuthor = menuMetadataValue(author) ?: return missingAuthor
    return distinctMenuMetadataSubtitle(title, knownAuthor)
}

internal suspend fun Database.importOnlinePlaylist(
    playlist: Playlist,
    songs: List<Song>,
    requestAllowed: () -> Boolean = { true },
): Long {
    val importSongs = songs.distinctBy(Song::id)
    require(importSongs.isNotEmpty())
    var importedId = 0L
    transaction {
        if (!requestAllowed()) throw CancellationException("The playlist import scope changed")
        val playlistId = playlistTable.insert(playlist)
        check(playlistId > 0) { "Online playlist could not be inserted" }
        importSongs.forEachIndexed { index, song ->
            insertIgnore(song.asMediaItem)
            songPlaylistMapTable.mapAtPosition(song.id, playlistId, index)
        }
        seedImportedPlaylistSource(playlist.copy(id = playlistId), importSongs)
        if (!requestAllowed()) throw CancellationException("The playlist import scope changed")
        importedId = playlistId
    }
    return importedId
}

private fun warnPlaylistSongsUnavailable(loadFailed: Boolean) {
    if (loadFailed) Toaster.e(R.string.common_load_failed)
    else ToastRelay.loadingWarning()
}
