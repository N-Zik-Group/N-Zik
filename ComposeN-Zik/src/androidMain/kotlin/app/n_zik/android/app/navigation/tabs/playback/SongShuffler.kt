package app.n_zik.android.app.navigation.tabs.playback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.icons.shuffleButtonIconRes
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.core.coroutines.NzikDispatchers

@UnstableApi
class SongShuffler private constructor(
    private val binder: PlayerServiceModern.Binder?,
    private val menuState: MenuState,
    private val onShuffle: (PlayerServiceModern.Binder, () -> Unit) -> Unit
): MenuIcon, Descriptive {

    companion object {
        @Composable
        operator fun invoke( songs: () -> List<Song> ) =
            SongShuffler(LocalPlayerServiceBinder.current, LocalMenuState.current) { binder, onQueueApplied ->
                playShuffled(binder, songs(), onQueueApplied)
            }

        @Composable
        internal fun fromMediaItems(items: () -> List<MediaItem>) =
            SongShuffler(LocalPlayerServiceBinder.current, LocalMenuState.current) { binder, onQueueApplied ->
                Shuffler.play(binder, items(), onQueueApplied = onQueueApplied)
            }

        @Composable
        operator fun invoke(
            databaseCall: (Int) -> Flow<List<Song>>,
            vararg key: Any?
        ): SongShuffler {
            val songsToShuffle by remember( key ) {
                databaseCall( Int.MAX_VALUE )
            }.collectAsStateWithLifecycle( initialValue = emptyList(), context = NzikDispatchers.DATA )

            return invoke { songsToShuffle }
        }

        @Composable
        internal fun deferred(capture: () -> (suspend () -> List<Song>?)?): SongShuffler {
            val scope = rememberCoroutineScope()
            return SongShuffler(LocalPlayerServiceBinder.current, LocalMenuState.current) { binder, onQueueApplied ->
                val load = capture()
                if (load != null) scope.launch {
                    val songs = load() ?: return@launch
                    playShuffled(binder, songs, onQueueApplied)
                }
            }
        }

        @Composable
        internal fun deferredMediaItems(capture: () -> (suspend () -> List<MediaItem>?)?): SongShuffler {
            val scope = rememberCoroutineScope()
            return SongShuffler(LocalPlayerServiceBinder.current, LocalMenuState.current) { binder, onQueueApplied ->
                val load = capture()
                if (load != null) scope.launch {
                    val items = load() ?: return@launch
                    if (items.isEmpty()) Toaster.i(R.string.player_shuffle_empty_message)
                    else Shuffler.play(binder, items, onQueueApplied = onQueueApplied)
                }
            }
        }

        fun playShuffled(
            binder: PlayerServiceModern.Binder,
            songs: List<Song>,
            onQueueApplied: () -> Unit = binder::triggerShuffleOkFlash,
        ) {
            if( songs.isEmpty() ) {
                Toaster.i( R.string.player_shuffle_empty_message )
                return
            }
            Shuffler.play(binder, songs, onQueueApplied = onQueueApplied)
        }
    }

    // Issue #866 (gh-866). After a short click, the binder flashes shuffle_ok for about a second.
    override val iconId: Int get() = shuffleButtonIconRes( binder )
    override val isEnabled: Boolean get() = binder != null
    override val messageId: Int = R.string.player_action_shuffle_hint
    override val menuLongClick: () -> Unit get() = ::onLongClick
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.player_action_shuffle )

    override fun onShortClick() {
        val playerBinder = binder ?: return
        if (!Shuffler.canStart()) return
        onShuffle(playerBinder, menuState.shuffleMenuQueueApplied(playerBinder::triggerShuffleOkFlash))
    }
}

internal fun MenuState.shuffleMenuQueueApplied(flash: () -> Unit): () -> Unit {
    val menuKey = transitionKey
    return {
        flash()
        if (isCurrentMenu(menuKey)) hide()
    }
}
