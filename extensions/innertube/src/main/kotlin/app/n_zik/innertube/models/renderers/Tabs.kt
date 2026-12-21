package app.n_zik.innertube.models.renderers

import kotlinx.serialization.Serializable

import app.n_zik.innertube.models.endpoints.NavigationEndpoint

@Serializable
data class Tabs(
    val tabs: List<Tab>?
) {
    @Serializable
    data class Tab(
        val tabRenderer: TabRenderer?
    ) {
        @Serializable
        data class TabRenderer(
            val content: Content?,
            val title: String?,
            val tabIdentifier: String?,
            val endpoint: NavigationEndpoint? = null,
        ) {
            @Serializable
            data class Content(
                val sectionListRenderer: SectionListRenderer?,
            )
        }
    }
}

@Serializable
data class TwoColumnBrowseResultsRenderer(
    val tabs: List<Tabs.Tab>?,
    val secondaryContents: Tabs.Tab.TabRenderer.Content?
)
