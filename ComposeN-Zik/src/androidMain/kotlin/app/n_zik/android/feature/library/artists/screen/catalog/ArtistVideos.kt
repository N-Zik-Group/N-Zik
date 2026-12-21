package app.n_zik.android.feature.library.artists.screen.catalog

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.feature.player.video.menu.VideoItemMenu
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.feature.library.artists.screen.playback.ArtistPlaybackSource
import app.n_zik.android.design.swipe.SwipeablePlaylistItem
import app.n_zik.android.design.swipe.playlistSwipeDownload
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.design.header.Title
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.items.VideoItemPlaceholder
import app.n_zik.android.feature.search.components.paging.ItemsPage
import app.n_zik.android.feature.search.components.paging.rememberItemsPageScope
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.playback.controls.enqueueFromSwipe
import app.n_zik.android.playback.controls.playNextFromSwipe
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.BrowseEndpoint

@OptIn(ExperimentalFoundationApi::class)
@UnstableApi
@ExperimentalTextApi
@ExperimentalAnimationApi
@Composable
fun ArtistVideos(
    navController: NavController,
    browseId: String,
    params: String?,
    miniPlayer: @Composable () -> Unit
) {
    val source = remember(navController, browseId, params) {
        ArtistPlaybackSource.fromVideoOrigin(
            navController.previousBackStackEntry?.savedStateHandle?.get(ArtistPlaybackSource.VIDEO_ORIGIN),
            browseId,
        )
    }
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current

    val disableScrollingText by rememberPreference(disableScrollingTextKey, false)

    val thumbnailHeightDp = 72.dp
    val thumbnailWidthDp = 128.dp

    val pageTag = "artist/$browseId/videos/$params"
    val pageScope = rememberItemsPageScope(isSearch = false)
    val itemsPage by key(pageScope, pageTag) {
        persist<Innertube.ItemsPage<Innertube.Item>?>(pageScope.cacheTag(pageTag))
    }

    Skeleton(
        navController = navController,
        miniPlayer = miniPlayer,
        topInsetHandledByContent = true,
        navBarContent = {}
    ) {
        ItemsPage(
            contentPadding = rememberPageChromeContentPadding(PaddingValues(bottom = Dimensions.bottomSpacer)),
            tag = pageTag,
            collectAllPages = true,
            headerContent = {
                Title(
                    title = itemsPage?.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.search_videos_title),
                    verticalPadding = 4.dp,
                )
            },
            itemContent = { item ->
                val video = item as? Innertube.VideoItem
                val song = item as? Innertube.SongItem

                val mediaItem = (video?.asMediaItem ?: song?.asMediaItem)?.let { source?.tag(it) ?: it }
                if (mediaItem != null) {
                    SwipeablePlaylistItem(
                        mediaItem = mediaItem,
                        onPlayNext = {
                            binder?.player.playNextFromSwipe(mediaItem)
                        },
                        onDownload = playlistSwipeDownload(mediaItem, isVideo = video != null),
                        onEnqueue = {
                            binder?.player?.enqueueFromSwipe(mediaItem)
                        }
                    ) {
                        VideoItem(
                            thumbnailUrl = video?.thumbnail?.url ?: song?.thumbnail?.url,
                            duration = video?.durationText ?: song?.durationText,
                            title = item.title,
                            uploader = (video?.authors ?: song?.authors).artistEntryNames().joinToString(", "),
                            views = video?.viewsText,
                            thumbnailWidthDp = thumbnailWidthDp,
                            thumbnailHeightDp = thumbnailHeightDp,
                            modifier = Modifier
                                .background(colorPalette().background0)
                                .clip(uiRoundnessShape()).combinedClickable(
                                    onLongClick = {
                                        menuState.display {
                                            VideoItemMenu(
                                                navController = navController,
                                                mediaItem = mediaItem
                                            ).MenuComponent()
                                        }
                                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                    onClick = {
                                        binder?.stopRadio()
                                        binder?.player?.forcePlay(mediaItem)
                                    }
                                ),
                            disableScrollingText = disableScrollingText
                        )
                    }
                }
            },
            itemPlaceholderContent = { item ->
                VideoItemPlaceholder(
                    thumbnailHeightDp = thumbnailHeightDp,
                    thumbnailWidthDp = thumbnailWidthDp,
                    video = item as? Innertube.VideoItem,
                )
            },
            itemsPageProvider = { continuation ->
                if (continuation == null) {
                    YtMusic.getArtistItemsPage(BrowseEndpoint(browseId.removePrefix(MODIFIED_PREFIX), params)).map {
                        Innertube.ItemsPage(it.items, it.continuation, it.title)
                    }
                } else {
                    YtMusic.getArtistItemsContinuation(continuation).mapCatching { continuationPage ->
                        val page = checkNotNull(continuationPage) { "Unrecognized artist video continuation" }
                        Innertube.ItemsPage(page.items, page.continuation)
                    }
                }
            },
        )
    }
}
