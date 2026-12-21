package app.n_zik.android.playback.services.history

import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.playback.services.streaming.playbackDataCache
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.publishPlayback

internal suspend fun publishYouTubePlaybackHistory(songId: String, generation: Long, allowed: () -> Boolean) {
    if (!allowed() || generation != Innertube.browseSessionGeneration.value) return
    val playback = playbackDataCache[songId] ?: return
    val original = playback.playbackTracking?.videostatsPlaybackUrl?.baseUrl ?: return
    try {
        Innertube.publishPlayback(songId, original, playback.streamClient == "WEB_REMIX", generation, allowed)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Timber.tag("PlayerServiceModern").w("YouTube playback registration not confirmed")
    }
}
