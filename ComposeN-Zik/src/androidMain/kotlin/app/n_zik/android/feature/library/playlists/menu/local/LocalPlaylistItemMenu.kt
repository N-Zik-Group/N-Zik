package app.n_zik.android.feature.library.playlists.menu.local

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.library.playlists.dialog.ChangePlaylistBrowseIdDialog
import app.n_zik.android.feature.library.playlists.dialog.PlaylistInsertionDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistAuthorDialog
import app.n_zik.android.feature.library.playlists.dialog.RenamePlaylistDialog
import app.n_zik.android.feature.library.playlists.dialog.canChangePlaylistBrowseId
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.actions.collectionQueueActions
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.actions.openExternalMenuLink
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.sheet.MenuSheetSurface
import app.n_zik.android.design.menu.state.EntityMenuSnapshot
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.menu.state.ObserveEntityMenuSnapshot
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.design.menu.state.withMenuGuestLock
import app.n_zik.android.feature.library.playlists.components.DeletePlaylistConfirmation
import app.n_zik.android.feature.library.playlists.components.launchLocalPlaylistDeletion
import app.n_zik.android.feature.library.playlists.components.launchSavedPlaylistBookmarkToggle
import app.n_zik.android.feature.library.playlists.components.playlistRefreshOnOpenAction
import app.n_zik.android.feature.podcast.components.launchSavedPodcastBookmarkToggle
import app.n_zik.android.feature.settings.components.accounts.isYouTubeSyncEnabled
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.DynamicColor
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.canBookmarkPlaylist
import app.n_zik.android.data.database.mappings.canRefreshPlaylist
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.database.mappings.podcastEpisodeFallback
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.design.helpers.toast.ToastRelay
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.feature.library.playlists.actions.launchPlaylistSourceRefresh
import app.n_zik.android.feature.library.playlists.actions.supportsInsertionPosition
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.android.core.media.withPodcastSourceFallback
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.catalogue.podcastHeader
import app.n_zik.android.feature.library.playlists.menu.actions.OpenCollectionMenuAction
import app.n_zik.android.feature.library.playlists.menu.actions.playlistOwnerAction
import app.n_zik.android.feature.library.playlists.menu.actions.sourcePlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.actions.withSourcePlaylistOwner
import app.n_zik.android.feature.library.playlists.menu.online.onlinePlaylistShareUrl

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
class LocalPlaylistItemMenu private constructor(
    private val navController: NavController,
    playlistPreview: PlaylistPreview,
    override val menuState: MenuState,
    private val onDevice: Boolean,
    styleState: MutableState<MenuStyle>
) : Menu {

    private val initialPreview = playlistPreview
    private val snapshot = EntityMenuSnapshot(playlistPreview.playlist, getActiveProfile(appContext())) { it.id }
    private var songs by mutableStateOf<List<Song>?>(null)
    private val playlistPreview: PlaylistPreview
        get() = initialPreview.copy(playlist = snapshot.value, songCount = songs?.size ?: initialPreview.songCount)

    companion object {
        @Composable
        operator fun invoke(navController: NavController, playlistPreview: PlaylistPreview, onDevice: Boolean = false): LocalPlaylistItemMenu =
            LocalPlaylistItemMenu(
                navController = navController,
                playlistPreview = playlistPreview,
                onDevice = onDevice,
                menuState = LocalMenuState.current,
                styleState = rememberPreference(menuStyleKey, MenuStyle.List)
            )
    }

    lateinit var buttons: List<Button>
    private var offlineMode = false
    private val hasYouTubeLink: Boolean
        get() = !onDevice && playlistLinkKind(playlistPreview.playlist.browseId) != PlaylistLinkKind.Local
    private val externalPlaylistUrl: String?
        get() = playlistPreview.playlist.browseId?.takeIf { hasYouTubeLink && !offlineMode }?.let(::onlinePlaylistShareUrl)
    private val hasExternalPlaylistUrl: Boolean
        get() = externalPlaylistUrl != null
    override var menuStyle: MenuStyle by styleState

    private fun openPlaylistAction(): MenuIcon? {
        val browseId = playlistPreview.playlist.browseId?.takeIf { hasYouTubeLink && !offlineMode } ?: return null
        val action = OpenCollectionMenuAction(navController, menuState, browseId, R.drawable.open, useExactSource = true)
        return action.withMenuClick(
            enabledWhen = { !OfflineMode.enabled(appContext()) },
            onClick = action::onShortClick,
        )
    }

    @Composable
    override fun ListMenu() = LocalPlaylistListMenu(buttons, ownerAction = null)

    @Composable
    private fun LocalPlaylistListMenu(buttons: List<Button>, ownerAction: MenuIcon?) = ListMenu.Menu(title = null, showDragHandle = false) {
        // Section: Playback
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.getOrNull(0)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(1)?.let { if (it is MenuIcon) it.ListMenuItem() }

        buttons.getOrNull(2)?.let { if (it is MenuIcon) it.ListMenuItem() }

        // Section: Management
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        val mgmtEnd = if (hasExternalPlaylistUrl) buttons.size - 1 else buttons.size
        for (i in 3 until mgmtEnd) {
            buttons.getOrNull(i)?.let { if (it is MenuIcon) it.ListMenuItem() }
        }

        val openAction = openPlaylistAction()
        if (openAction != null || ownerAction != null || hasExternalPlaylistUrl) {
            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        }
        openAction?.ListMenuItem()
        ownerAction?.ListMenuItem()
        if (hasExternalPlaylistUrl) {
            buttons.lastOrNull()?.let { if (it is MenuIcon) it.ListMenuItem() }
        }
    }

    @Composable
    override fun GridMenu() = LocalPlaylistGridMenu(buttons, ownerAction = null)

    @Composable
    private fun LocalPlaylistGridMenu(buttons: List<Button>, ownerAction: MenuIcon?) = GridMenu.Menu(title = null, showDragHandle = false) {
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
        val mgmtEnd = if (hasExternalPlaylistUrl) buttons.size - 1 else buttons.size
        for (i in 3 until mgmtEnd) {
            buttons.getOrNull(i)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        }

        val openAction = openPlaylistAction()
        if (openAction != null || ownerAction != null || hasExternalPlaylistUrl) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
            }
        }
        openAction?.let { item { it.GridMenuItem() } }
        ownerAction?.let { item { it.GridMenuItem() } }
        if (hasExternalPlaylistUrl) {
            buttons.lastOrNull()?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        }
    }

    @Composable
    override fun MenuComponent() {
        if (!ObserveEntityMenuSnapshot(snapshot, { Database.playlistTable.findById(it) }, menuState::hide)) return
        val context = LocalContext.current
        val observedSongs = remember(snapshot) { Database.songPlaylistMapTable.sortSongsByPosition(snapshot.id) }
            .collectAsStateWithLifecycle<List<Song>?>(null, context = NzikDispatchers.DATA).value
        val projectedSongs = if (onDevice) {
            val deviceSongIds by remember(context, snapshot) {
                context.observeDeviceLibrary().map { it.songIds }
            }.collectAsStateWithLifecycle<Set<String>?>(null, context = NzikDispatchers.DATA)
            remember(observedSongs, deviceSongIds) {
                deviceSongIds?.let { ids -> observedSongs?.filter { it.isLocal && it.id in ids } }
            }
        } else observedSongs
        SideEffect { songs = projectedSongs }
        val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
        val playableSongs = remember(projectedSongs, parentalControlEnabled) {
            projectedSongs?.filterNot { it.isUnmatched || (parentalControlEnabled && it.title.hasExplicitPrefix()) }
        }
        val observedOfflineMode by OfflineMode.rememberEnabled()
        offlineMode = observedOfflineMode
        val binder = LocalPlayerServiceBinder.current
        val coroutineScope = rememberCoroutineScope()
        
        val savedPlaylist = playlistPreview.playlist
        val ownerBrowseId = savedPlaylist.browseId?.takeIf {
            !onDevice && !offlineMode && savedPlaylist.authorBrowseId == null &&
                playlistLinkKind(it) != PlaylistLinkKind.Local
        }
        LaunchedEffect(savedPlaylist.id, ownerBrowseId) {
            val id = ownerBrowseId ?: return@LaunchedEffect
            withContext(NzikDispatchers.DATA) {
                val table = Database.playlistTable
                val source = id.removePrefix(MODIFIED_PREFIX)
                val owner = if (playlistLinkKind(id) == PlaylistLinkKind.YouTubePodcast) {
                    Innertube.podcastHeader(source)?.getOrNull()?.owner
                } else {
                    YtMusic.getPlaylist(source).getOrNull()?.playlist?.channel
                }
                val enriched = savedPlaylist.withSourcePlaylistOwner(owner)
                val authorId = enriched.authorBrowseId
                val authorName = enriched.authorName ?: return@withContext
                table.updateSourceAuthor(savedPlaylist.id, id, authorId, authorName)
            }
        }
        val ownerAction = playlistOwnerAction(savedPlaylist.sourcePlaylistOwner(), navController, menuState)

        val insertionDialog = PlaylistInsertionDialog { playlistPreview.playlist }
        var playlistToDelete by remember { mutableStateOf<Playlist?>(null) }

        val downloadAllDialog = DownloadAllSongsDialog.forCollection { songs.orEmpty() }
        val downloadAll = downloadAllDialog.withMenuClick {
            val currentSongs = songs
            when {
                currentSongs == null -> ToastRelay.loadingWarning()
                currentSongs.isEmpty() -> Toaster.e(R.string.player_no_song_found)
                else -> downloadAllDialog.onShortClick()
            }
        }

        val refreshOnOpen = playlistRefreshOnOpenAction(playlistPreview.playlist)

        val deleteAllDialog = DeleteAllDownloadedSongsDialog { songs ?: emptyList() }
        val deleteAll = deleteAllDialog.withMenuClick {
            val currentSongs = songs
            when {
                currentSongs == null -> ToastRelay.loadingWarning()
                currentSongs.isEmpty() -> Toaster.e(R.string.player_no_song_found)
                else -> deleteAllDialog.onShortClick()
            }
        }

        val renamePlaylist = RenamePlaylistDialog { playlistPreview.playlist }
        val renameAuthor = RenamePlaylistAuthorDialog { playlistPreview.playlist }
        val changePlaylistId = ChangePlaylistBrowseIdDialog(menuState = menuState) { playlistPreview.playlist }

        val rename = object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int = R.drawable.title_edit
            override val messageId: Int = R.string.metadata_action_change_title
            @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
            override fun onShortClick() { renamePlaylist.onShortClick() }
            override fun onLongClick() {}
        }

        renamePlaylist.Render()
        renameAuthor.Render()
        changePlaylistId.Render()
        val source = savedPlaylist.podcastEpisodeFallback()
        fun playlistTrack(song: Song) = song.asMediaItem.withPodcastSourceFallback(source)
            .withHistorySource("playlist", savedPlaylist.id.toString(), savedPlaylist.cleanName())
        val (playNext, enqueue) = collectionQueueActions(
            context, menuState, { binder?.captureMenuQueueEdit() }, playableSongs, queueAvailable = binder != null,
        ) { playlistTrack(it) }

        val shuffleAction = SongShuffler.fromMediaItems {
            playableSongs.orEmpty().map(::playlistTrack)
        }
        val shuffle = shuffleAction.withMenuGuestLock(enabled = binder != null && playableSongs?.isEmpty() != true) {
            if (playableSongs == null) ToastRelay.loadingWarning()
            else shuffleAction.onShortClick()
        }

        val isSpecialPlaylist = playlistPreview.playlist.browseId?.removePrefix("VL") in listOf("LM", "SE")
        
        val isBookmarked = isPlaylistBookmarked(savedPlaylist)
        var bookmarkPending by remember { mutableStateOf(false) }

        fun toggleBookmark() {
            if (bookmarkPending || !canBookmarkPlaylist(savedPlaylist)) return
            val browseId = savedPlaylist.browseId ?: return
            val menuKey = menuState.transitionKey
            bookmarkPending = true
            if (launchSavedPodcastBookmarkToggle(
                    savedPlaylist, coroutineScope,
                    onRemoved = { if (menuState.isCurrentMenu(menuKey)) menuState.hide() },
                    onExistingImport = {
                        if (menuState.isCurrentMenu(menuKey)) {
                            menuState.hide()
                            NavRoutes.podcast.navigateHere(navController, browseId)
                        }
                    },
                    onFinished = { bookmarkPending = false },
                )
            ) return

            launchSavedPlaylistBookmarkToggle(context, savedPlaylist, browseId) {
                bookmarkPending = false
            }
        }

        // Define buttons
        buttons = run {
            val list = mutableListOf<Button>()
            
            list.add(shuffle)
            list.add(playNext)
            list.add(enqueue)
            if (!onDevice) {
                list.add(downloadAll)
                list.add(deleteAll)
            }
            

            if (playlistPreview.playlist.supportsInsertionPosition()) list.add(insertionDialog)

            val canChangeBrowseId = !onDevice && canChangePlaylistBrowseId(savedPlaylist)
            val canEditMetadata = !isSpecialPlaylist && !RewindPlaylists.isReservedName(savedPlaylist.name) &&
                (savedPlaylist.isEditable || hasYouTubeLink || canChangeBrowseId)
            if (canEditMetadata) {
                list.add(rename)
                val sourceKind = playlistLinkKind(savedPlaylist.browseId)
                if (sourceKind != PlaylistLinkKind.Local) list.add(renameAuthor)
                if (canChangeBrowseId) list.add(changePlaylistId)
            }

            if (savedPlaylist.isEditable) {
                list.add(object : MenuIcon, Descriptive, Clickable {
                    override val iconId: Int = R.drawable.trash
                    override val messageId: Int = R.string.common_action_delete
                    @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
                    override fun onShortClick() {
                        playlistToDelete = playlistPreview.playlist
                    }
                    override fun onLongClick() {}
                })
            }
            
            // Auto-sync toggle for this playlist
            if (!onDevice && playlistPreview.playlist.isYoutubePlaylist && playlistLinkKind(playlistPreview.playlist.browseId) == PlaylistLinkKind.YouTubePlaylist && isYouTubeSyncEnabled()) {
                list.add(object : MenuIcon, Descriptive, DynamicColor {
                    override var isFirstColor: Boolean = playlistPreview.playlist.isAutoSync
                    override val menuToggleState: Boolean get() = playlistPreview.playlist.isAutoSync
                    override val iconId: Int = R.drawable.sync
                    override val messageId: Int = R.string.sync_per_playlist_auto
                    @get:Composable override val menuIconTitle: String
                        get() = if (playlistPreview.playlist.isAutoSync) stringResource(R.string.sync_per_playlist_auto_on) else stringResource(R.string.sync_per_playlist_auto_off)
                    override fun onShortClick() {
                        val id = playlistPreview.playlist.id
                        val app = context.applicationContext
                        val owner = ProfileWorkOwner.capture(app) ?: return Toaster.e(R.string.common_error_title)
                        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                            try {
                                val updated = Database.awaitWriteBatch {
                                    ProfileWorkOwner.isBound(app, owner) && playlistTable.toggleAutoSync(id) > 0
                                }
                                if (!ProfileWorkOwner.isBound(app, owner)) return@launch
                                if (updated) Toaster.done() else Toaster.e(R.string.common_error_title)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                Timber.tag("LocalPlaylistItemMenu").e(error, "Unable to update playlist auto-sync")
                                if (ProfileWorkOwner.isBound(app, owner)) Toaster.e(R.string.common_error_title)
                            }
                        }
                        menuState.hide()
                    }
                    override fun onLongClick() {}
                })
            }

            if (!onDevice && canRefreshPlaylist(playlistPreview.playlist) && !offlineMode) {
                list.add(object : MenuIcon, Descriptive, Clickable {
                    override val iconId: Int = R.drawable.sync
                    override val messageId: Int = R.string.sync_action_sync
                    @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
                    override fun onShortClick() {
                        launchPlaylistSourceRefresh(playlistPreview.playlist, NzikDispatchers.fireAndForget(NzikDispatchers.UI))
                        menuState.hide()
                    }
                    override fun onLongClick() {}
                })
            }

            if (!onDevice && canRefreshPlaylist(playlistPreview.playlist)) {
                list.add(refreshOnOpen.withMenuClick {
                    refreshOnOpen.onShortClick()
                    val state = if (refreshOnOpen.enabled) R.string.common_state_enabled else R.string.common_option_disabled
                    Toaster.s(R.string.common_setting_value_applied, formatArgs = arrayOf(
                        context.getString(R.string.playlist_refresh_on_open), context.getString(state),
                    ))
                })
            }

            if (hasExternalPlaylistUrl) {
                list.add(object : MenuIcon, Descriptive, Clickable {
                    override val iconId: Int = R.drawable.play
                    override val messageId: Int = R.string.player_action_listen_on_youtube_music
                    @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
                    override fun onShortClick() {
                        val url = externalPlaylistUrl ?: return
                        if (openExternalMenuLink {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }) {
                            menuState.hide()
                        }
                    }
                    override fun onLongClick() {}
                })
            }

            list
        }

        MenuSheetSurface {
            DialogPresence(target = playlistToDelete) { playlist ->
                DeletePlaylistConfirmation(
                    playlist = playlist,
                    onDismiss = { playlistToDelete = null },
                    onConfirm = {
                        if (playlistToDelete?.id == playlist.id) {
                            playlistToDelete = null
                            launchLocalPlaylistDeletion(context, listOf(playlist))
                            menuState.hide()
                        }
                    },
                )
            }
            insertionDialog.Render()
            downloadAllDialog.Render()
            deleteAllDialog.Render()
            LocalPlaylistMenuHeader(
                snapshot = snapshot,
                hasYouTubeLink = { hasYouTubeLink },
                playlistPreview, isBookmarked, savedPlaylist.displayAuthorName(),
                bookmarkEnabled = !bookmarkPending, onBookmarkToggle = ::toggleBookmark,
            )

            if (menuStyle == MenuStyle.List)
                LocalPlaylistListMenu(buttons, ownerAction)
            else
                LocalPlaylistGridMenu(buttons, ownerAction)
        }
    }

}
