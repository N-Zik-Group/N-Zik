package app.n_zik.android.design.glass.controls

import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.glass.actions.GlassStandaloneActionSize
import app.n_zik.android.design.glass.actions.glassActionFilmColor
import app.n_zik.android.design.glass.feedback.glassButtonFeedback
import app.n_zik.android.design.glass.feedback.retainGlassButtonGesture
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.RenderedMaterialBackdrop
import app.n_zik.android.design.glass.material.capture.rememberGlassActionBackdrop
import app.n_zik.android.design.glass.material.surfaces.IconContrast
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.glass.toolbar.GlassToolbarIcon
import app.n_zik.android.design.glass.toolbar.GlassToolbarRow
import app.n_zik.android.design.glass.toolbar.toolbarItemShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape

/** Glass keeps the transparent mini-player glyph; Material retains its filled native badge. */
@Composable
fun explicitBadgeIconId(settings: GlassSettings = rememberGlassSettings()): Int =
    if (settings.usesGlassMaterial(GlassArea.ActionButtons) || settings.usesGlassContour(GlassArea.ActionButtons))
        R.drawable.explicit_glass_glyph else R.drawable.explicit

/** Shared translation bubble with the original active tint and both native callbacks. */
@Composable
fun GlassDescriptionTranslate(
    color: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    settings: GlassSettings = rememberGlassSettings(),
    nativeContent: @Composable () -> Unit,
) {
    if (settings.usesGlassMaterial(GlassArea.ActionButtons)) {
        GlassToolbarRow(actionCount = 1, settings = settings) {
            GlassToolbarIcon(painterResource(R.drawable.translate), color, 18.dp, true,
                onClick = onClick, onLongClick = onLongClick,
                contentDescription = stringResource(R.string.common_action_translate),
                onLongClickLabel = stringResource(R.string.library_action_choose_translation_language))
        }
    } else if (settings.usesGlassContour(GlassArea.ActionButtons)) {
        Box(Modifier.glassAreaContour(settings, GlassArea.ActionButtons, uiRoundnessShape())) { nativeContent() }
    } else nativeContent()
}

/** Adds a text-button surface while retaining the exact native label when Glass is off. */
@Composable
fun GlassDescriptionExpansion(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    settings: GlassSettings = rememberGlassSettings(),
) {
    val ink = colorPalette().text
    val style = typography().xs.semiBold
    if (settings.usesGlassMaterial(GlassArea.ActionButtons)) {
        val actionSettings = settings.forArea(GlassArea.ActionButtons)
        val film = glassActionFilmColor()
        val surface = effectiveSurfaceColor(surfaceBackdropColor(), glassFilmColor(actionSettings, film, menu = false))
        LiquidButton(
            onClick = onClick,
            backdrop = rememberGlassActionBackdrop(),
            modifier = modifier.padding(top = 8.dp),
            settings = actionSettings,
            filmColor = film,
            contentHeight = GlassStandaloneActionSize,
            contentPadding = 12.dp,
            shape = toolbarItemShape(),
        ) {
            val foreground = glassPaneForeground(ink, surface, TextContrast, glassSurfaceDarkness(actionSettings))
            BasicText(label, style = style.copy(color = foreground))
        }
    } else if (settings.usesGlassContour(GlassArea.ActionButtons)) {
        PageTextButton(onClick = onClick, modifier = modifier, shape = uiRoundnessShape(), settings = settings) {
            BasicText(label, Modifier.padding(top = 8.dp), style = style.copy(color = ink))
        }
    } else {
        BasicText(label, modifier.padding(top = 8.dp), style = style.copy(color = ink))
    }
}

/** Glass implementation only; the common ExplicitBadge selects the renderer. */
@Composable
internal fun GlassExplicitBadge(
    modifier: Modifier,
    settings: GlassSettings,
    passive: Boolean,
    contentDescription: String?,
    tint: Color? = null,
) {
    GlassGlyphBadge(modifier, settings, passive, contentDescription, tint,
        R.drawable.explicit_glass_glyph, "glass.explicit.glyph")
}

@Composable
internal fun GlassGlyphBadge(
    modifier: Modifier,
    settings: GlassSettings,
    passive: Boolean,
    contentDescription: String?,
    tint: Color?,
    glyph: Int,
    tag: String,
) {
    // Rows can expose both a raw scene and their processed surface. The mini-player's
    // original badge samples the processed surface; keep that same source everywhere.
    val container = LocalGlassContainerBackdrop.current
    val rendered = container?.let {
        if (it is RenderedMaterialBackdrop) it else remember(it) { RenderedMaterialBackdrop(it) }
    }
    val shape = uiRoundnessShape()
    val badgeModifier = if (passive) {
        modifier
    } else {
        val interaction = remember { MutableInteractionSource() }
        // Apply motion outside the clip so it moves the whole badge.
        modifier.retainGlassButtonGesture().glassButtonFeedback(
            interaction, shape, enabled = isGlassMotionAllowed(), retainPressUntilUp = true,
            drawHighlight = false, settings = settings,
        )
    }
    val ink = tint ?: if (settings.usesGlassMaterial(GlassArea.ActionButtons)) glassPaneForeground(
        colorPalette().text, effectiveSurfaceColor(surfaceBackdropColor(),
            glassFilmColor(settings.forArea(GlassArea.ActionButtons), role = null, menu = false)),
        IconContrast, glassSurfaceDarkness(settings), glyph = true,
    ) else colorPalette().text
    CompositionLocalProvider(LocalGlassContainerBackdrop provides rendered) {
        Box(badgeModifier) {
            Image(
                painter = painterResource(glyph), contentDescription = contentDescription,
                colorFilter = ColorFilter.tint(ink),
                modifier = Modifier.matchParentSize().clip(shape)
                    .glassChipBackground(Color.Transparent, shape, settings, filmColor = null,
                        allowInNativeQueue = true)
                    .clip(shape).testTag(tag),
            )
        }
    }
}

/** A passive badge surface: the icon remains sharp and gains no new input action. */
@Composable
fun Modifier.glassExplicitBadgeBackground(
    settings: GlassSettings = rememberGlassSettings(),
): Modifier {
    if (!settings.usesGlassMaterial(GlassArea.ActionButtons) && !settings.usesGlassContour(GlassArea.ActionButtons)) return this
    // Transparent is the native fill, not an instruction to strip the shared Glass film.
    val interaction = remember { MutableInteractionSource() }
    // Keep a drag that starts on the badge without adding any click action.
    return retainGlassButtonGesture().glassButtonFeedback(interaction, uiRoundnessShape(),
        enabled = isGlassMotionAllowed(), retainPressUntilUp = true, drawHighlight = false)
        .glassChipBackground(Color.Transparent, uiRoundnessShape(), settings, filmColor = null,
            allowInNativeQueue = true)

}
