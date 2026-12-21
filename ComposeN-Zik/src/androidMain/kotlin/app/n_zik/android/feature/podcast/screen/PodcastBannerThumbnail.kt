package app.n_zik.android.feature.podcast.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

import app.n_zik.android.design.loading.ArtworkShimmerPlaceholder
import app.n_zik.android.design.loading.ShimmerFade
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.settings.DEFAULT_THUMBNAIL_SIZE_DP
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.thumbnailSizeDpKey
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.uiRoundnessShape

/** The large landscape banner keeps its native clips without an image contour. */
@Composable
fun PodcastBannerThumbnail(isLoading: Boolean, url: String?) {
    val horizontalPadding by rememberPreference(thumbnailSizeDpKey, DEFAULT_THUMBNAIL_SIZE_DP)
    val modifier = Modifier.padding(horizontal = horizontalPadding.dp).padding(top = 16.dp)
        .clip(thumbnailShape()).clip(uiRoundnessShape())
    Box(contentAlignment = Alignment.Center) {
        val showShimmer = isLoading || forceLoadingShimmerPreview()
        if (!showShimmer) ImageCacheFactory.AsyncImage(thumbnailUrl = url, modifier = modifier, shape = null)
        ShimmerFade(showShimmer) { ArtworkShimmerPlaceholder(modifier) }
    }
}
