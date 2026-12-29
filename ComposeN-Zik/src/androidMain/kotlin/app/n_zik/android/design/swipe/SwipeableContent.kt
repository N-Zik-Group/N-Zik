@file:kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.design.swipe

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.backgrounds.LocalSwipeMovingContent
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.sync.YouTubeSync
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.downloads.DOWNLOAD_INDICATOR_SIZE_SWIPE
import app.n_zik.android.data.downloads.DOWNLOAD_INDICATOR_STROKE_WIDTH
import app.n_zik.android.data.downloads.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.downloads.downloadedStateMedia
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.downloads.getDownloadState
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.queueSwipeLeftActionKey
import app.n_zik.android.data.settings.queueSwipeRightActionKey
import app.n_zik.android.data.settings.rememberPreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeableContent(
    swipeToLeftIcon: Int? = null,
    swipeToRightIcon: Int? = null,
    onSwipeToLeft: () -> Unit,
    onSwipeToRight: () -> Unit,
    modifier: Modifier = Modifier,
    backgroundColor: Color = colorPalette().background1,
    restingBackgroundColor: Color = backgroundColor,
    content: @Composable () -> Unit
) {
    val hapticFeedback = LocalHapticFeedback.current
    val actionGate = remember { SwipeActionGate() }
    val shape = uiRoundnessShape()
    val currentSwipeToLeft by rememberUpdatedState(onSwipeToLeft)
    val currentSwipeToRight by rememberUpdatedState(onSwipeToRight)
    val dismissState = rememberSwipeToDismissBoxState(
        positionalThreshold = ::swipeActionThreshold,
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd) actionGate.run {
                currentSwipeToRight()
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            else if (value == SwipeToDismissBoxValue.EndToStart) actionGate.run {
                currentSwipeToLeft()
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            }

            return@rememberSwipeToDismissBoxState false
        }
    )
    ObserveSwipeActionSettling(actionGate) {
        try { dismissState.requireOffset() } catch (_: IllegalStateException) { Float.NaN }
    }
    val moving by remember(dismissState) {
        derivedStateOf {
            val offset = runCatching { dismissState.requireOffset() }.getOrDefault(0f)
            offset.isFinite() && offset != 0f
        }
    }

    NzikSwipeActionBox(
        shape = shape,
        color = backgroundColor,
        restingColor = restingBackgroundColor,
        insetRow = true,
        active = actionGate.gestureActive,
        enableDismissFromStartToEnd = swipeToRightIcon != null,
        enableDismissFromEndToStart = swipeToLeftIcon != null,
        modifier = modifier
            .observeSwipeActionGesture(actionGate)
            .clip(shape),
        state = dismissState,
        icon = { direction ->
            val iconId = when {
                direction > 0 -> swipeToRightIcon
                direction < 0 -> swipeToLeftIcon
                else -> null
            }
            if (iconId == R.drawable.download_progress) {
                CircularWavyProgressIndicator(
                    color = colorPalette().accent,
                    trackColor = colorPalette().textDisabled,
                    modifier = Modifier.size(DOWNLOAD_INDICATOR_SIZE_SWIPE.dp),
                    stroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() }),
                    trackStroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() })
                )
            } else if (iconId != null) {
                Icon(
                    imageVector = ImageVector.vectorResource(iconId),
                    contentDescription = null,
                    tint = colorPalette().accent,
                )
            }
        }
    ) {
        CompositionLocalProvider(LocalSwipeMovingContent provides moving) { content() }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun SwipeableQueueItem(
    mediaItem: MediaItem,
    onPlayNext: (() -> Unit) = {},
    onDownload: (() -> Unit) = {},
    onRemoveFromQueue: (() -> Unit) = {},
    onEnqueue: (() -> Unit) = {},
    modifier: Modifier = Modifier,
    restingBackgroundColor: Color = colorPalette().background0,
    skipLikeQuery: Boolean = false,
    likeState: Boolean? = null,
    downloadStateParam: Int? = null,
    downloadedStateMediaParam: DownloadedStateMedia? = null,
    swipeLeftActionParam: QueueSwipeAction? = null,
    swipeRightActionParam: QueueSwipeAction? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val showDisliked = rememberPreference(excludeDislikedSongsKey, DislikeMode.Enabled).value.isEnabled

    val downloadState = downloadStateParam ?: getDownloadState(mediaItem.mediaId)
    val downloadedStateMedia = downloadedStateMediaParam ?: if (!mediaItem.isLocal) downloadedStateMedia(mediaItem.mediaId)
    else DownloadedStateMedia.DOWNLOADED

    val onDownloadButtonClick = {
        toggleSwipeDownload(context, mediaItem, downloadState, downloadedStateMedia, onDownload)
    }

    val songLikeState = if (skipLikeQuery || likeState != null) likeState else {
        remember(mediaItem.mediaId) {
            Database.songTable.likeState(mediaItem.mediaId).distinctUntilChanged()
        }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA).value
    }

    val onFavourite: () -> Unit = {
        coroutineScope.launch(NzikDispatchers.DATA) {
            YouTubeSync.rotateSongLikeState( context, mediaItem )
        }
    }

    val queueSwipeLeftAction = (swipeLeftActionParam
        ?: rememberPreference(queueSwipeLeftActionKey, QueueSwipeAction.RemoveFromQueue).value)
        .takeUnless { mediaItem.isLocal && it == QueueSwipeAction.Download } ?: QueueSwipeAction.NoAction
    val queueSwipeRightAction = (swipeRightActionParam
        ?: rememberPreference(queueSwipeRightActionKey, QueueSwipeAction.PlayNext).value)
        .takeUnless { mediaItem.isLocal && it == QueueSwipeAction.Download } ?: QueueSwipeAction.NoAction

    fun getActionCallback(actionName: QueueSwipeAction): () -> Unit {
        return when (actionName) {
            QueueSwipeAction.PlayNext -> onPlayNext
            QueueSwipeAction.Download -> onDownloadButtonClick
            QueueSwipeAction.Favourite -> onFavourite
            QueueSwipeAction.RemoveFromQueue -> onRemoveFromQueue
            QueueSwipeAction.Enqueue -> onEnqueue
            else -> NoSwipeAction
        }
    }
    val swipeLeftCallback = getActionCallback(queueSwipeLeftAction)
    val swipeRighCallback = getActionCallback(queueSwipeRightAction)

    SwipeableContent(
        swipeToLeftIcon = queueSwipeLeftAction.getStateIcon(
            songLikeState,
            downloadState,
            downloadedStateMedia,
            showDisliked
        ),
        swipeToRightIcon = queueSwipeRightAction.getStateIcon(
            songLikeState,
            downloadState,
            downloadedStateMedia,
            showDisliked
        ),
        onSwipeToLeft = swipeLeftCallback,
        onSwipeToRight = swipeRighCallback,
        modifier = modifier,
        restingBackgroundColor = restingBackgroundColor,
    ) {
        content()
    }

}

@OptIn(UnstableApi::class)
@Composable
fun SwipeablePlaylistItem(
    mediaItem: MediaItem,
    onPlayNext: (() -> Unit) = {},
    onDownload: (() -> Unit) = {},
    onEnqueue: (() -> Unit) = {},
    likeState: Boolean? = null,
    downloadStateParam: Int? = null,
    downloadedStateMediaParam: DownloadedStateMedia? = null,
    swipeLeftActionParam: PlaylistSwipeAction? = null,
    swipeRightActionParam: PlaylistSwipeAction? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val showDisliked = remember {
        context.preferences.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)
            ?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() }?.isEnabled ?: true
    }

    val downloadState = downloadStateParam ?: getDownloadState(mediaItem.mediaId)
    val downloadedStateMedia = downloadedStateMediaParam ?: if (!mediaItem.isLocal) downloadedStateMedia(mediaItem.mediaId)
    else DownloadedStateMedia.DOWNLOADED

    val songLikeState by if (likeState != null) {
        remember(likeState) { mutableStateOf(likeState) }
    } else {
        remember {
            Database.songTable
                .likeState( mediaItem.mediaId )
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
    }

    val onFavourite: () -> Unit = {
        coroutineScope.launch(NzikDispatchers.DATA) {
            YouTubeSync.rotateSongLikeState( context, mediaItem )
        }
    }

    val playlistSwipeLeftAction = (swipeLeftActionParam
        ?: rememberPreference(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite).value)
        .takeUnless { mediaItem.isLocal && it == PlaylistSwipeAction.Download } ?: PlaylistSwipeAction.NoAction
    val playlistSwipeRightAction = (swipeRightActionParam
        ?: rememberPreference(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext).value)
        .takeUnless { mediaItem.isLocal && it == PlaylistSwipeAction.Download } ?: PlaylistSwipeAction.NoAction

    val onDownloadToggle = {
        toggleSwipeDownload(context, mediaItem, downloadState, downloadedStateMedia, onDownload)
    }

    fun getActionCallback(actionName: PlaylistSwipeAction): () -> Unit {
        return when (actionName) {
            PlaylistSwipeAction.PlayNext -> onPlayNext
            PlaylistSwipeAction.Download -> onDownloadToggle
            PlaylistSwipeAction.Favourite -> onFavourite
            PlaylistSwipeAction.Enqueue -> onEnqueue
            else -> NoSwipeAction
        }
    }
    val swipeLeftCallback = getActionCallback(playlistSwipeLeftAction)
    val swipeRighCallback = getActionCallback(playlistSwipeRightAction)

    SwipeableContent(
        modifier = modifier,
        swipeToLeftIcon = playlistSwipeLeftAction.getStateIcon(
            songLikeState,
            downloadState,
            downloadedStateMedia,
            showDisliked
        ),
        swipeToRightIcon = playlistSwipeRightAction.getStateIcon(
            songLikeState,
            downloadState,
            downloadedStateMedia,
            showDisliked
        ),
        onSwipeToLeft = swipeLeftCallback,
        onSwipeToRight = swipeRighCallback,
        restingBackgroundColor = colorPalette().background0,
    ) {
        content()
    }

}

/** Routes start and removal through the same download admission and ordering as other controls. */
@OptIn(UnstableApi::class)
internal fun toggleSwipeDownload(
    context: Context,
    mediaItem: MediaItem,
    downloadState: Int,
    downloadedState: DownloadedStateMedia,
    start: () -> Unit,
) {
    if (mediaItem.isLocal) return
    val current = MyDownloadHelper.downloads.value[mediaItem.mediaId]?.state ?: DOWNLOAD_STATE_ABSENT
    val absent = current == DOWNLOAD_STATE_ABSENT && downloadState == Download.STATE_STOPPED
    if ((!absent && current != downloadState) || current == Download.STATE_REMOVING) return
    val showsDownloaded = downloadedState == DownloadedStateMedia.DOWNLOADED ||
        downloadedState == DownloadedStateMedia.CACHED_AND_DOWNLOADED
    if (showsDownloaded != (current == Download.STATE_COMPLETED)) return
    when (current) {
        Download.STATE_DOWNLOADING, Download.STATE_QUEUED, Download.STATE_RESTARTING,
        Download.STATE_COMPLETED -> MyDownloadHelper.removeDownload(context, mediaItem)
        else -> start()
    }
}

private val NoSwipeAction: () -> Unit = {}
