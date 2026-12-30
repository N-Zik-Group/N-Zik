package app.n_zik.android.feature.settings.dialog.navigation

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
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
import app.n_zik.android.app.shortcuts.profileIdOfShortcut
import app.n_zik.android.app.shortcuts.profileShortcutDisplayName
import app.n_zik.android.app.shortcuts.registerAppShortcuts
import app.n_zik.android.app.shortcuts.resolveActiveShortcutIds
import app.n_zik.android.app.shortcuts.saveAndRegisterAppShortcuts
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.readProfileEntries
import app.n_zik.android.data.profiles.preferences.readProfileEntriesOrThrow
import app.n_zik.android.design.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.design.dialog.common.frame.DialogFrame
import app.n_zik.android.design.dialog.common.selection.ToggleItem
import app.n_zik.android.design.dialog.common.selection.ToggleListDialog
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedOption
import app.n_zik.android.feature.settings.dialog.shared.dialogTogglesById
import app.n_zik.android.feature.settings.dialog.shared.moveDialogToggle

/** Launcher shortcut choice, including profile-specific labels and locked actions. */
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

/** Fixed shortcut choices in launcher order. */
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

/** Returns the profile choices available for settings search. */
fun profileShortcutDefs(context: Context): Map<String, ShortcutDef> =
    profileShortcutDefs(context, context.readProfileEntries())

private fun profileShortcutDefs(
    context: Context,
    entries: List<Pair<String, String>>,
): Map<String, ShortcutDef> = buildMap {
    for (shortcutId in dynamicShortcutIds(entries)) {
        val profileId = profileIdOfShortcut(shortcutId) ?: continue
        this[shortcutId] = ShortcutDef(
            id = shortcutId,
            iconRes = R.drawable.shortcut_profiles,
            labelRes = R.string.profile_title,
            defaultEnabled = false,
            dynamicLabel = profileShortcutDisplayName(context, profileId),
        )
    }
}

private data class ShortcutDialogSnapshot(
    val prefs: SharedPreferences,
    val defs: Map<String, ShortcutDef>,
    val initial: Pair<MutableList<String>, MutableList<Boolean>>,
)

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

    // DialogPresence can retain the composition across a rapid close and reopen.
    private var opening by mutableIntStateOf(0)

    override fun showDialog() {
        if (!isActive) opening++
        isActive = true
    }

    /** Every shortcut id once, stored order first, missing ids appended. */
    fun parseOrder(serialized: String): List<String> = parseShortcutConfig(serialized, null).order

    /** Enabled ids: Rescue is always in, defaults apply when nothing usable is stored. */
    fun parseEnabled(serialized: String): Set<String> = parseShortcutConfig(null, serialized).enabled

    /** Loads the editable order and the launcher's capped selection for these choices. */
    fun loadPrefs(
        prefs: SharedPreferences,
        validIds: Collection<String> = ALL_SHORTCUT_IDS,
    ): Pair<MutableList<String>, MutableList<Boolean>> {
        val orderStr = runCatching { prefs.getString(appShortcutsOrderKey, null) }.getOrNull()
        val enabledStr = runCatching { prefs.getString(appShortcutsEnabledKey, null) }.getOrNull()
        val order = parseShortcutConfig(orderStr, enabledStr, validIds).order
        val active = resolveActiveShortcutIds(orderStr, enabledStr, validIds).toSet()
        return order.toMutableList() to order.mapTo(ArrayList<Boolean>(order.size)) { it in active }
    }

    private fun savePrefs(prefs: SharedPreferences, order: List<String>, toggles: Map<String, Boolean>) {
        val editor = prefs.edit()
        editor.putString(appShortcutsOrderKey, order.joinToString(","))
        val enabledIds = order.filter { toggles[it] == true }
        editor.putString(appShortcutsEnabledKey, enabledIds.joinToString(","))
        editor.apply()
    }

    @Composable
    private fun rememberShortcutSnapshot(context: Context, request: Int): ShortcutDialogSnapshot? {
        var snapshot by remember(context, request) { mutableStateOf<ShortcutDialogSnapshot?>(null) }
        LaunchedEffect(context, request) {
            try {
                snapshot = withContext(NzikDispatchers.DATA) {
                    val prefs = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
                    val defs = buildShortcutDefs() + profileShortcutDefs(context, context.readProfileEntriesOrThrow())
                    ShortcutDialogSnapshot(prefs, defs, loadPrefs(prefs, defs.keys))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("AppShortcuts").w("Cannot load shortcut choices (%s)", error.javaClass.simpleName)
                if (isActive && opening == request) {
                    Toaster.w(R.string.common_load_failed)
                    hideDialog()
                }
            }
        }
        return snapshot
    }

    private suspend fun applySelection(
        context: Context,
        request: Int,
        prefs: SharedPreferences,
        order: List<String>,
        toggles: Map<String, Boolean>,
    ) {
        val registered = try {
            withContext(NzikDispatchers.DATA) {
                saveAndRegisterAppShortcuts(context) { validIds ->
                    savePrefs(prefs, order.filter { it in validIds }, toggles)
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("AppShortcuts").w("Cannot confirm shortcut choices (%s)", error.javaClass.simpleName)
            if (isActive && opening == request) Toaster.w(R.string.common_load_failed)
            return
        }
        if (!isActive || opening != request) return
        if (registered) {
            Toaster.s(R.string.settings_preference_saved_message)
            hideDialog()
        } else {
            Toaster.w(R.string.settings_launcher_shortcuts_apply_failed)
        }
    }

    private fun updateToggle(
        toggles: List<Boolean>,
        index: Int,
        enabled: Boolean,
        definition: ShortcutDef,
    ): List<Boolean> {
        if (definition.locked && !enabled) {
            Toaster.s(R.string.settings_launcher_shortcuts_recovery_required_message)
            return toggles
        }
        if (enabled && toggles.count { it } >= MAX_ACTIVE_SHORTCUTS) {
            Toaster.s(R.string.settings_launcher_shortcuts_limit_message, formatArgs = arrayOf(MAX_ACTIVE_SHORTCUTS))
            return toggles
        }
        return toggles.toMutableList().apply { this[index] = enabled }
    }

    @Composable
    override fun DialogBody() {
        val context = LocalContext.current
        val request = opening
        val snapshot = rememberShortcutSnapshot(context, request)
        if (snapshot == null) {
            DialogFrame(onDismiss = ::hideDialog, title = dialogTitle) {
                BasicText(stringResource(R.string.common_loading_message), style = typography().s.copy(color = colorPalette().text))
            }
            return
        }
        val (prefs, defs, initial) = snapshot
        val scope = rememberCoroutineScope()
        var applying by remember(snapshot) { mutableStateOf(false) }
        val editable = { !applying && isActive && opening == request }
        val dismiss = { if (editable()) hideDialog() }
        var workingOrder by remember(snapshot) { mutableStateOf<List<String>>(initial.first) }
        var workingToggles by remember(snapshot) { mutableStateOf<List<Boolean>>(initial.second) }

        val lazyListState = rememberLazyListState()

        val moveItem: (String, String) -> Unit = move@{ fromKey, toKey ->
            if (!editable()) return@move
            moveDialogToggle(workingOrder, workingToggles, fromKey, toKey) { order, toggles ->
                workingOrder = order
                workingToggles = toggles
            }
        }

        val shortcutItems = workingOrder.mapNotNull { shortcutId ->
            defs[shortcutId]?.let { def ->
                ToggleItem(
                    id = def.id,
                    iconRes = def.iconRes,
                    label = def.dynamicLabel ?: stringResource(def.labelRes),
                    preferenceKey = "shortcut_${def.id}_enabled",
                    defaultValue = def.defaultEnabled
                )
            }
        }

        ToggleListDialog(
            frameTitle = dialogTitle,
            onDismiss = dismiss,
            items = shortcutItems,
            lazyListState = lazyListState,
            onMove = moveItem,
            pinnedItemCount = 0,
            enforceMinOneChecked = true,
            maxChecked = MAX_ACTIVE_SHORTCUTS,
            lockedCheckedIds = setOf(SHORTCUT_RESCUE_ID),
            checkedStatesOverride = workingToggles,
            onCheckedChange = { index, newValue ->
                if (!editable()) return@ToggleListDialog
                val shortcutId = workingOrder.getOrNull(index) ?: return@ToggleListDialog
                val def = defs[shortcutId] ?: return@ToggleListDialog
                workingToggles = updateToggle(workingToggles, index, newValue, def)
            },
            onReset = {
                if (!editable()) return@ToggleListDialog
                // Reset keeps profile shortcuts available but disabled after the fixed defaults.
                workingOrder = defs.keys.filterTo(defaultShortcutsOrder.toMutableList()) { it !in defaultShortcutsOrder }
                workingToggles = workingOrder.mapTo(ArrayList<Boolean>(workingOrder.size)) { id ->
                    id in DEFAULT_ACTIVE_SHORTCUT_IDS
                }
            },
            onCancel = dismiss,
            onConfirm = {
                if (!editable()) return@ToggleListDialog
                val order = workingOrder
                val toggles = dialogTogglesById(order, workingToggles)
                applying = true
                scope.launch {
                    try {
                        applySelection(context, request, prefs, order, toggles)
                    } finally {
                        applying = false
                    }
                }
            }
        )
    }

    /** Restores the fixed defaults from general settings. */
    fun reset(context: Context) {
        val prefs = context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
        val defaultToggles = buildShortcutDefs().mapValues { it.value.defaultEnabled }
        savePrefs(prefs, defaultShortcutsOrder, defaultToggles)
        registerAppShortcuts(context)
    }
}
