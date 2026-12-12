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
