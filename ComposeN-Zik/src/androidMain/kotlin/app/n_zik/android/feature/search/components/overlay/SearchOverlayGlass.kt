package app.n_zik.android.feature.search.components.overlay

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
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.backdrop.drawing.drawPlainBackdrop
import app.n_zik.android.design.glass.feedback.glassButtonFeedback
import app.n_zik.android.design.glass.feedback.glassGlobalIndication
import app.n_zik.android.design.glass.material.surfaces.IconContrast
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.backgrounds.rememberGlassDimmedBackdrop
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape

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
