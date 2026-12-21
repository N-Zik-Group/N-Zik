package app.n_zik.android.feature.settings.dialog.stream

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.feature.settings.components.data.cleanup.captureLibraryStreamingCleanup
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup
import app.n_zik.android.playback.services.cache.ActiveStreamingCleanup.Outcome
import app.n_zik.android.playback.services.streaming.clearStreamCaches
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.normalizedSongId

@UnstableApi
internal fun invalidateStreamSettings(binder: PlayerServiceModern.Binder?) {
    clearStreamCaches()
    val bound = binder?.streamingCleanupCache ?: return
    val context = binder.service.applicationContext
    binder.service.coroutineScope.launch(NzikDispatchers.DATA) {
        if (bound !== binder.streamingCleanupCache) return@launch
        val target = captureLibraryStreamingCleanup(context, bound.owner, bound) ?: return@launch
        if (target.spans.isEmpty()) return@launch
        clearAudioCache({ binder.streamingCleanupCache === bound }) {
            val playing = withContext(NzikDispatchers.UI) {
                val player = binder.player
                if (binder.streamingCleanupCache === bound && player.playWhenReady &&
                    player.playbackState in setOf(Player.STATE_BUFFERING, Player.STATE_READY)
                ) player.currentMediaItem?.normalizedSongId else null
            }
            ActiveStreamingCleanup.removeConfirmed(context, target, binder.streamingCleanupCache, playing)
        }
    }
}

@UnstableApi
internal suspend fun clearAudioCache(
    current: () -> Boolean,
    removeCaptured: suspend () -> Outcome,
) {
    var backoff = 250L
    while (current()) {
        when (removeCaptured()) {
            Outcome.BUSY -> {
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(5_000L)
            }
            Outcome.FAILED -> {
                Timber.tag("StreamSettings").w("Streaming cache cleanup incomplete")
                return
            }
            Outcome.COMPLETED, Outcome.TARGET_CHANGED -> return
        }
    }
}
