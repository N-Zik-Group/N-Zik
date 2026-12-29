package app.n_zik.android.design.glass.actions

import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.feedback.GlassActionGroupMotionHost
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.glassTint
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassEdgeLightColor
import app.n_zik.android.design.glass.material.surfaces.glassEdgeRim
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.material.indicators.usesGlassSeparator
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape

/** Connected vertical action cells, sharing one themed surface in both rendering modes. */
@Composable
fun GlassVerticalActionGroup(
    settings: GlassSettings,
    area: GlassArea,
    modifier: Modifier = Modifier,
    trailingTrigger: GlassMenuTriggerState? = null,
    actionCount: Int = 2,
    leadingActionJoinProgress: Float? = null,
    triggerOffsetPx: Int? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val usesMaterial = settings.usesGlassMaterial(area)
    val cellSize = LocalGlassActionCellSize.current
    val shape = uiRoundnessShape()
    val transferred = trailingTrigger?.isTransferred == true
    val rejoin = remember { Animatable(if (transferred) 0f else 1f) }
    val motion = isGlassMotionAllowed()
    LaunchedEffect(transferred, motion) {
        if (transferred || !motion) rejoin.snapTo(if (transferred) 0f else 1f)
        else rejoin.animateTo(1f, glassGroupRejoinSpec())
    }
    val film = surfaceColor(colorPalette().background1)
    val separatorColor = glassEdgeLightColor(settings, glassTint(settings))
        .copy(alpha = settings.rim.coerceIn(0f, 1f) * .65f)
    val cellHeight = with(LocalDensity.current) { cellSize.height.toPx() }
    val (progress, fusion) = rememberVerticalFusion(transferred, rejoin.value, leadingActionJoinProgress, shape, cellHeight)
    GlassActionGroupMotionHost(
        settings = settings,
        enabled = usesMaterial && motion && !transferred,
        modifier = modifier,
    ) {
        val surface = Modifier.matchParentSize().transferredCellCutout(
            cellSize, cellHeight, triggerOffsetPx, transferred, actionCount, shape, fusion,
        )
        VerticalPane(
            surface, settings, area, shape, fusion, film, joining = !transferred && actionCount > 1 && progress < 1f,
        )
        Column(
            modifier = (if (usesMaterial && !transferred) Modifier.clip(fusion) else Modifier)
                .verticalSeparators(transferred, actionCount, settings, area, cellSize, separatorColor),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = {
                val column = this
                if (usesMaterial) {
                    val areaSettings = settings.forArea(area)
                    val plate = glassFilmColor(areaSettings, film, menu = false)
                    val foregroundSurface = effectiveSurfaceColor(surfaceBackdropColor(), plate)
                    CompositionLocalProvider(LocalGlassActionGroupSurface provides foregroundSurface) {
                        SurfaceForegroundContent(foregroundSurface, glassInkDarkness = glassSurfaceDarkness(areaSettings)) {
                            content(column)
                        }
                    }
                } else content(column)
            },
        )
    }
}

private fun Modifier.transferredCellCutout(
    cellSize: DpSize,
    cellHeight: Float,
    triggerOffsetPx: Int?,
    transferred: Boolean,
    actionCount: Int,
    shape: Shape,
    fusion: Shape,
): Modifier {
    return layout { measurable, constraints ->
        val cell = cellSize.height.roundToPx()
        val triggerTop = triggerOffsetPx ?: constraints.maxHeight - cell
        val removeLeading = transferred && triggerTop <= 0
        val removeTrailing = transferred && triggerTop + cell >= constraints.maxHeight
        val removed = if (removeLeading || removeTrailing) cell.coerceAtMost(constraints.maxHeight) else 0
        val height = (constraints.maxHeight - removed).coerceAtLeast(0)
        val pane = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            pane.place(0, if (removeLeading) removed else 0)
        }
    }.cutoutInterior(transferred, triggerOffsetPx, cellHeight)
        .graphicsLayer { alpha = if (actionCount == 1 && transferred) 0f else 1f }
        .clip(if (transferred || actionCount < 2) shape else fusion)
}

@Composable
private fun VerticalPane(
    surface: Modifier,
    settings: GlassSettings,
    area: GlassArea,
    shape: Shape,
    fusion: Shape,
    film: Color,
    joining: Boolean,
) {
    Box(if (settings.usesGlassMaterial(area)) surface.glassMaterial(
        settings.forArea(area), shape, filmColor = film,
        highlightAlpha = if (joining) 0f else .3f,
    ).then(if (joining && settings.usesGlassContour(area))
        Modifier.glassEdgeRim(settings, fusion, glassTint(settings)) else Modifier)
    else surface.glassAreaContour(settings, area, if (joining) fusion else shape))
}

private fun Modifier.verticalSeparators(
    transferred: Boolean,
    actionCount: Int,
    settings: GlassSettings,
    area: GlassArea,
    cellSize: DpSize,
    separatorColor: Color,
): Modifier {
    return drawWithContent {
        drawContent()
        if (!transferred && actionCount > 1 && settings.usesGlassSeparator(area)) {
            val cell = cellSize.height.toPx()
            val halfWidth = 10.dp.toPx().coerceAtMost(size.width / 4f)
            var y = (size.height - cell * (actionCount - 1)).coerceAtLeast(0f)
            while (y < size.height) {
                drawLine(separatorColor.copy(alpha = separatorColor.alpha * (y / cell).coerceIn(0f, 1f)),
                    Offset(size.width / 2f - halfWidth, y),
                    Offset(size.width / 2f + halfWidth, y), 1.dp.toPx())
                y += cell
            }
        }
    }
}

@Composable
private fun rememberVerticalFusion(
    transferred: Boolean,
    rejoin: Float,
    leadingActionJoinProgress: Float?,
    shape: Shape,
    cellHeight: Float,
): Pair<Float, Shape> {
    val leadingJoin = !transferred && rejoin == 1f && leadingActionJoinProgress != null
    val progress = if (leadingJoin) leadingActionJoinProgress ?: 1f else rejoin
    val fusion = remember(shape, cellHeight, progress, leadingJoin) {
        if (leadingJoin) glassActionJoinShape(shape, cellHeight, progress,
            fixedTrailingCell = true, vertical = true)
        else glassGroupFusionShape(shape, cellHeight, progress, vertical = true)
    }
    return progress to fusion
}

private fun Modifier.cutoutInterior(transferred: Boolean, triggerOffsetPx: Int?, cellHeight: Float): Modifier =
    drawWithContent surfaceContent@{
        val triggerTop = triggerOffsetPx?.toFloat()
        val triggerBottom = triggerTop?.plus(cellHeight.roundToInt())
        if (transferred && triggerTop != null && triggerBottom != null &&
            triggerTop > 0f && triggerBottom < size.height) {
            clipRect(top = triggerTop, bottom = triggerBottom, clipOp = ClipOp.Difference) {
                this@surfaceContent.drawContent()
            }
        } else drawContent()
    }
