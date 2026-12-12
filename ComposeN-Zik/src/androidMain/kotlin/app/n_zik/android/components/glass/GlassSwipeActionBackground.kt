package app.n_zik.android.components.glass

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop

/** Lets rows embedded in a card expose that card while preserving their swipe action film. */
internal val LocalSwipeRestingBackground = staticCompositionLocalOf<Color?> { null }
internal val LocalSwipeMovingContent = staticCompositionLocalOf { false }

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
    val revealColor = lerp(restingColor, originalColor, revealOpacity)
    val queueBackdrop = LocalQueueRowBackdrop.current
    if (LocalNativeQueueRows.current && queueBackdrop == null) {
        return surface.background(if (isRevealed) revealColor else restingColor)
    }
    // Transparent row content exposes this layer even when no swipe is in progress.
    if (!isRevealed) return surface.background(restingColor)
    if (!settings.usesGlassMaterial(area)) {
        return surface.background(revealColor).glassAreaContour(settings, area, shape)
    }
    // List reveals belong to the page capture: never sample that containing capture.
    // Chrome callers may explicitly supply the page capture when they are its siblings.
    val drawBackground: DrawScope.() -> Unit = remember(backdropColor) {
        { drawRect(backdropColor) }
    }
    val independentBackdrop = rememberCanvasBackdrop(drawBackground)
    val areaSettings = settings.forArea(area)
    return surface.glassMaterial(
        settings = if (revealOpacity == 1f) areaSettings else areaSettings.copy(
            film = areaSettings.film * revealOpacity,
            blur = areaSettings.blur * revealOpacity,
        ),
        shape = shape,
        ownBackdrop = backdrop ?: queueBackdrop ?: independentBackdrop,
        filmColor = revealColor,
        highlightAlpha = .3f * revealOpacity,
        drawShadow = false,
    )
}
