package app.n_zik.android.feature.player.components.actions

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.usesGlassMaterial

/** Material panes own their corners; a shared host mask would cut their outer corners again. */
fun Modifier.playerActionHostClip(settings: GlassSettings, nativeShape: Shape): Modifier =
    if (settings.inScope(GlassScope.PlayerActions).usesGlassMaterial(GlassArea.ActionButtons)) this
    else clip(nativeShape)
