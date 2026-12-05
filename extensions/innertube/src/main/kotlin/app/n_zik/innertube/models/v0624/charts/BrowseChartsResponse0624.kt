package app.n_zik.innertube.models.v0624.charts

// To parse the JSON, install kotlin's serialization plugin and do:
//
// val json                 = Json { allowStructuredMapKeys = true }
// val browseChartsResponse = json.parse(BrowseChartsResponse.serializer(), jsonString)

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class BrowseChartsResponse0624 (
    val contents: Contents? = null,
    val header: BrowseChartsResponseHeader? = null,
    val trackingParams: String? = null,
    val frameworkUpdates: FrameworkUpdates? = null
)

@Serializable
data class Contents (
    val singleColumnBrowseResultsRenderer: SingleColumnBrowseResultsRenderer? = null
)

@Serializable
data class SingleColumnBrowseResultsRenderer (
    val tabs: List<Tab>? = null
)

@Serializable
data class Tab (
    val tabRenderer: TabRenderer? = null
)

@Serializable
data class TabRenderer (
    val content: TabRendererContent? = null,
    val trackingParams: String? = null
)

@Serializable
data class TabRendererContent (
    val sectionListRenderer: SectionListRenderer? = null
)

@Serializable
data class SectionListRenderer (
    val contents: List<SectionListRendererContent>? = null,
    val trackingParams: String? = null
)

@Serializable
data class SectionListRendererContent (
    val musicShelfRenderer: MusicShelfRenderer? = null,
    val musicCarouselShelfRenderer: MusicCarouselShelfRenderer? = null
)

@Serializable
data class MusicCarouselShelfRenderer (
    val header: MusicCarouselShelfRendererHeader? = null,
    val contents: List<MusicCarouselShelfRendererContent>? = null,
    val trackingParams: String? = null,
    val itemSize: String? = null,
    val numItemsPerColumn: String? = null
)

@Serializable
data class MusicCarouselShelfRendererContent (
    val musicTwoRowItemRenderer: MusicTwoRowItemRenderer? = null,
    val musicResponsiveListItemRenderer: MusicResponsiveListItemRenderer? = null
)

@Serializable
data class MusicResponsiveListItemRenderer (
    val trackingParams: String? = null,
    val thumbnail: ThumbnailRendererClass? = null,
    val flexColumns: List<FlexColumn>? = null,
    val menu: MusicResponsiveListItemRendererMenu? = null,
    val flexColumnDisplayStyle: String? = null,
    val navigationEndpoint: MusicResponsiveListItemRendererNavigationEndpoint? = null,
    val itemHeight: ItemHeight? = null,
    val customIndexColumn: CustomIndexColumn? = null,
    val overlay: Overlay? = null,
    val playlistItemData: PlaylistItemData? = null
)

@Serializable
data class CustomIndexColumn (
    val musicCustomIndexColumnRenderer: MusicCustomIndexColumnRenderer? = null
)

@Serializable
data class MusicCustomIndexColumnRenderer (
    val text: TextClass? = null,
    //val icon: Icon? = null,
    //val iconColorStyle: IconColorStyle? = null,
    val accessibilityData: AccessibilityData? = null
)

@Serializable
data class AccessibilityData (
    val accessibilityData: AccessibilityDataAccessibilityData? = null
)

@Serializable
data class AccessibilityDataAccessibilityData (
    val label: String? = null
)
/*
@Serializable
data class Icon (
    val iconType: IconType? = null
)


@Serializable
enum class IconType(val value: String) {
    @SerialName("ADD_TO_PLAYLIST") AddToPlaylist("ADD_TO_PLAYLIST"),
    @SerialName("ADD_TO_REMOTE_QUEUE") AddToRemoteQueue("ADD_TO_REMOTE_QUEUE"),
    @SerialName("ARROW_CHART_NEUTRAL") ArrowChartNeutral("ARROW_CHART_NEUTRAL"),
    @SerialName("ARROW_DROP_DOWN") ArrowDropDown("ARROW_DROP_DOWN"),
    @SerialName("ARROW_DROP_UP") ArrowDropUp("ARROW_DROP_UP"),
    @SerialName("ARTIST") Artist("ARTIST"),
    @SerialName("CHECK") Check("CHECK"),
    @SerialName("FAVORITE") Favorite("FAVORITE"),
    @SerialName("MIX") Mix("MIX"),
    @SerialName("MUSIC_SHUFFLE") MusicShuffle("MUSIC_SHUFFLE"),
    @SerialName("PAUSE") Pause("PAUSE"),
    @SerialName("PLAY_ARROW") PlayArrow("PLAY_ARROW"),
    @SerialName("QUEUE_PLAY_NEXT") QueuePlayNext("QUEUE_PLAY_NEXT"),
    @SerialName("SHARE") Share("SHARE"),
    @SerialName("SUBSCRIBE") Subscribe("SUBSCRIBE"),
    @SerialName("UNFAVORITE") Unfavorite("UNFAVORITE"),
    @SerialName("VOLUME_UP") VolumeUp("VOLUME_UP");
}

@Serializable
enum class IconColorStyle(val value: String) {
    @SerialName("CUSTOM_INDEX_COLUMN_ICON_COLOR_STYLE_GREEN") CustomIndexColumnIconColorStyleGreen("CUSTOM_INDEX_COLUMN_ICON_COLOR_STYLE_GREEN"),
    @SerialName("CUSTOM_INDEX_COLUMN_ICON_COLOR_STYLE_GREY") CustomIndexColumnIconColorStyleGrey("CUSTOM_INDEX_COLUMN_ICON_COLOR_STYLE_GREY"),
    @SerialName("CUSTOM_INDEX_COLUMN_ICON_COLOR_STYLE_RED") CustomIndexColumnIconColorStyleRed("CUSTOM_INDEX_COLUMN_ICON_COLOR_STYLE_RED");
}

 */
@Serializable
data class TextClass (
    val runs: List<DefaultTextRun>? = null
)

@Serializable
data class DefaultTextRun (
    val text: String? = null
)

@Serializable
data class FlexColumn (
    val musicResponsiveListItemFlexColumnRenderer: MusicResponsiveListItemFlexColumnRenderer? = null
)

@Serializable
data class MusicResponsiveListItemFlexColumnRenderer (
    val text: Text? = null,
    val displayPriority: DisplayPriority? = null
)

@Serializable
enum class DisplayPriority(val value: String) {
    @SerialName("MUSIC_RESPONSIVE_LIST_ITEM_COLUMN_DISPLAY_PRIORITY_HIGH") MusicResponsiveListItemColumnDisplayPriorityHigh("MUSIC_RESPONSIVE_LIST_ITEM_COLUMN_DISPLAY_PRIORITY_HIGH"),
    @SerialName("MUSIC_RESPONSIVE_LIST_ITEM_COLUMN_DISPLAY_PRIORITY_MEDIUM") MusicResponsiveListItemColumnDisplayPriorityMedium("MUSIC_RESPONSIVE_LIST_ITEM_COLUMN_DISPLAY_PRIORITY_MEDIUM");
}

@Serializable
data class Text (
    val runs: List<PurpleRun>? = null
)

@Serializable
data class PurpleRun (
    val text: String? = null,
    val navigationEndpoint: PurpleNavigationEndpoint? = null
)

@Serializable
data class PurpleNavigationEndpoint (
    val clickTrackingParams: String? = null,
    val watchEndpoint: WatchEndpoint? = null,
    val browseEndpoint: NavigationEndpointBrowseEndpoint? = null
)

@Serializable
data class NavigationEndpointBrowseEndpoint (
    @SerialName("browseId")
    val browseID: String? = null,

    //val browseEndpointContextSupportedConfigs: BrowseEndpointContextSupportedConfigs? = null
)
/*
@Serializable
data class BrowseEndpointContextSupportedConfigs (
    val browseEndpointContextMusicConfig: BrowseEndpointContextMusicConfig? = null
)

@Serializable
data class BrowseEndpointContextMusicConfig (
    val pageType: PageType? = null
)

@Serializable
enum class PageType(val value: String) {
    @SerialName("MUSIC_PAGE_TYPE_ARTIST") MusicPageTypeArtist("MUSIC_PAGE_TYPE_ARTIST"),
    @SerialName("MUSIC_PAGE_TYPE_PLAYLIST") MusicPageTypePlaylist("MUSIC_PAGE_TYPE_PLAYLIST"),
    @SerialName("MUSIC_PAGE_TYPE_USER_CHANNEL") MusicPageTypeUserChannel("MUSIC_PAGE_TYPE_USER_CHANNEL");
}
*/

@Serializable
data class WatchEndpoint (
    @SerialName("videoId")
    val videoID: String? = null,

    @SerialName("playlistId")
    val playlistID: String? = null,

    val loggingContext: LoggingContext? = null,
    //val watchEndpointMusicSupportedConfigs: WatchEndpointMusicSupportedConfigs? = null,
    //val params: Params? = null
)

@Serializable
data class LoggingContext (
    val vssLoggingContext: VssLoggingContext? = null
)

@Serializable
data class VssLoggingContext (
    val serializedContextData: String? = null
)

/*
@Serializable
enum class Params(val value: String) {
    @SerialName("wAEB") WAEB("wAEB"),
    @SerialName("wAEB8gECGAE%3D") WAEB8GECGAE3D("wAEB8gECGAE%3D");
}
 */

/*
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
    @SerialName("MUSIC_VIDEO_TYPE_OMV") MusicVideoTypeOmv("MUSIC_VIDEO_TYPE_OMV"),
    @SerialName("MUSIC_VIDEO_TYPE_UGC") MusicVideoTypeUgc("MUSIC_VIDEO_TYPE_UGC");
}

 */

@Serializable
enum class ItemHeight(val value: String) {
    @SerialName("MUSIC_RESPONSIVE_LIST_ITEM_HEIGHT_MEDIUM_COMPACT") MusicResponsiveListItemHeightMediumCompact("MUSIC_RESPONSIVE_LIST_ITEM_HEIGHT_MEDIUM_COMPACT");
}

@Serializable
data class MusicResponsiveListItemRendererNavigationEndpoint (
    val clickTrackingParams: String? = null,
    val browseEndpoint: NavigationEndpointBrowseEndpoint? = null
)

@Serializable
data class Overlay (
    val musicItemThumbnailOverlayRenderer: MusicItemThumbnailOverlayRenderer? = null
)

@Serializable
data class MusicItemThumbnailOverlayRenderer (
    val background: Background? = null,
    val content: MusicItemThumbnailOverlayRendererContent? = null,
    val contentPosition: ContentPosition? = null,
    val displayStyle: DisplayStyle? = null
)

@Serializable
data class Background (
    val verticalGradient: VerticalGradient? = null
)

@Serializable
data class VerticalGradient (
    val gradientLayerColors: List<String>? = null
)

@Serializable
data class MusicItemThumbnailOverlayRendererContent (
    val musicPlayButtonRenderer: MusicPlayButtonRenderer? = null
)

@Serializable
data class MusicPlayButtonRenderer (
    val playNavigationEndpoint: NavigationEndpoint? = null,
    val trackingParams: String? = null,
    //val playIcon: Icon? = null,
    //val pauseIcon: Icon? = null,
    val iconColor: Long? = null,
    val backgroundColor: Long? = null,
    val activeBackgroundColor: Long? = null,
    val loadingIndicatorColor: Long? = null,
    //val playingIcon: Icon? = null,
    val iconLoadingColor: Long? = null,
    val activeScaleFactor: Long? = null,
    val buttonSize: ButtonSize? = null,
    val rippleTarget: RippleTarget? = null,
    val accessibilityPlayData: AccessibilityData? = null,
    val accessibilityPauseData: AccessibilityData? = null
)

@Serializable
enum class ButtonSize(val value: String) {
    @SerialName("MUSIC_PLAY_BUTTON_SIZE_HUGE") MusicPlayButtonSizeHuge("MUSIC_PLAY_BUTTON_SIZE_HUGE"),
    @SerialName("MUSIC_PLAY_BUTTON_SIZE_SMALL") MusicPlayButtonSizeSmall("MUSIC_PLAY_BUTTON_SIZE_SMALL");
}

@Serializable
data class NavigationEndpoint (
    val clickTrackingParams: String? = null,
    val watchEndpoint: WatchEndpoint? = null
)

@Serializable
enum class RippleTarget(val value: String) {
    @SerialName("MUSIC_PLAY_BUTTON_RIPPLE_TARGET_ANCESTOR") MusicPlayButtonRippleTargetAncestor("MUSIC_PLAY_BUTTON_RIPPLE_TARGET_ANCESTOR"),
    @SerialName("MUSIC_PLAY_BUTTON_RIPPLE_TARGET_SELF") MusicPlayButtonRippleTargetSelf("MUSIC_PLAY_BUTTON_RIPPLE_TARGET_SELF");
}

@Serializable
enum class ContentPosition(val value: String) {
    @SerialName("MUSIC_ITEM_THUMBNAIL_OVERLAY_CONTENT_POSITION_CENTERED") MusicItemThumbnailOverlayContentPositionCentered("MUSIC_ITEM_THUMBNAIL_OVERLAY_CONTENT_POSITION_CENTERED");
}

@Serializable
enum class DisplayStyle(val value: String) {
    @SerialName("MUSIC_ITEM_THUMBNAIL_OVERLAY_DISPLAY_STYLE_PERSISTENT") MusicItemThumbnailOverlayDisplayStylePersistent("MUSIC_ITEM_THUMBNAIL_OVERLAY_DISPLAY_STYLE_PERSISTENT");
}

@Serializable
data class ThumbnailRendererClass (
    val musicThumbnailRenderer: MusicThumbnailRenderer? = null
)

@Serializable
data class MusicThumbnailRenderer (
    val thumbnail: MusicThumbnailRendererThumbnail? = null,
    val thumbnailCrop: ThumbnailCrop? = null,
    val thumbnailScale: ThumbnailScale? = null,
    val trackingParams: String? = null
)

@Serializable
data class MusicThumbnailRendererThumbnail (
    val thumbnails: List<Thumbnail>? = null
)

@Serializable
data class Thumbnail (
    val url: String? = null,
    val width: Long? = null,
    val height: Long? = null
) {
    fun toThumbnail(): app.n_zik.innertube.models.Thumbnail? {
        return app.n_zik.innertube.models.Thumbnail(
            url = url ?: "",
            width = width?.toInt(),
            height = height?.toInt()
        )
    }
}

@Serializable
enum class ThumbnailCrop(val value: String) {
    @SerialName("MUSIC_THUMBNAIL_CROP_CIRCLE") MusicThumbnailCropCircle("MUSIC_THUMBNAIL_CROP_CIRCLE"),
    @SerialName("MUSIC_THUMBNAIL_CROP_UNSPECIFIED") MusicThumbnailCropUnspecified("MUSIC_THUMBNAIL_CROP_UNSPECIFIED");
}

@Serializable
enum class ThumbnailScale(val value: String) {
    @SerialName("MUSIC_THUMBNAIL_SCALE_ASPECT_FILL") MusicThumbnailScaleAspectFill("MUSIC_THUMBNAIL_SCALE_ASPECT_FILL"),
    @SerialName("MUSIC_THUMBNAIL_SCALE_ASPECT_FIT") MusicThumbnailScaleAspectFit("MUSIC_THUMBNAIL_SCALE_ASPECT_FIT");
}

@Serializable
data class MusicTwoRowItemRenderer (
    val thumbnailRenderer: ThumbnailRendererClass? = null,
    val aspectRatio: AspectRatio? = null,
    val title: TextClass? = null,
    val subtitle: SubtitleClass? = null,
    val navigationEndpoint: NavigationEndpoint? = null,
    val trackingParams: String? = null,
    val menu: MusicTwoRowItemRendererMenu? = null,
    val thumbnailOverlay: Overlay? = null,
    val customIndexColumn: CustomIndexColumn? = null
)

@Serializable
enum class AspectRatio(val value: String) {
    @SerialName("MUSIC_TWO_ROW_ITEM_THUMBNAIL_ASPECT_RATIO_RECTANGLE_16_9") MusicTwoRowItemThumbnailAspectRatioRectangle16_9("MUSIC_TWO_ROW_ITEM_THUMBNAIL_ASPECT_RATIO_RECTANGLE_16_9");
}

@Serializable
data class MusicTwoRowItemRendererMenu (
    val menuRenderer: FluffyMenuRenderer? = null
)

@Serializable
data class FluffyMenuRenderer (
    val items: List<ItemElement>? = null,
    val trackingParams: String? = null,
    val accessibility: AccessibilityData? = null
)

@Serializable
data class SubtitleClass (
    val runs: List<SubtitleRun>? = null
)

@Serializable
data class SubtitleRun (
    val text: String? = null,
    val navigationEndpoint: MusicResponsiveListItemRendererNavigationEndpoint? = null
)

@Serializable
data class MusicCarouselShelfRendererHeader (
    val musicCarouselShelfBasicHeaderRenderer: MusicCarouselShelfBasicHeaderRenderer? = null
)

@Serializable
data class MusicCarouselShelfBasicHeaderRenderer (
    val title: SubtitleClass? = null,
    val accessibilityData: AccessibilityData? = null,
    val headerStyle: String? = null,
    val moreContentButton: MoreContentButton? = null,
    val trackingParams: String? = null
)

@Serializable
data class MoreContentButton (
    val buttonRenderer: MoreContentButtonButtonRenderer? = null
)

@Serializable
data class MoreContentButtonButtonRenderer (
    val style: String? = null,
    val text: TextClass? = null,
    val navigationEndpoint: MusicResponsiveListItemRendererNavigationEndpoint? = null,
    val trackingParams: String? = null,
    val accessibilityData: AccessibilityData? = null
)

@Serializable
data class MusicShelfRenderer (
    val trackingParams: String? = null,
    val shelfDivider: ShelfDivider? = null,
    val subheaders: List<Subheader>? = null
)

@Serializable
data class ShelfDivider (
    val musicShelfDividerRenderer: MusicShelfDividerRenderer? = null
)

@Serializable
data class MusicShelfDividerRenderer (
    val hidden: Boolean? = null
)

@Serializable
data class BrowseChartsResponseHeader (
    val musicHeaderRenderer: MusicHeaderRenderer? = null
)

@Serializable
data class MusicHeaderRenderer (
    val title: TextClass? = null,
    val trackingParams: String? = null
)
