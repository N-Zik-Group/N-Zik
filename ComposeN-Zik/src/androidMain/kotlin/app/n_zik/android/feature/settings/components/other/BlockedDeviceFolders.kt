package app.n_zik.android.feature.settings.components.other

import java.io.File
import java.io.IOException
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.configuration.isAtLeastAndroid10
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.device.PathUtils
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.images.writeOwnedImageAtomically
import app.n_zik.android.data.ondevice.localSongRefreshRequests
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.StringListDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

@Composable
internal fun BlockedDeviceFolders(
    search: Search,
    target: ProfileStorageIdentity,
    paths: MutableState<List<String>?>,
    changeBlockedPaths: ((List<String>) -> List<String>) -> Unit,
) {
    val blackListedPaths by paths
    var showBlacklistDialog by remember(target) { mutableStateOf(false) }
    if (search.matchesSetting(
        R.string.settings_local_music_blocked_folders_title,
        R.string.settings_local_music_folder_exclusions_description,
    )) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("other.on_device.blacklisted_folders"),
            title = stringResource(R.string.settings_local_music_blocked_folders_title),
            text = stringResource(R.string.settings_local_music_folder_exclusions_description),
            icon = R.drawable.blacklisted_folder,
            isEnabled = blackListedPaths != null,
            onClick = { showBlacklistDialog = true }
        )
    }

    DialogPresence(visible = showBlacklistDialog) {
        val duplicatePath = stringResource(R.string.settings_local_music_blocked_folder_exists_message)
        val invalidPath = stringResource(R.string.common_validation_invalid_input)
        StringListDialog(
            title = stringResource(R.string.settings_local_music_blocked_folders_title),
            addTitle = stringResource(R.string.settings_local_music_action_add_blocked_folder),
            addPlaceholder = if (isAtLeastAndroid10) {
                "Android/media/com.whatsapp/WhatsApp/Media"
            } else {
                "/storage/emulated/0/Android/media/com.whatsapp/"
            },
            conflictTitle = duplicatePath,
            removeTitle = stringResource(R.string.settings_local_music_remove_blocked_folder_confirmation),
            list = blackListedPaths.orEmpty(),
            add = { path -> changeBlockedPaths { (it + path).distinct() } },
            remove = { path ->
                val identity = PathUtils.normalizeExclusion(path)
                changeBlockedPaths { paths ->
                    paths.filterNot { it == path || (identity != null && PathUtils.normalizeExclusion(it) == identity) }
                }
            },
            onDismiss = { showBlacklistDialog = false },
            validationError = { path ->
                val identity = PathUtils.normalizeExclusion(path)
                when {
                    identity == null -> invalidPath
                    blackListedPaths.orEmpty().any { PathUtils.normalizeExclusion(it) == identity } -> duplicatePath
                    else -> null
                }
            },
        )
    }
}

internal fun changeBlockedPaths(
    context: Context,
    target: ProfileStorageIdentity,
    file: File,
    blockedPathWrites: Mutex,
    change: (List<String>) -> List<String>,
    onSaved: (List<String>) -> Unit,
) {
    NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
        blockedPathWrites.withLock {
            try {
                val savedPaths = withContext(NzikDispatchers.DATA) {
                    DatabaseRestoreJournal.withProfileStorageMutation(context) {
                        if (!ProfileWorkOwner.exists(context, target)) return@withProfileStorageMutation null
                        val currentPaths = if (file.isFile) file.readLines() else emptyList()
                        val updatedPaths = change(currentPaths)
                        writeOwnedImageAtomically(file) { it.write(updatedPaths.joinToString("\n").toByteArray()) }
                        updatedPaths
                    }
                }
                if (savedPaths != null) {
                    onSaved(savedPaths)
                    localSongRefreshRequests.request(target.id)
                }
            } catch (error: IOException) {
                Timber.tag("OnDeviceSettings").e(error, "Could not save blocked folders")
            }
        }
    }
}
