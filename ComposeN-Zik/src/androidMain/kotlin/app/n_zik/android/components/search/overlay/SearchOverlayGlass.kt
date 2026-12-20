package app.n_zik.android.components.search.overlay

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.backdrop.drawPlainBackdrop
import app.n_zik.android.components.glass.feedback.glassButtonFeedback
import app.n_zik.android.components.glass.feedback.glassGlobalIndication
import app.n_zik.android.components.glass.material.IconContrast
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.material.TextContrast
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.components.glass.material.effectiveSurfaceColor
import app.n_zik.android.components.glass.material.glassAreaContour
import app.n_zik.android.components.glass.material.glassFilmColor
import app.n_zik.android.components.glass.material.glassMaterial
import app.n_zik.android.components.glass.material.glassPaneForeground
import app.n_zik.android.components.glass.material.rememberGlassDimmedBackdrop
import app.n_zik.android.components.glass.material.surfaceBackdropColor
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.forArea
import app.n_zik.android.components.glass.policy.glassSurfaceDarkness
import app.n_zik.android.components.glass.policy.inScope
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassContour
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.uiRoundnessShape

/** Global roundness owns ordinary seats in both modes; the playback circle is intentional. */
internal fun searchOverlayShape(native: Shape, global: Shape): Shape =
    if (native === CircleShape) native else global

/** Uses the nearest visible parent; the result card exports its plate for its own actions. */
@Composable
internal fun rememberSearchOverlayMaterialSource(): Backdrop {
    val fallbackColor = colorPalette().background0
    val fallback = rememberCanvasBackdrop { drawRect(fallbackColor) }
    val page = rememberSearchOverlayPageBackdrop() ?: LocalGlassBackdrop.current ?: fallback
    val dimmed = rememberGlassDimmedBackdrop(page, .85f)
    return LocalGlassMaterialSource.current ?: LocalGlassContainerBackdrop.current ?: dimmed ?: fallback
}

/** Child-free material includes the same black scrim as both recognition overlays. */
@Composable
internal fun Modifier.searchOverlaySurface(
    nativeShape: Shape,
    fill: Color,
    area: GlassArea = GlassArea.ActionButtons,
    nativeBorder: Color? = null,
    exportedBackdrop: LayerBackdrop? = null,
    settings: GlassSettings = rememberGlassSettings().inScope(GlassScope.Search),
): Modifier {
    val shape = searchOverlayShape(nativeShape, uiRoundnessShape())
    val material = settings.usesGlassMaterial(area)
    val backdrop = rememberSearchOverlayMaterialSource()
    val surface = if (material) {
        Modifier.glassMaterial(settings.forArea(area), shape, ownBackdrop = backdrop,
            filmColor = fill, drawShadow = false, exportedBackdrop = exportedBackdrop)
    } else {
        val native = if (exportedBackdrop == null) Modifier.background(fill) else {
            val empty = rememberCanvasBackdrop {}
            Modifier.drawPlainBackdrop(empty, { shape }, {}, exportedBackdrop = exportedBackdrop,
                onDrawSurface = { drawRect(fill) })
        }
        native.glassAreaContour(settings, area, shape)
    }
    val border = if (!material && !settings.usesGlassContour(area) && nativeBorder != null)
        Modifier.border(1.dp, nativeBorder, shape) else Modifier
    return clip(shape).then(surface).then(border)
}

/** A single clickable owns the callback; explicitly absent native indication stays absent. */
@Composable
internal fun Modifier.searchOverlayAction(
    nativeShape: Shape,
    fill: Color,
    nativeIndication: Boolean = true,
    settings: GlassSettings = rememberGlassSettings().inScope(GlassScope.Search),
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val shape = searchOverlayShape(nativeShape, uiRoundnessShape())
    val material = settings.usesGlassMaterial(GlassArea.ActionButtons)
    val feedback = if (material) Modifier.glassButtonFeedback(source, shape,
        drawHighlight = nativeIndication, settings = settings) else Modifier
    return then(feedback).searchOverlaySurface(nativeShape, fill, settings = settings)
        .clickable(interactionSource = source,
            indication = if (material) null else glassGlobalIndication(if (nativeIndication) LocalIndication.current else null),
            onClick = onClick)
}

/** Mirror the material's role film and apply the overlay scrim only to the page source. */
@Composable
internal fun searchOverlaySurfaceColor(
    fill: Color,
    area: GlassArea = GlassArea.ActionButtons,
    settings: GlassSettings = rememberGlassSettings().inScope(GlassScope.Search),
): Color? {
    if (!settings.usesGlassMaterial(area)) return null
    val scrim = if (LocalGlassMaterialSource.current != null || LocalGlassContainerBackdrop.current != null)
        Color.Transparent else Color.Black.copy(alpha = .85f)
    return effectiveSurfaceColor(surfaceBackdropColor(),
        glassFilmColor(settings.forArea(area), fill, menu = false), scrim)
}

/** Explicit labels and glyphs cannot inherit the palette's surface adjustment. */
@Composable
internal fun searchOverlayForegroundColor(
    original: Color,
    fill: Color,
    area: GlassArea = GlassArea.ActionButtons,
    glyph: Boolean = false,
): Color {
    val settings = rememberGlassSettings().inScope(GlassScope.Search)
    val surface = searchOverlaySurfaceColor(fill, area, settings) ?: return original
    return glassPaneForeground(original, surface, if (glyph) IconContrast else TextContrast,
        glassSurfaceDarkness(settings), glyph = glyph)
}
