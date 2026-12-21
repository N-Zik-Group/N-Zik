package app.n_zik.android.design.glass.actions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.controls.LiquidButton
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.material.surfaces.IconContrast
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.surfaces.playerForegroundOnSharedFrame
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.uiRoundnessShape

/** Restores the action contour on an unchanged native fallback, without adding material. */
@Composable
fun Modifier.glassNativeActionContour(
    settings: GlassSettings = rememberGlassSettings(),
    shape: Shape = uiRoundnessShape(),
): Modifier = if (settings.usesGlassMaterial(GlassArea.ActionButtons)) this
    else glassAreaContour(settings, GlassArea.ActionButtons, shape)

/**
 * Rendering hook: false preserves the caller's native floating action unchanged.
 * [movable] leaves movement consumption to the caller's long-press reposition gesture.
 */
@Composable
fun GlassFloatingActionIcon(
    icon: Painter,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    movable: Boolean = false,
    size: Dp = 62.dp,
    iconSize: Dp = 20.dp,
    iconModifier: Modifier = Modifier,
    tint: Color = colorPalette().text,
    contentDescription: String? = null,
    settings: GlassSettings = rememberGlassSettings(),
    filmColor: Color? = null,
    shape: Shape = uiRoundnessShape(),
    onLongClick: (() -> Unit)? = null,
): Boolean {
    if (!settings.usesGlassMaterial(GlassArea.ActionButtons)) return false
    val background = colorPalette().background0
    val drawBackground: DrawScope.() -> Unit = remember(background) { { drawRect(background) } }
    // Pages export a live content sibling here; never sample a page containing this action.
    val backdrop = LocalGlassContainerBackdrop.current ?: rememberCanvasBackdrop(drawBackground)
    val film = glassFilmColor(settings.forArea(GlassArea.ActionButtons), filmColor, menu = false)
    val foreground = if (enabled) playerForegroundOnSharedFrame(tint,
        glassPaneForeground(tint, effectiveSurfaceColor(surfaceBackdropColor(), film),
            IconContrast, glassSurfaceDarkness(settings), glyph = true), correctSampledGlyph = true) else tint
    val glyph: @Composable () -> Unit = {
        Icon(icon, contentDescription, Modifier.size(iconSize).then(iconModifier),
            tint = if (enabled) foreground else foreground.copy(alpha = foreground.alpha * .5f))
    }
    if (enabled) {
        LiquidButton(
            onClick = onClick,
            onLongClick = onLongClick,
            backdrop = backdrop,
            modifier = modifier.size(size),
            settings = settings.forArea(GlassArea.ActionButtons),
            filmColor = filmColor,
            contentHeight = size,
            contentPadding = 0.dp,
            retainGesture = !movable,
            shape = shape,
        ) { glyph() }
    } else {
        Box(
            modifier.size(size)
                .glassMaterial(settings.forArea(GlassArea.ActionButtons), shape, ownBackdrop = backdrop,
                    filmColor = filmColor)
                .clickable(enabled = false, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { glyph() }
    }
    return true
}
