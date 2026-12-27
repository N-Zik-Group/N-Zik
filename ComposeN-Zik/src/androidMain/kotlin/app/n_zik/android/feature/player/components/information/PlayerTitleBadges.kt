package app.n_zik.android.feature.player.components.information

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.items.ExplicitBadge
import app.n_zik.android.design.styling.colorPalette

internal val LocalPlayerTitleArtworkTransitionRunning = compositionLocalOf { false }

internal data class PlayerTitleBadgeState(val recommended: Boolean, val explicit: Boolean) {
    val hasBadges get() = recommended || explicit
}

@Composable
internal fun rememberPlayerTitleBadgeTransition(
    recommended: Boolean,
    explicit: Boolean,
    artworkTransitionRunning: Boolean = LocalPlayerTitleArtworkTransitionRunning.current,
): Transition<PlayerTitleBadgeState> {
    val requested = PlayerTitleBadgeState(recommended, explicit)
    return updateTransition(playerBadgeTarget(requested, artworkTransitionRunning), label = "playerTitleBadges")
}

internal const val BADGE_MOVE_MS = 190
internal const val BADGE_ENTER_MS = 160
internal const val BADGE_EXIT_MS = 120

@Composable
internal fun <T> playerBadgeTarget(
    requested: T,
    artworkTransitionRunning: Boolean = LocalPlayerTitleArtworkTransitionRunning.current,
): T {
    var previous by remember { mutableStateOf(requested) }
    val target = if (artworkTransitionRunning && isGlassMotionAllowed()) previous else requested
    SideEffect { previous = target }
    return target
}

@Composable
internal fun PlayerTitleBadges(
    recommended: Boolean,
    explicit: Boolean,
    size: Dp,
    passiveExplicit: Boolean = false,
    artworkTransitionRunning: Boolean = LocalPlayerTitleArtworkTransitionRunning.current,
) {
    PlayerTitleBadges(rememberPlayerTitleBadgeTransition(recommended, explicit, artworkTransitionRunning),
        size, passiveExplicit = passiveExplicit)
}

/** Each slot animates its trailing gap with the badge so disposal changes no title geometry. */
@Composable
internal fun PlayerTitleBadges(
    transition: Transition<PlayerTitleBadgeState>,
    size: Dp,
    gap: Dp = 4.dp,
    passiveExplicit: Boolean = false,
) {
    val settings = rememberGlassSettings()
    val accent = colorPalette().accent
    val motion = isGlassMotionAllowed()
    @Composable
    fun Badge(visible: (PlayerTitleBadgeState) -> Boolean, content: @Composable () -> Unit) {
        if (!motion) {
            if (visible(transition.targetState)) Box(Modifier.padding(end = gap)) { content() }
        } else {
            transition.AnimatedVisibility(visible = visible,
                enter = fadeIn(tween(BADGE_ENTER_MS)) + expandHorizontally(tween(BADGE_MOVE_MS)),
                exit = fadeOut(tween(BADGE_EXIT_MS)) + shrinkHorizontally(tween(BADGE_MOVE_MS)),
            ) { Box(Modifier.padding(end = gap)) { content() } }
        }
    }
    Badge(PlayerTitleBadgeState::recommended) {
        Image(
            painterResource(R.drawable.smart_shuffle),
            stringResource(R.string.recommendations_action_smart_shuffle),
            Modifier.size(size),
            colorFilter = ColorFilter.tint(accent),
        )
    }
    Badge(PlayerTitleBadgeState::explicit) {
        ExplicitBadge(accent, Modifier.size(size), settings, passive = passiveExplicit)
    }
}
