package app.n_zik.innertube.models.v0624.podcasts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Menu (
    val menuRenderer: MenuMenuRenderer? = null
)

@Serializable
data class MenuMenuRenderer (
    val items: List<PurpleItem>? = null,
    val trackingParams: String? = null,
    val accessibility: AccessibilityPauseDataClass? = null
)

@Serializable
data class AccessibilityPauseDataClass (
    val accessibilityData: AccessibilityAccessibilityData? = null
)

@Serializable
data class AccessibilityAccessibilityData (
    val label: String? = null
)

@Serializable
data class PurpleItem (
    val menuServiceItemRenderer: MenuItemRenderer? = null,
    val menuNavigationItemRenderer: MenuItemRenderer? = null
)

@Serializable
data class MenuItemRenderer (
    val text: SubtitleClass? = null,
    val icon: Icon? = null,
    val navigationEndpoint: MenuNavigationItemRendererNavigationEndpoint? = null,
    val trackingParams: String? = null,
    val serviceEndpoint: ServiceEndpoint? = null
)

@Serializable
data class Icon (
    val iconType: IconType? = null
)

@Serializable
enum class IconType(val value: String) {
    @SerialName("ADD_TO_PLAYLIST") AddToPlaylist("ADD_TO_PLAYLIST"),
    @SerialName("ADD_TO_REMOTE_QUEUE") AddToRemoteQueue("ADD_TO_REMOTE_QUEUE"),
    @SerialName("CHECK") Check("CHECK"),
    @SerialName("BOOKMARK_BORDER") BookmarkBorder("BOOKMARK_BORDER"),
    @SerialName("BOOKMARK") Bookmark("BOOKMARK"),
    @SerialName("COLLAPSE") Collapse("COLLAPSE"),
    @SerialName("EXPAND") Expand("EXPAND"),
    @SerialName("LIBRARY_ADD") LibraryAdd("LIBRARY_ADD"),
    @SerialName("LIBRARY_SAVED") LibrarySaved("LIBRARY_SAVED"),
    @SerialName("PAUSE") Pause("PAUSE"),
    @SerialName("PLAY_ARROW") PlayArrow("PLAY_ARROW"),
    @SerialName("QUEUE_PLAY_NEXT") QueuePlayNext("QUEUE_PLAY_NEXT"),
    @SerialName("SHARE") Share("SHARE"),
    @SerialName("VOLUME_UP") VolumeUp("VOLUME_UP");
}

@Serializable
data class MenuNavigationItemRendererNavigationEndpoint (
    val clickTrackingParams: String? = null,
    val modalEndpoint: ModalEndpoint? = null,
    val shareEntityEndpoint: ShareEntityEndpoint? = null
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
    val title: SubtitleClass? = null,
    val content: SubtitleClass? = null,
    val button: ModalWithTitleAndButtonRendererButton? = null
)

@Serializable
data class ModalWithTitleAndButtonRendererButton (
    val buttonRenderer: PurpleButtonRenderer? = null
)

@Serializable
data class PurpleButtonRenderer (
    val style: StyleEnum? = null,
    val isDisabled: Boolean? = null,
    val text: SubtitleClass? = null,
    val navigationEndpoint: ButtonRendererNavigationEndpoint? = null,
    val trackingParams: String? = null
)

@Serializable
data class ButtonRendererNavigationEndpoint (
    val clickTrackingParams: String? = null,
    val signInEndpoint: SignInEndpoint? = null
)

@Serializable
data class SignInEndpoint (
    val hack: Boolean? = null
)

@Serializable
enum class StyleEnum(val value: String) {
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
data class ServiceEndpoint (
    val clickTrackingParams: String? = null,
    val queueAddEndpoint: QueueAddEndpoint? = null
)

@Serializable
data class QueueAddEndpoint (
    val queueTarget: QueueTarget? = null,
    val queueInsertPosition: QueueInsertPosition? = null,
    val commands: List<CommandElement>? = null
)

@Serializable
data class CommandElement (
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
    val successResponseText: SubtitleClass? = null,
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
    val watchEndpoint: OnEmptyQueueWatchEndpoint? = null
)

@Serializable
data class OnEmptyQueueWatchEndpoint (
    @SerialName("videoId")
    val videoID: String? = null
)

@Serializable
data class OnTap (
    val clickTrackingParams: String? = null,
    val watchEndpoint: OnTapWatchEndpoint? = null
)

@Serializable
data class OnTapWatchEndpoint (
    @SerialName("videoId")
    val videoID: String? = null,

    //@SerialName("playlistId")
    //val playlistID: PlaylistID? = null,

    val index: Long? = null,
    //val params: Params? = null,
    //val loggingContext: LoggingContext? = null,
    val watchEndpointMusicSupportedConfigs: WatchEndpointMusicSupportedConfigs? = null
)
/*
@Serializable
data class LoggingContext (
    val vssLoggingContext: VssLoggingContext? = null
)

@Serializable
data class VssLoggingContext (
    val serializedContextData: SerializedContextData? = null
)

@Serializable
enum class SerializedContextData(val value: String) {
    @SerialName("GiJQTDlLMGZ5dE5GMjhNTHNOWTY4M09tMmJDLU9aRmc3QWYy") GiJQTDLLMGZ5DE5GMjhNTHNOWTY4M09TMmJDLU9ARmc3QWYy("GiJQTDlLMGZ5dE5GMjhNTHNOWTY4M09tMmJDLU9aRmc3QWYy");
}
 */
/*
@Serializable
enum class Params(val value: String) {
    @SerialName("8gEDmAEI8gQECAEQAYoFAgg2") The8GEDmAEI8GQECAEQAYoFAgg2("8gEDmAEI8gQECAEQAYoFAgg2");
}

 */

/*
@Serializable
enum class PlaylistID(val value: String) {
    @SerialName("PL9K0fytNF28MLsNY683Om2bC-OZFg7Af2") PL9K0FytNF28MLsNY683Om2BCOZFg7Af2("PL9K0fytNF28MLsNY683Om2bC-OZFg7Af2");
}

 */

@Serializable
data class WatchEndpointMusicSupportedConfigs (
    val watchEndpointMusicConfig: WatchEndpointMusicConfig? = null
)

@Serializable
data class WatchEndpointMusicConfig (
    val musicVideoType: MusicVideoType? = null
)

@Serializable
enum class MusicVideoType(val value: String) {
    @SerialName("MUSIC_VIDEO_TYPE_PODCAST_EPISODE") MusicVideoTypePodcastEpisode("MUSIC_VIDEO_TYPE_PODCAST_EPISODE");
}
