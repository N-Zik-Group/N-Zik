package app.n_zik.android.ui.screens.localplaylist.actions

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.n_zik.android.R
import app.n_zik.android.components.menu.actions.isCurrentMenu
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.tab.controls.ItemSelector
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.player.addNextOffMain
import app.n_zik.android.utils.player.enqueueOffMain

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
