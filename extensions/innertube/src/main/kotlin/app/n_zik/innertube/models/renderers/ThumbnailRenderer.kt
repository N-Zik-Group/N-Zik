package app.n_zik.innertube.models.renderers

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

import app.n_zik.innertube.models.endpoints.NavigationEndpoint

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class ThumbnailRenderer(
    @JsonNames("croppedSquareThumbnailRenderer")
    val musicThumbnailRenderer: MusicThumbnailRenderer?,
    val croppedSquareThumbnailRenderer: MusicThumbnailRenderer?,
) {
    @Serializable
    data class MusicThumbnailRenderer(
        val thumbnail: Thumbnail?,
        val thumbnailCrop: String?,
        val thumbnailScale: String?,
    ) {
        @Serializable
        data class Thumbnail(
            val thumbnails: List<app.n_zik.innertube.models.renderers.Thumbnail>?
        )

        fun getThumbnailUrl() = thumbnail?.thumbnails?.lastOrNull()?.url
    }
}

@Serializable
data class ThumbnailOverlay(
    val musicItemThumbnailOverlayRenderer: MusicItemThumbnailOverlayRenderer,
) {
    @Serializable
    data class MusicItemThumbnailOverlayRenderer(
        val content: Content,
    ) {
        @Serializable
        data class Content(
            val musicPlayButtonRenderer: MusicPlayButtonRenderer,
        ) {
            @Serializable
            data class MusicPlayButtonRenderer(
                val playNavigationEndpoint: NavigationEndpoint?
            )
        }
    }
}

@Serializable
data class Thumbnail(
    val url: String,
    val height: Int?,
    val width: Int?
)

@Serializable
data class Thumbnails(
    val thumbnails: List<Thumbnail>,
)
