@file:UnstableApi
package app.n_zik.android.design.items

import androidx.compose.foundation.Image
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.innertube.Innertube
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.models.Album
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.helpers.ui.conditional
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.android.core.coil.ImageCacheFactory
import androidx.compose.ui.res.stringResource
import app.n_zik.android.design.buttons.icon.HeaderIconButton
import app.n_zik.android.design.styling.favoritesIcon
import app.n_zik.android.feature.home.screen.ondevice.OnDeviceCoverBadge
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.database.Database

@Composable
fun AlbumItem(
    album: Album,
    thumbnailSizePx: Int,
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    yearCentered: Boolean = true,
    showAuthors: Boolean = false,
    disableScrollingText: Boolean,
    showInfo: Boolean = true,
    isYoutubeAlbum: Boolean = false,
    bookmarkState: Boolean? = null,
    observeBookmarkState: Boolean = bookmarkState == null,
    thumbnailOverlay: @Composable () -> Unit = {}
) {
    val likeState = tileBookmarkState(album.id, bookmarkState, observeBookmarkState) { id ->
        Database.albumTable.likeState(id)
    }

    AlbumItem(
        thumbnailUrl = album.thumbnailUrl,
        title = album.title,
        authors = album.authorsText,
        year = album.year,
        yearCentered = yearCentered,
        thumbnailSizePx = thumbnailSizePx,
        thumbnailSizeDp = thumbnailSizeDp,
        alternative = alternative,
        showAuthors = showAuthors,
        modifier = modifier,
        disableScrollingText = disableScrollingText,
        showInfo = showInfo,
        isYoutubeAlbum = isYoutubeAlbum,
        likeState = likeState,
        showDeviceBadge = isDeviceAlbumId(album.id),
        thumbnailOverlay = thumbnailOverlay
    )
}

@Composable
fun AlbumItem(
    album: Innertube.AlbumItem,
    thumbnailSizePx: Int,
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    yearCentered: Boolean? = true,
    showAuthors: Boolean? = false,
    isYoutubeAlbum: Boolean = false,
    showInfo: Boolean = true,
    disableScrollingText: Boolean,
    bookmarkState: Boolean? = null,
    observeBookmarkState: Boolean = bookmarkState == null,
    thumbnailOverlay: @Composable () -> Unit = {}
) {
    val likeState = tileBookmarkState(album.key, bookmarkState, observeBookmarkState) { id ->
        Database.albumTable.likeState(id)
    }

    AlbumItem(
        thumbnailUrl = album.thumbnail?.url,
        title = album.info?.name,
        authors = album.authors.artistEntryNames().joinToString(", "),
        year = album.year,
        yearCentered = yearCentered,
        thumbnailSizePx = thumbnailSizePx,
        thumbnailSizeDp = thumbnailSizeDp,
        alternative = alternative,
        modifier = modifier,
        disableScrollingText = disableScrollingText,
        showInfo = showInfo,
        isYoutubeAlbum = isYoutubeAlbum,
        likeState = likeState,
        thumbnailOverlay = thumbnailOverlay
    )
}

@Composable
fun AlbumItem(
    thumbnailUrl: String?,
    title: String?,
    authors: String?,
    year: String?,
    yearCentered: Boolean? = true,
    thumbnailSizePx: Int,
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    showAuthors: Boolean? = false,
    disableScrollingText: Boolean,
    showInfo: Boolean = true,
    isYoutubeAlbum: Boolean = false,
    likeState: Boolean? = null,
    showDeviceBadge: Boolean = false,
    thumbnailOverlay: @Composable () -> Unit = {}
) {
    ItemContainer(
        alternative = alternative,
        thumbnailSizeDp = thumbnailSizeDp,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .conditional(alternative) { fillMaxWidth().aspectRatio(1f) }
                .conditional(!alternative) { size(thumbnailSizeDp) }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(thumbnailShape())
            ) {
                ImageCacheFactory.Thumbnail(
                    thumbnailUrl = thumbnailUrl,
                    contentScale = if (alternative) ContentScale.FillWidth else ContentScale.Crop
                )
                thumbnailOverlay()

                if (isYoutubeAlbum) {
                    Image(
                        painter = painterResource(R.drawable.ytmusic),
                        colorFilter = ColorFilter.tint(Color.Red.copy(0.75f).compositeOver(Color.White)),
                        modifier = Modifier
                            .size(40.dp)
                            .padding(all = 5.dp),
                        contentDescription = stringResource(R.string.accessibility_background_image),
                        contentScale = ContentScale.Fit
                    )
                }
            }

            if (showDeviceBadge) {
                OnDeviceCoverBadge(Modifier.align(Alignment.TopEnd).offset(x = 4.dp), size = 32.dp)
            }

            if (likeState != null)
                HeaderIconButton(
                    onClick = {},
                    icon = when(likeState) {
                        false -> R.drawable.bookmark_slash
                        else -> R.drawable.bookmark
                    },
                    color = when(likeState) {
                        false -> colorPalette().red
                        else -> colorPalette().favoritesIcon
                    },
                    iconSize = 12.dp,
                    placementModifier = Modifier.align( Alignment.BottomStart )
                                       .absoluteOffset( x = (-8).dp )
                )
        }
        if (showInfo) {
            ItemInfoContainer(
                horizontalAlignment = if (yearCentered == true) Alignment.CenterHorizontally else Alignment.Start
            ) {
                BasicText(
                    text = cleanPrefix(title ?: ""),
                    style = typography().xs.semiBold,
                    maxLines = 1, //if (alternative) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                )

                if (!alternative || showAuthors == true) {
                    authors?.let {
                        BasicText(
                            text = cleanPrefix(authors),
                            style = typography().xs.semiBold.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) }
                        )
                    }
                }

                BasicText(
                    text = year ?: "",
                    style = typography().xxs.semiBold.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
fun AlbumItemPlaceholder(
    thumbnailSizeDp: Dp,
    modifier: Modifier = Modifier,
    alternative: Boolean = false,
    metadataLines: Int = if (alternative) 1 else 2,
    title: String? = null,
    metadata: List<String>? = null,
    finalMetadataIsYear: Boolean = true,
) {
    ItemContainer(
        alternative = alternative,
        thumbnailSizeDp = thumbnailSizeDp,
        modifier = modifier
    ) {
        ItemArtworkPlaceholder(thumbnailSizeDp, alternative, thumbnailShape())

        ItemInfoContainer(
            modifier = if (alternative) Modifier.fillMaxWidth() else Modifier,
            horizontalAlignment = if (alternative) Alignment.CenterHorizontally else Alignment.Start
        ) {
            ItemTextPlaceholder(title, typography().xs.semiBold)
            repeat(metadataLines) { index ->
                val year = finalMetadataIsYear && index == metadataLines - 1
                ItemTextPlaceholder(
                    metadata?.getOrNull(index),
                    style = if (year) typography().xxs.semiBold.secondary else typography().xs.semiBold.secondary,
                    modifier = if (year) Modifier.padding(top = 4.dp) else Modifier,
                    width = 0.42f,
                )
            }
        }
    }
}

/** New component that more closely resembles the final [AlbumItem] currently in use. */
