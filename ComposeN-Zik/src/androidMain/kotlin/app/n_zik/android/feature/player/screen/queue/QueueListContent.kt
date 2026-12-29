package app.n_zik.android.feature.player.screen.queue

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Indication
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyGridState

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.core.media.podcastBrowseId
import app.n_zik.android.data.downloads.isDownloadedSong
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.glass.queue.QueueGlassRowObjects
import app.n_zik.android.design.glass.queue.glassQueueObjectBackdrop
import app.n_zik.android.design.glass.queue.queueToolbarBottomInset
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.loading.LazyShimmer
import app.n_zik.android.design.loading.rememberShimmerRows
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.swipe.SwipeableQueueItem
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.feature.player.components.queue.PlayerQueueRow
import app.n_zik.android.feature.player.menu.playerMenuMediaItem
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.feature.search.components.feedback.SearchEmptySpace
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.utils.isSmartShuffleRecommendation
import androidx.compose.foundation.lazy.grid.LazyGridScope

@Stable
internal class QueueRowActions(
    val playNext: (Any) -> Unit,
    val download: (MediaItem) -> Unit,
    val remove: (Any, Song) -> Unit,
    val enqueue: (MediaItem) -> Unit,
    val play: (Any) -> Unit,
    val onMenuDestinationOpened: (() -> Unit)?,
)

@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun QueueListContent(
    lazyGridState: LazyGridState,
    reorderableLazyGridState: ReorderableLazyGridState,
    timelineWindows: List<Timeline.Window>,
    rowsOnDisplay: List<PlayerQueueRow>,
    search: Search,
    queueSearchPending: Boolean,
    forceShimmer: Boolean,
    placeholderCount: Int,
    currentMediaId: String?,
    itemSelector: ItemSelector<Any>,
    hasReorderSlot: Boolean,
    showReorderHandle: Boolean,
    guestLockAlpha: Float,
    itemBackground: Color,
    preview: ThemePreviewSession?,
    hapticFeedback: HapticFeedback,
    rippleIndication: Indication?,
    likeState: (String) -> Boolean?,
    isInPlaylist: (String) -> Boolean?,
    downloadState: (String) -> Int,
    downloadedStateMedia: (String) -> DownloadedStateMedia,
    queueSwipeLeftAction: () -> QueueSwipeAction,
    queueSwipeRightAction: () -> QueueSwipeAction,
    isLoadingRadio: () -> Boolean,
    navController: NavController,
    rowActions: QueueRowActions,
    preset: DisplayPreset = DisplayPreset.LIST_STANDARD,
) {
    val radioPending = isLoadingRadio()
    val pending = forceShimmer || placeholderCount > 0
    val rowFade = rememberShimmerRows(pending || radioPending, if (pending) 0 else rowsOnDisplay.size)
    val display = preset.layout
    LazyVerticalGrid(
        columns = preset.gridSize?.let { GridCells.Adaptive(it.dp) } ?: GridCells.Fixed(1),
        state = lazyGridState,
        contentPadding = WindowInsets(
            top = 8.dp,
            bottom = Dimensions.bottomSpacer + queueToolbarBottomInset(),
        ).asPaddingValues(),
        modifier = Modifier.fillMaxSize(),
    ) {
        queueSearchPlaceholder(forceShimmer, search, queueSearchPending, rowsOnDisplay)
        items(placeholderCount, key = { "queue-loading:${timelineWindows[it].uid}" }, contentType = { "loading" }) { index ->
            LazyShimmer(rowFade) {
                QueueGlassRowObjects(index, false) {
                    QueueSongShimmer(
                        display = display,
                        song = null,
                        background = itemBackground,
                        isCurrent = timelineWindows[index].mediaItem.mediaId == currentMediaId,
                        hasReorderSlot = hasReorderSlot,
                        showReorderHandle = showReorderHandle,
                        showSelection = itemSelector.isActive,
                        handleAlpha = guestLockAlpha,
                    )
                }
            }
        }
        itemsIndexed(
            items = rowsOnDisplay,
            key = { _, row -> row.window.uid.toString() }
        ) { displayIndex, row ->
            val window = row.window
            val song = row.song

            if (forceShimmer) {
                LazyShimmer(rowFade) {
                    QueueGlassRowObjects(displayIndex, false) {
                        QueueSongShimmer(
                            display = display,
                            song = row.displaySong,
                            background = itemBackground,
                            isCurrent = currentMediaId == song.id,
                            hasReorderSlot = hasReorderSlot,
                            showReorderHandle = showReorderHandle,
                            showSelection = itemSelector.isActive,
                            handleAlpha = guestLockAlpha,
                        )
                    }
                }
                return@itemsIndexed
            }

            val isLocal by remember(song) { derivedStateOf { song.isLocal } }
            // Preserve the row download observer when the normal queue is composed.
            if (!isLocal && preview == null) isDownloadedSong(song.id)

            val isLiked = likeState(song.id)
            val inPlaylist = isInPlaylist(song.id)

            ReorderableItem(
                reorderableLazyGridState,
                key = window.uid.toString()
            ) { isDraggingItem ->
                QueueGlassRowObjects(displayIndex, isDraggingItem) {
                    Box(
                        modifier = Modifier.fillMaxWidth()
                                           .animateItem(fadeInSpec = null)
                                           .then(rowFade.modifier(displayIndex))
                                           .then(if (preview != null && displayIndex == 0) {
                                               Modifier.onGloballyPositioned { preview.previewRowsPlaced.value = it.size.height > 0 }
                                           } else Modifier)
                    ) {
                        if (showReorderHandle) {
                            QueueReorderHandle(display, isDraggingItem, guestLockAlpha, rippleIndication) {
                                this.draggableHandle(
                                    onDragStarted = { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress) },
                                    onDragStopped = { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress) },
                                )
                            }
                        }

                        QueueSongRow(
                            row, display, itemBackground, isLiked, inPlaylist, itemSelector, hasReorderSlot,
                            downloadState, downloadedStateMedia, queueSwipeLeftAction, queueSwipeRightAction,
                            navController, rowActions,
                        )
                }
                }
            }
        }

        if (radioPending) {
            items(3, key = { "loading_song_$it" }) {
                LazyShimmer(rowFade) {
                    QueueSongShimmer(
                        display = display,
                        song = null,
                        background = itemBackground,
                        isCurrent = false,
                        hasReorderSlot = hasReorderSlot,
                        showReorderHandle = showReorderHandle,
                        showSelection = itemSelector.isActive,
                        handleAlpha = guestLockAlpha,
                    )
                }
            }
        }
    }
}

@Composable
private fun BoxScope.QueueReorderHandle(
    display: LibraryDisplay,
    isDraggingItem: Boolean,
    guestLockAlpha: Float,
    rippleIndication: Indication?,
    drag: @Composable Modifier.() -> Modifier,
) {
    Box(
        modifier = Modifier.padding(end = if (display.isGrid) 8.dp else 16.dp, top = if (display.isGrid) 8.dp else 0.dp)
            .size(24.dp)
            .zIndex(2f)
            .align(if (display.isGrid) Alignment.TopEnd else Alignment.CenterEnd)
            .drag()
            // Capture only this passive sibling, including its native guest opacity.
            .glassQueueObjectBackdrop(isDraggingItem to guestLockAlpha)
            .alpha(guestLockAlpha),
        contentAlignment = Alignment.Center
    ) {

        IconButton(
            icon = R.drawable.reorder,
            color = if (isDraggingItem) colorPalette().accent else colorPalette().textDisabled,
            indication = rippleIndication,
            onClick = {},
        )
    }
}

@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@UnstableApi
@Composable
private fun QueueSongRow(
    row: PlayerQueueRow,
    display: LibraryDisplay,
    itemBackground: Color,
    isLiked: Boolean?,
    inPlaylist: Boolean?,
    itemSelector: ItemSelector<Any>,
    hasReorderSlot: Boolean,
    downloadState: (String) -> Int,
    downloadedStateMedia: (String) -> DownloadedStateMedia,
    queueSwipeLeftAction: () -> QueueSwipeAction,
    queueSwipeRightAction: () -> QueueSwipeAction,
    navController: NavController,
    rowActions: QueueRowActions,
) {
    val window = row.window
    val song = row.song
    val mediaItem = playerMenuMediaItem(window.mediaItem, song)
    SwipeableQueueItem(
        mediaItem = mediaItem,
        restingBackgroundColor = itemBackground,
        skipLikeQuery = true,
        likeState = isLiked,
        downloadStateParam = downloadState(song.id),
        downloadedStateMediaParam = downloadedStateMedia(song.id),
        swipeLeftActionParam = queueSwipeLeftAction(),
        swipeRightActionParam = queueSwipeRightAction(),
        onPlayNext = { rowActions.playNext(window.uid) },
        onDownload = { rowActions.download(mediaItem) },
        onRemoveFromQueue = { rowActions.remove(window.uid, song) },
        onEnqueue = { rowActions.enqueue(mediaItem) },
    ) {
        SongItem(
            display = display,
            song = row.displaySong,
            observeStoredMetadata = false,
            navController = navController,
            isLiked = isLiked,
            observeLikeState = false,
            inPlaylist = inPlaylist,
            backgroundColor = itemBackground,
            playbackAlbumId = mediaItem.mediaMetadata.extras?.getString("albumId"),
            playbackAlbumTitle = mediaItem.mediaMetadata.albumTitle?.toString(),
            podcastBrowseId = window.mediaItem.podcastBrowseId,
            sourceMediaItem = { window.mediaItem },
            isRecommended = window.mediaItem.isSmartShuffleRecommendation,
            onMenuDestinationOpened = rowActions.onMenuDestinationOpened,
            trailingContent = {
                QueueSelectionCheckbox(window.uid, itemSelector)
                if (hasReorderSlot && !display.isGrid)
                    Box(Modifier.width(24.dp))
            },
            onClick = { rowActions.play(window.uid) },
        )
    }
}

private fun LazyGridScope.queueSearchPlaceholder(
    forceShimmer: Boolean,
    search: Search,
    queueSearchPending: Boolean,
    rowsOnDisplay: List<PlayerQueueRow>,
) {
    if (!forceShimmer && search.filterQuery.isNotBlank() && !queueSearchPending && rowsOnDisplay.isEmpty()) {
        item(key = "search_no_results", span = { GridItemSpan(maxLineSpan) }) {
            SearchEmptySpace(Modifier.fillMaxWidth())
        }
    }
}
