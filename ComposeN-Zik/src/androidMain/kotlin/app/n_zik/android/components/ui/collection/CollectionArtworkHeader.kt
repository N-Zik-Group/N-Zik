package app.n_zik.android.components.ui.collection

import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.n_zik.android.R
import app.n_zik.android.components.glass.artwork.GlassArtworkBackdrop
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import app.n_zik.android.components.glass.policy.usesGlassMaterial
import app.n_zik.android.components.navigation.header.HeaderActionCanvasSize
import app.n_zik.android.components.navigation.header.headerActionEndPadding
import app.n_zik.android.components.ui.header.HeaderIconAction
import app.n_zik.android.components.ui.loading.ArtworkShimmerPlaceholder
import app.n_zik.android.components.ui.loading.ShimmerFade
import app.n_zik.android.components.ui.loading.forceLoadingShimmerPreview
import app.n_zik.android.core.coil.imageLoadingViewport
import app.n_zik.android.core.coil.rememberImageLoadingViewportPainter
import app.n_zik.android.core.metadata.cleanPrefix
import app.n_zik.android.components.ui.text.AutoResizeText
import app.n_zik.android.components.ui.text.FontSizeRange
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.utils.ui.fadingEdge
import app.n_zik.android.utils.configuration.isLandscape
import app.n_zik.android.utils.ui.semiBold

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CollectionArtworkHeader(
    title: String,
    artwork: Painter,
    disableScrollingText: Boolean,
    subtitle: @Composable () -> Unit = {},
    frameAction: Boolean = true,
    isLoading: Boolean = false,
    fullWidthTitleShimmer: Boolean = false,
    action: @Composable () -> Unit,
) {
    val type = typography().l.semiBold
    val showShimmer = forceLoadingShimmerPreview() || isLoading
    GlassArtworkBackdrop(hasArtwork = !isLandscape && !showShimmer) { artworkBackdrop ->
        Box(Modifier.fillMaxWidth()) {
            if (!isLandscape) {
                val artworkModifier = Modifier.then(artworkBackdrop).aspectRatio(4f / 3).fillMaxWidth()
                    .align(Alignment.Center).fadingEdge(
                        top = WindowInsets.systemBars.asPaddingValues().calculateTopPadding() + Dimensions.fadeSpacingTop,
                        bottom = Dimensions.fadeSpacingBottom,
                    )
                if (!showShimmer) {
                    val viewportPainter = rememberImageLoadingViewportPainter(artwork)
                    Image(
                        painter = viewportPainter, contentDescription = null, contentScale = ContentScale.FillWidth,
                        modifier = artworkModifier.imageLoadingViewport(viewportPainter),
                    )
                }
                ShimmerFade(showShimmer, Modifier.align(Alignment.Center)) {
                    ArtworkShimmerPlaceholder(artworkModifier, aspectRatio = 4f / 3)
                }
            }
            Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                AutoResizeText(
                    text = cleanPrefix(title),
                    style = type,
                    fontSizeRange = FontSizeRange(32.sp, 38.sp),
                    fontWeight = type.fontWeight,
                    fontFamily = type.fontFamily,
                    color = type.color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    shimmer = showShimmer,
                    marquee = !disableScrollingText,
                    modifier = Modifier.padding(horizontal = 30.dp).then(
                        if (showShimmer && fullWidthTitleShimmer) Modifier.fillMaxWidth() else Modifier,
                    ),
                )
                subtitle()
            }
            if (frameAction) {
                CollectionArtworkTopAction(action)
            } else {
                Box(Modifier.align(Alignment.TopEnd).padding(top = 5.dp, end = 5.dp)) { action() }
            }
        }
    }
}


/** Common position and action seat for the control over collection artwork. */
@Composable
internal fun BoxScope.CollectionArtworkTopAction(action: @Composable () -> Unit) {
    val glass = rememberGlassSettings().usesGlassMaterial(GlassArea.ActionButtons)
    Box(
        modifier = Modifier.align(Alignment.TopEnd)
            .padding(top = 5.dp, end = headerActionEndPadding(glass))
            .size(HeaderActionCanvasSize),
        contentAlignment = Alignment.Center,
        content = { action() },
    )
}

@Composable
internal fun CollectionArtworkShareButton(shareUrl: String?) {
    val context = LocalContext.current
    HeaderIconAction(
        icon = R.drawable.share_social,
        color = if (shareUrl == null) colorPalette().textDisabled else colorPalette().text,
        contentDescription = stringResource(R.string.player_mini_button_share),
        enabled = shareUrl != null,
        onClick = {
            shareUrl?.let { url ->
                val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
                context.startActivity(Intent.createChooser(intent, null))
            }
        },
    )
}
