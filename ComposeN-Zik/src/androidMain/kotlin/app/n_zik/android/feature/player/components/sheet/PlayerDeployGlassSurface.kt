package app.n_zik.android.feature.player.components.sheet

import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassMiniPlayerBackground
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings

/** Samples the moving card live, with reduced blur capture cost during its transition. */
@Composable
internal fun PlayerDeployGlassSurface(
    progress: () -> Float,
    collapsedHeight: Dp,
    startInset: Dp,
    endInset: Dp,
    baseShape: Shape,
    settings: GlassSettings,
    backdrop: Backdrop?,
    filmColor: Color,
    exportedBackdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp,
    handoffProgress: () -> Float = { if (progress() >= 1f) 1f else 0f },
) {
    val sheetProgress by rememberUpdatedState(progress)
    val glassHandoff by rememberUpdatedState(handoffProgress)
    val visible by remember {
        derivedStateOf {
            val position = sheetProgress()
            isPlayerDeployGlassActive(position, glassHandoff())
        }
    }
    if (!visible) return
    val deploySettings = remember(settings) { settings.copy(rim = 0f) }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val position = sheetProgress().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
        val density = LocalDensity.current
        val viewport = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val geometry = with(density) {
            computeCardGeometry(position, viewport, collapsedHeight.toPx(), horizontalPadding.toPx(),
                collapsedCardCornerPx(baseShape, viewport, collapsedHeight.toPx(), horizontalPadding.toPx(),
                    startInset.toPx(), endInset.toPx(), this),
                28.dp.toPx(), startInset.toPx(), endInset.toPx())
        }
        val shape = RoundedCornerShape(with(density) { geometry.cornerPx.toDp() })
        Box(Modifier
            .testTag("player_deploy_glass")
            .offset { IntOffset(geometry.left.roundToInt(), 0) }
            .size(with(density) { geometry.width.toDp() }, with(density) { geometry.height.toDp() })
            .graphicsLayer { alpha = 1f - glassHandoff().coerceIn(0f, 1f) }
            .glassMiniPlayerBackground(deploySettings, shape,
                backdrop = backdrop, originalColor = filmColor, exportedBackdrop = exportedBackdrop,
                motionOptimized = true)
            .glassAreaContour(settings, GlassArea.MiniPlayer, shape))
    }
}

/** The transition's optical layers must not survive at either settled endpoint. */
internal fun isPlayerDeployGlassActive(progress: Float, handoff: Float): Boolean =
    progress.isFinite() && progress > 0f && !(handoff >= 1f)
