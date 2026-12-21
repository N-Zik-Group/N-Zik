package app.n_zik.android.components.menu.video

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
import app.n_zik.android.components.dialog.album.ChangeAlbumBrowseIdDialog
import app.n_zik.android.components.dialog.artist.ChangeArtistBrowseIdDialog
import app.n_zik.android.components.dialog.song.library.ChangeAuthorDialog
import app.n_zik.android.components.dialog.song.library.ChangeCoverDialog
import app.n_zik.android.components.dialog.song.library.RenameSongDialog
import app.n_zik.android.components.glass.material.GlassHorizontalSeparator
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.actions.collectionQueueActions
import app.n_zik.android.components.menu.actions.openExternalMenuLink
import app.n_zik.android.components.menu.actions.rememberListenOnMenuAction
import app.n_zik.android.components.menu.actions.rememberListenTogetherTrackMenuActions
import app.n_zik.android.components.menu.entries.menuLikeActionDescription
import app.n_zik.android.components.menu.info.rememberClipCommentsAction
import app.n_zik.android.components.menu.player.playerMenuMediaItem
import app.n_zik.android.components.menu.sheet.MenuMediaHeader
import app.n_zik.android.components.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.components.menu.sheet.MenuSheetSurface
import app.n_zik.android.components.menu.song.ObserveSongMenuSnapshot
import app.n_zik.android.components.menu.song.SongMenuSnapshot
import app.n_zik.android.components.menu.song.rememberTrackMenuArtists
import app.n_zik.android.components.menu.song.unlinkedTrackMenuArtistNames
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.navigation.header.TabToolBar
import app.n_zik.android.components.song.GoToArtist
import app.n_zik.android.components.song.chooseTrackArtist
import app.n_zik.android.components.song.rememberGoToAlbum
import app.n_zik.android.components.song.rememberTrackAlbumLink
import app.n_zik.android.components.tab.playback.Radio
import app.n_zik.android.components.tab.toolbar.Button
import app.n_zik.android.components.tab.toolbar.Clickable
import app.n_zik.android.components.tab.toolbar.Descriptive
import app.n_zik.android.components.tab.toolbar.Menu
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.core.sync.FavoriteAction
import app.n_zik.android.core.sync.YouTubeSync
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.preferences.DislikeMode
import app.n_zik.android.enums.media.DownloadedStateMedia
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.enums.player.PlayerTimelineType
import app.n_zik.android.extensions.audiobar.utils.WaveformExtractor
import app.n_zik.android.extensions.audiobar.utils.WaveformResult
import app.n_zik.android.extensions.audiobar.utils.waveformDurationHint
import app.n_zik.android.extensions.lastfm.LastFmActions
import app.n_zik.android.extensions.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.extensions.lastfm.lastfmSessionKey
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.components.ui.buttons.IconButton
import app.n_zik.android.components.menu.playlist.picker.PlaylistsMenu
import app.n_zik.android.ui.items.SongItem
import app.n_zik.android.ui.screens.info.VideoOrSongInfoScreen
import app.n_zik.android.ui.screens.info.informationPlaybackAction
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.media.asSong
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.settings.excludeDislikedSongsKey
import app.n_zik.android.core.profiles.getActiveProfile
import app.n_zik.android.download.utils.getDownloadStateMedia
import app.n_zik.android.core.settings.menuStyleKey
import app.n_zik.android.core.settings.playerTimelineTypeKey
import app.n_zik.android.core.settings.rememberEncryptedPreference
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.utils.media.resolveTrackArtistName
import app.n_zik.android.utils.media.splitArtistNames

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
