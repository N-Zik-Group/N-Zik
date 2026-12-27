package app.n_zik.android.feature.settings.dialog.home

import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.app.navigation.dock.DockToolbarPreferences
import app.n_zik.android.feature.settings.components.appearance.preview.format.PortableControlList
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.settings.dialog.shared.savedDialogIds

internal val homeToolbarLockedIds = setOf("sort", "sync", "position_lock")

internal fun List<String>.withoutUnsupportedPositionLock(sortIds: List<String>): List<String> =
    if ("Custom" in sortIds) this else this - "position_lock"

internal data class HomeToolbarConfiguration(
    val order: List<String>,
    val visibility: Map<String, Boolean>,
) {
    val visibleIds get() = order.filter { visibility.getValue(it) }
}

/** Prefer the explicit Display position. Otherwise inherit the former Size position. */
internal fun List<String>.mergeDisplayAction(): List<String> = when {
    "item_size" !in this -> this
    "display" in this -> this - "item_size"
    else -> map { if (it == "item_size") "display" else it }
}

internal fun songToolbarOrder(serialized: String, available: List<String>): List<String> {
    val ids = savedDialogIds(serialized, available + "item_size")?.mergeDisplayAction() ?: return available
    return ids + available.filterNot { it in ids }
}

internal fun PortableControlList.readHomeToolbar(prefs: SharedPreferences): HomeToolbarConfiguration =
    readHomeToolbar(prefs.all)

internal fun PortableControlList.readHomeToolbar(keys: Map<String, *>): HomeToolbarConfiguration {
    val previous = DockToolbarPreferences.parseOrder(keys[orderKey] as? String ?: "")
    val saved = (if ("display" in ids) previous.mergeDisplayAction() else previous).filter { it in ids }
    val order = saved + ids.filterNot { it in saved }
    val visibility = ids.associateWith { id ->
        val explicit = keys[visibilityPrefix + id + visibilitySuffix] as? Boolean
            ?: if (id == "display") keys[visibilityPrefix + "item_size" + visibilitySuffix] as? Boolean else null
        // Older editors omitted disabled buttons from the saved list.
        id in homeToolbarLockedIds || (explicit ?: (saved.isEmpty() || id in saved || id == "smart_shuffle" || id == "display"))
    }
    return HomeToolbarConfiguration(order, visibility)
}

@Composable
internal fun PortableControlList.visibleHomeToolbarIds(): List<String> {
    val prefs = LocalContext.current.preferences
    val visibleIds = remember(this, prefs) { mutableStateOf(readHomeToolbar(prefs).visibleIds) }
    DisposableEffect(this, prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { source, key ->
            if (key == null || key == orderKey || key.startsWith(visibilityPrefix)) {
                visibleIds.value = readHomeToolbar(source).visibleIds
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        visibleIds.value = readHomeToolbar(prefs).visibleIds
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return visibleIds.value
}
