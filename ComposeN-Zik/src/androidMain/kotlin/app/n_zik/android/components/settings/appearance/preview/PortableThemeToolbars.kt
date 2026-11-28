package app.n_zik.android.components.settings.appearance.preview

import app.n_zik.android.components.dialog.settings.HistorySortSettingsDialog
import app.n_zik.android.components.dialog.settings.HomeAlbumsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.HomeAlbumsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.HomeArtistsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.HomeLibrarySortSettingsDialog
import app.n_zik.android.components.dialog.settings.HomeLibraryToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.HomeSongsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.HomeSongsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.LocalPlaylistSortSettingsDialog
import app.n_zik.android.components.dialog.settings.LocalPlaylistToolbarSettingsDialog
import app.n_zik.android.components.navigation.dock.DockToolbarPreferences
import app.n_zik.android.components.settings.ui.ToolbarAction
import app.n_zik.android.components.settings.ui.ToolbarSurface

internal data class PortableControlList(
    val orderKey: String,
    val ids: List<String>,
    val visibilityPrefix: String,
    val visibilitySuffix: String,
)

private fun libraryToolbarLists() = mapOf(
    "songs" to HomeSongsToolbarSettingsDialog.portableLists(),
    "artists" to HomeArtistsToolbarSettingsDialog.portableLists(),
    "albums" to HomeAlbumsToolbarSettingsDialog.portableLists(),
    "library" to HomeLibraryToolbarSettingsDialog.portableLists(),
)

private fun librarySortMenuLists() = mapOf(
    "songs" to HomeSongsSortSettingsDialog.portableLists(),
    "artists" to HomeArtistsSortSettingsDialog.portableLists(),
    "albums" to HomeAlbumsSortSettingsDialog.portableLists(),
    "library" to HomeLibrarySortSettingsDialog.portableLists(),
)

private fun PortableControlList.preferenceKeys(): List<String> =
    listOf(orderKey) + ids.map { visibilityPrefix + it + visibilitySuffix }

internal fun stockLibraryToolbarKeys(): List<String> =
    (libraryToolbarLists().values.flatMap { it.values } + LocalPlaylistToolbarSettingsDialog.portableList())
        .flatMap(PortableControlList::preferenceKeys) + DockToolbarPreferences.orderKey

internal fun stockSortMenuKeys(): List<String> =
    (librarySortMenuLists().values.flatMap { it.values } + LocalPlaylistSortSettingsDialog.portableList() +
        HistorySortSettingsDialog.portableList()).flatMap(PortableControlList::preferenceKeys)

internal fun hasV3SmartShuffleToolbarSettings(preferences: Map<String, *>): Boolean {
    fun hasOrderEntry(key: String, id: String): Boolean =
        (preferences[key] as? String)?.let(DockToolbarPreferences::parseOrder)?.contains(id) == true

    val lists = libraryToolbarLists().filterKeys { it != "songs" }.values.flatMap { it.values } +
        LocalPlaylistToolbarSettingsDialog.portableList()
    if (lists.any { list ->
        val id = "smart_shuffle"
        id in list.ids &&
            (preferences[list.visibilityPrefix + id + list.visibilitySuffix] is Boolean || hasOrderEntry(list.orderKey, id))
    }) return true
    val action = ToolbarAction.SMART_SHUFFLE
    return ToolbarSurface.entries.any { surface ->
        action in surface.actions &&
            (preferences[surface.visibilityKey(action)] is Boolean || hasOrderEntry(surface.orderKey, action.id))
    }
}

internal fun ThemeFields.toolbars(schemaVersion: Int) {
    optional("toolbars") {
        group("toolbars") {
            libraryToolbarLists().forEach { (field, lists) ->
                val compatibleLists = if (field == "songs" || schemaVersion >= ThemeAppearanceV3) lists
                    else lists.mapValues { (_, list) -> list.copy(ids = list.ids - "smart_shuffle") }
                controlLists(field, compatibleLists, legacyHomeToolbar = field != "songs")
            }
            val localPlaylist = LocalPlaylistToolbarSettingsDialog.portableList()
            controlList("localPlaylist", if (schemaVersion >= ThemeAppearanceV3) localPlaylist
                else localPlaylist.copy(ids = localPlaylist.ids.filterNot { it == "smart_shuffle" }))
            optional("dockOrder") {
                order("dockOrder", DockToolbarPreferences.orderKey)
            }
            if (schemaVersion >= ThemeAppearanceV2) customToolbars(schemaVersion)
        }
    }
    optional("sortMenus") {
        group("sortMenus") {
            librarySortMenuLists().forEach { (field, lists) ->
                controlLists(field, lists.mapValues { it.value.withoutDeviceSort() })
            }
            controlList("localPlaylist", LocalPlaylistSortSettingsDialog.portableList().withoutDeviceSort())
            controlList("history", HistorySortSettingsDialog.portableList().withoutDeviceSort())
        }
    }
}

private fun PortableControlList.withoutDeviceSort() = copy(ids = ids.filterNot { it == "OnDevice" })

private fun ThemeFields.customToolbars(schemaVersion: Int) {
    fun acceptsAction(action: ToolbarAction): Boolean =
        schemaVersion >= ThemeAppearanceV3 || action != ToolbarAction.SMART_SHUFFLE

    fun acceptsVisibility(surface: ToolbarSurface, action: ToolbarAction): Boolean =
        acceptsAction(action) && (this is ImportThemeFields || surface != ToolbarSurface.PLAYER_TOP || action !in surface.locked) &&
            acceptsPortableKey(surface.visibilityKey(action))

    val surfaces = ToolbarSurface.entries.filter { surface ->
        (schemaVersion < ThemeAppearanceV3 || surface != ToolbarSurface.PLAYER_TOP) &&
            (this is ImportThemeFields || surface != ToolbarSurface.HISTORY) &&
            (acceptsPortableKey(surface.orderKey) || surface.actions.any { acceptsVisibility(surface, it) })
    }
    if (surfaces.isEmpty()) return
    optional("custom") {
        group("custom") {
            (this as? ImportThemeFields)?.requireNonEmptyGroup()
            surfaces.forEach { surface ->
                optional(surface.id) {
                    group(surface.id) {
                        (this as? ImportThemeFields)?.requireNonEmptyGroup()
                        if (acceptsPortableKey(surface.orderKey)) optional("order") {
                            order("order", surface.orderKey, surface.actions.filter(::acceptsAction).mapTo(mutableSetOf(), ToolbarAction::id))
                        }
                        val actions = surface.actions.filter { acceptsVisibility(surface, it) }
                        if (actions.isNotEmpty()) optional("visibility") {
                            group("visibility") {
                                (this as? ImportThemeFields)?.requireNonEmptyGroup()
                                actions.forEach { action ->
                                    optional(action.id) {
                                        flag(action.id, surface.visibilityKey(action), surface.defaultVisible(action))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun Iterable<String>.hasCustomToolbarSettings(): Boolean =
    any { it.startsWith("customToolbar.") }

private fun ThemeFields.controlLists(
    field: String,
    lists: Map<String, PortableControlList>,
    legacyHomeToolbar: Boolean = false,
) {
    optional(field) {
        group(field) {
            lists.forEach { (name, list) -> controlList(name, list, legacyHomeToolbar) }
        }
    }
}

private fun ThemeFields.controlList(field: String, list: PortableControlList, legacyHomeToolbar: Boolean = false) {
    val visibilityDefaults = if (legacyHomeToolbar) legacyHomeToolbarVisibility(list) else emptyMap()
    optional(field) {
        group(field) {
            optional("order") {
                order("order", list.orderKey, list.ids.toSet())
            }
            optional("visibility") {
                group("visibility") {
                    list.ids.forEach { id ->
                        optional(id) {
                            flag(id, list.visibilityPrefix + id + list.visibilitySuffix, visibilityDefaults[id] ?: true)
                        }
                    }
                }
            }
        }
    }
}
