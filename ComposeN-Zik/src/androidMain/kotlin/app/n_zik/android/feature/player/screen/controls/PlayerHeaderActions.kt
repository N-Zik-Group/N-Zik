package app.n_zik.android.feature.player.screen.controls

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue

import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.feature.settings.components.ui.visibleActions
import app.n_zik.android.feature.player.components.actions.emptyPlayerActionBarTopSlot
import app.n_zik.android.feature.player.components.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.player.components.actions.resolvePlayerActionBarTopSlots
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showButtonPlayerMenuKey
import app.n_zik.android.data.settings.showTopActionsBarKey

internal class PlayerHeaderActions(
    val topSlots: List<String>,
    val hasExplicitTopSlots: Boolean,
    val showTopActionsBar: Boolean,
    val activeTopSlots: Boolean,
    val movedActionIds: Set<String>,
    val showMenuInTopSlots: Boolean,
    val showBottomAudioVideo: Boolean,
    val showLegacyVideoFallback: Boolean,
)

@Composable
internal fun rememberPlayerHeaderActions(
    isLandscape: Boolean,
): PlayerHeaderActions {
    val showButtonPlayerMenu by rememberPreference( showButtonPlayerMenuKey, false )

    val legacyShowTopActionsBar by rememberPreference(showTopActionsBarKey, true)
    val legacyTopActions = ToolbarSurface.PLAYER_TOP.visibleActions()
    val topSlotsPreference by rememberPreference(playerActionBarTopSlotsKey, "")
    val hasExplicitTopSlots = topSlotsPreference.isNotBlank()
    val topSlots = if (hasExplicitTopSlots) resolvePlayerActionBarTopSlots(topSlotsPreference)
        else legacyTopActions.map(ToolbarAction::id)
    val showTopActionsBar = if (hasExplicitTopSlots) {
        topSlots.any { it != emptyPlayerActionBarTopSlot }
    } else legacyShowTopActionsBar
    val activeTopSlots = showTopActionsBar && (hasExplicitTopSlots || !isLandscape)
    val movedActionIds = if (activeTopSlots && hasExplicitTopSlots) topSlots.toSet() else emptySet()
    val showMenuInTopSlots = activeTopSlots && ToolbarAction.MENU.id in topSlots &&
        (hasExplicitTopSlots || !showButtonPlayerMenu)
    val bottomAudioVideoEnabled by rememberPreference(playerActionBarBottomAudioVideoKey, false)
    val showBottomAudioVideo = bottomAudioVideoEnabled &&
        (!activeTopSlots || ToolbarAction.AUDIO_VIDEO.id !in topSlots)
    val showLegacyVideoFallback =
        !hasExplicitTopSlots && !showBottomAudioVideo && ToolbarAction.AUDIO_VIDEO in legacyTopActions

    return PlayerHeaderActions(
        topSlots,
        hasExplicitTopSlots,
        showTopActionsBar,
        activeTopSlots,
        movedActionIds,
        showMenuInTopSlots,
        showBottomAudioVideo,
        showLegacyVideoFallback,
    )
}
