package app.n_zik.android.feature.player.screen.fullscreen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.feature.player.components.background.rememberCoverSpin
import app.n_zik.android.feature.player.components.slide.flingBehaviorFor
import app.n_zik.android.feature.player.options.PlayerSwipeSensitivity
import app.n_zik.android.feature.player.screen.artwork.AttachPlayerArtworkPager

@Composable
@OptIn(ExperimentalFoundationApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
internal fun PlayerFullscreenArtworkPager(
    pagerState: PagerState,
    player: Player,
    playerUpdateTrigger: Int,
    appRunningInBackground: Boolean,
    playerContentVisible: Boolean,
    swipeSensitivity: PlayerSwipeSensitivity,
    beyondViewportPageCount: Int,
    rotateCover: () -> Boolean,
    decorationsActive: Boolean,
    isPlaying: () -> Boolean,
    fullCoverPresentation: Boolean,
    expectsForegroundCover: Boolean,
    visiblePlayerArtwork: Boolean,
    mediaItemAt: (Int) -> MediaItem?,
    coverUrl: (MediaItem?) -> String?,
    fullCoverPage: @Composable () -> Unit,
    blurredCover: @Composable (
        thumbnailUrl: String,
        presentationMediaId: String?,
        publishArtworkColors: Boolean,
        allowOwnRotation: Boolean,
        coverModifier: @Composable () -> Modifier,
    ) -> Unit,
    coverModifier: @Composable (page: Int, rotation: State<Float>) -> Modifier,
    settleDelayMillis: Long = 0L,
    pagerModifier: @Composable () -> Modifier = { Modifier },
    pageLayout: @Composable (page: Int, artwork: @Composable () -> Unit) -> Unit = { _, artwork -> artwork() },
) {
    val fling = flingBehaviorFor(pagerState, sensitivity = swipeSensitivity)
    pagerState.AttachPlayerArtworkPager(
        player,
        playerUpdateTrigger,
        appRunningInBackground,
        playerContentVisible,
        settleDelayMillis = settleDelayMillis,
    )

    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = beyondViewportPageCount,
        flingBehavior = fling,
        userScrollEnabled = !rotateCover(),
        modifier = pagerModifier(),
    ) { page ->
        val isSettledCover = page == pagerState.settledPage
        val rotatesFullscreenCover = rotateCover()
        val rotation = rememberCoverSpin(
            active = decorationsActive && isSettledCover && rotatesFullscreenCover && !fullCoverPresentation,
            playing = isPlaying(),
            rotationMillis = 30_000,
            coastDegrees = 10f,
        )

        pageLayout(page) {
            if (fullCoverPresentation) {
                fullCoverPage()
            } else {
                val item = mediaItemAt(page)
                val thumbnailUrl = coverUrl(item).orEmpty()
                val isCurrentPage = page == pagerState.currentPage
                blurredCover(
                    thumbnailUrl,
                    item?.mediaId?.takeIf { expectsForegroundCover && isCurrentPage },
                    visiblePlayerArtwork && isCurrentPage,
                    decorationsActive && isSettledCover && !rotatesFullscreenCover,
                ) {
                    coverModifier(page, rotation)
                }
            }
        }
    }
}
