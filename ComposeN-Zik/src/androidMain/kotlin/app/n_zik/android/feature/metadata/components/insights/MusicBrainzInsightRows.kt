package app.n_zik.android.feature.metadata.components.insights

import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.backgrounds.LocalSwipeRestingBackground
import app.n_zik.android.design.items.MediaArtwork
import app.n_zik.android.design.items.MediaArtworkShape
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.swipe.playlistSwipeDownload
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.design.styling.semiBold
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

/** Ranked rows inherit their card; only a revealed swipe paints an action surface. */
@OptIn(UnstableApi::class)
@Composable
internal fun InsightsSwipeableSongItem(
    mediaItem: MediaItem,
    onPlayNext: () -> Unit,
    content: @Composable () -> Unit,
) {
    val binder = LocalPlayerServiceBinder.current
    val context = LocalContext.current
    val preview = LocalThemePreview.current != null
    CompositionLocalProvider(LocalSwipeRestingBackground provides Color.Transparent) {
        SwipeablePlaylistItem(
            mediaItem = mediaItem,
            onPlayNext = onPlayNext,
            onDownload = playlistSwipeDownload(mediaItem),
            onEnqueue = { if (!preview) binder?.player.enqueueFromSwipe(mediaItem, context) },
            content = content,
        )
    }
}

/** Builds a synthetic [Innertube.AlbumItem] from a local album so the standard online album menu can be reused for MusicBrainz-sourced rows. */
fun Album.toInnertube(): Innertube.AlbumItem =
    Innertube.AlbumItem(
        info = Innertube.Info(
            name = title,
            endpoint = NavigationEndpoint.Endpoint.Browse(browseId = id)
        ),
        authors = null,
        year = year,
        songCount = null,
        playlistId = null,
        description = null,
        thumbnail = null
    )

/** Builds a synthetic [Innertube.ArtistItem] from a local artist so the standard online artist menu can be reused for MusicBrainz-sourced rows. */
fun Artist.toInnertube(): Innertube.ArtistItem =
    Innertube.ArtistItem(
        info = Innertube.Info(
            name = name,
            endpoint = NavigationEndpoint.Endpoint.Browse(browseId = id)
        ),
        subscribersCountText = null,
        songCount = null,
        channelId = null,
        description = null,
        thumbnail = null
    )

/**
 * Artist row for relations (thumbnail or initial, name, relation type).
 */
@Composable
fun RelatedArtistRow(
    artist: Artist,
    relationType: String,
    onLongClick: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val artwork = MediaArtwork(artistThumbnailShape(), 40.dp, card = false, side = 0.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(MediaArtworkShape(uiRoundnessShape(), artwork))
            .then(
                if (onClick != null || onLongClick != null) Modifier.combinedClickable(
                    onClick = { onClick?.invoke() },
                    onLongClick = { onLongClick?.invoke() }
                ) else Modifier
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (artist.thumbnailUrl != null) {
            InsightsThumbnail(
                shape = artwork.shape,
                thumbnailUrl = artist.thumbnailUrl,
                modifier = Modifier
                    .size(artwork.width)
                    .clip(artwork.shape)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(artwork.width)
                    .clip(artwork.shape)
                    .background(colorPalette().background1),
                contentAlignment = Alignment.Center
            ) {
                InsightsText(
                    text = artist.name?.firstOrNull()?.uppercase() ?: "?",
                    style = typography().xs,
                    color = colorPalette().text
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            InsightsText(
                text = cleanPrefix(artist.name ?: stringResource(R.string.metadata_unknown_artist)),
                style = typography().xs,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            InsightsText(
                text = relationType.replaceFirstChar { it.uppercase() },
                style = typography().xxs,
                color = colorPalette().textSecondary,
                maxLines = 1
            )
        }
    }
}

/**
 * External link row (label + open-in-new icon).
 */
@Composable
fun ExternalLinkRow(
    label: String,
    url: String,
    @DrawableRes iconId: Int = R.drawable.up_right_arrow,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val intent = remember(url) {
        Intent(Intent.ACTION_VIEW, url.toUri())
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(uiRoundnessShape())
            .clickable {
                runCatching { context.startActivity(intent) }
            }
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconId),
            contentDescription = null,
            tint = colorPalette().textSecondary,
            modifier = Modifier.size(20.dp)
        )

        Spacer(Modifier.width(12.dp))

        InsightsText(
            text = label,
            style = typography().xs.semiBold,
            modifier = Modifier.weight(1f)
        )

        Icon(
            painter = painterResource(R.drawable.up_right_arrow),
            contentDescription = null,
            tint = colorPalette().textSecondary,
            modifier = Modifier.size(16.dp)
        )
    }
}
