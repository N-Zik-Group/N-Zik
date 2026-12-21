package app.n_zik.android.feature.settings.dialog.home

import android.content.Context
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import org.json.JSONArray
import org.json.JSONException
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.design.dialog.common.selection.ToggleItem
import app.n_zik.android.design.dialog.common.selection.ToggleListDialog
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedOption
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.excludeDislikedSongsKey
import app.n_zik.android.data.settings.homeSongsOrderKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showCachedPlaylistKey
import app.n_zik.android.data.settings.showDislikedPlaylistKey
import app.n_zik.android.data.settings.showDownloadedPlaylistKey
import app.n_zik.android.data.settings.showFavoritesPlaylistKey
import app.n_zik.android.data.settings.showHistoryPlaylistKey
import app.n_zik.android.data.settings.showMyTopPlaylistKey
import app.n_zik.android.data.settings.showOnDevicePlaylistKey

internal val songsDefaultOrder = listOf("all", "favorites", "disliked", "cached", "downloaded", "history", "top", "on_device")

internal val songsThemeToggleKeys = mapOf(
    "favorites" to showFavoritesPlaylistKey,
    "cached" to showCachedPlaylistKey,
    "downloaded" to showDownloadedPlaylistKey,
    "history" to showHistoryPlaylistKey,
    "top" to showMyTopPlaylistKey,
    "on_device" to showOnDevicePlaylistKey
)

object HomeSongsSettingsDialog : ContentFramedDialog {

    /** Exact searchable options from the same definitions used by this dialog. */
    internal fun searchOptions(): List<SettingsNestedOption> = songsDefaultOrder.map { SettingsNestedOption(it, searchLabelResources.getValue(it)) }

    private val searchLabelResources = mapOf(
        "all" to R.string.common_option_all,
        "favorites" to R.string.library_favorites_title,
        "cached" to R.string.library_cached_title,
        "downloaded" to R.string.library_downloaded_title,
        "history" to R.string.library_history_title,
        "top" to R.string.playlist_top,
        "on_device" to R.string.library_on_device_title,
        "disliked" to R.string.library_disliked_title,
    )
    override val dialogTitle: String @Composable get() = stringResource(R.string.home_songs_settings)
    override var isActive: Boolean by mutableStateOf(false)

    internal fun parseOrder(s: String): List<String> {
        if (s.isBlank()) return songsDefaultOrder
        val order = try {
            JSONArray(s)
        } catch (_: JSONException) {
            return songsDefaultOrder
        }
        val saved = List(order.length()) { order.optString(it) }.filter { it in songsDefaultOrder }.distinct()
        return saved + songsDefaultOrder.filterNot { it in saved }
    }

    private fun serializeOrder(order: List<String>): String { val a = JSONArray(); order.forEach { a.put(it) }; return a.toString() }

    @Composable
    override fun DialogBody() {
        val ctx = LocalContext.current
        val prefs = remember { ctx.preferences }
        var workingOrder by remember { mutableStateOf(parseOrder(prefs.getString(homeSongsOrderKey, "") ?: "").toMutableList()) }

        val prefKeys = songsThemeToggleKeys

        var workingToggles by remember {
            mutableStateOf(
                songsDefaultOrder.associateWith { id ->
                    if (id == "disliked") {
                        prefs.getString(excludeDislikedSongsKey, DislikeMode.Enabled.name)
                            ?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() }
                            ?.isEnabled ?: true
                    } else {
                        val pk = prefKeys[id]
                        if (pk != null) prefs.getBoolean(pk, true) else true
                    }
                }.toMutableMap()
            )
        }

        val allLabel = stringResource(searchLabelResources.getValue("all"))
        val favoritesLabel = stringResource(searchLabelResources.getValue("favorites"))
        val cachedLabel = stringResource(searchLabelResources.getValue("cached"))
        val downloadedLabel = stringResource(searchLabelResources.getValue("downloaded"))
        val historyLabel = stringResource(searchLabelResources.getValue("history"))
        val topLabel = stringResource(searchLabelResources.getValue("top"))
        val onDeviceLabel = stringResource(searchLabelResources.getValue("on_device"))
        val dislikedLabel = stringResource(searchLabelResources.getValue("disliked"))

        val lazyListState = rememberLazyListState()
        val moveItem: (String, String) -> Unit = { fromKey, toKey ->
            val o = workingOrder.toMutableList(); val fi = o.indexOf(fromKey); val ti = o.indexOf(toKey)
            if (fi != -1 && ti != -1) { val item = o.removeAt(fi); o.add(ti, item); workingOrder = o }
        }

        val items = workingOrder.map { id ->
            when (id) {
                "all" -> ToggleItem(id, R.drawable.musical_notes, allLabel, "always_true_songs", true)
                "favorites" -> ToggleItem(id, R.drawable.heart, favoritesLabel, showFavoritesPlaylistKey, true)
                "cached" -> ToggleItem(id, R.drawable.server, cachedLabel, showCachedPlaylistKey, true)
                "downloaded" -> ToggleItem(id, R.drawable.downloaded, downloadedLabel, showDownloadedPlaylistKey, true)
                "history" -> ToggleItem(id, R.drawable.history, historyLabel, showHistoryPlaylistKey, true)
                "top" -> ToggleItem(id, R.drawable.trending, topLabel, showMyTopPlaylistKey, true)
                "on_device" -> ToggleItem(id, R.drawable.folder, onDeviceLabel, showOnDevicePlaylistKey, true)
                "disliked" -> ToggleItem(id, R.drawable.heart_dislike, dislikedLabel, showDislikedPlaylistKey, true)
                else -> null
            }
        }.filterNotNull()

        ToggleListDialog(
            frameTitle = dialogTitle,
            onDismiss = ::hideDialog,
            items = items, lazyListState = lazyListState, onMove = moveItem,
            enforceMinOneChecked = true,
            lockedCheckedIds = setOf("all"),
            checkedStatesOverride = items.map { workingToggles[it.id] ?: true },
            onCheckedChange = { index, newValue ->
                val id = items[index].id
                val m = workingToggles.toMutableMap()
                m[id] = newValue
                workingToggles = m
            },
            onReset = {
                workingOrder = songsDefaultOrder.toMutableList()
                val m = songsDefaultOrder.associateWith { true }.toMutableMap()
                workingToggles = m
            },
            onCancel = { hideDialog() },
            onConfirm = {
                val edit = prefs.edit()
                edit.putString(homeSongsOrderKey, serializeOrder(workingOrder))
                prefKeys.forEach { (id, pk) ->
                    edit.putBoolean(pk, workingToggles[id] ?: true)
                }
                edit.putString(excludeDislikedSongsKey, if (workingToggles["disliked"] == true) DislikeMode.Enabled.name else DislikeMode.Disabled.name)
                edit.apply()
                Toaster.s(R.string.settings_preference_saved_message); hideDialog()
            }
        )
    }

    fun reset(context: Context) {
        val prefs = context.preferences
        prefs.edit()
            .putString(homeSongsOrderKey, serializeOrder(songsDefaultOrder))
            .putBoolean(showFavoritesPlaylistKey, true)
            .putBoolean(showCachedPlaylistKey, true)
            .putBoolean(showDownloadedPlaylistKey, true)
            .putBoolean(showHistoryPlaylistKey, true)
            .putBoolean(showMyTopPlaylistKey, true)
            .putBoolean(showOnDevicePlaylistKey, true)
            .putString(excludeDislikedSongsKey, DislikeMode.Enabled.name)
            .apply()
    }
}
