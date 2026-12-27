package app.n_zik.android.design.styling

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import app.n_zik.android.design.menu.sheet.straightBottomMenuShape
import app.n_zik.android.design.theme.LocalNativeSurfaceMix
import app.n_zik.android.design.theme.LocalPaletteFadeTarget
import app.n_zik.android.design.theme.NativeSurfaceMix
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.rememberPreference

@Composable
fun typography() = LocalAppearance.current.typography

@Composable
@ReadOnlyComposable
fun colorPalette() = LocalAppearance.current.colorPalette

// Both palette fades animate color only. Shape readers need the target once, not every frame.
@Composable
private fun shapeAppearance() = LocalPaletteFadeTarget.current ?: LocalAppearance.current

@Composable
fun thumbnailShape() = shapeAppearance().thumbnailShape

@Composable
fun artistThumbnailShape() = shapeAppearance().artistThumbnailShape

@Composable
fun uiRoundnessShape() = shapeAppearance().uiRoundnessShape

@Composable
fun exactUiRoundnessShape(): Shape {
    val shape = uiRoundnessShape()
    return if (shape is RoundedCornerShape) {
        val size = shape.topStart
        if (size is BoundedCornerSize) {
            RoundedCornerShape(size.dp)
        } else {
            shape
        }
    } else {
        shape
    }
}

@Composable
fun gridMenuShape(): Shape {
    val shape = uiRoundnessShape()
    return if (shape is RoundedCornerShape) {
        val size = shape.topStart
        if (size is BoundedCornerSize) {
            RoundedCornerShape(BoundedCornerSize(size.dp, 0.15f))
        } else {
            shape
        }
    } else {
        shape
    }
}

@Composable
fun searchBubbleShape(): Shape {
    val shape = uiRoundnessShape()
    return if (shape is RoundedCornerShape) {
        val size = shape.topStart
        // 0.5f caps corners at 50% of the smallest dimension, so large global radii render as full circles
        if (size is BoundedCornerSize) {
            RoundedCornerShape(BoundedCornerSize(size.dp, 0.5f))
        } else {
            shape
        }
    } else {
        shape
    }
}

@Composable
fun topUiRoundnessShape(): Shape = straightBottomMenuShape(shapeAppearance().uiRoundnessShape)

/** Resolve native fills before Glass applies its own material and opacity. */
internal fun nativeSurfaceColor(
    base: Color,
    mode: ColorPaletteMode,
    blackPalette: Boolean,
    recessed: Boolean = false,
    navigation: Boolean = false,
): Color = when {
    mode == ColorPaletteMode.PureBlack -> if (navigation) Color.Black.copy(alpha = .90f) else Color.Black
    mode == ColorPaletteMode.PitchBlack || blackPalette -> when {
        navigation -> Color(0xFF1A1A1A).copy(alpha = .90f)
        recessed -> Color(0xFF101010)
        else -> Color(0xFF1A1A1A)
    }
    else -> base
}

/** Preference identity survives local palette copies used for foreground contrast. */
internal fun hasBlackPaletteSurfaces(name: ColorPaletteName, palette: ColorPalette): Boolean =
    name == ColorPaletteName.PureBlack || name == ColorPaletteName.ModernBlack ||
        palette === PureBlackColorPalette || palette === ModernBlackColorPalette

internal fun nativeSurfaceMix(mode: ColorPaletteMode, name: ColorPaletteName, palette: ColorPalette): NativeSurfaceMix {
    val namedBlack = name == ColorPaletteName.PureBlack || name == ColorPaletteName.ModernBlack
    val pure = mode == ColorPaletteMode.PureBlack
    val pitch = !pure && (mode == ColorPaletteMode.PitchBlack || hasBlackPaletteSurfaces(name, palette))
    return NativeSurfaceMix(
        pitchBlack = if (pitch) 1f else 0f,
        pureBlack = if (pure) 1f else 0f,
        miniPlayerBlack = if (namedBlack) 1f else 0f,
        dynamicTransportAccent = if (name == ColorPaletteName.Dynamic &&
            (mode == ColorPaletteMode.PitchBlack || pure)) 1f else 0f,
        lyricsBlackInk = if (name == ColorPaletteName.PureBlack) 1f else 0f,
    )
}

@Composable
private fun nativeSurface(base: Color, recessed: Boolean = false, navigation: Boolean = false): Color {
    LocalNativeSurfaceMix.current?.let { mix ->
        return mix.color(base,
            nativeSurfaceColor(base, ColorPaletteMode.PitchBlack, false, recessed, navigation),
            nativeSurfaceColor(base, ColorPaletteMode.PureBlack, false, recessed, navigation))
    }
    val mode = rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark).value
    val palette = colorPalette()
    val name = rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic).value
    return nativeSurfaceColor(
        base, mode, hasBlackPaletteSurfaces(name, palette),
        recessed, navigation,
    )
}

/** Native raised surface, preserving each mode's coverage policy. */
@Composable
fun surfaceColor(base: Color): Color = nativeSurface(base)

/** Native navigation coverage; Glass retains ownership of its own opacity. */
@Composable
fun navigationSurfaceColor(floating: Boolean = false): Color {
    val base = colorPalette().background1
    val fill = if (floating) base.copy(alpha = minOf(base.alpha, .95f)) else base
    return nativeSurface(fill, navigation = true)
}

/** Native content surface within raised menus and dialogs. */
@Composable
fun recessedSurfaceColor(base: Color): Color = nativeSurface(base, recessed = true)

/** Black modes and named black palettes share accent foreground and floating coverage rules. */
@Composable
fun isPitchBlackSurface(): Boolean {
    val mode = rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark).value
    val name = rememberPreference(colorPaletteNameKey, ColorPaletteName.Dynamic).value
    return hasBlackPaletteSurfaces(name, colorPalette()) ||
        mode == ColorPaletteMode.PitchBlack || mode == ColorPaletteMode.PureBlack
}
