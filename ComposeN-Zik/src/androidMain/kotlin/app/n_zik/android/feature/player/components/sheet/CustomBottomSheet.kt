package app.n_zik.android.feature.player.components.sheet

import kotlin.math.abs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.player.components.gestures.detectMostlyVerticalDragGestures
import app.n_zik.android.feature.player.components.layout.LocalPlayerSheetGlassTransition
import app.n_zik.android.feature.player.components.layout.rememberPlayerSheetGlassTransition
import app.n_zik.android.feature.player.components.miniplayer.LocalMiniPlayerFeedbackOverflow
import app.n_zik.android.feature.player.components.miniplayer.MiniPlayerFeedbackOverflow
import app.n_zik.android.feature.player.components.miniplayer.rememberMiniPlayerPlacementMotion

private class DismissTravel { var scale = 1f }

/** Mirrors the vertical drag when the sheet opens downward from the top. */
internal fun sheetDragDelta(dragAmountPx: Float, anchoredAtTop: Boolean): Float =
    if (anchoredAtTop) -dragAmountPx else dragAmountPx

/** Converts finger velocity to the direction expected by PlayerSheetState. */
internal fun sheetFlingVelocity(velocityYPx: Float, anchoredAtTop: Boolean): Float =
    if (anchoredAtTop) velocityYPx else -velocityYPx

/** Mirrors [PlayerSheetState.performFling] so blocked dismissals can be reported. */
internal fun flingWouldDismiss(state: PlayerSheetState, velocity: Float): Boolean {
    if (velocity > 250f) return false
    if (velocity < -100f) return state.value <= state.collapsedBound
    val l0 = state.dismissedBound
    val l1 = state.dismissedBound + (state.collapsedBound - state.dismissedBound) * 0.80f
    return state.value in l0..l1
}

/** Clips the content to the same bounds as the animated background. */
private class CardClipShape(private val geometry: CardGeometry) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline = Outline.Rounded(
        RoundRect(
            left = geometry.left,
            top = 0f,
            right = geometry.left + geometry.width,
            bottom = geometry.height,
            radiusX = geometry.cornerPx,
            radiusY = geometry.cornerPx,
        )
    )
}

/** Expands from the mini-player bounds, reading animated placement during layout and drawing. */
@Composable
fun CustomBottomSheet(
    state: PlayerSheetState,
    modifier: Modifier = Modifier,
    onDismiss: (() -> Unit)? = null,
    bottomPadding: () -> Dp = { 0.dp },
    topPadding: (() -> Dp)? = null,
    placementKey: Any? = null,
    verticalOffset: () -> Dp = { 0.dp },
    collapsedStartInset: Dp = 0.dp,
    collapsedEndInset: Dp = 0.dp,
    collapsedContentHeight: Dp = state.collapsedBound,
    collapsedHeightProvider: (() -> Dp)? = null,
    collapsedStartInsetProvider: (() -> Dp)? = null,
    collapsedEndInsetProvider: (() -> Dp)? = null,
    collapsedHorizontalPaddingProvider: (() -> Dp)? = null,
    disableDismiss: Boolean = false,
    /** Called when a dismiss gesture is attempted while [disableDismiss] is on (blocked attempt). */
    onDismissBlocked: (() -> Unit)? = null,
    collapsedContent: @Composable BoxScope.() -> Unit,
    isExpandable: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val collapsedHeight = sheetDimension(collapsedHeightProvider, collapsedContentHeight)
    val startInset = sheetDimension(collapsedStartInsetProvider, collapsedStartInset)
    val endInset = sheetDimension(collapsedEndInsetProvider, collapsedEndInset)
    val horizontalPadding = sheetDimension(collapsedHorizontalPaddingProvider, 16.dp)
    val baseShape = uiRoundnessShape()
    val layoutDirection = LocalLayoutDirection.current
    val leftInset = if (layoutDirection == LayoutDirection.Rtl) endInset else startInset
    val rightInset = if (layoutDirection == LayoutDirection.Rtl) startInset else endInset

    val card = SheetCardGeometry(baseShape, collapsedHeight, horizontalPadding, leftInset, rightInset)

    val glass = rememberGlassSettings()
    val miniPlayerGlass = glass.usesGlassMaterial(GlassArea.MiniPlayer)
    val deployingGlass = miniPlayerGlass && state.isAboveCollapsed
    val transition = rememberPlayerSheetGlassTransition(state)
    // Retain the source at the endpoint until the shared handoff has finished.
    val deployBackdrop = rememberLayerBackdrop()
    val glassHost = LocalGlassMenuHost.current
    val pageBackdrop = glassHost?.miniPlayerBackdrop ?: glassHost?.backdrop

    // Elevated surface: the deployed card stays on the mini-player's surface
    // color (dark gray in pitch black) instead of pure black
    val miniPlayerColor = surfaceColor(colorPalette().background2)
    val anchoredAtTop = topPadding != null
    val animatedPlacement = rememberMiniPlayerPlacementMotion(placementKey)
    val feedbackOverflow = remember { MiniPlayerFeedbackOverflow() }
    // Updated by placement and read only by input. No frame-by-frame recomposition.
    val dismissTravel = remember(state) { DismissTravel() }
    var sheetCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var miniCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    CompositionLocalProvider(
        LocalPlayerSheetGlassTransition provides transition,
        LocalGlassContainerBackdrop provides
            if (deployingGlass) deployBackdrop else LocalGlassContainerBackdrop.current,
        LocalGlassMaterialSource provides
            if (deployingGlass) pageBackdrop else LocalGlassMaterialSource.current,
    ) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .sheetPlacement(
                    state, verticalOffset, collapsedHeight, bottomPadding, topPadding,
                    animatedPlacement, anchoredAtTop, dismissTravel,
                )
                .onGloballyPositioned { sheetCoordinates = it }
                // Clip before input so a collapsed card cannot steal taps from the navigation rail.
                // Animated controls add only their own temporary visual rectangles.
                .graphicsLayer {
                    val p = state.progress.coerceIn(0f, 1f)
                    val geometry = card.geometry(this, p, size)
                    val feedbackClip = feedbackOverflow.clipFrame(CardClipShape(geometry), sheetCoordinates,
                        size, layoutDirection, this)
                    shape = feedbackClip.shape
                    outsets = feedbackClip.outsets
                    clip = true
                }
                .sheetGestures(state, isExpandable, disableDismiss, anchoredAtTop, dismissTravel, onDismiss, onDismissBlocked)
                .sheetBackground(state, miniPlayerGlass, card, miniPlayerColor)
        ) {
            if (deployingGlass) PlayerDeployGlassSurface(
                progress = { state.progress }, collapsedHeight = collapsedHeight(),
                startInset = leftInset(), endInset = rightInset(),
                horizontalPadding = horizontalPadding(),
                baseShape = baseShape, settings = glass, backdrop = pageBackdrop,
                filmColor = miniPlayerColor, exportedBackdrop = deployBackdrop,
                handoffProgress = { transition.value },
            )
            if (state.isAboveCollapsed) {
                BackHandler(onBack = state::collapseSoft)
            }

            // Drag handle area at the top - only when expanded (visual only, drag handled by main Box)
            if (state.isExpanded) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(32.dp)
                )
            }

            ExpandedSheetContent(state, card, content)

            // Prepare the card at the offscreen anchor before the appearance spring starts.
            // The collapsed card clip keeps its shadow contained during deployment.
            if (!state.isExpanded) {
                Box(
                    modifier =
                    Modifier
                        // Before the click target, so a navigation rail beside the mini-player keeps its taps
                        .layout { measurable, constraints ->
                            val left = startInset().roundToPx().coerceIn(0, constraints.maxWidth)
                            val right = endInset().roundToPx().coerceIn(0, constraints.maxWidth - left)
                            val height = collapsedHeight().roundToPx().coerceIn(0, constraints.maxHeight)
                            val width = (constraints.maxWidth - left - right).coerceAtLeast(0)
                            val placeable = measurable.measure(
                                constraints.copy(minWidth = width, maxWidth = width, minHeight = height, maxHeight = height)
                            )
                            layout(constraints.maxWidth, height) { placeable.placeRelative(left, 0) }
                        }
                        .clickable(
                            enabled = !state.isDismissed,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { if (isExpandable) state.expandSoft() },
                        )
                        .fillMaxWidth()
                        .onGloballyPositioned { miniCoordinates = it }
                        .graphicsLayer {
                            alpha = miniPlayerContentFade(state.progress, miniPlayerGlass)
                            if (state.progress > 0.01f) {
                                val baseCornerPx = collapsedCardCornerPx(baseShape, size, collapsedHeight().toPx(),
                                    horizontalPadding().toPx(), density = this)
                                val collapsedClip = CardClipShape(
                                    computeCardGeometry(
                                        p = 0f,
                                        size = size,
                                        collapsedHeightPx = collapsedHeight().toPx(),
                                        horizontalPaddingPx = horizontalPadding().toPx(),
                                        baseCornerPx = baseCornerPx,
                                        corner28Px = 28.dp.toPx(),
                                    )
                                )
                                val feedbackClip = feedbackOverflow.clipFrame(collapsedClip, miniCoordinates,
                                    size, layoutDirection, this)
                                shape = feedbackClip.shape
                                outsets = feedbackClip.outsets
                                clip = true
                            }
                        },
                    content = {
                        CompositionLocalProvider(LocalMiniPlayerFeedbackOverflow provides feedbackOverflow) {
                            collapsedContent()
                        }
                    },
                )
            }
        }
    }
}

private class SheetCardGeometry(
    private val baseShape: Shape,
    private val collapsedHeight: () -> Dp,
    private val horizontalPadding: () -> Dp,
    private val leftInset: () -> Dp,
    private val rightInset: () -> Dp,
) {
    fun geometry(density: Density, p: Float, size: Size): CardGeometry = with(density) {
        val baseCornerPx = collapsedCardCornerPx(baseShape, size, collapsedHeight().toPx(),
            horizontalPadding().toPx(), leftInset().toPx(), rightInset().toPx(), this)
        computeCardGeometry(
            p = p,
            size = size,
            collapsedHeightPx = collapsedHeight().toPx(),
            horizontalPaddingPx = horizontalPadding().toPx(),
            baseCornerPx = baseCornerPx,
            corner28Px = 28.dp.toPx(),
            startInsetPx = leftInset().toPx(),
            endInsetPx = rightInset().toPx(),
        )
    }

    fun expandedClip(density: Density, progress: Float, size: Size): Shape = with(density) {
        val height = collapsedHeight().toPx()
        val padding = horizontalPadding().toPx()
        val left = leftInset().toPx()
        val right = rightInset().toPx()
        val corner = collapsedCardCornerPx(baseShape, size, height, padding, left, right, this)
        CardClipShape(computeCardGeometry(progress.coerceIn(0f, 1f), size,
            height, padding, corner, 28.dp.toPx(), left, right))
    }
}

private fun Modifier.sheetPlacement(
    state: PlayerSheetState,
    verticalOffset: () -> Dp,
    collapsedHeight: () -> Dp,
    bottomPadding: () -> Dp,
    topPadding: (() -> Dp)?,
    animatedPlacement: (Float) -> Float,
    anchoredAtTop: Boolean,
    dismissTravel: DismissTravel,
): Modifier = graphicsLayer {
    val offset = verticalOffset().toPx()
    val height = collapsedHeight().toPx()
    val collapsedY = sheetTranslationY(
        progress = 0f,
        parentHeightPx = size.height,
        collapsedHeightPx = height,
        bottomPaddingPx = bottomPadding().toPx(),
        topPaddingPx = topPadding?.invoke()?.toPx(),
    )
    // Deployment stays finger-driven; only the collapsed anchor changes with navigation.
    val placedY = animatedPlacement(collapsedY + offset)
    val edgeTravel = miniPlayerDismissOffset(
        dismissProgress = 1f,
        collapsedYPx = placedY,
        parentHeightPx = size.height,
        collapsedHeightPx = height,
        anchoredAtTop = anchoredAtTop,
    )
    val anchorTravel = (state.collapsedBound - state.dismissedBound).toPx()
    dismissTravel.scale = if (anchorTravel > 0f) abs(edgeTravel) / anchorTravel else 1f
    val dismissOffset = edgeTravel * state.dismissProgress
    translationY = (placedY - offset) * (1f - state.progress.coerceIn(0f, 1f)) +
        offset + dismissOffset
}

private fun Modifier.sheetGestures(
    state: PlayerSheetState,
    isExpandable: Boolean,
    disableDismiss: Boolean,
    anchoredAtTop: Boolean,
    dismissTravel: DismissTravel,
    onDismiss: (() -> Unit)?,
    onDismissBlocked: (() -> Unit)?,
): Modifier = pointerInput(state, isExpandable, disableDismiss, anchoredAtTop) {
    if (!isExpandable) return@pointerInput
    val velocityTracker = VelocityTracker()

    detectMostlyVerticalDragGestures(
        onVerticalDrag = { change, dragAmount ->
            velocityTracker.addPointerInputChange(change)
            state.dispatchRawDelta(
                sheetAnchorDelta(
                    sheetDragDelta(dragAmount, anchoredAtTop),
                    (state.collapsedBound - state.value).toPx(),
                    dismissTravel.scale,
                )
            )
        },
        onDragAbort = {
            velocityTracker.resetTracking()
        },
        onDragCancel = {
            velocityTracker.resetTracking()
            state.snapTo(state.collapsedBound)
        },
        onDragEnd = { aborted ->
            // A gesture that ended sideways must not fling with the velocity of the
            // vertical phase that preceded it: settle with a zero velocity instead.
            val velocity = if (aborted) 0f else sheetFlingVelocity(velocityTracker.calculateVelocity().y, anchoredAtTop)
            velocityTracker.resetTracking()
            // A dismiss attempt that is disabled (e.g. the Listen Together guest lock)
            // is a blocked attempt, not a silent spring-back: report it.
            if (disableDismiss && onDismiss != null && flingWouldDismiss(state, velocity)) {
                onDismissBlocked?.invoke()
            }
            state.performFling(velocity, if (!disableDismiss) onDismiss else null)
        }
    )
}

private fun sheetDimension(provider: (() -> Dp)?, fallback: Dp): () -> Dp =
    { (provider?.invoke() ?: fallback).coerceAtLeast(0.dp) }

private fun Modifier.sheetBackground(
    state: PlayerSheetState,
    miniPlayerGlass: Boolean,
    card: SheetCardGeometry,
    miniPlayerColor: Color,
): Modifier = drawBehind {
    if (miniPlayerGlass) return@drawBehind
    val p = state.progress.coerceIn(0f, 1f)
    if (shouldDrawCardBackground(p)) {
        val geometry = card.geometry(this, p, size)
        // The card keeps the mini-player background color throughout
        // the deploy animation instead of lerping toward the player color.
        drawRoundRect(
            color = miniPlayerColor,
            topLeft = Offset(geometry.left, 0f),
            size = Size(geometry.width, geometry.height),
            cornerRadius = CornerRadius(geometry.cornerPx, geometry.cornerPx)
        )
    }
}

@Composable
private fun ExpandedSheetContent(
    state: PlayerSheetState,
    card: SheetCardGeometry,
    content: @Composable BoxScope.() -> Unit,
) {
    // The transparent layer records dirty content while collapsed, so opening does
    // not have to build the first display list at the visible fade threshold.
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val progress = state.progress
                val fraction = playerContentFade(progress)
                alpha = fraction
                clip = progress >= .3f && fraction > .01f
                if (clip) {
                    shape = card.expandedClip(this, progress, size)
                }
            },
        content = content
    )
}
