package app.n_zik.innertube.browse

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.Innertube.Info
import app.n_zik.innertube.Innertube.Mood
import app.n_zik.innertube.models.renderers.MusicNavigationButtonRenderer
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.responses.PlaylistPanelVideoRenderer
import app.n_zik.innertube.models.renderers.SectionListRenderer

internal fun songWatchId(info: Info<NavigationEndpoint.Endpoint.Watch>?): String =
    info?.endpoint?.videoId ?: ""

internal fun requiredWatchId(info: Info<NavigationEndpoint.Endpoint.Watch>?): String =
    // A video without its watch ID cannot supply a playable item key.
    info!!.endpoint!!.videoId!!

internal fun requiredBrowseId(info: Info<NavigationEndpoint.Endpoint.Browse>?): String =
    // Incomplete browse items have no valid navigation key.
    info!!.endpoint!!.browseId!!

internal fun rendererTitle(info: Info<*>?): String? = info?.name

internal fun isOfficialMusicVideo(info: Info<NavigationEndpoint.Endpoint.Watch>?): Boolean =
    info?.endpoint?.type == "MUSIC_VIDEO_TYPE_OMV"

internal fun isUserGeneratedContent(info: Info<NavigationEndpoint.Endpoint.Watch>?): Boolean =
    info?.endpoint?.type == "MUSIC_VIDEO_TYPE_UGC"

internal fun parseChip(renderer: SectionListRenderer.Header.ChipCloudRenderer.Chip): Innertube.Chip? {
    val chip = renderer.chipCloudChipRenderer
    return Innertube.Chip(
        title = chip.text?.runs?.firstOrNull()?.text ?: return null,
        endpoint = chip.navigationEndpoint?.browseEndpoint,
        deselectEndpoint = chip.onDeselectedCommand?.browseEndpoint,
    )
}

internal fun parseQueueSong(renderer: PlaylistPanelVideoRenderer): Innertube.SongItem {
    val watchEndpoint = renderer.navigationEndpoint?.watchEndpoint
    requireNotNull(watchEndpoint?.videoId)

    val authors = mutableListOf<Innertube.Info<NavigationEndpoint.Endpoint.Browse>>()
    var album: Innertube.Info<NavigationEndpoint.Endpoint.Browse>? = null
    renderer.longBylineText?.runs
        ?.groupBy { run ->
            run.navigationEndpoint?.browseEndpoint?.browseEndpointContextSupportedConfigs
                ?.browseEndpointContextMusicConfig?.pageType
        }
        ?.forEach { (pageType, runs) ->
            when (pageType) {
                "MUSIC_PAGE_TYPE_ARTIST" -> authors.addAll(runs.map { Innertube.Info(it) })
                "MUSIC_PAGE_TYPE_ALBUM" -> album = runs.firstOrNull()?.let { Innertube.Info(it) }
                else -> Unit
            }
        }

    return Innertube.SongItem(
        info = Innertube.Info(name = renderer.title?.text.orEmpty(), endpoint = watchEndpoint),
        authors = authors,
        album = album,
        durationText = renderer.lengthText?.text,
        thumbnail = renderer.thumbnail?.thumbnails?.maxByOrNull { it.height ?: 0 },
        explicit = renderer.badges.any { it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE" },
    )
}

internal fun parseMood(renderer: MusicNavigationButtonRenderer): Mood.Item? {
    return Mood.Item(
        title = renderer.buttonText.runs.firstOrNull()?.text ?: return null,
        stripeColor = renderer.solid?.leftStripeColor ?: return null,
        endpoint = renderer.clickCommand.browseEndpoint ?: return null,
    )
}
