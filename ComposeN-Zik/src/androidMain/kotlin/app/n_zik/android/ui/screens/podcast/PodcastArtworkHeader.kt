package app.n_zik.android.ui.screens.podcast

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import app.n_zik.android.R
import app.n_zik.android.cleanPrefix
import app.n_zik.android.colorPalette
import app.n_zik.android.components.glass.GlassArtworkBackdrop
import app.n_zik.android.components.podcast.podcastEpisodeLoadingLabel
import app.n_zik.android.components.ui.screens.CollectionArtworkShareButton
import app.n_zik.android.components.ui.screens.CollectionArtworkTopAction
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.resize
import app.n_zik.android.typography
import app.n_zik.android.ui.components.ArtworkShimmerPlaceholder
import app.n_zik.android.ui.components.themed.AutoResizeText
import app.n_zik.android.ui.components.themed.FontSizeRange
import app.n_zik.android.ui.components.themed.ItemTextPlaceholder
import app.n_zik.android.ui.components.themed.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.utils.ExternalUris
import app.n_zik.android.utils.disableScrollingTextKey
import app.n_zik.android.utils.fadingEdge
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.formatAsTime
import app.n_zik.android.utils.isLandscape
import app.n_zik.android.utils.medium
import app.n_zik.android.utils.semiBold

@Composable
internal fun PodcastArtworkHeader(
    browseId: String,
    podcastTitle: String?,
    podcastAuthor: String?,
    thumbnailUrl: () -> String?,
    episodeCount: Int,
    totalPlayTimes: Long,
    initialLoading: Boolean,
    showShimmer: Boolean,
    forceShimmer: Boolean,
    loadedEpisodeCount: () -> Int,
) {
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    val titleStyle = typography().l.semiBold
    val summaryStyle = typography().xs.medium
    val episodeSummary = pluralStringResource(
        R.plurals.podcast_episode_count_with_duration,
        episodeCount, episodeCount, formatAsTime(totalPlayTimes),
    )
    val summary = listOfNotNull(
        podcastAuthor?.let(::cleanPrefix)?.takeIf(String::isNotBlank), episodeSummary,
    ).joinToString(" · ")
    val artworkModifier = if (isLandscape) Modifier.fillMaxWidth()
        else Modifier.fillMaxWidth().aspectRatio(4f / 3f)
    GlassArtworkBackdrop(hasArtwork = !isLandscape && !showShimmer) { artworkBackdrop ->
        Box(artworkModifier) {
            if (!isLandscape) {
                val imageModifier = Modifier.then(artworkBackdrop).fillMaxWidth()
                    .align(Alignment.Center)
                    .fadingEdge(
                        top = WindowInsets.systemBars.asPaddingValues().calculateTopPadding() + Dimensions.fadeSpacingTop,
                        bottom = Dimensions.fadeSpacingBottom,
                    )
                if (showShimmer) {
                    ArtworkShimmerPlaceholder(imageModifier, aspectRatio = 4f / 3f)
                } else {
                    ImageCacheFactory.AsyncImage(
                        shape = null, thumbnailUrl = thumbnailUrl()?.resize(1000, 1000),
                        contentDescription = stringResource(R.string.accessibility_loading),
                        modifier = imageModifier,
                    )
                }
            }
            val titleModifier = Modifier.align(Alignment.BottomCenter)
                .padding(horizontal = 30.dp).padding(bottom = 20.dp)
            if (showShimmer && podcastTitle.isNullOrBlank()) ItemTextPlaceholder(
                text = null,
                style = titleStyle.copy(fontSize = 38.sp),
                modifier = titleModifier,
            ) else AutoResizeText(
                text = podcastTitle?.takeUnless(String::isBlank) ?: stringResource(R.string.podcast_title),
                style = titleStyle,
                fontSizeRange = FontSizeRange(32.sp, 38.sp),
                fontWeight = titleStyle.fontWeight,
                fontFamily = titleStyle.fontFamily,
                color = titleStyle.color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                shimmer = showShimmer,
                marquee = !disableScrollingText,
                modifier = titleModifier,
            )
            val summaryModifier = Modifier.align(Alignment.BottomCenter)
            if (initialLoading) {
                BasicText(
                    podcastEpisodeLoadingLabel(loadedEpisodeCount()),
                    style = summaryStyle.copy(color = colorPalette().textSecondary),
                    maxLines = 1,
                    modifier = summaryModifier,
                )
            } else if (forceShimmer) {
                MeasuredMetadataPlaceholder(summary, summaryStyle, summaryModifier, maxLines = 1)
            } else {
                BasicText(
                    summary,
                    style = summaryStyle,
                    maxLines = 1,
                    overflow = if (disableScrollingText) TextOverflow.Ellipsis else TextOverflow.Clip,
                    modifier = if (disableScrollingText) summaryModifier
                        else summaryModifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
            }
            CollectionArtworkTopAction {
                CollectionArtworkShareButton(
                    ExternalUris.youtubeMusicPodcast(browseId),
                )
            }
        }
    }
}
