package app.n_zik.android.components.ui.screens.home.artist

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
import app.n_zik.android.components.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.components.search.SearchNoResults
import app.n_zik.android.ui.styling.Dimensions

@Composable
internal fun HomeArtistEmptyGrid(
    showEmptyGrid: Boolean,
    scrollContentInsetProvider: () -> Dp,
    headerOffsetPx: () -> Float,
    isFilterBlank: () -> Boolean,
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
            if (isFilterBlank()) SearchNoResults(text = stringResource(R.string.common_empty_items))
        }
    }
}
