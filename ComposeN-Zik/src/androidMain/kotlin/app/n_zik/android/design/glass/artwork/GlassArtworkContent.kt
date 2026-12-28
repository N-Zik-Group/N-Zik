package app.n_zik.android.design.glass.artwork

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.glassArtworkDarkness
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.material.surfaces.IconContrast
import app.n_zik.android.design.glass.material.surfaces.LocalGlassInkDarkness
import app.n_zik.android.design.glass.material.surfaces.LocalNeutralForegroundAmount
import app.n_zik.android.design.glass.material.surfaces.LocalNeutralForegroundOverride
import app.n_zik.android.design.glass.material.surfaces.LocalNeutralForegroundSurface
import app.n_zik.android.design.glass.material.surfaces.LocalNeutralForegroundTransition
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.glassSurfaceTint
import app.n_zik.android.design.theme.withColor
import app.n_zik.android.design.styling.LocalAppearance

/** Scope readable foreground roles to a real Artwork Glass surface, preserving its native theme. */
@Composable
internal fun GlassArtworkContent(
    settings: GlassSettings,
    active: Boolean = true,
    surface: Color? = null,
    content: @Composable () -> Unit,
) {
    val appearance = LocalAppearance.current
    val enabled = active && settings.enabled
    val paneDarkness = if (enabled) glassSurfaceDarkness(settings) else null
    if (surface != null) {
        // A concrete plate owns its ink independently of a surrounding player transition.
        CompositionLocalProvider(
            LocalNeutralForegroundTransition provides null,
            LocalNeutralForegroundOverride provides null,
            LocalNeutralForegroundSurface provides null,
            LocalNeutralForegroundAmount provides 1f,
        ) {
            SurfaceForegroundContent(surface, glassInkDarkness = paneDarkness, content = content)
        }
        return
    }
    val darkness = if (enabled) glassArtworkDarkness(settings) else 0f
    val forced = darkness > 0f
    val palette = appearance.colorPalette
    val artworkSurface = if (forced) glassSurfaceTint(settings) else Color.Transparent
    fun neutralRole(original: Color): Color {
        val corrected = glassPaneForeground(original, artworkSurface, IconContrast, paneDarkness ?: darkness)
        return if (darkness == 1f || original == corrected || !original.isSpecified) corrected
            else lerp(original, corrected, darkness)
    }
    val effective = if (forced) {
        val foregroundPalette = palette.copy(
            text = neutralRole(palette.text),
            textSecondary = neutralRole(palette.textSecondary),
            textDisabled = neutralRole(palette.textDisabled),
            iconButtonPlayer = neutralRole(palette.iconButtonPlayer),
        )
        appearance.copy(
            colorPalette = foregroundPalette,
            typography = appearance.typography.withColor(foregroundPalette.text),
        )
    } else appearance
    val inheritedContent = LocalContentColor.current
    val contentColor = if (forced) neutralRole(inheritedContent) else inheritedContent
    CompositionLocalProvider(
        LocalAppearance provides effective,
        LocalContentColor provides contentColor,
        LocalGlassInkDarkness provides paneDarkness,
        content = content,
    )
}
