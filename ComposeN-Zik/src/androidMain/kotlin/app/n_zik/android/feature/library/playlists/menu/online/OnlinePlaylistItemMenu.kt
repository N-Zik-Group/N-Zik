@file:JvmName("OnlinePlaylistItemMenuKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.library.playlists.menu.online

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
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
import app.n_zik.android.app.navigation.graph.LibraryBrowseKind
import app.n_zik.android.app.navigation.graph.rememberLibraryBrowseDestination
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.database.mappings.podcastEpisodeFallback
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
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
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.playlists.actions.saveImportedPlaylistSort
import app.n_zik.android.feature.library.playlists.components.rememberOnlinePlaylistBookmark
import app.n_zik.android.feature.library.playlists.dialog.ChangePlaylistBrowseIdDialog
import app.n_zik.android.feature.library.playlists.dialog.ImportPlaylistDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistAuthorDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistDialog
import app.n_zik.android.feature.library.playlists.menu.actions.CollectionImportStatus
import app.n_zik.android.feature.library.playlists.menu.actions.rememberCollectionAddAction
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube

@UnstableApi
private class OnlineMenuSource(
    val sourceId: String,
    playlist: Innertube.PlaylistItem,
    val app: Context,
    val profile: ProfileStorageIdentity,
    val ownsSource: () -> Boolean,
) {
    val isPodcastSource = isPodcastBrowseId(sourceId.removePrefix(MODIFIED_PREFIX))
    private val sourceChanged = sourceId != playlist.key
    var fetchedSongs by mutableStateOf<List<Song>?>(null)
    var partialSongs by mutableStateOf<List<Song>?>(null)
    var sourceContent by mutableStateOf<OnlinePlaylistContent?>(null)
    var contentLoadFailed by mutableStateOf(false)

    var displayTitle by mutableStateOf(
        (menuMetadataValue(playlist.title) ?: menuMetadataValue(playlist.info?.name)).takeUnless { sourceChanged }
    )
    var displayAuthor by mutableStateOf(playlist.channel?.name.takeUnless { sourceChanged })
    var ownerChannel by mutableStateOf(playlist.channel.takeUnless { sourceChanged })
    var displayThumbnailUrl by mutableStateOf(playlist.thumbnail?.url.takeUnless { sourceChanged })
    var editRevision by mutableIntStateOf(0)
    val unknownRatings get() = sourceContent?.songsRatingUnknownIds.orEmpty()

    suspend fun load() {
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
        if (!fetchAllowed()) return
        update(result)
    }

    private fun update(result: OnlinePlaylistContent?) {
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

    @Composable
    fun rememberEditor(offlineMode: Boolean, parentalControlEnabled: Boolean) =
        if (isPodcastSource || offlineMode || parentalControlEnabled) null else {
            rememberPlaylistEditor(sourceId.removePrefix(MODIFIED_PREFIX), ownsSource) {
                editRevision++
            }
        }

    @Composable
    fun rememberAvailableSongs(savedPlaylistId: Long?, parentalControlEnabled: Boolean): List<Song>? {
        val savedSongs by remember(savedPlaylistId) {
            savedPlaylistId?.let { Database.songPlaylistMapTable.sortSongsByPosition(it) } ?: flowOf(null)
        }.collectAsStateWithLifecycle<List<Song>?>(null, context = NzikDispatchers.DATA)
        val unknownRatings = this.unknownRatings
        val visibleFetchedSongs = remember(fetchedSongs, parentalControlEnabled, unknownRatings) {
            fetchedSongs?.filter {
                menuAllowsTrack(it.title, parentalControlEnabled) &&
                    (!parentalControlEnabled || it.id !in unknownRatings)
            }
        }
        return remember(visibleFetchedSongs, savedSongs, parentalControlEnabled) {
            visibleFetchedSongs ?: savedSongs?.filter { menuAllowsTrack(it.title, parentalControlEnabled) }
        }
    }

    fun importStatus(contentUnavailable: Boolean) = when {
        unknownRatings.isNotEmpty() -> CollectionImportStatus.Unavailable
        fetchedSongs?.isNotEmpty() == true -> CollectionImportStatus.Ready
        fetchedSongs != null -> CollectionImportStatus.Empty
        contentUnavailable -> CollectionImportStatus.Unavailable
        else -> CollectionImportStatus.Loading
    }

    fun importPlaylist(text: String, unknownRatings: Set<String>, menuState: MenuState) {
        if (!ownsSource()) return
        val importSongs = fetchedSongs?.takeIf { it.isNotEmpty() && unknownRatings.isEmpty() }
            ?: return
        val newPlaylist = Playlist(name = text, browseId = sourceId).withSourcePlaylistOwner(ownerChannel)
        val menuKey = menuState.transitionKey
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            try {
                savePlaylist(newPlaylist, importSongs, menuState, menuKey)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Timber.tag("OnlinePlaylistItemMenu").e(error, "Unable to import playlist")
                if (ownsSource()) Toaster.e(R.string.playlist_import_failed)
            }
        }
    }

    private suspend fun savePlaylist(newPlaylist: Playlist, importSongs: List<Song>, menuState: MenuState, menuKey: Int) {
        val playlistId = Database.awaitWriteBatch {
            if (!ownsSource()) return@awaitWriteBatch null
            importOnlinePlaylist(newPlaylist, importSongs, ownsSource)
        }
        if (playlistId == null || !ProfileWorkOwner.isBound(app, profile)) return
        profileDataPrefs(app, profile.id).saveImportedPlaylistSort(listOf(playlistId))
        withContext(NzikDispatchers.UI) {
            if (!ownsSource()) return@withContext
            if (menuState.isCurrentMenu(menuKey)) menuState.hide()
            Toaster.done()
        }
    }
}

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
        val context = LocalContext.current
        val app = context.applicationContext
        val profile = remember(app) { ProfileWorkOwner.capture(app) } ?: return
        val kind = if (isPodcastBrowseId(playlist.key)) LibraryBrowseKind.Podcast else LibraryBrowseKind.Playlist
        val sourceId = rememberLibraryBrowseDestination(playlist.key, kind)?.browseId
        val currentSourceId by rememberUpdatedState(sourceId)
        if (sourceId == null) {
            PendingLibraryItemMenu()
            return
        }
        val source = remember(sourceId, app, profile) {
            OnlineMenuSource(sourceId, playlist, app, profile) {
                Innertube.browseSessionGeneration.value == browseGeneration &&
                    currentSourceId == sourceId && ProfileWorkOwner.isBound(app, profile)
            }
        }
        source.RenderMenu(context, menuEntry)
    }

    @Composable
    private fun OnlineMenuSource.RenderMenu(context: Context, menuEntry: MenuState.Entry?) {
        val binder = LocalPlayerServiceBinder.current
        val offlineMode by OfflineMode.rememberEnabled()
        val shareUrl = onlinePlaylistShareUrl(sourceId)
        val localPlaylist by rememberOnlinePlaylistBookmark(context, sourceId)
        val savedPlaylistId = localPlaylist?.id?.takeIf { offlineMode || contentLoadFailed }
        val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
        val unknownRatings = this.unknownRatings
        val menuSongs = rememberAvailableSongs(savedPlaylistId, parentalControlEnabled)
        val liveSongs = rememberMenuSongs(menuSongs, parentalControlEnabled)
        val songs by liveSongs
        val contentUnavailable = contentLoadFailed || offlineMode
        val rename = RenamePlaylistDialog { localPlaylist }
        val renameAuthor = RenamePlaylistAuthorDialog { localPlaylist }
        val changePlaylistId = ChangePlaylistBrowseIdDialog(menuState = menuState) { localPlaylist }
        val youtubeEditor = rememberEditor(offlineMode, parentalControlEnabled)
        LaunchedEffect(sourceId, offlineMode, editRevision) {
            if (!offlineMode) load()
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
        val pickerTracks = rememberPickerTracks(songs, parentalControlEnabled, unknownRatings)
        val pickerState = rememberMenuSongs(pickerTracks, parentalControlEnabled)
        val pickerSongs by pickerState
        val playlistsMenu = rememberPicker(context, pickerState, unknownRatings,
            partialSource = songs.isNullOrEmpty() && !partialSongs.isNullOrEmpty(),
            mediaItem = ::mediaItem,
        )

        val downloadAllDialog = DownloadAllSongsDialog.forCollection { songs.orEmpty() }
        val downloadAll = downloadAllDialog.withMenuClick {
            withLoadedSongs(songs, contentUnavailable, downloadAllDialog::onShortClick)
        }
        val deleteAllDialog = DeleteAllDownloadedSongsDialog { songs.orEmpty() }
        val deleteAll = deleteAllDialog.withMenuClick {
            withLoadedSongs(songs, contentUnavailable, deleteAllDialog::onShortClick)
        }

        val importStatus = importStatus(contentUnavailable)
        val importDialog = key(sourceId) {
            ImportPlaylistDialog(
                initialValue = cleanPrefix(localPlaylist?.name ?: displayTitle ?: ""),
                unavailableMessage = importStatus.unavailableMessage,
            ) { text ->
                importPlaylist(text, unknownRatings, menuState)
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

        val shuffle = rememberShuffleAction(context, menuSongs, liveSongs, contentUnavailable, binder != null, ::playbackItem)

        val menuSections = onlinePlaylistMenuSections(
            context = context,
            navController = navController,
            menuState = menuState,
            sourceId = sourceId,
            offlineMode = offlineMode,
            ownsSource = ownsSource,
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

        MenuSheetSurface {
            downloadAllDialog.Render()
            deleteAllDialog.Render()
            rename.Render()
            renameAuthor.Render()
            changePlaylistId.Render()
            MenuHeader(localPlaylist, shareUrl, songs, contentUnavailable) {
                if (importStatus == CollectionImportStatus.Ready) importDialog.onShortClick()
                else warnPlaylistSongsUnavailable(contentUnavailable)
            }

            if (menuStyle == MenuStyle.List)
                PlaylistListMenu(menuSections)
            else
                PlaylistGridMenu(menuSections)
        }
    }

    @Composable
    private fun OnlineMenuSource.rememberPickerTracks(
        songs: List<Song>?, parentalControlEnabled: Boolean, unknownRatings: Set<String>,
    ) = remember(songs, partialSongs, parentalControlEnabled, unknownRatings) {
        collectionMenuPickerSongs(
            songs?.filterNot { it.id in unknownRatings },
            partialSongs?.filterNot { it.id in unknownRatings },
            parentalControlEnabled,
        )
    }

    @Composable
    private fun OnlineMenuSource.rememberPicker(
        context: Context,
        pickerSongs: State<List<Song>?>,
        unknownRatings: Set<String>,
        partialSource: Boolean,
        mediaItem: (Song) -> MediaItem,
    ) = PlaylistsMenu.init(
        navController = navController,
        mediaItems = {
            if (!ownsSource()) emptyList()
            else {
                val filterExplicit = context.preferences.getBoolean(parentalControlEnabledKey, false)
                pickerSongs.value.orEmpty().filter {
                    it.id !in unknownRatings && menuAllowsTrack(it.title, filterExplicit)
                }.map(mediaItem)
            }
        },
        partialSource = partialSource,
        onFailure = { _, _ -> },
        finalAction = { menuState.hide() }
    )

    // Resolve the current menu state on click, after any metadata or parental control changes.
    private fun withLoadedSongs(currentSongs: List<Song>?, contentUnavailable: Boolean, action: () -> Unit) {
        when {
            currentSongs == null -> warnPlaylistSongsUnavailable(contentUnavailable)
            currentSongs.isEmpty() -> Toaster.e(R.string.player_no_song_found)
            else -> action()
        }
    }

    @Composable
    private fun OnlineMenuSource.rememberShuffleAction(
        context: Context,
        menuSongs: List<Song>?,
        liveSongs: State<List<Song>?>,
        contentUnavailable: Boolean,
        queueAvailable: Boolean,
        playbackItem: (Song) -> MediaItem,
    ): MenuIcon {
        val songs by liveSongs
        val shuffleAction = SongShuffler.deferredMediaItems {
            val candidates = menuSongs
            val menuKey = menuState.transitionKey
            if (candidates == null || !ownsSource()) return@deferredMediaItems null
            val load: suspend () -> List<MediaItem>? = shuffle@{
                val shuffleSongs = if (context.preferences.getBoolean(parentalControlEnabledKey, false)) {
                    allowedShuffleSongs(candidates, menuKey) ?: return@shuffle null
                } else songs.orEmpty()
                if (!ownsSource() || !menuState.isCurrentMenu(menuKey)) return@shuffle null
                shuffleSongs.map(playbackItem)
            }
            load
        }
        return shuffleAction.withMenuGuestLock(enabled = queueAvailable && songs?.isEmpty() != true) {
            if (songs == null) warnPlaylistSongsUnavailable(contentUnavailable)
            else shuffleAction.onShortClick()
        }
    }

    private suspend fun OnlineMenuSource.allowedShuffleSongs(candidates: List<Song>, menuKey: Int): List<Song>? =
        try {
            withContext(NzikDispatchers.DATA) {
                loadParentallyAllowedPlaylistShuffleSongs(candidates, Database.songTable::findByIds)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("OnlinePlaylistItemMenu").e(error, "Failed to load songs for shuffle")
            if (ownsSource() && menuState.isCurrentMenu(menuKey)) warnPlaylistSongsUnavailable(true)
            null
        }

    @Composable
    private fun OnlineMenuSource.MenuHeader(
        localPlaylist: Playlist?,
        shareUrl: String?,
        songs: List<Song>?,
        contentUnavailable: Boolean,
        onExistingPodcastImport: () -> Unit,
    ) {
        val metadataLoading = fetchedSongs == null && !contentUnavailable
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
            onExistingPodcastImport = onExistingPodcastImport,
        )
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
