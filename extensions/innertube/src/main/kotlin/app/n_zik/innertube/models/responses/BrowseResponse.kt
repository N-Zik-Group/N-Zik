package app.n_zik.innertube.models.responses

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

import app.n_zik.innertube.models.common.Continuation
import app.n_zik.innertube.models.common.Menu
import app.n_zik.innertube.models.common.ResponseContext
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.renderers.ButtonRenderer
import app.n_zik.innertube.models.renderers.GridRenderer
import app.n_zik.innertube.models.renderers.MusicCarouselShelfRenderer
import app.n_zik.innertube.models.renderers.MusicDetailHeaderRenderer
import app.n_zik.innertube.models.renderers.MusicEditablePlaylistDetailHeaderRenderer
import app.n_zik.innertube.models.renderers.MusicNavigationButtonRenderer
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.models.renderers.MusicTwoRowItemRenderer
import app.n_zik.innertube.models.renderers.SectionListRenderer
import app.n_zik.innertube.models.renderers.SubscriptionButton
import app.n_zik.innertube.models.renderers.Tabs
import app.n_zik.innertube.models.renderers.ThumbnailRenderer
import app.n_zik.innertube.models.renderers.TwoColumnBrowseResultsRenderer

@Serializable
data class BrowseResponse(
    val contents: Contents?,
    val continuationContents: ContinuationContents?,
    val header: Header?,
    val microformat: Microformat?,
    val responseContext: ResponseContext?,
    val background: ThumbnailRenderer?,
    val onResponseReceivedActions: List<OnResponseReceivedAction>?,
    val onResponseReceivedCommands: List<OnResponseReceivedAction>? = null,
) {
    @Serializable
    data class OnResponseReceivedAction (
        val clickTrackingParams: String?,
        val appendContinuationItemsAction: AppendContinuationItemsAction?
    )
    @Serializable
    data class AppendContinuationItemsAction (
        val continuationItems: List<ContinuationItem>?,
        val targetId: String? = null,
    )
    @Serializable
    data class ContinuationItem (
        val musicResponsiveListItemRenderer: MusicResponsiveListItemRenderer? = null,
        val continuationItemRenderer: ContinuationItemRenderer? = null,
        val musicTwoRowItemRenderer: MusicTwoRowItemRenderer? = null,
        val musicMultiRowListItemRenderer: MusicShelfRenderer.Content.MusicMultiRowListItemRenderer? = null,
        val musicNavigationButtonRenderer: MusicNavigationButtonRenderer? = null,
    )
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
    data class Contents(
        val singleColumnBrowseResultsRenderer: Tabs?,
        val twoColumnBrowseResultsRenderer: TwoColumnBrowseResultsRenderer?,
        val sectionListRenderer: SectionListRenderer?,
    )

    @Serializable
    data class Header @OptIn(ExperimentalSerializationApi::class) constructor(
        @JsonNames("musicVisualHeaderRenderer")
        val musicImmersiveHeaderRenderer: MusicImmersiveHeaderRenderer?,
        val musicDetailHeaderRenderer: MusicDetailHeaderRenderer?,
        val musicVisualHeaderRenderer: MusicVisualHeaderRenderer?,
        val musicHeaderRenderer: MusicHeaderRenderer?,
        val musicEditablePlaylistDetailHeaderRenderer: MusicEditablePlaylistDetailHeaderRenderer?,
    ) {

        @Serializable
        data class MusicVisualHeaderRenderer(
            val title: Runs?,
            val foregroundThumbnail: ThumbnailRenderer?,
            val thumbnail: ThumbnailRenderer?,
            val monthlyListenerCount: Runs?,
        )

        @Serializable
        data class MusicImmersiveHeaderRenderer(
            val description: Runs?,
            val playButton: PlayButton?,
            val startRadioButton: StartRadioButton?,
            val thumbnail: ThumbnailRenderer?,
            val foregroundThumbnail: ThumbnailRenderer?,
            val title: Runs?,
            val subscriptionButton: SubscriptionButton?,
            val monthlyListenerCount: Runs?,
        ) {
            @Serializable
            data class PlayButton(
                val buttonRenderer: ButtonRenderer?
            )

            @Serializable
            data class StartRadioButton(
                val buttonRenderer: ButtonRenderer?
            )

        }

        @Serializable
        data class Buttons(
            val menuRenderer: Menu.MenuRenderer?,
        )

        @Serializable
        data class MusicThumbnail(
            val url: String?,
        )

        @Serializable
        data class MusicThumbnailRenderer(
            val musicThumbnailRenderer: MusicThumbnailRenderer?,
            val thumbnails: List<MusicThumbnail>?,
        )

        @Serializable
        data class MusicHeaderRenderer(
            val buttons: List<Buttons>?,
            val title: Runs?,
            val thumbnail: MusicThumbnailRenderer?,
            val subtitle: Runs?,
            val secondSubtitle: Runs?,
            val straplineTextOne: Runs?,
            val straplineThumbnail: MusicThumbnailRenderer?,
        )
    }

    @Serializable
    data class Microformat(
        val microformatDataRenderer: MicroformatDataRenderer?
    ) {
        @Serializable
        data class MicroformatDataRenderer(
            val urlCanonical: String?
        )
    }

    @Serializable
    data class ContinuationContents(
        val sectionListContinuation: SectionListContinuation?,
        val musicPlaylistShelfContinuation: MusicPlaylistShelfContinuation?,
        val gridContinuation: GridRenderer?,
        val musicCarouselShelfContinuation: MusicCarouselShelfRenderer? = null,
        val musicShelfContinuation: MusicShelfRenderer?,
    ) {
        @Serializable
        data class SectionListContinuation(
            val contents: List<SectionListRenderer.Content>?,
            val continuations: List<Continuation>?,
            val targetId: String? = null,
        )

        @Serializable
        data class MusicPlaylistShelfContinuation(
            val contents: List<MusicShelfRenderer.Content>?,
            val continuations: List<Continuation>?,
            val playlistId: String? = null,
            val targetId: String? = null,
        )
    }

}
