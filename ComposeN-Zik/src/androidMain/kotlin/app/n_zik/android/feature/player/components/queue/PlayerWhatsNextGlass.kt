package app.n_zik.android.feature.player.components.queue

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.design.glass.actions.GlassFloatingActionIcon
import app.n_zik.android.design.glass.feedback.glassControlIndication
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.glassMaterial
import app.n_zik.android.design.glass.material.surfaces.GlassMaterialContainerScope
import app.n_zik.android.design.glass.material.surfaces.LocalForegroundSourcePalette
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.measuredPlayerTextForeground
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassScope
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.player.components.actions.LocalPlayerActionToolbarBackdrop
import app.n_zik.android.feature.player.components.actions.PlayerActionPanelHorizontalInset
import app.n_zik.android.feature.player.components.actions.PlayerBottomActionCellHeight
import app.n_zik.android.feature.player.components.actions.playerActionToolbarWidth
import app.n_zik.android.feature.player.components.background.rememberPlayerBackdropRegionColor
import app.n_zik.android.feature.player.components.controls.playerActionPanelBounds
import app.n_zik.android.feature.player.options.PlayerActionBarWidth

internal val LocalPlayerWhatsNextTextColor = compositionLocalOf<Color?> { null }

/** Extra room around the 40 dp button is reserved only by the material plate. */
internal val PlayerWhatsNextGlassVerticalInset = 6.dp
internal val PlayerWhatsNextCoverSize = 30.dp

fun playerWhatsNextGlassExtraHeight(settings: GlassSettings): Dp =
    if (settings.inScope(GlassScope.PlayerActions).usesGlassMaterial(GlassArea.ActionButtons))
        PlayerWhatsNextGlassVerticalInset * 2 else 0.dp

/** Passive upcoming-song plate; the existing row owns its measurement and pager gestures. */
@Composable
fun PlayerWhatsNextGlassSurface(
    nativeBackground: Color,
    settings: GlassSettings = rememberGlassSettings(GlassScope.PlayerActions),
    landscape: Boolean = isLandscape,
    horizontalInsets: WindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
    drawSurface: Boolean = true,
    widthPreset: PlayerActionBarWidth = PlayerActionBarWidth.Medium,
    renderSlot: @Composable (Modifier) -> Unit,
) {
    val scoped = settings.inScope(GlassScope.PlayerActions)
    val material = scoped.usesGlassMaterial(GlassArea.ActionButtons)
    val actionGlass = scoped.forArea(GlassArea.ActionButtons)
    val film = if (material) glassFilmColor(actionGlass, nativeBackground, menu = false) else nativeBackground
    var bounds by remember { mutableStateOf<Rect?>(null) }
    val textColor = rememberUpcomingTextColor(bounds, film)
    val parent = upcomingBackdrop(drawSurface)
    val shape = uiRoundnessShape()
    Box(Modifier.fillMaxWidth().windowInsetsPadding(horizontalInsets), contentAlignment = Alignment.Center) {
        GlassMaterialContainerScope(
            modifier = Modifier.playerActionToolbarWidth(landscape, widthPreset).playerActionPanelBounds()
                .onGloballyPositioned { bounds = it.boundsInWindow() }.testTag("player.whatsNext.surface"),
            includeParent = true,
            sectionFilm = if (drawSurface && !material) nativeBackground else null,
            foregroundFill = if (material) film else null,
            material = if (drawSurface && material) { exported ->
                Modifier.glassMaterial(actionGlass, shape,
                    ownBackdrop = parent, separateWindow = parent == null, exportedBackdrop = exported,
                    filmColor = nativeBackground)
            } else null,
        ) { surface ->
            CompositionLocalProvider(LocalGlassScope provides GlassScope.PlayerActions,
                LocalPlayerWhatsNextTextColor provides textColor,
                LocalGlassMaterialSource provides (LocalGlassContainerBackdrop.current.takeIf { drawSurface } ?: parent)) {
                renderSlot(surface.upcomingRow(scoped, nativeBackground, shape, material, drawSurface))
            }
        }
    }
}

/** Reserves the same button footprint as the lower toolbar, plus the gap before the tracks. */
@Composable
fun RowScope.PlayerWhatsNextNavigation(content: @Composable RowScope.() -> Unit) {
    val gap = (PlayerBottomActionCellHeight - PlayerWhatsNextCoverSize) / 2
    Row(Modifier.width(PlayerBottomActionCellHeight + gap).padding(end = gap), content = content)
}

@Composable
fun PlayerWhatsNextAction(
    @DrawableRes icon: Int,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    settings: GlassSettings = rememberGlassSettings(GlassScope.PlayerActions),
) {
    val scoped = settings.inScope(GlassScope.PlayerActions)
    val material = scoped.usesGlassMaterial(GlassArea.ActionButtons)
    val shape = uiRoundnessShape()
    val size = PlayerBottomActionCellHeight
    Box(modifier.size(size).testTag("player.whatsNext.action")) {
        val canvas = Modifier.testTag("player.whatsNext.action.canvas")
        if (material) {
            GlassFloatingActionIcon(painterResource(icon), onClick, modifier = canvas,
                size = size, iconSize = 24.dp, tint = tint, settings = scoped)
        } else {
            Box(
                canvas.size(size).glassAreaContour(scoped, GlassArea.ActionButtons, shape)
                    .clip(shape).clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = glassControlIndication(),
                        onClick = onClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(icon), null, Modifier.size(24.dp), tint = tint)
            }
        }
    }
}

@Composable
private fun rememberUpcomingTextColor(bounds: Rect?, film: Color): Color? {
    val backdrop = rememberPlayerBackdropRegionColor(bounds, useLocalSample = true, textFilm = film)
    val sourceText = LocalForegroundSourcePalette.current?.text
    return if (backdrop != null && sourceText != null)
        measuredPlayerTextForeground(sourceText, backdrop) else null
}

@Composable
private fun upcomingBackdrop(drawSurface: Boolean) =
    if (drawSurface) LocalGlassContainerBackdrop.current
    else LocalPlayerActionToolbarBackdrop.current ?: LocalGlassContainerBackdrop.current

@Composable
private fun Modifier.upcomingRow(
    scoped: GlassSettings,
    nativeBackground: Color,
    shape: Shape,
    material: Boolean,
    drawSurface: Boolean,
): Modifier = when {
    material -> padding(
        horizontal = if (drawSurface) 3.dp else PlayerActionPanelHorizontalInset,
        vertical = playerWhatsNextGlassExtraHeight(scoped) / 2,
    )
    drawSurface -> background(nativeBackground, shape).glassAreaContour(scoped, GlassArea.ActionButtons, shape)
    else -> padding(horizontal = PlayerActionPanelHorizontalInset)
}
