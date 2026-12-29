package app.n_zik.innertube.utils

import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.Thumbnail
import app.n_zik.innertube.models.renderers.ThumbnailRenderer

private typealias FlexColumn = MusicResponsiveListItemRenderer.FlexColumn
private typealias FlexColumnRenderer = MusicResponsiveListItemRenderer.FlexColumn
    .MusicResponsiveListItemFlexColumnRenderer

internal object MusicShelfFixture {
    fun browseEndpoint(browseId: String) = NavigationEndpoint(
        watchEndpoint = null,
        watchPlaylistEndpoint = null,
        browseEndpoint = NavigationEndpoint.Endpoint.Browse(browseId = browseId),
        searchEndpoint = null,
    )

    fun run(text: String, browseId: String? = null) =
        Runs.Run(text = text, navigationEndpoint = browseId?.let(::browseEndpoint))

    fun watchRun(text: String, videoId: String) = Runs.Run(
        text = text,
        navigationEndpoint = NavigationEndpoint(
            watchEndpoint = NavigationEndpoint.Endpoint.Watch(videoId = videoId),
            watchPlaylistEndpoint = null,
            browseEndpoint = null,
            searchEndpoint = null,
        ),
    )

    private fun flexColumn(vararg runs: Runs.Run) =
        FlexColumn(FlexColumnRenderer(Runs(runs.toList())))

    fun songRenderer(byline: List<Runs.Run>, durationText: String?): MusicResponsiveListItemRenderer =
        MusicResponsiveListItemRenderer(
            fixedColumns = durationText?.let {
                listOf(FlexColumn(FlexColumnRenderer(Runs(listOf(Runs.Run(text = it, navigationEndpoint = null))))))
            },
            flexColumns = listOf(
                flexColumn(
                    Runs.Run(
                        text = "Some Song",
                        navigationEndpoint = NavigationEndpoint(
                            watchEndpoint = NavigationEndpoint.Endpoint.Watch(videoId = "vid-1"),
                            watchPlaylistEndpoint = null,
                            browseEndpoint = null,
                            searchEndpoint = null,
                        ),
                    ),
                ),
                flexColumn(*byline.toTypedArray()),
                flexColumn(run("Some Album", browseId = "album-1")),
            ),
            thumbnail = ThumbnailRenderer(
                musicThumbnailRenderer = ThumbnailRenderer.MusicThumbnailRenderer(
                    thumbnail = ThumbnailRenderer.MusicThumbnailRenderer.Thumbnail(
                        thumbnails = listOf(
                            Thumbnail(url = "https://i.ytimg.com/vi/vid-1/hqdefault.jpg", height = 96, width = 96),
                        ),
                    ),
                    thumbnailCrop = null,
                    thumbnailScale = null,
                ),
                croppedSquareThumbnailRenderer = null,
            ),
            navigationEndpoint = NavigationEndpoint(
                watchEndpoint = NavigationEndpoint.Endpoint.Watch(videoId = "vid-1"),
                watchPlaylistEndpoint = null,
                browseEndpoint = null,
                searchEndpoint = null,
            ),
            badges = null,
            playlistItemData = MusicResponsiveListItemRenderer.PlaylistItemData(
                playlistSetVideoId = null,
                videoId = "vid-1",
            ),
        )
}
