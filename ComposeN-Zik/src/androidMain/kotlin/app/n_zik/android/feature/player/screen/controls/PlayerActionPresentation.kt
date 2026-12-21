package app.n_zik.android.feature.player.screen.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.feature.player.components.actions.PlayerActionSlot
import app.n_zik.android.feature.player.components.actions.rememberPlayerActionSlots
import app.n_zik.android.feature.player.components.background.rememberPlayerBackdropRegionColor

@Composable
internal fun PlayerLegacyVideoControl(
    action: PlayerActionSlot?,
    enabled: Boolean,
    artworkTransitionRunning: Boolean,
    modifier: Modifier,
) {
    val slots = rememberPlayerActionSlots(
        listOfNotNull(action.takeIf { enabled }), artworkTransitionRunning, atTop = true,
    )
    if (slots.isNotEmpty()) Box(modifier, contentAlignment = Alignment.Center) {
        slots.forEach { it.content() }
    }
}

@Composable
internal fun PlayerBottomActionsSurface(
    actions: List<PlayerActionSlot>,
    artworkTransitionRunning: Boolean,
    modifier: Modifier,
    bar: @Composable BoxScope.(List<PlayerActionSlot>) -> Unit,
) {
    val visibleActions = rememberPlayerActionSlots(actions, artworkTransitionRunning, atTop = false)
    if (visibleActions.isEmpty()) return
    var region by remember { mutableStateOf<Rect?>(null) }
    val surface = rememberPlayerBackdropRegionColor(region, useLocalSample = true)
    Box(modifier.onGloballyPositioned { region = it.boundsInWindow() }) {
        SurfaceForegroundContent(surface) { bar(visibleActions) }
    }
}
