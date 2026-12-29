package app.n_zik.android.design.glass.actions

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import app.n_zik.android.design.glass.artwork.GlassArtworkContent
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.feedback.GlassActionGroupMotionHost
import app.n_zik.android.design.glass.feedback.LocalGlassGroupPressMotion
import app.n_zik.android.design.glass.feedback.glassButtonFeedback
import app.n_zik.android.design.glass.feedback.glassGroupPressMotion
import app.n_zik.android.design.glass.feedback.retainGlassButtonGesture
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.indicators.glassActionGroupSeparators
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassEdgeRim
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.glassImageShapeIntersection
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.menu.glassMenuTrigger
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.glassTint
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.glass.toolbar.toolbarItemShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape

private data class GlassGroupMenuMotion(
    val trigger: GlassMenuTriggerState,
    val triggerIndex: Int,
    val compact: Float,
    val shift: Float,
    val middle: Boolean,
    val rightShift: Float,
    val mirrored: Boolean,
) {
    fun offset(index: Int? = null): Int {
        if (index == triggerIndex) return 0
        val anchor = trigger.bounds
        val cell = anchor.width
        if (middle && index != null) return glassGroupPhysicalOffset(if (index < triggerIndex) shift else rightShift, mirrored)
        val slotShift = if (index != null && index > triggerIndex) -cell else 0f
        return glassGroupPhysicalOffset(shift + slotShift * compact, mirrored)
    }
}

internal fun glassGroupPhysicalOffset(logical: Float, mirrored: Boolean): Int =
    if (mirrored) -logical.roundToInt() else logical.roundToInt()

internal val LocalGlassActionGroupSurface = staticCompositionLocalOf<Color?> { null }

private val LocalGlassGroupMenuMotion = staticCompositionLocalOf<GlassGroupMenuMotion?> { null }

private class GlassGroupTransition(transferred: Boolean) {
    val rejoin = Animatable(if (transferred) 0f else 1f)
    val neighborShift = Animatable(0f)
    val rightShift = Animatable(0f)

    suspend fun moveTo(targetShift: Float, targetRightShift: Float, transferred: Boolean, animated: Boolean) {
        if (!animated) {
            neighborShift.snapTo(targetShift)
            rightShift.snapTo(targetRightShift)
            rejoin.snapTo(if (transferred) 0f else 1f)
        } else if (transferred) {
            rejoin.snapTo(0f)
            coroutineScope {
                launch { neighborShift.animateTo(targetShift, spring(1f, Spring.StiffnessLow)) }
                launch { rightShift.animateTo(targetRightShift, spring(1f, Spring.StiffnessLow)) }
            }
        } else {
            // Return every button to its own seat before joining their resting surfaces.
            coroutineScope {
                // Pixel offsets need not wait for the default subpixel spring tail.
                launch { neighborShift.animateTo(0f, spring(1f, Spring.StiffnessMediumLow, visibilityThreshold = 1f)) }
                launch { rightShift.animateTo(0f, spring(1f, Spring.StiffnessMediumLow, visibilityThreshold = 1f)) }
            }
            rejoin.animateTo(1f, glassGroupRejoinSpec())
        }
    }

    fun progress(transferred: Boolean, animated: Boolean): Float = when {
        transferred -> 0f
        animated -> rejoin.value
        else -> 1f
    }

    fun needsSeparateCells(transferred: Boolean, returning: Boolean, detach: Boolean): Boolean =
        (detach && transferred) || (returning && (abs(neighborShift.value) > .5f || abs(rightShift.value) > .5f))

    fun menuMotion(
        trigger: GlassMenuTriggerState?,
        count: Int?,
        index: Int,
        middle: Boolean,
        mirrored: Boolean,
    ): GlassGroupMenuMotion? {
        if (trigger == null || count == null) return null
        return GlassGroupMenuMotion(trigger, index, 1f - rejoin.value, neighborShift.value, middle, rightShift.value, mirrored)
    }
}

@Composable
private fun rememberGroupTransition(
    trailingTrigger: GlassMenuTriggerState?,
    count: Int,
    menuTriggerIndex: Int,
    middleTrigger: Boolean,
    rootWidth: Int,
    mirrored: Boolean,
    transferred: Boolean,
    motion: Boolean,
    singleMenuAction: Boolean,
): GlassGroupTransition {
    val transition = remember { GlassGroupTransition(transferred) }
    val targetShift = trailingTrigger?.let { trigger ->
        leadingMenuShift(trigger.bounds, trigger.menuBounds, rootWidth, mirrored, count, menuTriggerIndex, middleTrigger)
    } ?: 0f
    val targetRightShift = if (middleTrigger && trailingTrigger != null) {
        trailingMenuShift(trailingTrigger.bounds, trailingTrigger.menuBounds, rootWidth, mirrored, count, menuTriggerIndex)
    } else 0f
    LaunchedEffect(targetShift, targetRightShift, transferred, motion, singleMenuAction) {
        transition.moveTo(targetShift, targetRightShift, transferred, motion && !singleMenuAction)
    }
    return transition
}

@Composable
private fun rememberActionGroupBackdrop(): Backdrop {
    val backgroundColor = colorPalette().background0
    val drawBackground: DrawScope.() -> Unit = remember(backgroundColor) { { drawRect(backgroundColor) } }
    // Home actions live inside the page capture. A themed canvas is safe to sample
    // when no independent header backdrop is supplied, without capturing ourselves.
    val fallbackBackdrop = rememberCanvasBackdrop(drawBackground)
    return LocalGlassContainerBackdrop.current ?: LocalGlassBackdrop.current ?: fallbackBackdrop
}

@Composable
private fun glassGroupJoinShape(shape: Shape, cellWidthPx: Float, joinProgress: Float, leadingJoin: Boolean): Shape =
    remember(shape, cellWidthPx, joinProgress, leadingJoin) {
        if (leadingJoin) glassActionJoinShape(shape, cellWidthPx, joinProgress, fixedTrailingCell = true)
        else glassGroupFusionShape(shape, cellWidthPx, joinProgress)
    }

private fun groupIsMiddleTrigger(count: Int?, index: Int): Boolean =
    count != null && index > 0 && index < count - 1

private class GlassGroupPane(
    val settings: GlassSettings,
    val area: GlassArea,
    val shape: Shape,
    val backdrop: Backdrop,
    val actionFilm: Color?,
    val cellSize: DpSize,
    val cellWidthPx: Float,
) {
    val usesMaterial = settings.usesGlassMaterial(area)

    @Composable
    fun DetachedCells(count: Int, menuTriggerIndex: Int, transferred: Boolean, mirrored: Boolean, menuMotion: GlassGroupMenuMotion?) {
        repeat(count) { index ->
            if (index != menuTriggerIndex || !transferred) {
                val cellSurface = Modifier.absoluteOffset {
                    IntOffset(glassGroupPhysicalOffset(index * cellWidthPx, mirrored) + (menuMotion?.offset(index) ?: 0), 0)
                }.size(cellSize.width, cellSize.height).clip(shape)
                Box(if (usesMaterial) cellSurface.glassMaterial(
                    settings.forArea(area), shape, ownBackdrop = backdrop, filmColor = actionFilm)
                    else cellSurface.glassAreaContour(settings, area, shape))
            }
        }
    }

    fun Modifier.restingSurface(
        menuMotion: GlassGroupMenuMotion?,
        transition: GlassGroupTransition,
        mirrored: Boolean,
        menuActionCount: Int?,
        fullWidth: Boolean,
        progress: Float,
        transferred: Boolean,
    ): Modifier = absoluteOffset {
        IntOffset(menuMotion?.offset() ?: glassGroupPhysicalOffset(transition.neighborShift.value, mirrored), 0)
    }.layout { measurable, constraints ->
        val cellWidth = cellSize.width.roundToPx()
        val restingWidth = if (menuActionCount != null) constraints.maxWidth - cellWidth else cellWidth
        val width = if (fullWidth) constraints.maxWidth
            else glassActionGroupSurfaceWidth(constraints.maxWidth, restingWidth, progress, transferred)
        val pane = measurable.measure(Constraints.fixed(width, constraints.maxHeight))
        // Only the drawn pane changes width; the action row and source anchor stay fixed.
        layout(constraints.maxWidth, constraints.maxHeight) { pane.placeRelative(0, 0) }
    }

    @Composable
    fun background(surface: Modifier, joinShape: Shape, joining: Boolean): Modifier {
        // Keep the CornerBasedShape in the optical renderer (its lens needs it),
        // then mask only that pane. Glyphs and source anchors live in the untouched row.
        val pane = surface.clip(joinShape)
        return if (usesMaterial) {
            pane.glassMaterial(settings.forArea(area), shape, ownBackdrop = backdrop, filmColor = actionFilm,
                highlightAlpha = if (joining) 0f else .3f)
                .then(if (joining && settings.usesGlassContour(area))
                    Modifier.glassEdgeRim(settings, joinShape, glassTint(settings)) else Modifier)
        } else pane.glassAreaContour(settings, area, joinShape)
    }

    @Composable
    fun Actions(
        menuMotion: GlassGroupMenuMotion?,
        joinShape: Shape,
        detached: Boolean,
        drawSurface: Boolean,
        content: @Composable RowScope.() -> Unit,
    ) {
        CompositionLocalProvider(LocalGlassGroupMenuMotion provides menuMotion) {
            // Cell feedback stays inside the connected pane. This mask is INSIDE the
            // whole-group motion host, so the complete capsule can still overdraw its slot.
            // Detached menu cells retain their individual masks and moving seats.
            Row(modifier = if (usesMaterial && !detached) Modifier.clip(joinShape) else Modifier,
                verticalAlignment = Alignment.CenterVertically, content = {
                    val row = this
                    if (drawSurface && usesMaterial) {
                        val areaSettings = settings.forArea(area)
                        val film = glassFilmColor(areaSettings, actionFilm, menu = false)
                        val surface = effectiveSurfaceColor(surfaceBackdropColor(), film)
                        CompositionLocalProvider(LocalGlassActionGroupSurface provides surface) {
                            SurfaceForegroundContent(surface, glassInkDarkness = glassSurfaceDarkness(areaSettings)) {
                                content(row)
                            }
                        }
                    } else GlassArtworkContent(settings, usesMaterial) { content(row) }
                })
        }
    }
}

private class GlassGroupMenu(
    val trigger: GlassMenuTriggerState?,
    val count: Int?,
    val index: Int,
    detachRemainingActions: Boolean,
) {
    val single = trigger != null && count == 1
    val middle = groupIsMiddleTrigger(count, index)
    val detach = middle || detachRemainingActions
    val transferred get() = trigger?.isTransferred == true

    fun syncAnchor() {
        trigger?.menuAnchorFraction = if (middle) .5f else 1f
    }
}

@Composable
private fun rememberGroupPane(settings: GlassSettings, area: GlassArea, filmColor: Color?): GlassGroupPane {
    val cellSize = LocalGlassActionCellSize.current
    val shape = uiRoundnessShape()
    val backdrop = rememberActionGroupBackdrop()
    val actionFilm = filmColor ?: if (area == GlassArea.ActionButtons) glassActionFilmColor() else null
    val cellWidthPx = with(LocalDensity.current) { cellSize.width.toPx() }
    return remember(settings, area, shape, backdrop, actionFilm, cellSize, cellWidthPx) {
        GlassGroupPane(settings, area, shape, backdrop, actionFilm, cellSize, cellWidthPx)
    }
}

/** A single optical capsule with independently clickable, animated action cells. */
@Composable
fun GlassActionGroup(
    settings: GlassSettings,
    area: GlassArea,
    modifier: Modifier = Modifier,
    trailingTrigger: GlassMenuTriggerState? = null,
    menuActionCount: Int? = null,
    menuTriggerIndex: Int = 1,
    separatorBefore: Set<Int>? = null,
    drawSurface: Boolean = true,
    leadingActionJoinProgress: Float? = null,
    filmColor: Color? = null,
    detachRemainingActionsOnMenu: Boolean = false,
    content: @Composable RowScope.() -> Unit,
) {
    val pane = rememberGroupPane(settings, area, filmColor)
    val menu = remember(trailingTrigger, menuActionCount, menuTriggerIndex, detachRemainingActionsOnMenu) {
        GlassGroupMenu(trailingTrigger, menuActionCount, menuTriggerIndex, detachRemainingActionsOnMenu)
    }
    val motion = isGlassMotionAllowed()
    val transferred = menu.transferred
    SideEffect { menu.syncAnchor() }
    var rootWidth by remember { mutableIntStateOf(0) }
    val mirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
    val transition = rememberGroupTransition(
        trailingTrigger, menuActionCount ?: 2, menuTriggerIndex, menu.middle, rootWidth, mirrored,
        transferred, motion, menu.single,
    )
    val progress = transition.progress(transferred, motion && !menu.single)
    val leadingJoin = !transferred && progress == 1f && leadingActionJoinProgress != null
    val joinProgress = if (leadingJoin) requireNotNull(leadingActionJoinProgress) else progress
    val joinShape = glassGroupJoinShape(pane.shape, pane.cellWidthPx, joinProgress, leadingJoin)
    GlassActionGroupMotionHost(
        settings = settings,
        enabled = pane.usesMaterial && motion && !transferred,
        modifier = modifier.onGloballyPositioned { rootWidth = it.findRootCoordinates().size.width },
    ) {
        GlassGroupLayers(
            pane, menu, transition, mirrored, progress, joinShape, joinProgress < 1f,
            drawSurface, separatorBefore, content,
        )
    }
}

@Composable
private fun BoxScope.GlassGroupLayers(
    pane: GlassGroupPane,
    menu: GlassGroupMenu,
    transition: GlassGroupTransition,
    mirrored: Boolean,
    progress: Float,
    joinShape: Shape,
    joining: Boolean,
    drawSurface: Boolean,
    separatorBefore: Set<Int>?,
    content: @Composable RowScope.() -> Unit,
) {
    val transferred = menu.transferred
    val menuMotion = transition.menuMotion(menu.trigger, menu.count, menu.index, menu.middle, mirrored)
    val returning = !transferred && transition.rejoin.value < 1f
    val separated = menu.count != null && transition.needsSeparateCells(transferred, returning, menu.detach)
    if (separated && drawSurface) {
        pane.DetachedCells(requireNotNull(menu.count), menu.index, transferred, mirrored, menuMotion)
    }
    // The menu owns the trailing cell while transferred. Keep its layout slot but
    // remove that part of the resting surface, including its rim and capture.
    val surface = with(pane) {
        Modifier.matchParentSize().restingSurface(
            menuMotion, transition, mirrored, menu.count, menu.single || returning, progress, transferred,
        )
    }
    val background = pane.background(surface, joinShape, joining)
    // Retain its measured optical surface so returning from the menu needs no capture warm-up.
    if (drawSurface && !separated) Box(Modifier.graphicsLayer {
        alpha = if (menu.single && menu.transferred) 0f else 1f
    }.then(background)
        .glassActionGroupSeparators(pane.settings, pane.area, pane.cellSize.width,
            progress = { progress }, transferred = { transferred }, separatorBefore = separatorBefore))
    pane.Actions(menuMotion, joinShape, separated || transferred, drawSurface, content)
}

internal fun glassActionGroupSurfaceWidth(fullWidth: Int, cellWidth: Int, progress: Float, transferred: Boolean): Int {
    if (transferred) return cellWidth.coerceAtMost(fullWidth)
    val fraction = if (progress.isFinite()) progress else 1f
    return (cellWidth + (fullWidth - cellWidth) * fraction.coerceIn(0f, 1f)).roundToInt()
        .coerceIn(cellWidth.coerceAtMost(fullWidth), fullWidth)
}

@Composable
private fun BindGlassMenuTrigger(menuTrigger: GlassMenuTriggerState?, shape: Shape, content: @Composable BoxScope.() -> Unit) {
    val latestContent = rememberUpdatedState(content)
    val sourceLocals = currentCompositionLocalContext
    if (menuTrigger != null) {
        val source: @Composable () -> Unit = remember(sourceLocals) {
            { CompositionLocalProvider(sourceLocals) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = latestContent.value) } }
        }
        SideEffect {
            menuTrigger.content = source
            menuTrigger.shape = shape
        }
    }
}

private fun Modifier.offsetGroupItem(index: Int?, motion: GlassGroupMenuMotion?): Modifier =
    if (index != null && motion != null) absoluteOffset { IntOffset(motion.offset(index), 0) } else this

/** An action inside a shared surface; it never draws a second material or rim. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun GlassActionGroupItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menuTrigger: GlassMenuTriggerState? = null,
    groupIndex: Int? = null,
    enabled: Boolean = true,
    nativeIndication: Boolean = false,
    retainGesture: Boolean = true,
    fillCell: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    shape: Shape = toolbarItemShape(),
    onLongClickLabel: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val cellSize = LocalGlassActionCellSize.current
    val indication = if (nativeIndication) LocalIndication.current else null
    val menuMotion = LocalGlassGroupMenuMotion.current
    BindGlassMenuTrigger(menuTrigger, shape, content)
    val glassFeedback = enabled && !nativeIndication
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier.offsetGroupItem(groupIndex, menuMotion)
            .then(if (fillCell) Modifier.size(cellSize.width, cellSize.height) else Modifier)
            .glassMenuTrigger(menuTrigger)
            .then(if (nativeIndication) Modifier.clip(shape) else Modifier)
            .glassGroupPressMotion(interaction, glassFeedback,
                retainPressUntilUp = retainGesture)
            .retainGlassButtonGesture(glassFeedback && retainGesture)
            .then(if (onLongClick == null) Modifier.clickable(interactionSource = interaction,
                indication = indication, enabled = enabled, role = Role.Button, onClick = onClick)
            else Modifier.combinedClickable(interactionSource = interaction, indication = indication,
                enabled = enabled, role = Role.Button, onClick = onClick, onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel)),
        contentAlignment = Alignment.Center,
    ) {
        // Keep the click target and menu source anchor fixed while the cell's drawing responds.
        Box((if (fillCell) Modifier.fillMaxSize() else Modifier)
            .glassButtonFeedback(interaction, shape, glassFeedback, clipToBounds = true,
                retainPressUntilUp = retainGesture, animateMotion = LocalGlassGroupPressMotion.current == null),
            contentAlignment = Alignment.Center, content = content)
    }
}

/** Retains native content, size and indication while sharing the capsule's neighbor motion. */
@Composable
fun GlassActionGroupNativeItem(
    index: Int,
    content: @Composable () -> Unit,
) {
    val motion = LocalGlassGroupMenuMotion.current
    Box(Modifier.absoluteOffset { IntOffset(motion?.offset(index) ?: 0, 0) }) { content() }
}

/** At rest the cells touch; the liquid neck opens only after their motion has finished. */
internal fun glassGroupRejoinSpec() = tween<Float>(160, easing = FastOutSlowInEasing)

internal fun glassGroupFusionShape(base: Shape, cell: Float, progress: Float, vertical: Boolean = false): Shape {
    if (progress >= 1f) return base
    val phase = progress.coerceIn(0f, 1f)
    return glassImageShapeIntersection(base, object : Shape {
        override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
            val size = if (vertical) Size(size.height, size.width) else size
            val depth = size.height * .5f * (1f - phase)
            val span = cell * .5f
            val path = Path().apply {
                moveTo(0f, 0f)
                var seam = cell
                while (seam < size.width - 1f) {
                    lineTo(seam - span, 0f)
                    cubicTo(seam - span * .3f, 0f, seam - span * .3f, depth, seam, depth)
                    cubicTo(seam + span * .3f, depth, seam + span * .3f, 0f, seam + span, 0f)
                    seam += cell
                }
                lineTo(size.width, 0f); lineTo(size.width, size.height)
                seam = ((size.width / cell).toInt() - 1) * cell
                while (seam > 0f) {
                    lineTo(seam + span, size.height)
                    cubicTo(seam + span * .3f, size.height, seam + span * .3f, size.height - depth, seam, size.height - depth)
                    cubicTo(seam - span * .3f, size.height - depth, seam - span * .3f, size.height, seam - span, size.height)
                    seam -= cell
                }
                lineTo(0f, size.height); close()
            }
            if (vertical) path.transform(glassAxisTranspose())
            return Outline.Generic(path)
        }
    })
}

internal fun leadingMenuShift(
    anchor: Rect,
    menu: Rect?,
    rootWidth: Int,
    mirrored: Boolean,
    count: Int,
    index: Int,
    middle: Boolean,
): Float {
    if (menu == null) return 0f
    val anchorStart = if (mirrored) rootWidth - anchor.right else anchor.left
    val groupLeft = anchorStart - index * anchor.width
    val menuStart = if (mirrored) rootWidth - menu.right else menu.left
    val packedRight = groupLeft + (count - 1) * anchor.width
    val requested = if (middle) menuStart - anchorStart else menuStart - packedRight
    // Keep the neighbor on screen and within a quarter cell of its resting position.
    return requested.coerceIn(-minOf(anchor.width / 4f, groupLeft.coerceAtLeast(0f)), 0f)
}

internal fun trailingMenuShift(
    anchor: Rect,
    menu: Rect?,
    rootWidth: Int,
    mirrored: Boolean,
    count: Int,
    index: Int,
): Float {
    if (menu == null) return 0f
    val anchorEnd = if (mirrored) rootWidth - anchor.left else anchor.right
    val menuEnd = if (mirrored) rootWidth - menu.left else menu.right
    val groupRight = anchorEnd + (count - index - 1) * anchor.width
    return (menuEnd - anchorEnd).coerceIn(0f, minOf(anchor.width / 4f, (rootWidth - groupRight).coerceAtLeast(0f)))
}
