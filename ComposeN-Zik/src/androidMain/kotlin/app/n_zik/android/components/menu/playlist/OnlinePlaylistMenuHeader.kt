package app.n_zik.android.components.menu.playlist

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.colorPalette
import app.n_zik.android.components.menu.MenuBookmarkBadge
import app.n_zik.android.components.menu.MenuMetadataText
import app.n_zik.android.components.menu.openExternalMenuLink
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.thumbnailShape
import app.n_zik.android.typography
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.ui.styling.Dimensions
import app.n_zik.android.utils.conditional
import app.n_zik.android.utils.secondary
import app.n_zik.android.utils.semiBold

@Composable
internal fun RowScope.OnlinePlaylistMenuArtworkAndMetadata(
    thumbnailUrl: String?,
    isBookmarked: Boolean,
    title: String,
    authorText: String?,
    metadataLoading: Boolean,
    disableScrollingText: () -> Boolean,
) {
    // Playlist's thumbnail
    Box(
        Modifier.size(Dimensions.thumbnails.album / 2)
    ) {
        // Clipped thumbnail content
        Box(
            modifier = Modifier
                .size(Dimensions.thumbnails.album / 2)
                .clip(thumbnailShape())
        ) {
            ImageCacheFactory.Thumbnail(
                thumbnailUrl = thumbnailUrl,
                modifier = Modifier.size(Dimensions.thumbnails.album / 2)
            )
        }

        if (isBookmarked) MenuBookmarkBadge(bookmarked = true)
    }

    // Playlist's information
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.weight(1f)
    ) {
        MenuMetadataText(
            text = title,
            style = typography().xs.semiBold.copy(
                color = colorPalette().text,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .conditional(!disableScrollingText()) { basicMarquee(iterations = Int.MAX_VALUE) }
        )

        playlistMenuAuthorSubtitle(
            title = title,
            author = authorText,
            missingAuthor = if (metadataLoading) null else stringResource(R.string.metadata_unknown_author),
        )?.let { author ->
            MenuMetadataText(
                text = author,
                style = typography().xs.semiBold.secondary.copy(
                    color = colorPalette().textSecondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .conditional(!disableScrollingText()) { basicMarquee(iterations = Int.MAX_VALUE) }
            )
        }
    }
}

@Composable
internal fun OnlinePlaylistMenuShare(context: Context, shareUrl: String?) {
    if (shareUrl != null) IconButton(
        icon = R.drawable.share_social,
        contentDescription = stringResource(R.string.player_mini_button_share),
        color = colorPalette().text,
        onClick = {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareUrl)
            }
            openExternalMenuLink { context.startActivity(Intent.createChooser(intent, null)) }
        },
        modifier = Modifier
            .padding(all = 4.dp)
            .size(20.dp)
    )
}
