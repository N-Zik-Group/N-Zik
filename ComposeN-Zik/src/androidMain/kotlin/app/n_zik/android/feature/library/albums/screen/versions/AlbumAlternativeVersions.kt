// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.library.albums.screen.versions

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.menu.OnlineAlbumItemMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.feature.search.components.paging.ItemsList
import app.n_zik.android.data.database.state.BookmarkStateManager
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.items.AlbumItem
import app.n_zik.android.design.items.AlbumItemPlaceholder
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.helpers.ui.semiBold
import app.n_zik.innertube.Innertube

@Composable
@OptIn(ExperimentalAnimationApi::class, ExperimentalFoundationApi::class)
@UnstableApi
internal fun AlbumAlternativeVersions(
    browseId: String,
    visibleAlternatives: List<Innertube.AlbumItem>,
    navController: NavController,
    menuState: MenuState,
    hapticFeedback: HapticFeedback,
    thumbnailAlbumSizePx: Int,
    thumbnailAlbumSizeDp: Dp,
    disableScrollingText: Boolean,
    modifier: Modifier,
) {
    BasicText(
        text = stringResource(R.string.album_alternative_versions),
        style = typography().m.semiBold,
        maxLines = 1,
        modifier = modifier.padding(all = 16.dp)
    )

    val altAlbumKeys = remember(visibleAlternatives) { visibleAlternatives.map { it.key } }
    val altBookmarkStatesMap by remember(altAlbumKeys) {
        BookmarkStateManager.getAlbumBookmarkStates(altAlbumKeys)
    }.collectAsStateWithLifecycle(emptyMap(), context = NzikDispatchers.DATA)

    ItemsList(
        tag = "album/$browseId/alternatives_list",
        modifier = modifier,
        headerContent = {},
        initialPlaceholderCount = visibleAlternatives.size,
        continuationPlaceholderCount = 1,
        emptyItemsText = stringResource(R.string.album_no_alternative_version),
        knownItems = visibleAlternatives,
        itemContent = { album ->
            AlbumItem(
                alternative = true,
                album = album,
                thumbnailSizePx = thumbnailAlbumSizePx,
                thumbnailSizeDp = thumbnailAlbumSizeDp,
                bookmarkState = altBookmarkStatesMap[album.key],
                observeBookmarkState = false,
                modifier = Modifier
                    .animateItem(fadeInSpec = null)
                    .clip(uiRoundnessShape()).combinedClickable(
                        onClick = {
                            navController.navigate(route = "${NavRoutes.album.name}/${album.key}")
                        },
                        onLongClick = {
                            menuState.display {
                                OnlineAlbumItemMenu(
                                    navController = navController,
                                    album = album
                                ).MenuComponent()
                            }
                            hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    ),
                disableScrollingText = disableScrollingText
            )
        },
        itemPlaceholderContent = { index ->
            val alternative = visibleAlternatives.getOrNull(index)
            AlbumItemPlaceholder(
                thumbnailSizeDp = thumbnailAlbumSizeDp,
                alternative = true,
                metadataLines = if (alternative?.year.isNullOrBlank()) 0 else 1,
                title = alternative?.info?.name?.let(::cleanPrefix),
                metadata = alternative?.year?.let(::listOf),
            )
        }
    )
}
