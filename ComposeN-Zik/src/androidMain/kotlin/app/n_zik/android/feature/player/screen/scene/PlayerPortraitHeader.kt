package app.n_zik.android.feature.player.screen.scene

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.feature.player.components.actions.PlayerActionSlot
import app.n_zik.android.feature.player.components.actions.PlayerControlsWidthFraction
import app.n_zik.android.feature.player.components.actions.PlayerPlacedTopAction
import app.n_zik.android.feature.player.components.actions.PlayerTopAction
import app.n_zik.android.feature.player.components.actions.rememberPlayerActionSlots
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.design.styling.collapsedPlayerProgressBar

internal fun visibleTopAction(id: String?, showTopActionsBar: Boolean, showMenu: Boolean): String? =
    id.takeIf { showTopActionsBar && (showMenu || it != ToolbarAction.MENU.id) }

@Composable
internal fun PlayerPortraitHeader(
    showTopActionsBar: Boolean,
    actions: List<String>,
    placedActions: Map<String, PlayerActionSlot>,
    fixedSlots: Boolean,
    topPadding: Boolean,
    showMenu: Boolean,
    windowInsets: WindowInsets,
    glassSettings: GlassSettings,
    rotationAngle: Float,
    audioVideoAction: PlayerActionSlot?,
    artworkTransitionRunning: Boolean,
    onDismiss: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val slots = List(3) { index ->
        val id = visibleTopAction(actions.getOrNull(index), showTopActionsBar, showMenu)
        val action = when (id) {
            null -> null
            ToolbarAction.COLLAPSE_PLAYER.id -> PlayerActionSlot(id) {
                PlayerTopAction(
                    icon = R.drawable.chevron_down,
                    color = colorPalette().collapsedPlayerProgressBar,
                    rotation = rotationAngle,
                    settings = glassSettings,
                    contentDescription = stringResource(R.string.common_action_close),
                    onClick = onDismiss,
                )
            }
            ToolbarAction.AUDIO_VIDEO.id -> audioVideoAction
            ToolbarAction.MENU.id -> PlayerActionSlot(id) {
                PlayerTopAction(
                    icon = R.drawable.ellipsis_vertical,
                    color = colorPalette().collapsedPlayerProgressBar,
                    rotation = rotationAngle,
                    settings = glassSettings,
                    contentDescription = stringResource(R.string.common_action_show_more),
                    onClick = onOpenMenu,
                )
            }
            else -> placedActions[id]?.let { PlayerActionSlot(it.id) { PlayerPlacedTopAction(it, glassSettings) } }
        }
        rememberPlayerActionSlots(listOfNotNull(action), artworkTransitionRunning, atTop = true)
    }
    val headerVisible = showTopActionsBar || slots.any { it.isNotEmpty() }
    if (headerVisible) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .padding(
                    windowInsets
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        .asPaddingValues()
                )
                .fillMaxWidth(PlayerControlsWidthFraction)
                .height(44.dp)
        ) {

            slots.forEachIndexed { index, controls ->
                val reserveMenu = actions.getOrNull(index) == ToolbarAction.MENU.id && !showMenu
                if (fixedSlots || controls.isNotEmpty() || reserveMenu) {
                    val alignment = when (index) {
                        0 -> Alignment.CenterStart
                        1 -> Alignment.Center
                        else -> Alignment.CenterEnd
                    }
                    Box(if (fixedSlots) Modifier.weight(1f) else Modifier, contentAlignment = alignment) {
                        if (reserveMenu) Spacer(Modifier.size(44.dp))
                        controls.forEach { control -> key(control.id) { control.content() } }
                    }
                }
            }
        }
        Spacer(
            modifier = Modifier
                .height(5.dp)
                .padding(
                    windowInsets
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        .asPaddingValues()
                )
        )
    }

    if (topPadding && !headerVisible) {
        Spacer(
            modifier = Modifier
                .padding(
                    windowInsets
                        .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        .asPaddingValues()
                )
                .height(35.dp)
        )
    }
}
