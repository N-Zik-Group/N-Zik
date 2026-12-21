package app.n_zik.android.app.navigation.header

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.glass.actions.GlassActionCellWidth
import app.n_zik.android.design.glass.actions.GlassActionIconSize
import app.n_zik.android.design.glass.actions.NativeIconActionSize
import app.n_zik.android.design.glass.controls.LiquidButton
import app.n_zik.android.design.glass.material.surfaces.IconContrast
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.glass.menu.glassMenuTrigger
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.toolbar.ToolbarGlyph
import app.n_zik.android.design.toolbar.toolbarInformation
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape

/** Matches the visible N-ZIK logo bounds without resizing its glyphs. */
internal val HeaderActionCanvasSize = 36.dp
internal val HeaderActionCellSize = DpSize(HeaderActionCanvasSize, HeaderActionCanvasSize)
internal val HeaderNativeActionIconSize = 24.dp

/** Keep the trailing control center on the same axis as section actions. */
internal fun headerActionEndPadding(glass: Boolean): Dp = 12.dp +
    ((if (glass) GlassActionCellWidth else NativeIconActionSize) - HeaderActionCanvasSize) / 2

@Composable
internal fun sectionHeaderPadding(vertical: Dp, hasTrailingActions: Boolean = true): PaddingValues {
    val glass = rememberGlassSettings().usesGlassMaterial(GlassArea.ActionButtons)
    return PaddingValues(
        start = 12.dp,
        end = if (hasTrailingActions) headerActionEndPadding(glass) else 12.dp,
        top = vertical,
        bottom = vertical,
    )
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun HeaderIcon(
    iconId: Int,
    tint: Color = LocalContentColor.current,
    size: Dp = HeaderNativeActionIconSize,
    menuTrigger: GlassMenuTriggerState? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val glass = rememberGlassSettings()
    val material = glass.usesGlassMaterial(GlassArea.Header)
    val filmRole = surfaceColor(colorPalette().background1)
    val foreground = if (material) glassPaneForeground(tint, effectiveSurfaceColor(
        surfaceBackdropColor(), glassFilmColor(glass.forArea(GlassArea.Header), filmRole, menu = false),
    ), IconContrast, glassSurfaceDarkness(glass), glyph = true) else tint
    val label = stringResource(when (iconId) {
        R.drawable.search -> R.string.search_title
        R.drawable.notification2 -> R.string.notification_inbox_title
        R.drawable.chevron_back -> R.string.glass_effect_back
        else -> R.string.common_menu_label
    })
    val hold = toolbarInformation(label)
    val icon: @Composable () -> Unit = {
        ToolbarGlyph(
            painter = painterResource(iconId),
            contentDescription = label,
            modifier = Modifier.size(if (material) GlassActionIconSize else size),
            tint = foreground,
        )
    }
    if (material) {
        LiquidButton(
            onClick = onClick,
            onLongClick = hold,
            onLongClickLabel = label,
            backdrop = LocalGlassBackdrop.current,
            settings = glass.forArea(GlassArea.Header),
            filmColor = filmRole,
            modifier = modifier.size(HeaderActionCanvasSize),
            contentHeight = HeaderActionCanvasSize,
            contentPadding = 0.dp,
            shape = uiRoundnessShape(),
            menuTrigger = menuTrigger,
        ) { icon() }
    } else {
        val shape = uiRoundnessShape()
        SideEffect {
            menuTrigger?.content = icon
            menuTrigger?.shape = shape
        }
        Box(
            modifier = modifier.size(HeaderActionCanvasSize).glassMenuTrigger(menuTrigger).clip(shape)
                .glassAreaContour(glass, GlassArea.Header, shape)
                .combinedClickable(onClick = onClick, onLongClick = hold, onLongClickLabel = label),
            contentAlignment = Alignment.Center,
        ) { icon() }
    }
}
