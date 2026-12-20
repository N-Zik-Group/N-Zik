package app.n_zik.android.components.menu.sheet

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import app.n_zik.android.components.glass.backdrop.backdrops.LayerBackdrop
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.material.glassFilmOpacity
import app.n_zik.android.components.glass.material.glassMaterial
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassRenderer
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.forArea
import app.n_zik.android.components.glass.policy.glassRenderer
import app.n_zik.android.ui.styling.colorPalette

@Composable
private fun canSampleMenuBackdrop(): Boolean {
    val host = LocalGlassMenuHost.current
    return host?.dialogs?.windowRoot === LocalView.current.rootView && LocalGlassBackdrop.current != null
}

@Composable
internal fun menuSheetFilmOpacity(settings: GlassSettings): Float = glassFilmOpacity(
    configured = settings.film,
    overlay = true,
    fallback = !canSampleMenuBackdrop() || glassRenderer(settings) == GlassRenderer.Tint,
    dark = colorPalette().isDark,
)

/** Never samples a graphics layer from a different Android window. */
@Composable
internal fun Modifier.menuSheetMaterial(settings: GlassSettings, shape: Shape, drawFilm: Boolean = true,
    exportedBackdrop: LayerBackdrop? = null): Modifier {
    return glassMaterial(
        settings.forArea(GlassArea.Menus),
        shape,
        separateWindow = !canSampleMenuBackdrop(),
        menu = true,
        drawFilm = drawFilm,
        exportedBackdrop = exportedBackdrop,
    )
}
