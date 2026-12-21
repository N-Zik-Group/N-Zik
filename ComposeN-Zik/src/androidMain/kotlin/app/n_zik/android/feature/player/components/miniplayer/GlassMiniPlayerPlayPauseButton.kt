package app.n_zik.android.feature.player.components.miniplayer

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.controls.LiquidButton
import app.n_zik.android.design.glass.material.surfaces.IconContrast
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.design.glass.material.surfaces.defaultMiniPlayerControlBackdrop
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.feature.player.components.controls.playerControlPressMotion
import app.n_zik.android.design.toolbar.toolbarInformation
import app.n_zik.android.design.styling.uiRoundnessShape

/** Uses a compact glass seat while preserving the native shape and centered content. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun GlassMiniPlayerPlayPauseButton(
    onClick: () -> Unit,
    backgroundColor: Color,
    contentDescription: String,
    settings: GlassSettings = rememberGlassSettings(),
    backdrop: Backdrop? = defaultMiniPlayerControlBackdrop(settings),
    content: @Composable BoxScope.() -> Unit,
) {
    // Compose clickable retains the 48dp minimum touch target around this visual control.
    val glass = settings.usesGlassMaterial(GlassArea.MiniPlayer)
    val shape = uiRoundnessShape()
    val modifier = Modifier.semantics { this.contentDescription = contentDescription }
    val interactionSource = remember { MutableInteractionSource() }
    val hold = toolbarInformation(contentDescription)
    if (glass) {
        val controlSettings = settings.forArea(GlassArea.MiniPlayer)
        val film = glassFilmColor(controlSettings, backgroundColor, menu = false)
        val foregroundSurface = effectiveSurfaceColor(surfaceBackdropColor(), film)
        LiquidButton(
            onClick = onClick,
            onLongClick = hold,
            onLongClickLabel = contentDescription,
            backdrop = backdrop,
            retainGesture = !LocalMiniPlayerActionRowScrollable.current,
            modifier = modifier.playerControlPressMotion(interactionSource).size(MiniPlayerControlSize),
            interactionSource = interactionSource,
            settings = controlSettings,
            filmColor = backgroundColor,
            contentHeight = MiniPlayerControlSize,
            contentPadding = 0.dp,
            shape = shape,
            backdropScale = 1f,
        ) {
            SurfaceForegroundContent(foregroundSurface, glassInkDarkness = glassSurfaceDarkness(controlSettings)) {
                Box(Modifier.fillMaxSize(), content = content)
            }
        }
    } else {
        Box(
            modifier.playerControlPressMotion(interactionSource).clip(shape)
                .combinedClickable(interactionSource = interactionSource, indication = LocalIndication.current,
                    role = Role.Button, onClick = onClick, onLongClick = hold, onLongClickLabel = contentDescription)
                .background(backgroundColor).glassAreaContour(settings, GlassArea.MiniPlayer, shape).size(MiniPlayerControlSize),
            content = content,
        )
    }
}

/** Explicit caller glyphs resolve inside the actual play/pause seat. */
@Composable
internal fun miniPlayerPlayPauseGlyphColor(settings: GlassSettings, color: Color): Color =
    if (settings.usesGlassMaterial(GlassArea.MiniPlayer)) glassPaneForeground(color, surfaceBackdropColor(),
        IconContrast, glassSurfaceDarkness(settings), glyph = true) else color
