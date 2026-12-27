package app.n_zik.android.feature.home.screen.songs

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.app.navigation.floating.FloatingActionSiblingSpace
import app.n_zik.android.app.navigation.chrome.sideAwareLandscapeBarsToggleButton
import app.n_zik.android.app.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.app.navigation.floating.MultiFloatingActionsContainer
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showFloatingIconKey

@OptIn(ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.HomeSongsFloatingActions(
    lazyGridState: LazyGridState,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val showFloatingIcon by rememberPreference( showFloatingIconKey, false )
    val barsToggle = sideAwareLandscapeBarsToggleButton()
    FloatingActionsContainerWithScrollToTop(
        reservedEndSpace = if (showFloatingIcon) FloatingActionSiblingSpace else 0.dp,
        lazyGridState = lazyGridState,
        iconId = barsToggle?.iconId,
        onClick = barsToggle?.onClick
    )

    if( showFloatingIcon )
        MultiFloatingActionsContainer(
            iconId = R.drawable.search,
            onClick = onSearch,
            onClickSettings = onSettings,
            onClickSearch = onSearch
        )
}
