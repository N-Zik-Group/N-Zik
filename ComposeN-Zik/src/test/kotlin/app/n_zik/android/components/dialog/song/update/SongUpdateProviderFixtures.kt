package app.n_zik.android.components.dialog.song.update

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.models.Thumbnail
import app.n_zik.innertube.requests.song

internal object SongUpdateProviderFixtures {

    fun author(name: String, browseId: String? = null) =
        Innertube.Info<NavigationEndpoint.Endpoint.Browse>(
            name = name,
            endpoint = browseId?.let { NavigationEndpoint.Endpoint.Browse(browseId = it) }
        )

    fun songItem(
        title: String,
        authors: List<Innertube.Info<NavigationEndpoint.Endpoint.Browse>>,
        thumbnailUrl: String? = null
    ) = Innertube.SongItem(
        info = Innertube.Info(
            name = title,
            endpoint = NavigationEndpoint.Endpoint.Watch(
                videoId = "video_00001",
                watchEndpointMusicSupportedConfigs = NavigationEndpoint.Endpoint.Watch.WatchEndpointMusicSupportedConfigs(
                    NavigationEndpoint.Endpoint.Watch.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig("MUSIC_VIDEO_TYPE_ATV")
                )
            )
        ),
        authors = authors,
        album = null,
        durationText = null,
        thumbnail = thumbnailUrl?.let {
            Thumbnail(url = it, height = null, width = null)
        }
    )

    /** MockK's suspend-mocking support unwraps any `returns` value that is itself a `kotlin.Result` one level, which collides with `Innertube.song`'s `Result<SongItem?>?`-typed return; wrapping the intended value in one extra `Result.success(...)` layer absorbs that single unwrap. */
    @Suppress("UNCHECKED_CAST")
    fun fetchResult(value: Result<Innertube.SongItem?>): Result<Innertube.SongItem?>? =
        Result.success(value) as Result<Innertube.SongItem?>?
}
