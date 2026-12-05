package app.n_zik.innertube.models.v0624.charts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MusicResponsiveListItemRendererMenu (
    val menuRenderer: PurpleMenuRenderer? = null
)

@Serializable
data class PurpleMenuRenderer (
    val items: List<ItemElement>? = null,
    val trackingParams: String? = null,
    val accessibility: AccessibilityData? = null,
    val topLevelButtons: List<TopLevelButton>? = null
)

@Serializable
data class ItemElement (
    val menuNavigationItemRenderer: MenuItemRenderer? = null,
    val toggleMenuServiceItemRenderer: ToggleMenuServiceItemRenderer? = null,
    val menuServiceItemRenderer: MenuItemRenderer? = null
)

@Serializable
data class MenuItemRenderer (
    val text: TextClass? = null,
    //val icon: Icon? = null,
    val navigationEndpoint: MenuNavigationItemRendererNavigationEndpoint? = null,
    val trackingParams: String? = null,
    val serviceEndpoint: ServiceEndpoint? = null
)

@Serializable
data class MenuNavigationItemRendererNavigationEndpoint (
    val clickTrackingParams: String? = null,
    val watchPlaylistEndpoint: WatchPlaylistEndpoint? = null,
    val shareEntityEndpoint: ShareEntityEndpoint? = null,
    val watchEndpoint: WatchEndpoint? = null,
    val modalEndpoint: ModalEndpoint? = null,
    val browseEndpoint: NavigationEndpointBrowseEndpoint? = null
)

@Serializable
data class ModalEndpoint (
    val modal: Modal? = null
)

@Serializable
data class Modal (
    val modalWithTitleAndButtonRenderer: ModalWithTitleAndButtonRenderer? = null
)

@Serializable
data class ModalWithTitleAndButtonRenderer (
    val title: TextClass? = null,
    val content: TextClass? = null,
    val button: Button? = null
)

@Serializable
data class Button (
    val buttonRenderer: ButtonButtonRenderer? = null
)

@Serializable
data class ButtonButtonRenderer (
    val style: Style? = null,
    val isDisabled: Boolean? = null,
    val text: TextClass? = null,
    val navigationEndpoint: FluffyNavigationEndpoint? = null,
    val trackingParams: String? = null
)

@Serializable
data class FluffyNavigationEndpoint (
    val clickTrackingParams: String? = null,
    val signInEndpoint: MusicMenuItemDividerRenderer? = null
)

@Serializable
data class MusicMenuItemDividerRenderer (
    val hack: Boolean? = null
)

@Serializable
enum class Style(val value: String) {
    @SerialName("STYLE_BLUE_TEXT") StyleBlueText("STYLE_BLUE_TEXT");
}

@Serializable
data class ShareEntityEndpoint (
    val serializedShareEntity: String? = null,
    val sharePanelType: SharePanelType? = null
)

@Serializable
enum class SharePanelType(val value: String) {
    @SerialName("SHARE_PANEL_TYPE_UNIFIED_SHARE_PANEL") SharePanelTypeUnifiedSharePanel("SHARE_PANEL_TYPE_UNIFIED_SHARE_PANEL");
}

@Serializable
data class WatchPlaylistEndpoint (
    @SerialName("playlistId")
    val playlistID: String? = null,

    //val params: Params? = null
)

@Serializable
data class ServiceEndpoint (
    val clickTrackingParams: String? = null,
    val queueAddEndpoint: QueueAddEndpoint? = null
)

@Serializable
data class QueueAddEndpoint (
    val queueTarget: QueueTarget? = null,
    val queueInsertPosition: QueueInsertPosition? = null,
    val commands: List<QueueAddEndpointCommand>? = null
)

@Serializable
data class QueueAddEndpointCommand (
    val clickTrackingParams: String? = null,
    val addToToastAction: AddToToastAction? = null
)

@Serializable
data class AddToToastAction (
    val item: AddToToastActionItem? = null
)

@Serializable
data class AddToToastActionItem (
    val notificationTextRenderer: NotificationTextRenderer? = null
)

@Serializable
data class NotificationTextRenderer (
    val successResponseText: TextClass? = null,
    val trackingParams: String? = null
)

@Serializable
enum class QueueInsertPosition(val value: String) {
    @SerialName("INSERT_AFTER_CURRENT_VIDEO") InsertAfterCurrentVideo("INSERT_AFTER_CURRENT_VIDEO"),
    @SerialName("INSERT_AT_END") InsertAtEnd("INSERT_AT_END");
}

@Serializable
data class QueueTarget (
    @SerialName("videoId")
    val videoID: String? = null,

    val onEmptyQueue: OnEmptyQueue? = null
)

@Serializable
data class OnEmptyQueue (
    val clickTrackingParams: String? = null,
    val watchEndpoint: PlaylistItemData? = null
)

@Serializable
data class PlaylistItemData (
    @SerialName("videoId")
    val videoID: String? = null
)

@Serializable
data class ToggleMenuServiceItemRenderer (
    val defaultText: TextClass? = null,
    //val defaultIcon: Icon? = null,
    val defaultServiceEndpoint: DefaultServiceEndpoint? = null,
    val toggledText: TextClass? = null,
    //val toggledIcon: Icon? = null,
    val trackingParams: String? = null
)

@Serializable
data class DefaultServiceEndpoint (
    val clickTrackingParams: String? = null,
    val modalEndpoint: ModalEndpoint? = null
)

@Serializable
data class TopLevelButton (
    val likeButtonRenderer: LikeButtonRenderer? = null
)

@Serializable
data class LikeButtonRenderer (
    val target: PlaylistItemData? = null,
    val likeStatus: LikeStatus? = null,
    val trackingParams: String? = null,
    val likesAllowed: Boolean? = null,
    val dislikeNavigationEndpoint: DefaultServiceEndpoint? = null,
    val likeCommand: DefaultServiceEndpoint? = null
)

@Serializable
enum class LikeStatus(val value: String) {
    @SerialName("INDIFFERENT") Indifferent("INDIFFERENT");
}
