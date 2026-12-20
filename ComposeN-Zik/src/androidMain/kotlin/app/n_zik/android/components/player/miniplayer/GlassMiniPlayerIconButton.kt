package app.n_zik.android.components.player.miniplayer

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.glass.backdrop.Backdrop
import app.n_zik.android.components.glass.controls.LiquidButton
import app.n_zik.android.components.glass.feedback.glassGlobalIndication
import app.n_zik.android.components.glass.material.IconContrast
import app.n_zik.android.components.glass.material.defaultMiniPlayerControlBackdrop
import app.n_zik.android.components.glass.material.effectiveSurfaceColor
import app.n_zik.android.components.glass.material.glassAreaContour
import app.n_zik.android.components.glass.material.glassFilmColor
import app.n_zik.android.components.glass.material.glassPaneForeground
import app.n_zik.android.components.glass.material.surfaceBackdropColor
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.forArea
import app.n_zik.android.components.glass.policy.glassSurfaceDarkness
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.menu.entries.menuToggleSemantics
import app.n_zik.android.components.player.controls.playerControlPressMotion
import app.n_zik.android.components.ui.icons.nativeControlIndication
import app.n_zik.android.components.ui.loading.InlineCircularLoader
import app.n_zik.android.components.ui.toolbar.ToolbarGlyph
import app.n_zik.android.components.ui.toolbar.toolbarInformation
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.surfaceColor
import app.n_zik.android.ui.styling.uiRoundnessShape

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassMiniPlayerIconButton(
    @DrawableRes icon: Int,
    color: Color,
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean = true,
    rotationAngle: Float = 0f,
    alpha: Float = 1f,
    settings: GlassSettings = rememberGlassSettings(),
    backdrop: Backdrop? = defaultMiniPlayerControlBackdrop(settings),
    onLongClick: (() -> Unit)? = null,
    // Glass seats stay uniform; this option preserves the native glyph size.
    preserveNativeGeometry: Boolean = false,
    keepGlyphContrast: Boolean = false,
    loading: Boolean = false,
    selected: Boolean? = null,
) {
    val glyphColor = miniPlayerGlyphColor(settings, color, enabled || keepGlyphContrast)
    MiniPlayerIconSurface(
        enabled, rotationAngle, alpha, contentDescription, onClick, onLongClick, settings, backdrop, preserveNativeGeometry,
        nativePressMotion = icon == R.drawable.play_skip_back || icon == R.drawable.play_skip_forward,
        selected = selected,
    ) {
        if (loading) {
            InlineCircularLoader(Modifier.size(it), color = color)
        } else {
            ToolbarGlyph(
                painter = painterResource(icon),
                contentDescription = null,
                tint = glyphColor,
                modifier = Modifier.size(it).testTag("mini.player.glyph"),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassMiniPlayerIconButton(
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean = true,
    rotationAngle: Float = 0f,
    alpha: Float = 1f,
    settings: GlassSettings = rememberGlassSettings(),
    backdrop: Backdrop? = defaultMiniPlayerControlBackdrop(settings),
    onLongClick: (() -> Unit)? = null,
    // Glass seats stay uniform; this option preserves the native glyph size.
    preserveNativeGeometry: Boolean = false,
) = GlassMiniPlayerIconButton(
    rememberVectorPainter(icon), color, onClick, contentDescription, enabled,
    rotationAngle, alpha, settings, backdrop, onLongClick, preserveNativeGeometry,
)

@Composable
internal fun GlassMiniPlayerIconButton(
    icon: Painter,
    color: Color,
    onClick: () -> Unit,
    contentDescription: String,
    enabled: Boolean = true,
    rotationAngle: Float = 0f,
    alpha: Float = 1f,
    settings: GlassSettings = rememberGlassSettings(),
    backdrop: Backdrop? = defaultMiniPlayerControlBackdrop(settings),
    onLongClick: (() -> Unit)? = null,
    preserveNativeGeometry: Boolean = false,
) {
    val glyphColor = miniPlayerGlyphColor(settings, color, enabled)
    MiniPlayerIconSurface(
        enabled, rotationAngle, alpha, contentDescription, onClick, onLongClick, settings, backdrop, preserveNativeGeometry,
        nativePressMotion = false,
    ) {
        ToolbarGlyph(
            painter = icon,
            contentDescription = null,
            tint = glyphColor,
            modifier = Modifier.size(it).testTag("mini.player.glyph"),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniPlayerIconSurface(
    enabled: Boolean,
    rotationAngle: Float,
    alpha: Float,
    description: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    settings: GlassSettings,
    backdrop: Backdrop?,
    preserveNativeGeometry: Boolean,
    nativePressMotion: Boolean,
    selected: Boolean? = null,
    icon: @Composable (androidx.compose.ui.unit.Dp) -> Unit,
) {
    val material = settings.usesGlassMaterial(GlassArea.MiniPlayer)
    val shape = uiRoundnessShape()
    val interactionSource = remember { MutableInteractionSource() }
    val hold = onLongClick ?: toolbarInformation(description)
    val animatedAlpha by animateFloatAsState(alpha, tween(150), label = "Mini-player action alpha")
    MiniPlayerActionCanvas(Modifier.rotate(rotationAngle)) { canvas ->
        val modifier = canvas.alpha(animatedAlpha).menuToggleSemantics(selected).semantics {
            contentDescription = description
            if (!enabled) disabled()
        }
        if (!material) {
            Box(modifier.playerControlPressMotion(interactionSource, enabled && nativePressMotion)
                .glassAreaContour(settings, GlassArea.MiniPlayer, shape).clip(shape)
                .combinedClickable(interactionSource = interactionSource,
                    indication = glassGlobalIndication(nativeControlIndication()),
                    enabled = enabled, role = Role.Button, onClick = onClick, onLongClick = hold, onLongClickLabel = description),
                contentAlignment = Alignment.Center) { icon(24.dp) }
        } else {
            LiquidButton(
                onClick = onClick,
                onLongClick = hold,
                onLongClickLabel = description,
                backdrop = backdrop,
                modifier = modifier.playerControlPressMotion(interactionSource, enabled && nativePressMotion),
                interactionSource = interactionSource,
                settings = settings.forArea(GlassArea.MiniPlayer),
                filmColor = surfaceColor(colorPalette().background2),
                isInteractive = enabled,
                enabled = enabled,
                retainGesture = !LocalMiniPlayerActionRowScrollable.current,
                contentHeight = MiniPlayerControlSize,
                contentPadding = 0.dp,
                shape = shape,
                backdropScale = 1f,
            ) { icon(if (preserveNativeGeometry) 24.dp else 22.dp) }
        }
    }
}

/** Mini-player seats retain background2 even when the surrounding scene is bright. */
@Composable
private fun miniPlayerGlyphColor(settings: GlassSettings, color: Color, enabled: Boolean): Color {
    if (!enabled || !settings.usesGlassMaterial(GlassArea.MiniPlayer)) return color
    val film = glassFilmColor(settings.forArea(GlassArea.MiniPlayer), surfaceColor(colorPalette().background2), menu = false)
    return glassPaneForeground(color, effectiveSurfaceColor(surfaceBackdropColor(), film),
        IconContrast, glassSurfaceDarkness(settings), glyph = true)
}
