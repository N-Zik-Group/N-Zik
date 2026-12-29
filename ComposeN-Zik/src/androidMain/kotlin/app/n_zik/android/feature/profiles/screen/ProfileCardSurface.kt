package app.n_zik.android.feature.profiles.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.mode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.controls.GlassControlOverflowSurface
import app.n_zik.android.design.glass.material.surfaces.GlassMaterialContainerScope
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassMaterialSource
import app.n_zik.android.design.glass.material.backgrounds.glassSettingsCardBackground
import app.n_zik.android.design.glass.material.backgrounds.glassSettingsCardRim
import app.n_zik.android.design.glass.policy.glassTint
import app.n_zik.android.design.glass.material.capture.rememberInlineGlassBackdrop
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape

/** Keeps the profile cards' native shadow before their existing click and clip modifiers. */
@Composable
internal fun ProfileCardSurface(
    modifier: Modifier = Modifier,
    interactionModifier: Modifier = Modifier,
    settings: GlassSettings = rememberGlassSettings(),
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = colorPalette()
    val shape = uiRoundnessShape()
    val fill = surfaceColor(palette.background1)
    val material = settings.usesGlassMaterial(GlassArea.SettingsCards)
    val sourceBackdrop = rememberInlineGlassBackdrop(palette.background0)
    val interaction = if (onClick != null) Modifier.clip(shape).clickable(enabled = enabled, onClick = onClick)
        else interactionModifier
    // Opaque legacy modifiers retain their original card semantics/mask. Real profile
    // owners use the explicit callback so the skin can relinquish accessibility safely.
    if (settings.needsControlOverflow(onClick, interactionModifier)) {
        val accessible = profileCardSemantics(onClick, enabled)
        GlassMaterialContainerScope(
            modifier = Modifier,
            materialSource = sourceBackdrop.takeIf { material },
            sectionFilm = if (material) null else fill.compositeOver(palette.background0),
            material = if (material) { exported ->
                Modifier.clip(shape).glassSettingsCardBackground(palette.background0, fill, shape, settings, exported, sourceBackdrop)
            } else null,
        ) { exportedMaterial ->
            val surfaceModifier = if (material) exportedMaterial else
                Modifier.shadow(4.dp, shape, spotColor = palette.accent.copy(alpha = 0.2f))
                    .glassSettingsCardRim(settings, shape, glassTint(settings))
            GlassControlOverflowSurface(modifier.then(accessible), shape, surface = {
                ProfileCard(
                    modifier = Modifier.matchParentSize().then(surfaceModifier)
                        .then(if (onClick != null) Modifier.clearAndSetSemantics { } else Modifier)
                        .then(interaction),
                    shape = shape,
                    material = material,
                    fill = fill,
                ) { }
            }, content = {
                CompositionLocalProvider(LocalGlassMaterialSource provides LocalGlassContainerBackdrop.current) {
                    content()
                }
            })
        }
        return
    }
    val surfaceModifier = if (material) {
        Modifier.clip(shape).glassSettingsCardBackground(palette.background0, fill, shape, settings, sourceBackdrop = sourceBackdrop)
    } else {
        Modifier.shadow(4.dp, shape, spotColor = palette.accent.copy(alpha = 0.2f))
            .glassSettingsCardRim(settings, shape, glassTint(settings))
    }
    ProfileCard(modifier.then(surfaceModifier).then(interaction), shape, material, fill, content)
}

@Composable
private fun ProfileCard(
    modifier: Modifier,
    shape: Shape,
    material: Boolean,
    fill: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = if (material) Color.Transparent else fill),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        content = content,
    )
}

private fun GlassSettings.needsControlOverflow(onClick: (() -> Unit)?, interaction: Modifier): Boolean {
    val controls = usesGlassMaterial(GlassArea.ActionButtons) || enabled && mode(GlassArea.Switches) != GlassAreaMode.Disabled
    return controls && (onClick != null || interaction == Modifier)
}

private fun profileCardSemantics(onClick: (() -> Unit)?, enabled: Boolean): Modifier {
    if (onClick == null) return Modifier
    return Modifier.semantics(mergeDescendants = true) {
        if (!enabled) disabled()
        semanticsOnClick {
            if (enabled) onClick()
            enabled
        }
    }
}
