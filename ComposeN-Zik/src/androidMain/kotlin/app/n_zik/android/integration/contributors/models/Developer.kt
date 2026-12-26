package app.n_zik.android.integration.contributors.models

import com.google.gson.annotations.SerializedName

data class Developer(
    val id: Int,
    @SerializedName("login") val username: String,
    @SerializedName("name") val displayName: String?,
    @SerializedName("html_url") val url: String,
    @SerializedName("avatar_url") val avatar: String,
    val contributions: Int?
)
