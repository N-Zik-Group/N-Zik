package app.n_zik.android.components.navigation

import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.usesGlassMaterial
import app.n_zik.android.components.glass.glassNativeSurfaceTint
import app.n_zik.android.navigationSurfaceColor

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
internal fun navigationStatusColor(settings: GlassSettings): Color {
    val base = navigationSurfaceColor()
    if (!settings.usesGlassMaterial(GlassArea.Nav)) return base
    // The Glass film slider owns coverage independently of native navigation alpha.
    val tinted = glassNativeSurfaceTint(settings, base.copy(alpha = 1f))
    return tinted.copy(alpha = tinted.alpha * settings.film.coerceIn(0f, 1f))
}
