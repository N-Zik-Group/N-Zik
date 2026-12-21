@file:JvmName("OnlinePlaylistItemMenuKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.library.playlists.menu.online

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.playlists.dialog.ChangePlaylistBrowseIdDialog
import app.n_zik.android.feature.library.playlists.dialog.ImportPlaylistDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistAuthorDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistDialog
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.menu.actions.collectionQueueActions
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.entries.distinctMenuMetadataSubtitle
import app.n_zik.android.design.menu.entries.menuMetadataValue
import app.n_zik.android.design.menu.sheet.MenuSheetSurface
import app.n_zik.android.design.menu.sheet.PendingLibraryItemMenu
import app.n_zik.android.design.menu.state.LocalMenuEntry
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.menu.state.ObserveMenuProfile
import app.n_zik.android.design.menu.state.collectionMenuPickerSongs
import app.n_zik.android.design.menu.state.menuAllowsTrack
import app.n_zik.android.design.menu.state.rememberMenuSongs
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.design.menu.state.withMenuGuestLock
import app.n_zik.android.app.navigation.graph.LibraryBrowseKind
import app.n_zik.android.app.navigation.graph.rememberLibraryBrowseDestination
import app.n_zik.android.feature.library.playlists.components.rememberOnlinePlaylistBookmark
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.database.mappings.podcastEpisodeFallback
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.feature.library.playlists.actions.saveImportedPlaylistSort
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.innertube.Innertube
import app.n_zik.android.feature.library.playlists.menu.actions.CollectionImportStatus
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner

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

    private var sections by mutableStateOf(emptyList<OnlinePlaylistMenuSection>())
    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() = PlaylistListMenu(sections)

    @Composable
    override fun GridMenu() = PlaylistGridMenu(sections)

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
        val unknownRatings = sourceContent?.songsRatingUnknownIds.orEmpty()
        val visibleFetchedSongs = remember(fetchedSongs, parentalControlEnabled, unknownRatings) {
            fetchedSongs?.filter {
                menuAllowsTrack(it.title, parentalControlEnabled) &&
                    (!parentalControlEnabled || it.id !in unknownRatings)
            }
        }
        val menuSongs = remember(visibleFetchedSongs, savedSongs, parentalControlEnabled) {
            visibleFetchedSongs ?: savedSongs?.filter { menuAllowsTrack(it.title, parentalControlEnabled) }
        }
        val songs by rememberMenuSongs(menuSongs, parentalControlEnabled)
        val contentUnavailable = contentLoadFailed || offlineMode
        val rename = RenamePlaylistDialog { localPlaylist }
        val renameAuthor = RenamePlaylistAuthorDialog { localPlaylist }
        val changePlaylistId = ChangePlaylistBrowseIdDialog(menuState = menuState) { localPlaylist }

        var editRevision by remember(sourceId) { mutableIntStateOf(0) }
        val youtubeEditor = if (isPodcastSource || offlineMode || parentalControlEnabled) null else {
            rememberPlaylistEditor(sourceId.removePrefix(MODIFIED_PREFIX), ::ownsSource) {
                editRevision++
            }
        }

        LaunchedEffect(sourceId, offlineMode, editRevision) {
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
                displayThumbnailUrl = result.thumbnailUrl ?: displayThumbnailUrl.takeIf { editRevision == 0 }
            }
            sourceContent = result
            fetchedSongs = result?.songs
            partialSongs = result?.takeIf { it.songs == null }?.availableSongs
            contentLoadFailed = result?.songs == null
        }

        val currentContent = sourceContent
        fun mediaItem(song: Song) = onlinePlaylistMenuMediaItem(song, currentContent, localPlaylist.podcastEpisodeFallback())
        fun playbackItem(song: Song) = mediaItem(song).fromOnlinePlaylist(
            sourceId, localPlaylist?.cleanName() ?: displayTitle, displayThumbnailUrl,
        )

        val (playNext, enqueue) = collectionQueueActions(
            context, menuState, { binder?.captureMenuQueueEdit() }, songs, contentUnavailable, mediaItemForQueue = ::playbackItem,
            queueAvailable = binder != null,
        )

        val pickerTracks = remember(songs, partialSongs, parentalControlEnabled, unknownRatings) {
            collectionMenuPickerSongs(
                songs?.filterNot { it.id in unknownRatings },
                partialSongs?.filterNot { it.id in unknownRatings },
                parentalControlEnabled,
            )
        }
        val pickerSongs by rememberMenuSongs(pickerTracks, parentalControlEnabled)
        val playlistsMenu = PlaylistsMenu.init(
            navController = navController,
            mediaItems = {
                if (!ownsSource()) emptyList()
                else {
                    val filterExplicit = context.preferences.getBoolean(parentalControlEnabledKey, false)
                    pickerSongs.orEmpty().filter {
                        it.id !in unknownRatings && menuAllowsTrack(it.title, filterExplicit)
                    }.map(::mediaItem)
                }
            },
            partialSource = songs.isNullOrEmpty() && !partialSongs.isNullOrEmpty(),
            onFailure = { _, _ -> },
            finalAction = { menuState.hide() }
        )

        val downloadAllDialog = DownloadAllSongsDialog.forCollection { songs.orEmpty() }
        val downloadAll = downloadAllDialog.withMenuClick {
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
            unknownRatings.isNotEmpty() -> CollectionImportStatus.Unavailable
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
                val importSongs = fetchedSongs?.takeIf { it.isNotEmpty() && unknownRatings.isEmpty() }
                    ?: return@ImportPlaylistDialog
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
                shuffleSongs.map(::playbackItem)
            }
            load
        }
        val shuffle = shuffleAction.withMenuGuestLock(enabled = binder != null && songs?.isEmpty() != true) {
            if (songs == null) warnPlaylistSongsUnavailable(contentUnavailable)
            else shuffleAction.onShortClick()
        }

        val menuSections = onlinePlaylistMenuSections(
            context = context,
            navController = navController,
            menuState = menuState,
            sourceId = sourceId,
            offlineMode = offlineMode,
            ownsSource = ::ownsSource,
            localPlaylist = localPlaylist,
            ownerChannel = ownerChannel,
            displayAuthor = displayAuthor,
            shareUrl = shareUrl,
            hasSongs = !songs.isNullOrEmpty(),
            playbackActions = listOf(shuffle, playNext, enqueue),
            addToPlaylist = addToPlaylist,
            downloadAll = downloadAll,
            deleteAll = deleteAll,
            rename = rename,
            renameAuthor = renameAuthor,
            changePlaylistId = changePlaylistId,
            youtubeEditor = youtubeEditor,
        )
        SideEffect { sections = menuSections }
        val metadataLoading = fetchedSongs == null && !contentUnavailable

        MenuSheetSurface {
            downloadAllDialog.Render()
            deleteAllDialog.Render()
            rename.Render()
            renameAuthor.Render()
            changePlaylistId.Render()
            OnlinePlaylistMenuHeader(
                ownerProfile = ownerProfile,
                browseGeneration = browseGeneration,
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
