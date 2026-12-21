package app.n_zik.android.components.ui.screens.home.quickpicks.recommendations

import app.n_zik.android.utils.media.PlaybackSurface
import app.n_zik.android.utils.media.fromSurface
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.utils.media.asMediaItem
import app.n_zik.android.utils.player.forcePlayFromBeginning
import app.n_zik.android.components.ui.screens.home.feed.sections.homeQueueLimit
import app.n_zik.android.components.ui.screens.home.feed.state.HomeFeedState

@UnstableApi
internal fun LazyListScope.quickPicksTipsItems(
    state: HomeFeedState,
    binder: PlayerServiceModern.Binder?,
    scope: CoroutineScope,
    railPadding: PaddingValues,
    playEventType: PlayEventsType,
    onPlayEventTypeChange: (PlayEventsType) -> Unit,
    isLoading: () -> Boolean,
    setLoading: (Boolean) -> Unit,
    grid: @Composable () -> Unit,
) {
    item(key = "quick_picks_header") {
        QuickPicksHeader(
            modifier = Modifier.padding(railPadding),
            playEventType = playEventType,
            onPlayEventTypeChange = onPlayEventTypeChange,
            onShuffleClick = {
                scope.launch {
                    setLoading(true)

                    // Fire-and-forget playback clears loading on completion after launch.
                    // The finally block covers failures before launch.
                    var shufflerWillClear = false
                    try {
                        delay(50)
                        val allItems = state.recommendations.value.filterNotNull().map { it.asMediaItem.fromSurface(PlaybackSurface.QuickPicks) }
                        val b = binder
                        if (b != null) {
                            shufflerWillClear = true
                            Shuffler.play(b, allItems, onComplete = { setLoading(false) })
                        }
                    } finally {
                        if (!shufflerWillClear) setLoading(false)
                    }
                }
            },
            onPlayAllClick = {
                scope.launch {
                    setLoading(true)
                    try {
                        val songs = state.recommendations.value.filterNotNull().take(homeQueueLimit()).map { it.asMediaItem.fromSurface(PlaybackSurface.QuickPicks) }
                        if (songs.isNotEmpty()) {
                            binder?.stopRadio()
                            binder?.player?.forcePlayFromBeginning(songs)
                        }
                    } finally {
                        setLoading(false)
                    }
                }
            },
            isLoading = isLoading()
        )
    }

    item(key = "quick_picks_grid") { grid() }
}
