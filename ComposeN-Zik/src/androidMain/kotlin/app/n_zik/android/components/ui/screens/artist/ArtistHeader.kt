package app.n_zik.android.components.ui.screens.artist

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.painter.Painter
import app.n_zik.android.components.artist.artistStatisticsText
import app.n_zik.android.components.ui.collection.CollectionArtworkHeader
import app.n_zik.android.components.ui.collection.CollectionArtworkShareButton
import app.n_zik.android.components.ui.loading.forceLoadingShimmerPreview
import app.n_zik.android.core.metadata.MODIFIED_PREFIX
import app.n_zik.android.models.Artist
import app.n_zik.android.components.ui.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.utils.ExternalUris
import app.n_zik.android.core.settings.disableScrollingTextKey
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.innertube.requests.ArtistPage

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
