package app.n_zik.innertube.models.v0624.charts

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TextClass (
    val runs: List<DefaultTextRun>? = null
)

@Serializable
data class DefaultTextRun (
    val text: String? = null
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
data class DefaultServiceEndpoint (
    val clickTrackingParams: String? = null,
    val modalEndpoint: ModalEndpoint? = null
)
