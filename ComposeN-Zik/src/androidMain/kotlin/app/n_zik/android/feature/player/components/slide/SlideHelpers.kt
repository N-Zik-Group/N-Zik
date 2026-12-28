package app.n_zik.android.feature.player.components.slide

import app.n_zik.android.design.glass.feedback.glassGlobalIndication

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.feature.player.options.PlayerSwipeSensitivity
import app.n_zik.android.design.layout.modifiers.doubleShadowDrop
import app.n_zik.android.design.glass.material.surfaces.glassImageRim
import app.n_zik.android.feature.player.components.artwork.ModernPlayerArtworkInset
import app.n_zik.android.feature.player.components.artwork.PlayerArtworkShadowOverflow
import app.n_zik.android.feature.player.components.artwork.playerArtworkNeighborEdge
import app.n_zik.android.feature.player.components.artwork.registerPlayerArtworkShadow
import app.n_zik.android.design.styling.thumbnailShape
import kotlin.math.absoluteValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import app.n_zik.android.BuildConfig
import timber.log.Timber


/** Use the same release sensitivity in either orientation. */
fun PlayerSwipeSensitivity.carouselSnapThreshold(): Float = when (this) {
    PlayerSwipeSensitivity.VeryHigh -> 0.15f
    PlayerSwipeSensitivity.High -> 0.20f
    PlayerSwipeSensitivity.Medium -> 0.25f
    PlayerSwipeSensitivity.Low -> 0.35f
}

/** Duration used for player pager settle animations. */
const val SLIDE_SETTLE_DURATION_MS = 250
internal const val CAROUSEL_SETTLE_DURATION_MS = 340

internal fun playerPagerSettleAnimation(durationMillis: Int) =
    tween<Float>(durationMillis, easing = FastOutSlowInEasing)

/** Keep tightly stacked pages from travelling several tracks during a small drag. */
internal class CarouselDragConnection(
    private val pageStridePx: () -> Float,
    private val sensitivity: PlayerSwipeSensitivity,
) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        val stride = pageStridePx().coerceAtLeast(1f)
        val dragFraction = (stride / sensitivity.threshold).coerceAtMost(1f)
        if (dragFraction == 1f) return Offset.Zero
        return Offset(0f, available.y * (1f - dragFraction))
    }
}

@Composable
fun Modifier.landscapeCarouselDrag(
    state: PagerState,
    sensitivity: PlayerSwipeSensitivity,
): Modifier = nestedScroll(remember(state, sensitivity) {
    CarouselDragConnection(
        pageStridePx = { (state.layoutInfo.pageSize + state.layoutInfo.pageSpacing).toFloat() },
        sensitivity = sensitivity,
    )
})

/** Single source for the player pager fling behavior. */
@Composable
@OptIn(UnstableApi::class)
fun flingBehaviorFor(
    state: PagerState,
    sensitivity: PlayerSwipeSensitivity = PlayerSwipeSensitivity.Medium,
    snapDurationMillis: Int = SLIDE_SETTLE_DURATION_MS,
): TargetedFlingBehavior {
    // PagerDefaults remembers its provider without keying snapPositionalThreshold.
    // Recreate only that provider when the user's sensitivity changes.
    return key(sensitivity, snapDurationMillis) {
        PagerDefaults.flingBehavior(
            state = state,
            snapAnimationSpec = playerPagerSettleAnimation(snapDurationMillis),
            snapPositionalThreshold = sensitivity.carouselSnapThreshold(),
        )
    }
}

/** Returns true when a settled page change should trigger playback. */
fun shouldPlaySettledPage(
    previousPage: Int,
    settledPage: Int,
    currentMediaItemIndex: Int,
): Boolean = previousPage != settledPage && settledPage != currentMediaItemIndex

/** Observes the settled page and plays the newly settled track. */
@Composable
fun PagerState.slideSettledPageEffect(
    currentMediaItemIndex: () -> Int,
    playAtIndex: (Int) -> Unit,
    delayMillis: Long = 0L,
    transportMoveInProgress: () -> Boolean = { false },
) {
    val currentIndex = rememberUpdatedState(currentMediaItemIndex)
    val play = rememberUpdatedState(playAtIndex)
    val movingFromButton = rememberUpdatedState(transportMoveInProgress)
    LaunchedEffect(this, delayMillis) {
        observeSettledPlayerPages(snapshotFlow {
            // Drag and fling can be separate scroll mutations. An idle fractional
            // offset between them must not start playback and interrupt snapping.
            if (BuildConfig.DEBUG && !isScrollInProgress) {
                Timber.tag("PlayerPager").d(
                    "Idle current=%d settled=%d offset=%f size=%d spacing=%d forward=%s backward=%s",
                    currentPage, settledPage, currentPageOffsetFraction,
                    layoutInfo.pageSize, layoutInfo.pageSpacing, canScrollForward, canScrollBackward,
                )
            }
            settledPage to (movingFromButton.value() || isScrollInProgress || currentPageOffsetFraction.absoluteValue > 0.001f)
        },
            initialPage = settledPage, currentMediaItemIndex = { currentIndex.value() },
            playAtIndex = { play.value(it) }, delayMillis = delayMillis)
    }
}

/** Cancels obsolete settle requests before they can change playback. */
internal suspend fun observeSettledPlayerPages(
    pages: Flow<Pair<Int, Boolean>>,
    initialPage: Int,
    currentMediaItemIndex: () -> Int,
    playAtIndex: (Int) -> Unit,
    delayMillis: Long,
) {
    var previousPage = initialPage
    pages.distinctUntilChanged().collectLatest { (page, scrolling) ->
        if (scrolling) return@collectLatest
        val previous = previousPage
        val playing = currentMediaItemIndex()
        if (!shouldPlaySettledPage(previous, page, playing)) {
            previousPage = page
            return@collectLatest
        }
        if (delayMillis > 0L) delay(delayMillis)
        if (currentMediaItemIndex() == playing) {
            playAtIndex(page)
            previousPage = page
        }
    }
}

/** Shared z-index mapping for player thumbnails. */
fun itemZIndexFor(page: Int, currentPage: Int): Float = when {
    page == currentPage -> 1f
    page == currentPage + 1 || page == currentPage - 1 -> 0.85f
    page == currentPage + 2 || page == currentPage - 2 -> 0.78f
    page == currentPage + 3 || page == currentPage - 3 -> 0.73f
    page == currentPage + 4 || page == currentPage - 4 -> 0.68f
    page == currentPage + 5 || page == currentPage - 5 -> 0.63f
    else -> 0.57f
}

/** Shared transform values for player thumbnails. */
fun thumbnailCoverTransform(pageOffset: Float, alphaStart: Float, scaleStart: Float): Triple<Float, Float, Float> {
    val alphaFraction = 1f - pageOffset.coerceIn(0f, 1f)
    val scaleFraction = 1f - pageOffset.coerceIn(0f, 5f)
    return Triple(
        lerp(alphaStart, 1f, alphaFraction),
        lerp(scaleStart, 1f, scaleFraction),
        lerp(scaleStart, 1f, scaleFraction),
    )
}

@Composable
fun Modifier.slideConditional(
    condition: Boolean,
    modifier: @Composable Modifier.() -> Modifier,
): Modifier = if (condition) {
    then(modifier(Modifier))
} else {
    this
}

/** Shared item modifier chain for the Modern player thumbnails. */
@Composable
fun Modifier.playerThumbnailCover(
    pagerState: PagerState,
    page: Int,
    padding: Dp,
    carousel: Boolean,
    scaleAlways: Boolean,
    scaleStart: Float,
    alphaStart: Float = scaleStart,
    thumbnailType: ThumbnailType,
    showCoverThumbnailAnimation: Boolean,
    onTap: (Int) -> Unit,
    onLongClick: ((Int) -> Unit)?,
    shadowOverflow: PlayerArtworkShadowOverflow? = null,
    replayArtworkOverflow: Boolean = carousel,
    allowBoundedArtworkOverflow: Boolean = true,
): Modifier {
    val modern = thumbnailType == ThumbnailType.Modern
    val transformEnabled = scaleAlways || carousel
    val clipShape = thumbnailShape()
    val coverShape = if (showCoverThumbnailAnimation) CircleShape else clipShape
    return this
        .aspectRatio(1f)
        .padding(all = padding)
        .slideConditional(transformEnabled) {
            graphicsLayer {
                val pageOffset =
                    (pagerState.currentPage - page + pagerState.currentPageOffsetFraction).absoluteValue
                val (alphaValue, scaleYValue, scaleXValue) = thumbnailCoverTransform(pageOffset, alphaStart, scaleStart)
                alpha = alphaValue
                scaleY = scaleYValue
                scaleX = scaleXValue
            }
        }
        .slideConditional(modern) {
            padding(all = ModernPlayerArtworkInset)
        }
        .slideConditional(carousel && allowBoundedArtworkOverflow && modern) {
            playerArtworkNeighborEdge(shadowOverflow, replayArtworkOverflow) { page != pagerState.currentPage }
        }
        .slideConditional(modern) {
            doubleShadowDrop(
                coverShape,
                4.dp,
                8.dp,
            )
        }
        .registerPlayerArtworkShadow(
            overflow = shadowOverflow,
            shape = coverShape,
            alpha = {
                if (transformEnabled) thumbnailCoverTransform(
                    (pagerState.currentPage - page + pagerState.currentPageOffsetFraction).absoluteValue,
                    alphaStart,
                    scaleStart,
                ).first else 1f
            },
            zIndex = { itemZIndexFor(page, pagerState.currentPage) },
            isVisible = { carousel && replayArtworkOverflow || pagerState.layoutInfo.visiblePagesInfo.any { it.index == page } },
            shadow = modern,
            imageOverflow = carousel && replayArtworkOverflow,
            carousel = carousel,
            isNeighbor = { allowBoundedArtworkOverflow && modern && page != pagerState.currentPage },
            boundedImageOverflow =
                if (allowBoundedArtworkOverflow && carousel && !replayArtworkOverflow && modern) {
                    {
                        pagerState.isScrollInProgress ||
                            (page != pagerState.currentPage && pagerState.currentPageOffsetFraction.absoluteValue <= .001f)
                    }
                } else null,
        )
        .clip(clipShape)
        .glassImageRim(coverShape)
        .combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = glassGlobalIndication(null),
            onClick = { onTap(page) },
            onLongClick = onLongClick?.let { action -> { action(page) } },
        )
}
