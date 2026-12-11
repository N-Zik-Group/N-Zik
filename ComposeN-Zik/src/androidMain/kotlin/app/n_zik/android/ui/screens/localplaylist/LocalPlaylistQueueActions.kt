package app.n_zik.android.ui.screens.localplaylist

import android.content.Context
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import app.n_zik.android.R
import app.n_zik.android.components.menu.isCurrentMenu
import app.n_zik.android.components.tab.ItemSelector
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isUnmatched
import app.n_zik.android.playback.utils.asSmartShuffleRecommendation
import app.n_zik.android.ui.components.MenuState
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.player.addNextOffMain
import app.n_zik.android.utils.player.enqueueOffMain
import app.n_zik.android.utils.withPodcastSourceFallback

@UnstableApi
internal fun queueLocalPlaylistSelection(
    playNext: Boolean,
    player: Player?,
    actionSongs: () -> List<Song>,
    itemSelector: ItemSelector<Song>,
    queueMenuState: MenuState,
    context: Context,
    recommendationsOnDisplay: () -> Set<String>,
    podcastEpisodeFallback: String?,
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
    val recommendationIds = recommendationsOnDisplay()
    NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
        val items = withContext(NzikDispatchers.DATA) {
            songs.map { song ->
                song.asMediaItem.withPodcastSourceFallback(podcastEpisodeFallback)
                    .asSmartShuffleRecommendation(song.id in recommendationIds)
            }
        }
        val queued = if (playNext) player.addNextOffMain(items, context)
            else player.enqueueOffMain(items, context)
        if (queued) {
            endSelection()
            if (queueMenuState.isCurrentMenu(menuKey)) queueMenuState.hide()
        }
    }
}
