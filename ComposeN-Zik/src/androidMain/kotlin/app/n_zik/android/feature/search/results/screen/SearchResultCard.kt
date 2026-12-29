package app.n_zik.android.feature.search.results.screen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.design.items.MediaArtwork
import app.n_zik.android.design.items.mediaPressIndication
import app.n_zik.android.design.items.withMediaArtwork
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.innertube.Innertube

@Composable
internal fun searchResultArtwork(artist: Boolean, size: Dp, grid: Boolean): MediaArtwork =
    MediaArtwork(if (artist) artistThumbnailShape() else thumbnailShape(), size, card = grid, centered = grid)

/** The result owns both the artwork and the label, like the song and video rows. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.searchResultActions(
    onClick: () -> Unit,
    onLongClickLabel: String,
    onLongClick: () -> Unit,
    artwork: MediaArtwork? = null,
): Modifier {
    val shape = uiRoundnessShape()
    return clip(shape.withMediaArtwork(artwork)).combinedClickable(
        interactionSource = null,
        indication = mediaPressIndication(shape, artwork),
        onClick = onClick,
        onLongClickLabel = onLongClickLabel,
        onLongClick = onLongClick,
    )
}

@Composable
internal fun SearchResultCardText(
    item: Innertube.Item?,
    tabIndex: Int,
    centered: Boolean,
    disableScrollingText: Boolean,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
) {
    val titleStyle = typography().s.copy(textAlign = if (centered) TextAlign.Center else TextAlign.Start)
    val metadataStyle = typography().xs.copy(color = colorPalette().textSecondary, textAlign = titleStyle.textAlign)
    val metadata: List<String?> = when (item) {
        is Innertube.AlbumItem -> buildList<String> {
            add(item.authors.artistEntryNames().joinToString(", "))
            item.year?.let(::add)
            item.description?.let(::add)
        }.filter(String::isNotBlank)
        is Innertube.ArtistItem -> listOfNotNull(item.description?.takeIf(String::isNotBlank))
        is Innertube.PlaylistItem -> buildList<String> {
            item.channel?.name?.takeIf(String::isNotBlank)?.let(::add)
            if (tabIndex != 5) item.description?.let(::add)
        }.filter(String::isNotBlank)
        null -> List(if (tabIndex == 1 || tabIndex == 4) 2 else 1) { null }
        else -> emptyList()
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchResultCardLine(
            text = item?.title ?: if (item == null) null else "",
            style = titleStyle,
            centered = centered,
            disableScrollingText = disableScrollingText,
            loading = loading,
            maxLines = if (centered) 2 else 1,
            placeholderWidth = 0.75f,
        )
        metadata.forEach { line ->
            SearchResultCardLine(
                text = line,
                style = metadataStyle,
                centered = centered,
                disableScrollingText = disableScrollingText,
                loading = loading,
                maxLines = 1,
                placeholderWidth = 0.58f,
            )
        }
    }
}

@Composable
private fun SearchResultCardLine(
    text: String?,
    style: TextStyle,
    centered: Boolean,
    disableScrollingText: Boolean,
    loading: Boolean,
    maxLines: Int,
    placeholderWidth: Float,
) {
    if (loading) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
        ) {
            ItemTextPlaceholder(
                text = text,
                style = style,
                width = placeholderWidth,
                maxLines = if (disableScrollingText) maxLines else 1,
            )
        }
    } else {
        BasicText(
            text = text.orEmpty(),
            style = style,
            maxLines = maxLines,
            overflow = if (centered) TextOverflow.Clip else TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .conditional(!disableScrollingText) { basicMarquee(iterations = Int.MAX_VALUE) },
        )
    }
}
