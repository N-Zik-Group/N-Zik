package app.n_zik.android.components.ui.screens.home.songs

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.components.navigation.floating.FloatingActionSiblingSpace
import app.n_zik.android.components.navigation.chrome.sideAwareLandscapeBarsToggleButton
import app.n_zik.android.components.navigation.floating.FloatingActionsContainerWithScrollToTop
import app.n_zik.android.components.navigation.floating.MultiFloatingActionsContainer
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.core.settings.showFloatingIconKey

@OptIn(ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.HomeSongsFloatingActions(
    lazyListState: LazyListState,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val showFloatingIcon by rememberPreference( showFloatingIconKey, false )
    val barsToggle = sideAwareLandscapeBarsToggleButton()
    FloatingActionsContainerWithScrollToTop(
        reservedEndSpace = if (showFloatingIcon) FloatingActionSiblingSpace else 0.dp,
        lazyListState = lazyListState,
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
