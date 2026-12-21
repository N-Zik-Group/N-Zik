package app.n_zik.android.design.dialog.common.browseid

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.Dialog
import app.n_zik.android.design.menu.actions.isCurrentMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.graph.RESET_BROWSE_ALIAS_KEY_PREFIX
import app.n_zik.android.data.database.mappings.trackBrowseIdOrigin
import app.n_zik.android.data.database.mappings.trackBrowseIdOriginKey
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.preferences

internal class BrowseIdSave {
    var saving by mutableStateOf(false)
        private set

    fun submit(dialog: Dialog, menuState: MenuState?, update: suspend () -> Boolean) {
        if (saving) return
        val context = appContext()
        val owner = ProfileWorkOwner.capture(context)
        if (owner == null) {
            Toaster.e(R.string.metadata_save_failed)
            return
        }
        val menuKey = menuState?.transitionKey
        saving = true
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            try {
                if (!ProfileWorkOwner.isBound(context, owner)) return@launch
                val saved = update()
                if (!ProfileWorkOwner.isBound(context, owner)) return@launch
                if (saved) {
                    Toaster.done()
                    if (dialog.isActive) {
                        dialog.hideDialog()
                        if (menuKey != null) menuState?.takeIf { it.isCurrentMenu(menuKey) }?.hide()
                    }
                } else {
                    Toaster.e(R.string.metadata_save_failed)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("BrowseIdSave").e(error, "Unable to save browse ID")
                if (ProfileWorkOwner.isBound(context, owner)) Toaster.e(R.string.metadata_save_failed)
            } finally {
                saving = false
            }
        }
    }
}

internal suspend fun saveEntityBrowseId(
    oldId: String,
    newId: String,
    reset: Boolean = false,
    update: suspend () -> Boolean,
): Boolean {
    val preferences = appContext().preferences
    val sourceKey = "old_browse_id_$oldId"
    val targetKey = "old_browse_id_$newId"
    val originalId = preferences.getString(sourceKey, null) ?: oldId
    if (!update()) return false
    if (oldId == newId) return true

    if (reset) {
        preferences.edit()
            .remove(sourceKey)
            .putString("$RESET_BROWSE_ALIAS_KEY_PREFIX$oldId", newId)
            .apply()
    } else if (!preferences.contains(targetKey)) {
        preferences.edit().putString(targetKey, originalId).apply()
    }
    return true
}

internal suspend fun saveTrackBrowseId(
    songId: String,
    oldId: String?,
    newId: String,
    reset: Boolean,
    update: suspend () -> Boolean,
): Boolean {
    val preferences = appContext().preferences
    val previousKey = oldId?.let { trackBrowseIdOriginKey(songId, it) }
    val original = oldId?.let { preferences.trackBrowseIdOrigin(songId, it) ?: it }
    if (!update()) return false
    if (oldId == newId) return true

    val editor = preferences.edit()
    if (previousKey != null) editor.remove(previousKey)
    if (!reset && original != null) editor.putString(trackBrowseIdOriginKey(songId, newId), original)
    editor.apply()
    return true
}
