package app.n_zik.android.components.dialog.settings.navigation

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.components.dialog.common.selection.ToggleItem
import app.n_zik.android.components.dialog.common.selection.ToggleListDialog
import app.n_zik.android.components.dialog.settings.home.buildHomeTabDefs
import app.n_zik.android.components.dialog.settings.home.defaultHomeTabsOrder
import app.n_zik.android.components.navigation.dock.DockToolbarPreferences
import app.n_zik.android.components.navigation.dock.DockToolbarTab
import app.n_zik.android.components.navigation.dock.artistDockTabs
import app.n_zik.android.components.navigation.dock.searchDockTabs
import app.n_zik.android.components.navigation.dock.searchResultDockTabs
import app.n_zik.android.components.navigation.dock.statisticsDockTabs
import app.n_zik.android.components.settings.common.navigation.SettingsNestedOption
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.core.settings.preferences

/** Reorders expanded dock tabs with the same drag interaction as other toolbar dialogs. */
object DockToolbarSettingsDialog : ContentFramedDialog {

    private val homeTabs = defaultHomeTabsOrder.map(buildHomeTabDefs()::getValue).map { tab ->
        val id = when (tab.id) {
            "quickpicks" -> "floating_dock_home"
            "songs" -> "musical_notes"
            "artists" -> "people"
            "albums" -> "album"
            else -> "library"
        }
        DockToolbarTab(id, tab.labelRes, tab.iconRes)
    }
    private val tabsById = (homeTabs + searchDockTabs + searchResultDockTabs + statisticsDockTabs + artistDockTabs)
        .groupBy { it.id }
    private val tabs = tabsById.mapValues { (_, sameIcon) -> sameIcon.first() }

    // The shared library tab follows the opening tabs of both Search and Artist.
    internal val defaultOrder = (homeTabs.filterNot { it.id == "library" } + searchResultDockTabs +
        searchDockTabs + statisticsDockTabs + artistDockTabs).map(DockToolbarTab::id).distinct()

    internal fun searchOptions(): List<SettingsNestedOption> = tabs.values.map { tab ->
        val alternateLabel = tabsById.getValue(tab.id).firstOrNull { it.labelRes != tab.labelRes }?.labelRes
        SettingsNestedOption(tab.id, tab.labelRes, descriptionRes = alternateLabel)
    }

    override val dialogTitle: String
        @Composable get() = stringResource(R.string.settings_dock_expanded_tab_order_label)
    override var isActive: Boolean by mutableStateOf(false)

    @Composable
    override fun DialogBody() {
        val context = LocalContext.current
        val prefs = context.preferences
        var order by remember {
            mutableStateOf(DockToolbarPreferences.orderedIds(defaultOrder,
                prefs.getString(DockToolbarPreferences.orderKey, "").orEmpty()))
        }
        val listState = rememberLazyListState()
        val moveItem: (String, String) -> Unit = { fromKey, toKey ->
            val fromIndex = order.indexOf(fromKey)
            val toIndex = order.indexOf(toKey)
            if (fromIndex >= 0 && toIndex >= 0) {
                order = order.toMutableList().apply { add(toIndex, removeAt(fromIndex)) }
            }
        }
        ToggleListDialog(
            frameTitle = dialogTitle,
            onDismiss = ::hideDialog,
            items = order.map { id ->
                val tab = tabs.getValue(id)
                ToggleItem(tab.id, tab.iconRes, stringResource(tab.labelRes), "", true)
            },
            lazyListState = listState,
            onMove = moveItem,
            lockedCheckedIds = order.toSet(),
            checkedStatesOverride = order.map { true },
            onReset = { order = defaultOrder },
            onCancel = ::hideDialog,
            onConfirm = {
                prefs.edit().apply {
                    if (order == defaultOrder) remove(DockToolbarPreferences.orderKey)
                    else putString(DockToolbarPreferences.orderKey, DockToolbarPreferences.serializeOrder(order))
                }.apply()
                Toaster.s(R.string.settings_preference_saved_message)
                hideDialog()
            },
        )
    }
}
