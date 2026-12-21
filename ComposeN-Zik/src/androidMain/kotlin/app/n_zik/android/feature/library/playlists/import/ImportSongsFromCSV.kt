package app.n_zik.android.feature.library.playlists.import

import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.backup.importing.components.ImportFromFile
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Imports valid CSV rows into their source playlists or one selected destination. */
class ImportSongsFromCSV(
    launcher: ManagedActivityResultLauncher<Array<String>, Uri?>
) : ImportFromFile(launcher), MenuIcon, Descriptive {

    companion object {
        @Composable
        operator fun invoke(targetPlaylistId: Long = 0L, sourceSuffix: String = "", likeImported: Boolean = false, onImportComplete: (() -> Unit)? = null) = ImportSongsFromCSV(
            rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                uri ?: return@rememberLauncherForActivityResult

                NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                    try {
                        val imported = checkNotNull(appContext().contentResolver.openInputStream(uri)).use { input ->
                            importPlaylistCsv(input, targetPlaylistId, sourceSuffix, likeImported) {
                                Toaster.w(R.string.player_no_song_found)
                            }
                        }
                        if (!imported) {
                            return@launch
                        }
                        Toaster.done()
                        onImportComplete?.invoke()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch ( e: Exception ) {
                        Timber.tag("Import").w(e, "N-Zik CSV import failed")
                        when( e ) {
                            is InvalidHeaderException   -> Toaster.e( R.string.playlist_import_unsupported_format )
                            else                        -> Toaster.e( R.string.playlist_import_failed )
                        }
                    }
                }
            }
        )
    }

    override val supportedMimes: Array<String> = arrayOf("text/csv", "text/comma-separated-values")
    override val iconId: Int = R.drawable.import_outline
    override val messageId: Int = R.string.playlist_action_import
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )
}
