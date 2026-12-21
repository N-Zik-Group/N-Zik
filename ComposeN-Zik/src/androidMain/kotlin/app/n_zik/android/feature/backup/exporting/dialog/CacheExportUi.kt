package app.n_zik.android.feature.backup.exporting.dialog

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.AboveMenuDialogPresence
import app.n_zik.android.design.dialog.common.progress.FfmpegPreparation
import app.n_zik.android.design.dialog.common.progress.InProgressDialog
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Song
import app.n_zik.android.integration.downloadable.catalog.ModuleState
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.coroutines.NzikDispatchers

internal class CacheExportUi(
    val action: MenuIcon,
    val renderDialogs: @Composable (MenuState) -> Unit,
)

@UnstableApi
@Composable
internal fun rememberCacheExportUi(
    binder: PlayerServiceModern.Binder?,
    visibleSongs: () -> List<Song>,
    getTargets: () -> List<Song>,
    selectionActive: () -> Boolean,
): CacheExportUi {
    var showExportCacheConfirmDialog by remember { mutableStateOf(false) }
    var showExportCacheLyricsDialog by remember { mutableStateOf(false) }
    var selectedCacheExport by rememberSaveable { mutableStateOf(false) }
    var selectedCacheTargets by remember { mutableStateOf<List<Song>?>(null) }
    var exportCacheLyricsChoice by rememberSaveable { mutableStateOf(CachedLyricsExport.None) }
    val ffmpegPreparation = remember { FfmpegPreparation() }
    DisposableEffect(ffmpegPreparation) {
        onDispose { ffmpegPreparation.dispose() }
    }
    var isExportingCache by remember { mutableStateOf(false) }
    var exportCacheProgress by remember { mutableIntStateOf(0) }
    var exportCacheTotal by remember { mutableIntStateOf(0) }

    val exportCacheFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { folderUri: Uri? ->
        val selected = selectedCacheExport
        val captured = selectedCacheTargets
        val lyricsChoice = exportCacheLyricsChoice
        selectedCacheExport = false
        selectedCacheTargets = null
        exportCacheLyricsChoice = CachedLyricsExport.None
        folderUri ?: return@rememberLauncherForActivityResult
        val songs = resolveExportPayload(selected, captured, visibleSongs)
        if (songs == null) {
            Toaster.e(R.string.export_selection_lost)
            return@rememberLauncherForActivityResult
        }
        if (songs.isEmpty()) {
            Toaster.i(R.string.export_no_songs)
            return@rememberLauncherForActivityResult
        }
        val currentBinder = binder
        if (currentBinder == null) {
            Toaster.e(R.string.export_cached_songs_player_unavailable)
            return@rememberLauncherForActivityResult
        }

        try {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            appContext().contentResolver.takePersistableUriPermission(folderUri, takeFlags)
        } catch (e: Exception) {
            Timber.tag("HomeSongsScreen").w(e, "Failed to take persistable URI permission")
        }

        exportCacheTotal = songs.size
        exportCacheProgress = 0

        ExportCacheDialog.batchExport(
            folderUri = folderUri,
            songs = songs,
            binder = currentBinder,
            lyricsChoice = lyricsChoice,
            prepareFfmpeg = {
                withContext(NzikDispatchers.UI) {
                    ffmpegPreparation.awaitReady().also { state ->
                        if (state == ModuleState.READY) isExportingCache = true
                    }
                }
            },
            onProgress = { current, _, _ ->
                exportCacheProgress = current
            },
            onComplete = { successCount, failCount ->
                isExportingCache = false
                ExportCacheDialog.reportBatchResult(successCount, failCount)
            }
        )
    }

    val action = object : MenuIcon, Descriptive {
        override val iconId: Int = R.drawable.export_outline
        override val messageId: Int = R.string.export_cached_songs_action
        @get:Composable override val menuIconTitle: String get() = stringResource(messageId)
        override fun onShortClick() {
            val targets = getTargets()
            if (targets.isEmpty()) return
            selectedCacheExport = selectionActive()
            selectedCacheTargets = targets.takeIf { selectedCacheExport }
            showExportCacheConfirmDialog = true
        }
    }
    return CacheExportUi(action) { menuState ->
        AboveMenuDialogPresence(menuState, visible = showExportCacheConfirmDialog) {
            val count = resolveExportPayload(selectedCacheExport, selectedCacheTargets, visibleSongs)
                .orEmpty().size
            ConfirmationDialog(
                title = stringResource(R.string.export_cached_songs_action),
                confirmText = stringResource(R.string.export_cached_songs_action),
                text = pluralStringResource(R.plurals.library_export_cached_song_confirmation_count, count, count),
                onDismiss = { showExportCacheConfirmDialog = false },
                onConfirm = {
                    showExportCacheConfirmDialog = false
                    showExportCacheLyricsDialog = true
                }
            )
        }
        AboveMenuDialogPresence(menuState, visible = showExportCacheLyricsDialog) {
            CachedLyricsExportDialog(
                onDismiss = { showExportCacheLyricsDialog = false },
                onChoice = { choice ->
                    exportCacheLyricsChoice = choice
                    exportCacheFolderLauncher.launch(null)
                }
            )
        }
        AboveMenuDialogPresence(menuState, visible = ffmpegPreparation.showsProgress) {
            ffmpegPreparation.Render()
        }
        AboveMenuDialogPresence(menuState, visible = isExportingCache) {
            InProgressDialog(
                total = exportCacheTotal,
                done = exportCacheProgress,
                text = stringResource(R.string.export_running_status),
                onDismiss = null
            )
        }
    }
}
