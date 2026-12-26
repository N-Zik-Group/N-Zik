package app.n_zik.android.feature.home.screen

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp

import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.design.styling.Dimensions
import app.n_zik.android.feature.home.screen.header.HomeCollapsingHeader
import app.n_zik.android.feature.home.screen.header.rememberHomeHeaderConnection

@Composable
internal fun HomeCollectionLayout(
    lazyGridState: LazyGridState,
    headerOffsetState: MutableFloatState,
    hasItems: Boolean,
    topContentInsetProvider: () -> Dp,
    scrollContentInsetProvider: () -> Dp,
    header: @Composable (MutableFloatState, MutableIntState) -> Unit,
    content: @Composable BoxScope.(PaddingValues, Int, Float) -> Unit,
) {
    val headerHeightState = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val headerHeight by headerHeightState
    val headerOffset by headerOffsetState

    val nestedScrollConnection = rememberHomeHeaderConnection(headerHeight, headerOffsetState, hasItems, scrollState = lazyGridState)

    HomeChromeLayout(
        modifier = Modifier.fillMaxSize().nestedScroll(nestedScrollConnection),
        header = {
            HomeCollapsingHeader(
                headerOffset = headerOffsetState,
                headerHeight = headerHeightState,
                topContentInset = topContentInsetProvider,
            ) { header(headerOffsetState, headerHeightState) }
        },
    ) {
        val headerDensity = androidx.compose.ui.platform.LocalDensity.current
        val gridPadding = rememberPageChromeContentPadding(
            topInsetProvider = scrollContentInsetProvider,
            base = PaddingValues(bottom = Dimensions.bottomSpacer),
            extraTopProvider = { with(headerDensity) { headerHeight.toDp() } },
        )
        content(gridPadding, headerHeight, headerOffset)
    }
}

internal fun <T> List<T>.moveCollectionItem(from: Any?, to: Any?, key: (T) -> String): List<T>? {
    val sourceIndex = indexOfFirst { key(it) == from }
    val targetIndex = indexOfFirst { key(it) == to }
    if (sourceIndex < 0 || targetIndex < 0) return null
    return toMutableList().apply { add(targetIndex, removeAt(sourceIndex)) }
}
