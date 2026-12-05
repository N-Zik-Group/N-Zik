package app.n_zik.android.components.dialog.export


import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.appContext
import app.n_zik.android.components.dialog.common.DialogActionList
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.FfmpegPreparation
import app.n_zik.android.components.dialog.common.InProgressDialog
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.models.Song
import app.n_zik.android.modules.FfmpegModule
import app.n_zik.android.modules.ModuleState
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.R
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.ToastRelay

/** Lyrics sidecar to accompany the cached audio. */
internal enum class CachedLyricsExport(val label: Int, val legacyType: LyricsType? = null) {
    None(R.string.lyrics_empty),
    Synced(R.string.lyrics_synced, LyricsType.Synced),
    Unsynced(R.string.lyrics_unsynced, LyricsType.Unsynced),
    Karaoke(R.string.lyrics_karaoke, LyricsType.Karaoke),
    Lyricsfile(R.string.export_cached_songs_lyricsfile);
}

@Composable
internal fun CachedLyricsExportDialog(onDismiss: () -> Unit, onChoice: (CachedLyricsExport) -> Unit) {
    DialogActionList(
        title = stringResource(R.string.export_cached_songs_lyrics_confirmation),
        onDismiss = onDismiss,
        actions = CachedLyricsExport.entries.map { choice ->
            DialogButton(stringResource(choice.label), onClick = {
                onDismiss()
                onChoice(choice)
            })
        }
    )
}

class ExportCacheDialog private constructor(
    activeState: MutableState<Boolean>,
    private val folderLauncher: ManagedActivityResultLauncher<Uri?, Uri?>,
    private val getSong: () -> Song,
    val isExporting: MutableState<Boolean> = mutableStateOf(false),
    val extension: String = "m4a",
    private val lyricsChoice: MutableState<CachedLyricsExport>,
    private val ffmpegPreparation: FfmpegPreparation,
) : app.n_zik.android.components.dialog.common.Dialog, MenuIcon, Descriptive {

    private val _isActiveState = activeState
    override var isActive: Boolean
        get() = _isActiveState.value
        set(v) { _isActiveState.value = v }

    companion object {
        // Batch exports outlive the picker and a failed batch does not cancel later ones.
        internal val scope = NzikDispatchers.fireAndForget(NzikDispatchers.DATA)

        @UnstableApi
        @Composable
        operator fun invoke(
            binder: PlayerServiceModern.Binder?,
            getSong: () -> Song
        ): ExportCacheDialog {
            val isExporting = remember { mutableStateOf(false) }
            val ffmpegPreparation = remember { FfmpegPreparation() }
            val song = getSong()
            val coroutineScope = rememberCoroutineScope()
            val lyricsChoiceState = remember { mutableStateOf(CachedLyricsExport.None) }

            var fileExtension by remember { mutableStateOf("m4a") }
            LaunchedEffect(song.id) {
                fileExtension = withContext(NzikDispatchers.DATA) {
                    val format = Database.formatTable.findBySongId(song.id).first()
                    ExportAudioFormat.fromMimeType(format?.mimeType).extension
                }
            }
            
            val folderLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocumentTree()
            ) { folderUri: Uri? ->
                folderUri ?: return@rememberLauncherForActivityResult
                val currentBinder = binder ?: return@rememberLauncherForActivityResult
                val currentSong = getSong()
                val selectedLyrics = lyricsChoiceState.value

                try {
                    val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    appContext().contentResolver.takePersistableUriPermission(folderUri, takeFlags)
                } catch (error: Exception) {
                    Timber.tag("ExportCacheDialog").w("Unable to persist export folder permission (%s)", error.javaClass.simpleName)
                }

                val treeDocId = DocumentsContract.getTreeDocumentId(folderUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(folderUri, treeDocId)

                coroutineScope.launch(NzikDispatchers.DATA) {
                    withContext(NzikDispatchers.UI) { isExporting.value = true }
                    try {
                        val baseName = "${currentSong.cleanTitle()} - ${currentSong.cleanArtistsText()}"
                            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                        val resolver = appContext().contentResolver
                        val result = exportAudio(
                            resolver, parentUri, baseName, currentBinder, currentSong, ffmpegPreparation::awaitReady
                        )
                        if (result != ExportResult.Success) {
                            withContext(NzikDispatchers.UI) {
                                when (result) {
                                    ExportResult.Unavailable -> Toaster.i(R.string.export_song_unavailable_message)
                                    ExportResult.Failed -> Toaster.e(R.string.export_cached_songs_generic_error)
                                    ExportResult.Success, ExportResult.PreparationCancelled -> Unit
                                }
                            }
                            return@launch
                        }

                        writeLyricsSidecar(resolver, parentUri, baseName, currentSong, selectedLyrics)

                        withContext(NzikDispatchers.UI) {
                            isExporting.value = false
                            Toaster.done()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Timber.tag("ExportCache").e(e, "Single export failed")
                        withContext(NzikDispatchers.UI) {
                            isExporting.value = false
                            Toaster.e(R.string.export_cached_songs_generic_error)
                        }
                    } finally {
                        withContext(NonCancellable + NzikDispatchers.UI) { isExporting.value = false }
                    }
                }
            }

            return ExportCacheDialog(
                remember { mutableStateOf(false) },
                folderLauncher,
                getSong,
                isExporting,
                fileExtension,
                lyricsChoiceState,
                ffmpegPreparation,
            )
        }

        internal fun reportBatchResult(successCount: Int, failCount: Int) {
            val result = R.string.export_cached_songs_result
            when {
                successCount == 0 && failCount == 0 -> ToastRelay.e(R.string.export_cached_songs_prepare_failed)
                successCount == 0 -> ToastRelay.e(result, successCount, failCount)
                failCount > 0 -> ToastRelay.w(result, successCount, failCount)
                else -> ToastRelay.s(result, successCount, failCount)
            }
        }

        @UnstableApi
        internal fun batchExport(
            folderUri: Uri,
            songs: List<Song>,
            binder: PlayerServiceModern.Binder,
            lyricsChoice: CachedLyricsExport = CachedLyricsExport.None,
            prepareFfmpeg: suspend () -> ModuleState? = FfmpegModule::ensureReady,
            onProgress: (current: Int, total: Int, songTitle: String) -> Unit,
            onComplete: (successCount: Int, failCount: Int) -> Unit
        ) = scope.launch {
            // The FFmpeg module (spec-ffmpeg-extension-module) must be ready before
            // ANY FFmpegKit/FFprobeKit touch; onComplete() still runs so the caller's
            // UI state resets
            val moduleState = try {
                prepareFfmpeg()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("ExportCache").e(e, "Failed to prepare FFmpeg for batch export")
                withContext(NzikDispatchers.UI) { onComplete(0, 0) }
                return@launch
            } ?: return@launch
            if (moduleState !is ModuleState.READY) {
                withContext(NzikDispatchers.UI) {
                    if (moduleState is ModuleState.FAILED) {
                        Timber.tag("ExportCache").w("FFmpeg module unavailable: %s", moduleState.message)
                    }
                    onComplete(0, 0)
                }
                return@launch
            }
            val cr = appContext().contentResolver
            var successCount = 0
            var failCount = 0

            try {
                val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                cr.takePersistableUriPermission(folderUri, takeFlags)
            } catch (e: Exception) {
                Timber.tag("ExportCache").w(e, "batchExport: Failed to take persistable URI permission")
            }

            val treeDocId = DocumentsContract.getTreeDocumentId(folderUri)
            val parentUri = DocumentsContract.buildDocumentUriUsingTree(folderUri, treeDocId)

            songs.forEachIndexed { index, song ->
                withContext(NzikDispatchers.UI) {
                    onProgress(index + 1, songs.size, song.cleanTitle())
                }
                Timber.tag("ExportCache").i("batchExport: [${index + 1}/${songs.size}] ${song.title}")
                try {
                    val baseName = "${song.cleanTitle()} - ${song.cleanArtistsText()}"
                        .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                    if (exportAudio(cr, parentUri, baseName, binder, song) != ExportResult.Success) {
                        failCount++
                        return@forEachIndexed
                    }

                    try {
                        writeLyricsSidecar(cr, parentUri, baseName, song, lyricsChoice)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Timber.tag("ExportCache").w(failure, "Could not write lyrics sidecar")
                    }

                    successCount++
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    Timber.tag("ExportCache").e(e, "batchExport: Failed ${song.title}")
                    failCount++
                }
            }
            withContext(NzikDispatchers.UI) {
                onComplete(successCount, failCount)
            }
        }

        internal fun toLrcSidecar(type: LyricsType, text: String): String? =
            formatLrcSidecar(type, text)

        internal suspend fun getLyricsText(song: Song, type: String): String? =
            loadExportLyricsText(song, type)
    }

    @Composable
    override fun DialogBody() {}

    override val iconId: Int = R.drawable.export_outline
    override val messageId: Int = R.string.export_cached_song_action
    override val dialogTitle: String
        @Composable
        get() = stringResource( R.string.export_file_name_dialog_title )
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.export_cached_songs_action )

    override fun onShortClick() = showDialog()

    @Composable
    internal fun RenderProgress() {
        if (ffmpegPreparation.isPreparing) {
            ffmpegPreparation.Render()
        } else {
            DialogPresence(visible = isExporting.value) {
                InProgressDialog(
                    total = 0,
                    done = 0,
                    text = stringResource(R.string.export_running_status),
                )
            }
        }
    }

    @Composable
    override fun Render() {
        DialogPresence(visible = isActive, inherit = true) {

        CachedLyricsExportDialog(
            onDismiss = { hideDialog() },
            onChoice = { choice ->
                lyricsChoice.value = choice
                try { folderLauncher.launch(null) } catch (error: Exception) {
                    Timber.tag("ExportCacheDialog").w("Unable to open export folder picker (%s)", error.javaClass.simpleName)
                }
            }
        )
        }
    }

    fun defaultFileName(): String =
        with( getSong() ) { "$title - ${cleanArtistsText()}" }
}



private val exportReleaseDatePattern = Regex("""^([1-9][0-9]{3})(?:[-/][0-9]{1,2}(?:[-/][0-9]{1,2})?(?:[T ].*)?)?$""")

internal fun exportReleaseYear(value: String?): String? =
    value?.trim()?.let { exportReleaseDatePattern.matchEntire(it)?.groupValues?.get(1) }
