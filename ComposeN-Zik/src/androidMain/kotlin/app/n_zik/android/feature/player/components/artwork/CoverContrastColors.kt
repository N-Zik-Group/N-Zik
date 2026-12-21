package app.n_zik.android.feature.player.components.artwork

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp

import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.material.surfaces.IconContrast
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.material.surfaces.measuredPlayerTextForeground
import app.n_zik.android.design.glass.material.surfaces.playerControlGlyphColor
import app.n_zik.android.design.glass.material.surfaces.playerForegroundOnSharedFrame
import app.n_zik.android.design.glass.material.surfaces.surfaceNeutralForeground
import app.n_zik.android.design.glass.material.surfaces.surfaceSourcePalette
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.theme.LocalPaletteDarkness
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.styling.ColorPalette

/** Outline against the effective tone of the displayed palette. */
// @PublishedApi: called from the public inline `SelectorArtistsDialog` (legacy themed Dialog.kt)
@PublishedApi
internal fun textOutlineColor(effectiveIsDark: Boolean, alpha: Float): Color =
    if (effectiveIsDark) Color.Black.copy(alpha = alpha) else Color.White.copy(alpha = alpha)

/** Keep monochrome transport controls legible on light artwork. */
internal fun monochromeControlsColor(palette: ColorPalette): Color = palette.text

/** Base ink for the dimmed placeholder. */
internal fun placeholderCompositeBase(effectiveIsDark: Boolean): Color =
    if (effectiveIsDark) Color.White else Color.Black

/** Resolve the placeholder from the shared displayed palette fraction, including retargets. */
@Composable
internal fun playerPlaceholderCompositeBase(effectiveIsDark: Boolean): Color =
    placeholderCompositeBase(LocalPaletteDarkness.current ?: if (effectiveIsDark) 1f else 0f)

internal fun placeholderCompositeBase(darkness: Float): Color =
    lerp(Color.Black, Color.White, darkness.coerceIn(0f, 1f))

/** The halo follows the displayed ink rather than thresholding an interpolated color. */
internal fun opposingTextOutlineColor(foreground: Color, alpha: Float): Color {
    val lightness = (foreground.red + foreground.green + foreground.blue) / 3f
    return lerp(Color.White, Color.Black, lightness.coerceIn(0f, 1f)).copy(alpha = alpha)
}

/** Restore the luminance cap lost when rebuilding a dynamic palette from its accent. */
internal fun ColorPalette.m3eRecapRestoredDynamicPalette(
    colorPaletteName: ColorPaletteName,
    themeIsDark: Boolean,
): ColorPalette {
    if (colorPaletteName != ColorPaletteName.Dynamic) return this
    return m3eCapAchromaticBackgrounds(themeIsDark, isDark)
}

@Composable
internal fun playerTransportGlyph(
    color: Color,
    settings: GlassSettings,
    nativePlate: Color = Color.Transparent,
    hasGlassPlate: Boolean = true,
    minimum: Float = IconContrast,
    enabled: Boolean = true,
): Color = playerControlGlyphColor(color, playerTransportPlate(settings, nativePlate, hasGlassPlate), minimum, enabled)

@Composable
internal fun playerTransportPlate(
    settings: GlassSettings,
    nativePlate: Color,
    hasGlassPlate: Boolean = true,
): Color {
    val transport = settings.inScope(GlassScope.PlayerTransport)
    return if (hasGlassPlate && transport.usesGlassMaterial(GlassArea.ActionButtons))
        glassFilmColor(transport.forArea(GlassArea.ActionButtons), role = nativePlate, menu = false) else nativePlate
}

/** Missing links keep their affordance while readable track text follows its own artwork stripe. */
@Composable
internal fun playerTrackLabelColor(linkAvailable: Boolean, measuredSurface: Color?): Color {
    val palette = if (measuredSurface != null) surfaceSourcePalette() else colorPalette()
    val preferred = if (linkAvailable) palette.text else palette.textDisabled.copy(alpha = .35f)
        .compositeOver(playerPlaceholderCompositeBase(palette.isDark))
    return if (measuredSurface == null) preferred else playerForegroundOnSharedFrame(
        preferred, measuredPlayerTextForeground(preferred, measuredSurface), measuredSurface, TextContrast,
    )
}

@Composable
internal fun playerTextOutlineColor(effectiveIsDark: Boolean, alpha: Float): Color {
    val darkness = LocalPaletteDarkness.current ?: if (effectiveIsDark) 1f else 0f
    return opposingTextOutlineColor(surfaceNeutralForeground(placeholderCompositeBase(darkness)), alpha)
}
