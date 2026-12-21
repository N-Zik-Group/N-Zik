package app.n_zik.android.components.navigation.header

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
import app.n_zik.android.components.glass.actions.GlassActionCellWidth
import app.n_zik.android.components.glass.actions.GlassActionIconSize
import app.n_zik.android.components.glass.actions.NativeIconActionSize
import app.n_zik.android.components.glass.controls.LiquidButton
import app.n_zik.android.components.glass.material.IconContrast
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.material.effectiveSurfaceColor
import app.n_zik.android.components.glass.material.glassAreaContour
import app.n_zik.android.components.glass.material.glassFilmColor
import app.n_zik.android.components.glass.material.glassPaneForeground
import app.n_zik.android.components.glass.material.surfaceBackdropColor
import app.n_zik.android.components.glass.menu.GlassMenuTriggerState
import app.n_zik.android.components.glass.menu.glassMenuTrigger
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.forArea
import app.n_zik.android.components.glass.policy.glassSurfaceDarkness
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.ui.toolbar.ToolbarGlyph
import app.n_zik.android.components.ui.toolbar.toolbarInformation
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.surfaceColor
import app.n_zik.android.ui.styling.uiRoundnessShape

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
