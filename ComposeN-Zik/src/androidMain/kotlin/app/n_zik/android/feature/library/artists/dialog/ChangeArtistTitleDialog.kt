package app.n_zik.android.feature.library.artists.dialog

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
import app.n_zik.android.feature.library.songs.dialog.library.StoredRenameDialog
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.migration.NameConvergence
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.data.ondevice.rememberDeviceGroupOriginalName
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.models.Artist

class ChangeArtistTitleDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    scope: CoroutineScope,
    context: Context,
    private val getArtist: () -> Artist?
) : StoredRenameDialog(activeState, valueState, scope, context) {

    companion object {
        @Composable
        operator fun invoke(getArtist: () -> Artist?): ChangeArtistTitleDialog {
            val scope = rememberCoroutineScope()
            val context = LocalContext.current.applicationContext
            val current = rememberUpdatedState(getArtist)
            return remember(getArtist()?.id) {
                ChangeArtistTitleDialog(mutableStateOf(false), mutableStateOf(TextFieldValue()), scope, context) { current.value() }
            }
        }
    }

    override val keyboardOption: KeyboardOptions = KeyboardOptions.Default
    override val iconId: Int = R.drawable.title_edit
    override val messageId: Int = R.string.metadata_action_change_title
    override val menuIconTitle: String
        @Composable
        get() = stringResource( messageId )
    override val dialogTitle: String
        @Composable
        get() = menuIconTitle

    override fun loadDraft() {
        value = TextFieldValue(cleanPrefix(getArtist()?.name ?: ""))
    }

    override fun onSet( newValue: String ) {
        super.onSet( newValue )
        if( errorMessage.isNotEmpty() ) return

        val artist = getArtist() ?: return
        // The old name must be read (cleaned) BEFORE the row is rewritten below.
        val oldName = cleanPrefix(artist.name ?: "").trim()
        // Normalize the user input (clean tokens, no prefix ever at a token
        // position) before it is stored or propagated.
        val cleanNew = NameConvergence.normalizeText( newValue )
        if (cleanNew.isEmpty()) {
            errorMessage = appTextResources().getString(R.string.common_validation_empty_value)
            Timber.tag("NameConvergence").d("artist rename skipped: blank input for row %s", artist.id)
            return
        }
        if (cleanNew.contains(',')) {
            errorMessage = appTextResources().getString(R.string.metadata_validation_single_artist_name)
            Timber.tag("NameConvergence").d(
                "artist rename skipped: multi-token input \"%s\" for row %s", cleanNew, artist.id
            )
            return
        }
        // No change: the row (and its modified: marker) is kept as-is and the
        // full propagation scan is skipped.
        if (cleanNew == oldName) {
            hideDialog()
            return
        }
        saveRename {
            if (isDeviceArtistId(artist.id)) rememberDeviceGroupOriginalName(artist.id, artist.name)
            artistTable.insertIgnore( artist )
            artistTable.update( artist.copy(name = "$MODIFIED_PREFIX$cleanNew") )
            // Converge every copy linked to this row (songs + albums of its
            // songs) in the same transaction as the row rename.
            NameConvergence.propagateRename( this, artist.id, oldName, cleanNew )
        }
    }
}
