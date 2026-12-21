package app.n_zik.android.design.glass.material.backgrounds

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.material.capture.rememberInlineGlassBackdrop
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour

/** Inline mood tiles must never sample the page capture containing themselves. */
@Composable
internal fun Modifier.glassMoodCardBackground(
    backgroundColor: Color,
    cardColor: Color,
    shape: Shape,
    settings: GlassSettings = rememberGlassSettings(),
    exportedBackdrop: LayerBackdrop? = null,
): Modifier {
    if (!settings.usesGlassMaterial(GlassArea.MoodCards)) {
        return background(cardColor, shape)
            .glassAreaContour(settings, GlassArea.MoodCards, shape)
    }
    val backdrop = rememberInlineGlassBackdrop(backgroundColor)
    return glassMaterial(
        settings = settings.forArea(GlassArea.MoodCards),
        shape = shape,
        ownBackdrop = backdrop,
        highlightAlpha = .3f,
        drawShadow = false,
        filmColor = cardColor,
        exportedBackdrop = exportedBackdrop,
    )
}
