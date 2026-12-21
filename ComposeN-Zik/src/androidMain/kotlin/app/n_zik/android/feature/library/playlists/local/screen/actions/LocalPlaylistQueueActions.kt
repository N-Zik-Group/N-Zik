package app.n_zik.android.feature.library.playlists.local.screen.actions

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.playback.controls.addNextOffMain
import app.n_zik.android.playback.controls.enqueueOffMain

@UnstableApi
internal fun queueLocalPlaylistSelection(
    playNext: Boolean,
    player: Player?,
    actionSongs: () -> List<Song>,
    itemSelector: ItemSelector<Song>,
    queueMenuState: MenuState,
    context: Context,
    playbackItem: (Song) -> MediaItem,
) {
    player ?: return
    val selected = actionSongs()
    val songs = selected.filterNot(Song::isUnmatched)
    if (songs.isEmpty()) {
        if (selected.isNotEmpty()) Toaster.w(R.string.player_matching_required_message)
        return
    }
    val endSelection = itemSelector.captureSelectionCompletion()
    val menuKey = queueMenuState.transitionKey
    NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
        val items = withContext(NzikDispatchers.DATA) {
            songs.map(playbackItem)
        }
        val queued = if (playNext) player.addNextOffMain(items, context)
            else player.enqueueOffMain(items, context)
        if (queued) {
            endSelection()
            if (queueMenuState.isCurrentMenu(menuKey)) queueMenuState.hide()
        }
    }
}
