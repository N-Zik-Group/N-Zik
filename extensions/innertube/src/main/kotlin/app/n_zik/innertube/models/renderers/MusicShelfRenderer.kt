package app.n_zik.innertube.models.renderers

import kotlinx.serialization.Serializable

import app.n_zik.innertube.models.common.Continuation
import app.n_zik.innertube.models.common.Run
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.common.splitBySeparator
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.endpoints.WatchEndpoint

@Serializable
data class MusicShelfRenderer(
    val bottomEndpoint: NavigationEndpoint?,
    val contents: List<Content>?,
    val continuations: List<Continuation>?,
    val title: Runs?,
    val targetId: String? = null,
) {
    @Serializable
    data class Content(
        val musicResponsiveListItemRenderer: MusicResponsiveListItemRenderer?,
        val musicMultiRowListItemRenderer: MusicMultiRowListItemRenderer?,
        val continuationItemRenderer: ContinuationItemRenderer?,
    ) {
        @Serializable
        data class ContinuationItemRenderer (
            val trigger: String? = null,
            val continuationEndpoint: ContinuationEndpoint? = null
        )
        @Serializable
        data class ContinuationEndpoint (
            val clickTrackingParams: String? = null,
            val continuationCommand: ContinuationCommand? = null
        )
        @Serializable
        data class ContinuationCommand (
            val token: String? = null,
            val request: String? = null
        )

        @Serializable
        data class MusicMultiRowListItemRenderer(
            val description: Description?,
            val subtitle: Subtitle?,
            val title: Title?,
            val thumbnail: Thumbnail?,
            val onTap: OnTap?,
            val secondTitle: Title? = null,
            val playbackProgress: PlaybackProgress? = null,
        ) {
            @Serializable
            data class Description(
                val runs: List<Run>?,
            )

            @Serializable
            data class Subtitle(
                val runs: List<Run>?,
            )

            @Serializable
            data class Title(
                val runs: List<Run>?,
            )

            @Serializable
            data class Thumbnail(
                val musicThumbnailRenderer: ThumbnailRenderer.MusicThumbnailRenderer?,
            )

            @Serializable
            data class PlaybackProgress(val musicPlaybackProgressRenderer: Renderer? = null) {
                @Serializable
                data class Renderer(val durationText: Runs? = null)
            }

            @Serializable
            data class OnTap(
                val watchEndpoint: WatchEndpoint?,
            )
        }

        val runs: Pair<List<Runs.Run>, List<List<Runs.Run>>>
            get() = (musicResponsiveListItemRenderer
                ?.flexColumns
                ?.firstOrNull()
                ?.musicResponsiveListItemFlexColumnRenderer
                ?.text
                ?.runs
                ?: emptyList()) to
                    (musicResponsiveListItemRenderer
                        ?.flexColumns
                        ?.getOrNull(1)
                        ?.musicResponsiveListItemFlexColumnRenderer
                        ?.text
                        ?.splitBySeparator()
                        ?: emptyList()
                            )

        val thumbnail: Thumbnail?
            get() = musicResponsiveListItemRenderer
                ?.thumbnail
                ?.musicThumbnailRenderer
                ?.thumbnail
                ?.thumbnails
                ?.firstOrNull()
    }
}

/** Skips unsupported and empty continuation entries. */
fun List<Continuation>.getContinuation() =
    firstNotNullOfOrNull { it.nextContinuationData?.continuation?.takeIf(String::isNotBlank) }

/** Returns the first usable inline continuation. */
@JvmName("getContentContinuation")
fun List<MusicShelfRenderer.Content>.getContinuation(): String? =
    firstNotNullOfOrNull {
        it.continuationItemRenderer?.continuationEndpoint?.continuationCommand?.token?.takeIf(String::isNotBlank)
    }
