package app.n_zik.android.components.ui.screens.home.quickpicks.recommendations

import app.n_zik.android.core.recommendations.QUICK_PICKS_GRID_ROWS
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.R
import app.n_zik.android.components.glass.actions.GlassActionGroup
import app.n_zik.android.components.glass.actions.GlassActionGroupItem
import app.n_zik.android.components.glass.actions.GlassActionIconSize
import app.n_zik.android.components.glass.actions.LocalGlassActionCellSize
import app.n_zik.android.components.glass.actions.NativeSectionIconAction
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.menu.entries.SelectionMenu
import app.n_zik.android.components.menu.state.LocalMenuState
import app.n_zik.android.components.navigation.header.HeaderActionCanvasSize
import app.n_zik.android.components.navigation.header.HeaderActionCellSize
import app.n_zik.android.components.navigation.header.sectionHeaderPadding
import app.n_zik.android.components.settings.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.components.ui.icons.shuffleButtonIcon
import app.n_zik.android.components.ui.loading.InlineCircularLoader
import app.n_zik.android.components.ui.loading.ShimmerSlot
import app.n_zik.android.components.ui.screens.home.activity.quickPicksRowHeight
import app.n_zik.android.components.ui.screens.home.feed.sections.homeSectionSpacing
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.media.DownloadedStateMedia
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.ui.items.SongItem
import app.n_zik.android.ui.items.SongItemPlaceholder
import app.n_zik.android.ui.items.SongItemPlaceholders
import app.n_zik.android.ui.items.rememberSongRowArtistCredits
import app.n_zik.android.ui.items.rememberSongRowMetadata
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.utils.media.PlaybackSurface
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.media.fromSurface
import app.n_zik.android.utils.ui.secondary
import app.n_zik.android.utils.ui.semiBold

@Composable
fun QuickPicksHeader(
    playEventType: PlayEventsType,
    onPlayEventTypeChange: (PlayEventsType) -> Unit,
    onShuffleClick: () -> Unit,
    onPlayAllClick: () -> Unit,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val menuState = LocalMenuState.current
    val glass = rememberGlassSettings()

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth().padding(top = homeSectionSpacing).padding(sectionHeaderPadding(12.dp))
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(
                text = stringResource(R.string.recommendations_quick_picks_title),
                style = typography().l.semiBold.copy(color = colorPalette().text)
            )
            BasicText(
                text = playEventType.text,
                style = typography().xxs.secondary,
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        val onSortClick: () -> Unit = {
            menuState.display {
                SelectionMenu(
                    title = stringResource(R.string.library_sort_order_title),
                    choices = PlayEventsType.entries,
                    selectedChoice = playEventType,
                    label = { it.text },
                    icon = { it.iconId },
                ) { type ->
                    onPlayEventTypeChange(type)
                    menuState.hide()
                }
            }
        }
        if (glass.usesGlassMaterial(GlassArea.ActionButtons)) {
            CompositionLocalProvider(LocalGlassActionCellSize provides HeaderActionCellSize) {
                GlassActionGroup(glass, GlassArea.ActionButtons, separatorBefore = setOf(2)) {
                    if (isLoading) {
                        Box(Modifier.size(HeaderActionCanvasSize * 2, HeaderActionCanvasSize), contentAlignment = Alignment.Center) {
                            InlineCircularLoader(Modifier.size(GlassActionIconSize), color = colorPalette().textSecondary)
                        }
                    } else {
                        GlassActionGroupItem(onClick = onPlayAllClick) {
                            Icon(painterResource(R.drawable.play), stringResource(R.string.home_action_play_all), tint = colorPalette().text, modifier = Modifier.size(GlassActionIconSize))
                        }
                        GlassActionGroupItem(onClick = onShuffleClick) {
                            Icon(painterResource(shuffleButtonIcon()), stringResource(R.string.home_action_shuffle), tint = colorPalette().text, modifier = Modifier.size(GlassActionIconSize))
                        }
                    }
                    GlassActionGroupItem(onClick = onSortClick) {
                        Icon(painterResource(R.drawable.settings), stringResource(R.string.library_sort_order_title), tint = colorPalette().text, modifier = Modifier.size(GlassActionIconSize))
                    }
                }
            }
        } else {
            if (isLoading) {
                Box(Modifier.size(HeaderActionCanvasSize * 2, HeaderActionCanvasSize), contentAlignment = Alignment.Center) {
                    InlineCircularLoader(Modifier.size(24.dp), color = colorPalette().textSecondary)
                }
            } else {
                NativeSectionIconAction(R.drawable.play, stringResource(R.string.home_action_play_all),
                    endSpacing = 12.dp, color = colorPalette().text,
                    settings = glass, canvasSize = HeaderActionCanvasSize, onClick = onPlayAllClick)
                NativeSectionIconAction(shuffleButtonIcon(), stringResource(R.string.home_action_shuffle),
                    endSpacing = 12.dp, color = colorPalette().text,
                    settings = glass, canvasSize = HeaderActionCanvasSize, onClick = onShuffleClick)
            }
            NativeSectionIconAction(R.drawable.settings, stringResource(R.string.library_sort_order_title),
                    color = colorPalette().text,
                    settings = glass, canvasSize = HeaderActionCanvasSize, onClick = onSortClick)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@Composable
fun QuickPicksGrid(
    recommendations: List<Song?>,
    trendingList: List<Song>,
    playEventType: PlayEventsType,
    itemInHorizontalGridWidth: Dp,
    navController: NavController,
    endPaddingValues: PaddingValues,
    isLoading: Boolean,
    initialSlots: Int,
    onSongClick: (Song) -> Unit,
    scrollToStartTrigger: Int = 0,
    forcePlaceholder: Boolean = false,
) {
    val preview = LocalThemePreview.current
    val quickPicksLazyGridState = rememberLazyGridState()

    val songs = remember(recommendations) { recommendations.filterNotNull() }
    val slotCount = recommendations.size +
        quickPicksLoadingSlots(recommendations.size, isLoading || forcePlaceholder && songs.isEmpty(), initialSlots).count()
    val rows = if (slotCount > 0) QUICK_PICKS_GRID_ROWS else 1
    val songIds = remember(songs) { songs.map { it.id } }
    val storedRows by rememberSongRowMetadata(songIds)
    val linkedCredits by rememberSongRowArtistCredits(songIds)
    val likeStatesMap by remember(songIds) {
        if (preview != null) flowOf(emptyMap()) else LikeStateManager.getLikeStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)
    val playlistStatesMap by remember(songIds) {
        if (preview != null) flowOf(emptyMap()) else PlaylistStateManager.getPlaylistStates(songIds)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    val downloadsMapState by MyDownloadHelper.visibleDownloads.collectAsStateWithLifecycle(initialValue = MyDownloadHelper.visibleDownloads.value, context = NzikDispatchers.DATA)
    val downloadedIds by remember {
        derivedStateOf {
            downloadsMapState.values
                .filter { it.state == Download.STATE_COMPLETED }
                .mapTo(HashSet()) { it.request.id }
        }
    }
    val downloadStatesMap by remember(songs) {
        derivedStateOf {
            songs.associate { song ->
                song.id to when {
                    song.id in downloadedIds -> DownloadedStateMedia.DOWNLOADED
                    else -> DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
                }
            }
        }
    }

    val initialTrigger = remember { scrollToStartTrigger }
    LaunchedEffect(scrollToStartTrigger) {
        if (scrollToStartTrigger != initialTrigger) {
            quickPicksLazyGridState.animateScrollToItem(0)
        }
    }

    CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
        LazyHorizontalGrid(
            state = quickPicksLazyGridState,
            rows = GridCells.Fixed(rows),
            flingBehavior = ScrollableDefaults.flingBehavior(),
            contentPadding = endPaddingValues,
            modifier = Modifier.fillMaxWidth().height(quickPicksRowHeight * rows)
        ) {
            items(
                count = slotCount,
                key = { index ->
                    if (index < initialSlots) "quick-picks-slot-$index"
                    else "quick-picks-song-${recommendations[index]?.id}"
                },
                contentType = { "quick-picks-slot" },
            ) { index ->
                val song = recommendations.getOrNull(index)
                Box(Modifier.width(itemInHorizontalGridWidth).animateItem(fadeInSpec = null, fadeOutSpec = null)) {
                    ShimmerSlot(
                        loading = song == null || forcePlaceholder,
                        placeholder = {
                            if (!forcePlaceholder || song == null) SongItemPlaceholders(count = 1)
                            else SongItemPlaceholder(title = song.title, artist = song.artistsText)
                        },
                    ) {
                        if (song != null) key(song.id) {
                            SongItem(
                                sourceMediaItem = { song.asMediaItem.fromSurface(PlaybackSurface.QuickPicks) },
                                song = resolveSongDisplayMetadata(song, storedRows[song.id]),
                                observeStoredMetadata = false,
                                artistCredits = linkedCredits[song.id].orEmpty(),
                                isLiked = likeStatesMap[song.id],
                                inPlaylist = playlistStatesMap[song.id],
                                navController = navController,
                                onClick = { onSongClick(song) },
                                thumbnailOverlay = {
                                    if (playEventType != PlayEventsType.CasualPlayed &&
                                        trendingList.any { it.id == song.id }) {
                                        Image(
                                            painter = painterResource(R.drawable.star_brilliant),
                                            contentDescription = null,
                                            colorFilter = ColorFilter.tint(colorPalette().accent),
                                            modifier = Modifier
                                                .size(23.dp)
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun quickPicksLoadingSlots(songCount: Int, loading: Boolean, initialSlots: Int): IntRange =
    if (loading) songCount until initialSlots else IntRange.EMPTY
