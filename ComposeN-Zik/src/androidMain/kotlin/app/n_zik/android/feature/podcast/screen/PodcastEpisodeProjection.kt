package app.n_zik.android.feature.podcast.screen

import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.feature.search.components.bar.matchesCollectionSearch
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.data.database.state.collectionFavoriteSongId
import app.n_zik.android.models.Song
import app.n_zik.android.core.media.asPodcastMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.innertube.Innertube

internal fun podcastEpisodesForView(
    completeEpisodes: List<Innertube.Podcast.EpisodeItem>?,
    partialEpisodes: List<Innertube.Podcast.EpisodeItem>,
    parentalControlEnabled: Boolean,
): List<Innertube.Podcast.EpisodeItem> {
    val episodes = completeEpisodes ?: partialEpisodes
    return if (parentalControlEnabled) episodes.filterNot { it.title.hasExplicitPrefix() } else episodes
}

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
