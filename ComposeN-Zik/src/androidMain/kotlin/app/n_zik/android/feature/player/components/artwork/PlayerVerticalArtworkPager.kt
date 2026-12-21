package app.n_zik.android.feature.player.components.artwork

import androidx.compose.foundation.gestures.TargetedFlingBehavior
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun PlayerVerticalArtworkPager(
    state: PagerState,
    key: (Int) -> Any,
    geometry: PlayerCarouselGeometry,
    viewportHeight: Dp,
    flingBehavior: TargetedFlingBehavior,
    userScrollEnabled: Boolean,
    modifier: Modifier,
    content: @Composable PagerScope.(Int) -> Unit,
) {
    val centerPadding = ((viewportHeight - geometry.pageSize) / 2).coerceAtLeast(0.dp)
    VerticalPager(
        state = state,
        key = key,
        pageSize = PageSize.Fixed(geometry.pageSize),
        pageSpacing = geometry.pageSpacing,
        contentPadding = PaddingValues(top = centerPadding, bottom = centerPadding),
        beyondViewportPageCount = 2,
        flingBehavior = flingBehavior,
        userScrollEnabled = userScrollEnabled,
        modifier = modifier,
        pageContent = content,
    )
}
