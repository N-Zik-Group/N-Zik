package app.n_zik.android.components.settings.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.components.glass.policy.GlassRenderer
import app.n_zik.android.components.glass.feedback.GlassRippleProvider
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.material.LocalGlassBackdrop
import app.n_zik.android.components.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.components.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.glass.policy.glassArtworkColor
import app.n_zik.android.components.glass.policy.glassRenderer
import app.n_zik.android.components.navigation.nav.GlassNavigationBarHeight
import app.n_zik.android.components.navigation.nav.GlassNavigationPlayerGap
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.uiRoundnessShape

/** Simultaneous comparison, using native components with only the local master value changed. */
@Composable
internal fun GlassPreview(config: GlassSettings, maxPaneHeight: Dp = 166.dp) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("settings.glass.preview"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        listOf(true, false).forEach { enabled ->
            val label = stringResource(if (enabled) R.string.common_state_on else R.string.common_state_off)
            Column(
                Modifier.weight(1f).testTag("settings.glass.preview.$enabled")
                    .semantics { stateDescription = label },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(label, color = colorPalette().text, style = typography().xs)
                GlassPreviewPane(config.copy(enabled = enabled), maxPaneHeight)
            }
        }
    }
}

@Composable
private fun GlassPreviewPane(config: GlassSettings, maxPaneHeight: Dp) {
    // Only the stage is recorded. Sampling its foreground would create a RenderNode cycle.
    val stage = rememberLayerBackdrop()
    val accent = glassArtworkColor() ?: colorPalette().accent
    BoxWithConstraints(Modifier.fillMaxWidth().clip(uiRoundnessShape())) {
        val nativeWidth = 360.dp
        val verticalPadding = 12.dp
        val nativeHeight = Dimensions.miniPlayerHeight + GlassNavigationBarHeight +
            GlassNavigationPlayerGap + verticalPadding * 2
        val scale = minOf(maxWidth / nativeWidth, maxPaneHeight / nativeHeight, 1f)
        Box(Modifier.fillMaxWidth().height(nativeHeight * scale), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize()
                .then(if (glassRenderer(config) != GlassRenderer.Tint) Modifier.layerBackdrop(stage) else Modifier)
                .background(Brush.linearGradient(listOf(accent, Color(0xFFFF7A45), Color(0xFF2ED3C6), Color(0xFF1B1B1B))))) {
                Column(Modifier.matchParentSize().padding(vertical = 6.dp), verticalArrangement = Arrangement.SpaceEvenly) {
                    repeat(6) { index ->
                        Box(Modifier.fillMaxWidth(if (index % 2 == 0) .94f else .7f).height(5.dp)
                            .background(if (index % 2 == 0) Color.White.copy(alpha = .85f) else Color.Black.copy(alpha = .5f)))
                    }
                }
            }
            CompositionLocalProvider(LocalGlassBackdrop provides stage, LocalGlassPreviewSettings provides config) {
                // Both bars are measured at their native size before the preview transform.
                Box(Modifier.requiredSize(nativeWidth, nativeHeight).graphicsLayer { scaleX = scale; scaleY = scale }) {
                    GlassRippleProvider(config) {
                        Column(
                            Modifier.fillMaxSize().padding(vertical = verticalPadding),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            GlassMiniPlayerPreview(config = config, modifier = Modifier.padding(horizontal = 8.dp))
                            GlassNavigationPreview(
                                config = config,
                                modifier = Modifier.padding(top = GlassNavigationPlayerGap)
                                    .testTag("settings.glass.navigationPreview"),
                            )
                        }
                    }
                }
            }
        }
    }
}
