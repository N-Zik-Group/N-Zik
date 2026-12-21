package app.n_zik.android.feature.player.video.menu

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import timber.log.Timber
import app.n_zik.android.BuildConfig
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.feature.library.songs.dialog.library.ChangeAuthorDialog
import app.n_zik.android.feature.library.songs.dialog.library.ChangeCoverDialog
import app.n_zik.android.feature.library.songs.dialog.library.RenameSongDialog
import app.n_zik.android.design.glass.material.indicators.GlassHorizontalSeparator
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.actions.collectionQueueActions
import app.n_zik.android.design.menu.actions.openExternalMenuLink
import app.n_zik.android.design.menu.actions.rememberListenOnMenuAction
import app.n_zik.android.design.menu.actions.rememberListenTogetherTrackMenuActions
import app.n_zik.android.design.menu.entries.menuLikeActionDescription
import app.n_zik.android.design.menu.info.rememberClipCommentsAction
import app.n_zik.android.feature.player.menu.playerMenuMediaItem
import app.n_zik.android.design.menu.sheet.MenuMediaHeader
import app.n_zik.android.design.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.design.menu.sheet.MenuSheetSurface
import app.n_zik.android.feature.library.songs.menu.ObserveSongMenuSnapshot
import app.n_zik.android.feature.library.songs.menu.SongMenuSnapshot
import app.n_zik.android.feature.library.songs.menu.rememberTrackMenuArtists
import app.n_zik.android.feature.library.songs.menu.unlinkedTrackMenuArtistNames
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.header.TabToolBar
import app.n_zik.android.feature.library.songs.components.GoToArtist
import app.n_zik.android.feature.library.songs.components.chooseTrackArtist
import app.n_zik.android.feature.library.songs.components.rememberGoToAlbum
import app.n_zik.android.feature.library.songs.components.rememberTrackAlbumLink
import app.n_zik.android.app.navigation.tabs.playback.Radio
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.database.Database
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.sync.FavoriteAction
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.integration.audiobar.utils.WaveformExtractor
import app.n_zik.android.integration.audiobar.utils.WaveformResult
import app.n_zik.android.integration.audiobar.utils.waveformDurationHint
import app.n_zik.android.integration.lastfm.LastFmActions
import app.n_zik.android.integration.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.integration.lastfm.lastfmSessionKey
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.feature.info.screen.VideoOrSongInfoScreen
import app.n_zik.android.feature.info.screen.informationPlaybackAction
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.downloads.utils.getDownloadStateMedia
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.rememberEncryptedPreference
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.core.media.resolveTrackArtistName
import app.n_zik.android.core.media.splitArtistNames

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

        val playerTimelineType by rememberPreference(playerTimelineTypeKey, PlayerTimelineType.Wavy)
        val downloadStateMediaState = rememberUpdatedState(
            binder?.let { getDownloadStateMedia(it, song.id) } ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
        )
        val isDownloadInProgress by remember(song.id) {
            MyDownloadHelper.getDownload(song.id)
                .map {
                    it?.state == Download.STATE_QUEUED ||
                        it?.state == Download.STATE_DOWNLOADING ||
                        it?.state == Download.STATE_RESTARTING
                }
        }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
        val isDownloadInProgressState = rememberUpdatedState(isDownloadInProgress)

        refreshBtn = if (playerTimelineType == PlayerTimelineType.AudioWaves) {
            remember(binder, song.id) {
                object : MenuIcon, Descriptive, Clickable {
                    override val iconId: Int = R.drawable.playing_indicator
                    override val messageId: Int = R.string.audio_waveform_action_refresh
                    @get:Composable
                    override val menuIconTitle: String get() = stringResource(R.string.audio_waveform_action_refresh)

                    override val isEnabled: Boolean
                        get() = downloadStateMediaState.value != DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED &&
                            !isDownloadInProgressState.value

                    override fun onShortClick() {
                        if (downloadStateMediaState.value == DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED ||
                            isDownloadInProgressState.value
                        ) {
                            Toaster.w(R.string.audio_waveform_complete_file_required_message)
                        } else {
                            Toaster.i(R.string.audio_waveform_updating_message)
                            val caches = listOfNotNull(binder?.cache, binder?.downloadCache)
                            val durationHintMs = binder?.player?.waveformDurationHint(song.id) ?: 0L
                            WaveformExtractor.requestUpdateWaveform(appContext(), song.id, caches, durationHintMs) { result ->
                                when (result) {
                                    is WaveformResult.Success -> Toaster.s(R.string.audio_waveform_updated_message)
                                    is WaveformResult.NotReady -> Toaster.i(R.string.audio_waveform_waiting_for_download_message)
                                    is WaveformResult.NoCache, is WaveformResult.Failed -> Toaster.e(R.string.audio_waveform_update_failed_message)
                                }
                            }
                            menuState.hide()
                        }
                    }
                    override fun onLongClick() {}
                }
            }
        } else null

        //region Buttons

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
        // Reactively collect artists from DB for per-artist "More of" buttons
        val artistsData by remember(song.id) {
            Database.artistTable.findBySongId(song.id)
        }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)

        val artists = rememberTrackMenuArtists(source, song, artistsData)
        val goToArtistFallback = remember(song) {
            GoToArtist( navController, song, menuState )
        }

        val metadataTrack = song.takeUnless { it.isLocal }
        val changeAlbumId = ChangeAlbumBrowseIdDialog(
            menuState = menuState,
            targetTrack = metadataTrack,
            initialQuery = null,
        ) { albumLink?.album }
        val changeArtistId = ChangeArtistBrowseIdDialog(
            menuState = menuState,
            targetTrack = metadataTrack,
        ) { chooseTrackArtist(artistsData, null) }

        val isLastfmScrobblingEnabled by rememberEncryptedPreference(isLastfmScrobblingEnabledKey, false)
        val lastfmSession by rememberEncryptedPreference(lastfmSessionKey, "")
        showLastFmSection = !offlineMode && !song.isLocal &&
            isLastfmScrobblingEnabled &&
            lastfmSession.isNotEmpty() &&
            BuildConfig.LASTFM_API_KEY.isNotEmpty() &&
            BuildConfig.LASTFM_API_SECRET.isNotEmpty()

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
        //endregion

        //region Dialog renders
        renameVideo.Render()
        changeAuthor.Render()
        changeCover.Render()
        changeAlbumId.Render()
        changeArtistId.Render()
        //endregion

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
                    backgroundColor = androidx.compose.ui.graphics.Color.Transparent,
                    modifier = Modifier.padding(
                        top = 5.dp,
                        bottom = 10.dp
                    ),
                    trailingContent = {
                        val likeState by remember(song.id) {
                            Database.songTable
                                    .likeState( song.id )
                                    .distinctUntilChanged()
                        }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

                        Column(
                            Modifier.width( TabToolBar.TOOLBAR_ICON_SIZE )
                        ) {
                            IconButton(
                                contentDescription = menuLikeActionDescription(
                                    likeState,
                                    showDisliked.isEnabled,
                                    R.string.library_favorites_action_add,
                                    R.string.library_favorites_action_remove,
                                ),
                                icon = when(likeState) {
                                    false -> R.drawable.heart_dislike
                                    null -> R.drawable.heart_outline
                                    else -> R.drawable.heart
                                },
                                color = when(likeState) {
                                    false -> colorPalette().red
                                    null -> colorPalette().text
                                    else -> colorPalette().favoritesIcon
                                },
                                onClick = {
                                    val action = if (showDisliked.isEnabled) FavoriteAction.Rotate else FavoriteAction.Toggle
                                    YouTubeSync.launchFavoriteUpdate(context, listOf(song.asMediaItem), action)
                                },
                                modifier = Modifier.padding( all = 4.dp ).size( 20.dp )
                            )

                            IconButton(
                                icon = R.drawable.share_social,
                                    contentDescription = stringResource(R.string.player_mini_button_share),
                                color = colorPalette().text,
                                onClick = {
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra( Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${song.id}" )
                                    }

                                    openExternalMenuLink { context.startActivity(Intent.createChooser(intent, null)) }
                                },
                                modifier = Modifier.padding( all = 4.dp ).size( 20.dp )
                            )
                        }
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
