package app.n_zik.android.playback.services.notifications

import android.content.IntentFilter
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview

import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.PlayerServiceModern.Action
import app.n_zik.android.playback.utils.playNextIfAvailable
import app.n_zik.android.playback.utils.playPreviousIfAvailable

internal fun notificationActionFilter(): IntentFilter = IntentFilter().apply {
    addAction(Action.play.value)
    addAction(Action.pause.value)
    addAction(Action.playPause.value)
    addAction(Action.next.value)
    addAction(Action.previous.value)
    addAction(Action.like.value)
    addAction(Action.download.value)
    addAction(Action.playradio.value)
    addAction(Action.discover.value)
    addAction(Action.shuffle.value)
    addAction(Action.repeat.value)
    addAction(Action.search.value)
}

/** Resolves the guarded player at dispatch because crossfade may replace it. */
@UnstableApi
@ExperimentalCoroutinesApi
@FlowPreview
internal fun handleNotificationAction(
    action: String?,
    binder: PlayerServiceModern.Binder,
    currentPlayer: () -> Player,
    startRadio: () -> Unit,
    toggleDiscover: () -> Unit,
) {
    when (action) {
        Action.pause.value -> binder.gracefulPause()
        Action.play.value -> binder.gracefulPlay()
        Action.playPause.value -> {
            if (currentPlayer().isPlaying) binder.gracefulPause() else binder.gracefulPlay()
        }
        Action.next.value -> currentPlayer().playNextIfAvailable()
        Action.previous.value -> currentPlayer().playPreviousIfAvailable()
        Action.like.value -> binder.toggleLike()
        Action.download.value -> binder.toggleDownload()
        Action.playradio.value -> startRadio()
        Action.discover.value -> toggleDiscover()
        Action.shuffle.value -> binder.toggleShuffle()
        Action.search.value -> binder.actionSearch()
        Action.repeat.value -> binder.toggleRepeat()
    }
}
