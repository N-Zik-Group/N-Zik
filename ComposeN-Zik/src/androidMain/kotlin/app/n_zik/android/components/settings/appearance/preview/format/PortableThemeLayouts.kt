package app.n_zik.android.components.settings.appearance.preview.format

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import app.n_zik.android.components.dialog.settings.home.albumsDefaultOrder
import app.n_zik.android.components.dialog.settings.home.albumsThemeToggleKeys
import app.n_zik.android.components.dialog.settings.home.artistsDefaultOrder
import app.n_zik.android.components.dialog.settings.home.artistsThemeToggleKeys
import app.n_zik.android.components.dialog.settings.home.buildSectionDefs
import app.n_zik.android.components.dialog.settings.home.playlistsDefaultOrder
import app.n_zik.android.components.dialog.settings.home.playlistsThemeToggleKeys
import app.n_zik.android.components.dialog.settings.home.songsDefaultOrder
import app.n_zik.android.components.dialog.settings.home.songsThemeToggleKeys
import app.n_zik.android.enums.preferences.DislikeMode
import app.n_zik.android.core.settings.DataStoreUtils
import app.n_zik.android.core.settings.excludeDislikedAlbumsKey
import app.n_zik.android.core.settings.excludeDislikedArtistsKey
import app.n_zik.android.core.settings.excludeDislikedSongsKey
import app.n_zik.android.core.settings.homeAlbumsOrderKey
import app.n_zik.android.core.settings.homeArtistsOrderKey
import app.n_zik.android.core.settings.homePlaylistsOrderKey
import app.n_zik.android.core.settings.homeSongsOrderKey
import app.n_zik.android.core.settings.quickPicksSectionOrderKey

internal fun ThemeFields.homeLayouts(schemaVersion: Int) {
    optional("homeSections") {
        group("homeSections") {
            val historySupported = schemaVersion >= ThemeAppearanceV3
            layout(
                "songs", homeSongsOrderKey,
                if (historySupported) songsDefaultOrder else songsDefaultOrder - "history",
                if (historySupported) songsThemeToggleKeys else songsThemeToggleKeys - "history",
                excludeDislikedSongsKey,
            )
            layout(
                "albums", homeAlbumsOrderKey,
                if (historySupported) albumsDefaultOrder else albumsDefaultOrder - "history",
                if (historySupported) albumsThemeToggleKeys else albumsThemeToggleKeys - "history", excludeDislikedAlbumsKey,
            )
            layout(
                "artists", homeArtistsOrderKey,
                if (historySupported) artistsDefaultOrder else artistsDefaultOrder - "history",
                if (historySupported) artistsThemeToggleKeys else artistsThemeToggleKeys - "history", excludeDislikedArtistsKey,
            )
            layout(
                "playlists", homePlaylistsOrderKey,
                if (historySupported) playlistsDefaultOrder else playlistsDefaultOrder - "history",
                if (historySupported) playlistsThemeToggleKeys else playlistsThemeToggleKeys - "history",
            )
            val quickPicks = if (schemaVersion >= ThemeAppearanceV3) buildSectionDefs()
                else buildSectionDefs() - setOf("quick_access", "history")
            layout("quickPicks", quickPicksSectionOrderKey, quickPicks.keys, quickPicks.mapValues { it.value.preferenceKey })
        }
    }
}

private fun ThemeFields.layout(
    field: String,
    orderKey: String,
    ids: Collection<String>,
    toggleKeys: Map<String, String>,
    dislikedKey: String? = null,
) {
    optional(field) {
        group(field) {
            optional("order") { order("order", orderKey, ids.toSet()) }
            if (dislikedKey != null) {
                optional("disliked") { option<DislikeMode>("disliked", dislikedKey, DislikeMode.Enabled) }
            }
            toggleKeys.forEach { (id, key) ->
                val name = id.replace('_', '-')
                optional(name) { flag(name, key, true) }
            }
        }
    }
}

internal val portableBurgerKeys: Set<String> get() =
    DataStoreUtils.DEFAULT_BURGER_MENU_ORDER.map(DataStoreUtils::burgerMenuToggleKey).toSet() +
        DataStoreUtils.KEY_BURGER_MENU_ORDER

private val burgerShortcutIds = DataStoreUtils.OPTIONAL_BURGER_MENU_SHORTCUTS
private val burgerShortcutKeys = burgerShortcutIds.map(DataStoreUtils::burgerMenuToggleKey)
private val legacyBurgerIds = DataStoreUtils.DEFAULT_BURGER_MENU_ORDER - burgerShortcutIds.toSet()

private fun Map<String, *>.burgerMenuOrder(): List<String> {
    val stored = this[DataStoreUtils.KEY_BURGER_MENU_ORDER] as? String ?: return emptyList()
    val order = runCatching { Json.parseToJsonElement(stored) as? JsonArray }.getOrNull()
    return order.orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
}

internal fun Map<String, *>.hasBurgerMenuShortcuts(): Boolean =
    burgerShortcutKeys.any(::containsKey) || burgerMenuOrder().any { it in burgerShortcutIds }

/** Drops default shortcut values so opening or resetting the editor preserves legacy theme compatibility. */
internal fun Map<String, *>.withoutDefaultBurgerMenuShortcuts(): Map<String, *> {
    if (!hasBurgerMenuShortcuts() || burgerShortcutKeys.any { this[it] == true }) return this
    val order = burgerMenuOrder()
    val defaultSuffix = order.takeLast(burgerShortcutIds.size) == burgerShortcutIds &&
        order.dropLast(burgerShortcutIds.size).containsAll(legacyBurgerIds)
    if (!defaultSuffix && order.any { it in burgerShortcutIds }) return this
    val legacyPreferences = minus(burgerShortcutKeys.toSet())
    if (!defaultSuffix) return legacyPreferences
    val legacyOrder = JsonArray(order.dropLast(burgerShortcutIds.size).map(::JsonPrimitive))
    return legacyPreferences + (DataStoreUtils.KEY_BURGER_MENU_ORDER to legacyOrder.toString())
}

internal fun ThemeFields.portableBurgerMenu(schemaVersion: Int) {
    optional("burgerMenu") {
        group("burgerMenu") {
            val ids = (if (schemaVersion >= ThemeAppearanceV2) DataStoreUtils.DEFAULT_BURGER_MENU_ORDER else legacyBurgerIds).toSet()
            optional("order") {
                order("order", DataStoreUtils.KEY_BURGER_MENU_ORDER, ids,
                    mapOf("separator" to DataStoreUtils.MAX_BURGER_MENU_SEPARATORS))
            }
            (ids - DataStoreUtils.LOCKED_BURGER_MENU_ITEMS).forEach { id ->
                val name = id.replace('_', '-')
                val toggleKey = DataStoreUtils.burgerMenuToggleKey(id)
                if (id !in burgerShortcutIds || acceptsPortableKey(toggleKey)) {
                    optional(name) { flag(name, toggleKey, DataStoreUtils.burgerMenuDefaultVisibility(id)) }
                }
            }
        }
    }
}
