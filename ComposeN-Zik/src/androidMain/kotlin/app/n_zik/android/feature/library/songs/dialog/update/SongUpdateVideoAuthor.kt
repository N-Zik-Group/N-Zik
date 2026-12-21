package app.n_zik.android.feature.library.songs.dialog.update

import kotlinx.coroutines.CancellationException
import timber.log.Timber
import app.n_zik.android.core.media.usableTrackArtistName
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.responses.PlayerResponse

private val VIDEO_AUTHOR_TYPES = setOf("MUSIC_VIDEO_TYPE_UGC", "MUSIC_VIDEO_TYPE_ATV", "MUSIC_VIDEO_TYPE_OMV")
private val VIDEO_AUTHOR_CHANNEL_ID = Regex("UC[A-Za-z0-9_-]{22}")

/** Fills missing video authors from fresh player metadata without replacing music credits. */
internal suspend fun withVideoAuthorFallback(
    videoId: String,
    fetchedItem: Innertube.SongItem?,
    authorsSelected: Boolean,
    onFailure: (SongUpdateIssue) -> Unit = {},
    fetchDetails: suspend (String) -> PlayerResponse.VideoDetails? = { id ->
        Innertube.player(videoId = id).innertubeBody<PlayerResponse>().videoDetails
    },
): Innertube.SongItem? {
    if (!authorsSelected || fetchedItem == null || fetchedItem.key != videoId) return fetchedItem
    if (fetchedItem.authors.orEmpty().any { usableTrackArtistName(it.name) != null }) return fetchedItem
    val queueType = fetchedItem.info?.endpoint?.type
    if (queueType != null && queueType !in VIDEO_AUTHOR_TYPES) return fetchedItem

    val details = try {
        fetchDetails(videoId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        val issue = classifySongUpdateFetchFailure(error)
        Timber.tag("SongUpdate").w(error, "Video author fallback failed")
        onFailure(issue)
        null
    } ?: return fetchedItem
    if (details.videoId != videoId) return fetchedItem
    val playerType = details.musicVideoType
    if (playerType != null && playerType !in VIDEO_AUTHOR_TYPES) return fetchedItem
    if (queueType == null && playerType == null) return fetchedItem
    if (queueType != null && playerType != null && queueType != playerType) return fetchedItem
    val author = usableTrackArtistName(details.author) ?: return fetchedItem
    val channelId = details.channelId?.takeIf(VIDEO_AUTHOR_CHANNEL_ID::matches) ?: return fetchedItem

    return fetchedItem.copy(
        authors = listOf(
            Innertube.Info(
                name = author,
                endpoint = NavigationEndpoint.Endpoint.Browse(browseId = channelId),
            ),
        ),
    )
}
