package app.n_zik.android.playback.services

import timber.log.Timber

import app.n_zik.android.utils.canPushToYTM
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.innertubeBody
import app.n_zik.innertube.models.PlayerResponse

internal suspend fun publishYouTubePlaybackHistory(songId: String) {
    if (!canPushToYTM()) return
    val playbackData = playbackDataCache[songId]
    val streamClient = playbackData?.streamClient
    val originalUrl = playbackData?.playbackTracking?.videostatsPlaybackUrl?.baseUrl

    if (originalUrl == null) {
        Timber.tag("PlayerServiceModern").w("No playback tracking URL for $songId (streamClient=$streamClient); skipping YouTube history registration")
        return
    }

    var playbackUrl: String = originalUrl

    // VISIONOS playback tracking URL is not compatible with WEB_REMIX registerPlayback.
    // When stream was resolved by non-WEB_REMIX client, re-fetch via WEB_REMIX player request.
    if (streamClient != "WEB_REMIX") {
        Timber.tag("PlayerServiceModern").d("Stream client is $streamClient for $songId, re-fetching playback URL via WEB_REMIX")
        runCatching {
            Timber.tag("PlayerServiceModern").d("onPlaybackStatsReady: calling Innertube.player for $songId")
            val httpResponse = Innertube.player(videoId = songId)
            val playerResponse = httpResponse.innertubeBody<PlayerResponse>()
            val remixUrl = playerResponse.playbackTracking?.videostatsPlaybackUrl?.baseUrl
            if (remixUrl != null) {
                playbackUrl = remixUrl
                Timber.tag("PlayerServiceModern").d("Got WEB_REMIX playback URL for $songId")
            } else {
                Timber.tag("PlayerServiceModern").w("WEB_REMIX player response has no playbackTracking for $songId, using original URL")
            }
        }.onFailure { e ->
            Timber.tag("PlayerServiceModern").w(e, "Failed to fetch WEB_REMIX player response for $songId, using original URL")
        }
    }

    // The tracking URL request may have suspended while the sync direction changed.
    if (!canPushToYTM()) return
    Timber.tag("PlayerServiceModern").d("registerPlayback for $songId: streamClient=$streamClient")
    runCatching {
        Timber.tag("PlayerServiceModern").d("onPlaybackStatsReady: calling Innertube.registerPlayback for $songId")
        val response = Innertube.registerPlayback(url = playbackUrl, cpn = "")
        val statusCode = response.status.value
        if (statusCode !in 200..299) {
            Timber.tag("PlayerServiceModern").w("registerPlayback failed for $songId: HTTP $statusCode")
        } else {
            Timber.tag("PlayerServiceModern").d("History pushed to YTM: $songId (status=$statusCode)")
        }
    }.onFailure { e ->
        Timber.tag("PlayerServiceModern").e(e, "registerPlayback FAILED for $songId")
    }
}
