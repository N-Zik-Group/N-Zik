package app.n_zik.android.core.migration

import app.n_zik.android.models.Song
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.searchPage
import app.n_zik.innertube.utils.from

/** Outcome of one resolved YTM artist search. */
internal data class ResolvedArtist(
    val browseId: String,
    val name: String?,
    val thumbnailUrl: String?,
)

/** YTM artist search by name, injectable so the sweep core can be tested offline with a fake. */
internal interface ArtistSearchResolver {

    /**
     * @param name artist name to search for (the group name)
     * @return the search's artist (browse id + thumbnail), null when the search
     * failed or returned nothing
     */
    suspend fun searchArtist(name: String): ResolvedArtist?
}

/**
 * Picks the searched artist out of a YTM artist search page.
 *
 * STRICT exact match (case-insensitive) only: the top result without an exact
 * name match can be a DIFFERENT artist (homonym), and merging onto it would
 * violate "in case of doubt, never merge" — the search thumbnail is not a
 * reliable reference (rule D4), so no image check can catch a foreign artist
 * either. Null here means the group is skipped and retried on the next launch.
 */
internal fun pickExactArtistMatch(
    items: List<Innertube.ArtistItem>?,
    name: String,
): Innertube.ArtistItem? =
    items?.firstOrNull { it.info?.name?.equals(name, ignoreCase = true) == true }

/** The [ArtistSearchResolver] backed by the YTM search API. */
internal class InnertubeArtistSearchResolver : ArtistSearchResolver {
    override suspend fun searchArtist(name: String): ResolvedArtist? {
        val page = Innertube.searchPage<Innertube.ArtistItem>(
            query = name,
            params = Innertube.SearchFilter.Artist.value,
        ) { content -> Innertube.ArtistItem.from(content) }?.getOrNull() ?: return null
        // Strict exact match only (see [pickExactArtistMatch]): the top result
        // without an exact name match may be another artist.
        val item = pickExactArtistMatch(page.items, name) ?: return null
        val browseId = item.info?.endpoint?.browseId ?: return null
        return ResolvedArtist(
            browseId = browseId,
            name = item.info?.name,
            thumbnailUrl = item.thumbnail?.url,
        )
    }
}

/**
 * Picks the search result that is the SAME song as the local [song].
 *
 * A result is confirmed when its video id equals the local song's id (perfect
 * match — the byline entry matching the group is still required by the
 * caller, it is the only navigation handle to the artist page), or when the
 * same-song triple holds: exact title (case-insensitive) + same image.
 * The triple is all or nothing, with one exception: when the local thumbnail
 * is null the image comparison is neutral (see [sameImage]) and an exact
 * title match alone confirms. Confirmed by similarity of titles only is
 * NEVER.
 *
 * YTM result titles are not normalized (suffixes like "(Official Audio)"):
 * a local title without the suffix does NOT confirm a suffixed result —
 * deliberate (strict agreement; in case of doubt, nothing moves).
 */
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

/**
 * Same image = the same video id embedded in both thumbnail URLs (YTM
 * thumbnails are deterministic per video, `i.ytimg.com/vi/<videoId>/...`).
 * When at least one side embeds no video id, the full URLs are compared
 * instead: a plain URL equality when neither does, and effectively always
 * false when exactly one side does (the pictures are then different videos).
 * A null local thumbnail is neutral (title + byline suffice); a null result
 * thumbnail is not.
 */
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

/**
 * The browse id to navigate to from a confirmed song: its byline must carry
 * an artist entry whose name equals the group name (case-insensitive). Null
 * means the song cannot be used as a candidate — an unattributed UGC upload,
 * or a byline that only names other artists.
 */
internal fun bylineBrowseId(item: Innertube.SongItem, groupName: String): String? =
    item.authors?.firstOrNull { it.name?.equals(groupName, ignoreCase = true) == true }
        ?.endpoint
        ?.browseId

/** The artist page reached from a byline entry is the truth only when its name equals the group name: "X - Topic" pages and homonym channels are rejected (the byline does not always point at the right artist). */
internal fun artistPageMatchesGroup(pageName: String?, groupName: String): Boolean =
    pageName?.equals(groupName, ignoreCase = true) == true

private val VIDEO_ID_IN_THUMB = Regex("/vi/([A-Za-z0-9_-]{11})/")
