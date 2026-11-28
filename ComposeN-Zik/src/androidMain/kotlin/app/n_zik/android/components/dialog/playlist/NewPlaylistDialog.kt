package app.n_zik.android.components.dialog.playlist

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.appTextResources
import app.n_zik.android.colorPalette
import app.n_zik.android.components.dialog.common.InputDialogConstraints
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.TextInputDialog
import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.profiles.ProfileWorkOwner
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.enums.SyncDirection
import app.n_zik.android.models.Playlist
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.ui.components.tab.toolbar.MenuIcon
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getSyncDirection
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.playlistYouTubeAccount
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.pushNewYouTubePlaylist
import app.n_zik.android.utils.syncPushPlaylistKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class NewPlaylistDialog private constructor(
    activeState: MutableState<Boolean>,
    valueState: MutableState<TextFieldValue>,
    private val suggestedNamePrefix: String,
    private val localOnly: Boolean,
    private val onPlaylistCreated: () -> ((Playlist) -> Unit)?,
): TextInputDialog(InputDialogConstraints.ALL, focusOnOpen = true), MenuIcon, Descriptive {

    companion object {
        @Composable
        operator fun invoke(
            localOnly: Boolean = false,
            onPlaylistCreated: ((Playlist) -> Unit)? = null,
        ): NewPlaylistDialog {
            val currentOnCreated = rememberUpdatedState(onPlaylistCreated)
            val suggestedName = stringResource(R.string.playlist_action_create)
            return remember(localOnly, suggestedName) {
                NewPlaylistDialog(
                    mutableStateOf(false),
                    mutableStateOf(TextFieldValue()),
                    suggestedName,
                    localOnly,
                    onPlaylistCreated = { currentOnCreated.value },
                )
            }
        }
    }

    override val keyboardOption: KeyboardOptions = KeyboardOptions.Default
    override val iconId: Int = R.drawable.add_in_playlist
    override val messageId: Int = R.string.playlist_create_dialog_title
    override val dialogTitle: String
        @Composable
        get() = stringResource( R.string.playlist_name_input_hint)
    override val menuIconTitle: String
        @Composable
        get() = stringResource( R.string.playlist_action_create )

    override var value: TextFieldValue by valueState
    override var isActive: Boolean by activeState

    private var rendered = false
    private var exit: CompletableDeferred<Unit>? = null

    private fun finishExit() {
        exit?.complete(Unit)
        exit = null
    }

    @Composable
    override fun Render() {
        DisposableEffect(this) {
            rendered = true
            onDispose {
                rendered = false
                finishExit()
            }
        }
        DialogPresence(visible = isActive, onHidden = ::finishExit) { super.Render() }
    }

    override fun onShortClick() = showDialog()

    override fun showDialog() {
        if (isActive || exit != null) return

        val name = "$suggestedNamePrefix ${(1000..9999).random()}"
        value = TextFieldValue(text = name, selection = TextRange(0, name.length))
        errorMessage = ""
        super.showDialog()
    }

    @Composable
    override fun LeadingIcon() = Icon(
        imageVector = Icons.Outlined.Edit,
        tint = colorPalette().accent,
        contentDescription = stringResource(R.string.accessibility_new_playlist_name)
    )

    override fun onSet(newValue: String) {
        if (!isActive) return
        val name = newValue.trim()
        super.onSet(name)
        if( errorMessage.isNotEmpty() ) return

        if (RewindPlaylists.isReservedName(name)) {
            errorMessage = appTextResources().getString(R.string.playlist_name_reserved)
            return
        }

        val context = appContext()
        val owner = ProfileWorkOwner.capture(context) ?: return
        val createOnYouTube = !localOnly && isYouTubeSyncEnabled() &&
            context.preferences.getBoolean(syncPushPlaylistKey, false) &&
            getSyncDirection() != SyncDirection.YT_TO_APP && isNetworkConnected(context)
        val session = playlistYouTubeAccount()
        val onCreated = onPlaylistCreated()
        val ending = if (rendered && onCreated != null) CompletableDeferred<Unit>().also { exit = it } else null
        hideDialog()
        NzikDispatchers.fireAndForget(NzikDispatchers.UI).launch {
            val playlist = try {
                withContext(NzikDispatchers.DATA) {
                    val saved = Database.awaitWriteBatch {
                        var created: Playlist? = null
                        transaction {
                            if (!ProfileWorkOwner.isBound(context, owner)) return@transaction
                            val draft = Playlist(name = name)
                            created = draft.copy(id = playlistTable.insert(draft))
                        }
                        created
                    } ?: return@withContext null
                    if (createOnYouTube) {
                        pushNewYouTubePlaylist(saved.id, owner, session)
                        if (!ProfileWorkOwner.isBound(context, owner)) return@withContext null
                        Database.playlistTable.findById(saved.id).first()
                    } else {
                        saved
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("NewPlaylistDialog").e(error, "Failed to store new playlist")
                Toaster.e(R.string.common_error_title)
                return@launch
            }
            if (playlist == null) return@launch
            ending?.await()
            if (!ProfileWorkOwner.isBound(context, owner)) return@launch
            if (onCreated != null) onCreated(playlist) else Toaster.done()
        }
    }
}
