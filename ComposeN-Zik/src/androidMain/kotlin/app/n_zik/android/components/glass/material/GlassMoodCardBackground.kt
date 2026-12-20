package app.n_zik.android.components.glass.material

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.components.glass.policy.forArea
import app.n_zik.android.components.glass.material.capture.rememberInlineGlassBackdrop
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial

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
