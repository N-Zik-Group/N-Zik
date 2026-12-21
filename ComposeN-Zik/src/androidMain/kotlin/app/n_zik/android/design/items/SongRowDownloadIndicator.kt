package app.n_zik.android.design.items

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.LocalDownloadStatesMap
import app.n_zik.android.R
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.design.buttons.icon.IconButton
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.downloads.utils.DOWNLOAD_INDICATOR_SIZE_NORMAL
import app.n_zik.android.data.downloads.utils.DOWNLOAD_INDICATOR_STROKE_WIDTH
import app.n_zik.android.data.downloads.utils.downloadedStateMedia
import app.n_zik.android.data.downloads.utils.getDownloadProgress
import app.n_zik.android.data.downloads.utils.getDownloadState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@UnstableApi
@Composable
internal fun SongRowDownloadIndicator(songId: String, onClick: () -> Unit) {
    val downloadStatesMap = LocalDownloadStatesMap.current
    val sharedDownloads = LocalSongRowDownloads.current
    val sharedCache = LocalSongRowCachedIds.current
    val cacheState = downloadStatesMap[songId]
        ?: if (sharedDownloads != null && sharedCache != null) {
            sharedDownloads.mediaState(songId, songId in sharedCache)
        } else downloadedStateMedia(songId)
    val downloadState = sharedDownloads?.state(songId) ?: getDownloadState(songId)

    val color = when (cacheState) {
        DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED -> colorPalette().textDisabled
        else -> colorPalette().text
    }

    val actionLabel = stringResource(
        when (downloadState) {
            Download.STATE_DOWNLOADING, Download.STATE_QUEUED, Download.STATE_RESTARTING ->
                R.string.common_action_cancel
            Download.STATE_COMPLETED -> R.string.downloads_action_remove
            else -> R.string.downloads_title
        }
    )
    val activeStateLabel = when (downloadState) {
        Download.STATE_DOWNLOADING -> stringResource(R.string.downloads_state_downloading)
        Download.STATE_QUEUED, Download.STATE_RESTARTING -> stringResource(R.string.downloads_state_queued)
        else -> null
    }
    val actionSemantics = Modifier.semantics {
        contentDescription = actionLabel
        if (activeStateLabel != null) stateDescription = activeStateLabel
    }

    if (downloadState == Download.STATE_DOWNLOADING) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(uiRoundnessShape())
                .clickable(onClick = onClick)
                .then(actionSemantics),
            contentAlignment = Alignment.Center
        ) {
            val progress = sharedDownloads?.progress(songId) ?: getDownloadProgress(songId)
            if (progress > 0.01f) {
                CircularWavyProgressIndicator(
                    progress = { progress },
                    color = colorPalette().accent,
                    trackColor = colorPalette().textDisabled,
                    modifier = Modifier.size(DOWNLOAD_INDICATOR_SIZE_NORMAL.dp),
                    stroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() }),
                    trackStroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() })
                )
            } else {
                CircularWavyProgressIndicator(
                    color = colorPalette().accent,
                    trackColor = colorPalette().textDisabled,
                    modifier = Modifier.size(DOWNLOAD_INDICATOR_SIZE_NORMAL.dp),
                    stroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() }),
                    trackStroke = Stroke(width = with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() })
                )
            }
        }
    } else {
        val icon = when (downloadState) {
            Download.STATE_REMOVING -> R.drawable.download
            Download.STATE_QUEUED -> R.drawable.download_progress
            Download.STATE_RESTARTING -> R.drawable.download_progress
            else -> cacheState.iconId
        }
        IconButton(
            icon = icon,
            color = color,
            modifier = Modifier.size(20.dp),
            placementModifier = actionSemantics,
            onClick = onClick,
        )
    }
}
