// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.library.albums.screen.details

import java.util.Locale
import android.net.Uri
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.flow.distinctUntilChanged
import timber.log.Timber
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumAuthorsDialog
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumCoverDialog
import app.n_zik.android.feature.library.albums.dialog.ChangeAlbumTitleDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.presence.RenderAboveMenu
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.design.dialog.common.downloads.DeleteAllDownloadedSongsDialog
import app.n_zik.android.design.dialog.common.downloads.DownloadAllSongsDialog
import app.n_zik.android.design.glass.actions.GlassFloatingActions
import app.n_zik.android.design.glass.actions.glassFloatingActionContent
import app.n_zik.android.design.glass.actions.rememberGlassFloatingActionBackdrop
import app.n_zik.android.feature.library.albums.menu.albumMenuPlaybackSongs
import app.n_zik.android.feature.library.playlists.menu.actions.rememberAlbumPlaylistActions
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.header.TabToolBar
import app.n_zik.android.feature.search.components.feedback.SearchEmptyFeedback
import app.n_zik.android.feature.search.components.bar.matchesCollectionSearch
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewDemo
import app.n_zik.android.feature.settings.components.ui.ToolbarAction as ToolbarControl
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Locator
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.app.navigation.tabs.playback.Radio
import app.n_zik.android.app.navigation.tabs.playback.SongShuffler
import app.n_zik.android.design.collection.CollectionArtworkHeader
import app.n_zik.android.design.collection.CollectionArtworkShareButton
import app.n_zik.android.design.collection.CollectionFavoritesKind
import app.n_zik.android.design.collection.DynamicOrientationLayout
import app.n_zik.android.design.collection.rememberCollectionFavoritesButton
import app.n_zik.android.design.collection.rememberCollectionSmartShuffle
import app.n_zik.android.design.collection.trackRows
import app.n_zik.android.design.icons.shuffleButtonIcon
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.feature.library.albums.screen.selection.AlbumSelectionActions
import app.n_zik.android.feature.library.albums.screen.selection.albumPlaybackSelection
import app.n_zik.android.feature.library.albums.screen.tracks.AlbumTrackSummary
import app.n_zik.android.feature.library.albums.screen.tracks.albumIncompleteStatus
import app.n_zik.android.feature.library.albums.screen.tracks.albumTrackRows
import app.n_zik.android.design.state.persist.PersistMapCleanup
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.state.LikeStateManager
import app.n_zik.android.data.database.state.PlaylistStateManager
import app.n_zik.android.core.network.client.NetworkClientFactory
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.feature.library.options.AlbumSwipeAction
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.models.Album
import app.n_zik.android.models.Song
import app.n_zik.android.design.menu.actions.Enqueue
import app.n_zik.android.app.navigation.floating.MultiFloatingActionsContainer
import app.n_zik.android.design.menu.actions.PlayNext
import app.n_zik.android.feature.library.playlists.menu.picker.PlaylistsMenu
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.px
import app.n_zik.android.data.settings.albumSwipeLeftActionKey
import app.n_zik.android.data.settings.albumSwipeRightActionKey
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.configuration.contentTranslationChoices
import app.n_zik.android.core.configuration.contentTranslationLanguage
import app.n_zik.android.core.configuration.contentTranslationTarget
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.otherLanguageAppAlbumKey
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.launchMobileCollectionPlayback
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.innertube.Innertube
import app.n_zik.android.feature.library.albums.screen.AlbumSongsPageStatus
import app.n_zik.android.feature.library.albums.screen.OnlineAlbumToolbar
import app.n_zik.android.feature.library.albums.screen.community.Translate
import app.n_zik.android.feature.library.albums.screen.community.albumInfoAndCommunityItem
import app.n_zik.android.feature.library.albums.screen.versions.AlbumAlternativeVersions

private const val ALBUM_SONGS_FIXED_HEADER_ITEMS = 5

/** Renders album contents as track pages arrive for the active profile. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalTextApi::class)
@ExperimentalAnimationApi
@ExperimentalFoundationApi
@UnstableApi
@Composable
fun AlbumDetails(
    navController: NavController,
    browseId: String,
    album: Album?,
    thumbnailPainter: Painter,
    alternatives: List<Innertube.AlbumItem>,
    description: String,
    loadedSongsCount: Int = 0,
    mbSyncing: Boolean = false,
    onMbSyncingChange: (Boolean) -> Unit = {},
    mbPausedSeconds: Long = 0,
    onMbPausedSecondsChange: (Long) -> Unit = {},
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    songsLoading: Boolean = false,
    songsLoadFailed: Boolean = false,
    onRetrySongs: () -> Unit = {},
    expectsTracks: Boolean = false,
    albumArtistId: String? = null,
) {
    PersistMapCleanup("album/$browseId/songs")

    val binder = LocalPlayerServiceBinder.current
    val currentBinder by rememberUpdatedState(binder)
    val lazyListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current

    val parentalControlEnabled by rememberPreference(parentalControlEnabledKey, false)
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    val preview = LocalThemePreview.current
    val rawItems by remember(browseId, preview) {
        if (preview != null) kotlinx.coroutines.flow.flowOf(ThemePreviewDemo.songsForAlbum(browseId))
        else Database.songAlbumMapTable
            .allSongsOf(browseId)
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle<List<Song>?>(initialValue = null, context = NzikDispatchers.DATA)

    val items = remember(rawItems, parentalControlEnabled) {
        albumMenuPlaybackSongs(rawItems, parentalControlEnabled).orEmpty()
    }
    val forceSongPlaceholders = forceLoadingShimmerPreview()
    val songsPublished = !rawItems.isNullOrEmpty()
    var hasPublishedSongs by remember(browseId, preview) { mutableStateOf(false) }
    LaunchedEffect(songsPublished) {
        if (songsPublished) hasPublishedSongs = true
    }
    // Room may publish the first tracks after the fetch completes.
    val initialSongsLoading = rawItems == null || songsLoading ||
        (!songsPublished && !hasPublishedSongs && (songsLoading || expectsTracks))

    val itemSelector = ItemSelector<Song>()
    val search = Search.detail()
    val query = search.filterQuery
    val visibleTracks = remember(items, query) {
        items.withIndex().filter { (_, song) -> query.isBlank() || song.matchesCollectionSearch(query) }
    }
    val visibleSongs = remember(visibleTracks) { visibleTracks.map { it.value } }
    val visibleAlternatives = remember(alternatives, query) {
        if (query.isBlank()) alternatives else alternatives.filter { it.matchesCollectionSearch(query) }
    }
    SearchEmptyFeedback(
        query = query,
        empty = visibleTracks.isEmpty() && visibleAlternatives.isEmpty(),
        loading = songsLoading || initialSongsLoading || forceSongPlaceholders,
    )

    val selection = AlbumSelectionActions(itemSelector, visibleSongs, browseId, album, coroutineScope) { currentBinder }
    val smartShuffle = rememberCollectionSmartShuffle(
        browseId,
        source = items,
        enabled = preview == null && !initialSongsLoading && !forceSongPlaceholders,
        actionEnabled = !itemSelector.isActive,
    )
    fun getMediaItems() = albumPlaybackSelection(selection.getSongs(), selection::albumMediaItem, { itemSelector.isActive }, smartShuffle::mix)

    val bookmark = AlbumBookmark(browseId)
    val albumSongIds = remember(items) { items.map(Song::id) }
    val likeStatesMap by remember(albumSongIds, preview) {
        if (preview != null) kotlinx.coroutines.flow.flowOf(emptyMap()) else LikeStateManager.getLikeStates(albumSongIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val favoriteMediaItems = itemSelector.actionTargets(visibleSongs, Song::id, Song::id).map(Song::asMediaItem)
    val favorites = rememberCollectionFavoritesButton(
        mediaItems = favoriteMediaItems,
        kind = CollectionFavoritesKind.Album,
        enabled = !songsLoading && !songsLoadFailed && !forceSongPlaceholders && preview == null,
        collectionKey = browseId,
        likeStates = likeStatesMap,
    )

    val deleteAllDownloadsDialog = DeleteAllDownloadedSongsDialog(selection::getSongs)
    val downloadALlDialog = DownloadAllSongsDialog.forCollection(selection::getSongs)
    val shuffle = SongShuffler.fromMediaItems(::getMediaItems)
    val radio = Radio.fromMediaItem { selection.getSongs().randomOrNull()?.let(selection::albumMediaItem) }
    val trackRows = remember(visibleTracks, smartShuffle.recommendations, query) { smartShuffle.trackRows(visibleTracks, query) }
    val showAlbumInformation = query.isBlank()
    val locator = Locator(
        lazyListState,
        listItemOffset = ALBUM_SONGS_FIXED_HEADER_ITEMS + if (showAlbumInformation) 1 else 0,
    ) {
        trackRows.mapNotNull { it.recommendation ?: it.original?.value?.value }
    }
    val playNext = PlayNext(dismissOnClick = false) { selection.queueSelection(playNext = true) }
    val enqueue = Enqueue(dismissOnClick = false) { selection.queueSelection(playNext = false) }
    val addToPlaylist = PlaylistsMenu.forSongs(
        navController = navController,
        songs = selection::getSongs,
        onFailure = { throwable, preview ->
            Timber.tag("AlbumDetails").e(throwable, "Failed to add songs to playlist ${preview.playlist.name}")
        },
        itemSelector = itemSelector,
    )
    val playlistActions = rememberAlbumPlaylistActions(
        sourceId = browseId,
        sourcePlaylistId = album?.shareUrl?.let { Uri.parse(it).getQueryParameter("list") },
        title = album?.title,
        author = album?.authorsText,
        menuState = menuState,
        importAvailable = preview == null && !itemSelector.isActive,
        loading = songsLoading || initialSongsLoading,
        loadedTracks = items.takeIf { !songsLoading && !initialSongsLoading && !songsLoadFailed },
        canAdd = selection.hasSelection(),
        openPicker = addToPlaylist::openPicker,
    )
    val changeTitle = ChangeAlbumTitleDialog { album }
    val changeAuthors = ChangeAlbumAuthorsDialog { album }
    val changeCover = ChangeAlbumCoverDialog.forAlbumDetails { album }
    var showTranslateLanguageDialog by remember { mutableStateOf(false) }
    val translate = Translate.init(onLongClick = { showTranslateLanguageDialog = true })
    val translator = Translator(NetworkClientFactory.getTranslatorClient())
    var otherLanguageApp by rememberPreference(otherLanguageAppAlbumKey, Languages.System)
    val appLangAlbum = Locale.getDefault()
    val activeTranslateLang = remember(otherLanguageApp, appLangAlbum) {
        if (otherLanguageApp != Languages.System) otherLanguageApp
        else contentTranslationLanguage(appLangAlbum)
    }
    val languageDestination = activeTranslateLang.contentTranslationTarget

    val thumbnailSizeDp = Dimensions.thumbnails.song
    val thumbnailAlbumSizeDp = Dimensions.thumbnails.album

    val thumbnailAlbumSizePx = thumbnailAlbumSizeDp.px

    val sectionTextModifier = Modifier
        .padding(horizontal = 16.dp)
        .padding(top = 24.dp, bottom = 8.dp)

    downloadALlDialog.RenderAboveMenu(menuState)
    deleteAllDownloadsDialog.RenderAboveMenu(menuState)
    changeTitle.RenderAboveMenu(menuState)
    changeAuthors.RenderAboveMenu(menuState)
    changeCover.RenderAboveMenu(menuState)

    DialogPresence(visible = showTranslateLanguageDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.common_translation_title),
            selectedValue = otherLanguageApp,
            onValueSelected = {
                otherLanguageApp = it
                translate.isActive = it.translatorLanguage != Language.ENGLISH
                showTranslateLanguageDialog = false
            },
            valueText = { it.text },
            values = contentTranslationChoices,
            onDismiss = { showTranslateLanguageDialog = false }
        )
    }

    val floatingBackdrop = rememberGlassFloatingActionBackdrop()

    val rowFade = rememberShimmerRows(initialSongsLoading, count = 0)
    DynamicOrientationLayout(
        thumbnailPainter,
        thumbnailContentPadding = rememberPageChromeContentPadding(),
        isLoading = initialSongsLoading,
    ) {
        Box(
            Modifier.fillMaxSize()
                .background(colorPalette().background0),
            contentAlignment = Alignment.Center
        ) {
            if (items.isEmpty() && !initialSongsLoading) {
                AlbumSongsPageStatus(loadedSongsCount, forceSongPlaceholders, songsLoadFailed, onRetrySongs)
            } else {
                val playlistStatesMap by remember(albumSongIds) {
                    if (preview != null) kotlinx.coroutines.flow.flowOf(emptyMap()) else PlaylistStateManager.getPlaylistStates(albumSongIds)
                }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

                val downloadsMapState by MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(initialValue = MyDownloadHelper.visibleDownloads.value, context = NzikDispatchers.DATA)
                val downloadedIds by remember {
                    derivedStateOf {
                        downloadsMapState.values
                            .filter { it.state == Download.STATE_COMPLETED }
                            .mapTo(HashSet()) { it.request.id }
                    }
                }
                val downloadStatesMap by remember {
                    derivedStateOf {
                        items.associate { song ->
                            song.id to if (song.id in downloadedIds) DownloadedStateMedia.DOWNLOADED else DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                        }
                    }
                }

                val (albumSwipeLeftAction, albumSwipeRightAction) = rememberAlbumSwipeActions(preview != null)

                CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
                    LazyColumn(
                        state = lazyListState,
                        userScrollEnabled = items.isNotEmpty(),
                        contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
                        modifier = Modifier.fillMaxSize()
                            .glassFloatingActionContent(floatingBackdrop)
                            .background(colorPalette().background0)
                    ) {
                        item("header") {
                            CollectionArtworkHeader(
                                album?.title ?: "...",
                                thumbnailPainter,
                                disableScrollingText,
                                subtitle = {
                                    AlbumTrackSummary(
                                        items = items,
                                        smartShuffle = smartShuffle,
                                        initialSongsLoading = initialSongsLoading,
                                        loadedSongsCount = loadedSongsCount,
                                        forceSongPlaceholders = forceSongPlaceholders,
                                        disableScrollingText = disableScrollingText,
                                    )
                                },
                                isLoading = initialSongsLoading,
                                fullWidthTitleShimmer = true,
                            ) {
                                CollectionArtworkShareButton(album?.shareUrl)
                            }
                        }

                        item("action_buttons") {
                            val actions = mapOf(
                                ToolbarControl.SEARCH to search,
                                ToolbarControl.DOWNLOAD to itemSelector.guard(downloadALlDialog, selection::hasSelection),
                                ToolbarControl.DELETE_DOWNLOADS to itemSelector.guard(deleteAllDownloadsDialog, selection::hasSelection),
                                ToolbarControl.SHUFFLE to itemSelector.guard(shuffle, selection::hasSelection),
                                ToolbarControl.RADIO to itemSelector.guard(radio) { radio.active || selection.hasSelection() },
                                ToolbarControl.LOCATE to locator,
                                ToolbarControl.SELECT to itemSelector.selectionButton { visibleSongs.isNotEmpty() },
                                ToolbarControl.CHANGE_TITLE to itemSelector.guard(changeTitle) { preview == null && album != null },
                                ToolbarControl.CHANGE_ARTISTS to itemSelector.guard(changeAuthors) { preview == null && album != null },
                                ToolbarControl.CHANGE_COVER to changeCover,
                                ToolbarControl.PLAY_NEXT to itemSelector.guard(playNext, selection::hasSelection),
                                ToolbarControl.ENQUEUE to itemSelector.guard(enqueue, selection::hasSelection),
                                ToolbarControl.ADD_TO_PLAYLIST to playlistActions,
                                ToolbarControl.FAVORITES to favorites,
                            )
                            OnlineAlbumToolbar(
                                modifier = Modifier.padding(top = 8.dp),
                                bookmark = {
                                    if (forceSongPlaceholders || (initialSongsLoading && album == null)) TabToolBar.Icon(
                                        icon = bookmark.icon,
                                        tint = colorPalette().textDisabled,
                                        enabled = false,
                                        contentDescription = bookmark.menuIconTitle,
                                        onClick = {},
                                    )
                                    else bookmark.ToolBarButton()
                                },
                                actions = actions + (ToolbarControl.SMART_SHUFFLE to smartShuffle.action),
                                enabled = !initialSongsLoading && !forceSongPlaceholders,
                                radioActive = radio.active,
                            )
                        }

                        item("search") {
                            Column { search.SearchBar(this, barPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) }
                        }

                        if (showAlbumInformation) {
                            albumInfoAndCommunityItem(
                                album = album,
                                browseId = browseId,
                                albumArtistId = albumArtistId,
                                description = description,
                                translate = translate,
                                translator = translator,
                                languageDestination = languageDestination,
                                mbPausedSeconds = mbPausedSeconds,
                                mbSyncing = mbSyncing,
                                initialSongsLoading = initialSongsLoading,
                                coroutineScope = coroutineScope,
                                onMbSyncingChange = onMbSyncingChange,
                                onMbPausedSecondsChange = onMbPausedSecondsChange,
                                navController = navController,
                            )
                        }

                        if (songsLoadFailed) albumIncompleteStatus(items.size, onRetrySongs)

                        albumTrackRows(
                            rowFade = rowFade,
                            showTitle = query.isBlank() || visibleTracks.isNotEmpty() || initialSongsLoading,
                            initialSongsLoading = initialSongsLoading,
                            forceSongPlaceholders = forceSongPlaceholders,
                            trackRows = trackRows,
                            sectionTextModifier = sectionTextModifier,
                            smartShuffle = smartShuffle,
                            itemSelector = itemSelector,
                            navController = navController,
                            browseId = browseId,
                            albumTitle = { album?.cleanTitle() },
                            thumbnailSizeDp = thumbnailSizeDp,
                            albumMediaItem = selection::albumMediaItem,
                            playbackTracks = { visibleSongs.map(selection::albumMediaItem) },
                            isLiked = { likeStatesMap[it] },
                            inPlaylist = { playlistStatesMap[it] },
                            bookmark = bookmark,
                            swipeLeftAction = albumSwipeLeftAction,
                            swipeRightAction = albumSwipeRightAction,
                            onPlayNext = { currentBinder?.player.playNextFromSwipe(it) },
                            onEnqueue = { currentBinder?.player.enqueueFromSwipe(it, appContext()) },
                            onPlay = { index ->
                                coroutineScope.launchMobileCollectionPlayback(
                                    appContext(), { currentBinder }, visibleSongs, index, selection::albumMediaItem,
                                ) { items, selected -> smartShuffle.mixPlayback(items, selected).first }
                            },
                        )

                        if (visibleAlternatives.isNotEmpty())
                            item("alternatives") {
                                AlbumAlternativeVersions(
                                    browseId = browseId,
                                    visibleAlternatives = visibleAlternatives,
                                    navController = navController,
                                    menuState = menuState,
                                    hapticFeedback = hapticFeedback,
                                    thumbnailAlbumSizePx = thumbnailAlbumSizePx,
                                    thumbnailAlbumSizeDp = thumbnailAlbumSizeDp,
                                    disableScrollingText = disableScrollingText,
                                    modifier = Modifier.animateItem(),
                                )
                            }
                    }
                }

                GlassFloatingActions(floatingBackdrop) {
                    val showFloatingIcon by rememberPreference(showFloatingIconKey, false)
                    if (showFloatingIcon && !initialSongsLoading)
                        MultiFloatingActionsContainer(
                            useAsActionsMenu = !selection.hasSelection(),
                            iconId = if (selection.hasSelection()) shuffleButtonIcon() else R.drawable.ellipsis_horizontal,
                            onClick = { if (selection.hasSelection()) shuffle.onShortClick() },
                            onClickSettings = onSettingsClick,
                            onClickSearch = onSearchClick
                        )
                }
            }
        }
    }
}

@Composable
internal fun rememberAlbumSwipeActions(preview: Boolean): Pair<AlbumSwipeAction, AlbumSwipeAction> {
    if (preview) return AlbumSwipeAction.NoAction to AlbumSwipeAction.NoAction
    val left by rememberPreference(albumSwipeLeftActionKey, AlbumSwipeAction.PlayNext)
    val right by rememberPreference(albumSwipeRightActionKey, AlbumSwipeAction.Bookmark)
    return left to right
}
