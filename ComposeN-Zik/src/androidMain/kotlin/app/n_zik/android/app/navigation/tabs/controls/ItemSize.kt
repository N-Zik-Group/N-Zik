package app.n_zik.android.app.navigation.tabs.controls

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import app.n_zik.android.R
import app.n_zik.android.design.menu.entries.SelectionMenu
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.theme.options.HomeItemSize
import app.n_zik.android.data.settings.Preference
import app.n_zik.android.design.theme.options.LibraryDisplay

class ItemSize private constructor(
    val menuState: MenuState,
    private val sizeState: MutableState<HomeItemSize>,
    val displayButton: ItemDisplay? = null,
): MenuIcon, Descriptive {

    companion object {
        @JvmStatic
        @Composable
        fun init(
            key: Preference.Key<HomeItemSize>,
            display: Preference.Key<LibraryDisplay>? = null,
        ): ItemSize {
            val menu = LocalMenuState.current
            val sizeState = Preference.remember(key)
            val button = display?.let {
                val layout = Preference.remember(it)
                ItemDisplay(menu, DisplayPreset.from(layout.value, sizeState.value)) { preset ->
                    preset.gridSize?.let { size -> sizeState.value = size }
                    layout.value = preset.layout
                }
            }
            return ItemSize(menu, sizeState, button)
        }
    }

    override val iconId: Int = R.drawable.resize
    override val messageId: Int = R.string.common_size_label
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.common_size_label )

    val size: HomeItemSize
        get() = sizeState.value

    val display: LibraryDisplay get() = displayButton?.preset?.layout ?: LibraryDisplay.GRID
    val isGrid: Boolean get() = display.isGrid
    val artworkSize: Dp get() = if (isGrid) size.dp else display.artworkSize
    val columns: GridCells get() = if (isGrid) GridCells.Adaptive(size.dp) else GridCells.Fixed(1)

    override fun onShortClick() {
        menuState.display {
            SelectionMenu(
                title = stringResource(R.string.common_size_label),
                choices = HomeItemSize.entries,
                selectedChoice = size,
                label = { it.text },
                icon = { it.iconId },
                onSelected = { selected ->
                    sizeState.value = selected
                    menuState.hide()
                },
            )
        }
    }
}

/** Exposes the same six presets from toolbars and search headers. */
class ItemDisplay internal constructor(
    private val menuState: MenuState,
    val preset: DisplayPreset,
    private val select: (DisplayPreset) -> Unit,
) : MenuIcon, Descriptive {
    override val iconId: Int get() = preset.icon
    override val messageId: Int = R.string.library_display_action
    override val menuIconTitle: String
        @Composable get() = stringResource(messageId)

    override fun onShortClick() {
        menuState.display {
            SelectionMenu(
                title = stringResource(messageId),
                choices = DisplayPreset.entries,
                selectedChoice = preset,
                label = { stringResource(it.label) },
                icon = { it.icon },
                onSelected = { selected ->
                    select(selected)
                    menuState.hide()
                },
            )
        }
    }
}
