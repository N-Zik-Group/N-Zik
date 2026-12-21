package app.n_zik.android.playback.services.notifications

import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import app.n_zik.android.R
import app.n_zik.android.design.menu.entries.menuLikeActionLabel
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.feature.player.options.NotificationButtons

internal data class PlaybackNotificationButtonState(
    val likedAt: Long?,
    val dislikesEnabled: Boolean,
    val downloadState: Int,
    val repeatMode: Int,
    val shuffleEnabled: Boolean,
    val shuffleFlashActive: Boolean,
    val radioActive: Boolean,
    val discoverEnabled: Boolean,
)

@UnstableApi
internal fun playbackNotificationButtons(
    first: NotificationButtons,
    second: NotificationButtons,
    allowDownload: Boolean,
    state: PlaybackNotificationButtonState,
): List<CommandButton> {
    val buttons = (listOf(first, second) + NotificationButtons.entries).distinct()
    return buttons.filter { allowDownload || it != NotificationButtons.Download }.map { button ->
        CommandButton.Builder()
            .setDisplayName(appTextResources().getString(commandButtonLabelRes(button, state)))
            .setIconResId(commandButtonIconRes(button, state))
            .setSessionCommand(button.sessionCommand)
            .build()
    }
}

private fun commandButtonLabelRes(button: NotificationButtons, state: PlaybackNotificationButtonState): Int =
    when (button) {
        NotificationButtons.Radio -> radioCommandButtonLabelRes(state.radioActive)
        NotificationButtons.Favorites -> {
            val liked = when {
                state.likedAt == -1L -> false
                state.likedAt != null && state.likedAt > 0L -> true
                else -> null
            }
            menuLikeActionLabel(liked, state.dislikesEnabled,
                R.string.library_favorites_action_add, R.string.library_favorites_action_remove)
        }
        else -> button.textId
    }

@UnstableApi
private fun commandButtonIconRes(button: NotificationButtons, state: PlaybackNotificationButtonState): Int {
    val stateIcon = button.getStateIcon(
        button, state.likedAt, state.downloadState, state.repeatMode, state.shuffleEnabled,
    )
    return when (button) {
        NotificationButtons.Shuffle -> shuffleOkFlashIconRes(state.shuffleFlashActive, stateIcon)
        NotificationButtons.Radio -> radioCommandButtonIconRes(stateIcon, state.radioActive)
        NotificationButtons.Discover -> discoverCommandButtonIconRes(stateIcon, state.discoverEnabled)
        else -> stateIcon
    }
}

internal fun radioCommandButtonLabelRes(isRadioActive: Boolean): Int =
    if (isRadioActive) R.string.radio_action_stop else R.string.radio_action_start

internal fun radioCommandButtonIconRes(inactiveIconRes: Int, isRadioActive: Boolean): Int =
    if (isRadioActive) R.drawable.radio_stop else inactiveIconRes

internal fun discoverCommandButtonIconRes(stateIconRes: Int, isDiscoverEnabled: Boolean): Int =
    if (isDiscoverEnabled) R.drawable.discover_stop else stateIconRes

internal fun shuffleOkFlashIconRes(flashActive: Boolean, stateIconRes: Int): Int =
    if (flashActive) R.drawable.shuffle_ok else stateIconRes
