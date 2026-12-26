package app.n_zik.android.integration.contributors.models

import androidx.compose.runtime.Composable
import com.google.gson.annotations.SerializedName

import app.n_zik.android.R

data class Developer(
    val id: Int,
    @SerializedName("login") val username: String,
    @SerializedName("name") val displayName: String?,
    @SerializedName("html_url") val url: String,
    @SerializedName("avatar_url") val avatar: String,
    val contributions: Int?
) {
    /** Displays the public profile with its contribution details. */
    @Composable
    fun Draw() {
        ContributorCard(
            name = displayName ?: username,
            username = username,
            profileUrl = url,
            avatarUrl = avatar,
            detail = contributions?.toString(),
            detailIcon = R.drawable.git_pull_request_outline,
            highlighted = id == 1484476,
        )
    }
}
