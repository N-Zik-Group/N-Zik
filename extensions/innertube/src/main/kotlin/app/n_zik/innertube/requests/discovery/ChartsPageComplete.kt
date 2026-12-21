package app.n_zik.innertube.requests.discovery

import com.metrolist.innertubex.models.YouTubeClient
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.Innertube.getBestQuality
import app.n_zik.innertube.browse.YouTubeSignedOut
import app.n_zik.innertube.transport.innertubeBody
import app.n_zik.innertube.models.responses.BrowseResponse
import app.n_zik.innertube.models.renderers.MusicCarouselShelfRenderer
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.MusicTwoRowItemRenderer
import app.n_zik.innertube.browse.readCatalogueSession
import app.n_zik.innertube.commands.requireSuccess
import app.n_zik.innertube.utils.InnertubeLogger
import app.n_zik.innertube.utils.from
import app.n_zik.innertube.requests.playback.song

private const val CHARTS = "FEmusic_charts"
private const val COUNTRY_PREFIX = "nzik-charts:"
private val countryPattern = Regex("[A-Z]{2}")

// InnerTubeX has no formData argument. Replace only our private params marker in the shared OkHttp engine.
internal fun JsonObject.chartFormBody(): String? {
    if ((get("browseId") as? JsonPrimitive)?.content != CHARTS) return null
    val params = (get("params") as? JsonPrimitive)?.content ?: return null
    if (!params.startsWith(COUNTRY_PREFIX)) return null
    val country = params.removePrefix(COUNTRY_PREFIX).takeIf(countryPattern::matches) ?: return null
    val form = JsonObject(mapOf("selectedValues" to JsonArray(listOf(JsonPrimitive(country)))))
    return JsonObject(this - "params" + ("formData" to form)).toString()
}

/** Requests one country chart, retaining the profile locale and authenticated browse policy. */
suspend fun Innertube.chartsPageComplete(countryCode: String = "ZZ"): Result<Innertube.ChartsPage> = runCatching {
    val country = countryCode.trim().uppercase().ifEmpty { "ZZ" }
    require(countryPattern.matches(country))
    val generation = browseSessionGeneration.value
    ensureVisitorData()
    readCatalogueSession(permitted = { generation == browseSessionGeneration.value }) { source, authenticated ->
        val response = source.browse(
            client = YouTubeClient.WEB_REMIX,
            browseId = CHARTS,
            params = COUNTRY_PREFIX + country,
            setLogin = authenticated,
        ).requireSuccess("Charts").innertubeBody<BrowseResponse>()
        if (authenticated && response.responseContext?.loggedOut == true) throw YouTubeSignedOut()
        val shelves = response.contents?.singleColumnBrowseResultsRenderer?.tabs.orEmpty()
            .flatMap { it.tabRenderer?.content?.sectionListRenderer?.contents.orEmpty() }
            .mapNotNull { it.musicCarouselShelfRenderer }
        parseChart(shelves)
    }
}.onFailure {
    if (it is CancellationException) throw it
    InnertubeLogger.w("ChartsPage", "Chart request failed")
}

private fun parseChart(shelves: List<MusicCarouselShelfRenderer>): Innertube.ChartsPage {
    val playlists = mutableListOf<Innertube.PlaylistItem>()
    val artists = mutableListOf<Innertube.ArtistItem>()
    val songs = mutableListOf<Innertube.SongItem>()
    val trending = mutableListOf<Innertube.SongItem>()
    val videos = mutableListOf<Innertube.VideoItem>()
    for (shelf in shelves) {
        val first = shelf.contents.firstOrNull() ?: continue
        val title = shelf.header?.musicCarouselShelfBasicHeaderRenderer?.title?.runs?.firstOrNull()
        val endpoint = title?.navigationEndpoint?.browseEndpoint
        if (!endpoint?.browseId.isNullOrBlank()) {
            playlists += Innertube.PlaylistItem(
                info = Innertube.Info(title.text, endpoint),
                channel = null,
                songCount = shelf.contents.size,
                thumbnail = (first.musicTwoRowItemRenderer?.thumbnailRenderer ?: first.musicResponsiveListItemRenderer?.thumbnail)
                    ?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
                isEditable = false,
            )
        }
        val playlist = endpoint?.type == "MUSIC_PAGE_TYPE_PLAYLIST"
        for (row in shelf.contents) {
            when {
                playlist && shelf.numItemsPerColumn == null ->
                    row.musicTwoRowItemRenderer?.chartVideo()?.let(videos::add)
                playlist && shelf.numItemsPerColumn == "4" -> {
                    val renderer = row.musicResponsiveListItemRenderer ?: continue
                    val song = Innertube.SongItem.from(renderer) ?: continue
                    val thumbnail = song.thumbnail
                    if (thumbnail?.width != null && thumbnail.width == thumbnail.height) songs += song
                    else trending += song
                }
                else -> row.musicResponsiveListItemRenderer?.chartArtist()?.let(artists::add)
            }
        }
    }
    check(artists.isNotEmpty() || videos.isNotEmpty() || songs.isNotEmpty() || trending.isNotEmpty()) {
        "Empty charts response"
    }
    return Innertube.ChartsPage(playlists, artists, videos, songs, trending)
}

private fun MusicTwoRowItemRenderer.chartVideo(): Innertube.VideoItem? {
    val watch = navigationEndpoint?.watchEndpoint?.takeUnless { it.videoId.isNullOrBlank() } ?: return null
    return Innertube.VideoItem(
        info = Innertube.Info(title?.runs?.firstOrNull()?.text, watch),
        authors = subtitle?.runs?.mapNotNull { run ->
            val artist = run.navigationEndpoint?.browseEndpoint ?: return@mapNotNull null
            if (artist.browseId?.startsWith("MPRE") == false) Innertube.Info(run.text, artist) else null
        },
        viewsText = null,
        durationText = null,
        thumbnail = thumbnailRenderer?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
        explicit = subtitleBadges.orEmpty().any { it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE" },
    )
}

private fun MusicResponsiveListItemRenderer.chartArtist(): Innertube.ArtistItem? {
    val artist = navigationEndpoint?.browseEndpoint?.takeUnless { it.browseId.isNullOrBlank() } ?: return null
    fun column(index: Int) = flexColumns.getOrNull(index)?.musicResponsiveListItemFlexColumnRenderer?.text?.runs
        ?.firstOrNull()?.text
    return Innertube.ArtistItem(
        info = Innertube.Info(column(0), artist),
        subscribersCountText = column(1),
        thumbnail = thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails?.getBestQuality(),
    )
}
