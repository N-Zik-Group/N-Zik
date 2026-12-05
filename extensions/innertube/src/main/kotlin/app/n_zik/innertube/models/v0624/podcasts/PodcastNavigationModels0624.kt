package app.n_zik.innertube.models.v0624.podcasts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

@Serializable
data class Header (
    val chipCloudRenderer: ChipCloudRenderer? = null
)

@Serializable
data class ChipCloudRenderer (
    val chips: List<Chip>? = null,
    val trackingParams: String? = null,
    val horizontalScrollable: Boolean? = null,
    val selectionBehavior: String? = null
)

@Serializable
data class Chip (
    val chipCloudChipRenderer: ChipCloudChipRenderer? = null
)

@Serializable
data class ChipCloudChipRenderer (
    val style: StyleClass? = null,
    val text: ChipCloudChipRendererText? = null,
    val navigationEndpoint: ChipCloudChipRendererNavigationEndpoint? = null,
    val trackingParams: String? = null,
    val icon: Icon? = null,

    @SerialName("uniqueId")
    val uniqueID: String? = null,

    val notSelectable: Boolean? = null,
    val isSelected: Boolean? = null,
    val onDeselectedCommand: OnDeselectedCommand? = null
)

@Serializable
data class ChipCloudChipRendererNavigationEndpoint (
    val clickTrackingParams: String? = null,
    val openPopupAction: OpenPopupAction? = null,
    val browseSectionListReloadEndpoint: BrowseSectionListReloadEndpoint? = null
)

@Serializable
data class BrowseSectionListReloadEndpoint (
    val continuation: Continuation? = null,

    /*
    @SerialName("targetId")
    val targetID: TargetID? = null

     */
)

@Serializable
data class Continuation (
    val reloadContinuationData: ReloadContinuationData? = null,
    @JsonNames("nextContinuationData", "nextRadioContinuationData")
    val nextContinuationData: NextContinuationData? = null,
)

@Serializable
data class NextContinuationData (
    val continuation: String? = null,
    val clickTrackingParams: String? = null
)

@Serializable
data class ReloadContinuationData (
    val continuation: String? = null,
    val clickTrackingParams: String? = null,
    val showSpinnerOverlay: Boolean? = null
)

/*
@Serializable
enum class TargetID(val value: String) {
    @SerialName("browse-feedMPSPPL9K0fytNF28MLsNY683Om2bC-OZFg7Af2") BrowseFeedMPSPPL9K0FytNF28MLsNY683Om2BCOZFg7Af2("browse-feedMPSPPL9K0fytNF28MLsNY683Om2bC-OZFg7Af2");
}

 */

@Serializable
data class OpenPopupAction (
    val popup: Popup? = null,
    val popupType: String? = null,
    val reusePopup: Boolean? = null
)

@Serializable
data class Popup (
    val menuPopupRenderer: MenuPopupRenderer? = null
)

@Serializable
data class MenuPopupRenderer (
    val items: List<MenuPopupRendererItem>? = null
)

@Serializable
data class MenuPopupRendererItem (
    val menuNavigationItemRenderer: MenuNavigationItemRenderer? = null
)

@Serializable
data class MenuNavigationItemRenderer (
    val text: MenuNavigationItemRendererText? = null,
    val icon: Icon? = null,
    val navigationEndpoint: OnDeselectedCommand? = null,
    val trackingParams: String? = null
)

@Serializable
data class OnDeselectedCommand (
    val clickTrackingParams: String? = null,
    val browseSectionListReloadEndpoint: BrowseSectionListReloadEndpoint? = null
)

@Serializable
data class MenuNavigationItemRendererText (
    val simpleText: String? = null
)

@Serializable
data class StyleClass (
    val styleType: String? = null
)

@Serializable
data class ChipCloudChipRendererText (
    val runs: List<DescriptionRun>? = null,
    val simpleText: String? = null
)
