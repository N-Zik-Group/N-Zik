package app.n_zik.android.feature.library.playlists.screen.header

import androidx.compose.foundation.Image
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.artwork.resize
import app.n_zik.android.core.configuration.isLandscape
import app.n_zik.android.core.formatting.formatAsTime
import app.n_zik.android.core.uri.ExternalUris
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.collection.CollectionArtworkShareButton
import app.n_zik.android.design.collection.CollectionArtworkTopAction
import app.n_zik.android.design.collection.CollectionSmartShuffleCount
import app.n_zik.android.design.glass.artwork.GlassArtworkBackdrop
import app.n_zik.android.design.layout.modifiers.fadingEdge
import app.n_zik.android.design.loading.ArtworkShimmerPlaceholder
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.loading.ShimmerFade
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.medium
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.text.AutoResizeText
import app.n_zik.android.design.text.FontSizeRange
import app.n_zik.android.feature.library.playlists.screen.tracks.visibleRecommendationCount

@Composable
internal fun OnlinePlaylistHeader(
    browseId: String,
    artworkUrl: String?,
    hasLoadedArtwork: Boolean,
    hasHeaderContent: Boolean,
    title: () -> String?,
    isInitialLoading: Boolean,
    showSongPlaceholders: Boolean,
    loadedEntries: Int,
    checkedAlternativeEntries: Int?,
    songCount: Int,
    visibleDuration: Long,
    smartShuffleActive: Boolean,
    smartShuffleLoading: Boolean,
    visibleRecommendationCount: Int,
) {
    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)
    val modifierArt = Modifier.fillMaxWidth()

    GlassArtworkBackdrop(hasArtwork = !isLandscape && hasLoadedArtwork) { artworkBackdrop ->
        Box(
            modifier = modifierArt
        ) {
            if (hasHeaderContent) {
                val artworkFade = Modifier.fadingEdge(
                    top = WindowInsets.systemBars.asPaddingValues().calculateTopPadding() + Dimensions.fadeSpacingTop,
                    bottom = Dimensions.fadeSpacingBottom,
                )
                if (!isLandscape && !showSongPlaceholders)
                    Box {
                        ImageCacheFactory.AsyncImage(
                            shape = null,
                            thumbnailUrl = artworkUrl?.resize(
                                1000,
                                1000
                            ),
                            contentDescription = null,
                            modifier = Modifier.then(artworkBackdrop)
                                .fillMaxWidth()
                                .align(Alignment.Center)
                                .then(artworkFade)
                        )
                    }
                ShimmerFade(!isLandscape && showSongPlaceholders) { ArtworkShimmerPlaceholder(artworkFade) }
                PlaylistSourceIcon(browseId)

                val headerTitle = title()
                AutoResizeText(
                    shimmer = showSongPlaceholders,
                    text = headerTitle.orEmpty(),
                    style = typography().l.semiBold,
                    fontSizeRange = FontSizeRange(32.sp, 38.sp),
                    fontWeight = typography().l.semiBold.fontWeight,
                    fontFamily = typography().l.semiBold.fontFamily,
                    color = typography().l.semiBold.color,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    marquee = !disableScrollingText,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 30.dp)
                        .padding(bottom = 20.dp)
                )

                val playlistSummary = playlistSummaryText(
                    isInitialLoading, checkedAlternativeEntries, loadedEntries, songCount, visibleDuration,
                )
                Box(Modifier.align(Alignment.BottomCenter)) {
                    ShimmerSlot(
                        loading = !isInitialLoading && showSongPlaceholders,
                        placeholder = {
                            ItemTextPlaceholder(
                                text = playlistSummary,
                                style = typography().xs.medium,
                                width = 0.32f,
                            )
                        },
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(
                                text = playlistSummary,
                                style = if (isInitialLoading) typography().xs.medium.copy(color = colorPalette().textSecondary)
                                    else typography().xs.medium,
                                maxLines = 1,
                                overflow = if (disableScrollingText) TextOverflow.Ellipsis else TextOverflow.Clip,
                                modifier = if (disableScrollingText || isInitialLoading) Modifier
                                    else Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            )
                            CollectionSmartShuffleCount(
                                active = smartShuffleActive,
                                loading = smartShuffleLoading,
                                count = visibleRecommendationCount,
                                startPadding = 10.dp,
                            )
                        }
                    }
                }

                CollectionArtworkTopAction {
                    CollectionArtworkShareButton(
                        ExternalUris.youtubeMusicPlaylist(browseId.removePrefix(MODIFIED_PREFIX).removePrefix("VL")),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistSourceIcon(browseId: String) {
    Image(
        painter = when {
            browseId.startsWith("SPOTIFY_IMPORT") -> painterResource(R.drawable.spotify)
            browseId.startsWith("RIPLAY_IMPORT") -> painterResource(R.drawable.riplay)
            browseId.isEmpty() -> painterResource(R.drawable.musical_notes)
            else -> painterResource(R.drawable.ytmusic)
        },
        contentDescription = null,
        colorFilter = when {
            browseId.startsWith("SPOTIFY_IMPORT") || browseId.startsWith("RIPLAY_IMPORT") -> null
            else -> ColorFilter.tint(Color.Red.copy(0.75f).compositeOver(Color.White))
        },
        modifier = Modifier
            .size(40.dp)
            .offset(5.dp, 5.dp)
    )
}

@Composable
private fun playlistSummaryText(
    isInitialLoading: Boolean,
    checkedAlternativeEntries: Int?,
    loadedEntries: Int,
    songCount: Int,
    visibleDuration: Long,
): String = when {
    isInitialLoading && checkedAlternativeEntries != null -> pluralStringResource(
        R.plurals.playlist_loading_alternative_count,
        checkedAlternativeEntries,
        checkedAlternativeEntries,
    )
    isInitialLoading && loadedEntries == 0 -> stringResource(R.string.common_loading_message)
    isInitialLoading -> pluralStringResource(R.plurals.playlist_loading_count, loadedEntries, loadedEntries)
    else -> pluralStringResource(
        R.plurals.library_song_count_with_duration,
        songCount,
        songCount,
        formatAsTime(visibleDuration),
    )
}
