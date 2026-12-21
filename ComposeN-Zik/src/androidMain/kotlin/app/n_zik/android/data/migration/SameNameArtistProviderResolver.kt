package app.n_zik.android.data.migration

import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.search.guestSearchItems
import app.n_zik.innertube.utils.from

/** Outcome of one resolved YTM artist search. */
internal data class ResolvedArtist(
    val browseId: String,
    val name: String?,
    val thumbnailUrl: String?,
)

/** YTM artist search by name, injectable so the sweep core can be tested offline with a fake. */
internal interface ArtistSearchResolver {

    /** Returns null when the search fails or has no matching artist. */
    suspend fun searchArtist(name: String): ResolvedArtist?
}

/** Only exact names qualify because thumbnail similarity cannot rule out homonyms. */
internal fun pickExactArtistMatch(
    items: List<Innertube.ArtistItem>?,
    name: String,
): Innertube.ArtistItem? =
    items?.firstOrNull { it.info?.name?.equals(name, ignoreCase = true) == true }

/** The [ArtistSearchResolver] backed by the YTM search API. */
internal class InnertubeArtistSearchResolver : ArtistSearchResolver {
    override suspend fun searchArtist(name: String): ResolvedArtist? {
        val items = Innertube.guestSearchItems<Innertube.ArtistItem>(
            query = name,
            params = Innertube.SearchFilter.Artist.value,
        ) { content -> Innertube.ArtistItem.from(content) }?.getOrNull() ?: return null
        val item = pickExactArtistMatch(items, name) ?: return null
        val browseId = item.info?.endpoint?.browseId ?: return null
        return ResolvedArtist(
            browseId = browseId,
            name = item.info?.name,
            thumbnailUrl = item.thumbnail?.url,
        )
    }
}

/** Accept a matching video ID or an exact title with a compatible thumbnail. */
internal fun pickConfirmedSong(
    song: Song,
    items: List<Innertube.SongItem>,
): Innertube.SongItem? =
    items.firstOrNull { item ->
        val videoId = item.info?.endpoint?.videoId
        if (videoId != null && videoId == song.id) true
        else
            item.info?.name?.equals(song.cleanTitle(), ignoreCase = true) == true &&
                sameImage(song.thumbnailUrl, item.thumbnail?.url)
    }

/** Compare embedded video IDs before URLs. A missing local thumbnail is neutral. */
internal fun sameImage(localThumbnail: String?, ytmThumbnail: String?): Boolean {
    if (localThumbnail == null) return true
    if (ytmThumbnail == null) return false
    val localVideoId = videoIdOf(localThumbnail)
    val ytmVideoId = videoIdOf(ytmThumbnail)
    return when {
        localVideoId != null && ytmVideoId != null -> localVideoId == ytmVideoId
        else -> localThumbnail == ytmThumbnail
    }
}

internal fun videoIdOf(url: String): String? =
    VIDEO_ID_IN_THUMB.find(url)?.groupValues?.get(1)

/** Require a byline credit matching the group before following its browse ID. */
internal fun bylineBrowseId(item: Innertube.SongItem, groupName: String): String? =
    item.authors?.firstOrNull { it.name?.equals(groupName, ignoreCase = true) == true }
        ?.endpoint
        ?.browseId

/** Reject unrelated channels and Topic suffixes even after a byline match. */
internal fun artistPageMatchesGroup(pageName: String?, groupName: String): Boolean =
    pageName?.equals(groupName, ignoreCase = true) == true

private val VIDEO_ID_IN_THUMB = Regex("/vi/([A-Za-z0-9_-]{11})/")
