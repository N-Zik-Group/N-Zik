package app.n_zik.android.ui.screens.podcast

import app.n_zik.android.utils.asSong
import app.n_zik.innertube.Innertube
import app.n_zik.android.core.database.collectionFavoriteSongId
import app.n_zik.android.models.Song
import app.n_zik.android.components.search.matchesCollectionSearch
import app.n_zik.android.components.song.resolveSongDisplayMetadata
import app.n_zik.android.utils.asPodcastMediaItem

internal fun projectPodcastEpisodes(
    collectionEpisodes: List<Innertube.Podcast.EpisodeItem>,
    browseId: String,
    filter: String,
    storedEpisodes: Map<String, Song>,
): List<Triple<String, Int, Innertube.Podcast.EpisodeItem>> {
    val seenEpisodeIds = HashSet<String>()
    return collectionEpisodes.mapIndexedNotNull { index, episode ->
        val key = if (seenEpisodeIds.add(episode.videoId)) "episode-id-${episode.videoId}"
            else "episode-repeat-$index"
        val matches = filter.isBlank() || resolveSongDisplayMetadata(
            episode.asPodcastMediaItem(browseId).asSong, storedEpisodes[collectionFavoriteSongId(episode.videoId)]
        ).matchesCollectionSearch(filter)
        if (matches) Triple(key, index, episode) else null
    }
}
