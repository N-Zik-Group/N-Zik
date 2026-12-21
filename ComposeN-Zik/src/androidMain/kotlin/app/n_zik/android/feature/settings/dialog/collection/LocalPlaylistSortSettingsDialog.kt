package app.n_zik.android.feature.settings.dialog.collection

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
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ContentFramedDialog
import app.n_zik.android.design.dialog.common.selection.ToggleItem
import app.n_zik.android.design.dialog.common.selection.ToggleListDialog
import app.n_zik.android.feature.settings.components.appearance.preview.format.PortableControlList
import app.n_zik.android.feature.settings.components.common.navigation.SettingsNestedOption
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.settings.localPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.preferences

object LocalPlaylistSortSettingsDialog : ContentFramedDialog {

    /** Exact searchable options from the same definitions used by this dialog. */
    internal fun searchOptions(): List<SettingsNestedOption> = sortIds.map { id ->
        SettingsNestedOption(
            "pl_$id",
            requireNotNull(getSortLabelRes(id)),
            labelFormatRes = if (id == "ArtistAndAlbum") R.string.library_sort_two_criteria_format else null,
            secondLabelRes = if (id == "ArtistAndAlbum") R.string.library_sort_album else null,
        )
    }


    private val sortIds = listOf(
        "Title", "Artist", "Album", "ArtistAndAlbum", "Duration",
        "PlayCount", "PlayTime", "RelativePlayTime", "DateAdded",
        "DatePlayed", "DateLiked", "AlbumYear", "Downloaded", "OnDevice", "Custom"
    )

    internal fun portableList(): PortableControlList =
        PortableControlList(localPlaylistSortMenuOrderKey, sortIds, "pl_sort_", "_visible")

    override val dialogTitle: String @Composable get() = stringResource(R.string.settings_dialog_sort_title_format, stringResource(R.string.settings_local_playlist_title))
    override var isActive: Boolean by mutableStateOf(false)

    private fun parseOrder(s: String): List<String> {
        if (s.isBlank()) return sortIds
        return try {
            val a = JSONArray(s)
            val savedIds = mutableListOf<String>(); val seen = mutableSetOf<String>()
            for (i in 0 until a.length()) { val id = a.getString(i); if (id in sortIds && seen.add(id)) savedIds.add(id) }
            savedIds + sortIds.filter { it !in savedIds }
        } catch (_: Exception) { sortIds }
    }
    private fun serializeOrder(order: List<String>): String { val a = JSONArray(); order.forEach { a.put(it) }; return a.toString() }

    private fun getSortIcon(id: String): Int = when (id) {
        "OnDevice" -> R.drawable.folder
        "Title" -> R.drawable.text
        "Artist" -> R.drawable.artist
        "Album" -> R.drawable.album
        "ArtistAndAlbum" -> R.drawable.artist
        "Duration" -> R.drawable.time
        "PlayCount" -> R.drawable.play
        "PlayTime" -> R.drawable.trending
        "RelativePlayTime" -> R.drawable.stats_chart
        "DateAdded" -> R.drawable.time
        "DatePlayed" -> R.drawable.up_right_arrow
        "DateLiked" -> R.drawable.heart
        "AlbumYear" -> R.drawable.calendar
        "Downloaded" -> R.drawable.downloaded
        "Custom" -> R.drawable.position
        else -> R.drawable.text
    }
    private fun getSortLabelRes(id: String): Int? = when (id) {
        "OnDevice" -> R.string.library_on_device_title
        "Title" -> R.string.library_sort_title
        "Artist" -> R.string.library_sort_artist
        "Album" -> R.string.library_sort_album
        "ArtistAndAlbum" -> R.string.library_sort_artist
        "Duration" -> R.string.library_sort_duration
        "PlayCount" -> R.string.library_sort_play_count
        "PlayTime" -> R.string.library_sort_listening_time
        "RelativePlayTime" -> R.string.library_sort_relative_listening_time
        "DateAdded" -> R.string.library_sort_date_added
        "DatePlayed" -> R.string.library_sort_date_played
        "DateLiked" -> R.string.library_sort_date_liked
        "AlbumYear" -> R.string.library_sort_album_year
        "Downloaded" -> R.string.library_sort_downloaded
        "Custom" -> R.string.library_sort_custom_order
        else -> null
    }

    @Composable
    private fun getSortLabel(id: String): String = if (id == "ArtistAndAlbum") {
        PlaylistSongSortBy.ArtistAndAlbum.text
    } else getSortLabelRes(id)?.let { stringResource(it) } ?: id

    @Composable
    override fun DialogBody() {
        val ctx = LocalContext.current
        val prefs = remember { ctx.preferences }

        var workingOrder by remember { mutableStateOf(parseOrder(prefs.getString(localPlaylistSortMenuOrderKey, "") ?: "").toMutableList()) }
        var workingToggles by remember {
            mutableStateOf(sortIds.associateWith { id -> prefs.getBoolean("pl_sort_${id}_visible", true) }.toMutableMap())
        }

        val lazyListState = rememberLazyListState()
        val moveItem: (String, String) -> Unit = { fromKey, toKey ->
            val o = workingOrder.toMutableList()
            val fi = o.indexOfFirst { "pl_$it" == fromKey }
            val ti = o.indexOfFirst { "pl_$it" == toKey }
            if (fi != -1 && ti != -1) {
                val item = o.removeAt(fi)
                o.add(ti, item)
                workingOrder = o
            }
        }
        val items = workingOrder.distinct().map { id ->
            ToggleItem("pl_$id", getSortIcon(id), getSortLabel(id), "pl_sort_${id}_visible", true)
        }

        ToggleListDialog(
            frameTitle = dialogTitle,
            onDismiss = ::hideDialog,
            items = items, lazyListState = lazyListState, onMove = moveItem, enforceMinOneChecked = true,
            checkedStatesOverride = items.map { workingToggles[it.id.removePrefix("pl_")] ?: true },
            onCheckedChange = { index, newValue ->
                val id = items[index].id.removePrefix("pl_")
                workingToggles = workingToggles.toMutableMap().apply { this[id] = newValue }
            },
            onReset = {
                workingToggles = sortIds.associateWith { true }.toMutableMap(); workingOrder = sortIds.toMutableList()
            },
            onCancel = { hideDialog() },
            onConfirm = {
                val edit = prefs.edit()
                workingToggles.forEach { (id, isChecked) -> edit.putBoolean("pl_sort_${id}_visible", isChecked) }
                edit.putString(localPlaylistSortMenuOrderKey, serializeOrder(workingOrder))
                edit.apply(); Toaster.s(R.string.settings_preference_saved_message); hideDialog()
            }
        )
    }

    fun reset(context: Context) {
        val prefs = context.preferences
        val edit = prefs.edit()
        sortIds.forEach { id -> edit.putBoolean("pl_sort_${id}_visible", true) }
        edit.putString(localPlaylistSortMenuOrderKey, serializeOrder(sortIds))
        edit.apply()
    }
}
