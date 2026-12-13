package app.n_zik.innertube.models

import kotlinx.serialization.Serializable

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
