package app.n_zik.android.feature.settings.components.appearance.preview.format

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

import app.n_zik.android.components.settings.appearance.preview.archive.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.data.settings.showButtonPlayerVideoKey
import app.n_zik.android.data.settings.showMiniPlayerVideoKey
import app.n_zik.android.data.settings.showTopActionsBarKey
import app.n_zik.android.data.settings.statsExpandedKey
import app.n_zik.android.data.settings.statsfornerdsKey
import app.n_zik.android.feature.player.components.actions.playerActionBarBottomAudioVideoKey
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface

/** Reuses a different envelope only when it decodes to the same selected settings. */
internal fun themeAppearanceWithSchema(source: String, schema: Int): String? {
    val root = Json.parseToJsonElement(source).jsonObject
    if (themeAppearanceSchema(root) == schema) return source
    val expected = parseThemeAppearance(source, allowEmptyCategories = true)
    val candidate = JsonObject(root + ("schemaVersion" to JsonPrimitive(schema))).toString()
    return candidate.takeIf {
        runCatching { parseThemeAppearance(it, allowEmptyCategories = true) }.getOrNull() == expected
    }
}

internal const val LEGACY_ACTION_SPACING_FIELD = "actionButtonsSpacedEvenly"
internal const val LEGACY_STATS_FIELD = "statsfornerds"
internal const val LEGACY_EXPANDED_STATS_FIELD = "statsExpanded"
private val retiredV3PlayerFields = setOf(LEGACY_ACTION_SPACING_FIELD, LEGACY_STATS_FIELD, LEGACY_EXPANDED_STATS_FIELD)
private val legacyPlayerKeys = setOf(
    statsfornerdsKey, statsExpandedKey, showButtonPlayerVideoKey, showMiniPlayerVideoKey, showTopActionsBarKey,
)

internal fun themeAppearanceForPublication(source: String, schema: Int): String? {
    if (schema != ThemeAppearanceV3) return themeAppearanceWithSchema(source, schema)
    val root = Json.parseToJsonElement(source).jsonObject
    val sourceSchema = themeAppearanceSchema(root)
    if (sourceSchema == ThemeAppearanceV3) return withoutRetiredV3Fields(source, root)
    val categories = root.getValue("categories").jsonObject.toMutableMap()
    val expected = parseThemeAppearance(source, allowEmptyCategories = true).toMutableMap()
    val legacyNavigation = expected[ThemeCategory.NAVIGATION]?.plain
    val surface = ToolbarSurface.PLAYER_TOP
    val navigation = categories["navigation"]?.jsonObject
    val toolbars = navigation?.get("toolbars")?.jsonObject
    val custom = toolbars?.get("custom")?.jsonObject
    if (navigation != null && toolbars != null && custom != null && "playerTop" in custom) {
        val remaining = custom - "playerTop"
        val updatedToolbars = if (remaining.isEmpty()) toolbars - "custom"
            else toolbars + ("custom" to JsonObject(remaining))
        val updatedNavigation = if (updatedToolbars.isEmpty()) navigation - "toolbars"
            else navigation + ("toolbars" to JsonObject(updatedToolbars))
        categories["navigation"] = JsonObject(updatedNavigation)
        val previous = expected.getValue(ThemeCategory.NAVIGATION)
        expected[ThemeCategory.NAVIGATION] = previous.copy(
            plain = previous.plain - surface.preferenceKeys.toSet(),
        )
    }

    val player = categories["playerAndQueue"]?.jsonObject?.toMutableMap()
    if (player != null) {
        val playerSettings = expected.getValue(ThemeCategory.PLAYER_AND_QUEUE)
        val legacy = playerSettings.plain + legacyNavigation.orEmpty()
        val topSlots = portablePlayerTopSlots(legacy)
        val bottomAudioVideo = when {
            legacy[surface.visibilityKey(ToolbarAction.AUDIO_VIDEO)] == false -> false
            legacy[showTopActionsBarKey] == false -> true
            else -> null
        }

        if (sourceSchema == 1) player.removeLegacyVideoButtons()
        player.keys.removeAll(retiredV3PlayerFields)
        player.remove("showTopActionsBar")
        player.remove("actionBarOrder")?.let { player["bottomActionOrder"] = it }
        player["topActionSlots"] = Json.parseToJsonElement(topSlots)
        if (bottomAudioVideo != null) {
            val buttons = player.getValue("actionButtons").jsonObject
            player["actionButtons"] = JsonObject(buttons + ("audioVideo" to JsonPrimitive(bottomAudioVideo)))
        }
        categories["playerAndQueue"] = JsonObject(player)

        val migratedPlayer = playerSettings.plain - legacyPlayerKeys + (playerActionBarTopSlotsKey to topSlots)
        expected[ThemeCategory.PLAYER_AND_QUEUE] = playerSettings.copy(
            plain = if (bottomAudioVideo != null) migratedPlayer + (playerActionBarBottomAudioVideoKey to bottomAudioVideo)
                else migratedPlayer,
        )
    }
    val candidate = JsonObject(root + mapOf(
        "schemaVersion" to JsonPrimitive(schema),
        "categories" to JsonObject(categories),
    )).toString()
    return candidate.takeIf {
        runCatching { parseThemeAppearance(it, allowEmptyCategories = true) }.getOrNull() == expected
    }
}

private fun MutableMap<String, JsonElement>.removeLegacyVideoButtons() {
    val video = JsonPrimitive("video")
    fun JsonElement.withoutVideo() = JsonArray(jsonArray.filterNot { it == video })
    this["actionButtons"] = JsonObject(getValue("actionButtons").jsonObject - "video")
    this["actionBarOrder"]?.let { this["actionBarOrder"] = it.withoutVideo() }
    val mini = this["miniPlayer"]?.jsonObject ?: return
    this["miniPlayer"] = JsonObject(mini + mapOf(
        "visibleButtons" to JsonObject(mini.getValue("visibleButtons").jsonObject - "video"),
        "buttonOrder" to mini.getValue("buttonOrder").withoutVideo(),
    ))
}

private fun withoutRetiredV3Fields(source: String, root: JsonObject): String {
    // Validate before trimming so malformed historical values cannot be silently discarded.
    parseThemeAppearance(source, allowEmptyCategories = true)
    val categories = root.getValue("categories").jsonObject
    val player = categories["playerAndQueue"]?.jsonObject ?: return source
    if (retiredV3PlayerFields.none(player::containsKey)) return source
    val updated = JsonObject(categories + ("playerAndQueue" to JsonObject(player - retiredV3PlayerFields)))
    return JsonObject(root + ("categories" to updated)).toString()
}

/** Local Debug authoring may exercise V3. The archive still declares its real minimum. */
internal fun themeSubmissionCapability(versionCode: Int, localOnly: Boolean, debug: Boolean): Int =
    if (localOnly && debug) maxOf(versionCode, ThemeAppearanceV3MinimumVersionCode) else versionCode

internal fun StoreTheme.detailCapability(versionCode: Int, debug: Boolean, local: SavedTheme?): Int =
    themeSubmissionCapability(
        versionCode,
        localOnly = themeId != BundledThemeId && local?.imported == true && local.theme == this,
        debug = debug,
    )

internal fun localThemeAppearanceForVersion(source: String, versionCode: Int): String {
    val root = Json.parseToJsonElement(source).jsonObject
    val schema = requireNotNull(themeAppearanceSchema(root))
    val supported = themeAppearanceSchemaFor(versionCode)
    val local = if (schema == ThemeAppearanceV3) withoutRetiredV3Fields(source, root) else source
    if (schema == supported || (schema != 1 && schema < supported)) return local
    if (supported < ThemeAppearanceV2) return local
    return themeAppearanceWithSchema(source, ThemeAppearanceV2)?.takeIf {
        themeAppearancePublicationMinimumVersionCode(it) <= versionCode
    } ?: local
}
