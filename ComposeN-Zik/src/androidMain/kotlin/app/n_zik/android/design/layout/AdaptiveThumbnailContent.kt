package app.n_zik.android.design.layout

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.surfaces.glassImageShapeIntersection
import app.n_zik.android.design.loading.ArtworkShimmerPlaceholder
import app.n_zik.android.design.loading.ShimmerFade
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.thumbnailSizeDpKey

@UnstableApi
fun adaptiveThumbnailContent(
    isLoading: Boolean,
    url: String?
): @Composable () -> Unit = {
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val thumbnailPaddingDp by rememberPreference(thumbnailSizeDpKey, 85f)

        val modifier = Modifier
            .padding(horizontal = thumbnailPaddingDp.dp)
            .padding(top = 16.dp)
            .clip(thumbnailShape())
            .clip(uiRoundnessShape())

        val showShimmer = isLoading || forceLoadingShimmerPreview()
        if (!showShimmer) {
            ImageCacheFactory.AsyncImage(
                shape = glassImageShapeIntersection(thumbnailShape(), uiRoundnessShape()),
                thumbnailUrl = url,
                modifier = modifier
            )
            Image(
                painter = painterResource(R.drawable.ytmusic),
                colorFilter = ColorFilter.tint(Color.Red),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = thumbnailPaddingDp.dp)
                    .padding(top = 16.dp)
                    .padding(all = 5.dp)
                    .size(40.dp),
                contentDescription = stringResource(R.string.accessibility_youtube_playlist),
                contentScale = ContentScale.Fit
            )
        }
        ShimmerFade(showShimmer) {
            ArtworkShimmerPlaceholder(modifier)
        }
    }
}
