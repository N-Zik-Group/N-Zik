package app.n_zik.innertube.models.renderers

import kotlinx.serialization.Serializable

import app.n_zik.innertube.models.common.Icon
import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

@Serializable
data class ButtonRenderer(
    val navigationEndpoint: NavigationEndpoint?
)

@Serializable
data class SubscriptionButton(
    val subscribeButtonRenderer: SubscribeButtonRenderer,
) {
    @Serializable
    data class SubscribeButtonRenderer(
        val subscriberCountText: Runs,
        val subscribed: Boolean,
        val channelId: String,
        val longSubscriberCountText: Runs
    )
}

@Serializable
data class MusicNavigationButtonRenderer(
    val buttonText: Runs,
    val solid: Solid?,
    val iconStyle: IconStyle?,
    val clickCommand: NavigationEndpoint
) {
    @Serializable
    data class Solid(
        val leftStripeColor: Long
    )

    @Serializable
    data class IconStyle(
        val icon: Icon
    )

    @Serializable
    data class Icon(
        val iconType: String
    )
}
