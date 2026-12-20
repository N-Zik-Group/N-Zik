package app.n_zik.android.utils

import app.n_zik.android.R
import app.n_zik.innertube.YtMusic
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.utils.isNetworkConnected
import kotlinx.coroutines.CancellationException
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlinx.coroutines.withContext
import app.n_zik.android.core.utils.Toaster

internal suspend fun saveYouTubePodcast(podcastId: String): Boolean = withContext(NzikDispatchers.DATA) {
    if (!isYouTubeSyncEnabled() || !canPushToYTM() || !isNetworkConnected(appContext())) return@withContext false
    val result = YtMusic.likePlaylistOrAlbum(podcastId)
    if (result.exceptionOrNull() is CancellationException) result.getOrThrow()
    if (result.isSuccess) Toaster.s( R.string.library_favorites_added )
    else Toaster.e( R.string.sync_failed )
    result.isSuccess
}

internal suspend fun unsaveYouTubePodcast(podcastId: String): Boolean = withContext(NzikDispatchers.DATA) {
    if (!isYouTubeSyncEnabled() || !canPushToYTM() || !isNetworkConnected(appContext())) return@withContext false
    val result = YtMusic.removelikePlaylistOrAlbum(podcastId)
    if (result.exceptionOrNull() is CancellationException) result.getOrThrow()
    if (result.isSuccess) Toaster.s( R.string.library_favorites_removed )
    else Toaster.e( R.string.sync_failed )
    result.isSuccess
}

internal suspend fun addYouTubeSavedEpisode(videoId: String): Boolean = withContext(NzikDispatchers.DATA) {
    if (!isYouTubeSyncEnabled() || !canPushToYTM() || !isNetworkConnected(appContext())) return@withContext false
    if (!isYouTubeSyncVideoId(videoId)) return@withContext false
    PlaylistEditThrottle.throttle("SE")
    val result = YtMusic.addToPlaylist("SE", videoId)
    if (result.exceptionOrNull() is CancellationException) result.getOrThrow()
    if (result.isSuccess) Toaster.s( R.string.library_favorites_added )
    else Toaster.e( R.string.sync_failed )
    result.isSuccess
}

internal suspend fun removeYouTubeSavedEpisode(videoId: String, setVideoId: String?): Boolean = withContext(NzikDispatchers.DATA) {
    if (!isYouTubeSyncEnabled() || !canPushToYTM() || !isNetworkConnected(appContext())) return@withContext false
    if (!isYouTubeSyncVideoId(videoId)) return@withContext false
    PlaylistEditThrottle.throttle("SE")
    val result = YtMusic.removeFromPlaylist("SE", videoId, setVideoId)
    if (result.exceptionOrNull() is CancellationException) result.getOrThrow()
    if (result.isSuccess) Toaster.s( R.string.library_favorites_removed )
    else Toaster.e( R.string.sync_failed )
    result.isSuccess
}
