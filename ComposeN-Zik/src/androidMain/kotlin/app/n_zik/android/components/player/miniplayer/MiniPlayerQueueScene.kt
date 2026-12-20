package app.n_zik.android.components.player.miniplayer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.n_zik.android.components.glass.policy.LocalGlassOpticsEnabled
import app.n_zik.android.components.glass.policy.LocalGlassUnderlayCovered
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.queue.LocalQueuePlayerBackdrop
import app.n_zik.android.components.glass.policy.glassContentCaptureEnabled
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.components.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.components.player.queue.playerQueueOpticsEnabled

internal val LocalMiniQueueCoverage = staticCompositionLocalOf<(Boolean) -> Unit> { {} }

/** Keeps the activity content and its mini-open queue as separate drawing siblings. */
@Composable
fun MiniPlayerQueueScene(
    queueVisible: Boolean,
    scene: @Composable BoxScope.() -> Unit,
    overlay: @Composable BoxScope.() -> Unit,
) {
    var covered by remember { mutableStateOf(false) }
    val inheritedCovered = LocalGlassUnderlayCovered.current
    val inheritedOptics = LocalGlassOpticsEnabled.current
    val reportCoverage = remember { { value: Boolean -> covered = value } }
    val backdrop = rememberLayerBackdrop()
    val settings = rememberGlassSettings(GlassScope.Queue)
    val capture = glassContentCaptureEnabled(settings)
    val frozen = remember(queueVisible) { { !queueVisible } }
    // A fully expanded player owns its complete foreground, without the Home beneath it.
    val foreground = LocalGlassMenuHost.current?.foregroundBackdrop
    val source = foreground ?: backdrop
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(
            LocalGlassUnderlayCovered provides (inheritedCovered || (queueVisible && covered)),
            LocalGlassOpticsEnabled provides playerQueueOpticsEnabled(inheritedOptics, queueVisible),
        ) {
        Box(Modifier.matchParentSize()
            .then(if (capture && foreground == null) Modifier.layerBackdrop(backdrop, frozen = frozen) else Modifier), content = scene)
        }
        CompositionLocalProvider(LocalQueuePlayerBackdrop provides if (capture) source else null,
            LocalMiniQueueCoverage provides reportCoverage) {
            overlay()
        }
    }
}
