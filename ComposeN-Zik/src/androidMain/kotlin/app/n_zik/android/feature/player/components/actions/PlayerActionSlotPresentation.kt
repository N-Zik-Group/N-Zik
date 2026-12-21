@file:JvmName("PlayerGlassActionsKt")
@file:JvmMultifileClass

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.feature.player.components.actions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.dialog.blockGlassCoveredInput

/** Keep departing slots in place while artwork changes and until their own exit finishes. */
@Composable
internal fun rememberPlayerActionSlots(
    actions: List<PlayerActionSlot>,
    artworkTransitionRunning: Boolean,
    atTop: Boolean,
): List<PlayerActionSlot> {
    if (!isGlassMotionAllowed()) return actions
    val available = actions.associateBy { it.id }
    var previousIds by remember { mutableStateOf<List<String>?>(null) }
    val orderedIds = available.keys.toMutableList()
    previousIds?.forEachIndexed { index, id ->
        if (id !in available) orderedIds.add(index.coerceAtMost(orderedIds.size), id)
    }
    val displayed = orderedIds.mapNotNull { id ->
        key(id) {
            val action = available[id]
            val visibility = remember { MutableTransitionState(previousIds == null && action != null) }
            if (!artworkTransitionRunning) visibility.targetState = action != null
            var lastAction by remember { mutableStateOf(action) }
            if (action != null) SideEffect { lastAction = action }
            val shown = action ?: lastAction
            if (shown == null || (!visibility.currentState && !visibility.targetState && visibility.isIdle)) null
            else PlayerActionSlot(id, shown.nativeHeight, shown.spansTwoCells, changingWidth = !atTop && !visibility.isIdle) {
                PlayerChangingAction(visibility, motionAllowed = true, fadeOnly = atTop,
                    modifier = if (action == null) Modifier.blockGlassCoveredInput(true).clearAndSetSemantics {} else Modifier) {
                    CompositionLocalProvider(LocalPlayerActionAvailable provides (action != null), content = shown.content)
                }
            }
        }
    }
    SideEffect { previousIds = displayed.map { it.id } }
    return displayed
}

@Composable
internal fun PlayerChangingAction(
    visibility: MutableTransitionState<Boolean>,
    motionAllowed: Boolean = isGlassMotionAllowed(),
    fadeOnly: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val duration = if (motionAllowed) 200 else 0
    // Lower controls open their slot before fading in, and fade out before closing it.
    val enterFadeDelay = if (fadeOnly) 0 else duration
    AnimatedVisibility(
        visibleState = visibility,
        modifier = modifier,
        enter = fadeIn(tween(duration, delayMillis = enterFadeDelay)) + if (fadeOnly) EnterTransition.None
            else expandHorizontally(tween(duration), expandFrom = Alignment.CenterHorizontally),
        exit = fadeOut(tween(duration)) + if (fadeOnly) ExitTransition.None
            else shrinkHorizontally(tween(duration, delayMillis = duration), shrinkTowards = Alignment.CenterHorizontally),
    ) { content() }
}
