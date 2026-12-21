package app.n_zik.android.feature.library.artists.screen.overview

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.painter.Painter
import app.n_zik.android.feature.library.artists.components.artistStatisticsText
import app.n_zik.android.design.collection.CollectionArtworkHeader
import app.n_zik.android.design.collection.CollectionArtworkShareButton
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.models.Artist
import app.n_zik.android.design.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.uri.ExternalUris
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.innertube.requests.artist.ArtistPage

@Composable
fun ArtistHeader(
    localArtist: Artist,
    artistPage: ArtistPage?,
    thumbnailPainter: Painter
) {
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    CollectionArtworkHeader(
        title = localArtist.name ?: "...",
        artwork = thumbnailPainter,
        disableScrollingText = disableScrollingText,
        subtitle = {
            val statsText = artistStatisticsText(artistPage?.subscribers, artistPage?.listeners)
            if (statsText.isNotBlank()) {
                if (forceLoadingShimmerPreview()) {
                    MeasuredMetadataPlaceholder(statsText, typography().s, maxLines = 1)
                } else BasicText(statsText, style = typography().s.copy(colorPalette().textSecondary))
            }
        },
    ) {
        CollectionArtworkShareButton(ExternalUris.youtubeMusicChannel(localArtist.id.removePrefix(MODIFIED_PREFIX)))
    }
}
