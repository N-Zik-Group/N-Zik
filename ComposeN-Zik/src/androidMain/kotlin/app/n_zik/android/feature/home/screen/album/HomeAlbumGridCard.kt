@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.feature.home.screen.album

import app.n_zik.android.feature.home.screen.CollectionSelection
import app.n_zik.android.feature.home.screen.CollectionStatistic
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp

import app.n_zik.android.app.navigation.tabs.controls.ItemSelector
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.models.Album
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.formatting.formatAsTime

@Composable
internal fun BoxScope.HomeAlbumGridCard(
    album: Album,
    thumbnailSizeDp: Dp,
    gridReady: Boolean,
    itemSelector: ItemSelector<Album>,
    disableScrollingText: () -> Boolean,
    sortBy: () -> AlbumSortBy,
    playCount: () -> Int,
    playTimeMs: () -> Long,
    typography: Typography,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    AlbumItem(
        alternative = true,
        showAuthors = true,
        album = album,
        thumbnailSizeDp = thumbnailSizeDp,
        bookmarkState = when {
            album.dislikedAt != null -> false
            album.bookmarkedAt != null -> true
            else -> null
        },
        observeBookmarkState = false,
        modifier = Modifier
            .clip(uiRoundnessShape()).combinedClickable(
                enabled = gridReady,
                onLongClick = onLongClick,
                onClick = onClick
            )
            .clip(thumbnailShape()),
        disableScrollingText = disableScrollingText(),
        isYoutubeAlbum = album.isYoutubeAlbum,
        thumbnailOverlay = {
            if( itemSelector.isActive ) {
                key(itemSelector.size) {
                    val checked = itemSelector.isSelected(album, Album::id)
                    CollectionSelection(checked)
                }
            } else if (sortBy() == AlbumSortBy.PlayCount) {
                CollectionStatistic(playCount().toString(), typography, thumbnailShape())
            } else if (sortBy() == AlbumSortBy.ListeningTime) {
                CollectionStatistic(formatAsTime(playTimeMs()), typography, thumbnailShape())
            }
        }
    )
}
