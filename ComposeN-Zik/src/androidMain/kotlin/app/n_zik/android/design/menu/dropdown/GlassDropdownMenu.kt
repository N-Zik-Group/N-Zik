package app.n_zik.android.design.menu.dropdown

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.currentCompositionLocalContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.menu.LocalGlassMenuTrigger
import app.n_zik.android.design.glass.overlay.GlassMenuEntry
import app.n_zik.android.design.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.design.glass.overlay.currentGlassOverlayBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.isPitchBlackSurface
import app.n_zik.android.design.theme.LocalNativeSurfaceMix
import app.n_zik.android.design.theme.options.ColorPaletteMode

/** Native black coverage must not replace Glass film or explicitly transparent hosts. */
internal fun dropdownContainerColor(
    original: Color,
    mode: ColorPaletteMode,
    glassEnabled: Boolean,
    blackPalette: Boolean = false,
): Color = when {
    glassEnabled || original.alpha == 0f -> original
    mode == ColorPaletteMode.PureBlack -> Color.Black.copy(alpha = .90f)
    mode == ColorPaletteMode.PitchBlack || blackPalette -> original.copy(alpha = .90f)
    else -> original
}

/** Uses the app overlay when possible; separate windows retain the shared fallback. */
@Composable
fun GlassDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    containerColor: Color,
    shape: Shape,
    modifier: Modifier = Modifier,
    trigger: GlassMenuTriggerState? = LocalGlassMenuTrigger.current,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Floating dropdowns retain their complete perimeter; only attached sheets open below.
    val menuShape = shape
    val settings = rememberGlassSettings()
    val root = LocalView.current.rootView
    val host = LocalGlassMenuHost.current?.takeIf { it.dialogs.windowRoot === root }
    val overlayBackdrop = currentGlassOverlayBackdrop()
    val id = remember { Any() }
    val locals = currentCompositionLocalContext
    val currentContent = rememberUpdatedState(content)
    val currentDismiss = rememberUpdatedState(onDismissRequest)
    var anchor by remember { mutableStateOf<Rect?>(null) }
    val glassEnabled = settings.usesGlassMaterial(GlassArea.Dropdowns)
    val originalContainerColor = dropdownSurfaceColor(containerColor, glassEnabled)
    if (host != null) {
        Box(Modifier.size(0.dp).onGloballyPositioned { coordinates ->
            val parent = coordinates.parentLayoutCoordinates ?: coordinates
            val position = parent.positionInRoot()
            val next = Rect(position.x, position.y, position.x + parent.size.width, position.y + parent.size.height)
            if (anchor != next) anchor = next
        })
        val position = trigger?.bounds?.takeUnless { it == Rect.Zero } ?: anchor
        SideEffect {
            if (expanded && position != null) {
                host.show(GlassMenuEntry(
                    id = id,
                    anchor = position,
                    settings = settings.forArea(GlassArea.Dropdowns),
                    modifier = modifier,
                    onDismiss = { currentDismiss.value() },
                    content = { currentContent.value(this) },
                    trigger = trigger,
                    shape = menuShape,
                    containerColor = originalContainerColor,
                    backdrop = overlayBackdrop,
                    locals = locals,
                ))
            } else host.hide(id)
        }
        DisposableEffect(host, id) { onDispose { host.hide(id) } }
        return
    }
    SideEffect { host?.remove(id) }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        containerColor = if (glassEnabled) Color.Transparent else originalContainerColor,
        modifier = if (glassEnabled) modifier.glassMaterial(
            settings.forArea(GlassArea.Dropdowns), menuShape, separateWindow = true, menu = true,
            filmColor = originalContainerColor, excludeBottomRim = false,
        ) else modifier.glassAreaContour(settings, GlassArea.Dropdowns, menuShape),
        shape = menuShape,
        content = {
            val fill = if (glassEnabled) glassFilmColor(settings.forArea(GlassArea.Dropdowns), originalContainerColor)
                else originalContainerColor
            val darkness = if (glassEnabled) glassSurfaceDarkness(settings.forArea(GlassArea.Dropdowns)) else null
            SurfaceForegroundContent(effectiveSurfaceColor(surfaceBackdropColor(), fill), glassInkDarkness = darkness) { content() }
        },
    )
}

@Composable
private fun dropdownSurfaceColor(containerColor: Color, glassEnabled: Boolean): Color {
    val paletteMode by rememberPreference(colorPaletteModeKey, ColorPaletteMode.Dark)
    val base = if (containerColor.isSpecified) containerColor else MenuDefaults.containerColor
    val surfaceMix = LocalNativeSurfaceMix.current
    return if (surfaceMix == null || glassEnabled || base.alpha == 0f) {
        dropdownContainerColor(base, paletteMode, glassEnabled, blackPalette = isPitchBlackSurface())
    } else surfaceMix.color(
        base,
        dropdownContainerColor(base, ColorPaletteMode.PitchBlack, glassEnabled = false),
        dropdownContainerColor(base, ColorPaletteMode.PureBlack, glassEnabled = false),
    )
}
