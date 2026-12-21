@file:kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)
package app.n_zik.android.components.ui.buttons.download

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import app.n_zik.android.components.glass.feedback.glassGlobalIndication
import app.n_zik.android.components.ui.buttons.DownloadIconButton
import app.n_zik.android.components.ui.icons.nativeControlIndication
import app.n_zik.android.components.ui.icons.reservedIconActionCanvas
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.download.utils.DOWNLOAD_INDICATOR_SIZE_NORMAL
import app.n_zik.android.download.utils.DOWNLOAD_INDICATOR_STROKE_WIDTH
import app.n_zik.android.download.utils.getDownloadProgress

@UnstableApi
@Composable
fun DownloadStateIconButton(
    onClick: () -> Unit,
    onCancelButtonClicked: () -> Unit,
    @DrawableRes icon: Int,
    color: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    indication: Indication? = null,
    downloadState: Int,
    mediaId: String? = null,
    contentDescription: String? = null,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val progress = if (mediaId != null) getDownloadProgress(mediaId) else 0f

    if (downloadState == Download.STATE_DOWNLOADING
                || downloadState == Download.STATE_QUEUED
                || downloadState == Download.STATE_RESTARTING
                ){
        val labelModifier = if (contentDescription == null) Modifier
            else Modifier.semantics { this.contentDescription = contentDescription }
        Box(
            modifier = modifier.reservedIconActionCanvas(
                    shape = uiRoundnessShape(),
                    indication = glassGlobalIndication(indication ?: nativeControlIndication()),
                    interactionSource = remember { MutableInteractionSource() },
                    enabled = enabled,
                    onClick = onCancelButtonClicked,
                    onLongClick = onLongClick,
                    onLongClickLabel = onLongClickLabel,
                ).then(labelModifier),
            contentAlignment = Alignment.Center
        ) {
            if (progress > 0.01f && downloadState == Download.STATE_DOWNLOADING) {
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
        DownloadIconButton(
            onClick = onClick,
            icon = icon,
            color = color,
            modifier = modifier,
            enabled = enabled,
            indication = indication,
            contentDescription = contentDescription,
            onLongClick = onLongClick,
            onLongClickLabel = onLongClickLabel,
        )
    }
}
