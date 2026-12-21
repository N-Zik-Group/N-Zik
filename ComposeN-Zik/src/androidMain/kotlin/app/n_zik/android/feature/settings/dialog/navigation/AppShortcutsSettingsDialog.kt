package app.n_zik.android.feature.settings.dialog.navigation

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.design.dialog.common.selection.ToggleItem
import app.n_zik.android.design.dialog.common.selection.ToggleListDialog
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedOption
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.app.shortcuts.ALL_SHORTCUT_IDS
import app.n_zik.android.app.shortcuts.DEFAULT_ACTIVE_SHORTCUT_IDS
import app.n_zik.android.app.shortcuts.MAX_ACTIVE_SHORTCUTS
import app.n_zik.android.app.shortcuts.SHORTCUT_ALBUMS_ID
import app.n_zik.android.app.shortcuts.SHORTCUT_ARTISTS_ID
import app.n_zik.android.app.shortcuts.SHORTCUT_LIBRARY_ID
import app.n_zik.android.app.shortcuts.SHORTCUT_PROFILES_ID
import app.n_zik.android.app.shortcuts.SHORTCUT_RESCUE_ID
import app.n_zik.android.app.shortcuts.SHORTCUT_SEARCH_ID
import app.n_zik.android.app.shortcuts.appShortcutsEnabledKey
import app.n_zik.android.app.shortcuts.appShortcutsOrderKey
import app.n_zik.android.app.shortcuts.dynamicShortcutIds
import app.n_zik.android.app.shortcuts.parseShortcutConfig
import app.n_zik.android.app.shortcuts.profileShortcutDisplayName
import app.n_zik.android.app.shortcuts.profileShortcutId
import app.n_zik.android.app.shortcuts.registerAppShortcuts
import app.n_zik.android.app.shortcuts.resolveActiveShortcutIds
import app.n_zik.android.app.shortcuts.supportsLauncherShortcuts
import app.n_zik.android.data.profiles.preferences.DEFAULT_PROFILE_ID
import app.n_zik.android.data.profiles.preferences.currentProfileEntries

/**
 * Definition for a shortcut item in the configuration dialog.
 */
data class ShortcutDef(
    val id: String,
    val iconRes: Int,
    val labelRes: Int,
    val defaultEnabled: Boolean,
    /** Whether this shortcut can be disabled. Rescue is locked (always enabled). */
    val locked: Boolean = false,
    /** Uses the profile name for dynamic shortcuts and [labelRes] otherwise. */
    val dynamicLabel: String? = null
)

/** Default order for all available shortcuts (including disabled ones). */
val defaultShortcutsOrder = listOf(
    SHORTCUT_SEARCH_ID,
    SHORTCUT_ALBUMS_ID,
    SHORTCUT_ARTISTS_ID,
    SHORTCUT_LIBRARY_ID,
    SHORTCUT_PROFILES_ID,
    SHORTCUT_RESCUE_ID
)

fun buildShortcutDefs(): Map<String, ShortcutDef> = mapOf(
    SHORTCUT_SEARCH_ID to ShortcutDef(
        SHORTCUT_SEARCH_ID, R.drawable.shortcut_search, R.string.search_title,
        defaultEnabled = false
    ),
    SHORTCUT_ALBUMS_ID to ShortcutDef(
        SHORTCUT_ALBUMS_ID, R.drawable.shortcut_albums, R.string.library_albums_title,
        defaultEnabled = true
    ),
    SHORTCUT_ARTISTS_ID to ShortcutDef(
        SHORTCUT_ARTISTS_ID, R.drawable.shortcut_artists, R.string.library_artists_title,
        defaultEnabled = true
    ),
    SHORTCUT_LIBRARY_ID to ShortcutDef(
        SHORTCUT_LIBRARY_ID, R.drawable.shortcut_library, R.string.library_playlists_title,
        defaultEnabled = true
    ),
    SHORTCUT_PROFILES_ID to ShortcutDef(
        SHORTCUT_PROFILES_ID, R.drawable.shortcut_profiles, R.string.profile_title,
        defaultEnabled = false
    ),
    SHORTCUT_RESCUE_ID to ShortcutDef(
        SHORTCUT_RESCUE_ID, R.drawable.shortcut_rescue, R.string.recovery_center,
        defaultEnabled = true,
        locked = true
    )
)

/** Includes user profiles and the base profile in the shortcut choices. */
fun profileShortcutDefs(context: Context): Map<String, ShortcutDef> {
    val userProfileIds = context.currentProfileEntries().map { (id, _) -> id }
        .filter { id -> id != DEFAULT_PROFILE_ID }
    // The base profile's direct shortcut is offered only alongside at least one user profile
    // (with only the base, the launcher icon already starts it) - its label is its default name.
    val ids = userProfileIds + if (userProfileIds.isEmpty()) emptyList() else listOf(DEFAULT_PROFILE_ID)
    return ids.associate { id ->
        val shortcutId = profileShortcutId(id)
        shortcutId to ShortcutDef(
            id = shortcutId,
            iconRes = R.drawable.shortcut_profiles,
            labelRes = R.string.profile_title,
            defaultEnabled = false,
            dynamicLabel = profileShortcutDisplayName(context, id),
        )
    }
}

/** Configures launcher shortcut order and visibility. */
object AppShortcutsSettingsDialog : ContentFramedDialog {

    /** Exact searchable options from the same definitions used by this dialog. */
    internal fun searchOptions(): List<SettingsNestedOption> = buildShortcutDefs().values.map { SettingsNestedOption(it.id, it.labelRes) }

    internal fun profileSearchOptions(context: Context): List<SettingsNestedOption> =
        profileShortcutDefs(context).values.map { def ->
            SettingsNestedOption(def.id, def.labelRes, displayLabel = def.dynamicLabel)
        }

    override val dialogTitle: String
        @Composable
        get() = stringResource(R.string.settings_launcher_shortcuts_title)

    override var isActive: Boolean by mutableStateOf(false)

    /** Every shortcut id once, stored order first, missing ids appended. */
    fun parseOrder(serialized: String): List<String> = parseShortcutConfig(serialized, null).order

    /** Enabled ids: Rescue is always in, defaults apply when nothing usable is stored. */
    fun parseEnabled(serialized: String): Set<String> = parseShortcutConfig(null, serialized).enabled

    fun loadPrefs(
        prefs: SharedPreferences,
        validIds: Collection<String> = ALL_SHORTCUT_IDS,
    ): Pair<MutableList<String>, MutableList<Boolean>> {
        val orderStr = runCatching { prefs.getString(appShortcutsOrderKey, null) }.getOrNull()
        val enabledStr = runCatching { prefs.getString(appShortcutsEnabledKey, null) }.getOrNull()
        val order = parseShortcutConfig(orderStr, enabledStr, validIds).order
        // Same resolution as the launcher registration, cap included: the dialog never shows more
        // active shortcuts than actually get registered.
        val active = resolveActiveShortcutIds(orderStr, enabledStr, validIds).toSet()
        return order.toMutableList() to order.map { it in active }.toMutableList()
    }

    private fun savePrefs(prefs: SharedPreferences, order: List<String>, toggles: Map<String, Boolean>) {
        val editor = prefs.edit()
        editor.putString(appShortcutsOrderKey, order.joinToString(","))
        val enabledIds = order.filter { toggles[it] == true }
        editor.putString(appShortcutsEnabledKey, enabledIds.joinToString(","))
        editor.apply()
    }

    @Composable
    override fun DialogBody() {
        val context = LocalContext.current
        val prefs = remember { context.getSharedPreferences("preferences", Context.MODE_PRIVATE) }
        // Fixed shortcuts + one per profile (the base is offered only alongside at least one
        // user profile). The profile labels are the display names read at dialog open.
        val defs = remember { buildShortcutDefs() + profileShortcutDefs(context) }

        val initial = remember { loadPrefs(prefs, dynamicShortcutIds(context)) }

        var workingOrder by remember { mutableStateOf(initial.first) }
        var workingToggles by remember { mutableStateOf(initial.second) }

        val lazyListState = rememberLazyListState()

        val moveItem: (String, String) -> Unit = { fromKey, toKey ->
            val order = workingOrder.toMutableList()
            val toggles = workingToggles.toMutableList()
            val fromIndex = order.indexOf(fromKey)
            val toIndex = order.indexOf(toKey)
            if (fromIndex != -1 && toIndex != -1) {
                val item = order.removeAt(fromIndex)
                order.add(toIndex, item)
                val checkedItem = toggles.removeAt(fromIndex)
                toggles.add(toIndex, checkedItem)
                workingOrder = order
                workingToggles = toggles
            }
        }

        val shortcutItems = workingOrder.mapNotNull { shortcutId ->
            defs[shortcutId]?.let { def ->
                ToggleItem(
                    id = def.id,
                    iconRes = def.iconRes,
                    // The per-profile shortcuts carry the profile display name, not a resource.
                    label = def.dynamicLabel ?: stringResource(def.labelRes),
                    preferenceKey = "shortcut_${def.id}_enabled",
                    defaultValue = def.defaultEnabled
                )
            }
        }

        ToggleListDialog(
            frameTitle = dialogTitle,
            onDismiss = ::hideDialog,
            items = shortcutItems,
            lazyListState = lazyListState,
            onMove = moveItem,
            pinnedItemCount = 0,
            enforceMinOneChecked = true,
            maxChecked = MAX_ACTIVE_SHORTCUTS,
            lockedCheckedIds = setOf(SHORTCUT_RESCUE_ID),
            checkedStatesOverride = workingToggles.toList(),
            onCheckedChange = { index, newValue ->
                val shortcutId = workingOrder.getOrNull(index) ?: return@ToggleListDialog
                val def = defs[shortcutId]

                // Rescue cannot be disabled
                if (def?.locked == true && !newValue) {
                    Toaster.s(R.string.settings_launcher_shortcuts_recovery_required_message)
                    return@ToggleListDialog
                }

                // Check max active count before enabling
                if (newValue) {
                    val currentActive = workingToggles.count { it }
                    if (currentActive >= MAX_ACTIVE_SHORTCUTS) {
                        Toaster.s(R.string.settings_launcher_shortcuts_limit_message, formatArgs = arrayOf(MAX_ACTIVE_SHORTCUTS))
                        return@ToggleListDialog
                    }
                }

                val newToggles = workingToggles.toMutableList()
                newToggles[index] = newValue
                workingToggles = newToggles
            },
            onReset = {
                // Reset keeps profile shortcuts available but disabled after the fixed defaults.
                workingOrder =
                    (defaultShortcutsOrder + defs.keys.filter { it !in defaultShortcutsOrder }).toMutableList()
                workingToggles = workingOrder.map { id ->
                    id in DEFAULT_ACTIVE_SHORTCUT_IDS
                }.toMutableList()
            },
            onCancel = {
                hideDialog()
            },
            onConfirm = {
                val toggleMap = mutableMapOf<String, Boolean>()
                workingOrder.forEachIndexed { index, id ->
                    toggleMap[id] = workingToggles[index]
                }
                savePrefs(prefs, workingOrder, toggleMap)
                // Re-register shortcuts with the updated preferences
                if (registerAppShortcuts(context)) {
                    Toaster.s(R.string.settings_preference_saved_message)
                    hideDialog()
                } else {
                    Toaster.w(R.string.settings_launcher_shortcuts_apply_failed)
                }
            }
        )
    }

    fun reset(context: Context) {
        if (!supportsLauncherShortcuts) return
        val prefs = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        val defaultToggles = buildShortcutDefs().mapValues { it.value.defaultEnabled }
        savePrefs(prefs, defaultShortcutsOrder, defaultToggles)
        // Re-register shortcuts with defaults
        registerAppShortcuts(context)
    }
}
