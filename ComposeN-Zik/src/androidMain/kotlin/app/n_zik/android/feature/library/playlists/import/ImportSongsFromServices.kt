package app.n_zik.android.feature.library.playlists.import

import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.feature.backup.importing.components.ImportFromFile
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers

class ImportSongsFromServices private constructor(
    launcher: ManagedActivityResultLauncher<Array<String>, Uri?>
): ImportFromFile(launcher), Descriptive, MenuIcon {

    companion object {
        @JvmStatic
        @Composable
        fun init(
            beforeTransaction: (Int, Map<String, String>, String?) -> Unit = { _,_,_ ->},
            afterTransaction: ( Int, Song, Album, List<Artist> ) -> Unit = { _,_,_,_ -> },
            playlistIdForMatch: Long = 0L,
            playlistName: String = "",
            source: String? = null,
            likeImported: Boolean = false,
            onImportComplete: ((Long) -> Unit)? = null
        ): ImportSongsFromServices {
            val coroutineScope = rememberCoroutineScope()
            return ImportSongsFromServices(
                rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if( uri == null ) return@rememberLauncherForActivityResult

                    coroutineScope.launch(NzikDispatchers.DATA) {
                        try {
                            val imported = importPlaylistService(uri, playlistIdForMatch, source, likeImported, beforeTransaction,
                                afterTransaction, onImportComplete)
                            if (imported) Toaster.done()
                            else Toaster.w(R.string.player_no_song_found)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            Timber.tag("Import").w(error, "Service CSV import failed")
                            Toaster.e(R.string.playlist_import_failed)
                        }
                    }
                }
            )
        }
    }

    override val supportedMimes: Array<String> = arrayOf("text/csv", "text/comma-separated-values")
    override val messageId: Int = R.string.playlist_action_import
    override val iconId: Int = R.drawable.import_outline
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

}
