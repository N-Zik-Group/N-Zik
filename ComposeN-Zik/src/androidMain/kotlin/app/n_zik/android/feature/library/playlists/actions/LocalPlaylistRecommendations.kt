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
    val allRelatedSongs = mutableListOf<Song>()
    val acceptedIds = hashSetOf<String>()
    val existingSongIds = items.map { it.id }.toSet()

    fun collect(songs: List<Innertube.SongItem>) {
        for (item in songs) {
            val videoId = item.info?.endpoint?.videoId?.takeIf(String::isNotBlank) ?: continue
            if (videoId in existingSongIds || videoId in acceptedIds) continue
            val song = item.asSong
            if (allowSong(song)) {
                acceptedIds.add(song.id)
                allRelatedSongs.add(song)
            }
        }
    }

    if (linkedSuggestions != null && ownsBatch()) {
        val suggestions = try {
            linkedSuggestions()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("SmartShuffle").w("Linked suggestions failed (%s)", error.javaClass.simpleName)
            emptyList()
        }
        currentCoroutineContext().ensureActive()
        if (!ownsBatch()) return emptyMap()
        collect(suggestions)
    }

    // For large playlists, make more requests to get enough recommendations
    val numberOfRequests = when {
        remoteTracks.size <= 100 -> 1
        remoteTracks.size <= 500 -> 3
        remoteTracks.size <= 1000 -> 5
        remoteTracks.size <= 2000 -> 8
        else -> 10
    }

    val seedSongs = if (allRelatedSongs.isEmpty()) remoteTracks.shuffled().take(numberOfRequests) else emptyList()

    for (seedSong in seedSongs) {
        if (!ownsBatch()) return emptyMap()
        try {
            val relatedSongsResult = Innertube.relatedSongs(videoId = seedSong.id)?.getOrNull()

            currentCoroutineContext().ensureActive()
            if (!ownsBatch()) return emptyMap()
            collect(relatedSongsResult?.songs.orEmpty())

            if (numberOfRequests > 1) delay(200L)

        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            Timber.tag("SmartShuffle").w("Related songs failed (%s)", e.javaClass.simpleName)
            continue
        }
    }

    currentCoroutineContext().ensureActive()
    if (!ownsBatch()) return emptyMap()
    val candidates = allRelatedSongs.take(targetRecommendations)
    val positions = smartShuffleInsertionPositions(items.size, candidates)
    return candidates.associateWith(positions::getValue)
}
