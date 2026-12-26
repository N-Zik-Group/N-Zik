package app.n_zik.android.feature.player.video.menu

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import app.n_zik.android.app.navigation.tabs.playback.Radio
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.resolveTrackArtistName
import app.n_zik.android.core.media.splitArtistNames
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.sync.FavoriteAction
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.design.glass.material.indicators.GlassHorizontalSeparator
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.actions.collectionQueueActions
import app.n_zik.android.design.menu.actions.rememberListenOnMenuAction
import app.n_zik.android.design.menu.actions.rememberListenTogetherTrackMenuActions
import app.n_zik.android.design.menu.info.rememberClipCommentsAction
import app.n_zik.android.design.menu.sheet.MenuMediaHeader
import app.n_zik.android.design.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.design.menu.sheet.MenuSheetSurface
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.info.screen.VideoOrSongInfoScreen
import app.n_zik.android.feature.info.screen.informationPlaybackAction
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.library.songs.components.GoToArtist
import app.n_zik.android.feature.library.songs.components.rememberGoToAlbum
import app.n_zik.android.feature.library.songs.components.rememberTrackAlbumLink
import app.n_zik.android.feature.library.songs.dialog.library.ChangeAuthorDialog
import app.n_zik.android.feature.library.songs.dialog.library.ChangeCoverDialog
import app.n_zik.android.feature.library.songs.dialog.library.RenameSongDialog
import app.n_zik.android.feature.library.songs.menu.ObserveSongMenuSnapshot
import app.n_zik.android.feature.library.songs.menu.SongMenuSnapshot
import app.n_zik.android.feature.library.songs.menu.rememberTrackMenuArtists
import app.n_zik.android.feature.library.songs.menu.rememberTrackMenuBrowseIdDialogs
import app.n_zik.android.feature.library.songs.menu.rememberTrackMenuLastFmVisible
import app.n_zik.android.feature.library.songs.menu.unlinkedTrackMenuArtistNames
import app.n_zik.android.feature.player.menu.playerMenuMediaItem
import app.n_zik.android.feature.player.menu.TrackMenuHeaderActions
import app.n_zik.android.feature.player.menu.rememberItemWaveformRefreshAction
import app.n_zik.android.integration.lastfm.LastFmActions
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal

@UnstableApi
@ExperimentalFoundationApi
class VideoItemMenu private constructor(
    private val navController: NavController,
    private val source: MediaItem,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>
): Menu {

    private val snapshot = SongMenuSnapshot(source.asSong, getActiveProfile(appContext()))
    private val song: Song get() = snapshot.song

    companion object {
        @Composable
        operator fun invoke(navController: NavController, mediaItem: MediaItem): VideoItemMenu =
            VideoItemMenu(
                navController = navController,
                source = mediaItem,
                menuState = LocalMenuState.current,
                styleState = rememberPreference( menuStyleKey, MenuStyle.List )
            )
    }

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
    ) = VideoItemListMenu(
        buttons = buttons,
        listenTogetherActions = listenTogetherActions,
        showLastFmSection = { showLastFmSection },
        offlineMode = { offlineMode },
        refreshButton = { refreshBtn },
        comments = rememberClipCommentsAction(song, offlineMode, menuState),
    )

    @Composable
    override fun GridMenu() = GridMenu(buttons, rememberListenTogetherTrackMenuActions(song, menuState))

    @Composable
    private fun GridMenu(
        buttons: List<Button>,
        listenTogetherActions: List<MenuIcon>,
    ) = VideoItemGridMenu(
        buttons = buttons,
        listenTogetherActions = listenTogetherActions,
        showLastFmSection = { showLastFmSection },
        offlineMode = { offlineMode },
        refreshButton = { refreshBtn },
        comments = rememberClipCommentsAction(song, offlineMode, menuState),
    )

    @Composable
    override fun MenuComponent() {
        ObserveSongMenuSnapshot(snapshot, onProfileChanged = menuState::hide)
        val context = LocalContext.current
        offlineMode = OfflineMode.rememberEnabled().value
        val showDisliked by rememberPreference(excludeDislikedSongsKey, DislikeMode.Enabled)
        val binder = LocalPlayerServiceBinder.current

        refreshBtn = rememberItemWaveformRefreshAction(binder, song.id, menuState)

        val renameVideo = RenameSongDialog{ song }
        val changeAuthor = ChangeAuthorDialog{ song }
        val changeCover = ChangeCoverDialog{ song }
        fun mediaItemForPlayback() = playerMenuMediaItem(source, song)
        val startRadio = Radio.fromMediaItem { mediaItemForPlayback() }
        val (playNext, enqueue) = collectionQueueActions(
            appContext(), menuState, { binder?.captureMenuQueueEdit() }, listOf(song),
            queueAvailable = binder != null,
        ) { mediaItemForPlayback() }
        val addToPlaylist = PlaylistsMenu.init(
            navController = navController,
            songId = song.id,
            mediaItems = { _ -> listOf(mediaItemForPlayback()) },
            onFailure = { throwable, preview ->
                Timber.tag("VideoItemMenu").e(throwable, "Failed to add songs to playlist ${preview.playlist.name}")
            },
            finalAction = {}
        )

        val albumLink by rememberTrackAlbumLink(song)
        val goToAlbum = rememberGoToAlbum(navController, song, menuState, albumLink)

        val infoButton = remember {
            object : MenuIcon, Descriptive, Clickable {
                override val iconId: Int = R.drawable.information
                override val messageId: Int = R.string.common_information_title
                @get:Composable
                override val menuIconTitle: String get() = stringResource(messageId)

                override fun onShortClick() {
                    menuState.display {
                        VideoOrSongInfoScreen(
                            videoId = song.id,
                            songTitle = song.title,
                            songArtist = song.artistsText ?: "",
                            songThumbnailUrl = song.thumbnailUrl ?: "",
                            albumId = albumLink?.album?.id.orEmpty(),
                            albumTitle = albumLink?.album?.title.orEmpty(),
                            navController = navController,
                            source = source,
                            onNavigateUp = { menuState.pop() },
                            onClose = { menuState.hide() },
                            onPlay = informationPlaybackAction { mediaItemForPlayback() }
                        )
                    }
                }
                override fun onLongClick() {}
            }
        }

        val listenOnButton = if (offlineMode) null else rememberListenOnMenuAction(song.id, menuState)
        val artistsData by remember(song.id) {
            Database.artistTable.findBySongId(song.id)
        }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)

        val artists = rememberTrackMenuArtists(source, song, artistsData)
        val goToArtistFallback = remember(song) {
            GoToArtist( navController, song, menuState )
        }

        val (changeAlbumId, changeArtistId) = rememberTrackMenuBrowseIdDialogs(
            song = song,
            menuState = menuState,
            initialAlbumQuery = null,
            album = { albumLink?.album },
            artists = { artistsData },
        )
        showLastFmSection = rememberTrackMenuLastFmVisible(offlineMode, song.isLocal)

        val updatedButtons = buildList<Button> {
            add( infoButton )
            add( renameVideo )
            add( changeAuthor )
            add( changeCover )
            add( startRadio )
            add( playNext )
            add( enqueue )
            add( addToPlaylist )
            add( changeAlbumId )
            add( changeArtistId )
            add(goToAlbum)

            if (artists.isEmpty()) {
                val artistNames = song.artistsText
                    .splitArtistNames()

                if (artistNames.size <= 1) {
                    goToArtistFallback.takeIf { it.isEnabled }?.let(::add)
                } else {
                    unlinkedTrackMenuArtistNames(artistNames).forEach { artistName ->
                        add(GoToArtist(navController, song, menuState, artistName = artistName))
                    }
                }
            } else {
                artists.forEach { artist ->
                    add(GoToArtist(navController, song, menuState, artistName = artist.name, artistId = artist.id))
                }
            }

            listenOnButton?.let(::add)

            if (showLastFmSection) {
                add( object : MenuIcon, Descriptive, Clickable {
                    override val iconId: Int = R.drawable.heart
                    override val messageId: Int = R.string.lastfm_love
                    @get:Composable
                    override val menuIconTitle: String get() = stringResource(R.string.lastfm_love)

                    override fun onShortClick() {
                        menuState.hide()
                        LastFmActions.setLoveStatus(song.cleanArtistsText(), song.cleanTitle(), love = true)
                    }
                    override fun onLongClick() {}
                })
                add( object : MenuIcon, Descriptive, Clickable {
                    override val iconId: Int = R.drawable.heart_dislike
                    override val messageId: Int = R.string.lastfm_unlove
                    @get:Composable
                    override val menuIconTitle: String get() = stringResource(R.string.lastfm_unlove)

                    override fun onShortClick() {
                        menuState.hide()
                        LastFmActions.setLoveStatus(song.cleanArtistsText(), song.cleanTitle(), love = false)
                    }
                    override fun onLongClick() {}
                })
            }
        }

        renameVideo.Render()
        changeAuthor.Render()
        changeCover.Render()
        changeAlbumId.Render()
        changeArtistId.Render()

        buttons = updatedButtons

        MenuSheetSurface {
            MenuMediaHeader {
                MenuMediaHeaderDragHandle()

                SongItem(
                    song = song,
                    observeStoredMetadata = false,
                    animateMetadataChanges = true,
                    artistTextOverride = resolveTrackArtistName(
                        source.mediaMetadata.artist?.toString(),
                        song.artistsText,
                        artists,
                        stringResource(R.string.metadata_unknown_artist),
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
                                val action = if (showDisliked.isEnabled) FavoriteAction.Rotate else FavoriteAction.Toggle
                                YouTubeSync.launchFavoriteUpdate(context, listOf(song.asMediaItem), action)
                            },
                            canShare = true,
                            modifier = Modifier.width(TabToolBar.TOOLBAR_ICON_SIZE),
                        )
                    }
                )

                GlassHorizontalSeparator( Modifier.height(1.dp) )
            }

            val listenTogetherActions = rememberListenTogetherTrackMenuActions(song, menuState)
            if (menuStyle == MenuStyle.List)
                ListMenu(updatedButtons, listenTogetherActions)
            else
                GridMenu(updatedButtons, listenTogetherActions)
        }
    }

}
