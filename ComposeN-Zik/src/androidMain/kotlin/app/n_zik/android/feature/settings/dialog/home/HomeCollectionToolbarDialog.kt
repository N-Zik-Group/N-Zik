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
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.design.dialog.common.selection.ToggleItem
import app.n_zik.android.design.dialog.common.selection.ToggleListDialog
import app.n_zik.android.feature.settings.dialog.shared.SettingsDialogTabRow
import app.n_zik.android.feature.settings.dialog.shared.rememberSettingsDialogTabTransition
import app.n_zik.android.feature.settings.components.appearance.preview.format.PortableControlList
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedOption
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.data.settings.preferences

/** Shared editor for the collection toolbars, with separate state per dialog. */
sealed class HomeCollectionToolbarDialog(
    private val section: String,
    private val sectionTitle: Int,
    syncLabelId: Int,
    private val sortIds: (String) -> List<String>,
    private val toolbarTabs: List<Triple<String, String, String>>,
    val allButtonIds: List<String> = listOf(
        "sort", "position_lock", "search", "randomizer", "shuffle", "smart_shuffle",
        "play_next", "enqueue", "item_selector", "add_to_playlist", "sync", "export_dialog", "display"
    ),
    private val historyPositionLock: Boolean = true,
) : ContentFramedDialog {

    private fun tabLabel(tab: String): Int = when (tab) {
        "dev" -> R.string.library_on_device_title
        "pin" -> R.string.playlist_pinned_title
        "rw" -> R.string.rewind_title
        "yt" -> R.string.library_youtube_playlists_label
        "favs" -> R.string.library_favorites_title
        "disliked" -> R.string.library_disliked_title
        "history" -> R.string.library_history_title
        else -> R.string.common_option_all
    }

    internal fun searchOptions(): List<SettingsNestedOption> = toolbarTabs.flatMapIndexed { index, (tab) ->
        availableButtonIds(tab).map { id ->
            SettingsNestedOption("${getTabPrefix(tab)}_$id", searchLabelResources.getValue(id), index, tabLabel(tab))
        }
    }

    private val searchLabelResources = mapOf(
        "sort" to R.string.library_sort_order_title,
        "position_lock" to R.string.playlist_reorder_lock_toggle_label,
        "search" to R.string.search_title,
        "sync" to syncLabelId,
        "randomizer" to R.string.library_action_randomize,
        "import_menu" to R.string.playlist_action_import,
        "delete_playlists" to R.string.playlist_action_delete_selected,
        "shuffle" to R.string.player_action_shuffle_hint,
        "smart_shuffle" to R.string.recommendations_action_smart_shuffle,
        "item_selector" to R.string.common_action_select,
        "play_next" to R.string.player_action_play_next,
        "enqueue" to R.string.player_action_enqueue,
        "add_to_playlist" to R.string.playlist_actions_title,
        "export_dialog" to R.string.playlist_action_export,
        "display" to R.string.library_display_action,
    )

    internal val onDeviceButtonIds = allButtonIds.filterNot { it in setOf("sync", "export_dialog", "smart_shuffle", "import_menu") }

    private fun portableButtonIds(tab: String): List<String> = when {
        tab == "dev" -> onDeviceButtonIds
        tab == "history" && !historyPositionLock -> allButtonIds - "position_lock"
        else -> allButtonIds
    }

    private fun availableButtonIds(tab: String): List<String> {
        val sortKey = toolbarTabs.first { it.first == tab }.third
        return portableButtonIds(tab).withoutUnsupportedPositionLock(sortIds(sortKey))
    }

    private fun getTabPrefix(tab: String): String = if (tab == "lib") "all" else tab

    override val dialogTitle: String @Composable get() = stringResource(R.string.settings_dialog_toolbar_title_format, stringResource(sectionTitle))
    override var isActive: Boolean by mutableStateOf(false)

    private fun serializeOrder(order: List<String>): String = JSONArray(order).toString()

    internal fun portableLists(): Map<String, PortableControlList> = toolbarTabs.associate { (tab, key) ->
        val prefix = getTabPrefix(tab)
        prefix to PortableControlList(key, portableButtonIds(tab), "${prefix}_${section}_", "")
    }

    @Composable
    override fun DialogBody() {
        val ctx = LocalContext.current
        val prefs = ctx.preferences

        val tabs = toolbarTabs
        val initial = remember(prefs) {
            val lists = portableLists()
            tabs.associate { (tab, _) -> tab to lists.getValue(getTabPrefix(tab)).readHomeToolbar(prefs) }
        }

        val tabTransition = rememberSettingsDialogTabTransition(tabs.size)
        val selectedTabIndex = tabTransition.displayedIndex

        var workingOrders by remember(prefs) {
            mutableStateOf(initial.mapValues { (_, settings) -> settings.order.toMutableList() }.toMutableMap())
        }
        var workingToggles by remember(prefs) {
            mutableStateOf(initial.mapValues { (_, settings) -> settings.visibility.toMutableMap() }.toMutableMap())
        }

        val currentTabKey = tabs[selectedTabIndex].first
        val currentWorkingOrder = workingOrders[currentTabKey] ?: run {
            Timber.tag(javaClass.simpleName).w("Missing workingOrders for tab $currentTabKey")
            return
        }
        val currentWorkingToggles = workingToggles[currentTabKey] ?: run {
            Timber.tag(javaClass.simpleName).w("Missing workingToggles for tab $currentTabKey")
            return
        }
        val tabPrefix = getTabPrefix(currentTabKey)

        val currentLockedIds = homeToolbarLockedIds.map { "${tabPrefix}_$it" }.toSet()

        val lazyListState = rememberLazyListState()
        val moveItem: (String, String) -> Unit = { fromKey, toKey ->
            val o = currentWorkingOrder.toMutableList()
            val fi = o.indexOfFirst { "${tabPrefix}_$it" == fromKey }
            val ti = o.indexOfFirst { "${tabPrefix}_$it" == toKey }
            if (fi != -1 && ti != -1) {
                val item = o.removeAt(fi)
                o.add(ti, item)
                workingOrders = workingOrders.toMutableMap().apply { this[currentTabKey] = o }
            }
        }

        val availableIds = availableButtonIds(currentTabKey).toSet()
        val items = currentWorkingOrder.distinct().mapNotNull { id ->
            if (id !in availableIds) return@mapNotNull null
            val pk = "${tabPrefix}_${section}_$id"
            val uid = "${tabPrefix}_$id"
            val icon = when (id) {
                "sort" -> R.drawable.arrow_up
                "position_lock" -> R.drawable.locked
                "search" -> R.drawable.search_circle
                "sync" -> R.drawable.sync
                "randomizer" -> R.drawable.dice
                "shuffle" -> R.drawable.shuffle
                "smart_shuffle" -> R.drawable.smart_shuffle
                "item_selector" -> R.drawable.checked_filled
                "play_next" -> R.drawable.play_skip_forward
                "enqueue" -> R.drawable.enqueue
                "add_to_playlist" -> R.drawable.playlist
                "export_dialog" -> R.drawable.export_playlist
                "display" -> R.drawable.sort_grid
                "import_menu" -> R.drawable.import_playlist_source
                "delete_playlists" -> R.drawable.trash
                else -> return@mapNotNull null
            }
            ToggleItem(uid, icon, stringResource(searchLabelResources.getValue(id)), pk, true)
        }

        ToggleListDialog(
            frameTitle = dialogTitle,
            onDismiss = ::hideDialog,
            tabContentAlpha = { tabTransition.alpha },
            bodyHeader = {
                SettingsDialogTabRow(
                    labels = tabs.map { stringResource(tabLabel(it.first)) },
                    selectedTabIndex = tabTransition.selectedIndex,
                    onTabSelected = tabTransition::select,
                )
                Spacer(modifier = Modifier.fillMaxWidth().height(8.dp).testTag("toggleListDialogTabGap"))
            },
            items = items, lazyListState = lazyListState, onMove = moveItem,
            enforceMinOneChecked = false,
            lockedCheckedIds = currentLockedIds,
            checkedStatesOverride = items.map { currentWorkingToggles[it.id.removePrefix("${tabPrefix}_")] ?: true },
            onCheckedChange = { index, newValue ->
                val id = items[index].id.removePrefix("${tabPrefix}_")
                val m = workingToggles[currentTabKey]?.toMutableMap() ?: return@ToggleListDialog
                m[id] = newValue
                workingToggles = workingToggles.toMutableMap().apply { this[currentTabKey] = m }
            },
            onReset = {
                val availableIds = portableButtonIds(currentTabKey)
                val m = availableIds.associateWith { true }.toMutableMap()
                workingToggles = workingToggles.toMutableMap().apply { this[currentTabKey] = m }
                workingOrders = workingOrders.toMutableMap().apply { this[currentTabKey] = availableIds.toMutableList() }
            },
            onCancel = { hideDialog() },
            onConfirm = {
                val edit = prefs.edit()
                tabs.forEach { (tab, key) ->
                    val tp = getTabPrefix(tab)
                    val order = workingOrders[tab] ?: return@forEach
                    val toggles = workingToggles[tab] ?: return@forEach

                    toggles.forEach { (id, isChecked) ->
                        edit.putBoolean("${tp}_${section}_$id", isChecked)
                    }

                    edit.putString(key, serializeOrder(order))
                }
                edit.apply()
                Toaster.s(R.string.settings_preference_saved_message)
                hideDialog()
            }
        )
    }

    /** Restores the default visibility and ordering of this collection only. */
    fun reset(context: Context) {
        val prefs = context.preferences
        val edit = prefs.edit()
        toolbarTabs.forEach { (tab, key) ->
            val tp = getTabPrefix(tab)
            val availableIds = portableButtonIds(tab)
            availableIds.forEach { id ->
                edit.putBoolean("${tp}_${section}_$id", true)
            }
            edit.putString(key, serializeOrder(availableIds))
        }
        edit.apply()
    }
}
