package app.n_zik.android.integration.contributors.models

import androidx.compose.runtime.Composable
import com.google.gson.annotations.SerializedName

import app.n_zik.android.R

data class Translator(
    @SerializedName("username") val username: String,
    @SerializedName("displayName") val displayName: String?,
    @SerializedName("languages") val languages: String,
    @SerializedName("profileUrl") val profileUrl: String?,
    @SerializedName("avatarUrl") val avatarUrl: String?
) {
    /** Displays the public profile with its contribution details. */
    @Composable
    fun Draw() {
        ContributorCard(
            name = displayName ?: username,
            username = username,
            profileUrl = profileUrl,
            avatarUrl = avatarUrl,
            detail = languages,
            detailIcon = R.drawable.translate,
        )
    }
}
