package app.n_zik.innertube.models.renderers

import kotlinx.serialization.Serializable

import app.n_zik.innertube.models.common.Continuation
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.responses.BrowseResponse

@Serializable
data class MusicCarouselShelfRenderer(
    val header: Header?,
    val contents: List<Content>,
    val numItemsPerColumn: String?,
    val continuations: List<Continuation>? = null,
) {
    @Serializable
    data class Content(
        val musicTwoRowItemRenderer: MusicTwoRowItemRenderer?,
        val musicResponsiveListItemRenderer: MusicResponsiveListItemRenderer?,
        val musicNavigationButtonRenderer: MusicNavigationButtonRenderer? = null,
        val musicMultiRowListItemRenderer: MusicShelfRenderer.Content.MusicMultiRowListItemRenderer? = null,
        val continuationItemRenderer: BrowseResponse.ContinuationItemRenderer? = null,
    )

    /** Includes inline tokens when the carousel also supplies metadata continuations. */
    fun nextPageTokens(): List<String> = (
        continuations.orEmpty().map { it.nextContinuationData?.continuation } +
            contents.mapNotNull { it.continuationItemRenderer }.map { it.continuationEndpoint?.continuationCommand?.token }
    ).map { requireNotNull(it?.takeIf(String::isNotBlank)) { "Missing carousel continuation" } }.distinct()

    @Serializable
    data class Header(
        val musicTwoRowItemRenderer: MusicTwoRowItemRenderer?,
        val musicResponsiveListItemRenderer: MusicResponsiveListItemRenderer?,
        val musicCarouselShelfBasicHeaderRenderer: MusicCarouselShelfBasicHeaderRenderer?
    ) {
        @Serializable
        data class MusicCarouselShelfBasicHeaderRenderer(
            val moreContentButton: MoreContentButton?,
            val title: Runs?,
            val strapline: Runs?,
            val thumbnail: ThumbnailRenderer?,
        ) {
            @Serializable
            data class MoreContentButton(
                val buttonRenderer: ButtonRenderer?
            )
        }
    }
}

@Serializable
data class MusicPlaylistShelfRenderer(
    val playlistId: String?,
    val contents: List<MusicShelfRenderer.Content>?,
    val collapsedItemCount: Int?,
    val continuations: List<Continuation>?,
    val targetId: String? = null,
)

@Serializable
data class GridRenderer(
    val items: List<Item>?,
    val header: Header?,
    val continuations: List<Continuation>?,
) {
    @Serializable
    data class Item(
        val musicTwoRowItemRenderer: MusicTwoRowItemRenderer?,
        val musicNavigationButtonRenderer: MusicNavigationButtonRenderer? = null,
        val continuationItemRenderer: BrowseResponse.ContinuationItemRenderer? = null,
    )

    /** Returns each advertised branch in provider order, including inline tokens. */
    fun nextPageTokens(): List<String> = (
        continuations.orEmpty().map { it.nextContinuationData?.continuation } +
            items.orEmpty().mapNotNull { it.continuationItemRenderer }
                .map { it.continuationEndpoint?.continuationCommand?.token }
    ).map { requireNotNull(it?.takeIf(String::isNotBlank)) { "Missing grid continuation" } }.distinct()

    @Serializable
    data class Header(
        val gridHeaderRenderer: GridHeaderRenderer?
    )

    @Serializable
    data class GridHeaderRenderer(
        val title: Runs?
    )
}
