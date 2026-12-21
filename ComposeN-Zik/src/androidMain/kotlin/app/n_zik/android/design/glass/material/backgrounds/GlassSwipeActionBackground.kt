package app.n_zik.android.design.glass.material.backgrounds

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.queue.LocalNativeQueueRows
import app.n_zik.android.design.glass.queue.LocalQueueRowBackdrop
import app.n_zik.android.design.glass.queue.glassQueueUnderlayBackdrop
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour

/** Lets rows embedded in a card expose that card while preserving their swipe action film. */
internal val LocalSwipeRestingBackground = staticCompositionLocalOf<Color?> { null }
internal val LocalSwipeMovingContent = staticCompositionLocalOf { false }

@Composable
internal fun swipeRevealOpacity(active: Boolean): Float = animateFloatAsState(
    targetValue = if (active) 1f else 0f,
    animationSpec = tween(140),
    label = "swipe background",
).value

/** Keep the glyph on its original side while the shared layer fades out. */
@Composable
internal fun rememberSwipeDirection(offset: Float, opacity: Float): Int {
    val last = remember { mutableIntStateOf(0) }
    val direction = when {
        !offset.isFinite() || offset == 0f -> 0
        offset > 0f -> 1
        else -> -1
    }
    SideEffect { if (direction != 0) last.intValue = direction }
    return when {
        opacity <= 0f -> 0
        direction != 0 -> direction
        else -> last.intValue
    }
}

/** Paints the existing swipe reveal without participating in its pointer handling. */
@Composable
fun Modifier.glassSwipeActionBackground(
    originalColor: Color,
    shape: Shape,
    isRevealed: Boolean,
    settings: GlassSettings = rememberGlassSettings(),
    area: GlassArea = GlassArea.ActionButtons,
    backdrop: Backdrop? = null,
    backdropColor: Color = colorPalette().background0,
    baseColor: Color = originalColor,
    revealOpacity: Float = 1f,
): Modifier {
    // The sibling foreground row samples the exported background and its action glyph.
    val surface = glassQueueUnderlayBackdrop(Any())
    val restingColor = LocalSwipeRestingBackground.current ?: baseColor
    val revealColor = if (revealOpacity == 1f) originalColor else lerp(restingColor, originalColor, revealOpacity)
    val queueBackdrop = LocalQueueRowBackdrop.current
    // Transparent row content exposes this layer even when no swipe is in progress.
    if (!isRevealed) return surface.background(restingColor)
    val nativeRow = LocalNativeQueueRows.current && queueBackdrop == null
    if (nativeRow || (!settings.usesGlassMaterial(area) && !settings.usesGlassContour(area))) {
        val native = surface.background(revealColor)
        return if (revealOpacity == 1f) native else native.graphicsLayer { alpha = revealOpacity }
    }
    // Fade the complete optical layer, including the sampled image, rim and glyph.
    val layer = (if (revealOpacity == 1f) surface else surface.background(restingColor, shape))
        .graphicsLayer { alpha = revealOpacity }
    if (!settings.usesGlassMaterial(area)) {
        return layer.background(originalColor, shape).glassAreaContour(settings, area, shape)
    }
    // List reveals belong to the page capture: never sample that containing capture.
    // Chrome callers may explicitly supply the page capture when they are its siblings.
    val drawBackground: DrawScope.() -> Unit = remember(backdropColor) {
        { drawRect(backdropColor) }
    }
    val independentBackdrop = rememberCanvasBackdrop(drawBackground)
    return layer.glassMaterial(
        settings = settings.forArea(area),
        shape = shape,
        ownBackdrop = backdrop ?: queueBackdrop ?: LocalGlassContainerBackdrop.current ?: independentBackdrop,
        filmColor = originalColor,
        drawShadow = false,
    )
}
