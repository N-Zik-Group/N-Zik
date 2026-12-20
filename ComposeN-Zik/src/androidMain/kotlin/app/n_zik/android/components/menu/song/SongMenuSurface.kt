package app.n_zik.android.components.menu.song

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.material.GlassHorizontalSeparator
import app.n_zik.android.components.glass.material.GlassMaterialContainerColumn
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.material.glassAreaContour
import app.n_zik.android.components.glass.material.glassNativeSurfaceTint
import app.n_zik.android.components.glass.overlay.glassOverlayPaint
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassContour
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.menu.sheet.LocalMenuSheetSurface
import app.n_zik.android.components.menu.sheet.MenuMediaHeaderForeground
import app.n_zik.android.components.menu.sheet.menuSheetFilmOpacity
import app.n_zik.android.components.menu.sheet.menuSheetMaterial
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.recessedSurfaceColor
import app.n_zik.android.ui.styling.surfaceColor
import app.n_zik.android.ui.styling.topUiRoundnessShape

/** Keeps the song header and actions inside one glass surface. */
@Composable
internal fun SongMenuSurface(
    modifier: Modifier = Modifier,
    opaqueWhenNonGlass: Boolean = false,
    header: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = rememberGlassSettings()
    val useGlass = glass.usesGlassMaterial(GlassArea.Menus)
    val nativeHeaderColor = surfaceColor(colorPalette().background1)
    val nativeBodyColor = recessedSurfaceColor(colorPalette().background0)
    @Composable
    fun sectionColor(nativeColor: Color) = when {
        useGlass -> glassNativeSurfaceTint(glass, nativeColor)
        opaqueWhenNonGlass -> nativeColor.copy(alpha = 1f)
        else -> nativeColor
    }
    val headerColor = sectionColor(nativeHeaderColor)
    val bodyColor = sectionColor(nativeBodyColor)
    val filmOpacity = if (useGlass) menuSheetFilmOpacity(glass) else 1f
    val headerFilm = headerColor.copy(alpha = headerColor.alpha * filmOpacity)
    GlassMaterialContainerColumn(modifier.fillMaxWidth().glassOverlayPaint(if (useGlass) 0f else bodyColor.alpha).then(
        if (useGlass) Modifier else Modifier.background(bodyColor).glassAreaContour(glass, GlassArea.Menus, topUiRoundnessShape())
    ), sectionFilm = if (useGlass) null else bodyColor,
        materialSource = if (useGlass) LocalGlassBackdrop.current else null,
        material = if (useGlass) ({ exported -> Modifier.menuSheetMaterial(
            glass, topUiRoundnessShape(), drawFilm = false, exportedBackdrop = exported,
        ) }) else null,
    ) {
        GlassMaterialContainerColumn(
            includeParent = true,
            sectionFilm = headerFilm,
            sectionFilmIsMaterial = useGlass,
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().background(headerFilm).glassOverlayPaint(headerFilm.alpha),
        ) {
            CompositionLocalProvider(LocalMenuSheetSurface provides (useGlass || glass.usesGlassContour(GlassArea.Menus))) {
                MenuMediaHeaderForeground(headerFilm) { header() }
            }
            GlassHorizontalSeparator(Modifier.height(1.dp))
        }
        GlassMaterialContainerColumn(
            Modifier.fillMaxWidth().background(bodyColor.copy(alpha = bodyColor.alpha * filmOpacity))
                .glassOverlayPaint(bodyColor.alpha * filmOpacity),
            includeParent = true,
            sectionFilm = bodyColor.copy(alpha = bodyColor.alpha * filmOpacity),
            sectionFilmIsMaterial = useGlass,
        ) {
            CompositionLocalProvider(LocalMenuSheetSurface provides (useGlass || glass.usesGlassContour(GlassArea.Menus))) { content() }
        }
    }
}
