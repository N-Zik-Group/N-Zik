package app.n_zik.android.ui.components.themed

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.glassImageShapeIntersection
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.thumbnailShape
import app.n_zik.android.ui.components.ArtworkShimmerPlaceholder
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.thumbnailSizeDpKey

@UnstableApi
fun adaptiveThumbnailContent(
    isLoading: Boolean,
    url: String?,
    shape: Shape? = null,
    showIcon: Boolean = false,
    isYoutubePlaylist: Boolean = false,
    onOtherVersionAvailable: (() -> Unit)? = {},
    onClick: (() -> Unit)? = {}
): @Composable () -> Unit = {
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val thumbnailPaddingDp by rememberPreference(thumbnailSizeDpKey, 85f)

        val modifier = Modifier
            .padding(horizontal = if (shape == CircleShape) 0.dp else thumbnailPaddingDp.dp)
            .padding(top = 16.dp)
            .clip(shape ?: thumbnailShape())
            .clip(uiRoundnessShape()).clickable {
                if (onClick != null) {
                    onClick()
                }
            }

        if (isLoading || forceLoadingShimmerPreview()) {
            ArtworkShimmerPlaceholder(modifier)
        } else {
            ImageCacheFactory.AsyncImage(
                shape = glassImageShapeIntersection(shape ?: thumbnailShape(), uiRoundnessShape()),
                thumbnailUrl = url,
                modifier = modifier
            )
            if (isYoutubePlaylist) {
                Image(
                    painter = painterResource(R.drawable.ytmusic),
                    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                        androidx.compose.ui.graphics.Color.Red
                    ),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = if (shape == CircleShape) 0.dp else thumbnailPaddingDp.dp)
                        .padding(top = 16.dp)
                        .padding(all = 5.dp)
                        .size(40.dp),
                    contentDescription = stringResource(R.string.accessibility_youtube_playlist),
                    contentScale = ContentScale.Fit
                )
            }
            if(showIcon)
                onOtherVersionAvailable?.let {
                    Box(
                        modifier = modifier
                            .align(Alignment.BottomEnd)
                            .fillMaxWidth(0.2f)
                    ) {
                        HeaderIconButton(
                            icon = R.drawable.alternative_version,
                            color = colorPalette().text,
                            onClick = {
                                onOtherVersionAvailable()
                            },
                            modifier = Modifier.size(35.dp)
                        )
                    }
                }
        }
    }
}
