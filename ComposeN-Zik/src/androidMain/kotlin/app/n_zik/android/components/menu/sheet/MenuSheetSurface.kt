package app.n_zik.android.components.menu.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.artwork.GlassArtworkContent
import app.n_zik.android.components.glass.material.GlassMaterialContainerColumn
import app.n_zik.android.components.glass.material.effectiveSurfaceColor
import app.n_zik.android.components.glass.material.glassAreaContour
import app.n_zik.android.components.glass.material.glassNativeSurfaceTint
import app.n_zik.android.components.glass.material.surfaceBackdropColor
import app.n_zik.android.components.glass.overlay.glassOverlayPaint
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassTintSource
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassContour
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.menu.MenuConstants
import app.n_zik.android.components.ui.loading.InlineCircularLoader
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.recessedSurfaceColor
import app.n_zik.android.ui.styling.surfaceColor
import app.n_zik.android.ui.styling.topUiRoundnessShape

/** A custom media header and its list/grid share one optical surface and outer rim. */
internal val LocalMenuSheetSurface = staticCompositionLocalOf { false }
internal val LocalMenuMediaHeaderSurface = compositionLocalOf<Color?> { null }

/** Reserve the menu's sheet anchors while a saved browse alias is being resolved. */
@Composable
internal fun PendingLibraryItemMenu() {
    val menuHeight = (LocalConfiguration.current.screenHeightDp * MenuConstants.CONTENT_HEIGHT_FRACTION).dp
    MenuSheetSurface(Modifier.heightIn(min = menuHeight)) {
        // This loading surface has no section film. The handle sits on the sheet underlay.
        val surface = if (rememberGlassSettings().usesGlassMaterial(GlassArea.Menus)) surfaceBackdropColor() else null
        MenuSheetDragHandle(surface = surface)
        InlineCircularLoader(
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp).size(24.dp),
            color = colorPalette().accent,
        )
    }
}

@Composable
internal fun MenuSheetSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val settings = rememberGlassSettings()
    val useGlass = settings.usesGlassMaterial(GlassArea.Menus)
    GlassMaterialContainerColumn(
        modifier.fillMaxWidth().glassOverlayPaint(if (useGlass) 0f else recessedSurfaceColor(colorPalette().background0).alpha).then(
            if (useGlass) Modifier else Modifier.background(recessedSurfaceColor(colorPalette().background0))
                .glassAreaContour(settings, GlassArea.Menus, topUiRoundnessShape())
        ),
        sectionFilm = if (useGlass) null else recessedSurfaceColor(colorPalette().background0),
        material = if (useGlass) ({ exported -> Modifier.menuSheetMaterial(
            settings, topUiRoundnessShape(), drawFilm = false, exportedBackdrop = exported,
        ) }) else null,
    ) {
        CompositionLocalProvider(LocalMenuSheetSurface provides (useGlass || settings.usesGlassContour(GlassArea.Menus))) {
            content()
        }
    }
}

/** Preserve the original section colour while letting the shared material show through. */
@Composable
internal fun menuSheetSectionColor(color: Color): Color {
    if (!LocalMenuSheetSurface.current || !rememberGlassSettings().usesGlassMaterial(GlassArea.Menus)) return color
    val settings = rememberGlassSettings()
    return glassNativeSurfaceTint(settings, color)
        .copy(alpha = color.alpha * menuSheetFilmOpacity(settings))
}

@Composable
internal fun MenuMediaHeader(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val film = menuSheetSectionColor(surfaceColor(colorPalette().background1))
    MenuMediaHeaderForeground(film) {
        Column(
            modifier = modifier.background(film).glassOverlayPaint(film.alpha),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
internal fun MenuMediaHeaderForeground(film: Color, content: @Composable () -> Unit) {
    val glass = rememberGlassSettings()
    if (!LocalMenuSheetSurface.current || !glass.usesGlassMaterial(GlassArea.Menus) ||
        glass.source != GlassTintSource.Custom
    ) {
        content()
        return
    }
    val surface = effectiveSurfaceColor(surfaceBackdropColor(), film)
    CompositionLocalProvider(LocalMenuMediaHeaderSurface provides surface) {
        GlassArtworkContent(glass, surface = surface, content = content)
    }
}
