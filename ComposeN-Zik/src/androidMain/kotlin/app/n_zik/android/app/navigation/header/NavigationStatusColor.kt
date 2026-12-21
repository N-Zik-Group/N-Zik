package app.n_zik.android.app.navigation.header

import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.glass.material.glassNativeSurfaceTint
import app.n_zik.android.design.styling.navigationSurfaceColor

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
