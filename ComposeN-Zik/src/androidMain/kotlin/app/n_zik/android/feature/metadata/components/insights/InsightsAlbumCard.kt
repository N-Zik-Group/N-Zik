package app.n_zik.android.feature.metadata.components.insights

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.navigation.NavController

import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.AlbumItemPlaceholder
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.models.Album

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InsightsAlbumCard(
    album: Album,
    size: Dp,
    forceShimmer: Boolean,
    navController: NavController,
) {
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current
    if (forceShimmer) {
        AlbumItemPlaceholder(
            thumbnailSizeDp = size, alternative = true,
            metadataLines = listOf(album.authorsText, album.year).count { !it.isNullOrBlank() },
        )
    } else AlbumItem(
        album = album,
        thumbnailSizeDp = size,
        alternative = true,
        showAuthors = true,
        showInfo = true,
        yearCentered = true,
        disableScrollingText = false,
        modifier = Modifier
            .clip(uiRoundnessShape())
            .combinedClickable(
                onClick = {
                    navController.navigate("album/${album.id}")
                },
                onLongClick = {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuState.display {
                        OnlineAlbumItemMenu(
                            navController = navController,
                            album = album.toInnertube()
                        ).MenuComponent()
                    }
                }
            ),
        thumbnailOverlay = {
            Box(modifier = Modifier.fillMaxSize()) {
                album.rating?.let { rating ->
                    InsightsRating(rating)
                }
            }
        }
    )
}
