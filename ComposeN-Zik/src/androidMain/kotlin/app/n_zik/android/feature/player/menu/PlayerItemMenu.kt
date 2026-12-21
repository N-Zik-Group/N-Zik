package app.n_zik.android.feature.player.menu

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.audiofx.AudioEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumBrowseIdDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.feature.backup.exporting.dialog.ExportCacheDialog
import app.n_zik.android.feature.library.songs.dialog.library.ChangeAuthorDialog
import app.n_zik.android.feature.library.songs.dialog.library.ChangeCoverDialog
import app.n_zik.android.feature.library.songs.dialog.library.RenameSongDialog
import app.n_zik.android.feature.library.songs.dialog.metadata.EditMetadataDialog
import app.n_zik.android.feature.library.songs.dialog.update.UpdateSongDialog
import app.n_zik.android.design.dialog.tab.DeleteSongDialog
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.actions.rememberListenOnMenuAction
import app.n_zik.android.design.menu.actions.rememberListenTogetherTrackMenuActions
import app.n_zik.android.design.menu.info.rememberClipCommentsAction
import app.n_zik.android.design.menu.sheet.MenuSheetSurface
import app.n_zik.android.feature.library.songs.menu.ObserveSongMenuSnapshot
import app.n_zik.android.feature.library.songs.menu.SongMenuSnapshot
import app.n_zik.android.feature.library.songs.menu.rememberTrackMenuArtists
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.library.songs.components.GoToArtist
import app.n_zik.android.feature.library.songs.components.chooseTrackArtist
import app.n_zik.android.feature.library.songs.components.rememberGoToAlbum
import app.n_zik.android.feature.library.songs.components.rememberTrackAlbumLink
import app.n_zik.android.app.navigation.tabs.collection.LikeComponent
import app.n_zik.android.app.navigation.tabs.collection.showAddToFavoritesShortcut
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
import app.n_zik.android.integration.lastfm.LastFmActions
import app.n_zik.android.integration.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.integration.lastfm.lastfmSessionKey
import app.n_zik.android.feature.listentogether.session.guest.ListenTogetherGuestGuardPlayer
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.feature.info.screen.VideoOrSongInfoScreen
import app.n_zik.android.feature.info.screen.informationPlaybackAction
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.downloads.utils.getDownloadStateMedia
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.rememberEncryptedPreference
import app.n_zik.android.data.settings.rememberPreference

@UnstableApi
@ExperimentalFoundationApi
class PlayerItemMenu private constructor(
    private val navController: NavController,
    private val binder: PlayerServiceModern.Binder,
    private val mediaItem: MediaItem,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>,
    private val onDismiss: () -> Unit,
    private val onClosePlayer: () -> Unit,
    private val onShowSleepTimer: () -> Unit,
    statsMenuControl: State<PlayerStatsMenuControl?>?,
): Menu {

    private val snapshot = SongMenuSnapshot(mediaItem.asSong.copy(id = playerMenuSongId(mediaItem)), getActiveProfile(appContext()))
    private val song: Song get() = snapshot.song
    private val currentMediaItem: MediaItem get() = playerMenuMediaItem(mediaItem, song)
    private val statsButton = statsMenuControl?.let { PlayerStatsMenuIcon(menuState, it) }

    companion object {
        fun create(
            navController: NavController,
            binder: PlayerServiceModern.Binder,
            mediaItem: MediaItem,
            menuState: MenuState,
            styleState: MutableState<MenuStyle>,
            onDismiss: () -> Unit,
            onClosePlayer: () -> Unit,
            onShowSleepTimer: () -> Unit,
            statsMenuControl: State<PlayerStatsMenuControl?>?,
        ): PlayerItemMenu =
            PlayerItemMenu(
                navController = navController,
                binder = binder,
                mediaItem = mediaItem,
                menuState = menuState,
                styleState = styleState,
                onDismiss = onDismiss,
                onClosePlayer = onClosePlayer,
                onShowSleepTimer = onShowSleepTimer,
                statsMenuControl = statsMenuControl,
            )
    }

    private var buttons: List<Button> = emptyList()
    lateinit var lastFmLoveButton: MenuIcon
    lateinit var lastFmUnloveButton: MenuIcon
    private var showLastFmSection = false
    private var offlineMode = false
    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() = ListMenu(buttons, rememberListenTogetherTrackMenuActions(song, menuState))

    @Composable
    private fun ListMenu(
        buttons: List<Button>,
        listenTogetherActions: List<MenuIcon>,
    ) = PlayerItemListMenu(
        buttons, listenTogetherActions, { song.isLocal }, { showLastFmSection }, { offlineMode },
        { statsButton }, { lastFmLoveButton }, { lastFmUnloveButton },
        comments = rememberClipCommentsAction(song, offlineMode, menuState),
    )

    @Composable
    override fun GridMenu() = GridMenu(buttons, rememberListenTogetherTrackMenuActions(song, menuState))

    @Composable
    private fun GridMenu(
        buttons: List<Button>,
        listenTogetherActions: List<MenuIcon>,
    ) = PlayerItemGridMenu(
        buttons = buttons,
        listenTogetherActions = listenTogetherActions,
        statsButton = statsButton,
        isLocal = { song.isLocal },
        showLastFmSection = { showLastFmSection },
        offlineMode = { offlineMode },
        lastFmLoveButton = { lastFmLoveButton },
        lastFmUnloveButton = { lastFmUnloveButton },
        comments = rememberClipCommentsAction(song, offlineMode, menuState),
    )

    @Composable
    override fun MenuComponent() {
        ObserveSongMenuSnapshot(snapshot, onProfileChanged = menuState::hide)
        val mContext = LocalContext.current
        offlineMode = OfflineMode.rememberEnabled().value
        // Keep the enum listener so preference changes still synchronize its default.
        rememberPreference(playerTimelineTypeKey, PlayerTimelineType.Wavy)
        val showDisliked by rememberPreference(excludeDislikedSongsKey, DislikeMode.Enabled)

        // Reactively collect Album and Artists (like the old menu)
        val playbackAlbumId = mediaItem.mediaMetadata.extras?.getString("albumId")?.takeIf(String::isNotBlank)
        val playbackAlbumTitle = mediaItem.mediaMetadata.albumTitle?.toString()?.takeIf(String::isNotBlank)
        val albumLink by rememberTrackAlbumLink(song, playbackAlbumId, playbackAlbumTitle)
        
        val artistsData by remember(mediaItem.mediaId) {
            Database.artistTable.findBySongId(snapshot.songId)
        }.collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)

        val menuArtists = rememberTrackMenuArtists(mediaItem, song, artistsData)

        // Pre-create GoTo objects to avoid race condition on channelId lookup
        val goToArtistObj = remember(song, onClosePlayer) { GoToArtist(navController, song, menuState, onNavigate = onClosePlayer) }
        val goToAlbumObj = rememberGoToAlbum(
            navController, song, menuState, albumLink, playbackAlbumId, playbackAlbumTitle, onClosePlayer,
        )

        //<editor-fold defaultstate="collapsed" desc="Buttons">
        val renameSong = RenameSongDialog { song }
        val changeAuthor = ChangeAuthorDialog { song }
        val changeCover = ChangeCoverDialog { song }
        val editMetadata = EditMetadataDialog { song }
        val updateDialog = UpdateSongDialog( song )
        val startRadio = Radio.fromMediaItem { currentMediaItem }
        val addToFavorite = LikeComponent.forMediaItem(
            isVisible = { showAddToFavoritesShortcut(song.likedAt, showDisliked.isEnabled) },
        ) { currentMediaItem }
        
        val activityResultLauncher =
            rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }

        val equalizerButton = remember {
            object : MenuIcon, Descriptive, Clickable {
                override val iconId: Int = R.drawable.equalizer
                override val messageId: Int = R.string.settings_audio_equalizer_label
                @get:Composable
                override val menuIconTitle: String get() = stringResource(messageId)

                override fun onShortClick() {
                    try {
                        activityResultLauncher.launch(
                            Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                putExtra(
                                    AudioEffect.EXTRA_AUDIO_SESSION,
                                    binder.player.audioSessionId
                                )
                                putExtra(
                                    AudioEffect.EXTRA_PACKAGE_NAME,
                                    mContext.packageName
                                )
                                putExtra(
                                    AudioEffect.EXTRA_CONTENT_TYPE,
                                    AudioEffect.CONTENT_TYPE_MUSIC
                                )
                            }
                        )
                        menuState.hide()
                    } catch (e: ActivityNotFoundException) {
                        Toaster.w(R.string.audio_equalizer_application_unavailable_message)
                    }
                }
                override fun onLongClick() {}
            }
        }

        val audioMediaId = snapshot.songId
        val downloadStateMedia = getDownloadStateMedia(binder, audioMediaId)
        val downloadStateMediaState = rememberUpdatedState(downloadStateMedia)
        val isDownloadInProgress by remember(audioMediaId) {
            MyDownloadHelper.getDownload(audioMediaId)
                .map {
                    it?.state == Download.STATE_QUEUED ||
                        it?.state == Download.STATE_DOWNLOADING ||
                        it?.state == Download.STATE_RESTARTING
                }
        }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
        val isDownloadInProgressState = rememberUpdatedState(isDownloadInProgress)

        val refreshAudioWavesButton = rememberPlayerWaveformRefreshAction(
            binder, audioMediaId, downloadStateMediaState, isDownloadInProgressState, menuState,
        )

        // Sleep Timer
        val sleepTimerButton = remember {
            object : MenuIcon, Descriptive, Clickable {
                override val iconId: Int = R.drawable.sleep
                override val messageId: Int = R.string.player_sleep_timer_title
                @get:Composable
                override val menuIconTitle: String get() = stringResource(messageId)

                override val isEnabled: Boolean get() = !listenTogetherGuestLock.value

                override fun onShortClick() {
                    if (!isEnabled) {
                        ListenTogetherGuestGuardPlayer.reportUiBlockedOp(appContext())
                        return
                    }
                    onShowSleepTimer()
                }
                override fun onLongClick() {}
            }
        }

        // Add to Playlist
        val addToPlaylist = PlaylistsMenu.init(
            navController = navController,
            songId = snapshot.songId,
            localDestinationsOnly = song.isLocal,
            onOpenPlaylist = onClosePlayer,
            mediaItems = { _ -> listOf(currentMediaItem) },
            onFailure = { throwable, preview ->
                Timber.tag("PlayerItemMenu").e(throwable, "Failed to add songs to playlist ${preview.playlist.name}")
            },
            finalAction = {
                menuState.hide()
            }
        )

        val listenOnButton = if (offlineMode || song.isLocal) null else {
            rememberListenOnMenuAction(mediaId = snapshot.songId, menuState = menuState) {
                binder.player.pause()
            }
        }

        // Information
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
                            albumTitle = albumLink?.album?.cleanTitle().orEmpty(),
                            navController = navController,
                            source = mediaItem,
                            onNavigateUp = { menuState.pop() },
                            onClose = { menuState.hide() },
                            onEntityNavigation = onClosePlayer,
                            onPlay = informationPlaybackAction { currentMediaItem }
                        )
                    }
                }
                override fun onLongClick() {}
            }
        }

        val deleteSongDialog = DeleteSongDialog { song }
        val exportCacheDialog = ExportCacheDialog(binder) { song }
        
        val metadataTrack = song.takeUnless { it.isLocal }
        val changeAlbumId = ChangeAlbumBrowseIdDialog(
            menuState = menuState,
            targetTrack = metadataTrack,
            initialQuery = playbackAlbumTitle,
        ) { albumLink?.album }
        val changeArtistId = ChangeArtistBrowseIdDialog(
            menuState = menuState,
            targetTrack = metadataTrack,
        ) {
            val knownArtists = menuArtists.filter { it.id.isNotBlank() }.map { Artist(it.id, it.name) }
            chooseTrackArtist(knownArtists, null)
        }

        val isLastfmScrobblingEnabled by rememberEncryptedPreference(isLastfmScrobblingEnabledKey, false)
        val lastfmSession by rememberEncryptedPreference(lastfmSessionKey, "")
        showLastFmSection = !offlineMode && !song.isLocal &&
            isLastfmScrobblingEnabled &&
            lastfmSession.isNotEmpty() &&
            BuildConfig.LASTFM_API_KEY.isNotEmpty() &&
            BuildConfig.LASTFM_API_SECRET.isNotEmpty()

        lastFmLoveButton = remember {
            object : MenuIcon, Descriptive, Clickable {
                override val iconId: Int = R.drawable.heart
                override val messageId: Int = R.string.lastfm_love
                @get:Composable
                override val menuIconTitle: String get() = stringResource(R.string.lastfm_love)

                override fun onShortClick() {
                    menuState.hide()
                    LastFmActions.setLoveStatus(song.cleanArtistsText(), song.cleanTitle(), love = true)
                }
                override fun onLongClick() {}
            }
        }
        lastFmUnloveButton = remember {
            object : MenuIcon, Descriptive, Clickable {
                override val iconId: Int = R.drawable.heart_dislike
                override val messageId: Int = R.string.lastfm_unlove
                @get:Composable
                override val menuIconTitle: String get() = stringResource(R.string.lastfm_unlove)

                override fun onShortClick() {
                    menuState.hide()
                    LastFmActions.setLoveStatus(song.cleanArtistsText(), song.cleanTitle(), love = false)
                }
                override fun onLongClick() {}
            }
        }

        val updatedButtons = remember(song, albumLink, menuArtists, showLastFmSection, listenOnButton) {
            playerItemMenuButtons(
                song = song,
                mediaItem = mediaItem,
                menuArtists = menuArtists,
                navController = navController,
                menuState = menuState,
                onClosePlayer = onClosePlayer,
                showLastFmSection = showLastFmSection,
                infoButton = infoButton,
                refreshAudioWavesButton = refreshAudioWavesButton,
                editMetadata = editMetadata,
                equalizerButton = equalizerButton,
                sleepTimerButton = sleepTimerButton,
                addToFavorite = addToFavorite,
                addToPlaylist = addToPlaylist,
                startRadio = startRadio,
                goToAlbumObj = goToAlbumObj,
                goToArtistObj = goToArtistObj,
                exportCacheDialog = exportCacheDialog,
                renameSong = renameSong,
                changeAuthor = changeAuthor,
                changeCover = changeCover,
                updateDialog = updateDialog,
                changeAlbumId = changeAlbumId,
                changeArtistId = changeArtistId,
                listenOnButton = listenOnButton,
                deleteSongDialog = deleteSongDialog,
                lastFmLoveButton = lastFmLoveButton,
                lastFmUnloveButton = lastFmUnloveButton,
            )
        }
        //</editor-fold>

        //<editor-fold desc="Dialog renders">
        if (song.isLocal) {
            editMetadata.Render()
        } else {
            renameSong.Render()
            changeAuthor.Render()
            changeCover.Render()
            deleteSongDialog.Render()
            updateDialog.Render()
        }
        exportCacheDialog.Render()
        exportCacheDialog.RenderProgress()
        
        if (!song.isLocal) {
            changeAlbumId.Render()
            changeArtistId.Render()
        }
        

        //</editor-fold>
        

        buttons = updatedButtons

        MenuSheetSurface {
            PlayerItemMenuHeader(
                context = mContext,
                song = song,
                mediaItem = mediaItem,
                menuArtists = menuArtists,
                isDislikeEnabled = { showDisliked.isEnabled },
                onFavoriteClick = {
                    val action = if (showDisliked.isEnabled) FavoriteAction.Rotate else FavoriteAction.Toggle
                    YouTubeSync.launchFavoriteUpdate(mContext, listOf(currentMediaItem), action)
                },
            )

            val listenTogetherActions = rememberListenTogetherTrackMenuActions(song, menuState)
            if (menuStyle == MenuStyle.List)
                ListMenu(updatedButtons, listenTogetherActions)
            else
                GridMenu(updatedButtons, listenTogetherActions)
        }
    }

}






/** First playback button of a local song's player menu, behind editMetadata at `start - 1`. */
internal const val LOCAL_PLAYER_PLAYBACK_START = 3

/** Local song's player-menu playback buttons: equalizer, sleep timer, favorite and playlist. */
internal const val LOCAL_PLAYER_PLAYBACK_COUNT = 4

internal fun canRefreshPlayerWaveform(state: DownloadedStateMedia, downloadInProgress: Boolean): Boolean =
    state != DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED && !downloadInProgress
