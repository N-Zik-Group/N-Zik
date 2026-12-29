package app.n_zik.android.feature.library.songs.dialog.library

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import app.n_zik.android.R
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.data.metadata.renamedSongTitle
import app.n_zik.android.app.runtime.appTextResources
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.models.Song
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape

class RenameSongDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    scope: CoroutineScope,
    context: Context,
    private val getSong: () -> Song?
) : StoredRenameDialog(activeState, valueState, scope, context) {

    companion object {
        @Composable
        operator fun invoke(getSong: () -> Song?): RenameSongDialog {
            val scope = rememberCoroutineScope()
            val context = LocalContext.current.applicationContext
            val current = rememberUpdatedState(getSong)
            return remember(getSong()?.id) {
                RenameSongDialog(mutableStateOf(false), mutableStateOf(TextFieldValue()), scope, context) { current.value() }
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

    var isExplicit by mutableStateOf(false)
        private set
    private var explicitChoice: Boolean? = null

    internal fun chooseExplicit(value: Boolean) {
        isExplicit = value
        explicitChoice = value
    }

    override fun loadDraft() {
        val song = getSong()
        value = TextFieldValue(song?.cleanTitle().orEmpty())
        isExplicit = song?.title?.hasExplicitPrefix() == true
        explicitChoice = null
    }

    @Composable
    override fun DialogBody() {
        Column {
            super.DialogBody()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .toggleable(
                        value = isExplicit,
                        interactionSource = null,
                        indication = shapedPressIndication(uiRoundnessShape()),
                        enabled = inputEnabled,
                        role = Role.Checkbox,
                        onValueChange = ::chooseExplicit,
                    )
            ) {
                Icon(
                    painter = painterResource(if (isExplicit) R.drawable.checked_filled else R.drawable.unchecked_outline),
                    contentDescription = null,
                    tint = if (isExplicit) colorPalette().text else colorPalette().textSecondary,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(
                    text = stringResource(R.string.common_content_explicit_label),
                    color = colorPalette().text,
                    modifier = Modifier.padding(start = 8.dp)
                )
            }
        }
    }

    override fun onSet(newValue: String) {
        super.onSet( newValue )
        if( errorMessage.isNotEmpty() ) return

        if (newValue != cleanPrefix(newValue)) {
            errorMessage = appTextResources().getString(R.string.metadata_title_reserved_prefix)
            return
        }
        val song = getSong() ?: return
        val choice = explicitChoice
        saveRename {
            songTable.insertIgnore(song)
            val currentTitle = songTable.findByIdDirect(song.id)?.title ?: song.title
            check(songTable.updateTitle(song.id, renamedSongTitle(currentTitle, newValue, choice)) == 1)
        }
    }
}
