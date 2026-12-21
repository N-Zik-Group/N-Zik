package app.n_zik.android.components.ui.screens.home.shortcuts

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.core.content.edit
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.integration.widgets.refreshHomeWidgets
import app.n_zik.android.feature.home.screen.activity.allowedTitle

internal const val HOME_SHORTCUTS_KEY = "homeShortcutSelection"
internal const val QUICK_ACCESS_SIZE = 8

@Serializable
@Immutable
internal data class HomeShortcut(
    val type: String,
    val id: String,
    val title: String,
    val artwork: String? = null,
    val owner: String? = null,
) {
    val key get() = "$type:$id"

    fun valid() = title.isNotBlank() && when (type) {
        in shortcutDestinations -> id.isEmpty()
        "playlist", "rewindPlaylist" -> (id.toLongOrNull() ?: 0) > 0
        in shortcutCollections -> id.isNotBlank()
        else -> false
    }
}

private val remoteTypes = setOf("artist", "album", "youtubePlaylist", "podcast")

internal fun HomeShortcut.forOwner(owner: String?) = if (type in remoteTypes) copy(owner = owner) else this

internal fun HomeShortcut.currentPin(known: Map<String, HomeShortcut>, owner: String?): HomeShortcut? =
    known[key] ?: takeIf { type in remoteTypes && owner != null && it.owner == owner }

internal val shortcutDestinations = linkedMapOf(
    "favorites" to R.string.library_favorites_title,
    "downloaded" to R.string.library_downloaded_title,
    "cached" to R.string.library_cached_title,
    "onDevice" to R.string.library_on_device_title,
    "all" to R.string.home_shortcuts_all_songs,
    "top" to R.string.recommendations_personal_top_title,
    "history" to R.string.library_history_title,
    "disliked" to R.string.library_disliked_title,
    "newAlbums" to R.string.recommendations_new_albums_title,
    "moods" to R.string.recommendations_moods_and_genres_title,
    "statistics" to R.string.statistics_title,
    "rewind" to R.string.rewind_title,
    "queue" to R.string.player_mini_button_queue,
    "listenTogether" to R.string.listen_together_title,
)

internal val shortcutCollections = mapOf(
    "playlist" to R.string.library_playlists_title,
    "youtubePlaylist" to R.string.home_shortcuts_youtube_playlists,
    "rewindPlaylist" to R.string.rewind_settings_playlists_title,
    "artist" to R.string.library_artists_title,
    "album" to R.string.library_albums_title,
    "track" to R.string.library_songs_title,
    "podcast" to R.string.podcast_title,
    "episode" to R.string.podcast_episodes_title,
)

@Serializable
internal enum class ShortcutMode(val label: Int) {
    Automatic(R.string.home_shortcuts_auto),
    Manual(R.string.home_shortcuts_manual),
    Mixed(R.string.home_shortcuts_mixed),
}

@Serializable
@Immutable
internal data class ShortcutConfig(
    val mode: ShortcutMode = ShortcutMode.Automatic,
    val pins: List<HomeShortcut> = emptyList(),
    val hidden: List<String> = emptyList(),
    val hiddenPinPositions: Map<String, Int> = emptyMap(),
) {
    val dormantFull: Boolean get() = mode == ShortcutMode.Automatic && pins.size >= QUICK_ACCESS_SIZE

    fun isDefaultPin(item: HomeShortcut) =
        mode == ShortcutMode.Automatic && item.type == "favorites" && item.key !in hidden

    fun pin(item: HomeShortcut, replacing: String? = null): ShortcutConfig {
        if (!item.valid()) return this
        if (mode == ShortcutMode.Automatic && replacing == null && pins.any { it.key == item.key }) {
            return copy(mode = ShortcutMode.Mixed, pins = pins.map { if (it.key == item.key) item else it })
        }
        val ordered = pins.filterNot { it.key == item.key }.toMutableList()
        val slot = ordered.indexOfFirst { it.key == replacing }
        if (slot >= 0) ordered[slot] = item
        else if (ordered.size < QUICK_ACCESS_SIZE) ordered.add(item)
        else return this
        return copy(
            mode = if (mode == ShortcutMode.Automatic) ShortcutMode.Mixed else mode,
            pins = ordered,
            hidden = hidden - item.key,
            hiddenPinPositions = hiddenPinPositions - item.key,
        )
    }

    fun move(index: Int, delta: Int): ShortcutConfig {
        if (index !in pins.indices || index + delta !in pins.indices) return this
        return copy(pins = pins.toMutableList().apply { add(index + delta, removeAt(index)) })
    }

    fun applyRemovals(unchecked: Set<String>): ShortcutConfig =
        pins.filter { it.key in unchecked }.fold(this) { config, item -> config.remove(item.key) }

    fun remove(key: String): ShortcutConfig {
        var position = pins.indexOfFirst { it.key == key }
        // Count earlier hidden slots so pins can be restored in any order.
        if (position >= 0) {
            for (slot in hiddenPinPositions.values.sorted()) if (slot <= position) position++
        }
        return copy(
            pins = pins.filterNot { it.key == key },
            hidden = (hidden - key) + key,
            hiddenPinPositions = if (position < 0) hiddenPinPositions else hiddenPinPositions + (key to position),
        )
    }

    fun restore(
        keys: Set<String>,
        available: Map<String, HomeShortcut> = emptyMap(),
        parental: Boolean = true,
    ): ShortcutConfig {
        val ordered = pins.toMutableList()
        val remaining = hiddenPinPositions.toMutableMap()
        for ((key, position) in hiddenPinPositions.entries.sortedBy { it.value }) {
            if (key !in keys || key !in hidden) continue
            val item = available[key] ?: continue
            if (item.key != key || !item.valid() || !allowedTitle(item.title, parental)) continue
            if (ordered.size >= QUICK_ACCESS_SIZE || ordered.any { it.key == key }) continue
            remaining.remove(key)
            val index = position - remaining.values.count { it < position }
            ordered.add(index.coerceIn(0, ordered.size), item)
        }
        return copy(
            pins = ordered,
            hidden = hidden.filterNot { it in keys && it !in remaining },
            hiddenPinPositions = remaining,
        )
    }

    fun resolve(
        recommendations: List<HomeShortcut>,
        available: List<HomeShortcut>,
        parental: Boolean,
        manualRevision: Int = 0,
        destinations: List<HomeShortcut> = emptyList(),
        replaced: Set<String> = emptySet(),
        previous: Set<String> = emptySet(),
        owner: String? = null,
    ): List<HomeShortcut> {
        val known = (recommendations + available).associateBy { it.key }
        val selected = if (mode == ShortcutMode.Automatic) {
            listOfNotNull(destinations.firstOrNull(::isDefaultPin))
        } else pins.mapNotNull { item ->
            item.currentPin(known, owner)
        }
        val candidates = if (mode == ShortcutMode.Manual) selected else selected + recommendations
        val safe = candidates.filter { it.valid() && allowedTitle(it.title, parental) }.distinctBy { it.key }
        val eligible = safe.withoutShortcuts(hidden)
        if (mode == ShortcutMode.Manual) return eligible.take(QUICK_ACCESS_SIZE)
        val pinKeys = selected.mapTo(mutableSetOf()) { it.key }
        val (fixed, pool) = eligible.partition { it.key in pinKeys }
        val slots = QUICK_ACCESS_SIZE - fixed.size
        if (slots <= 0 || pool.isEmpty()) return fixed.take(QUICK_ACCESS_SIZE)

        // Rotate a full page when possible, otherwise change the order of the same entries.
        val step = if (pool.size > slots) slots else 1
        val start = Math.floorMod(manualRevision.toLong() * step, pool.size.toLong()).toInt()
        val rotated = pool.drop(start) + pool.take(start)
        val (fresh, seen) = rotated.partition { it.key !in previous }
        return (fixed + fresh + seen)
            .withoutShortcuts(replaced - pinKeys).take(QUICK_ACCESS_SIZE)
    }
}

// Keep the other visible slots in place and use each eligible spare only once.
private fun List<HomeShortcut>.withoutShortcuts(keys: Collection<String>): List<HomeShortcut> {
    if (keys.isEmpty()) return this
    val excluded = mutableSetOf<String>()
    val page = take(QUICK_ACCESS_SIZE).toMutableList()
    val spare = asSequence().drop(QUICK_ACCESS_SIZE).filterNot { it.key in excluded }.iterator()
    for (key in keys) {
        excluded.add(key)
        val index = page.indexOfFirst { it.key == key }
        if (index >= 0 && spare.hasNext()) page[index] = spare.next()
    }
    return page.filterNot { it.key in excluded } + spare.asSequence().toList()
}

private val shortcutJson = Json { ignoreUnknownKeys = true }

internal fun decodeShortcuts(raw: String): ShortcutConfig {
    if (raw.isBlank()) return ShortcutConfig()
    return try {
        val config = shortcutJson.decodeFromString<ShortcutConfig>(raw)
        config.copy(
            pins = config.pins.filter { it.valid() }.distinctBy { it.key }.take(QUICK_ACCESS_SIZE),
            hidden = config.hidden.distinct(),
        )
    } catch (error: IllegalArgumentException) {
        Timber.tag("HomeShortcuts").w("Invalid selection: %s", error.javaClass.simpleName)
        ShortcutConfig()
    }
}

@Composable
internal fun rememberShortcutConfig(profile: String): ShortcutConfig = key(profile) {
    val raw by rememberPreference(HOME_SHORTCUTS_KEY, "")
    remember(raw) { decodeShortcuts(raw) }
}

internal fun saveShortcuts(context: Context, profile: String, config: ShortcutConfig) {
    val preferences = context.preferences
    if (getActiveProfile(context) != profile) return
    preferences.edit { putString(HOME_SHORTCUTS_KEY, shortcutJson.encodeToString(config)) }
    refreshHomeWidgets(context)
}
