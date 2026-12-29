package app.n_zik.android.feature.settings.components.common.controls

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
import app.n_zik.android.design.feedback.PressFeedbackHorizontalInset
import app.n_zik.android.design.glass.artwork.GlassArtworkContent
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.controls.GlassControlOverflowSurface
import app.n_zik.android.design.glass.material.backgrounds.glassSettingsCardBackground
import app.n_zik.android.design.glass.material.backgrounds.glassSettingsCardRim
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.capture.rememberInlineGlassBackdrop
import app.n_zik.android.design.glass.material.surfaces.GlassMaterialContainerScope
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassTint
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.feature.settings.components.common.registry.SettingsCards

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
    val foregroundSurface = surfaceSettings.settingsForeground(glassCard, backgroundColor, containerColor)
    if (settings.settingsControlsMayOverflow()) {
        val exportMaterial = glassCard && !foregroundRim
        GlassMaterialContainerScope(
            modifier = Modifier,
            materialSource = sourceBackdrop.takeIf { glassCard },
            foregroundFill = foregroundSurface,
            sectionFilm = if (exportMaterial) null else containerColor.compositeOver(backgroundColor),
            material = if (exportMaterial) { exported ->
                Modifier.clip(shape).glassSettingsCardBackground(
                    backgroundColor, containerColor, shape, surfaceSettings, exported, sourceBackdrop)
            } else null,
        ) { material ->
            GlassControlOverflowSurface(modifier, shape, surface = {
                if (glassCard) {
                    Box(Modifier.matchParentSize().then(
                        if (foregroundRim) Modifier.clip(shape).glassSettingsCardBackground(
                            backgroundColor, containerColor, shape, surfaceSettings, sourceBackdrop = sourceBackdrop,
                        ) else material,
                    ))
                } else {
                    NativeSettingsCard(
                        Modifier.matchParentSize(), shape, containerColor, shadowColor,
                        shadowElevation, settings, surfaceSettings,
                    ) { }
                }
            }, content = {
                OverflowControlContent(foregroundRim, sourceBackdrop, content)
            })
        }
        return
    }
    if (glassCard) {
        Column(
            modifier = modifier
                .clip(shape)
                .glassSettingsCardBackground(backgroundColor, containerColor, shape, surfaceSettings, sourceBackdrop = sourceBackdrop),
        ) {
            val column = this
            GlassArtworkContent(settings, surface = foregroundSurface) { content(column) }
        }
    } else {
        NativeSettingsCard(modifier, shape, containerColor, shadowColor, shadowElevation, settings, surfaceSettings, content)
    }
}

@Composable
private fun ColumnScope.OverflowControlContent(
    foregroundRim: Boolean,
    sourceBackdrop: Backdrop,
    content: @Composable ColumnScope.() -> Unit,
) {
    val controlSource = if (foregroundRim) sourceBackdrop else LocalGlassContainerBackdrop.current
    CompositionLocalProvider(LocalGlassMaterialSource provides controlSource) { content() }
}

@Composable
private fun GlassSettings.settingsForeground(glassCard: Boolean, backgroundColor: Color, containerColor: Color): Color? {
    if (!glassCard) return null
    return effectiveSurfaceColor(backgroundColor, glassFilmColor(forArea(GlassArea.SettingsCards), containerColor, menu = false))
}

@Composable
private fun NativeSettingsCard(
    modifier: Modifier,
    shape: Shape,
    containerColor: Color,
    shadowColor: Color,
    shadowElevation: Dp,
    settings: GlassSettings,
    surfaceSettings: GlassSettings,
    content: @Composable ColumnScope.() -> Unit,
) {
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
