package app.n_zik.android.design.glass.material.backgrounds

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.material.capture.rememberInlineGlassBackdrop
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.glass.material.glassMaterial

/** Uses the navigation material, with a safe independent backdrop for inline cards. */
@Composable
internal fun Modifier.glassSettingsCardBackground(
    backgroundColor: Color,
    cardColor: Color,
    shape: Shape,
    settings: GlassSettings,
    exportedBackdrop: LayerBackdrop? = null,
    sourceBackdrop: Backdrop? = null,
): Modifier {
    if (!settings.usesGlassMaterial(GlassArea.SettingsCards)) return this
    val backdrop = sourceBackdrop ?: rememberInlineGlassBackdrop(backgroundColor)
    return glassMaterial(
        settings = settings.forArea(GlassArea.SettingsCards),
        shape = shape,
        ownBackdrop = backdrop,
        highlightAlpha = .3f,
        // Keep the lens/highlight at the card's own bounds, without a second shadow plate.
        drawShadow = false,
        exportedBackdrop = exportedBackdrop,
        // The original themed fill also carries the existing search highlight.
        filmColor = cardColor,
    )
}
