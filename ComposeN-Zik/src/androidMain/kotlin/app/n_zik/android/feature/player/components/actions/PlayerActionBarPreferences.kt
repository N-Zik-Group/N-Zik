package app.n_zik.android.feature.player.components.actions

import android.content.SharedPreferences
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import app.n_zik.android.feature.settings.components.ui.ToolbarAction
import app.n_zik.android.feature.settings.components.ui.ToolbarSurface
import app.n_zik.android.data.settings.showButtonPlayerMenuKey
import app.n_zik.android.data.settings.showTopActionsBarKey

internal val defaultPlayerActionBarOrder = listOf(
    "discover", "shuffle", "smart_shuffle", "start_radio", "loop",
    "download", "add_to_playlist", "expanded_player", "lyrics", "visualizer",
    "sleep_timer", "equalizer", "audioVideo", "arrow", "menu",
)

internal fun resolvePlayerActionBarOrder(serialized: String): List<String> =
    (runCatching { Json.parseToJsonElement(serialized).jsonArray.map { it.jsonPrimitive.content } }
        .getOrNull().orEmpty().filter { it in defaultPlayerActionBarOrder } + defaultPlayerActionBarOrder).distinct()

internal const val playerActionBarBottomAudioVideoKey = "playerActionBarBottomAudioVideo"
internal const val playerActionBarTopSlotsKey = "playerActionBarTopSlots"
internal const val emptyPlayerActionBarTopSlot = "none"
internal val defaultPlayerActionBarTopSlots = listOf("collapsePlayer", "audioVideo", "menu")

internal fun resolvePlayerActionBarTopSlots(serialized: String): List<String> {
    val slots = runCatching { Json.parseToJsonElement(serialized).jsonArray }.getOrNull()
        ?: return defaultPlayerActionBarTopSlots
    if (slots.size != defaultPlayerActionBarTopSlots.size) return defaultPlayerActionBarTopSlots
    val supported = (defaultPlayerActionBarTopSlots + defaultPlayerActionBarOrder).toSet()
    val assigned = mutableSetOf<String>()
    return slots.map { slot ->
        val id = (slot as? JsonPrimitive)?.takeIf { it.isString }?.content
        id?.takeIf { it in supported && assigned.add(it) } ?: emptyPlayerActionBarTopSlot
    }
}

internal fun readPlayerActionBarTopSlots(prefs: SharedPreferences): List<String> {
    val stored = prefs.getString(playerActionBarTopSlotsKey, "").orEmpty()
    if (stored.isNotBlank()) return resolvePlayerActionBarTopSlots(stored)
    val surface = ToolbarSurface.PLAYER_TOP
    return resolveLegacyPlayerActionBarTopSlots(
        order = prefs.getString(surface.orderKey, "").orEmpty(),
        showTopBar = prefs.getBoolean(showTopActionsBarKey, true),
        showAudioVideo = prefs.getBoolean(surface.visibilityKey(ToolbarAction.AUDIO_VIDEO), true),
        showBottomMenu = prefs.getBoolean(showButtonPlayerMenuKey, false),
    )
}

/** Converts the legacy spaced row into three fixed positions without moving its visible icons. */
internal fun resolveLegacyPlayerActionBarTopSlots(
    order: String,
    showTopBar: Boolean,
    showAudioVideo: Boolean,
    showBottomMenu: Boolean,
): List<String> {
    if (!showTopBar) return List(defaultPlayerActionBarTopSlots.size) { emptyPlayerActionBarTopSlot }
    val legacy = ToolbarSurface.PLAYER_TOP.resolveOrder(order)
        .filter { showAudioVideo || it != ToolbarAction.AUDIO_VIDEO }
        .map(ToolbarAction::id)
    val slots = if (legacy.size == 2) listOf(legacy.first(), emptyPlayerActionBarTopSlot, legacy.last())
        else legacy
    return if (showBottomMenu) {
        slots.map { if (it == ToolbarAction.MENU.id) emptyPlayerActionBarTopSlot else it }
    } else slots
}
