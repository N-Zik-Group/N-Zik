package app.n_zik.android.feature.home.screen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.search.components.feedback.SearchNoResults
import app.n_zik.android.design.styling.Dimensions

@Composable
internal fun HomeCollectionEmptyGrid(
    showEmptyGrid: Boolean,
    scrollContentInsetProvider: () -> Dp,
    headerOffsetPx: () -> Float,
    isFilterBlank: () -> Boolean,
    emptyMessage: () -> Int = { R.string.common_empty_items },
) {
    if (showEmptyGrid) {
        Box(
            modifier = Modifier.fillMaxSize().padding(
                rememberPageChromeContentPadding(
                    topInsetProvider = scrollContentInsetProvider,
                    base = PaddingValues(
                        top = with(LocalDensity.current) { headerOffsetPx().coerceAtLeast(0f).toDp() },
                        bottom = Dimensions.bottomSpacer,
                    ),
                ),
            ),
            contentAlignment = Alignment.Center
        ) {
            if (isFilterBlank()) SearchNoResults(text = stringResource(emptyMessage()))
        }
    }
}
