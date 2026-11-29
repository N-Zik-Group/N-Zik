package app.n_zik.innertube.models

import kotlinx.serialization.Serializable

@Serializable
data class GridRenderer(
    val items: List<Item>?,
    val header: Header?,
    val continuations: List<Continuation>?,
) {
    @Serializable
    data class Item(
        val musicTwoRowItemRenderer: MusicTwoRowItemRenderer?,
        val continuationItemRenderer: BrowseResponse.ContinuationItemRenderer? = null,
    )

    fun nextPageToken(): String? = continuations?.getContinuation()
        ?: items.orEmpty().asReversed().firstNotNullOfOrNull {
            it.continuationItemRenderer?.continuationEndpoint?.continuationCommand?.token
        }

    @Serializable
    data class Header(
        val gridHeaderRenderer: GridHeaderRenderer?
    )

    @Serializable
    data class GridHeaderRenderer(
        val title: Runs?
    )
}
