package app.n_zik.android.feature.library.playlists.menu.online

import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.design.menu.GridMenu
import app.n_zik.android.design.menu.ListMenu
import app.n_zik.android.design.menu.entries.MenuSectionTitle
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon

internal data class OnlinePlaylistMenuSection(val title: Int, val actions: List<MenuIcon>)

@Composable
internal fun PlaylistListMenu(sections: List<OnlinePlaylistMenuSection>) = ListMenu.Menu(title = null, showDragHandle = false) {
    sections.forEach { section ->
        MenuSectionTitle(stringResource(section.title))
        section.actions.forEach { it.ListMenuItem() }
    }
}

@Composable
internal fun PlaylistGridMenu(sections: List<OnlinePlaylistMenuSection>) = GridMenu.Menu(title = null, showDragHandle = false) {
    sections.forEach { section ->
        item(span = { GridItemSpan(maxLineSpan) }) {
            MenuSectionTitle(stringResource(section.title))
        }
        section.actions.forEach { action -> item { action.GridMenuItem() } }
    }
}
