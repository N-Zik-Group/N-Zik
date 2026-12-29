// Backdrop catalog, Apache-2.0: https://github.com/Kyant0/AndroidLiquidGlass
// Source commit b18eb0ff12c616546a68c72e7d0097f1ab286c87; see LICENSE-backdrop.txt.
// Adapted from Square LiquidBottomTabs at 4cde83d, GPL-3.0; see NOTICE-square.txt.
package app.n_zik.android.app.navigation.nav

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.launch

import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.backdrop.drawing.drawBackdrop
import app.n_zik.android.design.glass.backdrop.effects.blur
import app.n_zik.android.design.glass.backdrop.effects.colorControls
import app.n_zik.android.design.glass.backdrop.effects.lens
import app.n_zik.android.design.glass.backdrop.highlight.Highlight
import app.n_zik.android.design.glass.backdrop.shaders.BackdropEffectScope
import app.n_zik.android.design.glass.backdrop.shadow.InnerShadow
import app.n_zik.android.design.glass.backdrop.shadow.Shadow
import app.n_zik.android.design.glass.feedback.InteractiveHighlight
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.glassSaturation
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassRenderer
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.dispersionAmount
import app.n_zik.android.design.glass.policy.drawGlassOptics
import app.n_zik.android.design.glass.policy.glassOpticsProgress
import app.n_zik.android.design.glass.policy.glassRenderer
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.navigationSurfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.paletteDarkness

internal val LocalGlassTabReplica = staticCompositionLocalOf { false }
internal val LocalGlassNavigationSurface = staticCompositionLocalOf<Color?> { null }
internal val LocalGlassNavigationSelectedSurface = staticCompositionLocalOf<Color?> { null }
internal val LocalGlassTabScale = staticCompositionLocalOf { { 1f } }

internal val GlassNavigationBarHeight = 64.dp
internal val GlassNavigationPlayerGap = 18.dp

internal data class GlassTabOptics(val blurDp: Float, val saturation: Float, val depthDp: Float, val amountDp: Float)

/** Press motion modulates the user's material, including a fully clear/no-refraction endpoint. */
internal fun glassTabOptics(settings: GlassSettings, pressProgress: Float, opticsProgress: Float): GlassTabOptics {
    val press = pressProgress.coerceIn(0f, 1f)
    val optics = opticsProgress.coerceIn(0f, 1f)
    return GlassTabOptics(settings.blur * (1f - press) * optics,
        1f + (glassSaturation(settings.vibrancy) - 1f) * optics,
        settings.depth * 48f * press * optics, settings.amount * 48f * press * optics)
}

/** Converts a physical drag into a bounded tab position, including RTL and empty layouts. */
internal fun glassDraggedTab(position: Float, delta: Float, extent: Float, count: Int, reverse: Boolean): Float {
    if (count < 1 || extent <= 0f || !delta.isFinite()) return position
    val step = extent / count
    return (position + delta / step * if (reverse) -1f else 1f).coerceIn(0f, (count - 1).toFloat())
}

internal fun glassSettledTab(position: Float, count: Int): Int =
    if (count < 1 || !position.isFinite()) 0 else position.roundToInt().coerceIn(0, count - 1)

/** The source selector grows along travel and compresses across it as velocity increases. */
internal fun glassTabStretch(scale: Float, velocity: Float, alongTravel: Boolean): Float =
    if (alongTravel) scale / (1f - (velocity / 10f * 0.75f).coerceIn(-0.2f, 0.2f))
    else scale * (1f - (velocity / 10f * 0.25f).coerceIn(-0.2f, 0.2f))

/** Active Square tab control, retaining NZik's actions, vertical rail and reduced-motion policy. */
@Composable
internal fun GlassNavigationTabs(
    selectedIndex: Int,
    indices: List<Int>,
    onTabChanged: (Int) -> Unit,
    settings: GlassSettings,
    vertical: Boolean,
    modifier: Modifier = Modifier,
    drawContainer: Boolean = true,
    externalSurfaceBackdrop: Backdrop? = null,
    containerShape: Shape? = null,
    dragSelectedTab: Boolean = true,
    containerFilm: Color? = null,
    contentInset: Dp = 4.dp,
    allowIndicatorOverflow: Boolean = false,
    content: @Composable () -> Unit,
) {
    if (indices.isEmpty()) return
    val count = indices.size
    val selected = indices.indexOf(selectedIndex).coerceAtLeast(0)
    val density = LocalDensity.current
    val inset = with(density) { contentInset.roundToPx() }
    if (!settings.usesGlassMaterial(GlassArea.Nav)) {
        NativeTabSurface(modifier, containerShape, drawContainer, settings, vertical, inset, content)
        return
    }
    val reverse = !vertical && LocalLayoutDirection.current == LayoutDirection.Rtl
    val motion = isGlassMotionAllowed()
    val travel = rememberTabMotion(selected, indices, onTabChanged, vertical, reverse, motion, inset)
    val animation = travel.animation
    val panelOffset by travel.offset
    val renderer = glassRenderer(settings)
    val opticsProgress = glassOpticsProgress()
    val optical = opticalTabs(renderer, opticsProgress)
    val tabsBackdrop = rememberLayerBackdrop()
    val ownSurfaceBackdrop = rememberLayerBackdrop()
    val surfaceBackdrop = externalSurfaceBackdrop ?: ownSurfaceBackdrop
    val shape = uiRoundnessShape()
    val panelShape = containerShape ?: shape
    val originalFilm = containerFilm ?: navigationSurfaceColor()
    val wash = lerpColor(Color.White, Color.Black, paletteDarkness())
        .copy(alpha = settings.indicatorOpacity.coerceIn(0f, 1f))
    val foregroundSurface = effectiveSurfaceColor(surfaceBackdropColor(),
        glassFilmColor(settings, originalFilm, menu = false))
    val foregroundContent: @Composable () -> Unit = {
        // Match the selector's draw order, including the backdrop crossfade and press shading.
        val press = animation.pressProgress
        val selectedSurface = if (optical) {
            val behind = wash.copy(alpha = wash.alpha * (1f - opticsProgress)).compositeOver(foregroundSurface)
            val sampled = foregroundSurface.copy(alpha = opticsProgress).compositeOver(behind)
            val washed = wash.copy(alpha = wash.alpha * (1f - press) * opticsProgress).compositeOver(sampled)
            Color.Black.copy(alpha = .03f * press * opticsProgress).compositeOver(washed)
        } else wash.compositeOver(foregroundSurface)
        CompositionLocalProvider(LocalGlassNavigationSurface provides foregroundSurface,
            LocalGlassNavigationSelectedSurface provides selectedSurface, content = content)
    }
    val panelTranslation = Modifier.graphicsLayer {
        if (vertical) translationY = panelOffset else translationX = panelOffset
    }
    val slotLens: BackdropEffectScope.() -> Unit = {
        if (renderer == GlassRenderer.Refraction) {
            val configured = glassTabOptics(settings, animation.pressProgress, opticsProgress)
            val reach = size.minDimension * .45f
            lens(configured.depthDp.dp.toPx().coerceAtMost(reach), configured.amountDp.dp.toPx().coerceAtMost(reach),
                depthEffect = settings.depthEffect, dispersion = settings.dispersionAmount())
        }
    }
    Box(modifier.onSizeChanged {
        travel.extent.floatValue = (if (vertical) it.height else it.width).toFloat()
    }) {
        if (drawContainer) TabPanel(
            panelTranslation, ownSurfaceBackdrop, settings, panelShape, originalFilm, vertical, travel,
        )
        GlassTabLayout(
            vertical, inset,
            // Departing glyphs may outlive a shrinking tab strip; the material keeps its own clip.
            panelTranslation.fillMaxSize(),
            foregroundContent,
        )
        if (optical) {
            CompositionLocalProvider(
                LocalGlassTabReplica provides true,
                LocalGlassTabScale provides { lerp(1f, 1.2f, animation.pressProgress) },
            ) {
                GlassTabLayout(
                    vertical, inset,
                    Modifier.fillMaxSize().clearAndSetSemantics {}.alpha(0f)
                        .layerBackdrop(tabsBackdrop).then(panelTranslation),
                    foregroundContent,
                )
            }
        }
        DrawTabIndicator(
            TabIndicator(settings, optical, opticsProgress, wash, shape, surfaceBackdrop, tabsBackdrop, slotLens),
            travel, count, vertical, reverse, inset, dragSelectedTab, allowIndicatorOverflow,
        )
    }
}

private class TabMotion(
    val extent: MutableFloatState,
    val offset: State<Float>,
    val animation: GlassTabDragAnimation,
    val highlight: InteractiveHighlight,
)

private class TabIndicator(
    val settings: GlassSettings,
    val optical: Boolean,
    val opticsProgress: Float,
    val wash: Color,
    val shape: Shape,
    val surfaceBackdrop: Backdrop,
    val tabsBackdrop: Backdrop,
    val slotLens: BackdropEffectScope.() -> Unit,
)

private suspend fun Animatable<Float, AnimationVector1D>.resetPanelOffset(motion: Boolean) {
    if (motion) animateTo(0f, spring(1f, 300f, 0.5f))
    else snapTo(0f)
}

@Composable
private fun rememberTabMotion(
    selected: Int,
    indices: List<Int>,
    onTabChanged: (Int) -> Unit,
    vertical: Boolean,
    reverse: Boolean,
    motion: Boolean,
    inset: Int,
): TabMotion {
    val count = indices.size
    val currentSelected by rememberUpdatedState(selected)
    val currentIndices by rememberUpdatedState(indices)
    val currentCallback by rememberUpdatedState(onTabChanged)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val extent = remember { mutableFloatStateOf(0f) }
    val offsetAnimation = remember { Animatable(0f) }
    val panelOffset = remember(density, motion) {
        derivedStateOf {
            if (!motion || extent.floatValue <= 0f) 0f else {
                val fraction = (offsetAnimation.value / extent.floatValue).coerceIn(-1f, 1f)
                with(density) { 4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction)) }
            }
        }
    }
    val animation = remember(scope, count, vertical, reverse, motion, inset) {
        GlassTabDragAnimation(
            animationScope = scope,
            motionAllowed = motion,
            initialValue = selected.toFloat(),
            valueRange = 0f..(count - 1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            onDragStarted = {},
            onDragStopped = {
                val target = glassSettledTab(targetValue, count)
                animateToValue(target.toFloat())
                if (target != currentSelected) currentCallback(currentIndices[target])
                scope.launch { offsetAnimation.resetPanelOffset(motion) }
            },
            onDragCancelled = {
                // A consumed/cancelled pointer is not a selection commit.
                updateValue(currentSelected.toFloat())
                scope.launch { offsetAnimation.resetPanelOffset(motion) }
            },
            onDrag = { _, amount ->
                val delta = if (vertical) amount.y else amount.x
                updateValue(glassDraggedTab(targetValue, delta, extent.floatValue - 2 * inset, count, reverse))
                if (motion) scope.launch { offsetAnimation.snapTo(offsetAnimation.value + delta) }
            },
        )
    }
    LaunchedEffect(selected, animation) {
        if (animation.targetValue != selected.toFloat()) animation.animateToValue(selected.toFloat())
    }
    val interactiveHighlight = remember(scope, animation, vertical, reverse, inset) {
        InteractiveHighlight(scope) { size, _ ->
            val step = (extent.floatValue - 2 * inset) / count
            val center = (animation.value + 0.5f) * step + panelOffset.value
            if (vertical) Offset(size.width / 2f, center)
            else Offset(if (reverse) size.width - center else center, size.height / 2f)
        }
    }
    return TabMotion(extent, panelOffset, animation, interactiveHighlight)
}

@Composable
private fun BoxScope.DrawTabIndicator(
    indicator: TabIndicator,
    travel: TabMotion,
    count: Int,
    vertical: Boolean,
    reverse: Boolean,
    inset: Int,
    dragSelectedTab: Boolean,
    allowIndicatorOverflow: Boolean,
) {
    val animation = travel.animation
    val interactiveHighlight = travel.highlight
    val slotPlacement = tabSlotPlacement(travel, count, vertical, reverse, inset)
    val slotGrowth = tabSlotGrowth(animation, vertical)
    val overlay = LocalGlassTabIndicatorOverlay.current.takeIf { allowIndicatorOverflow }
    Box(Modifier.matchParentSize().glassTabIndicatorOverflow(overlay) {
        animation.pressProgress != 0f || animation.scaleX != 1f || animation.scaleY != 1f
    }) {
        Box(
            slotPlacement
                .then(if (animation.motionAllowed && dragSelectedTab) interactiveHighlight.gestureModifier else Modifier)
                .then(if (dragSelectedTab) animation.modifier else Modifier)
                .then(slotGrowth)
                .then(indicator.surface(animation)),
        )
        if (indicator.optical) {
            // The lit glyphs are refracted above the wash, as in Square's active component.
            Box(slotPlacement.then(slotGrowth).drawBackdrop(
                backdrop = indicator.tabsBackdrop,
                shape = { indicator.shape },
                effects = indicator.slotLens,
                onDrawBackdrop = { draw -> drawGlassOptics(indicator.opticsProgress, draw) },
                highlight = null,
                shadow = null,
            ))
        }
    }
}

private fun tabSlotPlacement(
    travel: TabMotion,
    count: Int,
    vertical: Boolean,
    reverse: Boolean,
    inset: Int,
): Modifier = Modifier.layout { measurable, constraints ->
    val animation = travel.animation
    val panelOffset by travel.offset
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val inner = ((if (vertical) height else width) - 2 * inset).coerceAtLeast(count)
    val step = inner.toFloat() / count
    val child = measurable.measure(glassTabConstraints(vertical, width, height, inset, step))
    layout(width, height) {
        val physical = if (reverse) count - 1 - animation.value else animation.value
        val position = inset + (physical * step + panelOffset).roundToInt()
        child.place(if (vertical) inset else position, if (vertical) position else inset)
    }
}

private fun tabSlotGrowth(animation: GlassTabDragAnimation, vertical: Boolean): Modifier =
    Modifier.layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val scaleX = glassTabStretch(animation.scaleX, animation.velocity, !vertical)
        val scaleY = glassTabStretch(animation.scaleY, animation.velocity, vertical)
        val expandedWidth = (width * scaleX).roundToInt().coerceAtLeast(1)
        val expandedHeight = (height * scaleY).roundToInt().coerceAtLeast(1)
        val child = measurable.measure(Constraints.fixed(expandedWidth, expandedHeight))
        layout(width, height) {
            child.place((width - expandedWidth) / 2, (height - expandedHeight) / 2)
        }
    }

private fun TabIndicator.surface(animation: GlassTabDragAnimation): Modifier {
    if (!optical) return Modifier.clip(shape).background(wash)
    val rim: (() -> Highlight)? = if (settings.rim > 0f) {
        {
            Highlight.Default.copy(
                alpha = opticsProgress * animation.pressProgress * (settings.rim / .55f).coerceIn(0f, 1f),
            )
        }
    } else null
    return Modifier.drawBackdrop(
        // The parent already contains its film; keep it beneath every press state.
        backdrop = surfaceBackdrop,
        shape = { shape },
        effects = {
            val configured = glassTabOptics(settings, animation.pressProgress, opticsProgress)
            colorControls(saturation = configured.saturation)
            if (configured.blurDp > 0f) blur(configured.blurDp.dp.toPx())
            slotLens()
        },
        highlight = rim,
        shadow = { Shadow(alpha = animation.pressProgress * opticsProgress) },
        innerShadow = {
            InnerShadow(radius = 8.dp * animation.pressProgress, alpha = animation.pressProgress * opticsProgress)
        },
        onDrawBackdrop = { draw -> drawGlassOptics(opticsProgress, draw) },
        onDrawBehind = { drawRect(wash, alpha = 1f - opticsProgress) },
        onDrawSurface = {
            val progress = animation.pressProgress
            drawRect(wash, alpha = (1f - progress) * opticsProgress)
            drawRect(Color.Black.copy(alpha = 0.03f * progress * opticsProgress))
        },
    )
}

@Composable
private fun GlassTabLayout(
    vertical: Boolean,
    inset: Int,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val count = measurables.size.coerceAtLeast(1)
        val inner = ((if (vertical) height else width) - 2 * inset).coerceAtLeast(count)
        val step = inner.toFloat() / count
        val children = measurables.map { measurable ->
            measurable.measure(glassTabConstraints(vertical, width, height, inset, step))
        }
        layout(width, height) {
            children.forEachIndexed { index, child ->
                if (vertical) child.place(inset, inset + (index * step).roundToInt())
                else child.placeRelative(inset + (index * step).roundToInt(), inset)
            }
        }
    }
}

private fun glassTabConstraints(vertical: Boolean, width: Int, height: Int, inset: Int, step: Float) =
    Constraints.fixed(
        if (vertical) (width - 2 * inset).coerceAtLeast(1) else step.roundToInt().coerceAtLeast(1),
        if (vertical) step.roundToInt().coerceAtLeast(1) else (height - 2 * inset).coerceAtLeast(1),
    )

@Composable
private fun NativeTabSurface(
    modifier: Modifier,
    containerShape: Shape?,
    drawContainer: Boolean,
    settings: GlassSettings,
    vertical: Boolean,
    inset: Int,
    content: @Composable () -> Unit,
) {
    val nativeShape = containerShape ?: uiRoundnessShape()
    Box(modifier.then(if (drawContainer) Modifier.background(navigationSurfaceColor(), nativeShape)
        .glassAreaContour(settings, GlassArea.Nav, nativeShape) else Modifier)) {
        GlassTabLayout(vertical, inset, Modifier.fillMaxSize(), content)
    }
}

@Composable
private fun TabPanel(
    panelTranslation: Modifier,
    ownSurfaceBackdrop: LayerBackdrop,
    settings: GlassSettings,
    panelShape: Shape,
    originalFilm: Color,
    vertical: Boolean,
    travel: TabMotion,
) {
    val animation = travel.animation
    // A sibling capture avoids sampling the selector into its own glass.
    Box(
        panelTranslation.fillMaxSize().layerBackdrop(ownSurfaceBackdrop)
            .glassMaterial(
                settings, panelShape, highlightAlpha = .3f, filmColor = originalFilm,
                layerBlock = {
                    val axisExtent = if (vertical) size.height else size.width
                    val scale = lerp(1f, 1f + 16.dp.toPx() / axisExtent.coerceAtLeast(1f), animation.pressProgress)
                    scaleX = scale
                    scaleY = scale
                },
            ).clip(panelShape)
            .then(if (animation.motionAllowed) travel.highlight.modifier else Modifier),
    )
}

@Composable
private fun opticalTabs(renderer: GlassRenderer, opticsProgress: Float): Boolean {
    val backdrop = LocalGlassBackdrop.current
    return opticsProgress > 0f && backdrop != null && renderer != GlassRenderer.Tint
}
