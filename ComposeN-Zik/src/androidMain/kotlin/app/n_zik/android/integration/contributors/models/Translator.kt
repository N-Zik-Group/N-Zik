package app.n_zik.android.integration.contributors.models

import com.google.gson.annotations.SerializedName

data class Translator(
    @SerializedName("username") val username: String,
    @SerializedName("displayName") val displayName: String?,
    @SerializedName("languages") val languages: String,
    @SerializedName("profileUrl") val profileUrl: String?,
    @SerializedName("avatarUrl") val avatarUrl: String?
)
