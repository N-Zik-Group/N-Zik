package app.n_zik.android.design.menu.entries

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable

import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon

internal inline fun List<Button>.forEachMenuButton(
    indices: IntRange,
    include: (Button) -> Boolean,
    render: (Button) -> Unit,
) {
    for (index in indices) {
        val button = getOrNull(index) ?: continue
        if (include(button)) render(button)
    }
}

@Composable
internal fun List<Button>.ListMenuItems(
    indices: IntRange,
    include: (Button) -> Boolean = { true },
) {
    forEachMenuButton(indices, include) { (it as? MenuIcon)?.ListMenuItem() }
}

internal fun LazyGridScope.gridMenuItems(
    buttons: List<Button>,
    indices: IntRange,
    include: (Button) -> Boolean = { true },
) {
    buttons.forEachMenuButton(indices, include) { button ->
        // Keep the grid slot even if an action has no icon in this presentation.
        item { (button as? MenuIcon)?.GridMenuItem() }
    }
}
