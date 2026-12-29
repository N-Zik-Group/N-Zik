package app.n_zik.android.feature.library.songs.dialog.lyrics

import java.util.UUID
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics

private const val TAG = "EditLyricsDialog"
private const val LYRICSFILE_MIME_TYPE = "application/yaml"

internal data class PendingLyricsFileAction(
    val songId: String,
    val stagedExportName: String? = null,
    val documentUri: String? = null,
)

internal data class LyricsDocumentActions(val onImport: () -> Unit, val onExport: () -> Unit)

@Composable
internal fun rememberLyricsDocumentActions(
    context: Context,
    mediaId: String,
    pendingFileActionState: MutableState<PendingLyricsFileAction?>,
    fileActionInProgress: () -> Boolean,
    onStagingExportChange: (Boolean) -> Unit,
    checkOwner: () -> Unit,
    releaseInactiveHost: () -> Unit,
    openImportPreview: (LyricsType, String) -> Unit,
    hideActions: () -> Unit,
    currentLyrics: () -> Lyrics?,
    getTitle: () -> String?,
    getArtist: () -> String?,
): LyricsDocumentActions {
    val scope = rememberCoroutineScope()
    var pendingFileAction by pendingFileActionState
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        acceptImportDocument(pendingFileActionState, mediaId, uri, releaseInactiveHost)
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(LYRICSFILE_MIME_TYPE)
    ) { uri: Uri? ->
        acceptExportDocument(context, pendingFileActionState, mediaId, uri, releaseInactiveHost)
    }

    LaunchedEffect(pendingFileAction) {
        val action = pendingFileAction ?: return@LaunchedEffect
        val uri = action.documentUri?.let(Uri::parse) ?: return@LaunchedEffect
        transferLyricsDocument(context, mediaId, action, uri, checkOwner, openImportPreview)
        pendingFileAction = null
        releaseInactiveHost()
    }

    val onImport: () -> Unit = openPicker@{
        if (fileActionInProgress()) return@openPicker
        hideActions()
        pendingFileAction = PendingLyricsFileAction(mediaId)
        try {
            importLauncher.launch(arrayOf("*/*"))
        } catch (failure: Exception) {
            pendingFileAction = null
            Timber.tag(TAG).w("Lyricsfile picker failed (%s)", failure.javaClass.simpleName)
            Toaster.e(context.getString(R.string.lyrics_editor_import_error))
        }
    }
    val onExport: () -> Unit = {
        val row = currentLyrics()
        if (!fileActionInProgress() && row != null && !row.data.isNullOrBlank()) {
            val title = getTitle()
            val artist = getArtist()
            hideActions()
            onStagingExportChange(true)
            scope.launch(NzikDispatchers.UI) {
                stageLyricsDocument(
                    context, row, title, artist, checkOwner, releaseInactiveHost, onStagingExportChange,
                    openPicker = { stagedName ->
                        pendingFileAction = PendingLyricsFileAction(mediaId, stagedExportName = stagedName)
                        exportLauncher.launch(lyricsEditorExportFileName(title))
                    },
                    clearPending = { pendingFileAction = null },
                )
            }
        }
    }
    return LyricsDocumentActions(onImport, onExport)
}

private fun acceptImportDocument(
    state: MutableState<PendingLyricsFileAction?>,
    mediaId: String,
    uri: Uri?,
    releaseInactiveHost: () -> Unit,
) {
    val action = state.value ?: return
    if (action.songId != mediaId || action.stagedExportName != null) return
    state.value = uri?.let { action.copy(documentUri = it.toString()) }
    if (uri == null) releaseInactiveHost()
}

private fun acceptExportDocument(
    context: Context,
    state: MutableState<PendingLyricsFileAction?>,
    mediaId: String,
    uri: Uri?,
    releaseInactiveHost: () -> Unit,
) {
    val action = state.value ?: return
    val stagedName = action.stagedExportName ?: return
    if (action.songId != mediaId) return
    if (uri == null) deleteStagedExport(context, stagedName)
    state.value = uri?.let { action.copy(documentUri = it.toString()) }
    if (uri == null) releaseInactiveHost()
}

private suspend fun transferLyricsDocument(
    context: Context,
    mediaId: String,
    action: PendingLyricsFileAction,
    uri: Uri,
    checkOwner: () -> Unit,
    openImportPreview: (LyricsType, String) -> Unit,
) {
    val stagedName = action.stagedExportName
    try {
        if (action.songId == mediaId) {
            if (stagedName == null) {
                val imported = withContext(NzikDispatchers.DATA) {
                    checkOwner()
                    readLyricsDocument(context, uri)
                }
                openImportPreview(imported.type, imported.text)
            } else {
                withContext(NzikDispatchers.DATA) {
                    checkOwner()
                    writeStagedLyricsDocument(context, uri, stagedName)
                }
            }
        }
    } catch (cancelled: CancellationException) {
        // A recreated activity can resume the same saved action.
        throw cancelled
    } catch (failure: Exception) {
        Timber.tag(TAG).w("Lyricsfile transfer failed (%s)", failure.javaClass.simpleName)
        val errorMessage = if (stagedName == null) {
            R.string.lyrics_editor_import_error
        } else {
            R.string.lyrics_editor_export_error
        }
        Toaster.e(context.getString(errorMessage))
    }
    deleteStagedExport(context, stagedName)
}

private suspend fun stageLyricsDocument(
    context: Context,
    row: Lyrics,
    title: String?,
    artist: String?,
    checkOwner: () -> Unit,
    releaseInactiveHost: () -> Unit,
    onStagingExportChange: (Boolean) -> Unit,
    openPicker: (String) -> Unit,
    clearPending: () -> Unit,
) {
    val stagedName = "lyrics-${UUID.randomUUID()}.yaml"
    var pickerLaunched = false
    try {
        withContext(NzikDispatchers.DATA) {
            checkOwner()
            stageExport(stagedExportFile(context, stagedName), encodeLyricsEditorExport(row, title, artist))
        }
        openPicker(stagedName)
        pickerLaunched = true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Timber.tag(TAG).w("Lyricsfile export failed (%s)", failure.javaClass.simpleName)
        Toaster.e(context.getString(R.string.lyrics_editor_export_error))
    } finally {
        if (!pickerLaunched) {
            clearPending()
            deleteStagedExport(context, stagedName)
        }
        onStagingExportChange(false)
        if (!pickerLaunched) releaseInactiveHost()
    }
}
