package app.n_zik.android.feature.player.components.actions

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize

import app.n_zik.android.app.navigation.nav.GlassTabIndicatorOverlay
import app.n_zik.android.app.navigation.nav.LocalGlassTabIndicatorOverlay
import app.n_zik.android.app.navigation.nav.drawGlassTabIndicatorOverlay
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCombinedBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.feedback.GlassActionGroupMotionHost
import app.n_zik.android.design.glass.feedback.GlassGroupElevation
import app.n_zik.android.design.glass.feedback.LocalGlassGroupElevation
import app.n_zik.android.design.glass.feedback.glassGroupPressMotion
import app.n_zik.android.design.glass.feedback.rememberMovingGlassBackdrop
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.controls.playerInformationControlBackdrop
import app.n_zik.android.feature.player.components.queue.PlayerWhatsNextGlassVerticalInset
import app.n_zik.android.feature.player.components.queue.playerWhatsNextGlassExtraHeight
import app.n_zik.android.feature.player.options.PlayerActionBarWidth

internal val PlayerActionPanelHorizontalInset = 6.dp
private val PlayerActionPanelNativeVerticalInset = 4.dp

internal fun playerJoinedActionPanelExtraHeight(settings: GlassSettings): Dp {
    val glassHeight = playerWhatsNextGlassExtraHeight(settings)
    val insets = if (glassHeight > 0.dp) glassHeight
    else PlayerWhatsNextGlassVerticalInset + PlayerActionPanelNativeVerticalInset * 2
    return insets + (PlayerBottomActionCellHeight - 40.dp)
}

/** Keeps the landscape toolbar at its default baseline as upcoming songs expand above it. */
@Composable
fun PlayerActionPanel(
    layout: PlayerActionToolbarLayout,
    landscape: Boolean,
    queueTapInteraction: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val breathingRoom = if (landscape)
        ((layout.hostHeight(50.dp) - layout.toolbarHeight()) / 2).coerceAtLeast(0.dp)
    else 0.dp
    val overlay = remember { GlassTabIndicatorOverlay() }
    val settings = rememberGlassSettings(GlassScope.PlayerActions)
    val material = settings.usesGlassMaterial(GlassArea.ActionButtons)
    val panel: @Composable () -> Unit = {
        val press = if (queueTapInteraction != null)
            Modifier.glassGroupPressMotion(queueTapInteraction, retainPressUntilUp = false) else Modifier
        CompositionLocalProvider(LocalGlassTabIndicatorOverlay provides overlay) {
            Column(
                modifier = Modifier.fillMaxSize().drawGlassTabIndicatorOverlay(overlay)
                    .then(press).padding(bottom = breathingRoom),
                verticalArrangement = if (landscape) Arrangement.spacedBy(breathingRoom, Alignment.Bottom)
                    else Arrangement.SpaceAround,
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content,
            )
        }
    }
    if (material && queueTapInteraction != null) {
        GlassActionGroupMotionHost(isGlassMotionAllowed(), settings = settings) { panel() }
    } else panel()
}

/** Positions both existing rows first and sizes one passive plate to their combined bounds. */
@Composable
internal fun JoinedPlayerActionPanel(
    layout: PlayerActionToolbarLayout,
    landscape: Boolean,
    settings: GlassSettings,
    background: Color,
    preview: @Composable () -> Unit,
    toolbar: @Composable () -> Unit,
    queueTapInteraction: MutableInteractionSource? = null,
    widthPreset: PlayerActionBarWidth = PlayerActionBarWidth.Medium,
) {
    val scoped = settings.inScope(GlassScope.PlayerActions)
    val material = scoped.usesGlassMaterial(GlassArea.ActionButtons)
    val backdrop = if (material) rememberLayerBackdrop() else null
    val source = rememberActionPanelSource(material)
    val shape = uiRoundnessShape()
    val breathingRoom = if (landscape)
        ((layout.hostHeight(50.dp) - layout.toolbarHeight()) / 2).coerceAtLeast(0.dp)
    else 0.dp
    val bottomInset = if (landscape && !material) PlayerActionPanelNativeVerticalInset else 0.dp
    val arrangement = if (landscape) Arrangement.spacedBy(breathingRoom, Alignment.Bottom)
    else Arrangement.SpaceAround
    val horizontalInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal)

    val parentElevation = LocalGlassGroupElevation.current
    val elevation = remember(parentElevation) { GlassGroupElevation(parentElevation) }
    val panelBounds = remember { mutableStateOf<Rect?>(null) }
    val overlay = remember { GlassTabIndicatorOverlay() }
    val rows: @Composable () -> Unit = {
        CompositionLocalProvider(
            LocalPlayerActionToolbarBackdrop provides backdrop,
            LocalGlassTabIndicatorOverlay provides overlay.takeIf { material },
        ) {
            val press = if (queueTapInteraction != null)
                Modifier.glassGroupPressMotion(queueTapInteraction, retainPressUntilUp = false) else Modifier
            Layout(
                modifier = Modifier.fillMaxSize().drawGlassTabIndicatorOverlay(overlay)
                    .then(press).padding(bottom = breathingRoom + bottomInset),
                content = {
                    Box(Modifier.fillMaxWidth().windowInsetsPadding(horizontalInsets), contentAlignment = Alignment.Center) {
                        val movingSource = rememberMovingGlassBackdrop(source)
                        val surface = if (material) Modifier.glassMaterial(
                            scoped.forArea(GlassArea.ActionButtons), shape, ownBackdrop = movingSource,
                            filmColor = background, exportedBackdrop = backdrop,
                        ) else Modifier.background(background, shape).glassAreaContour(scoped, GlassArea.ActionButtons, shape)
                        Box(Modifier.playerActionToolbarWidth(landscape, widthPreset).fillMaxHeight()
                            .onGloballyPositioned { panelBounds.value = Rect(it.positionInWindow(), it.size.toSize()) }
                            .testTag("player.actionPanel.joined").then(surface)
                            .playerActionTapFeedback(queueTapInteraction, shape, material))
                    }
                    Box(Modifier.fillMaxWidth().clipToPlayerActionPanel(shape, elevation) { panelBounds.value }) { preview() }
                    Box(Modifier.fillMaxWidth().clipToPlayerActionPanel(shape, elevation) { panelBounds.value }) { toolbar() }
                },
            ) { (plate, previewRow, toolbarRow), constraints ->
                measureJoinedRows(plate, previewRow, toolbarRow, constraints, arrangement, material, landscape)
            }
        }
    }
    if (material) {
        CompositionLocalProvider(LocalGlassGroupElevation provides elevation) {
            GlassActionGroupMotionHost(isGlassMotionAllowed(), settings = scoped, trackBackdropCoordinates = true) { rows() }
        }
    } else {
        rows()
    }
}

/** Keep the resting rows inside the plate while active Glass controls can spring past its rim. */
@Composable
private fun Modifier.clipToPlayerActionPanel(
    shape: Shape,
    elevation: GlassGroupElevation,
    panelBounds: () -> Rect?,
): Modifier {
    val position = remember { mutableStateOf<Offset?>(null) }
    return onGloballyPositioned { position.value = it.positionInWindow() }.drawWithCache {
        val bounds = panelBounds()
        val origin = position.value
        if (bounds == null || origin == null) {
            onDrawWithContent { drawContent() }
        } else {
            val clip = Path().apply {
                addOutline(shape.createOutline(bounds.size, layoutDirection, this@drawWithCache))
                translate(bounds.topLeft - origin)
            }
            onDrawWithContent {
                if (elevation.raised) drawContent()
                else clipPath(clip) { this@onDrawWithContent.drawContent() }
            }
        }
    }
}

@Composable
private fun rememberActionPanelSource(material: Boolean): Backdrop? {
    val backgroundSource = playerInformationControlBackdrop()
    val controlsSource = LocalPlayerTransportGeometry.current?.transportBackdrop
    return if (material && backgroundSource != null && controlsSource != null) {
        rememberCombinedBackdrop(backgroundSource, controlsSource)
    } else backgroundSource ?: controlsSource
}

private fun MeasureScope.measureJoinedRows(
    plate: Measurable,
    previewRow: Measurable,
    toolbarRow: Measurable,
    constraints: Constraints,
    arrangement: Arrangement.Vertical,
    material: Boolean,
    landscape: Boolean,
): MeasureResult {
    val rowConstraints = constraints.copy(minWidth = 0, minHeight = 0)
    val upper = previewRow.measure(rowConstraints)
    val lower = toolbarRow.measure(rowConstraints.copy(
        maxHeight = (constraints.maxHeight - upper.height - arrangement.spacing.roundToPx()).coerceAtLeast(0),
    ))
    val positions = IntArray(2)
    with(arrangement) { arrange(constraints.maxHeight, intArrayOf(upper.height, lower.height), positions) }
    val verticalPadding = if (material) 0 else PlayerActionPanelNativeVerticalInset.roundToPx()
    if (!material) {
        val roomAbove = (positions[0] - verticalPadding).coerceAtLeast(0)
        val roomBelow = (constraints.maxHeight - positions[1] - lower.height - verticalPadding).coerceAtLeast(0)
        val gap = PlayerWhatsNextGlassVerticalInset.roundToPx().coerceAtMost(roomAbove + roomBelow)
        val preferredLift = if (landscape) gap else gap / 2
        val lift = preferredLift.coerceIn((gap - roomBelow).coerceAtLeast(0), minOf(gap, roomAbove))
        positions[0] -= lift
        positions[1] += gap - lift
    }
    val height = (positions[1] + lower.height - positions[0]).coerceAtLeast(0)
    val joined = plate.measure(Constraints.fixed(constraints.maxWidth, height + 2 * verticalPadding))
    return layout(constraints.maxWidth, constraints.maxHeight) {
        joined.placeRelative(0, positions[0] - verticalPadding)
        upper.placeRelative(0, positions[0])
        lower.placeRelative(0, positions[1])
    }
}
