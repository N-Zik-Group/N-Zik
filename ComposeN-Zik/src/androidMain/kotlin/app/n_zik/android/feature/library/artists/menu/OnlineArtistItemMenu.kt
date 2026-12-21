package app.n_zik.android.feature.library.artists.menu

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.withContext
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistBrowseIdDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistCoverDialog
import app.n_zik.android.feature.library.artists.dialog.ChangeArtistTitleDialog
import app.n_zik.android.design.glass.material.indicators.GlassHorizontalSeparator
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.actions.OpenEntityMenuAction
import app.n_zik.android.design.menu.actions.openExternalMenuLink
import app.n_zik.android.design.menu.entries.MenuBookmarkBadge
import app.n_zik.android.design.menu.entries.MenuMetadataText
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.design.menu.entries.menuLikeActionDescription
import app.n_zik.android.design.menu.entries.menuMetadataValue
import app.n_zik.android.design.menu.sheet.MenuMediaHeader
import app.n_zik.android.design.menu.sheet.MenuMediaHeaderDragHandle
import app.n_zik.android.design.menu.sheet.MenuSheetSurface
import app.n_zik.android.design.menu.sheet.PendingLibraryItemMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.menu.state.ObserveMenuProfile
import app.n_zik.android.design.menu.state.menuAllowsTrack
import app.n_zik.android.design.menu.state.withMenuClick
import app.n_zik.android.app.navigation.graph.LibraryBrowseKind
import app.n_zik.android.app.navigation.graph.rememberLibraryBrowseDestination
import app.n_zik.android.app.navigation.tabs.playback.Radio
import app.n_zik.android.app.navigation.tabs.playback.shuffleMenuQueueApplied
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.Menu
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.icons.shuffleButtonIconRes
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.metadata.PropUtils
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.helpers.toast.ToastRelay
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.design.helpers.ui.conditional
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.core.media.withHistorySource
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.artist.ArtistPage

@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
class OnlineArtistItemMenu private constructor(
    private val navController: NavController,
    private val artist: Innertube.ArtistItem,
    override val menuState: MenuState,
    styleState: MutableState<MenuStyle>
) : Menu {

    private val ownerProfile = getActiveProfile(appContext())

    companion object {
        @Composable
        operator fun invoke(navController: NavController, artist: Innertube.ArtistItem): OnlineArtistItemMenu =
            OnlineArtistItemMenu(
                navController = navController,
                artist = artist,
                menuState = LocalMenuState.current,
                styleState = rememberPreference(menuStyleKey, MenuStyle.List)
            )
    }

    private lateinit var buttons: List<Button?>
    override var menuStyle: MenuStyle by styleState

    @Composable
    override fun ListMenu() = ListMenu(buttons)

    @Composable
    private fun ListMenu(buttons: List<Button?>) = ListMenu.Menu(title = null, showDragHandle = false) {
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
        buttons.getOrNull(5)?.let { if (it is MenuIcon) it.ListMenuItem() }
    }

    @Composable
    override fun GridMenu() = GridMenu(buttons)

    @Composable
    private fun GridMenu(buttons: List<Button?>) {
        GridMenu.Menu(title = null, showDragHandle = false) {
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
            buttons.getOrNull(5)?.let { item { if (it is MenuIcon) it.GridMenuItem() } }
        }
    }

    @Composable
    private fun ArtistItemDisplay(
        entity: Artist,
        subscribersCount: String?,
        loading: Boolean,
        modifier: Modifier = Modifier
    ) {
        val context = LocalContext.current
        val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
        val showDisliked by rememberPreference(excludeDislikedArtistsKey, DislikeMode.Enabled)
        val likeState = when {
            entity.dislikedAt != null -> false
            entity.bookmarkedAt != null -> true
            else -> null
        }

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
                            thumbnailUrl = entity.thumbnailUrl,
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
                        text = menuMetadataValue(entity.name)
                            ?: if (loading) "" else stringResource(R.string.metadata_unknown_artist),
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
                            artist = entity, profile = ownerProfile, allowDislike = showDisliked.isEnabled,
                            insertIfMissing = true,
                        ),
                        modifier = Modifier
                            .padding(all = 4.dp)
                            .size(20.dp)
                    )

                    onlineArtistMenuBrowseId(entity.id)?.let { onlineId ->
                        IconButton(
                            icon = R.drawable.share_social,
                            contentDescription = stringResource(R.string.player_mini_button_share),
                            color = colorPalette().text,
                            onClick = {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/channel/$onlineId")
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
        if (!ObserveMenuProfile(ownerProfile, menuState::hide)) return
        val browseId = rememberLibraryBrowseDestination(artist.key, LibraryBrowseKind.Artist)?.browseId
        if (browseId == null) {
            PendingLibraryItemMenu()
            return
        }
        key(browseId) { ResolvedArtistMenu(browseId) }
    }

    @Composable
    private fun ResolvedArtistMenu(browseId: String) {
        val dbArtist by remember(browseId) { Database.artistTable.findById(browseId) }
            .collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA)
        val binder = LocalPlayerServiceBinder.current
        val offlineMode by OfflineMode.rememberEnabled()
        val savedSongs by remember(browseId) { Database.artistSongs(browseId) }
            .collectAsStateWithLifecycle(emptyList(), context = NzikDispatchers.DATA)
        val onlineId = onlineArtistMenuBrowseId(browseId)
        var artistPage by remember { mutableStateOf<ArtistPage?>(null) }
        var isFetching by remember { mutableStateOf(onlineId != null && !offlineMode) }
        val useSavedSongs = onlineId == null || offlineMode ||
            (!isFetching && artistPage == null && savedSongs.isNotEmpty())
        val listedArtist = artist.takeIf { it.matchesOnlineArtistMenuId(onlineId) }

        LaunchedEffect(onlineId, offlineMode) {
            isFetching = onlineId != null && !offlineMode
            if (onlineId != null && !offlineMode) {
                artistPage = withContext(NzikDispatchers.DATA) {
                    YtMusic.getArtistPage(onlineId).getOrNull()
                }
                isFetching = false
            }
        }

        val entity = onlineArtistMenuEntity(browseId, dbArtist, artist, artistPage?.artist)
        val artistProvider = { dbArtist ?: entity.copy(timestamp = System.currentTimeMillis()) }
        val changeTitle = ChangeArtistTitleDialog(artistProvider)
        val changeCover = ChangeArtistCoverDialog(artistProvider)
        val changeId = ChangeArtistBrowseIdDialog(menuState = menuState, getArtist = artistProvider)
        val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)

        fun playableArtistItem(item: Innertube.Item) = when (item) {
            is Innertube.SongItem -> item.asSong
                .takeIf { menuAllowsTrack(it.title, parentalControlEnabled) }?.asMediaItem
            is Innertube.VideoItem -> item
                .takeUnless { parentalControlEnabled && it.explicit }
                ?.takeIf { menuAllowsTrack(it.title.orEmpty(), parentalControlEnabled) }
                ?.asMediaItem
            else -> null
        }?.withHistorySource("artist", entity.id, entity.cleanName(), entity.thumbnailUrl)

        val radioSeed = artistPage?.sections.orEmpty().asSequence()
            .flatMap { it.items.asSequence() }
            .firstNotNullOfOrNull(::playableArtistItem)
        val tracksAvailable = artistMenuTracksAvailable(
            savedSongs.takeIf { useSavedSongs }, artistPage?.let { radioSeed != null }, parentalControlEnabled,
        )
        val radioAction = Radio.fromMediaItem { radioSeed }
        val playRadio = radioAction.withMenuClick(enabledWhen = { radioAction.active || tracksAvailable }) {
            when {
                radioAction.active || radioSeed != null -> radioAction.onShortClick()
                isFetching -> ToastRelay.loadingWarning()
                artistPage == null && !useSavedSongs -> Toaster.e(R.string.common_load_failed)
                else -> Toaster.e(R.string.player_no_song_found)
            }
        }

        val shuffle = object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int get() = shuffleButtonIconRes(binder)
            override val isEnabled: Boolean
                get() = binder != null && !listenTogetherGuestLock.value &&
                    tracksAvailable
            override val color: androidx.compose.ui.graphics.Color
                @Composable
                get() = colorPalette().text
            override val messageId: Int = R.string.player_action_shuffle
            @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
            override fun onShortClick() {
                if (!Shuffler.canStart()) return
                if (!useSavedSongs && isFetching) {
                    ToastRelay.loadingWarning()
                } else if (!useSavedSongs && artistPage == null) {
                    Toaster.e(R.string.common_load_failed)
                } else {
                    val allMediaItems = if (useSavedSongs) {
                        savedSongs.filter { menuAllowsTrack(it.title, parentalControlEnabled) }.map {
                            it.asMediaItem.withHistorySource("artist", entity.id, entity.cleanName(), entity.thumbnailUrl)
                        }
                    } else {
                        artistPage?.sections.orEmpty().flatMap { section ->
                            section.items.mapNotNull(::playableArtistItem)
                        }
                    }
                    if (allMediaItems.isNotEmpty()) {
                        val activeBinder = binder ?: return
                        Shuffler.play(
                            activeBinder,
                            allMediaItems,
                            onQueueApplied = menuState.shuffleMenuQueueApplied(activeBinder::triggerShuffleOkFlash),
                        )
                    } else {
                        Toaster.e(R.string.player_no_song_found)
                    }
                }
            }
            override fun onLongClick() {}
        }

        val updatedButtons = listOf(
            playRadio.takeIf { !useSavedSongs || radioAction.active },
            shuffle,
            changeTitle,
            changeCover,
            changeId,
            OpenEntityMenuAction(navController, menuState, NavRoutes.artist, entity.id, R.drawable.people, R.string.artist_action_open),
        )
        buttons = updatedButtons

        changeTitle.Render()
        changeCover.Render()
        changeId.Render()

        MenuSheetSurface {
            ArtistItemDisplay(
                entity = entity,
                subscribersCount = artistPage?.artist?.subscribersCountText ?: listedArtist?.subscribersCountText,
                loading = isFetching && !offlineMode,
            )

            if (menuStyle == MenuStyle.List)
                ListMenu(updatedButtons)
            else
                GridMenu(updatedButtons)
        }
    }

}

/** A pending or failed online load keeps the action available to explain its state. */
internal fun artistMenuTracksAvailable(
    savedSongs: List<Song>?,
    onlineHasPlayableTrack: Boolean?,
    parentalControlEnabled: Boolean,
): Boolean = savedSongs?.any { menuAllowsTrack(it.title, parentalControlEnabled) } ?: (onlineHasPlayableTrack != false)

internal fun onlineArtistMenuBrowseId(id: String): String? =
    id.removePrefix(MODIFIED_PREFIX).takeUnless {
        it.isBlank() || it.startsWith("LOCAL_ARTIST_") || isDeviceArtistId(it)
    }

private fun Innertube.ArtistItem.matchesOnlineArtistMenuId(onlineId: String?): Boolean =
    onlineId != null && info?.endpoint?.browseId?.removePrefix(MODIFIED_PREFIX) == onlineId

internal fun onlineArtistMenuEntity(
    browseId: String,
    stored: Artist?,
    listed: Innertube.ArtistItem?,
    fetched: Innertube.ArtistItem?,
): Artist {
    val entity = stored?.takeIf { it.id == browseId } ?: Artist(id = browseId)
    val onlineId = onlineArtistMenuBrowseId(browseId)
    val exactListed = listed?.takeIf { it.matchesOnlineArtistMenuId(onlineId) }
    val exactFetched = fetched?.takeIf { it.matchesOnlineArtistMenuId(onlineId) }
    // A browse-ID edit copies the old row. Only explicitly edited fields can override the new page.
    val useStoredMetadata = exactListed != null || onlineId == null
    return entity.copy(
        name = PropUtils.retainIfModified(
            entity.name,
            entity.name.takeIf { useStoredMetadata && !it.isNullOrBlank() } ?: exactFetched?.title ?: exactListed?.title
        ),
        thumbnailUrl = PropUtils.retainIfModified(
            entity.thumbnailUrl,
            entity.thumbnailUrl.takeIf { useStoredMetadata && !it.isNullOrBlank() }
                ?: exactFetched?.thumbnail?.url ?: exactListed?.thumbnail?.url
        ),
    )
}
