package app.n_zik.android.feature.library.songs.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import timber.log.Timber

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.app.navigation.header.TabToolBar
import app.n_zik.android.app.navigation.tabs.collection.LikeComponent
import app.n_zik.android.app.navigation.tabs.collection.showAddToFavoritesShortcut
import app.n_zik.android.app.navigation.tabs.playback.Radio
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.resolveTrackArtistName
import app.n_zik.android.core.media.withPlaybackAlbum
import app.n_zik.android.core.media.withPodcastSource
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.sync.FavoriteAction
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.design.dialog.common.actions.DeleteSongDialog
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.actions.collectionQueueActions
import app.n_zik.android.design.menu.actions.rememberListenOnMenuAction
import app.n_zik.android.design.menu.actions.rememberListenTogetherTrackMenuActions
import app.n_zik.android.design.menu.info.rememberClipCommentsAction
import app.n_zik.android.design.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.backup.exporting.dialog.ExportCacheDialog
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.library.songs.components.GoToAlbum
import app.n_zik.android.feature.library.songs.components.GoToArtist
import app.n_zik.android.feature.library.songs.components.rememberGoToAlbum
import app.n_zik.android.feature.library.songs.components.rememberTrackAlbumLink
import app.n_zik.android.feature.library.songs.dialog.library.ChangeAuthorDialog
import app.n_zik.android.feature.library.songs.dialog.library.ChangeCoverDialog
import app.n_zik.android.feature.library.songs.dialog.library.RenameSongDialog
import app.n_zik.android.feature.library.songs.dialog.metadata.EditMetadataDialog
import app.n_zik.android.feature.library.songs.dialog.update.UpdateSongDialog
import app.n_zik.android.feature.player.menu.playerMenuMediaItem
import app.n_zik.android.feature.player.menu.TrackMenuHeaderActions
import app.n_zik.android.feature.player.menu.rememberItemWaveformRefreshAction
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.isUnmatchedImport

@UnstableApi
@ExperimentalFoundationApi
class SongItemMenu private constructor(
    private val navController: NavController,
    song: Song,
    playbackAlbumId: String?,
    playbackAlbumTitle: String?,
    sourceMediaItem: (() -> MediaItem)?,
    private val podcastBrowseId: String?,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>,
    private val onMenuDestinationOpened: (() -> Unit)?,
): Menu {

    private val source by lazy { sourceMediaItem?.invoke() }
    private val albumId by lazy { playbackAlbumId ?: source?.mediaMetadata?.extras?.getString("albumId") }
    private val albumTitle by lazy { playbackAlbumTitle ?: source?.mediaMetadata?.albumTitle?.toString() }

    private val snapshot = SongMenuSnapshot(song, getActiveProfile(appContext()))
    private val song: Song get() = snapshot.song

    companion object {
        @Composable
        operator fun invoke(
            navController: NavController,
            song: Song,
            playbackAlbumId: String? = null,
            playbackAlbumTitle: String? = null,
            podcastBrowseId: String? = null,
            sourceMediaItem: (() -> MediaItem)? = null,
            onMenuDestinationOpened: (() -> Unit)? = null,
        ): SongItemMenu =
            SongItemMenu(
                navController = navController,
                song = song,
                playbackAlbumId = playbackAlbumId,
                playbackAlbumTitle = playbackAlbumTitle,
                podcastBrowseId = podcastBrowseId ?: song.podcastBrowseId,
                sourceMediaItem = sourceMediaItem,
                menuState = LocalMenuState.current,
                styleState = rememberPreference( menuStyleKey, MenuStyle.List ),
                onMenuDestinationOpened = onMenuDestinationOpened,
            )
    }

    override fun openMenu() = menuState.display(onMenuDestinationOpened) { MenuComponent() }

    private var buttons: List<Button> = emptyList()
    var refreshBtn: Button? = null
    private var showLastFmSection = false
    private var offlineMode = false
    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() = ListMenu(buttons, rememberListenTogetherTrackMenuActions(song, menuState))

    @Composable
    private fun ListMenu(
        buttons: List<Button>,
        listenTogetherActions: List<MenuIcon>,
    ) = SongItemListMenu(
        buttons, listenTogetherActions, { song.isLocal }, { showLastFmSection }, { offlineMode },
        { refreshBtn },
        comments = rememberClipCommentsAction(song, offlineMode, menuState),
        rating = if (offlineMode || song.isLocal || song.isUnmatchedImport) null else rememberRatingMenu(song),
    )

    @Composable
    override fun GridMenu() = GridMenu(buttons, rememberListenTogetherTrackMenuActions(song, menuState))

    @Composable
    private fun GridMenu(
        buttons: List<Button>,
        listenTogetherActions: List<MenuIcon>,
    ) = SongItemGridMenu(
        buttons = buttons,
        listenTogetherActions = listenTogetherActions,
        isLocal = { song.isLocal },
        refreshBtn = { refreshBtn },
        showLastFmSection = { showLastFmSection },
        offlineMode = { offlineMode },
        comments = rememberClipCommentsAction(song, offlineMode, menuState),
        rating = if (offlineMode || song.isLocal || song.isUnmatchedImport) null else rememberRatingMenu(song),
    )

    @Composable
    override fun MenuComponent() {
        val context = LocalContext.current
        ObserveSongMenuSnapshot(snapshot, onProfileChanged = menuState::hide)
        val binder = LocalPlayerServiceBinder.current

        offlineMode = OfflineMode.rememberEnabled().value

        val showDisliked by rememberPreference(excludeDislikedSongsKey, DislikeMode.Enabled)
        refreshBtn = rememberItemWaveformRefreshAction(binder, song.id, menuState)

        val renameSong = RenameSongDialog{ song }
        val changeAuthor = ChangeAuthorDialog{ song }
        val changeCover = ChangeCoverDialog{ song }
        val editMetadata = EditMetadataDialog{ song }
        fun mediaItemForPlayback(): MediaItem {
            val item = (source?.let { playerMenuMediaItem(it, song) } ?: song.asMediaItem)
                .withPodcastSource(podcastBrowseId)
            val explicitAlbum = albumId?.takeUnless { song.isLocal }
            return if (explicitAlbum != null) item.withPlaybackAlbum(explicitAlbum, albumTitle) else item
        }
        val requiresMatching = song.isUnmatchedImport
        val startRadio = Radio.fromMediaItem {
            if (requiresMatching) {
                Toaster.w(R.string.player_matching_required_message)
                null
            } else mediaItemForPlayback()
        }
        val (playNext, enqueue) = collectionQueueActions(
            appContext(), menuState, { binder?.captureMenuQueueEdit() }, listOf(song),
            queueAvailable = binder != null && !requiresMatching,
        ) { mediaItemForPlayback() }

        val albumLink by rememberTrackAlbumLink(song, albumId, albumTitle)

        val infoButton = rememberSongInformationMenuAction(
            song = { song },
            albumLink = { albumLink },
            navController = navController,
            source = source,
            menuState = menuState,
            requiresMatching = requiresMatching,
            mediaItemForPlayback = ::mediaItemForPlayback,
        )
        val addToFavorite = LikeComponent.forMediaItem(
            isVisible = { showAddToFavoritesShortcut(song.likedAt, showDisliked.isEnabled) },
        ) {
            source?.let { playerMenuMediaItem(it, song) } ?: song.asMediaItem
        }
        val addToPlaylist = PlaylistsMenu.init(
            navController = navController,
            songId = song.id,
            mediaItems = { _ -> listOf(mediaItemForPlayback()) },
            localDestinationsOnly = song.isLocal,
            onFailure = { throwable, preview ->
                Timber.tag("SongItemMenu").e(throwable, "Failed to add songs to playlist ${preview.playlist.name}")
            },
            finalAction = {}
        )
        val deleteSongDialog = DeleteSongDialog { song }
        val artistsData by remember(song.id) {
            Database.artistTable.findBySongId(song.id)
        }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)

        val artists = rememberTrackMenuArtists(source, song, artistsData)
        val goToArtistFallback = remember(song) {
            GoToArtist( navController, song, menuState )
        }
        val goToAlbum = rememberGoToAlbum(navController, song, menuState, albumLink, albumId, albumTitle)
        val updateDialog = UpdateSongDialog( song )
        val exportCacheDialog = ExportCacheDialog( binder ) { song }
        val listenOn = if (!offlineMode && !song.isLocal && !requiresMatching) rememberListenOnMenuAction(song.id, menuState) else null

        val (changeAlbumId, changeArtistId) = rememberTrackMenuBrowseIdDialogs(
            song = song,
            menuState = menuState,
            initialAlbumQuery = albumTitle,
            album = { albumLink?.album },
            artists = { artistsData },
        )
        showLastFmSection = rememberTrackMenuLastFmVisible(offlineMode, song.isLocal)

        val updatedButtons = songMenuActionOrder(
            song = song,
            currentSong = { song },
            artists = artists,
            navController = navController,
            menuState = menuState,
            podcastBrowseId = podcastBrowseId,
            showLastFmSection = showLastFmSection,
            infoButton = infoButton,
            editMetadata = editMetadata,
            renameSong = renameSong,
            changeAuthor = changeAuthor,
            changeCover = changeCover,
            startRadio = startRadio,
            playNext = playNext,
            enqueue = enqueue,
            addToFavorite = addToFavorite,
            addToPlaylist = addToPlaylist,
            goToAlbum = goToAlbum,
            goToArtistFallback = goToArtistFallback,
            changeAlbumId = changeAlbumId,
            changeArtistId = changeArtistId,
            updateDialog = updateDialog,
            listenOn = listenOn,
            deleteSongDialog = deleteSongDialog,
            exportCacheDialog = exportCacheDialog,
        )

        renameSong.Render()
        changeCover.Render()
        if (song.isLocal) editMetadata.Render() else changeAuthor.Render()
        if (!song.isLocal) {
            changeAlbumId.Render()
            changeArtistId.Render()
            deleteSongDialog.Render()
        }
        updateDialog.Render()
        exportCacheDialog.Render()

        exportCacheDialog.RenderProgress()

        buttons = updatedButtons

        SongMenuSurface(
            header = {
                MenuMediaHeaderDragHandle()

                SongItem(
                    song = song,
                    observeStoredMetadata = false,
                    animateMetadataChanges = true,
                    artistTextOverride = resolveTrackArtistName(
                        source?.mediaMetadata?.artist?.toString(),
                        song.artistsText,
                        artists,
                        stringResource(R.string.metadata_unknown_artist),
                        isLocal = song.isLocal,
                    ),
                    backgroundColor = Color.Transparent,
                    modifier = Modifier.padding(
                        top = 5.dp,
                        bottom = 10.dp
                    ),
                    trailingContent = {
                        TrackMenuHeaderActions(
                            context = context,
                            song = song,
                            isDislikeEnabled = { showDisliked.isEnabled },
                            onFavoriteClick = {
                                val item = source?.let { playerMenuMediaItem(it, song) } ?: song.asMediaItem
                                val action = if (showDisliked.isEnabled) FavoriteAction.Rotate else FavoriteAction.Toggle
                                YouTubeSync.launchFavoriteUpdate(context, listOf(item), action)
                            },
                            canShare = !song.isLocal && !requiresMatching,
                            modifier = Modifier.width(TabToolBar.TOOLBAR_ICON_SIZE),
                        )
                    }
                )

            },
        ) {
            val listenTogetherActions = rememberListenTogetherTrackMenuActions(song, menuState)
            if (menuStyle == MenuStyle.List)
                ListMenu(updatedButtons, listenTogetherActions)
            else
                GridMenu(updatedButtons, listenTogetherActions)
        }
    }

}

/** Locates the first playback action after local editing controls. */
internal const val LOCAL_SONG_PLAYBACK_START = 4

/** Number of playback buttons of a local song's menu (radio, play next, enqueue, favorite, add to playlist). */
internal const val LOCAL_PLAYBACK_COUNT = 5

internal fun List<Button>.localTrackNavigationActions(): List<MenuIcon> =
    filterIsInstance<MenuIcon>().filter { it is GoToAlbum || it is GoToArtist }

internal fun List<Button>.trackRadioAction(offlineMode: Boolean): Radio? =
    if (offlineMode) activeRadioAction() else firstNotNullOfOrNull { it as? Radio }

internal fun List<Button>.activeRadioAction(): Radio? =
    firstNotNullOfOrNull { (it as? Radio)?.takeIf { radio -> radio.active } }
