package app.n_zik.android.feature.library.playlists.dialog

import android.content.Context
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.CoroutineScope
import app.n_zik.android.R
import app.n_zik.android.feature.library.songs.dialog.library.StoredRenameDialog
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.models.Playlist

class RenamePlaylistDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    scope: CoroutineScope,
    context: Context,
    private val getPlaylist: () -> Playlist?,
): StoredRenameDialog(activeState, valueState, scope, context) {

    companion object {
        @Composable
        operator fun invoke(getPlaylist: () -> Playlist?): RenamePlaylistDialog {
            val scope = rememberCoroutineScope()
            val context = LocalContext.current.applicationContext
            val current = rememberUpdatedState(getPlaylist)
            return remember(getPlaylist()?.id) {
                RenamePlaylistDialog(mutableStateOf(false), mutableStateOf(TextFieldValue()), scope, context) { current.value() }
            }
        }
    }

    override val iconId: Int = R.drawable.title_edit
    override val messageId: Int = R.string.metadata_action_change_title
    override val keyboardOption: KeyboardOptions = KeyboardOptions.Default
    override val dialogTitle: String
        @Composable
        get() = stringResource( R.string.playlist_name_input_hint )
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )

    override fun loadDraft() {
        value = TextFieldValue(getPlaylist()?.cleanName().orEmpty())
    }

    override fun onSet( newValue: String ) {
        super.onSet( newValue )
        if( errorMessage.isNotEmpty() ) return

        manualPlaylistNameError(newValue)?.let { message ->
            errorMessage = appTextResources().getString(message)
            return
        }

        val playlist = getPlaylist() ?: return
        val storedPrefixes = playlist.name.dropLast(cleanPrefix(playlist.name).length)
        val modified = if (playlistLinkKind(playlist.browseId) != PlaylistLinkKind.Local && !playlist.hasModifiedTitle()) {
            MODIFIED_PREFIX
        } else ""

        saveRename {
            check(playlistTable.rename(playlist.id, storedPrefixes + modified + newValue) == 1)
        }
    }
}
