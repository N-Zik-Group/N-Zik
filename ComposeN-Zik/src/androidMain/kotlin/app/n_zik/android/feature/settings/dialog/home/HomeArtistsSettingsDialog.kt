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
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.design.dialog.common.selection.ToggleItem
import app.n_zik.android.design.dialog.common.selection.ToggleListDialog
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedOption
import app.n_zik.android.data.database.Database
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.homeArtistsOrderKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showDislikedArtistKey
import app.n_zik.android.data.settings.showFavoritesArtistKey
import app.n_zik.android.data.settings.showHistoryArtistsKey
import app.n_zik.android.data.settings.showOnDeviceArtistsKey

internal val artistsDefaultOrder = listOf("all", "favorites", "disliked", "on_device", "history")

internal val artistsThemeToggleKeys = mapOf(
    "history" to showHistoryArtistsKey,
    "favorites" to showFavoritesArtistKey,
    "on_device" to showOnDeviceArtistsKey
)

object HomeArtistsSettingsDialog : ContentFramedDialog {

    /** Exact searchable options from the same definitions used by this dialog. */
    internal fun searchOptions(): List<SettingsNestedOption> = artistsDefaultOrder.map { SettingsNestedOption(it, searchLabelResources.getValue(it)) }

    private val searchLabelResources = mapOf(
        "all" to R.string.common_option_all,
        "history" to R.string.library_history_title,
        "favorites" to R.string.library_favorites_title,
        "on_device" to R.string.library_on_device_title,
        "disliked" to R.string.library_disliked_title,
    )
    override val dialogTitle: String @Composable get() = stringResource(R.string.home_artists_settings)
    override var isActive: Boolean by mutableStateOf(false)

    internal fun parseOrder(s: String): List<String> {
        if (s.isBlank()) return artistsDefaultOrder
        return try {
            val saved = JSONArray(s)
            val ids = (0 until saved.length()).map { saved.optString(it) }
            (ids.filter { it in artistsDefaultOrder } + artistsDefaultOrder).distinct()
        } catch (error: JSONException) {
            Timber.tag("HomeArtistsSettingsDialog").w(error, "Invalid chip order")
            artistsDefaultOrder
        }
    }

    private fun serializeOrder(order: List<String>): String { val a = JSONArray(); order.forEach { a.put(it) }; return a.toString() }

    @Composable
    override fun DialogBody() {
        val ctx = LocalContext.current
        val prefs = remember { ctx.preferences }
        var workingOrder by remember { mutableStateOf(parseOrder(prefs.getString(homeArtistsOrderKey, "") ?: "").toMutableList()) }

        val prefKeys = artistsThemeToggleKeys

        var workingToggles by remember {
            mutableStateOf(
                artistsDefaultOrder.associateWith { id ->
                    if (id == "disliked") {
                        prefs.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)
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
        val favLabel = stringResource(searchLabelResources.getValue("favorites"))
        val dislikedLabel = stringResource(searchLabelResources.getValue("disliked"))

        val lazyListState = rememberLazyListState()
        val moveItem: (String, String) -> Unit = { fromKey, toKey ->
            val o = workingOrder.toMutableList(); val fi = o.indexOf(fromKey); val ti = o.indexOf(toKey)
            if (fi != -1 && ti != -1) { val item = o.removeAt(fi); o.add(ti, item); workingOrder = o }
        }

        val items = workingOrder.map { id ->
            when (id) {
                "all" -> ToggleItem(id, R.drawable.people, allLabel, "always_true_artists", true)
                "history" -> ToggleItem(id, R.drawable.history, stringResource(R.string.library_history_title), showHistoryArtistsKey, true)
                "on_device" -> ToggleItem(id, R.drawable.folder, stringResource(R.string.library_on_device_title), showOnDeviceArtistsKey, true)
                "favorites" -> ToggleItem(id, R.drawable.bookmark, favLabel, showFavoritesArtistKey, true)
                "disliked" -> ToggleItem(id, R.drawable.bookmark_slash, dislikedLabel, showDislikedArtistKey, true)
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
                workingOrder = artistsDefaultOrder.toMutableList()
                val m = artistsDefaultOrder.associateWith { true }.toMutableMap()
                workingToggles = m
            },
            onCancel = { hideDialog() },
            onConfirm = {
                val edit = prefs.edit()
                edit.putString(homeArtistsOrderKey, serializeOrder(workingOrder))
                prefKeys.forEach { (id, pk) ->
                    edit.putBoolean(pk, workingToggles[id] ?: true)
                }
                edit.putString(excludeDislikedArtistsKey, if (workingToggles["disliked"] == true) DislikeMode.Enabled.name else DislikeMode.Disabled.name)
                edit.apply()
                if (workingToggles["disliked"] == false) {
                    Database.asyncTransaction { artistTable.clearAllDisliked() }
                }
                Toaster.s(R.string.settings_preference_saved_message); hideDialog()
            }
        )
    }

    fun reset(context: Context) {
        val prefs = context.preferences
        prefs.edit()
            .putString(homeArtistsOrderKey, serializeOrder(artistsDefaultOrder))
            .putBoolean(showHistoryArtistsKey, true)
            .putBoolean(showOnDeviceArtistsKey, true)
            .putBoolean(showFavoritesArtistKey, true)
            .putString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)
            .apply()
    }
}
