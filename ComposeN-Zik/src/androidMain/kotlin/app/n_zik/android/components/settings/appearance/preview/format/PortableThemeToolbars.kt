package app.n_zik.android.components.settings.appearance.preview.format

import app.n_zik.android.components.dialog.settings.collection.HistorySortSettingsDialog
import app.n_zik.android.components.dialog.settings.collection.LocalPlaylistSortSettingsDialog
import app.n_zik.android.components.dialog.settings.collection.LocalPlaylistToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeAlbumsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeAlbumsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeArtistsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeLibrarySortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeLibraryToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSongsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSongsToolbarSettingsDialog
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
    sortMenuLists().flatMap(PortableControlList::preferenceKeys)

internal fun stockDeviceSortVisibilityKeys(): List<String> =
    sortMenuLists().filter { "OnDevice" in it.ids }.map { it.visibilityPrefix + "OnDevice" + it.visibilitySuffix }

private fun sortMenuLists(): List<PortableControlList> =
    librarySortMenuLists().values.flatMap { it.values } + LocalPlaylistSortSettingsDialog.portableList() +
        HistorySortSettingsDialog.portableList()

private val historySortKeys = setOf("history", "art_hist", "alb_hist", "lib_history")

internal fun hasV3ToolbarSettings(preferences: Map<String, *>): Boolean {
    fun hasOrderEntry(key: String, id: String): Boolean =
        (preferences[key] as? String)?.let(DockToolbarPreferences::parseOrder)?.contains(id) == true

    val historyLists = libraryToolbarLists().values.mapNotNull { it["history"] } +
        librarySortMenuLists().values.flatMap { it.filterKeys(historySortKeys::contains).values }
    if (historyLists.any { list ->
        list.orderKey in preferences || list.ids.any { id -> list.visibilityPrefix + id + list.visibilitySuffix in preferences }
    }) return true

    val lists = libraryToolbarLists().filterKeys { it != "songs" }.values.flatMap { it.values } +
        LocalPlaylistToolbarSettingsDialog.portableList()
    if (lists.any { list ->
        val id = "smart_shuffle"
        id in list.ids &&
            (preferences[list.visibilityPrefix + id + list.visibilitySuffix] is Boolean || hasOrderEntry(list.orderKey, id))
    }) return true
    return ToolbarSurface.entries.any { surface ->
        surface.actions.any { action ->
            surface.requiresV3(action) &&
                (preferences[surface.visibilityKey(action)] is Boolean || hasOrderEntry(surface.orderKey, action.id))
        }
    }
}

internal fun ThemeFields.toolbars(schemaVersion: Int) {
    optional("toolbars") {
        group("toolbars") {
            libraryToolbarLists().forEach { (field, lists) ->
                val compatibleLists = when {
                    schemaVersion >= ThemeAppearanceV3 -> lists
                    field == "songs" -> lists - "history"
                    else -> (lists - "history").mapValues { (_, list) -> list.copy(ids = list.ids - "smart_shuffle") }
                }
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
                val compatible = if (schemaVersion < ThemeAppearanceV3) lists - historySortKeys else lists
                controlLists(field, compatible.mapValues { it.value.withoutDeviceSort() })
            }
            controlList("localPlaylist", LocalPlaylistSortSettingsDialog.portableList().withoutDeviceSort())
            controlList("history", HistorySortSettingsDialog.portableList().withoutDeviceSort())
        }
    }
}

private fun PortableControlList.withoutDeviceSort() = copy(ids = ids.filterNot { it == "OnDevice" })

private fun ToolbarSurface.requiresV3(action: ToolbarAction): Boolean =
    action == ToolbarAction.SMART_SHUFFLE || action == ToolbarAction.CLOSE_QUEUE || when (this) {
        ToolbarSurface.ARTIST_OVERVIEW, ToolbarSurface.ARTIST_LIBRARY ->
            action == ToolbarAction.LOCATE || action == ToolbarAction.FAVORITES
        ToolbarSurface.ONLINE_PLAYLIST -> action in listOf(
            ToolbarAction.CHANGE_TITLE, ToolbarAction.CHANGE_ARTISTS, ToolbarAction.CHANGE_PLAYLIST_BROWSE_ID,
        )
        else -> false
    }

private fun ThemeFields.customToolbars(schemaVersion: Int) {
    fun acceptsAction(surface: ToolbarSurface, action: ToolbarAction): Boolean =
        schemaVersion >= ThemeAppearanceV3 || !surface.requiresV3(action) ||
            (this is ImportThemeFields && action != ToolbarAction.SMART_SHUFFLE && action != ToolbarAction.CLOSE_QUEUE)

    fun acceptsVisibility(surface: ToolbarSurface, action: ToolbarAction): Boolean =
        acceptsAction(surface, action) &&
            (this is ImportThemeFields || surface != ToolbarSurface.PLAYER_TOP || action !in surface.locked) &&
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
                            val ids = surface.actions.filter { it != surface.fixedLast && acceptsAction(surface, it) }
                                .mapTo(mutableSetOf(), ToolbarAction::id)
                            order("order", surface.orderKey, ids)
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
