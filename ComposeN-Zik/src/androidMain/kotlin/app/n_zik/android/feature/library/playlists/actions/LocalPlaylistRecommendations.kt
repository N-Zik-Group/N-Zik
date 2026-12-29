package app.n_zik.android.feature.library.playlists.actions

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import timber.log.Timber

import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.utils.smartShuffleInsertionPositions
import app.n_zik.android.core.media.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.relatedSongs

internal fun Song.isSmartShuffleSeed(): Boolean = !isLocal && podcastBrowseId == null

internal suspend fun loadLocalPlaylistRecommendations(
    items: List<Song>,
    recommendationsNumber: RecommendationsNumber,
    linkedSuggestions: (suspend () -> List<Innertube.SongItem>)? = null,
    isCurrent: () -> Boolean = { true },
    allowSong: (Song) -> Boolean = { true },
): Map<Song, Int> {
    val generation = Innertube.browseSessionGeneration.value
    fun ownsBatch() = generation == Innertube.browseSessionGeneration.value && isCurrent()
    val remoteTracks = items.filter(Song::isSmartShuffleSeed)
    if (items.isEmpty() || (remoteTracks.isEmpty() && linkedSuggestions == null)) return emptyMap()

    val targetRecommendations = recommendationsNumber.calculateAdaptiveRecommendations(items.size)
    val recommendations = PlaylistRecommendations(items, allowSong)
    if (linkedSuggestions != null && ownsBatch()) {
        val suggestions = loadLinkedSuggestions(linkedSuggestions)
        currentCoroutineContext().ensureActive()
        if (!ownsBatch()) return emptyMap()
        recommendations.collect(suggestions)
    }
    if (!recommendations.loadRelated(remoteTracks, ::ownsBatch)) return emptyMap()

    currentCoroutineContext().ensureActive()
    if (!ownsBatch()) return emptyMap()
    val candidates = recommendations.songs.take(targetRecommendations)
    val positions = smartShuffleInsertionPositions(items.size, candidates)
    return candidates.associateWith(positions::getValue)
}

private suspend fun loadLinkedSuggestions(
    linkedSuggestions: suspend () -> List<Innertube.SongItem>,
): List<Innertube.SongItem> = try {
    linkedSuggestions()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("SmartShuffle").w("Linked suggestions failed (%s)", error.javaClass.simpleName)
    emptyList()
}

private class PlaylistRecommendations(items: List<Song>, private val allowSong: (Song) -> Boolean) {
    private val collected = mutableListOf<Song>()
    private val acceptedIds = hashSetOf<String>()
    private val existingSongIds = items.map { it.id }.toSet()
    val songs: List<Song> get() = collected

    fun collect(songs: List<Innertube.SongItem>) {
        for (item in songs) {
            val videoId = item.info?.endpoint?.videoId?.takeIf(String::isNotBlank) ?: continue
            if (videoId in existingSongIds || videoId in acceptedIds) continue
            val song = item.asSong
            if (allowSong(song)) {
                acceptedIds.add(song.id)
                collected.add(song)
            }
        }
    }

    suspend fun loadRelated(remoteTracks: List<Song>, ownsBatch: () -> Boolean): Boolean {
        val numberOfRequests = requestCount(remoteTracks.size)
        val seedSongs = if (collected.isEmpty()) remoteTracks.shuffled().take(numberOfRequests) else emptyList()
        for (seedSong in seedSongs) {
            if (!ownsBatch()) return false
            try {
                val relatedSongsResult = Innertube.relatedSongs(videoId = seedSong.id)?.getOrNull()

                currentCoroutineContext().ensureActive()
                if (!ownsBatch()) return false
                collect(relatedSongsResult?.songs.orEmpty())

                if (numberOfRequests > 1) delay(200L)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (e: Exception) {
                Timber.tag("SmartShuffle").w("Related songs failed (%s)", e.javaClass.simpleName)
            }
        }
        return true
    }

    private fun requestCount(trackCount: Int): Int = when {
        trackCount <= 100 -> 1
        trackCount <= 500 -> 3
        trackCount <= 1000 -> 5
        trackCount <= 2000 -> 8
        else -> 10
    }
}
