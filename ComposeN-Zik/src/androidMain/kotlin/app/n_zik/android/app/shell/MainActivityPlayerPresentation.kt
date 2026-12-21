package app.n_zik.android.app.shell

import android.os.Bundle
import androidx.annotation.OptIn as AndroidOptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope

import app.n_zik.android.MainActivity
import app.n_zik.android.feature.player.components.miniplayer.presentMiniplayerCollapsed
import app.n_zik.android.feature.player.components.miniplayer.presentMiniplayerThenExpand
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.data.settings.keepPlayerMinimizedKey
import app.n_zik.android.data.settings.preferences

@Composable
@AndroidOptIn(UnstableApi::class)
internal fun MainActivity.MainActivityPlayerPresentation(
    binder: PlayerServiceModern.Binder?,
    playerUpdateTrigger: Int,
    initializedState: MutableState<Boolean>,
    launchedFromNotification: Boolean,
    playerSheetState: PlayerSheetState,
    coroutineScope: CoroutineScope,
    restoreHiddenBars: () -> Unit,
) {
    var isPlayerInitialized by initializedState

    DisposableEffect(binder?.player, playerUpdateTrigger) {
        val currentBinder = binder ?: return@DisposableEffect onDispose { }
        val player = currentBinder.player

        // A valid notification token waits for the current player to receive media.
        val heldOpenPlayerToken = openPlayerColdToken
        var deployedNow = false
        if (heldOpenPlayerToken != null) {
            if (heldOpenPlayerToken != currentBinder.openPlayerToken) {
                openPlayerColdToken = null
            } else if (player.currentMediaItem != null) {
                openPlayerColdToken = null
                // A notification tap expands the sheet regardless of the minimized preference.
                if (playerSheetState.value < playerSheetState.expandedBound) {
                    coroutineScope.presentMiniplayerThenExpand(playerSheetState, onPresent = { restoreHiddenBars() })
                }
                deployedNow = true
            }
        }

        if (!isPlayerInitialized) {
            isPlayerInitialized = true
            if (player.currentMediaItem != null && !deployedNow) {
                if (launchedFromNotification) intent.replaceExtras(Bundle())
                if (launchedFromNotification && !preferences.getBoolean(keepPlayerMinimizedKey, true)) {
                    coroutineScope.presentMiniplayerThenExpand(playerSheetState, onPresent = { restoreHiddenBars() })
                } else {
                    playerSheetState.presentMiniplayerCollapsed()
                }
            }
        }

        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (settingsPlayerRestartInProgress) return
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && mediaItem != null) {
                    if (mediaItem.mediaMetadata.extras?.getBoolean("isFromPersistentQueue") != true) {
                        if (playerSheetState.isExpanded) return
                        if (preferences.getBoolean(keepPlayerMinimizedKey, true)) {
                            playerSheetState.presentMiniplayerCollapsed()
                        } else {
                            coroutineScope.presentMiniplayerThenExpand(playerSheetState, onPresent = { restoreHiddenBars() })
                        }
                    }
                }
            }
        }

        player.addListener(listener)

        onDispose {
            player.removeListener(listener)
        }
    }
}
