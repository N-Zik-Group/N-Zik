package app.n_zik.android.feature.home.screen.songs.recommendations

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import timber.log.Timber

import app.n_zik.android.core.media.asSong
import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.relatedSongs

private const val TAG = "SmartShuffle"

internal suspend fun loadHomeSongRecommendations(
    items: List<Song>,
    remoteSongs: List<Song>,
    targetRecommendations: Int,
    parentalControlEnabled: Boolean,
    isCurrent: () -> Boolean,
): List<Song> {
    val allRelatedSongs = mutableListOf<Song>()
    val acceptedIds = hashSetOf<String>()
    val existingSongIds = items.map { it.id }.toSet()

    val numberOfRequests = when {
        items.size <= 100 -> 1
        items.size <= 500 -> 3
        items.size <= 1000 -> 5
        items.size <= 2000 -> 8
        else -> 10
    }

    val seedSongs = remoteSongs.shuffled().take(numberOfRequests)

    for (seedSong in seedSongs) {
        currentCoroutineContext().ensureActive()
        if (!isCurrent()) return emptyList()
        try {
            val result = Innertube.relatedSongs(videoId = seedSong.id)
            currentCoroutineContext().ensureActive()
            if (!isCurrent()) return emptyList()
            val relatedSongsResult = when (result) {
                null -> {
                    // null result only happens on cancellation
                    Timber.tag(TAG).w("relatedSongs was cancelled for seed %s", seedSong.id)
                    null
                }
                else -> if (result.isFailure) {
                    Timber.tag(TAG).e(result.exceptionOrNull(), "relatedSongs failed for seed %s", seedSong.id)
                    null
                } else {
                    result.getOrNull()
                }
            }

            if (relatedSongsResult != null) {
                val songs = relatedSongsResult.songs
                if (songs.isNullOrEmpty()) {
                    Timber.tag(TAG).w("0 recommandation pour seed %s", seedSong.id)
                } else {
                    songs.forEach { songItem ->
                        songItem.info?.let { info ->
                            info.endpoint?.videoId?.let { videoId ->
                                if (!existingSongIds.contains(videoId)) {
                                    if (parentalControlEnabled && songItem.explicit) return@let
                                    val song = songItem.asSong

                                    if (acceptedIds.add(song.id)) {
                                        allRelatedSongs.add(song)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (numberOfRequests > 1) delay(200L)
        } catch (e: Exception) {
            // Rethrow cancellation so the LaunchedEffect stops instead of
            // storming the log with one line per remaining seed
            if (e is CancellationException) throw e
            Timber.tag(TAG).e(e, "seed %s threw while fetching recommendations", seedSong.id)
            continue
        }
    }

    currentCoroutineContext().ensureActive()
    return if (isCurrent()) allRelatedSongs.take(targetRecommendations) else emptyList()
}
