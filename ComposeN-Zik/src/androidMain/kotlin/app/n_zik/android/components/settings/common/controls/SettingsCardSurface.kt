package app.n_zik.android.components.settings.common.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.components.glass.artwork.GlassArtworkContent
import app.n_zik.android.components.glass.controls.GlassControlOverflowSurface
import app.n_zik.android.components.glass.material.GlassMaterialContainerScope
import app.n_zik.android.components.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.components.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.components.glass.material.capture.rememberInlineGlassBackdrop
import app.n_zik.android.components.glass.material.effectiveSurfaceColor
import app.n_zik.android.components.glass.material.glassFilmColor
import app.n_zik.android.components.glass.material.glassSettingsCardBackground
import app.n_zik.android.components.glass.material.glassSettingsCardRim
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.forArea
import app.n_zik.android.components.glass.policy.glassTint
import app.n_zik.android.components.glass.policy.mode
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassContour
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.settings.common.registry.SettingsCards
import app.n_zik.android.components.ui.feedback.PressFeedbackHorizontalInset

internal val LocalSettingsCardRowOutset = staticCompositionLocalOf { 0.dp }
internal val SettingsCardContentPadding = 14.dp

internal fun settingsCardRowHorizontalPadding(outset: Dp): Dp =
    if (outset > 0.dp) outset + 4.dp else 12.dp

@Composable
internal fun Modifier.settingsCardAlignedInset(): Modifier {
    val outset = LocalSettingsCardRowOutset.current
    return if (outset > 0.dp) padding(horizontal = settingsCardRowHorizontalPadding(outset) - outset) else this
}

@Composable
internal fun SettingsCardContent(
    padding: Dp = SettingsCardContentPadding,
    verticalPadding: Dp = padding.coerceAtMost(8.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val outset = (padding - PressFeedbackHorizontalInset).coerceAtLeast(0.dp)
    CompositionLocalProvider(LocalSettingsCardRowOutset provides outset) {
        Column(
            Modifier.padding(horizontal = padding, vertical = verticalPadding),
            content = content,
        )
    }
}

/** Uses one Glass surface, retaining the original native card when its material is disabled. */
@Composable
internal fun SettingsCardSurface(
    modifier: Modifier,
    shape: Shape,
    containerColor: Color,
    backgroundColor: Color,
    shadowColor: Color,
    shadowElevation: Dp = 4.dp,
    settings: GlassSettings = rememberGlassSettings(),
    foregroundRim: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val surfaceSettings = if (foregroundRim) settings.copy(rim = 0f) else settings
    val sourceBackdrop = rememberInlineGlassBackdrop(backgroundColor)
    val glassCard = settings.usesGlassMaterial(GlassArea.SettingsCards)
    val foregroundSurface = if (glassCard) effectiveSurfaceColor(backgroundColor,
        glassFilmColor(surfaceSettings.forArea(GlassArea.SettingsCards), containerColor, menu = false)) else null
    if (settings.usesGlassMaterial(GlassArea.ActionButtons) || settings.enabled && settings.mode(GlassArea.Switches) != GlassAreaMode.Disabled) {
        GlassMaterialContainerScope(
            modifier = Modifier,
            materialSource = sourceBackdrop.takeIf { glassCard },
            foregroundFill = foregroundSurface,
            sectionFilm = if (glassCard && !foregroundRim) null else containerColor.compositeOver(backgroundColor),
            material = if (glassCard && !foregroundRim) { exported ->
                Modifier.clip(shape).glassSettingsCardBackground(
                    backgroundColor, containerColor, shape, surfaceSettings, exported, sourceBackdrop)
            } else null,
        ) { material ->
            GlassControlOverflowSurface(modifier, shape, surface = {
                if (settings.usesGlassMaterial(GlassArea.SettingsCards)) {
                    Box(Modifier.matchParentSize().then(
                        if (foregroundRim) Modifier.clip(shape).glassSettingsCardBackground(
                            backgroundColor, containerColor, shape, surfaceSettings, sourceBackdrop = sourceBackdrop,
                        ) else material,
                    ))
                } else {
                    val tint = if (settings.usesGlassContour(GlassArea.SettingsCards)) glassTint(settings) else Color.Unspecified
                    Card(Modifier.matchParentSize()
                        .shadow(elevation = shadowElevation, shape = shape, spotColor = shadowColor)
                        .glassSettingsCardRim(surfaceSettings, shape, tint),
                        shape = shape,
                        colors = CardDefaults.cardColors(containerColor = containerColor),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)) { }
                }
            }, content = {
                val controlSource = if (foregroundRim) sourceBackdrop else LocalGlassContainerBackdrop.current
                CompositionLocalProvider(LocalGlassMaterialSource provides controlSource) {
                    content()
                }
            })
        }
        return
    }
    if (settings.usesGlassMaterial(GlassArea.SettingsCards)) {
        Column(
            modifier = modifier
                .clip(shape)
                .glassSettingsCardBackground(backgroundColor, containerColor, shape, surfaceSettings, sourceBackdrop = sourceBackdrop),
        ) {
            val column = this
            GlassArtworkContent(settings, surface = foregroundSurface) { content(column) }
        }
    } else {
        val tint = if (settings.usesGlassContour(GlassArea.SettingsCards)) glassTint(settings) else Color.Unspecified
        Card(
            modifier = modifier
                .shadow(elevation = shadowElevation, shape = shape, spotColor = shadowColor)
                .glassSettingsCardRim(surfaceSettings, shape, tint),
            shape = shape,
            colors = CardDefaults.cardColors(containerColor = containerColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            content = content,
        )
    }
}
