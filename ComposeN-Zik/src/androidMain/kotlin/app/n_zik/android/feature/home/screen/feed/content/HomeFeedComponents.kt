package app.n_zik.android.feature.home.screen.feed.content

import app.n_zik.android.feature.home.screen.online.YtmShelfContent
import kotlin.random.Random
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.design.glass.material.backgrounds.glassMoodCardBackground
import app.n_zik.android.feature.home.screen.feed.sections.HomeSectionTitle
import app.n_zik.android.feature.home.screen.feed.sections.moodCardInset
import app.n_zik.android.feature.home.screen.playback.shelfTracks
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.media.localHomeSection
import app.n_zik.android.core.media.remoteHomeSection
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

/** Displays a populated shelf without coupling its cards to subsequent page loads. */
@UnstableApi
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YtmSectionItems(
    section: HomePage.Section,
    titleOverride: String? = null,
    sectionId: String? = null,
    itemInHorizontalGridWidth: Dp,
    albumThumbnailSizeDp: Dp,
    playlistThumbnailSizeDp: Dp,
    disableScrollingText: Boolean,
    endPaddingValues: PaddingValues,
    navController: NavController,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit,
    showTitle: Boolean = true,
    pendingItems: Boolean = false,
    forcePlaceholder: Boolean = false,
) {
    if (section.items.isNotEmpty() && section.items.firstOrNull()?.key != null) {
        val historySection = sectionId?.let(::localHomeSection) ?: remoteHomeSection(section.title)
        Column {
            if (showTitle) {
                HomeSectionTitle(
                    title = titleOverride ?: section.title,
                    historySection = historySection,
                    tracks = if (forcePlaceholder) null else { -> shelfTracks(section.items) },
                    verticalPadding = 12.dp
                )
            }

            YtmShelfContent(
                section, historySection, itemInHorizontalGridWidth, albumThumbnailSizeDp, playlistThumbnailSizeDp,
                disableScrollingText, endPaddingValues, navController, onAlbumClick, onArtistClick, onPlaylistClick,
                pendingItems, forcePlaceholder,
                videosAsAlbums = false, observeDownloads = true, mixedSlots = 5,
            )
        }
    }
}

@Composable
fun MoodItemColored(
    mood: Innertube.Mood.Item,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val moodColor by remember { derivedStateOf { Color(mood.stripeColor) } }
    BaseChipItemColored(
        title = mood.title,
        stripeColor = moodColor,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun ChipItemColored(
    chip: Innertube.Chip,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chipColor = remember { Color(255, Random.nextInt(256), Random.nextInt(256), Random.nextInt(256)) }
    BaseChipItemColored(
        title = chip.title,
        stripeColor = chipColor,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun BaseChipItemColored(
    title: String?,
    stripeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shimmer: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .moodCardBounds()
            .glassMoodCardBackground(
                backgroundColor = colorPalette().background0,
                cardColor = colorPalette().background4,
                shape = thumbnailShape(),
            )
            .clickable(enabled = !shimmer, onClick = onClick)
    ) {
        val stripe = Modifier.width(5.dp).fillMaxHeight()
        Box(if (shimmer) stripe.shimmerEffect() else stripe.background(stripeColor))
        val style = typography().xs.semiBold.copy(color = colorPalette().text)
        val textModifier = Modifier.padding(horizontal = 10.dp)
        if (shimmer) ItemTextPlaceholder(title, style, textModifier, maxLines = 2)
        else BasicText(title.orEmpty(), style = style, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = textModifier)
    }
}

@Composable
internal fun MoodCardPlaceholder(modifier: Modifier = Modifier, title: String? = null) {
    BaseChipItemColored(title, Color.Transparent, onClick = {}, modifier = modifier, shimmer = true)
}

@Composable
private fun Modifier.moodCardBounds(): Modifier = padding(moodCardInset).width(160.dp).height(56.dp).clip(thumbnailShape())
