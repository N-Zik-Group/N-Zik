package app.n_zik.android.components.menu.info

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.n_zik.android.components.glass.material.GlassMaterialContainerColumn
import app.n_zik.android.components.glass.overlay.glassOverlayPaint
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassTintSource
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.menu.sheet.MenuSheetSurface
import app.n_zik.android.components.menu.sheet.menuSheetFilmOpacity
import app.n_zik.android.components.menu.sheet.menuSheetSectionColor
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.recessedSurfaceColor
import app.n_zik.android.ui.styling.surfaceColor

/** Shares menu optics while each information section paints its own film once. */
@Composable
fun InformationMenuSurface(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val settings = rememberGlassSettings()
    val film = if (settings.usesGlassMaterial(GlassArea.Menus)) menuSheetFilmOpacity(settings) else 1f
    // The information screen paints either a full loading body, or adjacent header/body
    // bands filling this surface. Use the least opaque band, never the transparent host.
    val bandAlpha = minOf(surfaceColor(colorPalette().background1).alpha,
        recessedSurfaceColor(colorPalette().background0).alpha) * film
    MenuSheetSurface(modifier.glassOverlayPaint(bandAlpha), content)
}

@Composable
internal fun InformationMenuBand(
    film: Color,
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = rememberGlassSettings()
    val adaptForeground = glass.usesGlassMaterial(GlassArea.Menus) && glass.source == GlassTintSource.Custom
    GlassMaterialContainerColumn(
        modifier.background(film),
        horizontalAlignment = horizontalAlignment,
        includeParent = true,
        foregroundFill = film.takeIf { adaptForeground },
        content = content,
    )
}

/** Keeps the information header on the same elevated band as other media menus. */
@Composable
fun informationMenuHeaderColor(): Color =
    menuSheetSectionColor(surfaceColor(colorPalette().background1))

/** Uses the recessed body tone without placing a second film below the header. */
@Composable
fun informationMenuBodyColor(): Color =
    menuSheetSectionColor(recessedSurfaceColor(colorPalette().background0))
