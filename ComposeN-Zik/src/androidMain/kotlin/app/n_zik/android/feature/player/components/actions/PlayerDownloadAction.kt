@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.feature.player.components.actions

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.surfaces.surfaceGlyphColor
import app.n_zik.android.design.glass.material.surfaces.surfaceProgressTrackColor
import app.n_zik.android.design.toolbar.ToolbarGlyph
import app.n_zik.android.design.toolbar.toolbarInformation
import app.n_zik.android.design.buttons.download.DownloadStateIconButton
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.data.downloads.utils.DOWNLOAD_INDICATOR_SIZE_NORMAL
import app.n_zik.android.data.downloads.utils.DOWNLOAD_INDICATOR_STROKE_WIDTH
import app.n_zik.android.data.downloads.utils.DOWNLOAD_STATE_ABSENT
import app.n_zik.android.data.downloads.utils.getDownloadProgress

/** Active downloads retain cancellation and the same determinate/indeterminate progress. */
@UnstableApi
@Composable
fun PlayerDownloadAction(
    onClick: () -> Unit,
    onCancelButtonClicked: () -> Unit,
    @DrawableRes icon: Int,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    downloadState: Int,
    mediaId: String? = null,
) {
    val label = stringResource(playerDownloadLabelRes(downloadState))
    val hold = toolbarInformation(label)
    if (!hasPlayerActionToolbar()) {
        DownloadStateIconButton(onClick, onCancelButtonClicked, icon, color, modifier, enabled,
            downloadState = downloadState, mediaId = mediaId, contentDescription = label,
            onLongClick = hold, onLongClickLabel = label)
        return
    }
    val active = isActivePlayerDownload(downloadState)
    val progress = if (mediaId != null) getDownloadProgress(mediaId) else 0f
    PlayerActionCell(enabled, if (active) onCancelButtonClicked else onClick, hold, label) {
        if (!active) ToolbarGlyph(
            painterResource(icon), label, modifier = modifier,
            tint = surfaceGlyphColor(color, LocalPlayerActionSurface.current),
        )
        else Box(modifier.semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
            val arc = surfaceGlyphColor(colorPalette().accent, LocalPlayerActionSurface.current)
            val track = surfaceProgressTrackColor(arc, colorPalette().textDisabled, LocalPlayerActionSurface.current)
            val stroke = Stroke(with(LocalDensity.current) { DOWNLOAD_INDICATOR_STROKE_WIDTH.dp.toPx() })
            val progressModifier = Modifier.size(DOWNLOAD_INDICATOR_SIZE_NORMAL.dp)
            if (progress > .01f && downloadState == Download.STATE_DOWNLOADING)
                CircularWavyProgressIndicator(progress = { progress }, modifier = progressModifier,
                    color = arc, trackColor = track,
                    stroke = stroke, trackStroke = stroke)
            else CircularWavyProgressIndicator(modifier = progressModifier,
                color = arc, trackColor = track,
                stroke = stroke, trackStroke = stroke)
        }
    }
}

@UnstableApi
internal fun isActivePlayerDownload(state: Int): Boolean =
    state == Download.STATE_DOWNLOADING || state == Download.STATE_QUEUED || state == Download.STATE_RESTARTING

@UnstableApi
internal fun playerDownloadActionVisible(state: Int, offlineMode: Boolean, cached: Boolean): Boolean =
    !offlineMode || state == Download.STATE_COMPLETED || (cached && state == DOWNLOAD_STATE_ABSENT)

/** Local removal and a complete cached copy can be available offline. */
@UnstableApi
internal fun playerDownloadActionEnabled(
    state: Int,
    online: Boolean,
    canCancelActive: Boolean,
    cached: Boolean = false,
): Boolean = when {
    isActivePlayerDownload(state) -> canCancelActive
    state == Download.STATE_COMPLETED -> true
    state == Download.STATE_REMOVING -> false
    else -> online || (cached && state == DOWNLOAD_STATE_ABSENT)
}

@UnstableApi
@androidx.annotation.StringRes
internal fun playerDownloadLabelRes(state: Int): Int = when (state) {
    Download.STATE_QUEUED, Download.STATE_RESTARTING -> R.string.downloads_state_queued
    Download.STATE_DOWNLOADING -> R.string.downloads_state_downloading
    Download.STATE_COMPLETED -> R.string.downloads_action_remove
    Download.STATE_STOPPED -> R.string.downloads_state_paused
    Download.STATE_REMOVING -> R.string.downloads_state_removing
    Download.STATE_FAILED -> R.string.downloads_failed
    else -> R.string.downloads_title
}
