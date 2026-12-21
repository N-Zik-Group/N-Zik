package app.n_zik.android.components.menu.artist

import android.content.Intent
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.components.dialog.artist.ChangeArtistBrowseIdDialog
import app.n_zik.android.components.dialog.artist.ChangeArtistCoverDialog
import app.n_zik.android.components.dialog.artist.ChangeArtistTitleDialog
import app.n_zik.android.components.glass.material.GlassHorizontalSeparator
import app.n_zik.android.components.menu.GridMenu
import app.n_zik.android.components.menu.ListMenu
import app.n_zik.android.components.menu.actions.OpenEntityMenuAction
import app.n_zik.android.components.menu.actions.isCurrentMenu
import app.n_zik.android.components.menu.actions.openExternalMenuLink
import app.n_zik.android.components.menu.entries.MenuBookmarkBadge
import app.n_zik.android.components.menu.entries.MenuMetadataText
import app.n_zik.android.components.menu.entries.MenuSectionTitle
import app.n_zik.android.components.menu.entries.menuLikeActionDescription
import app.n_zik.android.components.menu.entries.menuMetadataValue
import app.n_zik.android.components.menu.sheet.MenuMediaHeader
import app.n_zik.android.components.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.components.menu.sheet.MenuSheetSurface
import app.n_zik.android.components.menu.state.EntityMenuSnapshot
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.menu.state.ObserveEntityMenuSnapshot
import app.n_zik.android.components.menu.state.menuAllowsTrack
import app.n_zik.android.components.menu.state.withMenuGuestLock
import app.n_zik.android.components.tab.playback.SongShuffler
import app.n_zik.android.components.tab.toolbar.Button
import app.n_zik.android.components.tab.toolbar.Clickable
import app.n_zik.android.components.tab.toolbar.Descriptive
import app.n_zik.android.components.tab.toolbar.Menu
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.metadata.MODIFIED_PREFIX
import app.n_zik.android.core.ondevice.DeviceLibraryResults
import app.n_zik.android.core.ondevice.isDeviceArtistId
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.core.runtime.appTextResources
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.enums.preferences.DislikeMode
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.enums.navigation.NavRoutes
import app.n_zik.android.listentogether.listenTogetherGuestLock
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.components.ui.buttons.IconButton
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.artistThumbnailShape
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.favoritesIcon
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.utils.ToastRelay
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.ui.conditional
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.core.settings.disableScrollingTextKey
import app.n_zik.android.core.settings.excludeDislikedArtistsKey
import app.n_zik.android.utils.player.excludeMediaItems
import app.n_zik.android.core.profiles.getActiveProfile
import app.n_zik.android.utils.player.launchForcePlayAtIndex
import app.n_zik.android.core.settings.menuStyleKey
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.utils.ui.secondary
import app.n_zik.android.utils.ui.semiBold

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
class LocalArtistItemMenu private constructor(
    navController: NavController,
    artist: Artist,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>
) : Menu {

    private val snapshot = EntityMenuSnapshot(artist, getActiveProfile(appContext()), Artist::id)
    private val artist: Artist get() = snapshot.value

    companion object {
        @Composable
        operator fun invoke(navController: NavController, artist: Artist): LocalArtistItemMenu =
            LocalArtistItemMenu(
                navController = navController,
                artist = artist,
                menuState = LocalMenuState.current,
                styleState = rememberPreference(menuStyleKey, MenuStyle.List)
            )
    }

    private val openArtist = OpenEntityMenuAction(
        navController, menuState, NavRoutes.artist, snapshot.id, R.drawable.people, R.string.artist_action_open,
    )
    lateinit var buttons: List<Button>
    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() = ListMenu(buttons)

    @Composable
    private fun ListMenu(buttons: List<Button>) = ListMenu.Menu(title = null, showDragHandle = false) {
        // Section: Playback
        MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        buttons.getOrNull(0)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(1)?.let { if (it is MenuIcon) it.ListMenuItem() }

        // Section: Management
        MenuSectionTitle(stringResource(R.string.library_management_section_title))
        buttons.getOrNull(2)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(3)?.let { if (it is MenuIcon) it.ListMenuItem() }
        buttons.getOrNull(4)?.let { if (it is MenuIcon) it.ListMenuItem() }

        MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        openArtist.ListMenuItem()
    }

    @Composable
    override fun GridMenu() = GridMenu(buttons)

    @Composable
    private fun GridMenu(buttons: List<Button>) = GridMenu.Menu(title = null, showDragHandle = false) {
        // Section: Playback
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_playback_section_title))
        }
        buttons.getOrNull(0)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.getOrNull(1)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

        // Section: Management
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.library_management_section_title))
        }
        buttons.getOrNull(2)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.getOrNull(3)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        buttons.getOrNull(4)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }

        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(R.string.common_navigation_section_title))
        }
        item { openArtist.GridMenuItem() }
    }

    @Composable
    private fun ArtistItemDisplay(
        title: String?,
        thumbnailUrl: String?,
        subscribersCount: String?,
        modifier: Modifier = Modifier
    ) {
        val context = LocalContext.current
        val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
        val showDisliked by rememberPreference(excludeDislikedArtistsKey, DislikeMode.Enabled)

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
                val likeState by remember(artist.id) {
                    Database.artistTable
                        .likeState(artist.id)
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

                // Artist's thumbnail
                Box(
                    Modifier.size(Dimensions.thumbnails.album / 2)
                ) {
                    Box(
                        modifier = Modifier
                            .size(Dimensions.thumbnails.album / 2)
                            .clip(artistThumbnailShape())
                    ) {
                        ImageCacheFactory.Thumbnail(
                            shape = artistThumbnailShape(),
                            thumbnailUrl = thumbnailUrl,
                            modifier = Modifier.size(Dimensions.thumbnails.album / 2)
                        )
                    }

                    likeState?.let { MenuBookmarkBadge(bookmarked = it) }
                }

                // Artist's information
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    MenuMetadataText(
                        text = menuMetadataValue(title) ?: stringResource(R.string.metadata_unknown_artist),
                        style = typography().xs.semiBold.copy(
                            color = colorPalette().text,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                    )

                    subscribersCount?.let {
                        if (it.isNotBlank()) {
                            MenuMetadataText(
                                text = it,
                                style = typography().xxs.semiBold.secondary.copy(
                                    color = colorPalette().textSecondary,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                            )
                        }
                    }
                }

                // Trailing content (Bookmark & Share)
                val isFollowing by remember(artist.id) {
                    Database.artistTable
                        .isFollowing(artist.id)
                        .distinctUntilChanged()
                }.collectAsStateWithLifecycle(false, context = NzikDispatchers.DATA)

                Column(
                    Modifier.width(48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    IconButton(
                        contentDescription = menuLikeActionDescription(
                            likeState, showDisliked.isEnabled, R.string.artist_action_follow, R.string.artist_action_unfollow,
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
                        onClick = artistMenuFavoriteClick(
                            artist = artist, profile = snapshot.profile, allowDislike = showDisliked.isEnabled,
                            insertIfMissing = false,
                        ),
                        modifier = Modifier
                            .padding(all = 4.dp)
                            .size(20.dp)
                    )

                    val shareUrl = localArtistShareUrl(artist.id)
                    if (shareUrl != null) {
                        IconButton(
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
            }

            GlassHorizontalSeparator(Modifier.height(1.dp))
        }
    }

    @Composable
    override fun MenuComponent() {
        if (!ObserveEntityMenuSnapshot(snapshot, { Database.artistTable.findById(it) }, menuState::hide)) return
        val changeTitle = ChangeArtistTitleDialog { artist }
        val changeCover = ChangeArtistCoverDialog { artist }
        val changeId = ChangeArtistBrowseIdDialog(menuState = menuState) { artist }

        val binder = LocalPlayerServiceBinder.current
        val mappedSongs = remember(artist.id) { Database.artistSongs(artist.id) }
            .collectAsStateWithLifecycle<List<Song>?>(null, context = NzikDispatchers.DATA).value

        val deviceGroup = isDeviceArtistId(artist.id)
        val profile = getActiveProfile(LocalContext.current)
        val snapshot by remember(profile) { DeviceLibraryResults.forProfile(profile) }
            .collectAsStateWithLifecycle(DeviceLibraryResults.current(profile))
        val eligible = snapshot?.artistSongIds?.get(artist.id).orEmpty()
        val songsLoading = mappedSongs == null || (deviceGroup && snapshot == null)
        val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
        val songs = mappedSongs.orEmpty().filter {
            it.isLocal == deviceGroup && (!deviceGroup || it.id in eligible) &&
                menuAllowsTrack(it.title, parentalControlEnabled)
        }

        val playbackAvailable = binder != null && (songsLoading || songs.isNotEmpty())
        val scope = rememberCoroutineScope()
        var playPending by remember { mutableStateOf(false) }
        val playAll = object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int = R.drawable.play
            override val isEnabled: Boolean get() = playbackAvailable && !playPending && !listenTogetherGuestLock.value
            override val messageId: Int = if (deviceGroup) {
                R.string.artist_action_play_local_songs
            } else {
                R.string.artist_action_play_library_songs
            }
            @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
            private val help = if (deviceGroup) R.string.artist_play_local_songs_help else R.string.artist_play_library_songs_help
            override val menuLongClick: () -> Unit get() = ::onLongClick
            @get:Composable override val menuLongClickLabel: String get() = stringResource(help)
            override fun onShortClick() {
                val activeBinder = binder ?: return
                if (!isEnabled) return
                if (songsLoading) {
                    ToastRelay.loadingWarning()
                    return
                }
                if (songs.isNotEmpty()) {
                    val menuKey = menuState.transitionKey
                    val player = activeBinder.player
                    playPending = true
                    scope.launch {
                        try {
                            val playable = withContext(NzikDispatchers.DATA) {
                                player.excludeMediaItems(songs.map { it.asMediaItem }, appContext())
                            }
                            val count = player.playArtistMenuSongs(playable) {
                                val allowed = menuState.isCurrentMenu(menuKey) && activeBinder.player === player &&
                                    !listenTogetherGuestLock.value
                                if (allowed) activeBinder.stopRadio()
                                allowed
                            }
                            if (menuState.isCurrentMenu(menuKey)) {
                                if (count > 0) {
                                    Toaster.s(appTextResources().getQuantityString(R.plurals.artist_play_songs_queued, count, count))
                                    menuState.hide()
                                } else Toaster.e(R.string.artist_play_songs_failed)
                            }
                        } finally {
                            playPending = false
                        }
                    }
                } else {
                    Toaster.e(R.string.player_no_song_found)
                }
            }
            override fun onLongClick() = Toaster.i(help)
        }

        val shuffleAction = SongShuffler { songs }
        val shuffle = shuffleAction.withMenuGuestLock(enabled = playbackAvailable) {
            if (songsLoading) ToastRelay.loadingWarning() else shuffleAction.onShortClick()
        }

        val updatedButtons = mutableListOf<Button>().apply {
            add(playAll)
            add(shuffle)
            add(changeTitle)
            add(changeCover)
            if (!isDeviceArtistId(artist.id)) add(changeId)
        }
        buttons = updatedButtons

        MenuSheetSurface {
            changeTitle.Render()
            changeCover.Render()
            changeId.Render()
            ArtistItemDisplay(
                title = artist.name,
                thumbnailUrl = artist.thumbnailUrl,
                subscribersCount = if (songsLoading) stringResource(R.string.common_loading_message)
                else pluralStringResource(R.plurals.library_song_count, songs.size, songs.size)
            )

            if (menuStyle == MenuStyle.List)
                ListMenu(updatedButtons)
            else
                GridMenu(updatedButtons)
        }
    }

}

internal fun localArtistShareUrl(artistId: String): String? {
    val sourceId = artistId.removePrefix(MODIFIED_PREFIX)
    if (sourceId.isBlank() || sourceId.startsWith("LOCAL_") || isDeviceArtistId(sourceId)) return null
    return "https://music.youtube.com/channel/$sourceId"
}

/** Returns the actual queue size once Media3 has applied the prepared, deduplicated songs. */
@UnstableApi
internal suspend fun Player.playArtistMenuSongs(items: List<MediaItem>, canApply: () -> Boolean): Int {
    val result = CompletableDeferred<Int>()
    val request = launchForcePlayAtIndex(items, 0, canApplyQueue = canApply, onQueueApplied = {
        result.complete(mediaItemCount)
    }) ?: return 0
    request.invokeOnCompletion { result.complete(0) }
    return try {
        result.await()
    } catch (cancelled: CancellationException) {
        request.cancel()
        throw cancelled
    }
}
