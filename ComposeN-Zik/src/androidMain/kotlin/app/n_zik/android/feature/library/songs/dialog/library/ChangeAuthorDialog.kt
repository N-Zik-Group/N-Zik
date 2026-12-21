package app.n_zik.android.feature.library.songs.dialog.library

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
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.migration.NameConvergence
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.models.Song

class ChangeAuthorDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    scope: CoroutineScope,
    context: Context,
    private val getSong: () -> Song?
) : StoredRenameDialog(activeState, valueState, scope, context) {

    companion object {
        @Composable
        operator fun invoke(getSong: () -> Song?): ChangeAuthorDialog {
            val scope = rememberCoroutineScope()
            val context = LocalContext.current.applicationContext
            val current = rememberUpdatedState(getSong)
            return remember(getSong()?.id) {
                ChangeAuthorDialog(mutableStateOf(false), mutableStateOf(TextFieldValue()), scope, context) { current.value() }
            }
        }
    }

    override val keyboardOption: KeyboardOptions = KeyboardOptions.Default
    override val iconId: Int = R.drawable.artists_edit
    override val messageId: Int = R.string.metadata_action_change_artists
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )
    override val dialogTitle: String
        @Composable
        get() = menuIconTitle

    override fun loadDraft() {
        value = TextFieldValue(getSong()?.cleanArtistsText() ?: "")
    }

    override fun onSet( newValue: String ) {
        super.onSet( newValue )
        if( errorMessage.isNotEmpty() ) return

        val song = getSong() ?: return
        val rename = NameConvergence.diffSingleRename( song.cleanArtistsText(), newValue )
        // Normalize the user input for the local custom write: clean tokens, no
        // prefix ever at a token position (single leading marker).
        val cleanNew = NameConvergence.normalizeText( newValue )
        // Blank input would store a bare "modified:" artistsText: never write it.
        if (cleanNew.isEmpty()) {
            errorMessage = appTextResources().getString(R.string.common_validation_empty_value)
            Timber.tag("NameConvergence").d("author edit skipped: blank input for song %s", song.id)
            return
        }
        saveRename {
            rename?.let { ( oldToken, newToken ) ->
                NameConvergence.uniqueCandidate( songArtistMapTable.findArtistsOfDirect( song.id ), oldToken )
                    ?.let { row ->
                        artistTable.update( row.copy(name = "$MODIFIED_PREFIX$newToken") )
                        NameConvergence.propagateRename( this, row.id, oldToken, newToken )
                    }
            }
            songTable.insertIgnore( song )
            check(songTable.updateArtists(song.id, "$MODIFIED_PREFIX$cleanNew") == 1)
        }
    }

}
