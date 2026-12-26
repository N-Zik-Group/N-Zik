package app.n_zik.android.feature.library.songs.menu

import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.collection.LikeComponent
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.menu.entries.MenuSectionTitle

/** Hidden favorites must not reserve an empty cell in the local grid. */
internal fun visibleLocalGridAction(button: Button): Boolean =
    button is MenuIcon && (button !is LikeComponent || button.isMenuVisible)

@Composable
internal fun ListenTogetherListSection(actions: List<MenuIcon>) {
    if (actions.isEmpty()) return
    MenuSectionTitle(stringResource(R.string.listen_together_title))
    actions.forEach { it.ListMenuItem() }
}

internal fun LazyGridScope.listenTogetherGridSection(actions: List<MenuIcon>) {
    if (actions.isEmpty()) return
    item(span = { GridItemSpan(maxLineSpan) }) {
        MenuSectionTitle(stringResource(R.string.listen_together_title))
    }
    actions.forEach { action -> item { action.GridMenuItem() } }
}
