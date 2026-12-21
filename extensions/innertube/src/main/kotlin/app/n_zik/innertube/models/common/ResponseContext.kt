package app.n_zik.innertube.models.common

import kotlinx.serialization.Serializable

@Serializable
data class ResponseContext(
    val visitorData: String? = null,
    val serviceTrackingParams: List<ServiceTrackingParam>? = null,
    val mainAppWebResponseContext: MainAppWebResponseContext? = null,
    val webResponseContextExtensionData: WebResponseContextExtensionData? = null,
) {
    @Serializable
    data class WebResponseContextExtensionData(
        val ytConfigData: YtConfigData? = null,
    ) {
        @Serializable
        data class YtConfigData(
            val visitorData: String? = null,
        )
    }
    @Serializable
    data class MainAppWebResponseContext(
        val datasyncId: String? = null,
        val loggedOut: Boolean? = null,
    )
    val loggedOut: Boolean
        get() = mainAppWebResponseContext?.loggedOut ?: serviceTrackingParams.orEmpty().any { group ->
            group.service == "GFEEDBACK" && group.params.any { it.key == "logged_in" && it.value == "0" }
        }

    @Serializable
    data class ServiceTrackingParam(
        val params: List<Param>,
        val service: String,
    ) {
        @Serializable
        data class Param(
            val key: String,
            val value: String,
        )
    }
}
