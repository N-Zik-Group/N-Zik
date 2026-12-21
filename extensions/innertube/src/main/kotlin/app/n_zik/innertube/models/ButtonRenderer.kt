package app.n_zik.innertube.models

import kotlinx.serialization.Serializable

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
