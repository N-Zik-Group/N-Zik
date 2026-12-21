// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.components.ui.screens.artist.overview

import androidx.compose.runtime.Composable
import app.n_zik.android.components.artist.ArtistFollowButton
import app.n_zik.android.components.artist.FollowButton

@Composable
internal fun ArtistOverviewFollowAction(
    isPreview: Boolean,
    followButton: FollowButton?,
    toolbarEnabled: Boolean,
) {
    if (isPreview || followButton == null) {
        ArtistFollowButton(likeState = null, onClick = {}, enabled = isPreview && toolbarEnabled)
    } else {
        followButton.ToolBarButton()
    }
}
