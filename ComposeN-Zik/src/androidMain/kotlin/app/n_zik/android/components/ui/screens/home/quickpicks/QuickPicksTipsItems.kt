package app.n_zik.android.components.ui.screens.home.quickpicks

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
import app.n_zik.android.utils.asMediaItem
import app.n_zik.android.utils.forcePlay

@UnstableApi
internal fun LazyListScope.quickPicksTipsItems(
    state: HomeQuickPicksState,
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
            onDiceClick = {
                scope.launch {
                    setLoading(true)

                    // Fire-and-forget playback clears loading on completion after launch.
                    // The finally block covers failures before launch.
                    var shufflerWillClear = false
                    try {
                        delay(50)
                        val relatedInit = state.relatedPageResult.value?.getOrNull()
                        val allItems = listOfNotNull(state.trending.value?.asMediaItem) + (relatedInit?.songs?.map { it.asMediaItem } ?: emptyList())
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
                    delay(50)
                    try {
                        binder?.stopRadio()
                        state.trending.value?.let { binder?.player?.forcePlay(it.asMediaItem) }
                        val relatedInit = state.relatedPageResult.value?.getOrNull()
                        binder?.player?.addMediaItems(relatedInit?.songs?.map { it.asMediaItem } ?: emptyList())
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
