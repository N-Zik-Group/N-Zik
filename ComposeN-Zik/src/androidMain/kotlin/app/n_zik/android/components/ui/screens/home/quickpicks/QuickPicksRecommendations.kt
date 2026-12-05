package app.n_zik.android.components.ui.screens.home.quickpicks

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import kotlinx.coroutines.flow.flowOf

import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.SongItem
import app.n_zik.android.components.glass.GlassActionGroup
import app.n_zik.android.components.glass.GlassActionGroupItem
import app.n_zik.android.components.glass.GlassActionIconSize
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.LocalGlassActionCellSize
import app.n_zik.android.components.glass.NativeSectionIconAction
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.glass.usesGlassMaterial
import app.n_zik.android.components.menu.SelectionMenu
import app.n_zik.android.components.navigation.header.HeaderActionCanvasSize
import app.n_zik.android.components.navigation.header.HeaderActionCellSize
import app.n_zik.android.components.navigation.header.sectionHeaderPadding
import app.n_zik.android.components.rememberSongRowArtistCredits
import app.n_zik.android.components.rememberSongRowMetadata
import app.n_zik.android.components.settings.appearance.preview.LocalThemePreview
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.components.ui.InlineCircularLoader
import app.n_zik.android.core.database.LikeStateManager
import app.n_zik.android.core.database.PlaylistStateManager
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.DownloadedStateMedia
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.models.Song
import app.n_zik.android.typography
import app.n_zik.android.ui.components.LocalMenuState
import app.n_zik.android.ui.items.SongItemPlaceholder
import app.n_zik.android.ui.items.SongItemPlaceholders
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.secondary
import app.n_zik.android.utils.semiBold

@Composable
fun QuickPicksHeader(
    playEventType: PlayEventsType,
    onPlayEventTypeChange: (PlayEventsType) -> Unit,
    onDiceClick: () -> Unit,
    onPlayAllClick: () -> Unit,
    isLoading: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val menuState = LocalMenuState.current
    val glass = rememberGlassSettings()

    Column(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(sectionHeaderPadding(12.dp))
        ) {
            Text(
                text = stringResource(R.string.recommendations_for_you_title),
                style = TextStyle(
                    fontSize = typography().l.semiBold.fontSize,
                    fontWeight = typography().l.semiBold.fontWeight,
                    color = colorPalette().text,
                    textAlign = TextAlign.Start
                ),
                modifier = Modifier.weight(1f)
            )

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
                            GlassActionGroupItem(onClick = onDiceClick) {
                                Icon(painterResource(R.drawable.dice), stringResource(R.string.glass_effect_action_shuffle), tint = colorPalette().text, modifier = Modifier.size(GlassActionIconSize))
                            }
                            GlassActionGroupItem(onClick = onPlayAllClick) {
                                Icon(painterResource(R.drawable.play), stringResource(R.string.glass_effect_action_play_all), tint = colorPalette().text, modifier = Modifier.size(GlassActionIconSize))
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
                    NativeSectionIconAction(R.drawable.dice, stringResource(R.string.glass_effect_action_shuffle),
                        endSpacing = 12.dp, color = colorPalette().text,
                        settings = glass, canvasSize = HeaderActionCanvasSize, onClick = onDiceClick)
                    NativeSectionIconAction(R.drawable.play, stringResource(R.string.glass_effect_action_play_all),
                        endSpacing = 12.dp, color = colorPalette().text,
                        settings = glass, canvasSize = HeaderActionCanvasSize, onClick = onPlayAllClick)
                }
                NativeSectionIconAction(R.drawable.settings, stringResource(R.string.library_sort_order_title),
                        color = colorPalette().text,
                        settings = glass, canvasSize = HeaderActionCanvasSize, onClick = onSortClick)
            }
        }

        BasicText(
            text = playEventType.text,
            style = typography().xxs.secondary,
            modifier = Modifier
                .padding(horizontal = 12.dp)
                .padding(bottom = 8.dp)
        )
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

    val downloadsMapState by MyDownloadHelper.downloads.collectAsStateWithLifecycle(initialValue = MyDownloadHelper.downloads.value, context = NzikDispatchers.DATA)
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

    LaunchedEffect(scrollToStartTrigger) {
        if (scrollToStartTrigger > 0) {
            quickPicksLazyGridState.animateScrollToItem(0)
        }
    }

    CompositionLocalProvider(LocalDownloadStatesMap provides downloadStatesMap) {
        LazyHorizontalGrid(
            state = quickPicksLazyGridState,
            rows = GridCells.Fixed(rows),
            flingBehavior = ScrollableDefaults.flingBehavior(),
            contentPadding = endPaddingValues,
            modifier = Modifier.fillMaxWidth().height(Dimensions.itemsVerticalPadding * rows * 9)
        ) {
            items(
                count = slotCount,
                key = { index ->
                    if (index < initialSlots) "quick-picks-slot-$index"
                    else "quick-picks-song-${recommendations[index]?.id}"
                },
                contentType = { "quick-picks-slot" },
            ) { index ->
                AnimatedContent(
                    targetState = recommendations.getOrNull(index),
                    contentKey = { it != null },
                    modifier = Modifier.width(itemInHorizontalGridWidth).animateItem(),
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "Quick Picks loading slot",
                ) { song ->
                    if (song == null) {
                        SongItemPlaceholders(count = 1)
                    } else if (forcePlaceholder) {
                        SongItemPlaceholder(title = song.title, artist = song.artistsText)
                    } else key(song.id) {
                        SongItem(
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

internal fun quickPicksLoadingSlots(songCount: Int, loading: Boolean, initialSlots: Int): IntRange =
    if (loading) songCount until initialSlots else IntRange.EMPTY
