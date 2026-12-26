package app.n_zik.android.feature.settings.dialog.home

import android.content.Context
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.json.JSONArray

import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.design.dialog.common.selection.ToggleItem
import app.n_zik.android.design.dialog.common.selection.ToggleListDialog
import app.n_zik.android.feature.settings.dialog.shared.SettingsDialogTabRow
import app.n_zik.android.feature.settings.dialog.shared.dialogOrder
import app.n_zik.android.feature.settings.components.appearance.preview.format.PortableControlList
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedOption
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.settings.preferences

/** Shared state and persistence for the home collection sort menus. */
sealed class HomeCollectionSortDialog(private val sectionTitle: Int) : ContentFramedDialog {
    protected data class SortTab(
        val textId: Int,
        val prefix: String,
        val orderKey: String,
        val availableIds: List<String>,
    )

    protected abstract val tabs: List<SortTab>
    protected abstract fun getSortIcon(id: String): Int
    protected abstract fun getSortLabelRes(id: String): Int?

    override var isActive: Boolean by mutableStateOf(false)
    override val dialogTitle: String
        @Composable get() = stringResource(R.string.settings_dialog_sort_title_format, stringResource(sectionTitle))

    internal fun searchOptions(): List<SettingsNestedOption> = tabs.flatMapIndexed { index, tab ->
        tab.availableIds.map { id ->
            SettingsNestedOption("${tab.prefix}_$id", requireNotNull(getSortLabelRes(id)), index, tab.textId)
        }
    }

    internal fun menuIds(orderKey: String): List<String> = tabs.first { it.orderKey == orderKey }.availableIds

    internal fun portableLists(): Map<String, PortableControlList> = tabs.associate { tab ->
        tab.prefix to PortableControlList(tab.orderKey, tab.availableIds, "${tab.prefix}_sort_", "_visible")
    }

    internal fun parseOrder(serialized: String, available: List<String>): List<String> =
        dialogOrder(serialized, available)

    private fun serializeOrder(order: List<String>): String = JSONArray(order).toString()

    @Composable
    private fun getSortLabel(id: String): String = getSortLabelRes(id)?.let { stringResource(it) } ?: id

    @Composable
    override fun DialogBody() {
        val ctx = LocalContext.current
        val prefs = remember { ctx.preferences }

        var selectedTabIndex by remember { mutableStateOf(0) }

        var workingOrders by remember {
            mutableStateOf(
                tabs.associate { tab ->
                    val key = tab.orderKey
                    tab to parseOrder(prefs.getString(key, "") ?: "", tab.availableIds).toMutableList()
                }.toMutableMap()
            )
        }

        var workingToggles by remember {
            mutableStateOf(
                tabs.associate { tab ->
                    val prefix = tab.prefix
                    tab to tab.availableIds.associateWith { id ->
                        prefs.getBoolean("${prefix}_sort_${id}_visible", true)
                    }.toMutableMap()
                }.toMutableMap()
            )
        }

        val currentTab = tabs[selectedTabIndex]
        val prefix = currentTab.prefix
        val lazyListState = rememberLazyListState()
        val moveItem: (String, String) -> Unit = move@ { fromKey, toKey ->
            val o = (workingOrders[currentTab] ?: return@move).toMutableList()
            val fi = o.indexOfFirst { "${prefix}_$it" == fromKey }
            val ti = o.indexOfFirst { "${prefix}_$it" == toKey }
            if (fi != -1 && ti != -1) {
                val item = o.removeAt(fi)
                o.add(ti, item)
                workingOrders = workingOrders.toMutableMap().apply { this[currentTab] = o }
            }
        }

        val items = (workingOrders[currentTab] ?: emptyList()).distinct().map { id ->
            ToggleItem("${prefix}_$id", getSortIcon(id), getSortLabel(id), "${prefix}_sort_${id}_visible", true)
        }

        ToggleListDialog(
            frameTitle = dialogTitle,
            onDismiss = ::hideDialog,
            bodyHeader = {
                SettingsDialogTabRow(
                    labels = tabs.map { stringResource(it.textId) },
                    selectedTabIndex = selectedTabIndex,
                    onTabSelected = { selectedTabIndex = it },
                )
                Spacer(modifier = Modifier.fillMaxWidth().height(8.dp).testTag("toggleListDialogTabGap"))
            },
            items = items, lazyListState = lazyListState, onMove = moveItem,
            enforceMinOneChecked = true,
            checkedStatesOverride = items.map { (workingToggles[currentTab] ?: emptyMap())[it.id.removePrefix("${prefix}_")] ?: true },
            onCheckedChange = { index, newValue ->
                val id = items[index].id.removePrefix("${prefix}_")
                val m = (workingToggles[currentTab] ?: emptyMap()).toMutableMap()
                m[id] = newValue
                workingToggles = workingToggles.toMutableMap().apply { this[currentTab] = m }
            },
            onReset = {
                workingToggles = workingToggles.toMutableMap().apply { this[currentTab] = currentTab.availableIds.associateWith { true }.toMutableMap() }
                workingOrders = workingOrders.toMutableMap().apply { this[currentTab] = currentTab.availableIds.toMutableList() }
            },
            onCancel = { hideDialog() },
            onConfirm = {
                val edit = prefs.edit()
                tabs.forEach { tab ->
                    val prefix2 = tab.prefix
                    val key = tab.orderKey
                    (workingToggles[tab] ?: emptyMap()).forEach { (id, isChecked) -> edit.putBoolean("${prefix2}_sort_${id}_visible", isChecked) }
                    edit.putString(key, serializeOrder(workingOrders[tab].orEmpty()))
                }
                edit.apply()
                Toaster.s(R.string.settings_preference_saved_message)
                hideDialog()
            }
        )
    }

    /** Restores every tab of this collection to its available sort order. */
    fun reset(context: Context) {
        val prefs = context.preferences
        val edit = prefs.edit()
        tabs.forEach { tab ->
            val prefix2 = tab.prefix
            val key = tab.orderKey
            tab.availableIds.forEach { id -> edit.putBoolean("${prefix2}_sort_${id}_visible", true) }
            edit.putString(key, serializeOrder(tab.availableIds))
        }
        edit.apply()
    }
}
