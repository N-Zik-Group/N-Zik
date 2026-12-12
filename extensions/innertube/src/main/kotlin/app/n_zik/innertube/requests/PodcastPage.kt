package app.n_zik.innertube.requests

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.capturePodcastBrowseRequest
import app.n_zik.innertube.innertubeResponseJson
import app.n_zik.innertube.podcastBrowseBody
import app.n_zik.innertube.models.Thumbnail
import app.n_zik.innertube.models.v0624.podcasts.BrowsePodcastsResponse0624
import app.n_zik.innertube.models.v0624.podcasts.MusicShelfContinuation
import app.n_zik.innertube.models.v0624.podcasts.MusicShelfRendererContent


suspend fun Innertube.podcastPage(browseId: String) = runCatching {
    val request = capturePodcastBrowseRequest()
    val response = innertubeResponseJson.decodeFromString<BrowsePodcastsResponse0624>(podcastBrowseBody(request, browseId))

    val listEpisode = arrayListOf<Innertube.Podcast.EpisodeItem>()
    val thumbnail =
        response.background?.musicThumbnailRenderer?.thumbnail?.thumbnails
            ?.map {
                Thumbnail(
                    url = it.url ?: "",
                    width = it.width?.toInt(),
                    height = it.height?.toInt()
                )
            }
    val title =
        response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            ?.musicResponsiveHeaderRenderer?.title?.runs?.firstOrNull()?.text
    val creator = response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
        ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
        ?.musicResponsiveHeaderRenderer?.straplineTextOne?.runs.orEmpty().firstOrNull { !it.text.isNullOrBlank() }
    val author = creator?.text
    val authorBrowseId = creator?.navigationEndpoint?.browseEndpoint?.browseID
        ?.takeIf { it.startsWith("UC") && it.length > 2 }
    val authorThumbnail =
        response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()
            ?.tabRenderer?.content?.sectionListRenderer?.contents?.firstOrNull()
            ?.musicResponsiveHeaderRenderer?.let {
                it.straplineThumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails
                ?.maxByOrNull { (it.width ?: 0) * (it.height ?: 0) }
                ?.url
            }
    val description =
        response.contents?.twoColumnBrowseResultsRenderer?.tabs?.firstOrNull()?.tabRenderer?.content?.sectionListRenderer
            ?.contents?.firstOrNull()?.musicResponsiveHeaderRenderer
            ?.description?.musicDescriptionShelfRenderer?.description?.runs?.joinToString("") {
                it.text.toString()
            }
    val data =
        response.contents?.twoColumnBrowseResultsRenderer?.secondaryContents?.sectionListRenderer?.contents?.firstOrNull()
            ?.musicShelfRenderer?.contents
    parsePodcastData(data, author).let {
        listEpisode.addAll(it)
    }

    var continueParam =
        response.contents
            ?.twoColumnBrowseResultsRenderer
            ?.secondaryContents
            ?.sectionListRenderer
            ?.contents
            ?.firstOrNull()
            ?.musicShelfRenderer
            ?.continuations
            ?.firstOrNull()
            ?.nextContinuationData
            ?.continuation

    while (continueParam != null) {
        val continueData = innertubeResponseJson.decodeFromString<BrowsePodcastsResponse0624>(
            podcastBrowseBody(request, continuation = continueParam)
        )

        parseContinuationPodcastEpisodes(
            continueData.continuationContents?.musicShelfContinuation?.contents,
            author,
        ).let {
            listEpisode.addAll(it)
        }

        continueParam =
            continueData.continuationContents
                ?.musicShelfContinuation
                ?.continuations
                ?.firstOrNull()
                ?.nextContinuationData
                ?.continuation
    }

    Innertube.Podcast(
        title = title ?: "",
        author = author,
        authorBrowseId = authorBrowseId,
        authorThumbnail = authorThumbnail,
        thumbnail = thumbnail ?: emptyList(),
        description = description ?: "",
        listEpisode = listEpisode
    )
}

fun parsePodcastData(
    listContent: List<MusicShelfRendererContent>?,
    author: String?
): List<Innertube.Podcast.EpisodeItem> {
        val listEpisode: ArrayList<Innertube.Podcast.EpisodeItem> = arrayListOf()
        listContent?.forEach { content ->
            listEpisode.add(
                Innertube.Podcast.EpisodeItem(
                    title = content.musicMultiRowListItemRenderer?.title?.runs?.firstOrNull()?.text
                        ?: "",
                    author = author,
                    description = content.musicMultiRowListItemRenderer?.description?.runs?.joinToString(
                        separator = ""
                    ) { it.text.toString() } ?: "",
                    thumbnail = content.musicMultiRowListItemRenderer?.thumbnail?.musicThumbnailRenderer?.thumbnail?.thumbnails
                        ?.map {
                            Thumbnail(
                                url = it.url ?: "",
                                width = it.width?.toInt(),
                                height = it.height?.toInt()
                            )
                        }
                        ?: emptyList(),
                    createdDay = content.musicMultiRowListItemRenderer?.subtitle?.runs
                        ?.firstOrNull()?.text ?: "",
                    durationString = parsePodcastDuration(
                        content.musicMultiRowListItemRenderer?.playbackProgress
                            ?.musicPlaybackProgressRenderer?.durationText?.runs
                            ?.getOrNull(1)?.text ?: ""
                    ),
                    videoId = content.musicMultiRowListItemRenderer?.onTap?.watchEndpoint?.videoID ?: ""
                )
            )
        }

        return listEpisode
}

fun List<Thumbnail>.toListThumbnail(): List<Thumbnail> {
    val list = mutableListOf<Thumbnail>()
    this.forEach {
        list.add(it.toThumbnail())
    }
    return list
}

fun Thumbnail.toThumbnail(): Thumbnail {
    return Thumbnail(
        height = this.height ?: 0,
        url = this.url,
        width = this.width ?: 0
    )
}

fun parseContinuationPodcastEpisodes(
    listContent: List<MusicShelfContinuation.Content>?,
    author: String?,
): List<Innertube.Podcast.EpisodeItem> {
    if (listContent == null) {
        return emptyList()
    } else {
        val listEpisode: ArrayList<Innertube.Podcast.EpisodeItem> = arrayListOf()
        listContent.forEach { content ->
            listEpisode.add(
                Innertube.Podcast.EpisodeItem(
                    title =
                        content.musicMultiRowListItemRenderer
                            ?.title
                            ?.runs
                            ?.firstOrNull()
                            ?.text
                            ?: "",
                    author = author,
                    description =
                        content.musicMultiRowListItemRenderer?.description?.runs?.joinToString(
                            separator = "",
                        ) { it.text.toString() } ?: "",
                    thumbnail =
                        content.musicMultiRowListItemRenderer
                            ?.thumbnail
                            ?.musicThumbnailRenderer
                            ?.thumbnail
                            ?.thumbnails
                            ?.map {
                                Thumbnail(
                                    url = it.url ?: "",
                                    width = it.width?.toInt(),
                                    height = it.height?.toInt()
                                )
                            }
                            ?: emptyList<Thumbnail>(),
                    createdDay =
                        content.musicMultiRowListItemRenderer
                            ?.subtitle
                            ?.runs
                            ?.firstOrNull()
                            ?.text
                            ?: "",
                    durationString =
                        parsePodcastDuration(
                            content.musicMultiRowListItemRenderer
                                ?.playbackProgress
                                ?.musicPlaybackProgressRenderer
                                ?.durationText
                                ?.runs
                                ?.getOrNull(1)
                                ?.text
                                ?: ""
                        ),
                    videoId =
                        content.musicMultiRowListItemRenderer
                            ?.onTap
                            ?.watchEndpoint
                            ?.videoID
                            ?: "",
                ),
            )
        }
        return listEpisode
    }
}

fun parsePodcastDuration(ytDuration: String): String {
    val hours = Regex("(\\d+)\\s*hr").find(ytDuration)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val minutes = Regex("(\\d+)\\s*min").find(ytDuration)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    return if (hours > 0) {
        String.format("%d:%02d:00", hours, minutes)
    } else {
        String.format("%02d:00", minutes)
    }
}
