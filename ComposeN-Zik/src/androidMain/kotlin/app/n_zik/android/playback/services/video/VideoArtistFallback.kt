package app.n_zik.android.playback.services.video

import timber.log.Timber

import app.n_zik.android.core.media.isGenericReleaseChannel
import app.n_zik.android.core.media.splitArtistNames
import app.n_zik.android.core.media.usableTrackArtistName
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.models.Artist
import app.n_zik.android.models.SongArtistMap
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.search.guestSearchItems
import app.n_zik.innertube.utils.from

private const val TAG = "StreamResolver"

/** The search result must identify the exact video before its owner can be saved. */
internal fun sameVideo(result: Innertube.VideoItem, videoId: String): Boolean =
    result.info?.endpoint?.videoId == videoId

/** Plain text fallback authors cannot identify an artist row. */
internal fun channelWithBrowseId(
    result: Innertube.VideoItem
): Innertube.Info<NavigationEndpoint.Endpoint.Browse>? =
    result.authors?.firstOrNull { it.endpoint?.browseId != null }

/** Searches by title, then atomically stores the channel of the exact video ID. */
internal suspend fun resolveVideoArtistFallback(
    videoId: String,
    queueTitle: String?,
    dbTitle: String?,
    stillCurrent: () -> Boolean = { true },
) {
    val query = queueTitle?.let(::cleanPrefix)?.takeIf(String::isNotBlank)
        ?: dbTitle?.let(::cleanPrefix)?.takeIf(String::isNotBlank)
    if (query.isNullOrBlank()) {
        Timber.tag(TAG).d("[Video Artist] $videoId: no usable title, video search skipped")
        return
    }

    val page = Innertube.guestSearchItems(
        query = query,
        params = Innertube.SearchFilter.Video.value,
        fromMusicShelfRendererContent = Innertube.VideoItem::from
    )
    val results = page?.getOrNull()
    if (results == null) {
        Timber.tag(TAG).w("[Video Artist] $videoId: video search did not return a response, no write")
        return
    }
    val match = results.firstOrNull { sameVideo(it, videoId) }
    if (match == null) {
        Timber.tag(TAG).w("[Video Artist] no match for $videoId (${results.size} results)")
        return
    }

    val channel = channelWithBrowseId(match)
    val browseId = channel?.endpoint?.browseId?.takeIf(String::isNotBlank)
    val name = usableTrackArtistName(channel?.name)
    if (browseId == null || name == null) {
        Timber.tag(TAG).d("[Video Artist] $videoId: matched '${match.info?.name}' has no channel to copy, no write")
        return
    }

    storeExactVideoArtist(videoId, browseId, name, stillCurrent)
}

private fun conflictingCredit(storedCredit: String?, storedNames: List<String>, canonicalName: String): Boolean =
    storedCredit?.startsWith(MODIFIED_PREFIX, ignoreCase = true) != true &&
        storedNames.isNotEmpty() && storedNames.none { it.equals(canonicalName, ignoreCase = true) }

private suspend fun storeExactVideoArtist(
    videoId: String,
    browseId: String,
    name: String,
    stillCurrent: () -> Boolean,
) {
    if (!stillCurrent()) return
    var copied = false
    Database.transaction {
        if (!stillCurrent()) return@transaction
        val linked = artistTable.findBySongIdDirect(videoId)
        if (linked.any { !isGenericReleaseChannel(it.name) || it.id.startsWith(MODIFIED_PREFIX) }) return@transaction
        val song = songTable.findByIdDirect(videoId) ?: return@transaction
        val existing = artistTable.findByIdDirect(browseId)
        val storedName = usableTrackArtistName(existing?.name)
        val canonicalName = storedName ?: name
        val storedCredit = song.artistsText
        val storedNames = usableTrackArtistName(storedCredit).splitArtistNames()
        if (conflictingCredit(storedCredit, storedNames, canonicalName)) return@transaction
        when {
            existing == null -> artistTable.insertIgnore(Artist(id = browseId, name = name))
            storedName == null -> artistTable.upsert(existing.copy(name = name))
        }
        songArtistMapTable.insertIgnore(SongArtistMap(songId = videoId, artistId = browseId))
        linked.filterNot { it.id == browseId }.forEach { songArtistMapTable.deletePairDirect(videoId, it.id) }
        if (storedCredit?.startsWith(MODIFIED_PREFIX, ignoreCase = true) != true &&
            storedNames.size <= 1 && storedCredit != canonicalName
        ) {
            songTable.updateArtists(videoId, canonicalName)
        }
        copied = true
    }
    if (copied) Timber.tag(TAG).d("[Video Artist] %s: copied exact channel %s", videoId, browseId)
}
