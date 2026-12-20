package app.n_zik.android.components.glass.artwork

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.policy.glassContentCaptureEnabled
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial

/** Exports only the existing artwork, never its sibling title or glass controls. */
@Composable
fun GlassArtworkBackdrop(
    hasArtwork: Boolean,
    settings: GlassSettings = rememberGlassSettings(),
    content: @Composable (artworkModifier: Modifier) -> Unit,
) {
    if (!settings.usesGlassMaterial(GlassArea.ActionButtons) || !glassContentCaptureEnabled(settings)) {
        content(Modifier)
        return
    }
    val background = colorPalette().background0
    val drawArtwork: ContentDrawScope.() -> Unit = remember(background) {
        {
            // Faded artwork reveals the same opaque page color as the visible image.
            drawRect(background)
            drawContent()
        }
    }
    val artwork = rememberLayerBackdrop(onDraw = drawArtwork)
    val plainPage = rememberCanvasBackdrop { drawRect(background) }
    val source = if (hasArtwork) artwork else plainPage
    CompositionLocalProvider(
        LocalGlassBackdrop provides source,
        LocalGlassContainerBackdrop provides source,
        LocalGlassMaterialSource provides source,
    ) {
        content(if (hasArtwork) Modifier.layerBackdrop(artwork) else Modifier)
    }
}
